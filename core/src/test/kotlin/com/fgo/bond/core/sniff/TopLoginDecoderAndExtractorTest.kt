package com.fgo.bond.core.sniff

import com.fgo.bond.core.model.*
import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.Base64
import java.util.zip.Deflater
import java.util.zip.DeflaterOutputStream
import java.util.zip.GZIPOutputStream

class TopLoginDecoderAndExtractorTest {
    @TempDir lateinit var directory: File

    private val dataset = CompactBondDataset(servants = mapOf(
        800100 to ServantData(800100, 1, costumes = mapOf(800130 to CostumeData(11, 800130, 1)), saveTransformSvtId = 800101),
        800101 to ServantData(800101, 4, costumes = mapOf(800140 to CostumeData(12, 800140, 2))),
        100100 to ServantData(100100, 2), 100200 to ServantData(100200, 3)
    ), craftEssences = mapOf(90086001 to CraftEssenceData(90086001, 200), 9401020 to CraftEssenceData(9401020, 201),
        9401030 to CraftEssenceData(9401030, 202)), userLevel = mapOf(100 to 112))

    private val response = """{"response":[{"nid":"login","resCode":"00","encryptApi":1,"usk":"fake"}],"cache":%s}"""
    private fun wrap(cache: String) = response.format(cache).toByteArray()
    private fun preview(bytes: ByteArray, options: TopLoginImportOptions = TopLoginImportOptions()) =
        TopLoginAccountExtractor.extract(TopLoginDecoder.decode(bytes), dataset, options)

    private fun compress(input: ByteArray, format: String): ByteArray = ByteArrayOutputStream().use { buffer ->
        if (format == "gzip") GZIPOutputStream(buffer).use { it.write(input) }
        else {
            val deflater = Deflater(Deflater.DEFAULT_COMPRESSION, format == "raw")
            try { DeflaterOutputStream(buffer, deflater).use { it.write(input) } } finally { deflater.end() }
        }
        buffer.toByteArray()
    }

    @Test fun `plain gzip zlib raw deflate and escaped base64 permit a successful decoded login`() {
        val raw = wrap("""{"replaced":{"userGame":[{"friendCode":"123456789012","lv":"100"}],"userSvt":[],"ignored":"࠾"}}""")
        val b64 = Base64.getEncoder().encodeToString(raw)
        val expected = preview(raw)
        for (input in listOf(raw, "  ${raw.decodeToString()}  ".toByteArray(), compress(raw, "gzip"), compress(raw, "zlib"),
            compress(raw, "raw"), b64.replace("=", "%3D").toByteArray(), b64.replace("+", "%2B").toByteArray(),
            compress(b64.toByteArray(), "gzip"), raw.decodeToString().replace("\"00\"", "0").toByteArray())) {
            assertEquals(expected, preview(input))
        }
        assertEquals(Region.CN, expected.profile.region)
        assertEquals("123456789012", expected.friendCode)
        assertTrue(expected.canCommit)
    }

    @Test fun `invalid encrypted and failed login payloads are rejected`() {
        for (input in listOf("encrypted-ciphertext", "{}", "{bad-json", "ey%GZ",
            """{"response":[{"nid":"login","resCode":"99","encryptApi":1}]}""")) {
            assertThrows(TopLoginParseException.InvalidResponse::class.java) { TopLoginDecoder.decode(input.toByteArray()) }
        }
    }

    @Test fun `raw and decompressed byte limits report the typed error`() {
        assertThrows(TopLoginParseException.PayloadTooLarge::class.java) { TopLoginDecoder.decode(ByteArray(64 * 1024 * 1024 + 1)) }
        val compressed = ByteArrayOutputStream().use { buffer ->
            GZIPOutputStream(buffer).use { gzip ->
                val chunk = ByteArray(1024 * 1024) { ' '.code.toByte() }
                repeat(129) { gzip.write(chunk) }
            }
            buffer.toByteArray()
        }
        assertThrows(TopLoginParseException.PayloadTooLarge::class.java) { TopLoginDecoder.decode(compressed) }
    }

    @Test fun `cache applies delete then update then replace using numeric string keys`() {
        val bytes = wrap("""{
          "replaced":{"userGame":[{"friendCode":"123456789012"}],"userSvtStorage":[]},
          "updated":{"userSvtStorage":[{"id":"1"}],"userSvt":[{"id":"002","svtId":"100100"}],
                     "userSvtCollection":"[{\"svtId\":\"100100\"}]"},
          "deleted":{"userSvt":[{"id":2}],"userSvtCollection":[{"svtId":100100}]}
        }""")
        val tables = TopLoginDecoder.decode(bytes).tables
        assertEquals(1, tables.getValue("userSvt").size)
        assertEquals(1, tables.getValue("userSvtCollection").size)
        assertTrue(tables.getValue("userSvtStorage").isEmpty())
    }

    @Test fun `group head lock and storage filters never promote a second instance`() {
        val capture = wrap("""{"replaced":{
          "userGame":[{"friendCode":"123456789012"}],
          "userSvt":[{"id":8,"svtId":100100,"lv":90,"isLock":0,"status":1},
                     {"id":7,"svtId":100100,"lv":80,"status":1},
                     {"id":9,"svtId":100200,"lv":90,"isLock":1},
                     {"id":99,"svtId":100100,"lv":120,"isLock":1,"status":5}],
          "userSvtStorage":[{"id":10,"svtId":100200,"lv":100,"status":1}],
          "userSvtCollection":[{"svtId":100100},{"svtId":100200}],
          "userSvtGrand":[{"grandGraphId":9,"userSvtId":7}]
        }}""")
        val locked = preview(capture, TopLoginImportOptions(includeSvtStorage = false))
        assertTrue(locked.profile.ownedServants.isEmpty())
        val unlocked = preview(capture, TopLoginImportOptions(onlyLocked = false))
        assertEquals(8L, unlocked.profile.ownedServants.getValue(100100).instances.single().id)
        assertFalse(unlocked.profile.ownedServants.getValue(100100).grandSvt)
        val duplicates = preview(capture, TopLoginImportOptions(allowDuplicated = true, includeSvtStorage = false))
        assertTrue(duplicates.profile.ownedServants.getValue(100100).grandSvt)
        assertEquals(7L, duplicates.profile.ownedServants.getValue(100100).instances.single().id)
        assertEquals(9L, duplicates.profile.ownedServants.getValue(100200).instances.single().id)
    }

    @Test fun `instance sorting uses skills then earliest creation then descending id`() {
        val capture = wrap("""{"replaced":{
          "userGame":[{"friendCode":"123456789012"}],
          "userSvt":[{"id":5,"svtId":100100,"lv":90,"skillLv2":4,"createdAt":10,"status":1},
                     {"id":4,"svtId":100100,"lv":90,"skillLv1":5,"createdAt":30,"status":1},
                     {"id":3,"svtId":100100,"lv":90,"skillLv2":3,"skillLv3":2,"createdAt":20,"status":1},
                     {"id":2,"svtId":100100,"lv":90,"skillLv2":5,"createdAt":20,"status":1},
                     {"id":1,"svtId":100100,"lv":91,"status":1}],
          "userSvtCollection":[{"svtId":100100}],"userSvtGrand":[{"grandGraphId":77,"userSvtId":3}]
        }}""")
        val servant = preview(capture, TopLoginImportOptions(allowDuplicated = true)).profile.ownedServants.getValue(100100)
        assertEquals(listOf(1L, 3L, 2L, 4L, 5L), servant.instances.map { it.id })
        assertEquals(listOf(false, true, false, false, false), servant.instances.map { it.grandSvt })
        assertFalse(servant.grandSvt)
    }

    @Test fun `Mash bond and transformed costumes coexist with regional owned CE inventory and missing collection warning`() {
        val capture = wrap("""{"replaced":{
          "userGame":[{"friendCode":"012345678901","lv":"100"}],
          "userSvt":[{"id":"1","svtId":"800100","status":"1"},{"id":"2","svtId":100100,"status":1},
                     {"id":3,"svtId":100200,"status":1},{"id":4,"svtId":90086001,"lv":100,"limitCount":2},
                     {"id":5,"svtId":90086001,"lv":70,"limitCount":4},{"id":6,"svtId":90086001,"lv":101,"status":4}],
          "userSvtCollection":[{"svtId":"800100","friendshipRank":"7","friendshipExceedCount":"2","costumeIds":"[11]"},
            {"svtId":800101,"costumeIds":["12"]},{"svtId":100100,"friendshipRank":11,"friendshipExceedCount":2},
            {"svtId":90086001,"status":"2","maxLv":30,"maxLimitCount":0},
            {"svtId":9401020,"status":2,"maxLv":80,"maxLimitCount":4},
            {"svtId":9401030,"status":1,"maxLv":90,"maxLimitCount":4}],
          "userSvtGrand":[{"grandGraphId":"77","userSvtId":"1"}]
        }}""")
        val result = preview(capture)
        assertEquals(setOf(100200), result.missingCollectionSvtIds)
        assertEquals("012345678901", result.friendCode)
        val mash = result.profile.ownedServants.getValue(800100)
        assertEquals(7, mash.maxFriendshipRank)
        assertTrue(mash.isReachBondLimit)
        assertTrue(mash.grandSvt)
        assertEquals(setOf(800130, 800140), mash.unlockedCostumes)
        val other = result.profile.ownedServants.getValue(100100)
        assertEquals(12, other.maxFriendshipRank)
        assertFalse(other.isReachBondLimit)
        assertEquals(OwnedCeState(102022, true, 100, 4), result.profile.ownedCes[102022])
        assertEquals(OwnedCeState(201, true, 80, 4), result.profile.ownedCes[201])
        assertEquals(OwnedCeState(202, false, 0, 0), result.profile.ownedCes[202])
        assertTrue(preview(capture, TopLoginImportOptions(includeCraft = false)).profile.ownedCes.isEmpty())
    }

    @Test fun `account repository enforces guards persists empty accounts and requires explicit switch`() = runBlocking {
        val repo = DefaultAccountRepository(directory)
        fun data(tables: String) = repo.previewTopLogin(wrap("""{"replaced":{$tables}}"""), dataset).getOrThrow()
        val missingGame = data(""""userSvt":[]""")
        val missingTables = data(""""userGame":[{"friendCode":"111111111111"}]""")
        assertFalse(missingGame.canCommit)
        assertFalse(missingTables.canCommit)
        assertInstanceOf(AccountCommitResult.Rejected::class.java, repo.commitImport(missingGame, dataset))
        assertInstanceOf(AccountCommitResult.Rejected::class.java, repo.commitImport(missingTables, dataset))
        assertFalse(File(directory, "account_profile.json").exists())
        val original = data(""""userGame":[{"friendCode":"111111111111","lv":100}],"userSvtStorage":[]""")
        assertEquals(AccountCommitResult.Committed(original.profile, 112), repo.commitImport(original, dataset))
        val before = File(directory, "account_profile.json").readBytes()
        val next = data(""""userGame":[{"friendCode":"222222222222","lv":100}],"userSvtCollection":[]""")
        val reopened = DefaultAccountRepository(directory)
        assertEquals(AccountCommitResult.RequiresSwitchConfirmation(original.friendCode, next.friendCode), reopened.commitImport(next, dataset))
        assertArrayEquals(before, File(directory, "account_profile.json").readBytes())
        assertEquals(AccountCommitResult.Committed(next.profile, null), reopened.commitImport(next, dataset, allowAccountSwitch = true, applyMasterCost = false))
        assertEquals(next.profile, reopened.account.value)
        assertEquals(next.profile, DefaultAccountRepository(directory).loadLocal())
        assertEquals(listOf("account_profile.json"), directory.list()?.toList())
    }
}


