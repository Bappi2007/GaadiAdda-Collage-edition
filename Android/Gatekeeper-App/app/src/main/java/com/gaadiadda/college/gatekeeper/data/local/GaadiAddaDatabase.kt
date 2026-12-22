package com.gaadiadda.college.gatekeeper.data.local

import android.content.Context
import android.util.Base64
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import com.gaadiadda.college.gatekeeper.data.KeystoreCrypto
import net.zetetic.database.sqlcipher.SupportOpenHelperFactory
import java.security.SecureRandom

/**
 * Generates and stores a random 256-bit SQLCipher database passphrase wrapped by
 * an Android Keystore AES/GCM/NoPadding master key. Passphrase never leaves device
 * plaintext or logs.
 */
object KeystoreDbPassphraseManager {
    private const val PREFS_NAME = "ga_db_key_wrap"
    private const val KEY_ALIAS = "gaadiadda_sqlcipher_wrap_aes256"
    private const val KEY_WRAPPED_PASSPHRASE = "enc_db_pass"

    fun getOrCreatePassphraseBytes(context: Context): ByteArray {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val wrapped = prefs.getString(KEY_WRAPPED_PASSPHRASE, null)
        if (wrapped != null) {
            val b64 = KeystoreCrypto.decrypt(KEY_ALIAS, wrapped)
            if (b64 != null) {
                return Base64.decode(b64, Base64.NO_WRAP)
            }
        }
        val raw = ByteArray(32)
        SecureRandom().nextBytes(raw)
        val encoded = Base64.encodeToString(raw, Base64.NO_WRAP)
        prefs.edit()
            .putString(KEY_WRAPPED_PASSPHRASE, KeystoreCrypto.encrypt(KEY_ALIAS, encoded))
            .apply()
        return raw
    }
}

@Database(
    entities = [
        SyncMetaEntity::class,
        StudentEntity::class,
        RfidCardEntity::class,
        VehicleEntity::class,
        VehicleShareEntity::class,
        VisitEntity::class,
        PendingGateEventEntity::class,
    ],
    version = 1,
    exportSchema = false,
)
abstract class GaadiAddaDatabase : RoomDatabase() {
    abstract fun gateVerificationDao(): GateVerificationDao

    companion object {
        private const val DB_NAME = "gaadiadda_gatekeeper_encrypted.db"

        @Volatile
        private var INSTANCE: GaadiAddaDatabase? = null

        fun getInstance(context: Context): GaadiAddaDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: buildEncrypted(context.applicationContext).also { INSTANCE = it }
            }
        }

        private fun buildEncrypted(appContext: Context): GaadiAddaDatabase {
            System.loadLibrary("sqlcipher")
            val passphrase = KeystoreDbPassphraseManager.getOrCreatePassphraseBytes(appContext)
            val factory = SupportOpenHelperFactory(passphrase)
            val db = Room.databaseBuilder(appContext, GaadiAddaDatabase::class.java, DB_NAME)
                .openHelperFactory(factory)
                .fallbackToDestructiveMigration()
                .build()
            passphrase.fill(0)
            return db
        }
    }
}
