@file:OptIn(ExperimentalMaterial3Api::class)

package com.mtgpacksim.app

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

@Composable
fun AboutScreen(onBack: () -> Unit) {
    val uri = LocalUriHandler.current
    val appName = stringResource(R.string.app_name)
    val version = LocalContext.current.let {
        try {
            it.packageManager.getPackageInfo(it.packageName, 0).versionName
        } catch (e: Exception) {
            null
        }
    }
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("About", fontWeight = FontWeight.Bold) },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") } },
            )
        },
    ) { pad ->
        Column(
            Modifier.padding(pad).fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp),
        ) {
            Text(appName, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
            if (version != null) {
                Text("Version $version", color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Spacer(Modifier.height(12.dp))
            Body(
                "A free, just-for-fun booster pack opening simulator. Pick a set and a pack type, rip it open " +
                    "and see what you pull.",
            )

            Section("Not affiliated with Wizards of the Coast")
            Body(
                "$appName is unofficial Fan Content permitted under the Fan Content Policy. Not approved/endorsed " +
                    "by Wizards. Portions of the materials used are property of Wizards of the Coast. " +
                    "©Wizards of the Coast LLC. Magic: The Gathering is a trademark of Wizards of the Coast LLC.",
            )

            Section("Card data and images")
            Body(
                "Card data, prices and images are provided by Scryfall. $appName is not produced by or endorsed " +
                    "by Scryfall. Card artwork belongs to its artists, who are credited on each card.",
            )
            TextButton(onClick = { uri.openUri("https://scryfall.com") }) { Text("Visit Scryfall") }

            Section("Prices and odds")
            Body(
                "Prices are Scryfall's daily US market prices and are for fun only. Pack contents follow " +
                    "approximate published collation, so pull rates are a simulation, not an exact match " +
                    "for any real product. Nothing in this app can be bought, sold or redeemed.",
            )

            Section("Privacy")
            Body(
                "$appName doesn't collect, store or share any personal information. It only downloads card " +
                    "data and images from Scryfall, which are cached on your device.",
            )
        }
    }
}

@Composable
private fun Section(title: String) {
    Spacer(Modifier.height(20.dp))
    Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
    Spacer(Modifier.height(4.dp))
}

@Composable
private fun Body(text: String) {
    Text(text, style = MaterialTheme.typography.bodyMedium)
}
