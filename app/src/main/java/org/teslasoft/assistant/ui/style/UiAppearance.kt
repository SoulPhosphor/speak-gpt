package org.teslasoft.assistant.ui.style

import android.content.Context
import android.content.res.ColorStateList
import android.content.res.Resources
import androidx.annotation.AttrRes
import androidx.annotation.ColorInt
import androidx.annotation.DimenRes

/** Shared access to stylesheet values for visual states built in code. */
object UiAppearance {
    fun opacity(context: Context, @AttrRes role: Int): Float {
        val attributes = context.obtainStyledAttributes(intArrayOf(role))
        return try {
            require(attributes.hasValue(0)) { "Appearance opacity role is missing" }
            attributes.getFloat(0, Float.NaN)
        } finally { attributes.recycle() }
    }

    fun integer(context: Context, @AttrRes role: Int): Int {
        val attributes = context.obtainStyledAttributes(intArrayOf(role))
        return try {
            require(attributes.hasValue(0)) { "Appearance integer role is missing" }
            attributes.getInt(0, 0)
        } finally { attributes.recycle() }
    }

    fun dimension(resources: Resources, @DimenRes value: Int): Float = resources.getDimension(value)

    /** Match existing truncation toward zero, including negative dimensions. */
    fun pixels(resources: Resources, @DimenRes value: Int): Int = dimension(resources, value).toInt()

    /** Logical units for calculations that already used integer dp. */
    fun logicalDimension(resources: Resources, @DimenRes value: Int): Float {
        val decoded = android.util.TypedValue()
        resources.getValue(value, decoded, true)
        require(decoded.type == android.util.TypedValue.TYPE_DIMENSION)
        return android.util.TypedValue.complexToFloat(decoded.data)
    }

    /** This marker preserves the former null typeface exactly. */
    fun font(context: Context, @AttrRes role: Int): android.graphics.Typeface? {
        val attributes = context.obtainStyledAttributes(intArrayOf(role))
        return try {
            require(attributes.hasValue(0)) { "Appearance font role is missing" }
            val resource = attributes.getResourceId(0, 0)
            if (resource != 0) {
                requireNotNull(androidx.core.content.res.ResourcesCompat.getFont(context, resource))
            } else {
                val family = requireNotNull(attributes.getString(0))
                if (family == "system-default") null
                else android.graphics.Typeface.create(family, android.graphics.Typeface.NORMAL)
            }
        } finally { attributes.recycle() }
    }

    /** The exported image's existing black matte is image content, not a theme surface. */
    @ColorInt
    fun imageExportMatte(resources: Resources): Int =
        resources.getColor(org.teslasoft.assistant.R.color.export_image_matte, null)

    @ColorInt
    fun color(context: Context, @AttrRes role: Int): Int = colors(context, role).defaultColor

    fun colors(context: Context, @AttrRes role: Int): ColorStateList =
        colors(context.resources, context.theme, role)

    @ColorInt
    fun color(resources: Resources, theme: Resources.Theme?, @AttrRes role: Int): Int =
        colors(resources, theme, role).defaultColor

    private fun colors(resources: Resources, theme: Resources.Theme?, @AttrRes role: Int): ColorStateList {
        val resolvedTheme = requireNotNull(theme) { "Appearance requires a themed context" }
        val attributes = resolvedTheme.obtainStyledAttributes(intArrayOf(role))
        return try {
            requireNotNull(attributes.getColorStateList(0)) {
                "Appearance role is missing: ${resources.getResourceName(role)}"
            }
        } finally {
            attributes.recycle()
        }
    }
}
