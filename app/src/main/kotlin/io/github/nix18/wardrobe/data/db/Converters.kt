package io.github.nix18.wardrobe.data.db

import androidx.room.TypeConverter
import io.github.nix18.wardrobe.core.ai.AiOutfitProposal
import io.github.nix18.wardrobe.core.model.ColorAdjust
import io.github.nix18.wardrobe.core.model.Garment
import io.github.nix18.wardrobe.core.model.GarmentTags
import io.github.nix18.wardrobe.core.model.Outfit
import io.github.nix18.wardrobe.core.model.OutfitTags
import io.github.nix18.wardrobe.core.model.GarmentType
import io.github.nix18.wardrobe.core.model.LegacyChinese
import io.github.nix18.wardrobe.core.model.ModelLook
import io.github.nix18.wardrobe.core.model.TryOnSpec
import io.github.nix18.wardrobe.core.model.WornGarment
import io.github.nix18.wardrobe.data.AppJson
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer

/** 复杂字段与 JSON 文本之间的转换；解析失败时回退为默认值，避免单条脏数据导致崩溃 */
class Converters {

    private val stringList = ListSerializer(String.serializer())
    private val stringMap = MapSerializer(String.serializer(), String.serializer())
    private val stringListMap = MapSerializer(String.serializer(), ListSerializer(String.serializer()))

    @TypeConverter
    fun fromStringList(value: List<String>): String = AppJson.encodeToString(stringList, value)

    @TypeConverter
    fun toStringList(value: String): List<String> =
        runCatching { AppJson.decodeFromString(stringList, value) }.getOrDefault(emptyList())

    @TypeConverter
    fun fromStringMap(value: Map<String, String>): String = AppJson.encodeToString(stringMap, value)

    @TypeConverter
    fun toStringMap(value: String): Map<String, String> =
        runCatching { AppJson.decodeFromString(stringMap, value) }.getOrDefault(emptyMap())

    @TypeConverter
    fun fromGarmentParts(value: Map<String, List<GarmentType>>): String =
        AppJson.encodeToString(stringListMap, value.mapValues { (_, types) -> types.map { it.name } })

    /** 不认识的试穿类别（新版本加的）跳过 */
    @TypeConverter
    fun toGarmentParts(value: String): Map<String, List<GarmentType>> =
        runCatching { AppJson.decodeFromString(stringListMap, value) }.getOrDefault(emptyMap())
            .mapValues { (_, names) -> names.mapNotNull { name -> GarmentType.entries.firstOrNull { it.name == name } } }
            .filterValues { it.isNotEmpty() }

    @TypeConverter
    fun fromGarmentSelection(value: List<WornGarment>): String =
        AppJson.encodeToString(ListSerializer(WornGarment.serializer()), value)

    @TypeConverter
    fun toGarmentSelection(value: String): List<WornGarment> =
        runCatching { AppJson.decodeFromString(ListSerializer(WornGarment.serializer()), value) }.getOrDefault(emptyList())

    @TypeConverter
    fun fromGarment(value: Garment): String = AppJson.encodeToString(Garment.serializer(), value)

    @TypeConverter
    fun toGarment(value: String): Garment =
        runCatching { AppJson.decodeFromString(Garment.serializer(), value) }.getOrDefault(Garment("", createdAt = 0, updatedAt = 0))

    @TypeConverter
    fun fromLooks(value: List<AiOutfitProposal>): String = AppJson.encodeToString(ListSerializer(AiOutfitProposal.serializer()), value)

    @TypeConverter
    fun toLooks(value: String): List<AiOutfitProposal> =
        runCatching { AppJson.decodeFromString(ListSerializer(AiOutfitProposal.serializer()), value) }.getOrDefault(emptyList())

    @TypeConverter
    fun fromOutfits(value: List<Outfit>): String = AppJson.encodeToString(ListSerializer(Outfit.serializer()), value)

    @TypeConverter
    fun toOutfits(value: String): List<Outfit> =
        runCatching { AppJson.decodeFromString(ListSerializer(Outfit.serializer()), value) }.getOrDefault(emptyList())

    @TypeConverter
    fun fromTags(value: GarmentTags): String = AppJson.encodeToString(GarmentTags.serializer(), value)

    @TypeConverter
    fun toTags(value: String): GarmentTags =
        runCatching { LegacyChinese.tags(AppJson.decodeFromString(GarmentTags.serializer(), value)) }.getOrDefault(GarmentTags())

    @TypeConverter
    fun fromOutfitTags(value: OutfitTags?): String? = value?.let { AppJson.encodeToString(OutfitTags.serializer(), it) }

    @TypeConverter
    fun toOutfitTags(value: String?): OutfitTags? =
        value?.let { runCatching { AppJson.decodeFromString(OutfitTags.serializer(), it) }.getOrNull() }

    @TypeConverter
    fun fromColorAdjust(value: ColorAdjust?): String? = value?.let { AppJson.encodeToString(ColorAdjust.serializer(), it) }

    @TypeConverter
    fun toColorAdjust(value: String?): ColorAdjust? =
        value?.let { runCatching { AppJson.decodeFromString(ColorAdjust.serializer(), it) }.getOrNull() }

    @TypeConverter
    fun fromLook(value: ModelLook): String = AppJson.encodeToString(ModelLook.serializer(), value)

    /** 不认识的取值（新版本加的选项）按默认值处理 */
    @TypeConverter
    fun toLook(value: String): ModelLook =
        runCatching { AppJson.decodeFromString(ModelLook.serializer(), value) }.getOrDefault(ModelLook())

    @TypeConverter
    fun fromTryOn(value: TryOnSpec): String = AppJson.encodeToString(TryOnSpec.serializer(), value)

    @TypeConverter
    fun toTryOn(value: String): TryOnSpec =
        runCatching { LegacyChinese.tryOn(AppJson.decodeFromString(TryOnSpec.serializer(), value)) }.getOrDefault(TryOnSpec())
}
