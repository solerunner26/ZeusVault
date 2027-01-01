package com.zeusvault.update

import androidx.core.net.toUri
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.content.pm.PackageManager
import android.os.Build
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

/**
 * Updates from GitHub. The app asks one public repository, which holds nothing but signed Zeus Vault
 * APKs, whether a newer release exists. Nothing about the vault, the phone or the person is sent:
 * the request is a plain GET with no identifiers. A downloaded APK is installed only if
 *  - it is Zeus Vault (same package),
 *  - it is newer (higher version code),
 *  - it is signed with the same key as the installed app, and
 *  - its SHA-256 matches the one GitHub publishes for the file, when GitHub provides one.
 * It replaces the app in place, so the vault and settings stay. The old app is never uninstalled
 * first: that would erase the vault.
 */
object Updater {
    const val REPO = "solerunner26/ZeusVault-releases"
    private const val API = "https://api.github.com/repos/$REPO/releases/latest"
    private const val ALLOWED_HOSTS = "github.com,api.github.com,objects.githubusercontent.com,release-assets.githubusercontent.com,github-releases.githubusercontent.com"

    data class Release(val version: String, val notes: String, val apkUrl: String, val apkSize: Long, val sha256: String?, val pageUrl: String)

    sealed class Check {
        data class Available(val release: Release) : Check()
        data class UpToDate(val latest: String) : Check()
        data class Failed(val reason: String) : Check()
    }

    fun installedVersion(context: Context): String =
        runCatching { context.packageManager.getPackageInfo(context.packageName, 0).versionName }.getOrNull() ?: "0"

    private fun installedCode(context: Context): Long =
        runCatching { context.packageManager.getPackageInfo(context.packageName, 0).longVersionCode }.getOrDefault(0L)

    /** "1.10.2" > "1.9.9"; a leading "v" and anything after a "-" are ignored. */
    fun isNewer(candidate: String, current: String): Boolean {
        fun parts(v: String) = v.trim().removePrefix("v").removePrefix("V").substringBefore('-').split('.').map { it.toIntOrNull() ?: 0 }
        val a = parts(candidate); val b = parts(current)
        for (i in 0 until maxOf(a.size, b.size)) {
            val x = a.getOrElse(i) { 0 }; val y = b.getOrElse(i) { 0 }
            if (x != y) return x > y
        }
        return false
    }

    /** Reads GitHub's "latest release" answer. Pure, so it can be tested. */
    fun parse(json: String): Release? {
        val j = runCatching { JSONObject(json) }.getOrNull() ?: return null
        if (j.optBoolean("draft") || j.optBoolean("prerelease")) return null
        val tag = j.optString("tag_name").ifBlank { return null }
        val assets = j.optJSONArray("assets") ?: return null
        val apk = (0 until assets.length()).map { assets.getJSONObject(it) }.firstOrNull { it.optString("name").endsWith(".apk", true) } ?: return null
        val url = apk.optString("browser_download_url").takeIf { it.startsWith("https://") } ?: return null
        val digest = apk.optString("digest").takeIf { it.startsWith("sha256:") }?.removePrefix("sha256:")
            ?: Regex("(?i)sha-?256[^0-9a-f]{0,12}([0-9a-f]{64})").find(j.optString("body"))?.groupValues?.get(1)
        return Release(tag.removePrefix("v"), j.optString("body").trim(), url, apk.optLong("size"), digest?.lowercase(), j.optString("html_url"))
    }

    suspend fun check(context: Context): Check = withContext(Dispatchers.IO) {
        val body = runCatching { get(API) }.getOrElse { return@withContext Check.Failed(friendly(it)) }
        val r = parse(body) ?: return@withContext Check.Failed("No Zeus Vault release was found on GitHub")
        if (isNewer(r.version, installedVersion(context))) Check.Available(r) else Check.UpToDate(r.version)
    }

    private fun friendly(e: Throwable) = when (e) {
        is java.net.UnknownHostException -> "No internet connection"
        is java.net.SocketTimeoutException -> "GitHub took too long to answer"
        is HttpError -> if (e.code == 404) "The release page wasn't found on GitHub" else if (e.code == 403) "GitHub is busy; try again in a while" else "GitHub answered with error ${e.code}"
        else -> "Couldn't reach GitHub"
    }

    private class HttpError(val code: Int) : Exception("HTTP $code")

    private fun open(url: String): HttpURLConnection {
        var u = URL(url)
        repeat(5) {
            require(u.protocol.equals("https", ignoreCase = true) && u.host.lowercase() in ALLOWED_HOSTS.split(',')) { "Refusing to contact ${u.host}" }
            val c = (u.openConnection() as HttpURLConnection).apply {
                instanceFollowRedirects = false
                connectTimeout = 15_000; readTimeout = 30_000
                setRequestProperty("Accept", "application/vnd.github+json, application/octet-stream")
                setRequestProperty("User-Agent", "ZeusVault-updater")
            }
            val code = c.responseCode
            if (code in 300..399) { u = URL(u, c.getHeaderField("Location") ?: throw HttpError(code)); c.disconnect(); return@repeat }
            if (code != 200) { c.disconnect(); throw HttpError(code) }
            return c
        }
        throw HttpError(310)
    }

    private fun get(url: String): String = open(url).let { c -> try { c.inputStream.bufferedReader().readText() } finally { c.disconnect() } }

    /**
     * Downloads into the app's private cache and checks the file. Returns the APK or throws with a reason.
     * GitHub's file servers allow byte ranges, so the APK comes down over 4 connections at once (one
     * connection is often slow on mobile networks); if ranges aren't offered it falls back to one stream.
     * Progress is reported at most 8 times a second.
     */
    suspend fun download(context: Context, r: Release, onProgress: (Long, Long) -> Unit): File = withContext(Dispatchers.IO) {
        val dir = File(context.cacheDir, "updates").apply { mkdirs(); listFiles()?.forEach { it.delete() } }
        val out = File(dir, "ZeusVault-${r.version}.apk")
        val done = java.util.concurrent.atomic.AtomicLong(0)
        val lastReport = java.util.concurrent.atomic.AtomicLong(0L)
        fun report(total: Long) {
            val now = System.nanoTime()
            val prev = lastReport.get()
            if ((now - prev > 125_000_000L && lastReport.compareAndSet(prev, now)) || (total > 0 && done.get() >= total)) {
                onProgress(done.get(), total)
            }
        }
        // Follow GitHub's redirect once to the file server, so every part asks the same final address.
        val first = open(r.apkUrl)
        val finalUrl = first.url.toString()
        val total = first.contentLengthLong.takeIf { it > 0 } ?: r.apkSize
        val ranges = first.getHeaderField("Accept-Ranges")?.contains("bytes") == true && total > 4L * 1024 * 1024
        if (!ranges) {
            try {
                first.inputStream.use { input ->
                    out.outputStream().use { o ->
                        val buf = ByteArray(256 * 1024)
                        while (true) { val n = input.read(buf); if (n < 0) break; o.write(buf, 0, n); done.addAndGet(n.toLong()); report(total) }
                    }
                }
            } finally { first.disconnect() }
        } else {
            first.disconnect()
            java.io.RandomAccessFile(out, "rw").use { it.setLength(total) }
            val parts = 4
            val size = (total + parts - 1) / parts
            kotlinx.coroutines.coroutineScope {
                (0 until parts).map { i ->
                    val from = i * size
                    val to = minOf(total, from + size) - 1
                    async { part(finalUrl, from, to, out, done) { report(total) } }
                }.forEach { it.await() }
            }
        }
        onProgress(done.get(), total)
        if (total > 0 && out.length() != total) { out.delete(); error("The download stopped early. Try again.") }
        if (out.length() <= 0L) { out.delete(); error("The download was empty. Try again.") }
        val sha = MessageDigest.getInstance("SHA-256")
        out.inputStream().use { i -> val buf = ByteArray(256 * 1024); while (true) { val n = i.read(buf); if (n < 0) break; sha.update(buf, 0, n) } }
        val hex = sha.digest().joinToString("") { "%02x".format(it) }
        if (r.sha256 != null && r.sha256 != hex) { out.delete(); error("The download was damaged (checksum didn't match). Try again.") }
        verify(context, out)
        out
    }

    /** One byte range of the APK, written at its place in the file; retried up to 3 times from where it stopped. */
    private fun part(url: String, from: Long, to: Long, out: File, done: java.util.concurrent.atomic.AtomicLong, report: () -> Unit) {
        var pos = from
        var tries = 0
        while (pos <= to) {
            try {
                val u = URL(url)
                require(u.protocol.equals("https", ignoreCase = true) && u.host.lowercase() in ALLOWED_HOSTS.split(',')) { "Refusing to contact ${u.host}" }
                val c = (u.openConnection() as HttpURLConnection).apply {
                    instanceFollowRedirects = false
                    connectTimeout = 15_000; readTimeout = 30_000
                    setRequestProperty("Range", "bytes=$pos-$to")
                    setRequestProperty("User-Agent", "ZeusVault-updater")
                }
                try {
                    if (c.responseCode != 206) throw HttpError(c.responseCode)
                    java.io.RandomAccessFile(out, "rw").use { f ->
                        f.seek(pos)
                        c.inputStream.use { input ->
                            val buf = ByteArray(256 * 1024)
                            while (pos <= to) {
                                val n = input.read(buf, 0, minOf(buf.size.toLong(), to - pos + 1).toInt()); if (n < 0) break
                                f.write(buf, 0, n); pos += n; done.addAndGet(n.toLong()); report()
                            }
                        }
                    }
                } finally { c.disconnect() }
            } catch (e: Exception) {
                if (++tries >= 3) throw e
            }
        }
    }

    /** Same package, newer, same signing key; throws with a plain reason otherwise. */
    fun verify(context: Context, apk: File) {
        val pm = context.packageManager
        val flags = PackageManager.GET_SIGNING_CERTIFICATES
        val info = pm.getPackageArchiveInfo(apk.path, flags) ?: run { apk.delete(); error("The downloaded file isn't an app") }
        if (info.packageName != context.packageName) { apk.delete(); error("The downloaded file isn't Zeus Vault") }
        if (info.longVersionCode <= installedCode(context)) { apk.delete(); error("The download isn't newer than this version") }
        fun fingerprint(cert: android.content.pm.Signature) = MessageDigest.getInstance("SHA-256").digest(cert.toByteArray()).joinToString("") { "%02x".format(it) }
        val theirs = info.signingInfo?.apkContentsSigners?.map(::fingerprint)?.toSet().orEmpty()
        val ours = pm.getPackageInfo(context.packageName, flags).signingInfo?.apkContentsSigners?.map(::fingerprint)?.toSet().orEmpty()
        if (theirs.isEmpty() || theirs != ours) { apk.delete(); error("The download isn't signed with Zeus Vault's key, so it wasn't installed") }
    }

    /** Android must allow Zeus Vault to install apps ("Install unknown apps"); asked for once. */
    fun canInstall(context: Context): Boolean = context.packageManager.canRequestPackageInstalls()

    fun allowInstallsIntent(context: Context) =
        Intent(android.provider.Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, "package:${context.packageName}".toUri())

    /**
     * Hands the APK to Android's installer as an update of this app. When Zeus Vault installed the
     * version that's running (true after the first in-app update), Android 12+ can update without
     * a confirmation tap; otherwise Android shows its own "Update" prompt.
     */
    fun install(context: Context, apk: File) {
        val pi = context.packageManager.packageInstaller
        val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply {
            setAppPackageName(context.packageName)
            if (Build.VERSION.SDK_INT >= 31) setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED)
            if (Build.VERSION.SDK_INT >= 34) setRequestUpdateOwnership(true)
        }
        val id = pi.createSession(params)
        try {
            pi.openSession(id).use { s ->
                s.openWrite("base.apk", 0, apk.length()).use { o -> apk.inputStream().use { it.copyTo(o) }; s.fsync(o) }
                val result = PendingIntent.getBroadcast(
                    context, id, Intent(context, InstallResultReceiver::class.java).setPackage(context.packageName),
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE,
                )
                s.commit(result.intentSender)
            }
        } catch (e: Exception) {
            runCatching { pi.abandonSession(id) }
            throw e
        }
    }
}

/** Android's answer to an install: show its confirmation if it needs one, or report a failure. */
class InstallResultReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        when (val status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)) {
            PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                @Suppress("DEPRECATION")
                val confirm = if (Build.VERSION.SDK_INT >= 33) intent.getParcelableExtra(Intent.EXTRA_INTENT, Intent::class.java) else intent.getParcelableExtra(Intent.EXTRA_INTENT)
                confirm?.let { runCatching { context.startActivity(it.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } }
            }
            PackageInstaller.STATUS_SUCCESS -> Unit   // The new version starts; MainActivity shows "Updated".
            else -> {
                val why = intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE)
                com.zeusvault.core.session.Notifier.simple(
                    context, "Update not installed",
                    if (status == PackageInstaller.STATUS_FAILURE_ABORTED) "The update was cancelled. You can try again from Me > Updates." else "Android said: ${why ?: "install failed"}. Try again from Me > Updates.",
                    "update",
                )
            }
        }
    }
}

/** After an update Android restarts the app process; this says so, once. */
class UpdatedReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_MY_PACKAGE_REPLACED) return
        context.cacheDir.resolve("updates").listFiles()?.forEach { it.delete() }
        com.zeusvault.core.session.Notifier.simple(context, "Zeus Vault updated to ${Updater.installedVersion(context)}", "Your vault and settings are as you left them.", "update")
    }
}
