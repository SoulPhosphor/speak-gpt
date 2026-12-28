# Document Request Memory Audit | December 28, 2026

Repository: `SoulPhosphor/speak-gpt`  
Inspected main revision: [8e1dab40e3b7864136f8340c266c9b922c922907](https://github.com/SoulPhosphor/speak-gpt/commit/8e1dab40e3b7864136f8340c266c9b922c922907)  
Branch: `fix/document-continuation-memory`  
**Historical audit of [checkpoint 8683791](https://github.com/SoulPhosphor/speak-gpt/tree/8683791bf531e003cedf75bd7ac1d9c5a962f4b4).** Code excerpts and line numbers below describe the original investigation and its untested first patch. The later draft removes manual collection and makes heap estimates advisory for text and recall. Only requests carrying inline image data or native PDF bytes retain the heap guard. The destruction sample now follows teardown. See the draft's checks for current verification.

The primary request returned HTTP 200 with `finish_reason=tool_calls`, 7,240 prompt tokens, 139 completion tokens and a requested output maximum of 150,000. The original Documents error was `stage=continuation capacity exceeded`. The code used one error for two checks. It did not record the failing check, operation names, request size or heap sample. The screen readings cannot establish which condition rejected this continuation.

## 1. How the 212 MB Was Measured

[`app/src/main/java/org/teslasoft/assistant/util/ResourceDiagnostics.kt`, lines 42–45](app/src/main/java/org/teslasoft/assistant/util/ResourceDiagnostics.kt#L42-L45)

```kotlin
    fun chatScreenCreated(context: Context, screen: Any, rebuilt: Boolean) {
        chatScreens.created(screen)
        systemLog(context, "ChatScreen", "info", "chat screen opened: rebuiltByAndroid=$rebuilt | ${state(context)}")
    }
```

[`app/src/main/java/org/teslasoft/assistant/util/ResourceDiagnostics.kt`, lines 50–58](app/src/main/java/org/teslasoft/assistant/util/ResourceDiagnostics.kt#L50-L58)

```kotlin
    fun chatScreenDestroyed(context: Context, screen: Any, finishing: Boolean, changingConfig: Boolean) {
        chatScreens.destroyed(screen)
        systemLog(
            context, "ChatScreen", if (finishing || changingConfig) "info" else "warning",
            "chat screen destroyed: finishing=$finishing changingConfig=$changingConfig " +
                "closedBy=${if (finishing) "app-or-user" else if (changingConfig) "configuration-change" else "android"} | " +
                state(context)
        )
    }
```

[`app/src/main/java/org/teslasoft/assistant/util/ResourceDiagnostics.kt`, line 69](app/src/main/java/org/teslasoft/assistant/util/ResourceDiagnostics.kt#L69)

```kotlin
    private fun state(context: Context): String = fields() + " | " + MemoryDiagnostics.snapshotCompact(context)
```

[`app/src/main/java/org/teslasoft/assistant/util/MemoryDiagnostics.kt`, line 55](app/src/main/java/org/teslasoft/assistant/util/MemoryDiagnostics.kt#L55)

```kotlin
    private fun mb(bytes: Long): Long = (bytes + (512L * 1024L)) / (1024L * 1024L)
```

[`app/src/main/java/org/teslasoft/assistant/util/MemoryDiagnostics.kt`, lines 64–79](app/src/main/java/org/teslasoft/assistant/util/MemoryDiagnostics.kt#L64-L79)

```kotlin
    fun snapshotCompact(context: Context): String {
        return try {
            val rt = Runtime.getRuntime()
            val javaUsed = mb(rt.totalMemory() - rt.freeMemory())
            val javaMax = mb(rt.maxMemory())
            val nativeAlloc = mb(Debug.getNativeHeapAllocatedSize())
            val mi = systemMemoryInfo(context)
            val availStr = mi?.let { "${mb(it.availMem)}MB" } ?: "?"
            val lowStr = mi?.lowMemory?.toString() ?: "?"
            "heap=$javaUsed/${javaMax}MB native=${nativeAlloc}MB avail=$availStr low=$lowStr " +
                "thermal=${thermalStatus(context)} " +
                org.teslasoft.assistant.preferences.memory.librarian.EmbeddingRuntimeDiagnostics.shared.compactFields()
        } catch (_: Throwable) {
            "mem=unavailable"
        }
    }
```

| Log field | Measurement |
|---|---|
| heap=212 | JVM/ART managed heap occupancy including uncollected garbage |
| /256MB | Runtime maximum managed heap |
| native=48MB | Native heap allocated, reported separately |
| avail=791MB | System available memory |
| low=false | Android system low-memory flag |
| Total proportional set size (PSS) | Absent from the compact log |
| Live retained objects | No separate measurement |
| Garbage collection before reading | No explicit collection here |

The MB label uses 1,048,576 bytes per unit, rounded to the nearest MiB.

[`app/src/main/java/org/teslasoft/assistant/ui/activities/ChatActivity.kt`, lines 2322–2325](app/src/main/java/org/teslasoft/assistant/ui/activities/ChatActivity.kt#L2322-L2325)

```kotlin
        val running = ChatSessionRegistry.continuing(intent?.getStringExtra("chatId"))
        session = running ?: ChatSession(applicationContext)
        session.attachScreen(this, alreadyRunning = running != null)
        org.teslasoft.assistant.util.ResourceDiagnostics.chatScreenCreated(this, this, savedInstanceState != null)
```

[`app/src/main/java/org/teslasoft/assistant/ui/activities/ChatActivity.kt`, line 2371](app/src/main/java/org/teslasoft/assistant/ui/activities/ChatActivity.kt#L2371)

```kotlin
            val startupAttempt = runCatching { prepareChatStartup() }
```

[`app/src/main/java/org/teslasoft/assistant/ui/activities/ChatActivity.kt`, lines 2773–2776](app/src/main/java/org/teslasoft/assistant/ui/activities/ChatActivity.kt#L2773-L2776)

```kotlin
        org.teslasoft.assistant.util.ResourceDiagnostics.chatScreenDestroyed(
            this, this, isFinishing, isChangingConfigurations
        )
        backgroundActivity?.release()
```

[`app/src/main/java/org/teslasoft/assistant/ui/activities/ChatActivity.kt`, line 2865](app/src/main/java/org/teslasoft/assistant/ui/activities/ChatActivity.kt#L2865)

```kotlin
            session.releaseConversation("chat screen destroyed")
```

[`app/src/main/java/org/teslasoft/assistant/ui/activities/ChatActivity.kt`, line 2888](app/src/main/java/org/teslasoft/assistant/ui/activities/ChatActivity.kt#L2888)

```kotlin
        if (!continuing) session.close()
```

The opening sample precedes history preparation. The destruction sample precedes completion of teardown, including session release and closure on the ordinary path.

| Local time | Event | Managed heap | Native heap | System available |
|---|---|---:|---:|---:|
| 5:15 PM | Opened | 192 MiB | 44 MiB | 823 MiB |
| 5:15 PM | Destroyed | 212 MiB | 48 MiB | 791 MiB |
| 5:16 PM | Opened | 176 MiB | 45 MiB | 869 MiB |
| 5:16 PM | Destroyed | 195 MiB | 49 MiB | 882 MiB |

The differences of 20 and 19 MiB measure occupancy changes. Neither measures retained memory after collection. Timestamps have minute precision.

## 2. What Occupies Memory

**The logs cannot attribute the 212 MiB to individual objects.** They provide no class counts, retained sizes, allocation stacks or post-collection readings. The source establishes the following ownership and allocation paths. It does not establish that every conditional path ran on this device.

### 2.1 Encrypted Preferences Cache

[`app/src/main/java/org/teslasoft/assistant/preferences/SecurePrefs.kt`, line 87](app/src/main/java/org/teslasoft/assistant/preferences/SecurePrefs.kt#L87)

```kotlin
    private val cache = HashMap<String, SharedPreferences>()
```

[`app/src/main/java/org/teslasoft/assistant/preferences/SecurePrefs.kt`, line 105](app/src/main/java/org/teslasoft/assistant/preferences/SecurePrefs.kt#L105)

```kotlin
        cache[name]?.let { return it }
```

[`app/src/main/java/org/teslasoft/assistant/preferences/SecurePrefs.kt`, lines 119–121](app/src/main/java/org/teslasoft/assistant/preferences/SecurePrefs.kt#L119-L121)

```kotlin
        migrateIfNeeded(appContext, name, encrypted)
        cache[name] = encrypted
        return encrypted
```

[`app/src/main/java/org/teslasoft/assistant/preferences/SecurePrefs.kt`, lines 229–231](app/src/main/java/org/teslasoft/assistant/preferences/SecurePrefs.kt#L229-L231)

```kotlin
    fun invalidateCache(names: Collection<String>) {
        for (name in names) cache.remove(name)
    }
```

A process-wide map holds strong references to preference handles by name without an explicit entry limit. Closing a chat does not itself evict an entry. Retained bytes behind each handle are unknown.

[`app/src/main/java/org/teslasoft/assistant/preferences/Preferences.kt`, lines 38–43](app/src/main/java/org/teslasoft/assistant/preferences/Preferences.kt#L38-L43)

```kotlin
        fun getPreferences(context: Context, xchatId: String) : Preferences {
            val globalPreferences =
                context.getSharedPreferences("settings", Context.MODE_PRIVATE)
            return Preferences(
                SecurePrefs.get(context, "settings.$xchatId"),
                globalPreferences,
```

### 2.2 Legacy History Deserialization

[`app/src/main/java/org/teslasoft/assistant/preferences/ChatPreferences.kt`, lines 472–474](app/src/main/java/org/teslasoft/assistant/preferences/ChatPreferences.kt#L472-L474)

```kotlin
        val name = "chat_$chatId"
        if (!ChatStorageAuthority.legacy(context)) return HistoryStorage.read(context, chatId, detectedDuring)
        val chat: SharedPreferences = SecurePrefs.get(context, name)
```

[`app/src/main/java/org/teslasoft/assistant/preferences/ChatPreferences.kt`, lines 480–481](app/src/main/java/org/teslasoft/assistant/preferences/ChatPreferences.kt#L480-L481)

```kotlin
        val json = try {
            chat.getString("chat", "[]")
```

[`app/src/main/java/org/teslasoft/assistant/preferences/ChatPreferences.kt`, lines 495–499](app/src/main/java/org/teslasoft/assistant/preferences/ChatPreferences.kt#L495-L499)

```kotlin
        var list: ArrayList<HashMap<String, Any>>? = try {
            val gson = Gson()
            val type: Type = TypeToken.getParameterized(ArrayList::class.java, HashMap::class.java).type
            @Suppress("UNCHECKED_CAST")
            gson.fromJson<Any>(json, type) as ArrayList<HashMap<String, Any>>
```

The legacy path obtains the history JSON and parses a complete list of message maps. The JSON variable is local. The session receives the resulting list.

### 2.3 Database History Path

[`app/src/main/java/org/teslasoft/assistant/preferences/chatstore/ChatStorageAuthority.kt`, lines 59–64](app/src/main/java/org/teslasoft/assistant/preferences/chatstore/ChatStorageAuthority.kt#L59-L64)

```kotlin
        }
        return when (stored) {
            null, VALUE_LEGACY -> Authority.LEGACY
            VALUE_DATABASE -> Authority.DATABASE
            else -> Authority.UNREADABLE
        }
```

[`app/src/main/java/org/teslasoft/assistant/preferences/chatstore/HistoryStorage.kt`, lines 115–123](app/src/main/java/org/teslasoft/assistant/preferences/chatstore/HistoryStorage.kt#L115-L123)

```kotlin
                val messages = arrayListOf<HashMap<String, Any>>()
                val state = DatabaseChatSource(store, LegacyChatSource(context)).readHistory(id, operation) {
                    @Suppress("UNCHECKED_CAST")
                    val message = gson.fromJson(it.payloadJson, HashMap::class.java) as HashMap<String, Any>?
                    if (message != null) messages.add(message)
                    true
                }
                if (ChatStorageHealth.isAuthoritative(state)) ChatPreferences.ChatHistoryResult(state, messages)
                else empty(state)
```

The default for a missing authority value is legacy. The database path also materializes a list of messages. The screen logs do not identify the active authority.

### 2.4 Two Message Collections

[`app/src/main/java/org/teslasoft/assistant/ui/activities/ChatSession.kt`, lines 4003–4004](app/src/main/java/org/teslasoft/assistant/ui/activities/ChatSession.kt#L4003-L4004)

```kotlin
    internal var messages: ArrayList<HashMap<String, Any>> = arrayListOf()
    internal var chatMessages: ArrayList<ChatMessage> = arrayListOf()
```

[`app/src/main/java/org/teslasoft/assistant/ui/activities/ChatActivity.kt`, line 2977](app/src/main/java/org/teslasoft/assistant/ui/activities/ChatActivity.kt#L2977)

```kotlin
            if (!live) messages = historyResult.messages
```

[`app/src/main/java/org/teslasoft/assistant/ui/activities/ChatActivity.kt`, lines 3037–3054](app/src/main/java/org/teslasoft/assistant/ui/activities/ChatActivity.kt#L3037-L3054)

```kotlin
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
```

For 1,000 visible messages on a fresh load there are 1,000 map entries and 1,000 model-facing ChatMessage entries. These are separate representations. The code does not prove every string is copied.

### 2.5 Session Registry

[`app/src/main/java/org/teslasoft/assistant/ui/activities/ChatSessionRegistry.kt`, lines 26–36](app/src/main/java/org/teslasoft/assistant/ui/activities/ChatSessionRegistry.kt#L26-L36)

```kotlin
    private val sessions = LinkedHashSet<ChatSession>()
    private var microphoneOwner: SessionOwner? = null
    @Synchronized fun register(session: ChatSession) { sessions.add(session) }
    @Synchronized fun continuing(chatId: String?): ChatSession? = sessions.firstOrNull {
        !it.closed && it.chatId == chatId && it.continuesWithoutScreen()
    }
    @Synchronized fun current(): ChatSession? = sessions.firstOrNull {
        !it.closed && it.owner == microphoneOwner && it.screen == null && it.continuesWithoutScreen()
    }
    @Synchronized fun keep(session: ChatSession) { register(session) }
    @Synchronized fun closed(session: ChatSession) { sessions.remove(session); releaseMicrophone(session) }
```

[`app/src/main/java/org/teslasoft/assistant/ui/activities/ChatSession.kt`, line 473](app/src/main/java/org/teslasoft/assistant/ui/activities/ChatSession.kt#L473)

```kotlin
    init { ChatSessionRegistry.register(this) }
```

[`app/src/main/java/org/teslasoft/assistant/ui/activities/ChatSession.kt`, line 515](app/src/main/java/org/teslasoft/assistant/ui/activities/ChatSession.kt#L515)

```kotlin
        ChatSessionRegistry.closed(this)
```

[`app/src/main/java/org/teslasoft/assistant/ui/activities/ChatSession.kt`, lines 581–584](app/src/main/java/org/teslasoft/assistant/ui/activities/ChatSession.kt#L581-L584)

```kotlin
    fun continuesWithoutScreen(): Boolean =
        !closed && chatId.isNotBlank() &&
            (pendingScreenDialog.keepsSession || (isHandsFreeEngaged() && HandsFreeService.runningFor(owner))) &&
            !deletingChat && !holdSavesForDeletion && !chatStorageUnavailable
```

[`app/src/main/java/org/teslasoft/assistant/ui/activities/ChatSession.kt`, line 598](app/src/main/java/org/teslasoft/assistant/ui/activities/ChatSession.kt#L598)

```kotlin
        ChatSessionRegistry.keep(this)
```

The registry holds strong references. A pending dialog or a running hands-free conversation can keep a session and its lists alive. Ordinary session closure removes registration.

### 2.6 Generated Image Base64 Cache

[`app/src/main/java/org/teslasoft/assistant/ui/adapters/chat/ChatAdapter.kt`, line 139](app/src/main/java/org/teslasoft/assistant/ui/adapters/chat/ChatAdapter.kt#L139)

```kotlin
    private val generatedImageDataUrls = ConcurrentHashMap<String, String>()
```

[`app/src/main/java/org/teslasoft/assistant/ui/adapters/chat/ChatAdapter.kt`, lines 3363–3370](app/src/main/java/org/teslasoft/assistant/ui/adapters/chat/ChatAdapter.kt#L3363-L3370)

```kotlin
                        val fullPath = resolved.file.absolutePath
                        val cached = generatedImageDataUrls[fullPath]
                        val dataUrl = cached ?: try {
                            "data:${resolved.mimeType};base64," +
                                Base64.getEncoder().encodeToString(resolved.file.readBytes())
                        } catch (_: Exception) {
                            null
                        }
```

[`app/src/main/java/org/teslasoft/assistant/ui/adapters/chat/ChatAdapter.kt`, lines 3378–3379](app/src/main/java/org/teslasoft/assistant/ui/adapters/chat/ChatAdapter.kt#L3378-L3379)

```kotlin
                            generatedImageDataUrls[fullPath] = dataUrl
                            loadImage(dataUrl)
```

[`app/src/main/java/org/teslasoft/assistant/ui/adapters/chat/ChatAdapter.kt`, lines 3395–3397](app/src/main/java/org/teslasoft/assistant/ui/adapters/chat/ChatAdapter.kt#L3395-L3397)

```kotlin
            Glide.with(context)
                .load(url.toUri())
                .apply(requestOptions)
```

The adapter caches Base64 data URLs by path. No count or byte eviction policy appears on this map. Glide receives the image URL. The log does not count loaded images.

| Binary image | Base64 characters before the URL prefix |
|---|---:|
| 1 MiB | 1,398,104 |
| 3 MiB | 4,194,304 |
| 6 MiB | 8,388,608 |
| 12 MiB | 16,777,216 |

### 2.7 Message Tokenizer

[`app/src/main/java/org/teslasoft/assistant/ui/adapters/chat/ChatAdapter.kt`, lines 274–281](app/src/main/java/org/teslasoft/assistant/ui/adapters/chat/ChatAdapter.kt#L274-L281)

```kotlin
    companion object {
        /** Generic tokenizer for visible-message estimates, loaded once on first use. */
        @Volatile private var cachedMessageTokenizer: Tokenizer? = null

        private suspend fun messageTokenizer(): Tokenizer =
            cachedMessageTokenizer ?: Tokenizer.of(Encoding.CL100K_BASE).also {
                cachedMessageTokenizer = it
            }
```

The companion object retains a CL100K tokenizer once initialized. The diagnostic `embeddingTokenizerVocab=unloaded` describes a different tokenizer.

### 2.8 Pending History Writes

[`app/src/main/java/org/teslasoft/assistant/preferences/ChatHistoryWriteOrder.kt`, lines 57–65](app/src/main/java/org/teslasoft/assistant/preferences/ChatHistoryWriteOrder.kt#L57-L65)

```kotlin

    private class Pending(
        val seq: Long,
        val messages: List<HashMap<String, Any>>,
        val bookmarkChanged: Boolean,
        val writer: Writer
    ) {
        var attempts = 0
        var scheduled = false
```

[`app/src/main/java/org/teslasoft/assistant/preferences/ChatHistoryWriteOrder.kt`, line 72](app/src/main/java/org/teslasoft/assistant/preferences/ChatHistoryWriteOrder.kt#L72)

```kotlin
    private val states = HashMap<String, State>()
```

[`app/src/main/java/org/teslasoft/assistant/preferences/ChatHistoryWriteOrder.kt`, lines 227–228](app/src/main/java/org/teslasoft/assistant/preferences/ChatHistoryWriteOrder.kt#L227-L228)

```kotlin
    private fun keptCopy(chatId: String): ArrayList<HashMap<String, Any>>? = synchronized(stateLock) {
        states[chatId]?.pending?.messages?.mapTo(ArrayList()) { HashMap(it) }
```

[`app/src/main/java/org/teslasoft/assistant/preferences/ChatHistoryWriteOrder.kt`, line 130](app/src/main/java/org/teslasoft/assistant/preferences/ChatHistoryWriteOrder.kt#L130)

```kotlin
                    s.pending = null
```

A pending write holds a message list. Reads can create a new map per row. The successful path clears the pending reference. No pending-write count appears in the screen logs.

### 2.9 Document Database Buffers

[`app/src/main/java/org/teslasoft/assistant/preferences/documents/EditableDocumentStore.kt`, lines 281–305](app/src/main/java/org/teslasoft/assistant/preferences/documents/EditableDocumentStore.kt#L281-L305)

```kotlin
    fun read(owner: String, id: String, version: Long? = null): String? = transaction { db ->
        readBody(db, owner, id, version)
    }

    private fun readBody(db: SQLiteDatabase, owner: String, id: String, version: Long?): String? {
        val history = version != null
        val expected = db.rawQuery(
            if (history) "SELECT parts FROM versions WHERE document IN (SELECT id FROM documents WHERE owner=? AND id=?) AND revision=?"
            else "SELECT parts FROM documents WHERE owner=? AND id=?",
            if (history) arrayOf(owner,id,version.toString()) else arrayOf(owner, id)
        ).use { if (it.moveToFirst()) it.getInt(0) else return null }
        val bytes = java.io.ByteArrayOutputStream()
        db.rawQuery(
            if (history) "SELECT ordinal,body FROM version_parts WHERE document=? AND revision=? ORDER BY ordinal"
            else "SELECT ordinal,body FROM document_parts WHERE document=? ORDER BY ordinal",
            if (history) arrayOf(id,version.toString()) else arrayOf(id)
        ).use { cursor ->
            var index = 0
            while (cursor.moveToNext()) {
                check(cursor.getInt(0) == index++)
                bytes.write(cursor.getBlob(1))
            }
            check(index == expected)
        }
        return bytes.toByteArray().decodeToString(throwOnInvalidSequence = true)
```

The read builds a complete body in a ByteArrayOutputStream, copies the bytes and decodes a string. A section request can involve a full local body read.

[`app/src/main/java/org/teslasoft/assistant/preferences/documents/DocumentTurn.kt`, lines 149–153](app/src/main/java/org/teslasoft/assistant/preferences/documents/DocumentTurn.kt#L149-L153)

```kotlin
        val results = LocalDocuments.modelBatch(context, chat, creates.isNotEmpty()) { db, owner ->
            stage = "recheck revision and access"
            check(allowed() && db.list(owner) == all)
            val bodies = mutableMapOf<String, String>()
            fun body(target: DocumentSummary) = bodies.getOrPut(target.id) { checkNotNull(db.read(owner, target.id)) }
```

[`app/src/main/java/org/teslasoft/assistant/preferences/documents/DocumentTurn.kt`, lines 297–300](app/src/main/java/org/teslasoft/assistant/preferences/documents/DocumentTurn.kt#L297-L300)

```kotlin

internal class DocumentPassages {
    private data class Passage(val start: Int, val value: String)
    private val issued = mutableMapOf<String, Passage>()
```

[`app/src/main/java/org/teslasoft/assistant/preferences/documents/DocumentTurn.kt`, line 369](app/src/main/java/org/teslasoft/assistant/preferences/documents/DocumentTurn.kt#L369)

```kotlin
                    issued[key] = Passage(offset, text)
```

The batch retains each requested body locally. Issued passages remain associated with the turn for subsequent edits. The reply clears its document references in a finally block.

[`app/src/main/java/org/teslasoft/assistant/conversation/reply/ReplyRun.kt`, lines 246–252](app/src/main/java/org/teslasoft/assistant/conversation/reply/ReplyRun.kt#L246-L252)

```kotlin

    private fun clearDocuments() {
        documentTurn?.close()
        documentTurn = null
        documentRequest = null
        documentClient = null
        documentPdfs = emptyList()
```

[`app/src/main/java/org/teslasoft/assistant/conversation/reply/ReplyRun.kt`, lines 273–275](app/src/main/java/org/teslasoft/assistant/conversation/reply/ReplyRun.kt#L273-L275)

```kotlin
                throw error
            } finally {
                clearDocuments()
```

### 2.10 Whisper and Speech Recognition

[`app/src/main/java/org/teslasoft/assistant/stt/LocalWhisperEngine.kt`, lines 154–159](app/src/main/java/org/teslasoft/assistant/stt/LocalWhisperEngine.kt#L154-L159)

```kotlin
        fun get(): LocalWhisperEngine {
            instance?.let { return it }
            return synchronized(this) {
                instance ?: LocalWhisperEngine().also { instance = it }
            }
        }
```

[`app/src/main/java/org/teslasoft/assistant/stt/LocalWhisperEngine.kt`, lines 175–177](app/src/main/java/org/teslasoft/assistant/stt/LocalWhisperEngine.kt#L175-L177)

```kotlin
    internal fun memoryFields(): String = memoryWork.fields(
        SystemClock.elapsedRealtime(), isCapturing, activeCapture?.audio?.count ?: 0, WhisperActivity.shared.searchModelHold
    )
```

[`app/src/main/java/org/teslasoft/assistant/stt/LocalWhisperEngine.kt`, line 509](app/src/main/java/org/teslasoft/assistant/stt/LocalWhisperEngine.kt#L509)

```kotlin
    fun loadedModelId(): String? = modelContext.current()?.modelId
```

The engine is a process-wide singleton. The log records no loaded Whisper model, recording, loading or decoding, a 0 ms recording buffer, no running hands-free or reply service, an unloaded embedding model, zero embedding sessions and zero embedding caches. The engine object's byte size is unmeasured.

### 2.11 Screen Counters

[`app/src/main/java/org/teslasoft/assistant/util/ResourceDiagnostics.kt`, lines 125–131](app/src/main/java/org/teslasoft/assistant/util/ResourceDiagnostics.kt#L125-L131)

```kotlin
    private val screens = WeakHashMap<Any, Boolean>()

    fun created(screen: Any) = synchronized(screens) { screens[screen] = false }

    fun destroyed(screen: Any) = synchronized(screens) {
        if (screens.containsKey(screen)) screens[screen] = true
    }
```

The weak tracker marks destruction while the callback is executing. One closed screen at that moment does not establish a leak.

[`app/src/main/java/org/teslasoft/assistant/imagegen/ImageGenerationJobRegistry.kt`, line 198](app/src/main/java/org/teslasoft/assistant/imagegen/ImageGenerationJobRegistry.kt#L198)

```kotlin
    private val listeners = HashMap<String, Listener>()
```

[`app/src/main/java/org/teslasoft/assistant/imagegen/ImageGenerationJobRegistry.kt`, line 212](app/src/main/java/org/teslasoft/assistant/imagegen/ImageGenerationJobRegistry.kt#L212)

```kotlin
        attachedScreens = listeners.size
```

[`app/src/main/java/org/teslasoft/assistant/imagegen/ImageGenerationJobRegistry.kt`, line 217](app/src/main/java/org/teslasoft/assistant/imagegen/ImageGenerationJobRegistry.kt#L217)

```kotlin
    fun attachedScreenCount(): Int = attachedScreens
```

[`app/src/main/java/org/teslasoft/assistant/util/summarizer/SummarizerControllerRegistry.kt`, line 51](app/src/main/java/org/teslasoft/assistant/util/summarizer/SummarizerControllerRegistry.kt#L51)

```kotlin
    fun attachedScreenCount(): Int = records.values.count { it.listener != null }
```

The image and summary counters measure attached listeners. The values of one do not establish the existence of two other activities.

## 3. Exact Estimated Memory Formula

### Branch Implementation

[`app/src/main/java/org/teslasoft/assistant/util/RequestCapacity.kt`, lines 98–109](app/src/main/java/org/teslasoft/assistant/util/RequestCapacity.kt#L98-L109)

```kotlin
data class RequestHeapState(
    val heapLimit: Long,
    val heapUsed: Long
) {
    companion object {
        fun current(runtime: Runtime = Runtime.getRuntime()): RequestHeapState =
            RequestHeapState(
                heapLimit = runtime.maxMemory(),
                heapUsed = runtime.totalMemory() - runtime.freeMemory()
            )
    }
}
```

[`app/src/main/java/org/teslasoft/assistant/util/RequestCapacity.kt`, line 116](app/src/main/java/org/teslasoft/assistant/util/RequestCapacity.kt#L116)

```kotlin
    const val FIXED_REQUEST_OBJECT_OVERHEAD = 1L * 1024L * 1024L
```

[`app/src/main/java/org/teslasoft/assistant/util/RequestCapacity.kt`, lines 234–267](app/src/main/java/org/teslasoft/assistant/util/RequestCapacity.kt#L234-L267)

```kotlin
    fun estimatedAdditionalMemory(
        measurement: SerializedRequestMeasurement
    ): Long {
        val characterCopies = saturatedMultiply(measurement.requestCharacters, 4L)
        return saturatedAdd(
            saturatedAdd(characterCopies, measurement.serializedUtf8Bytes),
            FIXED_REQUEST_OBJECT_OVERHEAD
        )
    }

    fun canAssemble(
        measurement: SerializedRequestMeasurement,
        heap: RequestHeapState
    ): Boolean {
        // The estimate already includes copies, encoded bytes and request overhead.
        // Compare that cost with remaining heap, without withholding a fixed share.
        return estimatedAdditionalMemory(measurement) <= heap.heapLimit - heap.heapUsed
    }

    internal data class HeapFailure(val initial: RequestHeapState, val rechecked: RequestHeapState)

    /** Off the UI thread only. As for initial sends, discard temporary allocations
     * from the previous phase before treating a low heap sample as a hard block. */
    internal fun heapFailureAfterRecheck(
        measurement: SerializedRequestMeasurement,
        sample: () -> RequestHeapState = { RequestHeapState.current() },
        reclaim: () -> Unit = { Runtime.getRuntime().gc() }
    ): HeapFailure? {
        val initial = sample()
        if (canAssemble(measurement, initial)) return null
        reclaim()
        val rechecked = sample()
        return if (canAssemble(measurement, rechecked)) null else HeapFailure(initial, rechecked)
    }
```

[`app/src/main/java/org/teslasoft/assistant/util/RequestCapacity.kt`, lines 296–300](app/src/main/java/org/teslasoft/assistant/util/RequestCapacity.kt#L296-L300)

```kotlin
    private fun saturatedMultiply(value: Long, multiplier: Long): Long =
        if (value > Long.MAX_VALUE / multiplier) Long.MAX_VALUE else value * multiplier

    private fun saturatedAdd(first: Long, second: Long): Long =
        if (first > Long.MAX_VALUE - second) Long.MAX_VALUE else first + second
```

The 4× multiplier and 1 MiB fixed overhead existed before this patch. The branch removes the separate reserve from the shared check and gives document continuations one collection request and resample after a failed heap check. Runtime.gc() does not guarantee collection.

### Native PDF Accounting

[`app/src/main/java/org/teslasoft/assistant/util/RequestCapacity.kt`, lines 220–233](app/src/main/java/org/teslasoft/assistant/util/RequestCapacity.kt#L220-L233)

```kotlin
        val base = counter.measurement()
        // Native PDFs are injected after the typed request has frozen. Count
        // their base64 plus conservative file-part/data-URL framing here so
        // heap preflight measures the request that will actually serialize.
        var extra = 0L
        for (document in payload.frozenNativeDocuments) {
            extra = saturatedAdd(extra, saturatedAdd(document.base64Characters, 256L))
        }
        return SerializedRequestMeasurement(
            requestCharacters = saturatedAdd(base.requestCharacters, extra),
            serializedUtf8Bytes = saturatedAdd(base.serializedUtf8Bytes, extra)
        )
    }
```

Each native PDF adds its Base64 character count plus 256 to both fields. Editable document text enters through message content.

### Calculation for 1,500 Characters

Let C be serialized request characters, B serialized UTF-8 bytes, H occupied managed heap and L the managed heap maximum. The estimate in bytes is **E = 4C + B + 1,048,576**. The new check accepts when **E ≤ L − H**.

| Plain ASCII text alone before escaping or framing | Bytes |
|---|---:|
| 1,500 × 4 | 6,000 |
| 1,500 UTF-8 bytes | 1,500 |
| Fixed overhead | 1,048,576 |
| Total | 1,056,076 |

**1.007152557373046875 MiB** including the overhead once. The content adds 7,500 bytes. The fixed overhead accounts for about 99.29% of this example.

For a minimal JSON example, use model `moonshotai/kimi-k2.6`, max_tokens 150000, streaming enabled, one tool message, 749 ASCII letters, two newline characters, 749 more ASCII letters, and no optional fields, tools, history or attachments. With framing and escaped newlines, the measured JSON contains 1,610 characters and 1,610 UTF-8 bytes.

| Minimal JSON example | Bytes |
|---|---:|
| 1,610 × 4 | 6,440 |
| UTF-8 representation | 1,610 |
| Fixed overhead | 1,048,576 |
| Total | 1,056,626 |

**1.0076770782470703125 MiB** for this example. The original continuation included other fields and history. Its exact size cannot be reconstructed from token counts.

### What Is Measured

[`app/src/main/java/org/teslasoft/assistant/conversation/recall/LiveConversationRecall.kt`, lines 175–188](app/src/main/java/org/teslasoft/assistant/conversation/recall/LiveConversationRecall.kt#L175-L188)

```kotlin
    fun payload(request: ChatCompletionRequest,
        nativeDocuments: List<FrozenNativeDocumentPayload> = emptyList()
    ) = FrozenChatPayload(
        model = request.model.id,
        messages = request.messages.map { RequestMessageSnapshot.freeze(when (it.role) {
            ChatRole.System -> "system"; ChatRole.User -> "user"; ChatRole.Assistant -> "assistant";
            ChatRole.Tool -> "tool"; else -> it.role.toString()
        }, it) },
        maximumResponseTokens = request.maxTokens ?: 0,
        temperature = request.temperature, topP = request.topP,
        frequencyPenalty = request.frequencyPenalty, presencePenalty = request.presencePenalty,
        seed = request.seed, logitBias = request.logitBias, nativeDocuments = nativeDocuments,
        toolDefinitions = request.tools?.let { kotlinx.serialization.json.Json.encodeToString(it) }
    )
```

[`app/src/main/java/org/teslasoft/assistant/util/RequestCapacity.kt`, lines 36–42](app/src/main/java/org/teslasoft/assistant/util/RequestCapacity.kt#L36-L42)

```kotlin
data class FrozenPayloadMessage(
    val role: String,
    val content: String,
    val parts: List<FrozenPayloadPart>? = null
) {
    val frozenParts: List<FrozenPayloadPart>? = parts?.toList()
}
```

The frozen representation lacks separate assistant tool-call arguments, tool-call IDs and provider-specific reasoning details. This is an estimate. An accepted request can still exceed available memory if the estimate omits allocations or occupancy changes.

| Reported occupancy treated as exact | Original required with reserve | Original decision | Proposed required including occupancy | Proposed decision |
|---|---:|---|---:|---|
| 176 MiB | 241.008 MiB | Accept | 177.008 MiB | Accept |
| 192 MiB | 257.008 MiB | Reject | 193.008 MiB | Accept |
| 195 MiB | 260.008 MiB | Reject | 196.008 MiB | Accept |
| 212 MiB | 277.008 MiB | Reject | 213.008 MiB | Accept |

These are arithmetic examples using the 1,056,626-byte request and a 256 MiB heap. They are not device test results.

### Independent Context Check and Proposed Failure Diagnostics

[`app/src/main/java/org/teslasoft/assistant/conversation/reply/ReplyRun.kt`, lines 521–539](app/src/main/java/org/teslasoft/assistant/conversation/reply/ReplyRun.kt#L521-L539)

```kotlin
            val capacityFailure = withContext(Dispatchers.Default) {
                val payload = LiveConversationRecall.payload(request, LiveConversationRecall.nativeDocuments(documentPdfs))
                val approxInput = (RequestCapacity.approximateInputTokens(payload)
                    as org.teslasoft.assistant.util.TokenMeasurement.Approximate).value.toLong()
                if (contextWindow != null && approxInput >= contextWindow.toLong()) {
                    return@withContext "cause=context estimatedInputTokens=$approxInput contextTokens=$contextWindow"
                }
                val measurement = RequestCapacity.measure(payload)
                RequestCapacity.heapFailureAfterRecheck(measurement)?.let { failure ->
                    val heap = failure.rechecked
                    "cause=heap usedBeforeKiB=${failure.initial.heapUsed / 1024} usedAfterKiB=${heap.heapUsed / 1024} " +
                        "limitKiB=${heap.heapLimit / 1024} remainingKiB=${(heap.heapLimit - heap.heapUsed) / 1024} " +
                        "estimatedExtraKiB=${RequestCapacity.estimatedAdditionalMemory(measurement) / 1024}"
                }
            }
            if (capacityFailure != null) {
                logDocumentFailure(app, documentStage("continuation capacity exceeded") + " $capacityFailure")
                return documentStatus(R.string.doc_context_limit, failure = true)
            }
```

The proposed diagnostics record recognized tool names and counts, plus either estimated input and context limit or the two heap readings and estimated extra memory. They omit document text, arguments and search terms. The context check remains independent. The 150,000 output setting does not enter this particular comparison. It can affect how much is returned per document read.

## 4. Origin of the Capacity Check

The local working copy contained selected files and lacked full Git history. The audit followed both parents of historical merges through GitHub and inspected the file at successive ancestors.

**Introducing commit:** [d43b0361add1c61872af340b52996f527f05c242](https://github.com/SoulPhosphor/speak-gpt/commit/d43b0361add1c61872af340b52996f527f05c242)  
**Date:** July 26, 2026 at 21:07:37 UTC, 4:07:37 PM CDT  
**Exact message:** Apply complete document capacity implementation

[RequestCapacity.kt at introduction](https://github.com/SoulPhosphor/speak-gpt/blob/d43b0361add1c61872af340b52996f527f05c242/app/src/main/java/org/teslasoft/assistant/util/RequestCapacity.kt) was added with 305 lines. The file was absent in [parent fb56d599](https://github.com/SoulPhosphor/speak-gpt/commit/fb56d599b3e8cfade411b295f8f3f26c04c4b036).

Original lines 62 and 130–150:

```kotlin
    const val FIXED_REQUEST_OBJECT_OVERHEAD = 1L * 1024L * 1024L

    fun estimatedAdditionalMemory(
        measurement: SerializedRequestMeasurement
    ): Long {
        val characterCopies = saturatedMultiply(measurement.requestCharacters, 4L)
        return saturatedAdd(
            saturatedAdd(characterCopies, measurement.serializedUtf8Bytes),
            FIXED_REQUEST_OBJECT_OVERHEAD
        )
    }

    fun canAssemble(
        measurement: SerializedRequestMeasurement,
        heap: RequestHeapState
    ): Boolean {
        val safetyReserve = maxOf(32L * 1024L * 1024L, heap.heapLimit / 4L)
        val required = saturatedAdd(
            saturatedAdd(heap.heapUsed, estimatedAdditionalMemory(measurement)),
            safetyReserve
        )
        return required <= heap.heapLimit
    }
```

The shared check, 25% reserve, 32 MiB minimum, 4× multiplier and 1 MiB overhead all appeared in that commit. The message contains no explanatory body, crash report, measurement or numerical rationale.

| Date UTC | Merge | Message |
|---|---|---|
| July 26, 2026 | [64c9f3cd](https://github.com/SoulPhosphor/speak-gpt/commit/64c9f3cd3735ca41bd9688e002083d72e59c817a) | Merge main (document capacity work) into the API endpoint editor branch |
| July 28, 2026 | [e71316e1](https://github.com/SoulPhosphor/speak-gpt/commit/e71316e1b389d28ec59a306ec7943d01ed9be3ef) | Merge Phase 3 image integration (Steps 3a-3d) |

### Later Recorded Allocation Measurements

[PR #279](https://github.com/SoulPhosphor/speak-gpt/pull/279) reported two ordinary request-construction measurements on an Android 15 x86_64 emulator with 600 stored messages plus one new message and about 940,000 text characters.

| Measurement | Run 1 | Run 2 |
|---|---:|---:|
| Allocated per request | 1.61 MB | 1.65 MB |
| Java heap peak increase | 1.72 MB | 1.76 MB |
| Heap retained by finished request | 520 KB | 548 KB |

These measurements postdate the formula. They do not establish the peak allocation of this document continuation.

## 5. Heap Configuration

[`app/src/main/AndroidManifest.xml`, lines 46–57](app/src/main/AndroidManifest.xml#L46-L57)

```xml
    <application
        android:allowBackup="false"
        android:icon="@mipmap/ic_launcher_round"
        android:label="@string/app_name"
        android:roundIcon="@mipmap/ic_launcher_round"
        android:supportsRtl="true"
        android:theme="@style/UI.Material"
        android:name=".app.MainApplication"
        android:installLocation="auto"
        android:enableOnBackInvokedCallback="true"
        android:appComponentFactory=".app.ChatStartupFactory"
        tools:replace="android:allowBackup,android:appComponentFactory"
```

| File | Result |
|---|---|
| app/src/main/AndroidManifest.xml | No android:largeHeap declaration |
| app/src/debug/AndroidManifest.xml | No android:largeHeap declaration |
| app/src/beta/AndroidManifest.xml | Absent |
| app/src/release/AndroidManifest.xml | Absent |

[`app/build.gradle`, lines 152–158](app/build.gradle#L152-L158)

```groovy
        beta {
            initWith debug
            applicationIdSuffix ".beta"
            versionNameSuffix "-beta"
            matchingFallbacks = ['debug']
            signingConfig signingConfigs.debug
        }
```

The inspected application sources are consistent with the default heap configuration. The installed APK's final merged manifest was not independently inspected.

| Limit | Source |
|---|---|
| 256 MiB | Reported Android runtime managed heap maximum |
| 64 MiB | Original application reserve on this device |
| 192 MiB | Original ceiling before request estimates |
| 1 MiB | Fixed request overhead retained on this branch |
