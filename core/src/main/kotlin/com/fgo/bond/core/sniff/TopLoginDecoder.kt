package com.fgo.bond.core.sniff

import com.fgo.bond.core.data.MIB
import com.fgo.bond.core.data.SizeLimitExceeded
import com.fgo.bond.core.data.SizeLimitedInputStream
import kotlinx.serialization.json.*
import java.io.InputStream
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.nio.ByteBuffer
import java.util.Base64
import java.util.zip.GZIPInputStream
import java.util.zip.Inflater
import java.util.zip.InflaterInputStream

sealed class TopLoginParseException(message: String, cause: Throwable? = null) : IllegalArgumentException(message, cause) {
    class PayloadTooLarge : TopLoginParseException("抓包原文超过 64 MB 或解压内容超过 128 MB")
    class InvalidResponse(cause: Throwable? = null) : TopLoginParseException("请导出已解密且登录成功的 toplogin 响应体", cause)
}

class DecodedTopLogin internal constructor(internal val tables: Map<String, List<JsonObject>>)

object TopLoginDecoder {
    private val primaryKeys = mapOf(
        "userGame" to "userId", "userSvt" to "id", "userSvtStorage" to "id",
        "userSvtCollection" to "svtId", "userSvtGrand" to "grandGraphId", "globalUser" to "userId"
    )

    fun decode(rawBytes: ByteArray): DecodedTopLogin {
        if (rawBytes.size > 64 * MIB) throw TopLoginParseException.PayloadTooLarge()
        return try {
            var text = utf8(unpack(rawBytes)).trim().removePrefix("\uFEFF").trimStart()
            if (text.startsWith("ey")) {
                val encoded = decodePercent(text)
                val decoder = if ('-' in encoded || '_' in encoded) Base64.getUrlDecoder() else Base64.getDecoder()
                text = utf8(decoder.decode(encoded))
            }
            val root = Json.parseToJsonElement(text) as? JsonObject ?: throw TopLoginParseException.InvalidResponse()
            if (root["response"].asArray().orEmpty().none {
                    it is JsonObject && it.text("nid") == "login" && it.text("resCode") in setOf("0", "00")
                }) throw TopLoginParseException.InvalidResponse()
            DecodedTopLogin(merge(root["cache"] as? JsonObject))
        } catch (failure: TopLoginParseException) {
            throw failure
        } catch (_: SizeLimitExceeded) {
            throw TopLoginParseException.PayloadTooLarge()
        } catch (failure: Exception) {
            throw TopLoginParseException.InvalidResponse(failure)
        }
    }

    private fun utf8(bytes: ByteArray): String = Charsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(bytes)).toString()

    private fun unpack(bytes: ByteArray): ByteArray {
        fun byte(index: Int) = bytes.getOrNull(index)?.toInt()?.and(0xff)
        val gzip = byte(0) == 0x1f && byte(1) == 0x8b
        val zlib = byte(0) == 0x78 && byte(1) in setOf(0x01, 0x5e, 0x9c, 0xda)
        val bom = byte(0) == 0xef && byte(1) == 0xbb && byte(2) == 0xbf
        var offset = if (bom) 3 else 0
        while (byte(offset) in setOf(9, 10, 13, 32)) offset++
        val plain = byte(offset) == '{'.code || (byte(offset) == 'e'.code && byte(offset + 1) == 'y'.code)
        if (!gzip && !zlib && plain) return bytes
        if (gzip) return GZIPInputStream(bytes.inputStream()).use { readBounded(it) }
        val inflater = Inflater(!zlib)
        return try {
            InflaterInputStream(bytes.inputStream(), inflater).use { readBounded(it) }
        } finally {
            inflater.end()
        }
    }

    private fun readBounded(input: InputStream): ByteArray {
        val temporary = Files.createTempFile("toplogin-decoded-", ".tmp")
        try {
            Files.newOutputStream(temporary).use { output ->
                SizeLimitedInputStream(input, 128 * MIB).use { bounded ->
                    val buffer = ByteArray(64 * 1024)
                    while (true) {
                        val read = bounded.read(buffer)
                        if (read < 0) break
                        output.write(buffer, 0, read)
                    }
                }
            }
            return Files.readAllBytes(temporary)
        } finally {
            Files.deleteIfExists(temporary)
        }
    }

    private fun decodePercent(text: String): String = buildString(text.length) {
        var index = 0
        while (index < text.length) {
            val high = text.getOrNull(index + 1)?.digitToIntOrNull(16)
            val low = text.getOrNull(index + 2)?.digitToIntOrNull(16)
            if (text[index] == '%' && high != null && low != null) {
                append((high * 16 + low).toChar())
                index += 3
            } else append(text[index++])
        }
    }

    private fun merge(cache: JsonObject?): Map<String, List<JsonObject>> {
        val tables = mutableMapOf<String, LinkedHashMap<String, JsonObject>>()
        for (operation in listOf("deleted", "updated", "replaced")) {
            val stage = cache?.get(operation) as? JsonObject ?: continue
            for ((name, key) in primaryKeys) {
                val rows = stage[name].asArray() ?: continue
                val table = tables.getOrPut(name) { linkedMapOf() }
                if (operation == "replaced") table.clear()
                for ((index, element) in rows.withIndex()) {
                    val row = element as? JsonObject ?: continue
                    val rawKey = row.text(key)
                    val id = rawKey?.toLongOrNull()?.toString() ?: rawKey
                        ?: if (name == "userGame" || name == "globalUser") "row:$index" else continue
                    if (operation == "deleted") table.remove(id) else table[id] = row
                }
            }
        }
        return tables.mapValues { it.value.values.toList() }
    }
}

internal fun JsonElement?.asArray(): JsonArray? = when (this) {
    is JsonArray -> this
    is JsonPrimitive -> if (isString && content.trimStart().startsWith('[')) {
        Json.parseToJsonElement(content) as? JsonArray
    } else null
    else -> null
}

internal fun JsonObject.text(key: String): String? = (this[key] as? JsonPrimitive)?.contentOrNull
internal fun JsonObject.number(key: String): Int = text(key)?.toIntOrNull() ?: 0
internal fun JsonObject.long(key: String): Long = text(key)?.toLongOrNull() ?: 0

