package io.kychnoo.io.kory.google.shared.error

import kotlinx.serialization.Serializable

@Serializable
data class GoogleErrorResponse(
    val error: GoogleErrorBody,
)