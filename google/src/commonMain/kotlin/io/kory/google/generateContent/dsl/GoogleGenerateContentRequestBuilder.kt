package io.kychnoo.io.kory.google.generateContent.dsl

import io.kory.core.message.Role
import io.kychnoo.io.kory.google.generateContent.data.GoogleGenerateContentRequest
import io.kychnoo.io.kory.google.generateContent.data.part.GoogleGenerateContentPartConfig
import io.kychnoo.io.kory.google.generateContent.io.GoogleGenerateContentContent
import io.kychnoo.io.kory.google.generateContent.io.GoogleGenerateContentContentPart
import io.kychnoo.io.kory.google.generateContent.io.parts.GoogleGenerateContentPartData

@GoogleGenerateContentDsl
class GoogleGenerateContentRequestBuilder {
    internal var model: String? = null
    private val contents: MutableList<GoogleGenerateContentContent> = mutableListOf()

    fun content(role: Role, block: GoogleGenerateContentContentBuilder.() -> Unit) {
        val parts = GoogleGenerateContentContentBuilder().apply(block).build()
        if (parts.isNotEmpty()) {
            contents.add(GoogleGenerateContentContent(role = role, parts = parts))
        }
    }

    fun text(text: String, config: GoogleGenerateContentPartConfig,) {
        if (text.isBlank()) return
        contents.add(GoogleGenerateContentContent(
            role = Role.User,
            parts = listOf(
                GoogleGenerateContentContentPart.fromConfig(
                    data = GoogleGenerateContentPartData.Text(text),
                    config = config
                )
            )
        ))
    }

    fun text(text: String, config: GoogleGenerateContentPartConfigBuilder.() -> Unit = {}) {
        text(text, googleGenerateContentPartConfig(config))
    }

    internal fun build(): GoogleGenerateContentRequest = GoogleGenerateContentRequest(
        model = requireNotNull(model) { "Model cannot be null." },
        contents = contents
    )
}

fun googleGenerateContentRequest(model: String, block: GoogleGenerateContentRequestBuilder.() -> Unit): GoogleGenerateContentRequest =
    GoogleGenerateContentRequestBuilder().apply {
        this.model = model
        block()
    }.build()