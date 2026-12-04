package com.mateof.tfm.ui.screens.local

import androidx.compose.material.icons.outlined.DriveFileMove
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.Settings
import com.mateof.tfm.data.repo.TrackKeys
import com.mateof.tfm.ui.components.ScreenHeader
import com.mateof.tfm.ui.components.SkeletonList
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.outlined.Archive
import androidx.compose.material.icons.outlined.CleaningServices
import androidx.compose.material.icons.outlined.Unarchive
import androidx.compose.material.icons.outlined.CloudUpload
import androidx.compose.material.icons.outlined.CreateNewFolder
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.OpenInNew
import androidx.compose.material.icons.outlined.UploadFile
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavHostController
import com.mateof.tfm.core.Format
import com.mateof.tfm.data.model.ApiFileDto
import com.mateof.tfm.ui.components.ConfirmDialog
import com.mateof.tfm.ui.components.EmptyState
import com.mateof.tfm.ui.components.ErrorState
import com.mateof.tfm.ui.components.FileRow
import com.mateof.tfm.ui.components.FullScreenSpinnerOverlay
import com.mateof.tfm.ui.components.InputDialog
import com.mateof.tfm.ui.components.LoadingBox
import com.mateof.tfm.ui.nav.Routes
import com.mateof.tfm.ui.screens.files.PlayAction

private val FILTERS = listOf(
    "all" to "Todo",
    "audio" to "Audio",
    "video" to "Vídeo",
    "photo" to "Fotos",
    "document" to "Docs"
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LocalScreen(navController: NavHostController, vm: LocalViewModel = hiltViewModel()) {
    val state by vm.state.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }

    var actionsFor by remember { mutableStateOf<ApiFileDto?>(null) }
    var renameFor by remember { mutableStateOf<ApiFileDto?>(null) }
    var deleteFor by remember { mutableStateOf<List<String>?>(null) }
    var channelPickerFor by remember { mutableStateOf<List<String>?>(null) }
    var copyMoveFor by remember { mutableStateOf<Pair<List<String>, Boolean>?>(null) }
    val pendingUpload by vm.pendingUpload.collectAsStateWithLifecycle()
    // (paths, channel) once a target channel is chosen; drives the folder picker.
    var folderPickerFor by remember {
        mutableStateOf<Pair<List<String>, com.mateof.tfm.data.model.ChannelDto>?>(null)
    }
    var extractFor by remember { mutableStateOf<ApiFileDto?>(null) }
    var compressFor by remember { mutableStateOf<List<String>?>(null) }
    var showCreateFolder by rememberSaveable { mutableStateOf(false) }
    var confirmClearCache by rememberSaveable { mutableStateOf(false) }

    val pickFiles = rememberLauncherForActivityResult(
        ActivityResultContracts.GetMultipleContents()
    ) { uris -> vm.uploadFromDevice(uris) }

    LaunchedEffect(state.snackbar) {
        state.snackbar?.let {
            snackbarHostState.showSnackbar(it)
            vm.snackbarShown()
        }
    }

    BackHandler(enabled = state.selection.isNotEmpty()) { vm.clearSelection() }
    BackHandler(enabled = state.selection.isEmpty() && state.path.isNotBlank()) {
        vm.navigateUp()
    }

    val nowPlaying by vm.nowPlaying.collectAsStateWithLifecycle()
    val cueUi by vm.cue.state.collectAsStateWithLifecycle()
    cueUi?.let { com.mateof.tfm.ui.components.CueSheetSheet(vm.cue, it) }
    val mediaUrls = com.mateof.tfm.ui.screens.channels.rememberMediaUrls()

    Scaffold(
        containerColor = androidx.compose.ui.graphics.Color.Transparent,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            if (state.selection.isNotEmpty()) {
                TopAppBar(
                    title = { Text("${state.selection.size} seleccionados") },
                    navigationIcon = {
                        IconButton(onClick = vm::clearSelection) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, "Cancelar selección")
                        }
                    },
                    actions = {
                        IconButton(onClick = {
                            channelPickerFor = state.selection.toList()
                        }) {
                            Icon(Icons.Outlined.CloudUpload, "Subir a canal")
                        }
                        IconButton(onClick = { copyMoveFor = state.selection.toList() to false }) {
                            Icon(Icons.Outlined.ContentCopy, "Copiar a…")
                        }
                        IconButton(onClick = { copyMoveFor = state.selection.toList() to true }) {
                            Icon(Icons.Outlined.DriveFileMove, "Mover a…")
                        }
                        if (vm.archivesSupported) {
                            IconButton(onClick = { compressFor = state.selection.toList() }) {
                                Icon(Icons.Outlined.Archive, "Comprimir")
                            }
                        }
                        IconButton(onClick = { deleteFor = state.selection.toList() }) {
                            Icon(Icons.Outlined.Delete, "Eliminar")
                        }
                    }
                )
            } else {
                ScreenHeader(
                    title = "Local",
                    subtitle = "Servidor · /" + state.path,
                    onBack = if (state.path.isNotBlank()) ({ vm.navigateUp() }) else null
                ) {
                    IconButton(onClick = { showCreateFolder = true }) {
                        Icon(Icons.Outlined.CreateNewFolder, "Nueva carpeta")
                    }
                    IconButton(onClick = { confirmClearCache = true }) {
                        Icon(Icons.Outlined.CleaningServices, "Vaciar caché streaming")
                    }
                    IconButton(onClick = { navController.navigate(Routes.SETTINGS) }) {
                        Icon(Icons.Outlined.Settings, "Ajustes")
                    }
                }
            }
        },
        floatingActionButton = {
            FloatingActionButton(onClick = { pickFiles.launch("*/*") }) {
                Icon(Icons.Outlined.UploadFile, "Subir fichero")
            }
        }
    ) { padding ->
        Column(modifier = Modifier.fillMaxSize().padding(padding)) {
            Row(
                modifier = Modifier
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 12.dp, vertical = 4.dp)
            ) {
                FILTERS.forEach { (value, label) ->
                    FilterChip(
                        selected = state.filter == value,
                        onClick = { vm.setFilter(value) },
                        label = { Text(label) },
                        modifier = Modifier.padding(horizontal = 4.dp)
                    )
                }
            }

            val deletes by vm.deletes.collectAsStateWithLifecycle()
            deletes.values.filter { it.kind == "local" }.forEach { op ->
                com.mateof.tfm.ui.components.DeleteProgressCard(op, onCancel = { vm.cancelDelete(op.id!!) }, onDismiss = { vm.dismissDelete(op.id!!) })
            }
            val archives by vm.archives.collectAsStateWithLifecycle()
            archives.values.forEach { op ->
                com.mateof.tfm.ui.components.ArchiveProgressCard(op, onCancel = { vm.cancelArchive(op.id!!) }, onDismiss = { vm.dismissArchive(op.id!!) })
            }
            when {
                state.loading -> SkeletonList()
                state.error != null -> ErrorState(state.error!!, onRetry = { vm.load() })
                state.items.isEmpty() -> EmptyState("Carpeta vacía")
                else -> LazyColumn(modifier = Modifier.fillMaxSize()) {
                    items(state.items, key = { it.id }) { file ->
                        FileRow(
                            file = file,
                            subtitle = if (file.isFile) {
                                (if (vm.cueSupported && com.mateof.tfm.data.repo.CueSheets.isCue(file)) "Álbum CUE  ·  " else "") +
                                (file.sizeText ?: Format.bytes(file.size)) +
                                    (file.type?.let { "  ·  $it" } ?: "")
                            } else "Carpeta",
                            selected = file.id in state.selection,
                            thumbnailUrl = mediaUrls.thumbnail(file),
                            playing = file.isFile && nowPlaying.mediaId == TrackKeys.local(file.id),
                            onClick = {
                                when {
                                    state.selection.isNotEmpty() -> vm.toggleSelection(file)
                                    vm.cueSupported && com.mateof.tfm.data.repo.CueSheets.isCue(file) -> vm.cue.open(file.id, file.name)
                                    !file.isFile -> vm.navigateTo(file.id)
                                    else -> when (val action = vm.play(file)) {
                                        is PlayAction.OpenVideo -> navController.navigate(
                                            Routes.video(action.url, action.title, action.channelId, action.fileId)
                                        )
                                        is PlayAction.OpenImage -> navController.navigate(
                                            Routes.image(action.url, action.title)
                                        )
                                        PlayAction.AudioStarted -> Unit
                                        PlayAction.HandedOff -> Unit
                                        PlayAction.None -> actionsFor = file
                                    }
                                }
                            },
                            onLongClick = { vm.toggleSelection(file) },
                            trailing = {
                                IconButton(onClick = { actionsFor = file }) {
                                    Icon(Icons.Filled.MoreVert, "Acciones")
                                }
                            }
                        )
                    }
                    if (state.hasNext) {
                        item {
                            TextButton(
                                onClick = { vm.load(more = true) },
                                enabled = !state.loadingMore,
                                modifier = Modifier.fillMaxWidth().padding(8.dp)
                            ) {
                                Text(if (state.loadingMore) "Cargando…" else "Cargar más")
                            }
                        }
                    }
                    item { Spacer(Modifier.height(88.dp)) }
                }
            }
        }
    }

    FullScreenSpinnerOverlay(visible = state.busy)

    actionsFor?.let { file ->
        ModalBottomSheet(onDismissRequest = { actionsFor = null }) {
            Text(
                file.name,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(horizontal = 24.dp, vertical = 8.dp)
            )
            HorizontalDivider()
            ListItem(
                headlineContent = { Text("Subir a un canal de Telegram") },
                leadingContent = { Icon(Icons.Outlined.CloudUpload, null) },
                modifier = Modifier.clickable {
                    channelPickerFor = listOf(file.id)
                    actionsFor = null
                }
            )
            if (file.isFile) {
                ListItem(
                    headlineContent = { Text("Descargar al dispositivo") },
                    leadingContent = { Icon(Icons.Outlined.Download, null) },
                    modifier = Modifier.clickable {
                        vm.downloadToDevice(file); actionsFor = null
                    }
                )
                ListItem(
                    headlineContent = { Text("Abrir con app externa…") },
                    supportingContent = { Text("Elige otra app del sistema") },
                    leadingContent = { Icon(Icons.Outlined.OpenInNew, null) },
                    modifier = Modifier.clickable {
                        vm.openWithSystem(file); actionsFor = null
                    }
                )
            }
            if (vm.archivesSupported && vm.isArchive(file)) {
                ListItem(
                    headlineContent = { Text("Descomprimir…") },
                    supportingContent = { Text("Ver qué contiene y extraerlo aquí") },
                    leadingContent = { Icon(Icons.Outlined.Unarchive, null) },
                    modifier = Modifier.clickable { extractFor = file; actionsFor = null }
                )
            }
            if (vm.archivesSupported) {
                ListItem(
                    headlineContent = { Text("Comprimir…") },
                    leadingContent = { Icon(Icons.Outlined.Archive, null) },
                    modifier = Modifier.clickable { compressFor = listOf(file.id); actionsFor = null }
                )
            }
            ListItem(
                headlineContent = { Text("Renombrar") },
                leadingContent = { Icon(Icons.Outlined.Edit, null) },
                modifier = Modifier.clickable { renameFor = file; actionsFor = null }
            )
            ListItem(
                headlineContent = { Text("Eliminar", color = MaterialTheme.colorScheme.error) },
                leadingContent = {
                    Icon(Icons.Outlined.Delete, null, tint = MaterialTheme.colorScheme.error)
                },
                modifier = Modifier.clickable {
                    deleteFor = listOf(file.id); actionsFor = null
                }
            )
            Spacer(Modifier.height(24.dp))
        }
    }

    extractFor?.let { file ->
        com.mateof.tfm.ui.components.ExtractArchiveDialog(
            path = file.id,
            name = file.name,
            loadEntries = { password -> vm.archiveEntries(file.id, password) },
            onExtract = vm::extract,
            onDismiss = { extractFor = null }
        )
    }

    compressFor?.let { paths ->
        val formats by vm.archiveFormats.collectAsStateWithLifecycle()
        com.mateof.tfm.ui.components.CompressDialog(
            paths = paths,
            defaultName = vm.compressName(paths),
            formats = formats,
            onCompress = vm::compress,
            onDismiss = { compressFor = null }
        )
    }

    renameFor?.let { file ->
        InputDialog(
            title = "Renombrar",
            label = "Nuevo nombre",
            initialValue = file.name,
            confirmLabel = "Renombrar",
            onConfirm = { vm.rename(file, it) },
            onDismiss = { renameFor = null }
        )
    }

    deleteFor?.let { paths ->
        ConfirmDialog(
            title = "Eliminar ${paths.size} elemento(s)",
            text = "Se eliminarán del disco del servidor. Esta acción es irreversible.",
            confirmLabel = "Eliminar",
            destructive = true,
            onConfirm = { vm.delete(paths) },
            onDismiss = { deleteFor = null }
        )
    }

    if (showCreateFolder) {
        InputDialog(
            title = "Nueva carpeta",
            label = "Nombre",
            confirmLabel = "Crear",
            onConfirm = vm::createFolder,
            onDismiss = { showCreateFolder = false }
        )
    }

    if (confirmClearCache) {
        ConfirmDialog(
            title = "Vaciar caché de streaming",
            text = "Se libera el espacio de la caché temporal. La próxima reproducción volverá a descargar lo necesario.",
            confirmLabel = "Vaciar",
            onConfirm = vm::clearStreamCache,
            onDismiss = { confirmClearCache = false }
        )
    }

    channelPickerFor?.let { paths ->
        com.mateof.tfm.ui.components.ChannelPickerSheet(
            onPick = { channel ->
                folderPickerFor = paths to channel
                channelPickerFor = null
            },
            onDismiss = { channelPickerFor = null }
        )
    }

    folderPickerFor?.let { (paths, channel) ->
        com.mateof.tfm.ui.components.ChannelFolderPicker(
            channelId = channel.id.toString(),
            channelName = channel.name ?: "",
            onPick = { targetPath ->
                vm.prepareUpload(paths, channel, targetPath)
                folderPickerFor = null
            },
            onDismiss = { folderPickerFor = null }
        )
    }

    copyMoveFor?.let { (paths, move) ->
        com.mateof.tfm.ui.components.LocalFolderPicker(
            title = if (move) "Mover ${paths.size} elementos a…" else "Copiar ${paths.size} elementos a…",
            confirmLabel = if (move) "Mover aquí" else "Copiar aquí",
            onPick = { target -> vm.copyOrMove(paths, target, move); copyMoveFor = null },
            onDismiss = { copyMoveFor = null }
        )
    }

    pendingUpload?.let { p ->
        val pv = p.preview
        androidx.compose.material3.AlertDialog(
            onDismissRequest = vm::cancelUpload,
            title = { Text("Subir a «${p.channel.name}»") },
            text = {
                Column {
                    Text("${pv.filesToUpload} ficheros · ${Format.bytes(pv.bytesToUpload)} a enviar")
                    if (pv.newFiles > 0) Text("• ${pv.newFiles} nuevos", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    if (pv.replacedFiles > 0) Text("• ${pv.replacedFiles} reemplazan una versión anterior", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    if (pv.skippedNewerInChannel > 0) Text("• ${pv.skippedNewerInChannel} omitidos: el canal tiene una versión más nueva", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    if (pv.skippedEmpty > 0) Text("• ${pv.skippedEmpty} vacíos, no se envían", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    if (pv.foldersToCreate > 0) Text("• ${pv.foldersToCreate} carpetas nuevas", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    if (pv.duplicates.isNotEmpty()) Text(
                        "• ${pv.duplicates.size} ya están en el canal en otra carpeta",
                        color = com.mateof.tfm.ui.theme.TfmTheme.colors.warning
                    )
                    if (!pv.targetFolderExists) Text("La carpeta de destino no existe: irán a la raíz del canal.", color = com.mateof.tfm.ui.theme.TfmTheme.colors.warning)
                }
            },
            confirmButton = {
                TextButton(onClick = vm::confirmUpload, enabled = pv.filesToUpload > 0 || pv.foldersToCreate > 0) { Text("Subir") }
            },
            dismissButton = { TextButton(onClick = vm::cancelUpload) { Text("Cancelar") } }
        )
    }
}
