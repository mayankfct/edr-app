package com.forensiccybertech.eagleye.util

import android.content.Context

/**
 * Remembers that the app crashed (only the exception class name, nothing else) so the next launch can show a
 * "recovered" page instead of silently restarting. Delegates to the previous handler, so normal crash reporting is unaffected.
 */
object CrashGuard {
    private const val PREFS = "crash_guard"
    private const val KEY = "last"

    fun install(ctx: Context) {
        val app = ctx.applicationContext
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { t, e ->
            runCatching { app.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(KEY, e.javaClass.simpleName).commit() }
            previous?.uncaughtException(t, e)
        }
    }

    /** Exception class of the last crash, or null if the previous run ended normally. */
    fun pending(ctx: Context): String? = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY, null)
    fun clear(ctx: Context) { ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().remove(KEY).apply() }
}
