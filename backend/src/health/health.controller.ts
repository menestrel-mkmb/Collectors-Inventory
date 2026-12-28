import { Controller, Get, Res } from '@nestjs/common';
import { Response } from 'express';
import { Prisma } from '@prisma/client';
import { PrismaService } from '../prisma/prisma.service';
import { StorageService } from '../storage/storage.service';

async function withTimeout<T>(promise: Promise<T>, timeoutMs: number): Promise<T> {
  let timer: NodeJS.Timeout | undefined;
  try {
    return await Promise.race([
      promise,
      new Promise<T>((_, reject) => {
        timer = setTimeout(() => reject(new Error('timeout')), timeoutMs);
      }),
    ]);
  } finally {
    if (timer) clearTimeout(timer);
  }
}

@Controller('health')
export class HealthController {
  constructor(
    private readonly prisma: PrismaService,
    private readonly storage: StorageService,
  ) {}

  @Get()
  async health(@Res({ passthrough: true }) res: Response) {
    const [dbOk, storageOk] = await Promise.all([
      this.checkDatabase(),
      this.storage.headBucket(2000),
    ]);
    const ok = dbOk && storageOk;
    res.status(ok ? 200 : 503);
    return {
      status: ok ? 'ok' : 'error',
      db: dbOk ? 'ok' : 'error',
      storage: storageOk ? 'ok' : 'error',
    };
  }

  private async checkDatabase(): Promise<boolean> {
    try {
      await withTimeout(this.prisma.$queryRaw(Prisma.sql`SELECT 1`), 2000);
      return true;
    } catch {
      return false;
    }
  }
}
