import { useEffect, useId, useState } from 'react';
import type { FieldDefinition, FilterCondition, FilterOp, Tag } from '../types';
import {
  OP_LABELS,
  isNameSystemField,
  opsForField,
  parseLocaleNumber,
  selectOptions,
} from '../lib/format';
import { Modal } from './Modal';

interface FilterDialogProps {
  open: boolean;
  onClose: () => void;
  fields: FieldDefinition[];
  filters: FilterCondition[];
  tags: Tag[];
  onApply: (filters: FilterCondition[]) => void;
}

type ErrorPart = 'field' | 'op' | 'value';

interface DraftRow {
  key: number;
  fieldId: number | '';
  op: FilterOp;
  value: string | string[];
  error?: string;
  errorPart?: ErrorPart;
}

let rowKeySeq = 1;
function nextRowKey(): number {
  const key = rowKeySeq;
  rowKeySeq += 1;
  return key;
}

function isRealDate(value: string): boolean {
  if (!/^\d{4}-\d{2}-\d{2}$/.test(value)) return false;
  const [y, m, d] = value.split('-').map(Number);
  const date = new Date(Date.UTC(y, m - 1, d));
  return date.getUTCFullYear() === y && date.getUTCMonth() === m - 1 && date.getUTCDate() === d;
}

function toDraft(
  row: DraftRow,
  fields: FieldDefinition[],
): FilterCondition | { error: string; part: ErrorPart } {
  if (row.fieldId === '') return { error: 'Escolha um campo.', part: 'field' };
  const field = fields.find((candidate) => candidate.id === row.fieldId);
  if (!field) return { error: 'Campo inválido.', part: 'field' };
  const allowOps = opsForField(field);
  if (!allowOps.includes(row.op)) {
    return { error: 'Operador inválido para este campo.', part: 'op' };
  }

  if (row.op === 'in') {
    if (field.fieldType === 'select') {
      const list = Array.isArray(row.value) ? row.value : [];
      if (list.length === 0) {
        return { error: 'Selecione ao menos uma opção.', part: 'value' };
      }
      return { fieldId: field.id, op: 'in', value: list };
    }
    const raw = typeof row.value === 'string' ? row.value : '';
    const parts = raw
      .split(',')
      .map((part) => part.trim())
      .filter((part) => part.length > 0);
    if (parts.length === 0) {
      return { error: 'Informe ao menos um valor separado por vírgula.', part: 'value' };
    }
    if (parts.length > 100) return { error: 'Máximo de 100 valores.', part: 'value' };
    if (field.fieldType === 'integer' || field.fieldType === 'decimal') {
      const numbers: number[] = [];
      for (const part of parts) {
        const parsed = parseLocaleNumber(part);
        if (parsed === null || (field.fieldType === 'integer' && !Number.isInteger(parsed))) {
          return { error: 'Informe números válidos separados por vírgula.', part: 'value' };
        }
        numbers.push(parsed);
      }
      return { fieldId: field.id, op: 'in', value: numbers };
    }
    if (field.fieldType === 'date') {
      if (parts.some((part) => !isRealDate(part))) {
        return { error: 'Informe datas válidas no formato AAAA-MM-DD.', part: 'value' };
      }
      return { fieldId: field.id, op: 'in', value: parts };
    }
    return { fieldId: field.id, op: 'in', value: parts };
  }

  const rawValue = typeof row.value === 'string' ? row.value : '';
  if (row.op === 'contains' && field.fieldType === 'tags') {
    const tagId = Number(rawValue);
    if (!Number.isInteger(tagId) || tagId <= 0) {
      return { error: 'Selecione uma tag.', part: 'value' };
    }
    return { fieldId: field.id, op: 'contains', value: tagId };
  }

  if (rawValue.trim() === '') return { error: 'Informe um valor.', part: 'value' };

  if (field.fieldType === 'boolean') {
    if (rawValue !== 'true' && rawValue !== 'false') {
      return { error: 'Escolha Sim ou Não.', part: 'value' };
    }
    return { fieldId: field.id, op: 'eq', value: rawValue === 'true' };
  }
  if (field.fieldType === 'integer' || field.fieldType === 'decimal') {
    const parsed = parseLocaleNumber(rawValue);
    if (parsed === null || (field.fieldType === 'integer' && !Number.isInteger(parsed))) {
      return { error: 'Informe um número válido.', part: 'value' };
    }
    return { fieldId: field.id, op: row.op, value: parsed };
  }
  if (field.fieldType === 'date') {
    if (!isRealDate(rawValue)) {
      return { error: 'Informe uma data válida (AAAA-MM-DD).', part: 'value' };
    }
    return { fieldId: field.id, op: row.op, value: rawValue };
  }
  if (field.fieldType === 'select') {
    const valid = selectOptions(field).some((option) => option.id === rawValue);
    if (!valid) return { error: 'Selecione uma opção válida.', part: 'value' };
    return { fieldId: field.id, op: row.op, value: rawValue };
  }
  return { fieldId: field.id, op: row.op, value: rawValue };
}

function fromFilter(filter: FilterCondition, fields: FieldDefinition[]): DraftRow {
  const field = fields.find((candidate) => candidate.id === filter.fieldId);
  let value: string | string[] = '';
  if (Array.isArray(filter.value)) {
    value = field?.fieldType === 'select' ? filter.value.map(String) : filter.value.join(', ');
  } else if (typeof filter.value === 'boolean') {
    value = filter.value ? 'true' : 'false';
  } else {
    value = String(filter.value ?? '');
  }
  return {
    key: nextRowKey(),
    fieldId: filter.fieldId,
    op: filter.op,
    value,
  };
}

export function FilterDialog({
  open,
  onClose,
  fields,
  filters,
  tags,
  onApply,
}: FilterDialogProps) {
  const baseId = useId();
  const filterableFields = fields.filter((field) => !isNameSystemField(field));
  const [rows, setRows] = useState<DraftRow[]>([]);
  const [formError, setFormError] = useState<string | null>(null);

  useEffect(() => {
    if (open) {
      setRows(filters.map((filter) => fromFilter(filter, filterableFields)));
      setFormError(null);
    }
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [open, filters]);

  const addRow = () => {
    if (rows.length >= 20) return;
    const defaultField = filterableFields[0];
    setRows((current) => [
      ...current,
      {
        key: nextRowKey(),
        fieldId: defaultField ? defaultField.id : '',
        op: defaultField ? opsForField(defaultField)[0] : 'eq',
        value: '',
      },
    ]);
  };

  const updateRow = (key: number, patch: Partial<DraftRow>) => {
    setRows((current) =>
      current.map((row) =>
        row.key === key ? { ...row, ...patch, error: undefined, errorPart: undefined } : row,
      ),
    );
  };

  const changeField = (row: DraftRow, rawFieldId: string) => {
    const fieldId = rawFieldId === '' ? '' : Number(rawFieldId);
    const field = filterableFields.find((candidate) => candidate.id === fieldId);
    updateRow(row.key, {
      fieldId,
      op: field ? opsForField(field)[0] : 'eq',
      value: field && opsForField(field)[0] === 'in' && field.fieldType === 'select' ? [] : '',
    });
  };

  const changeOp = (row: DraftRow, op: FilterOp) => {
    const field = filterableFields.find((candidate) => candidate.id === row.fieldId);
    const value =
      op === 'in' && field?.fieldType === 'select'
        ? []
        : typeof row.value === 'string'
          ? row.value
          : '';
    updateRow(row.key, { op, value });
  };

  const handleApply = () => {
    const converted: FilterCondition[] = [];
    const errors: Record<number, { error: string; errorPart: ErrorPart }> = {};
    let firstInvalidKey: number | null = null;
    let firstInvalidPart: ErrorPart = 'value';
    for (const row of rows) {
      const result = toDraft(row, filterableFields);
      if ('error' in result) {
        const field = filterableFields.find((candidate) => candidate.id === row.fieldId);
        const prefix = field ? `${field.name}: ` : '';
        errors[row.key] = { error: `${prefix}${result.error}`, errorPart: result.part };
        if (firstInvalidKey === null) {
          firstInvalidKey = row.key;
          firstInvalidPart = result.part;
        }
      } else {
        converted.push(result);
      }
    }
    if (Object.keys(errors).length > 0) {
      setRows((current) =>
        current.map((row) =>
          errors[row.key]
            ? { ...row, error: errors[row.key].error, errorPart: errors[row.key].errorPart }
            : row,
        ),
      );
      setFormError('Corrija os filtros destacados antes de aplicar.');
      window.setTimeout(() => {
        if (firstInvalidKey === null) return;
        const inputId = `${baseId}-${firstInvalidKey}`;
        const target =
          document.getElementById(`${inputId}-${firstInvalidPart}`) ??
          document.getElementById(`${inputId}-value`) ??
          document.getElementById(`${inputId}-field`);
        if (target) {
          if (typeof target.scrollIntoView === 'function') {
            target.scrollIntoView({ block: 'center' });
          }
          target.focus();
        }
      }, 0);
      return;
    }
    setFormError(null);
    onApply(converted);
    onClose();
  };

  return (
    <Modal
      open={open}
      onClose={onClose}
      title="Filtrar itens"
      description="Combine condições; todas precisam ser verdadeiras (E)."
      size="lg"
      footer={
        <>
          <button type="button" className="btn btn-ghost" onClick={onClose}>
            Cancelar
          </button>
          <button type="button" className="btn btn-primary" onClick={handleApply}>
            Aplicar filtros
          </button>
        </>
      }
    >
      {formError && (
        <div className="error-banner" role="alert">
          {formError}
        </div>
      )}
      {rows.length === 0 ? (
        <p className="muted">Nenhum filtro adicionado. Use “Adicionar filtro” para começar.</p>
      ) : (
        <div className="filter-rows">
          {rows.map((row, index) => {
            const field = filterableFields.find((candidate) => candidate.id === row.fieldId);
            const ops = field ? opsForField(field) : [];
            const inputId = `${baseId}-${row.key}`;
            return (
              <fieldset className="filter-row" key={row.key}>
                <legend className="sr-only">Filtro {index + 1}</legend>
                <div className="filter-control">
                  <label htmlFor={`${inputId}-field`}>Campo</label>
                  <select
                    id={`${inputId}-field`}
                    className="input"
                    value={row.fieldId === '' ? '' : String(row.fieldId)}
                    aria-invalid={row.errorPart === 'field' ? true : undefined}
                    aria-describedby={row.errorPart === 'field' ? `${inputId}-error` : undefined}
                    onChange={(event) => changeField(row, event.target.value)}
                  >
                    <option value="">Selecione…</option>
                    {filterableFields.map((candidate) => (
                      <option key={candidate.id} value={candidate.id}>
                        {candidate.name}
                      </option>
                    ))}
                  </select>
                </div>
                <div className="filter-control">
                  <label htmlFor={`${inputId}-op`}>Operador</label>
                  <select
                    id={`${inputId}-op`}
                    className="input"
                    value={row.op}
                    disabled={!field}
                    aria-invalid={row.errorPart === 'op' ? true : undefined}
                    aria-describedby={row.errorPart === 'op' ? `${inputId}-error` : undefined}
                    onChange={(event) => changeOp(row, event.target.value as FilterOp)}
                  >
                    {ops.map((op) => (
                      <option key={op} value={op}>
                        {OP_LABELS[op]}
                      </option>
                    ))}
                  </select>
                </div>
                <div className="filter-control filter-control-value">
                  <label htmlFor={`${inputId}-value`}>Valor</label>
                  {!field ? (
                    <input id={`${inputId}-value`} className="input" disabled placeholder="Escolha o campo" />
                  ) : row.op === 'in' && field.fieldType === 'select' ? (
                    <div
                      id={`${inputId}-value`}
                      tabIndex={-1}
                      className="checkbox-list"
                      role="group"
                      aria-label="Valores"
                      aria-invalid={row.errorPart === 'value' ? true : undefined}
                      aria-describedby={row.errorPart === 'value' ? `${inputId}-error` : undefined}
                    >
                      {selectOptions(field).map((option) => {
                        const selected = Array.isArray(row.value) ? row.value : [];
                        const checked = selected.includes(option.id);
                        return (
                          <label key={option.id} className="checkbox-option">
                            <input
                              type="checkbox"
                              checked={checked}
                              onChange={(event) =>
                                updateRow(row.key, {
                                  value: event.target.checked
                                    ? [...selected, option.id]
                                    : selected.filter((id) => id !== option.id),
                                })
                              }
                            />
                            <span>{option.label}</span>
                          </label>
                        );
                      })}
                    </div>
                  ) : row.op === 'contains' && field.fieldType === 'tags' ? (
                    <select
                      id={`${inputId}-value`}
                      className="input"
                      value={typeof row.value === 'string' ? row.value : ''}
                      aria-invalid={row.errorPart === 'value' ? true : undefined}
                      aria-describedby={row.errorPart === 'value' ? `${inputId}-error` : undefined}
                      onChange={(event) => updateRow(row.key, { value: event.target.value })}
                    >
                      <option value="">Selecione uma tag…</option>
                      {tags.map((tag) => (
                        <option key={tag.id} value={String(tag.id)}>
                          {tag.name}
                        </option>
                      ))}
                    </select>
                  ) : field.fieldType === 'boolean' ? (
                    <select
                      id={`${inputId}-value`}
                      className="input"
                      value={typeof row.value === 'string' ? row.value : ''}
                      aria-invalid={row.errorPart === 'value' ? true : undefined}
                      aria-describedby={row.errorPart === 'value' ? `${inputId}-error` : undefined}
                      onChange={(event) => updateRow(row.key, { value: event.target.value })}
                    >
                      <option value="">Selecione…</option>
                      <option value="true">Sim</option>
                      <option value="false">Não</option>
                    </select>
                  ) : field.fieldType === 'select' ? (
                    <select
                      id={`${inputId}-value`}
                      className="input"
                      value={typeof row.value === 'string' ? row.value : ''}
                      aria-invalid={row.errorPart === 'value' ? true : undefined}
                      aria-describedby={row.errorPart === 'value' ? `${inputId}-error` : undefined}
                      onChange={(event) => updateRow(row.key, { value: event.target.value })}
                    >
                      <option value="">Selecione…</option>
                      {selectOptions(field).map((option) => (
                        <option key={option.id} value={option.id}>
                          {option.label}
                        </option>
                      ))}
                    </select>
                  ) : field.fieldType === 'date' ? (
                    <input
                      id={`${inputId}-value`}
                      className="input"
                      type={row.op === 'in' ? 'text' : 'date'}
                      placeholder={row.op === 'in' ? 'AAAA-MM-DD, AAAA-MM-DD' : undefined}
                      value={typeof row.value === 'string' ? row.value : ''}
                      aria-invalid={row.errorPart === 'value' ? true : undefined}
                      aria-describedby={row.errorPart === 'value' ? `${inputId}-error` : undefined}
                      onChange={(event) => updateRow(row.key, { value: event.target.value })}
                    />
                  ) : (
                    <input
                      id={`${inputId}-value`}
                      className="input"
                      type="text"
                      inputMode={
                        field.fieldType === 'integer'
                          ? 'numeric'
                          : field.fieldType === 'decimal'
                            ? 'decimal'
                            : undefined
                      }
                      placeholder={
                        row.op === 'in' && field.fieldType !== 'tags'
                          ? 'valores separados por vírgula'
                          : undefined
                      }
                      value={typeof row.value === 'string' ? row.value : ''}
                      aria-invalid={row.errorPart === 'value' ? true : undefined}
                      aria-describedby={row.errorPart === 'value' ? `${inputId}-error` : undefined}
                      onChange={(event) => updateRow(row.key, { value: event.target.value })}
                    />
                  )}
                </div>
                <button
                  type="button"
                  className="icon-btn filter-remove"
                  aria-label={`Remover filtro ${index + 1}`}
                  onClick={() => setRows((current) => current.filter((item) => item.key !== row.key))}
                >
                  ×
                </button>
                {row.error && (
                  <p
                    id={`${inputId}-error`}
                    className="field-error filter-row-error"
                    role="alert"
                  >
                    {row.error}
                  </p>
                )}
              </fieldset>
            );
          })}
        </div>
      )}
      <div className="filter-dialog-actions">
        <button
          type="button"
          className="btn btn-secondary"
          onClick={addRow}
          disabled={rows.length >= 20 || filterableFields.length === 0}
        >
          Adicionar filtro
        </button>
        {rows.length > 0 && (
          <button type="button" className="btn btn-ghost" onClick={() => setRows([])}>
            Limpar filtros
          </button>
        )}
      </div>
    </Modal>
  );
}
