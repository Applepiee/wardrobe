package io.github.nix18.wardrobe.data.ai

import android.util.Log
import io.github.nix18.wardrobe.core.ai.AiFeature
import io.github.nix18.wardrobe.core.domain.TryOnResolver
import io.github.nix18.wardrobe.core.model.AiTask
import io.github.nix18.wardrobe.core.model.Garment
import io.github.nix18.wardrobe.core.model.Outfit
import io.github.nix18.wardrobe.core.model.PieceChange
import io.github.nix18.wardrobe.core.model.WornGarment
import io.github.nix18.wardrobe.data.repo.AiProviderRepository
import io.github.nix18.wardrobe.data.repo.GarmentRepository
import io.github.nix18.wardrobe.data.repo.OutfitRatingRepository
import io.github.nix18.wardrobe.data.repo.OutfitRepository
import io.github.nix18.wardrobe.data.repo.TaxonomyRepository
import io.github.nix18.wardrobe.data.repo.TaxonomySnapshot
import io.github.nix18.wardrobe.data.repo.of
import io.github.nix18.wardrobe.data.settings.SettingsRepository
import io.github.nix18.wardrobe.data.tryon.QueueProblem
import io.github.nix18.wardrobe.data.tryon.TryOnSetup
import io.github.nix18.wardrobe.data.tryon.TryOnStarter
import io.github.nix18.wardrobe.di.ApplicationScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import javax.inject.Inject
import javax.inject.Singleton

/** What changed about a piece of an outfit; [name] is what it is called today */
data class ChangedPiece(val key: String, val garmentId: String, val name: String, val changes: Set<PieceChange>)

/** An outfit with clothes that changed since it was made */
data class OutfitChanges(val pieces: List<ChangedPiece>) {
    /** The picture shows something that isn't so anymore; otherwise only the description and the score may be off */
    val drawn: Boolean = pieces.any { piece -> piece.changes.any { it.drawn } }
}

fun Outfit.changes(garments: Map<String, Garment>): OutfitChanges? = worn.mapNotNull { piece ->
    val garment = garments[piece.garmentId] ?: return@mapNotNull null
    val changes = garment.changesSince(piece).ifEmpty { return@mapNotNull null }
    ChangedPiece(piece.key, garment.id, garment.pieceOf(piece)?.name?.ifBlank { null } ?: garment.displayName, changes)
}.ifEmpty { null }?.let(::OutfitChanges)

/**
 * Notices when clothes change after outfits were made with them: corrected colors, another photo, another fit or other tags.
 *
 * A description and a score cost next to nothing, so those are renewed by themselves. A new picture costs a try-on, so
 * that waits until the user asks for it; it takes the place of the old one and is then looked at again as well.
 */
@Singleton
class OutfitRechecker @Inject constructor(
    @param:ApplicationScope private val scope: CoroutineScope,
    private val ai: AiService,
    private val outfits: OutfitRepository,
    private val garments: GarmentRepository,
    private val taxonomy: TaxonomyRepository,
    private val settings: SettingsRepository,
    private val ratings: OutfitRatingRepository,
    private val providers: AiProviderRepository,
    private val usage: AiUsageRepository,
    private val tagger: OutfitTagger,
    private val starter: TryOnStarter,
) {
    /** By the id of the outfit */
    val changes: Flow<Map<String, OutfitChanges>> = combine(outfits.outfits, garments.byId) { all, clothes ->
        buildMap { for (outfit in all) outfit.changes(clothes)?.let { put(outfit.id, it) } }
    }

    /** Outfits that need another look but don't get it by themselves, because that is turned off, failed or would be too many */
    val left: StateFlow<Set<String>> get() = _left
    private val _left = MutableStateFlow(emptySet<String>())

    /** What was already looked at again in this run of the app, so that a failure isn't repeated over and over */
    private val tried = HashSet<Pair<String, OutfitChanges>>()

    @OptIn(FlowPreview::class)
    fun start() {
        scope.launch {
            quietly { remember() }
            // Tags are often changed one after the other
            changes.debounce(SETTLE_MS).conflate().collect { quietly { lookAgain(it) } }
        }
    }

    private suspend fun quietly(block: suspend () -> Unit) = try {
        block()
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Log.w(TAG, "checking the outfits failed", e)
        Unit
    }

    /** Outfits from older versions didn't write down how their clothes were, so for those it counts from now on. Their photo is known. */
    internal suspend fun remember() {
        val clothes = garments.byId.first()
        fun open(piece: WornGarment) = piece.state == null && piece.garmentId in clothes
        outfits.outfits.first().filter { it.garmentSelection.any(::open) }.forEach { outfit ->
            outfits.update(outfit.id) { now ->
                now.copy(garmentSelection = now.garmentSelection.map { piece ->
                    if (!open(piece)) piece else clothes.getValue(piece.garmentId).stateOf(piece).let { state -> piece.copy(state = state.copy(photo = piece.sourceFile ?: state.photo)) }
                })
            }
        }
    }

    internal suspend fun lookAgain(all: Map<String, OutfitChanges>) {
        val rated = ratings.ratings.first()
        val known = outfits.outfits.first().associateBy { it.id }
        // With a picture that is out of date there is nothing to judge
        val open = all.filter { (id, change) -> !change.drawn && known[id]?.let { it.tags != null && it.frontImage != null && rated.of(it.pieceKeys) != false } == true }
        val now = if (!settings.current().autoAnalyze || !ai.isConfigured()) emptyList()
        else open.entries.filter { (it.key to it.value) !in tried }.take((MAX_BY_ITSELF - tried.size).coerceAtLeast(0))
        tried += now.map { it.key to it.value }
        _left.value = open.keys - now.mapTo(HashSet()) { it.key }
        if (now.isNotEmpty()) tagger.lookAgain(now.map { it.key })
    }

    fun lookAgainAtTheRest() = tagger.lookAgain(_left.value.toList())

    /** The user looked at it and finds the outfit still right */
    fun keep(outfitId: String) {
        scope.launch {
            val clothes = garments.byId.first()
            outfits.update(outfitId) { now -> now.copy(garmentSelection = now.worn.map { piece -> piece.copy(state = clothes[piece.garmentId]?.stateOf(piece) ?: piece.state) }) }
        }
    }

    /** Puts new pictures of these outfits in the queue, made like the old ones but with the clothes as they are now */
    suspend fun makeAgain(ids: List<String>): QueueProblem? {
        val clothes = garments.byId.first()
        val snapshot = taxonomy.current()
        ids.forEach { id ->
            val outfit = outfits.get(id) ?: return@forEach
            val worn = outfit.worn.map { it.asOfNow(clothes[it.garmentId], snapshot) }
            starter.queue(worn, outfit.displayName, outfit.note, like = TryOnSetup(outfit.bodyProfileId, outfit.poseId, outfit.backgroundId), replaces = id)?.let { return it }
        }
        return null
    }

    /**
     * Name, description and photo of a piece may all have been put right; only a deleted item stays as it was. An item that
     * was recognized again can have a piece with another id: then it is the only one there is, and the outfit keeps the id
     * its rating belongs to. When nobody can say which piece it is now, it is still worn in the photo the item has now.
     */
    private fun WornGarment.asOfNow(garment: Garment?, taxonomy: TaxonomySnapshot): WornGarment {
        if (garment == null || partId == null) return this
        val parts = TryOnResolver.resolveParts(garment.tryOn, taxonomy.garmentTypesOf(garment.categoryIds), garment.tags)
        val part = parts.firstOrNull { it.id == partId } ?: parts.singleOrNull() ?: snapshot ?: return this
        val photo = garment.images.firstOrNull { it.id == part.imageId } ?: garment.photoOf(this) ?: garment.coverImage ?: return this
        // Where the piece is on a photo only counts for that photo
        return copy(snapshot = part.copy(id = partId!!, imageId = photo.id, bbox = part.bbox.takeIf { part.imageId == null || part.imageId == photo.id }), sourceFile = photo.fileName)
    }

    /** What one new picture will cost in dollars: like the last ones did, or else the price of the picture alone. Null when nobody knows. */
    val cost: Flow<Double?> = combine(usage.recentCost(AiFeature.TRY_ON), settings.settings, providers.providers) { last, s, _ ->
        last ?: providers.resolveFor(AiTask.TRY_ON)?.let { s.imagePreset(AiTask.TRY_ON).apply(it).outputCost(AiTask.TRY_ON) }
    }

    private companion object {
        const val TAG = "OutfitRechecker"
        const val SETTLE_MS = 8_000L

        /** Changing the tags of the whole wardrobe at once shouldn't cost hundreds of requests; the rest waits for a tap */
        const val MAX_BY_ITSELF = 20
    }
}
