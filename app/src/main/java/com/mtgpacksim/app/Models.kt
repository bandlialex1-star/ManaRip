package com.mtgpacksim.app

data class MtgSet(
    val code: String,
    val name: String,
    val setType: String,
    val releasedAt: String,
    val iconSvgUri: String?,
    val cardCount: Int,
    val parentSetCode: String?,
    val digital: Boolean,
)

data class Card(
    val id: String,
    val name: String,
    val setCode: String,
    val setName: String,
    val collectorNumber: String,
    val rarity: String,
    val typeLine: String,
    val imageNormal: String?,
    val imageLarge: String?,
    val backNormal: String?,
    val backLarge: String?,
    val borderColor: String,
    val frameEffects: List<String>,
    val fullArt: Boolean,
    val promo: Boolean,
    val promoTypes: List<String>,
    val finishes: List<String>,
    val booster: Boolean,
    val usd: Double?,
    val usdFoil: Double?,
    val usdEtched: Double?,
    val scryfallUri: String?,
    val artist: String? = null,
    val isBonusSheet: Boolean = false,
    val frame: String = "",
    val securityStamp: String? = null,
) {
    val isBasicLand: Boolean
        get() = typeLine.startsWith("Basic Land") || typeLine.startsWith("Basic Snow Land")

    /** Name of the alternate treatment, or null for a regular-frame card. */
    val treatment: String?
        get() = when {
            "extendedart" in frameEffects -> "Extended Art"
            "showcase" in frameEffects -> "Showcase"
            borderColor == "borderless" -> "Borderless"
            fullArt && !isBasicLand -> "Full Art"
            "etched" in frameEffects -> "Etched"
            else -> null
        }

    val isTreatment: Boolean get() = treatment != null
    val canBeFoil: Boolean get() = finishes.isEmpty() || "foil" in finishes || "etched" in finishes
    val canBeNonFoil: Boolean get() = finishes.isEmpty() || "nonfoil" in finishes
}

data class PulledCard(val card: Card, val foil: Boolean, val slot: String) {
    val price: Double?
        get() = if (foil) card.usdFoil ?: card.usdEtched ?: card.usd else card.usd ?: card.usdFoil

    val isHit: Boolean
        get() = card.rarity in HIT_RARITIES || card.isTreatment || card.isBonusSheet

    val rarityLabel: String
        get() = when (card.rarity) {
            "mythic" -> "Mythic Rare"
            "rare" -> "Rare"
            "uncommon" -> "Uncommon"
            "common" -> "Common"
            "special" -> "Special"
            "bonus" -> "Bonus"
            else -> card.rarity.replaceFirstChar { it.uppercase() }
        }

    /** e.g. "FOIL · BORDERLESS · MYTHIC RARE" */
    val tags: String
        get() = buildList {
            if (foil) add("Foil")
            card.treatment?.let { add(it) }
            if (card.isBonusSheet) add(card.setName)
            add(rarityLabel)
        }.joinToString(" · ")

    companion object {
        private val HIT_RARITIES = setOf("rare", "mythic", "special", "bonus")
    }
}

enum class PackType(val title: String, val cards: Int, val blurb: String) {
    PLAY(
        "Play Booster", 14,
        "6 commons, 3 uncommons, a wildcard, a foil wildcard, a land and a rare or mythic. Chance at a special guest.",
    ),
    COLLECTOR(
        "Collector Booster", 15,
        "All foils and alternate art: foil commons and uncommons, showcase and borderless cards, extended-art and foil rares.",
    ),
    DRAFT(
        "Draft Booster", 15,
        "The classic pack: 10 commons, 3 uncommons, 1 rare or mythic and a basic land. One in three has a foil.",
    ),
    SET(
        "Set Booster", 12,
        "Built for opening: commons and uncommons, two wildcards, a guaranteed foil, a rare and a List slot.",
    ),
    MYSTERY(
        "Mystery Booster", 20,
        "3 commons/uncommons of each color, a reprint wildcard, a reprinted commander, a new-to-Magic commander, a Future Sight frame card and a playtest card.",
    );

    /** Whether Wizards actually printed this kind of pack for the set (by release date). */
    fun isReal(set: MtgSet): Boolean = when (this) {
        PLAY -> set.releasedAt >= "2024-02-09"
        DRAFT -> set.releasedAt < "2024-02-09"
        SET -> set.releasedAt >= "2020-09-25" && set.releasedAt < "2024-02-09"
        COLLECTOR -> set.releasedAt >= "2019-10-04"
        MYSTERY -> set.code == MYSTERY_COMMANDER_CODE
    }

    companion object {
        const val MYSTERY_COMMANDER_CODE = "mbc"

        /** Pack types offered for a set: Mystery Booster Commander has its own 20-card pack only. */
        fun offeredFor(set: MtgSet): List<PackType> =
            if (set.code == MYSTERY_COMMANDER_CODE) listOf(MYSTERY)
            else entries.filter { it != MYSTERY }.sortedByDescending { it.isReal(set) }
    }
}
