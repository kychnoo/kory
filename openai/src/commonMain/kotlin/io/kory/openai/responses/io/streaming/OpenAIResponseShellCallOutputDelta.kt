package io.kory.openai.responses.io.streaming

import kotlinx.serialization.Serializable

/**
 * A stdout/stderr delta of a shell call command.
 *
 * @property stderr The stderr delta that was emitted.
 * @property stdout The stdout delta that was emitted.
 */
@Serializable
data class OpenAIResponseShellCallOutputDelta(
    val stderr: String? = null,
    val stdout: String? = null,
)