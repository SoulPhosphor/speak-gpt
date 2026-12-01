package org.teslasoft.assistant.ui.chat.setup

import android.app.Activity
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.RadioGroup
import android.widget.TextView
import androidx.core.os.bundleOf
import androidx.core.view.isVisible
import androidx.activity.result.contract.ActivityResultContracts
import com.google.gson.Gson
import androidx.fragment.app.DialogFragment
import com.google.android.material.materialswitch.MaterialSwitch
import org.teslasoft.assistant.R
import org.teslasoft.assistant.conversation.setup.ExperimentalSetup
import org.teslasoft.assistant.conversation.setup.ExperimentalSetupCodec
import org.teslasoft.assistant.preferences.Preferences
import org.teslasoft.assistant.preferences.ApiEndpointPreferences
import org.teslasoft.assistant.preferences.FavoriteModelsPreferences
import org.teslasoft.assistant.preferences.dto.FavoriteModelObject
import org.teslasoft.assistant.ui.activities.ChooseProviderActivity
import org.teslasoft.assistant.ui.fragments.dialogs.FavoriteRoutingActions
import org.teslasoft.assistant.ui.fragments.dialogs.AdvancedModelSelectorDialogFragment
import org.teslasoft.assistant.ui.util.ScreenChrome

/** No public launch until the Stage 4 release gate opens. Back discards this setup draft. */
class ExperimentalSetupDialogFragment : DialogFragment() {
    private lateinit var preferences: Preferences
    private var draft = ExperimentalSetup()
    private var unreadable = false
    private var routingModelId: String? = null
    private val routingLauncher = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        val id = routingModelId
        routingModelId = null
        val model = draft.models.firstOrNull { it.id == id }
        val data = result.data
        if (result.resultCode == Activity.RESULT_OK && model != null && data != null) {
            val settings = ParallelPickerRouting.result(data, model.settings())
            val edited = model.copy(modelId = settings.modelId, settingsJson = Gson().toJson(settings))
            if (draft.models.any { it.id != id && it.identity == edited.identity }) {
                error(getString(R.string.experimental_setup_selection_required))
            } else {
                updateModel(id!!, settings)
            }
        }
    }
    private val chatId get() = requireArguments().getString(CHAT_ID).orEmpty()

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        setStyle(STYLE_NORMAL, R.style.UI_Material)
        preferences = Preferences.getPreferences(requireContext(), chatId)
        routingModelId = state?.getString(ROUTING_MODEL)
        val restored = state?.getString(DRAFT)
        val saved = if (restored != null) runCatching {
            ExperimentalSetupCodec.decode(restored).copy(mode = ExperimentalSetup.Mode.valueOf(requireNotNull(state).getString(MODE)!!))
        }.getOrNull() else preferences.readExperimentalSetup()
        unreadable = state?.getBoolean(UNREADABLE) ?: (saved == null)
        draft = (saved ?: ExperimentalSetup()).let { it.withModels(it.models) }
        childFragmentManager.setFragmentResultListener(
            AdvancedModelSelectorDialogFragment.PARALLEL_SELECTION_RESULT, this
        ) { _, result ->
            val models = ExperimentalSetupCodec.decode(result.getString(AdvancedModelSelectorDialogFragment.PARALLEL_MODELS)!!).models
            draft = draft.withModels(models)
            render()
        }
    }

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, state: Bundle?): View =
        inflater.inflate(R.layout.fragment_experimental_setup, container, false)

    override fun onStart() {
        super.onStart()
        dialog?.window?.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
    }

    override fun onViewCreated(view: View, state: Bundle?) {
        super.onViewCreated(view, state)
        ScreenChrome.fitSystemBarsAndKeyboard(view, view.findViewById(R.id.action_bar),
            view.findViewById(R.id.experimental_setup_scroll))
        view.findViewById<View>(R.id.btn_back).setOnClickListener { dismiss() }
        view.findViewById<View>(R.id.experimental_setup_save).setOnClickListener { save() }
        val modes = view.findViewById<RadioGroup>(R.id.experimental_setup_modes)
        modes.check(when (draft.mode) {
            ExperimentalSetup.Mode.OFF -> R.id.experimental_setup_off
            ExperimentalSetup.Mode.SINGLE -> R.id.experimental_setup_single
            ExperimentalSetup.Mode.PARALLEL -> R.id.experimental_setup_parallel
        })
        modes.setOnCheckedChangeListener { _, id ->
            draft = draft.copy(mode = when (id) {
                R.id.experimental_setup_parallel -> ExperimentalSetup.Mode.PARALLEL
                R.id.experimental_setup_single -> ExperimentalSetup.Mode.SINGLE
                else -> ExperimentalSetup.Mode.OFF
            })
            render()
        }
        view.findViewById<MaterialSwitch>(R.id.experimental_last_message_only).apply {
            isChecked = draft.lastMessageOnly
            setOnCheckedChangeListener { _, enabled -> draft = draft.copy(lastMessageOnly = enabled) }
        }
        view.findViewById<MaterialSwitch>(R.id.parallel_allow_image_generation).apply {
            isChecked = draft.allowImages
            setOnCheckedChangeListener { _, enabled -> draft = draft.copy(allowImages = enabled) }
        }
        view.findViewById<View>(R.id.experimental_choose_models).setOnClickListener { chooseModels() }
        render()
    }

    private fun render() {
        val root = view ?: return
        root.findViewById<View>(R.id.experimental_last_message_row).isVisible = draft.enabled
        root.findViewById<View>(R.id.experimental_parallel_controls).isVisible = draft.mode == ExperimentalSetup.Mode.PARALLEL
        root.findViewById<View>(R.id.experimental_image_policy).isVisible = draft.enabled
        root.findViewById<View>(R.id.experimental_setup_save).isEnabled = !unreadable
        val group = root.findViewById<LinearLayout>(R.id.experimental_primary_models)
        group.removeAllViews()
        draft.models.forEach { model ->
            val row = layoutInflater.inflate(R.layout.view_experimental_primary_model, group, false)
            ExperimentalModelBlock.bind(row, model, model.id == draft.primaryId,
                chooseModels = ::chooseModels,
                makePrimary = { draft = draft.makePrimary(model.id); render() },
                remove = { draft = draft.withoutModel(model.id); render() },
                update = { updateModel(model.id, it) },
                editRouting = { mode ->
                    FavoriteRoutingActions.buildRoutingIntent(requireContext(),
                        ApiEndpointPreferences.getApiEndpointPreferences(requireContext()),
                        FavoriteModelsPreferences.getPreferences(requireContext()),
                        model.modelId, model.endpointId, routingTypeOverride = mode)?.let { intent ->
                        val initial = model.settings().apply { if (mode != null) routingType = mode }
                        ParallelPickerRouting.prepare(intent, initial)
                        routingModelId = model.id
                        routingLauncher.launch(intent)
                    }
                })
            group.addView(row)
        }
        error(if (unreadable) getString(R.string.experimental_setup_invalid) else null)
    }

    private fun chooseModels() {
        AdvancedModelSelectorDialogFragment.newParallelModelPicker(chatId,
            ExperimentalSetupCodec.encode(draft.copy(mode = ExperimentalSetup.Mode.OFF)))
            .show(childFragmentManager, "parallel-models")
    }

    private fun updateModel(id: String, settings: FavoriteModelObject) {
        draft = draft.copy(models = draft.models.map { model ->
            if (model.id != id) model else model.copy(modelId = settings.modelId, settingsJson = Gson().toJson(settings))
        })
        render()
    }

    private fun save() {
        if (unreadable) return
        if (draft.mode == ExperimentalSetup.Mode.PARALLEL && preferences.getHandsFreeMode()) {
            error(getString(R.string.experimental_setup_hands_free)); return
        }
        if (runCatching { draft.validate() }.isFailure) {
            error(getString(R.string.experimental_setup_selection_required)); return
        }
        if (draft.mode == ExperimentalSetup.Mode.PARALLEL) {
            val unavailable = SetupModelResolver.unavailable(requireContext(), draft)
            if (unavailable.isNotEmpty()) {
                error(getString(R.string.experimental_setup_unavailable,
                    unavailable.joinToString { "${it.modelId} (${it.endpointLabel})" })); return
            }
        }
        if (!preferences.saveExperimentalSetup(draft)) {
            error(getString(R.string.message_save_failed)); return
        }
        parentFragmentManager.setFragmentResult(RESULT, Bundle.EMPTY)
        dismiss()
    }

    private fun error(message: String?) {
        view?.findViewById<TextView>(R.id.experimental_setup_error)?.apply {
            text = message
            isVisible = message != null
        }
    }

    override fun onSaveInstanceState(state: Bundle) {
        super.onSaveInstanceState(state)
        state.putString(DRAFT, ExperimentalSetupCodec.encode(draft.copy(mode = ExperimentalSetup.Mode.OFF)))
        state.putString(MODE, draft.mode.name)
        state.putBoolean(UNREADABLE, unreadable)
        state.putString(ROUTING_MODEL, routingModelId)
    }

    companion object {
        const val RESULT = "experimentalSetupSaved"
        private const val CHAT_ID = "chatId"
        private const val DRAFT = "draft"
        private const val MODE = "mode"
        private const val UNREADABLE = "unreadable"
        private const val ROUTING_MODEL = "routingModel"
        fun newInstance(chatId: String) = ExperimentalSetupDialogFragment().apply {
            arguments = bundleOf(CHAT_ID to chatId)
        }
    }
}
