package com.mtgpacksim.app

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

/** Minimal Scryfall API client. Scryfall asks for a User-Agent, an Accept header and ~10 requests/sec max. */
object Scryfall {
    const val USER_AGENT = "MTGPackSim/1.0 (Android hobby app)"
    private const val BASE = "https://api.scryfall.com"
    private val SKIP_LAYOUTS = setOf("token", "double_faced_token", "emblem", "art_series", "planar", "scheme", "vanguard")

    // Scryfall limits /cards/search to 2 requests per second; stay a bit under that.
    private const val SEARCH_DELAY_MS = 550L
    private const val CACHE_TTL_MS = 24L * 60 * 60 * 1000 // card lists and prices change daily at most

    private var cacheDir: File? = null

    /** Call once at startup so responses are cached on the device for a day. */
    fun init(dir: File) {
        cacheDir = File(dir, "scryfall").apply { mkdirs() }
    }

    private fun cacheFile(url: String): File? =
        cacheDir?.let { File(it, Integer.toHexString(url.hashCode()) + "_" + url.length + ".json") }

    private val client = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .build()

    private suspend fun getJson(url: String): JSONObject = withContext(Dispatchers.IO) {
        val cached = cacheFile(url)
        if (cached != null && cached.exists() && System.currentTimeMillis() - cached.lastModified() < CACHE_TTL_MS) {
            try {
                return@withContext JSONObject(cached.readText())
            } catch (e: Exception) {
                cached.delete()
            }
        }
        val req = Request.Builder()
            .url(url)
            .header("User-Agent", USER_AGENT)
            .header("Accept", "application/json")
            .build()
        client.newCall(req).execute().use { resp ->
            val body = resp.body?.string().orEmpty()
            if (resp.code == 404) {
                // Search with no results: treat as an empty list.
                return@withContext JSONObject().put("data", JSONArray()).put("has_more", false)
            }
            if (resp.code == 429) throw IOException("Scryfall is busy right now. Try again in a minute.")
            if (!resp.isSuccessful) throw IOException("Scryfall returned HTTP ${resp.code}")
            val json = JSONObject(body)
            try {
                cached?.writeText(body)
            } catch (e: Exception) {
                // Cache is best-effort.
            }
            json
        }
    }

    suspend fun allSets(): List<MtgSet> {
        val arr = getJson("$BASE/sets").getJSONArray("data")
        return List(arr.length()) { parseSet(arr.getJSONObject(it)) }
    }

    /** Every printing in [set], plus any bonus-sheet child sets (Mystical Archive, Retro Artifacts, etc.). */
    suspend fun cardsFor(
        set: MtgSet,
        bonusSets: List<MtgSet>,
        onProgress: (Int) -> Unit,
        mainSets: List<MtgSet> = emptyList(),
    ): List<Card> {
        val out = mutableListOf<Card>()
        fetchSearch("e:${set.code}", bonus = false, out = out, onProgress = onProgress)
        // Reprint sheets filed under a related set code count as part of the main pool.
        for (m in mainSets) {
            delay(SEARCH_DELAY_MS)
            try {
                fetchSearch("e:${m.code}", bonus = false, out = out, onProgress = onProgress)
            } catch (e: IOException) {
            }
        }
        for (b in bonusSets) {
            delay(SEARCH_DELAY_MS)
            try {
                fetchSearch("e:${b.code}", bonus = true, out = out, onProgress = onProgress)
            } catch (e: IOException) {
                // Bonus sheets are optional; ignore failures.
            }
        }
        return out
    }

    private suspend fun fetchSearch(q: String, bonus: Boolean, out: MutableList<Card>, onProgress: (Int) -> Unit) {
        var url: String? = "$BASE/cards/search?order=set&unique=prints&include_extras=false&q=" +
            URLEncoder.encode(q, "UTF-8")
        while (url != null) {
            val json = getJson(url)
            val data = json.optJSONArray("data") ?: JSONArray()
            for (i in 0 until data.length()) {
                parseCard(data.getJSONObject(i), bonus)?.let { out += it }
            }
            onProgress(out.size)
            url = if (json.optBoolean("has_more")) json.str("next_page") else null
            if (url != null) delay(SEARCH_DELAY_MS)
        }
    }

    private fun parseSet(o: JSONObject) = MtgSet(
        code = o.getString("code"),
        name = o.optString("name"),
        setType = o.optString("set_type"),
        releasedAt = o.str("released_at") ?: "",
        iconSvgUri = o.str("icon_svg_uri"),
        cardCount = o.optInt("card_count"),
        parentSetCode = o.str("parent_set_code"),
        digital = o.optBoolean("digital"),
    )

    private fun parseCard(o: JSONObject, bonus: Boolean): Card? {
        if (o.optString("layout") in SKIP_LAYOUTS) return null
        if (o.optBoolean("oversized")) return null

        val faces = o.optJSONArray("card_faces")
        var front = o.optJSONObject("image_uris")
        var back: JSONObject? = null
        if (front == null && faces != null && faces.length() > 0) {
            front = faces.getJSONObject(0).optJSONObject("image_uris")
            if (faces.length() > 1) back = faces.getJSONObject(1).optJSONObject("image_uris")
        }
        val prices = o.optJSONObject("prices")

        return Card(
            id = o.getString("id"),
            name = o.optString("name"),
            setCode = o.optString("set"),
            setName = o.optString("set_name"),
            collectorNumber = o.optString("collector_number"),
            rarity = o.optString("rarity"),
            typeLine = o.str("type_line") ?: faces?.optJSONObject(0)?.str("type_line") ?: "",
            imageNormal = front?.str("normal"),
            imageLarge = front?.str("large"),
            backNormal = back?.str("normal"),
            backLarge = back?.str("large"),
            borderColor = o.optString("border_color"),
            frameEffects = o.optJSONArray("frame_effects").strings(),
            fullArt = o.optBoolean("full_art"),
            promo = o.optBoolean("promo"),
            promoTypes = o.optJSONArray("promo_types").strings(),
            finishes = o.optJSONArray("finishes").strings(),
            booster = o.optBoolean("booster"),
            usd = prices?.str("usd")?.toDoubleOrNull(),
            usdFoil = prices?.str("usd_foil")?.toDoubleOrNull(),
            usdEtched = prices?.str("usd_etched")?.toDoubleOrNull(),
            scryfallUri = o.str("scryfall_uri"),
            artist = o.str("artist") ?: faces?.optJSONObject(0)?.str("artist"),
            isBonusSheet = bonus,
        )
    }
}

internal fun JSONObject.str(key: String): String? =
    if (isNull(key)) null else optString(key).takeIf { it.isNotEmpty() }

internal fun JSONArray?.strings(): List<String> =
    if (this == null) emptyList() else List(length()) { optString(it) }
