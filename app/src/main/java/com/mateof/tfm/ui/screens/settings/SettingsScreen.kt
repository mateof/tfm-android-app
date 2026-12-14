package com.mateof.tfm.ui.screens.settings

import androidx.compose.material.icons.outlined.NewReleases
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Switch
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AccountCircle
import androidx.compose.material.icons.outlined.Android
import androidx.compose.material.icons.outlined.Dns
import androidx.compose.material.icons.outlined.Logout
import androidx.compose.material.icons.outlined.Movie
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Switch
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.navigation.NavHostController
import com.mateof.tfm.core.apiCall
import com.mateof.tfm.core.apiCallNullable
import com.mateof.tfm.core.userMessage
import com.mateof.tfm.data.api.AuthApi
import com.mateof.tfm.data.api.ConfigApi
import com.mateof.tfm.data.api.SystemApi
import com.mateof.tfm.data.model.AppConfigDto
import com.mateof.tfm.data.model.SystemInfoDto
import com.mateof.tfm.data.model.TelegramUserDto
import com.mateof.tfm.data.prefs.ServerPreferences
import com.mateof.tfm.data.prefs.VideoPlayerChoice
import com.mateof.tfm.util.VideoPlayers
import com.mateof.tfm.ui.components.ConfirmDialog
import com.mateof.tfm.ui.components.ErrorState
import com.mateof.tfm.ui.components.LoadingBox
import com.mateof.tfm.ui.nav.Routes
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import javax.inject.Inject

enum class UpdatePhase { IDLE, CHECKING, UP_TO_DATE, AVAILABLE, DOWNLOADING, ERROR }

data class UpdateUiState(
    val phase: UpdatePhase = UpdatePhase.IDLE,
    val info: com.mateof.tfm.update.UpdateInfo? = null,
    val progress: Int = 0,
    val message: String? = null
)

data class SettingsUiState(
    val loading: Boolean = true,
    val error: String? = null,
    val info: SystemInfoDto? = null,
    val user: TelegramUserDto? = null,
    val config: AppConfigDto? = null,
    val saving: Boolean = false,
    val loggedOut: Boolean = false,
    val snackbar: String? = null,
    val serverUrl: String = "",
    val appVersion: String = "",
    val update: UpdateUiState = UpdateUiState(),
    val videoPlayer: String = VideoPlayerChoice.INTERNAL,
    val videoApps: List<VideoPlayers.PlayerApp> = emptyList(),
    val themeMode: String = "dark",
    val dynamicColor: Boolean = false,
    val serverNotifications: Boolean = true,
    // GitHub releases of the server, as the server itself reports them (4.x).
    val serverVersion: com.mateof.tfm.data.model.ServerVersionDto? = null,
    val features: Set<String> = emptySet()
)

@HiltViewModel
class SettingsViewModel @Inject constructor(
    private val systemApi: SystemApi,
    private val authApi: AuthApi,
    private val configApi: ConfigApi,
    private val updater: com.mateof.tfm.update.AppUpdater,
    private val videoPlayers: VideoPlayers,
    private val prefs: ServerPreferences,
    private val capabilities: com.mateof.tfm.data.repo.ServerCapabilities,
    private val session: com.mateof.tfm.data.repo.UserSession
) : ViewModel() {

    /** Signed in with a name and password: the app has a key of its own to give back. */
    val signedInAsUser: Boolean get() = session.signedInAsUser

    /** The administrator's account has profiles: "Cambiar de perfil". */
    val profiles = session.profiles

    /** Signs this app out (its key is revoked). */
    fun signOut(then: () -> Unit) = viewModelScope.launch {
        session.signOut()
        then()
    }

    fun setThemeMode(mode: String) = viewModelScope.launch { prefs.saveThemeMode(mode) }
    fun setDynamicColor(on: Boolean) = viewModelScope.launch { prefs.saveDynamicColor(on) }
    fun setServerNotifications(on: Boolean) = viewModelScope.launch { prefs.saveServerNotifications(on) }

    private val _state = MutableStateFlow(
        SettingsUiState(
            serverUrl = prefs.current.baseUrl,
            appVersion = updater.currentVersion,
            videoPlayer = prefs.videoPlayer.value,
            videoApps = videoPlayers.installed()
        )
    )
    val state = _state.asStateFlow()

    init {
        load()
        viewModelScope.launch {
            prefs.themeMode.collect { _state.value = _state.value.copy(themeMode = it) }
        }
        viewModelScope.launch {
            prefs.dynamicColor.collect { _state.value = _state.value.copy(dynamicColor = it) }
        }
        viewModelScope.launch {
            prefs.serverNotifications.collect { _state.value = _state.value.copy(serverNotifications = it) }
        }
        viewModelScope.launch {
            prefs.videoPlayer.collect { _state.value = _state.value.copy(videoPlayer = it) }
        }
    }

    fun setVideoPlayer(value: String) {
        viewModelScope.launch { prefs.saveVideoPlayer(value) }
    }

    fun load() {
        viewModelScope.launch {
            _state.value = _state.value.copy(loading = true, error = null)
            // The three reads are independent — run them in parallel.
            runCatching {
                coroutineScope {
                    val info = async { runCatching { apiCall { systemApi.info() } }.getOrNull() }
                    val user = async { runCatching { apiCall { authApi.me() } }.getOrNull() }
                    val config = async { runCatching { apiCall { configApi.get() } }.getOrNull() }
                    val version = async { runCatching { apiCall { systemApi.version() } }.getOrNull() }
                    val caps = async { capabilities.refresh(force = true) }
                    _state.value = _state.value.copy(serverVersion = version.await(), features = caps.await())
                    Triple(info.await(), user.await(), config.await())
                }
            }.onSuccess { (info, user, config) ->
                if (info == null && user == null && config == null) {
                    _state.value = _state.value.copy(
                        loading = false,
                        error = "No se pudo contactar con el servidor"
                    )
                } else {
                    _state.value = _state.value.copy(
                        loading = false, info = info, user = user, config = config
                    )
                }
            }
        }
    }

    fun saveConfig(
        maxSimultaneousDownloads: Int?,
        parallelTransfers: Int?,
        downloadConnections: Int?,
        checkHash: Boolean?,
        showHiddenChannels: Boolean?
    ) {
        viewModelScope.launch {
            _state.value = _state.value.copy(saving = true)
            val body = buildJsonObject {
                maxSimultaneousDownloads?.let { put("maxSimultaneousDownloads", JsonPrimitive(it)) }
                parallelTransfers?.let { put("parallelTransfers", JsonPrimitive(it)) }
                downloadConnections?.let { put("downloadConnections", JsonPrimitive(it)) }
                checkHash?.let { put("checkHash", JsonPrimitive(it)) }
                showHiddenChannels?.let { put("showHiddenChannels", JsonPrimitive(it)) }
            }
            runCatching { apiCall { configApi.patch(body) } }
                .onSuccess { updated ->
                    _state.value = _state.value.copy(
                        saving = false,
                        config = updated,
                        snackbar = "Configuración guardada"
                    )
                }
                .onFailure { e ->
                    _state.value = _state.value.copy(saving = false, snackbar = e.userMessage())
                }
        }
    }

    fun logout() {
        viewModelScope.launch {
            _state.value = _state.value.copy(saving = true)
            runCatching { apiCallNullable { authApi.logout() } }
                .onSuccess { _state.value = _state.value.copy(saving = false, loggedOut = true) }
                .onFailure { e ->
                    _state.value = _state.value.copy(saving = false, snackbar = e.userMessage())
                }
        }
    }

    // ------------------------------------------------------------- updates

    fun checkForUpdate() {
        _state.value = _state.value.copy(update = UpdateUiState(phase = UpdatePhase.CHECKING))
        viewModelScope.launch {
            val result = updater.check()
            _state.value = _state.value.copy(
                update = when (result) {
                    is com.mateof.tfm.update.UpdateCheck.UpToDate ->
                        UpdateUiState(phase = UpdatePhase.UP_TO_DATE)
                    is com.mateof.tfm.update.UpdateCheck.Available ->
                        UpdateUiState(phase = UpdatePhase.AVAILABLE, info = result.info)
                    is com.mateof.tfm.update.UpdateCheck.Error ->
                        UpdateUiState(phase = UpdatePhase.ERROR, message = result.message)
                }
            )
        }
    }

    fun downloadAndInstall() {
        val info = _state.value.update.info ?: return
        if (!updater.canInstall()) {
            updater.requestInstallPermission()
            _state.value = _state.value.copy(
                snackbar = "Permite instalar apps de esta fuente y vuelve a intentarlo"
            )
            return
        }
        _state.value = _state.value.copy(
            update = _state.value.update.copy(phase = UpdatePhase.DOWNLOADING, progress = 0)
        )
        viewModelScope.launch {
            val file = updater.download(info) { pct ->
                _state.value = _state.value.copy(
                    update = _state.value.update.copy(progress = pct.coerceAtLeast(0))
                )
            }
            if (file != null) {
                updater.install(file)
                _state.value = _state.value.copy(update = UpdateUiState())
            } else {
                _state.value = _state.value.copy(
                    update = UpdateUiState(
                        phase = UpdatePhase.ERROR,
                        message = "No se pudo descargar el APK"
                    )
                )
            }
        }
    }

    fun dismissUpdate() {
        _state.value = _state.value.copy(update = UpdateUiState())
    }

    fun snackbarShown() {
        _state.value = _state.value.copy(snackbar = null)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(navController: NavHostController, vm: SettingsViewModel = hiltViewModel()) {
    val state by vm.state.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    var confirmLogout by rememberSaveable { mutableStateOf(false) }

    LaunchedEffect(state.snackbar) {
        state.snackbar?.let {
            snackbarHostState.showSnackbar(it)
            vm.snackbarShown()
        }
    }

    LaunchedEffect(state.loggedOut) {
        if (state.loggedOut) {
            navController.navigate(Routes.LOGIN) { popUpTo(0) { inclusive = true } }
        }
    }

    Scaffold(
        containerColor = androidx.compose.ui.graphics.Color.Transparent,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            com.mateof.tfm.ui.components.ScreenHeader(
                "Ajustes",
                subtitle = "App ${state.appVersion}",
                onBack = { navController.popBackStack() }
            )
        }
    ) { padding ->
        when {
            state.loading -> com.mateof.tfm.ui.components.SkeletonList(modifier = Modifier.padding(padding))
            state.error != null -> ErrorState(
                state.error!!,
                modifier = Modifier.padding(padding),
                onRetry = vm::load
            )
            else -> Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding)
                    .verticalScroll(rememberScrollState())
                    .padding(16.dp)
            ) {
                // --------------------------------------------------- appearance
                SectionCard(icon = { Icon(Icons.Outlined.Palette, null) }, title = "Apariencia") {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf("dark" to "Oscuro", "light" to "Claro", "system" to "Sistema").forEach { (v, label) ->
                            FilterChip(
                                selected = state.themeMode == v,
                                onClick = { vm.setThemeMode(v) },
                                label = { Text(label) }
                            )
                        }
                    }
                    if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.S) {
                        Row(
                            Modifier.fillMaxWidth().padding(top = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text("Color dinámico", style = MaterialTheme.typography.bodyLarge)
                                Text(
                                    "Usa los colores de tu fondo de pantalla",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Switch(checked = state.dynamicColor, onCheckedChange = vm::setDynamicColor)
                        }
                    }
                    Row(
                        Modifier.fillMaxWidth().padding(top = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text("Avisos del servidor", style = MaterialTheme.typography.bodyLarge)
                            Text(
                                "Descargas terminadas, errores y otros avisos en tiempo real",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(checked = state.serverNotifications, onCheckedChange = vm::setServerNotifications)
                    }
                }

                Spacer(Modifier.height(16.dp))

                // --------------------------------------------------- device
                DeviceSettingsSection()

                Spacer(Modifier.height(16.dp))

                // --------------------------------------------------- server
                val me = com.mateof.tfm.ui.LocalSessionUser.current
                SectionCard(icon = { Icon(Icons.Outlined.Dns, null) }, title = "Servidor") {
                    InfoLine("URL", state.serverUrl)
                    InfoLine("Usuario", if (me.isAdmin) "Administrador" else me.name)
                    state.serverVersion?.let { v ->
                        InfoLine("Versión", (v.currentVersion ?: "-") + if (v.isDevVersion) " (dev)" else "")
                        val latest = if (v.isDevVersion) v.latestDev else v.latestRelease
                        val hasNew = if (v.isDevVersion) v.hasNewDev else v.hasNewRelease
                        if (hasNew && latest != null) {
                            val uriHandler = androidx.compose.ui.platform.LocalUriHandler.current
                            Card(
                                colors = androidx.compose.material3.CardDefaults.cardColors(
                                    containerColor = MaterialTheme.colorScheme.tertiaryContainer
                                ),
                                modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp)
                            ) {
                                Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                                    Icon(Icons.Outlined.NewReleases, null, tint = MaterialTheme.colorScheme.onTertiaryContainer)
                                    Column(Modifier.weight(1f).padding(horizontal = 10.dp)) {
                                        Text(
                                            "Hay una versión nueva del servidor",
                                            style = MaterialTheme.typography.titleSmall,
                                            color = MaterialTheme.colorScheme.onTertiaryContainer
                                        )
                                        Text(
                                            latest.version ?: latest.name ?: "",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onTertiaryContainer
                                        )
                                    }
                                    latest.url?.let { url ->
                                        TextButton(onClick = { uriHandler.openUri(url) }) { Text("Ver") }
                                    }
                                }
                            }
                        }
                    }
                    if (state.features.isNotEmpty()) {
                        InfoLine("Funciones", "${state.features.size} disponibles")
                    }
                    state.info?.let { info ->
                        InfoLine("Producto", "${info.product ?: "-"} ${info.version ?: ""}")
                        InfoLine("API", info.apiVersion ?: "-")
                        InfoLine("MongoDB", if (info.mongoConnected) "Conectado" else "Desconectado")
                        InfoLine(
                            "Telegram",
                            if (info.telegramAuthenticated) "Autenticado" else "Sin sesión"
                        )
                        InfoLine("API key requerida", if (info.requiresApiKey) "Sí" else "No")
                    }
                    Spacer(Modifier.height(8.dp))
                    val profiles by vm.profiles.collectAsStateWithLifecycle()
                    if (profiles.available) {
                        Button(onClick = { navController.navigate(Routes.PROFILES) }) { Text("Cambiar de perfil") }
                        Spacer(Modifier.height(8.dp))
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = {
                            navController.navigate(Routes.SETUP)
                        }) { Text("Cambiar servidor") }
                        if (me.isAdmin) OutlinedButton(onClick = {
                            navController.navigate(Routes.SYSTEM)
                        }) { Text("Sistema y mantenimiento") }
                        if (vm.signedInAsUser) OutlinedButton(onClick = {
                            vm.signOut {
                                navController.navigate(Routes.SETUP) { popUpTo(0) { inclusive = true } }
                            }
                        }) { Text("Cerrar sesión") }
                    }
                }

                Spacer(Modifier.height(16.dp))

                // --------------------------------------------------- account
                // The Telegram account and the server settings are the administrator's
                if (me.isAdmin) SectionCard(
                    icon = { Icon(Icons.Outlined.AccountCircle, null) },
                    title = "Cuenta de Telegram"
                ) {
                    val user = state.user
                    if (user != null) {
                        InfoLine(
                            "Usuario",
                            listOfNotNull(user.firstName, user.lastName).joinToString(" ")
                                .ifBlank { user.username ?: "-" }
                        )
                        user.username?.let { InfoLine("Alias", "@$it") }
                        user.phone?.let { InfoLine("Teléfono", "+$it") }
                        InfoLine("Premium", if (user.isPremium) "Sí (subidas 4 GB)" else "No (subidas 2 GB)")
                        Spacer(Modifier.height(8.dp))
                        OutlinedButton(
                            onClick = { confirmLogout = true },
                            colors = androidx.compose.material3.ButtonDefaults.outlinedButtonColors(
                                contentColor = MaterialTheme.colorScheme.error
                            )
                        ) {
                            Icon(Icons.Outlined.Logout, null)
                            Spacer(Modifier.height(0.dp))
                            Text("  Cerrar sesión (afecta a todos los clientes)")
                        }
                    } else {
                        Text(
                            "Sin sesión de Telegram",
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(Modifier.height(8.dp))
                        Button(onClick = { navController.navigate(Routes.LOGIN) }) {
                            Text("Iniciar sesión")
                        }
                    }
                }

                Spacer(Modifier.height(16.dp))

                // ---------------------------------------------------- config
                if (me.isAdmin) SectionCard(
                    icon = { Icon(Icons.Outlined.Tune, null) },
                    title = "Configuración del servidor"
                ) {
                    val config = state.config
                    if (config == null) {
                        Text(
                            "No disponible",
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    } else {
                        var maxDownloads by rememberSaveable(config.maxSimultaneousDownloads) {
                            mutableStateOf(config.maxSimultaneousDownloads?.toString() ?: "")
                        }
                        var parallel by rememberSaveable(config.parallelTransfers) {
                            mutableStateOf(config.parallelTransfers?.toString() ?: "")
                        }
                        var connections by rememberSaveable(config.downloadConnections) {
                            mutableStateOf(config.downloadConnections?.toString() ?: "")
                        }
                        var checkHash by rememberSaveable(config.checkHash) {
                            mutableStateOf(config.checkHash ?: false)
                        }
                        var showHidden by rememberSaveable(config.showHiddenChannels) {
                            mutableStateOf(config.showHiddenChannels ?: false)
                        }

                        OutlinedTextField(
                            value = maxDownloads,
                            onValueChange = { maxDownloads = it.filter(Char::isDigit) },
                            label = { Text("Descargas simultáneas") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        Spacer(Modifier.height(8.dp))
                        OutlinedTextField(
                            value = parallel,
                            onValueChange = { parallel = it.filter(Char::isDigit) },
                            label = { Text("Chunks paralelos por transferencia (1–16)") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        Spacer(Modifier.height(8.dp))
                        OutlinedTextField(
                            value = connections,
                            onValueChange = { connections = it.filter(Char::isDigit) },
                            label = { Text("Conexiones por descarga (2–8)") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        Spacer(Modifier.height(8.dp))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("Calcular hash al subir", modifier = Modifier.weight(1f))
                            Switch(checked = checkHash, onCheckedChange = { checkHash = it })
                        }
                        Spacer(Modifier.height(8.dp))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("Mostrar canales ocultos")
                                Text(
                                    "Los canales que hayas ocultado vuelven a aparecer en " +
                                        "todas las listas, aquí y en la web.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Switch(checked = showHidden, onCheckedChange = { showHidden = it })
                        }
                        Spacer(Modifier.height(12.dp))
                        Button(
                            onClick = {
                                vm.saveConfig(
                                    maxDownloads.toIntOrNull(),
                                    parallel.toIntOrNull(),
                                    connections.toIntOrNull(),
                                    checkHash,
                                    showHidden
                                )
                            },
                            enabled = !state.saving,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(if (state.saving) "Guardando…" else "Guardar configuración")
                        }
                    }
                }

                Spacer(Modifier.height(16.dp))

                // ------------------------------------------------- video player
                SectionCard(
                    icon = { Icon(Icons.Outlined.Movie, null) },
                    title = "Reproducción de vídeo"
                ) {
                    Text(
                        "Elige con qué app se abren los vídeos.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(8.dp))
                    VideoPlayerOption(
                        label = "Reproductor interno",
                        selected = state.videoPlayer == VideoPlayerChoice.INTERNAL,
                        onSelect = { vm.setVideoPlayer(VideoPlayerChoice.INTERNAL) }
                    )
                    VideoPlayerOption(
                        label = "Preguntar cada vez",
                        selected = state.videoPlayer == VideoPlayerChoice.ASK,
                        onSelect = { vm.setVideoPlayer(VideoPlayerChoice.ASK) }
                    )
                    VideoPlayerOption(
                        label = "Reproductor por defecto del sistema",
                        selected = state.videoPlayer == VideoPlayerChoice.SYSTEM,
                        onSelect = { vm.setVideoPlayer(VideoPlayerChoice.SYSTEM) }
                    )
                    state.videoApps.forEach { app ->
                        VideoPlayerOption(
                            label = app.label,
                            selected = state.videoPlayer == app.packageName,
                            onSelect = { vm.setVideoPlayer(app.packageName) }
                        )
                    }
                }

                Spacer(Modifier.height(16.dp))

                // --------------------------------------------------- app / updates
                SectionCard(
                    icon = { Icon(Icons.Outlined.Android, null) },
                    title = "Aplicación"
                ) {
                    InfoLine("Versión instalada", state.appVersion)
                    val phase = state.update.phase
                    if (phase == UpdatePhase.UP_TO_DATE) {
                        Text(
                            "Tienes la última versión.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.secondary
                        )
                    }
                    if (phase == UpdatePhase.ERROR) {
                        Text(
                            state.update.message ?: "Error comprobando actualizaciones",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.error
                        )
                    }
                    Spacer(Modifier.height(8.dp))
                    Button(
                        onClick = vm::checkForUpdate,
                        enabled = phase != UpdatePhase.CHECKING,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        if (phase == UpdatePhase.CHECKING) {
                            androidx.compose.material3.CircularProgressIndicator(
                                modifier = Modifier.size(20.dp),
                                strokeWidth = 2.dp,
                                color = MaterialTheme.colorScheme.onPrimary
                            )
                        } else {
                            Text("Buscar actualizaciones")
                        }
                    }
                }

                Spacer(Modifier.height(32.dp))
            }
        }
    }

    // ------------------------------------------------------------- update dialog
    val update = state.update
    if (update.phase == UpdatePhase.AVAILABLE || update.phase == UpdatePhase.DOWNLOADING) {
        val downloading = update.phase == UpdatePhase.DOWNLOADING
        AlertDialog(
            onDismissRequest = { if (!downloading) vm.dismissUpdate() },
            title = { Text("Nueva versión ${update.info?.versionName ?: ""}") },
            text = {
                Column {
                    if (downloading) {
                        Text("Descargando… ${update.progress}%")
                        Spacer(Modifier.height(8.dp))
                        androidx.compose.material3.LinearProgressIndicator(
                            progress = { update.progress / 100f },
                            modifier = Modifier.fillMaxWidth()
                        )
                    } else {
                        Text(
                            "Instalada: ${state.appVersion}  →  Nueva: ${update.info?.versionName}",
                            style = MaterialTheme.typography.bodyMedium
                        )
                        val notes = update.info?.notes.orEmpty()
                        if (notes.isNotBlank()) {
                            Spacer(Modifier.height(8.dp))
                            Column(
                                modifier = Modifier
                                    .heightIn(max = 240.dp)
                                    .verticalScroll(rememberScrollState())
                            ) {
                                Text(notes, style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    }
                }
            },
            confirmButton = {
                if (!downloading) {
                    Button(onClick = vm::downloadAndInstall) {
                        Text("Descargar e instalar")
                    }
                }
            },
            dismissButton = {
                if (!downloading) {
                    TextButton(onClick = vm::dismissUpdate) { Text("Ahora no") }
                }
            }
        )
    }

    if (confirmLogout) {
        ConfirmDialog(
            title = "Cerrar sesión de Telegram",
            text = "La sesión es compartida: la web y el resto de clientes también quedarán desconectados.",
            confirmLabel = "Cerrar sesión",
            destructive = true,
            onConfirm = vm::logout,
            onDismiss = { confirmLogout = false }
        )
    }
}

@Composable
private fun SectionCard(
    icon: @Composable () -> Unit,
    title: String,
    content: @Composable () -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        colors = androidx.compose.material3.CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainer
        )
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                androidx.compose.runtime.CompositionLocalProvider(
                    androidx.compose.material3.LocalContentColor provides MaterialTheme.colorScheme.primary
                ) { icon() }
                Text(
                    title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(start = 8.dp)
                )
            }
            HorizontalDivider(modifier = Modifier.padding(vertical = 12.dp))
            content()
        }
    }
}

@Composable
private fun VideoPlayerOption(label: String, selected: Boolean, onSelect: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .selectable(selected = selected, role = Role.RadioButton, onClick = onSelect)
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        RadioButton(selected = selected, onClick = null)
        Text(label, modifier = Modifier.padding(start = 8.dp))
    }
}

@Composable
private fun InfoLine(label: String, value: String) {
    Row(modifier = Modifier.padding(vertical = 2.dp)) {
        Text(
            label,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(0.45f)
        )
        Text(
            value,
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.weight(0.55f)
        )
    }
}
