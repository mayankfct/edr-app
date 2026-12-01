package com.forensiccybertech.eagleye.ui.hosts

import com.forensiccybertech.eagleye.ui.components.AutoRefresh
import com.forensiccybertech.eagleye.ui.more.Perm
import com.forensiccybertech.eagleye.ui.components.EmptyState
import com.forensiccybertech.eagleye.ui.components.ErrorState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import android.widget.Toast
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.TextButton
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.platform.LocalContext
import com.forensiccybertech.eagleye.data.IoaParser
import com.forensiccybertech.eagleye.data.RuleGroup
import com.forensiccybertech.eagleye.network.WriteException
import com.forensiccybertech.eagleye.ui.more.ConfirmDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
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
import com.forensiccybertech.eagleye.data.Host
import com.forensiccybertech.eagleye.data.HostsResult
import com.forensiccybertech.eagleye.data.StatsParser
import com.forensiccybertech.eagleye.ui.components.DropdownChip
import com.forensiccybertech.eagleye.ui.components.KpiCard
import com.forensiccybertech.eagleye.ui.components.ProgressLine
import com.forensiccybertech.eagleye.ui.components.SuggestField
import com.forensiccybertech.eagleye.ui.components.TagChip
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

data class HostsUi(
    val data: HostsResult? = null, val loading: Boolean = true, val error: String? = null,
    val busyId: String? = null, val notice: String? = null, val groups: List<RuleGroup> = emptyList(),
)

class HostsViewModel(private val app: EagleEyeApp) : ViewModel() {
    private val _ui = MutableStateFlow(HostsUi())
    val ui: StateFlow<HostsUi> = _ui

    init {
        refresh()
        viewModelScope.launch { runCatching { IoaParser.groups(app.api.ioa.groups().use { it.string() }) }.getOrNull()?.let { _ui.value = _ui.value.copy(groups = it) } }
    }

    fun clearNotice() { _ui.value = _ui.value.copy(notice = null) }

    /** Fleet-wide restart or update of every agent (console "restart all" / "update all"). */
    fun fleet(kind: String) {
        viewModelScope.launch {
            _ui.value = _ui.value.copy(busyId = "*")
            val w = app.api.writer
            val msg = try {
                if (kind == "restart") { w.restartAllAgents(); "Restart requested for all agents" }
                else {
                    val t = w.tenantId() ?: throw WriteException(0, "Couldn't determine your tenant.")
                    w.updateAllAgents(t); "Update requested for all agents"
                }
            } catch (e: CancellationException) { throw e }
            catch (e: Exception) { (e as? WriteException)?.message ?: "Couldn't reach the server. Check your connection." }
            _ui.value = _ui.value.copy(busyId = null, notice = msg)
        }
    }

    /** Runs one confirmed device action. [kind]: isolate, unisolate, restart, update, uninstall; [groupId] for kind "group". */
    fun act(h: Host, kind: String, groupId: String? = null) {
        viewModelScope.launch {
            _ui.value = _ui.value.copy(busyId = h.id)
            val w = app.api.writer
            val msg = try {
                suspend fun needTenant(): String =
                    h.tenantId.ifEmpty { w.tenantId().orEmpty() }.ifEmpty { throw WriteException(0, "Couldn't determine your tenant.") }
                when (kind) {
                    "isolate" -> { w.isolate(needTenant(), h.id); "${h.hostname} is being isolated" }
                    "unisolate" -> { w.unisolate(needTenant(), h.id); "Isolation released on ${h.hostname}" }
                    "update" -> { w.forceUpdate(needTenant(), h.id); "Update requested for ${h.hostname}" }
                    "restart" -> { w.restartAgent(h.id); "Restart requested for ${h.hostname}" }
                    "uninstall" -> { w.uninstallAgent(h.id); "Uninstall requested for ${h.hostname}" }
                    "group" -> {
                        // Send the whole membership (current + this device), exactly like the console's Assign Agent screen does.
                        val gid = groupId.orEmpty()
                        val current = com.forensiccybertech.eagleye.data.IoaParser.agentIds(app.api.ioa.groupAgents(gid).use { it.string() })
                        w.assignAgents(gid, (current + h.id).distinct()); "${h.hostname} added to group"
                    }
                    else -> "Unsupported"
                }
            } catch (e: CancellationException) { throw e }
            catch (e: Exception) { (e as? WriteException)?.message ?: "Couldn't reach the server. Check your connection." }
            _ui.value = _ui.value.copy(busyId = null, notice = msg)
            refresh()
        }
    }

    fun refresh() {
        viewModelScope.launch {
            _ui.value = _ui.value.copy(loading = true, error = null)
            try {
                val r = StatsParser.hosts(app.api.hosts.hosts().use { it.string() })
                _ui.value = _ui.value.copy(data = r, loading = false)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _ui.value = _ui.value.copy(loading = false, error = errorMessage(e))
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HostsTab(app: EagleEyeApp) {
    val vm: HostsViewModel = viewModel(factory = viewModelFactory { initializer { HostsViewModel(app) } })
    val ui by vm.ui.collectAsStateWithLifecycle()
    AutoRefresh(enabled = ui.busyId == null) { vm.refresh() }
    var query by rememberSaveable { mutableStateOf("") }
    var status by rememberSaveable { mutableStateOf("all") }
    val hosts = remember(ui.data, query, status) {
        ui.data?.hosts.orEmpty().filter { query.isBlank() || it.hostname.contains(query, true) || it.ip.contains(query) || it.user.contains(query, true) }
            .filter { when (status) { "online" -> it.online == true; "offline" -> it.online == false; "isolated" -> it.isolated; else -> true } }
            .sortedWith(compareByDescending<Host> { it.isolated }.thenBy { it.online != true }.thenBy { it.hostname.lowercase() })   // isolated first, then offline
            .distinctBy { it.id.ifEmpty { it.hostname } }                       // LazyColumn keys must be unique
    }
    val e = Eagle.colors
    val ctx = LocalContext.current
    var confirm by remember { mutableStateOf<Pair<Host, String>?>(null) }
    var pickGroup by remember { mutableStateOf<Host?>(null) }
    var fleetAsk by remember { mutableStateOf<String?>(null) }
    val canIsolate = app.can(Perm.HOST_ISOLATE)
    val canCommand = app.can(Perm.HOST_COMMAND)
    fleetAsk?.let { k ->
        ConfirmDialog(if (k == "restart") "Restart all agents" else "Update all agents",
            if (k == "restart") "Restart the EaglEye agent on EVERY device in your fleet? Devices may briefly stop reporting." else "Ask EVERY device to update its agent now?",
            if (k == "restart") "Restart all" else "Update all", { vm.fleet(k); fleetAsk = null }, { fleetAsk = null })
    }
    LaunchedEffect(ui.notice) { ui.notice?.let { Toast.makeText(ctx, it, Toast.LENGTH_LONG).show(); vm.clearNotice() } }
    confirm?.let { (h, kind) ->
        val (title, text, label) = when (kind) {
            "isolate" -> Triple("Isolate device", "Cut ${h.hostname} off from the network except EaglEye? Use this for a compromised machine.", "Isolate")
            "unisolate" -> Triple("Release isolation", "Restore normal network access on ${h.hostname}?", "Release")
            "update" -> Triple("Update agent", "Ask ${h.hostname} to update its agent now?", "Update")
            "restart" -> Triple("Restart agent", "Restart the EaglEye agent on ${h.hostname}?", "Restart")
            else -> Triple("Uninstall agent", "Uninstall the agent from ${h.hostname}? This cannot be undone and the device must be online or the uninstall fails.", "Uninstall")
        }
        ConfirmDialog(title, text, label, { vm.act(h, kind); confirm = null }, { confirm = null })
    }
    pickGroup?.let { h ->
        AlertDialog(
            onDismissRequest = { pickGroup = null }, title = { Text("Add ${h.hostname} to group") },
            text = {
                if (ui.groups.isEmpty()) Text("No rule groups yet. Create one in More → Rule Groups.")
                else Column { ui.groups.forEach { g -> TextButton({ vm.act(h, "group", g.id); pickGroup = null }, Modifier.fillMaxWidth()) { Text(g.name) } } }
            },
            confirmButton = {}, dismissButton = { TextButton({ pickGroup = null }) { Text("Cancel") } },
        )
    }

    PullToRefreshBox(isRefreshing = ui.loading, onRefresh = vm::refresh, modifier = Modifier.fillMaxSize()) {
        LazyColumn(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(12.dp), contentPadding = PaddingValues(16.dp)) {
            ui.error?.let { item { ErrorState(it, vm::refresh) } }
            ui.data?.let { d ->
                item {
                    val online = d.hosts.count { it.online == true }
                    val offline = d.hosts.count { it.online == false }
                    val unknown = d.hosts.size - online - offline
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        KpiCard(
                            "Fleet devices", fmt(d.total), MaterialTheme.colorScheme.primary, Modifier.weight(1f),
                            badge = d.remainingSeats?.let { "${fmt(it)} seats free" }, badgeColor = e.glow,
                            footnote = d.totalSeats?.let { "${fmt(it)} lic. pool" },
                        )
                        KpiCard("Online status", fmt(online), MaterialTheme.colorScheme.primary, Modifier.weight(1f),
                            suffix = if (d.hosts.isNotEmpty()) "%.1f%%".format(100.0 * online / d.hosts.size) else null,
                            footnote = "${fmt(offline)} off · ${fmt(unknown)} unk") {
                            ProgressLine(if (d.hosts.isNotEmpty()) online.toFloat() / d.hosts.size else 0f, e.glow)
                        }
                    }
                }
            }
            item {
                val suggestions = remember(ui.data) {
                    ui.data?.hosts.orEmpty().flatMap { listOf(it.hostname, it.user, it.ip) }.filter { it.isNotBlank() && it != "—" }.distinct()
                }
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    SuggestField(query, { query = it }, "Search host, user or IP", suggestions, onPick = { query = it }, onSearch = {}, modifier = Modifier.fillMaxWidth())
                    val names = mapOf("all" to "All", "online" to "Online", "offline" to "Offline", "isolated" to "Isolated")
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        DropdownChip("Status", names.getValue(status), names.map { (k, v) -> k as String? to v }, { status = it ?: "all" }, active = status != "all")
                        if (canCommand) {
                            androidx.compose.material3.OutlinedButton({ fleetAsk = "restart" }, enabled = ui.busyId == null) { Text("Restart all") }
                            androidx.compose.material3.OutlinedButton({ fleetAsk = "update" }, enabled = ui.busyId == null) { Text("Update all") }
                        }
                    }
                }
            }
            if (hosts.isEmpty() && !ui.loading && ui.error == null) item { EmptyState("No devices.") }
            items(hosts, key = { it.id.ifEmpty { it.hostname } }) { h ->
                HostCard(h, busy = ui.busyId == h.id || ui.busyId == "*", canIsolate = canIsolate, canCommand = canCommand, onAction = { k -> if (k == "group") pickGroup = h else confirm = h to k })
            }
        }
    }
}

@Composable
private fun HostCard(h: Host, busy: Boolean, canIsolate: Boolean, canCommand: Boolean, onAction: (String) -> Unit) {
    val e = Eagle.colors
    val statusColor = when (h.online) { true -> e.glow; false -> e.info.fg; null -> e.info.fg }
    Card(
        Modifier.fillMaxWidth().interactive(), shape = RoundedCornerShape(8.dp),
        colors = CardDefaults.cardColors(containerColor = if (h.isolated) e.critical.bg.copy(alpha = 0.55f) else e.card),
        border = BorderStroke(1.dp, if (h.isolated) e.critical.border else e.border),
    ) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Box(Modifier.size(10.dp).background(if (h.isolated) e.critical.fg else statusColor, CircleShape))
                Text(h.hostname, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold,
                    color = if (h.isolated) e.critical.fg else MaterialTheme.colorScheme.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis)
                when {
                    h.isolated -> Text("[ISOLATED HOST]", style = MonoSmall.copy(fontWeight = FontWeight.Bold), color = Color.White,
                        modifier = Modifier.background(e.critical.fg.copy(alpha = 0.85f), RoundedCornerShape(50)).padding(horizontal = 10.dp, vertical = 3.dp))
                    h.online == true -> TagChip("Online", e.glow)
                    h.online == false -> TagChip("Offline", e.info.fg)
                    else -> TagChip("Unknown", e.info.fg)
                }
                if (h.id.isNotEmpty() && (canIsolate || canCommand)) {
                    var menu by remember { mutableStateOf(false) }
                    Box {
                        IconButton({ menu = true }, enabled = !busy, modifier = Modifier.size(32.dp)) { Icon(Icons.Filled.MoreVert, "Device actions") }
                        DropdownMenu(menu, { menu = false }) {
                            if (canIsolate) DropdownMenuItem({ Text(if (h.isolated) "Release isolation" else "Isolate device") }, { menu = false; onAction(if (h.isolated) "unisolate" else "isolate") })
                            if (canCommand) {
                                DropdownMenuItem({ Text("Add to rule group") }, { menu = false; onAction("group") })
                                DropdownMenuItem({ Text("Update agent") }, { menu = false; onAction("update") })
                                DropdownMenuItem({ Text("Restart agent") }, { menu = false; onAction("restart") })
                                HorizontalDivider()
                                DropdownMenuItem({ Text("Uninstall agent", color = MaterialTheme.colorScheme.error) }, { menu = false; onAction("uninstall") })
                            }
                        }
                    }
                }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Column(Modifier.weight(1f)) {
                    Text("System Profile", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(h.os.ifEmpty { "—" }, style = MaterialTheme.typography.bodyMedium)
                    if (h.type.isNotEmpty()) Text(h.type, style = MonoSmall, color = MaterialTheme.colorScheme.primary)
                }
                Column(Modifier.weight(1f)) {
                    Text("Primary Custodian", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(h.user.ifEmpty { "—" }, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
            Row(
                Modifier.fillMaxWidth().background(e.mono, RoundedCornerShape(6.dp)).padding(horizontal = 10.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically
            ) {
                Text(h.ip.ifEmpty { "no ip" }, style = MonoSmall, color = if (h.isolated) e.critical.fg else MaterialTheme.colorScheme.onSurface)
                Text(
                    listOfNotNull(h.agentVersion.takeIf { it.isNotEmpty() }?.let { "Agent: v${it.removePrefix("v")}" }, h.lastSeenMs?.let { ago(it) }).joinToString("   "),
                    style = MonoSmall, color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}
