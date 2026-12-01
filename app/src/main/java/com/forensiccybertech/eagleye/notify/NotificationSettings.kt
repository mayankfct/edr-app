package com.forensiccybertech.eagleye.notify

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/** Opt-in alert notification preferences. Off by default; turning it on is what triggers the permission request. */
class NotificationSettings(context: Context) {
    private val prefs = context.getSharedPreferences("alert_notifications", Context.MODE_PRIVATE)

    private val _enabled = MutableStateFlow(prefs.getBoolean(K_ENABLED, false))
    val enabled: StateFlow<Boolean> = _enabled

    /** Lowest severity that notifies: "critical", "high", "medium" or "low". */
    private val _minSeverity = MutableStateFlow(prefs.getString(K_MIN, "high") ?: "high")
    val minSeverity: StateFlow<String> = _minSeverity

    /** Newest alert time already seen (epoch ms). 0 = no baseline yet, so the first check notifies nothing. */
    @Volatile var lastSeenMs: Long = prefs.getLong(K_LAST, 0L)
        set(v) { field = v; prefs.edit().putLong(K_LAST, v).apply() }

    fun setEnabled(on: Boolean) {
        prefs.edit().putBoolean(K_ENABLED, on).apply()
        _enabled.value = on
        lastSeenMs = 0L      // re-baseline when toggled, so old alerts never burst out as notifications
    }

    fun setMinSeverity(s: String) {
        prefs.edit().putString(K_MIN, s).apply()
        _minSeverity.value = s
    }

    private companion object {
        const val K_ENABLED = "enabled"
        const val K_MIN = "min_severity"
        const val K_LAST = "last_seen_ms"
    }
}
