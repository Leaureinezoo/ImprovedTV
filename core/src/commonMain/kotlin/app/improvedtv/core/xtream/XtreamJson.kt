package app.improvedtv.core.xtream

import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.KSerializer
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.descriptors.PrimitiveKind
import kotlinx.serialization.descriptors.PrimitiveSerialDescriptor
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.descriptors.nullable
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonDecoder
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonPrimitive

/** Les serveurs Xtream renvoient un même champ en nombre, en chaîne, en "" ou en null selon leur version. */
internal val xtreamJson = Json {
    ignoreUnknownKeys = true
    isLenient = true
    coerceInputValues = true
}

private fun JsonDecoder.flexibleNumber(): Double? {
    val element = decodeJsonElement()
    if (element is JsonNull || element !is JsonPrimitive) return null
    return element.content.trim().toDoubleOrNull()
}

@OptIn(ExperimentalSerializationApi::class)
internal object FlexibleIntSerializer : KSerializer<Int?> {
    override val descriptor: SerialDescriptor = PrimitiveSerialDescriptor("FlexibleInt", PrimitiveKind.INT).nullable
    override fun deserialize(decoder: Decoder): Int? = (decoder as JsonDecoder).flexibleNumber()?.toInt()
    override fun serialize(encoder: Encoder, value: Int?) {
        if (value == null) encoder.encodeNull() else encoder.encodeInt(value)
    }
}

@OptIn(ExperimentalSerializationApi::class)
internal object FlexibleLongSerializer : KSerializer<Long?> {
    override val descriptor: SerialDescriptor = PrimitiveSerialDescriptor("FlexibleLong", PrimitiveKind.LONG).nullable
    override fun deserialize(decoder: Decoder): Long? = (decoder as JsonDecoder).flexibleNumber()?.toLong()
    override fun serialize(encoder: Encoder, value: Long?) {
        if (value == null) encoder.encodeNull() else encoder.encodeLong(value)
    }
}

@Serializable
internal data class AuthResponseDto(
    @SerialName("user_info") val userInfo: UserInfoDto? = null,
)

@Serializable
internal data class UserInfoDto(
    @Serializable(FlexibleIntSerializer::class) val auth: Int? = null,
    val status: String? = null,
    @SerialName("exp_date") @Serializable(FlexibleLongSerializer::class) val expDate: Long? = null,
    @SerialName("max_connections") @Serializable(FlexibleIntSerializer::class) val maxConnections: Int? = null,
    @SerialName("active_cons") @Serializable(FlexibleIntSerializer::class) val activeConnections: Int? = null,
    @SerialName("allowed_output_formats") val allowedOutputFormats: List<String> = emptyList(),
)
