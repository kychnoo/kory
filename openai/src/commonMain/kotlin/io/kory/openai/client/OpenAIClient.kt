package io.kory.openai.client

import io.kory.core.chat.client.ChatClient
import io.kory.core.chat.chunk.ChatChunk
import io.kory.core.chat.client.ApiKey
import io.kory.core.chat.files.DeleteFileResult
import io.kory.core.files.api.DeleteApiFileResult
import io.kory.core.chat.request.ChatRequest
import io.kory.core.chat.response.ChatResponse
import io.kory.core.chat.files.UploadFileResult
import io.kory.core.chat.files.UploadFileState
import io.kory.core.chat.request.files.UploadFileRequest
import io.kory.core.dsl.chat.ChatBuilder
import io.kory.core.dsl.chat.koryChat
import io.kory.core.dsl.chat.request.ChatRequestBuilder
import io.kory.core.dsl.chat.request.koryChatRequest
import io.kory.core.dsl.files.UploadFileRequestBuilder
import io.kory.core.dsl.files.UploadFilesRequestBuilder
import io.kory.core.dsl.files.uploadFileRequest
import io.kory.core.dsl.files.uploadFilesRequest
import io.kory.core.exception.files.FileToDeleteNotSelectedException
import io.kory.core.exception.files.upload.FileToUploadNotSelectedException
import io.kory.core.exception.tools.ToolExecutionException
import io.kory.core.extension.content.asAssistantMessages
import io.kory.core.extension.string.asAssistantMessage
import io.kory.core.extension.throwable.runCatchingCancelable
import io.kory.core.files.FilesAPISupport
import io.kory.core.files.KoryFile
import io.kory.core.files.api.ApiFile
import io.kory.core.files.api.ApiFilesList
import io.kory.core.files.progress.MultiFileProgress
import io.kory.core.files.progress.SingleFileProgress
import io.kory.core.files.progress.UploadFileProgressListener
import io.kory.core.mcp.extension.getAllAsKoryTool
import io.kory.core.message.Message
import io.kory.core.message.Role
import io.kory.core.message.content.Content
import io.kory.core.model.Model
import io.kory.core.tool.KoryTool
import io.kory.core.tool.capable.ToolCapable
import io.kory.ktor.KoryHttpClient
import io.kory.ktor.data.remote.auth.KoryAuth
import io.kory.ktor.data.remote.config.KoryHttpClientConfig
import io.kory.ktor.data.remote.model.file.KoryFilePart
import io.kory.ktor.data.remote.model.formdata.KoryFormDataPart
import io.kory.ktor.exception.KoryHttpException
import io.kory.ktor.shared.serialization.decodeFromJson
import io.kory.openai.completions.dsl.OpenAIChatCompletionRequestBuilder
import io.kory.openai.completions.dsl.openAIChatCompletionRequest
import io.kory.openai.completions.dto.OpenAIChatCompletionRequest
import io.kory.openai.completions.dto.OpenAIChatCompletionResponse
import io.kory.openai.shared.model.OpenAIModelListResponse
import io.kory.openai.completions.dto.chunk.OpenAIChatCompletionChunk
import io.kory.openai.files.dsl.OpenAIUploadFileRequestBuilder
import io.kory.openai.files.dsl.OpenAIUploadFilesBuilder
import io.kory.openai.files.dsl.openAIUploadFileRequest
import io.kory.openai.files.dsl.openAIUploadFilesRequest
import io.kory.openai.files.dto.OpenAIFileDeleteResponse
import io.kory.openai.files.dto.OpenAIFileListResponse
import io.kory.openai.files.dto.OpenAIFileObject
import io.kory.openai.files.dto.OpenAIUploadFileRequest
import io.kory.openai.files.model.OpenAIFilePurpose
import io.kory.openai.files.model.OpenAIOrder
import io.kory.openai.files.model.OpenAIPurpose
import io.kory.openai.shared.error.OpenAIErrorResponse
import io.kory.openai.shared.error.OpenAIException
import io.kory.openai.internal.extension.chat.toOpenAIChatCompletionRequest
import io.kory.openai.internal.extension.exception.toException
import io.kory.openai.internal.extension.file.toOpenAIUploadFileRequest
import io.kory.openai.internal.extension.toModels
import io.kory.openai.responses.dsl.OpenAIResponsesRequestBuilder
import io.kory.openai.responses.dsl.openAIResponsesRequest
import io.kory.openai.responses.dto.OpenAIResponsesDeleteResponse
import io.kory.openai.responses.data.OpenAIResponsesRequest
import io.kory.openai.responses.dto.OpenAIResponsesResponse
import io.kory.openai.responses.dto.streaming.OpenAIResponseStreamEvent
import io.kory.openai.responses.extension.toOpenAIResponseException
import io.kory.openai.responses.io.items.OpenAIResponsesFunctionCall
import io.kory.openai.responses.io.items.OpenAIResponsesFunctionCallOutput
import io.kory.openai.responses.io.items.function.OpenAIFunctionCallOutputOutput
import io.kory.openai.responses.io.tool.OpenAIFunctionTool
import io.kory.openai.responses.model.OpenAIResponseStatus
import io.kory.openai.shared.serialization.json
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.launch
import kotlinx.coroutines.supervisorScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.decodeFromJsonElement
import kotlinx.serialization.json.jsonObject
import kotlin.collections.map
import kotlin.getOrElse
import kotlin.let
import kotlin.time.Duration.Companion.seconds

private class PartialToolCallAccumulator(
    val choiceIndex: Int,
    val index: Int,
    var id: String = "",
    var name: String = "",
    val argumentsBuilder: StringBuilder = StringBuilder()
)

/**
 * OpenAI-compatible chat client implementing [ChatClient] and [ToolCapable].
 *
 * Supports chat completions, streaming, tool execution, and model listing.
 * Works with any OpenAI-compatible API (OpenAI, Ollama, Groq, etc.).
 *
 * @param apiKey The API key for authentication.
 * @param baseUrl The base URL of the API (default: `"https://api.openai.com/v1"`).
 * @param httpClient The HTTP client to use. Defaults to a platform-appropriate client:
 * on JVM, the available engine is loaded via ServiceLoader; on Native, the default
 * system engine is used. Bearer authentication is automatically applied.
 *
 * @sample io.kory.openai.samples.client.openAIClientCreation
 * @sample io.kory.openai.samples.chat.basicChatCall
 */
class OpenAIClient(
    private val apiKey: ApiKey = ApiKey.fromEnv("OPENAI_API_KEY"),
    private val baseUrl: String = "https://api.openai.com/v1",
    httpClient: KoryHttpClient? = null
) : ChatClient, ToolCapable, FilesAPISupport {

    private val client: KoryHttpClient = httpClient ?: KoryHttpClient.create(
        KoryHttpClientConfig(
            baseUrl = baseUrl,
            auth = KoryAuth.Bearer(apiKey.value)
        )
    )

    companion object {
        operator fun invoke(
            apiKey: String,
            baseUrl: String = "https://api.openai.com/v1",
            httpClient: KoryHttpClient? = null
        ): OpenAIClient = OpenAIClient(ApiKey(apiKey), baseUrl, httpClient)
    }

    private suspend fun <T, R> runInSupervisorAsyncMap(
        items: Iterable<T>,
        maxConcurrency: Int = 5,
        dispatcher: CoroutineDispatcher = Dispatchers.IO,
        block: suspend (T) -> R
    ): List<R> = supervisorScope {
        val semaphore = Semaphore(maxConcurrency.coerceAtLeast(1))
        items.map { item ->
            async(dispatcher) {
                semaphore.withPermit {
                    block(item)
                }
            }
        }.awaitAll()
    }

    /**
     * Sends a raw OpenAI chat completion request.
     *
     * @param request The OpenAI-specific request.
     * @return The raw OpenAI response.
     * @throws KoryHttpException if the request fails.
     * @throws OpenAIException if OpenAI API returns an error.
     */
    suspend fun chatCompletions(request: OpenAIChatCompletionRequest): OpenAIChatCompletionResponse = withContext(Dispatchers.IO) {
        runCatchingCancelable {
            client.post(
                "chat/completions",
                json.encodeToString(request)
            ).decodeFromJson<OpenAIChatCompletionResponse>()
        }.getOrElse { th ->
            throw when (th) {
                is KoryHttpException.HttpStatus -> {
                    if (th.body.isEmpty()) throw th
                    runCatching {
                        th.decodeFromJson<OpenAIErrorResponse>().toException(th.status)
                    }.getOrDefault(th)
                }

                else -> th
            }
        }
    }

    /**
     * Sends a raw OpenAI chat completion request using the request DSL.
     *
     * @param model The model identifier (e.g. `"gpt-4o"`).
     * @param block DSL builder for configuring optional request settings.
     * @return The raw OpenAI response.
     * @throws KoryHttpException if the request fails.
     * @throws OpenAIException if OpenAI API returns an error.
     *
     * @see OpenAIChatCompletionRequestBuilder
     */
    suspend fun chatCompletions(model: String, block: OpenAIChatCompletionRequestBuilder.() -> Unit): OpenAIChatCompletionResponse {
        return chatCompletions(openAIChatCompletionRequest(model, block))
    }

    suspend fun chatResponses(
        request: OpenAIResponsesRequest,
        onCanceled: ((cancelResult: OpenAIResponsesResponse?) -> Unit)? = null
    ): OpenAIResponsesResponse = withContext(Dispatchers.IO) {
        var responseId: String = ""
        runCatching {
            var response = client.post(
                path = "responses",
                json.encodeToString(request.toDto())
            ).let { resp ->
                resp.decodeFromJson<OpenAIResponsesResponse>().also {
                    it.error?.let { error -> throw error.toOpenAIResponseException(resp.status)}
                    responseId = it.id
                }
            }

            if (request.background) {
                while (response.status == OpenAIResponseStatus.QUEUED || response.status == OpenAIResponseStatus.IN_PROGRESS) {

                    ensureActive()
                    delay(2.seconds)
                    response = retrieveResponse(response.id)
                    responseId = response.id
                    if (response.status == OpenAIResponseStatus.FAILED) {
                        throw IllegalStateException("Background response generation failed: ${response.error}")
                    }
                }
            }

            if (request.toolExecutionConfig.autoExecute) {
                val results = executeResponsesTools(request, response)
                if (results.isNotEmpty()) {
                    val newRequest = request.addItems(response)
                    response = chatResponses(newRequest.addInputItems(results))
                }
            }

            response
        }.getOrElse { th ->
            if (th is CancellationException) {
                if (request.background && responseId.isNotBlank()) {
                    withContext(NonCancellable) {
                        val response = runCatchingCancelable { cancelResponsesResponse(responseId) }.getOrNull()
                        onCanceled?.invoke(response)
                    }
                }
            } else if (th is KoryHttpException.HttpStatus) {
                if (th.body.isEmpty()) throw th
                val apiError = runCatching {
                    th.decodeFromJson<OpenAIResponsesResponse>().error
                }.getOrNull()

                if (apiError != null) {
                    throw apiError.toOpenAIResponseException(th.status)
                }
            }
            throw th
        }
    }

    /**
     * @sample io.kory.openai.samples.client.chatResponsesRequestCreation
     * @sample io.kory.openai.samples.client.chatResponsesFileRequestCreation
     * @sample io.kory.openai.samples.client.chatResponsesToolRequestCreation
     */
    suspend fun chatResponses(model: String, block: OpenAIResponsesRequestBuilder.() -> Unit): OpenAIResponsesResponse =
        chatResponses(openAIResponsesRequest(model, block))

    suspend fun chatResponses(model: String, input: String): OpenAIResponsesResponse = chatResponses(model) {
        inputText(input)
    }


    fun chatResponsesStream(
        request: OpenAIResponsesRequest,
    ): Flow<OpenAIResponseStreamEvent> = flow {
        var responseId = ""

        try {
            val streamRequest = request.copy(stream = true)

            val lineFlow = client.streamPost(
                "responses",
                json.encodeToString(streamRequest.toDto())
            )

            lineFlow.collect { line ->
                if (line.isBlank() || !line.startsWith("data:")) {
                    return@collect
                }

                val data = line
                    .removePrefix("data:")
                    .trim()

                if (data == "[DONE]") {
                    return@collect
                }

                val sEvent = json.decodeFromString<OpenAIResponseStreamEvent>(data)

                responseId = when (sEvent) {
                    is OpenAIResponseStreamEvent.Created -> sEvent.response.id
                    is OpenAIResponseStreamEvent.Completed, OpenAIResponseStreamEvent.Failed, OpenAIResponseStreamEvent.Incomplete -> ""
                    else -> responseId
                }

                emit(sEvent)

                if (sEvent is OpenAIResponseStreamEvent.Completed) {
                    val response = sEvent.response

                    if (request.toolExecutionConfig.autoExecute) {
                        val results = executeResponsesTools(request, response)
                        if (results.isNotEmpty()) {
                            val newRequest = request.addItems(response)
                            emitAll(chatResponsesStream(newRequest.addInputItems(results)))
                        }
                    }
                }
            }
        } catch (th: CancellationException) {
            if (request.background && responseId.isNotBlank()) {
                withContext(NonCancellable) {
                    runCatching {
                        cancelResponsesResponse(responseId)
                    }
                }
            }

            throw th
        }
    }.flowOn(Dispatchers.IO)


    fun chatResponsesStream(
        model: String,
        block: OpenAIResponsesRequestBuilder.() -> Unit
    ): Flow<OpenAIResponseStreamEvent> = chatResponsesStream(openAIResponsesRequest(model, block))

    private suspend fun executeResponsesTools(
        request: OpenAIResponsesRequest,
        response: OpenAIResponsesResponse,
    ): List<OpenAIResponsesFunctionCallOutput>{
        val calls = response.output.filterIsInstance<OpenAIResponsesFunctionCall>().ifEmpty { return emptyList() }

        val semaphore = Semaphore(request.toolExecutionConfig.maxConcurrency.coerceAtLeast(1))
        val toolMap = request.tools.filterIsInstance<OpenAIFunctionTool<*, *>>().associateBy { it.name }

        return coroutineScope {
            calls.map { call ->
                async(request.toolExecutionConfig.executionDispatcher) {
                    semaphore.withPermit {
                        runCatchingCancelable {
                            val tool = toolMap[call.name] ?: throw ToolExecutionException(
                                toolName = call.name,
                                argumentsJson = call.arguments,
                                message = "Tool '${call.name}' is not registered.",
                            )

                            request.toolExecutionConfig.onToolCall?.onToolCall(call.name)

                            val result = tool.executeRaw(call.arguments)
                            call.toFunctionCallOutput(
                                OpenAIFunctionCallOutputOutput.StringOutput(result)
                            )
                        }.getOrElse { th ->
                            if (request.toolExecutionConfig.returnErrorsToAI) {
                                call.toFunctionCallOutput(
                                    OpenAIFunctionCallOutputOutput.StringOutput("Error executing tool ${call.name}: ${th.message ?: th::class.simpleName ?: "unknown error"}")
                                )
                            } else {
                                throw ToolExecutionException(
                                    toolName = call.name,
                                    argumentsJson = call.arguments,
                                    message = "Error executing tool ${call.name}: ${th.message ?: th::class.simpleName ?: "unknown error"}",
                                    cause = th
                                )
                            }
                        }
                    }
                }
            }
        }.awaitAll()
    }

    suspend fun retrieveResponse(
        responseId: String,
        stream: Boolean = false
    ): OpenAIResponsesResponse = withContext(Dispatchers.IO) {
        runCatchingCancelable {
            val response = client.get(
                path = "responses/$responseId",
                params = mapOf(
                    "stream" to stream
                )
            )

            response.decodeFromJson<OpenAIResponsesResponse>().apply {
                error?.let { error ->
                    throw error.toOpenAIResponseException(response.status)
                }
            }
        }.getOrElse { th ->
            throw when (th) {
                is KoryHttpException.HttpStatus -> {
                    if (th.body.isEmpty()) throw th
                    runCatching {
                        th.decodeFromJson<OpenAIResponsesResponse>().error
                    }.getOrNull()?.let {
                        throw it.toOpenAIResponseException(th.status)
                    }
                    th
                }

                else -> th
            }
        }
    }

    suspend fun deleteResponse(responseId: String): OpenAIResponsesDeleteResponse = withContext(Dispatchers.IO) {
        runCatchingCancelable {
            client.delete("responses/$responseId").decodeFromJson<OpenAIResponsesDeleteResponse>()
        }.getOrThrow()
    }

    /**
     * Cancels an in-progress response from the OpenAI Responses API.
     *
     * @param responseId The ID of the response to cancel.
     * @return The [OpenAIResponsesResponse] reflecting the canceled state.
     * @throws io.kory.openai.shared.error.OpenAIResponseException if the API returns an error.
     * @throws KoryHttpException if the HTTP request fails.
     *
     * @see OpenAIResponsesResponse
     */
    suspend fun cancelResponsesResponse(responseId: String): OpenAIResponsesResponse = withContext(Dispatchers.IO) {
        runCatchingCancelable {
            client.post("responses/$responseId/cancel", null).let { resp ->
                resp.decodeFromJson<OpenAIResponsesResponse>()
                    .also { it.error?.let { error -> throw error.toOpenAIResponseException(resp.status)} }
            }
        }.getOrElse { th ->
            throw when (th) {
                is KoryHttpException.HttpStatus -> {
                    if (th.body.isEmpty()) throw th
                    runCatching {
                        th.decodeFromJson<OpenAIResponsesResponse>().error
                    }.getOrNull()?.let { error ->
                        throw error.toOpenAIResponseException(th.status)
                    }

                    th
                }

                else -> th
            }
        }
    }

    /**
     * Sends a chat request to the OpenAI and returns a non-streaming response.
     *
     * @param request A fully configured [ChatRequest] containing the chat, model parameters,
     *   and optional tools.
     * @return A [ChatResponse] with one or more [io.kory.core.chat.choice.ChatChoice] objects.
     * @throws KoryHttpException if the request fails.
     * @throws io.kory.core.exception.KoryProviderException if provider returns an error.
     *
     * @see ChatRequest
     * @see ChatResponse
     *
     * @sample io.kory.openai.samples.client.sendToChatWithChatRequest
     */
    override suspend fun chat(request: ChatRequest): ChatResponse {
        runCatchingCancelable {
            return chatCompletions(request.toOpenAIChatCompletionRequest()).toChatResponse()
        }.getOrElse { th ->
            throw when (th) {
                is OpenAIException -> th.toKoryProviderException()
                else -> th
            }
        }
    }

    /**
     * Sends a chat request to the OpenAI API and returns a non-streaming response.
     *
     * Uses a DSL builder to construct messages with a clean syntax.
     *
     * @param model The name of the AI model to use (e.g., "gpt-4", "gpt-3.5-turbo").
     * @param blocks DSL builder block for constructing chat messages.
     *   Use [ChatBuilder.system], [ChatBuilder.user], [ChatBuilder.assistant],
     *   and [ChatBuilder.tool] to add messages.
     * @return A [ChatResponse] containing one or more [io.kory.core.chat.choice.ChatChoice] objects.
     * @throws KoryHttpException if the request fails.
     * @throws io.kory.core.exception.KoryProviderException if provider returns an error.
     *
     * @see ChatBuilder
     * @see ChatResponse
     * 
     * @sample io.kory.openai.samples.client.sendToChatWithChatDsl
     */
    override suspend fun chat(model: String, blocks: ChatBuilder.() -> Unit): ChatResponse {
        val chat = koryChat(model, blocks)
        return chat(chat.asChatRequest())
    }

    /**
     * Sends a chat request to the OpenAI API and returns a non-streaming response.
     *
     * @param block DSL builder for configuring the full request including messages,
     *   temperature, maxTokens, tools, and reasoning.
     * @return A [ChatResponse] containing one or more [io.kory.core.chat.choice.ChatChoice] objects.
     * @throws KoryHttpException if the request fails.
     * @throws io.kory.core.exception.KoryProviderException if provider returns an error.
     *
     * @see ChatRequestBuilder
     * @see ChatResponse
     *
     * @sample io.kory.openai.samples.client.sendToChatWithChatRequestDsl
     */
    override suspend fun chat(
        block: ChatRequestBuilder.() -> Unit
    ): ChatResponse {
        val request = koryChatRequest(block)
        return chat(request)
    }

    /**
     * Streams raw OpenAI chat completion chunks.
     *
     * @param request The OpenAI-specific request.
     * @return A [Flow] of raw OpenAI streaming chunks.
     * @throws OpenAIException if the OpenAI API returns an error.
     * @throws KoryHttpException if the HTTP request fails (timeout, network, etc.).
     */
    fun chatCompletionsStream(request: OpenAIChatCompletionRequest): Flow<OpenAIChatCompletionChunk> = flow {
        val streamRequest = request.stream()

        val lineFlow = runCatchingCancelable {
            client.streamPost(
                "chat/completions",
                json.encodeToString(streamRequest)
            )
        }.getOrElse { th ->
            throw when (th) {
                is KoryHttpException.HttpStatus -> {
                    if (th.body.isEmpty()) throw th
                    runCatching {
                        th.decodeFromJson<OpenAIErrorResponse>().toException(th.status)
                    }.getOrDefault(th)
                }
                else -> th
            }
        }

        lineFlow.collect { line ->
            if (line.isBlank() || !line.startsWith("data:")) {
                return@collect
            }

            val data = line
                .removePrefix("data: ")
                .trim()

            if (data == "[DONE]") {
                return@collect
            }

            val jsonObject = json.parseToJsonElement(data).jsonObject

            if ("error" in jsonObject) {
                val error = json.decodeFromJsonElement<OpenAIErrorResponse>(jsonObject)

                throw OpenAIException(
                    status = 200,
                    type = error.error.type,
                    param = error.error.param,
                    code = error.error.code,
                    message = error.error.message,
                )
            }

            val chunk = json.decodeFromString<OpenAIChatCompletionChunk>(data)
            emit(chunk)
        }
    }.flowOn(Dispatchers.IO)

    /**
     * Streams raw OpenAI chat completion chunks using the request DSL.
     *
     * @param model The model identifier (e.g. `"gpt-4o"`).
     * @param block DSL builder for configuring optional request settings.
     * @return A [Flow] of raw OpenAI streaming chunks.
     * @throws OpenAIException if the OpenAI API returns an error.
     * @throws KoryHttpException if the HTTP request fails.
     *
     * @see OpenAIChatCompletionRequestBuilder
     */
    fun chatCompletionsStream(model: String, block: OpenAIChatCompletionRequestBuilder.() -> Unit): Flow<OpenAIChatCompletionChunk> {
        return chatCompletionsStream(openAIChatCompletionRequest(model, block))
    }

    /**
     * Sends a chat request to the OpenAI API and returns a streaming response.
     *
     * @param request The fully configured [ChatRequest] containing messages,
     *   model parameters, and optional tools.
     * @return A [Flow] of [ChatChunk] objects, each containing a piece of the
     *   streaming response (text, reasoning, or tool call deltas).
     * @throws io.kory.core.exception.KoryProviderException if the API returns a provider-specific error.
     * @throws KoryHttpException if the HTTP request fails (timeout, network, JSON parsing, etc.).
     *
     * @see ChatRequest
     * @see ChatChunk
     * @sample io.kory.openai.samples.client.sendToChatStreamWithRequest
     */
    override fun chatStream(request: ChatRequest): Flow<ChatChunk> = flow {
        chatCompletionsStream(request.toOpenAIChatCompletionRequest())
            .map { it.toChatChunk() }
            .collect { chunk ->
                emit(chunk)
            }
    }.catch { th ->
        if (th is CancellationException) throw th
        throw when (th) {
            is OpenAIException -> th.toKoryProviderException()
            else -> th
        }
    }

    /**
     * Sends a chat request and returns a streaming response using DSL message builder.
     *
     * @param model The name of the AI model to use.
     * @param blocks DSL builder for constructing chat messages.
     * @return A [Flow] of [ChatChunk] objects.
     * @throws io.kory.core.exception.KoryProviderException if the API returns a provider-specific error.
     * @throws KoryHttpException if the HTTP request fails (timeout, network, JSON parsing, etc.).
     *
     * @see ChatBuilder
     * @see ChatChunk
     * @sample io.kory.openai.samples.client.sendToChatStreamWithDsl
     */
    override fun chatStream(model: String, blocks: ChatBuilder.() -> Unit): Flow<ChatChunk> {
        val chat = koryChat(model, blocks)
        return chatStream(chat.asChatRequest())
    }

    /**
     * Sends a chat request and returns a streaming response using full DSL configuration.
     *
     * @param block DSL builder for configuring messages, temperature, maxTokens, tools, etc.
     * @return A [Flow] of [ChatChunk] objects.
     * @throws io.kory.core.exception.KoryProviderException if the API returns a provider-specific error.
     * @throws KoryHttpException if the HTTP request fails (timeout, network, JSON parsing, etc.).
     *
     * @see ChatRequestBuilder
     * @see ChatChunk
     * @sample examples.openai.client.sendToChatStreamWithRequestBuilder
     */
    override fun chatStream(
        block: ChatRequestBuilder.() -> Unit
    ): Flow<ChatChunk> {
        val request = koryChatRequest(block)
        return chatStream(request)
    }

    /**
     * Lists all available OpenAI models.
     *
     * @return The raw OpenAI model list response.
     * @throws KoryHttpException
     * if the API returns a non-2xx status.
     */
    suspend fun listOpenAIModels(): OpenAIModelListResponse = withContext(Dispatchers.IO) {
        client.get("models").decodeFromJson<OpenAIModelListResponse>()
    }

    /**
     * Retrieves the list of available models from the OpenAI API.
     *
     * @return A list of [Model] objects.
     * @throws KoryHttpException if the API request fails.
     *
     * @see Model
     */
    override suspend fun listModels(): List<Model> = listOpenAIModels().toModels()

    override suspend fun executeTool(
        toolCall: Content.ToolCall,
        toolMap: Map<String, KoryTool<*, *>>
    ): String = withContext(Dispatchers.Default) {
        val tool = toolMap[toolCall.name]
            ?: throw ToolExecutionException(
                toolName = toolCall.name,
                argumentsJson = toolCall.argumentsJson,
                message = "Tool '${toolCall.name}' is not registered.",
            )

        runCatchingCancelable {
            tool.executeRaw(requireNotNull(toolCall.argumentsJson))
        }.getOrElse { th ->
            throw ToolExecutionException(
                toolName = toolCall.name,
                argumentsJson = toolCall.argumentsJson,
                message = "Error executing tool ${toolCall.name}: ${th.message ?: th::class.simpleName ?: "unknown error"}",
                cause = th
            )
        }
    }

    /**
     * Sends a chat request with tool support and returns a non-streaming response.
     *
     * If autoExecute is true, automatically executes tools and continues the conversation
     * until no more tool calls are requested.
     *
     * @param request The fully configured [ChatRequest] with tools.
     * @param autoExecute If true, automatically executes tools and continues the conversation.
     * @param onToolCall Callback invoked when a tool is called (name, argumentsJson).
     * @return A [ChatResponse] with the final response.
     * @throws KoryHttpException if the request fails.
     * @throws io.kory.core.exception.KoryProviderException if provider returns an error.
     * @throws ToolExecutionException if there are errors in running the tools.
     *
     * @see ChatRequest
     * @see ChatResponse
     * @sample io.kory.openai.samples.client.sendToChatWithToolsRequest
     */
    override suspend fun chatWithTools(
        request: ChatRequest,
        autoExecute: Boolean,
        maxSteps: Int?,
        currentStep: Int,
        onToolCall: ToolCapable.ToolCallCallback,
        onToolExecutionFailed: ToolCapable.ToolExecutionFailedCallback
    ): ChatResponse {
        if (request.tools.isEmpty() || !autoExecute) {
            return chat(request)
        }

        if (maxSteps != null && currentStep >= maxSteps) return chat(request.copy(tools = emptyList()))

        val response = chat(request)
        if (response.choices.isEmpty()) return response

        val choicesWithTools = response.choices.filter { choice ->
            choice.contents.any { it is Content.ToolCall }
        }

        if (choicesWithTools.isEmpty()) return response

        val updatedChoices = coroutineScope {
            choicesWithTools.map { choice ->
                async {
                    processChoiceBranch(
                        request = request,
                        choiceIndex = choice.index,
                        contents = choice.contents,
                        maxSteps = maxSteps,
                        currentStep = currentStep,
                        onToolCall = onToolCall,
                        onToolExecutionFailed = onToolExecutionFailed
                    )
                }
            }.awaitAll()
        }

        return ChatResponse(
            choices = updatedChoices.flatMap { it.choices },
            usage = response.usage,
        )
    }

    private suspend fun processChoiceBranch(
        request: ChatRequest,
        choiceIndex: Int,
        contents: List<Content.Response>,
        maxSteps: Int?,
        currentStep: Int,
        onToolCall: ToolCapable.ToolCallCallback,
        onToolExecutionFailed: ToolCapable.ToolExecutionFailedCallback
    ): ChatResponse {
        val toolCalls = contents.filterIsInstance<Content.ToolCall>()
        val branchText = contents.filterIsInstance<Content.Text>().joinToString("")

        val toolMap = request.tools.getAllAsKoryTool().associateBy { it.name }
        val messages = request.chat.messages.toMutableList()

        if (branchText.isNotBlank()) {
            messages.add(branchText.asAssistantMessage())
        }

        messages.addAll(toolCalls.asAssistantMessages())

        val results = coroutineScope {
            toolCalls.map { call ->
                async {
                    onToolCall?.invoke(choiceIndex, call.name, call.argumentsJson)

                    val executionResult = runCatchingCancelable {
                        executeTool(call, toolMap)
                    }.getOrElse { th ->
                        onToolExecutionFailed?.invoke(th)
                        "Error executing tool '${call.name}': ${th.message ?: "Unknown error"}"
                    }

                    call to executionResult
                }
            }.awaitAll()
        }

        results.forEach { (call, result) ->
            messages.add(
                Message(
                    role = Role.Tool,
                    content = Content.ToolResult(
                        toolCallId = call.id,
                        content = result,
                        name = call.name
                    )
                )
            )
        }

        val branchRequest = request.copy(
            chat = request.chat.copy(messages = messages),
            choicesCount = 1
        )

        val branchResponse = chatWithTools(
            request = branchRequest,
            autoExecute = true,
            maxSteps = maxSteps,
            currentStep = currentStep + 1,
            onToolCall = onToolCall
        )

        return branchResponse.copy(
            choices = branchResponse.choices.map { it.copy(index = choiceIndex) }
        )
    }

    /**
     * Sends a chat request with tool support using full DSL configuration.
     *
     * @param autoExecute If true, automatically executes tools and continues the conversation.
     * @param onToolCall Callback invoked when a tool is called.
     * @param block DSL builder for configuring messages, temperature, maxTokens, tools, etc.
     * @return A [ChatResponse] with the final response.
     * @throws KoryHttpException if the request fails.
     * @throws io.kory.core.exception.KoryProviderException if provider returns an error.
     * @throws ToolExecutionException if there are errors in running the tools.
     *
     * @see ChatRequestBuilder
     * @see ChatResponse
     * @sample io.kory.openai.samples.client.sendToChatWithToolsRequestBuilder
     */
    override suspend fun chatWithTools(
        autoExecute: Boolean,
        maxSteps: Int?,
        currentStep: Int,
        onToolCall: ToolCapable.ToolCallCallback,
        onToolExecutionFailed: ToolCapable.ToolExecutionFailedCallback,
        block: ChatRequestBuilder.() -> Unit
    ): ChatResponse {
        val request = koryChatRequest(block)
        return chatWithTools(
            request = request,
            maxSteps = maxSteps,
            autoExecute = autoExecute,
            onToolCall = onToolCall,
            onToolExecutionFailed = onToolExecutionFailed
        )
    }

    /**
     * Sends a chat request with tool support and returns a streaming response.
     *
     * Tool calls are accumulated from deltas. If autoExecute is true, executes tools
     * and continues streaming with the results.
     *
     * @param request The fully configured [ChatRequest] with tools.
     * @param autoExecute If true, automatically executes tools and continues the conversation.
     * @param onFullToolCollected Callback invoked when a complete tool call is collected.
     * @param onToolCall Callback invoked when a tool is executed.
     * @return A [Flow] of [ChatChunk] objects.
     * @throws io.kory.core.exception.KoryProviderException if the API returns a provider-specific error.
     * @throws KoryHttpException if the HTTP request fails (timeout, network, JSON parsing, etc.).
     * @throws ToolExecutionException if there are errors in running the tools.
     *
     * @see ChatRequest
     * @see ChatChunk
     * @sample io.kory.openai.samples.client.sendToChatStreamWithToolsRequest
     */
    override fun chatStreamWithTools(
        request: ChatRequest,
        autoExecute: Boolean,
        maxSteps: Int?,
        currentStep: Int,
        onFullToolCollected: ToolCapable.ToolCallCallback,
        onToolCall: ToolCapable.ToolCallCallback,
        onToolExecutionFailed: ToolCapable.ToolExecutionFailedCallback
    ): Flow<ChatChunk> = flow {
        val toolBuffers = mutableMapOf<Pair<Int, Int>, PartialToolCallAccumulator>()
        val textBuffers = mutableMapOf<Int, StringBuilder>()

        chatStream(request).collect { chunk ->
            var hasToolDelta = false

            for (choice in chunk.choices) {
                when (val content = choice.content) {
                    is Content.Text -> {
                        textBuffers.getOrPut(choice.index) { StringBuilder() } .append(content.text)
                    }
                    is Content.ToolCallDelta -> {
                        hasToolDelta = true
                        val buffer = toolBuffers.getOrPut(choice.index to content.index) {
                            PartialToolCallAccumulator(choiceIndex = choice.index, index = content.index)
                        }
                        content.id?.let { if (it.isNotEmpty()) buffer.id = it}
                        content.name?.let { if (it.isNotEmpty()) buffer.name = it }
                        content.argumentsChunk?.let { buffer.argumentsBuilder.append(it) }
                    }
                    else -> Unit
                }
            }

            if (!hasToolDelta || !autoExecute) emit(chunk)
        }

        if (!autoExecute) return@flow
        if (maxSteps != null && currentStep >= maxSteps) return@flow

        val byChoice = toolBuffers.values
            .filter { it.name.isNotEmpty() }
            .groupBy { it.choiceIndex }

        if (byChoice.isEmpty()) return@flow

        val branchFlows = byChoice.map { (choiceIndex, buffers) ->
            continueBranch(request, choiceIndex, textBuffers[choiceIndex]?.toString().orEmpty(), buffers,
                maxSteps, currentStep,
                onFullToolCollected, onToolCall, onToolExecutionFailed)
        }

        emitAll(branchFlows.merge())
    }.flowOn(Dispatchers.IO)

    private fun continueBranch(
        request: ChatRequest,
        choiceIndex: Int,
        branchText: String,
        buffers: List<PartialToolCallAccumulator>,
        maxSteps: Int?,
        currentStep: Int,
        onFullToolCollected: ToolCapable.ToolCallCallback,
        onToolCall: ToolCapable.ToolCallCallback,
        onToolExecutionFailed: ToolCapable.ToolExecutionFailedCallback
    ): Flow<ChatChunk> = flow {
        val calls = buffers.sortedBy { it.index }.map { buffer ->
            Content.ToolCall(
                id = buffer.id,
                name = buffer.name,
                argumentsJson = buffer.argumentsBuilder.toString()
            )
        }

        calls.forEach { call ->
            onFullToolCollected?.invoke(choiceIndex, call.name, call.argumentsJson)
        }

        val toolMap = request.tools.getAllAsKoryTool().associateBy { it.name }
        val messages = request.chat.messages.toMutableList()

        if (branchText.isNotBlank()) {
            messages.add(branchText.asAssistantMessage())
        }

        messages.addAll(calls.asAssistantMessages())

        val results = coroutineScope {
            calls.map { call ->
                async {
                    onToolCall?.invoke(choiceIndex, call.name, call.argumentsJson)

                    val executionResult = runCatching {
                        executeTool(call, toolMap)
                    }.getOrElse { th ->
                        onToolExecutionFailed?.invoke(th)
                        "Error executing tool '${call.name}': ${th.message ?: "Unknown error"}"
                    }

                    call to executionResult
                }
            }.awaitAll()
        }

        results.forEach { (call, result) ->
            messages.add(
                Message(
                    role = Role.Tool,
                    content = Content.ToolResult(
                        toolCallId = call.id,
                        content = result,
                        name = call.name,
                    )
                )
            )
        }

        val branchRequest = request.copy(
            chat = request.chat.copy(messages = messages),
            choicesCount = 1
        )

        chatStreamWithTools(branchRequest, true, maxSteps, currentStep + 1, onFullToolCollected, onToolCall)
            .collect { chunk ->
                emit(chunk.copy(choices = chunk.choices.map { it.copy(index = choiceIndex) }))
            }

    }.flowOn(Dispatchers.IO)

    /**
     * Sends a chat request with tool support and returns a streaming response using full DSL configuration.
     *
     * @param autoExecute If true, automatically executes tools and continues the conversation.
     * @param onFullToolCollected Callback invoked when a complete tool call is collected.
     * @param onToolCall Callback invoked when a tool is executed.
     * @param block DSL builder for configuring messages, temperature, maxTokens, tools, etc.
     * @return A [Flow] of [ChatChunk] objects.
     * @throws io.kory.core.exception.KoryProviderException if the API returns a provider-specific error.
     * @throws KoryHttpException if the HTTP request fails (timeout, network, JSON parsing, etc.).
     *
     * @see ChatRequestBuilder
     * @see ChatChunk
     * @sample io.kory.openai.samples.client.sendToChatStreamWithToolsRequestBuilder
     */
    override fun chatStreamWithTools(
        autoExecute: Boolean,
        maxSteps: Int?,
        currentStep: Int,
        onFullToolCollected: ToolCapable.ToolCallCallback,
        onToolCall: ToolCapable.ToolCallCallback,
        onToolExecutionFailed: ToolCapable.ToolExecutionFailedCallback,
        block: ChatRequestBuilder.() -> Unit
    ): Flow<ChatChunk> {
        val request = koryChatRequest(block)
        return chatStreamWithTools(
            request = request,
            maxSteps = maxSteps,
            currentStep = currentStep,
            onFullToolCollected = onFullToolCollected,
            autoExecute = autoExecute,
            onToolCall = onToolCall,
            onToolExecutionFailed = onToolExecutionFailed
        )
    }

    /* ================================== FILES. ================================== */

    /**
     * Retrieves a paginated list of files uploaded to the OpenAI Files API.
     *
     * @param after A cursor for pagination. Returns files after the given file ID.
     * @param limit Maximum number of files to return.
     * @param order Sort order by creation date.
     * @param purpose Filter files by their intended purpose.
     * @return An [OpenAIFileListResponse] containing the matching files.
     * @throws KoryHttpException if the request fails.
     *
     * @see OpenAIOrder
     * @see OpenAIPurpose
     * @sample io.kory.openai.samples.client.getAllFilesFromOpenAI
     */
    suspend fun listOpenAIFiles(
        after: String? = null,
        limit: Int? = null,
        order: OpenAIOrder? = null,
        purpose: OpenAIPurpose? = null
    ): OpenAIFileListResponse = withContext(Dispatchers.IO) {
        client.get(
            path = "files",
            params = mapOf(
                "after" to after,
                "limit" to limit,
                "order" to order?.value,
                "purpose" to purpose?.value
            )
        ).decodeFromJson()
    }

    /**
     * Uploads a single file to the OpenAI Files API.
     *
     * @param request The upload request containing the file and its purpose.
     * @param onProgress Optional listener for upload progress (0.0–1.0).
     * @return An [OpenAIFileObject] representing the uploaded file.
     * @throws KoryHttpException if the request fails.
     *
     * @sample io.kory.openai.samples.client.uploadSingleFile
     */
    suspend fun uploadOpenAIFile(
        request: OpenAIUploadFileRequest,
        onProgress: UploadFileProgressListener<SingleFileProgress>? = null
    ): OpenAIFileObject = withContext(Dispatchers.IO) {
        val filePart = KoryFilePart(
            name = "file",
            fileName = request.file.getName(),
            mimeType = request.file.mimeTypeStr(),
            size = request.file.getSize(),
            openStream = { request.file.openSource() }
        )

        val parts = listOf(
            KoryFormDataPart.File(filePart),
            KoryFormDataPart.Text("purpose", request.purpose.name)
        )

        client.postMultipart(
            path = "files",
            parts = parts,
            onProgress = onProgress?.let { listener ->
                { progressValue ->
                    listener.onProgress(SingleFileProgress((progressValue)))
                }
            }
        ).decodeFromJson()
    }

    /**
     * Uploads a single file to the OpenAI Files API using the request DSL.
     *
     * @param onProgress Optional listener for upload progress (0.0–1.0).
     * @param purpose The purpose of the file. Defaults to [OpenAIFilePurpose.FINE_TUNE].
     * @param block DSL builder for configuring the upload request.
     * @return An [OpenAIFileObject] representing the uploaded file.
     * @throws KoryHttpException if the request fails.
     *
     * @see OpenAIUploadFileRequestBuilder
     * @sample io.kory.openai.samples.client.uploadSingleFileWithDSL
     */
    suspend fun uploadOpenAIFile(
        onProgress: UploadFileProgressListener<SingleFileProgress>? = null,
        purpose: OpenAIFilePurpose = OpenAIFilePurpose.FINE_TUNE,
        block: OpenAIUploadFileRequestBuilder.() -> Unit
    ): OpenAIFileObject = uploadOpenAIFile(
        request = openAIUploadFileRequest(purpose, block),
        onProgress = onProgress
    )

    /**
     * Uploads multiple files to the OpenAI Files API with controlled concurrency.
     *
     * Each file upload is independent; failures are captured per file in
     * [UploadFileResult].
     *
     * @param requests The list of upload requests.
     * @param maxConcurrency Maximum number of concurrent uploads. Defaults to `5`.
     * @param onProgress Optional listener for per-file upload progress.
     * @return A list of [UploadFileResult] objects (one per request).
     *
     * @throws FileToUploadNotSelectedException if requests list is empty.
     *
     * @see MultiFileProgress
     * @sample io.kory.openai.samples.client.uploadMultiplyFiles
     */
    suspend fun uploadOpenAIFiles(
        requests: List<OpenAIUploadFileRequest>,
        maxConcurrency: Int = 5,
        onProgress: UploadFileProgressListener<MultiFileProgress>? = null
    ): List<UploadFileResult> {
        if (requests.isEmpty()) throw FileToUploadNotSelectedException("Files to upload not selected.")

        return runInSupervisorAsyncMap(requests, maxConcurrency) { request ->
            val fileName = request.file.getName()
            runCatchingCancelable {
                uploadOpenAIFile(request) { singleProgress ->
                    onProgress?.onProgress(MultiFileProgress(fileName, singleProgress.value))
                }
            }.fold(
                onSuccess = { UploadFileResult.Success(fileName, it) },
                onFailure = { UploadFileResult.Failure(fileName, it) }
            )
        }
    }

    /**
     * Uploads multiple files to the OpenAI Files API using the DSL.
     *
     * @param maxConcurrency Maximum number of concurrent uploads. Defaults to `5`.
     * @param onProgress Optional listener for per-file upload progress.
     * @param requests DSL builder for configuring the upload requests.
     * @return A list of [UploadFileResult] objects (one per request).
     *
     * @see OpenAIUploadFilesBuilder
     * @see MultiFileProgress
     * @sample io.kory.openai.samples.client.uploadMultiplyFilesWithDSL
     */
    suspend fun uploadOpenAIFiles(
        maxConcurrency: Int = 5,
        onProgress: UploadFileProgressListener<MultiFileProgress>? = null,
        requests: OpenAIUploadFilesBuilder.() -> Unit,
    ): List<UploadFileResult> = uploadOpenAIFiles(
        requests = openAIUploadFilesRequest(requests),
        maxConcurrency = maxConcurrency,
        onProgress = onProgress
    )

    /**
     * Uploads multiple files and emits progress/completion events as a [Flow].
     *
     * Each file upload is processed concurrently; events are emitted as they occur.
     *
     * @param requests The list of upload requests.
     * @param maxConcurrency Maximum number of concurrent uploads. Defaults to `5`.
     * @return A [Flow] of [UploadFileState] events (progress and completion).
     *
     * @sample io.kory.openai.samples.client.uploadMultiplyFilesWithDSLAsFlow
     */
    fun uploadOpenAIFilesAsFlow(
        requests: List<OpenAIUploadFileRequest>,
        maxConcurrency: Int = 5,
    ): Flow<UploadFileState> = channelFlow {
        val semaphore = Semaphore(maxConcurrency.coerceAtLeast(1))
        requests.forEach { request ->
            launch(Dispatchers.IO) {
                semaphore.withPermit {
                    val fileName = request.file.getName()
                    val result = runCatchingCancelable {
                        uploadOpenAIFile(request) { progress ->
                            trySend(UploadFileState.Progress(MultiFileProgress(fileName, progress.value)))
                        }
                    }.fold(
                        onSuccess = { UploadFileResult.Success(fileName, it) },
                        onFailure = { UploadFileResult.Failure(fileName, it) }
                    )

                    send(UploadFileState.Completed(result))
                }
            }
        }
    }

    /**
     * Uploads multiple files and emits progress/completion events as a [Flow] using the DSL.
     *
     * @param maxConcurrency Maximum number of concurrent uploads. Defaults to `5`.
     * @param requests DSL builder for configuring the upload requests.
     * @return A [Flow] of [UploadFileState] events.
     *
     * @see OpenAIUploadFilesBuilder
     * @sample io.kory.openai.samples.client.uploadMultiplyFilesWithDSLAsFlow
     */
    fun uploadOpenAIFilesAsFlow(
        maxConcurrency: Int = 5,
        requests: OpenAIUploadFilesBuilder.() -> Unit,
    ): Flow<UploadFileState> = uploadOpenAIFilesAsFlow(
        requests = openAIUploadFilesRequest(requests),
        maxConcurrency = maxConcurrency
    )

    /**
     * @sample io.kory.openai.samples.client.getFileFromOpenAI
     */
    suspend fun retrieveOpenAIFile(fileId: String): OpenAIFileObject = withContext(Dispatchers.IO) {
        client.get("files/$fileId").decodeFromJson()
    }

    /**
     * Deletes a file from the OpenAI Files API.
     *
     * @param fileId The ID of the file to delete.
     * @return An [OpenAIFileDeleteResponse] confirming the deletion.
     * @throws KoryHttpException if the request fails.
     *
     * @sample io.kory.openai.samples.client.deleteFileFromOpenAI
     */
    suspend fun deleteOpenAIFile(fileId: String) : OpenAIFileDeleteResponse {
        return client.delete("files/$fileId").decodeFromJson()
    }

    suspend fun deleteOpenAIFiles(
        filesIds: List<String>,
        maxConcurrency: Int = 5
    ): List<DeleteFileResult> {
        if (filesIds.isEmpty()) throw FileToDeleteNotSelectedException("Files to delete not selected", null)

        return runInSupervisorAsyncMap(filesIds, maxConcurrency) { fileId ->
            runCatchingCancelable {
                deleteOpenAIFile(fileId)
            }.fold(
                onSuccess = { DeleteFileResult.Success(it) },
                onFailure = { DeleteFileResult.Failure(it) }
            )
        }
    }

    /**
     * Retrieves the raw content of a file from the OpenAI Files API.
     *
     * **Warning:** Loading large files directly into memory can cause an **OutOfMemoryError**.
     * To stream large files safely, use [streamOpenAIFileContent] or for download content to file use [downloadOpenAIFileContentTo].
     *
     * @param fileId The ID of the file to retrieve.
     * @return The file content as a byte array.
     * @throws KoryHttpException if the request fails.
     * @throws OpenAIException if the OpenAI API returns an error.
     *
     * @sample io.kory.openai.samples.client.getFileContentFromOpenAI
     */
    suspend fun retrieveOpenAIFileContent(fileId: String) : ByteArray {
        val response = client.get("files/$fileId/content")
        return response.body
    }

    /**
     * Downloads a file from the OpenAI Files API and writes its content to a [KoryFile].
     *
     * @param fileId The ID of the file to download.
     * @param file The destination file to write the content into.
     * @param onProgress Optional listener for download progress (0.0–1.0).
     * @return The total number of bytes written.
     * @throws io.kory.core.exception.files.FileNotFoundException if the destination file does not exist.
     * @throws KoryHttpException if the request fails.
     * @throws OpenAIException if the OpenAI API returns an error.
     *
     * @sample io.kory.openai.samples.client.downloadFileContentFromOpenAIToFile
     */
    suspend fun downloadOpenAIFileContentTo(fileId: String, file: KoryFile, onProgress: UploadFileProgressListener<SingleFileProgress>? = null): Long {
        file.existsOrThrow()
        return file.getSink().use { sink ->
            client.download(
                path = "files/$fileId/content",
                sink = sink
            ) { bytesWritten, totalBytes ->
                if (totalBytes != null && totalBytes > 0) {
                    val progress = (bytesWritten.toDouble() / totalBytes).toFloat()
                    onProgress?.onProgress(SingleFileProgress(progress.coerceIn(0.0f, 1.0f)))
                }
            }
        }
    }

    /**
     * Streams the content of a file from the OpenAI Files API as a [Flow] of byte arrays.
     *
     * @param fileId The ID of the file.
     * @return A [Flow] emitting chunks of the file content.
     *
     * @sample io.kory.openai.samples.client.gettingFileContentAsFlow
     */
    fun streamOpenAIFileContent(fileId: String): Flow<ByteArray> = client.streamGetBytes("files/$fileId/content")

    /**
     * Retrieves file objects by their IDs with controlled concurrency.
     *
     * If [ids] is empty, returns all files. Failed retrievals are silently skipped.
     *
     * @param ids The list of file IDs to retrieve.
     * @param pageToken Pagination token (unused for OpenAI).
     * @param concurrency Maximum number of concurrent requests.
     * @return An [ApiFilesList] containing the retrieved files.
     *
     * @sample io.kory.core.samples.files.gettingAllFilesFromAPI
     * @sample io.kory.core.samples.files.gettingFilesByIds
     * @sample io.kory.core.samples.files.gettingSingleFileUsingFromFilesAPI
     */
    override suspend fun getFiles(
        ids: List<String>,
        pageToken: String?,
        concurrency: Int
    ): ApiFilesList {
        return if (ids.isEmpty()) {
            listOpenAIFiles().toApiFilesList()
        } else {
            val concurrentSemaphore = Semaphore(concurrency.coerceAtLeast(1))

            supervisorScope {
                val fileObjects = ids.map { id ->
                    async {
                        concurrentSemaphore.withPermit {
                            runCatchingCancelable { retrieveOpenAIFile(id) }.getOrNull()
                        }
                    }
                }.awaitAll().filterNotNull()

                ApiFilesList(fileObjects.map { it.toApiFile() }, null)
            }
        }
    }

    /**
     * Uploads a single file to the OpenAI Files API.
     *
     * @param request The upload request containing the file and its purpose.
     * @param onProgress Optional listener for upload progress (0.0–1.0).
     * @return An [ApiFile] representing the uploaded file.
     *
     * @see UploadFileRequest
     * @see ApiFile
     *
     * @sample io.kory.core.samples.files.uploadingSingleFileToAPIWithoutDSL
     */
    override suspend fun uploadFile(
        request: UploadFileRequest,
        onProgress: UploadFileProgressListener<SingleFileProgress>?,
    ): ApiFile = uploadOpenAIFile(
        request = request.toOpenAIUploadFileRequest(),
        onProgress = onProgress
    ).toApiFile()

    /**
     * Uploads a single file to the OpenAI Files API using the request DSL.
     *
     * @param onProgress Optional listener for upload progress (0.0–1.0).
     * @param block DSL builder for configuring the upload request.
     * @return An [ApiFile] representing the uploaded file.
     *
     * @see UploadFileRequestBuilder
     *
     * @sample io.kory.core.samples.files.uploadingSingleFileToAPIWithDSL
     */
    override suspend fun uploadFile(
        onProgress: UploadFileProgressListener<SingleFileProgress>?,
        block: UploadFileRequestBuilder.() -> Unit
    ): ApiFile = uploadFile(request = uploadFileRequest(block), onProgress = onProgress)

    /**
     * Uploads multiple files with controlled concurrency.
     *
     * @param requests The list of upload requests.
     * @param maxConcurrency Maximum number of concurrent uploads.
     * @param onProgress Optional listener for per-file upload progress.
     * @return A list of [UploadFileResult] objects.
     *
     * @sample io.kory.core.samples.files.uploadingFilesToAPIWithoutDSL
     */
    override suspend fun uploadFiles(
        requests: List<UploadFileRequest>,
        maxConcurrency: Int,
        onProgress: UploadFileProgressListener<MultiFileProgress>?
    ): List<UploadFileResult> = uploadOpenAIFiles(
        requests = requests.map { it.toOpenAIUploadFileRequest() },
        maxConcurrency = maxConcurrency,
        onProgress = onProgress
    ).map { result ->
        when (result) {
            is UploadFileResult.Success<*> -> {
                val fileObject = result.fileObject
                if (fileObject is OpenAIFileObject) {
                    UploadFileResult.Success(result.fileName, fileObject.toApiFile())
                } else result
            }
            is UploadFileResult.Failure -> result
        }
    }

    /**
     * Uploads multiple files using the request DSL.
     *
     * @param maxConcurrency Maximum number of concurrent uploads.
     * @param onProgress Optional listener for per-file upload progress.
     * @param block DSL builder for configuring the upload requests.
     * @return A list of [UploadFileResult] objects.
     *
     * @sample io.kory.core.samples.files.uploadingFilesToAPIWithDSL
     */
    override suspend fun uploadFiles(
        maxConcurrency: Int,
        onProgress: UploadFileProgressListener<MultiFileProgress>?,
        block: UploadFilesRequestBuilder.() -> Unit
    ): List<UploadFileResult> = uploadFiles(
        requests = uploadFilesRequest(block),
        maxConcurrency = maxConcurrency,
        onProgress = onProgress
    )

    /**
     * Deletes a single file by its ID.
     *
     * @param fileId The ID of the file to delete.
     * @return A [DeleteApiFileResult] confirming the deletion.
     *
     * @sample io.kory.core.samples.files.deleteFileFromAPI
     */
    override suspend fun deleteFile(fileId: String): DeleteApiFileResult = deleteOpenAIFile(fileId).toDeleteApiFileResult()

    /**
     * Deletes multiple files with controlled concurrency.
     *
     * @param filesIds The list of file IDs to delete.
     * @param maxConcurrency Maximum number of concurrent deletions.
     * @return A list of [DeleteFileResult] objects.
     *
     * @sample io.kory.core.samples.files.deleteFilesFromAPI
     */
    override suspend fun deleteFiles(
        filesIds: List<String>,
        maxConcurrency: Int
    ): List<DeleteFileResult> = deleteOpenAIFiles(filesIds, maxConcurrency).map { result ->
        when (result) {
            is DeleteFileResult.Success<*> -> {
                val res = result.result
                if (res is OpenAIFileDeleteResponse) {
                    DeleteFileResult.Success(res.toDeleteApiFileResult())
                } else result
            }
            is DeleteFileResult.Failure -> result
        }
    }

    /**
     * Retrieves the raw content of a file as a byte array.
     *
     * @param fileId The ID of the file.
     * @return The file content.
     *
     * @sample io.kory.core.samples.files.gettingFileContentAsByteArray
     */
    override suspend fun getFileContent(fileId: String): ByteArray = retrieveOpenAIFileContent(fileId)

    /**
     * Downloads a file's content and writes it to a [KoryFile].
     *
     * @param fileId The ID of the file to download.
     * @param file The destination file.
     * @param onProgress Optional listener for download progress (0.0–1.0).
     * @return The total number of bytes written.
     *
     * @sample io.kory.core.samples.files.downloadingFileContentToFile
     */
    override suspend fun downloadFileContentTo(
        fileId: String,
        file: KoryFile,
        onProgress: UploadFileProgressListener<SingleFileProgress>?
    ): Long = downloadOpenAIFileContentTo(fileId, file, onProgress)

    /**
     * Streams a file's content as a [Flow] of byte arrays.
     *
     * @param fileId The ID of the file.
     * @return A [Flow] emitting chunks of the file content.
     *
     * @sample io.kory.core.samples.files.gettingFileContentAsFlow
     */
    override fun streamFileContent(fileId: String): Flow<ByteArray> = streamOpenAIFileContent(fileId)
}