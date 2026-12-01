package com.forensiccybertech.eagleye.notify

import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.forensiccybertech.eagleye.EagleEyeApp
import com.forensiccybertech.eagleye.data.AlertParser
import com.forensiccybertech.eagleye.data.SessionState
import com.forensiccybertech.eagleye.util.parseTimestamp
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.IOException
import java.util.concurrent.TimeUnit

/** Looks for alerts newer than the last one seen and notifies. Shared by the background worker and the in-app 30 s loop. */
object AlertPoller {
    private val SEVERITIES = listOf("critical", "high", "medium", "low")
    private val lock = Mutex()   // worker and foreground loop run in the same process: never notify the same alert twice

    private fun rank(s: String) = SEVERITIES.indexOf(s.lowercase()).let { if (it < 0) SEVERITIES.size else it }

    suspend fun check(app: EagleEyeApp) = lock.withLock {
        val settings = app.notifications
        if (!settings.enabled.value || app.session.state.value != SessionState.LoggedIn) return@withLock
        val alerts = AlertParser.parseResponse(app.api.alerts.alerts(0, 25).use { it.string() })
        val stamped = alerts.mapNotNull { a -> parseTimestamp(a.timestamp)?.toEpochMilli()?.let { a to it } }
        if (stamped.isEmpty()) return@withLock
        val newest = stamped.maxOf { it.second }
        val last = settings.lastSeenMs
        if (last == 0L) { settings.lastSeenMs = newest; return@withLock }   // first run: baseline only, no burst of old alerts
        val threshold = rank(settings.minSeverity.value)
        val fresh = stamped.filter { it.second > last && rank(it.first.severity) <= threshold }
            .sortedByDescending { it.second }.map { it.first }
        if (newest > last) settings.lastSeenMs = newest
        AlertNotifier.post(app, fresh)
    }
}

class AlertPollWorker(ctx: Context, params: WorkerParameters) : CoroutineWorker(ctx, params) {
    override suspend fun doWork(): Result = try {
        AlertPoller.check(applicationContext as EagleEyeApp)
        Result.success()
    } catch (e: IOException) {
        Result.retry()
    } catch (e: kotlinx.coroutines.CancellationException) {
        throw e
    } catch (e: Exception) {
        Result.success()   // parse/auth problems: try again at the next scheduled run
    }
}

object NotificationScheduler {
    private const val WORK = "alert_poll"

    /** Android's minimum period for periodic work is 15 minutes; the open app additionally checks every 30 s. */
    fun sync(ctx: Context, enabled: Boolean) {
        val wm = WorkManager.getInstance(ctx)
        if (!enabled) { wm.cancelUniqueWork(WORK); return }
        val req = PeriodicWorkRequestBuilder<AlertPollWorker>(15, TimeUnit.MINUTES)
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()).build()
        wm.enqueueUniquePeriodicWork(WORK, ExistingPeriodicWorkPolicy.KEEP, req)
    }
}
