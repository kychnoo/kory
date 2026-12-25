package io.kychnoo.io.kory.google.generateContent.io

import io.kychnoo.io.kory.google.generateContent.data.part.GoogleGenerateContentPartConfig
import io.kychnoo.io.kory.google.generateContent.io.parts.GoogleGenerateContentPartData
import io.kychnoo.io.kory.google.generateContent.serialization.parts.GoogleGenerateContentContentPartSerializer
import kotlinx.serialization.Serializable

@Serializable(with = GoogleGenerateContentContentPartSerializer::class)
data class GoogleGenerateContentContentPart(
    val data: GoogleGenerateContentPartData,
    val metadata: Map<String, String>? = null,
    val thought: Boolean? = null,
    val thoughtSignature: String? = null,
) {
    companion object {
        fun fromConfig(
            data: GoogleGenerateContentPartData,
            config: GoogleGenerateContentPartConfig
        ) = GoogleGenerateContentContentPart(
            data = data,
            metadata = config.metadata,
            thought = config.thought,
            thoughtSignature = config.thoughtSignature,
        )
    }
}