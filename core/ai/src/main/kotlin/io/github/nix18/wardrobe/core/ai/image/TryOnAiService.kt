package io.github.nix18.wardrobe.core.ai.image

import io.github.nix18.wardrobe.core.ai.AiException
import io.github.nix18.wardrobe.core.ai.AiFeature
import io.github.nix18.wardrobe.core.ai.AiLogger
import io.github.nix18.wardrobe.core.ai.ImagePayload
import io.github.nix18.wardrobe.core.ai.UsageSink
import io.github.nix18.wardrobe.core.ai.prompt.ScenePrompts
import io.github.nix18.wardrobe.core.ai.prompt.ImagePrompts
import io.github.nix18.wardrobe.core.ai.prompt.PromptResolver
import io.github.nix18.wardrobe.core.ai.prompt.TemplateRenderer
import io.github.nix18.wardrobe.core.model.AiProviderConfig
import io.github.nix18.wardrobe.core.model.AiTask
import io.github.nix18.wardrobe.core.model.ApiFormat
import io.github.nix18.wardrobe.core.model.BodyGender
import io.github.nix18.wardrobe.core.model.BodyProfile
import io.github.nix18.wardrobe.core.model.ModelLook
import okhttp3.OkHttpClient

/**
 * AI try-on, creating models and catalogue thumbnails: renders the prompt, orders the reference images and calls the image model.
 *
 * Only the front view is generated, with one call per try-on. The model's front view is the base and the head-and-shoulders
 * close-up the likeness reference, so a try-on is always one generation away from the model image.
 */
class TryOnAiService(
    private val httpClient: OkHttpClient,
    private val prompts: PromptResolver,
    private val logger: AiLogger = AiLogger.NONE,
    private val usage: UsageSink = UsageSink.NONE,
) {
    private fun client(config: AiProviderConfig, feature: AiFeature) = ImageGenClient(config, httpClient, logger, usage = usage, feature = feature)

    /** One garment reference image: a single item, or a collage of several in reading order */
    class GarmentReference(val image: ImagePayload, val items: List<ImagePrompts.GarmentInfo>, val sharedPhoto: Boolean = false)

    /** One image with a close-up of the fabric, or a collage of several in reading order */
    class CloseUpReference(val image: ImagePayload, val closeUps: List<ImagePrompts.CloseUpInfo>)

    data class TestResult(val image: GeneratedImage, val latencyMs: Long, val text: String?)

    /** Try-on pose: the original pose [photo] if there is one, else the rendered [skeleton], plus a [description] */
    class PoseInput(val skeleton: ImagePayload?, val description: String, val photo: ImagePayload? = null)

    class BackgroundInput(val image: ImagePayload, val description: String = "")

    /** The look for this try-on; [changed] means it was adjusted and differs from the model image */
    class LookInput(val look: ModelLook = ModelLook(), val gender: BodyGender = BodyGender.FEMALE, val changed: Boolean = false)

    /**
     * Generates the front-view try-on.
     * @param base the model's front view
     * @param garments the user's own garment photos, never catalogue thumbnails
     * @param pose null keeps the pose of the model image
     * @param identity the model's head-and-shoulders close-up, sent last
     * @param closeUps close-up photos of the fabric; [unsentCloseUps] are only described
     */
    suspend fun tryOn(
        config: AiProviderConfig,
        base: ImagePayload,
        garments: List<GarmentReference>,
        note: String = "",
        pose: PoseInput? = null,
        look: LookInput = LookInput(),
        identity: ImagePayload? = null,
        background: BackgroundInput? = null,
        quality: ImageQuality? = null,
        closeUps: List<CloseUpReference> = emptyList(),
        unsentCloseUps: List<ImagePrompts.CloseUpInfo> = emptyList(),
    ): GeneratedImage {
        if (garments.isEmpty()) throw AiException(AiException.Kind.CONFIG, "Choose at least one item")
        // A pose without an image or description means nothing, so treat it as the default
        val effectivePose = pose?.takeIf { it.photo != null || it.skeleton != null || it.description.isNotBlank() }
        val poseImage = effectivePose?.photo ?: effectivePose?.skeleton
        val images = listOf(base) + listOfNotNull(poseImage, background?.image) + garments.map { it.image } +
            closeUps.map { it.image } + listOfNotNull(identity)
        val limit = maxInputImages(config)
        if (images.size > limit) {
            throw AiException(AiException.Kind.UNSUPPORTED, "${images.size} reference images are too many: “${config.model}” accepts $limit")
        }
        val vars = ImagePrompts.forTryOn(
            garments = garments.map { ImagePrompts.GarmentImage(it.items, it.sharedPhoto) },
            note = note,
            pose = effectivePose?.let { ImagePrompts.PoseHint(hasImage = poseImage != null, description = it.description, photo = it.photo != null) },
            look = look.look,
            gender = look.gender,
            lookChanged = look.changed,
            identity = identity != null,
            scene = background?.description,
            closeUps = closeUps.map { it.closeUps },
            unsentCloseUps = unsentCloseUps,
        )
        logger.log("AI try-on${if (effectivePose != null) " with a pose" else ""} → ${config.name} / ${config.model}")
        // Without a chosen pose, an older customised template already says to keep the pose, so don't append the rule
        val text = prompt(config, AiTask.TRY_ON, vars, skipAppend = if (effectivePose == null) setOf(ImagePrompts.POSE_RULE) else emptySet())
        return client(config, AiFeature.TRY_ON).generate(ImageGenRequest(text, images, ImageAspect.PORTRAIT, quality)).first
    }

    /**
     * Turns a garment photo into a shop-style catalogue picture; only used to show the item, never for try-on.
     * [closeUps] show the fabric of the same item, one per image.
     */
    suspend fun catalogPhoto(
        config: AiProviderConfig,
        photo: ImagePayload,
        name: String,
        description: String = "",
        parts: List<String> = emptyList(),
        quality: ImageQuality? = null,
        closeUps: List<CloseUpReference> = emptyList(),
        fit: String? = null,
    ): GeneratedImage {
        logger.log("Catalog thumbnail → ${config.name} / ${config.model}")
        val text = prompt(config, AiTask.CATALOG, ImagePrompts.forCatalog(name, description, parts, closeUps.flatMap { it.closeUps }, fit))
        return client(config, AiFeature.THUMBNAIL)
            .generate(ImageGenRequest(text, listOf(photo) + closeUps.map { it.image }, ImageAspect.SQUARE, quality)).first
    }

    /** Makes an empty background from a photo when a background template is created */
    suspend fun extractBackground(config: AiProviderConfig, photo: ImagePayload, quality: ImageQuality? = null): GeneratedImage {
        logger.log("Empty background → ${config.name} / ${config.model}")
        return client(config, AiFeature.BACKGROUND).generate(ImageGenRequest(ScenePrompts.EXTRACT, listOf(photo), ImageAspect.PORTRAIT, quality)).first
    }

    /** Draws the model reference sheet (close-up and front view) from the measurements, appearance and look */
    suspend fun createSheet(config: AiProviderConfig, profile: BodyProfile, note: String = "", quality: ImageQuality? = null): GeneratedImage {
        logger.log("Model sheet → ${config.name} / ${config.model}")
        val text = prompt(config, AiTask.MODEL_CREATE, ImagePrompts.forModel(profile, note))
        return client(config, AiFeature.MODEL).generate(ImageGenRequest(text, aspect = ImageAspect.SHEET, quality = quality)).first
    }

    /** Turns a photo of the user into a model reference sheet */
    suspend fun cleanupSheet(config: AiProviderConfig, photo: ImagePayload, profile: BodyProfile, note: String = "", quality: ImageQuality? = null): GeneratedImage {
        logger.log("Model sheet from a photo → ${config.name} / ${config.model}")
        val text = prompt(config, AiTask.MODEL_CLEANUP, ImagePrompts.forModel(profile, note))
        return client(config, AiFeature.MODEL).generate(ImageGenRequest(text, listOf(photo), ImageAspect.SHEET, quality)).first
    }

    /** Generates one small image to check the setup (this costs one image) */
    suspend fun testConnection(config: AiProviderConfig, quality: ImageQuality? = null): TestResult {
        logger.log("Testing the image service → ${config.name} / ${config.model}")
        val result = client(config, AiFeature.TEST).generate(
            ImageGenRequest("A product photo of a plain white cotton T-shirt laid flat on a pure white background.", aspect = ImageAspect.SQUARE, quality = quality),
        )
        return TestResult(result.first, result.latencyMs, result.text)
    }

    /**
     * Renders the prompt of [task]. When a customised template lacks a variable the result depends on
     * ([ImagePrompts.appendIfMissing]), its value is added at the end, except those in [skipAppend].
     */
    fun prompt(config: AiProviderConfig, task: AiTask, variables: Map<String, String>, skipAppend: Set<String> = emptySet()): String {
        val template = prompts.resolve(config.effectiveFamily, task)
        val used = TemplateRenderer.placeholders(template.system) + TemplateRenderer.placeholders(template.user)
        val missing = ImagePrompts.appendIfMissing[task].orEmpty()
            .filter { it !in used && it !in skipAppend }
            .mapNotNull { variables[it]?.takeIf(String::isNotBlank) }
        return (listOf(ImagePrompts.render(template, variables)) + missing).joinToString("\n")
    }

    companion object {
        /**
         * Spreads [count] garments over at most [budget] reference images: one image each when they fit, otherwise the
         * first budget-1 get their own and the rest share a collage. Returns the garment indexes per image.
         */
        fun groupGarments(count: Int, budget: Int): List<List<Int>> {
            require(budget >= 1) { "budget must be >= 1" }
            if (count <= budget) return (0 until count).map { listOf(it) }
            val singles = budget - 1
            return (0 until singles).map { listOf(it) } + listOf((singles until count).toList())
        }

        /**
         * Most reference images per request, including the model image. Kept below the documented limits: 3 for Qwen Image
         * Edit, Wan and Gemini 2.5 Flash Image, 14 for Seedream 4.x and 16 for gpt-image. More garments become a collage.
         */
        fun maxInputImages(config: AiProviderConfig): Int {
            val model = config.model.lowercase()
            return when {
                model.contains("qwen-image") || Regex("(^|/)wan").containsMatchIn(model) -> 3
                model.contains("gemini") && (model.contains("2.0") || model.contains("2.5")) -> 3
                model.contains("seedream") || model.contains("seededit") -> 10
                config.apiFormat == ApiFormat.ARK_IMAGES || config.apiFormat == ApiFormat.OPENAI_IMAGES -> 10
                model.contains("gemini") -> 6
                else -> 4
            }
        }
    }
}
