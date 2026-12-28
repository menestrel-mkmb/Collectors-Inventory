import {
  Body,
  Controller,
  Delete,
  Get,
  Param,
  Post,
  Put,
  Query,
} from '@nestjs/common';
import { parseIdValue } from '../common/validation';
import { CollectionTypesService } from './collection-types.service';

@Controller('collection-types')
export class CollectionTypesController {
  constructor(private readonly service: CollectionTypesService) {}

  @Get()
  list() {
    return this.service.listTypes();
  }

  @Post()
  create(@Body() body: unknown) {
    return this.service.createType(body);
  }

  @Get(':id')
  get(@Param('id') id: string) {
    return this.service.getTypeDetail(parseIdValue(id));
  }

  @Put(':id')
  update(@Param('id') id: string, @Body() body: unknown) {
    return this.service.updateType(parseIdValue(id), body);
  }

  @Delete(':id')
  remove(@Param('id') id: string, @Query('force') force?: string) {
    return this.service.deleteType(parseIdValue(id), force === 'true');
  }
}

@Controller('collection-types/:typeId/fields')
export class FieldsController {
  constructor(private readonly service: CollectionTypesService) {}

  @Get()
  list(@Param('typeId') typeId: string) {
    return this.service.listFields(parseIdValue(typeId, 'typeId'));
  }

  @Post()
  create(@Param('typeId') typeId: string, @Body() body: unknown) {
    return this.service.createField(parseIdValue(typeId, 'typeId'), body);
  }

  @Put(':fieldId')
  update(
    @Param('typeId') typeId: string,
    @Param('fieldId') fieldId: string,
    @Body() body: unknown,
  ) {
    return this.service.updateField(
      parseIdValue(typeId, 'typeId'),
      parseIdValue(fieldId, 'fieldId'),
      body,
    );
  }

  @Delete(':fieldId')
  remove(@Param('typeId') typeId: string, @Param('fieldId') fieldId: string) {
    return this.service.deleteField(
      parseIdValue(typeId, 'typeId'),
      parseIdValue(fieldId, 'fieldId'),
    );
  }
}

@Controller('collection-types/:typeId/image-views')
export class ImageViewsController {
  constructor(private readonly service: CollectionTypesService) {}

  @Get()
  list(@Param('typeId') typeId: string) {
    return this.service.listViews(parseIdValue(typeId, 'typeId'));
  }

  @Post()
  create(@Param('typeId') typeId: string, @Body() body: unknown) {
    return this.service.createView(parseIdValue(typeId, 'typeId'), body);
  }

  @Put(':viewId')
  update(
    @Param('typeId') typeId: string,
    @Param('viewId') viewId: string,
    @Body() body: unknown,
  ) {
    return this.service.updateView(
      parseIdValue(typeId, 'typeId'),
      parseIdValue(viewId, 'viewId'),
      body,
    );
  }

  @Delete(':viewId')
  remove(@Param('typeId') typeId: string, @Param('viewId') viewId: string) {
    return this.service.deleteView(
      parseIdValue(typeId, 'typeId'),
      parseIdValue(viewId, 'viewId'),
    );
  }
}
