package io.liquidglass.core

/**
 * Tuned spring parameters matching Apple iOS 26 fluid Liquid Glass motion.
 */
object LiquidGlassPhysics {
    /** Elastic spring for press scale and squash-stretch feedback. */
    const val PRESS_DAMPING_RATIO = 0.62f
    const val PRESS_STIFFNESS = 420f

    /** Fluid spring for morphing shapes and sliding active tab pills. */
    const val MORPH_DAMPING_RATIO = 0.76f
    const val MORPH_STIFFNESS = 340f

    /** Snappy spring for specular touch-highlight tracking. */
    const val HIGHLIGHT_DAMPING_RATIO = 0.85f
    const val HIGHLIGHT_STIFFNESS = 520f

    /** Subtle expansion scale factor when a glass control is pressed. */
    const val DEFAULT_PRESS_SCALE = 1.04f

    /** Maximum subtle squash-stretch ratio during fast horizontal drag. */
    const val MAX_DRAG_STRETCH = 0.06f
}

/**
 * Descriptor of an individual glass shape inside a merged [LiquidGlassGroup].
 */
data class GlassGroupShape(
    val centerX: Float,
    val centerY: Float,
    val halfWidth: Float,
    val halfHeight: Float,
    val cornerRadius: Float,
)
