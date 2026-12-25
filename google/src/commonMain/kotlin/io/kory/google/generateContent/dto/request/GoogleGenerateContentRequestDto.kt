package io.kychnoo.io.kory.google.generateContent.dto.request

import io.kychnoo.io.kory.google.generateContent.io.GoogleGenerateContentContent
import kotlinx.serialization.Serializable

@Serializable
data class GoogleGenerateContentRequestDto(
    val model: String,
    val contents: List<GoogleGenerateContentContent>,
)