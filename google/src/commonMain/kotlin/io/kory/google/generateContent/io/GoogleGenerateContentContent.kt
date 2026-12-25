package io.kychnoo.io.kory.google.generateContent.io

import io.kory.core.message.Role
import kotlinx.serialization.Serializable

@Serializable
data class GoogleGenerateContentContent(
    val role: Role,
    val parts: List<GoogleGenerateContentContentPart>
)
