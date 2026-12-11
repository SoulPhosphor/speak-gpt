package org.teslasoft.assistant.preferences.memory

import org.junit.Assert.*
import org.junit.Test

class PendingReviewTest {
    private fun memory(id:String,status:String="active")=MemoryRecord(id,"global","Complete $id","derived","[\"tag\"]",2,
        emptyList(),emptyList(),emptyList(),emptyList(),null,"[]","2026-01-01T00:00:00Z",null,status,null,
        emptyList(),emptyList(),emptyList(),typeId="custom-type",title="Title $id",vibe="Vibe")
    @Test fun codecRetainsAllDraftFieldsDecisionsPlacementAndExclusions() {
        val p=memory("p","draft").copy(suggestedCardType="world",suggestedCardId="world-a",suggestedSection="facts")
        val statuses=listOf("active","archived","superseded")
        val members=statuses.mapIndexed { i,status ->
            val m=memory("m$i",status)
            ReviewMember(m,m.copy(title="Edited $i",vibe="Other field",content="Entire edited text $i"),
                if(i==0)ReviewDecision.RETIRE else ReviewDecision.CONNECT,ReviewOrigin.SCANNER,"existing history")
        }
        val original=PendingReview(p,p.copy(content="Edited Pending"),members,mapOf("excluded" to "stamp"),false,42,"parent links")
        val decoded=PendingReviewCodec.decode(PendingReviewCodec.encode(original))
        assertEquals(original,decoded)
        assertEquals(PendingReview.fingerprint(p),PendingReview.fingerprint(decoded.original))
    }
    @Test fun restoreOnlyChangesTitleAndContent() {
        val original=memory("m")
        val member=ReviewMember(original,original.copy(title="Draft",content="Draft",vibe="Preserve",importance=-2),ReviewDecision.DELETE)
        val restored=member.restoreText()
        assertFalse(restored.textChanged);assertEquals("Preserve",restored.edited.vibe)
        assertEquals(-2,restored.edited.importance);assertEquals(ReviewDecision.DELETE,restored.decision)
    }
    @Test fun mixedSelectionPreservesDraftsAndExcludesScannerSuggestions() {
        val one=ReviewMember(memory("one"),decision=ReviewDecision.RETIRE,origin=ReviewOrigin.SCANNER)
        val two=ReviewMember(memory("two"),memory("two").copy(vibe="Draft"),ReviewDecision.DELETE)
        val third=ReviewMember(memory("three"))
        val review=PendingReview(memory("p","draft"),members=listOf(one,two),expanded=false)
        val selected=review.withSelection(linkedSetOf("two","three"),mapOf("three" to third))
        assertEquals(two,selected.members.first());assertTrue(selected.expanded)
        assertTrue("one" in selected.excluded);assertEquals(ReviewDecision.KEEP,selected.members.last().decision)
        assertTrue(selected.withSelection(emptySet(),emptyMap()).members.isEmpty())
    }
    @Test fun selectionHasNoFiveItemCeilingAndDoesNotDependOnVisibleResults() {
        val initial=(0..1010).map { "m$it" }.toSet()
        var selection=ReviewSelection(initial)
        assertFalse(selection.changed)
        selection=selection.toggle("m900").toggle("new")
        assertTrue(selection.updating);assertEquals(setOf("new"),selection.additions)
        assertEquals(setOf("m900"),selection.removals)
        assertEquals(1011,selection.selected.size)
        assertFalse(selection.toggle("new").toggle("m900").changed)
    }
    @Test fun restoredSameIdAndArchiveReturnAreDifferentSourceVersions() {
        val original=memory("m")
        assertNotEquals(PendingReview.fingerprint(original),PendingReview.fingerprint(original.copy(createdAt="2026-02-01T00:00:00Z")))
        assertNotEquals(PendingReview.fingerprint(original),PendingReview.fingerprint(original.copy(updatedAt="2026-02-01T00:00:00Z")))
        assertEquals(PendingReview.fingerprint(original),PendingReview.fingerprint(original.copy(embeddingText="new derived search text")))
        assertEquals(ReviewDecision.RETIRE,ReviewMember(original).middleDecision)
        assertEquals(ReviewDecision.CONNECT,ReviewMember(original.copy(status="superseded")).middleDecision)
    }
    @Test fun stagedComparisonsUseTheSameSourceTextAsTheCommittedIndex() {
        val original=memory("p","draft")
        assertEquals("derived",PendingReview(original,original.copy(title="Retitled")).comparison.embeddingText)
        assertNull(PendingReview(original,original.copy(content="Corrected wording")).comparison.embeddingText)
        assertNull(PendingReview(original,original.copy(tagsJson="[\"new tag\"]")).comparison.embeddingText)
        assertEquals(original,PendingReview(original).comparison)
    }

}
