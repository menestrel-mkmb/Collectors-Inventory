package com.collector.inventory.ui.editor

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Checkbox
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.collector.inventory.domain.model.FieldDefinition
import com.collector.inventory.domain.model.FieldType
import com.collector.inventory.domain.model.SelectOption
import com.collector.inventory.domain.model.Tag
import com.collector.inventory.domain.service.FieldCreateInput
import com.collector.inventory.domain.service.FieldUpdateInput
import com.collector.inventory.domain.validation.isValidDateString
import com.collector.inventory.ui.components.BooleanField
import com.collector.inventory.ui.components.CollectorTextField
import com.collector.inventory.ui.components.DateField
import com.collector.inventory.ui.components.DiscardChangesDialog
import com.collector.inventory.ui.components.ErrorBanner
import com.collector.inventory.ui.components.GhostButton
import com.collector.inventory.ui.components.PrimaryButton
import com.collector.inventory.ui.components.SecondaryButton
import com.collector.inventory.ui.components.SelectField
import com.collector.inventory.ui.components.displayToIsoDate
import com.collector.inventory.ui.components.isoToDisplayDate
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import java.math.BigDecimal

fun fieldTypeLabel(type: FieldType): String = when (type) {
    FieldType.TEXT -> "Texto"
    FieldType.TEXTAREA -> "Texto longo"
    FieldType.INTEGER -> "Número inteiro"
    FieldType.DECIMAL -> "Número decimal"
    FieldType.DATE -> "Data"
    FieldType.BOOLEAN -> "Sim/Não"
    FieldType.SELECT -> "Seleção"
    FieldType.TAGS -> "Tags"
    FieldType.URL -> "URL"
}

private fun generateOptionId(existing: List<SelectOption>): String {
    val ids = existing.map { it.id }.toSet()
    var n = existing.size + 1
    while (true) {
        val candidate = "opcao_$n"
        if (candidate !in ids) return candidate
        n++
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun FieldEditorForm(
    existing: FieldDefinition?,
    allTags: List<Tag>,
    errors: Map<String, String>,
    generalError: String?,
    saving: Boolean,
    onSave: (FieldCreateInput?, FieldUpdateInput?) -> Unit,
    onCancel: () -> Unit,
    onDirtyChange: (Boolean) -> Unit,
) {
    val initialType = existing?.fieldType ?: FieldType.TEXT
    var name by remember(existing?.id) { mutableStateOf(existing?.name ?: "") }
    var typeWire by remember(existing?.id) { mutableStateOf(initialType.wire) }
    var required by remember(existing?.id) { mutableStateOf(existing?.required ?: false) }
    var positionText by remember(existing?.id) { mutableStateOf(existing?.position?.toString() ?: "") }
    val options = remember(existing?.id) {
        mutableStateListOf<SelectOption>().apply { addAll(existing?.options.orEmpty()) }
    }
    val initialDefault = existing?.defaultValue
    val initialDefaultText = when (initialType) {
        FieldType.DATE -> (initialDefault as? JsonPrimitive)?.takeIf { it.isString }?.content?.let { isoToDisplayDate(it) } ?: ""
        FieldType.TEXT, FieldType.TEXTAREA, FieldType.URL, FieldType.INTEGER, FieldType.DECIMAL ->
            (initialDefault as? JsonPrimitive)?.content ?: ""
        else -> ""
    }
    val initialDefaultBool = (initialDefault as? JsonPrimitive)?.takeIf { !it.isString }?.booleanOrNull
    val initialDefaultSelectId = (initialDefault as? JsonPrimitive)?.takeIf { it.isString }?.content
    val initialDefaultTagIds =
        (initialDefault as? JsonArray)?.mapNotNull { (it as? JsonPrimitive)?.takeIf { p -> !p.isString }?.content?.toIntOrNull() }.orEmpty()
    var defaultText by remember(existing?.id) { mutableStateOf(initialDefaultText) }
    var defaultBool by remember(existing?.id) { mutableStateOf(initialDefaultBool) }
    var defaultSelectId by remember(existing?.id) { mutableStateOf(initialDefaultSelectId) }
    var defaultTagIds by remember(existing?.id) { mutableStateOf(initialDefaultTagIds) }
    var localError by remember { mutableStateOf<String?>(null) }
    var showDiscard by remember { mutableStateOf(false) }

    fun snapshotOf(
        name: String, typeWire: String, required: Boolean, positionText: String,
        options: List<SelectOption>, defaultText: String, defaultBool: Boolean?,
        defaultSelectId: String?, defaultTagIds: List<Int>,
    ): String = listOf(
        name, typeWire, required.toString(), positionText, options.toString(),
        listOf(defaultText, defaultBool?.toString() ?: "", defaultSelectId ?: "", defaultTagIds.toString()).joinToString("|"),
    ).joinToString("|")
    val initialSnapshot = remember(existing?.id) {
        snapshotOf(
            existing?.name ?: "", initialType.wire, existing?.required ?: false,
            existing?.position?.toString() ?: "", existing?.options.orEmpty(),
            initialDefaultText, initialDefaultBool, initialDefaultSelectId, initialDefaultTagIds,
        )
    }
    val snapshot = snapshotOf(name, typeWire, required, positionText, options.toList(), defaultText, defaultBool, defaultSelectId, defaultTagIds)
    val isDirty = snapshot != initialSnapshot
    LaunchedEffect(isDirty) { onDirtyChange(isDirty) }
    DisposableEffect(Unit) { onDispose { onDirtyChange(false) } }

    val fieldType = FieldType.fromWire(typeWire) ?: FieldType.TEXT
    if (showDiscard) {
        DiscardChangesDialog(
            onContinueEditing = { showDiscard = false },
            onDiscard = { showDiscard = false; onCancel() },
        )
    }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.fillMaxWidth()) {
        if (generalError != null) ErrorBanner(generalError)
        if (localError != null) ErrorBanner(localError!!)
        CollectorTextField(
            value = name,
            onValueChange = { name = it },
            label = "Nome do campo",
            required = true,
            enabled = existing?.isSystem != true && !saving,
            error = errors["name"],
        )
        SelectField(
            label = "Tipo do campo",
            options = FieldType.entries.map { SelectOption(it.wire, fieldTypeLabel(it)) },
            selectedId = typeWire,
            onSelect = { selected ->
                typeWire = selected
                localError = null
                if (existing == null) {
                    defaultText = ""
                    defaultBool = null
                    defaultSelectId = null
                    defaultTagIds = emptyList()
                }
            },
            enabled = existing == null && !saving,
            error = errors["fieldType"],
        )
        if (existing != null) {
            Text(
                "O tipo do campo não pode ser alterado após a criação.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .sizeIn(minHeight = 48.dp)
                .clickable(enabled = existing?.isSystem != true && !saving, role = Role.Checkbox) { required = !required },
        ) {
            Checkbox(checked = required, onCheckedChange = { required = it }, enabled = existing?.isSystem != true && !saving)
            Text("Obrigatório")
        }
        CollectorTextField(
            value = positionText,
            onValueChange = { positionText = it.filter { ch -> ch.isDigit() } },
            label = "Posição (vazio = final)",
            keyboardType = KeyboardType.Number,
            enabled = !saving,
            error = errors["position"],
        )
        if (fieldType == FieldType.SELECT) {
            Text("Opções", style = MaterialTheme.typography.titleSmall)
            if (errors["options"] != null) {
                Text(errors["options"]!!, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
            }
            options.forEachIndexed { index, option ->
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    CollectorTextField(
                        value = option.label,
                        onValueChange = { label -> options[index] = option.copy(label = label) },
                        label = "Opção ${index + 1}",
                        enabled = !saving,
                        modifier = Modifier.weight(1f),
                    )
                    IconButton(
                        onClick = { options.removeAt(index) },
                        enabled = !saving,
                        modifier = Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp),
                    ) {
                        Icon(Icons.Default.Close, contentDescription = "Remover opção ${option.label.ifBlank { "sem nome" }}")
                    }
                }
            }
            SecondaryButton(
                text = "Adicionar opção",
                onClick = { options.add(SelectOption(generateOptionId(options), "Nova opção")) },
                enabled = !saving && options.size < 200,
            )
        }

        Text("Valor padrão (opcional)", style = MaterialTheme.typography.titleSmall)
        when (fieldType) {
            FieldType.TEXT, FieldType.TEXTAREA, FieldType.URL -> CollectorTextField(
                value = defaultText,
                onValueChange = { defaultText = it },
                label = "Valor padrão",
                singleLine = fieldType != FieldType.TEXTAREA,
                enabled = !saving,
                error = errors["defaultValue"],
            )
            FieldType.INTEGER, FieldType.DECIMAL -> CollectorTextField(
                value = defaultText,
                onValueChange = { defaultText = it },
                label = "Valor padrão",
                keyboardType = if (fieldType == FieldType.DECIMAL) KeyboardType.Decimal else KeyboardType.Number,
                enabled = !saving,
                error = errors["defaultValue"],
            )
            FieldType.DATE -> DateField(
                value = defaultText,
                onValueChange = { defaultText = it },
                label = "Valor padrão",
                required = false,
                optional = true,
                enabled = !saving,
                error = errors["defaultValue"],
            )
            FieldType.BOOLEAN -> BooleanField(
                label = "Valor padrão",
                value = defaultBool,
                onValueChange = { defaultBool = it },
                optional = true,
                error = errors["defaultValue"],
            )
            FieldType.SELECT -> Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                SelectField(
                    label = "Valor padrão",
                    options = options,
                    selectedId = defaultSelectId,
                    onSelect = { defaultSelectId = it },
                    enabled = !saving,
                    error = errors["defaultValue"],
                )
                if (defaultSelectId != null) {
                    GhostButton("Sem valor padrão", onClick = { defaultSelectId = null }, enabled = !saving)
                }
            }
            FieldType.TAGS -> Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                if (allTags.isEmpty()) {
                    Text("Nenhuma tag criada ainda.", style = MaterialTheme.typography.bodySmall)
                } else {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        allTags.forEach { tag ->
                            val selectedTag = tag.id in defaultTagIds
                            FilterChip(
                                selected = selectedTag,
                                onClick = {
                                    defaultTagIds = if (selectedTag) defaultTagIds - tag.id else defaultTagIds + tag.id
                                },
                                label = { Text(tag.name) },
                                leadingIcon = if (selectedTag) {
                                    { Icon(Icons.Default.Check, contentDescription = null, modifier = Modifier.size(FilterChipDefaults.IconSize)) }
                                } else null,
                                enabled = !saving,
                            )
                        }
                    }
                }
                if (defaultTagIds.isNotEmpty()) {
                    GhostButton("Sem valor padrão", onClick = { defaultTagIds = emptyList() }, enabled = !saving)
                }
                if (errors["defaultValue"] != null) {
                    Text(errors["defaultValue"]!!, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                }
            }
        }

        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            SecondaryButton(
                text = "Cancelar",
                onClick = { if (isDirty) showDiscard = true else onCancel() },
                enabled = !saving,
            )
            PrimaryButton(
                text = if (saving) "Salvando…" else "Salvar campo",
                onClick = {
                    localError = null
                    val parsedPosition = positionText.trim().takeIf { it.isNotEmpty() }?.toIntOrNull()
                    if (positionText.trim().isNotEmpty() && parsedPosition == null) {
                        localError = "Posição inválida."
                        return@PrimaryButton
                    }
                    val defaultElement: JsonElement? = when (fieldType) {
                        FieldType.TEXT, FieldType.TEXTAREA, FieldType.URL -> defaultText.takeIf { it.isNotEmpty() }?.let { JsonPrimitive(it) }
                        FieldType.INTEGER -> {
                            if (defaultText.isBlank()) null else {
                                val parsed = defaultText.trim().toIntOrNull()
                                if (parsed == null) { localError = "Valor padrão inteiro inválido."; return@PrimaryButton }
                                JsonPrimitive(parsed)
                            }
                        }
                        FieldType.DECIMAL -> {
                            if (defaultText.isBlank()) null else {
                                val parsed = runCatching { BigDecimal(defaultText.trim().replace(',', '.')) }.getOrNull()
                                if (parsed == null) { localError = "Valor padrão decimal inválido."; return@PrimaryButton }
                                JsonPrimitive(parsed)
                            }
                        }
                        FieldType.DATE -> {
                            if (defaultText.isBlank()) null else {
                                val iso = displayToIsoDate(defaultText)
                                if (iso == null || !isValidDateString(iso)) { localError = "Data padrão inválida (use dd/mm/aaaa)."; return@PrimaryButton }
                                JsonPrimitive(iso)
                            }
                        }
                        FieldType.BOOLEAN -> defaultBool?.let { JsonPrimitive(it) }
                        FieldType.SELECT -> defaultSelectId?.takeIf { it.isNotEmpty() }?.let { JsonPrimitive(it) }
                        FieldType.TAGS -> defaultTagIds.takeIf { it.isNotEmpty() }?.let { ids -> JsonArray(ids.map { JsonPrimitive(it) }) }
                    }
                    if (existing == null) {
                        onSave(
                            FieldCreateInput(
                                name = name,
                                fieldType = fieldType,
                                required = required,
                                options = if (fieldType == FieldType.SELECT) options.toList() else null,
                                defaultValue = defaultElement,
                                position = parsedPosition,
                            ),
                            null,
                        )
                    } else {
                        onSave(
                            null,
                            FieldUpdateInput(
                                name = name,
                                fieldType = fieldType,
                                required = required,
                                options = if (fieldType == FieldType.SELECT) options.toList() else null,
                                optionsProvided = fieldType == FieldType.SELECT,
                                defaultValue = defaultElement,
                                defaultValueProvided = true,
                                position = parsedPosition,
                            ),
                        )
                    }
                },
                enabled = !saving,
                loading = saving,
            )
        }
    }
}

