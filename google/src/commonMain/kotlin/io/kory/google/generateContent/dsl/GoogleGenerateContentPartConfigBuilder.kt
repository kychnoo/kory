package io.kychnoo.io.kory.google.generateContent.dsl

import io.kychnoo.io.kory.google.generateContent.data.part.GoogleGenerateContentPartConfig

@GoogleGenerateContentDsl
class GoogleGenerateContentPartConfigBuilder {
    private var metadata: MutableMap<String, String>? = null

    var thought: Boolean? = null
    var thoughtSignature: String? = null

    fun metadata(block: MutableMap<String, String>.() -> Unit) {
        val map = metadata ?: mutableMapOf<String, String>().also { metadata = it }
        map.block()
    }

    fun metadata(values: Map<String, String>) {
        metadata = values.toMutableMap()
    }

    internal fun build(): GoogleGenerateContentPartConfig = GoogleGenerateContentPartConfig(
        metadata = metadata,
        thought = thought,
        thoughtSignature = thoughtSignature
    )
}

fun googleGenerateContentPartConfig(
    block: GoogleGenerateContentPartConfigBuilder.() -> Unit
): GoogleGenerateContentPartConfig = GoogleGenerateContentPartConfigBuilder().apply(block).build()