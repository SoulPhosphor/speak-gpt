/**************************************************************************
 * Copyright (c) 2023-2026 Dmytro Ostapenko. All rights reserved.
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *  http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 **************************************************************************/

package org.teslasoft.assistant.theme

import android.app.Activity
import android.content.Context
import androidx.appcompat.content.res.AppCompatResources
import androidx.core.content.ContextCompat
import androidx.core.graphics.drawable.DrawableCompat
import org.teslasoft.assistant.R


class ThemeManager {
    companion object {
        private var themeManager: ThemeManager? = null

        @JvmStatic
        fun getThemeManager(): ThemeManager {
            if (themeManager == null) themeManager = ThemeManager()
            return themeManager!!
        }
    }

    /**
     * Applies the user's preset color palette as a theme overlay
     * (ui-redesign-plan.md). Every activity must call this in onCreate
     * BEFORE setContentView, otherwise inflated views resolve color roles
     * from the base theme and the palette silently doesn't apply.
     */
    fun applyPalette(activity: Activity) {
        val choice = Palettes.current(activity)
        activity.theme.applyStyle(choice.style, true)
        // Never force decor creation before a screen requests its window features.
        activity.window.peekDecorView()?.let { decor ->
            androidx.core.view.WindowCompat.getInsetsController(activity.window, decor).apply {
                isAppearanceLightStatusBars = choice.light
                isAppearanceLightNavigationBars = choice.light
            }
        }
    }

    fun applyTheme(context: Context, isAmoled: Boolean) {
        // Purple magic
        recolor(R.drawable.btn_accent_tonal_v4, context, isAmoled)
        recolor(R.drawable.btn_accent_tonal_v5, context, isAmoled)
        recolor(R.drawable.btn_accent_icon_large_100, context, isAmoled)
        // Chat header icons had this AMOLED tint through btn_accent_tonal_v4
        // before they got their own drawable; keep it in AMOLED mode only.
        recolor(R.drawable.btn_chat_header_action, context, isAmoled)
    }

    private fun recolor(color: Int, context: Context, isAmoled: Boolean) {
        if (isAmoled) {
            DrawableCompat.setTint(
                DrawableCompat.wrap(
                    AppCompatResources.getDrawable(
                        context, color
                    )!!
                ), getAmoledSurfaceColor(context)
            )
        } else {
            // The normal look comes from the drawable's XML. Only clear a tint
            // the legacy AMOLED branch may have left on this shared drawable.
            DrawableCompat.setTintList(
                DrawableCompat.wrap(
                    AppCompatResources.getDrawable(
                        context, color
                    )!!
                ), null
            )
        }
    }

    private fun getAmoledSurfaceColor(context: Context): Int {
        return ContextCompat.getColor(context, R.color.amoled_accent_50)
    }

}
