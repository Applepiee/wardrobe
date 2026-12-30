package io.github.nix18.wardrobe.core.ai.prompt

import io.github.nix18.wardrobe.core.model.AiTask
import io.github.nix18.wardrobe.core.model.BodyGender
import io.github.nix18.wardrobe.core.model.BodyProfile
import io.github.nix18.wardrobe.core.model.ModelLook
import io.github.nix18.wardrobe.core.model.NormalizedRect
import io.github.nix18.wardrobe.core.model.PromptTemplate
import io.github.nix18.wardrobe.core.model.TryOnSlot
import java.util.Locale

/**
 * Built-in prompts and variables for the image tasks: AI try-on, creating a model, and catalogue thumbnails.
 *
 * Image models have no system role, so templates only use the user part; a system part written by the user is
 * sent in front of it. Reference images are called "Image 1, Image 2…" in the order they are sent.
 *
 * Only the front view is generated. Creating a model draws one reference sheet (head-and-shoulders close-up plus
 * a full-body front view, cut apart by ModelSheet). A try-on starts from that front view and uses the close-up as
 * the likeness reference. Garments always come from the user's own photos, never from catalogue thumbnails.
 */
object ImagePrompts {

    const val POSE_RULE = "pose_rule"
    const val IMAGES = "images"
    const val PERSON = "person"
    const val BODY = "body"
    const val NOTE = "note"
    const val LOOK = "look"
    const val LIGHTING = "lighting"
    const val LAYOUT = "layout"
    const val STYLING = "styling"
    const val SCENE = "scene"
    const val WARDROBE = "wardrobe"
    const val ITEM = "item"

    val documentation: Map<AiTask, List<Pair<String, String>>> = mapOf(
        AiTask.TRY_ON to listOf(
            IMAGES to "List of reference images (model, then pose, scene, garments and the model's close-up)",
            WARDROBE to "The selected garments, one by one, with layers and construction details to keep",
            STYLING to "How the clothes are worn: layering, open or closed outerwear, which own clothes stay on",
            POSE_RULE to "Pose (without a chosen pose: keep the pose of the model image)",
            SCENE to "Background (without a chosen background: keep the model image's backdrop)",
            LIGHTING to "Lighting and colour tone, from the photo style",
            LOOK to "Makeup, skin and expression (the model's own, or changed for this try-on)",
            NOTE to "Your extra instructions (may be empty)",
        ),
        AiTask.MODEL_CREATE to modelDocumentation("Body measurements"),
        AiTask.MODEL_CLEANUP to modelDocumentation("Body measurements (the photo takes priority)"),
        AiTask.CATALOG to listOf(
            ITEM to "Name and description of the garment, from AI tagging, and what the photos show when there is a close-up",
        ),
    )

    private fun modelDocumentation(body: String) = listOf(
        LAYOUT to "Layout of the reference sheet (close-up and front view); the app cuts the image along it",
        PERSON to "Gender and appearance of the model",
        BODY to body,
        LIGHTING to "Lighting and colour tone, from the photo style",
        LOOK to "Makeup, skin and expression",
        NOTE to "Your extra instructions (may be empty)",
    )

    /** Values appended to the prompt when a customised template lacks the variable: without them the result is wrong. */
    val appendIfMissing: Map<AiTask, List<String>> = mapOf(
        AiTask.TRY_ON to listOf(POSE_RULE, SCENE, STYLING, LOOK, WARDROBE),
        AiTask.MODEL_CREATE to listOf(LAYOUT, LOOK),
        AiTask.MODEL_CLEANUP to listOf(LAYOUT, LOOK),
        AiTask.CATALOG to listOf(ITEM),
    )

    fun template(task: AiTask): PromptTemplate = PromptTemplate(
        system = "",
        user = when (task) {
            AiTask.TRY_ON -> TRY_ON
            AiTask.MODEL_CREATE -> MODEL_CREATE
            AiTask.MODEL_CLEANUP -> MODEL_CLEANUP
            AiTask.CATALOG -> CATALOG
            else -> error("$task is not an image task")
        },
    )

    /** Image APIs take a single prompt: system (if any) + user */
    fun render(template: PromptTemplate, variables: Map<String, String>): String = listOf(template.system, template.user)
        .map { TemplateRenderer.render(it, variables) }
        .filter { it.isNotBlank() }
        .joinToString("\n\n")

    // ---------------------------------------------------------------- Variables

    /** One garment reference image; more than one item in [items] means a collage, read left to right, top to bottom */
    class GarmentImage(val items: List<GarmentInfo>, val sharedPhoto: Boolean = false)

    /**
     * One garment. When several are worn in the same [slot], [layer] counts from the inside out (from 1)
     * and [layers] is the total for that slot. [fit] is the Fit tag, for example "loose".
     */
    class GarmentInfo(val slot: TryOnSlot, val description: String, val layer: Int = 1, val layers: Int = 1, val sourceBox: NormalizedRect? = null, val fit: String? = null)

    /**
     * A close-up photo of the fabric of [item]. [texture] says what it shows, if known.
     * [sure] is false when nobody checked that the photo really is a close-up.
     */
    class CloseUpInfo(val item: String, val texture: String = "", val sure: Boolean = true)

    /** Try-on pose. With [hasImage] a pose photo or skeleton follows Image 1; otherwise only [description] is sent. */
    class PoseHint(val hasImage: Boolean, val description: String, val photo: Boolean = false)

    /**
     * Variables for a front-view try-on.
     * @param pose the chosen pose; null keeps the pose of the model image
     * @param lookChanged true when [look] was changed for this try-on and differs from the model image
     * @param identity whether the model's head-and-shoulders close-up is attached last
     * @param scene description of the chosen background, whose image follows the pose; null for none
     * @param closeUps close-ups of the fabric, sent right after the garments; several in one list share a collage
     * @param unsentCloseUps close-ups there was no room for: only their description goes along
     */
    fun forTryOn(
        garments: List<GarmentImage>,
        note: String,
        pose: PoseHint? = null,
        look: ModelLook = ModelLook(),
        gender: BodyGender = BodyGender.FEMALE,
        lookChanged: Boolean = false,
        identity: Boolean = false,
        scene: String? = null,
        closeUps: List<List<CloseUpInfo>> = emptyList(),
        unsentCloseUps: List<CloseUpInfo> = emptyList(),
    ): Map<String, String> {
        val lines = mutableListOf(
            imageLine(1, "the model base image (front view, full body). Keep this person's appearance and body" + if (pose == null) " and pose" else ""),
        )
        var index = 2
        val poseIndex = if (pose?.hasImage == true) index++ else null
        if (poseIndex != null) lines += imageLine(poseIndex, if (pose!!.photo) PHOTO_POSE_ROLE else SKELETON_ROLE)
        val sceneIndex = if (scene != null) index++ else null
        if (sceneIndex != null) lines += imageLine(sceneIndex, ScenePrompts.ROLE)
        garments.forEach { lines += garmentLines(it, index++) }
        closeUps.forEach { lines += closeUpLines(it, index++) }
        if (identity) lines += imageLine(index, IDENTITY_ROLE)
        if (closeUps.isNotEmpty()) lines += CLOSE_UP_RULE
        if (garments.any { image -> image.items.any { it.fit != null } }) lines += FIT_RULE
        unsentCloseUps.filter { it.texture.isNotBlank() }.forEach { lines += "Fabric of ${it.item}, seen from nearby: ${it.texture}" }

        val items = garments.flatMap { it.items }
        val lookText = LookPrompts.look(look, gender)
        return mapOf(
            IMAGES to lines.joinToString("\n"),
            WARDROBE to wardrobeRule(items),
            STYLING to stylingRule(items.map { it.slot }.toSet(), followNote = note.isNotBlank()),
            POSE_RULE to poseRule(pose, poseIndex),
            SCENE to ScenePrompts.rule(sceneIndex, scene.orEmpty()),
            LIGHTING to LookPrompts.lighting(look.style, scene != null),
            LOOK to if (lookChanged) "Restyle the makeup and expression as follows; the face itself stays the same person. $lookText" else lookText,
            NOTE to noteLine(note),
        )
    }

    private fun wardrobeRule(items: List<GarmentInfo>): String {
        val list = items.mapIndexed { i, item -> "${i + 1}. ${garmentLine(item)}" }.joinToString("\n")
        return "Selected wardrobe: exactly ${items.size} separate ${if (items.size == 1) "item" else "items"}, all worn (correct overlap may partly hide some):\n$list\n" +
            "Treat each accessory as its own physical object at its own body location, not as interchangeable alternatives. A pair of socks stays on BOTH calves at the specified height. " +
            "Hair accessories transfer ONLY the clip, band or tie: keep the model's own hair length, colour, parting and arrangement, and never borrow hair from clothing photos. " +
            "Add no unselected accessories or socks from the clothing photos. " +
            "Do not merge items worn in the same place, substitute one for another, or drop a cardigan, inner top, underskirt, sock, leg warmer or bag. " +
            "Overlapping crops can show other garments; each crop supplies ONLY its named item. " +
            "Preserve the reference construction and styling: skirt tier count and contrasting hem, openings and ties, sleeve and cuff length, sock height, boot colour blocks and asymmetric details on the side where the reference shows them. " +
            "Infer unseen surfaces conservatively; no new tiers, bows or decorations."
    }

    private fun imageLine(n: Int, text: String) = "Image $n: $text"

    private fun garmentLines(image: GarmentImage, index: Int): String {
        if (image.items.size == 1) return imageLine(index, garmentLine(image.items.single()))
        val intro = if (image.sharedPhoto) {
            "one ORIGINAL outfit photo containing ${image.items.size} selected items; keep their real overlap and construction, not a collage or alternative options"
        } else {
            "a collage of ${image.items.size} items, left to right, top to bottom"
        }
        return imageLine(index, intro) + "\n" + image.items.mapIndexed { i, item ->
            "   ${i + 1}. " + garmentLine(item) + if (image.sharedPhoto) sourceRegion(item.sourceBox) else ""
        }.joinToString("\n")
    }

    private fun closeUpLines(closeUps: List<CloseUpInfo>, index: Int): String =
        if (closeUps.size == 1) {
            imageLine(index, closeUpLine(closeUps.single()))
        } else {
            imageLine(index, "a collage of ${closeUps.size} fabric close-ups, left to right, top to bottom") + "\n" +
                closeUps.mapIndexed { i, closeUp -> "   ${i + 1}. " + closeUpLine(closeUp) }.joinToString("\n")
        }

    private fun closeUpLine(closeUp: CloseUpInfo): String {
        val role = if (closeUp.sure) "close-up of the fabric of ${closeUp.item}" else "another photo of ${closeUp.item}, probably a close-up of its fabric"
        return "$role: the same item as above, not an extra garment" + if (closeUp.texture.isBlank()) "" else ". It shows: ${closeUp.texture}"
    }

    private const val CLOSE_UP_RULE = "How to use the close-ups: they are magnified. Take from them only the weave or knit, surface, thickness, sheen, stitching and " +
        "the fine detail of the print, and draw these at their real, small scale on the garment. Colour, cut, length and proportions follow the photo of the whole item."

    private fun sourceRegion(box: NormalizedRect?): String {
        if (box == null) return ""
        val coordinates = listOf(box.left, box.top, box.right, box.bottom).joinToString(", ") { String.format(Locale.US, "%.3f", it) }
        return " [source photo normalized box: $coordinates]"
    }

    private fun garmentLine(item: GarmentInfo): String {
        val layer = if (item.layers <= 1) "" else " (layer ${item.layer} of ${item.layers}, inside to outside)"
        return slotName(item.slot) + layer + " — " + item.description + item.fit?.let { ". Fit: ${fit(it)}" }.orEmpty()
    }

    /** Image models know what a garment looks like when it is loose; the word alone is easily overlooked */
    private fun fit(tag: String): String = when (tag.trim().lowercase(Locale.ROOT)) {
        "tight" -> "tight — skin-tight, stretched smoothly over the body with no spare fabric"
        "slim" -> "slim — follows the body closely with very little spare room"
        "regular" -> "regular — a little room between fabric and body, neither clinging nor baggy"
        "loose" -> "loose — hangs away from the body with clearly visible room and soft folds, not clinging anywhere"
        "oversized" -> "oversized — deliberately much too big for the body, very wide and roomy"
        else -> tag.trim()
    }

    private const val FIT_RULE = "Where a fit is given, the item must sit that way on this model's body, even if its photo suggests otherwise " +
        "(it may lie flat, hang on a hanger or be worn by somebody else). The cut and length stay as in the photo."

    private fun slotName(slot: TryOnSlot): String = when (slot) {
        TryOnSlot.TOP -> "top"
        TryOnSlot.OUTER -> "outerwear"
        TryOnSlot.BOTTOM -> "bottoms"
        TryOnSlot.DRESS -> "dress"
        TryOnSlot.SHOES -> "shoes"
        TryOnSlot.HAT -> "hat"
        TryOnSlot.ACCESSORY -> "accessory"
        TryOnSlot.NONE -> "item"
    }

    /**
     * How the clothes are worn: layers, open or closed outerwear, tucked or untucked tops, and which of the model's
     * own clothes stay on. [followNote] is true when the user wrote extra instructions, which then take priority.
     */
    fun stylingRule(slots: Set<TryOnSlot>, followNote: Boolean = false): String {
        val kept = buildList {
            if (TryOnSlot.DRESS !in slots) {
                if (TryOnSlot.TOP !in slots) add("top")
                if (TryOnSlot.BOTTOM !in slots) add("bottoms")
            }
            if (TryOnSlot.SHOES !in slots) add("shoes")
        }
        val outer = TryOnSlot.OUTER in slots
        val hem = TryOnSlot.TOP in slots && TryOnSlot.DRESS !in slots
        return buildString {
            append(
                "Styling: layer multiple items from the inside out (for items marked with layers, layer 1 is next to the body and each following " +
                    "layer goes over it, with the inner layers still visible at the collar, hem or cuffs), and outerwear goes outermost.",
            )
            if (outer) append(" Keep the outerwear opening, buttons, ties and visible underlayers as shown in its reference and description.")
            if (hem) append(" Keep each top's hem length and tucked or untucked state as shown in its reference and description.")
            if (followNote && (outer || hem)) append(" If the additional requirements say how something is worn, follow them instead.")
            if (kept.isNotEmpty()) {
                append(" Keep the model's own ${kept.joinToString(", ")} from the model base image unchanged")
                if (outer && "top" in kept) append("; the top under the outerwear is the model's own top, not anything the person in a reference photo is wearing")
                append(".")
            }
            append(" The hairstyle and where the hair falls (in front of or behind the shoulders) stay as in the model base image.")
        }
    }

    private const val IDENTITY_ROLE = "a head-and-shoulders close-up of the same model, where the face is larger and more detailed. " +
        "Follow it for the face, facial features, skin tone and face details; hair length, colour, parting and arrangement follow Image 1. Ignore its framing"

    private const val SKELETON_ROLE = "pose skeleton (OpenPose style: coloured lines join the neck, shoulders, elbows, wrists, hips, knees and ankles, " +
        "and small dots mark the nose, eyes and ears; the figure faces the camera, so its right side is on the left of the image). It only defines the pose"

    private const val PHOTO_POSE_ROLE = "pose source photo. Use ONLY the body pose, hand gestures and perspective relationships. " +
        "This is NOT the model identity, clothing or background reference; those follow the model, garment and scene references."

    /** Pose rule; without a chosen pose the model keeps the pose of Image 1 */
    fun poseRule(pose: PoseHint?, poseIndex: Int?): String {
        if (pose == null) return "Keep the pose of Image 1 and only change the clothes."
        val description = pose.description.trim()
        if (pose.photo && poseIndex != null) {
            return "Pose: reproduce the pose in Image $poseIndex. The source photo is the authority for pose; " +
                "preserve the torso lean, the bend and relative height of EACH knee, leg separation, arm bends, wrist positions and finger gestures. " +
                "Preserve asymmetry and foreshortening; do not turn a lunge, raised knee or crouch into a symmetric seated or standing pose. " +
                "Extend only body parts outside the source frame naturally; do not invent a chair or other support absent from the source. " +
                "A limb on the source photo's left stays on the left of the image, and one on the right stays on the right; never swap the raised knee or supporting leg. " +
                "Use the model base for identity, hair and body proportions, the garment references for clothing, and the scene rule for the background. " +
                "Ignore the source person's identity, hair, outfit and scene." + if (description.isEmpty()) "" else " Pose note: $description."
        }
        // Image models easily swap left and right, so say what they refer to
        val sides = if (description.isEmpty()) {
            ""
        } else {
            " In the description, \"left/right side of the image\" is as seen in the photo; \"left\" and \"right\" alone mean the model's own left and right."
        }
        return if (poseIndex != null) {
            "Pose: change the model's pose to the one shown by the skeleton in Image $poseIndex${if (description.isEmpty()) "" else " ($description)"}. " +
                "Match the position and direction of the head, arms, hands and legs as closely as possible, with the figure at a similar size and position. " +
                "The skeleton is only a guide: no skeleton lines, coloured dots or black background may appear in the photo, and it says nothing about the face or its lighting. " +
                "Left and right follow the positions in the image; do not mirror the pose: an arm or leg on the left side of the skeleton image " +
                "must also be on the left side of the photo (that is the model's right side)." + sides
        } else {
            "Pose: $description.$sides"
        }
    }

    fun forModel(profile: BodyProfile, note: String): Map<String, String> = mapOf(
        LAYOUT to SHEET_LAYOUT,
        PERSON to person(profile),
        BODY to body(profile),
        LIGHTING to LookPrompts.lighting(profile.look.style),
        LOOK to LookPrompts.look(profile.look, profile.gender),
        NOTE to noteLine(note),
    )

    /**
     * [name] and [description] come from AI tagging; [parts] lists the pieces when one photo shows a whole outfit.
     * [closeUps] follow the photo of the whole item, one image each. [fit] is the Fit tag of a single piece.
     */
    fun forCatalog(
        name: String,
        description: String,
        parts: List<String> = emptyList(),
        closeUps: List<CloseUpInfo> = emptyList(),
        fit: String? = null,
    ): Map<String, String> {
        val item = if (parts.size > 1) {
            "Items (arrange all ${parts.size} neatly together as one outfit): " + parts.joinToString("; ")
        } else {
            "Item: " + listOf(name, description).filter { it.isNotBlank() }.joinToString(". ").ifBlank { "the main garment in Image 1" }
        }
        val shape = fit?.let { "Fit when worn: ${fit(it)}. Let the shape of the garment show this." }
        val images = if (closeUps.isEmpty()) {
            emptyList()
        } else {
            listOf(imageLine(1, "the whole item")) + closeUps.mapIndexed { i, closeUp -> closeUpLines(listOf(closeUp), i + 2) } +
                "$CLOSE_UP_RULE Show the item once, as a whole: no inset and no separate picture of the fabric."
        }
        return mapOf(ITEM to (listOfNotNull(item, shape) + images).joinToString("\n"))
    }

    /**
     * Layout of the model reference sheet: ModelSheet cuts it into two equal columns, so there must be empty space
     * between them. The ratio is spelled out because some services pick the size from the prompt.
     */
    private const val SHEET_LAYOUT = "Layout: one landscape reference sheet in 3:2 format with two equal-width columns side by side: " +
        "(left) a head-and-shoulders close-up facing the camera, the face large and detailed; " +
        "(right) the full body, front view, shown whole from head to feet with a small margin. " +
        "It is the same person in the same outfit and lighting in both. Leave plain empty background between the columns " +
        "so that nothing overlaps; no dividing lines, frames, labels or text."

    fun person(profile: BodyProfile): String {
        val gender = when (profile.gender) {
            BodyGender.FEMALE -> "female model"
            BodyGender.MALE -> "male model"
            BodyGender.NEUTRAL -> "model"
        }
        return "$gender, " + profile.appearance.trim().ifEmpty { defaultAppearance(profile.gender) }
    }

    /** Used when no appearance was entered; makeup comes from the look options */
    fun defaultAppearance(gender: BodyGender): String = when (gender) {
        BodyGender.FEMALE -> "an East Asian woman in her mid-20s with long black hair and soft features"
        BodyGender.MALE -> "an East Asian man in his mid-20s with short black hair and clean features"
        BodyGender.NEUTRAL -> "an East Asian young adult in their mid-20s with short black hair and an androgynous look"
    }

    /** Numbers plus a body-type word: image models respond better to words than to figures */
    fun body(profile: BodyProfile): String {
        val build = when {
            profile.bmi < 18.5f -> "slim build"
            profile.bmi < 24f -> "average, well-proportioned build"
            profile.bmi < 28f -> "slightly heavy build"
            else -> "plus-size build"
        }
        return "height ${profile.heightCm.short()}cm, weight ${profile.weightKg.short()}kg, " +
            "bust/waist/hip ${profile.bustCm.short()}/${profile.waistCm.short()}/${profile.hipCm.short()}cm, shoulder width ${profile.shoulderCm.short()}cm, $build"
    }

    private fun noteLine(note: String): String = note.trim().let { if (it.isEmpty()) "" else "Additional requirements: $it" }

    private fun Float.short(): String = if (this % 1f == 0f) toInt().toString() else String.format(Locale.ROOT, "%.1f", this)

    // ---------------------------------------------------------------- Templates

    private val TRY_ON = """Virtual try-on: dress the model in the clothing from the reference images. Produce one full-body front photo: portrait format, exactly one person, no collage.

{{images}}

{{lighting}}
{{look}}

Requirements:
1. Keep the model's face, facial features, hairstyle and hair length, skin tone and body proportions (it must clearly be the same person). {{scene}}
2. {{pose_rule}}
3. {{wardrobe}}
Reproduce each garment faithfully: style, colour (as in its photo, even if the text names another one, and with no colour cast from the lighting or photo style), pattern, printed text, fabric texture, length and fit. It must be worn naturally at a realistic size, with folds and soft shading that follow the body.
4. If a reference image contains a person, hanger, background or other objects, take every selected labelled garment; do not put anything else the person in the reference is wearing (e.g. the top, skirt or trousers under a jacket, shoes, accessories) on the model.
5. {{styling}}
6. Show the person whole from head to feet, facing the camera, ${LookPrompts.CAMERA}. No text, watermark or border.
{{note}}"""

    private val MODEL_CREATE = """Create a model reference sheet for virtual try-on.

{{layout}}

Model: {{person}}
Body: {{body}}
{{lighting}}
{{look}}

Requirements:
1. In the full-body view the model stands naturally upright facing the camera, arms hanging slightly away from the body, feet shoulder-width apart.
2. Outfit: a plain fitted light-grey short-sleeve T-shirt, slim black trousers and white low-top sneakers; no hat, scarf, bag or other accessories, so the clothes can be swapped later.
3. One continuous plain seamless light-grey background across the whole image; no other people or objects; no text or watermark.
4. Style: ${LookPrompts.CAMERA}.
{{note}}"""

    private val MODEL_CLEANUP = """Turn the person in Image 1 into a model reference sheet for virtual try-on.

{{layout}}

Model: {{person}}
Reference body (the person's actual figure in the photo takes priority): {{body}}
{{lighting}}
{{look}}

Requirements:
1. Keep the person's face, facial features, hairstyle, skin tone and body proportions; it must clearly be the same person.
2. In the full-body view the person stands naturally upright facing the camera, arms hanging slightly away from the body, feet shoulder-width apart.
3. Change the outfit to a plain fitted light-grey short-sleeve T-shirt, slim black trousers and white low-top sneakers; remove hats, bags, scarves and other accessories.
4. Replace the background with one continuous plain seamless light-grey backdrop and relight the person with the lighting above (removing backlight and colour casts from the original photo); remove other people, objects and text.
5. If the original shows only part of the body or it is occluded, complete the full body plausibly according to the person's proportions.
6. Style: ${LookPrompts.CAMERA}.
{{note}}"""

    private const val CATALOG = """Turn the garment in Image 1 into a clean online-shop catalogue photo.

{{item}}

Requirements:
1. Show only the garment itself, front view, complete and centred with an even margin: tops, outerwear and dresses filled out as if on an invisible mannequin, trousers and skirts laid straight, shoes and bags as a neat product shot, shoes as a pair.
2. Remove any person, body part, hanger, furniture, floor and background clutter.
3. Keep it the SAME garment: exact colour (as in Image 1, even if the text names another one), print, printed text and logos, fabric texture, cut, length, buttons, zips, pockets and stitching. Straighten creases, but do not redesign, add or leave out anything.
4. Plain, evenly lit warm off-white background (#F7F4EF) with a very soft shadow under the garment.
5. No text, price, label, watermark, border or props."""
}
