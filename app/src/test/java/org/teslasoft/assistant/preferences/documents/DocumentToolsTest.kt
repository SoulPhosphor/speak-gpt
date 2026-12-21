package org.teslasoft.assistant.preferences.documents

import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.*
import com.aallam.openai.api.chat.*
import com.aallam.openai.api.model.ModelId
import org.junit.Assert.*
import org.junit.Test

class DocumentToolsTest {
    @Test fun schemasRemainStableAndDetachedDataIsAbsent() {
        val first = DocumentSummary("id1","title-one",1,DocumentAccess.AVAILABLE,0,DocumentAuthor.USER)
        val hidden = first.copy(id="id0",title="private",access=DocumentAccess.DETACHED)
        val tools = DocumentTools(true,true,true,false,false)
        val before = Json.encodeToString(tools.definitions)
        val after = Json.encodeToString(tools.copy().definitions)
        assertEquals(before, after)
        assertFalse(before.contains(first.title))
        assertEquals(1, Regex("Use Markdown").findAll(before).count())
        val data = Json.encodeToString(DocumentTools.descriptors(listOf(first,hidden)))
        assertFalse(data.contains("private"))
        assertFalse(data.contains("id0"))
        assertNull(DocumentTools.descriptors(listOf(hidden)))
        assertFalse(Json.encodeToString(DocumentTools(false,true,false,false,false).definitions).contains("Use Markdown"))
    }

    @Test fun stableSerializedPrefixAndScopedEdits() {
        val original = DocumentSummary("a", "first", 1, DocumentAccess.AVAILABLE, 0, DocumentAuthor.USER)
        val tools = DocumentTools(true,true,true,false,false)
        fun request(item: DocumentSummary) = ChatCompletionRequest(
            model = ModelId("fixture"),
            messages = listOf(ChatMessage(ChatRole.System, "persona"), ChatMessage(ChatRole.User,"history"),
                ChatMessage(ChatRole.Assistant, "answer"), checkNotNull(DocumentTools.descriptors(listOf(item))),
                ChatMessage(ChatRole.User, "latest")), tools = tools.definitions
        )
        val a = request(original)
        val b = request(original.copy(title = "second", revision = 2))
        val before = Json.encodeToString(a)
        val after = Json.encodeToString(b)
        assertTrue(before.commonPrefixWith(after).length > before.indexOf("Document data"))
        assertEquals(Json.encodeToString(a.tools), Json.encodeToString(b.tools))
        assertTrue(before.indexOf("answer") < before.indexOf("Document data"))
        assertTrue(before.indexOf("Document data") < before.indexOf("latest"))
        val scoped = DocumentPassages()
        val source = "private\n\nWolf {.center}\n\nFooter"
        val read = scoped.read(source, 3, 1)
        assertFalse(read.contains("private"))
        assertFalse(read.contains("Footer"))
        val changes = Json.parseToJsonElement("""[{"passage":"p3","expected":"Wolf {.center}","replacement":"Owl"}]""").jsonArray
        assertEquals(source.replace("Wolf", "Owl"), scoped.apply(source, changes))
        assertTrue(runCatching { DocumentPassages().apply(source, changes) }.isFailure)
        assertTrue(runCatching { scoped.apply(source.replace("Wolf","Dog"),changes) }.isFailure)
        assertTrue(runCatching { scoped.apply(source,JsonArray(changes + changes)) }.isFailure)
    }
}
