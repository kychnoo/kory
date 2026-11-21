package io.kory.openai.responses.io.streaming

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * The outcome of a shell call output chunk: [Timeout] or [Exit].
 */
@Serializable
sealed interface OpenAIResponseShellCallOutcome {

    /** The shell call exceeded its configured time limit. */
    @Serializable
    @SerialName("timeout")
    data object Timeout : OpenAIResponseShellCallOutcome

    /**
     * The shell commands finished and returned an exit code.
     *
     * @property exitCode Exit code from the shell process.
     */
    @Serializable
    @SerialName("exit")
    data class Exit(
        @SerialName("exit_code") val exitCode: Int,
    ) : OpenAIResponseShellCallOutcome
}