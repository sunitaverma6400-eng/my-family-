package com.stark.family

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * M26: a small encrypted box for secrets (Wi-Fi password, a PIN hint, the Home Assistant token).
 *
 * The AES-256 key lives in the Android Keystore and never leaves it (hardware-backed on most phones); only
 * "iv:ciphertext" is stored in the app's private preferences. Names starting with "__" are reserved for the app itself
 * (Home Assistant URL and token) and never show up in the list.
 *
 * What this is not: there is no fingerprint/PIN gate of its own. Anyone holding the unlocked phone who also taps "हाँ"
 * on the confirmation can read an entry. It is not a replacement for a proper password manager.
 */
object Vault {
    private const val ALIAS = "stark_vault_v1"
    private const val FILE = "stark_vault"

    private fun key(): SecretKey {
        val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (ks.getKey(ALIAS, null) as? SecretKey)?.let { return it }
        val kg = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        kg.init(
            KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build(),
        )
        return kg.generateKey()
    }

    private fun sp(ctx: Context) = ctx.applicationContext.getSharedPreferences(FILE, Context.MODE_PRIVATE)

    fun norm(label: String) = label.trim().lowercase().take(40)

    fun put(ctx: Context, label: String, secret: String) {
        val c = Cipher.getInstance("AES/GCM/NoPadding")
        c.init(Cipher.ENCRYPT_MODE, key())
        val ct = c.doFinal(secret.toByteArray(Charsets.UTF_8))
        val packed = Base64.encodeToString(c.iv, Base64.NO_WRAP) + ":" + Base64.encodeToString(ct, Base64.NO_WRAP)
        sp(ctx).edit().putString("e_" + norm(label), packed).apply()
    }

    /** null = no such entry, or it cannot be opened (for example after the phone's lock settings were reset). */
    fun get(ctx: Context, label: String): String? {
        val packed = sp(ctx).getString("e_" + norm(label), null) ?: return null
        return try {
            val parts = packed.split(":")
            val c = Cipher.getInstance("AES/GCM/NoPadding")
            c.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, Base64.decode(parts[0], Base64.NO_WRAP)))
            String(c.doFinal(Base64.decode(parts[1], Base64.NO_WRAP)), Charsets.UTF_8)
        } catch (e: Exception) {
            null
        }
    }

    fun has(ctx: Context, label: String) = sp(ctx).contains("e_" + norm(label))

    /** Names the user can see: reserved "__" entries are left out. */
    fun labels(ctx: Context): List<String> =
        sp(ctx).all.keys.filter { it.startsWith("e_") }.map { it.removePrefix("e_") }.filter { !it.startsWith("__") }.sorted()

    fun delete(ctx: Context, label: String): Boolean {
        val k = "e_" + norm(label)
        val had = sp(ctx).contains(k)
        if (had) sp(ctx).edit().remove(k).apply()
        return had
    }
}
