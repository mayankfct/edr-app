package com.forensiccybertech.eagleye

import android.content.Intent
import android.os.Bundle
import android.view.WindowManager
import com.forensiccybertech.eagleye.notify.AlertNotifier
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.forensiccybertech.eagleye.ui.components.ErrorPage
import com.forensiccybertech.eagleye.util.CrashGuard
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.forensiccybertech.eagleye.data.SessionState
import com.forensiccybertech.eagleye.ui.MainScaffold
import com.forensiccybertech.eagleye.ui.login.LoginScreen
import com.forensiccybertech.eagleye.ui.theme.EagleEyeTheme
import com.forensiccybertech.eagleye.ui.theme.ThemeMode
import com.forensiccybertech.eagleye.util.onlineFlow

class MainActivity : ComponentActivity() {
    private fun handleIntent(i: Intent?) {
        i?.getStringExtra(AlertNotifier.EXTRA_ALERT_ID)?.let { (application as EagleEyeApp).pendingAlertId.value = it }
    }
    override fun onNewIntent(intent: Intent) { super.onNewIntent(intent); handleIntent(intent) }
    override fun onUserInteraction() { super.onUserInteraction(); (application as EagleEyeApp).lastActiveMs = System.currentTimeMillis() }

    override fun onCreate(savedInstanceState: Bundle?) {
        installSplashScreen()
        super.onCreate(savedInstanceState)
        val app = application as EagleEyeApp
        // Security console: no screenshots, screen recording or recents thumbnail.
        window.setFlags(WindowManager.LayoutParams.FLAG_SECURE, WindowManager.LayoutParams.FLAG_SECURE)
        handleIntent(intent)
        setContent {
            val mode by app.theme.mode.collectAsStateWithLifecycle()
            val dark = when (mode) { ThemeMode.System -> isSystemInDarkTheme(); ThemeMode.Light -> false; ThemeMode.Dark -> true }
            EagleEyeTheme(darkTheme = dark) {
                val state by app.session.state.collectAsStateWithLifecycle()
                val online by remember { applicationContext.onlineFlow() }.collectAsStateWithLifecycle(initialValue = true)
                var crashed by remember { mutableStateOf(CrashGuard.pending(applicationContext) != null) }
                Surface(Modifier.fillMaxSize()) {
                    if (crashed) {
                        ErrorPage(title = "EaglEye closed unexpectedly", message = "Sorry about that. Your session is safe. If this keeps happening, update the app or tell your administrator.",
                            actionLabel = "Continue", onAction = { CrashGuard.clear(applicationContext); crashed = false })
                        return@Surface
                    }
                    Column(Modifier.fillMaxSize()) {
                        // Signed in: the header's LIVE/OFFLINE pill covers connectivity. Login screen gets a banner.
                        if (!online && state != SessionState.LoggedIn) Text(
                            "No internet connection", Modifier.fillMaxWidth().statusBarsPadding().padding(8.dp),
                            color = MaterialTheme.colorScheme.error
                        )
                        when (state) {
                            SessionState.LoggedIn -> MainScaffold(app)
                            else -> LoginScreen(app, sessionExpired = state == SessionState.Expired)
                        }
                    }
                }
            }
        }
    }
}
