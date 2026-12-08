package com.mateof.tfm.ui.screens.video

import androidx.compose.runtime.LaunchedEffect
import androidx.compose.material.icons.outlined.Cast
import androidx.compose.material.icons.outlined.Subtitles
import androidx.compose.material.icons.outlined.PictureInPictureAlt
import android.app.Activity
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.outlined.AspectRatio
import androidx.compose.material.icons.outlined.Audiotrack
import androidx.compose.material.icons.outlined.ClosedCaption
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.common.Tracks
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.extractor.DefaultExtractorsFactory
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import io.github.anilbeesetti.nextlib.media3ext.ffdecoder.NextRenderersFactory
import androidx.navigation.NavHostController
import com.mateof.tfm.data.prefs.ServerPreferences
import com.mateof.tfm.playback.PlayerConnection
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.lifecycle.viewModelScope
import com.mateof.tfm.core.Format
import com.mateof.tfm.data.repo.WatchRepository
import com.mateof.tfm.ui.components.Chiplet
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.GlobalScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.Locale
import javax.inject.Inject

@androidx.annotation.OptIn(UnstableApi::class)
@HiltViewModel
class VideoPlayerViewModel @Inject constructor(
    savedState: SavedStateHandle,
    @ApplicationContext context: android.content.Context,
    prefs: ServerPreferences,
    private val audioConnection: PlayerConnection,
    private val watch: WatchRepository
) : ViewModel() {

    val url: String = savedState.get<String>("url") ?: ""
    val title: String = savedState.get<String>("title") ?: ""

    // Channel videos keep their position on the server (/api/v1/library/watch),
    // shared with the TV app and the web; local files have no ids and are not tracked.
    private val channelId: Long = savedState.get<String>("channelId")?.toLongOrNull() ?: 0L
    private val fileId: String = savedState.get<String>("fileId") ?: ""
    private val tracksProgress get() = channelId != 0L && fileId.isNotBlank()
    private var ticker: Job? = null
    private var ended = false

    /** Short message over the video ("Continuando desde 12:30"). */
    private val _notice = MutableStateFlow<String?>(null)
    val notice = _notice.asStateFlow()

    val player: ExoPlayer

    private val _tracks = MutableStateFlow(Tracks.EMPTY)
    val tracks = _tracks.asStateFlow()

    private val _resizeMode = MutableStateFlow(AspectRatioFrameLayout.RESIZE_MODE_FIT)
    val resizeMode = _resizeMode.asStateFlow()

    init {
        // Stop background audio so the two players don't fight for focus.
        audioConnection.controller.value?.pause()

        val httpFactory = DefaultHttpDataSource.Factory()
            .setAllowCrossProtocolRedirects(true)
            .apply {
                val key = prefs.current.apiKey
                if (key.isNotBlank()) setDefaultRequestProperties(mapOf("X-Api-Key" to key))
            }
        // NextRenderersFactory adds FFmpeg software decoders. EXTENSION_RENDERER_MODE_ON
        // keeps hardware decoders first (H.264/HEVC/VP9) and falls back to FFmpeg for
        // codecs the device can't handle (Xvid/DivX video, AC3/EAC3/DTS audio, …),
        // so MKV/AVI/etc. play regardless of the codecs inside.
        val renderersFactory = NextRenderersFactory(context)
            .setExtensionRendererMode(DefaultRenderersFactory.EXTENSION_RENDERER_MODE_ON)
            .setEnableDecoderFallback(true)
        // Broaden container sniffing (constant-bitrate seek for AVI/MP3, etc.).
        val extractorsFactory = DefaultExtractorsFactory()
            .setConstantBitrateSeekingEnabled(true)
        player = ExoPlayer.Builder(context, renderersFactory)
            .setLoadControl(com.mateof.tfm.playback.Buffering.loadControl())
            .setMediaSourceFactory(
                DefaultMediaSourceFactory(
                    DefaultDataSource.Factory(context, com.mateof.tfm.playback.StitchingDataSource.Factory(httpFactory)),
                    extractorsFactory
                )
            )
            .build()
        player.addListener(object : Player.Listener {
            override fun onTracksChanged(tracks: Tracks) {
                _tracks.value = tracks
            }

            override fun onIsPlayingChanged(isPlaying: Boolean) {
                if (isPlaying) startTicker() else {
                    stopTicker()
                    if (!ended) save()
                }
            }

            override fun onPlaybackStateChanged(playbackState: Int) {
                if (playbackState == Player.STATE_ENDED && !ended) {
                    ended = true
                    save(completed = true)
                }
            }
        })
        player.setMediaItem(
            MediaItem.Builder()
                .setUri(url)
                .setMediaMetadata(MediaMetadata.Builder().setTitle(title).build())
                .build()
        )
        player.prepare()
        player.playWhenReady = true
        if (tracksProgress) {
            viewModelScope.launch {
                val start = watch.resumePosition(channelId, fileId)
                // Only jump if the user has not moved on their own meanwhile.
                if (start > 0 && player.currentPosition < 5_000) {
                    player.seekTo(start)
                    _notice.value = "Continuando desde ${Format.duration(start)}"
                    delay(3_000)
                    _notice.value = null
                }
            }
        }
    }

    private fun startTicker() {
        if (!tracksProgress || ticker?.isActive == true) return
        ticker = viewModelScope.launch {
            while (isActive) {
                delay(10_000)
                save()
            }
        }
    }

    private fun stopTicker() {
        ticker?.cancel()
        ticker = null
    }

    private fun snapshot(): Pair<Long, Long>? {
        if (!tracksProgress) return null
        val position = player.currentPosition
        if (position <= 0) return null
        val duration = player.duration
        return position to (if (duration == C.TIME_UNSET || duration <= 0) 0L else duration)
    }

    private fun save(completed: Boolean? = null) {
        val (position, duration) = snapshot() ?: return
        viewModelScope.launch { watch.save(channelId, fileId, position, duration, completed) }
    }

    /** Adds a subtitle file picked on the phone, keeping the position. */
    fun addSubtitles(uri: android.net.Uri, name: String) {
        val mime = when (name.substringAfterLast('.', "").lowercase()) {
            "vtt" -> androidx.media3.common.MimeTypes.TEXT_VTT
            "ass", "ssa" -> androidx.media3.common.MimeTypes.TEXT_SSA
            "ttml", "xml", "dfxp" -> androidx.media3.common.MimeTypes.APPLICATION_TTML
            else -> androidx.media3.common.MimeTypes.APPLICATION_SUBRIP
        }
        val position = player.currentPosition
        val item = MediaItem.Builder()
            .setUri(url)
            .setMediaMetadata(MediaMetadata.Builder().setTitle(title).build())
            .setSubtitleConfigurations(
                listOf(
                    MediaItem.SubtitleConfiguration.Builder(uri)
                        .setMimeType(mime)
                        .setLabel(name)
                        .setSelectionFlags(C.SELECTION_FLAG_DEFAULT)
                        .build()
                )
            )
            .build()
        player.setMediaItem(item, position)
        player.trackSelectionParameters = player.trackSelectionParameters.buildUpon()
            .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false).build()
        player.prepare()
        player.play()
    }

    fun seekBy(deltaMs: Long) {
        val d = player.duration.takeIf { it != C.TIME_UNSET } ?: Long.MAX_VALUE
        player.seekTo((player.currentPosition + deltaMs).coerceIn(0, d))
    }

    fun setResizeMode(mode: Int) {
        _resizeMode.value = mode
    }

    /** Applies a track override for a specific audio group. */
    fun selectAudioTrack(group: Tracks.Group, trackIndex: Int) {
        player.trackSelectionParameters = player.trackSelectionParameters
            .buildUpon()
            .setOverrideForType(TrackSelectionOverride(group.mediaTrackGroup, trackIndex))
            .build()
    }

    /**
     * Enables the given text track, or disables subtitles entirely when [group]
     * is null.
     */
    fun selectSubtitleTrack(group: Tracks.Group?, trackIndex: Int = 0) {
        val builder = player.trackSelectionParameters.buildUpon()
        if (group == null) {
            builder.setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true)
        } else {
            builder
                .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false)
                .setOverrideForType(TrackSelectionOverride(group.mediaTrackGroup, trackIndex))
        }
        player.trackSelectionParameters = builder.build()
    }

    override fun onCleared() {
        stopTicker()
        val last = snapshot()
        val completed = if (ended) true else null
        player.release()
        if (last != null) {
            // viewModelScope is already cancelled; the last save gets its own scope.
            @Suppress("OPT_IN_USAGE")
            GlobalScope.launch(Dispatchers.IO) {
                withContext(NonCancellable) { watch.save(channelId, fileId, last.first, last.second, completed) }
            }
        }
        super.onCleared()
    }
}

@androidx.annotation.OptIn(UnstableApi::class)
@Composable
fun VideoPlayerScreen(
    navController: NavHostController,
    vm: VideoPlayerViewModel = hiltViewModel()
) {
    val context = LocalContext.current
    val tracks by vm.tracks.collectAsStateWithLifecycle()
    val resizeMode by vm.resizeMode.collectAsStateWithLifecycle()
    val notice by vm.notice.collectAsStateWithLifecycle()
    val castVm: com.mateof.tfm.cast.CastViewModel = hiltViewModel()
    val castState by castVm.state.collectAsStateWithLifecycle()
    var showCast by remember { mutableStateOf(false) }
    var gestureLabel by remember { mutableStateOf<String?>(null) }
    var playerViewRef by remember { mutableStateOf<PlayerView?>(null) }
    val pickSubtitles = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            val name = runCatching { com.mateof.tfm.util.Uploads.describe(context, uri).name }.getOrDefault("subtitulos.srt")
            vm.addSubtitles(uri, name)
        }
    }

    // Picture in picture: on its own when leaving the app (Android 12+), or with the button.
    val activity = context as? androidx.activity.ComponentActivity
    var inPip by remember { mutableStateOf(false) }
    DisposableEffect(activity) {
        val listener = androidx.core.util.Consumer<androidx.core.app.PictureInPictureModeChangedInfo> { inPip = it.isInPictureInPictureMode }
        activity?.addOnPictureInPictureModeChangedListener(listener)
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.S) {
            activity?.setPictureInPictureParams(
                android.app.PictureInPictureParams.Builder().setAutoEnterEnabled(true).setAspectRatio(android.util.Rational(16, 9)).build()
            )
        }
        onDispose {
            activity?.removeOnPictureInPictureModeChangedListener(listener)
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.S) {
                activity?.setPictureInPictureParams(android.app.PictureInPictureParams.Builder().setAutoEnterEnabled(false).build())
            }
        }
    }
    LaunchedEffect(gestureLabel) { if (gestureLabel != null) { kotlinx.coroutines.delay(900); gestureLabel = null } }

    // Immersive fullscreen while the video screen is visible.
    DisposableEffect(Unit) {
        val window = (context as? Activity)?.window
        val controller = window?.let {
            WindowCompat.getInsetsController(it, it.decorView)
        }
        controller?.hide(WindowInsetsCompat.Type.systemBars())
        controller?.systemBarsBehavior =
            WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        onDispose {
            controller?.show(WindowInsetsCompat.Type.systemBars())
        }
    }

    BackHandler { navController.popBackStack() }

    Box(modifier = Modifier.fillMaxSize().background(Color.Black)) {
        AndroidView(
            factory = { ctx ->
                PlayerView(ctx).apply {
                    player = vm.player
                    keepScreenOn = true
                    setShowNextButton(false)
                    setShowPreviousButton(false)
                    // Enable the built-in subtitle rendering surface.
                    subtitleView?.setApplyEmbeddedStyles(true)
                    playerViewRef = this
                    // Gestures on the empty area (the control buttons still get their taps):
                    // double tap left/right seeks 10 s, vertical drags set brightness (left) and volume (right).
                    val view = this
                    val audio = ctx.getSystemService(android.content.Context.AUDIO_SERVICE) as android.media.AudioManager
                    val detector = android.view.GestureDetector(ctx, object : android.view.GestureDetector.SimpleOnGestureListener() {
                        override fun onDown(e: android.view.MotionEvent) = true
                        override fun onSingleTapConfirmed(e: android.view.MotionEvent): Boolean {
                            if (view.isControllerFullyVisible) view.hideController() else view.showController()
                            return true
                        }
                        override fun onDoubleTap(e: android.view.MotionEvent): Boolean {
                            val forward = e.x > view.width / 2f
                            vm.seekBy(if (forward) 10_000 else -10_000)
                            gestureLabel = if (forward) "+10 s" else "-10 s"
                            return true
                        }
                        override fun onScroll(e1: android.view.MotionEvent?, e2: android.view.MotionEvent, dx: Float, dy: Float): Boolean {
                            if (e1 == null || kotlin.math.abs(dy) < kotlin.math.abs(dx)) return false
                            val delta = dy / view.height
                            if (e1.x < view.width / 2f) {
                                val window = (ctx as? Activity)?.window ?: return false
                                val lp = window.attributes
                                val cur = if (lp.screenBrightness < 0) 0.5f else lp.screenBrightness
                                lp.screenBrightness = (cur + delta).coerceIn(0.02f, 1f)
                                window.attributes = lp
                                gestureLabel = "Brillo ${(lp.screenBrightness * 100).toInt()}%"
                            } else {
                                val max = audio.getStreamMaxVolume(android.media.AudioManager.STREAM_MUSIC)
                                val cur = audio.getStreamVolume(android.media.AudioManager.STREAM_MUSIC)
                                val next = (cur + delta * max * 1.5f).let { if (it > cur) kotlin.math.ceil(it) else kotlin.math.floor(it) }.toInt().coerceIn(0, max)
                                if (next != cur) audio.setStreamVolume(android.media.AudioManager.STREAM_MUSIC, next, 0)
                                gestureLabel = "Volumen ${next * 100 / max.coerceAtLeast(1)}%"
                            }
                            return true
                        }
                    })
                    setOnTouchListener { _, ev -> detector.onTouchEvent(ev) }
                }
            },
            update = { view ->
                view.resizeMode = resizeMode
                view.useController = !inPip
            },
            modifier = Modifier.fillMaxSize()
        )
        // In picture-in-picture only the video shows.
        if (!inPip) {
        IconButton(
            onClick = { navController.popBackStack() },
            modifier = Modifier
                .statusBarsPadding()
                .padding(8.dp)
                .align(Alignment.TopStart)
        ) {
            Icon(
                Icons.AutoMirrored.Filled.ArrowBack,
                contentDescription = "Atrás",
                tint = Color.White
            )
        }
        Row(
            modifier = Modifier
                .statusBarsPadding()
                .padding(8.dp)
                .align(Alignment.TopEnd),
            horizontalArrangement = Arrangement.End
        ) {
            IconButton(onClick = { showCast = true }) {
                Icon(androidx.compose.material.icons.Icons.Outlined.Cast, "Enviar a la tele", tint = Color.White)
            }
            IconButton(onClick = { pickSubtitles.launch(arrayOf("*/*")) }) {
                Icon(androidx.compose.material.icons.Icons.Outlined.Subtitles, "Cargar subtítulos del móvil", tint = Color.White)
            }
            SubtitleMenu(tracks = tracks, onPick = vm::selectSubtitleTrack)
            AudioMenu(tracks = tracks, onPick = vm::selectAudioTrack)
            AspectRatioMenu(current = resizeMode, onPick = vm::setResizeMode)
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O) {
                IconButton(onClick = {
                    activity?.enterPictureInPictureMode(
                        android.app.PictureInPictureParams.Builder().setAspectRatio(android.util.Rational(16, 9)).build()
                    )
                }) {
                    Icon(androidx.compose.material.icons.Icons.Outlined.PictureInPictureAlt, "Imagen en imagen", tint = Color.White)
                }
            }
        }
        AnimatedVisibility(
            visible = gestureLabel != null,
            enter = fadeIn(), exit = fadeOut(),
            modifier = Modifier.align(Alignment.Center)
        ) {
            Chiplet(gestureLabel ?: "", Modifier.padding(8.dp))
        }
        com.mateof.tfm.cast.CastingBar(castVm, Modifier.align(Alignment.BottomCenter).padding(bottom = 72.dp))
        }
        if (showCast) {
            com.mateof.tfm.cast.CastSheet(
                castVm,
                onPick = { device ->
                    castVm.cast(device, vm.url, vm.title, vm.player.currentPosition) {
                        vm.player.pause()
                        showCast = false
                    }
                },
                onDismiss = { showCast = false }
            )
        }
        AnimatedVisibility(
            visible = notice != null,
            enter = fadeIn() + slideInVertically { it },
            exit = fadeOut(),
            modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 96.dp)
        ) {
            Chiplet(notice ?: "", Modifier.padding(8.dp))
        }
    }
}

// ---------------------------------------------------------------------------
// Menus
// ---------------------------------------------------------------------------

@androidx.annotation.OptIn(UnstableApi::class)
@Composable
private fun AspectRatioMenu(current: Int, onPick: (Int) -> Unit) {
    var open by remember { mutableStateOf(false) }
    IconButton(onClick = { open = true }) {
        Icon(
            Icons.Outlined.AspectRatio,
            contentDescription = "Relación de aspecto",
            tint = Color.White
        )
    }
    DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
        AspectRatioOption("Ajustar", AspectRatioFrameLayout.RESIZE_MODE_FIT, current) {
            onPick(it); open = false
        }
        AspectRatioOption("Rellenar", AspectRatioFrameLayout.RESIZE_MODE_FILL, current) {
            onPick(it); open = false
        }
        AspectRatioOption("Recortar (zoom)", AspectRatioFrameLayout.RESIZE_MODE_ZOOM, current) {
            onPick(it); open = false
        }
        AspectRatioOption("Ancho fijo", AspectRatioFrameLayout.RESIZE_MODE_FIXED_WIDTH, current) {
            onPick(it); open = false
        }
        AspectRatioOption("Alto fijo", AspectRatioFrameLayout.RESIZE_MODE_FIXED_HEIGHT, current) {
            onPick(it); open = false
        }
    }
}

@Composable
private fun AspectRatioOption(label: String, mode: Int, current: Int, onClick: (Int) -> Unit) {
    DropdownMenuItem(
        text = { Text(if (mode == current) "✓  $label" else label) },
        onClick = { onClick(mode) }
    )
}

@androidx.annotation.OptIn(UnstableApi::class)
@Composable
private fun AudioMenu(tracks: Tracks, onPick: (Tracks.Group, Int) -> Unit) {
    var open by remember { mutableStateOf(false) }
    val audioGroups = tracks.groups.filter { it.type == C.TRACK_TYPE_AUDIO }
    IconButton(onClick = { open = true }) {
        Icon(
            Icons.Outlined.Audiotrack,
            contentDescription = "Audio",
            tint = Color.White
        )
    }
    DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
        if (audioGroups.isEmpty()) {
            DropdownMenuItem(
                text = { Text("No hay pistas de audio") },
                enabled = false,
                onClick = { open = false }
            )
            return@DropdownMenu
        }
        var idx = 0
        audioGroups.forEach { group ->
            repeat(group.length) { trackIndex ->
                val selected = group.isTrackSelected(trackIndex)
                val label = formatTrackLabel(
                    group.getTrackFormat(trackIndex),
                    fallback = "Pista ${++idx}"
                )
                DropdownMenuItem(
                    text = { Text(if (selected) "✓  $label" else label) },
                    enabled = group.isTrackSupported(trackIndex),
                    onClick = { onPick(group, trackIndex); open = false }
                )
            }
        }
    }
}

@androidx.annotation.OptIn(UnstableApi::class)
@Composable
private fun SubtitleMenu(
    tracks: Tracks,
    onPick: (Tracks.Group?, Int) -> Unit
) {
    var open by remember { mutableStateOf(false) }
    val textGroups = tracks.groups.filter { it.type == C.TRACK_TYPE_TEXT }
    val anySelected = textGroups.any { g -> (0 until g.length).any { g.isTrackSelected(it) } }
    IconButton(onClick = { open = true }) {
        Icon(
            Icons.Outlined.ClosedCaption,
            contentDescription = "Subtítulos",
            tint = Color.White
        )
    }
    DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
        DropdownMenuItem(
            text = { Text(if (!anySelected) "✓  Sin subtítulos" else "Sin subtítulos") },
            onClick = { onPick(null, 0); open = false }
        )
        if (textGroups.isEmpty()) {
            DropdownMenuItem(
                text = { Text("No hay subtítulos disponibles") },
                enabled = false,
                onClick = { open = false }
            )
            return@DropdownMenu
        }
        var idx = 0
        textGroups.forEach { group ->
            repeat(group.length) { trackIndex ->
                val selected = group.isTrackSelected(trackIndex)
                val label = formatTrackLabel(
                    group.getTrackFormat(trackIndex),
                    fallback = "Subtítulo ${++idx}"
                )
                DropdownMenuItem(
                    text = { Text(if (selected) "✓  $label" else label) },
                    enabled = group.isTrackSupported(trackIndex),
                    onClick = { onPick(group, trackIndex); open = false }
                )
            }
        }
    }
}

@androidx.annotation.OptIn(UnstableApi::class)
private fun formatTrackLabel(
    format: androidx.media3.common.Format,
    fallback: String
): String {
    format.label?.takeIf { it.isNotBlank() }?.let { return it }
    val languageLabel = format.language
        ?.takeIf { it.isNotBlank() && it != C.LANGUAGE_UNDETERMINED }
        ?.let {
            runCatching { Locale.forLanguageTag(it).displayLanguage }
                .getOrNull()
                ?.takeIf { d -> d.isNotBlank() }
                ?: it
        }
    val codec = format.sampleMimeType?.substringAfterLast('/')?.uppercase()
    return listOfNotNull(languageLabel, codec).joinToString(" · ").ifBlank { fallback }
}
