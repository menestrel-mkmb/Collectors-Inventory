package com.collector.inventory.ui.catalog

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.collector.inventory.domain.filters.FilterSpec
import com.collector.inventory.domain.model.FieldDefinition
import com.collector.inventory.domain.model.FieldType
import com.collector.inventory.domain.model.SelectOption
import com.collector.inventory.domain.model.Tag
import com.collector.inventory.ui.components.CollectorTextField
import com.collector.inventory.ui.components.DateField
import com.collector.inventory.ui.components.ErrorBanner
import com.collector.inventory.ui.components.GhostButton
import com.collector.inventory.ui.components.PrimaryButton
import com.collector.inventory.ui.components.SecondaryButton
import com.collector.inventory.ui.components.SelectField
import com.collector.inventory.ui.components.displayToIsoDate
import com.collector.inventory.ui.components.isoToDisplayDate
import com.collector.inventory.ui.theme.LocalLayoutClass
import com.collector.inventory.ui.theme.LayoutClass
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonPrimitive
import java.math.BigDecimal

private data class FilterDraft(
    val fieldId: Int?,
    val op: String,
    val text: String = "",
    val items: List<String> = emptyList(),
)

private fun opsFor(fieldType: FieldType): List<String> = when (fieldType) {
    FieldType.TEXT, FieldType.TEXTAREA, FieldType.URL -> listOf("eq", "contains", "in")
    FieldType.INTEGER, FieldType.DECIMAL, FieldType.DATE -> listOf("eq", "gte", "lte", "in")
    FieldType.BOOLEAN -> listOf("eq")
    FieldType.SELECT -> listOf("eq", "in")
    FieldType.TAGS -> listOf("contains")
}

fun opLabel(op: String): String = when (op) {
    "eq" -> "Igual"
    "contains" -> "Contém"
    "in" -> "Em lista"
    "gte" -> "Maior ou igual"
    "lte" -> "Menor ou igual"
    else -> op
}

private fun specToDraft(spec: FilterSpec, fields: List<FieldDefinition>): FilterDraft {
    val field = fields.firstOrNull { it.id == spec.fieldId }
    val type = field?.fieldType
    return if (spec.op == "in" && spec.value is JsonArray) {
        val items = spec.value.jsonArray.map { prim ->
            val raw = prim.jsonPrimitive.content
            if (type == FieldType.DATE && prim.jsonPrimitive.isString) isoToDisplayDate(raw) else raw
        }
        FilterDraft(spec.fieldId, "in", items = items)
    } else {
        val raw = (spec.value as? JsonPrimitive)?.content ?: ""
        val text = when {
            type == FieldType.DATE && spec.op != "contains" -> isoToDisplayDate(raw)
            else -> raw
        }
        FilterDraft(spec.fieldId, spec.op, text = text)
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun FilterDialog(
    fields: List<FieldDefinition>,
    allTags: List<Tag>,
    initialFilters: List<FilterSpec>,
    error: String?,
    onApply: (List<FilterSpec>) -> Unit,
    onDismiss: () -> Unit,
) {
    val layout = LocalLayoutClass.current
    val configuration = LocalConfiguration.current
    val fullScreen = layout == LayoutClass.Compact || layout == LayoutClass.CompactHeight || configuration.fontScale >= 1.5f
    val drafts = remember {
        mutableStateListOf<FilterDraft>().apply {
            addAll(initialFilters.map { specToDraft(it, fields) })
        }
    }
    var localError by remember { mutableStateOf<String?>(null) }

    fun applyDrafts() {
        localError = null
        val specs = mutableListOf<FilterSpec>()
        drafts.forEachIndexed { index, draft ->
            val field = fields.firstOrNull { it.id == draft.fieldId }
            if (field == null) {
                localError = "Filtro ${index + 1}: selecione um campo."
                return
            }
            fun fail(message: String): Nothing {
                localError = "Filtro ${index + 1}, campo ${field.name}: $message"
                throw IllegalArgumentException(message)
            }
            val value: JsonElement = try {
                if (draft.op == "in") {
                    if (draft.items.isEmpty()) fail("informe ao menos um valor.")
                    val values = draft.items.map { raw ->
                        when (field.fieldType) {
                            FieldType.TEXT, FieldType.TEXTAREA, FieldType.URL -> JsonPrimitive(raw)
                            FieldType.INTEGER -> JsonPrimitive(raw.trim().toIntOrNull() ?: fail("número inteiro inválido em \"$raw\"."))
                            FieldType.DECIMAL -> {
                                val parsed = runCatching { BigDecimal(raw.trim().replace(',', '.')) }.getOrNull()
                                    ?: fail("número decimal inválido em \"$raw\".")
                                JsonPrimitive(parsed)
                            }
                            FieldType.DATE -> {
                                val iso = displayToIsoDate(raw) ?: fail("data inválida em \"$raw\". Use dd/mm/aaaa.")
                                JsonPrimitive(iso)
                            }
                            FieldType.SELECT -> JsonPrimitive(raw)
                            else -> fail("operador não suportado para este tipo.")
                        }
                    }
                    JsonArray(values)
                } else {
                    when (field.fieldType) {
                        FieldType.TEXT, FieldType.TEXTAREA, FieldType.URL -> {
                            if (draft.op == "contains" && draft.text.isBlank()) fail("informe um texto não vazio.")
                            JsonPrimitive(if (draft.text.isBlank() && draft.op == "eq") draft.text else draft.text)
                        }
                        FieldType.INTEGER -> JsonPrimitive(draft.text.trim().toIntOrNull() ?: fail("informe um número inteiro."))
                        FieldType.DECIMAL -> {
                            val parsed = runCatching { BigDecimal(draft.text.trim().replace(',', '.')) }.getOrNull()
                                ?: fail("informe um número decimal.")
                            JsonPrimitive(parsed)
                        }
                        FieldType.DATE -> JsonPrimitive(displayToIsoDate(draft.text) ?: fail("informe uma data dd/mm/aaaa."))
                        FieldType.BOOLEAN -> JsonPrimitive(draft.text.toBooleanStrictOrNull() ?: fail("escolha Sim ou Não."))
                        FieldType.SELECT -> JsonPrimitive(draft.text)
                        FieldType.TAGS -> {
                            val id = draft.text.toIntOrNull() ?: fail("escolha uma tag.")
                            JsonPrimitive(id)
                        }
                    }
                }
            } catch (_: IllegalArgumentException) {
                return
            }
            specs += FilterSpec(field.id, draft.op, value)
        }
        onApply(specs)
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = !fullScreen),
    ) {
        Surface(
            shape = if (fullScreen) androidx.compose.foundation.shape.RoundedCornerShape(0.dp) else MaterialTheme.shapes.large,
            color = MaterialTheme.colorScheme.surface,
            modifier = (if (fullScreen) Modifier.fillMaxSize() else Modifier.widthIn(max = 640.dp).fillMaxWidth())
                .semantics { paneTitle = "Filtros" },
        ) {
            Column(
                modifier = Modifier
                    .then(if (fullScreen) Modifier.fillMaxSize().safeDrawingPadding().imePadding() else Modifier.imePadding().padding(20.dp)),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp)) {
                    Text(
                        "Filtros (${drafts.size})",
                        style = MaterialTheme.typography.titleLarge,
                        modifier = Modifier.weight(1f).semantics { heading() },
                    )
                    IconButton(onClick = onDismiss, modifier = Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp)) {
                        Icon(Icons.Default.Close, contentDescription = "Fechar filtros")
                    }
                }
                Column(
                    modifier = Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = if (fullScreen) 12.dp else 0.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    if (error != null) ErrorBanner(error)
                    if (localError != null) ErrorBanner(localError!!)
                    if (drafts.isEmpty()) {
                        Text(
                            "Nenhum filtro. Use o campo Nome na busca; os demais campos podem ser filtrados aqui.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    drafts.forEachIndexed { index, draft ->
                        FilterRow(
                            index = index,
                            draft = draft,
                            fields = fields,
                            allTags = allTags,
                            onChange = { drafts[index] = it },
                            onRemove = { drafts.removeAt(index) },
                        )
                    }
                    if (drafts.size < 20) {
                        SecondaryButton(
                            text = "Adicionar filtro",
                            onClick = {
                                val field = fields.firstOrNull()
                                if (field != null) {
                                    drafts.add(FilterDraft(field.id, opsFor(field.fieldType).first()))
                                }
                            },
                        )
                    }
                }
                val stackActions = fullScreen || configuration.screenWidthDp < 360 || configuration.fontScale >= 1.5f
                if (stackActions) {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        if (drafts.isNotEmpty()) {
                            GhostButton("Limpar filtros", onClick = { drafts.clear(); localError = null }, modifier = Modifier.fillMaxWidth())
                        }
                        SecondaryButton("Cancelar", onClick = onDismiss, modifier = Modifier.fillMaxWidth())
                        PrimaryButton("Aplicar", onClick = { applyDrafts() }, modifier = Modifier.fillMaxWidth())
                    }
                } else {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = if (fullScreen) 12.dp else 0.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        if (drafts.isNotEmpty()) {
                            GhostButton("Limpar filtros", onClick = { drafts.clear(); localError = null })
                        }
                        SecondaryButton("Cancelar", onClick = onDismiss, modifier = Modifier.weight(1f))
                        PrimaryButton("Aplicar", onClick = { applyDrafts() }, modifier = Modifier.weight(1f))
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun FilterRow(
    index: Int,
    draft: FilterDraft,
    fields: List<FieldDefinition>,
    allTags: List<Tag>,
    onChange: (FilterDraft) -> Unit,
    onRemove: () -> Unit,
) {
    val field = fields.firstOrNull { it.id == draft.fieldId }
    val ops = field?.let { opsFor(it.fieldType) } ?: emptyList()
    Surface(
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.background,
        border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Filtro ${index + 1}", style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                IconButton(onClick = onRemove, modifier = Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp)) {
                    Icon(Icons.Default.Close, contentDescription = "Remover filtro ${index + 1}")
                }
            }
            SelectField(
                label = "Campo",
                options = fields.map { SelectOption(it.id.toString(), it.name) },
                selectedId = draft.fieldId?.toString(),
                onSelect = { selected ->
                    val newField = fields.firstOrNull { it.id == selected.toIntOrNull() }
                    if (newField != null) {
                        onChange(FilterDraft(newField.id, opsFor(newField.fieldType).first()))
                    }
                },
            )
            if (field != null) {
                SelectField(
                    label = "Operador",
                    options = ops.map { SelectOption(it, opLabel(it)) },
                    selectedId = draft.op.takeIf { it in ops },
                    onSelect = { selected -> onChange(FilterDraft(field.id, selected)) },
                )
                FilterValueControl(field, draft, allTags, onChange)
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun FilterValueControl(
    field: FieldDefinition,
    draft: FilterDraft,
    allTags: List<Tag>,
    onChange: (FilterDraft) -> Unit,
) {
    val type = field.fieldType
    val op = draft.op
    if (op == "in") {
        when (type) {
            FieldType.SELECT -> {
                Text("Valores", style = MaterialTheme.typography.labelLarge)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    field.options.orEmpty().forEach { option ->
                        val selectedOption = option.id in draft.items
                        FilterChip(
                            selected = selectedOption,
                            shape = MaterialTheme.shapes.small,
                            onClick = {
                                val next = if (selectedOption) draft.items - option.id else draft.items + option.id
                                onChange(draft.copy(items = next))
                            },
                            label = { Text(option.label) },
                            leadingIcon = if (selectedOption) {
                                { Icon(Icons.Default.Check, contentDescription = null, modifier = Modifier.size(FilterChipDefaults.IconSize)) }
                            } else null,
                        )
                    }
                }
            }
            FieldType.TEXT, FieldType.TEXTAREA, FieldType.URL, FieldType.INTEGER, FieldType.DECIMAL, FieldType.DATE -> {
                var input by remember(draft.fieldId, draft.op) { mutableStateOf("") }
                if (type == FieldType.DATE) {
                    DateField(
                        value = input,
                        onValueChange = { input = it },
                        label = "Adicionar data",
                        optional = false,
                    )
                } else {
                    CollectorTextField(
                        value = input,
                        onValueChange = { input = it },
                        label = "Adicionar valor",
                        keyboardType = when (type) {
                            FieldType.INTEGER -> KeyboardType.Number
                            FieldType.DECIMAL -> KeyboardType.Decimal
                            else -> KeyboardType.Text
                        },
                        imeAction = androidx.compose.ui.text.input.ImeAction.Done,
                        onImeAction = {
                            if (input.isNotBlank()) {
                                onChange(draft.copy(items = draft.items + input.trim()))
                                input = ""
                            }
                        },
                    )
                }
                SecondaryButton(
                    text = "Adicionar à lista",
                    onClick = {
                        if (input.isNotBlank()) {
                            onChange(draft.copy(items = draft.items + input.trim()))
                            input = ""
                        }
                    },
                    enabled = input.isNotBlank(),
                )
                if (draft.items.isNotEmpty()) {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        draft.items.forEachIndexed { idx, item ->
                            FilterChip(
                                selected = true,
                                shape = MaterialTheme.shapes.small,
                                onClick = { onChange(draft.copy(items = draft.items.toMutableList().also { it.removeAt(idx) })) },
                                label = { Text(item, maxLines = 1) },
                                trailingIcon = { Icon(Icons.Default.Close, contentDescription = "Remover valor $item", modifier = Modifier.sizeIn(minWidth = 16.dp, minHeight = 16.dp)) },
                            )
                        }
                    }
                }
            }
            else -> Unit
        }
        return
    }
    when (type) {
        FieldType.TEXT, FieldType.TEXTAREA, FieldType.URL -> CollectorTextField(
            value = draft.text,
            onValueChange = { onChange(draft.copy(text = it)) },
            label = if (op == "contains") "Texto contido" else "Texto exato",
        )
        FieldType.INTEGER, FieldType.DECIMAL -> CollectorTextField(
            value = draft.text,
            onValueChange = { onChange(draft.copy(text = it)) },
            label = "Valor",
            keyboardType = if (type == FieldType.DECIMAL) KeyboardType.Decimal else KeyboardType.Number,
        )
        FieldType.DATE -> DateField(
            value = draft.text,
            onValueChange = { onChange(draft.copy(text = it)) },
            label = "Data",
            optional = false,
        )
        FieldType.BOOLEAN -> SelectField(
            label = "Valor",
            options = listOf(SelectOption("true", "Sim"), SelectOption("false", "Não")),
            selectedId = draft.text.ifEmpty { null },
            onSelect = { onChange(draft.copy(text = it)) },
        )
        FieldType.SELECT -> SelectField(
            label = "Opção",
            options = field.options.orEmpty(),
            selectedId = draft.text.ifEmpty { null },
            onSelect = { onChange(draft.copy(text = it)) },
        )
        FieldType.TAGS -> SelectField(
            label = "Tag",
            options = allTags.map { SelectOption(it.id.toString(), it.name) },
            selectedId = draft.text.ifEmpty { null },
            onSelect = { onChange(draft.copy(text = it)) },
        )
    }
}
