package com.example.notifications

import android.content.Context
import android.net.Uri
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.first

private val Context.notifDataStore: DataStore<Preferences> by preferencesDataStore(name = "syntel_notifications")

/**
 * Persists the active cafe code (detected from WebView navigation) and previously delivered
 * notification keys so foreground and WorkManager background polling never duplicate alerts.
 */
object NotificationPrefs {

    private val KEY_ACTIVE_CAFE = stringPreferencesKey("active_cafe_code")
    private val KEY_SEEN_KEYS = stringSetPreferencesKey("seen_notification_keys")
    private val KEY_INITIALIZED = booleanPreferencesKey("seen_initialized")

    private val RESERVED_SEGMENTS = setOf(
        "",
        "login",
        "logout",
        "accounts",
        "select-cafe",
        "offline",
        "sw.js",
        "manifest.webmanifest",
        "health",
        "backup",
        "api",
        "static",
        "media",
        "admin",
        "swagger",
        "redoc",
        "__app_assets__",
    )

    fun extractCafeCodeFromUrl(url: String?, baseHost: String): String? {
        if (url.isNullOrBlank()) return null
        val uri = runCatching { Uri.parse(url) }.getOrNull() ?: return null
        if (!uri.host.equals(baseHost, ignoreCase = true)) return null
        val firstSegment = uri.pathSegments.firstOrNull()?.trim().orEmpty()
        if (firstSegment.isEmpty() || firstSegment.lowercase() in RESERVED_SEGMENTS) {
            return null
        }
        return firstSegment
    }

    fun isAuthResetUrl(url: String?, baseHost: String): Boolean {
        if (url.isNullOrBlank()) return false
        val uri = runCatching { Uri.parse(url) }.getOrNull() ?: return false
        if (!uri.host.equals(baseHost, ignoreCase = true)) return false
        val first = uri.pathSegments.firstOrNull()?.lowercase().orEmpty()
        return first == "login" || first == "logout" || first == "accounts"
    }

    suspend fun setActiveCafe(context: Context, cafeCode: String) {
        context.notifDataStore.edit { prefs ->
            val prev = prefs[KEY_ACTIVE_CAFE].orEmpty()
            if (prev != cafeCode) {
                prefs[KEY_ACTIVE_CAFE] = cafeCode
            }
        }
    }

    suspend fun clearSession(context: Context) {
        context.notifDataStore.edit { prefs ->
            prefs.remove(KEY_ACTIVE_CAFE)
            prefs.remove(KEY_SEEN_KEYS)
            prefs.remove(KEY_INITIALIZED)
        }
    }

    suspend fun getActiveCafe(context: Context): String {
        return context.notifDataStore.data.first()[KEY_ACTIVE_CAFE].orEmpty()
    }

    suspend fun getSeenKeys(context: Context): Pair<Boolean, Set<String>> {
        val prefs = context.notifDataStore.data.first()
        val initialized = prefs[KEY_INITIALIZED] ?: false
        val seen = prefs[KEY_SEEN_KEYS] ?: emptySet()
        return initialized to seen
    }

    suspend fun addSeenKeys(context: Context, newKeys: Collection<String>) {
        context.notifDataStore.edit { prefs ->
            val current = prefs[KEY_SEEN_KEYS]?.toMutableList() ?: mutableListOf()
            newKeys.forEach { k ->
                if (k !in current) current.add(k)
            }
            val trimmed = if (current.size > 60) current.takeLast(60).toSet() else current.toSet()
            prefs[KEY_SEEN_KEYS] = trimmed
            prefs[KEY_INITIALIZED] = true
        }
    }
}
