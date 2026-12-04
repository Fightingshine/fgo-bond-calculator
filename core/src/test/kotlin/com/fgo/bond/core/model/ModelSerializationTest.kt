package com.fgo.bond.core.model

import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class ModelSerializationTest {
    private inline fun <reified T> roundTrip(value: T) {
        assertEquals(value, Json.decodeFromString<T>(Json.encodeToString(value)))
    }

    @Test fun `formation preserves zero one or several supports`() {
        assertEquals(listOf(2), FormationSetup().slots.mapIndexedNotNull { index, slot ->
            index.takeIf { slot.isSupport }
        })
        for (supports in 0..3) {
            roundTrip(FormationSetup(List(6) { index ->
                FormationSlotInput(servantId = 1, dispServantId = 2, isSupport = index < supports)
            }))
        }
    }

    @Test fun `quest input variants round trip`() {
        roundTrip<QuestInput>(QuestInput.ResolvedQuest(94137202, 1))
        roundTrip<QuestInput>(QuestInput.CustomBond(999, true))
    }

    @Test fun `validation errors preserve every payload`() {
        roundTrip<ValidationError>(ValidationError.CeIdentityConflict(listOf(ConflictSlot(1, 3, 42))))
        roundTrip<ValidationError>(ValidationError.GrandLimitExceeded(4, 2))
        roundTrip<ValidationError>(ValidationError.StoryCostumeNotAllowed(0, 7, 11))
        roundTrip<ValidationError>(ValidationError.ServantRestrictionViolation(1, 2, listOf(QuestRestrictionData(targetVals = listOf(7)))))
        roundTrip<ValidationError>(ValidationError.ReleaseTableUnavailable(Region.CN))
    }

    @Test fun `account results preserve every payload`() {
        roundTrip<AccountCommitResult>(AccountCommitResult.Committed(UserAccountProfile(friendCode = "001"), 112))
        roundTrip<AccountCommitResult>(AccountCommitResult.RequiresSwitchConfirmation("001", "002"))
        roundTrip<AccountCommitResult>(AccountCommitResult.Rejected("缺少账号数据"))
    }

    @Test fun `host defaults use domestic mirrors with international fallback`() {
        val hosts = HostConfig()
        assertEquals("https://data-cn.chaldea.center", hosts.dataPrimary)
        assertEquals("https://data.chaldea.center", hosts.dataFallback)
        assertEquals("https://api.atlas.chaldea.center", hosts.atlasApiPrimary)
        assertEquals("https://api.atlasacademy.io", hosts.atlasApiFallback)
        assertEquals("https://static.atlas.chaldea.center", hosts.atlasAssetPrimary)
        assertEquals("https://static.atlasacademy.io", hosts.atlasAssetFallback)
        roundTrip(hosts)
    }
}

