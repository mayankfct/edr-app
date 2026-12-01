package com.forensiccybertech.eagleye.ui.more

import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.InputChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.forensiccybertech.eagleye.EagleEyeApp
import com.forensiccybertech.eagleye.data.EventType
import com.forensiccybertech.eagleye.data.FieldRegex
import com.forensiccybertech.eagleye.data.Host
import com.forensiccybertech.eagleye.data.IoaParser
import com.forensiccybertech.eagleye.data.IoaRule
import com.forensiccybertech.eagleye.data.RuleField
import com.forensiccybertech.eagleye.data.RuleGroup
import com.forensiccybertech.eagleye.data.StatsParser
import com.forensiccybertech.eagleye.network.RuleInput
import com.forensiccybertech.eagleye.network.WriteException
import com.forensiccybertech.eagleye.ui.components.EmptyState
import com.forensiccybertech.eagleye.ui.components.ErrorState
import com.forensiccybertech.eagleye.ui.components.PickerField
import com.forensiccybertech.eagleye.ui.components.TagChip
import com.forensiccybertech.eagleye.ui.theme.Eagle
import com.forensiccybertech.eagleye.ui.theme.MonoSmall
import com.forensiccybertech.eagleye.util.errorMessage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

@Composable
fun ConfirmDialog(title: String, message: String, confirmLabel: String, onConfirm: () -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss, title = { Text(title) }, text = { Text(message) },
        confirmButton = { TextButton(onConfirm) { Text(confirmLabel, color = MaterialTheme.colorScheme.error) } },
        dismissButton = { TextButton(onDismiss) { Text("Cancel") } },
    )
}

/** Create or rename a rule group. [initial] = null creates. */
@Composable
fun GroupDialog(initial: RuleGroup?, busy: Boolean, error: String?, onSave: (name: String, description: String) -> Unit, onDismiss: () -> Unit) {
    var name by remember { mutableStateOf(initial?.name.orEmpty()) }
    var desc by remember { mutableStateOf(initial?.description.orEmpty()) }
    AlertDialog(
        onDismissRequest = { if (!busy) onDismiss() },
        title = { Text(if (initial == null) "New rule group" else "Edit rule group") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(name, { name = it }, label = { Text("Group name") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(desc, { desc = it }, label = { Text("Description (optional)") }, minLines = 2, modifier = Modifier.fillMaxWidth())
                error?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
            }
        },
        confirmButton = {
            TextButton({ onSave(name.trim(), desc.trim()) }, enabled = !busy && name.isNotBlank()) {
                if (busy) CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp) else Text("Save")
            }
        },
        dismissButton = { TextButton(onDismiss, enabled = !busy) { Text("Cancel") } },
    )
}

// ───────────────────────── Tag input (USB serial lists) ─────────────────────────

@OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3Api::class)
@Composable
private fun TagInput(label: String, hint: String, tags: List<String>, onChange: (List<String>) -> Unit) {
    var text by remember { mutableStateOf("") }
    fun add() {
        val v = text.trim()
        if (v.isNotEmpty() && v !in tags) onChange(tags + v)
        text = ""
    }
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(label, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
        Text(hint, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(text, { text = it }, placeholder = { Text("Type a serial, then Add") }, singleLine = true, textStyle = MonoSmall, modifier = Modifier.weight(1f),
                keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(imeAction = androidx.compose.ui.text.input.ImeAction.Done),
                keyboardActions = androidx.compose.foundation.text.KeyboardActions(onDone = { add() }))
            OutlinedButton({ add() }, enabled = text.isNotBlank()) { Text("Add") }
        }
        if (tags.isNotEmpty()) FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            tags.forEach { t ->
                InputChip(false, { onChange(tags - t) }, { Text(t, style = MonoSmall, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(end = 2.dp)) },
                    trailingIcon = { Icon(Icons.Filled.Close, "Remove $t", Modifier.size(16.dp)) })
            }
        }
    }
}

/**
 * Console "Block USB Devices": either block every USB storage device, or allow/block specific serial numbers; plus the DSC switch
 * (block the storage partition only, keep the smart-card interface). null lists mean "block all".
 */
@Composable
fun UsbBlockDialog(busy: Boolean, error: String?, onSave: (whitelist: List<String>?, blocklist: List<String>?, dsc: Boolean) -> Unit, onDismiss: () -> Unit) {
    var specific by remember { mutableStateOf(false) }
    var white by remember { mutableStateOf(emptyList<String>()) }
    var black by remember { mutableStateOf(emptyList<String>()) }
    var dsc by remember { mutableStateOf(false) }
    var local by remember { mutableStateOf<String?>(null) }
    val e = Eagle.colors

    @Composable
    fun ModeCard(selected: Boolean, title: String, text: String, onClick: () -> Unit) {
        Card(Modifier.fillMaxWidth().clickable(onClick = onClick), shape = RoundedCornerShape(10.dp),
            border = BorderStroke(1.dp, if (selected) MaterialTheme.colorScheme.primary else e.border),
            colors = androidx.compose.material3.CardDefaults.cardColors(containerColor = if (selected) MaterialTheme.colorScheme.primary.copy(alpha = 0.1f) else e.card)) {
            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(title, fontWeight = FontWeight.Bold)
                Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }

    AlertDialog(
        onDismissRequest = { if (!busy) onDismiss() },
        title = { Text("Block USB Devices") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                ModeCard(!specific, "Block All USB", "Blocks every USB storage device from connecting to this endpoint, no exceptions.") { specific = false; local = null }
                ModeCard(specific, "Allow/Block Specific USB", "Pick individual USB devices to allow or block, letting trusted devices through.") { specific = true; local = null }
                if (specific) {
                    TagInput("Whitelist Serials", "USB serial numbers allowed through the block.", white) { white = it; local = null }
                    TagInput("Blocklist Serials", "USB serial numbers explicitly blocked.", black) { black = it; local = null }
                }
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Column(Modifier.weight(1f)) {
                        Text("Block Storage Only (DSC Mode)", fontWeight = FontWeight.Bold)
                        Text("Blocks storage partition only. SmartCard signing interface remains active.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Switch(dsc, { dsc = it })
                }
                (local ?: error)?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
            }
        },
        confirmButton = {
            TextButton({
                if (specific && white.isEmpty() && black.isEmpty()) local = "Add at least one whitelist or blocklist serial."
                else onSave(if (specific) white else null, if (specific) black else null, dsc)
            }, enabled = !busy) { if (busy) CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp) else Text("Apply") }
        },
        dismissButton = { TextButton(onDismiss, enabled = !busy) { Text("Cancel") } },
    )
}

// ───────────────────────── Rule form (same fields as the console) ─────────────────────────

private val SEVERITIES = listOf<Pair<String?, String>>("critical" to "Critical", "high" to "High", "medium" to "Medium", "low" to "Low")

/**
 * Full-screen create/edit form for a Custom IOA rule, mirroring the console's sidebar: name, description, event type, severity,
 * status, groups (multi-select, can create a group on the spot) and one regex per detection field of the chosen event type.
 * [initial] must carry the rule detail (conditions, groups) when editing.
 */
@Composable
fun RuleEditorDialog(
    initial: IoaRule?, eventTypes: List<EventType>, groups: List<RuleGroup>,
    loadFields: suspend (String) -> List<RuleField>, validateRegex: suspend (String) -> Boolean?,
    onCreateGroup: (name: String, onCreated: (String?) -> Unit) -> Unit,
    busy: Boolean, error: String?, onSave: (RuleInput) -> Unit, onDismiss: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    var title by remember { mutableStateOf(initial?.title.orEmpty()) }
    var desc by remember { mutableStateOf(initial?.description.orEmpty()) }
    var eventType by remember { mutableStateOf(initial?.eventType.orEmpty()) }
    var severity by remember { mutableStateOf(initial?.severity?.ifEmpty { null } ?: "") }
    var active by remember { mutableStateOf(initial?.status != "disable") }
    var groupIds by remember { mutableStateOf(initial?.groupIds?.toSet() ?: emptySet()) }
    var values by remember { mutableStateOf(initial?.conditionPairs?.associate { it.field to it.regex } ?: emptyMap()) }
    var fields by remember { mutableStateOf<List<RuleField>>(emptyList()) }
    var fieldsLoading by remember { mutableStateOf(false) }
    var fieldsError by remember { mutableStateOf<String?>(null) }
    var checking by remember { mutableStateOf(false) }
    var localError by remember { mutableStateOf<String?>(null) }
    var newGroup by remember { mutableStateOf("") }
    var creatingGroup by remember { mutableStateOf(false) }
    var reloadFields by remember { mutableStateOf(0) }

    LaunchedEffect(eventType, reloadFields) {
        fieldsError = null
        if (eventType.isBlank()) { fields = emptyList(); return@LaunchedEffect }
        fieldsLoading = true
        try { fields = loadFields(eventType) }
        catch (e: CancellationException) { throw e }
        catch (e: Exception) { fields = emptyList(); fieldsError = "Couldn't load the detection fields for this event type." }
        fieldsLoading = false
    }

    fun save() {
        localError = null
        when {
            title.isBlank() -> { localError = "Rule name is required."; return }
            eventType.isBlank() -> { localError = "Event type is required."; return }
            severity.isBlank() -> { localError = "Severity is required."; return }
        }
        val filled = fields.filter { values[it.key].orEmpty().isNotBlank() }
        if (fields.isNotEmpty() && filled.isEmpty()) { localError = "At least one detection condition field is required."; return }
        scope.launch {
            checking = true
            for (f in filled) {
                val rx = values[f.key].orEmpty().trim()
                val ok = validateRegex(rx) ?: runCatching { Regex(rx) }.isSuccess   // server says valid/invalid; if unreachable, check locally
                if (!ok) { localError = "Invalid regex in \"${f.label}\". Fix it before saving."; checking = false; return@launch }
            }
            checking = false
            onSave(RuleInput(title.trim(), desc.trim(), eventType, severity, if (active) "active" else "disable", groupIds.toList(),
                filled.map { FieldRegex(it.key, values[it.key].orEmpty().trim()) }))
        }
    }

    val working = busy || checking
    Dialog(onDismissRequest = { if (!working) onDismiss() }, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            // Dialog windows are edge-to-edge: keep the form clear of the status bar, gesture bar and keyboard.
            Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().imePadding()) {
                Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp, top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(if (initial == null) "Add Custom Rule" else "Edit Custom Rule", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                        Text(if (initial == null) "Define a new detection rule" else initial.title, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    IconButton(onDismiss, enabled = !working) { Icon(Icons.Filled.Close, "Close") }
                }
                Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    OutlinedTextField(title, { title = it }, label = { Text("Rule Name *") }, placeholder = { Text("e.g. Suspicious PowerShell Execution") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(desc, { desc = it }, label = { Text("Description") }, placeholder = { Text("Describe what this rule detects…") }, minLines = 3, modifier = Modifier.fillMaxWidth())

                    if (eventTypes.isEmpty()) Text("Loading event types…", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    PickerField("Event Type *", eventTypes.firstOrNull { it.key == eventType }?.label ?: eventType.ifEmpty { "Select event type" },
                        eventTypes.map { it.key to it.label }, { v -> if (v != null && v != eventType) { eventType = v; values = emptyMap() } }, Modifier.fillMaxWidth())
                    PickerField("Severity *", SEVERITIES.firstOrNull { it.first == severity }?.second ?: "Select severity", SEVERITIES, { it?.let { v -> severity = v } }, Modifier.fillMaxWidth())
                    PickerField("Status *", if (active) "Active" else "Disable", listOf<Pair<String?, String>>("active" to "Active", "disable" to "Disable"), { active = it == "active" }, Modifier.fillMaxWidth())

                    GroupMultiSelect(groups, groupIds, { groupIds = it })
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(newGroup, { newGroup = it }, placeholder = { Text("Or create a new group") }, singleLine = true, modifier = Modifier.weight(1f))
                        OutlinedButton({
                            val n = newGroup.trim()
                            creatingGroup = true
                            onCreateGroup(n) { id -> creatingGroup = false; if (id != null) { groupIds = groupIds + id; newGroup = "" } }
                        }, enabled = newGroup.isNotBlank() && !creatingGroup) { if (creatingGroup) CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp) else Text("Create") }
                    }

                    if (eventType.isNotBlank()) {
                        Text("DETECTION CONDITIONS", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                        when {
                            fieldsLoading -> Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp); Text("Loading fields…")
                            }
                            fieldsError != null -> ErrorState(fieldsError!!, { reloadFields++ })
                            fields.isEmpty() -> Text("No configurable fields for this event type.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                            else -> fields.forEach { f ->
                                OutlinedTextField(values[f.key].orEmpty(), { v -> values = values + (f.key to v); localError = null },
                                    label = { Text(f.label) }, placeholder = { if (f.placeholder.isNotEmpty()) Text(f.placeholder) },
                                    supportingText = { if (f.hint.isNotEmpty()) Text(f.hint) },
                                    singleLine = true, textStyle = MonoSmall, modifier = Modifier.fillMaxWidth())
                            }
                        }
                    }
                    (localError ?: error)?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                }
                Row(Modifier.fillMaxWidth().padding(16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onDismiss, enabled = !working, modifier = Modifier.weight(1f)) { Text("Cancel") }
                    Button({ save() }, enabled = !working && !fieldsLoading, modifier = Modifier.weight(1f)) {
                        if (working) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp, color = MaterialTheme.colorScheme.onPrimary)
                        else Text(if (initial == null) "Create Rule" else "Save Changes")
                    }
                }
            }
        }
    }
}

/** Multi-select of rule groups. Empty selection = tenant-wide, as in the console. */
@Composable
private fun GroupMultiSelect(groups: List<RuleGroup>, selected: Set<String>, onChange: (Set<String>) -> Unit) {
    var open by remember { mutableStateOf(false) }
    val label = when {
        selected.isEmpty() -> "All groups (tenant-wide)"
        else -> groups.filter { it.id in selected }.joinToString { it.name }.ifEmpty { "${selected.size} selected" }
    }
    Box {
        OutlinedButton({ open = true }, Modifier.fillMaxWidth()) {
            Column(Modifier.weight(1f)) {
                Text("Groups", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Icon(Icons.Filled.ArrowDropDown, null)
        }
        DropdownMenu(open, { open = false }) {
            if (groups.isEmpty()) DropdownMenuItem({ Text("No groups yet. Create one below.") }, { open = false })
            DropdownMenuItem({ Row(verticalAlignment = Alignment.CenterVertically) { Checkbox(selected.size == groups.size && groups.isNotEmpty(), null); Text("Select all") } },
                { onChange(if (selected.size == groups.size) emptySet() else groups.map { it.id }.toSet()) })
            groups.forEach { g ->
                DropdownMenuItem({ Row(verticalAlignment = Alignment.CenterVertically) { Checkbox(g.id in selected, null); Text(g.name) } },
                    { onChange(if (g.id in selected) selected - g.id else selected + g.id) })
            }
        }
    }
}

// ───────────────────────── Assign devices to a group (console "Assign Agent") ─────────────────────────

/**
 * Pick which devices belong to [group]. Devices already in the group are ticked and locked; remove them with the Remove button
 * (applied immediately, as in the console). Assign sends the whole selection and refreshes the group lists.
 */
@Composable
fun AssignDevicesDialog(app: EagleEyeApp, group: RuleGroup, onChanged: () -> Unit, onDismiss: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var hosts by remember { mutableStateOf<List<Host>>(emptyList()) }
    var assigned by remember { mutableStateOf<Set<String>>(emptySet()) }
    var selected by remember { mutableStateOf<Set<String>>(emptySet()) }
    var query by remember { mutableStateOf("") }
    var loading by remember { mutableStateOf(true) }
    var loadError by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf<String?>(null) }   // "assign" or the agent id being removed
    var actionError by remember { mutableStateOf<String?>(null) }
    var reload by remember { mutableStateOf(0) }

    LaunchedEffect(group.id, reload) {
        loading = true; loadError = null
        try {
            hosts = StatsParser.hosts(app.api.hosts.hosts().use { it.string() }).hosts.filter { it.id.isNotEmpty() }.distinctBy { it.id }
            assigned = IoaParser.agentIds(app.api.ioa.groupAgents(group.id).use { it.string() }).toSet()
            selected = assigned
        } catch (e: CancellationException) { throw e }
        catch (e: Exception) { loadError = errorMessage(e) }
        loading = false
    }

    val shown = remember(hosts, query) {
        hosts.filter { query.isBlank() || it.hostname.contains(query, true) || it.ip.contains(query) || it.user.contains(query, true) }
            .sortedWith(compareByDescending<Host> { it.id in assigned }.thenBy { it.hostname.lowercase() })
    }

    fun fail(e: Exception) { actionError = (e as? WriteException)?.message ?: "Couldn't reach the server. Check your connection." }

    Dialog(onDismissRequest = { if (busy == null) onDismiss() }, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().imePadding()) {
                Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp, top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Assign Agent", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                        Text("Select devices for \"${group.name}\"", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    IconButton(onDismiss, enabled = busy == null) { Icon(Icons.Filled.Close, "Close") }
                }
                OutlinedTextField(query, { query = it }, placeholder = { Text("Search devices…") }, singleLine = true,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp))
                Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("${selected.size} selected · ${assigned.size} already in group", Modifier.weight(1f), style = MonoSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    val allShown = shown.isNotEmpty() && shown.all { it.id in selected }
                    TextButton({ selected = if (allShown) selected - shown.filter { it.id !in assigned }.map { it.id }.toSet() else selected + shown.map { it.id } }, enabled = shown.isNotEmpty()) {
                        Text(if (allShown) "Clear shown" else "Select shown")
                    }
                }
                Box(Modifier.weight(1f)) {
                    when {
                        loading -> CircularProgressIndicator(Modifier.align(Alignment.Center))
                        loadError != null -> ErrorState(loadError!!, { reload++ }, Modifier.padding(16.dp))
                        shown.isEmpty() -> EmptyState("No devices match.", Modifier.align(Alignment.Center))
                        else -> LazyColumn(Modifier.fillMaxSize(), contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 8.dp)) {
                            items(shown, key = { it.id }) { h ->
                                val locked = h.id in assigned
                                Row(Modifier.fillMaxWidth().padding(vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                                    Checkbox(h.id in selected, { on -> if (!locked) selected = if (on) selected + h.id else selected - h.id }, enabled = !locked && busy == null)
                                    Column(Modifier.weight(1f)) {
                                        Text(h.hostname, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        Text(listOf(h.ip, h.user, h.os).filter { it.isNotEmpty() }.joinToString(" · "), style = MonoSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    }
                                    when (h.online) { true -> TagChip("Online", Eagle.colors.glow); false -> TagChip("Offline", Eagle.colors.info.fg); null -> {} }
                                    if (locked) TextButton({
                                        scope.launch {
                                            busy = h.id; actionError = null
                                            try {
                                                app.api.writer.removeAgents(group.id, listOf(h.id))
                                                assigned = assigned - h.id; selected = selected - h.id
                                                Toast.makeText(ctx, "${h.hostname} removed from ${group.name}", Toast.LENGTH_SHORT).show()
                                                onChanged()
                                            } catch (e: CancellationException) { throw e } catch (e: Exception) { fail(e) }
                                            busy = null
                                        }
                                    }, enabled = busy == null) { if (busy == h.id) CircularProgressIndicator(Modifier.size(14.dp), strokeWidth = 2.dp) else Text("Remove", color = MaterialTheme.colorScheme.error) }
                                }
                            }
                        }
                    }
                }
                actionError?.let { Text(it, Modifier.padding(horizontal = 16.dp), color = MaterialTheme.colorScheme.error) }
                Row(Modifier.fillMaxWidth().padding(16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onDismiss, enabled = busy == null, modifier = Modifier.weight(1f)) { Text("Cancel") }
                    Button({
                        if (selected.isEmpty()) { actionError = "Choose at least one device to assign."; return@Button }
                        if (selected == assigned) { actionError = "Tick at least one new device to assign."; return@Button }
                        scope.launch {
                            busy = "assign"; actionError = null
                            try {
                                // The console sends the full selection (already-assigned devices included).
                                app.api.writer.assignAgents(group.id, selected.toList())
                                Toast.makeText(ctx, "${selected.size - assigned.size} device(s) assigned to ${group.name}", Toast.LENGTH_SHORT).show()
                                onChanged(); onDismiss()
                            } catch (e: CancellationException) { throw e } catch (e: Exception) { fail(e) }
                            busy = null
                        }
                    }, enabled = busy == null && !loading, modifier = Modifier.weight(1f)) {
                        if (busy == "assign") CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp, color = MaterialTheme.colorScheme.onPrimary) else Text("Assign")
                    }
                }
            }
        }
    }
}
