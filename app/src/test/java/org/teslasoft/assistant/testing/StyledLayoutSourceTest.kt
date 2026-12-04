package org.teslasoft.assistant.testing

import java.io.File
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class StyledLayoutSourceTest {
    @get:Rule val temporary = TemporaryFolder()

    @Test fun liftedAttributesKeepTheirActualValuesAndComponentFamily() {
        val root = temporary.newFolder()
        val values = File(root, "res/values").apply { mkdirs() }
        val layouts = File(root, "res/layout").apply { mkdirs() }
        File(values, "themes.xml").writeText("""
            <resources>
              <style name="Widget.App.Preserved.Button.Example" parent="AppButton.Primary.Inline">
                <item name="android:layout_width">@dimen/preserved_button_width</item>
                <item name="android:layout_marginTop">8dp</item>
              </style>
            </resources>
        """.trimIndent())
        val dimensions = File(values, "dimens.xml")
        dimensions.writeText("<resources><dimen name=\"preserved_button_width\">32dp</dimen></resources>")
        val layout = File(layouts, "example.xml")
        layout.writeText("""
            <LinearLayout xmlns:android="http://schemas.android.com/apk/res/android">
              <Button android:id="@+id/save" style="@style/Widget.App.Preserved.Button.Example"
                android:layout_marginTop="9dp" />
              <Button android:id="@+id/cancel" />
            </LinearLayout>
        """.trimIndent())
        val expanded = layout.readStyledLayoutSource()
        assertTrue(expanded.contains("style=\"@style/AppButton.Primary.Inline\""))
        assertTrue(expanded.contains("android:layout_width=\"32dp\""))
        assertTrue(expanded.contains("android:layout_marginTop=\"9dp\""))
        assertFalse(expanded.contains("android:layout_marginTop=\"8dp\""))
        assertTrue(expanded.indexOf("@+id/save") < expanded.indexOf("@+id/cancel"))

        dimensions.writeText("<resources><dimen name=\"preserved_button_width\">33dp</dimen></resources>")
        val changed = layout.readStyledLayoutSource()
        assertTrue(changed.contains("android:layout_width=\"33dp\""))
        assertFalse(changed.contains("android:layout_width=\"32dp\""))
    }
}
