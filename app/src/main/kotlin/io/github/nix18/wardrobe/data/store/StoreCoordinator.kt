package io.github.nix18.wardrobe.data.store

import android.net.Uri
import android.util.Log
import io.github.nix18.wardrobe.core.ai.Time
import io.github.nix18.wardrobe.core.ai.suits
import io.github.nix18.wardrobe.core.domain.GarmentClassification
import io.github.nix18.wardrobe.core.model.Garment
import io.github.nix18.wardrobe.core.model.GarmentImage
import io.github.nix18.wardrobe.core.model.Ids
import io.github.nix18.wardrobe.data.ai.AiService
import io.github.nix18.wardrobe.data.ai.CloseUpReader
import io.github.nix18.wardrobe.data.ai.OutfitTagger
import io.github.nix18.wardrobe.data.ai.toStylistItems
import io.github.nix18.wardrobe.data.catalog.CatalogGenerator
import io.github.nix18.wardrobe.data.db.StoreItem
import io.github.nix18.wardrobe.data.image.ImageStore
import io.github.nix18.wardrobe.data.image.importErrorMessage
import io.github.nix18.wardrobe.data.repo.AnalysisMerger
import io.github.nix18.wardrobe.data.repo.GarmentDraft
import io.github.nix18.wardrobe.data.repo.GarmentRepository
import io.github.nix18.wardrobe.data.repo.OutfitRatingRepository
import io.github.nix18.wardrobe.data.repo.OutfitRepository
import io.github.nix18.wardrobe.data.repo.TaxonomyRepository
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

enum class StoreStep { READING, MATCHING }

data class StoreWork(val running: Map<String, StoreStep> = emptyMap(), val failed: Map<String, String> = emptyMap())

/**
 * What goes with something in a store: the AI recognizes the photo like that of any new item and then makes looks around
 * it with the clothes in the wardrobe. Runs in the app scope, so leaving the page doesn't waste a request that is paid for.
 */
@Singleton
class StoreCoordinator @Inject constructor(
    @param:ApplicationScope private val scope: CoroutineScope,
    private val ai: AiService,
    private val store: StoreRepository,
    private val garments: GarmentRepository,
    private val taxonomy: TaxonomyRepository,
    private val images: ImageStore,
    private val closeUps: CloseUpReader,
    private val ratings: OutfitRatingRepository,
    private val outfits: OutfitRepository,
    private val tagger: OutfitTagger,
    private val catalog: CatalogGenerator,
    private val weather: WeatherRepository,
) {
    private val _work = MutableStateFlow(StoreWork())
    val work: StateFlow<StoreWork> = _work.asStateFlow()

    /** Saves the photos, the first one shows the whole piece, and starts on the ideas; returns the id of the new item */
    suspend fun add(photos: List<Uri>): String {
        val now = System.currentTimeMillis()
        val id = Ids.newId()
        val pictures = photos.map { images.import(it) }.mapIndexed { i, photo ->
            GarmentImage(photo.id, id, photo.fileName, photo.thumbName, photo.width, photo.height, i, photo.signature, createdAt = now, updatedAt = now)
        }
        store.add(StoreItem(id, Garment(id, images = pictures, createdAt = now, updatedAt = now), null, emptyList(), emptyList(), now))
        suggest(id)
        return id
    }

    /** Recognizes the photo when that is still open, then adds looks behind those that are there */
    fun suggest(id: String) {
        if (id in _work.value.running) return
        _work.update { StoreWork(it.running + (id to StoreStep.READING), it.failed - id) }
        scope.launch {
            try {
                val item = store.get(id) ?: return@launch
                val known = if (item.piece == null) read(item) ?: return@launch else item
                _work.update { it.copy(running = it.running + (id to StoreStep.MATCHING)) }
                match(known)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "looking at a store item failed", e)
                _work.update { it.copy(failed = it.failed + (id to e.toUserMessage())) }
            } finally {
                _work.update { it.copy(running = it.running - id) }
            }
        }
    }

    private suspend fun read(item: StoreItem): StoreItem? {
        val cover = item.garment.coverImage ?: error("The photo is gone")
        val snapshot = taxonomy.current()
        val draft = AnalysisMerger.apply(GarmentDraft.from(item.garment), ai.analyzeFile(cover.fileName), snapshot, overwrite = true, sourceImageId = cover.id)
        val pictures = item.garment.images.map { photo ->
            val seen = if (photo.id == cover.id) null else closeUps.look(cover.fileName, photo.fileName, draft.name)
            if (seen == null) photo else photo.copy(closeUp = seen.closeUp, texture = if (seen.closeUp) seen.texture else "")
        }
        val garment = GarmentClassification.normalize(
            item.garment.copy(
                name = draft.name, categoryIds = draft.categoryIds, styleIds = draft.styleIds, tags = draft.tags.normalized(), tryOn = draft.tryOn,
                images = pictures, aiStatus = draft.aiStatus, analyzedBy = draft.analyzedBy, analyzedAt = draft.analyzedAt, updatedAt = System.currentTimeMillis(),
            ),
            snapshot.catalog,
        )
        val piece = listOf(garment).toStylistItems(snapshot).firstOrNull()?.id ?: error("There is no clothing in this photo that can be worn")
        // A photo may have been added while the AI was looking
        val looked = garment.images.associateBy { it.id }
        return store.update(item.id) { now -> now.copy(garment = garment.copy(images = now.garment.images.map { looked[it.id] ?: it }), piece = piece) }
    }

    private suspend fun match(item: StoreItem) {
        val snapshot = taxonomy.current()
        // Other clothes in the photo aren't for sale to the stylist: only the chosen piece takes part
        val piece = listOf(item.garment).toStylistItems(snapshot).filter { it.id == item.piece }
        val owned = garments.getAll().toStylistItems(snapshot)
        if (owned.isEmpty()) error("Your wardrobe is still empty. Add some of your clothes first")
        // Something for the summer is often bought in winter: then the looks are for the summer too
        val now = weather.today.value.season
        val season = now.andNext().firstOrNull { s -> piece.all { it.suits(setOf(s)) } } ?: now
        val looks = ai.recommendOutfits(
            items = piece + owned,
            wish = "Show how the pinned piece, which is still in a store, goes with the clothes the user already has",
            pinnedIds = piece.map { it.id },
            seen = item.looks.map { it.garmentIds },
            rated = ratings.forStylist(owned),
            count = LOOKS,
            time = Time(setOf(season)),
        ).filter { it.garmentIds.size > 1 }
        if (looks.isEmpty()) error(if (item.looks.isEmpty()) "The AI found nothing in your wardrobe that goes with this" else "The AI found nothing else that goes with this")
        store.update(item.id) { if (it.piece == item.piece) it.copy(looks = it.looks + looks) else it }
    }

    /** More photos of the same thing, usually the fabric from close by */
    fun addPhotos(id: String, photos: List<Uri>) {
        scope.launch {
            val added = try {
                photos.map { images.import(it) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "adding a photo to a store item failed", e)
                _work.update { it.copy(failed = it.failed + (id to e.importErrorMessage())) }
                return@launch
            }
            val item = store.get(id) ?: return@launch images.deleteWithThumbs(added.map { it.fileName })
            val cover = item.garment.coverImage
            val pictures = added.map { photo ->
                val now = System.currentTimeMillis()
                val seen = if (cover != null && ai.isConfigured()) closeUps.look(cover.fileName, photo.fileName, item.garment.name) else null
                GarmentImage(
                    photo.id, id, photo.fileName, photo.thumbName, photo.width, photo.height, signature = photo.signature,
                    closeUp = seen?.closeUp, texture = seen?.takeIf { it.closeUp }?.texture.orEmpty(), createdAt = now, updatedAt = now,
                )
            }
            store.update(id) { now ->
                val all = now.garment.images + pictures
                now.copy(garment = now.garment.copy(images = all.mapIndexed { i, photo -> photo.copy(sortOrder = i) }))
            } ?: images.deleteWithThumbs(added.map { it.fileName })
        }
    }

    /** Another piece of a photo with several, such as the trousers of a mannequin; its looks are made right away */
    fun choose(id: String, piece: String) {
        if (id in _work.value.running) return
        scope.launch {
            val before = store.get(id) ?: return@launch
            if (before.piece == piece) return@launch
            store.update(id) { it.copy(piece = piece, looks = emptyList()) }
            suggest(id)
        }
    }

    fun remove(id: String) {
        scope.launch { store.remove(id) }
    }

    fun removeTryOn(id: String, tryOnId: String) {
        scope.launch { store.removeTryOn(id, tryOnId) }
    }

    /** It was bought: the item goes to the wardrobe and its try-ons to the outfits. Returns the id in the wardrobe, which is the same. */
    suspend fun bought(id: String): String? {
        val item = store.get(id) ?: return null
        // First saved there and then taken out here, so that nothing is lost in between. It counts as added now, not when it was seen.
        garments.save(GarmentDraft.from(item.garment).copy(createdAt = null))
        item.tryOns.forEach { outfits.save(it) }
        store.take(id)
        item.tryOns.forEach { tagger.onOutfitReady(it.id) }
        catalog.onItemReady(id)
        return id
    }

    private companion object {
        const val TAG = "StoreCoordinator"
        const val LOOKS = 4
    }
}
