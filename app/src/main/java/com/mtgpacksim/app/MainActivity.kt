package com.mtgpacksim.app

import android.app.Application
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.Crossfade
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.graphics.Color
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import coil.ImageLoader
import coil.ImageLoaderFactory
import coil.decode.SvgDecoder
import okhttp3.OkHttpClient
import java.util.Locale

class PackApp : Application(), ImageLoaderFactory {
    override fun onCreate() {
        super.onCreate()
        instance = this
        Scryfall.init(cacheDir)
    }

    companion object {
        lateinit var instance: PackApp
            private set
    }

    override fun newImageLoader(): ImageLoader = ImageLoader.Builder(this)
        .components { add(SvgDecoder.Factory()) }
        .okHttpClient {
            OkHttpClient.Builder()
                .addInterceptor { chain ->
                    chain.proceed(chain.request().newBuilder().header("User-Agent", Scryfall.USER_AGENT).build())
                }
                .build()
        }
        .crossfade(true)
        .build()
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent { PackSimTheme { PackSimApp() } }
    }
}

@Composable
fun PackSimApp(vm: PackViewModel = viewModel()) {
    val ui by vm.ui.collectAsStateWithLifecycle()
    BackHandler(enabled = ui.screen != Screen.Sets) { vm.back() }

    Crossfade(targetState = ui.screen, label = "screen") { screen ->
        when (screen) {
            Screen.Sets -> SetListScreen(ui, vm)
            Screen.About -> AboutScreen(onBack = vm::back)
            is Screen.ChoosePack -> PackChooserScreen(
                set = screen.set,
                onBack = vm::back,
                onChoose = { vm.choosePack(screen.set, it) },
            )
            Screen.Opening -> ui.opening?.let { OpeningScreen(it, ui, vm) }
        }
    }
}

// ---- theme ----

val Gold = Color(0xFFE8B84A)
val MythicOrange = Color(0xFFF26B1D)
val RareGold = Color(0xFFD9B24C)
val UncommonSilver = Color(0xFFB8C4CC)
val SpecialPurple = Color(0xFFB57BFF)
val CommonGray = Color(0xFF9AA0A6)

@Composable
fun PackSimTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = darkColorScheme(
            primary = Gold,
            onPrimary = Color(0xFF1B1300),
            secondary = Color(0xFF8E7CFF),
            background = Color(0xFF0E0F14),
            onBackground = Color(0xFFECECF1),
            surface = Color(0xFF14161D),
            onSurface = Color(0xFFECECF1),
            surfaceVariant = Color(0xFF22252E),
            onSurfaceVariant = Color(0xFFA9ADB8),
            surfaceContainer = Color(0xFF1A1C24),
            surfaceContainerHigh = Color(0xFF20232C),
        ),
        content = content,
    )
}

fun rarityColor(pulled: PulledCard): Color = when {
    pulled.card.isBonusSheet -> SpecialPurple
    else -> when (pulled.card.rarity) {
        "mythic" -> MythicOrange
        "rare" -> RareGold
        "uncommon" -> UncommonSilver
        "special", "bonus" -> SpecialPurple
        else -> CommonGray
    }
}

fun formatUsd(v: Double?): String = if (v == null) "—" else "$" + String.format(Locale.US, "%,.2f", v)

fun prettySetType(t: String): String =
    t.split('_').joinToString(" ") { w -> w.replaceFirstChar { it.uppercase() } }
