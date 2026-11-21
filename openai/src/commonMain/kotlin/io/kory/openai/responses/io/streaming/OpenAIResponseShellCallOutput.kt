package io.kory.openai.responses.io.streaming

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * The captured output of a shell call command.
 *
 * @property outcome The outcome of the command (timeout or exit code).
 * @property stderr The standard error output that was captured.
 * @property stdout The standard output that was captured.
 * @property createdBy The identifier of the actor that created the item, when reported.
 */
@Serializable
data class OpenAIResponseShellCallOutput(
    val outcome: OpenAIResponseShellCallOutcome,
    val stderr: String = "",
    val stdout: String = "",
    @SerialName("created_by") val createdBy: String? = null,
)