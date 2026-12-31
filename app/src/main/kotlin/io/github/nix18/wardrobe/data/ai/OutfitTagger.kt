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
    fun describe(ids: List<String>) = start(ids, Look.NEW)

    /** Adds what is missing. A description that is there stays, with the occasions and the weather the user may have changed. */
    fun complete(ids: List<String>) = start(ids, Look.RATING)

    /** For outfits whose clothes changed: a new description and score, while when to wear them stays as it is */
    fun lookAgain(ids: List<String>) = start(ids, Look.AGAIN)

    /** Called when a new picture took the place of the old one */
    fun onPictureReplaced(id: String) {
        scope.launch { if (settings.current().autoAnalyze && ai.isConfigured()) lookAgain(listOf(id)) }
    }

    private enum class Look { NEW, RATING, AGAIN }

    private fun start(ids: List<String>, look: Look) {
        val open = ids.filter { it !in _state.value.running }
        _state.update { OutfitTaggerState(it.running + open, it.failed - open.toSet()) }
        open.forEach { id ->
            scope.launch {
                try {
                    places.withPermit { describe(id, look) }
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

    private suspend fun describe(id: String, kind: Look) {
        val before = outfits.get(id) ?: return
        val picture = before.frontImage ?: return
        val wardrobe = garments.getAll().toStylistItems(taxonomy.current())
        val slots = wardrobe.associate { it.id to it.slot }
        val (brief, look) = history.briefFor(before, slots::get) ?: (null to null)
        val clothes = garments.getMany(before.worn.map { it.garmentId }.distinct()).associateBy { it.id }
        val answer = ai.describeOutfit(picture, piecesOf(before, clothes, PieceFinder(slots.keys.toList())), before.bodyProfileId, wardrobe, brief, before.seasons(clothes))
            // The stylist already said which socks go with this look
            .let { if (look?.look?.socks.isNullOrBlank()) it else it.copy(socks = look.look.socks) }
        val old = before.tags
        if (kind == Look.RATING && old != null && answer.score == null) error("The AI gave no score. Rating an outfit needs an AI service that can read pictures")
        val tags = when {
            old == null -> answer
            kind == Look.RATING -> old.ratedLike(answer)
            kind == Look.AGAIN -> old.seenAgain(answer)
            else -> answer.copy(seasons = old.seasons)
        }
        outfits.update(id) { now ->
            // Another picture came in the meantime, which is looked at by itself
            if (now.frontImage != picture) return@update now
            now.copy(
                // Tags the user set in the meantime stay, and only get the score
                tags = if (now.tags == before.tags) tags else now.tags?.ratedLike(answer),
                garmentSelection = now.garmentSelection.map { piece ->
                    val state = clothes[piece.garmentId]?.stateOf(piece) ?: return@map piece
                    piece.copy(state = (piece.state ?: state.copy(photo = piece.sourceFile ?: state.photo)).copy(facts = state.facts))
                },
            )
        }
    }

    /** The pieces in words: a picture doesn't show how warm the fabric is */
    private fun piecesOf(outfit: Outfit, clothes: Map<String, Garment>, finder: PieceFinder): List<OutfitPiece> =
        outfit.worn.mapNotNull { worn ->
            val garment = clothes[worn.garmentId]
            val name = garment?.pieceOf(worn)?.name?.ifBlank { null } ?: worn.snapshot?.name?.ifBlank { null } ?: garment?.displayName ?: return@mapNotNull null
            // The tags of an outfit photo are about all of its pieces
            val facts = garment?.takeIf { it.hasOneFit }?.let(::factsOf).orEmpty().ifEmpty { listOfNotNull(worn.snapshot?.description?.ifBlank { null }) }
            OutfitPiece((listOf(name) + facts).joinToString("; "), finder.find(worn.key))
        }

    private fun factsOf(garment: Garment): List<String> =
        listOf(TagDimension.MATERIAL, TagDimension.THICKNESS, TagDimension.SLEEVE, TagDimension.SEASON).mapNotNull { dimension ->
            garment.tags[dimension].takeIf { it.isNotEmpty() }?.let { "${dimension.key}: ${it.joinToString(", ")}" }
        }

    private companion object {
        const val TAG = "OutfitTagger"
    }
}
