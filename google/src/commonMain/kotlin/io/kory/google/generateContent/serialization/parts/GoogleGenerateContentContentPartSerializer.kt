package io.kychnoo.io.kory.google.generateContent.serialization.parts

import io.kychnoo.io.kory.google.generateContent.io.GoogleGenerateContentContentPart
import io.kychnoo.io.kory.google.generateContent.serialization.GoogleGenerateContentPartsSerializer
import kotlinx.serialization.KSerializer
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.descriptors.buildClassSerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder
import kotlinx.serialization.json.JsonDecoder
import kotlinx.serialization.json.JsonEncoder
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.decodeFromJsonElement
import kotlinx.serialization.json.encodeToJsonElement
import kotlinx.serialization.json.jsonObject
import kotlin.runCatching

object GoogleGenerateContentContentPartSerializer : KSerializer<GoogleGenerateContentContentPart> {
    private val metaKeys = setOf("metadata", "thought", "thoughtSignature")

    override val descriptor: SerialDescriptor =
        buildClassSerialDescriptor("GoogleGenerateContentContentPart")

    override fun serialize(encoder: Encoder, value: GoogleGenerateContentContentPart) {
        val jsonEncoder = encoder as? JsonEncoder
            ?: error("GoogleGenerateContentContentPartSerializer supports only JSON")

        val json = jsonEncoder.json
        val dataObj = json.encodeToJsonElement(
            GoogleGenerateContentPartsSerializer,
            value.data,
        ).jsonObject

        val merged = buildJsonObject {
            for ((k, v) in dataObj) {
                if (k !in metaKeys) put(k, v)
            }
            value.metadata?.let { put("metadata", json.encodeToJsonElement(it)) }
            value.thought?.let { put("thought", JsonPrimitive(it)) }
            value.thoughtSignature?.let { put("thoughtSignature", JsonPrimitive(it)) }
        }

        jsonEncoder.encodeJsonElement(merged)
    }

    override fun deserialize(decoder: Decoder): GoogleGenerateContentContentPart {
        val jsonDecoder = decoder as? JsonDecoder
            ?: error("GoogleGenerateContentContentPartSerializer supports only JSON")

        val json = jsonDecoder.json
        val obj = jsonDecoder.decodeJsonElement().jsonObject

        val metadata = obj["metadata"]?.let {
            runCatching { json.decodeFromJsonElement<Map<String, String>?>(it) }.getOrNull()
        }
        val thought = (obj["thought"] as? JsonPrimitive)?.booleanOrNull
        val thoughtSignature = (obj["thoughtSignature"] as? JsonPrimitive)?.contentOrNull

        val dataObj = JsonObject(obj.filterKeys { it !in metaKeys })
        val data = json.decodeFromJsonElement(GoogleGenerateContentPartsSerializer, dataObj)

        return GoogleGenerateContentContentPart(
            data = data,
            metadata = metadata,
            thought = thought,
            thoughtSignature = thoughtSignature,
        )
    }
}