import { Injectable, Logger } from '@nestjs/common';
import { CollectionType, FieldDefinition, Prisma } from '@prisma/client';
import { ApiError, ErrorDetail } from '../common/api-error';
import {
  CONSERVATION_OPTIONS,
  FIELD_TYPES,
  LIMITS,
  SYSTEM_FIELD_NAMES,
  SYSTEM_KEYS,
} from '../common/constants';
import {
  extractOptionIds,
  FieldValueValidator,
  normalizeSelectOptions,
  SelectOption,
} from '../common/field-value.validator';
import {
  detail,
  isPlainObject,
  parseIntegerField,
  parseNameString,
} from '../common/validation';
import { PrismaService } from '../prisma/prisma.service';
import { StorageService } from '../storage/storage.service';

function jsonOrDbNull(value: unknown): Prisma.InputJsonValue | typeof Prisma.DbNull {
  if (value === null || value === undefined) return Prisma.DbNull;
  return value as Prisma.InputJsonValue;
}

@Injectable()
export class CollectionTypesService {
  private readonly logger = new Logger(CollectionTypesService.name);

  constructor(
    private readonly prisma: PrismaService,
    private readonly storage: StorageService,
    private readonly validator: FieldValueValidator,
  ) {}

  async listTypes() {
    const [types, sums] = await Promise.all([
      this.prisma.collectionType.findMany({
        orderBy: [{ name: 'asc' }, { id: 'asc' }],
        include: {
          _count: { select: { fields: true, imageViews: true, items: true } },
        },
      }),
      this.prisma.item.groupBy({
        by: ['collectionTypeId'],
        _sum: { quantity: true },
      }),
    ]);
    const sumByType = new Map(sums.map((row) => [row.collectionTypeId, row._sum.quantity ?? 0]));
    return types.map((type) => ({
      id: type.id,
      name: type.name,
      description: type.description,
      itemCount: type._count.items,
      totalQuantity: sumByType.get(type.id) ?? 0,
      fieldCount: type._count.fields,
      imageViewCount: type._count.imageViews,
      createdAt: type.createdAt,
      updatedAt: type.updatedAt,
    }));
  }

  async getTypeDetail(id: number) {
    const type = await this.prisma.collectionType.findUnique({
      where: { id },
      include: {
        fields: { orderBy: [{ position: 'asc' }, { id: 'asc' }] },
        imageViews: { orderBy: [{ position: 'asc' }, { id: 'asc' }] },
      },
    });
    if (!type) throw ApiError.notFound('Tipo de coleção não encontrado.');

    const [aggregate, fieldUsage, imageUsage] = await Promise.all([
      this.prisma.item.aggregate({
        where: { collectionTypeId: id },
        _count: { _all: true },
        _sum: { quantity: true },
      }),
      this.fieldUsageMap(id),
      this.viewImageUsageMap(id),
    ]);

    const itemCount = aggregate._count._all;
    return {
      id: type.id,
      name: type.name,
      description: type.description,
      itemCount,
      totalQuantity: aggregate._sum.quantity ?? 0,
      fields: type.fields.map((field) =>
        this.serializeField(
          field,
          field.systemKey === SYSTEM_KEYS.name ? itemCount : (fieldUsage.get(String(field.id)) ?? 0),
        ),
      ),
      imageViews: type.imageViews.map((view) => ({
        id: view.id,
        collectionTypeId: view.collectionTypeId,
        name: view.name,
        position: view.position,
        usageCount: imageUsage.get(view.id) ?? 0,
        createdAt: view.createdAt,
      })),
      createdAt: type.createdAt,
      updatedAt: type.updatedAt,
    };
  }

  async createType(body: unknown) {
    if (!isPlainObject(body)) {
      throw ApiError.badRequest('Dados inválidos.', [
        detail('body', 'INVALID_TYPE', 'Envie um objeto JSON.'),
      ]);
    }
    const name = this.validateTypeName(body.name);
    const description = this.validateDescription(body.description);
    const duplicate = await this.prisma.collectionType.findFirst({
      where: { name: { equals: name, mode: 'insensitive' } },
      select: { id: true },
    });
    if (duplicate) {
      throw ApiError.conflict('COLLECTION_TYPE_EXISTS', 'Já existe um tipo de coleção com este nome.', [
        detail('name', 'COLLECTION_TYPE_EXISTS', 'Já existe um tipo de coleção com este nome.'),
      ]);
    }

    const created = await this.prisma.$transaction(async (tx) => {
      const type = await tx.collectionType.create({
        data: { name, description },
      });
      await tx.fieldDefinition.createMany({
        data: [
          {
            collectionTypeId: type.id,
            name: SYSTEM_FIELD_NAMES.name,
            fieldType: 'text',
            required: true,
            position: 0,
            isSystem: true,
            systemKey: SYSTEM_KEYS.name,
          },
          {
            collectionTypeId: type.id,
            name: SYSTEM_FIELD_NAMES.conservation,
            fieldType: 'select',
            required: true,
            position: 1,
            isSystem: true,
            systemKey: SYSTEM_KEYS.conservation,
            options: CONSERVATION_OPTIONS as unknown as Prisma.InputJsonValue,
            defaultValue: 'good',
          },
        ],
      });
      await tx.collectionImageView.create({
        data: { collectionTypeId: type.id, name: 'Principal', position: 0 },
      });
      return type;
    });
    return this.getTypeDetail(created.id);
  }

  async updateType(id: number, body: unknown) {
    const existing = await this.prisma.collectionType.findUnique({ where: { id } });
    if (!existing) throw ApiError.notFound('Tipo de coleção não encontrado.');
    if (!isPlainObject(body)) {
      throw ApiError.badRequest('Dados inválidos.', [
        detail('body', 'INVALID_TYPE', 'Envie um objeto JSON.'),
      ]);
    }
    const data: { name?: string; description?: string | null } = {};
    if (body.name !== undefined) {
      const name = this.validateTypeName(body.name);
      const duplicate = await this.prisma.collectionType.findFirst({
        where: { name: { equals: name, mode: 'insensitive' }, id: { not: id } },
        select: { id: true },
      });
      if (duplicate) {
        throw ApiError.conflict('COLLECTION_TYPE_EXISTS', 'Já existe um tipo de coleção com este nome.', [
          detail('name', 'COLLECTION_TYPE_EXISTS', 'Já existe um tipo de coleção com este nome.'),
        ]);
      }
      data.name = name;
    }
    if (body.description !== undefined) {
      data.description = this.validateDescription(body.description);
    }
    if (Object.keys(data).length > 0) {
      await this.prisma.collectionType.update({ where: { id }, data });
    }
    return this.getTypeDetail(id);
  }

  async deleteType(id: number, force: boolean) {
    const type = await this.prisma.collectionType.findUnique({
      where: { id },
      include: { _count: { select: { items: true } } },
    });
    if (!type) throw ApiError.notFound('Tipo de coleção não encontrado.');
    const itemCount = type._count.items;
    if (itemCount > 0 && !force) {
      throw ApiError.conflict(
        'COLLECTION_TYPE_HAS_ITEMS',
        `Este tipo possui ${itemCount} item(ns). Exclua-os antes ou use a exclusão forçada.`,
        [
          detail(
            'force',
            'COLLECTION_TYPE_HAS_ITEMS',
            `Este tipo possui ${itemCount} item(ns).`,
            { itemCount },
          ),
        ],
      );
    }

    const images = await this.prisma.itemImage.findMany({
      where: { item: { collectionTypeId: id } },
      select: { filePath: true },
    });
    const keys = images.map((image) => image.filePath);

    await this.prisma.$transaction(async (tx) => {
      await tx.item.deleteMany({ where: { collectionTypeId: id } });
      await tx.collectionType.delete({ where: { id } });
    });

    const result = await this.storage.deleteObjects(keys);
    if (result.failed > 0) {
      this.logger.warn(
        `Exclusão forçada do tipo ${id} deixou ${result.failed} objeto(s) no bucket: ${result.failedKeys.slice(0, 20).join(', ')}`,
      );
    }
    return {
      deleted: true,
      deletedItems: itemCount,
      deletedObjects: result.deleted,
      failedObjects: result.failed,
      failedKeys: result.failedKeys,
    };
  }

  async listFields(typeId: number) {
    await this.requireType(typeId);
    const fields = await this.prisma.fieldDefinition.findMany({
      where: { collectionTypeId: typeId },
      orderBy: [{ position: 'asc' }, { id: 'asc' }],
    });
    const [aggregate, usage] = await Promise.all([
      this.prisma.item.count({ where: { collectionTypeId: typeId } }),
      this.fieldUsageMap(typeId),
    ]);
    return fields.map((field) =>
      this.serializeField(
        field,
        field.systemKey === SYSTEM_KEYS.name ? aggregate : (usage.get(String(field.id)) ?? 0),
      ),
    );
  }

  async createField(typeId: number, body: unknown) {
    await this.requireType(typeId);
    if (!isPlainObject(body)) {
      throw ApiError.badRequest('Dados inválidos.', [
        detail('body', 'INVALID_TYPE', 'Envie um objeto JSON.'),
      ]);
    }
    const count = await this.prisma.fieldDefinition.count({ where: { collectionTypeId: typeId } });
    if (count >= LIMITS.maxFieldsPerType) {
      throw ApiError.badRequest('Limite de campos atingido.', [
        detail('name', 'LIMIT_REACHED', `Máximo de ${LIMITS.maxFieldsPerType} campos por tipo.`),
      ]);
    }
    const name = parseNameString(body.name, 'name', 1, LIMITS.fieldName, 'INVALID_FIELD_NAME');
    const fieldType = this.validateFieldType(body.fieldType);
    const required = this.validateBoolean(body.required, 'required', false);
    const { options, defaultValue } = await this.validateFieldOptionsAndDefault(
      fieldType,
      body.options,
      body.defaultValue,
      { optionsProvided: body.options !== undefined, defaultProvided: body.defaultValue !== undefined },
    );
    let position: number;
    if (body.position !== undefined) {
      position = parseIntegerField(body.position, 'position', { min: 0 });
    } else {
      const max = await this.prisma.fieldDefinition.aggregate({
        where: { collectionTypeId: typeId },
        _max: { position: true },
      });
      position = (max._max.position ?? -1) + 1;
    }
    const duplicate = await this.prisma.fieldDefinition.findFirst({
      where: { collectionTypeId: typeId, name: { equals: name, mode: 'insensitive' } },
      select: { id: true },
    });
    if (duplicate) {
      throw ApiError.conflict('FIELD_EXISTS', 'Já existe um campo com este nome neste tipo.', [
        detail('name', 'FIELD_EXISTS', 'Já existe um campo com este nome neste tipo.'),
      ]);
    }
    const field = await this.prisma.fieldDefinition.create({
      data: {
        collectionTypeId: typeId,
        name,
        fieldType,
        required,
        options: options && fieldType === 'select' ? jsonOrDbNull(options) : Prisma.DbNull,
        defaultValue: jsonOrDbNull(defaultValue),
        position,
        isSystem: false,
        systemKey: null,
      },
    });
    return this.serializeField(field, 0);
  }

  async updateField(typeId: number, fieldId: number, body: unknown) {
    await this.requireType(typeId);
    const existing = await this.prisma.fieldDefinition.findFirst({
      where: { id: fieldId, collectionTypeId: typeId },
    });
    if (!existing) throw ApiError.notFound('Campo não encontrado.');
    if (!isPlainObject(body)) {
      throw ApiError.badRequest('Dados inválidos.', [
        detail('body', 'INVALID_TYPE', 'Envie um objeto JSON.'),
      ]);
    }
    if (body.fieldType !== undefined && body.fieldType !== existing.fieldType) {
      throw ApiError.conflict('FIELD_TYPE_IMMUTABLE', 'O tipo do campo não pode ser alterado.', [
        detail('fieldType', 'FIELD_TYPE_IMMUTABLE', 'O tipo do campo não pode ser alterado.'),
      ]);
    }
    if (body.isSystem !== undefined && body.isSystem !== existing.isSystem) {
      throw ApiError.conflict('SYSTEM_FIELD_LOCKED', 'Campo de sistema não pode ser alterado.', [
        detail('isSystem', 'SYSTEM_FIELD_LOCKED', 'Campo de sistema não pode ser alterado.'),
      ]);
    }

    const data: Prisma.FieldDefinitionUpdateInput = {};

    if (body.name !== undefined) {
      const name = parseNameString(body.name, 'name', 1, LIMITS.fieldName, 'INVALID_FIELD_NAME');
      if (name !== existing.name) {
        if (existing.isSystem) {
          throw ApiError.conflict('SYSTEM_FIELD_LOCKED', 'O nome de um campo de sistema não pode ser alterado.', [
            detail('name', 'SYSTEM_FIELD_LOCKED', 'O nome de um campo de sistema não pode ser alterado.'),
          ]);
        }
        const duplicate = await this.prisma.fieldDefinition.findFirst({
          where: {
            collectionTypeId: typeId,
            name: { equals: name, mode: 'insensitive' },
            id: { not: existing.id },
          },
          select: { id: true },
        });
        if (duplicate) {
          throw ApiError.conflict('FIELD_EXISTS', 'Já existe um campo com este nome neste tipo.', [
            detail('name', 'FIELD_EXISTS', 'Já existe um campo com este nome neste tipo.'),
          ]);
        }
        data.name = name;
      }
    }

    if (body.required !== undefined) {
      if (typeof body.required !== 'boolean') {
        throw ApiError.badRequest('Dados inválidos.', [
          detail('required', 'INVALID_TYPE', 'required deve ser booleano.'),
        ]);
      }
      if (existing.isSystem && body.required !== existing.required) {
        throw ApiError.conflict('SYSTEM_FIELD_LOCKED', 'A obrigatoriedade de um campo de sistema não pode ser alterada.', [
          detail('required', 'SYSTEM_FIELD_LOCKED', 'A obrigatoriedade de um campo de sistema não pode ser alterada.'),
        ]);
      }
      if (body.required !== existing.required) data.required = body.required;
    }

    if (body.position !== undefined) {
      const position = parseIntegerField(body.position, 'position', { min: 0 });
      if (position !== existing.position) data.position = position;
    }

    const optionsTouched = body.options !== undefined;
    let effectiveOptions: SelectOption[] | null = null;
    if (existing.fieldType === 'select') {
      const source = optionsTouched ? body.options : existing.options;
      const normalized = normalizeSelectOptions(source);
      if (!normalized.ok) {
        throw ApiError.badRequest('Options inválidas.', [
          detail('options', 'INVALID_OPTIONS', normalized.message),
        ]);
      }
      effectiveOptions = normalized.value;

      if (optionsTouched) {
        const oldIds = extractOptionIds('select', existing.options);
        const newIds = new Set(effectiveOptions.map((option) => option.id));
        const removed = oldIds.filter((oldId) => !newIds.has(oldId));
        if (removed.length > 0) {
          const count = await this.countItemsUsingSelectValues(typeId, existing.id, removed);
          if (count > 0) {
            throw ApiError.conflict(
              'SELECT_OPTION_IN_USE',
              `A opção "${removed[0]}" está em uso em ${count} item(ns) e não pode ser removida.`,
              [
                detail(
                  'options',
                  'SELECT_OPTION_IN_USE',
                  `A opção "${removed[0]}" está em uso em ${count} item(ns).`,
                  { optionId: removed[0], usageCount: count },
                ),
              ],
            );
          }
          const existingDefault = existing.defaultValue;
          if (body.defaultValue === undefined && typeof existingDefault === 'string' && removed.includes(existingDefault)) {
            throw ApiError.conflict(
              'SELECT_OPTION_IN_USE',
              `A opção "${existingDefault}" é o valor padrão do campo e não pode ser removida.`,
              [
                detail(
                  'options',
                  'SELECT_OPTION_IN_USE',
                  `A opção "${existingDefault}" é o valor padrão do campo.`,
                  { optionId: existingDefault, usageCount: 0 },
                ),
              ],
            );
          }
        }
        data.options = jsonOrDbNull(effectiveOptions);
      }
    } else if (optionsTouched && body.options !== null) {
      throw ApiError.badRequest('Options inválidas.', [
        detail('options', 'INVALID_OPTIONS', 'Options só se aplicam a campos do tipo select.'),
      ]);
    }

    let effectiveDefault: Prisma.InputJsonValue | null = (existing.defaultValue ?? null) as
      | Prisma.InputJsonValue
      | null;
    if (body.defaultValue !== undefined) {
      effectiveDefault = await this.validator.validateDefaultValue(
        existing.fieldType,
        effectiveOptions,
        body.defaultValue,
      );
    }
    if (body.defaultValue !== undefined) {
      data.defaultValue = jsonOrDbNull(effectiveDefault);
    }

    if (Object.keys(data).length > 0) {
      await this.prisma.fieldDefinition.update({ where: { id: existing.id }, data });
    }
    const updated = await this.prisma.fieldDefinition.findUniqueOrThrow({ where: { id: existing.id } });
    const usage = await this.fieldUsageCount(typeId, updated);
    return this.serializeField(updated, usage);
  }

  async deleteField(typeId: number, fieldId: number) {
    await this.requireType(typeId);
    const existing = await this.prisma.fieldDefinition.findFirst({
      where: { id: fieldId, collectionTypeId: typeId },
    });
    if (!existing) throw ApiError.notFound('Campo não encontrado.');
    if (existing.isSystem) {
      throw ApiError.conflict('SYSTEM_FIELD_LOCKED', 'Campos de sistema não podem ser excluídos.', [
        detail('fieldId', 'SYSTEM_FIELD_LOCKED', 'Campos de sistema não podem ser excluídos.'),
      ]);
    }

    const key = String(existing.id);
    const allFields = await this.prisma.fieldDefinition.findMany({
      where: { collectionTypeId: typeId },
      orderBy: [{ position: 'asc' }, { id: 'asc' }],
    });
    const remainingFields = allFields.filter((field) => field.id !== existing.id);

    const affected = await this.prisma.$queryRaw<Array<{ count: number }>>(Prisma.sql`
      SELECT COUNT(*)::int AS count FROM items
      WHERE collection_type_id = ${typeId} AND jsonb_exists(custom_data, ${key}::text)
    `);
    const affectedItems = affected[0]?.count ?? 0;

    const remainingTagKeys = remainingFields
      .filter((field) => field.fieldType === 'tags')
      .map((field) => String(field.id));

    await this.prisma.$transaction(
      async (tx) => {
        await tx.$executeRaw`
          UPDATE items
          SET custom_data = custom_data - ${key}::text, updated_at = NOW()
          WHERE collection_type_id = ${typeId} AND jsonb_exists(custom_data, ${key}::text)
        `;
        if (existing.fieldType === 'tags') {
          await tx.$executeRaw`
            DELETE FROM item_tags
            WHERE item_id IN (SELECT id FROM items WHERE collection_type_id = ${typeId})
          `;
          if (remainingTagKeys.length > 0) {
            const keyParts = remainingTagKeys.map((tagKey) => Prisma.sql`${tagKey}::text`);
            let keysList = keyParts[0];
            for (let i = 1; i < keyParts.length; i += 1) {
              keysList = Prisma.sql`${keysList}, ${keyParts[i]}`;
            }
            await tx.$executeRaw(Prisma.sql`
              INSERT INTO item_tags (item_id, tag_id)
              SELECT DISTINCT i.id, e.tag_id_text::int
              FROM items i
              CROSS JOIN LATERAL unnest(ARRAY[${keysList}]::text[]) AS k(key_name)
              CROSS JOIN LATERAL (
                SELECT x.tag_id_text
                FROM jsonb_array_elements_text(
                  CASE
                    WHEN jsonb_typeof(i.custom_data -> k.key_name) = 'array'
                    THEN i.custom_data -> k.key_name
                    ELSE '[]'::jsonb
                  END
                ) AS x(tag_id_text)
                WHERE x.tag_id_text ~ '^[0-9]{1,10}$'
                  AND x.tag_id_text::bigint BETWEEN 1 AND 2147483647
              ) AS e
              WHERE i.collection_type_id = ${typeId}
              ON CONFLICT (item_id, tag_id) DO NOTHING
            `);
          }
        }
        await tx.fieldDefinition.delete({ where: { id: existing.id } });
      },
      { timeout: 30000, maxWait: 10000 },
    );

    return { deleted: true, affectedItems };
  }

  async listViews(typeId: number) {
    await this.requireType(typeId);
    const views = await this.prisma.collectionImageView.findMany({
      where: { collectionTypeId: typeId },
      orderBy: [{ position: 'asc' }, { id: 'asc' }],
    });
    const usage = await this.viewImageUsageMap(typeId);
    return views.map((view) => ({
      id: view.id,
      collectionTypeId: view.collectionTypeId,
      name: view.name,
      position: view.position,
      usageCount: usage.get(view.id) ?? 0,
      createdAt: view.createdAt,
    }));
  }

  async createView(typeId: number, body: unknown) {
    await this.requireType(typeId);
    if (!isPlainObject(body)) {
      throw ApiError.badRequest('Dados inválidos.', [
        detail('body', 'INVALID_TYPE', 'Envie um objeto JSON.'),
      ]);
    }
    const count = await this.prisma.collectionImageView.count({
      where: { collectionTypeId: typeId },
    });
    if (count >= LIMITS.maxViewsPerType) {
      throw ApiError.conflict('VIEW_LIMIT_REACHED', `Máximo de ${LIMITS.maxViewsPerType} views de imagem por tipo.`);
    }
    const name = parseNameString(body.name, 'name', 1, LIMITS.viewName, 'INVALID_VIEW_NAME');
    const duplicate = await this.prisma.collectionImageView.findFirst({
      where: { collectionTypeId: typeId, name: { equals: name, mode: 'insensitive' } },
      select: { id: true },
    });
    if (duplicate) {
      throw ApiError.conflict('IMAGE_VIEW_EXISTS', 'Já existe uma view com este nome neste tipo.', [
        detail('name', 'IMAGE_VIEW_EXISTS', 'Já existe uma view com este nome neste tipo.'),
      ]);
    }
    let position: number;
    if (body.position !== undefined) {
      position = parseIntegerField(body.position, 'position', { min: 0 });
    } else {
      const max = await this.prisma.collectionImageView.aggregate({
        where: { collectionTypeId: typeId },
        _max: { position: true },
      });
      position = (max._max.position ?? -1) + 1;
    }
    const view = await this.prisma.collectionImageView.create({
      data: { collectionTypeId: typeId, name, position },
    });
    return {
      id: view.id,
      collectionTypeId: view.collectionTypeId,
      name: view.name,
      position: view.position,
      usageCount: 0,
      createdAt: view.createdAt,
    };
  }

  async updateView(typeId: number, viewId: number, body: unknown) {
    await this.requireType(typeId);
    const existing = await this.prisma.collectionImageView.findFirst({
      where: { id: viewId, collectionTypeId: typeId },
    });
    if (!existing) throw ApiError.notFound('View de imagem não encontrada.');
    if (!isPlainObject(body)) {
      throw ApiError.badRequest('Dados inválidos.', [
        detail('body', 'INVALID_TYPE', 'Envie um objeto JSON.'),
      ]);
    }
    const data: Prisma.CollectionImageViewUpdateInput = {};
    if (body.name !== undefined) {
      const name = parseNameString(body.name, 'name', 1, LIMITS.viewName, 'INVALID_VIEW_NAME');
      if (name !== existing.name) {
        const duplicate = await this.prisma.collectionImageView.findFirst({
          where: {
            collectionTypeId: typeId,
            name: { equals: name, mode: 'insensitive' },
            id: { not: existing.id },
          },
          select: { id: true },
        });
        if (duplicate) {
          throw ApiError.conflict('IMAGE_VIEW_EXISTS', 'Já existe uma view com este nome neste tipo.', [
            detail('name', 'IMAGE_VIEW_EXISTS', 'Já existe uma view com este nome neste tipo.'),
          ]);
        }
        data.name = name;
      }
    }
    if (body.position !== undefined) {
      const position = parseIntegerField(body.position, 'position', { min: 0 });
      if (position !== existing.position) data.position = position;
    }
    if (Object.keys(data).length > 0) {
      await this.prisma.collectionImageView.update({ where: { id: existing.id }, data });
    }
    const updated = await this.prisma.collectionImageView.findUniqueOrThrow({
      where: { id: existing.id },
    });
    const usage = await this.viewImageUsageMap(typeId);
    return {
      id: updated.id,
      collectionTypeId: updated.collectionTypeId,
      name: updated.name,
      position: updated.position,
      usageCount: usage.get(updated.id) ?? 0,
      createdAt: updated.createdAt,
    };
  }

  async deleteView(typeId: number, viewId: number) {
    await this.requireType(typeId);
    const existing = await this.prisma.collectionImageView.findFirst({
      where: { id: viewId, collectionTypeId: typeId },
    });
    if (!existing) throw ApiError.notFound('View de imagem não encontrada.');
    const count = await this.prisma.collectionImageView.count({ where: { collectionTypeId: typeId } });
    if (count <= 1) {
      throw ApiError.conflict('LAST_IMAGE_VIEW', 'O tipo precisa ter ao menos uma view de imagem.', [
        detail('viewId', 'LAST_IMAGE_VIEW', 'O tipo precisa ter ao menos uma view de imagem.'),
      ]);
    }
    const imageCount = await this.prisma.itemImage.count({ where: { imageViewId: existing.id } });
    if (imageCount > 0) {
      throw ApiError.conflict(
        'VIEW_HAS_IMAGES',
        `Esta view possui ${imageCount} imagem(ns) vinculada(s) e não pode ser excluída.`,
        [
          detail('viewId', 'VIEW_HAS_IMAGES', `Esta view possui ${imageCount} imagem(ns).`, {
            imageCount,
          }),
        ],
      );
    }
    await this.prisma.collectionImageView.delete({ where: { id: existing.id } });
    return { deleted: true };
  }

  private serializeField(field: FieldDefinition, usageCount: number) {
    return {
      id: field.id,
      collectionTypeId: field.collectionTypeId,
      name: field.name,
      fieldType: field.fieldType,
      required: field.required,
      options: field.options ?? null,
      defaultValue: field.defaultValue ?? null,
      position: field.position,
      isSystem: field.isSystem,
      systemKey: field.systemKey ?? null,
      usageCount,
      createdAt: field.createdAt,
      updatedAt: field.updatedAt,
    };
  }

  private validateTypeName(raw: unknown): string {
    return parseNameString(raw, 'name', 1, LIMITS.collectionTypeName, 'INVALID_NAME');
  }

  private validateDescription(raw: unknown): string | null {
    if (raw === undefined || raw === null) return null;
    if (typeof raw !== 'string') {
      throw ApiError.badRequest('Dados inválidos.', [
        detail('description', 'INVALID_TYPE', 'Descrição deve ser um texto.'),
      ]);
    }
    const trimmed = raw.trim();
    if (trimmed.length > LIMITS.description) {
      throw ApiError.badRequest('Dados inválidos.', [
        detail('description', 'TOO_LONG', `Descrição excede ${LIMITS.description} caracteres.`),
      ]);
    }
    return trimmed.length === 0 ? null : trimmed;
  }

  private validateFieldType(raw: unknown): string {
    if (typeof raw !== 'string' || !(FIELD_TYPES as readonly string[]).includes(raw)) {
      throw ApiError.badRequest('Tipo de campo inválido.', [
        detail('fieldType', 'INVALID_FIELD_TYPE', 'Tipo de campo inválido.'),
      ]);
    }
    return raw;
  }

  private validateBoolean(raw: unknown, field: string, fallback: boolean): boolean {
    if (raw === undefined || raw === null) return fallback;
    if (typeof raw !== 'boolean') {
      throw ApiError.badRequest('Dados inválidos.', [
        detail(field, 'INVALID_TYPE', `${field} deve ser booleano.`),
      ]);
    }
    return raw;
  }

  private async validateFieldOptionsAndDefault(
    fieldType: string,
    rawOptions: unknown,
    rawDefault: unknown,
    flags: { optionsProvided: boolean; defaultProvided: boolean },
  ): Promise<{ options: SelectOption[] | null; defaultValue: Prisma.InputJsonValue | null }> {
    let options: SelectOption[] | null = null;
    if (fieldType === 'select') {
      if (!flags.optionsProvided) {
        throw ApiError.badRequest('Options inválidas.', [
          detail('options', 'INVALID_OPTIONS', 'Informe as opções do campo select.'),
        ]);
      }
      const normalized = normalizeSelectOptions(rawOptions);
      if (!normalized.ok) {
        throw ApiError.badRequest('Options inválidas.', [
          detail('options', 'INVALID_OPTIONS', normalized.message),
        ]);
      }
      options = normalized.value;
    } else if (flags.optionsProvided && rawOptions !== null) {
      throw ApiError.badRequest('Options inválidas.', [
        detail('options', 'INVALID_OPTIONS', 'Options só se aplicam a campos do tipo select.'),
      ]);
    }
    const defaultValue =
      flags.defaultProvided && rawDefault !== null && rawDefault !== undefined
        ? await this.validator.validateDefaultValue(fieldType, options, rawDefault)
        : null;
    return { options, defaultValue };
  }

  private async requireType(typeId: number): Promise<void> {
    const exists = await this.prisma.collectionType.findUnique({
      where: { id: typeId },
      select: { id: true },
    });
    if (!exists) throw ApiError.notFound('Tipo de coleção não encontrado.');
  }

  private async fieldUsageMap(typeId: number): Promise<Map<string, number>> {
    const rows = await this.prisma.$queryRaw<Array<{ key: string; count: number }>>(Prisma.sql`
      SELECT t.k AS key, COUNT(*)::int AS count
      FROM items
      CROSS JOIN LATERAL jsonb_object_keys(items.custom_data) AS t(k)
      WHERE items.collection_type_id = ${typeId}
      GROUP BY t.k
    `);
    return new Map(rows.map((row) => [row.key, row.count]));
  }

  private async viewImageUsageMap(typeId: number): Promise<Map<number, number>> {
    const rows = await this.prisma.$queryRaw<Array<{ image_view_id: number; count: number }>>(Prisma.sql`
      SELECT ii.image_view_id, COUNT(*)::int AS count
      FROM item_images ii
      JOIN items i ON i.id = ii.item_id
      WHERE i.collection_type_id = ${typeId}
      GROUP BY ii.image_view_id
    `);
    return new Map(rows.map((row) => [row.image_view_id, row.count]));
  }

  private async fieldUsageCount(typeId: number, field: FieldDefinition): Promise<number> {
    if (field.systemKey === SYSTEM_KEYS.name) {
      return this.prisma.item.count({ where: { collectionTypeId: typeId } });
    }
    const key = String(field.id);
    const rows = await this.prisma.$queryRaw<Array<{ count: number }>>(Prisma.sql`
      SELECT COUNT(*)::int AS count FROM items
      WHERE collection_type_id = ${typeId} AND jsonb_exists(custom_data, ${key}::text)
    `);
    return rows[0]?.count ?? 0;
  }

  private async countItemsUsingSelectValues(
    typeId: number,
    fieldId: number,
    removedIds: string[],
  ): Promise<number> {
    const key = String(fieldId);
    const values = removedIds.map((id) => Prisma.sql`${id}`);
    let list = values[0];
    for (let i = 1; i < values.length; i += 1) {
      list = Prisma.sql`${list}, ${values[i]}`;
    }
    const rows = await this.prisma.$queryRaw<Array<{ count: number }>>(Prisma.sql`
      SELECT COUNT(*)::int AS count FROM items
      WHERE collection_type_id = ${typeId}
        AND (custom_data ->> ${key}::text) IN (${list})
    `);
    return rows[0]?.count ?? 0;
  }
}
