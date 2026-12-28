import { Injectable } from '@nestjs/common';
import { Prisma } from '@prisma/client';
import { ApiError } from '../common/api-error';
import { LIMITS } from '../common/constants';
import { detail, isPlainObject } from '../common/validation';
import { PrismaService } from '../prisma/prisma.service';

@Injectable()
export class TagsService {
  constructor(private readonly prisma: PrismaService) {}

  async list(q?: string) {
    let search: string | undefined;
    if (q !== undefined && q !== null) {
      if (typeof q !== 'string') {
        throw ApiError.badRequest('Busca inválida.', [
          detail('q', 'INVALID_VALUE', 'Busca inválida.'),
        ]);
      }
      if (q.length > LIMITS.q) {
        throw ApiError.badRequest('Busca inválida.', [
          detail('q', 'TOO_LONG', `A busca deve ter até ${LIMITS.q} caracteres.`),
        ]);
      }
      search = q.trim();
    }
    const tags = await this.prisma.tag.findMany({
      where: search ? { name: { contains: search, mode: 'insensitive' } } : undefined,
      orderBy: [{ name: 'asc' }, { id: 'asc' }],
      take: 500,
      select: { id: true, name: true, createdAt: true },
    });
    return tags;
  }

  async create(body: unknown) {
    if (!isPlainObject(body) || typeof body.name !== 'string') {
      throw ApiError.badRequest('Dados inválidos.', [
        detail('name', 'INVALID_NAME', 'Informe o nome da tag.'),
      ]);
    }
    const name = body.name.trim().replace(/\s+/g, ' ');
    if (name.length < 1 || name.length > LIMITS.tagName) {
      throw ApiError.badRequest('Nome de tag inválido.', [
        detail('name', 'INVALID_NAME', `Use entre 1 e ${LIMITS.tagName} caracteres.`),
      ]);
    }
    const existing = await this.prisma.tag.findFirst({
      where: { name: { equals: name, mode: 'insensitive' } },
      select: { id: true, name: true },
    });
    if (existing) {
      throw this.tagExistsError(existing);
    }
    try {
      const tag = await this.prisma.tag.create({
        data: { name },
        select: { id: true, name: true, createdAt: true },
      });
      return tag;
    } catch (error) {
      if (error instanceof Prisma.PrismaClientKnownRequestError && error.code === 'P2002') {
        const found = await this.prisma.tag.findFirst({
          where: { name: { equals: name, mode: 'insensitive' } },
          select: { id: true, name: true },
        });
        if (found) throw this.tagExistsError(found);
        throw ApiError.conflict('TAG_EXISTS', 'Já existe uma tag com este nome.');
      }
      throw error;
    }
  }

  private tagExistsError(existing: { id: number; name: string }): ApiError {
    return ApiError.conflict('TAG_EXISTS', `A tag "${existing.name}" já existe.`, [
      detail('name', 'TAG_EXISTS', `A tag "${existing.name}" já existe.`, {
        existing: { id: existing.id, name: existing.name },
      }),
    ]);
  }
}
