package io.github.nix18.wardrobe.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface AiUsageDao {
    @Insert
    suspend fun insert(usage: AiUsageEntity)

    @Query(
        """
        SELECT feature, COUNT(*) AS calls, SUM(images) AS images,
            SUM(COALESCE(inputTokens, 0) + COALESCE(outputTokens, 0)) AS tokens,
            COALESCE(SUM(cost), 0) AS cost, SUM(cost IS NULL) AS unpriced
        FROM ai_usage WHERE at >= :from GROUP BY feature ORDER BY cost DESC, calls DESC
        """,
    )
    fun observeTotals(from: Long): Flow<List<AiUsageTotal>>

    @Query("SELECT * FROM ai_usage ORDER BY at DESC, id DESC LIMIT :limit")
    fun observeRecent(limit: Int): Flow<List<AiUsageEntity>>

    /** The average of the last few, null when there were none with a known price */
    @Query("SELECT AVG(cost) FROM (SELECT cost FROM ai_usage WHERE feature = :feature AND cost IS NOT NULL ORDER BY at DESC, id DESC LIMIT 5)")
    fun observeRecentCost(feature: String): Flow<Double?>

    @Query("DELETE FROM ai_usage")
    suspend fun clear()
}
