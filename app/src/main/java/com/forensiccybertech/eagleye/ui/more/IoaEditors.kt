package com.forensiccybertech.eagleye.ui.more

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.forensiccybertech.eagleye.data.FieldRegex
import com.forensiccybertech.eagleye.data.IoaRule
import com.forensiccybertech.eagleye.data.RuleGroup
import com.forensiccybertech.eagleye.network.RuleInput
import com.forensiccybertech.eagleye.ui.components.PickerField
import com.forensiccybertech.eagleye.ui.components.SuggestField
import com.forensiccybertech.eagleye.ui.theme.MonoSmall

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

/** Creates the console's "block USB storage and phones" rule; serials listed here are allowed (whitelisted). */
@Composable
fun UsbBlockDialog(busy: Boolean, error: String?, onSave: (List<String>) -> Unit, onDismiss: () -> Unit) {
    var text by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = { if (!busy) onDismiss() },
        title = { Text("USB block rule") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Blocks USB storage, phones (MTP/PTP) and mass-storage devices. Optionally list device serial numbers that stay allowed, one per line.",
                    style = MaterialTheme.typography.bodySmall)
                OutlinedTextField(text, { text = it }, label = { Text("Allowed serials (optional)") }, minLines = 3, textStyle = MonoSmall, modifier = Modifier.fillMaxWidth())
                error?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
            }
        },
        confirmButton = {
            TextButton({ onSave(text.lines().map { it.trim() }.filter { it.isNotEmpty() }.distinct()) }, enabled = !busy) {
                if (busy) CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp) else Text("Create rule")
            }
        },
        dismissButton = { TextButton(onDismiss, enabled = !busy) { Text("Cancel") } },
    )
}

private val SEVERITIES = listOf<Pair<String?, String>>("critical" to "Critical", "high" to "High", "medium" to "Medium", "low" to "Low")
private val ACTIONS = listOf<Pair<String?, String>>(
    "" to "No automatic action", "alert_only" to "Alert only", "block_process" to "Block process", "kill_process" to "Kill process",
    "suspend_process" to "Suspend process", "quarantine_file" to "Quarantine file", "delete_registry_value" to "Delete registry value",
)

/** Full-screen create/edit form for a Custom IOA rule. [initial] must carry the detail (conditions) when editing. */
@Composable
fun RuleEditorDialog(
    initial: IoaRule?, eventTypes: List<String>, groups: List<RuleGroup>, loadFields: suspend (String) -> List<String>,
    busy: Boolean, error: String?, onSave: (RuleInput) -> Unit, onDismiss: () -> Unit,
) {
    var title by remember { mutableStateOf(initial?.title.orEmpty()) }
    var desc by remember { mutableStateOf(initial?.description.orEmpty()) }
    var eventType by remember { mutableStateOf(initial?.eventType.orEmpty()) }
    var severity by remember { mutableStateOf(initial?.severity?.ifEmpty { null } ?: "medium") }
    var active by remember { mutableStateOf(initial?.status != "disable") }
    var action by remember { mutableStateOf(initial?.autoAction.orEmpty()) }
    var groupId by remember { mutableStateOf(initial?.groupIds?.firstOrNull()) }
    var conds by remember { mutableStateOf(initial?.conditionPairs?.ifEmpty { null } ?: listOf(FieldRegex("", ""))) }
    var excl by remember { mutableStateOf(initial?.exclusionPairs ?: emptyList()) }
    var fields by remember { mutableStateOf<List<String>>(emptyList()) }
    var localError by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(eventType) { fields = if (eventType.isBlank()) emptyList() else runCatching { loadFields(eventType) }.getOrDefault(emptyList()) }

    fun validate(): String? {
        if (title.isBlank()) return "Enter a rule title."
        if (eventType.isBlank()) return "Choose an event type."
        val cs = conds.filter { it.field.isNotBlank() || it.regex.isNotBlank() }
        if (cs.isEmpty()) return "Add at least one detection condition."
        (cs + excl.filter { it.field.isNotBlank() || it.regex.isNotBlank() }).forEach {
            if (it.field.isBlank() || it.regex.isBlank()) return "Every condition needs a field and a regex."
            if (runCatching { Regex(it.regex) }.isFailure) return "Invalid regex: ${it.regex}"
        }
        return null
    }

    Dialog(onDismissRequest = { if (!busy) onDismiss() }, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            // Dialog windows are edge-to-edge: keep the form clear of the status bar, gesture bar and keyboard.
            Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().imePadding()) {
                Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp, top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(if (initial == null) "New custom rule" else "Edit rule", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                    IconButton(onDismiss, enabled = !busy) { Icon(Icons.Filled.Close, "Close") }
                }
                Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    OutlinedTextField(title, { title = it }, label = { Text("Rule title") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(desc, { desc = it }, label = { Text("Description (optional)") }, minLines = 2, modifier = Modifier.fillMaxWidth())
                    PickerField("Event type", eventType.ifEmpty { "Select…" }, eventTypes.map { it to it }, { it?.let { v -> eventType = v } }, Modifier.fillMaxWidth())
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        PickerField("Severity", severity.replaceFirstChar { it.uppercase() }, SEVERITIES, { it?.let { v -> severity = v } }, Modifier.weight(1f))
                        PickerField("Status", if (active) "Active" else "Disabled", listOf<Pair<String?, String>>("active" to "Active", "disable" to "Disabled"), { active = it == "active" }, Modifier.weight(1f))
                    }
                    PickerField("Automatic action", ACTIONS.firstOrNull { it.first == action }?.second ?: action, ACTIONS, { action = it.orEmpty() }, Modifier.fillMaxWidth())
                    PickerField("Group", groups.firstOrNull { it.id == groupId }?.name ?: "No group", listOf<Pair<String?, String>>(null to "No group") + groups.map { it.id to it.name }, { groupId = it }, Modifier.fillMaxWidth())

                    PairList("Detection conditions", "condition", conds, fields, { conds = it }, minRows = 1)
                    PairList("Exclusions (optional)", "exclusion", excl, fields, { excl = it }, minRows = 0)
                    Text("Each condition matches an event field against a regular expression.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    (localError ?: error)?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                }
                Row(Modifier.fillMaxWidth().padding(16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onDismiss, enabled = !busy, modifier = Modifier.weight(1f)) { Text("Cancel") }
                    Button({
                        localError = validate()
                        if (localError == null) onSave(RuleInput(
                            title.trim(), desc.trim(), eventType, severity, if (active) "active" else "disable", action, groupId,
                            conds.filter { it.field.isNotBlank() }, excl.filter { it.field.isNotBlank() },
                        ))
                    }, enabled = !busy, modifier = Modifier.weight(1f)) {
                        if (busy) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp, color = MaterialTheme.colorScheme.onPrimary)
                        else Text(if (initial == null) "Create rule" else "Save changes")
                    }
                }
            }
        }
    }
}

@Composable
private fun PairList(label: String, noun: String, rows: List<FieldRegex>, fieldSuggestions: List<String>, onChange: (List<FieldRegex>) -> Unit, minRows: Int) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(label, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
        rows.forEachIndexed { i, r ->
            Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    SuggestField(r.field, { v -> onChange(rows.toMutableList().also { it[i] = r.copy(field = v) }) }, "Field (e.g. process_name)", fieldSuggestions,
                        { v -> onChange(rows.toMutableList().also { it[i] = r.copy(field = v) }) }, {}, Modifier.weight(1f))
                    if (rows.size > minRows) IconButton({ onChange(rows.toMutableList().also { it.removeAt(i) }) }) { Icon(Icons.Filled.Close, "Remove") }
                }
                OutlinedTextField(r.regex, { v -> onChange(rows.toMutableList().also { it[i] = r.copy(regex = v) }) }, label = { Text("Regex") },
                    singleLine = true, textStyle = MonoSmall, modifier = Modifier.fillMaxWidth())
            }
        }
        TextButton({ onChange(rows + FieldRegex("", "")) }) { Text("+ Add $noun") }
    }
}
