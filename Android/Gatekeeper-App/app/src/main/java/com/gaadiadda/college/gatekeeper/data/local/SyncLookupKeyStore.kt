package com.gaadiadda.college.gatekeeper.data.local

import android.content.Context
import com.gaadiadda.college.gatekeeper.data.KeyValueStorage
import com.gaadiadda.college.gatekeeper.data.EncryptedPrefsKeyValueStorage

/**
 * Stores the keyed HMAC-SHA256 lookup key received over HTTPS during bootstrap sync
 * inside Android Keystore AES/GCM/NoPadding encrypted storage.
 * Wiped immediately on device revocation or security reset.
 * Never logged, exported, or included in backups.
 */
class SyncLookupKeyStore(
    private val storage: KeyValueStorage,
) {
    constructor(context: Context) : this(
        EncryptedPrefsKeyValueStorage(
            context = context,
            prefsName = PREFS_NAME,
            keyAlias = KEY_ALIAS,
        )
    )

    fun saveKey(keyHex: String, keyVersion: Int) {
        if (keyHex.isBlank()) return
        storage.putString(KEY_LOOKUP_HEX, keyHex.trim())
        storage.putString(KEY_LOOKUP_VER, keyVersion.toString())
    }

    fun getKeyHex(): String? = storage.getString(KEY_LOOKUP_HEX)

    fun getKeyVersion(): Int = storage.getString(KEY_LOOKUP_VER)?.toIntOrNull() ?: 1

    fun clear() {
        storage.remove(KEY_LOOKUP_HEX)
        storage.remove(KEY_LOOKUP_VER)
    }

    companion object {
        private const val PREFS_NAME = "ga_sync_lookup_key"
        private const val KEY_ALIAS = "gaadiadda_lookup_key_aes256"
        private const val KEY_LOOKUP_HEX = "enc_lookup_hex"
        private const val KEY_LOOKUP_VER = "enc_lookup_ver"
    }
}
