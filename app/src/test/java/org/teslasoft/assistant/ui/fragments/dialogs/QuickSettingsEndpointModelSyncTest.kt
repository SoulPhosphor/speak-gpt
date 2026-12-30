package org.teslasoft.assistant.ui.fragments.dialogs

import org.teslasoft.assistant.testing.readChatSource

import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Test

/** Guards the endpoint editor result contract used by the active chat. */
class QuickSettingsEndpointModelSyncTest {
    @Test
    fun endpointEditsPreserveTheModelAndOnlyConfirmedPickerSelectionsChangeIt() {
        val source = source(
            "src/main/java/org/teslasoft/assistant/ui/fragments/dialogs/" +
                "QuickSettingsBottomSheetDialogFragment.kt"
        )

        val saved = source.substringAfter("val apiEndpointId = data?.getStringExtra")
            .substringBefore("/** Return from the Choose Provider")
        assertTrue(saved.contains("refreshEndpointControls()"))
        assertTrue(!saved.contains("setModel("))
        assertTrue(!saved.contains("applyFavoriteParametersForCurrentModel("))

        val switch = source.substringAfter("private fun setupApiEndpointDropdown")
            .substringBefore("private fun refreshEndpointControls")
        assertTrue(switch.contains("newChatEndpointPicker(chatId, endpoint.id)"))
        assertTrue(!switch.contains("setApiEndpointId("))
        assertTrue(!switch.contains("setModel("))

        val selection = source.substringAfter("private fun applyPickerSelection")
            .substringBefore("private val providerModeOrder")
        assertTrue(selection.contains("prefs.setApiEndpointId(endpointId)"))
        assertTrue(selection.contains("prefs.setModel(model)"))
        assertTrue(selection.contains("textModel?.text = model"))
        assertTrue(selection.contains("updateListener?.onUpdate()"))
    }

    /** The chat screen's half of the same flow. Quick Settings writes the new
     *  values to storage and then calls back; the screen caches them and builds
     *  every request from the cached copy, so the callback has to re-read them.
     *  The rebuild callback finishes the screen, which must not abandon the
     *  provisional conversation the replacement screen is about to open. */
    @Test
    fun theChatScreenRereadsItsModelAndNeverAbandonsTheChatItIsHandingOver() {
        val source = source(
            "src/main/java/org/teslasoft/assistant/ui/activities/ChatActivity.kt"
        )
        val listener = source.substringAfter("private fun openSummoningCircle() {")
            .substringBefore("private fun renameChatTitle(")

        val onUpdate = listener.substringAfter("override fun onUpdate() {")
            .substringBefore("override fun onForceUpdate() {")
        assertTrue(onUpdate.contains("loadModel()"))

        val onForceUpdate = listener.substringAfter("override fun onForceUpdate() {")
        assertTrue(onForceUpdate.contains("recreatingForSettings = true"))
        assertTrue(onForceUpdate.contains("putExtra(\"pendingConversation\", pendingConversation)"))
        assertTrue(
            onForceUpdate.indexOf("recreatingForSettings = true") <
                onForceUpdate.indexOf("finishActivity()")
        )
    }

    @Test
    fun settingsReplacementRestoresTheComposerAfterItsViewsAreBound() {
        val source = source("src/main/java/org/teslasoft/assistant/ui/activities/ChatActivity.kt")
        val handoff = source.substringAfter("override fun onForceUpdate() {")
            .substringBefore("finishActivity()")
        assertTrue(handoff.contains("composer.saveHierarchyState(hierarchy)"))
        assertTrue(handoff.contains("replacement.putExtra(EXTRA_QUICK_SETTINGS_COMPOSER_TOKEN, token)"))
        assertTrue(handoff.indexOf("composer.saveHierarchyState") < handoff.indexOf("startActivity(replacement)"))
        val initialize = source.substringAfter("private fun initializeChatUi(")
            .substringBefore("override fun dispatchTouchEvent(")
        val restore = "composerSurface?.restoreHierarchyState(state.hierarchy)"
        assertTrue(initialize.contains(restore))
        assertTrue(initialize.indexOf("initSettings(prepared.historyResult)") < initialize.indexOf(restore))
    }

    private fun source(relative: String): String {
        val candidates = listOf(File(relative), File("app/$relative"), File("../$relative"))
        return candidates.firstOrNull { it.exists() }?.readChatSource()
            ?: throw AssertionError("$relative not found from " + File(".").absolutePath)
    }
}
