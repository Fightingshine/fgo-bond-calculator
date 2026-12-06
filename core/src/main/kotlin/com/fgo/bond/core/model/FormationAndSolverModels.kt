package com.fgo.bond.core.model

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.serialization.Serializable

@Serializable
sealed interface QuestInput {
    @Serializable
    data class ResolvedQuest(val questId: Int, val phase: Int) : QuestInput

    /**
     * 自定义基础羁绊模式完整物化合同（Chaldea 无此入口，本 App 显式扩展）：
     * - 校验：baseBond 必须 >= 0，负数在 materializeCustomQuest 中抛出 IllegalArgumentException（UI 层亦拦截负数）；
     * - 合成 QuestPhaseData：id = 0, phase = 1, nameCn = "自定义羁绊", chapterNameCn = "", warId = 0,
     *   type = "free", afterClear = "repeatLast", bond = baseBond, openedAt = 0, closedAt = 0,
     *   questIndividuality = emptyList(), restrictions = emptyList(), logicEventId = 0,
     *   isUseGrandBoard = isUseGrandBoard, grandBoardInitPos = emptyList(),
     *   phases = listOf(1), phasesNoBattle = emptyList(), isCustom = true；
     * - 计分与规则：当 quest.isCustom == true 时，显式跳过全部从者活动被动（即使其时间窗覆盖 0 或无时间限制也不计入）、
     *   显式跳过全部 Campaign 发现与计分、禁用自动冠位布局（BondGrandRules.forQuest 返回 null）；
     *   当 isUseGrandBoard == true 时允许用户在固定自有/助战槽手动勾选冠位并启用 equip3；
     *   ReleaseReference.QUEST_CLOSED_AT 因 closedAt == 0 自动回退为 JP。
     */
    @Serializable
    data class CustomBond(val baseBond: Int, val isUseGrandBoard: Boolean = false) : QuestInput
}

@Serializable
sealed interface QuestMetadataLookupResult {
    @Serializable
    data class Found(val metadata: QuestMetadata, val fromRemote: Boolean) : QuestMetadataLookupResult
    @Serializable
    data object NotFound : QuestMetadataLookupResult
    @Serializable
    data class NetworkError(val message: String) : QuestMetadataLookupResult
}

@Serializable
sealed interface QuestPhaseLookupResult {
    @Serializable
    data class Full(val questPhase: QuestPhaseData, val fromRemote: Boolean) : QuestPhaseLookupResult
    @Serializable
    data class SummaryOnly(val summary: QuestPhaseSummary, val networkError: String?) : QuestPhaseLookupResult
    @Serializable
    data object NotFound : QuestPhaseLookupResult
    @Serializable
    data class NetworkError(val message: String) : QuestPhaseLookupResult
}

@Serializable
sealed interface ValidationError {
    @Serializable
    data class CeIdentityConflict(val conflicts: List<ConflictSlot>) : ValidationError
    @Serializable
    data class GrandLimitExceeded(val fixedOwnedGrands: Int, val limit: Int) : ValidationError
    @Serializable
    data class StoryCostumeNotAllowed(val position: Int, val servantId: Int, val limitCount: Int) : ValidationError
    @Serializable
    data class ServantRestrictionViolation(
        val position: Int,
        val servantId: Int,
        val restrictions: List<QuestRestrictionData>
    ) : ValidationError
    @Serializable
    data class ReleaseTableUnavailable(val region: Region) : ValidationError
}
@Serializable
data class ConflictSlot(val position: Int, val equipSlot: Int, val ceId: Int)

@Serializable
data class SlotBondResult(
    val position: Int,
    val baseBond: Int,
    val equipAddRate: Int,
    val equipAddValue: Int,
    val eventAddRate: Int,
    val eventAddValue: Int,
    val customAddRate: Int,
    val customAddValue: Int,
    val frontlineAddRate: Int,
    val totalAddRate: Int,
    val totalAddValue: Int,
    val teapotTimes: Int,
    val totalBond: Int,
    val isSupport: Boolean,
    val isBondReachLimit: Boolean
)
@Serializable
data class ManualFormationSummary(val slots: List<SlotBondResult>, val totalBond: Int, val totalCost: Int)

@Serializable
data class EventCampaignToggleItem(
    val eventId: Int,
    val eventNameCn: String,
    val startedAt: Long,
    val endedAt: Long,
    val campaignIdx: Int,
    val calcType: CampaignCalcType,
    val value: Int,
    val enabled: Boolean
)
@Serializable
data class EventPanelState(
    val logicEventId: Int,
    val logicEventNameCn: String?,
    val eventSkillIds: List<Int>,
    val campaigns: List<EventCampaignToggleItem>
)

@Serializable
data class CandidateCesSummary(val traitRestricted: List<Int>, val limited: List<Int>, val repeatable: List<Int>)
@Serializable
data class SolvedCe(val id: Int, val limitBreak: Boolean)
@Serializable
data class SolvedSlot(
    val position: Int,
    val servantId: Int?,
    val limitCount: Int?,
    val equip1: SolvedCe?,
    val equip3: SolvedCe?,
    val isSupport: Boolean,
    val fixedServant: Boolean,
    val enableGrand: Boolean,
    val bond: Int,
    val cost: Int,
    val servantCandidates: List<Int>,
    val equip1Candidates: List<Int>,
    val equip3Candidates: List<Int>,
    val servantVariants: Map<Int, Int>,
    val equip1Variants: Map<Int, Boolean>,
    val equip3Variants: Map<Int, Boolean>,
    val fixedEquip1: Boolean,
    val fixedEquip3: Boolean
)
@Serializable
data class SolvedTeam(
    val totalBond: Int,
    val totalCost: Int,
    val slots: List<SolvedSlot>,
    val previewSlots: List<SolvedSlot>
)

@Serializable
data class RecipientCeBonus(
    val wearerPosition: Int,
    val ce: SolvedCe,
    val rate: Int,
    val value: Int,
    val targetTraitGroups: List<List<Int>>
)
@Serializable
data class EventSkillBonus(val skillId: Int, val rate: Int, val value: Int)
@Serializable
data class RecipientBondDetails(
    val craftEssences: List<RecipientCeBonus>,
    val eventSkills: List<EventSkillBonus>,
    val campaigns: List<Pair<Int, Int>>,
    val bond15SourcePositions: List<Int>,
    val frontlineRate: Int,
    val supportFrontlineRate: Int,
    val customRate: Int,
    val customValue: Int,
    val uncappedRate: Int,
    val cappedRate: Int,
    val totalValue: Int,
    val atBondLimit: Boolean
)
@Serializable
data class AscensionRequirement(
    val allowedLimits: List<Int>,
    val allPlayableLimits: List<Int>,
    val unreleasedCostumes: List<Int>
) {
    val restricted: Boolean get() = allowedLimits.isNotEmpty() && allowedLimits.size < allPlayableLimits.size
}

@Serializable
sealed interface AccountCommitResult {
    @Serializable
    data class Committed(val profile: UserAccountProfile, val appliedMasterCost: Int?) : AccountCommitResult
    @Serializable
    data class RequiresSwitchConfirmation(val existingFriendCode: String, val incomingFriendCode: String) : AccountCommitResult
    @Serializable
    data class Rejected(val reason: String) : AccountCommitResult
}

@Serializable
enum class SolverPhase { PREPARING, SEARCHING, PROVEN_COLLECTING_CANDIDATES, COMPLETED, BUDGET_EXHAUSTED, FAILED }
@Serializable
enum class SolverPathMode { AUTO, FORCE_CE_FIRST, FORCE_CE_STREAM, FORCE_GENERAL }
@Serializable
data class BondSolverResult(
    val best: SolvedTeam?,
    val ties: List<SolvedTeam>,
    val candidates: List<SolvedTeam>,
    val tieGroupCounts: List<Int>,
    val provenOptimal: Boolean,
    val allTiesCollected: Boolean,
    val visitedNodes: Int,
    val possibleCombinations: Int?,
    val isCeFirst: Boolean,
    val elapsedMs: Long,
    val maxCost: Int,
    val fixedCost: Int,
    val servantClassCount: Int,
    val ownedCeClassCount: Int,
    val placementInvariantCeClassCount: Int,
    val receiverProfileCount: Int,
    val itemCount: Int,
    val candidateSvtIds: List<Int>?,
    val candidateCes: CandidateCesSummary?
)
@Serializable
data class BondSolverUpdate(
    val phase: SolverPhase,
    val result: BondSolverResult? = null,
    val errorMessage: String? = null
)

@Serializable
enum class ClearCacheResult { CLEARED, BUSY }

interface DatasetRepository {
    val dataset: StateFlow<CompactBondDataset?>
    suspend fun loadLocal(): CompactBondDataset?
    fun syncFromRemote(hosts: HostConfig = HostConfig(), forceFull: Boolean = false): Flow<DatasetSyncProgress>
    suspend fun resolveQuestMetadata(questId: Int, hosts: HostConfig = HostConfig()): QuestMetadataLookupResult
    suspend fun resolveQuestPhase(questId: Int, phase: Int, hosts: HostConfig = HostConfig()): QuestPhaseLookupResult
    fun materializeCustomQuest(input: QuestInput.CustomBond): QuestPhaseData
    suspend fun clearRawCache(): ClearCacheResult
}

interface AccountRepository {
    val account: StateFlow<UserAccountProfile?>
    suspend fun loadLocal(): UserAccountProfile?
    fun previewTopLogin(
        rawBytes: ByteArray,
        dataset: CompactBondDataset,
        options: TopLoginImportOptions = TopLoginImportOptions()
    ): Result<TopLoginPreview>
    suspend fun commitImport(
        preview: TopLoginPreview,
        dataset: CompactBondDataset,
        allowAccountSwitch: Boolean = false,
        applyMasterCost: Boolean = true
    ): AccountCommitResult
}


@Serializable
data class FormationSetup(val slots: List<FormationSlotInput> = List(6) { index ->
    FormationSlotInput(isSupport = index == 2)
})

@Serializable
data class FormationSlotInput(
    val servantId: Int? = null,
    val dispServantId: Int? = null,
    val limitCount: Int = 4,
    val equip1: SolvedCe? = null,
    val equip2: SolvedCe? = null,
    val equip3: SolvedCe? = null,
    val isSupport: Boolean = false,
    val grandSvt: Boolean = false
)

@Serializable
data class SlotCustomBonus(
    val addValue: Int = 0,
    val addRate: Int = 0,
    val isBond15: Boolean = false,
    val isBondReachLimit: Boolean = false
)

@Serializable
data class BondSolverOption(
    val quest: QuestInput? = QuestInput.ResolvedQuest(94137202, 1),
    val enableEvent: Boolean = true,
    val campaigns: Map<Int, Map<Int, Boolean>> = emptyMap(),
    val svtBonus: List<SlotCustomBonus> = List(6) { SlotCustomBonus() },
    val frontlineBonus: Boolean = true,
    val teapotTimes: Int = 1,
    val maxCost: Int? = null,
    val favoriteSvtOnly: Boolean = true,
    val favoriteSvtEquipOnly: Boolean = true,
    val releaseReference: ReleaseReference = ReleaseReference.CN,
    val maxBond: Int = 15,
    val bondNotFullOnly: Boolean = false,
    val excludedSvts: Set<Int> = emptySet(),
    val excludedCes: Set<Int> = emptySet(),
    val supportAllowedCes: Set<Int> = emptySet(),
    val maxCandidateTeams: Int = 100,
    val maxServants: Int = 6,
    val searchFixedAscensions: Boolean = true,
    val maxGrandServants: Int? = null,
    val forceGrandBoard: Boolean = false
)

@Serializable
data class UserAccountProfile(
    val friendCode: String,
    val region: Region = Region.CN,
    val masterLevel: Int = 0,
    val ownedServants: Map<Int, OwnedServantState> = emptyMap(),
    val ownedCes: Map<Int, OwnedCeState> = emptyMap()
)

@Serializable
data class OwnedServantState(
    val svtId: Int,
    val friendshipRank: Int,
    val maxFriendshipRank: Int,
    val unlockedCostumes: Set<Int>,
    val instances: List<ServantInstancePreview>,
    val owned: Boolean = true
) {
    val grandSvt: Boolean get() = instances.firstOrNull()?.grandSvt == true
    val isReachBondLimit: Boolean get() = friendshipRank >= maxFriendshipRank
}

@Serializable
data class ServantInstancePreview(
    val id: Long,
    val svtId: Int,
    val lv: Int,
    val skillLv1: Int,
    val skillLv2: Int,
    val skillLv3: Int,
    val createdAt: Long,
    val limitCount: Int,
    val isLock: Boolean,
    val inStorage: Boolean,
    val grandSvt: Boolean
)

@Serializable
data class OwnedCeState(val collectionNo: Int, val owned: Boolean, val lv: Int, val limitCount: Int)

@Serializable
data class TopLoginImportOptions(
    val includeSvt: Boolean = true,
    val includeSvtStorage: Boolean = true,
    val onlyLocked: Boolean = true,
    val allowDuplicated: Boolean = false,
    val includeCraft: Boolean = true
)

@Serializable
data class TopLoginPreview(
    val profile: UserAccountProfile,
    val hasUserGame: Boolean,
    val hasUserSvt: Boolean,
    val hasUserSvtStorage: Boolean,
    val hasUserSvtCollection: Boolean,
    val missingCollectionSvtIds: Set<Int> = emptySet()
) {
    val friendCode: String get() = profile.friendCode
    val canCommit: Boolean get() = hasUserGame && (hasUserSvt || hasUserSvtStorage || hasUserSvtCollection)
}

sealed interface DatasetSyncProgress {
    data object AlreadyRunning : DatasetSyncProgress
    data object CheckingVersion : DatasetSyncProgress
    data class Downloading(val completed: Int, val total: Int) : DatasetSyncProgress
    data object Compiling : DatasetSyncProgress
    data class Completed(val dataset: CompactBondDataset, val changed: Boolean) : DatasetSyncProgress
    data class Error(val message: String) : DatasetSyncProgress
}



object ManualBondCalculator {
    fun calculate(dataset: CompactBondDataset, quest: QuestPhaseData?, formation: FormationSetup,
                  option: BondSolverOption): ManualFormationSummary =
        com.fgo.bond.core.solver.ManualBondCalculatorImpl.calculate(dataset, quest, formation, option)
}

object SolvedTeamApplier {
    fun applyTo(team: SolvedTeam, sourceFormation: FormationSetup, sourceOption: BondSolverOption,
                dataset: CompactBondDataset): Pair<FormationSetup, BondSolverOption> =
        com.fgo.bond.core.solver.SolvedTeamApplierImpl.applyTo(team, sourceFormation, sourceOption, dataset)
}

class FormationBondSolver(private val dataset: CompactBondDataset) {
    fun validateFormation(quest: QuestPhaseData, formation: FormationSetup, option: BondSolverOption,
                          account: UserAccountProfile?): ValidationError? =
        com.fgo.bond.core.solver.FormationBondSolverImpl(dataset).validateFormation(quest, formation, option, account)

    fun solveProgressively(quest: QuestPhaseData, formation: FormationSetup, option: BondSolverOption,
                           account: UserAccountProfile?, maxNodes: Int? = null,
                           forcePath: SolverPathMode = SolverPathMode.AUTO): Flow<BondSolverUpdate> =
        com.fgo.bond.core.solver.FormationBondSolverImpl(dataset).solveProgressively(quest, formation, option, account, maxNodes, forcePath)

    suspend fun recipientDetails(quest: QuestPhaseData, formation: FormationSetup, option: BondSolverOption,
                                 team: SolvedTeam, position: Int): RecipientBondDetails? =
        com.fgo.bond.core.solver.FormationBondSolverImpl(dataset).recipientDetails(quest, formation, option, team, position)

    suspend fun ascensionRequirement(quest: QuestPhaseData, formation: FormationSetup, option: BondSolverOption,
                                     team: SolvedTeam, position: Int): AscensionRequirement =
        com.fgo.bond.core.solver.FormationBondSolverImpl(dataset).ascensionRequirement(quest, formation, option, team, position)
}
