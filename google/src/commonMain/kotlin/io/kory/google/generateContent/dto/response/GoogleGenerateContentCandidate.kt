package io.kychnoo.io.kory.google.generateContent.dto.response

import io.kychnoo.io.kory.google.generateContent.io.GoogleGenerateContentContent
import kotlinx.serialization.Serializable

@Serializable
data class GoogleGenerateContentCandidate(
    val content: GoogleGenerateContentContent? = null,
    val finishReason: String? = null,
    val index: Int? = null,
)