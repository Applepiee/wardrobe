package io.github.nix18.wardrobe.core.ai.prompt

import io.github.nix18.wardrobe.core.model.AiTask
import io.github.nix18.wardrobe.core.model.GarmentTags
import io.github.nix18.wardrobe.core.model.GarmentType
import io.github.nix18.wardrobe.core.model.TagDimension

/** The user's own categories and styles, which the model chooses from */
data class TaxonomyContext(
    val categories: List<String>,
    val styles: List<String>,
)

/** Prompt variables and their documentation */
object PromptVariables {

    const val CATEGORIES = "categories"
    const val STYLES = "styles"
    const val STYLE_GUIDE = "style_guide"
    const val DIMENSIONS = "dimensions"
    const val GARMENT_TYPES = "garment_types"
    const val JSON_EXAMPLE = "json_example"
    const val HINT = "hint"
    const val ITEM_A = "item_a"
    const val ITEM_B = "item_b"
    const val QUERY = "query"

    /** Variables of each task, shown in the prompt editor */
    val documentation: Map<AiTask, List<Pair<String, String>>> = mapOf(
        AiTask.ANALYZE to listOf(
            CATEGORIES to "Your garment categories, separated by commas",
            STYLES to "Your styles",
            STYLE_GUIDE to "Your styles and common styles, with definitions",
            DIMENSIONS to "Tag dimensions and common words",
            GARMENT_TYPES to "Allowed try-on garment types",
            JSON_EXAMPLE to "Example of the JSON output",
            HINT to "Your extra note (may be empty)",
        ),
        AiTask.COMPARE to listOf(
            ITEM_A to "What was recognized in the item being checked",
            ITEM_B to "What is stored about the item in the wardrobe",
        ),
        AiTask.PARSE_QUERY to listOf(
            QUERY to "The search text you typed",
            CATEGORIES to "Your garment categories",
            STYLES to "Your styles",
            DIMENSIONS to "Tag dimensions and common words",
        ),
    ) + ImagePrompts.documentation

    fun forAnalyze(context: TaxonomyContext, hint: String?): Map<String, String> = mapOf(
        CATEGORIES to context.categories.joinOrNone(),
        STYLES to context.styles.joinOrNone(),
        STYLE_GUIDE to StyleGuide.promptBlock(context.styles),
        DIMENSIONS to dimensionsBlock(),
        GARMENT_TYPES to garmentTypes(),
        JSON_EXAMPLE to JSON_EXAMPLE_TEXT,
        HINT to hint?.trim()?.takeIf { it.isNotEmpty() }?.let { "\nUser hint: $it\n" }.orEmpty(),
    )

    fun forCompare(itemA: String, itemB: String): Map<String, String> = mapOf(
        ITEM_A to itemA,
        ITEM_B to itemB,
    )

    fun forQuery(query: String, context: TaxonomyContext): Map<String, String> = mapOf(
        QUERY to query.trim(),
        CATEGORIES to context.categories.joinOrNone(),
        STYLES to context.styles.joinOrNone(),
        DIMENSIONS to dimensionsBlock(),
    )

    fun dimensionsBlock(): String = TagDimension.entries.joinToString("\n") { d ->
        val examples = if (d.examples.isEmpty()) " (free text)" else ": " + d.examples.joinToString(" / ")
        "   - ${d.key}$examples"
    }

    fun garmentTypes(): String = GarmentType.entries
        .filter { it != GarmentType.AUTO }
        .joinToString(", ") { "${it.name} (${it.label.lowercase()})" }

    /** Everything known about a garment on one line, as context for the comparison prompt */
    fun describe(name: String?, categories: List<String>, styles: List<String>, tags: GarmentTags): String {
        val parts = mutableListOf<String>()
        name?.takeIf { it.isNotBlank() }?.let { parts += "name: $it" }
        if (categories.isNotEmpty()) parts += "categories: " + categories.joinToString(", ")
        if (styles.isNotEmpty()) parts += "styles: " + styles.joinToString(", ")
        TagDimension.entries.forEach { d ->
            val values = tags[d]
            if (values.isNotEmpty()) parts += "${d.label.lowercase()}: " + values.joinToString(", ")
        }
        if (tags.description.isNotBlank()) parts += "description: " + tags.description
        return if (parts.isEmpty()) "(none)" else parts.joinToString("; ")
    }

    private fun List<String>.joinOrNone(): String = if (isEmpty()) "(none)" else joinToString(", ")

    val JSON_EXAMPLE_TEXT: String = """
        {
          "name": "White cotton crew-neck T-shirt",
          "categories": ["Tops"],
          "garment_type": "TOP",
          "tags": {
            "category": ["T-shirt"],
            "color": ["white"],
            "pattern": ["solid"],
            "material": ["cotton"],
            "style": ["casual", "minimalist"],
            "season": ["spring", "summer"],
            "occasion": ["everyday"],
            "fit": ["regular"],
            "length": ["regular"],
            "neckline": ["crew neck"],
            "sleeve": ["short sleeve"],
            "thickness": ["light"],
            "details": [],
            "brand": [],
            "keywords": ["basic"]
          },
          "description": "Plain white short-sleeve T-shirt with a ribbed crew neck, no print and a straight hem.",
          "styles": ["Casual", "Minimalist"],
          "bbox": [0.12, 0.08, 0.88, 0.95],
          "parts": [
            {"garment_type": "TOP", "name": "White cotton crew-neck T-shirt", "description": "plain white, short sleeves, ribbed crew neck, straight hem", "bbox": [0.12, 0.08, 0.88, 0.95]}
          ]
        }
    """.trimIndent()
}
