import { Injectable, NestMiddleware } from '@nestjs/common';
import { NextFunction, Request, Response } from 'express';

const MUTATING_METHODS = new Set(['POST', 'PUT', 'PATCH', 'DELETE']);

@Injectable()
export class OriginGuardMiddleware implements NestMiddleware {
  use(req: Request, res: Response, next: NextFunction): void {
    if (!MUTATING_METHODS.has(req.method)) {
      next();
      return;
    }
    const origin = req.headers.origin;
    if (!origin) {
      next();
      return;
    }
    let allowed = false;
    try {
      const originUrl = new URL(origin);
      const host = originUrl.hostname.toLowerCase();
      const requestHost = (req.hostname ?? '').toLowerCase();
      allowed = host === 'localhost' || host === '127.0.0.1' || host === '::1' || host === requestHost;
    } catch {
      allowed = false;
    }
    if (!allowed) {
      res.status(403).json({
        statusCode: 403,
        code: 'FORBIDDEN_ORIGIN',
        message: 'Origem não permitida.',
        requestId: req.requestId,
      });
      return;
    }
    next();
  }
}
