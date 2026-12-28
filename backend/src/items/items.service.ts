import { Injectable, Logger } from '@nestjs/common';
import { FieldDefinition, Item, Prisma } from '@prisma/client';
import { createHash, randomUUID } from 'node:crypto';
import { Readable } from 'node:stream';
import { ApiError, ErrorDetail } from '../common/api-error';
import {
  DEFAULT_PAGE_SIZE,
  LIMITS,
  MAX_FILES_PER_ITEM,
  MAX_IMAGE_BYTES,
  MAX_PAGE_SIZE,
  SORT_COLUMNS,
  SYSTEM_KEYS,
} from '../common/constants';
import { FieldValueValidator } from '../common/field-value.validator';
import { syncItemTags } from '../common/tag-sync';
import {
  detail,
  isPlainObject,
  parseIdValue,
  parseIntegerField,
} from '../common/validation';
import { PrismaService } from '../prisma/prisma.service';
import { detectImageMime } from '../storage/image.util';
import { StorageService } from '../storage/storage.service';
import { ItemsFilterService, parseFiltersParam } from './items-filter.service';

export interface UploadedFileLike {
  fieldname: string;
  originalname: string;
  mimetype: string;
  size: number;
  buffer: Buffer;
}

interface ValidatedUpload {
  viewId: number;
  buffer: Buffer;
  mimeType: string;
  sizeBytes: number;
  extension: string;
}

interface ItemListQuery {
  collectionTypeId?: string;
  q?: string;
  filters?: string;
  page?: string;
  pageSize?: string;
  sort?: string;
  order?: string;
}

type ItemWithRelations = Prisma.ItemGetPayload<{
  include: {
    images: { include: { imageView: true } };
    tags: { include: { tag: true } };
  };
}>;

const ITEM_INCLUDE = {
  images: { include: { imageView: true } },
  tags: { include: { tag: true } },
} satisfies Prisma.ItemInclude;

@Injectable()
export class ItemsService {
  private readonly logger = new Logger(ItemsService.name);

  constructor(
    private readonly prisma: PrismaService,
    private readonly storage: StorageService,
    private readonly validator: FieldValueValidator,
    private readonly filterService: ItemsFilterService,
  ) {}

  async listItems(query: ItemListQuery) {
    if (!query.collectionTypeId) {
      throw ApiError.badRequest('collectionTypeId é obrigatório.', [
        detail('collectionTypeId', 'REQUIRED', 'Informe o tipo de coleção.'),
      ]);
    }
    const collectionTypeId = parseIdValue(query.collectionTypeId, 'collectionTypeId');
    const type = await this.prisma.collectionType.findUnique({
      where: { id: collectionTypeId },
      include: {
        fields: { orderBy: [{ position: 'asc' }, { id: 'asc' }] },
      },
    });
    if (!type) throw ApiError.notFound('Tipo de coleção não encontrado.');

    const pageRaw = query.page === undefined || query.page === '' ? 1 : parseIntegerField(query.page, 'page', { min: 1 });
    const pageSizeRaw =
      query.pageSize === undefined || query.pageSize === ''
        ? DEFAULT_PAGE_SIZE
        : parseIntegerField(query.pageSize, 'pageSize', { min: 1, max: MAX_PAGE_SIZE });
    const sort = query.sort === undefined || query.sort === '' ? 'createdAt' : query.sort;
    if (!Object.hasOwn(SORT_COLUMNS, sort)) {
      throw ApiError.badRequest('Ordenação inválida.', [
        detail('sort', 'INVALID_SORT', `sort deve ser um de: ${Object.keys(SORT_COLUMNS).join(', ')}.`),
      ]);
    }
    const order = query.order === undefined || query.order === '' ? 'desc' : query.order;
    if (order !== 'asc' && order !== 'desc') {
      throw ApiError.badRequest('Ordenação inválida.', [
        detail('order', 'INVALID_ORDER', 'order deve ser asc ou desc.'),
      ]);
    }
    const filters = parseFiltersParam(query.filters);
    const where = this.filterService.buildWhere(type.id, type.fields, filters, query.q);
    const direction = order === 'asc' ? Prisma.sql`ASC` : Prisma.sql`DESC`;
    const orderColumn = Prisma.raw(SORT_COLUMNS[sort]);

    return this.prisma.$transaction(async (tx) => {
      const totals = await tx.$queryRaw<
        Array<{ total_items: number; total_quantity: bigint | number | string }>
      >(Prisma.sql`
        SELECT COUNT(*)::int AS total_items, COALESCE(SUM(quantity), 0)::bigint AS total_quantity
        FROM items ${where}
      `);
      const totalItems = Number(totals[0]?.total_items ?? 0);
      const totalQuantity = Number(totals[0]?.total_quantity ?? 0);
      const totalPages = Math.max(1, Math.ceil(totalItems / pageSizeRaw));
      const page = Math.min(pageRaw, totalPages);
      const offset = (page - 1) * pageSizeRaw;

      let ids: number[] = [];
      if (totalItems > 0) {
        const rows = await tx.$queryRaw<Array<{ id: number }>>(Prisma.sql`
          SELECT id FROM items ${where}
          ORDER BY ${orderColumn} ${direction}, id ${direction}
          LIMIT ${pageSizeRaw} OFFSET ${offset}
        `);
        ids = rows.map((row) => Number(row.id));
      }
      const items =
        ids.length > 0
          ? await tx.item.findMany({
              where: { id: { in: ids } },
              include: ITEM_INCLUDE,
            })
          : [];
      const byId = new Map(items.map((item) => [item.id, item]));
      return {
        items: ids
          .map((id) => byId.get(id))
          .filter((item): item is ItemWithRelations => Boolean(item))
          .map((item) => this.serializeItem(item)),
        meta: {
          page,
          pageSize: pageSizeRaw,
          totalItems,
          totalPages,
          totalQuantity,
        },
      };
    });
  }

  async getItem(id: number) {
    const item = await this.prisma.item.findUnique({
      where: { id },
      include: ITEM_INCLUDE,
    });
    if (!item) throw ApiError.notFound('Item não encontrado.');
    return this.serializeItem(item);
  }

  async createItem(payload: unknown, files: UploadedFileLike[]) {
    if (!isPlainObject(payload)) {
      throw ApiError.badRequest('Dados inválidos.', [
        detail('payload', 'INVALID_TYPE', 'Envie um objeto JSON com os dados do item.'),
      ]);
    }
    if (payload.collectionTypeId === undefined || payload.collectionTypeId === null) {
      throw ApiError.badRequest('Tipo de coleção é obrigatório.', [
        detail('collectionTypeId', 'REQUIRED', 'Informe o tipo de coleção.'),
      ]);
    }
    const collectionTypeId = parseIdValue(payload.collectionTypeId, 'collectionTypeId');
    const type = await this.prisma.collectionType.findUnique({
      where: { id: collectionTypeId },
      include: {
        fields: { orderBy: [{ position: 'asc' }, { id: 'asc' }] },
        imageViews: { orderBy: [{ position: 'asc' }, { id: 'asc' }] },
      },
    });
    if (!type) throw ApiError.notFound('Tipo de coleção não encontrado.');
    if (type.imageViews.length === 0) {
      throw ApiError.conflict('TYPE_WITHOUT_VIEWS', 'O tipo precisa ter ao menos uma view de imagem.');
    }

    const prepared = await this.prepareItemData(payload, type.fields);
    const uploads = this.validateUploads(files, type.imageViews);
    const missing = type.imageViews
      .filter((view) => !uploads.has(view.id))
      .map((view) =>
        detail(`image_${view.id}`, 'IMAGE_REQUIRED', `Envie uma imagem para a view "${view.name}".`),
      );
    if (missing.length > 0) {
      throw ApiError.badRequest('Imagens obrigatórias ausentes.', missing);
    }

    const uploadedKeys: string[] = [];
    let itemId: number;
    try {
      itemId = await this.prisma.$transaction(
        async (tx) => {
          const item = await tx.item.create({
            data: {
              collectionTypeId: type.id,
              name: prepared.name,
              quantity: prepared.quantity,
              customData: prepared.customData as Prisma.InputJsonValue,
            },
          });
          await syncItemTags(tx, item.id, type.fields, prepared.customData);
          for (const view of type.imageViews) {
            const upload = uploads.get(view.id);
            if (!upload) continue;
            const key = `items/${item.id}/${view.id}/${randomUUID()}.${upload.extension}`;
            await this.storage.putObject(key, upload.buffer, upload.mimeType);
            uploadedKeys.push(key);
            await tx.itemImage.create({
              data: {
                itemId: item.id,
                imageViewId: view.id,
                filePath: key,
                mimeType: upload.mimeType,
                sizeBytes: upload.sizeBytes,
              },
            });
          }
          return item.id;
        },
        { timeout: 30000, maxWait: 10000 },
      );
    } catch (error) {
      if (uploadedKeys.length > 0) {
        const cleanup = await this.storage.deleteObjects(uploadedKeys);
        if (cleanup.failed > 0) {
          this.logger.warn(
            `Limpeza de objetos após falha deixou ${cleanup.failed} órfão(s): ${cleanup.failedKeys.slice(0, 20).join(', ')}`,
          );
        }
      }
      throw error;
    }
    return this.getItem(itemId);
  }

  async updateItem(id: number, payload: unknown, files: UploadedFileLike[]) {
    if (!isPlainObject(payload)) {
      throw ApiError.badRequest('Dados inválidos.', [
        detail('payload', 'INVALID_TYPE', 'Envie um objeto JSON com os dados do item.'),
      ]);
    }
    const existing = await this.prisma.item.findUnique({
      where: { id },
      include: {
        ...ITEM_INCLUDE,
        collectionType: {
          include: {
            fields: { orderBy: [{ position: 'asc' }, { id: 'asc' }] },
            imageViews: { orderBy: [{ position: 'asc' }, { id: 'asc' }] },
          },
        },
      },
    });
    if (!existing) throw ApiError.notFound('Item não encontrado.');

    if (payload.collectionTypeId !== undefined) {
      const requestedType = parseIdValue(payload.collectionTypeId, 'collectionTypeId');
      if (requestedType !== existing.collectionTypeId) {
        throw ApiError.badRequest('O tipo do item não pode ser alterado.', [
          detail('collectionTypeId', 'IMMUTABLE', 'O tipo do item não pode ser alterado.'),
        ]);
      }
    }

    const views = existing.collectionType.imageViews;
    if (views.length === 0) {
      throw ApiError.conflict('TYPE_WITHOUT_VIEWS', 'O tipo precisa ter ao menos uma view de imagem.');
    }
    const fields = existing.collectionType.fields;
    const prepared = await this.prepareItemData(payload, fields);
    const uploads = this.validateUploads(files, views);
    const existingByView = new Map(existing.images.map((image) => [image.imageViewId, image]));

    const missing = views
      .filter((view) => !existingByView.has(view.id) && !uploads.has(view.id))
      .map((view) =>
        detail(`image_${view.id}`, 'IMAGE_REQUIRED', `Envie uma imagem para a view "${view.name}".`),
      );
    if (missing.length > 0) {
      throw ApiError.badRequest('Imagens obrigatórias ausentes.', missing);
    }

    const uploadedKeys: string[] = [];
    const oldKeys: string[] = [];
    try {
      await this.prisma.$transaction(
        async (tx) => {
          await tx.item.update({
            where: { id: existing.id },
            data: {
              name: prepared.name,
              quantity: prepared.quantity,
              customData: prepared.customData as Prisma.InputJsonValue,
            },
          });
          await syncItemTags(tx, existing.id, fields, prepared.customData);
          for (const [viewId, upload] of uploads.entries()) {
            const key = `items/${existing.id}/${viewId}/${randomUUID()}.${upload.extension}`;
            await this.storage.putObject(key, upload.buffer, upload.mimeType);
            uploadedKeys.push(key);
            const old = existingByView.get(viewId);
            if (old) oldKeys.push(old.filePath);
            await tx.itemImage.upsert({
              where: { itemId_imageViewId: { itemId: existing.id, imageViewId: viewId } },
              update: { filePath: key, mimeType: upload.mimeType, sizeBytes: upload.sizeBytes },
              create: {
                itemId: existing.id,
                imageViewId: viewId,
                filePath: key,
                mimeType: upload.mimeType,
                sizeBytes: upload.sizeBytes,
              },
            });
          }
        },
        { timeout: 30000, maxWait: 10000 },
      );
    } catch (error) {
      if (uploadedKeys.length > 0) {
        await this.storage.deleteObjects(uploadedKeys);
      }
      throw error;
    }
    if (oldKeys.length > 0) {
      const cleanup = await this.storage.deleteObjects(oldKeys);
      if (cleanup.failed > 0) {
        this.logger.warn(
          `Falha ao remover ${cleanup.failed} objeto(s) antigo(s) substituído(s): ${cleanup.failedKeys.slice(0, 20).join(', ')}`,
        );
      }
    }
    return this.getItem(existing.id);
  }

  async deleteItem(id: number) {
    const item = await this.prisma.item.findUnique({
      where: { id },
      include: { images: { select: { filePath: true } } },
    });
    if (!item) throw ApiError.notFound('Item não encontrado.');
    const keys = item.images.map((image) => image.filePath);
    await this.prisma.item.delete({ where: { id: item.id } });
    const result = await this.storage.deleteObjects(keys);
    return {
      deleted: true,
      deletedObjects: result.deleted,
      failedObjects: result.failed,
      failedKeys: result.failedKeys,
    };
  }

  async replaceImage(itemId: number, imageViewId: number, file: UploadedFileLike | undefined) {
    const item = await this.prisma.item.findUnique({
      where: { id: itemId },
      include: { collectionType: { include: { imageViews: true } } },
    });
    if (!item) throw ApiError.notFound('Item não encontrado.');
    const view = item.collectionType.imageViews.find((candidate) => candidate.id === imageViewId);
    if (!view) {
      throw ApiError.badRequest('View inválida.', [
        detail('imageViewId', 'INVALID_IMAGE_VIEW', 'View não pertence ao tipo deste item.'),
      ]);
    }
    const upload = this.validateSingleFile(file, 'file');
    const old = await this.prisma.itemImage.findUnique({
      where: { itemId_imageViewId: { itemId, imageViewId } },
    });
    const key = `items/${itemId}/${imageViewId}/${randomUUID()}.${upload.extension}`;
    await this.storage.putObject(key, upload.buffer, upload.mimeType);
    let saved: Awaited<ReturnType<typeof this.prisma.itemImage.upsert>> & {
      imageView: { name: string; position: number };
    };
    try {
      saved = await this.prisma.$transaction(async (tx) => {
        const image = await tx.itemImage.upsert({
          where: { itemId_imageViewId: { itemId, imageViewId } },
          update: { filePath: key, mimeType: upload.mimeType, sizeBytes: upload.sizeBytes },
          create: {
            itemId,
            imageViewId,
            filePath: key,
            mimeType: upload.mimeType,
            sizeBytes: upload.sizeBytes,
          },
          include: { imageView: true },
        });
        await tx.item.update({ where: { id: itemId }, data: { updatedAt: new Date() } });
        return image;
      });
    } catch (error) {
      const cleanup = await this.storage.deleteObjects([key]);
      if (cleanup.failed > 0) {
        this.logger.warn(
          `Falha ao limpar objeto novo após erro no banco: ${cleanup.failedKeys.join(', ')}`,
        );
      }
      throw error;
    }
    if (old) {
      const cleanup = await this.storage.deleteObjects([old.filePath]);
      if (cleanup.failed > 0) {
        this.logger.warn(
          `Falha ao remover objeto antigo após substituição de imagem: ${cleanup.failedKeys.join(', ')}`,
        );
      }
    }
    return this.serializeImage(itemId, saved);
  }

  async deleteImage(itemId: number, imageId: number) {
    const image = await this.prisma.itemImage.findFirst({ where: { id: imageId, itemId } });
    if (!image) throw ApiError.notFound('Imagem não encontrada.', 'IMAGE_NOT_FOUND');
    const count = await this.prisma.itemImage.count({
      where: { itemId, imageViewId: image.imageViewId },
    });
    if (count <= 1) {
      throw ApiError.conflict(
        'VIEW_REQUIRES_IMAGE',
        'Toda view exige uma imagem. Envie uma nova imagem para substituir a atual.',
        [
          detail(
            'imageId',
            'VIEW_REQUIRES_IMAGE',
            'Toda view exige uma imagem; use a substituição.',
          ),
        ],
      );
    }
    await this.prisma.$transaction(async (tx) => {
      await tx.itemImage.delete({ where: { id: image.id } });
      await tx.item.update({ where: { id: itemId }, data: { updatedAt: new Date() } });
    });
    const result = await this.storage.deleteObjects([image.filePath]);
    return {
      deleted: true,
      deletedObjects: result.deleted,
      failedObjects: result.failed,
      failedKeys: result.failedKeys,
    };
  }

  async getImageStream(
    itemId: number,
    imageId: number,
    ifNoneMatch?: string,
  ): Promise<
    | { etag: string; notModified: true }
    | {
        etag: string;
        notModified: false;
        mimeType: string;
        sizeBytes: number;
        body: Readable;
      }
  > {
    const image = await this.prisma.itemImage.findFirst({ where: { id: imageId, itemId } });
    if (!image) throw ApiError.notFound('Imagem não encontrada.', 'IMAGE_NOT_FOUND');
    const etag = `"${createHash('sha1').update(image.filePath).digest('hex').slice(0, 16)}"`;
    if (ifNoneMatch && ifNoneMatch === etag) {
      return { etag, notModified: true };
    }
    try {
      const object = await this.storage.getObjectStream(image.filePath);
      return {
        etag,
        notModified: false,
        mimeType: image.mimeType,
        sizeBytes: image.sizeBytes,
        body: object.body,
      };
    } catch (error) {
      const err = error as { name?: string; Code?: string; $metadata?: { httpStatusCode?: number } };
      if (
        err?.name === 'NoSuchKey' ||
        err?.name === 'NotFound' ||
        err?.Code === 'NoSuchKey' ||
        err?.$metadata?.httpStatusCode === 404
      ) {
        throw ApiError.notFound('Arquivo da imagem não encontrado no storage.', 'IMAGE_NOT_FOUND');
      }
      throw ApiError.badGateway('STORAGE_ERROR', 'Não foi possível ler a imagem no storage.');
    }
  }

  async addTag(itemId: number, body: unknown) {
    if (!isPlainObject(body)) {
      throw ApiError.badRequest('Dados inválidos.', [
        detail('body', 'INVALID_TYPE', 'Envie um objeto JSON.'),
      ]);
    }
    const tagId = parseIdValue(body.tagId, 'tagId');
    const tag = await this.prisma.tag.findUnique({ where: { id: tagId } });
    if (!tag) {
      throw ApiError.badRequest('Tag não encontrada.', [
        detail('tagId', 'TAG_NOT_FOUND', 'Tag não encontrada.'),
      ]);
    }
    const item = await this.prisma.item.findUnique({
      where: { id: itemId },
      include: { collectionType: { include: { fields: true } } },
    });
    if (!item) throw ApiError.notFound('Item não encontrado.');
    const field = this.resolveTagsField(item.collectionType.fields, body.fieldId);
    const key = String(field.id);
    const customData: Record<string, unknown> = isPlainObject(item.customData) ? { ...item.customData } : {};
    const current = Array.isArray(customData[key]) ? [...(customData[key] as unknown[])] : [];
    if (!current.includes(tagId)) {
      if (current.length >= LIMITS.maxTagsPerItem) {
        throw ApiError.badRequest('Limite de tags atingido.', [
          detail(`customData.${key}`, 'TOO_MANY_TAGS', `Máximo de ${LIMITS.maxTagsPerItem} tags.`),
        ]);
      }
      current.push(tagId);
    }
    customData[key] = current;
    await this.prisma.$transaction(async (tx) => {
      await tx.item.update({
        where: { id: itemId },
        data: { customData: customData as Prisma.InputJsonValue },
      });
      await syncItemTags(tx, itemId, item.collectionType.fields, customData);
    });
    return this.getItem(itemId);
  }

  async removeTag(itemId: number, tagIdRaw: string | undefined, fieldIdRaw?: string) {
    const tagId = parseIdValue(tagIdRaw, 'tagId');
    const item = await this.prisma.item.findUnique({
      where: { id: itemId },
      include: { collectionType: { include: { fields: true } } },
    });
    if (!item) throw ApiError.notFound('Item não encontrado.');
    const fields = item.collectionType.fields;
    const field = this.resolveTagsField(fields, fieldIdRaw);
    const key = String(field.id);
    const customData: Record<string, unknown> = isPlainObject(item.customData) ? { ...item.customData } : {};
    const current = Array.isArray(customData[key]) ? [...(customData[key] as unknown[])] : [];
    const next = current.filter((value) => value !== tagId);
    if (field.required && next.length === 0) {
      throw ApiError.conflict('FIELD_REQUIRED', `O campo "${field.name}" é obrigatório e não pode ficar vazio.`, [
        detail(`customData.${key}`, 'FIELD_REQUIRED', `O campo "${field.name}" é obrigatório.`),
      ]);
    }
    customData[key] = next;
    await this.prisma.$transaction(async (tx) => {
      await tx.item.update({
        where: { id: itemId },
        data: { customData: customData as Prisma.InputJsonValue },
      });
      await syncItemTags(tx, itemId, fields, customData);
    });
    return this.getItem(itemId);
  }

  private async prepareItemData(
    payload: Record<string, unknown>,
    fields: FieldDefinition[],
  ): Promise<{ name: string; quantity: number; customData: Record<string, unknown> }> {
    const errors: ErrorDetail[] = [];
    const nameField = fields.find((field) => field.systemKey === SYSTEM_KEYS.name);

    let name = '';
    const rawName = payload.name;
    if (rawName === undefined || rawName === null || (typeof rawName === 'string' && rawName.trim() === '')) {
      if (typeof nameField?.defaultValue === 'string' && nameField.defaultValue.trim() !== '') {
        name = nameField.defaultValue.trim();
      } else {
        errors.push(detail('name', 'REQUIRED', 'Informe o nome do item.'));
      }
    } else if (typeof rawName !== 'string') {
      errors.push(detail('name', 'INVALID_NAME', 'O nome deve ser um texto.'));
    } else {
      name = rawName.trim();
    }
    if (name.length > LIMITS.itemName) {
      errors.push(detail('name', 'TOO_LONG', `O nome deve ter até ${LIMITS.itemName} caracteres.`));
    }

    let quantity = 1;
    const rawQuantity = payload.quantity;
    if (rawQuantity !== undefined && rawQuantity !== null) {
      if (
        typeof rawQuantity !== 'number' ||
        !Number.isInteger(rawQuantity) ||
        rawQuantity < 1 ||
        rawQuantity > LIMITS.maxQuantity
      ) {
        errors.push(
          detail('quantity', 'INVALID_QUANTITY', 'Quantidade deve ser um número inteiro maior ou igual a 1.'),
        );
      } else {
        quantity = rawQuantity;
      }
    }

    if (errors.length > 0) throw ApiError.badRequest('Dados inválidos.', errors);
    const customData = await this.validator.validateCustomData(fields, payload.customData);
    return { name, quantity, customData };
  }

  private validateUploads(files: UploadedFileLike[], views: Array<{ id: number; name: string }>) {
    const uploads = new Map<number, ValidatedUpload>();
    const errors: ErrorDetail[] = [];
    const viewIds = new Set(views.map((view) => view.id));
    if (files.length > MAX_FILES_PER_ITEM) {
      throw new ApiError(400, 'VALIDATION_ERROR', 'Arquivos inválidos.', [
        detail('images', 'TOO_MANY_FILES', `Máximo de ${MAX_FILES_PER_ITEM} arquivos por item.`),
      ]);
    }
    for (const file of files) {
      const match = /^image_(\d+)$/.exec(file.fieldname);
      if (!match) {
        errors.push(
          detail(file.fieldname || 'images', 'UNKNOWN_IMAGE_PART', 'Parte de arquivo inesperada; use image_<viewId>.'),
        );
        continue;
      }
      const viewId = Number(match[1]);
      if (!viewIds.has(viewId)) {
        errors.push(
          detail(file.fieldname, 'UNKNOWN_IMAGE_VIEW', 'Arquivo enviado para uma view que não pertence ao tipo.'),
        );
        continue;
      }
      if (uploads.has(viewId)) {
        errors.push(detail(file.fieldname, 'DUPLICATE_IMAGE', 'Mais de um arquivo para a mesma view.'));
        continue;
      }
      const validation = this.inspectFile(file, file.fieldname);
      if (validation.ok === false) {
        errors.push(validation.error);
        continue;
      }
      uploads.set(viewId, { viewId, ...validation.value });
    }
    if (errors.length > 0) {
      if (errors.some((item) => item.code === 'UNSUPPORTED_MEDIA_TYPE')) {
        throw new ApiError(415, 'UNSUPPORTED_MEDIA_TYPE', 'Arquivo de imagem não suportado.', errors);
      }
      if (errors.some((item) => item.code === 'FILE_TOO_LARGE')) {
        throw new ApiError(413, 'FILE_TOO_LARGE', 'Arquivo de imagem muito grande.', errors);
      }
      throw ApiError.badRequest('Arquivos inválidos.', errors);
    }
    return uploads;
  }

  private validateSingleFile(
    file: UploadedFileLike | undefined,
    field: string,
  ): Omit<ValidatedUpload, 'viewId'> {
    if (!file) {
      throw ApiError.badRequest('Arquivo obrigatório.', [
        detail(field, 'FILE_REQUIRED', 'Envie um arquivo de imagem.'),
      ]);
    }
    const validation = this.inspectFile(file, field);
    if (validation.ok === false) {
      if (validation.error.code === 'UNSUPPORTED_MEDIA_TYPE') {
        throw new ApiError(415, 'UNSUPPORTED_MEDIA_TYPE', 'Arquivo de imagem não suportado.', [
          validation.error,
        ]);
      }
      if (validation.error.code === 'FILE_TOO_LARGE') {
        throw new ApiError(413, 'FILE_TOO_LARGE', 'Arquivo de imagem muito grande.', [validation.error]);
      }
      throw ApiError.badRequest('Arquivo inválido.', [validation.error]);
    }
    return validation.value;
  }

  private inspectFile(
    file: UploadedFileLike,
    field: string,
  ):
    | { ok: true; value: Omit<ValidatedUpload, 'viewId'> }
    | { ok: false; error: ErrorDetail } {
    if (!file.buffer || file.buffer.length === 0) {
      return { ok: false, error: detail(field, 'EMPTY_FILE', 'Arquivo vazio.') };
    }
    if (file.buffer.length > MAX_IMAGE_BYTES) {
      return { ok: false, error: detail(field, 'FILE_TOO_LARGE', 'Arquivo excede 10 MB.') };
    }
    const detected = detectImageMime(file.buffer);
    if (!detected) {
      return {
        ok: false,
        error: detail(field, 'UNSUPPORTED_MEDIA_TYPE', 'Formato não suportado. Use JPG, PNG ou WebP.'),
      };
    }
    return {
      ok: true,
      value: {
        buffer: file.buffer,
        mimeType: detected.mimeType,
        sizeBytes: file.buffer.length,
        extension: detected.extension,
      },
    };
  }

  private resolveTagsField(fields: FieldDefinition[], fieldIdRaw: unknown): FieldDefinition {
    const tagsFields = fields.filter((field) => field.fieldType === 'tags');
    if (fieldIdRaw !== undefined && fieldIdRaw !== null && fieldIdRaw !== '') {
      const fieldId = parseIdValue(fieldIdRaw, 'fieldId');
      const field = tagsFields.find((candidate) => candidate.id === fieldId);
      if (!field) {
        throw ApiError.badRequest('Campo de tags inválido.', [
          detail('fieldId', 'INVALID_TAGS_FIELD', 'O campo informado não é um campo de tags deste tipo.'),
        ]);
      }
      return field;
    }
    if (tagsFields.length === 1) return tagsFields[0];
    const message =
      tagsFields.length === 0
        ? 'O tipo não possui campo de tags.'
        : 'Informe fieldId: o tipo possui mais de um campo de tags.';
    throw ApiError.badRequest(message, [detail('fieldId', 'FIELD_ID_REQUIRED', message)]);
  }

  private serializeItem(item: ItemWithRelations) {
    const images = [...item.images]
      .sort(
        (a, b) =>
          a.imageView.position - b.imageView.position || a.imageViewId - b.imageViewId,
      )
      .map((image) => this.serializeImage(item.id, image));
    const tags = item.tags
      .map((itemTag) => itemTag.tag)
      .sort((a, b) => a.name.localeCompare(b.name, 'pt-BR'))
      .map((tag) => ({ id: tag.id, name: tag.name }));
    return {
      id: item.id,
      collectionTypeId: item.collectionTypeId,
      name: item.name,
      quantity: item.quantity,
      customData: item.customData ?? {},
      tags,
      images,
      thumbnailUrl: images[0]?.url ?? null,
      createdAt: item.createdAt,
      updatedAt: item.updatedAt,
    };
  }

  private serializeImage(
    itemId: number,
    image: {
      id: number;
      imageViewId: number;
      filePath: string;
      mimeType: string;
      sizeBytes: number;
      imageView: { name: string; position: number };
    },
  ) {
    const version = createHash('sha1').update(image.filePath).digest('hex').slice(0, 10);
    return {
      id: image.id,
      imageViewId: image.imageViewId,
      imageViewName: image.imageView.name,
      viewPosition: image.imageView.position,
      url: `/api/items/${itemId}/images/${image.id}/file?v=${version}`,
      mimeType: image.mimeType,
      sizeBytes: image.sizeBytes,
    };
  }
}
