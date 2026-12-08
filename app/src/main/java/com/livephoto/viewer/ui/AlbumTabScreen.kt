package com.livephoto.viewer.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.PlayCircleOutline
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.livephoto.viewer.model.PhotoScaleMode
import com.livephoto.viewer.model.PhotoUpdate

@Composable
fun AlbumTabScreen(
    photos: List<PhotoUpdate>,
    scaleMode: PhotoScaleMode,
    onRefresh: () -> Unit,
    onOpenMetadata: (PhotoUpdate) -> Unit,
    onDeletePhoto: (PhotoUpdate) -> Unit,
    onSwitchToLive: () -> Unit,
    onFullscreenChanged: (Boolean) -> Unit
) {
    // Index in chronological `photos` list when opened fullscreen, or null for grid view
    var openPhotoIndex by remember { mutableStateOf<Int?>(null) }

    val closeViewer = {
        openPhotoIndex = null
        onFullscreenChanged(false)
    }

    if (openPhotoIndex != null && photos.isNotEmpty()) {
        BackHandler {
            closeViewer()
        }

        val initial = openPhotoIndex!!.coerceIn(0, photos.lastIndex)
        AlbumFullscreenViewer(
            photos = photos,
            initialIndex = initial,
            scaleMode = scaleMode,
            onBackToGrid = closeViewer,
            onOpenMetadata = onOpenMetadata,
            onDeletePhoto = onDeletePhoto,
            onSwitchToLive = {
                closeViewer()
                onSwitchToLive()
            }
        )
    } else {
        AlbumGridView(
            photos = photos,
            onPhotoClick = { chronologicalIndex ->
                openPhotoIndex = chronologicalIndex
                onFullscreenChanged(true)
            },
            onRefresh = onRefresh,
            onSwitchToLive = onSwitchToLive
        )
    }
}

@Composable
private fun AlbumGridView(
    photos: List<PhotoUpdate>,
    onPhotoClick: (Int) -> Unit,
    onRefresh: () -> Unit,
    onSwitchToLive: () -> Unit
) {
    // Show newest photos first in the grid, keeping their original chronological index
    val indexedNewestFirst = remember(photos) {
        photos.mapIndexed { idx, photo -> idx to photo }.reversed()
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF0E1014))
            .statusBarsPadding()
    ) {
        // Header
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "آلبوم پوشه",
                    color = Color.White,
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = "${photos.size} عکس",
                    color = Color.White.copy(alpha = 0.65f),
                    style = MaterialTheme.typography.bodySmall
                )
            }

            IconButton(onClick = onRefresh) {
                Icon(
                    imageVector = Icons.Default.Refresh,
                    contentDescription = "به‌روزرسانی آلبوم",
                    tint = Color.White
                )
            }

            Spacer(modifier = Modifier.width(4.dp))

            Button(
                onClick = onSwitchToLive,
                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF1E88E5)),
                shape = RoundedCornerShape(20.dp),
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.PlayCircleOutline,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text("حالت لایو")
            }
        }

        if (photos.isEmpty()) {
            Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(
                        imageVector = Icons.Default.PhotoLibrary,
                        contentDescription = null,
                        tint = Color.White.copy(alpha = 0.5f),
                        modifier = Modifier.size(56.dp)
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                    Text(
                        text = "هنوز عکسی در پوشه نیست",
                        color = Color.White.copy(alpha = 0.75f),
                        style = MaterialTheme.typography.bodyLarge
                    )
                }
            }
        } else {
            LazyVerticalGrid(
                columns = GridCells.Fixed(3),
                contentPadding = PaddingValues(horizontal = 6.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
                modifier = Modifier.fillMaxSize()
            ) {
                items(
                    items = indexedNewestFirst,
                    key = { (idx, photo) -> "${idx}_${photo.filename}_${photo.timestamp}" }
                ) { (chronologicalIndex, photo) ->
                    val isNewest = chronologicalIndex == photos.lastIndex
                    Box(
                        modifier = Modifier
                            .aspectRatio(1f)
                            .clip(RoundedCornerShape(8.dp))
                            .background(Color(0xFF1A1D24))
                            .clickable { onPhotoClick(chronologicalIndex) }
                    ) {
                        AsyncImage(
                            model = ImageRequest.Builder(LocalContext.current)
                                .data(photo.thumbUrl)
                                .crossfade(120)
                                .build(),
                            contentDescription = photo.filename,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize()
                        )
                        if (isNewest) {
                            Surface(
                                color = Color(0xFF2E7D32).copy(alpha = 0.9f),
                                shape = RoundedCornerShape(6.dp),
                                modifier = Modifier
                                    .align(Alignment.TopStart)
                                    .padding(5.dp)
                            ) {
                                Text(
                                    text = "LIVE",
                                    color = Color.White,
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AlbumFullscreenViewer(
    photos: List<PhotoUpdate>,
    initialIndex: Int,
    scaleMode: PhotoScaleMode,
    onBackToGrid: () -> Unit,
    onOpenMetadata: (PhotoUpdate) -> Unit,
    onDeletePhoto: (PhotoUpdate) -> Unit,
    onSwitchToLive: () -> Unit
) {
    val pagerState = rememberPagerState(
        initialPage = initialIndex,
        pageCount = { photos.size }
    )
    var showOverlay by remember { mutableStateOf(true) }
    var isCurrentZoomed by remember { mutableStateOf(false) }

    ImmersiveSystemBars(isImmersive = !showOverlay)

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
    ) {
        HorizontalPager(
            state = pagerState,
            beyondViewportPageCount = 1,
            userScrollEnabled = !isCurrentZoomed,
            modifier = Modifier.fillMaxSize()
        ) { page ->
            val photo = photos[page]
            ZoomablePhotoPage(
                photo = photo,
                scaleMode = scaleMode,
                onSingleTap = { showOverlay = !showOverlay },
                onZoomChanged = { zoomed ->
                    if (page == pagerState.currentPage) {
                        isCurrentZoomed = zoomed
                    }
                }
            )
        }

        AnimatedVisibility(
            visible = showOverlay,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier
                .align(Alignment.TopCenter)
                .statusBarsPadding()
        ) {
            val currentPhoto = photos.getOrNull(pagerState.currentPage)
            Surface(
                color = Color.Black.copy(alpha = 0.7f),
                shape = RoundedCornerShape(20.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 8.dp)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 6.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(onClick = onBackToGrid) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "بازگشت به آلبوم",
                            tint = Color.White
                        )
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = currentPhoto?.filename ?: "",
                            color = Color.White,
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Medium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "${pagerState.currentPage + 1} از ${photos.size} (برای ورق زدن بکشید)",
                            color = Color.White.copy(alpha = 0.7f),
                            style = MaterialTheme.typography.labelSmall
                        )
                    }
                    if (currentPhoto != null) {
                        IconButton(onClick = { onOpenMetadata(currentPhoto) }) {
                            Icon(
                                imageVector = Icons.Default.Description,
                                contentDescription = "اطلاعات و پرامپت",
                                tint = Color(0xFF90CAF9)
                            )
                        }
                        IconButton(onClick = { onDeletePhoto(currentPhoto) }) {
                            Icon(
                                imageVector = Icons.Default.DeleteOutline,
                                contentDescription = "حذف عکس",
                                tint = Color(0xFFFF8A80)
                            )
                        }
                    }
                    Button(
                        onClick = onSwitchToLive,
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF1E88E5)),
                        shape = RoundedCornerShape(16.dp),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                        modifier = Modifier.padding(end = 6.dp)
                    ) {
                        Text("حالت لایو", style = MaterialTheme.typography.labelMedium)
                    }
                }
            }
        }
    }
}
