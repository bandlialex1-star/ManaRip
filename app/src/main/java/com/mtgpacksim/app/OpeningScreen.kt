@file:OptIn(ExperimentalMaterial3Api::class)

package com.mtgpacksim.app

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil.imageLoader
import coil.request.ImageRequest
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
fun OpeningScreen(o: OpeningState, ui: UiState, vm: PackViewModel) {
    val context = LocalContext.current
    // Warm the image cache so each flip is instant.
    LaunchedEffect(o.packId) {
        o.pack.forEach { p ->
            p.card.imageNormal?.let { url ->
                context.imageLoader.enqueue(ImageRequest.Builder(context).data(url).build())
            }
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(o.packType.title, fontWeight = FontWeight.Bold)
                        Text(
                            o.set.name,
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                },
                navigationIcon = {
                    IconButton(onClick = vm::back) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") }
                },
                actions = {
                    if (o.phase == Phase.Revealing && !o.loading) {
                        TextButton(onClick = vm::skipToSummary) { Text("Skip") }
                    }
                },
            )
        },
    ) { pad ->
        Box(Modifier.padding(pad).fillMaxSize(), contentAlignment = Alignment.Center) {
            when {
                o.error != null -> ErrorBox(o.error, vm::retryOpening)
                o.loading -> LoadingBox(
                    if (o.loadedCount == 0) "Fetching ${o.set.name} from Scryfall…"
                    else "Loaded ${o.loadedCount} cards…",
                )
                o.phase == Phase.Sealed -> key(o.packId) { SealedPack(o.set, o.packType, onOpen = vm::openPack) }
                o.phase == Phase.Revealing -> RevealView(o, onNext = vm::next)
                else -> SummaryView(o, ui, onAgain = vm::openAnother, onChangePack = vm::back, onReset = vm::resetSession)
            }
        }
    }
}

// ---------------- sealed pack ----------------

@Composable
private fun SealedPack(set: MtgSet, type: PackType, onOpen: () -> Unit) {
    val scope = rememberCoroutineScope()
    val scale = remember { Animatable(1f) }
    val fade = remember { Animatable(1f) }
    var opening by remember { mutableStateOf(false) }
    val idle = rememberInfiniteTransition(label = "idle")
    val wobble by idle.animateFloat(
        initialValue = -2f,
        targetValue = 2f,
        animationSpec = infiniteRepeatable(tween(1500, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "wobble",
    )
    val sheen by idle.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(2400, easing = FastOutSlowInEasing), RepeatMode.Restart),
        label = "sheen",
    )

    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
            Modifier
                .width(230.dp)
                .aspectRatio(0.6f)
                .graphicsLayer {
                    scaleX = scale.value
                    scaleY = scale.value
                    alpha = fade.value
                    rotationZ = if (opening) 0f else wobble
                }
                .clip(RoundedCornerShape(12.dp))
                .background(Brush.verticalGradient(type.colors()))
                .clickable(enabled = !opening) {
                    opening = true
                    scope.launch {
                        launch { scale.animateTo(1.3f, tween(380)) }
                        fade.animateTo(0f, tween(380))
                        onOpen()
                    }
                },
        ) {
            // crimped foil edges
            Canvas(Modifier.fillMaxSize()) {
                val step = 5.dp.toPx()
                val crimp = 14.dp.toPx()
                var x = 0f
                while (x < size.width) {
                    drawLine(Color.Black.copy(alpha = 0.25f), Offset(x, 0f), Offset(x, crimp), strokeWidth = 2f)
                    drawLine(Color.Black.copy(alpha = 0.25f), Offset(x, size.height - crimp), Offset(x, size.height), strokeWidth = 2f)
                    x += step
                }
                val w = size.width
                val sx = -w + 3f * w * sheen
                drawRect(
                    Brush.linearGradient(
                        listOf(Color.Transparent, Color.White.copy(alpha = 0.22f), Color.Transparent),
                        start = Offset(sx, 0f),
                        end = Offset(sx + w * 0.6f, size.height),
                    ),
                )
            }
            Column(
                Modifier.align(Alignment.Center).padding(20.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                SetIcon(set, 92.dp, tint = Color.White.copy(alpha = 0.95f))
                Spacer(Modifier.height(18.dp))
                Text(
                    set.name,
                    color = Color.White,
                    fontWeight = FontWeight.Bold,
                    style = MaterialTheme.typography.titleLarge,
                    textAlign = TextAlign.Center,
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    type.title.uppercase(),
                    color = if (type == PackType.COLLECTOR) Gold else Color.White.copy(alpha = 0.85f),
                    style = MaterialTheme.typography.labelLarge,
                    letterSpacing = MaterialTheme.typography.labelLarge.letterSpacing * 3,
                )
                Text(
                    "${type.cards} CARDS",
                    color = Color.White.copy(alpha = 0.6f),
                    style = MaterialTheme.typography.labelSmall,
                )
            }
        }
        Spacer(Modifier.height(28.dp))
        Text("Tap the pack to open it", color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

// ---------------- summary ----------------

@Composable
private fun SummaryView(o: OpeningState, ui: UiState, onAgain: () -> Unit, onChangePack: () -> Unit, onReset: () -> Unit) {
    var confirmReset by remember { mutableStateOf(false) }
    if (confirmReset) {
        ResetSessionDialog(ui.packsOpened, ui.sessionValue, onConfirm = onReset, onDismiss = { confirmReset = false })
    }
    var detail by remember { mutableStateOf<PulledCard?>(null) }
    var sortByValue by remember { mutableStateOf(false) }
    val total = o.pack.sumOf { it.price ?: 0.0 }
    val best = o.pack.maxByOrNull { it.price ?: 0.0 }
    val shown = if (sortByValue) o.pack.sortedByDescending { it.price ?: 0.0 } else o.pack

    Column(Modifier.fillMaxSize()) {
        Surface(
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
        ) {
            Column(Modifier.padding(16.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Pack value", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(
                            formatUsd(total),
                            style = MaterialTheme.typography.headlineMedium,
                            fontWeight = FontWeight.Bold,
                            color = Gold,
                        )
                    }
                    Column(horizontalAlignment = Alignment.End) {
                        Text("This session", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text("${ui.packsOpened} packs · ${formatUsd(ui.sessionValue)}", style = MaterialTheme.typography.titleSmall)
                        Text(
                            "Reset session",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.clip(RoundedCornerShape(6.dp)).clickable { confirmReset = true }.padding(4.dp),
                        )
                    }
                }
                if (best != null && best.price != null) {
                    Spacer(Modifier.height(6.dp))
                    Text(
                        "Top pull: ${best.card.name} (${formatUsd(best.price)})",
                        style = MaterialTheme.typography.bodySmall,
                        color = rarityColor(best),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                ui.bestPull?.let { b ->
                    Text(
                        "Session best: ${b.card.name} (${formatUsd(b.price)})",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
        Row(Modifier.padding(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(selected = !sortByValue, onClick = { sortByValue = false }, label = { Text("Pack order") })
            FilterChip(selected = sortByValue, onClick = { sortByValue = true }, label = { Text("By value") })
        }
        LazyVerticalGrid(
            columns = GridCells.Fixed(3),
            modifier = Modifier.weight(1f),
            contentPadding = PaddingValues(12.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            items(shown) { p ->
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    CardFace(
                        p,
                        Modifier.fillMaxWidth().aspectRatio(CARD_RATIO)
                            .then(if (p.isHit) Modifier.border(2.dp, rarityColor(p), CardShape) else Modifier)
                            .clip(CardShape)
                            .clickable { detail = p },
                    )
                    Text(
                        formatUsd(p.price) + if (p.foil) " ✦" else "",
                        style = MaterialTheme.typography.labelSmall,
                        color = if (p.isHit) rarityColor(p) else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 2.dp),
                    )
                }
            }
        }
        Row(Modifier.fillMaxWidth().padding(12.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            OutlinedButton(onClick = onChangePack, modifier = Modifier.weight(1f).height(52.dp)) { Text("Change pack") }
            Button(onClick = onAgain, modifier = Modifier.weight(1f).height(52.dp)) {
                Text("Open another", fontWeight = FontWeight.Bold)
            }
        }
    }

    detail?.let { CardDetailDialog(it) { detail = null } }
}

@Composable
private fun CardDetailDialog(p: PulledCard, onDismiss: () -> Unit) {
    var showBack by remember { mutableStateOf(false) }
    val uriHandler = LocalUriHandler.current
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Column(
            Modifier
                .fillMaxWidth()
                .padding(20.dp)
                .clip(RoundedCornerShape(20.dp))
                .background(MaterialTheme.colorScheme.surface)
                .padding(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            CardFace(
                p,
                Modifier.widthIn(max = 420.dp).fillMaxWidth().aspectRatio(CARD_RATIO).clickable(onClick = onDismiss),
                showBack = showBack,
                large = true,
            )
            Spacer(Modifier.height(12.dp))
            Text(p.card.name, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
            Text(p.tags.uppercase(), style = MaterialTheme.typography.labelMedium, color = rarityColor(p), textAlign = TextAlign.Center)
            Text(
                "${p.card.setName} · #${p.card.collectorNumber} · ${p.slot}" +
                    (p.card.artist?.let { "\nIllustrated by $it" } ?: ""),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
            Text(formatUsd(p.price), style = MaterialTheme.typography.titleMedium, color = Gold)
            Row {
                if (p.card.backNormal != null) {
                    TextButton(onClick = { showBack = !showBack }) { Text(if (showBack) "Front" else "Flip") }
                }
                p.card.scryfallUri?.let { uri ->
                    TextButton(onClick = { uriHandler.openUri(uri) }) { Text("Scryfall") }
                }
                TextButton(onClick = onDismiss) { Text("Close") }
            }
        }
    }
}
