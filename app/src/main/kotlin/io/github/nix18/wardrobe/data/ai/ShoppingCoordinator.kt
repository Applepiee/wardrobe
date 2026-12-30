package io.github.nix18.wardrobe.data.ai

import io.github.nix18.wardrobe.core.ai.ShoppingSuggestion
import io.github.nix18.wardrobe.data.repo.GarmentRepository
import io.github.nix18.wardrobe.data.repo.TaxonomyRepository
import io.github.nix18.wardrobe.data.settings.SavedShopping
import io.github.nix18.wardrobe.data.settings.SettingsRepository
import io.github.nix18.wardrobe.data.tryon.toUserMessage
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

data class ShoppingState(
    val wish: String = "",
    val generating: Boolean = false,
    val suggestions: List<ShoppingSuggestion> = emptyList(),
    /** When the suggestions were made; 0 when there are none */
    val at: Long = 0,
    val error: String? = null,
    /** There are too few items to base a suggestion on */
    val closetTooSmall: Boolean = false,
)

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
) {
    private val _state = MutableStateFlow(ShoppingState())
    val state: StateFlow<ShoppingState> = _state.asStateFlow()

    init {
        scope.launch {
            val saved = settings.shoppingResult() ?: return@launch
            _state.update { if (it.at == 0L && !it.generating) it.copy(wish = it.wish.ifEmpty { saved.wish }, suggestions = saved.suggestions, at = saved.at) else it }
        }
    }

    fun setWish(wish: String) = _state.update { it.copy(wish = wish.take(MAX_WISH)) }

    /** @param others ask for something different from the current suggestions */
    fun suggest(others: Boolean = false) {
        val before = _state.value
        if (before.generating) return
        _state.value = before.copy(generating = true, error = null, closetTooSmall = false)
        scope.launch {
            try {
                val items = garments.getAll().toStylistItems(taxonomy.current())
                if (items.size < MIN_ITEMS) {
                    _state.update { it.copy(generating = false, closetTooSmall = true) }
                    return@launch
                }
                val avoid = if (others) before.suggestions.map { it.title } else emptyList()
                val result = ai.suggestPurchases(items, before.wish, avoid)
                if (result.isEmpty()) error("The AI returned no suggestions. Try again")
                val saved = SavedShopping(before.wish, System.currentTimeMillis(), result)
                _state.update { it.copy(generating = false, suggestions = result, at = saved.at) }
                settings.saveShoppingResult(saved)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _state.update { it.copy(generating = false, error = e.toUserMessage()) }
            }
        }
    }

    private companion object {
        const val MIN_ITEMS = 3
        const val MAX_WISH = 160
    }
}
