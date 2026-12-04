package com.fgo.bond.core.data

import java.io.File
import java.io.FileOutputStream
import java.io.FilterInputStream
import java.io.IOException
import java.io.InputStream
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.StandardCopyOption

internal const val MIB = 1024L * 1024

internal class SizeLimitedInputStream(input: InputStream, private val limit: Long) : FilterInputStream(input) {
    private var count = 0L
    override fun read(): Int = super.read().also { if (it >= 0) consumed(1) }
    override fun read(bytes: ByteArray, offset: Int, length: Int): Int =
        super.read(bytes, offset, minOf(length.toLong(), limit - count + 1).toInt()).also { if (it > 0) consumed(it) }

    private fun consumed(size: Int) {
        count += size
        if (count > limit) throw SizeLimitExceeded(limit)
    }
}

internal class SizeLimitExceeded(limit: Long) : IOException("数据超过大小上限：$limit 字节")

internal fun atomicMove(source: File, target: File) {
    try {
        Files.move(source.toPath(), target.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
    } catch (_: AtomicMoveNotSupportedException) {
        Files.move(source.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING)
    }
}

internal fun atomicWrite(target: File, bytes: ByteArray) {
    target.parentFile.mkdirs()
    val temporary = File.createTempFile(target.name, ".tmp", target.parentFile)
    try {
        FileOutputStream(temporary).use { output ->
            output.write(bytes)
            output.fd.sync()
        }
        atomicMove(temporary, target)
    } finally {
        temporary.delete()
    }
}
