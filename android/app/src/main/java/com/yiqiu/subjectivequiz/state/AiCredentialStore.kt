package com.yiqiu.subjectivequiz.state

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/** Ciphertext lives in an explicitly excluded preference file, never in repository backups. */
class AiCredentialStore(context: Context, private val slot: String = "") {
    private val prefs = context.getSharedPreferences("ai_credentials", Context.MODE_PRIVATE)
    private val alias = context.packageName + ".knowledge-api-key" + slot
    private val ivName get() = slot + "iv"
    private val valueName get() = slot + "value"
    private fun key(): SecretKey {
        val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (store.getKey(alias, null) as? SecretKey)?.let { return it }
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore").apply {
            init(KeyGenParameterSpec.Builder(alias, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).build())
        }.generateKey()
    }
    fun save(value: String) {
        if (value.isBlank()) { clear(); return }
        val cipher = Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.ENCRYPT_MODE, key()) }
        val encrypted = cipher.doFinal(value.trim().toByteArray())
        check(prefs.edit().putString(ivName, Base64.encodeToString(cipher.iv, Base64.NO_WRAP))
            .putString(valueName, Base64.encodeToString(encrypted, Base64.NO_WRAP)).commit()) { "密钥保存失败" }
    }
    fun read(): String = runCatching {
        val data = prefs.getString(valueName, null) ?: return ""
        val iv = Base64.decode(prefs.getString(ivName, ""), Base64.NO_WRAP)
        Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, iv)) }
            .doFinal(Base64.decode(data, Base64.NO_WRAP)).toString(Charsets.UTF_8)
    }.getOrDefault("")
    fun clear() { check(prefs.edit().remove(ivName).remove(valueName).commit()) }
}
