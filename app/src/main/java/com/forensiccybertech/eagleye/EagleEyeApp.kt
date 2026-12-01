package com.forensiccybertech.eagleye

import android.app.Application
import com.forensiccybertech.eagleye.data.AuthRepository
import com.forensiccybertech.eagleye.data.EncryptedCookieJar
import com.forensiccybertech.eagleye.data.SecureTokenStore
import com.forensiccybertech.eagleye.data.SessionManager
import com.forensiccybertech.eagleye.network.ApiClient

/** Manual DI container: small app, avoids a DI framework dependency. */
class EagleEyeApp : Application() {
    lateinit var session: SessionManager; private set
    lateinit var api: ApiClient; private set
    lateinit var auth: AuthRepository; private set
    lateinit var theme: com.forensiccybertech.eagleye.ui.theme.ThemeStore; private set
    lateinit var notifications: com.forensiccybertech.eagleye.notify.NotificationSettings; private set

    override fun onCreate() {
        super.onCreate()
        com.forensiccybertech.eagleye.util.CrashGuard.install(this)
        val jar = EncryptedCookieJar(SecureTokenStore(this))
        session = SessionManager(jar)
        api = ApiClient(jar, session)
        auth = AuthRepository(api.http, session, jar)
        theme = com.forensiccybertech.eagleye.ui.theme.ThemeStore(this)
        notifications = com.forensiccybertech.eagleye.notify.NotificationSettings(this)
        com.forensiccybertech.eagleye.notify.AlertNotifier.ensureChannel(this)
        com.forensiccybertech.eagleye.notify.NotificationScheduler.sync(this, notifications.enabled.value)
    }

    /** Alert id from a tapped notification, consumed by MainScaffold. */
    val pendingAlertId = kotlinx.coroutines.flow.MutableStateFlow<String?>(null)
    @Volatile var lastActiveMs: Long = System.currentTimeMillis()

    /** Permissions of the signed-in user; null until loaded or if the server doesn't say (then every control stays visible). */
    val permissions = kotlinx.coroutines.flow.MutableStateFlow<Set<String>?>(null)
    fun can(permission: String): Boolean = permissions.value?.contains(permission) ?: true

    /** Sign out everywhere: stop notifications, tell the server, wipe local session. */
    suspend fun signOut() {
        setNotifications(false)
        permissions.value = null
        auth.logout()
    }

    /** Turns alert notifications on/off together with the background schedule. Signing out also calls this with false. */
    fun setNotifications(on: Boolean) {
        notifications.setEnabled(on)
        com.forensiccybertech.eagleye.notify.NotificationScheduler.sync(this, on)
    }
}
