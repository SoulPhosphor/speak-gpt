package org.teslasoft.assistant.ui.conversationindex

import android.app.Activity
import android.view.View
import android.widget.EditText
import com.google.android.material.materialswitch.MaterialSwitch
import org.teslasoft.assistant.R
import org.teslasoft.assistant.preferences.Preferences
import org.teslasoft.assistant.preferences.memory.librarian.EmbeddingModelStorage
import org.teslasoft.assistant.conversation.index.ConversationIndexRuntime
import org.teslasoft.assistant.conversation.index.ConversationIndexSetting
import org.teslasoft.assistant.ui.util.NumberSettingField

/** RAG controls use the existing switch/number-row styles and validation. */
class ConversationRecallSettingsSection(private val activity: Activity, private val onChanged: () -> Unit = {}) {
    private val prefs = Preferences.getPreferences(activity, "")
    private val toggle = activity.findViewById<MaterialSwitch>(R.id.switch_conversation_recall)
    private val rows = listOf(R.id.row_recall_maximum_exchanges, R.id.row_recall_characters).map {
        activity.findViewById<View>(it)
    }

    init {
        toggle.isChecked = prefs.getConversationRecallEnabled()
        showLimits()
        toggle.setOnCheckedChangeListener { _, checked ->
            if (checked && EmbeddingModelStorage.activeModel(activity) == null) {
                toggle.isChecked = false
                ConversationIndexDialogs.showModelNeeded(activity)
            } else {
                prefs.setConversationRecallEnabled(checked)
                if (checked && !ConversationIndexSetting.isOn(activity))
                    ConversationIndexRuntime.turnOn(activity)
                showLimits()
                onChanged()
            }
        }
        NumberSettingField.bindRequired(activity.findViewById<EditText>(R.id.field_recall_maximum_exchanges),
            1..10, prefs::getConversationRecallMaximumExchanges, prefs::setConversationRecallMaximumExchanges)
        NumberSettingField.bindRequired(activity.findViewById<EditText>(R.id.field_recall_characters),
            1000..32000, prefs::getConversationRecallCharacters, prefs::setConversationRecallCharacters)
    }

    private fun showLimits() {
        rows.forEach { it.visibility = if (prefs.getConversationRecallEnabled()) View.VISIBLE else View.GONE }
    }
}
