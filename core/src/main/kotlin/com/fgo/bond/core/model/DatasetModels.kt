package com.fgo.bond.core.model

import kotlinx.serialization.Serializable

@Serializable
data class HostConfig(
    val dataPrimary: String = "https://data-cn.chaldea.center",
    val dataFallback: String = "https://data.chaldea.center",
    val atlasApiPrimary: String = "https://api.atlas.chaldea.center",
    val atlasApiFallback: String = "https://api.atlasacademy.io",
    val atlasAssetPrimary: String = "https://static.atlas.chaldea.center",
    val atlasAssetFallback: String = "https://static.atlasacademy.io"
)

@Serializable
enum class Region { JP, CN, TW, NA, KR }

@Serializable
enum class ReleaseReference(val region: Region) {
    JP(Region.JP), CN(Region.CN), TW(Region.TW), NA(Region.NA), QUEST_CLOSED_AT(Region.JP)
}

@Serializable
data class DataVersion(
    val timestamp: Long = 0,
    val utc: String = "",
    val minimalApp: String = "1.0.0",
    val files: Map<String, FileVersion> = emptyMap()
)

@Serializable
data class FileVersion(
    val key: String,
    val filename: String,
    val size: Long,
    val hash: String,
    val timestamp: Long = 0,
    val minSize: Long = 0,
    val minHash: String = ""
)

const val CURRENT_DATASET_COMPILER_VERSION = 2

@Serializable
data class CompactBondDataset(
    val version: DataVersion = DataVersion(),
    val servants: Map<Int, ServantData> = emptyMap(),
    val craftEssences: Map<Int, CraftEssenceData> = emptyMap(),
    val entities: Map<Int, EntityBrief> = emptyMap(),
    val wars: Map<Int, WarData> = emptyMap(),
    val questMetadata: Map<Int, QuestMetadata> = emptyMap(),
    val questPhases: Map<Long, QuestPhaseData> = emptyMap(),
    val questPhaseSummaries: Map<Long, QuestPhaseSummary> = emptyMap(),
    val events: Map<Int, EventData> = emptyMap(),
    val eventQuestGroups: List<EventQuestGroup> = emptyList(),
    val entityRelease: Map<Region, Set<Int>> = emptyMap(),
    val costumeRelease: Map<Region, Set<Int>> = emptyMap(),
    val svtTraitRelease: Map<Int, Map<Region, Set<Int>>> = emptyMap(),
    val maxFriendShipUpRatio: Int = 5000,
    val userLevel: Map<Int, Int> = emptyMap(),
    val cnReplace: Map<String, String> = emptyMap(),
    val subEvents: Map<Int, List<Int>> = emptyMap(),
    val releasedAtByCollectionNo: Map<Int, Long> = emptyMap(),
    val traitNames: Map<Int, String> = emptyMap(),
    val eventTraitNames: Map<Int, String> = emptyMap(),
    val compilerVersion: Int = 1
)

internal fun questPhaseKey(questId: Int, phase: Int): Long =
    (questId.toLong() shl 32) or (phase.toLong() and 0xffffffffL)

@Serializable
data class ServantData(
    val id: Int,
    val collectionNo: Int = 0,
    val name: String = "",
    val nameCn: String = name,
    val classId: Int = 0,
    val isUserSvt: Boolean = true,
    val rarity: Int = 0,
    val cost: Int = 0,
    val faceUrl: String? = null,
    val baseTraits: List<Int> = emptyList(),
    val ascensionTraits: Map<Int, List<Int>> = emptyMap(),
    val ascensionOverwriteCost: Map<Int, Int> = emptyMap(),
    val traitAdds: List<TraitAddData> = emptyList(),
    val costumes: Map<Int, CostumeData> = emptyMap(),
    val extraPassiveRecords: List<ExtraPassiveRecord> = emptyList(),
    val releasedAt: Long = 0,
    val saveTransformSvtId: Int? = null,
    val costumeTraitOverrides: Map<Int, List<Int>> = emptyMap(),
    val costumeCostOverrides: Map<Int, Int> = emptyMap()
)

@Serializable
data class CostumeData(
    val id: Int,
    val battleCharaId: Int,
    val collectionNo: Int = 0,
    val nameCn: String = "",
    val overwriteCost: Int? = null,
    val individuality: List<Int> = emptyList()
)

@Serializable
data class TraitAddData(val eventId: Int, val limitCount: Int, val traits: List<Int>)

@Serializable
data class ExtraPassiveRecord(
    val skillId: Int,
    val num: Int,
    val priority: Int,
    val startedAt: Long = 0,
    val endedAt: Long = Long.MAX_VALUE,
    val validEventIds: Set<Int> = emptySet(),
    val bondEffects: List<BondEffectData> = emptyList()
)

@Serializable
data class CraftEssenceData(
    val id: Int,
    val collectionNo: Int = 0,
    val name: String = "",
    val nameCn: String = name,
    val rarity: Int = 0,
    val cost: Int = 0,
    val lvMax: Int = 0,
    val faceUrl: String? = null,
    val isRegionSpecific: Boolean = false,
    val hasTraitBondEffect: Boolean = false,
    val normalBondEffects: List<BondEffectData> = emptyList(),
    val mlbBondEffects: List<BondEffectData> = emptyList()
)

@Serializable
enum class BondEffectScope { SELF, TEAM }

@Serializable
data class BondEffectData(
    val scope: BondEffectScope,
    val rate: Int = 0,
    val value: Int = 0,
    val wearerActIndiv: List<Int> = emptyList(),
    val wearerRequiredIndiv: Int = 0,
    val targetOrAll: List<List<Int>> = emptyList(),
    val targetPartial: List<Int> = emptyList(),
    val questTraits: List<Int> = emptyList(),
    val eventId: Int = 0,
    val support: BondEffectValues? = null,
    val applySupportSvt: Int? = null
)

@Serializable
data class BondEffectValues(
    val rate: Int = 0, val value: Int = 0, val individuality: Int = 0,
    val eventId: Int = 0, val applySupportSvt: Int? = null
)

@Serializable
data class EntityBrief(val name: String, val faceUrl: String? = null)

@Serializable
data class QuestMetadata(
    val id: Int,
    val nameCn: String = "",
    val warId: Int = 0,
    val chapterNameCn: String = "",
    val type: String = "",
    val afterClear: String = "",
    val phases: List<Int> = emptyList(),
    val phasesNoBattle: List<Int> = emptyList(),
    val openedAt: Long = 0,
    val closedAt: Long = 0,
    val logicEventId: Int = 0
)

@Serializable
data class QuestPhaseSummary(val questId: Int, val phase: Int, val bond: Int)

@Serializable
data class QuestPhaseData(
    val id: Int,
    val phase: Int = 1,
    val nameCn: String = "",
    val chapterNameCn: String = "",
    val warId: Int = 0,
    val type: String = "",
    val afterClear: String = "",
    val bond: Int = 0,
    val openedAt: Long = 0,
    val closedAt: Long = 0,
    val questIndividuality: List<Int> = emptyList(),
    val restrictions: List<QuestRestrictionData> = emptyList(),
    val isUseGrandBoard: Boolean = false,
    val grandBoardInitPos: List<Int> = emptyList(),
    val logicEventId: Int = 0,
    val phases: List<Int> = emptyList(),
    val phasesNoBattle: List<Int> = emptyList(),
    val isCustom: Boolean = false
)

@Serializable
enum class RestrictionRangeType { EQUAL, NOT_EQUAL, ABOVE, BELOW, OTHER }

@Serializable
data class QuestRestrictionData(
    val type: String = "",
    val rangeType: RestrictionRangeType = RestrictionRangeType.OTHER,
    val targetVals: List<Int> = emptyList()
)

@Serializable
data class WarData(
    val id: Int,
    val name: String = "",
    val longName: String = "",
    val eventId: Int = 0,
    val flags: List<String> = emptyList(),
    val groups: List<WarGroupRule> = emptyList(),
    val nameCn: String = name
) {
    val isMainStory: Boolean get() = id in 100..999 || "mainScenario" in flags
}

@Serializable
data class WarGroupRule(val id: Int, val questType: String, val questAfterClear: String)

@Serializable
data class EventQuestGroup(val eventId: Int, val questIds: Set<Int>)

@Serializable
data class EventData(
    val id: Int,
    val name: String = "",
    val shortName: String = "",
    val startedAt: Long = 0,
    val endedAt: Long = 0,
    val campaignQuests: List<CampaignQuestRule> = emptyList(),
    val campaigns: List<CampaignData> = emptyList(),
    val nameCn: String = name
) {
    fun isCampaignQuest(questId: Int): Boolean =
        campaignQuests.firstOrNull { it.questId == questId && it.phase == 0 }?.let { !it.isExcepted }
            ?: campaignQuests.any { it.questId == 0 }
}

@Serializable
data class CampaignQuestRule(val questId: Int, val phase: Int = 0, val isExcepted: Boolean = false)

@Serializable
enum class CampaignCalcType { ADDITION, MULTIPLICATION, FIXED_VALUE, NONE }

@Serializable
data class CampaignData(
    val idx: Int,
    val calcType: CampaignCalcType,
    val value: Int,
    val targetIds: Set<Int> = emptySet(),
    val warIds: Set<Int> = emptySet(),
    val warGroupIds: Set<Int> = emptySet(),
    val target: String = "questFriendship"
)

@Serializable
data class SkillSvtRef(
    val svtId: Int, val num: Int, val priority: Int, val condLimitCount: Int, val strengthStatus: Int
)


