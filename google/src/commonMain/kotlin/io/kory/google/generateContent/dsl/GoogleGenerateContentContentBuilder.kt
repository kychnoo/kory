package io.kychnoo.io.kory.google.generateContent.dsl

import io.kory.core.files.MimeType
import io.kychnoo.io.kory.google.generateContent.data.part.GoogleGenerateContentPartConfig
import io.kychnoo.io.kory.google.generateContent.io.GoogleGenerateContentContentPart
import io.kychnoo.io.kory.google.generateContent.io.parts.GoogleGenerateContentPartData

@GoogleGenerateContentDsl
class GoogleGenerateContentContentBuilder {
    private var parts: MutableList<GoogleGenerateContentContentPart> = mutableListOf()

    fun text(
        value: String,
        config: GoogleGenerateContentPartConfig,
    ) {
        parts.add(GoogleGenerateContentContentPart.fromConfig(
            data = GoogleGenerateContentPartData.Text(value),
            config = config,
        ))
    }

    fun text(value: String, config: GoogleGenerateContentPartConfigBuilder.() -> Unit = {}) {
        parts.add(GoogleGenerateContentContentPart.fromConfig(
            data = GoogleGenerateContentPartData.Text(value),
            config = googleGenerateContentPartConfig(config)
        ))
    }

    fun inlineData(
        mimeType: MimeType,
        data: String,
        config: GoogleGenerateContentPartConfig,
    ) {
        parts.add(GoogleGenerateContentContentPart.fromConfig(
            data = GoogleGenerateContentPartData.InlineData(
                mimeType = mimeType,
                data = data,
            ),
            config = config,
        ))
    }

    fun inlineData(
        mimeType: MimeType,
        data: String,
        config: GoogleGenerateContentPartConfigBuilder.() -> Unit = {},
    ) = inlineData(mimeType, data, googleGenerateContentPartConfig(config))

    internal fun build(): List<GoogleGenerateContentContentPart> = parts.toList()
}