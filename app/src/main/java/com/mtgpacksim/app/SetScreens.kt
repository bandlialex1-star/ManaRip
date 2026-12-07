@file:OptIn(ExperimentalMaterial3Api::class)

package com.mtgpacksim.app

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

@Composable
fun SetListScreen(ui: UiState, vm: PackViewModel) {
    var confirmReset by remember { mutableStateOf(false) }
    val filtered = remember(ui.sets, ui.query, ui.filter) {
        val q = ui.query.trim()
        ui.sets.filter { s ->
            (ui.filter.types == null || s.setType in ui.filter.types) &&
                (q.isEmpty() || s.name.contains(q, ignoreCase = true) || s.code.equals(q, ignoreCase = true))
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text("ManaRip", fontWeight = FontWeight.Bold)
                        if (ui.packsOpened > 0) {
                            Text(
                                "${ui.packsOpened} packs opened · ${formatUsd(ui.sessionValue)} pulled",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.primary,
                            )
                        }
                    }
                },
                actions = {
                    if (ui.packsOpened > 0) {
                        TextButton(onClick = { confirmReset = true }) { Text("Reset") }
                    }
                    IconButton(onClick = vm::showAbout) { Icon(Icons.Default.Info, "About") }
                },
            )
        },
    ) { pad ->
        if (confirmReset) {
            ResetSessionDialog(ui.packsOpened, ui.sessionValue, onConfirm = vm::resetSession, onDismiss = { confirmReset = false })
        }
        Column(Modifier.padding(pad).fillMaxSize()) {
            OutlinedTextField(
                value = ui.query,
                onValueChange = vm::setQuery,
                placeholder = { Text("Search sets or codes") },
                leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                trailingIcon = {
                    if (ui.query.isNotEmpty()) {
                        IconButton(onClick = { vm.setQuery("") }) { Icon(Icons.Default.Clear, "Clear") }
                    }
                },
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
            )
            LazyRow(
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                items(SetFilter.entries) { f ->
                    FilterChip(selected = ui.filter == f, onClick = { vm.setFilter(f) }, label = { Text(f.label) })
                }
            }
            when {
                ui.setsLoading -> Box(Modifier.fillMaxSize(), Alignment.Center) { LoadingBox("Loading sets from Scryfall…") }
                ui.setsError != null -> Box(Modifier.fillMaxSize(), Alignment.Center) { ErrorBox(ui.setsError, vm::loadSets) }
                else -> LazyColumn(Modifier.fillMaxSize()) {
                    items(filtered, key = { it.code }) { set ->
                        SetRow(set) { vm.selectSet(set) }
                        HorizontalDivider(color = MaterialTheme.colorScheme.surfaceVariant)
                    }
                    if (filtered.isEmpty()) {
                        item {
                            Text(
                                "No sets match.",
                                Modifier.padding(24.dp),
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SetRow(set: MtgSet, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        SetIcon(set, 34.dp)
        Spacer(Modifier.width(16.dp))
        Column(Modifier.weight(1f)) {
            Text(set.name, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                "${set.code.uppercase()} · ${prettySetType(set.setType)} · ${set.releasedAt.take(4)}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
fun PackChooserScreen(set: MtgSet, onBack: () -> Unit, onChoose: (PackType) -> Unit) {
    val types = remember(set) { PackType.entries.sortedByDescending { it.isReal(set) } }
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Choose a pack", fontWeight = FontWeight.Bold) },
                navigationIcon = {
                    IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") }
                },
            )
        },
    ) { pad ->
        LazyColumn(
            Modifier.padding(pad).fillMaxSize(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                Column(Modifier.fillMaxWidth().padding(bottom = 8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    SetIcon(set, 72.dp, tint = Gold)
                    Spacer(Modifier.height(12.dp))
                    Text(set.name, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                    Text(
                        "${set.code.uppercase()} · Released ${set.releasedAt} · ${set.cardCount} cards",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            items(types) { type -> PackTypeCard(set, type, type.isReal(set)) { onChoose(type) } }
            item {
                Text(
                    "Card data and images from Scryfall. Pack contents follow approximate published collation, so odds are a simulation, not exact.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 8.dp),
                )
            }
        }
    }
}

@Composable
private fun PackTypeCard(set: MtgSet, type: PackType, real: Boolean, onClick: () -> Unit) {
    Card(
        onClick = onClick,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier.size(width = 52.dp, height = 80.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(Brush.verticalGradient(type.colors())),
                contentAlignment = Alignment.Center,
            ) { SetIcon(set, 26.dp) }
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(type.title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.width(8.dp))
                    Surface(
                        color = if (real) Gold.copy(alpha = 0.18f) else Color.White.copy(alpha = 0.08f),
                        shape = RoundedCornerShape(6.dp),
                    ) {
                        Text(
                            if (real) "REAL PRODUCT" else "WHAT-IF",
                            style = MaterialTheme.typography.labelSmall,
                            color = if (real) Gold else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                        )
                    }
                }
                Text("${type.cards} cards", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                Spacer(Modifier.height(4.dp))
                Text(type.blurb, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}
