package org.teslasoft.assistant.ui.style

import android.app.Application
import android.view.ContextThemeWrapper
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.ConscryptMode
import org.teslasoft.assistant.R
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, application = Application::class, sdk = [28, 36])
@ConscryptMode(ConscryptMode.Mode.OFF)
class RuntimeAppearanceTest {
    private fun context(): ContextThemeWrapper =
        ContextThemeWrapper(RuntimeEnvironment.getApplication(), R.style.UI_Material).apply {
            theme.applyStyle(R.style.ThemeOverlay_Phosphor_Base, true)
        }

    @Test fun everyExtractedRuntimeColorKeepsItsOriginalDefault() {
        val context = context()
        val catalog = listOf(
            File(".github/appearance/runtime-color-extraction.json"),
            File("../.github/appearance/runtime-color-extraction.json")
        ).first { it.exists() }
        val aliases = JSONObject(catalog.readText()).getJSONObject("palette_aliases")
        val roles = aliases.keys()
        val resourcePackage = context.resources.getResourcePackageName(R.attr.appTextColor)
        while (roles.hasNext()) {
            val role = roles.next()
            val original = aliases.getString(role).removePrefix("@color/")
            val attribute = context.resources.getIdentifier(role, "attr", resourcePackage)
            val color = context.resources.getIdentifier(original, "color", resourcePackage)
            assertNotEquals("Missing appearance role $role", 0, attribute)
            assertNotEquals("Missing original color $original", 0, color)
            assertEquals(role, context.getColor(color), UiAppearance.color(context, attribute))
            val expected = context.getColorStateList(color)
            val actual = UiAppearance.colors(context, attribute)
            assertEquals(role, expected.defaultColor, actual.defaultColor)
            assertEquals(role, expected.isStateful, actual.isStateful)
            assertEquals(role, expected.getColorForState(intArrayOf(-android.R.attr.state_enabled), 0),
                actual.getColorForState(intArrayOf(-android.R.attr.state_enabled), 0))
        }
    }

    @Test fun runtimeStatesFollowTheCurrentContextTheme() {
        val first = context().apply { theme.applyStyle(R.style.ThemeOverlay_AppearanceTest_First, true) }
        val second = context().apply { theme.applyStyle(R.style.ThemeOverlay_AppearanceTest_Second, true) }
        for (role in listOf(R.attr.appAccentForegroundColor, R.attr.appSelectedTileTitleColor,
            R.attr.appLogErrorHighlightColor)) {
            assertNotEquals(UiAppearance.color(first, role), UiAppearance.color(second, role))
            assertEquals(UiAppearance.color(first, role), UiAppearance.colors(first, role).defaultColor)
            assertEquals(UiAppearance.color(second, role), UiAppearance.colors(second, role).defaultColor)
        }
    }
}
