package com.fgo.bond.core.sniff

import com.fgo.bond.core.data.atomicWrite
import com.fgo.bond.core.model.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.io.IOException

class DefaultAccountRepository(directory: File) : AccountRepository {
    private val file = File(directory, "account_profile.json")
    private val mutex = Mutex()
    private val state = MutableStateFlow<UserAccountProfile?>(null)
    override val account = state.asStateFlow()
    private val json = Json { ignoreUnknownKeys = true }

    override suspend fun loadLocal(): UserAccountProfile? = withContext(Dispatchers.IO) {
        mutex.withLock { readProfile().also { state.value = it } }
    }

    override fun previewTopLogin(rawBytes: ByteArray, dataset: CompactBondDataset, options: TopLoginImportOptions): Result<TopLoginPreview> =
        runCatching { TopLoginAccountExtractor.extract(TopLoginDecoder.decode(rawBytes), dataset, options) }

    override suspend fun commitImport(preview: TopLoginPreview, dataset: CompactBondDataset, allowAccountSwitch: Boolean,
                                      applyMasterCost: Boolean): AccountCommitResult = withContext(Dispatchers.IO) {
        mutex.withLock {
            if (!preview.hasUserGame) return@withLock AccountCommitResult.Rejected("缺少 userGame 账号资料")
            if (!preview.canCommit) return@withLock AccountCommitResult.Rejected("缺少从者与图鉴数据表")
            if (preview.friendCode.isBlank()) return@withLock AccountCommitResult.Rejected("缺少好友码")
            try {
                val existing = state.value ?: readProfile()
                if (existing != null && existing.friendCode != preview.friendCode && !allowAccountSwitch) {
                    return@withLock AccountCommitResult.RequiresSwitchConfirmation(existing.friendCode, preview.friendCode)
                }
                val cost = if (applyMasterCost) dataset.userLevel[preview.profile.masterLevel] else null
                val bytes = json.encodeToString(preview.profile).toByteArray()
                currentCoroutineContext().ensureActive()
                withContext(NonCancellable) {
                    atomicWrite(file, bytes)
                    state.value = preview.profile
                    AccountCommitResult.Committed(preview.profile, cost)
                }
            } catch (_: IOException) {
                AccountCommitResult.Rejected("无法读写账号资料")
            } catch (_: kotlinx.serialization.SerializationException) {
                AccountCommitResult.Rejected("本地账号资料格式无效")
            }
        }
    }

    private fun readProfile(): UserAccountProfile? = if (file.exists()) json.decodeFromString(file.readText()) else null
}
