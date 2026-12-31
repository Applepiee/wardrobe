package io.github.nix18.wardrobe.data.ai

import android.util.Log
import io.github.nix18.wardrobe.core.ai.AiFeature
import io.github.nix18.wardrobe.core.ai.AiPricing
import io.github.nix18.wardrobe.core.ai.ApiUsage
import io.github.nix18.wardrobe.core.ai.UsageSink
import io.github.nix18.wardrobe.data.db.AiUsageDao
import io.github.nix18.wardrobe.data.db.AiUsageEntity
import io.github.nix18.wardrobe.data.db.AiUsageTotal
import io.github.nix18.wardrobe.di.ApplicationScope
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.launch
import javax.inject.Inject
import javax.inject.Singleton

/** Keeps every answered AI request with its tokens and estimated cost. The price is fixed when the call is made. */
@Singleton
class AiUsageRepository @Inject constructor(
    private val dao: AiUsageDao,
    @param:ApplicationScope private val scope: CoroutineScope,
) : UsageSink {

    override fun record(usage: ApiUsage) {
        val row = AiUsageEntity(
            at = System.currentTimeMillis(),
            feature = usage.feature.name,
            provider = usage.provider,
            model = usage.model,
            inputTokens = usage.tokens?.inputTokens,
            cachedInputTokens = usage.tokens?.cachedInputTokens,
            imageInputTokens = usage.tokens?.imageInputTokens,
            outputTokens = usage.tokens?.outputTokens,
            images = usage.images,
            cost = AiPricing.cost(usage),
        )
        // Bookkeeping must never break the AI call itself
        scope.launch { runCatching { dao.insert(row) }.onFailure { Log.w("AiUsage", "Can't save the usage", it) } }
    }

    fun totals(from: Long): Flow<List<AiUsageTotal>> = dao.observeTotals(from)

    fun recent(limit: Int): Flow<List<AiUsageEntity>> = dao.observeRecent(limit)

    /** What a request of this kind cost lately, in dollars */
    fun recentCost(feature: AiFeature): Flow<Double?> = dao.observeRecentCost(feature.name)

    suspend fun clear() = dao.clear()
}
