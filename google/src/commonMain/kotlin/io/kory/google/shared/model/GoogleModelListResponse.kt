package io.kychnoo.io.kory.google.shared.model

import kotlinx.serialization.Serializable

@Serializable
data class GoogleModelListResponse(
    val models: List<GoogleModel> = emptyList(),
    val nextPageToken: String? = null,
)