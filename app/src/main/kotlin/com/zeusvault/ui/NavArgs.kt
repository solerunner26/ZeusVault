package com.zeusvault.ui

import android.net.Uri

/**
 * Navigation arguments are percent-encoded with [Uri.encode] (spaces become %20, never "+").
 * A prefill is "key=value&key=value" with each value encoded, then the whole string encoded once
 * more for the route; Navigation decodes the outer layer and [parsePrefill] the inner one.
 */
object NavArgs {
    fun arg(s: String): String = Uri.encode(s)

    fun prefill(values: Map<String, String>): String =
        Uri.encode(values.entries.joinToString("&") { (k, v) -> "$k=" + Uri.encode(v) })

    fun parsePrefill(p: String?): Map<String, String> = p?.split('&')?.mapNotNull {
        val k = it.substringBefore('=', "")
        val v = it.substringAfter('=', "")
        if (k.isEmpty()) null else k to (Uri.decode(v) ?: v)
    }?.toMap() ?: emptyMap()
}
