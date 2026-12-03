/**************************************************************************
 * Copyright (c) 2023-2026 Dmytro Ostapenko. All rights reserved.
 * Licensed under the Apache License, Version 2.0.
 **************************************************************************/
package org.teslasoft.assistant.preferences.logstore

import android.content.Context
import androidx.security.crypto.MasterKey
import java.io.File
import java.io.FileOutputStream
import java.security.KeyStore
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * The key the diagnostic logs are encrypted with: a random AES-256 key kept
 * in [file], itself encrypted by the app's Android Keystore master key, the
 * same key that protected the logs before. It is read once per process and
 * kept in memory, so an entry is encrypted without a Keystore call.
 *
 * A key file that cannot be read (its Keystore key is gone or the file is
 * damaged) is never replaced: the logs then read as unavailable and nothing is
 * written, as when the old encrypted log storage could not be opened.
 */
internal class LogStoreKey(private val context: Context, private val file: File) {
    private val lock = Any()
    @Volatile private var loaded: SecretKey? = null

    fun get(): SecretKey? {
        loaded?.let { return it }
        return synchronized(lock) {
            loaded ?: try { (if (file.exists()) unwrap() else create())?.also { loaded = it } } catch (_: Exception) { null }
        }
    }

    private fun masterKey(): SecretKey {
        // Building it makes sure the app's master key exists, as the old storage did.
        MasterKey.Builder(context).setKeyScheme(MasterKey.KeyScheme.AES256_GCM).build()
        val store = KeyStore.getInstance(ANDROID_KEY_STORE).apply { load(null) }
        return store.getKey(MasterKey.DEFAULT_MASTER_KEY_ALIAS, null) as SecretKey
    }

    private fun unwrap(): SecretKey? {
        val bytes = file.readBytes()
        if (bytes.size <= 1 + NONCE_BYTES || bytes[0] != VERSION) return null
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.DECRYPT_MODE, masterKey(), GCMParameterSpec(TAG_BITS, bytes, 1, NONCE_BYTES))
        val raw = cipher.doFinal(bytes, 1 + NONCE_BYTES, bytes.size - 1 - NONCE_BYTES)
        return if (raw.size == KEY_BYTES) SecretKeySpec(raw, "AES") else null
    }

    private fun create(): SecretKey {
        val raw = ByteArray(KEY_BYTES).also(SecureRandom()::nextBytes)
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, masterKey())
        val sealed = cipher.doFinal(raw)
        val nonce = cipher.iv
        check(nonce.size == NONCE_BYTES) { "unexpected nonce size" }
        file.parentFile?.mkdirs()
        val temp = File(file.parentFile, file.name + ".tmp")
        FileOutputStream(temp).use { out ->
            out.write(byteArrayOf(VERSION)); out.write(nonce); out.write(sealed)
            out.flush(); out.fd.sync()
        }
        check(temp.renameTo(file)) { "the log key could not be saved" }
        return SecretKeySpec(raw, "AES")
    }

    private companion object {
        const val ANDROID_KEY_STORE = "AndroidKeyStore"
        const val TRANSFORMATION = "AES/GCM/NoPadding"
        const val VERSION: Byte = 1
        const val NONCE_BYTES = 12
        const val TAG_BITS = 128
        const val KEY_BYTES = 32
    }
}
