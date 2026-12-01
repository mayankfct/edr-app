package com.forensiccybertech.eagleye.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.delay

/** How often visible screens reload on their own, like the console's refetch-on-focus plus periodic refresh. */
const val AUTO_REFRESH_MS = 30_000L

/**
 * Keeps a screen current without the user pulling to refresh: [onRefresh] runs when the screen appears or the app comes back
 * to the foreground, then every [intervalMs] while the screen is visible. Nothing runs in the background. Pass
 * [enabled] = false to pause (for example while a dialog or editor is open, or while the user is deep in a paged list).
 */
@Composable
fun AutoRefresh(intervalMs: Long = AUTO_REFRESH_MS, enabled: Boolean = true, onRefresh: () -> Unit) {
    val owner = LocalLifecycleOwner.current
    val current by rememberUpdatedState(onRefresh)
    val on by rememberUpdatedState(enabled)
    LaunchedEffect(owner, intervalMs) {
        owner.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                if (on) current()
                delay(intervalMs)
            }
        }
    }
}
