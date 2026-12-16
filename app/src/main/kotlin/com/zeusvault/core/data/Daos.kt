package com.zeusvault.core.data

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

@Dao
interface RecordDao {
    @Query("SELECT * FROM records ORDER BY pinned DESC, title COLLATE NOCASE")
    fun all(): Flow<List<RecordEntity>>

    @Query("SELECT * FROM records")
    suspend fun allOnce(): List<RecordEntity>

    @Query("SELECT * FROM records WHERE category = :category ORDER BY title COLLATE NOCASE")
    fun byCategory(category: String): Flow<List<RecordEntity>>

    @Query("SELECT * FROM records WHERE typeId = :typeId ORDER BY title COLLATE NOCASE")
    fun byType(typeId: String): Flow<List<RecordEntity>>

    @Query("SELECT * FROM records WHERE typeId IN (:typeIds) ORDER BY title COLLATE NOCASE")
    suspend fun byTypesOnce(typeIds: List<String>): List<RecordEntity>

    @Query("SELECT * FROM records WHERE id = :id")
    fun observe(id: Long): Flow<RecordEntity?>

    @Query("SELECT * FROM records WHERE id = :id")
    suspend fun get(id: Long): RecordEntity?

    @Query("SELECT COUNT(*) FROM records WHERE typeId = :typeId")
    suspend fun countType(typeId: String): Int

    @Query("SELECT category, COUNT(*) AS n FROM records GROUP BY category")
    fun countsByCategory(): Flow<List<CategoryCount>>

    @Insert
    suspend fun insert(r: RecordEntity): Long

    @Update
    suspend fun update(r: RecordEntity)

    @Query("DELETE FROM records WHERE id = :id")
    suspend fun delete(id: Long)

    @Query("SELECT COUNT(*) FROM records")
    suspend fun count(): Int
}

data class CategoryCount(val category: String, val n: Int)

@Dao
interface SecretDao {
    @Query("SELECT * FROM secrets WHERE recordId = :recordId")
    suspend fun forRecord(recordId: Long): List<SecretEntity>

    @Query("SELECT * FROM secrets WHERE recordId = :recordId AND fieldKey = :key")
    suspend fun get(recordId: Long, key: String): SecretEntity?

    @Query("SELECT recordId, fieldKey FROM secrets")
    fun keys(): Flow<List<SecretKeyRef>>

    @Query("SELECT * FROM secrets")
    suspend fun all(): List<SecretEntity>

    @Upsert
    suspend fun put(s: SecretEntity)

    @Query("DELETE FROM secrets WHERE recordId = :recordId AND fieldKey = :key")
    suspend fun remove(recordId: Long, key: String)

    @Query("DELETE FROM secrets WHERE recordId = :recordId")
    suspend fun removeAll(recordId: Long)
}

data class SecretKeyRef(val recordId: Long, val fieldKey: String)

@Dao
interface AttachmentDao {
    @Query("SELECT * FROM attachments WHERE recordId = :recordId ORDER BY groupId, pageIndex")
    fun forRecord(recordId: Long): Flow<List<AttachmentEntity>>

    @Query("SELECT * FROM attachments WHERE recordId = :recordId ORDER BY groupId, pageIndex")
    suspend fun forRecordOnce(recordId: Long): List<AttachmentEntity>

    @Query("SELECT * FROM attachments WHERE recordId IS NULL ORDER BY createdAt DESC")
    fun standalone(): Flow<List<AttachmentEntity>>

    @Query("SELECT * FROM attachments")
    suspend fun all(): List<AttachmentEntity>

    @Query("SELECT * FROM attachments")
    fun allFlow(): Flow<List<AttachmentEntity>>

    @Query("SELECT * FROM attachments WHERE groupId = :groupId ORDER BY pageIndex")
    suspend fun group(groupId: String): List<AttachmentEntity>

    @Query("SELECT * FROM attachments WHERE id = :id")
    suspend fun get(id: Long): AttachmentEntity?

    @Query("SELECT * FROM attachments WHERE expiry IS NOT NULL")
    fun withExpiry(): Flow<List<AttachmentEntity>>

    @Insert
    suspend fun insert(a: AttachmentEntity): Long

    @Update
    suspend fun update(a: AttachmentEntity)

    @Delete
    suspend fun delete(a: AttachmentEntity)
}

@Dao
interface ExpenseDao {
    @Query("SELECT * FROM expenses WHERE timestamp BETWEEN :from AND :to ORDER BY timestamp DESC")
    fun between(from: Long, to: Long): Flow<List<ExpenseEntity>>

    @Query("SELECT * FROM expenses WHERE timestamp BETWEEN :from AND :to ORDER BY timestamp DESC")
    suspend fun betweenOnce(from: Long, to: Long): List<ExpenseEntity>

    @Query("SELECT * FROM expenses ORDER BY timestamp DESC")
    fun all(): Flow<List<ExpenseEntity>>

    @Query("SELECT * FROM expenses ORDER BY timestamp DESC")
    suspend fun allOnce(): List<ExpenseEntity>

    @Query("SELECT * FROM expenses WHERE id = :id")
    suspend fun get(id: Long): ExpenseEntity?

    @Query("SELECT * FROM expenses WHERE id = :id")
    fun observe(id: Long): Flow<ExpenseEntity?>

    @Query("SELECT * FROM expenses WHERE needsReview = 1 ORDER BY timestamp DESC")
    fun needsReview(): Flow<List<ExpenseEntity>>

    @Query("SELECT * FROM expenses WHERE reference = :ref LIMIT 1")
    suspend fun byReference(ref: String): ExpenseEntity?

    @Query("SELECT * FROM expenses WHERE amountPaise = :amount AND timestamp BETWEEN :from AND :to")
    suspend fun sameAmountNear(amount: Long, from: Long, to: Long): List<ExpenseEntity>

    @Query("SELECT * FROM expenses WHERE payeeKey = :key")
    suspend fun byPayee(key: String): List<ExpenseEntity>

    @Insert
    suspend fun insert(e: ExpenseEntity): Long

    @Update
    suspend fun update(e: ExpenseEntity)

    @Query("DELETE FROM expenses WHERE id = :id")
    suspend fun delete(id: Long)
}

@Dao
interface PayeeRuleDao {
    @Query("SELECT * FROM payee_rules")
    fun all(): Flow<List<PayeeRuleEntity>>

    @Query("SELECT * FROM payee_rules WHERE payeeKey = :key")
    suspend fun get(key: String): PayeeRuleEntity?

    @Upsert
    suspend fun put(r: PayeeRuleEntity)

    @Query("DELETE FROM payee_rules WHERE payeeKey = :key")
    suspend fun remove(key: String)
}

@Dao
interface BudgetDao {
    @Query("SELECT * FROM budgets")
    fun all(): Flow<List<BudgetEntity>>

    @Query("SELECT * FROM budgets")
    suspend fun allOnce(): List<BudgetEntity>

    @Upsert
    suspend fun put(b: BudgetEntity)

    @Query("DELETE FROM budgets WHERE category = :category")
    suspend fun remove(category: String)
}

@Dao
interface ReminderDao {
    @Query("SELECT * FROM reminder_state")
    fun states(): Flow<List<ReminderStateEntity>>

    @Query("SELECT * FROM reminder_state")
    suspend fun statesOnce(): List<ReminderStateEntity>

    @Upsert
    suspend fun putState(s: ReminderStateEntity)

    @Query("DELETE FROM reminder_state WHERE key = :key")
    suspend fun clearState(key: String)

    @Query("SELECT * FROM custom_reminders ORDER BY date")
    fun custom(): Flow<List<CustomReminderEntity>>

    @Query("SELECT * FROM custom_reminders ORDER BY date")
    suspend fun customOnce(): List<CustomReminderEntity>

    @Upsert
    suspend fun putCustom(c: CustomReminderEntity): Long

    @Query("DELETE FROM custom_reminders WHERE id = :id")
    suspend fun deleteCustom(id: Long)
}

@Dao
interface ChangeLogDao {
    @Query("SELECT * FROM change_log ORDER BY time DESC LIMIT 500")
    fun recent(): Flow<List<ChangeLogEntity>>

    @Insert
    suspend fun insert(c: ChangeLogEntity): Long

    @Update
    suspend fun update(c: ChangeLogEntity)
}

@Dao
interface ListsDao {
    @Query("SELECT * FROM wish_items ORDER BY status, CASE priority WHEN 'High' THEN 0 WHEN 'Medium' THEN 1 ELSE 2 END, createdAt DESC")
    fun wishes(): Flow<List<WishItemEntity>>

    @Query("SELECT * FROM wish_items WHERE id = :id")
    suspend fun wish(id: Long): WishItemEntity?

    @Upsert
    suspend fun putWish(w: WishItemEntity): Long

    @Query("DELETE FROM wish_items WHERE id = :id")
    suspend fun deleteWish(id: Long)

    @Query("SELECT * FROM shop_items ORDER BY done, position")
    fun shop(): Flow<List<ShopItemEntity>>

    @Upsert
    suspend fun putShop(s: ShopItemEntity): Long

    @Query("DELETE FROM shop_items WHERE id = :id")
    suspend fun deleteShop(id: Long)

    @Query("DELETE FROM shop_items WHERE done = 1")
    suspend fun clearTicked()

    @Query("SELECT COALESCE(MAX(position), 0) FROM shop_items")
    suspend fun maxPosition(): Int
}

@Dao
interface PlanningDao {
    @Query("SELECT * FROM cash_flow WHERE month = :month")
    fun cashFlow(month: String): Flow<CashFlowEntity?>

    @Upsert
    suspend fun putCashFlow(c: CashFlowEntity)

    @Query("SELECT * FROM annual_review WHERE year = :year")
    fun review(year: Int): Flow<AnnualReviewEntity?>

    @Upsert
    suspend fun putReview(r: AnnualReviewEntity)

    @Query("SELECT * FROM net_worth ORDER BY month")
    fun netWorth(): Flow<List<NetWorthEntity>>

    @Upsert
    suspend fun putNetWorth(n: NetWorthEntity)
}

@Dao
interface KvDao {
    @Query("SELECT value FROM kv WHERE `key` = :key")
    suspend fun get(key: String): String?

    @Query("SELECT * FROM kv WHERE `key` = :key")
    fun observe(key: String): Flow<KvEntity?>

    @Query("SELECT * FROM kv WHERE `key` LIKE :prefix || '%'")
    suspend fun withPrefix(prefix: String): List<KvEntity>

    @Upsert
    suspend fun put(kv: KvEntity)

    @Query("DELETE FROM kv WHERE `key` = :key")
    suspend fun remove(key: String)
}

@Dao
interface SearchDao {
    @Query("SELECT * FROM search_index WHERE search_index MATCH :query LIMIT 200")
    suspend fun match(query: String): List<SearchEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(s: SearchEntity)

    @Query("DELETE FROM search_index WHERE ref = :ref")
    suspend fun remove(ref: String)

    @Query("DELETE FROM search_index")
    suspend fun clear()

    @Query("SELECT * FROM search_index")
    suspend fun all(): List<SearchEntity>
}
