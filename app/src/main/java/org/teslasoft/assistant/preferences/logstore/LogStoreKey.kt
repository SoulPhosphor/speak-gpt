/**************************************************************************
 * Copyright (c) 2023-2026 Dmytro Ostapenko. All rights reserved.
 * Licensed under the Apache License, Version 2.0.
 **************************************************************************/
package org.teslasoft.assistant.preferences.logstore

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyPermanentlyInvalidatedException
import android.security.keystore.KeyProperties
import androidx.security.crypto.MasterKey
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.security.KeyStore
import java.security.SecureRandom
import java.security.UnrecoverableKeyException
import javax.crypto.AEADBadTagException
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * The key the diagnostic logs are encrypted with: a random AES-256 key kept
 * in two copies. The primary copy, [file], is locked by the app's Android
 * Keystore master key, the same key that protected the logs before; the
 * backup copy, [backupFile], by a separate Keystore key used only for it, so
 * losing either file or either Keystore key alone loses no log. Neither
 * Keystore key needs the lock screen or a fingerprint, so neither is ever
 * invalidated by a change to them.
 *
 * Each copy is written once in one step (complete file, synced, then put in
 * place) and marked read-only; it is written again only to repair it from the
 * other copy. [LogKeyRecovery] decides which copy is used and what is
 * repaired; a missing primary is never replaced by a new key while the backup
 * can be read.
 *
 * The key is read once per process and kept in memory, so an entry is
 * encrypted without a Keystore call.
 */
internal class LogStoreKey(
    private val context: Context,
    private val file: File,
    private val backupFile: File,
    private val logsExist: () -> Boolean,
    private val quarantine: () -> Boolean,
    private val report: (String) -> Unit
) {
    private val lock = Any()
    @Volatile private var loaded: SecretKey? = null

    fun get(): SecretKey? {
        loaded?.let { return it }
        var note: String? = null
        val key = synchronized(lock) {
            loaded ?: try {
                LogKeyRecovery(
                    SealedCopy("primary", file, ::masterKey),
                    SealedCopy("backup", backupFile, ::backupKey),
                    logsExist, quarantine,
                    newKey = { ByteArray(KEY_BYTES).also(SecureRandom()::nextBytes) },
                    report = { note = it }
                ).resolve()?.let { SecretKeySpec(it, "AES") }?.also { loaded = it }
            } catch (_: Exception) { null }
        }
        // Outside the lock: writing the note uses the key again.
        note?.let { try { report(it) } catch (_: Exception) { } }
        return key
    }

    @Suppress("UNUSED_PARAMETER")
    private fun masterKey(create: Boolean): SecretKey? {
        // Building it makes sure the app's master key exists, as the old storage did.
        MasterKey.Builder(context).setKeyScheme(MasterKey.KeyScheme.AES256_GCM).build()
        return keyStore().getKey(MasterKey.DEFAULT_MASTER_KEY_ALIAS, null) as? SecretKey
    }

    /** The backup's own Keystore key; made only when a backup is written. */
    private fun backupKey(create: Boolean): SecretKey? {
        (keyStore().getKey(BACKUP_ALIAS, null) as? SecretKey)?.let { return it }
        if (!create) return null
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEY_STORE)
        generator.init(
            KeyGenParameterSpec.Builder(BACKUP_ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(KEY_BYTES * 8)
                .setUserAuthenticationRequired(false)
                .build()
        )
        return generator.generateKey()
    }

    private fun keyStore(): KeyStore = KeyStore.getInstance(ANDROID_KEY_STORE).apply { load(null) }

    /** One stored copy: version byte, nonce, then the sealed key. */
    private class SealedCopy(
        override val name: String,
        private val file: File,
        private val keystoreKey: (create: Boolean) -> SecretKey?
    ) : LogKeyRecovery.KeyCopy {

        override fun read(): LogKeyRecovery.CopyRead {
            if (!file.exists()) return LogKeyRecovery.CopyRead.Missing
            val bytes = try { file.readBytes() } catch (e: IOException) { return notNow(e) }
            if (bytes.size <= 1 + NONCE_BYTES || bytes[0] != VERSION) {
                return LogKeyRecovery.CopyRead.Unreadable("the file is damaged")
            }
            return try {
                val key = keystoreKey(false) ?: return LogKeyRecovery.CopyRead.Unreadable("its Keystore key is gone")
                val cipher = Cipher.getInstance(TRANSFORMATION)
                cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(TAG_BITS, bytes, 1, NONCE_BYTES))
                val raw = cipher.doFinal(bytes, 1 + NONCE_BYTES, bytes.size - 1 - NONCE_BYTES)
                if (raw.size == KEY_BYTES) LogKeyRecovery.CopyRead.Readable(raw)
                else LogKeyRecovery.CopyRead.Unreadable("the file is damaged")
            } catch (e: Exception) {
                when (e) {
                    is AEADBadTagException, is KeyPermanentlyInvalidatedException, is UnrecoverableKeyException ->
                        LogKeyRecovery.CopyRead.Unreadable(e.javaClass.simpleName)
                    else -> notNow(e)
                }
            }
        }

        override fun write(raw: ByteArray) {
            val key = checkNotNull(keystoreKey(true)) { "no Keystore key" }
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.ENCRYPT_MODE, key)
            val sealed = cipher.doFinal(raw)
            val nonce = cipher.iv
            check(nonce.size == NONCE_BYTES) { "unexpected nonce size" }
            file.parentFile?.mkdirs()
            val temp = File(file.parentFile, file.name + ".tmp")
            temp.delete()
            FileOutputStream(temp).use { out ->
                out.write(byteArrayOf(VERSION)); out.write(nonce); out.write(sealed)
                out.flush(); out.fd.sync()
            }
            // Replacing works on a read-only copy: only the folder must be writable.
            check(temp.renameTo(file)) { "the log key could not be saved" }
            file.setReadOnly()
        }

        private fun notNow(e: Exception) = LogKeyRecovery.CopyRead.NotNow(e.javaClass.simpleName)
    }

    private companion object {
        const val ANDROID_KEY_STORE = "AndroidKeyStore"
        const val BACKUP_ALIAS = "diagnostic_log_key_backup"
        const val TRANSFORMATION = "AES/GCM/NoPadding"
        const val VERSION: Byte = 1
        const val NONCE_BYTES = 12
        const val TAG_BITS = 128
        const val KEY_BYTES = 32
    }
}
