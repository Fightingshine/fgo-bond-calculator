package com.fgo.bond.core.data

import com.fgo.bond.core.model.CompactBondDataset
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.decodeFromStream
import kotlinx.serialization.json.encodeToStream
import java.io.File
import java.io.FileOutputStream
import java.io.FilterInputStream
import java.io.FilterOutputStream
import java.io.IOException
import java.security.DigestInputStream
import java.security.MessageDigest
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream

@Serializable
internal data class DatasetPointer(
    val generation: Long,
    val versionTimestamp: Long,
    val snapshotFile: String,
    val sha256: String,
    val byteLength: Long
)

internal enum class StoreCheckpoint { BEFORE_COMMIT, BEFORE_REPLACE, AFTER_REPLACE, BEFORE_RESTORE, AFTER_COMMIT }

@OptIn(ExperimentalSerializationApi::class)
internal class RecoverableDatasetStore(
    private val root: File,
    val checkpoint: (StoreCheckpoint) -> Unit = {}
) {
    private val pointers = File(root, "datasets")
    private val active = File(pointers, "active_dataset.json")
    private val previous = File(pointers, "active_dataset.prev.json")
    private val snapshots = File(root, "snapshots")
    val rawCache = File(root, "raw_cache")
    val staging = File(root, "raw_staging")
    val questCache = File(root, "quest_cache")

    data class Loaded(val pointer: DatasetPointer, val dataset: CompactBondDataset)
    data class Prepared(val timestamp: Long, val file: File, val sha256: String)

    suspend fun load(): Loaded? {
        val context = currentCoroutineContext()
        val checkActive = { context.ensureActive() }
        return readIfValid(active, checkActive) ?: readIfValid(previous, checkActive)
    }

    suspend fun prepare(dataset: CompactBondDataset, txId: String): Prepared {
        val context = currentCoroutineContext()
        snapshots.mkdirs()
        val name = "bond_dataset_${dataset.version.timestamp}_$txId.json.gz"
        val temporary = File(snapshots, "$name.tmp")
        val file = File(snapshots, name)
        try {
            FileOutputStream(temporary).use { output ->
                val checked = object : FilterOutputStream(output) {
                    override fun write(b: Int) { context.ensureActive(); out.write(b) }
                    override fun write(b: ByteArray, off: Int, len: Int) { context.ensureActive(); out.write(b, off, len) }
                }
                GZIPOutputStream(checked).use { gzip ->
                    wireJson.encodeToStream(dataset, gzip)
                    gzip.finish()
                    gzip.flush()
                    output.fd.sync()
                }
            }
            val sha = digest(temporary) { context.ensureActive() }
            context.ensureActive()
            atomicMove(temporary, file)
            return Prepared(dataset.version.timestamp, file, sha)
        } finally {
            temporary.delete()
        }
    }

    fun commit(prepared: Prepared, current: Loaded?, publish: (Loaded) -> Unit) {
        checkpoint(StoreCheckpoint.BEFORE_REPLACE)
        if (current != null) writePointer(previous, current.pointer)
        val pointer = DatasetPointer((current?.pointer?.generation ?: 0) + 1, prepared.timestamp,
            prepared.file.name, prepared.sha256, prepared.file.length())
        writePointer(active, pointer)
        val verified = try {
            checkpoint(StoreCheckpoint.AFTER_REPLACE)
            read(active).also { if (it.pointer != pointer) throw IOException("快照主指针回读不一致") }
        } catch (failure: Exception) {
            try {
                checkpoint(StoreCheckpoint.BEFORE_RESTORE)
                if (current == null) deleteActive() else atomicWrite(active, previous.readBytes())
            } catch (restoreFailure: Exception) {
                failure.addSuppressed(restoreFailure)
                try { deleteActive() } catch (invalidate: Exception) { failure.addSuppressed(invalidate) }
            }
            throw IOException("新快照回读校验失败", failure)
        }
        publish(verified)
    }

    fun cleanup() {
        staging.deleteRecursively()
        for (directory in listOf(pointers, snapshots, questCache)) {
            directory.listFiles()?.filter { it.isFile && it.name.endsWith(".tmp") }?.forEach { it.delete() }
        }
        pruneSnapshots()
    }

    fun pruneSnapshots() {
        val retained = listOfNotNull(pointerIfReadable(active)?.snapshotFile, pointerIfReadable(previous)?.snapshotFile).toSet()
        snapshots.listFiles()?.filter { it.isFile && it.name.matches(snapshotName) && it.name !in retained }?.forEach { it.delete() }
    }

    private fun deleteActive() {
        if (active.exists() && !active.delete()) throw IOException("无法使损坏的快照主指针失效")
    }

    private fun writePointer(file: File, pointer: DatasetPointer) = atomicWrite(file, wireJson.encodeToString(pointer).toByteArray())

    private fun pointer(file: File): DatasetPointer {
        val text = file.inputStream().use { SizeLimitedInputStream(it, 16 * 1024).readBytes().decodeToString() }
        return wireJson.decodeFromString<DatasetPointer>(text).also {
            require(it.snapshotFile.matches(snapshotName) && it.sha256.matches(Regex("[0-9a-f]{64}")) &&
                it.byteLength > 0 && it.generation > 0 && it.versionTimestamp > 0) { "快照指针无效" }
        }
    }

    private fun pointerIfReadable(file: File): DatasetPointer? = try { pointer(file) } catch (_: Exception) { null }

    private fun readIfValid(pointerFile: File, checkActive: () -> Unit): Loaded? = try {
        read(pointerFile, checkActive)
    } catch (failure: Exception) {
        checkActive()
        if (failure is kotlinx.coroutines.CancellationException) throw failure
        null
    }

    private fun read(pointerFile: File, checkActive: () -> Unit = {}): Loaded {
        val pointer = pointer(pointerFile)
        val file = File(snapshots, pointer.snapshotFile)
        if (file.length() != pointer.byteLength || digest(file, checkActive) != pointer.sha256) {
            throw IOException("快照长度或 SHA-256 校验失败")
        }
        val dataset = GZIPInputStream(file.inputStream().buffered()).use { gzip ->
            val checked = object : FilterInputStream(gzip) {
                override fun read(): Int { checkActive(); return super.read() }
                override fun read(b: ByteArray, off: Int, len: Int): Int { checkActive(); return super.read(b, off, len) }
            }
            val input = SizeLimitedInputStream(checked, 64 * MIB)
            wireJson.decodeFromStream<CompactBondDataset>(input)
        }
        if (dataset.version.timestamp != pointer.versionTimestamp) throw IOException("快照版本与主指针不一致")
        return Loaded(pointer, dataset)
    }

    private fun digest(file: File, checkActive: () -> Unit): String {
        val sha = MessageDigest.getInstance("SHA-256")
        DigestInputStream(file.inputStream(), sha).use { input ->
            val bytes = ByteArray(64 * 1024)
            while (true) {
                checkActive()
                if (input.read(bytes) < 0) break
            }
        }
        return sha.digest().hex()
    }

    private companion object {
        val snapshotName = Regex("bond_dataset_[0-9]+_[a-f0-9-]+\\.json\\.gz")
    }
}
