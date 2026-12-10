package com.mateof.tfm

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.biometric.BiometricManager.Authenticators.BIOMETRIC_WEAK
import androidx.biometric.BiometricManager.Authenticators.DEVICE_CREDENTIAL
import androidx.biometric.BiometricPrompt
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.core.content.ContextCompat
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mateof.tfm.data.prefs.ServerPreferences
import com.mateof.tfm.ui.components.LockOverlay
import com.mateof.tfm.ui.nav.AppRoot
import com.mateof.tfm.ui.nav.IntentRouter
import com.mateof.tfm.ui.theme.TfmTheme
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject

@AndroidEntryPoint
class MainActivity : FragmentActivity() {

    @Inject lateinit var prefs: ServerPreferences
    @Inject lateinit var session: com.mateof.tfm.data.repo.UserSession

    private val notificationPermission =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { }

    // App lock: asked again after a while in the background.
    private var locked by mutableStateOf(false)
    private var backgroundAt = 0L
    private var authenticating = false

    override fun onCreate(savedInstanceState: Bundle?) {
        installSplashScreen()
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
        if (savedInstanceState == null) handleIntent(intent)

        setContent {
            val themeMode by prefs.themeMode.collectAsStateWithLifecycle()
            val dynamicColor by prefs.dynamicColor.collectAsStateWithLifecycle()
            val dark = when (themeMode) {
                "light" -> false
                "system" -> androidx.compose.foundation.isSystemInDarkTheme()
                else -> true
            }
            // Status bar icons follow the app theme, not the system one.
            androidx.compose.runtime.DisposableEffect(dark) {
                val style = if (dark) androidx.activity.SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
                else androidx.activity.SystemBarStyle.light(android.graphics.Color.TRANSPARENT, android.graphics.Color.TRANSPARENT)
                enableEdgeToEdge(statusBarStyle = style, navigationBarStyle = style)
                onDispose { }
            }
            val user by session.user.collectAsStateWithLifecycle()
            TfmTheme(mode = themeMode, dynamicColor = dynamicColor) {
                androidx.compose.runtime.CompositionLocalProvider(com.mateof.tfm.ui.LocalSessionUser provides user) {
                    Box(Modifier.fillMaxSize()) {
                        AppRoot()
                        if (locked) LockOverlay(onUnlock = ::authenticate)
                    }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleIntent(intent)
    }

    override fun onStart() {
        super.onStart()
        val away = System.currentTimeMillis() - backgroundAt
        if (prefs.appLock.value && (backgroundAt == 0L || away > LOCK_AFTER_MS)) {
            locked = true
            authenticate()
        }
    }

    override fun onStop() {
        super.onStop()
        if (!isChangingConfigurations) backgroundAt = System.currentTimeMillis()
    }

    private fun authenticate() {
        if (authenticating || !locked) return
        // Without a fingerprint or a screen lock there is nothing to ask for: never lock the user out.
        if (androidx.biometric.BiometricManager.from(this).canAuthenticate(BIOMETRIC_WEAK or DEVICE_CREDENTIAL) !=
            androidx.biometric.BiometricManager.BIOMETRIC_SUCCESS
        ) {
            locked = false
            return
        }
        authenticating = true
        val prompt = BiometricPrompt(this, ContextCompat.getMainExecutor(this), object : BiometricPrompt.AuthenticationCallback() {
            override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                authenticating = false
                locked = false
            }

            override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                authenticating = false
            }
        })
        prompt.authenticate(
            BiometricPrompt.PromptInfo.Builder()
                .setTitle("Telegram File Manager")
                .setSubtitle("Desbloquea para continuar")
                .setAllowedAuthenticators(BIOMETRIC_WEAK or DEVICE_CREDENTIAL)
                .build()
        )
    }

    /** Files shared from other apps, and the launcher shortcuts. */
    private fun handleIntent(intent: Intent?) {
        intent ?: return
        when (intent.action) {
            Intent.ACTION_SEND -> {
                @Suppress("DEPRECATION")
                val uri = intent.getParcelableExtra<Uri>(Intent.EXTRA_STREAM)
                if (uri != null) IntentRouter.share(listOf(uri))
            }
            Intent.ACTION_SEND_MULTIPLE -> {
                @Suppress("DEPRECATION")
                val uris = intent.getParcelableArrayListExtra<Uri>(Intent.EXTRA_STREAM)
                if (!uris.isNullOrEmpty()) IntentRouter.share(uris)
            }
        }
        intent.getStringExtra(IntentRouter.EXTRA_ROUTE)?.let { IntentRouter.open(it) }
    }

    private companion object {
        const val LOCK_AFTER_MS = 30_000L
    }
}
