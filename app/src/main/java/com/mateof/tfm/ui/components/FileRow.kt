package com.mateof.tfm.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.InsertDriveFile
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.outlined.Archive
import androidx.compose.material.icons.outlined.Audiotrack
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.Movie
import androidx.compose.material.icons.outlined.Terminal
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.mateof.tfm.data.model.ApiFileDto
import com.mateof.tfm.ui.theme.TfmTheme

data class CategoryStyle(val icon: ImageVector, val color: Color)

@Composable
fun categoryStyle(category: String?, isFile: Boolean): CategoryStyle {
    val c = TfmTheme.colors
    if (!isFile) return CategoryStyle(Icons.Outlined.Folder, c.folder)
    return when (category?.lowercase()) {
        "audio" -> CategoryStyle(Icons.Outlined.Audiotrack, c.audio)
        "video" -> CategoryStyle(Icons.Outlined.Movie, c.video)
        "photo" -> CategoryStyle(Icons.Outlined.Image, c.photo)
        "archive" -> CategoryStyle(Icons.Outlined.Archive, c.archive)
        "application" -> CategoryStyle(Icons.Outlined.Terminal, MaterialTheme.colorScheme.onSurfaceVariant)
        else -> CategoryStyle(Icons.AutoMirrored.Outlined.InsertDriveFile, MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun FileRow(
    file: ApiFileDto,
    subtitle: String?,
    selected: Boolean = false,
    thumbnailUrl: String? = null,
    playing: Boolean = false,
    onClick: () -> Unit,
    onLongClick: (() -> Unit)? = null,
    trailing: @Composable (() -> Unit)? = null
) {
    val style = categoryStyle(file.category, file.isFile)
    val haptics = LocalHapticFeedback.current
    val interaction = rememberInteraction()
    val bg by animateColorAsState(
        if (selected) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f) else Color.Transparent,
        label = "rowBg"
    )
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 8.dp, vertical = 2.dp)
            .pressScale(interaction, 0.98f)
            .clip(MaterialTheme.shapes.medium)
            .background(bg)
            .combinedClickable(
                interactionSource = interaction,
                indication = ripple(),
                onClick = onClick,
                onLongClick = onLongClick?.let { lc ->
                    {
                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                        lc()
                    }
                }
            )
            .padding(horizontal = 8.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(Modifier.size(48.dp)) {
            if (thumbnailUrl != null) {
                RemoteImage(
                    url = thumbnailUrl,
                    fallbackIcon = style.icon,
                    tint = style.color,
                    modifier = Modifier.fillMaxSize()
                ) {
                    if (file.category.equals("video", true)) {
                        Box(
                            Modifier
                                .align(Alignment.Center)
                                .size(20.dp)
                                .clip(CircleShape)
                                .background(Color.Black.copy(alpha = 0.5f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(Icons.Filled.PlayArrow, null, tint = Color.White, modifier = Modifier.size(14.dp))
                        }
                    }
                }
            } else {
                IconTile(style.icon, style.color, size = 48.dp)
            }
            SelectionBadge(selected, Modifier.align(Alignment.Center))
        }
        Column(
            modifier = Modifier
                .weight(1f)
                .padding(horizontal = 14.dp)
        ) {
            Text(
                text = file.name,
                style = MaterialTheme.typography.bodyLarge,
                color = if (playing) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (!subtitle.isNullOrBlank()) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        if (playing) EqualizerBars(Modifier.padding(end = 8.dp))
        trailing?.invoke()
    }
}

@Composable
private fun SelectionBadge(selected: Boolean, modifier: Modifier) {
    AnimatedVisibility(
        visible = selected,
        enter = scaleIn(TfmTheme.bouncy()) + fadeIn(),
        exit = scaleOut() + fadeOut(),
        modifier = modifier
    ) {
        Box(
            Modifier
                .size(48.dp)
                .clip(MaterialTheme.shapes.small)
                .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.85f)),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                Icons.Filled.CheckCircle,
                contentDescription = "Seleccionado",
                tint = MaterialTheme.colorScheme.onPrimary
            )
        }
    }
}

/**
 * A tile of a thumbnail grid (photos and videos): the picture fills it and
 * the name sits on a gradient at the bottom.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun FileTile(
    file: ApiFileDto,
    thumbnailUrl: String?,
    selected: Boolean,
    onClick: () -> Unit,
    onLongClick: (() -> Unit)?,
    modifier: Modifier = Modifier
) {
    val style = categoryStyle(file.category, file.isFile)
    val interaction = rememberInteraction()
    val haptics = LocalHapticFeedback.current
    Box(
        modifier
            .aspectRatio(1f)
            .pressScale(interaction)
            .clip(MaterialTheme.shapes.medium)
            .combinedClickable(
                interactionSource = interaction,
                indication = ripple(),
                onClick = onClick,
                onLongClick = onLongClick?.let { lc ->
                    {
                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                        lc()
                    }
                }
            )
    ) {
        RemoteImage(
            url = thumbnailUrl,
            fallbackIcon = style.icon,
            tint = style.color,
            shape = MaterialTheme.shapes.medium,
            modifier = Modifier.fillMaxSize()
        )
        Box(
            Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        0.55f to Color.Transparent,
                        1f to Color.Black.copy(alpha = 0.75f)
                    )
                )
        )
        if (file.category.equals("video", true)) {
            Icon(
                Icons.Filled.PlayArrow,
                null,
                tint = Color.White,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(6.dp)
                    .size(18.dp)
            )
        }
        Text(
            file.name,
            style = MaterialTheme.typography.labelSmall,
            color = Color.White,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
                .align(Alignment.BottomStart)
                .padding(horizontal = 8.dp, vertical = 6.dp)
        )
        AnimatedVisibility(
            visible = selected,
            enter = fadeIn() + scaleIn(TfmTheme.bouncy()),
            exit = fadeOut() + scaleOut(),
            modifier = Modifier.fillMaxSize()
        ) {
            Box(
                Modifier
                    .fillMaxSize()
                    .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.Filled.CheckCircle, "Seleccionado", tint = Color.White, modifier = Modifier.size(32.dp))
            }
        }
    }
}
