package com.forensiccybertech.eagleye.ui.more

import com.forensiccybertech.eagleye.ui.components.AutoRefresh
import com.forensiccybertech.eagleye.data.EventType
import kotlinx.coroutines.Job
import com.forensiccybertech.eagleye.ui.components.EmptyState
import com.forensiccybertech.eagleye.ui.components.ErrorState
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Usb
import androidx.activity.compose.BackHandler
import androidx.compose.animation.animateContentSize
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
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.FolderCopy
import androidx.compose.material.icons.filled.Inventory2
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.Rule
import androidx.compose.material.icons.filled.Block
import androidx.compose.material3.Button
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Edit
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.platform.LocalContext
import android.widget.Toast
import com.forensiccybertech.eagleye.network.RuleInput
import com.forensiccybertech.eagleye.network.WriteException
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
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
import com.forensiccybertech.eagleye.data.ActionLog
import com.forensiccybertech.eagleye.data.IoaParser
import com.forensiccybertech.eagleye.data.IoaRule
import com.forensiccybertech.eagleye.data.RuleGroup
import com.forensiccybertech.eagleye.ui.components.DropdownChip
import com.forensiccybertech.eagleye.ui.components.KpiCard
import com.forensiccybertech.eagleye.ui.components.LabeledBlock
import com.forensiccybertech.eagleye.ui.components.MonoPill
import com.forensiccybertech.eagleye.ui.components.SeverityChip
import com.forensiccybertech.eagleye.ui.components.SeverityOrder
import com.forensiccybertech.eagleye.ui.components.SuggestField
import com.forensiccybertech.eagleye.ui.components.TagChip
import com.forensiccybertech.eagleye.ui.components.eagleCardColors
import com.forensiccybertech.eagleye.ui.components.fmt
import com.forensiccybertech.eagleye.ui.components.interactive
import com.forensiccybertech.eagleye.ui.theme.Eagle
import com.forensiccybertech.eagleye.ui.theme.MonoSmall
import com.forensiccybertech.eagleye.util.errorMessage
import com.forensiccybertech.eagleye.util.ago
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

private const val PAGE = 25

/** Mirrors the console's sidebar: Custom IOA (Rules, Rule Groups) and Endpoint Security (action logs). Rules and groups are editable; action logs are view-only. */
private enum class Route(val title: String, val hint: String, val icon: ImageVector, val actionType: String? = null,
    val section: String = if (actionType != null) "ENDPOINT SECURITY" else "CUSTOM IOA") {
    Rules("Custom Rules", "Custom IOA detection rules", Icons.Filled.Rule),
    Groups("Rule Groups", "Custom IOA groups and assigned devices", Icons.Filled.FolderCopy),
    Quarantine("Quarantine Files", "Files quarantined by prevention", Icons.Filled.Inventory2, "quarantine_file"),
    Suspend("Suspend Process", "Processes suspended automatically", Icons.Filled.Pause, "suspend_process"),
    Kill("Kill Process", "Processes terminated automatically", Icons.Filled.Block, "kill_process"),
    Registry("Registry Deletions", "Registry values removed by prevention", Icons.Filled.Key, "delete_registry_value"),
    Removable("Removable Device", "USB and device-control events", Icons.Filled.Usb, section = "ENDPOINT SECURITY"),
    Settings("Settings", "Alert recipients and live-response consent", Icons.Filled.Settings, section = "SETTINGS"),
    Install("Install Agent", "Customer ID and install steps", Icons.Filled.Download, section = "SETTINGS"),
}

@Composable
fun MoreTab(app: EagleEyeApp, onTitle: (String?) -> Unit) {
    var route by rememberSaveable { mutableStateOf<String?>(null) }
    val r = route?.let { n -> Route.entries.firstOrNull { it.name == n } }
    BackHandler(enabled = r != null) { route = null }
    androidx.compose.runtime.LaunchedEffect(r) { onTitle(r?.title) }
    when {
        r == null -> Menu { route = it.name }
        r == Route.Rules -> RulesScreen(app)
        r == Route.Groups -> GroupsScreen(app)
        r == Route.Removable -> RemovableDevicesScreen(app)
        r == Route.Settings -> SettingsScreen(app)
        r == Route.Install -> InstallScreen(app)
        else -> ActionsScreen(app, r.actionType!!, r.title)
    }
}

@Composable
private fun Menu(onPick: (Route) -> Unit) {
    val e = Eagle.colors
    LazyColumn(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(10.dp), contentPadding = PaddingValues(16.dp)) {
        Route.entries.groupBy { it.section }.forEach { (section, routes) ->
            item { Section(section) }
            items(routes) { MenuRow(it) { onPick(it) } }
        }
        item { Text("Changes you make here (rules, groups, recipients, device actions) are applied immediately and always ask for confirmation first.",
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 8.dp)) }
    }
}

@Composable
private fun Section(t: String) = Text(t, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(top = 6.dp))

@Composable
private fun MenuRow(r: Route, onClick: () -> Unit) {
    val e = Eagle.colors
    Card(Modifier.fillMaxWidth().interactive(onClick), shape = RoundedCornerShape(8.dp), colors = eagleCardColors(), border = BorderStroke(1.dp, e.border)) {
        Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            Icon(r.icon, null, tint = e.glow, modifier = Modifier.size(26.dp))
            Column(Modifier.weight(1f)) {
                Text(r.title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                Text(r.hint, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun LoadMore(visible: Boolean, loading: Boolean, onClick: () -> Unit) {
    if (loading) Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) { CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp) }
    else if (visible) TextButton(onClick, Modifier.fillMaxWidth()) { Text("Load more") }
}

// ───────────────────────── Custom rules ─────────────────────────

data class RulesUi(
    val rules: List<IoaRule> = emptyList(), val total: Int = 0, val loading: Boolean = true, val loadingMore: Boolean = false, val error: String? = null,
    val status: String? = null, val eventType: String? = null, val groupId: String? = null,
    val eventTypes: List<EventType> = emptyList(), val groups: List<RuleGroup> = emptyList(), val details: Map<String, IoaRule> = emptyMap(),
    val busy: Boolean = false, val actionError: String? = null, val notice: String? = null,
)

/** Runs one write call; on success shows [done] and reloads, on failure keeps the dialog open with the server's message. */
internal suspend fun <T> writing(set: (busy: Boolean, error: String?, notice: String?) -> Unit, done: String, block: suspend () -> T): Boolean {
    set(true, null, null)
    return try { block(); set(false, null, done); true }
    catch (e: CancellationException) { throw e }
    catch (e: Exception) { set(false, (e as? WriteException)?.message ?: "Couldn't reach the server. Check your connection.", null); false }
}

class RulesViewModel(private val app: EagleEyeApp) : ViewModel() {
    private val _ui = MutableStateFlow(RulesUi())
    val ui: StateFlow<RulesUi> = _ui
    private var job: Job? = null

    init { refresh() }

    fun setStatus(v: String?) { _ui.value = _ui.value.copy(status = v); refresh() }
    fun setEventType(v: String?) { _ui.value = _ui.value.copy(eventType = v); refresh() }
    fun setGroup(v: String?) { _ui.value = _ui.value.copy(groupId = v); refresh() }

    /** Reloads the list, the event-type and group dropdowns, and the details of any rule whose card is open, so nothing stays stale. */
    fun refresh() { load(true); reloadLookups() }
    fun loadMore() { val s = _ui.value; if (!s.loading && !s.loadingMore && s.rules.size < s.total) load(false) }

    private fun reloadLookups() {
        viewModelScope.launch {
            runCatching { IoaParser.eventTypes(app.api.ioa.eventTypes().use { it.string() }) }.getOrNull()?.let { _ui.value = _ui.value.copy(eventTypes = it) }
            runCatching { IoaParser.groups(app.api.ioa.groups().use { it.string() }) }.getOrNull()?.let { _ui.value = _ui.value.copy(groups = it) }
        }
    }

    private fun load(reset: Boolean) {
        job?.cancel()
        job = viewModelScope.launch {
            val f = _ui.value
            _ui.value = f.copy(loading = reset, loadingMore = !reset, error = null)
            try {
                val p = IoaParser.rules(app.api.ioa.rules(PAGE, if (reset) 0 else f.rules.size, f.status, f.eventType, f.groupId).use { it.string() })
                val cur = _ui.value
                _ui.value = cur.copy(rules = (if (reset) p.rules else cur.rules + p.rules).distinctBy { it.id }, total = p.total, loading = false, loadingMore = false)
                if (reset) cur.details.keys.forEach { id -> if (p.rules.any { it.id == id }) reloadDetail(id) }
            } catch (e: CancellationException) { throw e } catch (e: Exception) {
                _ui.value = _ui.value.copy(error = errorMessage(e), loading = false, loadingMore = false)
            }
        }
    }

    private fun mark(busy: Boolean, error: String?, notice: String?) { _ui.value = _ui.value.copy(busy = busy, actionError = error, notice = notice) }
    fun clearNotice() { _ui.value = _ui.value.copy(notice = null) }
    fun clearError() { _ui.value = _ui.value.copy(actionError = null) }
    suspend fun fields(eventType: String) = IoaParser.fields(app.api.ioa.fields(eventType).use { it.string() })
    suspend fun validateRegex(regex: String) = app.api.writer.validateRegex(regex)

    /** After any change: reload the list and dropdowns, and re-fetch the changed rule so an open card never shows stale data. */
    private fun afterWrite(id: String?) {
        refresh()
        if (id != null) reloadDetail(id)
    }

    /** Create ([id] = null) or update a rule. [onDone] runs only on success so the editor can close. */
    fun save(id: String?, input: RuleInput, onDone: () -> Unit) {
        viewModelScope.launch {
            val ok = writing(::mark, if (id == null) "Rule created" else "Rule updated") {
                if (id == null) app.api.writer.createRule(input) else app.api.writer.updateRule(id, input)
            }
            if (ok) { afterWrite(id); onDone() }
        }
    }

    /** "Create a new group" from inside the rule form: creates it, refreshes the group dropdown and hands back the new group's id. */
    fun createGroup(name: String, onCreated: (String?) -> Unit) {
        viewModelScope.launch {
            var id: String? = null
            val ok = writing(::mark, "Group created") {
                app.api.writer.createGroup(name, "")
                val groups = IoaParser.groups(app.api.ioa.groups().use { it.string() })
                _ui.value = _ui.value.copy(groups = groups)
                id = groups.lastOrNull { it.name == name }?.id
            }
            onCreated(if (ok) id else null)
        }
    }

    fun usbBlock(whitelist: List<String>?, blocklist: List<String>?, dsc: Boolean, onDone: () -> Unit) {
        viewModelScope.launch { if (writing(::mark, "USB block rule applied") { app.api.writer.usbBlock(whitelist, blocklist, dsc) }) { refresh(); onDone() } }
    }

    /** DSC switch on the USB Block Rule: block the storage partition only (on) or the whole device (off). */
    fun setDsc(r: IoaRule, on: Boolean) {
        viewModelScope.launch {
            if (writing(::mark, if (on) "DSC mode on" else "DSC mode off") { app.api.writer.setAutoAction(r.id, if (on) "block_storage_only" else "block_device") }) afterWrite(r.id)
        }
    }

    fun delete(r: IoaRule) {
        viewModelScope.launch {
            if (writing(::mark, "Rule deleted") { app.api.writer.deleteRule(r.id) }) {
                _ui.value = _ui.value.copy(details = _ui.value.details - r.id)
                refresh()
            }
        }
    }

    private fun reloadDetail(id: String) {
        viewModelScope.launch {
            val d = try { IoaParser.ruleDetail(app.api.ioa.rule(id).use { it.string() }) } catch (e: CancellationException) { throw e } catch (e: Exception) { null }
            if (d != null) _ui.value = _ui.value.copy(details = _ui.value.details + (id to d))
        }
    }

    /** Conditions and MITRE mapping come from the single-rule endpoint, fetched when a card is opened. Cached copies are kept fresh by [afterWrite] and [refresh]. */
    fun loadDetail(id: String, onFail: () -> Unit = {}) {
        if (_ui.value.details.containsKey(id)) return
        viewModelScope.launch {
            val d = try { IoaParser.ruleDetail(app.api.ioa.rule(id).use { it.string() }) }
            catch (e: CancellationException) { throw e } catch (e: Exception) { null }
            if (d != null) _ui.value = _ui.value.copy(details = _ui.value.details + (id to d))
            else { _ui.value = _ui.value.copy(notice = "Couldn't load rule details. Try again."); onFail() }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun RulesScreen(app: EagleEyeApp) {
    val vm: RulesViewModel = viewModel(factory = viewModelFactory { initializer { RulesViewModel(app) } })
    val ui by vm.ui.collectAsStateWithLifecycle()
    val e = Eagle.colors
    val ctx = LocalContext.current
    var creating by remember { mutableStateOf(false) }
    var editId by remember { mutableStateOf<String?>(null) }
    var deleting by remember { mutableStateOf<IoaRule?>(null) }
    var dscAsk by remember { mutableStateOf<IoaRule?>(null) }
    var usb by remember { mutableStateOf(false) }
    // Keep the list current like the console does, but never underneath an open form or dialog.
    AutoRefresh(enabled = !creating && editId == null && !usb && deleting == null && dscAsk == null && !ui.busy && ui.rules.size <= PAGE) { vm.refresh() }
    LaunchedEffect(ui.notice) { ui.notice?.let { Toast.makeText(ctx, it, Toast.LENGTH_SHORT).show(); vm.clearNotice() } }
    if (usb) UsbBlockDialog(ui.busy, ui.actionError, { w, b, dsc -> vm.usbBlock(w, b, dsc) { usb = false } }, { usb = false; vm.clearError() })
    LaunchedEffect(editId) { editId?.let { id -> vm.loadDetail(id) { editId = null } } }
    val editing = editId?.let { ui.details[it] }
    if (creating || editing != null) {
        RuleEditorDialog(
            initial = editing, eventTypes = ui.eventTypes, groups = ui.groups, loadFields = vm::fields, validateRegex = vm::validateRegex,
            onCreateGroup = vm::createGroup, busy = ui.busy, error = ui.actionError,
            onSave = { input -> vm.save(editing?.id, input) { creating = false; editId = null } },
            onDismiss = { creating = false; editId = null; vm.clearError() },
        )
    }
    deleting?.let { r ->
        ConfirmDialog("Delete rule", "Delete \"${r.title}\"? This cannot be undone.", "Delete", { vm.delete(r); deleting = null }, { deleting = null })
    }
    dscAsk?.let { r ->
        val turnOn = r.autoAction != "block_storage_only"
        ConfirmDialog(if (turnOn) "Enable Digital Signature" else "Disable Digital Signature",
            if (turnOn) "Turn on DSC mode for \"${r.title}\"? The rule will block only the storage partition; the SmartCard interface stays active."
            else "Turn off DSC mode for \"${r.title}\"? The rule will block the entire USB device, not just storage.",
            "OK", { vm.setDsc(r, turnOn); dscAsk = null }, { dscAsk = null })
    }
    PullToRefreshBox(isRefreshing = ui.loading, onRefresh = vm::refresh, modifier = Modifier.fillMaxSize()) {
        LazyColumn(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(12.dp), contentPadding = PaddingValues(16.dp)) {
            item {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (app.can(Perm.CUSTOM_RULE_WRITE)) {
                        Button({ creating = true }, Modifier.weight(1f)) { Icon(Icons.Filled.Add, null, Modifier.size(18.dp)); Text("  Add Rule") }
                        OutlinedButton({ usb = true }, Modifier.weight(1f)) { Text("Block USB") }
                    }
                }
            }
            item {
                val active = ui.rules.count { it.status == "active" }
                KpiCard("Custom IOA rules", fmt(ui.total), MaterialTheme.colorScheme.primary, Modifier.fillMaxWidth(),
                    footnote = if (ui.rules.isNotEmpty()) "${fmt(active)} active of ${fmt(ui.rules.size)} loaded" else null)
            }
            item {
                Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    DropdownChip("Status", ui.status?.replaceFirstChar { it.uppercase() } ?: "All",
                        listOf<Pair<String?, String>>(null to "All status", "active" to "Active", "disable" to "Disabled"), vm::setStatus, active = ui.status != null)
                    DropdownChip("Event", ui.eventTypes.firstOrNull { it.key == ui.eventType }?.label ?: ui.eventType ?: "All",
                        listOf<Pair<String?, String>>(null to "All event types") + ui.eventTypes.map { it.key to it.label }, vm::setEventType, active = ui.eventType != null)
                    DropdownChip("Group", ui.groups.firstOrNull { it.id == ui.groupId }?.name ?: "All",
                        listOf<Pair<String?, String>>(null to "All groups") + ui.groups.map { it.id to it.name }, vm::setGroup, active = ui.groupId != null)
                }
            }
            ui.error?.let { item { ErrorState(it, vm::refresh) } }
            if (!creating && editId == null) ui.actionError?.let { item { Text(it, color = MaterialTheme.colorScheme.error) } }
            if (ui.rules.isEmpty() && !ui.loading && ui.error == null) item { EmptyState("No custom rules match the current filters.") }
            items(ui.rules, key = { it.id }) { r ->
                RuleCard(r, ui.details[r.id], ui.busy, app.can(Perm.CUSTOM_RULE_UPDATE), app.can(Perm.CUSTOM_RULE_DELETE), onExpand = { id -> vm.loadDetail(id) },
                    onEdit = { editId = r.id }, onDelete = { deleting = r }, onDsc = { dscAsk = r })
            }
            item { LoadMore(ui.rules.size < ui.total, ui.loadingMore, vm::loadMore) }
        }
    }
}

@Composable
private fun RuleCard(
    r: IoaRule, detail: IoaRule?, busy: Boolean, canEdit: Boolean, canDelete: Boolean, onExpand: (String) -> Unit,
    onEdit: () -> Unit, onDelete: () -> Unit, onDsc: () -> Unit,
) {
    val e = Eagle.colors
    var open by rememberSaveable(r.id) { mutableStateOf(false) }
    val active = r.status == "active"
    val isUsbBlock = r.title == "USB Block Rule" && r.autoAction in listOf("block_storage_only", "block_device")
    // A card that was open when the screen was recreated has no cached detail yet: fetch it instead of waiting forever.
    LaunchedEffect(open, detail == null) { if (open && detail == null) onExpand(r.id) }
    Card(
        Modifier.fillMaxWidth().interactive({ open = !open }).animateContentSize(),
        shape = RoundedCornerShape(8.dp), colors = eagleCardColors(), border = BorderStroke(1.dp, e.border),
    ) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (r.severity.isNotEmpty()) SeverityChip(r.severity, short = true)
                TagChip(if (active) "Active" else "Disabled", if (active) e.low.fg else e.info.fg)
                Text("", Modifier.weight(1f))
                Text(if (open) "▲" else "▼", color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Text(r.title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, maxLines = if (open) 5 else 2, overflow = TextOverflow.Ellipsis)
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.horizontalScroll(rememberScrollState())) {
                if (r.eventType.isNotEmpty()) MonoPill(r.eventType)
                if (r.autoAction.isNotEmpty()) MonoPill(r.autoAction, e.warning)
                r.groups.forEach { MonoPill(it, MaterialTheme.colorScheme.secondary) }
            }
            if (isUsbBlock && canEdit) Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text("DSC mode (block storage only)", Modifier.weight(1f), style = MaterialTheme.typography.bodySmall)
                androidx.compose.material3.Switch(r.autoAction == "block_storage_only", { onDsc() }, enabled = !busy)
            }
            if (open) {
                val d = detail
                if (d == null) Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    CircularProgressIndicator(Modifier.size(14.dp), strokeWidth = 2.dp); Text("Loading details…", style = MaterialTheme.typography.bodySmall)
                }
                else {
                    if (d.description.isNotEmpty()) Text(d.description, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    LabeledBlock("Tactic", d.tactic)
                    LabeledBlock("Technique", d.technique)
                    if (d.conditions.isNotEmpty()) LabeledBlock("Detection conditions", d.conditions.joinToString("\n"))
                    if (d.exclusions.isNotEmpty()) LabeledBlock("Exclusions", d.exclusions.joinToString("\n"))
                    LabeledBlock("Rule ID", r.id)
                    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        if (canEdit) OutlinedButton(onEdit, enabled = !busy) { Icon(Icons.Filled.Edit, null, Modifier.size(16.dp)); Text("  Edit") }
                        if (canDelete) TextButton(onDelete, enabled = !busy) { Text("Delete", color = MaterialTheme.colorScheme.error) }
                    }
                }
            }
        }
    }
}

// ───────────────────────── Rule groups ─────────────────────────

data class GroupsUi(
    val groups: List<RuleGroup> = emptyList(), val loading: Boolean = true, val error: String? = null,
    val busy: Boolean = false, val actionError: String? = null, val notice: String? = null,
)

class GroupsViewModel(private val app: EagleEyeApp) : ViewModel() {
    private val _ui = MutableStateFlow(GroupsUi())
    val ui: StateFlow<GroupsUi> = _ui
    private var job: Job? = null
    init { refresh() }
    fun refresh() {
        job?.cancel()
        job = viewModelScope.launch {
            _ui.value = _ui.value.copy(loading = true, error = null)
            try { _ui.value = _ui.value.copy(groups = IoaParser.groups(app.api.ioa.groups().use { it.string() }), loading = false) }
            catch (e: CancellationException) { throw e }
            catch (e: Exception) { _ui.value = _ui.value.copy(loading = false, error = errorMessage(e)) }
        }
    }

    private fun mark(busy: Boolean, error: String?, notice: String?) { _ui.value = _ui.value.copy(busy = busy, actionError = error, notice = notice) }
    fun clearNotice() { _ui.value = _ui.value.copy(notice = null) }
    fun clearError() { _ui.value = _ui.value.copy(actionError = null) }

    fun save(id: String?, name: String, desc: String, onDone: () -> Unit) {
        viewModelScope.launch {
            val ok = writing(::mark, if (id == null) "Group created" else "Group updated") {
                if (id == null) app.api.writer.createGroup(name, desc) else app.api.writer.updateGroup(id, name, desc)
            }
            if (ok) { refresh(); onDone() }
        }
    }

    fun delete(g: RuleGroup) {
        viewModelScope.launch { if (writing(::mark, "Group deleted") { app.api.writer.deleteGroup(g.id) }) refresh() }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun GroupsScreen(app: EagleEyeApp) {
    val vm: GroupsViewModel = viewModel(factory = viewModelFactory { initializer { GroupsViewModel(app) } })
    val ui by vm.ui.collectAsStateWithLifecycle()
    val e = Eagle.colors
    val ctx = LocalContext.current
    var dialog by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf<RuleGroup?>(null) }
    var deleting by remember { mutableStateOf<RuleGroup?>(null) }
    var assigning by remember { mutableStateOf<RuleGroup?>(null) }
    AutoRefresh(enabled = !dialog && deleting == null && assigning == null && !ui.busy) { vm.refresh() }
    LaunchedEffect(ui.notice) { ui.notice?.let { Toast.makeText(ctx, it, Toast.LENGTH_SHORT).show(); vm.clearNotice() } }
    assigning?.let { g -> AssignDevicesDialog(app, g, onChanged = vm::refresh, onDismiss = { assigning = null }) }
    if (dialog) GroupDialog(editing, ui.busy, ui.actionError, { n, d -> vm.save(editing?.id, n, d) { dialog = false; editing = null } }, { dialog = false; editing = null; vm.clearError() })
    deleting?.let { g ->
        ConfirmDialog("Delete group", "Delete \"${g.name}\"? Rules and devices assigned to it lose this group. This cannot be undone.", "Delete",
            { vm.delete(g); deleting = null }, { deleting = null })
    }
    PullToRefreshBox(isRefreshing = ui.loading, onRefresh = vm::refresh, modifier = Modifier.fillMaxSize()) {
        LazyColumn(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(12.dp), contentPadding = PaddingValues(16.dp)) {
            if (app.can(Perm.CUSTOM_RULE_WRITE)) item { Button({ editing = null; dialog = true }, Modifier.fillMaxWidth()) { Icon(Icons.Filled.Add, null, Modifier.size(18.dp)); Text("  New group") } }
            item {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    KpiCard("Rule groups", fmt(ui.groups.size), MaterialTheme.colorScheme.primary, Modifier.weight(1f))
                    KpiCard("Rules in groups", fmt(ui.groups.sumOf { it.ruleCount }), MaterialTheme.colorScheme.secondary, Modifier.weight(1f),
                        footnote = "${fmt(ui.groups.sumOf { it.agentCount })} devices assigned")
                }
            }
            ui.error?.let { item { ErrorState(it, vm::refresh) } }
            if (ui.groups.isEmpty() && !ui.loading && ui.error == null) item { EmptyState("No rule groups.") }
            items(ui.groups, key = { it.id }) { g ->
                Card(Modifier.fillMaxWidth().interactive(), shape = RoundedCornerShape(8.dp), colors = eagleCardColors(), border = BorderStroke(1.dp, e.border)) {
                    Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(g.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                            if (app.can(Perm.CUSTOM_RULE_UPDATE)) IconButton({ editing = g; dialog = true }, enabled = !ui.busy) { Icon(Icons.Filled.Edit, "Edit group") }
                            if (app.can(Perm.CUSTOM_RULE_DELETE)) IconButton({ deleting = g }, enabled = !ui.busy) { Icon(Icons.Filled.Delete, "Delete group", tint = MaterialTheme.colorScheme.error) }
                        }
                        if (g.description.isNotEmpty()) Text(g.description, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        if (app.can(Perm.CUSTOM_RULE_UPDATE)) OutlinedButton({ assigning = g }, enabled = !ui.busy) { Text("Assign devices") }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            MonoPill("${g.ruleCount} RULES")
                            MonoPill("${g.agentCount} DEVICES", MaterialTheme.colorScheme.secondary)
                            if (g.createdAt.isNotEmpty()) MonoPill("CREATED " + ago(g.createdAt).uppercase(), e.info.fg)
                        }
                    }
                }
            }
        }
    }
}

// ───────────────────────── Endpoint-security action logs ─────────────────────────

data class ActionsUi(
    val actions: List<ActionLog> = emptyList(), val total: Int = 0, val loading: Boolean = true, val loadingMore: Boolean = false,
    val error: String? = null, val severity: String? = null, val query: String = "", val notice: String? = null,
)

class ActionsViewModel(private val app: EagleEyeApp, private val type: String) : ViewModel() {
    private val _ui = MutableStateFlow(ActionsUi())
    val ui: StateFlow<ActionsUi> = _ui
    init { refresh() }
    fun clearNotice() { _ui.value = _ui.value.copy(notice = null) }
    fun restore(a: ActionLog) {
        viewModelScope.launch {
            _ui.value = _ui.value.copy(notice = null)
            val msg = try { app.api.writer.restoreQuarantined(a.id); "Restore requested for ${a.target.substringAfterLast('\\')}" }
            catch (e: CancellationException) { throw e }
            catch (e: Exception) { (e as? WriteException)?.message ?: "Couldn't reach the server. Check your connection." }
            _ui.value = _ui.value.copy(notice = msg)
            refresh()
        }
    }
    fun deleteLog(a: ActionLog) {
        viewModelScope.launch {
            val msg = try { app.api.writer.deleteActionLog(a.id, a.actionType.ifEmpty { type }); "Log entry removed" }
            catch (e: CancellationException) { throw e }
            catch (e: Exception) { (e as? WriteException)?.message ?: "Couldn't reach the server. Check your connection." }
            _ui.value = _ui.value.copy(notice = msg)
            refresh()
        }
    }
    fun setSeverity(v: String?) { _ui.value = _ui.value.copy(severity = v); refresh() }
    fun search(q: String) { _ui.value = _ui.value.copy(query = q.trim()); refresh() }
    fun refresh() = load(true)
    fun loadMore() { val s = _ui.value; if (!s.loading && !s.loadingMore && s.actions.size < s.total) load(false) }

    private fun load(reset: Boolean) {
        viewModelScope.launch {
            val f = _ui.value
            _ui.value = f.copy(loading = reset, loadingMore = !reset, error = null)
            try {
                val p = IoaParser.actions(app.api.actions.actions(if (reset) 0 else f.actions.size, PAGE, type, severity = f.severity, search = f.query.ifEmpty { null }).use { it.string() })
                val cur = _ui.value
                _ui.value = cur.copy(actions = (if (reset) p.actions else cur.actions + p.actions).distinctBy { it.id.ifEmpty { it.occurredAt + it.target } }, total = p.total, loading = false, loadingMore = false)
            } catch (e: CancellationException) { throw e } catch (e: Exception) {
                _ui.value = _ui.value.copy(error = errorMessage(e), loading = false, loadingMore = false)
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ActionsScreen(app: EagleEyeApp, type: String, title: String) {
    val vm: ActionsViewModel = viewModel(key = type, factory = viewModelFactory { initializer { ActionsViewModel(app, type) } })
    val ui by vm.ui.collectAsStateWithLifecycle()
    AutoRefresh(enabled = ui.actions.size <= PAGE) { vm.refresh() }
    var query by rememberSaveable(type) { mutableStateOf("") }
    val e = Eagle.colors
    val ctx = LocalContext.current
    var restoring by remember { mutableStateOf<ActionLog?>(null) }
    var removing by remember { mutableStateOf<ActionLog?>(null) }
    LaunchedEffect(ui.notice) { ui.notice?.let { Toast.makeText(ctx, it, Toast.LENGTH_LONG).show(); vm.clearNotice() } }
    removing?.let { a -> ConfirmDialog("Remove log entry", "Remove this entry from the action log? The action itself is not undone.", "Remove", { vm.deleteLog(a); removing = null }, { removing = null }) }
    restoring?.let { a ->
        ConfirmDialog("Restore file", "Put the quarantined file back on ${a.hostname}? Only do this if you are sure it is safe.", "Restore", { vm.restore(a); restoring = null }, { restoring = null })
    }
    PullToRefreshBox(isRefreshing = ui.loading, onRefresh = vm::refresh, modifier = Modifier.fillMaxSize()) {
        LazyColumn(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(12.dp), contentPadding = PaddingValues(16.dp)) {
            item {
                val ok = ui.actions.count { it.status == "success" }
                val hosts = ui.actions.map { it.hostname }.filter { it.isNotEmpty() }.distinct().size
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    KpiCard(title, fmt(ui.total), MaterialTheme.colorScheme.primary, Modifier.weight(1f), footnote = "total actions")
                    KpiCard("Succeeded", fmt(ok), e.low.fg, Modifier.weight(1f), footnote = "${fmt(hosts)} hosts (loaded)")
                }
            }
            item {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    SuggestField(query, { query = it }, "Search target, rule or host…", emptyList(), onPick = { query = it; vm.search(it) }, onSearch = { vm.search(query) }, modifier = Modifier.fillMaxWidth())
                    DropdownChip("Severity", ui.severity?.replaceFirstChar { it.uppercase() } ?: "All",
                        listOf<Pair<String?, String>>(null to "All severities") + SeverityOrder.map { it to it.replaceFirstChar { c -> c.uppercase() } },
                        vm::setSeverity, active = ui.severity != null)
                }
            }
            ui.error?.let { item { ErrorState(it, vm::refresh) } }
            if (ui.actions.isEmpty() && !ui.loading && ui.error == null) item { EmptyState("No records.") }
            items(ui.actions, key = { it.id.ifEmpty { it.occurredAt + it.target } }) { a -> ActionCard(a, onRestore = if (type == "quarantine_file") ({ restoring = a }) else null, onDelete = { removing = a }) }
            item { LoadMore(ui.actions.size < ui.total, ui.loadingMore, vm::loadMore) }
        }
    }
}

@Composable
private fun ActionCard(a: ActionLog, onRestore: (() -> Unit)? = null, onDelete: (() -> Unit)? = null) {
    val e = Eagle.colors
    val ok = a.status == "success"
    Card(Modifier.fillMaxWidth().interactive(), shape = RoundedCornerShape(8.dp), colors = eagleCardColors(), border = BorderStroke(1.dp, e.border)) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (a.severity.isNotEmpty()) SeverityChip(a.severity, short = true)
                if (a.status.isNotEmpty()) TagChip(a.status.replaceFirstChar { it.uppercase() }, if (ok) e.low.fg else e.critical.fg)
                Text(a.hostname, Modifier.weight(1f), style = MonoSmall, color = MaterialTheme.colorScheme.primary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (a.occurredAt.isNotEmpty()) Text(ago(a.occurredAt), style = MonoSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (a.ruleTitle.isNotEmpty()) Text(a.ruleTitle, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (a.target.isNotEmpty()) com.forensiccybertech.eagleye.ui.components.MonoBlock(a.target, maxLines = 3)
            LabeledBlock("SHA-256", a.sha256)
            val meta = listOf(a.user.takeIf { it.isNotEmpty() }?.let { "User: $it" }, a.source.takeIf { it.isNotEmpty() }?.let { "Source: $it" }).filterNotNull().joinToString("   ")
            if (meta.isNotEmpty()) Text(meta, style = MonoSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (onRestore != null && a.actionType == "quarantine_file") OutlinedButton(onRestore) { Text("Restore file") }
                if (onDelete != null) TextButton(onDelete) { Text("Remove entry", color = MaterialTheme.colorScheme.error) }
            }
        }
    }
}
