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
import kotlinx.serialization.json.JsonNames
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

/** Identifiant ou texte renvoyé tantôt en nombre, tantôt en chaîne ; "" et null donnent null. */
@OptIn(ExperimentalSerializationApi::class)
internal object FlexibleStringSerializer : KSerializer<String?> {
    override val descriptor: SerialDescriptor = PrimitiveSerialDescriptor("FlexibleString", PrimitiveKind.STRING).nullable
    override fun deserialize(decoder: Decoder): String? {
        val element = (decoder as JsonDecoder).decodeJsonElement()
        if (element is JsonNull || element !is JsonPrimitive) return null
        return element.content.trim().takeIf { it.isNotEmpty() }
    }
    override fun serialize(encoder: Encoder, value: String?) {
        if (value == null) encoder.encodeNull() else encoder.encodeString(value)
    }
}

@Serializable
internal data class CategoryDto(
    @SerialName("category_id") @Serializable(FlexibleStringSerializer::class) val id: String? = null,
    @SerialName("category_name") @Serializable(FlexibleStringSerializer::class) val name: String? = null,
)

@Serializable
internal data class LiveStreamDto(
    @SerialName("stream_id") @Serializable(FlexibleLongSerializer::class) val streamId: Long? = null,
    @Serializable(FlexibleStringSerializer::class) val name: String? = null,
    @SerialName("category_id") @Serializable(FlexibleStringSerializer::class) val categoryId: String? = null,
    @SerialName("stream_icon") @Serializable(FlexibleStringSerializer::class) val icon: String? = null,
    @SerialName("epg_channel_id") @Serializable(FlexibleStringSerializer::class) val epgChannelId: String? = null,
    @SerialName("tv_archive") @Serializable(FlexibleIntSerializer::class) val tvArchive: Int? = null,
    @SerialName("tv_archive_duration") @Serializable(FlexibleIntSerializer::class) val tvArchiveDuration: Int? = null,
)

@OptIn(ExperimentalSerializationApi::class)
@Serializable
internal data class VodStreamDto(
    @SerialName("stream_id") @Serializable(FlexibleLongSerializer::class) val streamId: Long? = null,
    @Serializable(FlexibleStringSerializer::class) val name: String? = null,
    @SerialName("category_id") @Serializable(FlexibleStringSerializer::class) val categoryId: String? = null,
    @SerialName("stream_icon") @Serializable(FlexibleStringSerializer::class) val icon: String? = null,
    @SerialName("container_extension") @Serializable(FlexibleStringSerializer::class) val containerExtension: String? = null,
    @JsonNames("tmdb_id") @Serializable(FlexibleLongSerializer::class) val tmdb: Long? = null,
    @Serializable(FlexibleLongSerializer::class) val added: Long? = null,
)

@OptIn(ExperimentalSerializationApi::class)
@Serializable
internal data class SeriesDto(
    @SerialName("series_id") @Serializable(FlexibleLongSerializer::class) val seriesId: Long? = null,
    @Serializable(FlexibleStringSerializer::class) val name: String? = null,
    @SerialName("category_id") @Serializable(FlexibleStringSerializer::class) val categoryId: String? = null,
    @Serializable(FlexibleStringSerializer::class) val cover: String? = null,
    @JsonNames("tmdb_id") @Serializable(FlexibleLongSerializer::class) val tmdb: Long? = null,
    @SerialName("last_modified") @Serializable(FlexibleLongSerializer::class) val lastModified: Long? = null,
)

@Serializable
internal data class EpisodeDto(
    @Serializable(FlexibleLongSerializer::class) val id: Long? = null,
    @SerialName("episode_num") @Serializable(FlexibleIntSerializer::class) val episodeNum: Int? = null,
    @Serializable(FlexibleStringSerializer::class) val title: String? = null,
    @SerialName("container_extension") @Serializable(FlexibleStringSerializer::class) val containerExtension: String? = null,
    @Serializable(FlexibleIntSerializer::class) val season: Int? = null,
)

@Serializable
internal data class ShortEpgEntryDto(
    @SerialName("epg_id") @Serializable(FlexibleStringSerializer::class) val epgId: String? = null,
    @SerialName("channel_id") @Serializable(FlexibleStringSerializer::class) val channelId: String? = null,
    @Serializable(FlexibleStringSerializer::class) val title: String? = null,
    @Serializable(FlexibleStringSerializer::class) val description: String? = null,
    @SerialName("start_timestamp") @Serializable(FlexibleLongSerializer::class) val startTimestamp: Long? = null,
    @SerialName("stop_timestamp") @Serializable(FlexibleLongSerializer::class) val stopTimestamp: Long? = null,
)
