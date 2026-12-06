package org.teslasoft.assistant.ui.chat

import android.content.ClipData
import android.content.Intent
import android.net.Uri
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.ConscryptMode

@RunWith(RobolectricTestRunner::class)
@ConscryptMode(ConscryptMode.Mode.OFF)
@Config(manifest = Config.NONE, application = android.app.Application::class, sdk = [36])
class PickedFilesTest {
    private val a = Uri.parse("content://picker/a")
    private val b = Uri.parse("content://picker/b")
    private val c = Uri.parse("content://picker/c")

    @Test
    fun severalPickedFilesComeBackInTheOrderPickedEachOnce() {
        val clip = ClipData.newRawUri("", b).apply {
            addItem(ClipData.Item(a))
            addItem(ClipData.Item(c))
            addItem(ClipData.Item(a))
        }
        assertEquals(listOf(b, a, c), PickedFiles.uris(Intent().apply { clipData = clip }))
    }

    @Test
    fun oneOrNoPickedFile() {
        assertEquals(listOf(a), PickedFiles.uris(Intent().setData(a)))
        assertEquals(emptyList<Uri>(), PickedFiles.uris(Intent()))
        assertEquals(emptyList<Uri>(), PickedFiles.uris(null))
    }
}
