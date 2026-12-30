package io.github.nix18.wardrobe.data.store

import io.github.nix18.wardrobe.core.model.Garment
import io.github.nix18.wardrobe.core.model.Ids
import io.github.nix18.wardrobe.core.model.Outfit
import io.github.nix18.wardrobe.data.db.StoreItem
import io.github.nix18.wardrobe.data.db.StoreItemDao
import io.github.nix18.wardrobe.data.image.ImageStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import javax.inject.Inject
import javax.inject.Singleton

/** Clothes the user saw in a store: photos, ideas and try-ons that have nothing to do with the wardrobe and the outfits yet */
@Singleton
class StoreRepository @Inject constructor(private val dao: StoreItemDao, private val images: ImageStore) {
    private val mutex = Mutex()

    val items: Flow<List<StoreItem>> = dao.observeAll()

    suspend fun get(id: String): StoreItem? = dao.get(id)

    suspend fun garments(ids: List<String>): List<Garment> = dao.getMany(ids).map { it.garment }

    suspend fun add(item: StoreItem) = mutex.withLock { dao.upsert(item) }

    /** Null when the item is gone */
    suspend fun update(id: String, change: (StoreItem) -> StoreItem): StoreItem? = mutex.withLock {
        dao.get(id)?.let(change)?.also { dao.upsert(it) }
    }

    /** False when the item is gone */
    suspend fun addTryOn(id: String, tryOn: Outfit): Boolean {
        val now = System.currentTimeMillis()
        return update(id) { it.copy(tryOns = listOf(tryOn.copy(id = Ids.newId(), createdAt = now, updatedAt = now)) + it.tryOns) } != null
    }

    suspend fun removeTryOn(id: String, tryOnId: String) {
        val gone = dao.get(id)?.tryOns?.firstOrNull { it.id == tryOnId } ?: return
        update(id) { item -> item.copy(tryOns = item.tryOns.filter { it.id != tryOnId }) }
        images.deleteWithThumbs(gone.imageFiles)
    }

    suspend fun remove(id: String) {
        val gone = take(id) ?: return
        images.deleteWithThumbs(gone.files)
    }

    /** Takes the item out and leaves its pictures alone, because they go somewhere else */
    suspend fun take(id: String): StoreItem? = mutex.withLock { dao.get(id)?.also { dao.delete(id) } }
}
