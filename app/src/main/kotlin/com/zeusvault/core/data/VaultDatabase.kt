package com.zeusvault.core.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import net.zetetic.database.sqlcipher.SupportOpenHelperFactory

@Database(
    entities = [
        RecordEntity::class, SecretEntity::class, AttachmentEntity::class, ExpenseEntity::class, PayeeRuleEntity::class,
        BudgetEntity::class, ReminderStateEntity::class, CustomReminderEntity::class, ChangeLogEntity::class,
        WishItemEntity::class, ShopItemEntity::class, CashFlowEntity::class, AnnualReviewEntity::class,
        NetWorthEntity::class, KvEntity::class, SearchEntity::class,
    ],
    version = 1,
    exportSchema = true,
)
abstract class VaultDatabase : RoomDatabase() {
    abstract fun records(): RecordDao
    abstract fun secrets(): SecretDao
    abstract fun attachments(): AttachmentDao
    abstract fun expenses(): ExpenseDao
    abstract fun payeeRules(): PayeeRuleDao
    abstract fun budgets(): BudgetDao
    abstract fun reminders(): ReminderDao
    abstract fun changeLog(): ChangeLogDao
    abstract fun lists(): ListsDao
    abstract fun planning(): PlanningDao
    abstract fun kv(): KvDao
    abstract fun search(): SearchDao

    companion object {
        @Volatile private var loaded = false

        fun fileName(slot: String) = "vault_$slot.db"

        /** SQLCipher (AES-256, per-page HMAC), opened with the vault key only while unlocked. */
        fun open(context: Context, slot: String, key: ByteArray): VaultDatabase {
            if (!loaded) {
                synchronized(this) {
                    if (!loaded) {
                        System.loadLibrary("sqlcipher")
                        loaded = true
                    }
                }
            }
            return Room.databaseBuilder(context, VaultDatabase::class.java, fileName(slot))
                .openHelperFactory(SupportOpenHelperFactory(rawKey(key)))
                .build()
        }

        /** The vault key is already random 256-bit, so it is passed raw (x'..') and SQLCipher skips its own KDF. */
        private fun rawKey(key: ByteArray): ByteArray =
            ("x'" + key.joinToString("") { "%02x".format(it) } + "'").toByteArray()

        /** Plain in-memory database for unit tests. */
        fun inMemory(context: Context): VaultDatabase =
            Room.inMemoryDatabaseBuilder(context, VaultDatabase::class.java).allowMainThreadQueries().build()
    }
}
