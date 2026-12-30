package io.github.nix18.wardrobe.data.ai

import android.util.Log
import io.github.nix18.wardrobe.core.model.Garment
import io.github.nix18.wardrobe.core.model.Outfit
import io.github.nix18.wardrobe.core.model.TagDimension
import io.github.nix18.wardrobe.data.repo.GarmentRepository
import io.github.nix18.wardrobe.data.repo.OutfitRepository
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
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import javax.inject.Inject
import javax.inject.Singleton

/** [failed]: outfit to error message, until the next attempt */
data class OutfitTaggerState(val running: Set<String> = emptySet(), val failed: Map<String, String> = emptyMap())

/** Looks at finished try-ons and writes down what the outfit is and which occasions and weather it suits */
@Singleton
class OutfitTagger @Inject constructor(
    @param:ApplicationScope private val scope: CoroutineScope,
    private val ai: AiService,
    private val outfits: OutfitRepository,
    private val garments: GarmentRepository,
    private val settings: SettingsRepository,
) {
    private val _state = MutableStateFlow(OutfitTaggerState())
    val state: StateFlow<OutfitTaggerState> = _state.asStateFlow()
    private val places = Semaphore(2)

    /** Called for each new outfit */
    fun onOutfitReady(id: String) {
        scope.launch { if (settings.current().autoAnalyze && ai.isConfigured()) describe(listOf(id)) }
    }

    /** Describes these outfits; those that already have tags get new ones */
    fun describe(ids: List<String>) {
        val open = ids.filter { it !in _state.value.running }
        _state.update { OutfitTaggerState(it.running + open, it.failed - open.toSet()) }
        open.forEach { id ->
            scope.launch {
                try {
                    places.withPermit { describe(id) }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Log.w(TAG, "describing an outfit failed", e)
                    _state.update { it.copy(failed = it.failed + (id to e.toUserMessage())) }
                } finally {
                    _state.update { it.copy(running = it.running - id) }
                }
            }
        }
    }

    private suspend fun describe(id: String) {
        val before = outfits.get(id) ?: return
        val picture = before.frontImage ?: return
        val tags = ai.describeOutfit(picture, piecesOf(before))
        // Tags the user set in the meantime stay
        outfits.update(id) { if (it.tags == before.tags) it.copy(tags = tags) else it }
    }

    /** The pieces in words: a picture doesn't show how warm the fabric is */
    private suspend fun piecesOf(outfit: Outfit): List<String> {
        val records = garments.getMany(outfit.garmentIds).associateBy { it.id }
        return outfit.worn.mapNotNull { worn ->
            val garment = records[worn.garmentId]
            val name = worn.snapshot?.name?.ifBlank { null } ?: garment?.displayName ?: return@mapNotNull null
            // The tags of an outfit photo are about all of its pieces
            val facts = garment?.takeIf { it.hasOneFit }?.let(::factsOf).orEmpty().ifEmpty { listOfNotNull(worn.snapshot?.description?.ifBlank { null }) }
            (listOf(name) + facts).joinToString("; ")
        }
    }

    private fun factsOf(garment: Garment): List<String> =
        listOf(TagDimension.MATERIAL, TagDimension.THICKNESS, TagDimension.SLEEVE, TagDimension.SEASON).mapNotNull { dimension ->
            garment.tags[dimension].takeIf { it.isNotEmpty() }?.let { "${dimension.key}: ${it.joinToString(", ")}" }
        }

    private companion object {
        const val TAG = "OutfitTagger"
    }
}
