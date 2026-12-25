package io.kychnoo.io.kory.google.shared.error.mapper

import io.kory.core.exception.KoryProviderException
import io.kychnoo.io.kory.google.shared.error.exception.GoogleApiException
import io.kychnoo.io.kory.google.shared.error.exception.GoogleHighDemandException
import io.kychnoo.io.kory.google.shared.error.exception.GoogleKeyExpiredException
import io.kychnoo.io.kory.google.shared.error.exception.GoogleNotSupportedLocationException
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull

internal class GoogleErrorMapperTest {

    @Test
    fun mapsHighDemandByCode503() {
        val exception = GoogleErrorMapper.parseAndMap(
            rawBody = """
                {
                  "error": {
                    "code": 503,
                    "message": "The model is overloaded.",
                    "status": "UNAVAILABLE",
                    "details": [
                      {
                        "@type": "type.googleapis.com/google.rpc.ErrorInfo",
                        "reason": "MODEL_CAPACITY_EXHAUSTED",
                        "domain": "googleapis.com",
                        "metadata": {"model": "gemini-2.0-flash"}
                      }
                    ]
                  }
                }
            """.trimIndent(),
            fallbackHttpCode = 500
        )

        assertIs<GoogleHighDemandException>(exception)
        assertEquals(503, exception.code)
        assertEquals("UNAVAILABLE", exception.status)
        assertEquals("MODEL_CAPACITY_EXHAUSTED", exception.reason)
        assertEquals("The model is overloaded.", exception.message)

        val mapped: KoryProviderException = exception.map()
        assertEquals(503, mapped.status)
        assertEquals("The model is overloaded.", mapped.message)
    }

    @Test
    fun mapsHighDemandByStatusUnavailable() {
        val exception = GoogleErrorMapper.parseAndMap(
            rawBody = """
                {"error":{"code":500,"message":"Service unavailable","status":"UNAVAILABLE"}}
            """.trimIndent(),
            fallbackHttpCode = 500
        )

        assertIs<GoogleHighDemandException>(exception)
        assertEquals(503, exception.code)
        assertEquals("UNAVAILABLE", exception.status)
        assertNull(exception.reason)
        assertEquals("Service unavailable", exception.message)
    }

    @Test
    fun mapsHighDemandByReason() {
        val exception = GoogleErrorMapper.parseAndMap(
            rawBody = """
                {
                  "error": {
                    "code": 429,
                    "message": "Resource exhausted",
                    "status": "RESOURCE_EXHAUSTED",
                    "details": [
                      {"@type": "type.googleapis.com/google.rpc.ErrorInfo", "reason": "MODEL_CAPACITY_EXHAUSTED"}
                    ]
                  }
                }
            """.trimIndent(),
            fallbackHttpCode = 429
        )

        assertIs<GoogleHighDemandException>(exception)
        assertEquals(503, exception.code)
        assertEquals("RESOURCE_EXHAUSTED", exception.status)
        assertEquals("MODEL_CAPACITY_EXHAUSTED", exception.reason)
        assertEquals("Resource exhausted", exception.message)
    }

    @Test
    fun mapsHighDemandFromInvalidJsonWithHttp503() {
        val exception = GoogleErrorMapper.parseAndMap(
            rawBody = "Service Unavailable",
            fallbackHttpCode = 503
        )

        assertIs<GoogleHighDemandException>(exception)
        assertEquals(503, exception.code)
        assertNull(exception.status)
        assertNull(exception.reason)
        assertEquals("Service Unavailable", exception.message)
    }

    @Test
    fun mapsLocationNotSupportedByReason() {
        val exception = GoogleErrorMapper.parseAndMap(
            rawBody = """
                {
                  "error": {
                    "code": 400,
                    "message": "Location us-east1 is not available",
                    "status": "FAILED_PRECONDITION",
                    "details": [
                      {"@type": "type.googleapis.com/google.rpc.ErrorInfo", "reason": "LOCATION_NOT_SUPPORTED"}
                    ]
                  }
                }
            """.trimIndent(),
            fallbackHttpCode = 500
        )

        assertIs<GoogleNotSupportedLocationException>(exception)
        assertEquals(400, exception.code)
        assertEquals("FAILED_PRECONDITION", exception.status)
        assertEquals("LOCATION_NOT_SUPPORTED", exception.reason)
        assertEquals("Location us-east1 is not available", exception.message)
        assertEquals(400, exception.map().status)
    }

    @Test
    fun mapsLocationNotSupportedByMessageCaseInsensitively() {
        val exception = GoogleErrorMapper.parseAndMap(
            rawBody = """
                {
                  "error": {
                    "code": 400,
                    "message": "The provided Location is not supported for this model.",
                    "status": "FAILED_PRECONDITION"
                  }
                }
            """.trimIndent(),
            fallbackHttpCode = 400
        )

        assertIs<GoogleNotSupportedLocationException>(exception)
        assertNull(exception.reason)
    }

    @Test
    fun failedPreconditionWithoutLocationReasonIsGeneric() {
        val exception = GoogleErrorMapper.parseAndMap(
            rawBody = """
                {
                  "error": {
                    "code": 400,
                    "message": "Failed precondition",
                    "status": "FAILED_PRECONDITION",
                    "details": [
                      {"@type": "type.googleapis.com/google.rpc.ErrorInfo", "reason": "OTHER_REASON"}
                    ]
                  }
                }
            """.trimIndent(),
            fallbackHttpCode = 400
        )

        assertEquals(GoogleApiException::class, exception::class)
        assertEquals(400, exception.code)
        assertEquals("FAILED_PRECONDITION", exception.status)
        assertEquals("OTHER_REASON", exception.reason)
    }

    @Test
    fun locationReasonWithoutFailedPreconditionIsGeneric() {
        val exception = GoogleErrorMapper.parseAndMap(
            rawBody = """
                {
                  "error": {
                    "code": 400,
                    "message": "Location is not supported",
                    "status": "INVALID_ARGUMENT",
                    "details": [
                      {"@type": "type.googleapis.com/google.rpc.ErrorInfo", "reason": "LOCATION_NOT_SUPPORTED"}
                    ]
                  }
                }
            """.trimIndent(),
            fallbackHttpCode = 400
        )

        assertEquals(GoogleApiException::class, exception::class)
        assertEquals("INVALID_ARGUMENT", exception.status)
        assertEquals("LOCATION_NOT_SUPPORTED", exception.reason)
    }

    @Test
    fun mapsKeyExpiredByReason() {
        val exception = GoogleErrorMapper.parseAndMap(
            rawBody = """
                {
                  "error": {
                    "code": 400,
                    "message": "API key not valid.",
                    "status": "INVALID_ARGUMENT",
                    "details": [
                      {"@type": "type.googleapis.com/google.rpc.ErrorInfo", "reason": "API_KEY_INVALID"}
                    ]
                  }
                }
            """.trimIndent(),
            fallbackHttpCode = 500
        )

        assertIs<GoogleKeyExpiredException>(exception)
        assertEquals(400, exception.code)
        assertEquals("INVALID_ARGUMENT", exception.status)
        assertEquals("API_KEY_INVALID", exception.reason)
        assertEquals("API key not valid.", exception.message)
        assertEquals(400, exception.map().status)
    }

    @Test
    fun mapsKeyExpiredByApiKeyExpiredMessage() {
        val exception = GoogleErrorMapper.parseAndMap(
            rawBody = """
                {
                  "error": {
                    "code": 403,
                    "message": "API key expired. Please renew the API key.",
                    "status": "PERMISSION_DENIED"
                  }
                }
            """.trimIndent(),
            fallbackHttpCode = 403
        )

        assertIs<GoogleKeyExpiredException>(exception)
        assertEquals(400, exception.code)
        assertNull(exception.reason)
        assertEquals("PERMISSION_DENIED", exception.status)
    }

    @Test
    fun mapsKeyExpiredByApiKeyInvalidMessage() {
        val exception = GoogleErrorMapper.parseAndMap(
            rawBody = """
                {
                  "error": {
                    "code": 400,
                    "message": "Request had invalid API_KEY_INVALID credentials.",
                    "status": "INVALID_ARGUMENT"
                  }
                }
            """.trimIndent(),
            fallbackHttpCode = 400
        )

        assertIs<GoogleKeyExpiredException>(exception)
        assertNull(exception.reason)
    }

    @Test
    fun mapsKeyExpiredByExpiredAndKeyWords() {
        val exception = GoogleErrorMapper.parseAndMap(
            rawBody = """
                {
                  "error": {
                    "code": 400,
                    "message": "Your KEY has EXPIRED, please renew it.",
                    "status": "INVALID_ARGUMENT"
                  }
                }
            """.trimIndent(),
            fallbackHttpCode = 400
        )

        assertIs<GoogleKeyExpiredException>(exception)
    }

    @Test
    fun expiredWithoutKeyWordIsGeneric() {
        val exception = GoogleErrorMapper.parseAndMap(
            rawBody = """
                {
                  "error": {
                    "code": 401,
                    "message": "The session expired.",
                    "status": "UNAUTHENTICATED"
                  }
                }
            """.trimIndent(),
            fallbackHttpCode = 401
        )

        assertEquals(GoogleApiException::class, exception::class)
        assertEquals(401, exception.code)
        assertEquals("UNAUTHENTICATED", exception.status)
    }

    @Test
    fun mapsGenericApiError() {
        val cause = IllegalStateException("boom")
        val exception = GoogleErrorMapper.parseAndMap(
            rawBody = """
                {
                  "error": {
                    "code": 400,
                    "message": "Invalid JSON payload received.",
                    "status": "INVALID_ARGUMENT",
                    "details": [
                      {"@type": "type.googleapis.com/google.rpc.ErrorInfo", "reason": "INVALID_ARGUMENT"}
                    ]
                  }
                }
            """.trimIndent(),
            fallbackHttpCode = 500,
            cause = cause
        )

        assertEquals(GoogleApiException::class, exception::class)
        assertEquals(400, exception.code)
        assertEquals("INVALID_ARGUMENT", exception.status)
        assertEquals("INVALID_ARGUMENT", exception.reason)
        assertEquals("Invalid JSON payload received.", exception.message)
        assertEquals(cause, exception.cause)

        val mapped = exception.map()
        assertEquals(400, mapped.status)
        assertEquals("Invalid JSON payload received.", mapped.message)
    }

    @Test
    fun highDemandTakesPrecedenceOverLocationAndKey() {
        val exception = GoogleErrorMapper.parseAndMap(
            rawBody = """
                {
                  "error": {
                    "code": 503,
                    "message": "api key expired; location is not supported",
                    "status": "UNAVAILABLE",
                    "details": [
                      {"reason": "LOCATION_NOT_SUPPORTED"},
                      {"reason": "API_KEY_INVALID"}
                    ]
                  }
                }
            """.trimIndent(),
            fallbackHttpCode = 400
        )

        assertIs<GoogleHighDemandException>(exception)
        assertEquals("LOCATION_NOT_SUPPORTED", exception.reason)
    }

    @Test
    fun locationTakesPrecedenceOverKeyExpired() {
        val exception = GoogleErrorMapper.parseAndMap(
            rawBody = """
                {
                  "error": {
                    "code": 400,
                    "message": "api key expired",
                    "status": "FAILED_PRECONDITION",
                    "details": [
                      {"reason": "LOCATION_NOT_SUPPORTED"},
                      {"reason": "API_KEY_INVALID"}
                    ]
                  }
                }
            """.trimIndent(),
            fallbackHttpCode = 400
        )

        assertIs<GoogleNotSupportedLocationException>(exception)
        assertEquals("LOCATION_NOT_SUPPORTED", exception.reason)
    }

    @Test
    fun invalidJsonFallsBackToHttpCodeAndRawBodyMessage() {
        val exception = GoogleErrorMapper.parseAndMap(
            rawBody = "not a json body",
            fallbackHttpCode = 502
        )

        assertEquals(GoogleApiException::class, exception::class)
        assertEquals(502, exception.code)
        assertNull(exception.status)
        assertNull(exception.reason)
        assertEquals("not a json body", exception.message)
    }

    @Test
    fun blankBodyUsesHttpFallbackMessage() {
        val exception = GoogleErrorMapper.parseAndMap(rawBody = "   ", fallbackHttpCode = 500)

        assertEquals(GoogleApiException::class, exception::class)
        assertEquals(500, exception.code)
        assertNull(exception.status)
        assertNull(exception.reason)
        assertEquals("HTTP 500", exception.message)
    }

    @Test
    fun parsedErrorWithMissingCodeUsesFallbackHttpCode() {
        val rawBody = """{"error":{"status":"INTERNAL","message":"Something failed"}}"""
        val exception = GoogleErrorMapper.parseAndMap(rawBody = rawBody, fallbackHttpCode = 504)

        assertEquals(GoogleApiException::class, exception::class)
        assertEquals(504, exception.code)
        assertEquals("INTERNAL", exception.status)
        assertEquals("Something failed", exception.message)
    }

    @Test
    fun parsedErrorWithBlankMessageFallsBackToRawBody() {
        val rawBody = """{"error":{"code":400,"message":"","status":"INVALID_ARGUMENT"}}"""
        val exception = GoogleErrorMapper.parseAndMap(rawBody = rawBody, fallbackHttpCode = 500)

        assertEquals(400, exception.code)
        assertEquals(rawBody, exception.message)
    }

    @Test
    fun parsedErrorWithMissingMessageAndCodeFallsBack() {
        val rawBody = """{"error":{"status":"INTERNAL"}}"""
        val exception = GoogleErrorMapper.parseAndMap(rawBody = rawBody, fallbackHttpCode = 500)

        assertEquals(500, exception.code)
        assertEquals("INTERNAL", exception.status)
        assertEquals(rawBody, exception.message)
    }

    @Test
    fun parsedCodeTakesPrecedenceOverFallbackHttpCode() {
        val exception = GoogleErrorMapper.parseAndMap(
            rawBody = """{"error":{"code":404,"message":"Not found","status":"NOT_FOUND"}}""",
            fallbackHttpCode = 500
        )

        assertEquals(404, exception.code)
        assertEquals("NOT_FOUND", exception.status)
    }

    @Test
    fun usesFirstNonNullDetailReason() {
        val exception = GoogleErrorMapper.parseAndMap(
            rawBody = """
                {
                  "error": {
                    "code": 400,
                    "message": "Bad request",
                    "status": "INVALID_ARGUMENT",
                    "details": [
                      {
                        "@type": "type.googleapis.com/google.rpc.ErrorInfo",
                        "domain": "googleapis.com",
                        "metadata": {"key": "value"}
                      },
                      {"reason": "SECOND_REASON"},
                      {"reason": "THIRD_REASON"}
                    ]
                  }
                }
            """.trimIndent(),
            fallbackHttpCode = 400
        )

        assertEquals(400, exception.code)
        assertEquals("SECOND_REASON", exception.reason)
    }

    @Test
    fun parsesErrorWithEmptyDetailsAndNullStatus() {
        val exception = GoogleErrorMapper.parseAndMap(
            rawBody = """{"error":{"code":500,"message":"Boom"}}""",
            fallbackHttpCode = 200
        )

        assertEquals(GoogleApiException::class, exception::class)
        assertEquals(500, exception.code)
        assertNull(exception.status)
        assertNull(exception.reason)
        assertEquals("Boom", exception.message)
    }

    @Test
    fun mapsLocationNotSupportedLowercaseMessageWithoutReason() {
        val exception = GoogleErrorMapper.parseAndMap(
            rawBody = """
                {"error":{"code":400,"message":"LOCATION IS NOT SUPPORTED","status":"FAILED_PRECONDITION"}}
            """.trimIndent(),
            fallbackHttpCode = 400
        )

        assertIs<GoogleNotSupportedLocationException>(exception)
    }
}
