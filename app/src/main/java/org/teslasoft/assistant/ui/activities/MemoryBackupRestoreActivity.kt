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
import android.content.DialogInterface
import android.content.Intent
import android.content.res.ColorStateList
import android.content.res.Configuration
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.text.InputType
import android.view.View
import android.view.WindowInsets
import android.widget.EditText
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.activity.result.contract.ActivityResultContracts
import androidx.constraintlayout.widget.ConstraintLayout
import androidx.core.content.res.ResourcesCompat
import androidx.core.graphics.drawable.toDrawable
import com.google.android.material.button.MaterialButton
import com.google.android.material.checkbox.MaterialCheckBox
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.elevation.SurfaceColors
import com.google.android.material.materialswitch.MaterialSwitch
import com.google.android.material.progressindicator.CircularProgressIndicator
import android.provider.DocumentsContract
import org.teslasoft.assistant.ui.util.BackupStatusText
import org.teslasoft.assistant.R
import org.teslasoft.assistant.preferences.Preferences
import org.teslasoft.assistant.preferences.StartupHealth
import org.teslasoft.assistant.preferences.backup.AutoBackupController
import org.teslasoft.assistant.preferences.backup.AutoBackupFailureReason
import org.teslasoft.assistant.preferences.backup.AutoBackupScheduler
import org.teslasoft.assistant.preferences.backup.AutoBackupScheduling
import org.teslasoft.assistant.preferences.backup.AutoBackupStatusPresenter
import org.teslasoft.assistant.preferences.backup.BackupBrand
import org.teslasoft.assistant.preferences.backup.BackupFailurePolicy
import org.teslasoft.assistant.preferences.backup.BackupFrequency
import org.teslasoft.assistant.preferences.backup.BackupLocationDisplay
import org.teslasoft.assistant.preferences.backup.BackupStatusFormatter
import org.teslasoft.assistant.preferences.backup.BackupType
import org.teslasoft.assistant.preferences.backup.ByteSizeFormatter
import org.teslasoft.assistant.preferences.backup.DatabaseCheckHistory
import org.teslasoft.assistant.preferences.backup.DatabaseHealthChecker
import org.teslasoft.assistant.preferences.backup.DatabaseHealthState
import org.teslasoft.assistant.preferences.backup.DatabaseRepairManager
import org.teslasoft.assistant.preferences.backup.DatabaseRestoreManager
import org.teslasoft.assistant.preferences.backup.RecoveryBackupState
import org.teslasoft.assistant.preferences.backup.RecoveryFileNaming
import org.teslasoft.assistant.preferences.backup.companion.CompanionBackupExporter
import org.teslasoft.assistant.preferences.backup.companion.CompanionBackupFormat
import org.teslasoft.assistant.preferences.backup.companion.CompanionBackupManifest
import org.teslasoft.assistant.preferences.backup.companion.CompanionBackupValidator
import org.teslasoft.assistant.preferences.backup.companion.CompanionRoleplayRestoreManager
import org.teslasoft.assistant.preferences.backup.companion.RemovedLorebookLink
import org.teslasoft.assistant.ui.DatabaseRecoveryFlows
import org.teslasoft.assistant.ui.PortableRestoreOutcomeFlow
import org.teslasoft.assistant.ui.PortableRestoreRecoveryFlow
import org.teslasoft.assistant.preferences.backup.readable.ReadableBackupState
import org.teslasoft.assistant.preferences.backup.readable.ReadableChatBackup
import org.teslasoft.assistant.preferences.backup.readable.ReadableBackupCategory
import org.teslasoft.assistant.preferences.backup.readable.ReadableDataBackup
import org.teslasoft.assistant.preferences.Logger
import org.teslasoft.assistant.preferences.backup.portable.ChatMergePlanner
import org.teslasoft.assistant.preferences.backup.portable.ChatRestorePreferences
import org.teslasoft.assistant.preferences.backup.portable.PackageCrypto
import org.teslasoft.assistant.preferences.backup.portable.PortablePackage
import org.teslasoft.assistant.preferences.backup.portable.PortablePackageFormat
import org.teslasoft.assistant.preferences.backup.portable.PortableRestoreCategory
import org.teslasoft.assistant.preferences.backup.portable.PortableRestoreSelectionPlan
import org.teslasoft.assistant.preferences.backup.portable.PortableRestoreScreenRule
import org.teslasoft.assistant.preferences.backup.portable.PortableStaging
import org.teslasoft.assistant.preferences.backup.portable.RestoreServiceStartFailure
import org.teslasoft.assistant.preferences.backup.portable.RecoveryCode
import org.teslasoft.assistant.preferences.backup.portable.RecoveryKeyFile
import org.teslasoft.assistant.preferences.backup.portable.UnifiedPortableRestore
import org.teslasoft.assistant.preferences.backup.portable.UnifiedPortableRestoreCoordinator
import org.teslasoft.assistant.service.RestoreForegroundService
import org.teslasoft.assistant.preferences.chatnavigation.ChatNavigationRepository
import org.teslasoft.assistant.preferences.chatnavigation.ChatNavigationResult
import org.teslasoft.assistant.preferences.memory.MemoryExporter
import org.teslasoft.assistant.preferences.memory.MemoryLog
import org.teslasoft.assistant.preferences.memory.MemorySeedCodec
import org.teslasoft.assistant.preferences.memory.MemoryStore
import org.teslasoft.assistant.theme.ThemeManager
import org.teslasoft.assistant.ui.widgets.AppDropdown
import org.teslasoft.assistant.ui.views.RestoreCategoryView
import java.io.File
import java.io.InputStream
import java.security.MessageDigest
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import org.json.JSONArray

/**
 * "Backup & Restore" — the app-wide recovery screen. Phase 11 keeps Backup
 * Status first and Database Integrity second. Backup then contains Automatic
 * Backups, Recovery Backup, Human-Readable Chat Backup, and the temporary
 * owner-only legacy chat converter. Restore Data contains the portable
 * category selection followed by the distinct direct-database restore tools.
 * The older Portable Data Copy and Companion & Roleplay controls remain
 * internally wired but are not visible; their content moves into the normal
 * Recovery Backup package. Reset remains internally wired for its future
 * destination but is not displayed here.
 *
 * NO TOASTS anywhere in this workflow (owner rule): results and failures are
 * persistent inline status text or Material dialogs. Location lines show a
 * persisted friendly folder label — never a raw URI or tree document id.
 */
open class MemoryBackupRestoreActivity : SettingsPageActivity() {

    companion object {
        /** Intent extra: a BackupType key whose A1 repair dialog should open
         *  immediately (the A2 chat banner's Repair action lands here). */
        const val EXTRA_START_REPAIR_FOR = "startRepairFor"
        private const val CHAT_PREVIEW_CHARACTER_LIMIT = 250_000
    }

    protected open val isBackupOptionsPage: Boolean = false
    protected open val isRestoreOptionsPage: Boolean = false

    private var preferences: Preferences? = null
    private var chatId = ""

    private var actionBar: ConstraintLayout? = null
    private var btnBack: ImageButton? = null

    // 2. Database Health (on-screen order; see class doc — Backup Status leads)
    private var btnCheckIntegrity: MaterialButton? = null
    private var textCheckProgress: TextView? = null
    private var textResultMemory: TextView? = null
    private var textResultLorebook: TextView? = null
    private var textResultUserImage: TextView? = null
    private var textResultConversationIndex: TextView? = null

    // One 3-strikes backup-failure dialog per screen visit at most, so a
    // resume loop cannot nag (Build Phase 3 item 8).
    private var backupFailureDialogShown = false

    // 1. Backup Status
    private var textStatusMemory: TextView? = null
    private var textStatusLorebooks: TextView? = null
    private var textStatusChats: TextView? = null
    private var textStatusUserImage: TextView? = null

    // Per-database inline recovery actions, shown under a row ONLY while that
    // database is degraded (corruption confirmed) — not for space/permission
    // backup failures, and never for Chats (not a database). Same actions as
    // the A1 dialog's Repair / Revert.
    private var healthActionsMemory: LinearLayout? = null
    private var healthActionsLorebook: LinearLayout? = null
    private var healthActionsUserImage: LinearLayout? = null
    private var btnHealthRepairMemory: MaterialButton? = null
    private var btnHealthRevertMemory: MaterialButton? = null
    private var btnHealthRepairLorebook: MaterialButton? = null
    private var btnHealthRevertLorebook: MaterialButton? = null
    private var btnHealthRepairUserImage: MaterialButton? = null
    private var btnHealthRevertUserImage: MaterialButton? = null
    private var healthButtonsMemory: LinearLayout? = null
    private var healthButtonsLorebook: LinearLayout? = null
    private var healthButtonsUserImage: LinearLayout? = null
    private var healthProgressMemory: LinearLayout? = null
    private var healthProgressLorebook: LinearLayout? = null
    private var healthProgressUserImage: LinearLayout? = null
    private var healthSpinnerMemory: CircularProgressIndicator? = null
    private var healthSpinnerLorebook: CircularProgressIndicator? = null
    private var healthSpinnerUserImage: CircularProgressIndicator? = null
    private var healthProgressTextMemory: TextView? = null
    private var healthProgressTextLorebook: TextView? = null
    private var healthProgressTextUserImage: TextView? = null

    /** Inline results live until this screen closes. A successful repair or
     *  restore removes the action buttons but leaves its result line visible,
     *  exactly where the spinner was. */
    private val inlineMessages = LinkedHashMap<BackupType, String>()
    private val inlineBusy = HashSet<BackupType>()
    private val inlineCompleted = HashSet<BackupType>()

    // Backup: Recovery Backup (manual)
    private var textManualLocation: TextView? = null
    private var btnChangeManualLocation: MaterialButton? = null
    private var btnCreateBackup: MaterialButton? = null
    private var btnRestoreType: TextView? = null
    private var btnRestoreDatabase: MaterialButton? = null
    private var btnPortableRestore: MaterialButton? = null
    private var switchRestoreChatAlwaysNewer: MaterialSwitch? = null
    private var switchRestoreChatKeepBoth: MaterialSwitch? = null
    private val restoreCategoryViews = LinkedHashMap<PortableRestoreCategory, RestoreCategoryView>()
    private var modelCredentialsNote: TextView? = null
    private var restoreProgress: LinearLayout? = null
    private var restoreSpinner: CircularProgressIndicator? = null
    private var restoreProgressText: TextView? = null

    private var generalRestoreType = BackupType.MEMORY
    private var pendingRestoreType = BackupType.MEMORY
    private var pendingRestoreInlineType: BackupType? = null
    private var pendingUnlock: DatabaseRestoreManager.PendingCode? = null
    private var pendingPrepared: DatabaseRestoreManager.Prepared? = null

    // Backup: Human-Readable Chat Backup (Widget.App.Dropdown.* fields)
    private var btnReadableScope: TextView? = null
    private var btnReadableFormat: TextView? = null
    private var switchReadableIncludeThinking: MaterialSwitch? = null
    private var switchReadableIncludeFolders: MaterialSwitch? = null
    private var btnReadableCreate: MaterialButton? = null
    private var textReadableStatus: TextView? = null
    private var textReadableLastSuccess: TextView? = null

    // Retained hidden wiring for the superseded Portable Data Copy.
    private var btnPortableExport: MaterialButton? = null
    private var btnPortableImport: MaterialButton? = null
    private var btnLegacyConvert: MaterialButton? = null
    private var textPortableStatus: TextView? = null

    // Retained hidden wiring for the superseded standalone Companion backup.
    private var btnCompanionDownload: MaterialButton? = null
    private var btnCompanionUpload: MaterialButton? = null
    private var companionProgress: LinearLayout? = null
    private var companionSpinner: CircularProgressIndicator? = null
    private var companionProgressText: TextView? = null
    private var textCompanionStatus: TextView? = null

    // Backup: Automatic Backups. The toggle and frequency dropdown are
    // visible (owner ruling, July 22 2026) and persist the user's choice
    // and drive the portable automatic Recovery-package writer.
    private var switchAutoBackup: MaterialSwitch? = null
    private var btnAutoFrequency: TextView? = null
    private var autoFrequency = BackupFrequency.DAILY
    private var textAutoLocation: TextView? = null
    private var textAutoStatus: TextView? = null
    private var spinnerAutoStatus: CircularProgressIndicator? = null
    private var btnChangeAutoLocation: MaterialButton? = null

    // True while THIS screen's own manual trigger (the 3-strikes dialog's
    // Retry action) is running an automatic pass — shown immediately,
    // without waiting for AutoBackupController.isRunning() to be polled on a
    // refresh. refreshAutoStatus() also checks isRunning() directly, so a
    // pass started elsewhere (WorkManager / app-open) while this screen is
    // open and gets refreshed is reflected too.
    private var manualAutoBackupRunning = false

    // Guards the auto-backup switch's listener from firing while we set its
    // checked state programmatically (revert-on-cancel, initial load).
    private var suppressAutoToggle = false

    // The user flipped the toggle ON with no destination yet: the folder picker
    // is open, and enabling completes only once a folder is actually chosen. If
    // they cancel the picker, the toggle reverts to off.
    private var pendingEnableAfterPick = false

    // Retained hidden Reset wiring for its future destination.
    private var btnReset: MaterialButton? = null

    private val importSeedLauncher = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) importSeedFromUri(uri)
    }

    private val exportLauncher = registerForActivityResult(
        ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        if (uri != null) exportToUri(uri)
    }

    private val autoFolderPicker = registerForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) onFolderChosen(uri) else onFolderPickCancelled()
    }

    private val restoreFilePicker = registerForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) prepareRestoreFile(uri) else endRestoreSelection()
    }

    private val restoreFolderPicker = registerForActivityResult(
        ActivityResultContracts.OpenDocumentTree()
    ) { uri ->
        if (uri != null) prepareRestoreFolder(uri) else endRestoreSelection()
    }

    private val portableRestoreFilePicker = registerForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) inspectPortableRestore(uri) else finishPortableRestoreFlow()
    }

    private val portableRecoveryKeyPicker = registerForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        val version = pendingPortableUnlockVersion
        pendingPortableUnlockVersion = null
        if (uri != null) unlockPortableWithKeyFile(uri, version)
        else showPortableUnlockChoices(version)
    }

    private val readableSaveLauncher = registerForActivityResult(
        ActivityResultContracts.CreateDocument("application/zip")
    ) { uri -> onReadableSaveAsResult(uri) }

    // 6. Companion & Roleplay Backup (§4/§5/§6): Download Backup opens the
    // system Save As picker; Upload Backup opens the system file picker.
    private val companionExportLauncher = registerForActivityResult(
        ActivityResultContracts.CreateDocument("application/zip")
    ) { uri -> onCompanionExportDestination(uri) }

    private val companionImportLauncher = registerForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri -> if (uri != null) onCompanionImportPicked(uri) }

    // Human-Readable Chat Backup selections + the staged, verified ZIP waiting
    // for its Save As destination (build-before-Save-As, same architecture as
    // the recovery package). Staging is cleaned on cancel, success, failure,
    // and onDestroy; the incremental baseline advances ONLY after the
    // destination has been verified.
    private var readableScopeAll = true
    private var readableFormat = ReadableChatBackup.Format.TEXT
    private var readableCategories: Set<ReadableBackupCategory> = emptySet()
    private var stagedReadable: File? = null
    private var stagedReadableSha: ByteArray? = null
    private var stagedReadableFingerprints: Map<String, String>? = null
    private var stagedReadableCategories: Set<ReadableBackupCategory> = emptySet()
    private var stagedReadableAllFiles = true
    private var restoreFlowActive = false
    private var nonCancelableDatabaseOperation = false
    private var pendingPortableRestore: PendingPortableRestore? = null
    private var pendingPortableUnlockVersion: Long? = null
    private var renderedPortableCoordinatorVersion = -1L
    private val portableCoordinatorObserver = UnifiedPortableRestoreCoordinator.Observer { state ->
        runOnUiThread { renderCoordinatorState(state) }
    }

    private data class PendingPortableRestore(
        val packageFile: File,
        val decodeRoot: File,
        val requested: List<PortableRestoreSelectionPlan.Selection>,
        val inspection: PortablePackage.Inspection,
        val chatOptions: ChatMergePlanner.Options
    )

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        ThemeManager.getThemeManager().applyPalette(this)
        setContentView(when {
            isBackupOptionsPage -> R.layout.activity_backup_options
            isRestoreOptionsPage -> R.layout.activity_restore_options
            else -> R.layout.activity_memory_backup_restore
        })

        chatId = intent.extras?.getString("chatId", "") ?: ""
        preferences = Preferences.getPreferences(this, chatId)

        bindViews()
        applyTheme()
        initLogic()
    }

    override fun onResume() {
        super.onResume()
        if (isBackupOptionsPage) return
        if (UnifiedPortableRestoreCoordinator.isActive()) {
            setRestoreFlowActive(true)
            renderCoordinatorState(UnifiedPortableRestoreCoordinator.snapshot())
            return
        }
        if (PortableRestoreOutcomeFlow.showIfPending(this)) return
        if (PortableRestoreRecoveryFlow.showIfPending(this)) return
        if (isRestoreOptionsPage) return
        refreshLocations()
        refreshBackupStatus()
        refreshStatusHistory()
        refreshAutoStatus()
        // Build Phase 3 dialog delivery: a queued startup health notice (A1 /
        // Database Repaired / A6), a repair explicitly requested from the A2
        // chat banner, then the 3-strikes backup-failure sweep — one dialog
        // at a time.
        val repairFor = intent.getStringExtra(EXTRA_START_REPAIR_FOR)
        if (repairFor != null) {
            intent.removeExtra(EXTRA_START_REPAIR_FOR)
            val type = BackupType.fromKey(repairFor)
            if (type != null && DatabaseHealthState.isDegraded(this, type)) {
                DatabaseRecoveryFlows.showProblemDialog(this, type) { refreshBackupStatus() }
                return
            }
        }
        DatabaseRecoveryFlows.showPendingNoticeIfAny(this) { refreshBackupStatus() }
        sweepRepeatedBackupFailures()
    }

    override fun onStart() {
        super.onStart()
        if (isBackupOptionsPage) return
        val state = UnifiedPortableRestoreCoordinator.addObserver(portableCoordinatorObserver)
        if (UnifiedPortableRestoreCoordinator.isActive() ||
            state is UnifiedPortableRestoreCoordinator.State.StartFailed
        ) renderCoordinatorState(state)
    }

    override fun onStop() {
        if (!isBackupOptionsPage) UnifiedPortableRestoreCoordinator.removeObserver(portableCoordinatorObserver)
        super.onStop()
    }

    private fun bindReadableViews() {
        btnReadableScope = findViewById(R.id.btn_readable_scope)
        btnReadableFormat = findViewById(R.id.btn_readable_format)
        switchReadableIncludeThinking = findViewById(R.id.switch_readable_include_thinking)
        switchReadableIncludeFolders = findViewById(R.id.switch_readable_include_folders)
        btnReadableCreate = findViewById(R.id.btn_readable_create)
        textReadableStatus = findViewById(R.id.text_readable_status)
        textReadableLastSuccess = findViewById(R.id.text_readable_last_success)

    }

    private fun bindViews() {
        if (isBackupOptionsPage) {
            bindReadableViews()
            return
        }

        actionBar = findViewById(R.id.action_bar)
        btnBack = findViewById(R.id.btn_back)

        btnCheckIntegrity = findViewById(R.id.btn_check_integrity)
        textCheckProgress = findViewById(R.id.text_check_progress)
        textResultMemory = findViewById(R.id.text_result_memory)
        textResultLorebook = findViewById(R.id.text_result_lorebook)
        textResultUserImage = findViewById(R.id.text_result_userimage)
        textResultConversationIndex = findViewById(R.id.text_result_conversation_index)

        textStatusMemory = findViewById(R.id.text_status_memory)
        textStatusLorebooks = findViewById(R.id.text_status_lorebooks)
        textStatusChats = findViewById(R.id.text_status_chats)
        textStatusUserImage = findViewById(R.id.text_status_userimage)

        healthActionsMemory = findViewById(R.id.health_actions_memory)
        healthActionsLorebook = findViewById(R.id.health_actions_lorebook)
        healthActionsUserImage = findViewById(R.id.health_actions_userimage)
        btnHealthRepairMemory = findViewById(R.id.btn_health_repair_memory)
        btnHealthRevertMemory = findViewById(R.id.btn_health_revert_memory)
        btnHealthRepairLorebook = findViewById(R.id.btn_health_repair_lorebook)
        btnHealthRevertLorebook = findViewById(R.id.btn_health_revert_lorebook)
        btnHealthRepairUserImage = findViewById(R.id.btn_health_repair_userimage)
        btnHealthRevertUserImage = findViewById(R.id.btn_health_revert_userimage)
        healthButtonsMemory = findViewById(R.id.health_buttons_memory)
        healthButtonsLorebook = findViewById(R.id.health_buttons_lorebook)
        healthButtonsUserImage = findViewById(R.id.health_buttons_userimage)
        healthProgressMemory = findViewById(R.id.health_progress_memory)
        healthProgressLorebook = findViewById(R.id.health_progress_lorebook)
        healthProgressUserImage = findViewById(R.id.health_progress_userimage)
        healthSpinnerMemory = findViewById(R.id.health_spinner_memory)
        healthSpinnerLorebook = findViewById(R.id.health_spinner_lorebook)
        healthSpinnerUserImage = findViewById(R.id.health_spinner_userimage)
        healthProgressTextMemory = findViewById(R.id.health_progress_text_memory)
        healthProgressTextLorebook = findViewById(R.id.health_progress_text_lorebook)
        healthProgressTextUserImage = findViewById(R.id.health_progress_text_userimage)

        btnPortableRestore = findViewById(R.id.btn_portable_restore)
        switchRestoreChatAlwaysNewer = findViewById(R.id.switch_restore_chat_always_newer)
        switchRestoreChatKeepBoth = findViewById(R.id.switch_restore_chat_keep_both)
        textManualLocation = findViewById(R.id.text_manual_location)
        btnChangeManualLocation = findViewById(R.id.btn_change_manual_location)
        btnCreateBackup = findViewById(R.id.btn_create_backup)
        btnRestoreType = findViewById(R.id.btn_restore_type)
        btnRestoreDatabase = findViewById(R.id.btn_restore_database)
        restoreProgress = findViewById(R.id.restore_progress)
        restoreSpinner = findViewById(R.id.restore_spinner)
        restoreProgressText = findViewById(R.id.restore_progress_text)

        btnPortableExport = findViewById(R.id.btn_portable_export)
        btnPortableImport = findViewById(R.id.btn_portable_import)
        btnLegacyConvert = findViewById(R.id.btn_legacy_convert)
        textPortableStatus = findViewById(R.id.text_portable_status)

        btnCompanionDownload = findViewById(R.id.btn_companion_download)
        btnCompanionUpload = findViewById(R.id.btn_companion_upload)
        companionProgress = findViewById(R.id.companion_backup_progress)
        companionSpinner = findViewById(R.id.companion_backup_spinner)
        companionProgressText = findViewById(R.id.companion_backup_progress_text)
        textCompanionStatus = findViewById(R.id.text_companion_backup_status)

        switchAutoBackup = findViewById(R.id.switch_auto_backup)
        btnAutoFrequency = findViewById(R.id.btn_auto_frequency)
        textAutoLocation = findViewById(R.id.text_auto_location)
        textAutoStatus = findViewById(R.id.text_auto_status)
        spinnerAutoStatus = findViewById(R.id.spinner_auto_status)
        btnChangeAutoLocation = findViewById(R.id.btn_change_auto_location)

        btnReset = findViewById(R.id.btn_memory_reset)
        modelCredentialsNote = findViewById(R.id.restore_model_credentials_note)

        if (!isRestoreOptionsPage) return
        bindPortableRestoreCategory(
            PortableRestoreCategory.CHATS, R.id.restore_category_chats,
            R.string.restore_category_chats, R.string.restore_category_chats_desc
        )
        bindPortableRestoreCategory(
            PortableRestoreCategory.GENERATED_IMAGES, R.id.restore_category_generated_images,
            R.string.restore_category_generated_images, R.string.restore_category_generated_images_desc
        )
        bindPortableRestoreCategory(
            PortableRestoreCategory.COMPANIONS, R.id.restore_category_companions,
            R.string.restore_category_companions, R.string.restore_category_companions_desc
        )
        bindPortableRestoreCategory(
            PortableRestoreCategory.GLAMOURS, R.id.restore_category_glamours,
            R.string.restore_category_glamours, R.string.restore_category_glamours_desc
        )
        bindPortableRestoreCategory(
            PortableRestoreCategory.ROLEPLAY, R.id.restore_category_roleplay,
            R.string.restore_category_roleplay, R.string.restore_category_roleplay_desc
        )
        bindPortableRestoreCategory(
            PortableRestoreCategory.PROFILE_IMAGES, R.id.restore_category_profile_images,
            R.string.restore_category_profile_images, R.string.restore_category_profile_images_desc
        )
        bindPortableRestoreCategory(
            PortableRestoreCategory.ACTIVATION_PROMPTS, R.id.restore_category_activation_prompts,
            R.string.restore_category_activation_prompts, R.string.restore_category_activation_prompts_desc
        )
        bindPortableRestoreCategory(
            PortableRestoreCategory.SYSTEM_PROMPTS, R.id.restore_category_system_prompts,
            R.string.restore_category_system_prompts, R.string.restore_category_system_prompts_desc
        )
        bindPortableRestoreCategory(
            PortableRestoreCategory.MODEL_ENDPOINT_SETTINGS, R.id.restore_category_model_settings,
            R.string.restore_category_model_settings, R.string.restore_category_model_settings_desc
        )
        bindPortableRestoreCategory(
            PortableRestoreCategory.SETTINGS, R.id.restore_category_settings,
            R.string.restore_category_settings, R.string.restore_category_settings_desc
        )
        bindPortableRestoreCategory(
            PortableRestoreCategory.MODEL_RULES, R.id.restore_category_model_rules,
            R.string.restore_category_model_rules, R.string.restore_category_model_rules_desc
        )
        bindPortableRestoreCategory(
            PortableRestoreCategory.MEMORIES, R.id.restore_category_memories,
            R.string.restore_category_memories, R.string.restore_category_memories_desc
        )
        bindPortableRestoreCategory(
            PortableRestoreCategory.LOREBOOKS, R.id.restore_category_lorebooks,
            R.string.restore_category_lorebooks, R.string.restore_category_lorebooks_desc
        )
    }

    private fun bindPortableRestoreCategory(
        category: PortableRestoreCategory,
        viewId: Int,
        title: Int,
        description: Int
    ) {
        findViewById<RestoreCategoryView>(viewId).also {
            it.bind(
                category,
                title,
                description,
                supportsMerge = portableCategorySupportsMerge(category),
                onSelectionChanged = if (category == PortableRestoreCategory.MODEL_ENDPOINT_SETTINGS) {
                    ::showModelCredentialsNote
                } else null
            )
            restoreCategoryViews[category] = it
            if (category == PortableRestoreCategory.MODEL_ENDPOINT_SETTINGS) {
                showModelCredentialsNote(it.isCategorySelected)
            }
        }
    }

    private fun showModelCredentialsNote(selected: Boolean) {
        modelCredentialsNote?.visibility = if (selected) View.VISIBLE else View.GONE
    }

    /** Collection categories own stable identities and support Merge. Keep
     * this exhaustive gate: a future category
     * cannot acquire Merge merely by being added to the enum. */
    private fun portableCategorySupportsMerge(category: PortableRestoreCategory): Boolean = when (category) {
        PortableRestoreCategory.CHATS,
        PortableRestoreCategory.GENERATED_IMAGES,
        PortableRestoreCategory.COMPANIONS,
        PortableRestoreCategory.GLAMOURS,
        PortableRestoreCategory.ROLEPLAY,
        PortableRestoreCategory.PROFILE_IMAGES,
        PortableRestoreCategory.ACTIVATION_PROMPTS,
        PortableRestoreCategory.SYSTEM_PROMPTS,
        PortableRestoreCategory.MODEL_ENDPOINT_SETTINGS,
        PortableRestoreCategory.MODEL_RULES,
        PortableRestoreCategory.MEMORIES,
        PortableRestoreCategory.LOREBOOKS -> true
        PortableRestoreCategory.SETTINGS -> false
    }

    @Suppress("DEPRECATION")
    private fun applyTheme() {
        // BackUp Options and Restore Options color their own header.
        if (isBackupOptionsPage || isRestoreOptionsPage) return
        ThemeManager.getThemeManager().applyTheme(this, isDarkThemeEnabled() && preferences?.getAmoledPitchBlack() == true)

        if (isDarkThemeEnabled() && preferences?.getAmoledPitchBlack() == true) {
            window.setBackgroundDrawableResource(R.color.amoled_window_background)
            if (Build.VERSION.SDK_INT <= 34) {
                window.navigationBarColor = ResourcesCompat.getColor(resources, R.color.amoled_window_background, theme)
                window.statusBarColor = ResourcesCompat.getColor(resources, R.color.amoled_accent_50, theme)
            }
            actionBar?.setBackgroundColor(ResourcesCompat.getColor(resources, R.color.amoled_accent_50, theme))
            btnBack?.backgroundTintList = ColorStateList.valueOf(ResourcesCompat.getColor(resources, R.color.amoled_accent_50, theme))
        } else {
            window.setBackgroundDrawable(SurfaceColors.SURFACE_0.getColor(this).toDrawable())
            if (Build.VERSION.SDK_INT <= 34) {
                window.navigationBarColor = SurfaceColors.SURFACE_0.getColor(this)
                window.statusBarColor = SurfaceColors.SURFACE_4.getColor(this)
            }
            actionBar?.setBackgroundColor(SurfaceColors.SURFACE_4.getColor(this))
            btnBack?.backgroundTintList = ColorStateList.valueOf(SurfaceColors.SURFACE_4.getColor(this))
        }
    }

    private fun initRestoreLogic() {
        btnPortableRestore?.setOnClickListener { beginPortableRestore() }
        val chatRestoreOptions = ChatRestorePreferences.options(this)
        switchRestoreChatAlwaysNewer?.isChecked = chatRestoreOptions.alwaysUseNewer
        switchRestoreChatKeepBoth?.isChecked = chatRestoreOptions.keepBothWhenOlderHasMore
        switchRestoreChatAlwaysNewer?.setOnCheckedChangeListener { _, enabled ->
            ChatRestorePreferences.setAlwaysUseNewer(this, enabled)
        }
        switchRestoreChatKeepBoth?.setOnCheckedChangeListener { _, enabled ->
            ChatRestorePreferences.setKeepBoth(this, enabled)
        }
        updateRestoreTypeLabel()
        btnRestoreType?.setOnClickListener { pickRestoreType() }
        btnRestoreDatabase?.setOnClickListener {
            showRestoreChoice(generalRestoreType, null)
        }

    }

    private fun initLogic() {
        if (isRestoreOptionsPage) {
            initRestoreLogic()
            return
        }
        if (isBackupOptionsPage) {
            initReadableSection()
            return
        }

        btnBack?.setOnClickListener { finish() }

        /* ---- 1. Backup Status: per-database inline recovery actions ---- */
        btnHealthRepairMemory?.setOnClickListener {
            runInlineRepair(BackupType.MEMORY)
        }
        btnHealthRevertMemory?.setOnClickListener {
            showRestoreChoice(BackupType.MEMORY, BackupType.MEMORY)
        }
        btnHealthRepairLorebook?.setOnClickListener {
            runInlineRepair(BackupType.LOREBOOK)
        }
        btnHealthRevertLorebook?.setOnClickListener {
            showRestoreChoice(BackupType.LOREBOOK, BackupType.LOREBOOK)
        }
        btnHealthRepairUserImage?.setOnClickListener {
            runInlineRepair(BackupType.USER_IMAGE)
        }
        btnHealthRevertUserImage?.setOnClickListener {
            showRestoreChoice(BackupType.USER_IMAGE, BackupType.USER_IMAGE)
        }

        /* ---- 2. Database Health ---- */
        btnCheckIntegrity?.setOnClickListener { onCheckIntegrity() }

        /* ---- Backup: Recovery Backup (manual) ---- */
        // The installation-bound v1 controls (btn_change_manual_location,
        // btn_create_backup) are hidden AND unwired: the old writer must not be
        // reachable from this screen (owner correction, July 22 2026). The v1
        // backend classes stay for the future automatic implementation.
        findViewById<View>(R.id.row_backup_options).setOnClickListener {
            startActivity(Intent(this, BackupOptionsActivity::class.java))
        }
        findViewById<View>(R.id.row_restore_options).setOnClickListener {
            startActivity(Intent(this, RestoreOptionsActivity::class.java))
        }

        /* ---- Backup: Human-Readable Chat Backup ---- */

        /* ---- Hidden legacy Portable Data Copy wiring ---- */
        btnPortableImport?.setOnClickListener {
            importSeedLauncher.launch(arrayOf("application/json", "text/*"))
        }
        // Temporary legacy conversion. Shown in every build until migration
        // is complete, but kept on its own screen and outside the permanent
        // Restore From Backup flow.
        btnLegacyConvert?.visibility = View.VISIBLE
        btnLegacyConvert?.setOnClickListener {
            startActivity(Intent(this, LegacyChatConverterActivity::class.java))
        }
        btnPortableExport?.setOnClickListener {
            if (!MemoryStore.isProvisioned(this)) {
                showNoticeDialog(getString(R.string.memory_not_provisioned_toast))
                return@setOnClickListener
            }
            val stamp = MemoryStore.nowIso().substring(0, 10)
            exportLauncher.launch("memory-export-$stamp.json")
        }

        /* ---- Hidden standalone Companion & Roleplay wiring ---- */
        btnCompanionDownload?.setOnClickListener { onCompanionDownload() }
        btnCompanionUpload?.setOnClickListener {
            companionImportLauncher.launch(arrayOf("*/*"))
        }

        /* ---- 8. Reset (bottom) ---- */
        btnReset?.setOnClickListener { showResetDialog() }

        refreshLocations()
        refreshBackupStatus()
        refreshStatusHistory()
    }

    /** A persistent notice the user dismisses — never a toast (owner rule). */
    private fun showNoticeDialog(message: String, title: String? = null) {
        if (isFinishing) return
        val b = MaterialAlertDialogBuilder(this, R.style.App_MaterialAlertDialog)
            .setMessage(message)
            .setPositiveButton(R.string.btn_ok) { _, _ -> }
        if (title != null) b.setTitle(title)
        b.show()
    }

    @Deprecated("Back is deliberately blocked only during a database mutation")
    override fun onBackPressed() {
        if (nonCancelableDatabaseOperation) return
        super.onBackPressed()
    }

    /* ------------------------------ database repair + restore ------------------------------ */

    private enum class RestoreSource { CURRENT, FILE, FOLDER }

    private data class InlineViews(
        val outer: LinearLayout?,
        val buttons: LinearLayout?,
        val progress: LinearLayout?,
        val spinner: CircularProgressIndicator?,
        val text: TextView?,
        val repair: MaterialButton?,
        val restore: MaterialButton?
    )

    private fun inlineViews(type: BackupType): InlineViews = when (type) {
        BackupType.MEMORY -> InlineViews(
            healthActionsMemory, healthButtonsMemory, healthProgressMemory,
            healthSpinnerMemory, healthProgressTextMemory,
            btnHealthRepairMemory, btnHealthRevertMemory
        )
        BackupType.LOREBOOK -> InlineViews(
            healthActionsLorebook, healthButtonsLorebook, healthProgressLorebook,
            healthSpinnerLorebook, healthProgressTextLorebook,
            btnHealthRepairLorebook, btnHealthRevertLorebook
        )
        BackupType.USER_IMAGE -> InlineViews(
            healthActionsUserImage, healthButtonsUserImage, healthProgressUserImage,
            healthSpinnerUserImage, healthProgressTextUserImage,
            btnHealthRepairUserImage, btnHealthRevertUserImage
        )
        BackupType.CHATS -> InlineViews(null, null, null, null, null, null, null)
    }

    private fun restoreTypeLabel(type: BackupType): String = getString(
        when (type) {
            BackupType.MEMORY -> R.string.restore_type_memory
            BackupType.LOREBOOK -> R.string.restore_type_lorebook
            BackupType.USER_IMAGE -> R.string.restore_type_user_image
            BackupType.CHATS -> R.string.backup_type_chats
        }
    )

    private fun applyInlineState(type: BackupType) {
        if (type == BackupType.CHATS) return
        val views = inlineViews(type)
        val degraded = DatabaseHealthState.isDegraded(this, type)
        val message = inlineMessages[type]
        val busy = type in inlineBusy
        val completed = type in inlineCompleted
        views.outer?.visibility = if (degraded || message != null) View.VISIBLE else View.GONE
        views.buttons?.visibility = if (degraded && !completed) View.VISIBLE else View.GONE
        views.repair?.isEnabled = !busy && !restoreFlowActive
        views.restore?.isEnabled = !busy && !restoreFlowActive
        views.progress?.visibility = if (message != null) View.VISIBLE else View.GONE
        views.spinner?.visibility = if (busy) View.VISIBLE else View.GONE
        views.text?.text = message
    }

    private fun setRestoreStatus(
        inlineType: BackupType?,
        message: String?,
        busy: Boolean,
        completed: Boolean = false
    ) {
        if (inlineType != null) {
            if (message == null) inlineMessages.remove(inlineType) else inlineMessages[inlineType] = message
            if (busy) inlineBusy.add(inlineType) else inlineBusy.remove(inlineType)
            if (completed) inlineCompleted.add(inlineType)
            applyInlineState(inlineType)
        } else {
            restoreProgress?.visibility = if (message != null) View.VISIBLE else View.GONE
            restoreSpinner?.visibility = if (busy) View.VISIBLE else View.GONE
            restoreProgressText?.text = message
            btnRestoreDatabase?.isEnabled = !busy && !restoreFlowActive
            btnRestoreType?.isEnabled = !busy && !restoreFlowActive
        }
    }

    private fun setRestoreFlowActive(active: Boolean) {
        restoreFlowActive = active
        btnPortableRestore?.isEnabled = !active
        switchRestoreChatAlwaysNewer?.isEnabled = !active
        switchRestoreChatKeepBoth?.isEnabled = !active
        btnRestoreDatabase?.isEnabled = !active
        btnRestoreType?.isEnabled = !active
        DatabaseHealthState.databaseTypes.forEach { applyInlineState(it) }
    }

    private fun setDatabaseMutationRunning(running: Boolean) {
        nonCancelableDatabaseOperation = running
        btnBack?.isEnabled = !running
    }

    private fun runInlineRepair(type: BackupType) {
        if (type in inlineBusy || restoreFlowActive) return
        setRestoreFlowActive(true)
        setDatabaseMutationRunning(true)
        setRestoreStatus(type, getString(R.string.restore_repair_running), busy = true)
        runOffThread {
            val outcome = DatabaseRepairManager.attemptRepair(applicationContext, type)
            runOnUiThread {
                setDatabaseMutationRunning(false)
                setRestoreFlowActive(false)
                StartupHealth.setIntegrityCheckPending(this, DatabaseHealthState.anyDegraded(this))
                if (outcome.ok) {
                    setRestoreStatus(
                        type, getString(R.string.restore_repair_success),
                        busy = false, completed = true
                    )
                } else {
                    setRestoreStatus(type, getString(R.string.restore_repair_failed), busy = false)
                }
                refreshBackupStatus()
            }
        }
    }

    private fun updateRestoreTypeLabel() {
        btnRestoreType?.text = restoreTypeLabel(generalRestoreType)
    }

    private fun pickRestoreType() {
        if (restoreFlowActive) return
        val anchor = btnRestoreType ?: return
        val types = arrayOf(BackupType.MEMORY, BackupType.LOREBOOK, BackupType.USER_IMAGE)
        showFieldDropdown(anchor, types.map { restoreTypeLabel(it) }) { position ->
            generalRestoreType = types[position]
            updateRestoreTypeLabel()
        }
    }

    private fun showRestoreChoice(type: BackupType, inlineType: BackupType?) {
        if (restoreFlowActive) return
        setRestoreFlowActive(true)
        pendingRestoreType = type
        pendingRestoreInlineType = inlineType
        MaterialAlertDialogBuilder(this, R.style.App_MaterialAlertDialog)
            .setTitle(getString(R.string.restore_database))
            .setMessage(R.string.restore_dialog_body)
            .setPositiveButton(R.string.health_btn_revert) { _, _ ->
                prepareLastGood(type, inlineType)
            }
            .setNeutralButton(R.string.restore_choose_another) { _, _ ->
                showChooseRestoreSource(type, inlineType)
            }
            .setNegativeButton(R.string.btn_cancel) { _, _ -> endRestoreSelection() }
            .setOnCancelListener { endRestoreSelection() }
            .show()
    }

    private fun showChooseRestoreSource(type: BackupType, inlineType: BackupType?) {
        pendingRestoreType = type
        pendingRestoreInlineType = inlineType
        MaterialAlertDialogBuilder(this, R.style.App_MaterialAlertDialog)
            .setTitle(R.string.restore_choose_source_title)
            .setMessage(R.string.restore_dialog_body)
            .setPositiveButton(R.string.restore_choose_file) { _, _ ->
                restoreFilePicker.launch(arrayOf("*/*"))
            }
            .setNeutralButton(R.string.restore_choose_folder) { _, _ ->
                restoreFolderPicker.launch(null)
            }
            .setNegativeButton(R.string.btn_cancel) { _, _ -> endRestoreSelection() }
            .setOnCancelListener { endRestoreSelection() }
            .show()
    }

    private fun prepareLastGood(type: BackupType, inlineType: BackupType?) {
        setRestoreStatus(inlineType, getString(R.string.restore_finding_backup), busy = true)
        runOffThread {
            val result = DatabaseRestoreManager.prepareLastGood(applicationContext, type)
            runOnUiThread { handlePrepareResult(result, RestoreSource.CURRENT, inlineType) }
        }
    }

    /* ---- Unified portable restore ---- */

    private fun beginPortableRestore() {
        if (restoreFlowActive) return
        val requested = restoreCategoryViews.mapNotNull { (category, view) ->
            if (view.isCategorySelected) {
                PortableRestoreSelectionPlan.Selection(category, view.selectedMode)
            } else null
        }
        if (requested.isEmpty()) {
            showNoticeDialog(getString(R.string.portable_restore_select_category))
            return
        }
        if (UnifiedPortableRestore.journalRoot(applicationContext).exists()) {
            finishPortableRestoreFlow()
            PortableRestoreRecoveryFlow.showIfPending(this)
            return
        }
        setRestoreFlowActive(true)
        setRestoreStatus(null, getString(R.string.restore_checking_backup), busy = true)
        pendingPortableRestore = PendingPortableRestore(
            packageFile = File(cacheDir, "pending"),
            decodeRoot = File(cacheDir, "pending"),
            requested = requested,
            inspection = PortablePackage.Inspection("", "", "", "", "", null, false),
            chatOptions = ChatRestorePreferences.options(this)
        )
        portableRestoreFilePicker.launch(arrayOf("application/zip", "application/octet-stream", "*/*"))
    }

    private fun inspectPortableRestore(uri: Uri) {
        val requested = pendingPortableRestore?.requested ?: return finishPortableRestoreFlow()
        runOffThread {
            val root = try { PortableStaging.newRunDir(applicationContext) } catch (_: Exception) { null }
            val packageFile = root?.let { File(it, "recovery-backup.sgbak") }
            val copied = root != null && packageFile != null && copyPortablePackage(uri, packageFile)
            val inspected = if (copied) PortablePackage.inspect(packageFile!!) else null
            runOnUiThread {
                if (root == null || packageFile == null || inspected !is PortablePackage.InspectResult.Ok) {
                    PortableStaging.delete(root)
                    // A known header problem names its own cause; only an
                    // unreadable copy falls back to the damaged message.
                    showPortableFailure(
                        if (inspected is PortablePackage.InspectResult.Invalid) {
                            portableErrorMessage(inspected.error)
                        } else getString(R.string.backup_err_damaged)
                    )
                    return@runOnUiThread
                }
                pendingPortableRestore = PendingPortableRestore(
                    packageFile,
                    root,
                    requested,
                    inspected.inspection,
                    pendingPortableRestore?.chatOptions ?: ChatRestorePreferences.options(this)
                )
                if (inspected.inspection.protection == PortablePackageFormat.PROTECTION_NONE) {
                    decodePortableRestore(secret = ByteArray(0), password = null)
                } else {
                    setRestoreStatus(null, null, busy = false)
                    showPortableUnlockChoices()
                }
            }
        }
    }

    private fun copyPortablePackage(uri: Uri, destination: File): Boolean {
        return try {
            var total = 0L
            contentResolver.openInputStream(uri)?.use { input ->
                destination.outputStream().buffered().use { output ->
                    val buffer = ByteArray(64 * 1024)
                    while (true) {
                        val count = input.read(buffer)
                        if (count < 0) break
                        total += count
                        if (total > PackageCrypto.MAX_PACKAGE_BYTES) return false
                        output.write(buffer, 0, count)
                    }
                }
            } ?: return false
            PackageCrypto.withinSizeCap(destination)
        } catch (_: Exception) {
            false
        }
    }

    private fun showPortableUnlockChoices(coordinatorVersion: Long? = null) {
        val inspection = pendingPortableRestore?.inspection
            ?: UnifiedPortableRestoreCoordinator.inspection()
            ?: return if (coordinatorVersion != null) {
                showCurrentRestoreState()
            } else {
                finishPortableRestoreFlow()
            }
        if (isFinishing) return
        val choices = ArrayList<Pair<String, () -> Unit>>()
        choices.add(getString(R.string.portable_unlock_code) to {
            showPortableRecoveryCode(coordinatorVersion)
        })
        choices.add(getString(R.string.portable_unlock_key_file) to {
            pendingPortableUnlockVersion = coordinatorVersion
            portableRecoveryKeyPicker.launch(arrayOf("application/json", "text/*", "*/*"))
        })
        if (inspection.hasPasswordSlot) {
            choices.add(getString(R.string.portable_unlock_password) to {
                showPortablePassword(coordinatorVersion)
            })
        }
        MaterialAlertDialogBuilder(this, R.style.App_MaterialAlertDialog)
            .setTitle(R.string.portable_unlock_title)
            .setMessage(R.string.portable_unlock_message)
            .setItems(choices.map { it.first }.toTypedArray()) { _, which -> choices[which].second() }
            .setNegativeButton(R.string.btn_cancel) { _, _ ->
                cancelPortableUnlockFlow(coordinatorVersion)
            }
            .setOnCancelListener { cancelPortableUnlockFlow(coordinatorVersion) }
            .show()
    }

    private fun showPortableRecoveryCode(coordinatorVersion: Long?) {
        val input = EditText(this).apply {
            hint = getString(R.string.restore_recovery_code_hint)
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
            setSingleLine(false)
            setPadding(UiAppearance.pixels(this@MemoryBackupRestoreActivity.resources, R.dimen.preserved_runtime_memory_backup_restore_activity_padding_3), UiAppearance.pixels(this@MemoryBackupRestoreActivity.resources, R.dimen.preserved_runtime_memory_backup_restore_activity_padding_4), UiAppearance.pixels(this@MemoryBackupRestoreActivity.resources, R.dimen.preserved_runtime_memory_backup_restore_activity_padding_5), UiAppearance.pixels(this@MemoryBackupRestoreActivity.resources, R.dimen.preserved_runtime_memory_backup_restore_activity_padding_6))
        }
        MaterialAlertDialogBuilder(this, R.style.App_MaterialAlertDialog)
            .setTitle(R.string.restore_recovery_code_title)
            .setView(input)
            .setPositiveButton(R.string.portable_unlock_action) { _, _ ->
                when (val decoded = RecoveryCode.decode(input.text?.toString().orEmpty())) {
                    is RecoveryCode.DecodeResult.Ok ->
                        decodePortableRestore(decoded.secret, null, coordinatorVersion)
                    RecoveryCode.DecodeResult.Mistyped -> showPortableUnlockError(
                        getString(R.string.backup_err_mistyped_code), coordinatorVersion
                    )
                }
            }
            .setNegativeButton(R.string.btn_cancel) { _, _ ->
                showPortableUnlockChoices(coordinatorVersion)
            }
            .setOnCancelListener { showPortableUnlockChoices(coordinatorVersion) }
            .show()
    }

    private fun showPortablePassword(coordinatorVersion: Long?) {
        val input = EditText(this).apply {
            hint = getString(R.string.portable_password_hint)
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
            setSingleLine(true)
            setPadding(UiAppearance.pixels(this@MemoryBackupRestoreActivity.resources, R.dimen.preserved_runtime_memory_backup_restore_activity_padding_7), UiAppearance.pixels(this@MemoryBackupRestoreActivity.resources, R.dimen.preserved_runtime_memory_backup_restore_activity_padding_8), UiAppearance.pixels(this@MemoryBackupRestoreActivity.resources, R.dimen.preserved_runtime_memory_backup_restore_activity_padding_9), UiAppearance.pixels(this@MemoryBackupRestoreActivity.resources, R.dimen.preserved_runtime_memory_backup_restore_activity_padding_10))
        }
        MaterialAlertDialogBuilder(this, R.style.App_MaterialAlertDialog)
            .setTitle(R.string.portable_password_title)
            .setView(input)
            .setPositiveButton(R.string.portable_unlock_action) { _, _ ->
                decodePortableRestore(
                    null, input.text?.toString().orEmpty().toCharArray(), coordinatorVersion
                )
            }
            .setNegativeButton(R.string.btn_cancel) { _, _ ->
                showPortableUnlockChoices(coordinatorVersion)
            }
            .setOnCancelListener { showPortableUnlockChoices(coordinatorVersion) }
            .show()
    }

    private fun unlockPortableWithKeyFile(uri: Uri, coordinatorVersion: Long?) {
        runOffThread {
            val text = try {
                contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
            } catch (_: Exception) { null }
            val parsed = text?.let(RecoveryKeyFile::parse)
            runOnUiThread {
                if (parsed is RecoveryKeyFile.ParseResult.Ok) {
                    decodePortableRestore(parsed.secret, null, coordinatorVersion)
                } else {
                    showPortableUnlockError(
                        getString(R.string.portable_key_file_invalid), coordinatorVersion
                    )
                }
            }
        }
    }

    private fun decodePortableRestore(
        secret: ByteArray?,
        password: CharArray?,
        coordinatorVersion: Long? = null
    ) {
        val unlock = if (password != null) {
            UnifiedPortableRestoreCoordinator.UnlockMaterial.Password(password)
        } else {
            UnifiedPortableRestoreCoordinator.UnlockMaterial.Secret(secret ?: ByteArray(0))
        }
        secret?.fill(0)
        password?.fill('\u0000')
        val pending = pendingPortableRestore
        if (pending != null) {
            when (val begin = UnifiedPortableRestoreCoordinator.beginDetailed(
                    pending.packageFile,
                    pending.decodeRoot,
                    pending.requested,
                    pending.inspection,
                    unlock,
                    pending.chatOptions
                )
            ) {
                UnifiedPortableRestoreCoordinator.BeginResult.Started ->
                    pendingPortableRestore = null
                UnifiedPortableRestoreCoordinator.BeginResult.AlreadyInProgress -> {
                    pendingPortableRestore = null
                    PortableStaging.delete(pending.decodeRoot)
                    showRestoreAlreadyInProgress()
                    renderCoordinatorState(UnifiedPortableRestoreCoordinator.snapshot())
                    return
                }
                UnifiedPortableRestoreCoordinator.BeginResult.ExistingResult -> {
                    pendingPortableRestore = null
                    PortableStaging.delete(pending.decodeRoot)
                    showCurrentRestoreState()
                    return
                }
                is UnifiedPortableRestoreCoordinator.BeginResult.InvalidRequest -> {
                    val message = when (begin.reason) {
                        UnifiedPortableRestoreCoordinator.InvalidRequestReason.NO_CATEGORIES ->
                            R.string.portable_restore_no_categories
                        UnifiedPortableRestoreCoordinator.InvalidRequestReason.BACKUP_UNAVAILABLE ->
                            R.string.portable_restore_backup_unavailable
                        UnifiedPortableRestoreCoordinator.InvalidRequestReason.TEMPORARY_FILES_UNAVAILABLE ->
                            R.string.portable_restore_temporary_files_unavailable
                    }
                    showPortableCouldNotStart(getString(message))
                    return
                }
            }
        } else if (!UnifiedPortableRestoreCoordinator.retryUnlock(unlock, coordinatorVersion)) {
            showCurrentRestoreState()
            return
        }
        if (!startUnifiedRestoreService()) return
        setRestoreFlowActive(true)
        setRestoreStatus(null, getString(R.string.restore_checking_backup), busy = true)
    }

    private fun showFolderCollision(
        collision: ChatMergePlanner.FolderCollision,
        coordinatorVersion: Long
    ) {
        MaterialAlertDialogBuilder(this, R.style.App_MaterialAlertDialog)
            .setTitle(R.string.portable_folder_collision_title)
            .setMessage(getString(R.string.portable_folder_collision_message, collision.backupFolder.name))
            .setPositiveButton(R.string.portable_folder_create_new) { _, _ ->
                showNewFolderName(collision, coordinatorVersion)
            }
            .setNegativeButton(R.string.portable_folder_merge) { _, _ ->
                continueAfterFolderDecision(
                    collision,
                    ChatMergePlanner.FolderResolution.MergeInto(collision.currentFolder.id),
                    coordinatorVersion
                )
            }
            .setNeutralButton(R.string.btn_cancel) { _, _ ->
                cancelCoordinatorRestore(coordinatorVersion)
            }
            .setOnCancelListener { cancelCoordinatorRestore(coordinatorVersion) }
            .show()
    }

    private fun showChatCollision(
        collision: ChatMergePlanner.ChatCollision,
        coordinatorVersion: Long
    ) {
        val content = layoutInflater.inflate(R.layout.dialog_chat_restore_conflict, null)
        content.findViewById<TextView>(R.id.chat_restore_current_title).text =
            displayChatRestoreTitle(collision.current)
        content.findViewById<TextView>(R.id.chat_restore_incoming_title).text =
            displayChatRestoreTitle(collision.incoming)
        content.findViewById<TextView>(R.id.chat_restore_current_details).text =
            chatRestoreDetails(collision.currentChangedAt, collision.current.messageCount)
        content.findViewById<TextView>(R.id.chat_restore_incoming_details).text =
            chatRestoreDetails(collision.incomingChangedAt, collision.incoming.messageCount)

        val dialog = MaterialAlertDialogBuilder(this, R.style.App_MaterialAlertDialog)
            .setTitle(R.string.portable_chat_collision_title)
            .setView(content)
            .setCancelable(false)
            .create()
        content.findViewById<MaterialButton>(R.id.chat_restore_preview_current).setOnClickListener {
            showChatRestorePreview(
                getString(R.string.portable_chat_current_version),
                collision.current
            )
        }
        content.findViewById<MaterialButton>(R.id.chat_restore_preview_incoming).setOnClickListener {
            showChatRestorePreview(
                getString(R.string.portable_chat_incoming_version),
                collision.incoming
            )
        }
        content.findViewById<MaterialButton>(R.id.chat_restore_keep_current).setOnClickListener {
            dialog.dismiss()
            continueAfterChatDecision(
                collision, ChatMergePlanner.ChatResolution.KeepCurrent, coordinatorVersion
            )
        }
        content.findViewById<MaterialButton>(R.id.chat_restore_use_incoming).setOnClickListener {
            dialog.dismiss()
            continueAfterChatDecision(
                collision, ChatMergePlanner.ChatResolution.UseIncoming, coordinatorVersion
            )
        }
        content.findViewById<MaterialButton>(R.id.chat_restore_keep_both_action).setOnClickListener {
            dialog.dismiss()
            continueAfterChatDecision(
                collision, ChatMergePlanner.ChatResolution.KeepBoth, coordinatorVersion
            )
        }
        content.findViewById<MaterialButton>(R.id.chat_restore_cancel).setOnClickListener {
            dialog.dismiss()
            cancelCoordinatorRestore(coordinatorVersion)
        }
        dialog.show()
    }

    private fun displayChatRestoreTitle(chat: org.teslasoft.assistant.preferences.backup.portable.ChatLogicalImportPlan.ChatPlan): String {
        val title = chat.listRow["name"].orEmpty()
        return if (title.contains("_autoname_")) getString(R.string.label_untitled_chat) else title
    }

    private fun chatRestoreDetails(changedAt: Long, messageCount: Int): String {
        val time = if (changedAt > 0L) {
            SimpleDateFormat("MMM d, yyyy h:mm a", Locale.getDefault()).format(Date(changedAt))
        } else getString(R.string.portable_chat_change_time_unknown)
        return getString(R.string.portable_chat_version_details, time, messageCount)
    }

    private fun showChatRestorePreview(
        version: String,
        chat: org.teslasoft.assistant.preferences.backup.portable.ChatLogicalImportPlan.ChatPlan
    ) {
        val messages = try { JSONArray(chat.messagesJson) } catch (_: Exception) { JSONArray() }
        val preview = StringBuilder()
        var shortened = false
        for (index in 0 until messages.length()) {
            val message = messages.optJSONObject(index) ?: continue
            val speaker = if (message.optBoolean("isBot", false)) "Assistant" else "You"
            val text = message.optString("message", "")
            val addition = "$speaker\n$text\n\n"
            if (preview.length + addition.length > CHAT_PREVIEW_CHARACTER_LIMIT) {
                shortened = true
                break
            }
            preview.append(addition)
        }
        if (shortened) preview.append(getString(R.string.portable_chat_preview_shortened))
        MaterialAlertDialogBuilder(this, R.style.App_MaterialAlertDialog)
            .setTitle(getString(R.string.portable_chat_preview_title, version))
            .setMessage(preview.toString())
            .setPositiveButton(R.string.btn_ok, null)
            .show()
    }

    private fun showNewFolderName(
        collision: ChatMergePlanner.FolderCollision,
        coordinatorVersion: Long
    ) {
        val input = EditText(this).apply {
            hint = getString(R.string.portable_folder_name_hint)
            setText(getString(R.string.portable_folder_restored_name, collision.backupFolder.name))
            inputType = InputType.TYPE_CLASS_TEXT
            setSingleLine(true)
            setPadding(UiAppearance.pixels(this@MemoryBackupRestoreActivity.resources, R.dimen.preserved_runtime_memory_backup_restore_activity_padding_11), UiAppearance.pixels(this@MemoryBackupRestoreActivity.resources, R.dimen.preserved_runtime_memory_backup_restore_activity_padding_12), UiAppearance.pixels(this@MemoryBackupRestoreActivity.resources, R.dimen.preserved_runtime_memory_backup_restore_activity_padding_13), UiAppearance.pixels(this@MemoryBackupRestoreActivity.resources, R.dimen.preserved_runtime_memory_backup_restore_activity_padding_14))
        }
        val dialog = MaterialAlertDialogBuilder(this, R.style.App_MaterialAlertDialog)
            .setTitle(R.string.portable_folder_name_title)
            .setView(input)
            .setPositiveButton(R.string.portable_folder_create, null)
            .setNegativeButton(R.string.btn_cancel) { _, _ ->
                showFolderCollision(collision, coordinatorVersion)
            }
            .setOnCancelListener { showFolderCollision(collision, coordinatorVersion) }
            .create()
        dialog.setOnShowListener {
            dialog.getButton(DialogInterface.BUTTON_POSITIVE).setOnClickListener {
                if (UnifiedPortableRestoreCoordinator.snapshot().version != coordinatorVersion) {
                    dialog.dismiss()
                    showCurrentRestoreState()
                    return@setOnClickListener
                }
                val name = input.text?.toString().orEmpty().trim()
                when {
                    name.isBlank() -> input.error = getString(R.string.portable_folder_blank)
                    portableCoordinatorFolderNameAlreadyUsed(name) ->
                        input.error = getString(R.string.portable_folder_duplicate)
                    else -> {
                        runOffThread {
                            val duplicate = currentFolderNameAlreadyUsed(name)
                            runOnUiThread {
                                if (isFinishing || !dialog.isShowing) return@runOnUiThread
                                if (UnifiedPortableRestoreCoordinator.snapshot().version != coordinatorVersion) {
                                    dialog.dismiss()
                                    showCurrentRestoreState()
                                    return@runOnUiThread
                                }
                                if (duplicate) {
                                    input.error = getString(R.string.portable_folder_duplicate)
                                } else {
                                    dialog.dismiss()
                                    continueAfterFolderDecision(
                                        collision,
                                        ChatMergePlanner.FolderResolution.CreateNew(name),
                                        coordinatorVersion
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
        dialog.show()
    }

    private fun portableCoordinatorFolderNameAlreadyUsed(
        proposedName: String
    ): Boolean {
        val normalized = proposedName.trim().lowercase(Locale.ROOT)
        return UnifiedPortableRestoreCoordinator.folderResolutions().values.any {
                it is ChatMergePlanner.FolderResolution.CreateNew &&
                    it.name.trim().lowercase(Locale.ROOT) == normalized
            }
    }

    /** Called only from [runOffThread]. */
    private fun currentFolderNameAlreadyUsed(proposedName: String): Boolean {
        val normalized = proposedName.trim().lowercase(Locale.ROOT)
        val snapshot = ChatNavigationRepository.get(applicationContext).snapshot()
        return snapshot is ChatNavigationResult.Success && snapshot.value.folders.any {
            it.folder.name.trim().lowercase(Locale.ROOT) == normalized
        }
    }

    private fun showPortableConfirmation(
        selections: List<PortableRestoreSelectionPlan.Selection>,
        coordinatorVersion: Long
    ) {
        val categories = selections.joinToString(", ") { portableCategoryName(it.category) }
        val modes = selections.map { it.mode }.distinct()
        val message = when {
            modes.size > 1 -> getString(R.string.portable_confirm_mixed) + "\n\n" +
                getString(R.string.portable_confirm_categories, categories)
            modes.single() == org.teslasoft.assistant.preferences.backup.portable.PortableRestoreMode.REPLACE ->
                getString(R.string.portable_confirm_replace, categories)
            else -> getString(R.string.portable_confirm_merge, categories)
        }
        MaterialAlertDialogBuilder(this, R.style.App_MaterialAlertDialog)
            .setTitle(R.string.portable_confirm_title)
            .setMessage(message)
            .setPositiveButton(R.string.health_btn_restore) { _, _ ->
                if (UnifiedPortableRestoreCoordinator.confirm(coordinatorVersion)) {
                    startUnifiedRestoreService()
                } else showCurrentRestoreState()
            }
            .setNegativeButton(R.string.btn_cancel) { _, _ ->
                cancelCoordinatorRestore(coordinatorVersion)
            }
            .setOnCancelListener { cancelCoordinatorRestore(coordinatorVersion) }
            .show()
    }

    private fun continueAfterFolderDecision(
        collision: ChatMergePlanner.FolderCollision,
        resolution: ChatMergePlanner.FolderResolution,
        coordinatorVersion: Long
    ) {
        if (UnifiedPortableRestoreCoordinator.resolveFolder(
                collision.backupFolder.id, resolution, coordinatorVersion
            )
        ) startUnifiedRestoreService()
        else showCurrentRestoreState()
    }

    private fun continueAfterChatDecision(
        collision: ChatMergePlanner.ChatCollision,
        resolution: ChatMergePlanner.ChatResolution,
        coordinatorVersion: Long
    ) {
        if (UnifiedPortableRestoreCoordinator.resolveChat(
                collision.incoming.chatId, resolution, coordinatorVersion
            )
        ) {
            startUnifiedRestoreService()
        } else showCurrentRestoreState()
    }

    /**
     * Asks Android for the restore service. A refusal cancels the restore
     * only when it has not begun applying, is written to the Error Log, and
     * is shown by [renderCoordinatorState]. True when the start was requested.
     */
    private fun startUnifiedRestoreService(): Boolean =
        when (val start = RestoreForegroundService.startUnified(applicationContext)) {
            RestoreForegroundService.StartResult.Requested -> true
            is RestoreForegroundService.StartResult.Refused -> {
                RestoreForegroundService.unifiedStartFailed(this, start.error)
                // A restore still applying is not cancelled; its own state stays on screen.
                renderCoordinatorState(UnifiedPortableRestoreCoordinator.snapshot())
                false
            }
        }

    /** An outdated dialog closes and the screen shows what the restoration is doing now. */
    private fun showCurrentRestoreState() {
        val current = UnifiedPortableRestoreCoordinator.snapshot()
        if (current is UnifiedPortableRestoreCoordinator.State.Idle) {
            finishPortableRestoreFlow()
            MaterialAlertDialogBuilder(this, R.style.App_MaterialAlertDialog)
                .setTitle(R.string.portable_restore_ended_title)
                .setMessage(R.string.portable_restore_ended_message)
                .setPositiveButton(R.string.btn_ok, null)
                .show()
        } else {
            renderedPortableCoordinatorVersion = -1L
            renderCoordinatorState(current)
        }
    }

    private fun showRestoreAlreadyInProgress() {
        MaterialAlertDialogBuilder(this, R.style.App_MaterialAlertDialog)
            .setTitle(R.string.portable_restore_in_progress_title)
            .setMessage(R.string.portable_restore_in_progress)
            .setPositiveButton(R.string.btn_ok, null)
            .show()
    }

    private fun cancelCoordinatorRestore(expectedVersion: Long? = null) {
        if (UnifiedPortableRestoreCoordinator.cancel(expectedVersion)) {
            finishPortableRestoreFlow()
        } else {
            showCurrentRestoreState()
        }
    }

    private fun cancelPortableUnlockFlow(expectedVersion: Long? = null) {
        if (expectedVersion != null &&
            UnifiedPortableRestoreCoordinator.snapshot().version != expectedVersion
        ) {
            showCurrentRestoreState()
            return
        }
        if (UnifiedPortableRestoreCoordinator.isActive()) {
            cancelCoordinatorRestore(expectedVersion)
        }
        else finishPortableRestoreFlow()
    }

    private fun renderCoordinatorState(
        state: UnifiedPortableRestoreCoordinator.State
    ) {
        if (isFinishing || state.version == renderedPortableCoordinatorVersion) return
        renderedPortableCoordinatorVersion = state.version
        when (state) {
            is UnifiedPortableRestoreCoordinator.State.Idle -> finishPortableRestoreFlow()
            is UnifiedPortableRestoreCoordinator.State.Progress -> {
                setRestoreFlowActive(true)
                val applying = state.phase ==
                    UnifiedPortableRestoreCoordinator.ProgressPhase.APPLYING ||
                    state.phase == UnifiedPortableRestoreCoordinator.ProgressPhase.RESTARTING
                setDatabaseMutationRunning(applying)
                setRestoreStatus(
                    null,
                    getString(if (applying) R.string.portable_restore_progress
                    else R.string.restore_checking_backup),
                    busy = true
                )
            }
            is UnifiedPortableRestoreCoordinator.State.UnlockFailed -> {
                setDatabaseMutationRunning(false)
                setRestoreStatus(null, null, busy = false)
                showPortableUnlockError(portableErrorMessage(state.error), state.version)
            }
            is UnifiedPortableRestoreCoordinator.State.MissingCategories -> {
                setDatabaseMutationRunning(false)
                setRestoreStatus(null, null, busy = false)
                val names = state.missing.joinToString(", ", transform = ::portableCategoryName)
                MaterialAlertDialogBuilder(this, R.style.App_MaterialAlertDialog)
                    .setTitle(R.string.portable_missing_title)
                    .setMessage(getString(R.string.portable_missing_message, names))
                    .setPositiveButton(R.string.portable_restore_available) { _, _ ->
                        if (UnifiedPortableRestoreCoordinator.restoreAvailableCategories(state.version)) {
                            startUnifiedRestoreService()
                        } else showCurrentRestoreState()
                    }
                    .setNegativeButton(R.string.btn_cancel) { _, _ ->
                        cancelCoordinatorRestore(state.version)
                    }
                    .setOnCancelListener { cancelCoordinatorRestore(state.version) }
                    .show()
            }
            is UnifiedPortableRestoreCoordinator.State.FolderDecision -> {
                setDatabaseMutationRunning(false)
                setRestoreStatus(null, null, busy = false)
                showFolderCollision(state.collision, state.version)
            }
            is UnifiedPortableRestoreCoordinator.State.ChatDecision -> {
                setDatabaseMutationRunning(false)
                setRestoreStatus(null, null, busy = false)
                showChatCollision(state.collision, state.version)
            }
            is UnifiedPortableRestoreCoordinator.State.Confirmation -> {
                setDatabaseMutationRunning(false)
                setRestoreStatus(null, null, busy = false)
                showPortableConfirmation(state.selections, state.version)
            }
            is UnifiedPortableRestoreCoordinator.State.Terminal -> {
                setDatabaseMutationRunning(false)
                setRestoreFlowActive(false)
                setRestoreStatus(null, null, busy = false)
                refreshBackupStatus()
                PortableRestoreOutcomeFlow.showIfPending(this)
            }
            is UnifiedPortableRestoreCoordinator.State.StartFailed -> {
                showPortableStartFailure(
                    getString(PortableRestoreScreenRule.startFailureMessage(state.androidRefused))
                )
                val app = applicationContext
                val version = state.version
                // After this render returns, so the coordinator's observers are not re-entered.
                Handler(Looper.getMainLooper()).post {
                    if (UnifiedPortableRestoreCoordinator.startFailureShown(version)) {
                        try {
                            Logger.log(app, "crash", RestoreServiceStartFailure.TAG, "info", RestoreServiceStartFailure.SHOWN)
                        } catch (_: Throwable) { /* the message was shown */ }
                    }
                }
            }
        }
    }

    private fun portableCategoryName(category: PortableRestoreCategory): String = getString(when (category) {
        PortableRestoreCategory.CHATS -> R.string.restore_category_chats
        PortableRestoreCategory.GENERATED_IMAGES -> R.string.restore_category_generated_images
        PortableRestoreCategory.COMPANIONS -> R.string.restore_category_companions
        PortableRestoreCategory.GLAMOURS -> R.string.restore_category_glamours
        PortableRestoreCategory.ROLEPLAY -> R.string.restore_category_roleplay
        PortableRestoreCategory.PROFILE_IMAGES -> R.string.restore_category_profile_images
        PortableRestoreCategory.ACTIVATION_PROMPTS -> R.string.restore_category_activation_prompts
        PortableRestoreCategory.SYSTEM_PROMPTS -> R.string.restore_category_system_prompts
        PortableRestoreCategory.MODEL_ENDPOINT_SETTINGS -> R.string.restore_category_model_settings
        PortableRestoreCategory.SETTINGS -> R.string.restore_category_settings
        PortableRestoreCategory.MODEL_RULES -> R.string.restore_category_model_rules
        PortableRestoreCategory.MEMORIES -> R.string.restore_category_memories
        PortableRestoreCategory.LOREBOOKS -> R.string.restore_category_lorebooks
    })

    private fun portableErrorMessage(error: PortablePackageFormat.RestoreError): String = getString(when (error) {
        PortablePackageFormat.RestoreError.MISTYPED_CODE -> R.string.backup_err_mistyped_code
        PortablePackageFormat.RestoreError.WRONG_KEY_OR_HEADER -> R.string.backup_err_wrong_key_or_header
        PortablePackageFormat.RestoreError.UNSUPPORTED_PROTECTION -> R.string.backup_err_unsupported_protection
        PortablePackageFormat.RestoreError.TOO_LARGE -> R.string.portable_restore_too_large
        PortablePackageFormat.RestoreError.NOT_A_V2_PACKAGE -> R.string.backup_err_not_recovery_backup
        PortablePackageFormat.RestoreError.DAMAGED_OR_ALTERED -> R.string.backup_err_damaged
    })

    private fun showPortableUnlockError(message: String, coordinatorVersion: Long? = null) {
        if (coordinatorVersion != null &&
            UnifiedPortableRestoreCoordinator.snapshot().version != coordinatorVersion
        ) {
            showCurrentRestoreState()
            return
        }
        MaterialAlertDialogBuilder(this, R.style.App_MaterialAlertDialog)
            .setMessage(message)
            .setPositiveButton(R.string.btn_ok) { _, _ ->
                showPortableUnlockChoices(coordinatorVersion)
            }
            .setNegativeButton(R.string.btn_cancel) { _, _ ->
                cancelPortableUnlockFlow(coordinatorVersion)
            }
            .setOnCancelListener { cancelPortableUnlockFlow(coordinatorVersion) }
            .show()
    }

    private fun showPortableStartFailure(message: String) {
        finishPortableRestoreFlow()
        MaterialAlertDialogBuilder(this, R.style.App_MaterialAlertDialog)
            .setTitle(R.string.portable_restore_could_not_continue_title)
            .setMessage(message)
            .setPositiveButton(R.string.btn_ok, null)
            .show()
    }

    private fun showPortableCouldNotStart(message: String) {
        finishPortableRestoreFlow()
        MaterialAlertDialogBuilder(this, R.style.App_MaterialAlertDialog)
            .setTitle(R.string.portable_restore_could_not_start_title)
            .setMessage(message)
            .setPositiveButton(R.string.btn_ok, null)
            .show()
    }

    private fun showPortableFailure(message: String, cleanup: Boolean = true) {
        if (cleanup) finishPortableRestoreFlow()
        MaterialAlertDialogBuilder(this, R.style.App_MaterialAlertDialog)
            .setTitle(R.string.portable_failure_title)
            .setMessage(getString(R.string.portable_failure_message) + "\n\n" + message)
            .setPositiveButton(R.string.btn_ok, null)
            .show()
    }

    private fun finishPortableRestoreFlow() {
        val pending = pendingPortableRestore
        pendingPortableRestore = null
        PortableStaging.delete(pending?.decodeRoot)
        setDatabaseMutationRunning(false)
        setRestoreFlowActive(false)
        setRestoreStatus(null, null, busy = false)
    }

    private fun prepareRestoreFile(uri: Uri) {
        val type = pendingRestoreType
        val inlineType = pendingRestoreInlineType
        setRestoreStatus(inlineType, getString(R.string.restore_checking_backup), busy = true)
        runOffThread {
            val result = DatabaseRestoreManager.prepareFile(applicationContext, type, uri)
            runOnUiThread { handlePrepareResult(result, RestoreSource.FILE, inlineType) }
        }
    }

    private fun prepareRestoreFolder(uri: Uri) {
        val type = pendingRestoreType
        val inlineType = pendingRestoreInlineType
        setRestoreStatus(inlineType, getString(R.string.restore_checking_backup), busy = true)
        runOffThread {
            val result = DatabaseRestoreManager.prepareFolder(applicationContext, type, uri)
            runOnUiThread { handlePrepareResult(result, RestoreSource.FOLDER, inlineType) }
        }
    }

    private fun handlePrepareResult(
        result: DatabaseRestoreManager.PrepareResult,
        source: RestoreSource,
        inlineType: BackupType?
    ) {
        if (isFinishing) {
            when (result) {
                is DatabaseRestoreManager.PrepareResult.Ready -> result.prepared.discard()
                is DatabaseRestoreManager.PrepareResult.Mismatch -> result.prepared.discard()
                is DatabaseRestoreManager.PrepareResult.NeedsRecoveryCode -> result.pending.discard()
                else -> Unit
            }
            return
        }
        when (result) {
            is DatabaseRestoreManager.PrepareResult.Ready ->
                showRestoreConfirmation(result.prepared, inlineType)

            is DatabaseRestoreManager.PrepareResult.NeedsRecoveryCode -> {
                pendingUnlock?.discard()
                pendingUnlock = result.pending
                setRestoreStatus(inlineType, null, busy = false)
                showRecoveryCodeDialog(result.pending, source, inlineType)
            }

            is DatabaseRestoreManager.PrepareResult.Mismatch -> {
                setRestoreStatus(inlineType, null, busy = false)
                val requested = restoreTypeLabel(pendingRestoreType)
                val actual = restoreTypeLabel(result.actualType)
                MaterialAlertDialogBuilder(this, R.style.App_MaterialAlertDialog)
                    .setMessage(getString(R.string.restore_mismatch, requested, actual))
                    .setPositiveButton(R.string.restore_proceed) { _, _ ->
                        // The operation now targets the database the file
                        // actually contains. The ordinary dated confirmation
                        // still follows; Proceed never overwrites immediately.
                        pendingRestoreType = result.actualType
                        showRestoreConfirmation(result.prepared, null)
                    }
                    .setNegativeButton(R.string.btn_cancel) { _, _ ->
                        result.prepared.discard()
                        endRestoreSelection()
                    }
                    .setOnCancelListener {
                        result.prepared.discard()
                        endRestoreSelection()
                    }
                    .show()
            }

            is DatabaseRestoreManager.PrepareResult.Failed ->
                handlePrepareFailure(result.reason, source, inlineType)
        }
    }

    private fun showRecoveryCodeDialog(
        pending: DatabaseRestoreManager.PendingCode,
        source: RestoreSource,
        inlineType: BackupType?
    ) {
        val input = EditText(this).apply {
            hint = getString(R.string.restore_recovery_code_hint)
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
            setSingleLine(false)
            setPadding(UiAppearance.pixels(this@MemoryBackupRestoreActivity.resources, R.dimen.preserved_runtime_memory_backup_restore_activity_padding_15), UiAppearance.pixels(this@MemoryBackupRestoreActivity.resources, R.dimen.preserved_runtime_memory_backup_restore_activity_padding_16), UiAppearance.pixels(this@MemoryBackupRestoreActivity.resources, R.dimen.preserved_runtime_memory_backup_restore_activity_padding_17), UiAppearance.pixels(this@MemoryBackupRestoreActivity.resources, R.dimen.preserved_runtime_memory_backup_restore_activity_padding_18))
        }
        MaterialAlertDialogBuilder(this, R.style.App_MaterialAlertDialog)
            .setTitle(R.string.restore_recovery_code_title)
            .setMessage(R.string.restore_recovery_code_body)
            .setView(input)
            .setPositiveButton(R.string.health_btn_restore) { _, _ ->
                val code = input.text?.toString().orEmpty()
                setRestoreStatus(inlineType, getString(R.string.restore_checking_backup), busy = true)
                runOffThread {
                    val unlocked = DatabaseRestoreManager.unlockWithCode(
                        applicationContext, pending, code
                    )
                    runOnUiThread {
                        if (unlocked is DatabaseRestoreManager.PrepareResult.Failed &&
                            (unlocked.reason == DatabaseRestoreManager.Failure.INVALID_RECOVERY_CODE ||
                                unlocked.reason == DatabaseRestoreManager.Failure.WRONG_RECOVERY_KEY)
                        ) {
                            setRestoreStatus(inlineType, null, busy = false)
                            MaterialAlertDialogBuilder(this, R.style.App_MaterialAlertDialog)
                                .setMessage(
                                    if (unlocked.reason == DatabaseRestoreManager.Failure.INVALID_RECOVERY_CODE)
                                        R.string.backup_err_mistyped_code
                                    else R.string.backup_err_wrong_key_or_header
                                )
                                .setPositiveButton(R.string.btn_ok) { _, _ ->
                                    showRecoveryCodeDialog(pending, source, inlineType)
                                }
                                .setNegativeButton(R.string.btn_cancel) { _, _ ->
                                    pending.discard()
                                    if (pendingUnlock === pending) pendingUnlock = null
                                    endRestoreSelection()
                                }
                                .setOnCancelListener {
                                    pending.discard()
                                    if (pendingUnlock === pending) pendingUnlock = null
                                    endRestoreSelection()
                                }
                                .show()
                        } else {
                            pendingUnlock = null
                            handlePrepareResult(unlocked, source, inlineType)
                        }
                    }
                }
            }
            .setNegativeButton(R.string.btn_cancel) { _, _ ->
                pending.discard()
                if (pendingUnlock === pending) pendingUnlock = null
                endRestoreSelection()
            }
            .setOnCancelListener {
                pending.discard()
                if (pendingUnlock === pending) pendingUnlock = null
                endRestoreSelection()
            }
            .show()
    }

    private fun showRestoreConfirmation(
        prepared: DatabaseRestoreManager.Prepared,
        inlineType: BackupType?
    ) {
        pendingPrepared?.discard()
        pendingPrepared = prepared
        setRestoreStatus(inlineType, null, busy = false)
        val body = getString(
            R.string.restore_confirm_body,
            restoreTypeLabel(prepared.type),
            BackupStatusFormatter.formatDate(prepared.backupAtMillis)
        )
        MaterialAlertDialogBuilder(this, R.style.App_MaterialAlertDialog)
            .setTitle(R.string.restore_confirm_title)
            .setMessage(body)
            .setPositiveButton(R.string.health_btn_restore) { _, _ ->
                pendingPrepared = null
                executePreparedRestore(prepared, inlineType)
            }
            .setNegativeButton(R.string.btn_cancel) { _, _ ->
                prepared.discard()
                if (pendingPrepared === prepared) pendingPrepared = null
                endRestoreSelection()
            }
            .setOnCancelListener {
                prepared.discard()
                if (pendingPrepared === prepared) pendingPrepared = null
                endRestoreSelection()
            }
            .show()
    }

    private fun executePreparedRestore(
        prepared: DatabaseRestoreManager.Prepared,
        inlineType: BackupType?
    ) {
        setDatabaseMutationRunning(true)
        setRestoreStatus(inlineType, getString(R.string.restore_replacing_database), busy = true)
        runOffThread {
            val outcome = try {
                DatabaseRestoreManager.restore(applicationContext, prepared)
            } finally {
                prepared.discard()
            }
            runOnUiThread {
                setDatabaseMutationRunning(false)
                setRestoreFlowActive(false)
                StartupHealth.setIntegrityCheckPending(this, DatabaseHealthState.anyDegraded(this))
                if (outcome.ok) {
                    setRestoreStatus(
                        inlineType, getString(R.string.restore_database_success),
                        busy = false, completed = inlineType != null
                    )
                } else {
                    setRestoreStatus(
                        inlineType, getString(R.string.restore_database_failed), busy = false
                    )
                }
                refreshBackupStatus()
            }
        }
    }

    private fun handlePrepareFailure(
        reason: DatabaseRestoreManager.Failure,
        source: RestoreSource,
        inlineType: BackupType?
    ) {
        val message = when (reason) {
            DatabaseRestoreManager.Failure.NO_APPROPRIATE_DATABASE ->
                getString(R.string.restore_no_appropriate_database)
            DatabaseRestoreManager.Failure.NO_VALID_DATABASES -> getString(
                when (source) {
                    RestoreSource.FILE -> R.string.restore_no_valid_file
                    RestoreSource.FOLDER -> R.string.restore_no_valid_folder
                    RestoreSource.CURRENT -> R.string.restore_no_current_backup
                }
            )
            DatabaseRestoreManager.Failure.AUTOMATIC_KEY_OR_DAMAGE ->
                getString(R.string.restore_automatic_key_or_damage)
            DatabaseRestoreManager.Failure.DAMAGED_OR_ALTERED ->
                getString(R.string.backup_err_damaged)
            DatabaseRestoreManager.Failure.UNSUPPORTED_PROTECTION ->
                getString(R.string.backup_err_unsupported_protection)
            DatabaseRestoreManager.Failure.INVALID_RECOVERY_CODE ->
                getString(R.string.backup_err_mistyped_code)
            DatabaseRestoreManager.Failure.WRONG_RECOVERY_KEY ->
                getString(R.string.backup_err_wrong_key_or_header)
            DatabaseRestoreManager.Failure.SOURCE_UNAVAILABLE ->
                getString(R.string.restore_source_unavailable)
            DatabaseRestoreManager.Failure.PROFILE_IMAGE_ASSETS_MISSING ->
                getString(R.string.restore_profile_image_assets_missing)
            DatabaseRestoreManager.Failure.RESTORE_FAILED ->
                getString(R.string.restore_database_failed)
        }
        setRestoreStatus(inlineType, message, busy = false)

        if (source == RestoreSource.CURRENT) {
            MaterialAlertDialogBuilder(this, R.style.App_MaterialAlertDialog)
                .setMessage(message)
                .setPositiveButton(R.string.restore_choose_another) { _, _ ->
                    showChooseRestoreSource(pendingRestoreType, inlineType)
                }
                .setNegativeButton(R.string.btn_cancel) { _, _ -> endRestoreSelection() }
                .setOnCancelListener { endRestoreSelection() }
                .show()
        } else {
            endRestoreSelection()
        }
    }

    private fun endRestoreSelection() {
        pendingUnlock?.discard()
        pendingUnlock = null
        pendingPrepared?.discard()
        pendingPrepared = null
        setRestoreFlowActive(false)
        val inlineType = pendingRestoreInlineType
        if (inlineType != null && inlineType !in inlineMessages) {
            setRestoreStatus(inlineType, null, busy = false)
        } else if (inlineType == null && restoreProgressText?.text.isNullOrEmpty()) {
            setRestoreStatus(null, null, busy = false)
        }
    }

    override fun onDestroy() {
        if (!isBackupOptionsPage) PortableRestoreOutcomeFlow.onActivityDestroyed(this)
        pendingUnlock?.discard()
        pendingUnlock = null
        pendingPrepared?.discard()
        pendingPrepared = null
        if (!isBackupOptionsPage) finishPortableRestoreFlow()
        cleanupStagedReadable()
        super.onDestroy()
    }

    /* ------------------------------ Canonical dropdown shared helper ------------------------------ */

    /** Shared canonical dropdown behavior for every selector on this screen. */
    private fun showFieldDropdown(anchor: View, labels: List<String>, onPick: (Int) -> Unit) {
        if (isFinishing) return
        val dropdown = anchor as? TextView ?: return
        AppDropdown.show(dropdown, labels, onPick = onPick)
    }

    /* ------------------------------ 3. recovery backup (manual) ------------------------------ */

    /* ------------------------------ 4. human-readable chat backup ------------------------------ */

    private fun initReadableSection() {
        // Remember the last-selected option across visits (owner ruling,
        // July 22 2026) - never reset to the default just because the
        // screen was reopened.
        readableScopeAll = ReadableBackupState.getScopeAll(this)
        readableFormat = ReadableBackupState.getFormat(this)
        readableCategories = ReadableBackupState.getCategories(this)
        updateReadableSelectorLabels()
        btnReadableScope?.setOnClickListener { pickReadableScope() }
        btnReadableFormat?.setOnClickListener { pickReadableFormat() }
        for ((category, viewId) in readableCategorySwitches) {
            val toggle = findViewById<MaterialSwitch>(viewId)
            toggle.isChecked = category in readableCategories
            toggle.setOnCheckedChangeListener { _, included ->
                readableCategories = if (included) readableCategories + category else readableCategories - category
                ReadableBackupState.setCategories(this, readableCategories)
            }
        }
        switchReadableIncludeThinking?.isChecked = ReadableBackupState.getIncludeThinking(this)
        switchReadableIncludeThinking?.setOnCheckedChangeListener { _, include ->
            ReadableBackupState.setIncludeThinking(this, include)
        }
        switchReadableIncludeFolders?.isChecked = ReadableBackupState.getIncludeFolders(this)
        switchReadableIncludeFolders?.setOnCheckedChangeListener { _, include ->
            ReadableBackupState.setIncludeFolders(this, include)
        }
        btnReadableCreate?.setOnClickListener { onCreateReadableBackup() }
        showReadableLastSuccess()
    }

    private fun updateReadableSelectorLabels() {
        btnReadableScope?.text = getString(
            if (readableScopeAll) R.string.backup_readable_scope_all
            else R.string.backup_readable_scope_incremental
        )
        btnReadableFormat?.text = getString(
            when (readableFormat) {
                ReadableChatBackup.Format.TEXT -> R.string.backup_readable_format_text
                ReadableChatBackup.Format.JSON -> R.string.backup_readable_format_json
                ReadableChatBackup.Format.BOTH -> R.string.backup_readable_format_both
            }
        )
    }

    private fun pickReadableScope() {
        val anchor = btnReadableScope ?: return
        val labels = listOf(
            getString(R.string.backup_readable_scope_all),
            getString(R.string.backup_readable_scope_incremental)
        )
        showFieldDropdown(anchor, labels) { position ->
            readableScopeAll = position == 0
            ReadableBackupState.setScopeAll(this, readableScopeAll)
            updateReadableSelectorLabels()
        }
    }

    private fun pickReadableFormat() {
        val anchor = btnReadableFormat ?: return
        val labels = listOf(
            getString(R.string.backup_readable_format_text),
            getString(R.string.backup_readable_format_json),
            getString(R.string.backup_readable_format_both)
        )
        showFieldDropdown(anchor, labels) { position ->
            readableFormat = when (position) {
                1 -> ReadableChatBackup.Format.JSON
                2 -> ReadableChatBackup.Format.BOTH
                else -> ReadableChatBackup.Format.TEXT
            }
            ReadableBackupState.setFormat(this, readableFormat)
            updateReadableSelectorLabels()
        }
    }

    private val readableCategorySwitches = mapOf(
        ReadableBackupCategory.ACTIVATION_PROMPTS to R.id.switch_readable_activation_prompts,
        ReadableBackupCategory.PROFILE_IMAGES to R.id.switch_readable_profile_images,
        ReadableBackupCategory.CHATS to R.id.switch_readable_chats,
        ReadableBackupCategory.COMPANIONS to R.id.switch_readable_companions,
        ReadableBackupCategory.GENERATED_IMAGES to R.id.switch_readable_generated_images,
        ReadableBackupCategory.GLAMOURS to R.id.switch_readable_glamours,
        ReadableBackupCategory.LOREBOOKS to R.id.switch_readable_lorebooks,
        ReadableBackupCategory.MEMORIES to R.id.switch_readable_memories,
        ReadableBackupCategory.MODEL_SETTINGS to R.id.switch_readable_model_settings,
        ReadableBackupCategory.MODEL_RULES to R.id.switch_readable_model_rules,
        ReadableBackupCategory.ROLEPLAY to R.id.switch_readable_roleplay,
        ReadableBackupCategory.SETTINGS to R.id.switch_readable_settings,
        ReadableBackupCategory.SYSTEM_PROMPTS to R.id.switch_readable_system_prompts
    )

    private fun setReadableStatus(text: String) {
        textReadableStatus?.text = text
        textReadableStatus?.visibility = View.VISIBLE
    }

    private fun showReadableLastSuccess() {
        val last = ReadableBackupState.getLastSuccess(this)
        if (last > 0L) {
            val sizeValue = ReadableBackupState.getLastSuccessSizeBytes(this)?.let { ByteSizeFormatter.format(it) }
                ?: getString(R.string.backup_size_unavailable)
            textReadableLastSuccess?.visibility = View.VISIBLE
            textReadableLastSuccess?.text = (
                getString(R.string.backup_readable_last_success, BackupStatusFormatter.formatDateTime(last)) +
                    "\n" + getString(R.string.backup_readable_file_size, sizeValue)
            )
        }
    }

    /** Build + verify the ZIP in private staging FIRST; Save As launches only
     *  when the staged file is real and verified. */
    private fun onCreateReadableBackup() {
        if (readableCategories.isEmpty()) {
            showNoticeDialog(getString(R.string.backup_readable_select_content))
            return
        }
        btnReadableCreate?.isEnabled = false
        setReadableStatus(getString(R.string.backup_readable_preparing))
        cleanupStagedReadable()
        val allFiles = readableScopeAll
        val format = readableFormat
        val categories = readableCategories
        val includeFolders = switchReadableIncludeFolders?.isChecked == true
        val includeThinking = switchReadableIncludeThinking?.isChecked != false
        runOffThread {
            val staged = File(cacheDir, "readable_stage_${System.nanoTime()}.zip")
            when (val result = ReadableDataBackup.build(this, staged, allFiles, format, categories, includeFolders, includeThinking)) {
                is ReadableDataBackup.Result.NothingNew -> runOnUiThread {
                    btnReadableCreate?.isEnabled = true
                    setReadableStatus(getString(R.string.backup_readable_none))
                }
                is ReadableDataBackup.Result.NothingToBackUp -> runOnUiThread {
                    btnReadableCreate?.isEnabled = true
                    setReadableStatus(getString(R.string.recovery_fail_nothing))
                }
                is ReadableDataBackup.Result.ChatsUnreadable -> runOnUiThread {
                    btnReadableCreate?.isEnabled = true
                    setReadableStatus(getString(R.string.backup_readable_fail_chats))
                    showNoticeDialog(getString(R.string.backup_readable_fail_chats))
                }
                is ReadableDataBackup.Result.Failed -> runOnUiThread {
                    btnReadableCreate?.isEnabled = true
                    setReadableStatus(getString(R.string.backup_readable_fail_generic))
                    showNoticeDialog(getString(R.string.backup_readable_fail_generic))
                }
                is ReadableDataBackup.Result.Ok -> {
                    val sha = sha256(staged)
                    runOnUiThread {
                        stagedReadable = staged
                        stagedReadableSha = sha
                        stagedReadableFingerprints = result.fingerprints
                        stagedReadableCategories = result.exportedCategories
                        stagedReadableAllFiles = allFiles
                        readableSaveLauncher.launch(
                            RecoveryFileNaming.readableChats(
                                BackupBrand.resolve(this), complete = allFiles,
                                epochMillis = System.currentTimeMillis()
                            )
                        )
                    }
                }
            }
        }
    }

    /** Save As returned. Null == cancelled: the staged ZIP is discarded and
     *  the baseline stays untouched. */
    private fun onReadableSaveAsResult(uri: Uri?) {
        if (uri == null) {
            cleanupStagedReadable()
            btnReadableCreate?.isEnabled = true
            setReadableStatus(getString(R.string.backup_readable_cancelled))
            return
        }
        val staged = stagedReadable
        val expectedSha = stagedReadableSha
        val fingerprints = stagedReadableFingerprints
        if (staged == null || expectedSha == null || fingerprints == null || !staged.exists()) {
            cleanupStagedReadable()
            btnReadableCreate?.isEnabled = true
            setReadableStatus(getString(R.string.backup_readable_fail_generic))
            return
        }
        val exportedCategories = stagedReadableCategories
        val complete = stagedReadableAllFiles
        setReadableStatus(getString(R.string.backup_readable_saving))
        runOffThread {
            try {
                contentResolver.openOutputStream(uri, "wt")?.use { out ->
                    staged.inputStream().use { it.copyTo(out) }
                } ?: throw IllegalStateException("could not open destination")

                val (actualSha, verifiedSize) = contentResolver.openInputStream(uri)?.use { sha256WithSize(it) }
                    ?: throw IllegalStateException("could not reopen destination")

                if (!MessageDigest.isEqual(expectedSha, actualSha)) {
                    discardReadableDestination(uri)
                    runOnUiThread {
                        btnReadableCreate?.isEnabled = true
                        setReadableStatus(getString(R.string.backup_readable_fail_verify))
                        showNoticeDialog(getString(R.string.backup_readable_fail_verify))
                    }
                    return@runOffThread
                }

                // Destination verified: NOW (and only now) the file
                // baseline may advance (owner directive) and the last-success
                // stamp may move. verifiedSize is the FINAL destination file's
                // exact size, measured during this same verification read —
                // never the staged file's size, never an estimate.
                ReadableBackupState.setFileBaseline(this, fingerprints)
                val savedAt = System.currentTimeMillis()
                ReadableBackupState.recordCategorySuccess(this, exportedCategories, complete, savedAt)
                ReadableBackupState.setLastSuccess(this, savedAt)
                ReadableBackupState.setLastSuccessSizeBytes(this, verifiedSize)

                val where = BackupLocationDisplay.describeSaveAs(this, uri)
                runOnUiThread {
                    btnReadableCreate?.isEnabled = true
                    val destination = where.breadcrumb ?: where.providerLabel
                    val main = if (destination != null) {
                        getString(R.string.backup_readable_saved_to, destination)
                    } else {
                        getString(R.string.backup_readable_saved_generic)
                    }
                    val detail = where.fileName?.let { "\n" + getString(R.string.recovery_saved_file, it) } ?: ""
                    setReadableStatus(main + detail)
                    showReadableLastSuccess()
                }
            } catch (e: Exception) {
                discardReadableDestination(uri)
                try {
                    MemoryLog.log(this, "ReadableChatBackup", "error",
                        "Saving the readable chat backup failed (${e.javaClass.simpleName}).")
                } catch (_: Exception) { }
                runOnUiThread {
                    btnReadableCreate?.isEnabled = true
                    setReadableStatus(getString(R.string.backup_readable_fail_generic))
                    showNoticeDialog(getString(R.string.backup_readable_fail_generic))
                }
            } finally {
                cleanupStagedReadable()
            }
        }
    }

    /** Remove a written-but-unverified destination so no corrupt ZIP remains:
     *  delete the document, or truncate it when delete is not permitted. */
    private fun discardReadableDestination(uri: Uri) {
        try {
            if (DocumentsContract.deleteDocument(contentResolver, uri)) return
        } catch (_: Exception) { /* fall through to truncate */ }
        try {
            contentResolver.openOutputStream(uri, "wt")?.use { /* truncate */ }
        } catch (_: Exception) { /* best-effort */ }
    }

    private fun cleanupStagedReadable() {
        stagedReadable?.let { f -> runCatching { if (f.exists()) f.delete() } }
        stagedReadable = null
        stagedReadableSha = null
        stagedReadableFingerprints = null
        stagedReadableCategories = emptySet()
        stagedReadableAllFiles = true
    }

    private fun sha256(file: File): ByteArray = file.inputStream().use { sha256(it) }

    private fun sha256(stream: InputStream): ByteArray = sha256WithSize(stream).first

    /** Streaming SHA-256 that also counts the exact bytes read in the same
     *  pass — the FINAL verified destination file's real size, never an
     *  estimate and never an extra IPC/metadata round trip (see
     *  RecoveryBackupManager.sha256WithSize for the identical rationale on
     *  the automatic-backup path). */
    private fun sha256WithSize(stream: InputStream): Pair<ByteArray, Long> {
        val md = MessageDigest.getInstance("SHA-256")
        val buf = ByteArray(8192)
        var total = 0L
        while (true) {
            val n = stream.read(buf)
            if (n < 0) break
            md.update(buf, 0, n)
            total += n
        }
        return md.digest() to total
    }

    /* ------------------------------ 1. database health ------------------------------ */

    private fun onCheckIntegrity() {
        btnCheckIntegrity?.isEnabled = false
        // §15.9 verbatim in-progress line while the check runs; the result
        // lines replace it when it finishes.
        textCheckProgress?.visibility = View.VISIBLE
        textResultMemory?.visibility = View.GONE
        textResultLorebook?.visibility = View.GONE
        textResultUserImage?.visibility = View.GONE
        textResultConversationIndex?.visibility = View.GONE
        runOffThread {
            val results = DatabaseHealthChecker.checkAll(this)
            // The conversation index repairs itself by rebuilding, never through Repair/Revert (G.13a).
            val indexResult = org.teslasoft.assistant.conversation.index.ConversationIndexRuntime.checkIntegrity(this)
            DatabaseCheckHistory.record(this, results, System.currentTimeMillis())
            // B8 escalation: a DAMAGED manual-check result IS confirmed damage
            // — set the degraded flag (off the main thread; transition-logged
            // once) before the report dialog offers the repair flow.
            for (r in results) {
                if (r.status == DatabaseHealthChecker.Status.DAMAGED) {
                    DatabaseHealthState.markDegraded(this, r.type, r.detail ?: "integrity check failed")
                }
            }
            runOnUiThread {
                btnCheckIntegrity?.isEnabled = true
                textCheckProgress?.visibility = View.GONE
                for (r in results) {
                    val name = when (r.type) {
                        BackupType.MEMORY -> getString(R.string.backup_db_name_memory)
                        BackupType.LOREBOOK -> getString(R.string.backup_db_name_lorebook)
                        BackupType.USER_IMAGE -> getString(R.string.backup_db_name_user_image)
                        else -> continue
                    }
                    val line = when (r.status) {
                        DatabaseHealthChecker.Status.OK -> getString(R.string.backup_check_result_ok, name)
                        DatabaseHealthChecker.Status.DAMAGED -> getString(R.string.backup_check_result_problem, name)
                        DatabaseHealthChecker.Status.UNAVAILABLE -> getString(R.string.backup_check_result_unavailable, name)
                    }
                    val tv = when (r.type) {
                        BackupType.MEMORY -> textResultMemory
                        BackupType.LOREBOOK -> textResultLorebook
                        BackupType.USER_IMAGE -> textResultUserImage
                        else -> null
                    }
                    tv?.text = line
                    tv?.visibility = View.VISIBLE
                }
                textResultConversationIndex?.text = conversationIndexCheckLine(indexResult)
                textResultConversationIndex?.visibility = View.VISIBLE
                refreshStatusHistory()
                showCheckReportDialog(results, indexResult)
            }
        }
    }

    /**
     * The B8 per-database report dialog (owner-approved wording): `Database
     * Check Complete` when every database produced a real result, `Database
     * Check Incomplete` when one could not be checked. A damaged database
     * routes straight into the A1 repair flow (result buttons are the build
     * plan's suggested labels, pending owner confirmation).
     */
    /** The conversation index's result line (owner-approved wording, 2026-11-24). */
    private fun conversationIndexCheckLine(result: org.teslasoft.assistant.conversation.index.IndexCheckResult): String {
        return org.teslasoft.assistant.ui.conversationindex.IndexFailureMessages.databaseCheck(this, result)
    }

    private fun showCheckReportDialog(
        results: List<DatabaseHealthChecker.Result>,
        indexResult: org.teslasoft.assistant.conversation.index.IndexCheckResult
    ) {
        if (isFinishing) return
        fun reportName(type: BackupType): String = when (type) {
            BackupType.MEMORY -> getString(R.string.health_db_memory)
            BackupType.LOREBOOK -> getString(R.string.health_db_lorebook)
            else -> getString(R.string.health_db_user_image)
        }
        val incomplete = results.any { it.status == DatabaseHealthChecker.Status.UNAVAILABLE } ||
            indexResult.status == org.teslasoft.assistant.conversation.index.IndexCheckResult.Status.UNCHECKED
        val damaged = results.filter { it.status == DatabaseHealthChecker.Status.DAMAGED }
        val lines = results.joinToString("\n") { r ->
            when (r.status) {
                DatabaseHealthChecker.Status.OK -> getString(R.string.health_check_line_ok, reportName(r.type))
                DatabaseHealthChecker.Status.DAMAGED -> getString(R.string.health_check_line_damaged, reportName(r.type))
                DatabaseHealthChecker.Status.UNAVAILABLE -> getString(R.string.health_check_line_unchecked, reportName(r.type))
            }
        } + "\n" + conversationIndexCheckLine(indexResult)
        val footer = when {
            damaged.isNotEmpty() ->
                "\n\n" + getString(R.string.health_check_footer_damaged,
                    DatabaseHealthState.displayNoun(damaged.first().type))
            incomplete -> "\n\n" + getString(R.string.health_check_footer_incomplete)
            else -> ""
        }
        val b = MaterialAlertDialogBuilder(this, R.style.App_MaterialAlertDialog)
            .setTitle(if (incomplete) R.string.health_check_incomplete_title else R.string.health_check_complete_title)
            .setMessage(lines + footer)
        when {
            damaged.isNotEmpty() -> {
                // Route the FIRST damaged database into the repair flow; a
                // re-run after fixing it reports (and routes) the next one.
                val target = damaged.first().type
                b.setPositiveButton(R.string.health_btn_repair) { _, _ ->
                    DatabaseRecoveryFlows.runRepair(this, target) { refreshBackupStatus() }
                }
                b.setNeutralButton(R.string.health_btn_revert) { _, _ ->
                    DatabaseRecoveryFlows.runRevert(this, target) { refreshBackupStatus() }
                }
                b.setNegativeButton(R.string.btn_cancel) { _, _ -> }
            }
            incomplete -> {
                b.setPositiveButton(R.string.health_btn_try_again) { _, _ -> onCheckIntegrity() }
                b.setNeutralButton(R.string.health_btn_view_log) { _, _ ->
                    val intent = Intent(this, LogsActivity::class.java)
                    intent.putExtra("type", "crash")
                    startActivity(intent)
                }
                b.setNegativeButton(R.string.btn_cancel) { _, _ -> }
            }
            else -> b.setPositiveButton(R.string.btn_ok) { _, _ -> }
        }
        b.show()
    }

    /**
     * Build Phase 3 item 8 — the 3-consecutive-failures response, split by
     * category: destination/verify failures get the storage dialog (`Change
     * Backup Folder | Retry | Cancel`, folder shown as text, `Open Backup
     * Folder` as a secondary action); a SOURCE failure runs the store's own
     * check and routes into the repair flow ONLY if damage is confirmed.
     * At most one dialog per screen visit.
     */
    private fun sweepRepeatedBackupFailures() {
        if (backupFailureDialogShown || isFinishing) return
        for (type in BackupType.displayOrder) {
            val response = BackupFailurePolicy.respond(
                automaticBackupsEnabled = RecoveryBackupState.isEnabled(this),
                consecutiveFailures = RecoveryBackupState.getConsecutiveFailures(this, type),
                category = RecoveryBackupState.getLastFailureCategory(this, type)
            )
            when (response) {
                BackupFailurePolicy.Response.STORAGE_DIALOG -> {
                    backupFailureDialogShown = true
                    showBackupFailureStorageDialog(type)
                    return
                }
                BackupFailurePolicy.Response.SOURCE_CHECK -> {
                    backupFailureDialogShown = true
                    runOffThread {
                        // Chat source failures route to the Round-4 chat
                        // machinery, not the database flow (Build Phase 2
                        // item 7); confirmDamage handles the three databases.
                        if (type != BackupType.CHATS && DatabaseRepairManager.confirmDamage(this, type)) {
                            runOnUiThread {
                                if (!isFinishing) {
                                    DatabaseRecoveryFlows.showProblemDialog(this, type) { refreshBackupStatus() }
                                }
                            }
                        }
                    }
                    return
                }
                BackupFailurePolicy.Response.NONE -> { /* status row only */ }
            }
        }
    }

    private fun showBackupFailureStorageDialog(type: BackupType) {
        if (isFinishing) return
        val streak = RecoveryBackupState.getConsecutiveFailures(this, type)
        val folderLabel = RecoveryBackupState.getAutoFolderLabel(this)
            ?: getString(R.string.backup_location_selected_generic)
        // The folder is shown as text in the body (approved structure). A
        // stock Material dialog has exactly three button slots, all spoken
        // for (Change Backup Folder | Retry | Cancel), so the `Open Backup
        // Folder` secondary convenience lives on the screen's Automatic
        // Backups section rather than in this dialog — never as a fourth
        // primary button (owner ruling).
        val body = getString(R.string.health_backup_failed_body, streak, typeLabel(type)) +
            "\n\n" + getString(R.string.backup_current_location, folderLabel)
        // Real buttons, never the stock text links (owner ruling, Oct 31
        // 2026): Cancel then Retry right-aligned, Change Backup Folder
        // centered beneath them.
        val actions = layoutInflater.inflate(R.layout.dialog_backup_failed_actions, null)
        val dialog = MaterialAlertDialogBuilder(this, R.style.App_MaterialAlertDialog)
            .setTitle(R.string.health_backup_failed_title)
            .setMessage(body)
            .setView(actions)
            .create()
        actions.findViewById<View>(R.id.btn_backup_failed_cancel).setOnClickListener {
            dialog.dismiss()
        }
        actions.findViewById<View>(R.id.btn_backup_failed_retry).setOnClickListener {
            dialog.dismiss()
            retryAutomaticBackup()
        }
        actions.findViewById<View>(R.id.btn_backup_failed_change_folder).setOnClickListener {
            dialog.dismiss()
            autoFolderPicker.launch(null)
        }
        dialog.show()
    }

    /** Retry from the 3-strikes dialog: run one recovery-backup pass into the
     *  automatic folder now (through the controller, so rotation stays OFF —
     *  automatic backups never delete an older copy), then refresh the status
     *  rows. [AutoBackupController.runNow] ignores the due window but honours
     *  every other gate (destination present + still writable). */
    private fun retryAutomaticBackup() {
        if (RecoveryBackupState.getAutoFolderUri(this) == null) {
            pendingEnableAfterPick = false
            autoFolderPicker.launch(null)
            return
        }
        manualAutoBackupRunning = true
        refreshAutoStatus()
        runOffThread {
            // A local try/finally, not just runOffThread's own catch: the
            // spinner must never get stuck showing "Creating…" forever, even
            // on an exception runOffThread's handler would otherwise catch
            // AFTER this block (AutoBackupController.runNow is documented to
            // never throw, but this guarantees it regardless).
            try {
                AutoBackupController.runNow(this)
            } finally {
                runOnUiThread {
                    manualAutoBackupRunning = false
                    refreshBackupStatus()
                    refreshAutoStatus()
                }
            }
        }
    }

    /* ------------------------------ 2. backup status ------------------------------ */

    private fun typeLabel(type: BackupType): String = when (type) {
        BackupType.MEMORY -> getString(R.string.backup_type_memory)
        BackupType.LOREBOOK -> getString(R.string.backup_type_lorebooks)
        BackupType.CHATS -> getString(R.string.backup_type_chats)
        BackupType.USER_IMAGE -> getString(R.string.backup_type_user_image)
    }

    private fun statusTemplates() = BackupStatusFormatter.Templates(
        neverBackedUp = getString(R.string.backup_state_never),
        creating = getString(R.string.backup_state_creating),
        backedUp = getString(R.string.backup_state_backed_up),
        failedWithLastGood = getString(R.string.backup_state_failed_last_good),
        failedNoLastGood = getString(R.string.backup_state_failed_none),
        nothingToBackUp = getString(R.string.backup_state_nothing)
    )

    private fun refreshBackupStatus() {
        runOffThread {
            val templates = statusTemplates()
            val lines = LinkedHashMap<BackupType, String>()
            for (type in BackupType.displayOrder) {
                val lastSuccess = RecoveryBackupState.getLastSuccess(this, type)
                val failed = RecoveryBackupState.getConsecutiveFailures(this, type) > 0
                val nothing = RecoveryBackupState.isNothingToBackUp(this, type)
                lines[type] = BackupStatusFormatter.statusLine(
                    typeLabel(type), inProgress = false, nothingToBackUp = nothing,
                    lastSuccessMillis = lastSuccess, lastFailed = failed, templates = templates
                )
            }
            runOnUiThread {
                BackupStatusText.set(textStatusMemory, lines[BackupType.MEMORY].orEmpty())
                BackupStatusText.set(textStatusLorebooks, lines[BackupType.LOREBOOK].orEmpty())
                BackupStatusText.set(textStatusChats, lines[BackupType.CHATS].orEmpty())
                BackupStatusText.set(textStatusUserImage, lines[BackupType.USER_IMAGE].orEmpty())
                applyInlineState(BackupType.MEMORY)
                applyInlineState(BackupType.LOREBOOK)
                applyInlineState(BackupType.USER_IMAGE)
            }
        }
    }

    private fun readableCategoryName(category: ReadableBackupCategory): String = getString(when (category) {
        ReadableBackupCategory.ACTIVATION_PROMPTS -> R.string.restore_category_activation_prompts
        ReadableBackupCategory.PROFILE_IMAGES -> R.string.restore_category_profile_images
        ReadableBackupCategory.CHATS -> R.string.restore_category_chats
        ReadableBackupCategory.COMPANIONS -> R.string.restore_category_companions
        ReadableBackupCategory.GENERATED_IMAGES -> R.string.restore_category_generated_images
        ReadableBackupCategory.GLAMOURS -> R.string.restore_category_glamours
        ReadableBackupCategory.LOREBOOKS -> R.string.restore_category_lorebooks
        ReadableBackupCategory.MEMORIES -> R.string.restore_category_memories
        ReadableBackupCategory.MODEL_SETTINGS -> R.string.restore_category_model_settings
        ReadableBackupCategory.MODEL_RULES -> R.string.restore_category_model_rules
        ReadableBackupCategory.ROLEPLAY -> R.string.restore_category_roleplay
        ReadableBackupCategory.SETTINGS -> R.string.restore_category_settings
        ReadableBackupCategory.SYSTEM_PROMPTS -> R.string.restore_category_system_prompts
    })

    private fun refreshStatusHistory() {
        if (isBackupOptionsPage || isRestoreOptionsPage) return
        val container = findViewById<LinearLayout>(R.id.readable_backup_history_rows)
        val history = ReadableBackupState.getCategoryHistory(this)
        container.removeAllViews()
        val collation = java.text.Collator.getInstance()
        for (category in ReadableBackupCategory.entries.sortedWith { a, b ->
            collation.compare(readableCategoryName(a), readableCategoryName(b))
        }) {
            val record = history[category]
            val row = layoutInflater.inflate(R.layout.view_backup_status_row, container, false) as TextView
            row.text = if (record == null) getString(R.string.backup_history_named_status,
                readableCategoryName(category), getString(R.string.backup_readable_history_none))
            else getString(R.string.backup_history_dated_status, readableCategoryName(category),
                getString(if (record.complete) R.string.backup_readable_history_complete else R.string.backup_readable_history_new),
                BackupStatusFormatter.formatDateTime(record.atMillis))
            container.addView(row)
        }
        val checks = DatabaseCheckHistory.get(this)
        val last = checks.values.maxOfOrNull { it.atMillis }
        val lastText = last?.let { BackupStatusFormatter.formatDateTime(it) }
            ?: getString(R.string.backup_database_history_none)
        findViewById<TextView>(R.id.text_last_database_test).text = getString(R.string.backup_last_database_test, lastText)
        findViewById<TextView>(R.id.text_databases_last_checked).text = getString(R.string.backup_databases_last_checked, lastText)
        val ids = mapOf(BackupType.MEMORY to R.id.text_database_test_memory,
            BackupType.LOREBOOK to R.id.text_database_test_lorebook,
            BackupType.USER_IMAGE to R.id.text_database_test_userimage)
        for ((type, id) in ids) {
            val name = getString(when (type) {
                BackupType.MEMORY -> R.string.backup_db_name_memory
                BackupType.LOREBOOK -> R.string.backup_db_name_lorebook
                else -> R.string.backup_db_name_user_image
            })
            val record = checks[type]
            val line = if (record == null) getString(R.string.backup_history_named_status,
                name, getString(R.string.backup_database_history_none))
            else getString(R.string.backup_history_dated_status, name, getString(when (record.outcome) {
                DatabaseCheckHistory.Outcome.PASSED -> R.string.backup_database_passed
                DatabaseCheckHistory.Outcome.FAILED -> R.string.backup_database_failed
                DatabaseCheckHistory.Outcome.UNAVAILABLE -> R.string.backup_database_unavailable
            }), BackupStatusFormatter.formatDateTime(record.atMillis))
            BackupStatusText.set(findViewById(id), line)
        }
    }

    /* ------------------------------ 7. automatic backups (frequency) ------------------------------ */

    private fun initAutoFrequencySection() {
        // Remember the last-selected frequency across visits, the same way
        // every other Widget.App.Dropdown.* field on this screen does.
        autoFrequency = RecoveryBackupState.getAutoFrequency(this)
        updateAutoFrequencyLabel()
        btnAutoFrequency?.setOnClickListener { pickAutoFrequency() }
    }

    private fun autoFrequencyLabelRes(frequency: BackupFrequency): Int = when (frequency) {
        BackupFrequency.DAILY -> R.string.backup_auto_frequency_daily
        BackupFrequency.WEEKLY -> R.string.backup_auto_frequency_weekly
        BackupFrequency.BIWEEKLY -> R.string.backup_auto_frequency_biweekly
        BackupFrequency.MONTHLY -> R.string.backup_auto_frequency_monthly
    }

    private fun updateAutoFrequencyLabel() {
        btnAutoFrequency?.text = getString(autoFrequencyLabelRes(autoFrequency))
    }

    private fun pickAutoFrequency() {
        val anchor = btnAutoFrequency ?: return
        val options = BackupFrequency.displayOrder
        val labels = options.map { getString(autoFrequencyLabelRes(it)) }
        showFieldDropdown(anchor, labels) { position ->
            autoFrequency = options[position]
            RecoveryBackupState.setAutoFrequency(this, autoFrequency)
            updateAutoFrequencyLabel()
            // Re-period the unique job so a frequency change takes effect
            // (no-op when automatic backups are off or no folder is set).
            AutoBackupScheduling.sync(this)
            refreshAutoStatus()
        }
    }

    /** The value shown for a file-size label when the size could not be
     *  reliably determined — never an estimate, never a stale number. */
    private fun fileSizeValue(bytes: Long?): String =
        if (bytes != null) ByteSizeFormatter.format(bytes) else getString(R.string.backup_size_unavailable)

    /** The owner-approved message for a display failure reason. */
    private fun autoFailureMessage(reason: AutoBackupFailureReason?): String = getString(
        when (reason) {
            AutoBackupFailureReason.DESTINATION_PERMISSION -> R.string.backup_auto_status_paused
            AutoBackupFailureReason.DESTINATION_WRITE -> R.string.backup_auto_fail_write
            AutoBackupFailureReason.DESTINATION_FULL -> R.string.backup_auto_fail_storage
            AutoBackupFailureReason.SOURCE -> R.string.backup_auto_fail_source
            AutoBackupFailureReason.VERIFY -> R.string.backup_auto_fail_verify
            AutoBackupFailureReason.UNEXPECTED, null -> R.string.backup_auto_fail_unexpected
        }
    )

    /** The "Last (Successful) Backup: <date>" + "File Size: <size>" pair, with
     *  the label chosen by context (clean success vs after-a-failure). */
    private fun lastSuccessLines(labelRes: Int): List<String> {
        val date = BackupStatusFormatter.formatDateTime(RecoveryBackupState.getAutoLastSuccess(this))
        val size = fileSizeValue(RecoveryBackupState.getAutoLastSuccessSizeBytes(this))
        return listOf(
            getString(labelRes, date),
            getString(R.string.backup_auto_status_file_size, size)
        )
    }

    /**
     * Show the automatic set's own status, driven by the pure
     * [AutoBackupStatusPresenter] (every state is unit-tested there). While a
     * pass is actively running this shows the real indeterminate Material
     * spinner + "Creating Automatic Backup…" and NOTHING else (no text glyph).
     * Otherwise it renders, per the presenter's decision: the last successful
     * backup + size when disabled; the never-run line; the paused message
     * (destination lost, no retry) with the previous good backup kept visible;
     * a category-specific failure message + previous good backup + "Retrying
     * Automatically"; or, on a clean pass, last backup + size + next due.
     * Uses the recorded state — never a raw URI, never a raw exception.
     */
    private fun refreshAutoStatus() {
        val tv = textAutoStatus ?: return
        val spinner = spinnerAutoStatus

        val uriStr = RecoveryBackupState.getAutoFolderUri(this)
        val hasDestination = uriStr != null
        val view = AutoBackupStatusPresenter.present(
            enabled = RecoveryBackupState.isEnabled(this),
            hasDestination = hasDestination,
            destinationAccessible = hasDestination && AutoBackupController.folderAccessible(this, uriStr!!),
            running = manualAutoBackupRunning || AutoBackupController.isRunning(),
            lastSuccessMillis = RecoveryBackupState.getAutoLastSuccess(this),
            lastAttemptMillis = RecoveryBackupState.getAutoLastAttempt(this),
            failureReason = RecoveryBackupState.getAutoLastFailureReason(this)
        )

        if (view.kind == AutoBackupStatusPresenter.Kind.CREATING) {
            spinner?.visibility = View.VISIBLE
            tv.text = getString(R.string.backup_auto_status_creating)
            tv.visibility = View.VISIBLE
            return
        }
        spinner?.visibility = View.GONE

        val lines = ArrayList<String>()
        when (view.kind) {
            AutoBackupStatusPresenter.Kind.HIDDEN, AutoBackupStatusPresenter.Kind.CREATING -> { /* nothing */ }
            AutoBackupStatusPresenter.Kind.NEVER ->
                lines += getString(R.string.backup_auto_status_never)
            AutoBackupStatusPresenter.Kind.DISABLED ->
                if (view.showLastSuccess) lines += lastSuccessLines(R.string.backup_auto_status_last)
            AutoBackupStatusPresenter.Kind.SUCCESS -> {
                lines += lastSuccessLines(R.string.backup_auto_status_last)
                val nextDue = AutoBackupScheduler.nextDueMillis(
                    RecoveryBackupState.getAutoLastSuccess(this), autoFrequency
                )
                lines += getString(R.string.backup_auto_status_next_due, BackupStatusFormatter.formatDateTime(nextDue))
                if (RecoveryBackupState.getAutoLastSuccessMissingReferences(this)) {
                    lines += getString(R.string.portable_partial_missing_references)
                }
            }
            AutoBackupStatusPresenter.Kind.PAUSED -> {
                lines += autoFailureMessage(view.failureReason)
                if (view.showLastSuccess) lines += lastSuccessLines(R.string.backup_auto_status_last_successful)
            }
            AutoBackupStatusPresenter.Kind.FAILED -> {
                lines += autoFailureMessage(view.failureReason)
                if (view.showLastSuccess) lines += lastSuccessLines(R.string.backup_auto_status_last_successful)
                if (view.showRetrying) lines += getString(R.string.backup_auto_status_retrying)
            }
        }
        val text = lines.joinToString("\n")
        tv.text = text
        tv.visibility = if (text.isEmpty()) View.GONE else View.VISIBLE
    }

    /* ------------------------------ backup locations ------------------------------ */

    /**
     * A folder was picked for Automatic Backups: persist the URI for ACCESS
     * and, separately, a resolved human-readable label for DISPLAY (owner
     * correction, July 22 2026). The label query runs off the main thread;
     * until it lands the line shows the generic phrase — never the URI.
     */
    private fun onFolderChosen(uri: Uri) {
        try {
            contentResolver.takePersistableUriPermission(
                uri, Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
            )
        } catch (_: Exception) { /* best-effort; a lost grant surfaces later as "Folder unavailable" */ }
        // Adopt the new URI immediately and drop the OLD breadcrumb right
        // away (never leave the previous folder's label on screen while the
        // new one resolves) — see BackupLocationDisplay.applyFolderPick.
        val picked = BackupLocationDisplay.applyFolderPick(uri.toString())
        RecoveryBackupState.setAutoFolderUri(this, picked.uri)
        RecoveryBackupState.setAutoFolderLabel(this, picked.label)
        // Repairing/replacing the destination clears a stale "folder lost"
        // failure reason so the status doesn't keep showing the old paused
        // message over the freshly-granted folder until the next run.
        RecoveryBackupState.clearAutoFailureReason(this)

        // If this pick was the destination the pending toggle-enable needed,
        // enabling now completes: the required valid destination exists.
        if (pendingEnableAfterPick) {
            pendingEnableAfterPick = false
            RecoveryBackupState.setEnabled(this, true)
            setAutoSwitchChecked(true)
        }
        // Reconcile the WorkManager job with the new state (enqueues when
        // enabled + a folder is set, cancels otherwise). Idempotent.
        AutoBackupScheduling.sync(this)
        refreshLocations()
        refreshAutoStatus()
        runOffThread {
            val label = BackupLocationDisplay.treeFolderLabel(this, uri)
            if (label != null) RecoveryBackupState.setAutoFolderLabel(this, label)
            runOnUiThread { refreshLocations() }
        }
    }

    /** The folder picker was cancelled. If it was opened to satisfy a
     *  pending toggle-enable, revert the switch to off — enabling requires a
     *  valid destination, and none was chosen — and make sure nothing was
     *  left scheduled (defensive: `enabled` was never actually set true on
     *  this path, so this is normally a no-op cancel, but automatic backups
     *  must provably stay unscheduled after a cancelled first-time enable). */
    private fun onFolderPickCancelled() {
        if (pendingEnableAfterPick) {
            pendingEnableAfterPick = false
            RecoveryBackupState.setEnabled(this, false)
            setAutoSwitchChecked(false)
            AutoBackupScheduling.sync(this)
            refreshAutoStatus()
        }
    }

    /** Set the auto-backup switch's checked state without firing the listener. */
    private fun setAutoSwitchChecked(checked: Boolean) {
        suppressAutoToggle = true
        switchAutoBackup?.isChecked = checked
        suppressAutoToggle = false
    }

    /**
     * The toggle changed. Turning ON requires a valid destination: if none is
     * chosen yet, open the picker and defer the enable until a folder lands
     * (owner ruling). Turning OFF disables and cancels the scheduled job.
     */
    private fun onAutoToggle(isChecked: Boolean) {
        if (isChecked) {
            if (RecoveryBackupState.getAutoFolderUri(this) == null) {
                pendingEnableAfterPick = true
                autoFolderPicker.launch(null)
                return
            }
            RecoveryBackupState.setEnabled(this, true)
        } else {
            RecoveryBackupState.setEnabled(this, false)
        }
        AutoBackupScheduling.sync(this)
        refreshAutoStatus()
    }

    /** True while the persisted grant for [uriStr] is still held — when it is
     *  gone the folder moved/was deleted/was revoked and the line must say so
     *  instead of showing a stale name. */
    private fun folderAccessible(uriStr: String): Boolean = try {
        val uri = Uri.parse(uriStr)
        contentResolver.persistedUriPermissions.any {
            it.uri == uri && it.isReadPermission && it.isWritePermission
        }
    } catch (_: Exception) {
        false
    }

    /**
     * Location lines show, in order of preference: the persisted breadcrumb
     * label ("Provider > Parent > Selected Folder", from
     * [BackupLocationDisplay]), the generic "Selected folder location"
     * phrase, or — when access was lost — "Folder unavailable. Choose a new
     * location." NEVER a raw URI, tree document id, or provider authority
     * (owner correction, July 22 2026).
     */
    private fun refreshLocations() {
        val manual = RecoveryBackupState.getManualFolderUri(this)
        val auto = RecoveryBackupState.getAutoFolderUri(this)
        textManualLocation?.text = locationText(
            manual, RecoveryBackupState.getManualFolderLabel(this), R.string.backup_current_location
        )
        textAutoLocation?.text = locationText(
            auto, RecoveryBackupState.getAutoFolderLabel(this), R.string.backup_auto_location
        )
    }

    /** One shared rendering of a destination line, driven by the pure
     *  [BackupLocationDisplay.classifyDestination] ladder: no folder chosen,
     *  access lost ("Folder unavailable. Choose a new location."), or the
     *  resolved breadcrumb — falling back to the generic phrase only when
     *  nothing could ever be resolved for an otherwise-accessible folder. */
    private fun locationText(uriStr: String?, label: String?, templateRes: Int): String =
        when (BackupLocationDisplay.classifyDestination(uriStr != null, uriStr != null && folderAccessible(uriStr))) {
            BackupLocationDisplay.DestinationDisplayKind.NONE -> getString(R.string.backup_location_none)
            BackupLocationDisplay.DestinationDisplayKind.UNAVAILABLE -> getString(R.string.backup_location_unavailable)
            BackupLocationDisplay.DestinationDisplayKind.LABELED -> getString(
                templateRes, label ?: getString(R.string.backup_location_selected_generic)
            )
        }

    /* ------------------------------ 5. portable data copy ------------------------------ */

    private fun importSeedFromUri(uri: Uri) {
        runOffThread {
            val json = contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
                ?: throw IllegalStateException(getString(R.string.memory_file_unreadable))
            importSeedJson(json)
        }
    }

    /** Runs on a worker thread. First seed into a fresh store also takes the
     *  singletons (archivist settings, retrieval policy). */
    private fun importSeedJson(json: String) {
        val data = MemorySeedCodec.parse(json)
        val store = MemoryStore.getInstance(this)
        val firstSeed = store.getMeta(MemoryStore.META_SEED_IMPORTED_AT) == null
        val report = store.importData(data, overwriteSingletons = firstSeed)
        if (firstSeed) store.setMeta(MemoryStore.META_SEED_IMPORTED_AT, MemoryStore.nowIso())
        runOnUiThread {
            // The import report stays on screen until dismissed (never a toast).
            showNoticeDialog(report.summary(), getString(R.string.backup_portable_import_title))
            refreshBackupStatus()
        }
    }

    /** Owner-approved blocking notice (Round 4): no chat backup can be
     *  produced while encrypted chat storage is unavailable. */
    private fun showChatBackupUnavailableDialog() {
        if (isFinishing) return
        MaterialAlertDialogBuilder(this, R.style.App_MaterialAlertDialog)
            .setTitle(R.string.chat_backup_unavailable_title)
            .setMessage(R.string.chat_backup_unavailable_body)
            .setPositiveButton(R.string.chat_backup_unavailable_ok) { _, _ -> }
            .show()
    }

    private fun exportToUri(uri: Uri) {
        runOffThread(containOutOfMemory = true) {
            if (MemoryExporter.isChatListUnavailable(this)) {
                runOnUiThread { showChatBackupUnavailableDialog() }
                return@runOffThread
            }
            // Streamed: the export is never held in memory as one string, and
            // the chosen file is written only after the export verified.
            MemoryExporter.exportTo(this) { contentResolver.openOutputStream(uri, "wt") }
            MemoryStore.getInstance(this).setMeta(MemoryStore.META_LAST_AUTO_EXPORT_AT, MemoryStore.nowIso())
            val where = BackupLocationDisplay.describeSaveAs(this, uri)
            val destination = where.breadcrumb ?: where.providerLabel
            runOnUiThread {
                // Persistent inline result under the buttons (never a toast).
                textPortableStatus?.text = if (destination != null) {
                    getString(R.string.backup_portable_saved_to, destination)
                } else {
                    getString(R.string.backup_portable_export_done)
                }
                textPortableStatus?.visibility = View.VISIBLE
                refreshBackupStatus()
            }
        }
    }

    /* ------------------------------ 6. companion & roleplay backup ------------------------------ */

    /** Both buttons disable and the rotating indicator shows while working
     *  (§4). The label is "Backing up…" or "Restoring…". */
    private fun setCompanionBusy(labelRes: Int) {
        btnCompanionDownload?.isEnabled = false
        btnCompanionUpload?.isEnabled = false
        companionProgress?.visibility = View.VISIBLE
        companionSpinner?.visibility = View.VISIBLE
        companionProgressText?.text = getString(labelRes)
    }

    private fun setCompanionIdle() {
        btnCompanionDownload?.isEnabled = true
        btnCompanionUpload?.isEnabled = true
        companionProgress?.visibility = View.GONE
    }

    /** Persistent inline result under the buttons — never a toast. */
    private fun setCompanionStatus(text: String) {
        textCompanionStatus?.text = text
        textCompanionStatus?.visibility = View.VISIBLE
    }

    /** The owner-provided full message for a restore failure (August 5,
     *  2026): each internal cause maps to one complete, standalone sentence
     *  — never assembled from a template + fragment. */
    private fun companionFailMessage(reason: CompanionRoleplayRestoreManager.FailReason): String =
        getString(
            when (reason) {
                CompanionRoleplayRestoreManager.FailReason.MEMORY_UNAVAILABLE ->
                    R.string.companion_backup_err_needs_memory_repair
                CompanionRoleplayRestoreManager.FailReason.LOREBOOK_UNAVAILABLE ->
                    R.string.companion_backup_err_needs_lorebook_repair
                CompanionRoleplayRestoreManager.FailReason.IMAGES_WRITE_FAILED,
                CompanionRoleplayRestoreManager.FailReason.JOURNAL_WRITE_FAILED,
                CompanionRoleplayRestoreManager.FailReason.DATABASE_WRITE_FAILED,
                CompanionRoleplayRestoreManager.FailReason.SETTINGS_WRITE_FAILED ->
                    R.string.companion_backup_err_restore_write_failed
            }
        )

    /* ---------- export (Download Backup, §5) ---------- */

    private fun onCompanionDownload() {
        // Picker first (§4/§5 step 3): the user chooses where to save, then
        // the archive is built and written there. nowIso is the same date
        // source the Portable Data Copy file name uses.
        val stamp = MemoryStore.nowIso().substring(0, 10)
        companionExportLauncher.launch(CompanionBackupFormat.defaultFileName(stamp))
    }

    private fun onCompanionExportDestination(uri: Uri?) {
        if (uri == null) return // cancelled: nothing changed, nothing to say
        setCompanionBusy(R.string.companion_backup_backing_up)
        runOffThread {
            val staged = File(cacheDir, "companion_backup_stage_${System.nanoTime()}.zip")
            // Collect/assemble first, in its own failure scope, so a read-side
            // problem is never reported as a destination-write problem.
            try {
                val build = CompanionBackupExporter.buildBackupZip(
                    this, staged, validateAssignedImages = true
                )
                val refusalMessage = when (build) {
                    is CompanionBackupExporter.BuildResult.Ok -> null
                    CompanionBackupExporter.BuildResult.MemoryUnavailable ->
                        R.string.companion_backup_err_needs_memory_repair
                    CompanionBackupExporter.BuildResult.LorebookUnavailable ->
                        R.string.companion_backup_err_needs_lorebook_repair
                    CompanionBackupExporter.BuildResult.ProfileImageUnavailable ->
                        R.string.companion_backup_err_image_unavailable
                }
                if (refusalMessage != null) {
                    runCatching { if (staged.exists()) staged.delete() }
                    runOnUiThread {
                        setCompanionIdle()
                        showCompanionSaveFailed(refusalMessage)
                    }
                    return@runOffThread
                }
            } catch (e: Exception) {
                runCatching { if (staged.exists()) staged.delete() }
                try {
                    MemoryLog.log(this, "CompanionBackup", "error",
                        "Companion backup collection failed (${e.javaClass.simpleName}).")
                } catch (_: Exception) { }
                runOnUiThread {
                    setCompanionIdle()
                    showCompanionSaveFailed(R.string.companion_backup_err_data_unreadable)
                }
                return@runOffThread
            }
            try {
                // Same write-then-verify contract as the readable chat backup:
                // the destination only counts once its bytes hash identically.
                val expectedSha = sha256(staged)
                contentResolver.openOutputStream(uri, "wt")?.use { out ->
                    staged.inputStream().use { it.copyTo(out) }
                } ?: throw IllegalStateException("could not open destination")
                val (actualSha, _) = contentResolver.openInputStream(uri)?.use { sha256WithSize(it) }
                    ?: throw IllegalStateException("could not reopen destination")
                if (!MessageDigest.isEqual(expectedSha, actualSha)) {
                    discardReadableDestination(uri) // shared discard-unverified-destination helper
                    runOnUiThread {
                        setCompanionIdle()
                        showCompanionSaveFailed(R.string.companion_backup_err_save_location_failed)
                    }
                    return@runOffThread
                }

                val where = BackupLocationDisplay.describeSaveAs(this, uri)
                runOnUiThread {
                    setCompanionIdle()
                    val destination = where.breadcrumb ?: where.providerLabel
                        ?: getString(R.string.backup_location_selected_generic)
                    setCompanionStatus(getString(R.string.companion_backup_saved_to, destination))
                }
            } catch (e: Exception) {
                discardReadableDestination(uri)
                try {
                    MemoryLog.log(this, "CompanionBackup", "error",
                        "Companion backup save failed (${e.javaClass.simpleName}).")
                } catch (_: Exception) { }
                runOnUiThread {
                    setCompanionIdle()
                    showCompanionSaveFailed(R.string.companion_backup_err_save_location_failed)
                }
            } finally {
                runCatching { if (staged.exists()) staged.delete() }
            }
        }
    }

    private fun showCompanionSaveFailed(messageRes: Int) {
        showNoticeDialog(getString(messageRes))
    }

    /* ---------- restore (Upload Backup, §6) ---------- */

    private fun onCompanionImportPicked(uri: Uri) {
        setCompanionBusy(R.string.companion_backup_restoring)
        runOffThread {
            // §6.1 step 1: read the selected file completely into private
            // staging; every later step works from this verified copy.
            val staged = File(cacheDir, "companion_restore_stage_${System.nanoTime()}.zip")
            try {
                contentResolver.openInputStream(uri)?.use { input ->
                    staged.outputStream().use { input.copyTo(it) }
                } ?: throw IllegalStateException("could not open selected file")
            } catch (_: Exception) {
                runCatching { staged.delete() }
                runOnUiThread {
                    setCompanionIdle()
                    showNoticeDialog(getString(R.string.companion_backup_err_damaged))
                }
                return@runOffThread
            }

            when (val verdict = CompanionBackupValidator.validate(staged)) {
                CompanionBackupValidator.Verdict.WrongFile -> companionReject(staged, R.string.companion_backup_err_wrong_file)
                CompanionBackupValidator.Verdict.NewerFormat -> companionReject(staged, R.string.companion_backup_err_newer)
                CompanionBackupValidator.Verdict.Damaged -> companionReject(staged, R.string.companion_backup_err_damaged)
                is CompanionBackupValidator.Verdict.Valid -> {
                    val manifest = verdict.manifest
                    // Known-impossible restores are refused BEFORE the §6.2
                    // confirmation, so the user never confirms a replace that
                    // was already doomed. Nothing has been touched.
                    val preflight = CompanionRoleplayRestoreManager.preflightFailure(this, manifest)
                    if (preflight != null) {
                        runCatching { staged.delete() }
                        runOnUiThread {
                            setCompanionIdle()
                            showNoticeDialog(companionFailMessage(preflight))
                        }
                        return@runOffThread
                    }
                    val needsConfirmation = CompanionRoleplayRestoreManager.hasExistingData(this)
                    runOnUiThread {
                        if (needsConfirmation) {
                            showCompanionReplaceConfirmation(manifest, staged)
                        } else {
                            // Fresh install (§6.2): no confirmation needed.
                            executeCompanionRestore(manifest, staged)
                        }
                    }
                }
            }
        }
    }

    private fun companionReject(staged: File, messageRes: Int) {
        runCatching { staged.delete() }
        runOnUiThread {
            setCompanionIdle()
            showNoticeDialog(getString(messageRes))
        }
    }

    /** §6.2/§9: one confirmation when any covered data already exists.
     *  Cancel makes no changes. */
    private fun showCompanionReplaceConfirmation(manifest: CompanionBackupManifest, staged: File) {
        if (isFinishing) {
            runCatching { staged.delete() }
            return
        }
        // The spinner pauses while the question is up; the buttons stay
        // disabled so a second flow can't start underneath the dialog.
        companionProgress?.visibility = View.GONE
        MaterialAlertDialogBuilder(this, R.style.App_MaterialAlertDialog)
            .setTitle(R.string.companion_backup_confirm_title)
            .setMessage(R.string.companion_backup_confirm_body)
            .setPositiveButton(R.string.companion_backup_confirm_replace) { _, _ ->
                executeCompanionRestore(manifest, staged)
            }
            .setNegativeButton(R.string.btn_cancel) { _, _ ->
                runCatching { staged.delete() }
                setCompanionIdle()
            }
            .setOnCancelListener {
                runCatching { staged.delete() }
                setCompanionIdle()
            }
            .show()
    }

    private fun executeCompanionRestore(manifest: CompanionBackupManifest, staged: File) {
        setCompanionBusy(R.string.companion_backup_restoring)
        setDatabaseMutationRunning(true)
        runOffThread {
            val result = try {
                CompanionRoleplayRestoreManager.restore(this, manifest, staged)
            } finally {
                runCatching { staged.delete() }
            }
            runOnUiThread {
                setDatabaseMutationRunning(false)
                setCompanionIdle()
                when (result) {
                    is CompanionRoleplayRestoreManager.RestoreResult.Success -> {
                        // §7: the other screens refresh through their existing
                        // on-resume/change-listener paths; this screen's own
                        // status rows refresh here.
                        refreshBackupStatus()
                        if (result.removedLinks.isEmpty()) {
                            setCompanionStatus(getString(R.string.companion_backup_success))
                        } else {
                            showCompanionRestoreReport(result.removedLinks)
                        }
                    }
                    is CompanionRoleplayRestoreManager.RestoreResult.Failed -> {
                        refreshBackupStatus()
                        showNoticeDialog(companionFailMessage(result.reason))
                    }
                }
            }
        }
    }

    /** §6.5/§9: the stay-until-dismissed report, matching the screen's
     *  existing import-report pattern. Shown only when lorebook connections
     *  were removed. */
    private fun showCompanionRestoreReport(removedLinks: List<RemovedLorebookLink>) {
        if (isFinishing) return
        val lines = removedLinks.joinToString("\n") {
            getString(R.string.companion_backup_report_line, it.companionLabel, it.lorebookName)
        }
        val body = getString(R.string.companion_backup_report_intro) + "\n\n" + lines +
            "\n\n" + getString(R.string.companion_backup_report_footer)
        MaterialAlertDialogBuilder(this, R.style.App_MaterialAlertDialog)
            .setTitle(R.string.companion_backup_report_title)
            .setMessage(body)
            .setPositiveButton(R.string.btn_ok) { _, _ -> }
            .show()
    }

    /* ------------------------------ 8. reset (destructive) ------------------------------ */

    private fun showResetDialog() {
        if (!MemoryStore.isProvisioned(this)) {
            showNoticeDialog(getString(R.string.memory_not_provisioned_toast))
            return
        }
        val backupBox = MaterialCheckBox(this).apply {
            setText(R.string.mem_reset_backup)
            isChecked = true
        }
        val pad = (UiAppearance.dimension(resources, R.dimen.preserved_runtime_memory_backup_restore_activity_dimension_2)).toInt()
        val container = LinearLayout(this).apply {
            orientation = UiAppearance.integer(this@MemoryBackupRestoreActivity, R.attr.appMemoryBackupRestoreActivityPreservedAppearance8)
            setPadding(pad, pad, pad, UiAppearance.pixels(this@MemoryBackupRestoreActivity.resources, R.dimen.preserved_runtime_memory_backup_restore_activity_appearance_1))
            addView(backupBox)
        }
        MaterialAlertDialogBuilder(this, R.style.App_MaterialAlertDialog)
            .setTitle(R.string.mem_reset_title)
            .setMessage(R.string.mem_reset_message)
            .setView(container)
            .setPositiveButton(R.string.mem_reset_confirm) { _, _ -> doReset(backupBox.isChecked) }
            .setNegativeButton(R.string.btn_cancel) { _, _ -> }
            .show()
    }

    private fun doReset(backupFirst: Boolean) {
        runOffThread {
            var backupName: String? = null
            if (backupFirst && MemoryExporter.isChatListUnavailable(this)) {
                runOnUiThread { showChatBackupUnavailableDialog() }
                return@runOffThread
            }
            if (backupFirst) {
                backupName = MemoryExporter.writeBackupNow(this)
                if (backupName == null) {
                    runOnUiThread {
                        if (!isFinishing) {
                            MaterialAlertDialogBuilder(this, R.style.App_MaterialAlertDialog)
                                .setTitle(R.string.mem_reset_title)
                                .setMessage(R.string.mem_reset_backup_failed)
                                .setPositiveButton(R.string.btn_ok) { _, _ -> }
                                .show()
                        }
                    }
                    return@runOffThread
                }
            }
            MemoryStore.getInstance(this).resetAllMemoryData()
            runOnUiThread {
                val msg = if (backupName != null) getString(R.string.mem_reset_done_backup, backupName)
                else getString(R.string.mem_reset_done)
                if (!isFinishing) {
                    MaterialAlertDialogBuilder(this, R.style.App_MaterialAlertDialog)
                        .setMessage(msg)
                        .setPositiveButton(R.string.btn_ok) { _, _ -> }
                        .show()
                }
                refreshBackupStatus()
            }
        }
    }

    /* ------------------------------ helpers ------------------------------ */

    /**
     * All store work off the main thread; a failure becomes a persistent
     * dialog with GENERIC wording — never a toast, and never raw exception
     * text on screen (owner corrections, July 22 2026). The class name only
     * (no message — messages can embed paths/URIs) goes to the local Memory
     * log for diagnosis.
     *
     * [containOutOfMemory] is only for work with no UI state to restore on
     * failure (the manual export): a large export can run out of memory, and
     * the failure dialog is shown instead of letting it crash the app.
     */
    private fun runOffThread(containOutOfMemory: Boolean = false, work: () -> Unit) {
        Thread {
            try {
                work()
            } catch (e: Throwable) {
                if (e !is Exception && !(containOutOfMemory && e is OutOfMemoryError)) throw e
                try {
                    MemoryLog.log(this, "BackupScreen", "error",
                        "Backup screen operation failed (${e.javaClass.simpleName}).")
                } catch (_: Exception) { /* logging is best-effort */ }
                runOnUiThread {
                    showNoticeDialog(
                        getString(R.string.backup_operation_failed_body),
                        getString(R.string.backup_operation_failed_title)
                    )
                }
            }
        }.start()
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        if (!isBackupOptionsPage && !isRestoreOptionsPage) adjustPaddings()
    }

    private fun adjustPaddings() {
        if (Build.VERSION.SDK_INT < 35) return
        try {
            actionBar?.setPadding(
                UiAppearance.pixels(this@MemoryBackupRestoreActivity.resources, R.dimen.preserved_runtime_memory_backup_restore_activity_appearance_2),
                window.decorView.rootWindowInsets.getInsets(WindowInsets.Type.statusBars()).top,
                UiAppearance.pixels(this@MemoryBackupRestoreActivity.resources, R.dimen.preserved_runtime_memory_backup_restore_activity_appearance_3),
                UiAppearance.pixels(this@MemoryBackupRestoreActivity.resources, R.dimen.preserved_runtime_memory_backup_restore_activity_appearance_4)
            )
            val scroll = findViewById<ScrollView>(R.id.scroll)
            scroll?.setPadding(
                UiAppearance.pixels(this@MemoryBackupRestoreActivity.resources, R.dimen.preserved_runtime_memory_backup_restore_activity_appearance_5),
                UiAppearance.pixels(this@MemoryBackupRestoreActivity.resources, R.dimen.preserved_runtime_memory_backup_restore_activity_appearance_6),
                UiAppearance.pixels(this@MemoryBackupRestoreActivity.resources, R.dimen.preserved_runtime_memory_backup_restore_activity_appearance_7),
                window.decorView.rootWindowInsets.getInsets(WindowInsets.Type.navigationBars()).bottom + UiAppearance.pixels(this@MemoryBackupRestoreActivity.resources, R.dimen.preserved_runtime_memory_backup_restore_activity_spacing_1)
            )
        } catch (_: Exception) { /* unused */ }
    }

    private fun pxToDp(px: Int): Int {
        val density = resources.displayMetrics.density
        return (px * density).toInt()
    }

    private fun isDarkThemeEnabled(): Boolean {
        return when (resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) {
            Configuration.UI_MODE_NIGHT_YES -> true
            else -> false
        }
    }
}
