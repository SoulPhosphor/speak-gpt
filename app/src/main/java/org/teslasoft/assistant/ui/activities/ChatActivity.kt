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

import org.teslasoft.assistant.providers.ProviderFailureLoggingPolicy
import org.teslasoft.assistant.preferences.damaged.DamagedChatOperation
import org.teslasoft.assistant.tts.api.*
import org.teslasoft.assistant.preferences.tts.TtsVoiceSelection
import org.teslasoft.assistant.preferences.tts.TtsVoiceKind
import android.Manifest
import android.annotation.SuppressLint
import android.content.BroadcastReceiver
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.content.res.ColorStateList
import android.content.res.Configuration
import android.content.res.Configuration.KEYBOARD_QWERTY
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.drawable.Drawable
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTrack
import android.media.MediaPlayer
import android.media.MediaRecorder
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Parcelable
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.provider.DocumentsContract
import android.provider.MediaStore
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.text.Editable
import android.text.TextWatcher
import android.transition.TransitionInflater
import android.util.SparseArray
import android.util.Base64
import android.util.Log
import android.view.KeyEvent
import android.view.Menu
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.ViewOutlineProvider
import android.view.animation.Animation
import android.view.animation.AnimationUtils
import android.widget.EditText
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.PopupMenu
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import android.window.OnBackInvokedDispatcher
import androidx.activity.OnBackPressedCallback
import androidx.activity.SystemBarStyle
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.content.res.AppCompatResources
import androidx.constraintlayout.widget.ConstraintLayout
import androidx.coordinatorlayout.widget.CoordinatorLayout
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.core.content.res.ResourcesCompat
import androidx.core.graphics.createBitmap
import androidx.core.graphics.drawable.DrawableCompat
import androidx.core.graphics.scale
import androidx.core.net.toUri
import androidx.core.util.Pair
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.lifecycleScope
import androidx.interpolator.view.animation.FastOutLinearInInterpolator
import androidx.interpolator.view.animation.LinearOutSlowInInterpolator
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.aallam.ktoken.Encoding
import com.aallam.ktoken.Tokenizer
import com.aallam.openai.api.chat.ChatCompletionChunk
import com.aallam.openai.api.chat.ChatCompletionRequest
import com.aallam.openai.api.chat.StreamOptions
import com.aallam.openai.api.chat.ChatMessage
import com.aallam.openai.api.chat.ChatRole
import com.aallam.openai.api.chat.ContentPart
import com.aallam.openai.api.chat.FunctionCall
import com.aallam.openai.api.chat.ImagePart
import com.aallam.openai.api.chat.TextPart
import com.aallam.openai.api.chat.ToolCall
import com.aallam.openai.api.chat.ToolChoice
import com.aallam.openai.api.chat.ToolId
import com.aallam.openai.api.chat.chatCompletionRequest
import com.aallam.openai.api.completion.CompletionRequest
import com.aallam.openai.api.completion.TextCompletion
import com.aallam.openai.api.core.Role
import com.aallam.openai.api.http.Timeout
import com.aallam.openai.api.logging.LogLevel
import com.aallam.openai.api.logging.Logger
import com.aallam.openai.api.model.ModelId
import com.aallam.openai.client.LoggingConfig
import com.aallam.openai.client.OpenAI
import com.aallam.openai.client.OpenAIConfig
import com.aallam.openai.client.OpenAIHost
import com.aallam.openai.client.RetryStrategy
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.button.MaterialButton
import com.google.android.material.elevation.SurfaceColors
import com.google.android.material.checkbox.MaterialCheckBox
import com.google.android.material.progressindicator.CircularProgressIndicator
import com.google.android.material.snackbar.Snackbar
import com.google.mlkit.nl.languageid.LanguageIdentification
import com.google.mlkit.nl.languageid.LanguageIdentifier
import eightbitlab.com.blurview.BlurView
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.async
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
// import kotlinx.io.files.Path
// import kotlinx.io.files.SystemFileSystem
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.add
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import org.teslasoft.assistant.ui.chat.parallel.*
import org.teslasoft.assistant.conversation.parallel.ParallelChatTitles
import org.teslasoft.assistant.conversation.responsegroups.*
import org.teslasoft.assistant.conversation.setup.ExperimentalSetup
import org.teslasoft.assistant.R
import org.teslasoft.assistant.conversation.ConversationMode
import org.teslasoft.assistant.conversation.CompanionSelectionPolicy
import org.teslasoft.assistant.conversation.NewConversationCoordinator
import org.teslasoft.assistant.conversation.PendingConversationState
import org.teslasoft.assistant.preferences.ApiEndpointPreferences
import org.teslasoft.assistant.preferences.PersonaPreferences
import org.teslasoft.assistant.preferences.ActivationPromptPreferences
import org.teslasoft.assistant.preferences.ChatPreferences
import org.teslasoft.assistant.preferences.ChatStorageHealth
import org.teslasoft.assistant.preferences.username.DefaultUsernameFill
import org.teslasoft.assistant.reasoning.LegacyReasoningRepair
import org.teslasoft.assistant.preferences.MessageCompletionState
import org.teslasoft.assistant.preferences.ResponseLifecycle
import org.teslasoft.assistant.preferences.ResponseLifecycleRecorder
import org.teslasoft.assistant.conversation.reply.GenerationRequestContext
import org.teslasoft.assistant.conversation.reply.ReplyRun.ClaimedTerminal
import org.teslasoft.assistant.conversation.reply.ReplyPiece
import org.teslasoft.assistant.conversation.reply.ReasoningObservationContext
import org.teslasoft.assistant.preferences.FavoriteModelsPreferences
import org.teslasoft.assistant.preferences.RecentModelsPreferences
import org.teslasoft.assistant.preferences.dto.FavoriteModelObject
import org.teslasoft.assistant.providers.RecentOnlyProvidersStore
import org.teslasoft.assistant.providers.NewChatProviderRestore
import org.teslasoft.assistant.providers.ProviderRoutingBlockedException
import org.teslasoft.assistant.providers.ProviderRoutingDiagnostics
import org.teslasoft.assistant.providers.ProviderRoutingResolver
import org.teslasoft.assistant.providers.ProviderRoutingSerializer
import org.teslasoft.assistant.providers.ReportedProviderParser
import org.teslasoft.assistant.providers.ProviderDiagnosticSnapshot
import org.teslasoft.assistant.providers.PromptCachingCatalogEvidence
import org.teslasoft.assistant.providers.PromptCachingCatalogReusePolicy
import org.teslasoft.assistant.providers.PromptCachingPolicy
import org.teslasoft.assistant.providers.PromptCachingRequestSerializer
import org.teslasoft.assistant.providers.RoutingBlock
import org.teslasoft.assistant.preferences.GlobalPreferences
import org.teslasoft.assistant.preferences.includes.ChatInclude
import org.teslasoft.assistant.preferences.includes.CanonicalConversationMessage
import org.teslasoft.assistant.preferences.includes.DocumentImporter
import org.teslasoft.assistant.preferences.includes.ImageCapability
import org.teslasoft.assistant.preferences.includes.ImageCapabilityBlocker
import org.teslasoft.assistant.preferences.includes.ImageCapabilityDecision
import org.teslasoft.assistant.preferences.includes.ImageCapabilityMetadataClient
import org.teslasoft.assistant.preferences.includes.ImageCapabilityResolver
import org.teslasoft.assistant.preferences.includes.ImageCapabilityScope
import org.teslasoft.assistant.preferences.includes.ImageCapabilityStore
import org.teslasoft.assistant.preferences.includes.ImageCapabilityWarningStore
import org.teslasoft.assistant.preferences.includes.ImageImporter
import org.teslasoft.assistant.preferences.includes.ImageRoutingConfig
import org.teslasoft.assistant.preferences.includes.IncludeAuxiliaryRequestPolicy
import org.teslasoft.assistant.preferences.includes.IncludeForm
import org.teslasoft.assistant.preferences.includes.IncludeKind
import org.teslasoft.assistant.preferences.includes.IncludeMessageProjection
import org.teslasoft.assistant.preferences.includes.IncludeRenderer
import org.teslasoft.assistant.preferences.includes.RenderedImagePart
import org.teslasoft.assistant.preferences.includes.RenderedSegment
import org.teslasoft.assistant.preferences.includes.IncludeNotice
import org.teslasoft.assistant.preferences.includes.PdfAttachmentStore
import org.teslasoft.assistant.preferences.includes.PdfFallbackExtractor
import org.teslasoft.assistant.preferences.includes.PdfImporter
import org.teslasoft.assistant.preferences.includes.PdfIncludeLifecycle
import org.teslasoft.assistant.preferences.includes.NativePdfPayload
import org.teslasoft.assistant.preferences.includes.PdfCapability
import org.teslasoft.assistant.preferences.includes.PdfCapabilityProvider
import org.teslasoft.assistant.preferences.includes.PdfDeliveryPolicy
import org.teslasoft.assistant.preferences.includes.XaiPdfFiles
import org.teslasoft.assistant.preferences.includes.PdfCapabilityMetadataClient
import org.teslasoft.assistant.preferences.includes.PdfCapabilityResolver
import org.teslasoft.assistant.preferences.includes.PdfCapabilityStore
import org.teslasoft.assistant.preferences.includes.PdfRequestSerializer
import org.teslasoft.assistant.preferences.includes.PdfRoutingConfig
import org.teslasoft.assistant.preferences.includes.IncludeTextPolicy
import org.teslasoft.assistant.preferences.includes.PersistentIncludeContext
import org.teslasoft.assistant.preferences.includes.SummarizerSafeIncludeProjectionBuilder
import org.teslasoft.assistant.preferences.includes.StableAttachmentReference
import org.teslasoft.assistant.preferences.backup.readable.ReadableChatFormats
import org.teslasoft.assistant.preferences.chatnavigation.ChatNavigationRepository
import org.teslasoft.assistant.preferences.chatsearch.SearchTargetResolver
import org.teslasoft.assistant.ui.util.ChangeUsernameDialog
import org.teslasoft.assistant.ui.util.UsernameFillNoticeDialog
import org.teslasoft.assistant.ui.util.ChatDeletionRequestCoordinator
import org.teslasoft.assistant.ui.util.ChatExportDialog
import org.teslasoft.assistant.ui.util.EditChatTitleDialog
import org.teslasoft.assistant.ui.util.IncludeEditDialog
import org.teslasoft.assistant.ui.chat.ChatBackgroundActivity
import org.teslasoft.assistant.ui.conversationindex.ConversationIndexingIcon
import org.teslasoft.assistant.ui.chat.ChatMemoryScan
import org.teslasoft.assistant.ui.chat.MemoryAttachmentController
import org.teslasoft.assistant.ui.util.IncludeStripController
import org.teslasoft.assistant.ui.util.IncludesPopupController
import org.teslasoft.assistant.ui.util.LocalWhisperMissingDialog
import org.teslasoft.assistant.ui.util.LocalWhisperFailedDialog
import org.teslasoft.assistant.ui.chat.LocalWhisperFailureReport
import org.teslasoft.assistant.stt.api.ApiSttSettings
import org.teslasoft.assistant.stt.api.SttTransport
import org.teslasoft.assistant.stt.api.SttWording
import org.teslasoft.assistant.util.AvatarRefreshCoordinator
import org.teslasoft.assistant.util.ProfileImageResolver
import org.teslasoft.assistant.preferences.LogitBiasPreferences
import org.teslasoft.assistant.preferences.Preferences
import org.teslasoft.assistant.preferences.SecurePrefs
import org.teslasoft.assistant.preferences.memory.ActiveMemoryAttribution
import org.teslasoft.assistant.preferences.memory.ActiveMemoryReference
import org.teslasoft.assistant.preferences.memory.MemoryStore
import org.teslasoft.assistant.preferences.lorebook.LoreBookBudget
import org.teslasoft.assistant.preferences.lorebook.LorebookLimits
import org.teslasoft.assistant.preferences.memory.context.EarlierUserMessages
import org.teslasoft.assistant.preferences.memory.context.ContextHelperNotice
import org.teslasoft.assistant.ui.activities.memory.ContextHelperErrorDialog
import org.teslasoft.assistant.preferences.memory.context.HelperConversation
import org.teslasoft.assistant.preferences.lorebook.ChatLoreBookSelection
import org.teslasoft.assistant.preferences.lorebook.LoreBookInjectionLog
import org.teslasoft.assistant.preferences.lorebook.LoreBookMatch
import org.teslasoft.assistant.preferences.lorebook.LoreBookStore
import org.teslasoft.assistant.preferences.lorebook.LoreDedup
import org.teslasoft.assistant.preferences.dto.ApiEndpointObject
import org.teslasoft.assistant.stt.LocalWhisperEngine
import org.teslasoft.assistant.stt.LocalWhisperFailure
import org.teslasoft.assistant.stt.LocalWhisperTranscription
import org.teslasoft.assistant.stt.SpeechTextFormatter
import org.teslasoft.assistant.stt.LocalWhisperModels
import org.teslasoft.assistant.stt.LocalWhisperStorage
import org.teslasoft.assistant.service.GenerationForegroundService
import org.teslasoft.assistant.service.HandsFreeService
import org.teslasoft.assistant.theme.ThemeManager
import org.teslasoft.assistant.ui.DatabaseRecoveryFlows
import org.teslasoft.assistant.ui.PortableRestoreOutcomeFlow
import org.teslasoft.assistant.ui.PortableRestoreRecoveryFlow
import org.teslasoft.assistant.preferences.backup.portable.PortableRestoreProcessGate
import org.teslasoft.assistant.ui.adapters.chat.ChatAdapter
import org.teslasoft.assistant.usage.ConversationUsageSummary
import org.teslasoft.assistant.usage.ProviderUsageAttempt
import org.teslasoft.assistant.usage.GenerationAttemptFailureException
import org.teslasoft.assistant.usage.ProviderUsageSnapshot
import org.teslasoft.assistant.usage.TokenCounts
import org.teslasoft.assistant.usage.TokenPricingCatalog
import org.teslasoft.assistant.usage.TokenPricingCatalogClient
import org.teslasoft.assistant.usage.TokenPricingSnapshot
import org.teslasoft.assistant.usage.TokenUsageAccounting
import org.teslasoft.assistant.usage.TurnUsageRecord
import org.teslasoft.assistant.usage.UsageCategory
import org.teslasoft.assistant.usage.UsageFunction
import org.teslasoft.assistant.usage.UsageSection
import org.teslasoft.assistant.usage.UsageLog
import org.teslasoft.assistant.usage.UsageLogStore
import org.teslasoft.assistant.ui.chat.ChatTranscriptLayoutManager
import org.teslasoft.assistant.ui.chat.MessageTextHighlight
import org.teslasoft.assistant.ui.chat.ChatComposerLayout
import org.teslasoft.assistant.ui.chat.ChatExportFormat
import org.teslasoft.assistant.ui.chat.ChatExportFormatter
import org.teslasoft.assistant.ui.chat.FirstMessagePortraitInset
import org.teslasoft.assistant.preferences.MessageBookmarks
import org.teslasoft.assistant.preferences.MessageVisibility
import org.teslasoft.assistant.ui.util.UnhideAllMessagesDialog
import org.teslasoft.assistant.ui.chat.BookmarkNavigation
import org.teslasoft.assistant.ui.chat.BookmarkNavigationController
import org.teslasoft.assistant.ui.chat.ChatBookmarkActions
import org.teslasoft.assistant.ui.chat.ChatJumpButtonsController
import org.teslasoft.assistant.ui.chat.ChatExportMessage
import org.teslasoft.assistant.ui.chat.ChatExportOptions
import org.teslasoft.assistant.ui.chat.ChatExportPdfWriter
import org.teslasoft.assistant.ui.chat.ChatImeInsetLayout
import org.teslasoft.assistant.ui.chat.ChatTranscriptRecyclerView
import org.teslasoft.assistant.ui.chat.ResizeTrace
import org.teslasoft.assistant.ui.chat.StreamingBubbleScrollPolicy
import org.teslasoft.assistant.ui.chat.ChatNameStyle
import org.teslasoft.assistant.ui.chat.ChatSpeakerNames
import org.teslasoft.assistant.ui.chat.ChatSelectionMode
import org.teslasoft.assistant.ui.chat.ExperimentalModeHint
import org.teslasoft.assistant.conversation.ExperimentalMode
import org.teslasoft.assistant.ui.chat.ChatExportBuilder
import org.teslasoft.assistant.ui.drawer.ChatDrawerController
import org.teslasoft.assistant.ui.fragments.dialogs.EditApiEndpointDialogFragment
import org.teslasoft.assistant.ui.fragments.dialogs.AdvancedModelSelectorDialogFragment
import org.teslasoft.assistant.ui.fragments.dialogs.QuickSettingsBottomSheetDialogFragment
import org.teslasoft.assistant.ui.fragments.tabs.PlaygroundFragment
import org.teslasoft.assistant.ui.onboarding.WelcomeActivity
import org.teslasoft.assistant.ui.permission.CameraPermissionActivity
import org.teslasoft.assistant.ui.permission.MicrophonePermissionActivity
import org.teslasoft.assistant.util.Hash
import org.teslasoft.assistant.util.GenErrorResult
import org.teslasoft.assistant.util.FrozenChatPayload
import org.teslasoft.assistant.util.FrozenNativeDocumentPayload
import org.teslasoft.assistant.util.GenErrorCode
import org.teslasoft.assistant.util.GenerationErrorClassifier
import org.teslasoft.assistant.imagegen.CreateImageTool
import org.teslasoft.assistant.imagegen.ImageConfirmationSpeech
import org.teslasoft.assistant.imagegen.ImageErrorCause
import org.teslasoft.assistant.imagegen.ImageErrorSanitizer
import org.teslasoft.assistant.imagegen.ImageGenerationEventLog
import org.teslasoft.assistant.imagegen.ImageFailureAction
import org.teslasoft.assistant.imagegen.GeneratedImageFiles
import org.teslasoft.assistant.imagegen.GeneratedImageMetadata
import org.teslasoft.assistant.imagegen.ImageGenerationJobRegistry
import org.teslasoft.assistant.imagegen.ImageShape
import org.teslasoft.assistant.imagegen.ImageQuality
import org.teslasoft.assistant.imagegen.ImageGenerationRequest
import org.teslasoft.assistant.imagegen.imageFailureMessageRes
import org.teslasoft.assistant.imagegen.imageFailureProviderDetailBlock
import org.teslasoft.assistant.imagegen.ImageProviderAdapters
import org.teslasoft.assistant.imagegen.ImagineCommand
import org.teslasoft.assistant.imagegen.StreamedToolCallAssembler
import org.teslasoft.assistant.imagegen.ToolCapability
import org.teslasoft.assistant.imagegen.ToolCapabilityScope
import org.teslasoft.assistant.imagegen.ToolCapabilityStore
import org.teslasoft.assistant.imagegen.ToolSupportClassifier
import org.teslasoft.assistant.imagegen.failureActionFor
import org.teslasoft.assistant.util.LocaleParser
import org.teslasoft.assistant.util.ModelContextCapacity
import org.teslasoft.assistant.util.ModelContextDecision
import org.teslasoft.assistant.util.RequestCapacity
import org.teslasoft.assistant.util.MessageLengthLimit
import org.teslasoft.assistant.util.RequestMessageSnapshot
import org.teslasoft.assistant.util.RequestHeapState
import org.teslasoft.assistant.util.WindowInsetsUtil
import org.teslasoft.assistant.util.chatMessage
import org.teslasoft.assistant.util.providerDetailBlock
import org.teslasoft.assistant.util.providerLimitMessage
import org.teslasoft.assistant.util.reachedServer
import org.teslasoft.assistant.util.summarizer.CondensedRegenerationLock
import org.teslasoft.assistant.util.summarizer.CondensedBoundaryRealignment
import org.teslasoft.assistant.util.summarizer.SummarizerPromptSession
import io.ktor.client.plugins.observer.ResponseObserver
import io.ktor.client.plugins.api.Send
import io.ktor.client.plugins.api.createClientPlugin
import io.ktor.client.request.HttpRequestBuilder
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsChannel
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.content.TextContent
import io.ktor.http.isSuccess
import io.ktor.util.AttributeKey
import java.io.BufferedReader
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileNotFoundException
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStreamReader
import java.net.URL
import java.util.EnumSet
import java.util.Locale
import java.text.NumberFormat
import java.util.Optional
import java.util.concurrent.atomic.AtomicLong
import kotlin.coroutines.resume
import kotlin.time.Duration.Companion.seconds
import androidx.core.content.edit
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.asContextElement

class ChatActivity : FragmentActivity(), ChatAdapter.OnUpdateListener,
    ImageGenerationJobRegistry.Listener, PlaygroundFragment.PendingCommitHost {
    /** The conversation this screen shows (see [ChatSession]). */
    internal lateinit var session: ChatSession
    private val handsFreeMode: Boolean get() = session.handsFreeMode
    private fun setHandsFreeEngaged(engaged: Boolean) { session.setHandsFreeEngaged(engaged) }
    internal val requestState: org.teslasoft.assistant.conversation.reply.ChatRequestState
        get() = this.session.requestState
    internal val requestHooks: org.teslasoft.assistant.conversation.reply.ChatRequestHooks
        get() = this.session.requestHooks
    private var currentReplyRun: org.teslasoft.assistant.conversation.reply.ReplyRun?
        get() = this.session.currentReplyRun
        set(value) { this.session.currentReplyRun = value }
    internal val replyRun: org.teslasoft.assistant.conversation.reply.ReplyRun
        get() = this.session.replyRun

    private fun newReplyRun() { this.session.newReplyRun() }

    /** The tool calls of the turn being handled, while they are handled. */
    internal class ToolTurnSnapshot(
        val calls: List<StreamedToolCallAssembler.AssembledToolCall>,
        val originalRequest: ChatCompletionRequest?,
        val streamedText: String,
        val streamingEnabled: Boolean,
        val memoryReferences: List<ActiveMemoryReference>
    )

    private var currentToolTurn: ToolTurnSnapshot?
        get() = this.session.currentToolTurn
        set(value) { this.session.currentToolTurn = value }

    private var imageApprovalParked: Boolean
        get() = this.session.imageApprovalParked
        set(value) { this.session.imageApprovalParked = value }

    /** An image request saved while waiting, continued in this screen. */
    internal class ResumedToolTurn(
        val approval: org.teslasoft.assistant.imagegen.PendingImageApproval,
        val context: org.teslasoft.assistant.conversation.reply.ToolTurnContext?
    )

    private fun saveWaitingImageApproval() { this.session.saveWaitingImageApproval() }

    private fun forgetWaitingImageApproval() { this.session.forgetWaitingImageApproval() }

    private fun resumeWaitingImageApproval() { this.session.resumeWaitingImageApproval() }

    private suspend fun resumeToolTurn(resumed: ResumedToolTurn) { this.session.resumeToolTurn(resumed = resumed) }

    internal var attachedReply: org.teslasoft.assistant.conversation.reply.ReplyRun?
        get() = this.session.attachedReply
        set(value) { this.session.attachedReply = value }
    internal var detachReplyDisplay: (() -> Unit)?
        get() = this.session.detachReplyDisplay
        set(value) { this.session.detachReplyDisplay = value }

    private val onReplyHandedOff: (org.teslasoft.assistant.conversation.reply.ReplyRun) -> Unit
        get() = this.session.onReplyHandedOff

    private fun attachToRunningReply() { this.session.attachToRunningReply() }

    private fun takeOverRegenerationOf(rowId: String) { this.session.takeOverRegenerationOf(rowId = rowId) }

    private fun handOffRunningReply() { this.session.handOffRunningReply() }

    private val replyRunHost: org.teslasoft.assistant.conversation.reply.ReplyRunHost
        get() = this.session.replyRunHost


    companion object {
        /** What a damaged chat is labeled with when a reply saving with no
         *  screen open finds it damaged (an existing label). */
        internal val REPLY_SAVE_DETECTED_DURING =
            org.teslasoft.assistant.preferences.damaged.DamagedChatOperation.OPENING_A_CHAT

        /** Set by the launcher gate on the blank chat it opens at app start. */
        const val EXTRA_OPENED_AT_LAUNCH = "openedAtLaunch"

        /** Replace the current app task with exactly one conversation screen. */
        fun rootIntent(
            context: Context,
            chatId: String,
            chatName: String,
            pendingConversation: Boolean = false
        ): Intent = Intent(context, ChatActivity::class.java)
            .setAction(Intent.ACTION_VIEW)
            .putExtra("chatId", chatId)
            .putExtra("name", chatName)
            .putExtra("pendingConversation", pendingConversation)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)

        /** How long a manual dictation turn waits for the recogniser's final
         *  fragment after the user taps stop, before delivering what it has. */
        internal const val DICTATION_FINAL_RESULT_GRACE_MS = 1500L

        /** Gap before reopening the mic mid-dictation, matching the hands-free
         *  reopen so the recogniser has released the previous session. */
        internal const val DICTATION_REOPEN_DELAY_MS = 80L

        // Broadcast action posted by the keep-alive notifications' "Hang Up"
        // action and handled by the live ChatActivity. Package-scoped and
        // non-exported; see hangUpReceiver.
        const val ACTION_HANG_UP = "org.teslasoft.assistant.action.HANG_UP"

        // Once-per-PROCESS guard for the soft memory-degraded notice
        // (notifyMemoryDegradedOnce). Static so a new ChatActivity instance —
        // e.g. after a rotation/recreation mid-session — does not re-arm it and
        // toast the same degraded session again. compareAndSet keeps it correct
        // if the notice ever fires off more than one thread.
        internal val memoryDegradedNotified = java.util.concurrent.atomic.AtomicBoolean(false)

        /** Memory work after a finished turn runs one task at a time, off
         *  the chat's own threads. */
        internal val memoryWriteQueue = java.util.concurrent.Executors.newSingleThreadExecutor()

        /**
         * Key under which a user message stores the attachments it carried,
         * as the JSON produced by `ChatInclude.listToJson`. Absent = none, so
         * every message written by an older build reads correctly.
         *
         * It lives in the SAME map as the message text, which means
         * saveSettings() persists text and attachments together — there is no
         * window where one is written and the other is not.
         */
        const val INCLUDES_KEY = "includes"

        internal const val STATE_EXPLICIT_IMAGINE_DRAFT =
            "state_explicit_imagine_draft"
        internal const val EXTRA_QUICK_SETTINGS_COMPOSER_TOKEN = "quickSettingsComposerToken"

        // Quick Settings replaces the activity in the same process. Keep the
        // draft in memory and pass only its one-time token through the intent,
        // so even a large pasted draft fits the activity launch.
        private val quickSettingsComposerHandoffs = mutableMapOf<String, QuickSettingsComposerState>()

        /** How much of a document the bookmark-writing request sees. Enough
         *  to say what the file IS, without paying to send it all again. */
        internal const val ARTIFACT_EXCERPT_CHARS = 2000
        /** Conservative inline/base64 preflight below documented provider request ceilings. */


    }


    internal class PdfPreparationException(
        val attachmentName: String,
        cause: Throwable
    ) : Exception(cause.message, cause)

    // Init UI
    internal var messageInput: EditText? = null
    internal var btnSend: ImageButton? = null
    internal var btnMicro: ImageButton? = null
    private var btnSettings: ImageButton? = null
    private var btnChatMenu: ImageButton? = null
    internal var progress: CircularProgressIndicator? = null
    internal var chat: ChatTranscriptRecyclerView? = null
    internal var activityTitle: TextView? = null
    private var btnNewChat: ImageButton? = null
    private var fileContents: ByteArray? = null
    private var pendingChatExportBytes: ByteArray? = null
    private var actionBar: ConstraintLayout? = null
    private var btnBack: ImageButton? = null
    private var drawerController: ChatDrawerController? = null
    private var playgroundPanel: View? = null
    private var conversationMode: ConversationMode
        get() = this.session.conversationMode
        set(value) { this.session.conversationMode = value }
    private var pendingConversation: Boolean
        get() = this.session.pendingConversation
        set(value) { this.session.pendingConversation = value }

    /** True while this screen is being replaced by a fresh copy of itself after
     *  a Quick Settings change. The replacement owns the same conversation, so
     *  this finish must not treat it as an abandoned provisional chat. */
    private var recreatingForSettings = false

    // Conversation summarizer (conversation-summary-plan.md decisions 11 +
    // 16): data_alert first in the icon row (with the 1–5 count badge),
    // then the subject summary icon. The controller runs the background
    // fold-ins; it is cancelled deliberately (never an error) when this
    // screen goes away.
    private var btnConversationSummary: ImageButton? = null
    private var btnSummarizerErrors: ImageButton? = null
    private var pendingContextHelperFailure: org.teslasoft.assistant.preferences.memory.context.HelperFailure?
        get() = this.session.pendingContextHelperFailure
        set(value) { this.session.pendingContextHelperFailure = value }
    private var btnActiveProfile: ImageButton? = null
    private var summarizerErrorBadge: TextView? = null
    internal var summarizerController: org.teslasoft.assistant.util.summarizer.SummarizerController?
        get() = this.session.summarizerController
        set(value) { this.session.summarizerController = value }
    private var summarizerOperationChip: com.google.android.material.card.MaterialCardView? = null
    private var summarizerOperationSpinner: CircularProgressIndicator? = null
    private var summarizerOperationSuccess: ImageView? = null
    private var summarizerOperationText: TextView? = null
    private var summarizerOperationCancel: com.google.android.material.button.MaterialButton? = null
    private val summarizerStatusHandler = Handler(Looper.getMainLooper())
    private var projectionStatusVisible = false
    /** The header's background-work icon and popover. */
    private var backgroundActivity: ChatBackgroundActivity? = null
    private val hideSummarizerStatus = Runnable {
        projectionStatusVisible = false
        summarizerOperationChip?.visibility = View.GONE
    }
    private val summarizerListener = object :
        org.teslasoft.assistant.util.summarizer.SummarizerController.Listener {
        override fun onSummarizerStateChanged() {
            runOnUiThread {
                refreshSummarizerIcons()
                refreshManualCompactionMarker()
            }
        }

        override fun onSummarizerErrorEpisode() {
            playSummarizerErrorSignal()
        }

        override fun onSummarizerOperationChanged(
            state: org.teslasoft.assistant.util.summarizer.SummarizerController.OperationState
        ) {
            runOnUiThread { renderSummarizerOperation(state) }
        }
    }

    // Database Health A2 banner (§15.2a): persistent + dismissible per chat
    // screen — OK hides it for THIS instance only, so each new chat re-shows
    // it while a database stays disabled (the owner's re-acknowledge rule).
    private var healthBanner: LinearLayout? = null
    private var healthBannerText: TextView? = null
    private var healthBannerRepair: com.google.android.material.button.MaterialButton? = null
    private var healthBannerOk: com.google.android.material.button.MaterialButton? = null
    private var healthBannerDismissed = false

    // Which databases were degraded at the LAST banner refresh — a fresh flag
    // appearing mid-session (§15.2c) plays the distinct audio warning once,
    // in hands-free sessions only.
    private var knownDegradedTypes: Set<org.teslasoft.assistant.preferences.backup.BackupType> = emptySet()
    private var degradedBaselineTaken = false
    private var keyboardFrame: ConstraintLayout? = null
    internal var keyboardInput: ChatImeInsetLayout? = null
    internal var composerSurface: ChatComposerLayout? = null
    private var composerResizePosted = false
    private var root: ConstraintLayout? = null
    private var threadLoader: LinearLayout? = null
    private var btnAttachFile: ImageButton? = null
    private var btnChatTools: ImageButton? = null
    private var experimentalModeHint: ExperimentalModeHint? = null
    private var btnPersistentIncludes: ImageButton? = null
    private var btnExpandContent: ImageButton? = null
    private var btnCollapseContent: ImageButton? = null
    private var visionActions: LinearLayout? = null
    // Each paperclip-menu action is a labeled row, not an icon-only button.
    private var btnVisionActionCamera: View? = null
    private var btnVisionActionGallery: View? = null
    private var btnVisionActionDocument: View? = null
    private var btnToolCreateImage: View? = null
    internal data class QuickSettingsComposerState(
        val hierarchy: SparseArray<Parcelable>,
        val explicitImagineDraft: Boolean
    )

    private var quickSettingsComposerState: QuickSettingsComposerState? = null
    private var explicitImagineDraft: Boolean
        get() = this.session.explicitImagineDraft
        set(value) { this.session.explicitImagineDraft = value }

    // ---- Document includes (document-includes-plan.md) --------------------
    // Attachments the user has picked but not yet sent. Once a message goes
    // out these move into that message's own record (INCLUDES_KEY), so the
    // document text is saved atomically with the text it belongs to.
    private var includeStrip: LinearLayout? = null
    internal val memoryAttachments = MemoryAttachmentController(this) { scheduleComposerHeightUpdate() }
    private var includeStripController: IncludeStripController? = null
    private var pendingIncludes: ArrayList<ChatInclude>
        get() = this.session.pendingIncludes
        set(value) { this.session.pendingIncludes = value }
    private val pendingDocumentImports: MutableSet<String> = HashSet()
    private val pendingImageImports: MutableSet<String> = HashSet()
    // Import coroutines are scoped here so they can be cancelled when the
    // screen goes away; a job that finished decoding but never persisted its
    // include is a source of orphaned image files otherwise.
    private val imageImportScopes: MutableList<CoroutineScope> = mutableListOf()
    internal var condenseJob: Job? = null
    internal var condenseDialog: AlertDialog? = null
    private val compactionProgressDialog by lazy {
        org.teslasoft.assistant.ui.util.CompactionProgressDialog(
            this, { chatId },
            cancel = { org.teslasoft.assistant.util.summarizer.SummarizerControllerRegistry.cancel(chatId) },
            discard = {
                summarizerController?.discardFinishedCompaction()
                refreshManualCompactionMarker()
                refreshSummarizerIcons()
            },
            keep = { summarizerController?.keepFinishedCompaction() },
            failure = { showCompactionFailure(it) }
        )
    }
    /** The messages the last Compact froze, so Retry compacts them again. */
    private var lastCompactionRequest: org.teslasoft.assistant.util.summarizer.SummarizerController.Snapshot? = null
    private var lastCompactionFromScratch = false
    private var lastCompactionRedoNewest = false
    internal var reduceJob: Job? = null
    internal var reduceDialog: AlertDialog? = null
    internal val artifactJobs: MutableMap<String, Job> = HashMap()
    internal val selectionMode = ChatSelectionMode(this, object : ChatSelectionMode.Host {
        override fun setListSelectionMode(active: Boolean) {
            adapter?.setBulkActionMode(active)
        }

        override fun deleteSelected() = deleteSelectedMessages()

        override fun exportSelected() = showSelectedExportDialog()
    })
    private val textHighlight by lazy { MessageTextHighlight(this) }
    private var expandableWindowRoot: CoordinatorLayout? = null
    private var blurSelectorView: BlurView? = null

    // Init chat
    private var bookmarkNavigation: BookmarkNavigationController? = null
    private var chatSearch: org.teslasoft.assistant.ui.chat.search.ChatSearchController? = null
    private var jumpButtons: ChatJumpButtonsController? = null
    internal var messages: ArrayList<HashMap<String, Any>>
        get() = this.session.messages
        set(value) { this.session.messages = value }

    internal var chatStorageUnavailable: Boolean
        get() = this.session.chatStorageUnavailable
        set(value) { this.session.chatStorageUnavailable = value }
    internal var adapter: ChatAdapter? = null
    internal var chatMessages: ArrayList<ChatMessage>
        get() = this.session.chatMessages
        set(value) { this.session.chatMessages = value }
    private var chatMessageIncludes: ArrayList<String?>
        get() = this.session.chatMessageIncludes
        set(value) { this.session.chatMessageIncludes = value }

    // Avatar refresh coordinators, one per side (Profile Images refresh fix,
    // July 21 2026). They keep a refresh requested before the adapter exists
    // (onResume runs before the async chat load attaches it) so it is replayed
    // instead of dropped, and stamp each async resolve with a token so an
    // older resolve can never overwrite a newer picture selection.
    private val companionAvatarRefresh = AvatarRefreshCoordinator()
    private val userAvatarRefresh = AvatarRefreshCoordinator()

    private var activeRoleplayUserId: String
        get() = this.session.activeRoleplayUserId
        set(value) { this.session.activeRoleplayUserId = value }
    private var activeRoleplayUserName: String?
        get() = this.session.activeRoleplayUserName
        set(value) { this.session.activeRoleplayUserName = value }
    private var activeGlamourId: String
        get() = this.session.activeGlamourId
        set(value) { this.session.activeGlamourId = value }
    private var activeGlamourDisplayName: String?
        get() = this.session.activeGlamourDisplayName
        set(value) { this.session.activeGlamourDisplayName = value }
    private var userNameStyles: Map<String, ChatNameStyle.Override> = emptyMap()

    private var lastUserMessageForLore: String
        get() = this.session.lastUserMessageForLore
        set(value) { this.session.lastUserMessageForLore = value }

    internal var chatId: String
        get() = this.session.chatId
        set(value) { this.session.chatId = value }
    // The chat registered with DefaultUsernameFill as open on this screen.
    @Volatile private var fillOpenChatId: String? = null
    internal var chatName: String
        get() = this.session.chatName
        set(value) { this.session.chatName = value }
    private var languageIdentifier: LanguageIdentifier?
        get() = this.session.languageIdentifier
        set(value) { this.session.languageIdentifier = value }

    private var lastStreamSaveUptime: Long
        get() = this.session.lastStreamSaveUptime
        set(value) { this.session.lastStreamSaveUptime = value }
    private val STREAM_SAVE_INTERVAL_MS: Long
        get() = this.session.STREAM_SAVE_INTERVAL_MS

    internal var isRecording: Boolean
        get() = this.session.isRecording
        set(value) { this.session.isRecording = value }
    internal var transcriptionInProgress: Boolean
        get() = this.session.transcriptionInProgress
        set(value) { this.session.transcriptionInProgress = value }
    internal var keyboardMode = false
    private var autoLangDetect: Boolean
        get() = this.session.autoLangDetect
        set(value) { this.session.autoLangDetect = value }
    internal var cancelState: Boolean
        get() = this.session.cancelState
        set(value) { this.session.cancelState = value }
    private var deletingChat: Boolean
        get() = this.session.deletingChat
        set(value) { this.session.deletingChat = value }
    internal var userRequestedStop: Boolean
        get() = this.session.userRequestedStop
        set(value) { this.session.userRequestedStop = value }
    // For a brand-new chat: the decision about restoring the last successful
    // provider/model/routing, resolved during initSettings and acted on once the
    // chat UI exists (a dialog + Summoning Circle, or the API Endpoints screen).
    private var providerRestoreOutcome: NewChatProviderRestore.Outcome? = null
    private var modelRequiredDialog: AlertDialog? = null
    private val autoScrollGate = org.teslasoft.assistant.ui.chat.ChatAutoScrollGate()
    internal var disableAutoScroll: Boolean
        get() = autoScrollGate.disabled
        set(value) {
            if (value) autoScrollGate.disabled = true
            else autoScrollGate.beginTurn { chat?.releaseResizeAnchor() }
        }

    // Set when a send closes the keyboard, consumed by the first keyboard
    // change that follows, so only that one close skips the position hold.
    internal var imeClosingForSend = false
    private var inCost: Float
        get() = this.session.inCost
        set(value) { this.session.inCost = value }
    private var outCost: Float
        get() = this.session.outCost
        set(value) { this.session.outCost = value }
    private var usageIn: Int
        get() = this.session.usageIn
        set(value) { this.session.usageIn = value }
    private var usageOut: Int
        get() = this.session.usageOut
        set(value) { this.session.usageOut = value }
    private var conversationUsageSummary: ConversationUsageSummary
        get() = this.session.conversationUsageSummary
        set(value) { this.session.conversationUsageSummary = value }
    private var conversationUsageSections: List<UsageSection>
        get() = this.session.conversationUsageSections
        set(value) { this.session.conversationUsageSections = value }

    internal var ai: OpenAI?
        get() = this.session.ai
        set(value) { this.session.ai = value }
    private var openAIAI: OpenAI?
        get() = this.session.openAIAI
        set(value) { this.session.openAIAI = value }
    internal val sttGate: TtsRequestGate
        get() = this.session.sttGate
    internal var key: String?
        get() = this.session.key
        set(value) { this.session.key = value }
    private var openAIKey: String?
        get() = this.session.openAIKey
        set(value) { this.session.openAIKey = value }
    internal var model: String
        get() = this.session.model
        set(value) { this.session.model = value }
    internal var endSeparator: String
        get() = this.session.endSeparator
        set(value) { this.session.endSeparator = value }
    internal var prefix: String
        get() = this.session.prefix
        set(value) { this.session.prefix = value }
    internal var apiEndpointPreferences: ApiEndpointPreferences?
        get() = this.session.apiEndpointPreferences
        set(value) { this.session.apiEndpointPreferences = value }
    internal var logitBiasPreferences: LogitBiasPreferences?
        get() = this.session.logitBiasPreferences
        set(value) { this.session.logitBiasPreferences = value }
    internal var apiEndpointObject: ApiEndpointObject?
        get() = this.session.apiEndpointObject
        set(value) { this.session.apiEndpointObject = value }
    internal var chatStartupComplete = false

    internal data class PreparedChatStartup(
        val chatId: String,
        val chatName: String,
        val preferences: Preferences,
        val apiEndpointPreferences: ApiEndpointPreferences,
        val logitBiasPreferences: LogitBiasPreferences,
        val apiEndpointObject: ApiEndpointObject,
        val historyResult: ChatPreferences.ChatHistoryResult,
        val pendingConversation: Boolean,
        val conversationMode: ConversationMode,
        /** The reply that was being received with no screen when the history was read. */
        val replyRunAtRead: org.teslasoft.assistant.conversation.reply.ReplyRun? = null,
        val replyReadStamp: org.teslasoft.assistant.conversation.reply.ReplyRunRegistry.ReadStamp,
        val documents: List<org.teslasoft.assistant.preferences.documents.DocumentSummary>
    )

    internal data class ChatStartupResult(
        val storageLocked: Boolean,
        val restoreRecoveryRequired: Boolean = false,
        val preparedChat: PreparedChatStartup? = null
    )

    internal val parallelChat: ParallelChatController by lazy { ParallelChatController(this, object : ParallelChatController.Host {
        override val chatId get() = this@ChatActivity.chatId
        override val messages get() = this@ChatActivity.messages
        override val rawInput get() = messageInput?.text?.toString().orEmpty()
        override val includes get() = pendingIncludes.toList()
        override val manualMemoryIds get() = memoryAttachments.ids()
        override val unavailable get() = chatStorageUnavailable || deletingChat
        override val imagineCommandEnabled get() = preferences?.getImagineCommandGlobal() == true || explicitImagineDraft
        override val conversationOwner get() = session.owner
        override fun reveal(position: Int) {
            (chat?.layoutManager as? LinearLayoutManager)?.scrollToPositionWithOffset(position, 0)
                ?: chat?.scrollToPosition(position)
        }
        override suspend fun prepareBase(raw: String, setup: ExperimentalSetup): ParallelTurnBase {
            ensureImageSummaries()
            val stored = prefix + raw + endSeparator
            val companionLabel = currentCompanionLabel()
            val memoryScope = org.teslasoft.assistant.ui.chat.ChatTurnMemoryScope.current(preferences).encode()
            val canonical = ArrayList(canonicalConversationSnapshot()).apply {
                add(CanonicalConversationMessage(false, stored, pendingIncludes.map { it.forSentMessage() }))
            }
            val eligible = ExperimentalMode.requestConversation(canonical, setup.usesLastMessageOnly)
            val selected = setup.models.single { it.id == setup.primaryId }
            protectRequestImagePayloads(eligible)
            try {
                return withContext(Dispatchers.Default) {
                    val projection = freezeConversationProjection(eligible, experimentalSummarizerState(setup.usesLastMessageOnly), selected.modelId, snapshotPdfs = true)
                    val frozen = buildFrozenRegularRequest(projection, stored, selected.modelId, session.activeEndpointMaxTokens(),
                        memoryAttachments.ids(), includeModelRules = false)
                    ParallelTurnBase(frozen.payload.copy(logitBias = if (preferences?.getLogitBiasesConfigId().isNullOrEmpty() ||
                        preferences?.getLogitBiasesConfigId() == "null") logitBiasPreferences?.getLogitBiasesMap()?.toMap() else null),
                        frozen.nativePdfs, eligible.flatMap { it.includes },
                        frozen.stablePrefixCount,
                        ActiveMemoryAttribution.encode(frozen.activeMemoryReferences)?.let { mapOf(ActiveMemoryAttribution.MESSAGE_KEY to it) }.orEmpty() +
                            mapOf(org.teslasoft.assistant.preferences.memory.scan.ScanMessageScope.KEY to memoryScope),
                        storedMessage = stored, companionLabel = companionLabel, commitContext = frozen.commitContext)
                }
            } finally { releaseRequestImagePayloads() }
        }
        override fun commitTurn(raw: String, base: ParallelTurnBase, group: ResponseGroup): Boolean {
            val before = ArrayList(messages)
            val user = hashMapOf<String, Any>("message_id" to group.userMessageId, "message" to (base.storedMessage ?: raw), "isBot" to false,
                ChatAdapter.KEY_MESSAGE_TIME to System.currentTimeMillis().toString())
            stampUserIdentity(user)
            val manual = memoryAttachments.ids()
            MemoryAttachmentController.attachTo(user, manual)
            if (pendingIncludes.isNotEmpty()) user[INCLUDES_KEY] = ChatInclude.listToJson(pendingIncludes.map { it.forSentMessage() })
            val assistant = hashMapOf<String, Any>("message_id" to group.assistantMessageId, "message" to "", "isBot" to true,
                ChatAdapter.KEY_COMPANION_NAME to base.companionLabel.orEmpty(), MessageCompletionState.KEY_STATE to MessageCompletionState.STREAMING)
            ResponseGroupEdits.canonicalFields(group)[org.teslasoft.assistant.preferences.memory.scan.ScanMessageScope.KEY]?.let {
                user[org.teslasoft.assistant.preferences.memory.scan.ScanMessageScope.KEY] = it
            }
            messages.add(user); messages.add(ResponseGroupEdits.install(assistant, group))
            val firstTurn = pendingConversation
            val committed = if (firstTurn) NewConversationCoordinator(this@ChatActivity).commitPendingConversation(
                PendingConversationState(chatId, chatName, ConversationMode.CHAT), ArrayList(messages)).succeeded
                else session.saveAttachedTurn(user, manual) == ChatStorageHealth.WriteOutcome.OK
            if (!committed) { messages.clear(); messages.addAll(before); saveSettings(synchronous = true); return false }
            if (pendingConversation) finishPendingCommit()
            clearComposerAfterCommittedSend()
            pendingIncludes = arrayListOf()
            if (firstTurn) {
                savePendingIncludes(synchronous = true)
                memoryAttachments.completeSend(manual)
            }
            refreshIncludeStrip(); refreshPersistentIncludeControls()
            adapter?.notifyItemRangeInserted(before.size, 2)
            syncChatProjection(); scroll(true)
            return true
        }
        override fun save() = saveSettings(synchronous = true) == ChatStorageHealth.WriteOutcome.OK
        override fun saveModelChange() =
            saveSettings(synchronous = true, bookmarkChanged = true) == ChatStorageHealth.WriteOutcome.OK
        override fun modelChanged(position: Int, canonical: Boolean) {
            bookmarkNavigation?.refresh()
            if (canonical) onMessageEdited()
            changed(position, canonical)
        }
        override fun deletedGroupSettled(row: HashMap<String, Any>) {
            keepUsageOfDeletedRows(listOf(row))
        }
        override fun changed(position: Int, canonical: Boolean) {
            if (canonical) rebuildModelProjection()
            adapter?.notifyItemChanged(position)
            if (position == messages.lastIndex) scroll(false)
        }
        override fun busy(value: Boolean) {
            if (value) disableTurnControlsUnlessTheyAreStops() else restoreUIState()
            refreshConversationButton()
        }
        override suspend fun adopt(position: Int, discardDescendants: Boolean): Boolean {
            val row = messages.getOrNull(position) ?: return false
            val group = (ResponseGroupCodec.read(row) as? ResponseGroupRead.Valid)?.group ?: return false
            if (condensedRegenerationLockKind(position) == CondensedRegenerationLock.Kind.COMPACTION) {
                MaterialAlertDialogBuilder(this@ChatActivity, R.style.App_MaterialAlertDialog)
                    .setMessage(R.string.regenerate_unavailable_compaction).setPositiveButton(R.string.okay, null).show()
                return false
            }
            val before = org.teslasoft.assistant.util.summarizer.SummarySections.fromJson(preferences?.getSummarySections().orEmpty())
            summarySourceChangePending = true
            summarizerController?.cancelSummarizingAndWait()
            val boundary = preferences?.getManualCompactionBoundary() ?: 0
            if (discardDescendants) reconcileUsageBeforeRemoving()
            val result = ResponseGroupHistory.replace(chatId, messages,
                ResponseGroupTarget(chatId, group.assistantMessageId, group.groupId), row[ResponseGroupCodec.KEY] as String,
                ParallelResponseSelection.adopt(group), discardDescendants = discardDescendants)
            val old = ArrayList(messages)
            messages.clear(); messages.addAll(result.messages)
            if (!save()) { messages.clear(); messages.addAll(old); save(); summarySourceChangePending = false; return false }
            if (discardDescendants) realignCondensedBoundaries(position + 1, old.size)
            finishSummarySourceChange(before)
            adapter?.notifyDataSetChanged()
            if (position < boundary) { preferences?.setCompactionStale(true); askToRecompactAfterDelete(boundary, sourceChanged = true) }
            adapter?.notifyItemChanged(position)
            return true
        }
        override suspend fun beforeRegenerate(position: Int, action: suspend () -> Unit) {
            if (regenerateLockKind(position) != null) return
            if (position < messages.lastIndex && !parallelChat.confirm(getString(R.string.branch_regenerate_body), R.string.branch_regenerate_confirm)) return
            var boundary = 0
            kotlinx.coroutines.suspendCancellableCoroutine<Unit> { continuation ->
                withResummarizeDecision(position) {
                    if (continuation.isActive) {
                        boundary = preferences?.getManualCompactionBoundary() ?: 0
                        if (position < boundary) preferences?.setCompactionStale(true)
                        if (position < messages.lastIndex) truncateAfter(position)
                        continuation.resume(Unit)
                    }
                }
            }
            try { action() } finally {
                if (position < boundary) askToRecompactAfterDelete(boundary, sourceChanged = true)
            }
        }
        override suspend fun nameTurn(group: ResponseGroup, retainUsage: (org.teslasoft.assistant.usage.UsageLogEntry) -> Unit) = ParallelChatTitles.name(
            this@ChatActivity, chatId, group, AUTO_NAME_MAX_ATTEMPTS,
            { !isFinishing && !isDestroyed }, this@ChatActivity::summarizerChatTitle, this@ChatActivity::applyAutoName, retainUsage)
        override fun canonicalEdited() = onMessageEdited()
        override fun settled() {
            syncChatProjection(); summarizerCycle(); showPendingContextHelperFailure()
            ensureImageSummaries()
            val persona = messages.lastOrNull()?.let(org.teslasoft.assistant.preferences.memory.scan.ScanMessageScope::read)?.companionPersonaId
            memoryWriteQueue.execute {
                org.teslasoft.assistant.ui.chat.ChatTurnMemoryScope.ensureCompanion(applicationContext, persona)
                org.teslasoft.assistant.service.MemoryScanAutoResume.onChatReplyFinished(applicationContext)
            }
        }
    }) }

    /** One normal chat request, frozen before the visible turn is committed. */
    internal data class PreparedRegularTurn(
        val rawMessage: String,
        val storedMessage: String,
        val modelFacingMessage: String,
        val pendingIncludes: List<ChatInclude>,
        val manualMemoryIds: List<String>,
        val selectedModel: String,
        val selectedEndpointId: String,
        val request: ChatCompletionRequest,
        val payload: FrozenChatPayload,
        val activeMemoryReferences: List<ActiveMemoryReference>,
        val contextDecision: ModelContextDecision,
        val nativePdfs: List<NativePdfPayload>,
        /** Records the message in context assistance once it is sent. */
        val commitContext: () -> Unit = {},
        val recallDelivery: org.teslasoft.assistant.conversation.recall.LiveRecallDelivery = org.teslasoft.assistant.conversation.recall.LiveRecallDelivery(),
        val documentTurn: org.teslasoft.assistant.preferences.documents.DocumentTurn? = null,
        val savedMemoryDelivery: org.teslasoft.assistant.preferences.memory.enforcer.SavedMemoryDelivery = org.teslasoft.assistant.preferences.memory.enforcer.SavedMemoryDelivery.EMPTY
    )

    internal data class FrozenRegularRequest(
        val request: ChatCompletionRequest,
        val payload: FrozenChatPayload,
        val activeMemoryReferences: List<ActiveMemoryReference>,
        val nativePdfs: List<NativePdfPayload>,
        /** Records the message in context assistance once it is sent. */
        val commitContext: () -> Unit = {},
        val stablePrefixCount: Int = 0,
        val recallDelivery: org.teslasoft.assistant.conversation.recall.LiveRecallDelivery = org.teslasoft.assistant.conversation.recall.LiveRecallDelivery(),
        val documentTurn: org.teslasoft.assistant.preferences.documents.DocumentTurn? = null,
        val savedMemoryDelivery: org.teslasoft.assistant.preferences.memory.enforcer.SavedMemoryDelivery = org.teslasoft.assistant.preferences.memory.enforcer.SavedMemoryDelivery.EMPTY
    )

    /** One fully resolved conversation snapshot shared by measurement/send. */
    internal data class FrozenConversationProjection(
        /** Attachments whose owning message was folded into the summary. */
        val foldedIncludes: List<ChatMessage>,
        /** Retained history; each user message carries its own attachments. */
        val conversation: List<ChatMessage>,
        /** [conversation] as words and attachment markers only, for memory recall. */
        val memoryContext: List<ChatMessage>,
        val summaryInjection: String?,
        val hasFullImages: Boolean,
        val nativePdfs: List<NativePdfPayload>,
        val fullMessageIds: Set<String> = emptySet(),
        val currentMessageId: String? = null,
        val lorePriorTurns: List<org.teslasoft.assistant.preferences.lorebook.LoreBookTurnWindow.TurnMessage> = emptyList()
    )

    private var autoNameAttempts: Int
        get() = this.session.autoNameAttempts
        set(value) { this.session.autoNameAttempts = value }
    private val AUTO_NAME_MAX_ATTEMPTS: Int
        get() = this.session.AUTO_NAME_MAX_ATTEMPTS

    private var renameInProgress: Boolean
        get() = this.session.renameInProgress
        set(value) { this.session.renameInProgress = value }

    internal var recognizer: SpeechRecognizer?
        get() = this.session.recognizer
        set(value) { this.session.recognizer = value }
    internal var recorder: MediaRecorder?
        get() = this.session.recorder
        set(value) { this.session.recorder = value }

    private var handsFreeUserSpoke: Boolean
        get() = this.session.handsFreeUserSpoke
        set(value) { this.session.handsFreeUserSpoke = value }
    internal var handsFreeStopped: Boolean
        get() = this.session.handsFreeStopped
        set(value) { this.session.handsFreeStopped = value }
    private var handsFreeListenDeadline: Long
        get() = this.session.handsFreeListenDeadline
        set(value) { this.session.handsFreeListenDeadline = value }
    internal val handsFreeHandler: Handler
        get() = this.session.handsFreeHandler

    internal var handsFreeBuffer: String
        get() = this.session.handsFreeBuffer
        set(value) { this.session.handsFreeBuffer = value }
    internal var handsFreeSubmitRunnable: Runnable?
        get() = this.session.handsFreeSubmitRunnable
        set(value) { this.session.handsFreeSubmitRunnable = value }

    internal var dictationBuffer: String
        get() = this.session.dictationBuffer
        set(value) { this.session.dictationBuffer = value }
    internal var dictationStopRequested: Boolean
        get() = this.session.dictationStopRequested
        set(value) { this.session.dictationStopRequested = value }

    internal var handsFreeReadbackToken: Long
        get() = this.session.handsFreeReadbackToken
        set(value) { this.session.handsFreeReadbackToken = value }

    internal var handsFreeReadbackExpected: Boolean
        get() = this.session.handsFreeReadbackExpected
        set(value) { this.session.handsFreeReadbackExpected = value }

    private var handsFreeTurnRetries: Int
        get() = this.session.handsFreeTurnRetries
        set(value) { this.session.handsFreeTurnRetries = value }

    internal var whisperTurnToken: Int
        get() = this.session.whisperTurnToken
        set(value) { this.session.whisperTurnToken = value }

    private val whisperCaptureErrorBudget: org.teslasoft.assistant.stt.BoundedRetryBudget
        get() = this.session.whisperCaptureErrorBudget

    private val HANDS_FREE_READBACK_POLL_MS: Long
        get() = this.session.HANDS_FREE_READBACK_POLL_MS
    private val HANDS_FREE_READBACK_START_TIMEOUT_MS: Long
        get() = this.session.HANDS_FREE_READBACK_START_TIMEOUT_MS
    private val HANDS_FREE_HARD_FALLBACK_MS: Long
        get() = this.session.HANDS_FREE_HARD_FALLBACK_MS
    private val HANDS_FREE_READBACK_STOP_POLLS: Int
        get() = this.session.HANDS_FREE_READBACK_STOP_POLLS

    internal var mediaPlayer: MediaPlayer?
        get() = this.session.mediaPlayer
        set(value) { this.session.mediaPlayer = value }

    // Diagnostic-only observer of audio output-route changes (Bluetooth / wired
    // headset connect & disconnect). READ-ONLY: it never changes routing — mic
    // route selection stays in the STT layer (MicRouteSelector / the whisper
    // engine) and is untouched here. Registered for the life of the Activity so a
    // connect that happens while the screen is off is still recorded. Its entries
    // are kept in the "AudioRoute" log family, deliberately separate from the
    // ChatActivity lifecycle lines, so a reproduction can tell whether a
    // Bluetooth handoff and an Activity destruction are related or coincidental.
    private var audioRouteCallback: android.media.AudioDeviceCallback? = null
    private val audioRouteHandler = Handler(Looper.getMainLooper())

    internal var readbackKeepAliveActive: Boolean
        get() = this.session.readbackKeepAliveActive
        set(value) { this.session.readbackKeepAliveActive = value }
    private var readbackKeepAliveToken: Int
        get() = this.session.readbackKeepAliveToken
        set(value) { this.session.readbackKeepAliveToken = value }
    private val readbackKeepAliveHandler: Handler
        get() = this.session.readbackKeepAliveHandler


    internal var preferences: Preferences?
        get() = this.session.preferences
        set(value) { this.session.preferences = value }

    internal var onSpeechResultsScope: CoroutineScope?
        get() = this.session.onSpeechResultsScope
        set(value) { this.session.onSpeechResultsScope = value }
    internal var whisperScope: CoroutineScope?
        get() = this.session.whisperScope
        set(value) { this.session.whisperScope = value }
    internal var whisperPreloadScope: CoroutineScope?
        get() = this.session.whisperPreloadScope
        set(value) { this.session.whisperPreloadScope = value }
    internal var processRecordingScope: CoroutineScope?
        get() = this.session.processRecordingScope
        set(value) { this.session.processRecordingScope = value }
    private var setupScope: CoroutineScope?
        get() = this.session.setupScope
        set(value) { this.session.setupScope = value }
    internal var speakScope: CoroutineScope?
        get() = this.session.speakScope
        set(value) { this.session.speakScope = value }
    internal var parseMessageScope: CoroutineScope?
        get() = this.session.parseMessageScope
        set(value) { this.session.parseMessageScope = value }
    internal var requestPreparationInProgress: Boolean
        get() = this.session.requestPreparationInProgress
        set(value) { this.session.requestPreparationInProgress = value }

    internal val turnFence: org.teslasoft.assistant.ui.chat.ConversationTurnFence
        get() = this.session.turnFence

    internal var replyTerminalPending: Boolean
        get() = this.session.replyTerminalPending
        set(value) { this.session.replyTerminalPending = value }

    internal var replyJob: kotlinx.coroutines.Job?
        get() = this.session.replyJob
        set(value) { this.session.replyJob = value }

    private var holdSavesForDeletion: Boolean
        get() = this.session.holdSavesForDeletion
        set(value) { this.session.holdSavesForDeletion = value }

    internal val voiceLogGroup: org.teslasoft.assistant.ui.chat.VoiceLogGroup
        get() = this.session.voiceLogGroup
    private val protectedRequestImageHashes: HashSet<String>
        get() = this.session.protectedRequestImageHashes
    private val deferredRequestImageDeletes: LinkedHashMap<String, ChatInclude>
        get() = this.session.deferredRequestImageDeletes
    private val protectedRequestPdfHashes: HashSet<String>
        get() = this.session.protectedRequestPdfHashes
    private val deferredRequestPdfDeletes: LinkedHashMap<String, ChatInclude>
        get() = this.session.deferredRequestPdfDeletes

    internal fun endVoiceKeepingReply() { this.session.endVoiceKeepingReply() }

    private fun killAllProcesses() { this.session.killAllProcesses() }

    /**
     * The progress ring and cancel X fully replace the conversation/send glyph
     * while transcription or generation is busy. Keeping the underlying button
     * invisible prevents its waveform/square from showing through the ring.
     */
    internal fun setGenerationProgressVisible(visible: Boolean) {
        progress?.visibility = if (visible) View.VISIBLE else View.GONE
        btnSend?.visibility = if (visible) View.INVISIBLE else View.VISIBLE
    }

    /**
     * Blocks new mic/send work without disabling whichever control currently
     * owns Stop. Android does not dispatch click or touch listeners to a
     * disabled View, so a visible red stop control must remain enabled even
     * while generation cleanup or the hidden auto-title request is still busy.
     */
    internal fun disableTurnControlsUnlessTheyAreStops() {
        // A turn is starting: an unanswered last message no longer offers Retry.
        adapter?.setTrailingUserRetry(false)
        btnMicro?.isEnabled = readbackKeepAliveActive && !isHandsFreeEngaged()
        btnSend?.isEnabled = isHandsFreeEngaged()
    }

    internal fun restoreUIState() {
        // A reply retired by a message deletion no longer owns the composer.
        if (turnFence.isStale()) return
        runOnUiThread {
            setGenerationProgressVisible(false)
            btnMicro?.isEnabled = true
            btnSend?.isEnabled = true
            isRecording = false
            transcriptionInProgress = false
            // If a plain read-aloud is now playing (non-hands-free), keep the mic
            // as a STOP control rather than resetting it to idle — this runs in the
            // generateResponse finally right after pronounce() started the readback.
            // micIdle otherwise handles hiding the mic during a live conversation.
            if (readbackKeepAliveActive && !isHandsFreeEngaged()) micReadbackStop() else micIdle()
            // Return the conversation/send button to its resting look (waveform
            // or up-arrow depending on the box) after any turn/cancel finishes.
            refreshConversationButton()
            cancelState = false
            adapter?.clearSpeakingPosition()
            // The top action bar can get stuck INVISIBLE when a shared-element
            // transition is interrupted (see onResume). The onResume heal only
            // runs when the screen comes back to the foreground — a bar lost
            // mid-session (e.g. around a regenerate) stayed gone until the user
            // left and returned. Re-assert it at the end of every generation
            // too; it's an idempotent no-op when the bar is fine.
            restoreTopBarVisibility()
            // §15.2c mid-session detection: a corruption caught during this
            // turn set the degraded flag at the store layer; this end-of-turn
            // refresh is where the banner appears and (hands-free only) the
            // distinct audio warning plays. Cheap prefs read; runs even while
            // the screen is off, which is exactly the case the cue exists for.
            updateHealthBanner(allowAudioCue = true)
        }
    }

    /**
     * A2 (§15.2a): show/refresh the persistent degraded-database banner. The
     * banner names Memory, Lorebooks, or both (a user-image problem gets the
     * same banner shape without a feature-disable behind it, §15.16), offers
     * Repair | OK, stays until dismissed, and returns on each new chat screen
     * while a database remains disabled. [allowAudioCue] is true on the
     * per-turn refresh path: a NEWLY degraded database there plays the
     * distinct §15.2c warning, in hands-free sessions only.
     */
    private fun updateHealthBanner(allowAudioCue: Boolean) {
        val degraded = try {
            org.teslasoft.assistant.preferences.backup.DatabaseHealthState.degradedTypes(this).toSet()
        } catch (_: Exception) { emptySet() }
        if (degradedBaselineTaken) {
            val fresh = degraded - knownDegradedTypes
            if (fresh.isNotEmpty()) {
                // A new problem re-arms a previously dismissed banner and, on
                // the mid-session path, plays the audio warning once.
                healthBannerDismissed = false
                if (allowAudioCue && isHandsFreeEngaged()) playDatabaseWarningSignal()
            }
        }
        knownDegradedTypes = degraded
        degradedBaselineTaken = true
        if (degraded.isEmpty() || healthBannerDismissed) {
            healthBanner?.visibility = View.GONE
            return
        }
        val memory = org.teslasoft.assistant.preferences.backup.BackupType.MEMORY in degraded
        val lore = org.teslasoft.assistant.preferences.backup.BackupType.LOREBOOK in degraded
        healthBannerText?.text = when {
            memory && lore -> getString(R.string.health_banner_both)
            memory -> getString(R.string.health_banner_memory)
            lore -> getString(R.string.health_banner_lorebook)
            else -> getString(R.string.health_banner_user_image)
        }
        healthBanner?.visibility = View.VISIBLE
    }

    // ---- Mic button visual states ------------------------------------------
    // The mic button doubles as a status light. Idle = plain mic (no tint);
    // listening = kelly-green stop icon + "Listening…" hint; hands-free stop =
    // red ✕ so the user can end the loop even while the reply is being read
    // back (the existing touch listener turns that tap into a full cancel).
    // These wrap the raw setImageResource() calls so a single helper owns both
    // the icon and the tint/hint; the apply{} form keeps the literal
    // setImageResource strings out of here so the bulk swap below is safe.
    internal fun micIdle() {
        btnMicro?.apply {
            setImageResource(R.drawable.ic_microphone)
            background = null
            clearColorFilter()
            backgroundTintList = null
            // Hidden while a hands-free conversation is live so it can't be tapped
            // by accident (the conversation button is the only control then); it
            // reappears the moment the loop stops. handsFreeStopped is already set
            // true by the stop funnels before they call micIdle, so isHandsFreeEngaged
            // is false here on a stop → the mic is shown again.
            visibility = if (isHandsFreeEngaged()) View.GONE else View.VISIBLE
        }
        messageInput?.hint = messageHint()
    }

    internal fun micRecording() {
        btnMicro?.apply {
            visibility = View.VISIBLE
            setImageResource(R.drawable.ic_stop_recording)
            background = null
            setColorFilter(ResourcesCompat.getColor(resources, R.color.mic_listening_green, theme))
            backgroundTintList = null
        }
        messageInput?.hint = getString(R.string.hint_listening)
    }

    /**
     * While speech becomes text the X ring beside the box is the only stop:
     * the mic looks as it does while a reply is generated (its resting look,
     * hidden during a hands-free conversation; disableTurnControlsUnlessTheyAreStops
     * switches it off).
     */
    internal fun micTranscribing() {
        micIdle()
        messageInput?.hint = getString(R.string.hint_transcribing)
    }

    /**
     * The mic button turned into a STOP control while a plain (non-hands-free)
     * read-aloud is playing — the auto read-after-reply OR a manual speaker-button
     * re-read. A tap stops the readback (the mic's click/touch listeners already
     * route a tap during playback through cancelAllAiActivity, which silences it).
     * A red stop glyph on the normal button background, distinct from hands-free's
     * white-on-red conversation button so the two modes never look alike.
     */
    internal fun micReadbackStop() {
        btnMicro?.apply {
            isEnabled = true
            visibility = View.VISIBLE
            setImageResource(R.drawable.ic_stop_recording)
            background = null
            setColorFilter(ResourcesCompat.getColor(resources, R.color.hands_free_active_red, theme))
            backgroundTintList = null
        }
    }

    /**
     * The CONVERSATION button (btnSend, the rightmost input-bar button) while a
     * hands-free conversation is live. A deep-red background (not just an icon
     * tint) is the always-on signal that the loop is running and a tap ends it —
     * the loop will not reopen on its own afterwards. Held for the whole session,
     * both while listening for the user and while the reply is being read back,
     * so the cue never flickers between turns (and so the user can stop the loop
     * at any point, including mid-readback, where btnSend's touch listener turns
     * the tap into a full cancel). The MIC button stays idle during hands-free —
     * it is single-turn only now; the conversation button owns the loop.
     *
     * @param listening true while the mic is actually open for the user; false
     *   while the assistant's reply is being read back (no barge-in: the
     *   recognizer is closed, so user speech can't interrupt the readback).
     */
    internal fun micHandsFreeActive(listening: Boolean) {
        btnSend?.apply {
            isEnabled = true
            setImageResource(R.drawable.ic_stop_recording)
            setBackgroundResource(R.drawable.bg_chat_composer_hands_free_active)
            setColorFilter(ResourcesCompat.getColor(resources, R.color.white, theme))
            backgroundTintList = ColorStateList.valueOf(
                ResourcesCompat.getColor(resources, R.color.hands_free_active_red, theme)
            )
        }
        // Hide the mic entirely while the conversation is live so it can't be
        // tapped by accident; it comes back when the loop stops (micIdle).
        btnMicro?.visibility = View.GONE
        messageInput?.hint = if (listening) getString(R.string.hint_listening) else messageHint()
    }

    internal fun isHandsFreeEngaged(): Boolean = session.isHandsFreeEngaged()

    /**
     * Resting look of the conversation/send button (btnSend) when NO hands-free
     * loop is running: the upward-arrow SEND glyph when the input box has text
     * (tap sends), otherwise the conversation waveform (tap starts hands-free).
     * The red "loop live" look is owned by [micHandsFreeActive], which paints
     * this same button — so this is a no-op while a conversation is engaged, to
     * avoid stomping that cue.
     */
    internal fun refreshConversationButton() {
        if (parallelChat.busy) { ParallelChatController.bindBusy(btnSend, progress, true, parallelChat.awaitingImageApproval); return }
        if (isHandsFreeEngaged()) return
        btnSend?.apply {
            background = null
            clearColorFilter()
            backgroundTintList = null
            setImageResource(
                if (!messageInput?.text.isNullOrEmpty()) R.drawable.ic_send
                else R.drawable.ic_conversation
            )
        }
    }

    private val chatUsageAlert by lazy { org.teslasoft.assistant.usage.ChatUsageAlert(this, ::calculateCost) }

    // Main thread only. Requests in one UI turn share the snapshot taken
    // after that turn. A change after capture always starts a fresh calculation.
    private var usageQueued = false
    private var latestUsage: Job? = null
    private var usageRevision = 0L
    internal var usageSnapshotProbe: (suspend (rows: List<Map<String, Any>>, encoded: Int) -> Unit)? = null

    internal fun calculateCost() {
        lifecycleScope.launch { requestUsageRefresh() }
    }

    private fun requestUsageRefresh(): Job {
        if (usageQueued) return checkNotNull(latestUsage)
        usageQueued = true
        val revision = ++usageRevision
        return lifecycleScope.launch(Dispatchers.Main) {
            usageQueued = false
            if (session.screen === this@ChatActivity) refreshConversationUsageSummary(revision)
        }.also { latestUsage = it }
    }

    // The usage screen must await a fresh calculation. If it lost a race,
    // follow the winning job before reading the summary and its sections.
    internal suspend fun awaitConversationUsage(): ConversationUsageSummary? {
        val id = chatId
        var job = requestUsageRefresh()
        while (true) {
            job.join()
            if (id != chatId || session.screen !== this) return null
            if (job === latestUsage) return if (job.isCancelled) null else conversationUsageSummary
            job = checkNotNull(latestUsage)
        }
    }

    private suspend fun refreshConversationUsageSummary(revision: Long) {
        val usageChatId = chatId
        val usagePreferences = preferences
        val snapshot = messages.map { HashMap(it) }
        val probe = usageSnapshotProbe
        val (summary, sections, latestUsageAt) = withContext(Dispatchers.Default) {
                var encoded = 0
                val legacyIndexes = snapshot.indices.filter { index ->
                    val message = snapshot[index]
                    message["isBot"] == true && !message.containsKey(ResponseGroupCodec.KEY) &&
                        MessageCompletionState.isComplete(
                            message[MessageCompletionState.KEY_STATE]?.toString()
                        ) &&
                        TokenUsageAccounting.decodeRecords(
                            message[ChatAdapter.KEY_TOKEN_USAGE_RECORDS]?.toString()
                        ).isEmpty()
                }.toSet()
                val legacyCounts = HashMap<Int, TokenCounts>()
                if (legacyIndexes.isNotEmpty()) {
                    val tokenizer = Tokenizer.of(Encoding.CL100K_BASE)
                    var prefixTokens = 0
                    snapshot.forEachIndexed { index, message ->
                        val content = message["message"]?.toString().orEmpty()
                        val count = if (content.trim().startsWith("~file:")) 0
                            else {
                                encoded++
                                tokenizer.encode(content).size
                            }
                        if (index in legacyIndexes) {
                            legacyCounts[index] = TokenCounts(prefixTokens, count, prefixTokens + count)
                        }
                        prefixTokens += count
                    }
                }
                val estimate: (Int) -> TokenCounts = { index ->
                    legacyCounts[index] ?: TokenCounts(null, null, null)
                }
                // Reconcile durable message records before summarizing. A
                // rejected/skipped usage-log append must not make a completed
                // request disappear from this screen.
                val log = usagePreferences?.let { UsageLogStore.seed(it, snapshot) }
                val result = if (log != null && log.seeded) {
                    Triple(log.summarize(snapshot, estimate), log.sections(snapshot, estimate),
                        log.entries.maxOfOrNull { it.recordedAtMs } ?: 0L)
                } else {
                    // No readable log: only the records inside messages, all chat replies.
                    val fromMessages = TokenUsageAccounting.summarizeMessages(snapshot, estimate)
                    Triple(
                        fromMessages,
                        listOfNotNull(
                            fromMessages.takeIf { it.groups.isNotEmpty() }
                                ?.let { UsageSection(UsageCategory.CHAT, it) }
                        ),
                        0L
                    )
                }
                probe?.invoke(snapshot, encoded)
                result
        }
        fun current() = revision == usageRevision && chatId == usageChatId && session.screen === this
        if (!current()) return
        // Publish the complete set without suspending, including before alert I/O.
        conversationUsageSections = sections
        conversationUsageSummary = summary
        usageIn = summary.totalInputTokens
        usageOut = summary.totalOutputTokens
        inCost = summary.groups.sumOf { it.inputCost }.toFloat()
        outCost = summary.groups.sumOf { it.outputCost }.toFloat()
        chatUsageAlert.onSummary(usageChatId, summary.totalCost, latestUsageAt, ::current)
    }

    private val speechListener: RecognitionListener
        get() = this.session.speechListener

    private fun restartDictation() { this.session.restartDictation() }

    private fun finishDictationTurn() { this.session.finishDictationTurn() }

    internal fun submitRecognizedTextWhenIdle(recognizedText: String, attempt: Int = 0) { this.session.submitRecognizedTextWhenIdle(recognizedText = recognizedText, attempt = attempt) }

    private fun scheduleHandsFreeSubmit() { this.session.scheduleHandsFreeSubmit() }

    internal fun shouldAutoSendTranscription(boxWasEmpty: Boolean): Boolean = session.shouldAutoSendTranscription(boxWasEmpty = boxWasEmpty)

    /** Insert a transcript at the current cursor position (replacing any
     *  selection), leaving it for the user to review/send. Used when Auto-send is
     *  off, or whenever the box already had text (that case never auto-sends). */
    internal fun insertTranscriptIntoBox(text: String) {
        val editable = messageInput?.text
        if (editable == null) {
            messageInput?.setText(text)
            return
        }
        val a = (messageInput?.selectionStart ?: editable.length).coerceIn(0, editable.length)
        val b = (messageInput?.selectionEnd ?: editable.length).coerceIn(0, editable.length)
        val start = minOf(a, b)
        val end = maxOf(a, b)
        editable.replace(start, end, text)
        messageInput?.setSelection((start + text.length).coerceAtMost(messageInput?.text?.length ?: 0))
        messageInput?.requestFocus()
    }

    private fun submitRecognizedText(recognizedText: String) { this.session.submitRecognizedText(recognizedText = recognizedText) }

    private val heldDialogWindows = LinkedHashSet<AlertDialog>()
    internal fun trackHeldDialog(dialog: AlertDialog) {
        if (!session.pendingScreenDialog.waiting) return
        heldDialogWindows.add(dialog)
        dialog.setOnDismissListener { heldDialogWindows.remove(dialog) }
    }
    private fun detachHeldDialogs() {
        heldDialogWindows.toList().forEach { it.dismiss() }
        heldDialogWindows.clear()
        session.pendingScreenDialog.detached(this)
    }
    override fun onPause() {
        super.onPause()
        documentActions.hideApproval()
        if (session.screen === this) session.pdfSendConversion?.detach()
        detachHeldDialogs()
    }
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        val requestedChat = intent.getStringExtra("chatId") ?: return
        if (requestedChat != chatId) {
            // Activity reuse identifies a component, not a conversation.
            startActivity(Intent(intent).setFlags(0))
        }
    }
    override fun onResume() {
        super.onResume()
        window.decorView.post { if (!isFinishing && !isDestroyed) session.showHeldDialog() }
        // Keyboard Chat Interaction Debugging follows the saved switch.
        preferences?.let { ResizeTrace.enabled = it.getKeyboardChatInteractionDebugging() }

        if (PortableRestoreRecoveryFlow.showIfPending(this)) return
        if (PortableRestoreProcessGate.blocksCurrentProcess(this)) return
        if (chatStartupComplete && PortableRestoreOutcomeFlow.showIfPending(this)) return
        UsernameFillNoticeDialog.showIfPending(this)
        window.decorView.post {
            if (session.screen === this) session.pdfSendConversion?.show(this)
        }

        preloadAmoled()
        reloadAmoled()

        if (chatStartupComplete) documentActions.refresh()
        if (chatStartupComplete && chatId != "") {
            preferences = Preferences.getPreferences(this, chatId)
            org.teslasoft.assistant.conversation.recall.LiveConversationRecall.warmUp(applicationContext, chatId)
            refreshProviderFallbackWarning()
            fillOpenChatUsernames()
            observeSpeechSelection()
            val recoveryToken = speechRecoveryGate.begin()
            lifecycleScope.launch {
                val result = TtsSelectionService(this@ChatActivity, preferences!!).reconcile(recoveryToken)
                recoveryToken.deliver { result.exceptionOrNull()?.let { error ->
                    (error as? TtsException)?.failure?.let { showSpeechNotice(it, "", readbackSession) }
                } }
            }
            apiEndpointPreferences = ApiEndpointPreferences.getApiEndpointPreferences(this)
            logitBiasPreferences = LogitBiasPreferences(this, preferences?.getLogitBiasesConfigId()!!)
            val previousConnection = endpointConnection(apiEndpointObject)
            apiEndpointObject = apiEndpointPreferences?.getApiEndpoint(this, preferences?.getApiEndpointId()!!)
            key = apiEndpointObject?.apiKey
            openAIKey = key
            loadModel()
            autoLangDetect = preferences!!.getAutoLangDetect()
            if (apiEndpointObject != null && endpointConnection(apiEndpointObject) != previousConnection) {
                initAI(refreshOnly = true)
            }
        }

        // Summarizer Settings may have changed while we were away (endpoint
        // removed, defaults changed) — re-resolve the icons and badge.
        if (chatStartupComplete && chatId != "") {
            refreshSummarizerIcons()
            refreshComposerTools()
            // Chat Settings may have turned the full-size highlight on or off.
            refreshPersistentIncludeControls()
            // The chat may have been renamed since the outline starter was registered.
            org.teslasoft.assistant.util.summarizer.ChatOutlineRunner.register(chatId, chatOutlineStarter)
            // A Chat Outline screen restored without this screen left its run here.
            org.teslasoft.assistant.util.summarizer.ChatOutlineRunner.takePending(chatId)?.let { request ->
                startChatOutline(request.mode, request.redoIndex, request.promptId)
                startActivity(ChatOutlineActivity.createIntent(this, chatId, chatName))
            }
            // The summary / compaction review may have just closed: run any
            // held update, or the catch-up owed after Resummarize.
            releaseHeldSummarizerCycle()
            if (!summarizerCycleHeld && preferences?.getSummarizerCatchUpPending() == true) {
                summarizerCycle(force = true)
            }
            // Keep the rendered conversation intact on ordinary returns.
            // Rebind only when row appearance actually changed in Settings.
            adapter?.refreshAppearanceIfChanged()
        }

        // Catch images that finished while the screen was detached, and retry
        // any summary that failed earlier — silently, without touching chat.
        if (chatStartupComplete && chatId != "") ensureImageSummaries()

        // A2 banner refresh: a repair finished (banner clears) or a database
        // was flagged while we were away (banner appears). No audio cue here —
        // the screen is visible on resume; the cue belongs to the mid-session
        // hands-free path (§15.2c).
        updateHealthBanner(allowAudioCue = false)

        // The mic permission can be revoked while we're away (system settings,
        // a one-time grant expiring). A session that thinks it's listening
        // without the permission must be shut down as a NAMED permission
        // failure, not left to surface later as mysterious silence.
        if (isRecording && !hasRecordAudioPermission()) {
            logVoiceEventAlways("microphone permission was revoked while a voice session was active — stopping capture")
            try { session.cancelOwnedWhisper() } catch (_: Exception) { /* ignore */ }
            try { recognizer?.cancel() } catch (_: Exception) { /* ignore */ }
            if (handsFreeMode && !handsFreeStopped) {
                stopHandsFreeLoop("microphone permission revoked", notify = false)
            } else {
                isRecording = false
                micIdle()
            }
        }

        // Orphaned-capture safety net. If the engine still has a live on-device
        // capture holding the mic while the UI is not recording (and not in a
        // hands-free turn), that session was leaked by an earlier stop/cancel and
        // is what keeps the OS mic indicator up every time this screen returns.
        // Release it. isRecording() is true only during actual capture — never
        // during a transcription — so this can never interrupt a real transcribe.
        if (!isRecording && !isHandsFreeEngaged() &&
            LocalWhisperEngine.get().isRecording()
        ) {
            try { session.cancelOwnedWhisper() } catch (_: Exception) { /* ignore */ }
            micIdle()
        }

        // Safety net for the top action bar. The settings cog is a shared-element
        // scene-transition target, so Android hides it (and can leave the bar in a
        // half-transitioned state) during the animation, restoring it when the
        // transition finishes. If that transition is interrupted — backgrounding
        // the app or killing the screen mid-animation — those views can get stuck
        // INVISIBLE until a manual redraw. Re-assert the bar shortly after we're
        // back in the foreground: a no-op once a normal transition has completed,
        // a fix when one was left dangling. The delay lets a legitimate return
        // animation play out instead of snapping.
        actionBar?.postDelayed({ restoreTopBarVisibility() }, 500)

        // A Companion / persona picture or a default may have changed while away
        // (an editor, Profile Image settings). Re-resolve both sides, display-only.
        refreshCompanionAvatar()
        refreshUserAvatar()
        refreshUserIdentity()
        drawerController?.refresh()
    }

    override fun onPostResume() {
        super.onPostResume()
        // Replay any compaction failure deferred while this chat was paused;
        // FragmentActivity reaches Lifecycle.State.RESUMED before onPostResume.
        if (chatStartupComplete && chatId != "") {
            summarizerController?.currentOperationState()?.let { renderCompactionDialog(it) }
        }
    }

    internal fun refreshNewChatButton() {
        val hasReply = messages.any { row ->
            row["isBot"] == true &&
                row[ChatAdapter.KEY_IMAGE_CONFIRMATION] != true &&
                row[ChatAdapter.KEY_IMAGE_PROGRESS] != true &&
                row["message"]?.toString().orEmpty().isNotBlank()
        }
        btnNewChat?.visibility = if (hasReply || (pendingConversation && findViewById<View>(R.id.btn_documents)?.visibility == View.VISIBLE)) View.VISIBLE else View.GONE
    }

    /** Opens a fresh chat, the same way the drawer's New Chat does. */
    private fun openNewChat() = documentActions.beforeLeaving {
        lifecycleScope.launch {
            val pending = withContext(Dispatchers.IO) {
                NewConversationCoordinator(this@ChatActivity).createDefaultPendingConversation()
            }
            val motion = android.app.ActivityOptions.makeCustomAnimation(
                this@ChatActivity, R.anim.chat_slide_in_left, R.anim.settings_hold
            )
            startActivity(
                rootIntent(this@ChatActivity, pending.id, pending.name, pendingConversation = true),
                motion.toBundle()
            )
        }
    }

    /**
     * After this chat is deleted, a fresh chat takes its place with no
     * animation. The new chat screen opens on top of this one, inside the same
     * app task, and this screen then closes behind it, so the app always has a
     * screen showing. Clearing the task first, or finishing this screen on its
     * own, briefly left no app screen and showed the phone's home screen.
     */
    private fun replaceDeletedChatWithNewChat() {
        lifecycleScope.launch {
            val pending = withContext(Dispatchers.IO) {
                NewConversationCoordinator(this@ChatActivity).createDefaultPendingConversation()
            }
            if (isFinishing || isDestroyed) return@launch
            val intent = rootIntent(this@ChatActivity, pending.id, pending.name, pendingConversation = true)
                .apply {
                    removeFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
                    addFlags(Intent.FLAG_ACTIVITY_NO_ANIMATION)
                }
            startActivity(intent)
            @Suppress("DEPRECATION")
            overridePendingTransition(0, 0)
            finish()
            @Suppress("DEPRECATION")
            overridePendingTransition(0, 0)
        }
    }

    /** Force the chat's top action bar and its buttons back to fully visible. */
    private fun restoreTopBarVisibility() {
        // The chat title stays hidden (owner ruling, Nov 18 2026); add
        // activityTitle back to this list to bring it back.
        for (v in listOf(actionBar, btnBack, btnSettings)) {
            v?.visibility = View.VISIBLE
            v?.alpha = 1f
        }
    }

    /**
     * Resolves the assistant-side picture off the main thread and hands it
     * (with the current Default Shape) to ChatAdapter. AI-side cascade (owner
     * ruling, July 21 2026): the active Companion's own picture, else the
     * Default AI Avatar; null only when neither is set, and the adapter then
     * falls through to the built-in glyph. Display-only and best-effort - it
     * never touches generation or a turn. Called on resume and whenever the
     * chat's companion or a default picture / the Default Shape may have
     * changed, so a picture edited elsewhere shows up in this (and past) chats.
     */
    internal fun refreshCompanionAvatar() {
        // Always register the request first so one made before the adapter is
        // attached is retained (see AvatarRefreshCoordinator / onAvatarTargetReady)
        // rather than silently dropped — dropping it was the restart-only-refresh
        // bug. The token drops a stale resolve that finishes after a newer one.
        val token = companionAvatarRefresh.newRequest()
        if (adapter == null) return
        val chatPreferences = preferences ?: return
        val personaId = chatPreferences.getPersonaId()
        val shape = GlobalPreferences.getPreferences(this).getProfileImageShape()
        CoroutineScope(Dispatchers.Main).launch {
            val resolved: Triple<File?, String, ChatNameStyle.Resolved> = withContext(Dispatchers.IO) {
                try {
                    val persona = if (personaId.isEmpty()) null
                        else PersonaPreferences.getPersonaPreferences(this@ChatActivity).getPersona(personaId)
                    val avatarRef = PersonaPreferences.getPersonaPreferences(this@ChatActivity)
                        .getPersonaAvatarRef(personaId)
                    val file = ProfileImageResolver.resolveAiImageFile(this@ChatActivity, avatarRef)
                    Triple(
                        file,
                        persona?.label ?: "",
                        ChatNameStyle.ai(chatPreferences, persona)
                    )
                } catch (_: Exception) {
                    Triple(null, "", ChatNameStyle.ai(chatPreferences))
                }
            }
            if (isFinishing || isDestroyed) return@launch
            // Drop this result if a newer refresh has since been requested.
            if (!companionAvatarRefresh.isCurrent(token)) return@launch
            adapter?.setCompanionPresentation(
                resolved.first,
                shape,
                resolved.second,
                resolved.third
            )
        }
    }

    /**
     * Resolves the user-side picture off the main thread and hands it to
     * ChatAdapter for the user's own bubbles. User-side cascade (owner ruling,
     * July 21 2026): the active Roleplay Character's picture, else the active My
     * Persona's, else the Default Personal Avatar; null only when none is set,
     * and the bubble then shows the generic person icon. Most chats use no
     * persona, so this is what puts the Default Personal Avatar on the user
     * bubble instead of a bare person icon. Display-only and best-effort.
     */
    private fun refreshUserAvatar() {
        val token = userAvatarRefresh.newRequest()
        if (adapter == null) return
        val rpCharId = preferences?.getChatRoleplayCharacterId().orEmpty()
        val userPersonaId = preferences?.getChatUserPersonaId().orEmpty()
        val shape = GlobalPreferences.getPreferences(this).getProfileImageShape()
        CoroutineScope(Dispatchers.Main).launch {
            val file = withContext(Dispatchers.IO) {
                try {
                    val ref = activeUserIdentityImageRef(rpCharId, userPersonaId)
                    ProfileImageResolver.resolveUserImageFile(this@ChatActivity, ref)
                } catch (_: Exception) {
                    null
                }
            }
            if (isFinishing || isDestroyed) return@launch
            // Drop this result if a newer refresh has since been requested.
            if (!userAvatarRefresh.isCurrent(token)) return@launch
            adapter?.setUserAvatar(file, shape)
        }
    }

    /**
     * Called right after the chat adapter is created and attached (initUI).
     * Marks both avatar sides' targets ready and replays any refresh that was
     * requested before the adapter existed (onResume runs before this async
     * setup finishes), then paints the first frame. Because the retained
     * request is replayed here — not discarded — a Companion / persona picture
     * or a Default changed while the chat was being (re)created still shows
     * without an app restart.
     */
    private fun onAvatarTargetReady() {
        companionAvatarRefresh.markTargetReady()
        userAvatarRefresh.markTargetReady()
        refreshCompanionAvatar()
        refreshUserAvatar()
        adapter?.setUserNameStyles(userNameStyles)
    }

    /** Re-reads the active Roleplay Character and Glamour names for
     *  user-message stamping, and every Glamour / Roleplay Character name-style
     *  override so each user message renders in its own identity's style.
     *  Display-only and best-effort; never provisions the store. */
    private fun refreshUserIdentity() {
        refreshActiveProfileButton()
        val rpCharId = preferences?.getChatRoleplayCharacterId().orEmpty()
        val glamourId = preferences?.getChatUserPersonaId().orEmpty()
        identityRefreshesPending++
        CoroutineScope(Dispatchers.Main).launch {
            try {
                applyUserIdentityRefresh(rpCharId, glamourId)
            } finally {
                identityRefreshesPending--
            }
        }
    }

    /** Main-thread count of identity loads still running; while any is, a
     *  message reads the names directly instead of trusting the cache. */
    internal var identityRefreshesPending = 0

    private suspend fun applyUserIdentityRefresh(rpCharId: String, glamourId: String) {
        val loaded = withContext(Dispatchers.IO) {
            try {
                if (!MemoryStore.isProvisioned(this@ChatActivity)) {
                    null
                } else {
                    val store = MemoryStore.getInstance(this@ChatActivity)
                    val styles = HashMap<String, ChatNameStyle.Override>()
                    store.getAllUserPersonas().forEach {
                        styles[ChatSpeakerNames.GLAMOUR_SOURCE + it.personaId] =
                            ChatNameStyle.Override(it.nameFontId, it.nameSizeSp, it.nameFontStyle)
                    }
                    store.getAllRoleplayCharacters().forEach {
                        styles[ChatSpeakerNames.ROLEPLAY_SOURCE + it.roleplayCharacterId] =
                            ChatNameStyle.Override(it.nameFontId, it.nameSizeSp, it.nameFontStyle)
                    }
                    Triple(
                        rpCharId.takeIf { it.isNotEmpty() }?.let { store.getRoleplayCharacter(it)?.name },
                        // A blank Display Name falls back to the Glamour's own Name.
                        glamourId.takeIf { it.isNotEmpty() }?.let { id ->
                            store.getUserPersona(id)?.let { it.displayName?.takeIf(String::isNotBlank) ?: it.name }
                        },
                        styles
                    )
                }
            } catch (_: Exception) {
                null
            }
        }
        if (isFinishing || isDestroyed) return
        // Drop a result whose identities changed while it was loading.
        if (preferences?.getChatRoleplayCharacterId().orEmpty() != rpCharId ||
            preferences?.getChatUserPersonaId().orEmpty() != glamourId
        ) return
        activeRoleplayUserId = rpCharId
        activeRoleplayUserName = loaded?.first
        activeGlamourId = glamourId
        activeGlamourDisplayName = loaded?.second
        loaded?.third?.let { userNameStyles = it }
        adapter?.setUserNameStyles(userNameStyles)
    }

    /** Apply to Previous Chats with No Name, for this open chat: the
     *  background fill skips open chats, so the screen fills its own loaded
     *  messages and saves them through the normal path. */
    private fun fillOpenChatUsernames() {
        if (adapter == null || chatStorageUnavailable || deletingChat) return
        val name = DefaultUsernameFill.activeName(this) ?: return
        if (DefaultUsernameFill.fillNameless(messages, name)) {
            adapter?.notifyDataSetChanged()
            saveSettings()
        }
    }

    /** Shows the Active Profile button only while this chat has its own
     *  username AND a Glamour or Roleplay identity is active: the name on
     *  screen then differs from the identity the model is getting. */
    private fun refreshActiveProfileButton() {
        val hasChatUsername = preferences?.getChatUsername().orEmpty().isNotBlank()
        val hasIdentity = preferences?.getChatUserPersonaId().orEmpty().isNotEmpty() ||
            preferences?.getChatRoleplayCharacterId().orEmpty().isNotEmpty()
        btnActiveProfile?.visibility =
            if (hasChatUsername && hasIdentity) View.VISIBLE else View.GONE
    }

    /** Names every identity being served to the model right now: the
     *  Glamour (its Display Name, else its Name) and the Roleplay Character. */
    private fun showActiveProfile() {
        val rpCharId = preferences?.getChatRoleplayCharacterId().orEmpty()
        val glamourId = preferences?.getChatUserPersonaId().orEmpty()
        lifecycleScope.launch {
            val names = withContext(Dispatchers.IO) {
                val loaded = try {
                    if (!MemoryStore.isProvisioned(this@ChatActivity)) {
                        null
                    } else {
                        val store = MemoryStore.getInstance(this@ChatActivity)
                        Pair(
                            glamourId.takeIf { it.isNotEmpty() }?.let { id ->
                                store.getUserPersona(id)?.let { it.displayName?.takeIf(String::isNotBlank) ?: it.name }
                            },
                            rpCharId.takeIf { it.isNotEmpty() }?.let { store.getRoleplayCharacter(it)?.name }
                        )
                    }
                } catch (_: Exception) {
                    null
                }
                listOfNotNull(
                    (loaded?.first ?: activeGlamourDisplayName.takeIf { glamourId.isNotEmpty() })
                        ?.trim()?.takeIf { it.isNotEmpty() },
                    (loaded?.second ?: activeRoleplayUserName.takeIf { rpCharId.isNotEmpty() })
                        ?.trim()?.takeIf { it.isNotEmpty() }
                )
            }
            if (isFinishing || isDestroyed) return@launch
            val text = when (names.size) {
                0 -> return@launch
                1 -> getString(R.string.chat_active_profile_one, names[0])
                else -> getString(R.string.chat_active_profile_two, names[0], names[1])
            }
            Snackbar.make(findViewById(android.R.id.content), text, Snackbar.LENGTH_LONG).show()
        }
    }

    /** The active user identity's own image hash for [refreshUserAvatar]: the
     *  Roleplay Character's picture wins, else the My Persona's, else "" (so the
     *  resolver falls through to the Default Personal Avatar). Runs off-main;
     *  never provisions the store. */
    private fun activeUserIdentityImageRef(rpCharId: String, userPersonaId: String): String {
        if (!MemoryStore.isProvisioned(this)) return ""
        val store = MemoryStore.getInstance(this)
        if (rpCharId.isNotEmpty()) {
            store.getRoleplayCharacter(rpCharId)?.imageRef?.let { if (it.isNotEmpty()) return it }
        }
        if (userPersonaId.isNotEmpty()) {
            store.getUserPersona(userPersonaId)?.imageRef?.let { if (it.isNotEmpty()) return it }
        }
        return ""
    }

    @Suppress("deprecation")
    private fun preloadAmoled() {
        if (isDarkThemeEnabled() && GlobalPreferences.getPreferences(this).getAmoledPitchBlack()) {
            threadLoader?.backgroundTintList = ColorStateList.valueOf(ResourcesCompat.getColor(resources, R.color.amoled_accent_50, theme))

            if (Build.VERSION.SDK_INT < 30) {
                window.statusBarColor = ResourcesCompat.getColor(resources, R.color.amoled_accent_50, theme)
                window.navigationBarColor = ResourcesCompat.getColor(resources, R.color.amoled_accent_50, theme)
            }
        } else {
            threadLoader?.backgroundTintList = ColorStateList.valueOf(SurfaceColors.SURFACE_1.getColor(this))

            if (Build.VERSION.SDK_INT < 30) {
                window.statusBarColor = SurfaceColors.SURFACE_1.getColor(this)
                window.navigationBarColor = SurfaceColors.SURFACE_1.getColor(this)
            }
        }
    }

    /**
     * Camera capture landing point. The system camera has written the JPEG
     * bytes into a fixed tmp.jpg under the app's own pictures dir; the flow
     * now hands that URI to [ImageImporter] on an IO thread so the image is
     * decoded, orientation-corrected, downsampled to the 2048-longest-edge
     * cap and copied into the chat's own images directory before it appears
     * as a pending include in the Includes strip. The tmp.jpg is overwritten
     * on the next capture; nothing here keeps it around.
     */
    private var cameraIntentLauncher = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode != RESULT_OK) return@registerForActivityResult
        val imageFile = File(getExternalFilesDir(Environment.DIRECTORY_PICTURES), "tmp.jpg")
        val uri = FileProvider.getUriForFile(this, "$packageName.fileprovider", imageFile)
        importPendingImage(uri, displayNameOverride = cameraCaptureDisplayName())
    }

    private val permissionResultLauncherCamera = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        run {
            if (result.resultCode == RESULT_OK) {
                val intent = Intent().setAction(MediaStore.ACTION_IMAGE_CAPTURE)
                intent.putExtra("android.intent.extra.quickCapture", true)
                val externalFilesDir = getExternalFilesDir(Environment.DIRECTORY_PICTURES)
                val imageFile = File(externalFilesDir, "tmp.jpg")
                intent.putExtra(MediaStore.EXTRA_OUTPUT, FileProvider.getUriForFile(this, "$packageName.fileprovider", imageFile))
                cameraIntentLauncher.launch(intent)
            }
        }
    }

    @Suppress("deprecation")
    private fun reloadAmoled() {
        ThemeManager.getThemeManager().applyTheme(this, isDarkThemeEnabled() && GlobalPreferences.getPreferences(this).getAmoledPitchBlack())
        window.statusBarColor = 0x00000000
        if (isDarkThemeEnabled() && GlobalPreferences.getPreferences(this).getAmoledPitchBlack()) {
            if (Build.VERSION.SDK_INT <= Build.VERSION_CODES.S) {
                window.navigationBarColor = getColor(R.color.amoled_accent_100)
            }
            progress?.setBackgroundResource(R.drawable.assistant_clear_x)
            actionBar?.setBackgroundColor(ResourcesCompat.getColor(resources, R.color.amoled_accent_100, theme))
            activityTitle?.setBackgroundColor(ResourcesCompat.getColor(resources, R.color.amoled_accent_100, theme))
            btnBack?.background = getAmoledAccentDrawable(
                AppCompatResources.getDrawable(
                    this,
                    R.drawable.btn_accent_tonal_v5_amoled
                )!!, this
            )


            btnSettings?.background = getAmoledAccentDrawable(
                AppCompatResources.getDrawable(
                    this,
                    R.drawable.btn_accent_tonal_v5_amoled
                )!!, this
            )
        } else {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) {
                window.navigationBarColor = getColor(R.color.accent_100)
            }
            progress?.setBackgroundResource(R.drawable.assistant_clear_x)

            // The header's normal look is defined by its XML styles. These
            // calls only put back what the layout sets, undoing the legacy
            // AMOLED branch above if it ran earlier in this session.
            actionBar?.setBackgroundResource(R.drawable.bg_chat_header)
            activityTitle?.setBackgroundResource(R.drawable.bg_chat_header)
            btnBack?.setBackgroundResource(R.drawable.btn_chat_header_action)
            btnSettings?.setBackgroundResource(R.drawable.btn_chat_header_action)
        }
    }

    private fun isDarkThemeEnabled(): Boolean {
        return when (resources.configuration.uiMode and
                Configuration.UI_MODE_NIGHT_MASK) {
            Configuration.UI_MODE_NIGHT_YES -> true
            Configuration.UI_MODE_NIGHT_NO -> false
            Configuration.UI_MODE_NIGHT_UNDEFINED -> false
            else -> false
        }
    }

    internal val tts: TextToSpeech? get() = session.tts
    private var savedVoiceUnavailableShown: Boolean
        get() = this.session.savedVoiceUnavailableShown
        set(value) { this.session.savedVoiceUnavailableShown = value }
    private var ttsUtteranceCounter: Long
        get() = this.session.ttsUtteranceCounter
        set(value) { this.session.ttsUtteranceCounter = value }
    private var readbackSession: Int
        get() = this.session.readbackSession
        set(value) { this.session.readbackSession = value }
    internal val speechSelectionGate: TtsRequestGate
        get() = this.session.speechSelectionGate
    private val speechRecoveryGate: TtsRequestGate
        get() = this.session.speechRecoveryGate
    internal var apiReadback: TtsPlayback?
        get() = this.session.apiReadback
        set(value) { this.session.apiReadback = value }
    internal var speechNotice: androidx.appcompat.app.AlertDialog? = null
    private var speechSettings: android.content.SharedPreferences?
        get() = this.session.speechSettings
        set(value) { this.session.speechSettings = value }
    private val speechSelectionListener: android.content.SharedPreferences.OnSharedPreferenceChangeListener
        get() = this.session.speechSelectionListener
    private val ttsUtteranceText: java.util.concurrent.ConcurrentHashMap<String, String>
        get() = this.session.ttsUtteranceText
    private var finalTtsUtteranceId: String?
        get() = this.session.finalTtsUtteranceId
        set(value) { this.session.finalTtsUtteranceId = value }
    private var ttsRemainingText: String
        get() = this.session.ttsRemainingText
        set(value) { this.session.ttsRemainingText = value }
    private var ttsChunkSession: Int
        get() = this.session.ttsChunkSession
        set(value) { this.session.ttsChunkSession = value }
    private var ttsRangeUtteranceId: String?
        get() = this.session.ttsRangeUtteranceId
        set(value) { this.session.ttsRangeUtteranceId = value }
    private var ttsSpokenRangeStart: Int
        get() = this.session.ttsSpokenRangeStart
        set(value) { this.session.ttsSpokenRangeStart = value }
    private var lastTtsUtteranceStarted: Boolean
        get() = this.session.lastTtsUtteranceStarted
        set(value) { this.session.lastTtsUtteranceStarted = value }
    private var ttsErrorRetries: Int
        get() = this.session.ttsErrorRetries
        set(value) { this.session.ttsErrorRetries = value }
    private val TTS_MAX_ERROR_RETRIES: Int
        get() = this.session.TTS_MAX_ERROR_RETRIES
    private fun handleTtsReadbackError(utteranceId: String?, errorCode: Int?) { this.session.handleTtsReadbackError(utteranceId = utteranceId, errorCode = errorCode) }

    private fun ttsErrorName(code: Int): String = session.ttsErrorName(code = code)

    private fun maybeRestartHandsFreeAfterReadback() { this.session.maybeRestartHandsFreeAfterReadback() }

    private fun onHandsFreeReadbackFinished() { this.session.onHandsFreeReadbackFinished() }

    private fun beginHandsFreeReadbackWatch(startTimeoutMs: Long = HANDS_FREE_READBACK_START_TIMEOUT_MS) { this.session.beginHandsFreeReadbackWatch(startTimeoutMs = startTimeoutMs) }

    internal fun showSavedVoiceUnavailable(reason: String) {
        val prefs = preferences ?: return
        if (prefs.getTtsEngine() != "google" || savedVoiceUnavailableShown || isFinishing || isDestroyed) return
        savedVoiceUnavailableShown = true
        val voiceId = prefs.getVoice()
        runOnUiThread {
            if (isFinishing || isDestroyed) return@runOnUiThread
            MaterialAlertDialogBuilder(this, R.style.App_MaterialAlertDialog)
                .setTitle(R.string.saved_voice_unavailable_title)
                .setMessage(getString(R.string.saved_voice_unavailable_message, voiceId, reason))
                .setPositiveButton(R.string.btn_ok, null)
                .show()
        }
    }

    // Init permissions screen
    internal val permissionResultLauncher = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        run {
            if (result.resultCode == RESULT_OK) {
                startRecognition()
            }
        }
    }

    internal val permissionResultLauncherV2 = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        run {
            if (result.resultCode == RESULT_OK) {
                // Resume the engine that asked, through its own checks: an
                // on-device selection must never start an API upload.
                when (preferences?.getEffectiveAudioModel()) {
                    "whisper" -> if (ApiSttSettings.isConfigured(this)) startWhisper() else {
                        micIdle()
                        isRecording = false
                        showApiVoiceServiceMissingDialog()
                    }
                    "whisper-local" -> {
                        isRecording = false
                        handleLocalWhisperSpeechRecognition()
                    }
                    else -> {
                        micIdle()
                        isRecording = false
                    }
                }
            }
        }
    }

    // Opened from [promptCreateFirstCompanion] when a new chat has no companion
    // to open with because none exist yet. On a companion being created the
    // list returns it; adopt it for this chat and mark seeding done. It becomes
    // the default for later chats only after an assistant response succeeds.
    private val createFirstCompanionLauncher = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode == RESULT_OK) {
            val personaId = result.data?.getStringExtra("personaId")
            if (!personaId.isNullOrEmpty()) {
                preferences?.setPersonaId(personaId)
                preferences?.setPersonaActivationSeeded(true)
                // onResume painted before this result assigned the new
                // Companion, so resolve its picture now instead of leaving
                // the default avatar visible until another resume.
                refreshCompanionAvatar()
            }
        }
    }

    private fun openedAtLaunch(): Boolean = intent.getBooleanExtra(EXTRA_OPENED_AT_LAUNCH, false)

    // Opened from the drawer: the previous chat screen stays visible behind this one
    // until this screen's drawer is in place. Its window background is held back
    // until then so it does not dim the previous screen.
    private var revealedFromDrawer = false
    private var heldWindowBackground: android.graphics.drawable.Drawable? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        // A hands-free conversation still running on this chat is shown
        // again as it is; otherwise the chat is read from storage.
        val running = ChatSessionRegistry.continuing(intent?.getStringExtra("chatId"))
        session = running ?: ChatSession(applicationContext)
        session.attachScreen(this, alreadyRunning = running != null)
        org.teslasoft.assistant.util.ResourceDiagnostics.chatScreenCreated(this, this, savedInstanceState != null)
        if (Build.VERSION.SDK_INT >= 30) {
            enableEdgeToEdge(
                statusBarStyle = SystemBarStyle.auto(Color.TRANSPARENT, Color.TRANSPARENT),
                navigationBarStyle = SystemBarStyle.auto(Color.TRANSPARENT, Color.TRANSPARENT)
            )
        }

        WindowCompat.setDecorFitsSystemWindows(window, false)

        val transition = TransitionInflater.from(this).inflateTransition(android.R.transition.move).apply {
            interpolator = LinearOutSlowInInterpolator()
            duration = 300
        }

        val transition2 = TransitionInflater.from(this).inflateTransition(android.R.transition.move).apply {
            interpolator = FastOutLinearInInterpolator()
            duration = 200
        }

        // Set the transition as the shared element enter transition
        window.sharedElementEnterTransition = transition
        window.sharedElementExitTransition = transition2

        super.onCreate(savedInstanceState)
        supportFragmentManager.setFragmentResultListener(
            AdvancedModelSelectorDialogFragment.DIRECT_CHAT_SELECTION_RESULT,
            this
        ) { _, result ->
            val selectedModel = result.getString(AdvancedModelSelectorDialogFragment.SELECTED_MODEL).orEmpty()
            val endpointId = result.getString(AdvancedModelSelectorDialogFragment.SELECTED_ENDPOINT).orEmpty()
            if (selectedModel.isNotBlank() && endpointId.isNotBlank()) {
                applyDirectModelPickerSelection(selectedModel, endpointId)
            }
        }
        quickSettingsComposerState = intent.getStringExtra(EXTRA_QUICK_SETTINGS_COMPOSER_TOKEN)
            ?.let(quickSettingsComposerHandoffs::remove)
        intent.removeExtra(EXTRA_QUICK_SETTINGS_COMPOSER_TOKEN)
        ThemeManager.getThemeManager().applyPalette(this)

        // At app start nothing sits behind this translucent window but the home
        // screen, which the theme's dimmed window background would darken while
        // the chat loads. Show the chat surface instead until the layout exists.
        if (openedAtLaunch()) {
            window.setBackgroundDrawableResource(R.drawable.expandable_window_background_24)
        }
        revealedFromDrawer = intent.getBooleanExtra(ChatDrawerController.EXTRA_REVEAL_FROM_DRAWER, false)
        if (revealedFromDrawer) {
            heldWindowBackground = window.decorView.background
            window.setBackgroundDrawableResource(android.R.color.transparent)
        }

        Thread {
            // Round 4 ordering is load-bearing: resolve the storage lock before
            // touching an encrypted API key or chat history. All Keystore-backed
            // work stays on this worker; only the final UI branch runs on main.
            val startupAttempt = runCatching { prepareChatStartup() }
            runOnUiThread {
                if (isFinishing || isDestroyed) return@runOnUiThread
                val startupResult = startupAttempt.getOrElse { throw it }

                completeChatStartup(startupResult, savedInstanceState)
            }
        }.start()
    }

    private fun completeChatStartup(startupResult: ChatStartupResult, savedInstanceState: Bundle?) {
        if (startupResult.restoreRecoveryRequired || startupResult.storageLocked) {
            ChatDrawerController.retireReplaced(this)
        }

        if (startupResult.restoreRecoveryRequired) {
            startActivity(
                Intent(this, MemoryBackupRestoreActivity::class.java)
                    .setAction(Intent.ACTION_VIEW)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
            )
            finish()
            return
        }

        if (startupResult.storageLocked) {
            startActivity(Intent(this, ChatStorageLockedActivity::class.java).setAction(Intent.ACTION_VIEW))
            finish()
            return
        }

        initializeChatUi(startupResult.preparedChat!!, savedInstanceState)
    }

    /**
     * Cold-start storage work for a chat. The lock gate remains first so a
     * Keystore outage can never masquerade as an empty API key or empty chat.
     */
    private fun prepareChatStartup(): ChatStartupResult {
        if (!PortableRestoreProcessGate.awaitStartupRecovery()) {
            return ChatStartupResult(storageLocked = false, restoreRecoveryRequired = true)
        }
        if (SecurePrefs.isChatStorageLocked(this)) {
            return ChatStartupResult(storageLocked = true)
        }

        if (session.resumedWithoutReload && !session.closed) {
            val live = session
            DefaultUsernameFill.markOpen(live.chatId)
            fillOpenChatId = live.chatId
            return ChatStartupResult(false, preparedChat = PreparedChatStartup(
                live.chatId, live.chatName, live.preferences!!, live.apiEndpointPreferences!!,
                live.logitBiasPreferences!!, live.apiEndpointObject!!,
                ChatPreferences.ChatHistoryResult(ChatStorageHealth.ReadState.OK, live.messages),
                live.pendingConversation, live.conversationMode, null,
                org.teslasoft.assistant.conversation.reply.ReplyRunRegistry.capture(live.chatId),
                documentActions.loadHeader(live.chatId)))
        }

        val extras: Bundle? = intent.extras
        val preparedChatId = extras?.getString("chatId", "") ?: ""
        val preparedChatName = extras?.getString("name", "") ?: ""
        val preparedPreferences = Preferences.getPreferences(this, preparedChatId)
        val preparedEndpointPreferences = ApiEndpointPreferences.getApiEndpointPreferences(this)
        val preparedLogitBiasPreferences = LogitBiasPreferences(
            this,
            preparedPreferences.getLogitBiasesConfigId()
        )
        val preparedEndpoint = preparedEndpointPreferences.getApiEndpoint(
            this,
            preparedPreferences.getApiEndpointId()
        )
        val chatPreferences = ChatPreferences.getChatPreferences()
        // Registered before the read so a background username fill of this
        // chat finishes first and never writes while the chat is open.
        DefaultUsernameFill.markOpen(preparedChatId)
        fillOpenChatId = preparedChatId
        val replyReadStamp = org.teslasoft.assistant.conversation.reply.ReplyRunRegistry.capture(preparedChatId)
        val replyRunAtRead = replyReadStamp.run
        val historyResult = chatPreferences.getChatByIdResult(this, preparedChatId, DamagedChatOperation.OPENING_A_CHAT)
        // Saving the start date reads the whole chat list; once every chat's date
        // has been filled in, there is nothing left to save.
        if (!org.teslasoft.assistant.preferences.chatnavigation.ChatListIndex.startDatesFilled(this)) {
            chatPreferences.rememberChatStartDate(
                this, preparedChatId,
                org.teslasoft.assistant.ui.drawer.ChatListDetails.fromMessages(historyResult.messages).startedAt
            )
        }
        val coordinator = NewConversationCoordinator(this)
        var preparedPending = intent.getBooleanExtra("pendingConversation", false) ||
            coordinator.isPending(preparedChatId)
        val preparedMode = coordinator.readMode(preparedChatId)
        // If the process died after the first payload/settings commit but
        // before (or immediately after) the chat-list commit, finish the
        // journal idempotently. Never append or dispatch the turn again.
        if (preparedPending && coordinator.hasCommitJournal(preparedChatId) &&
            historyResult.messages.isNotEmpty()
        ) {
            preparedPending = !coordinator.commitPendingConversation(
                PendingConversationState(preparedChatId, preparedChatName, preparedMode),
                historyResult.messages
            ).succeeded
        }
        // Every stored message gets its permanent ID once (MessageIdentity);
        // older chats receive them here, the first time they are opened.
        val fillName = DefaultUsernameFill.activeName(this)
        if (replyRunAtRead == null && ChatStorageHealth.isAuthoritative(historyResult.state) &&
            (LegacyReasoningRepair.repairHistory(historyResult.messages) or
                org.teslasoft.assistant.preferences.MessageIdentity.ensure(historyResult.messages) or
                // Messages saved before permanent numbers existed receive
                // theirs in their current order when this save runs.
                org.teslasoft.assistant.preferences.MessageNumbers.needsNumbers(historyResult.messages) or
                (fillName != null && DefaultUsernameFill.fillNameless(historyResult.messages, fillName)))
        ) {
            // This method already runs on the startup storage worker. Update
            // the encrypted preference before binding, but let SharedPreferences
            // flush it to disk asynchronously so the one-time cleanup does not
            // add a synchronous disk wait to chat opening.
            chatPreferences.saveChatHistory(
                this,
                preparedChatId,
                historyResult.messages,
                synchronous = false
            )
        }
        // A regeneration the app closed during: put the removed reply back,
        // or fold the new reply into its versions, then forget it.
        if (replyRunAtRead == null && ChatStorageHealth.isAuthoritative(historyResult.state) &&
            org.teslasoft.assistant.conversation.reply.ReplyRunRegistry.isCurrent(preparedChatId, replyReadStamp)
        ) {
            recoverPendingRegeneration(preparedPreferences, chatPreferences, preparedChatId, historyResult.messages)
        }
        // Copy the usage already stored in messages into the chat's usage log
        // once, before any delete or regeneration in this session can drop it.
        if (ChatStorageHealth.isAuthoritative(historyResult.state)) {
            UsageLogStore.seedOnce(preparedPreferences, historyResult.messages)
        }

        return ChatStartupResult(
            storageLocked = false,
            preparedChat = PreparedChatStartup(
                preparedChatId,
                preparedChatName,
                preparedPreferences,
                preparedEndpointPreferences,
                preparedLogitBiasPreferences,
                preparedEndpoint,
                historyResult,
                preparedPending,
                preparedMode,
                replyRunAtRead,
                replyReadStamp,
                documentActions.loadHeader(preparedChatId)
            )
        )
    }

    /** Build the chat screen only after its encrypted startup data is ready. */
    private fun initializeChatUi(prepared: PreparedChatStartup, savedInstanceState: Bundle?) {
        if (!session.resumedWithoutReload && !org.teslasoft.assistant.conversation.reply.ReplyRunRegistry.isCurrent(prepared.chatId, prepared.replyReadStamp)) {
            // A reply finished while startup was reading. Reload the complete
            // transaction (including carrier updates and removals), never one row.
            Thread {
                val retry = runCatching { prepareChatStartup() }
                runOnUiThread {
                    if (!isFinishing && !isDestroyed) completeChatStartup(retry.getOrElse { throw it }, savedInstanceState)
                }
            }.start()
            return
        }
        if (!session.resumedWithoutReload) chatId = prepared.chatId
        // Opening a chat screen starts every Summarizer prompt from its
        // collection's default. A Quick Settings rebuild of this same screen
        // carries the choices over, and so does recreation.
        if (!session.resumedWithoutReload && savedInstanceState == null &&
            !intent.getBooleanExtra(SummarizerPromptSession.EXTRA_KEEP_CHOICES, false)
        ) {
            SummarizerPromptSession.reset(chatId)
        }
        if (!session.resumedWithoutReload) {
            chatName = prepared.chatName
            preferences = prepared.preferences
            apiEndpointPreferences = prepared.apiEndpointPreferences
            logitBiasPreferences = prepared.logitBiasPreferences
            apiEndpointObject = prepared.apiEndpointObject
            pendingConversation = prepared.pendingConversation
            conversationMode = prepared.conversationMode
        }
        ResizeTrace.enabled = preferences?.getKeyboardChatInteractionDebugging() == true
        title = chatName
        // Remembered for Client Opens With Last Used Chat Open; a new chat
        // not yet sent clears it, so launch opens a new chat as usual.
        preferences?.setLastUsedChatId(if (pendingConversation) "" else chatId)

        // Hands-free is a live, per-session control started from the conversation
        // button — never a persisted setting (there is no settings toggle any
        // more). Opening a chat starts disengaged; the flag is only ever turned
        // on by an explicit button tap, so a value left over from a previous
        // session (or a hard kill mid-loop) can never auto-resume a conversation
        // the moment the chat opens. A conversation still running without its
        // screen is shown as it is.
        if (!session.resumedWithoutReload) {
            setHandsFreeEngaged(false)
            handsFreeStopped = false
        }

        if (Build.VERSION.SDK_INT >= 33) {
            onBackInvokedDispatcher.registerOnBackInvokedCallback(
                OnBackInvokedDispatcher.PRIORITY_DEFAULT
            ) {
                if (drawerController?.isOpen() == true) {
                    drawerController?.close()
                } else if (includeStripController?.collapseIfExpanded() == true) {
                    // The expanded Includes overlay consumes Back first.
                } else if (textHighlight.isActive) {
                    textHighlight.clear()
                } else if (chatSearch?.closeIfOpen() == true) {
                    // An open Search bar closes first.
                } else if (selectionMode.isActive) {
                    selectionMode.exit()
                } else {
                    finishActivity()
                }
            }
        } else {
            onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
                override fun handleOnBackPressed() {
                    if (drawerController?.isOpen() == true) {
                        drawerController?.close()
                    } else if (includeStripController?.collapseIfExpanded() == true) {
                        // The expanded Includes overlay consumes Back first.
                    } else if (textHighlight.isActive) {
                        textHighlight.clear()
                    } else if (chatSearch?.closeIfOpen() == true) {
                        // An open Search bar closes first.
                    } else if (selectionMode.isActive) {
                        selectionMode.exit()
                    } else {
                        finishActivity()
                    }
                }
            })
        }

        setContentView(R.layout.activity_chat)
        if (openedAtLaunch()) window.setBackgroundDrawable(android.graphics.drawable.ColorDrawable(com.google.android.material.color.MaterialColors.getColor(this, R.attr.appLaunchScrimColor, "appLaunchScrimColor")))
        drawerController = ChatDrawerController.install(
            this,
            findViewById(R.id.expandable_window_root)
        ) { chatId }
        // A new or saved chat opened from the drawer is revealed as the drawer pulls back.
        if (intent.getBooleanExtra(ChatDrawerController.EXTRA_REVEAL_FROM_DRAWER, false)) {
            intent.removeExtra(ChatDrawerController.EXTRA_REVEAL_FROM_DRAWER)
            drawerController?.revealChat(
                intent.getIntExtra(ChatDrawerController.EXTRA_DRAWER_FIRST_ROW, androidx.recyclerview.widget.RecyclerView.NO_POSITION),
                intent.getIntExtra(ChatDrawerController.EXTRA_DRAWER_FIRST_ROW_OFFSET, 0)
            ) {
                heldWindowBackground?.let { window.setBackgroundDrawable(it) }
                heldWindowBackground = null
            }
        }

        preloadAmoled()
        reloadAmoled()

        if (!session.resumedWithoutReload) mediaPlayer = MediaPlayer()

        // Read-only audio output-route observer (Bluetooth / wired headset
        // connect & disconnect). Diagnostics only; it never changes routing.
        registerAudioRouteDiagnostics()

        threadLoader = findViewById(R.id.thread_loader)
        // The blank chat opened at app start has nothing to load behind the
        // overlay, so it appears directly instead of flashing the spinner. A chat
        // opened from the drawer is already loaded and covered by the drawer.
        threadLoader?.visibility = if (openedAtLaunch() || revealedFromDrawer) View.GONE else View.VISIBLE

        val chatActivityTitle: TextView = findViewById(R.id.chat_activity_title)
        val keyboardInput: LinearLayout = findViewById(R.id.keyboard_input)

        initSettings(prepared.historyResult, prepared.replyRunAtRead, prepared.replyReadStamp)

        // The Activity window may already be attached because startup storage
        // now loads on a worker. Apply insets explicitly once the chat views
        // exist; onAttachedToWindow may have run before setContentView.
        adjustPaddings()

        if (savedInstanceState != null && !session.resumedWithoutReload) {
            onRestoredState(savedInstanceState)
        }
        quickSettingsComposerState?.takeIf { !session.resumedWithoutReload }?.let { state ->
            explicitImagineDraft = state.explicitImagineDraft
            composerSurface?.restoreHierarchyState(state.hierarchy)
        }
        quickSettingsComposerState = null

        // §5 recovery: reattach to a generation that is still running for
        // this chat and re-show its Creating Image row. Skipped while the
        // blocking storage-unavailable state owns the screen.
        if (!chatStorageUnavailable && adapter != null) {
            restoreImageGenerationJobState()
        }

        chatStartupComplete = true
        documentActions.bindHeader(prepared.chatId, prepared.documents)
        if (prepared.replyRunAtRead != null || session.resumedWithoutReload) documentActions.refresh()
        org.teslasoft.assistant.conversation.recall.LiveConversationRecall.warmUp(applicationContext, chatId)
        session.showHeldDialog()
        // Opened from the bookmark star in the chat list.
        if (intent.getBooleanExtra(ChatBookmarkActions.EXTRA_OPEN_BOOKMARKS, false)) {
            intent.removeExtra(ChatBookmarkActions.EXTRA_OPEN_BOOKMARKS)
            if (!chatStorageUnavailable) bookmarkActions.openScreen(null)
        }
        // onResume may have run before this chat's preferences were installed;
        // load the active user identity now so the first message is stamped
        // with the Roleplay or Glamour name in effect.
        refreshUserIdentity()
        if (!PortableRestoreRecoveryFlow.showIfPending(this)) {
            if (!PortableRestoreOutcomeFlow.showIfPending(this)) {
                DatabaseRecoveryFlows.showPendingNoticeIfAny(this)
            }
        }
    }

    override fun dispatchTouchEvent(event: MotionEvent): Boolean {
        if (event.action == MotionEvent.ACTION_DOWN) {
            textHighlight.onWindowTouchDown(event.rawX, event.rawY)

            if (includeStripController?.isExpanded() == true) {
                val bounds = Rect()
                val touchedInsideStrip =
                    includeStrip?.getGlobalVisibleRect(bounds) == true &&
                        bounds.contains(event.rawX.toInt(), event.rawY.toInt())
                if (!touchedInsideStrip) includeStripController?.collapseIfExpanded()
            }

            if (visionActions?.visibility == View.VISIBLE) {
                val bounds = Rect()
                val touchedInsideMenu =
                    visionActions?.getGlobalVisibleRect(bounds) == true &&
                        bounds.contains(event.rawX.toInt(), event.rawY.toInt())
                val touchedPaperclip =
                    btnAttachFile?.getGlobalVisibleRect(bounds) == true &&
                        bounds.contains(event.rawX.toInt(), event.rawY.toInt())

                // Leave paperclip taps for its click listener so it can still
                // toggle the menu closed. Every other outside tap dismisses
                // the menu before the tapped control handles its own action.
                if (!touchedInsideMenu && !touchedPaperclip) {
                    visionActions?.visibility = View.GONE
                }
            }

            composerSurface?.let { surface ->
                val bounds = Rect()
                val touchedInsideComposer =
                    surface.getGlobalVisibleRect(bounds) &&
                        bounds.contains(event.rawX.toInt(), event.rawY.toInt())
                if (!touchedInsideComposer) surface.collapseIfEmptyOutsideTap()
            }

        }
        return super.dispatchTouchEvent(event)
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        // Reached only for configuration changes listed in the manifest's
        // configChanges — those are absorbed here WITHOUT recreating the Activity,
        // so the live conversation, generation, and mic loop survive untouched.
        // Logged so a screen-off reproduction can show a night-mode/orientation
        // flip landing here (conversation preserved) rather than in onDestroy
        // (conversation torn down). Gated on voice diagnostics: config changes
        // (e.g. rotations) can be frequent, so this must not spam the Event log.
        val night = (newConfig.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
                Configuration.UI_MODE_NIGHT_YES
        val orientation = when (newConfig.orientation) {
            Configuration.ORIENTATION_LANDSCAPE -> "landscape"
            Configuration.ORIENTATION_PORTRAIT -> "portrait"
            else -> "undefined"
        }
        logVoiceEvent(
            "ChatActivity configuration change absorbed (no recreation):" +
                    " night=$night orientation=$orientation" +
                    " handsFreeService=${HandsFreeService.isRunning}"
        )
        scheduleComposerHeightUpdate()
    }

    public override fun onDestroy() {
        detachHeldDialogs()
        // A running hands-free conversation goes on without this screen;
        // otherwise the screen's coroutines end as the screen is destroyed and
        // the conversation's own work ends with them.
        val continuing = session.screen !== this || session.continuesWithoutScreen()
        if (!continuing && isFinishing && !recreatingForSettings && chatId.isNotBlank()) {
            SummarizerPromptSession.reset(chatId)
        }
        if (!continuing) session.cancelWork()
        // Parallel Responses already sent keep running and saving; a continuing
        // conversation keeps receiving them in its rows.
        parallelChat.close(keepsWriting = continuing)

        backgroundActivity?.release()
        org.teslasoft.assistant.util.summarizer.ChatOutlineRunner.unregister(chatOutlineStarter)
        bookmarkNavigation?.dispose()
        bookmarkNavigation = null
        chatSearch?.dispose()
        chatSearch = null
        if (bookmarkActionsHolder.isInitialized()) bookmarkActions.dispose()
        jumpButtons?.dispose()
        jumpButtons = null
        PortableRestoreOutcomeFlow.onActivityDestroyed(this)
        // Tombstone for the event log: when the OS (or a navigation flow)
        // destroys this screen while a voice conversation is live, everything
        // below silently kills the readback and the loop. Without this line
        // the user sees "the voice just stopped / the mic never came back"
        // with no trace anywhere.
        val voiceWasLive = isRecording || handsFreeReadbackExpected ||
                (try { tts?.isSpeaking == true } catch (_: Exception) { false }) ||
                (try { mediaPlayer?.isPlaying == true } catch (_: Exception) { false })
        voiceLogGroup.run {
            if (voiceWasLive) {
                logVoiceEvent("chat screen destroyed while voice was active — " +
                        (if (continuing) "voice conversation continues without the chat screen"
                        else "readback and mic loop torn down") +
                        if (isFinishing) " (screen was closed)" else " (destroyed by the system)")
            }
            // Decisive lifecycle record for the screen-off / route-change interruption
            // investigation. onDestroy currently always runs the full session teardown
            // below (killAllProcesses + stopHandsFreeService), so changingConfig=true
            // here means a mere Android configuration recreation is being treated as a
            // genuine conversation end — the exact condition that produced an
            // app_cancel "screen was closed" on a turn the user never abandoned. With
            // uiMode now handled in the manifest, a night-mode flip should no longer
            // reach this path; if this line still reports changingConfig=true after
            // the fix, a different configuration change is recreating the Activity and
            // the teardown must learn to distinguish the two. Always persisted (bounded
            // to once per destroy) so the next reproduction is conclusive.
            val teardownAction = if (continuing)
                "voice conversation continues without the chat screen"
            else if (isChangingConfigurations)
                "full teardown (configuration recreation — session state will be lost)"
            else "full teardown (genuine destroy)"
            logVoiceEventAlways(
                "ChatActivity destroy: finishing=$isFinishing" +
                        " changingConfig=$isChangingConfigurations" +
                        " generationActive=${requestPreparationInProgress || providerRequestDispatched}" +
                        " providerDispatched=$providerRequestDispatched" +
                        " readbackActive=$voiceWasLive" +
                        " readbackExpected=$handsFreeReadbackExpected" +
                        " handsFreePref=${session.savedHandsFreeSetting()}" +
                        " handsFreeEngaged=${handsFreeMode}" +
                        " handsFreeService=${HandsFreeService.isRunning}" +
                        " turn=${currentLifecycleTurnId.ifBlank { "none" }}" +
                        " action=$teardownAction" +
                        " " + org.teslasoft.assistant.util.MemoryDiagnostics.javaHeapField()
            )
            // Route snapshot at destruction, in the separate AudioRoute family. Pairs
            // with the "readback start" snapshot and any device add/remove lines so a
            // destroy at the TTS/readback boundary can be matched against whatever the
            // audio route was doing at that moment.
            logVoiceEventAlways("AudioRoute [chat destroy]: ${describeAudioOutputRoute()}")
        }
        speechNotice?.dismiss()

        // Navigation only detaches this screen. The process-wide controller
        // keeps summarizing/compacting until it completes or the user cancels.
        org.teslasoft.assistant.util.summarizer.SummarizerControllerRegistry
            .detach(chatId, summarizerListener)
        summarizerStatusHandler.removeCallbacksAndMessages(null)

        // Detach from the image job registry WITHOUT cancelling the job:
        // the generation deliberately survives leaving the chat and
        // recreation (§5); with no screen attached its result is written
        // straight into the stored history. Always detach, including after
        // this chat was deleted, so the registry never keeps a destroyed
        // screen alive; the registry itself discards a deleted chat's result.
        ImageGenerationJobRegistry.detach(chatId, this)

        // Compacting continues without the screen; only its dialog closes.
        compactionProgressDialog.dismiss()
        // A running hands-free conversation goes on; otherwise everything it
        // holds is released (a reply already sent keeps going and is saved,
        // ReplyRun.handOff), and everything below stops this screen's own work.
        if (continuing) {
            // The conversation keeps the chat marked open while it runs.
            if (session.screen === this) {
                session.detachScreen(this, fillOpenChatId)
                fillOpenChatId = null
            }
        } else {
            session.releaseConversation("chat screen destroyed")
        }

        // Release the read-only audio-route observer with this Activity instance.
        unregisterAudioRouteDiagnostics()

        // Cancel any in-flight image import. Its own completion handler sees
        // isDestroyed and deletes freshly written bytes that never became a
        // persisted include, so cancelling here just stops the work promptly.
        for (scope in imageImportScopes.toList()) {
            try { scope.cancel() } catch (_: Exception) { /* ignore */ }
        }
        imageImportScopes.clear()

        if (!continuing && isFinishing && pendingConversation && chatId.isNotBlank() && !recreatingForSettings) {
            // Only a conversation that is genuinely empty is discarded here;
            // the coordinator finishes the first commit for one that holds
            // turns rather than deleting it.
            NewConversationCoordinator(this).abandonPendingConversationInBackground(chatId, chatName)
        }
        super.onDestroy()
        fillOpenChatId?.let { DefaultUsernameFill.markClosed(it) }
        fillOpenChatId = null
        if (!continuing) session.close()
        org.teslasoft.assistant.util.ResourceDiagnostics.chatScreenDestroyed(
            this, this, isFinishing, isChangingConfigurations
        )
    }

    /**
     * Shows a hands-free conversation that kept running while no screen
     * showed it, as it is now: the conversation button's live look, the
     * progress indicator (with its Stop) while a turn runs, and an image
     * waiting for Create or Cancel.
     */
    private fun showRunningConversation() {
        session.releaseKeptOpenMark()
        // Words a turn still holds until it is committed go back into the message box.
        session.heldComposerText?.let { held ->
            messageInput?.setText(held)
            messageInput?.setSelection(held.length)
            session.heldComposerText = null
        }
        val turnRunning = org.teslasoft.assistant.ui.chat.RunningTurn.isRunning(
            preparingRequest = requestPreparationInProgress,
            requestActive = generationRequestActive,
            replyDispatched = providerRequestDispatched,
            replyEnded = currentReplyRun?.ended == true,
            toolTurnWaiting = currentToolTurn != null,
            replyJobActive = replyJob?.isActive == true
        )
        if (turnRunning || transcriptionInProgress) {
            disableTurnControlsUnlessTheyAreStops()
            setGenerationProgressVisible(true)
            session.progressStop?.let { progress?.setOnClickListener(it) }
        }
        if (isHandsFreeEngaged()) {
            micHandsFreeActive(listening = isRecording && !handsFreeReadbackExpected)
            if (transcriptionInProgress) micTranscribing()
        }
        if (pendingImageConfirmation != null) showImageConfirmationCard(session.pendingImageConfirmationPrompt)
    }

    /** SYSTEM INITIALIZATION START **/
    /** Reload path used after an in-chat image update; storage stays off main. */
    internal fun initSettings() {
        val appContext = applicationContext
        val currentChatId = chatId
        Thread {
            val readStamp = org.teslasoft.assistant.conversation.reply.ReplyRunRegistry.capture(currentChatId)
            val replyRunAtRead = readStamp.run
            val historyResult = ChatPreferences.getChatPreferences()
                .getChatByIdResult(appContext, currentChatId, DamagedChatOperation.OPENING_A_CHAT)
            runOnUiThread {
                if (!isFinishing && !isDestroyed) initSettings(historyResult, replyRunAtRead, readStamp)
            }
        }.start()
    }

    @Suppress("unchecked")
    internal fun initSettings(
        historyResult: ChatPreferences.ChatHistoryResult,
        replyRunAtRead: org.teslasoft.assistant.conversation.reply.ReplyRun? = null,
        readStamp: org.teslasoft.assistant.conversation.reply.ReplyRunRegistry.ReadStamp? = null
    ) {
        if (!session.resumedWithoutReload && readStamp != null && !org.teslasoft.assistant.conversation.reply.ReplyRunRegistry.isCurrent(chatId, readStamp)) {
            initSettings()
            return
        }
        // Brand-new chat: adopt the provider/model/routing the last conversation
        // successfully used, before the endpoint/key below are read. Updates
        // apiEndpointObject when it restores; otherwise records what the UI must
        // do once it exists (a dialog, or the API Endpoints screen).
        if (!session.resumedWithoutReload) maybeRestoreProviderForNewChat(historyResult)

        key = apiEndpointObject?.apiKey!!
        // The auxiliary client (cloud Whisper, TTS, image generation,
        // function calling) must follow the active chat's endpoint. It used
        // to grab a key from any saved api.openai.com endpoint, which leaked
        // audio and message content to OpenAI while chatting with a
        // local/custom endpoint.
        openAIKey = apiEndpointObject?.apiKey

        endSeparator = preferences!!.getEndSeparator()
        prefix = preferences!!.getPrefix()


        if (key == null) {
            startActivity(Intent(this, WelcomeActivity::class.java).setAction(Intent.ACTION_VIEW))
            finishActivity()
        } else {
            val live = session.resumedWithoutReload
            if (!live) autoLangDetect = preferences!!.getAutoLangDetect()
            // A conversation that kept running without its screen keeps its
            // own messages: its reply and turns are written there as they go.
            if (!live) messages = historyResult.messages

            // A LOCKED/CORRUPT/FAILED history must never render as an empty
            // conversation the user can talk into (Round 4): the encrypted
            // value is preserved and write-blocked in ChatPreferences; here
            // the owner-approved blocking state covers the screen and every
            // send/save path checks chatStorageUnavailable.
            if (!ChatStorageHealth.isAuthoritative(historyResult.state)) {
                chatStorageUnavailable = true
                MaterialAlertDialogBuilder(this, R.style.App_MaterialAlertDialog)
                    .setTitle(R.string.chat_unavailable_title)
                    .setMessage(R.string.chat_unavailable_body)
                    .setCancelable(false)
                    .setPositiveButton(R.string.chat_unavailable_back) { _, _ -> finishActivity() }
                    .show()
            }

            // R8 fix
            if (messages == null) messages = arrayListOf()
            if (chatMessages == null) chatMessages = arrayListOf()

            // A reply still marked "streaming" on disk means the previous
            // session died mid-generation and nothing wrote a terminal state
            // (a hard process kill runs no code on the way out). Reconcile it
            // to "interrupted" once so it can't masquerade as a finished reply,
            // and persist. Idempotent; the partial text is untouched.
            var reconciledStreaming = false
            if (!live) {
                // A reply still being received (with no screen) keeps its row as is.
                val liveReplyRowId = org.teslasoft.assistant.conversation.reply.ReplyRunRegistry.active(chatId)
                    ?.takeIf { !it.ended }?.replyRowId.orEmpty()
                // Parallel Responses still being received with no screen keep
                // their rows; what they saved meanwhile is put into them here.
                val liveParallelRows = HashSet<String>()
                if (!parallelChat.attachRunning(liveParallelRows) {
                        readStamp == null || org.teslasoft.assistant.conversation.reply.ReplyRunRegistry.isCurrent(chatId, readStamp)
                    }) {
                    initSettings()
                    return
                }
                for (message: HashMap<String, Any> in messages) {
                    if (liveReplyRowId.isNotBlank() &&
                        org.teslasoft.assistant.preferences.MessageIdentity.idOf(message) == liveReplyRowId
                    ) continue
                    if (message["message_id"] in liveParallelRows) continue
                    if (message.containsKey(org.teslasoft.assistant.conversation.responsegroups.ResponseGroupCodec.KEY)) {
                        if (org.teslasoft.assistant.conversation.responsegroups.ResponseGroupRecovery.reconcile(message)) reconciledStreaming = true
                        continue
                    }
                    val reconciled = MessageCompletionState.reconcileOnLoad(
                        message[MessageCompletionState.KEY_STATE]?.toString()
                    )
                    if (reconciled != null) {
                        message[MessageCompletionState.KEY_STATE] = reconciled
                        message[MessageCompletionState.KEY_STATE_DETAIL] = MessageCompletionState.DETAIL_PROCESS_DEATH
                        reconciledStreaming = true
                    }
                }
                if (reconciledStreaming) saveSettings()

                for (message: HashMap<String, Any> in messages) {
                    if (MessageVisibility.isHidden(message)) continue
                    if (message["isBot"] == true) {
                        chatMessages.add(
                            ChatMessage(
                                role = ChatRole.Assistant,
                                content = modelFacingContent(message)
                            )
                        )
                    } else {
                        chatMessages.add(
                            ChatMessage(
                                role = ChatRole.User,
                                content = modelFacingContent(message)
                            )
                        )
                    }
                }
            }

            if (!live) {
                loadPendingIncludes()
                // A kept snapshot can omit files still needed by the last disk history.
                if (!org.teslasoft.assistant.preferences.ChatHistoryWriteOrder.shared.hasPending(chatId)) {
                    reconcileChatImages()
                    reconcileChatPdfs()
                }
            }

            selectionMode.rebuild(messages)


            adapter = ChatAdapter(messages, selectionMode.entries, this, preferences!!, chatId)
            adapter?.setChatUsername(preferences?.getChatUsername().orEmpty())
            adapter?.setManualCompactionBoundary(
                preferences?.getManualCompactionBoundary() ?: 0,
                compactionInUse = preferences?.getUseSummarizedConversationProjection() != false
            )
            adapter?.setOnUpdateListener(this)
            adapter?.registerAdapterDataObserver(object : RecyclerView.AdapterDataObserver() {
                override fun onChanged() = refreshNewChatButton()
                override fun onItemRangeChanged(positionStart: Int, itemCount: Int) = refreshNewChatButton()
                override fun onItemRangeInserted(positionStart: Int, itemCount: Int) = refreshNewChatButton()
                override fun onItemRangeRemoved(positionStart: Int, itemCount: Int) = refreshNewChatButton()
            })

            initUI()
            // After initUI binds the header buttons.
            refreshNewChatButton()
            refreshActiveProfileButton()
            reloadAmoled()
            // A running conversation keeps its microphone, voice and client.
            if (!live) {
                initSpeechListener()
            }
            initLogic()
            if (!live) initAI()

            // The chat UI now exists, so a missing/absent configuration can be
            // surfaced (a dialog + Summoning Circle, or the API Endpoints screen).
            handleProviderRestoreOutcome()
            if (live) {
                // The conversation's rows are this screen's: its Parallel Responses now show here.
                parallelChat.attachRunning(HashSet()) { true }
                parallelChat.showRunning()
                showRunningConversation()
            } else {
                attachToRunningReply()
                // Parallel Responses still being received hold the turn controls, as when sent here.
                parallelChat.showRunning()
                resumeWaitingImageApproval()
                // A last message with no reply (Android ended the app before
                // its turn could finish) offers Retry; nothing resends it by itself.
                adapter?.setTrailingUserRetry(
                    messages.lastOrNull()?.get("isBot") == false &&
                        org.teslasoft.assistant.conversation.reply.ReplyRunRegistry.active(chatId)?.ended != false &&
                        pendingImageConfirmation == null && !requestPreparationInProgress
                )
                session.recoverInterruptedHandsFree()
            }
        }
    }

    @SuppressLint("SetTextI18n", "ClickableViewAccessibility", "NotifyDataSetChanged")
    private fun initUI() {
        btnMicro = findViewById(R.id.btn_micro)
        btnSettings = findViewById(R.id.btn_settings)
        btnChatMenu = findViewById(R.id.btn_chat_menu)
        chat = findViewById(R.id.messages)
        jumpButtons?.dispose()
        jumpButtons = ChatJumpButtonsController(findViewById(R.id.chat_jump_rail), chat!!)
        bookmarkNavigation?.dispose()
        bookmarkNavigation = BookmarkNavigationController(
            findViewById(R.id.bookmark_navigation), chat!!, adapter!!
        ) {
            messages.mapIndexedNotNull { position, message ->
                if (MessageBookmarks.isBookmarked(message)) BookmarkNavigation.Target(
                    org.teslasoft.assistant.preferences.MessageIdentity.idOf(message),
                    position, BookmarkNavigation.displayedText(
                        message, ChatAdapter.parseVariants(message[ChatAdapter.KEY_VARIANTS]?.toString())
                    )
                ) else null
            }
        }.also { controller -> controller.onOpenList = { position -> bookmarkActions.openScreen(position?.let(messages::getOrNull)) } }
        chatSearch?.dispose()
        chatSearch = org.teslasoft.assistant.ui.chat.search.ChatSearchController(
            findViewById(R.id.chat_search_bar), chat!!, adapter!!, lifecycleScope,
            messages = { messages }
        )
        messageInput = findViewById(R.id.message_input)
        messageInput?.let { input ->
            org.teslasoft.assistant.ui.chat.AsteriskAutoPair.attach(input) {
                Preferences.getPreferences(this, "").getAutoInsertSecondAsterisk()
            }
        }
        experimentalModeHint = messageInput?.let { input ->
            ExperimentalModeHint(input) { preferences }.also { it.refresh() }
        }
        btnSend = findViewById(R.id.btn_send)
        progress = findViewById(R.id.progress)
        activityTitle = findViewById(R.id.chat_activity_title)
        btnNewChat = findViewById(R.id.btn_new_chat)
        actionBar = findViewById(R.id.action_bar)
        btnBack = findViewById(R.id.btn_back)
        btnConversationSummary = findViewById(R.id.btn_conversation_summary)
        btnSummarizerErrors = findViewById(R.id.btn_summarizer_errors)
        btnActiveProfile = findViewById(R.id.btn_active_profile)
        btnActiveProfile?.setOnClickListener { showActiveProfile() }
        summarizerErrorBadge = findViewById(R.id.summarizer_error_badge)
        summarizerOperationChip = findViewById(R.id.summarizer_operation_chip)
        findViewById<View>(R.id.btn_background_activity)?.visibility = View.GONE
        ConversationIndexingIcon(this, findViewById(R.id.btn_conversation_indexing)).attach()
        refreshProviderFallbackWarning()
        summarizerOperationSpinner = findViewById(R.id.summarizer_operation_spinner)
        summarizerOperationSuccess = findViewById(R.id.summarizer_operation_success)
        summarizerOperationText = findViewById(R.id.summarizer_operation_text)
        summarizerOperationCancel = findViewById(R.id.summarizer_operation_cancel)
        keyboardFrame = findViewById(R.id.keyboard_frame)
        keyboardInput = findViewById(R.id.keyboard_input)
        composerSurface = findViewById(R.id.composer_surface)
        root = findViewById(R.id.root)
        btnAttachFile = findViewById(R.id.btn_attach)
        btnChatTools = findViewById(R.id.btn_chat_tools)
        btnPersistentIncludes = findViewById(R.id.btn_persistent_includes)
        btnExpandContent = findViewById(R.id.btn_expand_content)
        btnCollapseContent = findViewById(R.id.btn_collapse_content)
        visionActions = findViewById(R.id.vision_action_selector)
        btnVisionActionCamera = findViewById(R.id.action_camera)
        btnVisionActionGallery = findViewById(R.id.action_gallery)
        btnVisionActionDocument = findViewById(R.id.action_document)
        btnToolCreateImage = findViewById(R.id.action_create_image)
        includeStrip = findViewById(R.id.include_strip)
        initIncludeStrip()
        memoryAttachments.bind(chatId)

        composerSurface?.setExpansionListener { expanded ->
            setComposerContainerExpanded(expanded)
        }
        // The RecyclerView is constrained directly to the composer host, so its
        // bottom edge follows both the composer's own growth and every IME
        // inset frame. Both of those note the transcript's position first,
        // while the viewport is still its old size, and the viewport's own
        // resize below is what puts the conversation back against the moving
        // edge afterwards.
        composerSurface?.setResizeAnchorListener(
            before = ::captureTranscriptAnchor,
            after = null
        )
        composerSurface?.onEditingStarted = {
            // Starts the trace at the tap, so the record covers the composer
            // growing and the keyboard arriving as one sequence.
            ResizeTrace.resize("composer tapped: editing started")
            disableAutoScroll = true
            imeClosingForSend = false
        }
        chat?.shouldHoldPositionOnResize = { !imeClosingForSend }
        // Keyboard Chat Interaction Debugging (see ResizeTrace).
        chat?.traceExtraState = {
            "imeClosingForSend=$imeClosingForSend disableAutoScroll=$disableAutoScroll " +
                "keyboardOpen=${keyboardInput?.isKeyboardOpen} composerExpanded=${composerSurface?.isExpanded()}"
        }
        keyboardInput?.onBottomInsetChanging = { keyboardOpen, retreating ->
            // The keyboard closing because the user hit Send is the one change
            // no position is held across: that send asked for the reply, and
            // the transcript is meant to follow it up the screen. Every other
            // arrival or departure holds the conversation where it was.
            //
            // That close can take several frames, and the early ones still
            // report the keyboard as present. So the exception lasts until the
            // keyboard is actually gone rather than ending at the first frame,
            // which would hand the rest of the close back to the hold and
            // strand the reply off screen. The keyboard coming back up ends it
            // immediately, whatever it interrupts.
            if (imeClosingForSend && (retreating || !keyboardOpen)) {
                ResizeTrace.resize("activity: send-close, hold released (open=$keyboardOpen retreating=$retreating)")
                ResizeTrace.sendClosingKeyboard()
                chat?.releaseResizeAnchorForNextLayout()
                if (!keyboardOpen) imeClosingForSend = false
            } else {
                imeClosingForSend = false
                // Opening the keyboard while a reply is streaming means
                // something on screen caught the user's attention. Following
                // stops for the rest of that reply, exactly as touching the
                // conversation does, and putting the keyboard away again does
                // not start it back up.
                if (keyboardOpen) disableAutoScroll = true
                captureTranscriptAnchor("keyboard inset open=$keyboardOpen retreating=$retreating")
            }
        }
        root?.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ ->
            scheduleComposerHeightUpdate()
        }
        keyboardInput?.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ ->
            scheduleComposerHeightUpdate()
        }
        chat?.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ ->
            scheduleComposerHeightUpdate()
        }
        composerSurface?.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ ->
            scheduleComposerHeightUpdate()
        }
        includeStrip?.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ ->
            scheduleComposerHeightUpdate()
        }

        btnPersistentIncludes?.setOnClickListener { anchor ->
            val ids = persistentIncludeIds()
            IncludesPopupController.show(
                anchor = anchor,
                includeIds = ids,
                resolveCurrent = ::resolvePersistentIncludes,
                callbacks = object : IncludesPopupController.Callbacks {
                    override fun onIncludeEdit(includeId: String) {
                        findIncludeById(includeId)?.let(::editInclude)
                    }

                    override fun onIncludeRemove(includeId: String, onRemoved: () -> Unit) {
                        requestIncludeRemoval(includeId, onRemoved)
                    }

                    override fun onIncludeReattach(include: ChatInclude) {
                        this@ChatActivity.onIncludeReattach(include)
                    }

                    override fun onIncludeCondense(includeId: String) {
                        findIncludeById(includeId)?.let(::condenseInclude)
                    }
                }
            )
        }
        refreshPersistentIncludeControls()
        expandableWindowRoot = findViewById(R.id.expandable_window_root)
        blurSelectorView = findViewById(R.id.attach_bg)

        healthBanner = findViewById(R.id.health_banner)
        healthBannerText = findViewById(R.id.health_banner_text)
        healthBannerRepair = findViewById(R.id.health_banner_repair)
        healthBannerOk = findViewById(R.id.health_banner_ok)
        healthBannerRepair?.setOnClickListener {
            // Repair routes to the one home of the repair flow — the Backup &
            // Restore screen — with the affected database's A1 dialog opening
            // immediately.
            val degraded = org.teslasoft.assistant.preferences.backup.DatabaseHealthState.degradedTypes(this)
            val intent = Intent(this, MemoryBackupRestoreActivity::class.java)
            degraded.firstOrNull()?.let {
                intent.putExtra(MemoryBackupRestoreActivity.EXTRA_START_REPAIR_FOR, it.key)
            }
            startActivity(intent)
        }
        healthBannerOk?.setOnClickListener {
            // Acknowledged for this chat screen only; the banner returns on
            // the next chat while the problem persists (§15.2a).
            healthBannerDismissed = true
            healthBanner?.visibility = View.GONE
        }
        initializeConversationModeUi()

        val radius = resources.getDimension(R.dimen.chat_action_menu_blur_radius)
        val decorView = window.decorView
        val rootView = decorView.findViewById<ViewGroup>(android.R.id.content)
        val windowBackground = decorView.background
        blurSelectorView?.setupWith(rootView)
            ?.setFrameClearDrawable(windowBackground)
            ?.setBlurRadius(radius)

        blurSelectorView?.outlineProvider = ViewOutlineProvider.BACKGROUND
        blurSelectorView?.setClipToOutline(true)

        if (isDarkThemeEnabled() && GlobalPreferences.getPreferences(this).getAmoledPitchBlack()) {
            expandableWindowRoot?.backgroundTintList = ColorStateList.valueOf(getColor(R.color.amoled_window_background))
        } else {
            expandableWindowRoot?.backgroundTintList = ColorStateList.valueOf(SurfaceColors.SURFACE_1.getColor(this))
        }

        chat?.itemAnimator = null

        visionActions?.visibility = View.GONE

        btnBack?.setImageResource(R.drawable.ic_back)
        btnChatMenu?.setImageResource(R.drawable.ic_more_vert)

        activityTitle?.text = if (chatName.trim().contains("_autoname_")) "Untitled chat" else chatName

        activityTitle?.isSelected = true

        setGenerationProgressVisible(false)

        micIdle()
        // Initial resting look for the conversation/send button (empty box → the
        // conversation waveform).
        refreshConversationButton()
        btnSettings?.setImageResource(R.drawable.ic_settings)

        btnBack?.contentDescription = getString(R.string.drawer_open)
        btnBack?.setOnClickListener { drawerController?.open() }

        activityTitle?.setOnClickListener { showRenameChatDialog() }

        val linearLayoutManager = ChatTranscriptLayoutManager(this)

        chat?.setLayoutManager(linearLayoutManager)

        // Text highlighting first, so a tap that clears a highlight is not
        // also taken as a Selection Mode toggle.
        chat?.let { textHighlight.attach(it) }
        chat?.let { selectionMode.attach(findViewById(R.id.chat_selection_bar), it) }
        chat?.addItemDecoration(
            FirstMessagePortraitInset { preferences?.getShowChatProfileImages() == true }
        )

        chat?.adapter = adapter
        // Supply the anchor before RecyclerView can measure or draw row zero.
        positionInitialTranscript()

        // First paint of both avatars (resolved off-main), and the replay of
        // any refresh requested before this adapter was attached.
        onAvatarTargetReady()

        // Observe before dispatching to a message child: links, selection and
        // message controls can consume a touch before an OnTouchListener sees it.
        chat?.onUserInteraction = {
            disableAutoScroll = true
            imeClosingForSend = false
        }

        if (threadLoader?.visibility == View.VISIBLE) Handler(Looper.getMainLooper()).postDelayed({
            val fadeOut: Animation = AnimationUtils.loadAnimation(this, R.anim.fade_out)
            threadLoader?.startAnimation(fadeOut)

            fadeOut.setAnimationListener(object : Animation.AnimationListener {
                override fun onAnimationStart(animation: Animation) { /* UNUSED */ }
                override fun onAnimationEnd(animation: Animation) {
                    runOnUiThread {
                        threadLoader?.visibility = View.GONE
                        threadLoader?.elevation = 0.0f
                        reloadAmoled()
                    }
                }

                override fun onAnimationRepeat(animation: Animation) { /* UNUSED */ }
            })
        }, 50)
    }

    private fun positionInitialTranscript() {
        val hasTarget = intent.hasExtra(SearchTargetResolver.EXTRA_MESSAGE_ID) ||
            intent.hasExtra(SearchTargetResolver.EXTRA_LEGACY_ORDINAL)
        if (!hasTarget) {
            chat?.scrollToTranscriptEnd()
            return
        }
        val ordinal = if (intent.hasExtra(SearchTargetResolver.EXTRA_LEGACY_ORDINAL)) {
            intent.getIntExtra(SearchTargetResolver.EXTRA_LEGACY_ORDINAL, -1).takeIf { it >= 0 }
        } else null
        val target = SearchTargetResolver.resolve(
            messages = messages,
            messageId = intent.getStringExtra(SearchTargetResolver.EXTRA_MESSAGE_ID),
            legacyOrdinal = ordinal,
            legacyRole = intent.getStringExtra(SearchTargetResolver.EXTRA_LEGACY_ROLE),
            fingerprint = intent.getStringExtra(SearchTargetResolver.EXTRA_FINGERPRINT)
        )
        if (target == null) {
            chat?.scrollToTranscriptEnd()
            return
        }
        chat?.releaseResizeAnchor()
        chat?.positionInitialTarget(target)
        adapter?.emphasizeSearchTarget(target)
    }

    private fun dpToPx(dp: Int): Int {
        return (dp * resources?.displayMetrics?.density!!).toInt()
    }

    private fun getAmoledAccentDrawable(drawable: Drawable, context: Context) : Drawable {
        DrawableCompat.setTint(DrawableCompat.wrap(drawable), getAmoledSurfaceColor(context))
        return drawable
    }

    private fun getAmoledSurfaceColor(context: Context) : Int {
        return ResourcesCompat.getColor(context.resources, R.color.amoled_accent_100, null)
    }

    /**
     * Gallery image picker landing point. Hands the URI off to
     * [ImageImporter] which handles JPEG/PNG/HEIC conversion, EXIF
     * orientation, downsampling to the 2048 longest-edge cap and the copy
     * into this chat's own images directory. Failure surfaces through the
     * approved image-attach dialogs, never as a preview above the chat.
     */
    private val imageIntentLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode != RESULT_OK) return@registerForActivityResult
        val uris = org.teslasoft.assistant.ui.chat.PickedFiles.uris(result.data)
        if (uris.isNotEmpty()) importPendingImages(uris, displayNameOverride = null)
    }

    // ==== Image includes ====================================================
    // Camera and Image both flow through here so the pending Includes strip
    // is the ONE surface that ever holds an attached picture. The image bytes
    // live under the chat's private images dir; the ChatInclude carries just
    // the hash reference plus dimensions and mime for the model estimate.

    /** Turns a picked-or-captured image URI into a pending image include, or
     *  raises the approved failure dialog when the file cannot be prepared.
     *  The old preview above the chat is gone; a failure never shows a
     *  half-attached row.
     *
     *  Duplicate-source protection mirrors documents: the same picked source
     *  cannot be attached twice to one pending message, and a second tap while
     *  the first import is still running is ignored. The import scope is
     *  tracked so that if the screen goes away between the file write and the
     *  include being persisted, the freshly written bytes are deleted instead
     *  of orphaned. */
    private fun importPendingImage(uri: Uri, displayNameOverride: String?) =
        importPendingImages(listOf(uri), displayNameOverride)

    /** Several picked images attach one after another, in the order picked. */
    private fun importPendingImages(uris: List<Uri>, displayNameOverride: String?) {
        val scope = CoroutineScope(Dispatchers.Main)
        imageImportScopes.add(scope)
        scope.launch {
            for (uri in uris) {
                if (isFinishing || isDestroyed) break
                importOnePendingImage(uri, displayNameOverride)
            }
            imageImportScopes.remove(scope)
        }
    }

    private suspend fun importOnePendingImage(uri: Uri, displayNameOverride: String?) {
        val fingerprint = ImageImporter.sourceFingerprint(uri.toString())
        if (pendingIncludes.any { it.sourceFingerprint == fingerprint } ||
            !pendingImageImports.add(fingerprint)
        ) {
            showImageAlreadyAttached()
            return
        }
        run {
            val result = withContext(Dispatchers.IO) {
                try {
                    ImageImporter.import(
                        this@ChatActivity, uri, chatId, displayNameOverride
                    )
                } catch (_: Exception) {
                    ImageImporter.Result.Unknown(displayNameOverride ?: "image")
                }
            }
            pendingImageImports.remove(fingerprint)
            if (isFinishing || isDestroyed) {
                // The screen is gone before the include could be persisted:
                // drop the bytes we just wrote so they never orphan.
                if (result is ImageImporter.Result.Success) {
                    withContext(Dispatchers.IO) {
                        ImageImporter.deleteOrphanFile(result.onDiskFile)
                    }
                }
                return@run
            }

            when (result) {
                is ImageImporter.Result.Success -> {
                    pendingIncludes.add(result.include)
                    savePendingIncludes()
                    refreshIncludeStrip()
                }
                is ImageImporter.Result.Unsupported ->
                    showImageAttachDialog(
                        R.string.image_attach_unsupported_title,
                        R.string.image_attach_unsupported_body
                    )
                is ImageImporter.Result.HeicConversionFailed ->
                    showImageAttachDialog(
                        R.string.image_attach_conversion_failed_title,
                        R.string.image_attach_conversion_failed_body
                    )
                is ImageImporter.Result.ReadFailed ->
                    showImageAttachDialog(
                        R.string.image_attach_read_failed_title,
                        R.string.image_attach_read_failed_body
                    )
                is ImageImporter.Result.TooLarge ->
                    showImageAttachDialog(
                        R.string.image_attach_too_large_title,
                        R.string.image_attach_too_large_body
                    )
                is ImageImporter.Result.Unknown ->
                    showImageAttachDialog(
                        R.string.image_attach_read_failed_title,
                        R.string.image_attach_read_failed_body
                    )
            }
        }
    }

    private fun showImageAttachDialog(titleRes: Int, bodyRes: Int) {
        MaterialAlertDialogBuilder(this, R.style.App_MaterialAlertDialog)
            .setTitle(titleRes)
            .setMessage(bodyRes)
            .setPositiveButton(R.string.okay, null)
            .show()
    }

    /** Camera captures name themselves after the chat plus a timestamp so a
     *  transcript's summary rows stay readable ("Trip planning 07-27-26
     *  14-32.jpg") instead of showing the always-`tmp.jpg` placeholder. */
    private fun cameraCaptureDisplayName(): String {
        val safeName = (chatName.ifBlank { "Untitled" })
            .replace(Regex("[/\\\\:*?\"<>|]"), " ")
            .trim()
            .ifBlank { "Untitled" }
        val stamp = java.text.SimpleDateFormat(
            "MM-dd-yy HH-mm", java.util.Locale.getDefault()
        ).format(java.util.Date())
        return "$safeName $stamp.jpg"
    }

    // ==== Document includes ================================================
    // See document-includes-plan.md for the current design. The short
    // version: an attached document is extracted to text on THIS device and
    // rides inside the user message it was attached to, so it works
    // identically on every OpenAI-compatible endpoint (GLM, DeepSeek,
    // OpenRouter) with no provider-specific upload anywhere, and it sits at a
    // fixed point in history that the provider's prefix cache can cover on
    // every later turn.

    private fun initIncludeStrip() {
        val strip = includeStrip ?: return
        val collapsed = findViewById<View>(R.id.include_collapsed_row) ?: return
        val scroll = findViewById<ScrollView>(R.id.include_list_scroll) ?: return
        val list = findViewById<LinearLayout>(R.id.include_list) ?: return

        includeStripController = IncludeStripController(
            this, strip, collapsed, scroll, list,
            object : IncludeStripController.Callbacks {
                override fun onRemoveInclude(include: ChatInclude) = removeInclude(include)
            }
        )
        refreshIncludeStrip()
    }

    internal fun refreshIncludeStrip() {
        // Sent documents belong to the transcript row under the user name.
        // The composer only shows attachments waiting for the next Send.
        includeStripController?.bind(pendingIncludes)
        scheduleComposerHeightUpdate()
    }

    /** The composer paperclip is visible only while sent Includes remain in
     * history. Pending unsent Includes intentionally do not activate it. */
    private fun persistentIncludeIds(): List<String> =
        PersistentIncludeContext
            .allSent(messages, INCLUDES_KEY)
            .map { it.id }

    /** Resolve the requested ids from their original user-message records.
     * This is read-only; the popup never becomes an Include owner. */
    private fun resolvePersistentIncludes(ids: Set<String>): List<ChatInclude> {
        if (ids.isEmpty()) return emptyList()
        val result = ArrayList<ChatInclude>()
        val seen = HashSet<String>()
        for (message in messages) {
            if (message["isBot"] == true) continue
            for (include in includesOf(message)) {
                if (include.id in ids && seen.add(include.id)) result.add(include)
            }
        }
        return result
    }

    internal fun refreshPersistentIncludeControls() {
        val button = btnPersistentIncludes ?: return
        // The composer control exists to manage sent attachments. Once every
        // one of them has been removed there is nothing left for it to manage —
        // only the sentence or two each left behind, which the transcript's own
        // bookmark opens — so this control goes away rather than changing icon.
        val sent = PersistentIncludeContext.allSent(messages, INCLUDES_KEY)
        val visible = sent.any { it.form != IncludeForm.ARTIFACT }
        button.visibility = if (visible) View.VISIBLE else View.GONE
        button.isEnabled = visible
        // Chat Settings > Highlight Icon for Full Size Attachments: the
        // activated state draws the shared highlight ring while anything sent
        // is still full size, so it is not forgotten and kept costing tokens.
        button.isActivated = visible &&
            preferences?.getHighlightFullSizeAttachments() == true &&
            PersistentIncludeContext.hasFullSize(messages, INCLUDES_KEY)
    }

    /**
     * Notes where the conversation is sitting, measured from the composer's
     * top edge, while the chat viewport is still its old size.
     *
     * Called from the two things that resize that viewport: the composer
     * promoting, collapsing or expanding, and the keyboard arriving or
     * leaving. Both report before they change anything, which is the only
     * moment the pre-resize geometry can still be read.
     */
    private fun captureTranscriptAnchor(reason: String = "composer mode change") {
        if (!imeClosingForSend) chat?.captureResizeAnchor(reason)
        else {
            ResizeTrace.resize("activity: capture[$reason] skipped, imeClosingForSend")
            ResizeTrace.sendClosingKeyboard()
        }
    }

    /**
     * Expanded mode uses the existing keyboard_input/ChatImeInsetLayout
     * container. Its height is measured from the current chat viewport rather
     * than by installing another keyboard or inset listener.
     */
    private fun setComposerContainerExpanded(expanded: Boolean) {
        val surface = composerSurface ?: return
        val params = surface.layoutParams ?: return
        if (!expanded) {
            if (params.height != ViewGroup.LayoutParams.WRAP_CONTENT) {
                params.height = ViewGroup.LayoutParams.WRAP_CONTENT
                surface.layoutParams = params
            }
            return
        }
        scheduleComposerHeightUpdate()
    }

    private fun scheduleComposerHeightUpdate() {
        if (composerSurface?.isExpanded() != true || composerResizePosted) return
        composerResizePosted = true
        composerSurface?.post {
            composerResizePosted = false
            updateExpandedComposerHeight()
        }
    }

    private fun updateExpandedComposerHeight() {
        val surface = composerSurface ?: return
        val chatView = chat ?: return
        val rootView = root ?: return
        val keyboard = keyboardInput ?: return
        if (!surface.isExpanded() || rootView.height <= 0) return

        val surfaceParams = surface.layoutParams ?: return
        val bottomMargin = (surfaceParams as? ViewGroup.MarginLayoutParams)?.bottomMargin ?: 0
        val pendingStrip = includeStrip
        val pendingHeight = if (pendingStrip?.visibility == View.VISIBLE) {
            val pendingMargins = pendingStrip.layoutParams as? ViewGroup.MarginLayoutParams
            pendingStrip.height + (pendingMargins?.bottomMargin ?: 0)
        } else {
            0
        }
        val topBound = maxOf(chatView.top, actionBar?.bottom ?: 0)
        val targetHeight = rootView.height - topBound - keyboard.paddingBottom -
            bottomMargin - pendingHeight - memoryAttachments.occupiedHeight()
        if (targetHeight <= 0 || surfaceParams.height == targetHeight) return

        surfaceParams.height = targetHeight
        surface.layoutParams = surfaceParams
    }

    private fun includesOf(message: HashMap<String, Any>): List<ChatInclude> = this.session.includesOf(message = message)

    private fun savePendingIncludes(synchronous: Boolean = false): Boolean = this.session.savePendingIncludes(synchronous = synchronous)

    private fun loadPendingIncludes() { this.session.loadPendingIncludes() }

    /**
     * Replaces one include wherever it lives — still pending, or already
     * carried by a sent message — and re-renders everything that depends on
     * it. Changing an include changes what the model sees for that turn, so
     * the model projection is rebuilt too; leaving the old projection in place
     * would keep sending a document the user just removed.
     */
    private fun updateInclude(updated: ChatInclude) {
        var changed = false

        val pendingIndex = pendingIncludes.indexOfFirst { it.id == updated.id }
        if (pendingIndex >= 0) {
            pendingIncludes[pendingIndex] = updated
            savePendingIncludes(synchronous = true)
            changed = true
        }

        for (message in messages) {
            val existing = includesOf(message)
            if (existing.none { it.id == updated.id }) continue
            val merged = existing.map { if (it.id == updated.id) updated else it }
            message[INCLUDES_KEY] = ChatInclude.listToJson(merged)
            changed = true
        }

        if (!changed) return
        saveSettings()
        refreshAfterIncludeChange()
    }

    /**
     * Pending PDFs commit here. For a sent PDF, true also covers an ordered
     * retry. The session gates byte release on the committed transition.
     */
    private fun commitPdfIncludeUpdate(updated: ChatInclude): Boolean {
        val pendingIndex = pendingIncludes.indexOfFirst { it.id == updated.id }
        if (pendingIndex >= 0) {
            val previous = pendingIncludes[pendingIndex]
            pendingIncludes[pendingIndex] = updated
            if (!savePendingIncludes(synchronous = true)) {
                pendingIncludes[pendingIndex] = previous
                return false
            }
            refreshAfterIncludeChange()
            return true
        }

        if (!session.commitSentPdfUpdate(updated)) return false
        refreshAfterIncludeChange()
        return true
    }

    private fun refreshAfterIncludeChange() {
        rebuildModelProjection()
        refreshIncludeStrip()
        refreshPersistentIncludeControls()
        adapter?.notifyDataSetChanged()
    }

    private fun rebuildModelProjection() { this.session.rebuildModelProjection() }

    private fun openDocumentPicker() {
        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            // CATEGORY_OPENABLE is deliberately NOT set. It restricts the
            // picker to files that can be opened byte-for-byte, which hides
            // Google Docs and Sheets entirely — those have no bytes of their
            // own and are converted on request instead. Anything that turns
            // up as a result and cannot be converted is refused by the
            // importer with a specific reason.
            //
            // "*/*" with an EXTRA_MIME_TYPES filter, because some providers
            // hand back documents typed as octet-stream and a strict type
            // filter would make real .md/.csv files unpickable.
            type = "*/*"
            putExtra(Intent.EXTRA_MIME_TYPES, DocumentImporter.PICKER_MIME_TYPES)
            putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true)
        }
        documentIntentLauncher.launch(intent)
    }

    private val documentIntentLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode != RESULT_OK) return@registerForActivityResult
        val uris = org.teslasoft.assistant.ui.chat.PickedFiles.uris(result.data)
        if (uris.isEmpty()) return@registerForActivityResult
        // Several picked documents attach one after another, in the order picked.
        CoroutineScope(Dispatchers.Main).launch {
            for (uri in uris) {
                if (isFinishing || isDestroyed) break
                val fingerprint = DocumentImporter.sourceFingerprint(uri.toString())
                if (pendingIncludes.any { it.sourceFingerprint == fingerprint } ||
                    !pendingDocumentImports.add(fingerprint)
                ) {
                    showDocumentAlreadyAttached()
                    continue
                }
                importDocument(uri, fingerprint)
            }
        }
    }

    /**
     * Reads the picked file off the main thread (a large document is real I/O)
     * and either attaches it or explains why it could not be. A failure is
     * always stated — never a silently ignored tap.
     */
    private suspend fun importDocument(uri: Uri, sourceFingerprint: String) {
        run {
            if (PdfImporter.isPdfSelection(this@ChatActivity, uri)) {
                val pdfResult = withContext(Dispatchers.IO) {
                    PdfImporter.import(this@ChatActivity, uri, chatId)
                }
                pendingDocumentImports.remove(sourceFingerprint)
                if (isFinishing || isDestroyed) {
                    if (pdfResult is PdfImporter.Result.Success) {
                        // The target is content-addressed and may already be
                        // owned by another include or an in-flight request.
                        // Use the normal reference/protection path instead of
                        // treating every successful import as a new orphan.
                        maybeDeletePdfBytes(pdfResult.include)
                    }
                    return@run
                }
                when (pdfResult) {
                    is PdfImporter.Result.Success -> {
                        pendingIncludes.add(pdfResult.include)
                        savePendingIncludes()
                        refreshIncludeStrip()
                    }
                    is PdfImporter.Result.PasswordProtected ->
                        showIncludeProblem(R.string.include_error_password_protected, pdfResult.fileName)
                    is PdfImporter.Result.Corrupt ->
                        showIncludeProblem(R.string.include_error_corrupted, pdfResult.fileName)
                    is PdfImporter.Result.Empty ->
                        showIncludeProblem(R.string.include_error_empty, pdfResult.fileName)
                    is PdfImporter.Result.NotPdf ->
                        showIncludeProblem(R.string.include_error_content_mismatch, pdfResult.fileName)
                    is PdfImporter.Result.TooLarge ->
                        showIncludeCapacityProblem(R.string.document_attach_failed_title, R.string.pdf_attach_too_large_body)
                    is PdfImporter.Result.Unavailable ->
                        showIncludeProblem(R.string.include_error_source_unavailable, pdfResult.fileName)
                    is PdfImporter.Result.PermissionDenied ->
                        showIncludeProblem(R.string.include_error_permission_denied, pdfResult.fileName)
                    is PdfImporter.Result.FileGone ->
                        showIncludeProblem(R.string.include_error_file_gone, pdfResult.fileName)
                    is PdfImporter.Result.InterruptedRead ->
                        showIncludeCapacityProblem(
                            R.string.document_attach_failed_title,
                            R.string.document_attach_interrupted_body
                        )
                    is PdfImporter.Result.StorageLimit ->
                        showIncludeCapacityProblem(
                            R.string.document_storage_failed_title,
                            R.string.document_attach_storage_body
                        )
                    is PdfImporter.Result.Unreadable ->
                        showIncludeProblem(R.string.include_error_unknown, pdfResult.fileName)
                }
                return@run
            }
            val result = withContext(Dispatchers.IO) {
                try {
                    DocumentImporter.import(this@ChatActivity, uri)
                } catch (_: Exception) {
                    DocumentImporter.Result.Unknown("document")
                }
            }
            pendingDocumentImports.remove(sourceFingerprint)
            if (isFinishing || isDestroyed) return@run

            when (result) {
                is DocumentImporter.Result.Success -> {
                    pendingIncludes.add(result.include)
                    savePendingIncludes()
                    refreshIncludeStrip()
                }
                is DocumentImporter.Result.Unsupported ->
                    showIncludeProblem(R.string.include_error_unsupported, result.fileName)
                is DocumentImporter.Result.PermissionDenied ->
                    showIncludeProblem(R.string.include_error_permission_denied, result.fileName)
                is DocumentImporter.Result.SourceUnavailable ->
                    showIncludeProblem(R.string.include_error_source_unavailable, result.fileName)
                is DocumentImporter.Result.FileGone ->
                    showIncludeProblem(R.string.include_error_file_gone, result.fileName)
                is DocumentImporter.Result.InterruptedRead ->
                    showIncludeCapacityProblem(
                        R.string.document_attach_failed_title,
                        R.string.document_attach_interrupted_body
                    )
                is DocumentImporter.Result.PasswordProtected ->
                    showIncludeProblem(R.string.include_error_password_protected, result.fileName)
                is DocumentImporter.Result.ContentMismatch ->
                    showIncludeProblem(R.string.include_error_content_mismatch, result.fileName)
                is DocumentImporter.Result.Corrupted ->
                    showIncludeProblem(R.string.include_error_corrupted, result.fileName)
                is DocumentImporter.Result.Empty ->
                    showIncludeProblem(R.string.include_error_empty, result.fileName)
                is DocumentImporter.Result.ExportUnavailable ->
                    showIncludeProblem(R.string.include_error_export_unavailable, result.fileName)
                is DocumentImporter.Result.ExportFailed ->
                    showIncludeCapacityProblem(
                        R.string.document_export_failed_title,
                        R.string.document_export_incomplete_body
                    )
                is DocumentImporter.Result.DeviceMemoryLimit ->
                    showIncludeCapacityProblem(
                        R.string.document_attach_failed_title,
                        R.string.document_attach_memory_body
                    )
                is DocumentImporter.Result.ArchiveExpansionLimit ->
                    showIncludeCapacityProblem(
                        R.string.document_attach_failed_title,
                        R.string.document_attach_expansion_body
                    )
                is DocumentImporter.Result.StorageLimit ->
                    showIncludeCapacityProblem(
                        R.string.document_storage_failed_title,
                        R.string.document_attach_storage_body
                    )
                is DocumentImporter.Result.Unknown ->
                    showIncludeProblem(R.string.include_error_unknown, result.fileName)
            }
        }
    }

    /** A dialog, never a toast (house rule) — the user must be able to read
     *  why their file did not attach at their own pace. */
    private fun showIncludeProblem(messageRes: Int, fileName: String) {
        MaterialAlertDialogBuilder(this, R.style.App_MaterialAlertDialog)
            .setTitle(fileName)
            .setMessage(messageRes)
            .setPositiveButton(R.string.btn_close, null)
            .show()
    }

    private fun showIncludeCapacityProblem(titleRes: Int, messageRes: Int) {
        MaterialAlertDialogBuilder(this, R.style.App_MaterialAlertDialog)
            .setTitle(titleRes)
            .setMessage(messageRes)
            .setPositiveButton(R.string.okay, null)
            .show()
    }

    private fun showDocumentAlreadyAttached() {
        showAlreadyAttached(R.string.include_error_duplicate)
    }

    private fun showImageAlreadyAttached() {
        showAlreadyAttached(R.string.include_error_duplicate_image)
    }

    private fun showAlreadyAttached(titleRes: Int) {
        MaterialAlertDialogBuilder(this, R.style.App_MaterialAlertDialog)
            .setTitle(titleRes)
            .setPositiveButton(R.string.okay, null)
            .show()
    }

    /**
     * Remove drops an include to its ARTIFACT form — a tiny bookmark —
     * rather than erasing it. Deleting outright would leave the conversation
     * full of replies about something the model can no longer see, which is
     * how a model starts inventing what the document said.
     *
     * The bookmark is written by the chat's own model; if that cannot be
     * reached the file-name fallback stands in immediately. Removal must never
     * block or fail on a network problem, and the line stays editable either
     * way.
     */
    private fun removeInclude(include: ChatInclude) {
        requestIncludeRemoval(include.id)
    }

    private fun requestIncludeRemoval(includeId: String, onRemoved: (() -> Unit)? = null) {
        val include = findIncludeById(includeId) ?: return
        if (include.form == IncludeForm.ARTIFACT) return
        val originalChat = chatId
        val actions = layoutInflater.inflate(R.layout.dialog_two_actions_cancel_first, null)
        val dialog = MaterialAlertDialogBuilder(this, R.style.App_MaterialAlertDialog)
            .setTitle(getString(R.string.include_remove_title, include.fileName))
            .setMessage(if (include.kind.isImage()) R.string.include_remove_image_body else R.string.include_remove_document_body)
            .setView(actions)
            .create()
        actions.findViewById<com.google.android.material.button.MaterialButton>(R.id.btn_dialog_destructive_action).apply {
            setText(R.string.btn_cancel)
            setOnClickListener { dialog.dismiss() }
        }
        actions.findViewById<com.google.android.material.button.MaterialButton>(R.id.btn_dialog_primary_action).apply {
            setText(R.string.btn_ok)
            setOnClickListener {
                dialog.dismiss()
                val current = findIncludeById(includeId) ?: return@setOnClickListener
                if (chatId != originalChat || current != include || current.form == IncludeForm.ARTIFACT) return@setOnClickListener
                removeConfirmedInclude(current)
                onRemoved?.invoke()
            }
        }
        dialog.show()
    }

    internal fun removePdfAfterCancelledConversion(includeId: String) {
        val include = findIncludeById(includeId) ?: return
        if (include.kind != IncludeKind.PDF || !include.hasLivePdfBytes()) return
        removeConfirmedInclude(include, createReminder = false)
    }

    private fun removeConfirmedInclude(include: ChatInclude, createReminder: Boolean = true) {
        val pendingIndex = pendingIncludes.indexOfFirst { it.id == include.id }
        if (pendingIndex >= 0) {
            // It was never sent, so detaching it must leave no model-facing
            // history or artifact claiming that the user shared it.
            val removed = pendingIncludes.removeAt(pendingIndex)
            // Persist the removal BEFORE touching bytes, so a crash mid-delete
            // never leaves a saved include pointing at bytes that are gone.
            if (!savePendingIncludes(synchronous = true)) {
                pendingIncludes.add(pendingIndex, removed)
                Toast.makeText(this, R.string.label_sorry_action_failed, Toast.LENGTH_LONG).show()
                return
            }
            refreshIncludeStrip()
            if (removed.kind.isImage()) maybeDeleteImageBytes(removed)
            if (removed.kind == IncludeKind.PDF) maybeDeletePdfBytes(removed)
            return
        }

        val fallback = IncludeTextPolicy.fallbackArtifactLine(include.fileName)

        if (include.kind.isImage()) {
            updateInclude(
                include.copy(
                    form = IncludeForm.ARTIFACT,
                    artifactLine = fallback,
                    notice = IncludeNotice.None
                ).withoutImageBytes()
            )
            artifactJobs.remove(include.id)?.cancel()
            val imageInclude = include
            val job = CoroutineScope(Dispatchers.Main).launch {
                val written = requestImageArtifactLine(imageInclude)
                maybeDeleteImageBytes(imageInclude)
                if (isFinishing || isDestroyed || written == null) return@launch
                val latest = findIncludeById(imageInclude.id) ?: return@launch
                if (latest.form == IncludeForm.ARTIFACT && latest.artifactLine == fallback) {
                    updateInclude(latest.copy(artifactLine = written))
                }
            }
            artifactJobs[include.id] = job
            job.invokeOnCompletion {
                if (artifactJobs[include.id] === job) artifactJobs.remove(include.id)
            }
            return
        }

        if (include.kind == IncludeKind.PDF) {
            // Sent removal is local and immediate. A provider failure can never
            // resurrect the original PDF or block the bookmark transition.
            if (!commitPdfIncludeUpdate(PdfIncludeLifecycle.removePreviouslySent(include, fallback))) {
                Toast.makeText(this, R.string.label_sorry_action_failed, Toast.LENGTH_LONG).show()
                return
            }
            // Like other documents, the model-written reminder replaces the
            // fallback when/if it arrives. A FULL PDF has no stored text, so
            // its bytes are released only after the reminder has read them.
            artifactJobs.remove(include.id)?.cancel()
            if (!createReminder) {
                maybeDeletePdfBytes(include)
                return
            }
            val pdfInclude = include
            val job = CoroutineScope(Dispatchers.Main).launch {
                val written = try {
                    requestPdfArtifactLine(pdfInclude)
                } finally {
                    maybeDeletePdfBytes(pdfInclude)
                }
                if (isFinishing || isDestroyed || written == null) return@launch
                val latest = findIncludeById(pdfInclude.id) ?: return@launch
                if (latest.form == IncludeForm.ARTIFACT && latest.artifactLine == fallback) {
                    updateInclude(latest.copy(artifactLine = written))
                }
            }
            artifactJobs[include.id] = job
            job.invokeOnCompletion {
                if (artifactJobs[include.id] === job) artifactJobs.remove(include.id)
            }
            return
        }

        // Show the cheap form at once so the transcript responds to the tap;
        // the model-written reminder replaces the fallback when/if it arrives.
        val originalChat = chatId
        val reminder = include.reminder(fallback)
        updateInclude(reminder)

        artifactJobs.remove(include.id)?.cancel()
        val job = CoroutineScope(Dispatchers.Main).launch {
            val written = requestArtifactLine(include)
            if (chatId != originalChat || findIncludeById(include.id) != reminder) return@launch
            if (isFinishing || isDestroyed || written == null) return@launch
            val latest = findIncludeById(include.id) ?: return@launch
            // Only replace the placeholder — never overwrite text the user
            // has since edited by hand.
            if (latest.form == IncludeForm.ARTIFACT && latest.artifactLine == fallback) {
                updateInclude(latest.copy(artifactLine = written))
            }
        }
        artifactJobs[include.id] = job
        job.invokeOnCompletion {
            if (artifactJobs[include.id] === job) artifactJobs.remove(include.id)
        }
    }

    private fun maybeDeleteImageBytes(include: ChatInclude) { this.session.maybeDeleteImageBytes(include = include) }

    private fun protectRequestImagePayloads(messages: List<CanonicalConversationMessage>) { this.session.protectRequestImagePayloads(messages = messages) }

    private fun releaseRequestImagePayloads() { this.session.releaseRequestImagePayloads() }

    private fun imageBytesStillReferenced(hash: String, excludingId: String): Boolean = this.session.imageBytesStillReferenced(hash = hash, excludingId = excludingId)

    private fun maybeDeletePdfBytes(include: ChatInclude) { this.session.maybeDeletePdfBytes(include = include) }

    private fun pdfBytesStillReferenced(hash: String, excludingId: String): Boolean = this.session.pdfBytesStillReferenced(hash = hash, excludingId = excludingId)

    private fun reconcileChatPdfs() {
        val retained = org.teslasoft.assistant.conversation.responsegroups.ResponseGroupAttachments.retainedHashes(messages, "pdf") ?: return
        val referenced = buildSet {
            addAll(retained)
            pendingIncludes.filter { it.hasLivePdfBytes() }.mapNotNullTo(this) { it.pdfFileHash }
            messages.flatMap(::includesOf).filter { it.hasLivePdfBytes() }
                .mapNotNullTo(this) { it.pdfFileHash }
        }
        val cid = chatId
        CoroutineScope(Dispatchers.IO).launch {
            PdfAttachmentStore.reconcileChatPdfs(this@ChatActivity, cid, referenced)
        }
    }

    /**
     * One-shot sweep on chat load: delete any file in this chat's image
     * directory that no live FULL image include references. Covers an import
     * that wrote its file but never persisted its include (the screen died in
     * the gap) and any bytes a prior rename move could not carry over.
     */
    private fun reconcileChatImages() {
        val retained = org.teslasoft.assistant.conversation.responsegroups.ResponseGroupAttachments.retainedHashes(messages, "image") ?: return
        val referenced = HashSet<String>(retained)
        for (include in pendingIncludes) {
            if (include.hasLiveImageBytes()) include.imageFileHash?.let(referenced::add)
        }
        for (message in messages) {
            for (include in includesOf(message)) {
                if (include.hasLiveImageBytes()) include.imageFileHash?.let(referenced::add)
            }
        }
        val chat = chatId
        CoroutineScope(Dispatchers.IO).launch {
            try {
                ImageImporter.reconcileChatImages(this@ChatActivity, chat, referenced)
            } catch (_: Exception) { /* best-effort cleanup */ }
        }
    }

    private fun findIncludeById(id: String): ChatInclude? {
        pendingIncludes.firstOrNull { it.id == id }?.let { return it }
        for (message in messages) {
            includesOf(message).firstOrNull { it.id == id }?.let { return it }
        }
        return null
    }

    private suspend fun requestArtifactLine(include: ChatInclude, sourceText: String = include.modelText()): String? = this.session.requestArtifactLine(include = include, sourceText = sourceText)

    private suspend fun requestPdfArtifactLine(include: ChatInclude): String? = this.session.requestPdfArtifactLine(include = include)

    private suspend fun requestImageArtifactLine(include: ChatInclude): String? = this.session.requestImageArtifactLine(include = include)

    private fun editInclude(include: ChatInclude) {
        val text = when (include.form) {
            IncludeForm.ARTIFACT -> include.modelText()
            IncludeForm.CONDENSED -> include.condensedText ?: include.fullText
            IncludeForm.FULL -> include.fullText
        }
        IncludeEditDialog.show(this, include.fileName, text) { edited ->
            val latest = findIncludeById(include.id) ?: return@show
            updateInclude(
                when (latest.form) {
                    IncludeForm.ARTIFACT -> latest.copy(artifactLine = edited)
                    else -> latest.withCondensedText(edited)
                }
            )
        }
    }

    private fun ChatInclude.withCondensedText(text: String): ChatInclude {
        return copy(
            form = IncludeForm.CONDENSED,
            condensedText = text
        )
    }

    /** Condense automatically replaces the model-facing full text with Cliff Notes. */
    private fun condenseInclude(include: ChatInclude) {
        val latest = findIncludeById(include.id) ?: return
        if (latest.form != IncludeForm.FULL) return
        if (latest.kind.isImage()) {
            reduceInclude(latest)
            return
        }
        if (condenseJob?.isActive == true) return

        if (preferences?.getNeverShowCondenseHint() == true) {
            startCondensing(latest)
        } else {
            showCondenseHint(latest)
        }
    }

    private fun showCondenseHint(include: ChatInclude) {
        val view = layoutInflater.inflate(R.layout.dialog_include_condense_hint, null)
        val condense = view.findViewById<MaterialButton>(R.id.btn_dialog_primary_action)
        val cancel = view.findViewById<MaterialButton>(R.id.btn_dialog_destructive_action)
        val neverShow = view.findViewById<MaterialCheckBox>(R.id.include_condense_never_show)
        condense?.setText(R.string.include_action_condense)
        cancel?.setText(R.string.include_edit_cancel)

        val dialog = MaterialAlertDialogBuilder(this, R.style.App_MaterialAlertDialog)
            .setTitle(R.string.include_condense_title)
            .setView(view)
            .setCancelable(true)
            .create()

        neverShow?.setOnCheckedChangeListener { _, checked ->
            preferences?.setNeverShowCondenseHint(checked)
        }
        cancel?.setOnClickListener { dialog.dismiss() }
        condense?.setOnClickListener {
            dialog.dismiss()
            val latest = findIncludeById(include.id) ?: return@setOnClickListener
            if (latest.form == IncludeForm.FULL) startCondensing(latest)
        }
        dialog.show()
    }

    private fun startCondensing(include: ChatInclude) {
        if (condenseJob?.isActive == true) return

        val view = layoutInflater.inflate(R.layout.dialog_include_condense_progress, null)
        val spinner = view.findViewById<CircularProgressIndicator>(R.id.include_condense_progress)
        val status = view.findViewById<TextView>(R.id.include_condense_status)
        val okay = view.findViewById<MaterialButton>(R.id.btn_dialog_action)
        okay?.setText(R.string.okay)
        okay?.visibility = View.GONE

        val dialog = MaterialAlertDialogBuilder(this, R.style.App_MaterialAlertDialog)
            .setTitle(include.fileName)
            .setView(view)
            .setCancelable(false)
            .create()
        condenseDialog = dialog
        okay?.setOnClickListener {
            dialog.dismiss()
            if (condenseDialog === dialog) condenseDialog = null
        }
        dialog.show()

        val sourceText = include.fullText
        condenseJob = CoroutineScope(Dispatchers.Main).launch {
            val result = requestCondensedText(include)
            if (isFinishing || isDestroyed || condenseDialog !== dialog) return@launch

            val condensed = result.getOrNull()?.trim().orEmpty()
            val sourceTokens = IncludeTextPolicy.estimateTokens(sourceText)
            val condensedTokens = IncludeTextPolicy.estimateTokens(condensed)
            val latest = findIncludeById(include.id)
            val stillCurrent = latest?.form == IncludeForm.FULL &&
                    latest.fullText == sourceText

            var failureDetail: String? = null
            val completionMessage = when {
                result.isFailure -> {
                    result.exceptionOrNull()?.let { error ->
                        failureDetail = logIncludeSummaryFailure(error, include, "document condense")
                    }
                    getString(R.string.include_condense_failed)
                }
                condensed.isBlank() || (include.kind != IncludeKind.PDF && condensedTokens >= sourceTokens) ->
                    getString(R.string.include_condense_not_shorter)
                !stillCurrent ->
                    getString(R.string.include_condense_failed)
                else -> {
                    if (include.kind == IncludeKind.PDF) {
                        val committed = commitPdfIncludeUpdate(
                            PdfIncludeLifecycle.afterCondenseAttempt(latest!!, condensed)
                        )
                        if (!committed) {
                            getString(R.string.include_condense_failed)
                        } else {
                            maybeDeletePdfBytes(include)
                            getString(R.string.include_condense_complete)
                        }
                    } else {
                        updateInclude(latest!!.withCondensedText(condensed))
                        getString(R.string.include_condense_complete)
                    }
                }
            }

            spinner?.visibility = View.GONE
            status?.text = completionMessage
            failureDetail?.let { detailText ->
                view.findViewById<TextView>(R.id.include_failure_detail)?.apply {
                    text = detailText
                    visibility = View.VISIBLE
                }
            }
            okay?.visibility = View.VISIBLE
            condenseJob = null
        }
    }

    /**
     * Where a failed document or image summary is recorded (owner ruling,
     * Oct 12 2026). A provider failure goes to the Provider Failure Log, in
     * the same shape as a chat failure, with the function named after what was
     * being summarized ("Summarize JPEG"). Any other failure is an app-side
     * problem and goes to the Error Log as before.
     *
     * Returns the text shown at the bottom of the result pop-up: the same
     * explanation and provider details a failed chat reply shows, then which
     * log holds the message.
     */
    private fun logIncludeSummaryFailure(error: Throwable, include: ChatInclude, trigger: String): String {
        val classified = GenerationErrorClassifier.classify(error)
        val notReported = getString(R.string.provider_value_not_reported)
        val apiProviderName = apiEndpointObject?.label?.trim()?.ifBlank { null }
            ?: apiEndpointObject?.host?.trim()?.ifBlank { null } ?: notReported
        val modelName = model.trim().ifBlank { null }
            ?: preferences?.getModel()?.trim()?.ifBlank { null } ?: notReported
        // Name the type the user recognizes: the file's own extension (a JSON
        // file read as text is still "JSON"), else the stored kind.
        val fileType = include.fileName.substringAfterLast('.', "").trim()
            .ifBlank { include.kind.key }
            .uppercase(java.util.Locale.ROOT)
        val functionLabel = getString(R.string.provider_function_summarize_file, fileType)
        val detail = (classified.providerLimitMessage(this, forErrorLog = true)
            ?: classified.chatMessage(this, forErrorLog = true)) + "\n" +
            classified.providerDetailBlock(
                this, error.message, apiProviderName, notReported, modelName, functionLabel
            )

        if (!classified.reachedServer()) {
            logGenerationError(classified, error, trigger)
            return detail + "\n\n" + getString(R.string.include_failure_in_error_log)
        }
        if (preferences?.getLogChatFailures() != true) return detail

        val providerError = error.message?.trim()?.ifBlank { null }
            ?: classified.httpStatus?.toString() ?: "(no message)"
        val appContext = applicationContext
        CoroutineScope(Dispatchers.IO).launch {
            try {
                org.teslasoft.assistant.preferences.Logger.logProviderFailure(
                    appContext, apiProviderName, notReported, modelName,
                    functionLabel, providerError,
                    outerHttpStatus = classified.httpStatus
                )
            } catch (_: Exception) { /* never let diagnostics break the dialog */ }
        }
        return detail + "\n\n" + getString(R.string.include_failure_in_provider_log)
    }

    /**
     * Asks the selected endpoint/model to make the Cliff Notes. The request
     * includes the configured output ceiling but does not invent a percentage
     * target based on the source length.
     */
    private suspend fun requestCondensedText(include: ChatInclude): Result<String> {
        val client = ai
            ?: return Result.failure(IllegalStateException("No selected AI endpoint"))
        val condenseModel = model.ifBlank { preferences?.getModel() ?: "" }
        if (condenseModel.isBlank()) {
            return Result.failure(IllegalStateException("No selected model"))
        }
        val outputLimit = session.activeEndpointMaxTokens()

        return try {
            val text = withContext(Dispatchers.IO) {
                val endpoint = apiEndpointObject
                val resolvedPdf = if (include.kind == IncludeKind.PDF && endpoint != null) {
                    resolvePdfCapability(condenseModel)
                } else null
                val pdfFile = if (include.kind == IncludeKind.PDF) {
                    PdfAttachmentStore.pdfFile(this@ChatActivity, chatId, include)
                        ?.takeIf { it.isFile } ?: error("PDF is unavailable")
                } else null
                val nativePdf = resolvedPdf != null && pdfFile != null && PdfDeliveryPolicy.useNative(
                    resolvedPdf.routing.provider,
                    resolvedPdf.capability,
                    pdfFile.length(), include.pdfPageCount
                )
                val sourceInclude = if (include.kind == IncludeKind.PDF && !nativePdf) {
                    val fallback = PdfFallbackExtractor.extract(this@ChatActivity, chatId, include)
                    include.copy(fullText =
                        "This is locally extracted PDF text. Diagrams and page layout may not be preserved.\n\n" + fallback.text)
                } else include
                val spec = IncludeAuxiliaryRequestPolicy.condense(
                    include = sourceInclude,
                    selectedModel = condenseModel,
                    configuredMaxTokens = outputLimit
                )
                val request = ChatCompletionRequest(
                    model = ModelId(spec.model),
                    maxTokens = spec.maxTokens,
                    messages = listOf(
                        ChatMessage(
                            role = ChatRole.User,
                            content = spec.prompt
                        )
                    )
                )
                if (nativePdf) {
                    val nativePayload = nativePdfPayload(
                        include, requireNotNull(pdfFile), resolvedPdf?.routing?.provider, chatId
                    )
                    val nativeRequest = ChatCompletionRequest(
                        model = ModelId(spec.model),
                        maxTokens = spec.maxTokens,
                        // The marker part is the slot the provider boundary
                        // replaces with the PDF file itself.
                        messages = listOf(ChatMessage(
                            role = ChatRole.User,
                            content = listOf(
                                TextPart(StableAttachmentReference.serialize(include)),
                                TextPart(spec.prompt)
                            )
                        ))
                    )
                    withAttachmentUsage(spec.model, include.id, UsageFunction.CONDENSING, listOf(nativePayload)) {
                        client.chatCompletion(nativeRequest)
                    }.choices.firstOrNull()?.message?.content?.trim()
                } else {
                    withAttachmentUsage(spec.model, include.id, UsageFunction.CONDENSING) { client.chatCompletion(request) }
                        .choices.firstOrNull()?.message?.content?.trim()
                }
            }
            if (text.isNullOrBlank()) {
                Result.failure(IllegalStateException("Condense returned no text"))
            } else {
                Result.success(text)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    private fun reduceInclude(include: ChatInclude) {
        if (reduceJob?.isActive == true) return

        if (preferences?.getNeverShowReduceHint() == true) {
            startReducing(include)
        } else {
            showReduceHint(include)
        }
    }

    private fun showReduceHint(include: ChatInclude) {
        val view = layoutInflater.inflate(R.layout.dialog_include_reduce_hint, null)
        val reduce = view.findViewById<MaterialButton>(R.id.btn_dialog_primary_action)
        val cancel = view.findViewById<MaterialButton>(R.id.btn_dialog_destructive_action)
        val neverShow = view.findViewById<MaterialCheckBox>(R.id.include_reduce_never_show)
        reduce?.setText(R.string.include_action_reduce)
        cancel?.setText(R.string.include_edit_cancel)

        val dialog = MaterialAlertDialogBuilder(this, R.style.App_MaterialAlertDialog)
            .setTitle(R.string.include_reduce_title)
            .setView(view)
            .setCancelable(true)
            .create()

        neverShow?.setOnCheckedChangeListener { _, checked ->
            preferences?.setNeverShowReduceHint(checked)
        }
        cancel?.setOnClickListener { dialog.dismiss() }
        reduce?.setOnClickListener {
            dialog.dismiss()
            val latest = findIncludeById(include.id) ?: return@setOnClickListener
            if (latest.form == IncludeForm.FULL && latest.kind.isImage()) startReducing(latest)
        }
        dialog.show()
    }

    private fun startReducing(include: ChatInclude) {
        if (reduceJob?.isActive == true) return

        val view = layoutInflater.inflate(R.layout.dialog_include_condense_progress, null)
        val spinner = view.findViewById<CircularProgressIndicator>(R.id.include_condense_progress)
        val status = view.findViewById<TextView>(R.id.include_condense_status)
        val okay = view.findViewById<MaterialButton>(R.id.btn_dialog_action)
        okay?.setText(R.string.okay)
        okay?.visibility = View.GONE

        val dialog = MaterialAlertDialogBuilder(this, R.style.App_MaterialAlertDialog)
            .setTitle(include.fileName)
            .setView(view)
            .setCancelable(false)
            .create()
        reduceDialog = dialog
        okay?.setOnClickListener {
            dialog.dismiss()
            if (reduceDialog === dialog) reduceDialog = null
        }
        status?.setText(R.string.include_reduce_working)
        dialog.show()

        reduceJob = CoroutineScope(Dispatchers.Main).launch {
            val result = requestReducedText(include)
            if (isFinishing || isDestroyed || reduceDialog !== dialog) return@launch

            val reduced = result.getOrNull()?.trim().orEmpty()
            val latest = findIncludeById(include.id)
            val stillCurrent = latest?.form == IncludeForm.FULL &&
                    latest.kind.isImage() && latest.imageFileHash == include.imageFileHash

            var failureDetail: String? = null
            val completionMessage = when {
                result.isFailure -> {
                    result.exceptionOrNull()?.let { error ->
                        failureDetail = logIncludeSummaryFailure(error, include, "image reduce")
                    }
                    getString(R.string.include_reduce_failed)
                }
                reduced.isBlank() ->
                    getString(R.string.include_reduce_failed)
                !stillCurrent ->
                    getString(R.string.include_reduce_failed)
                else -> {
                    updateInclude(
                        latest!!.withCondensedText(reduced).withoutImageBytes()
                    )
                    maybeDeleteImageBytes(include)
                    getString(R.string.include_condense_complete)
                }
            }

            spinner?.visibility = View.GONE
            status?.text = completionMessage
            failureDetail?.let { detailText ->
                view.findViewById<TextView>(R.id.include_failure_detail)?.apply {
                    text = detailText
                    visibility = View.VISIBLE
                }
            }
            okay?.visibility = View.VISIBLE
            reduceJob = null
        }
    }

    private fun accompanyingUserMessage(includeId: String): String {
        for (message in messages) {
            if (message["isBot"] == true) continue
            val includes = includesOf(message)
            if (includes.any { it.id == includeId }) {
                return message["message"]?.toString().orEmpty()
            }
        }
        return ""
    }

    private suspend fun requestReducedText(include: ChatInclude): Result<String> {
        val client = ai
            ?: return Result.failure(IllegalStateException("No selected AI endpoint"))
        val reduceModel = model.ifBlank { preferences?.getModel() ?: "" }
        if (reduceModel.isBlank()) {
            return Result.failure(IllegalStateException("No selected model"))
        }
        val outputLimit = session.activeEndpointMaxTokens()
        val userText = accompanyingUserMessage(include.id)

        return try {
            val text = withContext(Dispatchers.IO) {
                val spec = IncludeAuxiliaryRequestPolicy.reduceImage(
                    include = include,
                    accompanyingUserMessage = userText,
                    selectedModel = reduceModel,
                    configuredMaxTokens = outputLimit
                )
                val file = ImageImporter.imageFile(this@ChatActivity, chatId, include)
                if (file == null || !file.exists()) {
                    error("Image file missing for include ${include.id}")
                }
                val parts = ArrayList<ContentPart>()
                parts.add(TextPart(spec.prompt))
                val bytes = file.readBytes()
                val mime = include.imageMimeType ?: "image/jpeg"
                val encoded = Base64.encodeToString(bytes, Base64.NO_WRAP)
                parts.add(ImagePart("data:$mime;base64,$encoded"))

                val request = ChatCompletionRequest(
                    model = ModelId(spec.model),
                    maxTokens = spec.maxTokens,
                    messages = listOf(
                        ChatMessage(role = ChatRole.User, content = parts)
                    )
                )
                withAttachmentUsage(spec.model, include.id, UsageFunction.REDUCING) { client.chatCompletion(request) }
                    .choices.firstOrNull()?.message?.content?.trim()
            }
            if (text.isNullOrBlank()) {
                Result.failure(IllegalStateException("Reduce returned no text"))
            } else {
                Result.success(text)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    private fun consumePendingIncludesForSend(): List<ChatInclude> = this.session.consumePendingIncludesForSend()

    /** Opens the system image picker, filtered to JPEG, PNG and HEIC. HEIC
     *  is converted to JPEG at import time. Any other file the user
     *  navigates to is refused by [ImageImporter] with the approved dialog. */
    private fun openImagePicker() {
        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "*/*"
            putExtra(Intent.EXTRA_MIME_TYPES, ImageImporter.PICKER_MIME_TYPES)
            putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true)
        }
        imageIntentLauncher.launch(intent)
    }

    private fun initLogic() {
        btnMicro?.setOnClickListener {
            if (isAiCurrentlyBusy()) {
                cancelAllAiActivity("mic button tap on this screen")
                return@setOnClickListener
            }
            // The mic is single-turn transcription ONLY now. While a hands-free
            // conversation is running the conversation button owns everything, so
            // the mic is inert (a tap here must not start a second capture).
            if (isHandsFreeEngaged()) return@setOnClickListener
            when (preferences!!.getEffectiveAudioModel()) {
                "google" -> handleGoogleSpeechRecognition()
                "whisper-local" -> handleLocalWhisperSpeechRecognition()
                else -> handleWhisperSpeechRecognition()
            }
        }

        // Secondary stop interceptor for the enabled readback control. Android
        // does not dispatch this listener while a View is disabled, so every
        // busy-state disable goes through disableTurnControlsUnlessTheyAreStops()
        // and preserves the button that currently owns Stop. Excludes
        // hands-free: there the conversation button owns Stop, not the mic.
        btnMicro?.setOnTouchListener { _, event ->
            if (event.action == MotionEvent.ACTION_UP && isAiCurrentlyBusy() &&
                !isRecording && !isHandsFreeEngaged()
            ) {
                cancelAllAiActivity("mic button touch on this screen (mid-generation)")
                true
            } else {
                false
            }
        }

        // (No long-press listener on btnMicro: View.performLongClick is gated
        // on isEnabled, which is exactly false during generation — the only
        // window where cancelAllAiActivity has anything to do — so this
        // listener could never fire when it would matter. The OnTouchListener
        // above already carries the "tap to cancel mid-generation" behaviour
        // because OnTouchListener fires before View.onTouchEvent regardless
        // of isEnabled.)

        messageInput?.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {
                /* unused */
            }

            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                // Mic and the conversation/send button now sit side by side and
                // both stay in the bar; only the conversation button's glyph
                // flips: waveform when empty (start hands-free), up-arrow when
                // there is text (send). No-op while a conversation is live.
                refreshConversationButton()
                if (explicitImagineDraft &&
                    !ImagineCommand.isImagineAttempt(s?.toString().orEmpty())
                ) {
                    explicitImagineDraft = false
                }
            }

            override fun afterTextChanged(s: Editable?) {
                /* unused */
            }
        })

        // btnSend is the dual conversation/send control (see onConversationButtonTapped).
        btnSend?.setOnClickListener {
            onConversationButtonTapped()
        }

        // Legacy mirror of the mic interceptor. Live hands-free Stop is kept
        // enabled and therefore uses the normal click listener above; this
        // remains only as a defensive route for an older disabled busy state.
        btnSend?.setOnTouchListener { _, event ->
            if (event.action == MotionEvent.ACTION_UP && btnSend?.isEnabled == false) {
                onConversationButtonTapped()
                true
            } else {
                false
            }
        }

        btnAttachFile?.setOnClickListener {
            refreshComposerTools()
            visionActions?.visibility = if (visionActions?.visibility == View.VISIBLE) View.GONE else View.VISIBLE
        }

        // Quick Settings, beside the plus button (owner ruling, Nov 2 2026).
        btnChatTools?.setOnClickListener {
            visionActions?.visibility = View.GONE
            openSummoningCircle()
        }

        btnToolCreateImage?.setOnClickListener {
            visionActions?.visibility = View.GONE
            insertExplicitImagineDraft()
        }

        btnVisionActionGallery?.setOnClickListener {
            visionActions?.visibility = View.GONE
            openImagePicker()
        }

        btnVisionActionCamera?.setOnClickListener {
            visionActions?.visibility = View.GONE
            val intent = Intent(this, CameraPermissionActivity::class.java).setAction(Intent.ACTION_VIEW)
            permissionResultLauncherCamera.launch(intent)
        }

        btnVisionActionDocument?.setOnClickListener {
            visionActions?.visibility = View.GONE
            openDocumentPicker()
        }

        refreshComposerTools()

        messageInput?.setOnKeyListener { v, keyCode, event -> run {
            when (event.action) {
                KeyEvent.ACTION_DOWN -> {
                    if (keyCode == KeyEvent.KEYCODE_ENTER && event.isShiftPressed && isHardKB() && preferences!!.getDesktopMode()) {
                        (v as EditText).append("\n")
                        return@run true
                    }

                    if (keyCode == KeyEvent.KEYCODE_ENTER && isHardKB() && preferences!!.getDesktopMode()) {
                        prepareTypedTurn((v as EditText).text.toString())
                        return@run true
                    }

                    if (((keyCode == KeyEvent.KEYCODE_ESCAPE && event.isShiftPressed) || keyCode == KeyEvent.KEYCODE_BACK) && preferences!!.getDesktopMode()) {
                        finishActivity()
                        return@run true
                    }

                    return@run false
                }
                else -> return@run false
            }
        }}

        if (preferences!!.getDesktopMode()) {
            messageInput?.requestFocus()
        }

        btnSettings?.setOnClickListener {
            // Settings plays its own slide from the right, the same as from the drawer.
            // Resume refreshes changed preferences in place; returning from
            // Settings must not destroy and reload the visible conversation.
            startActivity(
                Intent(this, SettingsActivity::class.java).setAction(Intent.ACTION_VIEW).putExtra("chatId", chatId)
            )
        }

        btnChatMenu?.setOnClickListener { anchor ->
            showChatOptionsMenu(anchor)
        }

        btnNewChat?.setOnClickListener { openNewChat() }

        initSummarizer()
    }

    /**
     * Whether this chat has a chat-list row, and whether that row is pinned.
     *
     * Read from the chat list itself rather than the whole navigation snapshot.
     * The snapshot additionally requires the folder catalog to be readable, so
     * a folder-metadata problem used to remove Pin, Export Chat and Delete from
     * a perfectly healthy saved chat's menu. Folder organization has no bearing
     * on whether a chat can be exported or deleted.
     */
    internal data class SavedChatRow(val id: String, val pinned: Boolean)

    private fun readSavedChatRow(): SavedChatRow? {
        if (chatId.isBlank()) return null
        val list = ChatPreferences.getChatPreferences()
            .getChatListResult(this, includeFirstMessage = false)
        if (!ChatStorageHealth.isAuthoritative(list.state)) return null
        val row = list.chats.firstOrNull { ChatPreferences.storedChatId(it) == chatId }
            ?: return null
        return SavedChatRow(chatId, row["pinned"] == "true")
    }

    /** The chat title's rename box, opened from the menu's Rename (and from
     *  the header title while that is shown). */
    private fun showRenameChatDialog() {
        // While a chat is still waiting on its AI-generated name, chatName
        // holds the internal "_autoname_N" placeholder — show the same
        // "Untitled chat" fallback the header itself displays rather than
        // leaking the placeholder into the editable field.
        val currentTitle = if (chatName.trim().contains("_autoname_")) {
            getString(R.string.label_untitled_chat)
        } else {
            chatName
        }
        EditChatTitleDialog.show(this, currentTitle) { newTitle ->
            renameChatTitle(newTitle)
        }
    }

    private fun showChatOptionsMenu(anchor: View) {
        lifecycleScope.launch {
            val savedChat = withContext(Dispatchers.IO) { readSavedChatRow() }
            // Scan for Memories shows only for a saved chat once the memory
            // scanner is set up.
            val memoryScanAvailable = savedChat != null &&
                withContext(Dispatchers.IO) { ChatMemoryScan.isAvailable(this@ChatActivity) }
            if (isFinishing || isDestroyed) return@launch
            PopupMenu(this@ChatActivity, anchor).apply {
                savedChat?.let {
                    menu.add(
                        Menu.NONE,
                        4,
                        0,
                        if (it.pinned) R.string.chat_menu_unpin else R.string.chat_menu_pin
                    )
                }
                if (bookmarkNavigation?.hasBookmarks() == true) {
                    menu.add(Menu.NONE, 6, 1, R.string.navigate_bookmarks)
                }
                if (savedChat != null) {
                    menu.add(Menu.NONE, 1, 1, R.string.chat_menu_export)
                }
                menu.add(Menu.NONE, 5, 2, R.string.usage_cost_title)
                if (adapter?.changeableHiddenMessages()?.isNotEmpty() == true) {
                    menu.add(Menu.NONE, 8, 2, R.string.chat_menu_show_all)
                }
                menu.add(Menu.NONE, 2, 3, R.string.alert_debug_section_logs)
                // Same order as Delete and added before it, so Selection Mode
                // sits directly above Delete.
                menu.add(Menu.NONE, 9, 5, R.string.chat_menu_selection_mode)
                // Chat Outline sits directly under Selection Mode (owner
                // ruling, Nov 13 2026); it reads View Outline once one exists.
                if (savedChat != null) {
                    menu.add(
                        Menu.NONE, 10, 5,
                        if (hasChatOutline()) R.string.chat_menu_view_outline
                        else R.string.chat_menu_create_outline
                    )
                }
                if (memoryScanAvailable) {
                    menu.add(Menu.NONE, 12, 5, R.string.chat_menu_scan_memories)
                }
                if (savedChat != null) {
                    menu.add(Menu.NONE, 13, 5, R.string.chat_move_to_folder)
                }
                // Search sits directly above Rename (owner design).
                menu.add(Menu.NONE, 14, 5, R.string.search_title)
                menu.add(Menu.NONE, 11, 5, R.string.prompt_menu_rename)
                if (savedChat != null) {
                    menu.add(Menu.NONE, 7, 4, R.string.chat_menu_change_username)
                    menu.add(Menu.NONE, 3, 5, R.string.btn_delete)
                }
                setOnMenuItemClickListener { item ->
                    when (item.itemId) {
                        4 -> {
                            savedChat?.let { chat ->
                                lifecycleScope.launch(Dispatchers.IO) {
                                    ChatNavigationRepository.get(this@ChatActivity)
                                        .setChatPinned(chat.id, !chat.pinned)
                                }
                            }
                            true
                        }
                        6 -> {
                            bookmarkNavigation?.open()
                            true
                        }
                        7 -> {
                            ChangeUsernameDialog.show(this@ChatActivity) { name ->
                                preferences?.setChatUsername(name)
                                adapter?.setChatUsername(name)
                                refreshActiveProfileButton()
                            }
                            true
                        }
                        1 -> {
                            showChatExportDialog()
                            true
                        }
                        2 -> {
                            startActivity(
                                Intent(this@ChatActivity, LogCabinActivity::class.java)
                                    .putExtra("chatId", chatId)
                            )
                            true
                        }
                        5 -> {
                            openUsageAndCost()
                            true
                        }
                        9 -> {
                            selectionMode.enter()
                            true
                        }
                        10 -> {
                            openChatOutline()
                            true
                        }
                        8 -> {
                            confirmShowAllHiddenMessages()
                            true
                        }
                        3 -> {
                            showChatDeleteDialog()
                            true
                        }
                        13 -> {
                            drawerController?.moveCurrentChatToFolder()
                            true
                        }
                        14 -> {
                            chatSearch?.open()
                            true
                        }
                        11 -> {
                            showRenameChatDialog()
                            true
                        }
                        12 -> {
                            ChatMemoryScan.start(this@ChatActivity, chatId)
                            true
                        }
                        else -> false
                    }
                }
                show()
            }
        }
    }

    private fun hasChatOutline(): Boolean =
        org.teslasoft.assistant.util.summarizer.ChatOutlines
            .fromJson(preferences?.getChatOutlines()).isNotEmpty()

    /** View Outline and Create Outline both open the outlines screen; a
     *  run starts only when the user taps Generate New there. */
    private fun openChatOutline() {
        if (chatId.isBlank()) return
        startActivity(ChatOutlineActivity.createIntent(this, chatId, chatName))
    }

    /** Starts a Chat Outline run over the whole stored conversation. */
    private fun startChatOutline(
        mode: org.teslasoft.assistant.util.summarizer.SummarizerController.OutlineMode,
        redoIndex: Int,
        promptId: String?
    ): Boolean {
        if (!org.teslasoft.assistant.util.summarizer.SummarizerController.isConfigured(this)) {
            return false
        }
        val controller = summarizerController ?: return false
        if (controller.isManualCompactionRunning() || controller.isOutlineRunning()) return false
        val snapshot = summarizerSnapshot() ?: return false
        if (snapshot.entries.isEmpty()) return false
        controller.runOutline(
            snapshot = snapshot.copy(entries = snapshot.entries.toList()),
            chatName = chatName,
            mode = mode,
            redoIndex = redoIndex,
            promptId = promptId
        )
        return true
    }

    private val chatOutlineStarter =
        org.teslasoft.assistant.util.summarizer.ChatOutlineRunner.Starter { mode, redoIndex, promptId ->
            startChatOutline(mode, redoIndex, promptId)
        }

    private fun showChatExportDialog() {
        ChatExportDialog.show(this) { options ->
            exportChat(options)
        }
    }

    /** Selection Mode's export: the same pop-up as Export Chat, with txt preselected. */
    private fun showSelectedExportDialog() {
        val selected = selectionMode.selectedMessages()
        if (selected.isEmpty()) return
        ChatExportDialog.show(this, initialFormat = ChatExportFormat.TEXT) { options ->
            exportChat(options, selected)
        }
    }

    private fun openUsageAndCost() {
        lifecycleScope.launch {
            val summary = awaitConversationUsage() ?: return@launch
            if (isFinishing || isDestroyed) return@launch
            startActivity(
                Intent(this@ChatActivity, TokenPricingDetailsActivity::class.java)
                    .putExtra(
                        TokenPricingDetailsActivity.EXTRA_USAGE_SUMMARY,
                        TokenUsageAccounting.encodeSummary(summary)
                    )
                    .putExtra(
                        TokenPricingDetailsActivity.EXTRA_USAGE_SECTIONS,
                        UsageLog.encodeSections(conversationUsageSections)
                    )
            )
        }
    }

    internal fun showChatDeleteDialog() {
        if (chatId.isBlank() || deletingChat) return
        ChatDeletionRequestCoordinator.requestChats(
            activity = this,
            chatIds = setOf(chatId),
            beforeExecution = {
                deletingChat = true
                pendingChatExportBytes = null
                cancelAllAiActivity("chat deletion")
            },
            onCommitted = { replaceDeletedChatWithNewChat() },
            onFailed = { deletingChat = false }
        )
    }

    /** Exports [source]: the whole conversation, or Selection Mode's selected messages. */
    private fun exportChat(
        options: ChatExportOptions,
        source: List<HashMap<String, Any>> = messages
    ) {
        if (chatStorageUnavailable || deletingChat) return

        val snapshot = ChatExportBuilder.snapshot(
            this,
            source,
            currentCompanionLabel(),
            preferences?.getChatUsername()
        )

        lifecycleScope.launch {
            val folderNames = if (options.format == ChatExportFormat.JSON && snapshot.isNotEmpty()) withContext(Dispatchers.IO) {
                val result = ChatNavigationRepository.get(this@ChatActivity).snapshot()
                val navigationSnapshot = (result as? org.teslasoft.assistant.preferences.chatnavigation.ChatNavigationResult.Success)?.value
                org.teslasoft.assistant.ui.chat.ChatExportFolders.names(navigationSnapshot)
            } else emptyMap()
            if (folderNames == null) {
                Toast.makeText(this@ChatActivity, R.string.label_sorry_action_failed, Toast.LENGTH_LONG).show()
                return@launch
            }
            val folderName = folderNames[chatId]
            val bytes = withContext(Dispatchers.Default) {
                ChatExportBuilder.bytes(this@ChatActivity, snapshot, options, folderName)
            }

            if (isFinishing || isDestroyed || deletingChat) return@launch
            pendingChatExportBytes = bytes
            val intent = Intent(Intent.ACTION_CREATE_DOCUMENT).apply {
                addCategory(Intent.CATEGORY_OPENABLE)
                type = options.format.mimeType
                putExtra(
                    Intent.EXTRA_TITLE,
                    ReadableChatFormats.sanitizeTitle(chatName) +
                        "." + options.format.extension
                )
            }
            chatExportFileSaveIntentLauncher.launch(intent)
        }
    }

    /* ==================== Conversation summarizer ====================
     * conversation-summary-plan.md §5 + conversation-summary-errors.md.
     * Transmission is bookmark-based (decision 15): each regular request
     * sends the summary as its own system message plus every message after
     * the fold-in bookmark, so a failing summarizer only ever makes requests
     * temporarily larger — never blocks or drops content. Scope is regular
     * chat requests only (decision 12): the Playground, image generation,
     * and the function-calling / fine-tuned-model paths keep full history.
     */

    private fun initSummarizer() {
        seedSummarizerToggle()
        summarizerController =
            org.teslasoft.assistant.util.summarizer.SummarizerControllerRegistry
                .controller(applicationContext, chatId)
        org.teslasoft.assistant.util.summarizer.SummarizerControllerRegistry
            .attach(chatId, summarizerListener)
        org.teslasoft.assistant.util.summarizer.ChatOutlineRunner.register(chatId, chatOutlineStarter)
        summarizerOperationCancel?.setOnClickListener {
            org.teslasoft.assistant.util.summarizer.SummarizerControllerRegistry.cancel(chatId)
        }
        btnConversationSummary?.setOnClickListener { openCompactionIcon() }
        btnSummarizerErrors?.setOnClickListener { showSummarizerErrorsDialog() }
        summarizerErrorBadge?.setOnClickListener { showSummarizerErrorsDialog() }
        refreshSummarizerIcons()
        // The next eligible cycle (errors doc §3): opening the chat retries
        // pending fold-ins and runs catch-up after a re-enable.
        summarizerCycle(force = preferences?.getSummarizerCatchUpPending() == true)
    }

    private fun renderSummarizerOperation(
        state: org.teslasoft.assistant.util.summarizer.SummarizerController.OperationState
    ) {
        backgroundActivity?.setSummarizing(
            (state as? org.teslasoft.assistant.util.summarizer.SummarizerController.OperationState.Running)
                ?.takeIf {
                    it.kind == org.teslasoft.assistant.util.summarizer.SummarizerController.OperationKind.SUMMARIZING
                }?.percent
        )
        if (renderCompactionDialog(state)) return
        // A Chat Outline run shows its progress on the Chat Outline screen and
        // in its notification, not in the chat's summarizer status.
        if (org.teslasoft.assistant.util.summarizer.SummarizerController.kindOf(state) ==
            org.teslasoft.assistant.util.summarizer.SummarizerController.OperationKind.OUTLINING
        ) return
        val preserveProjectionNotice = projectionStatusVisible &&
            (state is org.teslasoft.assistant.util.summarizer.SummarizerController.OperationState.Idle ||
                state is org.teslasoft.assistant.util.summarizer.SummarizerController.OperationState.Cancelled)
        if (!preserveProjectionNotice) {
            projectionStatusVisible = false
            summarizerStatusHandler.removeCallbacks(hideSummarizerStatus)
        }
        when (state) {
            org.teslasoft.assistant.util.summarizer.SummarizerController.OperationState.Idle ->
                if (!projectionStatusVisible) summarizerOperationChip?.visibility = View.GONE
            // Summarizing shows in the header's background-work icon and
            // popover, with no Cancel (owner ruling, Nov 18 2026); the icon
            // goes away when it finishes.
            is org.teslasoft.assistant.util.summarizer.SummarizerController.OperationState.Running ->
                summarizerOperationChip?.visibility = View.GONE
            is org.teslasoft.assistant.util.summarizer.SummarizerController.OperationState.Succeeded,
            is org.teslasoft.assistant.util.summarizer.SummarizerController.OperationState.PartiallyUpdated ->
                summarizerOperationChip?.visibility = View.GONE
            is org.teslasoft.assistant.util.summarizer.SummarizerController.OperationState.Failed ->
                // A failure is already recorded in this chat's Summarizer Errors
                // log — badge, the dedicated error sound, and the errors dialog —
                // so a transient failure chip here would only repeat it. Hide the
                // chip and let the error log be the single record of the failure
                // (owner ruling, Aug 31 2026).
                summarizerOperationChip?.visibility = View.GONE
            is org.teslasoft.assistant.util.summarizer.SummarizerController.OperationState.Cancelled ->
                if (!projectionStatusVisible) summarizerOperationChip?.visibility = View.GONE
        }
    }

    internal fun isChatDrawerVisible() = drawerController?.isVisible() == true

    internal fun activeChatId(): String = chatId

    /** The chat shade owns progress and retains errors until acknowledged. */
    private fun renderCompactionDialog(
        state: org.teslasoft.assistant.util.summarizer.SummarizerController.OperationState
    ): Boolean {
        if (org.teslasoft.assistant.util.summarizer.SummarizerController.kindOf(state) !=
            org.teslasoft.assistant.util.summarizer.SummarizerController.OperationKind.COMPACTING
        ) return false
        if (!projectionStatusVisible) summarizerOperationChip?.visibility = View.GONE
        return true
    }

    /**
     * Compact's error box shows the cause and the AI service's own error
     * when it sent one. Local failures link directly to the Error Log.
     */
    private fun showCompactionFailure(
        state: org.teslasoft.assistant.util.summarizer.SummarizerController.OperationState.Failed
    ) {
        val (title, reason, message) = org.teslasoft.assistant.ui.util.summaryFailureText(this, state)
        // Retry / Copy / Okay on one row, Summarizer Settings centered beneath
        // (owner ruling, Oct 30 2026). Copy takes the whole pop-up's text.
        val actions = layoutInflater.inflate(R.layout.dialog_compaction_error_actions, null)
        val dialog = MaterialAlertDialogBuilder(this, R.style.App_MaterialAlertDialog)
            .setTitle(title)
            .setMessage(message)
            .setView(actions)
            .setCancelable(false)
            .create()
        actions.findViewById<View>(R.id.btn_compaction_error_retry).setOnClickListener {
            dialog.dismiss()
            val retry = summarizerController?.lastCompactionRequest
            if (retry != null) {
                val live = summarizerSnapshot() ?: return@setOnClickListener
                val count = retry.targetCount.coerceAtMost(live.entries.size)
                if (count > 0) {
                    startManualCompactionConfirmed(
                        live.copy(entries = live.entries.take(count)),
                        retry.fromScratch,
                        retry.redoNewest
                    )
                }
            } else {
                lastCompactionRequest?.let { old ->
                    val live = summarizerSnapshot() ?: return@setOnClickListener
                    val count = old.entries.size.coerceAtMost(live.entries.size)
                    if (count > 0) {
                        startManualCompactionConfirmed(
                            live.copy(entries = live.entries.take(count)),
                            lastCompactionFromScratch,
                            lastCompactionRedoNewest
                        )
                    }
                }
            }
        }
        actions.findViewById<View>(R.id.btn_compaction_error_copy).setOnClickListener {
            val clipboard = getSystemService(CLIPBOARD_SERVICE) as ClipboardManager
            clipboard.setPrimaryClip(ClipData.newPlainText(getString(title), getString(title) + "\n\n" + message))
        }
        actions.findViewById<View>(R.id.btn_compaction_error_okay).setOnClickListener { dialog.dismiss() }
        actions.findViewById<View>(R.id.btn_compaction_error_settings).setOnClickListener {
            dialog.dismiss()
            startActivity(Intent(this, SummarizerSettingsActivity::class.java))
        }
        dialog.show()
        if (reason == R.string.compaction_err_unexpected || reason == R.string.compaction_err_save) {
            org.teslasoft.assistant.ui.util.DialogErrorLogLink.attach(
                dialog, getString(R.string.compaction_err_log_link), chatId
            )
        }
    }

    /**
     * Stamps the per-chat Use Summarizer value once, so flipping the global
     * "Use Summarizer for New Chats" default later never silently changes
     * what an EXISTING chat sends (decision 2 + §4.6). A chat is "new" here
     * while it has no messages yet.
     */
    private fun seedSummarizerToggle() {
        if (chatId.isEmpty() || chatStorageUnavailable) return
        if (preferences?.getChatUseSummarizerRaw().orEmpty().isNotEmpty()) return
        val enable = messages.isEmpty() &&
            preferences?.getSummarizerOnForNewChats() == true &&
            org.teslasoft.assistant.util.summarizer.SummarizerController.isConfigured(this)
        preferences?.setChatUseSummarizerRaw(if (enable) "true" else "false")
    }

    /** Compaction errors stop showing after recovery; automatic Summarizer
     *  errors keep their historical reminder until the log is cleared. */
    private fun refreshSummarizerIcons() {
        refreshCondensedRegenerationLocks()
        // Summary / Compaction review: only once a summary or compaction has
        // been saved. The icon shows whether that condensed form is in use.
        val summaryMode = conversationSummaryMode()
        val errors = org.teslasoft.assistant.util.summarizer.SummarizerErrorLog
            .fromJson(preferences?.getSummarizerErrors())
        val errorBadgeState = org.teslasoft.assistant.util.summarizer.SummarizerErrorBadge.state(
            usesSummarizer = preferences?.getChatUseSummarizer() == true,
            errorCount = errors.size,
            activeEpisode = preferences?.getSummarizerEpisode().orEmpty(),
            unseen = preferences?.getSummarizerErrorsUnseen() == true
        )
        // A compaction that failed before saving anything still shows the
        // compaction icon; it opens the errors instead (owner ruling, Oct 29
        // 2026).
        val compactionErrorsOnly = compactionErrorsOnly(summaryMode, errors.isNotEmpty())
        btnConversationSummary?.visibility =
            if (summaryMode != null || compactionErrorsOnly) View.VISIBLE else View.GONE
        btnConversationSummary?.setImageResource(
            if (preferences?.getUseSummarizedConversationProjection() != false) R.drawable.ic_topic
            else R.drawable.ic_docs_add_on
        )
        if (summaryMode != null || compactionErrorsOnly) {
            val desc = getString(
                summaryMode?.titleRes ?: R.string.summarizer_icon_errors_desc
            )
            btnConversationSummary?.contentDescription = desc
            btnConversationSummary?.tooltipText = desc
        }
        refreshSummarySectionAnchors(summaryMode)

        // In a chat that compacts, the error count sits on the compaction
        // icon and tapping the count opens the errors; the separate errors
        // icon is only for chats that use the Summarizer (owner ruling, Oct
        // 29 2026).
        val countOnCompactionIcon = preferences?.getChatUseSummarizer() != true &&
            btnConversationSummary?.visibility == View.VISIBLE
        anchorSummarizerErrorBadge(
            if (countOnCompactionIcon) R.id.btn_conversation_summary else R.id.btn_summarizer_errors
        )
        if (errorBadgeState == org.teslasoft.assistant.util.summarizer.SummarizerErrorBadge.State.HIDDEN) {
            btnSummarizerErrors?.visibility = View.GONE
            summarizerErrorBadge?.visibility = View.GONE
        } else {
            btnSummarizerErrors?.visibility = if (countOnCompactionIcon) View.GONE else View.VISIBLE
            summarizerErrorBadge?.visibility = View.VISIBLE
            summarizerErrorBadge?.text = errors.size.toString()
            // Alert (red on white, theme-independent) while a failure is still
            // unacknowledged; neutral reminder once the user has opened the list
            // (owner ruling, Aug 31 2026).
            val badge = summarizerErrorBadge
            if (badge != null) {
                if (errorBadgeState == org.teslasoft.assistant.util.summarizer.SummarizerErrorBadge.State.ALERT) {
                    badge.setBackgroundResource(R.drawable.bg_summarizer_badge_alert)
                    badge.setTextColor(androidx.core.content.ContextCompat.getColor(this, R.color.light_red))
                } else {
                    badge.setBackgroundResource(R.drawable.bg_summarizer_badge)
                    badge.setTextColor(
                        com.google.android.material.color.MaterialColors.getColor(
                            badge, com.google.android.material.R.attr.colorOnPrimary
                        )
                    )
                }
            }
        }
    }

    /** Pins the error count to the top-end corner of [anchorId]. */
    private fun anchorSummarizerErrorBadge(anchorId: Int) {
        val badge = summarizerErrorBadge ?: return
        val params = badge.layoutParams as? androidx.constraintlayout.widget.ConstraintLayout.LayoutParams
            ?: return
        if (params.endToEnd == anchorId && params.topToTop == anchorId) return
        params.endToEnd = anchorId
        params.topToTop = anchorId
        badge.layoutParams = params
    }

    /** True when this chat compacts (Summarizer off), has no compacted text
     *  yet, and its error log holds the failed attempts. */
    private fun compactionErrorsOnly(
        summaryMode: ConversationSummaryActivity.Mode?,
        hasErrors: Boolean
    ): Boolean = summaryMode == null && hasErrors && preferences?.getChatUseSummarizer() != true

    /** The compaction icon opens the compacted text, or the errors when a
     *  compaction failed before any compacted text existed. */
    private fun openCompactionIcon() {
        val errors = org.teslasoft.assistant.util.summarizer.SummarizerErrorLog
            .fromJson(preferences?.getSummarizerErrors())
        if (compactionErrorsOnly(conversationSummaryMode(), errors.isNotEmpty())) {
            showSummarizerErrorsDialog()
        } else {
            openConversationSummary()
        }
    }

    /**
     * Summarizer Bookmarks in the chat: the reply that opens each summary
     * section (the first reply after the section's first user prompt) shows
     * the bookmark flag, and every reply inside a section offers Summary
     * Section in its menu. Shown only while the Summary review applies.
     */
    private fun refreshSummarySectionAnchors(mode: ConversationSummaryActivity.Mode?) {
        val prefs = preferences
        if (prefs == null || mode != ConversationSummaryActivity.Mode.SUMMARY) {
            adapter?.setSummarySections(emptyMap(), emptyMap())
            return
        }
        val byId = messages.associateBy { org.teslasoft.assistant.preferences.MessageIdentity.idOf(it) }
        val starts = HashMap<String, String>()
        val owners = HashMap<String, String>()
        for (section in org.teslasoft.assistant.util.summarizer.SummarySections.fromJson(prefs.getSummarySections())) {
            val owned = section.messageIds.mapNotNull { byId[it] }
            val firstPrompt = owned.indexOfFirst { it["isBot"] != true }
            val opening = (if (firstPrompt >= 0) owned.drop(firstPrompt + 1) else owned)
                .firstOrNull { it["isBot"] == true }
            opening?.let { starts[org.teslasoft.assistant.preferences.MessageIdentity.idOf(it)] = section.id }
            owned.filter { it["isBot"] == true }
                .forEach { owners[org.teslasoft.assistant.preferences.MessageIdentity.idOf(it)] = section.id }
        }
        adapter?.setSummarySections(starts, owners)
    }

    override fun onOpenSummarySection(sectionId: String) {
        openConversationSummary(sectionId)
    }

    override fun isCompactToHereAvailable(): Boolean =
        org.teslasoft.assistant.util.summarizer.SummarizerController.isConfigured(this) &&
            preferences?.getChatUseSummarizer() != true

    override fun onCompactToHere(position: Int) {
        compactThroughMessage(position)
    }

    /** The preview's "go to this message" and Recompact Messages from
     *  Scratch come back here. Use This Summary may have moved the
     *  compaction marker while the review screen was open. */
    private val conversationSummaryLauncher =
        registerForActivityResult(androidx.activity.result.contract.ActivityResultContracts.StartActivityForResult()) { result ->
            refreshManualCompactionMarker()
            refreshCondensedRegenerationLocks()
            refreshSummarizerIcons()
            if (result.resultCode != RESULT_OK) return@registerForActivityResult
            if (result.data?.getBooleanExtra(ConversationSummaryActivity.RESULT_RECOMPACT_FROM_SCRATCH, false) == true) {
                recompactFromScratch()
                return@registerForActivityResult
            }
            if (result.data?.getBooleanExtra(ConversationSummaryActivity.RESULT_REDO_NEWEST, false) == true) {
                redoNewestCompaction()
                return@registerForActivityResult
            }
            val messageId = result.data?.getStringExtra(ConversationSummaryActivity.RESULT_MESSAGE_ID)
            if (!messageId.isNullOrBlank()) jumpToMessage(messageId)
        }

    /** Redo This Summary: the newest compaction step runs again over the
     *  same messages, from the text it started from. Its result replaces
     *  only that newest version, and only on success. */
    private fun redoNewestCompaction() {
        val prefs = preferences ?: return
        val snapshot = summarizerSnapshot() ?: return
        val newest = org.teslasoft.assistant.util.summarizer.CompactionVersions.current(
            prefs.getCompactionVersions(), prefs.getSummarizerSummary(), prefs.getManualCompactionBoundary()
        ).versions.lastOrNull() ?: return
        if (newest.count <= 0 || newest.count > snapshot.entries.size) return
        startManualCompaction(snapshot.copy(entries = snapshot.entries.take(newest.count)), redoNewest = true)
    }

    /** Recompact Messages from Scratch: one fresh compaction of everything
     *  from the first message through the last compacted message, from the
     *  same snapshot as every compaction (messages hidden from the AI add no
     *  text). It replaces the existing compacted text only on success. */
    private fun recompactFromScratch() {
        val prefs = preferences ?: return
        val snapshot = summarizerSnapshot() ?: return
        val boundary = prefs.getManualCompactionBoundary().coerceAtMost(snapshot.entries.size)
        if (boundary <= 0) return
        startManualCompaction(snapshot.copy(entries = snapshot.entries.take(boundary)), fromScratch = true)
    }

    /** Opens the Summary / Compaction review; [sectionId] (Summarizer only)
     *  is scrolled to, flagged, and highlighted there. */
    private fun openConversationSummary(sectionId: String? = null) {
        val mode = conversationSummaryMode() ?: return
        runSummaryDueBeforeReview()
        org.teslasoft.assistant.util.summarizer.SummarizerReviewGate.open(
            chatId, org.teslasoft.assistant.util.summarizer.SummarizerReviewGate.CONVERSATION_SUMMARY
        )
        conversationSummaryLauncher.launch(
            ConversationSummaryActivity.createIntent(
                this, chatId, mode,
                sectionId.takeIf { mode == ConversationSummaryActivity.Mode.SUMMARY }
            )
        )
    }

    /** Scrolls the chat to that exact message and briefly emphasizes it. */
    private fun jumpToMessage(messageId: String) {
        val target = SearchTargetResolver.resolve(
            messages = messages,
            messageId = messageId,
            legacyOrdinal = null,
            legacyRole = null,
            fingerprint = null
        ) ?: return
        chat?.releaseResizeAnchor()
        (chat?.layoutManager as? LinearLayoutManager)?.scrollToPositionWithOffset(
            target,
            (chat?.height ?: 0) / 4
        ) ?: chat?.scrollToPosition(target)
        adapter?.emphasizeSearchTarget(target)
    }

    /** Which review the top-bar icon opens: the summary while this chat uses
     *  the summarizer (or kept a summary without a compaction), otherwise the
     *  compaction once one has completed. Null before either exists. */
    private fun conversationSummaryMode(): ConversationSummaryActivity.Mode? {
        val prefs = preferences ?: return null
        if (chatId.isBlank()) return null
        // Sections are only loaded (and an older summary carried over) while
        // the chat uses the summarizer; otherwise only saved sections count.
        // Never reconcile against a chat that is not readable right now: an
        // empty message list would look like every section's messages were
        // deleted. Without a snapshot, only already-saved sections count.
        val snapshot = if (prefs.getChatUseSummarizer()) summarizerSnapshot() else null
        val hasSummaryText = if (snapshot != null) {
            (org.teslasoft.assistant.util.summarizer.SummarySectionStore
                .load(prefs, snapshot.sources()) ?: emptyList()).isNotEmpty()
        } else {
            org.teslasoft.assistant.util.summarizer.SummarySections
                .fromJson(prefs.getSummarySections()).isNotEmpty()
        }
        return when {
            prefs.getChatUseSummarizer() ->
                if (hasSummaryText) ConversationSummaryActivity.Mode.SUMMARY else null
            prefs.getManualCompactionBoundary() > 0 -> ConversationSummaryActivity.Mode.COMPACTION
            hasSummaryText -> ConversationSummaryActivity.Mode.SUMMARY
            else -> null
        }
    }

    internal fun refreshCondensedRegenerationLocks() {
        adapter?.setCondensedRegenerationLockBoundaries(
            preferences?.getSummaryRegenerationLockBoundary() ?: 0,
            preferences?.getCompactionRegenerationLockBoundary() ?: 0,
            summaryRegenerateAllowed = preferences?.getChatUseSummarizer() == true
        )
    }

    /** A summarized reply can be regenerated in a chat that uses the
     *  Summarizer: its section is resummarized or kept (owner ruling, Oct 4
     *  2026). Compacted replies stay locked. */
    private fun regenerateLockKind(position: Int): CondensedRegenerationLock.Kind? =
        condensedRegenerationLockKind(position)?.takeUnless {
            it == CondensedRegenerationLock.Kind.SUMMARY && preferences?.getChatUseSummarizer() == true
        }

    private fun condensedRegenerationLockKind(position: Int): CondensedRegenerationLock.Kind? =
        CondensedRegenerationLock.kindAt(
            position,
            preferences?.getSummaryRegenerationLockBoundary() ?: 0,
            preferences?.getCompactionRegenerationLockBoundary() ?: 0
        )

    /** A usable image generator requires both a live endpoint profile and a model. */
    private fun imageGeneratorConfigured(): Boolean = try {
        val global = Preferences.getPreferences(this, "")
        val endpointId = global.getImageGeneratorEndpointId()
        val imageModel = global.getImageGeneratorModel()
        if (endpointId.isBlank() || imageModel.isBlank()) {
            false
        } else {
            ApiEndpointPreferences.getApiEndpointPreferences(this)
                .getApiEndpoint(this, endpointId).host.isNotBlank()
        }
    } catch (_: Exception) {
        false
    }

    /** Create Image appears in the plus menu only when an image generator is set up. */
    internal val documentActions = ChatDocuments(this)

    private fun refreshComposerTools() {
        documentActions.bindMenu { visionActions?.visibility = View.GONE }
        val imageAvailable = imageGeneratorConfigured()
        btnToolCreateImage?.visibility = if (imageAvailable) View.VISIBLE else View.GONE
    }

    /**
     * Prefix the current draft without destroying it. This explicit UI action
     * arms only this draft to use the existing /imagine parser even when the
     * global slash-command toggle is off.
     */
    private fun insertExplicitImagineDraft() {
        if (!imageGeneratorConfigured()) {
            refreshComposerTools()
            return
        }
        val field = messageInput ?: return
        val existing = field.text?.toString().orEmpty()
        val draft = when {
            ImagineCommand.isImagineAttempt(existing) -> existing
            existing.isBlank() -> "/imagine "
            else -> "/imagine $existing"
        }
        explicitImagineDraft = true
        field.setText(draft)
        field.setSelection(draft.length)
        field.requestFocus()
    }

    internal fun refreshManualCompactionMarker() {
        adapter?.setManualCompactionBoundary(
            preferences?.getManualCompactionBoundary() ?: 0,
            compactionInUse = preferences?.getUseSummarizedConversationProjection() != false
        )
    }

    /** Freeze one reference-only conversation prefix and compact it atomically. */
    internal fun startManualCompaction(
        requestedSnapshot: org.teslasoft.assistant.util.summarizer.SummarizerController.Snapshot? = null,
        /** Rewrite the compacted text from the first message (Recompact). */
        fromScratch: Boolean = false,
        /** Redo This Summary: run the newest compaction step again. */
        redoNewest: Boolean = false
    ) {
        // A chat that uses the summarizer is not compacted; /compact says so.
        if (preferences?.getChatUseSummarizer() == true) {
            Toast.makeText(this, R.string.compact_unavailable_with_summarizer, Toast.LENGTH_LONG).show()
            return
        }
        if (!org.teslasoft.assistant.util.summarizer.SummarizerController
                .isConfigured(this)
        ) {
            refreshComposerTools()
            return
        }
        val controller = summarizerController ?: return
        if (controller.isManualCompactionRunning()) return
        val snapshot = requestedSnapshot ?: summarizerSnapshot() ?: return
        if (snapshot.entries.isEmpty()) return
        // The persisted summary already represents the folded prefix. Count
        // that text once, then only the raw messages that compaction will
        // actually send after its existing bookmark; otherwise a partially
        // condensed long chat can produce a wildly inflated cost warning.
        val redone = if (redoNewest) {
            preferences?.let {
                org.teslasoft.assistant.util.summarizer.CompactionVersions.current(
                    it.getCompactionVersions(), it.getSummarizerSummary(), it.getManualCompactionBoundary()
                ).versions.lastOrNull()
            } ?: return
        } else null
        val alreadyFolded = when {
            fromScratch -> 0
            redone != null -> redone.baseCount
            else -> preferences?.getSummarizerFoldedCount() ?: 0
        }.coerceIn(0, snapshot.entries.size)
        val estimatedTokens = org.teslasoft.assistant.util.summarizer
            .LargeSummarizerOperationPolicy.estimateInputTokens(
                when {
                    fromScratch -> ""
                    redone != null -> redone.baseText
                    else -> preferences?.getSummarizerSummary().orEmpty()
                },
                snapshot.entries.drop(alreadyFolded)
            )
        if (org.teslasoft.assistant.util.summarizer.LargeSummarizerOperationPolicy
                .needsConfirmation(estimatedTokens)
        ) {
            MaterialAlertDialogBuilder(this, R.style.App_MaterialAlertDialog)
                .setTitle(R.string.large_compaction_title)
                .setMessage(
                    getString(
                        R.string.large_compaction_body,
                        NumberFormat.getIntegerInstance().format(estimatedTokens)
                    )
                )
                .setNegativeButton(R.string.btn_cancel, null)
                .setPositiveButton(R.string.compact_anyway) { _, _ ->
                    startManualCompactionConfirmed(snapshot, fromScratch, redoNewest)
                }
                .show()
            return
        }
        startManualCompactionConfirmed(snapshot, fromScratch, redoNewest)
    }

    private fun startManualCompactionConfirmed(
        snapshot: org.teslasoft.assistant.util.summarizer.SummarizerController.Snapshot,
        fromScratch: Boolean = false,
        redoNewest: Boolean = false
    ) {
        val controller = summarizerController ?: return
        val frozenEntries = snapshot.entries.toList()
        val frozen = snapshot.copy(entries = frozenEntries)
        lastCompactionRequest = frozen
        lastCompactionFromScratch = fromScratch
        lastCompactionRedoNewest = redoNewest
        val frozenChatId = chatId
        val frozenRows = org.teslasoft.assistant.util.summarizer.ManualCompactionStorageGuard
            .rows(messages)
            .take(frozenEntries.size)
        val app = applicationContext
        controller.runManualCompaction(
            snapshot = frozen,
            chatName = chatName,
            stillCurrent = {
                val stored = org.teslasoft.assistant.preferences.ChatPreferences
                    .getChatPreferences().getChatById(app, frozenChatId, DamagedChatOperation.OPENING_A_CHAT)
                org.teslasoft.assistant.util.summarizer.ManualCompactionStorageGuard
                    .prefixStillCurrent(
                        frozenRows,
                        org.teslasoft.assistant.util.summarizer.ManualCompactionStorageGuard.rows(stored)
                    )
            },
            onFinished = { /* registry listener refreshes any attached screen */ },
            fromScratch = fromScratch,
            redoNewest = redoNewest
        )
    }

    private fun compactThroughLastAssistantResponse() { this.session.compactThroughLastAssistantResponse() }

    /** Compact to Here: compacts every stored message after the compacted
     * range through the AI response at [position], adding to the compacted
     * text. It is not offered on messages that are already compacted. */
    private fun compactThroughMessage(position: Int) {
        val target = messages.getOrNull(position) ?: return
        if (target["isBot"] != true) return
        val storedIndex = messages
            .filterNot {
                it[ChatAdapter.KEY_IMAGE_CONFIRMATION] == true ||
                    it[ChatAdapter.KEY_IMAGE_PROGRESS] == true
            }
            .indexOfFirst { it === target }
        if (storedIndex < 0) return
        val snapshot = summarizerSnapshot() ?: return
        val count = storedIndex + 1
        if (count > snapshot.entries.size) return
        val prefs = preferences ?: return
        if (count <= prefs.getSummarizerFoldedCount() || count <= prefs.getManualCompactionBoundary()) return
        startManualCompaction(snapshot.copy(entries = snapshot.entries.take(count)))
    }

    private fun summarizerTransmissionActive(): Boolean = this.session.summarizerTransmissionActive()

    internal data class FrozenSummarizerState(
        val active: Boolean,
        val foldedCount: Int,
        val summaryInjection: String?
    )

    private fun frozenSummarizerState(): FrozenSummarizerState = this.session.frozenSummarizerState()

    /** The "Message" placeholder, with Experimental Mode's atom when on. */
    private fun messageHint(): CharSequence =
        experimentalModeHint?.messageHint() ?: getString(R.string.hint_message)

    private fun experimentalModeOn(): Boolean = this.session.experimentalModeOn()

    private fun experimentalSummarizerState(experimental: Boolean): FrozenSummarizerState = this.session.experimentalSummarizerState(experimental = experimental)

    private fun canonicalConversationSnapshot(): List<CanonicalConversationMessage> = this.session.canonicalConversationSnapshot()

    private fun canonicalMessage(message: HashMap<String, Any>): CanonicalConversationMessage = this.session.canonicalMessage(message = message)

    internal fun summarizerSnapshot(): org.teslasoft.assistant.util.summarizer.SummarizerController.Snapshot? = this.session.summarizerSnapshot()

    private val imageSummaryInFlight: HashSet<String>
        get() = this.session.imageSummaryInFlight

    private fun ensureImageSummaries() { this.session.ensureImageSummaries() }

    private fun applyImageSummary(imageId: String, prompt: String, summary: String) { this.session.applyImageSummary(imageId = imageId, prompt = prompt, summary = summary) }

    private var summarizerCycleHeld: Boolean
        get() = this.session.summarizerCycleHeld
        set(value) { this.session.summarizerCycleHeld = value }
    private var summarySourceChangePending: Boolean
        get() = this.session.summarySourceChangePending
        set(value) { this.session.summarySourceChangePending = value }
    private var pendingRetryMessageId: String?
        get() = this.session.pendingRetryMessageId
        set(value) { this.session.pendingRetryMessageId = value }
    internal var pendingRecompactBoundary: Int? = null

    /** Runs the held-back update once no review screen is open. */
    private fun releaseHeldSummarizerCycle() {
        if (!summarizerCycleHeld || org.teslasoft.assistant.util.summarizer.SummarizerReviewGate.isOpen(chatId)) return
        summarizerCycleHeld = false
        summarizerCycle(force = preferences?.getSummarizerCatchUpPending() == true)
    }

    /** Before a review screen opens: an update that would run by the next
     *  exchange runs now, so the screen shows current text (locked until it
     *  finishes). Nothing else starts while the screen is open. */
    private fun runSummaryDueBeforeReview() {
        if (preferences?.getChatUseSummarizer() != true) return
        if (preferences?.getUseSummarizedConversationProjection() == false) return
        val snapshot = summarizerSnapshot() ?: return
        val prefs = preferences ?: return
        val sources = snapshot.sources()
        val sections = org.teslasoft.assistant.util.summarizer.SummarySectionStore.load(prefs, sources) ?: return
        if (sections.any { it.awaitsRegeneration } ||
            org.teslasoft.assistant.util.summarizer.SummarizerReviewGate.runsBeforeReview(
                snapshot.entries.size,
                snapshot.window,
                org.teslasoft.assistant.util.summarizer.SummarySections.coveredCount(sections, sources)
            )
        ) {
            summarizerCycle(force = true)
        }
    }

    private fun summarizerCycle(force: Boolean = false, allowLarge: Boolean = false) { this.session.summarizerCycle(force = force, allowLarge = allowLarge) }

    /** Summarizer Errors dialog (decision 16 + errors doc §1): one status
     *  paragraph, the stored entries newest first, then one row of Copy /
     *  Hide / Okay that each act on every listed entry. Hide clears only this
     *  list; the Error Log keeps its records. Opening the list acknowledges
     *  the failure, relaxing the top-bar badge from its alert look to the
     *  neutral reminder. */
    private fun showSummarizerErrorsDialog() {
        if (org.teslasoft.assistant.util.summarizer.SummarizerErrorLog
                .fromJson(preferences?.getSummarizerErrors()).isEmpty()
        ) {
            refreshSummarizerIcons()
            return
        }

        preferences?.setSummarizerErrorsUnseen(false)
        refreshSummarizerIcons()

        val view = layoutInflater.inflate(R.layout.dialog_summarizer_errors, null)
        val status = view.findViewById<TextView>(R.id.summarizer_errors_status)
        val container = view.findViewById<LinearLayout>(R.id.summarizer_errors_container)
        val copyAll = view.findViewById<com.google.android.material.button.MaterialButton>(R.id.btn_summarizer_errors_copy)
        val hideAll = view.findViewById<com.google.android.material.button.MaterialButton>(R.id.btn_summarizer_errors_hide)
        val okay = view.findViewById<com.google.android.material.button.MaterialButton>(R.id.btn_summarizer_errors_okay)

        val statusText = when {
            preferences?.getChatUseSummarizer() != true ->
                getString(R.string.summarizer_errors_status_off)
            preferences?.getSummarizerEpisode().orEmpty().isNotEmpty() ->
                getString(R.string.summarizer_errors_status_behind)
            else ->
                getString(R.string.summarizer_errors_status_caught_up)
        }
        status?.text = statusText

        val dialog = MaterialAlertDialogBuilder(this, R.style.App_MaterialAlertDialog)
            .setTitle(R.string.summarizer_errors_title)
            .setView(view)
            .create()

        fun currentEntries() = org.teslasoft.assistant.util.summarizer.SummarizerErrorLog
            .fromJson(preferences?.getSummarizerErrors())

        fun copyToClipboard(text: String) {
            val clipboard = getSystemService(CLIPBOARD_SERVICE) as ClipboardManager
            clipboard.setPrimaryClip(ClipData.newPlainText("Summarizer Errors", text))
        }

        container?.removeAllViews()
        currentEntries().forEach { entry ->
            val row = layoutInflater.inflate(R.layout.view_summarizer_error_entry, container, false)
            row.findViewById<TextView>(R.id.summarizer_error_entry_text).text =
                org.teslasoft.assistant.util.summarizer.SummarizerErrorMessages.renderEntry(this, entry)
            container?.addView(row)
        }

        hideAll?.setOnClickListener {
            preferences?.setSummarizerErrors("")
            preferences?.setSummarizerEpisode("")
            preferences?.setSummarizerErrorsUnseen(false)
            refreshSummarizerIcons()
            dialog.dismiss()
        }
        copyAll?.setOnClickListener {
            copyToClipboard(
                org.teslasoft.assistant.util.summarizer.SummarizerErrorMessages
                    .renderLog(this, statusText, currentEntries())
            )
        }
        okay?.setOnClickListener { dialog.dismiss() }
        view.findViewById<View>(R.id.btn_summarizer_errors_settings)?.setOnClickListener {
            dialog.dismiss()
            startActivity(Intent(this, SummarizerSettingsActivity::class.java))
        }

        dialog.show()
    }

    /**
     * The dedicated summarizer error sound (decision 16): plays once at the
     * start of a failure episode, so the user notices without looking.
     * Distinct from every other app cue — two short mid pulses then one
     * longer low note (C5, C5, F4) — where the database warning warbles
     * D5/Bb4, the generation-error cadence descends three notes, no-speech
     * is two low notes, and the done chime ascends. Same alarm-stream
     * routing so it stays audible on silent.
     */
    private fun playSummarizerErrorSignal() {
        Thread {
            var track: AudioTrack? = null
            try {
                val sampleRate = 44100
                val notes = floatArrayOf(523.25f, 523.25f, 349.23f)
                val noteDurationsMs = intArrayOf(110, 110, 260)
                val gapMs = 50
                var totalSamples = 0
                for (durationMs in noteDurationsMs) {
                    totalSamples += sampleRate * (durationMs + gapMs) / 1000
                }
                val buffer = ShortArray(totalSamples)

                var idx = 0
                for (n in notes.indices) {
                    val samplesPerNote = sampleRate * noteDurationsMs[n] / 1000
                    val samplesPerGap = sampleRate * gapMs / 1000
                    for (i in 0 until samplesPerNote) {
                        val t = i.toDouble() / sampleRate
                        val envelope = when {
                            i < samplesPerNote * 0.1 -> i / (samplesPerNote * 0.1)
                            i > samplesPerNote * 0.8 -> (samplesPerNote - i) / (samplesPerNote * 0.2)
                            else -> 1.0
                        }
                        val sample = Math.sin(2.0 * Math.PI * notes[n] * t) * envelope * 0.45 * Short.MAX_VALUE
                        buffer[idx++] = sample.toInt().toShort()
                    }
                    idx += samplesPerGap
                }

                val attributes = AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_ALARM)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .build()
                val format = AudioFormat.Builder()
                    .setSampleRate(sampleRate)
                    .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                    .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                    .build()

                track = AudioTrack(
                    attributes,
                    format,
                    totalSamples * 2,
                    AudioTrack.MODE_STATIC,
                    AudioManager.AUDIO_SESSION_ID_GENERATE
                )
                track.write(buffer, 0, totalSamples)
                track.play()

                var totalMs = 150
                for (durationMs in noteDurationsMs) totalMs += durationMs + gapMs
                Thread.sleep(totalMs.toLong())
                track.stop()
            } catch (_: Exception) {
                // The cue must never interfere with the chat or the log entry.
            } finally {
                try { track?.release() } catch (_: Exception) { /* ignore */ }
            }
        }.start()
    }

    private fun isHardKB(): Boolean {
        return resources.configuration.keyboard == KEYBOARD_QWERTY
    }

    private val fileSaveIntentLauncher = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        run {
            if (result.resultCode == RESULT_OK) {
                result.data?.data?.also { uri ->
                    writeToFile(uri)
                }
            }
        }
    }

    private val chatExportFileSaveIntentLauncher =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
            if (result.resultCode == RESULT_OK) {
                result.data?.data?.also { uri ->
                    writeChatExportToFile(uri)
                }
            }
        }

    override fun onGeneratedImageSaveClick(dataUrl: String, mimeType: String) {
        lifecycleScope.launch {
            val prepared = withContext(Dispatchers.IO) {
                try {
                    val encoded = dataUrl.substringAfter(";base64,", "")
                    if (encoded.isBlank()) return@withContext null
                    val normalizedMime =
                        mimeType.takeIf { it.startsWith("image/") } ?: "image/png"
                    val extension = when (normalizedMime.substringAfter('/')) {
                        "jpeg" -> "jpg"
                        "webp" -> "webp"
                        else -> "png"
                    }
                    Triple(
                        Base64.decode(encoded, Base64.DEFAULT),
                        normalizedMime,
                        extension
                    )
                } catch (_: Exception) {
                    null
                }
            }
            if (prepared == null) {
                Toast.makeText(
                    this@ChatActivity,
                    R.string.image_gen_save_failed,
                    Toast.LENGTH_SHORT
                ).show()
                return@launch
            }
            fileContents = prepared.first
            val intent = Intent(Intent.ACTION_CREATE_DOCUMENT).apply {
                addCategory(Intent.CATEGORY_OPENABLE)
                type = prepared.second
                putExtra(Intent.EXTRA_TITLE, "generated-image.${prepared.third}")
                putExtra(
                    DocumentsContract.EXTRA_INITIAL_URI,
                    (Environment.getExternalStorageDirectory().path +
                        "/Pictures/SpeakGPT/generated-image.${prepared.third}").toUri()
                )
            }
            fileSaveIntentLauncher.launch(intent)
        }
    }

    /** The user saved an edited image summary in the prompt box. Store it on
     *  the message's record so it becomes both what the box shows and what the
     *  model receives instead of the full prompt. */
    override fun onImageSummaryEdited(position: Int, editedSummary: String?) {
        if (parallelChat.editImageSummary(position, editedSummary)) return
        if (position < 0 || position >= messages.size) return
        val meta = GeneratedImageMetadata.fromJson(
            messages[position][GeneratedImageMetadata.KEY]?.toString()
        ) ?: return
        messages[position][GeneratedImageMetadata.KEY] =
            meta.withSummaryEdited(editedSummary).toJson()
        saveSettings()
        rebuildModelProjection()
        adapter?.notifyItemChanged(position)
    }

    private fun writeToFile(uri: Uri) {
        try {
            contentResolver.openFileDescriptor(uri, "w")?.use {
                FileOutputStream(it.fileDescriptor).use { stream ->
                    stream.write(
                        fileContents
                    )
                }
            }
            Toast.makeText(this, "Saved", Toast.LENGTH_SHORT).show()
        } catch (e: FileNotFoundException) {
            Toast.makeText(this, "Save failed", Toast.LENGTH_SHORT).show()
            e.printStackTrace()
        } catch (e: IOException) {
            Toast.makeText(this, "Save failed", Toast.LENGTH_SHORT).show()
            e.printStackTrace()
        }
    }

    private fun writeChatExportToFile(uri: Uri) {
        val bytes = pendingChatExportBytes ?: return
        pendingChatExportBytes = null
        try {
            val descriptor = contentResolver.openFileDescriptor(uri, "w")
                ?: throw IOException("Could not open export destination")
            descriptor.use {
                FileOutputStream(it.fileDescriptor).use { stream ->
                    stream.write(bytes)
                }
            }
        } catch (e: FileNotFoundException) {
            Toast.makeText(this, "Save Failed", Toast.LENGTH_SHORT).show()
            e.printStackTrace()
        } catch (e: IOException) {
            Toast.makeText(this, "Save Failed", Toast.LENGTH_SHORT).show()
            e.printStackTrace()
        }
    }

    private fun startWhisper() { this.session.startWhisper() }

    private fun stopWhisper() { this.session.stopWhisper() }

    private suspend fun processRecording() { this.session.processRecording() }

    private suspend fun transcribeWithApiVoiceService(): String? = session.transcribeWithApiVoiceService()

    internal fun showTranscriptionFailed(error: Throwable) {
        if (isFinishing || isDestroyed) return
        val failure = (error as? TtsException)?.failure
        val reason = if (failure != null) SttWording.adapt(TtsAndroidServices.dialogMessage(this, failure))
            else getString(R.string.api_stt_transcription_unknown)
        val actions = layoutInflater.inflate(R.layout.dialog_single_action, null)
        val dialog = MaterialAlertDialogBuilder(this, R.style.App_MaterialAlertDialog)
            .setTitle(R.string.api_stt_transcription_failed_title)
            .setMessage(reason + "\n\n" + getString(R.string.api_stt_transcription_nothing_added))
            .setView(actions)
            .create()
        actions.findViewById<MaterialButton>(R.id.btn_dialog_action).apply {
            setText(R.string.btn_ok)
            setOnClickListener { dialog.dismiss() }
        }
        dialog.show()
    }

    internal fun showApiVoiceServiceMissingDialog() {
        LocalWhisperMissingDialog.showApiMissing(
            this,
            whisperSupported = org.teslasoft.assistant.stt.NativeCpuSupport.isSupported(),
            onDownload = { startActivity(Intent(this, LocalWhisperModelsActivity::class.java)) },
            onUseGoogle = { preferences?.setAudioModel("google") },
            onSetUpApi = { startActivity(Intent(this, ApiVoiceServiceActivity::class.java)) }
        )
    }

    private fun handleWhisperSpeechRecognition() { this.session.handleWhisperSpeechRecognition() }

    private fun handleLocalWhisperSpeechRecognition() { this.session.handleLocalWhisperSpeechRecognition() }

    private fun hasActiveLocalWhisperModel(): Boolean = session.hasActiveLocalWhisperModel()

    internal fun showLocalWhisperMissingDialog() {
        LocalWhisperMissingDialog.show(
            this,
            apiConfigured = ApiSttSettings.isConfigured(this),
            onUseApi = { preferences?.setAudioModel("whisper") },
            onSetUpApi = { startActivity(Intent(this, ApiVoiceServiceActivity::class.java)) },
            onUseGoogle = { preferences?.setAudioModel("google") },
            onDownload = { startActivity(Intent(this, LocalWhisperModelsActivity::class.java)) }
        )
    }

    private fun hasRecordAudioPermission(): Boolean = session.hasRecordAudioPermission()

    private fun startLocalWhisper() { this.session.startLocalWhisper() }

    private fun startLocalWhisperHandsFreeTurn(freshTurn: Boolean) { this.session.startLocalWhisperHandsFreeTurn(freshTurn = freshTurn) }

    private fun onHandsFreeWhisperEndOfTurn() { this.session.onHandsFreeWhisperEndOfTurn() }

    private fun onHandsFreeWhisperNoSpeech() { this.session.onHandsFreeWhisperNoSpeech() }

    private fun onWhisperCaptureError(reason: org.teslasoft.assistant.stt.CaptureErrorReason, detail: String) { this.session.onWhisperCaptureError(reason = reason, detail = detail) }

    private fun onWhisperCaptureErrorGrouped(reason: org.teslasoft.assistant.stt.CaptureErrorReason, detail: String) { this.session.onWhisperCaptureErrorGrouped(reason = reason, detail = detail) }

    /**
     * Readable, dismiss-when-ready surface for an on-device capture failure —
     * the house persistent-message dialog, reused so the error can actually be
     * read (a 3-second toast could not) and so every capture-failure path shows
     * the same thing. Hands-free never calls this: there the give-up chime plus
     * the Event log are the screen-off signals.
     */
    internal fun showAudioCaptureErrorDialog() {
        if (isFinishing || isDestroyed) return
        MaterialAlertDialogBuilder(this, R.style.App_MaterialAlertDialog)
            .setTitle(R.string.label_audio_error)
            .setMessage(R.string.local_whisper_capture_failed)
            .setPositiveButton(R.string.btn_close) { _, _ -> }
            .show()
    }

    private fun logVadDiagnostics(reason: String, showToast: Boolean = true) { this.session.logVadDiagnostics(reason = reason, showToast = showToast) }

    private fun logMicRoute() { this.session.logMicRoute() }

    private fun voiceDiagnosticsEnabled(): Boolean = session.voiceDiagnosticsEnabled()

    internal fun logVoiceEvent(message: String) { this.session.logVoiceEvent(message = message) }

    internal fun logVoiceEventAlways(message: String) { this.session.logVoiceEventAlways(message = message) }

    private fun logTtsLifecycle(event: String) { this.session.logTtsLifecycle(event = event) }

    private fun preloadActiveLocalWhisperModel() { this.session.preloadActiveLocalWhisperModel() }

    private fun stopLocalWhisper() { this.session.stopLocalWhisper() }

    private fun handleLocalWhisperFailure(failure: LocalWhisperFailure) { this.session.handleLocalWhisperFailure(failure = failure) }

    private fun processLocalWhisperTranscript(transcription: String?) { this.session.processLocalWhisperTranscript(transcription = transcription) }

    private fun handleGoogleSpeechRecognition() { this.session.handleGoogleSpeechRecognition() }

    private fun initSpeechListener() { this.session.initSpeechListener() }


    /**
     * Builds the base URL handed to the OpenAI client. The client always appends
     * "chat/completions", so we compose the user's Base URL + Chat Endpoint and
     * strip a trailing chat/completions, letting the client re-append it to the
     * exact location the profile configured. Non-standard paths fall back to the
     * Base URL (the client still appends chat/completions).
     */
    private fun composeChatHost(rawBase: String?, rawEndpoint: String?): String {
        var base = (rawBase ?: "").trim()
        if (base.isBlank()) return base
        if (!base.endsWith("/")) base += "/"

        val endpoint = (rawEndpoint ?: ApiEndpointObject.DEFAULT_CHAT_ENDPOINT).trim().trimStart('/')
        val marker = "chat/completions"
        val full = base + endpoint
        return if (full.endsWith(marker)) full.removeSuffix(marker) else base
    }

    private fun favoriteForActiveEndpoint(model: String): org.teslasoft.assistant.preferences.dto.FavoriteModelObject? = this.session.favoriteForActiveEndpoint(model = model)

    /**
     * Brand-new chat only: adopt the provider/model/routing that the last
     * conversation successfully used (owner spec, Aug 8 2026). Runs at most once
     * per chat and never touches a chat that already has messages, so a later
     * choice always wins. When the saved local setup is gone it records an
     * outcome for [handleProviderRestoreOutcome]; it never claims the model is
     * unavailable — that is decided only from the provider's own response on send.
     */
    private fun maybeRestoreProviderForNewChat(historyResult: ChatPreferences.ChatHistoryResult) {
        if (!historyResult.messages.isNullOrEmpty()) return
        if (preferences?.isProviderSeeded() == true) return
        preferences?.setProviderSeeded(true)

        val endpointId = preferences?.getLastSuccessfulEndpointId().orEmpty()
        val lastModel = preferences?.getLastSuccessfulModel().orEmpty()
        val routing = preferences?.getLastSuccessfulRouting() ?: FavoriteModelObject.ROUTING_AUTOMATIC

        // A deleted provider profile reads back with a blank host; a favorite is
        // present only while its (model, endpoint) star exists.
        val endpointExists = endpointId.isNotBlank() &&
            (apiEndpointPreferences?.getApiEndpoint(this, endpointId)?.host?.isNotBlank() == true)
        val lastOverride = preferences?.getLastSuccessfulRoutingOverride().orEmpty()
        // The last chat's own routing (a trial or a non-favorite model) is a
        // complete configuration by itself.
        val favoriteExists = endpointId.isNotBlank() && lastModel.isNotBlank() &&
            (FavoriteModelsPreferences.getPreferences(this).getFavorite(lastModel, endpointId) != null ||
                lastOverride.isNotBlank())

        when (NewChatProviderRestore.decide(endpointId, lastModel, routing, endpointExists, favoriteExists)) {
            NewChatProviderRestore.Outcome.RESTORE -> {
                preferences?.setApiEndpointId(endpointId)
                preferences?.setModel(lastModel)
                apiEndpointObject = apiEndpointPreferences?.getApiEndpoint(this, endpointId)
                preferences?.let {
                    org.teslasoft.assistant.preferences.ChatModelRouting.restoreOverride(it, lastOverride)
                    org.teslasoft.assistant.preferences.FavoriteModelParameters.applyToChat(this, it, lastModel, endpointId)
                }
            }
            // Surfaced once the UI exists (initSettings tail).
            NewChatProviderRestore.Outcome.MISSING_CONFIG ->
                providerRestoreOutcome = NewChatProviderRestore.Outcome.MISSING_CONFIG
            NewChatProviderRestore.Outcome.NO_CONFIG ->
                providerRestoreOutcome = NewChatProviderRestore.Outcome.NO_CONFIG
        }
    }

    /** Act on a brand-new chat's restore outcome now that the chat UI exists:
     *  a missing local setup gets the configuration dialog then the Summoning
     *  Circle; nothing ever recorded goes to the model-required prompt when an
     *  endpoint profile already exists, or to API Endpoints when none does. */
    private fun handleProviderRestoreOutcome() {
        val outcome = providerRestoreOutcome
        providerRestoreOutcome = null
        val isParallel = preferences?.readExperimentalSetup()?.mode ==
            org.teslasoft.assistant.conversation.setup.ExperimentalSetup.Mode.PARALLEL
        when (outcome) {
            NewChatProviderRestore.Outcome.MISSING_CONFIG -> showConfigMissingDialog()
            NewChatProviderRestore.Outcome.NO_CONFIG -> {
                if (hasConfiguredApiEndpoint()) {
                    if (!isParallel && model.isBlank()) showModelRequiredDialog()
                } else {
                    openApiEndpointsScreen()
                }
            }
            NewChatProviderRestore.Outcome.RESTORE -> { /* applied already */ }
            null -> {
                if (!isParallel && model.isBlank()) {
                    if (hasConfiguredApiEndpoint()) showModelRequiredDialog()
                    else openApiEndpointsScreen()
                }
            }
        }
    }

    private fun hasConfiguredApiEndpoint(): Boolean {
        val prefs = apiEndpointPreferences ?: ApiEndpointPreferences.getApiEndpointPreferences(this)
        return prefs.getApiEndpointsList(this).any { it.host.isNotBlank() }
    }

    internal fun showModelRequiredDialog() {
        if (isFinishing || isDestroyed) return
        if (modelRequiredDialog?.isShowing == true) return
        if (!hasConfiguredApiEndpoint()) {
            openApiEndpointsScreen()
            return
        }
        val actionsView = layoutInflater.inflate(R.layout.dialog_two_actions_cancel_first, null)
        val dialog = MaterialAlertDialogBuilder(this, R.style.App_MaterialAlertDialog)
            .setTitle(R.string.chat_model_required_title)
            .setMessage(R.string.chat_model_required_message)
            .setView(actionsView)
            .create()
        actionsView.findViewById<MaterialButton>(R.id.btn_dialog_destructive_action).apply {
            setText(R.string.btn_cancel)
            setOnClickListener { dialog.dismiss() }
        }
        actionsView.findViewById<MaterialButton>(R.id.btn_dialog_primary_action).apply {
            setText(R.string.chat_model_required_action)
            setOnClickListener {
                dialog.dismiss()
                openDirectModelSelector()
            }
        }
        dialog.setOnDismissListener {
            if (modelRequiredDialog === dialog) modelRequiredDialog = null
        }
        modelRequiredDialog = dialog
        dialog.show()
        trackHeldDialog(dialog)
    }

    private fun openDirectModelSelector() {
        if (isFinishing || isDestroyed || supportFragmentManager.isStateSaved) return
        val existing = supportFragmentManager.findFragmentByTag("DirectChatModelSelector")
        if (existing != null) return
        AdvancedModelSelectorDialogFragment.newDirectChatModelPickerInstance(
            preferences?.getModel().orEmpty(),
            chatId
        ).show(supportFragmentManager, "DirectChatModelSelector")
    }

    private fun applyDirectModelPickerSelection(selectedModel: String, endpointId: String) {
        val prefs = preferences ?: return
        val endpointPrefs = apiEndpointPreferences ?: ApiEndpointPreferences.getApiEndpointPreferences(this).also {
            apiEndpointPreferences = it
        }
        val previousEndpoint = prefs.getApiEndpointId()
        val previousModel = prefs.getModel()
        val changed = selectedModel != previousModel || endpointId != previousEndpoint
        if (endpointId != previousEndpoint) {
            val endpoint = endpointPrefs.getApiEndpoint(this, endpointId)
            if (endpoint.host.isBlank()) return
            prefs.setApiEndpointId(endpointId)
            apiEndpointObject = endpoint
            key = endpoint.apiKey
            openAIKey = endpoint.apiKey
            initAI(refreshOnly = true)
            Toast.makeText(this, R.string.msg_api_compatibility_change, Toast.LENGTH_SHORT).show()
        }
        prefs.setModel(selectedModel)
        org.teslasoft.assistant.providers.ChatProviderAutoSwitch.clearNotice(prefs)
        if (changed) {
            org.teslasoft.assistant.preferences.FavoriteModelParameters
                .applyToChat(this, prefs, selectedModel, endpointId)
        }
        loadModel()
        experimentalModeHint?.refresh()
        refreshProviderFallbackWarning()
    }

    /** Missing local configuration (provider profile deleted, or Only/Preferred
     *  routing whose favorite is gone). Describes it as missing configuration —
     *  never as the model being unavailable. Okay opens the Summoning Circle;
     *  there is nothing to cancel, so the dialog has no Cancel. */
    private fun showConfigMissingDialog() {
        if (isFinishing || isDestroyed) return
        MaterialAlertDialogBuilder(this, R.style.App_MaterialAlertDialog)
            .setMessage(R.string.new_chat_config_missing)
            .setCancelable(false)
            .setPositiveButton(R.string.okay) { _, _ -> openSummoningCircle() }
            .show()
    }

    /** The provider itself returned a definite model-not-found on send. Okay
     *  opens the Summoning Circle. */
    internal fun showModelUnavailableDialog(onDismiss: () -> Unit = {}) {
        if (isFinishing || isDestroyed) return
        MaterialAlertDialogBuilder(this, R.style.App_MaterialAlertDialog)
            .setMessage(R.string.new_chat_model_unavailable)
            .setCancelable(false)
            .setPositiveButton(R.string.okay) { _, _ -> onDismiss(); openSummoningCircle() }
            .show().also { trackHeldDialog(it) }
    }

    /** Open the Summoning Circle (Quick Settings) sheet for this chat. Shared by
     *  the header's Quick Settings icon and the recovery dialogs above. */
    private fun openSummoningCircle() {
        if (isFinishing || isDestroyed) return
        lifecycleScope.launch {
            val sheet = QuickSettingsBottomSheetDialogFragment.newInstance(chatId)
            sheet.setOnUpdateListener(object : QuickSettingsBottomSheetDialogFragment.OnUpdateListener {
                override fun onUpdate() {
                    refreshCompanionAvatar()
                    refreshUserAvatar()
                    refreshUserIdentity()
                    // Quick Settings writes the chat's model, prefix and end
                    // separator straight to storage. This screen caches them,
                    // and requests are built from the cached copy — so without
                    // re-reading them here the conversation keeps sending the
                    // model it started with (commonly the older per-chat
                    // default) while Quick Settings shows the new one.
                    loadModel()
                    experimentalModeHint?.refresh()
                    refreshProviderFallbackWarning()
                }

                override fun onCompanionPicked(sourceChatId: String) {
                    if (isFinishing || isDestroyed || sourceChatId != chatId) return
                    // The sheet saved the selection and reconciled lorebooks. The first
                    // request reads the companion from this chat's preferences. Keep the
                    // existing composer, focus and window when there are no rows to rebind.
                    if (pendingConversation && conversationMode == ConversationMode.CHAT &&
                        messages.isEmpty() && !chatStorageUnavailable && !deletingChat
                    ) {
                        refreshCompanionAvatar()
                    } else {
                        onForceUpdate()
                    }
                }

                override fun onForceUpdate() {
                    // The waiting assistant row may not have reached a stream
                    // checkpoint yet. Keep the live snapshot before the new
                    // screen reads history; ordered reads also see pending saves.
                    saveSettingsInBackground()
                    // Rebuilding the screen finishes this one. A provisional
                    // conversation must survive that: carry its provisional
                    // state into the new screen, and do not let this finish
                    // run the abandon path against the chat the replacement
                    // screen is about to open.
                    recreatingForSettings = true
                    val replacement = Intent(this@ChatActivity, ChatActivity::class.java)
                        .putExtra("chatId", chatId)
                        .putExtra("name", chatName)
                        .putExtra("pendingConversation", pendingConversation)
                        .putExtra(SummarizerPromptSession.EXTRA_KEEP_CHOICES, true)
                        .setAction(Intent.ACTION_VIEW)
                    val composer = composerSurface
                    if (composer != null && messageInput?.text?.isNotEmpty() == true) {
                        val hierarchy = SparseArray<Parcelable>()
                        composer.saveHierarchyState(hierarchy)
                        val token = java.util.UUID.randomUUID().toString()
                        quickSettingsComposerHandoffs[token] =
                            QuickSettingsComposerState(hierarchy, explicitImagineDraft)
                        replacement.putExtra(EXTRA_QUICK_SETTINGS_COMPOSER_TOKEN, token)
                    }
                    startActivity(replacement)
                    finishActivity()
                }
            })
            sheet.show(supportFragmentManager, "QuickSettingsBottomSheetDialogFragment")
        }
    }

    /** Manual and automatic naming share the title-only storage operation and
     *  [renameInProgress] guard. The existing chat ID and live services stay put. */
    private fun renameChatTitle(newTitle: String) {
        if (newTitle == chatName || renameInProgress) return

        val chatPreferences = ChatPreferences.getChatPreferences()
        if (chatPreferences.checkDuplicate(this, newTitle, chatId)) {
            Toast.makeText(this, R.string.chat_error_unique, Toast.LENGTH_SHORT).show()
            return
        }

        val oldName = chatName
        renameInProgress = true
        lifecycleScope.launch {
            val renamed = try {
                withContext(Dispatchers.IO) {
                    chatPreferences.editChat(this@ChatActivity, newTitle, oldName, chatId)
                }
            } catch (e: Exception) {
                false
            } finally {
                renameInProgress = false
            }

            if (isFinishing || isDestroyed) return@launch

            if (renamed) {
                chatName = newTitle
                intent.putExtra("name", chatName)
                activityTitle?.text = newTitle
            } else {
                MaterialAlertDialogBuilder(this@ChatActivity, R.style.App_MaterialAlertDialog)
                    .setTitle(R.string.title_rename_failed)
                    .setMessage(R.string.msg_rename_failed)
                    .setPositiveButton(R.string.btn_ok) { _, _ -> }
                    .show()
            }
        }
    }

    /** Open the API Endpoints screen so the user can set up a provider + model
     *  (used when nothing has ever produced a successful reply — never a
     *  hardcoded default model). */
    private fun openApiEndpointsScreen() {
        if (isFinishing || isDestroyed) return
        startActivity(Intent(this, ApiEndpointsListActivity::class.java).setAction(Intent.ACTION_VIEW))
    }

    private fun promptCachingEndpointFingerprint(endpoint: ApiEndpointObject?): String? = this.session.promptCachingEndpointFingerprint(endpoint = endpoint)

    private fun reasoningIndicatorTokenForModel(model: String): String? = this.session.reasoningIndicatorTokenForModel(model = model)

    private fun resolveReasoningForModel(model: String): org.teslasoft.assistant.reasoning.ResolvedReasoning = this.session.resolveReasoningForModel(model = model)

    private fun providerRoutingLogLine(model: String): String = this.session.providerRoutingLogLine(model = model)

    private fun reasoningLogLine(): String = this.session.reasoningLogLine()

    private fun deliverObservedReasoning(observation: ReasoningObservationContext, learnedCapability: org.teslasoft.assistant.reasoning.ReasoningCapability?) { this.session.deliverObservedReasoning(observation = observation, learnedCapability = learnedCapability) }

    private fun endpointConnection(endpoint: ApiEndpointObject?): List<Any?>? = this.session.endpointConnection(endpoint = endpoint)

    private fun initAI(refreshOnly: Boolean = false) {
        if (key == null) {
            startActivity(Intent(this, WelcomeActivity::class.java).setAction(Intent.ACTION_VIEW))
            finishActivity()
        } else {
            val isBearerAuth = apiEndpointObject?.authType == null ||
                    apiEndpointObject?.authType == ApiEndpointObject.AUTH_BEARER
            val extraHeaders: Map<String, String> = when (apiEndpointObject?.authType) {
                ApiEndpointObject.AUTH_X_API_KEY -> mapOf("x-api-key" to key!!)
                ApiEndpointObject.AUTH_API_KEY -> mapOf("api-key" to key!!)
                else -> emptyMap()
            }

            // Per-endpoint timeouts, user-set on the endpoint profile and already
            // clamped on save (re-coerced here so a legacy/hand-edited value can't
            // slip through). The CONNECT timeout bounds establishing the
            // connection (→ N2 "connection timed out"); the SOCKET timeout bounds
            // waiting for the model's response once connected (→ N4 "response
            // timed out"). They are separate so a slow model can be given minutes
            // to reply without also making an unreachable server hang that long.
            val connectTimeout = ApiEndpointObject.coerceConnectTimeoutSeconds(
                apiEndpointObject?.connectTimeoutSeconds ?: ApiEndpointObject.DEFAULT_CONNECT_TIMEOUT_SECONDS
            ).seconds
            val responseTimeout = ApiEndpointObject.coerceResponseTimeoutSeconds(
                apiEndpointObject?.responseTimeoutSeconds ?: ApiEndpointObject.DEFAULT_RESPONSE_TIMEOUT_SECONDS
            ).seconds

            val hooks = requestHooks
            val config = OpenAIConfig(
                // OpenAIConfig.token unconditionally generates an
                // "Authorization: Bearer <token>" header. When the user picks
                // x-api-key or api-key as their auth mode, the key already
                // goes through extraHeaders, and passing it as token here too
                // sends BOTH a Bearer header and the alternate-auth header —
                // which 4xx's at providers like Anthropic that reject the
                // extra Authorization header. Empty token suppresses the
                // Bearer line and lets the alternate header carry auth alone.
                token = if (isBearerAuth) key!! else "",
                logging = LoggingConfig(LogLevel.None, Logger.Simple),
                timeout = Timeout(connect = connectTimeout, socket = responseTimeout),
                organization = null,
                headers = extraHeaders,
                host = OpenAIHost(composeChatHost(apiEndpointObject?.host, apiEndpointObject?.chatEndpoint)),
                proxy = null,
                retry = RetryStrategy(maxRetries = 0),
                // Capture failed-response detail and, while Response Lifecycle
                // logging is active, tap a split COPY of successful generation
                // streams for official router metadata or an API-reported
                // top-level provider. Ktor's
                // ResponseObserver preserves streaming: the OpenAI-compatible
                // client receives the original channel unchanged and unbuffered.
                httpClientConfig = {
                    hooks.install(this)
                }
            )

            ai = OpenAI(config)
            // Auxiliary client for audio/image/function endpoints. Bound to
            // the active chat's endpoint (base host, same auth mode) so no
            // content is silently routed to api.openai.com.
            val configOpenAI = OpenAIConfig(
                token = if (isBearerAuth) openAIKey.toString() else "",
                logging = LoggingConfig(LogLevel.None, Logger.Simple),
                timeout = Timeout(connect = connectTimeout, socket = responseTimeout),
                organization = null,
                headers = extraHeaders,
                host = OpenAIHost(apiEndpointObject?.host!!),
                proxy = null,
                retry = RetryStrategy(maxRetries = 0)
            )
            openAIAI = OpenAI(configOpenAI)
            loadModel()
            // Client refresh must never seed a prompt or start another request.
            if (!refreshOnly) setup()
        }
    }

    private fun seedPersonaAndActivationDefaults() { this.session.seedPersonaAndActivationDefaults() }

    private fun ensureActiveCompanion(promptWhenEmpty: Boolean): Boolean = this.session.ensureActiveCompanion(promptWhenEmpty = promptWhenEmpty)

    /**
     * Rule 3 of the new-chat companion logic: no companion exists yet, so a
     * chat can't begin. Persistent dialog (never a toast) with the owner's
     * approved wording; the positive button opens the companion creation
     * screen. Declining leaves the chat companion-less until one is made.
     */
    internal fun promptCreateFirstCompanion() {
        MaterialAlertDialogBuilder(this, R.style.App_MaterialAlertDialog)
            .setMessage(R.string.create_first_companion_message)
            .setCancelable(false)
            .setPositiveButton(R.string.create_first_companion_button) { _, _ ->
                createFirstCompanionLauncher.launch(
                    Intent(this, PersonasListActivity::class.java)
                        .putExtra("createOnStart", true)
                )
            }
            .setNegativeButton(R.string.cancel) { _, _ -> }
            .show()
    }

    private fun seedLoreBooksForNewChat() { this.session.seedLoreBooksForNewChat() }

    private fun setup() { this.session.setup() }

    private fun loadModel() { this.session.loadModel() }

    private fun initializeConversationModeUi() {
        playgroundPanel = findViewById(R.id.playground_panel)

        val tag = "embedded-playground-$chatId"
        if (supportFragmentManager.findFragmentByTag(tag) == null) {
            supportFragmentManager.beginTransaction()
                .add(
                    R.id.playground_panel,
                    PlaygroundFragment.embedded(chatId, pendingConversation),
                    tag
                )
                .commitNow()
        }
        renderConversationMode()
    }

    private fun renderConversationMode() {
        val playground = conversationMode == ConversationMode.PLAYGROUND
        playgroundPanel?.visibility = if (playground) View.VISIBLE else View.GONE
        chat?.visibility = if (playground) View.GONE else View.VISIBLE
        keyboardInput?.visibility = if (playground) View.GONE else View.VISIBLE
        summarizerOperationChip?.visibility = View.GONE
        visionActions?.visibility = View.GONE
        includeStrip?.visibility = if (playground) View.GONE
            else if (pendingIncludes.isEmpty()) View.GONE else View.VISIBLE
        memoryAttachments.setChatMode(!playground)
        if (playground) {
            healthBanner?.visibility = View.GONE
        } else {
            updateHealthBanner(allowAudioCue = false)
            refreshIncludeStrip()
        }
    }

    private fun finishPendingCommit() { this.session.finishPendingCommit() }

    internal fun showPendingCommitFailure(onDismiss: () -> Unit = {}) {
        restoreUIState()
        MaterialAlertDialogBuilder(this, R.style.App_MaterialAlertDialog)
            .setTitle(R.string.label_error)
            .setMessage(R.string.new_conversation_create_failed)
            .setPositiveButton(R.string.btn_ok) { _, _ -> onDismiss() }
            .setOnCancelListener { onDismiss() }
            .show().also { trackHeldDialog(it) }
    }

    override fun commitPendingPlaygroundTurn(input: String): Boolean {
        if (!pendingConversation) return true
        val first = hashMapOf<String, Any>(
            "message" to input,
            "isBot" to false,
            ChatAdapter.KEY_MESSAGE_TIME to System.currentTimeMillis().toString()
        )
        stampUserIdentity(first)
        val payload = arrayListOf(first)
        val result = NewConversationCoordinator(this).commitPendingConversation(
            PendingConversationState(chatId, chatName, ConversationMode.PLAYGROUND),
            payload
        )
        if (!result.succeeded) {
            showPendingCommitFailure()
            return false
        }
        conversationMode = ConversationMode.PLAYGROUND
        finishPendingCommit()
        return true
    }

    /** SYSTEM INITIALIZATION END **/

    private fun saveSettings(synchronous: Boolean = false, bookmarkChanged: Boolean = false): ChatStorageHealth.WriteOutcome = this.session.saveSettings(synchronous = synchronous, bookmarkChanged = bookmarkChanged)

    internal fun saveSettingsInBackground() { this.session.saveSettingsInBackground() }

    internal fun resumeHandsFreeForManualTurn() { this.session.resumeHandsFreeForManualTurn() }

    private fun parseMessage(message: String, shouldAdd: Boolean = true, preparedTurn: PreparedRegularTurn? = null) { this.session.parseMessage(message = message, shouldAdd = shouldAdd, preparedTurn = preparedTurn) }

    private fun handleImagineRequest(parsed: ImagineCommand.Parse.Request) { this.session.handleImagineRequest(parsed = parsed) }

    private fun sendCoordinatorImageRequest(request: ImageGenerationRequest) { this.session.sendCoordinatorImageRequest(request = request) }

    /** The §5 single terminal state — Complete, Failed, or Cancelled —
     *  delivered exactly once by the job registry while this screen is
     *  attached. `/imagine` owns its whole turn, so it also restores the
     *  busy state; a tool-call generation is mid-turn and leaves the turn
     *  state to the surrounding tool flow. */
    override fun onImageJobFinished(
        job: ImageGenerationJobRegistry.ActiveJob,
        terminal: ImageGenerationJobRegistry.Terminal
    ) {
        if (job.chatId != chatId) return
        if (deletingChat) {
            ImageGenerationJobRegistry.detach(chatId, this)
            return
        }
        applyImageTerminal(job, terminal)
    }

    internal fun applyImageTerminal(job: ImageGenerationJobRegistry.ActiveJob, terminal: ImageGenerationJobRegistry.Terminal) { this.session.applyImageTerminal(job = job, terminal = terminal) }

    private fun attachGeneratedImageRecord(metadata: GeneratedImageMetadata) { this.session.attachGeneratedImageRecord(metadata = metadata) }

    /** The Creating Image row's visible Cancel action (plan §5). */
    override fun onImageProgressCancel() {
        ImageGenerationJobRegistry.cancel(chatId)
    }

    /** Transient §5 Creating Image row — never persisted; restored on
     *  reopen while the registry still holds the chat's job. */
    internal fun showImageProgressCard() { this.session.showImageProgressCard() }

    internal fun removeImageProgressCard() { this.session.removeImageProgressCard() }

    /** §5 recovery: reopening (or recreating) the chat while its
     *  generation is still running re-shows the Creating Image row; an
     *  `/imagine` turn also re-enters its busy state. Never restarts the
     *  generation — the registry holds the one running job. */
    private fun restoreImageGenerationJobState() {
        if (chatId == "") return
        ImageGenerationJobRegistry.attach(chatId, this)
        // A conversation that kept running already holds its Creating Image
        // row and busy state; this screen only receives the result now.
        if (session.resumedWithoutReload) return
        val activeJob = ImageGenerationJobRegistry.activeJob(chatId) ?: return
        if (pendingRetryVariants == null) {
            org.teslasoft.assistant.ui.chat.RegenerationRecovery
                .decode(preferences?.getPendingRegeneration())
                ?.takeIf { pending ->
                    messages.lastOrNull()?.let {
                        org.teslasoft.assistant.preferences.MessageIdentity.idOf(it)
                    } == pending.precedingMessageId
                }
                ?.let { pending ->
                    pendingRetryOriginal = pending
                    pendingRetryVariants =
                        org.teslasoft.assistant.ui.chat.RegenerationRecovery.historyOf(pending.original)
                    pendingRegenerationAwaitsImageJob = true
                }
        }
        showImageProgressCard()
        if (activeJob.origin == ImageGenerationJobRegistry.Origin.IMAGINE) {
            disableTurnControlsUnlessTheyAreStops()
            setGenerationProgressVisible(true)
            progress?.setOnClickListener { ImageGenerationJobRegistry.cancel(chatId) }
        }
    }

    /** §13 failure behavior (owner ruling, 2026-07-29): a concise
     *  cause-specific message in chat, plus the action matching the cause —
     *  Edit Prompt for a refused prompt, Change Settings for unsupported
     *  options and configuration or authentication failures, Retry only
     *  for failures that may succeed unchanged. The provider's sanitized
     *  message is also preserved beneath the app explanation, matching the
     *  ordinary failed-reply format. */
    internal fun presentImageGenerationFailure(
        request: ImageGenerationRequest,
        failure: ImageGenerationJobRegistry.Terminal.Failed
    ) {
        playErrorSignal()
        stopHandsFreeOnError()

        val causeText = getString(imageFailureMessageRes(failure.cause))
        appendImageGenerationFailure(failure)
        saveSettings()
        btnMicro?.isEnabled = true
        btnSend?.isEnabled = true
        setGenerationProgressVisible(false)

        val builder = MaterialAlertDialogBuilder(this, R.style.App_MaterialAlertDialog)
            .setTitle(causeText)
            .setNegativeButton(R.string.btn_cancel) { _, _ -> }
        when (failureActionFor(failure.cause)) {
            ImageFailureAction.EDIT_PROMPT -> {
                builder.setPositiveButton(R.string.image_gen_action_edit_prompt) { _, _ ->
                    // The exact prompt that was sent to the generator, back
                    // in the composer as a runnable command.
                    explicitImagineDraft =
                        preferences?.getImagineCommandGlobal() != true
                    messageInput?.setText("/imagine " + request.prompt)
                    messageInput?.setSelection(messageInput?.text?.length ?: 0)
                    messageInput?.requestFocus()
                }
            }
            ImageFailureAction.CHANGE_SETTINGS,
            ImageFailureAction.OPEN_IMAGE_SETTINGS -> {
                builder.setPositiveButton(R.string.image_gen_action_change_settings) { _, _ ->
                    startActivity(Intent(this, ImageGenerationSettingsActivity::class.java))
                }
            }
            ImageFailureAction.RETRY -> {
                builder.setPositiveButton(R.string.btn_msg_retry) { _, _ ->
                    sendCoordinatorImageRequest(request)
                }
            }
            ImageFailureAction.NONE -> { /* cancellation shows no action */ }
        }
        builder.show()
    }

    /** App explanation in the message body; the provider's own sanitized
     *  response in the separate failed-message detail field. This is the
     *  established chat error formula, and keeping the fields separate also
     *  prevents either string from entering later model context as AI prose. */
    internal fun appendImageGenerationFailure(failure: ImageGenerationJobRegistry.Terminal.Failed) { this.session.appendImageGenerationFailure(failure = failure) }

    /* --------------- Model-initiated image creation (§6/§7/§8) --------------- */

    private var lastRegularRequestCarriedImageTools: Boolean
        get() = this.session.lastRegularRequestCarriedImageTools
        set(value) { this.session.lastRegularRequestCarriedImageTools = value }

    private fun chatToolCapabilityScopeKey(selectedModel: String): String = this.session.chatToolCapabilityScopeKey(selectedModel = selectedModel)

    private fun chatModelMayReceiveImageTool(selectedModel: String): Boolean = this.session.chatModelMayReceiveImageTool(selectedModel = selectedModel)

    private fun recordChatToolCapability(selectedModel: String, capability: ToolCapability) { this.session.recordChatToolCapability(selectedModel = selectedModel, capability = capability) }

    private fun learnToolsUnsupportedAndNotify(): ToolCapability = this.session.learnToolsUnsupportedAndNotify()

    private fun recordToolCapabilityChangeEntry(previousState: ToolCapability, rawError: String?, retrySucceeded: Boolean) { this.session.recordToolCapabilityChangeEntry(previousState = previousState, rawError = rawError, retrySucceeded = retrySucceeded) }

    private fun toolCapabilityLabel(capability: ToolCapability): String = this.session.toolCapabilityLabel(capability = capability)

    internal var pendingImageConfirmation: CompletableDeferred<Boolean>?
        get() = this.session.pendingImageConfirmation
        set(value) { this.session.pendingImageConfirmation = value }

    override fun onImageConfirmationDecision(approved: Boolean) {
        pendingImageConfirmation?.complete(approved)
    }

    internal fun showImageConfirmationCard(prompt: String) { this.session.showImageConfirmationCard(prompt = prompt) }

    internal fun removeImageConfirmationCard() { this.session.removeImageConfirmationCard() }

    private suspend fun requestImageConfirmation(prompt: String, globalPreferences: Preferences, shouldPronounce: Boolean): Boolean = this.session.requestImageConfirmation(prompt = prompt, globalPreferences = globalPreferences, shouldPronounce = shouldPronounce)

    private suspend fun handleAssistantToolCalls(calls: List<StreamedToolCallAssembler.AssembledToolCall>, originalRequest: ChatCompletionRequest?, streamedText: String, shouldPronounce: Boolean, streamingEnabled: Boolean, activeMemoryReferences: List<ActiveMemoryReference>, resumed: Boolean = false) { this.session.handleAssistantToolCalls(calls = calls, originalRequest = originalRequest, streamedText = streamedText, shouldPronounce = shouldPronounce, streamingEnabled = streamingEnabled, activeMemoryReferences = activeMemoryReferences, resumed = resumed) }

    private suspend fun executeCreateImageCall(call: StreamedToolCallAssembler.AssembledToolCall, globalPreferences: Preferences, shouldPronounce: Boolean): String = this.session.executeCreateImageCall(call = call, globalPreferences = globalPreferences, shouldPronounce = shouldPronounce)

    private fun rebuildRequestWithoutTools(original: ChatCompletionRequest, requestMessages: List<ChatMessage>, streamingEnabled: Boolean): ChatCompletionRequest = this.session.rebuildRequestWithoutTools(original = original, requestMessages = requestMessages, streamingEnabled = streamingEnabled)

    private suspend fun streamAssistantTextResponse(request: ChatCompletionRequest, shouldPronounce: Boolean, streamingEnabled: Boolean, activeMemoryReferences: List<ActiveMemoryReference>) { this.session.streamAssistantTextResponse(request = request, shouldPronounce = shouldPronounce, streamingEnabled = streamingEnabled, activeMemoryReferences = activeMemoryReferences) }

    private var currentLifecycle: ResponseLifecycleRecorder?
        get() = this.session.currentLifecycle
        set(value) { this.session.currentLifecycle = value }

    private val generationRequestContext: ThreadLocal<GenerationRequestContext?>
        get() = this.session.generationRequestContext
    private var currentTurnNativePdfs: List<NativePdfPayload>
        get() = this.session.currentTurnNativePdfs
        set(value) { this.session.currentTurnNativePdfs = value }

    private suspend fun <T> withGenerationRequestContext(block: suspend () -> T): T = this.session.withGenerationRequestContext(block = block)

    internal var generationNetworkMonitor: org.teslasoft.assistant.util.GenerationNetworkMonitor?
        get() = this.session.generationNetworkMonitor
        set(value) { this.session.generationNetworkMonitor = value }

    internal var providerRequestDispatched: Boolean
        get() = this.session.providerRequestDispatched
        set(value) { this.session.providerRequestDispatched = value }

    internal var generationRequestActive: Boolean
        get() = this.session.generationRequestActive
        set(value) { this.session.generationRequestActive = value }

    /** The provider-routing send hook's ACTUAL result for the in-flight
     *  request, written on the send thread and read when the lifecycle entry is
     *  finalized. Reset to null when each streamed request begins, so a hook
     *  that never runs is reported as unconfirmed rather than "attached". */
    private var lastRoutingAttachment: String?
        get() = requestState.lastRoutingAttachment
        set(value) { requestState.lastRoutingAttachment = value }
    /** Diagnostic: the reasoning instruction actually written onto the outgoing
     *  body by [augmentRequestWithReasoning] for this streamed request, or a
     *  reason none was (§7.8). Written on the send thread, read when the
     *  lifecycle entry finalizes. Reset with [lastRoutingAttachment]. */
    private var lastReasoningAttachment: String?
        get() = requestState.lastReasoningAttachment
        set(value) { requestState.lastReasoningAttachment = value }
    /** Diagnostic: which reasoning fields the provider's split stream actually
     *  returned this turn, and how many characters — the inbound counterpart of
     *  [lastReasoningAttachment], kept SEPARATE so outbound intent is never
     *  mistaken for inbound evidence (§7.8). Field presence and a count only,
     *  never the reasoning text. Null until the observation drains, or when no
     *  observation ran for this turn. Reset with [lastReasoningAttachment]. */
    private var lastReasoningInbound: String?
        get() = requestState.lastReasoningInbound
        set(value) { requestState.lastReasoningInbound = value }
    internal var currentLifecycleTurnId: String
        get() = this.session.currentLifecycleTurnId
        set(value) { this.session.currentLifecycleTurnId = value }
    private var lifecycleTurnCounter: Int
        get() = this.session.lifecycleTurnCounter
        set(value) { this.session.lifecycleTurnCounter = value }

    private fun beginLifecycleTurn() { this.session.beginLifecycleTurn() }

    private suspend fun startLifecycle(phase: String, requestedMaxOutput: Int?) { this.session.startLifecycle(phase = phase, requestedMaxOutput = requestedMaxOutput) }

    private fun noteLifecycleChunk(finishReason: String?, id: String?, contentLength: Int, promptTokens: Int?, completionTokens: Int?, totalTokens: Int?) =
        replyRun.noteLifecycleChunk(finishReason = finishReason, id = id, contentLength = contentLength, promptTokens = promptTokens, completionTokens = completionTokens, totalTokens = totalTokens)

    private suspend fun finalizeLifecycleSuccess(): ProviderDiagnosticSnapshot? = this.session.finalizeLifecycleSuccess()

    private suspend fun finalizeLifecycleTerminal(outcome: ResponseLifecycle.Outcome, finishReasonDisplay: String, streamClosed: Boolean, termination: ResponseLifecycle.Termination, errorText: String?, keepCompletedUsage: Boolean = false) { this.session.finalizeLifecycleTerminal(outcome = outcome, finishReasonDisplay = finishReasonDisplay, streamClosed = streamClosed, termination = termination, errorText = errorText, keepCompletedUsage = keepCompletedUsage) }


    private fun claimTerminalState(keepCompletedUsage: Boolean = false): ClaimedTerminal = this.session.claimTerminalState(keepCompletedUsage = keepCompletedUsage)

    internal fun usageCarrier(): HashMap<String, Any>? = this.session.usageCarrier()

    private suspend fun completeClaimedTerminal(claimed: ClaimedTerminal, carrier: HashMap<String, Any>?, outcome: ResponseLifecycle.Outcome, finishReasonDisplay: String, streamClosed: Boolean, termination: ResponseLifecycle.Termination, errorText: String?): Boolean = this.session.completeClaimedTerminal(claimed = claimed, carrier = carrier, outcome = outcome, finishReasonDisplay = finishReasonDisplay, streamClosed = streamClosed, termination = termination, errorText = errorText)

    private fun mirrorUsageRecordsToCanonicalVariant(message: HashMap<String, Any>) =
        replyRun.mirrorUsageRecordsToCanonicalVariant(message = message)

    private suspend fun completeTerminalUsageRecord(attempt: ProviderUsageAttempt?, pricingDeferred: Deferred<TokenPricingCatalog>?): TurnUsageRecord? =
        replyRun.completeTerminalUsageRecord(attempt = attempt, pricingDeferred = pricingDeferred)

    private fun applyProviderWarnings(snapshot: ProviderDiagnosticSnapshot?) { this.session.applyProviderWarnings(snapshot = snapshot) }

    private fun requestedRoutedProviderForDiagnostics(modelId: String): String? =
        replyRun.requestedRoutedProviderForDiagnostics(modelId = modelId)

    private fun appendProviderEvidence(out: StringBuilder, snapshot: ProviderDiagnosticSnapshot?) =
        replyRun.appendProviderEvidence(out = out, snapshot = snapshot)

    private suspend fun writeLifecycle(r: ResponseLifecycleRecorder, outcome: ResponseLifecycle.Outcome, finishReasonDisplay: String, streamClosed: Boolean, termination: ResponseLifecycle.Termination, errorText: String?) =
        replyRun.writeLifecycle(r = r, outcome = outcome, finishReasonDisplay = finishReasonDisplay, streamClosed = streamClosed, termination = termination, errorText = errorText)

    private fun startRecognition(freshTurn: Boolean = true) { this.session.startRecognition(freshTurn = freshTurn) }

    internal fun stopHandsFreeLoop(reason: String = "unspecified", notify: Boolean = false) { this.session.stopHandsFreeLoop(reason = reason, notify = notify) }

    internal fun stopHandsFreeOnError() { this.session.stopHandsFreeOnError() }

    internal fun prepareTypedTurn(rawMessage: String) { this.session.prepareTypedTurn(rawMessage = rawMessage) }

    private fun commitPreparedTurn(prepared: PreparedRegularTurn) { this.session.commitPreparedTurn(prepared = prepared) }

    internal fun clearComposerAfterCommittedSend() {
        messageInput?.setText("")
        composerSurface?.resetAfterSend()
    }

    private fun formatTokenCount(value: Int): String = this.session.formatTokenCount(value = value)

    internal fun storedFormOfTypedSend(rawMessage: String): String? = this.session.storedFormOfTypedSend(rawMessage = rawMessage)

    internal fun showMessageTooLong(text: String, onDismiss: () -> Unit = {}) {
        showRequestHardBlock(
            R.string.message_too_long_title,
            getString(
                R.string.message_too_long_send_body,
                MessageLengthLimit.formatCount(MessageLengthLimit.characterCount(text)),
                MessageLengthLimit.formatCount(MessageLengthLimit.MAX_CHARACTERS)
            ), onDismiss
        )
    }

    private fun refuseOverLimitTranscript(transcription: String): Boolean = this.session.refuseOverLimitTranscript(transcription = transcription)

    internal fun showRequestHardBlock(titleRes: Int, body: String, onDismiss: () -> Unit = {}) {
        MaterialAlertDialogBuilder(this, R.style.App_MaterialAlertDialog)
            .setTitle(titleRes)
            .setMessage(body)
            .setPositiveButton(R.string.okay) { _, _ -> onDismiss() }
            .setOnCancelListener { onDismiss() }
            .show().also { trackHeldDialog(it) }
    }

    internal fun showRequestWarning(
        body: String,
        prepared: PreparedRegularTurn,
        hasFullImages: Boolean = false,
        onSend: () -> Unit = { visionCheckAndCommit(prepared, hasFullImages) },
        onCancel: () -> Unit = {}
    ) {
        MaterialAlertDialogBuilder(this, R.style.App_MaterialAlertDialog)
            .setTitle(R.string.request_context_warning_title)
            .setMessage(body)
            .setPositiveButton(R.string.send_anyway) { _, _ ->
                onSend()
            }
            .setNegativeButton(R.string.btn_cancel) { _, _ -> onCancel() }
            .setOnCancelListener { onCancel() }
            .show().also { trackHeldDialog(it) }
    }

    private fun visionCheckAndCommit(prepared: PreparedRegularTurn, hasFullImages: Boolean) { this.session.visionCheckAndCommit(prepared = prepared, hasFullImages = hasFullImages) }

    private suspend fun awaitVisionCapabilityCheck(): Boolean = this.session.awaitVisionCapabilityCheck()

    internal data class ResolvedImageCapabilityCheck(
        val endpoint: ApiEndpointObject,
        val modelId: String,
        val routing: ImageRoutingConfig,
        val decision: ImageCapabilityDecision
    )

    internal data class ResolvedPdfCapabilityCheck(
        val routing: PdfRoutingConfig,
        val capability: PdfCapability
    )

    private var activeImageCapabilityScope: String?
        get() = this.session.activeImageCapabilityScope
        set(value) { this.session.activeImageCapabilityScope = value }

    private fun rememberImageCapabilityScope(check: ResolvedImageCapabilityCheck) { this.session.rememberImageCapabilityScope(check = check) }

    private suspend fun resolveImageCapability(modelId: String): ResolvedImageCapabilityCheck = this.session.resolveImageCapability(modelId = modelId)

    private suspend fun resolvePdfCapability(modelId: String): ResolvedPdfCapabilityCheck = this.session.resolvePdfCapability(modelId = modelId)

    internal fun showImageCapabilityBlock(decision: ImageCapabilityDecision, onDismiss: () -> Unit = {}) {
        val providerBlocked = decision.blocker == ImageCapabilityBlocker.PROVIDER
        showRequestHardBlock(
            if (providerBlocked) R.string.image_provider_unsupported_title
            else R.string.image_model_unsupported_title,
            getString(
                if (providerBlocked) R.string.image_provider_unsupported_body
                else R.string.image_model_unsupported_body
            ), onDismiss
        )
    }

    private fun isImageWarningSuppressed(check: ResolvedImageCapabilityCheck): Boolean = this.session.isImageWarningSuppressed(check = check)

    internal fun showUnknownImageCapabilityWarning(
        check: ResolvedImageCapabilityCheck,
        onSend: () -> Unit,
        onCancel: () -> Unit = {},
        forceShow: Boolean = false
    ) {
        if (!forceShow && isImageWarningSuppressed(check)) {
            onSend()
            return
        }
        val toggleRow = layoutInflater.inflate(R.layout.view_dialog_hint_toggle, null)
        val suppress = toggleRow.findViewById<com.google.android.material.materialswitch.MaterialSwitch>(R.id.switch_hint_toggle)
            .apply { isChecked = false }
        toggleRow.findViewById<TextView>(R.id.text_hint_toggle).apply {
            setText(R.string.image_model_unknown_dont_show_again)
            setOnClickListener { suppress.toggle() }
        }
        val dialog = MaterialAlertDialogBuilder(this, R.style.App_MaterialAlertDialog)
            .setTitle(R.string.image_model_unknown_title)
            .setMessage(R.string.image_model_unknown_body)
            .setView(toggleRow)
            .setPositiveButton(R.string.send_anyway) { _, _ ->
                if (suppress.isChecked && check.endpoint.id.isNotBlank()) {
                    ImageCapabilityWarningStore.suppress(
                        this,
                        check.endpoint,
                        check.modelId,
                        check.routing
                    )
                }
                onSend()
            }
            .setNegativeButton(R.string.btn_cancel) { _, _ -> onCancel() }
            .create()
        dialog.setOnCancelListener { onCancel() }
        dialog.show()
        trackHeldDialog(dialog)
    }

    private fun recordVisionCapability(capability: ImageCapability, actualServingProvider: String? = null) { this.session.recordVisionCapability(capability = capability, actualServingProvider = actualServingProvider) }

    /**
     * The conversation/send button (btnSend) was tapped. One button, three roles
     * decided by state:
     *   - a hands-free conversation is live  → STOP it (tap again ends it),
     *   - the input box has text             → SEND it (the up-arrow),
     *   - the AI is busy (generating/reading) → cancel everything,
     *   - otherwise (idle, empty box)        → START hands-free.
     * Reachable from both the click listener and the touch listener (the latter
     * catches taps while the button is disabled during generation/readback).
     */
    private fun onConversationButtonTapped() {
        if (!messageInput?.text.isNullOrEmpty() && parallelChat.blockSendForImageApproval()) return
        if (parallelChat.busy) return
        when {
            isHandsFreeEngaged() -> stopHandsFreeByUser()
            !messageInput?.text.isNullOrEmpty() ->
                prepareTypedTurn(messageInput?.text.toString())
            isAiCurrentlyBusy() -> cancelAllAiActivity("conversation button tap on this screen")
            else -> startHandsFreeByUser()
        }
    }

    private fun startHandsFreeByUser() { this.session.startHandsFreeByUser() }

    private fun stopHandsFreeByUser() { this.session.stopHandsFreeByUser() }

    private fun isAiCurrentlyBusy(): Boolean = this.session.isAiCurrentlyBusy()

    internal fun cancelAllAiActivity(source: String, keepSentReply: Boolean = false) { this.session.cancelAllAiActivity(source = source, keepSentReply = keepSentReply) }

    internal fun sentReplyRunning(): Boolean = this.session.sentReplyRunning()

    internal var replyReadbackEnded: Boolean
        get() = this.session.replyReadbackEnded
        set(value) { this.session.replyReadbackEnded = value }

    private fun cancelAllAiActivityGrouped(source: String, keepSentReply: Boolean = false) { this.session.cancelAllAiActivityGrouped(source = source, keepSentReply = keepSentReply) }

    internal fun stopReadback() { this.session.stopReadback() }

    private fun acquireReadbackKeepAlive() { this.session.acquireReadbackKeepAlive() }

    private fun releaseReadbackKeepAlive() { this.session.releaseReadbackKeepAlive() }

    private val postNotificationsLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { /* result ignored; service runs regardless */ }

    internal fun ensurePostNotificationsPermission() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return
        if (ContextCompat.checkSelfPermission(
                this, Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
        ) return
        try {
            postNotificationsLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        } catch (_: Exception) { /* ignore */ }
    }

    private fun startHandsFreeService() { this.session.startHandsFreeService() }

    internal fun stopHandsFreeService(reason: String) { this.session.stopHandsFreeService(reason = reason) }

    private fun currentCompanionLabel(): String = this.session.currentCompanionLabel()

    private fun fallbackServingProvider(): String = this.session.fallbackServingProvider()

    private fun stampUserIdentity(map: MutableMap<String, Any>) { this.session.stampUserIdentity(map = map) }

    private fun identityNamesNow(rpId: String, glamourId: String): kotlin.Pair<String?, String?> = this.session.identityNamesNow(rpId = rpId, glamourId = glamourId)

    private fun putMessage(message: String, isBot: Boolean) { this.session.putMessage(message = message, isBot = isBot) }

    private fun commitPendingConversationIfNeeded() { this.session.commitPendingConversationIfNeeded() }

    private fun markLastAssistantStreaming() { this.session.markLastAssistantStreaming() }

    private fun attachActiveMemoryAttribution(references: List<ActiveMemoryReference>) { this.session.attachActiveMemoryAttribution(references = references) }

    private var currentTurnReasoning: org.teslasoft.assistant.reasoning.ReasoningStreamAccumulator?
        get() = this.session.currentTurnReasoning
        set(value) { this.session.currentTurnReasoning = value }

    private var currentTurnReasoningObservationActive: Boolean
        get() = this.session.currentTurnReasoningObservationActive
        set(value) { this.session.currentTurnReasoningObservationActive = value }

    private var currentTurnReasoningObserved: kotlinx.coroutines.CompletableDeferred<Unit>?
        get() = this.session.currentTurnReasoningObserved
        set(value) { this.session.currentTurnReasoningObserved = value }

    private var currentProviderUsageAttempt: ProviderUsageAttempt?
        get() = this.session.currentProviderUsageAttempt
        set(value) { this.session.currentProviderUsageAttempt = value }
    private var currentPricingCatalog: Deferred<TokenPricingCatalog>?
        get() = this.session.currentPricingCatalog
        set(value) { this.session.currentPricingCatalog = value }
    private var currentPricingCatalogEndpointFingerprint: String?
        get() = this.session.currentPricingCatalogEndpointFingerprint
        set(value) { this.session.currentPricingCatalogEndpointFingerprint = value }
    private var currentPricingCatalogCompletedAtElapsedMs: AtomicLong?
        get() = replyRun.pricingCatalogCompletedAtElapsedMs
        set(value) { replyRun.pricingCatalogCompletedAtElapsedMs = value }
    private var lastPromptCachingCatalog: PromptCachingCatalogEvidence?
        get() = requestState.lastPromptCachingCatalog
        set(value) { requestState.lastPromptCachingCatalog = value }
    private var pendingProviderUsageSnapshot: ProviderUsageSnapshot?
        get() = this.session.pendingProviderUsageSnapshot
        set(value) { this.session.pendingProviderUsageSnapshot = value }
    private var pendingCompletedPricingCatalog: Deferred<TokenPricingCatalog>?
        get() = this.session.pendingCompletedPricingCatalog
        set(value) { this.session.pendingCompletedPricingCatalog = value }
    private var pendingCompletedPricingCatalogEndpointFingerprint: String?
        get() = this.session.pendingCompletedPricingCatalogEndpointFingerprint
        set(value) { this.session.pendingCompletedPricingCatalogEndpointFingerprint = value }
    private var pendingCompletedPricingCatalogCompletedAtElapsedMs: AtomicLong?
        get() = this.session.pendingCompletedPricingCatalogCompletedAtElapsedMs
        set(value) { this.session.pendingCompletedPricingCatalogCompletedAtElapsedMs = value }

    private var pendingRetryVariants: MutableList<HashMap<String, String>>?
        get() = this.session.pendingRetryVariants
        set(value) { this.session.pendingRetryVariants = value }

    private var pendingRetryOriginal: org.teslasoft.assistant.ui.chat.RegenerationRecovery.Pending?
        get() = this.session.pendingRetryOriginal
        set(value) { this.session.pendingRetryOriginal = value }

    private var pendingRegenerationAwaitsImageJob: Boolean
        get() = this.session.pendingRegenerationAwaitsImageJob
        set(value) { this.session.pendingRegenerationAwaitsImageJob = value }

    private fun mergePendingRetryVariants() { this.session.mergePendingRetryVariants() }

    internal fun settlePendingRegeneration() { this.session.settlePendingRegeneration() }

    /** Startup worker: settles a regeneration saved by a run that ended
     *  before it could. The history is written before the marker is cleared. */
    private fun recoverPendingRegeneration(
        prefs: Preferences,
        chatPreferences: ChatPreferences,
        chatId: String,
        history: ArrayList<HashMap<String, Any>>
    ) {
        // An image still being created settles when it finishes (the screen
        // picks it up in restoreImageGenerationJobState).
        if (ImageGenerationJobRegistry.activeJob(chatId) != null) return
        val pending = org.teslasoft.assistant.ui.chat.RegenerationRecovery
            .decode(prefs.getPendingRegeneration())
        if (pending == null) {
            if (prefs.getPendingRegeneration().isNotEmpty()) prefs.clearPendingRegeneration()
            return
        }
        val changed = when (val outcome = org.teslasoft.assistant.ui.chat.RegenerationRecovery.resolve(history, pending)) {
            is org.teslasoft.assistant.ui.chat.RegenerationRecovery.Outcome.Restore -> {
                history.add(outcome.original)
                true
            }
            is org.teslasoft.assistant.ui.chat.RegenerationRecovery.Outcome.Fold -> {
                // Reconcile a reply the app closed during before it is saved
                // as a version, as the history loader does for every reply.
                MessageCompletionState.reconcileOnLoad(
                    outcome.reply[MessageCompletionState.KEY_STATE]?.toString()
                )?.let {
                    outcome.reply[MessageCompletionState.KEY_STATE] = it
                    outcome.reply[MessageCompletionState.KEY_STATE_DETAIL] = MessageCompletionState.DETAIL_PROCESS_DEATH
                }
                org.teslasoft.assistant.ui.chat.RegenerationRecovery.foldInto(
                    outcome.reply,
                    org.teslasoft.assistant.ui.chat.RegenerationRecovery.historyOf(pending.original),
                    org.teslasoft.assistant.preferences.MessageIdentity.idOf(pending.original)
                )
                true
            }
            org.teslasoft.assistant.ui.chat.RegenerationRecovery.Outcome.Unchanged -> false
        }
        val saved = !changed || chatPreferences.saveChatHistory(
            this, chatId, history, synchronous = true
        ) == ChatStorageHealth.WriteOutcome.OK
        if (saved) prefs.clearPendingRegeneration()
    }

    private fun putRestoredReply(original: HashMap<String, Any>) { this.session.putRestoredReply(original = original) }

    private fun finishPendingRegeneration() { this.session.finishPendingRegeneration() }

    private suspend fun markLastAssistantDone() { this.session.markLastAssistantDone() }

    private suspend fun carryPendingUsageFromEmptyAssistant() { this.session.carryPendingUsageFromEmptyAssistant() }

    private suspend fun attachUsageRecords(
        message: HashMap<String, Any>,
        newRecords: List<TurnUsageRecord>,
        mirrorCompactMetadata: Boolean = true
    ) =
        replyRun.attachUsageRecords(message = message, newRecords = newRecords, mirrorCompactMetadata = mirrorCompactMetadata)

    private suspend fun <T> withAttachmentUsage(requestModel: String, includeId: String, function: UsageFunction, nativePdfs: List<NativePdfPayload> = emptyList(), block: suspend () -> T): T = this.session.withAttachmentUsage(requestModel = requestModel, includeId = includeId, function = function, nativePdfs = nativePdfs, block = block)

    private suspend fun <T> withAuxiliaryTextUsage(requestModel: String, category: UsageCategory, messageId: String?, function: UsageFunction? = null, nativePdfs: List<NativePdfPayload> = emptyList(), block: suspend () -> T): T = this.session.withAuxiliaryTextUsage(requestModel = requestModel, category = category, messageId = messageId, function = function, nativePdfs = nativePdfs, block = block)

    private suspend fun auxiliaryUsageRecord(attempt: ProviderUsageAttempt, pricingDeferred: Deferred<TokenPricingCatalog>, succeeded: Boolean): TurnUsageRecord? = this.session.auxiliaryUsageRecord(attempt = attempt, pricingDeferred = pricingDeferred, succeeded = succeeded)

    private fun includeOwnerMessageId(includeId: String): String? = this.session.includeOwnerMessageId(includeId = includeId)

    /** Copies any usage record still kept only in the messages into the usage
     * log before messages are removed, so removing them never loses it. Opening
     * a chat no longer repairs the log, so every removal does it instead. */
    private fun reconcileUsageBeforeRemoving() {
        val prefs = preferences ?: return
        if (chatStorageUnavailable) return
        val snapshot = messages.map { HashMap(it) }
        lifecycleScope.launch(Dispatchers.IO + kotlinx.coroutines.NonCancellable) {
            UsageLogStore.seed(prefs, snapshot)
        }
    }

    private suspend fun appendUsageLog(category: UsageCategory, messageId: String?, records: List<TurnUsageRecord>, function: UsageFunction? = null) { this.session.appendUsageLog(category = category, messageId = messageId, records = records, function = function) }

    private suspend fun completeUsageRecordFrom(
        snapshot: ProviderUsageSnapshot,
        pricingDeferred: Deferred<TokenPricingCatalog>?,
        pricingEndpointFingerprint: String?,
        pricingCompletedAtElapsedMs: AtomicLong?,
        messageSnapshot: List<Map<String, Any>>?,
        updateCachingEvidence: Boolean = true
    ): TurnUsageRecord = replyRun.completeUsageRecordFrom(
        snapshot, pricingDeferred, pricingEndpointFingerprint, pricingCompletedAtElapsedMs,
        messageSnapshot, updateCachingEvidence
    )

    private suspend fun estimateLastAssistantUsageCl100k(messageSnapshot: List<Map<String, Any>>): TokenCounts =
        replyRun.estimateLastAssistantUsageCl100k(messageSnapshot = messageSnapshot)

    private fun recordRecentChatModel(modelId: String) { this.session.recordRecentChatModel(modelId = modelId) }

    private fun recordLastSuccessfulConfig() { this.session.recordLastSuccessfulConfig() }

    /** Stamp a terminal state onto the last assistant message ONLY if it is
     *  still marked streaming, and persist immediately. No-op otherwise, so it
     *  is safe from any terminal path and never downgrades an already-final
     *  state (e.g. a completion that raced ahead of a late cancellation). */
    private fun finalizeStreamingMessageState(state: String, detail: String?) {
        val last = messages.lastOrNull() ?: return
        if (last["isBot"] != true) return
        if (last[MessageCompletionState.KEY_STATE]?.toString() != MessageCompletionState.STREAMING) return
        last[MessageCompletionState.KEY_STATE] = state
        if (detail != null) last[MessageCompletionState.KEY_STATE_DETAIL] = detail
        // A regeneration that ended in a terminal state still keeps the prior
        // versions: fold this attempt in as the newest version rather than
        // letting the earlier good replies vanish with the failed retry.
        mergePendingRetryVariants()
        saveSettings()
    }

    /**
     * Enforce the invariant that a saved user message never ends with no
     * explanation and no Regenerate target: guarantee the turn ends with a
     * visible, regenerate-able assistant bubble carrying a comprehensible cause,
     * and (for a real problem, never a user stop) record it to the Error Log so
     * a future occurrence self-identifies.
     *
     * If no assistant bubble was ever created (a failure before streaming
     * began), one is created here. An already-completed reply is never
     * downgraded — only a still-streaming reply or a freshly-created empty
     * bubble is stamped.
     */
    internal fun showTerminalFailure(state: String, detail: String, reason: String?, logAsError: Boolean, errorTag: String, errorSummary: String) { this.session.showTerminalFailure(state = state, detail = detail, reason = reason, logAsError = logAsError, errorTag = errorTag, errorSummary = errorSummary) }

    private fun modelFacingContent(message: HashMap<String, Any>): String = this.session.modelFacingContent(message = message)

    private fun conversationTextWithoutIncludePayloads(message: HashMap<String, Any>): String = this.session.conversationTextWithoutIncludePayloads(message = message)

    private suspend fun freezeConversationProjection(canonical: List<CanonicalConversationMessage>, summarizerState: FrozenSummarizerState, selectedModel: String, snapshotPdfs: Boolean = false): FrozenConversationProjection = this.session.freezeConversationProjection(canonical = canonical, summarizerState = summarizerState, selectedModel = selectedModel, snapshotPdfs = snapshotPdfs)

    private suspend fun buildUserMessage(segments: List<RenderedSegment>, cid: String, resolvedPdf: ResolvedPdfCapabilityCheck?, nativePdfs: MutableList<NativePdfPayload>, snapshotPdfs: Boolean = false): ChatMessage = this.session.buildUserMessage(segments = segments, cid = cid, resolvedPdf = resolvedPdf, nativePdfs = nativePdfs, snapshotPdfs = snapshotPdfs)

    private suspend fun nativePdfPayload(include: ChatInclude, file: java.io.File, provider: PdfCapabilityProvider?, cid: String): NativePdfPayload = this.session.nativePdfPayload(include = include, file = file, provider = provider, cid = cid)

    private fun encodeOutboundImage(ref: RenderedImagePart, cid: String): String = this.session.encodeOutboundImage(ref = ref, cid = cid)

    private fun requestMessageIncludes(): List<String?> = this.session.requestMessageIncludes()

    private fun conversationHasFullImages(includesList: List<String?>): Boolean = this.session.conversationHasFullImages(includesList = includesList)

    /**
     * Moves the transcript to follow new content, but only when the user has
     * left it free to do so.
     *
     * An open keyboard means the user is holding a place in the conversation,
     * so nothing automatic moves it while the keyboard is up — a reply
     * arriving or growing included. Their own scrolling still works normally;
     * this only stops the screen from moving on its own.
     *
     * The exception is the moment a send closes the keyboard, where the user
     * has just asked for the reply and the transcript is meant to follow it.
     * Reopening the keyboard while that reply streams locks it again.
     */
    internal fun scroll(mode: Boolean) {
        val keyboardHolding = keyboardInput?.isKeyboardOpen == true && !imeClosingForSend
        if (!disableAutoScroll && !keyboardHolding) {
            val itemCount = adapter?.itemCount ?: 0

            if (mode) {
                autoScrollGate.post(
                    enqueue = { chat?.post(it) },
                    keyboardHolding = { keyboardInput?.isKeyboardOpen == true && !imeClosingForSend }
                ) {
                    if (itemCount > 0) {
                        chat?.scrollToPosition(itemCount - 1)

                        scrollX(itemCount)
                    }
                }
            } else {
                scrollX(itemCount)
            }
        }
    }

    private fun scrollX(itemCount: Int) {
        if (itemCount <= 0) return
        autoScrollGate.post(
            enqueue = { chat?.post(it) },
            keyboardHolding = { keyboardInput?.isKeyboardOpen == true && !imeClosingForSend }
        ) {
            val recycler = chat ?: return@post
            val lastView = recycler.layoutManager?.findViewByPosition(itemCount - 1)
            lastView?.let {
                val scrollDistance = StreamingBubbleScrollPolicy.distance(
                    itemTop = it.top,
                    itemBottom = it.bottom,
                    viewportTop = recycler.paddingTop,
                    viewportBottom = recycler.height - recycler.paddingBottom
                )
                if (scrollDistance > 0) {
                    recycler.scrollBy(0, scrollDistance)
                }
            }
        }
    }

    private suspend fun generateResponse(request: String, shouldPronounce: Boolean, preparedTurn: PreparedRegularTurn? = null, resumedToolTurn: ResumedToolTurn? = null) { this.session.generateResponse(request = request, shouldPronounce = shouldPronounce, preparedTurn = preparedTurn, resumedToolTurn = resumedToolTurn) }

    private suspend fun generateResponseUnsettled(request: String, shouldPronounce: Boolean, preparedTurn: PreparedRegularTurn?, resumedToolTurn: ResumedToolTurn? = null) { this.session.generateResponseUnsettled(request = request, shouldPronounce = shouldPronounce, preparedTurn = preparedTurn, resumedToolTurn = resumedToolTurn) }

    private fun onContextHelperOutcome(failure: org.teslasoft.assistant.preferences.memory.context.HelperFailure?) { this.session.onContextHelperOutcome(failure = failure) }

    /** Shows a waiting helper failure when the reply ends. The pop-up says the
     *  message was sent only when the reply actually finished. */
    internal fun showPendingContextHelperFailure() {
        if (turnFence.isStale()) return
        val failure = pendingContextHelperFailure ?: return
        pendingContextHelperFailure = null
        val delivered = messages.lastOrNull()?.let {
            it["isBot"] == true && it[MessageCompletionState.KEY_STATE] == MessageCompletionState.DONE
        } == true
        runOnUiThread { ContextHelperErrorDialog.show(this, failure, delivered) }
    }

    private fun notifyMemoryDegradedOnce() { this.session.notifyMemoryDegradedOnce() }

    private fun recentTurnsContext(requestMessages: List<ChatMessage> = chatMessages): String = this.session.recentTurnsContext(requestMessages = requestMessages)

    internal fun recordTurnMemoryScope() { this.session.recordTurnMemoryScope() }

    internal fun isVoiceLive(): Boolean = session.isVoiceLive()

    private fun logGenerationError(result: GenErrorResult, e: Throwable, trigger: String, failureSnapshot: org.teslasoft.assistant.util.GenerationFailureSnapshot? = null, providerEvidence: ProviderDiagnosticSnapshot? = null) { this.session.logGenerationError(result = result, e = e, trigger = trigger, failureSnapshot = failureSnapshot, providerEvidence = providerEvidence) }

    /** "on"/"off"/"unknown" — whether the screen was interactive at failure time.
     *  Key signal for the screen-off/Wi-Fi-sleep hypothesis (ERROR_CODES.md E1). */
    private fun screenState(): String = org.teslasoft.assistant.util.DeviceStateDiagnostics.screen(this)

    /** "on"/"off"/"unknown" — battery power-save mode at failure time. */
    private fun powerSaveState(): String = org.teslasoft.assistant.util.DeviceStateDiagnostics.powerSave(this)

    private fun audioDeviceTypeName(type: Int): String = session.audioDeviceTypeName(type = type)

    private fun describeAudioOutputRoute(): String = session.describeAudioOutputRoute()

    private fun logAudioRoute(context: String) { this.session.logAudioRoute(context = context) }

    /** Register the read-only output-route observer. Device add/remove are rare,
     *  decisive events (a Bluetooth headset connecting), so they are always
     *  persisted; the current route is included so the connect and the resulting
     *  route land in one line. Never alters routing. */
    private fun registerAudioRouteDiagnostics() {
        try {
            val am = getSystemService(AUDIO_SERVICE) as AudioManager
            val cb = object : android.media.AudioDeviceCallback() {
                override fun onAudioDevicesAdded(addedDevices: Array<out android.media.AudioDeviceInfo>?) {
                    val names = addedDevices?.map { audioDeviceTypeName(it.type) }?.distinct()
                        ?.joinToString(",")?.ifEmpty { "none" } ?: "none"
                    logVoiceEventAlways("AudioRoute device(s) added: $names; now ${describeAudioOutputRoute()}")
                }
                override fun onAudioDevicesRemoved(removedDevices: Array<out android.media.AudioDeviceInfo>?) {
                    val names = removedDevices?.map { audioDeviceTypeName(it.type) }?.distinct()
                        ?.joinToString(",")?.ifEmpty { "none" } ?: "none"
                    logVoiceEventAlways("AudioRoute device(s) removed: $names; now ${describeAudioOutputRoute()}")
                }
            }
            am.registerAudioDeviceCallback(cb, audioRouteHandler)
            audioRouteCallback = cb
        } catch (e: Throwable) {
            logVoiceEventAlways("AudioRoute diagnostics unavailable: ${e.javaClass.simpleName}")
        }
    }

    /** Detach the read-only output-route observer. Activity-owned, so it must be
     *  released with the Activity instance (called from onDestroy). */
    private fun unregisterAudioRouteDiagnostics() {
        val cb = audioRouteCallback ?: return
        try {
            (getSystemService(AUDIO_SERVICE) as AudioManager).unregisterAudioDeviceCallback(cb)
        } catch (_: Throwable) { /* already gone */ }
        audioRouteCallback = null
    }

    private fun startGenerationNetworkDiagnostics() { this.session.startGenerationNetworkDiagnostics() }

    private fun captureGenerationFailureDiagnostics(): org.teslasoft.assistant.util.GenerationFailureSnapshot = this.session.captureGenerationFailureDiagnostics()

    private fun networkState(): String = this.session.networkState()

    internal fun compactVoiceContext(): String = session.compactVoiceContext()

    internal fun logVoiceFailureSnapshot(code: String, voiceWasLive: Boolean = isVoiceLive()) { this.session.logVoiceFailureSnapshot(code = code, voiceWasLive = voiceWasLive) }

    internal fun playErrorSignal() { this.session.playErrorSignal() }

    private fun playDatabaseWarningSignal() { this.session.playDatabaseWarningSignal() }

    private fun playNoSpeechSignal() { this.session.playNoSpeechSignal() }

    internal fun playTranscriptionDoneSignal() { this.session.playTranscriptionDoneSignal() }

    private suspend fun buildFrozenRegularRequest(conversationProjection: FrozenConversationProjection, loreQuery: String, selectedModel: String, maximumResponseTokens: Int, manualMemoryIds: List<String> = emptyList(), includeModelRules: Boolean = true): FrozenRegularRequest = this.session.buildFrozenRegularRequest(conversationProjection = conversationProjection, loreQuery = loreQuery, selectedModel = selectedModel, maximumResponseTokens = maximumResponseTokens, manualMemoryIds = manualMemoryIds, includeModelRules = includeModelRules)

    private suspend fun regularGPTResponse(shouldPronounce: Boolean, preparedTurn: PreparedRegularTurn? = null, suppressImageTools: Boolean = false) { this.session.regularGPTResponse(shouldPronounce = shouldPronounce, preparedTurn = preparedTurn, suppressImageTools = suppressImageTools) }

    private fun logAuxiliaryProviderFailure(error: Throwable, requestModel: String, function: String) { this.session.logAuxiliaryProviderFailure(error = error, requestModel = requestModel, function = function) }

    private suspend fun applyAutoName(newChatName: String, placeholderName: String): Boolean = this.session.applyAutoName(newChatName = newChatName, placeholderName = placeholderName)

    /**
     * Backup title from the summarizer model, or null when no summarizer is
     * set up or it gave no usable title. Sends only the conversation's text
     * turns and the naming instruction — not this chat's system prompt or
     * images.
     */
    internal suspend fun summarizerChatTitle(namingMessages: List<ChatMessage>): String? {
        val controller = summarizerController ?: return null
        val textOnly = namingMessages.mapNotNull { message ->
            // The plain-text accessor throws for messages with images.
            val text = when (val content = message.messageContent) {
                is com.aallam.openai.api.chat.TextContent -> content.content
                is com.aallam.openai.api.chat.ListContent -> content.content
                    .filterIsInstance<com.aallam.openai.api.chat.TextPart>()
                    .joinToString("\n") { it.text }
                null -> ""
            }.takeIf { it.isNotBlank() } ?: return@mapNotNull null
            val isInstruction = text == org.teslasoft.assistant.util.ChatTitleExtractor.TITLE_INSTRUCTION
            if (message.role == ChatRole.System && !isInstruction) return@mapNotNull null
            ChatMessage(role = message.role, content = text)
        }
        if (textOnly.none { it.role != ChatRole.System }) return null
        return org.teslasoft.assistant.util.ChatTitleExtractor.extract(controller.generateChatTitle(textOnly))
    }

    internal fun pronounce(st: Boolean, message: String) { this.session.pronounce(st = st, message = message) }

    private fun toSpokenText(raw: String): String = session.toSpokenText(raw = raw)

    private fun observeSpeechSelection() { this.session.observeSpeechSelection() }

    private fun speak(message: String, session: Int = readbackSession, selected: TtsVoiceSelection? = null) { this.session.speak(message = message, session = session, selected = selected) }

    private fun finishApiReadback() { this.session.finishApiReadback() }

    internal fun showSpeechFailure(failure: TtsFailure, message: String, session: Int) {
        if (session != readbackSession || isFinishing || isDestroyed) return
        if (failure.kind in setOf(TtsFailureKind.VOICE_DELETED, TtsFailureKind.SOURCE_MISSING, TtsFailureKind.PROFILE_MISSING) &&
            preferences?.getSelectedTtsVoice()?.kind == TtsVoiceKind.API) {
            val token = speechRecoveryGate.begin()
            lifecycleScope.launch {
                val result = TtsSelectionService(this@ChatActivity, preferences!!).reconcile(token, failure)
                token.deliver {
                    result.exceptionOrNull()?.let { error ->
                        (error as? TtsException)?.failure?.let { showSpeechNotice(it, message, session) }
                    }
                }
            }
        } else showSpeechNotice(failure, message, session)
    }

    private fun showSpeechNotice(failure: TtsFailure, message: String, session: Int) {
        if (isFinishing || isDestroyed) return
        val selection = preferences?.getSelectedTtsVoice()
        speechNotice?.dismiss()
        speechNotice = TtsVoiceDialogs.show(this, chatId, failure) {
            if (session == readbackSession && preferences?.getSelectedTtsVoice() == selection) {
                // Retry is an explicit user action and resolves the same still-valid source again.
                if (message.isNotBlank()) {
                    // The existing manual-readback path stops listening before replaying audio.
                    onSpeakClick(message, -1)
                } else {
                    val token = speechRecoveryGate.begin()
                    lifecycleScope.launch {
                        val result = TtsSelectionService(this@ChatActivity, preferences!!).reconcile(token)
                        token.deliver { (result.exceptionOrNull() as? TtsException)?.failure?.let {
                            showSpeechNotice(it, "", readbackSession)
                        } }
                    }
                }
            }
        }
    }

    private fun splitTtsText(text: String, maxLength: Int): List<String> = session.splitTtsText(text = text, maxLength = maxLength)

    private fun findLastUserMessage(): HashMap<String, Any> {
        var lastUserMessage = hashMapOf<String, Any>()

        for (i in messages.size - 1 downTo 0) {
            if (messages[i]["isBot"] == false) {
                lastUserMessage = messages[i]
                break
            }
        }

        return lastUserMessage
    }

    private fun removeLastAssistantMessageIfAvailable() {
        if (messages.isNotEmpty() && messages.size - 1 > 0 && messages[messages.size - 1]["isBot"] == true) {
            // messages.removeAt(messages.size - 1)
            adapter?.removeMessageForRetry(messages.size - 1)
        }

        if (chatMessages.isNotEmpty() && chatMessages.size - 1 > 0 && chatMessages[chatMessages.size - 1].role == Role.Assistant) {
            chatMessages.removeAt(chatMessages.size - 1)
        }
    }

    override fun onSpeakClick(message: String, position: Int) {
        // Tapping the speaker on the message that is CURRENTLY being read means
        // stop, not restart. It used to re-read from the top, so the most
        // natural "be quiet" tap made the readback start over — one face of
        // "I can't stop it from reading back to me".
        if (position != -1 && adapter?.getSpeakingPosition() == position) {
            stopReadback()
            return
        }
        // Manual re-read of a single message via the existing TTS path. This is
        // user-initiated playback, not a hands-free loop readback: it must never
        // re-arm the mic afterwards, so drop the loop's completion gate and any
        // in-flight watchdog before starting.
        handsFreeReadbackExpected = false
        handsFreeReadbackToken++
        // If the loop is currently listening, the re-read would be transcribed
        // as the user's speech — end the loop; the mic button restarts it
        // explicitly when the user wants the conversation back.
        if (handsFreeMode && isRecording) {
            stopHandsFreeLoop("speak button pressed on a message while listening")
            if (preferences?.getEffectiveAudioModel() == "whisper-local") {
                session.cancelOwnedWhisper()
            }
        }
        // Stop any current playback so taps don't pile up.
        stopReadback()
        try { tts?.stop() } catch (_: Exception) { /* ignore */ }
        try { if (mediaPlayer?.isPlaying == true) { mediaPlayer?.stop(); mediaPlayer?.reset() } } catch (_: Exception) { /* ignore */ }
        // Tint the tapped speaker button until playback finishes, so the press
        // is visibly registered even while the audio is still being prepared.
        adapter?.setSpeakingPosition(position)
        // Same backgrounding guard as the auto read-after-reply: a manual re-read
        // is user-initiated playback that should survive leaving the app / screen
        // off. Hands-free is already covered by HandsFreeService, so skip there to
        // avoid a second keep-alive bar.
        if (!handsFreeMode) acquireReadbackKeepAlive()
        // Fresh manual readback → fresh TTS failure budget.
        ttsErrorRetries = 0
        ttsRemainingText = ""
        finalTtsUtteranceId = null
        ttsUtteranceText.clear()
        val spoken = toSpokenText(message)
        session.beginReadback(messages.getOrNull(position)?.takeIf { it["isBot"] == true }, spoken)
        speak(spoken)
    }

    override fun hasParallelUnsaved(position: Int) = parallelChat.unsaved(position)
    override fun pendingParallelImageSlots(position: Int) = parallelChat.pendingImageSlots(position)
    override fun onParallelRetrySave() = parallelChat.retrySave()
    override fun onParallelBrowse(position: Int, slotId: String, versionId: String) {
        disableAutoScroll = true
        parallelChat.browse(position, slotId, versionId)
    }
    override fun onParallelModelBrowse(position: Int, slotId: String, versionId: String) {
        disableAutoScroll = true
        parallelChat.browseModel(position, slotId, versionId)
    }
    override fun onParallelStop(position: Int, slotId: String?) = parallelChat.stop(position, slotId)
    override fun onParallelModelAction(position: Int, slot: String, replace: Boolean) =
        parallelChat.modelAction(position, slot, replace)
    override fun onParallelEdit(target: org.teslasoft.assistant.ui.chat.parallel.ParallelReplyEditTarget, text: String) = parallelChat.editReply(target, text)

    override fun onRetryClick() {
        if (parallelChat.regenerate(messages.lastIndex)) return
        if (org.teslasoft.assistant.ui.chat.setup.ExperimentalSetupGuard.block(this, preferences)) return
        disableAutoScroll = false
        // Keep the reply being regenerated as an alternate version instead of
        // discarding it (owner spec, Aug 16 2026). Snapshot the current last
        // assistant turn's existing version list (or wrap its single current
        // reply) BEFORE it is removed; the regenerated reply is folded in as the
        // newest version once it finishes.
        settlePendingRegeneration()
        val last = messages.lastOrNull()
        val imageRetry = last?.get("message")?.toString()?.startsWith("~file:") == true ||
            (preferences?.getImagineCommandGlobal() == true &&
                ImagineCommand.isImagineAttempt(findLastUserMessage()["message"].toString()))
        pendingRetryMessageId = last?.takeIf { it["isBot"] == true && !imageRetry }
            ?.let { org.teslasoft.assistant.preferences.MessageIdentity.idOf(it) }?.ifBlank { null }
        pendingRetryVariants = if (last != null && last["isBot"] == true) {
            val existing = ChatAdapter.parseVariants(last[ChatAdapter.KEY_VARIANTS]?.toString())
            if (existing.isNotEmpty()) existing
            else mutableListOf(ChatAdapter.snapshotVariant(last))
        } else {
            null
        }
        // Saved before the reply is removed, so a regeneration that never
        // produces a reply (or an app closed mid-way) can put it back. A
        // generated-image reply's file is kept for the same reason.
        pendingRetryOriginal = if (pendingRetryVariants != null) {
            org.teslasoft.assistant.ui.chat.RegenerationRecovery.pendingFor(
                messages,
                replyKeepsId = pendingRetryMessageId != null
            )
        } else {
            null
        }
        pendingRetryOriginal?.let {
            preferences?.commitPendingRegeneration(org.teslasoft.assistant.ui.chat.RegenerationRecovery.encode(it))
        }

        removeLastAssistantMessageIfAvailable()
        saveSettings()

        val message = findLastUserMessage()
        // Image attachments now ride as structured includes on the user
        // message record; a retry re-sends the same message and includes
        // via the normal send path — no legacy [image]/[imageType] fields
        // to unpack here.
        parseMessage(message["message"].toString(), false)
    }

    override fun onRegenerate(position: Int) {
        if (parallelChat.regenerate(position)) return
        if (org.teslasoft.assistant.ui.chat.setup.ExperimentalSetupGuard.block(this, preferences)) return
        if (position < 0 || position >= messages.size) return
        if (messages[position]["isBot"] != true) {
            // Retry on the last message, which has no reply: sends it again, once, on request.
            if (position == messages.lastIndex && !isAiCurrentlyBusy()) {
                adapter?.setTrailingUserRetry(false)
                withResummarizeDecision(position) { onRetryClick() }
            }
            return
        }
        // Adapter rows explain this with an anchored popup. Keep this guard so
        // stale/recycled UI or any future caller can never bypass the history lock.
        if (regenerateLockKind(position) != null) return

        // The latest turn just adds a version (Stage 1) — nothing follows it, so
        // there is nothing to discard and no warning is needed.
        if (position == messages.size - 1) {
            withResummarizeDecision(position) { onRetryClick() }
            return
        }

        // An earlier turn: regenerating here discards everything after it, so
        // confirm the branch first (owner spec, Aug 16 2026, exact wording).
        MaterialAlertDialogBuilder(this, R.style.App_MaterialAlertDialog)
            .setTitle(R.string.branch_regenerate_title)
            .setMessage(R.string.branch_regenerate_body)
            .setNegativeButton(R.string.cancel, null)
            .setPositiveButton(R.string.branch_regenerate_confirm) { _, _ ->
                // Record-only truncation (files preserved), then the turn at
                // this position is the last one, so the normal regenerate path
                // applies and keeps this turn's version history.
                withResummarizeDecision(position) {
                    if (parallelChat.busy) return@withResummarizeDecision
                    val boundary = preferences?.getManualCompactionBoundary() ?: 0
                    if (position < boundary) {
                        preferences?.setCompactionStale(true)
                        pendingRecompactBoundary = boundary
                    }
                    truncateAfter(position)
                    onRetryClick()
                }
            }
            .show()
    }

    /**
     * Remove every message after [index] from the visible thread and the
     * model-facing projection, and persist the shortened history. Record-only,
     * by owner spec (Aug 16 2026): a truncated message that referenced a
     * generated image or an uploaded attachment loses only that reference — the
     * stored file keeps its independent lifetime and is never deleted here.
     */
    @SuppressLint("NotifyDataSetChanged")
    private fun truncateAfter(index: Int) {
        if (index < 0 || index >= messages.size - 1) return
        reconcileUsageBeforeRemoving()
        val end = messages.size
        messages.subList(index + 1, end).clear()
        realignCondensedBoundaries(index + 1, end)
        // Rebuild the projections to the shortened thread before rebinding so
        // the adapter never reads a selection slot that no longer exists.
        syncChatProjection()
        adapter?.notifyDataSetChanged()
        saveSettings()
    }

    /**
     * Make the response version currently displayed on the turn at [position]
     * its canonical one (owner spec, Aug 16 2026). On the latest turn nothing
     * follows it, so the switch is silent. On an earlier turn this changes the
     * causal branch, so it confirms ("Make Current Response?") and then discards
     * every message after that turn.
     */
    override fun onMakeVersionCurrent(position: Int) {
        if (parallelChat.busy) return
        if (position < 0 || position >= messages.size) return
        if (condensedRegenerationLockKind(position) == CondensedRegenerationLock.Kind.COMPACTION) return
        val msg = messages[position]
        if (msg["isBot"] != true) return
        val variants = ChatAdapter.parseVariants(msg[ChatAdapter.KEY_VARIANTS]?.toString())
        if (variants.size < 2) return
        val canonical = msg[ChatAdapter.KEY_CANONICAL_VARIANT]?.toString()?.toIntOrNull()
            ?: (variants.size - 1)
        val display = msg[ChatAdapter.KEY_DISPLAY_VARIANT]?.toString()?.toIntOrNull() ?: canonical
        if (display == canonical || display !in variants.indices) return

        if (position == messages.size - 1) {
            // Newest turn: nothing after it to destroy, so switch silently.
            changeCanonicalVersion(position, display, discardFollowing = false)
            return
        }

        MaterialAlertDialogBuilder(this, R.style.App_MaterialAlertDialog)
            .setTitle(R.string.make_current_title)
            .setMessage(R.string.make_current_body)
            .setNegativeButton(R.string.cancel, null)
            .setPositiveButton(R.string.make_current_confirm) { _, _ ->
                changeCanonicalVersion(position, display, discardFollowing = true)
            }
            .show()
    }

    private fun changeCanonicalVersion(position: Int, display: Int, discardFollowing: Boolean) {
        val before = org.teslasoft.assistant.util.summarizer.SummarySections
            .fromJson(preferences?.getSummarySections().orEmpty())
        summarySourceChangePending = true
        lifecycleScope.launch {
            summarizerController?.cancelSummarizingAndWait()
            if (parallelChat.busy) { summarySourceChangePending = false; return@launch }
            val boundary = preferences?.getManualCompactionBoundary() ?: 0
            promoteVersionAt(position, display)
            if (discardFollowing) truncateAfter(position)
            finishSummarySourceChange(before)
            if (position < boundary) {
                preferences?.setCompactionStale(true)
                askToRecompactAfterDelete(boundary, sourceChanged = true)
            }
        }
    }

    /** Make version [index] of the turn at [position] canonical: mirror it into
     *  the message's top-level fields, rebuild the model projection so context
     *  uses it, and persist. The pager rebinds, so its icon flips to the
     *  check_circle placeholder. */
    private fun promoteVersionAt(position: Int, index: Int) {
        if (position < 0 || position >= messages.size) return
        val msg = messages[position]
        val variants = ChatAdapter.parseVariants(msg[ChatAdapter.KEY_VARIANTS]?.toString())
        if (index !in variants.indices) return
        msg[ChatAdapter.KEY_CANONICAL_VARIANT] = index.toString()
        msg[ChatAdapter.KEY_DISPLAY_VARIANT] = index.toString()
        ChatAdapter.applyVariant(msg, variants[index])
        rebuildModelProjection()
        adapter?.notifyItemChanged(position)
        saveSettings()
    }

    override fun onBookmarkToggle(position: Int) {
        messages.getOrNull(position)?.let(bookmarkActions::onBookmarkMenu)
    }

    /** Shows Chat Bookmarks for this chat (the chat list's bookmark star). */
    internal fun openChatBookmarks() {
        if (chatStartupComplete && !chatStorageUnavailable) bookmarkActions.openScreen(null)
    }

    override fun onBookmarkTapped(position: Int) {
        messages.getOrNull(position)?.let(bookmarkActions::onBookmarkTapped)
    }

    /** Bookmark titles, notes and the Chat Bookmarks page (ChatBookmarkActions). */
    private val bookmarkActionsHolder = lazy { ChatBookmarkActions(this, object : ChatBookmarkActions.Host {
        override val messages get() = this@ChatActivity.messages
        override fun canChangeBookmarks() = !chatStorageUnavailable && !deletingChat
        override fun saveBookmarks() =
            saveSettings(synchronous = true, bookmarkChanged = true) == ChatStorageHealth.WriteOutcome.OK
        override fun onBookmarksChanged(message: Map<String, Any>?) {
            val position = message?.let { changed -> messages.indexOfFirst { it === changed } } ?: -1
            if (position >= 0) adapter?.notifyItemChanged(position)
            else messages.forEachIndexed { index, it -> if (MessageBookmarks.isBookmarked(it)) adapter?.notifyItemChanged(index) }
            bookmarkNavigation?.refresh()
        }
        override fun showBookmark(entry: org.teslasoft.assistant.ui.chat.ChatBookmarkList.Entry) {
            val position = messages.indexOfFirst { it === entry.message }
            if (position < 0) return
            if (entry.slot != null) {
                val group = org.teslasoft.assistant.preferences.ModelBookmarks.group(entry.message) ?: return
                val slot = group.slots.firstOrNull { it.slotId == entry.slot } ?: return
                if (slot.slotId != group.foregroundSlotId) parallelChat.browse(position, slot.slotId, slot.foregroundVersionId)
            }
            bookmarkNavigation?.show(position)
        }
        override fun showMessage(message: HashMap<String, Any>) {
            val position = messages.indexOfFirst { it === message }
            if (position >= 0) bookmarkNavigation?.show(position)
        }
        override fun asksForDetails() = Preferences.getPreferences(this@ChatActivity, "").getBookmarkDetails()
    }) }
    private val bookmarkActions: ChatBookmarkActions by bookmarkActionsHolder

    override fun onVisibilityToggle(position: Int) {
        if (chatStorageUnavailable || deletingChat) return
        val message = messages.getOrNull(position) ?: return
        val saved = MessageVisibility.toggleAndSave(message) {
            saveSettings(synchronous = true) == ChatStorageHealth.WriteOutcome.OK
        }
        adapter?.notifyItemChanged(position)
        if (!saved) {
            restoreStoredHistoryAfterFailedSave()
            Toast.makeText(this, R.string.message_save_failed, Toast.LENGTH_LONG).show()
            return
        }
        // What the AI reads changed: the same path as an edit, so a summary
        // in progress is cancelled and the request projection is rebuilt.
        onMessageEdited()
    }

    /**
     * Android may report a failed commit after already updating the
     * process-local preferences map. Once the in-memory messages are rolled
     * back, saving them again puts the restored history into that map too,
     * so reopening the chat in this process cannot load the failed change.
     */
    private fun restoreStoredHistoryAfterFailedSave() {
        saveSettings(synchronous = true)
    }

    /** Show All: every hidden message whose visibility can still change. */
    private fun confirmShowAllHiddenMessages() {
        val targets = adapter?.changeableHiddenMessages().orEmpty()
        if (targets.isEmpty()) return
        UnhideAllMessagesDialog.show(this, targets.size) {
            if (chatStorageUnavailable || deletingChat) return@show
            val saved = MessageVisibility.showAllAndSave(targets) {
                saveSettings(synchronous = true) == ChatStorageHealth.WriteOutcome.OK
            }
            adapter?.notifyDataSetChanged()
            if (!saved) {
                restoreStoredHistoryAfterFailedSave()
                Toast.makeText(this, R.string.message_save_failed, Toast.LENGTH_LONG).show()
                return@show
            }
            onMessageEdited()
        }
    }

    override fun onResponseVersionChanged() {
        // Browsing is display-only: persist the pager position so it survives a
        // reopen, but never truncate history or rebuild the model projection —
        // the canonical version the conversation uses is unchanged.
        saveSettings()
    }

    override fun onTokenEstimateStored() {
        saveSettings()
    }

    private fun syncChatProjection() { this.session.syncChatProjection() }

    override fun onMessageEdited() {
        // Capture before projection readers reconcile away the evidence of this edit.
        val before = org.teslasoft.assistant.util.summarizer.SummarySections
            .fromJson(preferences?.getSummarySections().orEmpty())
        summarySourceChangePending = true
        lifecycleScope.launch {
            summarizerController?.cancelSummarizingAndWait()
            finishSummarySourceChange(before)
        }
    }

    private fun finishSummarySourceChange(
        before: List<org.teslasoft.assistant.util.summarizer.SummarySections.Section>
    ) {
        syncChatProjection()
        if (!askToResummarizeEditedSection(before)) {
            summarySourceChangePending = false
            summarizerCycle()
        }
    }

    /**
     * After an edit changed messages a summary section was written from,
     * decides whether that section is rewritten (owner ruling, Oct 4 2026):
     * "always resummarize" on, or this chat's remembered choice, answers
     * without asking; otherwise "Resummarize Conversation Section?" asks.
     * True when the question was shown (it then starts summarizing itself).
     */
    private fun askToResummarizeEditedSection(
        before: List<org.teslasoft.assistant.util.summarizer.SummarySections.Section>
    ): Boolean {
        val prefs = preferences ?: return false
        if (!prefs.getChatUseSummarizer()) return false
        val sources = summarizerSnapshot()?.sources() ?: return false
        val reconciled = org.teslasoft.assistant.util.summarizer.SummarySections.reconcile(before, sources).sections
        val affected = org.teslasoft.assistant.util.summarizer.SummarySections.newlyAffected(before, reconciled)
        if (affected.isEmpty()) return false
        val affectedIds = affected.map { it.id }.toSet()
        val known = resummarizeAnswer(prefs)
        if (known != null) {
            saveResummarizeAnswer(prefs, affectedIds, known, asked = false)
            return false
        }
        showResummarizeDialog(prefs, affected.first(), sources) { yes ->
            saveResummarizeAnswer(prefs, affectedIds, yes, asked = true)
            summarySourceChangePending = false
            refreshSummarizerIcons()
            summarizerCycle()
        }
        return true
    }

    /**
     * Regenerating a reply a summary section was written from asks the same
     * question first (owner ruling, Oct 4 2026), then runs [proceed]. A reply
     * outside every section regenerates without asking.
     */
    private fun withResummarizeDecision(position: Int, proceed: () -> Unit) {
        summarySourceChangePending = true
        lifecycleScope.launch {
            summarizerController?.cancelSummarizingAndWait()
            fun continueChange() {
                proceed()
                summarySourceChangePending = false
            }
            val prefs = preferences
            val messageId = messages.getOrNull(position)
                ?.let { org.teslasoft.assistant.preferences.MessageIdentity.idOf(it) }.orEmpty()
            if (prefs == null || !prefs.getChatUseSummarizer() || messageId.isBlank()) {
                continueChange()
                return@launch
            }
            val sections = org.teslasoft.assistant.util.summarizer.SummarySections.fromJson(prefs.getSummarySections())
            val affected = sections.filter { messageId in it.messageIds || messageId in it.contextIds }
            if (affected.isEmpty()) {
                continueChange()
                return@launch
            }
            val ids = affected.map { it.id }.toSet()
            val known = resummarizeAnswer(prefs)
            if (known != null) {
                saveResummarizeAnswer(prefs, ids, known, asked = false)
                continueChange()
                return@launch
            }
            val sources = summarizerSnapshot()?.sources().orEmpty()
            showResummarizeDialog(prefs, affected.first(), sources) { yes ->
                saveResummarizeAnswer(prefs, ids, yes, asked = true)
                continueChange()
            }
        }
    }

    /** True/false when the answer is already known (the "always resummarize"
     *  setting, then this chat's remembered choice); null to ask. */
    private fun resummarizeAnswer(prefs: Preferences): Boolean? = when {
        prefs.getSummarizerAlwaysResummarize() -> true
        prefs.getSummaryResummarizeChoice() == "yes" -> true
        prefs.getSummaryResummarizeChoice() == "no" -> false
        else -> null
    }

    /**
     * Yes rewrites the sections from their current messages; No keeps their
     * text, marked on the Summary screen as written before the messages
     * changed. An answer given in the dialog also rewrites a section whose
     * text the user wrote; an automatic answer never replaces the user's own
     * wording (that section stays marked, with Rewrite Summary).
     */
    private fun saveResummarizeAnswer(
        prefs: Preferences,
        affectedIds: Set<String>,
        yes: Boolean,
        asked: Boolean
    ) {
        val sources = summarizerSnapshot()?.sources()
        val live = if (sources != null) {
            org.teslasoft.assistant.util.summarizer.SummarySectionStore.load(prefs, sources) ?: return
        } else {
            org.teslasoft.assistant.util.summarizer.SummarySections.fromJson(prefs.getSummarySections())
        }
        val updated = live.map {
            when {
                it.id !in affectedIds -> it
                yes && asked -> it.copy(edited = false, legacy = false, kept = false, needsUpdate = true)
                yes -> it.copy(kept = false, needsUpdate = true)
                else -> it.copy(kept = true)
            }
        }
        org.teslasoft.assistant.util.summarizer.SummarySectionStore.save(prefs, updated)
    }

    private fun showResummarizeDialog(
        prefs: Preferences,
        section: org.teslasoft.assistant.util.summarizer.SummarySections.Section,
        sources: List<org.teslasoft.assistant.util.summarizer.SummarySections.SourceMessage>,
        onAnswer: (yes: Boolean) -> Unit
    ) {
        val range = org.teslasoft.assistant.util.summarizer.SummarySections.timeSpan(section, sources)
            ?.let { (start, end) -> org.teslasoft.assistant.util.summarizer.SummarySectionTime.format(start, end) }
            ?: getString(R.string.summary_section_time_unknown)
        val view = layoutInflater.inflate(R.layout.view_dialog_resummarize_section, null)
        val remember = view.findViewById<com.google.android.material.checkbox.MaterialCheckBox>(
            R.id.check_resummarize_remember
        )
        val dialog = MaterialAlertDialogBuilder(this, R.style.App_MaterialAlertDialog)
            .setTitle(R.string.summary_section_resummarize_title)
            .setMessage(getString(R.string.summary_section_resummarize_body, range))
            .setView(view)
            .setCancelable(false)
            .create()
        fun answer(yes: Boolean) {
            dialog.dismiss()
            if (remember.isChecked) prefs.setSummaryResummarizeChoice(if (yes) "yes" else "no")
            onAnswer(yes)
        }
        view.findViewById<MaterialButton>(R.id.btn_dialog_destructive_action).apply {
            setText(R.string.no)
            setOnClickListener { answer(false) }
        }
        view.findViewById<MaterialButton>(R.id.btn_dialog_primary_action).apply {
            setText(R.string.yes)
            setOnClickListener { answer(true) }
        }
        dialog.show()
    }

    override fun onMessageDeleteRequested(position: Int) {
        val target = messages.getOrNull(position) ?: return
        val actions = layoutInflater.inflate(R.layout.dialog_message_delete_actions, null)
        val dialog = MaterialAlertDialogBuilder(this, R.style.App_MaterialAlertDialog)
            .setTitle(R.string.message_tail_delete_title)
            .setMessage(R.string.message_tail_delete_body)
            .setView(actions)
            .create()
        actions.findViewById<View>(R.id.message_delete_cancel).setOnClickListener { dialog.dismiss() }
        actions.findViewById<View>(R.id.message_delete_keep).setOnClickListener {
            dialog.dismiss()
            deleteMessageRange(target, deleteFollowing = false)
        }
        actions.findViewById<View>(R.id.message_delete_all).setOnClickListener {
            dialog.dismiss()
            deleteMessageRange(target, deleteFollowing = true)
        }
        dialog.show()
    }

    @SuppressLint("NotifyDataSetChanged")
    private fun deleteMessageRange(target: HashMap<String, Any>, deleteFollowing: Boolean) {
        if (chatStorageUnavailable || deletingChat) return
        val targetId = org.teslasoft.assistant.preferences.MessageIdentity.idOf(target)
        holdSavesForDeletion = true
        try {
            // Nothing here waits: the work stopped below winds down in the
            // background and can no longer change this conversation.
            retireRunningWorkForDeletion()
            val compactedBefore = preferences?.getManualCompactionBoundary() ?: 0
            val currentPosition = messages.indexOfFirst { if (targetId.isBlank()) it === target else org.teslasoft.assistant.preferences.MessageIdentity.idOf(it) == targetId }
            if (currentPosition >= 0) {
                val end = if (deleteFollowing) messages.size else currentPosition + 1
                reconcileUsageBeforeRemoving()
                val removed = ArrayList(messages.subList(currentPosition, end))
                // Their recorded usage now lives only in the usage log.
                keepUsageOfDeletedRows(org.teslasoft.assistant.preferences.ChatHistoryWriteOrder.snapshotOf(removed))
                parallelChat.keepDeletedGroups(removed)
                messages.subList(currentPosition, end).clear()
                realignCondensedBoundaries(currentPosition, end)
                syncChatProjection()
                // The list on screen must learn of the removal before its next
                // layout or prefetch, or it asks for rows that no longer exist.
                adapter?.notifyDataSetChanged()
                selectionMode.exit()
                askToRecompactAfterDelete(compactedBefore)
            }
        } finally {
            holdSavesForDeletion = false
        }
        // Gallery records and generated image files have independent lifetimes.
        // Confirmed deletions stay deleted: the save runs off the main thread
        // and is retried until it, or a newer save, succeeds.
        saveSettingsInBackground()
        restartSummarizerAfterDeletion()
    }

    private fun keepUsageOfDeletedRows(rows: List<Map<String, Any>>) =
        replyRun.keepUsageOfDeletedRows(rows = rows)

    /** Resumes summary updates once the cancelled one has stopped. */
    private fun restartSummarizerAfterDeletion() {
        lifecycleScope.launch {
            summarizerController?.cancelSummarizingAndWait()
            summarizerCycle()
        }
    }

    private fun retireRunningWorkForDeletion() { this.session.retireRunningWorkForDeletion() }

    internal fun applyCancelledReplyPlan(plan: org.teslasoft.assistant.ui.chat.CancelledReplyTerminal.Plan) { this.session.applyCancelledReplyPlan(plan = plan) }

    /**
     * Deleting messages that were already compacted leaves compacted text
     * that still describes them, so the chat asks (owner ruling, Oct 4
     * 2026): "Recompact Conversation?" with Edit Summary, No, and Yes. Yes
     * compacts the remaining messages up to the marker again from scratch;
     * Edit Summary opens the Compaction Summary screen to fix the text by
     * hand; No keeps the text. Until it is rewritten or saved, the
     * Compaction Summary screen notes that the messages changed.
     */
    internal fun askToRecompactAfterDelete(compactedBefore: Int, sourceChanged: Boolean = false) {
        val prefs = preferences ?: return
        if (prefs.getChatUseSummarizer()) return
        val compactedAfter = prefs.getManualCompactionBoundary()
        if (compactedBefore <= 0 || compactedAfter <= 0 ||
            (!sourceChanged && compactedAfter >= compactedBefore)
        ) return
        if (prefs.getSummarizerSummary().isBlank()) return
        if (isFinishing || isDestroyed) return
        MaterialAlertDialogBuilder(this, R.style.App_MaterialAlertDialog)
            .setTitle(R.string.compaction_recompact_after_delete_title)
            .setCancelable(false)
            .setNeutralButton(R.string.compaction_edit_summary) { _, _ ->
                prefs.setCompactionStale(true)
                openConversationSummary()
            }
            .setNegativeButton(R.string.no) { _, _ ->
                prefs.setCompactionStale(true)
            }
            .setPositiveButton(R.string.yes) { _, _ ->
                prefs.setCompactionStale(true)
                val snapshot = summarizerSnapshot() ?: return@setPositiveButton
                val boundary = prefs.getManualCompactionBoundary().coerceAtMost(snapshot.entries.size)
                if (boundary <= 0) return@setPositiveButton
                startManualCompaction(snapshot.copy(entries = snapshot.entries.take(boundary)), fromScratch = true)
            }
            .show()
    }

    /** Shrinks the summary bookmark, manual compaction marker, and both
     *  regeneration locks by the removed stored messages [start, end) each
     *  one covered, so the first message after a boundary is not skipped. */
    private fun realignCondensedBoundaries(start: Int, end: Int) {
        val prefs = preferences ?: return
        fun realigned(boundary: Int): Int =
            CondensedBoundaryRealignment.afterRangeRemoval(boundary, start, end)

        val folded = prefs.getSummarizerFoldedCount()
        if (realigned(folded) != folded) prefs.setSummarizerFoldedCount(realigned(folded))
        val manualBoundary = prefs.getManualCompactionBoundary()
        if (realigned(manualBoundary) != manualBoundary) {
            prefs.setManualCompactionBoundary(realigned(manualBoundary))
        }
        val summaryLock = prefs.getSummaryRegenerationLockBoundary()
        if (realigned(summaryLock) != summaryLock) {
            prefs.setSummaryRegenerationLockBoundary(realigned(summaryLock))
        }
        val compactionLock = prefs.getCompactionRegenerationLockBoundary()
        if (realigned(compactionLock) != compactionLock) {
            prefs.setCompactionRegenerationLockBoundary(realigned(compactionLock))
        }
        realignCompactionVersions((start until end).toList())
        refreshManualCompactionMarker()
        refreshSummarizerIcons()
    }

    /** Shrinks every compaction version tab's coverage by the removed stored
     *  messages at [positions] (indexes from before the removal), the same
     *  way as the compaction marker, so Use This Summary and Redo This
     *  Summary keep covering the right messages. */
    private fun realignCompactionVersions(positions: List<Int>) {
        val prefs = preferences ?: return
        if (positions.isEmpty()) return
        val json = prefs.getCompactionVersions()
        if (json.isBlank()) return
        val versions = org.teslasoft.assistant.util.summarizer.CompactionVersions.fromJson(json)
        val realigned = org.teslasoft.assistant.util.summarizer.CompactionVersions
            .afterPositionsRemoved(versions, positions)
        if (realigned != versions) {
            prefs.setCompactionVersions(
                org.teslasoft.assistant.util.summarizer.CompactionVersions.toJson(realigned)
            )
        }
    }

    override fun onMessageDeleted() {
        syncChatProjection()
    }

    override fun onIncludeEdit(includeId: String) {
        findIncludeById(includeId)?.let(::editInclude)
    }

    override fun onIncludeRemove(includeId: String, onRemoved: (() -> Unit)?) {
        requestIncludeRemoval(includeId, onRemoved)
    }

    override fun onIncludeReattach(include: ChatInclude) {
        if (!include.canReattach()) return
        val owners = messages.filter { row -> includesOf(row).any { it.id == include.id } }
        if (owners.size != 1 || pendingIncludes.any { it.id == include.id }) return
        val latest = includesOf(owners.single()).singleOrNull { it.id == include.id } ?: return
        if (latest != include) return
        artifactJobs.remove(include.id)?.cancel()
        updateInclude(latest.reattached())
    }

    override fun onIncludeCondense(includeId: String) {
        findIncludeById(includeId)?.let(::condenseInclude)
    }

    override fun onBulkSelectionChanged(position: Int, selected: Boolean) {
        selectionMode.onSelectionChanged(position, selected)
    }

    private fun openAIMissing(feature: String, prompt: String) {
        restoreUIState()

        val message = when(feature) {
            "tts" -> "OpenAI text-to-speech"
            "whisper" -> "Whisper speech recognition"
            else -> "this OpenAI"
        }

        MaterialAlertDialogBuilder(
            this,
            R.style.App_MaterialAlertDialog
        )
            .setTitle("OpenAI API endpoint missing")
            .setMessage("To use $message, you need to add OpenAI API endpoint first. Would you like to add OpenAI endpoint now?")
            .setPositiveButton(R.string.yes) { _, _ -> requestAddApiEndpoint(feature, prompt) }
            .setNegativeButton(R.string.no) { _, _ -> onCancelOpenAIAction(feature) }
            .show()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        // Pending image attachments survive a config change through the
        // per-chat pending_includes preference (loadPendingIncludes), not
        // through the instance-state bundle, so there is nothing image-side
        // to write here anymore.
        outState.putBoolean(STATE_EXPLICIT_IMAGINE_DRAFT, explicitImagineDraft)
        super.onSaveInstanceState(outState)
    }

    private fun onRestoredState(savedInstanceState: Bundle?) {
        explicitImagineDraft =
            savedInstanceState?.getBoolean(STATE_EXPLICIT_IMAGINE_DRAFT, false) == true
    }

    private fun requestAddApiEndpoint(feature: String, prompt: String) {
        val apiEndpointDialog: EditApiEndpointDialogFragment = EditApiEndpointDialogFragment.newInstance(
            "",
            "OpenAI",
            "https://api.openai.com/v1/",
            "",
            ApiEndpointObject.DEFAULT_CHAT_ENDPOINT,
            ApiEndpointObject.AUTH_BEARER,
            ApiEndpointObject.DEFAULT_MODEL,
            ApiEndpointObject.DEFAULT_TEMPERATURE,
            ApiEndpointObject.DEFAULT_TOP_P,
            ApiEndpointObject.DEFAULT_FREQUENCY_PENALTY,
            ApiEndpointObject.DEFAULT_PRESENCE_PENALTY,
            ApiEndpointObject.DEFAULT_MAX_TOKENS,
            "",
            "",
            -1
        )
        apiEndpointDialog.setListener(object : EditApiEndpointDialogFragment.StateChangesListener {
            override fun onAdd(apiEndpoint: ApiEndpointObject) {
                apiEndpointPreferences?.setApiEndpoint(this@ChatActivity, apiEndpoint)
                openAIKey = apiEndpoint.apiKey

                val configOpenAI = OpenAIConfig(
                    token = openAIKey.toString(),
                    logging = LoggingConfig(LogLevel.None, Logger.Simple),
                    timeout = Timeout(socket = 30.seconds),
                    organization = null,
                    headers = emptyMap(),
                    host = OpenAIHost(apiEndpoint.host),
                    proxy = null,
                    retry = RetryStrategy(maxRetries = 0)
                )
                openAIAI = OpenAI(configOpenAI)
                onOpenAIAction(feature, prompt)
            }

            override fun onError(message: String, position: Int) {
                apiEndpointDialog.show(supportFragmentManager, "EditApiEndpointDialogFragment")
            }

            override fun onCancel(position: Int) {
                onCancelOpenAIAction(feature)
            }
        })
        apiEndpointDialog.show(supportFragmentManager, "EditApiEndpointDialogFragment")
    }

    private fun onCancelOpenAIAction(feature: String) {
        // No cleanup is required for the remaining speech-only branches.
    }

    private fun onOpenAIAction(feature: String, prompt: String) {
        when (feature) {
            "tts" -> speak(toSpokenText(prompt))
            "whisper" -> handleWhisperSpeechRecognition()
        }
    }

    @SuppressLint("NotifyDataSetChanged")
    private fun deleteSelectedMessages() {
        val selected = selectionMode.entries.indices.filter { selectionMode.isSelected(it) }
        if (selected.isEmpty()) return
        if (selected.size == 1) {
            onMessageDeleteRequested(selected.first())
            return
        }
        MaterialAlertDialogBuilder(this, R.style.App_MaterialAlertDialog)
            .setTitle("Delete selected messages")
            .setMessage("Are you sure you want to delete selected messages?")
            .setPositiveButton("Delete") { _, _ ->
                if (chatStorageUnavailable || deletingChat) return@setPositiveButton
                // Deleting stops Parallel Responses and a running summary update
                // without waiting (see deleteMessageRange), then removes and
                // realigns at once.
                holdSavesForDeletion = true
                try {
                    parallelChat.abandonForDeletion()
                    summarizerController?.cancelSummarizing()
                    deleteBulkSelection()
                } finally {
                    holdSavesForDeletion = false
                }
                // Covers every change made while settling, off the main thread.
                saveSettingsInBackground()
                restartSummarizerAfterDeletion()
            }
            .setNegativeButton("Cancel") { _, _ -> }
            .show()
    }

    @SuppressLint("NotifyDataSetChanged")
    private fun deleteBulkSelection() {
        reconcileUsageBeforeRemoving()
        val foldedBefore = preferences?.getSummarizerFoldedCount() ?: 0
        val manualBoundaryBefore =
            preferences?.getManualCompactionBoundary() ?: 0
        val summaryLockBefore =
            preferences?.getSummaryRegenerationLockBoundary() ?: 0
        val compactionLockBefore =
            preferences?.getCompactionRegenerationLockBoundary() ?: 0
        // §12 cleanup: note the generated-image files the selected
        // messages reference before they are removed.
        val deletedImageHashes = GeneratedImageFiles.referencedHashes(
            messages.filterIndexed { index, _ ->
                selectionMode.isSelected(index)
            }
        )
        var removedBeforeBookmark = 0
        var removedBeforeManualBoundary = 0
        var removedBeforeSummaryLock = 0
        var removedBeforeCompactionLock = 0
        val removedPositions = ArrayList<Int>()
        val removedRows = messages.filterIndexed { index, _ -> selectionMode.isSelected(index) }
        // Their recorded usage now lives only in the usage log.
        keepUsageOfDeletedRows(org.teslasoft.assistant.preferences.ChatHistoryWriteOrder.snapshotOf(removedRows))
        parallelChat.keepDeletedGroups(removedRows)
        var pos = 0
        var p = 0
        while (pos < selectionMode.entries.size) {
            if (selectionMode.isSelected(pos)) {
                // Bulk delete bypasses ChatPreferences.deleteMessage,
                // so the fold-in bookmark is realigned here the same
                // way: one step per removed already-folded message.
                if (pos < foldedBefore) removedBeforeBookmark++
                if (pos < manualBoundaryBefore) {
                    removedBeforeManualBoundary++
                }
                if (pos < summaryLockBefore) removedBeforeSummaryLock++
                if (pos < compactionLockBefore) removedBeforeCompactionLock++
                removedPositions.add(pos)
                messages.removeAt(pos - p)
                p++
            }

            pos++
        }
        // Confirmed deletions stay deleted: saved off the main thread and
        // retried until that save, or a newer one, succeeds.
        saveSettingsInBackground()
        if (removedBeforeBookmark > 0) {
            preferences?.setSummarizerFoldedCount(foldedBefore - removedBeforeBookmark)
        }
        if (removedBeforeManualBoundary > 0) {
            preferences?.setManualCompactionBoundary(
                manualBoundaryBefore - removedBeforeManualBoundary
            )
        }
        if (removedBeforeSummaryLock > 0) {
            preferences?.setSummaryRegenerationLockBoundary(
                summaryLockBefore - removedBeforeSummaryLock
            )
        }
        if (removedBeforeCompactionLock > 0) {
            preferences?.setCompactionRegenerationLockBoundary(
                compactionLockBefore - removedBeforeCompactionLock
            )
        }
        realignCompactionVersions(removedPositions)

        syncChatProjection()
        if (deletedImageHashes.isNotEmpty()) {
            GeneratedImageFiles.deleteIfUnreferenced(this, deletedImageHashes)
        }
        adapter?.notifyDataSetChanged()
        selectionMode.rebuild(messages)
        selectionMode.exit()
        askToRecompactAfterDelete(manualBoundaryBefore)
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        // Async startup can attach the window before activity_chat is set.
        // initializeChatUi applies the insets after inflating the layout.
        if (chatStartupComplete) adjustPaddings()
    }

    private fun adjustPaddings() {
        WindowInsetsUtil.adjustPaddings(this, R.id.action_bar, EnumSet.of(WindowInsetsUtil.Companion.Flags.STATUS_BAR))
        WindowInsetsUtil.adjustPaddings(this, R.id.keyboard_frame, EnumSet.of(WindowInsetsUtil.Companion.Flags.NAVIGATION_BAR))
        WindowInsetsUtil.adjustPaddings(this, R.id.messages, EnumSet.of(WindowInsetsUtil.Companion.Flags.NAVIGATION_BAR))

        val messages = findViewById<RecyclerView>(R.id.messages) ?: return
        val layoutParams = messages.layoutParams as ViewGroup.MarginLayoutParams

        // The list's top is now genuinely CONSTRAINED below the action bar /
        // A2 health banner (activity_chat.xml, Build Phase 3): the old
        // hand-set "64dp + status inset" margin existed only because
        // match_parent ignored those constraints, and keeping it here would
        // double-count the offset (the action bar already carries the
        // status-bar padding applied above) and open a dead gap at the top
        // of the chat. Constraints own the position; the margin stays zero.
        layoutParams.topMargin = 0

        messages.layoutParams = layoutParams
    }

    internal fun refreshProviderFallbackWarning() {
        val button = findViewById<ImageButton>(R.id.btn_provider_fallback_warning) ?: return
        val prefs = preferences
        val endpointId = prefs?.getApiEndpointId().orEmpty()
        val currentModel = model.ifBlank { prefs?.getModel().orEmpty() }
        val effective = if (prefs != null && endpointId.isNotBlank() && currentModel.isNotBlank()) {
            org.teslasoft.assistant.preferences.ChatModelRouting.effective(this, prefs, endpointId, currentModel)
        } else null
        val notice = org.teslasoft.assistant.providers.ChatProviderAutoSwitch.activeNotice(
            prefs, endpointId, currentModel, effective
        )
        if (notice == null) {
            if (prefs != null && prefs.getProviderFallbackNotice().isNotBlank()) {
                org.teslasoft.assistant.providers.ChatProviderAutoSwitch.clearNotice(prefs)
            }
            button.visibility = View.GONE
            button.setOnClickListener(null)
            return
        }
        val names = org.teslasoft.assistant.providers.RecentOnlyProvidersStore.get(this)
        val failedLabel = names.displayName(notice.failedProvider)
        val activeLabel = names.displayName(notice.activeProvider)
        button.visibility = View.VISIBLE
        button.setOnClickListener {
            MaterialAlertDialogBuilder(this, R.style.App_MaterialAlertDialog)
                .setTitle(R.string.provider_auto_switch_warning_title)
                .setMessage(getString(R.string.provider_auto_switch_warning_hint, failedLabel, activeLabel))
                .setPositiveButton(R.string.okay, null)
                .show()
        }
    }

    private fun finishActivity() {
        if (chatStartupComplete && !recreatingForSettings && !session.chatStorageUnavailable) documentActions.beforeLeaving { finishChatScreen() }
        else finishChatScreen()
    }

    private fun finishChatScreen() {
        val root: View = findViewById(R.id.root)
        root.animate().alpha(0f).setDuration(200)
        supportFinishAfterTransition()
    }
}
