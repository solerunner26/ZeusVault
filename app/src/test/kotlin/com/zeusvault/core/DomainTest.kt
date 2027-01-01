package com.zeusvault.core

import com.zeusvault.autofill.LoginMatcher
import com.zeusvault.core.crypto.GeneratorOptions
import com.zeusvault.core.crypto.PasswordCheck
import com.zeusvault.core.crypto.PasswordGenerator
import com.zeusvault.core.crypto.PasswordStrength
import com.zeusvault.core.crypto.Strength
import com.zeusvault.core.data.CashFlowLines
import com.zeusvault.core.data.CustomReminderEntity
import com.zeusvault.core.data.ExpenseEntity
import com.zeusvault.core.data.NetWorthEntity
import com.zeusvault.core.data.ReminderStateEntity
import com.zeusvault.core.data.WishItemEntity
import com.zeusvault.core.data.BudgetEntity
import com.zeusvault.core.domain.Budgets
import com.zeusvault.core.domain.DueEngine
import com.zeusvault.core.domain.DueStatus
import com.zeusvault.core.domain.MoneyLent
import com.zeusvault.core.domain.NetWorthCalc
import com.zeusvault.core.domain.NomineeCheck
import com.zeusvault.core.domain.NomineeIssueKind
import com.zeusvault.core.domain.NoticePlanner
import com.zeusvault.core.domain.NoticeSlot
import com.zeusvault.core.domain.PayKind
import com.zeusvault.core.domain.PaymentFacts
import com.zeusvault.core.domain.PaymentMatcher
import com.zeusvault.core.domain.People
import com.zeusvault.core.domain.Repayment
import com.zeusvault.core.domain.Repayments
import com.zeusvault.core.domain.Subscriptions
import com.zeusvault.core.domain.VaultRecord
import com.zeusvault.core.domain.Wishlist
import com.zeusvault.core.domain.titleFor
import com.zeusvault.core.reports.ReportBuilder
import com.zeusvault.core.reports.ReportOptions
import com.zeusvault.core.schema.AssetClass
import com.zeusvault.core.schema.Category
import com.zeusvault.core.schema.DueRule
import com.zeusvault.core.schema.FieldType
import com.zeusvault.core.schema.LiabilityClass
import com.zeusvault.core.schema.Registry
import com.zeusvault.scan.OcrFields
import com.zeusvault.ui.screens.CsvExport
import com.zeusvault.ui.screens.PasswordCsv
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.math.BigDecimal
import java.time.LocalDate
import java.time.ZoneId

class DomainTest {
    private val today = LocalDate.of(2026, 12, 15)
    private val now = today.atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli() + 9 * 3_600_000
    private var nextId = 1L

    private fun rec(type: String, vararg f: Pair<String, String>, id: Long = nextId++, lastChecked: LocalDate? = today) =
        Registry.type(type).let { t -> VaultRecord(id, t, f.toMap(), t.titleFor(f.toMap()), "", "${t.code} 01", lastChecked = lastChecked, updatedAt = now) }

    @Test fun schemaIsConsistent() {
        val ids = Registry.types.map { it.id }
        assertEquals(ids.size, ids.toSet().size)
        assertTrue("47+ record types", Registry.types.size >= 47)
        Category.booklet.forEach { c -> assertTrue("${c.title} has types", Registry.inCategory(c).isNotEmpty()) }
        Registry.types.forEach { t ->
            val keys = t.fields.map { it.key }.toSet()
            assertEquals("unique fields in ${t.id}", t.fields.size, keys.size)
            t.titleKeys.forEach { assertTrue("${t.id}.$it", it in keys) }
            t.brandKey?.let { assertTrue("${t.id} brand $it", it in keys) }
            t.nomineeKey?.let { assertTrue("${t.id} nominee", it in keys) }
            t.holderKey?.let { assertTrue("${t.id} holder", it in keys) }
            t.valueKeys.forEach { assertTrue("${t.id} value $it", it in keys) }
            t.dues.forEach { d ->
                val ks = when (d) {
                    is DueRule.Periodic -> listOfNotNull(d.nextKey, d.startKey, d.freqKey, d.amountKey, d.endKey)
                    is DueRule.MonthlyFromStart -> listOfNotNull(d.startKey, d.endKey, d.amountKey)
                    is DueRule.MonthlyDay -> listOfNotNull(d.dayKey, d.amountKey)
                    is DueRule.OnDate -> listOfNotNull(d.dateKey, d.amountKey)
                    is DueRule.MonthYear -> listOf(d.key)
                    is DueRule.Yearly -> listOfNotNull(d.amountKey)
                }
                ks.forEach { assertTrue("${t.id} due key $it", it in keys) }
            }
            t.fields.filter { it.type == FieldType.CHOICE }.forEach { assertTrue("${t.id}.${it.key} has choices", it.choices.isNotEmpty()) }
        }
        // Card PINs and CVVs are never fields.
        assertTrue(Registry.types.flatMap { it.fields }.none { it.key.contains("cvv") || it.key.contains("upi_pin") || it.key == "card_pin" })
        // Secret fields: passwords and full card numbers.
        assertTrue(Registry.type("online_account").field("password")!!.secret)
        assertTrue(Registry.type("credit_card").field("number")!!.secret)
        assertTrue(Registry.type("bank_account").field("account_no")!!.private)
    }

    @Test fun premiumRollsForwardWhenPaid() {
        val lic = rec("life_insurance", "company" to "LIC", "plan" to "LIC Jeevan Anand", "premium" to "24580", "frequency" to "Yearly", "start" to "2012-12-20", "maturity" to "2033-12-20", "holder" to "You", "policy_no" to "1")
        val dues = DueEngine.compute(listOf(lic), emptyList(), emptyList(), emptyList(), emptyList(), today, now)
        val premium = dues.first { it.payKind == PayKind.PREMIUM }
        assertEquals(LocalDate.of(2026, 12, 20), premium.date)
        assertEquals(BigDecimal("24580"), premium.amount)
        assertEquals(DueStatus.OPEN, premium.status)
        assertEquals("LIC Jeevan Anand premium", premium.title)
        val paid = listOf(ReminderStateEntity(premium.key, "PAID", now))
        val after = DueEngine.compute(listOf(lic), emptyList(), emptyList(), emptyList(), paid, today, now)
        assertEquals(LocalDate.of(2027, 12, 20), after.first { it.payKind == PayKind.PREMIUM }.date)
    }

    @Test fun overdueEmiCardBillExpiryAndPpf() {
        val loan = rec("property_loan", "title" to "Home loan", "lender" to "HDFC", "emi" to "31200", "emi_start" to "2021-04-05", "emi_end" to "2041-03-05", "loan_no" to "9")
        val card = rec("credit_card", "bank" to "RBL Bank", "due_day" to "22", "valid_till" to "01/27", "last4" to "4295", "holder" to "You")
        val ppf = rec("ppf", "bank" to "Post office", "account_no" to "1", "holder" to "You")
        val dues = DueEngine.compute(listOf(loan, card, ppf), emptyList(), emptyList(), emptyList(), emptyList(), today, now)
        val emiOverdue = dues.filter { it.payKind == PayKind.EMI && it.status == DueStatus.OVERDUE }.map { it.date }
        assertEquals(listOf(LocalDate.of(2026, 11, 5), LocalDate.of(2026, 12, 5)), emiOverdue)
        // A loan added today shows no old EMIs as overdue.
        val fresh = loan.copy(createdAt = now)
        assertTrue(DueEngine.compute(listOf(fresh), emptyList(), emptyList(), emptyList(), emptyList(), today, now).none { it.status == DueStatus.OVERDUE })
        assertEquals(LocalDate.of(2027, 1, 5), dues.first { it.payKind == PayKind.EMI && it.status == DueStatus.OPEN }.date)
        val bill = dues.first { it.payKind == PayKind.CARD_BILL && it.status == DueStatus.OPEN }
        assertEquals(LocalDate.of(2026, 12, 22), bill.date)
        assertEquals("4295", bill.cardLast4)
        assertEquals(LocalDate.of(2027, 1, 31), dues.first { it.title.endsWith("card expiry") }.date)
        assertEquals(LocalDate.of(2027, 3, 31), dues.first { it.what == "PPF deposit" }.date)
        // Overdue first.
        assertEquals(DueStatus.OVERDUE, dues.first().status)
    }

    @Test fun customRemindersAndMonthView() {
        val c = CustomReminderEntity(1, "Society maintenance", "2026-10-10", 350000, "MONTHLY")
        val dues = DueEngine.compute(emptyList(), listOf(c), emptyList(), emptyList(), emptyList(), today, now)
        assertTrue(dues.any { it.date == LocalDate.of(2026, 12, 10) && it.status == DueStatus.OVERDUE })
        assertEquals(LocalDate.of(2027, 1, 10), dues.first { it.status == DueStatus.OPEN }.date)
        val month = DueEngine.month(emptyList(), listOf(c), java.time.YearMonth.of(2027, 2), emptyList())
        assertEquals(LocalDate.of(2027, 2, 10), month.single().date)
    }

    @Test fun snoozeAndCancelledSubscriptions() {
        val sub = rec("subscription", "service" to "Netflix", "amount" to "649", "cycle" to "Monthly", "next_renewal" to "2026-12-18", "status" to "Active")
        val dues = DueEngine.compute(listOf(sub), emptyList(), emptyList(), emptyList(), emptyList(), today, now)
        val k = dues.first().key
        val snoozed = DueEngine.compute(listOf(sub), emptyList(), emptyList(), emptyList(), listOf(ReminderStateEntity(k, "SNOOZED", now, snoozeUntil = now + 1000)), today, now)
        assertEquals(DueStatus.SNOOZED, snoozed.first().status)
        val cancelled = sub.copy(fields = sub.fields + ("status" to "Cancelled"))
        assertTrue(DueEngine.compute(listOf(cancelled), emptyList(), emptyList(), emptyList(), emptyList(), today, now).isEmpty())
    }

    @Test fun noticePlanner() {
        val lic = rec("life_insurance", "company" to "LIC", "plan" to "LIC premium", "premium" to "24580", "frequency" to "Yearly", "next_due" to "2026-12-18", "holder" to "You", "policy_no" to "1")
        val items = DueEngine.compute(listOf(lic), emptyList(), emptyList(), emptyList(), emptyList(), today, now)
        val morning = NoticePlanner.notices(items, today, NoticeSlot.MORNING)
        assertEquals("LIC premium premium due in 3 days", morning.single().text)
        assertTrue(NoticePlanner.notices(items, today, NoticeSlot.EVENING).isEmpty())
        assertEquals(1, NoticePlanner.notices(items, LocalDate.of(2026, 12, 18), NoticeSlot.EVENING).size)
        assertTrue(NoticePlanner.notices(items, LocalDate.of(2026, 12, 1), NoticeSlot.MORNING).isEmpty())
        val overdueNext = DueEngine.compute(listOf(lic), emptyList(), emptyList(), emptyList(), emptyList(), LocalDate.of(2026, 12, 19), now)
        assertTrue(NoticePlanner.notices(overdueNext, LocalDate.of(2026, 12, 19), NoticeSlot.MORNING).single().overdue)
        assertTrue(NoticePlanner.notices(overdueNext, LocalDate.of(2026, 12, 21), NoticeSlot.MORNING).isEmpty())
    }

    @Test fun paymentSmsMarksTheRightDue() {
        val lic = rec("life_insurance", "company" to "LIC", "plan" to "Jeevan Anand", "premium" to "24580", "frequency" to "Yearly", "next_due" to "2026-12-20", "holder" to "You", "policy_no" to "1")
        val card = rec("credit_card", "bank" to "RBL Bank", "due_day" to "22", "last4" to "4295", "holder" to "You")
        val dues = DueEngine.compute(listOf(lic, card), emptyList(), emptyList(), emptyList(), emptyList(), today, now)
        val hit = PaymentMatcher.match(PaymentFacts(BigDecimal("24600"), false, false, "sbi", "4821", "LIC Of India", today), dues)
        assertEquals(PayKind.PREMIUM, hit?.payKind)
        assertNull(PaymentMatcher.match(PaymentFacts(BigDecimal("30000"), false, false, "sbi", "4821", "LIC", today), dues))
        assertNull(PaymentMatcher.match(PaymentFacts(BigDecimal("24580"), false, false, "sbi", "4821", "Amazon", today), dues))
        val bill = PaymentMatcher.match(PaymentFacts(BigDecimal("12340"), true, true, "rbl", "4295", "Card payment", today.plusDays(5)), dues)
        assertEquals(PayKind.CARD_BILL, bill?.payKind)
        assertNull(PaymentMatcher.match(PaymentFacts(BigDecimal("12340"), true, true, "rbl", "1111", "Card payment", today), dues))
    }

    @Test fun netWorthAndTrend() {
        val records = listOf(
            rec("property", "address" to "Flat", "current_value" to "11800000"),
            rec("mutual_fund", "fund_house" to "Axis", "scheme" to "ELSS", "folio" to "1", "current_value" to "382400"),
            rec("bank_account", "bank" to "SBI", "holders" to "You", "account_no" to "4821", "balance" to "100000"),
            rec("gold_item", "item_type" to "Necklace", "current_value" to "150000"),
            rec("property_loan", "lender" to "HDFC", "loan_no" to "1", "loan_amount" to "4200000", "outstanding" to "3380000"),
            rec("money_lent", "direction" to "I lent", "person" to "Kiran", "amount" to "20000", "date" to "2026-11-01"),
            rec("money_lent", "direction" to "I borrowed", "person" to "Neha", "amount" to "5000", "date" to "2026-11-01"),
        )
        val nw = NetWorthCalc.compute(records, today)
        assertEquals(BigDecimal("11800000"), nw.assets[AssetClass.PROPERTY])
        assertEquals(BigDecimal("150000"), nw.assets[AssetClass.GOLD_SILVER])
        assertEquals(BigDecimal("20000"), nw.assets[AssetClass.RECEIVABLE])
        assertEquals(BigDecimal("3380000"), nw.liabilities[LiabilityClass.LOANS])
        assertEquals(BigDecimal("5000"), nw.liabilities[LiabilityClass.OWED])
        assertEquals(BigDecimal("12452400").subtract(BigDecimal("3385000")), nw.net)
        val snaps = listOf(NetWorthEntity("2026-10", 100_00, 50_00, 0), NetWorthEntity("2026-11", 150_00, 50_00, 0), NetWorthEntity("2026-12", 170_00, 40_00, 0))
        val t = NetWorthCalc.trend(snaps)
        assertEquals(BigDecimal("80.00"), t.changeFromFirst)
        assertEquals(BigDecimal("30.00"), t.changeFromLast)
        assertEquals("2026-11", t.bestMonth)
    }

    @Test fun nomineeCheck() {
        val aarav = rec("family_member", "relation" to "Child", "name" to "Aarav", "dob" to "2015-06-01")
        val meera = rec("family_member", "relation" to "Spouse", "name" to "Meera", "dob" to "1990-03-12")
        val people = mapOf(People.link(aarav.id) to "Aarav", People.link(meera.id) to "Meera")
        val ok = rec("bank_account", "bank" to "SBI", "holders" to "You", "account_no" to "1", "nominee" to People.link(meera.id))
        val missing = rec("bank_account", "bank" to "HDFC", "holders" to "You", "account_no" to "2")
        val minor = rec("mutual_fund", "fund_house" to "Axis", "scheme" to "ELSS", "folio" to "3", "nominee" to People.link(aarav.id))
        val stranger = rec("fixed_deposit", "bank" to "SBI", "holder" to "You", "amount" to "1", "start" to "2026-01-01", "maturity" to "2027-01-01", "nominee" to "Somebody Else")
        val stale = rec("life_insurance", "company" to "LIC", "holder" to "You", "policy_no" to "1", "nominee" to People.link(meera.id), lastChecked = today.minusYears(2))
        val selfNom = rec("fixed_deposit", "bank" to "SBI", "holder" to People.link(meera.id), "amount" to "1", "start" to "2026-01-01", "maturity" to "2027-01-01", "nominee" to People.link(meera.id))
        val r = NomineeCheck.run(listOf(aarav, meera, ok, missing, minor, stranger, stale, selfNom), today, people)
        assertEquals(6, r.checked)
        assertEquals(1, r.ok)
        fun kinds(x: VaultRecord) = r.issues.filter { it.record.id == x.id }.map { it.kind }
        assertEquals(listOf(NomineeIssueKind.MISSING), kinds(missing))
        assertEquals(listOf(NomineeIssueKind.MINOR_NO_GUARDIAN), kinds(minor))
        assertEquals(listOf(NomineeIssueKind.UNKNOWN_PERSON), kinds(stranger))
        assertEquals(listOf(NomineeIssueKind.STALE), kinds(stale))
        assertEquals(listOf(NomineeIssueKind.SELF), kinds(selfNom))
        // A guardian named in the will clears the minor issue.
        val will = rec("will_succession", "will_location" to "Locker", "guardian" to "Kiran")
        assertTrue(NomineeCheck.run(listOf(aarav, minor, will), today, people).issues.none { it.kind == NomineeIssueKind.MINOR_NO_GUARDIAN })
    }

    @Test fun moneyLent() {
        val r = rec("money_lent", "direction" to "I lent", "person" to "Kiran", "amount" to "20000", "date" to "2026-06-15", "due" to "2026-12-01",
            "repayments" to Repayments.encode(listOf(Repayment(LocalDate.of(2026, 9, 1), BigDecimal("5000")))))
        val st = MoneyLent.status(r, today)
        assertEquals(BigDecimal("15000"), st.outstanding)
        assertTrue(st.overdue)
        assertEquals("Overdue", st.label)
        val withInterest = rec("money_lent", "direction" to "I lent", "person" to "X", "amount" to "36500", "date" to "2026-12-05", "interest" to "10")
        assertEquals(BigDecimal("100.00"), MoneyLent.status(withInterest, today).interest)
        val settled = rec("money_lent", "direction" to "I borrowed", "person" to "Neha", "amount" to "1000", "date" to "2026-11-01", "repayments" to Repayments.encode(listOf(Repayment(today, BigDecimal("1000")))))
        assertTrue(MoneyLent.status(settled, today).settled)
        val sum = MoneyLent.summary(listOf(r, settled), today, emptyMap())
        assertEquals(BigDecimal("15000"), sum.owedToYou)
        assertEquals(1, sum.overdue)
    }

    @Test fun subscriptions() {
        val a = rec("subscription", "service" to "Netflix", "amount" to "649", "cycle" to "Monthly", "next_renewal" to "2026-12-20", "last_used" to "2026-09-01")
        val b = rec("subscription", "service" to "Google One", "amount" to "1300", "cycle" to "Yearly", "next_renewal" to "2027-04-01", "trial_ends" to "2026-12-18")
        val c = rec("subscription", "service" to "Gym", "amount" to "999", "cycle" to "Monthly", "next_renewal" to "2026-12-20", "status" to "Cancelled")
        val s = Subscriptions.summary(listOf(a, b, c), today)
        assertEquals(2, s.active)
        assertEquals(BigDecimal("757.33"), s.monthly)
        assertEquals(listOf(b), s.trialsEnding)
        assertEquals(listOf(a), s.unused)
        fun e(day: Int, month: Int) = ExpenseEntity(amountPaise = 11900, direction = "DEBIT", payee = "Spotify", payeeKey = "spotify", category = "Entertainment", method = "UPI", source = "SMS",
            timestamp = LocalDate.of(2026, month, day).atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli())
        val found = Subscriptions.detect(listOf(e(3, 9), e(3, 10), e(2, 11), e(3, 12)), emptySet())
        assertEquals("Monthly", found.single().cycle)
        assertTrue(Subscriptions.detect(listOf(e(3, 9), e(3, 10), e(2, 11)), setOf("spotify")).isEmpty())
    }

    @Test fun budgetsAndPace() {
        fun e(cat: String, rupees: Long, dir: String = "DEBIT", transfer: Boolean = false) = ExpenseEntity(amountPaise = rupees * 100, direction = dir, payee = "x", payeeKey = "x", category = cat, method = "UPI", source = "SMS", timestamp = now, isTransfer = transfer)
        val budgets = listOf(BudgetEntity("Food", 9700_00), BudgetEntity("Groceries", 14000_00, rollover = true))
        val v = Budgets.view(java.time.YearMonth.of(2026, 12), budgets, listOf(e("Food", 8920), e("Groceries", 11240), e("Food", 100, "CREDIT"), e("Transfers", 5000, transfer = true)), listOf(e("Groceries", 12000)), today)
        val food = v.lines.first { it.category == "Food" }
        assertEquals(BigDecimal("8820.00"), food.spent)
        assertEquals(91, food.percent)
        assertTrue(food.aheadOfPace)
        val groc = v.lines.first { it.category == "Groceries" }
        assertEquals(BigDecimal("16000.00"), groc.limit)
        assertEquals(16, v.daysLeft)
        assertEquals(1, Budgets.alertLevel(food, budgets[0]))
    }

    @Test fun wishlist() {
        val a = WishItemEntity(1, "Soundbar", priceSeenPaise = 18490_00, targetPaise = 14999_00, createdAt = 0)
        val b = WishItemEntity(2, "Air fryer", priceSeenPaise = 7990_00, targetPaise = 7990_00, createdAt = 0)
        val c = WishItemEntity(3, "Headphones", status = "BOUGHT", firstPricePaise = 6990_00, pricePaidPaise = 5490_00, createdAt = 0)
        assertFalse(Wishlist.atTarget(a)); assertTrue(Wishlist.atTarget(b))
        assertEquals(22989_00, Wishlist.plannedSpend(listOf(a, b, c)))
        assertEquals(1500_00L, Wishlist.saving(c))
        assertEquals("Sony Ht S20r Soundbar", Wishlist.nameFromLink("https://www.amazon.in/Sony-HT-S20R-Soundbar/dp/B09X123?ref=x"))
        val (name, link) = Wishlist.parseShared("Check out this Philips Air Fryer HD9200\nhttps://www.flipkart.com/philips-air-fryer/p/itm123")
        assertEquals("Philips Air Fryer HD9200", name)
        assertEquals("https://www.flipkart.com/philips-air-fryer/p/itm123", link)
        val exp = ExpenseEntity(id = 9, amountPaise = 5490_00, direction = "DEBIT", payee = "Amazon", payeeKey = "amazon", category = "Shopping", method = "CREDIT_CARD", source = "SMS", timestamp = now)
        assertEquals(9L, Wishlist.matchExpense(c, listOf(exp), now + 86_400_000, 5490_00)?.id)
    }

    @Test fun passwords() {
        val gen = PasswordGenerator(listOf("alpha", "bravo", "charlie", "delta"))
        val p = gen.generate(GeneratorOptions(length = 20))
        assertEquals(20, p.length)
        assertTrue(p.any { it.isUpperCase() } && p.any { it.isLowerCase() } && p.any { it.isDigit() } && p.any { !it.isLetterOrDigit() })
        assertEquals(8, gen.generate(GeneratorOptions(length = 2)).length)
        assertEquals(64, gen.generate(GeneratorOptions(length = 200)).length)
        val noLook = gen.generate(GeneratorOptions(length = 64, avoidLookAlikes = true))
        assertTrue(noLook.none { it in PasswordGenerator.LOOK_ALIKES })
        assertEquals(5, gen.generate(GeneratorOptions(passphrase = true, words = 5)).split('-').size)
        assertEquals(Strength.VERY_WEAK, PasswordStrength.estimate("password123"))
        assertEquals(Strength.VERY_WEAK, PasswordStrength.estimate("1234"))
        assertTrue(PasswordStrength.estimate("t7#Kq2v!Lm9xRz4@Wd8e").score >= Strength.STRONG.score)
        val issues = PasswordCheck.check(listOf(Triple(1L, "A", "same-Pass-1!x"), Triple(2L, "B", "same-Pass-1!x"), Triple(3L, "C", "abc"), Triple(4L, "D", "t7#Kq2v!Lm9xRz4@Wd8e")), mapOf(4L to 0L), 400L * 86_400_000)
        assertTrue(issues.first { it.recordId == 1L }.reused)
        assertTrue(issues.first { it.recordId == 3L }.weak)
        assertTrue(issues.first { it.recordId == 4L }.old)
    }

    @Test fun passwordCsvFormats() {
        val google = "name,url,username,password,note\nHDFC,https://netbanking.hdfcbank.com,5038,\"p,w\"\"1\",\n"
        val g = PasswordCsv.parse(google).single()
        assertEquals("p,w\"1", g.password); assertEquals("HDFC", g.name)
        val apple = "Title,URL,Username,Password,Notes,OTPAuth\n,https://x.com/login,me,secret,hello,\n"
        val a = PasswordCsv.parse(apple).single()
        assertEquals("x.com", a.name); assertEquals("hello", a.note)
        assertTrue(PasswordCsv.parse("a,b\n1,2").isEmpty())
    }

    @Test fun autofillMatchesByPackageOrDomainOnly() {
        val login = rec("login", "name" to "HDFC", "website" to "https://netbanking.hdfcbank.com/login", "package" to "com.snapwork.hdfc")
        assertTrue(LoginMatcher.matches(login, "com.snapwork.hdfc", null))
        assertFalse(LoginMatcher.matches(login, "com.snapwork.hdfc.fake", null))
        assertTrue(LoginMatcher.matches(login, "com.android.chrome", "www.hdfcbank.com"))
        assertFalse(LoginMatcher.matches(login, "com.android.chrome", "hdfcbank.com.evil.in"))
        assertFalse(LoginMatcher.matches(login, "com.android.chrome", "hdfc-bank.com"))
        // Non-browser apps claiming a spoofed webDomain must never receive website credentials.
        assertFalse(LoginMatcher.matches(login, "com.evil.phish", "www.hdfcbank.com"))
        assertEquals("onlinesbi.sbi", LoginMatcher.registrable("retail.onlinesbi.sbi"))
        assertEquals("irctc.co.in", LoginMatcher.registrable("www.irctc.co.in"))
    }

    @Test fun reportsNeverPrintSecretsUnlessAsked() {
        val acct = rec("bank_account", "bank" to "SBI", "holders" to "You", "account_no" to "12345674821", "ifsc" to "SBIN0001234")
        val login = rec("login", "name" to "HDFC", "username" to "5038")
        val block = ReportBuilder.recordBlock(acct, emptyMap(), ReportOptions())
        assertEquals("XXXX 4821", block.rows.first { it.label == "Account number" }.value)
        assertEquals("SBIN0001234", block.rows.first { it.label == "IFSC" }.value)
        val full = ReportBuilder.recordBlock(acct, emptyMap(), ReportOptions(hideFullNumbers = false))
        assertEquals("12345674821", full.rows.first { it.label == "Account number" }.value)
        assertTrue(ReportBuilder.recordBlock(login, emptyMap(), ReportOptions(), mapOf("password" to "hunter2")).rows.none { it.value == "hunter2" })
        assertTrue(ReportBuilder.recordBlock(login, emptyMap(), ReportOptions(includePasswords = true), mapOf("password" to "hunter2")).rows.any { it.value == "hunter2" })
        val doc = ReportBuilder.vault(listOf(acct, login), Category.booklet, emptyMap(), ReportOptions())
        assertEquals(listOf("Banking"), doc.sections.map { it.heading })
    }

    @Test fun emergencySheetFillsFromRecords() {
        val meera = rec("family_member", "relation" to "Spouse", "name" to "Meera", "mobile" to "9825012345")
        val people = mapOf(People.link(meera.id) to "Meera")
        val control = rec("vault_control", "primary_contact" to People.link(meera.id))
        val ca = rec("key_person", "role" to "Chartered accountant", "name" to "R. Mehta", "contact1" to "9898044120")
        val doc = rec("document_location", "document" to "Insurance policies", "original_location" to "Steel cupboard, file 2")
        val sheet = ReportBuilder.emergencySheet(listOf(meera, control, ca, doc), people)
        assertEquals("Meera, spouse · 9825012345", sheet.people[0].value)
        assertTrue(sheet.people[2].value.startsWith("R. Mehta"))
        assertEquals("Steel cupboard, file 2", sheet.places[0].value)
        assertEquals("Not added yet", sheet.places[2].value)
    }

    @Test fun cashFlow() {
        val lines = CashFlowLines.default().mapIndexed { i, l -> l.copy(planned = BigDecimal(if (i == 0) 86500 else 5000), actual = BigDecimal(if (i == 0) 86500 else 4000)) }
        assertEquals(BigDecimal(86500 + 5000 - 5000 * 8), CashFlowLines.balance(lines, true))
        assertEquals(lines, CashFlowLines.parse(CashFlowLines.encode(lines)))
        val exp = listOf(ExpenseEntity(amountPaise = 1124000, direction = "DEBIT", payee = "x", payeeKey = "x", category = "Groceries", method = "UPI", source = "SMS", timestamp = now))
        assertEquals(BigDecimal("11240.00"), CashFlowLines.fromExpenses(CashFlowLines.default(), exp)[2].actual)
    }

    @Test fun ocrFields() {
        val f = OcrFields.extract("DL No GJ01 20140000042 DOB 12-03-1988 Valid Till 14-08-2034 PAN ABCDE1234F")
        assertEquals("GJ0120140000042", f.first { it.fieldKey == "dl" }.value)
        assertEquals("GJ0120140000042", OcrFields.extract("DL No GJO1 20140000042").first { it.fieldKey == "dl" }.value)
        assertEquals("1988-03-12", f.first { it.fieldKey == "dob" }.value)
        assertEquals("2034-08-14", f.first { it.fieldKey == "expiry" }.value)
        assertEquals("ABCDE1234F", f.first { it.fieldKey == "pan" }.value)
        val s = OcrFields.searchable("RBL Bank 4704 1234 5678 4295 CVV 123 Authorised signature")
        assertFalse(s.contains("4295")); assertFalse(s.contains("123")); assertTrue(s.contains("Authorised"))
    }

    @Test fun csvExportLeavesSecretsOut() {
        val r = rec("online_account", "service" to "Google", "username" to "me@gmail.com")
        val csv = CsvExport.category(listOf(r), emptyMap())
        assertTrue(csv.contains("me@gmail.com"))
        assertFalse(csv.contains("Password"))
    }

    @Test fun repaymentsRoundTrip() {
        val l = listOf(Repayment(today, BigDecimal("5000")))
        assertEquals(l, Repayments.parse(Repayments.encode(l)))
        assertTrue(Repayments.parse("not json").isEmpty())
        assertNotNull(People.id("rec:5"))
        assertEquals("Meera, Kiran", People.display("rec:1,rec:2", mapOf("rec:1" to "Meera", "rec:2" to "Kiran")))
    }

    @Test fun mediclaimRenewalComes30DaysAheadWithoutDailyNagging() {
        // today is 15 Dec 2026 in these tests; the policy ends 14 Jan 2027 (30 days on).
        val end = today.plusDays(30)
        val policy = rec("health_insurance", "company" to "Star Health", "plan" to "Family Health Optima", "policy_no" to "P/1", "holder" to "You",
            "sum_assured" to "500000", "premium" to "27400", "next_due" to end.toString())
        val items = DueEngine.compute(listOf(policy), emptyList(), emptyList(), emptyList(), emptyList(), today, now)
        val renewal = items.single()
        assertEquals("Family Health Optima renewal", renewal.title)
        assertEquals(30, renewal.leadDays)
        fun noticeOn(daysBefore: Long) = NoticePlanner.notices(DueEngine.compute(listOf(policy), emptyList(), emptyList(), emptyList(), emptyList(), end.minusDays(daysBefore), now), end.minusDays(daysBefore), NoticeSlot.MORNING)
        assertEquals("Family Health Optima renewal due in 30 days", noticeOn(30).single().text)
        assertTrue(noticeOn(29).isEmpty())
        assertTrue(noticeOn(20).isEmpty())
        assertEquals(1, noticeOn(15).size)
        assertTrue(noticeOn(10).isEmpty())
        (0L..7L).forEach { assertEquals("notice $it days before", 1, noticeOn(it).size) }
        // No frequency typed: it renews yearly, so next year's renewal follows.
        val nextYear = DueEngine.occurrences(policy.type.dues.single(), policy, end.plusDays(1), end.plusYears(1))
        assertEquals(listOf(end.plusYears(1)), nextYear)
    }

    @Test fun claimDocumentsDeadlineIsADue() {
        val claim = rec("health_claim", "policy" to "rec:1", "member" to "Meera", "hospital" to "Apollo", "status" to "Documents pending", "docs_due" to today.plusDays(4).toString())
        val due = DueEngine.compute(listOf(claim), emptyList(), emptyList(), emptyList(), emptyList(), today, now).single()
        assertEquals(today.plusDays(4), due.date)
        assertEquals(5, due.leadDays)
    }
}
