package io.kychnoo.io.kory.google.shared.error.mapper

import io.kychnoo.io.kory.google.shared.error.GoogleErrorResponse
import io.kychnoo.io.kory.google.shared.error.exception.GoogleApiException
import io.kychnoo.io.kory.google.shared.error.exception.GoogleHighDemandException
import io.kychnoo.io.kory.google.shared.error.exception.GoogleKeyExpiredException
import io.kychnoo.io.kory.google.shared.error.exception.GoogleNotSupportedLocationException
import io.kychnoo.io.kory.google.shared.serialization.json

object GoogleErrorMapper {

    fun parseAndMap(rawBody: String, fallbackHttpCode: Int, cause: Throwable? = null): GoogleApiException {
        val parsed = runCatching {
            json.decodeFromString<GoogleErrorResponse>(rawBody).error
        }.getOrNull()

        val code = parsed?.code?.takeIf { it > 0 } ?: fallbackHttpCode
        val status = parsed?.status
        val message = parsed?.message?.ifBlank { null } ?: rawBody.ifBlank { "HTTP $code" }
        val reason = parsed?.details?.firstNotNullOfOrNull { it.reason }

        val msgLower = message.lowercase()

        return when {
            code == 503 || status == "UNAVAILABLE" || reason == "MODEL_CAPACITY_EXHAUSTED" ->
                GoogleHighDemandException(status, reason, message, cause)

            status == "FAILED_PRECONDITION" &&
                    (reason == "LOCATION_NOT_SUPPORTED" || "location is not supported" in msgLower) ->
                GoogleNotSupportedLocationException(status, reason, message, cause)

            reason == "API_KEY_INVALID" ||
                    "api key expired" in msgLower ||
                    "api_key_invalid" in msgLower ||
                    ("expired" in msgLower && "key" in msgLower) ->
                GoogleKeyExpiredException(status, reason, message, cause)

            else -> GoogleApiException(code, status, reason, message, cause)
        }
    }
}