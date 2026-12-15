package com.zeusvault.core.data

import androidx.room.Entity
import androidx.room.Fts4
import androidx.room.Index
import androidx.room.PrimaryKey

/** A vault record: typed columns for what every record has, plus a JSON field bag from the schema. */
@Entity(tableName = "records", indices = [Index("typeId"), Index("category")])
data class RecordEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val typeId: String,
    val category: String,
    val refCode: String,
    val title: String,
    val subtitle: String,
    val fieldsJson: String,
    val belongsTo: String? = null,
    val docLocation: String? = null,
    val lastChecked: String? = null,
    val nextReview: String? = null,
    val notes: String? = null,
    val tags: String = "",
    val pinned: Boolean = false,
    val createdAt: Long,
    val updatedAt: Long,
    val secretChangedAt: Long? = null,
)

/** Secret field values, hybrid-encrypted on top of the database encryption. */
@Entity(tableName = "secrets", primaryKeys = ["recordId", "fieldKey"])
data class SecretEntity(val recordId: Long, val fieldKey: String, val cipher: ByteArray, val updatedAt: Long) {
    override fun equals(other: Any?) = other is SecretEntity && other.recordId == recordId && other.fieldKey == fieldKey && other.cipher.contentEquals(cipher)
    override fun hashCode() = 31 * recordId.hashCode() + fieldKey.hashCode()
}

@Entity(tableName = "attachments", indices = [Index("recordId")])
data class AttachmentEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val recordId: Long?,
    val name: String,
    val mime: String,
    val fileName: String,
    val kind: String, // photo, scan, pdf
    val side: String? = null, // front, back, page
    val pageIndex: Int = 0,
    val groupId: String? = null, // pages of one scanned document share a group
    val ocrText: String? = null,
    val expiry: String? = null,
    val size: Long = 0,
    val createdAt: Long,
)

@Entity(tableName = "expenses", indices = [Index("timestamp"), Index("payeeKey"), Index("reference")])
data class ExpenseEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val amountPaise: Long,
    val direction: String, // DEBIT, CREDIT
    val payee: String,
    val payeeKey: String,
    val category: String,
    val accountRecordId: Long? = null,
    val bankKey: String? = null,
    val last4: String? = null,
    val method: String, // CREDIT_CARD, DEBIT_CARD, UPI, NETBANKING, CASH, OTHER
    val source: String, // SMS, NOTIFICATION, MANUAL, CSV
    val timestamp: Long,
    val reference: String? = null,
    val needsReview: Boolean = false,
    val isTransfer: Boolean = false,
    val note: String? = null,
    val splitParentId: Long? = null,
)

/** "RAJU KIRANA to Groceries": corrections remembered per cleaned payee. */
@Entity(tableName = "payee_rules")
data class PayeeRuleEntity(@PrimaryKey val payeeKey: String, val category: String? = null, val displayName: String? = null, val isTransfer: Boolean = false)

@Entity(tableName = "budgets")
data class BudgetEntity(@PrimaryKey val category: String, val limitPaise: Long, val alert1: Int = 80, val alert2: Int = 100, val rollover: Boolean = false)

/** Paid / snoozed state of one occurrence of a computed due item. */
@Entity(tableName = "reminder_state")
data class ReminderStateEntity(
    @PrimaryKey val key: String, // "<source>:<id>:<rule>:<yyyy-mm-dd>"
    val status: String, // PAID, SNOOZED
    val at: Long,
    val snoozeUntil: Long? = null,
    val expenseId: Long? = null,
    val auto: Boolean = false,
)

/** Reminders the user adds: title, date, amount, repeat. */
@Entity(tableName = "custom_reminders")
data class CustomReminderEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val title: String,
    val date: String,
    val amountPaise: Long? = null,
    val repeat: String = "NONE", // NONE, MONTHLY, YEARLY, CUSTOM
    val everyDays: Int? = null,
    val leadDays: Int = 7,
    val upiId: String? = null,
)

@Entity(tableName = "change_log", indices = [Index("time")])
data class ChangeLogEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val time: Long,
    val recordId: Long?,
    val recordTitle: String,
    val action: String,
    val summary: String,
    val who: String = "You",
    val actionOwner: String? = null,
    val nextStep: String? = null,
)

@Entity(tableName = "wish_items")
data class WishItemEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val linksJson: String = "[]",
    val photoAttachmentId: Long? = null,
    val priceSeenPaise: Long? = null,
    val priceSeenDate: String? = null,
    val firstPricePaise: Long? = null,
    val priceHistoryJson: String = "[]",
    val targetPaise: Long? = null,
    val priority: String = "Medium",
    val plannedFor: String? = null,
    val plannedDate: String? = null,
    val remindDaysBefore: Int? = null,
    val notes: String? = null,
    val status: String = "WAITING", // WAITING, BOUGHT, DROPPED
    val boughtDate: String? = null,
    val pricePaidPaise: Long? = null,
    val boughtExpenseId: Long? = null,
    val boughtVia: String? = null,
    val createdAt: Long,
)

@Entity(tableName = "shop_items")
data class ShopItemEntity(@PrimaryKey(autoGenerate = true) val id: Long = 0, val text: String, val done: Boolean = false, val position: Int)

@Entity(tableName = "cash_flow")
data class CashFlowEntity(@PrimaryKey val month: String, val linesJson: String)

@Entity(tableName = "annual_review")
data class AnnualReviewEntity(@PrimaryKey val year: Int, val checksJson: String, val actionsJson: String = "[]", val nextReview: String? = null, val reviewedWith: String? = null)

@Entity(tableName = "net_worth")
data class NetWorthEntity(@PrimaryKey val month: String, val assetsPaise: Long, val liabilitiesPaise: Long, val takenAt: Long)

@Entity(tableName = "kv")
data class KvEntity(@PrimaryKey val key: String, val value: String)

/** Search index built only from non-secret fields. */
@Fts4
@Entity(tableName = "search_index")
data class SearchEntity(
    val ref: String, // "r:12", "e:40"
    val kind: String, // record, expense
    val category: String,
    val title: String,
    val body: String,
)
