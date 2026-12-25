package io.kychnoo.io.kory.google.client

import io.kory.core.chat.Chat
import io.kory.core.chat.client.ApiKey
import io.kory.core.chat.request.ChatRequest
import io.kory.core.message.Role
import io.kory.ktor.KoryHttpClient
import io.kory.ktor.data.remote.auth.KoryAuth
import io.kory.ktor.data.remote.config.KoryHttpClientConfig
import io.kory.ktor.data.remote.factory.KoryHttpEngineFactory
import io.kory.ktor.exception.KoryHttpException
import io.kychnoo.io.kory.google.client.config.GoogleAPIVersion
import io.kychnoo.io.kory.google.client.config.GoogleConfig
import io.kychnoo.io.kory.google.client.config.GoogleOnHighDemand
import io.kychnoo.io.kory.google.generateContent.dsl.googleGenerateContentRequest
import io.kychnoo.io.kory.google.shared.error.exception.GoogleApiException
import io.kychnoo.io.kory.google.shared.error.exception.GoogleHighDemandException
import io.kychnoo.io.kory.google.shared.error.exception.GoogleKeyExpiredException
import io.ktor.client.engine.HttpClientEngine
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.MockRequestHandleScope
import io.ktor.client.engine.mock.respond
import io.ktor.client.engine.mock.toByteArray
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.test.runTest
import kotlinx.io.IOException
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration

internal class GoogleClientTest {

    private val json = Json { ignoreUnknownKeys = true }

    private val successResponse = """
        {
          "candidates": [
            {
              "content": {
                "role": "model",
                "parts": [
                  {"text": "Hello from Gemini"}
                ]
              },
              "finishReason": "STOP",
              "index": 0
            }
          ],
          "usageMetadata": {"promptTokenCount": 5, "candidatesTokenCount": 3},
          "modelVersion": "gemini-2.0-flash",
          "responseId": "resp_123"
        }
    """.trimIndent()

    private val highDemandError = """
        {
          "error": {
            "code": 503,
            "message": "The model is overloaded. Please try again later.",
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
    """.trimIndent()

    private val invalidArgumentError = """
        {
          "error": {
            "code": 400,
            "message": "Invalid JSON payload received.",
            "status": "INVALID_ARGUMENT",
            "details": [
              {
                "@type": "type.googleapis.com/google.rpc.BadRequest",
                "reason": "INVALID_ARGUMENT"
              }
            ]
          }
        }
    """.trimIndent()

    private val keyExpiredError = """
        {
          "error": {
            "code": 400,
            "message": "API key not valid. Please pass a valid API key.",
            "status": "INVALID_ARGUMENT",
            "details": [
              {
                "@type": "type.googleapis.com/google.rpc.ErrorInfo",
                "reason": "API_KEY_INVALID",
                "domain": "googleapis.com"
              }
            ]
          }
        }
    """.trimIndent()

    private val modelsResponse = """
        {
          "models": [
            {
              "name": "models/gemini-2.0-flash",
              "version": "001",
              "displayName": "Gemini 2.0 Flash",
              "description": "Fast model",
              "inputTokenLimit": 1048576,
              "outputTokenLimit": 8192,
              "supportedGenerationMethods": ["generateContent"],
              "unknownField": "ignored"
            },
            {
              "name": "models/gemini-embedding"
            }
          ],
          "nextPageToken": "next-token"
        }
    """.trimIndent()

    private val noDelayRetry = GoogleOnHighDemand.Retry(
        retryCounts = 2,
        initialDelay = Duration.ZERO,
        maxDelay = Duration.ZERO,
        jitterFactor = 0.0
    )

    private fun MockRequestHandleScope.jsonRespond(
        body: String,
        status: HttpStatusCode = HttpStatusCode.OK
    ) = respond(
        content = body,
        status = status,
        headers = headersOf(HttpHeaders.ContentType, "application/json")
    )

    private fun httpClient(
        engine: MockEngine,
        baseUrl: String = "https://generativelanguage.googleapis.com",
        apiKey: String = "test-key"
    ): KoryHttpClient = KoryHttpClient.create(
        KoryHttpClientConfig(
            baseUrl = baseUrl,
            auth = KoryAuth.ApiKeyHeader("x-goog-api-key", apiKey),
            logging = false,
            engineFactory = object : KoryHttpEngineFactory {
                override fun create(): HttpClientEngine = engine
            }
        )
    )

    private fun client(
        engine: MockEngine,
        config: GoogleConfig = GoogleConfig.ai(
            onHighDemandDefault = GoogleOnHighDemand.ThrowException
        ),
        baseUrl: String = "https://generativelanguage.googleapis.com"
    ): GoogleClient = GoogleClient(
        apiKey = ApiKey("test-key"),
        config = config,
        httpClient = httpClient(engine, baseUrl = baseUrl)
    )

    private fun sampleRequest(model: String = "gemini-2.0-flash") = googleGenerateContentRequest(model) {
        content(Role.User) {
            text("Hi")
        }
    }

    @Test
    fun generateContentSendsRequestAndParsesResponse() = runTest {
        val engine = MockEngine { jsonRespond(successResponse) }
        val googleClient = client(engine)

        val response = googleClient.chatGenerateContent(sampleRequest())

        assertEquals("Hello from Gemini", response.outputText)
        assertEquals(1, response.candidates.size)
        assertEquals("STOP", response.candidates.single().finishReason)
        assertEquals(0, response.candidates.single().index)
        assertEquals("gemini-2.0-flash", response.modelVersion)
        assertEquals("resp_123", response.responseId)

        val request = engine.requestHistory.single()
        assertEquals(HttpMethod.Post, request.method)
        assertEquals("generativelanguage.googleapis.com", request.url.host)
        assertEquals("/v1/models/gemini-2.0-flash:generateContent", request.url.encodedPath)
        assertEquals("test-key", request.headers["x-goog-api-key"])
        assertEquals("application/json; charset=utf-8", request.body.contentType?.toString())

        val payload = json.parseToJsonElement(request.body.toByteArray().decodeToString()).jsonObject
        assertEquals("gemini-2.0-flash", payload["model"]?.jsonPrimitive?.content)
        val contents = payload["contents"]!!.jsonArray
        assertEquals(1, contents.size)
        val content = contents.single().jsonObject
        assertEquals("user", content["role"]?.jsonPrimitive?.content)
        val part = content["parts"]!!.jsonArray.single().jsonObject
        assertEquals("Hi", part["text"]?.jsonPrimitive?.content)
    }

    @Test
    fun generateContentDslOverloadSerializesConfiguredRequest() = runTest {
        val engine = MockEngine { jsonRespond(successResponse) }
        val googleClient = client(engine)

        val response = googleClient.chatGenerateContent(
            model = "gemini-2.5-pro",
            onHighDemandPolicy = GoogleOnHighDemand.ThrowException
        ) {
            content(Role.User) {
                text("Describe this") {
                    thought = true
                    thoughtSignature = "sig"
                }
            }
        }

        assertEquals("Hello from Gemini", response.outputText)

        val request = engine.requestHistory.single()
        assertEquals("/v1/models/gemini-2.5-pro:generateContent", request.url.encodedPath)
        val payload = json.parseToJsonElement(request.body.toByteArray().decodeToString()).jsonObject
        assertEquals("gemini-2.5-pro", payload["model"]?.jsonPrimitive?.content)
        val part = payload["contents"]!!.jsonArray.single().jsonObject["parts"]!!.jsonArray.single().jsonObject
        assertEquals("Describe this", part["text"]?.jsonPrimitive?.content)
        assertEquals(true, part["thought"]?.jsonPrimitive?.content?.toBoolean())
        assertEquals("sig", part["thoughtSignature"]?.jsonPrimitive?.content)
    }

    @Test
    fun generateContentUsesVertexPathAndHost() = runTest {
        val config = GoogleConfig.vertex(
            projectId = "my-project",
            location = "us-central1",
            onHighDemandDefault = GoogleOnHighDemand.ThrowException
        )
        val engine = MockEngine { jsonRespond(successResponse) }
        val googleClient = client(
            engine = engine,
            config = config,
            baseUrl = config.baseUrl
        )

        googleClient.chatGenerateContent(sampleRequest("gemini-2.0-flash"))

        val request = engine.requestHistory.single()
        assertEquals("us-central1-aiplatform.googleapis.com", request.url.host)
        assertEquals(
            "/v1/projects/my-project/locations/us-central1/publishers/google/models/gemini-2.0-flash:generateContent",
            request.url.encodedPath
        )
    }

    @Test
    fun generateContentUsesConfiguredApiVersionInPath() = runTest {
        val config = GoogleConfig.ai(
            apiVersion = GoogleAPIVersion.V1BETA,
            onHighDemandDefault = GoogleOnHighDemand.ThrowException
        )
        val engine = MockEngine { jsonRespond(successResponse) }
        val googleClient = client(engine, config = config)

        googleClient.chatGenerateContent(sampleRequest())

        assertEquals(
            "/v1beta/models/gemini-2.0-flash:generateContent",
            engine.requestHistory.single().url.encodedPath
        )
    }

    @Test
    fun generateContentUsesConfigDefaultHighDemandPolicy() = runTest {
        val engine = MockEngine {
            jsonRespond(highDemandError, HttpStatusCode.ServiceUnavailable)
        }
        val googleClient = client(
            engine,
            config = GoogleConfig.ai(onHighDemandDefault = GoogleOnHighDemand.ThrowException)
        )

        val exception = assertFailsWith<GoogleHighDemandException> {
            googleClient.chatGenerateContent(sampleRequest())
        }

        assertEquals(503, exception.code)
        assertEquals("UNAVAILABLE", exception.status)
        assertEquals("MODEL_CAPACITY_EXHAUSTED", exception.reason)
        assertEquals("The model is overloaded. Please try again later.", exception.message)
        assertEquals(1, engine.requestHistory.size)
    }

    @Test
    fun generateContentMapsKeyExpiredErrorWithoutRetry() = runTest {
        val engine = MockEngine {
            jsonRespond(keyExpiredError, HttpStatusCode.BadRequest)
        }
        val googleClient = client(engine)

        val exception = assertFailsWith<GoogleKeyExpiredException> {
            googleClient.chatGenerateContent(sampleRequest(), noDelayRetry)
        }

        assertEquals(400, exception.code)
        assertEquals("INVALID_ARGUMENT", exception.status)
        assertEquals("API_KEY_INVALID", exception.reason)
        assertEquals("API key not valid. Please pass a valid API key.", exception.message)
        assertTrue(exception.cause is KoryHttpException.HttpStatus)
        assertEquals(1, engine.requestHistory.size)
    }

    @Test
    fun generateContentDoesNotRetryNonHighDemandError() = runTest {
        val engine = MockEngine {
            jsonRespond(invalidArgumentError, HttpStatusCode.BadRequest)
        }
        val googleClient = client(engine)

        val exception = assertFailsWith<GoogleApiException> {
            googleClient.chatGenerateContent(sampleRequest(), noDelayRetry)
        }

        assertEquals(GoogleApiException::class, exception::class)
        assertEquals(400, exception.code)
        assertEquals("INVALID_ARGUMENT", exception.status)
        assertEquals(1, engine.requestHistory.size)
    }

    @Test
    fun generateContentRetriesHighDemandAndThenSucceeds() = runTest {
        var attempts = 0
        val engine = MockEngine {
            attempts++
            if (attempts <= 2) {
                jsonRespond(highDemandError, HttpStatusCode.ServiceUnavailable)
            } else {
                jsonRespond(successResponse)
            }
        }
        val googleClient = client(engine)

        val response = googleClient.chatGenerateContent(sampleRequest(), noDelayRetry)

        assertEquals("Hello from Gemini", response.outputText)
        assertEquals(3, attempts)
        assertEquals(3, engine.requestHistory.size)
    }

    @Test
    fun generateContentThrowsAfterRetryCountExhausted() = runTest {
        var attempts = 0
        val engine = MockEngine {
            attempts++
            jsonRespond(highDemandError, HttpStatusCode.ServiceUnavailable)
        }
        val googleClient = client(engine)

        val exception = assertFailsWith<GoogleHighDemandException> {
            googleClient.chatGenerateContent(sampleRequest(), noDelayRetry)
        }

        assertEquals(503, exception.code)
        assertEquals("MODEL_CAPACITY_EXHAUSTED", exception.reason)
        assertEquals(3, attempts)
    }

    @Test
    fun generateContentWithZeroRetriesMakesSingleAttempt() = runTest {
        var attempts = 0
        val engine = MockEngine {
            attempts++
            jsonRespond(highDemandError, HttpStatusCode.ServiceUnavailable)
        }
        val googleClient = client(engine)

        val exception = assertFailsWith<GoogleHighDemandException> {
            googleClient.chatGenerateContent(
                sampleRequest(),
                GoogleOnHighDemand.Retry(
                    retryCounts = 0,
                    initialDelay = Duration.ZERO,
                    maxDelay = Duration.ZERO,
                    jitterFactor = 0.0
                )
            )
        }

        assertEquals(503, exception.code)
        assertEquals(1, attempts)
    }

    @Test
    fun generateContentWithThrowPolicyDoesNotRetry() = runTest {
        var attempts = 0
        val engine = MockEngine {
            attempts++
            jsonRespond(highDemandError, HttpStatusCode.ServiceUnavailable)
        }
        val googleClient = client(engine)

        assertFailsWith<GoogleHighDemandException> {
            googleClient.chatGenerateContent(sampleRequest(), GoogleOnHighDemand.ThrowException)
        }

        assertEquals(1, attempts)
    }

    @Test
    fun generateContentRethrowsEmptyErrorBodyWithoutMappingOrRetry() = runTest {
        var attempts = 0
        val engine = MockEngine {
            attempts++
            respond(
                content = "",
                status = HttpStatusCode.ServiceUnavailable,
                headers = headersOf(HttpHeaders.ContentType, "application/json")
            )
        }
        val googleClient = client(engine)

        val exception = assertFailsWith<KoryHttpException.HttpStatus> {
            googleClient.chatGenerateContent(sampleRequest(), noDelayRetry)
        }

        assertEquals(503, exception.status)
        assertTrue(exception.body.isEmpty())
        assertEquals(1, attempts)
    }

    @Test
    fun generateContentMapsNonJsonErrorBodyUsingHttpStatus() = runTest {
        val engine = MockEngine {
            respond(
                content = "Internal failure",
                status = HttpStatusCode.InternalServerError,
                headers = headersOf(HttpHeaders.ContentType, "text/plain")
            )
        }
        val googleClient = client(engine)

        val exception = assertFailsWith<GoogleApiException> {
            googleClient.chatGenerateContent(sampleRequest(), noDelayRetry)
        }

        assertEquals(GoogleApiException::class, exception::class)
        assertEquals(500, exception.code)
        assertNull(exception.status)
        assertNull(exception.reason)
        assertEquals("Internal failure", exception.message)
        assertEquals(1, engine.requestHistory.size)
    }

    @Test
    fun generateContentMapsInvalidJson503BodyToHighDemand() = runTest {
        val engine = MockEngine {
            respond(
                content = "Service Unavailable",
                status = HttpStatusCode.ServiceUnavailable,
                headers = headersOf(HttpHeaders.ContentType, "text/plain")
            )
        }
        val googleClient = client(engine)

        val exception = assertFailsWith<GoogleHighDemandException> {
            googleClient.chatGenerateContent(sampleRequest(), GoogleOnHighDemand.ThrowException)
        }

        assertEquals(503, exception.code)
        assertNull(exception.status)
        assertNull(exception.reason)
        assertEquals("Service Unavailable", exception.message)
    }

    @Test
    fun generateContentPropagatesMalformedSuccessBodyAsSerializationError() = runTest {
        var attempts = 0
        val engine = MockEngine {
            attempts++
            jsonRespond("""{"candidates": 123}""")
        }
        val googleClient = client(engine)

        assertFailsWith<SerializationException> {
            googleClient.chatGenerateContent(sampleRequest(), noDelayRetry)
        }

        assertEquals(1, attempts)
    }

    @Test
    fun generateContentPropagatesNetworkErrorWithoutMappingOrRetry() = runTest {
        var attempts = 0
        val engine = MockEngine {
            attempts++
            throw IOException("connection refused")
        }
        val googleClient = client(engine)

        val exception = assertFailsWith<KoryHttpException.Network> {
            googleClient.chatGenerateContent(sampleRequest(), noDelayRetry)
        }

        assertTrue(exception.message!!.contains("Network failure calling"))
        assertEquals(1, attempts)
    }

    @Test
    fun listGoogleModelsSendsQueryParamsAndParsesResponse() = runTest {
        val engine = MockEngine { jsonRespond(modelsResponse) }
        val googleClient = client(engine)

        val response = googleClient.listGoogleModels(pageSize = 10, pageToken = "token-1")

        assertEquals(2, response.models.size)
        assertEquals("models/gemini-2.0-flash", response.models[0].name)
        assertEquals(1048576, response.models[0].inputTokenLimit)
        assertEquals("models/gemini-embedding", response.models[1].name)
        assertEquals("next-token", response.nextPageToken)

        val request = engine.requestHistory.single()
        assertEquals(HttpMethod.Get, request.method)
        assertEquals("generativelanguage.googleapis.com", request.url.host)
        assertEquals("/v1/models", request.url.encodedPath)
        assertEquals("10", request.url.parameters["pageSize"])
        assertEquals("token-1", request.url.parameters["pageToken"])
        assertEquals("test-key", request.headers["x-goog-api-key"])
    }

    @Test
    fun listGoogleModelsOmitsNullQueryParams() = runTest {
        val engine = MockEngine { jsonRespond(modelsResponse) }
        val googleClient = client(engine)

        val response = googleClient.listGoogleModels()

        assertEquals(2, response.models.size)
        val request = engine.requestHistory.single()
        assertEquals("/v1/models", request.url.encodedPath)
        assertNull(request.url.parameters["pageSize"])
        assertNull(request.url.parameters["pageToken"])
    }

    @Test
    fun listGoogleModelsUsesConfiguredApiVersionPath() = runTest {
        val config = GoogleConfig.ai(apiVersion = GoogleAPIVersion.V2)
        val engine = MockEngine { jsonRespond(modelsResponse) }
        val googleClient = client(engine, config = config)

        googleClient.listGoogleModels()

        assertEquals("/v2/models", engine.requestHistory.single().url.encodedPath)
    }

    @Test
    fun listGoogleModelsPropagatesHttpStatusError() = runTest {
        val engine = MockEngine {
            jsonRespond(invalidArgumentError, HttpStatusCode.BadRequest)
        }
        val googleClient = client(engine)

        val exception = assertFailsWith<KoryHttpException.HttpStatus> {
            googleClient.listGoogleModels()
        }

        assertEquals(400, exception.status)
        assertTrue(exception.decodeBody().contains("Invalid JSON payload received."))
    }

    @Test
    fun listModelsMapsGoogleModelsToCoreModels() = runTest {
        val engine = MockEngine { jsonRespond(modelsResponse) }
        val googleClient = client(engine)

        val models = googleClient.listModels()

        assertEquals(2, models.size)
        assertEquals("gemini-2.0-flash", models[0].name)
        assertEquals(0L, models[0].createdAt)
        assertEquals("google", models[0].ownedBy)
        assertEquals("1048576", models[0].contextWindow)
        assertEquals("gemini-embedding", models[1].name)
        assertEquals("", models[1].contextWindow)
    }

    @Test
    fun chatStubMethodsThrowNotImplemented() = runTest {
        val engine = MockEngine { error("HTTP request must not be made for stubs") }
        val googleClient = client(engine)
        val request = ChatRequest(chat = Chat(messages = emptyList(), model = "gemini"))

        assertFailsWith<NotImplementedError> { googleClient.chat(request) }
        assertFailsWith<NotImplementedError> { googleClient.chat("gemini") { } }
        assertFailsWith<NotImplementedError> { googleClient.chat { } }
        assertFailsWith<NotImplementedError> { googleClient.chatStream(request) }
        assertFailsWith<NotImplementedError> { googleClient.chatStream("gemini") { } }
        assertFailsWith<NotImplementedError> { googleClient.chatStream { } }

        assertTrue(engine.requestHistory.isEmpty())
    }
}
