package com.fgo.bond.core.data

import com.fgo.bond.core.model.*
import kotlinx.coroutines.*
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.serialization.json.Json
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import java.io.File
import java.io.IOException
import java.security.MessageDigest
import java.util.concurrent.TimeUnit

internal val wireJson = Json { ignoreUnknownKeys = true }
internal val shardKeys = setOf("constData", "baseFunctions", "baseSkills", "servants", "wiki.servants", "entities", "craftEssences",
    "mappingData", "mappingPatch", "wars", "questGroups", "questPhases", "questPhaseDetails", "events", "campaigns")

internal fun defaultHttpClient(): OkHttpClient = OkHttpClient.Builder()
    .callTimeout(45, TimeUnit.SECONDS).retryOnConnectionFailure(false).build()

internal suspend fun <T> OkHttpClient.read(url: okhttp3.HttpUrl, decode: (Response, () -> Unit) -> T): T = coroutineScope {
    val context = currentCoroutineContext()
    val call = newCall(Request.Builder().url(url).build())
    val canceller = launch(Dispatchers.IO, start = CoroutineStart.UNDISPATCHED) {
        try { awaitCancellation() } finally { call.cancel() }
    }
    try {
        withContext(Dispatchers.IO) {
            context.ensureActive()
            call.execute().use { decode(it) { context.ensureActive() } }
        }
    } catch (failure: IOException) {
        context.ensureActive()
        throw failure
    } finally {
        canceller.cancel()
    }
}

class ChaldeaSyncClient(private val http: OkHttpClient = defaultHttpClient()) {
    suspend fun freezeVersion(hosts: HostConfig): DataVersion {
        var last: Exception? = null
        for (host in listOf(hosts.dataPrimary, hosts.dataFallback).distinct()) {
            try {
                return http.read(host.toHttpUrl().newBuilder().addPathSegment("version.json").build()) { response, checkActive ->
                    if (!response.isSuccessful) throw IOException("清单请求失败（HTTP ${response.code}）")
                    val body = response.body ?: throw IOException("清单响应为空")
                    val bytes = SizeLimitedInputStream(body.byteStream(), 2 * MIB).readBytes()
                    checkActive()
                    wireJson.decodeFromString<DataVersion>(bytes.decodeToString()).also(::validate)
                }
            } catch (failure: CancellationException) {
                throw failure
            } catch (failure: Exception) {
                last = failure
            }
        }
        throw IOException("无法获取有效数据清单：${last?.message}", last)
    }

    private fun validate(version: DataVersion) {
        require(version.timestamp > 0 && version.files.isNotEmpty()) { "清单缺少版本或分片" }
        val entries = version.files.values.filter { it.key in shardKeys }
        require(entries.map { it.key }.toSet().containsAll(shardKeys)) { "清单缺少必需分片" }
        require(entries.distinctBy { it.filename }.size == entries.size) { "清单存在重复分片文件名" }
        for (entry in entries) {
            require(entry.filename.matches(Regex("[A-Za-z0-9][A-Za-z0-9._-]*"))) { "分片文件名无效" }
            require(expected(entry).isNotEmpty()) { "分片大小或哈希无效：${entry.filename}" }
        }
    }

    internal suspend fun fetchShards(version: DataVersion, hosts: HostConfig, staging: File, cache: File,
                                     progress: suspend (Int, Int) -> Unit): Map<String, File> = coroutineScope {
        val entries = version.files.values.filter { it.key in shardKeys }
        staging.mkdirs()
        cache.mkdirs()
        val concurrency = Semaphore(3)
        progress(0, entries.size)
        val downloads = entries.map { entry -> async(Dispatchers.IO) {
            concurrency.withPermit {
                val cached = File(cache, entry.filename)
                if (validCache(cached, entry)) cached else {
                    val destination = File(staging, entry.filename)
                    download(entry, hosts, destination)
                    destination
                }
            }
        } }
        val checked = downloads.mapIndexed { index, download ->
            download.await().also { progress(index + 1, entries.size) }
        }
        currentCoroutineContext().ensureActive()
        checked.associate { file ->
            currentCoroutineContext().ensureActive()
            file.name to if (file.parentFile == staging) File(cache, file.name).also { atomicMove(file, it) } else file
        }
    }

    private suspend fun validCache(file: File, entry: FileVersion): Boolean {
        if (!file.isFile || expected(entry).none { it.first == file.length() }) return false
        val context = currentCoroutineContext()
        val digest = MessageDigest.getInstance("MD5")
        var count = 0L
        file.inputStream().use { input ->
            val buffer = ByteArray(64 * 1024)
            while (true) {
                context.ensureActive()
                val read = input.read(buffer)
                if (read < 0) break
                count += read
                if (count > 32 * MIB) return false
                digest.update(buffer, 0, read)
            }
        }
        return matches(entry, count, digest.digest().hex())
    }

    private suspend fun download(entry: FileVersion, hosts: HostConfig, destination: File) {
        var last: Exception? = null
        for (host in listOf(hosts.dataPrimary, hosts.dataFallback).distinct()) {
            var bust = false
            var usedHashRetry = false
            var retries = 0
            while (true) {
                currentCoroutineContext().ensureActive()
                try {
                    val url = host.toHttpUrl().newBuilder().addPathSegment(entry.filename).apply {
                        if (bust) addQueryParameter("t", System.currentTimeMillis().toString())
                    }.build()
                    http.read(url) { response, checkActive ->
                        if (!response.isSuccessful) throw HttpFailure(response.code)
                        val body = response.body ?: throw IOException("分片响应为空")
                        if (body.contentLength() > 32 * MIB) throw SizeLimitExceeded(32 * MIB)
                        val digest = MessageDigest.getInstance("MD5")
                        var count = 0L
                        destination.outputStream().buffered().use { output ->
                            val input = SizeLimitedInputStream(body.byteStream(), 32 * MIB)
                            val buffer = ByteArray(64 * 1024)
                            while (true) {
                                checkActive()
                                val size = input.read(buffer)
                                if (size < 0) break
                                count += size
                                output.write(buffer, 0, size)
                                digest.update(buffer, 0, size)
                            }
                        }
                        checkActive()
                        if (!matches(entry, count, digest.digest().hex())) throw HashMismatch()
                    }
                    return
                } catch (failure: CancellationException) {
                    throw failure
                } catch (failure: Exception) {
                    destination.delete()
                    last = failure
                    if (failure is HashMismatch) {
                        if (usedHashRetry) break
                        usedHashRetry = true
                        bust = true
                    } else {
                        if (failure is SizeLimitExceeded || failure is HttpFailure && failure.code in 400..499 || retries == 2) break
                        retries++
                        bust = false
                    }
                }
            }
        }
        throw IOException("分片 ${entry.filename} 未通过冻结清单校验或下载失败：${last?.message}", last)
    }

    private fun expected(entry: FileVersion): List<Pair<Long, String>> =
        listOf(entry.size to entry.hash, entry.minSize to entry.minHash).filter { (size, hash) ->
            size in 1..32 * MIB && hash.matches(md5Pattern)
        }

    private fun matches(entry: FileVersion, size: Long, hash: String): Boolean =
        expected(entry).any { (length, prefix) -> size == length && hash.startsWith(prefix, ignoreCase = true) }

    private class HashMismatch : IOException("分片大小或 MD5 不匹配")
    private class HttpFailure(val code: Int) : IOException("HTTP $code")
}

private val md5Pattern = Regex("(?:[0-9a-fA-F]{6}|[0-9a-fA-F]{32})")
internal fun ByteArray.hex(): String = joinToString("") { (it.toInt() and 0xff).toString(16).padStart(2, '0') }
