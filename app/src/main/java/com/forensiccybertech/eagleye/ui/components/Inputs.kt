package com.forensiccybertech.eagleye.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.ui.draw.clip
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.matchParentSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import com.forensiccybertech.eagleye.ui.theme.Eagle
import com.forensiccybertech.eagleye.ui.theme.MonoSmall

/** Above this many options a picker offers a search box (long lists such as hosts or event types). */
const val SEARCHABLE_FROM = 8

/** Case-insensitive contains filter used by every picker; blank query returns everything. Pure, so it is unit-tested. */
fun <T> filterOptions(options: List<Pair<T, String>>, query: String): List<Pair<T, String>> =
    if (query.isBlank()) options else options.filter { it.second.contains(query.trim(), ignoreCase = true) }

@Composable
fun fieldColors() = OutlinedTextFieldDefaults.colors(
    focusedContainerColor = Eagle.colors.chip, unfocusedContainerColor = Eagle.colors.chip,
    focusedBorderColor = MaterialTheme.colorScheme.primary, unfocusedBorderColor = Eagle.colors.border,
)

/**
 * The app's standard text input: inline error/helper text, optional character counter, clear button, sensible keyboard
 * (type, capitalization, no autocorrect for ids/e-mails/regex) and Next/Done behaviour so the keyboard never gets in the way.
 */
@Composable
fun AppTextField(
    value: String, onValueChange: (String) -> Unit, label: String, modifier: Modifier = Modifier,
    placeholder: String? = null, error: String? = null, helper: String? = null,
    keyboardType: KeyboardType = KeyboardType.Text, capitalization: KeyboardCapitalization = KeyboardCapitalization.Sentences,
    imeAction: ImeAction = ImeAction.Next, singleLine: Boolean = true, minLines: Int = 1, maxLength: Int? = null,
    clearable: Boolean = true, mono: Boolean = false, enabled: Boolean = true, autoCorrect: Boolean = capitalization == KeyboardCapitalization.Sentences,
    onImeAction: (() -> Unit)? = null,
) {
    val focus = LocalFocusManager.current
    OutlinedTextField(
        value, { v -> if (maxLength == null || v.length <= maxLength) onValueChange(v) },
        modifier = modifier, enabled = enabled, singleLine = singleLine, minLines = if (singleLine) 1 else minLines,
        label = { Text(label) }, placeholder = if (placeholder != null) ({ Text(placeholder) }) else null,
        isError = error != null, shape = RoundedCornerShape(12.dp), colors = fieldColors(),
        textStyle = if (mono) MonoSmall.copy(color = MaterialTheme.colorScheme.onSurface) else MaterialTheme.typography.bodyLarge,
        supportingText = if (error != null || helper != null || maxLength != null) ({
            Row(Modifier.fillMaxWidth()) {
                Text(error ?: helper.orEmpty(), Modifier.weight(1f), color = if (error != null) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant)
                if (maxLength != null) Text("${value.length}/$maxLength", style = MaterialTheme.typography.labelSmall)
            }
        }) else null,
        trailingIcon = if (clearable && enabled && value.isNotEmpty()) ({
            IconButton({ onValueChange("") }) { Icon(Icons.Filled.Close, "Clear $label", Modifier.size(18.dp)) }
        }) else null,
        keyboardOptions = KeyboardOptions(capitalization = capitalization, autoCorrectEnabled = autoCorrect, keyboardType = keyboardType, imeAction = imeAction),
        keyboardActions = KeyboardActions(
            onNext = { focus.moveFocus(FocusDirection.Down) },
            onDone = { focus.clearFocus(); onImeAction?.invoke() },
            onSearch = { focus.clearFocus(); onImeAction?.invoke() },
            onGo = { focus.clearFocus(); onImeAction?.invoke() },
        ),
    )
}

// ───────────────────────── Pickers ─────────────────────────

/** Bottom-of-screen list dialog with optional search. More reliable than a popup menu inside full-screen dialogs. */
@Composable
private fun <T> PickerDialog(
    title: String, options: List<Pair<T, String>>, isSelected: (T) -> Boolean, multi: Boolean,
    onToggle: (T) -> Unit, onDismiss: () -> Unit, onSelectAll: (() -> Unit)? = null, onClear: (() -> Unit)? = null,
) {
    var query by remember { mutableStateOf("") }
    val shown = remember(options, query) { filterOptions(options, query) }
    Dialog(onDismissRequest = onDismiss) {
        Surface(shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.surface, tonalElevation = 6.dp) {
            Column(Modifier.imePadding().padding(vertical = 12.dp)) {
                Text(title, Modifier.padding(horizontal = 20.dp, vertical = 6.dp), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                if (options.size > SEARCHABLE_FROM) Row(Modifier.padding(horizontal = 16.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Filled.Search, null, Modifier.padding(end = 8.dp))
                    AppTextField(query, { query = it }, "Search", Modifier.weight(1f), capitalization = KeyboardCapitalization.None, imeAction = ImeAction.Search, autoCorrect = false)
                }
                if (multi && (onSelectAll != null || onClear != null)) Row(Modifier.padding(horizontal = 12.dp)) {
                    onSelectAll?.let { TextButton(it) { Text("Select all") } }
                    onClear?.let { TextButton(it) { Text("Clear") } }
                }
                LazyColumn(Modifier.heightIn(max = 380.dp)) {
                    if (shown.isEmpty()) item { Text("No matches", Modifier.padding(20.dp), color = MaterialTheme.colorScheme.onSurfaceVariant) }
                    items(shown, key = { it.second + "#" + it.first.hashCode() }) { (value, text) ->
                        Row(Modifier.fillMaxWidth().clickable { onToggle(value) }.padding(horizontal = 20.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            if (multi) Checkbox(isSelected(value), null)
                            Text(text, Modifier.weight(1f), maxLines = 2, overflow = TextOverflow.Ellipsis,
                                color = if (!multi && isSelected(value)) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                                fontWeight = if (!multi && isSelected(value)) FontWeight.SemiBold else FontWeight.Normal)
                            if (!multi && isSelected(value)) Icon(Icons.Filled.Check, null, tint = MaterialTheme.colorScheme.primary)
                        }
                    }
                }
                Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp), horizontalArrangement = Arrangement.End) {
                    TextButton(onDismiss) { Text(if (multi) "Done" else "Cancel") }
                }
            }
        }
    }
}

/** A text-field-looking dropdown. Tapping anywhere on it opens a picker dialog (searchable for long lists). `null` value = "All"/"None". */
@Composable
fun PickerField(
    label: String, selectedLabel: String, options: List<Pair<String?, String>>, onSelect: (String?) -> Unit, modifier: Modifier = Modifier,
    error: String? = null, enabled: Boolean = true,
) {
    var open by remember { mutableStateOf(false) }
    Box(modifier) {
        OutlinedTextField(
            selectedLabel, {}, readOnly = true, enabled = false, label = { Text(label) }, singleLine = true, isError = error != null,
            shape = RoundedCornerShape(12.dp), modifier = Modifier.fillMaxWidth(),
            trailingIcon = { Icon(Icons.Filled.ArrowDropDown, null) },
            supportingText = if (error != null) ({ Text(error) }) else null,
            // The field itself is disabled so it never steals the tap; give it enabled-looking colors.
            colors = OutlinedTextFieldDefaults.colors(
                disabledTextColor = MaterialTheme.colorScheme.onSurface, disabledLabelColor = MaterialTheme.colorScheme.onSurfaceVariant,
                disabledBorderColor = if (error != null) MaterialTheme.colorScheme.error else Eagle.colors.border, disabledContainerColor = Eagle.colors.chip,
                disabledTrailingIconColor = MaterialTheme.colorScheme.onSurfaceVariant, disabledSupportingTextColor = MaterialTheme.colorScheme.error,
            ),
        )
        if (enabled) Box(Modifier.matchParentSize().clickable { open = true })
    }
    if (open) PickerDialog(label.removeSuffix(" *"), options, { it == options.firstOrNull { o -> o.second == selectedLabel }?.first && selectedLabel.isNotEmpty() }, multi = false,
        onToggle = { open = false; onSelect(it) }, onDismiss = { open = false })
}

/** Multi-select version of [PickerField] (e.g. rule groups). [summary] is the text shown in the field. */
@Composable
fun MultiPickerField(
    label: String, summary: String, options: List<Pair<String, String>>, selected: Set<String>, onChange: (Set<String>) -> Unit,
    modifier: Modifier = Modifier, emptyText: String = "No options available",
) {
    var open by remember { mutableStateOf(false) }
    Box(modifier) {
        OutlinedTextField(
            summary, {}, readOnly = true, enabled = false, label = { Text(label) }, singleLine = true, shape = RoundedCornerShape(12.dp),
            modifier = Modifier.fillMaxWidth(), trailingIcon = { Icon(Icons.Filled.ArrowDropDown, null) },
            colors = OutlinedTextFieldDefaults.colors(
                disabledTextColor = MaterialTheme.colorScheme.onSurface, disabledLabelColor = MaterialTheme.colorScheme.onSurfaceVariant,
                disabledBorderColor = Eagle.colors.border, disabledContainerColor = Eagle.colors.chip, disabledTrailingIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
            ),
        )
        Box(Modifier.matchParentSize().clickable { open = true })
    }
    if (open) {
        if (options.isEmpty()) androidx.compose.material3.AlertDialog({ open = false }, confirmButton = { TextButton({ open = false }) { Text("OK") } }, text = { Text(emptyText) })
        else PickerDialog(label, options, { it in selected }, multi = true,
            onToggle = { v -> onChange(if (v in selected) selected - v else selected + v) }, onDismiss = { open = false },
            onSelectAll = { onChange(options.map { it.first }.toSet()) }, onClear = { onChange(emptySet()) })
    }
}

/** Dropdown chip for filter bars. Short lists open a small menu; long lists open the searchable picker dialog. */
@Composable
fun DropdownChip(
    label: String, value: String, options: List<Pair<String?, String>>, onSelect: (String?) -> Unit,
    modifier: Modifier = Modifier, active: Boolean = false,
) {
    var open by remember { mutableStateOf(false) }
    val e = Eagle.colors
    val primary = MaterialTheme.colorScheme.primary
    val shape = RoundedCornerShape(50)
    Box(modifier) {
        Row(
            Modifier.clip(shape).background(if (active) primary.copy(alpha = 0.15f) else e.chip)
                .border(1.dp, if (active) primary else e.border, shape).clickable { open = true }
                .padding(start = 12.dp, end = 6.dp, top = 6.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(if (label.isEmpty()) value else "$label: $value", style = MaterialTheme.typography.labelLarge,
                color = if (active) primary else MaterialTheme.colorScheme.onSurface, maxLines = 1)
            Icon(Icons.Filled.ArrowDropDown, null, Modifier.size(20.dp))
        }
        if (open && options.size <= SEARCHABLE_FROM) DropdownMenu(true, { open = false }) {
            options.forEach { (v, text) -> DropdownMenuItem({ Text(text) }, { open = false; onSelect(v) }) }
        }
    }
    if (open && options.size > SEARCHABLE_FROM) PickerDialog(label.ifEmpty { "Choose" }, options, { it == options.firstOrNull { o -> o.second == value }?.first }, multi = false,
        onToggle = { open = false; onSelect(it) }, onDismiss = { open = false })
}
