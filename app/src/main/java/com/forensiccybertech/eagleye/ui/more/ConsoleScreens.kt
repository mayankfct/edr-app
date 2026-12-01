package com.forensiccybertech.eagleye.ui.more

import com.forensiccybertech.eagleye.data.IoaParser
import com.forensiccybertech.eagleye.data.RuleGroup
import com.forensiccybertech.eagleye.ui.components.MultiPickerField
import com.forensiccybertech.eagleye.ui.components.AppTextField
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.clickable
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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

/** Min-severity levels exactly as the console offers them (value sent to the server, label, accent color). */
private data class SevOption(val value: Int, val label: String, val short: String, val color: Color)
private val SEV_OPTIONS = listOf(
    SevOption(0, "All Severities", "All", Color(0xFF818CF8)),
    SevOption(1, "Low & above", "Low+", Color(0xFF4ADE80)),
    SevOption(2, "Medium & above", "Medium+", Color(0xFFFBBF24)),
    SevOption(3, "High & above", "High+", Color(0xFFF97316)),
    SevOption(4, "Critical only", "Critical", Color(0xFFF43F5E)),
)
private val EMAIL = Regex("^[^\\s@]+@[^\\s@]+\\.[^\\s@]+$")

/** Per-field errors, same rules as the console's form: valid e-mail, display name required and at most 120 characters. */
data class RecipientErrors(val email: String? = null, val name: String? = null) { val any get() = email != null || name != null }

fun validateRecipientFields(email: String, name: String) = RecipientErrors(
    email = when { email.isBlank() -> "Email is required."; !EMAIL.matches(email.trim()) -> "Enter a valid email address."; else -> null },
    name = when { name.isBlank() -> "Display name is required."; name.trim().length > 120 -> "Display name can be at most 120 characters."; else -> null },
)

/** First error only (used where a single message is enough, and by tests). */
fun validateRecipient(email: String, name: String): String? = validateRecipientFields(email, name).let { it.email ?: it.name }

data class SettingsUi(
    val recipients: List<Recipient> = emptyList(), val tenant: String? = null, val consent: Boolean? = null, val groups: List<RuleGroup> = emptyList(),
    val loading: Boolean = true, val tenantError: String? = null, val recipientsError: String? = null, val consentError: String? = null,
    val busy: Boolean = false, val actionError: String? = null, val notice: String? = null, val lastAdded: String? = null,
)

class SettingsViewModel(private val app: EagleEyeApp) : ViewModel() {
    private val _ui = MutableStateFlow(SettingsUi())
    val ui: StateFlow<SettingsUi> = _ui
    private var job: kotlinx.coroutines.Job? = null
    init { refresh() }

    private fun mark(busy: Boolean, error: String?, notice: String?) { _ui.value = _ui.value.copy(busy = busy, actionError = error, notice = notice) }
    fun clearNotice() { _ui.value = _ui.value.copy(notice = null) }
    fun clearError() { _ui.value = _ui.value.copy(actionError = null) }
    fun resetAdded() { _ui.value = _ui.value.copy(lastAdded = null) }

    /** Each section loads and fails on its own, so one broken call never hides the rest of the page. */
    fun refresh() {
        job?.cancel()
        job = viewModelScope.launch {
            _ui.value = _ui.value.copy(loading = true)
            val tenant = app.api.writer.tenantId()
            if (tenant == null) {
                _ui.value = _ui.value.copy(loading = false, tenant = null,
                    tenantError = "Couldn't determine your tenant. Check your connection or sign in again.")
                return@launch
            }
            _ui.value = _ui.value.copy(tenant = tenant, tenantError = null)
            runCatching { IoaParser.groups(app.api.ioa.groups().use { it.string() }) }.getOrNull()?.let { _ui.value = _ui.value.copy(groups = it) }
            try {
                _ui.value = _ui.value.copy(recipients = ConsoleParser.recipients(app.api.settings.recipients(tenant).use { it.string() }), recipientsError = null)
            } catch (e: CancellationException) { throw e }
            catch (e: Exception) { _ui.value = _ui.value.copy(recipientsError = errorMessage(e)) }
            try {
                _ui.value = _ui.value.copy(consent = ConsoleParser.requireConsent(app.api.settings.liveResponse(tenant).use { it.string() }), consentError = null)
            } catch (e: CancellationException) { throw e }
            catch (e: Exception) { _ui.value = _ui.value.copy(consentError = errorMessage(e)) }
            _ui.value = _ui.value.copy(loading = false)
        }
    }

    fun add(email: String, name: String, minSeverity: Int) {
        val tenant = _ui.value.tenant ?: return
        viewModelScope.launch {
            if (writing(::mark, "Recipient added") { app.api.writer.addRecipient(tenant, email, name, minSeverity) }) {
                _ui.value = _ui.value.copy(lastAdded = email); refresh()
            }
        }
    }

    fun update(existing: Recipient, email: String, name: String, minSeverity: Int, groupIds: List<String>, onDone: () -> Unit) {
        val tenant = _ui.value.tenant ?: return
        viewModelScope.launch {
            if (writing(::mark, "Recipient updated") { app.api.writer.updateRecipient(existing.id, tenant, email, name, minSeverity, groupIds) }) { refresh(); onDone() }
        }
    }

    fun delete(r: Recipient) { viewModelScope.launch { if (writing(::mark, "Recipient removed") { app.api.writer.deleteRecipient(r.id) }) refresh() } }

    fun setConsent(required: Boolean) {
        val tenant = _ui.value.tenant ?: return
        viewModelScope.launch {
            if (writing(::mark, if (required) "User consent is now required" else "User consent is no longer required") { app.api.writer.setLiveResponseConsent(tenant, required) })
                _ui.value = _ui.value.copy(consent = required)
        }
    }
}

/** Selectable severity pills (colored like the console). */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
private fun SeverityPills(selected: Int, onSelect: (Int) -> Unit, enabled: Boolean) {
    androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        SEV_OPTIONS.forEach { o ->
            val on = o.value == selected
            Text(
                (if (on) "✓ " else "") + o.label, color = if (on) o.color else MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.labelLarge, fontWeight = if (on) FontWeight.Bold else FontWeight.Normal,
                modifier = Modifier.clip(RoundedCornerShape(50)).background(if (on) o.color.copy(alpha = 0.15f) else Color.Transparent)
                    .border(1.dp, if (on) o.color.copy(alpha = 0.5f) else Eagle.colors.border, RoundedCornerShape(50))
                    .clickable(enabled = enabled) { onSelect(o.value) }.padding(horizontal = 12.dp, vertical = 6.dp),
            )
        }
    }
}

@Composable
private fun SectionHeader(title: String, subtitle: String? = null) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(title, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
        subtitle?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(app: EagleEyeApp) {
    val vm: SettingsViewModel = viewModel(factory = viewModelFactory { initializer { SettingsViewModel(app) } })
    val ui by vm.ui.collectAsStateWithLifecycle()
    val ctx = LocalContext.current
    val e = Eagle.colors
    var editing by remember { mutableStateOf<Recipient?>(null) }
    var deleting by remember { mutableStateOf<Recipient?>(null) }
    var consentAsk by remember { mutableStateOf<Boolean?>(null) }
    // add form state lives here so a refresh never wipes what the user is typing
    var newEmail by rememberSaveable { mutableStateOf("") }
    var newName by rememberSaveable { mutableStateOf("") }
    var newSev by rememberSaveable { mutableIntStateOf(0) }
    var addErrors by remember { mutableStateOf(RecipientErrors()) }
    val typing = newEmail.isNotEmpty() || newName.isNotEmpty()
    AutoRefresh(enabled = editing == null && deleting == null && consentAsk == null && !ui.busy && !typing) { vm.refresh() }
    val canWrite = app.can(Perm.NOTIFICATION_WRITE)
    val canDelete = app.can(Perm.NOTIFICATION_DELETE)
    val canSetting = app.can(Perm.SETTING_WRITE)
    LaunchedEffect(ui.notice) { ui.notice?.let { Toast.makeText(ctx, it, Toast.LENGTH_SHORT).show(); vm.clearNotice() } }
    LaunchedEffect(ui.lastAdded) { if (ui.lastAdded != null) { newEmail = ""; newName = ""; newSev = 0; addErrors = RecipientErrors() } }

    editing?.let { r ->
        RecipientEditDialog(r, ui.groups, ui.busy, ui.actionError,
            { em, n, s, g -> vm.update(r, em, n, s, g) { editing = null } }, { editing = null; vm.clearError() })
    }
    deleting?.let { r -> ConfirmDialog("Remove recipient", "Stop sending alert e-mails to ${r.displayName.ifEmpty { r.email }}? This cannot be undone.", "Remove", { vm.delete(r); deleting = null }, { deleting = null }) }
    consentAsk?.let { want ->
        ConfirmDialog(if (want) "Require consent" else "Don't require consent",
            if (want) "Users must approve before an analyst starts a live-response session on their device." else "Analysts will be able to start live-response sessions without asking the user first.",
            "Confirm", { vm.setConsent(want); consentAsk = null }, { consentAsk = null })
    }

    PullToRefreshBox(isRefreshing = ui.loading, onRefresh = vm::refresh, modifier = Modifier.fillMaxSize()) {
        LazyColumn(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(12.dp), contentPadding = PaddingValues(16.dp)) {
            ui.tenantError?.let { item { ErrorState(it, vm::refresh) } }

            item { SectionHeader("REAL-TIME RESPONSE") }
            item {
                Card(Modifier.fillMaxWidth(), shape = RoundedCornerShape(8.dp), colors = eagleCardColors(), border = BorderStroke(1.dp, e.border)) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text("Require user consent", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                                Text("When on, the endpoint user must approve before a Live Response terminal session starts.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            val c = ui.consent
                            when {
                                c == null && ui.loading -> CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                                c == null -> Text("—", style = MonoSmall)
                                canSetting -> Switch(c, { consentAsk = it }, enabled = !ui.busy)
                                else -> Text(if (c) "On" else "Off", fontWeight = FontWeight.Bold)   // read-only for users without setting-write
                            }
                        }
                        ui.consentError?.let { Text("Couldn't load this setting: $it", color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall); TextButton(vm::refresh) { Text("Try again") } }
                        if (!canSetting && ui.consent != null) Text("Only administrators can change this.", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }

            item { SectionHeader("ALERT EMAIL RECIPIENTS", "People who receive alert e-mails. Pick the lowest severity each person should hear about.") }
            if (canWrite && ui.tenantError == null) item {
                Card(Modifier.fillMaxWidth(), shape = RoundedCornerShape(8.dp), colors = eagleCardColors(), border = BorderStroke(1.dp, e.border)) {
                    val added = ui.lastAdded
                    if (added != null) Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Icon(Icons.Filled.CheckCircle, null, tint = e.low.fg, modifier = Modifier.size(32.dp))
                        Column(Modifier.weight(1f)) {
                            Text("Recipient added", fontWeight = FontWeight.Bold)
                            Text("$added will now receive alert digests.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        TextButton(vm::resetAdded) { Text("Add another") }
                    } else Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        AppTextField(newEmail, { newEmail = it; addErrors = addErrors.copy(email = null); vm.clearError() }, "Recipient email *", Modifier.fillMaxWidth(), placeholder = "soc@acme.com",
                            error = addErrors.email, keyboardType = KeyboardType.Email, capitalization = KeyboardCapitalization.None, enabled = !ui.busy)
                        AppTextField(newName, { newName = it; addErrors = addErrors.copy(name = null) }, "Display name *", Modifier.fillMaxWidth(), placeholder = "SOC Team",
                            error = addErrors.name, capitalization = KeyboardCapitalization.Words, imeAction = ImeAction.Done, maxLength = 120, enabled = !ui.busy,
                            onImeAction = { })
                        Text("Minimum severity", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
                        SeverityPills(newSev, { newSev = it }, !ui.busy)
                        ui.actionError?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
                        Button({
                            addErrors = validateRecipientFields(newEmail, newName)
                            if (!addErrors.any) vm.add(newEmail.trim(), newName.trim(), newSev)
                        }, enabled = !ui.busy && ui.tenant != null, modifier = Modifier.fillMaxWidth()) {
                            if (ui.busy) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp, color = MaterialTheme.colorScheme.onPrimary)
                            else { Icon(Icons.Filled.Add, null, Modifier.size(18.dp)); Text("  Add Recipient") }
                        }
                    }
                }
            }

            ui.recipientsError?.let { item { ErrorState(it, vm::refresh) } }
            if (ui.recipientsError == null && ui.tenantError == null) {
                item { Text("${ui.recipients.size} recipient${if (ui.recipients.size == 1) "" else "s"}", style = MonoSmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                if (ui.recipients.isEmpty() && !ui.loading) item { EmptyState("No recipients yet. Add one using the form above.") }
                items(ui.recipients, key = { it.id }) { r ->
                    val sev = SEV_OPTIONS.firstOrNull { it.value == r.minSeverity }
                    Card(Modifier.fillMaxWidth().interactive(), shape = RoundedCornerShape(8.dp), colors = eagleCardColors(), border = BorderStroke(1.dp, e.border)) {
                        Row(Modifier.padding(start = 14.dp, top = 10.dp, bottom = 10.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text(r.displayName.ifEmpty { r.email }, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(r.email, style = MonoSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                                    TagChip(sev?.label ?: "Unknown", sev?.color ?: e.info.fg)
                                    TagChip(if (r.active) "Active" else "Inactive", if (r.active) e.low.fg else e.info.fg)
                                    r.groupIds.mapNotNull { id -> ui.groups.firstOrNull { it.id == id }?.name }.forEach { MonoPill(it, MaterialTheme.colorScheme.secondary) }
                                }
                                if (r.createdAt.isNotEmpty()) Text("Added ${r.createdAt.take(10)}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            if (canWrite) IconButton({ editing = r }, enabled = !ui.busy) { Icon(Icons.Filled.Edit, "Edit recipient") }
                            if (canDelete) IconButton({ deleting = r }, enabled = !ui.busy) { Icon(Icons.Filled.Delete, "Remove recipient", tint = MaterialTheme.colorScheme.error) }
                        }
                    }
                }
            }
        }
    }
}

/** Edit sheet: e-mail, display name, minimum severity and the rule groups this person is notified about (none = all groups). */
@Composable
private fun RecipientEditDialog(
    initial: Recipient, groups: List<RuleGroup>, busy: Boolean, error: String?,
    onSave: (String, String, Int, List<String>) -> Unit, onDismiss: () -> Unit,
) {
    var email by remember { mutableStateOf(initial.email) }
    var name by remember { mutableStateOf(initial.displayName) }
    var sev by remember { mutableIntStateOf(initial.minSeverity) }
    var groupIds by remember { mutableStateOf(initial.groupIds.toSet()) }
    var errors by remember { mutableStateOf(RecipientErrors()) }
    AlertDialog(
        onDismissRequest = { if (!busy) onDismiss() },
        title = { Text("Edit Recipient") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                AppTextField(email, { email = it; errors = errors.copy(email = null) }, "Recipient email *", Modifier.fillMaxWidth(), error = errors.email,
                    keyboardType = KeyboardType.Email, capitalization = KeyboardCapitalization.None, enabled = !busy)
                AppTextField(name, { name = it; errors = errors.copy(name = null) }, "Display name *", Modifier.fillMaxWidth(), error = errors.name,
                    capitalization = KeyboardCapitalization.Words, imeAction = ImeAction.Done, maxLength = 120, enabled = !busy)
                Text("Minimum severity", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
                SeverityPills(sev, { sev = it }, !busy)
                MultiPickerField("Rule groups", if (groupIds.isEmpty()) "All groups" else groups.filter { it.id in groupIds }.joinToString { it.name }.ifEmpty { "${groupIds.size} selected" },
                    groups.map { it.id to it.name }, groupIds, { groupIds = it }, Modifier.fillMaxWidth(), emptyText = "No rule groups yet.")
                Text("None selected means this person is notified for all groups.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                error?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
            }
        },
        confirmButton = {
            TextButton({
                errors = validateRecipientFields(email, name)
                if (!errors.any) onSave(email.trim(), name.trim(), sev, groupIds.toList())
            }, enabled = !busy) { if (busy) CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp) else Text("Save Changes") }
        },
        dismissButton = { TextButton(onDismiss, enabled = !busy) { Text("Cancel") } },
    )
}
