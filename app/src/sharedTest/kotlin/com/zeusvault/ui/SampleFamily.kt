package com.zeusvault.ui

import com.zeusvault.core.data.BudgetEntity
import com.zeusvault.core.data.CustomReminderEntity
import com.zeusvault.core.data.ExpenseEntity
import com.zeusvault.core.data.NetWorthEntity
import com.zeusvault.core.data.RecordDraft
import com.zeusvault.core.data.ShopItemEntity
import com.zeusvault.core.data.WishItemEntity
import com.zeusvault.core.domain.People
import com.zeusvault.core.domain.Repayment
import com.zeusvault.core.domain.Repayments
import com.zeusvault.core.session.AppContainer
import com.zeusvault.core.session.Session
import java.math.BigDecimal
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId

/** The made-up family from the screen designs, used for the screenshot design review. */
object SampleFamily {
    private val ids = mutableMapOf<String, Long>()

    val routes: List<Pair<String, String>> get() = listOf(
        "home" to "01_home", "vault" to "02_vault", "expenses" to "03_expenses", "search" to "04_search", "me" to "05_me",
        "category/BANKING" to "10_banking", "category/INSURANCE" to "11_insurance", "category/INVESTMENTS" to "12_investments",
        "category/FAMILY" to "13_family", "category/DOCUMENTS" to "14_documents", "category/DIGITAL" to "15_digital",
        "category/LOANS" to "16_loans", "category/PROPERTY" to "17_property", "category/CONTACTS" to "18_contacts", "category/PLANNING" to "19_planning",
        "record/${ids["sbi"]}" to "20_bank_detail", "record/${ids["rbl"]}" to "21_card_detail", "record/${ids["lic"]}" to "22_policy_detail",
        "record/${ids["login"]}" to "23_login_detail", "record/${ids["meera"]}" to "24_family_detail", "record/${ids["lent"]}" to "25_lent_detail",
        "edit/credit_card/0" to "26_add_card", "edit/bank_account/0" to "27_add_bank", "edit/login/0" to "28_add_login", "add" to "29_add_picker", "import" to "29b_import",
        "mediclaim" to "38_mediclaim", "permissions" to "39_permissions", "reminders" to "30_reminders", "calendar" to "31_calendar", "budgets" to "32_budgets", "expense/1" to "33_expense_edit",
        "expense/0?mode=cash" to "34_cash_spend", "sms" to "35_sms", "expense_rules" to "36_rules", "reminder_new" to "37_custom_reminder",
        "planning/emergency" to "40_emergency", "planning/nominations" to "41_nominations", "planning/assets" to "42_assets",
        "planning/review" to "43_review", "planning/changelog" to "44_changelog", "planning/cashflow" to "45_cashflow", "reports" to "46_reports",
        "passwords" to "50_passwords", "generator" to "51_generator", "password_check" to "52_password_check", "password_import" to "53_password_import",
        "lists" to "54_wishlist", "wish/1" to "55_wish_edit", "subscriptions" to "56_subscriptions", "lent" to "57_lent",
        "settings/appearance" to "60_appearance", "settings/security" to "61_security", "settings/backup" to "62_backup",
        "settings/notifications" to "63_notifications", "settings/decoy" to "64_decoy",
        "category/EDUCATION" to "70_education", "profile/${ids["aarav"]}" to "71_profile_child", "profile/${ids["meera"]}" to "72_profile_spouse",
        "education/${ids["aarav"]}" to "73_education_child", "record/${ids["aadhaar"]}" to "74_document_detail", "edit/certificate/0" to "75_add_certificate",
        "record/${ids["cert"]}" to "76_certificate_detail", "edit/document_location/0" to "77_add_document",
        "scan/0/newdoc" to "78_scan_pick_document", "scan/0/newcert" to "79_scan_pick_certificate", "mediclaim" to "80_mediclaim",
    )

    suspend fun seed(s: Session, app: AppContainer) {
        val r = s.records
        app.settings.update { it.copy(showcaseSeen = true, permissionsAsked = true, batteryPromptShown = false) }
        r.save(RecordDraft(typeId = "my_profile", fields = mapOf("first_name" to "Ravi", "last_name" to "Shah", "mobile1" to "9825012345", "blood_group" to "B+", "pan" to "ABCDE1234F")))
        val meera = r.save(RecordDraft(typeId = "family_member", fields = mapOf("relation" to "Spouse", "name" to "Meera", "blood_group" to "O+", "dob" to "1990-03-12", "mobile" to "9825012345", "email" to "meera@example.com", "pan" to "ABCDE4141F", "aadhaar" to "234567890124")))
        ids["meera"] = meera
        val aarav = r.save(RecordDraft(typeId = "family_member", fields = mapOf("relation" to "Child", "name" to "Aarav", "school" to "Green Valley School", "dob" to "2015-06-01")))
        ids["aarav"] = aarav
        r.save(RecordDraft(typeId = "family_member", fields = mapOf("relation" to "Father", "name" to "Ramesh", "blood_group" to "B+")))
        val kiran = r.save(RecordDraft(typeId = "important_contact", fields = mapOf("name" to "Kiran", "relation" to "Brother", "mobile1" to "9879022110", "mobile2" to "9879022111")))
        r.save(RecordDraft(typeId = "key_person", fields = mapOf("role" to "Family doctor", "name" to "Dr. Shah", "contact1" to "9825099887")))
        r.save(RecordDraft(typeId = "key_person", fields = mapOf("role" to "Chartered accountant", "name" to "R. Mehta", "contact1" to "9898044120")))
        r.save(RecordDraft(typeId = "professional_service", fields = mapOf("service" to "Advocate", "name" to "S. Desai", "contact" to "9925031800")))
        val sbi = r.save(RecordDraft(typeId = "bank_account", fields = mapOf("bank" to "SBI", "holders" to "You and Meera", "account_no" to "33004821", "account_type" to "Savings", "ifsc" to "SBIN0001234", "micr" to "380002011", "nominee" to People.link(meera), "balance" to "1460000", "branch_address" to "Navrangpura branch")))
        ids["sbi"] = sbi
        r.save(RecordDraft(typeId = "bank_account", fields = mapOf("bank" to "HDFC Bank", "holders" to "You", "account_no" to "50100007730", "account_type" to "Salary")))
        ids["rbl"] = r.save(RecordDraft(typeId = "credit_card", fields = mapOf("holder" to "You", "bank" to "RBL Bank", "last4" to "4295", "network" to "Visa", "limit" to "120000", "valid_till" to "08/29", "statement_day" to "3", "due_day" to "22")))
        r.save(RecordDraft(typeId = "credit_card", fields = mapOf("holder" to "You", "bank" to "HDFC Bank", "last4" to "1184", "network" to "Mastercard", "due_day" to "28")))
        r.save(RecordDraft(typeId = "locker", fields = mapOf("bank" to "SBI", "locker_no" to "112", "rent" to "3540", "rent_renewal" to LocalDate.now().plusDays(16).toString(), "key_location" to "Kitchen drawer, blue pouch")))
        r.save(RecordDraft(typeId = "upi_id", fields = mapOf("upi" to "name@oksbi", "account" to People.link(sbi), "app" to "Google Pay")))
        ids["lic"] = r.save(RecordDraft(typeId = "life_insurance", fields = mapOf("holder" to "You", "company" to "LIC", "plan" to "LIC Jeevan Anand", "policy_no" to "88123307", "nominee" to People.link(meera), "sum_assured" to "2500000", "premium" to "24580", "frequency" to "Yearly", "start" to "2012-03-28", "next_due" to LocalDate.now().plusDays(3).toString(), "maturity" to "2033-03-28", "pays_from" to People.link(sbi))))
        val star = r.save(RecordDraft(typeId = "health_insurance", fields = mapOf("holder" to "You", "company" to "Star Health", "plan" to "Star family floater", "policy_no" to "1",
            "policy_type" to "Family floater", "sum_assured" to "500000", "top_up" to "1000000", "members" to listOf("You", People.link(meera), People.link(aarav)).joinToString(","),
            "premium" to "27400", "frequency" to "Yearly", "next_due" to java.time.LocalDate.now().plusDays(23).toString(), "tpa" to "Star Health (in-house)", "tpa_phone" to "18004252255", "nominee" to People.link(meera))))
        r.save(RecordDraft(typeId = "health_claim", fields = mapOf("policy" to People.link(star), "member" to People.link(aarav), "hospital" to "Apollo Hospital", "illness" to "Dengue",
            "claim_kind" to "Reimbursement", "admitted" to java.time.LocalDate.now().minusDays(12).toString(), "claimed" to "48600", "status" to "Documents pending", "docs_due" to java.time.LocalDate.now().plusDays(6).toString())))
        r.save(RecordDraft(typeId = "vehicle_insurance", fields = mapOf("owner" to "You", "company" to "ICICI Lombard", "vehicle" to "Car insurance", "reg_no" to "GJ01AB1234", "valid_to" to LocalDate.now().plusDays(1).toString(), "premium" to "9870")))
        r.save(RecordDraft(typeId = "property_loan", fields = mapOf("title" to "Home loan", "lender" to "HDFC Bank", "loan_no" to "9054", "loan_amount" to "4200000", "emi" to "31200", "emi_start" to "2021-04-05", "emi_end" to "2041-03-05", "outstanding" to "3380000", "co_borrower" to People.link(meera))))
        r.save(RecordDraft(typeId = "vehicle_loan", fields = mapOf("title" to "Car loan", "owner" to "You", "lender" to "SBI", "loan_no" to "77", "emi" to "12480", "emi_start" to "2023-06-10", "emi_end" to "2028-06-10", "outstanding" to "1040000")))
        r.save(RecordDraft(typeId = "fixed_deposit", fields = mapOf("holder" to "You", "bank" to "SBI", "amount" to "215000", "start" to "2025-01-18", "maturity" to "2027-01-18", "nominee" to People.link(meera))))
        r.save(RecordDraft(typeId = "ppf", fields = mapOf("holder" to "You", "bank" to "Post office", "account_no" to "1", "balance" to "640000", "nominee" to People.link(meera))))
        r.save(RecordDraft(typeId = "mutual_fund", fields = mapOf("fund_house" to "Axis Mutual Fund", "scheme" to "Axis ELSS Tax Saver", "folio" to "2290", "fund_type" to "ELSS", "mode" to "SIP", "sip_amount" to "5000", "sip_day" to "5", "current_value" to "382400", "nominee" to People.link(aarav))))
        r.save(RecordDraft(typeId = "demat", fields = mapOf("holder" to "You", "demat_no" to "1", "depository" to "CDSL", "broker" to "Zerodha", "current_value" to "986000")))
        r.save(RecordDraft(typeId = "property", fields = mapOf("property_type" to "Flat", "address" to "Flat 12, Ahmedabad", "city" to "Ahmedabad 380009", "current_value" to "11800000")))
        r.save(RecordDraft(typeId = "gold_item", fields = mapOf("item_type" to "Necklace", "purity" to "22K", "weight" to "24.5", "storage" to "SBI locker", "current_value" to "180000")))
        r.save(RecordDraft(typeId = "document_location", fields = mapOf("document" to "Property documents", "original_location" to "SBI locker 112, red file", "copy" to "true", "reviewed_on" to "2026-12-02")))
        r.save(RecordDraft(typeId = "document_location", fields = mapOf("document" to "Insurance policies", "original_location" to "Steel cupboard, file 2", "copy" to "false")))
        ids["aadhaar"] = r.save(RecordDraft(typeId = "document_location", fields = mapOf("document" to "Aadhaar", "person" to People.link(meera), "doc_no" to "234567890124")))
        r.save(RecordDraft(typeId = "document_location", fields = mapOf("document" to "Passport", "person" to "You", "doc_no" to "K1234567", "expiry" to "2031-05-20")))
        ids["cert"] = r.save(RecordDraft(typeId = "certificate", fields = mapOf("person" to People.link(aarav), "title" to "Class 5 report card", "level" to "Primary (class 1 to 5)", "year" to "2025", "institution" to "Green Valley School", "result" to "A1")))
        r.save(RecordDraft(typeId = "certificate", fields = mapOf("person" to People.link(aarav), "title" to "Inter-school chess, first prize", "level" to "Competition or olympiad", "year" to "2025", "institution" to "District chess board", "result" to "First")))
        r.save(RecordDraft(typeId = "certificate", fields = mapOf("person" to People.link(aarav), "title" to "Swimming, 50 m freestyle", "level" to "Sports", "year" to "2024", "result" to "Silver")))
        r.save(RecordDraft(typeId = "certificate", fields = mapOf("person" to People.link(meera), "title" to "MBA, Finance", "level" to "Post-graduation", "year" to "2014", "institution" to "Gujarat University", "result" to "First class")))
        r.save(RecordDraft(typeId = "stock", fields = mapOf("company" to "Tata Consultancy Services", "symbol" to "TCS", "exchange" to "NSE", "holder" to "You", "quantity" to "40", "avg_price" to "3120", "invested" to "124800", "current_value" to "162400")))
        r.save(RecordDraft(typeId = "online_account", fields = mapOf("service" to "Google", "username" to "yourname@gmail.com"), secrets = mapOf("password" to "q8!Lr2mZ")))
        ids["login"] = r.save(RecordDraft(typeId = "login", fields = mapOf("name" to "HDFC NetBanking", "username" to "50381172", "website" to "netbanking.hdfcbank.com", "group" to "Banking", "rotate" to "Every 6 months",
            "custom" to """[{"k":"cf_security_answer","l":"Security answer","s":true}]"""), secrets = mapOf("password" to "t7#Kq2v!Lm9x", "cf_security_answer" to "Navrangpura")))
        r.save(RecordDraft(typeId = "pin_entry", fields = mapOf("name" to "Locker 214 combination", "where" to "SBI branch locker"), secrets = mapOf("pin" to "4417")))
        r.save(RecordDraft(typeId = "subscription", fields = mapOf("service" to "Netflix", "amount" to "649", "cycle" to "Monthly", "next_renewal" to LocalDate.now().plusDays(9).toString(), "status" to "Active", "category" to "Streaming")))
        r.save(RecordDraft(typeId = "subscription", fields = mapOf("service" to "Spotify", "amount" to "119", "cycle" to "Monthly", "next_renewal" to LocalDate.now().plusDays(4).toString(), "status" to "Active", "last_used" to "2026-08-01")))
        r.save(RecordDraft(typeId = "subscription", fields = mapOf("service" to "Google One", "amount" to "1300", "cycle" to "Yearly", "next_renewal" to "2027-04-01", "status" to "Active", "trial_ends" to LocalDate.now().plusDays(3).toString())))
        ids["lent"] = r.save(RecordDraft(typeId = "money_lent", fields = mapOf("direction" to "I lent", "person" to People.link(kiran), "amount" to "20000", "date" to "2026-09-01", "due" to "2026-12-01", "purpose" to "Bike repair",
            "repayments" to Repayments.encode(listOf(Repayment(LocalDate.of(2026, 10, 15), BigDecimal("5000")))))))
        r.save(RecordDraft(typeId = "money_lent", fields = mapOf("direction" to "I borrowed", "person" to "Neha", "amount" to "3000", "date" to "2026-12-01", "due" to "2027-01-10")))
        r.save(RecordDraft(typeId = "will_succession", fields = mapOf("will_location" to "SBI locker 112", "executor" to People.link(kiran), "adviser" to "S. Desai, advocate")))
        r.save(RecordDraft(typeId = "vault_control", fields = mapOf("primary_contact" to People.link(meera), "alternate_contact" to People.link(kiran), "booklet_location" to "Home safe")))
        r.save(RecordDraft(typeId = "trusted_person", fields = mapOf("role" to "Family coordinator", "person" to People.link(meera))))
        val zone = ZoneId.systemDefault()
        fun at(daysAgo: Long) = LocalDate.now().minusDays(daysAgo).atTime(13, 0).atZone(zone).toInstant().toEpochMilli()
        listOf(
            Triple("Blinkit", "Groceries", 150500L) to ("CREDIT_CARD" to "rbl"), Triple("Swiggy", "Food", 64000L) to ("UPI" to null),
            Triple("Uber", "Travel", 32000L) to ("UPI" to null), Triple("Amazon", "Shopping", 214900L) to ("CREDIT_CARD" to "hdfc"),
            Triple("Torrent Power", "Bills", 285000L) to ("NETBANKING" to "sbi"), Triple("DMart", "Groceries", 420000L) to ("DEBIT_CARD" to "sbi"),
            Triple("Zomato", "Food", 89000L) to ("UPI" to null), Triple("Vegetable vendor", "Groceries", 30000L) to ("CASH" to null),
        ).forEachIndexed { i, (t, m) ->
            s.db.expenses().insert(ExpenseEntity(amountPaise = t.third, direction = "DEBIT", payee = t.first, payeeKey = t.first.lowercase(), category = t.second, method = m.first, bankKey = m.second,
                source = if (m.first == "CASH") "MANUAL" else "SMS", timestamp = at(i.toLong().coerceAtMost(LocalDate.now().dayOfMonth - 1L)), needsReview = i == 6))
        }
        s.db.expenses().insert(ExpenseEntity(amountPaise = 500000, direction = "DEBIT", payee = "ATM", payeeKey = "atm", category = "Cash", method = "CASH", bankKey = "sbi", source = "SMS", timestamp = at(0), isTransfer = true))
        // A card bill paid from SBI through CRED: settled against the card, not counted again.
        s.db.expenses().insert(ExpenseEntity(amountPaise = 2149000, direction = "DEBIT", payee = "Cred", payeeKey = "cred", category = "Other", method = "UPI", bankKey = "sbi", source = "SMS", timestamp = at(1)))
        s.db.expenses().insert(ExpenseEntity(amountPaise = 2149000, direction = "CREDIT", payee = "Payment received", payeeKey = "paymentreceived", category = "Transfers", method = "CREDIT_CARD", bankKey = "hdfc", last4 = "1184", source = "SMS", timestamp = at(1), isTransfer = true))
        s.db.expenses().insert(ExpenseEntity(amountPaise = 8650000, direction = "CREDIT", payee = "Salary Acme", payeeKey = "salaryacme", category = "Income", method = "NETBANKING", bankKey = "hdfc", source = "SMS", timestamp = at(0)))
        s.expenses.putBudget(BudgetEntity("Groceries", 1400000)); s.expenses.putBudget(BudgetEntity("Food", 160000))
        s.expenses.putBudget(BudgetEntity("Bills", 900000)); s.expenses.putBudget(BudgetEntity("Travel", 800000))
        s.reminders.putCustom(CustomReminderEntity(title = "Society maintenance", date = LocalDate.now().plusDays(5).toString(), amountPaise = 350000, repeat = "MONTHLY"))
        s.lists.putWish(WishItemEntity(name = "Soundbar", priceSeenPaise = 1849000, targetPaise = 1499900, priority = "High", plannedFor = "January sale", createdAt = 0))
        s.lists.putWish(WishItemEntity(name = "Air fryer", priceSeenPaise = 799000, targetPaise = 799000, createdAt = 0))
        s.lists.putShop(ShopItemEntity(text = "Milk", position = 1)); s.lists.putShop(ShopItemEntity(text = "Bulbs", position = 2, done = true))
        val nowYm = YearMonth.now()
        listOf(118L, 121L, 124L, 127L, 131L).forEachIndexed { i, lakhs ->
            s.planning.putSnapshot(NetWorthEntity(nowYm.minusMonths((5 - i).toLong()).toString(), (lakhs + 44) * 100_000_00L, 44 * 100_000_00L, 0))
        }
        s.planning.snapshotNow()
        s.reminders.loadLeadOverrides()
    }
}
