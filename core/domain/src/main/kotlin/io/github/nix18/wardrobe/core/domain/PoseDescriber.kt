package io.github.nix18.wardrobe.core.domain

import io.github.nix18.wardrobe.core.model.PoseJoint
import io.github.nix18.wardrobe.core.model.PosePoint
import io.github.nix18.wardrobe.core.model.PoseSkeleton
import kotlin.math.abs
import kotlin.math.hypot

/**
 * Describes a pose from its skeleton. Like the presets, it names a hand or leg by its side of the image, because image
 * models read a plain "right hand" as the viewer's right and mirror the pose.
 */
object PoseDescriber {

    private enum class Side(val hand: String, val leg: String) {
        RIGHT("the hand on the left side of the image (the model's right hand)", "the leg on the left side of the image (the model's right leg)"),
        LEFT("the hand on the right side of the image (the model's left hand)", "the leg on the right side of the image (the model's left leg)"),
    }

    /**
     * Only states visible 2D positions. Foreshortening and estimated depth are not enough to call a pose sitting, walking
     * or hands in pockets. Returns null when too few joints are visible.
     */
    fun describePhoto(skeleton: PoseSkeleton): String? {
        // Distances in units of the canvas height
        fun point(joint: PoseJoint): PosePoint? = skeleton[joint]?.let { PosePoint(it.x * PoseSkeleton.ASPECT, it.y, it.z) }
        val neck = point(PoseJoint.NECK) ?: return null
        val hips = listOfNotNull(point(PoseJoint.RIGHT_HIP), point(PoseJoint.LEFT_HIP)).ifEmpty { return null }
        val torso = hypot(neck.x - hips.map { it.x }.average().toFloat(), neck.y - hips.map { it.y }.average().toFloat())
        if (torso <= 0f) return null

        val clauses = mutableListOf<String>()
        Side.entries.forEach { side ->
            val right = side == Side.RIGHT
            val shoulder = point(if (right) PoseJoint.RIGHT_SHOULDER else PoseJoint.LEFT_SHOULDER) ?: return@forEach
            val wrist = point(if (right) PoseJoint.RIGHT_WRIST else PoseJoint.LEFT_WRIST) ?: return@forEach
            val height = (wrist.y - shoulder.y) / torso
            val position = when {
                height < -0.15f -> "above the shoulder"
                height < 0.25f -> "near shoulder height"
                else -> "below the shoulder"
            }
            clauses += "${side.hand} has its wrist $position; follow the skeleton for the elbow bend"
        }
        val rightKnee = point(PoseJoint.RIGHT_KNEE)
        val leftKnee = point(PoseJoint.LEFT_KNEE)
        if (rightKnee != null && leftKnee != null && abs(rightKnee.y - leftKnee.y) > 0.12f * torso) {
            val higher = if (rightKnee.y < leftKnee.y) Side.RIGHT else Side.LEFT
            clauses += "the knee of ${higher.leg} is higher than the other knee; preserve the asymmetric legs"
        }
        if (clauses.isEmpty()) return null
        clauses += "visible joint positions follow the front skeleton; missing joints and depth do not establish sitting, standing or a support object"
        return clauses.joinToString("; ")
    }
}
