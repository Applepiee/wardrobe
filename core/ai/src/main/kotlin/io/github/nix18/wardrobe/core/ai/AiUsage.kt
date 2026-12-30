package io.github.nix18.wardrobe.core.ai

/** What an AI call was made for, so the usage screen can show the cost per feature */
enum class AiFeature { TAGGING, THUMBNAIL, TRY_ON, SHOPPING, OUTFIT_IDEAS, MODEL, BACKGROUND, SEARCH, DUPLICATE_CHECK, TRANSLATION, EMBEDDING, TEST }

/**
 * Tokens reported by the service. [inputTokens] includes [cachedInputTokens] and [imageInputTokens];
 * [outputTokens] includes reasoning tokens.
 */
data class TokenUsage(
    val inputTokens: Int?,
    val outputTokens: Int?,
    val cachedInputTokens: Int? = null,
    val imageInputTokens: Int? = null,
)

/** One answered (and therefore billed) request; [tokens] is null when the service reported none */
data class ApiUsage(
    val feature: AiFeature,
    val provider: String,
    val baseUrl: String,
    val model: String,
    val tokens: TokenUsage?,
    val images: Int = 0,
)

fun interface UsageSink {
    fun record(usage: ApiUsage)

    companion object {
        val NONE = UsageSink { }
    }
}
