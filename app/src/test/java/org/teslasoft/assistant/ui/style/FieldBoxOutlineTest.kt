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
 * view that holds it, on every layout in the app and at large font sizes.
 */
@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, application = Application::class, sdk = [36])
@ConscryptMode(ConscryptMode.Mode.OFF)
class FieldBoxOutlineTest {

    @Test fun noFieldBoxIsCutOffByItsRow() {
        val problems = ArrayList<String>()
        var boxesChecked = 0
        for (scale in listOf(1f, 1.3f, 2f)) {
            val activity = Robolectric.buildActivity(Activity::class.java).setup().get()
            val configuration = Configuration(activity.resources.configuration).apply { fontScale = scale }
            val context = android.view.ContextThemeWrapper(activity.createConfigurationContext(configuration), R.style.UI_Material)
            context.theme.applyStyle(R.style.ThemeOverlay_Phosphor_Violet, true)
            val boxState = context.getDrawable(R.drawable.bg_field_box)!!.constantState
            for (field in R.layout::class.java.fields) {
                val root = try {
                    LayoutInflater.from(context).inflate(field.getInt(null), FrameLayout(context), false)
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
                        val id = runCatching { view.resources.getResourceEntryName(view.id) }.getOrDefault("(no id)")
                        problems += "${field.name} $id at font scale $scale: box ${view.top}..${view.bottom} in a row 0..${parent.height}"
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
