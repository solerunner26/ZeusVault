package com.zeusvault.autofill

import android.app.PendingIntent
import android.app.assist.AssistStructure
import android.content.Intent
import android.os.CancellationSignal
import android.service.autofill.AutofillService
import android.service.autofill.Dataset
import android.service.autofill.FillCallback
import android.service.autofill.FillRequest
import android.service.autofill.FillResponse
import android.service.autofill.SaveCallback
import android.service.autofill.SaveInfo
import android.service.autofill.SaveRequest
import android.text.InputType
import android.view.View
import android.view.autofill.AutofillId
import android.view.autofill.AutofillValue
import android.widget.RemoteViews
import com.zeusvault.R
import com.zeusvault.ZeusApp
import com.zeusvault.core.crypto.Slot
import com.zeusvault.core.domain.VaultRecord
import org.json.JSONObject

/** What the autofill request is about: the requesting app, the web domain (in browsers) and the fields. */
data class ParsedForm(
    val packageName: String,
    val webDomain: String?,
    val username: List<AutofillId>,
    val password: List<AutofillId>,
    val usernameValue: String? = null,
    val passwordValue: String? = null,
)

object FormParser {
    private val userWords = Regex("""\b(user|userid|username|email|login|customer|account|mobile|phone)\b""")
    private val passWords = Regex("""\b(password|passwd|pass|pwd|pin|mpin|secret)\b""")

    fun parse(structure: AssistStructure): ParsedForm {
        val users = mutableListOf<AutofillId>()
        val passes = mutableListOf<AutofillId>()
        val userDomains = mutableSetOf<String>()
        val passDomains = mutableSetOf<String>()
        var userValue: String? = null
        var passValue: String? = null
        fun visit(n: AssistStructure.ViewNode, parentDomain: String?) {
            // Keep the domain scoped to this node's own subtree so a sibling/ad frame cannot overwrite it.
            val nodeDomain = n.webDomain?.takeIf { it.isNotBlank() }?.let { it.trim() } ?: parentDomain
            val id = n.autofillId
            if (id != null && n.autofillType == View.AUTOFILL_TYPE_TEXT) {
                val hints = n.autofillHints?.map { it.lowercase() } ?: emptyList()
                val htmlName = n.htmlInfo?.attributes?.firstOrNull { it.first.equals("name", ignoreCase = true) }?.second
                val htmlType = n.htmlInfo?.attributes?.firstOrNull { it.first.equals("type", ignoreCase = true) }?.second
                val text = listOfNotNull(n.idEntry, n.hint, htmlName).joinToString(" ").lowercase().replace(Regex("[_-]+"), " ")
                val isPassword = hints.any { it.contains("password") } || (n.inputType and InputType.TYPE_MASK_VARIATION).let {
                    it == InputType.TYPE_TEXT_VARIATION_PASSWORD || it == InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD || it == InputType.TYPE_NUMBER_VARIATION_PASSWORD
                } || htmlType.equals("password", ignoreCase = true) || passWords.containsMatchIn(text)
                val isUser = !isPassword && (hints.any { it.contains("username") || it.contains("email") || it.contains("phone") } || userWords.containsMatchIn(text))
                if (isPassword) {
                    passes += id
                    nodeDomain?.let { passDomains += LoginMatcher.registrable(it) }
                    n.autofillValue?.takeIf { it.isText }?.textValue?.toString()?.let { passValue = it }
                } else if (isUser) {
                    users += id
                    nodeDomain?.let { userDomains += LoginMatcher.registrable(it) }
                    n.autofillValue?.takeIf { it.isText }?.textValue?.toString()?.let { userValue = it }
                }
            }
            for (i in 0 until n.childCount) visit(n.getChildAt(i), nodeDomain)
        }
        for (i in 0 until structure.windowNodeCount) visit(structure.getWindowNodeAt(i).rootViewNode, null)
        // Only accept a domain when the matched fields unambiguously share a single registrable domain.
        val domain = when {
            passDomains.isNotEmpty() -> passDomains.singleOrNull()
            else -> userDomains.singleOrNull()
        }
        // A lone username before a password field may be unlabeled; keep the first text field then.
        val pkg = structure.activityComponent?.packageName.orEmpty()
        return ParsedForm(pkg, domain, users, passes, userValue, passValue)
    }
}

/**
 * Matches by the app's package name or the website's domain, so a look-alike app gets nothing.
 * Browsers are matched only on the page's domain, never on the browser's own package.
 */
object LoginMatcher {
    private val browsers = setOf("com.android.chrome", "org.mozilla.firefox", "com.brave.browser", "com.microsoft.emmx", "com.sec.android.app.sbrowser", "com.opera.browser", "com.chrome.beta")

    fun registrable(domain: String): String {
        val parts = domain.lowercase().removePrefix("www.").split('.').filter { it.isNotEmpty() }
        if (parts.size <= 2) return parts.joinToString(".")
        val twoLevel = setOf("co.in", "net.in", "org.in", "gov.in", "co.uk", "com.au", "ac.in")
        val lastTwo = parts.takeLast(2).joinToString(".")
        return if (lastTwo in twoLevel) parts.takeLast(3).joinToString(".") else lastTwo
    }

    fun hostOf(website: String): String? {
        val raw = website.trim()
        if (raw.isEmpty()) return null
        val noScheme = raw.substringAfter("://", raw)
        val authority = noScheme.substringBefore('/').substringBefore('?').substringBefore('#')
        val hostPort = authority.substringAfterLast('@')
        val host = hostPort.substringBefore(':').lowercase()
        return host.takeIf { it.contains('.') && !it.contains(' ') }
    }

    fun matches(login: VaultRecord, packageName: String, webDomain: String?): Boolean {
        // Only trust webDomain from known browsers; arbitrary apps must match by package name.
        if (packageName in browsers) {
            val d = webDomain ?: return false
            val site = login["website"]?.let(::hostOf) ?: return false
            return registrable(site) == registrable(d)
        }
        return login["package"]?.trim() == packageName
    }

    fun isBrowser(pkg: String) = pkg in browsers
}

class ZeusAutofillService : AutofillService() {
    override fun onFillRequest(request: FillRequest, cancellationSignal: CancellationSignal, callback: FillCallback) {
        val structure = request.fillContexts.lastOrNull()?.structure ?: return callback.onSuccess(null)
        val form = FormParser.parse(structure)
        if (form.packageName.isEmpty()) return callback.onSuccess(null)
        if (form.password.isEmpty() && form.username.isEmpty()) return callback.onSuccess(null)
        if (form.packageName == packageName) return callback.onSuccess(null)
        val ids = (form.username + form.password).toTypedArray()
        val auth = Intent(this, AutofillAuthActivity::class.java).apply {
            putExtra(AutofillAuthActivity.EXTRA_PACKAGE, form.packageName)
            putExtra(AutofillAuthActivity.EXTRA_DOMAIN, form.webDomain)
            putExtra(AutofillAuthActivity.EXTRA_USER_IDS, form.username.toTypedArray())
            putExtra(AutofillAuthActivity.EXTRA_PASS_IDS, form.password.toTypedArray())
        }
        val sender = PendingIntent.getActivity(this, form.packageName.hashCode(), auth, PendingIntent.FLAG_MUTABLE or PendingIntent.FLAG_UPDATE_CURRENT).intentSender
        val presentation = RemoteViews(packageName, R.layout.autofill_item).apply { setTextViewText(R.id.autofill_text, "Zeus Vault: unlock to fill") }
        val response = FillResponse.Builder()
            .setAuthentication(ids, sender, presentation)
        if (form.password.isNotEmpty()) {
            response.setSaveInfo(SaveInfo.Builder(SaveInfo.SAVE_DATA_TYPE_PASSWORD or (if (form.username.isNotEmpty()) SaveInfo.SAVE_DATA_TYPE_USERNAME else 0), ids).build())
        }
        callback.onSuccess(response.build())
    }

    /** Offers to save a new login typed elsewhere; it waits, sealed, until the vault is next opened. */
    override fun onSaveRequest(request: SaveRequest, callback: SaveCallback) {
        val structure = request.fillContexts.lastOrNull()?.structure ?: return callback.onSuccess()
        val form = FormParser.parse(structure)
        if (form.packageName.isEmpty()) return callback.onSuccess()
        val pw = form.passwordValue
        if (pw.isNullOrEmpty()) return callback.onSuccess()
        val app = (applicationContext as ZeusApp).container
        val event = JSONObject().put("type", "login").put("package", form.packageName).put("domain", form.webDomain ?: "")
            .put("username", form.usernameValue ?: "").put("password", pw)
        app.keys.inboxPublic(Slot.MAIN)?.let { app.inbox.append(Slot.MAIN.id, it, event) }
        callback.onSuccess()
    }

    companion object {
        fun dataset(userIds: List<AutofillId>, passIds: List<AutofillId>, label: String, username: String?, password: String?, pkg: String): Dataset {
            val rv = RemoteViews(pkg, R.layout.autofill_item).apply { setTextViewText(R.id.autofill_text, label) }
            val b = Dataset.Builder(rv)
            if (username != null) userIds.forEach { b.setValue(it, AutofillValue.forText(username)) }
            // Avoid filling multiple password fields (e.g. old/new password) indiscriminately.
            if (password != null && passIds.size == 1) passIds.forEach { b.setValue(it, AutofillValue.forText(password)) }
            else if (password != null && passIds.isNotEmpty()) b.setValue(passIds.first(), AutofillValue.forText(password))
            return b.build()
        }
    }
}
