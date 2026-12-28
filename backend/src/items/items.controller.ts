import {
  Body,
  Controller,
  Delete,
  Get,
  Param,
  Post,
  Put,
  Query,
  Req,
  Res,
  StreamableFile,
  UploadedFile,
  UploadedFiles,
  UseInterceptors,
} from '@nestjs/common';
import { FileInterceptor, AnyFilesInterceptor } from '@nestjs/platform-express';
import { Request, Response } from 'express';
import { ApiError } from '../common/api-error';
import {
  MAX_FILES_PER_ITEM,
  MAX_IMAGE_BYTES,
} from '../common/constants';
import {
  detail,
  isPlainObject,
  parseIdValue,
} from '../common/validation';
import { ItemsService, UploadedFileLike } from './items.service';

function parseItemPayload(req: Request, body: unknown): unknown {
  if (req.is('multipart/form-data')) {
    if (!isPlainObject(body) || typeof body.payload !== 'string') {
      throw ApiError.badRequest('Payload ausente.', [
        detail('payload', 'REQUIRED', 'Envie a parte "payload" com o JSON do item.'),
      ]);
    }
    try {
      const parsed: unknown = JSON.parse(body.payload);
      if (!isPlainObject(parsed)) {
        throw ApiError.badRequest('Payload inválido.', [
          detail('payload', 'INVALID_TYPE', 'payload deve ser um objeto JSON.'),
        ]);
      }
      return parsed;
    } catch (error) {
      if (error instanceof ApiError) throw error;
      throw ApiError.badRequest('Payload inválido.', [
        detail('payload', 'INVALID_JSON', 'payload deve ser um JSON válido.'),
      ]);
    }
  }
  return body;
}

const ITEM_FILES_INTERCEPTOR = AnyFilesInterceptor({
  limits: {
    fileSize: MAX_IMAGE_BYTES,
    files: MAX_FILES_PER_ITEM,
    parts: MAX_FILES_PER_ITEM + 12,
    fields: 12,
    fieldSize: 4 * 1024 * 1024,
  },
});

@Controller('items')
export class ItemsController {
  constructor(private readonly items: ItemsService) {}

  @Get()
  list(@Query() query: Record<string, string | undefined>) {
    return this.items.listItems({
      collectionTypeId: query.collectionTypeId,
      q: query.q,
      filters: query.filters,
      page: query.page,
      pageSize: query.pageSize,
      sort: query.sort,
      order: query.order,
    });
  }

  @Get(':itemId/images/:imageId/file')
  async getImageFile(
    @Param('itemId') itemIdRaw: string,
    @Param('imageId') imageIdRaw: string,
    @Req() req: Request,
    @Res({ passthrough: true }) res: Response,
  ): Promise<StreamableFile | undefined> {
    const itemId = parseIdValue(itemIdRaw, 'itemId');
    const imageId = parseIdValue(imageIdRaw, 'imageId');
    const result = await this.items.getImageStream(
      itemId,
      imageId,
      req.headers['if-none-match'],
    );
    res.setHeader('ETag', result.etag);
    res.setHeader('Cache-Control', 'private, max-age=300');
    res.setHeader('X-Content-Type-Options', 'nosniff');
    if (result.notModified) {
      res.status(304);
      return undefined;
    }
    res.setHeader('Content-Type', result.mimeType);
    res.setHeader('Content-Length', String(result.sizeBytes));
    return new StreamableFile(result.body, { type: result.mimeType, length: result.sizeBytes });
  }

  @Get(':id')
  get(@Param('id') id: string) {
    return this.items.getItem(parseIdValue(id));
  }

  @Post()
  @UseInterceptors(ITEM_FILES_INTERCEPTOR)
  create(
    @Req() req: Request,
    @Body() body: unknown,
    @UploadedFiles() files: UploadedFileLike[] | undefined,
  ) {
    const payload = parseItemPayload(req, body);
    return this.items.createItem(payload, files ?? []);
  }

  @Put(':id')
  @UseInterceptors(ITEM_FILES_INTERCEPTOR)
  update(
    @Param('id') id: string,
    @Req() req: Request,
    @Body() body: unknown,
    @UploadedFiles() files: UploadedFileLike[] | undefined,
  ) {
    return this.items.updateItem(
      parseIdValue(id),
      parseItemPayload(req, body),
      files ?? [],
    );
  }

  @Delete(':id')
  remove(@Param('id') id: string) {
    return this.items.deleteItem(parseIdValue(id));
  }

  @Post(':id/images')
  @UseInterceptors(
    FileInterceptor('file', {
      limits: { fileSize: MAX_IMAGE_BYTES, files: 1, fields: 5 },
    }),
  )
  uploadImage(
    @Param('id') id: string,
    @Body('imageViewId') imageViewIdRaw: string | undefined,
    @UploadedFile() file: UploadedFileLike | undefined,
  ) {
    if (imageViewIdRaw === undefined || imageViewIdRaw === '') {
      throw ApiError.badRequest('View obrigatória.', [
        detail('imageViewId', 'REQUIRED', 'Informe imageViewId.'),
      ]);
    }
    return this.items.replaceImage(
      parseIdValue(id),
      parseIdValue(imageViewIdRaw, 'imageViewId'),
      file,
    );
  }

  @Delete(':id/images/:imageId')
  deleteImage(@Param('id') id: string, @Param('imageId') imageId: string) {
    return this.items.deleteImage(parseIdValue(id), parseIdValue(imageId, 'imageId'));
  }

  @Post(':id/tags')
  addTag(@Param('id') id: string, @Body() body: unknown) {
    return this.items.addTag(parseIdValue(id), body);
  }

  @Delete(':id/tags/:tagId')
  removeTag(
    @Param('id') id: string,
    @Param('tagId') tagId: string,
    @Query('fieldId') fieldId?: string,
  ) {
    return this.items.removeTag(parseIdValue(id), tagId, fieldId);
  }
}
