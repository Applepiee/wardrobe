package io.github.nix18.wardrobe.data.ai

import io.github.nix18.wardrobe.core.ai.OwnedClothes
import io.github.nix18.wardrobe.core.ai.ShoppingSuggestion
import io.github.nix18.wardrobe.data.repo.GarmentRepository
import io.github.nix18.wardrobe.data.repo.TaxonomyRepository
import io.github.nix18.wardrobe.data.settings.SavedShopping
import io.github.nix18.wardrobe.data.settings.SettingsRepository
import io.github.nix18.wardrobe.data.tryon.toUserMessage
import io.github.nix18.wardrobe.data.weather.WeatherRepository
import io.github.nix18.wardrobe.di.ApplicationScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

data class ShoppingState(
    val wish: String = "",
    val generating: Boolean = false,
    /** Everything suggested so far, the newest last */
    val suggestions: List<ShoppingSuggestion> = emptyList(),
    /** Titles the user removed */
    val removed: List<String> = emptyList(),
    val error: String? = null,
    /** There are too few items to base a suggestion on */
    val closetTooSmall: Boolean = false,
) {
    /** When the newest suggestions were made; 0 when there are none */
    val at: Long get() = suggestions.lastOrNull()?.at ?: 0
}

/**
 * What to buy next: the AI reads a compact text list of the whole closet and suggests types of clothing that go with it.
 * Runs in the app scope, so leaving the tab doesn't waste a request that is already paid for.
 */
@Singleton
class ShoppingCoordinator @Inject constructor(
    @param:ApplicationScope private val scope: CoroutineScope,
    private val ai: AiService,
    private val garments: GarmentRepository,
    private val taxonomy: TaxonomyRepository,
    private val settings: SettingsRepository,
    private val weather: WeatherRepository,
) {
    private val saving = Mutex()
    private val _state = MutableStateFlow(ShoppingState())
    val state: StateFlow<ShoppingState> = _state.asStateFlow()

    private val loading = scope.launch {
        val saved = settings.shoppingResult() ?: return@launch
        // Versions before 0.2.128 kept only one round, with its wish and time next to it
        val ideas = saved.suggestions.map { if (it.at == 0L) it.copy(wish = saved.wish, at = saved.at) else it }
        _state.update { it.copy(wish = it.wish.ifEmpty { saved.wish }, suggestions = ideas, removed = saved.removed) }
    }

    fun setWish(wish: String) = _state.update { it.copy(wish = wish.take(MAX_WISH)) }

    /** Adds new ideas behind the ones that are there */
    fun suggest() {
        if (_state.value.generating) return
        _state.update { it.copy(generating = true, error = null, closetTooSmall = false) }
        scope.launch {
            try {
                loading.join()
                val items = garments.getAll().toStylistItems(taxonomy.current())
                if (items.size < MIN_ITEMS) {
                    _state.update { it.copy(generating = false, closetTooSmall = true) }
                    return@launch
                }
                val before = _state.value
                val result = ai.suggestPurchases(items, before.wish, avoid = before.removed + before.suggestions.map { it.title }, season = weather.today.value.season)
                if (result.isEmpty()) error("The AI returned no suggestions. Try again")
                val now = System.currentTimeMillis()
                val known = _state.value.run { suggestions.map { it.title } + removed }.mapTo(HashSet()) { it.lowercase() }
                // The AI is told what is there, but it doesn't always look
                val new = result.filter { it.title.lowercase() !in known && OwnedClothes.find(it.title, items) == null }.map { it.copy(wish = before.wish.trim(), at = now) }
                if (new.isEmpty()) error("The AI had no new ideas. Try again, or say what you are looking for")
                _state.update { it.copy(generating = false, suggestions = (it.suggestions + new).takeLast(MAX_IDEAS)) }
                save()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _state.update { it.copy(generating = false, error = e.toUserMessage()) }
            }
        }
    }

    /** Takes an idea off the list for good */
    fun remove(title: String) = remove { it.title == title }

    /** The same for everything that was suggested at [at] */
    fun removeRound(at: Long) = remove { it.at == at }

    private fun remove(which: (ShoppingSuggestion) -> Boolean) {
        _state.update { s ->
            val (gone, kept) = s.suggestions.partition(which)
            s.copy(suggestions = kept, removed = (s.removed + gone.map { it.title }).distinct().takeLast(MAX_IDEAS))
        }
        scope.launch { save() }
    }

    private suspend fun save() = saving.withLock {
        val s = _state.value
        settings.saveShoppingResult(SavedShopping(s.wish, s.at, s.suggestions, s.removed))
    }

    private companion object {
        const val MIN_ITEMS = 3
        const val MAX_WISH = 160
        const val MAX_IDEAS = 100
    }
}
