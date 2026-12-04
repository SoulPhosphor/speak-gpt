package org.teslasoft.assistant.ui.style

import android.app.Application
import android.view.ContextThemeWrapper
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import android.util.TypedValue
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
        val aliases = JSONObject()
        for (catalog in catalogs()) {
            val entries = catalog.optJSONObject("palette_aliases") ?: continue
            for (role in entries.keys()) aliases.put(role, entries.getString(role))
        }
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
    private fun catalogs(): List<JSONObject> = listOf(
        "runtime-color-extraction", "runtime-size-extraction",
        "runtime-state-extraction", "runtime-geometry-extraction", "runtime-extra-extraction"
    ).map { name ->
        val file = listOf(File(".github/appearance/$name.json"), File("../.github/appearance/$name.json"))
            .first { it.exists() }
        JSONObject(file.readText())
    }

    @Test fun everyRuntimeNumberKeepsItsOriginalValueAndUnit() {
        val context = context()
        val resources = context.resources
        val resourcePackage = resources.getResourcePackageName(R.attr.appTextColor)
        for (catalog in catalogs()) {
            val dimensions = catalog.optJSONObject("dimensions") ?: JSONObject()
            for (name in dimensions.keys()) {
                val encoded = dimensions.getString(name)
                val amount = encoded.dropLast(2).toFloat()
                val unit = when (encoded.takeLast(2)) {
                    "dp" -> TypedValue.COMPLEX_UNIT_DIP
                    "sp" -> TypedValue.COMPLEX_UNIT_SP
                    "px" -> TypedValue.COMPLEX_UNIT_PX
                    else -> error("Unknown dimension unit: $encoded")
                }
                val id = resources.getIdentifier(name, "dimen", resourcePackage)
                assertNotEquals("Missing dimension $name", 0, id)
                val expected = TypedValue.applyDimension(unit, amount, resources.displayMetrics)
                assertEquals(name, expected, UiAppearance.dimension(resources, id), 0f)
                assertEquals(name, expected.toInt(), UiAppearance.pixels(resources, id))
                assertEquals(name, amount, UiAppearance.logicalDimension(resources, id), 0f)
            }
            val numeric = catalog.optJSONObject("numeric_attributes") ?: JSONObject()
            for (name in numeric.keys()) {
                val definition = numeric.getJSONObject(name)
                val role = resources.getIdentifier(name, "attr", resourcePackage)
                assertNotEquals("Missing numeric role $name", 0, role)
                if (definition.getString("kind") == "float") {
                    assertEquals(name, definition.getString("value").toFloat(),
                        UiAppearance.opacity(context, role), 0f)
                } else {
                    assertEquals(name, definition.getString("value").toInt(),
                        UiAppearance.integer(context, role))
                }
            }
        }
        assertEquals(android.graphics.Color.WHITE, UiAppearance.color(context, R.attr.appCropGuideColor))
        assertEquals(android.graphics.Color.BLACK, UiAppearance.imageExportMatte(context.resources))
        assertEquals(android.graphics.Color.TRANSPARENT, UiAppearance.color(context, R.attr.appTransparentColor))
        assertEquals(0x99000000.toInt(), UiAppearance.color(context, R.attr.appCropScrimColor))
        assertNull("The drawer retains its existing null typeface",
            UiAppearance.font(context, R.attr.appDrawerFontFamily))
    }

    @Test fun changingScreenThemeCannotRecolorAnExportedPhoto() {
        for (overlay in listOf(R.style.ThemeOverlay_AppearanceTest_First, R.style.ThemeOverlay_AppearanceTest_Second)) {
            val changed = context().apply { theme.applyStyle(overlay, true) }
            assertEquals(android.graphics.Color.BLACK, UiAppearance.imageExportMatte(changed.resources))
        }
    }

}
