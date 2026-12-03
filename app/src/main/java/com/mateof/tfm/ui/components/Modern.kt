package com.mateof.tfm.ui.components

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil.compose.SubcomposeAsyncImage
import com.mateof.tfm.ui.theme.TfmTheme

/**
 * Scales the element down a little while it is pressed, with a spring back.
 * Pass the same [interactionSource] to the clickable that handles the tap.
 */
fun Modifier.pressScale(interactionSource: MutableInteractionSource, pressed: Float = 0.96f): Modifier = composed {
    val isPressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (isPressed) pressed else 1f,
        animationSpec = TfmTheme.bouncy(),
        label = "pressScale"
    )
    graphicsLayer { scaleX = scale; scaleY = scale }
}

/** A diagonal sweep of light across a placeholder, for skeleton loaders. */
fun Modifier.shimmer(): Modifier = composed {
    val base = MaterialTheme.colorScheme.surfaceContainerHigh
    val highlight = MaterialTheme.colorScheme.surfaceBright.copy(alpha = 0.9f)
    val transition = rememberInfiniteTransition(label = "shimmer")
    val x by transition.animateFloat(
        initialValue = -1f,
        targetValue = 2f,
        animationSpec = infiniteRepeatable(tween(1300, easing = LinearEasing), RepeatMode.Restart),
        label = "shimmerX"
    )
    val width = with(LocalDensity.current) { 420.dp.toPx() }
    background(
        Brush.linearGradient(
            colors = listOf(base, highlight, base),
            start = Offset(x * width, 0f),
            end = Offset(x * width + width / 2, width / 3)
        )
    )
}

/** Placeholder rows shown while a list loads, instead of a lone spinner. */
@Composable
fun SkeletonList(modifier: Modifier = Modifier, rows: Int = 8, leadingSize: Dp = 44.dp) {
    Column(modifier = modifier.fillMaxSize().padding(top = 8.dp)) {
        repeat(rows) { i ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(Modifier.size(leadingSize).clip(MaterialTheme.shapes.small).shimmer())
                Column(Modifier.padding(start = 14.dp).weight(1f)) {
                    Box(
                        Modifier
                            .fillMaxWidth(if (i % 3 == 0) 0.75f else if (i % 3 == 1) 0.55f else 0.65f)
                            .height(14.dp)
                            .clip(RoundedCornerShape(7.dp))
                            .shimmer()
                    )
                    Spacer(Modifier.height(8.dp))
                    Box(
                        Modifier
                            .fillMaxWidth(0.35f)
                            .height(10.dp)
                            .clip(RoundedCornerShape(5.dp))
                            .shimmer()
                    )
                }
            }
        }
    }
}

/** Grid of shimmering cards, for poster and thumbnail grids. */
@Composable
fun SkeletonCards(modifier: Modifier = Modifier, aspect: Float = 2f / 3f, columns: Int = 3, rows: Int = 3) {
    Column(modifier.fillMaxSize().padding(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        repeat(rows) {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                repeat(columns) {
                    Box(
                        Modifier
                            .weight(1f)
                            .aspectRatio(aspect)
                            .clip(MaterialTheme.shapes.medium)
                            .shimmer()
                    )
                }
            }
        }
    }
}

/**
 * Soft coloured glows behind a screen, so plain lists don't sit on a flat
 * slab. Content draws on top.
 */
@Composable
fun AuroraBackground(
    modifier: Modifier = Modifier,
    colors: List<Color> = listOf(
        MaterialTheme.colorScheme.primary,
        MaterialTheme.colorScheme.tertiary,
        MaterialTheme.colorScheme.secondary
    ),
    intensity: Float = 0.16f,
    content: @Composable BoxScope.() -> Unit
) {
    val bg = MaterialTheme.colorScheme.background
    Box(modifier.background(bg)) {
        Canvas(Modifier.matchParentSize()) {
            val w = size.width
            val r = w * 0.9f
            drawCircle(
                Brush.radialGradient(listOf(colors[0].copy(alpha = intensity), Color.Transparent), Offset(w * 0.1f, -r * 0.15f), r),
                radius = r, center = Offset(w * 0.1f, -r * 0.15f)
            )
            drawCircle(
                Brush.radialGradient(listOf(colors[1].copy(alpha = intensity * 0.8f), Color.Transparent), Offset(w * 0.95f, r * 0.1f), r * 0.8f),
                radius = r * 0.8f, center = Offset(w * 0.95f, r * 0.1f)
            )
            if (colors.size > 2) {
                drawCircle(
                    Brush.radialGradient(listOf(colors[2].copy(alpha = intensity * 0.45f), Color.Transparent), Offset(w * 0.5f, size.height), r),
                    radius = r, center = Offset(w * 0.5f, size.height)
                )
            }
        }
        content()
    }
}

/** Big title of a top-level screen, with a subtitle and actions on the right. */
@Composable
fun ScreenHeader(
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    onBack: (() -> Unit)? = null,
    actions: @Composable RowScope.() -> Unit = {}
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(start = if (onBack != null) 4.dp else 20.dp, end = 8.dp, top = 12.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (onBack != null) {
            androidx.compose.material3.IconButton(onClick = onBack) {
                Icon(androidx.compose.material.icons.Icons.AutoMirrored.Filled.ArrowBack, "Atrás")
            }
        }
        Column(Modifier.weight(1f)) {
            Text(
                title,
                style = MaterialTheme.typography.headlineMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (!subtitle.isNullOrBlank()) {
                Text(
                    subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        actions()
    }
}

/** Section title inside a scrolling page. */
@Composable
fun SectionTitle(text: String, modifier: Modifier = Modifier, action: @Composable (() -> Unit)? = null) {
    Row(
        modifier.fillMaxWidth().padding(start = 20.dp, end = 8.dp, top = 18.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(text, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
        action?.invoke()
    }
}

/** An icon on a soft tinted tile: the leading visual of rows and empty states. */
@Composable
fun IconTile(
    icon: ImageVector,
    tint: Color,
    modifier: Modifier = Modifier,
    size: Dp = 44.dp,
    iconSize: Dp = 24.dp,
    shape: Shape = MaterialTheme.shapes.small
) {
    Box(
        modifier
            .size(size)
            .clip(shape)
            .background(
                Brush.linearGradient(listOf(tint.copy(alpha = 0.24f), tint.copy(alpha = 0.08f)))
            ),
        contentAlignment = Alignment.Center
    ) {
        Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(iconSize))
    }
}

/**
 * A remote image (thumbnail, poster, cover) that falls back to an icon tile
 * while it loads and when there is none.
 */
@Composable
fun RemoteImage(
    url: String?,
    fallbackIcon: ImageVector,
    tint: Color,
    modifier: Modifier = Modifier,
    shape: Shape = MaterialTheme.shapes.small,
    contentScale: ContentScale = ContentScale.Crop,
    overlay: @Composable BoxScope.() -> Unit = {}
) {
    Box(modifier.clip(shape)) {
        val fallback = @Composable {
            Box(
                Modifier
                    .fillMaxSize()
                    .background(Brush.linearGradient(listOf(tint.copy(alpha = 0.26f), tint.copy(alpha = 0.08f)))),
                contentAlignment = Alignment.Center
            ) {
                Icon(fallbackIcon, contentDescription = null, tint = tint, modifier = Modifier.size(26.dp))
            }
        }
        if (url.isNullOrBlank()) {
            fallback()
        } else {
            SubcomposeAsyncImage(
                model = url,
                contentDescription = null,
                contentScale = contentScale,
                loading = { Box(Modifier.fillMaxSize().shimmer()) },
                error = { fallback() },
                modifier = Modifier.fillMaxSize()
            )
        }
        overlay()
    }
}

/** Thin rounded progress line, used on posters and the mini player. */
@Composable
fun ProgressLine(
    progress: Float,
    modifier: Modifier = Modifier,
    height: Dp = 3.dp,
    track: Color = Color.White.copy(alpha = 0.18f),
    brush: Brush = TfmTheme.colors.brand
) {
    Box(modifier.fillMaxWidth().height(height).clip(CircleShape).background(track)) {
        Box(
            Modifier
                .fillMaxWidth(progress.coerceIn(0f, 1f))
                .height(height)
                .clip(CircleShape)
                .background(brush)
        )
    }
}

/** Small rounded label on top of images ("12:30", "4K", "T1·E3"). */
@Composable
fun Chiplet(text: String, modifier: Modifier = Modifier, background: Color = Color.Black.copy(alpha = 0.55f)) {
    Text(
        text,
        style = MaterialTheme.typography.labelSmall,
        color = Color.White,
        modifier = modifier
            .clip(RoundedCornerShape(6.dp))
            .background(background)
            .padding(horizontal = 6.dp, vertical = 2.dp)
    )
}

@Composable
fun HorizontalSpacer(width: Dp) = Spacer(Modifier.width(width))

@Composable
fun rememberInteraction() = remember { MutableInteractionSource() }

/** Three bouncing bars: "this is what is playing". Static when [animate] is false. */
@Composable
fun EqualizerBars(
    modifier: Modifier = Modifier,
    color: Color = MaterialTheme.colorScheme.primary,
    animate: Boolean = true
) {
    val transition = rememberInfiniteTransition(label = "eq")
    val heights = listOf(0.45f to 520, 0.9f to 380, 0.65f to 460).map { (start, ms) ->
        if (animate) {
            transition.animateFloat(
                initialValue = 0.25f,
                targetValue = 1f,
                animationSpec = infiniteRepeatable(tween(ms), RepeatMode.Reverse),
                label = "bar"
            ).value
        } else start
    }
    Canvas(modifier.size(16.dp)) {
        val barW = size.width / 5
        heights.forEachIndexed { i, h ->
            val barH = size.height * h
            drawRoundRect(
                color = color,
                topLeft = Offset(i * barW * 2, size.height - barH),
                size = androidx.compose.ui.geometry.Size(barW, barH),
                cornerRadius = androidx.compose.ui.geometry.CornerRadius(barW / 2)
            )
        }
    }
}
