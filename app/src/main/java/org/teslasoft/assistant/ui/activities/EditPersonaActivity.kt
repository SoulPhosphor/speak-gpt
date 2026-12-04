/**************************************************************************
 * Copyright (c) 2023-2026 Dmytro Ostapenko. All rights reserved.
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *  http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 **************************************************************************/

package org.teslasoft.assistant.ui.activities

import org.teslasoft.assistant.ui.style.UiAppearance

import android.content.Context
import android.content.Intent
import android.content.res.ColorStateList
import android.content.res.Configuration
import android.graphics.Rect
import android.os.Build
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.WindowInsets
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.activity.addCallback
import androidx.activity.result.contract.ActivityResultContracts
import androidx.constraintlayout.widget.ConstraintLayout
import androidx.core.content.ContextCompat
import androidx.core.content.res.ResourcesCompat
import androidx.core.graphics.drawable.toDrawable
import androidx.core.widget.doAfterTextChanged
import com.google.android.material.button.MaterialButton
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.elevation.SurfaceColors
import com.google.android.material.textfield.TextInputEditText
import org.teslasoft.assistant.R
import org.teslasoft.assistant.preferences.ActivationPromptPreferences
import org.teslasoft.assistant.preferences.GlobalPreferences
import org.teslasoft.assistant.preferences.PersonaPreferences
import org.teslasoft.assistant.preferences.memory.MemoryStore
import org.teslasoft.assistant.preferences.Preferences
import org.teslasoft.assistant.preferences.dto.CompanionPromptVariant
import org.teslasoft.assistant.preferences.dto.PersonaObject
import org.teslasoft.assistant.preferences.lorebook.LoreBookStore
import org.teslasoft.assistant.preferences.profileimages.ProfileImageStore
import org.teslasoft.assistant.theme.ThemeManager
import org.teslasoft.assistant.ui.chat.ChatNameStyle
import org.teslasoft.assistant.ui.util.ChatSignatureSection
import org.teslasoft.assistant.ui.util.DiscardChangesDialog
import org.teslasoft.assistant.ui.util.PromptVariantEditor
import org.teslasoft.assistant.ui.util.SaveIconFlash
import org.teslasoft.assistant.ui.widgets.AppDropdown
import org.teslasoft.assistant.util.ProfileImageBinder

/**
 * Full-screen Companion editor (owner ruling, July 19 2026 - replaces the old
 * EditPersonaDialogFragment pop-up). Uses the shared house header
 * (Widget.App.ActionBar) titled "Edit Companion" / "Companion Creation". The
 * companion picture is a shaped, tappable preview: tapping it opens the Profile
 * Images gallery in companion-assignment mode and the chosen hash is held until
 * Save; there is no Change/Remove button (owner: every gallery already holds
 * all images, so changing is just picking a different one).
 *
 * Existing companions persist their editable fields in place when Save is
 * tapped, so save confirmation no longer navigates away. New companion creation
 * and delete still return results to [PersonasListActivity], preserving the
 * caller-owned creation/selection/deletion behaviour.
 */
class EditPersonaActivity : SettingsPageActivity() {

    companion object {
        const val EXTRA_LABEL = "label"
        const val EXTRA_PROMPT = "prompt"
        const val EXTRA_PROMPT_VARIANTS = "promptVariants"
        const val EXTRA_ACTIVATION_ID = "activationPromptId"
        const val EXTRA_CORE_LOREBOOK = "coreLoreBookId"
        const val EXTRA_ADDITIONAL_LOREBOOKS = "additionalLoreBookIds"
        const val EXTRA_LAST_USED_LOREBOOKS = "lastUsedLoreBookIds"
        const val EXTRA_AVATAR_REF = "avatarRef"
        const val EXTRA_POSITION = "position"
        const val EXTRA_ID = "id"

        const val EXTRA_RESULT_ACTION = "result_action"
        const val ACTION_SAVE = "save"
        const val ACTION_DELETE = "delete"
        const val EXTRA_RESULT_ID = "result_id"

        private const val STATE_AVATAR_REF = "state_avatar_ref"
        private const val STATE_PROMPT_VARIANTS = "state_prompt_variants"
        private const val STATE_ACTIVE_TAB = "state_active_tab"
        private const val STATE_SAVED_PROMPT_VARIANTS = "state_saved_prompt_variants"
        private const val STATE_ACTIVATION_ID = "state_activation_id"
        private const val STATE_CORE_LOREBOOK = "state_core_lorebook"
        private const val STATE_ADDITIONAL_LOREBOOKS = "state_additional_lorebooks"
        private const val STATE_INITIAL_SNAPSHOT = "state_initial_snapshot"
        private const val STATE_ORIGINAL_LABEL = "state_original_label"
        private const val STATE_LAST_USED_LOREBOOKS = "state_last_used_lorebooks"

        fun createIntent(context: Context, persona: PersonaObject, position: Int): Intent {
            return Intent(context, EditPersonaActivity::class.java)
                .putExtra(EXTRA_ID, persona.id)
                .putExtra(EXTRA_LABEL, persona.label)
                .putExtra(EXTRA_PROMPT, persona.prompt)
                .putExtra(EXTRA_PROMPT_VARIANTS, CompanionPromptVariant.toJson(persona.promptVariants))
                .putExtra(EXTRA_ACTIVATION_ID, persona.activationPromptId)
                .putExtra(EXTRA_CORE_LOREBOOK, persona.coreLoreBookId)
                .putExtra(EXTRA_ADDITIONAL_LOREBOOKS, persona.additionalLoreBookIds)
                .putExtra(EXTRA_LAST_USED_LOREBOOKS, persona.lastUsedLoreBookIds)
                .putExtra(EXTRA_AVATAR_REF, persona.avatarRef)
                .putExtra(EXTRA_POSITION, position)
        }

        fun readResultPersona(data: Intent): PersonaObject {
            val personaId = data.getStringExtra(EXTRA_ID) ?: ""
            val variantsJson = data.getStringExtra(EXTRA_PROMPT_VARIANTS) ?: ""
            val variants = if (variantsJson.isNotBlank()) {
                ArrayList(CompanionPromptVariant.fromJson(variantsJson))
            } else {
                ArrayList(CompanionPromptVariant.migrateFromSinglePrompt(data.getStringExtra(EXTRA_PROMPT) ?: "", personaId))
            }
            return PersonaObject(
                label = data.getStringExtra(EXTRA_LABEL) ?: "",
                prompt = CompanionPromptVariant.defaultPrompt(variants),
                promptVariants = variants,
                activationPromptId = data.getStringExtra(EXTRA_ACTIVATION_ID) ?: "",
                coreLoreBookId = data.getStringExtra(EXTRA_CORE_LOREBOOK) ?: "",
                additionalLoreBookIds = data.getStringExtra(EXTRA_ADDITIONAL_LOREBOOKS) ?: "",
                lastUsedLoreBookIds = data.getStringExtra(EXTRA_LAST_USED_LOREBOOKS) ?: "",
                avatarRef = data.getStringExtra(EXTRA_AVATAR_REF) ?: "",
                id = data.getStringExtra(EXTRA_ID) ?: ""
            )
        }
    }

    private var actionBar: ConstraintLayout? = null
    private var btnBack: ImageButton? = null
    private var activityTitle: TextView? = null
    private var fieldLabelError: TextView? = null
    private var fieldPromptError: TextView? = null
    private var fieldLabel: TextInputEditText? = null
    private var fieldActivationPrompt: TextView? = null
    private var fieldCoreLoreBook: TextView? = null
    private var btnEditActivationPrompt: ImageButton? = null
    private var btnOpenCoreLoreBook: ImageButton? = null
    private var signature: ChatSignatureSection? = null
    private var additionalLoreBooksList: LinearLayout? = null
    private var btnAddLoreBooks: MaterialButton? = null
    private var imgPersonaAvatar: ImageView? = null
    private var btnSave: ImageButton? = null
    private var btnDelete: ImageButton? = null
    private var promptEditor: PromptVariantEditor? = null

    private var position: Int = -1
    private var personaId: String = ""
    private var originalLabel: String = ""
    private var lastUsedLoreBookIds: String = ""

    private var ready = false
    private var initialSnapshot: String = ""

    private var selectedActivationPromptId: String = ""
    private var selectedCoreLoreBookId: String = ""
    private var additionalLoreBookIds: ArrayList<String> = arrayListOf()
    private var selectedAvatarRef: String = ""

    // Registered as an activity field so a pending gallery result survives
    // recreation (owner-approved lifecycle safety carried over from Phase 7).
    private val pickPictureLauncher = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode == RESULT_OK) {
            val hash = result.data?.getStringExtra(ProfileImagesActivity.EXTRA_RESULT_ASSIGNED_HASH)
            if (!hash.isNullOrEmpty()) {
                selectedAvatarRef = hash
                persistImageOnlyIfExisting(hash)
                updateAvatarUi()
            }
        }
    }

    // The activation editor returns its own save/delete result. Applying that
    // result never saves the companion's pending fields or selected links.
    private val editActivationPromptLauncher = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode != RESULT_OK) return@registerForActivityResult
        val data = result.data ?: return@registerForActivityResult
        val prompts = ActivationPromptPreferences.getActivationPromptPreferences(this)
        when (data.getStringExtra(EditActivationPromptActivity.EXTRA_RESULT_ACTION)) {
            EditActivationPromptActivity.ACTION_SAVE -> {
                prompts.setActivationPrompt(EditActivationPromptActivity.readResultActivationPrompt(data))
            }
            EditActivationPromptActivity.ACTION_DELETE -> {
                val id = data.getStringExtra(EditActivationPromptActivity.EXTRA_RESULT_ID)
                if (!id.isNullOrEmpty()) {
                    prompts.deleteActivationPrompt(id)
                    if (selectedActivationPromptId == id) selectedActivationPromptId = ""
                }
            }
        }
        refreshActivationPrompt()
    }

    /**
     * Existing companion (has a stable id): the image tap IS the save — persist
     * only the avatar immediately, by its stable id, through the narrow
     * [PersonaPreferences.setPersonaAvatarRef] which writes ONLY the avatar_ref
     * key. This never commits the unsaved name/prompt/activation/lorebook edits
     * still in the editor, and backing out (which discards those edits) cannot
     * undo the picture. A brand-new companion (blank id) keeps the pick in
     * draft — it is written when the companion is first created, so cancelling
     * creation leaves no record.
     */
    private fun persistImageOnlyIfExisting(hash: String) {
        if (personaId.isEmpty()) return
        PersonaPreferences.getPersonaPreferences(this).setPersonaAvatarRef(personaId, hash)
    }

    private val pickLoreBooksLauncher = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode == RESULT_OK) {
            val ids = result.data?.getStringArrayListExtra(LoreBooksListActivity.EXTRA_SELECTED_IDS)
            if (ids != null) {
                additionalLoreBookIds = ArrayList(ids.distinct())
                renderAdditionalLoreBooks()
            }
        }
        updateCoreLoreBookLabel()
        renderAdditionalLoreBooks()
    }

    @Suppress("DEPRECATION")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        ThemeManager.getThemeManager().applyPalette(this)
        setContentView(R.layout.activity_edit_persona)

        actionBar = findViewById(R.id.action_bar)
        btnBack = findViewById(R.id.btn_back)
        activityTitle = findViewById(R.id.activity_title)
        fieldLabelError = findViewById(R.id.text_field_label_error)
        fieldPromptError = findViewById(R.id.text_field_prompt_error)
        fieldLabel = findViewById(R.id.field_label)
        fieldActivationPrompt = findViewById(R.id.field_activation_prompt)
        fieldCoreLoreBook = findViewById(R.id.field_core_lorebook)
        btnEditActivationPrompt = findViewById(R.id.btn_edit_activation_prompt)
        btnOpenCoreLoreBook = findViewById(R.id.btn_open_core_lorebook)
        signature = ChatSignatureSection(findViewById(R.id.chat_signature)) {
            startActivity(NameStyleActivity.companionIntent(this, personaId))
        }
        signature?.setCanChangeStyle(intent.getStringExtra(EXTRA_ID).orEmpty().isNotEmpty())
        additionalLoreBooksList = findViewById(R.id.additional_lorebooks_list)
        btnAddLoreBooks = findViewById(R.id.btn_add_lorebooks)
        imgPersonaAvatar = findViewById(R.id.img_persona_avatar)
        btnSave = findViewById(R.id.btn_save)
        btnDelete = findViewById(R.id.btn_delete)
        promptEditor = PromptVariantEditor(
            this,
            findViewById(R.id.prompt_variant_editor),
            R.string.hint_prompt_write,
            R.string.prompt_last_prompt_title
        )

        applyAmoledChrome()

        position = intent.getIntExtra(EXTRA_POSITION, -1)
        personaId = intent.getStringExtra(EXTRA_ID) ?: ""
        originalLabel = savedInstanceState?.getString(STATE_ORIGINAL_LABEL)
            ?: intent.getStringExtra(EXTRA_LABEL).orEmpty()
        lastUsedLoreBookIds = savedInstanceState?.getString(STATE_LAST_USED_LOREBOOKS)
            ?: intent.getStringExtra(EXTRA_LAST_USED_LOREBOOKS).orEmpty()

        activityTitle?.setText(if (position == -1) R.string.title_companion_creation else R.string.title_edit_companion)

        fieldLabel?.setText(originalLabel)

        val variantsJson = intent.getStringExtra(EXTRA_PROMPT_VARIANTS) ?: ""
        val loadedVariants = if (variantsJson.isNotBlank()) {
            CompanionPromptVariant.fromJson(variantsJson)
        } else {
            val legacyPrompt = intent.getStringExtra(EXTRA_PROMPT) ?: ""
            CompanionPromptVariant.migrateFromSinglePrompt(legacyPrompt, personaId)
        }
        val restoredVariants = savedInstanceState?.getString(STATE_PROMPT_VARIANTS)
        if (restoredVariants != null) {
            val restoredSaved = savedInstanceState.getString(STATE_SAVED_PROMPT_VARIANTS)
            promptEditor?.load(
                CompanionPromptVariant.fromJson(restoredVariants),
                savedInstanceState.getInt(STATE_ACTIVE_TAB, 0),
                restoredSaved?.let { CompanionPromptVariant.fromJson(it) } ?: loadedVariants
            )
        } else {
            promptEditor?.load(
                loadedVariants,
                loadedVariants.indexOfFirst { it.isDefault }.coerceAtLeast(0)
            )
        }

        selectedActivationPromptId = savedInstanceState?.getString(STATE_ACTIVATION_ID)
            ?: intent.getStringExtra(EXTRA_ACTIVATION_ID).orEmpty()
        fieldActivationPrompt?.setText(activationPromptLabel(selectedActivationPromptId))

        selectedCoreLoreBookId = savedInstanceState?.getString(STATE_CORE_LOREBOOK)
            ?: intent.getStringExtra(EXTRA_CORE_LOREBOOK).orEmpty()
        additionalLoreBookIds = savedInstanceState?.getStringArrayList(STATE_ADDITIONAL_LOREBOOKS)
            ?: PersonaObject.splitIds(intent.getStringExtra(EXTRA_ADDITIONAL_LOREBOOKS).orEmpty())

        // Only a new companion owns a draft image. updateAvatarUi reads the
        // saved assignment for an existing companion, ignoring caller snapshots.
        selectedAvatarRef = savedInstanceState?.getString(STATE_AVATAR_REF)
            ?: (intent.getStringExtra(EXTRA_AVATAR_REF) ?: "")

        // The picture itself is the control: tap it to pick a different image.
        imgPersonaAvatar?.setOnClickListener { openGalleryForPicture() }
        updateAvatarUi()

        fieldLabel?.doAfterTextChanged {
            if (!it.isNullOrBlank()) fieldLabelError?.visibility = View.GONE
            updateSignaturePreview()
        }
        promptEditor?.field?.doAfterTextChanged {
            if (promptEditor?.variants()?.any { variant -> variant.text.isNotBlank() } == true) {
                fieldPromptError?.visibility = View.GONE
            }
        }

        fieldActivationPrompt?.setOnClickListener { showActivationPromptChooser() }
        fieldCoreLoreBook?.setOnClickListener { showCoreLoreBookChooser() }
        btnEditActivationPrompt?.setOnClickListener { openSelectedActivationPrompt() }
        btnOpenCoreLoreBook?.setOnClickListener { openSelectedCoreLoreBook() }

        btnAddLoreBooks?.setOnClickListener {
            val intent = Intent(this, LoreBooksListActivity::class.java)
            intent.putExtra(LoreBooksListActivity.EXTRA_PICK_MODE, true)
            intent.putStringArrayListExtra(LoreBooksListActivity.EXTRA_SELECTED_IDS, ArrayList(additionalLoreBookIds))
            pickLoreBooksLauncher.launch(intent)
        }

        updateCoreLoreBookLabel()
        renderAdditionalLoreBooks()

        onBackPressedDispatcher.addCallback(this) { attemptExit() }

        btnBack?.setOnClickListener { attemptExit() }
        btnSave?.setOnClickListener { save() }

        // Delete is only for an existing companion.
        btnDelete?.visibility = if (position == -1) View.GONE else View.VISIBLE
        btnDelete?.setOnClickListener { confirmDelete() }

        // Baseline for the unsaved-changes check; every field is set above.
        ready = true
        initialSnapshot = savedInstanceState?.getString(STATE_INITIAL_SNAPSHOT) ?: snapshot()
    }

    override fun onResume() {
        super.onResume()
        // Refresh linked item labels in place; keep all pending profile edits.
        refreshActivationPrompt()
        updateCoreLoreBookLabel()
        renderAdditionalLoreBooks()
        updateAvatarUi()
        // The style may have just been changed on the Name Style screen.
        refreshSignatureStyle()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        // Temporary activity state only: returning from linked editors must
        // retain pending choices, even if Android recreated this screen.
        outState.putString(STATE_AVATAR_REF, selectedAvatarRef)
        outState.putString(STATE_ACTIVATION_ID, selectedActivationPromptId)
        outState.putString(STATE_CORE_LOREBOOK, selectedCoreLoreBookId)
        outState.putStringArrayList(STATE_ADDITIONAL_LOREBOOKS, ArrayList(additionalLoreBookIds))
        outState.putString(STATE_INITIAL_SNAPSHOT, initialSnapshot)
        outState.putString(STATE_ORIGINAL_LABEL, originalLabel)
        outState.putString(STATE_LAST_USED_LOREBOOKS, lastUsedLoreBookIds)
        promptEditor?.let {
            outState.putString(STATE_PROMPT_VARIANTS, it.toJson())
            outState.putString(STATE_SAVED_PROMPT_VARIANTS, it.savedStateJson())
            outState.putInt(STATE_ACTIVE_TAB, it.activeIndex())
        }
    }

    /* --------------------------- picture --------------------------- */

    /** Shows the assigned picture (shaped) or a placeholder glyph, through the
     *  shared binder so the current Default Shape and reset rules apply. */
    private fun updateAvatarUi() {
        val imageView = imgPersonaAvatar ?: return
        selectedAvatarRef = PersonaPreferences.getPersonaPreferences(this)
            .getEditorAvatarRef(personaId, selectedAvatarRef)
        val hasPicture = selectedAvatarRef.isNotEmpty()
        val file = if (hasPicture) ProfileImageStore.getInstance(this).imageFile(selectedAvatarRef) else null
        val shape = GlobalPreferences.getPreferences(this).getProfileImageShape()
        ProfileImageBinder.bind(this, imageView, file, shape) { iv ->
            iv.setImageResource(R.drawable.ic_photo)
            // accent_900 is the app's established glyph tint - a plain color
            // resource, avoiding the material colorPrimary code-side resolution
            // failure this project has hit in CI before.
            iv.imageTintList = ColorStateList.valueOf(UiAppearance.color(iv.context, R.attr.appAccentForegroundColor))
        }
    }

    private fun openGalleryForPicture() {
        val intent = Intent(this, ProfileImagesActivity::class.java)
            .putExtra(ProfileImagesActivity.EXTRA_ASSIGN_TARGET, ProfileImagesActivity.TARGET_COMPANION)
            .putExtra(ProfileImagesActivity.EXTRA_ASSIGN_CURRENT_HASH, selectedAvatarRef)
        pickPictureLauncher.launch(intent)
    }

    /* --------------------------- choosers --------------------------- */

    /** The companion's name exactly as chat shows it: its saved Name Style
     *  override, else the Appearance companion default. The style is re-read
     *  on resume; typing in the name field only updates the text. */
    private fun refreshSignatureStyle() {
        val stored = if (personaId.isEmpty()) null
            else PersonaPreferences.getPersonaPreferences(this).getPersona(personaId)
        signature?.setStyle(ChatNameStyle.ai(Preferences.getPreferences(this, ""), stored))
        updateSignaturePreview()
    }

    private fun updateSignaturePreview() {
        signature?.setName(fieldLabel?.text?.toString().orEmpty())
    }

    private fun activationPromptLabel(id: String): String {
        if (id == "") return getString(R.string.label_activation_none)
        val label = ActivationPromptPreferences.getActivationPromptPreferences(this).getActivationPrompt(id).label
        return if (label != "") label else getString(R.string.label_activation_none)
    }

    private fun refreshActivationPrompt() {
        fieldActivationPrompt?.text = activationPromptLabel(selectedActivationPromptId)
        btnEditActivationPrompt?.isEnabled = selectedActivationPromptId.isNotEmpty() &&
            ActivationPromptPreferences.getActivationPromptPreferences(this)
                .getActivationPromptsList().any { it.id == selectedActivationPromptId }
    }

    private fun openSelectedActivationPrompt() {
        val prompts = ActivationPromptPreferences.getActivationPromptPreferences(this).getActivationPromptsList()
        val index = prompts.indexOfFirst { it.id == selectedActivationPromptId }
        if (index < 0) return
        editActivationPromptLauncher.launch(withSettingsPageMotion(
            EditActivationPromptActivity.createIntent(this, prompts[index], index)
        ))
    }

    private fun openSelectedCoreLoreBook() {
        val book = loreStoreOrNull()?.getBook(selectedCoreLoreBookId) ?: return
        startActivity(withSettingsPageMotion(
            Intent(this, LoreBookEntriesActivity::class.java)
                .putExtra("lorebookId", book.id)
                .putExtra("lorebookName", book.name)
        ))
    }

    private fun showActivationPromptChooser() {
        val prompts = ActivationPromptPreferences.getActivationPromptPreferences(this).getActivationPromptsList()
        val ids = arrayListOf("")
        val labels = arrayListOf(getString(R.string.label_activation_none))
        for (p in prompts) {
            ids.add(p.id)
            labels.add(p.label)
        }

        val current = ids.indexOf(selectedActivationPromptId).coerceAtLeast(0)

        val dropdown = fieldActivationPrompt ?: return
        AppDropdown.show(dropdown, labels, current) { which ->
            selectedActivationPromptId = ids[which]
            refreshActivationPrompt()
        }
    }

    /** The lorebook store, or null while it is refused (Build Phase 3
     *  degraded gate / locked key). Persona editing must keep working with
     *  lorebooks absent — selections are PRESERVED, never cleared, when the
     *  store cannot answer. */
    private fun loreStoreOrNull(): LoreBookStore? = try {
        LoreBookStore.getInstance(this)
    } catch (_: Exception) {
        null
    }

    private fun coreLoreBookLabel(id: String): String {
        if (id == "") return getString(R.string.label_lorebook_none)
        val name = loreStoreOrNull()?.getBook(id)?.name ?: ""
        return if (name != "") name else getString(R.string.label_lorebook_none)
    }

    private fun updateCoreLoreBookLabel() {
        // Only a store that ANSWERED may clear a stale selection — a refused
        // store must not wipe the persona's core-book link.
        val store = loreStoreOrNull()
        if (store != null && selectedCoreLoreBookId != "" && store.getBook(selectedCoreLoreBookId) == null) {
            selectedCoreLoreBookId = ""
        }
        fieldCoreLoreBook?.setText(coreLoreBookLabel(selectedCoreLoreBookId))
        btnOpenCoreLoreBook?.isEnabled = selectedCoreLoreBookId.isNotEmpty() &&
            store?.getBook(selectedCoreLoreBookId) != null
    }

    private fun showCoreLoreBookChooser() {
        val store = loreStoreOrNull()
        if (store == null) {
            MaterialAlertDialogBuilder(this, R.style.App_MaterialAlertDialog)
                .setMessage(R.string.health_screen_blocked_lorebook)
                .setPositiveButton(R.string.btn_ok) { _, _ -> }
                .show()
            return
        }
        val books = store.getAllBooks()
        val ids = arrayListOf("")
        val labels = arrayListOf(getString(R.string.label_lorebook_none))
        for (book in books) {
            ids.add(book.id)
            labels.add(book.name)
        }

        val current = ids.indexOf(selectedCoreLoreBookId).coerceAtLeast(0)

        val dropdown = fieldCoreLoreBook ?: return
        AppDropdown.show(dropdown, labels, current) { which ->
            selectedCoreLoreBookId = ids[which]
            updateCoreLoreBookLabel()
        }
    }

    private fun renderAdditionalLoreBooks() {
        val container = additionalLoreBooksList ?: return
        container.removeAllViews()

        val store = loreStoreOrNull()
        if (store == null) {
            // Degraded store: a persistent inline line (never a toast, never a
            // crash) — the persona's linked-book ids stay untouched.
            val blocked = TextView(this)
            blocked.text = getString(R.string.health_screen_blocked_lorebook)
            blocked.setTextColor(UiAppearance.color(resources, theme, R.attr.appSubtleTextColor))
            androidx.core.widget.TextViewCompat.setTextAppearance(blocked, R.style.TextAppearance_App_Caption)
            val params = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)
            params.topMargin = UiAppearance.pixels(this@EditPersonaActivity.resources, R.dimen.preserved_runtime_edit_persona_activity_spacing_1)
            blocked.layoutParams = params
            container.addView(blocked)
            return
        }
        additionalLoreBookIds = ArrayList(additionalLoreBookIds.filter { store.getBook(it) != null })

        if (additionalLoreBookIds.isEmpty()) {
            // Matches Widget.App.Field.Hint's spec (13sp / text_subtitle / 2dp
            // top margin) so this reads the same as every other explanatory
            // line on the screen, even though it's built in code rather than
            // XML (owner ruling, July 20 2026 - style only, wording unchanged).
            val empty = TextView(this)
            empty.text = getString(R.string.persona_no_additional_lorebooks)
            empty.setTextColor(UiAppearance.color(resources, theme, R.attr.appSubtleTextColor))
            androidx.core.widget.TextViewCompat.setTextAppearance(empty, R.style.TextAppearance_App_Caption)
            val params = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)
            params.topMargin = UiAppearance.pixels(this@EditPersonaActivity.resources, R.dimen.preserved_runtime_edit_persona_activity_spacing_2)
            empty.layoutParams = params
            container.addView(empty)
            return
        }

        for (id in additionalLoreBookIds) {
            val book = store.getBook(id) ?: continue
            val row = layoutInflater.inflate(R.layout.view_persona_lorebook_row, container, false)

            row.findViewById<TextView>(R.id.row_book_name)?.text = book.name

            val count = store.getEntryCount(book.id)
            var subtitle = resources.getQuantityString(R.plurals.lorebook_memory_count, count, count)
            if (book.tag.isNotBlank()) subtitle = "$subtitle · ${book.tag}"
            if (book.description.isNotBlank()) subtitle = "$subtitle\n${book.description}"
            row.findViewById<TextView>(R.id.row_book_subtitle)?.text = subtitle

            row.findViewById<ImageButton>(R.id.row_btn_edit)?.setOnClickListener {
                val intent = Intent(this, LoreBookEntriesActivity::class.java)
                intent.putExtra("lorebookId", book.id)
                intent.putExtra("lorebookName", book.name)
                startActivity(intent)
            }

            row.findViewById<ImageButton>(R.id.row_btn_unlink)?.setOnClickListener {
                additionalLoreBookIds.remove(book.id)
                renderAdditionalLoreBooks()
            }

            row.findViewById<ImageButton>(R.id.row_btn_delete)?.setOnClickListener {
                MaterialAlertDialogBuilder(this, R.style.App_MaterialAlertDialog)
                    .setTitle(R.string.label_delete_lorebook)
                    .setMessage(R.string.message_delete_lorebook)
                    .setPositiveButton(R.string.yes) { _, _ ->
                        // A store that degrades between rendering this row and
                        // the confirm tap refuses here; skip the delete rather
                        // than crash (the next render shows the blocked note).
                        val deleteStore = loreStoreOrNull() ?: return@setPositiveButton
                        deleteStore.deleteBook(book.id)
                        PersonaPreferences.getPersonaPreferences(this).removeLoreBookFromAllPersonas(book.id)
                        additionalLoreBookIds.remove(book.id)
                        if (selectedCoreLoreBookId == book.id) {
                            selectedCoreLoreBookId = ""
                            updateCoreLoreBookLabel()
                        }
                        renderAdditionalLoreBooks()
                    }
                    .setNegativeButton(R.string.no) { _, _ -> }
                    .show()
            }

            container.addView(row)
        }
    }

    /* --------------------------- save / delete --------------------------- */

    private fun buildPersonaObject(): PersonaObject {
        val promptVariants = CompanionPromptVariant.forProfileSave(promptEditor?.variants().orEmpty())
        val lastUsed = PersonaObject.splitIds(lastUsedLoreBookIds)
            .filter { additionalLoreBookIds.contains(it) }
        return PersonaObject(
            label = fieldLabel?.text.toString(),
            prompt = CompanionPromptVariant.defaultPrompt(promptVariants),
            promptVariants = ArrayList(promptVariants),
            activationPromptId = selectedActivationPromptId,
            coreLoreBookId = selectedCoreLoreBookId,
            additionalLoreBookIds = PersonaObject.joinIds(additionalLoreBookIds),
            lastUsedLoreBookIds = PersonaObject.joinIds(lastUsed),
            avatarRef = PersonaPreferences.getPersonaPreferences(this)
                .getEditorAvatarRef(personaId, selectedAvatarRef),
            id = personaId
        ).also { persona ->
            // Name Style owns these overrides and writes them directly; keep
            // whatever is saved now so this save never reverts that change.
            if (personaId.isNotEmpty()) {
                val stored = PersonaPreferences.getPersonaPreferences(this).getPersona(personaId)
                persona.chatNameFontId = stored.chatNameFontId
                persona.chatNameSizeSp = stored.chatNameSizeSp
                persona.chatNameFontStyle = stored.chatNameFontStyle
                // No longer editable here, but still stored and backed up.
                persona.autoLoadLastLoreBooks = stored.autoLoadLastLoreBooks
            }
        }
    }

    private fun save() {
        val nameMissing = fieldLabel?.text.isNullOrBlank()
        val promptMissing = promptEditor?.variants().orEmpty().none { it.text.isNotBlank() }
        fieldLabelError?.setText(R.string.label_error_persona_empty)
        fieldLabelError?.visibility = if (nameMissing) View.VISIBLE else View.GONE
        fieldPromptError?.visibility = if (promptMissing) View.VISIBLE else View.GONE
        if (nameMissing || promptMissing) {
            btnSave?.let { SaveIconFlash.flashError(it) }
            Toast.makeText(
                this,
                if (nameMissing) R.string.companion_editor_name_required_toast
                else R.string.companion_editor_prompt_required_toast,
                Toast.LENGTH_SHORT
            ).show()
            if (nameMissing) {
                fieldLabel?.post {
                    fieldLabel?.let { field ->
                        // ScrollView moves only when the requested field is outside its viewport.
                        field.requestRectangleOnScreen(Rect(0, 0, field.width, field.height), false)
                    }
                }
            }
            return
        }

        val persona = buildPersonaObject()
        val activePromptId = promptEditor?.let { editor ->
            editor.variants().getOrNull(editor.activeIndex())?.id
        }

        // Existing companions save directly so the editor can remain open.
        // Creation still returns to the caller, which owns mint/select/finish.
        if (position != -1 && personaId.isNotEmpty()) {
            PersonaPreferences.getPersonaPreferences(this).setPersona(persona)
            personaId = persona.id
            originalLabel = persona.label
            lastUsedLoreBookIds = persona.lastUsedLoreBookIds
            val activeIndex = persona.promptVariants.indexOfFirst { it.id == activePromptId }
            val defaultIndex = persona.promptVariants.indexOfFirst { it.isDefault }
            promptEditor?.load(persona.promptVariants, if (activeIndex >= 0) activeIndex else defaultIndex)
            initialSnapshot = snapshot()
            btnSave?.let { SaveIconFlash.flash(it) }
            Toast.makeText(this, R.string.companion_editor_saved_toast, Toast.LENGTH_SHORT).show()
            return
        }

        val result = Intent()
            .putExtra(EXTRA_RESULT_ACTION, ACTION_SAVE)
            .putExtra(EXTRA_ID, persona.id)
            .putExtra(EXTRA_POSITION, position)
            .putExtra(EXTRA_LABEL, persona.label)
            .putExtra(EXTRA_PROMPT, persona.prompt)
            .putExtra(EXTRA_PROMPT_VARIANTS, CompanionPromptVariant.toJson(persona.promptVariants))
            .putExtra(EXTRA_ACTIVATION_ID, persona.activationPromptId)
            .putExtra(EXTRA_CORE_LOREBOOK, persona.coreLoreBookId)
            .putExtra(EXTRA_ADDITIONAL_LOREBOOKS, persona.additionalLoreBookIds)
            .putExtra(EXTRA_LAST_USED_LOREBOOKS, persona.lastUsedLoreBookIds)
            .putExtra(EXTRA_AVATAR_REF, persona.avatarRef)
        setResult(RESULT_OK, result)
        btnSave?.let { SaveIconFlash.flash(it) }
        finish()
    }

    /** Serialised form of the editable fields, used only for change detection
     *  against initialSnapshot (see attemptExit). The avatar is deliberately
     *  NOT part of this: for an existing companion the picture is persisted the
     *  moment it is picked (immediate-save), so it is never an unsaved edit; for
     *  a new companion the pick is a draft written on creation, and an
     *  image-only pick alone must not trigger the discard prompt. */
    private fun snapshot(): String {
        return listOf(
            fieldLabel?.text?.toString().orEmpty(),
            promptEditor?.toJson().orEmpty(),
            selectedActivationPromptId,
            selectedCoreLoreBookId,
            PersonaObject.joinIds(additionalLoreBookIds)
        ).joinToString("\u0001")
    }

    /** Back / cancel. Confirms first if anything changed since load
     *  (DiscardChangesDialog — the app's standard unsaved-changes confirmation). */
    private fun attemptExit() {
        if (ready && snapshot() != initialSnapshot) {
            DiscardChangesDialog.show(this) { cancel() }
        } else {
            cancel()
        }
    }

    /** Delete confirmation (owner ruling, July 20 2026). Same real Primary/
     *  Destructive two-button shape with Cancel left and Delete right,
     *  with its own title + explanatory subtext. Deleting returns ACTION_DELETE
     *  to PersonasListActivity, whose deletePersona now also removes this
     *  companion's memory record and its sole-owned memories (memories shared
     *  with another companion survive) via MemoryCompanionSync.onPersonaDeleted
     *  — hence the "all associated memories that aren't shared" wording. */
    private fun confirmDelete() {
        val name = originalLabel
        // Resolve the count of memories this deletion will ACTUALLY delete — the
        // ones this companion solely owns (§4.6); shared memories survive and are
        // not counted. It is a store read, so run off the main thread, then show
        // the dialog. A read failure or an unlinked persona degrades to the
        // no-count body, which still states the permanent memory deletion.
        Thread {
            val count = try {
                if (MemoryStore.isProvisioned(this)) {
                    val store = MemoryStore.getInstance(this)
                    store.findCompanionByAppCharacterId(personaId)
                        ?.let { store.companionSoleOwnedMemoryCount(it.companionId) } ?: 0
                } else 0
            } catch (_: Exception) {
                -1
            }
            runOnUiThread { showDeleteDialog(name, count) }
        }.start()
    }

    private fun showDeleteDialog(name: String, count: Int) {
        val actionsView = layoutInflater.inflate(R.layout.dialog_two_actions_cancel_first, null)
        val body: CharSequence = if (count >= 0 && name.isNotBlank()) {
            resources.getQuantityString(R.plurals.persona_delete_body_count, count, name, count)
        } else {
            getString(R.string.persona_delete_body)
        }

        val dialog = MaterialAlertDialogBuilder(this, R.style.App_MaterialAlertDialog)
            .setTitle(R.string.persona_delete_title)
            .setMessage(body)
            .setView(actionsView)
            .create()

        actionsView.findViewById<MaterialButton>(R.id.btn_dialog_primary_action).apply {
            setText(R.string.btn_delete)
            setOnClickListener {
                dialog.dismiss()
                val result = Intent()
                    .putExtra(EXTRA_RESULT_ACTION, ACTION_DELETE)
                    .putExtra(EXTRA_POSITION, position)
                    .putExtra(EXTRA_RESULT_ID, personaId)
                setResult(RESULT_OK, result)
                finish()
            }
        }

        actionsView.findViewById<MaterialButton>(R.id.btn_dialog_destructive_action).apply {
            setText(R.string.btn_cancel)
            setOnClickListener { dialog.dismiss() }
        }

        dialog.show()
    }

    private fun cancel() {
        setResult(RESULT_CANCELED)
        finish()
    }

    /* --------------------------- chrome --------------------------- */

    @Suppress("DEPRECATION")
    private fun applyAmoledChrome() {
        val preferences = Preferences.getPreferences(this, "")
        val amoled = isDarkThemeEnabled() && preferences.getAmoledPitchBlack()
        ThemeManager.getThemeManager().applyTheme(this, amoled)

        if (amoled) {
            window.setBackgroundDrawableResource(R.color.amoled_window_background)
            if (Build.VERSION.SDK_INT <= 34) {
                window.navigationBarColor = ResourcesCompat.getColor(resources, R.color.amoled_window_background, theme)
                window.statusBarColor = ResourcesCompat.getColor(resources, R.color.amoled_accent_50, theme)
            }
            actionBar?.setBackgroundColor(ResourcesCompat.getColor(resources, R.color.amoled_accent_50, theme))
            val amoledTint = ColorStateList.valueOf(ResourcesCompat.getColor(resources, R.color.amoled_accent_50, theme))
            btnBack?.backgroundTintList = amoledTint
            btnDelete?.backgroundTintList = amoledTint
        } else {
            window.setBackgroundDrawable(SurfaceColors.SURFACE_0.getColor(this).toDrawable())
            if (Build.VERSION.SDK_INT <= 34) {
                window.navigationBarColor = SurfaceColors.SURFACE_0.getColor(this)
                window.statusBarColor = SurfaceColors.SURFACE_4.getColor(this)
            }
            actionBar?.setBackgroundColor(SurfaceColors.SURFACE_4.getColor(this))
            val barTint = ColorStateList.valueOf(SurfaceColors.SURFACE_4.getColor(this))
            btnBack?.backgroundTintList = barTint
            btnDelete?.backgroundTintList = barTint
        }
    }

    private fun isDarkThemeEnabled(): Boolean {
        return when (resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) {
            Configuration.UI_MODE_NIGHT_YES -> true
            else -> false
        }
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        adjustPaddings()
    }

    private fun adjustPaddings() {
        if (Build.VERSION.SDK_INT < 35) return
        try {
            val insets = window.decorView.rootWindowInsets
            actionBar?.setPadding(UiAppearance.pixels(this@EditPersonaActivity.resources, R.dimen.preserved_runtime_edit_persona_activity_appearance_1), insets.getInsets(WindowInsets.Type.statusBars()).top, UiAppearance.pixels(this@EditPersonaActivity.resources, R.dimen.preserved_runtime_edit_persona_activity_appearance_2), UiAppearance.pixels(this@EditPersonaActivity.resources, R.dimen.preserved_runtime_edit_persona_activity_appearance_3))
            val navBottom = insets.getInsets(WindowInsets.Type.navigationBars()).bottom
            // Save moved into the header, so the bottom bar is gone; keep the
            // scroll content clear of the nav bar instead.
            findViewById<ScrollView>(R.id.scroll)?.setPadding(UiAppearance.pixels(this@EditPersonaActivity.resources, R.dimen.preserved_runtime_edit_persona_activity_appearance_4), UiAppearance.pixels(this@EditPersonaActivity.resources, R.dimen.preserved_runtime_edit_persona_activity_appearance_5), UiAppearance.pixels(this@EditPersonaActivity.resources, R.dimen.preserved_runtime_edit_persona_activity_appearance_6), UiAppearance.pixels(this@EditPersonaActivity.resources, R.dimen.preserved_runtime_edit_persona_activity_spacing_3) + navBottom)
        } catch (_: Exception) { /* unused */ }
    }

    private fun dpToPx(dp: Int): Int = (dp * resources.displayMetrics.density).toInt()
}