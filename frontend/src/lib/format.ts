import type {
  CollectionTypeDetail,
  FieldDefinition,
  FieldType,
  FilterCondition,
  FilterOp,
  Item,
  SelectOption,
} from '../types';

export const FIELD_TYPE_LABELS: Record<FieldType, string> = {
  text: 'Texto curto',
  textarea: 'Texto longo',
  integer: 'Número inteiro',
  decimal: 'Número decimal',
  date: 'Data',
  boolean: 'Sim/Não',
  select: 'Seleção',
  tags: 'Tags',
  url: 'URL',
};

export const FIELD_TYPE_OPTIONS: Array<{ value: FieldType; label: string }> = (
  Object.keys(FIELD_TYPE_LABELS) as FieldType[]
).map((value) => ({ value, label: FIELD_TYPE_LABELS[value] }));

export const FIELD_TYPE_HINTS: Record<FieldType, string> = {
  text: 'Texto curto de uma linha.',
  textarea: 'Texto longo com múltiplas linhas.',
  integer: 'Número inteiro (ex.: ano, edição).',
  decimal: 'Número decimal usando ponto ou vírgula (ex.: 9.8).',
  date: 'Data no formato AAAA-MM-DD.',
  boolean: 'Sim ou não.',
  select: 'Lista fixa de opções com rótulo próprio.',
  tags: 'Várias tags globais, com criação inline.',
  url: 'Endereço http(s).',
};

export const OP_LABELS: Record<FilterOp, string> = {
  eq: 'é igual a',
  contains: 'contém',
  in: 'está em',
  gte: 'é maior ou igual a',
  lte: 'é menor ou igual a',
};

export const OP_LABELS_SHORT: Record<FilterOp, string> = {
  eq: 'igual',
  contains: 'contém',
  in: 'em',
  gte: '≥',
  lte: '≤',
};

export function isNameSystemField(field: FieldDefinition): boolean {
  return (
    field.systemKey === 'name' ||
    (field.isSystem && field.fieldType === 'text' && field.name === 'Nome')
  );
}

export function isConservationField(field: FieldDefinition): boolean {
  return (
    field.systemKey === 'conservation' ||
    (field.isSystem && field.fieldType === 'select' && field.name === 'Estado de Conservação')
  );
}

export function opsForField(field: FieldDefinition): FilterOp[] {
  if (isNameSystemField(field)) return ['eq', 'contains', 'in'];
  switch (field.fieldType) {
    case 'text':
    case 'textarea':
    case 'url':
      return ['eq', 'contains', 'in'];
    case 'integer':
    case 'decimal':
      return ['eq', 'gte', 'lte', 'in'];
    case 'date':
      return ['eq', 'gte', 'lte', 'in'];
    case 'boolean':
      return ['eq'];
    case 'select':
      return ['eq', 'in'];
    case 'tags':
      return ['contains'];
    default:
      return ['eq'];
  }
}

export function selectOptions(field: FieldDefinition): SelectOption[] {
  return Array.isArray(field.options) ? field.options : [];
}

export function optionLabel(field: FieldDefinition, value: unknown): string {
  if (value === undefined || value === null) return '';
  const id = String(value);
  return selectOptions(field).find((option) => option.id === id)?.label ?? id;
}

export function describeFilterValue(
  field: FieldDefinition,
  op: FilterOp,
  value: unknown,
  tagsById: Map<number, string>,
): string {
  if (op === 'in' && Array.isArray(value)) {
    return value.map((item) => describeScalar(field, item, tagsById)).join(', ');
  }
  if (field.fieldType === 'tags' && op === 'contains') {
    const id = Number(value);
    return tagsById.get(id) ?? `tag #${String(value)}`;
  }
  return describeScalar(field, value, tagsById);
}

function describeScalar(field: FieldDefinition, value: unknown, tagsById: Map<number, string>): string {
  if (field.fieldType === 'select') return optionLabel(field, value);
  if (field.fieldType === 'boolean') return value === true ? 'Sim' : value === false ? 'Não' : '';
  if (field.fieldType === 'tags') {
    const id = Number(value);
    return tagsById.get(id) ?? `tag #${String(value)}`;
  }
  if (field.fieldType === 'date') return formatDateOnly(String(value));
  return String(value ?? '');
}

export function describeFilter(
  filter: FilterCondition,
  fields: FieldDefinition[],
  tagsById: Map<number, string>,
): string {
  const field = fields.find((candidate) => candidate.id === filter.fieldId);
  const fieldName = field?.name ?? `Campo #${filter.fieldId}`;
  if (!field) return `${fieldName} ${OP_LABELS[filter.op]} ${String(filter.value)}`;
  return `${fieldName} ${OP_LABELS[filter.op]} ${describeFilterValue(field, filter.op, filter.value, tagsById)}`;
}

export function formatDateOnly(value: string): string {
  if (!/^\d{4}-\d{2}-\d{2}$/.test(value)) return value;
  const [y, m, d] = value.split('-');
  return `${d}/${m}/${y}`;
}

export function formatDateTime(value: string): string {
  const date = new Date(value);
  if (Number.isNaN(date.getTime())) return value;
  return new Intl.DateTimeFormat('pt-BR', {
    day: '2-digit',
    month: '2-digit',
    year: 'numeric',
    hour: '2-digit',
    minute: '2-digit',
  }).format(date);
}

export function formatBytes(bytes: number): string {
  if (bytes < 1024) return `${bytes} B`;
  if (bytes < 1024 * 1024) return `${(bytes / 1024).toFixed(1)} KB`;
  return `${(bytes / (1024 * 1024)).toFixed(1)} MB`;
}

export function conservationLabel(type: CollectionTypeDetail, item: Item): string | null {
  const field = type.fields.find(isConservationField);
  if (!field) return null;
  const value = item.customData[String(field.id)];
  if (value === undefined || value === null || value === '') return null;
  return optionLabel(field, value);
}

export function parseLocaleNumber(raw: string): number | null {
  const normalized = raw.trim().replace(/\s/g, '').replace(',', '.');
  if (normalized === '') return null;
  if (!/^-?\d+(\.\d+)?$/.test(normalized)) return null;
  const value = Number(normalized);
  return Number.isFinite(value) ? value : null;
}

export function normalizeTagName(raw: string): string {
  return raw.trim().replace(/\s+/g, ' ');
}

export function slugifyOption(label: string): string {
  const base = label
    .normalize('NFD')
    .replace(/[\u0300-\u036f]/g, '')
    .toLowerCase()
    .replace(/[^a-z0-9]+/g, '_')
    .replace(/^_+|_+$/g, '')
    .slice(0, 40);
  return base || 'opcao';
}

export function generateOptionId(label: string, existing: string[]): string {
  const base = slugifyOption(label);
  const taken = new Set(existing);
  if (!taken.has(base)) return base;
  for (let i = 2; i < 1000; i += 1) {
    const candidate = `${base}_${i}`;
    if (!taken.has(candidate)) return candidate;
  }
  return `op_${Math.random().toString(36).slice(2, 10)}`;
}
