package io.github.nix18.wardrobe.core.domain

import io.github.nix18.wardrobe.core.model.BodyGender
import io.github.nix18.wardrobe.core.model.BodyProfile

/**
 * 预置模特：身材数据 + 外貌描述。用户选用后由图像模型生成正面、侧面、背面形象，
 * 不随应用分发真人照片（避免肖像权问题），也方便按自己的服务重新生成。
 */
object ModelPresets {

    data class Preset(
        val id: String,
        val name: String,
        val gender: BodyGender,
        val heightCm: Float,
        val weightKg: Float,
        val appearance: String,
    )

    val all: List<Preset> = listOf(
        Preset("female-fresh", "Fresh look · 160 cm", BodyGender.FEMALE, 160f, 50f, "East Asian woman around 22, with straight shoulder-length black hair and delicate features"),
        Preset("female-tall", "Tall woman · 170 cm", BodyGender.FEMALE, 170f, 55f, "East Asian woman around 26, with long black hair in a low ponytail and a polished look"),
        Preset("female-curvy", "Curvy woman · 162 cm", BodyGender.FEMALE, 162f, 66f, "East Asian woman around 28, with shoulder-length chestnut curls and a friendly face"),
        Preset("male-standard", "Standard build · 175 cm", BodyGender.MALE, 175f, 68f, "East Asian man around 25, with short black hair and clean-cut features"),
        Preset("male-athletic", "Athletic man · 182 cm", BodyGender.MALE, 182f, 80f, "East Asian man around 28, with closely cropped black hair, broad shoulders and an athletic build"),
        Preset("male-relaxed", "Stocky man · 172 cm", BodyGender.MALE, 172f, 82f, "East Asian man around 30, with short black hair, thin-framed glasses and an easygoing look"),
    )

    /** 按预置创建模特（尺寸由身高体重推算，尚无形象图） */
    fun toProfile(preset: Preset): BodyProfile {
        val m = BodyEstimator.recommend(preset.gender, preset.heightCm, preset.weightKg).measurements
        return BodyProfile(
            id = "",
            name = preset.name,
            gender = preset.gender,
            heightCm = m.heightCm,
            weightKg = m.weightKg,
            bustCm = m.bustCm,
            waistCm = m.waistCm,
            hipCm = m.hipCm,
            shoulderCm = m.shoulderCm,
            inseamCm = m.inseamCm,
            appearance = preset.appearance,
            createdAt = 0,
            updatedAt = 0,
        )
    }
}
