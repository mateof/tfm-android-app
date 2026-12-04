package com.mateof.tfm.ui.components

import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.InsertDriveFile
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Switch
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
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.mateof.tfm.core.ApiException
import com.mateof.tfm.core.Format
import com.mateof.tfm.core.userMessage
import com.mateof.tfm.data.model.ArchiveListingDto
import com.mateof.tfm.data.model.ArchiveOperationDto
import com.mateof.tfm.data.model.CompressRequest
import com.mateof.tfm.data.model.ExtractArchiveRequest
import com.mateof.tfm.data.repo.ArchiveOperations

/** Progress of an extraction or compression of local files, like the delete cards. */
@Composable
fun ArchiveProgressCard(
    op: ArchiveOperationDto,
    onCancel: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    val extract = op.kind != "compress"
    val name = (if (extract) op.source else op.destination ?: op.source)?.substringAfterLast('/') ?: ""
    val fraction = if (op.phase == "working" && (op.totalBytes > 0 || op.totalFiles > 0)) op.progress / 100f else null
    val animated by animateFloatAsState(fraction ?: 0f, label = "archive")
    Card(
        modifier = modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp).animateContentSize(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.25f)),
        shape = MaterialTheme.shapes.large
    ) {
        Column(Modifier.padding(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(
                        when (op.phase) {
                            "done" -> if (extract) "$name descomprimido" else "$name creado"
                            "failed" -> if (extract) "No se pudo descomprimir $name" else "No se pudo crear $name"
                            "cancelled" -> if (extract) "Descompresión cancelada" else "Compresión cancelada"
                            else -> if (op.cancelRequested) "Cancelando…" else if (extract) "Descomprimiendo $name" else "Creando $name"
                        },
                        style = MaterialTheme.typography.titleSmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        buildString {
                            if (op.automatic) append("Al terminar la descarga\n")
                            when (op.phase) {
                                "queued" -> append("Esperando a la operación en curso")
                                "preparing" -> append("Preparando…")
                                "working" -> {
                                    if (op.totalBytes > 0) append("${Format.bytes(op.processedBytes)} de ${Format.bytes(op.totalBytes)}")
                                    op.currentItem?.let { append("\n").append(it) }
                                }
                                "done" -> {
                                    op.destination?.let { append("En /$it") }
                                    if (op.archivesDeleted) append(" (comprimido borrado)")
                                    if (op.failedCount > 0) append("\n${op.failedCount} entradas no se pudieron procesar")
                                }
                                "failed" -> append(ArchiveOperations.errorText(op.errorCode, op.error))
                            }
                        }.trim(),
                        style = MaterialTheme.typography.bodySmall,
                        color = if (op.phase == "failed") MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 3,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                if (!op.finished && !op.cancelRequested) TextButton(onClick = onCancel) { Text("Cancelar") }
                if (op.finished) TextButton(onClick = onDismiss) { Text("Cerrar") }
            }
            if (!op.finished) {
                if (fraction == null) LinearProgressIndicator(Modifier.fillMaxWidth().padding(top = 10.dp))
                else LinearProgressIndicator(progress = { animated }, modifier = Modifier.fillMaxWidth().padding(top = 10.dp))
            }
        }
    }
}

private val OVERWRITE = listOf(
    "rename" to "Conservar los dos (renombrar el nuevo)",
    "skip" to "Omitir los que ya existen",
    "overwrite" to "Sobrescribirlos"
)

/**
 * Extract an archive of the local files: shows what it contains (or asks
 * for the password to see it) and the options.
 */
@Composable
fun ExtractArchiveDialog(
    path: String,
    name: String,
    loadEntries: suspend (password: String?) -> ArchiveListingDto,
    onExtract: (ExtractArchiveRequest) -> Unit,
    onDismiss: () -> Unit
) {
    var intoFolder by rememberSaveable { mutableStateOf(true) }
    var overwrite by rememberSaveable { mutableStateOf("rename") }
    var password by rememberSaveable { mutableStateOf("") }
    var listedWith by rememberSaveable { mutableStateOf("") }
    var deleteArchive by rememberSaveable { mutableStateOf(false) }
    var listing by remember { mutableStateOf<ArchiveListingDto?>(null) }
    var listingError by remember { mutableStateOf<String?>(null) }
    var loading by remember { mutableStateOf(true) }

    LaunchedEffect(path, listedWith) {
        loading = true
        listingError = null
        runCatching { loadEntries(listedWith.ifBlank { null }) }
            .onSuccess { listing = it }
            .onFailure { e ->
                listing = null
                listingError = when ((e as? ApiException)?.code) {
                    "password_required" -> "Escribe la contraseña para ver qué contiene"
                    null -> e.userMessage()
                    else -> ArchiveOperations.errorText(e.code, e.message)
                }
            }
        loading = false
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Descomprimir") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Text(name, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.height(10.dp))
                when {
                    loading -> Box(Modifier.fillMaxWidth().padding(16.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator(Modifier.size(28.dp)) }
                    listingError != null -> Text(listingError!!, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    listing != null -> ArchiveContents(listing!!)
                }
                Spacer(Modifier.height(12.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("En una carpeta nueva", style = MaterialTheme.typography.bodyLarge)
                        Text(
                            if (intoFolder) "En «${ArchiveOperations.baseName(name)}», junto al comprimido" else "Junto al comprimido",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(checked = intoFolder, onCheckedChange = { intoFolder = it })
                }
                Spacer(Modifier.height(8.dp))
                Text("Ficheros que ya existen", style = MaterialTheme.typography.labelLarge)
                OVERWRITE.forEach { (value, label) ->
                    Row(
                        Modifier.fillMaxWidth().clickable { overwrite = value },
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        RadioButton(selected = overwrite == value, onClick = { overwrite = value })
                        Text(label, style = MaterialTheme.typography.bodyMedium)
                    }
                }
                Spacer(Modifier.height(4.dp))
                OutlinedTextField(
                    value = password,
                    onValueChange = { password = it },
                    label = { Text("Contraseña (si la tiene)") },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    modifier = Modifier.fillMaxWidth()
                )
                if (password.isNotBlank() && password != listedWith) {
                    TextButton(onClick = { listedWith = password }) { Text("Ver contenido") }
                }
                Row(
                    Modifier.fillMaxWidth().clickable { deleteArchive = !deleteArchive },
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Checkbox(checked = deleteArchive, onCheckedChange = { deleteArchive = it })
                    Text("Borrar el comprimido cuando todo esté descomprimido", style = MaterialTheme.typography.bodyMedium)
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                onExtract(ExtractArchiveRequest(path = path, intoFolder = intoFolder, overwrite = overwrite, password = password.ifBlank { null }, deleteArchive = deleteArchive))
                onDismiss()
            }) { Text("Descomprimir") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancelar") } }
    )
}

@Composable
private fun ArchiveContents(listing: ArchiveListingDto) {
    Text(
        listOfNotNull(
            listing.format?.uppercase(),
            "${listing.fileCount} ficheros",
            Format.bytes(listing.totalSize),
            if (listing.volumeCount > 1) "${listing.volumeCount} volúmenes" else null,
            if (listing.isEncrypted) "con contraseña" else null
        ).joinToString(" · "),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant
    )
    Spacer(Modifier.height(6.dp))
    LazyColumn(Modifier.fillMaxWidth().heightIn(max = 180.dp)) {
        items(listing.entries, key = { it.path }) { e ->
            Row(Modifier.fillMaxWidth().padding(vertical = 3.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    if (e.isDirectory) Icons.Outlined.Folder else Icons.AutoMirrored.Outlined.InsertDriveFile,
                    null,
                    modifier = Modifier.size(16.dp),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.width(8.dp))
                Text(e.path, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                if (!e.isDirectory) Text(Format.bytes(e.size), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        if (listing.truncated) item {
            Text("y ${listing.fileCount + listing.folderCount - listing.entries.size} más", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

private val LEVELS = listOf("fastest" to "Rápida", "normal" to "Normal", "maximum" to "Máxima")
private val FORMAT_LABELS = mapOf("zip" to "ZIP", "7z" to "7z", "tar.gz" to "TAR.GZ")

/** Compress local files and folders into one archive, saved in their folder. */
@Composable
fun CompressDialog(
    paths: List<String>,
    defaultName: String,
    formats: List<String>,
    onCompress: (CompressRequest) -> Unit,
    onDismiss: () -> Unit
) {
    var name by rememberSaveable { mutableStateOf(defaultName) }
    var format by rememberSaveable { mutableStateOf("zip") }
    var level by rememberSaveable { mutableStateOf("normal") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Comprimir") },
        text = {
            Column {
                Text(
                    if (paths.size == 1) paths[0].substringAfterLast('/') else "${paths.size} elementos",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(10.dp))
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Nombre del comprimido") },
                    suffix = { Text(".$format") },
                    supportingText = { Text("Se guarda en la misma carpeta") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(8.dp))
                Text("Formato", style = MaterialTheme.typography.labelLarge)
                Row {
                    formats.forEach { f ->
                        FilterChip(selected = format == f, onClick = { format = f }, label = { Text(FORMAT_LABELS[f] ?: f) }, modifier = Modifier.padding(end = 6.dp))
                    }
                }
                if ("7z" !in formats) {
                    Text("7z necesita 7-Zip en el servidor", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Spacer(Modifier.height(8.dp))
                Text("Compresión", style = MaterialTheme.typography.labelLarge)
                Row {
                    LEVELS.forEach { (value, label) ->
                        FilterChip(selected = level == value, onClick = { level = value }, label = { Text(label) }, modifier = Modifier.padding(end = 6.dp))
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = name.isNotBlank(),
                onClick = {
                    onCompress(CompressRequest(paths = paths, name = name.trim(), format = format, level = level))
                    onDismiss()
                }
            ) { Text("Comprimir") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancelar") } }
    )
}

/** "Extract when the download finishes" chosen in [AutoExtractDialog]. */
data class AutoExtractChoice(val extract: Boolean, val deleteAfter: Boolean, val password: String?)

/**
 * Asked before a download to the server that includes archives or folders
 * (servers with `transfers.autoExtract`): download as is, or extract the
 * archives when they finish.
 */
@Composable
fun AutoExtractDialog(
    title: String,
    onConfirm: (AutoExtractChoice) -> Unit,
    onDismiss: () -> Unit
) {
    var extract by rememberSaveable { mutableStateOf(false) }
    var deleteAfter by rememberSaveable { mutableStateOf(false) }
    var password by rememberSaveable { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Descargar al servidor") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Text(title, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.height(12.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Descomprimir los comprimidos al terminar", style = MaterialTheme.typography.bodyLarge)
                        Text(
                            "Zip, rar, 7z, tar… en una carpeta con el nombre de cada uno. Los que van por partes se descomprimen cuando se han descargado todas.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(checked = extract, onCheckedChange = { extract = it })
                }
                if (extract) {
                    Row(
                        Modifier.fillMaxWidth().padding(top = 6.dp).clickable { deleteAfter = !deleteAfter },
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Checkbox(checked = deleteAfter, onCheckedChange = { deleteAfter = it })
                        Text("Borrar los comprimidos cuando todo esté descomprimido", style = MaterialTheme.typography.bodyMedium)
                    }
                    OutlinedTextField(
                        value = password,
                        onValueChange = { password = it },
                        label = { Text("Contraseña (si la tienen)") },
                        supportingText = { Text("No se guarda: si el servidor se reinicia, se conservan sin descomprimir") },
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                onConfirm(AutoExtractChoice(extract, extract && deleteAfter, password.ifBlank { null }?.takeIf { extract }))
                onDismiss()
            }) { Text("Descargar") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancelar") } }
    )
}
