package com.gaadiadda.college.gatekeeper.data.local

import android.content.Context
import android.util.Base64
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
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
        VisitorEntryEntity::class,
    ],
    version = 2,
    exportSchema = false,
)
abstract class GaadiAddaDatabase : RoomDatabase() {
    abstract fun gateVerificationDao(): GateVerificationDao

    companion object {
        private const val DB_NAME = "gaadiadda_gatekeeper_encrypted.db"

        /** Non-destructive v1 -> v2 migration adding visitor_entries while preserving all pending events. */
        val MIGRATION_1_2: Migration = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `visitor_entries` (
                        `id` TEXT NOT NULL,
                        `entryEventId` TEXT NOT NULL,
                        `exitEventId` TEXT,
                        `plateDisplay` TEXT NOT NULL,
                        `plateNormalized` TEXT NOT NULL,
                        `visitorName` TEXT NOT NULL,
                        `state` TEXT NOT NULL,
                        `entryGateId` TEXT NOT NULL,
                        `entryDeviceId` TEXT NOT NULL,
                        `entryOperatorId` TEXT NOT NULL,
                        `enteredAtIso` TEXT NOT NULL,
                        `exitGateId` TEXT,
                        `exitDeviceId` TEXT,
                        `exitOperatorId` TEXT,
                        `exitedAtIso` TEXT,
                        `source` TEXT NOT NULL,
                        `entrySyncStatus` TEXT NOT NULL,
                        `exitSyncStatus` TEXT NOT NULL,
                        `lastReasonCode` TEXT,
                        PRIMARY KEY(`id`)
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_visitor_entries_plateNormalized_state` ON `visitor_entries` (`plateNormalized`, `state`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_visitor_entries_entrySyncStatus` ON `visitor_entries` (`entrySyncStatus`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_visitor_entries_exitSyncStatus` ON `visitor_entries` (`exitSyncStatus`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_visitor_entries_enteredAtIso` ON `visitor_entries` (`enteredAtIso`)")
            }
        }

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
                .addMigrations(MIGRATION_1_2)
                .fallbackToDestructiveMigration()
                .build()
            passphrase.fill(0)
            return db
        }
    }
}
