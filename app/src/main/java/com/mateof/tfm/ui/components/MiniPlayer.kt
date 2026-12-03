package com.mateof.tfm.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.outlined.Audiotrack
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.media3.common.Player
import coil.compose.SubcomposeAsyncImage
import com.mateof.tfm.playback.NowPlaying
import com.mateof.tfm.ui.theme.TfmTheme
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.nio.ByteBuffer
import kotlin.math.abs
import kotlin.math.roundToInt

/** What Coil should load for the current cover: the embedded picture first, then the thumbnail URL. */
fun artworkModel(data: ByteArray?, uri: android.net.Uri?): Any? =
    data?.let { ByteBuffer.wrap(it) } ?: uri

/** Cover art with a gradient placeholder. */
@Composable
fun Artwork(
    model: Any?,
    modifier: Modifier = Modifier,
    shape: androidx.compose.ui.graphics.Shape = MaterialTheme.shapes.small,
    iconSize: androidx.compose.ui.unit.Dp = 22.dp
) {
    val placeholder = @Composable {
        Box(
            Modifier
                .fillMaxSize()
                .background(TfmTheme.colors.accent),
            contentAlignment = Alignment.Center
        ) {
            Icon(Icons.Outlined.Audiotrack, null, tint = Color.White.copy(alpha = 0.9f), modifier = Modifier.size(iconSize))
        }
    }
    Box(modifier.clip(shape)) {
        if (model == null) placeholder() else SubcomposeAsyncImage(
            model = model,
            contentDescription = null,
            contentScale = androidx.compose.ui.layout.ContentScale.Crop,
            loading = { placeholder() },
            error = { placeholder() },
            modifier = Modifier.fillMaxSize()
        )
    }
}

/**
 * Floating card above the navigation bar: cover, title, play/pause, next and
 * a progress line. Swipe it sideways to change track.
 */
@Composable
fun MiniPlayer(
    nowPlaying: NowPlaying,
    player: Player?,
    onToggle: () -> Unit,
    onNext: () -> Unit,
    onPrevious: () -> Unit,
    onOpen: () -> Unit,
    onClose: () -> Unit
) {
    var progress by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(player, nowPlaying.mediaId) {
        while (player != null) {
            val d = player.duration
            progress = if (d > 0) player.currentPosition.toFloat() / d else 0f
            delay(500)
        }
    }
    val haptics = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val dragX = remember { Animatable(0f) }

    Surface(
        shape = RoundedCornerShape(22.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        tonalElevation = 6.dp,
        shadowElevation = 10.dp,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 10.dp, vertical = 6.dp)
            .offset { IntOffset(dragX.value.roundToInt(), 0) }
            .pointerInput(nowPlaying.mediaId) {
                detectHorizontalDragGestures(
                    onDragEnd = {
                        val x = dragX.value
                        scope.launch {
                            if (abs(x) > size.width / 4) {
                                haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                if (x < 0) onNext() else onPrevious()
                            }
                            dragX.animateTo(0f, TfmTheme.bouncy())
                        }
                    },
                    onHorizontalDrag = { change, amount ->
                        change.consume()
                        scope.launch { dragX.snapTo(dragX.value + amount * 0.6f) }
                    }
                )
            }
    ) {
        Column {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(onClick = onOpen)
                    .padding(start = 8.dp, end = 4.dp, top = 8.dp, bottom = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Artwork(
                    model = artworkModel(nowPlaying.artworkData, nowPlaying.artworkUri),
                    modifier = Modifier.size(44.dp),
                    shape = RoundedCornerShape(12.dp)
                )
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .padding(horizontal = 12.dp)
                ) {
                    AnimatedContent(
                        targetState = nowPlaying.title ?: "Reproduciendo",
                        transitionSpec = { fadeIn() togetherWith fadeOut() },
                        label = "miniTitle"
                    ) { t ->
                        Text(
                            text = t,
                            style = MaterialTheme.typography.titleSmall,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    if (!nowPlaying.artist.isNullOrBlank()) {
                        Text(
                            text = nowPlaying.artist,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                Box(
                    Modifier
                        .size(40.dp)
                        .clip(CircleShape)
                        .background(TfmTheme.colors.brand)
                        .clickable(onClick = onToggle),
                    contentAlignment = Alignment.Center
                ) {
                    AnimatedContent(
                        targetState = nowPlaying.isPlaying,
                        transitionSpec = { (scaleIn() + fadeIn()) togetherWith (scaleOut() + fadeOut()) },
                        label = "miniPlay"
                    ) { playing ->
                        Icon(
                            if (playing) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                            contentDescription = if (playing) "Pausa" else "Reproducir",
                            tint = Color.White
                        )
                    }
                }
                IconButton(onClick = onNext) {
                    Icon(Icons.Filled.SkipNext, contentDescription = "Siguiente")
                }
                IconButton(onClick = onClose, modifier = Modifier.size(36.dp)) {
                    Icon(
                        Icons.Filled.Close,
                        contentDescription = "Cerrar",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
            ProgressLine(
                progress = progress,
                height = 3.dp,
                track = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f),
                brush = Brush.horizontalGradient(
                    listOf(MaterialTheme.colorScheme.primary, MaterialTheme.colorScheme.secondary)
                ),
                modifier = Modifier.padding(horizontal = 14.dp).padding(bottom = 6.dp)
            )
        }
    }
}
