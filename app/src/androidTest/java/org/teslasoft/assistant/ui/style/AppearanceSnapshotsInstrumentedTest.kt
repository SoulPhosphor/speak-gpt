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
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.ListView
import android.view.inspector.WindowInspector
import androidx.test.uiautomator.UiDevice
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.progressindicator.CircularProgressIndicator
import com.google.android.material.progressindicator.LinearProgressIndicator
import com.google.android.material.textfield.TextInputEditText
import com.google.android.material.textfield.TextInputLayout
import org.teslasoft.assistant.ui.views.FramingView
import org.teslasoft.assistant.ui.views.RotationDialView
import org.teslasoft.assistant.ui.chat.ConversationModeSelector
import org.teslasoft.assistant.conversation.ConversationMode
import org.teslasoft.assistant.ui.widgets.ParameterSectionHeader
import org.teslasoft.assistant.ui.widgets.AppDropdown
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


    /**
     * Exercise actual programmatic controls as well as inflated layouts. These
     * fixtures deliberately use production constructors and state methods.
     */
    @Test fun renderProgrammaticComponents() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = instrumentation.targetContext
        val output = File(context.getExternalFilesDir(null), "appearance-snapshots").apply { mkdirs() }
        val cases = listOf("dial-zero", "dial-left", "dial-right", "crop-plain", "crop-rotated",
            "parameter-title", "mode-chat", "mode-playground", "field-normal", "field-error",
            "field-disabled", "progress-circular", "progress-linear")
        val intent = Intent(context, AppearanceSnapshotActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        var count = 0
        ActivityScenario.launch<AppearanceSnapshotActivity>(intent).use { scenario ->
            for (scale in listOf(1f, 1.5f)) {
                for (name in cases) {
                    scenario.onActivity { activity ->
                        val themed = runtimeContext(activity, scale)
                        val host = FrameLayout(themed)
                        val child: View = when {
                            name.startsWith("dial-") -> RotationDialView(themed)
                            name.startsWith("crop-") -> FramingView(themed)
                            name == "parameter-title" -> ParameterSectionHeader(themed).apply {
                                setTitle("Temperature")
                                setInfo("Controls how varied the response can be.")
                            }
                            name.startsWith("mode-") -> ConversationModeSelector(themed)
                            name.startsWith("field-") -> TextInputLayout(themed).apply {
                                hint = "Shared Field"
                                addView(TextInputEditText(context).apply { setText("Preserved Appearance") })
                                if (name == "field-error") error = "Example Error"
                                if (name == "field-disabled") isEnabled = false
                            }
                            name == "progress-circular" -> CircularProgressIndicator(themed).apply {
                                isIndeterminate = false
                                setProgressCompat(37, false)
                            }
                            else -> LinearProgressIndicator(themed).apply {
                                isIndeterminate = false
                                setProgressCompat(37, false)
                            }
                        }
                        val density = themed.resources.displayMetrics.density
                        val childHeight = when {
                            name.startsWith("crop-") -> 600
                            name.startsWith("dial-") -> 120
                            else -> 100
                        }
                        host.addView(child, FrameLayout.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT, (childHeight * density).toInt()
                        ))
                        activity.setContentView(host)
                        val width = (360 * density).toInt()
                        val height = (800 * density).toInt()
                        host.measure(
                            View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
                            View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY)
                        )
                        host.layout(0, 0, width, height)
                        when (child) {
                            is RotationDialView -> child.setAngle(when (name) {
                                "dial-left" -> -33.5f
                                "dial-right" -> 14.5f
                                else -> 0f
                            })
                            is FramingView -> {
                                val pattern = Bitmap.createBitmap(128, 96, Bitmap.Config.ARGB_8888)
                                for (y in 0 until pattern.height) for (x in 0 until pattern.width) {
                                    pattern.setPixel(x, y, if ((x / 8 + y / 8) % 2 == 0)
                                        0xff81a1c1.toInt() else 0xffd08770.toInt())
                                }
                                child.setBitmap(pattern)
                                if (name == "crop-rotated") {
                                    child.rotate90()
                                    child.setFineAngle(17.5f)
                                }
                            }
                            is ConversationModeSelector -> child.setMode(
                                if (name == "mode-chat") ConversationMode.CHAT else ConversationMode.PLAYGROUND
                            )
                        }
                        if (child is FramingView) {
                            val exported = checkNotNull(child.getResultBitmap(64))
                            File(output, "runtime-$name-export-font-$scale.png").outputStream().use {
                                check(exported.compress(Bitmap.CompressFormat.PNG, 100, it))
                            }
                            exported.recycle()
                        }
                        writeRuntimeImage(host, output, "runtime-$name-font-$scale.png")
                        count++
                    }
                }
                for (centered in listOf(false, true)) {
                    var dialog: androidx.appcompat.app.AlertDialog? = null
                    scenario.onActivity { activity ->
                        val themed = runtimeContext(activity, scale)
                        val builder = if (centered) MaterialAlertDialogBuilder(themed, R.style.App_MaterialAlertDialog)
                            else MaterialAlertDialogBuilder(themed)
                        dialog = builder.setTitle("Appearance Check")
                            .setMessage("This dialog keeps its current font, colors, shape and spacing.")
                            .setNegativeButton("Cancel", null)
                            .setPositiveButton("Okay", null)
                            .show()
                    }
                    instrumentation.waitForIdleSync()
                    scenario.onActivity {
                        val current = requireNotNull(dialog)
                        writeRuntimeImage(requireNotNull(current.window).decorView, output,
                            "runtime-dialog-$centered-font-$scale.png")
                        current.dismiss()
                        count++
                    }
                }
                scenario.onActivity { activity ->
                    val themed = runtimeContext(activity, scale)
                    val host = FrameLayout(themed)
                    val anchor = LayoutInflater.from(themed)
                        .inflate(R.layout.view_dropdown_option, host, false) as TextView
                    anchor.text = "Selected Option"
                    host.addView(anchor, FrameLayout.LayoutParams(280, 80))
                    activity.setContentView(host)
                }
                instrumentation.waitForIdleSync()
                scenario.onActivity { activity ->
                    val host = activity.findViewById<ViewGroup>(android.R.id.content).getChildAt(0) as ViewGroup
                    val anchor = host.getChildAt(0) as TextView
                    AppDropdown.show(anchor, listOf("Selected Option", "Available Option", "Disabled Option"),
                        selectedIndex = 0, isOptionEnabled = { it != 2 }, onPick = {})
                }
                instrumentation.waitForIdleSync()
                scenario.onActivity {
                    val popup = WindowInspector.getGlobalWindowViews().lastOrNull(::containsList)
                    checkNotNull(popup) { "The production dropdown did not open" }
                    writeRuntimeImage(popup, output, "runtime-dropdown-font-$scale.png")
                    count++
                }
                UiDevice.getInstance(instrumentation).pressBack()
                instrumentation.waitForIdleSync()
            }
        }
        assertTrue("Every programmatic state must render", count == (cases.size + 3) * 2)
    }

    private fun runtimeContext(activity: android.app.Activity, scale: Float): ContextThemeWrapper =
        ContextThemeWrapper(activity, R.style.UI_Material).apply {
            applyOverrideConfiguration(Configuration(activity.resources.configuration).apply { fontScale = scale })
            theme.applyStyle(R.style.ThemeOverlay_Phosphor_Base, true)
        }

    private fun containsList(view: View): Boolean = view is ListView ||
        (view is ViewGroup && (0 until view.childCount).any { containsList(view.getChildAt(it)) })

    private fun writeRuntimeImage(view: View, output: File, filename: String) {
        check(view.width > 0 && view.height > 0) { "$filename has no measured bounds" }
        freezeTransientDrawing(view)
        val bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        bitmap.eraseColor(android.graphics.Color.TRANSPARENT)
        view.draw(Canvas(bitmap))
        File(output, filename).outputStream().use {
            check(bitmap.compress(Bitmap.CompressFormat.PNG, 100, it))
        }
        bitmap.recycle()
    }

    private fun freezeTransientDrawing(view: View) {
        if (view is EditText) view.isCursorVisible = false
        if (view is ProgressBar) (view.indeterminateDrawable as? Animatable)?.stop()
        if (view is ViewGroup) {
            for (index in 0 until view.childCount) freezeTransientDrawing(view.getChildAt(index))
        }
    }
}
