package com.mateof.tfm.ui.screens.channels

import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.TravelExplore
import androidx.compose.material.icons.filled.MoreVert
import com.mateof.tfm.ui.components.AuroraBackground
import com.mateof.tfm.ui.components.ScreenHeader
import com.mateof.tfm.ui.components.SkeletonList
import com.mateof.tfm.ui.components.pressScale
import com.mateof.tfm.ui.components.rememberInteraction
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.outlined.CloudDownload
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Dns
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.GroupAdd
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Logout
import androidx.compose.material.icons.outlined.Message
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.StarBorder
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.ScrollableTabRow
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavHostController
import coil.compose.AsyncImage
import com.mateof.tfm.core.Format
import com.mateof.tfm.data.model.ChannelDto
import com.mateof.tfm.data.model.ChannelRefreshResultDto
import com.mateof.tfm.data.model.SharedCollectionDto
import com.mateof.tfm.data.repo.MediaUrls
import com.mateof.tfm.ui.components.ConfirmDialog
import com.mateof.tfm.ui.components.EmptyState
import com.mateof.tfm.ui.components.ErrorState
import com.mateof.tfm.ui.components.FullScreenSpinnerOverlay
import com.mateof.tfm.ui.components.InputDialog
import com.mateof.tfm.ui.components.LoadingBox
import com.mateof.tfm.ui.nav.Routes
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent

@EntryPoint
@InstallIn(SingletonComponent::class)
interface MediaUrlsEntryPoint {
    fun mediaUrls(): MediaUrls
}

@Composable
fun rememberMediaUrls(): MediaUrls {
    val context = androidx.compose.ui.platform.LocalContext.current
    return remember {
        EntryPointAccessors.fromApplication(
            context.applicationContext,
            MediaUrlsEntryPoint::class.java
        ).mediaUrls()
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChannelsScreen(navController: NavHostController, vm: ChannelsViewModel = hiltViewModel()) {
    val state by vm.state.collectAsStateWithLifecycle()
    val liveScans by vm.liveScans.collectAsStateWithLifecycle()
    val mediaUrls = rememberMediaUrls()
    val snackbarHostState = remember { SnackbarHostState() }

    var actionsFor by remember { mutableStateOf<ChannelDto?>(null) }
    var showCreate by rememberSaveable { mutableStateOf(false) }
    var showJoin by rememberSaveable { mutableStateOf(false) }
    var leaveFor by remember { mutableStateOf<ChannelDto?>(null) }
    var scanFor by remember { mutableStateOf<ChannelDto?>(null) }
    var shareActionsFor by remember { mutableStateOf<SharedCollectionDto?>(null) }
    val importShare = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.OpenDocument()
    ) { uri -> uri?.let(vm::importShare) }
    var deleteShareFor by remember { mutableStateOf<SharedCollectionDto?>(null) }

    LaunchedEffect(state.snackbar) {
        state.snackbar?.let {
            snackbarHostState.showSnackbar(it)
            vm.snackbarShown()
        }
    }

    AuroraBackground(Modifier.fillMaxSize()) {
    Scaffold(
        containerColor = androidx.compose.ui.graphics.Color.Transparent,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        floatingActionButton = {
            if (vm.isAdmin) ExtendedFloatingActionButton(
                onClick = { showCreate = true },
                icon = { Icon(Icons.Filled.Add, contentDescription = null) },
                text = { Text("Canal") }
            )
        }
    ) { padding ->
        Column(modifier = Modifier.fillMaxSize().padding(padding)) {
            ScreenHeader(
                title = "Canales",
                subtitle = if (state.channels.isNotEmpty()) "${state.channels.size} en esta vista" else null
            ) {
                // Searching every channel and joining new ones are the administrator's
                if (vm.isAdmin) {
                    IconButton(onClick = { navController.navigate(Routes.SEARCH) }) {
                        Icon(Icons.Outlined.TravelExplore, contentDescription = "Buscar en todos los canales")
                    }
                    IconButton(onClick = { showJoin = true }) {
                        Icon(Icons.Outlined.GroupAdd, contentDescription = "Unirse por invitación")
                    }
                }
                IconButton(onClick = { navController.navigate(Routes.SETTINGS) }) {
                    Icon(Icons.Outlined.Settings, contentDescription = "Ajustes")
                }
            }

            OutlinedTextField(
                value = state.search,
                onValueChange = vm::setSearch,
                placeholder = { Text("Filtrar canales…") },
                leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = null) },
                singleLine = true,
                shape = MaterialTheme.shapes.extraLarge,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
            )

            Spacer(Modifier.height(8.dp))
            // "Ocultos" is only reachable while the server-wide setting allows
            // showing hidden channels; it lives in Ajustes, not here.
            val tabs = ChannelsTab.entries.filter {
                it != ChannelsTab.HIDDEN || state.showHidden == true
            }
            if (vm.isAdmin) ScrollableTabRow(
                selectedTabIndex = tabs.indexOf(state.tab).coerceAtLeast(0),
                edgePadding = 8.dp,
                containerColor = androidx.compose.ui.graphics.Color.Transparent,
                divider = {}
            ) {
                tabs.forEach { t ->
                    Tab(
                        selected = state.tab == t,
                        onClick = { vm.setTab(t) },
                        text = { Text(t.label) }
                    )
                }
            }

            when {
                state.loading -> SkeletonList()
                state.error != null -> ErrorState(state.error!!, onRetry = { vm.load() })
                state.tab == ChannelsTab.FOLDERS -> FoldersBody(
                    state = state,
                    mediaUrls = mediaUrls,
                    onToggleFolder = vm::toggleFolder,
                    onOpen = { channel ->
                        navController.navigate(
                            Routes.files(channel.id.toString(), channel.name ?: "")
                        )
                    },
                    onMore = { if (vm.isAdmin) actionsFor = it }
                )
                state.tab == ChannelsTab.SHARED -> SharedBody(
                    shares = state.shares,
                    onOpen = { share ->
                        share.channelId?.let { ch ->
                            navController.navigate(Routes.files(ch, share.name ?: "", "/", share.collectionId ?: share.id))
                        }
                    },
                    onImport = { importShare.launch(arrayOf("*/*")) },
                    onMore = { shareActionsFor = it }
                )
                state.channels.isEmpty() -> EmptyState(
                    when (state.tab) {
                        ChannelsTab.MINE ->
                            "No eres propietario de ningún canal.\nCrea uno con el botón +."
                        ChannelsTab.GROUPS ->
                            if (state.search.isBlank()) "No estás en ningún grupo." else "Sin resultados"
                        ChannelsTab.HIDDEN ->
                            "No has ocultado ningún canal.\n" +
                                "Usa «Ocultar canal» en el menú de un canal."
                        else -> "Sin resultados"
                    }
                )
                else -> LazyColumn(modifier = Modifier.fillMaxSize()) {
                    items(state.channels, key = { it.id }) { channel ->
                        ChannelRow(
                            channel = channel,
                            imageUrl = mediaUrls.channelImage(channel.id),
                            scan = liveScans[channel.id.toString()],
                            modifier = Modifier.animateItem(),
                            onClick = {
                                // Always open the browser; it guides indexing
                                // when the channel has no local database yet.
                                navController.navigate(
                                    Routes.files(channel.id.toString(), channel.name ?: "")
                                )
                            },
                            onMore = { if (vm.isAdmin) actionsFor = channel }
                        )
                    }
                    if (state.hasNext) {
                        item {
                            TextButton(
                                onClick = { vm.load(more = true) },
                                enabled = !state.loadingMore,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(8.dp)
                            ) {
                                Text(if (state.loadingMore) "Cargando…" else "Cargar más")
                            }
                        }
                    }
                    item { Spacer(Modifier.height(80.dp)) }
                }
            }
        }
    }

    }

    FullScreenSpinnerOverlay(visible = state.busy)

    actionsFor?.let { channel ->
        ModalBottomSheet(onDismissRequest = { actionsFor = null }) {
            Text(
                channel.name ?: "",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(horizontal = 24.dp, vertical = 8.dp)
            )
            HorizontalDivider()
            ListItem(
                headlineContent = { Text("Explorar ficheros") },
                leadingContent = { Icon(Icons.Outlined.Dns, null) },
                modifier = Modifier.clickable {
                    actionsFor = null
                    navController.navigate(
                        Routes.files(channel.id.toString(), channel.name ?: "")
                    )
                }
            )
            ListItem(
                headlineContent = {
                    Text(
                        if (channel.hasDatabase) "Actualizar índice (buscar nuevos ficheros)"
                        else "Crear índice local (guardar canal)"
                    )
                },
                supportingContent = { Text("Elige qué tipos de contenido indexar") },
                leadingContent = {
                    Icon(if (channel.hasDatabase) Icons.Outlined.Refresh else Icons.Outlined.Dns, null)
                },
                modifier = Modifier.clickable { scanFor = channel; actionsFor = null }
            )
            ListItem(
                headlineContent = {
                    Text(if (channel.isFavorite) "Quitar de favoritos" else "Añadir a favoritos")
                },
                leadingContent = {
                    Icon(
                        if (channel.isFavorite) Icons.Filled.Star else Icons.Outlined.StarBorder,
                        null
                    )
                },
                modifier = Modifier.clickable { vm.toggleFavorite(channel); actionsFor = null }
            )
            ListItem(
                headlineContent = {
                    Text(if (channel.isHidden) "Dejar de ocultar" else "Ocultar canal")
                },
                supportingContent = {
                    Text(
                        if (channel.isHidden) {
                            "Volverá a aparecer en todas las listas"
                        } else {
                            "Se quita de las listas; para verlo, activa los canales " +
                                "ocultos en Ajustes"
                        }
                    )
                },
                leadingContent = {
                    Icon(
                        if (channel.isHidden) Icons.Outlined.Visibility
                        else Icons.Outlined.VisibilityOff,
                        null
                    )
                },
                modifier = Modifier.clickable { vm.toggleHidden(channel); actionsFor = null }
            )
            ListItem(
                headlineContent = { Text("Chat") },
                supportingContent = { Text("Mensajes y multimedia del canal en Telegram") },
                leadingContent = { Icon(Icons.Outlined.Message, null) },
                modifier = Modifier.clickable {
                    actionsFor = null
                    navController.navigate(
                        Routes.chat(channel.id.toString(), channel.name ?: "", forum = channel.isForum)
                    )
                }
            )
            ListItem(
                headlineContent = { Text("Detalles") },
                leadingContent = { Icon(Icons.Outlined.Info, null) },
                modifier = Modifier.clickable { vm.showDetails(channel); actionsFor = null }
            )
            ListItem(
                headlineContent = {
                    Text("Salir del canal", color = MaterialTheme.colorScheme.error)
                },
                leadingContent = {
                    Icon(Icons.Outlined.Logout, null, tint = MaterialTheme.colorScheme.error)
                },
                modifier = Modifier.clickable { leaveFor = channel; actionsFor = null }
            )
            Spacer(Modifier.height(24.dp))
        }
    }

    shareActionsFor?.let { share ->
        ModalBottomSheet(onDismissRequest = { shareActionsFor = null }) {
            Text(
                share.name ?: "(sin nombre)",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(horizontal = 24.dp, vertical = 8.dp)
            )
            HorizontalDivider()
            ListItem(
                headlineContent = { Text("Explorar") },
                supportingContent = { Text("Ver, reproducir y descargar sus ficheros") },
                leadingContent = { Icon(Icons.Outlined.Dns, null) },
                modifier = Modifier.clickable {
                    shareActionsFor = null
                    share.channelId?.let { ch ->
                        navController.navigate(Routes.files(ch, share.name ?: "", "/", share.collectionId ?: share.id))
                    }
                }
            )
            ListItem(
                headlineContent = { Text("Descargar al servidor") },
                supportingContent = {
                    Text("Encola todos los ficheros de esta colección compartida")
                },
                leadingContent = { Icon(Icons.Outlined.CloudDownload, null) },
                modifier = Modifier.clickable {
                    vm.downloadSharedToServer(share); shareActionsFor = null
                }
            )
            ListItem(
                headlineContent = {
                    Text("Eliminar colección", color = MaterialTheme.colorScheme.error)
                },
                leadingContent = {
                    Icon(Icons.Outlined.Delete, null, tint = MaterialTheme.colorScheme.error)
                },
                modifier = Modifier.clickable {
                    deleteShareFor = share; shareActionsFor = null
                }
            )
            Spacer(Modifier.height(24.dp))
        }
    }

    state.details?.let { d ->
        AlertDialog(
            onDismissRequest = vm::dismissDetails,
            title = { Text(d.name ?: "") },
            text = {
                Column {
                    DetailLine("Tipo", d.type ?: "-")
                    DetailLine("Ficheros", d.fileCount?.toString() ?: "-")
                    DetailLine("Carpetas", d.folderCount?.toString() ?: "-")
                    DetailLine("Tamaño", d.totalSizeText ?: Format.bytes(d.totalSize))
                    DetailLine("Audio", d.audioCount?.toString() ?: "-")
                    DetailLine("Vídeo", d.videoCount?.toString() ?: "-")
                    DetailLine("Fotos", d.photoCount?.toString() ?: "-")
                    DetailLine("Documentos", d.documentCount?.toString() ?: "-")
                    DetailLine("Indexando ahora", if (d.isRefreshing == true) "Sí" else "No")
                    DetailLine("Oculto", if (d.isHidden) "Sí" else "No")
                    state.detailsScan?.let { scan ->
                        HorizontalDivider(Modifier.padding(vertical = 8.dp))
                        Text(
                            if (scan.failed) "Último escaneo (falló)" else "Último escaneo",
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Spacer(Modifier.height(4.dp))
                        if (scan.total == 0) {
                            Text(
                                "No añadió nada nuevo",
                                style = MaterialTheme.typography.bodyMedium
                            )
                        } else {
                            ScanCountLines(scan)
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = vm::dismissDetails) { Text("Cerrar") }
            }
        )
    }

    state.scanSummary?.let { summary ->
        val scan = summary.result
        AlertDialog(
            onDismissRequest = vm::dismissScanSummary,
            title = {
                Text(
                    if (scan.failed) {
                        "«${summary.channelName}»: el escaneo falló"
                    } else {
                        "«${summary.channelName}» indexado"
                    }
                )
            },
            text = {
                Column {
                    if (scan.total == 0) {
                        Text(
                            if (scan.failed) {
                                "No llegó a indexar nada antes de fallar."
                            } else {
                                "No había ficheros nuevos que añadir."
                            }
                        )
                    } else {
                        if (scan.failed) {
                            Text("Se indexó esto antes de fallar:")
                            Spacer(Modifier.height(8.dp))
                        }
                        ScanCountLines(scan)
                        HorizontalDivider(Modifier.padding(vertical = 8.dp))
                        DetailLine("Total", scan.total.toString())
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = vm::dismissScanSummary) { Text("Cerrar") }
            }
        )
    }

    if (showCreate) {
        InputDialog(
            title = "Crear canal",
            label = "Nombre del canal",
            confirmLabel = "Crear",
            onConfirm = vm::createChannel,
            onDismiss = { showCreate = false }
        )
    }

    if (showJoin) {
        InputDialog(
            title = "Unirse a un canal",
            label = "Enlace o hash de invitación",
            confirmLabel = "Unirse",
            onConfirm = vm::joinByHash,
            onDismiss = { showJoin = false }
        )
    }

    scanFor?.let { channel ->
        com.mateof.tfm.ui.components.ScanOptionsDialog(
            channelName = channel.name,
            title = if (channel.hasDatabase) "Actualizar índice" else "Crear índice y escanear",
            confirmLabel = if (channel.hasDatabase) "Actualizar" else "Crear y escanear",
            initial = state.scanOptions,
            // A brand new index has nothing to skip, so a full scan is implicit.
            showForce = channel.hasDatabase,
            onConfirm = { options ->
                vm.scanChannel(channel, options)
                scanFor = null
            },
            onDismiss = { scanFor = null }
        )
    }

    leaveFor?.let { channel ->
        ConfirmDialog(
            title = "Salir de «${channel.name}»",
            text = "Se abandonará el canal en Telegram. El índice local también se eliminará.",
            confirmLabel = "Salir",
            destructive = true,
            onConfirm = { vm.leave(channel, deleteDb = true, deleteOnTelegram = false) },
            onDismiss = { leaveFor = null }
        )
    }

    deleteShareFor?.let { share ->
        ConfirmDialog(
            title = "Eliminar «${share.name ?: share.id}»",
            text = "Se retirará la colección compartida del servidor. Los ficheros originales en Telegram no se tocan.",
            confirmLabel = "Eliminar",
            destructive = true,
            onConfirm = { vm.deleteShare(share); deleteShareFor = null },
            onDismiss = { deleteShareFor = null }
        )
    }
}

private const val UNGROUPED_ID = 0L

@Composable
private fun FoldersBody(
    state: ChannelsUiState,
    mediaUrls: MediaUrls,
    onToggleFolder: (Long) -> Unit,
    onOpen: (ChannelDto) -> Unit,
    onMore: (ChannelDto) -> Unit
) {
    val data = state.folders
    if (data == null || (data.folders.isEmpty() && data.ungrouped.isEmpty())) {
        EmptyState("No hay carpetas configuradas en Telegram")
        return
    }
    // With an active search, force-expand every group so results are visible.
    val searching = state.search.isNotBlank()
    LazyColumn(modifier = Modifier.fillMaxSize()) {
        data.folders.forEach { folder ->
            val expanded = searching || folder.id in state.expandedFolders
            item(key = "h-${folder.id}") {
                FolderHeader(
                    title = folder.title ?: "(sin nombre)",
                    emoji = folder.iconEmoji,
                    count = folder.channels.size,
                    expanded = expanded,
                    onClick = { onToggleFolder(folder.id) }
                )
            }
            if (expanded) {
                items(folder.channels, key = { "${folder.id}-${it.id}" }) { channel ->
                    ChannelRow(
                        channel = channel,
                        imageUrl = mediaUrls.channelImage(channel.id),
                        onClick = { onOpen(channel) },
                        onMore = { onMore(channel) }
                    )
                }
            }
        }
        if (data.ungrouped.isNotEmpty()) {
            val expanded = searching || UNGROUPED_ID in state.expandedFolders
            item(key = "h-ungrouped") {
                FolderHeader(
                    title = "Sin carpeta",
                    emoji = null,
                    count = data.ungrouped.size,
                    expanded = expanded,
                    onClick = { onToggleFolder(UNGROUPED_ID) }
                )
            }
            if (expanded) {
                items(data.ungrouped, key = { "u-${it.id}" }) { channel ->
                    ChannelRow(
                        channel = channel,
                        imageUrl = mediaUrls.channelImage(channel.id),
                        onClick = { onOpen(channel) },
                        onMore = { onMore(channel) }
                    )
                }
            }
        }
        item { Spacer(Modifier.height(80.dp)) }
    }
}

@Composable
private fun FolderHeader(
    title: String,
    emoji: String?,
    count: Int,
    expanded: Boolean,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            if (expanded) Icons.Filled.ExpandMore else Icons.Filled.ChevronRight,
            contentDescription = if (expanded) "Colapsar" else "Expandir",
            tint = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(Modifier.width(4.dp))
        Icon(
            Icons.Outlined.Folder,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(Modifier.width(8.dp))
        if (!emoji.isNullOrBlank()) {
            Text(emoji, style = MaterialTheme.typography.titleSmall)
            Spacer(Modifier.width(6.dp))
        }
        Text(
            title,
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.weight(1f),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Text(
            count.toString(),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun SharedBody(
    shares: List<SharedCollectionDto>,
    onOpen: (SharedCollectionDto) -> Unit,
    onImport: () -> Unit,
    onMore: (SharedCollectionDto) -> Unit
) {
    LazyColumn(modifier = Modifier.fillMaxSize()) {
        item(key = "import") {
            androidx.compose.material3.OutlinedButton(
                onClick = onImport,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)
            ) {
                Icon(Icons.Outlined.Share, null, Modifier.size(18.dp))
                Text("Importar colección (.tfm o .json)", Modifier.padding(start = 8.dp))
            }
        }
        if (shares.isEmpty()) item(key = "empty") {
            Box(Modifier.height(320.dp)) { EmptyState("Aún no has importado ninguna colección compartida.") }
        }
        items(shares, key = { it.id }) { share ->
            SharedRow(share = share, onOpen = { onOpen(share) }, onMore = { onMore(share) })
        }
        item { Spacer(Modifier.height(80.dp)) }
    }
}

@Composable
private fun SharedRow(share: SharedCollectionDto, onOpen: () -> Unit, onMore: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onOpen)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(46.dp)
                .background(MaterialTheme.colorScheme.tertiaryContainer, CircleShape),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                Icons.Outlined.Share,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onTertiaryContainer
            )
        }
        Column(
            modifier = Modifier
                .weight(1f)
                .padding(horizontal = 12.dp)
        ) {
            Text(
                share.name ?: "(sin nombre)",
                style = MaterialTheme.typography.bodyLarge,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            val subtitle = buildString {
                share.description?.takeIf { it.isNotBlank() }?.let { append(it).append("  ·  ") }
                append("Canal ").append(share.channelId ?: "?")
            }
            Text(
                subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        IconButton(onClick = onMore) {
            Icon(Icons.Outlined.Info, contentDescription = "Acciones")
        }
    }
}

/**
 * The per-type breakdown of a scan. Types the scan did not add are still
 * listed, so "0 fotos" reads as "it looked and found none" rather than
 * leaving the reader wondering whether photos were scanned at all.
 */
@Composable
private fun ScanCountLines(scan: ChannelRefreshResultDto) {
    DetailLine("Vídeos", "+${scan.videos}")
    DetailLine("Audios", "+${scan.audios}")
    DetailLine("Fotos", "+${scan.photos}")
    DetailLine("Documentos", "+${scan.documents}")
}

@Composable
private fun DetailLine(label: String, value: String) {
    Row(modifier = Modifier.padding(vertical = 2.dp)) {
        Text(
            label,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.width(120.dp)
        )
        Text(value, style = MaterialTheme.typography.bodyMedium)
    }
}

@Composable
private fun ChannelRow(
    channel: ChannelDto,
    imageUrl: String?,
    scan: com.mateof.tfm.data.model.ChannelRefreshProgressDto? = null,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
    onMore: () -> Unit
) {
    val interaction = rememberInteraction()
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 8.dp, vertical = 2.dp)
            .pressScale(interaction, 0.98f)
            .clip(MaterialTheme.shapes.medium)
            .clickable(interactionSource = interaction, indication = androidx.compose.material3.ripple(), onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(modifier = Modifier.size(50.dp)) {
            Box(
                modifier = Modifier
                    .size(50.dp)
                    .clip(CircleShape)
                    .background(
                        androidx.compose.ui.graphics.Brush.linearGradient(
                            listOf(MaterialTheme.colorScheme.primaryContainer, MaterialTheme.colorScheme.tertiaryContainer)
                        )
                    ),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    (channel.name ?: "?").take(1).uppercase(),
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onPrimaryContainer
                )
                AsyncImage(
                    model = imageUrl,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .size(50.dp)
                        .clip(CircleShape)
                )
            }
            if (scan != null) {
                androidx.compose.material3.CircularProgressIndicator(
                    modifier = Modifier.size(50.dp),
                    strokeWidth = 2.5.dp
                )
            }
            if (channel.hasDatabase) {
                IndexedBadge(
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .size(18.dp)
                )
            }
        }
        Column(
            modifier = Modifier
                .weight(1f)
                .padding(horizontal = 14.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (channel.isFavorite) {
                    Icon(
                        Icons.Filled.Star,
                        contentDescription = "Favorito",
                        tint = com.mateof.tfm.ui.theme.TfmTheme.colors.folder,
                        modifier = Modifier.size(14.dp)
                    )
                    Spacer(Modifier.width(4.dp))
                }
                if (channel.isHidden) {
                    Icon(
                        Icons.Outlined.VisibilityOff,
                        contentDescription = "Oculto",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(14.dp)
                    )
                    Spacer(Modifier.width(4.dp))
                }
                Text(
                    channel.name ?: "(sin nombre)",
                    style = MaterialTheme.typography.titleSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            // Indexing is shown by the avatar badge, so it doesn't need a
            // redundant word in the subtitle.
            Text(
                if (scan != null) {
                    "Escaneando… " + (if (scan.newFiles > 0) "${scan.newFiles} nuevos" else "")
                } else buildString {
                    append(channel.type ?: "canal")
                    if (channel.isForum) append(" · con temas")
                    if (channel.isOwner) append(" · propio")
                },
                style = MaterialTheme.typography.bodySmall,
                color = if (scan != null) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        IconButton(onClick = onMore) {
            Icon(Icons.Filled.MoreVert, contentDescription = "Acciones", tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/**
 * Small badge overlaid on a channel avatar to mark that the channel already
 * has a local file index (i.e. is a valid upload/browse target).
 */
@Composable
private fun IndexedBadge(modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .background(MaterialTheme.colorScheme.primary, CircleShape)
            .border(1.5.dp, MaterialTheme.colorScheme.surface, CircleShape),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            Icons.Filled.Bookmark,
            contentDescription = "Canal indexado",
            tint = MaterialTheme.colorScheme.onPrimary,
            modifier = Modifier.size(11.dp)
        )
    }
}
