import { Injectable, Logger, NestMiddleware } from '@nestjs/common';
import { NextFunction, Request, Response } from 'express';
import { randomUUID } from 'node:crypto';

@Injectable()
export class RequestContextMiddleware implements NestMiddleware {
  private readonly logger = new Logger('HTTP');

  use(req: Request, res: Response, next: NextFunction): void {
    const incoming = req.header('x-request-id');
    const requestId =
      incoming && /^[A-Za-z0-9._-]{1,80}$/.test(incoming) ? incoming : randomUUID();
    req.requestId = requestId;
    res.setHeader('X-Request-Id', requestId);
    const start = Date.now();
    res.on('finish', () => {
      if (req.path === '/api/health') return;
      const duration = Date.now() - start;
      const route = (req.originalUrl ?? req.url ?? '').split('?')[0];
      this.logger.log(
        `${req.method} ${route} ${res.statusCode} ${duration}ms requestId=${requestId}`,
      );
    });
    next();
  }
}
