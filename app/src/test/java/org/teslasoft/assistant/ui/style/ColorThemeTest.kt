package org.teslasoft.assistant.ui.style

import android.app.Application
import android.view.ContextThemeWrapper
import android.view.LayoutInflater
import android.view.View
import android.widget.FrameLayout
import androidx.core.graphics.ColorUtils
import com.google.android.material.color.MaterialColors
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.ConscryptMode
import org.teslasoft.assistant.R
import org.teslasoft.assistant.theme.PaletteChoice
import org.teslasoft.assistant.theme.PaletteEdge
import org.teslasoft.assistant.theme.Palettes

@RunWith(RobolectricTestRunner::class)
@ConscryptMode(ConscryptMode.Mode.OFF)
@Config(manifest = Config.NONE, application = Application::class, sdk = [35])
class ColorThemeTest {
    private val base get() = ContextThemeWrapper(RuntimeEnvironment.getApplication(), R.style.UI_Material)

    @Test fun catalogRoundTripsAndRetiredKeysReturnToRhubarbDark() {
        for (key in listOf("base", "violet", "", "rhubarb:invalid", "unknown:light")) {
            assertEquals("rhubarb:dark", Palettes.resolve(key).key)
        }
        for (preset in Palettes.all) for (light in listOf(false, true)) {
            val choice = PaletteChoice(preset, light)
            assertEquals(choice, Palettes.resolve(choice.key))
            val ctx = preset.preview(base, light)
            fun color(role: Int) = MaterialColors.getColor(ctx, role, "Palette")
            val icon = color(R.attr.appDisabledIconColor)
            assertTrue(choice.key, ColorUtils.calculateContrast(icon, color(R.attr.appDisabledBackgroundColor)) >= 3.0)
            for (res in listOf(R.drawable.ic_pin_action, R.drawable.ic_pin_action_active,
                R.drawable.ic_unpin_action, R.drawable.ic_unpin_action_active,
                R.drawable.ic_delete_action, R.drawable.ic_delete_action_active)) {
                assertNotNull(ctx.getDrawable(res))
            }
            assertEquals(3, ctx.resources.getIntArray(preset.dots).size)
            for ((text, fill) in listOf(
                R.attr.appSelectedTextColor to R.attr.appSelectedBackgroundColor,
                R.attr.appInverseTitleTextColor to R.attr.appSelectedBackgroundColor,
                R.attr.appInverseSubtitleTextColor to R.attr.appSelectedBackgroundColor,
                R.attr.appTextColor to R.attr.appPageBackgroundColor,
                R.attr.appSubtleTextColor to R.attr.appInputBackgroundColor,
                R.attr.appAssistantMessageTextColor to R.attr.appAssistantMessageBackgroundColor,
                R.attr.appUserMessageTextColor to R.attr.appUserMessageBackgroundColor,
                com.google.android.material.R.attr.colorOnPrimary to R.attr.appButtonBackgroundColor
            )) {
                assertTrue(choice.key, ColorUtils.calculateContrast(color(text), color(fill)) >= 4.5)
            }
        }
    }

    @Test fun recycledCardsLoseOnlyTheGlowAndCalmKeepsTheDashes() {
        for (key in listOf("poppy:light", "rhubarb:dark")) {
            val choice = Palettes.resolve(key)
            val ctx = choice.preset.preview(base, choice.light)
            val inflater = LayoutInflater.from(ctx)
            val parent = FrameLayout(ctx)
            for (layout in listOf(R.layout.activity_color_theme, R.layout.palette_demo,
                R.layout.palette_both, R.layout.palette_modes, R.layout.palette_apply)) {
                inflater.inflate(layout, parent, false)
            }
            val card = inflater.inflate(R.layout.view_saved_model, parent, false)
                .findViewById<View>(R.id.model_picker_card)
            val background = card.background
            card.isActivated = true
            PaletteEdge.markModel(card, true)
            assertEquals(key == "poppy:light", card.foreground != null)
            assertSame(background, card.background)
            assertTrue(card.isActivated)
            card.isActivated = false
            PaletteEdge.markModel(card, false)
            assertNull(card.foreground)
            assertSame(background, card.background)
        }
    }
}
