package com.fgo.bond.app.state

import com.fgo.bond.core.model.*

enum class AppRoute { MAIN, IMPORT_TOPLOGIN, DATA_SYNC }

enum class MainTab { TEAM, RESULTS }

enum class SolverRunUiState {
    IDLE,
    RUNNING,
    CANCELLED,
    COMPLETED,
    BUDGET_EXHAUSTED,
    FAILED
}

data class MainUiState(
    val route: AppRoute = AppRoute.MAIN,
    val activeTab: MainTab = MainTab.TEAM,
    val hostConfig: HostConfig = HostConfig(),
    val dataset: CompactBondDataset? = null,
    val account: UserAccountProfile? = null,
    val formation: FormationSetup = FormationSetup(List(6) { FormationSlotInput(isSupport = it == 2) }),
    val option: BondSolverOption = BondSolverOption(),
    val resolvedQuest: QuestPhaseData? = null,
    val questSummaryOnly: QuestPhaseSummary? = null,
    val questLookupLoading: Boolean = false,
    val questLookupError: String? = null,
    val eventPanel: EventPanelState = EventPanelState(0, null, emptyList(), emptyList()),
    val manualSummary: ManualFormationSummary = ManualFormationSummary(emptyList(), 0, 0),
    val runState: SolverRunUiState = SolverRunUiState.IDLE,
    val solverPhase: SolverPhase? = null,
    val solverResult: BondSolverResult? = null,
    val resultQuest: QuestPhaseData? = null,
    val resultOption: BondSolverOption? = null,
    val resultFormation: FormationSetup? = null,
    val validationError: ValidationError? = null,
    val solverError: String? = null,
    val syncProgress: DatasetSyncProgress? = null,
    val isSyncing: Boolean = false,
    val clearCacheMessage: String? = null,
    val topLoginOptions: TopLoginImportOptions = TopLoginImportOptions(),
    val topLoginPreview: TopLoginPreview? = null,
    val topLoginError: String? = null,
    val pendingSwitchConfirmation: AccountCommitResult.RequiresSwitchConfirmation? = null,
    val applyMasterCostOnImport: Boolean = true,
    val toastMessage: String? = null,
    val initialized: Boolean = false
) {
    val isSolving: Boolean get() = runState == SolverRunUiState.RUNNING
    val needsInitialDataGuide: Boolean get() = initialized && dataset == null && !isSyncing
    val effectiveQuestIsUseGrandBoard: Boolean get() = resolvedQuest?.isUseGrandBoard == true || option.forceGrandBoard
}

interface MainActions {
    fun openRoute(route: AppRoute)
    fun selectTab(tab: MainTab)
    fun consumeToast()

    // Quest & Release Reference
    suspend fun lookupQuestMetadata(questId: Int): QuestMetadataLookupResult
    fun selectResolvedQuest(questId: Int, phase: Int)
    fun retryCurrentQuest()
    fun selectCustomBond(baseBond: Int, isUseGrandBoard: Boolean)
    fun updateReleaseReference(reference: ReleaseReference)
    fun setForceGrandBoard(enabled: Boolean)

    // Formation & Slot Bonus
    fun updateSlot(position: Int, slot: FormationSlotInput)
    fun clearFormation()
    fun updateSlotBonus(position: Int, bonus: SlotCustomBonus)

    // Bond Bonus Settings
    fun setEnableEvent(enabled: Boolean)
    fun setCampaignEnabled(eventId: Int, campaignIdx: Int, enabled: Boolean)
    fun setTeapotTimes(times: Int)
    fun setFrontlineBonus(enabled: Boolean)

    // Solver Limits & Filters
    fun setMaxCost(cost: Int?)
    fun setMaxServants(count: Int)
    fun setMaxGrandServants(limit: Int?)
    fun setSearchFixedAscensions(enabled: Boolean)
    fun setFavoriteSvtOnly(enabled: Boolean)
    fun setMaxBond(maxBond: Int)
    fun setBondNotFullOnly(enabled: Boolean)
    fun setFavoriteSvtEquipOnly(enabled: Boolean)
    fun setExcludedSvts(ids: Set<Int>)
    fun setExcludedCes(ids: Set<Int>)
    fun setSupportAllowedCes(ids: Set<Int>)
    fun setMaxCandidateTeams(limit: Int)

    // Solver Execution & Results
    fun startSolve()
    fun cancelSolve()
    fun dismissValidationError()
    fun applySolvedTeam(team: SolvedTeam)
    suspend fun loadRecipientDetails(team: SolvedTeam, position: Int): RecipientBondDetails?
    suspend fun loadAscensionRequirement(team: SolvedTeam, position: Int): AscensionRequirement?

    // TopLogin Import
    fun updateTopLoginOptions(options: TopLoginImportOptions)
    fun setApplyMasterCostOnImport(enabled: Boolean)
    fun previewTopLoginBytes(rawBytes: ByteArray)
    fun previewTopLoginText(text: String)
    fun commitTopLoginImport(allowAccountSwitch: Boolean = false)
    fun dismissSwitchConfirmation()
    fun clearTopLoginPreview()

    // Data Sync & HostConfig
    fun updateHostConfig(hosts: HostConfig)
    fun resetHostConfig()
    fun startSync(forceFull: Boolean = false)
    fun cancelSync()
    fun clearRawCache()
}
