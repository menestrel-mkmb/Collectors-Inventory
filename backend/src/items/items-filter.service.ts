import { Injectable } from '@nestjs/common';
import { FieldDefinition, Prisma } from '@prisma/client';
import { ApiError } from '../common/api-error';
import { LIMITS, SYSTEM_KEYS } from '../common/constants';
import { normalizeSelectOptions } from '../common/field-value.validator';
import {
  detail,
  isPlainObject,
  isValidDateString,
} from '../common/validation';

const ALLOWED_OPS: Record<string, string[]> = {
  text: ['eq', 'contains', 'in'],
  textarea: ['eq', 'contains', 'in'],
  url: ['eq', 'contains', 'in'],
  integer: ['eq', 'gte', 'lte', 'in'],
  decimal: ['eq', 'gte', 'lte', 'in'],
  date: ['eq', 'gte', 'lte', 'in'],
  boolean: ['eq'],
  select: ['eq', 'in'],
  tags: ['contains'],
};

function filterError(index: number, part: string, code: string, message: string): ApiError {
  return new ApiError(400, 'INVALID_FILTERS', 'Filtros inválidos.', [
    detail(`filters[${index}]${part ? `.${part}` : ''}`, code, message),
  ]);
}

function joinSql(parts: Prisma.Sql[], separator: 'AND' | ','): Prisma.Sql {
  if (parts.length === 0) return Prisma.sql``;
  const sep = separator === 'AND' ? Prisma.sql` AND ` : Prisma.sql`, `;
  let result = parts[0];
  for (let i = 1; i < parts.length; i += 1) {
    result = Prisma.sql`${result}${sep}${parts[i]}`;
  }
  return result;
}

export function parseFiltersParam(raw: unknown): unknown[] {
  if (raw === undefined || raw === null) return [];
  if (typeof raw !== 'string') {
    throw new ApiError(400, 'INVALID_FILTERS', 'Filtros inválidos.', [
      detail('filters', 'INVALID_FILTERS', 'filters deve ser um único JSON.'),
    ]);
  }
  if (raw.trim() === '') return [];
  let parsed: unknown;
  try {
    parsed = JSON.parse(raw);
  } catch {
    throw new ApiError(400, 'INVALID_FILTERS', 'Filtros inválidos.', [
      detail('filters', 'INVALID_FILTERS', 'filters deve ser um JSON válido.'),
    ]);
  }
  if (!Array.isArray(parsed)) {
    throw new ApiError(400, 'INVALID_FILTERS', 'Filtros inválidos.', [
      detail('filters', 'INVALID_FILTERS', 'filters deve ser uma lista.'),
    ]);
  }
  return parsed;
}

@Injectable()
export class ItemsFilterService {
  buildWhere(
    collectionTypeId: number,
    fields: FieldDefinition[],
    rawFilters: unknown[],
    q?: string,
  ): Prisma.Sql {
    if (!Array.isArray(rawFilters)) {
      throw new ApiError(400, 'INVALID_FILTERS', 'Filtros inválidos.', [
        detail('filters', 'INVALID_FILTERS', 'filters deve ser uma lista.'),
      ]);
    }
    if (rawFilters.length > LIMITS.maxFilters) {
      throw new ApiError(400, 'INVALID_FILTERS', 'Filtros inválidos.', [
        detail('filters', 'TOO_MANY_FILTERS', `Máximo de ${LIMITS.maxFilters} filtros.`),
      ]);
    }

    const conditions: Prisma.Sql[] = [Prisma.sql`items.collection_type_id = ${collectionTypeId}`];

    if (q !== undefined && q !== null) {
      if (typeof q !== 'string') {
        throw ApiError.badRequest('Busca inválida.', [
          detail('q', 'INVALID_VALUE', 'Busca inválida.'),
        ]);
      }
      if (q.length > LIMITS.q) {
        throw ApiError.badRequest('Busca inválida.', [
          detail('q', 'TOO_LONG', `A busca deve ter até ${LIMITS.q} caracteres.`),
        ]);
      }
      const term = q.trim();
      if (term.length > 0) {
        conditions.push(Prisma.sql`POSITION(LOWER(${term}) IN LOWER(items.name)) > 0`);
      }
    }

    const fieldById = new Map(fields.map((field) => [field.id, field]));

    rawFilters.forEach((rawFilter, index) => {
      if (!isPlainObject(rawFilter)) {
        throw filterError(index, '', 'INVALID_FILTER', 'Cada filtro deve ser um objeto.');
      }
      const fieldIdRaw = rawFilter.fieldId;
      const fieldId =
        typeof fieldIdRaw === 'number'
          ? fieldIdRaw
          : typeof fieldIdRaw === 'string' && /^\d+$/.test(fieldIdRaw.trim())
            ? Number(fieldIdRaw.trim())
            : NaN;
      const field = Number.isInteger(fieldId) ? fieldById.get(fieldId) : undefined;
      if (!field) {
        throw filterError(
          index,
          'fieldId',
          'INVALID_FILTER_FIELD',
          'Campo não pertence ao tipo de coleção.',
        );
      }
      const op = rawFilter.op;
      if (typeof op !== 'string') {
        throw filterError(index, 'op', 'INVALID_FILTER_OPERATOR', 'Operador inválido.');
      }
      const isNameField =
        field.systemKey === SYSTEM_KEYS.name ||
        (field.isSystem && !field.systemKey && field.fieldType === 'text' && field.name === 'Nome');
      const type = isNameField ? 'text' : field.fieldType;
      const allowedOps = ALLOWED_OPS[type] ?? [];
      if (!allowedOps.includes(op)) {
        throw filterError(
          index,
          'op',
          'INVALID_FILTER_OPERATOR',
          `Operador "${op}" não é permitido para o tipo ${type}.`,
        );
      }

      const key = String(field.id);
      const column = isNameField
        ? Prisma.sql`items.name`
        : Prisma.sql`(items.custom_data ->> ${key})`;

      const value = rawFilter.value;

      if (op === 'eq') {
        if (isPlainObject(value) || Array.isArray(value) || value === undefined || value === null) {
          throw filterError(index, 'value', 'INVALID_FILTER_VALUE', 'Valor inválido para eq.');
        }
        if (type === 'boolean') {
          if (typeof value !== 'boolean') {
            throw filterError(index, 'value', 'INVALID_FILTER_VALUE', 'Use true ou false.');
          }
          conditions.push(Prisma.sql`${column} = ${value ? 'true' : 'false'}`);
        } else if (type === 'integer' || type === 'decimal') {
          const numeric = this.validateNumber(type, value, index);
          conditions.push(Prisma.sql`CAST(${column} AS numeric) = CAST(${String(numeric)} AS numeric)`);
        } else {
          const text = this.validateScalarString(field, type, value, index);
          conditions.push(Prisma.sql`${column} = ${text}`);
        }
      } else if (op === 'contains') {
        if (type === 'tags') {
          if (
            typeof value !== 'number' ||
            !Number.isInteger(value) ||
            value <= 0 ||
            value > LIMITS.maxIntegerAbs
          ) {
            throw filterError(index, 'value', 'INVALID_FILTER_VALUE', 'Informe um id inteiro de tag válido.');
          }
          conditions.push(
            Prisma.sql`items.custom_data @> jsonb_build_object(${key}::text, jsonb_build_array(${value}::int))`,
          );
        } else {
          if (typeof value !== 'string' || value.trim() === '') {
            throw filterError(index, 'value', 'INVALID_FILTER_VALUE', 'Informe um texto não vazio.');
          }
          const max = type === 'textarea' ? LIMITS.textarea : type === 'url' ? LIMITS.url : LIMITS.text;
          if (value.length > max) {
            throw filterError(index, 'value', 'INVALID_FILTER_VALUE', 'Texto de filtro muito longo.');
          }
          conditions.push(
            Prisma.sql`POSITION(LOWER(${value}) IN LOWER(${column})) > 0`,
          );
        }
      } else if (op === 'in') {
        if (!Array.isArray(value) || value.length === 0) {
          throw filterError(index, 'value', 'INVALID_FILTER_VALUE', 'Informe uma lista não vazia.');
        }
        if (value.length > LIMITS.maxInValues) {
          throw filterError(
            index,
            'value',
            'INVALID_FILTER_VALUE',
            `Máximo de ${LIMITS.maxInValues} valores em in.`,
          );
        }
        if (type === 'integer' || type === 'decimal') {
          const nums = Array.from(
            new Set(value.map((item) => this.validateNumber(type, item, index))),
          );
          const numericParts = nums.map((num) => Prisma.sql`CAST(${String(num)} AS numeric)`);
          conditions.push(
            Prisma.sql`CAST(${column} AS numeric) IN (${joinSql(numericParts, ',')})`,
          );
        } else {
          const strings = Array.from(
            new Set(value.map((item) => this.validateScalarString(field, type, item, index))),
          );
          const stringParts = strings.map((text) => Prisma.sql`${text}`);
          conditions.push(Prisma.sql`${column} IN (${joinSql(stringParts, ',')})`);
        }
      } else if (op === 'gte' || op === 'lte') {
        const comparator = op === 'gte' ? Prisma.sql`>=` : Prisma.sql`<=`;
        if (type === 'date') {
          if (typeof value !== 'string' || !isValidDateString(value)) {
            throw filterError(index, 'value', 'INVALID_FILTER_VALUE', 'Informe uma data YYYY-MM-DD válida.');
          }
          conditions.push(
            Prisma.sql`CAST(${column} AS date) ${comparator} CAST(${value} AS date)`,
          );
        } else {
          const numeric = this.validateNumber(type, value, index);
          conditions.push(
            Prisma.sql`CAST(${column} AS numeric) ${comparator} CAST(${String(numeric)} AS numeric)`,
          );
        }
      }
    });

    return Prisma.sql`WHERE ${joinSql(conditions, 'AND')}`;
  }

  private validateNumber(type: string, value: unknown, index: number): number {
    if (typeof value !== 'number' || !Number.isFinite(value)) {
      throw filterError(index, 'value', 'INVALID_FILTER_VALUE', 'Informe um número válido.');
    }
    if (type === 'integer') {
      if (!Number.isInteger(value) || Math.abs(value) > LIMITS.maxIntegerAbs) {
        throw filterError(index, 'value', 'INVALID_FILTER_VALUE', 'Informe um inteiro dentro do limite.');
      }
    } else if (Math.abs(value) > LIMITS.maxDecimalAbs) {
      throw filterError(index, 'value', 'INVALID_FILTER_VALUE', 'Número fora do limite permitido.');
    }
    return value;
  }

  private validateScalarString(
    field: FieldDefinition,
    type: string,
    value: unknown,
    index: number,
  ): string {
    if (typeof value !== 'string') {
      throw filterError(index, 'value', 'INVALID_FILTER_VALUE', 'Informe um texto.');
    }
    if (type === 'date') {
      if (!isValidDateString(value)) {
        throw filterError(index, 'value', 'INVALID_FILTER_VALUE', 'Informe uma data YYYY-MM-DD válida.');
      }
      return value;
    }
    if (type === 'select') {
      const normalized = normalizeSelectOptions(field.options);
      const options = normalized.ok ? normalized.value : [];
      if (!options.some((option) => option.id === value)) {
        throw filterError(index, 'value', 'INVALID_FILTER_VALUE', 'Selecione uma opção válida.');
      }
      return value;
    }
    if (type === 'url') {
      if (value.length > LIMITS.url) {
        throw filterError(index, 'value', 'INVALID_FILTER_VALUE', 'URL muito longa.');
      }
      return value;
    }
    if (value.length > LIMITS.text && type !== 'textarea') {
      throw filterError(index, 'value', 'INVALID_FILTER_VALUE', 'Texto muito longo.');
    }
    if (type === 'textarea' && value.length > LIMITS.textarea) {
      throw filterError(index, 'value', 'INVALID_FILTER_VALUE', 'Texto muito longo.');
    }
    return value;
  }
}
