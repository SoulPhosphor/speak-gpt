package org.teslasoft.assistant.preferences.backup.portable

import android.content.Context
import java.io.File
import org.teslasoft.assistant.preferences.backup.DurableRecoveryFileOps
import org.teslasoft.assistant.preferences.includes.PdfAttachmentStore

/** A PDF restore replaces the existing tree. Preserve even unlisted originals and
 * refuse a missing or changed staged file before deleting anything live. */
internal object LegacyRestoreAssets {
    private fun live(context: Context) = context.getExternalFilesDir(PdfAttachmentStore.ROOT)
        ?: File(context.filesDir, PdfAttachmentStore.ROOT)

    private fun files(root: File): List<File> = checkNotNull(root.listFiles()).filter { it.isDirectory }
        .flatMap { dir -> checkNotNull(dir.listFiles()).filter { it.isFile && it.extension == "pdf" } }

    private fun inventory(root: File): String = files(root).sortedBy { it.path }.joinToString("\n") {
        val path = it.relativeTo(root).path
        check('\n' !in path)
        PdfAttachmentPortableBackup.sha256(it) + " " + path
    }

    private fun receipt(root: File) = File(root.parentFile, root.name + ".sha256")

    fun seal(root: File) {
        check(root.isDirectory)
        check(DurableRecoveryFileOps.syncDirectory(root))
        check(DurableRecoveryFileOps.writeAtomic(receipt(root), inventory(root).toByteArray()))
    }

    fun preserve(context: Context, root: File) {
        val source = live(context)
        if (source.exists()) {
            for (file in files(source)) {
                val target = File(root, file.relativeTo(source).path)
                if (!target.exists()) check(DurableRecoveryFileOps.copyAndSync(file, target))
            }
            check(inventory(root) == inventory(source))
        }
        seal(root)
    }

    fun verify(root: File) {
        check(receipt(root).readText() == inventory(root))
    }

    fun verifyOriginals(context: Context, root: File) {
        verify(root)
        val current = live(context)
        check(inventory(root) == if (current.exists()) inventory(current) else "")
    }

    fun install(context: Context, root: File): Boolean {
        if (!PdfAttachmentStore.replaceAllFromStaging(context, root)) return false
        val destination = live(context)
        return inventory(root) == inventory(destination) && files(destination).all {
            DurableRecoveryFileOps.syncFile(it) && DurableRecoveryFileOps.syncAttachmentPath(it)
        }
    }
}
