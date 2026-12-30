package io.github.nix18.wardrobe.core.ai.prompt

import io.github.nix18.wardrobe.core.model.AiTask
import io.github.nix18.wardrobe.core.model.ModelFamily
import io.github.nix18.wardrobe.core.model.PromptTemplate

/**
 * Built-in prompts for the text tasks, by model family and task. A prompt edited in the app replaces the built-in one.
 *
 * All prompts are in English and ask for English answers. Claude gets sections in XML tags, as Anthropic recommends;
 * small open-source models get a short prompt, which gives fewer formatting errors. The JSON mode of DeepSeek and Qwen
 * requires the word "json" in the prompt, which every template contains.
 */
object DefaultPrompts {

    fun get(family: ModelFamily, task: AiTask): PromptTemplate = when (task) {
        AiTask.ANALYZE -> analyze(family)
        AiTask.COMPARE -> compare(family)
        AiTask.PARSE_QUERY -> PromptTemplate(EN_QUERY_SYSTEM, EN_QUERY_USER)
        AiTask.TRY_ON, AiTask.MODEL_CREATE, AiTask.MODEL_CLEANUP, AiTask.CATALOG -> ImagePrompts.template(task)
    }

    // ---------------------------------------------------------------- Tagging

    private fun analyze(family: ModelFamily): PromptTemplate = when (family) {
        ModelFamily.CLAUDE -> PromptTemplate(XML_ANALYZE_SYSTEM, XML_ANALYZE_USER)
        ModelFamily.OPEN_SOURCE -> PromptTemplate(SIMPLE_SYSTEM, SIMPLE_ANALYZE_USER)
        else -> PromptTemplate(EN_ANALYZE_SYSTEM, EN_ANALYZE_USER + familyTail(family))
    }

    private fun familyTail(family: ModelFamily): String = when (family) {
        ModelFamily.QWEN -> "\nNote: give bbox as relative coordinates between 0 and 1, not in pixels and not on a 0-1000 scale."
        ModelFamily.DEEPSEEK -> "\nMake sure the output is json that can be parsed directly."
        else -> ""
    }

    private const val EN_ANALYZE_SYSTEM = """You are a senior fashion merchandiser and wardrobe organizer who identifies garments in photos precisely (category, color, material, fit and details).
Your reply is parsed by a program: output exactly one valid JSON object, with no explanation, no Markdown code fence and no extra text."""

    private const val EN_ANALYZE_USER = """Identify the garments in the image and return JSON. name, garment_type, tags, description, styles and bbox describe the main garment
(the most prominent one if several are visible); when the photo presents several garments, categories and parts cover every one of them (see 8).

User categories: {{categories}}
User styles: {{styles}}
Try-on garment types: {{garment_types}}
Style guide:
{{style_guide}}

Field requirements:
1. name: a short English name (3-7 words) combining color, material or feature and garment kind, e.g. "Navy double-breasted wool coat".
2. categories: an array of every item from "User categories" that applies, copied exactly. A garment can belong to both a broad and a specific category (e.g. both "Tops" and "Shirts"), usually 1-2 items per garment; when the photo presents several garments, include the categories of every one (e.g. "Tops", "Trousers", "Footwear"); [] if none fits.
3. garment_type: one English value from "Try-on garment types".
4. tags: an object whose keys are the dimension keys below and whose values are arrays of short English terms in lower case. Prefer the listed vocabulary, use [] when a dimension cannot be determined, and never guess a brand:
{{dimensions}}
   For tags.style, judge only from visible design features (cut and silhouette, construction, print, details, fabric) using the style guide, and give 1-3 terms that fit best. Do not decide from how dark the colors are, a photo filter or the background. If no listed term fits, use another precise style term.
5. description: one English sentence with the details that distinguish this item from similar ones (shade, print content and position, logo, number of buttons, special craftsmanship...).
6. styles: copy at most 3 items from "User styles" that agree with tags.style (same term or a synonym). Only include clear matches; output [] if none fits rather than picking a loosely related style.
7. bbox: the garment's bounding box [x_min, y_min, x_max, y_max] as decimals between 0 and 1, relative to image width and height.
8. parts: every garment the photo presents (including the one analyzed above), each with garment_type (as in 3), name (as in 1) description (visible construction, layering and asymmetric details), and bbox (as in 7); multiple items of the same garment type are allowed; list layers separately from inside to outside.
   For a full outfit, a set, or several garments photographed together, list each garment that can be worn on its own (e.g. the top, trousers and shoes).
   When the photo shows off one garment and the other clothes are only styling (e.g. what the model wears in a product shot), list only that garment and choose only its categories.
{{hint}}
Format example (fill in real values from the image):
{{json_example}}"""

    private const val XML_ANALYZE_SYSTEM = """You are a senior fashion merchandiser and wardrobe organizer who identifies garments in photos with precision.
Respond with exactly one JSON object and nothing else: no preamble, no Markdown fences."""

    private const val XML_ANALYZE_USER = """<task>
Identify the garments in the image and describe them as one JSON object. name, garment_type, tags, description, styles and bbox describe the main garment (the most prominent one if several are visible); when the photo presents several garments, categories and parts cover every one of them.
</task>

<user_categories>{{categories}}</user_categories>
<user_styles>{{styles}}</user_styles>
<garment_types>{{garment_types}}</garment_types>

<style_guide>
{{style_guide}}
</style_guide>

<tag_dimensions>
{{dimensions}}
</tag_dimensions>

<rules>
- Write every text value in English.
- name: 3-7 words, color + material or feature + kind, e.g. "Navy double-breasted wool coat".
- categories: an array of every entry from user_categories that applies, copied exactly; a garment can be in both a broad and a specific category (e.g. "Tops" and "Shirts"), usually 1-2 per garment; when the photo presents several garments, include the categories of every one (e.g. "Tops", "Trousers", "Footwear"); [] if none fits.
- tags: an object keyed by the dimension keys above; each value is an array of short lower-case terms that prefers the listed vocabulary; [] when unknown; never guess a brand.
- tags.style: judge only from visible design features (cut and silhouette, construction, print, details, fabric) against style_guide; 1-3 best-fitting terms. Never decide from dark colors, a photo filter or the background. If no listed term fits, use another precise style term.
- description: one sentence with the details that distinguish this item from similar ones.
- styles: at most 3 entries copied from user_styles that agree with tags.style (same term or a synonym). Only clear matches; [] if none fits rather than a loosely related style.
- bbox: [x_min, y_min, x_max, y_max] as decimals in 0-1 relative to the image size.
- parts: every garment the photo presents (including the main one), each with garment_type, name, description and bbox as above; multiple items of the same garment type are allowed; list layers separately from inside to outside. For a full outfit, a set, or several garments photographed together, list each garment that can be worn on its own (e.g. the top, trousers and shoes); when the photo shows off one garment and the other clothes are only styling (e.g. what the model wears in a product shot), list only that garment and choose only its categories.
</rules>
{{hint}}
<example_output>
{{json_example}}
</example_output>"""

    private const val SIMPLE_SYSTEM = """You recognize clothes in photos. Output only one JSON object and nothing else."""

    private const val SIMPLE_ANALYZE_USER = """Look at the photo, recognize the main garment and return json with English values.
categories (array, copy every one that applies, e.g. both "Tops" and "Shirts"; for a whole outfit include the category of every garment): {{categories}}
garment_type (choose one): {{garment_types}}
parts: every garment the photo presents, each with garment_type, name, description, bbox, from inner to outer layer. If only one garment is presented and the rest is styling, list only that one.
tags: each dimension is an array of short lower-case English words, [] when unsure:
{{dimensions}}
Style guide (judge tags.style by design, not by dark colors or filters):
{{style_guide}}
styles (copy only from this list, at most 3, must agree with tags.style, [] if none fits): {{styles}}
{{hint}}
Example:
{{json_example}}"""

    // ---------------------------------------------------------------- Duplicate comparison

    private fun compare(family: ModelFamily): PromptTemplate =
        if (family == ModelFamily.CLAUDE) PromptTemplate(XML_COMPARE_SYSTEM, XML_COMPARE_USER) else PromptTemplate(EN_COMPARE_SYSTEM, EN_COMPARE_USER)

    private const val EN_COMPARE_SYSTEM = """You are a meticulous garment authentication expert. Decide whether two photos show the same garment (the same physical item, or at least the same product in the same color).
Output exactly one valid JSON object and nothing else."""

    private const val EN_COMPARE_USER = """Decide whether the main garment in "Image A" and "Image B" is the same item. Image A is a new photo the user wants to check; Image B is an item already recorded in the wardrobe.

Compare carefully: garment kind, color and shade, print/pattern content and position, material texture, collar/cuffs/hem, buttons/zips/pockets, logos, fit and length.
Rules:
- Different camera angle, lighting, background, folding/hanging, or being worn does NOT make them different.
- A clear difference in color, pattern or key details means they are different.
- If information is insufficient, give the more likely answer with a lower confidence.

Known info for Image A: {{item_a}}
Recorded info for Image B: {{item_b}}

Output format (write reason and differences in English):
{"same": true or false, "confidence": decimal between 0 and 1, "reason": "one sentence explaining the decision", "differences": ["differences found, or an empty array"]}"""

    private const val XML_COMPARE_SYSTEM = """You are a meticulous garment authentication expert. Respond with exactly one JSON object and nothing else."""

    private const val XML_COMPARE_USER = """<task>
Decide whether the main garment in Image A and Image B is the same item (the same physical piece, or the same product in the same color).
Image A is a new photo to check; Image B is an item already in the wardrobe.
</task>

<checklist>garment kind, color and shade, print/pattern content and position, material texture, collar/cuffs/hem, buttons/zips/pockets, logos, fit and length</checklist>

<rules>
- Camera angle, lighting, background, folding/hanging, or being worn do not make items different.
- A clear difference in color, pattern or key details means different items.
- If unsure, give the more likely answer with lower confidence.
- Write reason and differences in English.
</rules>

<image_a_info>{{item_a}}</image_a_info>
<image_b_info>{{item_b}}</image_b_info>

<output_format>
{"same": true or false, "confidence": 0-1 decimal, "reason": "one sentence", "differences": ["..."]}
</output_format>"""

    // ---------------------------------------------------------------- Search

    private const val EN_QUERY_SYSTEM = """You are a wardrobe search assistant that converts a natural-language request into structured search filters. Output exactly one valid JSON object."""

    private const val EN_QUERY_USER = """User request: "{{query}}"

User categories: {{categories}}
User styles: {{styles}}
Tag dimensions and common vocabulary:
{{dimensions}}

Return:
{"category": "one item from the categories, or null", "styles": ["items from the styles"], "tags": {"dimension_key": ["values in English"]}, "keywords": ["other keywords that fit no dimension"]}
Rules:
- Include only dimensions that the request states or strongly implies, keyed by the English dimension keys above.
- Infer implicit conditions sensibly, e.g. "for a summer date" -> season:["summer"], occasion:["date"]; "warm" -> thickness:["thick"], season:["winter"].
- Do not invent conditions that are not in the request."""
}
