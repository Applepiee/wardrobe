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
    private val _prefillGarments = MutableStateFlow<List<WornGarment>>(emptyList())
    val prefillGarments: StateFlow<List<WornGarment>> = _prefillGarments.asStateFlow()

    fun prefillGarments(items: List<WornGarment>) {
        _prefillGarments.value = items.distinctBy { it.key }
    }

    fun consumePrefill() {
        _prefillGarments.value = emptyList()
    }
}
