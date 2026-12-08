package com.livephoto.viewer.ui

import android.app.Application
import android.content.Context
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.livephoto.viewer.model.AlertSoundType
import com.livephoto.viewer.model.ConnectionState
import com.livephoto.viewer.model.DiscoveredServer
import com.livephoto.viewer.model.NewPhotoBehavior
import com.livephoto.viewer.model.PhotoMetadata
import com.livephoto.viewer.model.PhotoScaleMode
import com.livephoto.viewer.model.PhotoUpdate
import com.livephoto.viewer.model.UserSettings
import com.livephoto.viewer.network.LivePhotoClient
import com.livephoto.viewer.network.ServerDiscoveryManager
import com.livephoto.viewer.network.SocketEvent
import com.livephoto.viewer.util.AlertFeedbackManager
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

data class MetadataUiState(
    val isOpen: Boolean = false,
    val isLoading: Boolean = false,
    val photoFilename: String = "",
    val metadata: PhotoMetadata? = null,
    val error: String? = null
)

data class LivePhotoUiState(
    val connectionState: ConnectionState = ConnectionState.Searching,
    val photos: List<PhotoUpdate> = emptyList(),
    val currentIndex: Int = 0,
    val pendingNewPhoto: PhotoUpdate? = null,
    val discoveredServers: List<DiscoveredServer> = emptyList(),
    val isFolderEmpty: Boolean = false,
    val savedManualAddress: String = "",
    val settings: UserSettings = UserSettings(),
    val metadataState: MetadataUiState = MetadataUiState()
) {
    val currentPhoto: PhotoUpdate?
        get() = photos.getOrNull(currentIndex)

    val isViewingLatest: Boolean
        get() = photos.isEmpty() || currentIndex >= photos.lastIndex
}

/**
 * Coordinates local server discovery, live connection with fallback polling,
 * photo history navigation, new-photo alerts, and user settings.
 */
class LivePhotoViewModel(application: Application) : AndroidViewModel(application) {

    companion object {
        private const val PREFS_NAME = "livephoto_prefs"
        private const val KEY_MANUAL_ADDRESS = "manual_address"
        private const val KEY_LAST_HOST = "last_host"
        private const val KEY_LAST_PORT = "last_port"
        private const val KEY_LAST_NAME = "last_name"
        private const val KEY_KEEP_SCREEN_ON = "keep_screen_on"
        private const val KEY_NEW_PHOTO_BEHAVIOR = "new_photo_behavior"
        private const val KEY_SOUND_ENABLED = "sound_enabled"
        private const val KEY_SOUND_TYPE = "sound_type"
        private const val KEY_SOUND_VOLUME = "sound_volume"
        private const val KEY_VIBRATION_ENABLED = "vibration_enabled"
        private const val KEY_VIBRATION_INTENSITY = "vibration_intensity"
        private const val KEY_SHOW_INFO_BAR = "show_info_bar"
        private const val KEY_SCALE_MODE = "scale_mode"
        private const val DEFAULT_PORT = 8765
    }

    private val prefs = application.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val discoveryManager = ServerDiscoveryManager(application)
    private val client = LivePhotoClient(application)
    private val alertManager = AlertFeedbackManager(application)

    private val _uiState = MutableStateFlow(
        LivePhotoUiState(
            savedManualAddress = prefs.getString(KEY_MANUAL_ADDRESS, "") ?: "",
            settings = loadSettings()
        )
    )
    val uiState: StateFlow<LivePhotoUiState> = _uiState.asStateFlow()

    private var discoveryJob: Job? = null
    private var connectionJob: Job? = null
    private var activeServer: DiscoveredServer? = null
    private var hasSyncedInitialHistory = false

    init {
        val lastHost = prefs.getString(KEY_LAST_HOST, null)
        val lastPort = prefs.getInt(KEY_LAST_PORT, DEFAULT_PORT)
        val lastName = prefs.getString(KEY_LAST_NAME, "LivePhoto PC") ?: "LivePhoto PC"
        if (!lastHost.isNullOrBlank()) {
            connectToServer(DiscoveredServer(host = lastHost, port = lastPort, name = lastName))
        } else {
            startAutoDiscovery()
        }
    }

    private fun saveLastServer(server: DiscoveredServer) {
        prefs.edit()
            .putString(KEY_LAST_HOST, server.host)
            .putInt(KEY_LAST_PORT, server.port)
            .putString(KEY_LAST_NAME, server.name)
            .apply()
    }

    private fun loadSettings(): UserSettings {
        val behaviorName = prefs.getString(KEY_NEW_PHOTO_BEHAVIOR, NewPhotoBehavior.NOTIFY_BANNER.name)
        val behavior = runCatching { NewPhotoBehavior.valueOf(behaviorName ?: "") }
            .getOrDefault(NewPhotoBehavior.NOTIFY_BANNER)

        val scaleName = prefs.getString(KEY_SCALE_MODE, PhotoScaleMode.FIT.name)
        val scaleMode = runCatching { PhotoScaleMode.valueOf(scaleName ?: "") }
            .getOrDefault(PhotoScaleMode.FIT)

        val soundName = prefs.getString(KEY_SOUND_TYPE, AlertSoundType.SOFT_CHIME.name)
        val soundType = runCatching { AlertSoundType.valueOf(soundName ?: "") }
            .getOrDefault(AlertSoundType.SOFT_CHIME)

        return UserSettings(
            newPhotoBehavior = behavior,
            soundEnabled = prefs.getBoolean(KEY_SOUND_ENABLED, true),
            soundType = soundType,
            soundVolume = prefs.getFloat(KEY_SOUND_VOLUME, 0.8f).coerceIn(0f, 1f),
            vibrationEnabled = prefs.getBoolean(KEY_VIBRATION_ENABLED, true),
            vibrationIntensity = prefs.getFloat(KEY_VIBRATION_INTENSITY, 0.7f).coerceIn(0.1f, 1f),
            keepScreenOn = prefs.getBoolean(KEY_KEEP_SCREEN_ON, true),
            showInfoBar = prefs.getBoolean(KEY_SHOW_INFO_BAR, true),
            scaleMode = scaleMode
        )
    }

    private fun saveSettings(settings: UserSettings) {
        prefs.edit()
            .putString(KEY_NEW_PHOTO_BEHAVIOR, settings.newPhotoBehavior.name)
            .putBoolean(KEY_SOUND_ENABLED, settings.soundEnabled)
            .putString(KEY_SOUND_TYPE, settings.soundType.name)
            .putFloat(KEY_SOUND_VOLUME, settings.soundVolume)
            .putBoolean(KEY_VIBRATION_ENABLED, settings.vibrationEnabled)
            .putFloat(KEY_VIBRATION_INTENSITY, settings.vibrationIntensity)
            .putBoolean(KEY_KEEP_SCREEN_ON, settings.keepScreenOn)
            .putBoolean(KEY_SHOW_INFO_BAR, settings.showInfoBar)
            .putString(KEY_SCALE_MODE, settings.scaleMode.name)
            .apply()
    }

    fun startAutoDiscovery() {
        discoveryJob?.cancel()
        connectionJob?.cancel()
        activeServer = null
        hasSyncedInitialHistory = false

        _uiState.update {
            it.copy(
                connectionState = ConnectionState.Searching,
                discoveredServers = emptyList()
            )
        }

        discoveryJob = viewModelScope.launch {
            discoveryManager.discoverServers().collect { server ->
                _uiState.update { state ->
                    val updatedList = (state.discoveredServers + server)
                        .distinctBy { "${it.host}:${it.port}" }
                    state.copy(discoveredServers = updatedList)
                }

                if (activeServer == null) {
                    connectToServer(server)
                }
            }
        }
    }

    fun connectToServer(server: DiscoveredServer) {
        activeServer = server
        discoveryJob?.cancel()
        connectionJob?.cancel()
        hasSyncedInitialHistory = false

        connectionJob = viewModelScope.launch {
            var attempt = 0
            while (isActive) {
                _uiState.update {
                    if (attempt == 0) {
                        it.copy(connectionState = ConnectionState.Connecting(server))
                    } else {
                        it.copy(
                            connectionState = ConnectionState.Reconnecting(
                                server = server,
                                attempt = attempt,
                                reason = (it.connectionState as? ConnectionState.Reconnecting)?.reason
                            )
                        )
                    }
                }

                var disconnectReason: String? = null
                var usePollingFallback = false

                client.connectWebSocket(server).collect { event ->
                    when (event) {
                        is SocketEvent.Connected -> {
                            attempt = 0
                            saveLastServer(server)
                            _uiState.update { it.copy(connectionState = ConnectionState.Connected(server)) }
                            launch { syncInitialHistory(server) }
                        }
                        is SocketEvent.PhotoReceived -> {
                            handlePhotoReceived(event.photo, isInitialSync = !hasSyncedInitialHistory)
                            hasSyncedInitialHistory = true
                        }
                        is SocketEvent.FolderEmpty -> {
                            hasSyncedInitialHistory = true
                            _uiState.update {
                                it.copy(photos = emptyList(), currentIndex = 0, pendingNewPhoto = null, isFolderEmpty = true)
                            }
                        }
                        is SocketEvent.Disconnected -> {
                            disconnectReason = event.reason
                            if (event.isHandshakeError) {
                                usePollingFallback = true
                            }
                        }
                    }
                }

                if (usePollingFallback && isActive) {
                    client.connectHttpPolling(server).collect { event ->
                        when (event) {
                            is SocketEvent.Connected -> {
                                attempt = 0
                                saveLastServer(server)
                                _uiState.update { it.copy(connectionState = ConnectionState.Connected(server)) }
                                launch { syncInitialHistory(server) }
                            }
                            is SocketEvent.PhotoReceived -> {
                                handlePhotoReceived(event.photo, isInitialSync = !hasSyncedInitialHistory)
                                hasSyncedInitialHistory = true
                            }
                            is SocketEvent.FolderEmpty -> {
                                hasSyncedInitialHistory = true
                                _uiState.update {
                                    it.copy(photos = emptyList(), currentIndex = 0, pendingNewPhoto = null, isFolderEmpty = true)
                                }
                            }
                            is SocketEvent.Disconnected -> {
                                disconnectReason = event.reason
                            }
                        }
                    }
                }

                if (!isActive) break
                attempt++
                if (!server.isManual && attempt >= 2) {
                    startAutoDiscovery()
                    break
                }
                val backoffMs = (1000L * (1 shl minOf(attempt - 1, 3))).coerceAtMost(10_000L)
                _uiState.update {
                    it.copy(
                        connectionState = ConnectionState.Reconnecting(
                            server = server,
                            attempt = attempt,
                            reason = disconnectReason
                        )
                    )
                }
                delay(backoffMs)
            }
        }
    }

    private suspend fun syncInitialHistory(server: DiscoveredServer) {
        val history = client.fetchPhotoHistory(server)
        if (history.isNotEmpty()) {
            hasSyncedInitialHistory = true
            _uiState.update { state ->
                val wasEmpty = state.photos.isEmpty()
                val newIndex = if (wasEmpty || state.isViewingLatest) {
                    history.lastIndex
                } else {
                    state.currentIndex.coerceIn(0, history.lastIndex)
                }
                state.copy(
                    photos = history,
                    currentIndex = newIndex,
                    isFolderEmpty = false
                )
            }
        } else {
            client.fetchLatestPhoto(server)?.let { latest ->
                handlePhotoReceived(latest, isInitialSync = true)
                hasSyncedInitialHistory = true
            }
        }
    }

    private fun handlePhotoReceived(photo: PhotoUpdate, isInitialSync: Boolean) {
        var shouldTriggerAlert = false

        _uiState.update { state ->
            // Check if this exact photo version is already the latest
            val existingLatest = state.photos.lastOrNull()
            if (existingLatest != null &&
                existingLatest.filename == photo.filename &&
                existingLatest.timestamp == photo.timestamp
            ) {
                return@update state
            }

            val wasAtLatest = state.isViewingLatest
            val filtered = state.photos.filterNot { it.filename == photo.filename }
            val updatedPhotos = filtered + photo
            val newLastIndex = updatedPhotos.lastIndex

            val shouldAutoMove = isInitialSync ||
                wasAtLatest ||
                state.settings.newPhotoBehavior == NewPhotoBehavior.AUTO_SWITCH

            if (!isInitialSync) {
                shouldTriggerAlert = true
            }

            state.copy(
                photos = updatedPhotos,
                currentIndex = if (shouldAutoMove) newLastIndex else state.currentIndex.coerceIn(0, newLastIndex),
                pendingNewPhoto = if (shouldAutoMove) null else photo,
                isFolderEmpty = false
            )
        }

        if (shouldTriggerAlert) {
            alertManager.triggerNewPhotoAlert(_uiState.value.settings)
        }
    }

    fun onPageSelected(index: Int) {
        _uiState.update { state ->
            if (state.photos.isEmpty()) return@update state
            val clamped = index.coerceIn(0, state.photos.lastIndex)
            val reachedLatest = clamped >= state.photos.lastIndex
            state.copy(
                currentIndex = clamped,
                pendingNewPhoto = if (reachedLatest) null else state.pendingNewPhoto
            )
        }
    }

    fun acceptPendingNewPhoto() {
        _uiState.update { state ->
            if (state.photos.isEmpty()) return@update state
            state.copy(
                currentIndex = state.photos.lastIndex,
                pendingNewPhoto = null
            )
        }
    }

    fun dismissPendingNewPhoto() {
        _uiState.update { it.copy(pendingNewPhoto = null) }
    }

    fun jumpToLatest() {
        _uiState.update { state ->
            if (state.photos.isEmpty()) return@update state
            state.copy(
                currentIndex = state.photos.lastIndex,
                pendingNewPhoto = null
            )
        }
    }

    fun refreshAlbum() {
        val server = activeServer ?: return
        viewModelScope.launch {
            syncInitialHistory(server)
        }
    }

    fun deletePhoto(photo: PhotoUpdate, onComplete: (Boolean, String?) -> Unit = { _, _ -> }) {
        val server = activeServer ?: run {
            onComplete(false, "سرور متصل نیست")
            return
        }
        viewModelScope.launch {
            val result = client.deletePhoto(server, photo.filename)
            result.onSuccess {
                _uiState.update { state ->
                    val updated = state.photos.filterNot { it.filename == photo.filename }
                    val newIndex = if (updated.isEmpty()) 0 else state.currentIndex.coerceIn(0, updated.lastIndex)
                    val newPending = if (state.pendingNewPhoto?.filename == photo.filename) null else state.pendingNewPhoto
                    state.copy(
                        photos = updated,
                        currentIndex = newIndex,
                        pendingNewPhoto = newPending,
                        isFolderEmpty = updated.isEmpty()
                    )
                }
                onComplete(true, null)
            }.onFailure { err ->
                onComplete(false, err.message ?: "خطا در حذف عکس")
            }
        }
    }

    fun openPhotoMetadata(photo: PhotoUpdate) {
        val server = activeServer ?: return
        _uiState.update {
            it.copy(
                metadataState = MetadataUiState(
                    isOpen = true,
                    isLoading = true,
                    photoFilename = photo.filename
                )
            )
        }
        viewModelScope.launch {
            client.fetchPhotoMetadata(server, photo.filename)
                .onSuccess { meta ->
                    _uiState.update {
                        it.copy(
                            metadataState = it.metadataState.copy(
                                isLoading = false,
                                metadata = meta,
                                error = null
                            )
                        )
                    }
                }
                .onFailure { err ->
                    _uiState.update {
                        it.copy(
                            metadataState = it.metadataState.copy(
                                isLoading = false,
                                error = err.message ?: "خطا در دریافت اطلاعات"
                            )
                        )
                    }
                }
        }
    }

    fun closePhotoMetadata() {
        _uiState.update { it.copy(metadataState = MetadataUiState()) }
    }

    fun updateSettings(transform: (UserSettings) -> UserSettings) {
        _uiState.update { state ->
            val next = transform(state.settings)
            saveSettings(next)
            state.copy(settings = next)
        }
    }

    fun toggleKeepScreenOn() {
        updateSettings { it.copy(keepScreenOn = !it.keepScreenOn) }
    }

    fun previewSound(soundType: AlertSoundType) {
        val current = _uiState.value.settings
        alertManager.playSound(soundType, current.soundVolume)
    }

    fun previewVibration() {
        val current = _uiState.value.settings
        alertManager.vibrate(current.vibrationIntensity)
    }

    fun connectManual(addressInput: String): Boolean {
        val trimmed = addressInput.trim()
            .removePrefix("http://")
            .removePrefix("https://")
            .removePrefix("ws://")
            .trimEnd('/')

        if (trimmed.isBlank()) return false

        val parts = trimmed.split(":")
        val host = parts[0].trim()
        val port = parts.getOrNull(1)?.toIntOrNull() ?: DEFAULT_PORT
        if (host.isBlank() || port !in 1..65535) return false

        val normalized = "$host:$port"
        prefs.edit().putString(KEY_MANUAL_ADDRESS, normalized).apply()
        _uiState.update { it.copy(savedManualAddress = normalized) }

        val server = DiscoveredServer(
            host = host,
            port = port,
            name = "Manual ($host)",
            isManual = true
        )
        connectToServer(server)
        return true
    }
}
