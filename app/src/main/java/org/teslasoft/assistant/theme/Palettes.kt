package org.teslasoft.assistant.theme

import android.content.Context
import android.view.ContextThemeWrapper
import org.teslasoft.assistant.R
import org.teslasoft.assistant.preferences.GlobalPreferences

internal data class Preset(val id: String, val name: Int, val dots: Int, val light: Int, val dark: Int) {
    fun preview(context: Context, isLight: Boolean) =
        ContextThemeWrapper(context, if (isLight) light else dark)
}

internal data class PaletteChoice(val preset: Preset, val light: Boolean) {
    val key get() = preset.id + if (light) ":light" else ":dark"
    val style get() = if (light) preset.light else preset.dark
}

internal object Palettes {
    val all = listOf(
        Preset("lantern", R.string.palette_lantern, R.array.palette_lantern_dots,
            R.style.Palette_Lantern_Light, R.style.Palette_Lantern_Dark),
        Preset("prism", R.string.palette_prism, R.array.palette_prism_dots,
            R.style.Palette_Prism_Light, R.style.Palette_Prism_Dark),
        Preset("carnival", R.string.palette_carnival, R.array.palette_carnival_dots,
            R.style.Palette_Carnival_Light, R.style.Palette_Carnival_Dark),
        Preset("velvet", R.string.palette_velvet, R.array.palette_velvet_dots,
            R.style.Palette_Velvet_Light, R.style.Palette_Velvet_Dark),
        Preset("comet", R.string.palette_comet, R.array.palette_comet_dots,
            R.style.Palette_Comet_Light, R.style.Palette_Comet_Dark),
        Preset("poppy", R.string.palette_poppy, R.array.palette_poppy_dots,
            R.style.Palette_Poppy_Light, R.style.Palette_Poppy_Dark),
        Preset("copper", R.string.palette_copper, R.array.palette_copper_dots,
            R.style.Palette_Copper_Light, R.style.Palette_Copper_Dark),
        Preset("juniper", R.string.palette_juniper, R.array.palette_juniper_dots,
            R.style.Palette_Juniper_Light, R.style.Palette_Juniper_Dark),
        Preset("iris", R.string.palette_iris, R.array.palette_iris_dots,
            R.style.Palette_Iris_Light, R.style.Palette_Iris_Dark),
        Preset("cobalt", R.string.palette_cobalt, R.array.palette_cobalt_dots,
            R.style.Palette_Cobalt_Light, R.style.Palette_Cobalt_Dark),
        Preset("rhubarb", R.string.palette_rhubarb, R.array.palette_rhubarb_dots,
            R.style.Palette_Rhubarb_Light, R.style.Palette_Rhubarb_Dark),
        Preset("saffron", R.string.palette_saffron, R.array.palette_saffron_dots,
            R.style.Palette_Saffron_Light, R.style.Palette_Saffron_Dark),
    )

    private val fallback = PaletteChoice(all.single { it.id == "rhubarb" }, false)

    fun resolve(key: String): PaletteChoice {
        val preset = all.find { it.id == key.substringBefore(':') } ?: return fallback
        return when (key.substringAfter(':', "")) {
            "light" -> PaletteChoice(preset, true)
            "dark" -> PaletteChoice(preset, false)
            else -> fallback
        }
    }

    fun current(context: Context) =
        resolve(GlobalPreferences.getPreferences(context.applicationContext).getUiPalette())
}
