package io.github.nix18.wardrobe.data.db

import androidx.room.Database
import androidx.room.RoomDatabase
import androidx.room.TypeConverters

/**
 * 应用数据库。修改表结构时：
 * 1. 提升 [version]；
 * 2. 在 [Migrations] 中手写 Migration（或在 `autoMigrations` 中添加 AutoMigration）；
 * 3. 构建后 `app/schemas/` 会生成新版本的 schema JSON，请一并提交，便于校验迁移。
 */
@Database(
    entities = [
        GarmentEntity::class,
        GarmentImageEntity::class,
        TaxonomyEntity::class,
        BodyProfileEntity::class,
        OutfitEntity::class,
        AiProviderEntity::class,
        PromptOverrideEntity::class,
        GarmentVectorEntity::class,
        PoseTemplateEntity::class,
        BackgroundEntity::class,
        AiUsageEntity::class,
        OutfitRatingEntity::class,
        OutfitUpgrade::class,
        StoreItem::class,
    ],
    version = 16,
    exportSchema = true,
)
@TypeConverters(Converters::class)
abstract class AppDatabase : RoomDatabase() {
    abstract fun garmentDao(): GarmentDao
    abstract fun taxonomyDao(): TaxonomyDao
    abstract fun bodyProfileDao(): BodyProfileDao
    abstract fun outfitDao(): OutfitDao
    abstract fun aiProviderDao(): AiProviderDao
    abstract fun promptOverrideDao(): PromptOverrideDao
    abstract fun vectorDao(): VectorDao
    abstract fun syncStampDao(): SyncStampDao
    abstract fun poseTemplateDao(): PoseTemplateDao
    abstract fun backgroundDao(): BackgroundDao
    abstract fun imageReferenceDao(): ImageReferenceDao
    abstract fun aiUsageDao(): AiUsageDao
    abstract fun outfitRatingDao(): OutfitRatingDao
    abstract fun outfitUpgradeDao(): OutfitUpgradeDao
    abstract fun storeItemDao(): StoreItemDao

    companion object {
        const val NAME = "wardrobe.db"
    }
}
