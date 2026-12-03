package com.mateof.tfm.ui.screens.player

import android.graphics.Bitmap
import android.os.Build
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.QueueMusic
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Repeat
import androidx.compose.material.icons.filled.RepeatOne
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material.icons.outlined.Bedtime
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Forward10
import androidx.compose.material.icons.outlined.Replay10
import androidx.compose.material.icons.outlined.Speed
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.navigation.NavHostController
import androidx.palette.graphics.Palette
import coil.ImageLoader
import coil.compose.AsyncImage
import coil.request.ImageRequest
import coil.request.SuccessResult
import com.mateof.tfm.core.Format
import com.mateof.tfm.data.repo.PlayerDataRepository
import com.mateof.tfm.playback.PlayerConnection
import com.mateof.tfm.playback.TrackExtras
import com.mateof.tfm.ui.components.Artwork
import com.mateof.tfm.ui.components.EqualizerBars
import com.mateof.tfm.ui.components.artworkModel
import com.mateof.tfm.ui.theme.TfmTheme
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.inject.Inject

@HiltViewModel
class PlayerViewModel @Inject constructor(
    val connection: PlayerConnection,
    private val playerData: PlayerDataRepository
) : ViewModel() {
    val favoriteKeys = playerData.favoriteKeys
    val sleepAt = connection.sleepAt
    val favoritesSupported: Boolean get() = playerData.supported

    fun toggleFavorite(item: MediaItem?, durationMs: Long) {
        val track = item?.let { TrackExtras.toPlayerTrack(it, durationMs) } ?: return
        viewModelScope.launch { playerData.toggleFavorite(track) }
    }
}

private val SPEEDS = listOf(0.5f, 0.75f, 1f, 1.25f, 1.5f, 1.75f, 2f)
private val SLEEP_MINUTES = listOf(15, 30, 45, 60, 90)

/** Dominant colour of the cover, to tint the player background. */
@Composable
private fun rememberCoverColor(model: Any?): Color? {
    val context = LocalContext.current
    var color by remember(model) { mutableStateOf<Color?>(null) }
    LaunchedEffect(model) {
        if (model == null) return@LaunchedEffect
        val bitmap = withContext(Dispatchers.IO) {
            val request = ImageRequest.Builder(context).data(model).allowHardware(false).size(128).build()
            (coil.Coil.imageLoader(context).execute(request) as? SuccessResult)
                ?.drawable?.let { (it as? android.graphics.drawable.BitmapDrawable)?.bitmap }
        } ?: return@LaunchedEffect
        color = withContext(Dispatchers.Default) { paletteColor(bitmap) }
    }
    return color
}

private fun paletteColor(bitmap: Bitmap): Color? {
    val p = Palette.from(bitmap).maximumColorCount(16).generate()
    val swatch = p.vibrantSwatch ?: p.darkVibrantSwatch ?: p.dominantSwatch ?: p.mutedSwatch
    return swatch?.rgb?.let { Color(it) }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PlayerScreen(navController: NavHostController, vm: PlayerViewModel = hiltViewModel()) {
    val controller by vm.connection.controller.collectAsStateWithLifecycle()
    val nowPlaying by vm.connection.nowPlaying.collectAsStateWithLifecycle()
    val favoriteKeys by vm.favoriteKeys.collectAsStateWithLifecycle()
    val sleepAt by vm.sleepAt.collectAsStateWithLifecycle()
    val player = controller ?: run {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text("Conectando con el reproductor…")
        }
        return
    }

    var isPlaying by remember { mutableStateOf(player.isPlaying) }
    var duration by remember { mutableLongStateOf(player.duration.coerceAtLeast(0)) }
    var position by remember { mutableLongStateOf(player.currentPosition) }
    var shuffle by remember { mutableStateOf(player.shuffleModeEnabled) }
    var repeatMode by remember { mutableIntStateOf(player.repeatMode) }
    var speed by remember { mutableFloatStateOf(player.playbackParameters.speed) }
    var queueVersion by remember { mutableIntStateOf(0) }
    var currentIndex by remember { mutableIntStateOf(player.currentMediaItemIndex) }
    var dragging by remember { mutableStateOf(false) }
    var dragValue by remember { mutableFloatStateOf(0f) }
    var showQueue by remember { mutableStateOf(false) }
    var showSpeed by remember { mutableStateOf(false) }
    var showSleep by remember { mutableStateOf(false) }
    val haptics = LocalHapticFeedback.current

    LaunchedEffect(player) {
        val listener = object : Player.Listener {
            override fun onEvents(p: Player, events: Player.Events) {
                isPlaying = p.isPlaying
                duration = p.duration.coerceAtLeast(0)
                shuffle = p.shuffleModeEnabled
                repeatMode = p.repeatMode
                speed = p.playbackParameters.speed
                currentIndex = p.currentMediaItemIndex
                if (events.contains(Player.EVENT_TIMELINE_CHANGED)) queueVersion++
            }
        }
        player.addListener(listener)
        try {
            while (true) {
                if (!dragging) position = player.currentPosition
                duration = player.duration.coerceAtLeast(0)
                delay(400)
            }
        } finally {
            player.removeListener(listener)
        }
    }

    val cover = artworkModel(nowPlaying.artworkData, nowPlaying.artworkUri)
    val coverColor = rememberCoverColor(cover)
    val tint by animateColorAsState(
        coverColor ?: MaterialTheme.colorScheme.primary,
        animationSpec = tween(900),
        label = "coverTint"
    )
    val artScale by animateFloatAsState(
        if (isPlaying) 1f else 0.86f,
        animationSpec = TfmTheme.bouncy(),
        label = "artScale"
    )
    val currentItem = player.currentMediaItem
    val isFavorite = nowPlaying.mediaId != null && nowPlaying.mediaId in favoriteKeys
    val channelName = currentItem?.mediaMetadata?.extras?.getString(TrackExtras.CHANNEL_NAME)

    Box(
        Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        // Blurred cover behind everything (Android 12+), then a wash of its colour.
        if (cover != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            AsyncImage(
                model = cover,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .fillMaxSize()
                    .blur(60.dp)
                    .graphicsLayer { alpha = 0.45f }
            )
        }
        Box(
            Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        0f to tint.copy(alpha = 0.55f),
                        0.55f to MaterialTheme.colorScheme.background.copy(alpha = 0.75f),
                        1f to MaterialTheme.colorScheme.background
                    )
                )
        )

        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(horizontal = 24.dp)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = { navController.popBackStack() }) {
                    Icon(Icons.Filled.KeyboardArrowDown, "Cerrar", modifier = Modifier.size(30.dp))
                }
                Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        "REPRODUCIENDO",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    if (!channelName.isNullOrBlank()) {
                        Text(
                            channelName,
                            style = MaterialTheme.typography.labelLarge,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                IconButton(onClick = { showQueue = true }) {
                    Icon(Icons.AutoMirrored.Filled.QueueMusic, "Cola")
                }
            }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                contentAlignment = Alignment.Center
            ) {
                Artwork(
                    model = cover,
                    iconSize = 96.dp,
                    shape = RoundedCornerShape(28.dp),
                    modifier = Modifier
                        .fillMaxWidth(0.86f)
                        .aspectRatio(1f)
                        .scale(artScale)
                        .shadow(28.dp, RoundedCornerShape(28.dp), ambientColor = tint, spotColor = tint)
                )
            }

            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    AnimatedContent(
                        targetState = nowPlaying.title ?: "—",
                        transitionSpec = { fadeIn(tween(300)) togetherWith fadeOut(tween(200)) },
                        label = "title"
                    ) { t ->
                        Text(
                            t,
                            style = MaterialTheme.typography.headlineSmall,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            modifier = Modifier.basicMarquee()
                        )
                    }
                    Text(
                        nowPlaying.artist ?: "",
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                if (vm.favoritesSupported && nowPlaying.mediaId?.let { it.startsWith("channel:") || it.startsWith("local:") } == true) {
                    val heartScale by animateFloatAsState(
                        if (isFavorite) 1.15f else 1f,
                        animationSpec = TfmTheme.bouncy(),
                        label = "heart"
                    )
                    IconButton(onClick = {
                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                        vm.toggleFavorite(currentItem, duration)
                    }) {
                        Icon(
                            if (isFavorite) Icons.Filled.Favorite else Icons.Filled.FavoriteBorder,
                            contentDescription = if (isFavorite) "Quitar de favoritas" else "Añadir a favoritas",
                            tint = if (isFavorite) Color(0xFFFF5C8A) else MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.size(28.dp).scale(heartScale)
                        )
                    }
                }
            }

            Spacer(Modifier.height(10.dp))

            Slider(
                value = if (dragging) dragValue
                else if (duration > 0) position.toFloat() / duration else 0f,
                onValueChange = { dragging = true; dragValue = it },
                onValueChangeFinished = {
                    if (duration > 0) player.seekTo((dragValue * duration).toLong())
                    position = (dragValue * duration).toLong()
                    dragging = false
                },
                colors = SliderDefaults.colors(
                    thumbColor = MaterialTheme.colorScheme.onSurface,
                    activeTrackColor = tint,
                    inactiveTrackColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.15f)
                ),
                modifier = Modifier.fillMaxWidth()
            )
            Row(modifier = Modifier.fillMaxWidth()) {
                Text(
                    Format.duration(if (dragging) (dragValue * duration).toLong() else position),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.weight(1f))
                Text(
                    "-" + Format.duration((duration - position).coerceAtLeast(0)),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 8.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = { player.shuffleModeEnabled = !shuffle }) {
                    Icon(
                        Icons.Filled.Shuffle,
                        "Aleatorio",
                        tint = if (shuffle) tint else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                IconButton(onClick = { player.seekToPreviousMediaItem() }) {
                    Icon(Icons.Filled.SkipPrevious, "Anterior", modifier = Modifier.size(38.dp))
                }
                Box(
                    Modifier
                        .size(76.dp)
                        .shadow(18.dp, CircleShape, ambientColor = tint, spotColor = tint)
                        .clip(CircleShape)
                        .background(Brush.linearGradient(listOf(tint, MaterialTheme.colorScheme.secondary)))
                        .clickable {
                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            if (isPlaying) player.pause() else player.play()
                        },
                    contentAlignment = Alignment.Center
                ) {
                    AnimatedContent(
                        targetState = isPlaying,
                        transitionSpec = { (scaleIn() + fadeIn()) togetherWith (scaleOut() + fadeOut()) },
                        label = "play"
                    ) { playing ->
                        Icon(
                            if (playing) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                            if (playing) "Pausa" else "Reproducir",
                            tint = Color.White,
                            modifier = Modifier.size(42.dp)
                        )
                    }
                }
                IconButton(onClick = { player.seekToNextMediaItem() }) {
                    Icon(Icons.Filled.SkipNext, "Siguiente", modifier = Modifier.size(38.dp))
                }
                IconButton(onClick = {
                    player.repeatMode = when (repeatMode) {
                        Player.REPEAT_MODE_OFF -> Player.REPEAT_MODE_ALL
                        Player.REPEAT_MODE_ALL -> Player.REPEAT_MODE_ONE
                        else -> Player.REPEAT_MODE_OFF
                    }
                }) {
                    Icon(
                        if (repeatMode == Player.REPEAT_MODE_ONE) Icons.Filled.RepeatOne else Icons.Filled.Repeat,
                        "Repetir",
                        tint = if (repeatMode != Player.REPEAT_MODE_OFF) tint
                        else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(bottom = 12.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = { player.seekTo((player.currentPosition - 10_000).coerceAtLeast(0)) }) {
                    Icon(Icons.Outlined.Replay10, "Atrás 10 segundos")
                }
                Box {
                    AssistChip(
                        onClick = { showSpeed = true },
                        label = { Text(formatSpeed(speed)) },
                        leadingIcon = { Icon(Icons.Outlined.Speed, null, Modifier.size(18.dp)) },
                        colors = AssistChipDefaults.assistChipColors(
                            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.6f)
                        )
                    )
                    DropdownMenu(expanded = showSpeed, onDismissRequest = { showSpeed = false }) {
                        SPEEDS.forEach { s ->
                            DropdownMenuItem(
                                text = { Text(formatSpeed(s), fontWeight = if (s == speed) FontWeight.Bold else null) },
                                onClick = { vm.connection.setSpeed(s); showSpeed = false }
                            )
                        }
                    }
                }
                Box {
                    val remaining = sleepAt?.let { ((it - System.currentTimeMillis()) / 60_000L).coerceAtLeast(0) + 1 }
                    AssistChip(
                        onClick = { showSleep = true },
                        label = { Text(if (remaining != null) "$remaining min" else "Dormir") },
                        leadingIcon = { Icon(Icons.Outlined.Bedtime, null, Modifier.size(18.dp)) },
                        colors = AssistChipDefaults.assistChipColors(
                            containerColor = if (sleepAt != null) tint.copy(alpha = 0.3f)
                            else MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.6f)
                        )
                    )
                    DropdownMenu(expanded = showSleep, onDismissRequest = { showSleep = false }) {
                        SLEEP_MINUTES.forEach { m ->
                            DropdownMenuItem(
                                text = { Text("$m minutos") },
                                onClick = { vm.connection.setSleepTimer(m); showSleep = false }
                            )
                        }
                        if (sleepAt != null) {
                            DropdownMenuItem(
                                text = { Text("Cancelar temporizador") },
                                onClick = { vm.connection.cancelSleepTimer(); showSleep = false }
                            )
                        }
                    }
                }
                IconButton(onClick = { player.seekTo((player.currentPosition + 10_000).let { if (duration > 0) it.coerceAtMost(duration) else it }) }) {
                    Icon(Icons.Outlined.Forward10, "Adelante 10 segundos")
                }
            }
        }
    }

    if (showQueue) {
        ModalBottomSheet(onDismissRequest = { showQueue = false }) {
            QueueSheet(player, queueVersion, currentIndex)
        }
    }
}

private fun formatSpeed(s: Float): String =
    if (s == s.toInt().toFloat()) "${s.toInt()}×" else "${s}×"

@Composable
private fun QueueSheet(player: Player, version: Int, currentIndex: Int) {
    val items = remember(version, player.mediaItemCount) {
        (0 until player.mediaItemCount).map { player.getMediaItemAt(it) }
    }
    val listState = rememberLazyListState(initialFirstVisibleItemIndex = (currentIndex - 2).coerceAtLeast(0))
    Text(
        "Cola · ${items.size}",
        style = MaterialTheme.typography.titleMedium,
        modifier = Modifier.padding(horizontal = 24.dp, vertical = 8.dp)
    )
    LazyColumn(state = listState, modifier = Modifier.fillMaxWidth().height(480.dp)) {
        itemsIndexed(items, key = { i, item -> "$i:${item.mediaId}" }) { index, item ->
            val current = index == currentIndex
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .animateItem()
                    .clickable { player.seekTo(index, 0) }
                    .background(if (current) MaterialTheme.colorScheme.primary.copy(alpha = 0.12f) else Color.Transparent)
                    .padding(horizontal = 20.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Artwork(
                    model = item.mediaMetadata.artworkUri,
                    modifier = Modifier.size(40.dp),
                    shape = RoundedCornerShape(10.dp),
                    iconSize = 18.dp
                )
                Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                    Text(
                        item.mediaMetadata.title?.toString() ?: "Pista",
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = if (current) FontWeight.Bold else null,
                        color = if (current) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    item.mediaMetadata.artist?.let {
                        Text(
                            it.toString(),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                if (current) {
                    EqualizerBars(animate = player.isPlaying)
                    Spacer(Modifier.width(8.dp))
                } else {
                    IconButton(onClick = { player.removeMediaItem(index) }, modifier = Modifier.size(32.dp)) {
                        Icon(Icons.Outlined.Close, "Quitar de la cola", Modifier.size(18.dp))
                    }
                }
            }
        }
    }
    Spacer(Modifier.height(24.dp))
}
