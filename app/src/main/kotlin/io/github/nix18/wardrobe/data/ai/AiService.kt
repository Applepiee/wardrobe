package io.github.nix18.wardrobe.data.ai

import io.github.nix18.wardrobe.core.ai.OutfitImprovement
import io.github.nix18.wardrobe.core.ai.OutfitInspirationStylist
import io.github.nix18.wardrobe.core.ai.OutfitPiece
import io.github.nix18.wardrobe.core.ai.RatedLook
import io.github.nix18.wardrobe.core.ai.SavedLook
import io.github.nix18.wardrobe.core.ai.StylistBrief
import io.github.nix18.wardrobe.core.ai.Time
import io.github.nix18.wardrobe.core.model.OutfitTags
import io.github.nix18.wardrobe.core.model.Season
import io.github.nix18.wardrobe.data.settings.SettingsRepository
import io.github.nix18.wardrobe.core.ai.image.ImageService
import io.github.nix18.wardrobe.core.ai.image.ImageQuality
import io.github.nix18.wardrobe.core.ai.image.ImagePreset
import io.github.nix18.wardrobe.core.ai.ShoppingSuggestion
import android.util.Log
import io.github.nix18.wardrobe.core.ai.AiException
import io.github.nix18.wardrobe.core.ai.AiLogger
import io.github.nix18.wardrobe.core.ai.AiOutfitProposal
import io.github.nix18.wardrobe.core.ai.ClosetStylistItem
import io.github.nix18.wardrobe.core.ai.CompareSubject
import io.github.nix18.wardrobe.core.ai.ConnectionTestResult
import io.github.nix18.wardrobe.core.ai.GarmentAiService
import io.github.nix18.wardrobe.core.ai.ImagePayload
import io.github.nix18.wardrobe.core.ai.PhotoLook
import io.github.nix18.wardrobe.core.ai.RemoteEmbedder
import io.github.nix18.wardrobe.core.ai.image.ImageGenClient
import io.github.nix18.wardrobe.core.ai.image.TryOnAiService
import io.github.nix18.wardrobe.core.ai.prompt.TaxonomyContext
import io.github.nix18.wardrobe.core.model.AiProviderConfig
import io.github.nix18.wardrobe.core.model.AiTask
import io.github.nix18.wardrobe.core.model.ComparisonVerdict
import io.github.nix18.wardrobe.core.model.GarmentAnalysis
import io.github.nix18.wardrobe.core.model.QueryInterpretation
import io.github.nix18.wardrobe.data.image.ImageStore
import io.github.nix18.wardrobe.data.repo.AiProviderRepository
import io.github.nix18.wardrobe.data.repo.PromptRepository
import io.github.nix18.wardrobe.data.repo.TaxonomyRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import okhttp3.OkHttpClient
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import javax.inject.Inject
import javax.inject.Singleton

/** 最近的 AI 调用日志（内存环形缓冲），用于设置页排查配置问题 */
@Singleton
class AiLogBuffer @Inject constructor() : AiLogger {
    private val _lines = MutableStateFlow<List<String>>(emptyList())
    val lines: StateFlow<List<String>> = _lines.asStateFlow()
    private val format = DateTimeFormatter.ofPattern("HH:mm:ss")

    override fun log(message: String) {
        Log.d("AI", message)
        val line = "${LocalTime.now().format(format)}  $message"
        _lines.update { (it + line).takeLast(MAX_LINES) }
    }

    fun clear() = _lines.update { emptyList() }

    private companion object {
        const val MAX_LINES = 200
    }
}

/**
 * 应用内 AI 能力的统一入口：根据任务选择服务、读取最新提示词与分类上下文，再调用 core:ai。
 */
@Singleton
class AiService @Inject constructor(
    private val http: OkHttpClient,
    private val providers: AiProviderRepository,
    private val prompts: PromptRepository,
    private val taxonomy: TaxonomyRepository,
    private val imageStore: ImageStore,
    private val log: AiLogBuffer,
    private val settings: SettingsRepository,
    private val usage: AiUsageRepository,
    private val wearer: Wearer,
) {
    suspend fun providerFor(task: AiTask): AiProviderConfig =
        providers.resolveFor(task) ?: throw AiException(
            AiException.Kind.CONFIG,
            if (task.generatesImage) {
                "No image service is set up yet. Add one under Settings › AI services, for example OpenAI Images"
            } else {
                "No AI service is set up yet. Add one under Settings › AI services"
            },
        )

    /**
     * The service, model and quality for an image task. With OpenAI the model depends on the chosen speed and quality;
     * [preset] is the task whose choice counts when it differs from the one the service was picked for.
     */
    suspend fun imageServiceFor(task: AiTask, preset: AiTask = task): ImageService =
        settings.current().imagePreset(preset).apply(providerFor(task))

    suspend fun isConfigured(): Boolean = providers.getAll().any { !it.apiFormat.generatesImages }

    /** 是否已配置图像生成服务（AI 试穿、生成模特需要） */
    suspend fun hasImageProvider(): Boolean = providers.getAll().any { it.apiFormat.generatesImages }

    private suspend fun service() = GarmentAiService(http, prompts.resolver(), log, usage)

    /** AI 试穿与模特形象生成（每次获取最新的提示词覆盖） */
    suspend fun tryOnService() = TryOnAiService(http, prompts.resolver(), log, usage)

    suspend fun taxonomyContext(): TaxonomyContext {
        val snapshot = taxonomy.current()
        return TaxonomyContext(
            categories = snapshot.categories.map { it.name },
            styles = snapshot.styles.map { it.name },
        )
    }

    /** 识别已入库的图片文件 */
    suspend fun analyzeFile(fileName: String, hint: String? = null): GarmentAnalysis {
        val provider = providerFor(AiTask.ANALYZE)
        val image = imageStore.readForAi(fileName, provider.imageMaxSide)
        log.log("Tagging → ${provider.name} / ${provider.model}")
        return service().analyze(provider, image, taxonomyContext(), hint)
    }

    suspend fun analyze(image: ImagePayload, hint: String? = null): GarmentAnalysis {
        val provider = providerFor(AiTask.ANALYZE)
        log.log("Tagging → ${provider.name} / ${provider.model}")
        return service().analyze(provider, image, taxonomyContext(), hint)
    }

    /** Looks at a photo that was added to an item: is it a close-up, and what does the fabric look like? */
    suspend fun lookAtPhoto(coverFile: String, photoFile: String, name: String): PhotoLook {
        val provider = providerFor(AiTask.ANALYZE)
        val whole = imageStore.readForAi(coverFile, LOOK_COVER_SIDE)
        val photo = imageStore.readForAi(photoFile, provider.imageMaxSide.coerceAtMost(LOOK_PHOTO_SIDE))
        log.log("Looking at an added photo → ${provider.name} / ${provider.model}")
        return service().lookAtPhoto(provider, whole, photo, name)
    }

    /** [modelId] is who wears it; [brief] is there when the app's own stylist came up with it */
    suspend fun describeOutfit(
        pictureFile: String,
        pieces: List<OutfitPiece>,
        modelId: String?,
        wardrobe: List<ClosetStylistItem>,
        brief: StylistBrief? = null,
        seasons: Set<Season> = emptySet(),
    ): OutfitTags {
        val provider = providerFor(AiTask.ANALYZE)
        log.log("Describing an outfit → ${provider.name} / ${provider.model}")
        return service().describeOutfit(provider, imageStore.readForAi(pictureFile, OUTFIT_SIDE), pieces, wearer.of(modelId), wardrobe, brief, seasons)
    }

    suspend fun compare(a: CompareSubject, b: CompareSubject): ComparisonVerdict {
        val provider = providerFor(AiTask.COMPARE)
        log.log("Comparing → ${provider.name} / ${provider.model}")
        return service().compare(provider, a, b)
    }

    /** 读取比对所需的图片（按比对服务的图片尺寸设置） */
    suspend fun compareImage(fileName: String): ImagePayload {
        val provider = providerFor(AiTask.COMPARE)
        return imageStore.readForAi(fileName, provider.imageMaxSide)
    }

    suspend fun parseQuery(query: String): QueryInterpretation {
        val provider = providerFor(AiTask.PARSE_QUERY)
        log.log("Reading the search → ${provider.name} / ${provider.model}")
        return service().parseQuery(provider, query, taxonomyContext())
    }

    suspend fun recommendOutfits(
        items: List<ClosetStylistItem>,
        wish: String,
        pinnedIds: List<String> = emptyList(),
        languageTag: String = "en",
        seen: List<List<String>> = emptyList(),
        repeatsAllowed: Boolean = false,
        rated: List<RatedLook> = emptyList(),
        count: Int = OutfitInspirationStylist.LOOKS_PER_ROUND,
        time: Time = Time(),
    ): List<AiOutfitProposal> {
        val provider = providerFor(AiTask.PARSE_QUERY)
        log.log("Outfit ideas → ${provider.name} / ${provider.model}")
        return service().recommendOutfits(
            config = provider,
            items = items,
            wish = wish,
            pinnedIds = pinnedIds,
            languageTag = languageTag,
            seen = seen,
            repeatsAllowed = repeatsAllowed,
            rated = rated,
            count = count,
            wearer = wearer.current(),
            time = time,
        )
    }

    suspend fun improveOutfits(items: List<ClosetStylistItem>, added: List<String>, looks: List<SavedLook>, rated: List<RatedLook>): List<OutfitImprovement> {
        val provider = providerFor(AiTask.PARSE_QUERY)
        log.log("New clothes for ${looks.size} outfits → ${provider.name} / ${provider.model}")
        return service().improveOutfits(provider, items, added, looks, rated)
    }

    suspend fun suggestPurchases(items: List<ClosetStylistItem>, wish: String, avoid: List<String>, season: Season? = null): List<ShoppingSuggestion> {
        val provider = providerFor(AiTask.PARSE_QUERY)
        log.log("Shopping suggestions → ${provider.name} / ${provider.model}")
        return service().suggestPurchases(provider, items, wish, avoid, wearer.current(), season)
    }

    suspend fun translateToEnglish(texts: List<String>): List<String?> {
        val provider = providerFor(AiTask.PARSE_QUERY)
        log.log("Translating ${texts.size} texts → ${provider.name} / ${provider.model}")
        return service().translateToEnglish(provider, texts)
    }

    suspend fun testConnection(config: AiProviderConfig): ConnectionTestResult {
        log.log("Testing the connection → ${config.name} / ${config.model}")
        return service().testConnection(config)
    }

    /** 测试图像生成服务：实际生成一张小图 */
    suspend fun testImageProvider(config: AiProviderConfig): TryOnAiService.TestResult =
        tryOnService().testConnection(config, ImageQuality.LOW.takeIf { ImagePreset.supports(config) })

    suspend fun listModels(config: AiProviderConfig): List<String> =
        if (config.apiFormat.generatesImages) ImageGenClient(config, http, log).listModels() else service().client(config).listModels()

    suspend fun probeEmbeddingDimension(config: AiProviderConfig, model: String): Int =
        RemoteEmbedder(config, model, dimension = 1, sendDimensions = false, httpClient = http, usage = usage).probeDimension()

    private companion object {
        const val LOOK_COVER_SIDE = 512
        const val OUTFIT_SIDE = 768
        const val LOOK_PHOTO_SIDE = 1024
    }
}
