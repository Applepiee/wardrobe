package io.github.nix18.wardrobe.data.repo

import io.github.nix18.wardrobe.core.ai.ClosetStylistItem
import io.github.nix18.wardrobe.core.ai.RatedLook
import io.github.nix18.wardrobe.core.model.OutfitRating
import io.github.nix18.wardrobe.data.db.OutfitRatingDao
import io.github.nix18.wardrobe.data.db.toDomain
import io.github.nix18.wardrobe.data.db.toEntity
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import javax.inject.Inject
import javax.inject.Singleton

/** Rating id ([OutfitRating.idOf]) to liked or not; combinations nobody rated are missing */
typealias Ratings = Map<String, Boolean>

fun Ratings.of(pieces: Collection<String>): Boolean? = this[OutfitRating.idOf(pieces)]

/**
 * Finds the pieces of an outfit in today's closet; all ids are [WornGarment.key][io.github.nix18.wardrobe.core.model.WornGarment.key]s.
 * Older outfits name the item or a type of clothing and not the piece, which is clear when the item is only one piece.
 */
class PieceFinder(ids: Collection<String>) {
    private val known = ids.toSet()
    private val byGarment = ids.groupBy { it.substringBefore('#') }

    /** Null when the piece is gone */
    fun find(key: String): String? = key.takeIf { it in known } ?: byGarment[key.substringBefore('#')]?.singleOrNull()

    /** Null when one of them is gone */
    fun findAll(keys: List<String>): List<String>? = keys.map { find(it) ?: return null }.distinct()
}

/** Thumbs up and down for combinations of clothes, and what they teach the stylist */
@Singleton
class OutfitRatingRepository @Inject constructor(
    private val dao: OutfitRatingDao,
    private val outfits: OutfitRepository,
) {
    private val mutex = Mutex()

    val ratings: Flow<Ratings> = dao.observeAll().map { list -> list.associate { it.id to it.liked } }.distinctUntilChanged()

    /** [liked] null takes the rating back */
    suspend fun rate(pieces: List<String>, liked: Boolean?, occasion: String = "") = mutex.withLock {
        val keys = pieces.distinct()
        if (keys.isEmpty()) return@withLock
        val now = System.currentTimeMillis()
        val old = dao.get(OutfitRating.idOf(keys))?.toDomain()
        val next = when {
            liked != null -> OutfitRating(
                id = OutfitRating.idOf(keys),
                pieces = keys,
                liked = liked,
                occasion = occasion.trim().ifEmpty { old?.occasion.orEmpty() },
                createdAt = old?.createdAt ?: now,
                updatedAt = now,
            )
            old == null || old.deletedAt != null -> return@withLock
            else -> old.copy(updatedAt = now, deletedAt = now)
        }
        dao.upsertAll(listOf(next.toEntity()))
    }

    /** The ratings in the form the stylist reads, the latest first; [items] is the closet it will choose from */
    suspend fun forStylist(items: List<ClosetStylistItem>): List<RatedLook> {
        val rated = dao.observeAll().first().ifEmpty { return emptyList() }
        // An outfit is described after it was made, often after it was rated
        val occasions = outfits.outfits.first().groupBy { OutfitRating.idOf(it.pieceKeys) }
            .mapValues { (_, same) -> same.flatMap { it.tags?.occasionLabels.orEmpty() } }
        val finder = PieceFinder(items.map { it.id })
        return rated.map { r ->
            RatedLook(
                garmentIds = r.pieces.map { finder.find(it) ?: it }.distinct(),
                liked = r.liked,
                occasion = (listOf(r.occasion) + occasions[r.id].orEmpty()).filter { it.isNotBlank() }.distinctBy { it.lowercase() }.joinToString(", "),
            )
        }
    }
}
