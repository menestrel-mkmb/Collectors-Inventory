export const FIELD_TYPES = [
  'text',
  'textarea',
  'integer',
  'decimal',
  'date',
  'boolean',
  'select',
  'tags',
  'url',
] as const;

export type FieldType = (typeof FIELD_TYPES)[number];

export const SYSTEM_KEYS = {
  name: 'name',
  conservation: 'conservation',
} as const;

export type SystemKey = (typeof SYSTEM_KEYS)[keyof typeof SYSTEM_KEYS];

export const CONSERVATION_OPTIONS = [
  { id: 'mint', label: 'Mint' },
  { id: 'near_mint', label: 'Near Mint' },
  { id: 'excellent', label: 'Excellent' },
  { id: 'good', label: 'Good' },
  { id: 'fair', label: 'Fair' },
  { id: 'poor', label: 'Poor' },
];

export const SYSTEM_FIELD_NAMES = {
  name: 'Nome',
  conservation: 'Estado de Conservação',
};

export const LIMITS = {
  collectionTypeName: 100,
  description: 2000,
  fieldName: 100,
  viewName: 100,
  tagName: 60,
  itemName: 200,
  text: 5000,
  textarea: 20000,
  url: 2048,
  optionId: 64,
  optionLabel: 120,
  maxOptions: 200,
  maxFieldsPerType: 50,
  maxViewsPerType: 10,
  maxTagsPerItem: 100,
  maxFilters: 20,
  maxInValues: 100,
  q: 200,
  maxQuantity: 2147483647,
  maxIntegerAbs: 2147483647,
  maxDecimalAbs: 1_000_000_000_000,
  maxDecimalPlaces: 6,
} as const;

export const DEFAULT_PAGE_SIZE = 24;
export const MAX_PAGE_SIZE = 100;

export const MAX_IMAGE_BYTES = 10 * 1024 * 1024;
export const MAX_FILES_PER_ITEM = LIMITS.maxViewsPerType;

export const OPTION_ID_PATTERN = /^[A-Za-z0-9][A-Za-z0-9_-]{0,63}$/;

export const SORT_COLUMNS: Record<string, string> = {
  createdAt: 'items.created_at',
  updatedAt: 'items.updated_at',
  name: 'items.name',
  quantity: 'items.quantity',
};
