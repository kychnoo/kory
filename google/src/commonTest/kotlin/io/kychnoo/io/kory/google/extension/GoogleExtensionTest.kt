package io.kychnoo.io.kory.google.extension

import io.kory.core.message.Role
import io.kory.core.model.Model
import io.kychnoo.io.kory.google.shared.model.GoogleModel
import io.kychnoo.io.kory.google.shared.model.GoogleModelListResponse
import kotlin.test.Test
import kotlin.test.assertEquals

internal class GoogleExtensionTest {

    @Test
    fun mapsRolesToGoogleRoles() {
        assertEquals(Role.custom("developer"), Role.System.toGoogleRole())
        assertEquals(Role.custom("model"), Role.Assistant.toGoogleRole())
        assertEquals(Role.User, Role.User.toGoogleRole())
        assertEquals(Role.Tool, Role.Tool.toGoogleRole())
        assertEquals(Role.custom("function"), Role.custom("function").toGoogleRole())
    }

    @Test
    fun mapsGoogleModelsToCoreModels() {
        val models = listOf(
            GoogleModel(name = "models/gemini-2.0-flash", inputTokenLimit = 1048576),
            GoogleModel(name = "models/gemini-2.5-pro")
        )

        assertEquals(
            listOf(
                Model("gemini-2.0-flash", 0L, "google", "1048576"),
                Model("gemini-2.5-pro", 0L, "google", "")
            ),
            models.toModels()
        )
    }

    @Test
    fun mapsModelListResponseToCoreModels() {
        val response = GoogleModelListResponse(
            models = listOf(GoogleModel(name = "models/gemini"))
        )

        assertEquals(
            listOf(Model("gemini", 0L, "google", "")),
            response.toModels()
        )
    }

    @Test
    fun flattensModelListResponses() {
        val responses = listOf(
            GoogleModelListResponse(
                models = listOf(
                    GoogleModel(name = "models/first", inputTokenLimit = 10),
                    GoogleModel(name = "models/second")
                )
            ),
            GoogleModelListResponse(models = emptyList()),
            GoogleModelListResponse(
                models = listOf(GoogleModel(name = "models/third", inputTokenLimit = 30))
            )
        )

        assertEquals(
            listOf(
                Model("first", 0L, "google", "10"),
                Model("second", 0L, "google", ""),
                Model("third", 0L, "google", "30")
            ),
            responses.toModels()
        )
    }
}
