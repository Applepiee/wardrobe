package io.github.nix18.wardrobe.core.ai

import io.github.nix18.wardrobe.core.model.ApiFormat
import io.github.nix18.wardrobe.core.model.AuthStyle

/**
 * 常见服务的预设，仅用于“一键填充”。模型名更新很快，界面上提供“获取模型列表”按钮，
 * 预设中的模型名只是示例，用户可以随意修改。
 */
data class ProviderPreset(
    val id: String,
    val name: String,
    val format: ApiFormat,
    val baseUrl: String,
    val exampleModels: List<String>,
    val supportsVision: Boolean = true,
    val jsonMode: Boolean = true,
    val authStyle: AuthStyle = AuthStyle.AUTO,
    val note: String = "",
) {
    val defaultModel: String get() = exampleModels.firstOrNull().orEmpty()

    val generatesImages: Boolean get() = format.generatesImages
}

object ProviderPresets {

    val all: List<ProviderPreset> = listOf(
        ProviderPreset(
            id = "openai",
            name = "OpenAI",
            format = ApiFormat.RESPONSES,
            baseUrl = "https://api.openai.com/v1",
            exampleModels = listOf("gpt-6-luna", "gpt-5.6-luna", "gpt-5.4-mini"),
            note = "Supports both Chat Completions and Responses. gpt-6-luna is the cheapest current model that can read photos.",
        ),
        ProviderPreset(
            id = "anthropic",
            name = "Anthropic Claude",
            format = ApiFormat.ANTHROPIC_MESSAGES,
            baseUrl = "https://api.anthropic.com",
            exampleModels = listOf("claude-sonnet-5-5", "claude-haiku-4-5"),
            jsonMode = false,
            note = "The Messages API has no JSON mode, so the prompt asks for JSON.",
        ),
        ProviderPreset(
            id = "deepseek",
            name = "DeepSeek",
            format = ApiFormat.CHAT_COMPLETIONS,
            baseUrl = "https://api.deepseek.com",
            exampleModels = listOf("deepseek-v4-flash", "deepseek-v4-pro"),
            note = "Also offers an Anthropic-compatible endpoint: https://api.deepseek.com/anthropic . If the chosen model can't read images, turn off “Supports image input” and assign image tagging to another model.",
        ),
        ProviderPreset(
            id = "qwen",
            name = "Qwen (Alibaba Cloud Model Studio)",
            format = ApiFormat.CHAT_COMPLETIONS,
            baseUrl = "https://dashscope.aliyuncs.com/compatible-mode/v1",
            exampleModels = listOf("qwen3-vl-plus", "qwen-vl-max", "qwen-vl-plus"),
            note = "International accounts use https://dashscope-intl.aliyuncs.com/compatible-mode/v1 . If a Qwen3 thinking model rejects JSON mode, add {\"enable_thinking\": false} to the extra parameters.",
        ),
        ProviderPreset(
            id = "zhipu",
            name = "Zhipu GLM",
            format = ApiFormat.CHAT_COMPLETIONS,
            baseUrl = "https://open.bigmodel.cn/api/paas/v4",
            exampleModels = listOf("glm-4.6v", "glm-4.5v", "glm-4v-flash"),
        ),
        ProviderPreset(
            id = "doubao",
            name = "Doubao (Volcengine Ark)",
            format = ApiFormat.CHAT_COMPLETIONS,
            baseUrl = "https://ark.cn-beijing.volces.com/api/v3",
            exampleModels = listOf("doubao-seed-1-6-vision-250815", "doubao-1-5-thinking-vision-pro-250428"),
            note = "For the model, enter the Model ID or inference endpoint ID (ep-…) from the Ark console.",
        ),
        ProviderPreset(
            id = "moonshot",
            name = "Kimi (Moonshot AI)",
            format = ApiFormat.CHAT_COMPLETIONS,
            baseUrl = "https://api.moonshot.cn/v1",
            exampleModels = listOf("moonshot-v1-8k-vision-preview", "kimi-latest"),
        ),
        ProviderPreset(
            id = "gemini",
            name = "Google Gemini",
            format = ApiFormat.CHAT_COMPLETIONS,
            baseUrl = "https://generativelanguage.googleapis.com/v1beta/openai",
            exampleModels = listOf("gemini-3-flash-preview", "gemini-2.5-flash"),
        ),
        ProviderPreset(
            id = "siliconflow",
            name = "SiliconFlow",
            format = ApiFormat.CHAT_COMPLETIONS,
            baseUrl = "https://api.siliconflow.cn/v1",
            exampleModels = listOf("Qwen/Qwen2.5-VL-72B-Instruct", "deepseek-ai/deepseek-vl2"),
        ),
        ProviderPreset(
            id = "openrouter",
            name = "OpenRouter",
            format = ApiFormat.CHAT_COMPLETIONS,
            baseUrl = "https://openrouter.ai/api/v1",
            exampleModels = listOf("openai/gpt-5-mini", "qwen/qwen3-vl-235b-a22b-instruct"),
        ),
        ProviderPreset(
            id = "ollama",
            name = "Ollama (local network)",
            format = ApiFormat.CHAT_COMPLETIONS,
            baseUrl = "http://192.168.1.100:11434/v1",
            exampleModels = listOf("qwen2.5vl:7b", "gemma3:12b", "llava:13b"),
            authStyle = AuthStyle.NONE,
            note = "Change the address to the IP of the computer running Ollama, and set OLLAMA_HOST=0.0.0.0 on that computer.",
        ),
        // ---- Agent / Token Plan 订阅套餐通道（识图打标、查重与灵感搭配，不含试穿生图）
        ProviderPreset(
            id = "doubao-coding-plan",
            name = "Doubao Coding Plan (Volcengine Ark)",
            format = ApiFormat.CHAT_COMPLETIONS,
            baseUrl = "https://ark.cn-beijing.volces.com/api/coding/v3",
            exampleModels = listOf("doubao-seed-2.0-code", "ark-code-latest", "doubao-seed-2.0-pro"),
            note = "Subscription endpoint for the Ark Coding Plan. Covers tagging and outfit ideas, not try-on images. Needs a Coding Plan API key.",
        ),
        ProviderPreset(
            id = "qwen-coding-plan",
            name = "Qwen Coding Plan (Alibaba Cloud)",
            format = ApiFormat.CHAT_COMPLETIONS,
            baseUrl = "https://coding.dashscope.aliyuncs.com/v1",
            exampleModels = listOf("qwen3.7-plus", "qwen3.6-plus", "qwen3.5-plus", "kimi-k2.5"),
            note = "Needs a Coding Plan key (starts with sk-sp-), which is separate from a pay-as-you-go key (sk-). Covers chat and tagging, not try-on images.",
        ),
        ProviderPreset(
            id = "zhipu-coding-plan",
            name = "Zhipu GLM Coding Plan (monthly)",
            format = ApiFormat.CHAT_COMPLETIONS,
            baseUrl = "https://open.bigmodel.cn/api/coding/paas/v4",
            exampleModels = listOf("glm-5.3-flash", "glm-4.6v", "glm-4.5v"),
            note = "Get the key from the “Coding Plan” tab in the Zhipu console. The allowance refreshes every 5 hours and never uses your cash balance. No try-on images.",
        ),
        ProviderPreset(
            id = "minimax-token-plan",
            name = "MiniMax Token Plan / M Plan",
            format = ApiFormat.CHAT_COMPLETIONS,
            baseUrl = "https://api.minimaxi.com/v1",
            exampleModels = listOf("MiniMax-M4", "MiniMax-M3.1-Flash", "MiniMax-M3"),
            note = "International accounts can change the Base URL to https://api.minimax.io/v1 . M4 can read images. No try-on images.",
        ),
        ProviderPreset(
            id = "tencent-token-plan",
            name = "Tencent Cloud TokenHub / Coding Plan",
            format = ApiFormat.CHAT_COMPLETIONS,
            baseUrl = "https://api.lkeap.cloud.tencent.com/coding/v3",
            exampleModels = listOf("tc-code-latest", "hy4", "hy4-flash", "kimi-k3"),
            note = "Needs a Tencent Cloud Token Plan key (starts with sk-sp- or sk-tp-), which is separate from a pay-as-you-go key. No try-on images.",
        ),
        // ---- 图像生成（AI 试穿、生成模特）
        ProviderPreset(
            id = "seedream",
            name = "Doubao Seedream (Volcengine Ark)",
            format = ApiFormat.ARK_IMAGES,
            baseUrl = "https://ark.cn-beijing.volces.com/api/v3",
            exampleModels = listOf("doubao-seedream-4-5-251128", "doubao-seedream-4-0-250828"),
            note = "Accepts several reference images, so it suits try-on and creating models. Turn on the Seedream model in the Ark console first. You can also enter an inference endpoint ID (ep-…) as the model.",
        ),
        ProviderPreset(
            id = "qwen-image",
            name = "Qwen Image (Alibaba Cloud Model Studio)",
            format = ApiFormat.DASHSCOPE_IMAGE,
            baseUrl = "https://dashscope.aliyuncs.com/api/v1",
            exampleModels = listOf("qwen-image-edit-plus", "qwen-image-2.0-pro", "qwen-image-plus"),
            note = "qwen-image-edit-plus handles try-on and photo clean-up (up to 3 reference images; more clothes are combined into a collage). “Create model” is text-to-image, so assign it to a text-to-image model such as qwen-image-plus. International accounts use https://dashscope-intl.aliyuncs.com/api/v1 .",
        ),
        ProviderPreset(
            id = "gemini-image",
            name = "Gemini images (Nano Banana)",
            format = ApiFormat.GEMINI_IMAGE,
            baseUrl = "https://generativelanguage.googleapis.com",
            exampleModels = listOf("gemini-2.5-flash-image", "gemini-3.1-flash-image", "gemini-3-pro-image"),
            note = "Native Gemini API. If you use a proxy that offers the native Gemini format, change the Base URL to its address.",
        ),
        ProviderPreset(
            id = "openai-image",
            name = "OpenAI gpt-image",
            format = ApiFormat.OPENAI_IMAGES,
            baseUrl = "https://api.openai.com/v1",
            exampleModels = listOf("gpt-image-2.6-sunburst", "gpt-image-2.5-flare"),
            note = "With the official OpenAI address, the app picks a fast model for thumbnails and a better one for try-on. You can change both under “AI usage & cost”.",
        ),
        ProviderPreset(
            id = "openrouter-image",
            name = "OpenRouter images",
            format = ApiFormat.CHAT_IMAGE,
            baseUrl = "https://openrouter.ai/api/v1",
            exampleModels = listOf("google/gemini-2.5-flash-image", "openai/gpt-5-image-mini"),
            note = "Returns images through Chat Completions. Also works with other platforms that do the same.",
        ),
        ProviderPreset(
            id = "custom",
            name = "Custom",
            format = ApiFormat.CHAT_COMPLETIONS,
            baseUrl = "",
            exampleModels = emptyList(),
        ),
    )

    fun byId(id: String): ProviderPreset? = all.firstOrNull { it.id == id }
}
