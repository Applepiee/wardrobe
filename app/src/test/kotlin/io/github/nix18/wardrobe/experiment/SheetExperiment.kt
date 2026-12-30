package io.github.nix18.wardrobe.experiment

import android.app.Application
import io.github.nix18.wardrobe.core.ai.ImagePayload
import io.github.nix18.wardrobe.core.ai.image.TryOnAiService
import io.github.nix18.wardrobe.core.ai.prompt.ImagePrompts
import io.github.nix18.wardrobe.core.ai.prompt.PromptResolver
import io.github.nix18.wardrobe.core.domain.BackgroundPresets
import io.github.nix18.wardrobe.data.background.BackgroundRenderer
import io.github.nix18.wardrobe.core.domain.ModelPresets
import io.github.nix18.wardrobe.core.domain.ModelSheet
import io.github.nix18.wardrobe.core.domain.PoseFitter
import kotlinx.serialization.json.*
import io.github.nix18.wardrobe.core.domain.PosePresets
import io.github.nix18.wardrobe.core.domain.ReferenceCleaner
import io.github.nix18.wardrobe.core.domain.toGuide
import io.github.nix18.wardrobe.core.model.AiProviderConfig
import io.github.nix18.wardrobe.core.model.ApiFormat
import io.github.nix18.wardrobe.core.model.BodyProfile
import io.github.nix18.wardrobe.core.model.Expression
import io.github.nix18.wardrobe.core.model.LookOverride
import io.github.nix18.wardrobe.core.model.Makeup
import io.github.nix18.wardrobe.core.model.PhotoStyle
import io.github.nix18.wardrobe.core.model.PoseTemplate
import io.github.nix18.wardrobe.core.model.Retouch
import io.github.nix18.wardrobe.core.model.TryOnSlot
import io.github.nix18.wardrobe.data.pose.PoseRenderer
import java.awt.Color
import java.awt.Font
import java.awt.RenderingHints
import java.awt.image.BufferedImage
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.text.SimpleDateFormat
import java.util.Collections
import java.util.Date
import java.util.concurrent.TimeUnit
import javax.imageio.IIOImage
import javax.imageio.ImageIO
import javax.imageio.ImageWriteParam
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Checks the whole image chain with real, paid calls (about 4 images): draws a model sheet, cuts it, dresses the front view
 * and repeats that with two other looks, then puts everything in one overview. For tuning prompts, cutting and sizes.
 *
 * Skipped unless WARDROBE_EXPERIMENT=1 is set and ~/.wardrobe-poc.env exists (outside the repository) with
 * API_BASE / API_KEY / API_MODEL and optionally API_FORMAT (default OPENAI_IMAGES):
 *   WARDROBE_EXPERIMENT=1 ./gradlew :app:testDebugUnitTest --tests '*SheetExperiment.generate'
 * Results go to build/sheet-experiment/<time>/ (ignored by git); keys are never written anywhere.
 * WARDROBE_MODEL_DIR=<earlier result>: reuse its model_*.png instead of drawing a new sheet.
 * WARDROBE_GARMENTS=coat: only a coat, photographed on a person who wears a red dress under it, to check that the dress stays out.
 * WARDROBE_GARMENTS=outfit-pants: only the trousers from a photo of a whole outfit.
 * WARDROBE_VARIANTS=0: skip the two other looks. WARDROBE_POSE=<built-in pose id>: try on in that pose.
 * WARDROBE_POSE_LANDMARKS=<PoseProbe json>, WARDROBE_POSE_SOURCE=<photo>: use a pose detected on a device.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], application = Application::class)
class SheetExperiment {

    private val envFile = File(System.getProperty("user.home"), ".wardrobe-poc.env")
    private val log: MutableList<String> = Collections.synchronizedList(mutableListOf())

    @Test
    fun generate() {
        assumeTrue("设置 WARDROBE_EXPERIMENT=1 才运行", System.getenv("WARDROBE_EXPERIMENT") == "1")
        assumeTrue("缺少 ${envFile.path}", envFile.isFile)
        val env = envFile.readLines().map { it.trim() }.filter { it.isNotEmpty() && !it.startsWith("#") && '=' in it }
            .associate { it.substringBefore('=').trim() to it.substringAfter('=').trim().removeSurrounding("\"") }
        val config = AiProviderConfig(
            id = "experiment",
            name = "experiment",
            apiFormat = env["API_FORMAT"]?.let { ApiFormat.valueOf(it) } ?: ApiFormat.OPENAI_IMAGES,
            baseUrl = env.getValue("API_BASE"),
            apiKey = env.getValue("API_KEY"),
            model = env.getValue("API_MODEL"),
            maxConcurrency = 4,
            timeoutSeconds = 480,
        )
        val out = File("../build/sheet-experiment/" + SimpleDateFormat("yyyyMMdd-HHmmss").format(Date())).apply { mkdirs() }
        val http = OkHttpClient.Builder().connectTimeout(30, TimeUnit.SECONDS).readTimeout(10, TimeUnit.MINUTES)
            .writeTimeout(2, TimeUnit.MINUTES).callTimeout(15, TimeUnit.MINUTES).build()
        val service = TryOnAiService(http, PromptResolver())
        val profile = ModelPresets.toProfile(ModelPresets.all.first())
        val garments = if (System.getenv("WARDROBE_GARMENTS") == "coat") {
            listOf(garment("look2.jpg", TryOnSlot.OUTER, "camel double-breasted long wool coat, notch lapels, worn open"))
        } else if (System.getenv("WARDROBE_GARMENTS") == "outfit-pants") {
            // 一张照片里有几类衣物、只穿其中的长裤（与 TryOnGenerator 写法相同，不裁剪，整张照片发送）
            listOf(garment("look1.jpg", TryOnSlot.BOTTOM, "蓝色直筒牛仔裤（这张照片里有多件衣物，只取其中的长裤）"))
        } else {
            listOf(
                garment("shirt.jpg", TryOnSlot.TOP, "light blue oxford button-down shirt, long sleeves, chest pocket, cotton"),
                garment("jeans.jpg", TryOnSlot.BOTTOM, "dark indigo straight-leg jeans, five pockets, denim"),
            )
        }
        runBlocking(Dispatchers.IO) {
            runCatching { chain(service, config, profile, garments, out) }.onFailure { note("失败：$it") }
        }
        collage(out)
        File(out, "report.md").writeText(log.joinToString("\n", prefix = "# 出图链路实验\n\n模型：${config.model}\n\n"))
        println("实验结果：${out.canonicalPath}")
        check(out.listFiles().orEmpty().any { it.name.startsWith("tryon_") && it.extension == "png" }) { "没有生成试穿结果，详见实验报告" }
    }

    /** 只重新切分一张已保存的设定图（不调用接口）：WARDROBE_SHEET=<设定图 png>，结果写在同一目录的 resplit_*.png */
    @Test
    fun resplitSavedSheet() {
        val path = System.getenv("WARDROBE_SHEET")
        assumeTrue("设置 WARDROBE_SHEET 才运行", !path.isNullOrBlank())
        val file = File(path!!)
        val split = ModelSheet.split(toImage(ImageIO.read(file))) ?: error("切分失败")
        mapOf("head" to split.head, "front" to split.front).forEach { (name, image) ->
            writePng(image, File(file.parentFile, "resplit_$name.png"))
            println("$name ${image.width}x${image.height}")
        }
    }

    // ---------------------------------------------------------------- 设定图 + 各视角试穿

    private suspend fun chain(service: TryOnAiService, config: AiProviderConfig, profile: BodyProfile, garments: List<Garment>, out: File) {
        val split = System.getenv("WARDROBE_MODEL_DIR")?.takeIf { it.isNotBlank() }?.let { dir ->
            fun load(name: String) = toImage(ImageIO.read(File(dir, "model_$name.png"))).also { writePng(it, File(out, "model_$name.png")) }
            note("沿用 $dir 的模特图")
            ModelSheet.Split(load("head"), load("front"), evenly = false)
        } ?: generateSheet(service, config, profile, out) ?: return
        val background = System.getenv("WARDROBE_BACKGROUND")?.let { key ->
            val preset = BackgroundPresets.get(key)
            val payload = when {
                preset != null -> BackgroundRenderer.forAi(preset)
                System.getenv("WARDROBE_EXTRACT_BACKGROUND") == "1" -> {
                    val original = payload(toImage(ImageIO.read(File(key))))
                    val result = service.extractBackground(config, original)
                    File(out, "background_extracted.png").writeBytes(result.bytes)
                    payload(decode(result.bytes))
                }
                else -> payload(toImage(ImageIO.read(File(key))))
            }
            File(out, "input_background.png").writeBytes(payload.bytes)
            TryOnAiService.BackgroundInput(payload, preset?.description.orEmpty())
        }
        val head = payload(split.head, maxSide = 1024)
        val base = payload(split.front)
        val refs = garments.map { TryOnAiService.GarmentReference(it.payload, listOf(ImagePrompts.GarmentInfo(it.slot, it.description))) }
        val variants = listOf(
            "korean" to LookOverride(makeup = Makeup.GLOW, expression = Expression.SWEET, style = PhotoStyle.KOREAN),
            "catalog" to LookOverride(makeup = Makeup.NATURAL, retouch = Retouch.LIGHT, style = PhotoStyle.CATALOG),
        )
        val preset = PosePresets.get(System.getenv("WARDROBE_POSE"))
        // Replay actual ML Kit output without requiring a device for each generation.
        val detected = System.getenv("WARDROBE_POSE_LANDMARKS")?.let { path ->
            val json = Json.parseToJsonElement(File(path).readText()).jsonObject
            val landmarks = json.getValue("landmarks").jsonArray.map { item ->
                if (item == JsonNull) null else item.jsonObject.let {
                    PoseFitter.Landmark(it.getValue("x").jsonPrimitive.float, it.getValue("y").jsonPrimitive.float,
                        it.getValue("confidence").jsonPrimitive.float, it["z"]?.jsonPrimitive?.floatOrNull)
                }
            }
            val skeleton = requireNotNull(PoseFitter.fromBlazePose(landmarks))
            PoseTemplate("real-photo", "Detected pose", "", skeleton, 0, 0, sourceImage = System.getenv("WARDROBE_POSE_SOURCE")).toGuide()
        }
        val guide = detected ?: preset
        val sourcePhoto = guide?.sourceImage?.let { payload(toImage(ImageIO.read(File(it)))) }
        sourcePhoto?.let { File(out, "input_pose_photo.jpg").writeBytes(it.bytes) }
        val pose = guide?.let { g ->
            note("Pose: ${g.promptText}")
            val skeleton = PoseRenderer.renderForAi(g.skeleton)
            File(out, "input_skeleton.png").writeBytes(skeleton.bytes)
            TryOnAiService.PoseInput(skeleton, g.promptText, photo = sourcePhoto)
        }
        coroutineScope {
            val front = async {
                runCatching {
                    timed("Try-on") {
                        service.tryOn(config, base, refs, pose = pose, look = TryOnAiService.LookInput(profile.look, profile.gender), identity = head, background = background).bytes
                    }.also { save(it, out, "tryon_front") }
                }.onFailure { note("Try-on failed: $it") }
            }
            val looks = variants.filter { System.getenv("WARDROBE_VARIANTS") != "0" }.map { (name, override) ->
                async {
                    runCatching {
                        val look = TryOnAiService.LookInput(profile.look.with(override), profile.gender, changed = true)
                        timed("Try-on ($name)") { service.tryOn(config, base, refs, look = look, identity = head).bytes }.also { save(it, out, "tryon_front_$name") }
                    }.onFailure { note("Try-on ($name) failed: $it") }
                }
            }
            (looks + front).awaitAll()
        }
        out.listFiles { f -> f.name.startsWith("model_") || f.name.startsWith("tryon_") }!!.sortedBy { it.name }.forEach {
            note("背景色调 ${it.nameWithoutExtension}：${backdropTone(toImage(ImageIO.read(it)))}")
        }
    }

    /** 生成设定图并切开，切出的两张存为 model_*.png；切分失败时返回 null */
    private suspend fun generateSheet(service: TryOnAiService, config: AiProviderConfig, profile: BodyProfile, out: File): ModelSheet.Split? {
        val sheetBytes = timed("设定图") { service.createSheet(config, profile).bytes }
        save(sheetBytes, out, "sheet")
        val sheet = decode(sheetBytes)
        note("设定图尺寸 ${sheet.width}x${sheet.height}")
        val split = ModelSheet.split(sheet) ?: run {
            note("设定图切分失败")
            return null
        }
        note("切分：" + if (split.evenly) "没有明显空隙，按两等分" else "按空隙切开")
        mapOf("head" to split.head, "front" to split.front).forEach { (name, image) ->
            // 与 ImageStore.saveGenerated 相同：去格纹、不去颗粒
            writePng(ReferenceCleaner.clean(image, 2048, grain = false).image, File(out, "model_$name.png"))
            note("切出的 $name：${image.width}x${image.height}")
        }
        return split
    }

    /** 背景色调：左上、右上两角（宽 12%、高 10%）的平均 RGB 与 R-G、R-B；中性灰两者都接近 0，偏粉时都变大 */
    private fun backdropTone(image: ReferenceCleaner.Image): String {
        val pw = image.width * 12 / 100
        val ph = image.height * 10 / 100
        var r = 0L
        var g = 0L
        var b = 0L
        var n = 0L
        for (x0 in listOf(0, image.width - pw)) for (y in 0 until ph) for (x in x0 until x0 + pw) {
            val p = image.pixels[y * image.width + x]
            r += (p shr 16) and 255
            g += (p shr 8) and 255
            b += p and 255
            n++
        }
        return "rgb(${r / n}, ${g / n}, ${b / n})，R-G ${(r - g) / n}，R-B ${(r - b) / n}"
    }

    // ---------------------------------------------------------------- 拼图

    /** 第一行模特形象，第二行试穿（含两组外观） */
    private fun collage(out: File) {
        val rows = listOf(
            "model" to listOf("model_head", "model_front"),
            "try-on" to listOf("tryon_front", "tryon_front_korean", "tryon_front_catalog"),
        )
        val cellW = 360
        val cellH = 480
        val labelW = 90
        val canvas = BufferedImage(labelW + cellW * 3, cellH * rows.size, BufferedImage.TYPE_INT_RGB)
        val g = canvas.createGraphics()
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC)
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON)
        g.color = Color.WHITE
        g.fillRect(0, 0, canvas.width, canvas.height)
        g.font = Font(Font.SANS_SERIF, Font.BOLD, 18)
        rows.forEachIndexed { r, (label, names) ->
            g.color = Color.DARK_GRAY
            g.drawString(label, 10, r * cellH + cellH / 2)
            names.forEachIndexed { c, name ->
                val file = File(out, "$name.png")
                if (!file.isFile) return@forEachIndexed
                val img = ImageIO.read(file)
                val scale = minOf(cellW.toFloat() / img.width, cellH.toFloat() / img.height)
                val w = (img.width * scale).toInt()
                val h = (img.height * scale).toInt()
                g.drawImage(img, labelW + c * cellW + (cellW - w) / 2, r * cellH + (cellH - h) / 2, w, h, null)
            }
        }
        g.dispose()
        ImageIO.write(canvas, "jpg", File(out, "overview.jpg"))
    }

    // ---------------------------------------------------------------- 工具

    private class Garment(val slot: TryOnSlot, val description: String, val payload: ImagePayload)

    /** 衣物照片取截图测试用的示例图（test/resources/screens） */
    private fun garment(file: String, slot: TryOnSlot, description: String): Garment {
        val image = ReferenceCleaner.resize(toImage(javaClass.getResourceAsStream("/screens/$file")!!.use { ImageIO.read(it) }), 1024)
        return Garment(slot, description, ImagePayload(jpeg(image, 0.85f), "image/jpeg", image.width, image.height))
    }

    private suspend fun <T> timed(name: String, block: suspend () -> T): T {
        val start = System.currentTimeMillis()
        val result = block()
        note("$name：${(System.currentTimeMillis() - start) / 1000} 秒")
        return result
    }

    private fun note(text: String) {
        log += "- $text"
        println(text)
    }

    private fun decode(bytes: ByteArray): ReferenceCleaner.Image = toImage(ImageIO.read(ByteArrayInputStream(bytes)))

    /** 与 ImageStore.readForAi 相同：AI 生成的图片去格纹、去颗粒后缩放，按高质量 JPEG 发送 */
    private fun payload(image: ReferenceCleaner.Image, maxSide: Int = 1536): ImagePayload {
        val cleaned = ReferenceCleaner.clean(image, maxSide, grain = true).image
        return ImagePayload(jpeg(cleaned, 0.95f), "image/jpeg", cleaned.width, cleaned.height)
    }

    private fun save(bytes: ByteArray, out: File, name: String) = writePng(decode(bytes), File(out, "$name.png"))

    private fun toImage(img: BufferedImage): ReferenceCleaner.Image {
        val pixels = IntArray(img.width * img.height)
        img.getRGB(0, 0, img.width, img.height, pixels, 0, img.width)
        return ReferenceCleaner.Image(pixels, img.width, img.height)
    }

    private fun toBuffered(image: ReferenceCleaner.Image): BufferedImage =
        BufferedImage(image.width, image.height, BufferedImage.TYPE_INT_RGB).apply { setRGB(0, 0, image.width, image.height, image.pixels, 0, image.width) }

    private fun writePng(image: ReferenceCleaner.Image, file: File) {
        ImageIO.write(toBuffered(image), "png", file)
    }

    private fun jpeg(image: ReferenceCleaner.Image, quality: Float): ByteArray {
        val writer = ImageIO.getImageWritersByFormatName("jpg").next()
        val bytes = ByteArrayOutputStream()
        ImageIO.createImageOutputStream(bytes).use { stream ->
            writer.output = stream
            val param = writer.defaultWriteParam.apply {
                compressionMode = ImageWriteParam.MODE_EXPLICIT
                compressionQuality = quality
            }
            writer.write(null, IIOImage(toBuffered(image), null, null), param)
        }
        writer.dispose()
        return bytes.toByteArray()
    }
}
