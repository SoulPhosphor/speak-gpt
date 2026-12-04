package org.teslasoft.assistant.ui.style

import android.app.Activity
import android.os.Bundle
import org.teslasoft.assistant.R

/** Empty debug-only host; no screen behavior or production navigation is added. */
class AppearanceSnapshotActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        setTheme(R.style.UI_Material)
        super.onCreate(savedInstanceState)
        org.teslasoft.assistant.theme.ThemeManager.getThemeManager().applyPalette(this)
    }
}
