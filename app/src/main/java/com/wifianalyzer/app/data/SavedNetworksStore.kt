package com.wifianalyzer.app.data

import android.content.Context

/**
 * Local store for the networks the user marks as their own. Holds the SSID and
 * the password the user entered for it, so the app can reconnect with one tap.
 *
 * This is a personal credential store (like a password manager for your own
 * Wi-Fi): the user explicitly saves networks they own, with passwords they
 * know. It never discovers or guesses passwords.
 *
 * Stored in private app storage only; nothing is uploaded.
 */
class SavedNetworksStore(context: Context) {

    private val prefs = context.applicationContext
        .getSharedPreferences("saved_networks", Context.MODE_PRIVATE)

    fun savedSsids(): Set<String> =
        (prefs.getStringSet(KEY_SSIDS, emptySet()) ?: emptySet()).toSet()

    fun isSaved(ssid: String): Boolean = savedSsids().contains(ssid)

    fun passwordFor(ssid: String): String? = prefs.getString(passwordKey(ssid), null)

    fun save(ssid: String, password: String) {
        if (ssid.isBlank()) return
        val updated = savedSsids().toMutableSet().apply { add(ssid) }
        prefs.edit()
            .putStringSet(KEY_SSIDS, updated)
            .putString(passwordKey(ssid), password)
            .apply()
    }

    fun remove(ssid: String) {
        val updated = savedSsids().toMutableSet().apply { remove(ssid) }
        prefs.edit()
            .putStringSet(KEY_SSIDS, updated)
            .remove(passwordKey(ssid))
            .apply()
    }

    private fun passwordKey(ssid: String) = "pw:$ssid"

    companion object {
        private const val KEY_SSIDS = "ssids"
    }
}
