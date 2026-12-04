package org.teslasoft.assistant.ui.style

import android.content.Intent
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.Animatable
import android.view.ContextThemeWrapper
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ProgressBar
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.teslasoft.assistant.R
import java.io.File

/**
 * Render the same catalog on the emulator with the original APK and the changed
 * APK. These are layout-inflation screenshots, not claims of runtime screen
 * navigation or coverage of controls constructed by screen code.
 */
@RunWith(AndroidJUnit4::class)
class AppearanceSnapshotsInstrumentedTest {
    @Test fun renderConvertedLayouts() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = instrumentation.targetContext
        val names = instrumentation.context.assets.open("appearance/layouts.txt")
            .bufferedReader().use { it.readLines().filter(String::isNotBlank) }
        assertTrue("The screenshot catalog must not be empty", names.isNotEmpty())
        val output = File(context.getExternalFilesDir(null), "appearance-snapshots").apply {
            deleteRecursively()
            mkdirs()
        }
        val errors = mutableListOf<String>()
        val rows = mutableListOf<String>()
        val intent = Intent(context, AppearanceSnapshotActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        ActivityScenario.launch<AppearanceSnapshotActivity>(intent).use { scenario ->
            for (scale in listOf(1f, 1.5f)) {
                for (name in names) {
                    try {
                        scenario.onActivity { activity ->
                            val configuration = Configuration(activity.resources.configuration).apply {
                                fontScale = scale
                            }
                            val themed = ContextThemeWrapper(
                                activity.createConfigurationContext(configuration), R.style.UI_Material
                            )
                            themed.theme.applyStyle(R.style.ThemeOverlay_Phosphor_Base, true)
                            val resource = themed.resources.getIdentifier(name, "layout", context.packageName)
                            check(resource != 0) { "Missing layout $name" }
                            val host = FrameLayout(themed)
                            // A real parent also supports layouts whose root is <merge>.
                            LayoutInflater.from(themed).inflate(resource, host, true)
                            activity.setContentView(host)
                            freezeTransientDrawing(host)
                            val density = themed.resources.displayMetrics.density
                            val width = (360 * density).toInt()
                            val height = (800 * density).toInt()
                            host.measure(
                                View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
                                View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY)
                            )
                            host.layout(0, 0, width, height)
                            val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
                            bitmap.eraseColor(android.graphics.Color.TRANSPARENT)
                            host.draw(Canvas(bitmap))
                            val filename = "$name-font-$scale.png"
                            File(output, filename).outputStream().use { stream ->
                                check(bitmap.compress(Bitmap.CompressFormat.PNG, 100, stream))
                            }
                            bitmap.recycle()
                            rows += "$filename\t$width\t$height"
                        }
                    } catch (failure: Throwable) {
                        errors += "$name\t$scale\t${failure.stackTraceToString()}"
                    }
                }
            }
        }
        File(output, "catalog.tsv").writeText(rows.joinToString("\n", postfix = "\n"))
        File(output, "errors.txt").writeText(errors.joinToString("\n"))
        assertTrue("Layouts failed to render: ${errors.joinToString("\n")}", errors.isEmpty())
        assertTrue("Every layout and font scale must be rendered", rows.size == names.size * 2)
    }

    private fun freezeTransientDrawing(view: View) {
        if (view is EditText) view.isCursorVisible = false
        if (view is ProgressBar) (view.indeterminateDrawable as? Animatable)?.stop()
        if (view is ViewGroup) {
            for (index in 0 until view.childCount) freezeTransientDrawing(view.getChildAt(index))
        }
    }
}
