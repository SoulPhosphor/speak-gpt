package org.teslasoft.assistant.ui.chat.setup

import android.app.Activity
import com.google.android.material.dialog.MaterialAlertDialogBuilder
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
    private var picking = -1
    private lateinit var cards: SetupCards
    private var confirmedOff = false
    private var routingModelId: String? = null
    private val routingLauncher = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        val id = routingModelId
        routingModelId = null
        val model = draft.models.firstOrNull { it.id == id }
        val data = result.data
        if (result.resultCode == Activity.RESULT_OK && model != null && data != null) {
            val settings = ParallelPickerRouting.result(data, model.settings())
            val edited = runCatching {
                val updated = if (model.endpointId == settings.endpointId) {
                    model.copy(modelId = settings.modelId, settingsJson = Gson().toJson(settings))
                } else {
                    val profile = ApiEndpointPreferences.getApiEndpointPreferences(requireContext())
                        .getApiEndpoint(requireContext(), settings.endpointId)
                    SetupModelResolver.rebind(model, settings, profile)
                }
                updated.also { it.validate() }
            }.getOrElse {
                error(getString(R.string.experimental_setup_selection_required))
                return@registerForActivityResult
            }
            if (draft.models.any { it.id != model.id && it.identity == edited.identity }) {
                error(getString(R.string.parallel_already_used))
            } else {
                draft = draft.selectCard(model.id, edited)
                render()
            }
        }
    }
    private val chatId get() = requireArguments().getString(CHAT_ID).orEmpty()

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        setStyle(STYLE_NORMAL, R.style.UI_Material)
        preferences = Preferences.getPreferences(requireContext(), chatId)
        picking = state?.getInt(PICKING, -1) ?: -1
        confirmedOff = state?.getBoolean(CONFIRMED_OFF) ?: false
        routingModelId = state?.getString(ROUTING_MODEL)
        val restored = state?.getString(DRAFT)
        val saved = if (restored != null) runCatching {
            ExperimentalSetupCodec.decode(restored).copy(mode = ExperimentalSetup.Mode.valueOf(requireNotNull(state).getString(MODE)!!))
        }.getOrNull() else preferences.readExperimentalSetup()
        unreadable = state?.getBoolean(UNREADABLE) ?: (saved == null)
        draft = (saved ?: ExperimentalSetup()).let { it.withModels(it.models) }
        cards = SetupCards(draft, state?.getStringArrayList(CARDS))
        childFragmentManager.setFragmentResultListener(
            AdvancedModelSelectorDialogFragment.REPLACE_RESULT, this
        ) { _, result ->
            val models = ExperimentalSetupCodec.decode(result.getString(AdvancedModelSelectorDialogFragment.PARALLEL_MODELS)!!).models
            val target = picking
            picking = -1
            if (target !in 0 until cards.size) return@setFragmentResultListener
            val choice = models.singleOrNull() ?: return@setFragmentResultListener
            draft = runCatching { cards.select(draft, target, choice) }.getOrElse {
                error(getString(R.string.parallel_already_used))
                return@setFragmentResultListener
            }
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
        val enabled = view.findViewById<MaterialSwitch>(R.id.setup_enabled)
        enabled.isChecked = draft.enabled
        modes.check(if (draft.mode == ExperimentalSetup.Mode.PARALLEL || state?.getBoolean(PARALLEL_SELECTED) == true)
            R.id.experimental_setup_parallel else R.id.experimental_setup_single)
        fun updateMode() {
            val mode = when {
                !enabled.isChecked -> ExperimentalSetup.Mode.OFF
                modes.checkedRadioButtonId == R.id.experimental_setup_parallel -> ExperimentalSetup.Mode.PARALLEL
                else -> ExperimentalSetup.Mode.SINGLE
            }
            draft = draft.copy(mode = mode)
            if (draft.enabled) confirmedOff = false
            render()
        }
        enabled.setOnCheckedChangeListener { _, checked ->
            if (!checked && draft.enabled && draft.models.size > 1) {
                enabled.isChecked = true
                MaterialAlertDialogBuilder(requireContext(), R.style.App_MaterialAlertDialog)
                    .setTitle(R.string.setup_disable_title)
                    .setMessage(getString(R.string.setup_disable_body, draft.models.first().modelId))
                    .setNegativeButton(R.string.cancel, null)
                    .setPositiveButton(R.string.okay) { _, _ ->
                        confirmedOff = true
                        draft = draft.copy(mode = ExperimentalSetup.Mode.OFF)
                        enabled.isChecked = false
                    }.show()
            } else updateMode()
        }
        modes.setOnCheckedChangeListener { _, _ -> updateMode() }
        view.findViewById<MaterialSwitch>(R.id.experimental_last_message_only).apply {
            isChecked = draft.lastMessageOnly
            setOnCheckedChangeListener { _, enabled -> draft = draft.copy(lastMessageOnly = enabled) }
        }
        view.findViewById<MaterialSwitch>(R.id.parallel_allow_image_generation).apply {
            isChecked = draft.allowImages
            setOnCheckedChangeListener { _, enabled -> draft = draft.copy(allowImages = enabled) }
        }
        view.findViewById<View>(R.id.experimental_choose_models).setOnClickListener {
            cards.add()
            render()
            val container = view.findViewById<LinearLayout>(R.id.experimental_primary_models)
            container.getChildAt(container.childCount - 1)?.let { card ->
                card.post { card.requestRectangleOnScreen(android.graphics.Rect(0, 0, card.width, card.height)) }
            }
        }
        render()
    }

    private fun render() {
        val root = view ?: return
        root.findViewById<View>(R.id.setup_response_count).isVisible = draft.enabled
        root.findViewById<View>(R.id.experimental_setup_modes).isVisible = draft.enabled
        root.findViewById<View>(R.id.experimental_last_message_row).isVisible = draft.enabled
        root.findViewById<View>(R.id.experimental_parallel_controls).isVisible = draft.mode == ExperimentalSetup.Mode.PARALLEL
        root.findViewById<View>(R.id.experimental_image_policy).isVisible = draft.enabled
        root.findViewById<View>(R.id.experimental_setup_save).isEnabled = !unreadable
        val group = root.findViewById<LinearLayout>(R.id.experimental_primary_models)
        group.removeAllViews()
        root.findViewById<View>(R.id.experimental_choose_models).isVisible = cards.size < ExperimentalSetup.MAX_MODELS
        if (draft.mode == ExperimentalSetup.Mode.PARALLEL) repeat(cards.size) { index ->
            val row = layoutInflater.inflate(R.layout.view_experimental_primary_model, group, false)
            row.isSaveFromParentEnabled = false
            row.findViewById<TextView>(R.id.setup_card_title).text = getString(R.string.setup_model_number, index + 1)
            val model = draft.models.firstOrNull { it.id == cards.id(index) }
            val removeCard = { draft = cards.remove(draft, index); render() }
            group.addView(row)
            if (model == null) {
                row.findViewById<TextView>(R.id.text_model).setText(R.string.setup_choose_model)
                row.findViewById<View>(R.id.btn_select_model).setOnClickListener { chooseModel(index) }
                listOf(R.id.provider_mode_tile, R.id.provider_tile, R.id.row_reasoning, R.id.setup_primary_row)
                    .forEach { row.findViewById<View>(it).isVisible = false }
                row.findViewById<View>(R.id.experimental_model_remove).apply {
                    isVisible = cards.size > ExperimentalSetup.MIN_MODELS
                    setOnClickListener { removeCard() }
                }
                return@repeat
            }
            ExperimentalModelBlock.bind(row, model, model.id == draft.primaryId,
                chooseModels = { chooseModel(index) },
                makePrimary = { draft = draft.makePrimary(model.id); render() },
                remove = removeCard,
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
        }
        error(if (unreadable) getString(R.string.experimental_setup_invalid) else null)
    }

    private fun chooseModel(index: Int) {
        picking = index
        val id = cards.id(index)
        val chosen = draft.models.filter { it.id == id }
        AdvancedModelSelectorDialogFragment.newParallelModelPicker(chatId,
            ExperimentalSetupCodec.encode(ExperimentalSetup(models = chosen))).apply {
            requireArguments().putBoolean(AdvancedModelSelectorDialogFragment.REPLACE_RESULT, true)
        }.show(childFragmentManager, "parallel-models")
    }

    private fun updateModel(id: String, settings: FavoriteModelObject) {
        draft = draft.copy(models = draft.models.map { model ->
            if (model.id != id) model else model.copy(modelId = settings.modelId, settingsJson = Gson().toJson(settings))
        })
        render()
    }

    private fun save() {
        if (unreadable) return
        if (draft.mode == ExperimentalSetup.Mode.PARALLEL &&
            (draft.models.size < ExperimentalSetup.MIN_MODELS || draft.models.size < cards.size)) {
            val minimum = draft.models.size < ExperimentalSetup.MIN_MODELS
            MaterialAlertDialogBuilder(requireContext(), R.style.App_MaterialAlertDialog)
                .setTitle(if (minimum) R.string.setup_minimum_title else R.string.setup_response_count_heading)
                .setMessage(if (minimum) R.string.setup_minimum_body else R.string.setup_complete_card)
                .setPositiveButton(R.string.okay, null).show()
            return
        }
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
        val saved = if (confirmedOff && !draft.enabled && draft.models.size > 1) {
            val first = draft.models.first()
            if (SetupModelResolver.unavailable(requireContext(), draft.withModels(listOf(first))).isNotEmpty()) {
                error(getString(R.string.experimental_setup_unavailable, first.modelId))
                return
            }
            preferences.leaveExperimentalSetup(draft)
        } else preferences.saveExperimentalSetup(draft)
        if (!saved) {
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
        state.putBoolean(PARALLEL_SELECTED, view?.findViewById<RadioGroup>(R.id.experimental_setup_modes)
            ?.checkedRadioButtonId == R.id.experimental_setup_parallel)
        state.putInt(PICKING, picking)
        state.putStringArrayList(CARDS, cards.ids())
        state.putBoolean(CONFIRMED_OFF, confirmedOff)
    }

    companion object {
        const val RESULT = "experimentalSetupSaved"
        private const val CHAT_ID = "chatId"
        private const val DRAFT = "draft"
        private const val MODE = "mode"
        private const val UNREADABLE = "unreadable"
        private const val PARALLEL_SELECTED = "parallelSelected"
        private const val PICKING = "pickingId"
        private const val CARDS = "cards"
        private const val CONFIRMED_OFF = "confirmedOff"
        private const val ROUTING_MODEL = "routingModel"
        fun newInstance(chatId: String) = ExperimentalSetupDialogFragment().apply {
            arguments = bundleOf(CHAT_ID to chatId)
        }
    }
}
