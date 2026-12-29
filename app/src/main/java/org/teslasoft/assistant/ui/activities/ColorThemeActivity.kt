package org.teslasoft.assistant.ui.activities

import android.content.Context
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.LayerDrawable
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.core.graphics.ColorUtils
import androidx.core.view.isVisible
import com.google.android.material.color.MaterialColors
import com.google.android.material.materialswitch.MaterialSwitch
import org.teslasoft.assistant.R
import org.teslasoft.assistant.preferences.GlobalPreferences
import org.teslasoft.assistant.theme.PaletteChoice
import org.teslasoft.assistant.theme.PaletteEdge
import org.teslasoft.assistant.theme.Palettes
import org.teslasoft.assistant.theme.Preset
import org.teslasoft.assistant.ui.util.ScreenChrome
import org.teslasoft.assistant.ui.widgets.SegmentedPill
import com.google.android.material.R.attr as MaterialAttr

class ColorThemeActivity : SettingsPageActivity() {
    private val applied by lazy { Palettes.current(this) }
    private lateinit var selected: Preset
    private var light = false
    private var both = true
    private var tab = 0
    private lateinit var list: LinearLayout
    private lateinit var scroll: ScrollView
    private val groups by lazy {
        Palettes.all.groupBy { if (PaletteEdge.vivid(it.preview(this, false))) 0 else 1 }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        org.teslasoft.assistant.theme.ThemeManager.getThemeManager().applyPalette(this)
        setContentView(R.layout.activity_color_theme)
        val header = findViewById<View>(R.id.action_bar)
        val back = findViewById<View>(R.id.btn_back)
        back.setOnClickListener { finish() }
        ScreenChrome.apply(this, header, back)
        ScreenChrome.fitSystemBars(findViewById(R.id.root), header, findViewById(R.id.palette_content))
        list = findViewById(R.id.palette_list)
        scroll = findViewById(R.id.palette_scroll)
        selected = Palettes.all.find { it.id == savedInstanceState?.getString("preset") } ?: applied.preset
        light = savedInstanceState?.getBoolean("light") ?: applied.light
        both = savedInstanceState?.getBoolean("both") ?: true
        tab = if (savedInstanceState?.getBoolean("custom") == true) 2
            else if (groups[0]?.contains(selected) == true) 0 else 1
        findViewById<SegmentedPill>(R.id.palette_tabs).bind(tab) { index ->
            tab = index
            groups[tab]?.let { if (selected !in it) selected = it.first() }
            scroll.scrollTo(0, 0)
            render()
        }
        render()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        outState.putString("preset", selected.id)
        outState.putBoolean("light", light)
        outState.putBoolean("both", both)
        outState.putBoolean("custom", tab == 2)
        super.onSaveInstanceState(outState)
    }

    private fun SegmentedPill.bind(index: Int, change: (Int) -> Unit) {
        select(getChildAt(index), false)
        for (i in 0 until childCount) {
            getChildAt(i).setOnClickListener {
                select(it, true)
                change(i)
            }
        }
    }

    private fun ViewGroup.add(layout: Int, ctx: Context = context): View =
        LayoutInflater.from(ctx).inflate(layout, this, false).also { addView(it) }

    private fun render() {
        list.removeAllViews()
        scroll.isVisible = tab != 2
        findViewById<View>(R.id.palette_soon).isVisible = tab == 2
        val choices = groups[tab] ?: return
        val accent = color(androidx.appcompat.R.attr.colorPrimary)
        val surface = color(MaterialAttr.colorSurfaceContainerHigh)
        val line = color(MaterialAttr.colorOutlineVariant)
        for (pair in choices.chunked(2)) {
            val row = list.add(R.layout.palette_row) as LinearLayout
            for (preset in pair) {
                val tile = row.add(R.layout.palette_tile) as TextView
                val chosen = preset == selected
                val fill = if (chosen) ColorUtils.blendARGB(color(MaterialAttr.colorSurface), accent, .24f) else surface
                tile.text = if (applied.preset == preset)
                    getString(R.string.color_theme_active, getString(preset.name)) else getString(preset.name)
                tile.isSelected = chosen
                tile.setTextColor(color(MaterialAttr.colorOnSurface))
                tile.background = box(fill, if (chosen) accent else line, R.dimen.button_corner_radius)
                tile.dots(preset, fill, R.dimen.palette_dot)
                tile.setOnClickListener { selected = preset; render() }
            }
            if (pair.size == 1) row.add(R.layout.palette_tile).visibility = View.INVISIBLE
        }
        val compare = list.add(R.layout.palette_both) as MaterialSwitch
        compare.isChecked = both
        compare.setOnCheckedChangeListener { _, checked -> both = checked; render() }
        val heading = list.add(R.layout.palette_row) as LinearLayout
        (heading.add(R.layout.palette_heading) as TextView).apply {
            setText(selected.name)
            dots(selected, color(MaterialAttr.colorSurface), R.dimen.palette_large_dot)
        }
        if (both) {
            preview(true)
            preview(false)
        } else {
            heading.applyButton(light)
            preview(light)
        }
    }

    private fun LinearLayout.applyButton(isLight: Boolean) {
        val choice = PaletteChoice(selected, isLight)
        val button = add(R.layout.palette_apply) as TextView
        button.isEnabled = choice != applied
        button.setText(if (button.isEnabled) R.string.color_theme_apply else R.string.color_theme_applied)
        button.setOnClickListener {
            light = isLight
            GlobalPreferences.getPreferences(applicationContext).setUiPalette(choice.key)
            recreate()
        }
    }

    private fun preview(isLight: Boolean) {
        val ctx = selected.preview(this, isLight)
        val card = list.add(R.layout.palette_card) as LinearLayout
        card.background = box(color(MaterialAttr.colorSurfaceContainerHigh), color(MaterialAttr.colorOutlineVariant))
        if (both) {
            val row = card.add(R.layout.palette_row) as LinearLayout
            (row.add(R.layout.palette_heading) as TextView).setText(
                if (isLight) R.string.color_theme_light_mode else R.string.color_theme_dark_mode)
            row.applyButton(isLight)
        } else {
            (card.add(R.layout.palette_modes) as SegmentedPill).bind(if (light) 0 else 1) {
                light = it == 0
                render()
            }
        }
        val demo = card.add(R.layout.palette_demo, ctx)
        demo.background = box(ctx.color(MaterialAttr.colorSurface), ctx.color(MaterialAttr.colorOutlineVariant))
        demo.clipToOutline = true
        for (id in intArrayOf(R.id.palette_reply, R.id.palette_mine, R.id.palette_message)) {
            val sample = demo.findViewById<View>(id)
            sample.background = PaletteEdge.decorate(ctx, requireNotNull(sample.background), id == R.id.palette_message)
        }
        val accent = ctx.color(androidx.appcompat.R.attr.colorPrimary)
        val onAccent = ctx.color(MaterialAttr.colorOnPrimary)
        val surface = ctx.color(MaterialAttr.colorSurfaceContainerHigh)
        val line = ctx.color(MaterialAttr.colorOutlineVariant)
        for (id in intArrayOf(R.id.palette_chosen, R.id.palette_save)) {
            demo.findViewById<TextView>(id).apply {
                background = box(accent, accent)
                setTextColor(onAccent)
            }
        }
        demo.findViewById<View>(R.id.palette_other).background = box(surface, line)
        demo.findViewById<TextView>(R.id.palette_cancel).apply {
            background = box(Color.TRANSPARENT, accent)
            setTextColor(accent)
        }
        val names = resources.getStringArray(R.array.color_theme_names)
        val descriptions = resources.getStringArray(R.array.color_theme_details)
        val values = intArrayOf(ctx.color(MaterialAttr.colorSurface), surface,
            ctx.color(R.attr.appUserMessageBackgroundColor), ctx.color(R.attr.appAssistantMessageBackgroundColor),
            accent, onAccent, ctx.color(MaterialAttr.colorOnSurface), ctx.color(MaterialAttr.colorOnSurfaceVariant), line)
        values.forEachIndexed { i, value ->
            val row = card.add(R.layout.palette_swatch)
            row.findViewById<View>(R.id.palette_swatch).background =
                box(value, color(MaterialAttr.colorOutlineVariant), R.dimen.button_corner_radius)
            row.findViewById<TextView>(R.id.palette_name).text = names[i]
            row.findViewById<TextView>(R.id.palette_detail).text = descriptions[i]
            row.findViewById<TextView>(R.id.palette_hex).text = "#%06X".format(value and 0xffffff)
        }
    }

    private fun Context.color(attr: Int) = MaterialColors.getColor(this, attr, "Color Theme")

    private fun box(fill: Int, line: Int, radius: Int = R.dimen.palette_round) = GradientDrawable().apply {
        cornerRadius = resources.getDimension(radius)
        setColor(fill)
        setStroke(resources.getDimensionPixelSize(R.dimen.palette_line), line)
    }

    private fun TextView.dots(preset: Preset, fill: Int, size: Int) {
        val diameter = resources.getDimensionPixelSize(size)
        val offset = diameter * 2 / 3
        val dots = resources.getIntArray(preset.dots).map {
            box(it, fill).apply { shape = GradientDrawable.OVAL }
        }
        val stack = LayerDrawable(dots.toTypedArray())
        for (i in dots.indices) stack.setLayerInset(i, i * offset, 0, (dots.lastIndex - i) * offset, 0)
        stack.setBounds(0, 0, diameter + offset * dots.lastIndex, diameter)
        setCompoundDrawablesRelative(stack, null, null, null)
    }
}
