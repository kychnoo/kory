package io.kychnoo.io.kory.google.generateContent.dto.response

import io.kychnoo.io.kory.google.generateContent.io.parts.GoogleGenerateContentPartData
import kotlinx.serialization.Serializable

@Serializable
data class GoogleGenerateContentResponse(
    val candidates: List<GoogleGenerateContentCandidate> = emptyList(),
    val modelVersion: String? = null,
    val responseId: String? = null,
) {
    val outputText: String = candidates
        .firstOrNull()
        ?.content
        ?.parts
        ?.map { it.data }
        ?.filterIsInstance<GoogleGenerateContentPartData.Text>()
        ?.lastOrNull()?.text ?: "Empty response"
}