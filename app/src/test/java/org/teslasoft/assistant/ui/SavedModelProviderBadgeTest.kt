package org.teslasoft.assistant.ui

import android.app.Application
import android.view.View
import android.widget.FrameLayout
import android.widget.ImageButton
import android.widget.LinearLayout
import androidx.fragment.app.FragmentActivity
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.ConscryptMode
import org.teslasoft.assistant.R
import org.teslasoft.assistant.preferences.Preferences
import org.teslasoft.assistant.preferences.dto.FavoriteModelObject
import org.teslasoft.assistant.preferences.models.ModelIdentity
import org.teslasoft.assistant.providers.ProviderRoutingRecovery
import org.teslasoft.assistant.reasoning.EndpointReasoningCapabilityIndex
import org.teslasoft.assistant.reasoning.ReasoningCapability
import org.teslasoft.assistant.reasoning.ReasoningProviderPath
import org.teslasoft.assistant.ui.adapters.SavedModelPickerAdapter

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [28])
@ConscryptMode(ConscryptMode.Mode.OFF)
class SavedModelProviderBadgeTest {
    @Test fun aRecycledFavoritesRowShowsWarningTriangleBeforeModelAndOpensProviderList() {
        val owner = Robolectric.buildActivity(FragmentActivity::class.java)
        val activity = owner.get()
        activity.setTheme(R.style.UI_Material)
        activity.theme.applyStyle(R.style.ThemeOverlay_Phosphor_Violet, true)
        owner.setup()
        try {
            val identity = ModelIdentity("profile", "model")
            var settingsOpened = 0
            val adapter = SavedModelPickerAdapter(activity, "", identity, emptySet(),
                { _, _ -> }, { _, _, _ -> }, { settingsOpened++ }, { _, _ -> }, { _ -> }, { _, _ -> })
            val available = setOf("valid")
            fun row(provider: String, mode: String = FavoriteModelObject.ROUTING_ONLY): SavedModelPickerAdapter.Row {
                val settings = FavoriteModelObject("model", "profile", mode, provider)
                return SavedModelPickerAdapter.Row(settings, "Profile", provider, true,
                    EndpointReasoningCapabilityIndex(emptyMap(), ReasoningProviderPath.OPENROUTER),
                    true, false, defaultProviderUnavailable = ProviderRoutingRecovery.unavailableDefault(settings, available))
            }
            adapter.submit(listOf(row("gone")), "", SavedModelPickerAdapter.Source.FAVORITES)
            val view = adapter.getView(0, null, FrameLayout(activity))
            val warning = view.findViewById<ImageButton>(R.id.model_picker_provider_warning)
            val card = view.findViewById<LinearLayout>(R.id.model_picker_card)
            val modelName = view.findViewById<View>(R.id.model_picker_model_name)
            assertEquals(View.VISIBLE, warning.visibility)
            assertSame(card, warning.parent)
            assertTrue(card.indexOfChild(warning) < card.indexOfChild(modelName.parent as View))
            warning.performClick()
            assertEquals(1, settingsOpened)
            for (valid in listOf(row("valid"), row("gone", FavoriteModelObject.ROUTING_AUTOMATIC))) {
                adapter.submit(listOf(valid), "", SavedModelPickerAdapter.Source.FAVORITES)
                assertSame(view, adapter.getView(0, view, FrameLayout(activity)))
                assertEquals(View.GONE, warning.visibility)
            }
        } finally { owner.pause().stop().destroy() }
    }

    @Test fun thinkingModelIndicatorToggleControlsLightbulbVisibility() {
        val owner = Robolectric.buildActivity(FragmentActivity::class.java)
        val activity = owner.get()
        activity.setTheme(R.style.UI_Material)
        activity.theme.applyStyle(R.style.ThemeOverlay_Phosphor_Violet, true)
        owner.setup()
        try {
            val prefs = Preferences.getPreferences(activity, "")
            val identity = ModelIdentity("profile", "think-model")
            val adapter = SavedModelPickerAdapter(activity, "", identity, emptySet(),
                { _, _ -> }, { _, _, _ -> }, { _ -> }, { _, _ -> }, { _ -> }, { _, _ -> })
            val settings = FavoriteModelObject("think-model", "profile")
            val cap = ReasoningCapability(
                support = org.teslasoft.assistant.reasoning.ReasoningSupport.KNOWN,
                effortConfigurable = true,
                supportedEfforts = listOf(
                    org.teslasoft.assistant.reasoning.ReasoningEffort.LOW,
                    org.teslasoft.assistant.reasoning.ReasoningEffort.HIGH
                ),
                canDisableReasoning = true
            )
            val row = SavedModelPickerAdapter.Row(
                settings, "Profile", "Any", true,
                EndpointReasoningCapabilityIndex(
                    mapOf("think-model" to cap),
                    ReasoningProviderPath.OPENROUTER
                ),
                saved = true, pinned = false, advertisesReasoning = true
            )
            adapter.submit(listOf(row), "", SavedModelPickerAdapter.Source.FAVORITES)

            prefs.setThinkingModelIndicatorEnabled(true)
            val onView = adapter.getView(0, null, FrameLayout(activity))
            assertEquals(View.VISIBLE, onView.findViewById<View>(R.id.btn_reasoning_settings).visibility)

            prefs.setThinkingModelIndicatorEnabled(false)
            val offView = adapter.getView(0, onView, FrameLayout(activity))
            assertEquals(View.GONE, offView.findViewById<View>(R.id.btn_reasoning_settings).visibility)
            assertEquals(View.GONE, offView.findViewById<View>(R.id.model_picker_reasoning_indicator).visibility)
        } finally { owner.pause().stop().destroy() }
    }
}
