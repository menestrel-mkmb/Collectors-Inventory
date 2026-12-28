import { Module } from '@nestjs/common';
import {
  CollectionTypesController,
  FieldsController,
  ImageViewsController,
} from './collection-types.controller';
import { CollectionTypesService } from './collection-types.service';

@Module({
  controllers: [CollectionTypesController, FieldsController, ImageViewsController],
  providers: [CollectionTypesService],
})
export class CollectionTypesModule {}
