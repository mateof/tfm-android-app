package com.mateof.tfm.ui.screens.settings

import android.Manifest
import android.content.Context
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Backup
import androidx.compose.material.icons.outlined.PhoneAndroid
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mateof.tfm.core.Format
import com.mateof.tfm.data.model.ChannelDto
import com.mateof.tfm.data.prefs.ServerPreferences
import com.mateof.tfm.ui.components.ChannelFolderPicker
import com.mateof.tfm.ui.components.ChannelPickerSheet
import com.mateof.tfm.work.CameraBackupWorker
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.launch

@EntryPoint
@InstallIn(SingletonComponent::class)
interface DeviceSettingsEntryPoint {
    fun prefs(): ServerPreferences
    fun offlineStore(): com.mateof.tfm.data.offline.OfflineStore
}

private fun mediaPermissions() =
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) arrayOf(Manifest.permission.READ_MEDIA_IMAGES, Manifest.permission.READ_MEDIA_VIDEO)
    else arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE)

/** What lives on the phone: camera backup, offline music and the app lock. */
@Composable
fun DeviceSettingsSection() {
    val context = LocalContext.current
    val deps = remember { EntryPointAccessors.fromApplication(context.applicationContext, DeviceSettingsEntryPoint::class.java) }
    val prefs = deps.prefs()
    val backup by prefs.backup.collectAsStateWithLifecycle()
    val mp3 by prefs.offlineMp3.collectAsStateWithLifecycle()
    val lock by prefs.appLock.collectAsStateWithLifecycle()
    val offline by deps.offlineStore().tracks.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    var pickChannel by remember { mutableStateOf(false) }
    var pickFolderFor by remember { mutableStateOf<ChannelDto?>(null) }

    fun update(ctx: Context, enable: Boolean? = null, transform: (com.mateof.tfm.data.prefs.BackupSettings) -> com.mateof.tfm.data.prefs.BackupSettings) {
        scope.launch {
            prefs.saveBackup { b ->
                val next = transform(b)
                // Turning it on starts from now: the existing camera roll is not sent.
                if (enable == true && !b.enabled) next.copy(since = System.currentTimeMillis()) else next
            }
            CameraBackupWorker.schedule(ctx, prefs.backup.value)
        }
    }

    val askPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { granted ->
        if (granted.values.any { it }) {
            if (backup.channelId == null) pickChannel = true else update(context, enable = true) { it.copy(enabled = true) }
        }
    }

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)
    ) {
        Column(Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Outlined.Backup, null, tint = MaterialTheme.colorScheme.primary)
                Text("Copia de la cámara", style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(start = 8.dp))
            }
            HorizontalDivider(Modifier.padding(vertical = 12.dp))
            Toggle(
                "Subir fotos nuevas a un canal",
                if (backup.channelId != null) "A «${backup.channelName ?: backup.channelId}» · ${backup.path}" else "Elige el canal al activarla",
                backup.enabled
            ) { on ->
                if (on) askPermission.launch(mediaPermissions())
                else update(context) { it.copy(enabled = false) }
            }
            if (backup.enabled) {
                Toggle("Incluir vídeos", null, backup.videos) { v -> update(context) { it.copy(videos = v) } }
                Toggle("Solo con WiFi", null, backup.wifiOnly) { v -> update(context) { it.copy(wifiOnly = v) } }
                Toggle("Solo mientras carga", null, backup.chargingOnly) { v -> update(context) { it.copy(chargingOnly = v) } }
                Text(
                    if (backup.lastRun > 0) "Última comprobación: ${Format.date(java.time.Instant.ofEpochMilli(backup.lastRun).toString())}" +
                        if (backup.lastCount > 0) " · la última copia subió ${backup.lastCount}" else ""
                    else "Se copia cada hora; las fotos que ya tenías no se suben.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(vertical = 6.dp)
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = { CameraBackupWorker.runNow(context, backup) }) { Text("Copiar ahora") }
                    OutlinedButton(onClick = { pickChannel = true }) { Text("Cambiar destino") }
                }
            }
        }
    }

    Card(
        modifier = Modifier.fillMaxWidth().padding(top = 16.dp),
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)
    ) {
        Column(Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Outlined.PhoneAndroid, null, tint = MaterialTheme.colorScheme.primary)
                Text("En este móvil", style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(start = 8.dp))
            }
            HorizontalDivider(Modifier.padding(vertical = 12.dp))
            Toggle(
                "Guardar la música como MP3",
                "Al guardar sin conexión, el servidor la convierte (ocupa menos). Necesita FFmpeg; si no, se guarda el original.",
                mp3
            ) { v -> scope.launch { prefs.saveOfflineMp3(v) } }
            Text(
                "Música guardada: ${offline.size} pistas · ${Format.bytes(offline.values.sumOf { it.size })}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(bottom = 8.dp)
            )
            val canLock = remember {
                androidx.biometric.BiometricManager.from(context).canAuthenticate(
                    androidx.biometric.BiometricManager.Authenticators.BIOMETRIC_WEAK or
                        androidx.biometric.BiometricManager.Authenticators.DEVICE_CREDENTIAL
                ) == androidx.biometric.BiometricManager.BIOMETRIC_SUCCESS
            }
            Toggle(
                "Bloquear con huella",
                if (canLock) "Pide la huella o el bloqueo de pantalla al abrir la app"
                else "Configura una huella o un bloqueo de pantalla en el móvil para poder usarlo",
                lock && canLock
            ) { v -> if (canLock) scope.launch { prefs.saveAppLock(v) } }
        }
    }

    if (pickChannel) {
        ChannelPickerSheet(
            title = "Canal para la copia de la cámara",
            onPick = { ch -> pickChannel = false; pickFolderFor = ch },
            onDismiss = { pickChannel = false }
        )
    }
    pickFolderFor?.let { ch ->
        ChannelFolderPicker(
            channelId = ch.id.toString(),
            channelName = ch.name ?: "",
            title = "Carpeta de la copia en «${ch.name}»",
            confirmLabel = "Guardar aquí",
            onPick = { path ->
                pickFolderFor = null
                update(context, enable = true) {
                    it.copy(enabled = true, channelId = ch.id.toString(), channelName = ch.name, path = path)
                }
            },
            onDismiss = { pickFolderFor = null }
        )
    }
}

@Composable
private fun Toggle(title: String, subtitle: String?, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f).padding(end = 8.dp)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            if (subtitle != null) Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(checked = checked, onCheckedChange = onChange)
    }
}
