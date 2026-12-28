import type { FieldDefinition } from '../types';
import { FIELD_TYPE_HINTS, selectOptions } from '../lib/format';
import { Field } from './Field';
import { CreatableTagInput } from './CreatableTagInput';

export type ItemFormValue = string | number[];

interface DynamicFieldProps {
  field: FieldDefinition;
  id: string;
  value: ItemFormValue;
  onChange: (value: ItemFormValue) => void;
  error?: string;
  disabled?: boolean;
}

export function DynamicField({
  field,
  id,
  value,
  onChange,
  error,
  disabled = false,
}: DynamicFieldProps) {
  const stringValue = typeof value === 'string' ? value : '';
  const tagsValue = Array.isArray(value) ? value : [];
  const hint = FIELD_TYPE_HINTS[field.fieldType];

  if (field.fieldType === 'boolean') {
    return (
      <Field
        id={id}
        label={field.name}
        required={field.required}
        optionalText="opcional"
        hint={hint}
        error={error}
        asGroup
      >
        {() => (
          <div className="radio-group">
            {!field.required && (
              <label className="radio-option">
                <input
                  type="radio"
                  name={id}
                  value=""
                  checked={stringValue === ''}
                  disabled={disabled}
                  onChange={() => onChange('')}
                />
                <span>Não informado</span>
              </label>
            )}
            <label className="radio-option">
              <input
                type="radio"
                name={id}
                value="true"
                checked={stringValue === 'true'}
                disabled={disabled}
                onChange={() => onChange('true')}
              />
              <span>Sim</span>
            </label>
            <label className="radio-option">
              <input
                type="radio"
                name={id}
                value="false"
                checked={stringValue === 'false'}
                disabled={disabled}
                onChange={() => onChange('false')}
              />
              <span>Não</span>
            </label>
          </div>
        )}
      </Field>
    );
  }

  if (field.fieldType === 'tags') {
    return (
      <Field
        id={id}
        label={field.name}
        required={field.required}
        optionalText="opcional"
        hint="Digite para buscar; use setas e Enter para escolher ou criar uma tag."
        error={error}
      >
        {(aria) => (
          <CreatableTagInput
            id={id}
            value={tagsValue}
            onChange={(ids) => onChange(ids)}
            invalid={Boolean(error)}
            describedBy={aria['aria-describedby']}
            disabled={disabled}
          />
        )}
      </Field>
    );
  }

  const commonProps = {
    id,
    className: 'input',
    disabled,
    'aria-invalid': error ? true : undefined,
  };

  return (
    <Field
      id={id}
      label={field.name}
      required={field.required}
      optionalText="opcional"
      hint={hint}
      error={error}
    >
      {(aria) => {
        if (field.fieldType === 'select') {
          return (
            <select
              {...commonProps}
              aria-describedby={aria['aria-describedby']}
              value={stringValue}
              onChange={(event) => onChange(event.target.value)}
            >
              <option value="">Selecione…</option>
              {selectOptions(field).map((option) => (
                <option key={option.id} value={option.id}>
                  {option.label}
                </option>
              ))}
            </select>
          );
        }
        if (field.fieldType === 'textarea') {
          return (
            <textarea
              {...commonProps}
              aria-describedby={aria['aria-describedby']}
              rows={4}
              value={stringValue}
              onChange={(event) => onChange(event.target.value)}
            />
          );
        }
        if (field.fieldType === 'date') {
          return (
            <input
              {...commonProps}
              type="date"
              aria-describedby={aria['aria-describedby']}
              value={stringValue}
              onChange={(event) => onChange(event.target.value)}
            />
          );
        }
        if (field.fieldType === 'integer' || field.fieldType === 'decimal') {
          return (
            <input
              {...commonProps}
              type="text"
              inputMode={field.fieldType === 'integer' ? 'numeric' : 'decimal'}
              aria-describedby={aria['aria-describedby']}
              value={stringValue}
              onChange={(event) => onChange(event.target.value)}
            />
          );
        }
        if (field.fieldType === 'url') {
          return (
            <input
              {...commonProps}
              type="url"
              inputMode="url"
              placeholder="https://"
              aria-describedby={aria['aria-describedby']}
              value={stringValue}
              onChange={(event) => onChange(event.target.value)}
            />
          );
        }
        return (
          <input
            {...commonProps}
            type="text"
            aria-describedby={aria['aria-describedby']}
            value={stringValue}
            onChange={(event) => onChange(event.target.value)}
          />
        );
      }}
    </Field>
  );
}
