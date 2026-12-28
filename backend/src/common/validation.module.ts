import { Global, Module } from '@nestjs/common';
import { FieldValueValidator } from './field-value.validator';

@Global()
@Module({
  providers: [FieldValueValidator],
  exports: [FieldValueValidator],
})
export class ValidationModule {}
