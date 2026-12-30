package io.github.nix18.wardrobe.ui.tryon

import io.github.nix18.wardrobe.core.model.WornGarment
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * 跨页面向试穿页发起请求：从衣柜首页「AI 灵感搭配 / 随心翻牌」把挑中的单品组合（保留逐件 [WornGarment] 身份）预填进试衣镜。
 */
@Singleton
class TryOnRequests @Inject constructor() {
    private val _prefill = MutableStateFlow<TryOnPrefill?>(null)
    val prefill: StateFlow<TryOnPrefill?> = _prefill.asStateFlow()

    fun prefillGarments(items: List<WornGarment>, wearNote: String = "") {
        _prefill.value = TryOnPrefill(items.distinctBy { it.key }, wearNote).takeIf { items.isNotEmpty() }
    }

    fun consumePrefill() {
        _prefill.value = null
    }
}

/** [wearNote] says how the pieces are worn, such as which shirt is tucked in */
data class TryOnPrefill(val items: List<WornGarment>, val wearNote: String = "")

/** Swaps what the last look said about wearing it for the words of the next one, and keeps what the user wrote */
internal fun replaceWearNote(note: String, last: String, next: String): String =
    listOf(if (last.isEmpty()) note else note.replace(last, " "), next).map { it.trim() }.filter { it.isNotEmpty() }.joinToString(" ").take(MAX_NOTE)

internal const val MAX_NOTE = 300
