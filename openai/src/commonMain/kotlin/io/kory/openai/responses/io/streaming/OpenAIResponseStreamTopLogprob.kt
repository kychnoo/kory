package io.kory.openai.responses.io.streaming

import kotlinx.serialization.Serializable

/**
 * A candidate token with its log probability inside [OpenAIResponseStreamLogprob.topLogprobs].
 *
 * @property token A possible text token.
 * @property logprob The log probability of this token.
 */
@Serializable
data class OpenAIResponseStreamTopLogprob(
    val token: String? = null,
    val logprob: Double? = null,
)