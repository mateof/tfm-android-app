package com.mateof.tfm.ui.screens.chat

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.InsertDriveFile
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.CloudDownload
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.Link
import androidx.compose.material.icons.outlined.Mic
import androidx.compose.material.icons.outlined.Movie
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.SelectAll
import androidx.compose.material.icons.outlined.Audiotrack
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.SmallFloatingActionButton
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavHostController
import com.mateof.tfm.core.Format
import com.mateof.tfm.data.model.ChannelMessageDto
import com.mateof.tfm.ui.components.AuroraBackground
import com.mateof.tfm.ui.components.Chiplet
import com.mateof.tfm.ui.components.EmptyState
import com.mateof.tfm.ui.components.ErrorState
import com.mateof.tfm.ui.components.IconTile
import com.mateof.tfm.ui.components.RemoteImage
import com.mateof.tfm.ui.components.SkeletonCards
import com.mateof.tfm.ui.components.SkeletonList
import com.mateof.tfm.ui.nav.Routes
import com.mateof.tfm.ui.screens.channels.rememberMediaUrls
import com.mateof.tfm.ui.screens.files.PlayAction
import com.mateof.tfm.ui.theme.TfmTheme
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

private sealed interface ChatRow {
    val key: String
    data class Day(val date: LocalDate) : ChatRow { override val key = "d:$date" }
    data class Msg(val m: ChannelMessageDto) : ChatRow { override val key = "m:${m.id}" }
}

private fun ChannelMessageDto.localDate(): LocalDate? =
    runCatching { Instant.parse(date).atZone(ZoneId.systemDefault()).toLocalDate() }.getOrNull()

private fun ChannelMessageDto.time(): String =
    runCatching { Instant.parse(date).atZone(ZoneId.systemDefault()).format(DateTimeFormatter.ofPattern("HH:mm")) }.getOrDefault("")

private fun dayLabel(d: LocalDate): String {
    val today = LocalDate.now()
    return when (d) {
        today -> "Hoy"
        today.minusDays(1) -> "Ayer"
        else -> d.format(DateTimeFormatter.ofPattern(if (d.year == today.year) "d 'de' MMMM" else "d 'de' MMMM 'de' yyyy", Locale("es")))
    }
}

/** Rows newest first, for a list laid out bottom-up. */
private fun rows(messages: List<ChannelMessageDto>): List<ChatRow> {
    val out = ArrayList<ChatRow>(messages.size + 8)
    var day: LocalDate? = null
    for (m in messages) {
        val d = m.localDate()
        if (d != null && d != day) { out += ChatRow.Day(d); day = d }
        out += ChatRow.Msg(m)
    }
    return out.asReversed()
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChatScreen(navController: NavHostController, vm: ChatViewModel = hiltViewModel()) {
    val state by vm.state.collectAsStateWithLifecycle()
    val urls = rememberMediaUrls()
    val snackbar = remember { SnackbarHostState() }
    val uri = LocalUriHandler.current
    val clipboard = LocalClipboardManager.current
    val listState = rememberLazyListState()
    val rows = remember(state.messages) { rows(state.messages) }
    // Download waiting for the "extract when finished?" answer
    var autoExtractFor by remember { mutableStateOf<List<Long>?>(null) }
    fun downloadToServer(ids: Collection<Long>) {
        if (vm.asksAutoExtract(ids)) autoExtractFor = ids.toList() else vm.download(ids)
    }
    autoExtractFor?.let { ids ->
        com.mateof.tfm.ui.components.AutoExtractDialog(
            title = if (ids.size == 1) state.messages.firstOrNull { it.id == ids[0] }?.fileName ?: "1 fichero" else "${ids.size} ficheros",
            onConfirm = { choice -> vm.download(ids, choice) },
            onDismiss = { autoExtractFor = null }
        )
    }

    LaunchedEffect(state.snackbar) { state.snackbar?.let { snackbar.showSnackbar(it); vm.snackbarShown() } }
    LaunchedEffect(Unit) {
        vm.scroll.collect { req ->
            kotlinx.coroutines.delay(60)
            val i = rows(vm.state.value.messages).indexOfFirst { it is ChatRow.Msg && it.m.id == req.messageId }
            if (i >= 0) listState.animateScrollToItem(i, -200)
        }
    }
    // Endless both ways: the bottom is the newest end (reverse layout).
    val nearOlder by remember { derivedStateOf { (listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0) >= rows.size - 6 } }
    val nearNewer by remember { derivedStateOf { listState.firstVisibleItemIndex <= 3 } }
    LaunchedEffect(nearOlder, rows.size) { if (nearOlder && state.view == ChatView.MESSAGES) vm.loadOlder() }
    LaunchedEffect(nearNewer, rows.size) { if (nearNewer && state.view == ChatView.MESSAGES) vm.loadNewer() }
    val awayFromBottom by remember { derivedStateOf { listState.firstVisibleItemIndex > 6 } }

    BackHandler(enabled = state.selection.isNotEmpty()) { vm.clearSelection() }

    val open: (ChannelMessageDto, List<ChannelMessageDto>) -> Unit = { m, siblings ->
        when (val a = vm.open(m, siblings)) {
            is PlayAction.OpenVideo -> navController.navigate(Routes.video(a.url, a.title))
            is PlayAction.OpenImage -> navController.navigate(Routes.image(a.url, a.title))
            else -> Unit
        }
    }

    Scaffold(
        containerColor = Color.Transparent,
        snackbarHost = { SnackbarHost(snackbar) },
        topBar = {
            Column {
                if (state.selection.isNotEmpty()) {
                    TopAppBar(
                        title = { Text("${state.selection.size} seleccionados") },
                        navigationIcon = { IconButton(onClick = vm::clearSelection) { Icon(Icons.Outlined.Close, "Cancelar la selección") } },
                        actions = {
                            IconButton(onClick = vm::selectAllLoaded) { Icon(Icons.Outlined.SelectAll, "Seleccionar todo") }
                            IconButton(onClick = { downloadToServer(state.selection) }) { Icon(Icons.Outlined.CloudDownload, "Descargar al servidor") }
                        }
                    )
                } else {
                    TopAppBar(
                        colors = TopAppBarDefaults.topAppBarColors(containerColor = Color.Transparent),
                        navigationIcon = {
                            IconButton(onClick = { navController.popBackStack() }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Atrás") }
                        },
                        title = {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                RemoteImage(
                                    url = vm.channelId.toLongOrNull()?.let { urls.channelImage(it) },
                                    fallbackIcon = Icons.Outlined.Folder,
                                    tint = TfmTheme.colors.folder,
                                    shape = CircleShape,
                                    modifier = Modifier.size(36.dp)
                                )
                                Column(Modifier.padding(start = 10.dp)) {
                                    Text(
                                        state.topicTitle ?: state.channelName.ifBlank { "Chat" },
                                        style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        when {
                                            state.topicTitle != null -> state.channelName.ifBlank { "Tema del grupo" }
                                            state.topics != null -> "Temas del grupo"
                                            else -> "Mensajes y multimedia"
                                        },
                                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1, overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        },
                        actions = {
                            if (state.canBrowse && state.view == ChatView.MESSAGES && state.topics == null) {
                                IconButton(onClick = { vm.setSearchOpen(!state.searchOpen) }) {
                                    Icon(if (state.searchOpen) Icons.Outlined.Close else Icons.Outlined.Search, "Buscar en este chat")
                                }
                            }
                            IconButton(onClick = {
                                navController.navigate(Routes.files(vm.channelId, state.channelName)) { launchSingleTop = true }
                            }) { Icon(Icons.Outlined.Folder, "Abrir el gestor de ficheros") }
                        }
                    )
                }
                if (state.canBrowse && state.topics == null) {
                    SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp)) {
                        ChatView.entries.forEachIndexed { i, v ->
                            SegmentedButton(
                                selected = state.view == v,
                                onClick = { vm.setView(v) },
                                shape = SegmentedButtonDefaults.itemShape(i, ChatView.entries.size)
                            ) { Text(if (v == ChatView.MESSAGES) "Mensajes" else "Multimedia") }
                        }
                    }
                }
                AnimatedVisibility(state.searchOpen && state.view == ChatView.MESSAGES) {
                    Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                        OutlinedTextField(
                            value = state.query,
                            onValueChange = vm::setQuery,
                            placeholder = { Text("Buscar en este chat") },
                            singleLine = true,
                            shape = MaterialTheme.shapes.extraLarge,
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                            keyboardActions = KeyboardActions(onSearch = { vm.search() }),
                            trailingIcon = {
                                if (state.searching) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                                else if (state.results.isNotEmpty()) Text(
                                    "${state.resultIndex + 1}/${state.resultTotal}",
                                    style = MaterialTheme.typography.labelMedium,
                                    modifier = Modifier.padding(end = 12.dp)
                                )
                            },
                            modifier = Modifier.weight(1f)
                        )
                        IconButton(onClick = vm::nextResult, enabled = state.results.isNotEmpty()) {
                            Icon(Icons.Filled.KeyboardArrowUp, "Resultado anterior (más antiguo)")
                        }
                        IconButton(onClick = vm::previousResult, enabled = state.resultIndex > 0) {
                            Icon(Icons.Filled.KeyboardArrowDown, "Resultado siguiente (más reciente)")
                        }
                    }
                }
            }
        },
        floatingActionButton = {
            AnimatedVisibility(
                visible = state.view == ChatView.MESSAGES && state.topics == null && (awayFromBottom || state.hasNewer),
                enter = scaleIn() + fadeIn(), exit = scaleOut() + fadeOut()
            ) {
                SmallFloatingActionButton(onClick = vm::goToLatest) { Icon(Icons.Filled.KeyboardArrowDown, "Ir al último mensaje") }
            }
        }
    ) { padding ->
        AuroraBackground(Modifier.fillMaxSize()) {
            Box(Modifier.fillMaxSize().padding(padding)) {
                val topics = state.topics
                if (topics != null) {
                    TopicList(
                        topics = topics,
                        onTopic = { t ->
                            navController.navigate(Routes.chat(vm.channelId, state.channelName, topicId = t.id, topicTitle = t.title))
                        },
                        onWholeGroup = { navController.navigate(Routes.chat(vm.channelId, state.channelName, forum = false)) }
                    )
                } else when (state.view) {
                    ChatView.MESSAGES -> when {
                        state.loading -> SkeletonList(rows = 6, leadingSize = 72.dp)
                        state.error != null -> ErrorState(state.error!!, onRetry = vm::retry)
                        state.messages.isEmpty() -> EmptyState(
                            if (state.topicTitle != null) "Sin mensajes.\nEste tema aún no tiene mensajes."
                            else "Sin mensajes.\nEste chat aún no tiene mensajes."
                        )
                        else -> LazyColumn(
                            state = listState,
                            reverseLayout = true,
                            contentPadding = PaddingValues(vertical = 8.dp),
                            modifier = Modifier.fillMaxSize()
                        ) {
                            if (state.loadingNewer) item(key = "newer") { LoadingLine("Cargando mensajes posteriores") }
                            items(rows, key = { it.key }) { row ->
                                when (row) {
                                    is ChatRow.Day -> DaySeparator(dayLabel(row.date))
                                    is ChatRow.Msg -> MessageBubble(
                                        m = row.m,
                                        thumbnail = if (row.m.hasMedia && row.m.mediaType in setOf("photo", "video")) urls.messageThumbnail(vm.channelId, row.m.id) else null,
                                        highlighted = row.m.id == state.highlightId,
                                        selected = row.m.id in state.selection,
                                        selecting = state.selection.isNotEmpty(),
                                        canPlay = state.canPlay,
                                        onOpen = {
                                            if (state.selection.isNotEmpty()) vm.toggleSelection(row.m) else open(row.m, state.messages)
                                        },
                                        onSelect = { vm.toggleSelection(row.m) },
                                        onDownload = { downloadToServer(listOf(row.m.id)) },
                                        onTelegram = { uri.openUri(vm.telegramLink(row.m)) },
                                        onCopy = { row.m.text?.let { clipboard.setText(AnnotatedString(it)) } },
                                        modifier = Modifier.animateItem()
                                    )
                                }
                            }
                            item(key = "top") {
                                if (state.loadingOlder) LoadingLine("Cargando mensajes anteriores")
                                else if (!state.hasOlder) DaySeparator(if (state.topicTitle != null) "Inicio del tema" else "Inicio del chat")
                            }
                        }
                    }
                    ChatView.MEDIA -> MediaBrowser(
                        state = state,
                        thumbnail = { urls.messageThumbnail(vm.channelId, it.id) },
                        onKind = vm::setKind,
                        onMore = { vm.loadMedia() },
                        onOpen = { m -> open(m, state.media) },
                        onGoTo = vm::goTo
                    )
                }
            }
        }
    }
}

@Composable
private fun LoadingLine(text: String) {
    Row(Modifier.fillMaxWidth().padding(12.dp), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
        CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
        Text(text, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(start = 8.dp))
    }
}

@Composable
private fun DaySeparator(label: String) {
    Box(Modifier.fillMaxWidth().padding(vertical = 10.dp), contentAlignment = Alignment.Center) {
        Text(
            label,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.85f))
                .padding(horizontal = 12.dp, vertical = 4.dp)
        )
    }
}

@Composable
private fun kindVisual(m: ChannelMessageDto) = when (m.mediaType?.lowercase()) {
    "audio" -> Icons.Outlined.Audiotrack to TfmTheme.colors.audio
    "video" -> Icons.Outlined.Movie to TfmTheme.colors.video
    "photo" -> Icons.Outlined.Image to TfmTheme.colors.photo
    else -> Icons.AutoMirrored.Outlined.InsertDriveFile to TfmTheme.colors.archive
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun MessageBubble(
    m: ChannelMessageDto,
    thumbnail: String?,
    highlighted: Boolean,
    selected: Boolean,
    selecting: Boolean,
    canPlay: Boolean,
    onOpen: () -> Unit,
    onSelect: () -> Unit,
    onDownload: () -> Unit,
    onTelegram: () -> Unit,
    onCopy: () -> Unit,
    modifier: Modifier = Modifier
) {
    val haptics = LocalHapticFeedback.current
    var menu by remember { mutableStateOf(false) }
    val bg by animateColorAsState(
        when {
            selected -> MaterialTheme.colorScheme.primary.copy(alpha = 0.18f)
            highlighted -> MaterialTheme.colorScheme.tertiary.copy(alpha = 0.16f)
            else -> Color.Transparent
        },
        animationSpec = tween(600),
        label = "bubbleBg"
    )
    Row(
        modifier.fillMaxWidth().background(bg).padding(horizontal = 12.dp, vertical = 3.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (selecting) {
            Icon(
                if (selected) Icons.Filled.CheckCircle else Icons.Outlined.CheckCircle,
                null,
                tint = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = if (m.hasMedia) 0.6f else 0.15f),
                modifier = Modifier.padding(end = 8.dp).size(22.dp)
            )
        }
        Box {
            Surface(
                shape = RoundedCornerShape(topStart = 6.dp, topEnd = 20.dp, bottomEnd = 20.dp, bottomStart = 20.dp),
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                tonalElevation = 1.dp,
                modifier = Modifier
                    .widthIn(max = 320.dp)
                    .clip(RoundedCornerShape(topStart = 6.dp, topEnd = 20.dp, bottomEnd = 20.dp, bottomStart = 20.dp))
                    .combinedClickable(
                        interactionSource = null,
                        indication = ripple(),
                        onClick = onOpen,
                        onLongClick = {
                            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                            if (selecting) onSelect() else menu = true
                        }
                    )
            ) {
                Column {
                    when {
                        thumbnail != null -> RemoteImage(
                            url = thumbnail,
                            fallbackIcon = kindVisual(m).first,
                            tint = kindVisual(m).second,
                            shape = RoundedCornerShape(topStart = 6.dp, topEnd = 20.dp, bottomEnd = 4.dp, bottomStart = 4.dp),
                            modifier = Modifier.widthIn(min = 220.dp, max = 320.dp).aspectRatio(if (m.mediaType == "video") 16f / 9f else 4f / 3f)
                        ) {
                            if (m.mediaType == "video") {
                                Box(
                                    Modifier.align(Alignment.Center).size(44.dp).clip(CircleShape).background(Color.Black.copy(alpha = 0.5f)),
                                    contentAlignment = Alignment.Center
                                ) { Icon(Icons.Filled.PlayArrow, null, tint = Color.White) }
                            }
                            m.duration?.takeIf { it > 0 }?.let { Chiplet(Format.duration(it * 1000L), Modifier.align(Alignment.BottomEnd).padding(6.dp)) }
                        }
                        m.hasMedia -> Row(Modifier.padding(start = 10.dp, end = 14.dp, top = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                            val (icon, tint) = kindVisual(m)
                            Box(contentAlignment = Alignment.Center) {
                                IconTile(icon, tint, size = 44.dp, shape = CircleShape)
                                if (canPlay && m.mediaType == "audio") {
                                    Box(Modifier.size(44.dp).clip(CircleShape).background(Brush.linearGradient(listOf(tint, tint.copy(alpha = 0.7f)))), contentAlignment = Alignment.Center) {
                                        Icon(Icons.Filled.PlayArrow, "Reproducir", tint = Color.White)
                                    }
                                }
                            }
                            Column(Modifier.padding(start = 10.dp)) {
                                Text(
                                    m.title?.takeIf { it.isNotBlank() } ?: m.fileName ?: "Adjunto",
                                    style = MaterialTheme.typography.titleSmall,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    listOfNotNull(
                                        m.performer?.takeIf { it.isNotBlank() },
                                        m.duration?.takeIf { it > 0 }?.let { Format.duration(it * 1000L) },
                                        m.fileSize?.let { Format.bytes(it) }
                                    ).joinToString(" · "),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                    val caption = m.text?.takeIf { it.isNotBlank() }
                    if (caption != null) {
                        Text(caption, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(start = 14.dp, end = 14.dp, top = 8.dp))
                    }
                    Text(
                        listOfNotNull(m.from, m.time()).joinToString(" · "),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.End,
                        modifier = Modifier.fillMaxWidth().padding(start = 14.dp, end = 12.dp, top = 4.dp, bottom = 8.dp)
                    )
                }
            }
            DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                if (m.hasMedia) {
                    DropdownMenuItem(text = { Text("Descargar al servidor") }, leadingIcon = { Icon(Icons.Outlined.CloudDownload, null) }, onClick = { menu = false; onDownload() })
                    DropdownMenuItem(text = { Text("Seleccionar") }, leadingIcon = { Icon(Icons.Filled.CheckCircle, null) }, onClick = { menu = false; onSelect() })
                }
                if (!m.text.isNullOrBlank()) {
                    DropdownMenuItem(text = { Text("Copiar texto") }, leadingIcon = { Icon(Icons.Outlined.ContentCopy, null) }, onClick = { menu = false; onCopy() })
                }
                DropdownMenuItem(text = { Text("Abrir en Telegram") }, leadingIcon = { Icon(Icons.AutoMirrored.Outlined.OpenInNew, null) }, onClick = { menu = false; onTelegram() })
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun MediaBrowser(
    state: ChatUiState,
    thumbnail: (ChannelMessageDto) -> String?,
    onKind: (MediaKind) -> Unit,
    onMore: () -> Unit,
    onOpen: (ChannelMessageDto) -> Unit,
    onGoTo: (Long) -> Unit
) {
    val counts = state.counts
    Column(Modifier.fillMaxSize()) {
        if (counts != null) {
            LazyRow(contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(MediaKind.entries.filter { it.count(counts) > 0 || it == state.mediaKind }) { k ->
                    FilterChip(
                        selected = state.mediaKind == k,
                        onClick = { onKind(k) },
                        label = { Text("${k.label} · ${k.count(counts)}") },
                        leadingIcon = {
                            Icon(
                                when (k) {
                                    MediaKind.PHOTOS, MediaKind.GIFS -> Icons.Outlined.Image
                                    MediaKind.VIDEOS -> Icons.Outlined.Movie
                                    MediaKind.AUDIO -> Icons.Outlined.Audiotrack
                                    MediaKind.VOICE -> Icons.Outlined.Mic
                                    MediaKind.DOCUMENTS -> Icons.AutoMirrored.Outlined.InsertDriveFile
                                    MediaKind.LINKS -> Icons.Outlined.Link
                                },
                                null,
                                Modifier.size(18.dp)
                            )
                        }
                    )
                }
            }
        }
        val kind = state.mediaKind
        when {
            kind == null || (state.mediaLoading && state.media.isEmpty()) -> SkeletonCards(aspect = 1f)
            state.media.isEmpty() -> EmptyState("Nada por aquí.\nEste chat no tiene nada de este tipo.")
            kind.grid -> {
                val grid = rememberLazyGridState()
                val nearEnd by remember { derivedStateOf { (grid.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0) >= state.media.size - 9 } }
                LaunchedEffect(nearEnd, state.media.size) { if (nearEnd) onMore() }
                LazyVerticalGrid(
                    state = grid,
                    columns = GridCells.Adaptive(108.dp),
                    contentPadding = PaddingValues(8.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                    modifier = Modifier.fillMaxSize()
                ) {
                    items(state.media.size, key = { state.media[it].id }) { i ->
                        val m = state.media[i]
                        RemoteImage(
                            url = thumbnail(m),
                            fallbackIcon = kindVisual(m).first,
                            tint = kindVisual(m).second,
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier
                                .aspectRatio(1f)
                                .combinedClickable(onClick = { onOpen(m) }, onLongClick = { onGoTo(m.id) })
                        ) {
                            m.duration?.takeIf { it > 0 }?.let { Chiplet(Format.duration(it * 1000L), Modifier.align(Alignment.BottomEnd).padding(4.dp)) }
                        }
                    }
                }
            }
            else -> {
                val list = rememberLazyListState()
                val nearEnd by remember { derivedStateOf { (list.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0) >= state.media.size - 6 } }
                LaunchedEffect(nearEnd, state.media.size) { if (nearEnd) onMore() }
                LazyColumn(state = list, modifier = Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 24.dp)) {
                    items(state.media, key = { it.id }) { m ->
                        val (icon, tint) = kindVisual(m)
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .combinedClickable(onClick = { if (kind == MediaKind.LINKS) onGoTo(m.id) else onOpen(m) }, onLongClick = { onGoTo(m.id) })
                                .padding(horizontal = 16.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            IconTile(if (kind == MediaKind.LINKS) Icons.Outlined.Link else icon, tint, size = 44.dp)
                            Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                                Text(
                                    m.title?.takeIf { it.isNotBlank() } ?: m.fileName ?: m.text?.take(120) ?: "Mensaje ${m.id}",
                                    style = MaterialTheme.typography.bodyLarge,
                                    fontWeight = FontWeight.Medium,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    listOfNotNull(m.performer, Format.date(m.date), m.fileSize?.let { Format.bytes(it) }).joinToString(" · "),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1
                                )
                            }
                            IconButton(onClick = { onGoTo(m.id) }) { Icon(Icons.AutoMirrored.Outlined.OpenInNew, "Ir al mensaje") }
                        }
                    }
                }
            }
        }
    }
}

