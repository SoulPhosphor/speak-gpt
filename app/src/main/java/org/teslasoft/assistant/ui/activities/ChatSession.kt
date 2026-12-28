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
import org.teslasoft.assistant.preferences.ChatHistoryWriteOrder
import org.teslasoft.assistant.preferences.MessageIdentity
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
import android.speech.tts.UtteranceProgressListener
import android.speech.tts.Voice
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
import kotlinx.coroutines.cancelChildren
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.async
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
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
import org.teslasoft.assistant.stt.StoppedRecording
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
import kotlinx.serialization.encodeToString
import org.teslasoft.assistant.preferences.documents.DocumentTurn
import org.teslasoft.assistant.imagegen.ToolCapability
import org.teslasoft.assistant.imagegen.ToolCapabilityScope
import org.teslasoft.assistant.imagegen.ToolCapabilityStore
import org.teslasoft.assistant.imagegen.ToolSupportClassifier
import org.teslasoft.assistant.imagegen.failureActionFor
import org.teslasoft.assistant.util.LocaleParser
import org.teslasoft.assistant.util.ModelContextCapacity
import org.teslasoft.assistant.util.ModelContextDecision
import org.teslasoft.assistant.preferences.memory.read
import org.teslasoft.assistant.conversation.recall.*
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

import org.teslasoft.assistant.ui.activities.ChatActivity.ChatStartupResult
import org.teslasoft.assistant.ui.activities.ChatActivity.FrozenConversationProjection
import org.teslasoft.assistant.ui.activities.ChatActivity.FrozenRegularRequest
import org.teslasoft.assistant.ui.activities.ChatActivity.FrozenSummarizerState
import org.teslasoft.assistant.ui.activities.ChatActivity.PdfPreparationException
import org.teslasoft.assistant.ui.activities.ChatActivity.PreparedChatStartup
import org.teslasoft.assistant.ui.activities.ChatActivity.PreparedRegularTurn
import org.teslasoft.assistant.ui.activities.ChatActivity.QuickSettingsComposerState
import org.teslasoft.assistant.ui.activities.ChatActivity.ResolvedImageCapabilityCheck
import org.teslasoft.assistant.ui.activities.ChatActivity.ResolvedPdfCapabilityCheck
import org.teslasoft.assistant.ui.activities.ChatActivity.ResumedToolTurn
import org.teslasoft.assistant.ui.activities.ChatActivity.SavedChatRow
import org.teslasoft.assistant.ui.activities.ChatActivity.ToolTurnSnapshot
import org.teslasoft.assistant.ui.activities.ChatActivity.Companion.ARTIFACT_EXCERPT_CHARS
import org.teslasoft.assistant.ui.activities.ChatActivity.Companion.DICTATION_FINAL_RESULT_GRACE_MS
import org.teslasoft.assistant.ui.activities.ChatActivity.Companion.DICTATION_REOPEN_DELAY_MS
import org.teslasoft.assistant.ui.activities.ChatActivity.Companion.EXTRA_QUICK_SETTINGS_COMPOSER_TOKEN
import org.teslasoft.assistant.ui.activities.ChatActivity.Companion.STATE_EXPLICIT_IMAGINE_DRAFT
import org.teslasoft.assistant.ui.activities.ChatActivity.Companion.ACTION_HANG_UP
import org.teslasoft.assistant.tts.api.PreservedVoiceAudio
import org.teslasoft.assistant.ui.activities.ChatActivity.Companion.INCLUDES_KEY
import org.teslasoft.assistant.ui.activities.ChatActivity.Companion.REPLY_SAVE_DETECTED_DURING
import org.teslasoft.assistant.ui.activities.ChatActivity.Companion.memoryDegradedNotified
import org.teslasoft.assistant.ui.activities.ChatActivity.Companion.memoryWriteQueue

/**
 * The conversation behind a chat screen: its turns, the voice conversation
 * (listening, transcription, sending, reading the reply aloud and listening
 * again) and the requests they make. The screen shows it and passes the
 * user's actions to it. While a hands-free conversation is running it keeps
 * going after its screen closes; a screen opened on the same chat attaches
 * to it again.
 *
 * Members moved here from the chat screen keep their behavior. Calls that
 * only change what the screen shows go to [screen], and do nothing while no
 * screen is attached.
 */
internal class ChatSession(context: Context) : android.content.ContextWrapper(context.applicationContext) {

    val sessionId: String = java.util.UUID.randomUUID().toString()
    val owner get() = org.teslasoft.assistant.conversation.voice.SessionOwner(chatId, sessionId)
    init { ChatSessionRegistry.register(this) }
    val app: Context = context.applicationContext

    /** The chat screen showing this conversation, or null while none is open. */
    @Volatile var screen: ChatActivity? = null

    /** True once the conversation has ended and released everything it held. */
    @Volatile var closed = false
        private set

    private val mainHandler = Handler(Looper.getMainLooper())

    /** Work owned by the conversation itself; cancelled when it closes. */
    val lifecycleScope: CoroutineScope = CoroutineScope(kotlinx.coroutines.SupervisorJob() + Dispatchers.Main.immediate)

    // The screen's own checks, answered by the conversation: true once the
    // conversation has closed, or while its screen is closing.
    val isFinishing: Boolean get() = closed
    val isDestroyed: Boolean get() = closed

    /** Stops the conversation's own work (its screen is going away with it). */
    fun cancelWork() {
        lifecycleScope.coroutineContext[kotlinx.coroutines.Job]?.cancelChildren()
    }

    /** The conversation has ended with its screen; nothing it started may continue. */
    fun close() {
        if (closed) return
        setHandsFreeEngaged(false)
        pendingScreenDialog.clear()
        pdfSendConversion?.job?.cancel()
        pdfSendConversion?.detach()
        deviceSpeech.reset()
        pdfSendConversion = null
        cancelWork()
        closed = true
        screen = null
        if (hangUpRegistered) {
            hangUpRegistered = false
            try { app.unregisterReceiver(hangUpReceiver) } catch (_: Exception) { /* not registered */ }
        }
        if (chatId.isNotBlank()) ImageGenerationJobRegistry.detach(chatId, imageResults)
        ChatSessionRegistry.closed(this)
    }

    internal fun cancelOwnedWhisper() {
        if (ChatSessionRegistry.ownsMicrophone(this)) LocalWhisperEngine.get().cancel()
    }
    private fun clearOwnedMicRouting() {
        if (ChatSessionRegistry.ownsMicrophone(this)) LocalWhisperEngine.get().clearMicRouting()
    }

    // ---- The conversation with and without its screen ----

    private var hangUpRegistered = false
    private var ending = false

    /** The chat kept marked open for the username fill while no screen shows it. */
    private var keptOpenChatId: String? = null

    /** True when the screen attached to a conversation that was already running. */
    var resumedWithoutReload = false
        private set

    /** [shown] shows this conversation from now on. */
    fun attachScreen(shown: ChatActivity, alreadyRunning: Boolean) {
        val previous = screen
        if (previous != null && previous !== shown) {
            heldComposerText = composerText()
            pendingScreenDialog.detached(previous)
        }
        screen = shown
        resumedWithoutReload = alreadyRunning
        // A second view replaces its old view, never the conversation's work.
        if (alreadyRunning && previous != null && previous !== shown) previous.finish()
        listenForHangUp()
    }

    /** The attached screen marked the chat open itself: the conversation's own mark goes. */
    fun releaseKeptOpenMark() {
        keptOpenChatId?.let { DefaultUsernameFill.markClosed(it) }
        keptOpenChatId = null
    }

    /** The saved hands-free setting, for diagnostic lines only; behavior follows [isHandsFreeEngaged]. */
    internal fun savedHandsFreeSetting(): Boolean = preferences?.getHandsFreeMode() == true

    /** The notification's Hang Up reaches this conversation from now until it closes. */
    fun listenForHangUp() {
        if (!hangUpRegistered && !closed) {
            // For the life of the conversation, so the notification's Hang Up
            // reaches it with the screen off or closed. Not exported: only our
            // own services post this package-scoped broadcast.
            ContextCompat.registerReceiver(
                app,
                hangUpReceiver,
                org.teslasoft.assistant.conversation.voice.SessionOwner.filterFor(ACTION_HANG_UP),
                ContextCompat.RECEIVER_NOT_EXPORTED
            )
            hangUpRegistered = true
        }
    }

    /**
     * Whether the conversation goes on when its screen closes now: only a
     * running hands-free conversation does, on a chat that is not being
     * deleted and whose storage can be written.
     */
    fun continuesWithoutScreen(): Boolean =
        !closed && chatId.isNotBlank() &&
            (pendingScreenDialog.keepsSession || (isHandsFreeEngaged() && HandsFreeService.runningFor(owner))) &&
            !deletingChat && !holdSavesForDeletion && !chatStorageUnavailable

    /** [closing] closed while its hands-free conversation goes on. */
    fun detachScreen(closing: ChatActivity, openChatId: String?) {
        if (screen !== closing) return
        heldComposerText = composerText()
        pdfSendConversion?.detach()
        pendingScreenDialog.detached(closing)
        screen = null
        keptOpenChatId = openChatId
        // An image finishing now is written into this conversation's own
        // messages, as its screen would, never straight into stored history
        // behind it (where the conversation's next save would overwrite it).
        ImageGenerationJobRegistry.attach(chatId, imageResults)
        ChatSessionRegistry.keep(this)
    }

    /** Receives a finished image while no screen is attached. */
    private val imageResults = object : ImageGenerationJobRegistry.Listener {
        override fun onImageJobFinished(job: ImageGenerationJobRegistry.ActiveJob, terminal: ImageGenerationJobRegistry.Terminal) {
            if (closed || job.chatId != chatId) return
            if (deletingChat) {
                ImageGenerationJobRegistry.detach(chatId, this)
                return
            }
            applyImageTerminal(job, terminal)
        }
    }

    /**
     * Everything the conversation holds, released as it ends: the voice, the
     * microphone and the loop. A reply already sent keeps going without the
     * conversation and is saved (ReplyRun.handOff).
     */
    fun releaseConversation(serviceStopReason: String) {
        readbackSession++
        ttsUtteranceText.clear()
        deviceSpeech.reset()
        // Null-safe: when the locked-storage gate finishes onCreate early,
        // mediaPlayer was never constructed but onDestroy still runs.
        if (mediaPlayer?.isPlaying == true) {
            mediaPlayer?.stop()
            mediaPlayer?.reset()
        }

        speechSelectionGate.cancel()
        speechRecoveryGate.cancel()
        speechSettings?.unregisterOnSharedPreferenceChangeListener(speechSelectionListener)
        apiReadback?.shutdown()
        // Release the last ML Kit language-detector client (see pronounce()).
        try { languageIdentifier?.close() } catch (_: Exception) { /* ignore */ }
        // The read-aloud keep-alive must not outlive the conversation: its poll
        // runs on a handler tied to it, so without this the service could hold
        // a wake lock with nothing to release it.
        releaseReadbackKeepAlive()
        readbackKeepAliveHandler.removeCallbacksAndMessages(null)

        // A reply already sent keeps going and is saved (ReplyRun.handOff);
        // everything below then stops only the conversation's own work.
        handOffRunningReply()
        killAllProcesses()
        setHandsFreeEngaged(false)
        stopHandsFreeService(serviceStopReason)

        // Fully release the microphone. The SpeechRecognizer holds a live
        // binding to the system recognition service; if it's never destroyed
        // it can keep the mic/recognizer tied up system-wide and starve other
        // apps' voice input (keyboard voice typing, other AI voice). Releasing
        // the whisper AudioRecord here covers the on-device path the same way.
        try { recognizer?.cancel() } catch (_: Exception) { /* ignore */ }
        try { recognizer?.destroy() } catch (_: Exception) { /* ignore */ }
        recognizer = null
        // The on-device engine is shared by the whole app: a conversation on
        // another chat that runs without its screen keeps its capture.
        cancelOwnedWhisper()
        ChatSessionRegistry.releaseMicrophone(this)
    }

    /**
     * What tapping the progress indicator stops now. Kept here so a screen
     * that attaches while the turn runs gets the same Stop.
     */
    var progressStop: android.view.View.OnClickListener? = null
        private set

    internal fun setProgressStop(stop: (android.view.View) -> Unit) {
        val listener = android.view.View.OnClickListener(stop)
        progressStop = listener
        progress?.setOnClickListener(listener)
    }

    /**
     * Stop on the progress indicator while a reply is on its way: [stopReply]
     * stops it, and in a hands-free conversation the conversation ends too,
     * leaving the chat idle with its normal controls.
     */
    internal fun stopReplyFromProgress(stopReply: () -> Unit) {
        val endsConversation = isHandsFreeEngaged()
        stopReply()
        if (endsConversation) {
            val cause = org.teslasoft.assistant.conversation.voice.HandsFreeEnding.stopPressedDuring(
                org.teslasoft.assistant.conversation.voice.HandsFreePhase.GENERATING
            )
            cancelAllAiActivity(cause, endedThrough = cause)
        }
    }

    // ---- What is being read aloud, so an interrupted readback can be finished ----

    /** The reply being read aloud (its chat and permanent ID), or null when the speech is not a reply's. */
    internal var readbackOwner: PreservedVoiceAudio.Owner? = null
    /** The whole spoken text of that readback. */
    internal var readbackSpoken: String = ""
    /** Where the part being spoken by the phone's voice starts in [readbackSpoken]; -1 when unknown. */
    @Volatile internal var ttsChunkBase = -1
    private var savedReadbackOffset = -1

    /** A readback of [row] (a reply) speaking [spoken] begins; any other speech has no owner. */
    internal fun beginReadback(row: Map<String, Any>?, spoken: String) {
        detectedLanguage = null
        val id = row?.let { org.teslasoft.assistant.preferences.MessageIdentity.idOf(it) }.orEmpty()
        readbackOwner = if (id.isNotBlank() && chatId.isNotBlank()) PreservedVoiceAudio.Owner(chatId, id) else null
        readbackSpoken = spoken
        ttsChunkBase = -1
        savedReadbackOffset = -1
    }

    /**
     * A hands-free readback reached [offset] of the reply: saved so a
     * conversation Android ends can finish it from there. Only forward, and
     * only for a loop readback of a reply.
     */
    private fun readbackProgressed(voice: org.teslasoft.assistant.conversation.voice.HandsFreeRecoveryState.Voice, offset: Int) {
        val owner = readbackOwner ?: return
        if (!handsFreeReadbackExpected || offset < savedReadbackOffset) return
        if (offset == savedReadbackOffset) return
        savedReadbackOffset = offset
        val spoken = readbackSpoken
        org.teslasoft.assistant.conversation.voice.HandsFreeRecoveryStore.laterFor(owner.chatId, sessionId) {
            if (!handsFreeReadbackExpected || readbackOwner != owner || readbackSpoken != spoken) return@laterFor
            org.teslasoft.assistant.conversation.voice.HandsFreeRecoveryStore.reading(
                applicationContext, owner.chatId,
                org.teslasoft.assistant.conversation.voice.HandsFreeRecoveryState.Readback(
                    voice, owner.messageId,
                    org.teslasoft.assistant.conversation.voice.HandsFreeRecoveryState.fingerprint(spoken),
                    offset
                ), sessionId
            )
        }
    }

    /** The hands-free conversation ended while no screen showed it. */
    fun endWithoutScreen(reason: String) {
        if (screen != null || closed || ending) return
        if (pendingScreenDialog.keepsSession && !deletingChat && !holdSavesForDeletion) {
            endVoiceKeepingReply()
            stopReadback()
            try { recognizer?.cancel() } catch (_: Exception) { /* ignore */ }
            cancelOwnedWhisper()
            isRecording = false
            transcriptionInProgress = false
            setHandsFreeEngaged(false)
            ChatSessionRegistry.releaseMicrophone(this)
            return
        }
        ending = true
        val removed = deletingChat
        releaseConversation("ended without the chat screen: $reason")
        if (!removed && pendingConversation && chatId.isNotBlank()) {
            // Only a conversation that is genuinely empty is discarded; the
            // coordinator finishes the first commit for one that holds turns.
            NewConversationCoordinator(this).abandonPendingConversationInBackground(chatId, chatName)
        }
        keptOpenChatId?.let { DefaultUsernameFill.markClosed(it) }
        keptOpenChatId = null
        close()
    }

    /** Ended the way Hang Up ends it (a reply already sent is kept), with no screen showing it. */
    fun hangUpForMicrophone() {
        if (closed) return
        cancelAllAiActivity("another chat started the microphone", keepSentReply = true)
        endWithoutScreen("another chat started the microphone")
    }

    /** The chat was deleted, or replaced by a restore, while no screen showed it. */
    fun blockWritesForRemoval() { deletingChat = true; holdSavesForDeletion = true }

    fun chatRemoved() {
        if (closed) return
        deletingChat = true
        holdSavesForDeletion = true
        pendingScreenDialog.clear()
        retireRunningWorkForDeletion()
        cancelOwnedWhisper()
        stopReadback()
        setHandsFreeEngaged(false)
        stopHandsFreeService("the chat was deleted or replaced")
        ChatSessionRegistry.releaseMicrophone(this)
        endWithoutScreen("the chat was deleted or replaced")
    }

    fun runOnUiThread(action: () -> Unit) {
        if (Looper.myLooper() == Looper.getMainLooper()) action() else mainHandler.post(action)
    }

    // @@FORWARDERS@@
    // TODO screen data class FrozenConversationProjection
    // TODO screen data class FrozenRegularRequest
    // TODO screen data class FrozenSummarizerState
    // TODO screen class PdfPreparationException
    // TODO screen data class PreparedRegularTurn
    // TODO screen data class ResolvedImageCapabilityCheck
    // TODO screen data class ResolvedPdfCapabilityCheck
    // TODO screen class ResumedToolTurn
    // TODO screen class ToolTurnSnapshot
    /* screen */ private var activityTitle: TextView?
        get() = screen?.activityTitle
        set(value) { screen?.activityTitle = value }
    internal fun appendImageGenerationFailure(
        failure: ImageGenerationJobRegistry.Terminal.Failed
    ) {
        if (closed || deletingChat) return
        putMessage(getString(imageFailureMessageRes(failure.cause)), true)
        attachGeneratedImageRecord(failure.metadata)
        val last = messages.lastOrNull() ?: return
        if (last["isBot"] == true) {
            last[MessageCompletionState.KEY_STATE] = MessageCompletionState.FAILED
            last[MessageCompletionState.KEY_STATE_DETAIL] = failure.cause.name
            last[MessageCompletionState.KEY_ERROR_TEXT] =
                imageFailureProviderDetailBlock(this, failure)
            adapter?.notifyItemChanged(messages.lastIndex)
        }
    }
    /* screen */ private val artifactJobs: MutableMap<String, Job>? get() = screen?.artifactJobs
    /* screen */ private fun askToRecompactAfterDelete(compactedBefore: Int, sourceChanged: Boolean = false) { screen?.askToRecompactAfterDelete(compactedBefore = compactedBefore, sourceChanged = sourceChanged) }
    /* screen */ private fun calculateCost() { screen?.calculateCost() }
    /* screen */ private fun clearComposerAfterCommittedSend() { heldComposerText = null; screen?.clearComposerAfterCommittedSend() }
    /* screen */ private var composerSurface: ChatComposerLayout?
        get() = screen?.composerSurface
        set(value) { screen?.composerSurface = value }
    /* screen */ private var condenseDialog: AlertDialog?
        get() = screen?.condenseDialog
        set(value) { screen?.condenseDialog = value }
    /* screen */ private var condenseJob: Job?
        get() = screen?.condenseJob
        set(value) { screen?.condenseJob = value }
    /* screen */ private var identityRefreshesPending: Int?
        get() = screen?.identityRefreshesPending
        set(value) { screen?.let { s -> value?.let { s.identityRefreshesPending = it } } }
    /* screen */ private var imeClosingForSend: Boolean?
        get() = screen?.imeClosingForSend
        set(value) { screen?.let { s -> value?.let { s.imeClosingForSend = it } } }
    /* screen */ private fun initSettings() { screen?.initSettings() }
    /* screen */ private var keyboardInput: ChatImeInsetLayout?
        get() = screen?.keyboardInput
        set(value) { screen?.keyboardInput = value }
    /* screen */ private var keyboardMode: Boolean?
        get() = screen?.keyboardMode
        set(value) { screen?.let { s -> value?.let { s.keyboardMode = it } } }
    /**
     * Shows [phase] in the hands-free conversation's notification. Called at
     * the moment the conversation moves into it: the microphone opening
     * (Listening), transcription starting (Transcribing), the reply starting
     * (Generating) and the readback starting (Reading).
     */
    internal fun showHandsFreePhase(phase: org.teslasoft.assistant.conversation.voice.HandsFreePhase) {
        if (!isHandsFreeEngaged()) return
        HandsFreeService.showPhase(this, owner, phase)
    }

    /**
     * The words a send keeps in the message box until it is committed. With
     * no screen attached the conversation holds them itself, so a spoken turn
     * is checked and sent the same way; a screen that attaches before the
     * commit shows them in its message box.
     */
    internal var heldComposerText: String? = null

    private fun setComposerText(text: String) {
        val box = messageInput
        if (box != null) {
            box.setText(text)
            box.setSelection(text.length)
            heldComposerText = null
        } else {
            heldComposerText = text
        }
    }

    /** The message box's text: the screen's, or the words held while no screen is attached. */
    private fun composerText(): String? = messageInput?.text?.toString() ?: heldComposerText

    /**
     * Whether this conversation's hands-free loop is engaged. It belongs to
     * this conversation: another chat opening or closing never changes it.
     * The app-wide setting still says whether a hands-free conversation runs
     * (the experimental setup screen reads it); another chat never clears it
     * while this one runs without its screen.
     */
    internal var handsFreeMode = false
        private set

    internal fun setHandsFreeEngaged(engaged: Boolean) {
        handsFreeMode = engaged
        if (engaged) handsFreeStopped = false
        preferences?.setHandsFreeMode(ChatSessionRegistry.anyHandsFreeEngaged())
    }

    internal val pendingScreenDialog = org.teslasoft.assistant.conversation.voice.PendingScreenDialog<ChatActivity>()
    private fun screenVisible(shown: ChatActivity): Boolean = screen === shown && shown.chatStartupComplete &&
        !shown.isFinishing && !shown.isDestroyed &&
        shown.lifecycle.currentState.isAtLeast(androidx.lifecycle.Lifecycle.State.RESUMED)
    internal fun showHeldDialog() {
        screen?.takeIf { screenVisible(it) }?.let {
            pendingScreenDialog.show(it)
            it.documentActions.showApproval()
        }
    }
    private fun holdForScreen(show: (ChatActivity, () -> Unit) -> Unit) {
        heldComposerText = composerText()
        pendingScreenDialog.hold(keepsSession = isHandsFreeEngaged(), show = show)
        showHeldDialog()
    }
    private fun setupBlocksSend(preferences: Preferences?, handsFree: Boolean = false): Boolean {
        val reason = org.teslasoft.assistant.ui.chat.setup.ExperimentalSetupGuard.blockingMessage(this, preferences, handsFree) ?: return false
        holdForScreen { shown, done ->
            MaterialAlertDialogBuilder(shown, R.style.App_MaterialAlertDialog)
                .setMessage(reason)
                .setPositiveButton(R.string.btn_ok) { _, _ -> if (screenVisible(shown)) done() }
                .setOnCancelListener { if (screenVisible(shown)) done() }
                .show().also { shown.trackHeldDialog(it) }
        }
        return true
    }

    /** The composer's manually attached memories: the screen's, or their saved draft while no screen is open. */
    private fun manualMemoryDraftIds(): List<String> =
        screen?.memoryAttachments?.ids() ?: MemoryAttachmentController.savedDraftIds(this, chatId)

    /** A sent message used the draft: the screen clears it, or its saved draft is cleared. */
    private fun completeManualMemoryDraft(sentIds: List<String>) {
        val shown = screen?.memoryAttachments
        if (shown != null) shown.completeSend(sentIds) else MemoryAttachmentController.completeSavedDraft(this, chatId, sentIds)
    }
    /* screen */ private fun onImageJobFinished(job: ImageGenerationJobRegistry.ActiveJob, terminal: ImageGenerationJobRegistry.Terminal) { screen?.onImageJobFinished(job = job, terminal = terminal) }
    /* screen */ private var pendingRecompactBoundary: Int?
        get() = screen?.pendingRecompactBoundary
        set(value) { screen?.pendingRecompactBoundary = value }
    /* screen */ private fun presentImageGenerationFailure(request: ImageGenerationRequest, failure: ImageGenerationJobRegistry.Terminal.Failed) { screen?.presentImageGenerationFailure(request = request, failure = failure) }
    /* screen */ private fun promptCreateFirstCompanion() { screen?.promptCreateFirstCompanion() }
    /* screen */ private var reduceDialog: AlertDialog?
        get() = screen?.reduceDialog
        set(value) { screen?.reduceDialog = value }
    /* screen */ private var reduceJob: Job?
        get() = screen?.reduceJob
        set(value) { screen?.reduceJob = value }
    /* screen */ private fun refreshCompanionAvatar() { screen?.refreshCompanionAvatar() }
    /* screen */ private fun refreshCondensedRegenerationLocks() { screen?.refreshCondensedRegenerationLocks() }
    /* screen */ private fun refreshIncludeStrip() { screen?.refreshIncludeStrip() }
    /* screen */ private fun refreshManualCompactionMarker() { screen?.refreshManualCompactionMarker() }
    /* screen */ private fun refreshPersistentIncludeControls() { screen?.refreshPersistentIncludeControls() }
    internal fun removeImageConfirmationCard() {
        if (closed || deletingChat) return
        val index = messages.indexOfLast { it[ChatAdapter.KEY_IMAGE_CONFIRMATION] == true }
        if (index >= 0) {
            messages.removeAt(index)
            adapter?.notifyItemRemoved(index)
            selectionMode?.rebuild(messages)
        }
    }
    internal fun removeImageProgressCard() {
        if (closed || deletingChat) return
        val index = messages.indexOfLast { it[ChatAdapter.KEY_IMAGE_PROGRESS] == true }
        if (index >= 0) {
            messages.removeAt(index)
            adapter?.notifyItemRemoved(index)
            selectionMode?.rebuild(messages)
        }
    }
    /* screen */ private fun scroll(mode: Boolean) { screen?.scroll(mode = mode) }
    /* screen */ private val selectionMode: ChatSelectionMode? get() = screen?.selectionMode
    private fun showImageCapabilityBlock(decision: ImageCapabilityDecision) {
        holdForScreen { shown, done -> shown.showImageCapabilityBlock(decision) { if (screenVisible(shown)) done() } }
    }
    internal fun showImageConfirmationCard(prompt: String) {
        if (closed || deletingChat) return
        if (messages.any { it[ChatAdapter.KEY_IMAGE_CONFIRMATION] == true }) return
        val card = HashMap<String, Any>()
        card["isBot"] = true
        card["message"] = ""
        card[ChatAdapter.KEY_IMAGE_CONFIRMATION] = true
        card[ChatAdapter.KEY_IMAGE_CONFIRMATION_PROMPT] = prompt
        card[ChatAdapter.KEY_IMAGE_CONFIRMATION_COMPANION] =
            currentCompanionLabel().ifBlank { getString(R.string.chat_role_assistant) }
        messages.add(card)
        adapter?.notifyItemInserted(messages.size - 1)
        selectionMode?.rebuild(messages)
        scroll(true)
    }
    internal fun showImageProgressCard() {
        if (closed || deletingChat) return
        if (messages.any { it[ChatAdapter.KEY_IMAGE_PROGRESS] == true }) return
        val card = HashMap<String, Any>()
        card["isBot"] = true
        card["message"] = ""
        card[ChatAdapter.KEY_IMAGE_PROGRESS] = true
        messages.add(card)
        adapter?.notifyItemInserted(messages.size - 1)
        selectionMode?.rebuild(messages)
        scroll(true)
    }
    private fun showModelUnavailableDialog() {
        holdForScreen { shown, done -> shown.showModelUnavailableDialog { if (screenVisible(shown)) done() } }
    }
    private fun showPendingCommitFailure() { holdForScreen { shown, done -> shown.showPendingCommitFailure { if (screenVisible(shown)) done() } } }
    private fun showPendingContextHelperFailure() {
        // With no screen attached, holdForScreen queues its action. Do not queue
        // an empty action after every reply: it would make the hands-free loop
        // believe a dialog is waiting and permanently block the next mic turn.
        if (pendingContextHelperFailure == null) return
        holdForScreen { shown, done -> shown.showPendingContextHelperFailure(); done() }
    }
    private fun showRequestHardBlock(titleRes: Int, body: String) {
        holdForScreen { shown, done -> shown.showRequestHardBlock(titleRes, body) { if (screenVisible(shown)) done() } }
    }
    private fun showRequestWarning(body: String, prepared: PreparedRegularTurn, hasFullImages: Boolean = false) {
        val stamp = heldInputStamp()
        holdForScreen { shown, done ->
            shown.showRequestWarning(body, prepared, hasFullImages,
                onSend = {
                    if (screenVisible(shown)) {
                        done()
                        if (stamp == heldInputStamp()) revalidatePreparedTurnAfterWarning(prepared, hasFullImages, continueToVision = true)
                        else if (composerText() == prepared.rawMessage) prepareTypedTurn(prepared.rawMessage)
                    }
                }, onCancel = { if (screenVisible(shown)) done() })
        }
    }
    internal fun showTerminalFailure(
        state: String,
        detail: String,
        reason: String?,
        logAsError: Boolean,
        errorTag: String,
        errorSummary: String
    ) {
        if (closed || deletingChat) return
        // A retired reply's row was settled by the message deletion.
        if (turnFence.isStale()) return
        if (messages.isEmpty() || messages[messages.size - 1]["isBot"] == false) {
            putMessage("", true)
        }
        val idx = messages.size - 1
        if (idx >= 0 && messages[idx]["isBot"] == true) {
            val existing = messages[idx][MessageCompletionState.KEY_STATE]?.toString()
            val stampable = existing == MessageCompletionState.STREAMING ||
                (existing.isNullOrBlank() && messages[idx]["message"]?.toString().isNullOrEmpty())
            if (stampable) {
                messages[idx][MessageCompletionState.KEY_STATE] = state
                messages[idx][MessageCompletionState.KEY_STATE_DETAIL] = detail
                if (!reason.isNullOrBlank()) {
                    messages[idx][MessageCompletionState.KEY_ERROR_TEXT] = reason
                }
                adapter?.notifyReplyChanged()
            }
        }
        mergePendingRetryVariants()
        saveSettings()
        if (logAsError) {
            try {
                org.teslasoft.assistant.preferences.Logger.log(
                    this, "crash", errorTag, "error",
                    errorSummary +
                        "\nModel: ${model.ifBlank { "unknown" }}" +
                        "\nScreen: ${org.teslasoft.assistant.util.DeviceStateDiagnostics.screen(this)}" +
                        "\nNetwork: ${networkState()}"
                )
            } catch (_: Throwable) { /* diagnostics must never crash the failure path */ }
        }
    }
    private fun showUnknownImageCapabilityWarning(check: ResolvedImageCapabilityCheck, onSend: () -> Unit, onCancel: () -> Unit = {}) {
        if (isImageWarningSuppressed(check)) { onSend(); return }
        val stamp = heldInputStamp()
        holdForScreen { shown, done ->
            shown.showUnknownImageCapabilityWarning(check,
                onSend = {
                    if (screenVisible(shown)) {
                        done()
                        if (stamp == heldInputStamp()) onSend()
                        else { onCancel(); prepareTypedTurn(composerText().orEmpty()) }
                    }
                }, onCancel = { if (screenVisible(shown)) { done(); onCancel() } }, forceShow = true)
        }
    }
    private fun heldInputStamp(): String = listOf(
        composerText(), pendingIncludes.toList(), manualMemoryDraftIds(), model,
        preferences?.getApiEndpointId(), activeEndpointMaxTokens(), prefix, endSeparator,
        apiEndpointObject?.toString(), messages.map { it.toString() }
    ).toString()
    /* screen */ private fun startManualCompaction(requestedSnapshot: org.teslasoft.assistant.util.summarizer.SummarizerController.Snapshot? = null, fromScratch: Boolean = false, redoNewest: Boolean = false) { screen?.startManualCompaction(requestedSnapshot = requestedSnapshot, fromScratch = fromScratch, redoNewest = redoNewest) }
    /* screen */ private suspend fun summarizerChatTitle(namingMessages: List<ChatMessage>): String? = screen?.summarizerChatTitle(namingMessages = namingMessages)
    private fun showMessageTooLong(text: String) {
        holdForScreen { shown, done -> shown.showMessageTooLong(text) { if (screenVisible(shown)) done() } }
    }
    /* screen */ private val parallelChat: ParallelChatController? get() = screen?.parallelChat
    /* screen */ private var adapter: ChatAdapter?
        get() = screen?.adapter
        set(value) { screen?.adapter = value }
    /* screen */ private var btnMicro: ImageButton?
        get() = screen?.btnMicro
        set(value) { screen?.btnMicro = value }
    /* screen */ private var btnSend: ImageButton?
        get() = screen?.btnSend
        set(value) { screen?.btnSend = value }
    /* screen */ private var chat: ChatTranscriptRecyclerView?
        get() = screen?.chat
        set(value) { screen?.chat = value }
    /* screen */ private var disableAutoScroll: Boolean?
        get() = screen?.disableAutoScroll
        set(value) { screen?.let { s -> value?.let { s.disableAutoScroll = it } } }
    /* screen */ private fun disableTurnControlsUnlessTheyAreStops() { screen?.disableTurnControlsUnlessTheyAreStops() }
    /* screen */ private fun ensurePostNotificationsPermission() { screen?.ensurePostNotificationsPermission() }
    /* screen */ private fun insertTranscriptIntoBox(text: String) { screen?.insertTranscriptIntoBox(text = text) }
    /* screen */ private var messageInput: EditText?
        get() = screen?.messageInput
        set(value) { screen?.messageInput = value }
    /* screen */ private fun micHandsFreeActive(listening: Boolean) {
        // A readback or listening turn already on its way when the conversation
        // was stopped must not paint the button red again after the stop.
        if (!isHandsFreeEngaged()) {
            refreshConversationButton()
            return
        }
        screen?.micHandsFreeActive(listening = listening)
        // Listening when the microphone opens; otherwise the reply is being read aloud.
        showHandsFreePhase(if (listening) org.teslasoft.assistant.conversation.voice.HandsFreePhase.LISTENING
            else org.teslasoft.assistant.conversation.voice.HandsFreePhase.READING)
    }
    /* screen */ private fun micIdle() { screen?.micIdle() }
    /* screen */ private fun micReadbackStop() { screen?.micReadbackStop() }
    /* screen */ private fun micRecording() { screen?.micRecording() }
    /* screen */ private fun micTranscribing() {
        screen?.micTranscribing()
        showHandsFreePhase(org.teslasoft.assistant.conversation.voice.HandsFreePhase.TRANSCRIBING)
    }
    /* screen */ private val permissionResultLauncher get() = screen?.permissionResultLauncher
    /* screen */ private val permissionResultLauncherV2 get() = screen?.permissionResultLauncherV2
    /* screen */ private var progress: CircularProgressIndicator?
        get() = screen?.progress
        set(value) { screen?.progress = value }
    /* screen */ private fun refreshConversationButton() { screen?.refreshConversationButton() }
    internal fun restoreUIState() {
        if (turnFence.isStale()) return
        isRecording = false
        transcriptionInProgress = false
        cancelState = false
        screen?.restoreUIState()
    }
    /* screen */ private fun setGenerationProgressVisible(visible: Boolean) { screen?.setGenerationProgressVisible(visible = visible) }
    /* screen */ private fun showApiVoiceServiceMissingDialog() { screen?.showApiVoiceServiceMissingDialog() }
    /* screen */ private fun showAudioCaptureErrorDialog() { screen?.showAudioCaptureErrorDialog() }
    /* screen */ private fun showLocalWhisperMissingDialog() { screen?.showLocalWhisperMissingDialog() }
    /* screen */ private fun showSavedVoiceUnavailable(reason: String) { screen?.showSavedVoiceUnavailable(reason = reason) }
    /* screen */ private fun showSpeechFailure(failure: TtsFailure, message: String, session: Int) { screen?.showSpeechFailure(failure = failure, message = message, session = session) }
    /* screen */ private fun showTranscriptionFailed(error: Throwable) { screen?.showTranscriptionFailed(error = error) }
    /* screen */ private var speechNotice: androidx.appcompat.app.AlertDialog?
        get() = screen?.speechNotice
        set(value) { screen?.speechNotice = value }


    internal var languageIdentifier: LanguageIdentifier? = null
    // Init states
    internal var isRecording = false
    internal var transcriptionInProgress = false
    internal var autoLangDetect = false
    internal var cancelState = false
    internal val sttGate = TtsRequestGate()
    // Init audio
    internal var recognizer: SpeechRecognizer? = null
    internal var recorder: MediaRecorder? = null
    // Hands-free conversation loop state
    internal var handsFreeUserSpoke = false
    internal var handsFreeStopped = false
    internal var handsFreeListenDeadline = 0L
    internal val handsFreeHandler = Handler(Looper.getMainLooper())
    // Hands-free silence-aware submission. The native recognizer ignores
    // EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS on most devices and
    // cuts off after ~2s of silence, so we buffer each fragment, restart the
    // mic, and only submit once the user has been quiet for the configured
    // silence window.
    internal var handsFreeBuffer: String = ""
    internal var handsFreeSubmitRunnable: Runnable? = null
    // Manual (single-turn) Google dictation. The OS recogniser ends its own
    // session after a short pause, which is why one press used to come back
    // after a single word. A manual dictation turn now buffers each fragment
    // and reopens the mic, so the turn ends when the USER taps the mic again —
    // the same press-to-start/press-to-stop control the Whisper button has.
    // Hands-free is untouched: it keeps ending turns on its own configured
    // Silence Wait timer.
    internal var dictationBuffer: String = ""
    internal var dictationStopRequested = false
    // Monotonic token guarding the readback→listen handoff. The mic can be
    // re-armed by either the TTS completion callback or the playback-state
    // watchdog (whichever notices the reply finished first); bumping this token
    // invalidates the other so the next turn is never started twice, and so a
    // stale watchdog from a previous reply can't fire after the loop moved on.
    // Volatile: written from the TTS completion callback (a binder thread) and
    // read by the watchdog poll on the main thread.
    @Volatile internal var handsFreeReadbackToken = 0L
    // True only while a hands-free *loop* readback is in flight. The TTS and
    // MediaPlayer completion callbacks fire for every utterance — including
    // manual speaker-button re-reads — and only a loop readback's completion
    // may re-arm the mic, so the completion handlers are gated on this flag.
    // Volatile for the same binder-thread/main-thread split as the token.
    @Volatile internal var handsFreeReadbackExpected = false
    // Consecutive failed attempts to open the mic for the next hands-free
    // turn. The recognition service / capture device can refuse a session
    // right after a readback (most often with the screen off); we rebuild and
    // retry a couple of times before declaring the loop dead.
    internal var handsFreeTurnRetries = 0
    // Guards the whisper engine's per-turn callbacks (end-of-turn, no-speech,
    // capture error) against arriving late, twice, or after the turn they
    // belong to was already torn down: each arm bumps the token, every
    // callback closure captures it, and a mismatch means "a different turn
    // owns the mic now — drop it". Without this, a stale callback from a dead
    // turn could end (or error out) the NEXT turn's capture. Main thread only.
    internal var whisperTurnToken = 0
    // Mid-turn capture failures (the engine's typed capture-error callback).
    // Deliberately separate from handsFreeTurnRetries: that budget covers
    // failures to OPEN the mic and resets on a successful arm — which would
    // let arm-ok/die-mid-turn cycles retry forever. This one only resets when
    // a turn actually completes (end of turn reached), so a capture that
    // keeps dying can never become an infinite automatic recovery loop.
    internal val whisperCaptureErrorBudget = org.teslasoft.assistant.stt.BoundedRetryBudget(2)
    // Readback watchdog cadence: how often to poll playback state, and how long
    // to wait for speech to start before assuming the utterance was lost.
    internal val HANDS_FREE_READBACK_POLL_MS = 250L
    internal val HANDS_FREE_READBACK_START_TIMEOUT_MS = 6000L
    internal val HANDS_FREE_HARD_FALLBACK_MS = 20_000L
    // How many consecutive "nothing audible" polls count as end of readback.
    // A single poll isn't trusted: tts.isSpeaking can blip false mid-utterance
    // (engine buffer underrun), and reopening the mic on that blip is what
    // used to mute the readback halfway through.
    internal val HANDS_FREE_READBACK_STOP_POLLS = 3
    // Keep-alive that spans the read-aloud *after* generation in the plain
    // (non-hands-free) path. The generation keep-alive is released the instant
    // the text stream ends (the generateResponse finally), but TTS playback
    // starts right after and would otherwise run with no foreground importance —
    // switch apps or turn the screen off and Android freezes the process, cutting
    // the reply off mid-sentence. Hands-free is already protected by
    // HandsFreeService, so this only guards plain read-aloud. It rides on the
    // ref-counted GenerationForegroundService and is driven by real playback
    // state plus a hard timeout (not the TTS completion callback, which is
    // unreliable across engines) so it can neither leak the wake lock nor release
    // while audio is still playing.
    private var readbackServiceHeld = false
    internal var readbackKeepAliveActive = false
    internal var readbackKeepAliveToken = 0
    // Dedicated handler so the poll is never swept away by the hands-free
    // teardown's removeCallbacksAndMessages(null); release is always explicit.
    internal val readbackKeepAliveHandler = Handler(Looper.getMainLooper())
    internal var onSpeechResultsScope: CoroutineScope? = null
    internal var whisperScope: CoroutineScope? = null
    internal var whisperPreloadScope: CoroutineScope? = null
    internal var processRecordingScope: CoroutineScope? = null
    internal var speakScope: CoroutineScope? = null
    // Joins the Voice Debug Log lines one voice moment writes at the same
    // instant into a single entry (see VoiceLogGroup).
    internal val voiceLogGroup = org.teslasoft.assistant.ui.chat.VoiceLogGroup { tag, level, message ->
        org.teslasoft.assistant.preferences.Logger.logAsync(this, "event", tag, level, message)
    }
    /** Ends the voice side of a conversation (listening, transcription and
     *  readback) without stopping the reply being received; that reply finishes,
     *  is saved and is not read aloud. */
    internal fun endVoiceKeepingReply() {
        replyReadbackEnded = true
        sttGate.cancel()
        whisperScope?.coroutineContext?.cancel(CancellationException("Voice ended"))
        whisperPreloadScope?.coroutineContext?.cancel(CancellationException("Voice ended"))
        speechSelectionGate.cancel()
        apiReadback?.stop()
        speakScope?.coroutineContext?.cancel(CancellationException("Voice ended"))
        handsFreeStopped = true
        handsFreeReadbackExpected = false
        handsFreeHandler.removeCallbacksAndMessages(null)
        handsFreeSubmitRunnable = null
        handsFreeBuffer = ""
    }
    /** True while a hands-free conversation is engaged (started from the
     *  conversation button and not yet stopped). The whole voice pipeline still
     *  gates its re-arm on [Preferences.getHandsFreeMode]; the conversation
     *  button is what flips that flag at runtime now (there is no settings
     *  toggle), and it is reset to false on every chat open so hands-free never
     *  auto-resumes. */
    internal fun isHandsFreeEngaged(): Boolean =
        handsFreeMode && !handsFreeStopped
    internal val speechListener = object : RecognitionListener {
        override fun onReadyForSpeech(params: Bundle?) { /* unused */ }
        override fun onBeginningOfSpeech() {
            handsFreeUserSpoke = true
            handsFreeTurnRetries = 0
            // User is talking again before the silence window elapsed; hold
            // the buffered transcript and wait for this fragment instead of
            // sending what we already have.
            handsFreeSubmitRunnable?.let { handsFreeHandler.removeCallbacks(it) }
            handsFreeSubmitRunnable = null
        }
        override fun onRmsChanged(rmsdB: Float) { /* unused */ }
        override fun onBufferReceived(buffer: ByteArray?) { /* unused */ }
        override fun onPartialResults(partialResults: Bundle?) { /* unused */ }
        override fun onEvent(eventType: Int, params: Bundle?) { /* unused */ }

        override fun onEndOfSpeech() {
            // In hands-free mode the loop manages the recording state itself.
            if (handsFreeMode && !handsFreeStopped) return
            // A manual dictation turn is ended by the user, not by the OS
            // recogniser deciding you paused. Keep the mic open.
            if (isRecording && !dictationStopRequested) return
            isRecording = false
            micIdle()
        }

        override fun onError(error: Int) {
            if (handsFreeMode && !cancelState && !handsFreeStopped && isRecording) {
                val harmless = error == SpeechRecognizer.ERROR_NO_MATCH || error == SpeechRecognizer.ERROR_SPEECH_TIMEOUT
                val waitingForFirstWord = !handsFreeUserSpoke && System.currentTimeMillis() < handsFreeListenDeadline
                val midUtterance = handsFreeBuffer.isNotEmpty() || handsFreeSubmitRunnable != null
                if (harmless && (waitingForFirstWord || midUtterance)) {
                    handsFreeHandler.postDelayed({
                        if (!isFinishing && !isDestroyed && isRecording && !handsFreeStopped && !cancelState) {
                            startRecognition(false)
                        }
                    }, 350)
                    return
                }
                // A session that dies with a real error before the user has
                // spoken is usually the recognition service refusing/dropping
                // the connection right after a readback re-arm (commonly with
                // the screen off, or ERROR_RECOGNIZER_BUSY while the previous
                // session is still releasing). Rebuild the recognizer and retry
                // before declaring the loop dead — silently stopping here is
                // the "mic never reopens after restarting a conversation" bug.
                if (!harmless && !handsFreeUserSpoke && handsFreeBuffer.isEmpty() &&
                    handsFreeTurnRetries < 2
                ) {
                    handsFreeTurnRetries++
                    logVoiceEvent("recognizer error $error before speech; " +
                            "rebuilding recognizer (retry $handsFreeTurnRetries)")
                    handsFreeHandler.postDelayed({
                        if (!isFinishing && !isDestroyed && isRecording && !handsFreeStopped && !cancelState) {
                            try { recognizer?.destroy() } catch (_: Exception) { /* ignore */ }
                            initSpeechListener()
                            startRecognition(false)
                        }
                    }, 400)
                    return
                }
                stopHandsFreeLoop("recognizer error $error (after ${handsFreeTurnRetries} rebuild retries)", notify = true)
                return
            }
            if (dictationStopRequested) {
                // The stop tap flushed an empty final session; deliver what was
                // already buffered rather than discarding the turn.
                finishDictationTurn()
                return
            }
            // A pause the recogniser reported as "no match"/"timeout" is not the
            // end of a manual turn. Reopen and keep listening.
            val pauseDuringDictation = isRecording &&
                (error == SpeechRecognizer.ERROR_NO_MATCH || error == SpeechRecognizer.ERROR_SPEECH_TIMEOUT)
            if (pauseDuringDictation) {
                restartDictation()
                return
            }
            dictationBuffer = ""
            isRecording = false
            micIdle()
        }

        override fun onResults(results: Bundle?) {
            if (cancelState) {
                cancelState = false

                btnMicro?.isEnabled = true
                btnSend?.isEnabled = true
                setGenerationProgressVisible(false)
                isRecording = false
                dictationBuffer = ""
                dictationStopRequested = false
                micIdle()
                return
            }

            // No barge-in: in hands-free mode, ignore any recognizer result that
            // lands while we're not actively listening — the reply is being read
            // back (handsFreeReadbackExpected), the loop has stopped, or this is
            // a late callback after cancel(). Acting on it would either
            // double-submit the turn or transcribe the assistant's own voice and
            // tear down the dark-red mic state mid-readback.
            if (handsFreeMode &&
                (handsFreeStopped || handsFreeReadbackExpected || !isRecording)
            ) {
                return
            }

            val matches = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
            val recognizedText = matches?.firstOrNull().orEmpty().trim()

            if (handsFreeMode && !handsFreeStopped && isRecording) {
                // Hands-free: buffer this fragment, keep the mic open, and
                // schedule submission after the configured silence window so
                // we honour the user's "give me time to think" setting even
                // though the OS recognizer cut us off early.
                if (recognizedText.isNotEmpty()) {
                    handsFreeBuffer = if (handsFreeBuffer.isEmpty()) recognizedText
                                      else "$handsFreeBuffer $recognizedText"
                }
                // Always (re)schedule submission when the buffer has content.
                // onBeginningOfSpeech cancels the pending submit when the user
                // starts talking again, but if the recognizer then returns
                // empty text (cough, hiccup) the submit was never rescheduled
                // and the buffered text was orphaned.
                if (handsFreeBuffer.isNotEmpty()) {
                    scheduleHandsFreeSubmit()
                }
                if (!isFinishing && !isDestroyed && !cancelState) {
                    handsFreeHandler.postDelayed({
                        if (!isFinishing && !isDestroyed && isRecording && !handsFreeStopped && !cancelState) {
                            startRecognition(false)
                        }
                    }, 80)
                }
                return
            }

            if (recognizedText.isNotEmpty()) {
                dictationBuffer = if (dictationBuffer.isEmpty()) recognizedText
                                  else "$dictationBuffer $recognizedText"
            }
            if (dictationStopRequested) {
                finishDictationTurn()
                return
            }
            if (isRecording) {
                // Mid-turn fragment: keep the mic open for the rest of what the
                // user is saying instead of submitting this piece on its own.
                restartDictation()
                return
            }
            isRecording = false
            micIdle()
            val dictated = dictationBuffer.trim()
            dictationBuffer = ""
            if (dictated.isNotEmpty()) submitRecognizedText(dictated)
        }
    }
    /** Reopen the recogniser for the rest of a manual dictation turn. */
    internal fun restartDictation() {
        if (isFinishing || isDestroyed || cancelState || !isRecording) return
        handsFreeHandler.postDelayed({
            if (!isFinishing && !isDestroyed && isRecording && !cancelState &&
                !dictationStopRequested && !handsFreeMode
            ) {
                startRecognition(false)
            }
        }, DICTATION_REOPEN_DELAY_MS)
    }
    /** Deliver a manual dictation turn the user ended with a second mic tap. */
    internal fun finishDictationTurn() {
        if (!dictationStopRequested) return
        dictationStopRequested = false
        val dictated = dictationBuffer.trim()
        dictationBuffer = ""
        isRecording = false
        micIdle()
        setGenerationProgressVisible(false)
        if (dictated.isNotEmpty()) submitRecognizedText(dictated)
    }
    /** §5 spoken approval, the deny-and-continue case: the utterance waits
     *  for the declined turn to finish (tool result plus final text), then
     *  submits as an ordinary message. Gives up silently after ~60s so a
     *  wedged turn cannot queue ghost messages forever. */
    internal fun submitRecognizedTextWhenIdle(recognizedText: String, attempt: Int = 0) {
        if (attempt > 120 || isFinishing || isDestroyed) return
        handsFreeHandler.postDelayed({
            if (isFinishing || isDestroyed) return@postDelayed
            if (isAiCurrentlyBusy()) {
                submitRecognizedTextWhenIdle(recognizedText, attempt + 1)
            } else {
                submitRecognizedText(recognizedText)
            }
        }, 500)
    }
    internal fun scheduleHandsFreeSubmit() {
        handsFreeSubmitRunnable?.let { handsFreeHandler.removeCallbacks(it) }
        val silenceMs = (preferences?.getHandsFreeSilenceSeconds() ?: 5).coerceAtLeast(1) * 1000L
        val runnable = Runnable {
            val text = handsFreeBuffer
            handsFreeBuffer = ""
            handsFreeSubmitRunnable = null
            if (text.isEmpty()) return@Runnable
            try { recognizer?.cancel() } catch (_: Exception) { /* ignore */ }
            isRecording = false
            micIdle()
            submitRecognizedText(text)
        }
        handsFreeSubmitRunnable = runnable
        handsFreeHandler.postDelayed(runnable, silenceMs)
    }
    /**
     * Whether a just-finished SINGLE-TURN transcription should be sent
     * automatically. Rules (owner, July 2026):
     *   - hands-free engaged → always send (the loop needs it; the Auto-send
     *     setting only governs the manual mic button),
     *   - manual mic turn → honor Auto-send ONLY when the box was empty. If the
     *     user had already typed something, the transcript must always be left
     *     for review and never auto-sent — it is inserted at the cursor instead.
     * [boxWasEmpty] must be sampled BEFORE the transcript is inserted.
     */
    internal fun shouldAutoSendTranscription(boxWasEmpty: Boolean): Boolean {
        if (isHandsFreeEngaged()) return true
        return preferences?.autoSend() == true && boxWasEmpty
    }
    private data class DeviceSettings(
        val language: Locale?,
        val voiceId: String?,
        val rate: Float,
        val pitch: Float
    )

    // The session outlives individual screens. Queue disposal behind any
    // in-flight Binder work, even when close() cancels the session scope.
    private val speechWorker = Dispatchers.IO.limitedParallelism(1)
    private var detectedLanguage: Locale? = null
    private val deviceSpeech = DeviceSpeech<TextToSpeech, DeviceSettings>(
        open = { complete ->
            TextToSpeech(applicationContext) { status ->
                mainHandler.post { complete(status == TextToSpeech.SUCCESS) }
            }
        },
        configure = { engine, settings, complete ->
            speechWorker.dispatch(kotlin.coroutines.EmptyCoroutineContext, Runnable {
                val warning = try {
                    configureDeviceVoice(engine, settings)
                } catch (e: Exception) {
                    Log.w("TTS", "Could not configure device voice", e)
                    "the active speech engine did not provide a voice list"
                }
                mainHandler.post { complete(warning) }
            })
        },
        dispose = { engine ->
            speechWorker.dispatch(kotlin.coroutines.EmptyCoroutineContext, Runnable {
                runCatching { engine.stop() }
                runCatching { engine.shutdown() }
            })
        },
        deadline = { expire ->
            val timeout = Runnable { expire() }
            mainHandler.postDelayed(timeout, HANDS_FREE_HARD_FALLBACK_MS)
            val cancel = { mainHandler.removeCallbacks(timeout) }
            cancel
        }
    )
    internal val pendingSpeak: String? get() = deviceSpeech.pendingText
    internal val tts: TextToSpeech? get() = deviceSpeech.ready

    private fun configureDeviceVoice(engine: TextToSpeech, settings: DeviceSettings): String? {
        settings.language?.let {
            val result = engine.setLanguage(it)
            if (result == TextToSpeech.LANG_MISSING_DATA || result == TextToSpeech.LANG_NOT_SUPPORTED) {
                Log.w("TTS", "Language missing or unsupported: $it")
            }
        }
        val id = settings.voiceId ?: return null
        val voices: Set<Voice>? = engine.voices
        if (voices == null) return "the active speech engine did not provide a voice list"
        val voice = voices.firstOrNull { it.name == id }
            ?: return "it is not available from the active speech engine (${engine.defaultEngine})"
        return if (engine.setVoice(voice) == TextToSpeech.ERROR) {
            "the active speech engine (${engine.defaultEngine}) rejected it"
        } else null
    }

    private fun prepareDeviceSpeech(message: String, session: Int, selected: TtsVoiceSelection) {
        fun current() = session == readbackSession && !isDestroyed && !deletingChat &&
            preferences?.getSelectedTtsVoice() == selected
        deviceSpeech.prepare(
            text = message,
            settings = {
                val prefs = preferences
                if (prefs == null || !current()) null else DeviceSettings(
                    if (autoLangDetect) detectedLanguage else LocaleParser.parse(prefs.getLanguage()),
                    if (autoLangDetect) null else selected.voiceId,
                    prefs.getTtsSpeechRate(), prefs.getTtsPitch()
                )
            },
            failed = {
                if (current()) {
                    showSavedVoiceUnavailable("the phone's default speech engine could not start")
                    finishApiReadback()
                }
            },
            play = { engine, spoken, warning, changed ->
                if (changed) {
                    engine.setOnUtteranceProgressListener(ttsProgressListener)
                    applyTtsDeliveryTuning(isRetry = false)
                    if (warning != null) showSavedVoiceUnavailable(warning)
                }
                if (current()) playDeviceChunk(engine, spoken, session)
            }
        )
    }


    internal var savedVoiceUnavailableShown = false
    internal var ttsUtteranceCounter: Long = 0
    // Readback session stamp, bumped by every user stop (stopReadback()).
    // speak() can be reached through async hops — ML Kit language detection,
    // a main-looper post, a TTS re-init — and a stop that lands inside one of
    // those hops used to lose the race: the queued speak() fired anyway and
    // the reply was read out AFTER the user said stop. Every readback captures
    // the stamp at pronounce()/speak() time and re-checks it right before
    // handing text to the engine; a stale stamp means "the user stopped this"
    // and the utterance is dropped.
    internal var readbackSession = 0
    internal val speechSelectionGate = TtsRequestGate()
    internal val speechRecoveryGate = TtsRequestGate()
    internal var apiReadback: TtsPlayback? = null
    internal var speechSettings: android.content.SharedPreferences? = null
    internal val speechSelectionListener = android.content.SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
        if (key == "selected_tts_voice") {
            // Selection changes invalidate pending speech without affecting chat generation.
            speechSelectionGate.cancel()
            runOnUiThread { stopReadback() }
        }
    }
    // Text handed to each queued TTS utterance, kept by id so an asynchronous
    // failure reports the chunk the engine actually rejected.
    internal val ttsUtteranceText = java.util.concurrent.ConcurrentHashMap<String, String>()
    // Only the final chunk completing means the whole reply finished. Earlier
    // chunks must not reopen the hands-free mic.
    internal var finalTtsUtteranceId: String? = null
    // Text not yet handed to the engine. Queue it only after the current chunk
    // finishes so recovery cannot replay completed text.
    internal var ttsRemainingText = ""
    internal var ttsChunkSession = 0
    // How far the engine actually got through the current utterance: the
    // character offset of the last speech range it reported via onRangeStart.
    // The failure retry resumes from here instead of replaying audio the user
    // already heard — an error arriving late in a long single-chunk reply used
    // to hand the ENTIRE already-spoken text back to the retry, so the whole
    // reply was read out twice, start to finish. An engine that never reports
    // ranges leaves this at 0, which keeps the old full-chunk retry as the
    // fallback. Guarded by the utterance id so a late callback from a flushed
    // utterance can't inflate the offset of the current one.
    @Volatile internal var ttsRangeUtteranceId: String? = null
    @Volatile internal var ttsSpokenRangeStart = 0
    // Did the current utterance actually begin speaking (onStart) before it
    // failed? Distinguishes "engine rejected it outright" from "failed
    // mid-synthesis" — the two have very different causes for the same -8.
    @Volatile internal var lastTtsUtteranceStarted = false
    // Consecutive failures for the current readback. A reply the engine keeps
    // rejecting is capped so it gives up after three errors instead of
    // re-initialising forever. Reset when a readback completes or a new one
    // starts.
    internal var ttsErrorRetries = 0
    internal val TTS_MAX_ERROR_RETRIES = 3
    internal val ttsProgressListener = object : UtteranceProgressListener() {
        override fun onStart(utteranceId: String?) {
            if (utteranceId == null || !ttsUtteranceText.containsKey(utteranceId)) return
            lastTtsUtteranceStarted = true
            logTtsLifecycle("TTS onStart engine=google utteranceId=$utteranceId")
        }
        override fun onRangeStart(utteranceId: String?, start: Int, end: Int, frame: Int) {
            // Progress marker for the failure retry: the engine is about to
            // speak [start, end) of the current utterance, so everything
            // before `start` has been said. Monotonic per utterance.
            if (utteranceId != null && utteranceId == ttsRangeUtteranceId &&
                start > ttsSpokenRangeStart
            ) {
                ttsSpokenRangeStart = start
                val base = ttsChunkBase
                if (base >= 0) {
                    readbackProgressed(
                        org.teslasoft.assistant.conversation.voice.HandsFreeRecoveryState.Voice.DEVICE,
                        org.teslasoft.assistant.conversation.voice.SentenceStarts.startOfSentence(readbackSpoken, base + start)
                    )
                }
            }
        }
        override fun onDone(utteranceId: String?) {
            if (Looper.myLooper() != Looper.getMainLooper()) {
                mainHandler.post { onDone(utteranceId) }
                return
            }
            if (utteranceId == null || ttsUtteranceText.remove(utteranceId) == null) return
            val isFinal = utteranceId == finalTtsUtteranceId
            logTtsLifecycle("TTS onDone engine=google utteranceId=$utteranceId final=$isFinal")
            if (!isFinal) {
                val remainingText = ttsRemainingText
                ttsRemainingText = ""
                val session = ttsChunkSession
                mainHandler.post {
                    if (remainingText.isNotEmpty()) speak(remainingText, session)
                }
                return
            }
            finalTtsUtteranceId = null
            // A real readback completed — clear the failure budget.
            ttsErrorRetries = 0
            runOnUiThread { adapter?.clearSpeakingPosition() }
            onHandsFreeReadbackFinished()
        }
        @Suppress("OverridingDeprecatedMember")
        override fun onError(utteranceId: String?) {
            Log.w("TTS", "TTS utterance error: $utteranceId")
            logTtsLifecycle("TTS onError engine=google utteranceId=$utteranceId code=null")
            handleTtsReadbackError(utteranceId, null)
        }
        override fun onError(utteranceId: String?, errorCode: Int) {
            Log.w("TTS", "TTS utterance error code $errorCode: $utteranceId")
            logTtsLifecycle("TTS onError engine=google utteranceId=$utteranceId code=$errorCode")
            handleTtsReadbackError(utteranceId, errorCode)
        }
    }
    /**
     * Common TTS readback-failure handler. Records the factual state at the
     * moment of failure (error code/name, the length of the text vs the engine's
     * max input length, the engine package, the voice/language) so a failure is
     * diagnosable instead of an opaque code, then either re-initialises the
     * engine and lets the loop continue, or — after three errors — gives up and
     * plays the existing response-failure tone. The hands-free handoff remains
     * the same as before.
     */
    internal fun handleTtsReadbackError(utteranceId: String?, errorCode: Int?) {
        if (Looper.myLooper() != Looper.getMainLooper()) {
            mainHandler.post { handleTtsReadbackError(utteranceId, errorCode) }
            return
        }
        // Ignore any extra callbacks after this readback has already given up.
        if (ttsErrorRetries >= TTS_MAX_ERROR_RETRIES) return

        // Claim this queued chunk exactly once. Some engines invoke both
        // onError overloads; removing the entry makes the duplicate a no-op.
        val failedId: String?
        val failedText = if (utteranceId != null) {
            failedId = utteranceId
            ttsUtteranceText.remove(utteranceId) ?: return
        } else {
            val entry = ttsUtteranceText.entries.firstOrNull() ?: return
            if (!ttsUtteranceText.remove(entry.key, entry.value)) return
            failedId = entry.key
            entry.value
        }
        val retrySession = ttsChunkSession
        // Resume from where the engine actually stopped speaking, not from the
        // top of the chunk. failedText is the WHOLE current chunk, so a failure
        // near the end of a long reply used to replay everything the user had
        // already heard ("it read the entire reply twice"). The last reported
        // speech range is the only reliable spoken-this-far marker; resuming at
        // its start repeats at most the final word or sentence. Offset 0 (no
        // ranges reported) keeps the old full-chunk retry.
        val spokenOffset = if (failedId == ttsRangeUtteranceId) {
            ttsSpokenRangeStart.coerceIn(0, failedText.length)
        } else 0
        val unsaidText = failedText.substring(spokenOffset) + ttsRemainingText
        ttsRemainingText = ""
        finalTtsUtteranceId = null
        ttsErrorRetries++
        val codeText = errorCode?.let { "$it ${ttsErrorName(it)}" } ?: "unknown"
        val maxLen = try { TextToSpeech.getMaxSpeechInputLength() } catch (_: Throwable) { -1 }
        val engineName = try { tts?.defaultEngine ?: "?" } catch (_: Throwable) { "?" }
        val voiceName = try { tts?.voice?.name ?: "?" } catch (_: Throwable) { "?" }
        val langName = try { tts?.voice?.locale?.toString() ?: "?" } catch (_: Throwable) { "?" }
        // Factual descriptors of the failing text. The log is local-only, but
        // keep the sample short and newline-free so it's one readable line. A
        // blank text or a non-ASCII character are the usual content causes of a
        // -8, and "started" tells reject-outright apart from fail-mid-synthesis.
        val len = failedText.length
        val blank = failedText.isBlank()
        val nonAscii = failedText.any { it.code > 127 }
        val sample = failedText.take(80).replace("\n", " ").replace("\r", " ")
        val sampleSuffix = if (len > 80) "…" else ""
        runOnUiThread {
            logVoiceEventAlways(
                "TTS readback failed (error $codeText), attempt $ttsErrorRetries/$TTS_MAX_ERROR_RETRIES: " +
                "text=$len chars${if (blank) " BLANK" else ""}${if (nonAscii) " has-non-ASCII" else ""}, " +
                "spokenBeforeFailure=$spokenOffset chars, " +
                "started=$lastTtsUtteranceStarted, engine max $maxLen, engine=$engineName, " +
                "voice=$voiceName, lang=$langName, sample=\"$sample$sampleSuffix\""
            )
            adapter?.clearSpeakingPosition()
        }
        if (ttsErrorRetries >= TTS_MAX_ERROR_RETRIES) {
            ttsUtteranceText.clear()
            runOnUiThread {
                logVoiceEventAlways("TTS gave up on this readback after $ttsErrorRetries failures; continuing without reading it aloud")
                playErrorSignal()
            }
            onHandsFreeReadbackFinished()
            return
        }
        if (unsaidText.isBlank()) {
            // The engine had already spoken the entire text when it failed (an
            // error delivered in place of onDone) — there is nothing left to
            // say, so finish the readback instead of re-initialising and
            // replaying it.
            runOnUiThread {
                logVoiceEventAlways("TTS failed after speaking the whole text; treating readback as finished")
                adapter?.clearSpeakingPosition()
            }
            onHandsFreeReadbackFinished()
            return
        }
        handsFreeReadbackToken++
        deviceSpeech.reset()
        mainHandler.post {
            if (retrySession == readbackSession && !isDestroyed && !deletingChat) {
                speak(unsaidText, retrySession)
            }
        }
    }
    internal fun ttsErrorName(code: Int): String = when (code) {
        TextToSpeech.ERROR -> "ERROR"
        TextToSpeech.ERROR_SYNTHESIS -> "ERROR_SYNTHESIS"
        TextToSpeech.ERROR_SERVICE -> "ERROR_SERVICE"
        TextToSpeech.ERROR_OUTPUT -> "ERROR_OUTPUT"
        TextToSpeech.ERROR_NETWORK -> "ERROR_NETWORK"
        TextToSpeech.ERROR_NETWORK_TIMEOUT -> "ERROR_NETWORK_TIMEOUT"
        TextToSpeech.ERROR_INVALID_REQUEST -> "ERROR_INVALID_REQUEST"
        TextToSpeech.ERROR_NOT_INSTALLED_YET -> "ERROR_NOT_INSTALLED_YET"
        else -> "(unknown)"
    }
    /**
     * Re-arm the mic after the assistant finishes reading a reply, so the
     * hands-free conversation keeps looping. Called both from the device-TTS
     * UtteranceProgressListener and from the OpenAI-voice MediaPlayer
     * completion — previously only the device-TTS path restarted, so picking
     * a cloud voice silently broke hands-free. Logs why it skipped a restart
     * to make this diagnosable from logcat.
     */
    internal fun maybeRestartHandsFreeAfterReadback() {
        val handsFree = handsFreeMode
        val effModel = preferences?.getEffectiveAudioModel()
        val sttSupported = effModel == "google" || effModel == "whisper-local"
        // Auto-send governs only the manual mic button (owner ruling, July
        // 2026); the hands-free loop always keeps listening after a readback.
        if (handsFree && sttSupported && !pendingScreenDialog.waiting && !cancelState && !handsFreeStopped && !isRecording &&
            !isFinishing && !isDestroyed
        ) {
            // If audio is somehow still audible (the watchdog can race the real
            // completion), opening the mic now would mute the rest of the
            // readback and let the recognizer transcribe the assistant's own
            // voice. Re-arm the watch and wait for playback to drain instead.
            val stillPlaying = (try { tts?.isSpeaking == true } catch (_: Exception) { false }) ||
                               (try { mediaPlayer?.isPlaying == true } catch (_: Exception) { false })
            if (stillPlaying) {
                handsFreeReadbackExpected = true
                beginHandsFreeReadbackWatch()
                return
            }
            handsFreeTurnRetries = 0
            val freshStart = listenAfterRecoveredReadback
            listenAfterRecoveredReadback = null
            if (freshStart != null) {
                // The recovered conversation's first listening turn starts as a fresh start does.
                voiceLogGroup.run { startHandsFreeListening(freshStart) }
                return
            }
            voiceLogGroup.run {
                logVoiceEvent("readback finished; reopening mic ($effModel)")
                if (effModel == "whisper-local") {
                    // Re-arm an on-device Whisper turn; the service and
                    // loop are already running so this is not a fresh turn.
                    startLocalWhisperHandsFreeTurn(freshTurn = false)
                } else {
                    isRecording = true
                    micHandsFreeActive(listening = true)
                    startRecognition(true)
                }
            }
        } else if (handsFree) {
            logVoiceEvent("mic NOT reopened after readback: engine=$effModel " +
                    "cancelled=$cancelState loopStopped=$handsFreeStopped alreadyRecording=$isRecording")
        }
    }
    /**
     * Single funnel for "the reply finished, open the mic for the next turn".
     * Both the TTS completion callback and the playback watchdog call this;
     * bumping the token means whichever arrives first wins and the other
     * becomes a no-op, so the next turn is started exactly once. Completions
     * for playback that is not a loop readback (a manual speaker-button
     * re-read) are ignored entirely — those must never reopen the mic.
     */
    internal fun onHandsFreeReadbackFinished() {
        if (!handsFreeReadbackExpected) return
        handsFreeReadbackExpected = false
        val endedChat = chatId
        org.teslasoft.assistant.conversation.voice.HandsFreeRecoveryStore.laterFor(endedChat, sessionId) {
            org.teslasoft.assistant.conversation.voice.HandsFreeRecoveryStore.readingEnded(applicationContext, endedChat, sessionId)
        }
        handsFreeReadbackToken++
        // TTS completion arrives on a binder thread, but all loop state
        // (isRecording, cancelState, …) is owned by the main thread. Deciding
        // off-thread on stale values could skip the restart permanently (the
        // token above already killed the watchdog), so hop threads first.
        if (Looper.myLooper() == Looper.getMainLooper()) {
            maybeRestartHandsFreeAfterReadback()
        } else {
            handsFreeHandler.post { maybeRestartHandsFreeAfterReadback() }
        }
    }
    /**
     * Safety net for the readback→listen handoff. The loop's primary trigger is
     * the TTS completion callback (device [ttsProgressListener] onDone or the
     * OpenAI MediaPlayer onCompletion), but those callbacks are not reliable
     * across the many TTS engines — a dropped one silently strands the mic,
     * which is the long-standing "hands-free never reopens the mic" bug. This
     * poller instead watches the real playback state: once it has seen audio
     * actually start and then stop, it re-arms the next turn. If speech never
     * starts within a hard timeout (engine swallowed the utterance entirely),
     * it re-arms anyway so the conversation can't dead-end. The token makes the
     * faster of the two paths win; the others no-op. Re-armed for every
     * hands-free readback from [pronounce].
     */
    internal fun beginHandsFreeReadbackWatch(
        startTimeoutMs: Long = HANDS_FREE_READBACK_START_TIMEOUT_MS
    ) {
        if (!handsFreeMode) return
        // Manual speaker-button re-reads are not loop readbacks and get no
        // watchdog — finishing one must not reopen the mic.
        if (!handsFreeReadbackExpected) return
        val token = ++handsFreeReadbackToken
        val startedAt = System.currentTimeMillis()
        var everPlaying = false
        var quietPolls = 0
        lateinit var poll: Runnable
        poll = Runnable {
            // Superseded by a faster completion path, or the loop ended.
            if (token != handsFreeReadbackToken) return@Runnable
            if (isFinishing || isDestroyed || cancelState || handsFreeStopped || isRecording) return@Runnable
            val playing = (try { tts?.isSpeaking == true } catch (_: Exception) { false }) ||
                          (try { mediaPlayer?.isPlaying == true } catch (_: Exception) { false })
            if (playing) {
                everPlaying = true
                quietPolls = 0
            } else if (everPlaying) {
                quietPolls++
            }
            val elapsed = System.currentTimeMillis() - startedAt
            when {
                // Readback was heard and has stayed quiet for several polls —
                // continue the loop. A single quiet poll isn't enough: engines
                // blip isSpeaking false mid-utterance, and reopening the mic on
                // a blip used to cut the readback off halfway through.
                everPlaying && quietPolls >= HANDS_FREE_READBACK_STOP_POLLS -> onHandsFreeReadbackFinished()
                // Speech never started in time and nothing is queued behind a
                // TTS re-init; assume the utterance was lost and re-arm so the
                // conversation doesn't dead-end.
                !everPlaying && !deviceSpeech.pending && elapsed > startTimeoutMs -> {
                    logVoiceEvent("readback never became audible within ${elapsed}ms; continuing the loop anyway")
                    onHandsFreeReadbackFinished()
                }
                // Absolute cap so a stuck TTS re-init can't strand the loop.
                !everPlaying && elapsed > HANDS_FREE_HARD_FALLBACK_MS -> {
                    logVoiceEvent("readback never started after ${elapsed}ms (hard fallback); continuing the loop anyway")
                    deviceSpeech.cancelPending()
                    onHandsFreeReadbackFinished()
                }
                else -> handsFreeHandler.postDelayed(poll, HANDS_FREE_READBACK_POLL_MS)
            }
        }
        handsFreeHandler.postDelayed(poll, HANDS_FREE_READBACK_POLL_MS)
    }
    private var tuningRetryEngine: TextToSpeech? = null
    /**
     * Applies the saved speech rate / pitch to the device TTS engine and
     * checks whether the engine ACCEPTED them. The Google engine can reject a
     * call made at the exact moment init completes (returns ERROR, throws
     * nothing) — the old code ignored the result, so the whole session spoke
     * at the engine's default rate, faster than the saved value, with no
     * trace ("the readback suddenly talks faster on a new session", owner
     * report July 11 2026). On rejection the SAME saved values are re-applied
     * exactly once, shortly after init (never per utterance, never a loop);
     * only rejection/fallback is logged — success is silent. The saved value,
     * UI, defaults and playback behavior are untouched. The system-wide
     * Android speech rate (Accessibility settings) multiplies the app's rate
     * and is external — it cannot be seen or changed from here.
     */
    internal fun applyTtsDeliveryTuning(isRetry: Boolean) {
        val engine = tts ?: return
        val prefs = preferences
        if (prefs == null) {
            // Settings not loaded yet — the engine would run at its default.
            // The one-shot retry re-reads the saved values once loaded.
            logVoiceEventAlways("TTS engine initialized before settings loaded — saved speech rate not applied" +
                    if (isRetry) " (retry also ran too early; this session may use the engine's default rate)"
                    else "; re-applying once shortly")
            if (!isRetry) scheduleTtsTuningRetry()
            return
        }
        val rate = prefs.getTtsSpeechRate()
        val pitch = prefs.getTtsPitch()
        val rateResult = try { engine.setSpeechRate(rate) } catch (_: Throwable) { TextToSpeech.ERROR }
        val pitchResult = try { engine.setPitch(pitch) } catch (_: Throwable) { TextToSpeech.ERROR }
        when (org.teslasoft.assistant.stt.TtsTuningPolicy.afterApply(rateResult, pitchResult, isRetry)) {
            org.teslasoft.assistant.stt.TtsTuningPolicy.Next.DONE -> {
                /* accepted — deliberately no successful-operation logging */
            }
            org.teslasoft.assistant.stt.TtsTuningPolicy.Next.RETRY_ONCE -> {
                logVoiceEventAlways("TTS engine rejected the saved delivery tuning at init " +
                        "(rate=$rate result=$rateResult, pitch=$pitch result=$pitchResult) — re-applying once")
                scheduleTtsTuningRetry()
            }
            org.teslasoft.assistant.stt.TtsTuningPolicy.Next.GIVE_UP -> {
                logVoiceEventAlways("TTS engine rejected the saved delivery tuning again on the retry " +
                        "(rate=$rate result=$rateResult, pitch=$pitch result=$pitchResult) — " +
                        "this session may speak at the engine's default rate")
            }
        }
    }
    internal fun scheduleTtsTuningRetry() {
        val engine = tts ?: return
        if (tuningRetryEngine === engine) return
        tuningRetryEngine = engine
        mainHandler.postDelayed({
            if (tuningRetryEngine === engine) {
                tuningRetryEngine = null
                if (!isDestroyed && tts === engine) applyTtsDeliveryTuning(isRetry = true)
            }
        }, 750)
    }
    @Suppress("DEPRECATION")
    internal fun startWhisper() {
        // Arm-time permission check (the tap entry point checks too; this
        // covers arms that don't come through it). Without the permission
        // MediaRecorder just throws, which used to read as a generic failure.
        if (!hasRecordAudioPermission()) {
            logVoiceEventAlways("microphone permission is missing/revoked — cannot start cloud-Whisper capture")
            micIdle()
            isRecording = false
            permissionResultLauncherV2?.launch(
                Intent(this, MicrophonePermissionActivity::class.java)
                    .setAction(Intent.ACTION_VIEW)
            )
            return
        }
        if (cancelState) {
            cancelState = false
            micIdle()
            isRecording = false
            return
        }
        ChatSessionRegistry.microphoneWanted(this)
        val r = if (Build.VERSION.SDK_INT >= 31) MediaRecorder(this) else MediaRecorder()
        try {
            r.setAudioSource(MediaRecorder.AudioSource.MIC)
            r.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
            r.setAudioEncoder(MediaRecorder.AudioEncoder.HE_AAC)
            r.setAudioChannels(1)
            r.setAudioSamplingRate(44100)
            r.setAudioEncodingBitRate(96000)
            r.setOutputFile("${externalCacheDir?.absolutePath}/tmp.m4a")
            r.prepare()
            // start() only runs when prepare() succeeded. It used to run
            // unconditionally AFTER the prepare-failure dialog was shown,
            // turning a handled setup failure into an IllegalStateException
            // crash. A start() failure is the same handled class.
            r.start()
        } catch (e: Exception) {
            try { r.release() } catch (_: Exception) { /* ignore */ }
            recorder = null
            logVoiceEventAlways("cloud-Whisper recorder setup failed: ${e.javaClass.simpleName}: ${e.message}")
            micIdle()
            isRecording = false
            screen?.let {
                MaterialAlertDialogBuilder(
                    it,
                    R.style.App_MaterialAlertDialog
                )
                    .setTitle(R.string.label_audio_error)
                    .setMessage(R.string.msg_audio_error)
                    .setPositiveButton(R.string.btn_close) { _, _ -> }
                    .show()
            }
            return
        }
        recorder = r
    }
    internal fun stopWhisper() {
        val activeRecorder = recorder
        recorder = null
        try {
            activeRecorder?.stop()
        } catch (_: Exception) {
            try { activeRecorder?.release() } catch (_: Exception) { /* ignore */ }
            restoreUIState()
            showAudioCaptureErrorDialog()
            return
        }
        try { activeRecorder?.release() } catch (_: Exception) { /* ignore */ }

        transcriptionInProgress = true
        micTranscribing()
        disableTurnControlsUnlessTheyAreStops()
        setGenerationProgressVisible(true)

        if (!cancelState) {
            whisperScope = CoroutineScope(Dispatchers.Main)

            whisperScope?.launch {
                setProgressStop {
                    sttGate.cancel()
                    cancel()
                    restoreUIState()
                }

                try {
                    processRecording()
                } catch (_: CancellationException) {
                    restoreUIState()
                }
            }
        } else {
            cancelState = false
            restoreUIState()
        }
    }
    // Sends the finished recording to the API Voice Service. On failure the
    // specific cause is shown and null is returned; nothing is typed or sent.
    internal suspend fun transcribeWithApiVoiceService(): String? {
        val app = applicationContext
        val audioPath = "${externalCacheDir?.absolutePath}/tmp.m4a"
        val token = sttGate.begin()
        val result = withContext(Dispatchers.IO) {
            runCatching {
                val settings = ApiSttSettings.get(app)
                val source = TtsAndroidServices.resolver(app).resolve(settings.target)
                val language = settings.language.takeIf { it != ApiSttSettings.LANGUAGE_AUTOMATIC }
                SttTransport().transcribe(source, java.io.File(audioPath), "m4a", language,
                    settings.vocabulary, token)
            }
        }
        val error = result.exceptionOrNull() ?: return result.getOrNull()
        if (error is CancellationException) throw error
        (error as? TtsException)?.failure?.let { TtsAndroidServices.recordProviderFailure(app, it) }
        restoreUIState()
        showTranscriptionFailed(error)
        return null
    }
    internal fun handleWhisperSpeechRecognition() {
        if (isRecording) {
            micIdle()
            isRecording = false
            stopWhisper()
        } else {
            if (!ApiSttSettings.isConfigured(this)) {
                showApiVoiceServiceMissingDialog()
                return
            }
            micRecording()
            isRecording = true

            if (ContextCompat.checkSelfPermission(
                    this, Manifest.permission.RECORD_AUDIO
                ) == PackageManager.PERMISSION_GRANTED
            ) {
                startWhisper()
            } else {
                permissionResultLauncherV2?.launch(
                    Intent(
                        this,
                        MicrophonePermissionActivity::class.java
                    ).setAction(Intent.ACTION_VIEW)
                )
            }
        }
    }
    internal fun handleLocalWhisperSpeechRecognition() {
        val handsFree = handsFreeMode

        if (isRecording) {
            if (handsFree) {
                // A tap during a hands-free listening turn ends the whole loop,
                // matching how a tap ends the Google hands-free conversation.
                logVadDiagnostics("manual-stop")
                stopHandsFreeLoop("mic button tapped while listening (whisper)")
                cancelOwnedWhisper()
            } else {
                micIdle()
                isRecording = false
                stopLocalWhisper()
            }
            return
        }

        // Pre-A55/A75 arm64 CPUs can't run the shipped native lib (built
        // with armv8.2 dotprod+fp16) without SIGILL. A leftover on-device
        // selection on such a phone moves to Google Dictation (owner ruling,
        // Oct 9 2026); settings shows on-device Whisper as Unavailable.
        if (!org.teslasoft.assistant.stt.NativeCpuSupport.isSupported()) {
            preferences?.setAudioModel("google")
            handleGoogleSpeechRecognition()
            return
        }

        if (!hasActiveLocalWhisperModel()) {
            // Never fall back to paid cloud Whisper: let the user pick.
            showLocalWhisperMissingDialog()
            return
        }

        if (ContextCompat.checkSelfPermission(
                this, Manifest.permission.RECORD_AUDIO
            ) == PackageManager.PERMISSION_GRANTED
        ) {
            if (handsFree) startLocalWhisperHandsFreeTurn(freshTurn = true)
            else startLocalWhisper()
        } else {
            permissionResultLauncherV2?.launch(
                Intent(this, MicrophonePermissionActivity::class.java)
                    .setAction(Intent.ACTION_VIEW)
            )
        }
    }
    // Selected on-device Whisper is usable only when the active model is one
    // we know and its file is actually on disk.
    internal fun hasActiveLocalWhisperModel(): Boolean {
        val activeModel = preferences?.getActiveLocalWhisperModel().orEmpty()
        return activeModel.isNotEmpty() &&
                LocalWhisperModels.byId(activeModel)?.let {
                    LocalWhisperStorage.isInstalled(this, it)
                } == true
    }
    /** True iff RECORD_AUDIO is granted right now. Re-checked before every arm
     *  (not just at the tap entry points) and on returning to the screen,
     *  because a permission revoked mid-session used to surface as ordinary
     *  "heard nothing" instead of naming the real cause. */
    internal fun hasRecordAudioPermission(): Boolean =
        ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) ==
                PackageManager.PERMISSION_GRANTED
    internal fun startLocalWhisper() {
        if (!hasRecordAudioPermission()) {
            // Distinct state, never "no speech": say exactly what is wrong in
            // the persistent Event log and send the user to the existing
            // microphone-permission screen (same one the tap entry points use).
            logVoiceEventAlways("microphone permission is missing/revoked — cannot start on-device capture")
            isRecording = false
            micIdle()
            permissionResultLauncherV2?.launch(
                Intent(this, MicrophonePermissionActivity::class.java)
                    .setAction(Intent.ACTION_VIEW)
            )
            return
        }
        ChatSessionRegistry.microphoneWanted(this)
        // Clean slate before opening the mic. If a previous turn left a capture
        // session alive that the UI lost track of (an orphan), the engine would
        // otherwise refuse this start as "busy" while the orphan keeps holding
        // the mic — the "it opens the mic, flips back, then errors, and then
        // won't work again" case. This also cancels any previous collection.
        cancelOwnedWhisper()
        micRecording()
        isRecording = true
        val token = ++whisperTurnToken
        // applicationContext lets the engine route capture to a Bluetooth
        // headset when one is connected (else the built-in mic).
        ChatSessionRegistry.microphoneWanted(this)
        val ok = LocalWhisperEngine.get().startRecording(
            context = applicationContext,
            onCaptureError = { reason, detail ->
                runOnUiThread { if (token == whisperTurnToken) onWhisperCaptureError(reason, detail) }
            }
        )
        if (!ok) {
            isRecording = false
            micIdle()
            showAudioCaptureErrorDialog()
            return
        }
        preloadActiveLocalWhisperModel()
    }
    /**
     * Hands-free Whisper turn. Whisper has no end-of-speech detection, so we
     * hand the engine a VAD config built from the same silence/no-speech
     * timers the Google hands-free loop uses, and let it tell us when the turn
     * is over. End-of-turn transcribes and submits (which reads the reply
     * aloud and re-arms the next turn); no-speech ends the loop. This makes
     * on-device Whisper behave like Google hands-free — the only difference
     * being the local transcription step.
     */
    internal fun startLocalWhisperHandsFreeTurn(freshTurn: Boolean) {
        Log.i("HandsFree", "startLocalWhisperHandsFreeTurn: freshTurn=$freshTurn " +
                "isRecording=$isRecording handsFreeStopped=$handsFreeStopped cancelState=$cancelState")
        // Permission is re-checked on EVERY arm, not just the tap entry point:
        // the auto re-arm after a readback used to open a doomed capture when
        // the permission had been revoked mid-session, and the failure then
        // masqueraded as "heard nothing". This is a distinct, always-logged
        // stop with the give-up cue, never a no-speech timeout.
        if (!hasRecordAudioPermission()) {
            logVoiceEventAlways("microphone permission is missing/revoked at " +
                    (if (freshTurn) "hands-free start" else "hands-free re-arm") +
                    " — stopping the loop (this is a permission problem, not silence)")
            isRecording = false
            stopHandsFreeLoop("microphone permission revoked", notify = true)
            return
        }
        if (freshTurn) {
            handsFreeStopped = false
            cancelState = false
            handsFreeTurnRetries = 0
            whisperCaptureErrorBudget.reset()
            // Same readback-interrupt reset as startRecognition(): a mic press
            // mid-readback must kill the readback's completion gate/watchdog and
            // silence the playback itself before the mic opens, or the VAD
            // listens to the assistant's own voice and stale loop state strands
            // the new turn (open mic that never registers anything).
            handsFreeReadbackExpected = false
            handsFreeReadbackToken++
            try {
                if (mediaPlayer?.isPlaying == true) {
                    mediaPlayer?.stop()
                    mediaPlayer?.reset()
                }
            } catch (_: Exception) { /* ignore */ }
            stopReadback()
            try { tts?.stop() } catch (_: Exception) { /* ignore */ }
            startHandsFreeService()
        }
        if (handsFreeStopped) return

        micHandsFreeActive(listening = true)
        isRecording = true

        val silenceMs = preferences!!.getHandsFreeSilenceSeconds().coerceAtLeast(1) * 1000L
        val noSpeechMs = preferences!!.getHandsFreeNoSpeechSeconds().coerceAtLeast(1) * 1000L
        val graceMs = if (freshTurn) 0L else 500L
        val vadMethod = preferences!!.getVadMethod()
        // Each detector has its own diagnostics toggle (Alert & Debug menu).
        // Silero used to piggyback on the WebRTC toggle, so its per-frame logs
        // couldn't be turned off independently of WebRTC.
        val vadLog = when (vadMethod) {
            org.teslasoft.assistant.stt.VadMethods.SILERO -> preferences!!.getVadLoggingSilero()
            org.teslasoft.assistant.stt.VadMethods.ENERGY -> preferences!!.getVadLoggingEnergy()
            else -> preferences!!.getVadLoggingWebrtc()
        }
        // The Silero session loads from assets and needs a Context; the
        // detector factory runs deeper down without one, so make sure the
        // runtime is resident before the turn starts. On failure the factory
        // falls back to Energy — say so, or the user tunes the wrong knobs.
        if (vadMethod == org.teslasoft.assistant.stt.VadMethods.SILERO &&
            !org.teslasoft.assistant.stt.SileroVadRuntime.ensureLoaded(applicationContext)
        ) {
            logVoiceEvent("Silero detector failed to load; this turn will use Energy detection")
        }
        // User-tuned energy gate (advanced voice settings): the field showed
        // the fixed gate discarding a quiet voice entirely, so the numbers are
        // theirs to adjust per device/mic.
        val tuning = org.teslasoft.assistant.stt.VadTuning(
            gateEnabled = preferences!!.getVadEnergyGateEnabled(),
            minSpeechRms = preferences!!.getVadMinSpeechRms().toDouble(),
            floorFactor = preferences!!.getVadFloorFactor().toDouble(),
            energyCeiling = preferences!!.getVadEnergyCeiling().toDouble(),
            hysteresisEnabled = preferences!!.getVadHysteresisEnabled(),
            hysteresisExitRatio = preferences!!.getVadHysteresisExitPercent() / 100.0,
            hangoverMs = preferences!!.getVadHangoverMs().toLong(),
            sileroThreshold = preferences!!.getVadSileroThreshold() / 100.0
        )
        // Every callback closure carries this turn's token; a late/duplicate
        // callback from an older turn (or from a session the engine already
        // cleaned up) compares stale and is dropped on the main thread.
        val token = ++whisperTurnToken
        ChatSessionRegistry.microphoneWanted(this)
        val ok = LocalWhisperEngine.get().startRecording(
            // applicationContext lets the engine route capture to a Bluetooth
            // headset when one is connected (else the built-in mic), re-checked
            // every turn so a headset connecting mid-conversation is picked up.
            context = applicationContext,
            vad = LocalWhisperEngine.VadConfig(
                silenceMs, noSpeechMs, vadMethod, preferences!!.getVadWebRtcMode(), graceMs, vadLog,
                tuning = tuning,
                minSpeechMs = preferences!!.getVadMinSpeechMs().toLong(),
                audioHealth = preferences!!.getAudioHealthLogging()
            ),
            onEndOfTurn = { runOnUiThread { if (token == whisperTurnToken) onHandsFreeWhisperEndOfTurn() } },
            onNoSpeechTimeout = { runOnUiThread { if (token == whisperTurnToken) onHandsFreeWhisperNoSpeech() } },
            onCaptureError = { reason, detail ->
                runOnUiThread { if (token == whisperTurnToken) onWhisperCaptureError(reason, detail) }
            }
        )
        if (!ok) {
            isRecording = false
            micIdle()
            // The capture device can be briefly unavailable right after a
            // readback (audio routing hasn't released, or the device only just
            // woke with the screen off). Retry before tearing the whole
            // conversation down — giving up on the first failure is the
            // "mic never reopens after the reply" symptom.
            if (!freshTurn && handsFreeTurnRetries < 2) {
                handsFreeTurnRetries++
                logVoiceEvent("whisper capture failed to start; retry $handsFreeTurnRetries")
                handsFreeHandler.postDelayed({
                    if (!isFinishing && !isDestroyed && !handsFreeStopped && !cancelState && !isRecording) {
                        startLocalWhisperHandsFreeTurn(freshTurn = false)
                    }
                }, 600)
                return
            }
            // The toast below is suppressed by the OS when the chat isn't the
            // foreground screen (settings open over it, screen off) — the
            // event log line above via stopHandsFreeLoop is the durable record.
            stopHandsFreeLoop("whisper capture failed to start (after $handsFreeTurnRetries retries)", notify = true)
            Toast.makeText(this, R.string.local_whisper_capture_failed, Toast.LENGTH_LONG).show()
            return
        }
        handsFreeTurnRetries = 0
        voiceLogGroup.run {
            logVoiceEvent(if (freshTurn) "listening turn started (mic button)" else "listening turn started (auto re-arm)")
            logMicRoute()
        }
        preloadActiveLocalWhisperModel()
    }
    /** VAD said the user finished speaking — transcribe + submit this turn. */
    internal fun onHandsFreeWhisperEndOfTurn() {
        Log.i("HandsFree", "onHandsFreeWhisperEndOfTurn: isRecording=$isRecording " +
                "handsFreeStopped=$handsFreeStopped cancelState=$cancelState")
        if (!isRecording || handsFreeStopped || cancelState) return
        isRecording = false
        // The turn made real progress — restore the mid-turn failure budget.
        whisperCaptureErrorBudget.reset()
        voiceLogGroup.run {
            logVoiceEvent("end of turn detected; transcribing")
            logVadDiagnostics("end-of-turn", showToast = false)
        }
        // stopLocalWhisper() transcribes the buffered audio and routes through
        // processLocalWhisperTranscript → generateResponse → speak; the
        // readback completion re-arms the next turn.
        stopLocalWhisper()
    }
    /** VAD saw no speech within the window — end the loop like Google does. */
    internal fun onHandsFreeWhisperNoSpeech() {
        if (handsFreeStopped) return
        voiceLogGroup.run {
            logVadDiagnostics("no-speech-timeout")
            stopHandsFreeLoop("no speech within the no-speech window", notify = true)
        }
        cancelOwnedWhisper()
    }
    /**
     * The engine's capture loop died on its own (AudioRecord read failure, a
     * crash inside the loop, or a wall-clock watchdog abort). This is the
     * explicit failure path — it is NEVER delivered as silence or an empty
     * transcript. The engine has already released the mic, the Bluetooth
     * route and the buffer; this side owns the UI state and the loop
     * decision: a bounded retry in hands-free (so one glitch doesn't end the
     * conversation), then a visible-and-audible stop through the same funnel
     * as every other loop ending. Manual push-to-talk resets to idle and
     * tells the user with the existing audio-error dialog. Late or duplicate
     * deliveries are filtered by the turn token before this runs.
     */
    internal fun onWhisperCaptureError(reason: org.teslasoft.assistant.stt.CaptureErrorReason, detail: String) =
        voiceLogGroup.run { onWhisperCaptureErrorGrouped(reason, detail) }
    internal fun onWhisperCaptureErrorGrouped(reason: org.teslasoft.assistant.stt.CaptureErrorReason, detail: String) {
        logVoiceEventAlways("on-device capture failed ($reason): $detail")
        val wasHandsFreeTurn = handsFreeMode &&
                !handsFreeStopped && !cancelState && isRecording
        isRecording = false
        if (wasHandsFreeTurn) {
            if (whisperCaptureErrorBudget.tryConsume()) {
                logVoiceEvent("re-arming after capture error (attempt ${whisperCaptureErrorBudget.attemptsUsed()})")
                handsFreeHandler.postDelayed({
                    if (!isFinishing && !isDestroyed && !handsFreeStopped && !cancelState && !isRecording) {
                        startLocalWhisperHandsFreeTurn(freshTurn = false)
                    }
                }, 600)
            } else {
                stopHandsFreeLoop("on-device capture failed repeatedly ($reason)", notify = true)
            }
            return
        }
        // Manual push-to-talk (or the loop is already down): back to idle. The
        // dialog matches the house persistent-message rule and reuses the
        // existing audio-error wording; hands-free never shows it (the give-up
        // chime + Event log are the screen-off signals there).
        micIdle()
        btnMicro?.isEnabled = true
        btnSend?.isEnabled = true
        setGenerationProgressVisible(false)
        if (!handsFreeMode) showAudioCaptureErrorDialog()
    }
    /** Surface the per-recording diagnostics when a hands-free turn ends. Two
     *  independent sources, each behind its own toggle: the active VAD detector
     *  ("was there speech?" — frames, RMS, gate, hysteresis) and Audio Health
     *  ("did the mic deliver usable audio?" — levels, clipping, route). When both
     *  are on they're written as two clearly-labelled lines in one entry so they
     *  read cleanly together. Toast for live feedback; Event log so the user can
     *  read it after the fact ("mic listens forever" / "never heard me").
     *
     *  [showToast] false for routine endings (every normal end-of-turn would
     *  otherwise toast over the conversation); the event log gets it either way. */
    internal fun logVadDiagnostics(reason: String, showToast: Boolean = true) {
        val engine = LocalWhisperEngine.get()
        val vadDiag = engine.lastVadDiagnostics()
        val audioHealthOn = preferences?.getAudioHealthLogging() == true
        val audioDiag = if (audioHealthOn) engine.lastAudioHealthDiagnostics() else ""

        // Toast = live feedback. The VAD line shows on the no-speech toast as
        // before (so "I heard nothing, here's why" works without diagnostics
        // mode); Audio Health adds its line only when the user enabled it.
        if (showToast) {
            val toastMsg = listOf(vadDiag, audioDiag).filter { it.isNotEmpty() }.joinToString("\n\n")
            if (toastMsg.isNotEmpty()) Toast.makeText(this, toastMsg, Toast.LENGTH_LONG).show()
        }

        // Persistent write: each source follows its own toggle, so turning all
        // of them off means no diagnostics spam in the Event log.
        val parts = ArrayList<String>()
        if (voiceDiagnosticsEnabled() && vadDiag.isNotEmpty()) parts.add("VAD: $vadDiag")
        if (audioHealthOn && audioDiag.isNotEmpty()) parts.add(audioDiag)
        if (parts.isEmpty()) return
        if (voiceLogGroup.offer("VoiceDiag", "debug", "$reason\n${parts.joinToString("\n")}")) return
        try {
            org.teslasoft.assistant.preferences.Logger.logAsync(this, "event", "VoiceDiag", "debug", "$reason\n${parts.joinToString("\n")}")
        } catch (_: Throwable) { /* never let diagnostics crash the loop */ }
    }
    /** True when the user has switched on any VAD logging toggle (Energy,
     *  WebRTC or Silero) — treated as "voice diagnostics mode". */
    internal fun voiceDiagnosticsEnabled(): Boolean {
        return preferences?.getVadLoggingWebrtc() == true ||
                preferences?.getVadLoggingEnergy() == true ||
                preferences?.getVadLoggingSilero() == true
    }
    /**
     * One timestamped line per meaningful voice-pipeline decision, written to
     * the persistent Event log (Settings -> Event log) whenever a VAD logging
     * toggle is on. The whole point of those toggles is letting the user report
     * voice failures intelligently — but the per-frame VAD output only goes to
     * logcat, which they can't see, and most loop decisions (re-arm, re-arm
     * skipped and why, capture failure, loop stop and why) used to log nowhere
     * persistent. This is the user-visible trail for "the mic never came back
     * and the event log was empty".
     */
    internal fun logVoiceEvent(message: String) {
        Log.i("VoiceLoop", message)
        if (!voiceDiagnosticsEnabled()) return
        if (voiceLogGroup.offer("VoiceLoop", "info", message)) return
        try {
            org.teslasoft.assistant.preferences.Logger.logAsync(this, "event", "VoiceLoop", "info", message)
        } catch (_: Throwable) { /* never let diagnostics crash the loop */ }
    }
    /** Like [logVoiceEvent] but always persists to the Event log, regardless of
     *  the VAD-logging toggles — for genuine failures (e.g. a TTS readback error)
     *  the user needs recorded even with per-turn diagnostics off. Callers must be
     *  bounded (e.g. the capped TTS retry path) so this can't spam the log. */
    internal fun logVoiceEventAlways(message: String) {
        Log.w("VoiceLoop", message)
        if (voiceLogGroup.offer("VoiceLoop", "warning", message)) return
        try {
            org.teslasoft.assistant.preferences.Logger.logAsync(this, "event", "VoiceLoop", "warning", message)
        } catch (_: Throwable) { /* never let diagnostics crash the loop */ }
    }
    /**
     * Text to Speech lifecycle diagnostic (owner instruction, Aug 16 2026):
     * one short line per TTS event — requested / onStart / onDone / onError /
     * skipped — for every turn where readback is expected, so a completed
     * reply that was never read aloud can be diagnosed: never reached
     * pronounce(), requested but never started, started then failed, or
     * completed normally (pointing at audio routing/output instead). Gated
     * only on its own recording toggle, independent of the VAD-logging
     * toggles [voiceDiagnosticsEnabled] gates — the point is to catch a rare,
     * unreproducible failure, so it must not depend on a separate diagnostics
     * setting also being on. Never includes the text being spoken.
     */
    internal fun logTtsLifecycle(event: String) {
        if (preferences?.getTtsLifecycleLogging() != true) return
        val turn = currentLifecycleTurnId.ifBlank { "none" }
        try {
            org.teslasoft.assistant.preferences.Logger.logAsync(
                this, "tts_lifecycle", "TTS", "info", "$event turn=$turn"
            )
        } catch (_: Throwable) { /* diagnostics must never disturb readback */ }
    }
    // Warm the model into RAM while the user is still talking so the
    // (multi-second, for the mid/large models) load overlaps with recording
    // instead of stalling on "Loading Whisper" after they stop. preload() is
    // idempotent and serialized internally, so it's a no-op once resident.
    internal fun preloadActiveLocalWhisperModel() {
        val activeModel = preferences?.getActiveLocalWhisperModel().orEmpty()
        if (activeModel.isNotEmpty()) {
            val appCtx = applicationContext
            whisperPreloadScope = CoroutineScope(Dispatchers.IO)
            whisperPreloadScope?.launch {
                try { LocalWhisperEngine.get().preload(appCtx, activeModel) } catch (_: Exception) { /* ignore */ }
            }
        }
    }
    internal fun stopLocalWhisper() = collectLocalWhisper(null)

    private fun collectLocalWhisper(retry: StoppedRecording?) {
        // This turn is being collected; any capture callback still in flight
        // (a duplicate end-of-turn, a racing error) belongs to the past.
        whisperTurnToken++
        // The token for THIS collection. Every stop funnel bumps whisperTurnToken,
        // so if it moves before transcription finishes the user stopped mid-way
        // and the result must be discarded (see the guard below).
        val turnToken = whisperTurnToken
        transcriptionInProgress = true
        micTranscribing()
        disableTurnControlsUnlessTheyAreStops()
        setGenerationProgressVisible(true)

        if (cancelState) {
            cancelState = false
            cancelOwnedWhisper()
            micIdle()
            isRecording = false
            restoreUIState()
            return
        }

        val scope = CoroutineScope(Dispatchers.Main)
        whisperScope = scope
        scope.launch {
            fun ownsTurn() = turnToken == whisperTurnToken && !closed && !deletingChat && !holdSavesForDeletion &&
                    ChatSessionRegistry.ownsMicrophone(this@ChatSession)
            if (!ownsTurn()) return@launch
            setProgressStop {
                if (isHandsFreeEngaged()) {
                    // In hands-free the red conversation button is hidden behind
                    // this cancel ring during transcription. Cancelling here only
                    // used to drop the transcription and restore the UI, leaving
                    // hands-free still engaged — so the button-reset was skipped
                    // and the red button reappeared, needing a second tap to
                    // actually stop. Cancelling mid-transcription in hands-free
                    // ends the whole conversation, so run the real stop funnel:
                    // it clears the loop flag and returns the button to its
                    // resting hands-free icon in one tap.
                    cancel()
                    cancelAllAiActivity(
                        "transcription cancel ring (hands-free)",
                        endedThrough = org.teslasoft.assistant.conversation.voice.HandsFreeEnding.stopPressedDuring(
                            org.teslasoft.assistant.conversation.voice.HandsFreePhase.TRANSCRIBING
                        )
                    )
                } else {
                    cancel()
                    cancelOwnedWhisper()
                    restoreUIState()
                }
            }

            try {
                val activeModel = preferences?.getActiveLocalWhisperModel().orEmpty()
                val engine = LocalWhisperEngine.get()
                val onPhase: (LocalWhisperEngine.Phase) -> Unit = { phase ->
                    if (ownsTurn()) {
                        // Surface progress in the input hint so the user can see
                        // whether they're waiting on the model load or the actual
                        // transcription (key for diagnosing the larger models).
                        messageInput?.hint = when (phase) {
                            LocalWhisperEngine.Phase.LOADING_MODEL -> getString(R.string.hint_loading_whisper)
                            LocalWhisperEngine.Phase.TRANSCRIBING -> getString(R.string.hint_transcribing)
                        }
                    }
                }
                val transcription = if (retry == null) {
                    engine.stopAndTranscribe(this@ChatSession, activeModel, onPhase = onPhase)
                } else {
                    engine.retryTranscription(this@ChatSession, activeModel, retry, onPhase)
                }
                // A replacement recording also owns the controls. Never reset it.
                if (!ownsTurn()) {
                    if (whisperScope === scope && !isRecording && !closed) restoreUIState()
                    return@launch
                }
                when (transcription) {
                    is LocalWhisperTranscription.Text -> if (retry == null) {
                        processLocalWhisperTranscript(transcription.text)
                    } else {
                        // An explicit retry is draft-only, even when auto-send is on.
                        restoreUIState()
                        playTranscriptionDoneSignal()
                        setComposerText(recoveredDraft(composerText(), transcription.text))
                    }
                    is LocalWhisperTranscription.NoTranscript -> if (retry == null) {
                        processLocalWhisperTranscript(null)
                    } else {
                        restoreUIState()
                        offerWhisperRetry(retry, retryFailure(retry, activeModel, transcription.outcome))
                    }
                    is LocalWhisperTranscription.Failed ->
                        handleLocalWhisperFailure(transcription.failure, transcription.recording ?: retry)
                }
            } catch (_: CancellationException) {
                if (whisperScope === scope && !isRecording && !closed) restoreUIState()
            } catch (e: Exception) {
                if (!ownsTurn()) return@launch
                if (retry != null) {
                    handleLocalWhisperFailure(retryFailure(retry,
                        preferences?.getActiveLocalWhisperModel().orEmpty(), e.javaClass.simpleName), retry)
                    return@launch
                }
                // Hands-free: a throwing transcription must not strand the
                // loop. restoreUIState() alone left HandsFreeService and any
                // Bluetooth mic route up while the mic never reopened — with
                // the screen off the user got no cue at all. Give up through
                // the one funnel that logs the reason, plays the give-up cue
                // and tears the loop down properly.
                if (handsFreeMode && !handsFreeStopped) {
                    logVoiceEventAlways("on-device transcription threw: ${e.message}")
                    stopHandsFreeLoop("on-device transcription threw", notify = true)
                } else {
                    Toast.makeText(this@ChatSession, "Failed to transcribe on device", Toast.LENGTH_SHORT).show()
                }
                restoreUIState()
            }
        }
    }
    private fun retryFailure(recording: StoppedRecording, model: String, reason: String) =
        LocalWhisperFailure(LocalWhisperFailure.Kind.NATIVE_ERROR, null, reason, model,
            recording.count / 16L, preferences?.getWhisperDecoder().orEmpty(), 0L, recording.turn)

    private fun offerWhisperRetry(recording: StoppedRecording, failure: LocalWhisperFailure) {
        // Queue before hands-free teardown so even a screen-off failure has an owner.
        val originalChat = chatId
        holdForScreen { shown, done ->
            val dialog = LocalWhisperFailedDialog.showRetry(shown, failure) choose@{ retry ->
                if (!screenVisible(shown)) return@choose false
                if (!pendingScreenDialog.waiting || originalChat != chatId || deletingChat || holdSavesForDeletion) {
                    done()
                    return@choose true
                }
                if (retry && !ChatSessionRegistry.claimForRetry(this)) {
                    Toast.makeText(shown, R.string.local_whisper_retry_busy, Toast.LENGTH_SHORT).show()
                    return@choose false
                }
                done()
                if (retry) collectLocalWhisper(recording)
                true
            }
            shown.trackHeldDialog(dialog)
        }
    }

    internal fun handleLocalWhisperFailure(failure: LocalWhisperFailure, recording: StoppedRecording? = null) {
        transcriptionInProgress = false
        val handsFree = handsFreeMode && !handsFreeStopped
        val mode = if (handsFree) LocalWhisperFailureReport.Mode.HANDS_FREE
        else LocalWhisperFailureReport.Mode.PUSH_TO_TALK
        LocalWhisperFailureReport.record(this, failure, mode)
        if (recording != null) offerWhisperRetry(recording, failure)
        if (handsFree) {
            voiceLogGroup.run {
                val reason = LocalWhisperFailureReport.handsFreeStopReason(failure)
                logVoiceEventAlways(reason)
                stopHandsFreeLoop(reason, notify = true)
            }
        } else if (recording == null) {
            screen?.let { LocalWhisperFailedDialog.show(it, failure) }
        }
        restoreUIState()
    }
    internal fun processLocalWhisperTranscript(transcription: String?) {
        // Mirrors the downstream half of processRecording(): if auto-send
        // is on, push the transcript as a user turn and kick generation;
        // otherwise drop it into the message input box.
        // Transcription phase is over either way — drop the status hint.
        transcriptionInProgress = false
        if (transcription.isNullOrBlank()) {
            restoreUIState()
            // Hands-free: a blank result (background noise tripped the VAD, or
            // whisper produced nothing) shouldn't end the conversation — just
            // re-open the mic for another turn.
            if (handsFreeMode && !handsFreeStopped && !cancelState) {
                logVoiceEvent("transcription came back empty; reopening mic")
                startLocalWhisperHandsFreeTurn(freshTurn = false)
            }
            return
        }
        playTranscriptionDoneSignal()
        // Sample the box BEFORE inserting (already-typed text never auto-sends).
        val boxWasEmpty = messageInput?.text.isNullOrEmpty()
        if (shouldAutoSendTranscription(boxWasEmpty)) {
            if (refuseOverLimitTranscript(transcription)) return
            disableAutoScroll = false
            putMessage(prefix + transcription + endSeparator, false)
            chatMessages.add(
                ChatMessage(
                    role = ChatRole.User,
                    content = prefix + transcription + endSeparator
                )
            )
            saveSettings()

            micIdle()
            disableTurnControlsUnlessTheyAreStops()
            setGenerationProgressVisible(true)

            processRecordingScope = CoroutineScope(Dispatchers.Main + turnFence.element())
            processRecordingScope?.launch {
                setProgressStop {
                    stopReplyFromProgress {
                        userRequestedStop = true
                        cancel()
                        restoreUIState()
                    }
                }
                try {
                    generateResponse(prefix + transcription + endSeparator, true)
                } catch (_: CancellationException) {
                    restoreUIState()
                }
            }
        } else {
            restoreUIState()
            insertTranscriptIntoBox(transcription)
        }
    }
    internal fun handleGoogleSpeechRecognition() {
        stopReadback()
        if (isRecording) {
            try {
                if (mediaPlayer?.isPlaying == true) {
                    mediaPlayer?.stop()
                    mediaPlayer?.reset()
                }
                tts?.stop()
            } catch (_: java.lang.Exception) {/* unused */}
            if (handsFreeMode) {
                stopHandsFreeLoop("mic button tapped while listening (google)")
            } else {
                // The user ends this turn. Ask the recogniser for its final
                // fragment, then deliver everything buffered so far. The
                // delayed fallback covers a device that answers a stop with
                // neither a result nor an error, so the words already spoken
                // are never stranded.
                dictationStopRequested = true
                micIdle()
                isRecording = false
                try { recognizer?.stopListening() } catch (_: Exception) { /* ignore */ }
                handsFreeHandler.postDelayed({
                    if (dictationStopRequested) finishDictationTurn()
                }, DICTATION_FINAL_RESULT_GRACE_MS)
            }
        } else {
            try {
                if (mediaPlayer?.isPlaying == true) {
                    mediaPlayer?.stop()
                    mediaPlayer?.reset()
                }
                tts?.stop()
            } catch (_: java.lang.Exception) {/* unused */}
            if (handsFreeMode) micHandsFreeActive(listening = true)
            else { dictationBuffer = ""; dictationStopRequested = false; micRecording() }
            if (ContextCompat.checkSelfPermission(
                    this, Manifest.permission.RECORD_AUDIO
                ) == PackageManager.PERMISSION_GRANTED
            ) {
                startRecognition()
            } else {
                permissionResultLauncher?.launch(
                    Intent(
                        this,
                        MicrophonePermissionActivity::class.java
                    ).setAction(Intent.ACTION_VIEW)
                )
            }

            isRecording = true
        }
    }
    internal fun initSpeechListener() {
        recognizer = SpeechRecognizer.createSpeechRecognizer(this)
        recognizer?.setRecognitionListener(speechListener)
    }
    /**
     * A manual turn — typed send or regenerate — while hands-free mode is on
     * counts as the user deliberately continuing the conversation, so it resumes
     * a loop that an earlier error (or a Hang Up) had stopped. Without this the
     * reply still reads back (readback keys off the mode toggle) but the mic
     * never reopens, because the loop-stopped flag is otherwise only cleared by a
     * fresh mic press — leaving the user talking to a dead mic after a regenerate.
     * Safe against error-loop spirals: it only re-arms after a successful,
     * user-initiated turn; a turn that errors again re-stops the loop as before.
     * No-op when the loop is already live, so a typed message mid-conversation
     * doesn't log or change anything.
     */
    internal fun resumeHandsFreeForManualTurn() {
        if (!handsFreeMode) return
        if (!handsFreeStopped && !cancelState) return
        handsFreeStopped = false
        cancelState = false
        handsFreeTurnRetries = 0
        startHandsFreeService()
        logVoiceEvent("manual turn restored the hands-free loop and restarted its keep-alive service after a prior error/hang-up")
    }
    internal fun startRecognition(freshTurn: Boolean = true) {
        // Re-checked on every arm (the tap entry point checks too, but the
        // hands-free restarts and re-arms come straight here): with the
        // permission revoked the recognizer just errors opaquely, and the
        // failure used to read as a recognizer problem instead of naming the
        // permission.
        if (!hasRecordAudioPermission()) {
            logVoiceEventAlways("microphone permission is missing/revoked at " +
                    (if (freshTurn) "recognition start" else "recognition re-arm") +
                    " — not opening the mic (this is a permission problem, not silence)")
            if (handsFreeMode && !handsFreeStopped) {
                stopHandsFreeLoop("microphone permission revoked", notify = true)
            } else {
                isRecording = false
                micIdle()
            }
            return
        }
        ChatSessionRegistry.microphoneWanted(this)
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
        intent.putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
        intent.putExtra(RecognizerIntent.EXTRA_LANGUAGE, LocaleParser.parse(preferences!!.getDictationLanguage()))
        intent.putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)

        if (handsFreeMode) {
            if (freshTurn) {
                handsFreeUserSpoke = false
                handsFreeStopped = false
                cancelState = false
                handsFreeTurnRetries = 0
                // A fresh turn can start mid-readback (mic press interrupting
                // the assistant). The interrupted readback's completion gate and
                // watchdog must die here: left set, the no-barge-in gate in
                // onResults() silently drops every transcript of the new turn —
                // mic visibly open, nothing ever registered — and the watchdog
                // can never clear the flag because it bails out while
                // isRecording is true.
                handsFreeReadbackExpected = false
                handsFreeReadbackToken++
                handsFreeListenDeadline = System.currentTimeMillis() +
                        preferences!!.getHandsFreeNoSpeechSeconds().coerceAtLeast(1) * 1000L
                handsFreeBuffer = ""
                handsFreeSubmitRunnable?.let { handsFreeHandler.removeCallbacks(it) }
                handsFreeSubmitRunnable = null
                startHandsFreeService()
            }
            // Best-effort: ask the recognizer to tolerate longer pauses so the
            // user has time to think. Some engines ignore these; the restart
            // logic in the listener backs them up.
            val silenceMs = preferences!!.getHandsFreeSilenceSeconds().coerceAtLeast(1) * 1000L
            intent.putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, silenceMs)
            intent.putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS, silenceMs)
            intent.putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_MINIMUM_LENGTH_MILLIS, 1500L)
        }

        recognizer?.startListening(intent)
    }
    internal fun stopHandsFreeLoop(reason: String = "unspecified", notify: Boolean = false) {
        // The reason lands in the event log: "the mic never reopened" is only
        // diagnosable if every loop ending says why it ended.
        logVoiceEvent("hands-free loop stopped: $reason")
        // notify = the loop gave up on its own (heard nothing / couldn't capture),
        // not a user tap. Play an audible cue so a hands-free user with the screen
        // off knows it stopped listening and is waiting for them, rather than
        // sitting in silence assuming it's still listening.
        if (notify) playNoSpeechSignal()
        whisperTurnToken++ // invalidate any whisper turn callback still in flight
        handsFreeStopped = true
        handsFreeReadbackExpected = false
        handsFreeReadbackToken++ // invalidate any in-flight readback watchdog
        handsFreeHandler.removeCallbacksAndMessages(null)
        handsFreeSubmitRunnable = null
        handsFreeBuffer = ""
        try { recognizer?.stopListening() } catch (_: Exception) { /* ignore */ }
        // Release any Bluetooth SCO routing the Whisper engine took for capture
        // so the headset isn't left in call mode after the loop ends (no-op for
        // the Google STT path, which never routed). End-of-turn keeps the route
        // up between turns; only a real loop stop tears it down.
        try { clearOwnedMicRouting() } catch (_: Exception) { /* ignore */ }
        isRecording = false
        micIdle()
        // The conversation is over: clear the engaged flag (there is no settings
        // toggle any more — the button is the only control) and return the
        // conversation/send button from its red "live" look to resting.
        setHandsFreeEngaged(false)
        refreshConversationButton()
        stopHandsFreeService("loop stopped: $reason")
    }
    /** A failed turn must not silently re-arm the hands-free loop. Otherwise a
     *  single error (overloaded model, dropped connection, etc.) becomes an
     *  endless retry cycle that keeps erroring without the user touching the
     *  mic. Stopping the loop here means a fresh mic tap is required to resume. */
    internal fun stopHandsFreeOnError() {
        if (handsFreeMode) {
            runOnUiThread { stopHandsFreeLoop("the response failed with an error") }
        }
    }
    /** Engage hands-free from the conversation button. Flips the runtime flag the
     *  pipeline gates on and starts the loop through the engine's existing
     *  hands-free entry point (the handlers take their hands-free branch because
     *  the flag is now on). Only Google STT and on-device Whisper can detect
     *  end-of-speech and therefore loop; cloud Whisper cannot, so on that engine
     *  the button just runs a single transcription turn (never engaging a loop
     *  that could never re-arm and would strand the flag on). */
    internal fun startHandsFreeByUser() = startHandsFree(recovered = null)

    /**
     * Starts the hands-free conversation the way the conversation button
     * does. [recovered] is the readback to finish when this chat is
     * recovering a conversation Android ended: it is finished first, and the
     * conversation then listens. A recovered start never cancels anything; it
     * listens to answer an image still waiting for Create or Cancel.
     */
    private fun startHandsFree(recovered: RecoveredReadback?) {
        if (setupBlocksSend(preferences, handsFree = true)) return
        if (chatStorageUnavailable) return
        if (isAiCurrentlyBusy()) {
            if (recovered == null) {
                cancelAllAiActivity("conversation button tap (busy) on this screen")
                return
            }
            if (pendingImageConfirmation == null) return
        }
        var engine = preferences!!.getEffectiveAudioModel()
        if (engine == "whisper-local" && !org.teslasoft.assistant.stt.NativeCpuSupport.isSupported()) {
            preferences?.setAudioModel("google")
            engine = "google"
        }
        if (engine != "google" && engine != "whisper-local") {
            // Cloud Whisper: no end-of-speech detection → no loop. Fall back to a
            // single capture, exactly like the mic button, without engaging
            // hands-free.
            handleWhisperSpeechRecognition()
            return
        }
        if (engine == "whisper-local" && !hasActiveLocalWhisperModel()) {
            showLocalWhisperMissingDialog()
            return
        }
        if (!hasRecordAudioPermission()) {
            permissionResultLauncherV2?.launch(Intent(this, MicrophonePermissionActivity::class.java).setAction(Intent.ACTION_VIEW))
            return
        }
        ChatSessionRegistry.microphoneWanted(this)
        setHandsFreeEngaged(true)
        handsFreeStopped = false
        voiceLogGroup.run {
            logVoiceEvent(
                if (recovered == null) "hands-free engaged (conversation button)"
                else "hands-free engaged (recovered after Android ended the app)"
            )
            if (recovered != null && recovered.plan !is org.teslasoft.assistant.conversation.voice.ReadbackRecovery.None &&
                recovered.plan !is org.teslasoft.assistant.conversation.voice.ReadbackRecovery.Skip &&
                pendingImageConfirmation == null
            ) {
                finishRecoveredReadback(recovered, engine)
            } else {
                startHandsFreeListening(engine)
            }
        }
    }

    /** Opens the microphone for a hands-free conversation that is starting. */
    private fun startHandsFreeListening(engine: String) {
        if (engine == "google") handleGoogleSpeechRecognition() else handleLocalWhisperSpeechRecognition()
    }

    /** The reply a recovering conversation was reading when Android ended the app, and how to finish it. */
    internal class RecoveredReadback(
        val row: Map<String, Any>,
        val spoken: String,
        val plan: org.teslasoft.assistant.conversation.voice.ReadbackRecovery
    )

    /** The engine to start listening with once a recovered readback finishes; null otherwise. */
    private var listenAfterRecoveredReadback: String? = null
    /** The next API readback plays only the preserved audio, from where it stopped. */
    private var preservedAudioOnly = false

    /**
     * Finishes the interrupted readback: the phone's voice reads the rest
     * from the saved sentence, or the preserved API audio plays from where it
     * stopped. Its ending starts listening as a fresh start does.
     */
    private fun finishRecoveredReadback(recovered: RecoveredReadback, engine: String) {
        startHandsFreeService()
        handsFreeReadbackExpected = true
        listenAfterRecoveredReadback = engine
        micHandsFreeActive(listening = false)
        beginHandsFreeReadbackWatch(startTimeoutMs = HANDS_FREE_HARD_FALLBACK_MS)
        ttsErrorRetries = 0
        ttsRemainingText = ""
        finalTtsUtteranceId = null
        ttsUtteranceText.clear()
        beginReadback(recovered.row, recovered.spoken)
        when (val plan = recovered.plan) {
            is org.teslasoft.assistant.conversation.voice.ReadbackRecovery.Device -> speak(plan.text)
            org.teslasoft.assistant.conversation.voice.ReadbackRecovery.PreservedAudio -> {
                preservedAudioOnly = true
                speak(recovered.spoken)
            }
            else -> onHandsFreeReadbackFinished()
        }
    }

    /**
     * This chat is opening after Android ended the app during its hands-free
     * conversation (and the Conversation Interrupted notification was not
     * dismissed): the recovery is used up, the unfinished readback is
     * finished where it can be exactly, and the conversation listens again.
     * Nothing is sent or synthesized again.
     */
    internal fun recoverInterruptedHandsFree() {
        if (chatId.isBlank() || chatStorageUnavailable) return
        val state = org.teslasoft.assistant.conversation.voice.HandsFreeRecoveryStore.read(this) ?: return
        if (!state.recovers || state.chatId != chatId) return
        if (!org.teslasoft.assistant.conversation.voice.HandsFreeRecoveryStore.consume(this, state.interruptionId)) return
        org.teslasoft.assistant.service.HandsFreeRecoveryNotice.cancel(this)
        val saved = state.readback
        val row = saved?.let { readback ->
            messages.firstOrNull {
                it["isBot"] == true && org.teslasoft.assistant.preferences.MessageIdentity.idOf(it) == readback.messageId
            }
        }
        val spoken = row?.let { toSpokenText(it["message"].toString()) }
        // Only the voice kind still selected can play its own kind of
        // recovery; the preserved API audio is proven again when it is played.
        val apiSelected = preferences?.getSelectedTtsVoice()?.kind == TtsVoiceKind.API
        val plan = org.teslasoft.assistant.conversation.voice.HandsFreeRecoveryRules.readback(
            saved,
            spoken.takeIf {
                saved == null || (saved.voice == org.teslasoft.assistant.conversation.voice.HandsFreeRecoveryState.Voice.API) == apiSelected
            },
            preservedAudioMatches = apiSelected
        )
        voiceLogGroup.run {
        if (saved != null) {
            val voice = saved.voice.name.lowercase()
            logVoiceEventAlways(when (plan) {
                is org.teslasoft.assistant.conversation.voice.ReadbackRecovery.Device ->
                    "recovering the interrupted readback with the phone's voice from character ${plan.offset} " +
                        "of ${spoken?.length ?: 0}, then listening"
                org.teslasoft.assistant.conversation.voice.ReadbackRecovery.PreservedAudio ->
                    "recovering the interrupted readback from the preserved voice audio, then listening"
                org.teslasoft.assistant.conversation.voice.ReadbackRecovery.None ->
                    "the interrupted readback had already reached the end; listening"
                org.teslasoft.assistant.conversation.voice.ReadbackRecovery.Skip -> "recovered readback skipped: " + when {
                    row == null -> "the reply being read ($voice voice) is no longer in the chat"
                    (saved.voice == org.teslasoft.assistant.conversation.voice.HandsFreeRecoveryState.Voice.API) != apiSelected ->
                        "the selected voice changed from the $voice voice used for the readback"
                    else -> "the reply's text changed since it was read"
                } + "; listening"
            })
        }
        startHandsFree(
            if (row != null && spoken != null) RecoveredReadback(row, spoken, plan)
            else RecoveredReadback(emptyMap(), "", plan)
        )
        }
    }
    /** Stop hands-free from the conversation button. cancelAllAiActivity is the
     *  same full teardown the mic-tap stop and the notification Hang Up use
     *  (cancels a still-streaming reply, silences readback, closes the mic, stops
     *  the service) and already clears the engaged flag and resets this button. */
    internal fun stopHandsFreeByUser() {
        voiceLogGroup.run {
            logVoiceEvent("hands-free stopped (conversation button)")
            cancelAllAiActivity(
                "conversation button tap (stop hands-free)",
                endedThrough = org.teslasoft.assistant.conversation.voice.HandsFreeEnding.stopPressedDuring(
                    if (handsFreeReadbackExpected) org.teslasoft.assistant.conversation.voice.HandsFreePhase.READING
                    else org.teslasoft.assistant.conversation.voice.HandsFreePhase.LISTENING
                )
            )
        }
    }
    /** Silences readback for the rest of the current reply (voice was ended). */
    internal var replyReadbackEnded = false
    /**
     * Silence any readback, current or queued, and make sure nothing can start
     * one behind the user's back: bumps [readbackSession] (kills speak() calls
     * still in an async hop), drops pending speech (an utterance parked behind
     * a TTS re-init used to survive a stop and play AFTER it), stops both audio
     * paths, cancels an in-flight cloud-voice fetch, and releases the
     * read-aloud keep-alive so the notification bar clears instead of a silent
     * service holding a wake lock.
     */
    internal fun stopReadback() {
        readbackSession++
        speechSelectionGate.cancel()
        speechNotice?.dismiss()
        apiReadback?.stop()
        deviceSpeech.cancelPending()
        ttsRemainingText = ""
        finalTtsUtteranceId = null
        ttsUtteranceText.clear()
        try { tts?.stop() } catch (_: Exception) { /* ignore */ }
        try {
            if (mediaPlayer?.isPlaying == true) {
                mediaPlayer?.stop()
                mediaPlayer?.reset()
            }
        } catch (_: Exception) { /* ignore */ }
        try { speakScope?.coroutineContext?.cancel(CancellationException("Readback stopped by user")) } catch (_: Exception) { /* ignore */ }
        adapter?.clearSpeakingPosition()
        releaseReadbackKeepAlive()
    }
    /**
     * Begin holding the process at foreground importance while the plain
     * read-aloud plays. Idempotent: a second call while already held is a no-op.
     * The poll watches actual playback (tts.isSpeaking / mediaPlayer.isPlaying)
     * and releases once audio has been heard and then stayed quiet, or once a
     * hard cap elapses with no audio (engine swallowed the utterance) — never
     * earlier, so a slow OpenAI-voice fetch can't drop the guard before playback
     * starts.
     */
    internal fun acquireReadbackKeepAlive() {
        if (readbackKeepAliveActive) return
        readbackKeepAliveActive = true
        readbackServiceHeld = GenerationForegroundService.begin(this, chatId, chatName, reading = true, owner = owner)
        // A plain (non-hands-free) read-aloud is starting — the auto read-after-reply
        // or a manual speaker re-read. Turn the mic into a STOP control so a tap
        // stops the readback (during hands-free the mic is hidden instead, so skip).
        if (!isHandsFreeEngaged()) runOnUiThread { micReadbackStop() }
        val token = ++readbackKeepAliveToken
        val startedAt = System.currentTimeMillis()
        var everPlaying = false
        var quietPolls = 0
        lateinit var poll: Runnable
        poll = Runnable {
            if (token != readbackKeepAliveToken || !readbackKeepAliveActive) return@Runnable
            val playing = (try { tts?.isSpeaking == true } catch (_: Exception) { false }) ||
                          (try { mediaPlayer?.isPlaying == true } catch (_: Exception) { false })
            if (playing) { everPlaying = true; quietPolls = 0 } else if (everPlaying) quietPolls++
            val elapsed = System.currentTimeMillis() - startedAt
            when {
                everPlaying && quietPolls >= HANDS_FREE_READBACK_STOP_POLLS -> releaseReadbackKeepAlive()
                // Audio never became audible within the hard cap: assume the
                // utterance was lost rather than hold the wake lock forever.
                !everPlaying && elapsed > HANDS_FREE_HARD_FALLBACK_MS -> releaseReadbackKeepAlive()
                else -> readbackKeepAliveHandler.postDelayed(poll, HANDS_FREE_READBACK_POLL_MS)
            }
        }
        readbackKeepAliveHandler.postDelayed(poll, HANDS_FREE_READBACK_POLL_MS)
    }
    /** Release the read-aloud keep-alive if held. Idempotent. */
    internal fun releaseReadbackKeepAlive() {
        if (!readbackKeepAliveActive) return
        readbackKeepAliveActive = false
        readbackKeepAliveToken++ // stop any in-flight poll
        if (readbackServiceHeld) GenerationForegroundService.end(this, reading = true, owner = owner)
        readbackServiceHeld = false
        // The plain read-aloud is over — drop the mic's STOP look back to idle
        // (unless a hands-free conversation is running, where the mic stays hidden).
        if (!isHandsFreeEngaged()) runOnUiThread { micIdle() }
    }
    internal fun startHandsFreeService() {
        ensurePostNotificationsPermission()
        // Saved before anything can end the process, so a conversation Android
        // ends is recovered (and one that ends while the app runs is cleared).
        val startedChat = chatId
        val startedName = chatName
        org.teslasoft.assistant.conversation.voice.HandsFreeRecoveryStore.started(applicationContext, startedChat, startedName, sessionId)
        org.teslasoft.assistant.conversation.voice.VoiceMemoryRelief.handsFreeStarted(this)
        try {
            HandsFreeService.start(this, owner, chatName)
        } catch (e: Exception) {
            // The loop still runs without the keep-alive, but the failure used
            // to leave no trace anywhere — screen-off protection was silently
            // missing when the session later died. One line per fresh loop
            // start, ungated. (On Android 14+, a revoked mic permission makes
            // this very start throw SecurityException — the line names it.)
            logVoiceEventAlways("HandsFreeService failed to start: ${e.javaClass.simpleName}: ${e.message} — " +
                    "hands-free continues WITHOUT the screen-off keep-alive")
        }
    }
    internal fun stopHandsFreeService(reason: String) {
        // Another chat's conversation (running without its screen) keeps its service.
        val serviceOwned = HandsFreeService.runningFor(owner)
        // The conversation ended while the app ran: there is nothing to recover.
        val endedChat = chatId
        org.teslasoft.assistant.conversation.voice.HandsFreeRecoveryStore.clearFor(applicationContext, endedChat, sessionId)
        org.teslasoft.assistant.conversation.voice.VoiceMemoryRelief.handsFreeEnded(this)
        // Voice Debug records a running conversation ending, and why.
        if (serviceOwned) {
            org.teslasoft.assistant.util.ResourceDiagnostics.handsFreeEnded(this, reason)
        }
        try {
            HandsFreeService.stop(this, owner)
        } catch (_: Exception) { /* ignore */ }
        // With no screen, the conversation was the loop: it ends with it.
        if (screen == null && !closed && !ending) runOnUiThread { endWithoutScreen(reason) }
    }
    /** True when this turn is part of voice interaction (hands-free mode, an
     *  active recording, or a pending readback). Used for the `Voice` flag on the
     *  Error Log entry (see ERROR_CODES.md). */
    internal fun isVoiceLive(): Boolean =
        handsFreeMode || isRecording || handsFreeReadbackExpected
    /** Short name for an AudioDeviceInfo type, for the AudioRoute diagnostics. */
    internal fun audioDeviceTypeName(type: Int): String = when (type) {
        android.media.AudioDeviceInfo.TYPE_BLUETOOTH_SCO -> "bluetooth_sco"
        android.media.AudioDeviceInfo.TYPE_BLUETOOTH_A2DP -> "bluetooth_a2dp"
        android.media.AudioDeviceInfo.TYPE_WIRED_HEADSET -> "wired_headset"
        android.media.AudioDeviceInfo.TYPE_WIRED_HEADPHONES -> "wired_headphones"
        android.media.AudioDeviceInfo.TYPE_USB_HEADSET -> "usb_headset"
        android.media.AudioDeviceInfo.TYPE_USB_DEVICE -> "usb_device"
        android.media.AudioDeviceInfo.TYPE_BUILTIN_SPEAKER -> "builtin_speaker"
        android.media.AudioDeviceInfo.TYPE_BUILTIN_EARPIECE -> "builtin_earpiece"
        android.media.AudioDeviceInfo.TYPE_HEARING_AID -> "hearing_aid"
        else -> "type_$type"
    }
    /** Best-effort snapshot of the current audio OUTPUT route. Read-only; any
     *  failure is reported rather than thrown so diagnostics never break audio. */
    internal fun describeAudioOutputRoute(): String = try {
        val am = getSystemService(AUDIO_SERVICE) as AudioManager
        val outputs = am.getDevices(AudioManager.GET_DEVICES_OUTPUTS)
            .map { audioDeviceTypeName(it.type) }
            .distinct()
            .joinToString(",")
            .ifEmpty { "none" }
        @Suppress("DEPRECATION")
        val sco = try { am.isBluetoothScoOn } catch (_: Throwable) { false }
        "outputs=$outputs btSco=$sco"
    } catch (e: Throwable) { "unavailable (${e.javaClass.simpleName})" }
    /** AudioRoute-family snapshot, gated on voice diagnostics (called per turn). */
    internal fun logAudioRoute(context: String) {
        logVoiceEvent("AudioRoute [$context]: ${describeAudioOutputRoute()}")
    }
    /** Compact voice snapshot appended to the Error Log entry when voice is live —
     *  a short state summary, not the per-turn firehose (ERROR_CODES.md section 5). */
    internal fun compactVoiceContext(): String {
        val engine = try { LocalWhisperEngine.get() } catch (_: Throwable) { null }
        val loop = if (handsFreeMode) "hands-free" else "push-to-talk"
        val stt = if (preferences?.getActiveLocalWhisperModel().orEmpty().isNotEmpty()) "local-whisper" else "google"
        val mic = engine?.lastMicRouteDiagnostics().orEmpty().lineSequence().firstOrNull().orEmpty()
        val vad = engine?.lastVadDiagnostics().orEmpty().lineSequence().firstOrNull().orEmpty()
        val sb = StringBuilder("Voice context:\n  Loop: $loop\n  STT: $stt")
        if (mic.isNotEmpty()) sb.append("\n  Mic route: $mic")
        if (vad.isNotEmpty()) sb.append("\n  VAD: $vad")
        return sb.toString()
    }
    /** On a failure while voice was live, write the full last-known voice info to
     *  the Voice Debug Log ("event" channel) regardless of the VAD-logging
     *  toggles, so a failure always leaves a clue there (ERROR_CODES.md section 5). */
    internal fun logVoiceFailureSnapshot(code: String, voiceWasLive: Boolean = isVoiceLive()) {
        if (!voiceWasLive) return
        try {
            val engine = LocalWhisperEngine.get()
            val parts = ArrayList<String>()
            parts.add("Voice snapshot at failure [$code]")
            engine.lastMicRouteDiagnostics().takeIf { it.isNotEmpty() }?.let { parts.add("Mic route: $it") }
            engine.lastVadDiagnostics().takeIf { it.isNotEmpty() }?.let { parts.add("VAD: $it") }
            engine.lastAudioHealthDiagnostics().takeIf { it.isNotEmpty() }?.let { parts.add("Audio: $it") }
            org.teslasoft.assistant.preferences.Logger.log(this, "event", "GenError", "info", parts.joinToString("\n"))
        } catch (_: Throwable) { /* never let diagnostics crash the error path */ }
    }
    /**
     * Plays a short descending three-note tone when a response fails, so the user
     * knows a reply isn't coming even when they aren't looking at the screen.
     * Routed through the alarm stream so it is still audible when the phone's
     * ringer is set to silent / vibrate (alarms bypass ringer-silent, the same way
     * an alarm clock still sounds on a muted phone).
     */
    internal fun playErrorSignal() {
        if (preferences?.getErrorSound() != true) return

        Thread {
            var track: AudioTrack? = null
            try {
                val sampleRate = 44100
                // A4 -> F4 -> D4: a descending, "disappointed" cadence.
                val notes = floatArrayOf(440.0f, 349.23f, 293.66f)
                val noteMs = 200
                val gapMs = 45
                val samplesPerNote = sampleRate * noteMs / 1000
                val samplesPerGap = sampleRate * gapMs / 1000
                val totalSamples = (samplesPerNote + samplesPerGap) * notes.size
                val buffer = ShortArray(totalSamples)

                var idx = 0
                for (freq in notes) {
                    for (i in 0 until samplesPerNote) {
                        val t = i.toDouble() / sampleRate
                        // Linear fade in/out to avoid clicks at note boundaries.
                        val envelope = when {
                            i < samplesPerNote * 0.1 -> i / (samplesPerNote * 0.1)
                            i > samplesPerNote * 0.8 -> (samplesPerNote - i) / (samplesPerNote * 0.2)
                            else -> 1.0
                        }
                        val sample = Math.sin(2.0 * Math.PI * freq * t) * envelope * 0.5 * Short.MAX_VALUE
                        buffer[idx++] = sample.toInt().toShort()
                    }
                    idx += samplesPerGap // leave silence (buffer is zero-initialized)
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

                Thread.sleep(((noteMs + gapMs) * notes.size + 150).toLong())
                track.stop()
            } catch (_: Exception) {
                // Never let the alert sound interfere with surfacing the actual error.
            } finally {
                try { track?.release() } catch (_: Exception) { /* ignore */ }
            }
        }.start()
    }
    /**
     * The §15.2c mid-conversation database warning: played ONCE when a
     * database failure is confirmed mid-session, hands-free sessions only
     * (owner ruling July 16 2026 — a typed session with the screen visible
     * gets the banner alone). "Distinct" is a hard requirement: an
     * alternating two-pitch warble (D5/Bb4 x2) that cannot be confused with
     * the descending error cadence, the low no-speech tone, or the ascending
     * done chime. Deliberately NOT gated on the error-sound preference: its
     * whole purpose is reaching a screen-off hands-free user, and it fires at
     * most once per new failure.
     */
    internal fun playDatabaseWarningSignal() {
        Thread {
            var track: AudioTrack? = null
            try {
                val sampleRate = 44100
                // D5 -> Bb4 -> D5 -> Bb4: an "attention" warble, not a cadence.
                val notes = floatArrayOf(587.33f, 466.16f, 587.33f, 466.16f)
                val noteMs = 140
                val gapMs = 35
                val samplesPerNote = sampleRate * noteMs / 1000
                val samplesPerGap = sampleRate * gapMs / 1000
                val totalSamples = (samplesPerNote + samplesPerGap) * notes.size
                val buffer = ShortArray(totalSamples)

                var idx = 0
                for (freq in notes) {
                    for (i in 0 until samplesPerNote) {
                        val t = i.toDouble() / sampleRate
                        val envelope = when {
                            i < samplesPerNote * 0.1 -> i / (samplesPerNote * 0.1)
                            i > samplesPerNote * 0.8 -> (samplesPerNote - i) / (samplesPerNote * 0.2)
                            else -> 1.0
                        }
                        val sample = Math.sin(2.0 * Math.PI * freq * t) * envelope * 0.45 * Short.MAX_VALUE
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

                Thread.sleep(((noteMs + gapMs) * notes.size + 150).toLong())
                track.stop()
            } catch (_: Exception) {
                // The warning sound must never interfere with the banner path.
            } finally {
                try { track?.release() } catch (_: Exception) { /* ignore */ }
            }
        }.start()
    }
    /**
     * Played when the hands-free loop gives up on its own — it heard nothing, or
     * couldn't capture audio, within the listening window — so a user with the
     * screen off knows it stopped listening rather than sitting in false silence.
     * Deliberately distinct from [playErrorSignal] (the model-error tone): two
     * low, slow descending notes (A3 -> E3) that read as "going quiet", not the
     * higher three-note "something failed" cadence. Same alarm-stream routing so
     * it stays audible on silent/vibrate. Respects the error-sound toggle so it
     * has an off switch alongside the other alert sound.
     */
    internal fun playNoSpeechSignal() {
        if (preferences?.getErrorSound() != true) return

        Thread {
            var track: AudioTrack? = null
            try {
                val sampleRate = 44100
                // A3 -> E3: low, "settling down / went quiet" cadence.
                val notes = floatArrayOf(220.0f, 164.81f)
                val noteMs = 260
                val gapMs = 60
                val samplesPerNote = sampleRate * noteMs / 1000
                val samplesPerGap = sampleRate * gapMs / 1000
                val totalSamples = (samplesPerNote + samplesPerGap) * notes.size
                val buffer = ShortArray(totalSamples)

                var idx = 0
                for (freq in notes) {
                    for (i in 0 until samplesPerNote) {
                        val t = i.toDouble() / sampleRate
                        val envelope = when {
                            i < samplesPerNote * 0.1 -> i / (samplesPerNote * 0.1)
                            i > samplesPerNote * 0.8 -> (samplesPerNote - i) / (samplesPerNote * 0.2)
                            else -> 1.0
                        }
                        val sample = Math.sin(2.0 * Math.PI * freq * t) * envelope * 0.5 * Short.MAX_VALUE
                        buffer[idx++] = sample.toInt().toShort()
                    }
                    idx += samplesPerGap // silence (buffer is zero-initialized)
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

                Thread.sleep(((noteMs + gapMs) * notes.size + 150).toLong())
                track.stop()
            } catch (_: Exception) {
                // A missing cue must never crash the loop teardown.
            } finally {
                try { track?.release() } catch (_: Exception) { /* ignore */ }
            }
        }.start()
    }
    /**
     * Plays a short ascending three-note tone once the user's speech has been
     * transcribed, so they know dictation finished without looking at the screen.
     * Deliberately the mirror image of [playErrorSignal]: same alarm-stream
     * routing (so it stays audible when the ringer is silent/vibrate), opposite
     * cadence — a rising D4 -> F4 -> A4 "ready" chime instead of the falling
     * "disappointed" one. Off unless the user opts in via the voice settings.
     */
    internal fun playTranscriptionDoneSignal() {
        if (preferences?.getTranscriptionDoneSound() != true) return

        Thread {
            var track: AudioTrack? = null
            try {
                val sampleRate = 44100
                // Warm, soft two-note rising chime (G4 → C5, an ascending
                // fourth) in a comfortable mid register. Stays clear of the
                // error tone's descending A4→F4→D4 notes, but kept low and
                // gentle (longer notes, soft envelope, lower amplitude) so it
                // reads as a pleasant "got it" rather than a shrill beep.
                val notes = floatArrayOf(392.0f, 523.25f)
                val noteMs = 120
                val gapMs = 30
                val samplesPerNote = sampleRate * noteMs / 1000
                val samplesPerGap = sampleRate * gapMs / 1000
                val totalSamples = (samplesPerNote + samplesPerGap) * notes.size
                val buffer = ShortArray(totalSamples)

                var idx = 0
                for (freq in notes) {
                    for (i in 0 until samplesPerNote) {
                        val t = i.toDouble() / sampleRate
                        // Gentle attack and a long release so the note tapers
                        // off softly instead of clicking — keeps it un-jarring.
                        val envelope = when {
                            i < samplesPerNote * 0.1 -> i / (samplesPerNote * 0.1)
                            i > samplesPerNote * 0.5 -> (samplesPerNote - i) / (samplesPerNote * 0.5)
                            else -> 1.0
                        }
                        val sample = Math.sin(2.0 * Math.PI * freq * t) * envelope * 0.28 * Short.MAX_VALUE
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

                Thread.sleep(((noteMs + gapMs) * notes.size + 150).toLong())
                track.stop()
            } catch (_: Exception) {
                // A missing confirmation chime must never break dictation.
            } finally {
                try { track?.release() } catch (_: Exception) { /* ignore */ }
            }
        }.start()
    }
    internal fun pronounce(st: Boolean, message: String) {
        // Voice was ended (Hang Up, hands-free off) while this reply was received.
        if (replyReadbackEnded) return
        val handsFree = handsFreeMode
        // Hands-free is a spoken conversation: it must read the reply back (that
        // completion is also what re-arms the mic) regardless of the Always-speak
        // setting — turning Always-speak off must never break hands-free (owner
        // requirement). Ordinary turns are unchanged: st (a voice turn) or
        // Always-speak drive the readback.
        val willReadAloud = st || preferences!!.getChatAlwaysSpeak() || handsFree

        // TTS lifecycle: proves pronounce() was reached and a readback was
        // expected for this turn — the baseline every later TTS lifecycle
        // line (or its absence) is read against.
        if (willReadAloud) {
            logTtsLifecycle("TTS requested engine=${preferences?.getTtsEngine()} handsFree=$handsFree")
        }

        // Stamp this readback: if the user stops while we're still inside an
        // async hop below (ML Kit language detection), the stale stamp keeps
        // speak() from firing after the stop. See readbackSession.
        val session = readbackSession

        if (willReadAloud) {
            ttsErrorRetries = 0
            ttsRemainingText = ""
            finalTtsUtteranceId = null
            ttsUtteranceText.clear()
            // The reply this readback reads, when the text is a reply's.
            beginReadback(
                org.teslasoft.assistant.conversation.voice.ReadbackRow.of(messages, message),
                toSpokenText(message)
            )
        }

        if (handsFree && willReadAloud) {
            // Record WHICH mechanism is protecting the process for this
            // readback. "Keep the app alive in the background" has now failed
            // several separate ways, and every diagnosis had to be
            // reconstructed by reading code because the log never said what
            // was actually held. With this line, a future cut-off readback
            // pairs with the ProcessExit record to prove which state slipped
            // through instead of inviting another guess.
            val protection = if (HandsFreeService.isRunning) "hands-free service"
                             else "readback keep-alive (hands-free loop idle)"
            voiceLogGroup.run {
                logVoiceEvent("reply ready; reading it back (${preferences?.getTtsEngine()}); protected by: $protection")
                // TTS/readback boundary — the point the later reproduction reported the
                // chat being destroyed right at. Snapshot the output route here so a
                // Bluetooth handoff at this boundary can be correlated with (or ruled
                // out against) an Activity destruction recorded moments later.
                logAudioRoute("readback start")
            }
            // This is a loop readback: its completion is what re-arms the mic.
            // (Manual speaker-button re-reads never set this flag, so they
            // never reopen the mic.)
            handsFreeReadbackExpected = true
            // The reply is about to be read back; keep the deep-red hands-free
            // background so the user can end the loop mid-readback (a tap becomes
            // a full cancel via btnMicro's touch listener). listening=false: the
            // recognizer is closed during readback, so the user's voice can't
            // barge in and stop the assistant.
            runOnUiThread { micHandsFreeActive(listening = false) }
            // Hard fallback: if speak() silently fails (TTS not initialized,
            // language detection stalls, etc.), this long-timeout watchdog
            // ensures the loop eventually re-arms. speak() arms its own
            // short-timeout watchdog when playback actually starts, which
            // bumps the token and invalidates this one.
            beginHandsFreeReadbackWatch(startTimeoutMs = HANDS_FREE_HARD_FALLBACK_MS)
        }

        if (willReadAloud) {
            // Keep the process alive through TTS playback so leaving the app or
            // turning the screen off doesn't cut the reply off mid-sentence.
            // Hands-free with a LIVE loop is covered by HandsFreeService (no
            // second keep-alive, no second bar) — but the hands-free PREFERENCE
            // alone proves nothing: the service only runs while the mic loop is
            // armed. With the pref on and the loop idle (stopped by an error or
            // Hang Up, or the user typing/listening from another window) a
            // readback used to run with NO foreground service at all — ~20 s
            // after the app left the foreground the cached-apps freezer froze
            // the process mid-readback and the TTS engine's progress callbacks
            // overflowed its async binder buffer, so the system killed the app
            // ([FREEZER BINDER ASYNC FULL], owner Event log, July 17 2026). Key
            // the skip on the service actually running, never on the pref.
            if (!handsFree || !HandsFreeService.isRunning) acquireReadbackKeepAlive()
            val spoken = toSpokenText(message)
            if (autoLangDetect) {
                try {
                    // ML Kit clients hold native resources: re-creating one per
                    // readback without closing the old one leaked a client per
                    // spoken reply across a long hands-free session.
                    try { languageIdentifier?.close() } catch (_: Exception) { /* already closed */ }
                    languageIdentifier = LanguageIdentification.getClient()
                    languageIdentifier?.identifyLanguage(spoken)
                        ?.addOnSuccessListener { languageCode ->
                            if (session != readbackSession || isDestroyed || deletingChat) return@addOnSuccessListener
                            detectedLanguage = languageCode.takeUnless { it == "und" }?.let { Locale.forLanguageTag(it) }
                            speak(spoken, session)
                        }?.addOnFailureListener {
                            if (session != readbackSession || isDestroyed || deletingChat) return@addOnFailureListener
                            autoLangDetect = false
                            speak(spoken, session)
                        }
                } catch (_: NullPointerException) {
                    autoLangDetect = false
                    speak(spoken, session)
                }
            } else {
                speak(spoken, session)
            }
        }
    }
    /** What TTS should actually say. When "Read Formatting Language" is off
     *  (the default), Markdown formatting is not pronounced and code blocks
     *  become a short spoken note; when on, the reply is spoken verbatim. This
     *  only affects speech — the on-screen message is rendered from the
     *  original text elsewhere and is never changed here. Applied once at each
     *  top-level entry to the speech path, before the text is chunked. */
    internal fun toSpokenText(raw: String): String {
        // Trimmed either way, so a reply read when it arrives, from its speaker
        // button or by recovery is the same text (its stored row ends in a line break).
        return if (GlobalPreferences.getPreferences(this).getReadFormattingLanguage()) {
            raw.trim()
        } else {
            SpeechTextFormatter.forSpeech(raw)
        }
    }
    internal fun observeSpeechSelection() {
        val settings = org.teslasoft.assistant.preferences.SecurePrefs.get(this,
            org.teslasoft.assistant.preferences.tts.AppTtsVoicePreferences.STORE_NAME)
        if (speechSettings === settings) return
        speechSettings?.unregisterOnSharedPreferenceChangeListener(speechSelectionListener)
        speechSettings = settings
        settings.registerOnSharedPreferenceChangeListener(speechSelectionListener)
    }
    internal fun speak(message: String, session: Int = readbackSession, selected: TtsVoiceSelection? = null) {
        if (isDestroyed) return
        observeSpeechSelection()
        // The user stopped this readback while it was still in flight (see
        // readbackSession) — starting the audio now would speak over a stop.
        if (session != readbackSession || deletingChat) {
            logTtsLifecycle("TTS skipped reason=stale_session (stopped or superseded before dispatch)")
            return
        }
        if (selected == null) {
            val token = speechSelectionGate.begin()
            lifecycleScope.launch {
                val prefs = preferences ?: return@launch
                val result = TtsSelectionService(this@ChatSession, prefs).reconcile(token)
                token.deliver {
                    if (session != readbackSession || isDestroyed) return@deliver
                    result.fold(onSuccess = { speak(message, session, it) }, onFailure = {
                        finishApiReadback()
                        showSpeechFailure((it as? TtsException)?.failure ?: TtsFailure(
                            TtsOperation.SPEECH, TtsTarget(""), "", TtsFailureKind.UNKNOWN), message, session)
                    })
                }
            }
            return
        }
        if (preferences?.getSelectedTtsVoice() != selected) return
        if (selected.kind == TtsVoiceKind.DEVICE) {
            runOnUiThread { prepareDeviceSpeech(message, session, selected) }
        } else {
            val playback = apiReadback ?: TtsPlayback(this).also { apiReadback = it }
            val usagePreferences = preferences
            val owner = readbackOwner?.takeIf { readbackSpoken == message }
            val onlyPreserved = preservedAudioOnly && owner != null
            preservedAudioOnly = false
            playback.play(selected.sourceId, selected.voiceId, message, TtsOperation.SPEECH,
                preserveFor = owner,
                onlyPreserved = onlyPreserved,
                // The preserved audio no longer matches: the readback is skipped, never paid for again.
                onUnavailable = {
                    voiceLogGroup.run {
                        logVoiceEventAlways("recovered readback skipped: the preserved voice audio is missing or " +
                                "no longer matches this reply's text and voice settings (nothing was synthesized); listening")
                        finishApiReadback()
                    }
                },
                // Read-aloud and hands-free readback belong to this chat. The charge is recorded
                // when the audio arrives, whatever playback does afterwards.
                onSynthesized = { billed ->
                    if (usagePreferences != null && !chatStorageUnavailable) {
                        TtsUsageRecorder.record(usagePreferences, billed)
                    }
                },
                stillCurrent = { session == readbackSession && !isDestroyed && !deletingChat && preferences?.getSelectedTtsVoice() == selected },
                onPlayer = { next ->
                    if (mediaPlayer !== next) runCatching { mediaPlayer?.release() }
                    mediaPlayer = next
                },
                onStart = {
                    logTtsLifecycle("TTS onStart engine=openai")
                    beginHandsFreeReadbackWatch()
                    readbackProgressed(org.teslasoft.assistant.conversation.voice.HandsFreeRecoveryState.Voice.API, 0)
                },
                onDone = {
                    logTtsLifecycle("TTS onDone engine=openai")
                    adapter?.clearSpeakingPosition()
                    // Mirror the device-TTS onDone path so a cloud voice keeps hands-free looping.
                    onHandsFreeReadbackFinished()
                    releaseReadbackKeepAlive()
                },
                onInvalidated = { adapter?.clearSpeakingPosition(); releaseReadbackKeepAlive() },
                onPlaybackError = { what, extra ->
                    logTtsLifecycle("TTS onError engine=openai code=$what/$extra (mediaPlayer playback error)")
                },
                onFailure = { failure ->
                    if (failure.kind == TtsFailureKind.KEY_MISSING) {
                        logTtsLifecycle("TTS skipped reason=openai_key_missing")
                    } else if (failure.kind == TtsFailureKind.PLAYBACK) {
                        logTtsLifecycle("TTS onError engine=openai code=io_exception (preparing local playback)")
                    } else {
                        val e = TtsException(failure)
                        logTtsLifecycle("TTS onError engine=openai code=request_failed (speech request never returned audio)")
                        logVoiceEventAlways("cloud voice request failed: ${e.message}")
                    }
                    finishApiReadback()
                    showSpeechFailure(failure, message, session)
                })
        }
    }
    private fun playDeviceChunk(engine: TextToSpeech, message: String, session: Int) {
        val maxLength = try {
            TextToSpeech.getMaxSpeechInputLength()
        } catch (_: Throwable) {
            4000
        }
        val chunks = splitTtsText(message, maxLength.coerceAtLeast(1))
        val chunk = chunks.first()
        ttsRemainingText = chunks.drop(1).joinToString("")
        ttsChunkSession = session
        ttsUtteranceCounter++
        val utteranceId = "speakgpt-$ttsUtteranceCounter"
        lastTtsUtteranceStarted = false
        // Fresh utterance, fresh progress marker (utterance ids are
        // monotonic, so a stale marker can never match a new failure).
        ttsRangeUtteranceId = utteranceId
        ttsSpokenRangeStart = 0
        // Where this part starts in the whole reply, so recovery can
        // continue from it even if the engine reports no finer position.
        ttsChunkBase = readbackSpoken.takeIf { it.endsWith(message) }?.let { it.length - message.length } ?: -1
        if (ttsChunkBase >= 0) {
            readbackProgressed(org.teslasoft.assistant.conversation.voice.HandsFreeRecoveryState.Voice.DEVICE, ttsChunkBase)
        }
        ttsUtteranceText[utteranceId] = chunk
        finalTtsUtteranceId = if (ttsRemainingText.isEmpty()) utteranceId else null
        val result = engine.speak(chunk, TextToSpeech.QUEUE_FLUSH, null, utteranceId)
        if (result == TextToSpeech.ERROR) {
            Log.w("TTS", "speak() returned ERROR")
            logTtsLifecycle("TTS onError utteranceId=$utteranceId code=dispatch_rejected (engine.speak() returned ERROR)")
            handleTtsReadbackError(utteranceId, TextToSpeech.ERROR)
        } else {
            beginHandsFreeReadbackWatch()
        }
    }

    internal fun finishApiReadback() {
        adapter?.clearSpeakingPosition()
        onHandsFreeReadbackFinished()
        releaseReadbackKeepAlive()
        restoreUIState()
    }
    /**
     * Android device TTS rejects any single speak() input over its advertised
     * maximum. Split only oversized replies, preferring a nearby natural break,
     * while preserving every character of the original text.
     */
    internal fun splitTtsText(text: String, maxLength: Int): List<String> {
        if (text.length <= maxLength) return listOf(text)

        val chunks = ArrayList<String>()
        var start = 0
        while (start < text.length) {
            var end = minOf(start + maxLength, text.length)
            if (end < text.length) {
                val earliestNaturalBreak = start + (maxLength / 2)
                for (index in end - 1 downTo earliestNaturalBreak) {
                    val char = text[index]
                    if (char.isWhitespace() || char == '.' || char == '!' || char == '?' || char == ';') {
                        end = index + 1
                        break
                    }
                }
                if (end < text.length &&
                    Character.isHighSurrogate(text[end - 1]) &&
                    Character.isLowSurrogate(text[end])
                ) {
                    end--
                }
            }
            chunks.add(text.substring(start, end))
            start = end
        }
        return chunks
    }
    /** Write the microphone route chosen for this turn to the Event log: the
     *  requested device plus the actual active input before and after the mic
     *  opened. This is what lets the user confirm which mic is really in use —
     *  e.g. that a connected Bluetooth headset is being captured from, not the
     *  built-in mic. Always logged to logcat; written to the persistent Event
     *  log when Audio Health or any VAD logging is on, so it doesn't spam normal
     *  use but is there the moment the user turns diagnostics on to investigate. */
    internal fun logMicRoute() {
        val diag = LocalWhisperEngine.get().lastMicRouteDiagnostics()
        if (diag.isEmpty()) return
        Log.i("VoiceLoop", "mic route: $diag")
        if (preferences?.getAudioHealthLogging() != true && !voiceDiagnosticsEnabled()) return
        if (voiceLogGroup.offer("MicRoute", "info", diag)) return
        try {
            org.teslasoft.assistant.preferences.Logger.logAsync(this, "event", "MicRoute", "info", diag)
        } catch (_: Throwable) { /* never let diagnostics crash the loop */ }
    }
    internal suspend fun processRecording() {
        try {
            val transcription = transcribeWithApiVoiceService() ?: return

            if (transcription.trim() == "") {
                restoreUIState()
            } else {
                playTranscriptionDoneSignal()
                // Sample the box BEFORE inserting (already-typed text never auto-sends).
                val boxWasEmpty = messageInput?.text.isNullOrEmpty()
                if (shouldAutoSendTranscription(boxWasEmpty)) {
                    if (refuseOverLimitTranscript(transcription)) return
                    disableAutoScroll = false
                    putMessage(prefix + transcription + endSeparator, false)

                    chatMessages.add(
                        ChatMessage(
                            role = ChatRole.User,
                            content = prefix + transcription + endSeparator
                        )
                    )

                    saveSettings()

                    transcriptionInProgress = false
                    micIdle()
                    disableTurnControlsUnlessTheyAreStops()
                    setGenerationProgressVisible(true)

                    processRecordingScope = CoroutineScope(Dispatchers.Main + turnFence.element())

                    processRecordingScope?.launch {
                        setProgressStop {
                            stopReplyFromProgress {
                                userRequestedStop = true
                                cancel()
                                restoreUIState()
                            }
                        }

                        try {
                            generateResponse(prefix + transcription + endSeparator, true)
                        } catch (_: CancellationException) {
                            restoreUIState()
                        }
                    }
                } else {
                    restoreUIState()
                    insertTranscriptIntoBox(transcription)
                }
            }
        } catch (e: CancellationException) {
            // A Stop the user asked for is not a recording failure.
            throw e
        } catch (_: Exception) {
            Toast.makeText(this, "Failed to record audio", Toast.LENGTH_SHORT).show()
            restoreUIState()
        }
    }
    // The chat's request settings and request hooks. A request in flight reads
    // these, never the screen (see ChatRequestHooks).
    internal val requestState = org.teslasoft.assistant.conversation.reply.ChatRequestState()
    internal val requestHooks by lazy {
        org.teslasoft.assistant.conversation.reply.ChatRequestHooks(this, requestState)
    }
    // Init preferences
    internal var preferences: Preferences?
        get() = requestState.chatPreferences
        set(value) { requestState.chatPreferences = value }
    internal var messages: ArrayList<HashMap<String, Any>> = arrayListOf()
    internal var chatMessages: ArrayList<ChatMessage> = arrayListOf()
    internal var chatId: String
        get() = requestState.chatId
        set(value) { requestState.chatId = value }
    internal var chatName = ""
    internal var model = ""
    internal var key: String? = null
    internal var openAIKey: String? = null
    internal var prefix = ""
    internal var endSeparator = ""
    // init AI
    internal var ai: OpenAI? = null
    internal var openAIAI: OpenAI? = null
    internal var apiEndpointPreferences: ApiEndpointPreferences?
        get() = requestState.endpointPreferences
        set(value) { requestState.endpointPreferences = value }
    internal var logitBiasPreferences: LogitBiasPreferences? = null
    internal var apiEndpointObject: ApiEndpointObject?
        get() = requestState.endpoint
        set(value) { requestState.endpoint = value }
    /** True when this chat's stored history is LOCKED or CORRUPT (Round 4):
     *  the owner-approved "Chat unavailable" state is showing, and sending,
     *  saving and generation are refused so the preserved encrypted value
     *  can never be overwritten by this screen's (empty) in-memory view. */
    internal var chatStorageUnavailable = false
    internal var currentLifecycleTurnId: String = ""
    // True only when the CURRENT generation was cancelled by a deliberate user
    // action (Stop / Hang Up / mic or conversation-button cancel), so the
    // cancellation funnel can tell a real user stop from an app/lifecycle or
    // unknown cancellation. A cancelled coroutine alone never proves the user
    // caused it. Reset at the start of every generation.
    internal var userRequestedStop = false
    // Media player for OpenAI TTS
    internal var mediaPlayer: MediaPlayer? = null
    // A message deletion retires the reply in progress at once instead of
    // waiting for it to wind down; see deleteMessageRange.
    internal val turnFence = org.teslasoft.assistant.ui.chat.ConversationTurnFence()


    /** True while the AI is generating, speaking through TTS, playing back
     *  OpenAI TTS audio, or COMMITTED to speaking (readback decided but the
     *  audio hasn't started yet). Used so a single mic-button tap can cancel
     *  everything.
     *
     *  The pending-readback signals matter: the reply prints BEFORE any sound
     *  comes out (language detection, engine spin-up, cloud-voice fetch), and
     *  that gap is exactly when the user taps stop. Counting the gap as
     *  "idle" turned the stop tap into a mic-open — the loop started
     *  listening, the readback then spoke over the open mic, and in
     *  hands-free the app transcribed its own voice as the user's next turn.
     *  Same for the engines' documented habit of blipping isSpeaking=false
     *  mid-utterance: without these flags a stop tap during a blip opened
     *  the mic instead of stopping. */
    internal fun isAiCurrentlyBusy(): Boolean {
        if (pendingScreenDialog.waiting) return true
        if (parallelChat?.busy == true) return true
        val ttsSpeaking = try { tts?.isSpeaking == true } catch (_: Exception) { false }
        val mediaPlaying = try { mediaPlayer?.isPlaying == true } catch (_: Exception) { false }
        val progressVisible = progress?.visibility == View.VISIBLE
        // A turn being prepared, sent or received, also with no screen (and so no progress view).
        val turnRunning = requestPreparationInProgress || generationRequestActive ||
            currentToolTurn != null || replyJob?.isActive == true
        val readbackPending = handsFreeReadbackExpected ||        // loop readback in flight
                readbackKeepAliveActive ||                        // plain read-aloud in flight
                deviceSpeech.pending ||                           // waiting for device speech
                (adapter?.getSpeakingPosition() ?: -1) != -1      // manual speaker-button readback
        return ttsSpeaking || mediaPlaying || progressVisible || turnRunning || readbackPending
    }


    /**
     * Whisper auto-send commits the transcript directly instead of going
     * through [prepareTypedTurn]. An over-limit transcript is refused the
     * same way: it is placed in the message box and nothing is sent.
     * Nothing re-arms the microphone after a refusal, so an engaged
     * hands-free conversation is ended (with the stopped-listening cue)
     * rather than left showing Stop while not listening.
     */
    internal fun refuseOverLimitTranscript(transcription: String): Boolean {
        // Measured as stored (prefix and end separator included); the raw
        // transcript is what goes back into the message box.
        val storedForm = prefix + transcription + endSeparator
        if (!MessageLengthLimit.exceeds(storedForm)) return false
        transcriptionInProgress = false
        setComposerText(transcription)
        restoreUIState()
        showMessageTooLong(storedForm)
        return true
    }


    // The current reply's bookkeeping and provider requests (see ReplyRun).
    // Each reply gets its own; this one also serves the screen between replies.
    internal var currentReplyRun: org.teslasoft.assistant.conversation.reply.ReplyRun? = null
    internal val replyRun: org.teslasoft.assistant.conversation.reply.ReplyRun
        get() = currentReplyRun ?: newReplyRun().also { currentReplyRun = it }
    internal fun newReplyRun() = org.teslasoft.assistant.conversation.reply.ReplyRun(
        this, requestState, requestHooks, turnFence, replyRunHost
    )
    internal var currentToolTurn: ToolTurnSnapshot? = null
    /** The screen closed while an image approval waited: keep it saved. */
    internal var imageApprovalParked = false
    /** Saves the image request now waiting for Create or Cancel, with the
     *  turn's tool calls; the exact original request stays in memory only. */
    internal fun saveWaitingImageApproval() {
        val turn = currentToolTurn ?: return
        if (chatStorageUnavailable) return
        val endpointId = apiEndpointObject?.id.orEmpty()
        val approval = org.teslasoft.assistant.imagegen.PendingImageApproval.of(
            java.util.UUID.randomUUID().toString(), turn.calls, turn.streamedText,
            model, endpointId
        )
        preferences?.setPendingImageApproval(approval.encode())
        val request = turn.originalRequest
        if (request != null) {
            org.teslasoft.assistant.conversation.reply.PendingToolTurns.keep(
                chatId,
                org.teslasoft.assistant.conversation.reply.ToolTurnContext(
                    approval.id, endpointId, request, turn.streamingEnabled,
                    turn.memoryReferences, currentTurnReasoning, replyRun.toolTurnRecallDelivery,
                    replyRun.toolTurnSavedMemoryDelivery
                )
            )
        } else {
            org.teslasoft.assistant.conversation.reply.PendingToolTurns.forget(chatId)
        }
    }
    internal fun forgetWaitingImageApproval() {
        preferences?.setPendingImageApproval("")
        org.teslasoft.assistant.conversation.reply.PendingToolTurns.forget(chatId)
    }
    /**
     * An image request was waiting for approval when this chat was last
     * closed: show its card again. Nothing is generated or sent until the
     * user answers. Its follow-up request is sent only when the exact
     * original request is still in memory and the chat still uses the same
     * endpoint; otherwise no follow-up is made.
     */
    internal fun resumeWaitingImageApproval() {
        if (chatStorageUnavailable) return
        if (org.teslasoft.assistant.conversation.reply.ReplyRunRegistry.active(chatId)?.ended == false) return
        val approval = org.teslasoft.assistant.imagegen.PendingImageApproval.decode(
            preferences?.getPendingImageApproval()
        ) ?: return
        val context = org.teslasoft.assistant.conversation.reply.PendingToolTurns.take(chatId, approval.id)
            ?.takeIf { it.endpointId == apiEndpointObject?.id }
        disableTurnControlsUnlessTheyAreStops()
        setGenerationProgressVisible(true)
        parseMessageScope = CoroutineScope(Dispatchers.Main + turnFence.element())
        parseMessageScope?.launch {
            setProgressStop {
                stopReplyFromProgress {
                    userRequestedStop = true
                    cancel()
                    restoreUIState()
                }
            }
            try {
                generateResponse("", false, resumedToolTurn = ResumedToolTurn(approval, context))
            } catch (_: CancellationException) {
                restoreUIState()
            }
        }
    }
    internal suspend fun resumeToolTurn(resumed: ResumedToolTurn) {
        val context = resumed.context
        replyRun.toolTurnRecallDelivery = context?.recallDelivery
        replyRun.toolTurnSavedMemoryDelivery = context?.savedMemoryDelivery
        context?.reasoning?.let { currentTurnReasoning = it }
        handleAssistantToolCalls(
            resumed.approval.toAssembledCalls(),
            context?.request,
            resumed.approval.streamedText,
            shouldPronounce = false,
            streamingEnabled = context?.streamingEnabled ?: (preferences?.getStreaming() ?: true),
            activeMemoryReferences = context?.memoryReferences.orEmpty(),
            resumed = true
        )
    }
    /** A reply sent before this chat was closed, still arriving, shown here. */
    internal var attachedReply: org.teslasoft.assistant.conversation.reply.ReplyRun? = null
    internal var detachReplyDisplay: (() -> Unit)? = null
    /**
     * This chat was reopened while a reply sent before it closed is still
     * being received. The screen observes the reply's permanent owner and
     * stays busy (with Stop) until the reply is durably saved.
     * Nothing is sent again.
     */
    internal val onReplyHandedOff: (org.teslasoft.assistant.conversation.reply.ReplyRun) -> Unit = { run ->
        if (!isFinishing && !isDestroyed && attachedReply == null && run.state.chatId == chatId) attachToRunningReply()
    }
    internal fun attachToRunningReply() {
        org.teslasoft.assistant.conversation.reply.ReplyRunRegistry.watch(chatId, onReplyHandedOff)
        val run = org.teslasoft.assistant.conversation.reply.ReplyRunRegistry.active(chatId) ?: return
        if (run === currentReplyRun || !run.handedOff || run.ended || chatStorageUnavailable) return
        val rowId = run.replyRowId
        if (rowId.isBlank()) return
        if (messages.none { org.teslasoft.assistant.preferences.MessageIdentity.idOf(it) == rowId }) {
            disableTurnControlsUnlessTheyAreStops()
            setGenerationProgressVisible(true)
            initSettings()
            return
        }
        attachedReply = run
        takeOverRegenerationOf(rowId)
        disableTurnControlsUnlessTheyAreStops()
        setGenerationProgressVisible(true)
        setProgressStop { run.stopByUser() }
        // This adapter is a display subscription only. ReplyRun keeps its original
        // row objects and its single persistence owner through final bookkeeping.
        detachReplyDisplay?.invoke()
        detachReplyDisplay = run.attach(object : org.teslasoft.assistant.conversation.reply.ReplyRunHost {
            override val model: String get() = run.host.model
            override val storageUnavailable: Boolean get() = chatStorageUnavailable
            override fun conversationSnapshot(): List<Map<String, Any>> = messages
            override fun lastRow(): HashMap<String, Any>? = messages.firstOrNull {
                org.teslasoft.assistant.preferences.MessageIdentity.idOf(it) == rowId
            }
            override fun containsRow(row: Map<String, Any>?): Boolean = row != null && messages.any { it === row }
            override fun usageCarrier(): HashMap<String, Any>? = lastRow()
            override fun lifecycleTurnId(): String = run.host.lifecycleTurnId()
            override fun saveInBackground() {}
            override fun saveRow(row: HashMap<String, Any>) {}
            override fun removeRow(row: HashMap<String, Any>) {}
            override fun replyUpdated(text: String) {
                if (attachedReply !== run || isFinishing || isDestroyed) return
                run.reconcileInto(messages)
                adapter?.notifyDataSetChanged()
            }
            override fun reasoningObserved(
                observation: ReasoningObservationContext,
                learnedCapability: org.teslasoft.assistant.reasoning.ReasoningCapability?
            ) = replyUpdated(run.text)
            override fun documentApprovalChanged() { screen?.documentActions?.showApproval() }
            override fun replyFinished() {
                if (attachedReply !== run || isFinishing || isDestroyed) return
                run.reconcileInto(messages)
                attachedReply = null
                detachReplyDisplay = null
                selectionMode?.rebuild(messages)
                adapter?.notifyDataSetChanged()
                settlePendingRegeneration()
                setGenerationProgressVisible(false)
                restoreUIState()
                calculateCost()
                if (run.documentExchangeStarted) screen?.documentActions?.complete(run)
                resumeWaitingImageApproval()
            }
        })
    }
    /**
     * The reply being reconnected to is a regeneration whose saved journal
     * (written when Retry was pressed) is still waiting: this screen settles
     * it when the reply ends, as it does for its own regenerations, so the
     * earlier versions are never lost.
     */
    internal fun takeOverRegenerationOf(rowId: String) {
        if (pendingRetryVariants != null) return
        val pending = org.teslasoft.assistant.ui.chat.RegenerationRecovery
            .decode(preferences?.getPendingRegeneration()) ?: return
        val index = messages.indexOfFirst { org.teslasoft.assistant.preferences.MessageIdentity.idOf(it) == rowId }
        if (index != messages.size - 1 || index < 1) return
        if (org.teslasoft.assistant.preferences.MessageIdentity.idOf(messages[index - 1]) != pending.precedingMessageId) return
        pendingRetryOriginal = pending
        pendingRetryVariants = org.teslasoft.assistant.ui.chat.RegenerationRecovery.historyOf(pending.original)
        pendingRetryMessageId = if (pending.replyKeepsId) {
            org.teslasoft.assistant.preferences.MessageIdentity.idOf(pending.original).ifBlank { null }
        } else {
            null
        }
    }
    /**
     * This screen is closing while a reply it sent is still being received
     * (Back, another chat, or Android closing the screen). The reply keeps
     * going in its ReplyRun and saves itself; Stop and a message deletion are
     * the only things that end it early. Nothing is sent again.
     */
    internal fun handOffRunningReply() {
        org.teslasoft.assistant.conversation.reply.ReplyRunRegistry.unwatch(chatId, onReplyHandedOff)
        detachReplyDisplay?.invoke()
        detachReplyDisplay = null
        attachedReply = null
        val run = currentReplyRun ?: return
        if (run.handedOff || run.ended || run.screenCompletion.isCompleted) return
        // Waiting for an image approval: nothing is being received. The
        // approval stays saved and returns when the chat is opened again.
        if (pendingImageConfirmation != null && currentToolTurn != null) {
            imageApprovalParked = true
            run.park()
            return
        }
        // Approved and creating the image: the image job already continues
        // without the screen (ImageGenerationJobRegistry); its follow-up is
        // not sent yet, so no received reply can be lost here.
        if (currentToolTurn != null) return
        if (!run.dispatched) return
        val row = messages.lastOrNull()?.takeIf { it["isBot"] == true } ?: return
        // The conversation as it stands, including the reply's row, is saved
        // first; the reply then writes only its own row.
        saveSettings()
        run.chatName = chatName
        if (userRequestedStop) run.stopByUser()
        run.handOff(
            org.teslasoft.assistant.conversation.reply.DetachedReplyHost(
                this, { run.state.chatId }, model, ArrayList(messages), row,
                currentLifecycleTurnId, REPLY_SAVE_DETECTED_DURING, run::ownsRow
            ),
            run.screenCompletion
        )
        replyJob?.cancel(CancellationException("Reply continued without this screen"))
    }
    internal val replyRunHost = object : org.teslasoft.assistant.conversation.reply.ReplyRunHost {
        override val model: String get() = this@ChatSession.model
        override val storageUnavailable: Boolean get() = chatStorageUnavailable
        override fun conversationSnapshot(): List<Map<String, Any>> = messages
        override fun lastRow(): HashMap<String, Any>? = messages.lastOrNull()
        override fun containsRow(row: Map<String, Any>?): Boolean = row != null && messages.any { it === row }
        override fun saveInBackground() = saveSettingsInBackground()
        override fun usageCarrier(): HashMap<String, Any>? = this@ChatSession.usageCarrier()
        // This screen shows its own replies directly; these serve a reply that
        // continued with no screen and was reopened (see attachToRunningReply).
        override fun replyUpdated(text: String) {}
        override fun replyFinished() {}
        override fun documentApprovalChanged() { screen?.documentActions?.showApproval() }
        override fun saveRow(row: HashMap<String, Any>) = saveSettingsInBackground()
        override fun removeRow(row: HashMap<String, Any>) {
            val index = messages.indexOfFirst { it === row }
            if (index < 0) return
            messages.removeAt(index)
            adapter?.notifyItemRemoved(index)
            selectionMode?.rebuild(messages)
            saveSettingsInBackground()
        }
        override fun reasoningObserved(
            observation: ReasoningObservationContext,
            learnedCapability: org.teslasoft.assistant.reasoning.ReasoningCapability?
        ) = deliverObservedReasoning(observation, learnedCapability)
        override fun lifecycleTurnId(): String {
            if (currentLifecycleTurnId.isBlank()) beginLifecycleTurn()
            return currentLifecycleTurnId
        }
    }
    internal var conversationMode: ConversationMode = ConversationMode.CHAT
    internal var pendingConversation = false
    /** A Memory Context Helper failure waiting for its reply to end. */
    @Volatile internal var pendingContextHelperFailure:
        org.teslasoft.assistant.preferences.memory.context.HelperFailure? = null
    internal var explicitImagineDraft = false
    internal var pendingIncludes: ArrayList<ChatInclude> = arrayListOf()
    internal var chatMessageIncludes: ArrayList<String?> = arrayListOf()
    // The active Roleplay Character and Glamour identities, resolved off-main
    // so putMessage can stamp user messages without touching storage.
    internal var activeRoleplayUserId: String = ""
    internal var activeRoleplayUserName: String? = null
    internal var activeGlamourId: String = ""
    internal var activeGlamourDisplayName: String? = null
    // The user's most recent outgoing message (captured in generateResponse, which
    // every input path flows through). Used by the lorebook to match triggers.
    internal var lastUserMessageForLore = ""
    // Mid-stream persistence throttle (see the collect block in
    // regularGPTResponse): a full-history encrypt per streamed chunk scaled
    // with conversation length and made long chats slower every turn.
    internal var lastStreamSaveUptime = 0L
    internal val STREAM_SAVE_INTERVAL_MS = 2000L
    @Volatile internal var deletingChat = false
    internal var inCost: Float = 0.0f
    internal var outCost: Float = 0.0f
    internal var usageIn: Int = 0
    internal var usageOut: Int = 0
    internal var conversationUsageSummary = ConversationUsageSummary(emptyList())
    internal var conversationUsageSections: List<UsageSection> = emptyList()
    // Auto-naming attempts for this chat. Used to be a one-shot
    // "messageCounter == 0" gate: a single transient failure (network blip,
    // model briefly unavailable) left the chat named "_autoname_…" for the
    // whole session with no retry. Now each turn retries while the
    // placeholder name remains, capped so a permanently broken endpoint
    // can't fire a naming request forever.
    // Saved with the chat so leaving and returning does not restart the
    // chat model's attempts before the summarizer backup is reached.
    internal var autoNameAttempts: Int
        get() = preferences?.getAutoNameAttempts() ?: 0
        set(value) { preferences?.setAutoNameAttempts(value) }
    internal val AUTO_NAME_MAX_ATTEMPTS = 3
    internal var setupScope: CoroutineScope? = null
    // Typed-send / regenerate generation (parseMessage). Was an anonymous
    // CoroutineScope, which meant NOTHING could cancel it — the stop control
    // could not reach a typed turn's generation at all. Stored so
    // killAllProcesses()/cancelAllAiActivity() can cancel it like every other
    // generation path.
    internal var parseMessageScope: CoroutineScope? = null
    internal var pdfSendConversion: PdfSendConversion? = null
    internal var requestPreparationInProgress = false
    // True while the running reply's terminal state has not been written yet.
    internal var replyTerminalPending = false
    // The job of the reply being generated, whichever entry point started it.
    internal var replyJob: kotlinx.coroutines.Job? = null
    private val autoTitleSendGate = org.teslasoft.assistant.ui.chat.AutoTitleSendGate()
    // True only while deleteMessageRange settles the conversation on the main thread.
    @Volatile internal var holdSavesForDeletion = false
    /** FULL-image files held until their current request has copied bytes into
     *  its immutable projection. Include edits still update canonical state;
     *  only physical deletion is deferred for snapshot consistency. */
    internal val protectedRequestImageHashes = HashSet<String>()
    internal val deferredRequestImageDeletes = LinkedHashMap<String, ChatInclude>()
    internal val protectedRequestPdfHashes = HashSet<String>()
    internal val deferredRequestPdfDeletes = LinkedHashMap<String, ChatInclude>()
    internal fun killAllProcesses() {
        pdfSendConversion?.detach()
        pdfSendConversion = null
        onSpeechResultsScope?.coroutineContext?.cancel(CancellationException("Killed"))
        // The upload runs as a blocking call, so cancel its socket too.
        sttGate.cancel()
        whisperScope?.coroutineContext?.cancel(CancellationException("Killed"))
        whisperPreloadScope?.coroutineContext?.cancel(CancellationException("Killed"))
        processRecordingScope?.coroutineContext?.cancel(CancellationException("Killed"))
        setupScope?.coroutineContext?.cancel(CancellationException("Killed"))
        speechSelectionGate.cancel()
        apiReadback?.stop()
        speakScope?.coroutineContext?.cancel(CancellationException("Killed"))
        parseMessageScope?.coroutineContext?.cancel(CancellationException("Killed"))
        condenseJob?.cancel(CancellationException("Killed"))
        condenseJob = null
        condenseDialog?.dismiss()
        condenseDialog = null
        reduceJob?.cancel(CancellationException("Killed"))
        reduceJob = null
        reduceDialog?.dismiss()
        reduceDialog = null
        artifactJobs?.values?.toList()?.forEach { it.cancel(CancellationException("Killed")) }
        artifactJobs?.clear()
        requestPreparationInProgress = false
        releaseRequestImagePayloads()
        handsFreeStopped = true
        handsFreeReadbackExpected = false
        handsFreeHandler.removeCallbacksAndMessages(null)
        handsFreeSubmitRunnable = null
        handsFreeBuffer = ""
    }
    internal fun includesOf(message: HashMap<String, Any>): List<ChatInclude> =
        ChatInclude.listFromJson(message[INCLUDES_KEY]?.toString())
    internal fun savePendingIncludes(synchronous: Boolean = false): Boolean {
        // A new draft must not overwrite the only durable copy of a queued turn.
        val keep = if (ChatHistoryWriteOrder.shared.hasPending(chatId)) {
            val stored = ChatInclude.listFromJson(preferences?.getPendingIncludes())
            val sent = messages.flatMap(::includesOf).mapTo(hashSetOf()) { it.id }
            stored.filter { it.id in sent && pendingIncludes.none { draft -> draft.id == it.id } }
        } else emptyList()
        val combined = pendingIncludes + keep
        return preferences?.setPendingIncludes(
            if (combined.isEmpty()) "" else ChatInclude.listToJson(combined),
            synchronous = synchronous
        ) ?: false
    }
    internal fun loadPendingIncludes() {
        val loaded = ChatInclude.listFromJson(preferences?.getPendingIncludes())
        val sentIds = messages
            .flatMap(::includesOf)
            .mapTo(HashSet()) { it.id }
        pendingIncludes = ArrayList(
            loaded.filter { it.form != IncludeForm.ARTIFACT && it.id !in sentIds }
        )
        if (pendingIncludes.size != loaded.size && !ChatHistoryWriteOrder.shared.hasPending(chatId)) {
            // Recover safely if a process stopped after the chat-history side
            // of a pending-to-sent transfer was committed.
            savePendingIncludes(synchronous = true)
        }
    }
    /**
     * Rebuilds the model-facing projection of the whole conversation from the
     * stored messages. Cheap (no encryption, no tokenizer) and the only way to
     * guarantee the projection and the stored includes cannot drift apart.
     */
    internal fun rebuildModelProjection() {
        chatMessages = arrayListOf()
        chatMessageIncludes = arrayListOf()
        for (message in messages) {
            if (MessageVisibility.isHidden(message)) continue
            val content = modelFacingContent(message)
            if (content.isBlank()) continue
            chatMessages.add(
                ChatMessage(
                    role = if (message["isBot"] == true) {
                        ChatRole.Assistant
                    } else {
                        ChatRole.User
                    },
                    content = content
                )
            )
            chatMessageIncludes.add(
                if (message["isBot"] != true) message[INCLUDES_KEY]?.toString() else null
            )
        }
    }
    /**
     * Deletes an image include's on-disk bytes, but only when no OTHER live
     * FULL image include (pending or in any saved message) still points at the
     * same content hash. Images dedupe by hash, so the same file can back more
     * than one include; deleting it out from under a surviving include would
     * break that include's send. The reference check runs on the main thread
     * (reads in-memory lists), the delete on IO.
     */
    internal fun maybeDeleteImageBytes(include: ChatInclude) {
        val hash = include.imageFileHash?.takeIf { it.isNotEmpty() } ?: return
        if (hash in protectedRequestImageHashes) {
            deferredRequestImageDeletes.putIfAbsent(hash, include)
            return
        }
        val retained = org.teslasoft.assistant.conversation.responsegroups.ResponseGroupAttachments.retainedHashes(messages, "image")
        val referenced = retained == null || hash in retained || imageBytesStillReferenced(hash, excludingId = include.id)
        val chat = chatId
        CoroutineScope(Dispatchers.IO).launch {
            ImageImporter.deleteImageFileIfUnreferenced(
                this@ChatSession, chat, include, referenced
            )
        }
    }
    internal fun protectRequestImagePayloads(messages: List<CanonicalConversationMessage>) {
        protectedRequestImageHashes.clear()
        protectedRequestPdfHashes.clear()
        for (message in messages) {
            for (include in message.includes) {
                if (include.hasLiveImageBytes()) {
                    include.imageFileHash?.let(protectedRequestImageHashes::add)
                }
                if (include.hasLivePdfBytes()) {
                    include.pdfFileHash?.let(protectedRequestPdfHashes::add)
                }
            }
        }
    }
    /** Release files only after the request owns encoded image/PDF payloads. */
    internal fun releaseRequestImagePayloads() {
        protectedRequestImageHashes.clear()
        val deferred = deferredRequestImageDeletes.values.toList()
        deferredRequestImageDeletes.clear()
        deferred.forEach(::maybeDeleteImageBytes)
        protectedRequestPdfHashes.clear()
        val deferredPdfs = deferredRequestPdfDeletes.values.toList()
        deferredRequestPdfDeletes.clear()
        deferredPdfs.forEach(::maybeDeletePdfBytes)
    }
    internal fun imageBytesStillReferenced(hash: String, excludingId: String): Boolean {
        if (pendingIncludes.any {
                it.id != excludingId && it.imageFileHash == hash && it.hasLiveImageBytes()
            }
        ) return true
        for (message in messages) {
            if (includesOf(message).any {
                    it.id != excludingId && it.imageFileHash == hash && it.hasLiveImageBytes()
                }
            ) return true
        }
        return false
    }
    // The reminder reader and the durable history change can finish in either order.
    private class PdfChange(var release: ChatInclude? = null)
    private val savingPdfs = mutableMapOf<String, PdfChange>()

    internal fun maybeDeletePdfBytes(include: ChatInclude) {
        savingPdfs[include.id]?.let {
            it.release = include
            return
        }
        val hash = include.pdfFileHash?.takeIf { it.isNotBlank() } ?: return
        if (hash in protectedRequestPdfHashes) {
            deferredRequestPdfDeletes.putIfAbsent(hash, include)
            return
        }
        val retained = org.teslasoft.assistant.conversation.responsegroups.ResponseGroupAttachments.retainedHashes(messages, "pdf")
        val referenced = retained == null || hash in retained || pdfBytesStillReferenced(hash, null)
        val cid = chatId
        val appContext = applicationContext
        CoroutineScope(Dispatchers.IO).launch {
            PdfAttachmentStore.deletePdfIfUnreferenced(
                appContext, cid, include,
                stillReferenced = referenced,
                fallbackStillReferenced = referenced
            )
            // The provider-side copy goes with the local bytes it was made from.
            if (!referenced) {
                XaiPdfFiles.deleteForHash(appContext, cid, hash) { id ->
                    ApiEndpointPreferences.getApiEndpointPreferences(appContext)
                        .getApiEndpoint(appContext, id)
                }
            }
        }
    }
    internal fun pdfBytesStillReferenced(hash: String, excludingId: String?): Boolean {
        if (pendingIncludes.any { it.id != excludingId && it.pdfFileHash == hash && it.hasLivePdfBytes() }) return true
        return messages.any { message ->
            includesOf(message).any {
                it.id != excludingId && it.pdfFileHash == hash && it.hasLivePdfBytes()
            }
        }
    }
    internal fun consumePendingIncludesForSend(): List<ChatInclude> {
        if (pendingIncludes.isEmpty()) return emptyList()
        val sent = pendingIncludes.map { it.forSentMessage() }
        pendingIncludes = arrayListOf()
        return sent
    }
    /**
     * Asks the selected endpoint/model for the short bookmark that stands in
     * for a removed attachment. The caller has already applied a usable
     * filename fallback, so a failed request remains silent.
     */
    internal suspend fun requestArtifactLine(
        include: ChatInclude,
        sourceText: String = include.modelText()
    ): String? {
        val client = ai ?: return null
        val lineModel = model.ifBlank { preferences?.getModel() ?: "" }
        if (lineModel.isBlank()) return null

        return try {
            val raw = withContext(Dispatchers.IO) {
                val spec = IncludeAuxiliaryRequestPolicy.artifact(
                    include = include,
                    selectedModel = lineModel,
                    excerptCharacters = ARTIFACT_EXCERPT_CHARS,
                    sourceText = sourceText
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
                withAttachmentUsage(spec.model, include.id, UsageFunction.REMOVAL) { client.chatCompletion(request) }
                    .choices.firstOrNull()?.message?.content
            }
            IncludeTextPolicy.sanitizeArtifactLine(raw, include.fileName)
        } catch (_: Exception) {
            null
        }
    }
    /**
     * Reminder for a removed PDF. A CONDENSED PDF already carries its notes; a
     * FULL PDF is read through the local extraction/OCR fallback while its
     * bytes are still on disk. Extraction failure keeps the filename fallback.
     */
    internal suspend fun requestPdfArtifactLine(include: ChatInclude): String? {
        if (!include.hasLivePdfBytes()) return requestArtifactLine(include)
        val text = include.pdfFallbackText?.takeIf { it.isNotBlank() } ?: try {
            PdfFallbackExtractor.extract(this, chatId, include).text
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            return null
        }
        return requestArtifactLine(include, text)
    }
    internal suspend fun requestImageArtifactLine(include: ChatInclude): String? {
        val client = ai ?: return null
        val lineModel = model.ifBlank { preferences?.getModel() ?: "" }
        if (lineModel.isBlank()) return null

        return try {
            withContext(Dispatchers.IO) {
                val file = ImageImporter.imageFile(this@ChatSession, chatId, include)
                if (file == null || !file.exists()) return@withContext null

                val bytes = file.readBytes()
                val mime = include.imageMimeType ?: "image/jpeg"
                val encoded = Base64.encodeToString(bytes, Base64.NO_WRAP)

                val parts = ArrayList<ContentPart>()
                parts.add(TextPart(
                    "Create a very short reminder of this image for future AI requests " +
                    "after the image is removed. State what the image showed and its " +
                    "general subject or purpose. Include at most one or two especially " +
                    "important details. Use no more than three short sentences. " +
                    "Reply with the reminder only.\n\nFile name: ${include.fileName}"
                ))
                parts.add(ImagePart("data:$mime;base64,$encoded"))

                val request = ChatCompletionRequest(
                    model = ModelId(lineModel),
                    maxTokens = IncludeAuxiliaryRequestPolicy.ARTIFACT_MAX_TOKENS,
                    messages = listOf(
                        ChatMessage(role = ChatRole.User, content = parts)
                    )
                )
                val raw = withAttachmentUsage(lineModel, include.id, UsageFunction.REMOVAL) { client.chatCompletion(request) }
                    .choices.firstOrNull()?.message?.content
                IncludeTextPolicy.sanitizeArtifactLine(raw, include.fileName)
            }
        } catch (_: Exception) {
            null
        }
    }
    /** `/compact` deliberately ends at the preceding assistant response. The
     * command itself is never stored or transmitted, and any trailing user text
     * belongs to the new, uncompacted portion of the conversation. */
    internal fun compactThroughLastAssistantResponse() {
        val snapshot = summarizerSnapshot() ?: return
        val lastAssistant = snapshot.entries.indexOfLast { it.isBot }
        if (lastAssistant < 0) return
        startManualCompaction(
            snapshot.copy(entries = snapshot.entries.take(lastAssistant + 1))
        )
    }
    /** True when this chat's requests use summarizer transmission at all —
     *  the excluded paths (decision 12) always send full history. The old
     *  Function Calling exclusion is gone with the feature
     *  (image-generation-rebuild-plan.md §15): those chats now follow the
     *  normal summarizer rules like any other chat. */
    internal fun summarizerTransmissionActive(): Boolean =
        (preferences?.getChatUseSummarizer() == true ||
            (preferences?.getManualCompactionBoundary() ?: 0) > 0) &&
            preferences?.getUseSummarizedConversationProjection() != false &&
            !model.contains(":ft") && !model.contains("ft:")
    /**
     * Reads one compatible summary/bookmark pair on the main thread. If the
     * pre-6.2 state cannot be invalidated, stale summary text is omitted and
     * the full conversation-reference layer is used; attachment payloads can
     * therefore never appear through both layers.
     */
    internal fun frozenSummarizerState(): FrozenSummarizerState {
        if (!summarizerTransmissionActive()) {
            return FrozenSummarizerState(false, 0, null)
        }
        val prefs = preferences ?: return FrozenSummarizerState(true, 0, null)
        if (!prefs.ensureSummarizerProjectionCompatibility()) {
            return FrozenSummarizerState(true, 0, null)
        }
        // The automatic Summarizer sends every summary section, in order,
        // exactly as the Summary screen shows them, then the messages after
        // the last section in full. Compact keeps its single summary below.
        if (prefs.getChatUseSummarizer()) {
            val sources = summarizerSnapshot()?.sources() ?: return FrozenSummarizerState(true, 0, null)
            val sections = org.teslasoft.assistant.util.summarizer.SummarySectionStore.load(prefs, sources)
                ?: return FrozenSummarizerState(true, 0, null)
            return FrozenSummarizerState(
                true,
                org.teslasoft.assistant.util.summarizer.SummarySections.coveredCount(sections, sources),
                org.teslasoft.assistant.util.summarizer.SummarySections.injection(
                    getString(R.string.summarizer_sections_injection_header),
                    sections
                )
            )
        }
        val folded = prefs.getSummarizerFoldedCount()
        val summary = prefs.getSummarizerSummary()
        val injection = summary.takeIf { it.isNotBlank() }?.let {
            getString(R.string.summarizer_injection_header) + "\n\n" + it
        }
        return FrozenSummarizerState(true, folded, injection)
    }
    internal fun experimentalModeOn(): Boolean =
        preferences?.getChatLastMessageOnly() == true
    /** Experimental Mode sends no summary, as in a fresh chat. */
    internal fun experimentalSummarizerState(experimental: Boolean): FrozenSummarizerState =
        if (experimental) FrozenSummarizerState(false, 0, null) else frozenSummarizerState()
    internal fun canonicalConversationSnapshot(): List<CanonicalConversationMessage> =
        messages.map(::canonicalMessage)
    /** A message hidden from the AI keeps its slot (so indexes stay aligned
     *  with the fold-in bookmark) but contributes no words or attachments. */
    internal fun canonicalMessage(message: HashMap<String, Any>): CanonicalConversationMessage =
        org.teslasoft.assistant.ui.chat.ModelFacingMessageText.canonicalMessage(this, message)
    /** One snapshot entry per stored message so indexes stay aligned with
     *  the fold-in bookmark; blank entries advance it without being sent. */
    internal fun summarizerSnapshot(): org.teslasoft.assistant.util.summarizer.SummarizerController.Snapshot? {
        if (isFinishing || isDestroyed || chatStorageUnavailable || chatId.isEmpty()) return null
        // Retry briefly removes the old row before inserting its replacement.
        // Do not reconcile ownership against that temporary absence.
        if (pendingRetryMessageId?.let { id ->
                messages.none { org.teslasoft.assistant.preferences.MessageIdentity.idOf(it) == id }
            } == true
        ) return null
        // A message that just received its permanent ID is saved at once, so
        // a section (or a backup) never refers to an ID that was never stored.
        if (org.teslasoft.assistant.preferences.MessageIdentity.ensure(messages)) saveSettings()
        val entries = org.teslasoft.assistant.ui.chat.ModelFacingMessageText
            .summarizerEntries(this, messages).map { it.second }
        return org.teslasoft.assistant.util.summarizer.SummarizerController.Snapshot(
            entries,
            preferences?.getChatSummarizerWindow() ?: 20
        )
    }
    /** Image ids whose summary call is in flight, so a repeat pass (each
     *  turn, each resume) never starts a second call for the same image. */
    internal val imageSummaryInFlight = HashSet<String>()
    /**
     * Give every completed generated image a token-saving summary, silently.
     * Independent of the conversation-summarizer toggle: whenever a Summary
     * Model is configured, each image whose prompt has no summary and no user
     * edit yet is summarized once. A failure is quiet — the image keeps
     * sending its full prompt and the next turn or resume tries again (owner
     * request, Aug 16 2026).
     */
    internal fun ensureImageSummaries() {
        val controller = summarizerController ?: return
        if (!org.teslasoft.assistant.util.summarizer.SummarizerController.isConfigured(this)) return
        val targets = messages.flatMap { msg ->
            if (msg["isBot"] != true) return@flatMap emptyList()
            // A hidden image's prompt is not sent to any model.
            if (MessageVisibility.isHidden(msg)) return@flatMap emptyList()
            if (msg.containsKey(ResponseGroupCodec.KEY)) return@flatMap ResponseGroupImages.pendingSummaries(msg)
            val meta = GeneratedImageMetadata.fromJson(msg[GeneratedImageMetadata.KEY]?.toString())
                ?: return@flatMap emptyList()
            if (meta.status != GeneratedImageMetadata.STATUS_COMPLETE || meta.prompt.isBlank() || meta.effectiveSummary() != null)
                return@flatMap emptyList()
            listOf(meta)
        }.distinctBy { it.imageId }.filter { it.imageId !in imageSummaryInFlight }
        for (meta in targets) {
            imageSummaryInFlight.add(meta.imageId)
            lifecycleScope.launch {
                try {
                    val summary = controller.summarizeImagePrompt(meta.prompt)
                    if (!summary.isNullOrBlank()) applyImageSummary(meta.imageId, meta.prompt, summary)
                } finally { imageSummaryInFlight.remove(meta.imageId) }
            }
        }
    }
    /** Store a freshly made image summary on its message, unless a user edit
     *  or another summary landed meanwhile, then refresh the row and the
     *  model projection. */
    internal fun applyImageSummary(imageId: String, prompt: String, summary: String) {
        if (parallelChat?.applyImageSummary(imageId, prompt, summary) == true) return
        val index = messages.indexOfFirst {
            GeneratedImageMetadata.fromJson(it[GeneratedImageMetadata.KEY]?.toString())?.imageId == imageId
        }
        if (index < 0) return
        val meta = GeneratedImageMetadata.fromJson(messages[index][GeneratedImageMetadata.KEY]?.toString())
            ?: return
        if (meta.prompt != prompt || meta.effectiveSummary() != null) return
        messages[index][GeneratedImageMetadata.KEY] = meta.withImageSummary(summary).toJson()
        saveSettings()
        rebuildModelProjection()
        adapter?.notifyItemChanged(index)
    }
    /** The routing this chat uses for [model] on the active endpoint: the
     *  chat's own routing when it has one, else the saved favorite, else null. */
    internal fun favoriteForActiveEndpoint(model: String): org.teslasoft.assistant.preferences.dto.FavoriteModelObject? =
        requestHooks.favorite(model)
    internal fun deliverObservedReasoning(
        observation: ReasoningObservationContext,
        learnedCapability: org.teslasoft.assistant.reasoning.ReasoningCapability?
    ) {
        runOnUiThread {
            if (isFinishing || isDestroyed || !observation.canDeliver()) return@runOnUiThread
            val index = messages.indexOfFirst {
                org.teslasoft.assistant.conversation.reply.ObservedReasoning.belongsTo(it, observation)
            }
            if (index < 0) return@runOnUiThread
            if (!org.teslasoft.assistant.conversation.reply.ObservedReasoning.applyTo(messages[index], observation, learnedCapability)) {
                return@runOnUiThread
            }
            adapter?.notifyItemChanged(index)
            saveSettings()
        }
    }
    /** Values that require rebuilding request clients, without reloading the UI. */
    internal fun endpointConnection(endpoint: ApiEndpointObject?): List<Any?>? = endpoint?.let {
        listOf(it.host, it.chatEndpoint, it.apiKey, it.authType,
            it.connectTimeoutSeconds, it.responseTimeoutSeconds)
    }
    /**
     * Decide which companion a brand-new chat opens with:
     *   1. Default to the companion from the most recent chat that received a
     *      successful assistant response.
     *   2. If no successful companion has been recorded yet, or it was deleted,
     *      use the companion at the top of the list.
     *   3. If no companion exists at all, prompt the owner to create one and
     *      open the creation screen.
     * One-shot per chat (the persona_activation_seeded flag) and only for an
     * empty chat, so existing conversations are never retroactively changed.
     */
    internal fun seedPersonaAndActivationDefaults() {
        if (!ensureActiveCompanion(promptWhenEmpty = true)) return
        if (preferences?.isPersonaActivationSeeded() == true) return

        preferences?.setPersonaActivationSeeded(true)

        // initUI performs the first avatar paint before initAI reaches this
        // new-chat seeding step. Re-resolve after assigning the Companion;
        // AvatarRefreshCoordinator drops the earlier fallback result if its
        // storage lookup finishes later.
        refreshCompanionAvatar()

        if (preferences?.getActivationPromptId().isNullOrEmpty()) {
            val lastActivation = preferences?.getLastUsedActivationPromptId().orEmpty()
            if (lastActivation.isNotEmpty()) {
                val activation = ActivationPromptPreferences
                    .getActivationPromptPreferences(this)
                    .getActivationPrompt(lastActivation)
                if (activation.label.isNotEmpty()) {
                    preferences?.setActivationPromptId(lastActivation)
                    // Mirror the QuickSettings selection flow: the prompt text is
                    // what setup() reads and sends as the first message.
                    preferences?.setPrompt(activation.prompt)
                }
            }
        }
    }
    /**
     * Preserve a valid Companion selection. If it is empty or points to a
     * deleted Companion, recover the last successful selection and then the
     * first listed Companion. Existing chats are repaired too, so Quick
     * Settings cannot fall through to "No Companion" while one exists.
     */
    internal fun ensureActiveCompanion(promptWhenEmpty: Boolean): Boolean {
        val personas = PersonaPreferences.getPersonaPreferences(this).getPersonasList()
        val current = preferences?.getPersonaId().orEmpty()
        val resolved = CompanionSelectionPolicy.resolve(
            currentId = current,
            lastSuccessfulId = preferences?.getLastSuccessfulPersonaId(),
            availableIds = personas.map { it.id }
        )
        if (resolved == null) {
            if (promptWhenEmpty) promptCreateFirstCompanion()
            return false
        }
        if (resolved != current) {
            preferences?.setPersonaId(resolved)
            refreshCompanionAvatar()
        }
        return true
    }
    /** Initialize a brand-new chat's lorebook selection once. The companion's
     * default and linked books begin on; later Quick Settings choices are
     * preserved by [ChatLoreBookSelection]. */
    internal fun seedLoreBooksForNewChat() {
        if (preferences?.isLoreBooksSeeded() == true) return
        preferences?.setLoreBooksSeeded(true)

        val personaId = preferences?.getPersonaId().orEmpty()
        if (personaId.isEmpty()) return

        try {
            val store = LoreBookStore.getInstance(this)
            val persona = PersonaPreferences.getPersonaPreferences(this).getPersona(personaId)
            preferences?.let { ChatLoreBookSelection.reconcile(it, persona, store) }
        } catch (e: Exception) {
            // Store unavailable (SQLCipher key problem): skip seeding, keep the chat usable.
            org.teslasoft.assistant.preferences.memory.MemoryLog.log(this, "LoreBook", "error", "Lorebook seeding skipped: ${e.message}")
        }
    }
    /*
    * Setup SpeakGPT with activation prompt.
    * */
    internal fun setup() {
        if (messages.isNotEmpty()) {
            ensureActiveCompanion(promptWhenEmpty = false)
        }
        if (messages.isEmpty()) {
            seedPersonaAndActivationDefaults()
            seedLoreBooksForNewChat()
            val prompt: String = preferences!!.getPrompt()

            if (prompt.toString() != "" && prompt.toString() != "null" && prompt != "") {
                // An over-limit activation prompt is refused like any other
                // send: nothing is stored or sent, and it waits in the
                // message box.
                if (MessageLengthLimit.exceeds(prompt)) {
                    insertTranscriptIntoBox(prompt)
                    showMessageTooLong(prompt)
                    return
                }
                disableAutoScroll = false
                putMessage(prompt, false)

                chatMessages.add(
                    ChatMessage(
                        role = ChatRole.User,
                        content = prompt
                    )
                )

                disableTurnControlsUnlessTheyAreStops()
                setGenerationProgressVisible(true)

                setupScope = CoroutineScope(Dispatchers.Main + turnFence.element())

                setupScope?.launch {
                    setProgressStop {
                        stopReplyFromProgress {
                            userRequestedStop = true
                            cancel()
                            restoreUIState()
                            saveSettings()
                            syncChatProjection()
                        }
                    }

                    try {
                        generateResponse(prompt, false)
                    } catch (_: CancellationException) {
                        restoreUIState()
                    }
                }
            }
        }
    }
    internal fun loadModel() {
        model = preferences!!.getModel()
        endSeparator = preferences!!.getEndSeparator()
        prefix = preferences!!.getPrefix()
    }
    internal fun finishPendingCommit() {
        pendingConversation = false
        preferences?.setLastUsedChatId(chatId)
        screen?.intent?.putExtra("pendingConversation", false)
    }
    internal var historyWriter = org.teslasoft.assistant.preferences.ChatHistoryWriteOrder.historyWriter(this)

    internal fun saveSettings(
        synchronous: Boolean = false,
        bookmarkChanged: Boolean = false,
        onCommitted: ((ChatSession?, List<HashMap<String, Any>>) -> Unit)? = null
    ): ChatStorageHealth.WriteOutcome {
        if (deletingChat) return ChatStorageHealth.WriteOutcome.FAILED
        if (currentReplyRun?.handedOff == true) return ChatStorageHealth.WriteOutcome.OK
        attachedReply?.reconcileInto(messages)
        // A message deletion is settling the conversation; its one background
        // save, made right after, includes every change made meanwhile.
        if (holdSavesForDeletion) return ChatStorageHealth.WriteOutcome.OK
        // Guarded save (Round 4): ChatPreferences refuses the write when the
        // chat's storage is locked or its stored value is preserved-corrupt —
        // this screen's in-memory list came from that unreadable read, and
        // persisting it would overwrite the only copy. The refusal is logged
        // by the guard; the "Chat unavailable" state already blocks the UI.
        if (chatStorageUnavailable) return ChatStorageHealth.WriteOutcome.BLOCKED_CORRUPT
        // The inline image-confirmation card and the Creating Image row are
        // transient UI rows (image-generation-rebuild-plan.md §5) — never
        // persisted, so no unexplained empty assistant message is saved and
        // reopening cannot show a stale copy.
        val isTransientImageRow = { row: HashMap<String, Any> ->
            row[ChatAdapter.KEY_IMAGE_CONFIRMATION] == true ||
                row[ChatAdapter.KEY_IMAGE_PROGRESS] == true
        }
        // New messages receive their permanent ID before they are first saved.
        org.teslasoft.assistant.preferences.MessageIdentity.ensure(messages)
        val persistableMessages =
            if (messages.any(isTransientImageRow)) {
                ArrayList(messages.filterNot(isTransientImageRow))
            } else {
                messages
            }
        // Ordered with any background save of this chat (see
        // saveSettingsInBackground): an older snapshot never lands after this.
        val order = org.teslasoft.assistant.preferences.ChatHistoryWriteOrder.shared
        if (order.hasBackgroundWork()) {
            // The save worker may own CHAT_LIST_LOCK during a disk commit.
            // Queue the newest complete snapshot; never wait on it from here.
            ChatPreferences.getChatPreferences().prepareForSave(this, chatId, messages)
            val snapshot = ChatHistoryWriteOrder.snapshotOf(persistableMessages)
            val receipt = onCommitted?.let { ChatHistoryWriteOrder.Receipt() }
            val cid = chatId
            val seq = if (receipt == null) order.claim(cid) else order.claimWithReceipt(cid, receipt)
            order.saveInBackground(cid, seq, snapshot, bookmarkChanged, historyWriter)
            if (receipt != null && onCommitted != null) {
                // A failed disk can retry indefinitely. Keep the draft keys, not a closed screen.
                val owner = java.lang.ref.WeakReference(this)
                // Always post, even for a retry completed inside a main-thread read.
                CoroutineScope(Dispatchers.Main).launch {
                    val saved = receipt.result.await()
                    val session = owner.get()
                    if (receipt.current() && (session == null || (session.chatId == cid && !session.deletingChat))) {
                        onCommitted(session, saved)
                    }
                }
            }
            return ChatStorageHealth.WriteOutcome.OK
        }
        val seq = order.claim(chatId)
        val result = order.writeIfNewest(chatId, seq, { it == ChatStorageHealth.WriteOutcome.OK },
            committedRows = if (synchronous) persistableMessages else null) {
            ChatPreferences.getChatPreferences().saveChatHistory(
                this,
                chatId,
                persistableMessages,
                synchronous = synchronous,
                bookmarkChanged = bookmarkChanged
            )
        }
        if (result == ChatStorageHealth.WriteOutcome.OK) onCommitted?.invoke(this, persistableMessages)
        return result ?: ChatStorageHealth.WriteOutcome.OK
    }
    /**
     * Saves the conversation without making the screen wait: the rows are
     * copied now, then written in order on the save thread and retried until
     * that save, or a newer one, succeeds. Used by message deletion.
     */
    /**
     * A save made while a reply streams in. The rows are copied now and
     * written in order on the save thread, so the screen never waits on a
     * whole-history write; a newer save replaces one still waiting, and a
     * failed one is retried. A message deletion that is settling holds it,
     * as it holds [saveSettings].
     */
    internal fun saveStreamingProgress() {
        if (holdSavesForDeletion) return
        saveSettingsInBackground()
    }

    internal fun saveRegularProgressIfDue(nowUptime: Long) {
        if (nowUptime - lastStreamSaveUptime >= STREAM_SAVE_INTERVAL_MS) {
            lastStreamSaveUptime = nowUptime
            saveStreamingProgress()
        }
    }

    internal fun saveSettingsInBackground() {
        if (deletingChat || chatStorageUnavailable || chatId.isBlank() || currentReplyRun?.handedOff == true) return
        attachedReply?.reconcileInto(messages)
        val chatPreferences = ChatPreferences.getChatPreferences()
        // IDs and numbers are given to the live rows, so the snapshot and the
        // screen agree on them.
        chatPreferences.prepareForSave(this, chatId, messages)
        val rows = messages.filterNot {
            it[ChatAdapter.KEY_IMAGE_CONFIRMATION] == true || it[ChatAdapter.KEY_IMAGE_PROGRESS] == true
        }
        val order = org.teslasoft.assistant.preferences.ChatHistoryWriteOrder.shared
        order.saveInBackground(
            chatId,
            order.claim(chatId),
            org.teslasoft.assistant.preferences.ChatHistoryWriteOrder.snapshotOf(rows),
            bookmarkChanged = false,
            writer = historyWriter
        )
    }
    internal fun commitSentPdfUpdate(updated: ChatInclude): Boolean {
        val previousJson = ArrayList<kotlin.Pair<HashMap<String, Any>, String>>()
        val originalHashes = hashSetOf<String>()
        for (message in messages) {
            val existing = includesOf(message)
            if (existing.none { it.id == updated.id }) continue
            existing.filter { it.id == updated.id }.mapNotNullTo(originalHashes) { it.pdfFileHash }
            val original = message[INCLUDES_KEY]?.toString().orEmpty()
            previousJson.add(message to original)
            message[INCLUDES_KEY] = ChatInclude.listToJson(
                existing.map { if (it.id == updated.id) updated else it }
            )
        }
        if (previousJson.isEmpty()) return false

        val change = PdfChange()
        savingPdfs[updated.id] = change
        val includeId = updated.id
        val form = updated.form
        val outcome = saveSettings(synchronous = true) { session, saved ->
            if (session == null || session.savingPdfs[includeId] !== change) return@saveSettings
            val retained = org.teslasoft.assistant.conversation.responsegroups.ResponseGroupAttachments
                .retainedHashes(saved, "pdf") ?: return@saveSettings
            if (originalHashes.any { it in retained }) return@saveSettings
            val attachments = saved.flatMap(session::includesOf)
            if (attachments.any { it.hasLivePdfBytes() && it.pdfFileHash in originalHashes }) return@saveSettings
            val matches = attachments.filter { it.id == includeId }
            if (matches.isEmpty() || matches.any { it.form != form || it.hasLivePdfBytes() }) {
                return@saveSettings
            }
            session.savingPdfs.remove(includeId)
            change.release?.let(session::maybeDeletePdfBytes)
        }
        if (outcome != ChatStorageHealth.WriteOutcome.OK) {
            savingPdfs.remove(updated.id)
            previousJson.forEach { (message, original) ->
                message[INCLUDES_KEY] = original
            }
            // Android may return commit=false after already updating the
            // process-local SharedPreferences map. Re-save the restored
            // history to roll that map back as well; even another false disk
            // result installs the old value in memory before returning.
            saveSettings(synchronous = true)
            return false
        }
        return true
    }

    internal fun saveTurnAttachments(
        shouldAdd: Boolean,
        manualMemoryIdsForSend: List<String>,
        preparedTurn: PreparedRegularTurn?
    ) {
        // Attachments waiting in the strip belong to THIS message: they
        // move into its record so the document text is saved atomically
        // with the text it accompanies, and so it holds a fixed position
        // in history that the provider's prefix cache can cover on every
        // later turn. Only on shouldAdd — a retry re-sends an existing
        // message that already carries its own attachments.
        val sentManualMemoryIds = if (shouldAdd) {
            manualMemoryIdsForSend.also { ids ->
                if (messages.isNotEmpty()) MemoryAttachmentController.attachTo(messages.last(), ids)
            }
        } else emptyList()
        var transferredPendingIncludes = false
        if (shouldAdd) {
            val attached = if (preparedTurn != null) {
                pendingIncludes = arrayListOf()
                preparedTurn.pendingIncludes.map { it.forSentMessage() }
            } else {
                consumePendingIncludesForSend()
            }
            if (attached.isNotEmpty() && messages.isNotEmpty()) {
                messages[messages.size - 1][INCLUDES_KEY] = ChatInclude.listToJson(attached)
                transferredPendingIncludes = true
            }
            refreshIncludeStrip()
            refreshPersistentIncludeControls()
        }
        if (shouldAdd && (transferredPendingIncludes || sentManualMemoryIds.isNotEmpty())) {
            val user = messages.lastOrNull() ?: return
            saveAttachedTurn(user, sentManualMemoryIds)
        } else {
            saveSettings()
        }
    }

    internal fun saveAttachedTurn(
        user: HashMap<String, Any>, manual: List<String>
    ): ChatStorageHealth.WriteOutcome {
        MessageIdentity.ensure(listOf(user))
        val id = MessageIdentity.idOf(user)
        val sent = includesOf(user).mapTo(hashSetOf()) { it.id }
        if (sent.isEmpty() && manual.isEmpty()) return saveSettings(synchronous = true)
        val cid = chatId
        val context = applicationContext
        val prefs = preferences
        return saveSettings(synchronous = true) { session, saved ->
            val row = saved.firstOrNull { MessageIdentity.idOf(it) == id } ?: return@saveSettings
            if (manual.isNotEmpty() && MemoryAttachmentController.fromMessage(row) == manual &&
                MemoryAttachmentController.savedDraftIds(context, cid) == manual
            ) {
                if (session != null) session.completeManualMemoryDraft(manual)
                else MemoryAttachmentController.completeSavedDraft(context, cid, manual)
            }
            if (sent.isEmpty()) return@saveSettings
            val committed = ChatInclude.listFromJson(row[ChatActivity.INCLUDES_KEY]?.toString()).mapTo(hashSetOf()) { it.id }
            // A later composer edit may already have replaced or extended the strip.
            val stored = ChatInclude.listFromJson(prefs?.getPendingIncludes())
            val keep = stored.filterNot { it.id in sent && it.id in committed }
            if (keep.size != stored.size) {
                prefs?.setPendingIncludes(if (keep.isEmpty()) "" else ChatInclude.listToJson(keep))
            }
        }
    }

    internal fun parseMessage(
        message: String,
        shouldAdd: Boolean = true,
        preparedTurn: PreparedRegularTurn? = null
    ) {
        if (closed || deletingChat) return
        if (shouldAdd && parallelChat?.send(message) == true) return
        if (setupBlocksSend(preferences)) return
        // No sends into a chat whose stored history is locked or preserved-
        // corrupt (Round 4) — the blocking dialog owns this screen.
        if (chatStorageUnavailable) return
        // A new turn never starts with a regeneration left unsettled.
        if (shouldAdd) settlePendingRegeneration()
        if (preparedTurn != null) {
            // Intentionally do not re-read historical Include state here.
            // Phase 6.2 freezes that state for this dispatch; an edit/reduce/
            // remove after projection creation belongs to the next request.
            // Composer-owned pending Includes remain exact until committed.
            val stillExact = message == preparedTurn.rawMessage &&
                composerText() == preparedTurn.rawMessage &&
                pendingIncludes.toList() == preparedTurn.pendingIncludes &&
                manualMemoryDraftIds() == preparedTurn.manualMemoryIds &&
                model == preparedTurn.selectedModel &&
                preferences?.getApiEndpointId().orEmpty() == preparedTurn.selectedEndpointId
            if (!stillExact) {
                restoreUIState()
                return
            }
        }
        // A pending conversation has no chat-list row yet. Do not asynchronously
        // rewrite the still-empty list immediately before its first durable
        // commit; the commit itself creates the row with the current timestamp.
        // Existing chats continue to move to the top as soon as a turn starts.
        if (!pendingConversation) {
            val timestampChatId = chatId
            val app = applicationContext
            // Metadata shares the history lock too. Its timestamp update must
            // not bring a background deletion's disk wait back onto the UI.
            CoroutineScope(Dispatchers.IO).launch {
                ChatPreferences.getChatPreferences().putTimestampToChatById(app, timestampChatId)
            }
        }
        try {
            if (mediaPlayer?.isPlaying == true) {
                mediaPlayer?.stop()
                mediaPlayer?.reset()
            }
            tts?.stop()
        } catch (_: java.lang.Exception) {/* unused */}
        stopReadback()
        if (message != "") {
            val m = preparedTurn?.storedMessage ?: (prefix + message + endSeparator)
            val manualMemoryIdsForSend = if (
                (preferences?.getImagineCommandGlobal() == true || explicitImagineDraft) &&
                ImagineCommand.isImagineAttempt(message)
            ) emptyList() else (preparedTurn?.manualMemoryIds ?: manualMemoryDraftIds())
            var firstTurnCommitted = false
            if (pendingConversation && shouldAdd) {
                val first = hashMapOf<String, Any>(
                    "message" to m,
                    "isBot" to false,
                    ChatAdapter.KEY_MESSAGE_TIME to System.currentTimeMillis().toString()
                )
                stampUserIdentity(first)
                MemoryAttachmentController.attachTo(first, manualMemoryIdsForSend)
                val firstIncludes = (preparedTurn?.pendingIncludes ?: pendingIncludes)
                    .map { it.forSentMessage() }
                if (firstIncludes.isNotEmpty()) {
                    first[INCLUDES_KEY] = ChatInclude.listToJson(firstIncludes)
                }
                val committedHistory = ArrayList(messages).apply { add(first) }
                val result = NewConversationCoordinator(this).commitPendingConversation(
                    PendingConversationState(chatId, chatName, ConversationMode.CHAT),
                    committedHistory
                )
                if (!result.succeeded) {
                    showPendingCommitFailure()
                    return
                }
                messages.add(first)
                adapter?.notifyItemInserted(messages.size - 1)
                selectionMode?.rebuild(messages)
                scroll(true)
                conversationMode = ConversationMode.CHAT
                finishPendingCommit()
                firstTurnCommitted = true
            }
            val explicitlyArmedImagine = explicitImagineDraft &&
                ImagineCommand.isImagineAttempt(message)
            clearComposerAfterCommittedSend()
            explicitImagineDraft = false

            keyboardMode = false

            // Re-engage hands-free if an earlier error/hang-up left the loop
            // stopped: this manual turn is the user's "keep going" signal, so the
            // mic re-arms once the reply finishes reading back.
            resumeHandsFreeForManualTurn()

            if (shouldAdd && !firstTurnCommitted) putMessage(m, false)

            saveTurnAttachments(shouldAdd, manualMemoryIdsForSend, preparedTurn)

            disableTurnControlsUnlessTheyAreStops()
            setGenerationProgressVisible(true)

            // Rebuilt /imagine (image-generation-rebuild-plan.md §2.1): the
            // RAW typed text is parsed — not the stored prefix+separator
            // form — so the command triggers only at the start of the
            // message, and trailing --shape / --quality options override
            // the saved defaults for this request only (§11). The toggle is
            // the app-wide Enable /imagine setting (§5); the legacy
            // per-chat copy stops being read (§14).
            val imagineParse = if (
                preferences!!.getImagineCommandGlobal() || explicitlyArmedImagine
            ) {
                ImagineCommand.parse(message)
            } else {
                ImagineCommand.Parse.NotImagine
            }

            if (imagineParse is ImagineCommand.Parse.Request) {
                handleImagineRequest(imagineParse)
            } else if (imagineParse is ImagineCommand.Parse.EmptyPrompt) {
                putMessage("Prompt can not be empty. Use /imagine &lt;PROMPT&gt;", true)

                saveSettings()

                btnMicro?.isEnabled = true
                btnSend?.isEnabled = true
                setGenerationProgressVisible(false)
            } else if (imagineParse is ImagineCommand.Parse.InvalidOption) {
                // §11: an unknown or invalid trailing option is a clear
                // correctable error naming the supported options and
                // values, and no image is generated.
                putMessage(
                    getString(R.string.image_gen_invalid_option, imagineParse.optionText),
                    true
                )

                saveSettings()

                btnMicro?.isEnabled = true
                btnSend?.isEnabled = true
                setGenerationProgressVisible(false)
            } else {
                if (shouldAdd) {
                    chatMessages.add(
                        ChatMessage(
                            role = ChatRole.User,
                            // Not plain `m`: if this turn carried attachments
                            // they are part of what the model receives.
                            content = preparedTurn?.modelFacingMessage
                                ?: messages.lastOrNull()?.let { modelFacingContent(it) }
                                ?: m
                        )
                    )
                    syncChatProjection()
                }

                parseMessageScope = CoroutineScope(Dispatchers.Main + turnFence.element())
                parseMessageScope?.launch {
                    setProgressStop {
                        stopReplyFromProgress {
                            userRequestedStop = true
                            cancel()
                            restoreUIState()
                            saveSettings()
                            syncChatProjection()
                        }
                    }

                    try {
                        generateResponse(m, false, preparedTurn)
                    } catch (_: CancellationException) {
                        restoreUIState()
                    }
                }
            }
        }
    }
    /**
     * The rebuilt `/imagine` pipeline (image-generation-rebuild-plan.md
     * §2.1/§11/§13): pre-flight configuration check with the persistent
     * Configure dialog, §11 option resolution against the selected
     * generator's capabilities with the never-silent unsupported-option
     * notice, then one request through the shared generator coordinator.
     */
    internal fun handleImagineRequest(parsed: ImagineCommand.Parse.Request) {
        val globalPreferences = Preferences.getPreferences(this, "")
        val endpointId = globalPreferences.getImageGeneratorEndpointId()
        val generatorModelId = globalPreferences.getImageGeneratorModel()
        if (endpointId.isBlank() || generatorModelId.isBlank()) {
            saveSettings()
            restoreUIState()
            settlePendingRegeneration()
            holdForScreen { shown, done ->
                MaterialAlertDialogBuilder(shown, R.style.App_MaterialAlertDialog)
                    .setTitle(R.string.title_image_generation)
                    .setMessage(R.string.image_gen_configure_message)
                    .setPositiveButton(R.string.image_gen_action_configure) { _, _ ->
                        if (!screenVisible(shown)) return@setPositiveButton
                        done()
                        shown.startActivity(Intent(shown, ImageGenerationSettingsActivity::class.java))
                    }
                    .setNegativeButton(R.string.btn_cancel) { _, _ -> if (screenVisible(shown)) done() }
                    .setOnCancelListener { if (screenVisible(shown)) done() }
                    .show().also { shown.trackHeldDialog(it) }
            }
            return
        }

        val request = ImageGenerationRequest(
            prompt = parsed.prompt,
            shape = parsed.shapeOverride ?: ImageShape.AUTOMATIC,
            quality = parsed.qualityOverride ?: ImageQuality.AUTOMATIC,
            endpointId = endpointId,
            modelId = generatorModelId,
            parameters = globalPreferences.getImageGeneratorParameters().toMap(),
            defaultShape = globalPreferences.getImageGeneratorShape(),
            defaultQuality = globalPreferences.getImageGeneratorQuality()
        )

        sendCoordinatorImageRequest(request)
    }
    /** §5 progress experience: the generation runs in the process-level
     *  job registry — NOT an activity scope — so leaving the chat or
     *  recreating this screen cannot kill it or double it. This screen
     *  shows the inline Creating Image row (with its visible Cancel), and
     *  the busy state; the single terminal state arrives through
     *  [onImageJobFinished]. */
    internal fun sendCoordinatorImageRequest(request: ImageGenerationRequest) {
        disableTurnControlsUnlessTheyAreStops()
        setGenerationProgressVisible(true)
        setProgressStop { ImageGenerationJobRegistry.cancel(chatId) }
        showImageProgressCard()
        // Attach (idempotent) before starting: a chat whose id was assigned
        // after onCreate must still receive the terminal state here.
        screen?.let { ImageGenerationJobRegistry.attach(chatId, it) }
        ImageGenerationJobRegistry.start(
            this, chatId, chatName, request, ImageGenerationJobRegistry.Origin.IMAGINE
        )
    }
    /** Shows an image job's ending in the chat (also used by a message
     *  deletion, which shows the Cancelled ending of a job it stops). */
    internal fun applyImageTerminal(
        job: ImageGenerationJobRegistry.ActiveJob,
        terminal: ImageGenerationJobRegistry.Terminal
    ) {
        if (closed || deletingChat) return
        removeImageProgressCard()
        val fromImagine = job.origin == ImageGenerationJobRegistry.Origin.IMAGINE
        when (terminal) {
            is ImageGenerationJobRegistry.Terminal.Complete -> {
                putMessage("~file:" + terminal.marker, true)
                attachGeneratedImageRecord(terminal.metadata)
                scroll(true)
                scroll(false)
                saveSettings()
                // Make the token-saving summary right after the image finishes
                // (owner request, Aug 16 2026); silent, so chat is not disturbed.
                ensureImageSummaries()
                ChatPreferences.getChatPreferences()
                    .putTimestampToChatById(this, chatId)
                if (fromImagine) {
                    btnMicro?.isEnabled = true
                    btnSend?.isEnabled = true
                    setGenerationProgressVisible(false)
                }
            }
            is ImageGenerationJobRegistry.Terminal.Failed -> {
                if (fromImagine && screen?.let { !it.isFinishing && !it.isDestroyed } == true) {
                    presentImageGenerationFailure(job.request, terminal)
                } else {
                    // The image cause and the provider's own sanitized detail
                    // use the same failed-message formula as ordinary replies.
                    appendImageGenerationFailure(terminal)
                    saveSettings()
                }
            }
            is ImageGenerationJobRegistry.Terminal.Cancelled -> {
                putMessage(getString(R.string.image_gen_error_cancelled), true)
                attachGeneratedImageRecord(terminal.metadata)
                saveSettings()
                if (fromImagine) restoreUIState()
            }
        }
        // `/imagine` owns its whole turn, so a regeneration of it ends here.
        // A tool image is mid-turn; the surrounding reply settles it.
        if (fromImagine || pendingRegenerationAwaitsImageJob) settlePendingRegeneration()
    }
    /** §12: stamp the just-added terminal message with its structured
     *  record. Rides the same persisted map as the message text, so the
     *  two can never separate. */
    internal fun attachGeneratedImageRecord(metadata: GeneratedImageMetadata) {
        val last = messages.lastOrNull() ?: return
        if (last["isBot"] == true) {
            last[GeneratedImageMetadata.KEY] = metadata.toJson()
        }
    }
    /** Whether the most recent regular request carried the create_image
     *  tool — the §8 retry wrapper's evidence that a failure could be a
     *  tools rejection at all. */
    internal var lastRegularRequestCarriedImageTools = false
    internal fun chatToolCapabilityScopeKey(selectedModel: String): String =
        replyRun.chatToolCapabilityScopeKey(selectedModel)
    private suspend fun prepareDocumentTurn(selectedModel: String, settings: Preferences): DocumentTurn? {
        // Last-message-only is optional in Experimental Mode. All experimental
        // configurations, including full-history parallel replies, omit documents.
        if (!settings.getDocumentsEnabled() || preferences?.getChatExperimentalMode() != false ||
            !chatModelMayReceiveImageTool(selectedModel)) return null
        return withContext(Dispatchers.IO) {
            try { DocumentTurn.prepare(this@ChatSession, chatId, settings) }
            catch (cancel: CancellationException) { throw cancel }
            catch (error: Exception) {
                org.teslasoft.assistant.preferences.documents.logDocumentFailure(this@ChatSession, "prepare", error)
                null
            }
        }
    }

    internal fun chatModelMayReceiveImageTool(selectedModel: String): Boolean {
        if (preferences?.readExperimentalSetup()?.let { it.enabled && !it.allowImages } == true) return false
        return try {
            val chatEndpointId = preferences?.getApiEndpointId().orEmpty()
            if (chatEndpointId.isEmpty()) return true
            val chatEndpoint =
                apiEndpointPreferences?.getApiEndpoint(this, chatEndpointId) ?: return true
            ToolCapabilityStore.get(
                chatEndpoint.toolCapabilityByModel,
                chatToolCapabilityScopeKey(selectedModel)
            ) !=
                ToolCapability.UNSUPPORTED
        } catch (_: Exception) {
            true
        }
    }
    internal fun recordChatToolCapability(selectedModel: String, capability: ToolCapability) =
        replyRun.recordChatToolCapability(selectedModel, capability)
    /** The §8 UNSUPPORTED transition: record it, drop the dead streaming
     *  placeholder so the retry doesn't stack empty bubbles, and show the
     *  one-time notice — it appears exactly once because the learned state
     *  prevents any further tool-bearing request to this pair. Returns the
     *  state the pair had before, for the §13 capability-change entry. */
    internal fun learnToolsUnsupportedAndNotify(): ToolCapability {
        val previousState = try {
            val chatEndpointId = preferences?.getApiEndpointId().orEmpty()
            if (chatEndpointId.isEmpty()) ToolCapability.UNKNOWN
            else ToolCapabilityStore.get(
                apiEndpointPreferences?.getApiEndpoint(this, chatEndpointId)?.toolCapabilityByModel,
                chatToolCapabilityScopeKey(model)
            )
        } catch (_: Exception) {
            ToolCapability.UNKNOWN
        }
        recordChatToolCapability(model, ToolCapability.UNSUPPORTED)
        runOnUiThread {
            if (TokenUsageAccounting.removeEmptyAssistantForToolRetry(messages)) {
                adapter?.notifyItemRemoved(messages.size)
                selectionMode?.rebuild(messages)
            }
            putMessage(getString(R.string.image_gen_tools_unsupported_notice), true)
            saveSettings()
        }
        return previousState
    }
    /** §13 automatic capability-change entry, written once the without-tools
     *  retry has finished either way. Logging must never break the retry. */
    internal fun recordToolCapabilityChangeEntry(
        previousState: ToolCapability,
        rawError: String?,
        retrySucceeded: Boolean
    ) {
        try {
            val chatEndpointId = preferences?.getApiEndpointId().orEmpty()
            val endpoint = if (chatEndpointId.isEmpty()) null
            else apiEndpointPreferences?.getApiEndpoint(this, chatEndpointId)
            ImageGenerationEventLog.recordCapabilityChange(
                this,
                endpointLabel = endpoint?.label.orEmpty(),
                modelId = model,
                previousState = toolCapabilityLabel(previousState),
                newState = toolCapabilityLabel(ToolCapability.UNSUPPORTED),
                sanitizedError = ImageErrorSanitizer.sanitize(rawError, endpoint?.apiKey),
                retriedWithoutTools = true,
                retrySucceeded = retrySucceeded
            )
        } catch (_: Exception) { /* logging must never break the retry */ }
    }
    internal fun toolCapabilityLabel(capability: ToolCapability): String = when (capability) {
        ToolCapability.UNKNOWN -> "Unknown"
        ToolCapability.SUPPORTED -> "Supported"
        ToolCapability.UNSUPPORTED -> "Unsupported"
    }
    /** Resolved by the inline confirmation card's Create/Cancel tap. */
    /** The prompt of the image waiting for Create or Cancel, for a screen that attaches meanwhile. */
    internal var pendingImageConfirmationPrompt = ""
    internal var pendingImageConfirmation: CompletableDeferred<Boolean>? = null
    /** §5 confirmation: the inline card naming the companion, prompt
     *  collapsed behind View Prompt, plus the spoken announcement over the
     *  same read-aloud gate as replies (owner-approved wording) — in a
     *  hands-free conversation its completed readback is what re-arms the
     *  mic so the next utterance can answer. Skipped when Ask Before
     *  Creating is off. Cancelling the turn (the progress tap) cancels the
     *  await and removes the card. */
    internal suspend fun requestImageConfirmation(
        prompt: String,
        globalPreferences: Preferences,
        shouldPronounce: Boolean
    ): Boolean {
        if (!org.teslasoft.assistant.imagegen.PendingImageApproval.requiresConfirmation(
                globalPreferences.getAskBeforeAiImages(), preferences?.getPendingImageApproval())) return true
        val decision = CompletableDeferred<Boolean>()
        pendingImageConfirmation = decision
        pendingImageConfirmationPrompt = prompt
        saveWaitingImageApproval()
        runOnUiThread { showImageConfirmationCard(prompt) }
        pronounce(
            shouldPronounce,
            getString(
                R.string.image_gen_spoken_announcement,
                currentCompanionLabel().ifBlank { getString(R.string.chat_role_assistant) }
            )
        )
        try {
            return decision.await()
        } finally {
            // Answered, stopped or deleted: no longer waiting. Closing the
            // screen keeps it saved (parked) for the next opening.
            if (!imageApprovalParked) forgetWaitingImageApproval()
            // Deletion may have withdrawn this decision and a newer turn may
            // already own another confirmation card by the time we unwind.
            runOnUiThread {
                if (pendingImageConfirmation === decision) {
                    pendingImageConfirmation = null
                    removeImageConfirmationCard()
                }
            }
        }
    }
    /** §7 image tool flow: close the streamed text bubble (or drop an
     *  empty placeholder — §5 forbids saving an unexplained empty
     *  assistant message), execute at most one create_image call per turn
     *  (§6), return one tool result per call to the SAME conversation
     *  model, and stream its final text. Unknown tool names are never
     *  executed. Tools are not re-offered on the follow-up, so the turn
     *  cannot loop. */
    internal suspend fun handleAssistantToolCalls(
        calls: List<StreamedToolCallAssembler.AssembledToolCall>,
        originalRequest: ChatCompletionRequest?,
        streamedText: String,
        shouldPronounce: Boolean,
        streamingEnabled: Boolean,
        activeMemoryReferences: List<ActiveMemoryReference>,
        /** Continuing a turn saved while waiting for an image approval: its
         *  text row was already finished when it was saved. */
        resumed: Boolean = false
    ) {
        val owner = replyRun
        if (!resumed) {
            if (streamedText.isEmpty()) {
                carryPendingUsageFromEmptyAssistant()
                if (messages.isNotEmpty() && messages.last()["isBot"] == true) {
                    messages.removeAt(messages.size - 1)
                    adapter?.notifyItemRemoved(messages.size)
                    selectionMode?.rebuild(messages)
                }
            } else {
                markLastAssistantDone()
            }
            saveSettings()
        }
        if (owner.handedOff || turnFence.isStale())
            throw CancellationException("Reply continued without this screen")
        // Document requests have already been handled by the reply owner.
        // An image approval never captures the transient document exchange.
        val imageRequest = if (resumed) originalRequest else owner.toolTurnRequest ?: originalRequest
        currentToolTurn = ToolTurnSnapshot(
            calls, imageRequest, streamedText, streamingEnabled, activeMemoryReferences
        )

        val globalPreferences = Preferences.getPreferences(this, "")
        var executedImageCall = false
        val results =
            ArrayList<kotlin.Pair<StreamedToolCallAssembler.AssembledToolCall, String>>()
        for (call in calls) {
            val result = when {
                call.name != CreateImageTool.NAME -> {
                    ImageGenerationEventLog.recordToolMistake(
                        this, "the model called unknown tool \"${call.name}\""
                    )
                    CreateImageTool.errorResult(
                        "unknown tool \"${call.name}\" — it was not executed"
                    )
                }
                executedImageCall -> {
                    ImageGenerationEventLog.recordToolMistake(
                        this, "the model attempted more than one image in a single turn"
                    )
                    CreateImageTool.errorResult("only one image may be created per user turn")
                }
                else -> {
                    executedImageCall = true
                    executeCreateImageCall(call, globalPreferences, shouldPronounce)
                }
            }
            results.add(kotlin.Pair(call, result))
        }

        // §7.2: before dispatching the follow-up, make sure this turn's
        // reasoning state has finished being captured from the split stream, so
        // the assistant tool-call message can echo its reasoning_details back.
        // Bounded so a stalled observer can never hang the turn; skipped
        // entirely when reasoning was never observed for this turn.
        if (currentTurnReasoningObservationActive) {
            kotlinx.coroutines.withTimeoutOrNull(1500L) {
                currentTurnReasoningObserved?.await()
            }
        }

        var assistantCallId = 0
        val assistantToolCallMessage = ChatMessage(
            role = ChatRole.Assistant,
            content = streamedText.ifEmpty { null },
            toolCalls = calls.map { call ->
                ToolCall.Function(
                    id = ToolId(call.id ?: "call_${assistantCallId++}"),
                    function = FunctionCall(call.name, call.arguments)
                )
            }
        )
        var resultCallId = 0
        val toolResultMessages = results.map { pair ->
            ChatMessage(
                role = ChatRole.Tool,
                content = pair.second,
                toolCallId = ToolId(pair.first.id ?: "call_${resultCallId++}")
            )
        }
        currentToolTurn = null
        // A turn resumed after the app was closed has no exact original
        // request: no follow-up is rebuilt from anything else.
        if (imageRequest == null) return
        val followUpRequest = rebuildRequestWithoutTools(
            imageRequest,
            imageRequest.messages + assistantToolCallMessage + toolResultMessages,
            streamingEnabled
        )
        streamAssistantTextResponse(
            followUpRequest,
            shouldPronounce,
            streamingEnabled,
            activeMemoryReferences
        )
    }
    /** One §6-validated create_image execution: the user's saved quality
     *  default always applies (the tool has no quality field), §11 shape
     *  resolution reports model-side fallbacks in the tool result instead
     *  of interrupting the user, the §5 confirmation runs when enabled,
     *  and the shared coordinator generates the image. Failures put the
     *  §13 cause message in chat and return a clean tool error. */
    internal suspend fun executeCreateImageCall(
        call: StreamedToolCallAssembler.AssembledToolCall,
        globalPreferences: Preferences,
        shouldPronounce: Boolean
    ): String {
        val validation = CreateImageTool.validate(call.arguments)
        if (validation is CreateImageTool.Validation.Invalid) {
            // §13: model mistakes are log entries, never chat errors.
            ImageGenerationEventLog.recordToolMistake(this, validation.toolError)
            return CreateImageTool.errorResult(validation.toolError)
        }
        val valid = validation as CreateImageTool.Validation.Valid

        val request = CreateImageTool.requestFor(valid, globalPreferences)
            ?: return CreateImageTool.errorResult("no image generator is configured")

        if (!requestImageConfirmation(valid.prompt, globalPreferences, shouldPronounce)) {
            return CreateImageTool.cancelledResult()
        }

        // §5: the generation itself runs in the process-level job registry
        // so recreating this screen mid-turn cannot kill it or double it.
        // The attached screen shows the Creating Image row and appends the
        // single terminal chat message (and the registry records the §13
        // entries); this flow only builds the tool result.
        val job = withContext(Dispatchers.Main) {
            showImageProgressCard()
            // Attach (idempotent) before starting: a chat whose id was
            // assigned after onCreate must still receive the terminal state.
            screen?.let { ImageGenerationJobRegistry.attach(chatId, it) }
            ImageGenerationJobRegistry.start(
                this@ChatSession, chatId, chatName, request, ImageGenerationJobRegistry.Origin.TOOL
            )
        }
        return when (val terminal = job.await()) {
            is ImageGenerationJobRegistry.Terminal.Complete -> {
                CreateImageTool.successResult(terminal.marker, valid.description)
            }
            is ImageGenerationJobRegistry.Terminal.Failed ->
                CreateImageTool.errorResult(
                    "image generation failed: " + terminal.cause.name.lowercase()
                )
            is ImageGenerationJobRegistry.Terminal.Cancelled ->
                CreateImageTool.cancelledResult()
        }
    }
    /** ChatCompletionRequest is not a data class, so the §7 follow-up and
     *  the §8 without-tools retry rebuild it field-by-field, carrying the
     *  original sampling values and deliberately no tools. */
    @OptIn(com.aallam.openai.api.BetaOpenAI::class) // reading seed back is beta-gated
    internal fun rebuildRequestWithoutTools(
        original: ChatCompletionRequest,
        requestMessages: List<ChatMessage>,
        streamingEnabled: Boolean
    ): ChatCompletionRequest = ChatCompletionRequest(
        model = original.model,
        messages = requestMessages,
        maxTokens = original.maxTokens,
        temperature = original.temperature,
        topP = original.topP,
        frequencyPenalty = original.frequencyPenalty,
        presencePenalty = original.presencePenalty,
        seed = original.seed,
        logitBias = original.logitBias,
        // Ask supported providers to include token usage in the stream so the
        // Response Lifecycle Log can record provider-reported counts. Harmless
        // where unsupported: the field simply stays "not reported".
        streamOptions = if (streamingEnabled) StreamOptions(includeUsage = true) else null
    )
    /** The follow-up response after tool results (§7.7): plain streamed
     *  text into a fresh assistant bubble, then the normal turn
     *  completion. */
    internal suspend fun streamAssistantTextResponse(
        request: ChatCompletionRequest,
        shouldPronounce: Boolean,
        streamingEnabled: Boolean,
        activeMemoryReferences: List<ActiveMemoryReference>
    ) {
        var validatedRequest = request
        var validatedReferences = activeMemoryReferences
        val delivery = replyRun.toolTurnRecallDelivery
        if (delivery?.prompt != null) {
            val currentMessages = messages.map { HashMap(it) }
            val valid = try { withContext(Dispatchers.IO) {
                LiveConversationRecall.validForSend(this@ChatSession, chatId, delivery, currentMessages) &&
                    LiveConversationRecall.fits(
                        LiveConversationRecall.withMessages(request, delivery.withoutRecall(request.messages)),
                        delivery.prompt!!,
                        apiEndpointObject?.takeIf { it.contextWindowModelId == request.model.id }?.contextWindowTokens,
                        LiveConversationRecall.nativeDocuments(currentTurnNativePdfs))
            } } catch (e: CancellationException) { throw e }
                catch (_: Exception) { false }
            if (!valid) {
                validatedRequest = LiveConversationRecall.withMessages(request, delivery.withoutRecall(request.messages))
                validatedReferences = activeMemoryReferences.filterNot { it.source == ActiveMemoryReference.SOURCE_CONVERSATION }
                replyRun.toolTurnRecallDelivery = null
            }
        }
        val savedDelivery = replyRun.toolTurnSavedMemoryDelivery
        if (savedDelivery != null && (savedDelivery.hasContent || savedDelivery.manualMemoryIds.isNotEmpty())) {
            val revalidation = try {
                withContext(Dispatchers.IO) { savedDelivery.revalidate(this@ChatSession) }
            } catch (e: CancellationException) { throw e }
              catch (_: Exception) {
                if (savedDelivery.manualMemoryIds.isNotEmpty()) {
                    org.teslasoft.assistant.preferences.memory.enforcer.SavedMemoryDelivery.Revalidation.InvalidManual(
                        "A selected memory is no longer available."
                    )
                } else {
                    org.teslasoft.assistant.preferences.memory.enforcer.SavedMemoryDelivery.Revalidation.Updated(
                        null, emptyList(),
                        org.teslasoft.assistant.preferences.memory.enforcer.SavedMemoryDelivery.EMPTY
                    )
                }
            }
            when (revalidation) {
                is org.teslasoft.assistant.preferences.memory.enforcer.SavedMemoryDelivery.Revalidation.Unchanged -> Unit
                is org.teslasoft.assistant.preferences.memory.enforcer.SavedMemoryDelivery.Revalidation.Updated -> {
                    validatedRequest = LiveConversationRecall.withMessages(
                        validatedRequest, savedDelivery.applyTo(validatedRequest.messages, revalidation)
                    )
                    validatedReferences = org.teslasoft.assistant.preferences.memory.enforcer.SavedMemoryDelivery.replaceMemoryReferences(
                        validatedReferences, revalidation.memoryReferences
                    )
                    replyRun.toolTurnSavedMemoryDelivery = revalidation.delivery.takeIf { it.hasContent || it.manualMemoryIds.isNotEmpty() }
                    val continuationContextWindow = apiEndpointObject
                        ?.takeIf { it.contextWindowModelId == validatedRequest.model.id }
                        ?.contextWindowTokens
                    val activeRecall = replyRun.toolTurnRecallDelivery
                    if (activeRecall?.prompt != null) {
                        val stripped = LiveConversationRecall.withMessages(
                            validatedRequest, activeRecall.withoutRecall(validatedRequest.messages)
                        )
                        val recallFits = try {
                            withContext(Dispatchers.IO) {
                                LiveConversationRecall.fits(
                                    stripped, activeRecall.prompt!!, continuationContextWindow,
                                    LiveConversationRecall.nativeDocuments(currentTurnNativePdfs)
                                )
                            }
                        } catch (e: CancellationException) { throw e }
                          catch (_: Exception) { false }
                        if (!recallFits) {
                            validatedRequest = stripped
                            validatedReferences = validatedReferences.filterNot { it.source == ActiveMemoryReference.SOURCE_CONVERSATION }
                            replyRun.toolTurnRecallDelivery = null
                        }
                    }
                    val (canAssemble, approxInput) = withContext(Dispatchers.Default) {
                        val payload = LiveConversationRecall.payload(
                            validatedRequest, LiveConversationRecall.nativeDocuments(currentTurnNativePdfs)
                        )
                        val fitsHeap = RequestCapacity.canAssemble(
                            RequestCapacity.measure(payload),
                            RequestHeapState.current()
                        )
                        val tokens = (RequestCapacity.approximateInputTokens(payload)
                            as org.teslasoft.assistant.util.TokenMeasurement.Approximate).value.toLong()
                        fitsHeap to tokens
                    }
                    if (!canAssemble) {
                        throw IllegalStateException(getString(R.string.request_prepare_failed_body))
                    }
                    if (continuationContextWindow != null && approxInput >= continuationContextWindow.toLong()) {
                        throw IllegalStateException(
                            getString(
                                R.string.request_context_exceeded_body,
                                formatTokenCount(approxInput.coerceAtMost(Int.MAX_VALUE.toLong()).toInt()),
                                formatTokenCount(continuationContextWindow)
                            )
                        )
                    }
                }
                is org.teslasoft.assistant.preferences.memory.enforcer.SavedMemoryDelivery.Revalidation.InvalidManual -> {
                    replyRun.toolTurnSavedMemoryDelivery = null
                    throw IllegalStateException(revalidation.reason)
                }
            }
        }
        var response = ""
        putMessage("", true)
        markLastAssistantStreaming()
        attachActiveMemoryAttribution(validatedReferences)
        startLifecycle(ResponseLifecycle.PHASE_TOOL_CONTINUATION, validatedRequest.maxTokens)
        scroll(true)
        if (streamingEnabled) {
            generationRequestActive = true
            try {
                withGenerationRequestContext {
                    // Each piece is recorded by the reply (ReplyRun.accept) as it arrives.
                    val completions: Flow<ChatCompletionChunk> =
                        replyRun.relay(ai!!.chatCompletions(validatedRequest)) { ReplyPiece.of(it) }
                    // Dispatch begins at collection; a failure past this point is a real
                    // provider/network end, not a pre-dispatch one.
                    startGenerationNetworkDiagnostics()
                    providerRequestDispatched = true
                    completions.collect {
                        if (!currentCoroutineContext().isActive) throw CancellationException()
                        val received = replyRun.text
                        if (received != response) {
                            response = received
                            messages[messages.size - 1]["message"] = response
                            adapter?.notifyItemChanged(messages.size - 1)
                            scroll(false)
                        }
                    }
                }
            } finally {
                if (!turnFence.isStale()) generationRequestActive = false
            }
        } else {
            // A completed response is a real non-streaming API call. Do not
            // collect/buffer a stream: the client uses its Chat Completion
            // mechanism, which omits stream_options and waits for the full
            // response before returning.
            startGenerationNetworkDiagnostics()
            providerRequestDispatched = true
            try {
                generationRequestActive = true
                withGenerationRequestContext {
                    val client = ai!!
                    // The reply records the whole response (ReplyRun.accept).
                    replyRun.relayCall({ client.chatCompletion(validatedRequest) }) { ReplyPiece.of(it) }
                }
            } finally {
                if (!turnFence.isStale()) generationRequestActive = false
            }
            response = replyRun.text
            messages[messages.size - 1]["message"] = response
            adapter?.notifyItemChanged(messages.size - 1)
        }
        val providerDiagnostics = finalizeLifecycleSuccess()
        // Its lifecycle entry can wait; a deletion meanwhile settled this
        // reply, and its rows now belong to the conversation that remains.
        if (turnFence.isStale()) throw CancellationException("Retired by message deletion")
        applyProviderWarnings(providerDiagnostics)
        messages[messages.size - 1]["message"] = "$response\n"
        markLastAssistantDone()
        adapter?.notifyItemChanged(messages.size - 1)
        syncChatProjection(refreshUsage = false)
        pronounce(shouldPronounce, response)
        saveSettings()
        summarizerCycle()
        btnMicro?.isEnabled = true
        btnSend?.isEnabled = true
        setGenerationProgressVisible(false)
        ChatPreferences.getChatPreferences().putTimestampToChatById(this, chatId)
    }
    // ===== Response Lifecycle diagnostics (opt-in, off by default) =====
    // One record is written per VISIBLE generation request — never one
    // combined record for a whole multi-step turn — so a completed primary
    // stream and an interrupted continuation are two comparable entries that
    // share [currentLifecycleTurnId]. Capture is entirely gated on the toggle:
    // when it is off, [currentLifecycle] stays null and these helpers no-op.
    internal var currentLifecycle: ResponseLifecycleRecorder?
        get() = requestState.currentLifecycle
        set(value) { requestState.currentLifecycle = value }
    internal val generationRequestContext: ThreadLocal<GenerationRequestContext?>
        get() = requestState.requestContext
    internal var currentTurnNativePdfs: List<NativePdfPayload> = emptyList()
    internal suspend fun <T> withGenerationRequestContext(block: suspend () -> T): T {
        val context = GenerationRequestContext(
            currentProviderUsageAttempt,
            currentLifecycle,
            currentPricingCatalog,
            currentTurnNativePdfs,
            currentPricingCatalogEndpointFingerprint,
            messageId = messages.lastOrNull { it["isBot"] == true }
                ?.let(org.teslasoft.assistant.preferences.MessageIdentity::idOf).orEmpty(),
            reasoningAccumulator = currentTurnReasoning,
            reasoningObserved = currentTurnReasoningObserved,
            canDeliver = turnFence.deliveryGuard(),
            reasoningSink = replyRun.let { run -> { observation, capability -> run.deliverReasoning(observation, capability) } }
        )
        return try {
            kotlinx.coroutines.withContext(generationRequestContext.asContextElement(context)) {
                block()
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: org.teslasoft.assistant.preferences.ProviderStreamTerminalException) {
            throw e
        } catch (e: Exception) {
            throw GenerationAttemptFailureException(context.usageAttempt, e)
        }
    }
    /** Network transport evidence for the currently dispatched provider request. */
    internal var generationNetworkMonitor: org.teslasoft.assistant.util.GenerationNetworkMonitor? = null
    /** Whether the in-flight streamed request has actually begun dispatch/
     *  collection. False throughout request construction; set true immediately
     *  before the provider stream is collected, and reset per attempt in
     *  [startLifecycle]. This — never the mere existence of a visible assistant
     *  row — is the pre-dispatch boundary: a failure or a non-user, non-teardown
     *  cancellation while this is false ended before anything reached the
     *  provider, so it is recorded as request_not_sent and never written to the
     *  Provider Failure Log. */
    internal var providerRequestDispatched: Boolean
        get() = replyRun.dispatched
        set(value) { replyRun.dispatched = value }
    /** True only while the primary or tool-continuation Chat Completions call
     * is being serialized/dispatched. This keeps non-stream diagnostics
     * request-scoped even when no lifecycle recorder exists. */
    internal var generationRequestActive: Boolean
        get() = requestState.generationRequestActive
        set(value) { requestState.generationRequestActive = value }
    internal var lifecycleTurnCounter: Int = 0
    /** Mint the turn id shared by this turn's primary and continuation streams.
     *  Always cheap; the actual capture is still gated in [startLifecycle]. */
    internal fun beginLifecycleTurn() {
        lifecycleTurnCounter++
        currentLifecycleTurnId = "T" + System.currentTimeMillis().toString() + "-" + lifecycleTurnCounter
    }
    internal suspend fun startLifecycle(phase: String, requestedMaxOutput: Int?) =
        replyRun.startLifecycle(phase = phase, requestedMaxOutput = requestedMaxOutput)
    internal suspend fun finalizeLifecycleSuccess(): ProviderDiagnosticSnapshot? =
        replyRun.finalizeLifecycleSuccess()
    internal suspend fun finalizeLifecycleTerminal(
        outcome: ResponseLifecycle.Outcome, finishReasonDisplay: String,
        streamClosed: Boolean, termination: ResponseLifecycle.Termination, errorText: String?,
        keepCompletedUsage: Boolean = false
    ) = replyRun.finalizeLifecycleTerminal(
        outcome, finishReasonDisplay, streamClosed, termination, errorText, keepCompletedUsage
    )
    /** The row a reply's usage is recorded on, chosen before anything waits. */
    internal fun usageCarrier(): HashMap<String, Any>? =
        messages.lastOrNull { it["isBot"] == true }
            ?: messages.lastOrNull { it["isBot"] != true }
    internal fun applyProviderWarnings(snapshot: ProviderDiagnosticSnapshot?) =
        replyRun.applyProviderWarnings(snapshot = snapshot)
    /**
     * Prepares a normal typed turn without touching the composer, attachment
     * strip, or persisted history. Only [commitPreparedTurn] crosses that
     * boundary, after every capacity decision has completed.
     */
    internal fun prepareTypedTurn(rawMessage: String) {
        if (closed || deletingChat) return
        if (setupBlocksSend(preferences)) return
        if (chatStorageUnavailable || rawMessage.isEmpty() ||
            requestPreparationInProgress
        ) {
            return
        }
        // Checked before anything else happens, so a refused message leaves
        // the composer, keyboard and any pending regeneration untouched.
        val storedForm = storedFormOfTypedSend(rawMessage)
        if (storedForm != null && MessageLengthLimit.exceeds(storedForm)) {
            showMessageTooLong(storedForm)
            return
        }
        // A completed reply may still be naming its chat. Give the next send
        // priority over that optional request, but wait for its accounting and
        // the previous reply's cleanup before starting a new reply.
        val sendingScreen = screen
        if (autoTitleSendGate.deferSend {
                if (!closed && !deletingChat && !userRequestedStop && screen === sendingScreen &&
                    composerText() == rawMessage) prepareTypedTurn(rawMessage)
            }) return
        if (parallelChat?.beforeSend { prepareTypedTurn(rawMessage) } == true) return
        settlePendingRegeneration()

        // A send action always closes the software keyboard. Capacity or
        // capability checks may continue asynchronously, but the tap has
        // already completed the user's editing gesture.
        //
        // This close belongs to the send rather than to the user putting the
        // keyboard away, so the transcript is left free to follow the reply
        // instead of holding the position it had before the message was sent.
        disableAutoScroll = false
        chat?.releaseResizeAnchor()
        imeClosingForSend = true
        composerSurface?.dismissImeForSend()
        if (keyboardInput?.isKeyboardOpen != true) imeClosingForSend = false

        val compactCommand = org.teslasoft.assistant.util.summarizer.CompactCommand.parse(rawMessage)
        val effectiveMessage = when (compactCommand) {
            org.teslasoft.assistant.util.summarizer.CompactCommand.Parse.NotCompact -> {
                if (summarizerController?.currentOperationState() is
                    org.teslasoft.assistant.util.summarizer.SummarizerController.OperationState.Succeeded
                ) {
                    summarizerController?.keepFinishedCompaction()
                }
                rawMessage
            }
            org.teslasoft.assistant.util.summarizer.CompactCommand.Parse.CompactOnly -> {
                clearComposerAfterCommittedSend()
                compactThroughLastAssistantResponse()
                return
            }
            is org.teslasoft.assistant.util.summarizer.CompactCommand.Parse.CompactAndSend -> {
                compactThroughLastAssistantResponse()
                setComposerText(compactCommand.message)
                compactCommand.message
            }
        }

        if (parallelChat?.send(effectiveMessage) == true) return

        // The turn is being sent from here on, whether it is prepared below or
        // handed to the image or fine-tuned pipeline.
        showHandsFreePhase(org.teslasoft.assistant.conversation.voice.HandsFreePhase.GENERATING)

        // Preserve the existing non-chat command and fine-tuned pipelines.
        // They do not use the normal chat-completions request built below.
        // The old Function Calling diversion is gone with the feature (§15).
        val imagineAttempt =
            (preferences?.getImagineCommandGlobal() == true || explicitImagineDraft) &&
                ImagineCommand.isImagineAttempt(effectiveMessage)
        if (imagineAttempt ||
            model.contains(":ft") || model.contains("ft:")
        ) {
            parseMessage(effectiveMessage)
            return
        }

        requestPreparationInProgress = true
        val pendingSnapshot = pendingIncludes.toList()
        val manualMemorySnapshot = manualMemoryDraftIds()
        val selectedModel = model
        val endpointId = preferences?.getApiEndpointId().orEmpty()
        val maximumResponseTokens = activeEndpointMaxTokens(endpointId)
        val storedMessage = prefix + effectiveMessage + endSeparator
        val sentIncludes = pendingSnapshot.map { it.forSentMessage() }
        val sentIncludesJson = ChatInclude.listToJson(sentIncludes)
        val modelFacingMessage = IncludeMessageProjection.userContent(
            storedMessage,
            sentIncludesJson
        )
        val fullConversation = ArrayList(canonicalConversationSnapshot())
        fullConversation.add(
            CanonicalConversationMessage(
                isBot = false,
                text = storedMessage,
                includes = sentIncludes
            )
        )
        val experimental = experimentalModeOn()
        val canonical = ArrayList(ExperimentalMode.requestConversation(fullConversation, experimental))
        val summarizerState = experimentalSummarizerState(experimental)
        protectRequestImagePayloads(canonical)

        disableTurnControlsUnlessTheyAreStops()
        setGenerationProgressVisible(true)

        val preparationScope = beginRequestPreparation()
        preparationScope.launch {
            try {
                val preparedRequest = try {
                    withContext(Dispatchers.Default) {
                        val conversationProjection = freezeConversationProjection(
                            canonical,
                            summarizerState,
                            selectedModel
                        )
                        val frozen = buildFrozenRegularRequest(
                            conversationProjection = conversationProjection,
                            loreQuery = storedMessage,
                            selectedModel = selectedModel,
                            maximumResponseTokens = maximumResponseTokens,
                            manualMemoryIds = manualMemorySnapshot
                        )
                        val measurement = RequestCapacity.measure(frozen.payload)
                        var canAssemble = RequestCapacity.canAssemble(
                            measurement,
                            RequestHeapState.current()
                        )
                        if (!canAssemble) {
                            // A stale heap sample must not randomly reject the same
                            // request. Retry only the would-be failure after reclaiming
                            // unreachable request-preparation objects, off the UI thread.
                            Runtime.getRuntime().gc()
                            canAssemble = RequestCapacity.canAssemble(
                                measurement,
                                RequestHeapState.current()
                            )
                        }
                        Triple(
                            Pair(frozen, conversationProjection.hasFullImages),
                            canAssemble,
                            RequestCapacity.approximateInputTokens(frozen.payload)
                        )
                    }
                } finally {
                    if (parseMessageScope === preparationScope && !turnFence.isStale()) releaseRequestImagePayloads()
                }
                currentCoroutineContext().ensureActive()
                val frozen = preparedRequest.first.first
                if (!preparedRequest.second) {
                    requestPreparationInProgress = false
                    restoreUIState()
                    showRequestHardBlock(
                        R.string.request_prepare_failed_title,
                        getString(R.string.request_prepare_failed_body)
                    )
                    return@launch
                }

                val contextWindow = apiEndpointObject
                    ?.takeIf {
                        it.contextWindowModelId == selectedModel &&
                            preferences?.getApiEndpointId().orEmpty() == endpointId
                    }
                    ?.contextWindowTokens
                val decision = ModelContextCapacity.decide(
                    contextWindow,
                    preparedRequest.third,
                    maximumResponseTokens
                )
                val prepared = PreparedRegularTurn(
                    rawMessage = effectiveMessage,
                    storedMessage = storedMessage,
                    modelFacingMessage = modelFacingMessage,
                    pendingIncludes = pendingSnapshot,
                    manualMemoryIds = manualMemorySnapshot,
                    selectedModel = selectedModel,
                    selectedEndpointId = endpointId,
                    request = frozen.request,
                    payload = frozen.payload,
                    activeMemoryReferences = frozen.activeMemoryReferences,
                    contextDecision = decision,
                    nativePdfs = frozen.nativePdfs,
                    commitContext = frozen.commitContext,
                    recallDelivery = frozen.recallDelivery,
                    documentTurn = frozen.documentTurn,
                    savedMemoryDelivery = frozen.savedMemoryDelivery
                )
                val hasFullImages = preparedRequest.first.second

                when (decision) {
                    ModelContextDecision.Send -> visionCheckAndCommit(prepared, hasFullImages)
                    is ModelContextDecision.Block -> {
                        requestPreparationInProgress = false
                        restoreUIState()
                        showRequestHardBlock(
                            R.string.request_context_exceeded_title,
                            getString(
                                R.string.request_context_exceeded_body,
                                formatTokenCount(decision.requiredAtLeast),
                                formatTokenCount(decision.contextWindow)
                            )
                        )
                    }
                    is ModelContextDecision.WarnRange -> {
                        requestPreparationInProgress = false
                        restoreUIState()
                        showRequestWarning(
                            getString(
                                R.string.request_context_range_warning_body,
                                formatTokenCount(decision.minimumRequired),
                                formatTokenCount(decision.maximumRequired),
                                formatTokenCount(decision.contextWindow)
                            ),
                            prepared,
                            hasFullImages
                        )
                    }
                    is ModelContextDecision.WarnApproximate -> {
                        requestPreparationInProgress = false
                        restoreUIState()
                        showRequestWarning(
                            getString(
                                R.string.request_context_approximate_warning_body,
                                formatTokenCount(decision.approximateRequired),
                                formatTokenCount(decision.contextWindow)
                            ),
                            prepared,
                            hasFullImages
                        )
                    }
                }
            } catch (_: OutOfMemoryError) {
                // A request retired by a message deletion reports nothing.
                if (parseMessageScope !== preparationScope || turnFence.isStale()) return@launch
                requestPreparationInProgress = false
                restoreUIState()
                showRequestHardBlock(
                    R.string.request_prepare_failed_title,
                    getString(R.string.request_prepare_failed_body)
                )
            } catch (e: CancellationException) {
                if (parseMessageScope === preparationScope && !turnFence.isStale()) {
                    requestPreparationInProgress = false
                    restoreUIState()
                }
                throw e
            } catch (e: PdfPreparationException) {
                if (parseMessageScope !== preparationScope || turnFence.isStale()) return@launch
                requestPreparationInProgress = false
                restoreUIState()
                showRequestHardBlock(
                    R.string.pdf_request_failed_title,
                    getString(
                        R.string.pdf_request_failed_body,
                        e.attachmentName,
                        e.cause?.message ?: getString(R.string.include_error_unknown)
                    )
                )
            } catch (e: Exception) {
                if (parseMessageScope !== preparationScope || turnFence.isStale()) return@launch
                requestPreparationInProgress = false
                restoreUIState()
                val genError = GenerationErrorClassifier.classify(e)
                logGenerationError(genError, e, "request preparation")
                showRequestHardBlock(R.string.label_error, genError.chatMessage(this@ChatSession))
            }
        }
    }
    internal fun commitPreparedTurn(prepared: PreparedRegularTurn) {
        requestPreparationInProgress = false
        if (closed || deletingChat || composerText() != prepared.rawMessage ||
            prepared.storedMessage != prefix + prepared.rawMessage + endSeparator ||
            pendingIncludes.toList() != prepared.pendingIncludes ||
            manualMemoryDraftIds() != prepared.manualMemoryIds || model != prepared.selectedModel ||
            preferences?.getApiEndpointId().orEmpty() != prepared.selectedEndpointId) {
            restoreUIState()
            return
        }
        // Context-assistance, injection, and debug-log commits run in
        // regularGPTResponse right when dispatch begins, after wait-time revalidation.
        parseMessage(prepared.rawMessage, preparedTurn = prepared)
    }
    internal fun formatTokenCount(value: Int): String =
        NumberFormat.getIntegerInstance().format(value)
    /**
     * The message a typed or spoken send would store: prefix, text and end
     * separator, with a leading compact command removed the same way
     * [prepareTypedTurn] removes it. Null for a compact command with no
     * message, which stores nothing. The message limit measures this.
     */
    internal fun storedFormOfTypedSend(rawMessage: String): String? =
        when (val parsed = org.teslasoft.assistant.util.summarizer.CompactCommand.parse(rawMessage)) {
            org.teslasoft.assistant.util.summarizer.CompactCommand.Parse.NotCompact ->
                prefix + rawMessage + endSeparator
            org.teslasoft.assistant.util.summarizer.CompactCommand.Parse.CompactOnly -> null
            is org.teslasoft.assistant.util.summarizer.CompactCommand.Parse.CompactAndSend ->
                prefix + parsed.message + endSeparator
        }
    internal fun visionCheckAndCommit(
        prepared: PreparedRegularTurn,
        hasFullImages: Boolean
    ) {
        if (!hasFullImages) {
            activeImageCapabilityScope = null
            commitPreparedTurn(prepared)
            return
        }
        lifecycleScope.launch {
            val check = resolveImageCapability(prepared.selectedModel)
            when (check.decision.capability) {
                ImageCapability.SUPPORTED -> {
                    rememberImageCapabilityScope(check)
                    commitPreparedTurn(prepared)
                }
                ImageCapability.UNSUPPORTED -> {
                    requestPreparationInProgress = false
                    restoreUIState()
                    showImageCapabilityBlock(check.decision)
                }
                ImageCapability.UNKNOWN -> {
                    requestPreparationInProgress = false
                    restoreUIState()
                    showUnknownImageCapabilityWarning(
                        check,
                        onSend = {
                            rememberImageCapabilityScope(check)
                            revalidatePreparedTurnAfterWarning(prepared, hasFullImages = false, continueToVision = false)
                        }
                    )
                }
            }
        }
    }
    /**
     * Re-checks live saved memories after a capacity or vision warning wait
     * before committing [prepared]. If an edited memory grew the request past
     * device or model capacity, surfaces the local hard block or updated
     * capacity warning instead of sending an oversized request.
     */
    internal fun revalidatePreparedTurnAfterWarning(
        prepared: PreparedRegularTurn,
        hasFullImages: Boolean,
        continueToVision: Boolean
    ) {
        if (closed || deletingChat || requestPreparationInProgress) return
        val delivery = prepared.savedMemoryDelivery
        if (!delivery.hasContent && delivery.manualMemoryIds.isEmpty()) {
            if (continueToVision) visionCheckAndCommit(prepared, hasFullImages)
            else commitPreparedTurn(prepared)
            return
        }
        disableTurnControlsUnlessTheyAreStops()
        setGenerationProgressVisible(true)
        val preparationScope = beginRequestPreparation()
        preparationScope.launch {
            try {
                currentCoroutineContext().ensureActive()
                if (closed || deletingChat || turnFence.isStale() || parseMessageScope !== preparationScope) return@launch
                if (composerText() != prepared.rawMessage ||
                    prepared.storedMessage != prefix + prepared.rawMessage + endSeparator ||
                    pendingIncludes.toList() != prepared.pendingIncludes ||
                    manualMemoryDraftIds() != prepared.manualMemoryIds ||
                    model != prepared.selectedModel ||
                    preferences?.getApiEndpointId().orEmpty() != prepared.selectedEndpointId) {
                    requestPreparationInProgress = false
                    restoreUIState()
                    return@launch
                }
                val revalidation = try {
                    withContext(Dispatchers.IO) { delivery.revalidate(this@ChatSession) }
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    if (delivery.manualMemoryIds.isNotEmpty()) {
                        org.teslasoft.assistant.preferences.memory.enforcer.SavedMemoryDelivery.Revalidation.InvalidManual(
                            "A selected memory is no longer available."
                        )
                    } else {
                        org.teslasoft.assistant.preferences.memory.enforcer.SavedMemoryDelivery.Revalidation.Updated(
                            null, emptyList(),
                            org.teslasoft.assistant.preferences.memory.enforcer.SavedMemoryDelivery.EMPTY
                        )
                    }
                }
                currentCoroutineContext().ensureActive()
                if (closed || deletingChat || turnFence.isStale() || parseMessageScope !== preparationScope) return@launch
                when (revalidation) {
                    is org.teslasoft.assistant.preferences.memory.enforcer.SavedMemoryDelivery.Revalidation.Unchanged -> {
                        if (continueToVision) visionCheckAndCommit(prepared, hasFullImages)
                        else commitPreparedTurn(prepared)
                    }
                    is org.teslasoft.assistant.preferences.memory.enforcer.SavedMemoryDelivery.Revalidation.InvalidManual -> {
                        requestPreparationInProgress = false
                        restoreUIState()
                        showRequestHardBlock(R.string.label_error, revalidation.reason)
                    }
                    is org.teslasoft.assistant.preferences.memory.enforcer.SavedMemoryDelivery.Revalidation.Updated -> {
                        var updatedRequest = LiveConversationRecall.withMessages(
                            prepared.request,
                            delivery.applyTo(prepared.request.messages, revalidation)
                        )
                        var updatedReferences = org.teslasoft.assistant.preferences.memory.enforcer.SavedMemoryDelivery.replaceMemoryReferences(
                            prepared.activeMemoryReferences, revalidation.memoryReferences
                        )
                        var updatedRecallDelivery = prepared.recallDelivery
                        val contextWindow = apiEndpointObject
                            ?.takeIf {
                                it.contextWindowModelId == prepared.selectedModel &&
                                    preferences?.getApiEndpointId().orEmpty() == prepared.selectedEndpointId
                            }
                            ?.contextWindowTokens
                        val nativeDocs = LiveConversationRecall.nativeDocuments(prepared.nativePdfs)
                        if (updatedRecallDelivery.prompt != null) {
                            val stripped = LiveConversationRecall.withMessages(
                                updatedRequest, updatedRecallDelivery.withoutRecall(updatedRequest.messages)
                            )
                            val recallFits = try {
                                withContext(Dispatchers.IO) {
                                    LiveConversationRecall.fits(
                                        stripped, updatedRecallDelivery.prompt!!, contextWindow, nativeDocs
                                    )
                                }
                            } catch (e: CancellationException) {
                                throw e
                            } catch (_: Exception) {
                                false
                            }
                            if (!recallFits) {
                                updatedRequest = stripped
                                updatedReferences = updatedReferences.filterNot {
                                    it.source == ActiveMemoryReference.SOURCE_CONVERSATION
                                }
                                updatedRecallDelivery = LiveRecallDelivery()
                            }
                        }
                        val (updatedPayload, canAssemble, approxInput) = withContext(Dispatchers.Default) {
                            val payload = LiveConversationRecall.payload(updatedRequest, nativeDocs)
                            val measurement = RequestCapacity.measure(payload)
                            var fitsHeap = RequestCapacity.canAssemble(measurement, RequestHeapState.current())
                            if (!fitsHeap) {
                                Runtime.getRuntime().gc()
                                fitsHeap = RequestCapacity.canAssemble(measurement, RequestHeapState.current())
                            }
                            Triple(payload, fitsHeap, RequestCapacity.approximateInputTokens(payload))
                        }
                        currentCoroutineContext().ensureActive()
                        if (closed || deletingChat || turnFence.isStale() || parseMessageScope !== preparationScope) return@launch
                        if (!canAssemble) {
                            requestPreparationInProgress = false
                            restoreUIState()
                            showRequestHardBlock(
                                R.string.request_prepare_failed_title,
                                getString(R.string.request_prepare_failed_body)
                            )
                            return@launch
                        }
                        val maxResponseTokens = updatedRequest.maxTokens ?: activeEndpointMaxTokens()
                        val newDecision = ModelContextCapacity.decide(contextWindow, approxInput, maxResponseTokens)
                        val updatedPrepared = prepared.copy(
                            request = updatedRequest,
                            payload = updatedPayload,
                            activeMemoryReferences = updatedReferences,
                            contextDecision = newDecision,
                            recallDelivery = updatedRecallDelivery,
                            savedMemoryDelivery = revalidation.delivery
                        )
                        val oldApproxTokens = (RequestCapacity.approximateInputTokens(prepared.payload)
                            as? org.teslasoft.assistant.util.TokenMeasurement.Approximate)?.value ?: 0
                        val newApproxTokens = (approxInput
                            as? org.teslasoft.assistant.util.TokenMeasurement.Approximate)?.value ?: 0
                        val promptGrew = newApproxTokens > oldApproxTokens ||
                            (revalidation.prompt?.length ?: 0) > (delivery.prompt?.length ?: 0) ||
                            (revalidation.delivery.datePrefix?.length ?: 0) > (delivery.datePrefix?.length ?: 0)
                        val warnAgain = promptGrew || prepared.contextDecision == ModelContextDecision.Send
                        when (newDecision) {
                            ModelContextDecision.Send -> {
                                if (continueToVision) visionCheckAndCommit(updatedPrepared, hasFullImages)
                                else commitPreparedTurn(updatedPrepared)
                            }
                            is ModelContextDecision.Block -> {
                                requestPreparationInProgress = false
                                restoreUIState()
                                showRequestHardBlock(
                                    R.string.request_context_exceeded_title,
                                    getString(
                                        R.string.request_context_exceeded_body,
                                        formatTokenCount(newDecision.requiredAtLeast),
                                        formatTokenCount(newDecision.contextWindow)
                                    )
                                )
                            }
                            is ModelContextDecision.WarnRange -> {
                                if (warnAgain) {
                                    requestPreparationInProgress = false
                                    restoreUIState()
                                    showRequestWarning(
                                        getString(
                                            R.string.request_context_range_warning_body,
                                            formatTokenCount(newDecision.minimumRequired),
                                            formatTokenCount(newDecision.maximumRequired),
                                            formatTokenCount(newDecision.contextWindow)
                                        ),
                                        updatedPrepared,
                                        hasFullImages
                                    )
                                } else if (continueToVision) {
                                    visionCheckAndCommit(updatedPrepared, hasFullImages)
                                } else {
                                    commitPreparedTurn(updatedPrepared)
                                }
                            }
                            is ModelContextDecision.WarnApproximate -> {
                                if (warnAgain) {
                                    requestPreparationInProgress = false
                                    restoreUIState()
                                    showRequestWarning(
                                        getString(
                                            R.string.request_context_approximate_warning_body,
                                            formatTokenCount(newDecision.approximateRequired),
                                            formatTokenCount(newDecision.contextWindow)
                                        ),
                                        updatedPrepared,
                                        hasFullImages
                                    )
                                } else if (continueToVision) {
                                    visionCheckAndCommit(updatedPrepared, hasFullImages)
                                } else {
                                    commitPreparedTurn(updatedPrepared)
                                }
                            }
                        }
                    }
                }
            } catch (_: OutOfMemoryError) {
                if (parseMessageScope !== preparationScope || turnFence.isStale()) return@launch
                requestPreparationInProgress = false
                restoreUIState()
                showRequestHardBlock(
                    R.string.request_prepare_failed_title,
                    getString(R.string.request_prepare_failed_body)
                )
            } catch (e: CancellationException) {
                if (parseMessageScope === preparationScope && !turnFence.isStale()) {
                    requestPreparationInProgress = false
                    restoreUIState()
                }
                throw e
            }
        }
    }
    internal suspend fun awaitVisionCapabilityCheck(): Boolean {
        if (!conversationHasFullImages(requestMessageIncludes())) {
            activeImageCapabilityScope = null
            return true
        }
        val check = resolveImageCapability(model)
        return when (check.decision.capability) {
            ImageCapability.SUPPORTED -> {
                rememberImageCapabilityScope(check)
                true
            }
            ImageCapability.UNSUPPORTED -> {
                withContext(Dispatchers.Main) {
                    showImageCapabilityBlock(check.decision)
                }
                false
            }
            ImageCapability.UNKNOWN -> {
                if (isImageWarningSuppressed(check)) {
                    rememberImageCapabilityScope(check)
                    true
                }
                else suspendCancellableCoroutine { cont ->
                    showUnknownImageCapabilityWarning(
                        check,
                        onSend = {
                            rememberImageCapabilityScope(check)
                            if (cont.isActive) cont.resume(true)
                        },
                        onCancel = { if (cont.isActive) cont.resume(false) }
                    )
                }
            }
        }
    }
    @Volatile
    internal var activeImageCapabilityScope: String? = null
    internal fun rememberImageCapabilityScope(check: ResolvedImageCapabilityCheck) {
        activeImageCapabilityScope = ImageCapabilityScope.key(
            check.endpoint,
            check.modelId,
            check.routing
        )
    }
    /** Provider adapters gather evidence; this is the single shared lookup used
     * by typed sends, regeneration, and every other full-image request path. */
    internal suspend fun resolveImageCapability(modelId: String): ResolvedImageCapabilityCheck {
        val endpoint = apiEndpointObject
            ?: ApiEndpointObject("", "", "")
        val routing = ImageRoutingConfig.from(endpoint, favoriteForActiveEndpoint(modelId))
        var decision = ImageCapabilityResolver.resolve(endpoint, modelId, routing)
        val definitiveStoredModelMetadata =
            ImageCapabilityStore.getMetadata(endpoint.imageCapabilityByModel, modelId) !=
                ImageCapability.UNKNOWN ||
                ImageCapabilityStore.get(endpoint.imageCapabilityByModel, modelId) !=
                ImageCapability.UNKNOWN
        if (decision.capability == ImageCapability.UNKNOWN ||
            (decision.capability == ImageCapability.UNSUPPORTED && !definitiveStoredModelMetadata)
        ) {
            val live = ImageCapabilityMetadataClient.resolve(endpoint, modelId, routing)
            if (live.refreshedModelCapability != ImageCapability.UNKNOWN && endpoint.id.isNotBlank()) {
                val prefs = apiEndpointPreferences ?: ApiEndpointPreferences.getApiEndpointPreferences(this)
                val updated = prefs.updateImageCapabilityByModel(endpoint.id) { current ->
                    ImageCapabilityStore.setMetadata(current, modelId, live.refreshedModelCapability)
                }
                if (updated != null && apiEndpointObject?.id == endpoint.id) {
                    apiEndpointObject?.imageCapabilityByModel = updated
                }
            }
            decision = ImageCapabilityResolver.resolve(
                endpoint = endpoint,
                modelId = modelId,
                routing = routing,
                liveModelCapability = live.model,
                livePinnedProviderCapability = live.pinnedProvider
            )
        }
        return ResolvedImageCapabilityCheck(endpoint, modelId, routing, decision)
    }
    /** Resolve native PDF support from provider evidence without treating vision as proof. */
    internal suspend fun resolvePdfCapability(modelId: String): ResolvedPdfCapabilityCheck {
        val endpoint = apiEndpointObject ?: ApiEndpointObject("", "", "")
        val routing = PdfRoutingConfig.from(endpoint, favoriteForActiveEndpoint(modelId))
        var capability = PdfCapabilityResolver.resolve(endpoint, modelId, routing)
        if (capability == PdfCapability.UNKNOWN && routing.provider in setOf(
                PdfCapabilityProvider.OPENROUTER, PdfCapabilityProvider.NANOGPT
            )) {
            val live = PdfCapabilityMetadataClient.resolve(endpoint, modelId, routing)
            if ((live.model != PdfCapability.UNKNOWN || (routing.pinned && live.pinnedProvider != PdfCapability.UNKNOWN)) &&
                endpoint.id.isNotBlank()
            ) {
                val prefs = apiEndpointPreferences ?: ApiEndpointPreferences.getApiEndpointPreferences(this)
                val scope = PdfCapabilityResolver.scope(endpoint, modelId, routing)
                val updated = prefs.updatePdfCapabilityByModel(endpoint.id) { current ->
                    var next = current
                    if (live.model != PdfCapability.UNKNOWN) {
                        next = PdfCapabilityStore.setMetadata(next, modelId, live.model)
                    }
                    if (routing.pinned && live.pinnedProvider != PdfCapability.UNKNOWN) {
                        next = PdfCapabilityStore.setRoute(next, scope, live.pinnedProvider)
                    }
                    next
                }
                if (updated != null && apiEndpointObject?.id == endpoint.id) {
                    apiEndpointObject?.pdfCapabilityByModel = updated
                }
            }
            capability = PdfCapabilityResolver.resolve(
                endpoint, modelId, routing, live.model, live.pinnedProvider
            )
        }
        return ResolvedPdfCapabilityCheck(routing, capability)
    }
    internal fun activeEndpointMaxTokens(endpointId: String = preferences?.getApiEndpointId().orEmpty()): Int {
        val prefs = apiEndpointPreferences ?: ApiEndpointPreferences.getApiEndpointPreferences(this)
        return prefs.getMaxTokens(endpointId)
    }
    internal fun isImageWarningSuppressed(check: ResolvedImageCapabilityCheck): Boolean =
        check.endpoint.id.isNotBlank() && ImageCapabilityWarningStore.isSuppressed(
            this,
            check.endpoint,
            check.modelId,
            check.routing
        )
    internal fun recordVisionCapability(
        capability: ImageCapability,
        actualServingProvider: String? = null
    ) {
        val endpoint = apiEndpointObject ?: return
        val currentModel = model.ifBlank { preferences?.getModel() ?: "" }
        if (currentModel.isBlank()) return
        val routing = ImageRoutingConfig.from(endpoint, favoriteForActiveEndpoint(currentModel))
        val learnedRouting = if (
            capability == ImageCapability.UNSUPPORTED &&
            routing.provider.isAggregator &&
            !routing.pinned
        ) {
            val exactProvider = actualServingProvider?.trim()?.ifBlank { null }
                ?: run {
                    // An automatic/fallback aggregator rejection with no
                    // response-derived downstream identity is not exact enough
                    // to poison the model's routable path.
                    activeImageCapabilityScope = null
                    return
                }
            routing.copy(
                routingType = FavoriteModelObject.ROUTING_ONLY,
                pinnedProvider = exactProvider,
                allowFallbacks = false
            )
        } else {
            routing
        }
        val scopeKey = if (learnedRouting == routing) {
            activeImageCapabilityScope
                ?: ImageCapabilityScope.key(endpoint, currentModel, learnedRouting)
        } else {
            ImageCapabilityScope.key(endpoint, currentModel, learnedRouting)
        }
        if (endpoint.id.isNotBlank()) {
            val prefs = apiEndpointPreferences ?: ApiEndpointPreferences.getApiEndpointPreferences(this)
            val updated = prefs.updateImageCapabilityByModel(endpoint.id) { current ->
                ImageCapabilityStore.setLearned(current, scopeKey, capability)
            }
            if (updated != null && apiEndpointObject?.id == endpoint.id) {
                apiEndpointObject?.imageCapabilityByModel = updated
            }
        }
        activeImageCapabilityScope = null
    }
    /** Cancels generation, TTS, audio playback, recognizer, and the hands-free
     *  loop in one shot. Mirrors what long-press has always done; also reachable
     *  from a short tap when the AI is busy.
     *
     *  [source] names WHICH trigger fired, verbatim, in the log line. All three
     *  triggers used to log the identical "(stop tap)", so when a stop arrived
     *  with the screen off and the owner nowhere near the phone (July 11 2026
     *  report), the log claimed a tap that never happened and the real source
     *  was unprovable. Only three paths exist: the two mic-button touch paths
     *  (impossible with the screen off) and the notification Hang Up
     *  PendingIntent — which any paired device or app with notification access
     *  can fire without a human tap. */
    internal fun cancelAllAiActivity(
        source: String,
        keepSentReply: Boolean = false,
        endedThrough: String? = null,
        keepHeldWords: Boolean = false
    ) = voiceLogGroup.run { cancelAllAiActivityGrouped(source, keepSentReply, endedThrough, keepHeldWords) }
    /** A reply has been sent to the provider and has not ended. */
    internal fun sentReplyRunning(): Boolean =
        (replyTerminalPending && !userRequestedStop && currentReplyRun?.dispatched == true &&
            currentReplyRun?.ended != true) || attachedReply?.ended == false
    /**
     * [endedThrough] names what ended a hands-free conversation (see
     * HandsFreeEnding); while one is engaged, the voice log records that
     * instead of the general cancel line. [keepHeldWords] keeps the words of
     * a spoken turn that is waiting, unsent, for a dialog; nothing keeps
     * running for them.
     */
    internal fun cancelAllAiActivityGrouped(
        source: String,
        keepSentReply: Boolean = false,
        endedThrough: String? = null,
        keepHeldWords: Boolean = false
    ) {
        if (closed) return
        val keepHeldTurn = (keepSentReply || keepHeldWords) && pendingScreenDialog.keepsSession
        if (!keepHeldTurn) pendingScreenDialog.clear()
        // Stop and Hang Up end everything, a reply already sent included. Only
        // another chat taking the microphone lets a sent reply finish and be
        // saved, silently (no readback).
        val keepReply = keepSentReply && sentReplyRunning()
        parallelChat?.stopAll()
        logVoiceEvent(
            if (endedThrough != null && isHandsFreeEngaged()) {
                org.teslasoft.assistant.conversation.voice.HandsFreeEnding.logLine(endedThrough)
            } else {
                "all AI activity cancelled ($source)"
            }
        )
        cancelState = true
        // This funnel is only ever reached from a deliberate user action (Stop
        // spinner, notification Hang Up, mic tap, conversation button). Mark the
        // current generation's cancellation as user-initiated so it is treated
        // as a benign stop, not an app/lifecycle or unknown interruption.
        if (!keepReply) userRequestedStop = true
        // Stop is a deliberate user cancel, so it DOES end a running image
        // generation (unlike leaving the screen, which lets it finish).
        if (chatId != "") ImageGenerationJobRegistry.cancel(chatId)
        whisperTurnToken++ // invalidate any whisper turn callback still in flight
        handsFreeStopped = true
        handsFreeReadbackExpected = false
        handsFreeReadbackToken++ // invalidate any in-flight readback watchdog
        handsFreeHandler.removeCallbacksAndMessages(null)
        handsFreeSubmitRunnable = null
        handsFreeBuffer = ""
        // Stop must also cancel a reply that is still being GENERATED, not just
        // the audio. pronounce() runs unconditionally when the stream completes,
        // so an uncancelled generation meant: hit stop mid-generation, the
        // stream quietly finishes, and the full reply is read out loud anyway —
        // "I can't stop it from reading back to me." Cancelling the scopes takes
        // the same path as the progress-spinner cancel always has (each launch
        // site catches CancellationException and restores the UI; the
        // generateResponse finally releases the foreground service).
        if (keepReply) {
            endVoiceKeepingReply()
        } else if (keepHeldTurn) {
            // The held words were never sent; anything that is running stops.
            attachedReply?.stopByUser()
            currentReplyRun?.takeIf { !it.ended }?.stopByUser()
            endVoiceKeepingReply()
        } else {
            attachedReply?.stopByUser()
            killAllProcesses()
        }
        stopReadback()
        try { recognizer?.stopListening() } catch (_: Exception) { /* ignore */ }
        // A whisper-local capture holds the device mic (and the OS privacy
        // indicator) independently of the Google recognizer — a stop tap must
        // release that too, or the mic stays open with nothing consuming it.
        try { cancelOwnedWhisper() } catch (_: Exception) { /* ignore */ }
        isRecording = false
        transcriptionInProgress = false
        dictationBuffer = ""
        dictationStopRequested = false
        micIdle()
        // Any stop (in-app, notification Hang Up, mid-generation tap) also ends a
        // hands-free conversation: clear the engaged flag and reset the
        // conversation/send button from its red "live" look to resting.
        setHandsFreeEngaged(false)
        refreshConversationButton()
        stopHandsFreeService("stopped: $source")
    }
    /** The active companion's display name for this chat, or "" when none is
     *  set. A cheap prefs read; used to stamp each assistant reply so its label
     *  is locked to the companion that produced it. */
    internal fun currentCompanionLabel(): String {
        val personaId = preferences?.getPersonaId().orEmpty()
        if (personaId.isEmpty()) return ""
        return try {
            PersonaPreferences.getPersonaPreferences(this).getPersona(personaId).label
        } catch (_: Exception) {
            ""
        }
    }
    internal fun fallbackServingProvider(): String =
        replyRun.fallbackServingProvider()
    /** Locks a user message's label: the name that applies at send time,
     *  plus which identity supplied it so its style follows. */
    internal fun stampUserIdentity(map: MutableMap<String, Any>) {
        // The identity names load in the background (when the chat opens and
        // on every return to it). A message sent while a load is still running
        // reads them directly, so it is never stamped with a stale name.
        val rpId = preferences?.getChatRoleplayCharacterId().orEmpty()
        val glamourId = preferences?.getChatUserPersonaId().orEmpty()
        val loaded = identityRefreshesPending == 0 &&
            rpId == activeRoleplayUserId && glamourId == activeGlamourId
        val names = if (loaded) {
            activeRoleplayUserName to activeGlamourDisplayName
        } else {
            identityNamesNow(rpId, glamourId)
        }
        val identity = ChatSpeakerNames.activeUserIdentity(
            roleplayId = rpId,
            roleplayName = names.first,
            glamourId = glamourId,
            glamourName = names.second,
            defaultName = preferences?.getDefaultDisplayedUsername(),
            roleplayWins = preferences?.getRoleplayNamesReplaceGlamour() ?: true
        )
        identity.name?.let { map[ChatSpeakerNames.USER_NAME_KEY] = it }
        identity.sourceKey?.let { map[ChatSpeakerNames.USER_NAME_SOURCE_KEY] = it }
    }
    /** The Roleplay Character and Glamour names for these ids, read now.
     *  A blank Glamour Display Name falls back to the Glamour's own Name. */
    internal fun identityNamesNow(rpId: String, glamourId: String): kotlin.Pair<String?, String?> = try {
        if (!MemoryStore.isProvisioned(this)) {
            null to null
        } else {
            val store = MemoryStore.getInstance(this)
            rpId.takeIf { it.isNotEmpty() }?.let { store.getRoleplayCharacter(it)?.name } to
                glamourId.takeIf { it.isNotEmpty() }?.let { id ->
                    store.getUserPersona(id)?.let { it.displayName?.takeIf(String::isNotBlank) ?: it.name }
                }
        }
    } catch (_: Exception) {
        null to null
    }
    internal fun putMessage(message: String, isBot: Boolean) {
        // A retired reply can never add a row to the conversation.
        if (turnFence.isStale()) return
        val map: HashMap<String, Any> = HashMap()

        map["message"] = message
        map["isBot"] = isBot
        // A regenerated version retains the original turn's user bookmark.
        // Copy at creation so removing it while the reply streams stays removed.
        // Its title, notes and number come with it.
        if (isBot) pendingRetryOriginal?.original?.let { MessageBookmarks.copy(it, map) }
        map[org.teslasoft.assistant.preferences.chatsearch.SearchableMessageProjection.MESSAGE_ID_KEY] =
            (if (isBot) pendingRetryMessageId else null) ?: java.util.UUID.randomUUID().toString()
        // Every regenerated version keeps its slot's permanent number.
        if (isBot) {
            pendingRetryOriginal?.original
                ?.let(org.teslasoft.assistant.preferences.MessageNumbers::numberOf)
                ?.let { map[org.teslasoft.assistant.preferences.MessageNumbers.KEY] = it }
        }

        // When this message was created, for the Message Details popup. Stored
        // as a string so it round-trips through the generic Gson history map
        // like every other key. Both roles get one; nothing invents a time for
        // messages saved before this feature.
        map[ChatAdapter.KEY_MESSAGE_TIME] = System.currentTimeMillis().toString()

        // Lock this assistant reply's label to the companion active right now,
        // so a later companion switch never rewrites past labels.
        if (isBot) {
            val companion = currentCompanionLabel()
            if (companion.isNotBlank()) map[ChatAdapter.KEY_COMPANION_NAME] = companion
        } else {
            stampUserIdentity(map)
        }

        messages.add(map)
        adapter?.notifyItemInserted(messages.size - 1)
        refreshPersistentIncludeControls()

        selectionMode?.rebuild(messages)

        commitPendingConversationIfNeeded()

        scroll(true)
    }
    /**
     * A provisional conversation becomes a real, listed chat as soon as it
     * holds a turn.
     *
     * The typed-send path commits its own first turn before recording it. Every
     * other way a turn reaches this screen — voice auto-send through cloud or
     * on-device transcription, an image turn, a hands-free turn — records the
     * turn through putMessage and used to leave the conversation provisional
     * indefinitely: its history was written under its id, but no chat-list row
     * ever appeared, so it was missing from the drawer and was then discarded
     * when the screen closed. Committing here covers those paths with the same
     * durable write, and is a no-op once the conversation is committed.
     *
     * A failed commit deliberately leaves the conversation provisional: the
     * turns stay on disk, the commit journal retries at the next start, and
     * closing the screen no longer destroys them.
     */
    internal fun commitPendingConversationIfNeeded() {
        if (!pendingConversation || chatId.isBlank() || messages.isEmpty()) return
        val committed = NewConversationCoordinator(this).commitPendingConversation(
            PendingConversationState(chatId, chatName, conversationMode),
            ArrayList(messages)
        ).succeeded
        if (committed) finishPendingCommit()
    }

    // ---- Streamed-reply completion state (Round 3) ------------------------
    // A streamed assistant reply is persisted incrementally, so a partial reply
    // on disk is otherwise indistinguishable from a finished one. These helpers
    // stamp a persisted completion marker (see MessageCompletionState) onto the
    // reply's own message map, so the marker travels atomically in the same JSON
    // blob as the text — there is never a window where the text is final but the
    // state is stale.
    /** Tag the just-added assistant placeholder as actively streaming. Not
     *  saved eagerly: the marker rides the first mid-stream save, so no
     *  fragment ever reaches disk without it. A death before that first save
     *  leaves nothing on disk to mislead. */
    internal fun markLastAssistantStreaming() {
        if (turnFence.isStale()) return
        val last = messages.lastOrNull() ?: return
        if (last["isBot"] == true) {
            replyRun.claimRow(org.teslasoft.assistant.preferences.MessageIdentity.idOf(last))
            last[MessageCompletionState.KEY_STATE] = MessageCompletionState.STREAMING
            // Freeze the producing model onto the reply the moment it begins, so
            // a later model switch never relabels this turn (plan §4.1). Only a
            // genuine streamed reply reaches here — error/image placeholders do
            // not — so those correctly carry no model attribution.
            val usedModel = model.ifBlank { preferences?.getModel().orEmpty() }
            if (usedModel.isNotBlank()) last[ChatAdapter.KEY_MESSAGE_MODEL] = usedModel
            // Freeze the reasoning indicator for this reply from the SAME
            // capability and effort the request uses, so the action-bar glyph
            // shows what this turn was actually generated with (owner design,
            // Aug 2026). Absent for a model not known to reason → no glyph.
            val indicatorToken = usedModel.takeIf { it.isNotBlank() }
                ?.let { reasoningIndicatorTokenForModel(it) }
            if (indicatorToken != null) {
                last[ChatAdapter.KEY_MESSAGE_REASONING_LEVEL] = indicatorToken
            } else {
                last.remove(ChatAdapter.KEY_MESSAGE_REASONING_LEVEL)
            }
            // Reset request-completion state for this fresh reply. The exact
            // request-scoped capture is created by startLifecycle immediately
            // before dispatch; this reset prevents a usage record from a prior
            // reply being attached after a terminal race.
            pendingProviderUsageSnapshot = null
            pendingCompletedPricingCatalog = null
            pendingCompletedPricingCatalogEndpointFingerprint = null
            pendingCompletedPricingCatalogCompletedAtElapsedMs = null
            // Fresh reasoning accumulator for this turn. Unknown paths, visible
            // reasoning, and OpenRouter tool continuations attach it as needed.
            currentTurnReasoning = org.teslasoft.assistant.reasoning.ReasoningStreamAccumulator()
            currentTurnReasoningObservationActive = false
            currentTurnReasoningObserved = kotlinx.coroutines.CompletableDeferred()
        }
    }
    /** Attach the final request's exact Memory/Lorebook ids to this reply. */
    internal fun attachActiveMemoryAttribution(references: List<ActiveMemoryReference>) {
        if (turnFence.isStale()) return
        val last = messages.lastOrNull() ?: return
        if (last["isBot"] != true) return
        val encoded = ActiveMemoryAttribution.encode(references)
        if (encoded == null) {
            last.remove(ChatAdapter.KEY_ACTIVE_MEMORY_ATTRIBUTION)
        } else {
            last[ChatAdapter.KEY_ACTIVE_MEMORY_ATTRIBUTION] = encoded
        }
        adapter?.notifyItemChanged(messages.size - 1)
    }
    /** The current turn's reasoning accumulator (§7.2). Created when the
     *  streamed reply begins; fed by the response observer on relevant
     *  turns; read once the split stream drains to stamp the reply's Thinking
     *  content and to echo reasoning state on a tool-call continuation. Null
     *  between turns. */
    internal var currentTurnReasoning: org.teslasoft.assistant.reasoning.ReasoningStreamAccumulator?
        get() = replyRun.turnReasoning
        set(value) { replyRun.turnReasoning = value }
    /** True once the response observer has been asked to split this turn's
     *  stream for reasoning (display and/or continuation state), so the tool
     *  continuation knows to wait for that capture before dispatching. */
    internal var currentTurnReasoningObservationActive: Boolean
        get() = requestState.reasoningObservationActive
        set(value) { requestState.reasoningObservationActive = value }
    /** Completes when the observer finishes draining this turn's split stream,
     *  so a tool-call continuation can await reasoning_details capture before
     *  building the follow-up. Null between turns. */
    internal var currentTurnReasoningObserved: kotlinx.coroutines.CompletableDeferred<Unit>?
        get() = replyRun.turnReasoningObserved
        set(value) { replyRun.turnReasoningObserved = value }
    internal var currentProviderUsageAttempt: ProviderUsageAttempt?
        get() = requestState.currentUsageAttempt
        set(value) { requestState.currentUsageAttempt = value }
    internal var currentPricingCatalog: Deferred<TokenPricingCatalog>?
        get() = replyRun.pricingCatalog
        set(value) { replyRun.pricingCatalog = value }
    internal var currentPricingCatalogEndpointFingerprint: String?
        get() = replyRun.pricingCatalogEndpointFingerprint
        set(value) { replyRun.pricingCatalogEndpointFingerprint = value }
    internal var pendingProviderUsageSnapshot: ProviderUsageSnapshot?
        get() = replyRun.pendingUsageSnapshot
        set(value) { replyRun.pendingUsageSnapshot = value }
    internal var pendingCompletedPricingCatalog: Deferred<TokenPricingCatalog>?
        get() = replyRun.pendingPricingCatalog
        set(value) { replyRun.pendingPricingCatalog = value }
    internal var pendingCompletedPricingCatalogEndpointFingerprint: String?
        get() = replyRun.pendingPricingCatalogEndpointFingerprint
        set(value) { replyRun.pendingPricingCatalogEndpointFingerprint = value }
    internal var pendingCompletedPricingCatalogCompletedAtElapsedMs: AtomicLong?
        get() = replyRun.pendingPricingCatalogCompletedAtElapsedMs
        set(value) { replyRun.pendingPricingCatalogCompletedAtElapsedMs = value }
    /** While a Retry is in flight, the versions the regenerated reply will be
     *  folded into: the prior turn's existing version list, or its single
     *  current reply wrapped as version one. Null for an ordinary first-time
     *  reply, which is never versioned. */
    internal var pendingRetryVariants: MutableList<HashMap<String, String>>? = null
    /** The reply a Retry removed, kept (and saved) until the regeneration
     *  settles so it can be put back when no new reply is produced. */
    internal var pendingRetryOriginal: org.teslasoft.assistant.ui.chat.RegenerationRecovery.Pending? = null
    /** A regeneration whose image is still being created after this screen
     *  was recreated; it settles when that image job finishes. */
    internal var pendingRegenerationAwaitsImageJob = false
    /**
     * Fold the just-finished regenerated reply into its turn's version list as
     * the newest version and make it the canonical one, preserving every prior
     * version for browsing. No-op unless a Retry set [pendingRetryVariants].
     * Runs on both a successful and a terminal (interrupted/failed) finish so a
     * failed regeneration never discards the versions that came before it.
     */
    internal fun mergePendingRetryVariants() {
        val history = pendingRetryVariants ?: return
        val last = messages.lastOrNull() ?: return
        if (last["isBot"] != true) return
        // Confirmation/progress cards disappear when the image ends. Earlier
        // versions must be folded into its real terminal row instead.
        if (last[ChatAdapter.KEY_IMAGE_CONFIRMATION] == true || last[ChatAdapter.KEY_IMAGE_PROGRESS] == true) return
        pendingRetryVariants = null

        org.teslasoft.assistant.ui.chat.RegenerationRecovery.foldInto(last, history, pendingRetryMessageId)
        adapter?.notifyItemChanged(messages.size - 1)
        finishPendingRegeneration()
    }
    /**
     * A Retry that ends without a reply of its own (stopped before it began,
     * blocked before it was sent, or a tool-only turn with no text) puts the
     * removed reply back with every earlier version, instead of leaving the
     * turn with no reply. A reply that does exist is folded in as usual.
     */
    internal fun settlePendingRegeneration() {
        // A message deletion settled the regeneration of a reply it retired.
        if (turnFence.isStale()) return
        if (pendingRetryVariants == null) return
        val last = messages.lastOrNull()
        // An image card still on screen means the turn has not finished.
        if (last?.get(ChatAdapter.KEY_IMAGE_CONFIRMATION) == true ||
            last?.get(ChatAdapter.KEY_IMAGE_PROGRESS) == true
        ) return
        if (last?.get("isBot") == true) {
            mergePendingRetryVariants()
            saveSettings()
            return
        }
        pendingRetryVariants = null
        val original = pendingRetryOriginal?.original
        if (original != null && last != null &&
            org.teslasoft.assistant.preferences.MessageIdentity.idOf(last) == pendingRetryOriginal?.precedingMessageId
        ) {
            putRestoredReply(original)
        }
        finishPendingRegeneration()
    }
    internal fun putRestoredReply(original: HashMap<String, Any>) {
        messages.add(original)
        adapter?.notifyItemInserted(messages.size - 1)
        syncChatProjection()
        saveSettings()
    }
    internal fun finishPendingRegeneration() {
        pendingRetryMessageId = null
        pendingRetryOriginal = null
        pendingRegenerationAwaitsImageJob = false
        val recompactBoundary = pendingRecompactBoundary
        pendingRecompactBoundary = null
        // A deletion withdraws recovery now. A lifecycle-scoped deferred clear
        // can be cancelled by Back, leaving a journal that restores the reply
        // the user just deleted when the chat is reopened.
        if (holdSavesForDeletion) preferences?.clearPendingRegeneration()
        lifecycleScope.launch {
            // Terminal callers persist the new canonical reply before we read it.
            kotlinx.coroutines.yield()
            // A Retry started meanwhile has saved its own reply; keep it.
            if (pendingRetryVariants == null) preferences?.clearPendingRegeneration()
            recompactBoundary?.let { askToRecompactAfterDelete(it, sourceChanged = true) }
            summarizerCycle()
        }
    }
    /** Mark the last assistant reply as completed normally. The caller's
     *  existing completion saveSettings() persists it alongside the final text. */
    internal suspend fun markLastAssistantDone(failureMessage: String? = null) {
        val replyRun = this.replyRun
        val last = messages.lastOrNull() ?: return
        if (last["isBot"] == true) {
            if (failureMessage != null) {
                last[MessageCompletionState.KEY_STATE] = MessageCompletionState.FAILED
                last[MessageCompletionState.KEY_STATE_DETAIL] = "document_error"
                last[MessageCompletionState.KEY_ERROR_TEXT] = failureMessage
            } else {
                last[MessageCompletionState.KEY_STATE] = MessageCompletionState.DONE
                last.remove(MessageCompletionState.KEY_STATE_DETAIL)
                last.remove(MessageCompletionState.KEY_ERROR_TEXT)
            }
            val visibleText = last["message"]?.toString().orEmpty()
            if (visibleText.isNotBlank() && !visibleText.trim().startsWith("~file:")) {
                val estimate = try {
                    withContext(Dispatchers.Default) {
                        Tokenizer.of(Encoding.CL100K_BASE).encode(visibleText).size
                    }
                } catch (_: Exception) {
                    null
                }
                estimate?.let {
                    last[ChatAdapter.KEY_MESSAGE_TOKEN_ESTIMATE] = it.toString()
                }
            }
            // Once taken, the completed request's usage is recorded even if a
            // message deletion cancels this reply while its price loads.
            replyRun.recordTakenUsageSafely(last) { listOfNotNull(replyRun.completePendingUsageRecord()) }
            if (replyRun.handedOff) throw CancellationException("Reply continued without this screen")
            // A regeneration folds this finished reply into the turn's version
            // list. Runs after the metadata above so the new version captures
            // the final model, tokens, and state.
            mergePendingRetryVariants()
            // This chat just produced a successful reply, so its complete
            // model-and-companion snapshot may qualify for the next new chat.
            if (failureMessage == null) recordLastSuccessfulConfig()
            refreshCompanionAvatar()
        }
    }
    /** Preserve the cost of a completed tool-selection request whose assistant
     * bubble is intentionally removed because it contains no user-visible text.
     * Store it immediately on the initiating user message; summaries read
     * durable records on either role, while legacy estimation remains
     * assistant-only. */
    internal suspend fun carryPendingUsageFromEmptyAssistant() {
        val replyRun = this.replyRun
        val carrier = messages.dropLast(1).lastOrNull { it["isBot"] != true }
        if (carrier == null) {
            // As before: with no carrier the pending record is taken and not kept.
            replyRun.completePendingUsageRecord()
            if (replyRun.handedOff) throw CancellationException("Reply continued without this screen")
            return
        }
        replyRun.recordTakenUsageSafely(carrier, mirrorCompactMetadata = false) {
            listOfNotNull(replyRun.completePendingUsageRecord())
        }
        if (replyRun.handedOff) throw CancellationException("Reply continued without this screen")
    }
    /** Runs one attachment-processing request and attributes it to its owner. */
    internal suspend fun <T> withAttachmentUsage(
        requestModel: String,
        includeId: String,
        function: UsageFunction,
        nativePdfs: List<NativePdfPayload> = emptyList(),
        block: suspend () -> T
    ): T = withAuxiliaryTextUsage(
        requestModel = requestModel,
        category = UsageCategory.SUMMARIZING,
        messageId = includeOwnerMessageId(includeId),
        function = function,
        nativePdfs = nativePdfs,
        block = block
    )
    /**
     * Runs one non-reply text request and logs its provider usage. A failed
     * request is recorded only when the provider still reported usage.
     */
    internal suspend fun <T> withAuxiliaryTextUsage(
        requestModel: String,
        category: UsageCategory,
        messageId: String?,
        function: UsageFunction? = null,
        nativePdfs: List<NativePdfPayload> = emptyList(),
        block: suspend () -> T
    ): T {
        val endpoint = apiEndpointObject
        val attempt = ProviderUsageAttempt(
            requestedModel = requestModel,
            fallbackProvider = fallbackServingProvider(),
            apiEndpoint = endpoint?.host.orEmpty()
        )
        val pricing = lifecycleScope.async(Dispatchers.IO) {
            TokenPricingCatalogClient.load(endpoint, requestModel)
        }
        val context = GenerationRequestContext(attempt, null, pricing, nativePdfs, auxiliaryUsage = true)
        var succeeded = false
        try {
            val result = kotlinx.coroutines.withContext(
                generationRequestContext.asContextElement(context)
            ) { block() }
            succeeded = true
            return result
        } finally {
            withContext(kotlinx.coroutines.NonCancellable) {
                val record = auxiliaryUsageRecord(attempt, pricing, succeeded)
                if (record != null) {
                    appendUsageLog(category, messageId, listOf(record), function)
                }
            }
        }
    }
    internal suspend fun auxiliaryUsageRecord(
        attempt: ProviderUsageAttempt,
        pricingDeferred: Deferred<TokenPricingCatalog>,
        succeeded: Boolean
    ): TurnUsageRecord? = org.teslasoft.assistant.usage.AuxiliaryUsage.record(
        attempt, pricingDeferred, succeeded
    ) { reportedModel -> TokenPricingCatalogClient.load(apiEndpointObject, reportedModel) }
    /** The permanent id of the message an attachment was sent with, if sent. */
    internal fun includeOwnerMessageId(includeId: String): String? =
        messages.firstOrNull { message -> includesOf(message).any { it.id == includeId } }
            ?.let { org.teslasoft.assistant.preferences.MessageIdentity.idOf(it) }
            ?.ifBlank { null }
    internal suspend fun appendUsageLog(
        category: UsageCategory,
        messageId: String?,
        records: List<TurnUsageRecord>,
        function: UsageFunction? = null
    ) =
        replyRun.appendUsageLog(category = category, messageId = messageId, records = records, function = function)
    internal fun recordRecentChatModel(modelId: String) {
        val endpoint = apiEndpointObject ?: return
        val chatPreferences = preferences ?: return
        val settings = favoriteForActiveEndpoint(modelId)
            ?: FavoriteModelObject(modelId, endpoint.id)
        val reasoning = resolveReasoningForModel(modelId)
        settings.reasoningEffort = reasoning.effort.serialized
        settings.showReasoning = reasoning.showReasoning
        settings.streaming = chatPreferences.getStreaming()
        settings.temperature = chatPreferences.getTemperature()
        settings.topP = chatPreferences.getTopP()
        settings.frequencyPenalty = chatPreferences.getFrequencyPenalty()
        settings.presencePenalty = chatPreferences.getPresencePenalty()
        runCatching { RecentModelsPreferences(this).record(settings) }
        if (settings.routingType == FavoriteModelObject.ROUTING_ONLY) {
            RecentOnlyProvidersStore.get(this).record(endpoint.id, modelId, settings.selectedProvider)
        }
    }
    internal fun recordLastSuccessfulConfig() = replyRun.recordLastSuccessfulConfig()
    /** Content of a message as the MODEL should see it, which is not always
     *  what the user sees.
     *
     *  An unfinished assistant reply gets an internal note appended so the
     *  model cannot mistake it for an intentionally completed reply. A user
     *  message carrying attachments gets those attachments rendered into it,
     *  in whatever form they are in right now — full text, a condensed
     *  version, or a tiny bookmark once removed. Neither is ever shown in
     *  the chat; this shapes the model projection only. */
    internal fun modelFacingContent(message: HashMap<String, Any>): String {
        val content = conversationTextWithoutIncludePayloads(message)
        if (message["isBot"] == true) return content
        return IncludeMessageProjection.userContent(
            typedText = content,
            includesJson = message[INCLUDES_KEY]?.toString()
        )
    }
    /** Canonical conversation text before either Include projection is added. */
    internal fun conversationTextWithoutIncludePayloads(
        message: HashMap<String, Any>
    ): String = org.teslasoft.assistant.ui.chat.ModelFacingMessageText.conversationText(this, message)
    /**
     * Resolves every text/image/PDF payload immediately from one canonical
     * snapshot. The returned ChatMessages own their encoded bytes, so later
     * Include edits can only affect a later request.
     *
     * Each attachment is placed inside the user message it was sent with,
     * after the user's words and introduced by its label (owner ruling,
     * Oct 6 2026). Attachments whose message was folded into the summary
     * travel together in [FrozenConversationProjection.foldedIncludes].
     */
    internal suspend fun freezeConversationProjection(
        canonical: List<CanonicalConversationMessage>,
        summarizerState: FrozenSummarizerState,
        selectedModel: String,
        snapshotPdfs: Boolean = false
    ): FrozenConversationProjection = withContext(Dispatchers.IO) {
        val projected = SummarizerSafeIncludeProjectionBuilder.build(
            messages = canonical,
            foldedCount = summarizerState.foldedCount
        )
        val cid = chatId
        val nativePdfs = ArrayList<NativePdfPayload>()
        val endpoint = apiEndpointObject
        val anyLivePdf = projected.foldedIncludes.any { it.include.hasLivePdfBytes() } ||
            projected.conversation.any { message -> message.inlineIncludes.any { it.hasLivePdfBytes() } }
        val resolvedPdf = if (!snapshotPdfs && endpoint != null && anyLivePdf) resolvePdfCapability(selectedModel) else null

        if (!snapshotPdfs) preparePdfConversions(
            buildList {
                projected.foldedIncludes.forEach { add(it.include) }
                projected.conversation.forEach { addAll(it.inlineIncludes) }
            },
            resolvedPdf
        )
        currentCoroutineContext().ensureActive()
        val folded = projected.foldedIncludes.map { unit ->
            buildUserMessage(
                IncludeRenderer.segmentsFor("", listOf(unit.include)),
                cid, resolvedPdf, nativePdfs, snapshotPdfs
            )
        }
        val conversation = projected.conversation.map { message ->
            if (message.isBot) {
                ChatMessage(role = ChatRole.Assistant, content = message.text)
            } else {
                buildUserMessage(
                    IncludeRenderer.segmentsFor(message.text, message.inlineIncludes),
                    cid, resolvedPdf, nativePdfs, snapshotPdfs
                )
            }
        }
        // Memory recall reads recent turns as words plus attachment markers,
        // never attachment contents.
        // Only the contiguous recent turns from this companion can guide
        // memory search. The new user turn is not stamped until completion.
        val viewer = org.teslasoft.assistant.conversation.recall.RecallCompanion(preferences?.getPersonaId().orEmpty())
        val lorePriorTurns = org.teslasoft.assistant.preferences.lorebook.LoreBookTurnWindow.priorTurns(canonical) {
            viewer.allows(it)
        }
        val history = projected.conversation
        val recent = history.dropLast(1).takeLastWhile { viewer.allows(it.memoryScope) }
        val memoryContext = (recent + history.takeLast(1)).map { message ->
            if (message.isBot) {
                ChatMessage(role = ChatRole.Assistant, content = message.text)
            } else {
                ChatMessage(
                    role = ChatRole.User,
                    content = StableAttachmentReference.renderUserMessage(
                        message.text, message.inlineIncludes
                    )
                )
            }
        }
        FrozenConversationProjection(
            foldedIncludes = folded.toList(),
            conversation = conversation.toList(),
            memoryContext = memoryContext.toList(),
            summaryInjection = summarizerState.summaryInjection,
            hasFullImages = canonical.any { message ->
                message.includes.any { it.hasLiveImageBytes() }
            },
            nativePdfs = nativePdfs.toList(),
            fullMessageIds = canonical.drop(summarizerState.foldedCount).filter { it.text.isNotBlank() || it.includes.isNotEmpty() }.map { it.messageId }.filter { it.isNotBlank() }.toSet(),
            currentMessageId = canonical.lastOrNull()?.messageId?.takeIf { it.isNotBlank() },
            lorePriorTurns = lorePriorTurns
        )
    }
    /**
     * Builds one user message from its ordered segments. Adjacent text is
     * joined; each image part and each native PDF slot stays at its own
     * position, right after its label. A native PDF is represented here by
     * its stable marker as a separate text part, which the provider boundary
     * replaces with the file itself ([PdfRequestSerializer.augmentOpenAiChatBody]).
     */
    internal suspend fun buildUserMessage(
        segments: List<RenderedSegment>,
        cid: String,
        resolvedPdf: ResolvedPdfCapabilityCheck?,
        nativePdfs: MutableList<NativePdfPayload>,
        snapshotPdfs: Boolean = false
    ): ChatMessage {
        val parts = ArrayList<ContentPart>()
        val pendingText = StringBuilder()
        fun appendText(text: String) {
            if (text.isEmpty()) return
            if (pendingText.isNotEmpty()) pendingText.append("\n\n")
            pendingText.append(text)
        }
        fun flushText() {
            if (pendingText.isNotBlank()) parts.add(TextPart(pendingText.toString()))
            pendingText.setLength(0)
        }
        for (segment in segments) {
            when (segment) {
                is RenderedSegment.Text -> appendText(segment.text)
                is RenderedSegment.Image -> {
                    flushText()
                    parts.add(ImagePart(encodeOutboundImage(segment.part, cid)))
                }
                is RenderedSegment.Pdf -> {
                    val include = segment.include
                    try {
                        val file = PdfAttachmentStore.pdfFile(this@ChatSession, cid, include)
                            ?.takeIf { it.isFile } ?: error("PDF ${include.fileName} is unavailable")
                        val provider = resolvedPdf?.routing?.provider
                        val useNative = PdfDeliveryPolicy.useNative(
                            provider,
                            resolvedPdf?.capability ?: PdfCapability.UNKNOWN,
                            file.length(), include.pdfPageCount
                        )
                        if (useNative || snapshotPdfs) {
                            nativePdfs += if (snapshotPdfs) NativePdfPayload(include.id, include.fileName, "", file.length(), include.pdfPageCount)
                                else nativePdfPayload(include, file, provider, cid)
                            flushText()
                            parts.add(TextPart(StableAttachmentReference.serialize(include)))
                        } else {
                            val fallback = PdfFallbackExtractor.extract(this@ChatSession, cid, include)
                            appendText(IncludeRenderer.renderLocalPdf(include, fallback.text))
                        }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        throw PdfPreparationException(include.fileName, e)
                    }
                }
            }
        }
        flushText()
        return when {
            parts.isEmpty() -> ChatMessage(role = ChatRole.User, content = "")
            parts.size == 1 && parts[0] is TextPart ->
                ChatMessage(role = ChatRole.User, content = (parts[0] as TextPart).text)
            else -> ChatMessage(role = ChatRole.User, content = parts)
        }
    }
    /** The original PDF for a native route: inline bytes, or xAI's uploaded copy. */
    internal suspend fun nativePdfPayload(
        include: ChatInclude,
        file: java.io.File,
        provider: PdfCapabilityProvider?,
        cid: String
    ): NativePdfPayload = if (PdfDeliveryPolicy.usesUploadedFile(provider)) {
        val endpoint = apiEndpointObject ?: error("No selected AI endpoint")
        NativePdfPayload(
            include.id,
            include.fileName,
            base64Data = "",
            originalByteSize = file.length(),
            pageCount = include.pdfPageCount,
            fileId = XaiPdfFiles.fileIdFor(this, cid, endpoint, include, file)
        )
    } else {
        NativePdfPayload(
            include.id,
            include.fileName,
            Base64.encodeToString(file.readBytes(), Base64.NO_WRAP),
            originalByteSize = file.length(),
            pageCount = include.pdfPageCount
        )
    }
    internal fun encodeOutboundImage(ref: RenderedImagePart, cid: String): String {
        val include = ChatInclude(
            id = ref.includeId,
            fileName = ref.fileName,
            kind = if (ref.imageMimeType == "image/png") IncludeKind.PNG else IncludeKind.JPEG,
            form = IncludeForm.FULL,
            fullText = "",
            imageFileHash = ref.imageFileHash,
            imageMimeType = ref.imageMimeType
        )
        val file = ImageImporter.imageFile(this, cid, include)
            ?: throw IllegalStateException(
                "Include ${ref.includeId} is visible but has no outbound image file"
            )
        if (!file.exists()) {
            throw IllegalStateException(
                "Include ${ref.includeId} is visible but its outbound image file is missing"
            )
        }
        val bytes = try {
            file.readBytes()
        } catch (error: Exception) {
            throw IllegalStateException(
                "Include ${ref.includeId} is visible but its outbound image file is unreadable",
                error
            )
        }
        val encoded = Base64.encodeToString(bytes, Base64.NO_WRAP)
        return "data:${ref.imageMimeType};base64,$encoded"
    }
    /** The attachments the next request sends: those of every message, or
     *  only the current message's while Experimental Mode is on. */
    internal fun requestMessageIncludes(): List<String?> =
        ExperimentalMode.requestEntries(
            chatMessages.indices.toList(),
            experimentalModeOn()
        ) { chatMessages[it].role == ChatRole.User }
            .map { chatMessageIncludes.getOrNull(it) }
    internal fun conversationHasFullImages(
        includesList: List<String?>
    ): Boolean = includesList.any { json ->
        json != null && ChatInclude.listFromJson(json).any { it.hasLiveImageBytes() }
    }
    internal suspend fun generateResponse(
        request: String,
        shouldPronounce: Boolean,
        preparedTurn: PreparedRegularTurn? = null,
        resumedToolTurn: ResumedToolTurn? = null
    ) {
        // Typed, voice and activation-prompt replies each run in their own
        // scope; a message deletion stops whichever one is generating.
        val owningJob = checkNotNull(currentCoroutineContext()[kotlinx.coroutines.Job])
        replyJob = owningJob
        showHandsFreePhase(org.teslasoft.assistant.conversation.voice.HandsFreePhase.GENERATING)
        try {
            generateResponseUnsettled(request, shouldPronounce, preparedTurn, resumedToolTurn)
        } catch (e: CancellationException) {
            // Preflight can suspend before the request's terminal handler exists.
            if (userRequestedStop) {
                showTerminalFailure(
                    MessageCompletionState.STOPPED, MessageCompletionState.DETAIL_USER_STOP,
                    null, logAsError = false, errorTag = "", errorSummary = ""
                )
            }
            throw e
        } finally {
            // Every way a regeneration can end passes here; one that produced
            // no reply puts the removed reply back. A handed-off reply is still
            // being received: its regeneration stays saved for the next opening.
            try {
                if (currentReplyRun?.handedOff != true) {
                    settlePendingRegeneration()
                    showPendingContextHelperFailure()
                }
            } finally {
                val next = autoTitleSendGate.finish(owningJob)
                if (next != null && !owningJob.isCancelled && !turnFence.isStale() &&
                    currentReplyRun?.handedOff != true) {
                    val current = turnFence.deliveryGuard()
                    lifecycleScope.launch(Dispatchers.Main) {
                        if (current() && replyJob === owningJob && !owningJob.isCancelled) next()
                    }
                }
            }
        }
    }

    internal suspend fun generateResponseUnsettled(
        request: String,
        shouldPronounce: Boolean,
        preparedTurn: PreparedRegularTurn?,
        resumedToolTurn: ResumedToolTurn? = null
    ) {
        // The single generation funnel is also the single guard point: no
        // generation into a chat whose stored history is locked or
        // preserved-corrupt (Round 4) — typed, voice and retry paths all
        // flow through here, and a reply that can't be saved must not be
        // produced over the blocking "Chat unavailable" state.
        if (chatStorageUnavailable || closed || deletingChat) return

        // A fresh generation: any user-stop flag left from a previous turn is
        // cleared, so only a Stop during THIS generation counts as a user stop.
        userRequestedStop = false

        // This reply's own bookkeeping and provider requests.
        val run = newReplyRun()
        currentReplyRun = run
        replyReadbackEnded = false
        currentToolTurn = null
        imageApprovalParked = false

        // Silent retry point: any completed image still missing its summary
        // gets one before this turn's history is projected to the model. A
        // resumed image approval sends nothing before the user answers.
        if (resumedToolTurn == null) ensureImageSummaries()

        // Mint the turn id every streamed request in this visible turn (primary
        // plus any tool continuation) shares in the Response Lifecycle Log.
        beginLifecycleTurn()

        if (preparedTurn == null && resumedToolTurn == null && !awaitVisionCapabilityCheck()) {
            restoreUIState()
            return
        }

        // Capture the user's message here, the single point every input method flows
        // through (typing, voice recognition, and Whisper transcription), so the
        // lorebook matches triggers regardless of how the message was entered.
        if (resumedToolTurn == null) lastUserMessageForLore = request

        // Keep the app at foreground importance for the whole generation so the
        // stream survives the screen turning off or the user switching apps
        // (otherwise the OS freezes the process / lets Wi-Fi power-save drop the
        // socket, and the request dies with "Software caused connection abort").
        val generationKeepAliveStarted = GenerationForegroundService.begin(this, chatId, chatName, owner = owner)

        // Known from here (and forgotten in the finally below), so a screen
        // opening this chat meanwhile leaves the reply's row alone.
        org.teslasoft.assistant.conversation.reply.ReplyRunRegistry.register(chatId, run)

        // From here the cancellation handler below writes this reply's
        // terminal state; a message deletion that comes first writes it instead.
        replyTerminalPending = true
        try {
            var response = ""

            if (resumedToolTurn != null) {
                // An image request saved while waiting for approval continues
                // from its saved tool calls; nothing new is sent before Create.
                resumeToolTurn(resumedToolTurn)
            } else if (model.contains(":ft") || model.contains("ft:")) {
                val manualIds = MemoryAttachmentController.fromMessage(
                    messages.lastOrNull { it["isBot"] != true && !MessageVisibility.isHidden(it) }
                )
                val manualAttachment = if (manualIds.isEmpty()) null else withContext(Dispatchers.IO) {
                    val store = MemoryStore.getInstance(this@ChatSession)
                    val viewerPersona = preferences?.getPersonaId().orEmpty()
                    org.teslasoft.assistant.preferences.memory.enforcer.ManualMemoryPriority.render(manualIds) {
                        store.memoryForAttachment(it, viewerPersona)
                    }
                }
                putMessage("", true)
                manualAttachment?.let {
                    attachActiveMemoryAttribution(ActiveMemoryAttribution.fromFinalSelection(it.memoryIds, emptyList()))
                }
                markLastAssistantStreaming()
                val turnMaxTokens = activeEndpointMaxTokens()
                startLifecycle(ResponseLifecycle.PHASE_PRIMARY, turnMaxTokens)
                val completionRequest = if (preferences?.getLogitBiasesConfigId() == null || preferences?.getLogitBiasesConfigId() == "null" || preferences?.getLogitBiasesConfigId() == "") {
                    CompletionRequest(
                        model = ModelId(model),
                        maxTokens = turnMaxTokens,
                        temperature = if (model.contains("gpt-5") || model.contains("o1") || model.contains("o3")) 1.0 else if (preferences!!.getTemperature().toDouble() == 0.7) null else preferences!!.getTemperature().toDouble(),
                        topP = if (preferences!!.getTopP().toDouble() == 1.0) null else preferences!!.getTopP().toDouble(),
                        frequencyPenalty = if (preferences!!.getFrequencyPenalty().toDouble() == 0.0) null else preferences!!.getFrequencyPenalty().toDouble(),
                        presencePenalty = if (preferences!!.getPresencePenalty().toDouble() == 0.0) null else preferences!!.getPresencePenalty().toDouble(),
                        prompt = manualAttachment?.let { "${it.prompt}\n\n$request" } ?: request,
                        logitBias = if (model.contains("gpt-5") || model.contains("o1") || model.contains("o3")) null else logitBiasPreferences?.getLogitBiasesMap(),
                        echo = false
                    )
                } else {
                    CompletionRequest(
                        model = ModelId(model),
                        maxTokens = turnMaxTokens,
                        temperature = if (model.contains("gpt-5") || model.contains("o1") || model.contains("o3")) 1.0 else if (preferences!!.getTemperature().toDouble() == 0.7) null else preferences!!.getTemperature().toDouble(),
                        topP = if (preferences!!.getTopP().toDouble() == 1.0) null else preferences!!.getTopP().toDouble(),
                        frequencyPenalty = if (preferences!!.getFrequencyPenalty().toDouble() == 0.0) null else preferences!!.getFrequencyPenalty().toDouble(),
                        presencePenalty = if (preferences!!.getPresencePenalty().toDouble() == 0.0) null else preferences!!.getPresencePenalty().toDouble(),
                        prompt = manualAttachment?.let { "${it.prompt}\n\n$request" } ?: request,
                        echo = false
                    )
                }

                withGenerationRequestContext {
                    // Each piece is recorded by the reply (ReplyRun.accept) as it arrives.
                    val completions: Flow<TextCompletion> =
                        replyRun.relay(ai!!.completions(completionRequest)) { ReplyPiece.of(it) }

                    // Dispatch begins at collection; a failure past this point is a
                    // real provider/network end, not a pre-dispatch one.
                    startGenerationNetworkDiagnostics()
                    providerRequestDispatched = true
                    recordRecentChatModel(completionRequest.model.id)
                    completions.collect {
                        run {
                            if (!currentCoroutineContext().isActive) throw CancellationException()
                            val received = replyRun.text
                            if (received != response) {
                                response = received
                                messages[messages.size - 1]["message"] = response
                                adapter?.notifyReplyChanged()
                                // Legacy completions checkpoint every observed change, even
                                // inside two seconds. Only supersede a still-queued snapshot.
                                saveStreamingProgress()
                            }
                        }
                    }
                }

                val providerDiagnostics = finalizeLifecycleSuccess()
                // Its lifecycle entry can wait; a deletion meanwhile settled this
                // reply, and its rows now belong to the conversation that remains.
                if (turnFence.isStale()) throw CancellationException("Retired by message deletion")
                applyProviderWarnings(providerDiagnostics)
                messages[messages.size - 1]["message"] = "$response\n"
                markLastAssistantDone()
                adapter?.notifyReplyChanged()

                syncChatProjection(refreshUsage = false)

                saveSettings()

                pronounce(shouldPronounce, response)

                btnMicro?.isEnabled = true
                btnSend?.isEnabled = true
                setGenerationProgressVisible(false)
            } else {
                // The old Function Calling router — a hidden gpt-4o request
                // choosing between its image and web-search functions — is
                // removed entirely (image-generation-rebuild-plan.md §15).
                // Every normal chat goes straight to the regular request;
                // image creation lives in the create_image tool coordinator.
                run {
                    val triedFallbackProviders = HashSet<String>()
                    var initialFailedProvider: String? = null
                    while (true) {
                        try {
                            try {
                                regularGPTResponse(shouldPronounce, preparedTurn)
                            } catch (toolsError: Exception) {
                                // §8: ONLY a clear tools-not-supported rejection of a
                                // tool-bearing request learns the capability and
                                // retries once without tools — the user's message is
                                // neither lost nor duplicated. Anything else (or a
                                // failing retry) falls through to the normal error
                                // funnel below.
                                if (toolsError !is CancellationException &&
                                    lastRegularRequestCarriedImageTools && !run.documentExchangeStarted &&
                                    ToolSupportClassifier.isToolsNotSupportedError(toolsError.message)
                                ) {
                                    // The first attempt was a real visible streamed
                                    // request that the provider rejected for carrying
                                    // tools. Close its lifecycle record before the
                                    // without-tools retry opens a fresh primary record.
                                    finalizeLifecycleTerminal(
                                        ResponseLifecycle.Outcome.INCOMPLETE, "missing", true,
                                        ResponseLifecycle.Termination.PROVIDER_ERROR, toolsError.message
                                    )
                                    val previousState = learnToolsUnsupportedAndNotify()
                                    var retrySucceeded = false
                                    try {
                                        regularGPTResponse(
                                            shouldPronounce,
                                            preparedTurn,
                                            suppressImageTools = true
                                        )
                                        retrySucceeded = true
                                    } finally {
                                        recordToolCapabilityChangeEntry(
                                            previousState, toolsError.message, retrySucceeded
                                        )
                                    }
                                } else {
                                    throw toolsError
                                }
                            }
                            break
                        } catch (providerError: Exception) {
                            val endpoint = apiEndpointObject
                            val chatPrefs = preferences
                            val endpointId = endpoint?.id.orEmpty()
                            val canAutoSwitch = endpoint?.isOpenRouterRouting() == true &&
                                chatPrefs != null &&
                                endpointId.isNotBlank() &&
                                model.isNotBlank() &&
                                run.text.isEmpty() &&
                                !run.documentExchangeStarted &&
                                !turnFence.isStale() &&
                                org.teslasoft.assistant.providers.ChatProviderAutoSwitch.isProviderUnavailableError(providerError)
                            val switchPlan = if (canAutoSwitch) {
                                val fav = FavoriteModelsPreferences.getPreferences(
                                    this@ChatSession,
                                    org.teslasoft.assistant.preferences.ModelPickerScope.CHAT
                                ).getFavorite(model, endpointId)
                                val effective = org.teslasoft.assistant.preferences.ChatModelRouting.effective(
                                    this@ChatSession, chatPrefs, endpointId, model
                                )
                                org.teslasoft.assistant.providers.ChatProviderAutoSwitch.resolveSwitch(
                                    fav, effective, triedFallbackProviders
                                )
                            } else null

                            if (switchPlan != null && chatPrefs != null) {
                                finalizeLifecycleTerminal(
                                    ResponseLifecycle.Outcome.INCOMPLETE, "missing", true,
                                    ResponseLifecycle.Termination.PROVIDER_ERROR, providerError.message
                                )
                                if (initialFailedProvider == null) {
                                    initialFailedProvider = switchPlan.failedProvider
                                }
                                triedFallbackProviders.add(switchPlan.failedProvider.lowercase())
                                triedFallbackProviders.add(switchPlan.nextProvider.lowercase())

                                // Apply strictly as a chat-scoped override so the favorite's primary
                                // provider is never mutated and a new chat resets to the primary.
                                org.teslasoft.assistant.preferences.ChatModelRouting.use(chatPrefs, switchPlan.nextRouting)
                                org.teslasoft.assistant.providers.ChatProviderAutoSwitch.saveNotice(
                                    chatPrefs,
                                    org.teslasoft.assistant.providers.ChatProviderAutoSwitch.FallbackNotice(
                                        failedProvider = initialFailedProvider,
                                        activeProvider = switchPlan.nextProvider,
                                        modelId = model,
                                        endpointId = endpointId
                                    )
                                )
                                val names = org.teslasoft.assistant.providers.RecentOnlyProvidersStore.get(this@ChatSession)
                                val failedLabel = names.displayName(switchPlan.failedProvider)
                                val nextLabel = names.displayName(switchPlan.nextProvider)
                                runOnUiThread {
                                    if (!isFinishing && !isDestroyed) {
                                        Toast.makeText(
                                            this@ChatSession,
                                            getString(R.string.provider_auto_switch_toast, failedLabel, nextLabel),
                                            Toast.LENGTH_LONG
                                        ).show()
                                        screen?.refreshProviderFallbackWarning()
                                    }
                                }
                                // Remove the empty placeholder assistant bubble before retrying.
                                if (run.ownsRow() && messages.isNotEmpty() &&
                                    messages[messages.size - 1]["isBot"] == true &&
                                    messages[messages.size - 1]["message"].toString().isEmpty()
                                ) {
                                    messages.removeAt(messages.size - 1)
                                    adapter?.notifyItemRemoved(messages.size)
                                }
                            } else {
                                throw providerError
                            }
                        }
                    }
                }
            }
        } catch (_: CancellationException) {
            // The stream was cut short. A cancelled coroutine does NOT prove the
            // user stopped it — only an actual Stop / Hang Up / cancel tap does,
            // and that set userRequestedStop. Classify by the real cause so a
            // benign user stop, an app/lifecycle interruption, and a genuinely
            // unknown early end are never conflated (owner ruling, Aug 8 2026).
            // No suspension points below, so this runs even though the coroutine
            // is already cancelled.
            // A message deletion that retired this reply has already settled
            // its row, usage and screen; nothing here may touch them now. A
            // reply handed off when this screen closed ends on its own.
            if (!turnFence.isStale() && !run.handedOff) {
                val destroying = isFinishing || isDestroyed
                val replyStarted = messages.isNotEmpty() &&
                    messages[messages.size - 1]["isBot"] == true
                val plan = org.teslasoft.assistant.ui.chat.CancelledReplyTerminal.plan(
                    userRequestedStop, destroying, replyStarted, providerRequestDispatched,
                    getString(R.string.gen_interrupt_reason_screen_closed)
                )
                finalizeLifecycleTerminal(
                    plan.outcome, "missing", true, plan.termination, plan.lifecycleError,
                    keepCompletedUsage = true
                )
                // Skipped by showTerminalFailure itself if a deletion retired
                // this reply while its usage record was being completed.
                applyCancelledReplyPlan(plan)
                runOnUiThread {
                    restoreUIState()
                }
            }
        } catch (e: Exception) {
            // A handed-off reply records its own failure (ReplyRun).
            if (run.handedOff) return
            if (turnFence.isStale()) return
            // This handler now writes the reply's terminal state; a message
            // deletion during its waits must not write a second one.
            replyTerminalPending = false
            playErrorSignal()
            val failureDiagnostics = captureGenerationFailureDiagnostics()
            stopHandsFreeOnError()
            // Single funnel: classify the failure to a stable code, always write
            // the diagnostic Error Log entry, and show the user the short coded
            // message (no profile/URL/model/trace — those live in the log). See
            // ERROR_CODES.md.
            // The row this failure belongs to, chosen before the usage record
            // is completed (which can wait).
            val failedRowBefore = messages.lastOrNull()
            if (failedRowBefore?.get("isBot") == true && run.text.isNotEmpty() && run.ownsRow()) {
                failedRowBefore["message"] = run.text
            }
            // Classification, the Error Log entry, the Response Lifecycle entry,
            // usage and the Provider Failure Log are the reply's (ReplyRun), so a
            // reply that fails with no screen open records them the same way.
            val failure = replyRun.recordFailure(e) { genError, providerEvidence, writeErrorLog ->
                logGenerationError(genError, e, "message", failureDiagnostics, providerEvidence, writeErrorLog)
            }
            val genError = failure.genError
            val response = failure.text
            val providerEvidence = failure.providerEvidence

            if (genError.isVisionRejection && conversationHasFullImages(requestMessageIncludes())) {
                recordVisionCapability(
                    ImageCapability.UNSUPPORTED,
                    providerEvidence?.actualServingProvider
                )
            }

            // A message deletion retired this reply while its usage was being
            // completed: the conversation and composer now belong to it and to
            // any newer turn. Mark only this reply's own row, if it survived.
            if (turnFence.isStale()) {
                val index = messages.indexOfFirst { it === failedRowBefore }
                if (index >= 0 && failedRowBefore?.get("isBot") == true) {
                    failedRowBefore[MessageCompletionState.KEY_STATE] = MessageCompletionState.FAILED
                    failedRowBefore[MessageCompletionState.KEY_STATE_DETAIL] = genError.code.code
                    failedRowBefore[MessageCompletionState.KEY_ERROR_TEXT] = response
                    adapter?.notifyItemChanged(index)
                    saveSettingsInBackground()
                }
                return
            }

            if (messages.isEmpty() || messages[messages.size - 1]["isBot"] == false) {
                putMessage("", true)
            }

            // The reply failed before finishing. Mark it failed (keeping whatever
            // partial text streamed in) and stash the coded error SEPARATELY from
            // the reply text — the error prose is no longer appended into the
            // message body, so the model's own words are never contaminated. The
            // adapter always renders the error next to the failure marker: a
            // failed reply is never hidden (owner ruling, July 31 2026).
            val failedIndex = messages.size - 1
            if (messages[failedIndex]["isBot"] == true) {
                messages[failedIndex][MessageCompletionState.KEY_STATE] = MessageCompletionState.FAILED
                messages[failedIndex][MessageCompletionState.KEY_STATE_DETAIL] = genError.code.code
                messages[failedIndex][MessageCompletionState.KEY_ERROR_TEXT] = response
                adapter?.notifyReplyChanged()
            }

            saveSettings()

            // The provider gave a definite model-not-found answer — the only
            // honest "model no longer available" signal (owner spec, Aug 8 2026,
            // no pre-send catalog check). Guide the user to pick another in the
            // Summoning Circle; the failure bubble above still records it.
            if (genError.code == GenErrorCode.M2) {
                runOnUiThread { showModelUnavailableDialog() }
            }

            runOnUiThread {
                btnMicro?.isEnabled = true
                btnSend?.isEnabled = true
                setGenerationProgressVisible(false)
            }
        } finally {
            // Reference counted, so a retired reply still releases its own hold
            // (a handed-off reply holds the service itself until it is saved).
            if (generationKeepAliveStarted) GenerationForegroundService.end(this, owner = owner)
            try { generationNetworkMonitor?.close() } catch (_: Throwable) {}
            generationNetworkMonitor = null
            run.screenCompletion.complete(Unit)
            if (!run.handedOff) {
                run.finishWithScreen()
                if (currentReplyRun === run) currentToolTurn = null
                org.teslasoft.assistant.conversation.reply.ReplyRunRegistry.unregister(run.state.chatId, run)
            }
            // A message deletion that retired this reply already did the rest;
            // a handed-off reply records its own turn when it ends.
            if (!turnFence.isStale() && !run.handedOff) {
                replyTerminalPending = false
                // Memory system transcript capture: this finally is the one place
                // every turn (typed or voice, success or failure) passes exactly
                // once with the user's message still in scope — the same
                // single-funnel property the lorebook relies on.
                recordTurnMemoryScope()
                // One terminal refresh for success (including tool follow-ups),
                // cancellation or failure, after save reconciliation and ID assignment.
                calculateCost()
                runOnUiThread {
                    restoreUIState()
                }
            }
        }
    }
    // One soft notification per process when the full memory system degrades
    // mid-conversation (enforcer spec: "user notified once, softly") — the
    // Event/Memory log carries the details, the toast just says it happened.
    // The flag lives on the companion object (memoryDegradedNotified below), so
    // it is genuinely once PER PROCESS: an instance field re-armed on every
    // ChatActivity recreation (e.g. rotation), turning "once, softly" into a
    // repeat toast for the same degraded session.
    /** The API context helper's outcome for a message that is being sent:
     *  a failure that starts a new episode waits to be shown once the reply
     *  ends (ContextHelperErrorDialog). */
    internal fun onContextHelperOutcome(
        failure: org.teslasoft.assistant.preferences.memory.context.HelperFailure?
    ) {
        if (turnFence.isStale()) return
        if (ContextHelperNotice.shouldShow(failure)) pendingContextHelperFailure = failure
    }
    internal fun notifyMemoryDegradedOnce() {
        if (!memoryDegradedNotified.compareAndSet(false, true)) return
        runOnUiThread {
            Toast.makeText(this, getString(R.string.memory_degraded_notice), Toast.LENGTH_SHORT).show()
        }
    }
    /** Short rolling context for the librarian's retrieval query (enforcer
     *  spec: the message plus a summary of the last few turns, so
     *  mid-conversation topics keep retrieving — not just the latest line).
     *  The current user message is already the list's tail, so it's dropped. */
    internal fun recentTurnsContext(
        requestMessages: List<ChatMessage> = chatMessages
    ): String {
        return try {
            requestMessages.dropLast(1)
                .takeLast(org.teslasoft.assistant.preferences.memory.enforcer.Enforcer.RECENT_CONTEXT_TURNS)
                .joinToString("\n") {
                    (it.content ?: "").take(
                        org.teslasoft.assistant.preferences.memory.enforcer.Enforcer.RECENT_CONTEXT_CHARS_PER_TURN
                    )
                }
        } catch (_: Exception) { "" }
    }
    /**
     * Records the scope in effect on this finished turn's messages in the
     * chat itself (ChatTurnMemoryScope), keeps the companion's memory record
     * (M.6), and lets an interrupted memory scan resume now that a reply has
     * finished (Stage 6A). Best-effort: a failure never disturbs the chat.
     */
    internal fun recordTurnMemoryScope() {
        try {
            val scope = org.teslasoft.assistant.ui.chat.ChatTurnMemoryScope.current(preferences)
            if (org.teslasoft.assistant.ui.chat.ChatTurnMemoryScope.stamp(messages, scope)) saveSettings()
            val appContext = applicationContext
            val personaId = scope.companionPersonaId
            memoryWriteQueue.execute {
                org.teslasoft.assistant.ui.chat.ChatTurnMemoryScope.ensureCompanion(appContext, personaId)
                org.teslasoft.assistant.service.MemoryScanAutoResume.onChatReplyFinished(appContext)
            }
        } catch (_: Exception) {
            // Memory is best-effort and must never disturb the conversation.
        }
    }
    /**
     * Write the always-on Error Log entry for a classified generation failure
     * (ERROR_CODES.md). Unlike the chat message, this carries the diagnostic
     * context the chat deliberately omits — profile, Base URL, model, voice flag,
     * HTTP status — plus the exception detail, or the full stack trace for the
     * ambiguous/unknown codes (S2/U0). Written on every error regardless of the
     * "Show chat errors" toggle, which controls only the chat display. Never logs
     * the API key, headers, or prompt text.
     *
     * The entry is written to the "crash" channel, which is the user-facing Error
     * Log. `trigger` is which generation path failed (e.g. "message",
     * "image-generation"); finer values (regenerate/continue) can be threaded
     * through the funnel later. When voice is live a compact snapshot is appended,
     * and the full last-known voice info is left in the Voice Debug Log too (see
     * logVoiceFailureSnapshot) so a clue is there even with per-turn logging off.
     */
    internal fun logGenerationError(
        result: GenErrorResult,
        e: Throwable,
        trigger: String,
        failureSnapshot: org.teslasoft.assistant.util.GenerationFailureSnapshot? = null,
        providerEvidence: ProviderDiagnosticSnapshot? = null,
        writeErrorLog: Boolean = true
    ) {
        val voiceLive = org.teslasoft.assistant.util.resolveFailureVoiceState(
            failureSnapshot,
            isVoiceLive()
        )
        if (writeErrorLog) replyRun.logGenerationError(
            result, e, trigger, failureSnapshot, providerEvidence, voiceLive,
            voiceContext = if (voiceLive) compactVoiceContext() else null
        )
        logVoiceFailureSnapshot(result.code.code, voiceLive)
    }
    /** Start a fresh trace at the exact point this provider request begins collection. */
    internal fun startGenerationNetworkDiagnostics() {
        try { generationNetworkMonitor?.close() } catch (_: Throwable) {}
        generationNetworkMonitor = try {
            org.teslasoft.assistant.util.GenerationNetworkMonitor(this)
        } catch (_: Throwable) {
            null
        }
    }
    /** Freeze failure facts before hands-free/error teardown mutates the evidence. */
    internal fun captureGenerationFailureDiagnostics(): org.teslasoft.assistant.util.GenerationFailureSnapshot {
        val network = generationNetworkMonitor?.snapshot()
            ?: org.teslasoft.assistant.util.GenerationNetworkSnapshot(
                atDispatch = "not observed",
                atFailure = networkState(),
                transitions = emptyList(),
                transitionTrackingAvailable = false
            )
        return org.teslasoft.assistant.util.GenerationFailureSnapshot(
            voiceLive = isVoiceLive(),
            network = network,
            generationKeepAlive = GenerationForegroundService.diagnostics(),
            handsFreeKeepAlive = HandsFreeService.connectionDiagnostics()
        )
    }
    /** Active transport: wifi/cellular/ethernet/other/none/unknown. Best-effort;
     *  any failure (e.g. missing permission) is reported as "unknown". */
    internal fun networkState(): String = org.teslasoft.assistant.util.DeviceStateDiagnostics.network(this)
    /**
     * Builds the provider request once. The returned Aallam request and the
     * provider-neutral measurement payload are made from the same immutable
     * snapshots; callers must send [FrozenRegularRequest.request] directly.
     */
    @OptIn(com.aallam.openai.api.BetaOpenAI::class)
    internal suspend fun buildFrozenRegularRequest(
        conversationProjection: FrozenConversationProjection,
        loreQuery: String,
        selectedModel: String,
        maximumResponseTokens: Int,
        manualMemoryIds: List<String> = emptyList(),
        includeModelRules: Boolean = true
    ): FrozenRegularRequest {
        val recallConfiguration = org.teslasoft.assistant.preferences.memory.MemoryConfiguration.read(this)
        val preSendDeadline = PreSendDeadline.start(isHandsFreeEngaged(), processing = recallConfiguration.processing.preSend)
        var recallContext = RecallContext()
        val msgs = ArrayList<ChatMessage>()

        // Stable base prompt: companion persona first, then the chat's system
        // instructions, exactly as before.
        val systemMessage = preferences!!.getSystemMessage()
        val personaId = preferences!!.getPersonaId()
        val personaPrompt = if (personaId != "") {
            PersonaPreferences.getPersonaPreferences(this).getPersona(personaId).prompt
        } else {
            ""
        }
        val effectiveSystemMessage = listOf(personaPrompt, systemMessage)
            .filter { it.isNotBlank() }
            .joinToString("\n\n")
        if (effectiveSystemMessage.isNotEmpty()) {
            msgs.add(ChatMessage(role = ChatRole.System, content = effectiveSystemMessage))
        }

        // Selected-model rules are a separate prompt layer after the stable
        // companion/system content.
        if (includeModelRules && preferences!!.getChatApplyModelRules() && MemoryStore.isProvisioned(this)) {
            val modelRulesBlock: String? = try {
                withContext(Dispatchers.IO) {
                    val rules = MemoryStore.getInstance(this@ChatSession)
                        .getActiveModelRulesForModel(
                            preferences!!.getApiEndpointId(),
                            selectedModel
                        )
                    if (rules.isEmpty()) null
                    else rules.joinToString(
                        separator = "\n",
                        prefix = getString(R.string.model_rules_injection_header) + "\n"
                    ) { "- " + it.text }
                }
            } catch (e: Exception) {
                org.teslasoft.assistant.preferences.memory.MemoryLog.log(
                    this,
                    "ModelRules",
                    "error",
                    "Model rules unavailable this turn: ${e.message}"
                )
                null
            }
            modelRulesBlock?.let {
                msgs.add(ChatMessage(role = ChatRole.System, content = it))
            }
        }

        val loreBooksEnabled = preferences?.getChatLoreBooksEnabled() == true
        val allLoreMatches = ArrayList<LoreBookMatch>()
        var activeLoreBookCount = -1
        // This is the exact Lorebook list rendered into the frozen request.
        // Attribution below reads this same variable so it cannot drift from
        // the request if retrieval or filtering changes later.
        var injectedLoreMatches: List<LoreBookMatch> = emptyList()
        var commitLoreLog: () -> Unit = {}
        if (loreBooksEnabled) {
            try {
                val loreStore = LoreBookStore.getInstance(this)
                val activeBookIds = LinkedHashSet<String>()
                if (personaId != "") {
                    val loreBookPersona =
                        PersonaPreferences.getPersonaPreferences(this).getPersona(personaId)
                    activeBookIds.addAll(
                        ChatLoreBookSelection.reconcile(
                            preferences!!, loreBookPersona, loreStore
                        ).activeIds
                    )
                } else {
                    activeBookIds.addAll(preferences?.getActiveLoreBookIds() ?: arrayListOf())
                }
                // One batched call across every active book (counterplan Step
                // 1.6), checking the current message plus recent turns (both user
                // messages and AI replies) so triggered entries persist across
                // follow-ups until the topic moves on.
                val loreSettings = preferences!!.getLorebookLimitSettings()
                val loreLimits = LorebookLimits.resolve(
                    loreSettings,
                    preferences?.getChatMemoryEnabled() == true && MemoryStore.isProvisioned(this)
                )
                val priorTurns = if (experimentalModeOn()) emptyList() else conversationProjection.lorePriorTurns
                val loreWindow = org.teslasoft.assistant.preferences.lorebook.LoreBookTurnWindow.messagesNewestFirst(
                    loreQuery, priorTurns, loreLimits.activeTurns
                )
                allLoreMatches.addAll(loreStore.findMatchesForMessages(loreWindow, activeBookIds.toList()))
                activeLoreBookCount = activeBookIds.size
            } catch (e: Exception) {
                org.teslasoft.assistant.preferences.memory.MemoryLog.log(
                    this,
                    "LoreBook",
                    "error",
                    "Lorebook unavailable this turn: ${e.message}"
                )
            }
            // Cross-book dedup (Step 1.6): the same lore content can live in
            // two active books; first occurrence (core book first) wins. Then
            // the lorebook limits every way of sending shares (LorebookLimits).
            val loreSelection = LorebookLimits.select(
                LoreDedup.dedup(allLoreMatches),
                LorebookLimits.resolve(
                    preferences!!.getLorebookLimitSettings(),
                    preferences?.getChatMemoryEnabled() == true && MemoryStore.isProvisioned(this)
                )
            )
            injectedLoreMatches = loreSelection.kept
            val matchedSnapshot = allLoreMatches.toList()
            val activeBooksSnapshot = activeLoreBookCount
            val injectedSnapshot = injectedLoreMatches
            val cutSnapshot = LoreDedup.droppedDuplicates(matchedSnapshot).map { (dup, _) ->
                LoreBookInjectionLog.Cut(dup, "duplicate content")
            } + loreSelection.cut.map { LoreBookInjectionLog.Cut(it.match, it.reason) }
            commitLoreLog = {
                LoreBookInjectionLog.record(
                    userMessage = loreQuery,
                    matched = matchedSnapshot,
                    activeBooks = activeBooksSnapshot,
                    injected = injectedSnapshot,
                    cut = cutSnapshot
                )
            }
        }

        var memoryAssemblyResult:
            org.teslasoft.assistant.preferences.memory.enforcer.Enforcer.AssemblyResult? = null
        var commitContext: () -> Unit = {}
        if (manualMemoryIds.isNotEmpty() ||
            (preferences?.getChatMemoryEnabled() == true && MemoryStore.isProvisioned(this))) {
            memoryAssemblyResult = try {
                withContext(Dispatchers.IO) {
                    org.teslasoft.assistant.preferences.memory.enforcer.Enforcer
                        .getInstance(this@ChatSession)
                        .assembleTurnWithAttribution(
                            org.teslasoft.assistant.preferences.memory.enforcer.Enforcer.TurnInput(
                                chatId = chatId,
                                personaId = personaId,
                                userMessage = loreQuery,
                                recentContext = recentTurnsContext(
                                    conversationProjection.memoryContext
                                ),
                                modelTag = selectedModel,
                                // Lore is frozen as its own request layer
                                // immediately after memory below; the enforcer
                                // only drops memories that repeat it.
                                sentLore = injectedLoreMatches,
                                worldId = preferences?.getChatWorldId(),
                                campaignId = preferences?.getChatCampaignId(),
                                roleplayCharacterId =
                                    preferences?.getChatRoleplayCharacterId(),
                                userPersonaId = preferences?.getChatUserPersonaId(),
                                projectId = preferences?.getChatProjectId(),
                                manualMemoryIds = manualMemoryIds,
                                automaticMemoryEnabled = preferences?.getChatMemoryEnabled() == true,
                                earlierUserMessages = EarlierUserMessages.from(
                                    conversationProjection.memoryContext
                                ),
                                useContextAssistance = !experimentalModeOn(),
                                deferContextCommit = { commitContext = it },
                                conversation = HelperConversation.turnsBefore(
                                    conversationProjection.memoryContext
                                ),
                                handsFree = isHandsFreeEngaged(),
                                onContextHelperOutcome = ::onContextHelperOutcome,
                                onRecallContext = { recallContext = it }
                            )
                        )
                }
            } catch (e: Exception) {
                if (manualMemoryIds.isNotEmpty()) throw e
                if (turnFence.isStale()) throw CancellationException("Retired by message deletion")
                org.teslasoft.assistant.preferences.memory.MemoryLog.log(
                    this,
                    "Enforcer",
                    "error",
                    "Assembly failed, lore-books-only this turn: ${e.message}"
                )
                notifyMemoryDegradedOnce()
                null
            }
        }

        // Summary injection (decision 14): before the retained history, since
        // it stands in for earlier turns that were folded away and belongs in
        // chronological position ahead of them.
        if (conversationProjection.summaryInjection != null) {
            msgs.add(
                ChatMessage(
                    role = ChatRole.System,
                    content = conversationProjection.summaryInjection
                )
            )
        }

        // Attachments whose original message was folded away follow the
        // summary that replaced it, ahead of the retained history.
        msgs.addAll(conversationProjection.foldedIncludes)

        // Conversation history, all active attachments embedded in their user
        // turns, and the current input have already been frozen in this list.
        // Image bytes are loaded from disk and base64-encoded here (IO thread)
        // so they are never held in memory between turns. Resolved as one
        // ordered list, then split so memory/lore land right before only the
        // newest message: the retained history above them stays a stable,
        // cacheable prefix turn to turn instead of trailing content that's
        // regenerated every turn (owner ruling, Aug 15 2026 — memory and lore
        // used to sit ahead of the whole history and broke prefix caching for
        // it on every single turn).
        // Each attachment rides in the message it was sent with (owner ruling,
        // Oct 6 2026), so unchanged attachments stay in the cached prefix every
        // turn. Memory and Lorebook follow, since those are rebuilt every turn.
        val resolvedHistory = conversationProjection.conversation
        msgs.addAll(resolvedHistory.dropLast(1))

        memoryAssemblyResult?.let { assembly ->
            msgs.add(ChatMessage(role = ChatRole.System, content = assembly.prompt))
        }

        if (injectedLoreMatches.isNotEmpty()) {
            val loreText = StringBuilder(getString(R.string.lorebook_injection_header))
            for (match in injectedLoreMatches) {
                loreText.append("\n- ").append(match.entry.content)
            }
            msgs.add(ChatMessage(role = ChatRole.System, content = loreText.toString()))
        }

        resolvedHistory.lastOrNull()?.let { msgs.add(it) }

        val usesRestrictedSampling = selectedModel.contains("gpt-5") ||
            selectedModel.contains("o1") || selectedModel.contains("o3")
        val temperature = if (usesRestrictedSampling) {
            1.0
        } else {
            preferences!!.getTemperature().toDouble().takeUnless { it == 0.7 }
        }
        val topP = preferences!!.getTopP().toDouble().takeUnless { it == 1.0 }
        val frequencyPenalty =
            preferences!!.getFrequencyPenalty().toDouble().takeUnless { it == 0.0 }
        val presencePenalty =
            preferences!!.getPresencePenalty().toDouble().takeUnless { it == 0.0 }
        val seed = preferences!!.getSeed().takeIf { it.isNotEmpty() }?.toIntOrNull()
        val hasNoBiasConfig = preferences?.getLogitBiasesConfigId().isNullOrEmpty() ||
            preferences?.getLogitBiasesConfigId() == "null"
        val logitBias = if (hasNoBiasConfig && !usesRestrictedSampling) {
            logitBiasPreferences?.getLogitBiasesMap()?.toMap()
        } else {
            null
        }

        // §7: the create_image tool rides the SAME regular request when
        // offered — never a separate routing request. Both request builders
        // share this one availability decision, and §8's learned capability
        // withholds the tool only after a clear tools-not-supported error.
        val globalImagePreferences = Preferences.getPreferences(this, "")
        val imageTools = if (
            CreateImageTool.shouldOfferTool(
                globalImagePreferences.getAiCreateImagesEnabled(),
                globalImagePreferences.getImageGeneratorEndpointId(),
                globalImagePreferences.getImageGeneratorModel()
            ) &&
            chatModelMayReceiveImageTool(selectedModel)
        ) {
            listOf(CreateImageTool.definition())
        } else {
            null
        }

        val streamingEnabled = preferences?.getStreaming() ?: true
        val documentTurn = prepareDocumentTurn(selectedModel, globalImagePreferences)
        val regularTools = documentTurn?.append(imageTools, msgs) ?: imageTools
        var request = ChatCompletionRequest(
            model = ModelId(selectedModel),
            maxTokens = maximumResponseTokens,
            temperature = temperature,
            topP = topP,
            frequencyPenalty = frequencyPenalty,
            presencePenalty = presencePenalty,
            seed = seed,
            logitBias = logitBias,
            messages = msgs.toList(),
            tools = regularTools,
            streamOptions = if (streamingEnabled) StreamOptions(includeUsage = true) else null
        )
        // Include the live calendar in the first capacity calculation, before any warning.
        var calendarDelivery = memoryAssemblyResult?.delivery
            ?: org.teslasoft.assistant.preferences.memory.enforcer.SavedMemoryDelivery(chatId = chatId, watchDates = true)
        val calendarUpdate = withContext(Dispatchers.IO) {
            try { calendarDelivery.revalidate(this@ChatSession) }
            catch (e: CancellationException) { throw e }
            catch (_: Exception) { null } // Final dispatch revalidates and fails closed.
        }
        if (calendarUpdate is org.teslasoft.assistant.preferences.memory.enforcer.SavedMemoryDelivery.Revalidation.Updated) {
            request = LiveConversationRecall.withMessages(request, calendarDelivery.applyTo(request.messages, calendarUpdate))
            calendarDelivery = calendarUpdate.delivery
        }
        val payloadMessages = request.messages.map { message ->
            val role = when (message.role) {
                ChatRole.System -> "system"
                ChatRole.User -> "user"
                ChatRole.Assistant -> "assistant"
                ChatRole.Tool -> "tool"
                else -> message.role.toString().lowercase(Locale.ROOT)
            }
            RequestMessageSnapshot.freeze(role, message)
        }
        var payload = FrozenChatPayload(
            model = selectedModel,
            messages = payloadMessages,
            maximumResponseTokens = maximumResponseTokens,
            temperature = temperature,
            topP = topP,
            frequencyPenalty = frequencyPenalty,
            presencePenalty = presencePenalty,
            seed = seed,
            logitBias = logitBias,
            toolDefinitions = regularTools?.let { kotlinx.serialization.json.Json.encodeToString(it) },
            nativeDocuments = conversationProjection.nativePdfs.map { pdf ->
                FrozenNativeDocumentPayload(
                    base64Characters = pdf.base64Data.length.toLong().takeIf { it > 0 } ?: ((pdf.originalByteSize + 2L) / 3L * 4L),
                    // Native providers tokenize extracted text and page imagery,
                    // not the transport base64. Use a conservative estimate
                    // from both page count and uncompressed source size.
                    estimatedDocumentTokens = maxOf(
                        pdf.pageCount.toLong().coerceAtLeast(1L) * 1_500L,
                        (pdf.originalByteSize + 3L) / 4L
                    ).coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
                )
            }
        )
        val recallDelivery = withContext(Dispatchers.IO) {
            LiveConversationRecall.prepare(this@ChatSession, chatId, loreQuery,
                conversationProjection.fullMessageIds, conversationProjection.currentMessageId,
                isHandsFreeEngaged(), experimentalModeOn(), preSendDeadline, recallContext
            ) { text ->
                LiveConversationRecall.fits(request, text,
                    apiEndpointObject?.takeIf { it.contextWindowModelId == selectedModel }?.contextWindowTokens,
                    payload.frozenNativeDocuments)
            }
        }
        if (recallDelivery.prompt != null) {
            request = LiveConversationRecall.withMessages(request, recallDelivery.messages(request.messages))
            payload = LiveConversationRecall.payload(request, payload.frozenNativeDocuments)
        }
        val activeMemoryReferences = calendarDelivery.references + ActiveMemoryAttribution.fromFinalSelection(
            emptyList(),
            injectedLoreMatches.map { it.entry.id }
        ) + recallDelivery.references
        val combinedCommit: () -> Unit = {
            commitLoreLog()
            commitContext()
        }
        return FrozenRegularRequest(
            request, payload, activeMemoryReferences, conversationProjection.nativePdfs, combinedCommit,
            if (effectiveSystemMessage.isNotEmpty()) 1 else 0, recallDelivery, documentTurn,
            calendarDelivery
        )
    }
    // streamOptions (include-usage) is beta-gated in the client library, like
    // the seed read in rebuildRequestWithoutTools; opt in for the primary
    // request builders below.
    @OptIn(com.aallam.openai.api.BetaOpenAI::class)
    internal suspend fun regularGPTResponse(
        shouldPronounce: Boolean,
        preparedTurn: PreparedRegularTurn? = null,
        suppressImageTools: Boolean = false
    ) {
        val preSendDeadline = PreSendDeadline.start(isHandsFreeEngaged(),
            processing = org.teslasoft.assistant.preferences.memory.MemoryConfiguration.read(this).processing.preSend)
        var recallContext = RecallContext()
        var documentTurn = preparedTurn?.documentTurn.takeUnless { suppressImageTools }
        var recallDelivery = preparedTurn?.recallDelivery ?: LiveRecallDelivery()
        var savedMemoryDelivery = preparedTurn?.savedMemoryDelivery
            ?: org.teslasoft.assistant.preferences.memory.enforcer.SavedMemoryDelivery.EMPTY
        var commitTurnSideEffects: () -> Unit = preparedTurn?.commitContext ?: {}
        val streamingEnabled = preferences?.getStreaming() ?: true
        val legacyExperimental = preparedTurn == null && experimentalModeOn()
        val legacyCanonical = if (preparedTurn == null) {
            ExperimentalMode.requestConversation(canonicalConversationSnapshot(), legacyExperimental)
        } else {
            null
        }
        val legacySummarizerState = if (preparedTurn == null) {
            experimentalSummarizerState(legacyExperimental)
        } else {
            null
        }
        legacyCanonical?.let(::protectRequestImagePayloads)

        var response = ""
        putMessage("", true)
        markLastAssistantStreaming()
        var activeMemoryReferences = preparedTurn?.activeMemoryReferences.orEmpty()
        if (activeMemoryReferences.isNotEmpty()) {
            attachActiveMemoryAttribution(activeMemoryReferences)
        }
        // Begin the lifecycle record the moment the visible assistant row
        // exists — BEFORE request construction — so a failure or cancellation
        // during construction still produces a record and is classified as a
        // pre-dispatch (request_not_sent) end, not a provider/network failure.
        // The requested-output value is read the same way the request below is
        // built, so the recorded figure is unchanged.
        val turnMaxTokens = preparedTurn?.request?.maxTokens ?: activeEndpointMaxTokens()
        startLifecycle(
            ResponseLifecycle.PHASE_PRIMARY,
            turnMaxTokens
        )

        val msgs: ArrayList<ChatMessage>
        var chatCompletionRequest: ChatCompletionRequest
        val legacyConversationProjection: FrozenConversationProjection?
        if (preparedTurn != null) {
            // This is the object that was measured before the composer was
            // committed. Do not rebuild any part of it here — the §8
            // tools-rejected retry only strips the tool definition.
            chatCompletionRequest = if (suppressImageTools) {
                rebuildRequestWithoutTools(
                    preparedTurn.request,
                    preparedTurn.documentTurn?.withoutMetadata(preparedTurn.request.messages) ?: preparedTurn.request.messages,
                    streamingEnabled
                )
            } else {
                preparedTurn.request
            }
            msgs = ArrayList(preparedTurn.request.messages)
            legacyConversationProjection = null
        } else {
            msgs = arrayListOf()
            legacyConversationProjection = try {
                freezeConversationProjection(
                    legacyCanonical.orEmpty(),
                    legacySummarizerState ?: FrozenSummarizerState(false, 0, null),
                    model
                )
            } finally {
                releaseRequestImagePayloads()
            }

        // Merge the selected persona prompt (first) with the always-on system message
        // into a single, stable System message. Keeping it identical and first on every
        // request is what lets providers' automatic prefix caching kick in.
        val systemMessage = preferences!!.getSystemMessage()
        val personaId = preferences!!.getPersonaId()
        val personaPrompt = if (personaId != "") {
            PersonaPreferences.getPersonaPreferences(this).getPersona(personaId).prompt
        } else {
            ""
        }
        val effectiveSystemMessage = listOf(personaPrompt, systemMessage)
            .filter { it.isNotBlank() }
            .joinToString("\n\n")

        if (effectiveSystemMessage != "") {
            msgs.add(
                ChatMessage(
                    role = ChatRole.System,
                    content = effectiveSystemMessage
                )
            )
        }

        // Model rules (owner_approved_rules §11 Revision 6): every ACTIVE rule
        // whose endpoint/model identity matches this chat renders as
        // its OWN prompt-layer block after the stable prefix and before the
        // memory message (prompt-layer contract, block 2). Rules apply
        // automatically and are ON by default; the per-chat "Apply Model
        // Rules" toggle (which follows the global default) gates them. Never
        // appended to the stable first message — that would mutate the cached
        // prefix — and never placed inside the memory message. Deterministic
        // and byte-stable: matching rules only, fixed store order, same
        // wording every turn; with the toggle off or nothing matching the
        // block is absent entirely (zero bytes of the request change). Matches
        // are never truncated (§11). Independent of the memory-engine tier —
        // model rules are not memory content. Any failure degrades to "no
        // model rules this turn" and never blocks generation.
        if (preferences!!.getChatApplyModelRules() && MemoryStore.isProvisioned(this)) {
            val modelRulesBlock: String? = try {
                withContext(Dispatchers.IO) {
                    val rules = MemoryStore.getInstance(this@ChatSession)
                        .getActiveModelRulesForModel(
                            preferences!!.getApiEndpointId(),
                            model
                        )
                    if (rules.isEmpty()) null
                    else rules.joinToString(
                        separator = "\n",
                        prefix = getString(R.string.model_rules_injection_header) + "\n"
                    ) { "- " + it.text }
                }
            } catch (e: Exception) {
                org.teslasoft.assistant.preferences.memory.MemoryLog.log(
                    this, "ModelRules", "error", "Model rules unavailable this turn: ${e.message}"
                )
                null
            }
            if (modelRulesBlock != null) {
                msgs.add(
                    ChatMessage(
                        role = ChatRole.System,
                        content = modelRulesBlock
                    )
                )
            }
        }

        // QUICK SETTINGS IS AUTHORITATIVE (owner ruling, July 10 2026): the
        // per-chat "Use lore books" and "Use memory" switches decide, each on
        // its own, what this chat injects — any combination works. The global
        // Memory engine picker only supplies the DEFAULTS for chats that never
        // touched their switches (see the tri-state getters in Preferences).
        val loreBooksEnabled = preferences?.getChatLoreBooksEnabled() == true

        // Lorebook (memory system): match the user's latest message against the
        // companion-linked and chat-added lorebooks enabled for this chat, and inject the
        // matched memories as their own System message, placed after the base
        // prompt so prefix caching of the stable prompt holds.
        val allLoreMatches = ArrayList<LoreBookMatch>()
        // -1 = the store threw (unavailable); the debug view distinguishes that
        // from "searched N books and matched nothing" and "had no active books".
        var activeLoreBookCount = -1
        // Cross-book dedup (Step 1.6) applied once here, before either
        // downstream consumer (the enforcer below or the classic fallback
        // further down) ever sees the matches — first occurrence (core book
        // first) wins, so a memory copied into two active books is never
        // counted, budgeted, or injected twice.
        var dedupedLoreMatches: List<LoreBookMatch> = emptyList()
        // The same budget selection the enforcer applies to loreNotes,
        // precomputed here with the shared, pure LoreBookBudget so the debug
        // log can report exactly what reached the prompt regardless of
        // whether the enforcer or the classic fallback below ends up
        // rendering it — both act on the identical deduped input.
        var loreBudget = LoreBookBudget.Selection(emptyList(), emptyList())
        var commitLegacyLoreLog: () -> Unit = {}
        if (loreBooksEnabled) {
            try {
                val loreStore = LoreBookStore.getInstance(this)
                val activeBookIds = LinkedHashSet<String>()
                if (personaId != "") {
                    val loreBookPersona = PersonaPreferences.getPersonaPreferences(this).getPersona(personaId)
                    activeBookIds.addAll(
                        ChatLoreBookSelection.reconcile(
                            preferences!!, loreBookPersona, loreStore
                        ).activeIds
                    )
                } else {
                    activeBookIds.addAll(preferences?.getActiveLoreBookIds() ?: arrayListOf())
                }

                // One batched call across every active book (counterplan Step
                // 1.6), checking the current message plus recent turns (both user
                // messages and AI replies) so triggered entries persist across
                // follow-ups until the topic moves on.
                val loreLimits = LorebookLimits.resolve(
                    preferences!!.getLorebookLimitSettings(),
                    preferences?.getChatMemoryEnabled() == true && MemoryStore.isProvisioned(this)
                )
                val priorTurns = if (legacyExperimental) emptyList() else legacyConversationProjection?.lorePriorTurns.orEmpty()
                val loreWindow = org.teslasoft.assistant.preferences.lorebook.LoreBookTurnWindow.messagesNewestFirst(
                    lastUserMessageForLore, priorTurns, loreLimits.activeTurns
                )
                allLoreMatches.addAll(loreStore.findMatchesForMessages(loreWindow, activeBookIds.toList()))
                activeLoreBookCount = activeBookIds.size
            } catch (e: Exception) {
                // The lorebook is now SQLCipher-backed; if its key/store is ever
                // unreadable the conversation must continue without lore rather
                // than crash mid-generation (never break the companion).
                org.teslasoft.assistant.preferences.memory.MemoryLog.log(this, "LoreBook", "error", "Lorebook unavailable this turn: ${e.message}")
            }
            dedupedLoreMatches = LoreDedup.dedup(allLoreMatches)
            // The same lorebook limits as typed sending (LorebookLimits).
            loreBudget = LorebookLimits.select(
                dedupedLoreMatches,
                LorebookLimits.resolve(
                    preferences!!.getLorebookLimitSettings(),
                    preferences?.getChatMemoryEnabled() == true && MemoryStore.isProvisioned(this)
                )
            )
            // Every dispatched turn is recorded — zero-match and store-unavailable turns
            // included — deferred until dispatch so cancelled sends leave no records.
            val matchedSnapshot = allLoreMatches.toList()
            val activeBooksSnapshot = activeLoreBookCount
            val injectedSnapshot = loreBudget.kept
            val cutSnapshot = LoreDedup.droppedDuplicates(matchedSnapshot).map { (dup, _) ->
                LoreBookInjectionLog.Cut(dup, "duplicate content")
            } + loreBudget.cut.map { LoreBookInjectionLog.Cut(it.match, it.reason) }
            commitLegacyLoreLog = {
                LoreBookInjectionLog.record(
                    userMessage = lastUserMessageForLore,
                    matched = matchedSnapshot,
                    activeBooks = activeBooksSnapshot,
                    injected = injectedSnapshot,
                    cut = cutSnapshot
                )
            }
        }

        // Full memory system (Phase 4 enforcer): assemble the per-turn memory
        // message — retrieved memories and scene — as ONE separate system
        // message after the stable base prompt; the lorebook entries follow as
        // their own message, exactly as on typed sending. Gated on the per-chat
        // "Use memory" switch alone (Quick Settings is God; the engine tier is
        // only its default). Lore books and memory stay independent switches.
        // An explicit attachment failure stops the request rather than silently omitting it.
        val manualMemoryIds = MemoryAttachmentController.fromMessage(
            messages.lastOrNull { it["isBot"] != true && !MessageVisibility.isHidden(it) }
        )
        var memoryAssemblyResult:
            org.teslasoft.assistant.preferences.memory.enforcer.Enforcer.AssemblyResult? = null
        var commitLegacyMemoryContext: () -> Unit = {}
        if (manualMemoryIds.isNotEmpty() ||
            (preferences?.getChatMemoryEnabled() == true && MemoryStore.isProvisioned(this))) {
            memoryAssemblyResult = try {
                withContext(Dispatchers.IO) {
                    org.teslasoft.assistant.preferences.memory.enforcer.Enforcer.getInstance(this@ChatSession)
                        .assembleTurnWithAttribution(
                            org.teslasoft.assistant.preferences.memory.enforcer.Enforcer.TurnInput(
                                chatId = chatId,
                                personaId = personaId,
                                userMessage = lastUserMessageForLore,
                                recentContext = if (legacyExperimental) "" else recentTurnsContext(legacyConversationProjection?.memoryContext.orEmpty()),
                                modelTag = model,
                                // Lore is its own request layer below, as on
                                // typed sending; the enforcer only drops
                                // memories that repeat it.
                                sentLore = loreBudget.kept,
                                worldId = preferences?.getChatWorldId(),
                                campaignId = preferences?.getChatCampaignId(),
                                roleplayCharacterId = preferences?.getChatRoleplayCharacterId(),
                                userPersonaId = preferences?.getChatUserPersonaId(),
                                projectId = preferences?.getChatProjectId(),
                                manualMemoryIds = manualMemoryIds,
                                automaticMemoryEnabled = preferences?.getChatMemoryEnabled() == true,
                                earlierUserMessages = if (legacyExperimental) emptyList() else
                                    EarlierUserMessages.from(legacyConversationProjection?.memoryContext.orEmpty()),
                                useContextAssistance = !legacyExperimental,
                                deferContextCommit = { commitLegacyMemoryContext = it },
                                conversation = if (legacyExperimental) emptyList() else
                                    HelperConversation.turnsBefore(legacyConversationProjection?.memoryContext.orEmpty()),
                                handsFree = isHandsFreeEngaged(),
                                onContextHelperOutcome = ::onContextHelperOutcome,
                                onRecallContext = { recallContext = it }
                            )
                        )
                }
            } catch (e: Exception) {
                if (manualMemoryIds.isNotEmpty()) throw e
                if (turnFence.isStale()) throw CancellationException("Retired by message deletion")
                org.teslasoft.assistant.preferences.memory.MemoryLog.log(
                    this, "Enforcer", "error", "Assembly failed, lore-books-only this turn: ${e.message}"
                )
                notifyMemoryDegradedOnce()
                null
            }
        }
        savedMemoryDelivery = memoryAssemblyResult?.delivery
            ?: org.teslasoft.assistant.preferences.memory.enforcer.SavedMemoryDelivery(chatId = chatId, watchDates = true)
        commitTurnSideEffects = {
            commitLegacyLoreLog()
            commitLegacyMemoryContext()
        }

        // Retry/voice uses the same immutable conversation snapshot as typed
        // Send, with the same layout: summary, attachments of folded messages,
        // then history whose user messages carry their own attachments.
        if (legacyConversationProjection?.summaryInjection != null) {
            msgs.add(
                ChatMessage(
                    role = ChatRole.System,
                    content = legacyConversationProjection.summaryInjection
                )
            )
        }
        legacyConversationProjection?.foldedIncludes?.let(msgs::addAll)

        // Resolved as one ordered list, then split so memory/lore land right
        // before only the newest message: the retained history above them
        // stays a stable, cacheable prefix turn to turn instead of trailing
        // content that's regenerated every turn (owner ruling, Aug 15 2026 —
        // same fix as the frozen path above).
        val legacyResolvedHistory = legacyConversationProjection?.conversation.orEmpty()
        msgs.addAll(legacyResolvedHistory.dropLast(1))

        memoryAssemblyResult?.let { assembly ->
            msgs.add(
                ChatMessage(
                    role = ChatRole.System,
                    content = assembly.prompt
                )
            )
        }
        if (loreBudget.kept.isNotEmpty()) {
            // The lorebook entries selected above with the limits shared by
            // every way of sending (LorebookLimits), rendered as their own
            // message after memory, the same layout as typed sending.
            val loreText = StringBuilder(getString(R.string.lorebook_injection_header))
            for (match in loreBudget.kept) {
                loreText.append("\n- ").append(match.entry.content)
            }
            msgs.add(
                ChatMessage(
                    role = ChatRole.System,
                    content = loreText.toString()
                )
            )
        }

        legacyResolvedHistory.lastOrNull()?.let { msgs.add(it) }

        // §7: the same tool-availability decision as the frozen typed-send
        // builder — neither regular path may silently omit the image tool.
        val globalImagePreferences = Preferences.getPreferences(this, "")
        val legacyPathImageTools = if (
            !suppressImageTools &&
            CreateImageTool.shouldOfferTool(
                globalImagePreferences.getAiCreateImagesEnabled(),
                globalImagePreferences.getImageGeneratorEndpointId(),
                globalImagePreferences.getImageGeneratorModel()
            ) &&
            chatModelMayReceiveImageTool(model)
        ) {
            listOf(CreateImageTool.definition())
        } else {
            null
        }

        if (!suppressImageTools) documentTurn = prepareDocumentTurn(model, globalImagePreferences)
        val legacyTools = documentTurn?.append(legacyPathImageTools, msgs) ?: legacyPathImageTools
        chatCompletionRequest = if (preferences?.getLogitBiasesConfigId() == null || preferences?.getLogitBiasesConfigId() == "null" || preferences?.getLogitBiasesConfigId() == "") {
            ChatCompletionRequest(
                model = ModelId(model),
                maxTokens = turnMaxTokens,
                temperature = if (model.contains("gpt-5") || model.contains("o1") || model.contains("o3")) 1.0 else if (preferences!!.getTemperature().toDouble() == 0.7) null else preferences!!.getTemperature().toDouble(),
                topP = if (preferences!!.getTopP().toDouble() == 1.0) null else preferences!!.getTopP().toDouble(),
                frequencyPenalty = if (preferences!!.getFrequencyPenalty().toDouble() == 0.0) null else preferences!!.getFrequencyPenalty().toDouble(),
                presencePenalty = if (preferences!!.getPresencePenalty().toDouble() == 0.0) null else preferences!!.getPresencePenalty().toDouble(),
                seed = preferences!!.getSeed().takeIf { it.isNotEmpty() }?.toIntOrNull(),
                logitBias = if (model.contains("gpt-5") || model.contains("o1") || model.contains("o3")) null else logitBiasPreferences?.getLogitBiasesMap(),
                messages = msgs,
                tools = legacyTools,
                // Ask supported providers to include token usage in the stream
                // for the Response Lifecycle Log; ignored where unsupported.
                streamOptions = if (streamingEnabled) StreamOptions(includeUsage = true) else null
            )
        } else {
            ChatCompletionRequest(
                model = ModelId(model),
                maxTokens = turnMaxTokens,
                temperature = if (model.contains("gpt-5") || model.contains("o1") || model.contains("o3")) 1.0 else if (preferences!!.getTemperature().toDouble() == 0.7) null else preferences!!.getTemperature().toDouble(),
                topP = if (preferences!!.getTopP().toDouble() == 1.0) null else preferences!!.getTopP().toDouble(),
                frequencyPenalty = if (preferences!!.getFrequencyPenalty().toDouble() == 0.0) null else preferences!!.getFrequencyPenalty().toDouble(),
                presencePenalty = if (preferences!!.getPresencePenalty().toDouble() == 0.0) null else preferences!!.getPresencePenalty().toDouble(),
                seed = preferences!!.getSeed().takeIf { it.isNotEmpty() }?.toIntOrNull(),
                messages = msgs,
                tools = legacyTools,
                // Ask supported providers to include token usage in the stream
                // for the Response Lifecycle Log; ignored where unsupported.
                streamOptions = if (streamingEnabled) StreamOptions(includeUsage = true) else null
            )
        }

        recallDelivery = withContext(Dispatchers.IO) {
            LiveConversationRecall.prepare(this@ChatSession, chatId, lastUserMessageForLore,
                legacyConversationProjection?.fullMessageIds.orEmpty(),
                legacyConversationProjection?.currentMessageId, isHandsFreeEngaged(), legacyExperimental,
                preSendDeadline, recallContext
            ) { text ->
                LiveConversationRecall.fits(chatCompletionRequest, text,
                    apiEndpointObject?.takeIf { it.contextWindowModelId == model }?.contextWindowTokens,
                    LiveConversationRecall.nativeDocuments(legacyConversationProjection?.nativePdfs.orEmpty()))
            }
        }
        if (recallDelivery.prompt != null)
            chatCompletionRequest = LiveConversationRecall.withMessages(chatCompletionRequest, recallDelivery.messages(chatCompletionRequest.messages))
        val lorebookIds = loreBudget.injectedEntryIds
        activeMemoryReferences = memoryAssemblyResult?.snapshots.orEmpty().ifEmpty {
            ActiveMemoryAttribution.fromFinalSelection(memoryAssemblyResult?.memoryIds.orEmpty(), emptyList())
        } + ActiveMemoryAttribution.fromFinalSelection(emptyList(), lorebookIds) + recallDelivery.references
        attachActiveMemoryAttribution(activeMemoryReferences)
        }

        // The title helper reads ordinary conversation, never injected recall,
        // whether the primary request keeps recall or rejects it below.
        val titleMessagesWithoutRecall = recallDelivery.withoutRecall(msgs)
        if (titleMessagesWithoutRecall !== msgs) {
            msgs.clear()
            msgs.addAll(titleMessagesWithoutRecall)
        }
        // Prepared requests may have waited for a capacity or vision decision.
        // Revalidate against the live canonical chat immediately before dispatch.
        if (recallDelivery.prompt != null) {
            val currentMessages = messages.map { HashMap(it) }
            val valid = try {
                withContext(Dispatchers.IO) {
                    LiveConversationRecall.validForSend(this@ChatSession, chatId, recallDelivery, currentMessages)
                }
            } catch (e: CancellationException) { throw e }
              catch (_: Exception) { false }
            if (!valid || experimentalModeOn()) {
                chatCompletionRequest = LiveConversationRecall.withMessages(chatCompletionRequest,
                    recallDelivery.withoutRecall(chatCompletionRequest.messages))
                activeMemoryReferences = activeMemoryReferences.filterNot { it.source == ActiveMemoryReference.SOURCE_CONVERSATION }
                attachActiveMemoryAttribution(activeMemoryReferences)
                recallDelivery = LiveRecallDelivery()
            }
        }
        currentTurnNativePdfs = preparedTurn?.nativePdfs
            ?: legacyConversationProjection?.nativePdfs.orEmpty()
        // Revalidate saved memories against the live store and chat/companion
        // settings before dispatch, covering capacity/vision warning waits.
        if (savedMemoryDelivery.hasContent || savedMemoryDelivery.manualMemoryIds.isNotEmpty()) {
            val revalidation = try {
                withContext(Dispatchers.IO) { savedMemoryDelivery.revalidate(this@ChatSession) }
            } catch (e: CancellationException) { throw e }
              catch (_: Exception) {
                if (savedMemoryDelivery.manualMemoryIds.isNotEmpty()) {
                    org.teslasoft.assistant.preferences.memory.enforcer.SavedMemoryDelivery.Revalidation.InvalidManual(
                        "A selected memory is no longer available."
                    )
                } else {
                    org.teslasoft.assistant.preferences.memory.enforcer.SavedMemoryDelivery.Revalidation.Updated(
                        null, emptyList(),
                        org.teslasoft.assistant.preferences.memory.enforcer.SavedMemoryDelivery.EMPTY
                    )
                }
            }
            when (revalidation) {
                is org.teslasoft.assistant.preferences.memory.enforcer.SavedMemoryDelivery.Revalidation.Unchanged -> Unit
                is org.teslasoft.assistant.preferences.memory.enforcer.SavedMemoryDelivery.Revalidation.Updated -> {
                    chatCompletionRequest = LiveConversationRecall.withMessages(
                        chatCompletionRequest,
                        savedMemoryDelivery.applyTo(chatCompletionRequest.messages, revalidation)
                    )
                    activeMemoryReferences = org.teslasoft.assistant.preferences.memory.enforcer.SavedMemoryDelivery.replaceMemoryReferences(
                        activeMemoryReferences, revalidation.memoryReferences
                    )
                    attachActiveMemoryAttribution(activeMemoryReferences)
                    savedMemoryDelivery = revalidation.delivery
                    val dispatchContextWindow = apiEndpointObject
                        ?.takeIf {
                            it.contextWindowModelId == chatCompletionRequest.model.id &&
                                (preparedTurn == null || preferences?.getApiEndpointId().orEmpty() == preparedTurn.selectedEndpointId)
                        }
                        ?.contextWindowTokens
                    val nativeDocs = LiveConversationRecall.nativeDocuments(currentTurnNativePdfs)
                    if (recallDelivery.prompt != null) {
                        val stripped = LiveConversationRecall.withMessages(
                            chatCompletionRequest, recallDelivery.withoutRecall(chatCompletionRequest.messages)
                        )
                        val recallFits = try {
                            withContext(Dispatchers.IO) {
                                LiveConversationRecall.fits(
                                    stripped, recallDelivery.prompt!!, dispatchContextWindow, nativeDocs
                                )
                            }
                        } catch (e: CancellationException) { throw e }
                          catch (_: Exception) { false }
                        if (!recallFits) {
                            chatCompletionRequest = stripped
                            activeMemoryReferences = activeMemoryReferences.filterNot {
                                it.source == ActiveMemoryReference.SOURCE_CONVERSATION
                            }
                            attachActiveMemoryAttribution(activeMemoryReferences)
                            recallDelivery = LiveRecallDelivery()
                        }
                    }
                    val (canAssemble, approxTokenMeasurement) = withContext(Dispatchers.Default) {
                        val payload = LiveConversationRecall.payload(chatCompletionRequest, nativeDocs)
                        val measurement = RequestCapacity.measure(payload)
                        var fitsHeap = RequestCapacity.canAssemble(measurement, RequestHeapState.current())
                        if (!fitsHeap) {
                            Runtime.getRuntime().gc()
                            fitsHeap = RequestCapacity.canAssemble(measurement, RequestHeapState.current())
                        }
                        fitsHeap to RequestCapacity.approximateInputTokens(payload)
                    }
                    if (!canAssemble) {
                        throw IllegalStateException(getString(R.string.request_prepare_failed_body))
                    }
                    val dispatchDecision = ModelContextCapacity.decide(
                        dispatchContextWindow,
                        approxTokenMeasurement,
                        chatCompletionRequest.maxTokens ?: turnMaxTokens
                    )
                    val approxInput = (approxTokenMeasurement as? org.teslasoft.assistant.util.TokenMeasurement.Approximate)
                        ?.value?.toLong()
                    if (dispatchDecision is ModelContextDecision.Block) {
                        throw IllegalStateException(
                            getString(
                                R.string.request_context_exceeded_body,
                                formatTokenCount(dispatchDecision.requiredAtLeast),
                                formatTokenCount(dispatchDecision.contextWindow)
                            )
                        )
                    }
                    if (dispatchContextWindow != null && approxInput != null && approxInput >= dispatchContextWindow.toLong()) {
                        throw IllegalStateException(
                            getString(
                                R.string.request_context_exceeded_body,
                                formatTokenCount(approxInput.coerceAtMost(Int.MAX_VALUE.toLong()).toInt()),
                                formatTokenCount(dispatchContextWindow)
                            )
                        )
                    }
                }
                is org.teslasoft.assistant.preferences.memory.enforcer.SavedMemoryDelivery.Revalidation.InvalidManual -> {
                    throw IllegalStateException(revalidation.reason)
                }
            }
        }
        if (turnFence.isStale()) throw CancellationException("Retired by message deletion")

        // §8 retry support: remembered so a failure of THIS request can be
        // judged as a tools rejection by the wrapper in generateResponse.
        val authorization = documentTurn
        if (authorization != null && (preferences?.getChatExperimentalMode() != false ||
            !withContext(Dispatchers.IO) { authorization.valid(this@ChatSession, chatId) })) {
            chatCompletionRequest = rebuildRequestWithoutTools(chatCompletionRequest,
                authorization.withoutMetadata(chatCompletionRequest.messages), streamingEnabled)
            documentTurn = null
        }
        replyRun.bindDocuments(documentTurn, chatCompletionRequest, ai, currentTurnNativePdfs)
        lastRegularRequestCarriedImageTools = chatCompletionRequest.tools != null
        replyRun.requestCarriedTools = chatCompletionRequest.tools != null
        replyRun.toolTurnRequest = documentTurn?.let {
            rebuildRequestWithoutTools(chatCompletionRequest, it.withoutMetadata(chatCompletionRequest.messages), streamingEnabled)
        } ?: chatCompletionRequest
        replyRun.toolTurnRecallDelivery = recallDelivery
        replyRun.toolTurnSavedMemoryDelivery = savedMemoryDelivery.takeIf { it.hasContent || it.manualMemoryIds.isNotEmpty() }
        replyRun.toolTurnStreaming = streamingEnabled
        replyRun.toolTurnMemoryReferences = activeMemoryReferences

        // §7.1: tool-call fragments accumulate until the name and JSON
        // arguments are complete. Providers stream them differently — many
        // fragments or one complete chunk. The same assembler also accepts a
        // complete response's tool calls, so the tool flow is identical after
        // either transport path returns.

        scroll(true)
        if (streamingEnabled) {
            generationRequestActive = true
            try {
                withGenerationRequestContext {
                    // Each piece is recorded by the reply (ReplyRun.accept) as it arrives.
                    val completions: Flow<ChatCompletionChunk> =
                        replyRun.relay(ai!!.chatCompletions(chatCompletionRequest)) { ReplyPiece.of(it) }

                    // The provider request begins dispatch here; from this point a
                    // failure is a genuine provider/network/stream end, not a
                    // pre-dispatch one.
                    startGenerationNetworkDiagnostics()
                    providerRequestDispatched = true
                    withContext(Dispatchers.IO) { commitTurnSideEffects() }
                    recallDelivery.commit(chatId, LiveConversationRecall.mode(preferences!!))
                    recordRecentChatModel(chatCompletionRequest.model.id)
                    completions.collect {
                        run {
                            if (!currentCoroutineContext().isActive) throw CancellationException()
                            val received = replyRun.text
                            if (received != response) {
                                response = received
                                messages[messages.size - 1]["message"] = response
                                adapter?.notifyReplyChanged()
                                scroll(false)
                                // Persist mid-stream so a killed process doesn't lose
                                // the partial reply — but NOT on every chunk: a save
                                // re-serializes and re-encrypts the WHOLE history, so it
                                // runs on the ordered save thread, never here. The
                                // completion save below still persists the full reply.
                                saveRegularProgressIfDue(android.os.SystemClock.uptimeMillis())
                            }
                        }
                    }
                }
            } finally {
                if (!turnFence.isStale()) generationRequestActive = false
            }
        } else {
            // Use Aallam's completed-response API directly. This path does not
            // request a streamed body and does not carry stream_options; the
            // full assistant message is only rendered after the call returns.
            startGenerationNetworkDiagnostics()
            providerRequestDispatched = true
            withContext(Dispatchers.IO) { commitTurnSideEffects() }
            recallDelivery.commit(chatId, LiveConversationRecall.mode(preferences!!))
            recordRecentChatModel(chatCompletionRequest.model.id)
            try {
                generationRequestActive = true
                withGenerationRequestContext {
                    val client = ai!!
                    // The reply records the whole response (ReplyRun.accept).
                    replyRun.relayCall({ client.chatCompletion(chatCompletionRequest) }) { ReplyPiece.of(it) }
                }
            } finally {
                if (!turnFence.isStale()) generationRequestActive = false
            }
            response = replyRun.text
            messages[messages.size - 1]["message"] = response
            adapter?.notifyItemChanged(messages.size - 1)
        }

        // The primary stream ended on its own. Finalize its lifecycle record
        // now — before any tool-call continuation opens its own record under
        // the same turn id — so a completed primary and an interrupted
        // continuation stay separate, comparable entries.
        val providerDiagnostics = finalizeLifecycleSuccess()
        // Its lifecycle entry can wait; a deletion meanwhile settled this
        // reply, and its rows now belong to the conversation that remains.
        if (turnFence.isStale()) throw CancellationException("Retired by message deletion")
        applyProviderWarnings(providerDiagnostics)

        // §8: a completed stream of a tool-bearing request proves the
        // endpoint ACCEPTED tools for this model — whether or not the model
        // chose to use them. Refusal to call the tool never marks anything.
        if (chatCompletionRequest.tools != null) {
            recordChatToolCapability(model, ToolCapability.SUPPORTED)
        }

        // §7: an actual tool call is the ONLY thing that triggers a second
        // conversation-model request. Ordinary text responses fall through
        // to the normal completion below with exactly one request made.
        val documentOwner = replyRun
        if (documentOwner.finishDocumentCalls()) {
            if (documentOwner.handedOff || documentOwner.retired || turnFence.isStale()) throw CancellationException()
            response = documentOwner.text
        }
        val assembledToolCalls = replyRun.toolCalls.assembled()
        if (assembledToolCalls.isNotEmpty()) {
            handleAssistantToolCalls(
                assembledToolCalls,
                chatCompletionRequest,
                response,
                shouldPronounce,
                streamingEnabled,
                activeMemoryReferences
            )
            return
        }

        val docError = documentOwner.documentFailureMessage
            ?.takeIf { documentOwner.documentExchangeStarted && response.isBlank() }
        messages[messages.size - 1]["message"] = if (docError != null) "" else "$response\n"
        markLastAssistantDone(docError)

        if (conversationHasFullImages(chatMessageIncludes)) {
            recordVisionCapability(ImageCapability.SUPPORTED)
        }

        adapter?.notifyReplyChanged()

        syncChatProjection(refreshUsage = false)

        pronounce(shouldPronounce, response)

        saveSettings()
        if (documentOwner.documentExchangeStarted) screen?.documentActions?.complete(documentOwner)

        // The next eligible summarizer cycle (decision 15 + errors doc §3):
        // a completed turn may have pushed a full batch past the window, and
        // a failed fold-in retries here — never in a rapid background loop.
        summarizerCycle()

        btnMicro?.isEnabled = true
        btnSend?.isEnabled = true
        setGenerationProgressVisible(false)

        // Put timestamp to chat to sort chats by last message
        ChatPreferences.getChatPreferences().putTimestampToChatById(this, chatId)

        if (autoNameAttempts < AUTO_NAME_MAX_ATTEMPTS && chatName.trim().contains("_autoname_")) {
            val placeholderName = ChatPreferences.getChatPreferences().getChatName(this, chatId)

            if (placeholderName.trim().contains("_autoname_")) {
                val useSummarizerForTitles = preferences?.getUseSummarizerForTitles() == true
                if (useSummarizerForTitles && !org.teslasoft.assistant.util.summarizer.SummarizerController.isConfigured(this)) return
                autoNameAttempts++
                autoTitleSendGate.begin(checkNotNull(replyJob))
                disableTurnControlsUnlessTheyAreStops()
                setGenerationProgressVisible(false)
                // The completed answer is already saved. A visible Send arrow
                // is actionable; only the optional title network request yields.
                btnSend?.isEnabled = true

                // Preserve the normal leading System prefix byte-for-byte so providers
                // can reuse any prompt cache already built for the conversation. The
                // title-only instruction belongs at the boundary immediately before
                // the first conversation turn. Appending it as a User message caused
                // some models to title the naming instruction itself instead.
                val m = ArrayList((preparedTurn?.documentTurn ?: authorization)?.withoutMetadata(msgs) ?: msgs)
                val conversationStart = m.indexOfFirst { it.role != ChatRole.System }
                    .let { if (it >= 0) it else m.size }

                m.add(
                    conversationStart,
                    ChatMessage(
                        role = ChatRole.System,
                        content = org.teslasoft.assistant.util.ChatTitleExtractor.TITLE_INSTRUCTION
                    )
                )

                // Auto-naming used to be hardcoded to "gpt-4o". On any account or
                // custom API endpoint where that exact id isn't served, the request
                // threw and the (silent) catch left every chat stuck on its
                // "_autoname_" placeholder — so titles were never set. Use the chat's
                // own configured model instead, which the endpoint is known to serve.
                val titleModel = model.ifBlank { preferences?.getModel() ?: "gpt-4o" }
                val chatCompletionRequest2 = ChatCompletionRequest(
                    model = ModelId(titleModel),
                    // Ten tokens was too small for a heterogeneous set of models:
                    // some spend part of the completion budget before emitting title
                    // text. The prompt still constrains the visible answer to 2-6 words.
                    maxTokens = 128,
                    messages = m
                )

                // The naming REQUEST and the local rename are separate failure
                // events and must not share a catch: a request error is
                // transient (a later turn retries), while a rename failure
                // means editChat aborted with the chat intact under its old
                // name. One catch-all used to swallow both — including a
                // half-applied settings copy.
                // Thinking text a model writes before the title is looked
                // past; a reply with no usable title counts as a failed
                // attempt, the same as a request error.
                val newChatName: String? = autoTitleSendGate.runRequest {
                    if (useSummarizerForTitles) summarizerChatTitle(m) else try {
                        org.teslasoft.assistant.util.ChatTitleExtractor.extract(
                            withAuxiliaryTextUsage(
                                requestModel = titleModel,
                                category = UsageCategory.SUMMARIZING,
                                messageId = null,
                                function = UsageFunction.SUMMARIZING
                            ) { ai!!.chatCompletion(chatCompletionRequest2) }
                                .choices.firstOrNull()?.message?.content
                        )
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        logAuxiliaryProviderFailure(e, titleModel, getString(R.string.provider_function_titling))
                        logVoiceEvent("auto-name request failed (attempt $autoNameAttempts of $AUTO_NAME_MAX_ATTEMPTS); a later turn retries")
                        null
                    }
                }
                currentCoroutineContext().ensureActive()
                if (turnFence.isStale()) throw CancellationException("Retired by message deletion")
                if (autoTitleSendGate.sendQueued && newChatName.isNullOrBlank()) return

                // Owner ruling (Oct 12 2026): once the chat's own model has
                // used up its naming attempts, the summarizer model is the
                // backup — even when summarizing is off for this chat. With
                // no summarizer set up, the chat stays "Untitled chat".
                val lastMainAttempt = autoNameAttempts >= AUTO_NAME_MAX_ATTEMPTS
                val selectionCurrent = preferences?.getUseSummarizerForTitles() == useSummarizerForTitles
                val renamed = selectionCurrent && !newChatName.isNullOrBlank() && applyAutoName(newChatName, placeholderName)
                currentCoroutineContext().ensureActive()
                if (turnFence.isStale()) throw CancellationException("Retired by message deletion")
                if (!renamed && !autoTitleSendGate.sendQueued && !useSummarizerForTitles && selectionCurrent && lastMainAttempt && !isFinishing && !isDestroyed) {
                    val backupName = autoTitleSendGate.runRequest { summarizerChatTitle(m) }
                    currentCoroutineContext().ensureActive()
                    if (turnFence.isStale()) throw CancellationException("Retired by message deletion")
                    if (!autoTitleSendGate.sendQueued && preferences?.getUseSummarizerForTitles() == false && !backupName.isNullOrBlank() && backupName != newChatName) {
                        applyAutoName(backupName, placeholderName)
                    }
                }
            }
        }
    }
    /** Auxiliary failures keep the provider wording even when their UI stays silent. */
    internal fun logAuxiliaryProviderFailure(error: Throwable, requestModel: String, function: String) {
        val classified = GenerationErrorClassifier.classify(error)
        if (!classified.reachedServer() || preferences?.getLogChatFailures() != true) return
        val endpoint = apiEndpointObject ?: return
        val body = org.teslasoft.assistant.util.summarizer.SummarizerDetailSanitizer.sanitize(
            error.message, listOf(endpoint.apiKey)
        ) ?: "Provider returned no error message"
        val parsed = org.teslasoft.assistant.util.ProviderErrorInfo.parse(body)
        val app = applicationContext
        CoroutineScope(Dispatchers.IO).launch {
            ProviderFailureLoggingPolicy.writeSafely {
                org.teslasoft.assistant.preferences.Logger.logProviderFailure(
                    app, endpoint.label, parsed.providerName ?: "Not Reported", requestModel,
                    function, body, outerHttpStatus = classified.httpStatus
                )
            }
        }
    }
    /** Saves an auto-generated title. Returns true when the chat was renamed. */
    internal suspend fun applyAutoName(newChatName: String, placeholderName: String): Boolean {
        if (renameInProgress) return false
        // Persist the title off the main thread. Keep the rename
        // guard across the IO suspension; the chat ID never changes.
        renameInProgress = true
        val renamed = try {
            withContext(Dispatchers.IO) {
                ChatPreferences.getChatPreferences().editChat(this@ChatSession, newChatName, placeholderName, chatId)
            }
        } catch (e: Exception) {
            logVoiceEventAlways("auto-name rename threw (${e.message}); keeping the placeholder name and old chat id")
            false
        } finally {
            renameInProgress = false
        }

        // Back on the main dispatcher (regularGPTResponse resumes on
        // Main after the IO hop). Never touch views/intent from IO,
        // and never apply the result to a destroyed screen.
        if (renamed && !isFinishing && !isDestroyed) {
            // Update the display and restored title only. Existing
            // preferences, voice playback and jobs keep the same ID.
            this.chatName = newChatName
            screen?.intent?.putExtra("name", this.chatName)
            activityTitle?.text = newChatName
            autoNameAttempts = 0
            logVoiceEvent("chat auto-named without restarting the screen (voice loop preserved)")
        } else if (!renamed) {
            logVoiceEventAlways("auto-name rename did not apply; the chat keeps its placeholder name (attempt $autoNameAttempts of $AUTO_NAME_MAX_ATTEMPTS)")
        }
        return renamed
    }
    internal fun syncChatProjection(refreshUsage: Boolean = true) {
        rebuildModelProjection()
        selectionMode?.rebuild(messages)
        if (refreshUsage) calculateCost()
        refreshPersistentIncludeControls()
        refreshManualCompactionMarker()
        refreshCondensedRegenerationLocks()
    }
    internal fun applyCancelledReplyPlan(plan: org.teslasoft.assistant.ui.chat.CancelledReplyTerminal.Plan) {
        showTerminalFailure(
            plan.state, plan.detail, plan.reason, logAsError = plan.logAsError,
            errorTag = plan.errorTag, errorSummary = plan.errorSummary
        )
        if (!turnFence.isStale()) replyTerminalPending = false
    }


    internal fun promptCachingEndpointFingerprint(endpoint: ApiEndpointObject?): String? =
        requestHooks.promptCachingEndpointFingerprint(endpoint)
    internal fun reasoningIndicatorTokenForModel(model: String): String? =
        requestHooks.reasoningIndicatorTokenForModel(model)
    internal fun resolveReasoningForModel(model: String): org.teslasoft.assistant.reasoning.ResolvedReasoning =
        requestHooks.resolveReasoningForModel(model)
    internal fun providerRoutingLogLine(model: String): String = requestHooks.providerRoutingLogLine(model)
    internal fun reasoningLogLine(): String = requestHooks.reasoningLogLine()
    // True while an auto-name rename's off-main storage work is in flight, so a
    // following turn can't launch an overlapping rename. Touched only on the
    // main dispatcher (set before the IO hop, cleared in its finally).
    internal var renameInProgress = false


    internal fun submitRecognizedText(recognizedText: String) {
        // §5 spoken approval: while an image confirmation is pending, the
        // next recognized utterance answers it — "create it" approves,
        // "cancel" denies, and anything else denies the image and then
        // continues as a normal message once the declined turn finishes.
        // The on-screen card keeps working the whole time.
        if (pendingImageConfirmation != null) {
            when (ImageConfirmationSpeech.interpret(recognizedText)) {
                ImageConfirmationSpeech.Answer.APPROVE -> {
                    playTranscriptionDoneSignal()
                    pendingImageConfirmation?.complete(true)
                    return
                }
                ImageConfirmationSpeech.Answer.DENY -> {
                    playTranscriptionDoneSignal()
                    pendingImageConfirmation?.complete(false)
                    return
                }
                ImageConfirmationSpeech.Answer.DENY_AND_CONTINUE -> {
                    pendingImageConfirmation?.complete(false)
                    // The declined turn still returns its tool result and
                    // final text; these words follow as the next normal
                    // message the moment the turn is over.
                    submitRecognizedTextWhenIdle(recognizedText)
                    return
                }
            }
        }

        playTranscriptionDoneSignal()

        // Sample the box BEFORE inserting: an already-typed message must never be
        // auto-sent, even with Auto-send on.
        val boxWasEmpty = messageInput?.text.isNullOrEmpty()
        if (!shouldAutoSendTranscription(boxWasEmpty)) {
            restoreUIState()
            insertTranscriptIntoBox(recognizedText)
            return
        }

        // Voice/hands-free crosses the same prepared-turn and durable first
        // commit boundary as a typed send. The recognized words remain in the
        // composer if storage refuses that commit; no request starts early.
        setComposerText(recognizedText)
        prepareTypedTurn(recognizedText)
    }
    internal fun summarizerCycle(force: Boolean = false, allowLarge: Boolean = false) {
        if (summarySourceChangePending || pendingRetryMessageId != null) return
        if (org.teslasoft.assistant.util.summarizer.SummarizerReviewGate.isOpen(chatId)) {
            summarizerCycleHeld = true
            return
        }
        if (preferences?.getChatUseSummarizer() != true) return
        if (preferences?.getUseSummarizedConversationProjection() == false) return
        val frozen = summarizerSnapshot() ?: return
        val prefs = preferences ?: return
        val sources = frozen.sources()
        val sections = org.teslasoft.assistant.util.summarizer.SummarySectionStore.load(prefs, sources) ?: return
        val covered = org.teslasoft.assistant.util.summarizer.SummarySections.coveredCount(sections, sources)
        val edge = (frozen.entries.size - frozen.window.coerceAtLeast(1)).coerceAtLeast(0)
        val repairs = sections.filter { it.awaitsRegeneration }
        val nextRange = org.teslasoft.assistant.util.summarizer.SummarySections.nextRange(
            sources, covered, edge,
            org.teslasoft.assistant.util.summarizer.SummarizerController.BATCH_SIZE, force
        )
        if (repairs.isEmpty() && nextRange == null) {
            if (covered >= edge) preferences?.setSummarizerCatchUpPending(false)
            return
        }
        // Only the messages that will be summarized are sent, never earlier
        // summaries, so the estimate counts just those.
        val repairIds = repairs.flatMapTo(HashSet()) { it.messageIds }
        val pending = frozen.entries.filterIndexed { index, entry ->
            entry.id in repairIds || (index in covered until edge)
        }
        val estimatedTokens = org.teslasoft.assistant.util.summarizer
            .LargeSummarizerOperationPolicy.estimateInputTokens("", pending)
        val wouldRun = true
        if (!allowLarge && wouldRun &&
            org.teslasoft.assistant.util.summarizer.LargeSummarizerOperationPolicy
                .needsConfirmation(estimatedTokens)
        ) {
            // Asked on the chat screen; with none open the cycle waits for
            // the next opening, which runs it again.
            screen?.let {
                MaterialAlertDialogBuilder(it, R.style.App_MaterialAlertDialog)
                    .setTitle(R.string.large_summarization_title)
                    .setMessage(
                        getString(
                            R.string.large_summarization_body,
                            NumberFormat.getIntegerInstance().format(estimatedTokens)
                        )
                    )
                    .setNegativeButton(R.string.btn_cancel, null)
                    .setPositiveButton(R.string.summarize_anyway) { _, _ ->
                        summarizerCycle(force, allowLarge = true)
                    }
                    .show()
            }
            return
        }
        val cyclePreferences = preferences
        // Read live: a section is saved only if its messages are unchanged
        // when the summary comes back.
        summarizerController?.runCycle(
            force, chatName, { summarizerSnapshot() },
            onFinished = { succeeded -> if (succeeded) cyclePreferences?.setSummarizerCatchUpPending(false) },
            // Unreadable chat storage is an actual failure, not a chat that changed or closed.
            storageUnavailable = { chatStorageUnavailable }
        )
    }
    internal var summarizerController: org.teslasoft.assistant.util.summarizer.SummarizerController? = null
    internal var summarySourceChangePending = false
    internal var pendingRetryMessageId: String? = null
    /** Runs a fold-in cycle when the summarizer is on for this chat. [force]
     *  (Update Now) also folds the final partial batch; automatic cycles
     *  wait for a full batch so provider prompt caching keeps applying. */
    /** Set when an update was held back because the summary or compacted
     *  text was open for review; it runs when the review screen closes. */
    internal var summarizerCycleHeld = false


    // Receiver for the notification "Hang Up" action (GenerationForegroundService
    // / HandsFreeService). A package-scoped, non-exported broadcast is the way the
    // service reaches the live activity that owns the TTS / recognizer / loop
    // state; on receipt it runs the same teardown as the in-app stop control.
    internal val hangUpReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (closed || intent?.action != ACTION_HANG_UP || org.teslasoft.assistant.conversation.voice.SessionOwner.from(intent) != owner) return
            runOnUiThread {
                if (closed) return@runOnUiThread
                voiceLogGroup.run {
                // Always persisted: a Hang Up can be fired without any human
                // tap on this phone (a paired watch/car surface, or any app
                // granted notification access can press notification buttons).
                // When a session ends "by itself", this line is the evidence.
                logVoiceEventAlways("Hang Up received from the notification action " +
                        "(the notification button, a paired device, or an app with notification access) — stopping everything")
                cancelAllAiActivity(
                    "notification Hang Up action", keepHeldWords = true,
                    endedThrough = org.teslasoft.assistant.conversation.voice.HandsFreeEnding.HANG_UP_NOTIFICATION
                )
                // A reply still being received keeps the screen busy (Stop stays
                // available) until it ends; the reply's own ending restores it.
                if (!sentReplyRunning()) restoreUIState()
            } }
        }
    }


    /**
     * Stops everything that could still write to this conversation, at once
     * and without waiting, ending each the way it would have ended itself:
     * the reply in progress gets its terminal state and usage, a stopped
     * image its Cancelled row, a regeneration its settled reply. The stopped
     * work then winds down in the background, fenced off from the
     * conversation, the composer and the next turn's state.
     */
    internal fun retireRunningWorkForDeletion() {
        // A reconnected reply is stopped and let go of: it saves its stopped
        // ending, and its finish no longer touches this screen's next turn.
        attachedReply?.let { run ->
            attachedReply = null
            detachReplyDisplay?.invoke()
            detachReplyDisplay = null
            run.stopByUser()
        }
        parallelChat?.abandonForDeletion()
        pdfSendConversion?.job?.cancel()
        pdfSendConversion?.detach()
        pdfSendConversion = null
        val generationJobs = listOfNotNull(
            parseMessageScope?.coroutineContext?.get(kotlinx.coroutines.Job),
            onSpeechResultsScope?.coroutineContext?.get(kotlinx.coroutines.Job),
            replyJob
        ).distinct()
        val retiredReplyJob = replyJob
        replyJob = null
        val imageJob = if (chatId.isNotBlank()) ImageGenerationJobRegistry.activeJob(chatId) else null
        turnFence.retire()
        retiredReplyJob?.let(autoTitleSendGate::retire)
        generationJobs.forEach { it.cancel() }
        stopReadback()
        val confirmation = pendingImageConfirmation
        pendingImageConfirmation = null
        confirmation?.cancel()
        removeImageConfirmationCard()

        if (replyTerminalPending) {
            // Exactly what the reply's own cancellation handler would write.
            val carrier = usageCarrier()
            val plan = org.teslasoft.assistant.ui.chat.CancelledReplyTerminal.plan(
                userRequestedStop, isFinishing || isDestroyed,
                messages.isNotEmpty() && messages[messages.size - 1]["isBot"] == true,
                providerRequestDispatched,
                getString(R.string.gen_interrupt_reason_screen_closed)
            )
            val claimed = claimTerminalState(keepCompletedUsage = true)
            applyCancelledReplyPlan(plan)
            try { generationNetworkMonitor?.close() } catch (_: Throwable) {}
            generationNetworkMonitor = null
            recordTurnMemoryScope()
            // The usage record waits briefly for its price; it is attached to
            // its row, or only logged when that row is among those deleted.
            CoroutineScope(Dispatchers.Main).launch {
                val attached = completeClaimedTerminal(
                    claimed, carrier, plan.outcome, "missing", true, plan.termination, plan.lifecycleError
                )
                if (attached && carrier != null && messages.any { it === carrier }) saveSettingsInBackground()
            }
        }
        requestPreparationInProgress = false
        generationRequestActive = false
        showPendingContextHelperFailure()

        if (imageJob != null && imageJob.chatId == chatId) {
            // Its own late ending is delivered nowhere; this is its ending.
            ImageGenerationJobRegistry.discardDelivery(imageJob)
            applyImageTerminal(
                imageJob,
                ImageGenerationJobRegistry.Terminal.Cancelled(
                    ImageGenerationJobRegistry.cancelledMetadata(imageJob)
                )
            )
        }
        // The terminal image row now owns the earlier versions; transient
        // progress/confirmation rows must never be their only carrier.
        settlePendingRegeneration()
        // Stops a running summary update before the bookmark is realigned;
        // its unfinished batch is discarded.
        summarizerController?.cancelSummarizing()
        calculateCost()
        restoreUIState()
    }
    internal fun claimTerminalState(keepCompletedUsage: Boolean = false): ClaimedTerminal =
        replyRun.claimTerminalState(keepCompletedUsage = keepCompletedUsage)
    internal suspend fun completeClaimedTerminal(claimed: ClaimedTerminal, carrier: HashMap<String, Any>?, outcome: ResponseLifecycle.Outcome, finishReasonDisplay: String, streamClosed: Boolean, termination: ResponseLifecycle.Termination, errorText: String?): Boolean =
        replyRun.completeClaimedTerminal(claimed = claimed, carrier = carrier, outcome = outcome, finishReasonDisplay = finishReasonDisplay, streamClosed = streamClosed, termination = termination, errorText = errorText)

    // @@MOVED@@
}

/** A recovery must never overwrite an existing draft or a selection in it. */
internal fun recoveredDraft(draft: String?, text: String): String =
    if (draft.isNullOrEmpty() || draft.last().isWhitespace()) draft.orEmpty() + text
    else "$draft $text"
