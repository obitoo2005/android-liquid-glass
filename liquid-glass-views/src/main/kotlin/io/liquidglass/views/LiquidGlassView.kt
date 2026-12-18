package io.liquidglass.views

import android.content.Context
import android.util.AttributeSet

/**
 * Lightweight leaf View displaying a Liquid Glass surface (useful for standalone decorative
 * lenses, pill backdrops, or overlay indicators in XML layouts).
 */
class LiquidGlassView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0,
) : LiquidGlassFrameLayout(context, attrs, defStyleAttr)
