package org.teslasoft.assistant.preferences.memory

import android.content.ContentValues
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class PendingReviewInstrumentedTest {
    private val context:Context get()=ApplicationProvider.getApplicationContext()
    private val opened=ArrayList<Pair<MemoryStore,String>>()
    @Before fun nativeLibrary() { System.loadLibrary("sqlcipher") }
    @After fun cleanup() { opened.forEach { (s,n)->runCatching { s.close() };context.deleteDatabase(n) } }
    private fun store():MemoryStore {
        val name="review_${System.nanoTime()}.db"
        return MemoryStore.openForTest(context,name,"review-test-key".toByteArray()).also { opened.add(it to name) }
    }
    private fun record(id:String,status:String="active")=MemoryRecord(id,"global","Original $id",null,"[]",0,
        emptyList(),emptyList(),emptyList(),emptyList(),null,"[]","2026-01-01T00:00:00Z",null,status,null,
        emptyList(),emptyList(),emptyList(),title="Title $id")
    private fun companion(id: String, name: String) = CompanionRecord(
        companionId = id, currentName = name, essence = "e", relationshipNotes = null,
        memoryParticipation = "full", hardLimitsJson = "[]", appCharacterId = null,
        mirrorText = null, mirrorSyncedAt = null, modelAdaptationsJson = "[]",
        createdAt = "2026-08-04T00:00:00Z", status = "active", nameHistory = emptyList()
    )

    @Test
    fun reviewingADraftChangesItsAudienceOnlyWhenApproved() {
        val store = this.store()
        store.insertCompanion(companion("a", "Ash"))
        store.insertCompanion(companion("b", "Blue"))
        val pending = record(MemoryId.generate(MemoryId.Type.ASSOCIATIVE), "draft")
            .copy(scope = "companion", companionIds = listOf("a"))
        store.insertPendingMemory(pending, generated = true)
        val review = PendingReviewStorage(store)
        val initial = requireNotNull(review.open(pending.memoryId))
        assertEquals(CompanionSharing(), initial.edited.sharing)
        val selection = CompanionSharing("profile", "selected", listOf("b"))
        val edited = review.write(initial.copy(edited = initial.edited.copy(sharing = selection)))
        assertEquals(edited, PendingReviewStorage(store).read(pending.memoryId))
        val scope = RetrievalScope("b", null, null, null)
        assertTrue(store.activeMemoriesForScope(scope).isEmpty())
        assertEquals(CompanionSharing(), store.getMemory(pending.memoryId)!!.sharing)
        assertTrue(store.resolvePendingReview(edited, review.libraryVersion(), emptySet(), emptySet(),
            fits = { true }) is MemoryStore.ResolutionResult.Applied)
        assertEquals(selection, store.getMemory(pending.memoryId)!!.sharing)
        assertEquals(pending.memoryId, store.activeMemoriesForScope(scope).single().memoryId)
        store.deleteCompanion("b", deleteMemories = true)
        val retained = requireNotNull(store.getMemory(pending.memoryId))
        assertTrue(retained.sharing.readers.isEmpty())
        assertEquals(listOf("a"), retained.companionIds)
    }

    @Test
    fun readersGetAttributionButNeverOwnershipOrScannerAccess() {
        val store = this.store()
        store.insertCompanion(companion("a", "Ash"))
        store.insertCompanion(companion("b", "Blue"))
        store.insertCompanion(companion("c", "Cedar"))
        val card = record(MemoryId.generate(MemoryId.Type.ASSOCIATIVE)).copy(
            scope = "companion", companionIds = listOf("a"),
            content = "Ash called the user Badger during a game. The user liked it.",
            sharing = CompanionSharing("history", "selected", listOf("b")))
        store.insertMemory(card)
        fun read(id: String) = store.activeMemoriesForScope(RetrievalScope(id, null, null, null))
            .singleOrNull { it.memoryId == card.memoryId }
        assertNotNull(read("a"))
        val visible = requireNotNull(read("b"))
        val assembled = org.teslasoft.assistant.preferences.memory.enforcer.ManualMemoryPriority.assemble(visible, 1f, 1f)
        val line = org.teslasoft.assistant.preferences.memory.enforcer.PromptAssembler.renderMemoryLine(assembled)
        assertTrue(line.contains("Ash") && line.contains("shared with you") && line.contains("Badger"))
        assertNull(read("c"))
        assertEquals(listOf("a"), store.getMemory(card.memoryId)!!.companionIds)
        assertTrue(store.scannerComparableMemories(RetrievalScope("b", null, null, null)).isEmpty())
        assertTrue(store.activeMemoriesForScope(RetrievalScope("b", null, null, null), includeShared = false).isEmpty())
        assertTrue(store.activeMemoriesForScope(RetrievalScope("b", "world", null, null)).isEmpty())
        val restored = this.store()
        restored.importData(MemorySeedCodec.parse(MemorySeedCodec.serialize(store.exportData())), overwriteSingletons = true)
        assertEquals(card.sharing, restored.getMemory(card.memoryId)!!.sharing)
        store.updateMemory(card.copy(sharing = CompanionSharing("profile", "all")), null)
        store.insertCompanion(companion("future", "Fern"))
        assertTrue(read("future")!!.attribution.contains("profile"))
        assertTrue(store.activeMemoriesForScope(RetrievalScope.NONE).isEmpty())
        store.updateMemory(card.copy(sharing = CompanionSharing()), null)
        assertNull(read("b"))
        assertNull(read("future"))
        assertNotNull(read("a"))
    }

    private fun fixture():Pair<MemoryStore,PendingReview> {
        val s=store()
        listOf(record("p","draft"),record("keep"),record("retire"),record("retire2"),record("delete"),
            record("archive","archived"),record("old","superseded"),record("earlier-new")).forEach(s::insertMemory)
        s.writableDatabase.execSQL("INSERT INTO memory_supersessions(new_memory_id,old_memory_id,at) VALUES ('earlier-new','old','2026-01-02T00:00:00Z')")
        val repo=PendingReviewStorage(s)
        repo.open("p")!!
        val review=repo.includeSuggestions("p",listOf("keep","retire","retire2","delete","archive","old").map { s.getMemory(it)!! })
        return s to repo.write(review.copy(edited=review.edited.copy(content="New approved memory"),members=review.members.map {
            when(it.id) {
                "keep" -> it.copy(edited=it.edited.copy(title="Edited title",content="Edited old text",vibe="Staged full-editor note"))
                "retire","retire2" -> it.copy(decision=ReviewDecision.RETIRE)
                "delete" -> it.copy(decision=ReviewDecision.DELETE)
                "archive","old" -> it.copy(decision=ReviewDecision.CONNECT)
                else -> it
            }
        }))
    }
    private fun apply(s:MemoryStore,r:PendingReview,version:Long=PendingReviewStorage(s).libraryVersion(),deletes:Set<String> = setOf("delete"))=
        s.resolvePendingReview(r,version,emptySet(),deletes,{ true })
    @Test fun mixedSaveKeepsRetiresConnectsAndDeletesAtomicallyWithoutCascading() {
        val(s,r)=fixture()
        assertEquals("Original keep",s.getMemory("keep")!!.content)
        assertTrue(apply(s,r) is MemoryStore.ResolutionResult.Applied)
        assertEquals("active",s.getMemory("p")!!.status);assertEquals("New approved memory",s.getMemory("p")!!.content)
        assertEquals("Edited old text",s.getMemory("keep")!!.content);assertEquals("active",s.getMemory("keep")!!.status)
        assertEquals("Staged full-editor note",s.getMemory("keep")!!.vibe)
        assertEquals("superseded",s.getMemory("retire")!!.status);assertEquals("superseded",s.getMemory("retire2")!!.status)
        assertEquals("archived",s.getMemory("archive")!!.status);assertEquals("superseded",s.getMemory("old")!!.status)
        assertEquals(setOf("retire","retire2","archive","old"),s.supersededMemoryIds("p").toSet())
        assertEquals(listOf("old"),s.supersededMemoryIds("earlier-new"))
        assertEquals("2026-01-02T00:00:00Z",s.supersededAt("old"))
        assertNull(s.supersededAt("archive"))
        assertFalse("keep" in s.supersededMemoryIds("p"));assertNull(s.getMemory("delete"))
        assertNotNull(s.getMemory("earlier-new"));assertNull(PendingReviewStorage(s).read("p"))
    }
    @Test fun inactiveKeepPreservesStatusEarlierHistoryAndCreatesNoNewLink() {
        val(s,r)=fixture();val repo=PendingReviewStorage(s)
        val kept=repo.write(r.copy(members=r.members.map { it.copy(decision=ReviewDecision.KEEP) }))
        assertTrue(apply(s,kept,deletes=emptySet()) is MemoryStore.ResolutionResult.Applied)
        assertEquals("archived",s.getMemory("archive")!!.status);assertEquals("superseded",s.getMemory("old")!!.status)
        assertEquals(listOf("old"),s.supersededMemoryIds("earlier-new"));assertTrue(s.supersededMemoryIds("p").isEmpty())
    }
    @Test fun editedPendingMembersExclusionsAndExpansionSurviveClosingAndReopening() {
        val(s,r)=fixture();val repo=PendingReviewStorage(s)
        val kept=r.members.filter { it.id!="archive" }.map { it.id }.toSet()
        val changed=repo.select("p",r.revision,kept)
        val saved=repo.write(changed.copy(expanded=false))
        val name=opened.first { it.first===s }.second
        s.close()
        val reopened=MemoryStore.openForTest(context,name,"review-test-key".toByteArray()).also { opened.add(it to name) }
        val draft=PendingReviewStorage(reopened).read("p")!!
        assertEquals(saved,draft);assertTrue("archive" in draft.excluded)
        assertEquals("Original keep",reopened.getMemory("keep")!!.content)
        assertEquals(draft,PendingReviewStorage(reopened).includeSuggestions("p",listOf(reopened.getMemory("archive")!!)))
    }
    @Test fun discardLeavesEveryExistingMemoryAndItsHistoryUntouched() {
        val(s,r)=fixture()
        val before=r.members.associate { it.id to s.getMemory(it.id) }
        s.updateMemory(s.getMemory("keep")!!.copy(vibe="External edit"),null)
        val actualBefore=r.members.associate { it.id to s.getMemory(it.id) }
        assertTrue(s.discardPendingReview(r))
        assertNull(s.getMemory("p"));assertNull(PendingReviewStorage(s).read("p"))
        assertEquals(actualBefore,r.members.associate { it.id to s.getMemory(it.id) })
        assertNotEquals(before["keep"],actualBefore["keep"])
        assertEquals(listOf("old"),s.supersededMemoryIds("earlier-new"))
    }
    @Test fun everyRecordOrRelationshipChangeDuringAConfirmationRejectsTheWholeSave() {
        val mutations=listOf<(MemoryStore)->Unit>(
            { it.updateMemory(it.getMemory("keep")!!.copy(content="External edit"),null) },
            { it.setMemoryStatus("retire","archived",null) },
            { it.setMemoryStatus("old","active",null) },
            { it.deleteMemory("delete") },
            { it.updateMemory(it.getMemory("p")!!.copy(title="External Pending edit"),null) },
            { it.writableDatabase.execSQL("DELETE FROM memory_supersessions WHERE old_memory_id = 'old'") },
            { it.setMemoryStatus("retire","archived",null);it.setMemoryStatus("retire","active",null) }
        )
        mutations.forEach { mutate ->
            val(s,r)=fixture();val version=PendingReviewStorage(s).libraryVersion();mutate(s)
            val before=s.exportData().memories.associateBy { it.memoryId }
            assertTrue(apply(s,r,version) is MemoryStore.ResolutionResult.StaleSelection)
            assertEquals(before,s.exportData().memories.associateBy { it.memoryId })
            assertEquals("draft",s.getMemory("p")!!.status)
        }
    }
    @Test fun changedDraftMissingDeleteConfirmationAndOversizedInputCannotPartiallyCommit() {
        val(s,r)=fixture();val repo=PendingReviewStorage(s)
        assertTrue(apply(s,r,deletes=emptySet()) is MemoryStore.ResolutionResult.StaleSelection)
        val version=repo.libraryVersion()
        try { s.resolvePendingReview(r,version,emptySet(),setOf("delete"),{ it.memoryId!="keep" });fail("must reject input") } catch(_:IllegalArgumentException) { }
        assertEquals("draft",s.getMemory("p")!!.status);assertEquals("Original keep",s.getMemory("keep")!!.content)
        repo.write(r.copy(expanded=false))
        assertTrue(apply(s,r) is MemoryStore.ResolutionResult.StaleSelection)
        assertNotNull(s.getMemory("delete"))
    }
    @Test fun aSqlFailureAfterEarlierWritesRollsBackTheEntireReview() {
        val(s,r)=fixture()
        s.writableDatabase.execSQL("CREATE TRIGGER fail_retirement BEFORE UPDATE OF status ON memories WHEN NEW.memory_id = 'retire' AND NEW.status = 'superseded' BEGIN SELECT RAISE(ABORT,'injected review failure'); END")
        val version=PendingReviewStorage(s).libraryVersion()
        try { apply(s,r,version);fail("must roll back") } catch(_:Exception) { }
        assertEquals("draft",s.getMemory("p")!!.status);assertEquals("Original p",s.getMemory("p")!!.content)
        assertEquals("Original keep",s.getMemory("keep")!!.content);assertNotNull(s.getMemory("delete"))
        assertTrue(s.supersededMemoryIds("p").isEmpty());assertEquals(r,PendingReviewStorage(s).read("p"))
    }
    @Test fun titleAndFullTextSearchReachPastOneThousandRecordsAndLiteralWildcards() {
        val s=store();val db=s.writableDatabase
        db.beginTransaction()
        try {
            (0..1025).forEach { i -> s.insertMemory(record("m%04d".format(i)).copy(title="Title $i",content=if(i==1025)"100%_literal Needle in full text" else "Body $i")) }
            s.insertMemory(record("p","draft"));db.setTransactionSuccessful()
        } finally { db.endTransaction() }
        val repo=PendingReviewStorage(s)
        assertEquals("m1025",repo.page("Title 1025",null,null,null).single().memoryId)
        assertEquals("m1025",repo.page("100%_literal",null,null,null).single().memoryId)
        val all=ArrayList<MemoryRecord>();var after:String?=null
        do { val page=repo.page("",null,null,after);all.addAll(page);after=page.lastOrNull()?.memoryId } while(page.size==40)
        assertEquals(1026,all.size);assertEquals(1026,all.map { it.memoryId }.distinct().size)
        val parent=repo.open("p")!!
        val selected=repo.select("p",parent.revision,all.map { it.memoryId }.toSet())
        assertEquals(1026,selected.members.size);assertEquals(1026,repo.read("p")!!.members.size)
        // Each association has its own SQL row, avoiding CursorWindow-sized monolithic JSON.
        assertTrue(s.readableDatabase.rawQuery("SELECT length(draft_json) FROM pending_memory_reviews",emptyArray<String>()).use { it.moveToFirst();it.getInt(0)<10000 })
    }
    @Test fun exactInactiveConflictsRemainDetectedAfterTheUserExcludesTheirCards() {
        val s=store();s.insertMemory(record("p","draft"));s.insertMemory(record("inactive","archived").copy(content="Original p"))
        val repo=PendingReviewStorage(s);repo.open("p")!!
        val included=repo.includeSuggestions("p",listOf(s.getMemory("inactive")!!))
        val excluded=repo.select("p",included.revision,emptySet())
        assertTrue(repo.includeSuggestions("p",listOf(s.getMemory("inactive")!!)).members.isEmpty())
        assertEquals(MemoryMatch.Relation.EXACT_INACTIVE,s.deterministicMatchesForReview(excluded.edited).single().relation)
        assertTrue(s.resolvePendingReview(excluded,repo.libraryVersion(),emptySet(),emptySet(),{true}) is MemoryStore.ResolutionResult.StaleSelection)
        assertEquals("draft",s.getMemory("p")!!.status)
        assertTrue(s.resolvePendingReview(excluded,repo.libraryVersion(),setOf("inactive"),emptySet(),{true}) is MemoryStore.ResolutionResult.Applied)
        assertEquals("archived",s.getMemory("inactive")!!.status)
    }
    @Test fun portableSnapshotsAndReadableBackupsCarryDraftsWithoutApplyingThem() {
        val(s,r)=fixture()
        val portable=s.exportPortableRows(MemoryPortableGroup.MEMORIES)
        assertTrue(s.replacePortableRows(MemoryPortableGroup.MEMORIES,portable))
        assertEquals(r,PendingReviewStorage(s).read("p"))
        val encoded=MemorySeedCodec.serialize(s.exportData())
        val restored=store();restored.importData(MemorySeedCodec.parse(encoded),true)
        val imported=PendingReviewStorage(restored).all().single()
        assertEquals(r.edited.content,imported.edited.content)
        assertEquals(r.members.map { it.decision },imported.members.map { it.decision })
        assertEquals("draft",restored.getMemory(imported.id)!!.status)
        val earlier=restored.exportData().memories.first { it.title == "Title earlier-new" }
        val older=restored.exportData().memories.first { it.title == "Title old" }
        assertEquals(listOf(older.memoryId),restored.supersededMemoryIds(earlier.memoryId))
        assertEquals("2026-01-02T00:00:00Z",restored.supersededAt(older.memoryId))
        assertEquals("Original keep",restored.getMemory(imported.members.first { it.original.title=="Title keep" }.id)!!.content)
    }
    @Test fun additiveUpgradeFromVersion38KeepsOriginalRecordsAndCreatesEmptyDraftTables() {
        val s=store();s.insertMemory(record("original"))
        val db=s.writableDatabase
        val triggers=db.rawQuery("SELECT name FROM sqlite_master WHERE type='trigger' AND name LIKE 'review_%'",emptyArray<String>()).use { c -> buildList { while(c.moveToNext())add(c.getString(0)) } }
        triggers.forEach { db.execSQL("DROP TRIGGER $it") }
        listOf("pending_review_members","pending_review_exclusions","pending_review_pickers","pending_memory_reviews").forEach { db.execSQL("DROP TABLE $it") }
        val currentVersion = db.removeRuleBooksForUpgradeTest()
        db.version=38
        val name=opened.first { it.first===s }.second;s.close()
        val reopened=MemoryStore.openForTest(context,name,"review-test-key".toByteArray()).also { opened.add(it to name) }
        assertEquals("Original original",reopened.getMemory("original")!!.content)
        assertEquals(currentVersion, reopened.readableDatabase.version);assertTrue(PendingReviewStorage(reopened).all().isEmpty())
    }
    @Test fun aDerivedHintChangedDuringConfirmationIsValidatedFromTheActualCommitRecord() {
        val s=store();val p=record("p","draft").copy(embeddingText="small document")
        s.insertMemory(p);val reviews=PendingReviewStorage(s);val shown=reviews.open("p")!!
        val version=reviews.libraryVersion()
        s.writableDatabase.update("memories",ContentValues().apply { put("embedding_text","over reading limit") },"memory_id = ?",arrayOf("p"))
        assertEquals(version,reviews.libraryVersion())
        var measuredCurrent=false
        try {
            s.resolvePendingReview(shown,version,emptySet(),emptySet(),fits={ current ->
                measuredCurrent=current.embeddingText == "over reading limit"
                false
            })
            fail("current document must be refused")
        } catch(_:IllegalArgumentException) { }
        assertTrue(measuredCurrent);assertEquals("draft",s.getMemory("p")!!.status)
        assertEquals("over reading limit",s.getMemory("p")!!.embeddingText)
        assertEquals(shown,reviews.read("p"))
    }

    @Test fun scanSourceSnapshotSurvivesApprovalEditingAndBothBackupFormats() {
        val s=store()
        val pending=record("scanned","draft")
        val source=MemorySourceRules.conversationOnly("scan-source",pending.memoryId,"chat-id",
            "2026-12-06T12:00:00Z", scannerModel="scan-model",scannedAt="2026-12-05T12:00:00Z",
            conversationName="Scanned Conversation",conversationStartedAt="2026-11-01T12:00:00Z",
            conversationEndedAt="2026-12-04T12:00:00Z")
        // The scanner files sources in the same transaction as the Pending row.
        s.insertMemory(pending)
        s.writableDatabase.delete("memory_sources","memory_id = ?",arrayOf(pending.memoryId))
        val values=ContentValues().apply {
            put("source_id",source.sourceId);put("memory_id",source.memoryId);put("kind",source.kind)
            put("chat_id",source.chatId);put("attached_at",source.attachedAt);put("attached_by",source.attachedBy)
            put("scanner_model",source.scannerModel);put("scanned_at",source.scannedAt)
            put("conversation_name",source.conversationName);put("conversation_started_at",source.conversationStartedAt)
            put("conversation_ended_at",source.conversationEndedAt)
        }
        s.writableDatabase.insertOrThrow("memory_sources",null,values)
        val repo=PendingReviewStorage(s);val review=repo.open(pending.memoryId)!!
        assertTrue(s.resolvePendingReview(review,repo.libraryVersion(),emptySet(),emptySet(),{true}) is MemoryStore.ResolutionResult.Applied)
        assertEquals("active",s.getMemory(pending.memoryId)!!.status)
        s.updateMemory(s.getMemory(pending.memoryId)!!.copy(title="Edited after approval"),null)
        assertEquals(listOf(source),s.memorySources(pending.memoryId))
        val portable=s.exportPortableRows(MemoryPortableGroup.MEMORIES)
        assertTrue(s.replacePortableRows(MemoryPortableGroup.MEMORIES,portable))
        assertEquals(listOf(source),s.memorySources(pending.memoryId))
        val restored=store();restored.importData(MemorySeedCodec.parse(MemorySeedCodec.serialize(s.exportData())),true)
        val imported=restored.exportData().memories.single()
        assertEquals("active",imported.status)
        assertEquals(source.copy(memoryId=imported.memoryId),imported.sources.single())
    }
    @Test fun upgradeFrom39PreservesSourceRowsAndAddsNullableScanSnapshotColumns() {
        val s=store();s.insertMemory(record("hand-entry"))
        s.insertPendingMemory(record("older-generated","draft"),generated=true)
        val before=s.memorySources("hand-entry").single()
        // Rebuild the actual v39 shape, retaining the source entry.
        val db=s.writableDatabase
        db.execSQL("ALTER TABLE memory_sources RENAME TO memory_sources_new")
        db.execSQL("CREATE TABLE memory_sources AS SELECT source_id,memory_id,kind,chat_id,message_id,speaker,speaker_name,speaker_profile_kind,speaker_profile_id,glamour_id,glamour_name,stated_at,attached_at,attached_by FROM memory_sources_new")
        db.execSQL("DROP TABLE memory_sources_new")
        val currentVersion = db.removeRuleBooksForUpgradeTest()
        db.version=39
        val name=opened.first { it.first===s }.second;s.close()
        val reopened=MemoryStore.openForTest(context,name,"review-test-key".toByteArray()).also { opened.add(it to name) }
        assertEquals(currentVersion, reopened.readableDatabase.version)
        assertEquals(listOf(before),reopened.memorySources("hand-entry"))
        assertEquals("Original hand-entry",reopened.getMemory("hand-entry")!!.content)
        val generated=reopened.memorySources("older-generated").single()
        assertEquals(MemorySource.ATTACHED_MEMORY_ASSISTANT,generated.attachedBy)
        assertNull(generated.chatId);assertNull(generated.scannerModel)
        reopened.setMemoryStatus("older-generated","active",null)
        assertEquals(listOf(generated),reopened.memorySources("older-generated"))
    }


    @Test fun transferQueuesDraftsAndPreservesTheirSourceOnApproval() {
        val store = store()
        val file = java.io.File.createTempFile("transfer",".json",context.cacheDir)
        try {
            file.writeText("""{"format":"speakgpt-memory-transfer","version":1,"memories":[
                {"content":"Example text","scope":"global","status":"active"},
                {"content":"example   text","scope":"global"},
                {"content":"Other text","scope":"companion","target_names":["Unknown"]},
                {"content":"","scope":"global"}
            ]}""")
            val uri = android.net.Uri.fromFile(file)
            val plan = MemoryTransfer.preview(context,uri,store)
            assertEquals(1,plan.report.duplicates)
            assertEquals(2,plan.report.errors.size)
            assertEquals(0,store.countDrafts())
            MemoryTransfer.save(store,plan)
            val pending = store.draftMemories().single()
            assertEquals("draft",pending.status)
            assertTrue(MemoryTransfer.stamps(store).getValue(pending.memoryId).imported)
            val report = requireNotNull(MemoryTransfer.report(store))
            assertEquals(listOf(3,4),report.errors.map { it.index })
            val export = java.io.StringWriter()
            MemoryTransfer.exportInvalid(store,report,export)
            assertEquals(2,org.json.JSONObject(export.toString()).getJSONArray("memories").length())
            val drafts = PendingReviewStorage(store)
            val review = requireNotNull(drafts.open(pending.memoryId))
            assertTrue(store.resolvePendingReview(review,drafts.libraryVersion(),emptySet(),emptySet(),
                fits={ true }) is MemoryStore.ResolutionResult.Applied)
            MemoryTransfer.clear(store,report.date)
            assertNull(MemoryTransfer.report(store))
            assertEquals("active",store.getMemory(pending.memoryId)?.status)
            assertEquals(MemorySource.KIND_IMPORT, store.memorySources(pending.memoryId).single().kind)
            assertEquals(2,MemoryTransfer.preview(context,uri,store).report.duplicates)
        } finally { file.delete() }
    }
}
