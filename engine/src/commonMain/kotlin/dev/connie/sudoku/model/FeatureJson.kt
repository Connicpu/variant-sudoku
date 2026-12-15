package dev.connie.sudoku.model

import kotlinx.serialization.KSerializer
import kotlinx.serialization.SerializationException
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonDecoder
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonEncoder
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonPrimitive

/**
 * Reads a feature list and drops any element whose type this build does not know.
 * A newer catalog file must still open.
 */
object FeatureListSerializer : KSerializer<List<Feature>> {
    override val descriptor: SerialDescriptor = ListSerializer(JsonElement.serializer()).descriptor

    override fun serialize(encoder: Encoder, value: List<Feature>) {
        val jsonEncoder = encoder as? JsonEncoder ?: throw SerializationException("Feature lists are JSON.")
        val array = buildJsonArray {
            for (feature in value) {
                add(jsonEncoder.json.encodeToJsonElement(Feature.serializer(), feature))
            }
        }
        jsonEncoder.encodeJsonElement(array)
    }

    override fun deserialize(decoder: Decoder): List<Feature> {
        val jsonDecoder = decoder as? JsonDecoder ?: return emptyList()
        val element = try {
            jsonDecoder.decodeJsonElement()
        } catch (_: Exception) {
            return emptyList()
        }
        val array = element as? JsonArray ?: return emptyList()
        val features = ArrayList<Feature>(array.size)
        for (item in array) {
            val obj = item as? JsonObject ?: continue
            if (obj["type"]?.jsonPrimitive?.contentOrNull == null) continue
            val decoded = try {
                jsonDecoder.json.decodeFromJsonElement(Feature.serializer(), obj)
            } catch (_: Exception) {
                null
            }
            if (decoded != null) features += decoded
        }
        return features
    }
}
