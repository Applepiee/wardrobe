package io.github.nix18.wardrobe.core.ai.prompt

import io.github.nix18.wardrobe.core.model.BodyGender
import io.github.nix18.wardrobe.core.model.Expression
import io.github.nix18.wardrobe.core.model.Makeup
import io.github.nix18.wardrobe.core.model.ModelLook
import io.github.nix18.wardrobe.core.model.PhotoStyle
import io.github.nix18.wardrobe.core.model.Retouch

/**
 * Prompt fragments for the model's look (makeup, retouching, expression, photo style), shared by creating a model and trying on.
 *
 * Lessons from testing, worth keeping when editing:
 * - describe concrete light positions so the face keeps soft shadows and depth;
 * - avoid "beautiful" or "flawless", which push faces towards a plastic average, and avoid "glowing", which adds oily shine;
 * - keep expressions small, and never mention a window as the light source, or window bars appear on the backdrop;
 * - limit colour tone, soft focus and retouching to skin, face and hair, otherwise clothes and backdrop are tinted too.
 */
object LookPrompts {

    /** Lighting and colour tone for the photo style, or following the chosen [scene] */
    fun lighting(style: PhotoStyle, scene: Boolean = false): String =
        if (!scene) {
            styleLighting(style) + " $SCOPE"
        } else {
            "Lighting: match the scene reference's light direction and colour temperature, with soft neutral fill on the face and small diffused highlights. " +
                "Skin, face and hair may receive the selected retouch; clothing keeps its true colours and texture, and the scene is not recoloured or softened."
        }

    private const val SCOPE = "The colour tone, softening and retouching apply only to the skin, face and hair. " +
        "The clothing keeps its true colours, brightness and fabric texture (exactly as in any garment references) with no tint, haze or soft focus, " +
        "and the backdrop stays a plain, evenly lit, neutral light grey with no colour cast, no haze and no soft focus."

    private fun styleLighting(style: PhotoStyle): String = when (style) {
        PhotoStyle.DREAMY -> "Lighting: soft, dreamy beauty-portrait lighting. A large diffused light from the front and slightly above (butterfly light) " +
            "with soft fill from below. The face is bright and low in contrast, with a gentle soft focus, warm peach-pink skin tones " +
            "and only light, soft shading under the cheekbones and jaw; large, clear catchlights in the eyes."
        PhotoStyle.CATALOG -> "Lighting: soft studio portrait lighting. A large softbox key light from the front-left at about 45°, slightly above eye level, " +
            "soft fill from the right and a gentle hair light. The face is bright with soft, natural modelling: gentle shadows under the cheekbones, " +
            "beside the nose and under the jaw give it depth, and highlights on the skin stay small and diffused. " +
            "Clear catchlights in both eyes; clean, true-to-life colours."
        PhotoStyle.EDITORIAL -> "Lighting: fashion editorial lighting. A soft key light from the side at about 60°, a little higher than the face, " +
            "with deeper but soft shadows that sculpt the cheekbones and jawline, a subtle rim light separating the hair from the background, " +
            "clear catchlights in the eyes, rich contrast and refined, slightly cool skin tones."
        PhotoStyle.FRESH -> "Lighting: bright, airy, diffused daylight from the side. Soft, low-contrast shading with lifted shadows that still " +
            "show the shape of the face, catchlights in the eyes; clear, soft skin tones with a gentle film-like finish."
        PhotoStyle.KOREAN -> "Lighting: soft beauty lighting. A key light above and in front of the face with a reflector below (clamshell), " +
            "soft, diffused highlights on the upper cheekbones, gentle shading along the jaw, catchlights in the eyes, " +
            "and a light soft focus with warm pink-peach tones on the skin."
    }

    /** Lens and image quality */
    const val CAMERA = "a photorealistic fashion lookbook photo taken at eye level with an 85mm portrait-lens look (no wide-angle distortion), the face in sharp focus, clear natural detail"

    /** Makeup, skin, expression and the user's own details */
    fun look(look: ModelLook, gender: BodyGender): String =
        listOf(makeup(look.makeup, gender), skin(look.retouch), expression(look.expression)).joinToString("; ", postfix = ".") + details(look)

    /** They come from the user, so they win over the presets above; clothes always come from the garment references */
    private fun details(look: ModelLook): String {
        val texts = look.details.map { it.text }.filter { it.isNotEmpty() }
        if (texts.isEmpty()) return ""
        return " The person also has these features; where they differ from the description above, these count: " +
            texts.joinToString("; ") + ". They are about the person only and never change the clothing."
    }

    private fun makeup(makeup: Makeup, gender: BodyGender): String {
        val female = gender != BodyGender.MALE
        return when (makeup) {
            Makeup.SWEET -> if (female) {
                "Makeup: sweet portrait makeup with soft straight brows, a smooth matte porcelain base, rosy pink blush across the cheeks " +
                    "and on the tip of the nose, a subtle aegyo-sal under the eyes, long curled lashes and soft eyeliner that make the eyes look " +
                    "large and bright, and pink gradient lips with a soft sheen"
            } else {
                "Grooming: soft, youthful grooming with clear even skin, a light natural flush on the cheeks, soft straight brows and lightly tinted lips"
            }
            Makeup.BARE -> "Makeup: a bare-faced look with no visible makeup, natural brows and lips"
            Makeup.NATURAL -> if (female) "Makeup: natural light makeup, soft brows, a light matte base, a touch of blush and nude-pink lips" else "Grooming: tidy natural brows, clean skin, no visible makeup"
            Makeup.REFINED -> if (female) "Makeup: polished makeup with a smooth matte base, defined brows, soft brown eyeshadow, fine eyeliner, curled lashes, softly sculpted cheeks and rosy lips" else "Grooming: neatly defined brows and an even skin tone with subtle grooming makeup"
            Makeup.GLOW -> if (female) "Makeup: Korean fresh makeup with a sheer, even base and a soft satin sheen only on the upper cheekbones, straight soft brows, peach-pink blush and softly tinted gradient lips" else "Grooming: Korean-style grooming with clear, even skin, straight soft brows and lightly tinted lips"
            Makeup.SOFT -> if (female) "Makeup: Japanese soft makeup with a soft matte base, rosy blush high on the cheeks just under the eyes, warm brown eyeshadow, soft lashes and coral lips" else "Grooming: soft natural grooming with a healthy flush on the cheeks"
        }
    }

    private fun skin(retouch: Retouch): String = when (retouch) {
        Retouch.NONE -> "skin: natural texture with fine pores and subtle variation in tone, clean and unretouched with a natural matte finish"
        Retouch.LIGHT -> "skin: retouched and smoothed, even-toned and refined with pores barely visible, " +
            "a soft matte finish with minimal shine, like a polished catalogue photo"
        Retouch.STRONG -> "skin: high-end beauty retouch, porcelain-smooth and even with pores invisible, " +
            "a velvety powdered matte finish with minimal shine and a soft-focus look, delicate refined features, like a retouched beauty campaign portrait"
    }

    private fun expression(expression: Expression): String = when (expression) {
        Expression.RELAXED -> "expression: relaxed and natural with a light, gentle closed-mouth smile, facial muscles at ease, lively eyes"
        Expression.SMILE -> "expression: a warm, natural smile with closed lips, the corners of the mouth clearly raised, " +
            "the eyes open and softly smiling"
        Expression.SWEET -> "expression: a sweet, cheerful smile with the lips closed or slightly apart, the cheeks a little lifted, " +
            "the eyes open, bright and gently smiling"
        Expression.COOL -> "expression: calm and composed, lips relaxed and closed, a soft, steady gaze, quietly elegant"
        Expression.PLAYFUL -> "expression: lightly playful and cute, a small pout or a lopsided closed-lip smile, the head tilted very slightly"
    }
}
