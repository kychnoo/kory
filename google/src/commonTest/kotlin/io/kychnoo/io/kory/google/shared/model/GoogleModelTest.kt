package io.kychnoo.io.kory.google.shared.model

import io.kory.core.model.Model
import kotlinx.serialization.json.Json
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

internal class GoogleModelTest {

    private val json = Json { ignoreUnknownKeys = true }

    @Test
    fun deserializesFullModel() {
        val model = json.decodeFromString<GoogleModel>(
            """
            {
              "name": "models/gemini-2.0-flash",
              "baseModelId": "gemini-2.0-flash",
              "version": "001",
              "displayName": "Gemini 2.0 Flash",
              "description": "Fast model",
              "inputTokenLimit": 1048576,
              "outputTokenLimit": 8192,
              "supportedGenerationMethods": ["generateContent", "countTokens"],
              "temperature": 1.0,
              "maxTemperature": 2.0,
              "topP": 0.95,
              "topK": 40,
              "thinking": true,
              "unknownField": "ignored"
            }
            """.trimIndent()
        )

        assertEquals("models/gemini-2.0-flash", model.name)
        assertEquals("gemini-2.0-flash", model.baseModelId)
        assertEquals("001", model.version)
        assertEquals("Gemini 2.0 Flash", model.displayName)
        assertEquals("Fast model", model.description)
        assertEquals(1048576, model.inputTokenLimit)
        assertEquals(8192, model.outputTokenLimit)
        assertEquals(listOf("generateContent", "countTokens"), model.supportedGenerationMethods)
        assertEquals(1.0, model.temperature)
        assertEquals(2.0, model.maxTemperature)
        assertEquals(0.95, model.topP)
        assertEquals(40, model.topK)
        assertEquals(true, model.thinking)
    }

    @Test
    fun deserializesModelWithDefaults() {
        val model = json.decodeFromString<GoogleModel>("""{"name":"models/gemini"}""")

        assertEquals("models/gemini", model.name)
        assertNull(model.baseModelId)
        assertNull(model.version)
        assertNull(model.displayName)
        assertNull(model.description)
        assertNull(model.inputTokenLimit)
        assertNull(model.outputTokenLimit)
        assertEquals(emptyList(), model.supportedGenerationMethods)
        assertNull(model.temperature)
        assertNull(model.maxTemperature)
        assertNull(model.topP)
        assertNull(model.topK)
        assertNull(model.thinking)
    }

    @Test
    fun normalizedModelNameRemovesModelsPrefix() {
        assertEquals("gemini-2.0-flash", GoogleModel(name = "models/gemini-2.0-flash").normalizedModelName)
        assertEquals("gemini-2.0-flash", GoogleModel(name = "gemini-2.0-flash").normalizedModelName)
        assertEquals("models/gemini", GoogleModel(name = "models/models/gemini").normalizedModelName)
    }

    @Test
    fun mapsToCoreModel() {
        val googleModel = GoogleModel(
            name = "models/gemini-2.0-flash",
            inputTokenLimit = 1048576
        )

        assertEquals(
            Model(
                name = "gemini-2.0-flash",
                createdAt = 0L,
                ownedBy = "google",
                contextWindow = "1048576"
            ),
            googleModel.map()
        )
        assertEquals(googleModel.map(), googleModel.toModel())
    }

    @Test
    fun mapsModelWithoutInputTokenLimitToEmptyContextWindow() {
        val model = GoogleModel(name = "models/gemini").toModel()

        assertEquals("gemini", model.name)
        assertEquals(0L, model.createdAt)
        assertEquals("google", model.ownedBy)
        assertEquals("", model.contextWindow)
    }

    @Test
    fun clampsTemperature() {
        assertNull(GoogleModel(name = "m").clampTemperature())
        assertEquals(0.7, GoogleModel(name = "m", temperature = 0.7).clampTemperature())
        assertEquals(2.0, GoogleModel(name = "m", temperature = 2.5, maxTemperature = 2.0).clampTemperature())
        assertEquals(0.0, GoogleModel(name = "m", temperature = -0.5, maxTemperature = 2.0).clampTemperature())
        assertEquals(0.0, GoogleModel(name = "m", temperature = 0.5, maxTemperature = -1.0).clampTemperature())
        assertEquals(0.0, GoogleModel(name = "m", temperature = 0.0, maxTemperature = 2.0).clampTemperature())
        assertEquals(2.0, GoogleModel(name = "m", temperature = 2.0, maxTemperature = 2.0).clampTemperature())
    }

    @Test
    fun clampTemperatureWithNonNegativeZeroMax() {
        assertEquals(0.0, GoogleModel(name = "m", temperature = 1.5, maxTemperature = 0.0).clampTemperature())
    }

    @Test
    fun deserializesModelListResponse() {
        val response = json.decodeFromString<GoogleModelListResponse>(
            """
            {
              "models": [
                {"name": "models/gemini-2.0-flash", "inputTokenLimit": 1048576},
                {"name": "models/gemini-2.5-pro"}
              ],
              "nextPageToken": "page-2"
            }
            """.trimIndent()
        )

        assertEquals(2, response.models.size)
        assertEquals("models/gemini-2.0-flash", response.models[0].name)
        assertEquals(1048576, response.models[0].inputTokenLimit)
        assertEquals("models/gemini-2.5-pro", response.models[1].name)
        assertEquals("page-2", response.nextPageToken)
    }

    @Test
    fun modelListResponseDefaultsToEmpty() {
        val response = json.decodeFromString<GoogleModelListResponse>("{}")

        assertEquals(emptyList(), response.models)
        assertNull(response.nextPageToken)
    }
}
