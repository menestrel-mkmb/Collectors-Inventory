import { Injectable, NestMiddleware } from '@nestjs/common';
import { NextFunction, Request, Response } from 'express';

const MUTATING_METHODS = new Set(['POST', 'PUT', 'PATCH', 'DELETE']);
const LOCAL_HOSTNAMES = new Set(['localhost', '127.0.0.1', '::1', '[::1]']);

function hostnameFromHostHeader(hostHeader: string | undefined): string | null {
  if (!hostHeader) return null;
  const trimmed = hostHeader.trim().toLowerCase();
  if (trimmed.startsWith('[')) {
    const end = trimmed.indexOf(']');
    return end > 0 ? trimmed.slice(0, end + 1) : null;
  }
  return trimmed.split(':')[0] || null;
}

@Injectable()
export class OriginGuardMiddleware implements NestMiddleware {
  use(req: Request, res: Response, next: NextFunction): void {
    const requestHostname = hostnameFromHostHeader(req.headers.host);
    if (!requestHostname || !LOCAL_HOSTNAMES.has(requestHostname)) {
      res.status(403).json({
        statusCode: 403,
        code: 'FORBIDDEN_HOST',
        message: 'Host não permitido.',
        requestId: req.requestId,
      });
      return;
    }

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
      allowed =
        (originUrl.protocol === 'http:' || originUrl.protocol === 'https:') &&
        LOCAL_HOSTNAMES.has(originUrl.hostname.toLowerCase());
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
