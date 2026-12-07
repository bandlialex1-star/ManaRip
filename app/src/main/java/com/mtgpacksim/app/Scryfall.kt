package com.mtgpacksim.app

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

/** Minimal Scryfall API client. Scryfall asks for a User-Agent, an Accept header and ~10 requests/sec max. */
object Scryfall {
    const val USER_AGENT = "ManaRip/1.0 (Android hobby app)"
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

    private const val LIST_CACHE_TTL_MS = 7L * 24 * 60 * 60 * 1000

    private suspend fun postJson(url: String, body: String): JSONObject = withContext(Dispatchers.IO) {
        val cached = cacheFile(url + body)
        if (cached != null && cached.exists() && System.currentTimeMillis() - cached.lastModified() < LIST_CACHE_TTL_MS) {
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
            .post(body.toRequestBody("application/json".toMediaType()))
            .build()
        client.newCall(req).execute().use { resp ->
            val text = resp.body?.string().orEmpty()
            if (resp.code == 429) throw IOException("Scryfall is busy right now. Try again in a minute.")
            if (!resp.isSuccessful) throw IOException("Scryfall returned HTTP ${resp.code}")
            try {
                cached?.writeText(text)
            } catch (e: Exception) {
            }
            JSONObject(text)
        }
    }

    /**
     * Look up cards by name (+ optional set code), 75 per request as Scryfall allows.
     * Returns one entry per input, null where Scryfall has no match.
     */
    suspend fun collection(ids: List<Pair<String, String?>>, onProgress: (Int) -> Unit): List<Card?> {
        val out = ArrayList<Card?>(ids.size)
        var done = 0
        for ((n, chunk) in ids.chunked(75).withIndex()) {
            if (n > 0) delay(SEARCH_DELAY_MS)
            val arr = JSONArray()
            for ((name, set) in chunk) {
                val o = JSONObject().put("name", name)
                if (set != null) o.put("set", set.lowercase())
                arr.put(o)
            }
            val json = postJson("$BASE/cards/collection", JSONObject().put("identifiers", arr).toString())
            val missing = HashSet<String>()
            json.optJSONArray("not_found")?.let { nf ->
                for (i in 0 until nf.length()) {
                    val o = nf.getJSONObject(i)
                    missing += key(o.optString("name"), o.str("set"))
                }
            }
            val dataArr = json.optJSONArray("data") ?: JSONArray()
            val data = List(dataArr.length()) { dataArr.getJSONObject(it) }
            val taken = BooleanArray(data.size)
            fun sameName(o: JSONObject, name: String): Boolean {
                val n = o.optString("name").lowercase()
                val want = name.lowercase()
                return n == want || n.startsWith("$want //") || n.substringBefore(" //") == want.substringBefore(" //")
            }
            var d = 0
            for ((name, set) in chunk) {
                if (key(name, set?.lowercase()) in missing) {
                    out += null
                    continue
                }
                // Results come back in request order; verify by name and search if they don't line up.
                var hit = if (d < data.size && !taken[d] && sameName(data[d], name)) d else -1
                if (hit < 0) hit = data.indices.firstOrNull { !taken[it] && sameName(data[it], name) } ?: -1
                if (hit < 0) {
                    out += null
                } else {
                    taken[hit] = true
                    d = hit + 1
                    out += parseCard(data[hit], bonus = false)
                }
            }
            done += chunk.size
            onProgress(done)
        }
        return out
    }

    private fun key(name: String, set: String?) = name.lowercase() + "|" + (set ?: "").lowercase()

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
            frame = o.optString("frame"),
            securityStamp = o.str("security_stamp"),
        )
    }
}

internal fun JSONObject.str(key: String): String? =
    if (isNull(key)) null else optString(key).takeIf { it.isNotEmpty() }

internal fun JSONArray?.strings(): List<String> =
    if (this == null) emptyList() else List(length()) { optString(it) }
