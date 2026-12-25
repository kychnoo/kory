package io.kychnoo.io.kory.google.generateContent.serialization.parts

import io.kychnoo.io.kory.google.generateContent.io.parts.GoogleGenerateContentPartData
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject


internal sealed interface GoogleGenerateContentPartCodec {
    val matches: (JsonObject) -> Boolean
    fun encode(json: Json, value: GoogleGenerateContentPartData): JsonElement?
    fun decode(json: Json, obj: JsonObject): GoogleGenerateContentPartData

    data object Text : GoogleGenerateContentPartCodec {
        override val matches: (JsonObject) -> Boolean = { "text" in it }

        override fun encode(json: Json, value: GoogleGenerateContentPartData): JsonElement? =
            (value as? GoogleGenerateContentPartData.Text)?.let {
                json.encodeToJsonElement(GoogleGenerateContentPartData.Text.serializer(), it)
            }

        override fun decode(json: Json, obj: JsonObject): GoogleGenerateContentPartData =
            json.decodeFromJsonElement(GoogleGenerateContentPartData.Text.serializer(), obj)
    }

    data object InlineData : GoogleGenerateContentPartCodec {
        override val matches: (JsonObject) -> Boolean = { "inlineData" in it }

        override fun encode(json: Json, value: GoogleGenerateContentPartData): JsonElement? =
            (value as? GoogleGenerateContentPartData.InlineData)?.let {
                buildJsonObject {
                    put("inlineData", json.encodeToJsonElement(GoogleGenerateContentPartData.InlineData.serializer(), it))
                }
            }

        override fun decode(json: Json, obj: JsonObject): GoogleGenerateContentPartData =
            json.decodeFromJsonElement(
                GoogleGenerateContentPartData.InlineData.serializer(),
                obj.getValue("inlineData").jsonObject,
            )
    }
}