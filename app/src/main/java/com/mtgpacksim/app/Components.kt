package com.mtgpacksim.app

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

const val CARD_RATIO = 488f / 680f
val CardShape = RoundedCornerShape(percent = 5)

@Composable
fun SetIcon(set: MtgSet, size: Dp, tint: Color = Color.White, modifier: Modifier = Modifier) {
    if (set.iconSvgUri == null) {
        Box(modifier.size(size))
        return
    }
    AsyncImage(
        model = set.iconSvgUri,
        contentDescription = set.name,
        colorFilter = ColorFilter.tint(tint),
        contentScale = ContentScale.Fit,
        modifier = modifier.size(size),
    )
}

/** Front of a pulled card: Scryfall image, plus an animated foil sheen when foil. */
@Composable
fun CardFace(pulled: PulledCard, modifier: Modifier = Modifier, showBack: Boolean = false, large: Boolean = false) {
    val card = pulled.card
    val url = if (showBack) {
        (if (large) card.backLarge else null) ?: card.backNormal
    } else {
        (if (large) card.imageLarge else null) ?: card.imageNormal
    }
    Box(modifier.clip(CardShape).background(Color(0xFF1E1E22))) {
        Text(
            card.name,
            style = MaterialTheme.typography.labelMedium,
            textAlign = TextAlign.Center,
            modifier = Modifier.align(Alignment.Center).padding(8.dp),
            color = Color.White.copy(alpha = 0.6f),
        )
        if (url != null) {
            AsyncImage(
                model = url,
                contentDescription = card.name,
                contentScale = ContentScale.Fit,
                modifier = Modifier.fillMaxSize(),
            )
        }
        if (pulled.foil) FoilOverlay(Modifier.matchParentSize())
    }
}

@Composable
fun FoilOverlay(modifier: Modifier = Modifier) {
    val t = rememberInfiniteTransition(label = "foil")
    val shift by t.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(2800, easing = LinearEasing), RepeatMode.Reverse),
        label = "foilShift",
    )
    Canvas(modifier) {
        val w = size.width
        val h = size.height
        val start = Offset(-w + 2f * w * shift, -h + 2f * h * shift)
        val brush = Brush.linearGradient(
            colors = listOf(
                Color.Transparent,
                Color(0x40FF6EC7),
                Color(0x4073E8FF),
                Color(0x40FFF176),
                Color(0x4098FF98),
                Color(0x40B388FF),
                Color.Transparent,
            ),
            start = start,
            end = Offset(start.x + w, start.y + h),
        )
        drawRect(brush = brush, blendMode = BlendMode.Screen)
        drawRect(color = Color(0x14FFFFFF))
    }
}

/** A generic, original card back (not the official one). */
@Composable
fun CardBack(modifier: Modifier = Modifier) {
    Box(
        modifier
            .clip(CardShape)
            .background(Brush.radialGradient(listOf(Color(0xFF4A3A2A), Color(0xFF1D140C))))
            .border(6.dp, Color(0xFF120C07), CardShape),
    ) {
        val pips = listOf(Color(0xFFF8F3D8), Color(0xFF4A90D9), Color(0xFF3A3236), Color(0xFFD9503F), Color(0xFF3E9E5A))
        Canvas(Modifier.matchParentSize().padding(18.dp)) {
            val c = Offset(size.width / 2, size.height / 2)
            val r = min(size.width, size.height) * 0.30f
            drawOval(
                brush = Brush.radialGradient(listOf(Color(0xFFC58B4A), Color(0xFF6B3E1B)), center = c, radius = r * 1.6f),
                topLeft = Offset(c.x - r * 1.25f, c.y - r * 1.6f),
                size = androidx.compose.ui.geometry.Size(r * 2.5f, r * 3.2f),
            )
            drawOval(
                color = Color(0xFF2B1A0C),
                topLeft = Offset(c.x - r * 1.25f, c.y - r * 1.6f),
                size = androidx.compose.ui.geometry.Size(r * 2.5f, r * 3.2f),
                style = Stroke(width = 6f),
            )
            pips.forEachIndexed { i, color ->
                val a = Math.toRadians(-90.0 + i * 72.0)
                val p = Offset(c.x + (r * 0.75f * cos(a)).toFloat(), c.y + (r * 0.75f * sin(a)).toFloat())
                drawCircle(Color(0xFF1D140C), radius = r * 0.27f, center = p)
                drawCircle(color, radius = r * 0.22f, center = p)
            }
        }
    }
}

@Composable
fun LoadingBox(text: String, modifier: Modifier = Modifier) {
    Column(modifier.padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        CircularProgressIndicator()
        Spacer(Modifier.height(16.dp))
        Text(text, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
    }
}

@Composable
fun ErrorBox(message: String, onRetry: () -> Unit, modifier: Modifier = Modifier) {
    Column(
        modifier.padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Text("Something went wrong", fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleMedium)
        Spacer(Modifier.height(8.dp))
        Text(message, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
        Spacer(Modifier.height(16.dp))
        Button(onClick = onRetry) { Text("Try again") }
    }
}

fun PackType.colors(): List<Color> = when (this) {
    PackType.PLAY -> listOf(Color(0xFF2B1B5E), Color(0xFF8A3D8F), Color(0xFFE0845A))
    PackType.DRAFT -> listOf(Color(0xFF4A0B0B), Color(0xFFB0302A), Color(0xFFE0703A))
    PackType.SET -> listOf(Color(0xFF0B3440), Color(0xFF1C8A8A), Color(0xFF6FD6C4))
    PackType.COLLECTOR -> listOf(Color(0xFF050505), Color(0xFF2E2410), Color(0xFFB08A2E), Color(0xFF111111))
}

@Composable
fun ResetSessionDialog(packs: Int, value: Double, onConfirm: () -> Unit, onDismiss: () -> Unit) {
    androidx.compose.material3.AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Reset session?") },
        text = { Text("This clears $packs packs and ${formatUsd(value)} pulled, plus your session best pull.") },
        confirmButton = {
            androidx.compose.material3.TextButton(onClick = { onConfirm(); onDismiss() }) { Text("Reset") }
        },
        dismissButton = {
            androidx.compose.material3.TextButton(onClick = onDismiss) { Text("Cancel") }
        },
    )
}
