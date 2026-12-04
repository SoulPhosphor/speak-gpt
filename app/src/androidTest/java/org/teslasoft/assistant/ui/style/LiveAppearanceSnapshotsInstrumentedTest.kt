package org.teslasoft.assistant.ui.style

import android.app.Activity
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.Animatable
import android.os.SystemClock
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.ProgressBar
import android.widget.TextView
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.UiDevice
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/** Render real activity windows after their ordinary bindings have completed. */
@RunWith(AndroidJUnit4::class)
class LiveAppearanceSnapshotsInstrumentedTest {
    @Test fun renderEveryConvertedActivityWithFixedData() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = instrumentation.targetContext
        val device = UiDevice.getInstance(instrumentation)
        val output = File(context.getExternalFilesDir(null), "appearance-snapshots").apply { mkdirs() }
        val catalog = instrumentation.context.assets.open("appearance/activities.json")
            .bufferedReader().use { JSONObject(it.readText()) }.getJSONArray("activities")
        assertTrue("The live screen catalog must not be empty", catalog.length() > 0)
        AppearanceScreenFixtures.seed(context)
        val results = mutableListOf<String>()
        val failures = mutableListOf<String>()
        var rendered = 0
        try {
            for (scale in listOf(1f, 1.5f)) {
                device.executeShellCommand("settings put system font_scale $scale")
                instrumentation.waitForIdleSync()
                for (index in 0 until catalog.length()) {
                    val item = catalog.getJSONObject(index)
                    val id = item.getString("id")
                    val className = item.getString("className")
                    File(output, "live-current.txt").writeText("$id\t$scale\n")
                    try {
                        val intent = Intent().setClassName(context.packageName, className)
                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        val extras = item.getJSONObject("extras")
                        for (key in extras.keys()) {
                            when (val value = extras.get(key)) {
                                is Boolean -> intent.putExtra(key, value)
                                is Int -> intent.putExtra(key, value)
                                else -> intent.putExtra(key, value.toString())
                            }
                        }
                        AppearanceScreenFixtures.prepareIntent(id, intent)
                        ActivityScenario.launch<Activity>(intent).use { scenario ->
                            // Let normal database/image bindings and opening motion finish.
                            // No production timing or animation behavior is changed.
                            SystemClock.sleep(2000)
                            instrumentation.waitForIdleSync()
                            scenario.onActivity { activity ->
                                assertEquals("$id font scale", scale,
                                    activity.resources.configuration.fontScale, 0.01f)
                                check(!activity.isFinishing) { "$id finished before it could be captured" }
                                AppearanceScreenFixtures.bind(id, activity)
                            }
                            awaitStableWindow(scenario)
                            scenario.onActivity { activity ->
                                capture(activity.window.decorView, File(output, "live-$id-font-$scale.png"))
                            }
                            rendered++
                            results += "$id\t$scale\tpassed"
                            if (id == "ChooseProviderActivity") {
                                scenario.onActivity { activity ->
                                    val scroll = AppearanceScreenFixtures.providerScroll(activity)
                                    scroll.scrollTo(scroll.getChildAt(0).width, 0)
                                }
                                instrumentation.waitForIdleSync()
                                scenario.onActivity { activity ->
                                    capture(activity.window.decorView,
                                        File(output, "live-$id-chart-right-font-$scale.png"))
                                }
                            }
                        }
                    } catch (failure: Throwable) {
                        failures += "$id\t$scale\t${failure.stackTraceToString()}"
                        results += "$id\t$scale\tfailed"
                    } finally {
                        File(output, "live-catalog.tsv").writeText(results.joinToString("\n", postfix = "\n"))
                        File(output, "live-errors.txt").writeText(failures.joinToString("\n"))
                    }
                }
            }
        } finally {
            device.executeShellCommand("settings put system font_scale 1.0")
        }
        assertTrue("Live activity captures failed:\n${failures.joinToString("\n")}", failures.isEmpty())
        assertEquals("Every listed activity and text scale must be captured",
            catalog.length() * 2, rendered)
    }

    private fun awaitStableWindow(scenario: ActivityScenario<Activity>) {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val deadline = SystemClock.uptimeMillis() + 15_000
        var prior: String? = null
        var unchangedSince = SystemClock.uptimeMillis()
        while (SystemClock.uptimeMillis() < deadline) {
            var current = ""
            scenario.onActivity { activity ->
                check(!activity.isFinishing) { "The requested activity closed while loading" }
                current = signature(activity.window.decorView)
            }
            val now = SystemClock.uptimeMillis()
            if (current == prior) {
                if (now - unchangedSince >= 750) return
            } else {
                prior = current
                unchangedSince = now
            }
            SystemClock.sleep(100)
            instrumentation.waitForIdleSync()
        }
        error("The live window did not settle before its capture deadline")
    }

    private fun signature(view: View): String = buildString {
        append(view.javaClass.name).append(':').append(view.id).append(':')
        append(view.visibility).append(':').append(view.left).append(',').append(view.top)
        append(',').append(view.width).append(',').append(view.height).append(':').append(view.alpha)
        if (view is TextView) append(':').append(view.text)
        if (view is ViewGroup) for (index in 0 until view.childCount) {
            append('{').append(signature(view.getChildAt(index))).append('}')
        }
    }

    private fun capture(view: View, file: File) {
        check(view.width > 0 && view.height > 0) { "The activity has no measured window" }
        freezeTransientDrawing(view)
        val bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        bitmap.eraseColor(android.graphics.Color.TRANSPARENT)
        view.draw(Canvas(bitmap))
        file.outputStream().use { check(bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)) }
        bitmap.recycle()
    }

    private fun freezeTransientDrawing(view: View) {
        if (view is EditText) view.isCursorVisible = false
        if (view is ProgressBar) (view.indeterminateDrawable as? Animatable)?.stop()
        if (view is ViewGroup) for (index in 0 until view.childCount) {
            freezeTransientDrawing(view.getChildAt(index))
        }
    }
}
