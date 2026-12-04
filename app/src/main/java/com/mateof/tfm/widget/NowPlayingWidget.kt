package com.mateof.tfm.widget

import android.content.Context
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.GlanceTheme
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.action.ActionParameters
import androidx.glance.action.actionStartActivity
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.action.ActionCallback
import androidx.glance.appwidget.action.actionRunCallback
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.appwidget.updateAll
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.layout.width
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import com.mateof.tfm.MainActivity
import com.mateof.tfm.R
import com.mateof.tfm.playback.PlaybackTracker

/** What the widget shows; kept by the playback tracker, which lives with the player. */
object NowPlayingState {
    @Volatile var title: String? = null
    @Volatile var artist: String? = null
    @Volatile var playing: Boolean = false
}

class NowPlayingWidget : GlanceAppWidget() {
    override suspend fun provideGlance(context: Context, id: GlanceId) {
        provideContent {
            GlanceTheme {
                val title = NowPlayingState.title
                Row(
                    modifier = GlanceModifier
                        .fillMaxSize()
                        .cornerRadius(24.dp)
                        .background(ColorProvider(Color(0xFF131A29)))
                        .padding(horizontal = 14.dp, vertical = 10.dp)
                        .clickable(actionStartActivity<MainActivity>()),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Image(ImageProvider(R.drawable.ic_shortcut_music), contentDescription = null, modifier = GlanceModifier.size(28.dp))
                    Spacer(GlanceModifier.width(10.dp))
                    Column(GlanceModifier.defaultWeight()) {
                        Text(
                            title ?: "Nada sonando",
                            maxLines = 1,
                            style = TextStyle(color = ColorProvider(Color(0xFFE4E8F2)), fontSize = 15.sp, fontWeight = FontWeight.Bold)
                        )
                        Text(
                            NowPlayingState.artist ?: "Telegram File Manager",
                            maxLines = 1,
                            style = TextStyle(color = ColorProvider(Color(0xFFA8B2C6)), fontSize = 12.sp)
                        )
                    }
                    if (title != null) {
                        Image(
                            ImageProvider(if (NowPlayingState.playing) android.R.drawable.ic_media_pause else android.R.drawable.ic_media_play),
                            contentDescription = if (NowPlayingState.playing) "Pausa" else "Reproducir",
                            modifier = GlanceModifier.size(40.dp).padding(6.dp).clickable(actionRunCallback<ToggleAction>())
                        )
                        Image(
                            ImageProvider(android.R.drawable.ic_media_next),
                            contentDescription = "Siguiente",
                            modifier = GlanceModifier.size(40.dp).padding(6.dp).clickable(actionRunCallback<NextAction>())
                        )
                    }
                }
            }
        }
    }

    companion object {
        suspend fun refresh(context: Context) = runCatching { NowPlayingWidget().updateAll(context) }
    }
}

class ToggleAction : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        PlaybackTracker.instance?.togglePlayPause()
    }
}

class NextAction : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        PlaybackTracker.instance?.next()
    }
}

class NowPlayingWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = NowPlayingWidget()
}
