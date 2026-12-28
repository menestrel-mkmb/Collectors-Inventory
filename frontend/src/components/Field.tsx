import { ReactNode } from 'react';

export interface FieldAria {
  'aria-invalid'?: boolean;
  'aria-describedby'?: string;
}

interface FieldProps {
  id: string;
  label: string;
  required?: boolean;
  hint?: string;
  error?: string;
  optionalText?: string;
  children: (aria: FieldAria) => ReactNode;
  asGroup?: boolean;
}

export function fieldDescribedBy(id: string, hint?: string, error?: string): string | undefined {
  const ids = [hint ? `${id}-hint` : null, error ? `${id}-error` : null].filter(Boolean);
  return ids.length > 0 ? ids.join(' ') : undefined;
}

export function Field({
  id,
  label,
  required = false,
  hint,
  error,
  optionalText,
  children,
  asGroup = false,
}: FieldProps) {
  const describedBy = fieldDescribedBy(id, hint, error);
  const aria: FieldAria = {
    'aria-invalid': error ? true : undefined,
    'aria-describedby': describedBy,
  };

  if (asGroup) {
    return (
      <fieldset
        id={id}
        tabIndex={-1}
        className={`field field-group ${error ? 'has-error' : ''}`}
        aria-describedby={describedBy}
      >
        <legend className="field-label">
          {label}
          {required ? (
            <>
              <span aria-hidden="true"> *</span>
              <span className="sr-only"> (obrigatório)</span>
            </>
          ) : (
            optionalText && <span className="field-optional"> ({optionalText})</span>
          )}
        </legend>
        {hint && (
          <p id={`${id}-hint`} className="field-hint">
            {hint}
          </p>
        )}
        {children(aria)}
        {error && (
          <p id={`${id}-error`} className="field-error" role="alert">
            {error}
          </p>
        )}
      </fieldset>
    );
  }

  return (
    <div className={`field ${error ? 'has-error' : ''}`}>
      <label htmlFor={id} className="field-label">
        {label}
        {required ? (
          <>
            <span aria-hidden="true"> *</span>
            <span className="sr-only"> (obrigatório)</span>
          </>
        ) : (
          optionalText && <span className="field-optional"> ({optionalText})</span>
        )}
      </label>
      {hint && (
        <p id={`${id}-hint`} className="field-hint">
          {hint}
        </p>
      )}
      {children(aria)}
      {error && (
        <p id={`${id}-error`} className="field-error" role="alert">
          {error}
        </p>
      )}
    </div>
  );
}
