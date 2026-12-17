package uz.lokmago.restaurant.courier

import kotlin.math.roundToLong
import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable
import kotlinx.serialization.descriptors.PrimitiveKind
import kotlinx.serialization.descriptors.PrimitiveSerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder
import kotlinx.serialization.json.JsonDecoder
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonPrimitive

/**
 * Server pulni tiyindan so'mga o'tkazadi — kasr chiqishi mumkin (masalan 11687.5). Oddiy `Long` bunday javobni O'QIY OLMAYDI va butun ro'yxat
 * (takliflar, qabul javobi) «server xatosi» bo'lib qolardi — kuryer buyurtmani qabul qila olmasdi. Bu turlar istalgan sonni yaxlitlab o'qiydi.
 */
internal fun lenientNumber(decoder: Decoder): Double? {
    if (decoder !is JsonDecoder) return decoder.decodeDouble()
    val el = decoder.decodeJsonElement()
    if (el is JsonNull || el !is JsonPrimitive) return null
    return el.content.toDoubleOrNull()
}

object LenientLongSerializer : KSerializer<Long> {
    override val descriptor = PrimitiveSerialDescriptor("LenientLong", PrimitiveKind.LONG)
    override fun deserialize(decoder: Decoder): Long = lenientNumber(decoder)?.takeIf { it.isFinite() }?.roundToLong() ?: 0L
    override fun serialize(encoder: Encoder, value: Long) = encoder.encodeLong(value)
}

object LenientIntSerializer : KSerializer<Int> {
    override val descriptor = PrimitiveSerialDescriptor("LenientInt", PrimitiveKind.INT)
    override fun deserialize(decoder: Decoder): Int = lenientNumber(decoder)?.takeIf { it.isFinite() }?.roundToLong()?.coerceIn(Int.MIN_VALUE.toLong(), Int.MAX_VALUE.toLong())?.toInt() ?: 0
    override fun serialize(encoder: Encoder, value: Int) = encoder.encodeInt(value)
}

/** So'm (yaxlitlab o'qiladi). */
typealias Som = @Serializable(with = LenientLongSerializer::class) Long
/** Butun son (metr, daqiqa) — kasr kelsa ham yaxlitlab o'qiladi. */
typealias Num = @Serializable(with = LenientIntSerializer::class) Int
