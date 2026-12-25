package io.kychnoo.io.kory.google.shared.error

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
data class GoogleErrorDetail(
    @SerialName("@type") val type: String? = null,
    val reason: String? = null,
    val domain: String? = null,
    val metadata: Map<String, String> = emptyMap(),
)