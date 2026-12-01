package com.forensiccybertech.eagleye.ui.more

import com.forensiccybertech.eagleye.ui.components.AutoRefresh
import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.forensiccybertech.eagleye.EagleEyeApp
import com.forensiccybertech.eagleye.data.ConsoleParser
import com.forensiccybertech.eagleye.data.DeviceEvent
import com.forensiccybertech.eagleye.data.InstallInfo
import com.forensiccybertech.eagleye.data.Recipient
import com.forensiccybertech.eagleye.network.WriteException
import com.forensiccybertech.eagleye.ui.components.DropdownChip
import com.forensiccybertech.eagleye.ui.components.EmptyState
import com.forensiccybertech.eagleye.ui.components.ErrorState
import com.forensiccybertech.eagleye.ui.components.KpiCard
import com.forensiccybertech.eagleye.ui.components.MonoBlock
import com.forensiccybertech.eagleye.ui.components.MonoPill
import com.forensiccybertech.eagleye.ui.components.PickerField
import com.forensiccybertech.eagleye.ui.components.SeverityChip
import com.forensiccybertech.eagleye.ui.components.SuggestField
import com.forensiccybertech.eagleye.ui.components.TagChip
import com.forensiccybertech.eagleye.ui.components.eagleCardColors
import com.forensiccybertech.eagleye.ui.components.fmt
import com.forensiccybertech.eagleye.ui.components.interactive
import com.forensiccybertech.eagleye.ui.theme.Eagle
import com.forensiccybertech.eagleye.ui.theme.MonoSmall
import com.forensiccybertech.eagleye.util.ago
import com.forensiccybertech.eagleye.util.errorMessage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

// Permission strings from the console's own permission table.
object Perm {
    const val NOTIFICATION_WRITE = "edr:notification_write"
    const val NOTIFICATION_DELETE = "edr:notification_delete"
    const val SETTING_WRITE = "edr:setting_write"
    const val CUSTOM_RULE_WRITE = "edr:customRule_write"
    const val CUSTOM_RULE_UPDATE = "edr:customRule_update"
    const val CUSTOM_RULE_DELETE = "edr:customRule_delete"
    const val HOST_ISOLATE = "edr:host_isolate"
    const val HOST_COMMAND = "edr:host_command"
}

// ───────────────────────── Removable devices ─────────────────────────

data class DevicesUi(
    val events: List<DeviceEvent> = emptyList(), val loading: Boolean = true, val loadingMore: Boolean = false, val error: String? = null,
    val severity: String? = null, val more: Boolean = false,
)

private const val DEVICE_PAGE = 25

/** The console's Removable Device page is the alerts list filtered to event_category=device_connect. */
class DevicesViewModel(private val app: EagleEyeApp) : ViewModel() {
    private val _ui = MutableStateFlow(DevicesUi())
    val ui: StateFlow<DevicesUi> = _ui
    private var page = 0
    private var job: kotlinx.coroutines.Job? = null
    init { refresh() }
    fun setSeverity(v: String?) { _ui.value = _ui.value.copy(severity = v); refresh() }
    fun refresh() = load(true)
    fun loadMore() { val s = _ui.value; if (!s.loading && !s.loadingMore && s.more) load(false) }
    private fun load(reset: Boolean) {
        job?.cancel()
        job = viewModelScope.launch {
            if (reset) page = 0
            _ui.value = _ui.value.copy(loading = reset, loadingMore = !reset, error = null)
            try {
                val got = ConsoleParser.deviceEvents(app.api.alerts.alerts(page, DEVICE_PAGE, severity = _ui.value.severity, category = "device_connect").use { it.string() })
                page++
                val cur = _ui.value
                _ui.value = cur.copy(events = (if (reset) got else cur.events + got).distinctBy { it.id.ifEmpty { it.timestamp + it.hostname + it.serial } },
                    more = got.size >= DEVICE_PAGE, loading = false, loadingMore = false)
            } catch (e: CancellationException) { throw e } catch (e: Exception) {
                _ui.value = _ui.value.copy(error = errorMessage(e), loading = false, loadingMore = false)
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RemovableDevicesScreen(app: EagleEyeApp) {
    val vm: DevicesViewModel = viewModel(factory = viewModelFactory { initializer { DevicesViewModel(app) } })
    val ui by vm.ui.collectAsStateWithLifecycle()
    AutoRefresh(enabled = ui.events.size <= 25) { vm.refresh() }
    var query by rememberSaveable { mutableStateOf("") }
    val shown = remember(ui.events, query) {
        ui.events.filter { query.isBlank() || it.deviceName.contains(query, true) || it.ruleName.contains(query, true) || it.hostname.contains(query, true) }
    }
    PullToRefreshBox(isRefreshing = ui.loading, onRefresh = vm::refresh, modifier = Modifier.fillMaxSize()) {
        LazyColumn(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(12.dp), contentPadding = PaddingValues(16.dp)) {
            item {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    KpiCard("Device events", fmt(ui.events.size) + if (ui.more) "+" else "", MaterialTheme.colorScheme.primary, Modifier.weight(1f), footnote = "device control")
                    KpiCard("High / critical", fmt(ui.events.count { it.severity == "high" || it.severity == "critical" }), Eagle.colors.high.fg, Modifier.weight(1f),
                        footnote = "${fmt(ui.events.map { it.hostname }.distinct().size)} hosts")
                }
            }
            item {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    SuggestField(query, { query = it }, "Search device, rule or host", emptyList(), onPick = { query = it }, onSearch = {}, modifier = Modifier.fillMaxWidth())
                    DropdownChip("Severity", ui.severity?.replaceFirstChar { it.uppercase() } ?: "All",
                        listOf<Pair<String?, String>>(null to "All severities", "critical" to "Critical", "high" to "High", "medium" to "Medium", "low" to "Low"), vm::setSeverity, active = ui.severity != null)
                }
            }
            ui.error?.let { item { ErrorState(it, vm::refresh) } }
            if (shown.isEmpty() && !ui.loading && ui.error == null) item { EmptyState("No removable-device events.") }
            items(shown, key = { it.id.ifEmpty { it.timestamp + it.hostname + it.serial } }) { DeviceEventCard(it) }
            item {
                if (ui.loadingMore) Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) { CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp) }
                else if (ui.more) TextButton(vm::loadMore, Modifier.fillMaxWidth()) { Text("Load more") }
            }
        }
    }
}

@Composable
private fun DeviceEventCard(d: DeviceEvent) {
    val e = Eagle.colors
    Card(Modifier.fillMaxWidth().interactive(), shape = RoundedCornerShape(8.dp), colors = eagleCardColors(), border = BorderStroke(1.dp, e.border)) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (d.severity.isNotEmpty()) SeverityChip(d.severity, short = true)
                if (d.removable) TagChip("Removable", e.warning)
                Text(d.hostname, Modifier.weight(1f), style = MonoSmall, color = MaterialTheme.colorScheme.primary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (d.timestamp.isNotEmpty()) Text(ago(d.timestamp), style = MonoSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Text(d.deviceName.ifEmpty { d.ruleName.ifEmpty { "Unknown device" } }, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                if (d.deviceClass.isNotEmpty()) MonoPill(d.deviceClass)
                if (d.deviceType.isNotEmpty()) MonoPill(d.deviceType, MaterialTheme.colorScheme.secondary)
                if (d.vendorId.isNotEmpty() || d.productId.isNotEmpty()) MonoPill("${d.vendorId}:${d.productId}", e.info.fg)
                if (d.autoAction.isNotEmpty()) MonoPill(d.autoAction, e.warning)
            }
            if (d.manufacturer.isNotEmpty()) Text(d.manufacturer, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (d.serial.isNotEmpty()) MonoBlock(d.serial, maxLines = 2)
            if (d.autoActionTarget.isNotEmpty()) Text("Target: ${d.autoActionTarget}", style = MonoSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

// ───────────────────────── Install endpoint agent ─────────────────────────

data class InstallUi(val info: InstallInfo? = null, val loading: Boolean = true, val error: String? = null)

class InstallViewModel(private val app: EagleEyeApp) : ViewModel() {
    private val _ui = MutableStateFlow(InstallUi())
    val ui: StateFlow<InstallUi> = _ui
    init { refresh() }
    fun refresh() {
        viewModelScope.launch {
            _ui.value = _ui.value.copy(loading = true, error = null)
            try { _ui.value = InstallUi(ConsoleParser.install(app.api.settings.install().use { it.string() }), loading = false) }
            catch (e: CancellationException) { throw e }
            catch (e: Exception) { _ui.value = _ui.value.copy(loading = false, error = errorMessage(e)) }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun InstallScreen(app: EagleEyeApp) {
    val vm: InstallViewModel = viewModel(factory = viewModelFactory { initializer { InstallViewModel(app) } })
    val ui by vm.ui.collectAsStateWithLifecycle()
    AutoRefresh { vm.refresh() }
    val e = Eagle.colors
    PullToRefreshBox(isRefreshing = ui.loading, onRefresh = vm::refresh, modifier = Modifier.fillMaxSize()) {
        LazyColumn(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(12.dp), contentPadding = PaddingValues(16.dp)) {
            ui.error?.let { item { ErrorState(it, vm::refresh) } }
            ui.info?.let { i ->
                item {
                    Card(Modifier.fillMaxWidth(), shape = RoundedCornerShape(8.dp), colors = eagleCardColors(), border = BorderStroke(1.dp, e.border)) {
                        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text("CUSTOMER ID (CID)", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            if (i.cid.isNotEmpty()) MonoBlock(i.cid, maxLines = 3) else Text("Not available for your account.")
                            Text("Use this ID when installing the Endpoint Security Agent on a device.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
                if (i.prerequisites.isNotEmpty()) item { InfoList("BEFORE YOU BEGIN", i.prerequisites, e.warning, numbered = false) }
                if (i.steps.isNotEmpty()) item { InfoList("INSTALL STEPS", i.steps, MaterialTheme.colorScheme.primary, numbered = true) }
            }
            if (ui.info != null && ui.info!!.cid.isEmpty() && ui.info!!.steps.isEmpty() && ui.info!!.prerequisites.isEmpty()) item { EmptyState("No install information returned.") }
        }
    }
}

@Composable
private fun InfoList(title: String, lines: List<String>, color: androidx.compose.ui.graphics.Color, numbered: Boolean) {
    val e = Eagle.colors
    Card(Modifier.fillMaxWidth(), shape = RoundedCornerShape(8.dp), colors = eagleCardColors(), border = BorderStroke(1.dp, e.border)) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(title, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold, color = color)
            lines.forEachIndexed { i, l ->
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(if (numbered) "${i + 1}." else "•", color = color, fontWeight = FontWeight.Bold)
                    Text(l, style = MaterialTheme.typography.bodyMedium)
                }
            }
        }
    }
}

// ───────────────────────── Settings: alert recipients and live-response consent ─────────────────────────

private val MIN_SEVERITIES = listOf(0 to "All severities", 1 to "Low & above", 2 to "Medium & above", 3 to "High & above", 4 to "Critical only")
private val EMAIL = Regex("^[^\\s@]+@[^\\s@]+\\.[^\\s@]+$")

/** Same rules as the console's form: valid e-mail, display name required and at most 120 characters. Returns an error or null. */
fun validateRecipient(email: String, name: String): String? = when {
    email.isBlank() -> "Email is required."
    !EMAIL.matches(email.trim()) -> "Enter a valid email address."
    name.isBlank() -> "Display name is required."
    name.trim().length > 120 -> "Display name can be at most 120 characters."
    else -> null
}

data class SettingsUi(
    val recipients: List<Recipient> = emptyList(), val tenant: String? = null, val consent: Boolean? = null,
    val loading: Boolean = true, val error: String? = null, val busy: Boolean = false, val actionError: String? = null, val notice: String? = null,
)

class SettingsViewModel(private val app: EagleEyeApp) : ViewModel() {
    private val _ui = MutableStateFlow(SettingsUi())
    val ui: StateFlow<SettingsUi> = _ui
    init { refresh() }

    private fun mark(busy: Boolean, error: String?, notice: String?) { _ui.value = _ui.value.copy(busy = busy, actionError = error, notice = notice) }
    fun clearNotice() { _ui.value = _ui.value.copy(notice = null) }
    fun clearError() { _ui.value = _ui.value.copy(actionError = null) }

    fun refresh() {
        viewModelScope.launch {
            _ui.value = _ui.value.copy(loading = true, error = null)
            try {
                val tenant = app.api.writer.tenantId() ?: throw WriteException(0, "Couldn't determine your tenant. Sign in again.")
                val recipients = ConsoleParser.recipients(app.api.settings.recipients(tenant).use { it.string() })
                val consent = runCatching { ConsoleParser.requireConsent(app.api.settings.liveResponse(tenant).use { it.string() }) }.getOrNull()
                _ui.value = _ui.value.copy(recipients = recipients, tenant = tenant, consent = consent, loading = false)
            } catch (e: CancellationException) { throw e }
            catch (e: Exception) { _ui.value = _ui.value.copy(loading = false, error = (e as? WriteException)?.message ?: errorMessage(e)) }
        }
    }

    fun save(existing: Recipient?, email: String, name: String, minSeverity: Int, onDone: () -> Unit) {
        val tenant = _ui.value.tenant ?: return
        viewModelScope.launch {
            val ok = writing(::mark, if (existing == null) "Recipient added" else "Recipient updated") {
                if (existing == null) app.api.writer.addRecipient(tenant, email, name, minSeverity)
                else app.api.writer.updateRecipient(existing.id, tenant, email, name, minSeverity, existing.groupIds)
            }
            if (ok) { refresh(); onDone() }
        }
    }

    fun delete(r: Recipient) { viewModelScope.launch { if (writing(::mark, "Recipient removed") { app.api.writer.deleteRecipient(r.id) }) refresh() } }

    fun setConsent(required: Boolean) {
        val tenant = _ui.value.tenant ?: return
        viewModelScope.launch {
            if (writing(::mark, if (required) "Consent is now required" else "Consent is no longer required") { app.api.writer.setLiveResponseConsent(tenant, required) })
                _ui.value = _ui.value.copy(consent = required)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(app: EagleEyeApp) {
    val vm: SettingsViewModel = viewModel(factory = viewModelFactory { initializer { SettingsViewModel(app) } })
    val ui by vm.ui.collectAsStateWithLifecycle()
    val ctx = LocalContext.current
    val e = Eagle.colors
    var dialog by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf<Recipient?>(null) }
    var deleting by remember { mutableStateOf<Recipient?>(null) }
    var consentAsk by remember { mutableStateOf<Boolean?>(null) }
    AutoRefresh(enabled = !dialog && deleting == null && consentAsk == null && !ui.busy) { vm.refresh() }
    val canWrite = app.can(Perm.NOTIFICATION_WRITE)
    val canDelete = app.can(Perm.NOTIFICATION_DELETE)
    val canSetting = app.can(Perm.SETTING_WRITE)
    LaunchedEffect(ui.notice) { ui.notice?.let { Toast.makeText(ctx, it, Toast.LENGTH_SHORT).show(); vm.clearNotice() } }
    if (dialog) RecipientDialog(editing, ui.busy, ui.actionError, { em, n, s -> vm.save(editing, em, n, s) { dialog = false; editing = null } }, { dialog = false; editing = null; vm.clearError() })
    deleting?.let { r -> ConfirmDialog("Remove recipient", "Stop sending alert e-mails to ${r.displayName.ifEmpty { r.email }}?", "Remove", { vm.delete(r); deleting = null }, { deleting = null }) }
    consentAsk?.let { want ->
        ConfirmDialog(if (want) "Require consent" else "Don't require consent",
            if (want) "Users must approve before an analyst starts a live-response session on their device." else "Analysts will be able to start live-response sessions without asking the user first.",
            "Confirm", { vm.setConsent(want); consentAsk = null }, { consentAsk = null })
    }

    PullToRefreshBox(isRefreshing = ui.loading, onRefresh = vm::refresh, modifier = Modifier.fillMaxSize()) {
        LazyColumn(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(12.dp), contentPadding = PaddingValues(16.dp)) {
            ui.error?.let { item { ErrorState(it, vm::refresh) } }
            if (ui.error == null) {
                item {
                    Card(Modifier.fillMaxWidth(), shape = RoundedCornerShape(8.dp), colors = eagleCardColors(), border = BorderStroke(1.dp, e.border)) {
                        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text("Live response consent", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                                Text("Ask the device user before an analyst opens a remote session.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            val c = ui.consent
                            if (c == null) Text("Unavailable", style = MonoSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            else Switch(c, { consentAsk = it }, enabled = canSetting && !ui.busy)
                        }
                    }
                }
                item {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text("ALERT E-MAIL RECIPIENTS", Modifier.weight(1f), style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                        if (canWrite) Button({ editing = null; dialog = true }, enabled = ui.tenant != null) { Icon(Icons.Filled.Add, null, Modifier.size(18.dp)); Text("  Add") }
                    }
                }
                if (ui.recipients.isEmpty() && !ui.loading) item { EmptyState("No recipients yet. Add someone to e-mail them new alerts.") }
                items(ui.recipients, key = { it.id }) { r ->
                    Card(Modifier.fillMaxWidth().interactive(), shape = RoundedCornerShape(8.dp), colors = eagleCardColors(), border = BorderStroke(1.dp, e.border)) {
                        Row(Modifier.padding(start = 14.dp, top = 10.dp, bottom = 10.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text(r.displayName.ifEmpty { r.email }, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(r.email, style = MonoSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                MonoPill((MIN_SEVERITIES.firstOrNull { it.first == r.minSeverity }?.second ?: "All severities").uppercase())
                            }
                            if (canWrite) IconButton({ editing = r; dialog = true }, enabled = !ui.busy) { Icon(Icons.Filled.Edit, "Edit recipient") }
                            if (canDelete) IconButton({ deleting = r }, enabled = !ui.busy) { Icon(Icons.Filled.Delete, "Remove recipient", tint = MaterialTheme.colorScheme.error) }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun RecipientDialog(initial: Recipient?, busy: Boolean, error: String?, onSave: (String, String, Int) -> Unit, onDismiss: () -> Unit) {
    var email by remember { mutableStateOf(initial?.email.orEmpty()) }
    var name by remember { mutableStateOf(initial?.displayName.orEmpty()) }
    var sev by remember { mutableIntStateOf(initial?.minSeverity ?: 0) }
    var local by remember { mutableStateOf<String?>(null) }
    AlertDialog(
        onDismissRequest = { if (!busy) onDismiss() },
        title = { Text(if (initial == null) "Add recipient" else "Edit recipient") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(email, { email = it; local = null }, label = { Text("Email") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(name, { name = it; local = null }, label = { Text("Display name") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                PickerField("Notify for", MIN_SEVERITIES.first { it.first == sev }.second, MIN_SEVERITIES.map { it.first.toString() to it.second }, { it?.toIntOrNull()?.let { v -> sev = v } }, Modifier.fillMaxWidth())
                (local ?: error)?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
            }
        },
        confirmButton = {
            TextButton({ local = validateRecipient(email, name); if (local == null) onSave(email.trim(), name.trim(), sev) }, enabled = !busy) {
                if (busy) CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp) else Text("Save")
            }
        },
        dismissButton = { TextButton(onDismiss, enabled = !busy) { Text("Cancel") } },
    )
}
