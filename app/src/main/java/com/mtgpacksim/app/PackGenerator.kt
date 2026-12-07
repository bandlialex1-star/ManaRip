package com.mtgpacksim.app

import kotlin.random.Random

/** A set's cards sorted into the sheets a booster draws from. */
class CardPool(val set: MtgSet, all: List<Card>) {
    private val main = all.filter { !it.isBonusSheet }
    val bonus: List<Card> = all.filter { it.isBonusSheet && !it.isBasicLand }

    // Prefer Scryfall's "found in boosters" flag; fall back to all non-promo cards for sets where it's sparse.
    private val boosterCards: List<Card> = main.filter { it.booster }.let { flagged ->
        if (flagged.size >= 40) flagged else main.filter { !it.promo }
    }

    val basics: List<Card> = boosterCards.filter { it.isBasicLand }.ifEmpty { main.filter { it.isBasicLand } }

    // Per rarity, trust Scryfall's "in boosters" flag only when it covers a real share of the set's cards.
    // Some sets (e.g. Mystery Booster Commander) flag only a handful, which made a few cards repeat endlessly.
    private fun regularOf(list: List<Card>, r: String) =
        list.filter { it.rarity == r && !it.isTreatment && !it.isBasicLand && !it.promo }

    private fun sheet(r: String): List<Card> {
        val flagged = regularOf(main.filter { it.booster }, r)
        val all = regularOf(main, r)
        val fNames = flagged.map { it.name }.toSet().size
        val aNames = all.map { it.name }.toSet().size
        return if (fNames >= maxOf(8, aNames / 2)) flagged else all
    }

    val commons = sheet("common")
    val uncommons = sheet("uncommon")
    val rares = sheet("rare")
    val mythics = sheet("mythic")
    val specials = boosterCards.filter { it.rarity == "special" || it.rarity == "bonus" }

    private val treated = main.filter { it.isTreatment && !it.isBasicLand && (it.booster || !it.promo) }
    val treatedCU = treated.filter { it.rarity == "common" || it.rarity == "uncommon" }
    val treatedRM = treated.filter { it.rarity == "rare" || it.rarity == "mythic" }

    /** Everything a booster could show, used when a rarity's sheet runs out of different cards. */
    val everything: List<Card> = commons + uncommons + rares + mythics + treatedCU + treatedRM + specials

    val isUsable: Boolean get() = commons.isNotEmpty() || uncommons.isNotEmpty() || rares.isNotEmpty()
}

/**
 * Builds packs using approximate published collation. Real odds vary by set; this aims to feel right,
 * not to be an exact replica of any print run.
 */
class PackGenerator(private val pool: CardPool, private val rng: Random = Random.Default) {
    private val used = mutableSetOf<String>()
    private val out = mutableListOf<PulledCard>()

    fun generate(type: PackType): List<PulledCard> {
        used.clear()
        out.clear()
        when (type) {
            PackType.PLAY -> play()
            PackType.DRAFT -> draft()
            PackType.SET -> setBooster()
            PackType.COLLECTOR -> collector()
        }
        return out.toList()
    }

    // ---- pack recipes (rarest cards last, for the reveal) ----

    private fun play() {
        repeat(6) { add(commonPool(), false, "Common") }
        val guest = or(pool.bonus, pool.specials)
        if (guest.isNotEmpty() && chance(0.125)) add(guest, false, "Special Guest")
        else add(commonPool(), false, "Common")
        repeat(3) { add(uncommonPool(), false, "Uncommon") }
        land(foilChance = 0.2)
        wildcard(false, "Wildcard", c = 0.40, u = 0.35, r = 0.17, m = 0.03, t = 0.05)
        wildcard(true, "Foil Wildcard", c = 0.55, u = 0.30, r = 0.105, m = 0.02, t = 0.025)
        rareSlot(foil = false, treatChance = 0.12)
    }

    private fun draft() {
        val hasFoil = chance(1 / 3.0)
        val hasBonus = pool.bonus.isNotEmpty() && chance(0.5)
        var commons = 10
        if (hasFoil) commons--
        if (hasBonus) commons--
        repeat(commons) { add(commonPool(), false, "Common") }
        repeat(3) { add(uncommonPool(), false, "Uncommon") }
        if (hasBonus) add(pool.bonus, chance(0.15), "Bonus Sheet")
        land(foilChance = 0.0)
        if (hasFoil) wildcard(true, "Foil", c = 0.60, u = 0.25, r = 0.10, m = 0.02, t = 0.03)
        rareSlot(foil = false, treatChance = 0.0)
    }

    private fun setBooster() {
        land(foilChance = 0.15)
        repeat(4) { add(commonPool(), false, "Common") }
        repeat(2) { add(uncommonPool(), false, "Uncommon") }
        val list = or(pool.bonus, pool.specials)
        if (list.isNotEmpty() && chance(0.25)) add(list, false, "The List / Bonus")
        else add(commonPool(), false, "Common")
        repeat(2) { wildcard(false, "Wildcard", c = 0.35, u = 0.40, r = 0.18, m = 0.03, t = 0.04) }
        wildcard(true, "Foil", c = 0.50, u = 0.30, r = 0.13, m = 0.03, t = 0.04)
        rareSlot(foil = false, treatChance = 0.25)
    }

    private fun collector() {
        repeat(5) { add(commonPool(), true, "Foil Common") }
        repeat(3) { add(uncommonPool(), true, "Foil Uncommon") }
        if (pool.bonus.isNotEmpty()) add(pool.bonus, chance(0.5), "Bonus Sheet")
        else add(uncommonPool(), true, "Foil Uncommon")
        add(or(pool.basics.filter { it.fullArt }, pool.basics, commonPool()), true, "Foil Land")
        add(or(pool.treatedCU, commonPool()), true, "Foil Showcase C/U")
        add(or(pool.treatedCU, uncommonPool()), false, "Showcase C/U")
        add(or(treatedRarePool(), rarePool()), false, "Alt-Art Rare / Mythic")
        rareSlot(foil = true, treatChance = 0.0, slot = "Foil Rare / Mythic")
        add(or(treatedRarePool(), rarePool()), true, "Foil Hero Slot")
    }

    // ---- helpers ----

    private fun chance(p: Double) = rng.nextDouble() < p

    private fun or(vararg lists: List<Card>): List<Card> = lists.firstOrNull { it.isNotEmpty() } ?: emptyList()

    private fun commonPool() = or(pool.commons, pool.uncommons, pool.rares)
    private fun uncommonPool() = or(pool.uncommons, pool.commons, pool.rares)

    private fun rarePool(): List<Card> =
        if (pool.mythics.isNotEmpty() && chance(1 / 7.4)) pool.mythics
        else or(pool.rares, pool.mythics, pool.uncommons)

    private fun treatedRarePool(): List<Card> {
        val wantMythic = chance(1 / 6.0)
        val matching = pool.treatedRM.filter { it.rarity == if (wantMythic) "mythic" else "rare" }
        return or(matching, pool.treatedRM)
    }

    private fun rareSlot(foil: Boolean, treatChance: Double, slot: String = "Rare / Mythic") {
        if (pool.treatedRM.isNotEmpty() && chance(treatChance)) add(treatedRarePool(), foil, slot)
        else add(rarePool(), foil, slot)
    }

    private fun wildcard(foil: Boolean, slot: String, c: Double, u: Double, r: Double, m: Double, t: Double) {
        val roll = rng.nextDouble() * (c + u + r + m + t)
        val list = when {
            roll < c -> commonPool()
            roll < c + u -> uncommonPool()
            roll < c + u + r -> or(pool.rares, pool.uncommons)
            roll < c + u + r + m -> or(pool.mythics, pool.rares)
            else -> or(pool.treatedCU + pool.treatedRM, pool.rares)
        }
        add(list, foil, slot)
    }

    private fun land(foilChance: Double) {
        if (pool.basics.isNotEmpty()) add(pool.basics, chance(foilChance), "Land")
        else add(commonPool(), false, "Common")
    }

    private fun add(list: List<Card>, foil: Boolean, slot: String) {
        // Only draw printings that exist in the finish this slot calls for.
        fun finishOk(l: List<Card>) = l.filter { if (foil) it.canBeFoil else it.canBeNonFoil }.ifEmpty { l }
        // Never repeat a card in a pack. If this sheet has run out of different cards (some sets on
        // Scryfall list only a handful, e.g. Mystery Booster Commander has a single common),
        // draw a different card from the rest of the set instead.
        var label = slot
        val card = pick(finishOk(list))
            ?: pick(finishOk(pool.everything))?.also { label = it.rarity.replaceFirstChar { c -> c.uppercase() } }
            ?: list.randomOrNull(rng)
            ?: return
        val isFoil = if (foil) card.canBeFoil else !card.canBeNonFoil
        out += PulledCard(card, isFoil, label)
    }

    // Every card name gets an equal chance (however many printings it has), and no name repeats in a pack.
    private val groupCache = HashMap<List<Card>, List<List<Card>>>()

    /** A card whose name isn't in this pack yet (equal chance per name), or null if there are none left. */
    private fun pick(list: List<Card>): Card? {
        if (list.isEmpty()) return null
        val groups = groupCache.getOrPut(list) { list.groupBy { it.name }.values.toList() }
        val start = rng.nextInt(groups.size)
        for (i in groups.indices) {
            val g = groups[(start + i) % groups.size]
            if (used.add(g[0].name)) return g[rng.nextInt(g.size)]
        }
        return null
    }
}
