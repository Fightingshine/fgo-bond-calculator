package com.fgo.bond.core.data

import com.fgo.bond.core.model.*
import com.google.gson.JsonObject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.decodeFromStream
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import java.io.File
import java.io.IOException
import java.util.UUID

class DefaultDatasetRepository internal constructor(
    private val store: RecoverableDatasetStore,
    private val http: OkHttpClient = defaultHttpClient()
) : DatasetRepository {
    constructor(directory: File, http: OkHttpClient = defaultHttpClient()) : this(RecoverableDatasetStore(directory), http)

    private val syncClient = ChaldeaSyncClient(http)
    private val compiler = ChaldeaDatasetCompiler()
    private val storeMutex = Mutex()
    private val state = MutableStateFlow<CompactBondDataset?>(null)
    override val dataset = state.asStateFlow()

    override suspend fun loadLocal(): CompactBondDataset? = withContext(Dispatchers.IO) {
        storeMutex.withLock {
            var local = store.load()
            if (local != null && local.dataset.compilerVersion < CURRENT_DATASET_COMPILER_VERSION) {
                val version = local.dataset.version
                val required = version.files.values.filter { it.key in shardKeys }
                val cachedFiles = required.associate { entry -> entry.filename to File(store.rawCache, entry.filename) }
                if (required.isNotEmpty() && cachedFiles.values.all { it.isFile }) {
                    try {
                        val rebuilt = compiler.compile(version, cachedFiles)
                        val prepared = store.prepare(rebuilt, UUID.randomUUID().toString())
                        withContext(NonCancellable) {
                            store.commit(prepared, local) { verified -> local = verified }
                            store.pruneSnapshots()
                        }
                    } catch (_: Exception) {
                        // Fall back to existing snapshot; next syncFromRemote will recompile cleanly.
                    }
                }
            }
            store.cleanup()
            local?.dataset.also { state.value = it }
        }
    }

    override fun syncFromRemote(hosts: HostConfig, forceFull: Boolean) = flow {
        if (!storeMutex.tryLock()) {
            emit(DatasetSyncProgress.AlreadyRunning)
            return@flow
        }
        val txId = UUID.randomUUID().toString()
        val staging = File(store.staging, txId)
        var prepared: RecoverableDatasetStore.Prepared? = null
        var committed = false
        try {
            emit(DatasetSyncProgress.CheckingVersion)
            val version = syncClient.freezeVersion(hosts)
            val old = store.load()
            if (state.value == null && old != null) state.value = old.dataset
            if (!forceFull && version == old?.dataset?.version && old.dataset.compilerVersion >= CURRENT_DATASET_COMPILER_VERSION) {
                emit(DatasetSyncProgress.Completed(old.dataset, changed = false))
                return@flow
            }
            val files = syncClient.fetchShards(version, hosts, staging, store.rawCache) { done, total ->
                emit(DatasetSyncProgress.Downloading(done, total))
            }
            emit(DatasetSyncProgress.Compiling)
            prepared = store.prepare(compiler.compile(version, files), txId)
            store.checkpoint(StoreCheckpoint.BEFORE_COMMIT)
            currentCoroutineContext().ensureActive()
            withContext(NonCancellable) {
                store.commit(prepared, old) { verified ->
                    state.value = verified.dataset
                    committed = true
                }
                store.pruneSnapshots()
            }
            store.checkpoint(StoreCheckpoint.AFTER_COMMIT)
            currentCoroutineContext().ensureActive()
            emit(DatasetSyncProgress.Completed(checkNotNull(state.value), changed = true))
        } catch (failure: CancellationException) {
            throw failure
        } catch (failure: Exception) {
            currentCoroutineContext().ensureActive()
            emit(DatasetSyncProgress.Error(failure.message ?: "数据同步失败"))
        } finally {
            withContext(NonCancellable) {
                if (!committed) prepared?.file?.delete()
                staging.deleteRecursively()
                storeMutex.unlock()
            }
        }
    }.flowOn(Dispatchers.IO)

    override suspend fun clearRawCache(): ClearCacheResult = withContext(Dispatchers.IO) {
        if (!storeMutex.tryLock()) return@withContext ClearCacheResult.BUSY
        try {
            if (!store.rawCache.deleteRecursively()) throw IOException("无法清理原始数据缓存")
            ClearCacheResult.CLEARED
        } finally {
            storeMutex.unlock()
        }
    }

    override suspend fun resolveQuestMetadata(questId: Int, hosts: HostConfig): QuestMetadataLookupResult {
        val local = state.value
        local?.questMetadata?.get(questId)?.let { return QuestMetadataLookupResult.Found(it, false) }
        val cache = File(store.questCache, "$questId.json")
        readCache<QuestMetadata>(cache)?.takeIf { it.id == questId }?.let { return QuestMetadataLookupResult.Found(it, false) }
        val result = fetchQuest(hosts, questId, null)
        return when (result) {
            is QuestResponse.Found -> {
                val metadata = remoteMetadata(result.row, local)
                writeCache(cache, wireJson.encodeToString(metadata))
                QuestMetadataLookupResult.Found(metadata, true)
            }
            is QuestResponse.Failed -> QuestMetadataLookupResult.NetworkError(result.message)
            QuestResponse.Absent -> QuestMetadataLookupResult.NotFound
        }
    }

    override suspend fun resolveQuestPhase(questId: Int, phase: Int, hosts: HostConfig): QuestPhaseLookupResult {
        val local = state.value
        val key = questPhaseKey(questId, phase)
        local?.questPhases?.get(key)?.let { return QuestPhaseLookupResult.Full(it, false) }
        val cache = File(store.questCache, "${questId}_$phase.json")
        readCache<QuestPhaseData>(cache)?.takeIf { it.id == questId && it.phase == phase && !it.isCustom }?.let {
            return QuestPhaseLookupResult.Full(it, false)
        }
        val result = fetchQuest(hosts, questId, phase)
        if (result is QuestResponse.Found) {
            val full = phase(result.row, local?.questMetadata?.get(questId) ?: remoteMetadata(result.row, local))
            writeCache(cache, wireJson.encodeToString(full))
            return QuestPhaseLookupResult.Full(full, true)
        }
        val error = (result as? QuestResponse.Failed)?.message
        local?.questPhaseSummaries?.get(key)?.let { return QuestPhaseLookupResult.SummaryOnly(it, error) }
        return if (error == null) QuestPhaseLookupResult.NotFound else QuestPhaseLookupResult.NetworkError(error)
    }

    override fun materializeCustomQuest(input: QuestInput.CustomBond): QuestPhaseData {
        require(input.baseBond >= 0) { "基础羁绊必须大于或等于 0" }
        return QuestPhaseData(id = 0, phase = 1, nameCn = "自定义羁绊", chapterNameCn = "", warId = 0,
            type = "free", afterClear = "repeatLast", bond = input.baseBond, openedAt = 0, closedAt = 0,
            questIndividuality = emptyList(), restrictions = emptyList(), isUseGrandBoard = input.isUseGrandBoard,
            grandBoardInitPos = emptyList(), logicEventId = 0, phases = listOf(1), phasesNoBattle = emptyList(), isCustom = true)
    }

    private fun remoteMetadata(row: JsonObject, local: CompactBondDataset?): QuestMetadata {
        val questId = row.num("id")
        val war = local?.wars?.get(row.num("warId"))
        val event = realWarEvent(war, local?.events.orEmpty())
            ?: local?.eventQuestGroups?.firstOrNull { it.eventId != 0 && questId in it.questIds }?.eventId ?: 0
        return metadata(row, war, logicEventId = event)
    }

    @OptIn(kotlinx.serialization.ExperimentalSerializationApi::class)
    private suspend inline fun <reified T> readCache(file: File): T? = withContext(Dispatchers.IO) {
        try {
            file.inputStream().use { wireJson.decodeFromStream<T>(SizeLimitedInputStream(it, 64 * MIB)) }
        } catch (_: IOException) { null } catch (_: IllegalArgumentException) { null }
    }

    private suspend fun writeCache(file: File, value: String) = withContext(Dispatchers.IO) {
        storeMutex.withLock {
            currentCoroutineContext().ensureActive()
            try { atomicWrite(file, value.toByteArray()) } catch (_: IOException) { /* Cache is optional. */ }
        }
    }

    private sealed interface QuestResponse {
        data class Found(val row: JsonObject) : QuestResponse
        data class Failed(val message: String) : QuestResponse
        data object Absent : QuestResponse
    }

    private suspend fun fetchQuest(hosts: HostConfig, id: Int, phase: Int?): QuestResponse {
        var error: String? = null
        for (host in listOf(hosts.atlasApiPrimary, hosts.atlasApiFallback).distinct()) {
            try {
                val url = host.toHttpUrl().newBuilder().addPathSegments("nice/JP/quest/$id").apply {
                    if (phase != null) addPathSegment(phase.toString())
                }.build()
                val row = http.read(url) { response, checkActive ->
                    if (response.code == 404) return@read null
                    if (!response.isSuccessful) throw IOException("关卡请求失败（HTTP ${response.code}）")
                    val body = response.body ?: throw IOException("关卡响应为空")
                    readJson(body.byteStream(), checkActive, questFields::read).asJsonObject.also {
                        if (it.num("id") != id || (phase != null && (it.num("phase") != phase || !it.hasValue("bond")))) {
                            throw IOException("关卡响应与请求不符")
                        }
                    }
                }
                if (row != null) return QuestResponse.Found(row)
            } catch (failure: CancellationException) {
                throw failure
            } catch (failure: Exception) {
                error = failure.message ?: "关卡请求失败"
            }
        }
        return error?.let { QuestResponse.Failed(it) } ?: QuestResponse.Absent
    }
}
