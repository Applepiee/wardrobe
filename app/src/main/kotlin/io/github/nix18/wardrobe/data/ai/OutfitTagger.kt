package io.github.nix18.wardrobe.data.ai

import android.util.Log
import io.github.nix18.wardrobe.core.ai.OutfitPiece
import io.github.nix18.wardrobe.core.model.Garment
import io.github.nix18.wardrobe.core.model.Outfit
import io.github.nix18.wardrobe.core.model.TagDimension
import io.github.nix18.wardrobe.data.repo.GarmentRepository
import io.github.nix18.wardrobe.data.repo.OutfitRepository
import io.github.nix18.wardrobe.data.repo.PieceFinder
import io.github.nix18.wardrobe.data.repo.TaxonomyRepository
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

/** Looks at finished try-ons and writes down what the outfit is, which occasions and weather it suits, how good it looks and what would improve it */
@Singleton
class OutfitTagger @Inject constructor(
    @param:ApplicationScope private val scope: CoroutineScope,
    private val ai: AiService,
    private val outfits: OutfitRepository,
    private val garments: GarmentRepository,
    private val taxonomy: TaxonomyRepository,
    private val settings: SettingsRepository,
    private val history: LookHistory,
) {
    private val _state = MutableStateFlow(OutfitTaggerState())
    val state: StateFlow<OutfitTaggerState> = _state.asStateFlow()
    private val places = Semaphore(2)

    /** Called for each new outfit */
    fun onOutfitReady(id: String) {
        scope.launch { if (settings.current().autoAnalyze && ai.isConfigured()) describe(listOf(id)) }
    }

    /** Describes and rates these outfits; those that already have tags get new ones */
    fun describe(ids: List<String>) = start(ids, again = true)

    /** Adds what is missing. A description that is there stays, with the occasions and the weather the user may have changed. */
    fun complete(ids: List<String>) = start(ids, again = false)

    private fun start(ids: List<String>, again: Boolean) {
        val open = ids.filter { it !in _state.value.running }
        _state.update { OutfitTaggerState(it.running + open, it.failed - open.toSet()) }
        open.forEach { id ->
            scope.launch {
                try {
                    places.withPermit { describe(id, again) }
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

    private suspend fun describe(id: String, again: Boolean) {
        val before = outfits.get(id) ?: return
        val picture = before.frontImage ?: return
        val wardrobe = garments.getAll().toStylistItems(taxonomy.current())
        val slots = wardrobe.associate { it.id to it.slot }
        val (brief, look) = history.briefFor(before, slots::get) ?: (null to null)
        val answer = ai.describeOutfit(picture, piecesOf(before, PieceFinder(slots.keys.toList())), before.bodyProfileId, wardrobe, brief)
            // The stylist already said which socks go with this look
            .let { if (look?.look?.socks.isNullOrBlank()) it else it.copy(socks = look.look.socks) }
        val old = before.tags.takeUnless { again }
        if (old != null && answer.score == null) error("The AI gave no score. Rating an outfit needs an AI service that can read pictures")
        val tags = old?.ratedLike(answer) ?: answer
        // Tags the user set in the meantime stay, and only get the score
        outfits.update(id) { it.copy(tags = if (it.tags == before.tags) tags else it.tags?.ratedLike(answer)) }
    }

    /** The pieces in words: a picture doesn't show how warm the fabric is */
    private suspend fun piecesOf(outfit: Outfit, finder: PieceFinder): List<OutfitPiece> {
        val records = garments.getMany(outfit.worn.map { it.garmentId }.distinct()).associateBy { it.id }
        return outfit.worn.mapNotNull { worn ->
            val garment = records[worn.garmentId]
            val name = worn.snapshot?.name?.ifBlank { null } ?: garment?.displayName ?: return@mapNotNull null
            // The tags of an outfit photo are about all of its pieces
            val facts = garment?.takeIf { it.hasOneFit }?.let(::factsOf).orEmpty().ifEmpty { listOfNotNull(worn.snapshot?.description?.ifBlank { null }) }
            OutfitPiece((listOf(name) + facts).joinToString("; "), finder.find(worn.key))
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
