package io.kory.openai.responses.io.tool

import io.kory.openai.responses.dto.streaming.OpenAIResponseStreamEvent

/**
 * A normalized view of the tool call an [OpenAIResponseStreamEvent] belongs to.
 *
 * Populated from the event payload (arguments/input/code deltas) or, for
 * `response.output_item.added` / `response.output_item.done`, from the output item itself.
 *
 * @property type The tool call type, e.g. `"function_call"`, `"mcp_call"`, `"local_shell_call"`.
 * @property itemId The output item ID, when the event carries it.
 * @property outputIndex The index of the output item in the response's output array.
 * @property callId The tool call ID used to send the output back to the model, when known.
 * @property name The tool name, when known.
 * @property arguments The JSON arguments (delta or final value), when applicable.
 * @property input The freeform custom tool input (delta or final value), when applicable.
 * @property code The code interpreter code (delta or final value), when applicable.
 * @property command The shell command (delta or final value), when applicable.
 * @property status The tool call status, when known.
 */
data class OpenAIResponseStreamToolCall(
    val type: String,
    val itemId: String? = null,
    val outputIndex: Int? = null,
    val callId: String? = null,
    val name: String? = null,
    val arguments: String? = null,
    val input: String? = null,
    val code: String? = null,
    val command: String? = null,
    val status: String? = null,
)