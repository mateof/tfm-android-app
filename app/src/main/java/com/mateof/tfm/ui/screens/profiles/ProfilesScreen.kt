package com.mateof.tfm.ui.screens.profiles

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.navigation.NavHostController
import com.mateof.tfm.core.ApiException
import com.mateof.tfm.core.userMessage
import com.mateof.tfm.data.model.ProfileDto
import com.mateof.tfm.data.repo.UserSession
import com.mateof.tfm.ui.components.ErrorState
import com.mateof.tfm.ui.components.LoadingBox
import com.mateof.tfm.ui.nav.Routes
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

const val PIN_MIN = 4
const val PIN_MAX = 8

data class ProfilesState(
    val loading: Boolean = true,
    val profiles: List<ProfileDto> = emptyList(),
    val activeId: String? = null,
    /** The profile whose PIN is being typed. */
    val chosen: ProfileDto? = null,
    val pin: String = "",
    val remember: Boolean = false,
    val busy: Boolean = false,
    val error: String? = null,
    val loadError: String? = null,
    val done: Boolean = false
)

/** What the picker says when the server refuses a PIN. */
fun profileError(e: Throwable): String = when ((e as? ApiException)?.code) {
    "invalid_pin" -> "PIN incorrecto"
    "too_many_attempts" -> "Demasiados PIN incorrectos. Espera unos minutos y vuelve a intentarlo."
    else -> e.userMessage()
}

@HiltViewModel
class ProfilesViewModel @Inject constructor(
    private val session: UserSession,
    private val prefs: com.mateof.tfm.data.prefs.ServerPreferences
) : ViewModel() {

    private val _state = MutableStateFlow(ProfilesState())
    val state: StateFlow<ProfilesState> = _state.asStateFlow()

    init {
        viewModelScope.launch { _state.update { it.copy(remember = prefs.awaitRememberProfile()) } }
        load()
    }

    fun load() {
        _state.update { it.copy(loading = true, loadError = null) }
        viewModelScope.launch {
            runCatching { session.listProfiles() }
                .onSuccess { list -> _state.update { it.copy(loading = false, profiles = list.profiles, activeId = list.activeId) } }
                .onFailure { e -> _state.update { it.copy(loading = false, loadError = e.userMessage()) } }
        }
    }

    fun choose(profile: ProfileDto) {
        if (_state.value.busy) return
        if (profile.hasPin) _state.update { it.copy(chosen = profile, pin = "", error = null) }
        else select(profile, null)
    }

    fun setPin(value: String) = _state.update { it.copy(pin = value.filter(Char::isDigit).take(PIN_MAX), error = null) }

    fun closePin() = _state.update { it.copy(chosen = null, pin = "", error = null) }

    fun setRemember(value: Boolean) = _state.update { it.copy(remember = value) }

    fun submit() {
        val s = _state.value
        val profile = s.chosen ?: return
        if (s.pin.length >= PIN_MIN) select(profile, s.pin)
    }

    private fun select(profile: ProfileDto, pin: String?) {
        _state.update { it.copy(busy = true, error = null) }
        viewModelScope.launch {
            runCatching { session.selectProfile(profile.id, pin, _state.value.remember) }
                .onSuccess { _state.update { it.copy(busy = false, done = true) } }
                .onFailure { e -> _state.update { it.copy(busy = false, pin = "", error = profileError(e)) } }
        }
    }

    fun signOut(then: () -> Unit) {
        viewModelScope.launch {
            session.signOut()
            then()
        }
    }
}

private fun ProfileDto.label(): String = if (isAdmin) "Administrador" else name

private val avatarColors = listOf(0xFF5B8DEF, 0xFFE0745B, 0xFF4CB782, 0xFFB46BD8, 0xFFE3A93B, 0xFF4BB5C1)

@Composable
private fun Avatar(name: String, sizeDp: Int) {
    val color = Color(avatarColors[Math.floorMod(name.hashCode(), avatarColors.size)])
    Box(Modifier.size(sizeDp.dp).clip(CircleShape).background(color), contentAlignment = Alignment.Center) {
        Text(name.trim().take(1).uppercase(), style = MaterialTheme.typography.headlineMedium, color = Color.White)
    }
}

/**
 * "¿Quién está viendo?": the administrator and its profiles. One with a PIN
 * asks for it; "Recordar este perfil" makes the next opening go straight in.
 * Opened from Settings it can go back unchanged.
 */
@Composable
fun ProfilesScreen(navController: NavHostController, vm: ProfilesViewModel = hiltViewModel()) {
    val state by vm.state.collectAsStateWithLifecycle()
    val fromApp = remember { navController.previousBackStackEntry != null }

    LaunchedEffect(state.done) {
        // Another profile: everything starts again through the gate, with what it may see.
        if (state.done) navController.navigate(Routes.GATE) { popUpTo(0) { inclusive = true } }
    }

    when {
        state.loading -> LoadingBox(label = "Cargando perfiles…")
        state.loadError != null -> ErrorState(message = state.loadError!!, onRetry = vm::load)
        else -> Column(
            Modifier.fillMaxSize().padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(20.dp, Alignment.CenterVertically)
        ) {
            Text("¿Quién está viendo?", style = MaterialTheme.typography.headlineMedium)
            LazyVerticalGrid(
                columns = GridCells.Adaptive(110.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
                modifier = Modifier.fillMaxWidth().weight(1f, fill = false)
            ) {
                items(state.profiles, key = { it.id }) { p ->
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier
                            .clip(RoundedCornerShape(16.dp))
                            .clickable(enabled = !state.busy) { vm.choose(p) }
                            .padding(8.dp)
                    ) {
                        Avatar(p.label(), 84)
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 8.dp)) {
                            Text(
                                p.label(),
                                style = MaterialTheme.typography.titleSmall,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                color = if (p.id == state.activeId) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
                            )
                            if (p.hasPin) Icon(Icons.Outlined.Lock, "Con PIN", Modifier.padding(start = 4.dp).size(14.dp))
                        }
                    }
                }
            }
            state.error?.takeIf { state.chosen == null }?.let { Text(it, color = MaterialTheme.colorScheme.error, textAlign = TextAlign.Center) }
            RememberRow(state.remember, vm::setRemember)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (fromApp) TextButton(onClick = { navController.popBackStack() }) { Text("Volver") }
                TextButton(onClick = {
                    vm.signOut { navController.navigate(Routes.SETUP) { popUpTo(0) { inclusive = true } } }
                }) { Text("Cerrar sesión") }
            }
        }
    }

    state.chosen?.let { profile -> PinDialog(profile, state, vm) }
}

@Composable
private fun RememberRow(checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.clip(RoundedCornerShape(8.dp)).clickable { onChange(!checked) }.padding(end = 12.dp)
    ) {
        Checkbox(checked = checked, onCheckedChange = onChange)
        Text("Recordar este perfil en este dispositivo")
    }
}

@Composable
private fun PinDialog(profile: ProfileDto, state: ProfilesState, vm: ProfilesViewModel) {
    val focus = remember { FocusRequester() }
    LaunchedEffect(profile.id) { runCatching { focus.requestFocus() } }
    AlertDialog(
        onDismissRequest = vm::closePin,
        icon = { Avatar(profile.label(), 56) },
        title = { Text(profile.label()) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Escribe el PIN de este perfil.")
                OutlinedTextField(
                    value = state.pin,
                    onValueChange = vm::setPin,
                    label = { Text("PIN") },
                    singleLine = true,
                    isError = state.error != null,
                    supportingText = state.error?.let { { Text(it) } },
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword, imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = { vm.submit() }),
                    modifier = Modifier.fillMaxWidth().focusRequester(focus)
                )
                RememberRow(state.remember, vm::setRemember)
            }
        },
        confirmButton = {
            TextButton(onClick = vm::submit, enabled = state.pin.length >= PIN_MIN && !state.busy) { Text("Continuar") }
        },
        dismissButton = { TextButton(onClick = vm::closePin) { Text("Cancelar") } }
    )
}
