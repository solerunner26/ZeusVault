package com.zeusvault.core.session

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.zeusvault.MainActivity
import com.zeusvault.R
import com.zeusvault.core.schema.Fmt
import com.zeusvault.reminders.ReminderActionReceiver

/**
 * Lock-screen notices show the item and the days left ("LIC premium due in 3 days"); amounts appear
 * only after unlock unless "Show amounts in notifications" is on. No account or card numbers, ever.
 */
object Notifier {
    /** The app's violet, used to tint the small icon and actions. */
    private const val ACCENT = 0xFF6F5CE8.toInt()

    const val CH_DUES = "dues"
    const val CH_BUDGET = "budgets"
    const val CH_INFO = "info"
    const val CH_PROGRESS = "progress"

    fun createChannels(context: Context) {
        val nm = context.getSystemService(NotificationManager::class.java) ?: return
        nm.createNotificationChannel(NotificationChannel(CH_DUES, "Due dates", NotificationManager.IMPORTANCE_DEFAULT).apply { description = "Premiums, EMIs, card bills and renewals" })
        nm.createNotificationChannel(NotificationChannel(CH_BUDGET, "Budget heads-ups", NotificationManager.IMPORTANCE_LOW).apply { description = "Quiet notices at 80% and 100% of a budget" })
        nm.createNotificationChannel(NotificationChannel(CH_INFO, "Confirmations", NotificationManager.IMPORTANCE_LOW).apply { description = "Marked paid from your bank SMS, backups" })
        nm.createNotificationChannel(NotificationChannel(CH_PROGRESS, "Long tasks", NotificationManager.IMPORTANCE_LOW).apply { description = "Progress while importing SMS or making a backup or PDF"; setShowBadge(false) })
    }

    private fun allowed(context: Context) = android.os.Build.VERSION.SDK_INT < 33 ||
        ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

    fun openIntent(context: Context, route: String, code: Int): PendingIntent {
        val i = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        RouteGate.sign(context, i, route)
        return PendingIntent.getActivity(context, code, i, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
    }

    private fun action(context: Context, action: String, key: String, slot: String, code: Int): PendingIntent {
        val i = Intent(context, ReminderActionReceiver::class.java).apply {
            this.action = action
            putExtra(ReminderActionReceiver.EXTRA_KEY, key)
            putExtra(ReminderActionReceiver.EXTRA_SLOT, slot)
            putExtra(ReminderActionReceiver.EXTRA_NOTIF, code)
        }
        val offset = if (action == ReminderActionReceiver.ACTION_PAID) 1 else 2
        val reqCode = Math.floorMod(code, 500_000_000) * 4 + offset
        return PendingIntent.getBroadcast(context, reqCode, i, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
    }

    fun due(context: Context, d: AmbientDue, text: String, overdue: Boolean, showAmounts: Boolean, slot: String) {
        if (!allowed(context)) return
        val code = d.key.hashCode()
        val body = buildString {
            append(if (overdue) "Moved to Overdue on Home." else "Pay by ${Fmt.dayMonth(d.date)}.")
            if (showAmounts && d.amountPaise != null) append(" ${Fmt.money(java.math.BigDecimal.valueOf(d.amountPaise, 2))}.") else append(" Unlock to see the amount.")
        }
        val redacted = NotificationCompat.Builder(context, CH_DUES)
            .setSmallIcon(R.drawable.ic_stat_vault).setColor(ACCENT)
            .setContentTitle("Upcoming reminder")
            .setContentText("Unlock Zeus Vault to view details.")
            .build()
        val n = NotificationCompat.Builder(context, CH_DUES).setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setSmallIcon(R.drawable.ic_stat_vault).setColor(ACCENT).setLargeIcon(com.zeusvault.core.brand.BrandArt.bitmap(context, d.brandKey ?: d.title) ?: com.zeusvault.core.brand.BrandArt.appMark(context))
            .setContentTitle(text)
            .setContentText(body)
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .setPublicVersion(redacted)
            .setContentIntent(openIntent(context, "record/${d.source}/${d.sourceId}", code))
            .setAutoCancel(true)
            .addAction(0, "Mark paid", action(context, ReminderActionReceiver.ACTION_PAID, d.key, slot, code))
            .addAction(0, "Snooze", action(context, ReminderActionReceiver.ACTION_SNOOZE, d.key, slot, code))
            .build()
        NotificationManagerCompat.from(context).notify(code, n)
    }

    fun budget(context: Context, category: String, percent: Int, daysLeft: Int) {
        if (!allowed(context)) return
        val n = NotificationCompat.Builder(context, CH_BUDGET).setCategory(NotificationCompat.CATEGORY_STATUS)
            .setSmallIcon(R.drawable.ic_stat_vault).setColor(ACCENT).setLargeIcon(com.zeusvault.core.brand.BrandArt.appMark(context))
            .setContentTitle("$category is at $percent% of its budget")
            .setContentText("$daysLeft days left this month. A gentle heads-up, nothing is blocked.")
            .setContentIntent(openIntent(context, "budgets", category.hashCode()))
            .setAutoCancel(true)
            .build()
        NotificationManagerCompat.from(context).notify(("budget$category").hashCode(), n)
    }

    fun markedPaidFromSms(context: Context, title: String) {
        if (!allowed(context)) return
        val n = NotificationCompat.Builder(context, CH_INFO).setCategory(NotificationCompat.CATEGORY_STATUS)
            .setSmallIcon(R.drawable.ic_stat_vault).setColor(ACCENT).setLargeIcon(com.zeusvault.core.brand.BrandArt.appMark(context))
            .setContentTitle("Marked paid from your bank SMS")
            .setContentText("$title. Open Reminders to undo.")
            .setContentIntent(openIntent(context, "reminders", title.hashCode()))
            .setAutoCancel(true)
            .build()
        NotificationManagerCompat.from(context).notify(("paid$title").hashCode(), n)
    }

    fun simple(context: Context, title: String, text: String, route: String = "home") {
        if (!allowed(context)) return
        val n = NotificationCompat.Builder(context, CH_INFO).setCategory(NotificationCompat.CATEGORY_STATUS)
            .setSmallIcon(R.drawable.ic_stat_vault).setColor(ACCENT).setLargeIcon(com.zeusvault.core.brand.BrandArt.appMark(context))
            .setContentTitle(title)
            .setContentText(text)
            .setContentIntent(openIntent(context, route, title.hashCode()))
            .setAutoCancel(true)
            .build()
        NotificationManagerCompat.from(context).notify(title.hashCode(), n)
    }

    /** An ongoing notice with a progress bar for long jobs (SMS import, backup, PDF). */
    fun progress(context: Context, id: Int, title: String, done: Int, total: Int, text: String) {
        if (!allowed(context)) return
        val n = NotificationCompat.Builder(context, CH_PROGRESS).setCategory(NotificationCompat.CATEGORY_PROGRESS)
            .setSmallIcon(R.drawable.ic_stat_vault).setColor(ACCENT).setLargeIcon(com.zeusvault.core.brand.BrandArt.appMark(context))
            .setContentTitle(title)
            .setContentText(text)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setProgress(total.coerceAtLeast(0), done.coerceAtMost(total.coerceAtLeast(0)), total <= 0)
            .build()
        NotificationManagerCompat.from(context).notify(id, n)
    }

    /** Replaces a progress notice with a quiet "done" one. */
    fun done(context: Context, id: Int, title: String, text: String, route: String) {
        if (!allowed(context)) return
        val n = NotificationCompat.Builder(context, CH_INFO).setCategory(NotificationCompat.CATEGORY_STATUS)
            .setSmallIcon(R.drawable.ic_stat_vault).setColor(ACCENT).setLargeIcon(com.zeusvault.core.brand.BrandArt.appMark(context))
            .setContentTitle(title)
            .setContentText(text)
            .setContentIntent(openIntent(context, route, id))
            .setAutoCancel(true)
            .build()
        NotificationManagerCompat.from(context).notify(id, n)
    }

    const val ID_IMPORT = 7001
    const val ID_BACKUP = 7002
    const val ID_PDF = 7003
    const val ID_BACKUP_NAG = 7004

    fun cancel(context: Context, id: Int) = NotificationManagerCompat.from(context).cancel(id)
}
