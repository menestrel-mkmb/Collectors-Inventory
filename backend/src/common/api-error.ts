export interface ErrorDetail {
  field?: string;
  code: string;
  message?: string;
  [key: string]: unknown;
}

export class ApiError extends Error {
  constructor(
    public readonly statusCode: number,
    public readonly code: string,
    message: string,
    public readonly details?: ErrorDetail[],
  ) {
    super(message);
    this.name = 'ApiError';
  }

  static badRequest(message = 'Dados inválidos.', details?: ErrorDetail[], code = 'VALIDATION_ERROR'): ApiError {
    return new ApiError(400, code, message, details);
  }

  static notFound(message = 'Recurso não encontrado.', code = 'NOT_FOUND'): ApiError {
    return new ApiError(404, code, message);
  }

  static conflict(code: string, message: string, details?: ErrorDetail[]): ApiError {
    return new ApiError(409, code, message, details);
  }

  static unsupportedMediaType(message: string, details?: ErrorDetail[]): ApiError {
    return new ApiError(415, 'UNSUPPORTED_MEDIA_TYPE', message, details);
  }

  static badGateway(code: string, message: string): ApiError {
    return new ApiError(502, code, message);
  }
}
