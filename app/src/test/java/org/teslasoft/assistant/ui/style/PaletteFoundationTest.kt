package org.teslasoft.assistant.ui.style

import android.app.Application
import android.content.Context
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.Canvas
import android.util.TypedValue
import android.view.ContextThemeWrapper
import android.view.LayoutInflater
import android.widget.FrameLayout
import android.widget.TextView
import androidx.core.content.res.ResourcesCompat
import com.google.android.material.color.MaterialColors
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.ConscryptMode
import org.robolectric.annotation.GraphicsMode
import org.teslasoft.assistant.R
import org.teslasoft.assistant.preferences.GlobalPreferences
import org.teslasoft.assistant.preferences.Preferences

/** Exercise resource selection and inflation, including API-qualified theme inheritance. */
@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, application = Application::class, sdk = [28, 31, 36])
@ConscryptMode(ConscryptMode.Mode.OFF)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PaletteFoundationTest {
    private fun context(night: Boolean, theme: Int = R.style.UI_Material): ContextThemeWrapper {
        val application = RuntimeEnvironment.getApplication()
        val configuration = Configuration(application.resources.configuration).apply {
            uiMode = (uiMode and Configuration.UI_MODE_NIGHT_MASK.inv()) or
                if (night) Configuration.UI_MODE_NIGHT_YES else Configuration.UI_MODE_NIGHT_NO
        }
        return ContextThemeWrapper(application.createConfigurationContext(configuration), theme)
    }

    private fun color(context: Context, attribute: Int): Int =
        MaterialColors.getColor(context, attribute, "PaletteFoundationTest")

    @Test fun systemModeAndWindowStyleCannotSelectAnotherPalette() {
        val roles = listOf(
            androidx.appcompat.R.attr.colorPrimary,
            com.google.android.material.R.attr.colorSurface,
            com.google.android.material.R.attr.colorOnSurface,
            R.attr.appTextColor, R.attr.appSubtleTextColor, R.attr.appTitleTextColor,
            R.attr.appDropdownBackgroundColor, R.attr.appDropdownTextColor,
            R.attr.appUserMessageBackgroundColor, R.attr.appUserMessageTextColor,
            R.attr.appAssistantMessageBackgroundColor, R.attr.appAssistantMessageTextColor
        )
        val baseline = context(false)
        for (night in listOf(false, true)) {
            for (theme in listOf(R.style.Theme_App, R.style.UI_Material, R.style.UI_Fade, R.style.Theme_Transparent)) {
                val candidate = context(night, theme)
                val light = TypedValue()
                assertTrue(candidate.theme.resolveAttribute(androidx.appcompat.R.attr.isLightTheme, light, true))
                assertEquals("The app base must not follow system mode", 0, light.data)
                roles.forEach { role -> assertEquals("Different palette for night=$night theme=$theme role=$role",
                    color(baseline, role), color(candidate, role)) }
                assertEquals(baseline.getColor(R.color.window_background), candidate.getColor(R.color.window_background))
                val font = TypedValue()
                assertTrue(candidate.theme.resolveAttribute(R.attr.appFontFamily, font, true))
                assertEquals(R.font.default_font, font.resourceId)
            }
        }
    }

    @Test fun baseDarkSurfacesKeepTheOriginalVioletCharcoalPalette() {
        // Guard the visible palette, not just day/night consistency. Without
        // these explicit roles, Material 3 silently supplies neutral gray.
        for (night in listOf(false, true)) {
            val themed = context(night)
            assertEquals(0xFF26262A.toInt(),
                color(themed, com.google.android.material.R.attr.colorSurface))
            assertEquals(0xFF302F36.toInt(),
                color(themed, com.google.android.material.R.attr.colorSurfaceContainerHigh))
            assertEquals(0xFF424250.toInt(),
                color(themed, com.google.android.material.R.attr.colorSurfaceContainerHighest))
            assertEquals(0xFF2D2B36.toInt(),
                color(themed, com.google.android.material.R.attr.colorSecondaryContainer))
            assertEquals(0xFFD7D0F2.toInt(),
                color(themed, androidx.appcompat.R.attr.colorPrimary))
            assertEquals(color(themed, com.google.android.material.R.attr.colorSurface),
                color(themed, R.attr.appPageBackgroundColor))
            assertEquals(color(themed, com.google.android.material.R.attr.colorSurfaceContainerHigh),
                color(themed, R.attr.appInputBackgroundColor))
            assertEquals(color(themed, com.google.android.material.R.attr.colorSurfaceContainerHigh),
                color(themed, R.attr.appAssistantMessageBackgroundColor))
        }
    }

    @Test fun retainedAmoledSettingsCannotOverrideTheBaseOrDisappearFromStorage() {
        val context = context(false)
        val global = context.getSharedPreferences("settings", Context.MODE_PRIVATE)
        global.edit().putBoolean("amoled_pitch_black", true).commit()
        val local = context.getSharedPreferences("palette-test-chat", Context.MODE_PRIVATE)
        val preferences = Preferences(local, global, "palette-test", local)
        assertFalse(GlobalPreferences.getPreferences(context).getAmoledPitchBlack())
        assertFalse(preferences.getAmoledPitchBlack())
        assertTrue(global.getBoolean("amoled_pitch_black", false))
    }

    @Test fun readingSurfacesUseTheirOwnPaletteZones() {
        val context = context(false)
        val surfaces = mapOf(
            R.drawable.bubble_in to R.attr.appAssistantMessageBackgroundColor,
            R.drawable.bubble_out to R.attr.appUserMessageBackgroundColor,
            R.drawable.bg_input_surface to R.attr.appInputBackgroundColor
        )
        surfaces.forEach { (resource, role) ->
            val drawable = requireNotNull(ResourcesCompat.getDrawable(context.resources, resource, context.theme))
            val bitmap = Bitmap.createBitmap(100, 100, Bitmap.Config.ARGB_8888)
            drawable.setBounds(0, 0, bitmap.width, bitmap.height)
            drawable.draw(Canvas(bitmap))
            assertEquals(color(context, role), bitmap.getPixel(50, 50))
            bitmap.recycle()
        }
    }

    @Test fun sharedTextAndRepresentativeScreensInflateWithTheBaseFontAndRoleSizes() {
        val context = context(false)
        val title = TextView(context, null, 0, R.style.Widget_App_Row_Title)
        val subtitle = TextView(context, null, 0, R.style.Widget_App_Row_Subtitle)
        val hint = TextView(context, null, 0, R.style.Widget_App_Field_Hint)
        assertEquals(context.resources.getDimension(R.dimen.row_title_text_size), title.textSize, 0.01f)
        assertEquals(context.resources.getDimension(R.dimen.row_subtitle_text_size), subtitle.textSize, 0.01f)
        // TextView loads fonts through framework Resources, whose cache and
        // Typeface identity differ from AppCompat's font-loader cache.
        assertEquals(context.resources.getFont(R.font.default_font), subtitle.typeface)
        assertEquals(subtitle.typeface, hint.typeface)
        listOf(R.layout.activity_app_appearance, R.layout.activity_appearance, R.layout.activity_settings).forEach { layout ->
            val view = LayoutInflater.from(context).inflate(layout, FrameLayout(context), false)
            assertTrue("Missing shared header for $layout", view.findViewById<android.view.View>(R.id.action_bar) != null)
        }
        val colors = context.getColorStateList(R.color.dropdown_text)
        assertEquals(color(context, R.attr.appDropdownTextColor), colors.defaultColor)
        assertEquals(color(context, R.attr.appDropdownDisabledTextColor),
            colors.getColorForState(intArrayOf(-android.R.attr.state_enabled), colors.defaultColor))
    }
}
