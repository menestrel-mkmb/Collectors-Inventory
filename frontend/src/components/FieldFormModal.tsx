import { FormEvent, useEffect, useState } from 'react';
import { api, errorFieldMap, errorMessage } from '../api/client';
import type { FieldDefinition, FieldType, SelectOption } from '../types';
import {
  FIELD_TYPE_HINTS,
  FIELD_TYPE_LABELS,
  FIELD_TYPE_OPTIONS,
  generateOptionId,
  parseLocaleNumber,
} from '../lib/format';
import { Modal } from './Modal';

interface FieldFormModalProps {
  open: boolean;
  mode: 'create' | 'edit';
  typeId: number;
  field: FieldDefinition | null;
  onClose: () => void;
  onSaved: () => void;
}

interface OptionDraft {
  key: number;
  id: string;
  label: string;
}

let optionKeySeq = 1;

export function FieldFormModal({
  open,
  mode,
  typeId,
  field,
  onClose,
  onSaved,
}: FieldFormModalProps) {
  const [name, setName] = useState('');
  const [fieldType, setFieldType] = useState<FieldType>('text');
  const [required, setRequired] = useState(false);
  const [options, setOptions] = useState<OptionDraft[]>([]);
  const [defaultValue, setDefaultValue] = useState('');
  const [errors, setErrors] = useState<Record<string, string>>({});
  const [formError, setFormError] = useState<string | null>(null);
  const [saving, setSaving] = useState(false);
  const [dirty, setDirty] = useState(false);

  const isEdit = mode === 'edit' && field !== null;
  const isSystem = Boolean(field?.isSystem);
  const isNameSystem =
    isEdit && (field?.systemKey === 'name' || (field?.isSystem && field?.fieldType === 'text'));
  const effectiveType: FieldType = isEdit && field ? field.fieldType : fieldType;

  useEffect(() => {
    if (!open) return;
    setDirty(false);
    setErrors({});
    setFormError(null);
    if (mode === 'edit' && field) {
      setName(field.name);
      setFieldType(field.fieldType);
      setRequired(field.required);
      const opts = Array.isArray(field.options) ? field.options : [];
      setOptions(opts.map((option) => ({ key: optionKeySeq++, id: option.id, label: option.label })));
      const def = field.defaultValue;
      if (def === null || def === undefined) setDefaultValue('');
      else if (typeof def === 'boolean') setDefaultValue(def ? 'true' : 'false');
      else setDefaultValue(String(def));
    } else {
      setName('');
      setFieldType('text');
      setRequired(false);
      setOptions([]);
      setDefaultValue('');
    }
  }, [open, mode, field]);

  const changeType = (next: FieldType) => {
    setDirty(true);
    setFieldType(next);
    setErrors({});
    setDefaultValue('');
    setOptions(
      next === 'select'
        ? [{ key: optionKeySeq++, id: generateOptionId('opcao', []), label: '' }]
        : [],
    );
  };

  const addOption = () => {
    setDirty(true);
    setOptions((current) => [
      ...current,
      {
        key: optionKeySeq++,
        id: generateOptionId('opcao', current.map((option) => option.id)),
        label: '',
      },
    ]);
  };

  const updateOption = (key: number, label: string) => {
    setDirty(true);
    setOptions((current) =>
      current.map((option) => (option.key === key ? { ...option, label } : option)),
    );
  };

  const removeOption = (key: number) => {
    setDirty(true);
    setOptions((current) => {
      const removed = current.find((option) => option.key === key);
      if (removed && defaultValue === removed.id) setDefaultValue('');
      return current.filter((option) => option.key !== key);
    });
  };

  const buildDefaultValue = (): { ok: true; value: unknown } | { ok: false; message: string } => {
    const raw = defaultValue;
    if (effectiveType === 'tags') return { ok: true, value: null };
    if (raw === '') return { ok: true, value: null };
    if (effectiveType === 'boolean') {
      if (raw === 'true') return { ok: true, value: true };
      if (raw === 'false') return { ok: true, value: false };
      return { ok: false, message: 'Escolha um valor padrão válido.' };
    }
    if (effectiveType === 'integer' || effectiveType === 'decimal') {
      const parsed = parseLocaleNumber(raw);
      if (parsed === null || (effectiveType === 'integer' && !Number.isInteger(parsed))) {
        return { ok: false, message: 'Informe um número válido para o valor padrão.' };
      }
      return { ok: true, value: parsed };
    }
    if (effectiveType === 'select') {
      if (!options.some((option) => option.id === raw)) {
        return { ok: false, message: 'Escolha uma opção válida como valor padrão.' };
      }
      return { ok: true, value: raw };
    }
    if (effectiveType === 'date') {
      if (!/^\d{4}-\d{2}-\d{2}$/.test(raw)) {
        return { ok: false, message: 'Informe uma data válida (AAAA-MM-DD).' };
      }
      return { ok: true, value: raw };
    }
    return { ok: true, value: effectiveType === 'textarea' ? raw : raw.trim() };
  };

  const handleSubmit = async (event: FormEvent) => {
    event.preventDefault();
    const nextErrors: Record<string, string> = {};
    if (!isEdit) {
      if (name.trim() === '') nextErrors.name = 'Informe o nome do campo.';
      else if (name.trim().length > 100) nextErrors.name = 'Use até 100 caracteres.';
    } else if (!isNameSystem && !isSystem && name.trim() === '') {
      nextErrors.name = 'Informe o nome do campo.';
    }
    let normalizedOptions: SelectOption[] | null = null;
    if (effectiveType === 'select') {
      const seen = new Set<string>();
      const cleaned: SelectOption[] = [];
      if (options.length === 0) {
        nextErrors.options = 'Adicione ao menos uma opção.';
      }
      for (const option of options) {
        const label = option.label.trim();
        if (label === '') {
          nextErrors.options = 'Todas as opções precisam de um rótulo.';
          break;
        }
        if (label.length > 120) {
          nextErrors.options = 'Rótulo de opção excede 120 caracteres.';
          break;
        }
        if (seen.has(option.id)) {
          nextErrors.options = 'Há opções com id duplicado.';
          break;
        }
        seen.add(option.id);
        cleaned.push({ id: option.id, label });
      }
      normalizedOptions = cleaned;
    }
    const parsedDefault = buildDefaultValue();
    if (!parsedDefault.ok) {
      nextErrors.defaultValue = parsedDefault.message;
    }
    if (Object.keys(nextErrors).length > 0) {
      setErrors(nextErrors);
      setFormError(null);
      return;
    }

    setSaving(true);
    setFormError(null);
    setErrors({});
    try {
      if (isEdit && field) {
        const payload: {
          name?: string;
          required?: boolean;
          options?: SelectOption[];
          defaultValue?: unknown;
        } = {
          defaultValue: parsedDefault.ok ? parsedDefault.value : null,
        };
        if (!isSystem) {
          payload.name = name.trim();
          payload.required = required;
        }
        if (effectiveType === 'select') payload.options = normalizedOptions ?? [];
        await api.updateField(typeId, field.id, payload);
      } else {
        const payload: {
          name: string;
          fieldType: FieldType;
          required: boolean;
          options?: SelectOption[];
          defaultValue?: unknown;
        } = {
          name: name.trim(),
          fieldType,
          required,
          defaultValue: parsedDefault.ok ? parsedDefault.value : null,
        };
        if (fieldType === 'select') payload.options = normalizedOptions ?? [];
        await api.createField(typeId, payload);
      }
      onSaved();
    } catch (error) {
      const mapped = errorFieldMap(error);
      setErrors(mapped);
      setFormError(Object.keys(mapped).length === 0 ? errorMessage(error) : null);
    } finally {
      setSaving(false);
    }
  };

  const selectableOptions =
    effectiveType === 'select'
      ? options.filter((option) => option.label.trim() !== '')
      : [];

  return (
    <Modal
      open={open}
      onClose={() => {
        if (!saving) onClose();
      }}
      title={isEdit ? `Editar campo: ${field?.name ?? ''}` : 'Novo campo'}
      description={
        isSystem
          ? 'Campo de sistema: nome, tipo e obrigatoriedade são fixos. Você pode ajustar opções, valor padrão e posição.'
          : undefined
      }
      size="lg"
      preventDismiss={dirty}
      footer={
        <>
          <button
            type="button"
            className="btn btn-secondary"
            onClick={onClose}
            disabled={saving}
          >
            Cancelar
          </button>
          <button type="submit" form="field-form" className="btn btn-primary" disabled={saving}>
            {saving ? 'Salvando…' : 'Salvar campo'}
          </button>
        </>
      }
    >
      <form id="field-form" onSubmit={handleSubmit} noValidate>
        {formError && (
          <div className="error-banner" role="alert">
            {formError}
          </div>
        )}
        <div className="form-grid-2">
          <div className={`field ${errors.name ? 'has-error' : ''}`}>
            <label htmlFor="field-name" className="field-label">
              Nome do campo <span aria-hidden="true">*</span>
              <span className="sr-only"> (obrigatório)</span>
            </label>
            <input
              id="field-name"
              className="input"
              value={name}
              disabled={isSystem}
              data-autofocus={!isSystem ? true : undefined}
              aria-invalid={errors.name ? true : undefined}
              aria-describedby={errors.name ? 'field-name-error' : undefined}
              onChange={(event) => {
                setDirty(true);
                setName(event.target.value);
              }}
            />
            {errors.name && (
              <p id="field-name-error" className="field-error" role="alert">
                {errors.name}
              </p>
            )}
          </div>
          <div className={`field ${errors.fieldType ? 'has-error' : ''}`}>
            <label htmlFor="field-type" className="field-label">
              Tipo do campo
            </label>
            <select
              id="field-type"
              className="input"
              value={effectiveType}
              disabled={isEdit}
              onChange={(event) => changeType(event.target.value as FieldType)}
            >
              {FIELD_TYPE_OPTIONS.map((option) => (
                <option key={option.value} value={option.value}>
                  {option.label}
                </option>
              ))}
            </select>
            <p className="field-hint">
              {isEdit
                ? 'O tipo não pode ser alterado depois de criado.'
                : FIELD_TYPE_HINTS[fieldType]}
            </p>
          </div>
        </div>

        <div className="field">
          <label className="checkbox-option">
            <input
              type="checkbox"
              checked={required}
              disabled={isSystem}
              onChange={(event) => {
                setDirty(true);
                setRequired(event.target.checked);
              }}
            />
            <span>Campo obrigatório</span>
          </label>
        </div>

        {effectiveType === 'select' && (
          <fieldset className={`field field-group ${errors.options ? 'has-error' : ''}`}>
            <legend className="field-label">Opções</legend>
            <p id="field-options-hint" className="field-hint">
              O valor salvo é o id da opção; a interface exibe o rótulo. Remover uma opção em uso
              é bloqueado pela API.
            </p>
            <div className="options-editor">
              {options.map((option, index) => (
                <div className="option-row" key={option.key}>
                  <label className="sr-only" htmlFor={`option-label-${option.key}`}>
                    Rótulo da opção {index + 1}
                  </label>
                  <input
                    id={`option-label-${option.key}`}
                    className="input"
                    placeholder="Rótulo exibido (ex.: Near Mint)"
                    value={option.label}
                    aria-describedby="field-options-hint"
                    onChange={(event) => updateOption(option.key, event.target.value)}
                  />
                  <code className="option-id" title="Id interno estável">
                    {option.id}
                  </code>
                  <button
                    type="button"
                    className="icon-btn"
                    aria-label={`Remover opção ${option.label.trim() || index + 1}`}
                    onClick={() => removeOption(option.key)}
                  >
                    ×
                  </button>
                </div>
              ))}
            </div>
            {errors.options && (
              <p className="field-error" role="alert">
                {errors.options}
              </p>
            )}
            <button type="button" className="btn btn-secondary btn-sm" onClick={addOption}>
              Adicionar opção
            </button>
          </fieldset>
        )}

        <div className={`field ${errors.defaultValue ? 'has-error' : ''}`}>
          {effectiveType === 'boolean' ? (
            <>
              <label htmlFor="field-default" className="field-label">
                Valor padrão <span className="field-optional">(opcional)</span>
              </label>
              <select
                id="field-default"
                className="input"
                value={defaultValue}
                onChange={(event) => {
                  setDirty(true);
                  setDefaultValue(event.target.value);
                }}
              >
                <option value="">Sem valor padrão</option>
                <option value="true">Sim</option>
                <option value="false">Não</option>
              </select>
            </>
          ) : effectiveType === 'select' ? (
            <>
              <label htmlFor="field-default" className="field-label">
                Valor padrão <span className="field-optional">(opcional)</span>
              </label>
              <select
                id="field-default"
                className="input"
                value={defaultValue}
                onChange={(event) => {
                  setDirty(true);
                  setDefaultValue(event.target.value);
                }}
              >
                <option value="">Sem valor padrão</option>
                {selectableOptions.map((option) => (
                  <option key={option.id} value={option.id}>
                    {option.label}
                  </option>
                ))}
              </select>
            </>
          ) : effectiveType === 'tags' ? (
            <p className="field-hint">Campos de tags não têm valor padrão na interface.</p>
          ) : (
            <>
              <label htmlFor="field-default" className="field-label">
                Valor padrão <span className="field-optional">(opcional)</span>
              </label>
              <input
                id="field-default"
                className="input"
                type={effectiveType === 'date' ? 'date' : 'text'}
                inputMode={
                  effectiveType === 'integer'
                    ? 'numeric'
                    : effectiveType === 'decimal'
                      ? 'decimal'
                      : undefined
                }
                value={defaultValue}
                onChange={(event) => {
                  setDirty(true);
                  setDefaultValue(event.target.value);
                }}
              />
              {(effectiveType === 'integer' || effectiveType === 'decimal') && (
                <p className="field-hint">Use ponto ou vírgula para decimais (ex.: 9.8).</p>
              )}
            </>
          )}
          {errors.defaultValue && (
            <p className="field-error" role="alert">
              {errors.defaultValue}
            </p>
          )}
        </div>
      </form>
    </Modal>
  );
}
