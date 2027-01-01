package com.zeusvault.sms

import androidx.core.content.edit
import android.app.Notification
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.provider.Telephony
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import com.zeusvault.ZeusApp
import com.zeusvault.core.brand.Brands
import com.zeusvault.core.crypto.Slot
import com.zeusvault.core.session.AppContainer
import com.zeusvault.core.sms.ParseResult
import com.zeusvault.core.sms.ParsedTxn
import com.zeusvault.core.sms.SmsParser
import com.zeusvault.widgets.Widgets
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/** Parses on the phone, then saves straight away if the real vault is open, or seals it in the inbox. */
object SmsIntake {
    /** Sender IDs the user added for banks missing from the bundled list ("AD-MYBANK" is stored as "MYBANK"). */
    fun core(sender: String): String = sender.uppercase().split('-').let { if (it.size >= 2 && it[0].length == 2) it[1] else it[0] }
    fun isExtra(app: AppContainer, sender: String) = core(sender) in app.settings.cachedOrDefault().extraSenders

    /** Messages that fail to parse are counted, never stored. */
    @Synchronized
    fun countMiss(context: Context) {
        val p = context.getSharedPreferences("sms_stats", Context.MODE_PRIVATE)
        p.edit { putInt("missed", p.getInt("missed", 0) + 1) }
    }

    fun missed(context: Context) = context.getSharedPreferences("sms_stats", Context.MODE_PRIVATE).getInt("missed", 0)

    suspend fun handle(app: AppContainer, sender: String, body: String, at: Long, source: String, allowAnySender: Boolean = false): ParsedTxn? {
        val r = SmsParser.parse(sender, body, at, allowAnySender = allowAnySender)
        val txn = when (r) {
            is ParseResult.Ok -> r.txn
            is ParseResult.Partial -> r.txn
            is ParseResult.Skipped -> {
                if (r.reason == "no amount" || r.reason == "bad amount") countMiss(app.context)
                return null
            }
        }
        val s = app.session.value
        if (s != null && s.slot == Slot.MAIN) {
            app.ingest(s, txn, source)
            app.refreshAll()
        } else {
            app.queueSms(txn, source)
            Widgets.updateAll(app.context)
        }
        return txn
    }
}

/** New SMS: the app listens for incoming messages (RECEIVE_SMS). */
class SmsReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Telephony.Sms.Intents.SMS_RECEIVED_ACTION) return
        val app = (context.applicationContext as ZeusApp).container
        if (!app.isSetUp || !app.settings.cachedOrDefault().smsEnabled) return
        val messages = Telephony.Sms.Intents.getMessagesFromIntent(intent) ?: return
        // Multi-part messages arrive as several PDUs from one sender.
        val bySender = messages.groupBy { it.originatingAddress ?: "" }
        val pending = goAsync()
        CoroutineScope(Dispatchers.Default).launch {
            try {
                bySender.forEach { (sender, parts) ->
                    val body = parts.joinToString("") { it.messageBody ?: "" }
                    SmsIntake.handle(app, sender, body, parts.first().timestampMillis, "SMS", allowAnySender = SmsIntake.isExtra(app, sender))
                }
            } finally {
                pending.finish()
            }
        }
    }
}

/** Past SMS: a one-time import of the last 90 days (READ_SMS), when the user chooses. */
object SmsImporter {
    data class Progress(val done: Int, val total: Int, val saved: Int)

    suspend fun import(app: AppContainer, days: Int = 90, onProgress: (Progress) -> Unit): Int {
        val since = System.currentTimeMillis() - days * 86_400_000L
        val rows = mutableListOf<Triple<String, String, Long>>()
        try {
            app.context.contentResolver.query(
                Telephony.Sms.Inbox.CONTENT_URI,
                arrayOf(Telephony.Sms.ADDRESS, Telephony.Sms.BODY, Telephony.Sms.DATE),
                "${Telephony.Sms.DATE} >= ?", arrayOf(since.toString()), "${Telephony.Sms.DATE} ASC",
            )?.use { c ->
                while (c.moveToNext()) {
                    val addr = c.getString(0) ?: continue
                    if (Brands.bySender(addr) == null && !SmsIntake.isExtra(app, addr)) continue
                    rows += Triple(addr, c.getString(1) ?: "", c.getLong(2))
                }
            }
        } catch (_: SecurityException) {
            com.zeusvault.core.session.Notifier.cancel(app.context, com.zeusvault.core.session.Notifier.ID_IMPORT)
            return 0
        }
        var saved = 0
        rows.forEachIndexed { i, (a, b, t) ->
            val s = app.session.value ?: run {
                com.zeusvault.core.session.Notifier.cancel(app.context, com.zeusvault.core.session.Notifier.ID_IMPORT)
                return saved
            }
            val r = SmsParser.parse(a, b, t, allowAnySender = SmsIntake.isExtra(app, a))
            val txn = (r as? ParseResult.Ok)?.txn ?: (r as? ParseResult.Partial)?.txn
            if (txn != null && app.ingest(s, txn, "SMS") is com.zeusvault.core.data.ExpensesRepo.IngestResult.Saved) saved++
            if (i % 10 == 0 || i == rows.lastIndex) {
                onProgress(Progress(i + 1, rows.size, saved))
                com.zeusvault.core.session.Notifier.progress(app.context, com.zeusvault.core.session.Notifier.ID_IMPORT, "Importing bank SMS", i + 1, rows.size, "${i + 1} of ${rows.size} · OTPs are skipped and never saved")
            }
        }
        app.refreshAll()
        com.zeusvault.core.session.Notifier.done(app.context, com.zeusvault.core.session.Notifier.ID_IMPORT, "Bank SMS imported", "$saved expenses added from ${rows.size} messages", "expenses")
        return saved
    }
}

/**
 * Backup route: bank and UPI app notifications through a notification listener. The parser works the
 * same on SMS or notification text; the app's own sender list maps packages to banks.
 */
class BankNotificationListener : NotificationListenerService() {
    private val packages: Map<String, String> = mapOf(
        "com.google.android.apps.nbu.paisa.user" to "GPAY", "com.phonepe.app" to "PHONEPE", "net.one97.paytm" to "PAYTM",
        "in.org.npci.upiapp" to "BHIM", "com.dreamplug.androidapp" to "CRED", "com.sbi.lotusintouch" to "SBIINB",
        "com.snapwork.hdfc" to "HDFCBK", "com.csam.icici.bank.imobile" to "ICICIB", "com.axis.mobile" to "AXISBK",
        "com.msf.kbank.mobile" to "KOTAKB",
    )

    override fun onNotificationPosted(sbn: StatusBarNotification) {
        val tag = packages[sbn.packageName] ?: return
        val app = (applicationContext as ZeusApp).container
        if (!app.isSetUp || !app.settings.cachedOrDefault().notificationListenerEnabled) return
        val extras = sbn.notification.extras
        val text = listOfNotNull(
            extras.getCharSequence(Notification.EXTRA_TITLE)?.toString(),
            extras.getCharSequence(Notification.EXTRA_BIG_TEXT)?.toString() ?: extras.getCharSequence(Notification.EXTRA_TEXT)?.toString(),
        ).joinToString(". ")
        if (text.isBlank()) return
        CoroutineScope(Dispatchers.Default).launch {
            SmsIntake.handle(app, "XX-$tag", text, sbn.postTime, "NOTIFICATION", allowAnySender = true)
        }
    }
}
