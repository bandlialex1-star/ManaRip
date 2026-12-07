package com.mtgpacksim.app

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

/** 0 = nothing, 1 = $5+, 2 = $20+, 3 = $50+, 4 = $100+. */
fun valueTier(price: Double?): Int = when {
    price == null -> 0
    price >= 100.0 -> 4
    price >= 50.0 -> 3
    price >= 20.0 -> 2
    price >= 5.0 -> 1
    else -> 0
}

private data class TierStyle(
    val label: String,
    val color: Color,
    val sparkColors: List<Color>,
    val particles: Int,
    val rays: Int,
    val flash: Float,
    val reach: Float,
)

private fun styleFor(tier: Int): TierStyle = when (tier) {
    1 -> TierStyle("Nice pull!", Color(0xFF5BE38A), listOf(Color(0xFF5BE38A), Color(0xFFB8FFD0), Color.White), 26, 0, 0f, 0.55f)
    2 -> TierStyle("Big hit!", Gold, listOf(Gold, Color(0xFFFFF1B8), Color.White, Color(0xFFFFC94D)), 48, 10, 0.22f, 0.75f)
    3 -> TierStyle("HUGE PULL!", MythicOrange, listOf(MythicOrange, Gold, Color(0xFFFFE0B0), Color.White), 80, 14, 0.45f, 0.95f)
    else -> TierStyle(
        "JACKPOT!!", Color(0xFFFF5CF0),
        listOf(Color(0xFFFF5C5C), Color(0xFFFFB13B), Color(0xFFFFF15C), Color(0xFF5CFF8A), Color(0xFF5CC8FF), Color(0xFFB45CFF), Color.White),
        130, 18, 0.65f, 1.15f,
    )
}

/** Light rays, glow and a quick screen flash, drawn behind the card. */
@Composable
fun CelebrationBackdrop(tier: Int, modifier: Modifier = Modifier) {
    val style = styleFor(tier)
    val t = rememberInfiniteTransition(label = "rays")
    val spin by t.animateFloat(0f, 360f, infiniteRepeatable(tween(16000, easing = LinearEasing), RepeatMode.Restart), label = "spin")
    val hue by t.animateFloat(0f, 360f, infiniteRepeatable(tween(3000, easing = LinearEasing), RepeatMode.Restart), label = "hue")
    val intro = remember { Animatable(0f) }
    val flash = remember { Animatable(style.flash) }
    LaunchedEffect(Unit) { intro.animateTo(1f, tween(600)) }
    LaunchedEffect(Unit) { flash.animateTo(0f, tween(750)) }

    Canvas(modifier) {
        val color = if (tier >= 4) Color.hsv(hue, 0.65f, 1f) else style.color
        val c = center
        val r = size.maxDimension * 0.75f
        if (style.rays > 0) {
            val sweep = 360f / style.rays
            rotate(spin, c) {
                for (i in 0 until style.rays) {
                    drawArc(
                        brush = Brush.radialGradient(listOf(color.copy(alpha = 0.38f * intro.value), Color.Transparent), center = c, radius = r),
                        startAngle = i * sweep,
                        sweepAngle = sweep * 0.45f,
                        useCenter = true,
                        topLeft = Offset(c.x - r, c.y - r),
                        size = Size(r * 2, r * 2),
                    )
                }
            }
        }
        val glowR = size.minDimension * (0.45f + 0.1f * tier)
        drawCircle(
            Brush.radialGradient(listOf(color.copy(alpha = 0.55f * intro.value), Color.Transparent), center = c, radius = glowR),
            radius = glowR,
            center = c,
        )
        if (flash.value > 0f) drawRect(Color.White.copy(alpha = flash.value))
    }
}

private class Spark(
    val angle: Float,
    val speed: Float,
    val radiusDp: Float,
    val color: Color,
    val delay: Float,
    val twinkle: Boolean,
)

/** Burst of sparks flying out from the card, drawn in front of it. Bigger tiers = more, farther, longer. */
@Composable
fun SparkBurst(tier: Int, modifier: Modifier = Modifier) {
    val style = styleFor(tier)
    val sparks = remember(tier) {
        val rnd = Random(System.nanoTime())
        List(style.particles) { i ->
            Spark(
                angle = (rnd.nextFloat() * 2f * PI).toFloat(),
                speed = 0.35f + rnd.nextFloat() * 0.65f,
                radiusDp = 2f + rnd.nextFloat() * (2.5f + tier),
                color = style.sparkColors[rnd.nextInt(style.sparkColors.size)],
                // Top tiers get a second wave.
                delay = if (tier >= 3 && i % 3 == 0) 0.18f + rnd.nextFloat() * 0.12f else rnd.nextFloat() * 0.06f,
                twinkle = rnd.nextFloat() < 0.35f,
            )
        }
    }
    val progress = remember { Animatable(0f) }
    LaunchedEffect(Unit) { progress.animateTo(1f, tween(1500 + tier * 300, easing = LinearEasing)) }

    Canvas(modifier) {
        val c = center
        val reach = size.minDimension * style.reach
        val p = progress.value
        sparks.forEach { s ->
            val local = ((p - s.delay) / (1f - s.delay)).coerceIn(0f, 1f)
            if (local <= 0f || local >= 1f) return@forEach
            val eased = LinearOutSlowInEasing.transform(local)
            val d = reach * s.speed * eased
            val gravity = local * local * reach * 0.25f
            val pos = Offset(c.x + cos(s.angle) * d, c.y + sin(s.angle) * d + gravity)
            val alpha = (1f - local).coerceIn(0f, 1f)
            val rad = s.radiusDp.dp.toPx() * (1f - local * 0.4f)
            if (s.twinkle) {
                val arm = rad * 2.6f
                val col = s.color.copy(alpha = alpha)
                drawLine(col, Offset(pos.x - arm, pos.y), Offset(pos.x + arm, pos.y), strokeWidth = rad * 0.6f)
                drawLine(col, Offset(pos.x, pos.y - arm), Offset(pos.x, pos.y + arm), strokeWidth = rad * 0.6f)
            }
            drawCircle(s.color.copy(alpha = alpha), radius = rad, center = pos)
        }
    }
}

/** "Big hit! $32.50" pop-up with a counting-up price. */
@Composable
fun ValueBanner(tier: Int, price: Double, modifier: Modifier = Modifier) {
    val style = styleFor(tier)
    val pop = remember { Animatable(0f) }
    val count = remember { Animatable(0f) }
    LaunchedEffect(Unit) { pop.animateTo(1f, spring(dampingRatio = 0.42f, stiffness = 320f)) }
    LaunchedEffect(Unit) { count.animateTo(price.toFloat(), tween(700 + tier * 250)) }
    val t = rememberInfiniteTransition(label = "banner")
    val hue by t.animateFloat(0f, 360f, infiniteRepeatable(tween(1800, easing = LinearEasing), RepeatMode.Restart), label = "hue")
    val color = if (tier >= 4) Color.hsv(hue, 0.6f, 1f) else style.color

    Surface(
        color = Color.Black.copy(alpha = 0.72f),
        shape = RoundedCornerShape(16.dp),
        modifier = modifier.graphicsLayer {
            scaleX = pop.value
            scaleY = pop.value
            alpha = pop.value.coerceIn(0f, 1f)
        },
    ) {
        Column(Modifier.padding(horizontal = 18.dp, vertical = 8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                style.label,
                color = color,
                fontWeight = FontWeight.Black,
                style = when (tier) {
                    1 -> MaterialTheme.typography.titleLarge
                    2 -> MaterialTheme.typography.headlineSmall
                    else -> MaterialTheme.typography.headlineMedium
                },
            )
            Text(formatUsd(count.value.toDouble()), color = Color.White, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleMedium)
        }
    }
}
