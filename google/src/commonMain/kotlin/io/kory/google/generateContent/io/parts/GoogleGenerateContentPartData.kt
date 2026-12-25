package io.kychnoo.io.kory.google.generateContent.io.parts

import io.kory.core.files.MimeType
import io.kychnoo.io.kory.google.generateContent.io.parts.GoogleGenerateContentPartData
import io.kychnoo.io.kory.google.generateContent.serialization.GoogleGenerateContentPartsSerializer
import kotlinx.serialization.Serializable
import kotlin.String

@Serializable(with = GoogleGenerateContentPartsSerializer::class)
sealed interface GoogleGenerateContentPartData {
    @Serializable
    data class Text(val text: String): GoogleGenerateContentPartData

    @Serializable
    data class InlineData(
        val mimeType: MimeType,
        val data: String,
    ) : GoogleGenerateContentPartData
}
