package com.collector.inventory.ui.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuAnchorType
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.error
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.collector.inventory.domain.model.SelectOption
import com.collector.inventory.domain.model.Tag
import com.collector.inventory.domain.validation.Normalization
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.time.format.DateTimeParseException
import java.time.format.ResolverStyle

private val DISPLAY_DATE = DateTimeFormatter.ofPattern("dd/MM/uuuu").withResolverStyle(ResolverStyle.STRICT)
private val ISO_DATE = DateTimeFormatter.ofPattern("uuuu-MM-dd").withResolverStyle(ResolverStyle.STRICT)

fun isoToDisplayDate(iso: String): String = runCatching {
    LocalDate.parse(iso, ISO_DATE).format(DISPLAY_DATE)
}.getOrDefault(iso)

fun displayToIsoDate(display: String): String? = runCatching {
    LocalDate.parse(display.trim(), DISPLAY_DATE).format(ISO_DATE)
}.getOrNull()

fun isValidDisplayDate(display: String): Boolean = displayToIsoDate(display) != null

@Composable
fun CollectorTextField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    error: String? = null,
    hint: String? = null,
    required: Boolean = false,
    enabled: Boolean = true,
    singleLine: Boolean = true,
    keyboardType: KeyboardType = KeyboardType.Text,
    imeAction: ImeAction = ImeAction.Next,
    onImeAction: (() -> Unit)? = null,
    focusRequester: FocusRequester? = null,
    trailingIcon: (@Composable () -> Unit)? = null,
) {
    val supportText = error ?: when {
        hint != null && required -> "Obrigatório · $hint"
        hint != null -> hint
        required -> "Obrigatório"
        else -> null
    }
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        label = { Text(label) },
        isError = error != null,
        supportingText = supportText?.let { { Text(it) } },
        enabled = enabled,
        singleLine = singleLine,
        keyboardOptions = KeyboardOptions(keyboardType = keyboardType, imeAction = imeAction),
        keyboardActions = KeyboardActions(onDone = { onImeAction?.invoke() }, onNext = { onImeAction?.invoke() }),
        trailingIcon = trailingIcon,
        shape = MaterialTheme.shapes.small,
        modifier = modifier
            .fillMaxWidth()
            .then(if (focusRequester != null) Modifier.focusRequester(focusRequester) else Modifier)
            .semantics { if (error != null) error(error) },
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DateField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    error: String? = null,
    required: Boolean = false,
    optional: Boolean = true,
    enabled: Boolean = true,
    focusRequester: FocusRequester? = null,
) {
    var showPicker by remember { mutableStateOf(false) }
    Column(modifier = modifier.fillMaxWidth()) {
        CollectorTextField(
            value = value,
            onValueChange = { onValueChange(it.take(10)) },
            label = label,
            error = error,
            hint = "dd/mm/aaaa",
            required = required,
            enabled = enabled,
            singleLine = true,
            keyboardType = KeyboardType.Number,
            imeAction = ImeAction.Next,
            focusRequester = focusRequester,
            trailingIcon = {
                IconButton(
                    onClick = { showPicker = true },
                    enabled = enabled,
                    modifier = Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp),
                ) {
                    Icon(Icons.Default.DateRange, contentDescription = "Escolher data de $label")
                }
            },
        )
        if (optional && value.isNotBlank()) {
            TextButton(onClick = { onValueChange("") }, enabled = enabled, modifier = Modifier.sizeIn(minHeight = 48.dp)) {
                Text("Limpar data")
            }
        }
    }
    if (showPicker) {
        val initialIso = displayToIsoDate(value)
        val initialMillis = initialIso?.let {
            runCatching { LocalDate.parse(it, ISO_DATE).atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli() }.getOrNull()
        }
        val state = rememberDatePickerState(initialSelectedDateMillis = initialMillis)
        DatePickerDialog(
            onDismissRequest = { showPicker = false },
            confirmButton = {
                TextButton(onClick = {
                    val millis = state.selectedDateMillis
                    if (millis != null) {
                        val date = Instant.ofEpochMilli(millis).atZone(ZoneOffset.UTC).toLocalDate()
                        onValueChange(date.format(DISPLAY_DATE))
                    }
                    showPicker = false
                }) { Text("OK") }
            },
            dismissButton = {
                TextButton(onClick = { showPicker = false }) { Text("Cancelar") }
            },
        ) {
            DatePicker(state = state)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SelectField(
    label: String,
    options: List<SelectOption>,
    selectedId: String?,
    onSelect: (String) -> Unit,
    modifier: Modifier = Modifier,
    error: String? = null,
    required: Boolean = false,
    enabled: Boolean = true,
) {
    var expanded by remember { mutableStateOf(false) }
    val selectedLabel = options.firstOrNull { it.id == selectedId }?.label ?: ""
    val supportText = error ?: if (required) "Obrigatório" else null
    ExposedDropdownMenuBox(
        expanded = expanded,
        onExpandedChange = { if (enabled) expanded = !expanded },
        modifier = modifier.fillMaxWidth(),
    ) {
        OutlinedTextField(
            value = selectedLabel,
            onValueChange = {},
            readOnly = true,
            enabled = enabled,
            label = { Text(label) },
            isError = error != null,
            supportingText = supportText?.let { { Text(it) } },
            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = expanded) },
            shape = MaterialTheme.shapes.small,
            modifier = Modifier
                .menuAnchor(ExposedDropdownMenuAnchorType.PrimaryNotEditable)
                .fillMaxWidth()
                .semantics { if (error != null) error(error) },
        )
        DropdownMenu(
            expanded = expanded && enabled,
            onDismissRequest = { expanded = false },
            modifier = Modifier.exposedDropdownSize(),
        ) {
            options.forEach { option ->
                DropdownMenuItem(
                    text = { Text(option.label) },
                    onClick = {
                        onSelect(option.id)
                        expanded = false
                    },
                    modifier = Modifier.sizeIn(minHeight = 48.dp),
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun BooleanField(
    label: String,
    value: Boolean?,
    onValueChange: (Boolean?) -> Unit,
    optional: Boolean,
    modifier: Modifier = Modifier,
    error: String? = null,
    focusRequester: FocusRequester? = null,
) {
    Column(modifier = modifier.fillMaxWidth().semantics { if (error != null) error(error) }) {
        Text(
            text = if (error != null) "$label — $error" else label,
            style = MaterialTheme.typography.bodyMedium,
            color = if (error != null) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
        )
        FlowRow(
            modifier = Modifier.selectableGroup(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (optional) {
                OptionRadio(
                    fieldLabel = label,
                    label = "Não informado",
                    selected = value == null,
                    error = error,
                    modifier = if (focusRequester != null) Modifier.focusRequester(focusRequester) else Modifier,
                ) { onValueChange(null) }
            }
            OptionRadio(
                fieldLabel = label,
                label = "Sim",
                selected = value == true,
                error = error,
                modifier = if (!optional && focusRequester != null) Modifier.focusRequester(focusRequester) else Modifier,
            ) { onValueChange(true) }
            OptionRadio(fieldLabel = label, label = "Não", selected = value == false, error = error) { onValueChange(false) }
        }
    }
}

@Composable
private fun OptionRadio(
    fieldLabel: String,
    label: String,
    selected: Boolean,
    error: String?,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
            .sizeIn(minHeight = 48.dp)
            .selectable(selected = selected, onClick = onClick, role = Role.RadioButton)
            .semantics {
                contentDescription = "$fieldLabel: $label"
                if (error != null) error(error)
            }
            .padding(end = 8.dp),
    ) {
        RadioButton(selected = selected, onClick = null)
        Text(label, style = MaterialTheme.typography.bodyMedium)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TagsField(
    label: String,
    selectedIds: List<Int>,
    allTags: List<Tag>,
    query: String,
    onQueryChange: (String) -> Unit,
    onAddTag: (Int) -> Unit,
    onCreateTag: (String) -> Unit,
    onRemoveTag: (Int) -> Unit,
    modifier: Modifier = Modifier,
    error: String? = null,
    required: Boolean = false,
    enabled: Boolean = true,
    focusRequester: FocusRequester? = null,
) {
    var focused by remember { mutableStateOf(false) }
    val selectedTags = selectedIds.mapNotNull { id -> allTags.firstOrNull { it.id == id } ?: Tag(id, "Tag #$id") }
    val normalizedQuery = Normalization.search(query.trim())
    val suggestions = allTags.filter { tag ->
        tag.id !in selectedIds && (normalizedQuery.isEmpty() || Normalization.search(tag.name).contains(normalizedQuery))
    }.take(8)
    val exact = allTags.any { Normalization.key(it.name) == Normalization.key(query) }
    val canCreate = query.trim().isNotEmpty() && !exact
    Column(modifier = modifier.fillMaxWidth()) {
        Text(
            text = if (required) "$label (obrigatório)" else label,
            style = MaterialTheme.typography.bodyMedium,
            color = if (error != null) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
        )
        if (selectedTags.isNotEmpty()) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                selectedTags.forEach { tag ->
                    Surface(
                        shape = MaterialTheme.shapes.small,
                        color = MaterialTheme.colorScheme.primaryContainer,
                        contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.padding(vertical = 4.dp),
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(tag.name, modifier = Modifier.padding(start = 12.dp), style = MaterialTheme.typography.bodyMedium)
                            IconButton(
                                onClick = { onRemoveTag(tag.id) },
                                enabled = enabled,
                                modifier = Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp),
                            ) {
                                Icon(Icons.Default.Close, contentDescription = "Remover tag ${tag.name}")
                            }
                        }
                    }
                }
            }
        }
        Box {
            OutlinedTextField(
                value = query,
                onValueChange = onQueryChange,
                enabled = enabled,
                singleLine = true,
                label = { Text("Adicionar tag") },
                isError = error != null,
                supportingText = error?.let { { Text(it) } },
                shape = MaterialTheme.shapes.small,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = {
                    if (query.trim().isNotEmpty()) {
                        val match = allTags.firstOrNull { Normalization.key(it.name) == Normalization.key(query) }
                        if (match != null && match.id !in selectedIds) onAddTag(match.id)
                        else if (match == null) onCreateTag(query)
                        onQueryChange("")
                    }
                }),
                modifier = Modifier
                    .fillMaxWidth()
                    .then(if (focusRequester != null) Modifier.focusRequester(focusRequester) else Modifier)
                    .onFocusChanged { focused = it.isFocused }
                    .onPreviewKeyEvent { event ->
                        if (event.type == KeyEventType.KeyDown && event.key == Key.Backspace && query.isEmpty() && selectedIds.isNotEmpty()) {
                            onRemoveTag(selectedIds.last())
                            true
                        } else false
                    }
                    .semantics { if (error != null) error(error) },
            )
            DropdownMenu(
                expanded = focused && (suggestions.isNotEmpty() || canCreate),
                onDismissRequest = { focused = false },
            ) {
                suggestions.forEach { tag ->
                    DropdownMenuItem(
                        text = { Text(tag.name) },
                        onClick = {
                            onAddTag(tag.id)
                            onQueryChange("")
                        },
                        modifier = Modifier.sizeIn(minHeight = 48.dp),
                    )
                }
                if (canCreate) {
                    DropdownMenuItem(
                        text = { Text("Criar tag \"${query.trim()}\"") },
                        onClick = {
                            val name = query.trim()
                            onQueryChange("")
                            onCreateTag(name)
                        },
                        modifier = Modifier.sizeIn(minHeight = 48.dp),
                    )
                }
            }
        }
    }
}
