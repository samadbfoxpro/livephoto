package com.livephoto.viewer.ui

import android.app.Activity
import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.LiveTv
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.WifiFind
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import kotlinx.coroutines.launch
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.livephoto.viewer.model.ConnectionState
import com.livephoto.viewer.model.DiscoveredServer
import com.livephoto.viewer.model.PhotoScaleMode
import com.livephoto.viewer.model.PhotoUpdate
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

enum class AppTab {
    LIVE,
    ALBUM
}

@Composable
internal fun ImmersiveSystemBars(isImmersive: Boolean) {
    val view = LocalView.current
    LaunchedEffect(isImmersive) {
        val window = (view.context as? Activity)?.window ?: return@LaunchedEffect
        val controller = WindowCompat.getInsetsController(window, view)
        controller.systemBarsBehavior =
            WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        if (isImmersive) {
            controller.hide(WindowInsetsCompat.Type.systemBars())
        } else {
            controller.show(WindowInsetsCompat.Type.systemBars())
        }
    }
}

@Composable
fun LivePhotoScreen(viewModel: LivePhotoViewModel) {
    val uiState by viewModel.uiState.collectAsState()
    var activeTab by remember { mutableStateOf(AppTab.LIVE) }
    var isAlbumFullscreen by remember { mutableStateOf(false) }
    var showHud by remember { mutableStateOf(true) }
    var showManualDialog by remember { mutableStateOf(false) }
    var showSettingsSheet by remember { mutableStateOf(false) }
    var photoPendingDelete by remember { mutableStateOf<PhotoUpdate?>(null) }
    var isCurrentPhotoZoomed by remember { mutableStateOf(false) }
    val context = LocalContext.current

    val showBottomBar = when (activeTab) {
        AppTab.LIVE -> showHud
        AppTab.ALBUM -> !isAlbumFullscreen
    }

    if (activeTab == AppTab.LIVE) {
        ImmersiveSystemBars(isImmersive = !showHud && uiState.photos.isNotEmpty())
    }

    Scaffold(
        containerColor = Color.Black,
        bottomBar = {
            Column(modifier = Modifier.fillMaxWidth()) {
                AnimatedVisibility(
                    visible = activeTab == AppTab.LIVE && showHud && uiState.settings.showInfoBar && uiState.currentPhoto != null,
                    enter = fadeIn(tween(260, easing = FastOutSlowInEasing)) + slideInVertically(
                        animationSpec = tween(260, easing = FastOutSlowInEasing),
                        initialOffsetY = { it / 2 }
                    ),
                    exit = fadeOut(tween(240, easing = FastOutSlowInEasing)) + slideOutVertically(
                        animationSpec = tween(240, easing = FastOutSlowInEasing),
                        targetOffsetY = { it / 2 }
                    )
                ) {
                    uiState.currentPhoto?.let { photo ->
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(
                                    Brush.verticalGradient(
                                        colors = listOf(
                                            Color.Transparent,
                                            Color.Black.copy(alpha = 0.65f)
                                        )
                                    )
                                )
                        ) {
                            BottomPhotoBar(
                                photo = photo,
                                currentIndex = uiState.currentIndex,
                                totalCount = uiState.photos.size,
                                isLive = uiState.isViewingLatest,
                                onGoLive = { viewModel.jumpToLatest() }
                            )
                        }
                    }
                }

                AnimatedVisibility(
                    visible = showBottomBar,
                    enter = slideInVertically(
                        animationSpec = tween(260, easing = FastOutSlowInEasing),
                        initialOffsetY = { it }
                    ) + fadeIn(tween(260, easing = FastOutSlowInEasing)),
                    exit = slideOutVertically(
                        animationSpec = tween(240, easing = FastOutSlowInEasing),
                        targetOffsetY = { it }
                    ) + fadeOut(tween(240, easing = FastOutSlowInEasing))
                ) {
                    NavigationBar(
                        containerColor = Color(0xFF121419).copy(alpha = 0.94f),
                        contentColor = Color.White
                    ) {
                        NavigationBarItem(
                            selected = activeTab == AppTab.LIVE,
                            onClick = {
                                activeTab = AppTab.LIVE
                                isAlbumFullscreen = false
                            },
                            icon = { Icon(Icons.Default.LiveTv, contentDescription = null) },
                            label = { Text("نمایش زنده") },
                            colors = NavigationBarItemDefaults.colors(
                                selectedIconColor = Color(0xFF64B5F6),
                                selectedTextColor = Color(0xFF64B5F6),
                                indicatorColor = Color(0xFF1E88E5).copy(alpha = 0.2f),
                                unselectedIconColor = Color.White.copy(alpha = 0.65f),
                                unselectedTextColor = Color.White.copy(alpha = 0.65f)
                            )
                        )
                        NavigationBarItem(
                            selected = activeTab == AppTab.ALBUM,
                            onClick = {
                                activeTab = AppTab.ALBUM
                                viewModel.refreshAlbum()
                            },
                            icon = { Icon(Icons.Default.PhotoLibrary, contentDescription = null) },
                            label = { Text("آلبوم (${uiState.photos.size})") },
                            colors = NavigationBarItemDefaults.colors(
                                selectedIconColor = Color(0xFF64B5F6),
                                selectedTextColor = Color(0xFF64B5F6),
                                indicatorColor = Color(0xFF1E88E5).copy(alpha = 0.2f),
                                unselectedIconColor = Color.White.copy(alpha = 0.65f),
                                unselectedTextColor = Color.White.copy(alpha = 0.65f)
                            )
                        )
                    }
                }
            }
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(bottom = if (activeTab == AppTab.ALBUM && showBottomBar) innerPadding.calculateBottomPadding() else 0.dp)
                .background(Color.Black)
        ) {
            if (activeTab == AppTab.ALBUM) {
                AlbumTabScreen(
                    photos = uiState.photos,
                    scaleMode = uiState.settings.scaleMode,
                    onRefresh = { viewModel.refreshAlbum() },
                    onOpenMetadata = { photo -> viewModel.openPhotoMetadata(photo) },
                    onDeletePhoto = { photo -> photoPendingDelete = photo },
                    onSwitchToLive = {
                        isAlbumFullscreen = false
                        activeTab = AppTab.LIVE
                        viewModel.jumpToLatest()
                    },
                    onFullscreenChanged = { fullscreen ->
                        isAlbumFullscreen = fullscreen
                    }
                )
            } else {
                if (uiState.photos.isNotEmpty()) {
                    val pagerState = rememberPagerState(
                        initialPage = uiState.currentIndex.coerceIn(0, uiState.photos.lastIndex),
                        pageCount = { uiState.photos.size }
                    )

                    // Keep pager synced when ViewModel changes currentIndex (e.g. new photo or Jump to Latest)
                    LaunchedEffect(uiState.currentIndex, uiState.photos.size) {
                        val target = uiState.currentIndex.coerceIn(0, uiState.photos.lastIndex)
                        if (pagerState.currentPage != target && !pagerState.isScrollInProgress) {
                            if (kotlin.math.abs(pagerState.currentPage - target) > 2) {
                                pagerState.scrollToPage(target)
                            } else {
                                pagerState.animateScrollToPage(target)
                            }
                        }
                    }

                    // Report user swipes back to ViewModel
                    LaunchedEffect(pagerState) {
                        snapshotFlow { pagerState.settledPage }.collect { page ->
                            isCurrentPhotoZoomed = false
                            viewModel.onPageSelected(page)
                        }
                    }

                    HorizontalPager(
                        state = pagerState,
                        beyondViewportPageCount = 1,
                        key = { page -> uiState.photos.getOrNull(page)?.let { "${it.filename}_${it.timestamp}" } ?: page },
                        userScrollEnabled = !isCurrentPhotoZoomed,
                        modifier = Modifier.fillMaxSize()
                    ) { page ->
                        val photo = uiState.photos[page]
                        ZoomablePhotoPage(
                            photo = photo,
                            scaleMode = uiState.settings.scaleMode,
                            onSingleTap = { showHud = !showHud },
                            onZoomChanged = { zoomed ->
                                if (page == pagerState.currentPage) {
                                    isCurrentPhotoZoomed = zoomed
                                }
                            }
                        )
                    }
                } else {
                    EmptyOrSearchingView(
                        connectionState = uiState.connectionState,
                        isFolderEmpty = uiState.isFolderEmpty,
                        discoveredServers = uiState.discoveredServers,
                        onSelectServer = { viewModel.connectToServer(it) },
                        onRescan = { viewModel.startAutoDiscovery() },
                        onOpenManualDialog = { showManualDialog = true },
                        onTapBackground = { showHud = !showHud }
                    )
                }

                // Top HUD + New Photo Confirmation Banner
                Box(
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .fillMaxWidth()
                ) {
                    AnimatedVisibility(
                        visible = showHud,
                        enter = fadeIn(tween(220)),
                        exit = fadeOut(tween(220))
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(
                                    Brush.verticalGradient(
                                        colors = listOf(
                                            Color.Black.copy(alpha = 0.6f),
                                            Color.Transparent
                                        )
                                    )
                                )
                                .statusBarsPadding()
                        ) {
                            TopStatusBar(
                                connectionState = uiState.connectionState,
                                showGoLiveChip = uiState.photos.isNotEmpty() && !uiState.isViewingLatest,
                                showPhotoActions = uiState.currentPhoto != null,
                                onGoLive = { viewModel.jumpToLatest() },
                                onMetadataClick = { uiState.currentPhoto?.let { viewModel.openPhotoMetadata(it) } },
                                onDeleteClick = { uiState.currentPhoto?.let { photoPendingDelete = it } },
                                onOpenSettings = { showSettingsSheet = true }
                            )
                        }
                    }

                    AnimatedVisibility(
                        visible = uiState.pendingNewPhoto != null,
                        enter = slideInVertically(initialOffsetY = { -it }) + fadeIn(),
                        exit = slideOutVertically(targetOffsetY = { -it }) + fadeOut(),
                        modifier = Modifier
                            .statusBarsPadding()
                            .padding(top = if (showHud) 62.dp else 8.dp)
                    ) {
                        uiState.pendingNewPhoto?.let { pending ->
                            NewPhotoBanner(
                                photo = pending,
                                onAccept = { viewModel.acceptPendingNewPhoto() },
                                onDismiss = { viewModel.dismissPendingNewPhoto() }
                            )
                        }
                    }
                }
            }
        }
    }

    if (showSettingsSheet) {
        SettingsBottomSheet(
            settings = uiState.settings,
            onUpdateSettings = { viewModel.updateSettings(it) },
            onPreviewSound = { viewModel.previewSound(it) },
            onPreviewVibration = { viewModel.previewVibration() },
            onRescan = { viewModel.startAutoDiscovery() },
            onOpenManualIp = { showManualDialog = true },
            onDismiss = { showSettingsSheet = false }
        )
    }

    if (showManualDialog) {
        ManualServerDialog(
            initialAddress = uiState.savedManualAddress,
            onDismiss = { showManualDialog = false },
            onConnect = { address ->
                if (viewModel.connectManual(address)) {
                    showManualDialog = false
                    true
                } else {
                    false
                }
            }
        )
    }

    photoPendingDelete?.let { targetPhoto ->
        DeletePhotoConfirmDialog(
            photo = targetPhoto,
            onDismiss = { photoPendingDelete = null },
            onConfirm = {
                photoPendingDelete = null
                viewModel.deletePhoto(targetPhoto) { ok, err ->
                    val msg = if (ok) "عکس و فایل متنی حذف شد" else (err ?: "خطا در حذف عکس")
                    Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                }
            }
        )
    }

    if (uiState.metadataState.isOpen) {
        PhotoMetadataDialog(
            state = uiState.metadataState,
            onDismiss = { viewModel.closePhotoMetadata() }
        )
    }
}

@Composable
internal fun ZoomablePhotoPage(
    photo: PhotoUpdate,
    scaleMode: PhotoScaleMode,
    onSingleTap: () -> Unit,
    onZoomChanged: (Boolean) -> Unit
) {
    val scope = rememberCoroutineScope()
    val scaleAnim = remember(photo.imageUrl) { Animatable(1f) }
    val offsetAnim = remember(photo.imageUrl) { Animatable(Offset.Zero, Offset.VectorConverter) }
    var containerSize by remember { mutableStateOf(IntSize.Zero) }

    val contentScale = if (scaleMode == PhotoScaleMode.CROP) {
        ContentScale.Crop
    } else {
        ContentScale.Fit
    }

    fun clampOffset(target: Offset, targetScale: Float): Offset {
        if (targetScale <= 1.01f || containerSize.width == 0 || containerSize.height == 0) {
            return Offset.Zero
        }
        val maxX = (containerSize.width * (targetScale - 1f)) / 2f
        val maxY = (containerSize.height * (targetScale - 1f)) / 2f
        return Offset(
            x = target.x.coerceIn(-maxX, maxX),
            y = target.y.coerceIn(-maxY, maxY)
        )
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .onSizeChanged { containerSize = it }
            .pointerInput(photo.imageUrl) {
                detectTapGestures(
                    onTap = { onSingleTap() },
                    onDoubleTap = { tapOffset ->
                        scope.launch {
                            val animSpecFloat = tween<Float>(durationMillis = 280, easing = FastOutSlowInEasing)
                            val animSpecOffset = tween<Offset>(durationMillis = 280, easing = FastOutSlowInEasing)
                            if (scaleAnim.value > 1.05f) {
                                onZoomChanged(false)
                                launch { scaleAnim.animateTo(1f, animSpecFloat) }
                                launch { offsetAnim.animateTo(Offset.Zero, animSpecOffset) }
                            } else {
                                val targetScale = 2.5f
                                val center = Offset(containerSize.width / 2f, containerSize.height / 2f)
                                val desiredOffset = (center - tapOffset) * (targetScale - 1f)
                                val clamped = clampOffset(desiredOffset, targetScale)
                                onZoomChanged(true)
                                launch { scaleAnim.animateTo(targetScale, animSpecFloat) }
                                launch { offsetAnim.animateTo(clamped, animSpecOffset) }
                            }
                        }
                    }
                )
            }
            .pointerInput(photo.imageUrl) {
                val touchSlop = viewConfiguration.touchSlop
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false)
                    var pastTouchSlop = false
                    var totalPan = 0f

                    do {
                        val event = awaitPointerEvent()
                        val pointerCount = event.changes.count { it.pressed }
                        val currentScale = scaleAnim.value

                        // Only intercept pinch (2+ fingers) or pan while zoomed in (after touch slop);
                        // leave 1-finger unzoomed swipes untouched for HorizontalPager, and taps untouched for detectTapGestures.
                        if (pointerCount >= 2 || currentScale > 1.05f) {
                            val zoomChange = event.calculateZoom()
                            val panChange = event.calculatePan()
                            totalPan += panChange.getDistance()
                            if (pointerCount >= 2 || totalPan > touchSlop) {
                                pastTouchSlop = true
                            }

                            if (pastTouchSlop) {
                                val newScale = (currentScale * zoomChange).coerceIn(1f, 5f)
                                val newOffset = clampOffset(offsetAnim.value + panChange, newScale)
                                onZoomChanged(newScale > 1.05f)
                                scope.launch {
                                    scaleAnim.snapTo(newScale)
                                    offsetAnim.snapTo(newOffset)
                                }
                                event.changes.forEach { it.consume() }
                            }
                        }
                    } while (event.changes.any { it.pressed })
                }
            },
        contentAlignment = Alignment.Center
    ) {
        AsyncImage(
            model = ImageRequest.Builder(LocalContext.current)
                .data(photo.imageUrl)
                .crossfade(120)
                .build(),
            contentDescription = photo.filename,
            contentScale = contentScale,
            onError = { state ->
                android.util.Log.e("LivePhotoImage", "Failed to load ${photo.imageUrl}: ${state.result.throwable}")
            },
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer(
                    scaleX = scaleAnim.value,
                    scaleY = scaleAnim.value,
                    translationX = offsetAnim.value.x,
                    translationY = offsetAnim.value.y
                )
        )
    }
}

@Composable
private fun TopStatusBar(
    connectionState: ConnectionState,
    showGoLiveChip: Boolean,
    showPhotoActions: Boolean,
    onGoLive: () -> Unit,
    onMetadataClick: () -> Unit,
    onDeleteClick: () -> Unit,
    onOpenSettings: () -> Unit
) {
    val (dotColor, statusText) = when (connectionState) {
        is ConnectionState.Searching -> Color(0xFFFFC107) to "در حال جست‌وجوی سرور..."
        is ConnectionState.Connecting -> Color(0xFFFFC107) to "اتصال به ${connectionState.server.displayAddress}"
        is ConnectionState.Connected -> Color(0xFF4CAF50) to "${connectionState.server.name} • ${connectionState.server.displayAddress}"
        is ConnectionState.Reconnecting -> Color(0xFFFF9800) to "تلاش مجدد (${connectionState.attempt})..."
        is ConnectionState.Error -> Color(0xFFF44336) to connectionState.message
    }

    Surface(
        color = Color(0xB810131A),
        shape = RoundedCornerShape(24.dp),
        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.12f)),
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 8.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 14.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(9.dp)
                    .clip(CircleShape)
                    .background(dotColor)
            )
            Spacer(modifier = Modifier.width(10.dp))
            Text(
                text = statusText,
                color = Color.White.copy(alpha = 0.92f),
                style = MaterialTheme.typography.bodyMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            if (showGoLiveChip) {
                Surface(
                    onClick = onGoLive,
                    color = Color(0xFF1E88E5).copy(alpha = 0.28f),
                    border = BorderStroke(1.dp, Color(0xFF64B5F6).copy(alpha = 0.5f)),
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.padding(end = 4.dp)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "لایو",
                            color = Color(0xFF90CAF9),
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowForward,
                            contentDescription = null,
                            tint = Color(0xFF90CAF9),
                            modifier = Modifier.size(14.dp)
                        )
                    }
                }
            }
            if (showPhotoActions) {
                IconButton(onClick = onMetadataClick) {
                    Icon(
                        imageVector = Icons.Default.Description,
                        contentDescription = "اطلاعات و پرامپت",
                        tint = Color(0xFF90CAF9)
                    )
                }
                IconButton(onClick = onDeleteClick) {
                    Icon(
                        imageVector = Icons.Default.DeleteOutline,
                        contentDescription = "حذف عکس",
                        tint = Color(0xFFFF8A80)
                    )
                }
            }
            IconButton(onClick = onOpenSettings) {
                Icon(
                    imageVector = Icons.Default.Settings,
                    contentDescription = "تنظیمات",
                    tint = Color.White.copy(alpha = 0.9f)
                )
            }
        }
    }
}

@Composable
private fun NewPhotoBanner(
    photo: PhotoUpdate,
    onAccept: () -> Unit,
    onDismiss: () -> Unit
) {
    Surface(
        color = Color(0xFF1A2639).copy(alpha = 0.95f),
        shape = RoundedCornerShape(16.dp),
        shadowElevation = 6.dp,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 4.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = Icons.Default.NotificationsActive,
                contentDescription = null,
                tint = Color(0xFF64B5F6),
                modifier = Modifier.size(22.dp)
            )
            Spacer(modifier = Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "عکس جدید اضافه شد",
                    color = Color.White,
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = photo.filename,
                    color = Color.White.copy(alpha = 0.75f),
                    style = MaterialTheme.typography.bodySmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            TextButton(onClick = onDismiss) {
                Text("رد کردن", color = Color.White.copy(alpha = 0.75f))
            }
            Spacer(modifier = Modifier.width(4.dp))
            Button(
                onClick = onAccept,
                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF1E88E5))
            ) {
                Text("نمایش")
            }
        }
    }
}

@Composable
private fun BottomPhotoBar(
    photo: PhotoUpdate,
    currentIndex: Int,
    totalCount: Int,
    isLive: Boolean,
    onGoLive: () -> Unit
) {
    val timeText = remember(photo.timestamp) {
        SimpleDateFormat("HH:mm:ss", Locale.getDefault()).format(Date(photo.timestamp))
    }

    Surface(
        color = Color(0xB810131A),
        shape = RoundedCornerShape(18.dp),
        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.12f)),
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp, vertical = 10.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = photo.filename,
                color = Color.White.copy(alpha = 0.95f),
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            Spacer(modifier = Modifier.width(10.dp))
            Surface(
                onClick = { if (!isLive) onGoLive() },
                color = if (isLive) Color(0xFF2E7D32).copy(alpha = 0.3f) else Color.White.copy(alpha = 0.1f),
                shape = RoundedCornerShape(10.dp)
            ) {
                Text(
                    text = if (isLive) "LIVE • ${currentIndex + 1}/$totalCount" else "${currentIndex + 1}/$totalCount",
                    color = if (isLive) Color(0xFF81C784) else Color.White.copy(alpha = 0.9f),
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                )
            }
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = timeText,
                color = Color.White.copy(alpha = 0.6f),
                style = MaterialTheme.typography.bodySmall
            )
        }
    }
}

@Composable
private fun EmptyOrSearchingView(
    connectionState: ConnectionState,
    isFolderEmpty: Boolean,
    discoveredServers: List<DiscoveredServer>,
    onSelectServer: (DiscoveredServer) -> Unit,
    onRescan: () -> Unit,
    onOpenManualDialog: () -> Unit,
    onTapBackground: () -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    colors = listOf(Color(0xFF0E121B), Color(0xFF050608))
                )
            )
            .clickable(onClick = onTapBackground)
            .padding(24.dp),
        contentAlignment = Alignment.Center
    ) {
        Surface(
            color = Color(0xFF141822),
            shape = RoundedCornerShape(24.dp),
            border = BorderStroke(1.dp, Color.White.copy(alpha = 0.1f)),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
                modifier = Modifier.padding(24.dp)
            ) {
                if (connectionState is ConnectionState.Searching || connectionState is ConnectionState.Connecting) {
                    CircularProgressIndicator(
                        color = Color(0xFF64B5F6),
                        strokeWidth = 3.dp,
                        modifier = Modifier.size(46.dp)
                    )
                } else {
                    Surface(
                        color = Color(0xFF1E88E5).copy(alpha = 0.15f),
                        shape = CircleShape,
                        modifier = Modifier.size(64.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = if (isFolderEmpty) Icons.Default.PhotoLibrary else Icons.Default.WifiFind,
                                contentDescription = null,
                                tint = Color(0xFF90CAF9),
                                modifier = Modifier.size(32.dp)
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(18.dp))

                val title = when {
                    isFolderEmpty -> "متصل شد — در انتظار عکس"
                    connectionState is ConnectionState.Searching -> "در حال جست‌وجوی سرور..."
                    connectionState is ConnectionState.Connecting -> "در حال اتصال به ${connectionState.server.name}..."
                    connectionState is ConnectionState.Reconnecting -> "تلاش مجدد برای اتصال به ${connectionState.server.displayAddress}..."
                    else -> "LivePhoto Viewer"
                }

                val subtitle = when {
                    isFolderEmpty -> "عکسی داخل پوشه کامپیوتر قرار دهید تا خودکار اینجا نمایش داده شود."
                    connectionState is ConnectionState.Searching -> "مطمئن شوید گوشی و کامپیوتر به یک وای‌فای متصل هستند و سرور روی سیستم روشن است."
                    else -> "در حال برقراری ارتباط زنده..."
                }

                Text(
                    text = title,
                    color = Color.White,
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.SemiBold,
                    textAlign = TextAlign.Center
                )

                Spacer(modifier = Modifier.height(8.dp))

                Text(
                    text = subtitle,
                    color = Color.White.copy(alpha = 0.68f),
                    style = MaterialTheme.typography.bodyMedium,
                    textAlign = TextAlign.Center
                )

                if (discoveredServers.isNotEmpty() && connectionState !is ConnectionState.Connected) {
                    Spacer(modifier = Modifier.height(18.dp))
                    discoveredServers.forEach { server ->
                        OutlinedButton(
                            onClick = { onSelectServer(server) },
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 4.dp)
                        ) {
                            Text("${server.name} (${server.displayAddress})", color = Color.White)
                        }
                    }
                }

                Spacer(modifier = Modifier.height(22.dp))

                Row(
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    OutlinedButton(
                        onClick = onRescan,
                        shape = RoundedCornerShape(14.dp),
                        contentPadding = PaddingValues(vertical = 12.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("جست‌وجوی مجدد", color = Color.White)
                    }
                    Button(
                        onClick = onOpenManualDialog,
                        shape = RoundedCornerShape(14.dp),
                        contentPadding = PaddingValues(vertical = 12.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("ورود دستی IP")
                    }
                }
            }
        }
    }
}

@Composable
private fun ManualServerDialog(
    initialAddress: String,
    onDismiss: () -> Unit,
    onConnect: (String) -> Boolean
) {
    var text by remember { mutableStateOf(initialAddress.ifBlank { "192.168.0." }) }
    var isError by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("اتصال دستی به سرور") },
        text = {
            Column {
                Text(
                    text = "آدرس IP و پورت سیستم را وارد کنید (مثلاً 192.168.0.130:8765):",
                    style = MaterialTheme.typography.bodySmall
                )
                Spacer(modifier = Modifier.height(10.dp))
                OutlinedTextField(
                    value = text,
                    onValueChange = {
                        text = it
                        isError = false
                    },
                    singleLine = true,
                    isError = isError,
                    label = { Text("IP:Port") },
                    placeholder = { Text("192.168.0.130:8765") }
                )
                if (isError) {
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "لطفاً یک آدرس معتبر وارد کنید",
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.labelSmall
                    )
                }
            }
        },
        confirmButton = {
            Button(onClick = {
                if (!onConnect(text)) {
                    isError = true
                }
            }) {
                Text("اتصال")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("انصراف")
            }
        }
    )
}

@Composable
private fun DeletePhotoConfirmDialog(
    photo: PhotoUpdate,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("حذف عکس و پرامپت") },
        text = {
            Text(
                text = "آیا مطمئن هستید که می‌خواهید «${photo.filename}» و فایل متنی جفت آن را برای همیشه از کامپیوتر حذف کنید؟",
                style = MaterialTheme.typography.bodyMedium
            )
        },
        confirmButton = {
            Button(
                onClick = onConfirm,
                colors = ButtonDefaults.buttonColors(
                    containerColor = Color(0xFFD32F2F),
                    contentColor = Color.White
                )
            ) {
                Text("حذف")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("انصراف")
            }
        }
    )
}
