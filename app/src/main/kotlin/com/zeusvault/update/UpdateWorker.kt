package com.zeusvault.update

import androidx.core.content.edit
import android.content.Context
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ProcessLifecycleOwner
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.zeusvault.ZeusApp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.concurrent.TimeUnit

/**
 * Once a day, with a network: is there a newer Zeus Vault on GitHub? If "Install updates by
 * themselves" is on, Android allows Zeus Vault to install apps, and the app isn't on screen, the
 * update is downloaded, checked and installed. Otherwise one notice per new version says it's ready.
 */
class UpdateWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val app = (applicationContext as ZeusApp).container
        val st = app.settings.current()
        if (!st.updateChecks) return Result.success()
        val r = (Updater.check(applicationContext) as? Updater.Check.Available)?.release ?: return Result.success()
        UpdateState.remember(applicationContext, r.version)
        val inUse = withContext(Dispatchers.Main) { ProcessLifecycleOwner.get().lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED) }
        if (st.autoInstallUpdates && Updater.canInstall(applicationContext) && !inUse) {
            val ok = runCatching {
                val apk = Updater.download(applicationContext, r) { _, _ -> }
                Updater.install(applicationContext, apk)
            }.isSuccess
            if (ok) return Result.success()
        }
        if (UpdateState.notified(applicationContext) != r.version) {
            com.zeusvault.core.session.Notifier.simple(applicationContext, "Zeus Vault ${r.version} is ready", "Tap to update. Your vault and settings stay as they are.", "update")
            UpdateState.markNotified(applicationContext, r.version)
        }
        return Result.success()
    }

    companion object {
        fun schedule(context: Context) {
            val req = PeriodicWorkRequestBuilder<UpdateWorker>(1, TimeUnit.DAYS)
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                .build()
            WorkManager.getInstance(context).enqueueUniquePeriodicWork("zeusvault-update-check", ExistingPeriodicWorkPolicy.KEEP, req)
        }
    }
}

/** The newest version seen on GitHub, so Home can show "Update ready" without asking again. Nothing private. */
object UpdateState {
    private fun p(c: Context) = c.getSharedPreferences("updates", Context.MODE_PRIVATE)
    fun remember(c: Context, version: String) = p(c).edit { putString("latest", version) }
    fun latest(c: Context): String? = p(c).getString("latest", null)?.takeIf { Updater.isNewer(it, Updater.installedVersion(c)) }
    fun notified(c: Context): String? = p(c).getString("notified", null)
    fun markNotified(c: Context, version: String) = p(c).edit { putString("notified", version) }
}
