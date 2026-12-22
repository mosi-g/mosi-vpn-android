package com.mosi.vpn.core

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import java.io.File
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Storage for the entry config, which contains the tunnel token and the
 * static secret key.
 *
 * At rest the config is encrypted with AES-256-GCM under a key that never
 * leaves the Android Keystore, so a copy of the app data directory (or a
 * forensic image without the Keystore) does not reveal the secrets.
 * allowBackup is already false; this is defence in depth.
 *
 * The native engine only accepts a file path, so while the VPN runs the
 * decrypted config exists briefly as a private runtime file with the
 * inbound moved to a random loopback port. It is deleted on disconnect,
 * on failure, and before every start.
 */
object ConfigVault {

    private const val KEY_ALIAS = "mosi_config_key"
    private const val ENCRYPTED_NAME = "entry.toml.enc"
    private const val LEGACY_NAME = "entry.toml"
    private const val RUNTIME_NAME = "entry.runtime.toml"
    private const val GCM_TAG_BITS = 128
    private const val IV_BYTES = 12

    fun hasConfig(ctx: Context): Boolean =
        encryptedFile(ctx).exists() || legacyFile(ctx).exists()

    /** Decrypted config text, or null when none is stored. */
    fun load(ctx: Context): String? {
        val enc = encryptedFile(ctx)
        if (enc.exists()) {
            val bytes = enc.readBytes()
            require(bytes.size > IV_BYTES) { "Stored config is corrupted" }
            val iv = bytes.copyOfRange(0, IV_BYTES)
            val cipherText = bytes.copyOfRange(IV_BYTES, bytes.size)
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, secretKey(), GCMParameterSpec(GCM_TAG_BITS, iv))
            return String(cipher.doFinal(cipherText), Charsets.UTF_8)
        }
        // Migrate a plaintext config written by an older version.
        val legacy = legacyFile(ctx)
        if (legacy.exists()) {
            val text = legacy.readText(Charsets.UTF_8)
            save(ctx, text)
            legacy.delete()
            return text
        }
        return null
    }

    fun save(ctx: Context, text: String) {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, secretKey())
        val iv = cipher.iv
        val cipherText = cipher.doFinal(text.toByteArray(Charsets.UTF_8))
        val out = encryptedFile(ctx)
        val tmp = File(ctx.filesDir, "$ENCRYPTED_NAME.tmp")
        tmp.writeBytes(iv + cipherText)
        if (!tmp.renameTo(out)) {
            tmp.delete()
            throw IllegalStateException("Could not store the config")
        }
        legacyFile(ctx).delete()
    }

    fun clear(ctx: Context) {
        encryptedFile(ctx).delete()
        legacyFile(ctx).delete()
        deleteRuntime(ctx)
    }

    /**
     * Write the decrypted config for the native engine with its loopback
     * inbound moved to [port]. Caller must deleteRuntime() when done.
     */
    fun writeRuntime(ctx: Context, port: Int): File {
        val text = load(ctx) ?: throw IllegalStateException("No config stored")
        return writeRuntimeText(ctx, text, Prefs.routeSelection(ctx), port)
    }

    /**
     * Like [writeRuntime] but from supplied [text] (the editor may hold
     * a newer, not-yet-saved config than the vault) and an explicit
     * route selection. With [isolateRoute] the selected route becomes
     * the only route in the runtime copy — per-route tests must not
     * silently fail over to another carrier mid-measurement.
     * Caller must deleteRuntime() when done.
     */
    fun writeRuntimeText(
        ctx: Context,
        text: String,
        selectionKey: String?,
        port: Int,
        isolateRoute: Boolean = false
    ): File {
        val errors = ConfigCheck.validate(text)
        if (errors.isNotEmpty()) {
            throw IllegalStateException(errors.first())
        }
        // Manually pinned route: promote it to primary in the runtime
        // copy only; the stored config keeps its original order. A
        // selection that no longer exists falls back to automatic.
        val effective = if (selectionKey != null &&
            Routes.parse(text).any { it.key == selectionKey }
        ) {
            if (isolateRoute) Routes.isolate(text, selectionKey)
            else Routes.promote(text, selectionKey)
        } else {
            text
        }
        val runtimeErrors = ConfigCheck.validate(effective)
        if (runtimeErrors.isNotEmpty()) {
            throw IllegalStateException(runtimeErrors.first())
        }
        val runtime = File(ctx.filesDir, RUNTIME_NAME)
        runtime.writeText(ConfigCheck.rewriteListenPort(effective, port), Charsets.UTF_8)
        // Best effort: owner-only permissions (app-private dir already is).
        runtime.setReadable(false, false)
        runtime.setReadable(true, true)
        runtime.setWritable(false, false)
        runtime.setWritable(true, true)
        return runtime
    }

    fun deleteRuntime(ctx: Context) {
        try {
            File(ctx.filesDir, RUNTIME_NAME).delete()
        } catch (_: Exception) {
        }
    }

    private fun encryptedFile(ctx: Context) = File(ctx.filesDir, ENCRYPTED_NAME)
    private fun legacyFile(ctx: Context) = File(ctx.filesDir, LEGACY_NAME)

    private fun secretKey(): SecretKey {
        val keyStore = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (keyStore.getEntry(KEY_ALIAS, null) as? KeyStore.SecretKeyEntry)?.let {
            return it.secretKey
        }
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        generator.init(
            KeyGenParameterSpec.Builder(
                KEY_ALIAS,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
            )
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .setRandomizedEncryptionRequired(true)
                .build()
        )
        return generator.generateKey()
    }
}
