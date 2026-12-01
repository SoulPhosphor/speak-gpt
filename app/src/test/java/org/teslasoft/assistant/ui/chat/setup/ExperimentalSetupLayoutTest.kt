/*
 * Copyright (c) 2023-2026 Dmytro Ostapenko. All rights reserved.
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 */

package org.teslasoft.assistant.ui.chat.setup

import android.app.Activity
import android.app.Application
import android.view.LayoutInflater
import android.view.ViewGroup
import android.widget.FrameLayout
import com.google.android.material.button.MaterialButton
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertFalse
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.ConscryptMode
import org.teslasoft.assistant.preferences.dto.FavoriteModelObject
import org.teslasoft.assistant.reasoning.ReasoningCapability
import org.teslasoft.assistant.reasoning.ReasoningSupport
import org.teslasoft.assistant.reasoning.ReasoningEffort
import org.teslasoft.assistant.R

@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, application = Application::class, sdk = [28, 36])
// Layout-only test: it does not use TLS and must not initialize the device-only
// security provider.
@ConscryptMode(ConscryptMode.Mode.OFF)
class ExperimentalSetupLayoutTest {
    @Test fun theThinkingValueAndRowAreInteractiveWithoutMutatingTheSavedSettings() {
        val activity = Robolectric.buildActivity(androidx.fragment.app.FragmentActivity::class.java).get()
        activity.setTheme(R.style.UI_Material)
        activity.theme.applyStyle(R.style.ThemeOverlay_Phosphor_Violet, true)
        val row = LayoutInflater.from(activity).inflate(R.layout.view_experimental_primary_model, FrameLayout(activity), false)
        val settings = FavoriteModelObject("fixture", "profile")
        val capability = ReasoningCapability(ReasoningSupport.KNOWN, effortConfigurable = true,
            supportedEfforts = listOf(ReasoningEffort.LOW, ReasoningEffort.HIGH))
        ExperimentalModelBlock.bindThinking(row, settings, capability) { }
        val value = row.findViewById<android.widget.TextView>(R.id.text_reasoning_effort)
        // Both are independent clickable views; a missing value listener consumes the visible dropdown's tap.
        org.junit.Assert.assertTrue(value.hasOnClickListeners())
        org.junit.Assert.assertTrue(row.findViewById<android.view.View>(R.id.row_reasoning).hasOnClickListeners())
        assertEquals(FavoriteModelObject.REASONING_AUTO, settings.reasoningEffort)
    }

    @Test
    fun theSetupScreenOpensAndSelectModelsIsSizedToItsLabel() {
        val activity = Robolectric.buildActivity(Activity::class.java).setup().get()
        activity.setTheme(R.style.UI_Material)
        activity.theme.applyStyle(R.style.ThemeOverlay_Phosphor_Violet, true)
        val parent = FrameLayout(activity)

        // The screen as the setup dialog inflates it; a child without a width
        // throws here, as it did on the device when Set Up was tapped.
        val screen = LayoutInflater.from(activity)
            .inflate(R.layout.fragment_experimental_setup, parent, false)

        val selectModels = screen.findViewById<MaterialButton>(R.id.experimental_choose_models)
        assertNotNull(selectModels)
        assertEquals(ViewGroup.LayoutParams.WRAP_CONTENT, selectModels.layoutParams.width)
        val model = LayoutInflater.from(activity).inflate(R.layout.view_experimental_primary_model, parent, false)
        assertNotNull(model.findViewById<android.view.View>(R.id.btn_select_model))
        assertNotNull(model.findViewById<android.view.View>(R.id.provider_mode_tile))
        assertNotNull(model.findViewById<android.view.View>(R.id.row_reasoning))
        assertNull(model.findViewById<android.view.View>(R.id.row_api_endpoint))
        assertEquals("Remove", model.findViewById<android.widget.TextView>(R.id.experimental_model_remove).text.toString())
        assertNotNull(model.findViewById<com.google.android.material.materialswitch.MaterialSwitch>(R.id.experimental_model_primary))
        assertFalse(screen.findViewById<com.google.android.material.materialswitch.MaterialSwitch>(R.id.parallel_allow_image_generation).isChecked)

    }
}
