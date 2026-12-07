package com.mtgpacksim.app

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.zIndex
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.min
import kotlin.math.sin
import kotlin.random.Random

/** Scryfall's image of the standard Magic card back. */
const val CARD_BACK_URL = "https://backs.scryfall.io/large/0/a/0aeebaf5-8c7d-4636-9e82-8c27447861f7.jpg"

/** Real card back from Scryfall, with the drawn back underneath as a fallback while loading / offline. */
@Composable
fun MtgCardBack(modifier: Modifier = Modifier) {
    Box(modifier.clip(CardShape)) {
        CardBack(Modifier.fillMaxSize())
        if (BuildConfig.OFFICIAL_CARD_BACK) AsyncImage(
            model = CARD_BACK_URL,
            contentDescription = "Card back",
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize(),
        )
    }
}

@Composable
fun RevealView(o: OpeningState, onNext: () -> Unit) {
    val pulled = o.pack[o.index]
    val remainingBelow = o.pack.size - o.index - 1
    var revealed by remember(o.packId, o.index) { mutableStateOf(false) }
    var zoomed by remember(o.packId, o.index) { mutableStateOf(false) }

    Column(
        Modifier.fillMaxSize().padding(horizontal = 16.dp, vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            "${o.index + 1} / ${o.pack.size}  ·  ${pulled.slot}",
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(6.dp))
        LinearProgressIndicator(progress = { (o.index + 1f) / o.pack.size }, modifier = Modifier.fillMaxWidth())
        Spacer(Modifier.height(20.dp))

        val tier = valueTier(pulled.price)
        val celebrate = revealed && tier > 0
        val haptic = LocalHapticFeedback.current
        val density = LocalDensity.current
        val shake = remember(o.packId, o.index) { Animatable(0f) }
        LaunchedEffect(celebrate) {
            if (!celebrate) return@LaunchedEffect
            if (tier >= 3) {
                val amp = with(density) { (if (tier >= 4) 12.dp else 7.dp).toPx() }
                repeat(8) { i -> shake.animateTo(if (i % 2 == 0) amp * (1f - i / 9f) else -amp * (1f - i / 9f), tween(45)) }
                shake.animateTo(0f, tween(60))
            }
        }
        LaunchedEffect(celebrate) {
            if (!celebrate) return@LaunchedEffect
            repeat(tier) {
                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                delay(120)
            }
        }

        Box(Modifier.weight(1f).fillMaxWidth().zIndex(if (zoomed) 1f else 0f), contentAlignment = Alignment.Center) {
            if (celebrate) key(o.packId, o.index) { CelebrationBackdrop(tier, Modifier.matchParentSize()) }
            Box(
                Modifier.widthIn(max = 380.dp).fillMaxWidth(0.8f).aspectRatio(CARD_RATIO)
                    .zIndex(if (zoomed) 2f else 0f)
                    .graphicsLayer { translationX = shake.value },
                contentAlignment = Alignment.Center,
            ) {
                // The rest of the pack as one loose pile. Each card keeps its own slight
                // askew for its whole life, so nothing shifts when the top card is pulled.
                for (k in o.pack.size - 1 downTo o.index + 1) {
                    val sk = askewFor(k)
                    MtgCardBack(
                        Modifier.matchParentSize().graphicsLayer {
                            translationX = sk.dx.dp.toPx()
                            translationY = sk.dy.dp.toPx()
                            rotationZ = sk.rot
                            shadowElevation = 1.5.dp.toPx()
                            shape = CardShape
                            clip = true
                        },
                    )
                }
                key(o.packId, o.index) {
                    TopCard(
                        pulled,
                        askewFor(o.index),
                        zoomed = zoomed,
                        onZoomChange = { zoomed = it },
                        onRevealed = { revealed = true },
                        onTossed = onNext,
                    )
                }
            }
            if (celebrate) {
                key(o.packId, o.index) {
                    SparkBurst(tier, Modifier.matchParentSize())
                    ValueBanner(tier, pulled.price ?: 0.0, Modifier.align(Alignment.TopCenter))
                }
            }
        }

        Spacer(Modifier.height(18.dp))
        // Fixed height so the card area never resizes between cards.
        Column(Modifier.height(112.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            key(o.packId, o.index) {
                AnimatedVisibility(
                    visible = revealed,
                    enter = fadeIn() + slideInVertically { it / 3 },
                    exit = ExitTransition.None,
                ) {
                    CardInfo(pulled)
                }
            }
        }
        Text(
            if (revealed) "Tap to zoom · swipe left or right for the next card" else "Swipe left or right (or tap) to flip it",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(vertical = 8.dp),
        )
    }
}

@Composable
private fun CardInfo(pulled: PulledCard) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            pulled.card.name,
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Text(pulled.tags.uppercase(), style = MaterialTheme.typography.labelMedium, color = rarityColor(pulled), textAlign = TextAlign.Center)
        pulled.card.artist?.let {
            Text("Illustrated by $it", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Text(
            formatUsd(pulled.price),
            style = MaterialTheme.typography.titleMedium,
            color = if ((pulled.price ?: 0.0) >= 5.0) Gold else MaterialTheme.colorScheme.onSurface,
        )
    }
}

/**
 * The top card of the stack.
 * Face down: swipe left or right and the card turns over on its long edge; tap also flips it.
 * Face up: tap to zoom in/out, swipe left or right to send it away and move on.
 */
@Composable
private fun androidx.compose.foundation.layout.BoxScope.TopCard(
    pulled: PulledCard,
    rest: Askew,
    zoomed: Boolean,
    onZoomChange: (Boolean) -> Unit,
    onRevealed: () -> Unit,
    onTossed: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    val haptic = LocalHapticFeedback.current
    val density = LocalDensity.current
    val liftPx = with(density) { 200.dp.toPx() }
    val swipePx = with(density) { 110.dp.toPx() }
    val tossPx = with(density) { 700.dp.toPx() }
    val flingVelocity = with(density) { 900.dp.toPx() } // px per second

    val offsetX = remember { Animatable(0f) }
    val offsetY = remember { Animatable(0f) }
    val flip = remember { Animatable(0f) } // 0 = face down, 1 = face up
    val zoom = remember { Animatable(1f) }
    var faceUp by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var flipDir by remember { mutableStateOf(1f) } // which way the card turns over
    // Gesture handlers live for the card's lifetime, so read the latest values through these.
    val currentZoomed by rememberUpdatedState(zoomed)
    val currentOnZoomChange by rememberUpdatedState(onZoomChange)

    LaunchedEffect(zoomed) {
        zoom.animateTo(if (zoomed) 1.38f else 1f, spring(dampingRatio = 0.7f, stiffness = Spring.StiffnessMediumLow))
    }

    fun finishFlip() {
        if (busy || faceUp) return
        busy = true
        scope.launch {
            launch { offsetX.animateTo(0f, spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMediumLow)) }
            launch { offsetY.animateTo(0f, spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMediumLow)) }
            flip.animateTo(1f, tween(360, easing = FastOutSlowInEasing))
            faceUp = true
            busy = false
            onRevealed()
            if (pulled.isHit) haptic.performHapticFeedback(HapticFeedbackType.LongPress)
        }
    }

    fun toss(direction: Float) {
        if (busy || !faceUp) return
        busy = true
        currentOnZoomChange(false)
        scope.launch {
            offsetX.animateTo(direction * tossPx, tween(240, easing = FastOutSlowInEasing))
            onTossed()
        }
    }

    fun settleBack() {
        scope.launch {
            launch { offsetX.animateTo(0f, spring(stiffness = Spring.StiffnessMedium)) }
            launch { offsetY.animateTo(0f, spring(stiffness = Spring.StiffnessMedium)) }
            if (!faceUp) flip.animateTo(0f, spring(stiffness = Spring.StiffnessMedium))
        }
    }

    val accent = rarityColor(pulled)
    val pulse = rememberInfiniteTransition(label = "glow")
    val glow by pulse.animateFloat(
        initialValue = 0.35f,
        targetValue = 0.8f,
        animationSpec = infiniteRepeatable(tween(900), RepeatMode.Reverse),
        label = "glowAlpha",
    )

    // Subtle hover once the card is face up (calmer while zoomed).
    val hoverIn = remember { Animatable(0f) }
    LaunchedEffect(faceUp) { if (faceUp) hoverIn.animateTo(1f, tween(700, easing = FastOutSlowInEasing)) }
    val bob by pulse.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(2400, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "bob",
    )
    val calm = 1f - ((zoom.value - 1f) / 0.38f).coerceIn(0f, 1f) * 0.7f
    val liftDp = with(density) { 10.dp.toPx() }
    val bobDp = with(density) { 4.dp.toPx() }
    // Straighten out of the pile as the card is lifted/flipped, then hover.
    val settle = 1f - maxOf(hoverIn.value, flip.value)
    val restX = with(density) { rest.dx.dp.toPx() } * settle
    val restY = with(density) { rest.dy.dp.toPx() } * settle
    val hoverY = restY - hoverIn.value * calm * (liftDp + bobDp * bob)
    val swipeTilt = if (faceUp) offsetX.value / swipePx * 8f else 0f
    val hoverTilt = rest.rot * settle + hoverIn.value * calm * (bob - 0.5f) * 1.4f + swipeTilt

    if (faceUp && pulled.isHit) {
        Box(
            Modifier.matchParentSize()
                .graphicsLayer {
                    translationX = offsetX.value
                    translationY = offsetY.value + hoverY
                    scaleX = 1.22f * zoom.value
                    scaleY = 1.16f * zoom.value
                    alpha = glow
                }
                .background(Brush.radialGradient(listOf(accent.copy(alpha = 0.75f), Color.Transparent))),
        )
    }

    val velocity = remember { VelocityTracker() }
    // Touches go to this untransformed box, so swipe directions stay true after the card flips.
    Box(
        Modifier
            .matchParentSize()
            .pointerInput(Unit) {
                detectTapGestures {
                    if (faceUp) {
                        if (!busy) currentOnZoomChange(!currentZoomed)
                    } else {
                        finishFlip()
                    }
                }
            }
            .pointerInput(Unit) {
                var x = 0f
                var y = 0f
                detectDragGestures(
                    onDragStart = {
                        velocity.resetTracking()
                        x = offsetX.value
                        y = offsetY.value
                    },
                    onDrag = { change, drag ->
                        if (!busy) {
                            change.consume()
                            if (!faceUp) {
                                // Face down: swipe sideways to turn it over on the long edge.
                                x += drag.x
                                velocity.addPosition(change.uptimeMillis, Offset(x, 0f))
                                val nx = x
                                if (nx != 0f) flipDir = if (nx > 0f) 1f else -1f
                                scope.launch {
                                    offsetX.snapTo(nx * 0.3f)
                                    flip.snapTo((kotlin.math.abs(nx) / liftPx).coerceIn(0f, 0.95f))
                                }
                            } else {
                                // Face up: slide sideways.
                                x += drag.x
                                velocity.addPosition(change.uptimeMillis, Offset(x, 0f))
                                val nx = x
                                scope.launch { offsetX.snapTo(nx) }
                            }
                        }
                    },
                    onDragEnd = {
                        if (!busy) {
                            val v = velocity.calculateVelocity()
                            if (!faceUp) {
                                if (kotlin.math.abs(v.x) > flingVelocity || flip.value > 0.45f) {
                                    finishFlip()
                                } else {
                                    settleBack()
                                }
                            } else {
                                val fx = offsetX.value
                                val far = kotlin.math.abs(fx) > swipePx
                                val flung = kotlin.math.abs(v.x) > flingVelocity
                                if (far || flung) {
                                    // Go the way the card was dragged; fall back to the fling direction.
                                    val dir = if (fx != 0f) kotlin.math.sign(fx) else kotlin.math.sign(v.x)
                                    toss(if (dir == 0f) 1f else dir)
                                } else {
                                    settleBack()
                                }
                            }
                        }
                    },
                    onDragCancel = { if (!busy) settleBack() },
                )
            },
    ) {
        // Flat layer: position, tilt, zoom and shadow (always in screen space).
        Box(
            Modifier
                .fillMaxSize()
                .graphicsLayer {
                    translationX = restX + offsetX.value
                    translationY = offsetY.value + hoverY
                    rotationZ = hoverTilt
                    val lift = (1f + 0.08f * sin(PI * flip.value).toFloat()) * zoom.value
                    scaleX = lift
                    scaleY = lift
                    shadowElevation = if (flip.value > 0.05f && flip.value < 0.95f) 0f
                    else (4f + 22f * hoverIn.value + 20f * (zoom.value - 1f)) * density.density
                    shape = CardShape
                },
        ) {
        // 3D layer: only the turn-over on the long edge.
        Box(
            Modifier
                .fillMaxSize()
                .graphicsLayer {
                    rotationY = 180f * flip.value * flipDir
                    cameraDistance = 16f * density.density
                },
        ) {
            if (flip.value < 0.5f) {
                MtgCardBack(Modifier.fillMaxSize())
            } else {
                Box(Modifier.fillMaxSize().graphicsLayer { rotationY = 180f }) {
                    CardFace(
                        pulled,
                        Modifier.fillMaxSize().then(if (pulled.isHit) Modifier.border(3.dp, accent, CardShape) else Modifier),
                    )
                }
            }
        }
        }
    }
}

data class Askew(val dx: Float, val dy: Float, val rot: Float)

/** Stable pseudo-random "messy pile" offset for the card at [position] in the pack. */
fun askewFor(position: Int): Askew {
    val r = Random(position * 7919 + 13)
    return Askew(
        dx = (r.nextFloat() - 0.5f) * 8f,  // dp
        dy = (r.nextFloat() - 0.5f) * 6f,  // dp
        rot = (r.nextFloat() - 0.5f) * 5f, // degrees
    )
}
