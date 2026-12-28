import type {
  ApiErrorBody,
  ApiErrorDetail,
  CollectionTypeDetail,
  CollectionTypeSummary,
  FieldDefinition,
  FilterCondition,
  ImageView,
  Item,
  ItemListResponse,
  ItemPayload,
  Tag,
} from '../types';

export class ApiClientError extends Error {
  statusCode: number;
  code: string;
  details: ApiErrorDetail[];
  requestId?: string;

  constructor(
    statusCode: number,
    code: string,
    message: string,
    details: ApiErrorDetail[] = [],
    requestId?: string,
  ) {
    super(message);
    this.name = 'ApiClientError';
    this.statusCode = statusCode;
    this.code = code;
    this.details = details;
    this.requestId = requestId;
  }
}

async function request<T>(
  path: string,
  options: RequestInit & { json?: unknown } = {},
): Promise<T> {
  const { json, headers, ...rest } = options;
  const finalHeaders = new Headers(headers);
  let body = rest.body;
  if (json !== undefined) {
    finalHeaders.set('Content-Type', 'application/json');
    body = JSON.stringify(json);
  }
  let response: Response;
  try {
    response = await fetch(path, { ...rest, body, headers: finalHeaders });
  } catch {
    throw new ApiClientError(
      0,
      'NETWORK_ERROR',
      'Não foi possível conectar à API. Verifique se os serviços estão rodando.',
    );
  }
  const text = await response.text();
  let data: unknown = null;
  if (text) {
    try {
      data = JSON.parse(text);
    } catch {
      data = null;
    }
  }
  if (!response.ok) {
    if (data && typeof data === 'object' && 'code' in data && 'message' in data) {
      const body = data as ApiErrorBody;
      throw new ApiClientError(
        body.statusCode ?? response.status,
        body.code,
        body.message,
        body.details ?? [],
        body.requestId ?? response.headers.get('x-request-id') ?? undefined,
      );
    }
    const fallback =
      response.status === 413
        ? 'Arquivo ou requisição muito grande.'
        : response.status === 502 || response.status === 503
          ? 'Serviço indisponível no momento.'
          : response.status === 404
            ? 'Recurso não encontrado.'
            : `Erro ${response.status} ao chamar a API.`;
    const code =
      response.status === 413
        ? 'FILE_TOO_LARGE'
        : response.status === 502 || response.status === 503
          ? 'BAD_GATEWAY'
          : 'HTTP_ERROR';
    throw new ApiClientError(
      response.status,
      code,
      fallback,
      [],
      response.headers.get('x-request-id') ?? undefined,
    );
  }
  return data as T;
}

export function errorMessage(error: unknown): string {
  if (error instanceof ApiClientError) {
    return error.requestId ? `${error.message} (ref. ${error.requestId})` : error.message;
  }
  if (error instanceof Error) return error.message;
  return 'Ocorreu um erro inesperado.';
}

export function errorFieldMap(error: unknown): Record<string, string> {
  const map: Record<string, string> = {};
  if (error instanceof ApiClientError) {
    for (const item of error.details) {
      if (item.field && !map[item.field]) {
        map[item.field] = item.message || error.message;
      }
    }
  }
  return map;
}

export function notifyTypesChanged(): void {
  window.dispatchEvent(new Event('collection-types-changed'));
}

export const api = {
  listTypes(): Promise<CollectionTypeSummary[]> {
    return request('/api/collection-types');
  },
  getType(id: number): Promise<CollectionTypeDetail> {
    return request(`/api/collection-types/${id}`);
  },
  createType(payload: { name: string; description?: string | null }): Promise<CollectionTypeDetail> {
    return request('/api/collection-types', { method: 'POST', json: payload });
  },
  updateType(
    id: number,
    payload: { name?: string; description?: string | null },
  ): Promise<CollectionTypeDetail> {
    return request(`/api/collection-types/${id}`, { method: 'PUT', json: payload });
  },
  deleteType(
    id: number,
    force = false,
  ): Promise<{ deleted: boolean; deletedItems: number; deletedObjects: number; failedObjects: number }> {
    return request(`/api/collection-types/${id}${force ? '?force=true' : ''}`, {
      method: 'DELETE',
    });
  },
  createField(
    typeId: number,
    payload: {
      name: string;
      fieldType: string;
      required?: boolean;
      options?: unknown;
      defaultValue?: unknown;
      position?: number;
    },
  ): Promise<FieldDefinition> {
    return request(`/api/collection-types/${typeId}/fields`, { method: 'POST', json: payload });
  },
  updateField(
    typeId: number,
    fieldId: number,
    payload: {
      name?: string;
      required?: boolean;
      options?: unknown;
      defaultValue?: unknown;
      position?: number;
    },
  ): Promise<FieldDefinition> {
    return request(`/api/collection-types/${typeId}/fields/${fieldId}`, {
      method: 'PUT',
      json: payload,
    });
  },
  deleteField(typeId: number, fieldId: number): Promise<{ deleted: boolean; affectedItems: number }> {
    return request(`/api/collection-types/${typeId}/fields/${fieldId}`, { method: 'DELETE' });
  },
  createView(typeId: number, payload: { name: string; position?: number }): Promise<ImageView> {
    return request(`/api/collection-types/${typeId}/image-views`, {
      method: 'POST',
      json: payload,
    });
  },
  updateView(typeId: number, viewId: number, payload: { name?: string; position?: number }): Promise<ImageView> {
    return request(`/api/collection-types/${typeId}/image-views/${viewId}`, {
      method: 'PUT',
      json: payload,
    });
  },
  deleteView(typeId: number, viewId: number): Promise<{ deleted: boolean }> {
    return request(`/api/collection-types/${typeId}/image-views/${viewId}`, { method: 'DELETE' });
  },
  listItems(params: {
    collectionTypeId: number;
    q?: string;
    filters?: FilterCondition[];
    page?: number;
    pageSize?: number;
  }): Promise<ItemListResponse> {
    const search = new URLSearchParams();
    search.set('collectionTypeId', String(params.collectionTypeId));
    if (params.q && params.q.trim()) search.set('q', params.q.trim());
    if (params.filters && params.filters.length > 0) {
      search.set('filters', JSON.stringify(params.filters));
    }
    if (params.page) search.set('page', String(params.page));
    if (params.pageSize) search.set('pageSize', String(params.pageSize));
    return request(`/api/items?${search.toString()}`);
  },
  getItem(id: number): Promise<Item> {
    return request(`/api/items/${id}`);
  },
  createItem(payload: ItemPayload, files: Map<number, File>): Promise<Item> {
    const form = new FormData();
    form.set('payload', JSON.stringify(payload));
    for (const [viewId, file] of files.entries()) {
      form.set(`image_${viewId}`, file, file.name);
    }
    return request('/api/items', { method: 'POST', body: form });
  },
  updateItem(id: number, payload: ItemPayload, files: Map<number, File>): Promise<Item> {
    if (files.size === 0) {
      return request(`/api/items/${id}`, { method: 'PUT', json: payload });
    }
    const form = new FormData();
    form.set('payload', JSON.stringify(payload));
    for (const [viewId, file] of files.entries()) {
      form.set(`image_${viewId}`, file, file.name);
    }
    return request(`/api/items/${id}`, { method: 'PUT', body: form });
  },
  deleteItem(id: number): Promise<{ deleted: boolean }> {
    return request(`/api/items/${id}`, { method: 'DELETE' });
  },
  listTags(q?: string): Promise<Tag[]> {
    const search = new URLSearchParams();
    if (q && q.trim()) search.set('q', q.trim());
    return request(`/api/tags${search.toString() ? `?${search.toString()}` : ''}`);
  },
  createTag(name: string): Promise<Tag> {
    return request('/api/tags', { method: 'POST', json: { name } });
  },
};
