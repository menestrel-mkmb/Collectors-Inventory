import { Body, Controller, Get, Post, Query } from '@nestjs/common';
import { TagsService } from './tags.service';

@Controller('tags')
export class TagsController {
  constructor(private readonly tags: TagsService) {}

  @Get()
  list(@Query('q') q?: string) {
    return this.tags.list(q);
  }

  @Post()
  create(@Body() body: unknown) {
    return this.tags.create(body);
  }
}
