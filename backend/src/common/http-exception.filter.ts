import {
  ArgumentsHost,
  Catch,
  ExceptionFilter,
  HttpException,
  HttpStatus,
  Logger,
} from '@nestjs/common';
import { Prisma } from '@prisma/client';
import { randomUUID } from 'node:crypto';
import { Response } from 'express';
import { ApiError, ErrorDetail } from './api-error';

function extractHttpMessage(response: unknown): { message?: string; details?: ErrorDetail[] } {
  if (typeof response === 'string') return { message: response };
  if (response && typeof response === 'object') {
    const record = response as { message?: unknown; error?: unknown };
    if (Array.isArray(record.message)) {
      return {
        message: 'Dados inválidos.',
        details: record.message.map((item) => ({
          field: 'request',
          code: 'VALIDATION_ERROR',
          message: String(item),
        })),
      };
    }
    if (typeof record.message === 'string') return { message: record.message };
    if (typeof record.error === 'string') return { message: record.error };
  }
  return {};
}

@Catch()
export class HttpExceptionFilter implements ExceptionFilter {
  private readonly logger = new Logger('HttpExceptionFilter');

  catch(exception: unknown, host: ArgumentsHost): void {
    const ctx = host.switchToHttp();
    const response = ctx.getResponse<Response>();
    const request = ctx.getRequest<{ requestId?: string; method?: string; path?: string }>();
    const requestId = request.requestId ?? randomUUID();

    let statusCode = HttpStatus.INTERNAL_SERVER_ERROR;
    let code = 'INTERNAL_ERROR';
    let message = 'Erro interno do servidor.';
    let details: ErrorDetail[] | undefined;

    if (exception instanceof ApiError) {
      statusCode = exception.statusCode;
      code = exception.code;
      message = exception.message;
      details = exception.details;
    } else if (exception instanceof Prisma.PrismaClientKnownRequestError) {
      if (exception.code === 'P2025') {
        statusCode = 404;
        code = 'NOT_FOUND';
        message = 'Recurso não encontrado.';
      } else if (exception.code === 'P2002') {
        statusCode = 409;
        code = 'CONFLICT';
        message = 'Já existe um registro com estes dados.';
      } else if (exception.code === 'P2003') {
        statusCode = 409;
        code = 'CONFLICT';
        message = 'Operação bloqueada por registros relacionados.';
      }
    } else if (exception instanceof HttpException) {
      statusCode = exception.getStatus();
      const extracted = extractHttpMessage(exception.getResponse());
      if (statusCode === 413) {
        code = 'FILE_TOO_LARGE';
        message = 'Arquivo ou requisição muito grande.';
      } else if (statusCode === 404) {
        code = 'NOT_FOUND';
        message = 'Recurso não encontrado.';
      } else if (statusCode === 415) {
        code = 'UNSUPPORTED_MEDIA_TYPE';
        message = extracted.message ?? 'Tipo de arquivo não suportado.';
      } else if (statusCode === 403) {
        code = 'FORBIDDEN';
        message = 'Acesso negado.';
      } else if (statusCode === 400) {
        code = 'VALIDATION_ERROR';
        message = extracted.message ?? 'Requisição inválida.';
        details = extracted.details;
      } else {
        code = 'HTTP_ERROR';
        message = extracted.message ?? exception.message;
        details = extracted.details;
      }
    } else if (exception instanceof SyntaxError && (exception as SyntaxError & { status?: number }).status === 400) {
      statusCode = 400;
      code = 'VALIDATION_ERROR';
      message = 'JSON inválido.';
    } else if (exception instanceof Error && exception.name === 'MulterError') {
      const multerCode = (exception as Error & { code?: string }).code;
      statusCode = multerCode === 'LIMIT_FILE_SIZE' ? 413 : 400;
      code = multerCode === 'LIMIT_FILE_SIZE' ? 'FILE_TOO_LARGE' : 'VALIDATION_ERROR';
      message =
        multerCode === 'LIMIT_FILE_SIZE'
          ? 'Arquivo ou requisição muito grande.'
          : 'Requisição multipart inválida.';
    } else if (exception && typeof exception === 'object') {
      const parseError = exception as {
        status?: number;
        statusCode?: number;
        type?: string;
        message?: string;
      };
      const status = parseError.status ?? parseError.statusCode;
      if (parseError.type === 'entity.too.large' || status === 413) {
        statusCode = 413;
        code = 'FILE_TOO_LARGE';
        message = 'Requisição muito grande.';
      } else if (typeof status === 'number' && status >= 400 && status < 500) {
        statusCode = status;
        code = status === 400 ? 'VALIDATION_ERROR' : 'HTTP_ERROR';
        message =
          status === 400
            ? parseError.type === 'entity.parse.failed'
              ? 'JSON inválido.'
              : parseError.message || 'Requisição inválida.'
            : parseError.message || 'Requisição inválida.';
      }
    }

    if (statusCode >= 500) {
      this.logger.error(
        `${request.method ?? ''} ${request.path ?? ''} -> ${statusCode} ${code} requestId=${requestId} ${exception instanceof Error ? exception.stack ?? exception.message : String(exception)}`,
      );
    }

    response.status(statusCode).json({
      statusCode,
      code,
      message,
      ...(details ? { details } : {}),
      requestId,
    });
  }
}
