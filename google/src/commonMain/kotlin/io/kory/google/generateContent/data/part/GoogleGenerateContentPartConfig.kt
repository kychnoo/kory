package io.kychnoo.io.kory.google.generateContent.data.part

data class GoogleGenerateContentPartConfig(
    val metadata: Map<String, String>? = null,
    val thought: Boolean? = null,
    val thoughtSignature: String? = null,
)