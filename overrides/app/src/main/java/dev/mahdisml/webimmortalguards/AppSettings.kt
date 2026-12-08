package dev.mahdisml.webimmortalguards

import android.content.Context

object AppSettings {
    private const val PREFS = "alaki_settings"
    private const val MODE = "split_mode"
    private const val SELECTED = "selected_packages"
    private const val RECONNECT = "auto_reconnect"
    private const val DNS = "dns_provider"

    const val MODE_ONLY = "only"
    const val MODE_EXCEPT = "except"

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun mode(context: Context): String = prefs(context).getString(MODE, MODE_ONLY) ?: MODE_ONLY
    fun setMode(context: Context, value: String) { prefs(context).edit().putString(MODE, value).apply() }

    fun selected(context: Context): Set<String> =
        prefs(context).getStringSet(SELECTED, setOf("com.google.android.youtube"))?.toSet()
            ?: setOf("com.google.android.youtube")

    fun setSelected(context: Context, value: Set<String>) {
        prefs(context).edit().putStringSet(SELECTED, value.toSet()).apply()
    }

    fun autoReconnect(context: Context): Boolean = prefs(context).getBoolean(RECONNECT, true)
    fun setAutoReconnect(context: Context, value: Boolean) { prefs(context).edit().putBoolean(RECONNECT, value).apply() }

    fun dns(context: Context): String = prefs(context).getString(DNS, "auto") ?: "auto"
    fun setDns(context: Context, value: String) { prefs(context).edit().putString(DNS, value).apply() }

    fun dnsUrl(context: Context): String = when (dns(context)) {
        "cloudflare" -> "https://cloudflare-dns.com/dns-query?dns="
        "quad9" -> "https://dns.quad9.net/dns-query?dns="
        else -> "https://sky.rethinkdns.com/?dns="
    }
}
