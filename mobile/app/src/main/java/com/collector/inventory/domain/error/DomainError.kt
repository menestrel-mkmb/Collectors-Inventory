package com.collector.inventory.domain.error

data class ErrorDetail(
    val field: String,
    val code: String,
    val message: String,
    val meta: Map<String, Any?> = emptyMap(),
)

class DomainError(
    val code: String,
    override val message: String,
    val details: List<ErrorDetail> = emptyList(),
) : Exception(message)

object ErrorCodes {
    const val VALIDATION_ERROR = "VALIDATION_ERROR"
    const val INVALID_FILTERS = "INVALID_FILTERS"
    const val NOT_FOUND = "NOT_FOUND"
    const val COLLECTION_TYPE_EXISTS = "COLLECTION_TYPE_EXISTS"
    const val COLLECTION_TYPE_HAS_ITEMS = "COLLECTION_TYPE_HAS_ITEMS"
    const val FIELD_EXISTS = "FIELD_EXISTS"
    const val FIELD_TYPE_IMMUTABLE = "FIELD_TYPE_IMMUTABLE"
    const val SYSTEM_FIELD_LOCKED = "SYSTEM_FIELD_LOCKED"
    const val SELECT_OPTION_IN_USE = "SELECT_OPTION_IN_USE"
    const val IMAGE_VIEW_EXISTS = "IMAGE_VIEW_EXISTS"
    const val VIEW_HAS_IMAGES = "VIEW_HAS_IMAGES"
    const val LAST_IMAGE_VIEW = "LAST_IMAGE_VIEW"
    const val VIEW_LIMIT_REACHED = "VIEW_LIMIT_REACHED"
    const val VIEW_REQUIRES_IMAGE = "VIEW_REQUIRES_IMAGE"
    const val TAG_EXISTS = "TAG_EXISTS"
    const val TAG_NOT_FOUND = "TAG_NOT_FOUND"
    const val FIELD_REQUIRED = "FIELD_REQUIRED"
    const val FILE_TOO_LARGE = "FILE_TOO_LARGE"
    const val UNSUPPORTED_MEDIA_TYPE = "UNSUPPORTED_MEDIA_TYPE"
    const val EMPTY_FILE = "EMPTY_FILE"
    const val STORAGE_FULL = "STORAGE_FULL"
    const val IMAGE_STORAGE_ERROR = "IMAGE_STORAGE_ERROR"
    const val DB_ERROR = "DB_ERROR"
    const val REQUIRED = "REQUIRED"
    const val INVALID_VALUE = "INVALID_VALUE"
    const val TYPE_WITHOUT_VIEWS = "TYPE_WITHOUT_VIEWS"
}

fun detail(field: String, code: String, message: String, meta: Map<String, Any?> = emptyMap()): ErrorDetail =
    ErrorDetail(field, code, message, meta)

fun validationError(message: String = "Dados inválidos.", details: List<ErrorDetail>): DomainError =
    DomainError(ErrorCodes.VALIDATION_ERROR, message, details)

fun notFound(message: String = "Registro não encontrado."): DomainError =
    DomainError(ErrorCodes.NOT_FOUND, message)
