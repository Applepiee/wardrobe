package io.github.nix18.wardrobe.ui.screenshots

import android.app.Application
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.dp
import androidx.core.os.LocaleListCompat
import androidx.test.core.app.ApplicationProvider
import coil3.ImageLoader
import coil3.SingletonImageLoader
import coil3.imageDecoderEnabled
import coil3.request.allowHardware
import io.github.nix18.wardrobe.R
import io.github.nix18.wardrobe.core.ai.AiFeature
import io.github.nix18.wardrobe.core.ai.AiOutfitProposal
import io.github.nix18.wardrobe.core.ai.ShoppingSuggestion
import io.github.nix18.wardrobe.core.ai.Tuck
import io.github.nix18.wardrobe.core.domain.PhotoColors
import io.github.nix18.wardrobe.core.model.AiProviderConfig
import io.github.nix18.wardrobe.core.model.ApiFormat
import io.github.nix18.wardrobe.core.model.BodyGender
import io.github.nix18.wardrobe.core.model.BuyTip
import io.github.nix18.wardrobe.core.model.ColorAdjust
import io.github.nix18.wardrobe.core.model.LookDetail
import io.github.nix18.wardrobe.core.model.Occasion
import io.github.nix18.wardrobe.core.model.OutfitRating
import io.github.nix18.wardrobe.core.model.OutfitTags
import io.github.nix18.wardrobe.core.model.PieceChange
import io.github.nix18.wardrobe.core.model.Season
import io.github.nix18.wardrobe.core.model.Weather
import io.github.nix18.wardrobe.core.model.WornGarment
import io.github.nix18.wardrobe.data.ai.AiStylistUiState
import io.github.nix18.wardrobe.data.ai.ChangedPiece
import io.github.nix18.wardrobe.data.ai.DailyState
import io.github.nix18.wardrobe.data.ai.EarlierLook
import io.github.nix18.wardrobe.data.ai.OutfitChanges
import io.github.nix18.wardrobe.data.ai.OutfitTaggerState
import io.github.nix18.wardrobe.data.ai.OutfitTip
import io.github.nix18.wardrobe.data.ai.ShoppingState
import io.github.nix18.wardrobe.data.ai.StylistDeckPiece
import io.github.nix18.wardrobe.data.catalog.CatalogJob
import io.github.nix18.wardrobe.data.db.AiUsageEntity
import io.github.nix18.wardrobe.data.db.AiUsageTotal
import io.github.nix18.wardrobe.data.db.OutfitUpgrade
import io.github.nix18.wardrobe.data.db.StoreItem
import io.github.nix18.wardrobe.data.repo.DraftImage
import io.github.nix18.wardrobe.data.settings.AppSettings
import io.github.nix18.wardrobe.data.settings.OutfitSort
import io.github.nix18.wardrobe.data.store.StoreStep
import io.github.nix18.wardrobe.data.store.StoreWork
import io.github.nix18.wardrobe.data.tryon.StepState
import io.github.nix18.wardrobe.data.weather.DayWeather
import io.github.nix18.wardrobe.data.weather.Today
import io.github.nix18.wardrobe.data.weather.WeatherPlace
import io.github.nix18.wardrobe.ui.components.atelier.AiStylistDeckBody
import io.github.nix18.wardrobe.ui.components.atelier.DeckModeTabs
import io.github.nix18.wardrobe.ui.components.atelier.OutfitDeckMode
import io.github.nix18.wardrobe.ui.garment.CatalogThumbnail
import io.github.nix18.wardrobe.ui.garment.CatalogThumbnailCard
import io.github.nix18.wardrobe.ui.garment.PhotoColorPage
import io.github.nix18.wardrobe.ui.garment.PhotoStrip
import io.github.nix18.wardrobe.ui.garment.Preview
import io.github.nix18.wardrobe.ui.garment.photoActions
import io.github.nix18.wardrobe.ui.looks.EarlierLooks
import io.github.nix18.wardrobe.ui.looks.LocalLookTools
import io.github.nix18.wardrobe.ui.looks.LookTools
import io.github.nix18.wardrobe.ui.outfits.CityPicker
import io.github.nix18.wardrobe.ui.outfits.FilterOptions
import io.github.nix18.wardrobe.ui.outfits.ForOccasion
import io.github.nix18.wardrobe.ui.outfits.ForWeather
import io.github.nix18.wardrobe.ui.outfits.OutfitFilter
import io.github.nix18.wardrobe.ui.outfits.OutfitMark
import io.github.nix18.wardrobe.ui.outfits.OutfitScoreCard
import io.github.nix18.wardrobe.ui.outfits.OutfitsActions
import io.github.nix18.wardrobe.ui.outfits.OutfitsContent
import io.github.nix18.wardrobe.ui.outfits.OutfitsUiState
import io.github.nix18.wardrobe.ui.outfits.WhenWorn
import io.github.nix18.wardrobe.ui.shopping.ShoppingContent
import io.github.nix18.wardrobe.ui.shopping.ShoppingUiState
import io.github.nix18.wardrobe.ui.store.StoreContent
import io.github.nix18.wardrobe.ui.store.StoreItemContent
import io.github.nix18.wardrobe.ui.store.StoreItemUiState
import io.github.nix18.wardrobe.ui.store.StoreUiState
import io.github.nix18.wardrobe.ui.tryon.OutfitChangedCard
import io.github.nix18.wardrobe.ui.tryon.OutfitDetailUiState
import io.github.nix18.wardrobe.ui.tryon.OutfitTagsCard
import io.github.nix18.wardrobe.ui.tryon.OutfitUpgradeCard
import io.github.nix18.wardrobe.ui.usage.CheaperModel
import io.github.nix18.wardrobe.ui.usage.UsageActions
import io.github.nix18.wardrobe.ui.usage.UsageContent
import io.github.nix18.wardrobe.ui.usage.UsageUiState
import io.github.nix18.wardrobe.ui.usage.UsageViewModel
import io.github.nix18.wardrobe.ui.wardrobe.WardrobeNotice
import io.github.nix18.wardrobe.core.domain.PosePresets
import io.github.nix18.wardrobe.core.model.AnalysisStatus
import io.github.nix18.wardrobe.core.model.BodyProfile
import io.github.nix18.wardrobe.core.model.Expression
import io.github.nix18.wardrobe.core.model.LookOverride
import io.github.nix18.wardrobe.core.model.Makeup
import io.github.nix18.wardrobe.core.model.TryOnSpec
import io.github.nix18.wardrobe.core.model.TryOnPart
import io.github.nix18.wardrobe.core.model.GarmentType
import io.github.nix18.wardrobe.core.model.ModelLook
import io.github.nix18.wardrobe.ui.tryon.GeneratedImage
import io.github.nix18.wardrobe.ui.tryon.HeadReferenceRow
import io.github.nix18.wardrobe.ui.tryon.LookOverrideContent
import io.github.nix18.wardrobe.ui.tryon.ModelLookCard
import io.github.nix18.wardrobe.core.model.Garment
import io.github.nix18.wardrobe.core.model.GarmentImage
import io.github.nix18.wardrobe.core.model.GarmentSummary
import io.github.nix18.wardrobe.core.model.GarmentTags
import io.github.nix18.wardrobe.core.model.Outfit
import io.github.nix18.wardrobe.core.model.TagDimension
import io.github.nix18.wardrobe.core.model.TaxonomyItem
import io.github.nix18.wardrobe.core.model.TaxonomyKind
import io.github.nix18.wardrobe.core.model.TryOnSlot
import io.github.nix18.wardrobe.data.repo.TaxonomySnapshot
import io.github.nix18.wardrobe.data.search.SearchResult
import io.github.nix18.wardrobe.data.settings.ThemeMode
import io.github.nix18.wardrobe.ui.AddGarmentOptions
import io.github.nix18.wardrobe.ui.BottomBar
import io.github.nix18.wardrobe.ui.DrawerContent
import io.github.nix18.wardrobe.ui.TopLevelDestination
import io.github.nix18.wardrobe.ui.components.ActionSheetContent
import io.github.nix18.wardrobe.ui.components.AiLabelledImage
import io.github.nix18.wardrobe.ui.components.AppDialogContent
import io.github.nix18.wardrobe.ui.components.AppTextField
import io.github.nix18.wardrobe.ui.components.BottomActionBar
import io.github.nix18.wardrobe.ui.components.FormBlock
import io.github.nix18.wardrobe.ui.components.FormCard
import io.github.nix18.wardrobe.ui.components.FormSwitchRow
import io.github.nix18.wardrobe.ui.components.FormValueRow
import io.github.nix18.wardrobe.ui.components.SegmentedChoice
import io.github.nix18.wardrobe.ui.components.SelectField
import io.github.nix18.wardrobe.ui.components.SheetAction
import io.github.nix18.wardrobe.ui.components.SheetTitle
import io.github.nix18.wardrobe.ui.components.SubPageTopBar
import io.github.nix18.wardrobe.ui.components.TagPill
import io.github.nix18.wardrobe.ui.components.TextTabs
import io.github.nix18.wardrobe.ui.garment.DetailBottomBar
import io.github.nix18.wardrobe.ui.garment.GarmentDetailContent
import io.github.nix18.wardrobe.ui.search.AtelierSearchTopBar
import io.github.nix18.wardrobe.ui.search.SearchActions
import io.github.nix18.wardrobe.ui.search.SearchUiState
import io.github.nix18.wardrobe.ui.search.TagSearchBody
import io.github.nix18.wardrobe.ui.settings.MeActions
import io.github.nix18.wardrobe.ui.settings.MeContent
import io.github.nix18.wardrobe.ui.settings.RecentGarment
import io.github.nix18.wardrobe.ui.settings.SettingsOverview
import io.github.nix18.wardrobe.ui.theme.WardrobeTheme
import io.github.nix18.wardrobe.ui.tryon.TryOnActions
import io.github.nix18.wardrobe.ui.tryon.TryOnContent
import io.github.nix18.wardrobe.ui.tryon.TryOnUiState
import io.github.nix18.wardrobe.ui.tryon.WearableGarment
import io.github.nix18.wardrobe.ui.wardrobe.WardrobeActions
import io.github.nix18.wardrobe.ui.wardrobe.WardrobeContent
import io.github.nix18.wardrobe.ui.wardrobe.WardrobeFilters
import io.github.nix18.wardrobe.ui.wardrobe.WardrobeUiState
import java.io.File
import java.util.Locale
import java.util.Properties
import kotlinx.coroutines.Dispatchers
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.ExternalResource
import org.junit.rules.RuleChain
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * 主要界面的截图（用示例数据渲染真实的 Compose 界面），用于检查设计改动。
 * 只在 -Pscreenshots 时运行：./gradlew :app:testDebugUnitTest -Pscreenshots，输出到 app/build/screens。
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "zh-rCN-w390dp-h844dp-xhdpi", application = Application::class)
class ScreenshotTest {

    private val compose = createComposeRule()
    private val localeTag = System.getProperty("screenshotLocale") ?: "zh-Hans"
    private val fixture = Properties().apply {
        requireNotNull(ScreenshotTest::class.java.getResourceAsStream("/screens/example-$localeTag.properties")) {
            "No screenshot example data for $localeTag"
        }.bufferedReader(Charsets.UTF_8).use(::load)
    }

    @get:Rule
    val rules: RuleChain = RuleChain.outerRule(object : ExternalResource() {
        override fun before() {
            RuntimeEnvironment.setQualifiers("+b+${localeTag.replace('-', '+')}")
        }
    }).around(compose)

    private fun example(key: String): String = requireNotNull(fixture.getProperty(key)) { "$localeTag: $key" }

    private val context: Context get() = ApplicationProvider.getApplicationContext()
    private val outDir = File(System.getProperty("screenshotDir") ?: "build/screens").apply { mkdirs() }

    /**
     * 示例图片：test/resources/screens 下的 jpg 复制到应用私有目录的 thumbs 文件夹，界面按相对路径读取。
     * 图片由图像模型生成，与产品网站共用（nix18/wardrobe-website 的 art/photo-prompts.mjs）。
     */
    private val sizes = mutableMapOf<String, Pair<Int, Int>>()

    @Before
    fun copyImages() {
        // 示例图在截图里的解码方式：不用 ImageDecoder（Robolectric 在 Windows 上不支持，图片会是空白），不用硬件位图（软件截图画不出），
        // 同步解码，截图时图片已经加载好
        SingletonImageLoader.setUnsafe {
            ImageLoader.Builder(it).imageDecoderEnabled(false).allowHardware(false).coroutineContext(Dispatchers.Unconfined).build()
        }
        val dir = File(context.filesDir, "thumbs").apply { mkdirs() }
        listOf("tee", "dress", "sneaker", "jeans", "coat", "hat", "shirt", "bag", "look1", "look2", "look3").forEach { name ->
            val bytes = javaClass.getResourceAsStream("/screens/$name.jpg")!!.use { it.readBytes() }
            File(dir, "$name.jpg").writeBytes(bytes)
            val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)
            sizes[name] = options.outWidth to options.outHeight
        }
        // AI 生成的试穿图（2:3，与详情页 3:4 的预览框比例不同）：浅色背景与深色背景各一张
        val images = File(context.filesDir, "images").apply { mkdirs() }
        listOf("ai_light", "ai_dark").forEach { name ->
            javaClass.getResourceAsStream("/screens/$name.jpg")!!.use { input -> File(images, "$name.jpg").outputStream().use { input.copyTo(it) } }
        }
    }

    @After
    fun resetImageLoader() = SingletonImageLoader.reset()

    private fun layeredGarment(): Garment = io.github.nix18.wardrobe.core.domain.GarmentClassification.normalize(sampleGarment().copy(
        name = "Blue shirt over a white tee",
        images = listOf(GarmentImage("look", "g", "thumbs/look1.jpg", "thumbs/look1.jpg", 750, 1000, createdAt = 0, updatedAt = 0)),
        tryOn = TryOnSpec(detected = listOf(
            TryOnPart(GarmentType.TOP, io.github.nix18.wardrobe.core.model.NormalizedRect(0.3f, 0.1f, 0.7f, 0.5f), "White crew-neck T-shirt", id = "inner", description = "White crew neck, visible under the open shirt"),
            TryOnPart(GarmentType.TOP, io.github.nix18.wardrobe.core.model.NormalizedRect(0.18f, 0.08f, 0.8f, 0.58f), "Light blue shirt, worn open", id = "outer", description = "Worn open, sleeves rolled up to below the elbow"),
            TryOnPart(GarmentType.PANTS, io.github.nix18.wardrobe.core.model.NormalizedRect(0.2f, 0.4f, 0.8f, 0.66f), "Dark blue straight-leg jeans", id = "skirt"),
            TryOnPart(GarmentType.SHOES, io.github.nix18.wardrobe.core.model.NormalizedRect(0.25f, 0.82f, 0.75f, 0.99f), "Black and white canvas shoes", id = "shoes"),
        )),
    ), io.github.nix18.wardrobe.core.model.CategoryCatalog(io.github.nix18.wardrobe.core.model.DefaultTaxonomy.all(0)))

    @Test fun selectedPiecesHistory() = shoot("selected-pieces-history", ThemeMode.LIGHT) {
        val g = layeredGarment()
        val chosen = g.tryOn.identifiedParts.take(2)
        io.github.nix18.wardrobe.ui.tryon.OutfitInfo(io.github.nix18.wardrobe.ui.tryon.OutfitDetailUiState(
            loading=false, outfit=Outfit("history","Two layered tops",createdAt=now,updatedAt=now), modelName="Standard model",
            garments=chosen.map { io.github.nix18.wardrobe.ui.tryon.OutfitGarment("${g.id}#${it.id}",it.name,"thumbs/look1.jpg",g.id,it.bbox) }
        ), { _, _ -> })
    }

    @Test fun layeredPartsLight() = shoot("layered-parts-light", ThemeMode.LIGHT) { LayeredEditor() }
    @Test fun layeredPartsDark() = shoot("layered-parts-dark", ThemeMode.DARK) { LayeredEditor() }
    @Composable private fun LayeredEditor() {
        Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).verticalScroll(rememberScrollState())) {
            SubPageTopBar("Edit outfit", onBack = {}, actions = { TextButton(onClick = {}) { Text("Save") } })
            io.github.nix18.wardrobe.ui.garment.GarmentPartsEditor(layeredGarment().tryOn.identifiedParts,
                listOf(io.github.nix18.wardrobe.ui.garment.PartImageSource("look", "thumbs/look1.jpg", 0.75f, "Photo 1")), {}, {}, { _, _ -> })
        }
    }
    @Test fun layeredPartsDetail() = shoot("layered-parts-detail", ThemeMode.LIGHT) {
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Text("Blue shirt over a white tee", style = MaterialTheme.typography.titleLarge)
            io.github.nix18.wardrobe.ui.garment.GarmentPartsOverview(layeredGarment(), {})
        }
    }
    @Test fun layeredPartsCard() = shoot("layered-parts-card", ThemeMode.LIGHT) {
        Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).padding(16.dp)) {
            io.github.nix18.wardrobe.ui.components.GarmentCard(sampleSummaries().first().copy(name = "Blue shirt over a white tee", thumbName = "thumbs/look1.jpg", parts = layeredGarment().tryOn.identifiedParts), "Wardrobe A", {}, Modifier.width(180.dp))
        }
    }
    @Test fun layeredCropEditor() = shoot("layered-crop-editor", ThemeMode.LIGHT) {
        Column(Modifier.fillMaxSize().padding(20.dp)) {
            Text("Crop area", style = MaterialTheme.typography.titleLarge)
            Text("Drag the corners to adjust. Layered areas may overlap.", modifier = Modifier.padding(vertical = 12.dp))
            io.github.nix18.wardrobe.ui.garment.PartCropEditor(
                io.github.nix18.wardrobe.ui.garment.PartImageSource("p", "thumbs/look1.jpg", 0.75f, "Photo 1"),
                io.github.nix18.wardrobe.core.model.NormalizedRect(0.16f, 0.12f, 0.78f, 0.62f), {})
        }
    }
    @Test
    fun backgroundsLight() = shoot("backgrounds-light", ThemeMode.LIGHT) { BackgroundPicker() }
    @Test
    fun backgroundsDark() = shoot("backgrounds-dark", ThemeMode.DARK) { BackgroundPicker() }
    @Composable
    private fun BackgroundPicker() {
        io.github.nix18.wardrobe.ui.tryon.BackgroundPickerSheet(
            templates = io.github.nix18.wardrobe.core.domain.BackgroundPresets.all, selectedId = "background-window", jobs = emptyList(),
            onSelect = {}, onImport = {}, onRename = { _, _ -> }, onDelete = {}, onCancelJob = {}, onRetryJob = {}, onDismiss = {},
        )
    }
    @Test
    fun backgroundImport() = shoot("background-import", ThemeMode.LIGHT) {
        io.github.nix18.wardrobe.ui.tryon.BackgroundImportDialog(android.net.Uri.fromFile(File(context.filesDir, "thumbs/look1.jpg")),
            onCreate = { _, _ -> }, onDismiss = {})
    }

    @Test
    fun photoPosePreview() = shoot("photo-pose-preview", ThemeMode.LIGHT) {
        io.github.nix18.wardrobe.ui.tryon.PosePreviewDialog(
            pose = PosePresets.all.first().copy(id = "photo", name = "Photo pose", description = "", isPreset = false,
                sourceImage = "thumbs/look1.jpg"), selected = true,
            onUse = {}, onSave = { _, _ -> }, onMirror = {}, onDelete = {}, onDismiss = {},
        )
    }

    @Test
    fun photoPoseCreate() = shoot("photo-pose-create", ThemeMode.LIGHT) {
        val photo = BitmapFactory.decodeFile(File(context.filesDir, "thumbs/look1.jpg").path)
        io.github.nix18.wardrobe.ui.tryon.PoseCreateDialog(
            creation = io.github.nix18.wardrobe.ui.tryon.PoseCreation.Ready(photo, PosePresets.all.first().skeleton,
                PosePresets.all.first().skeleton, name = "Photo pose"),
            onEdit = { _, _ -> }, onMirror = {}, onSave = {}, onDismiss = {},
        )
    }

    @Test
    fun wardrobeLight() = shoot("wardrobe-light", ThemeMode.LIGHT) { WardrobeHome() }

    /** “AI生成”标识：详情页的 3:4 预览里图片左右留边，标识应贴在图片右下角；下方为铺满裁切的缩略图（浅色、深色背景） */
    @Test
    fun aiMark() = shoot("ai-mark", ThemeMode.LIGHT, hardware = true) {
        Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surface)) {
            Box(Modifier.fillMaxWidth().aspectRatio(3f / 4f).background(MaterialTheme.colorScheme.surfaceVariant)) {
                AiLabelledImage("images/ai_light.jpg", Modifier.fillMaxSize())
            }
            Row(Modifier.padding(8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("ai_light", "ai_dark").forEach { name ->
                    AiLabelledImage(
                        "images/$name.jpg",
                        Modifier.weight(1f).aspectRatio(3f / 4f).clip(MaterialTheme.shapes.medium),
                        contentScale = ContentScale.Crop,
                    )
                }
            }
        }
    }

    /** 全屏查看：标识与详情页预览中相对图片的位置、大小相同 */
    @Test
    fun aiMarkFullscreen() = shoot("ai-mark-fullscreen", ThemeMode.LIGHT, hardware = true) {
        Box(Modifier.fillMaxSize().background(Color.Black)) { AiLabelledImage("images/ai_light.jpg", Modifier.fillMaxSize()) }
    }

    @Test
    fun aiMarkFullscreenDark() = shoot("ai-mark-fullscreen-dark", ThemeMode.LIGHT, hardware = true) {
        Box(Modifier.fillMaxSize().background(Color.Black)) { AiLabelledImage("images/ai_dark.jpg", Modifier.fillMaxSize()) }
    }

    @Test
    fun wardrobeDark() = shoot("wardrobe-dark", ThemeMode.DARK) { WardrobeHome() }

    @Test
    fun garmentDetail() = shoot("garment-detail", ThemeMode.LIGHT) {
        Scaffold(
            containerColor = MaterialTheme.colorScheme.surface,
            topBar = { SubPageTopBar("", onBack = {}) },
            bottomBar = { DetailBottomBar(favorite = true, onEdit = {}, onToggleFavorite = {}, onTryOn = {}, onStyle = {}) },
        ) { padding ->
            GarmentDetailContent(garment = sampleGarment(), taxonomy = taxonomy, modifier = Modifier.padding(padding))
        }
    }

    @Test
    @Config(qualifiers = "w360dp-h1300dp")
    fun garmentOutfits() = shoot("garment-outfits", ThemeMode.DARK) {
        Scaffold(
            containerColor = MaterialTheme.colorScheme.surface,
            topBar = { SubPageTopBar("", onBack = {}) },
            bottomBar = { DetailBottomBar(favorite = false, onEdit = {}, onToggleFavorite = {}, onTryOn = {}, onStyle = {}) },
        ) { padding ->
            GarmentDetailContent(garment = sampleGarment(), taxonomy = taxonomy, modifier = Modifier.padding(padding), outfits = describedOutfits, onFit = {})
        }
    }

    /** 动态取色：整套界面（含品牌色、卡片、底栏）跟随壁纸配色 */
    @Test
    fun wardrobeDynamic() = shoot("wardrobe-dynamic", ThemeMode.LIGHT, dynamic = true) { WardrobeHome() }

    @Test
    fun formDynamic() = shoot("form-dynamic", ThemeMode.LIGHT, dynamic = true) { SampleForm() }

    @Test
    fun me() = shoot("me", ThemeMode.LIGHT) { MeHome() }

    @Test
    fun meDark() = shoot("me-dark", ThemeMode.DARK) { MeHome() }

    @Test
    fun drawer() = shoot("drawer", ThemeMode.LIGHT) { DrawerOverHome() }

    @Test
    fun drawerDark() = shoot("drawer-dark", ThemeMode.DARK) { DrawerOverHome() }

    @Test
    fun addSheet() = shoot("add-sheet", ThemeMode.LIGHT) {
        Box(Modifier.fillMaxSize()) {
            WardrobeHome()
            Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.32f)))
            Surface(
                color = MaterialTheme.colorScheme.surface,
                shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
                modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth(),
            ) {
                Column {
                    SheetTitle(stringResource(R.string.wardrobe_add_title), onClose = {})
                    AddGarmentOptions(onCamera = {}, onGallery = {}, onBatch = {})
                }
            }
        }
    }

    /** 二级页面的表单样式（与模特编辑页相同的组件） */
    @Test
    fun form() = shoot("form", ThemeMode.LIGHT) { SampleForm() }

    @Test
    fun formDark() = shoot("form-dark", ThemeMode.DARK) { SampleForm() }

    @Test
    fun dialog() = shoot("dialog", ThemeMode.LIGHT) {
        Box(Modifier.fillMaxSize()) {
            SampleForm()
            Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.4f)), contentAlignment = Alignment.Center) {
                Box(Modifier.padding(horizontal = 40.dp)) {
                    AppDialogContent(
                        title = "Delete this item?",
                        message = "The photo and tags are deleted with it. This can’t be undone.",
                        confirmText = "Delete",
                        onConfirm = {},
                        confirmEnabled = true,
                        dismissText = "Cancel",
                        onDismiss = {},
                        content = null,
                    )
                }
            }
        }
    }

    @Test
    fun actionSheet() = shoot("action-sheet", ThemeMode.LIGHT) {
        Box(Modifier.fillMaxSize()) {
            SampleForm()
            Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.4f)))
            Surface(
                color = MaterialTheme.colorScheme.surface,
                shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
                modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth(),
            ) {
                ActionSheetContent(
                    title = "Theme",
                    actions = listOf(
                        SheetAction("Follow system", {}, selected = true),
                        SheetAction("Light", {}),
                        SheetAction("Dark", {}),
                    ),
                    onDismissRequest = {},
                )
            }
        }
    }

    @Composable
    private fun SampleForm() {
        Scaffold(
            containerColor = MaterialTheme.colorScheme.background,
            contentWindowInsets = WindowInsets(0, 0, 0, 0),
            topBar = { SubPageTopBar("Edit model", onBack = {}) { TextButton(onClick = {}) { Text("Save") } } },
            bottomBar = { BottomActionBar("Add model", onClick = {}) },
        ) { padding ->
            Column(
                Modifier.padding(padding).verticalScroll(rememberScrollState()).padding(top = 4.dp, bottom = 16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                FormCard(title = "Basics") {
                    AppTextField(value = "Me", onValueChange = {}, label = { Text("Name") }, singleLine = true)
                    FormBlock(label = "Gender") {
                        SegmentedChoice(listOf("Female", "Male"), "Female", { it }, {})
                    }
                    AppTextField(
                        value = "",
                        onValueChange = {},
                        label = { Text("Appearance") },
                        placeholder = { Text("Asian woman around 25, long black hair, natural makeup") },
                        minLines = 2,
                    )
                    AppTextField(value = "165", onValueChange = {}, label = { Text("Height") }, suffix = { Text("cm") }, singleLine = true)
                    AppTextField(
                        value = "300",
                        onValueChange = {},
                        label = { Text("Weight") },
                        suffix = { Text("kg") },
                        isError = true,
                        supportingText = { Text("Enter a number between 25 and 250") },
                        singleLine = true,
                    )
                    SelectField("Size", "M", listOf("S", "M", "L"), { it }, {})
                }
                FormCard(title = "Cloud sync", footer = "Items, tags and try-ons are backed up to the cloud automatically.") {
                    FormValueRow("Sync with", "Google Drive", onClick = {})
                    FormValueRow("School", null, placeholder = "Choose a school", onClick = {})
                    FormSwitchRow("Auto sync", checked = true, onCheckedChange = {}, description = "Syncs in the background after changes")
                    FormSwitchRow("Wi-Fi only", checked = false, onCheckedChange = {})
                }
                FormCard(title = "Styles") {
                    FormBlock {
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            listOf("Minimal", "Workwear", "Vintage", "Street").forEachIndexed { i, t -> TagPill(t, selected = i < 2, onClick = {}) }
                        }
                    }
                }
            }
        }
    }

    @Composable
    private fun MeHome() {
        Scaffold(
            contentWindowInsets = WindowInsets(0, 0, 0, 0),
            bottomBar = {
                BottomBar(TopLevelDestination.SETTINGS, onSelect = {}, onAdd = {}, badges = mapOf(TopLevelDestination.SETTINGS to 2))
            },
        ) { padding ->
            Box(Modifier.padding(padding)) {
                MeContent(
                    state = SettingsOverview(
                        providerCount = 2,
                        defaultProviderName = "Qwen",
                        categoryCount = 12,
                        styleCount = 18,
                        locationCount = 4,
                        bodyCount = 3,
                        analysisTasks = 2,
                        garmentCount = 128,
                        favoriteCount = 36,
                        outfitCount = 12,
                        recent = listOf(
                            RecentGarment("5", example("coat"), "thumbs/coat.jpg"),
                            RecentGarment("2", example("dress"), "thumbs/dress.jpg"),
                            RecentGarment("7", example("shirt"), "thumbs/shirt.jpg"),
                            RecentGarment("3", example("sneaker"), "thumbs/sneaker.jpg"),
                        ),
                    ),
                    actions = MeActions(),
                )
            }
        }
    }

    @Composable
    private fun DrawerOverHome() {
        Box(Modifier.fillMaxSize()) {
            WardrobeHome()
            Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.32f)))
            Surface(
                color = MaterialTheme.colorScheme.surface,
                shape = RoundedCornerShape(topEnd = 20.dp, bottomEnd = 20.dp),
                modifier = Modifier.width(300.dp).fillMaxHeight(),
            ) {
                DrawerContent(taskCount = 2, onEntry = {})
            }
        }
    }

    @Test
    fun search() = shoot("search", ThemeMode.LIGHT) {
        Scaffold(
            topBar = {
                AtelierSearchTopBar(
                    selected = 0,
                    onSelect = {},
                    includeStatusBarPadding = false,
                    onBack = {},
                )
            },
        ) { padding ->
            Box(Modifier.padding(padding)) {
                TagSearchBody(
                    state = SearchUiState(
                        text = example("query"),
                        tags = GarmentTags(values = mapOf(TagDimension.SEASON.key to listOf(example("season")), TagDimension.OCCASION.key to listOf(example("work")))),
                        categoryIds = setOf("c4"),
                        aiConfigured = true,
                        searched = true,
                        results = sampleSummaries().filter { "c4" in it.categoryIds }
                            .map { SearchResult(it, score = 1f, matchedTerms = emptyList()) },
                        taxonomy = taxonomy,
                    ),
                    snackbar = remember { SnackbarHostState() },
                    actions = SearchActions(),
                )
            }
        }
    }

    private val describedOutfits = listOf(
        outfit("o1", "thumbs/look1.jpg").copy(name = "Shirt + Jeans", tags = OutfitTags("Light blue shirt with dark jeans",
            "A light blue shirt worn open over a white tee with dark straight jeans and canvas shoes. Relaxed and tidy.",
            listOf("everyday", "date"), listOf("warm", "cool"), listOf("casual", "minimalist"), socks = "white, no-show",
            score = 82, verdict = "The blues work well together and the open shirt adds a layer. The worn canvas shoes make it a little less sharp than it could be.",
            buys = listOf(BuyTip("Brown suede belt", "Breaks up the blue and gives the waist a clear line.", "men's brown suede belt"),
                BuyTip("White leather sneakers", "Cleaner than the canvas pair, so that it also works for dinner.", "men's white leather sneakers")))),
        outfit("o2", "thumbs/look2.jpg").copy(name = "Coat", tags = OutfitTags("Camel coat over knit", "A long camel coat over a cream knit.",
            listOf("work", "formal"), listOf("cold"), listOf("classic"), score = 64)),
        outfit("o3", "thumbs/look3.jpg").copy(name = "Grey hoodie + Shorts"),
    )

    @Test
    fun outfits() = shoot("outfits", ThemeMode.LIGHT) {
        Scaffold(bottomBar = { BottomBar(TopLevelDestination.OUTFITS, onSelect = {}, onAdd = {}) }) { padding ->
            Box(Modifier.padding(padding)) { OutfitsContent(OutfitsUiState(false, describedOutfits), OutfitsActions()) }
        }
    }

    private val stylistPieces = listOf("jeans" to TryOnSlot.BOTTOM, "tee" to TryOnSlot.TOP, "sneaker" to TryOnSlot.SHOES, "shirt" to TryOnSlot.TOP, "coat" to TryOnSlot.OUTER)
        .associate { (key, slot) -> key to StylistDeckPiece(key, WornGarment(key), key, null, example(key), "thumbs/$key.jpg", null, slot, emptyList()) }

    private val todaysLooks = listOf(
        AiOutfitProposal("Easy city blues", "Fresh and calm", "The pale shirt lifts the dark denim, and the canvas shoes keep it relaxed.", listOf("shirt", "jeans", "sneaker"), mapOf("shirt" to Tuck.HALF), "white, no-show"),
        AiOutfitProposal("Camel over white", "Warm and simple", "The coat adds structure to a plain tee.", listOf("tee", "coat", "jeans", "sneaker")),
    )

    /** One outfit that is liked, one that isn't, and one that got a better version */
    private val ratedOutfits = describedOutfits.mapIndexed { i, outfit -> outfit.copy(garmentIds = listOf("g$i", "jeans")) }
    private val someRatings = mapOf(true to 0, false to 1).entries.associate { (liked, i) -> OutfitRating.idOf(ratedOutfits[i].pieceKeys) to liked } +
        (OutfitRating.idOf(todaysLooks[0].garmentIds) to true)
    private val upgrade = OutfitUpgrade("o1", listOf("shirt", "jeans", "sneaker"), listOf("sneaker"), "The canvas shoes make the blue tones look fresher and more relaxed.", 0)

    @Composable
    private fun OutfitsPage(state: OutfitsUiState) {
        CompositionLocalProvider(LocalLookTools provides LookTools(ratings = someRatings)) {
            Scaffold(contentWindowInsets = WindowInsets(0, 0, 0, 0), bottomBar = { BottomBar(TopLevelDestination.OUTFITS, onSelect = {}, onAdd = {}) }) { padding ->
                Box(Modifier.padding(padding)) { OutfitsContent(state, OutfitsActions()) }
            }
        }
    }

    /** With the looks of the day, ratings and the mark of a better version */
    @Test
    @Config(qualifiers = "+w360dp-h1500dp")
    fun outfitsToday() = shoot("outfits-today", ThemeMode.LIGHT) {
        OutfitsPage(OutfitsUiState(false, ratedOutfits, ratings = someRatings, upgrades = mapOf("o1" to upgrade), daily = DailyState(false, Occasion.WORK, todaysLooks), pieces = stylistPieces))
    }

    /** Seven outfits for all times of the year, on a cold and rainy winter day */
    private val yearRound = listOf("Camel coat over knit" to listOf("cold", "rain"), "Navy suit" to listOf("cool", "cold"), "White tee with jeans" to listOf("warm"),
        "Linen blazer with chinos" to listOf("warm", "hot"), "Grey hoodie with shorts" to listOf("cool")).mapIndexed { i, (name, weather) ->
        outfit("y$i", "thumbs/look${i % 3 + 1}.jpg").copy(name = name, garmentIds = listOf("y$i"), tags = OutfitTags(name, "Worn together.", listOf(if (i % 2 == 0) "everyday" else "formal"), weather, score = 88 - i * 6))
    }
    private val winterDay = Today(Season.WINTER, WeatherPlace("Lyon", "France", 45.7, 4.8), DayWeather("2026-12-31", 0, now = 3, low = -1, high = 4, feels = 1, rain = true))
    private val yearRoundSeasons = mapOf("y0" to setOf(Season.WINTER), "y1" to setOf(Season.AUTUMN, Season.WINTER), "y2" to Season.entries.toSet(),
        "y3" to setOf(Season.SPRING, Season.SUMMER), "y4" to emptySet())
    private val recolored = OutfitChanges(listOf(ChangedPiece("shirt", "shirt", "Light blue shirt", setOf(PieceChange.COLORS, PieceChange.FIT)), ChangedPiece("jeans", "jeans", "Dark jeans", setOf(PieceChange.PHOTO))))

    private fun yearRoundState(filter: OutfitFilter = OutfitFilter(), today: Today = winterDay) = OutfitsUiState(
        false, yearRound, filter, hasChatProvider = true, ratings = mapOf(OutfitRating.idOf(listOf("y4")) to false).takeIf { OutfitMark.DISLIKED in filter.options }.orEmpty(), today = today,
        seasons = yearRoundSeasons, changes = mapOf("y1" to recolored), pictureCost = 0.062,
    )

    /** What fits the season first, and the rest under a title of its own */
    @Test
    @Config(qualifiers = "+w360dp-h1900dp")
    fun outfitsSeasons() = shoot("outfits-seasons", ThemeMode.LIGHT) { OutfitsPage(yearRoundState()) }

    @Test
    @Config(qualifiers = "+w360dp-h1200dp")
    fun outfitsForToday() = shoot("outfits-for-today", ThemeMode.DARK) { OutfitsPage(yearRoundState(OutfitFilter(today = true))) }

    @Test
    fun outfitsRemakeFailed() = shoot("outfits-remake-failed", ThemeMode.LIGHT) {
        OutfitsPage(yearRoundState().copy(remakeErrors = mapOf("y1" to "The image service rejected the request. Try again later.")))
    }

    @Test
    fun outfitsDisliked() = shoot("outfits-disliked", ThemeMode.LIGHT) { OutfitsPage(yearRoundState(OutfitFilter(options = setOf(OutfitMark.DISLIKED)), Today(Season.WINTER))) }

    @Test
    fun outfitsNoWeather() = shoot("outfits-no-weather", ThemeMode.LIGHT) { OutfitsPage(yearRoundState(today = Today(Season.WINTER, winterDay.place, failed = true))) }

    /** Several filters, sorted by score, with the search open */
    @Test
    fun outfitsSorted() = shoot("outfits-sorted", ThemeMode.LIGHT) {
        OutfitsPage(yearRoundState(OutfitFilter("w", options = setOf(WhenWorn.WINTER, WhenWorn.SUMMER, ForOccasion(Occasion.EVERYDAY), ForOccasion(Occasion.FORMAL), OutfitMark.GOOD))).copy(sort = OutfitSort.SCORE))
    }

    @Test
    fun outfitFilters() = shoot("outfit-filters", ThemeMode.LIGHT) { FiltersPage(OutfitFilter(options = setOf(WhenWorn.WINTER, ForOccasion(Occasion.EVERYDAY)))) }

    @Test
    fun outfitFiltersDark() = shoot("outfit-filters-dark", ThemeMode.DARK) { FiltersPage(OutfitFilter()) }

    @Composable
    private fun FiltersPage(filter: OutfitFilter) {
        Surface(color = MaterialTheme.colorScheme.surface) { Column {
            SheetTitle("Filters") {}
            FilterOptions(yearRoundState(filter).copy(ratings = mapOf(OutfitRating.idOf(listOf("y0")) to true, OutfitRating.idOf(listOf("y3")) to false)), OutfitsActions()) {}
        } }
    }

    @Test
    fun outfitChanged() = shoot("outfit-changed", ThemeMode.LIGHT) {
        val state = OutfitDetailUiState(false, ratedOutfits.first(), seasons = setOf(Season.SPRING, Season.SUMMER), changes = recolored, pictureCost = 0.062)
        Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surface)) {
            OutfitChangedCard(state, onKeep = {})
            OutfitTagsCard(state, {}, {})
        }
    }

    @Test
    fun outfitChosenSeason() = shoot("outfit-chosen-season", ThemeMode.DARK) {
        Surface(Modifier.fillMaxSize()) {
            Column {
                OutfitTagsCard(OutfitDetailUiState(false, describedOutfits.first().let { it.copy(tags = it.tags!!.copy(seasons = listOf("autumn"))) }, seasons = setOf(Season.AUTUMN)), {}, {})
                OutfitTagsCard(OutfitDetailUiState(false, describedOutfits.last(), seasons = emptySet()), {}, {})
            }
        }
    }

    @Test
    fun weatherCity() = shoot("weather-city", ThemeMode.LIGHT) {
        Surface(Modifier.fillMaxSize()) {
            Column(Modifier.padding(20.dp)) {
                CityPicker(winterDay.place, "Lyon", {}, searching = false, failed = false,
                    found = listOf(WeatherPlace("Lyon", "Auvergne-Rhône-Alpes, France", 45.7, 4.8), WeatherPlace("Lyons", "New York, United States", 43.0, -77.0)), onSearch = {}, onChoose = {})
            }
        }
    }

    @Test
    fun outfitsTodayFirst() = shoot("outfits-today-first", ThemeMode.DARK) {
        OutfitsPage(OutfitsUiState(false, pieces = stylistPieces, daily = DailyState(false, error = "No connection")))
    }

    @Test
    fun outfitsTodayOff() = shoot("outfits-today-off", ThemeMode.LIGHT) {
        OutfitsPage(OutfitsUiState(false, ratedOutfits, OutfitFilter(), pieces = stylistPieces, daily = DailyState(false, off = true)))
    }

    @Test
    fun outfitUpgrade() = shoot("outfit-upgrade", ThemeMode.LIGHT) {
        CompositionLocalProvider(LocalLookTools provides LookTools(ratings = someRatings)) {
            val state = OutfitDetailUiState(false, ratedOutfits.first(), upgrade = upgrade, upgradePieces = upgrade.pieces.map(stylistPieces::getValue))
            Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surface)) {
                OutfitUpgradeCard(state, onDismiss = {})
                OutfitTagsCard(state, {}, {})
            }
        }
    }

    private fun storeItem(id: String, name: String, image: String, looks: List<AiOutfitProposal> = emptyList(), tryOns: List<Outfit> = emptyList()) =
        StoreItem(id, sampleGarment().copy(id = id, name = name, images = sampleGarment().images.take(1).map { it.copy(fileName = "thumbs/$image.jpg", thumbName = "thumbs/$image.jpg") }), "coat", looks, tryOns, now)

    private val coatLooks = listOf(todaysLooks[1], AiOutfitProposal("Office ready", "Sharp", "The shirt makes the coat dressier.", listOf("shirt", "coat", "jeans")))

    @Test
    fun store() = shoot("store", ThemeMode.LIGHT) {
        StoreContent(StoreUiState(false, listOf(
            storeItem("s1", "Camel wool coat", "coat", coatLooks, listOf(outfit("t1", "thumbs/look2.jpg"))),
            storeItem("s2", "", "bag"),
        ), StoreWork(running = mapOf("s2" to StoreStep.READING))))
    }

    @Test
    fun storeEmpty() = shoot("store-empty", ThemeMode.DARK) { StoreContent(StoreUiState(false, hasChatProvider = false)) }

    @Test
    @Config(qualifiers = "+h1700dp")
    fun storeItem() = shoot("store-item", ThemeMode.LIGHT) {
        val made = outfit("t1", "thumbs/look2.jpg").copy(garmentIds = coatLooks[0].garmentIds)
        StoreItemContent(StoreItemUiState(false, storeItem("s1", "Camel wool coat", "coat", coatLooks, listOf(made)), own = listOf("coat", "tee").map(stylistPieces::getValue), pieces = stylistPieces))
    }

    @Test
    fun storeItemMatching() = shoot("store-item-matching", ThemeMode.DARK) {
        StoreItemContent(StoreItemUiState(false, storeItem("s1", "Camel wool coat", "coat"), step = StoreStep.MATCHING, pieces = stylistPieces))
    }

    @Test
    fun outfitsFiltered() = shoot("outfits-filtered", ThemeMode.DARK) {
        OutfitsContent(
            OutfitsUiState(false, describedOutfits, OutfitFilter(options = setOf(ForOccasion(Occasion.WORK), ForWeather(Weather.COLD))), tagger = OutfitTaggerState(running = setOf("o3"))),
            OutfitsActions(),
        )
    }

    @Test
    fun outfitsNoMatch() = shoot("outfits-none", ThemeMode.LIGHT) {
        OutfitsContent(OutfitsUiState(false, describedOutfits, OutfitFilter("raincoat"), tagger = OutfitTaggerState(failed = mapOf("o3" to "No connection"))), OutfitsActions())
    }

    @Test
    fun outfitsEmpty() = shoot("outfits-empty", ThemeMode.LIGHT) { OutfitsContent(OutfitsUiState(false), OutfitsActions()) }

    @Test
    fun outfitTags() = shoot("outfit-tags", ThemeMode.LIGHT) {
        Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surface)) {
            OutfitTagsCard(OutfitDetailUiState(false, describedOutfits.first()), {}, {})
            OutfitTagsCard(OutfitDetailUiState(false, describedOutfits.last(), describing = true), {}, {})
        }
    }

    @Test
    fun outfitScore() = shoot("outfit-score", ThemeMode.LIGHT) { ScoredOutfit(describedOutfits.first()) }

    @Test
    fun outfitScoreMissing() = shoot("outfit-score-missing", ThemeMode.DARK) { ScoredOutfit(describedOutfits.first().let { it.copy(tags = it.tags!!.copy(score = null)) }) }

    @Composable
    private fun ScoredOutfit(outfit: Outfit) {
        Surface(Modifier.fillMaxSize()) {
            Column {
                val sneakers = stylistPieces.getValue("sneaker")
                val tips = outfit.tags!!.buys.let { (belt, shoes) -> listOf(OutfitTip(shoes, sneakers, listOf("shirt", "jeans", "sneaker").map(stylistPieces::getValue)), OutfitTip(belt)) }
                OutfitScoreCard(OutfitDetailUiState(false, outfit, tips = tips), onRate = {}, onSearchShops = {})
                OutfitTagsCard(OutfitDetailUiState(false, outfit), {}, {})
            }
        }
    }

    @Test
    fun tryOn() = shoot("try-on", ThemeMode.LIGHT) {
        Scaffold(bottomBar = { BottomBar(TopLevelDestination.TRY_ON, onSelect = {}, onAdd = {}) }) { padding ->
            Box(Modifier.padding(padding)) {
                TryOnContent(
                    state = TryOnUiState(
                        loading = false,
                        models = listOf(
                            model("m1", example("model_me"), "thumbs/look1.jpg", default = true),
                            model("m2", example("model_mother"), "thumbs/look3.jpg"),
                            model("m3", example("model_new"), null),
                        ),
                        garments = listOf(
                            WearableGarment("1", example("tee"), "thumbs/tee.jpg", TryOnSlot.TOP),
                            WearableGarment("7", example("shirt"), "thumbs/shirt.jpg", TryOnSlot.TOP),
                            WearableGarment("5", example("coat"), "thumbs/coat.jpg", TryOnSlot.OUTER),
                            WearableGarment("4", example("jeans"), "thumbs/jeans.jpg", TryOnSlot.BOTTOM),
                        ),
                        // 上装叠穿两件：T 恤在里、衬衫在外
                        selection = mapOf(TryOnSlot.TOP to listOf("1", "7"), TryOnSlot.BOTTOM to listOf("4")),
                        history = listOf(
                            outfit("o1", "thumbs/look2.jpg"),
                            outfit("o2", "thumbs/look1.jpg"),
                            outfit("o3", "thumbs/look3.jpg"),
                        ),
                        poses = PosePresets.all,
                    ),
                    snackbar = remember { SnackbarHostState() },
                    actions = TryOnActions(),
                )
            }
        }
    }

    /** 试穿页下半部分：动作、视角、“妆容与表情”与生成按钮（加高屏幕才拍得到） */
    @Test
    @Config(qualifiers = "+h1700dp")
    fun tryOnOptions() = shoot("try-on-options", ThemeMode.LIGHT) {
        TryOnContent(
            state = TryOnUiState(
                loading = false,
                models = listOf(model("m1", example("model_me"), "thumbs/look1.jpg", default = true)),
                garments = listOf(
                    WearableGarment("7", example("shirt"), "thumbs/shirt.jpg", TryOnSlot.TOP),
                    WearableGarment("8", example("coat"), "thumbs/coat.jpg", TryOnSlot.OUTER),
                ),
                selection = mapOf(TryOnSlot.TOP to listOf("7"), TryOnSlot.OUTER to listOf("8")),
                poses = PosePresets.all,
                look = LookOverride(makeup = Makeup.GLOW, expression = Expression.SWEET),
                imageCost = 0.034,
            ),
            snackbar = remember { SnackbarHostState() },
            actions = TryOnActions(),
        )
    }

    @Test
    fun lookSheet() = shoot("look-sheet", ThemeMode.LIGHT) {
        Box(Modifier.fillMaxSize()) {
            SampleForm()
            Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.4f)))
            Surface(
                color = MaterialTheme.colorScheme.surface,
                shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
                modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth(),
            ) {
                Column {
                    SheetTitle("Makeup and expression", onClose = {})
                    LookOverrideContent(
                        base = ModelLook(),
                        override = LookOverride(makeup = Makeup.GLOW, expression = Expression.SWEET),
                        onChange = {},
                        onDone = {},
                    )
                }
            }
        }
    }

    /** 编辑模特页：头肩特写与“外观风格”卡片 */
    @Test
    fun modelLook() = shoot("model-look", ThemeMode.LIGHT) {
        Column(
            Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).padding(top = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            FormCard(title = "Model images") {
                FormBlock {
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        listOf("look1", "look2", "look3").forEach { name ->
                            Box(Modifier.weight(1f).aspectRatio(3f / 4f).clip(MaterialTheme.shapes.medium)) {
                                GeneratedImage("thumbs/$name.jpg", Modifier.fillMaxSize(), aiGenerated = false)
                            }
                        }
                    }
                    HeadReferenceRow("thumbs/look1.jpg", Modifier.padding(top = 12.dp))
                }
            }
            ModelLookCard(look = ModelLook(expression = Expression.SMILE), onChange = {})
        }
    }

    @Test
    @Config(qualifiers = "+h1100dp")
    fun modelDetails() = shoot("model-details", ThemeMode.LIGHT) {
        Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).padding(top = 12.dp)) {
            ModelLookCard(look = ModelLook(details = listOf(LookDetail("Hair color", "Copper red with lighter tips"), LookDetail("Tattoos", ""))), onChange = {})
        }
    }

    /** The header has to fit on a small phone too */
    @Test
    @Config(qualifiers = "+w360dp-h740dp")
    fun wardrobeSmall() = shoot("wardrobe-small", ThemeMode.LIGHT) { WardrobeHome() }

    @Test
    @Config(qualifiers = "+w360dp-h740dp")
    fun shoppingSmall() = shoot("shopping-small", ThemeMode.LIGHT) { ShoppingPage(filled = true) }

    @Composable
    private fun WardrobeHome(notice: WardrobeNotice? = null, drawing: Set<String> = emptySet()) {
        Scaffold(
            contentWindowInsets = WindowInsets(0, 0, 0, 0),
            bottomBar = { BottomBar(TopLevelDestination.WARDROBE, onSelect = {}, onAdd = {}, badges = mapOf(TopLevelDestination.SETTINGS to 2)) },
        ) { padding ->
            Box(Modifier.padding(padding)) {
                WardrobeContent(
                    state = WardrobeUiState(
                        loading = false,
                        garments = sampleSummaries(),
                        totalCount = 128,
                        taxonomy = taxonomy,
                        filters = WardrobeFilters(),
                        pendingAnalysis = if (notice == null) 3 else 0,
                        aiConfigured = true,
                    ),
                    importProgress = null,
                    failedAnalysis = 0,
                    snackbar = remember { SnackbarHostState() },
                    actions = WardrobeActions(),
                    notice = notice,
                    drawing = drawing,
                )
            }
        }
    }

    // ---------------------------------------------------------------- Thumbnails, suggestions and AI costs

    @Test
    fun usage() = shoot("usage", ThemeMode.LIGHT) { UsagePage() }

    @Test
    @Config(qualifiers = "+h1700dp")
    fun usageFull() = shoot("usage-full", ThemeMode.LIGHT) { UsagePage() }

    @Test
    fun usageDark() = shoot("usage-dark", ThemeMode.DARK) { UsagePage() }

    @Composable
    private fun UsagePage() {
        fun row(feature: AiFeature, model: String, cost: Double?, images: Int) =
            AiUsageEntity(at = now, feature = feature.name, provider = "OpenAI", model = model, inputTokens = 1800, cachedInputTokens = 0,
                imageInputTokens = 1500, outputTokens = 1132, images = images, cost = cost)
        val openAi = AiProviderConfig("o", "OpenAI", apiFormat = ApiFormat.OPENAI_IMAGES, baseUrl = "https://api.openai.com/v1", apiKey = "", model = "gpt-image-2")
        Scaffold(containerColor = MaterialTheme.colorScheme.background, topBar = { SubPageTopBar(stringResource(R.string.usage_title), onBack = {}) }) { padding ->
            UsageContent(
                UsageUiState(
                    loading = false,
                    totals = listOf(
                        AiUsageTotal(AiFeature.TRY_ON.name, 9, 9, 24_000, 0.412, 0),
                        AiUsageTotal(AiFeature.THUMBNAIL.name, 42, 42, 51_000, 0.301, 0),
                        AiUsageTotal(AiFeature.TAGGING.name, 42, 0, 96_000, 0.012, 1),
                        AiUsageTotal(AiFeature.SHOPPING.name, 3, 0, 9_000, 0.002, 0),
                    ),
                    recent = listOf(row(AiFeature.TRY_ON, "gpt-image-2.6-sunburst", 0.0461, 1), row(AiFeature.THUMBNAIL, "gpt-image-2.5-flare", 0.0071, 1), row(AiFeature.TAGGING, "gpt-6-luna", null, 0)),
                    images = AppSettings.PRESET_TASKS.associateWith { UsageViewModel.imageCosts(it, openAi, AppSettings()) },
                    missingThumbnails = 14,
                    cheaper = listOf(CheaperModel("c", "ChatGPT", "gpt-5.4-mini", "gpt-6-luna")),
                ),
                UsageActions(),
                Modifier.padding(padding),
            )
        }
    }

    @Test
    fun shopping() = shoot("shopping", ThemeMode.LIGHT) { ShoppingPage(filled = true) }

    @Test
    fun shoppingDark() = shoot("shopping-dark", ThemeMode.DARK) { ShoppingPage(filled = true) }

    @Test
    fun shoppingEmpty() = shoot("shopping-empty", ThemeMode.LIGHT) { ShoppingPage(filled = false) }

    @Test
    fun styleMe() = shoot("style-me", ThemeMode.LIGHT) { StyleMe() }

    @Test
    fun styleMeEarlier() = shoot("style-me-earlier", ThemeMode.LIGHT) { EarlierLooksPage(filled = true) }

    @Test
    fun styleMeEarlierDark() = shoot("style-me-earlier-dark", ThemeMode.DARK) { EarlierLooksPage(filled = true) }

    @Test
    fun styleMeEarlierEmpty() = shoot("style-me-earlier-empty", ThemeMode.LIGHT) { EarlierLooksPage(filled = false) }

    @Composable
    private fun EarlierLooksPage(filled: Boolean) {
        val looks = todaysLooks.mapIndexed { i, look -> EarlierLook(look, if (i == 0) "Gallery" else "Work", now - i * 86_400_000, daily = i == 1) } +
            EarlierLook(AiOutfitProposal("", "", "", listOf("tee", "jeans")))
        Surface(color = MaterialTheme.colorScheme.background) {
            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                DeckModeTabs(OutfitDeckMode.EARLIER, onSelect = {})
                EarlierLooks(if (filled) looks else emptyList(), stylistPieces, onRemove = {})
            }
        }
    }

    @Test
    fun styleMeAllSeen() = shoot("style-me-all-seen", ThemeMode.DARK) { StyleMe("ALL_SEEN") }

    @Composable
    private fun StyleMe(error: String? = null) {
        val pieces = listOf("jeans" to TryOnSlot.BOTTOM, "shirt" to TryOnSlot.TOP, "sneaker" to TryOnSlot.SHOES)
            .associate { (key, slot) -> key to StylistDeckPiece(key, WornGarment(key), key, null, example(key), "thumbs/$key.jpg", null, slot, emptyList()) }
        val looks = List(12) { AiOutfitProposal("Easy city blues", "Fresh and calm", "The pale shirt lifts the dark denim, and the canvas shoes keep it relaxed.", listOf("shirt", "jeans", "sneaker"), mapOf("shirt" to if (error == null) Tuck.IN else Tuck.HALF), "dark navy, crew") }
        Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).verticalScroll(rememberScrollState()).padding(16.dp)) {
            AiStylistDeckBody(
                aiConfigured = true, stylistState = AiStylistUiState(proposals = looks, activeIndex = 6, error = error), pieceByKey = pieces, taxonomy = taxonomy,
                onWishChange = {}, onGenerate = {}, onSelectProposal = {}, onToggleGarment = {}, onSelectAllGarments = {}, onTogglePin = {},
                onOpenAiSettings = {}, onSwitchToFlip = {}, onOpenPiece = { _, _ -> }, onSendToTryOn = { _, _ -> }, now = Season.WINTER,
            )
        }
    }

    @Composable
    private fun ShoppingPage(filled: Boolean) {
        val owned = listOf("jeans" to TryOnSlot.BOTTOM, "tee" to TryOnSlot.TOP, "sneaker" to TryOnSlot.SHOES, "shirt" to TryOnSlot.TOP)
            .associate { (key, slot) -> key to StylistDeckPiece(key, WornGarment(key), key, null, example(key), "thumbs/$key.jpg", null, slot, emptyList()) }
        val suggestions = listOf(
            ShoppingSuggestion("Navy unstructured blazer", "Blazer", listOf("navy"), "Relaxed fit, patch pockets, hip length",
                "You have casual tops and jeans but no smart layer. This turns them into an outfit for work or dinner.", "navy unstructured blazer", listOf("jeans", "tee", "shirt")),
            ShoppingSuggestion("White leather sneakers", "Shoes", listOf("white"), "Low, plain, rubber sole", "Lighter than your canvas pair and works with the dress too.", "white leather sneakers", listOf("jeans", "shirt")),
        ).mapIndexed { i, idea -> if (i == 0) idea.copy(at = now - 86_400_000) else idea.copy(wish = "Something for the office", at = now) }
        Scaffold(contentWindowInsets = WindowInsets(0, 0, 0, 0), bottomBar = { BottomBar(TopLevelDestination.SHOPPING, onSelect = {}, onAdd = {}) }) { padding ->
            Box(Modifier.padding(padding)) {
                ShoppingContent(ShoppingUiState(if (filled) ShoppingState(wish = "Something for the office", suggestions = suggestions) else ShoppingState(), owned, wearer = if (filled) BodyGender.MALE else BodyGender.NEUTRAL,
                    have = owned.filterKeys { it == "shirt" }.mapKeys { suggestions[0].title }))
            }
        }
    }

    @Test
    fun wardrobeThumbnailOffer() = shoot("wardrobe-thumbnail-offer", ThemeMode.LIGHT) { WardrobeHome(WardrobeNotice.Thumbnails(42, 0.25), drawing = setOf("2")) }

    @Test
    fun wardrobeTranslateOffer() = shoot("wardrobe-translate-offer", ThemeMode.DARK) { WardrobeHome(WardrobeNotice.Translate(17)) }

    @Test
    @Config(qualifiers = "+h1400dp")
    fun garmentThumbnail() = shoot("garment-thumbnail", ThemeMode.LIGHT) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            GarmentDetailContent(garment = sampleGarment(), taxonomy = taxonomy, thumbnail = CatalogThumbnail("thumbs/tee.jpg"))
        }
    }

    /** The sample photo as it would look under a yellow lamp */
    private fun yellowPhoto(): Bitmap {
        val good = BitmapFactory.decodeFile(File(context.filesDir, "thumbs/shirt.jpg").path)
        val copy = Bitmap.createBitmap(good.width, good.height, Bitmap.Config.ARGB_8888)
        val paint = android.graphics.Paint().apply { colorFilter = android.graphics.ColorMatrixColorFilter(PhotoColors.matrix(ColorAdjust(0.45f, -0.1f))) }
        android.graphics.Canvas(copy).drawBitmap(good, 0f, 0f, paint)
        return copy
    }

    @Composable
    private fun ColorEditor(adjust: ColorAdjust) =
        PhotoColorPage(Preview.Ready(yellowPhoto()), adjust, others = 1, onApply = { _, _ -> }, onDismiss = {})

    @Test
    fun photoColorsBefore() = shoot("photo-colors-before", ThemeMode.LIGHT) { ColorEditor(ColorAdjust()) }

    @Test
    fun photoColorsAfter() = shoot("photo-colors-after", ThemeMode.LIGHT) { ColorEditor(ColorAdjust(-0.45f, 0.1f)) }

    @Test
    fun photoColorsDark() = shoot("photo-colors-dark", ThemeMode.DARK) { ColorEditor(ColorAdjust(-0.45f, 0.1f, 0f, saturation = 0.4f, brightness = -0.3f)) }

    @Test
    fun photoStrip() = shoot("photo-strip", ThemeMode.LIGHT) {
        val photos = sampleGarment().images.take(2)
        Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
            SubPageTopBar("Edit item", onBack = {})
            PhotoStrip(
                images = listOf(DraftImage.Existing(photos[0]), DraftImage.Existing(photos[1].copy(closeUp = true, texture = "Fine, soft twill weave with a slight sheen and flat double stitching."))),
                importing = false, onRemove = {}, onMakeCover = {}, onCamera = {}, onGallery = {},
            )
        }
    }

    @Test
    fun photoActions() = shoot("photo-actions", ThemeMode.LIGHT) {
        val photos = sampleGarment().images.take(2)
        ActionSheetContent(photoActions(
            DraftImage.Existing(photos[1].copy(closeUp = true, originalFile = "images/a.jpg")), photos.map { DraftImage.Existing(it) },
            {}, {}, { _, _ -> }, {}, {},
        ), null) {}
    }

    @Test
    fun garmentFixColors() = shoot("garment-fix-colors", ThemeMode.LIGHT) {
        GarmentDetailContent(garment = sampleGarment().let { it.copy(tags = it.tags.with(TagDimension.FIT, listOf("loose"))) }, taxonomy = taxonomy, onFixColors = {}, onFit = {})
    }

    @Test
    fun thumbnailCards() = shoot("thumbnail-cards", ThemeMode.LIGHT) {
        Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).padding(16.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            listOf(
                CatalogThumbnail(null),
                CatalogThumbnail("thumbs/tee.jpg"),
                CatalogThumbnail(null, CatalogJob("g", "Coat", null, StepState.Running)),
                CatalogThumbnail(null, CatalogJob("g", "Coat", null, StepState.Failed("Your OpenAI balance is empty"))),
            ).forEach { CatalogThumbnailCard(it, {}, {}, {}) }
        }
    }

    /** @param hardware 用硬件渲染截图：模糊等 RenderEffect 只在硬件渲染时生效（玻璃效果的标识需要） */
    private fun shoot(name: String, theme: ThemeMode, dynamic: Boolean = false, hardware: Boolean = false, content: @Composable () -> Unit) {
        if (hardware) System.setProperty("robolectric.pixelCopyRenderMode", "hardware")
        try {
            compose.setContent {
                val locale = LocalConfiguration.current.locales[0]
                check(LocaleListCompat.matchesLanguageAndScript(Locale.forLanguageTag(localeTag), locale)) {
                    "Expected screenshot in $localeTag, got $locale"
                }
                WardrobeTheme(themeMode = theme, dynamicColor = dynamic) { content() }
            }
            // 等图片在后台解码完成
            repeat(30) {
                Thread.sleep(50)
                compose.waitForIdle()
            }
            val bitmap = compose.onRoot().captureToImage().asAndroidBitmap()
            File(outDir, "$name.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        } finally {
            if (hardware) System.clearProperty("robolectric.pixelCopyRenderMode")
        }
    }

    // ------------------------------------------------------------------ 示例数据

    private val now = 1_759_000_000_000L

    private fun item(id: String, kind: TaxonomyKind, name: String, order: Int) =
        TaxonomyItem(id = id, kind = kind, name = name, sortOrder = order, createdAt = now, updatedAt = now)

    private val taxonomy = TaxonomySnapshot(
        listOf("tops", "shirts", "trousers", "dresses", "coats", "shoes", "bags", "accessories")
            .mapIndexed { i, key -> item("c$i", TaxonomyKind.CATEGORY, example(key), i) } +
            listOf("minimal", "work", "vintage").mapIndexed { i, key -> item("s$i", TaxonomyKind.STYLE, example(key), i) } +
            listOf("closet_a", "closet_b", "shoe_rack").mapIndexed { i, key -> item("l$i", TaxonomyKind.LOCATION, example(key), i) },
    )

    private fun summary(
        id: String,
        name: String,
        image: String,
        category: String,
        location: String? = null,
        favorite: Boolean = false,
        status: AnalysisStatus = AnalysisStatus.DONE,
    ): GarmentSummary {
        val (w, h) = sizes.getValue(image)
        return GarmentSummary(
            id = id,
            name = name,
            categoryIds = listOf(category),
            locationId = location,
            thumbName = "thumbs/$image.jpg",
            favorite = favorite,
            primaryColor = null,
            aiStatus = status,
            createdAt = now,
            updatedAt = now,
            coverAspect = w.toFloat() / h,
        )
    }

    private fun sampleSummaries() = listOf(
        summary("1", example("tee"), "tee", "c0", "l0", status = AnalysisStatus.RUNNING),
        summary("2", example("dress"), "dress", "c3", "l0", favorite = true),
        summary("3", example("sneaker"), "sneaker", "c5", "l2", favorite = true),
        summary("4", example("jeans"), "jeans", "c2", "l1"),
        summary("5", example("coat"), "coat", "c4", "l1"),
        summary("6", example("hat"), "hat", "c7"),
        summary("7", example("shirt"), "shirt", "c1", "l0"),
        summary("8", example("bag"), "bag", "c6"),
    )

    private fun model(id: String, name: String, image: String?, default: Boolean = false) = BodyProfile(
        id = id,
        name = name,
        heightCm = 165f,
        weightKg = 52f,
        bustCm = 84f,
        waistCm = 66f,
        hipCm = 90f,
        shoulderCm = 39f,
        inseamCm = 76f,
        isDefault = default,
        frontImage = image,
        createdAt = now,
        updatedAt = now,
    )

    private fun outfit(id: String, image: String) =
        Outfit(id = id, name = "", frontImage = image, createdAt = now, updatedAt = now)

    private fun sampleGarment(): Garment {
        fun image(id: String, name: String, order: Int): GarmentImage {
            val (w, h) = sizes.getValue(name)
            return GarmentImage(
                id = id,
                garmentId = "g",
                fileName = "thumbs/$name.jpg",
                thumbName = "thumbs/$name.jpg",
                width = w,
                height = h,
                sortOrder = order,
                createdAt = now,
                updatedAt = now,
            )
        }
        return Garment(
            id = "g",
            name = example("coat"),
            categoryIds = listOf("c4"),
            styleIds = listOf("s0", "s1"),
            locationId = "l1",
            notes = example("coat_notes"),
            tags = GarmentTags(
                values = mapOf(
                    TagDimension.COLOR.key to listOf(example("camel")),
                    TagDimension.SEASON.key to listOf(example("season")),
                    TagDimension.MATERIAL.key to listOf(example("wool")),
                ),
                description = example("coat_description"),
            ),
            brand = "COS",
            size = "M",
            price = 1290.0,
            favorite = true,
            images = listOf(image("i1", "coat", 0), image("i2", "shirt", 1), image("i3", "jeans", 2)),
            aiStatus = AnalysisStatus.DONE,
            analyzedBy = "qwen-vl-max",
            analyzedAt = now,
            createdAt = now,
            updatedAt = now,
        )
    }
}
