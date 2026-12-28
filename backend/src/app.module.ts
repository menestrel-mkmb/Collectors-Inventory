import { MiddlewareConsumer, Module, NestModule } from '@nestjs/common';
import { CollectionTypesModule } from './collection-types/collection-types.module';
import { OriginGuardMiddleware } from './common/origin-guard.middleware';
import { RequestContextMiddleware } from './common/request-context.middleware';
import { ValidationModule } from './common/validation.module';
import { HealthController } from './health/health.controller';
import { ItemsModule } from './items/items.module';
import { PrismaModule } from './prisma/prisma.module';
import { StorageModule } from './storage/storage.module';
import { TagsModule } from './tags/tags.module';

@Module({
  imports: [
    PrismaModule,
    ValidationModule,
    StorageModule,
    CollectionTypesModule,
    ItemsModule,
    TagsModule,
  ],
  controllers: [HealthController],
})
export class AppModule implements NestModule {
  configure(consumer: MiddlewareConsumer): void {
    consumer.apply(RequestContextMiddleware, OriginGuardMiddleware).forRoutes('*');
  }
}
