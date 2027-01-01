package com.zeusvault.core.data

import com.zeusvault.core.brand.Brands
import com.zeusvault.core.domain.Budgets
import com.zeusvault.core.domain.DueEngine
import com.zeusvault.core.domain.DueItem
import com.zeusvault.core.domain.NetWorthCalc
import com.zeusvault.core.domain.PaymentFacts
import com.zeusvault.core.domain.PaymentMatcher
import com.zeusvault.core.domain.VaultRecord
import com.zeusvault.core.sms.Dedupe
import com.zeusvault.core.sms.Direction
import com.zeusvault.core.sms.Method
import com.zeusvault.core.sms.ParsedTxn
import com.zeusvault.core.sms.SmsParser
import androidx.room.withTransaction
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import org.json.JSONArray
import org.json.JSONObject
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId

fun BigDecimal.toPaise(): Long = movePointRight(2).setScale(0, RoundingMode.HALF_UP).toLong()
fun Long.fromPaise(): BigDecimal = BigDecimal.valueOf(this, 2)

fun YearMonth.range(zone: ZoneId = ZoneId.systemDefault()): Pair<Long, Long> =
    atDay(1).atStartOfDay(zone).toInstant().toEpochMilli() to atEndOfMonth().plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli() - 1

fun Long.toLocalDate(zone: ZoneId = ZoneId.systemDefault()): LocalDate = Instant.ofEpochMilli(this).atZone(zone).toLocalDate()

/** Label for an expense's payment source, used by the ring chart and the widget. */
fun ExpenseEntity.sourceLabel(): String {
    val bank = Brands.byKey(bankKey)?.short
    return when (method) {
        "CREDIT_CARD" -> if (bank != null) "$bank credit card" else "Credit card"
        "DEBIT_CARD" -> if (bank != null) "$bank debit card" else "Debit card"
        "UPI" -> "UPI"
        "NETBANKING" -> "Net banking"
        "CASH" -> "Cash"
        else -> "Other"
    }
}

data class SourceTotal(val label: String, val brandKey: String?, val total: BigDecimal)

class ExpensesRepo(private val db: VaultDatabase, private val clock: () -> Long = System::currentTimeMillis) {
    private val dao = db.expenses()

    fun month(ym: YearMonth): Flow<List<ExpenseEntity>> = ym.range().let { (a, b) -> dao.between(a, b) }
    suspend fun monthOnce(ym: YearMonth): List<ExpenseEntity> = ym.range().let { (a, b) -> dao.betweenOnce(a, b) }
    fun all() = dao.all()
    fun observe(id: Long) = dao.observe(id)
    fun needsReview() = dao.needsReview()
    fun rules() = db.payeeRules().all()
    fun budgets() = db.budgets().all()

    suspend fun get(id: Long) = dao.get(id)

    /** Matches the last digits to the accounts and cards saved in the vault, limited to the sender's bank. */
    fun matchAccount(bankKey: String?, last4: String?, records: List<VaultRecord>): VaultRecord? {
        if (last4 == null) return null
        val candidates = records.filter { it.type.id in setOf("bank_account", "credit_card", "debit_card") }
            .filter { r ->
                val digits = if (r.type.id == "bank_account") r["account_no"] else r["last4"]
                digits != null && digits.endsWith(last4)
            }
        val sameBank = candidates.filter { r -> bankKey == null || Brands.match(r[r.type.brandKey ?: "bank"])?.key == bankKey }
        return sameBank.singleOrNull() ?: candidates.singleOrNull()
    }

    sealed class IngestResult {
        data class Saved(val expense: ExpenseEntity) : IngestResult()
        data object Duplicate : IngestResult()
    }

    suspend fun ingest(t: ParsedTxn, source: String, records: List<VaultRecord>): IngestResult {
        val zone = ZoneId.systemDefault()
        val near = dao.sameAmountNear(t.amount.toPaise(), t.timestamp - Dedupe.WINDOW_MS, t.timestamp + Dedupe.WINDOW_MS)
            .map { Dedupe.Key(it.amountPaise, it.last4, it.timestamp, it.reference) }
        val byRef = t.reference?.let { dao.byReference(it) }?.let { listOf(Dedupe.Key(it.amountPaise, it.last4, it.timestamp, it.reference)) } ?: emptyList()
        if (Dedupe.isDuplicate(Dedupe.Key(t.amount.toPaise(), t.last4, t.timestamp, t.reference), near + byRef)) return IngestResult.Duplicate

        val account = matchAccount(t.bankKey, t.last4, records)
        val rule = t.payeeKey.takeIf { it.isNotBlank() }?.let { db.payeeRules().get(it) }
        val method = when {
            account?.type?.id == "credit_card" -> Method.CREDIT_CARD
            account?.type?.id == "debit_card" && t.method != Method.UPI -> Method.DEBIT_CARD
            else -> t.method
        }
        val e = ExpenseEntity(
            amountPaise = t.amount.toPaise(), direction = t.direction.name,
            payee = rule?.displayName ?: t.payee, payeeKey = t.payeeKey,
            category = rule?.category ?: t.category,
            accountRecordId = account?.id, bankKey = t.bankKey ?: account?.let { Brands.match(it[it.type.brandKey ?: "bank"])?.key },
            last4 = t.last4, method = method.name, source = source, timestamp = t.timestamp, reference = t.reference,
            needsReview = if (rule?.category != null) false else t.needsReview,
            // An ATM withdrawal moves money into your cash wallet; the spending is counted when the cash is spent.
            isTransfer = rule?.isTransfer ?: (t.isCardPayment || t.method == Method.CASH),
        )
        val id = dao.insert(e)
        val saved = e.copy(id = id)
        RecordsRepo.indexExpense(db, saved)
        // The available limit is saved on the card record, not as an expense.
        if (account?.type?.id == "credit_card" && t.availableLimit != null) {
            val f = account.fields.toMutableMap().apply { put("available_limit", t.availableLimit.toPlainString()) }
            db.records().get(account.id)?.let { db.records().update(it.copy(fieldsJson = VaultRecord.encodeFields(f))) }
        }
        return IngestResult.Saved(saved)
    }

    suspend fun addManual(amount: BigDecimal, payee: String, category: String, method: String, date: LocalDate, note: String?, direction: String = "DEBIT", accountId: Long? = null): Long {
        require(amount.signum() > 0) { "Amount must be greater than zero" }
        val clean = SmsParser.cleanPayee(payee).ifBlank { payee }
        val e = ExpenseEntity(
            amountPaise = amount.toPaise(), direction = direction, payee = clean, payeeKey = SmsParser.payeeKey(clean), category = category,
            accountRecordId = accountId, method = method, source = "MANUAL",
            timestamp = date.atTime(java.time.LocalTime.now()).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli(), note = note,
        )
        val id = dao.insert(e)
        RecordsRepo.indexExpense(db, e.copy(id = id))
        return id
    }

    /**
     * Saving a changed category or payee name saves a rule for that cleaned payee and applies it to
     * every past entry from that payee. Marking a transfer saves that rule too.
     */
    suspend fun update(e: ExpenseEntity, learn: Boolean = true) {
        val old = dao.get(e.id)
        dao.update(e.copy(needsReview = false))
        RecordsRepo.indexExpense(db, e)
        if (!learn || old == null || e.payeeKey.isBlank()) return
        val catChanged = old.category != e.category
        val nameChanged = old.payee != e.payee
        val transferChanged = old.isTransfer != e.isTransfer
        if (catChanged || nameChanged || transferChanged) {
            val prev = db.payeeRules().get(e.payeeKey)
            val rule = PayeeRuleEntity(
                e.payeeKey,
                category = if (catChanged) e.category else prev?.category,
                displayName = if (nameChanged) e.payee else prev?.displayName,
                isTransfer = if (transferChanged) e.isTransfer else prev?.isTransfer ?: false,
            )
            db.payeeRules().put(rule)
            applyRule(rule, overrideTransfer = transferChanged || prev?.isTransfer == true)
        }
    }

    suspend fun applyRule(rule: PayeeRuleEntity, overrideTransfer: Boolean = true) {
        dao.byPayee(rule.payeeKey).forEach { x ->
            val updated = x.copy(
                category = rule.category ?: x.category,
                payee = rule.displayName ?: x.payee,
                isTransfer = if (overrideTransfer) rule.isTransfer else x.isTransfer,
                needsReview = false,
            )
            dao.update(updated)
            RecordsRepo.indexExpense(db, updated)
        }
    }

    suspend fun deleteRule(key: String) = db.payeeRules().remove(key)

    /** Split one entry into several categories; the parts replace the original. */
    suspend fun split(e: ExpenseEntity, parts: List<Pair<BigDecimal, String>>) {
        require(parts.isNotEmpty() && parts.all { it.first.signum() > 0 }) { "Each part must be greater than zero" }
        require(parts.sumOf { it.first.toPaise() } == e.amountPaise) { "Parts must add up to the amount" }
        db.withTransaction {
            dao.delete(e.id)
            db.search().remove("e:${e.id}")
            parts.forEach { (amt, cat) ->
                val n = e.copy(id = 0, amountPaise = amt.toPaise(), category = cat, splitParentId = e.id, needsReview = false)
                RecordsRepo.indexExpense(db, n.copy(id = dao.insert(n)))
            }
        }
    }

    suspend fun delete(id: Long): ExpenseEntity? {
        val e = dao.get(id) ?: return null
        dao.delete(id)
        db.search().remove("e:$id")
        return e
    }

    suspend fun restore(e: ExpenseEntity) {
        val id = dao.insert(e.copy(id = 0))
        RecordsRepo.indexExpense(db, e.copy(id = id))
    }

    suspend fun putBudget(b: BudgetEntity) = db.budgets().put(b)
    suspend fun removeBudget(category: String) = db.budgets().remove(category)

    data class CashWallet(val withdrawn: BigDecimal, val received: BigDecimal, val spent: BigDecimal) {
        val inHand: BigDecimal get() = (withdrawn + received - spent)
    }

    /**
     * Cash in hand: ATM withdrawals (from SMS) and cash you received, less the cash spends you log.
     * Computed over everything recorded so it carries across months.
     */
    fun cashWallet(all: List<ExpenseEntity>): CashWallet {
        val cash = all.filter { it.method == "CASH" }
        val withdrawn = cash.filter { it.direction == "DEBIT" && it.category == "Cash" }.sumOf { it.amountPaise }.fromPaise()
        val received = cash.filter { it.direction == "CREDIT" }.sumOf { it.amountPaise }.fromPaise()
        val spent = cash.filter { it.direction == "DEBIT" && it.category != "Cash" }.sumOf { it.amountPaise }.fromPaise()
        return CashWallet(withdrawn, received, spent)
    }

    fun bySource(list: List<ExpenseEntity>): List<SourceTotal> = list.filter { it.direction == "DEBIT" && !it.isTransfer }
        .groupBy { it.sourceLabel() to (if (it.method == "CREDIT_CARD" || it.method == "DEBIT_CARD") it.bankKey else null) }
        .map { (k, v) -> SourceTotal(k.first, k.second, v.sumOf { it.amountPaise }.fromPaise()) }
        .sortedByDescending { it.total }

    /**
     * Marks bank-side credit card bill payments as transfers, so card spends are not counted twice.
     * Only entries newer than [afterId] are looked at, so a person's own later change is kept.
     * Returns the highest id checked.
     */
    suspend fun settleCardBills(afterId: Long): Long {
        val all = dao.allOnce()
        val ids = com.zeusvault.core.domain.MoneyFlow.billPayments(all).filter { it > afterId }.toSet()
        all.filter { it.id in ids }.forEach { dao.update(it.copy(isTransfer = true, category = "Transfers", needsReview = false)) }
        return all.maxOfOrNull { it.id } ?: afterId
    }

    fun totals(list: List<ExpenseEntity>): Pair<BigDecimal, BigDecimal> {
        val real = list.filter { !it.isTransfer }
        return real.filter { it.direction == "DEBIT" }.sumOf { it.amountPaise }.fromPaise() to real.filter { it.direction == "CREDIT" }.sumOf { it.amountPaise }.fromPaise()
    }

    /** Statement CSV import: date, description, debit, credit (header names are matched loosely). */
    suspend fun importCsv(text: String, records: List<VaultRecord>): Int {
        val lines = text.lines().filter { it.isNotBlank() }
        if (lines.size < 2) return 0
        val header = csvSplit(lines.first()).map { it.trim().lowercase() }
        fun col(vararg names: String) = header.indexOfFirst { h ->
            names.any { name -> Regex("\\b${Regex.escape(name)}\\b").containsMatchIn(h) }
        }
        val iDate = col("date"); val iDesc = col("description", "narration", "particulars", "remarks", "details")
        if (iDate < 0) return 0
        val iDebit = col("debit", "withdrawal", "dr"); val iCredit = col("credit", "deposit", "cr"); val iAmount = col("amount")
        var n = 0
        for (line in lines.drop(1)) {
            val c = csvSplit(line)
            val date = c.getOrNull(iDate)?.let { SmsParser.parseDate(it.trim()) ?: runCatching { LocalDate.parse(it.trim()) }.getOrNull() } ?: continue
            val desc = c.getOrNull(iDesc)?.trim() ?: "Statement entry"
            val debit = c.getOrNull(iDebit)?.let(SmsParser::money)
            val credit = c.getOrNull(iCredit)?.let(SmsParser::money)
            val amount = c.getOrNull(iAmount)?.let(SmsParser::money)
            val (amt, dir) = when {
                debit != null && debit.signum() > 0 -> debit to Direction.DEBIT
                credit != null && credit.signum() > 0 -> credit to Direction.CREDIT
                amount != null -> amount.abs() to (if (amount.signum() < 0) Direction.DEBIT else Direction.CREDIT)
                else -> continue
            }
            val clean = SmsParser.cleanPayee(desc)
            val cat = com.zeusvault.core.sms.Merchants.categorise(clean) ?: if (dir == Direction.CREDIT) "Income" else "Other"
            val ts = date.atTime(12, 0).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
            val t = ParsedTxn(amt, dir, desc, clean.ifBlank { desc }, SmsParser.payeeKey(clean), cat, null, null, Method.OTHER, date, ts, null, null, null, false, cat == "Other", "csv")
            if (ingest(t, "CSV", records) is IngestResult.Saved) n++
        }
        return n
    }

    private fun csvSplit(line: String): List<String> {
        val out = mutableListOf<String>()
        val sb = StringBuilder()
        var q = false
        var i = 0
        while (i < line.length) {
            val ch = line[i]
            when {
                ch == '"' && q && i + 1 < line.length && line[i + 1] == '"' -> { sb.append('"'); i++ }
                ch == '"' -> q = !q
                ch == ',' && !q -> { out += sb.toString(); sb.clear() }
                else -> sb.append(ch)
            }
            i++
        }
        out += sb.toString()
        return out
    }
}

class RemindersRepo(private val db: VaultDatabase, private val records: RecordsRepo, private val clock: () -> Long = System::currentTimeMillis) {
    private val dao = db.reminders()

    @Volatile private var leadCache: Map<String, Int> = emptyMap()
    private val leadFlow = MutableStateFlow<Map<String, Int>>(emptyMap())
    private fun leadOverrides() = leadCache
    suspend fun loadLeadOverrides() {
        val loaded = db.kv().withPrefix("lead:").associate { it.key.removePrefix("lead:") to (it.value.toIntOrNull() ?: 7) }
        leadCache = loaded
        leadFlow.value = loaded
    }

    fun dues(today: LocalDate): Flow<List<DueItem>> =
        combine(
            combine(records.all(), dao.custom(), db.attachments().withExpiry()) { r, c, a -> Triple(r, c, a) },
            combine(db.lists().wishes(), dao.states(), leadFlow) { w, s, leads -> Triple(w, s, leads) },
        ) { (r, c, a), (w, s, leads) ->
            DueEngine.compute(r, c, a, w, s, today, clock(), leadOverrides = leads)
        }

    suspend fun duesOnce(today: LocalDate): List<DueItem> = DueEngine.compute(
        records.allOnce(), dao.customOnce(), db.attachments().all().filter { it.expiry != null }, db.lists().wishes().first(), dao.statesOnce(), today, clock(), leadOverrides = leadOverrides(),
    )

    suspend fun setLead(ruleKey: String, days: Int) {
        db.kv().put(KvEntity("lead:$ruleKey", days.toString()))
        loadLeadOverrides()
    }

    fun states() = dao.states()
    fun custom() = dao.custom()

    /** Dues marked paid in the last 30 days (by you or from a bank SMS), so a wrong match can be undone. */
    fun recentlyPaid(today: LocalDate): Flow<List<Pair<DueItem, ReminderStateEntity>>> =
        combine(records.all(), dao.custom(), db.attachments().withExpiry(), db.lists().wishes(), dao.states()) { r, c, a, w, s ->
            val since = clock() - 30 * 86_400_000L
            val paid = s.filter { it.status == "PAID" && it.at >= since }
            val byKey = paid.associateBy { it.key }
            DueEngine.compute(r, c, a, w, s - paid.toSet(), today, clock(), leadOverrides = leadOverrides())
                .mapNotNull { d -> byKey[d.key]?.let { d to it } }
                .sortedByDescending { it.second.at }
        }

    suspend fun markPaid(key: String, auto: Boolean = false, expenseId: Long? = null) =
        dao.putState(ReminderStateEntity(key, "PAID", clock(), expenseId = expenseId, auto = auto))

    suspend fun undo(key: String) = dao.clearState(key)

    suspend fun snooze(key: String, until: Long) = dao.putState(ReminderStateEntity(key, "SNOOZED", clock(), snoozeUntil = until))

    suspend fun putCustom(c: CustomReminderEntity) = dao.putCustom(c)
    suspend fun deleteCustom(id: Long) = dao.deleteCustom(id)

    /** Closing the loop: a matching payment SMS marks the reminder paid. */
    suspend fun matchPayment(e: ExpenseEntity, today: LocalDate): DueItem? {
        val facts = PaymentFacts(e.amountPaise.fromPaise(), e.direction == "CREDIT", e.isTransfer && e.direction == "CREDIT", e.bankKey, e.last4, e.payee, e.timestamp.toLocalDate())
        val hit = PaymentMatcher.match(facts, duesOnce(today)) ?: return null
        markPaid(hit.key, auto = true, expenseId = e.id)
        return hit
    }
}

class PlanningRepo(private val db: VaultDatabase, private val records: RecordsRepo, private val clock: () -> Long = System::currentTimeMillis) {
    private val dao = db.planning()

    fun netWorth() = records.all().map { NetWorthCalc.compute(it) }
    fun snapshots() = dao.netWorth()

    /** Keep one snapshot per month (the latest), feeding the net worth trend. */
    suspend fun snapshotNow(today: LocalDate = LocalDate.now()) {
        val nw = NetWorthCalc.compute(records.allOnce(), today)
        if (nw.totalAssets.signum() == 0 && nw.totalLiabilities.signum() == 0) return
        dao.putNetWorth(NetWorthCalc.snapshot(nw, YearMonth.from(today), clock()))
    }

    suspend fun putSnapshot(n: NetWorthEntity) = dao.putNetWorth(n)

    fun cashFlow(month: YearMonth) = dao.cashFlow(month.toString()).map { it?.let { c -> CashFlowLines.parse(c.linesJson) } ?: CashFlowLines.default() }
    suspend fun putCashFlow(month: YearMonth, lines: List<CashFlowLine>) = dao.putCashFlow(CashFlowEntity(month.toString(), CashFlowLines.encode(lines)))

    fun review(year: Int) = dao.review(year)
    suspend fun putReview(r: AnnualReviewEntity) = dao.putReview(r)

    fun changeLog() = db.changeLog().recent()
    suspend fun updateChange(c: ChangeLogEntity) = db.changeLog().update(c)
}

data class CashFlowLine(val label: String, val income: Boolean, val planned: BigDecimal?, val actual: BigDecimal?)

/** The booklet's monthly cash flow page: 10 income and expense lines with planned and actual amounts. */
object CashFlowLines {
    fun default() = listOf(
        CashFlowLine("Salary or business income", true, null, null),
        CashFlowLine("Other income", true, null, null),
        CashFlowLine("Household and groceries", false, null, null),
        CashFlowLine("Rent or EMI", false, null, null),
        CashFlowLine("Utilities and bills", false, null, null),
        CashFlowLine("Insurance premiums", false, null, null),
        CashFlowLine("Education", false, null, null),
        CashFlowLine("Travel and fuel", false, null, null),
        CashFlowLine("Investments and savings", false, null, null),
        CashFlowLine("Other spending", false, null, null),
    )

    fun parse(json: String): List<CashFlowLine> = runCatching {
        val a = JSONArray(json)
        (0 until a.length()).map { i ->
            val o = a.getJSONObject(i)
            CashFlowLine(o.getString("l"), o.getBoolean("i"), o.optString("p").toBigDecimalOrNull(), o.optString("a").toBigDecimalOrNull())
        }
    }.getOrDefault(default())

    fun encode(lines: List<CashFlowLine>) = JSONArray().apply {
        lines.forEach { put(JSONObject().put("l", it.label).put("i", it.income).put("p", it.planned?.toPlainString() ?: "").put("a", it.actual?.toPlainString() ?: "")) }
    }.toString()

    fun balance(lines: List<CashFlowLine>, planned: Boolean): BigDecimal = lines.fold(BigDecimal.ZERO) { acc, l ->
        val v = (if (planned) l.planned else l.actual) ?: BigDecimal.ZERO
        if (l.income) acc + v else acc - v
    }

    /** Actual expense lines pre-filled from the month's SMS expenses, by category. */
    fun fromExpenses(lines: List<CashFlowLine>, expenses: List<ExpenseEntity>): List<CashFlowLine> {
        val by = Budgets.spendByCategory(expenses)
        fun sum(vararg cats: String) = cats.fold(BigDecimal.ZERO) { a, c -> a + (by[c] ?: BigDecimal.ZERO) }
        val income = expenses.filter { it.direction == "CREDIT" && !it.isTransfer && it.category == "Income" }.sumOf { it.amountPaise }.fromPaise()
        val map = mapOf(
            0 to income,
            2 to sum("Groceries", "Food", "Personal care"),
            3 to sum("Rent", "EMI"),
            4 to sum("Bills"),
            5 to sum("Insurance"),
            6 to sum("Education"),
            7 to sum("Travel", "Fuel"),
            8 to sum("Investments"),
            9 to sum("Shopping", "Health", "Entertainment", "Gifts and donations", "Cash", "Other"),
        )
        return lines.mapIndexed { i, l -> map[i]?.takeIf { it.signum() > 0 }?.let { l.copy(actual = it) } ?: l }
    }
}

class ListsRepo(private val db: VaultDatabase, private val clock: () -> Long = System::currentTimeMillis) {
    private val dao = db.lists()
    fun wishes() = dao.wishes()
    fun shop() = dao.shop()
    suspend fun wish(id: Long) = dao.wish(id)

    suspend fun putWish(w: WishItemEntity): Long {
        val old = if (w.id != 0L) dao.wish(w.id) else null
        // The app keeps a small price history as you update the price seen.
        val history = JSONArray(old?.priceHistoryJson ?: "[]")
        if (w.priceSeenPaise != null && w.priceSeenPaise != old?.priceSeenPaise) {
            history.put(JSONObject().put("d", w.priceSeenDate ?: LocalDate.now().toString()).put("p", w.priceSeenPaise))
        }
        val first = old?.firstPricePaise ?: w.priceSeenPaise
        val saved = w.copy(priceHistoryJson = history.toString(), firstPricePaise = first, createdAt = old?.createdAt ?: clock())
        return if (w.id == 0L) dao.putWish(saved) else { dao.putWish(saved); w.id }
    }

    suspend fun deleteWish(id: Long) = dao.deleteWish(id)

    suspend fun addShop(text: String) = dao.putShop(ShopItemEntity(text = text.trim(), position = dao.maxPosition() + 1))
    suspend fun putShop(s: ShopItemEntity) = dao.putShop(s)
    suspend fun deleteShop(id: Long) = dao.deleteShop(id)
    suspend fun clearTicked() = dao.clearTicked()
}

/** Vault-scoped settings (kept inside the encrypted database, so the decoy has its own). */
class VaultPrefs(private val db: VaultDatabase) {
    suspend fun get(key: String): String? = db.kv().get(key)
    suspend fun put(key: String, value: String) = db.kv().put(KvEntity(key, value))
    suspend fun remove(key: String) = db.kv().remove(key)
    fun observe(key: String) = db.kv().observe(key).map { it?.value }
}
