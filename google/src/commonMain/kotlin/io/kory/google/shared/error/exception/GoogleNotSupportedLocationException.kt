package io.kychnoo.io.kory.google.shared.error.exception

class GoogleNotSupportedLocationException(
    status: String?,
    reason: String?,
    message: String,
    cause: Throwable? = null,
) : GoogleApiException(code = 400, status = status, reason = reason, message = message, cause = cause)