package io.github.nix18.wardrobe.core.domain

import io.github.nix18.wardrobe.core.model.PoseGuide
import io.github.nix18.wardrobe.core.model.PoseSkeleton
import io.github.nix18.wardrobe.core.model.PoseTemplate

/**
 * 内置的试穿动作。骨骼按约 170cm 的人体比例由关节角度推算（鼻尖约在画面 14% 高度、脚踝约在 93%），
 * 与试穿结果“头顶到鞋底完整入画”的竖版 3:4 构图一致。每个关节带深度（负值朝向镜头）。
 * 说明文字用“画面左侧/右侧”指明是哪只手、哪条腿：只写“右手”时图像模型常按观看者的左右理解，与骨骼矛盾，动作就会左右颠倒。
 */
object PosePresets {

    val all: List<PoseGuide> = listOf(
        preset(
            "pose-stand", "Natural stance",
            "standing naturally facing the camera, arms relaxed at the sides, feet shoulder-width apart",
            0.500f, 0.140f, -0.029f, 0.500f, 0.232f, -0.004f, 0.366f, 0.237f, 0.004f, 0.322f, 0.392f, 0.008f, 0.297f, 0.527f, -0.006f, 0.634f, 0.237f, 0.004f, 0.678f, 0.392f, 0.008f, 0.703f, 0.527f, -0.006f, 0.440f, 0.509f, 0.000f, 0.420f, 0.724f, -0.006f, 0.410f, 0.930f, 0.004f, 0.560f, 0.509f, 0.000f, 0.580f, 0.724f, -0.006f, 0.590f, 0.930f, 0.004f, 0.479f, 0.126f, -0.023f, 0.521f, 0.126f, -0.023f, 0.456f, 0.134f, 0.006f, 0.544f, 0.134f, 0.006f,
        ),
        preset(
            "pose-hand-hip", "One hand on hip",
            "the hand on the left side of the image (the model's right hand) rests on the hip with the elbow pointing out; the arm on the right side of the image hangs relaxed; weight on the leg on the left side of the image",
            0.500f, 0.140f, -0.029f, 0.500f, 0.232f, -0.004f, 0.366f, 0.237f, 0.004f, 0.230f, 0.358f, 0.029f, 0.388f, 0.427f, -0.020f, 0.634f, 0.237f, 0.004f, 0.671f, 0.393f, 0.008f, 0.690f, 0.529f, -0.006f, 0.440f, 0.509f, 0.000f, 0.430f, 0.724f, -0.006f, 0.425f, 0.931f, 0.004f, 0.560f, 0.509f, 0.000f, 0.605f, 0.722f, -0.006f, 0.624f, 0.928f, 0.004f, 0.479f, 0.126f, -0.023f, 0.521f, 0.126f, -0.023f, 0.456f, 0.134f, 0.006f, 0.544f, 0.134f, 0.006f,
        ),
        preset(
            "pose-hands-hips", "Hands on hips",
            "both hands on the hips with elbows out, feet apart, confident stance",
            0.500f, 0.140f, -0.029f, 0.500f, 0.232f, -0.004f, 0.366f, 0.237f, 0.004f, 0.230f, 0.358f, 0.029f, 0.388f, 0.427f, -0.020f, 0.634f, 0.237f, 0.004f, 0.770f, 0.358f, 0.029f, 0.612f, 0.427f, -0.020f, 0.440f, 0.509f, 0.000f, 0.410f, 0.723f, -0.006f, 0.396f, 0.929f, 0.004f, 0.560f, 0.509f, 0.000f, 0.590f, 0.723f, -0.006f, 0.604f, 0.929f, 0.004f, 0.479f, 0.126f, -0.023f, 0.521f, 0.126f, -0.023f, 0.456f, 0.134f, 0.006f, 0.544f, 0.134f, 0.006f,
        ),
        preset(
            "pose-pockets", "Hands in pockets",
            "both hands in the trouser pockets, shoulders relaxed, casual stance",
            0.500f, 0.140f, -0.029f, 0.500f, 0.232f, -0.004f, 0.366f, 0.237f, 0.004f, 0.329f, 0.393f, 0.015f, 0.380f, 0.525f, -0.044f, 0.634f, 0.237f, 0.004f, 0.671f, 0.393f, 0.015f, 0.620f, 0.525f, -0.044f, 0.440f, 0.509f, 0.000f, 0.420f, 0.724f, -0.006f, 0.410f, 0.930f, 0.004f, 0.560f, 0.509f, 0.000f, 0.580f, 0.724f, -0.006f, 0.590f, 0.930f, 0.004f, 0.479f, 0.126f, -0.023f, 0.521f, 0.126f, -0.023f, 0.456f, 0.134f, 0.006f, 0.544f, 0.134f, 0.006f,
        ),
        preset(
            "pose-one-pocket", "One hand in pocket",
            "the hand on the left side of the image (the model's right hand) is in the pocket; the arm on the right side of the image hangs relaxed; the knee on the right side of the image is slightly bent, with the weight on the leg on the left side of the image",
            0.500f, 0.140f, -0.029f, 0.500f, 0.232f, -0.004f, 0.366f, 0.237f, 0.004f, 0.329f, 0.393f, 0.015f, 0.380f, 0.525f, -0.044f, 0.634f, 0.237f, 0.004f, 0.671f, 0.393f, 0.008f, 0.690f, 0.529f, -0.006f, 0.440f, 0.509f, 0.000f, 0.430f, 0.724f, -0.006f, 0.425f, 0.931f, 0.004f, 0.560f, 0.509f, 0.000f, 0.545f, 0.724f, -0.029f, 0.583f, 0.928f, 0.004f, 0.479f, 0.126f, -0.023f, 0.521f, 0.126f, -0.023f, 0.456f, 0.134f, 0.006f, 0.544f, 0.134f, 0.006f,
        ),
        preset(
            "pose-walk", "Walking",
            "walking towards the camera mid-stride: the leg on the left side of the image (the model's right leg) is forward, the leg on the right side of the image is behind with the knee slightly bent, arms swinging opposite to the legs",
            0.500f, 0.140f, -0.029f, 0.500f, 0.232f, -0.004f, 0.366f, 0.237f, 0.004f, 0.329f, 0.393f, 0.044f, 0.317f, 0.529f, 0.078f, 0.634f, 0.237f, 0.004f, 0.663f, 0.394f, -0.044f, 0.646f, 0.516f, -0.093f, 0.440f, 0.509f, 0.000f, 0.450f, 0.724f, -0.068f, 0.440f, 0.941f, -0.059f, 0.560f, 0.509f, 0.000f, 0.579f, 0.713f, 0.029f, 0.604f, 0.894f, 0.107f, 0.479f, 0.126f, -0.023f, 0.521f, 0.126f, -0.023f, 0.456f, 0.134f, 0.006f, 0.544f, 0.134f, 0.006f,
        ),
        preset(
            "pose-arms-crossed", "Arms crossed",
            "arms crossed over the chest, feet shoulder-width apart",
            0.500f, 0.140f, -0.029f, 0.500f, 0.232f, -0.004f, 0.366f, 0.237f, 0.004f, 0.329f, 0.393f, -0.034f, 0.508f, 0.365f, -0.073f, 0.634f, 0.237f, 0.004f, 0.671f, 0.393f, -0.034f, 0.492f, 0.365f, -0.073f, 0.440f, 0.509f, 0.000f, 0.420f, 0.724f, -0.006f, 0.410f, 0.930f, 0.004f, 0.560f, 0.509f, 0.000f, 0.580f, 0.724f, -0.006f, 0.590f, 0.930f, 0.004f, 0.479f, 0.126f, -0.023f, 0.521f, 0.126f, -0.023f, 0.456f, 0.134f, 0.006f, 0.544f, 0.134f, 0.006f,
        ),
        preset(
            "pose-wave", "Waving",
            "the hand on the left side of the image (the model's right hand) is raised above the head, waving at the camera; the arm on the right side of the image hangs relaxed",
            0.500f, 0.140f, -0.029f, 0.500f, 0.232f, -0.004f, 0.366f, 0.237f, 0.004f, 0.158f, 0.210f, -0.010f, 0.111f, 0.078f, -0.034f, 0.634f, 0.237f, 0.004f, 0.678f, 0.392f, 0.008f, 0.703f, 0.527f, -0.006f, 0.440f, 0.509f, 0.000f, 0.420f, 0.724f, -0.006f, 0.410f, 0.930f, 0.004f, 0.560f, 0.509f, 0.000f, 0.580f, 0.724f, -0.006f, 0.590f, 0.930f, 0.004f, 0.479f, 0.126f, -0.023f, 0.521f, 0.126f, -0.023f, 0.456f, 0.134f, 0.006f, 0.544f, 0.134f, 0.006f,
        ),
        preset(
            "pose-cross-legs", "Crossed legs",
            "standing with the legs crossed at the ankles; the hand on the left side of the image (the model's right hand) rests on the hip; the arm on the right side of the image hangs relaxed",
            0.500f, 0.140f, -0.029f, 0.500f, 0.232f, -0.004f, 0.366f, 0.237f, 0.004f, 0.230f, 0.358f, 0.029f, 0.388f, 0.427f, -0.020f, 0.634f, 0.237f, 0.004f, 0.671f, 0.393f, 0.008f, 0.690f, 0.529f, -0.006f, 0.440f, 0.509f, 0.000f, 0.470f, 0.723f, -0.006f, 0.518f, 0.926f, -0.012f, 0.560f, 0.509f, 0.000f, 0.530f, 0.723f, -0.006f, 0.473f, 0.925f, 0.012f, 0.479f, 0.126f, -0.023f, 0.521f, 0.126f, -0.023f, 0.456f, 0.134f, 0.006f, 0.544f, 0.134f, 0.006f,
        ),
        preset(
            "pose-hand-head", "Hand by head",
            "the hand on the right side of the image (the model's left hand) is raised to touch the side of the head as if fixing the hair; the arm on the left side of the image hangs relaxed",
            0.500f, 0.140f, -0.029f, 0.500f, 0.232f, -0.004f, 0.366f, 0.237f, 0.004f, 0.322f, 0.392f, 0.008f, 0.297f, 0.527f, -0.006f, 0.634f, 0.237f, 0.004f, 0.783f, 0.125f, 0.029f, 0.602f, 0.114f, -0.010f, 0.440f, 0.509f, 0.000f, 0.420f, 0.724f, -0.006f, 0.410f, 0.930f, 0.004f, 0.560f, 0.509f, 0.000f, 0.580f, 0.724f, -0.006f, 0.590f, 0.930f, 0.004f, 0.479f, 0.126f, -0.023f, 0.521f, 0.126f, -0.023f, 0.456f, 0.134f, 0.006f, 0.544f, 0.134f, 0.006f,
        ),
        preset(
            "pose-sit", "Seated",
            "sitting on a stool facing the camera, thighs pointing towards the camera, lower legs hanging naturally, hands resting on the thighs",
            0.500f, 0.140f, -0.029f, 0.500f, 0.232f, -0.004f, 0.366f, 0.237f, 0.004f, 0.337f, 0.394f, -0.015f, 0.374f, 0.528f, -0.107f, 0.634f, 0.237f, 0.004f, 0.663f, 0.394f, -0.015f, 0.626f, 0.528f, -0.107f, 0.440f, 0.509f, 0.000f, 0.407f, 0.603f, -0.192f, 0.397f, 0.809f, -0.192f, 0.560f, 0.509f, 0.000f, 0.593f, 0.603f, -0.192f, 0.603f, 0.809f, -0.192f, 0.479f, 0.126f, -0.023f, 0.521f, 0.126f, -0.023f, 0.456f, 0.134f, 0.006f, 0.544f, 0.134f, 0.006f,
        ),
    )

    private val byId = all.associateBy { it.id }

    fun get(id: String?): PoseGuide? = id?.let { byId[it] }

    private fun preset(id: String, name: String, description: String, vararg xyz: Float) =
        PoseGuide(id, name, description, PoseSkeleton.of3(*xyz), isPreset = true)
}

/**
 * A template made from a photo, used as a try-on pose. The photo itself is the reference when it is kept; an older template
 * without a photo or note gets a text that only states where the visible joints are, without guessing the kind of pose.
 * [PoseGuide.description] stays what the user wrote, which is what the editor shows.
 */
fun PoseTemplate.toGuide(): PoseGuide {
    val note = description.trim()
    val text = if (sourceImage == null && note.isEmpty()) PoseDescriber.describePhoto(skeleton).orEmpty() else note
    return PoseGuide(id, name, description, skeleton, isPreset = false, promptText = text, sourceImage = sourceImage, sourceMirrored = sourceMirrored)
}
