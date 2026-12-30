package org.teslasoft.assistant.conversation.parallel

import android.content.Context
import kotlinx.coroutines.CoroutineScope
import org.teslasoft.assistant.conversation.responsegroups.ResponseGroupHistory
import org.teslasoft.assistant.conversation.responsegroups.ResponseModelAssignment
import org.teslasoft.assistant.preferences.ApiEndpointPreferences
import org.teslasoft.assistant.preferences.dto.ApiEndpointObject
import org.teslasoft.assistant.preferences.includes.ImageImporter
import org.teslasoft.assistant.preferences.includes.PdfAttachmentStore
import org.teslasoft.assistant.service.GenerationForegroundService
import org.teslasoft.assistant.usage.TokenPricingCatalogClient
import java.io.File

/** Production binding, still unexposed. Later setup supplies one already-prepared frozen turn, one
 * turn-owned context-commit callback, and request-owned confirmation presentation; it never invokes
 * the ordinary mutable ChatActivity generation funnel once per model.
 */
internal object ParallelRuntime {
    fun forChat(context: Context, chatId: String, owner: CoroutineScope,
        canonicalSourcesChanged: (ResponseGroupHistory.Change) -> Unit,
        confirmImage: suspend (ParallelRequest, String) -> Boolean,
        persistence: ParallelGroupPersistence? = null,
        keepAliveOwner: () -> org.teslasoft.assistant.conversation.voice.SessionOwner? = { null }): ParallelRequestCoordinator {
        val app = context.applicationContext
        val chat = ParallelChatScope(chatId)
        val store = persistence ?: StoredParallelGroups(app, chat, canonicalSourcesChanged)
        val images = ParallelRegisteredImages(app, chat)
        fun endpoint(assignment: ResponseModelAssignment): ApiEndpointObject {
            val current = ApiEndpointPreferences.getApiEndpointPreferences(app).getApiEndpoint(app, assignment.endpointProfileId)
            if (current.id != assignment.endpointProfileId || current.host != assignment.endpoint || current.apiKey.isBlank() ||
                current.authType != assignment.capabilities["parallel_auth_type"])
                throw ParallelTransportFailure("endpoint_configuration_changed")
            // Only credentials are live. A later settings edit cannot change this request's path/timeouts/routing.
            return ApiEndpointObject(current.label, assignment.endpoint, current.apiKey,
                chatEndpoint = assignment.parameters.getValue("parallel_chat_path"), authType = current.authType,
                connectTimeoutSeconds = assignment.parameters.getValue("parallel_connect_seconds").toInt(),
                responseTimeoutSeconds = assignment.parameters.getValue("parallel_response_seconds").toInt(),
                id = current.id, identity = assignment.capabilities["parallel_endpoint_identity"] ?: current.identity)
        }
        // What each request observed, for the same logs a regular reply writes.
        val evidence = ParallelRequestEvidence(app, { chat.currentId }) { id ->
            org.teslasoft.assistant.preferences.Preferences.getPreferences(app, id).getResponseLifecycleLogging()
        }
        val transport = ParallelChatTransport(evidence) { assignment -> endpoint(assignment).apiKey }
        var requests: ParallelRequestCoordinator? = null
        return ParallelRequestCoordinator(owner, store, { target, attachment ->
            val actual = chat.target(target)
            val dir = when (attachment.store) {
                "image" -> ImageImporter.chatImagesDir(app, actual.chatId)
                "pdf" -> PdfAttachmentStore.chatPdfsDir(app, actual.chatId)
                else -> error("snapshot_store")
            }
            File(dir, attachment.fileName).takeIf { it.isFile && it.length() == attachment.sizeBytes }?.readBytes()
        }, { transport }, { request ->
            val capturedTier = runCatching {
                val options = request.assignment.parameters[ParallelChatSnapshot.OPTIONS]
                    ?.let { com.google.gson.JsonParser.parseString(it).asJsonObject }
                options?.get("service_tier")?.takeUnless { it.isJsonNull }?.asString
            }.getOrNull().let { org.teslasoft.assistant.providers.ServiceTier.fromSerialized(it) }
            TokenPricingCatalogClient.load(endpoint(request.assignment), request.assignment.modelId, capturedTier)
        },
            tools = ParallelImageTools({ ParallelImageRules.global(app) }, confirmImage, images::generate),
            keepAlive = { target ->
                // The chat's conversation, so the notification's Hang Up reaches it and stops these requests.
                val owner = keepAliveOwner()
                    ?: org.teslasoft.assistant.conversation.voice.SessionOwner(chat.currentId, java.util.UUID.randomUUID().toString())
                val acquired = GenerationForegroundService.begin(app, chat.currentId, null, owner = owner)
                // The requests also hear Hang Up themselves for as long as they
                // hold the notification, so it stops them after the chat screen
                // (and its conversation) closed, as it does while it is open.
                val hangUp = ParallelHangUp(app, owner) { requests?.signalCancel(target) }
                AutoCloseable {
                    hangUp.close()
                    if (acquired) GenerationForegroundService.end(app, owner = owner)
                }
            }, report = ParallelEndings(evidence, ParallelFailureLog(app, chatId = { chat.currentId }), ParallelLifecycleLog(app)))
            .also { requests = it }
    }
}

/** Hears the notification's Hang Up for [owner] until closed. Main thread for [stop]. */
internal class ParallelHangUp(
    private val app: android.content.Context,
    private val owner: org.teslasoft.assistant.conversation.voice.SessionOwner,
    private val stop: () -> Unit
) : AutoCloseable {
    private val receiver = object : android.content.BroadcastReceiver() {
        override fun onReceive(context: android.content.Context?, intent: android.content.Intent?) {
            if (intent?.action != org.teslasoft.assistant.ui.activities.ChatActivity.ACTION_HANG_UP ||
                org.teslasoft.assistant.conversation.voice.SessionOwner.from(intent) != owner) return
            stop()
        }
    }
    private val registered = try {
        // Not exported: only our own services post this package-scoped broadcast.
        androidx.core.content.ContextCompat.registerReceiver(app, receiver,
            org.teslasoft.assistant.conversation.voice.SessionOwner.filterFor(
                org.teslasoft.assistant.ui.activities.ChatActivity.ACTION_HANG_UP),
            androidx.core.content.ContextCompat.RECEIVER_NOT_EXPORTED)
        true
    } catch (_: Exception) { false }

    override fun close() {
        if (registered) try { app.unregisterReceiver(receiver) } catch (_: Exception) { }
    }
}
