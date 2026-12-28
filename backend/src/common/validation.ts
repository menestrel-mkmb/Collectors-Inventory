import { ApiError, ErrorDetail } from './api-error';

export function isPlainObject(value: unknown): value is Record<string, unknown> {
  return typeof value === 'object' && value !== null && !Array.isArray(value);
}

export function parseIdValue(value: unknown, field = 'id'): number {
  let parsed: number;
  if (typeof value === 'number') {
    parsed = value;
  } else if (typeof value === 'string' && /^\d+$/.test(value.trim())) {
    parsed = Number(value.trim());
  } else {
    throw ApiError.badRequest('Identificador inválido.', [
      { field, code: 'INVALID_ID', message: 'Identificador inválido.' },
    ]);
  }
  if (!Number.isInteger(parsed) || parsed <= 0 || parsed > 2147483647) {
    throw ApiError.badRequest('Identificador inválido.', [
      { field, code: 'INVALID_ID', message: 'Identificador inválido.' },
    ]);
  }
  return parsed;
}

export function parseIntegerField(
  value: unknown,
  field: string,
  opts: { min?: number; max?: number; defaultValue?: number; code?: string } = {},
): number {
  if (value === undefined || value === null) {
    if (opts.defaultValue !== undefined) return opts.defaultValue;
    throw ApiError.badRequest('Campo obrigatório.', [
      { field, code: 'REQUIRED', message: 'Campo obrigatório.' },
    ]);
  }
  const parsed = typeof value === 'number' ? value : typeof value === 'string' && /^-?\d+$/.test(value.trim()) ? Number(value.trim()) : NaN;
  if (!Number.isInteger(parsed) || !Number.isSafeInteger(parsed)) {
    throw ApiError.badRequest('Número inteiro inválido.', [
      { field, code: opts.code ?? 'INVALID_INTEGER', message: 'Informe um número inteiro válido.' },
    ]);
  }
  if (opts.min !== undefined && parsed < opts.min) {
    throw ApiError.badRequest('Valor fora do intervalo permitido.', [
      { field, code: opts.code ?? 'OUT_OF_RANGE', message: `Valor mínimo: ${opts.min}.` },
    ]);
  }
  if (opts.max !== undefined && parsed > opts.max) {
    throw ApiError.badRequest('Valor fora do intervalo permitido.', [
      { field, code: opts.code ?? 'OUT_OF_RANGE', message: `Valor máximo: ${opts.max}.` },
    ]);
  }
  return parsed;
}

export function parseNameString(
  value: unknown,
  field: string,
  min: number,
  max: number,
  code = 'INVALID_VALUE',
): string {
  if (typeof value !== 'string') {
    throw ApiError.badRequest('Texto inválido.', [
      { field, code, message: 'Informe um texto válido.' },
    ]);
  }
  const normalized = value.trim().replace(/\s+/g, ' ');
  if (normalized.length < min || normalized.length > max) {
    throw ApiError.badRequest('Texto inválido.', [
      { field, code, message: `Use entre ${min} e ${max} caracteres.` },
    ]);
  }
  return normalized;
}

export function isValidDateString(value: string): boolean {
  if (!/^\d{4}-\d{2}-\d{2}$/.test(value)) return false;
  const [y, m, d] = value.split('-').map(Number);
  if (y < 1000 || y > 9999 || m < 1 || m > 12 || d < 1 || d > 31) return false;
  const date = new Date(Date.UTC(y, m - 1, d));
  return date.getUTCFullYear() === y && date.getUTCMonth() === m - 1 && date.getUTCDate() === d;
}

export function isValidHttpUrl(value: string): boolean {
  try {
    const url = new URL(value);
    return url.protocol === 'http:' || url.protocol === 'https:';
  } catch {
    return false;
  }
}

export function normalizeDecimal(value: number): boolean {
  if (!Number.isFinite(value) || Math.abs(value) > 1_000_000_000_000) return false;
  return Number(value.toFixed(6)) === value;
}

export function detail(field: string, code: string, message: string, extra?: Record<string, unknown>): ErrorDetail {
  return { field, code, message, ...(extra ?? {}) };
}
