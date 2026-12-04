package com.mateof.tfm.ui.screens.share

import android.net.Uri
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.InsertDriveFile
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.Storage
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.navigation.NavHostController
import com.mateof.tfm.core.Format
import com.mateof.tfm.data.model.ChannelDto
import com.mateof.tfm.ui.components.AuroraBackground
import com.mateof.tfm.ui.components.ChannelFolderPicker
import com.mateof.tfm.ui.components.ChannelPickerSheet
import com.mateof.tfm.ui.components.IconTile
import com.mateof.tfm.ui.components.LocalFolderPicker
import com.mateof.tfm.ui.components.ScreenHeader
import com.mateof.tfm.ui.nav.IntentRouter
import com.mateof.tfm.ui.theme.TfmTheme
import com.mateof.tfm.util.Uploads
import com.mateof.tfm.work.UploadTarget
import com.mateof.tfm.work.UploadWorker

/** Files shared to TFM from another app: choose a channel or the local storage. */
@Composable
fun ShareTargetScreen(navController: NavHostController) {
    val context = LocalContext.current
    val uris = remember { IntentRouter.consumeShared() }
    val files = remember(uris) { uris.map { runCatching { Uploads.describe(context, it) }.getOrNull() } }
    var pickChannel by remember { mutableStateOf(false) }
    var folderFor by remember { mutableStateOf<ChannelDto?>(null) }
    var pickLocal by remember { mutableStateOf(false) }

    fun send(target: UploadTarget) {
        UploadWorker.enqueue(context, uris, target)
        android.widget.Toast.makeText(context, "${uris.size} fichero(s) subiéndose; mira las notificaciones", android.widget.Toast.LENGTH_LONG).show()
        navController.popBackStack()
    }

    Scaffold(
        containerColor = Color.Transparent,
        topBar = { ScreenHeader("Subir a TFM", subtitle = "${uris.size} fichero(s) compartidos", onBack = { navController.popBackStack() }) }
    ) { padding ->
        AuroraBackground(Modifier.fillMaxSize().padding(padding)) {
            LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                item {
                    Destination(Icons.Outlined.Folder, TfmTheme.colors.folder, "A un canal de Telegram", "Elige el canal y la carpeta") { pickChannel = true }
                }
                item {
                    Destination(Icons.Outlined.Storage, TfmTheme.colors.audio, "Al almacenamiento local del servidor", "Elige la carpeta") { pickLocal = true }
                }
                item { Text("Ficheros", style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(top = 8.dp)) }
                items(files) { f ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.AutoMirrored.Outlined.InsertDriveFile, null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(20.dp))
                        Text(
                            (f?.name ?: "Fichero") + (f?.size?.takeIf { it > 0 }?.let { " · ${Format.bytes(it)}" } ?: ""),
                            maxLines = 1, overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(start = 10.dp)
                        )
                    }
                }
                if (uris.isEmpty()) item { Text("No llegó ningún fichero.", color = MaterialTheme.colorScheme.onSurfaceVariant) }
            }
        }
    }

    if (pickChannel) {
        ChannelPickerSheet(onPick = { pickChannel = false; folderFor = it }, onDismiss = { pickChannel = false })
    }
    folderFor?.let { ch ->
        ChannelFolderPicker(
            channelId = ch.id.toString(),
            channelName = ch.name ?: "",
            onPick = { path -> folderFor = null; send(UploadTarget(ch.id.toString(), path, ch.name ?: "Canal")) },
            onDismiss = { folderFor = null }
        )
    }
    if (pickLocal) {
        LocalFolderPicker(
            title = "Subir al almacenamiento local",
            confirmLabel = "Subir aquí",
            onPick = { path -> pickLocal = false; send(UploadTarget(null, path, "Almacenamiento local")) },
            onDismiss = { pickLocal = false }
        )
    }
}

@Composable
private fun Destination(icon: ImageVector, tint: Color, title: String, subtitle: String, onClick: () -> Unit) {
    Card(
        Modifier.fillMaxWidth().clickable(onClick = onClick),
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh)
    ) {
        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            IconTile(icon, tint, size = 52.dp)
            Column(Modifier.padding(start = 14.dp)) {
                Text(title, style = MaterialTheme.typography.titleMedium)
                Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}
