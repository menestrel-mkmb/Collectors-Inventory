import { FormEvent, ReactElement, useEffect, useMemo, useRef, useState } from 'react';
import {
  Link,
  useBlocker,
  useLocation,
  useNavigate,
  useParams,
  useSearchParams,
} from 'react-router-dom';
import { api, ApiClientError, errorFieldMap, errorMessage, notifyTypesChanged } from '../api/client';
import { ConfirmDialog } from '../components/ConfirmDialog';
import { DynamicField, ItemFormValue } from '../components/DynamicField';
import { useToast } from '../components/Toast';
import { usePageTitle, useQuery } from '../hooks/useQuery';
import {
  formatBytes,
  isNameSystemField,
  parseLocaleNumber,
  selectOptions,
} from '../lib/format';
import type { CollectionTypeDetail, FieldDefinition, Item, ItemPayload } from '../types';

const MAX_IMAGE_BYTES = 10 * 1024 * 1024;
const ALLOWED_MIME = new Set(['image/jpeg', 'image/png', 'image/webp']);

function parseId(value: string | undefined | null): number | null {
  if (!value || !/^\d+$/.test(value)) return null;
  const parsed = Number(value);
  return parsed > 0 ? parsed : null;
}

function isRealDate(value: string): boolean {
  if (!/^\d{4}-\d{2}-\d{2}$/.test(value)) return false;
  const [y, m, d] = value.split('-').map(Number);
  const date = new Date(Date.UTC(y, m - 1, d));
  return date.getUTCFullYear() === y && date.getUTCMonth() === m - 1 && date.getUTCDate() === d;
}

function validateFile(file: File): string | null {
  if (file.size === 0) return 'O arquivo está vazio.';
  if (file.size > MAX_IMAGE_BYTES) return 'A imagem excede o limite de 10 MB.';
  if (!ALLOWED_MIME.has(file.type)) return 'Formato inválido. Use JPG, PNG ou WebP.';
  return null;
}

interface UploadEntry {
  file: File;
  url: string;
}

interface FormDataResult {
  item: Item | null;
  type: CollectionTypeDetail;
}

function initialFieldValues(type: CollectionTypeDetail, item: Item | null): Record<string, ItemFormValue> {
  const values: Record<string, ItemFormValue> = {};
  for (const field of type.fields) {
    if (isNameSystemField(field)) continue;
    const key = String(field.id);
    let raw: unknown = item ? item.customData[key] : undefined;
    if (
      (raw === undefined || raw === null) &&
      field.defaultValue !== null &&
      field.defaultValue !== undefined &&
      (!item || field.required)
    ) {
      raw = field.defaultValue;
    }
    if (field.fieldType === 'tags') {
      values[key] = Array.isArray(raw)
        ? raw.filter((value): value is number => typeof value === 'number' && Number.isInteger(value))
        : [];
    } else if (field.fieldType === 'boolean') {
      values[key] = typeof raw === 'boolean' ? (raw ? 'true' : 'false') : '';
    } else if (raw === undefined || raw === null) {
      values[key] = '';
    } else {
      values[key] = String(raw);
    }
  }
  return values;
}

export function ItemFormPage({ mode }: { mode: 'create' | 'edit' }) {
  const params = useParams();
  const location = useLocation();
  const navigate = useNavigate();
  const [searchParams] = useSearchParams();
  const { pushToast } = useToast();

  const editId = mode === 'edit' ? parseId(params.id) : null;
  const createTypeId = mode === 'create' ? parseId(searchParams.get('tipo')) : null;

  usePageTitle(mode === 'edit' ? 'Editar item' : 'Novo item');

  const formDataQuery = useQuery<FormDataResult | null>(async () => {
    if (mode === 'edit') {
      if (editId === null) {
        throw new ApiClientError(400, 'INVALID_ID', 'Item inválido.');
      }
      const item = await api.getItem(editId);
      const type = await api.getType(item.collectionTypeId);
      return { item, type };
    }
    if (createTypeId === null) return null;
    const type = await api.getType(createTypeId);
    return { item: null, type };
  }, [mode, editId, createTypeId]);

  const typesQuery = useQuery(
    () => (mode === 'create' && createTypeId === null ? api.listTypes() : Promise.resolve([])),
    [mode, createTypeId],
  );

  const formData = formDataQuery.data;
  const type = formData?.type ?? null;
  const item = formData?.item ?? null;
  const fields = useMemo(() => type?.fields ?? [], [type]);
  const views = useMemo(() => type?.imageViews ?? [], [type]);
  const nameField = useMemo(() => fields.find(isNameSystemField) ?? null, [fields]);
  const otherFields = useMemo(
    () => fields.filter((field) => !isNameSystemField(field)),
    [fields],
  );
  const existingImages = useMemo(
    () => new Map((item?.images ?? []).map((image) => [image.imageViewId, image])),
    [item],
  );

  const [name, setName] = useState('');
  const [quantity, setQuantity] = useState('1');
  const [fieldValues, setFieldValues] = useState<Record<string, ItemFormValue>>({});
  const [uploads, setUploads] = useState<Record<number, UploadEntry>>({});
  const uploadsRef = useRef<Record<number, UploadEntry>>({});
  uploadsRef.current = uploads;
  const [errors, setErrors] = useState<Record<string, string>>({});
  const [fileErrors, setFileErrors] = useState<Record<number, string>>({});
  const [submitError, setSubmitError] = useState<string | null>(null);
  const [saving, setSaving] = useState(false);
  const [dirty, setDirtyState] = useState(false);
  const dirtyRef = useRef(false);
  const initializedKey = useRef<string | null>(null);
  const summaryRef = useRef<HTMLDivElement>(null);
  const [leaveConfirmOpen, setLeaveConfirmOpen] = useState(false);

  const setDirty = (value: boolean) => {
    dirtyRef.current = value;
    setDirtyState(value);
  };

  const blocker = useBlocker(
    ({ currentLocation, nextLocation }) =>
      dirtyRef.current && currentLocation.pathname !== nextLocation.pathname,
  );

  useEffect(() => {
    if (!formData) return;
    const key = `${mode}-${formData.item?.id ?? 'new'}-${formData.type.id}`;
    if (initializedKey.current === key) return;
    initializedKey.current = key;
    const nameInit = formData.item
      ? formData.item.name
      : typeof nameField?.defaultValue === 'string'
        ? nameField.defaultValue
        : '';
    setName(nameInit);
    setQuantity(formData.item ? String(formData.item.quantity) : '1');
    setFieldValues(initialFieldValues(formData.type, formData.item));
    setUploads({});
    setErrors({});
    setFileErrors({});
    setSubmitError(null);
    setDirty(false);
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [formData]);

  useEffect(() => {
    return () => {
      for (const entry of Object.values(uploadsRef.current)) {
        URL.revokeObjectURL(entry.url);
      }
    };
  }, []);

  useEffect(() => {
    if (!dirty) return;
    const handler = (event: BeforeUnloadEvent) => {
      event.preventDefault();
      event.returnValue = '';
    };
    window.addEventListener('beforeunload', handler);
    return () => window.removeEventListener('beforeunload', handler);
  }, [dirty]);

  const stateFrom = (location.state as { from?: unknown } | null)?.from;
  const fallbackTarget = type ? `/itens?tipo=${type.id}` : '/itens';
  const returnTo =
    typeof stateFrom === 'string' && stateFrom.startsWith('/itens') ? stateFrom : fallbackTarget;

  const clearError = (key: string) => {
    setErrors((current) => {
      if (!(key in current)) return current;
      const next = { ...current };
      delete next[key];
      return next;
    });
  };

  const focusErrorKey = (key: string) => {
    let element: HTMLElement | null = null;
    if (key === 'name') element = document.getElementById('item-name');
    else if (key === 'quantity') element = document.getElementById('item-quantity');
    else if (key.startsWith('field-')) {
      const id = key;
      element =
        document.getElementById(id) ??
        (document.querySelector(`[name="${id}"]`) as HTMLElement | null);
    } else if (key.startsWith('view-')) {
      const viewId = key.slice(5);
      element = document.getElementById(`view-file-${viewId}`);
    }
    if (element) {
      element.focus();
      if (typeof element.scrollIntoView === 'function') {
        element.scrollIntoView({ block: 'center', behavior: 'smooth' });
      }
    }
  };

  const errorLabels = useMemo(() => {
    const map = new Map<string, string>();
    map.set('name', 'Nome');
    map.set('quantity', 'Quantidade');
    for (const field of otherFields) map.set(`field-${field.id}`, field.name);
    for (const view of views) map.set(`view-${view.id}`, `Imagem: ${view.name}`);
    return map;
  }, [otherFields, views]);

  const currentErrors: Record<string, string> = useMemo(() => {
    const merged = { ...errors };
    for (const [viewId, message] of Object.entries(fileErrors)) {
      merged[`view-${viewId}`] = message;
    }
    return merged;
  }, [errors, fileErrors]);

  const summaryEntries = useMemo(() => {
    const order = ['name', 'quantity', ...otherFields.map((field) => `field-${field.id}`), ...views.map((view) => `view-${view.id}`)];
    return order
      .filter((key) => currentErrors[key])
      .map((key) => ({ key, label: errorLabels.get(key) ?? 'Campo', message: currentErrors[key] }));
  }, [currentErrors, errorLabels, otherFields, views]);

  const focusSummary = () => {
    window.setTimeout(() => {
      if (summaryRef.current) summaryRef.current.focus();
    }, 0);
  };

  const updateFieldValue = (field: FieldDefinition, value: ItemFormValue) => {
    const key = String(field.id);
    setFieldValues((current) => ({ ...current, [key]: value }));
    clearError(`field-${field.id}`);
    setDirty(true);
  };

  const handleFileChange = (viewId: number, file: File | null) => {
    if (!file) {
      setFileErrors((current) => {
        const next = { ...current };
        delete next[viewId];
        return next;
      });
      return;
    }
    const fileError = validateFile(file);
    if (fileError) {
      setFileErrors((current) => ({ ...current, [viewId]: fileError }));
      return;
    }
    setFileErrors((current) => {
      if (!(viewId in current)) return current;
      const next = { ...current };
      delete next[viewId];
      return next;
    });
    setUploads((current) => {
      if (current[viewId]) URL.revokeObjectURL(current[viewId].url);
      return {
        ...current,
        [viewId]: { file, url: URL.createObjectURL(file) },
      };
    });
    clearError(`view-${viewId}`);
    setDirty(true);
  };

  const discardNewImage = (viewId: number) => {
    const input = document.getElementById(`view-file-${viewId}`) as HTMLInputElement | null;
    if (input) {
      input.value = '';
      input.focus();
    }
    setUploads((current) => {
      const entry = current[viewId];
      if (entry) URL.revokeObjectURL(entry.url);
      const next = { ...current };
      delete next[viewId];
      return next;
    });
    clearError(`view-${viewId}`);
    setFileErrors((current) => {
      const next = { ...current };
      delete next[viewId];
      return next;
    });
    setDirty(true);
  };

  const keepCurrentImage = (viewId: number) => {
    const input = document.getElementById(`view-file-${viewId}`) as HTMLInputElement | null;
    if (input) {
      input.value = '';
      input.focus();
    }
    clearError(`view-${viewId}`);
    setFileErrors((current) => {
      const next = { ...current };
      delete next[viewId];
      return next;
    });
  };

  const validate = (): Record<string, string> => {
    const nextErrors: Record<string, string> = {};
    if (name.trim() === '') nextErrors.name = 'Informe o nome do item.';
    else if (name.trim().length > 200) nextErrors.name = 'Use até 200 caracteres.';

    const quantityNumber = parseLocaleNumber(quantity);
    if (quantity.trim() === '') {
      nextErrors.quantity = 'Informe a quantidade.';
    } else if (quantityNumber === null || !Number.isInteger(quantityNumber) || quantityNumber < 1) {
      nextErrors.quantity = 'Quantidade deve ser um número inteiro maior ou igual a 1.';
    } else if (quantityNumber > 2147483647) {
      nextErrors.quantity = 'Quantidade acima do limite permitido.';
    }

    for (const field of otherFields) {
      const key = `field-${field.id}`;
      const value = fieldValues[String(field.id)];
      if (field.fieldType === 'tags') {
        const ids = Array.isArray(value) ? value : [];
        if (field.required && ids.length === 0) nextErrors[key] = 'Selecione ao menos uma tag.';
        continue;
      }
      const raw = typeof value === 'string' ? value : '';
      if (raw.trim() === '') {
        if (field.required) {
          nextErrors[key] =
            field.fieldType === 'boolean'
              ? 'Selecione Sim ou Não.'
              : 'Campo obrigatório.';
        }
        continue;
      }
      if (field.fieldType === 'boolean') {
        if (raw !== 'true' && raw !== 'false') nextErrors[key] = 'Selecione Sim ou Não.';
      } else if (field.fieldType === 'integer') {
        const parsed = parseLocaleNumber(raw);
        if (parsed === null || !Number.isInteger(parsed)) {
          nextErrors[key] = 'Informe um número inteiro válido.';
        } else if (Math.abs(parsed) > 2147483647) {
          nextErrors[key] = 'Número inteiro fora do limite permitido.';
        }
      } else if (field.fieldType === 'decimal') {
        const parsed = parseLocaleNumber(raw);
        if (parsed === null) nextErrors[key] = 'Informe um número decimal válido (ex.: 9.8).';
      } else if (field.fieldType === 'date') {
        if (!isRealDate(raw)) nextErrors[key] = 'Informe uma data válida.';
      } else if (field.fieldType === 'url') {
        if (raw.length > 2048) nextErrors[key] = 'URL muito longa (máximo 2048 caracteres).';
        else {
          try {
            const url = new URL(raw);
            if (url.protocol !== 'http:' && url.protocol !== 'https:') {
              nextErrors[key] = 'Informe uma URL http(s) válida.';
            }
          } catch {
            nextErrors[key] = 'Informe uma URL http(s) válida.';
          }
        }
      } else if (field.fieldType === 'select') {
        if (!selectOptions(field).some((option) => option.id === raw)) {
          nextErrors[key] = 'Selecione uma opção válida.';
        }
      } else if (field.fieldType === 'textarea') {
        if (raw.length > 20000) nextErrors[key] = 'Texto excede 20.000 caracteres.';
      } else if (raw.length > 5000) {
        nextErrors[key] = 'Texto excede 5.000 caracteres.';
      }
    }

    for (const view of views) {
      const key = `view-${view.id}`;
      const hasExisting = existingImages.has(view.id);
      const hasNew = Boolean(uploads[view.id]?.file);
      if (!hasExisting && !hasNew) {
        nextErrors[key] = `Envie uma imagem para a view "${view.name}".`;
      }
    }
    return nextErrors;
  };

  const buildPayload = (): ItemPayload => {
    const customData: Record<string, unknown> = {};
    for (const field of otherFields) {
      const key = String(field.id);
      const value = fieldValues[key];
      if (field.fieldType === 'tags') {
        const ids = Array.isArray(value) ? value : [];
        if (ids.length > 0) customData[key] = ids;
      } else if (field.fieldType === 'boolean') {
        if (value === 'true') customData[key] = true;
        else if (value === 'false') customData[key] = false;
      } else if (field.fieldType === 'integer' || field.fieldType === 'decimal') {
        const raw = typeof value === 'string' ? value : '';
        if (raw.trim() !== '') customData[key] = parseLocaleNumber(raw);
      } else {
        const raw = typeof value === 'string' ? value : '';
        if (raw.trim() !== '') {
          customData[key] = field.fieldType === 'textarea' ? raw : raw.trim();
        }
      }
    }
    return {
      collectionTypeId: type ? type.id : 0,
      name: name.trim(),
      quantity: parseLocaleNumber(quantity) ?? 1,
      customData,
    };
  };

  const handleSubmit = async (event: FormEvent) => {
    event.preventDefault();
    if (!type || saving) return;
    setSubmitError(null);
    const nextErrors = validate();
    for (const [viewId, message] of Object.entries(fileErrors)) {
      nextErrors[`view-${viewId}`] = message;
    }
    if (Object.keys(nextErrors).length > 0) {
      setErrors(nextErrors);
      focusSummary();
      return;
    }
    setErrors({});
    setSaving(true);
    const payload = buildPayload();
    const files = new Map<number, File>();
    for (const view of views) {
      const upload = uploads[view.id];
      if (upload) files.set(view.id, upload.file);
    }
    try {
      const saved =
        mode === 'edit' && item
          ? await api.updateItem(item.id, payload, files)
          : await api.createItem(payload, files);
      setDirty(false);
      notifyTypesChanged();
      pushToast('success', mode === 'edit' ? 'Item atualizado.' : 'Item cadastrado.');
      navigate(returnTo || `/itens?tipo=${saved.collectionTypeId}`);
    } catch (error) {
      const mapped: Record<string, string> = {};
      const rawMap = errorFieldMap(error);
      for (const [rawField, message] of Object.entries(rawMap)) {
        if (rawField === 'name') mapped.name = message;
        else if (rawField === 'quantity') mapped.quantity = message;
        else if (rawField.startsWith('customData.')) {
          const fieldId = rawField.slice('customData.'.length);
          if (/^\d+$/.test(fieldId)) mapped[`field-${fieldId}`] = message;
        } else if (rawField.startsWith('image_')) {
          const viewId = rawField.slice('image_'.length);
          if (/^\d+$/.test(viewId)) mapped[`view-${viewId}`] = message;
        }
      }
      setErrors(mapped);
      setSubmitError(errorMessage(error));
      if (Object.keys(mapped).length > 0) focusSummary();
      else window.setTimeout(() => summaryRef.current?.focus(), 0);
    } finally {
      setSaving(false);
    }
  };

  const handleCancel = () => {
    if (dirtyRef.current) {
      setLeaveConfirmOpen(true);
      return;
    }
    navigate(returnTo);
  };

  const title = mode === 'edit' ? 'Editar item' : 'Novo item';

  if (formDataQuery.loading) {
    return (
      <div className="page">
        <header className="page-header">
          <div>
            <p className="eyebrow">Item</p>
            <h1 tabIndex={-1}>Carregando…</h1>
          </div>
        </header>
        <div className="card skeleton-card" aria-hidden="true">
          <div className="skeleton skeleton-line skeleton-title" />
          <div className="skeleton skeleton-line" />
          <div className="skeleton skeleton-line skeleton-short" />
        </div>
      </div>
    );
  }

  if (formDataQuery.error) {
    const isNotFound =
      formDataQuery.error instanceof ApiClientError && formDataQuery.error.statusCode === 404;
    return (
      <div className="page">
        {isNotFound ? (
          <div className="empty-state">
            <p className="eyebrow">Não encontrado</p>
            <h1 tabIndex={-1}>{mode === 'edit' ? 'Item não encontrado' : 'Tipo não encontrado'}</h1>
            <p>O registro pode ter sido excluído.</p>
            <Link to="/itens" className="btn btn-primary">
              Ir para os itens
            </Link>
          </div>
        ) : (
          <>
            <header className="page-header">
              <div>
                <p className="eyebrow">Item</p>
                <h1 tabIndex={-1}>Erro ao carregar</h1>
              </div>
            </header>
            <div className="error-banner" role="alert">
              <p>{errorMessage(formDataQuery.error)}</p>
              <button type="button" className="btn btn-secondary" onClick={formDataQuery.reload}>
                Tentar novamente
              </button>
            </div>
          </>
        )}
      </div>
    );
  }

  if (mode === 'create' && createTypeId === null) {
    return (
      <div className="page">
        <header className="page-header">
          <div>
            <p className="eyebrow">Item</p>
            <h1 tabIndex={-1}>Novo item</h1>
            <p className="page-subtitle">Escolha o tipo de coleção para carregar o formulário.</p>
          </div>
        </header>
        {typesQuery.loading && (
          <div className="card skeleton-card" aria-hidden="true">
            <div className="skeleton skeleton-line skeleton-title" />
            <div className="skeleton skeleton-line" />
          </div>
        )}
        {typesQuery.error && (
          <div className="error-banner" role="alert">
            <p>{errorMessage(typesQuery.error)}</p>
            <button type="button" className="btn btn-secondary" onClick={typesQuery.reload}>
              Tentar novamente
            </button>
          </div>
        )}
        {!typesQuery.loading && !typesQuery.error && (typesQuery.data?.length ?? 0) === 0 && (
          <div className="empty-state">
            <h2>Nenhum tipo de coleção ainda</h2>
            <p>Crie um tipo de coleção antes de cadastrar itens.</p>
            <Link to="/tipos" className="btn btn-primary">
              Criar tipo de coleção
            </Link>
          </div>
        )}
        {!typesQuery.loading && !typesQuery.error && (typesQuery.data?.length ?? 0) > 0 && (
          <ul className="type-grid">
            {typesQuery.data?.map((candidate) => (
              <li className="card type-card" key={candidate.id}>
                <h2 className="card-title">{candidate.name}</h2>
                <p className="muted">{candidate.description || 'Sem descrição.'}</p>
                <p className="muted small">
                  {candidate.fieldCount} campo(s) · {candidate.imageViewCount} view(s) de imagem
                </p>
                <Link to={`/itens/novo?tipo=${candidate.id}`} className="btn btn-primary">
                  Usar este tipo
                </Link>
              </li>
            ))}
          </ul>
        )}
      </div>
    );
  }

  if (!type) {
    return (
      <div className="page">
        <div className="empty-state">
          <h1 tabIndex={-1}>Formulário indisponível</h1>
          <Link to="/itens" className="btn btn-primary">
            Ir para os itens
          </Link>
        </div>
      </div>
    );
  }

  const filledImages = views.filter(
    (view) => Boolean(uploads[view.id]?.file) || existingImages.has(view.id),
  ).length;

  const identityBlock = (
    <div className="field-row-2" key="identity">
      <div className={`field ${currentErrors.name ? 'has-error' : ''}`}>
        <label htmlFor="item-name" className="field-label">
          Nome <span aria-hidden="true">*</span>
          <span className="sr-only"> (obrigatório)</span>
        </label>
        <input
          id="item-name"
          className="input"
          value={name}
          aria-invalid={currentErrors.name ? true : undefined}
          aria-describedby={currentErrors.name ? 'item-name-error' : undefined}
          onChange={(event) => {
            setName(event.target.value);
            clearError('name');
            setDirty(true);
          }}
        />
        {currentErrors.name && (
          <p id="item-name-error" className="field-error" role="alert">
            {currentErrors.name}
          </p>
        )}
      </div>
      <div className={`field ${currentErrors.quantity ? 'has-error' : ''}`}>
        <label htmlFor="item-quantity" className="field-label">
          Quantidade <span aria-hidden="true">*</span>
          <span className="sr-only"> (obrigatório)</span>
        </label>
        <input
          id="item-quantity"
          className="input"
          inputMode="numeric"
          value={quantity}
          aria-invalid={currentErrors.quantity ? true : undefined}
          aria-describedby={
            currentErrors.quantity ? 'item-quantity-error item-quantity-hint' : 'item-quantity-hint'
          }
          onChange={(event) => {
            setQuantity(event.target.value);
            clearError('quantity');
            setDirty(true);
          }}
        />
        <p id="item-quantity-hint" className="field-hint">
          Número inteiro maior ou igual a 1. Lotes homogêneos usam quantidade &gt; 1.
        </p>
        {currentErrors.quantity && (
          <p id="item-quantity-error" className="field-error" role="alert">
            {currentErrors.quantity}
          </p>
        )}
      </div>
    </div>
  );

  const renderedFields: ReactElement[] = [];
  let identityRendered = false;
  for (const field of fields) {
    if (isNameSystemField(field)) {
      if (!identityRendered) {
        renderedFields.push(identityBlock);
        identityRendered = true;
      }
      continue;
    }
    const key = `field-${field.id}`;
    renderedFields.push(
      <DynamicField
        key={field.id}
        field={field}
        id={key}
        value={fieldValues[String(field.id)] ?? (field.fieldType === 'tags' ? [] : '')}
        onChange={(value) => updateFieldValue(field, value)}
        error={currentErrors[key]}
      />,
    );
  }
  if (!identityRendered) renderedFields.unshift(identityBlock);

  const summaryList = summaryEntries;
  const hasSummary = summaryList.length > 0 || submitError;

  return (
    <div className="page">
      <nav aria-label="Trilha" className="breadcrumb">
        <Link to={returnTo}>{mode === 'edit' ? 'Voltar para os itens' : 'Voltar para os itens'}</Link>
        <span aria-hidden="true"> / </span>
        <span>{title}</span>
      </nav>

      <header className="page-header">
        <div>
          <p className="eyebrow">{mode === 'edit' ? 'Editar item' : 'Novo item'}</p>
          <h1 tabIndex={-1}>{mode === 'edit' && item ? item.name : title}</h1>
          <p className="page-subtitle">
            Tipo de coleção: <strong>{type.name}</strong>
          </p>
        </div>
      </header>

      <form onSubmit={handleSubmit} noValidate className="item-form">
        {hasSummary && (
          <div
            className="error-summary"
            role="alert"
            tabIndex={-1}
            ref={summaryRef}
            aria-labelledby="error-summary-title"
          >
            <h2 id="error-summary-title" className="error-summary-title">
              Revise os campos destacados
            </h2>
            {submitError && <p className="error-summary-general">{submitError}</p>}
            {summaryList.length > 0 && (
              <ul>
                {summaryList.map((entry) => (
                  <li key={entry.key}>
                    <button
                      type="button"
                      className="link-button"
                      onClick={() => focusErrorKey(entry.key)}
                    >
                      {entry.label}: {entry.message}
                    </button>
                  </li>
                ))}
              </ul>
            )}
          </div>
        )}

        <div className="form-layout">
          <div className="form-main card">
            <h2 className="section-title">Dados do item</h2>
            {nameField && (
              <p className="field-hint form-field-note">
                Campos de sistema: Nome e Estado de Conservação. A ordem segue o template do tipo.
              </p>
            )}
            {renderedFields}
          </div>

          <aside className="form-aside" aria-labelledby="images-heading">
            <div className="card images-card">
              <div className="section-heading-row">
                <div>
                  <h2 id="images-heading">Imagens obrigatórias</h2>
                  <p className="muted small" aria-live="polite">
                    {filledImages} de {views.length} imagens prontas
                  </p>
                </div>
              </div>
              <p className="field-hint">
                Envie uma imagem JPG, PNG ou WebP (até 10 MB) para cada view. A primeira view com
                imagem vira a thumbnail na lista.
              </p>
              {views.length === 0 && (
                <p className="notice-inline">
                  Este tipo não possui views. Adicione uma view no{' '}
                  <Link to={`/tipos/${type.id}`}>editor do tipo</Link>.
                </p>
              )}
              <div className="image-slots">
                {views.map((view) => {
                  const upload = uploads[view.id];
                  const existing = existingImages.get(view.id);
                  const previewUrl = upload?.url ?? existing?.url ?? null;
                  const errorKey = `view-${view.id}`;
                  const error = currentErrors[errorKey];
                  const pending = !existing && !upload;
                  const describedBy = [
                    `view-hint-${view.id}`,
                    error ? `view-error-${view.id}` : null,
                  ]
                    .filter(Boolean)
                    .join(' ');
                  return (
                    <div
                      className={`image-slot ${error ? 'has-error' : ''}`}
                      key={view.id}
                      id={`image-slot-${view.id}`}
                    >
                      <div className="image-slot-header">
                        <h3 className="image-slot-title">
                          {view.name} <span aria-hidden="true">*</span>
                          <span className="sr-only"> (obrigatório)</span>
                        </h3>
                        <span className={`badge ${pending ? 'badge-warning' : 'badge-accent'}`}>
                          {pending ? 'Pendente' : upload ? 'Nova imagem' : 'Preenchida'}
                        </span>
                      </div>
                      {previewUrl ? (
                        <img
                          src={previewUrl}
                          alt={`Prévia — ${view.name}`}
                          className="image-preview"
                        />
                      ) : (
                        <div
                          className="image-placeholder"
                          role="img"
                          aria-label={`Sem imagem para ${view.name}`}
                        >
                          Sem imagem
                        </div>
                      )}
                      {existing && !upload && (
                        <p className="field-hint">Imagem atual. Escolha um arquivo para substituir.</p>
                      )}
                      {upload && (
                        <p className="field-hint">
                          Arquivo selecionado: {upload.file.name} ({formatBytes(upload.file.size)}).
                        </p>
                      )}
                      <label htmlFor={`view-file-${view.id}`} className="field-label image-label">
                        {existing
                          ? `Substituir imagem de ${view.name}`
                          : `Enviar imagem para ${view.name}`}
                      </label>
                      <input
                        id={`view-file-${view.id}`}
                        type="file"
                        accept="image/jpeg,image/png,image/webp"
                        className="input file-input"
                        aria-invalid={error ? true : undefined}
                        aria-describedby={describedBy}
                        onChange={(event) => {
                          const file = event.target.files?.[0] ?? null;
                          if (file && validateFile(file)) {
                            event.target.value = '';
                          }
                          handleFileChange(view.id, file);
                        }}
                      />
                      <p id={`view-hint-${view.id}`} className="field-hint">
                        JPG, PNG ou WebP, até 10 MB.
                      </p>
                      {upload && (
                        <button
                          type="button"
                          className="btn btn-ghost btn-sm"
                          onClick={() => discardNewImage(view.id)}
                        >
                          Descartar nova imagem
                        </button>
                      )}
                      {error && (
                        <p id={`view-error-${view.id}`} className="field-error" role="alert">
                          {error}
                        </p>
                      )}
                      {fileErrors[view.id] && (
                        <button
                          type="button"
                          className="btn btn-ghost btn-sm"
                          onClick={() => keepCurrentImage(view.id)}
                        >
                          {upload
                            ? 'Manter imagem selecionada'
                            : existing
                              ? 'Manter imagem atual'
                              : 'Limpar seleção'}
                        </button>
                      )}
                      {pending && (
                        <p className="notice-inline">
                          Imagem pendente: envie uma imagem para esta view.
                        </p>
                      )}
                    </div>
                  );
                })}
              </div>
            </div>
          </aside>
        </div>

        <div className="form-actions">
          <button type="button" className="btn btn-secondary" onClick={handleCancel} disabled={saving}>
            Cancelar
          </button>
          <button type="submit" className="btn btn-primary" disabled={saving}>
            {saving ? 'Enviando…' : mode === 'edit' ? 'Salvar alterações' : 'Salvar item'}
          </button>
        </div>
      </form>

      <ConfirmDialog
        open={leaveConfirmOpen}
        title="Descartar alterações?"
        confirmLabel="Descartar e sair"
        cancelLabel="Continuar editando"
        danger
        onCancel={() => setLeaveConfirmOpen(false)}
        onConfirm={() => {
          setLeaveConfirmOpen(false);
          setDirty(false);
          navigate(returnTo);
        }}
      >
        <p>Há alterações não salvas neste item. Se sair agora, elas serão perdidas.</p>
      </ConfirmDialog>

      <ConfirmDialog
        open={blocker.state === 'blocked'}
        title="Descartar alterações?"
        confirmLabel="Descartar e sair"
        cancelLabel="Continuar editando"
        danger
        onCancel={() => blocker.reset?.()}
        onConfirm={() => {
          setDirty(false);
          blocker.proceed?.();
        }}
      >
        <p>Há alterações não salvas neste item. Se sair agora, elas serão perdidas.</p>
      </ConfirmDialog>
    </div>
  );
}
