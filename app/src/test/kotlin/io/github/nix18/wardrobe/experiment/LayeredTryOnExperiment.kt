package io.github.nix18.wardrobe.experiment

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import io.github.nix18.wardrobe.core.ai.ImagePayload
import io.github.nix18.wardrobe.core.ai.image.TryOnAiService
import io.github.nix18.wardrobe.core.ai.prompt.ImagePrompts
import io.github.nix18.wardrobe.core.ai.prompt.PromptResolver
import io.github.nix18.wardrobe.core.domain.*
import io.github.nix18.wardrobe.core.model.*
import io.github.nix18.wardrobe.data.background.BackgroundRenderer
import io.github.nix18.wardrobe.data.image.ImageStore
import io.github.nix18.wardrobe.data.pose.PoseRenderer
import io.github.nix18.wardrobe.data.repo.*
import java.io.File
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.*
import okhttp3.OkHttpClient
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Opt-in regression: use an external source photo + production analysis, crop/store, pose and prompt code. Never commit source photos. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], application = Application::class)
class LayeredTryOnExperiment {
    @Test fun generate() = runBlocking {
        assumeTrue(System.getenv("WARDROBE_EXPERIMENT") == "1" && System.getenv("WARDROBE_LAYERED_PHOTO") != null)
        val json = Json { ignoreUnknownKeys = true; prettyPrint = true; encodeDefaults = true }
        val env = File(System.getProperty("user.home"), ".wardrobe-poc.env").readLines().map { it.trim() }
            .filter { !it.startsWith("#") && '=' in it }.associate { it.substringBefore('=').trim() to it.substringAfter('=').trim().removeSurrounding("\"") }
        val config = AiProviderConfig("experiment", "experiment", apiFormat = env["API_FORMAT"]?.let { ApiFormat.valueOf(it) } ?: ApiFormat.OPENAI_IMAGES,
            baseUrl = env.getValue("API_BASE"), apiKey = env.getValue("API_KEY"), model = env.getValue("API_MODEL"), timeoutSeconds = 480)
        val http = OkHttpClient.Builder().connectTimeout(30, TimeUnit.SECONDS).readTimeout(10, TimeUnit.MINUTES).writeTimeout(2, TimeUnit.MINUTES).callTimeout(15, TimeUnit.MINUTES).build()
        val service = TryOnAiService(http, PromptResolver())
        val store = ImageStore(ApplicationProvider.getApplicationContext())
        val out = File("../build/layered-experiment/" + LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss"))).apply { mkdirs() }
        val photo = store.importBytes(File(requireNotNull(System.getenv("WARDROBE_LAYERED_PHOTO"))).readBytes())
        val fixture = System.getenv("WARDROBE_PARTS_FILE")?.let { json.parseToJsonElement(File(it).readText()).jsonArray }
        val analysis = if (fixture == null) json.decodeFromString<GarmentAnalysis>(File(requireNotNull(System.getenv("WARDROBE_ANALYSIS_OUTPUT"))).readText())
            else GarmentAnalysis(parts = fixture.map { json.decodeFromJsonElement(TryOnPart.serializer(), it.jsonObject.getValue("part")) })
        val taxonomy = TaxonomySnapshot(DefaultTaxonomy.all(0))
        val draft = AnalysisMerger.apply(GarmentDraft(images = listOf(DraftImage.New(photo))), analysis, taxonomy, true)
        val parts = TryOnResolver.resolveParts(draft.tryOn, taxonomy.garmentTypesOf(draft.categoryIds), draft.tags)
        check(parts.size == analysis.parts.size) { "识别单品不能在解析/分类中丢失" }
        val totals = parts.groupingBy { it.type.slot }.eachCount()
        val seen = mutableMapOf<TryOnSlot, Int>()
        val infos = parts.map { part ->
            val layer = (seen[part.type.slot] ?: 0) + 1
            seen[part.type.slot] = layer
            ImagePrompts.GarmentInfo(part.type.slot, part.referenceDescription(taxonomy.catalog.name(part.categoryId)), layer, if (part.type.slot == TryOnSlot.ACCESSORY) 1 else totals.getValue(part.type.slot), sourceBox = part.bbox)
        }
        val garmentImage = store.readGarmentForAi(photo.fileName, null, 1536)
        File(out, "input_outfit.jpg").writeBytes(garmentImage.bytes)
        val refs = if (fixture == null) listOf(TryOnAiService.GarmentReference(garmentImage, infos, sharedPhoto = true)) else {
            val sources = fixture.map { it.jsonObject.getValue("source").jsonPrimitive.content }
            val imported = sources.distinct().associateWith { store.importBytes(File(it).readBytes()).fileName }
            val grouped = parts.indices.filter { parts[it].type.slot != TryOnSlot.ACCESSORY && parts[it].type.slot != TryOnSlot.HAT }.groupBy { sources[it] }.values.toList() +
                parts.indices.filter { parts[it].type.slot == TryOnSlot.ACCESSORY || parts[it].type.slot == TryOnSlot.HAT }.map { listOf(it) }
            grouped.map { group ->
                val shared = group.size > 1
                val image = store.readGarmentForAi(imported.getValue(sources[group.first()]), if (shared) null else parts[group.first()].bbox, 1024)
                TryOnAiService.GarmentReference(image, group.map { infos[it] }, sharedPhoto = shared)
            }
        }
        val pose = System.getenv("WARDROBE_POSE_LANDMARKS")?.let { path ->
            val raw = json.parseToJsonElement(File(path).readText()).jsonObject.getValue("landmarks").jsonArray.map { item ->
                if (item == JsonNull) null else item.jsonObject.let {
                    PoseFitter.Landmark(it.getValue("x").jsonPrimitive.float, it.getValue("y").jsonPrimitive.float, it.getValue("confidence").jsonPrimitive.float, it["z"]?.jsonPrimitive?.floatOrNull)
                }
            }
            val skeleton = requireNotNull(PoseFitter.fromBlazePose(raw))
            val poseImage = store.readPoseForAi(photo.fileName, false)
            File(out, "input_pose.jpg").writeBytes(poseImage.bytes)
            TryOnAiService.PoseInput(PoseRenderer.renderForAi(skeleton), "", photo = poseImage)
        }
        val modelDir = File(requireNotNull(System.getenv("WARDROBE_MODEL_DIR")))
        val front = store.importBytes(File(modelDir, "model_front.png").readBytes()).fileName
        val head = store.importBytes(File(modelDir, "model_head.png").readBytes()).fileName
        val scene = BackgroundPresets.get("background-window")!!
        val background = TryOnAiService.BackgroundInput(BackgroundRenderer.forAi(scene), scene.description)
        val generated = service.tryOn(config, store.readForAi(front, 1536), refs, pose = pose, identity = store.readForAi(head, 1024), background = background)
        File(out, "tryon_front.png").writeBytes(generated.bytes)
        File(out, "inventory.json").writeText(json.encodeToString(GarmentAnalysis.serializer(), analysis))
        println("Layered regression: ${parts.size} independent pieces retained; output ${out.canonicalPath}")
    }
}
