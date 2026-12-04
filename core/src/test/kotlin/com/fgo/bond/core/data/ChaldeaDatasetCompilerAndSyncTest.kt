package com.fgo.bond.core.data

import com.fgo.bond.core.model.*
import com.fgo.bond.core.rules.BondEffectExtractor
import com.fgo.bond.core.rules.BondReleaseRules
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.toList
import kotlinx.serialization.encodeToString
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File
import java.lang.management.ManagementFactory
import java.lang.management.MemoryType
import java.security.MessageDigest
import java.util.Collections
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import java.util.zip.GZIPOutputStream

class ChaldeaDatasetCompilerAndSyncTest {
    @TempDir lateinit var directory: File

    private class Fixture(replacements: Map<String, String> = emptyMap(), val timestamp: Long = 100) {
        val files = shardKeys.associate { key ->
            val name = if (key == "mappingData") "mappingData.1.json" else "$key.json"
            name to replacements.getOrDefault(key, if (key in setOf("mappingData", "mappingPatch", "constData")) "{}" else "[]")
        }
        val version = DataVersion(timestamp, files = shardKeys.associate { key ->
            val name = if (key == "mappingData") "mappingData.1.json" else "$key.json"
            val body = files.getValue(name).toByteArray()
            name to FileVersion(key, name, body.size.toLong(), MessageDigest.getInstance("MD5").digest(body).hex().take(6))
        })

        fun serve(request: RecordedRequest): MockResponse = when (val path = request.requestUrl?.encodedPath?.removePrefix("/")) {
            "version.json" -> MockResponse().setBody(wireJson.encodeToString(version))
            in files -> MockResponse().setBody(files.getValue(path!!))
            else -> MockResponse().setResponseCode(404)
        }

        fun write(folder: File): Map<String, File> = files.mapValues { (name, content) -> File(folder, name).apply { writeText(content) } }
    }

    private fun MockWebServer.serveWith(handler: (RecordedRequest) -> MockResponse) {
        dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse = handler(request)
        }
    }

    private fun hosts(primary: MockWebServer, fallback: MockWebServer = primary): HostConfig = HostConfig(
        primary.url("/").toString(), fallback.url("/").toString(), primary.url("/").toString(), fallback.url("/").toString()
    )

    private suspend fun DefaultDatasetRepository.sync(hosts: HostConfig, force: Boolean = false): DatasetSyncProgress =
        syncFromRemote(hosts, force).toList().last()

    private fun pointer(previous: Boolean = false) = File(directory,
        "datasets/active_dataset${if (previous) ".prev" else ""}.json")

    private fun readPointer(previous: Boolean = false): DatasetPointer = wireJson.decodeFromString(pointer(previous).readText())
    private fun stagingEmpty(): Boolean = File(directory, "raw_staging").list().isNullOrEmpty()

    @Test fun `first sync incremental skip force full and advancing generations preserve two snapshots`() = runBlocking {
        MockWebServer().use { server ->
            var fixture = Fixture()
            server.serveWith { fixture.serve(it) }
            val config = hosts(server)
            val repository = DefaultDatasetRepository(directory)
            assertEquals(ClearCacheResult.CLEARED, repository.clearRawCache())
            assertTrue((repository.sync(config) as DatasetSyncProgress.Completed).changed)
            assertEquals(shardKeys.size + 1, server.requestCount)
            val initial = readPointer()
            assertTrue(stagingEmpty())
            assertFalse((repository.sync(config) as DatasetSyncProgress.Completed).changed)
            assertEquals(shardKeys.size + 2, server.requestCount)
            assertTrue((repository.sync(config, true) as DatasetSyncProgress.Completed).changed)
            assertEquals(shardKeys.size + 3, server.requestCount)
            val forced = readPointer()
            assertEquals(initial.generation + 1, forced.generation)
            assertNotEquals(initial.snapshotFile, forced.snapshotFile)
            assertEquals(initial, readPointer(true))
            fixture = Fixture(mapOf("entities" to """[{"id":3,"name":"New"}]"""), timestamp = 101)
            assertTrue((repository.sync(config) as DatasetSyncProgress.Completed).changed)
            assertEquals(shardKeys.size + 5, server.requestCount)
            assertEquals(forced, readPointer(true))
            assertEquals(setOf(forced.snapshotFile, readPointer().snapshotFile), File(directory, "snapshots").list()?.toSet())
            assertEquals("New", repository.dataset.value?.entities?.get(3)?.name)
            assertEquals(ClearCacheResult.CLEARED, repository.clearRawCache())
            assertFalse(File(directory, "raw_cache").exists())
            assertEquals(repository.dataset.value, DefaultDatasetRepository(directory).loadLocal())
        }
    }

    @Test fun `fallback uses frozen manifest and never asks fallback for an alternate manifest`() = runBlocking {
        MockWebServer().use { primary -> MockWebServer().use { fallback ->
            val fixture = Fixture()
            val paths = Collections.synchronizedList(mutableListOf<String>())
            primary.serveWith { request -> when (request.requestUrl?.encodedPath) {
                "/entities.json" -> MockResponse().setResponseCode(503)
                else -> fixture.serve(request)
            } }
            fallback.serveWith { request ->
                paths.add(request.path.orEmpty())
                fixture.serve(request)
            }
            val repository = DefaultDatasetRepository(directory)
            assertInstanceOf(DatasetSyncProgress.Completed::class.java, repository.sync(hosts(primary, fallback)))
            assertEquals(listOf("/entities.json"), paths)
            assertEquals(shardKeys.size + 3, primary.requestCount)
        } }
    }

    @Test fun `hash mismatch retries with cache buster and rejects bytes from a different mirror manifest`() = runBlocking {
        MockWebServer().use { primary -> MockWebServer().use { fallback ->
            val fixture = Fixture()
            val bad = Fixture(mapOf("entities" to "{}"), 200)
            val badPaths = Collections.synchronizedList(mutableListOf<String>())
            primary.serveWith { request -> if (request.requestUrl?.encodedPath == "/entities.json") {
                badPaths.add(request.path.orEmpty()); MockResponse().setBody("{}")
            } else fixture.serve(request) }
            fallback.serveWith { request -> badPaths.add(request.path.orEmpty()); bad.serve(request) }
            val repository = DefaultDatasetRepository(directory)
            assertInstanceOf(DatasetSyncProgress.Error::class.java, repository.sync(hosts(primary, fallback)))
            assertEquals(4, badPaths.size)
            assertEquals(2, badPaths.count { it.startsWith("/entities.json?t=") })
            assertTrue(badPaths.all { it.startsWith("/entities.json") })
            assertFalse(pointer().exists())
            assertTrue(stagingEmpty())
        } }
    }

    @Test fun `min variant and primary version fallback are accepted with size and hash pairing`() = runBlocking {
        MockWebServer().use { primary -> MockWebServer().use { fallback ->
            val fixture = Fixture()
            val entry = fixture.version.files.getValue("entities.json")
            val alternative = "[ ]"
            val version = fixture.version.copy(files = fixture.version.files + (entry.filename to entry.copy(minSize = alternative.length.toLong(),
                minHash = MessageDigest.getInstance("MD5").digest(alternative.toByteArray()).hex())))
            primary.serveWith { MockResponse().setResponseCode(404) }
            fallback.serveWith { request -> when (request.path) {
                "/version.json" -> MockResponse().setBody(wireJson.encodeToString(version))
                "/entities.json" -> MockResponse().setBody(alternative)
                else -> fixture.serve(request)
            } }
            assertInstanceOf(DatasetSyncProgress.Completed::class.java, DefaultDatasetRepository(directory).sync(hosts(primary, fallback)))
            assertEquals(alternative, File(directory, "raw_cache/entities.json").readText())
        } }
    }

    @Test fun `at most three downloads run and concurrent sync and cache clear return busy`() = runBlocking {
        MockWebServer().use { server ->
            val fixture = Fixture()
            val inFlight = AtomicInteger()
            val peak = AtomicInteger()
            val three = CountDownLatch(3)
            val release = CountDownLatch(1)
            server.serveWith { request ->
                if (request.path == "/version.json") fixture.serve(request) else {
                    val count = inFlight.incrementAndGet()
                    peak.accumulateAndGet(count, ::maxOf)
                    three.countDown()
                    try { release.await(8, TimeUnit.SECONDS); fixture.serve(request) } finally { inFlight.decrementAndGet() }
                }
            }
            val repo = DefaultDatasetRepository(directory)
            val config = hosts(server)
            val running = async { repo.sync(config) }
            try {
                assertTrue(withContext(Dispatchers.IO) { three.await(5, TimeUnit.SECONDS) })
                assertEquals(DatasetSyncProgress.AlreadyRunning, repo.sync(config))
                assertEquals(ClearCacheResult.BUSY, repo.clearRawCache())
                assertTrue(File(directory, "raw_staging").list()?.isNotEmpty() == true)
            } finally { release.countDown() }
            assertInstanceOf(DatasetSyncProgress.Completed::class.java, running.await())
            assertEquals(3, peak.get())
            assertTrue(stagingEmpty())
        }
    }

    @Test fun `cancelling an in flight HTTP body stops the transaction and cleans staging`() = runBlocking {
        MockWebServer().use { server ->
            val fixture = Fixture()
            val downloading = CountDownLatch(1)
            server.serveWith { request ->
                if (request.path != "/version.json") {
                    downloading.countDown()
                    fixture.serve(request).setBodyDelay(2, TimeUnit.SECONDS)
                } else fixture.serve(request)
            }
            val repo = DefaultDatasetRepository(directory)
            val running = launch { repo.sync(hosts(server)) }
            assertTrue(withContext(Dispatchers.IO) { downloading.await(5, TimeUnit.SECONDS) })
            withTimeout(3000) { running.cancelAndJoin() }
            assertTrue(stagingEmpty())
            assertNull(repo.dataset.value)
            assertFalse(pointer().exists())
            assertEquals(ClearCacheResult.CLEARED, repo.clearRawCache())
        }
    }

    @Test fun `cancellation before commit removes the prepared snapshot and preserves the old pointers`() =
        checkCancellation(StoreCheckpoint.BEFORE_COMMIT, false)

    @Test fun `cancellation after pointer replacement still reads verifies and publishes new generation`() =
        checkCancellation(StoreCheckpoint.AFTER_REPLACE, true)

    @Test fun `cancellation after the commit keeps the published generation`() =
        checkCancellation(StoreCheckpoint.AFTER_COMMIT, true)

    private fun checkCancellation(at: StoreCheckpoint, expectedNew: Boolean) = runBlocking {
        MockWebServer().use { server ->
            var running: Job? = null
            val repo = DefaultDatasetRepository(RecoverableDatasetStore(directory) { if (it == at) running?.cancel() })
            var fixture = Fixture()
            server.serveWith { fixture.serve(it) }
            val config = hosts(server)
            assertInstanceOf(DatasetSyncProgress.Completed::class.java, repo.sync(config))
            val old = readPointer()
            fixture = Fixture(timestamp = 200)
            running = launch(start = CoroutineStart.LAZY) { repo.sync(config) }
            running.start()
            running.join()
            assertTrue(running.isCancelled)
            val expected = if (expectedNew) 200L else 100L
            assertEquals(expected, repo.dataset.value?.version?.timestamp)
            assertEquals(expected, DefaultDatasetRepository(directory).loadLocal()?.version?.timestamp)
            assertEquals(expected, readPointer().versionTimestamp)
            assertEquals(if (expectedNew) old else null, pointer(true).takeIf { it.exists() }?.let { readPointer(true) })
            assertEquals(if (expectedNew) 2 else 1, File(directory, "snapshots").list()?.size)
            assertTrue(stagingEmpty())
        }
    }

    @Test fun `commit readback failure restores the previous pointer`() = checkRollback(false)
    @Test fun `restore failure invalidates broken active pointer so restart falls back`() = checkRollback(true)

    private fun checkRollback(failRestore: Boolean) = runBlocking {
        MockWebServer().use { server ->
            var corrupt = false
            val repo = DefaultDatasetRepository(RecoverableDatasetStore(directory) { checkpoint ->
                if (corrupt && checkpoint == StoreCheckpoint.AFTER_REPLACE) {
                    val new = readPointer()
                    val file = File(directory, "snapshots/${new.snapshotFile}")
                    val bytes = file.readBytes()
                    bytes[bytes.lastIndex] = (bytes.last().toInt() xor 0xff).toByte()
                    file.writeBytes(bytes) // Same byte length, different SHA-256.
                }
                if (corrupt && failRestore && checkpoint == StoreCheckpoint.BEFORE_RESTORE) error("注入回写故障")
            })
            var fixture = Fixture()
            server.serveWith { fixture.serve(it) }
            val config = hosts(server)
            assertInstanceOf(DatasetSyncProgress.Completed::class.java, repo.sync(config))
            val old = readPointer()
            val state = repo.dataset.value
            corrupt = true
            fixture = Fixture(timestamp = 200)
            assertInstanceOf(DatasetSyncProgress.Error::class.java, repo.sync(config))
            assertSame(state, repo.dataset.value)
            if (failRestore) assertFalse(pointer().exists()) else assertEquals(old, readPointer())
            assertEquals(old, readPointer(true))
            assertEquals(state, DefaultDatasetRepository(directory).loadLocal())
            assertTrue(stagingEmpty())
        }
    }

    @Test fun `startup recovers broken main pointer and scrubs abandoned temporary files`() = runBlocking {
        MockWebServer().use { server ->
            var fixture = Fixture()
            server.serveWith { fixture.serve(it) }
            val repo = DefaultDatasetRepository(directory)
            repo.sync(hosts(server))
            fixture = Fixture(timestamp = 101)
            repo.sync(hosts(server))
            pointer().writeText("{")
            val abandoned = File(directory, "raw_staging/abandoned/blob").apply { parentFile.mkdirs(); writeText("tmp") }
            val temp = File(directory, "snapshots/abandoned.tmp").apply { writeText("tmp") }
            assertEquals(100L, DefaultDatasetRepository(directory).loadLocal()?.version?.timestamp)
            assertFalse(abandoned.exists())
            assertFalse(temp.exists())
        }
    }

    @Test fun `quest lookup prioritizes built in then cache then domestic and international and drops to summary`() = runBlocking {
        MockWebServer().use { primary -> MockWebServer().use { fallback ->
            val fixture = Fixture(mapOf(
                "wars" to """[{"id":10,"name":"Chapter","spots":[{"quests":[{"id":11,"name":"Local","phases":[1,2],"phasesNoBattle":[2]}]}]}]""",
                "questPhases" to """[{"id":11,"phase":1,"bond":42}]""",
                "questPhaseDetails" to """[{"questId":12,"phase":1,"bond":333}]"""))
            primary.serveWith { request -> when (request.path) {
                "/nice/JP/quest/12/1", "/nice/JP/quest/16/1" -> MockResponse().setResponseCode(503)
                "/nice/JP/quest/13" -> MockResponse().setBody("""{"id":13,"name":"Domestic","phases":[1,2],"phasesNoBattle":[1]}""")
                "/nice/JP/quest/14/1" -> MockResponse().setBody("""{"id":14,"phase":2,"bond":1}""")
                else -> fixture.serve(request)
            } }
            fallback.serveWith { request -> when (request.path) {
                "/nice/JP/quest/14/1" -> MockResponse().setBody("""{"id":14,"phase":1,"name":"International","bond":888,"phases":[1]}""")
                "/nice/JP/quest/17" -> MockResponse().setBody("""{"id":17,"name":"International","phases":[1]}""")
                else -> MockResponse().setResponseCode(404)
            } }
            val config = hosts(primary, fallback)
            val repo = DefaultDatasetRepository(directory)
            assertInstanceOf(DatasetSyncProgress.Completed::class.java, repo.sync(config))
            val before = primary.requestCount
            assertEquals(listOf(2), (repo.resolveQuestMetadata(11, config) as QuestMetadataLookupResult.Found).metadata.phasesNoBattle)
            assertEquals(42, (repo.resolveQuestPhase(11, 1, config) as QuestPhaseLookupResult.Full).questPhase.bond)
            assertEquals(before, primary.requestCount)
            assertTrue((repo.resolveQuestMetadata(13, config) as QuestMetadataLookupResult.Found).fromRemote)
            assertTrue((repo.resolveQuestMetadata(17, config) as QuestMetadataLookupResult.Found).fromRemote)
            val full = repo.resolveQuestPhase(14, 1, config) as QuestPhaseLookupResult.Full
            assertTrue(full.fromRemote)
            assertEquals(888, full.questPhase.bond)
            val reopened = DefaultDatasetRepository(directory).apply { loadLocal() }
            assertEquals(full.copy(fromRemote = false), reopened.resolveQuestPhase(14, 1, HostConfig()))
            assertFalse((reopened.resolveQuestMetadata(13, HostConfig()) as QuestMetadataLookupResult.Found).fromRemote)
            val summary = reopened.resolveQuestPhase(12, 1, config) as QuestPhaseLookupResult.SummaryOnly
            assertEquals(333, summary.summary.bond)
            assertNotNull(summary.networkError)
            assertEquals(QuestPhaseLookupResult.NotFound, reopened.resolveQuestPhase(15, 1, config))
            assertInstanceOf(QuestPhaseLookupResult.NetworkError::class.java, reopened.resolveQuestPhase(16, 1, config))
            assertEquals(QuestMetadataLookupResult.NotFound, reopened.resolveQuestMetadata(15, config))
        } }
    }

    @Test fun `custom bond fully materializes all phase fields and rejects negative bond`() {
        val repo = DefaultDatasetRepository(directory)
        assertEquals(QuestPhaseData(0, 1, "自定义羁绊", "", 0, "free", "repeatLast", 999, 0, 0, emptyList(), emptyList(), true,
            emptyList(), 0, listOf(1), emptyList(), true), repo.materializeCustomQuest(QuestInput.CustomBond(999, true)))
        assertEquals(0, repo.materializeCustomQuest(QuestInput.CustomBond(0)).bond)
        assertThrows(IllegalArgumentException::class.java) { repo.materializeCustomQuest(QuestInput.CustomBond(-1)) }
    }

    @Test fun `compiler preserves complete inline fields and overwrites partial fields from base records`() = runBlocking {
        val fixture = Fixture(mapOf(
            "baseFunctions" to """[{"funcId":1,"funcType":"servantFriendshipUp","funcTargetType":"ptFull","functvals":[9],"svals":[{"RateCount":50}]},
              {"funcId":2,"funcType":"noop"}]""",
            "baseSkills" to """[{"id":1,"type":"passive","actIndividuality":[77],"functions":[{"funcId":1,"svals":[{"RateCount":666}]}]},
               {"id":4,"type":"passive","functions":[{"funcId":1}],"skillSvts":[{"svtId":10,"num":1,"priority":3,"condLimitCount":4}]}]""",
            "craftEssences" to """[{"id":10,"skills":[
               {"id":1,"num":1,"priority":2,"actIndividuality":[1],"functions":[{"funcId":2}]},
               {"id":1,"type":"passive","num":1,"priority":1,"functions":[{"funcId":1,"funcType":"servantFriendshipUp","funcTargetType":"self","svals":[{"RateCount":25}]}]},
               {"id":4,"svtId":10,"num":1,"priority":3,"condLimitCount":0},
               {"id":5,"type":"passive","num":2,"condLimitCount":1,"functions":[{"funcId":2,"funcType":"servantFriendshipUp","funcTargetType":"ptFull","svals":[{"RateCount":10}]}]}]},
               {"id":11,"skills":[{"id":1,"type":"passive","num":1,"condLimitCount":0},
                {"id":2,"type":"passive","num":1,"condLimitCount":4},
                {"id":6,"type":"passive","num":1,"condLimitCount":2,"functions":[{"funcId":1}]}]}]"""))
        val data = ChaldeaDatasetCompiler().compile(fixture.version, fixture.write(directory))
        val ce = data.craftEssences.getValue(10)
        assertEquals(listOf(25, 50, 10), ce.normalBondEffects.map { it.rate })
        assertEquals(listOf(50, 10), ce.mlbBondEffects.map { it.rate })
        assertEquals(BondEffectScope.SELF, ce.normalBondEffects.first().scope)
        assertEquals(listOf(9), ce.normalBondEffects[1].targetPartial)
        assertEquals(listOf(77), ce.normalBondEffects[1].wearerActIndiv)
        assertTrue(data.craftEssences.getValue(11).hasTraitBondEffect)
        assertTrue(data.craftEssences.getValue(11).normalBondEffects.isEmpty())
        assertTrue(data.craftEssences.getValue(11).mlbBondEffects.isEmpty())
    }

    @Test fun `compiler resolves servant type from entities when servant shard omits it`() = runBlocking {
        val fixture = Fixture(mapOf(
            "entities" to """[{"id":100100,"name":"Saber","type":"normal"},{"id":800100,"name":"Mash","type":"heroine"}]""",
            "servants" to """[{"id":100100,"collectionNo":2,"name":"Saber"},{"id":800100,"collectionNo":1,"name":"Mash"}]"""
        ))

        val data = ChaldeaDatasetCompiler().compile(fixture.version, fixture.write(directory))

        assertTrue(data.servants.getValue(100100).isUserSvt)
        assertTrue(data.servants.getValue(800100).isUserSvt)
    }

    @Test fun `compiler projects mappings releases episodes quest traits and empty winning event skills`() = runBlocking {
        val fixture = Fixture(mapOf(
            "mappingData" to """{"skill_detail":{"foo":"bar"},"svt_names":{"S":{"CN":"base","TW":"T"}},"entity_release":{"CN":[1],"TW":[2]},"entity_names":{"E":{"CN":"实体"}},"quest_names":{"Q":{"CN":"关卡"}}}""",
            "mappingPatch" to """{"svt_names":{"S":{"CN":"中文"}},"entity_release":{"CN":[3]},"svt_trait_release":{"2780":{"CN":[]}}}""",
            "constData" to """{"constants":{"MAX_FRIEND_SHIP_UP_RATIO":5000},"userLevel":{"100":{"maxCost":112}},"subEvents":{"3":[4]},"cnReplace":{"A":"B"}}""",
            "wiki.servants" to """[{"collectionNo":1,"releasedAt":27},{"collectionNo":2}]""",
            "entities" to """[{"id":8,"name":"E","face":"url"}]""",
            "servants" to """[{"id":1,"collectionNo":2,"type":"normal","name":"S","ascensionAdd":{"individuality":{"costume":{"11":[9],"111":[]}},"overwriteCost":{"costume":{"11":8}}},
               "profile":{"costume":{"111":{"id":11,"battleCharaId":111,"costumeCollectionNo":1}}},"extraPassive":[
               {"id":1,"type":"passive","extraPassive":[{"num":5,"priority":1}],"functions":[{"funcType":"servantFriendshipUp","funcTargetType":"self","svals":[{"RateCount":50}]}]},
               {"id":2,"type":"passive","extraPassive":[{"num":5,"priority":2,"eventId":89,"script":{"otherValidEventId":90}}]}, {"id":970663}]}]""",
            "wars" to """[{"id":1500,"name":"main flag","flags":["mainScenario"],"eventId":7,"spots":[{"quests":[{"id":2,"name":"Q","phases":[1],"closedAt":100}]}]},
                 {"id":1501,"eventId":7,"spots":[{"quests":[{"id":3,"name":"R","phases":[1]}]}]},
                 {"id":1502,"eventId":88,"spots":[{"quests":[{"id":4}]}]}]""",
            "questGroups" to """[{"type":1,"groupId":0,"questId":2},{"type":1,"groupId":90,"questId":2},{"type":1,"groupId":5,"questId":2},{"type":2,"groupId":6,"questId":4}]""",
            "questPhases" to """[{"id":2,"phase":1,"bond":30,"phaseIndividuality":[{"id":4},{"id":1,"negative":true},-4],"battleBg":{"individuality":[1,2]},"individuality":[44]}]""",
            "events" to """[{"id":7,"name":"E"},{"id":71543},{"id":71558}]""",
            "campaigns" to """[{"id":71543},{"id":71558}]"""))
        val data = ChaldeaDatasetCompiler().compile(fixture.version, fixture.write(directory))
        assertEquals(setOf(7), data.events.keys)
        assertEquals(mapOf(Region.CN to setOf(3), Region.TW to setOf(2)), data.entityRelease)
        assertEquals(emptySet<Int>(), data.svtTraitRelease[2780]?.get(Region.CN))
        assertEquals(mapOf(3 to listOf(4)), data.subEvents)
        assertEquals(5000, data.maxFriendShipUpRatio)
        assertEquals(112, data.userLevel[100])
        assertEquals(EntityBrief("实体", "url"), data.entities[8])
        assertEquals("中文", data.servants[1]?.nameCn)
        assertEquals(27L, data.servants[1]?.releasedAt)
        assertEquals(listOf(9), BondReleaseRules.getAscendedTraits(data.servants.getValue(1), 111))
        assertEquals(8, BondReleaseRules.getAscendedOverwriteCost(data.servants.getValue(1), 111))
        assertEquals("关卡", data.questMetadata[2]?.nameCn)
        assertEquals(7, data.questMetadata[3]?.logicEventId)
        assertEquals(0, data.questMetadata[4]?.logicEventId)
        val quest = data.questPhases.getValue(questPhaseKey(2, 1))
        assertEquals(90, quest.logicEventId)
        assertEquals(listOf(2), quest.questIndividuality)
        val winning = BondReleaseRules.resolveBondEventSkills(data.servants.getValue(1), quest).single()
        assertEquals(2, winning.skillId)
        assertTrue(winning.bondEffects.isEmpty())
    }

    @Test fun `compiler skips huge subtrees and enforces the uncompressed shard limit`() = runBlocking {
        val fixture = Fixture()
        val files = fixture.write(directory)
        val file = files.getValue("entities.json")
        fun writeShard(megabytes: Int) {
            GZIPOutputStream(file.outputStream()).use { stream ->
                stream.write("""[{"id":10,"ignored":"""".toByteArray())
                val bytes = ByteArray(MIB.toInt()) { 'x'.code.toByte() }
                repeat(megabytes) { stream.write(bytes) }
                stream.write("""","name":"已保留"}]""".toByteArray())
            }
        }
        writeShard(56)
        val data = ChaldeaDatasetCompiler().compile(fixture.version, files)
        assertEquals("已保留", data.entities[10]?.name)
        writeShard(64)
        try {
            ChaldeaDatasetCompiler().compile(fixture.version, files)
            fail<Unit>("超过 64 MiB 的分片必须拒绝")
        } catch (_: SizeLimitExceeded) { Unit }
    }

    @Test fun `streaming compiler handles representative records under the available JVM heap`() = runBlocking {
        val frozen = System.getenv("FGO_BOND_FROZEN_DATASET")?.let(::File)
        val version: DataVersion
        val files: Map<String, File>
        if (frozen != null) {
            version = wireJson.decodeFromString(File(frozen, "version.json").readText())
            files = version.files.values.filter { it.key in shardKeys }.associate { it.filename to File(frozen, it.filename) }
            assertTrue(files.values.all { it.isFile })
        } else {
            val fixture = Fixture(mapOf("craftEssences" to """[{"id":9403520,"skills":[{"id":1,"type":"passive","num":1,"condLimitCount":4,
                "functions":[{"funcType":"servantFriendshipUp","funcTargetType":"ptFull","svals":[{"RateCount":50}],"followerVals":[{"RateCount":150}]}]}]}]"""))
            version = fixture.version
            files = fixture.write(directory)
        }
        val heapPools = ManagementFactory.getMemoryPoolMXBeans().filter { it.type == MemoryType.HEAP }
        heapPools.forEach { it.resetPeakUsage() }
        val compiled = ChaldeaDatasetCompiler().compile(version, files)
        val tea = compiled.craftEssences.getValue(9403520)
        val quest = QuestPhaseData(94137202, bond = 1500)
        assertEquals(50, BondEffectExtractor.extractAll(tea, true, quest, false).single().rate)
        assertEquals(150, BondEffectExtractor.extractAll(tea, true, quest, true).single().rate)
        val peak = heapPools.sumOf { it.peakUsage.used }
        if (frozen != null) {
            assertTrue(compiled.servants.size > 400)
            assertTrue(compiled.servants.values.count { it.isUserSvt } > 400)
            assertTrue(compiled.questMetadata.size > 10000)
            assertTrue(compiled.entityRelease.getValue(Region.CN).isNotEmpty())
            assertEquals(5000, compiled.maxFriendShipUpRatio)
            val store = RecoverableDatasetStore(directory)
            val candidate = store.prepare(compiled, "01")
            store.commit(candidate, null) { verified -> assertEquals(compiled, verified.dataset) }
            assertEquals(version.timestamp, store.load()?.dataset?.version?.timestamp)
            println("冻结分片=${files.size}，版本=${version.timestamp}，堆上限=${Runtime.getRuntime().maxMemory()}，编译堆池峰值合计=$peak，压缩快照=${candidate.file.length()}")
        }
    }

    @Test
    fun `omitted servant type defaults to normal user servant`() = runBlocking {
        val directory = java.nio.file.Files.createTempDirectory("bond-svt-default-type").toFile()
        val fixture = Fixture(mapOf(
            "servants" to """[
                {"id":100100,"collectionNo":2,"name":"Artoria","classId":1,"rarity":5,"cost":16},
                {"id":800100,"collectionNo":1,"type":"heroine","name":"Mash","classId":8,"rarity":4,"cost":0},
                {"id":990001,"collectionNo":999,"type":"enemyCollectionDetail","name":"Boss","classId":7,"rarity":5,"cost":0}
            ]"""
        ))
        val compiled = ChaldeaDatasetCompiler().compile(fixture.version, fixture.write(directory))
        assertEquals(CURRENT_DATASET_COMPILER_VERSION, compiled.compilerVersion)
        assertTrue(compiled.servants.getValue(100100).isUserSvt)
        assertTrue(compiled.servants.getValue(800100).isUserSvt)
        assertFalse(compiled.servants.getValue(990001).isUserSvt)
    }

}


