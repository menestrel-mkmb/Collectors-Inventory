export type FieldType =
  | 'text'
  | 'textarea'
  | 'integer'
  | 'decimal'
  | 'date'
  | 'boolean'
  | 'select'
  | 'tags'
  | 'url';

export interface SelectOption {
  id: string;
  label: string;
}

export interface FieldDefinition {
  id: number;
  collectionTypeId: number;
  name: string;
  fieldType: FieldType;
  required: boolean;
  options: SelectOption[] | null;
  defaultValue: unknown;
  position: number;
  isSystem: boolean;
  systemKey: 'name' | 'conservation' | null;
  usageCount: number;
  createdAt: string;
  updatedAt: string;
}

export interface ImageView {
  id: number;
  collectionTypeId: number;
  name: string;
  position: number;
  usageCount: number;
  createdAt: string;
}

export interface CollectionTypeSummary {
  id: number;
  name: string;
  description: string | null;
  itemCount: number;
  totalQuantity: number;
  fieldCount: number;
  imageViewCount: number;
  createdAt: string;
  updatedAt: string;
}

export interface CollectionTypeDetail {
  id: number;
  name: string;
  description: string | null;
  itemCount: number;
  totalQuantity: number;
  fields: FieldDefinition[];
  imageViews: ImageView[];
  createdAt: string;
  updatedAt: string;
}

export interface Tag {
  id: number;
  name: string;
  createdAt?: string;
}

export interface ItemImage {
  id: number;
  imageViewId: number;
  imageViewName: string;
  viewPosition: number;
  url: string;
  mimeType: string;
  sizeBytes: number;
}

export interface Item {
  id: number;
  collectionTypeId: number;
  name: string;
  quantity: number;
  customData: Record<string, unknown>;
  tags: Tag[];
  images: ItemImage[];
  thumbnailUrl: string | null;
  createdAt: string;
  updatedAt: string;
}

export interface ItemListMeta {
  page: number;
  pageSize: number;
  totalItems: number;
  totalPages: number;
  totalQuantity: number;
}

export interface ItemListResponse {
  items: Item[];
  meta: ItemListMeta;
}

export type FilterOp = 'eq' | 'contains' | 'in' | 'gte' | 'lte';

export interface FilterCondition {
  fieldId: number;
  op: FilterOp;
  value: unknown;
}

export interface ApiErrorDetail {
  field?: string;
  code: string;
  message?: string;
  [key: string]: unknown;
}

export interface ApiErrorBody {
  statusCode: number;
  code: string;
  message: string;
  details?: ApiErrorDetail[];
  requestId?: string;
}

export interface ItemPayload {
  collectionTypeId: number;
  name: string;
  quantity: number;
  customData: Record<string, unknown>;
}
