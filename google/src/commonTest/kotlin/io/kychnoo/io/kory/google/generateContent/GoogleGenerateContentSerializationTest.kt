package io.kychnoo.io.kory.google.generateContent

import io.kory.core.files.MimeType
import io.kory.core.message.Role
import io.kychnoo.io.kory.google.generateContent.data.part.GoogleGenerateContentPartConfig
import io.kychnoo.io.kory.google.generateContent.dsl.googleGenerateContentRequest
import io.kychnoo.io.kory.google.generateContent.dto.request.GoogleGenerateContentRequestDto
import io.kychnoo.io.kory.google.generateContent.dto.response.GoogleGenerateContentCandidate
import io.kychnoo.io.kory.google.generateContent.dto.response.GoogleGenerateContentResponse
import io.kychnoo.io.kory.google.generateContent.io.GoogleGenerateContentContent
import io.kychnoo.io.kory.google.generateContent.io.GoogleGenerateContentContentPart
import io.kychnoo.io.kory.google.generateContent.io.parts.GoogleGenerateContentPartData
import io.kychnoo.io.kory.google.generateContent.serialization.GoogleGenerateContentPartsSerializer
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

internal class GoogleGenerateContentSerializationTest {

    private val json = Json { ignoreUnknownKeys = true }

    @Test
    fun encodesTextPart() {
        val part = GoogleGenerateContentContentPart(
            data = GoogleGenerateContentPartData.Text("Hello")
        )

        val encoded = json.parseToJsonElement(
            json.encodeToString(GoogleGenerateContentContentPart.serializer(), part)
        )

        assertEquals(
            json.parseToJsonElement("""{"text":"Hello"}"""),
            encoded
        )
    }

    @Test
    fun encodesPartWithMetadataThoughtAndSignature() {
        val part = GoogleGenerateContentContentPart(
            data = GoogleGenerateContentPartData.Text("Thinking"),
            metadata = mapOf("source" to "model", "id" to "1"),
            thought = true,
            thoughtSignature = "sig-123"
        )

        val encoded = json.parseToJsonElement(
            json.encodeToString(GoogleGenerateContentContentPart.serializer(), part)
        )

        assertEquals(
            json.parseToJsonElement(
                """
                {
                  "text": "Thinking",
                  "metadata": {"source": "model", "id": "1"},
                  "thought": true,
                  "thoughtSignature": "sig-123"
                }
                """.trimIndent()
            ),
            encoded
        )
    }

    @Test
    fun encodesInlineDataPart() {
        val part = GoogleGenerateContentContentPart(
            data = GoogleGenerateContentPartData.InlineData(
                mimeType = MimeType.Image.Png,
                data = "aGVsbG8="
            ),
            metadata = mapOf("key" to "value")
        )

        val encoded = json.parseToJsonElement(
            json.encodeToString(GoogleGenerateContentContentPart.serializer(), part)
        )

        assertEquals(
            json.parseToJsonElement(
                """
                {
                  "inlineData": {
                    "mimeType": "image/png",
                    "data": "aGVsbG8="
                  },
                  "metadata": {"key": "value"}
                }
                """.trimIndent()
            ),
            encoded
        )
    }

    @Test
    fun decodesTextPartWithAllFields() {
        val part = json.decodeFromString<GoogleGenerateContentContentPart>(
            """
            {
              "text": "Hello",
              "metadata": {"a": "b"},
              "thought": true,
              "thoughtSignature": "sig"
            }
            """.trimIndent()
        )

        assertEquals(GoogleGenerateContentPartData.Text("Hello"), part.data)
        assertEquals(mapOf("a" to "b"), part.metadata)
        assertEquals(true, part.thought)
        assertEquals("sig", part.thoughtSignature)
    }

    @Test
    fun decodesInlineDataPart() {
        val part = json.decodeFromString<GoogleGenerateContentContentPart>(
            """
            {
              "inlineData": {
                "mimeType": "image/jpeg",
                "data": "AAAA"
              }
            }
            """.trimIndent()
        )

        assertEquals(
            GoogleGenerateContentPartData.InlineData(MimeType.Image.Jpeg, "AAAA"),
            part.data
        )
        assertNull(part.metadata)
        assertNull(part.thought)
        assertNull(part.thoughtSignature)
    }

    @Test
    fun decodesUnknownPartDataAsTextFallback() {
        val part = json.decodeFromString<GoogleGenerateContentContentPart>(
            """
            {
              "functionCall": {"name": "weather", "args": {"city": "Paris"}},
              "thought": true
            }
            """.trimIndent()
        )

        assertEquals(
            GoogleGenerateContentPartData.Text("""{"functionCall":{"name":"weather","args":{"city":"Paris"}}}"""),
            part.data
        )
        assertEquals(true, part.thought)
    }

    @Test
    fun decodesInvalidMetadataAsNull() {
        val part = json.decodeFromString<GoogleGenerateContentContentPart>(
            """{"text":"Hello","metadata":"not-an-object"}"""
        )

        assertEquals(GoogleGenerateContentPartData.Text("Hello"), part.data)
        assertNull(part.metadata)
        assertNull(part.thought)
        assertNull(part.thoughtSignature)
    }

    @Test
    fun decodesNonBooleanThoughtAndPrimitiveSignature() {
        val part = json.decodeFromString<GoogleGenerateContentContentPart>(
            """{"text":"Hello","thought":"yes","thoughtSignature":42}"""
        )

        assertEquals(GoogleGenerateContentPartData.Text("Hello"), part.data)
        assertNull(part.thought)
        assertEquals("42", part.thoughtSignature)
    }

    @Test
    fun roundTripsCompletePart() {
        val original = GoogleGenerateContentContentPart(
            data = GoogleGenerateContentPartData.InlineData(MimeType.Image.Webp, "data"),
            metadata = mapOf("a" to "1", "b" to "2"),
            thought = false,
            thoughtSignature = "sig"
        )

        val encoded = json.encodeToString(GoogleGenerateContentContentPart.serializer(), original)
        val decoded = json.decodeFromString<GoogleGenerateContentContentPart>(encoded)

        assertEquals(original, decoded)
    }

    @Test
    fun fallsBackToTextForUnmatchedDataObject() {
        val decoded = json.decodeFromString<GoogleGenerateContentContentPart>(
            GoogleGenerateContentContentPart.serializer(),
            """{"unknownField":{"nested":true}}"""
        )

        assertEquals(
            GoogleGenerateContentPartData.Text("""{"unknownField":{"nested":true}}"""),
            decoded.data
        )
    }

    @Test
    fun partsSerializerMatchesTextAndInlineData() {
        val text = GoogleGenerateContentPartData.Text("hi")
        val inline = GoogleGenerateContentPartData.InlineData(MimeType.Image.Png, "abc")

        val textEncoded = json.encodeToString(GoogleGenerateContentPartsSerializer, text)
        val inlineEncoded = json.encodeToString(GoogleGenerateContentPartsSerializer, inline)

        assertEquals(json.parseToJsonElement("""{"text":"hi"}"""), json.parseToJsonElement(textEncoded))
        assertEquals(
            json.parseToJsonElement("""{"inlineData":{"mimeType":"image/png","data":"abc"}}"""),
            json.parseToJsonElement(inlineEncoded)
        )

        assertEquals(text, json.decodeFromString(GoogleGenerateContentPartsSerializer, textEncoded))
        assertEquals(inline, json.decodeFromString(GoogleGenerateContentPartsSerializer, inlineEncoded))
    }

    @Test
    fun toDtoMapsRequestAndEncodesPayload() {
        val request = googleGenerateContentRequest("gemini-2.0-flash") {
            content(Role.User) {
                text("Hello")
                text("Hidden") {
                    thought = true
                    thoughtSignature = "sig"
                }
            }
            content(Role.User) {
                inlineData(MimeType.Image.Png, "aGVsbG8=")
            }
        }

        val dto = request.toDto()

        assertEquals("gemini-2.0-flash", dto.model)
        assertEquals(request.contents, dto.contents)

        val encoded = json.parseToJsonElement(json.encodeToString(dto))

        assertEquals(
            json.parseToJsonElement(
                """
                {
                  "model": "gemini-2.0-flash",
                  "contents": [
                    {
                      "role": "user",
                      "parts": [
                        {"text": "Hello"},
                        {"text": "Hidden", "thought": true, "thoughtSignature": "sig"}
                      ]
                    },
                    {
                      "role": "user",
                      "parts": [
                        {"inlineData": {"mimeType": "image/png", "data": "aGVsbG8="}}
                      ]
                    }
                  ]
                }
                """.trimIndent()
            ),
            encoded
        )
    }

    @Test
    fun decodesGenerateContentResponse() {
        val response = json.decodeFromString<GoogleGenerateContentResponse>(
            """
            {
              "candidates": [
                {
                  "content": {
                    "role": "model",
                    "parts": [
                      {"text": "Thought", "thought": true, "thoughtSignature": "sig"},
                      {"text": "Final answer"},
                      {"inlineData": {"mimeType": "image/png", "data": "aGVsbG8="}}
                    ]
                  },
                  "finishReason": "STOP",
                  "index": 0
                }
              ],
              "usageMetadata": {"promptTokenCount": 3, "candidatesTokenCount": 2},
              "modelVersion": "gemini-2.0-flash",
              "responseId": "resp_1"
            }
            """.trimIndent()
        )

        assertEquals(1, response.candidates.size)
        assertEquals("gemini-2.0-flash", response.modelVersion)
        assertEquals("resp_1", response.responseId)
        assertEquals("Final answer", response.outputText)

        val candidate = response.candidates.single()
        assertEquals("STOP", candidate.finishReason)
        assertEquals(0, candidate.index)
        val content = candidate.content
        assertEquals(Role("model"), content?.role)
        assertEquals(3, content?.parts?.size)

        val thoughtPart = content!!.parts[0]
        assertEquals(GoogleGenerateContentPartData.Text("Thought"), thoughtPart.data)
        assertEquals(true, thoughtPart.thought)
        assertEquals("sig", thoughtPart.thoughtSignature)

        val inlinePart = content.parts[2]
        assertEquals(
            GoogleGenerateContentPartData.InlineData(MimeType.Image.Png, "aGVsbG8="),
            inlinePart.data
        )
    }

    @Test
    fun outputTextIsEmptyResponseWhenThereAreNoCandidates() {
        val response = json.decodeFromString<GoogleGenerateContentResponse>("{}")

        assertTrue(response.candidates.isEmpty())
        assertNull(response.modelVersion)
        assertNull(response.responseId)
        assertEquals("Empty response", response.outputText)
    }

    @Test
    fun outputTextIsEmptyResponseWhenContentHasNoText() {
        val nullContentResponse = json.decodeFromString<GoogleGenerateContentResponse>(
            """{"candidates":[{"finishReason":"SAFETY"}]}"""
        )
        val inlineOnlyResponse = json.decodeFromString<GoogleGenerateContentResponse>(
            """{"candidates":[{"content":{"role":"model","parts":[{"inlineData":{"mimeType":"image/png","data":"a"}}]}}]}"""
        )

        assertEquals("Empty response", nullContentResponse.outputText)
        assertEquals("Empty response", inlineOnlyResponse.outputText)
    }

    @Test
    fun outputTextUsesOnlyFirstCandidate() {
        val response = json.decodeFromString<GoogleGenerateContentResponse>(
            """
            {
              "candidates": [
                {"content": {"role": "model", "parts": []}},
                {"content": {"role": "model", "parts": [{"text": "second"}]}}
              ]
            }
            """.trimIndent()
        )

        assertEquals("Empty response", response.outputText)
    }

    @Test
    fun responseEqualityUsesConstructorPropertiesOnly() {
        val first = GoogleGenerateContentResponse(
            candidates = listOf(GoogleGenerateContentCandidate(finishReason = "STOP")),
            modelVersion = "m",
            responseId = "r"
        )
        val second = GoogleGenerateContentResponse(
            candidates = listOf(GoogleGenerateContentCandidate(finishReason = "STOP")),
            modelVersion = "m",
            responseId = "r"
        )

        assertEquals(first, second)
        assertEquals("Empty response", first.outputText)
    }

    @Test
    fun encodesResponseWithoutDerivedOutputText() {
        val response = GoogleGenerateContentResponse(
            candidates = listOf(
                GoogleGenerateContentCandidate(
                    content = GoogleGenerateContentContent(
                        role = Role("model"),
                        parts = listOf(
                            GoogleGenerateContentContentPart(
                                GoogleGenerateContentPartData.Text("Hi")
                            )
                        )
                    ),
                    finishReason = "STOP",
                    index = 0
                )
            ),
            modelVersion = "gemini",
            responseId = "id"
        )

        val encoded = json.parseToJsonElement(json.encodeToString(response)).jsonObject

        assertEquals(
            setOf("candidates", "modelVersion", "responseId"),
            encoded.keys
        )
        assertFalse(encoded.containsKey("outputText"))
        val part = encoded["candidates"]!!.jsonArray.single().jsonObject["content"]!!.jsonObject["parts"]!!.jsonArray.single().jsonObject
        assertEquals("Hi", part["text"]?.jsonPrimitive?.content)
    }

    @Test
    fun requestDtoDeserializesFromJson() {
        val dto = json.decodeFromString<GoogleGenerateContentRequestDto>(
            """
            {
              "model": "gemini",
              "contents": [
                {"role": "user", "parts": [{"text": "Hello"}]}
              ]
            }
            """.trimIndent()
        )

        assertEquals("gemini", dto.model)
        assertEquals(1, dto.contents.size)
        assertEquals(Role.User, dto.contents[0].role)
        assertEquals(GoogleGenerateContentPartData.Text("Hello"), dto.contents[0].parts[0].data)
    }

    @Test
    fun contentPartFromConfigCopiesConfigFields() {
        val config = GoogleGenerateContentPartConfig(
            metadata = mapOf("a" to "b"),
            thought = true,
            thoughtSignature = "sig"
        )

        val part = GoogleGenerateContentContentPart.fromConfig(
            data = GoogleGenerateContentPartData.Text("x"),
            config = config
        )

        assertEquals(GoogleGenerateContentPartData.Text("x"), part.data)
        assertEquals(config.metadata, part.metadata)
        assertEquals(config.thought, part.thought)
        assertEquals(config.thoughtSignature, part.thoughtSignature)
    }

    @Test
    fun partsSerializerDescriptorIsClassDescriptor() {
        assertTrue(GoogleGenerateContentPartsSerializer.descriptor.serialName.isNotEmpty())
    }
}
