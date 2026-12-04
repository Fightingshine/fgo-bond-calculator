package com.fgo.bond.core.data

import com.google.gson.JsonArray
import com.google.gson.JsonElement
import com.google.gson.JsonNull
import com.google.gson.JsonObject
import com.google.gson.JsonPrimitive
import com.google.gson.stream.JsonReader
import com.google.gson.stream.JsonToken
import java.io.File
import java.io.FilterInputStream
import java.io.InputStream
import java.util.zip.GZIPInputStream
import java.util.zip.InflaterInputStream

/** Projection for the few fields retained at each level of the upstream JSON. */
internal class JsonProjection private constructor(
    private val fields: Map<String, JsonProjection>? = null,
    private val items: JsonProjection? = null,
    private val firstOnly: Boolean = false,
    private val dictionary: JsonProjection? = null
) {
    fun read(reader: JsonReader): JsonElement = when (reader.peek()) {
        JsonToken.BEGIN_OBJECT -> JsonObject().apply {
            reader.beginObject()
            while (reader.hasNext()) {
                val name = reader.nextName()
                val field = fields?.get(name) ?: dictionary ?: if (fields == null) this@JsonProjection else null
                if (field == null) reader.skipValue() else add(name, field.read(reader))
            }
            reader.endObject()
        }
        JsonToken.BEGIN_ARRAY -> JsonArray().apply {
            reader.beginArray()
            while (reader.hasNext()) {
                if (firstOnly && size() > 0) reader.skipValue() else add((items ?: this@JsonProjection).read(reader))
            }
            reader.endArray()
        }
        JsonToken.STRING, JsonToken.NUMBER -> JsonPrimitive(reader.nextString())
        JsonToken.BOOLEAN -> JsonPrimitive(reader.nextBoolean())
        JsonToken.NULL -> { reader.nextNull(); JsonNull.INSTANCE }
        else -> error("无效的 JSON 字段：${reader.path}")
    }

    companion object {
        val all = JsonProjection()
        fun fields(vararg names: String, nested: Map<String, JsonProjection> = emptyMap()) =
            JsonProjection(fields = names.associateWith { all } + nested)
        fun dictionary(items: JsonProjection) = JsonProjection(dictionary = items)
        fun first(items: JsonProjection) = JsonProjection(items = items, firstOnly = true)
    }
}

internal fun <T> readShard(file: File, checkActive: () -> Unit, read: (JsonReader) -> T): T =
    file.inputStream().buffered().use { input ->
        input.mark(2)
        val a = input.read()
        val b = input.read()
        input.reset()
        val decoded = when {
            a == 0x1f && b == 0x8b -> GZIPInputStream(input)
            a == 0x78 && b in listOf(0x01, 0x5e, 0x9c, 0xda) -> InflaterInputStream(input)
            else -> input
        }
        readJson(decoded, checkActive, read)
    }

internal fun <T> readJson(input: InputStream, checkActive: () -> Unit, read: (JsonReader) -> T): T {
    val checked = object : FilterInputStream(input) {
        override fun read(): Int { checkActive(); return super.read() }
        override fun read(b: ByteArray, off: Int, len: Int): Int { checkActive(); return super.read(b, off, len) }
    }
    return JsonReader(SizeLimitedInputStream(checked, 64 * MIB).reader(Charsets.UTF_8)).use { reader ->
        val value = read(reader)
        check(reader.peek() == JsonToken.END_DOCUMENT) { "JSON 后存在多余内容" }
        value
    }
}

internal fun JsonElement?.obj(): JsonObject = this as? JsonObject ?: JsonObject()
internal fun JsonElement?.rows(): List<JsonElement> = when (this) {
    is JsonArray -> asList()
    is JsonObject -> entrySet().map { it.value }
    else -> emptyList()
}
internal fun JsonElement?.text(): String? = (this as? JsonPrimitive)?.asString
internal fun JsonElement?.int(): Int? = text()?.toIntOrNull()
internal fun JsonObject.str(key: String, default: String = ""): String = get(key).text() ?: default
internal fun JsonObject.num(key: String, default: Int = 0): Int = get(key).int() ?: default
internal fun JsonObject.long(key: String, default: Long = 0): Long = get(key).text()?.toLongOrNull() ?: default
internal fun JsonObject.bool(key: String): Boolean = get(key).text() in setOf("true", "1")
internal fun JsonElement?.ids(): List<Int> = rows().mapNotNull {
    if (it is JsonObject) it["id"].int()?.let { id -> if (it.bool("negative")) -id else id } else it.int()
}
internal fun JsonObject.hasValue(name: String): Boolean = get(name)?.isJsonNull == false

internal fun readRecords(reader: JsonReader, projection: JsonProjection, accept: (JsonObject) -> Unit) {
    when (reader.peek()) {
        JsonToken.BEGIN_ARRAY -> {
            reader.beginArray()
            while (reader.hasNext()) accept(projection.read(reader).asJsonObject)
            reader.endArray()
        }
        JsonToken.BEGIN_OBJECT -> {
            reader.beginObject()
            while (reader.hasNext()) {
                reader.nextName()
                accept(projection.read(reader).asJsonObject)
            }
            reader.endObject()
        }
        else -> error("分片根节点必须是数组或对象")
    }
}

