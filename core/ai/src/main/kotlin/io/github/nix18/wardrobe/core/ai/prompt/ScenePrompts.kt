package io.github.nix18.wardrobe.core.ai.prompt

/** A scene only controls the environment, camera and light; the person and garments keep their own references. */
object ScenePrompts {
    const val ROLE = "empty background reference: use this exact environment and composition, never use it as the person's identity, pose or clothing"

    fun rule(index: Int?, description: String): String {
        if (index == null) return "Keep the neutral backdrop and framing of the model base; do not recolour the background."
        val detail = description.trim().let { if (it.isEmpty()) "" else " $it" }
        return "Scene: use the empty environment in Image $index.$detail " +
            "Keep its landmarks, floor, horizon, lens, framing, light direction and colour temperature. " +
            "Place the feet naturally on the floor plane with matching soft contact shadows. " +
            "Match the environment's broad lighting with soft fill on the face; retain the selected makeup and skin finish, normal anatomy and garment colours. " +
            "No global colour filter, harsh stripes on skin, extra people, duplicate limbs, mannequins or props covering the outfit. " +
            "If the scene reference is a simplified studio layout, render its materials as a photoreal environment while keeping its geometry. " +
            "This selected scene replaces any generic plain-background instruction elsewhere."
    }

    const val EXTRACT = "Create ONE reusable empty background plate from Image 1. Remove all people, faces, hair, bodies, mannequins, clothing, bags and handheld foreground items, " +
        "and their cast shadows/reflections. Reconstruct only the areas they occluded. Preserve the existing architecture, vegetation, fixed furniture, " +
        "floor, camera position, horizon, perspective, textures, light direction and colour. Keep a clear central space and usable floor for a full-body model. " +
        "Do not add a person, alter the setting, beautify a face, apply a style filter, add text or a watermark. Return a single empty scene with no panels."
}
