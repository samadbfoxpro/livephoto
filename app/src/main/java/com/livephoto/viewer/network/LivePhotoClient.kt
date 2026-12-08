package com.livephoto.viewer.network

import android.content.Context
import android.net.Uri
import android.util.Log
import com.livephoto.viewer.model.DiscoveredServer
import com.livephoto.viewer.model.MetaSection
import com.livephoto.viewer.model.PhotoMetadata
import com.livephoto.viewer.model.PhotoUpdate
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import org.json.JSONObject
import java.util.concurrent.TimeUnit

sealed interface SocketEvent {
    data object Connected : SocketEvent
    data class PhotoReceived(val photo: PhotoUpdate) : SocketEvent
    data object FolderEmpty : SocketEvent
    data class Disconnected(val reason: String?, val isHandshakeError: Boolean = false) : SocketEvent
}

/**
 * Handles live WebSocket communication and HTTP polling fallback with the PC server.
 */
class LivePhotoClient(private val context: Context) {

    companion object {
        private const val TAG = "LivePhotoClient"
    }

    val httpClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .pingInterval(15, TimeUnit.SECONDS)
            .connectTimeout(5, TimeUnit.SECONDS)
            .readTimeout(0, TimeUnit.MILLISECONDS) // Required for WebSockets
            .build()
    }

    /**
     * Opens a WebSocket connection to `ws://<host>:<port>/ws` and emits live events.
     */
    fun connectWebSocket(server: DiscoveredServer): Flow<SocketEvent> = callbackFlow {
        val request = Request.Builder()
            .url(server.wsUrl)
            .build()

        val listener = object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                Log.i(TAG, "WebSocket connected to ${server.wsUrl}")
                trySend(SocketEvent.Connected)
            }

            override fun onMessage(webSocket: WebSocket, text: String) {
                Log.d(TAG, "WebSocket message: $text")
                parseMessage(text, server)?.let { event ->
                    trySend(event)
                }
            }

            override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
                webSocket.close(1000, null)
                trySend(SocketEvent.Disconnected(reason.ifBlank { "Closed ($code)" }))
            }

            override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                trySend(SocketEvent.Disconnected(reason.ifBlank { "Closed ($code)" }))
                close()
            }

            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                val respInfo = response?.let { "HTTP ${it.code} ${it.message}" }
                Log.w(TAG, "WebSocket failure: ${t.message} ($respInfo)")
                trySend(
                    SocketEvent.Disconnected(
                        reason = respInfo ?: t.message ?: "Connection failed",
                        isHandshakeError = response != null
                    )
                )
                close()
            }
        }

        val webSocket = httpClient.newWebSocket(request, listener)

        awaitClose {
            runCatching { webSocket.close(1000, "Client closed") }
        }
    }

    /**
     * Fallback live polling over HTTP `GET /api/latest` when WebSocket upgrade is blocked.
     */
    fun connectHttpPolling(server: DiscoveredServer): Flow<SocketEvent> = flow {
        var connectedEmitted = false
        var lastKey: String? = null
        var consecutiveFailures = 0

        while (currentCoroutineContext().isActive) {
            val result = fetchLatestRaw(server)
            if (result == null) {
                consecutiveFailures++
                if (consecutiveFailures >= 3) {
                    emit(SocketEvent.Disconnected("HTTP polling unreachable"))
                    break
                }
            } else {
                consecutiveFailures = 0
                if (!connectedEmitted) {
                    connectedEmitted = true
                    Log.i(TAG, "HTTP polling connected to ${server.httpBaseUrl}")
                    emit(SocketEvent.Connected)
                }
                val event = parseMessage(result, server)
                when (event) {
                    is SocketEvent.PhotoReceived -> {
                        val key = "${event.photo.filename}:${event.photo.timestamp}"
                        if (key != lastKey) {
                            lastKey = key
                            emit(event)
                        }
                    }
                    is SocketEvent.FolderEmpty -> {
                        if (lastKey != "EMPTY") {
                            lastKey = "EMPTY"
                            emit(event)
                        }
                    }
                    else -> Unit
                }
            }
            delay(350)
        }
    }

    /**
     * Fetches the latest photo metadata from `GET http://<host>:<port>/api/latest`.
     */
    suspend fun fetchLatestPhoto(server: DiscoveredServer): PhotoUpdate? = withContext(Dispatchers.IO) {
        val body = fetchLatestRaw(server) ?: return@withContext null
        (parseMessage(body, server) as? SocketEvent.PhotoReceived)?.photo
    }

    /**
     * Fetches all photos in the watched folder from `GET http://<host>:<port>/api/photos`.
     */
    suspend fun fetchPhotoHistory(server: DiscoveredServer): List<PhotoUpdate> = withContext(Dispatchers.IO) {
        val request = Request.Builder()
            .url("${server.httpBaseUrl}/api/photos")
            .build()

        runCatching {
            httpClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful) return@use emptyList()
                val body = response.body?.string() ?: return@use emptyList()
                val json = JSONObject(body)
                val array = json.optJSONArray("photos") ?: return@use emptyList()
                buildList {
                    for (i in 0 until array.length()) {
                        val item = array.optJSONObject(i) ?: continue
                        val filename = item.optString("filename", "")
                        val rawUrl = item.optString("url", "")
                        if (filename.isBlank() || rawUrl.isBlank()) continue
                        val timestamp = item.optLong("timestamp", System.currentTimeMillis())
                        val rawThumbUrl = item.optString("thumb_url", "")
                        val fullUrl = resolveUrl(server, rawUrl, timestamp)
                        val thumbUrl = if (rawThumbUrl.isNotBlank()) {
                            resolveUrl(server, rawThumbUrl, timestamp)
                        } else {
                            fullUrl
                        }
                        add(
                            PhotoUpdate(
                                filename = filename,
                                imageUrl = fullUrl,
                                thumbUrl = thumbUrl,
                                timestamp = timestamp
                            )
                        )
                    }
                }
            }
        }.getOrDefault(emptyList())
    }

    /**
     * Deletes a photo (and its paired .txt prompt file) on the PC server.
     */
    suspend fun deletePhoto(server: DiscoveredServer, filename: String): Result<Unit> = withContext(Dispatchers.IO) {
        val encoded = Uri.encode(filename)
        val request = Request.Builder()
            .url("${server.httpBaseUrl}/api/photos/$encoded")
            .delete()
            .build()

        runCatching {
            httpClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    val errText = response.body?.string()?.ifBlank { null } ?: "HTTP ${response.code}"
                    error(errText)
                }
            }
        }
    }

    /**
     * Fetches the paired .txt metadata/prompt sections for a photo.
     */
    suspend fun fetchPhotoMetadata(server: DiscoveredServer, filename: String): Result<PhotoMetadata> =
        withContext(Dispatchers.IO) {
            val encoded = Uri.encode(filename)
            val request = Request.Builder()
                .url("${server.httpBaseUrl}/api/photos/$encoded/meta")
                .build()

            runCatching {
                httpClient.newCall(request).execute().use { response ->
                    if (!response.isSuccessful) {
                        error("HTTP ${response.code}")
                    }
                    val body = response.body?.string() ?: error("Empty response")
                    val json = JSONObject(body)
                    val array = json.optJSONArray("sections")
                    val sections = buildList {
                        if (array != null) {
                            for (i in 0 until array.length()) {
                                val obj = array.optJSONObject(i) ?: continue
                                add(
                                    MetaSection(
                                        title = obj.optString("title", "Prompt"),
                                        content = obj.optString("content", "")
                                    )
                                )
                            }
                        }
                    }
                    PhotoMetadata(
                        exists = json.optBoolean("exists", false),
                        name = json.optString("name", filename.substringBeforeLast('.')),
                        filename = json.optString("filename", filename),
                        raw = json.optString("raw", ""),
                        sections = sections
                    )
                }
            }
        }

    private suspend fun fetchLatestRaw(server: DiscoveredServer): String? = withContext(Dispatchers.IO) {
        val request = Request.Builder()
            .url("${server.httpBaseUrl}/api/latest")
            .build()

        runCatching {
            httpClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    Log.w(TAG, "GET /api/latest failed: HTTP ${response.code}")
                    return@use null
                }
                response.body?.string()
            }
        }.onFailure { e ->
            Log.w(TAG, "GET /api/latest error: ${e.message}")
        }.getOrNull()
    }

    private fun parseMessage(raw: String, server: DiscoveredServer): SocketEvent? {
        return try {
            val json = JSONObject(raw)
            when (json.optString("type")) {
                "photo" -> {
                    val filename = json.optString("filename", "photo.jpg")
                    val rawUrl = json.optString("url", "")
                    if (rawUrl.isBlank()) return null
                    val timestamp = json.optLong("timestamp", System.currentTimeMillis())
                    val rawThumbUrl = json.optString("thumb_url", "")
                    val fullUrl = resolveUrl(server, rawUrl, timestamp)
                    val thumbUrl = if (rawThumbUrl.isNotBlank()) {
                        resolveUrl(server, rawThumbUrl, timestamp)
                    } else {
                        fullUrl
                    }
                    SocketEvent.PhotoReceived(
                        PhotoUpdate(
                            filename = filename,
                            imageUrl = fullUrl,
                            thumbUrl = thumbUrl,
                            timestamp = timestamp
                        )
                    )
                }
                "empty" -> SocketEvent.FolderEmpty
                else -> null
            }
        } catch (e: Exception) {
            Log.w(TAG, "Failed to parse server message: $raw", e)
            null
        }
    }

    private fun resolveUrl(server: DiscoveredServer, rawUrl: String, timestamp: Long): String {
        val base = if (rawUrl.startsWith("http://") || rawUrl.startsWith("https://")) {
            rawUrl
        } else {
            val path = if (rawUrl.startsWith("/")) rawUrl else "/$rawUrl"
            "${server.httpBaseUrl}$path"
        }
        val separator = if (base.contains("?")) "&" else "?"
        return "$base${separator}v=$timestamp"
    }
}
