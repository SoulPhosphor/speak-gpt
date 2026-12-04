package org.teslasoft.assistant.ui.style

import android.content.Context
import android.content.res.ColorStateList
import android.content.res.Resources
import androidx.annotation.AttrRes
import androidx.annotation.ColorInt

/** Shared access to stylesheet values for visual states built in code. */
object UiAppearance {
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
