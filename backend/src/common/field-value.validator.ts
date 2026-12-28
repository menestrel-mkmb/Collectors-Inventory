import { Injectable } from '@nestjs/common';
import { FieldDefinition, Prisma } from '@prisma/client';
import { PrismaService } from '../prisma/prisma.service';
import { ApiError, ErrorDetail } from './api-error';
import { FieldType, LIMITS, OPTION_ID_PATTERN, SYSTEM_KEYS } from './constants';
import {
  detail,
  isPlainObject,
  isValidDateString,
  isValidHttpUrl,
  normalizeDecimal,
} from './validation';

export interface SelectOption {
  id: string;
  label: string;
}

type ValueCheck = { ok: true; value: unknown } | { ok: false; code: string; message: string };

export function normalizeSelectOptions(
  options: unknown,
): { ok: true; value: SelectOption[] } | { ok: false; message: string } {
  if (!Array.isArray(options) || options.length === 0) {
    return { ok: false, message: 'O campo select precisa de ao menos uma opção.' };
  }
  if (options.length > LIMITS.maxOptions) {
    return { ok: false, message: `Máximo de ${LIMITS.maxOptions} opções por campo.` };
  }
  const normalized: SelectOption[] = [];
  const seen = new Set<string>();
  for (const raw of options) {
    if (!isPlainObject(raw)) {
      return { ok: false, message: 'Cada opção deve ter { id, label }.' };
    }
    const id = typeof raw.id === 'string' ? raw.id.trim() : '';
    const label = typeof raw.label === 'string' ? raw.label.trim() : '';
    if (!OPTION_ID_PATTERN.test(id)) {
      return {
        ok: false,
        message: 'Cada opção precisa de um id de 1 a 64 caracteres (letras, números, _ ou -).',
      };
    }
    if (label.length < 1 || label.length > LIMITS.optionLabel) {
      return { ok: false, message: `Cada label deve ter entre 1 e ${LIMITS.optionLabel} caracteres.` };
    }
    if (seen.has(id)) {
      return { ok: false, message: `Id de opção duplicado: ${id}.` };
    }
    seen.add(id);
    normalized.push({ id, label });
  }
  return { ok: true, value: normalized };
}

export function extractOptionIds(fieldType: string, options: unknown): string[] {
  if (fieldType !== 'select') return [];
  const normalized = normalizeSelectOptions(options);
  if (!normalized.ok) return [];
  return normalized.value.map((option) => option.id);
}

export function isAbsentValue(value: unknown, fieldType?: string): boolean {
  if (value === undefined || value === null) return true;
  if (typeof value === 'string' && value.trim() === '') return true;
  if (fieldType === 'tags' && Array.isArray(value) && value.length === 0) return true;
  return false;
}

export function checkValueShape(
  fieldType: string,
  options: unknown,
  raw: unknown,
): ValueCheck {
  const type = fieldType as FieldType;
  switch (type) {
    case 'text':
    case 'textarea': {
      if (typeof raw !== 'string') return { ok: false, code: 'INVALID_TYPE', message: 'Informe um texto.' };
      const max = type === 'textarea' ? LIMITS.textarea : LIMITS.text;
      const value = type === 'textarea' ? raw : raw.trim();
      if (value.length > max) {
        return { ok: false, code: 'TOO_LONG', message: `Texto excede ${max} caracteres.` };
      }
      return { ok: true, value };
    }
    case 'integer': {
      if (typeof raw !== 'number' || !Number.isInteger(raw) || !Number.isSafeInteger(raw)) {
        return { ok: false, code: 'INVALID_INTEGER', message: 'Informe um número inteiro.' };
      }
      if (Math.abs(raw) > LIMITS.maxIntegerAbs) {
        return { ok: false, code: 'OUT_OF_RANGE', message: 'Número inteiro fora do limite permitido.' };
      }
      return { ok: true, value: raw };
    }
    case 'decimal': {
      if (typeof raw !== 'number' || !Number.isFinite(raw)) {
        return { ok: false, code: 'INVALID_DECIMAL', message: 'Informe um número decimal.' };
      }
      if (Math.abs(raw) > LIMITS.maxDecimalAbs || !normalizeDecimal(raw)) {
        return {
          ok: false,
          code: 'OUT_OF_RANGE',
          message: `Decimal deve ter até ${LIMITS.maxDecimalPlaces} casas e magnitude máxima de ${LIMITS.maxDecimalAbs}.`,
        };
      }
      return { ok: true, value: raw };
    }
    case 'date': {
      if (typeof raw !== 'string' || !isValidDateString(raw)) {
        return { ok: false, code: 'INVALID_DATE', message: 'Informe uma data válida no formato YYYY-MM-DD.' };
      }
      return { ok: true, value: raw };
    }
    case 'boolean': {
      if (typeof raw !== 'boolean') {
        return { ok: false, code: 'INVALID_BOOLEAN', message: 'Informe true ou false.' };
      }
      return { ok: true, value: raw };
    }
    case 'select': {
      const normalized = normalizeSelectOptions(options);
      if (!normalized.ok) {
        return { ok: false, code: 'INVALID_OPTIONS', message: normalized.message };
      }
      if (typeof raw !== 'string' || !normalized.value.some((option) => option.id === raw)) {
        return { ok: false, code: 'INVALID_OPTION', message: 'Selecione uma opção válida.' };
      }
      return { ok: true, value: raw };
    }
    case 'tags': {
      if (!Array.isArray(raw)) {
        return { ok: false, code: 'INVALID_TAGS', message: 'Informe uma lista de ids de tag.' };
      }
      if (raw.length > LIMITS.maxTagsPerItem) {
        return { ok: false, code: 'TOO_MANY_TAGS', message: `Máximo de ${LIMITS.maxTagsPerItem} tags.` };
      }
      const ids: number[] = [];
      const seen = new Set<number>();
      for (const item of raw) {
        if (
          typeof item !== 'number' ||
          !Number.isInteger(item) ||
          item <= 0 ||
          item > LIMITS.maxIntegerAbs
        ) {
          return { ok: false, code: 'INVALID_TAGS', message: 'Cada tag deve ser um id inteiro positivo válido.' };
        }
        if (!seen.has(item)) {
          seen.add(item);
          ids.push(item);
        }
      }
      return { ok: true, value: ids };
    }
    case 'url': {
      if (typeof raw !== 'string') {
        return { ok: false, code: 'INVALID_URL', message: 'Informe uma URL.' };
      }
      const value = raw.trim();
      if (value.length > LIMITS.url || !isValidHttpUrl(value)) {
        return { ok: false, code: 'INVALID_URL', message: 'Informe uma URL http(s) válida.' };
      }
      return { ok: true, value };
    }
    default:
      return { ok: false, code: 'UNKNOWN_FIELD_TYPE', message: 'Tipo de campo desconhecido.' };
  }
}

@Injectable()
export class FieldValueValidator {
  constructor(private readonly prisma: PrismaService) {}

  async validateDefaultValue(
    fieldType: string,
    options: unknown,
    raw: unknown,
    field = 'defaultValue',
  ): Promise<Prisma.InputJsonValue | null> {
    if (raw === undefined || raw === null) return null;
    if (isAbsentValue(raw, fieldType)) return null;
    const check = checkValueShape(fieldType, options, raw);
    if (!check.ok) {
      throw ApiError.badRequest('Valor padrão inválido.', [
        detail(field, check.code, check.message),
      ]);
    }
    if (fieldType === 'tags') {
      const ids = check.value as number[];
      const existing = await this.prisma.tag.findMany({
        where: { id: { in: ids } },
        select: { id: true },
      });
      const existingIds = new Set(existing.map((tag) => tag.id));
      const missing = ids.filter((id) => !existingIds.has(id));
      if (missing.length > 0) {
        throw ApiError.badRequest('Valor padrão inválido.', [
          detail(field, 'TAG_NOT_FOUND', `Tag(s) não encontrada(s): ${missing.join(', ')}.`),
        ]);
      }
    }
    return check.value as Prisma.InputJsonValue;
  }

  async validateCustomData(
    fields: FieldDefinition[],
    rawCustomData: unknown,
  ): Promise<Record<string, unknown>> {
    const input = rawCustomData === undefined || rawCustomData === null ? {} : rawCustomData;
    if (!isPlainObject(input)) {
      throw ApiError.badRequest('Dados inválidos.', [
        detail('customData', 'INVALID_TYPE', 'customData deve ser um objeto.'),
      ]);
    }
    const rawCustomDataObject = input;

    const nameField = fields.find((field) => field.systemKey === SYSTEM_KEYS.name);
    const fieldByKey = new Map(fields.map((field) => [String(field.id), field]));
    const errors: ErrorDetail[] = [];
    const normalized: Record<string, unknown> = {};
    const tagsFields: Array<{ field: FieldDefinition; ids: number[] }> = [];

    for (const key of Object.keys(rawCustomDataObject)) {
      if (nameField && key === String(nameField.id)) {
        errors.push(
          detail(
            `customData.${key}`,
            'NAME_NOT_IN_CUSTOM_DATA',
            'O nome do item deve ser enviado no campo name.',
          ),
        );
      } else if (!fieldByKey.has(key)) {
        errors.push(detail(`customData.${key}`, 'UNKNOWN_FIELD', 'Campo desconhecido para este tipo.'));
      }
    }

    for (const field of fields) {
      if (field.systemKey === SYSTEM_KEYS.name) continue;
      const key = String(field.id);
      const rawValue = rawCustomDataObject[key];
      if (isAbsentValue(rawValue, field.fieldType)) {
        if (field.required) {
          if (field.defaultValue !== null && field.defaultValue !== undefined) {
            const defaultCheck = checkValueShape(field.fieldType, field.options, field.defaultValue);
            if (defaultCheck.ok) {
              normalized[key] = defaultCheck.value;
              if (field.fieldType === 'tags') {
                tagsFields.push({ field, ids: defaultCheck.value as number[] });
              }
            } else {
              errors.push(
                detail(`customData.${key}`, 'REQUIRED', `O campo "${field.name}" é obrigatório.`),
              );
            }
          } else {
            errors.push(
              detail(`customData.${key}`, 'REQUIRED', `O campo "${field.name}" é obrigatório.`),
            );
          }
        }
        continue;
      }

      const check = checkValueShape(field.fieldType, field.options, rawValue);
      if (!check.ok) {
        errors.push(
          detail(`customData.${key}`, check.code, `"${field.name}": ${check.message}`),
        );
        continue;
      }
      normalized[key] = check.value;
      if (field.fieldType === 'tags') {
        tagsFields.push({ field, ids: check.value as number[] });
      }
    }

    if (tagsFields.length > 0) {
      const allIds = Array.from(new Set(tagsFields.flatMap((entry) => entry.ids)));
      if (allIds.length > 0) {
        const existing = await this.prisma.tag.findMany({
          where: { id: { in: allIds } },
          select: { id: true },
        });
        const existingIds = new Set(existing.map((tag) => tag.id));
        for (const entry of tagsFields) {
          const missing = entry.ids.filter((id) => !existingIds.has(id));
          if (missing.length > 0) {
            errors.push(
              detail(
                `customData.${entry.field.id}`,
                'TAG_NOT_FOUND',
                `Tag(s) não encontrada(s): ${missing.join(', ')}.`,
              ),
            );
          }
        }
      }
    }

    if (errors.length > 0) {
      throw ApiError.badRequest('Dados inválidos.', errors);
    }
    return normalized;
  }
}
