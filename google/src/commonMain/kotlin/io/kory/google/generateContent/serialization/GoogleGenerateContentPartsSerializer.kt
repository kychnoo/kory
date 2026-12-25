package io.kychnoo.io.kory.google.generateContent.serialization

import io.kychnoo.io.kory.google.generateContent.io.parts.GoogleGenerateContentPartData
import io.kychnoo.io.kory.google.generateContent.serialization.parts.GoogleGenerateContentPartCodec
import kotlinx.serialization.KSerializer
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.descriptors.buildClassSerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder
import kotlinx.serialization.json.JsonDecoder
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonEncoder
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.encodeToJsonElement
import kotlinx.serialization.json.jsonObject

object GoogleGenerateContentPartsSerializer : KSerializer<GoogleGenerateContentPartData> {
    private val codecs: List<GoogleGenerateContentPartCodec> = listOf(
        GoogleGenerateContentPartCodec.Text,
        GoogleGenerateContentPartCodec.InlineData,
    )

    override val descriptor: SerialDescriptor
        get() = buildClassSerialDescriptor("GoogleGenerateContentPartData")

    override fun serialize(
        encoder: Encoder,
        value: GoogleGenerateContentPartData
    ) {
        val jsonEncoder = encoder as? JsonEncoder
            ?: error("GoogleGenerateContentPartsSerializer supports only JSON")

        val element = codecs.firstNotNullOfOrNull { it.encode(jsonEncoder.json, value) }
            ?: error("No codec registered for ${value::class.simpleName}")

        jsonEncoder.encodeJsonElement(element)
    }

    override fun deserialize(decoder: Decoder): GoogleGenerateContentPartData {
        val jsonDecoder = decoder as? JsonDecoder
            ?: error("GoogleGenerateContentPartsSerializer supports only JSON")

        val obj = jsonDecoder.decodeJsonElement().jsonObject
        val codec = codecs.firstOrNull { it.matches(obj) }
            ?: return GoogleGenerateContentPartData.Text(obj.toString())

        return codec.decode(jsonDecoder.json, obj)
    }
}