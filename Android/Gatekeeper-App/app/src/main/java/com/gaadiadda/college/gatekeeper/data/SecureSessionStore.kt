package com.gaadiadda.college.gatekeeper.data

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

data class StoredSession(
    val accessToken: String,
    val refreshToken: String?,
    val accountId: String,
    val campusId: String,
    val staffLogin: String,
    val role: String,
)

/**
 * Encrypts sensitive values using an Android Keystore AES/GCM/NoPadding key.
 * Keys never leave the Keystore hardware/OS boundary. Never logs secrets.
 */
internal object KeystoreCrypto {
    private const val ANDROID_KEYSTORE = "AndroidKeyStore"
    private const val GCM_TAG_BITS = 128
    private const val IV_LENGTH = 12

    private fun getOrCreateKey(alias: String): SecretKey {
        val ks = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        val existing = ks.getKey(alias, null) as? SecretKey
        if (existing != null) return existing

        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
        val spec = KeyGenParameterSpec.Builder(
            alias,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .build()
        generator.init(spec)
        return generator.generateKey()
    }

    fun encrypt(alias: String, plaintext: String): String {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, getOrCreateKey(alias))
        val iv = cipher.iv
        val ciphertext = cipher.doFinal(plaintext.toByteArray(Charsets.UTF_8))
        val combined = ByteArray(iv.size + ciphertext.size)
        iv.copyInto(combined, 0)
        ciphertext.copyInto(combined, iv.size)
        return Base64.encodeToString(combined, Base64.NO_WRAP)
    }

    fun decrypt(alias: String, encoded: String): String? = runCatching {
        val combined = Base64.decode(encoded, Base64.NO_WRAP)
        if (combined.size <= IV_LENGTH) return null
        val iv = combined.copyOfRange(0, IV_LENGTH)
        val ciphertext = combined.copyOfRange(IV_LENGTH, combined.size)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, getOrCreateKey(alias), GCMParameterSpec(GCM_TAG_BITS, iv))
        String(cipher.doFinal(ciphertext), Charsets.UTF_8)
    }.getOrNull()
}

class SecureSessionStore(context: Context) {
    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun save(session: StoredSession) {
        prefs.edit()
            .putString(KEY_ACCESS, KeystoreCrypto.encrypt(KEY_ALIAS, session.accessToken))
            .putString(KEY_REFRESH, session.refreshToken?.let { KeystoreCrypto.encrypt(KEY_ALIAS, it) })
            .putString(KEY_ACCOUNT_ID, KeystoreCrypto.encrypt(KEY_ALIAS, session.accountId))
            .putString(KEY_CAMPUS_ID, KeystoreCrypto.encrypt(KEY_ALIAS, session.campusId))
            .putString(KEY_LOGIN, KeystoreCrypto.encrypt(KEY_ALIAS, session.staffLogin))
            .putString(KEY_ROLE, KeystoreCrypto.encrypt(KEY_ALIAS, session.role))
            .apply()
    }

    fun load(): StoredSession? {
        val encAccess = prefs.getString(KEY_ACCESS, null) ?: return null
        val access = KeystoreCrypto.decrypt(KEY_ALIAS, encAccess) ?: run { clear(); return null }
        val accountId = prefs.getString(KEY_ACCOUNT_ID, null)?.let { KeystoreCrypto.decrypt(KEY_ALIAS, it) } ?: return null
        val campusId = prefs.getString(KEY_CAMPUS_ID, null)?.let { KeystoreCrypto.decrypt(KEY_ALIAS, it) } ?: return null
        val login = prefs.getString(KEY_LOGIN, null)?.let { KeystoreCrypto.decrypt(KEY_ALIAS, it) } ?: return null
        val role = prefs.getString(KEY_ROLE, null)?.let { KeystoreCrypto.decrypt(KEY_ALIAS, it) } ?: return null
        val refresh = prefs.getString(KEY_REFRESH, null)?.let { KeystoreCrypto.decrypt(KEY_ALIAS, it) }
        return StoredSession(
            accessToken = access,
            refreshToken = refresh,
            accountId = accountId,
            campusId = campusId,
            staffLogin = login,
            role = role,
        )
    }

    fun clear() {
        prefs.edit().clear().apply()
    }

    companion object {
        private const val PREFS_NAME = "ga_secure_session"
        private const val KEY_ALIAS = "gaadiadda_session_aes256"
        private const val KEY_ACCESS = "enc_access"
        private const val KEY_REFRESH = "enc_refresh"
        private const val KEY_ACCOUNT_ID = "enc_account_id"
        private const val KEY_CAMPUS_ID = "enc_campus_id"
        private const val KEY_LOGIN = "enc_login"
        private const val KEY_ROLE = "enc_role"
    }
}
