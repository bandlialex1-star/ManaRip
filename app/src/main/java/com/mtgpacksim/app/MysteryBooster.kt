package com.mtgpacksim.app

import org.json.JSONArray
import org.json.JSONObject

/**
 * Mystery Booster Commander Edition. Scryfall lists only the 80 new/special MBC cards; the ~2,000
 * Planeswalker-stamp reprints and the playtest cards come from Wizards' published lists
 * (assets/mbc.json) and are looked up on Scryfall by name + original set for art and prices.
 */
object MysteryBooster {
    private val COLOR_KEYS = listOf("white", "blue", "black", "red", "green")

    suspend fun load(mbcSetCards: List<Card>, onProgress: (Int) -> Unit): MbcSheets {
        val json = JSONObject(PackApp.instance.assets.open("mbc.json").bufferedReader().use { it.readText() })
        fun pairs(k: String): List<Pair<String, String?>> {
            val a = json.getJSONArray(k)
            return List(a.length()) { i ->
                val v = a.get(i)
                if (v is JSONArray) v.getString(0) to v.getString(1) else (v as String) to null
            }
        }
        val keys = COLOR_KEYS + listOf("wild", "commanders", "playtest")
        val lists = keys.map { pairs(it) }
        val all = lists.flatten()

        // First pass: exact original printing. Second pass: any printing of that name.
        val found = Scryfall.collection(all, onProgress).toMutableList()
        val retry = all.indices.filter { found[it] == null && all[it].second != null }
        if (retry.isNotEmpty()) {
            val again = Scryfall.collection(retry.map { all[it].first to null }) { onProgress(all.size) }
            retry.forEachIndexed { j, i -> found[i] = again[j] }
        }

        var idx = 0
        val sheets = lists.map { l -> List(l.size) { found[idx++] }.filterNotNull() }

        val future = mbcSetCards.filter { it.frame == "future" && it.securityStamp != "acorn" }
        val acorn = mbcSetCards.filter { it.securityStamp == "acorn" }
        val newCmd = mbcSetCards.filter {
            it.frame != "future" && it.securityStamp != "acorn" && it.typeLine.contains("Legendary")
        }
        // If Scryfall doesn't mark the Future Sight frames, use MBC's other non-commander cards.
        val fs = future.ifEmpty { mbcSetCards.filter { it !in newCmd && it !in acorn } }
        return MbcSheets(
            colors = sheets.take(5),
            wild = sheets[5],
            commanders = sheets[6],
            newCommanders = newCmd.ifEmpty { mbcSetCards },
            futureSightCU = fs.filter { it.rarity == "common" || it.rarity == "uncommon" },
            futureSightRM = fs.filter { it.rarity == "rare" || it.rarity == "mythic" },
            acorn = acorn,
            playtest = sheets[7],
        )
    }
}
