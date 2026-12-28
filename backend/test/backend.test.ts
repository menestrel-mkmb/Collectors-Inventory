import { FieldDefinition } from '@prisma/client';
import { describe, expect, it, vi } from 'vitest';
import { ApiError } from '../src/common/api-error';
import {
  checkValueShape,
  FieldValueValidator,
  normalizeSelectOptions,
} from '../src/common/field-value.validator';
import { PrismaService } from '../src/prisma/prisma.service';
import { detectImageMime } from '../src/storage/image.util';
import { ItemsFilterService, parseFiltersParam } from '../src/items/items-filter.service';

function makeField(overrides: Partial<FieldDefinition> & { id: number; name: string; fieldType: string }): FieldDefinition {
  return {
    collectionTypeId: 1,
    required: false,
    options: null,
    defaultValue: null,
    position: 0,
    isSystem: false,
    systemKey: null,
    createdAt: new Date(),
    updatedAt: new Date(),
    ...overrides,
  } as FieldDefinition;
}

const baseFields: FieldDefinition[] = [
  makeField({ id: 1, name: 'Nome', fieldType: 'text', required: true, isSystem: true, systemKey: 'name', position: 0 }),
  makeField({
    id: 2,
    name: 'Estado de Conservação',
    fieldType: 'select',
    required: true,
    isSystem: true,
    systemKey: 'conservation',
    options: [{ id: 'good', label: 'Good' }, { id: 'mint', label: 'Mint' }],
    defaultValue: 'good',
    position: 1,
  }),
  makeField({ id: 3, name: 'Ano', fieldType: 'integer', required: false, position: 2 }),
  makeField({ id: 4, name: 'Valor', fieldType: 'decimal', required: false, position: 3 }),
  makeField({ id: 5, name: 'Raro', fieldType: 'boolean', required: false, position: 4 }),
  makeField({ id: 6, name: 'Heróis', fieldType: 'tags', required: false, position: 5 }),
  makeField({ id: 7, name: 'Lançamento', fieldType: 'date', required: false, position: 6 }),
  makeField({ id: 8, name: 'Site', fieldType: 'url', required: false, position: 7 }),
];

function validatorWithTags(existingTagIds: number[] = [10, 11]) {
  const findMany = vi.fn(async ({ where }: { where: { id: { in: number[] } } }) => {
    const allowed = new Set(existingTagIds);
    return where.id.in.filter((id) => allowed.has(id)).map((id) => ({ id }));
  });
  const prisma = { tag: { findMany } } as unknown as PrismaService;
  return { validator: new FieldValueValidator(prisma), findMany };
}

describe('image magic bytes', () => {
  it('detects jpeg, png, webp and rejects others', () => {
    expect(detectImageMime(Buffer.from([0xff, 0xd8, 0xff, 0xe0]))).toEqual({
      mimeType: 'image/jpeg',
      extension: 'jpg',
    });
    expect(detectImageMime(Buffer.from([0x89, 0x50, 0x4e, 0x47, 0x0d, 0x0a, 0x1a, 0x0a]))).toEqual({
      mimeType: 'image/png',
      extension: 'png',
    });
    expect(detectImageMime(Buffer.from('RIFF0000WEBP', 'ascii'))).toEqual({
      mimeType: 'image/webp',
      extension: 'webp',
    });
    expect(detectImageMime(Buffer.from('<svg></svg>'))).toBeNull();
    expect(detectImageMime(Buffer.from('GIF89a'))).toBeNull();
  });
});

describe('field value validation', () => {
  it('validates select options', () => {
    expect(normalizeSelectOptions([{ id: 'a_1', label: 'A' }])).toEqual({
      ok: true,
      value: [{ id: 'a_1', label: 'A' }],
    });
    expect(normalizeSelectOptions([]).ok).toBe(false);
    expect(normalizeSelectOptions([{ id: 'a', label: 'A' }, { id: 'a', label: 'B' }]).ok).toBe(false);
    expect(normalizeSelectOptions([{ id: 'a b', label: 'A' }]).ok).toBe(false);
  });

  it('preserves false and zero and rejects bad types', () => {
    expect(checkValueShape('boolean', null, false)).toEqual({ ok: true, value: false });
    expect(checkValueShape('integer', null, 0)).toEqual({ ok: true, value: 0 });
    expect(checkValueShape('decimal', null, 9.8)).toEqual({ ok: true, value: 9.8 });
    expect(checkValueShape('decimal', null, 9.1234567).ok).toBe(false);
    expect(checkValueShape('integer', null, 1.5).ok).toBe(false);
    expect(checkValueShape('integer', null, '5').ok).toBe(false);
    expect(checkValueShape('date', null, '2026-02-30').ok).toBe(false);
    expect(checkValueShape('date', null, '2024-02-29').ok).toBe(true);
    expect(checkValueShape('url', null, 'javascript:alert(1)').ok).toBe(false);
    expect(checkValueShape('url', null, 'https://example.com/a').ok).toBe(true);
    expect(checkValueShape('select', [{ id: 'good', label: 'Good' }], 'bad').ok).toBe(false);
  });

  it('applies required defaults, does not materialize optional defaults and rejects unknown keys / name in customData', async () => {
    const { validator, findMany } = validatorWithTags();
    const optionalWithDefault = makeField({
      id: 10,
      name: 'Prioridade',
      fieldType: 'integer',
      defaultValue: 5,
      position: 10,
    });
    const fields = [...baseFields, optionalWithDefault];
    const normalized = await validator.validateCustomData(fields, {
      '3': 0,
      '5': false,
      '6': [10, 11, 10],
    });
    expect(normalized).toEqual({
      '2': 'good',
      '3': 0,
      '5': false,
      '6': [10, 11],
    });
    expect(findMany).toHaveBeenCalledTimes(1);

    await expect(
      validator.validateCustomData(baseFields, { '1': 'Nome no lugar errado' }),
    ).rejects.toMatchObject({ statusCode: 400, code: 'VALIDATION_ERROR' });
    await expect(
      validator.validateCustomData(baseFields, { '99': 'x' }),
    ).rejects.toMatchObject({ statusCode: 400, code: 'VALIDATION_ERROR' });
  });

  it('validates template when customData is omitted and bounds tag ids', async () => {
    const requiredText = makeField({ id: 11, name: 'Série', fieldType: 'text', required: true });
    const fields = [...baseFields, requiredText];
    const { validator } = validatorWithTags();
    const withDefault = await validator.validateCustomData(baseFields, undefined);
    expect(withDefault).toEqual({ '2': 'good' });
    await expect(validator.validateCustomData(fields, undefined)).rejects.toMatchObject({
      statusCode: 400,
      code: 'VALIDATION_ERROR',
    });
    await expect(
      validator.validateCustomData(baseFields, {
        '2': 'good',
        '6': [2147483648],
      }),
    ).rejects.toMatchObject({ statusCode: 400, code: 'VALIDATION_ERROR' });
  });

  it('requires required fields without default and validates tags in one query', async () => {
    const requiredLegend = makeField({ id: 9, name: 'Lenda', fieldType: 'text', required: true, position: 9 });
    const fields = [...baseFields, requiredLegend];
    const { validator, findMany } = validatorWithTags([10]);
    await expect(validator.validateCustomData(fields, { '9': '   ' })).rejects.toMatchObject({
      statusCode: 400,
      code: 'VALIDATION_ERROR',
    });
    expect(findMany).not.toHaveBeenCalled();
    await expect(validator.validateCustomData(fields, {})).rejects.toMatchObject({
      statusCode: 400,
      code: 'VALIDATION_ERROR',
    });
    expect(findMany).not.toHaveBeenCalled();
    await expect(validator.validateCustomData(baseFields, { '6': [10, 999] })).rejects.toMatchObject({
      statusCode: 400,
      code: 'VALIDATION_ERROR',
    });
    expect(findMany).toHaveBeenCalledTimes(1);
  });

  it('validates defaults with options', async () => {
    const { validator } = validatorWithTags();
    expect(await validator.validateDefaultValue('select', [{ id: 'a', label: 'A' }], 'a')).toBe('a');
    await expect(validator.validateDefaultValue('select', [{ id: 'a', label: 'A' }], 'b')).rejects.toMatchObject({
      statusCode: 400,
      code: 'VALIDATION_ERROR',
    });
    expect(await validator.validateDefaultValue('boolean', null, false)).toBe(false);
    expect(await validator.validateDefaultValue('text', null, null)).toBeNull();
  });
});

describe('items filter SQL', () => {
  const service = new ItemsFilterService();

  it('parses filters JSON and rejects invalid JSON', () => {
    expect(parseFiltersParam(undefined)).toEqual([]);
    expect(parseFiltersParam('[{"fieldId":3,"op":"eq","value":1}]')).toHaveLength(1);
    expect(() => parseFiltersParam('{bad')).toThrow(ApiError);
  });

  it('builds parameterized conditions with expected values', () => {
    const where = service.buildWhere(
      1,
      baseFields,
      [
        { fieldId: 2, op: 'eq', value: 'good' },
        { fieldId: 3, op: 'gte', value: 1990 },
        { fieldId: 5, op: 'eq', value: false },
        { fieldId: 6, op: 'contains', value: 10 },
        { fieldId: 8, op: 'contains', value: "x' OR 1=1 --" },
      ],
      'spider',
    );
    expect(where.sql).toContain('items.collection_type_id =');
    expect(where.sql).toContain('POSITION(LOWER(');
    expect(where.sql).toContain('jsonb_build_object');
    expect(where.sql).toContain('CAST(');
    expect(where.sql).not.toContain("OR 1=1");
    expect(where.values).toContain('good');
    expect(where.values).toContain('1990');
    expect(where.values).toContain('false');
    expect(where.values).toContain(10);
    expect(where.values).toContain("x' OR 1=1 --");
    expect(where.values).toContain('spider');
  });

  it('supports in filters for text, numbers, dates and select', () => {
    const where = service.buildWhere(1, baseFields, [
      { fieldId: 1, op: 'in', value: ['A', 'B'] },
      { fieldId: 3, op: 'in', value: [1990, 1991] },
      { fieldId: 7, op: 'in', value: ['2020-01-01', '2021-01-01'] },
      { fieldId: 2, op: 'in', value: ['good', 'mint'] },
    ]);
    expect(where.sql).toContain('items.name IN (');
    expect(where.sql).toContain('CAST(');
    expect(where.values).toEqual(
      expect.arrayContaining(['A', 'B', '1990', '1991', '2020-01-01', 'good', 'mint']),
    );
  });

  it('rejects invalid field, operator and values with INVALID_FILTERS', () => {
    const cases: Array<Record<string, unknown>> = [
      { fieldId: 999, op: 'eq', value: 'x' },
      { fieldId: 3, op: 'contains', value: 'x' },
      { fieldId: 6, op: 'eq', value: 1 },
      { fieldId: 3, op: 'eq', value: '1' },
      { fieldId: 7, op: 'gte', value: '2026-02-30' },
      { fieldId: 2, op: 'eq', value: 'not-an-option' },
      { fieldId: 3, op: 'in', value: [] },
      { fieldId: 1, op: 'in', value: [] },
    ];
    for (const filter of cases) {
      try {
        service.buildWhere(1, baseFields, [filter]);
        throw new Error(`expected failure for ${JSON.stringify(filter)}`);
      } catch (error) {
        expect(error).toBeInstanceOf(ApiError);
        expect((error as ApiError).statusCode).toBe(400);
        expect((error as ApiError).code).toBe('INVALID_FILTERS');
      }
    }
  });
});
