package io.kory.openai.responses.extension

import io.kory.openai.responses.io.items.OpenAIResponseMcpListTools
import io.kory.openai.responses.io.items.OpenAIResponseOutputItem
import io.kory.openai.responses.io.items.OpenAIResponsesCodeInterpreterCall
import io.kory.openai.responses.io.items.OpenAIResponsesComputerCall
import io.kory.openai.responses.io.items.OpenAIResponsesCustomToolCall
import io.kory.openai.responses.io.items.OpenAIResponsesFileSearchCall
import io.kory.openai.responses.io.items.OpenAIResponsesFunctionCall
import io.kory.openai.responses.io.items.OpenAIResponsesImageGenerationCall
import io.kory.openai.responses.io.items.OpenAIResponsesLocalShellCall
import io.kory.openai.responses.io.items.OpenAIResponsesMcpApprovalRequest
import io.kory.openai.responses.io.items.OpenAIResponsesMcpCall
import io.kory.openai.responses.io.items.OpenAIResponsesWebSearchCall
import io.kory.openai.responses.io.tool.OpenAIResponseStreamToolCall

/**
 * Builds a normalized [OpenAIResponseStreamToolCall] from an output item, or `null`
 * when the item is not a tool call (messages, reasoning, outputs).
 */
internal fun OpenAIResponseOutputItem.toStreamToolCall(outputIndex: Int): OpenAIResponseStreamToolCall? = when (this) {
    is OpenAIResponsesFunctionCall -> OpenAIResponseStreamToolCall(
        type = "function_call",
        itemId = id,
        outputIndex = outputIndex,
        callId = callId,
        name = name,
        arguments = arguments,
        status = status?.name?.lowercase(),
    )

    is OpenAIResponsesCustomToolCall -> OpenAIResponseStreamToolCall(
        type = "custom_tool_call",
        itemId = id,
        outputIndex = outputIndex,
        callId = callId,
        name = name,
        input = input,
    )

    is OpenAIResponsesMcpCall -> OpenAIResponseStreamToolCall(
        type = "mcp_call",
        itemId = id,
        outputIndex = outputIndex,
        name = name,
        arguments = arguments,
        status = status?.name?.lowercase(),
    )

    is OpenAIResponsesCodeInterpreterCall -> OpenAIResponseStreamToolCall(
        type = "code_interpreter_call",
        itemId = id,
        outputIndex = outputIndex,
        code = code,
        status = status?.name?.lowercase(),
    )

    is OpenAIResponsesLocalShellCall -> OpenAIResponseStreamToolCall(
        type = "local_shell_call",
        itemId = id,
        outputIndex = outputIndex,
        callId = callId,
        command = action.command.joinToString(separator = " "),
        status = status?.name?.lowercase(),
    )

    is OpenAIResponsesWebSearchCall -> OpenAIResponseStreamToolCall(
        type = "web_search_call",
        itemId = id,
        outputIndex = outputIndex,
        status = status?.name?.lowercase(),
    )

    is OpenAIResponsesFileSearchCall -> OpenAIResponseStreamToolCall(
        type = "file_search_call",
        itemId = id,
        outputIndex = outputIndex,
        status = status?.name?.lowercase(),
    )

    is OpenAIResponsesComputerCall -> OpenAIResponseStreamToolCall(
        type = "computer_call",
        itemId = id,
        outputIndex = outputIndex,
        callId = callId,
        status = status?.name?.lowercase(),
    )

    is OpenAIResponsesImageGenerationCall -> OpenAIResponseStreamToolCall(
        type = "image_generation_call",
        itemId = id,
        outputIndex = outputIndex,
        status = status?.name?.lowercase(),
    )

    is OpenAIResponseMcpListTools -> OpenAIResponseStreamToolCall(
        type = "mcp_list_tools",
        itemId = id,
        outputIndex = outputIndex,
    )

    is OpenAIResponsesMcpApprovalRequest -> OpenAIResponseStreamToolCall(
        type = "mcp_approval_request",
        itemId = id,
        outputIndex = outputIndex,
        name = name,
        arguments = arguments,
    )

    else -> null
}