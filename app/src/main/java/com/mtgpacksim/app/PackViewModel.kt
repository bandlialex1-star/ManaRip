package com.mtgpacksim.app

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.LocalDate

sealed interface Screen {
    data object Sets : Screen
    data class ChoosePack(val set: MtgSet) : Screen
    data object Opening : Screen
    data object About : Screen
}

enum class SetFilter(val label: String, val types: Set<String>?) {
    ALL("All", null),
    EXPANSION("Expansions", setOf("expansion")),
    CORE("Core", setOf("core")),
    MASTERS("Masters", setOf("masters")),
    DRAFT_INNOVATION("Draft Innovation", setOf("draft_innovation")),
}

enum class Phase { Sealed, Revealing, Summary }

data class OpeningState(
    val set: MtgSet,
    val packType: PackType,
    val loading: Boolean = true,
    val loadedCount: Int = 0,
    val error: String? = null,
    val pack: List<PulledCard> = emptyList(),
    val phase: Phase = Phase.Sealed,
    val index: Int = 0,
    val packId: Int = 0,
)

data class UiState(
    val screen: Screen = Screen.Sets,
    val sets: List<MtgSet> = emptyList(),
    val setsLoading: Boolean = true,
    val setsError: String? = null,
    val query: String = "",
    val filter: SetFilter = SetFilter.ALL,
    val opening: OpeningState? = null,
    val packsOpened: Int = 0,
    val sessionValue: Double = 0.0,
    val bestPull: PulledCard? = null,
)

class PackViewModel : ViewModel() {
    private val _ui = MutableStateFlow(UiState())
    val ui: StateFlow<UiState> = _ui.asStateFlow()

    private var allSets: List<MtgSet> = emptyList()
    private val pools = mutableMapOf<String, Deferred<Result<CardPool>>>()
    private var currentPool: CardPool? = null
    private var openJob: Job? = null

    init {
        loadSets()
    }

    fun loadSets() {
        _ui.update { it.copy(setsLoading = true, setsError = null) }
        viewModelScope.launch {
            try {
                val sets = Scryfall.allSets()
                allSets = sets
                val today = LocalDate.now().toString()
                val boosterSets = sets
                    .filter {
                        it.setType in BOOSTER_SET_TYPES && !it.digital && it.cardCount >= 40 &&
                            it.releasedAt.isNotEmpty() && it.releasedAt <= today
                    }
                    .sortedByDescending { it.releasedAt }
                _ui.update { it.copy(sets = boosterSets, setsLoading = false) }
            } catch (e: Exception) {
                _ui.update { it.copy(setsLoading = false, setsError = e.message ?: "Couldn't reach Scryfall") }
            }
        }
    }

    fun showAbout() = _ui.update { it.copy(screen = Screen.About) }

    fun setQuery(q: String) = _ui.update { it.copy(query = q) }
    fun setFilter(f: SetFilter) = _ui.update { it.copy(filter = f) }

    fun selectSet(set: MtgSet) {
        _ui.update { it.copy(screen = Screen.ChoosePack(set)) }
        poolFor(set) // start downloading the card list while the user picks a pack
    }

    fun choosePack(set: MtgSet, type: PackType) {
        _ui.update { it.copy(screen = Screen.Opening, opening = OpeningState(set, type)) }
        openJob?.cancel()
        openJob = viewModelScope.launch {
            val result = poolFor(set).await()
            result.fold(
                onSuccess = { pool ->
                    if (!pool.isUsable) {
                        setOpening { it.copy(loading = false, error = "Scryfall has no booster card data for this set.") }
                    } else {
                        currentPool = pool
                        val pack = PackGenerator(pool).generate(type)
                        setOpening {
                            it.copy(loading = false, pack = pack, phase = Phase.Sealed, index = 0, packId = it.packId + 1)
                        }
                    }
                },
                onFailure = { e ->
                    pools.remove(set.code)
                    setOpening { it.copy(loading = false, error = e.message ?: "Couldn't load cards") }
                },
            )
        }
    }

    fun retryOpening() {
        _ui.value.opening?.let { choosePack(it.set, it.packType) }
    }

    fun openPack() {
        val o = _ui.value.opening ?: return
        val total = o.pack.sumOf { it.price ?: 0.0 }
        val best = o.pack.maxByOrNull { it.price ?: 0.0 }
        _ui.update { s ->
            val prevBest = s.bestPull
            s.copy(
                packsOpened = s.packsOpened + 1,
                sessionValue = s.sessionValue + total,
                bestPull = if (prevBest == null || (best?.price ?: 0.0) > (prevBest.price ?: 0.0)) best else prevBest,
                opening = o.copy(phase = Phase.Revealing, index = 0),
            )
        }
    }

    fun next() = setOpening {
        if (it.index < it.pack.size - 1) it.copy(index = it.index + 1) else it.copy(phase = Phase.Summary)
    }

    fun resetSession() = _ui.update { it.copy(packsOpened = 0, sessionValue = 0.0, bestPull = null) }

    fun skipToSummary() = setOpening { it.copy(phase = Phase.Summary) }

    fun openAnother() {
        val pool = currentPool ?: return
        setOpening {
            it.copy(pack = PackGenerator(pool).generate(it.packType), phase = Phase.Sealed, index = 0, packId = it.packId + 1)
        }
    }

    fun back() {
        when (_ui.value.screen) {
            Screen.Opening -> {
                openJob?.cancel()
                val set = _ui.value.opening?.set
                _ui.update { it.copy(screen = if (set != null) Screen.ChoosePack(set) else Screen.Sets, opening = null) }
            }
            is Screen.ChoosePack -> _ui.update { it.copy(screen = Screen.Sets) }
            Screen.About -> _ui.update { it.copy(screen = Screen.Sets) }
            Screen.Sets -> Unit
        }
    }

    private fun poolFor(set: MtgSet): Deferred<Result<CardPool>> = pools.getOrPut(set.code) {
        viewModelScope.async {
            runCatching {
                val bonusSets = allSets.filter {
                    it.parentSetCode == set.code && it.setType == "masterpiece" && !it.digital
                }
                val mainSets = allSets.filter {
                    it.parentSetCode == set.code && it.setType in BOOSTER_SET_TYPES && !it.digital
                }
                val cards = Scryfall.cardsFor(set, bonusSets, { n -> reportProgress(set.code, n) }, mainSets)
                val pool = CardPool(set, cards)
                if (set.code == PackType.MYSTERY_COMMANDER_CODE) {
                    pool.mbc = MysteryBooster.load(cards) { n -> reportProgress(set.code, cards.size + n) }
                }
                pool
            }
        }
    }

    private fun reportProgress(code: String, n: Int) = _ui.update { s ->
        val o = s.opening
        if (o != null && o.set.code == code && o.loading) s.copy(opening = o.copy(loadedCount = n)) else s
    }

    private fun setOpening(f: (OpeningState) -> OpeningState) = _ui.update { s ->
        val o = s.opening
        if (o != null) s.copy(opening = f(o)) else s
    }

    companion object {
        private val BOOSTER_SET_TYPES = setOf("core", "expansion", "masters", "draft_innovation")
    }
}
