package io.kychnoo.io.kory.google.client

import io.kory.core.chat.chunk.ChatChunk
import io.kory.core.chat.client.ApiKey
import io.kory.core.chat.client.ChatClient
import io.kory.core.chat.request.ChatRequest
import io.kory.core.chat.response.ChatResponse
import io.kory.core.dsl.chat.ChatBuilder
import io.kory.core.dsl.chat.request.ChatRequestBuilder
import io.kory.core.extension.throwable.runCatchingCancelable
import io.kory.core.model.Model
import io.kory.ktor.KoryHttpClient
import io.kory.ktor.data.remote.auth.KoryAuth
import io.kory.ktor.data.remote.config.KoryHttpClientConfig
import io.kory.ktor.exception.KoryHttpException
import io.kory.ktor.shared.serialization.decodeFromJson
import io.kychnoo.io.kory.google.client.config.GoogleConfig
import io.kychnoo.io.kory.google.client.config.GoogleOnHighDemand
import io.kychnoo.io.kory.google.extension.toModels
import io.kychnoo.io.kory.google.generateContent.data.GoogleGenerateContentRequest
import io.kychnoo.io.kory.google.generateContent.dsl.GoogleGenerateContentRequestBuilder
import io.kychnoo.io.kory.google.generateContent.dsl.googleGenerateContentRequest
import io.kychnoo.io.kory.google.generateContent.dto.response.GoogleGenerateContentResponse
import io.kychnoo.io.kory.google.shared.error.exception.GoogleHighDemandException
import io.kychnoo.io.kory.google.shared.error.mapper.GoogleErrorMapper
import io.kychnoo.io.kory.google.shared.model.GoogleModelListResponse
import io.kychnoo.io.kory.google.shared.serialization.json
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext
import kotlin.random.Random
import kotlin.time.Duration.Companion.milliseconds

class GoogleClient(
    private val apiKey: ApiKey = ApiKey.fromEnv("GEMINI_API_KEY"),
    private val config: GoogleConfig = GoogleConfig.ai(),
    httpClient: KoryHttpClient? = null
) : ChatClient {
    private val client: KoryHttpClient = httpClient ?: KoryHttpClient.create(
        KoryHttpClientConfig(
            baseUrl = config.baseUrl,
            auth = KoryAuth.ApiKeyHeader("x-goog-api-key", apiKey.value),
            logging = true
        )
    )

    private suspend inline fun <T> retryOnHighDemand(
        policy: GoogleOnHighDemand,
        crossinline block: suspend () -> T,
    ): T {
        val retry = policy as? GoogleOnHighDemand.Retry ?: return block()
        var attempt = 0
        while (true) {
            try {
                return block()
            } catch (ex: GoogleHighDemandException) {
                if (attempt >= retry.retryCounts) throw ex
                val baseMs = (retry.initialDelay.inWholeMilliseconds shl attempt.coerceAtMost(10))
                    .coerceAtMost(retry.maxDelay.inWholeMilliseconds)
                val jitterMs = (baseMs * retry.jitterFactor * Random.nextDouble()).toLong()
                delay((baseMs + jitterMs).milliseconds)
                attempt++
            }
        }
    }

    suspend fun chatGenerateContent(
        request: GoogleGenerateContentRequest,
        onHighDemandPolicy: GoogleOnHighDemand = config.onHighDemandDefaultPolicy
    ): GoogleGenerateContentResponse = withContext(Dispatchers.IO) {
        val payloadRequest = json.encodeToString(request.toDto())
        val path = config.generateContentPath(request.model)
        retryOnHighDemand(onHighDemandPolicy) {
             runCatchingCancelable {
                client.post(
                    path,
                    payloadRequest
                ).decodeFromJson<GoogleGenerateContentResponse>()
            }.getOrElse { th ->
                 if (th is KoryHttpException.HttpStatus && th.body.isNotEmpty()) {
                     throw GoogleErrorMapper.parseAndMap(th.decodeBody(), th.status, th)
                 }
                 throw th
             }
        }
    }

    suspend fun chatGenerateContent(
        model: String,
        onHighDemandPolicy: GoogleOnHighDemand = config.onHighDemandDefaultPolicy,
        request: GoogleGenerateContentRequestBuilder.() -> Unit
    ): GoogleGenerateContentResponse = chatGenerateContent(googleGenerateContentRequest(model, request), onHighDemandPolicy)

    override suspend fun chat(request: ChatRequest): ChatResponse {
        TODO("Not yet implemented")
    }

    override suspend fun chat(
        model: String,
        blocks: ChatBuilder.() -> Unit
    ): ChatResponse {
        TODO("Not yet implemented")
    }

    override suspend fun chat(block: ChatRequestBuilder.() -> Unit): ChatResponse {
        TODO("Not yet implemented")
    }

    override fun chatStream(request: ChatRequest): Flow<ChatChunk> {
        TODO("Not yet implemented")
    }

    override fun chatStream(
        model: String,
        blocks: ChatBuilder.() -> Unit
    ): Flow<ChatChunk> {
        TODO("Not yet implemented")
    }

    override fun chatStream(block: ChatRequestBuilder.() -> Unit): Flow<ChatChunk> {
        TODO("Not yet implemented")
    }

    suspend fun listGoogleModels(pageSize: Int? = null, pageToken: String? = null): GoogleModelListResponse = withContext(Dispatchers.IO) {
        client.get(
            path = "${config.apiVersion.pathSegment}/models",
            params = mapOf(
                "pageSize" to pageSize,
                "pageToken" to pageToken
            )
        ).decodeFromJson<GoogleModelListResponse>()
    }

    override suspend fun listModels(): List<Model> = listGoogleModels().toModels()
}