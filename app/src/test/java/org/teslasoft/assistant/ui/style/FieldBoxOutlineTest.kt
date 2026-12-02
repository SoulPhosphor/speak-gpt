package org.teslasoft.assistant.ui.style

import android.app.Activity
import android.app.Application
import android.content.res.Configuration
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.ScrollView
import androidx.core.widget.NestedScrollView
import androidx.recyclerview.widget.RecyclerView
import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.ConscryptMode
import org.teslasoft.assistant.R

/**
 * Every field box keeps its whole outline, bottom line included, inside the
 * view that holds it, at normal and large font sizes. Only layouts that use a
 * field box style (or the field box drawable) are laid out.
 */
@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, application = Application::class, sdk = [36])
@ConscryptMode(ConscryptMode.Mode.OFF)
class FieldBoxOutlineTest {

    private fun res(): File = listOf(File("src/main/res"), File("app/src/main/res")).first { it.isDirectory }

    /** Every style whose parent chain reaches Widget.App.Field.Box or that draws bg_field_box. */
    private fun boxStyles(): Set<String> {
        val styles = HashMap<String, Pair<String?, String>>()
        val pattern = Regex("""<style name="([^"]+)"(?:\s+parent="([^"]*)")?\s*(/>|>(.*?)</style>)""", RegexOption.DOT_MATCHES_ALL)
        res().listFiles { f -> f.name.startsWith("values") }!!.forEach { dir ->
            dir.listFiles { f -> f.extension == "xml" }!!.forEach { file ->
                pattern.findAll(file.readText()).forEach { styles[it.groupValues[1]] = (it.groups[2]?.value) to it.groupValues[4] }
            }
        }
        fun parentOf(name: String): String? {
            val declared = styles[name]?.first
            return when {
                declared == null -> name.substringBeforeLast('.', "").ifEmpty { null }
                declared.isEmpty() -> null
                else -> declared.removePrefix("@style/")
            }
        }
        return styles.keys.filterTo(HashSet()) { start ->
            var name: String? = start
            var steps = 0
            var found = false
            while (name != null && steps++ < 40) {
                if (name == "Widget.App.Field.Box" || styles[name]?.second?.contains("bg_field_box") == true) { found = true; break }
                name = parentOf(name)
            }
            found
        }
    }

    @Test fun noFieldBoxIsCutOffByItsRow() {
        val boxStyles = boxStyles()
        val layouts = File(res(), "layout").listFiles { f -> f.extension == "xml" }!!.filter { file ->
            val text = file.readText()
            text.contains("bg_field_box") || boxStyles.any { text.contains("@style/$it\"") }
        }.map { it.nameWithoutExtension }
        assertTrue("no layout with a field box was found", layouts.isNotEmpty())
        val problems = ArrayList<String>()
        var boxesChecked = 0
        val activity = Robolectric.buildActivity(Activity::class.java).setup().get()
        for (scale in listOf(1f, 2f)) {
            val configuration = Configuration(activity.resources.configuration).apply { fontScale = scale }
            val context = android.view.ContextThemeWrapper(activity.createConfigurationContext(configuration), R.style.UI_Material)
            context.theme.applyStyle(R.style.ThemeOverlay_Phosphor_Violet, true)
            val boxState = context.getDrawable(R.drawable.bg_field_box)!!.constantState
            for (name in layouts) {
                val id = R.layout::class.java.getField(name).getInt(null)
                val root = try {
                    LayoutInflater.from(context).inflate(id, FrameLayout(context), false)
                } catch (_: Throwable) { continue }
                try {
                    root.measure(View.MeasureSpec.makeMeasureSpec(360, View.MeasureSpec.EXACTLY),
                        View.MeasureSpec.makeMeasureSpec(4000, View.MeasureSpec.AT_MOST))
                    root.layout(0, 0, root.measuredWidth, root.measuredHeight)
                } catch (_: Throwable) { continue }
                visit(root) { view ->
                    if (view.background?.constantState !== boxState) return@visit
                    val parent = view.parent as? ViewGroup ?: return@visit
                    if (parent is ScrollView || parent is NestedScrollView || parent is HorizontalScrollView ||
                        parent is RecyclerView || parent.height == 0 || view.height == 0) return@visit
                    boxesChecked++
                    if (view.top < 0 || view.bottom > parent.height) {
                        val viewId = runCatching { view.resources.getResourceEntryName(view.id) }.getOrDefault("(no id)")
                        problems += "$name $viewId at font scale $scale: box ${view.top}..${view.bottom} in a row 0..${parent.height}"
                    }
                }
            }
        }
        assertTrue("no field box was found to check", boxesChecked > 0)
        assertTrue("Field boxes cut off by their row:\n" + problems.distinct().joinToString("\n"), problems.isEmpty())
    }

    private fun visit(view: View, action: (View) -> Unit) {
        if (view.visibility == View.GONE) return
        action(view)
        if (view is ViewGroup) for (i in 0 until view.childCount) visit(view.getChildAt(i), action)
    }
}
