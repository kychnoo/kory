package io.kychnoo.io.kory.google.shared.error

import kotlinx.serialization.Serializable

@Serializable
data class GoogleErrorBody(
    val code: Int = 0,
    val message: String = "",
    val status: String? = null,
    val details: List<GoogleErrorDetail> = emptyList(),
)