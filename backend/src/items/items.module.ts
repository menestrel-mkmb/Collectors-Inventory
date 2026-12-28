import { Module } from '@nestjs/common';
import { ItemsController } from './items.controller';
import { ItemsFilterService } from './items-filter.service';
import { ItemsService } from './items.service';

@Module({
  controllers: [ItemsController],
  providers: [ItemsService, ItemsFilterService],
  exports: [ItemsService],
})
export class ItemsModule {}
