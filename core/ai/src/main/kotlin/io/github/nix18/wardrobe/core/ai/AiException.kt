package io.github.nix18.wardrobe.core.ai

/** AI 调用失败。[kind] 用于 UI 给出可操作的提示，[responseBody] 保留原始返回便于排查。 */
class AiException(
    val kind: Kind,
    message: String,
    val httpStatus: Int? = null,
    val responseBody: String? = null,
    val retryAfterMs: Long? = null,
    cause: Throwable? = null,
) : Exception(message, cause) {

    enum class Kind(val hint: String) {
        CONFIG("The setup is incomplete"),
        AUTH("Sign-in was rejected. Check the API key and authentication method"),
        RATE_LIMIT("Too many requests, or your credit has run out"),
        BAD_REQUEST("The request was rejected. Check the model name, API format and extra parameters"),
        NOT_FOUND("The address or model doesn't exist. Check the Base URL and model name"),
        SERVER("The AI service had an error. Try again later"),
        NETWORK("Network connection failed"),
        TIMEOUT("Timed out: this device stopped waiting. You can raise the timeout in the service settings"),
        /** 服务商或中转网关自己的超时（408 / 504 / 524 等），与本机的超时设置无关 */
        SERVER_TIMEOUT("Server timeout: the provider or its gateway ended the request before there was a result. Raising the timeout on this device won't help"),
        EMPTY_RESPONSE("The model returned nothing"),
        PARSE("The model's reply couldn't be read"),
        UNSUPPORTED("This model doesn't support that"),
    }

    val retryable: Boolean
        get() = kind == Kind.RATE_LIMIT || kind == Kind.SERVER || kind == Kind.NETWORK || kind == Kind.TIMEOUT ||
            kind == Kind.SERVER_TIMEOUT

    /** The account has no credit left. OpenAI answers this with 429 as well, but unlike a rate limit, waiting doesn't help */
    val outOfCredit: Boolean
        get() = httpStatus == 402 || OUT_OF_CREDIT.any { responseBody.orEmpty().contains(it, ignoreCase = true) }

    /** 面向用户的完整提示 */
    val userMessage: String
        get() = buildString {
            append(kind.hint)
            httpStatus?.let { append(" (HTTP ").append(it).append(')') }
            val detail = message.orEmpty()
            if (detail.isNotBlank() && detail != kind.hint) append(": ").append(detail.take(300))
        }

    companion object {
        /** @param elapsedSeconds 从发出请求到收到这个响应用了多久，服务端超时时附在说明里，便于判断是哪一层的限制 */
        fun fromHttp(status: Int, body: String, retryAfterHeader: String?, elapsedSeconds: Long? = null): AiException {
            val detail = ErrorMessages.extract(body)
            val kind = when (status) {
                401, 403 -> Kind.AUTH
                404 -> Kind.NOT_FOUND
                // 499 是 nginx 与中转（CLIProxyAPI、new-api 等）的“请求在出结果前被取消”：上游或中间链路断开，与 504 一样调大本机超时无效
                408, 499, 504, 524 -> Kind.SERVER_TIMEOUT
                429 -> Kind.RATE_LIMIT
                // 中转服务常把上游超时包装成 500 / 502
                in 500..599 -> if (mentionsTimeout(detail)) Kind.SERVER_TIMEOUT else Kind.SERVER
                else -> Kind.BAD_REQUEST
            }
            val message = if (kind == Kind.SERVER_TIMEOUT && elapsedSeconds != null) {
                "After $elapsedSeconds s, " + (if (status == 499) "the server ended the request" else "the server reported a timeout") + (if (detail.isNotBlank()) ": $detail" else "")
            } else {
                detail
            }
            val retryAfter = retryAfterHeader?.trim()?.toLongOrNull()?.let { it * 1000 }
            return AiException(kind, message, status, body.take(4000), retryAfter)
        }

        private val OUT_OF_CREDIT = listOf("insufficient_quota", "billing_hard_limit_reached", "exceeded your current quota")

        private val TIMEOUT_WORDS = Regex("timed?[ _-]?out|deadline|超时", RegexOption.IGNORE_CASE)

        /** 错误说明是否表示超时（如 upstream timeout、DEADLINE_EXCEEDED、Gateway Time-out、请求超时） */
        fun mentionsTimeout(text: String): Boolean = TIMEOUT_WORDS.containsMatchIn(text)
    }
}
