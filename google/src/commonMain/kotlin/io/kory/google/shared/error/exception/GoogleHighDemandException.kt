package io.kychnoo.io.kory.google.shared.error.exception

class GoogleHighDemandException(
    status: String?,
    reason: String?,
    message: String,
    cause: Throwable? = null,
) : GoogleApiException(code = 503, status = status, reason = reason, message = message, cause = cause)