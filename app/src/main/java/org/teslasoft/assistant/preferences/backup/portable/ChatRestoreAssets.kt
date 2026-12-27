package org.teslasoft.assistant.preferences.backup.portable

import android.content.Context
import java.io.File
import java.nio.file.Files
import org.teslasoft.assistant.preferences.backup.DurableRecoveryFileOps
import org.teslasoft.assistant.preferences.includes.PdfAttachmentStore
import org.teslasoft.assistant.preferences.includes.ImageImporter

/** Immutable, content-addressed files must exist before chats can point to them.
 * Never overwrite an original, including when repairing a damaged database. */
internal class ChatRestoreAssets(artifacts: List<PortablePackage.ValidatedArtifact>) {
    private val pdfs = checkNotNull(PdfAttachmentPortableBackup.prepareRestore(artifacts))
    private val images = checkNotNull(ResponseGroupAttachmentBackup.prepareImages(artifacts))

    fun install(context: Context, stage: ChatDatabaseRestoreStage.Prepared) {
        for (ref in stage.pdfs) {
            val source = checkNotNull(pdfs[ref.hash])
            val target = checkNotNull(PdfAttachmentStore.pdfFile(context, ref.chatId, ref.hash))
            publish(source, target) { it.length() == ref.byteSize && PdfAttachmentPortableBackup.sha256(it) == ref.hash }
        }
        for ((id, ref) in stage.images) {
            val source = checkNotNull(images[ref.fileName])
            val dir = ImageImporter.chatImagesDir(context, id)
            val target = File(dir, ref.fileName)
            check(target.canonicalFile.parentFile == dir.canonicalFile)
            publish(source, target) { ResponseGroupAttachmentBackup.matches(it, ref) }
        }
    }

    companion object {
        internal fun publish(source: File, target: File, matches: (File) -> Boolean) {
            if (target.exists()) {
                check(target.isFile && matches(target) && DurableRecoveryFileOps.syncAttachmentPath(target))
                return
            }
            val temp = File.createTempFile("restoring-", ".tmp", target.parentFile)
            try {
                check(DurableRecoveryFileOps.copyAndSync(source, temp) && matches(temp))
                Files.move(temp.toPath(), target.toPath())
                check(matches(target) && DurableRecoveryFileOps.syncAttachmentPath(target))
            } finally { temp.delete() }
        }
    }
}
