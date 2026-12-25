package io.kychnoo.io.kory.google.shared.model

import io.kory.core.model.Model
import io.kory.core.utils.mapper.Mapper
import kotlinx.serialization.Serializable

@Serializable
data class GoogleModel(
    val name: String,
    val baseModelId: String? = null,
    val version: String? = null,
    val displayName: String? = null,
    val description: String? = null,
    val inputTokenLimit: Int? = null,
    val outputTokenLimit: Int? = null,
    val supportedGenerationMethods: List<String> = emptyList(),
    val temperature: Double? = null,
    val maxTemperature: Double? = null,
    val topP: Double? = null,
    val topK: Int? = null,
    val thinking: Boolean? = null,
) : Mapper<Model> {
    override fun map(): Model = Model(
        name = normalizedModelName,
        createdAt = 0L,
        ownedBy = "google",
        contextWindow = inputTokenLimit?.toString().orEmpty(),
    )

    fun toModel(): Model = map()

    val normalizedModelName: String get() = name.removePrefix("models/")
    fun clampTemperature(): Double? {
        val current = temperature ?: return null
        val max = maxTemperature ?: return current
        return current.coerceIn(0.0, max.coerceAtLeast(0.0))
    }

}