package io.kory.openai.responses.dto.streaming

import io.kory.core.contract.streaming.AIChunk
import io.kory.openai.responses.dto.OpenAIResponsesResponse
import io.kory.openai.responses.extension.toStreamToolCall
import io.kory.openai.responses.io.items.OpenAIResponseOutputItem
import io.kory.openai.responses.io.streaming.OpenAIResponseShellCallOutput
import io.kory.openai.responses.io.streaming.OpenAIResponseShellCallOutputDelta
import io.kory.openai.responses.io.streaming.OpenAIResponseStreamLogprob
import io.kory.openai.responses.io.tool.OpenAIResponseStreamToolCall
import io.kory.openai.responses.message.content.OpenAIResponseOutputContent
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement

/**
 * Common contract for OpenAI stream events.
 *
 * Deliberately not `@Serializable`: [OpenAIResponseStreamEvent.type] mirrors the JSON
 * `type` discriminator and must not become a regular serialized property.
 */
interface OpenAIStreamEvent {
    /** The event type, e.g. `"response.output_text.delta"`. */
    val type: String
}

/**
 * A server-sent event emitted while streaming a Responses API call.
 *
 * Every event has a [type] and a monotonically growing [sequenceNumber].
 *
 * Instead of exhaustively matching every subtype with `when`, the common payloads
 * are exposed directly on the interface:
 * - [text] - the text carried by the event (answer delta, refusal, reasoning, audio transcript, ...).
 * - [reasoning] - the reasoning text, `null` for non-reasoning events.
 * - [toolCall] - a normalized view of a tool call event (function, MCP, code interpreter, shell, ...).
 * - [response] - the response snapshot for lifecycle events.
 * - [item] - the output item for item lifecycle events.
 * - [isTerminal] - `true` for `response.completed`, `response.failed` and `response.incomplete`.
 *
 *
 * @see io.kory.openai.client.OpenAIClient.chatResponsesStream
 */
@Serializable
sealed interface OpenAIResponseStreamEvent : OpenAIStreamEvent, AIChunk {
    /** The sequence number of this event in the stream. */
    val sequenceNumber: Int

    /**
     * The textual payload carried by this event, if any.
     *
     * For `response.output_text.delta`/`done` it is the generated answer text;
     * for refusal, audio transcript and reasoning events it is the corresponding text.
     */
    val text: String? get() = null

    /**
     * The output textual payload carried by this event, if any.
     *
     * Only for `response.output_text.delta` it is the generated answer text;
     */
    val outputText: String? get() = null

    /**
     * The reasoning payload carried by this event, if any.
     *
     * `null` for events that do not belong to a reasoning item.
     */
    val reasoning: String? get() = null

    /**
     * A normalized view of the tool call this event belongs to, if any.
     *
     * `null` for message, reasoning and lifecycle events.
     */
    val toolCall: OpenAIResponseStreamToolCall? get() = null

    /** The response snapshot for lifecycle events (`created`, `in_progress`, `completed`, ...). */
    val response: OpenAIResponsesResponse? get() = null

    /** The output item for `response.output_item.added` / `response.output_item.done`. */
    val item: OpenAIResponseOutputItem? get() = null

    /** Whether this event ends the stream (`completed`, `failed` or `incomplete`). */
    val isTerminal: Boolean get() = false

    /* ====================== LIFECYCLE ====================== */

    /**
     * Emitted when a response is created.
     *
     * @property response The response that was created.
     */
    @Serializable
    @SerialName("response.created")
    data class Created(
        override val response: OpenAIResponsesResponse,
        @SerialName("sequence_number") override val sequenceNumber: Int,
    ) : OpenAIResponseStreamEvent {
        override val type: String get() = "response.created"
    }

    /**
     * Emitted when a response is in progress.
     *
     * @property response The response that is in progress.
     */
    @Serializable
    @SerialName("response.in_progress")
    data class InProgress(
        override val response: OpenAIResponsesResponse,
        @SerialName("sequence_number") override val sequenceNumber: Int,
    ) : OpenAIResponseStreamEvent {
        override val type: String get() = "response.in_progress"
    }

    /**
     * Emitted when a response is completed.
     *
     * @property response The completed response.
     */
    @Serializable
    @SerialName("response.completed")
    data class Completed(
        override val response: OpenAIResponsesResponse,
        @SerialName("sequence_number") override val sequenceNumber: Int,
    ) : OpenAIResponseStreamEvent {
        override val type: String get() = "response.completed"
        override val isTerminal: Boolean get() = true
    }

    /**
     * Emitted when a response fails.
     *
     * @property response The failed response (see [OpenAIResponsesResponse.error]).
     */
    @Serializable
    @SerialName("response.failed")
    data class Failed(
        override val response: OpenAIResponsesResponse,
        @SerialName("sequence_number") override val sequenceNumber: Int,
    ) : OpenAIResponseStreamEvent {
        override val type: String get() = "response.failed"
        override val isTerminal: Boolean get() = true
    }

    /**
     * Emitted when a response is incomplete.
     *
     * @property response The incomplete response (see [OpenAIResponsesResponse.incompleteDetails]).
     */
    @Serializable
    @SerialName("response.incomplete")
    data class Incomplete(
        override val response: OpenAIResponsesResponse,
        @SerialName("sequence_number") override val sequenceNumber: Int,
    ) : OpenAIResponseStreamEvent {
        override val type: String get() = "response.incomplete"
        override val isTerminal: Boolean get() = true
    }

    /**
     * Emitted when a response is queued.
     *
     * @property response The queued response.
     */
    @Serializable
    @SerialName("response.queued")
    data class Queued(
        override val response: OpenAIResponsesResponse,
        @SerialName("sequence_number") override val sequenceNumber: Int,
    ) : OpenAIResponseStreamEvent {
        override val type: String get() = "response.queued"
    }

    /* ====================== OUTPUT ITEMS ====================== */

    /**
     * Emitted when a new output item is added.
     *
     * @property item The output item that was added.
     * @property outputIndex The index of the output item in the response's output array.
     */
    @Serializable
    @SerialName("response.output_item.added")
    data class OutputItemAdded(
        override val item: OpenAIResponseOutputItem,
        @SerialName("output_index") val outputIndex: Int,
        @SerialName("sequence_number") override val sequenceNumber: Int,
    ) : OpenAIResponseStreamEvent {
        override val type: String get() = "response.output_item.added"
        override val toolCall: OpenAIResponseStreamToolCall?
            get() = item.toStreamToolCall(outputIndex)
    }

    /**
     * Emitted when an output item is finalized.
     *
     * @property item The finalized output item.
     * @property outputIndex The index of the output item in the response's output array.
     */
    @Serializable
    @SerialName("response.output_item.done")
    data class OutputItemDone(
        override val item: OpenAIResponseOutputItem,
        @SerialName("output_index") val outputIndex: Int,
        @SerialName("sequence_number") override val sequenceNumber: Int,
    ) : OpenAIResponseStreamEvent {
        override val type: String get() = "response.output_item.done"
        override val toolCall: OpenAIResponseStreamToolCall?
            get() = item.toStreamToolCall(outputIndex)
    }

    /**
     * Emitted when a content part is added to an output item.
     *
     * @property contentIndex The index of the content part within the output item.
     * @property itemId The ID of the output item the part belongs to.
     * @property outputIndex The index of the output item in the response's output array.
     * @property part The content part that was added.
     */
    @Serializable
    @SerialName("response.content_part.added")
    data class ContentPartAdded(
        @SerialName("content_index") val contentIndex: Int,
        @SerialName("item_id") val itemId: String,
        @SerialName("output_index") val outputIndex: Int,
        val part: OpenAIResponseOutputContent,
        @SerialName("sequence_number") override val sequenceNumber: Int,
    ) : OpenAIResponseStreamEvent {
        override val type: String get() = "response.content_part.added"
        override val text: String? get() = (part as? OpenAIResponseOutputContent.ResponseOutputText)?.text
    }

    /**
     * Emitted when a content part is finalized.
     *
     * @property contentIndex The index of the content part within the output item.
     * @property itemId The ID of the output item the part belongs to.
     * @property outputIndex The index of the output item in the response's output array.
     * @property part The finalized content part.
     */
    @Serializable
    @SerialName("response.content_part.done")
    data class ContentPartDone(
        @SerialName("content_index") val contentIndex: Int,
        @SerialName("item_id") val itemId: String,
        @SerialName("output_index") val outputIndex: Int,
        val part: OpenAIResponseOutputContent,
        @SerialName("sequence_number") override val sequenceNumber: Int,
    ) : OpenAIResponseStreamEvent {
        override val type: String get() = "response.content_part.done"
        override val text: String? get() = (part as? OpenAIResponseOutputContent.ResponseOutputText)?.text
    }

    /* ====================== TEXT ====================== */

    /**
     * Emitted when there is an additional output text delta.
     *
     * @property contentIndex The index of the content part the delta was added to.
     * @property itemId The ID of the output item the delta was added to.
     * @property outputIndex The index of the output item in the response's output array.
     * @property delta The text delta that was added.
     * @property logprobs The log probabilities of the tokens in the delta.
     */
    @Serializable
    @SerialName("response.output_text.delta")
    data class OutputTextDelta(
        @SerialName("content_index") val contentIndex: Int,
        @SerialName("item_id") val itemId: String,
        @SerialName("output_index") val outputIndex: Int,
        val delta: String,
        val logprobs: List<OpenAIResponseStreamLogprob> = emptyList(),
        @SerialName("sequence_number") override val sequenceNumber: Int,
    ) : OpenAIResponseStreamEvent {
        override val type: String get() = "response.output_text.delta"
        override val text: String get() = delta
        override val outputText: String get() = delta
    }

    /**
     * Emitted when text content is finalized.
     *
     * @property contentIndex The index of the content part that was finalized.
     * @property itemId The ID of the output item that was finalized.
     * @property outputIndex The index of the output item in the response's output array.
     * @property text The finalized text content.
     * @property logprobs The log probabilities of the tokens in the text.
     */
    @Serializable
    @SerialName("response.output_text.done")
    data class OutputTextDone(
        @SerialName("content_index") val contentIndex: Int,
        @SerialName("item_id") val itemId: String,
        @SerialName("output_index") val outputIndex: Int,
        override val text: String,
        val logprobs: List<OpenAIResponseStreamLogprob> = emptyList(),
        @SerialName("sequence_number") override val sequenceNumber: Int,
    ) : OpenAIResponseStreamEvent {
        override val type: String get() = "response.output_text.done"
    }

    /**
     * Emitted when there is an additional refusal delta.
     *
     * @property contentIndex The index of the content part the delta was added to.
     * @property itemId The ID of the output item the delta was added to.
     * @property outputIndex The index of the output item in the response's output array.
     * @property delta The refusal delta that was added.
     */
    @Serializable
    @SerialName("response.refusal.delta")
    data class RefusalDelta(
        @SerialName("content_index") val contentIndex: Int,
        @SerialName("item_id") val itemId: String,
        @SerialName("output_index") val outputIndex: Int,
        val delta: String,
        @SerialName("sequence_number") override val sequenceNumber: Int,
    ) : OpenAIResponseStreamEvent {
        override val type: String get() = "response.refusal.delta"
        override val text: String get() = delta
    }

    /**
     * Emitted when a refusal is finalized.
     *
     * @property contentIndex The index of the content part that was finalized.
     * @property itemId The ID of the output item that was finalized.
     * @property outputIndex The index of the output item in the response's output array.
     * @property refusal The finalized refusal text.
     */
    @Serializable
    @SerialName("response.refusal.done")
    data class RefusalDone(
        @SerialName("content_index") val contentIndex: Int,
        @SerialName("item_id") val itemId: String,
        @SerialName("output_index") val outputIndex: Int,
        val refusal: String,
        @SerialName("sequence_number") override val sequenceNumber: Int,
    ) : OpenAIResponseStreamEvent {
        override val type: String get() = "response.refusal.done"
        override val text: String get() = refusal
    }

    /**
     * Emitted when an annotation is added to output text content.
     *
     * @property annotation The annotation object being added (file/URL citation), or `null`.
     * @property annotationIndex The index of the annotation within the content part.
     * @property contentIndex The index of the content part the annotation was added to.
     * @property itemId The ID of the output item the annotation was added to.
     * @property outputIndex The index of the output item in the response's output array.
     */
    @Serializable
    @SerialName("response.output_text.annotation.added")
    data class OutputTextAnnotationAdded(
        val annotation: JsonElement? = null,
        @SerialName("annotation_index") val annotationIndex: Int,
        @SerialName("content_index") val contentIndex: Int,
        @SerialName("item_id") val itemId: String,
        @SerialName("output_index") val outputIndex: Int,
        @SerialName("sequence_number") override val sequenceNumber: Int,
    ) : OpenAIResponseStreamEvent {
        override val type: String get() = "response.output_text.annotation.added"
    }

    /* ====================== REASONING ====================== */

    /**
     * Emitted when a new reasoning summary part is added.
     *
     * @property itemId The ID of the reasoning item this summary part belongs to.
     * @property outputIndex The index of the output item in the response's output array.
     * @property part The summary part that was added.
     * @property summaryIndex The index of the summary part within the reasoning summary.
     */
    @Serializable
    @SerialName("response.reasoning_summary_part.added")
    data class ReasoningSummaryPartAdded(
        @SerialName("item_id") val itemId: String,
        @SerialName("output_index") val outputIndex: Int,
        val part: OpenAIResponseOutputContent.SummaryText,
        @SerialName("summary_index") val summaryIndex: Int,
        @SerialName("sequence_number") override val sequenceNumber: Int,
    ) : OpenAIResponseStreamEvent {
        override val type: String get() = "response.reasoning_summary_part.added"
        override val text: String get() = part.text
        override val reasoning: String get() = part.text
    }

    /**
     * Emitted when a reasoning summary part is finalized.
     *
     * @property itemId The ID of the reasoning item this summary part belongs to.
     * @property outputIndex The index of the output item in the response's output array.
     * @property part The finalized summary part.
     * @property summaryIndex The index of the summary part within the reasoning summary.
     * @property status The status of the part (`"incomplete"`), or `null`.
     */
    @Serializable
    @SerialName("response.reasoning_summary_part.done")
    data class ReasoningSummaryPartDone(
        @SerialName("item_id") val itemId: String,
        @SerialName("output_index") val outputIndex: Int,
        val part: OpenAIResponseOutputContent.SummaryText,
        @SerialName("summary_index") val summaryIndex: Int,
        val status: String? = null,
        @SerialName("sequence_number") override val sequenceNumber: Int,
    ) : OpenAIResponseStreamEvent {
        override val type: String get() = "response.reasoning_summary_part.done"
        override val text: String get() = part.text
        override val reasoning: String get() = part.text
    }

    /**
     * Emitted when there is an additional reasoning summary text delta.
     *
     * @property itemId The ID of the reasoning item.
     * @property outputIndex The index of the output item in the response's output array.
     * @property summaryIndex The index of the summary part within the reasoning summary.
     * @property delta The summary text delta that was added.
     */
    @Serializable
    @SerialName("response.reasoning_summary_text.delta")
    data class ReasoningSummaryTextDelta(
        @SerialName("item_id") val itemId: String,
        @SerialName("output_index") val outputIndex: Int,
        @SerialName("summary_index") val summaryIndex: Int,
        val delta: String,
        @SerialName("sequence_number") override val sequenceNumber: Int,
    ) : OpenAIResponseStreamEvent {
        override val type: String get() = "response.reasoning_summary_text.delta"
        override val text: String get() = delta
        override val reasoning: String get() = delta
    }

    /**
     * Emitted when reasoning summary text is finalized.
     *
     * @property itemId The ID of the reasoning item.
     * @property outputIndex The index of the output item in the response's output array.
     * @property summaryIndex The index of the summary part within the reasoning summary.
     * @property text The finalized summary text.
     */
    @Serializable
    @SerialName("response.reasoning_summary_text.done")
    data class ReasoningSummaryTextDone(
        @SerialName("item_id") val itemId: String,
        @SerialName("output_index") val outputIndex: Int,
        @SerialName("summary_index") val summaryIndex: Int,
        override val text: String,
        @SerialName("sequence_number") override val sequenceNumber: Int,
    ) : OpenAIResponseStreamEvent {
        override val type: String get() = "response.reasoning_summary_text.done"
        override val reasoning: String get() = text
    }

    /**
     * Emitted when there is an additional reasoning text delta.
     *
     * @property contentIndex The index of the reasoning content part.
     * @property itemId The ID of the reasoning item.
     * @property outputIndex The index of the output item in the response's output array.
     * @property delta The reasoning text delta that was added.
     */
    @Serializable
    @SerialName("response.reasoning_text.delta")
    data class ReasoningTextDelta(
        @SerialName("content_index") val contentIndex: Int,
        @SerialName("item_id") val itemId: String,
        @SerialName("output_index") val outputIndex: Int,
        val delta: String,
        @SerialName("sequence_number") override val sequenceNumber: Int,
    ) : OpenAIResponseStreamEvent {
        override val type: String get() = "response.reasoning_text.delta"
        override val text: String get() = delta
        override val reasoning: String get() = delta
    }

    /**
     * Emitted when reasoning text is finalized.
     *
     * @property contentIndex The index of the reasoning content part.
     * @property itemId The ID of the reasoning item.
     * @property outputIndex The index of the output item in the response's output array.
     * @property text The finalized reasoning text.
     */
    @Serializable
    @SerialName("response.reasoning_text.done")
    data class ReasoningTextDone(
        @SerialName("content_index") val contentIndex: Int,
        @SerialName("item_id") val itemId: String,
        @SerialName("output_index") val outputIndex: Int,
        override val text: String,
        @SerialName("sequence_number") override val sequenceNumber: Int,
    ) : OpenAIResponseStreamEvent {
        override val type: String get() = "response.reasoning_text.done"
        override val reasoning: String get() = text
    }

    /* ====================== FUNCTION CALLS ====================== */

    /**
     * Emitted when there is an additional function call arguments delta.
     *
     * @property itemId The ID of the function call item.
     * @property outputIndex The index of the output item in the response's output array.
     * @property delta The arguments delta that was added.
     */
    @Serializable
    @SerialName("response.function_call_arguments.delta")
    data class FunctionCallArgumentsDelta(
        @SerialName("item_id") val itemId: String,
        @SerialName("output_index") val outputIndex: Int,
        val delta: String,
        @SerialName("sequence_number") override val sequenceNumber: Int,
    ) : OpenAIResponseStreamEvent {
        override val type: String get() = "response.function_call_arguments.delta"
        override val toolCall: OpenAIResponseStreamToolCall
            get() = OpenAIResponseStreamToolCall(
                type = "function_call",
                itemId = itemId,
                outputIndex = outputIndex,
                arguments = delta,
            )
    }

    /**
     * Emitted when function call arguments are finalized.
     *
     * @property itemId The ID of the function call item.
     * @property outputIndex The index of the output item in the response's output array.
     * @property arguments The finalized JSON arguments.
     */
    @Serializable
    @SerialName("response.function_call_arguments.done")
    data class FunctionCallArgumentsDone(
        @SerialName("item_id") val itemId: String,
        @SerialName("output_index") val outputIndex: Int,
        val arguments: String,
        @SerialName("sequence_number") override val sequenceNumber: Int,
    ) : OpenAIResponseStreamEvent {
        override val type: String get() = "response.function_call_arguments.done"
        override val toolCall: OpenAIResponseStreamToolCall
            get() = OpenAIResponseStreamToolCall(
                type = "function_call",
                itemId = itemId,
                outputIndex = outputIndex,
                arguments = arguments,
            )
    }

    /**
     * Emitted when there is an additional custom tool call input delta.
     *
     * @property itemId The ID of the custom tool call item.
     * @property outputIndex The index of the output item in the response's output array.
     * @property delta The freeform input delta that was added.
     */
    @Serializable
    @SerialName("response.custom_tool_call_input.delta")
    data class CustomToolCallInputDelta(
        @SerialName("item_id") val itemId: String,
        @SerialName("output_index") val outputIndex: Int,
        val delta: String,
        @SerialName("sequence_number") override val sequenceNumber: Int,
    ) : OpenAIResponseStreamEvent {
        override val type: String get() = "response.custom_tool_call_input.delta"
        override val toolCall: OpenAIResponseStreamToolCall
            get() = OpenAIResponseStreamToolCall(
                type = "custom_tool_call",
                itemId = itemId,
                outputIndex = outputIndex,
                input = delta,
            )
    }

    /**
     * Emitted when custom tool call input is finalized.
     *
     * @property itemId The ID of the custom tool call item.
     * @property outputIndex The index of the output item in the response's output array.
     * @property input The finalized freeform input.
     */
    @Serializable
    @SerialName("response.custom_tool_call_input.done")
    data class CustomToolCallInputDone(
        @SerialName("item_id") val itemId: String,
        @SerialName("output_index") val outputIndex: Int,
        val input: String,
        @SerialName("sequence_number") override val sequenceNumber: Int,
    ) : OpenAIResponseStreamEvent {
        override val type: String get() = "response.custom_tool_call_input.done"
        override val toolCall: OpenAIResponseStreamToolCall
            get() = OpenAIResponseStreamToolCall(
                type = "custom_tool_call",
                itemId = itemId,
                outputIndex = outputIndex,
                input = input,
            )
    }

    /* ====================== FILE SEARCH ====================== */

    /**
     * Emitted when a file search call is in progress.
     *
     * @property itemId The ID of the file search call item.
     * @property outputIndex The index of the output item in the response's output array.
     */
    @Serializable
    @SerialName("response.file_search_call.in_progress")
    data class FileSearchCallInProgress(
        @SerialName("item_id") val itemId: String,
        @SerialName("output_index") val outputIndex: Int,
        @SerialName("sequence_number") override val sequenceNumber: Int,
    ) : OpenAIResponseStreamEvent {
        override val type: String get() = "response.file_search_call.in_progress"
        override val toolCall: OpenAIResponseStreamToolCall
            get() = OpenAIResponseStreamToolCall("file_search_call", itemId = itemId, outputIndex = outputIndex)
    }

    /**
     * Emitted when a file search call is searching.
     *
     * @property itemId The ID of the file search call item.
     * @property outputIndex The index of the output item in the response's output array.
     */
    @Serializable
    @SerialName("response.file_search_call.searching")
    data class FileSearchCallSearching(
        @SerialName("item_id") val itemId: String,
        @SerialName("output_index") val outputIndex: Int,
        @SerialName("sequence_number") override val sequenceNumber: Int,
    ) : OpenAIResponseStreamEvent {
        override val type: String get() = "response.file_search_call.searching"
        override val toolCall: OpenAIResponseStreamToolCall
            get() = OpenAIResponseStreamToolCall("file_search_call", itemId = itemId, outputIndex = outputIndex)
    }

    /**
     * Emitted when a file search call is completed.
     *
     * @property itemId The ID of the file search call item.
     * @property outputIndex The index of the output item in the response's output array.
     */
    @Serializable
    @SerialName("response.file_search_call.completed")
    data class FileSearchCallCompleted(
        @SerialName("item_id") val itemId: String,
        @SerialName("output_index") val outputIndex: Int,
        @SerialName("sequence_number") override val sequenceNumber: Int,
    ) : OpenAIResponseStreamEvent {
        override val type: String get() = "response.file_search_call.completed"
        override val toolCall: OpenAIResponseStreamToolCall
            get() = OpenAIResponseStreamToolCall("file_search_call", itemId = itemId, outputIndex = outputIndex)
    }

    /* ====================== WEB SEARCH ====================== */

    /**
     * Emitted when a web search call is in progress.
     *
     * @property itemId The ID of the web search call item.
     * @property outputIndex The index of the output item in the response's output array.
     */
    @Serializable
    @SerialName("response.web_search_call.in_progress")
    data class WebSearchCallInProgress(
        @SerialName("item_id") val itemId: String,
        @SerialName("output_index") val outputIndex: Int,
        @SerialName("sequence_number") override val sequenceNumber: Int,
    ) : OpenAIResponseStreamEvent {
        override val type: String get() = "response.web_search_call.in_progress"
        override val toolCall: OpenAIResponseStreamToolCall
            get() = OpenAIResponseStreamToolCall("web_search_call", itemId = itemId, outputIndex = outputIndex)
    }

    /**
     * Emitted when a web search call is searching.
     *
     * @property itemId The ID of the web search call item.
     * @property outputIndex The index of the output item in the response's output array.
     */
    @Serializable
    @SerialName("response.web_search_call.searching")
    data class WebSearchCallSearching(
        @SerialName("item_id") val itemId: String,
        @SerialName("output_index") val outputIndex: Int,
        @SerialName("sequence_number") override val sequenceNumber: Int,
    ) : OpenAIResponseStreamEvent {
        override val type: String get() = "response.web_search_call.searching"
        override val toolCall: OpenAIResponseStreamToolCall
            get() = OpenAIResponseStreamToolCall("web_search_call", itemId = itemId, outputIndex = outputIndex)
    }

    /**
     * Emitted when a web search call is completed.
     *
     * @property itemId The ID of the web search call item.
     * @property outputIndex The index of the output item in the response's output array.
     */
    @Serializable
    @SerialName("response.web_search_call.completed")
    data class WebSearchCallCompleted(
        @SerialName("item_id") val itemId: String,
        @SerialName("output_index") val outputIndex: Int,
        @SerialName("sequence_number") override val sequenceNumber: Int,
    ) : OpenAIResponseStreamEvent {
        override val type: String get() = "response.web_search_call.completed"
        override val toolCall: OpenAIResponseStreamToolCall
            get() = OpenAIResponseStreamToolCall("web_search_call", itemId = itemId, outputIndex = outputIndex)
    }

    /* ====================== IMAGE GENERATION ====================== */

    /**
     * Emitted when an image generation call is in progress.
     *
     * @property itemId The ID of the image generation item.
     * @property outputIndex The index of the output item in the response's output array.
     */
    @Serializable
    @SerialName("response.image_generation_call.in_progress")
    data class ImageGenCallInProgress(
        @SerialName("item_id") val itemId: String,
        @SerialName("output_index") val outputIndex: Int,
        @SerialName("sequence_number") override val sequenceNumber: Int,
    ) : OpenAIResponseStreamEvent {
        override val type: String get() = "response.image_generation_call.in_progress"
        override val toolCall: OpenAIResponseStreamToolCall
            get() = OpenAIResponseStreamToolCall("image_generation_call", itemId = itemId, outputIndex = outputIndex)
    }

    /**
     * Emitted while an image is being generated.
     *
     * @property itemId The ID of the image generation item.
     * @property outputIndex The index of the output item in the response's output array.
     */
    @Serializable
    @SerialName("response.image_generation_call.generating")
    data class ImageGenCallGenerating(
        @SerialName("item_id") val itemId: String,
        @SerialName("output_index") val outputIndex: Int,
        @SerialName("sequence_number") override val sequenceNumber: Int,
    ) : OpenAIResponseStreamEvent {
        override val type: String get() = "response.image_generation_call.generating"
        override val toolCall: OpenAIResponseStreamToolCall
            get() = OpenAIResponseStreamToolCall("image_generation_call", itemId = itemId, outputIndex = outputIndex)
    }

    /**
     * Emitted when an image generation call is completed.
     *
     * @property itemId The ID of the image generation item.
     * @property outputIndex The index of the output item in the response's output array.
     */
    @Serializable
    @SerialName("response.image_generation_call.completed")
    data class ImageGenCallCompleted(
        @SerialName("item_id") val itemId: String,
        @SerialName("output_index") val outputIndex: Int,
        @SerialName("sequence_number") override val sequenceNumber: Int,
    ) : OpenAIResponseStreamEvent {
        override val type: String get() = "response.image_generation_call.completed"
        override val toolCall: OpenAIResponseStreamToolCall
            get() = OpenAIResponseStreamToolCall("image_generation_call", itemId = itemId, outputIndex = outputIndex)
    }

    /**
     * Emitted when a partial image is available during image generation streaming.
     *
     * @property itemId The ID of the image generation item.
     * @property outputIndex The index of the output item in the response's output array.
     * @property partialImageB64 Base64-encoded partial image data.
     * @property partialImageIndex 0-based index of the partial image.
     * @property background The background setting that was used, when reported.
     * @property outputFormat The output format that was used, when reported.
     * @property quality The image quality that was used, when reported.
     * @property size The image size that was used, when reported.
     */
    @Serializable
    @SerialName("response.image_generation_call.partial_image")
    data class ImageGenCallPartialImage(
        @SerialName("item_id") val itemId: String,
        @SerialName("output_index") val outputIndex: Int,
        @SerialName("partial_image_b64") val partialImageB64: String,
        @SerialName("partial_image_index") val partialImageIndex: Int,
        val background: String? = null,
        @SerialName("output_format") val outputFormat: String? = null,
        val quality: String? = null,
        val size: String? = null,
        @SerialName("sequence_number") override val sequenceNumber: Int,
    ) : OpenAIResponseStreamEvent {
        override val type: String get() = "response.image_generation_call.partial_image"
        override val toolCall: OpenAIResponseStreamToolCall
            get() = OpenAIResponseStreamToolCall("image_generation_call", itemId = itemId, outputIndex = outputIndex)
    }

    /* ====================== MCP ====================== */

    /**
     * Emitted when there is an additional MCP call arguments delta.
     *
     * @property itemId The ID of the MCP call item.
     * @property outputIndex The index of the output item in the response's output array.
     * @property delta The arguments delta that was added.
     */
    @Serializable
    @SerialName("response.mcp_call_arguments.delta")
    data class McpCallArgumentsDelta(
        @SerialName("item_id") val itemId: String,
        @SerialName("output_index") val outputIndex: Int,
        val delta: String,
        @SerialName("sequence_number") override val sequenceNumber: Int,
    ) : OpenAIResponseStreamEvent {
        override val type: String get() = "response.mcp_call_arguments.delta"
        override val toolCall: OpenAIResponseStreamToolCall
            get() = OpenAIResponseStreamToolCall(
                type = "mcp_call",
                itemId = itemId,
                outputIndex = outputIndex,
                arguments = delta,
            )
    }

    /**
     * Emitted when MCP call arguments are finalized.
     *
     * @property itemId The ID of the MCP call item.
     * @property outputIndex The index of the output item in the response's output array.
     * @property arguments The finalized JSON arguments.
     */
    @Serializable
    @SerialName("response.mcp_call_arguments.done")
    data class McpCallArgumentsDone(
        @SerialName("item_id") val itemId: String,
        @SerialName("output_index") val outputIndex: Int,
        val arguments: String,
        @SerialName("sequence_number") override val sequenceNumber: Int,
    ) : OpenAIResponseStreamEvent {
        override val type: String get() = "response.mcp_call_arguments.done"
        override val toolCall: OpenAIResponseStreamToolCall
            get() = OpenAIResponseStreamToolCall(
                type = "mcp_call",
                itemId = itemId,
                outputIndex = outputIndex,
                arguments = arguments,
            )
    }

    /**
     * Emitted when an MCP call is in progress.
     *
     * @property itemId The ID of the MCP call item.
     * @property outputIndex The index of the output item in the response's output array.
     */
    @Serializable
    @SerialName("response.mcp_call.in_progress")
    data class McpCallInProgress(
        @SerialName("item_id") val itemId: String,
        @SerialName("output_index") val outputIndex: Int,
        @SerialName("sequence_number") override val sequenceNumber: Int,
    ) : OpenAIResponseStreamEvent {
        override val type: String get() = "response.mcp_call.in_progress"
        override val toolCall: OpenAIResponseStreamToolCall
            get() = OpenAIResponseStreamToolCall("mcp_call", itemId = itemId, outputIndex = outputIndex)
    }

    /**
     * Emitted when an MCP call is completed.
     *
     * @property itemId The ID of the MCP call item.
     * @property outputIndex The index of the output item in the response's output array.
     */
    @Serializable
    @SerialName("response.mcp_call.completed")
    data class McpCallCompleted(
        @SerialName("item_id") val itemId: String,
        @SerialName("output_index") val outputIndex: Int,
        @SerialName("sequence_number") override val sequenceNumber: Int,
    ) : OpenAIResponseStreamEvent {
        override val type: String get() = "response.mcp_call.completed"
        override val toolCall: OpenAIResponseStreamToolCall
            get() = OpenAIResponseStreamToolCall("mcp_call", itemId = itemId, outputIndex = outputIndex)
    }

    /**
     * Emitted when an MCP call fails.
     *
     * @property itemId The ID of the MCP call item.
     * @property outputIndex The index of the output item in the response's output array.
     */
    @Serializable
    @SerialName("response.mcp_call.failed")
    data class McpCallFailed(
        @SerialName("item_id") val itemId: String,
        @SerialName("output_index") val outputIndex: Int,
        @SerialName("sequence_number") override val sequenceNumber: Int,
    ) : OpenAIResponseStreamEvent {
        override val type: String get() = "response.mcp_call.failed"
        override val toolCall: OpenAIResponseStreamToolCall
            get() = OpenAIResponseStreamToolCall("mcp_call", itemId = itemId, outputIndex = outputIndex)
    }

    /**
     * Emitted when an MCP list tools call is in progress.
     *
     * @property itemId The ID of the MCP list tools item.
     * @property outputIndex The index of the output item in the response's output array.
     */
    @Serializable
    @SerialName("response.mcp_list_tools.in_progress")
    data class McpListToolsInProgress(
        @SerialName("item_id") val itemId: String,
        @SerialName("output_index") val outputIndex: Int,
        @SerialName("sequence_number") override val sequenceNumber: Int,
    ) : OpenAIResponseStreamEvent {
        override val type: String get() = "response.mcp_list_tools.in_progress"
        override val toolCall: OpenAIResponseStreamToolCall
            get() = OpenAIResponseStreamToolCall("mcp_list_tools", itemId = itemId, outputIndex = outputIndex)
    }

    /**
     * Emitted when an MCP list tools call is completed.
     *
     * @property itemId The ID of the MCP list tools item.
     * @property outputIndex The index of the output item in the response's output array.
     */
    @Serializable
    @SerialName("response.mcp_list_tools.completed")
    data class McpListToolsCompleted(
        @SerialName("item_id") val itemId: String,
        @SerialName("output_index") val outputIndex: Int,
        @SerialName("sequence_number") override val sequenceNumber: Int,
    ) : OpenAIResponseStreamEvent {
        override val type: String get() = "response.mcp_list_tools.completed"
        override val toolCall: OpenAIResponseStreamToolCall
            get() = OpenAIResponseStreamToolCall("mcp_list_tools", itemId = itemId, outputIndex = outputIndex)
    }

    /**
     * Emitted when an MCP list tools call fails.
     *
     * @property itemId The ID of the MCP list tools item.
     * @property outputIndex The index of the output item in the response's output array.
     */
    @Serializable
    @SerialName("response.mcp_list_tools.failed")
    data class McpListToolsFailed(
        @SerialName("item_id") val itemId: String,
        @SerialName("output_index") val outputIndex: Int,
        @SerialName("sequence_number") override val sequenceNumber: Int,
    ) : OpenAIResponseStreamEvent {
        override val type: String get() = "response.mcp_list_tools.failed"
        override val toolCall: OpenAIResponseStreamToolCall
            get() = OpenAIResponseStreamToolCall("mcp_list_tools", itemId = itemId, outputIndex = outputIndex)
    }

    /* ====================== CODE INTERPRETER ====================== */

    /**
     * Emitted when a code interpreter call is in progress.
     *
     * @property itemId The ID of the code interpreter item.
     * @property outputIndex The index of the output item in the response's output array.
     */
    @Serializable
    @SerialName("response.code_interpreter_call.in_progress")
    data class CodeInterpreterCallInProgress(
        @SerialName("item_id") val itemId: String,
        @SerialName("output_index") val outputIndex: Int,
        @SerialName("sequence_number") override val sequenceNumber: Int,
    ) : OpenAIResponseStreamEvent {
        override val type: String get() = "response.code_interpreter_call.in_progress"
        override val toolCall: OpenAIResponseStreamToolCall
            get() = OpenAIResponseStreamToolCall("code_interpreter_call", itemId = itemId, outputIndex = outputIndex)
    }

    /**
     * Emitted when the code interpreter is interpreting code.
     *
     * @property itemId The ID of the code interpreter item.
     * @property outputIndex The index of the output item in the response's output array.
     */
    @Serializable
    @SerialName("response.code_interpreter_call.interpreting")
    data class CodeInterpreterCallInterpreting(
        @SerialName("item_id") val itemId: String,
        @SerialName("output_index") val outputIndex: Int,
        @SerialName("sequence_number") override val sequenceNumber: Int,
    ) : OpenAIResponseStreamEvent {
        override val type: String get() = "response.code_interpreter_call.interpreting"
        override val toolCall: OpenAIResponseStreamToolCall
            get() = OpenAIResponseStreamToolCall("code_interpreter_call", itemId = itemId, outputIndex = outputIndex)
    }

    /**
     * Emitted when a code interpreter call is completed.
     *
     * @property itemId The ID of the code interpreter item.
     * @property outputIndex The index of the output item in the response's output array.
     */
    @Serializable
    @SerialName("response.code_interpreter_call.completed")
    data class CodeInterpreterCallCompleted(
        @SerialName("item_id") val itemId: String,
        @SerialName("output_index") val outputIndex: Int,
        @SerialName("sequence_number") override val sequenceNumber: Int,
    ) : OpenAIResponseStreamEvent {
        override val type: String get() = "response.code_interpreter_call.completed"
        override val toolCall: OpenAIResponseStreamToolCall
            get() = OpenAIResponseStreamToolCall("code_interpreter_call", itemId = itemId, outputIndex = outputIndex)
    }

    /**
     * Emitted when there is an additional code interpreter code delta.
     *
     * @property itemId The ID of the code interpreter item.
     * @property outputIndex The index of the output item in the response's output array.
     * @property delta The code delta that was added.
     */
    @Serializable
    @SerialName("response.code_interpreter_call_code.delta")
    data class CodeInterpreterCallCodeDelta(
        @SerialName("item_id") val itemId: String,
        @SerialName("output_index") val outputIndex: Int,
        val delta: String,
        @SerialName("sequence_number") override val sequenceNumber: Int,
    ) : OpenAIResponseStreamEvent {
        override val type: String get() = "response.code_interpreter_call_code.delta"
        override val toolCall: OpenAIResponseStreamToolCall
            get() = OpenAIResponseStreamToolCall(
                type = "code_interpreter_call",
                itemId = itemId,
                outputIndex = outputIndex,
                code = delta,
            )
    }

    /**
     * Emitted when code interpreter code is finalized.
     *
     * @property itemId The ID of the code interpreter item.
     * @property outputIndex The index of the output item in the response's output array.
     * @property code The finalized code.
     */
    @Serializable
    @SerialName("response.code_interpreter_call_code.done")
    data class CodeInterpreterCallCodeDone(
        @SerialName("item_id") val itemId: String,
        @SerialName("output_index") val outputIndex: Int,
        val code: String,
        @SerialName("sequence_number") override val sequenceNumber: Int,
    ) : OpenAIResponseStreamEvent {
        override val type: String get() = "response.code_interpreter_call_code.done"
        override val toolCall: OpenAIResponseStreamToolCall
            get() = OpenAIResponseStreamToolCall(
                type = "code_interpreter_call",
                itemId = itemId,
                outputIndex = outputIndex,
                code = code,
            )
    }

    /* ====================== SHELL ====================== */

    /**
     * Emitted when a shell call command is added.
     *
     * @property command The command that was added.
     * @property commandIndex The index of the command within the shell call.
     * @property outputIndex The index of the output item in the response's output array.
     */
    @Serializable
    @SerialName("response.shell_call_command.added")
    data class ShellCallCommandAdded(
        val command: String,
        @SerialName("command_index") val commandIndex: Int,
        @SerialName("output_index") val outputIndex: Int,
        @SerialName("sequence_number") override val sequenceNumber: Int,
    ) : OpenAIResponseStreamEvent {
        override val type: String get() = "response.shell_call_command.added"
        override val toolCall: OpenAIResponseStreamToolCall
            get() = OpenAIResponseStreamToolCall(
                type = "local_shell_call",
                outputIndex = outputIndex,
                command = command,
            )
    }

    /**
     * Emitted when there is an additional shell call command delta.
     *
     * @property commandIndex The index of the command within the shell call.
     * @property outputIndex The index of the output item in the response's output array.
     * @property delta The command delta that was added.
     * @property obfuscation Obfuscation marker for the delta, when reported.
     */
    @Serializable
    @SerialName("response.shell_call_command.delta")
    data class ShellCallCommandDelta(
        @SerialName("command_index") val commandIndex: Int,
        @SerialName("output_index") val outputIndex: Int,
        val delta: String,
        val obfuscation: String? = null,
        @SerialName("sequence_number") override val sequenceNumber: Int,
    ) : OpenAIResponseStreamEvent {
        override val type: String get() = "response.shell_call_command.delta"
        override val toolCall: OpenAIResponseStreamToolCall
            get() = OpenAIResponseStreamToolCall(
                type = "local_shell_call",
                outputIndex = outputIndex,
                command = delta,
            )
    }

    /**
     * Emitted when a shell call command is finalized.
     *
     * @property command The finalized command.
     * @property commandIndex The index of the command within the shell call.
     * @property outputIndex The index of the output item in the response's output array.
     */
    @Serializable
    @SerialName("response.shell_call_command.done")
    data class ShellCallCommandDone(
        val command: String,
        @SerialName("command_index") val commandIndex: Int,
        @SerialName("output_index") val outputIndex: Int,
        @SerialName("sequence_number") override val sequenceNumber: Int,
    ) : OpenAIResponseStreamEvent {
        override val type: String get() = "response.shell_call_command.done"
        override val toolCall: OpenAIResponseStreamToolCall
            get() = OpenAIResponseStreamToolCall(
                type = "local_shell_call",
                outputIndex = outputIndex,
                command = command,
            )
    }

    /**
     * Emitted when shell call output content is incrementally added.
     *
     * @property commandIndex The index of the shell command that produced output.
     * @property itemId The ID of the output item that was updated.
     * @property outputIndex The index of the output item that was updated.
     * @property delta The stdout/stderr delta that was emitted.
     */
    @Serializable
    @SerialName("response.shell_call_output_content.delta")
    data class ShellCallOutputContentDelta(
        @SerialName("command_index") val commandIndex: Int,
        @SerialName("item_id") val itemId: String,
        @SerialName("output_index") val outputIndex: Int,
        val delta: OpenAIResponseShellCallOutputDelta,
        @SerialName("sequence_number") override val sequenceNumber: Int,
    ) : OpenAIResponseStreamEvent {
        override val type: String get() = "response.shell_call_output_content.delta"
        override val toolCall: OpenAIResponseStreamToolCall
            get() = OpenAIResponseStreamToolCall("local_shell_call", itemId = itemId, outputIndex = outputIndex)
    }

    /**
     * Emitted when shell call output content is completed.
     *
     * @property commandIndex The index of the shell command that produced output.
     * @property itemId The ID of the output item that was updated.
     * @property outputIndex The index of the output item that was updated.
     * @property output The output contents emitted for the shell command.
     */
    @Serializable
    @SerialName("response.shell_call_output_content.done")
    data class ShellCallOutputContentDone(
        @SerialName("command_index") val commandIndex: Int,
        @SerialName("item_id") val itemId: String,
        @SerialName("output_index") val outputIndex: Int,
        val output: List<OpenAIResponseShellCallOutput>,
        @SerialName("sequence_number") override val sequenceNumber: Int,
    ) : OpenAIResponseStreamEvent {
        override val type: String get() = "response.shell_call_output_content.done"
        override val toolCall: OpenAIResponseStreamToolCall
            get() = OpenAIResponseStreamToolCall("local_shell_call", itemId = itemId, outputIndex = outputIndex)
    }

    /* ====================== AUDIO ====================== */

    /**
     * Emitted when there is a partial audio response.
     *
     * @property delta A chunk of Base64 encoded response audio bytes.
     */
    @Serializable
    @SerialName("response.audio.delta")
    data class AudioDelta(
        val delta: String,
        @SerialName("sequence_number") override val sequenceNumber: Int,
    ) : OpenAIResponseStreamEvent {
        override val type: String get() = "response.audio.delta"
        override val text: String get() = delta
    }

    /**
     * Emitted when the audio response is complete.
     */
    @Serializable
    @SerialName("response.audio.done")
    data class AudioDone(
        @SerialName("sequence_number") override val sequenceNumber: Int,
    ) : OpenAIResponseStreamEvent {
        override val type: String get() = "response.audio.done"
    }

    /**
     * Emitted when there is a partial audio transcript.
     *
     * @property delta The transcript delta that was added.
     */
    @Serializable
    @SerialName("response.audio.transcript.delta")
    data class AudioTranscriptDelta(
        val delta: String,
        @SerialName("sequence_number") override val sequenceNumber: Int,
    ) : OpenAIResponseStreamEvent {
        override val type: String get() = "response.audio.transcript.delta"
        override val text: String get() = delta
    }

    /**
     * Emitted when the audio transcript is complete.
     */
    @Serializable
    @SerialName("response.audio.transcript.done")
    data class AudioTranscriptDone(
        @SerialName("sequence_number") override val sequenceNumber: Int,
    ) : OpenAIResponseStreamEvent {
        override val type: String get() = "response.audio.transcript.done"
    }

    /* ====================== COMPACTION ====================== */

    /**
     * Emitted while a compaction item is being generated. Carries no content;
     * the item lifecycle is reported by `response.output_item.*` events.
     *
     * @property itemId The ID of the compaction item.
     * @property outputIndex The index of the output item in the response's output array.
     */
    @Serializable
    @SerialName("response.compaction.compacting")
    data class CompactionCompacting(
        @SerialName("item_id") val itemId: String,
        @SerialName("output_index") val outputIndex: Int,
        @SerialName("sequence_number") override val sequenceNumber: Int,
    ) : OpenAIResponseStreamEvent {
        override val type: String get() = "response.compaction.compacting"
    }

    /* ====================== ERROR ====================== */

    /**
     * Emitted when an error occurs while streaming.
     *
     * @property code The error code, or `null`.
     * @property message The human-readable error message.
     * @property param The request parameter associated with the error, or `null`.
     */
    @Serializable
    @SerialName("error")
    data class Error(
        val code: String? = null,
        val message: String,
        val param: String? = null,
        @SerialName("sequence_number") override val sequenceNumber: Int,
    ) : OpenAIResponseStreamEvent {
        override val type: String get() = "error"
        override val isTerminal: Boolean get() = true
    }
}
