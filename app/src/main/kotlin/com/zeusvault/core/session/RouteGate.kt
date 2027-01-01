package com.zeusvault.core.session

import androidx.core.content.edit
import android.content.Context
import android.content.Intent
import android.util.Base64
import java.security.MessageDigest
import java.security.SecureRandom

/**
 * MainActivity is exported (it is the launcher and takes shares), so any app could start it with a
 * route extra and jump an unlocked vault to any screen. Our own notifications and widgets add a
 * per-install secret with the route; routes without it are ignored.
 */
object RouteGate {
    const val EXTRA_ROUTE = "route"
    private const val EXTRA_TOKEN = "route_token"
    private const val PREFS = "zv_route_gate"

    @Volatile private var cached: String? = null

    private fun token(context: Context): String = cached ?: synchronized(this) {
        cached ?: run {
            val p = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            p.getString("t", null) ?: Base64.encodeToString(ByteArray(24).also { SecureRandom().nextBytes(it) }, Base64.NO_WRAP)
                .also { p.edit { putString("t", it) } }
        }.also { cached = it }
    }

    fun sign(context: Context, intent: Intent, route: String): Intent =
        intent.putExtra(EXTRA_ROUTE, route).putExtra(EXTRA_TOKEN, token(context))

    /** The route if the intent came from Zeus Vault itself, otherwise null. */
    fun accept(context: Context, intent: Intent): String? {
        val route = runCatching { intent.getStringExtra(EXTRA_ROUTE) }.getOrNull() ?: return null
        val given = runCatching { intent.getStringExtra(EXTRA_TOKEN) }.getOrNull() ?: return null
        if (route.length > 200) return null
        return route.takeIf { MessageDigest.isEqual(given.toByteArray(), token(context).toByteArray()) }
    }
}
