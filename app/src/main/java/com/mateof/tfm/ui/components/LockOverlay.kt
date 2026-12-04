package com.mateof.tfm.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Fingerprint
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

/** Covers the app until the fingerprint or the screen lock is confirmed. */
@Composable
fun LockOverlay(onUnlock: () -> Unit) {
    AuroraBackground(
        Modifier
            .fillMaxSize()
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {}
    ) {
        Column(
            Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background.copy(alpha = 0.6f)),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            IconTile(Icons.Outlined.Fingerprint, MaterialTheme.colorScheme.primary, size = 96.dp, iconSize = 56.dp, shape = androidx.compose.foundation.shape.CircleShape)
            Text("App bloqueada", style = MaterialTheme.typography.headlineSmall, modifier = Modifier.padding(top = 20.dp))
            Button(onClick = onUnlock, modifier = Modifier.padding(top = 20.dp)) { Text("Desbloquear") }
        }
    }
}
