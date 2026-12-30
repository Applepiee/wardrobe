package io.github.nix18.wardrobe.data.ai

import android.util.Log
import io.github.nix18.wardrobe.core.ai.SavedLook
import io.github.nix18.wardrobe.core.model.AnalysisStatus
import io.github.nix18.wardrobe.core.model.GarmentSummary
import io.github.nix18.wardrobe.data.db.OutfitUpgrade
import io.github.nix18.wardrobe.data.db.OutfitUpgradeDao
import io.github.nix18.wardrobe.data.repo.GarmentRepository
import io.github.nix18.wardrobe.data.repo.OutfitRatingRepository
import io.github.nix18.wardrobe.data.repo.OutfitRepository
import io.github.nix18.wardrobe.data.repo.PieceFinder
import io.github.nix18.wardrobe.data.repo.TaxonomyRepository
import io.github.nix18.wardrobe.data.repo.of
import io.github.nix18.wardrobe.data.settings.SettingsRepository
import io.github.nix18.wardrobe.data.settings.UpgradeCheck
import io.github.nix18.wardrobe.di.ApplicationScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Compares clothes that were just added with the outfits the user has and remembers which of them get better.
 * One text request for everything that was added together; pictures are only made when the user asks for them.
 */
@Singleton
class OutfitUpgrader @Inject constructor(
    @param:ApplicationScope private val scope: CoroutineScope,
    private val ai: AiService,
    private val garments: GarmentRepository,
    private val outfits: OutfitRepository,
    private val taxonomy: TaxonomyRepository,
    private val settings: SettingsRepository,
    private val ratings: OutfitRatingRepository,
    private val dao: OutfitUpgradeDao,
) {
    private var notBefore = 0L

    /** Better versions that can still be tried on, by the id of the outfit they are based on */
    val upgrades: Flow<Map<String, OutfitUpgrade>> = split().map { (open, _) -> open.associateBy { it.outfitId } }

    /** Those that are of use, and those that aren't anymore: the new version exists by now, or something it needs is gone */
    private fun split(): Flow<Pair<List<OutfitUpgrade>, List<OutfitUpgrade>>> = combine(dao.observeAll(), outfits.outfits, garments.summaries) { all, saved, owned ->
        val ids = saved.mapTo(HashSet()) { it.id }
        val garmentIds = owned.mapTo(HashSet()) { it.id }
        val worn = saved.mapTo(HashSet()) { it.pieceKeys.toSet() }
        all.partition { u -> u.outfitId in ids && u.pieces.toSet() !in worn && u.pieces.all { it.substringBefore('#') in garmentIds } }
    }

    @OptIn(FlowPreview::class)
    fun start() {
        scope.launch {
            split().collect { (_, stale) -> if (stale.isNotEmpty()) dao.delete(stale.map { it.outfitId }) }
        }
        scope.launch {
            // Items come in one by one and change a few times while they are recognized
            garments.summaries.debounce(SETTLE_MS).conflate().collect { all ->
                try {
                    check(all)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Log.w(TAG, "comparing new clothes with the outfits failed", e)
                    notBefore = System.currentTimeMillis() + RETRY_MS
                }
            }
        }
    }

    fun dismiss(outfitId: String) {
        scope.launch { dao.delete(listOf(outfitId)) }
    }

    internal suspend fun check(all: List<GarmentSummary>) {
        // What is in the wardrobe before the first check isn't new
        val before = settings.upgradeCheck()
        if (before == null) {
            settings.saveUpgradeCheck(UpgradeCheck(System.currentTimeMillis()))
            return
        }
        val unseen = all.filter { it.createdAt > before.since && it.id !in before.done }
        if (unseen.any { it.aiStatus == AnalysisStatus.PENDING || it.aiStatus == AnalysisStatus.RUNNING }) return
        val fresh = unseen.filter { it.aiStatus != AnalysisStatus.FAILED }
        if (fresh.isEmpty() || System.currentTimeMillis() < notBefore) return
        if (!settings.current().autoAnalyze || !ai.isConfigured()) return
        compare(fresh.mapTo(HashSet()) { it.id })

        val done = before.done + fresh.map { it.id }
        val open = unseen.filter { it.id !in done }
        val since = open.minOfOrNull { it.createdAt - 1 } ?: maxOf(before.since, all.maxOf { it.createdAt })
        settings.saveUpgradeCheck(UpgradeCheck(since, all.filter { it.createdAt > since && it.id in done }.map { it.id }))
    }

    private suspend fun compare(newGarments: Set<String>) {
        val items = garments.getAll().toStylistItems(taxonomy.current())
        val added = items.map { it.id }.filter { it.substringBefore('#') in newGarments }
        val finder = PieceFinder(items.map { it.id })
        val rated = ratings.ratings.first()
        val looks = outfits.outfits.first().mapNotNull { outfit ->
            val pieces = finder.findAll(outfit.pieceKeys)?.takeIf { it.isNotEmpty() && it.none(added::contains) } ?: return@mapNotNull null
            val liked = rated.of(outfit.pieceKeys)
            // Nothing is built on what the user doesn't like
            if (liked == false) null else SavedLook(outfit.id, pieces, liked == true, outfit.tags?.occasionLabels.orEmpty().joinToString(", "))
        }.distinctBy { it.garmentIds.toSet() }.sortedByDescending { it.liked }
        if (added.isEmpty() || looks.isEmpty()) return
        val now = System.currentTimeMillis()
        val found = ai.improveOutfits(items, added, looks, ratings.forStylist(items))
        dao.upsertAll(found.map { OutfitUpgrade(it.outfitId, it.garmentIds, it.added, it.reason, now) })
    }

    private companion object {
        const val TAG = "OutfitUpgrader"
        const val SETTLE_MS = 5_000L
        const val RETRY_MS = 10 * 60_000L
    }
}
