package com.zeusvault.reminders

import androidx.core.content.edit
import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.zeusvault.ZeusApp
import com.zeusvault.core.domain.DueItem
import com.zeusvault.core.domain.DueStatus
import com.zeusvault.core.domain.NoticePlanner
import com.zeusvault.core.domain.NoticeSlot
import com.zeusvault.core.domain.PayKind
import com.zeusvault.core.session.AmbientDue
import com.zeusvault.core.session.Notifier
import com.zeusvault.widgets.Widgets
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.math.BigDecimal
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.util.concurrent.TimeUnit

/**
 * Exact alarms for each daily notice (the morning time you choose, 9:00 by default, and 6:00 PM for
 * a second notice on the due date), plus a WorkManager job that rebuilds the schedule once a day.
 */
object ReminderScheduler {
    const val EVENING_MINUTE = 18 * 60

    fun nextAt(now: LocalDateTime, minuteOfDay: Int): LocalDateTime {
        val t = LocalTime.of(minuteOfDay / 60, minuteOfDay % 60)
        val today = now.toLocalDate().atTime(t)
        return if (today.isAfter(now)) today else today.plusDays(1)
    }

    fun schedule(context: Context, morningMinute: Int) {
        val am = context.getSystemService(AlarmManager::class.java) ?: return
        val now = LocalDateTime.now()
        listOf(NoticeSlot.MORNING to morningMinute, NoticeSlot.EVENING to EVENING_MINUTE).forEach { (slot, minute) ->
            val at = nextAt(now, minute).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
            val pi = PendingIntent.getBroadcast(
                context, slot.ordinal,
                Intent(context, ReminderAlarmReceiver::class.java).putExtra(ReminderAlarmReceiver.EXTRA_SLOT, slot.name),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )
            val exact = Build.VERSION.SDK_INT < 31 || am.canScheduleExactAlarms()
            if (exact) am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi)
            else am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi)
        }
        WorkManager.getInstance(context).enqueueUniquePeriodicWork(
            "rebuild-reminders", ExistingPeriodicWorkPolicy.KEEP,
            PeriodicWorkRequestBuilder<RebuildWorker>(1, TimeUnit.DAYS).build(),
        )
    }

    fun AmbientDue.toDueItem(): DueItem = DueItem(
        key = key, source = source, sourceId = sourceId, title = title, what = "", date = LocalDate.parse(date),
        amount = amountPaise?.let { BigDecimal.valueOf(it, 2) }, brandKey = brandKey, typeId = null, leadDays = leadDays,
        status = runCatching { DueStatus.valueOf(status) }.getOrDefault(DueStatus.OPEN),
        payKind = runCatching { PayKind.valueOf(payKind) }.getOrDefault(PayKind.OTHER), cardLast4 = last4, upiId = upiId,
    )
}

class ReminderAlarmReceiver : BroadcastReceiver() {
    companion object { const val EXTRA_SLOT = "slot" }

    override fun onReceive(context: Context, intent: Intent) {
        val app = (context.applicationContext as ZeusApp).container
        val slot = runCatching { NoticeSlot.valueOf(intent.getStringExtra(EXTRA_SLOT) ?: "MORNING") }.getOrDefault(NoticeSlot.MORNING)
        val pending = goAsync()
        CoroutineScope(Dispatchers.Default).launch {
            try {
                // If the vault is open, refresh the cache first so the notices are current.
                if (app.session.value != null) app.refreshAmbient()
                val ambient = app.ambient.read()
                val settings = app.settings.current()
                val byKey = ambient.dues.associateBy { it.key }
                with(ReminderScheduler) {
                    NoticePlanner.notices(ambient.dues.map { it.toDueItem() }, LocalDate.now(), slot).forEach { n ->
                        byKey[n.item.key]?.let { Notifier.due(context, it, n.text, n.overdue, settings.notifShowAmounts, ambient.slot) }
                    }
                }
                ReminderScheduler.schedule(context, settings.reminderMinuteOfDay)
            } finally {
                pending.finish()
            }
        }
    }
}

/** Mark paid and Snooze (until tomorrow) work straight from the notice, even while the vault is locked. */
class ReminderActionReceiver : BroadcastReceiver() {
    companion object {
        const val ACTION_PAID = "com.zeusvault.PAID"
        const val ACTION_SNOOZE = "com.zeusvault.SNOOZE"
        const val EXTRA_KEY = "key"
        const val EXTRA_SLOT = "slot"
        const val EXTRA_NOTIF = "notif"
    }

    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action ?: return
        if (action != ACTION_PAID && action != ACTION_SNOOZE) return
        val key = intent.getStringExtra(EXTRA_KEY) ?: return
        val slot = intent.getStringExtra(EXTRA_SLOT) ?: "main"
        val app = (context.applicationContext as ZeusApp).container
        Notifier.cancel(context, intent.getIntExtra(EXTRA_NOTIF, key.hashCode()))
        val pending = goAsync()
        CoroutineScope(Dispatchers.Default).launch {
            try {
                val paid = action == ACTION_PAID
                val until = LocalDate.now().plusDays(1).atTime(LocalTime.of(8, 0)).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
                val s = app.session.value
                if (s != null && s.slot.id == slot) {
                    if (paid) s.reminders.markPaid(key) else s.reminders.snooze(key, until)
                    app.refreshAll()
                } else {
                    app.queueAction(slot, if (paid) "paid" else "snooze", key, if (paid) null else until)
                    app.ambient.update { a -> a.copy(dues = a.dues.map { if (it.key == key) it.copy(status = if (paid) "PAID" else "SNOOZED") else it }) }
                    Widgets.updateAll(context)
                }
            } finally {
                pending.finish()
            }
        }
    }
}

/** Rescheduled after a restart, an app update or a time-zone change. */
class BootReceiver : BroadcastReceiver() {
    private val handled = setOf(Intent.ACTION_BOOT_COMPLETED, Intent.ACTION_MY_PACKAGE_REPLACED, Intent.ACTION_TIMEZONE_CHANGED, Intent.ACTION_TIME_CHANGED)

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action !in handled) return
        val app = (context.applicationContext as ZeusApp).container
        ReminderScheduler.schedule(context, app.settings.cachedOrDefault().reminderMinuteOfDay)
    }
}

class RebuildWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val app = (applicationContext as ZeusApp).container
        if (app.session.value != null) app.refreshAmbient()
        ReminderScheduler.schedule(applicationContext, app.settings.current().reminderMinuteOfDay)
        Widgets.updateAll(applicationContext)
        BackupNag.check(applicationContext, app)
        return Result.success()
    }
}


/** A reminder suggests a fresh backup every 30 days. */
object BackupNag {
    const val DAYS = 30L

    fun due(lastBackupAt: Long, setUpAt: Long, lastNagAt: Long, now: Long): Boolean {
        val day = 86_400_000L
        val since = if (lastBackupAt > 0) lastBackupAt else setUpAt
        return since > 0 && now - since >= DAYS * day && now - lastNagAt >= DAYS * day
    }

    suspend fun check(context: Context, app: com.zeusvault.core.session.AppContainer) {
        if (!app.isSetUp) return
        val p = context.getSharedPreferences("backup_nag", Context.MODE_PRIVATE)
        val setUpAt = p.getLong("setup_at", 0L).takeIf { it > 0 } ?: System.currentTimeMillis().also { p.edit { putLong("setup_at", it) } }
        val now = System.currentTimeMillis()
        if (due(app.settings.current().lastBackupAt, setUpAt, p.getLong("nag_at", 0L), now)) {
            p.edit { putLong("nag_at", now) }
            Notifier.done(context, Notifier.ID_BACKUP_NAG, "Time for a fresh backup", "Your last encrypted backup is over a month old. Tap to make one.", "settings/backup")
        }
    }
}
