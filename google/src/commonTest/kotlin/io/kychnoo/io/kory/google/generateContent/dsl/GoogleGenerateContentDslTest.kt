package io.kychnoo.io.kory.google.generateContent.dsl

import io.kory.core.files.MimeType
import io.kory.core.message.Role
import io.kychnoo.io.kory.google.generateContent.data.part.GoogleGenerateContentPartConfig
import io.kychnoo.io.kory.google.generateContent.io.parts.GoogleGenerateContentPartData
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertTrue

internal class GoogleGenerateContentDslTest {

    @Test
    fun buildsRequestWithContentBlocks() {
        val request = googleGenerateContentRequest("gemini-2.0-flash") {
            content(Role.User) {
                text("Hello")
            }
            content(Role.Assistant) {
                inlineData(MimeType.Image.Png, "aGVsbG8=")
            }
        }

        assertEquals("gemini-2.0-flash", request.model)
        assertEquals(2, request.contents.size)

        val userContent = request.contents[0]
        assertEquals(Role.User, userContent.role)
        assertEquals(1, userContent.parts.size)
        assertEquals(GoogleGenerateContentPartData.Text("Hello"), userContent.parts[0].data)

        val assistantContent = request.contents[1]
        assertEquals(Role.Assistant, assistantContent.role)
        assertEquals(
            GoogleGenerateContentPartData.InlineData(MimeType.Image.Png, "aGVsbG8="),
            assistantContent.parts[0].data
        )
    }

    @Test
    fun contentBlockWithNoPartsIsSkipped() {
        val request = googleGenerateContentRequest("gemini") {
            content(Role.User) { }
            content(Role.Assistant) {
                text("Hi")
            }
        }

        assertEquals(1, request.contents.size)
        assertEquals(Role.Assistant, request.contents[0].role)
    }

    @Test
    fun contentTextAppliesConfigBuilder() {
        val request = googleGenerateContentRequest("gemini") {
            content(Role.User) {
                text("Thinking...") {
                    metadata(mapOf("source" to "test"))
                    thought = true
                    thoughtSignature = "sig-1"
                }
            }
        }

        val part = request.contents.single().parts.single()
        assertEquals(GoogleGenerateContentPartData.Text("Thinking..."), part.data)
        assertEquals(mapOf("source" to "test"), part.metadata)
        assertEquals(true, part.thought)
        assertEquals("sig-1", part.thoughtSignature)
    }

    @Test
    fun contentTextAppliesConfigObject() {
        val config = GoogleGenerateContentPartConfig(
            metadata = mapOf("k" to "v"),
            thought = false,
            thoughtSignature = "sig"
        )

        val request = googleGenerateContentRequest("gemini") {
            content(Role.User) {
                text("Text", config)
            }
        }

        val part = request.contents.single().parts.single()
        assertEquals(GoogleGenerateContentPartData.Text("Text"), part.data)
        assertEquals(mapOf("k" to "v"), part.metadata)
        assertEquals(false, part.thought)
        assertEquals("sig", part.thoughtSignature)
    }

    @Test
    fun contentInlineDataAppliesConfig() {
        val config = GoogleGenerateContentPartConfig(metadata = mapOf("mime" to "png"))

        val request = googleGenerateContentRequest("gemini") {
            content(Role.User) {
                inlineData(MimeType.Image.Jpeg, "AAAA", config)
            }
        }

        val part = request.contents.single().parts.single()
        assertEquals(
            GoogleGenerateContentPartData.InlineData(MimeType.Image.Jpeg, "AAAA"),
            part.data
        )
        assertEquals(mapOf("mime" to "png"), part.metadata)
        assertNull(part.thought)
        assertNull(part.thoughtSignature)
    }

    @Test
    fun directTextAddsUserContentAndSkipsBlankText() {
        val request = googleGenerateContentRequest("gemini") {
            text("First")
            text("   ")
            text("")
            text("\n\t")
            text("Second") {
                thought = true
            }
        }

        assertEquals(2, request.contents.size)

        val first = request.contents[0]
        assertEquals(Role.User, first.role)
        assertEquals(GoogleGenerateContentPartData.Text("First"), first.parts.single().data)
        assertNull(first.parts.single().thought)

        val second = request.contents[1]
        assertEquals(Role.User, second.role)
        assertEquals(GoogleGenerateContentPartData.Text("Second"), second.parts.single().data)
        assertEquals(true, second.parts.single().thought)
    }

    @Test
    fun directTextSupportsConfigObject() {
        val config = GoogleGenerateContentPartConfig(
            metadata = mapOf("a" to "b"),
            thought = true,
            thoughtSignature = "sig"
        )

        val request = googleGenerateContentRequest("gemini") {
            text("Some text", config)
        }

        val part = request.contents.single().parts.single()
        assertEquals(GoogleGenerateContentPartData.Text("Some text"), part.data)
        assertEquals(mapOf("a" to "b"), part.metadata)
        assertEquals(true, part.thought)
        assertEquals("sig", part.thoughtSignature)
    }

    @Test
    fun partConfigBuilderBuildsDefaultsAndMutations() {
        val default = googleGenerateContentPartConfig { }

        assertNull(default.metadata)
        assertNull(default.thought)
        assertNull(default.thoughtSignature)

        val built = googleGenerateContentPartConfig {
            metadata {
                put("first", "1")
            }
            metadata {
                put("second", "2")
            }
            thought = true
            thoughtSignature = "sig"
        }

        assertEquals(mapOf("first" to "1", "second" to "2"), built.metadata)
        assertEquals(true, built.thought)
        assertEquals("sig", built.thoughtSignature)
    }

    @Test
    fun partConfigBuilderMetadataMapReplacesExistingMetadata() {
        val built = googleGenerateContentPartConfig {
            metadata {
                put("old", "value")
            }
            metadata(mapOf("new" to "value"))
        }

        assertEquals(mapOf("new" to "value"), built.metadata)
        assertTrue(built.metadata!!.containsKey("new"))
    }

    @Test
    fun buildFailsWhenModelIsMissing() {
        val error = assertFailsWith<IllegalArgumentException> {
            GoogleGenerateContentRequestBuilder().build()
        }

        assertEquals("Model cannot be null.", error.message)
    }

    @Test
    fun directBuilderBuildsWithAssignedModel() {
        val builder = GoogleGenerateContentRequestBuilder().apply {
            model = "gemini"
            text("Hello")
        }

        val request = builder.build()

        assertEquals("gemini", request.model)
        assertEquals(1, request.contents.size)
    }
}
