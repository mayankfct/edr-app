package com.forensiccybertech.eagleye.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.SearchOff
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.VpnLock
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.forensiccybertech.eagleye.ui.theme.Eagle
import com.forensiccybertech.eagleye.util.ErrorKind
import com.forensiccybertech.eagleye.util.errorKindFor

private fun ErrorKind.icon(): ImageVector = when (this) {
    ErrorKind.Offline -> Icons.Filled.CloudOff
    ErrorKind.Timeout -> Icons.Filled.Schedule
    ErrorKind.Session, ErrorKind.Forbidden -> Icons.Filled.Lock
    ErrorKind.NotFound -> Icons.Filled.SearchOff
    ErrorKind.Server, ErrorKind.RateLimited -> Icons.Filled.Storage
    ErrorKind.Secure -> Icons.Filled.VpnLock
    ErrorKind.BadData, ErrorKind.Unknown -> Icons.Filled.ErrorOutline
}

/** Inline error card for a list or section: icon, heading, plain-language message and a Try again button. */
@Composable
fun ErrorState(message: String, onRetry: (() -> Unit)?, modifier: Modifier = Modifier, kind: ErrorKind = errorKindFor(message)) {
    val e = Eagle.colors
    Card(modifier.fillMaxWidth(), colors = eagleCardColors(), border = BorderStroke(1.dp, e.critical.border.copy(alpha = 0.6f))) {
        Column(Modifier.fillMaxWidth().padding(20.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Icon(kind.icon(), null, Modifier.size(36.dp), tint = e.critical.fg)
            Text(kind.title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center)
            Text(message, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
            if (onRetry != null && kind.retryable) Button(onRetry) { Icon(Icons.Filled.Refresh, null, Modifier.size(18.dp)); Text("  Try again") }
        }
    }
}

/** Full-screen version for fatal states (a screen failed to load, or the app recovered from a crash). */
@Composable
fun ErrorPage(title: String, message: String, actionLabel: String, onAction: () -> Unit, modifier: Modifier = Modifier) {
    val e = Eagle.colors
    Column(modifier.fillMaxSize().padding(32.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
        Icon(Icons.Filled.ErrorOutline, null, Modifier.size(64.dp), tint = e.critical.fg)
        Text(title, Modifier.padding(top = 16.dp), style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
        Text(message, Modifier.padding(top = 8.dp, bottom = 24.dp), style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
        Button(onAction) { Text(actionLabel) }
    }
}

/** Empty list placeholder, so "nothing here" never looks like a failure. */
@Composable
fun EmptyState(text: String, modifier: Modifier = Modifier) {
    Column(modifier.fillMaxWidth().padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Icon(Icons.Filled.SearchOff, null, Modifier.size(32.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(text, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
    }
}
