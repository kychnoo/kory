package io.kory.openai.responses.io.streaming

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * A log probability entry attached to text streaming events.
 *
 * @property token A possible text token.
 * @property logprob The log probability of this token.
 * @property topLogprobs The log probabilities of up to 20 of the most likely tokens.
 */
@Serializable
data class OpenAIResponseStreamLogprob(
    val token: String,
    val logprob: Double,
    @SerialName("top_logprobs") val topLogprobs: List<OpenAIResponseStreamTopLogprob> = emptyList(),
)