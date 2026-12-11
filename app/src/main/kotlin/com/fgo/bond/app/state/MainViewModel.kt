package com.fgo.bond.app.state

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.fgo.bond.core.model.*
import com.fgo.bond.core.rules.BondEventInspector
import com.fgo.bond.core.rules.BondReleaseRules
import com.fgo.bond.core.rules.BondValidationException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.concurrent.atomic.AtomicLong

class MainViewModel(
    private val datasetRepository: DatasetRepository,
    private val accountRepository: AccountRepository,
    private val optionStore: FormationOptionStore
) : ViewModel(), MainActions {

    private val _uiState = MutableStateFlow(MainUiState())
    val uiState: StateFlow<MainUiState> = _uiState.asStateFlow()

    private val searchRevision = AtomicLong(0L)
    private var searchJob: Job? = null

    private val questResolveRevision = AtomicLong(0L)
    private var questResolveJob: Job? = null

    private var syncJob: Job? = null

    private var lastPreviewRawBytes: ByteArray? = null

    private val persistChannel = Channel<PersistedFormationState>(Channel.CONFLATED)

    init {
        viewModelScope.launch(Dispatchers.IO) {
            for (snapshot in persistChannel) {
                optionStore.save(snapshot)
            }
        }

        viewModelScope.launch {
            val persisted = optionStore.load()
            val dataset = runCatching { datasetRepository.loadLocal() }.getOrNull()
            val account = runCatching { accountRepository.loadLocal() }.getOrNull()

            val restoredOption = persisted.option.let { opt ->
                if (opt.quest == null) {
                    opt.copy(quest = QuestInput.ResolvedQuest(DEFAULT_QUEST_ID, DEFAULT_QUEST_PHASE))
                } else {
                    opt
                }
            }
            val restoredFormation = normalizeFormation(persisted.formation)
            val normalizedOption = normalizeOption(restoredOption)

            val initialEventPanel = dataset?.let {
                BondEventInspector.inspectEventPanel(it, null, normalizedOption)
            } ?: EMPTY_EVENT_PANEL
            val initialManualSummary = dataset?.let {
                ManualBondCalculator.calculate(it, null, restoredFormation, normalizedOption)
            } ?: EMPTY_MANUAL_SUMMARY

            _uiState.update { state ->
                state.copy(
                    hostConfig = persisted.hosts,
                    dataset = dataset,
                    account = account,
                    formation = restoredFormation,
                    option = normalizedOption,
                    eventPanel = initialEventPanel,
                    manualSummary = initialManualSummary,
                    initialized = true
                )
            }

            schedulePersist()

            when (normalizedOption.quest) {
                is QuestInput.CustomBond -> resolveQuestForCurrentOption()
                is QuestInput.ResolvedQuest -> {
                    if (dataset != null) {
                        resolveQuestForCurrentOption()
                    }
                }
                null -> Unit
            }
        }
    }

    override fun openRoute(route: AppRoute) {
        _uiState.update { it.copy(route = route) }
    }

    override fun selectTab(tab: MainTab) {
        _uiState.update { it.copy(activeTab = tab) }
    }

    override fun consumeToast() {
        _uiState.update { it.copy(toastMessage = null) }
    }

    // region Quest & Release Reference

    override suspend fun lookupQuestMetadata(questId: Int): QuestMetadataLookupResult {
        val hosts = _uiState.value.hostConfig
        return withContext(Dispatchers.IO) {
            try {
                datasetRepository.resolveQuestMetadata(questId, hosts)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                QuestMetadataLookupResult.NetworkError(e.message ?: "关卡查询失败")
            }
        }
    }

    override fun selectResolvedQuest(questId: Int, phase: Int) {
        val safePhase = phase.coerceAtLeast(1)
        updateSharedInput { state ->
            state.copy(
                option = state.option.copy(
                    quest = QuestInput.ResolvedQuest(questId, safePhase),
                    maxGrandServants = null
                ),
                resolvedQuest = null,
                questSummaryOnly = null,
                questLookupError = null
            )
        }
        resolveQuestForCurrentOption()
    }

    override fun retryCurrentQuest() {
        val currentQuest = _uiState.value.option.quest ?: return
        if (currentQuest is QuestInput.CustomBond) {
            selectCustomBond(currentQuest.baseBond, currentQuest.isUseGrandBoard)
            return
        }
        resolveQuestForCurrentOption()
    }

    override fun selectCustomBond(baseBond: Int, isUseGrandBoard: Boolean) {
        val safeBond = baseBond.coerceAtLeast(0)
        questResolveRevision.incrementAndGet()
        questResolveJob?.cancel()
        questResolveJob = null

        val customInput = QuestInput.CustomBond(safeBond, isUseGrandBoard)
        val materialized = datasetRepository.materializeCustomQuest(customInput)

        updateSharedInput { state ->
            val rawOption = state.option.copy(
                quest = customInput,
                maxGrandServants = null,
                releaseReference = if (state.option.releaseReference == ReleaseReference.QUEST_CLOSED_AT) {
                    ReleaseReference.JP
                } else {
                    state.option.releaseReference
                }
            )
            val syncedOption = state.dataset?.let {
                BondEventInspector.syncOptionForQuest(it, materialized, rawOption)
            } ?: rawOption.copy(campaigns = emptyMap())

            state.copy(
                option = syncedOption,
                resolvedQuest = materialized,
                questSummaryOnly = null,
                questLookupLoading = false,
                questLookupError = null
            )
        }
    }

    override fun updateReleaseReference(reference: ReleaseReference) {
        if (_uiState.value.option.releaseReference == reference) return
        updateSharedInput { state ->
            state.copy(option = state.option.copy(releaseReference = reference))
        }
    }

    // endregion

    // region Formation & Slot Bonus

    override fun updateSlot(position: Int, slot: FormationSlotInput) {
        if (position !in 0..5) return
        updateSharedInput { state ->
            val oldSlots = normalizeFormation(state.formation).slots
            val oldSlot = oldSlots[position]
            val nextSlots = oldSlots.toMutableList()
            nextSlots[position] = slot
            if (slot.isSupport && !oldSlot.isSupport) {
                for (index in nextSlots.indices) {
                    if (index == position) continue
                    val other = nextSlots[index]
                    if (other.isSupport && other.servantId == null && other.equip1 == null && other.equip2 == null && other.equip3 == null) {
                        nextSlots[index] = other.copy(isSupport = false, grandSvt = false)
                    }
                }
            }

            val nextBonuses = normalizeOption(state.option).svtBonus.toMutableList()
            val slotCleared = slot.servantId == null &&
                !slot.isSupport &&
                slot.equip1 == null &&
                slot.equip2 == null &&
                slot.equip3 == null &&
                !slot.grandSvt

            if (slotCleared || slot.isSupport) {
                nextBonuses[position] = SlotCustomBonus()
            } else if (slot.servantId != null && slot.servantId != oldSlot.servantId) {
                val owned = state.account?.ownedServants?.get(slot.servantId)?.takeIf { it.owned }
                nextBonuses[position] = nextBonuses[position].copy(
                    isBond15 = owned != null && owned.friendshipRank >= 15,
                    isBondReachLimit = owned?.isReachBondLimit == true
                )
            } else if (slot.servantId == null) {
                nextBonuses[position] = nextBonuses[position].copy(
                    isBond15 = false,
                    isBondReachLimit = false
                )
            }

            state.copy(
                formation = FormationSetup(nextSlots),
                option = state.option.copy(svtBonus = nextBonuses)
            )
        }
    }

    override fun clearFormation() {
        updateSharedInput { state ->
            state.copy(
                formation = FormationSetup(),
                option = state.option.copy(svtBonus = List(6) { SlotCustomBonus() })
            )
        }
    }

    override fun updateSlotBonus(position: Int, bonus: SlotCustomBonus) {
        if (position !in 0..5) return
        val sanitized = bonus.copy(
            addValue = bonus.addValue.coerceAtLeast(0),
            addRate = bonus.addRate.coerceAtLeast(0)
        )
        val current = _uiState.value.option.svtBonus.getOrNull(position)
        if (current == sanitized) return
        updateSharedInput { state ->
            val nextBonuses = normalizeOption(state.option).svtBonus.toMutableList()
            nextBonuses[position] = sanitized
            state.copy(option = state.option.copy(svtBonus = nextBonuses))
        }
    }

    // endregion

    // region Bond Bonus Settings

    override fun setEnableEvent(enabled: Boolean) {
        if (_uiState.value.option.enableEvent == enabled) return
        updateSharedInput { state ->
            state.copy(option = state.option.copy(enableEvent = enabled))
        }
    }

    override fun setCampaignEnabled(eventId: Int, campaignIdx: Int, enabled: Boolean) {
        val current = _uiState.value.option.campaigns[eventId]?.get(campaignIdx)
        if (current == enabled) return
        updateSharedInput { state ->
            val nextCampaigns = state.option.campaigns.toMutableMap()
            val eventMap = (nextCampaigns[eventId] ?: emptyMap()).toMutableMap()
            eventMap[campaignIdx] = enabled
            nextCampaigns[eventId] = eventMap
            state.copy(option = state.option.copy(campaigns = nextCampaigns))
        }
    }

    override fun setTeapotTimes(times: Int) {
        val validTimes = times.coerceIn(1, 3)
        if (_uiState.value.option.teapotTimes == validTimes) return
        // Changing teapot times MUST NOT invalidate or clear existing solver results.
        _uiState.update { state ->
            val nextOption = state.option.copy(teapotTimes = validTimes)
            val nextResultOption = state.resultOption?.copy(teapotTimes = validTimes)
            val nextManualSummary = computeManualSummary(
                dataset = state.dataset,
                quest = state.resolvedQuest,
                formation = state.formation,
                option = nextOption
            )
            state.copy(
                option = nextOption,
                resultOption = nextResultOption,
                manualSummary = nextManualSummary
            )
        }
        schedulePersist()
    }

    override fun setFrontlineBonus(enabled: Boolean) {
        if (_uiState.value.option.frontlineBonus == enabled) return
        updateSharedInput { state ->
            state.copy(option = state.option.copy(frontlineBonus = enabled))
        }
    }

    override fun setForceGrandBoard(enabled: Boolean) {
        if (_uiState.value.option.forceGrandBoard == enabled) return
        updateSharedInput { state ->
            state.copy(option = state.option.copy(forceGrandBoard = enabled))
        }
    }

    // endregion

    // region Solver Limits & Filters

    override fun setMaxCost(cost: Int?) {
        val normalized = cost?.takeIf { it > 0 }
        if (_uiState.value.option.maxCost == normalized) return
        updateSharedInput { state ->
            state.copy(option = state.option.copy(maxCost = normalized))
        }
    }

    override fun setMaxServants(count: Int) {
        val clamped = count.coerceIn(1, 6)
        val curState = _uiState.value
        val hasTrailingSlots = curState.formation.slots.drop(clamped).any { it != FormationSlotInput() }
        val hasTrailingBonuses = curState.option.svtBonus.drop(clamped).any { it != SlotCustomBonus() }
        if (curState.option.maxServants == clamped && !hasTrailingSlots && !hasTrailingBonuses) return

        updateSharedInput { state ->
            val nextSlots = normalizeFormation(state.formation).slots.toMutableList()
            val nextBonuses = normalizeOption(state.option).svtBonus.toMutableList()
            for (index in clamped until 6) {
                nextSlots[index] = FormationSlotInput()
                nextBonuses[index] = SlotCustomBonus()
            }
            state.copy(
                formation = FormationSetup(nextSlots),
                option = state.option.copy(
                    maxServants = clamped,
                    svtBonus = nextBonuses
                )
            )
        }
    }

    override fun setMaxGrandServants(limit: Int?) {
        val normalized = limit?.coerceIn(0, 6)
        if (_uiState.value.option.maxGrandServants == normalized) return
        updateSharedInput { state ->
            state.copy(option = state.option.copy(maxGrandServants = normalized))
        }
    }

    override fun setSearchFixedAscensions(enabled: Boolean) {
        if (_uiState.value.option.searchFixedAscensions == enabled) return
        updateSharedInput { state ->
            state.copy(option = state.option.copy(searchFixedAscensions = enabled))
        }
    }

    override fun setFavoriteSvtOnly(enabled: Boolean) {
        if (_uiState.value.option.favoriteSvtOnly == enabled) return
        updateSharedInput { state ->
            state.copy(option = state.option.copy(favoriteSvtOnly = enabled))
        }
    }

    override fun setMaxBond(maxBond: Int) {
        val clamped = maxBond.coerceIn(0, 15)
        if (_uiState.value.option.maxBond == clamped) return
        updateSharedInput { state ->
            state.copy(option = state.option.copy(maxBond = clamped))
        }
    }

    override fun setBondNotFullOnly(enabled: Boolean) {
        if (_uiState.value.option.bondNotFullOnly == enabled) return
        updateSharedInput { state ->
            state.copy(option = state.option.copy(bondNotFullOnly = enabled))
        }
    }

    override fun setFavoriteSvtEquipOnly(enabled: Boolean) {
        if (_uiState.value.option.favoriteSvtEquipOnly == enabled) return
        updateSharedInput { state ->
            state.copy(option = state.option.copy(favoriteSvtEquipOnly = enabled))
        }
    }

    override fun setExcludedSvts(ids: Set<Int>) {
        if (_uiState.value.option.excludedSvts == ids) return
        updateSharedInput { state ->
            state.copy(option = state.option.copy(excludedSvts = ids))
        }
    }

    override fun setExcludedCes(ids: Set<Int>) {
        if (_uiState.value.option.excludedCes == ids) return
        updateSharedInput { state ->
            state.copy(option = state.option.copy(excludedCes = ids))
        }
    }

    override fun setSupportAllowedCes(ids: Set<Int>) {
        if (_uiState.value.option.supportAllowedCes == ids) return
        updateSharedInput { state ->
            state.copy(option = state.option.copy(supportAllowedCes = ids))
        }
    }

    override fun setMaxCandidateTeams(limit: Int) {
        val clamped = limit.coerceIn(1, 200)
        if (_uiState.value.option.maxCandidateTeams == clamped) return
        updateSharedInput { state ->
            state.copy(option = state.option.copy(maxCandidateTeams = clamped))
        }
    }

    // endregion

    // region Solver Execution & Results

    override fun startSolve() {
        val state = _uiState.value
        if (state.isSolving) return

        val dataset = state.dataset ?: run {
            _uiState.update { it.copy(toastMessage = "请先同步基础游戏数据") }
            return
        }
        val rawQuest = state.resolvedQuest ?: run {
            val hint = if (state.questSummaryOnly != null) {
                "当前仅有本地基础羁绊摘要，请联网解析完整关卡阶段或改用自定义羁绊"
            } else {
                "请先选择并解析完整关卡阶段，或使用自定义基础羁绊"
            }
            _uiState.update { it.copy(toastMessage = hint) }
            return
        }
        val quest = effectiveQuest(rawQuest, state.option) ?: return

        val solveFormation = normalizeFormation(state.formation)
        val solveOption = BondEventInspector.syncOptionForQuest(
            dataset = dataset,
            quest = quest,
            option = normalizeOption(state.option)
        )
        val solveAccount = state.account
        val solver = FormationBondSolver(dataset)

        val validationError = try {
            solver.validateFormation(quest, solveFormation, solveOption, solveAccount)
        } catch (e: BondValidationException) {
            e.error
        } catch (e: Exception) {
            _uiState.update { it.copy(solverError = e.message ?: "编队校验失败") }
            return
        }

        if (validationError != null) {
            _uiState.update { it.copy(validationError = validationError) }
            return
        }

        val revision = searchRevision.incrementAndGet()
        searchJob?.cancel()

        _uiState.update { cur ->
            cur.copy(
                option = solveOption,
                activeTab = MainTab.RESULTS,
                runState = SolverRunUiState.RUNNING,
                solverPhase = SolverPhase.PREPARING,
                solverResult = null,
                resultQuest = quest,
                resultOption = solveOption,
                resultFormation = solveFormation,
                validationError = null,
                solverError = null
            )
        }
        schedulePersist()

        searchJob = viewModelScope.launch {
            try {
                solver.solveProgressively(
                    quest = quest,
                    formation = solveFormation,
                    option = solveOption,
                    account = solveAccount
                ).flowOn(Dispatchers.Default).collect { update ->
                    if (revision != searchRevision.get()) return@collect
                    _uiState.update { cur ->
                        if (revision != searchRevision.get()) return@update cur
                        val nextRunState = when (update.phase) {
                            SolverPhase.PREPARING,
                            SolverPhase.SEARCHING,
                            SolverPhase.PROVEN_COLLECTING_CANDIDATES -> SolverRunUiState.RUNNING
                            SolverPhase.COMPLETED -> SolverRunUiState.COMPLETED
                            SolverPhase.BUDGET_EXHAUSTED -> SolverRunUiState.BUDGET_EXHAUSTED
                            SolverPhase.FAILED -> SolverRunUiState.FAILED
                        }
                        cur.copy(
                            solverPhase = update.phase,
                            runState = nextRunState,
                            solverResult = update.result ?: cur.solverResult,
                            solverError = if (update.phase == SolverPhase.FAILED) {
                                update.errorMessage ?: "求解失败"
                            } else {
                                cur.solverError
                            }
                        )
                    }
                }

                if (revision == searchRevision.get()) {
                    _uiState.update { cur ->
                        if (revision != searchRevision.get() || cur.runState != SolverRunUiState.RUNNING) {
                            cur
                        } else {
                            cur.copy(
                                runState = SolverRunUiState.COMPLETED,
                                solverPhase = SolverPhase.COMPLETED
                            )
                        }
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: BondValidationException) {
                if (revision == searchRevision.get()) {
                    _uiState.update { cur ->
                        if (revision != searchRevision.get()) {
                            cur
                        } else {
                            cur.copy(
                                runState = SolverRunUiState.FAILED,
                                solverPhase = SolverPhase.FAILED,
                                validationError = e.error,
                                solverError = e.error.toString()
                            )
                        }
                    }
                }
            } catch (e: Exception) {
                if (revision == searchRevision.get()) {
                    _uiState.update { cur ->
                        if (revision != searchRevision.get()) {
                            cur
                        } else {
                            cur.copy(
                                runState = SolverRunUiState.FAILED,
                                solverPhase = SolverPhase.FAILED,
                                solverError = e.message ?: e.toString()
                            )
                        }
                    }
                }
            } finally {
                if (revision == searchRevision.get()) {
                    searchJob = null
                }
            }
        }
    }

    override fun cancelSolve() {
        if (!_uiState.value.isSolving) return
        searchRevision.incrementAndGet()
        searchJob?.cancel()
        searchJob = null
        // Preserve the last received solverResult and its provenOptimal flag.
        _uiState.update { cur ->
            if (cur.runState != SolverRunUiState.RUNNING) {
                cur
            } else {
                cur.copy(runState = SolverRunUiState.CANCELLED)
            }
        }
    }

    override fun dismissValidationError() {
        _uiState.update { it.copy(validationError = null) }
    }

    override fun applySolvedTeam(team: SolvedTeam) {
        if (_uiState.value.isSolving) {
            cancelSolve()
        }
        val state = _uiState.value
        val dataset = state.dataset ?: return
        val sourceFormation = state.resultFormation ?: state.formation
        val sourceOption = (state.resultOption ?: state.option).copy(teapotTimes = state.option.teapotTimes)
        val (appliedFormation, appliedOption) = SolvedTeamApplier.applyTo(
            team = team,
            sourceFormation = sourceFormation,
            sourceOption = sourceOption,
            dataset = dataset
        )
        val normalizedFormation = normalizeFormation(appliedFormation)
        val normalizedOption = normalizeOption(appliedOption.copy(teapotTimes = state.option.teapotTimes))
        val quest = state.resolvedQuest
        val manualSummary = computeManualSummary(dataset, quest, normalizedFormation, normalizedOption)
        val eventPanel = computeEventPanel(dataset, quest, normalizedOption)

        _uiState.update { cur ->
            cur.copy(
                formation = normalizedFormation,
                option = normalizedOption,
                activeTab = MainTab.TEAM,
                manualSummary = manualSummary,
                eventPanel = eventPanel,
                toastMessage = "已回填求解编队"
            )
        }
        schedulePersist()
    }

    override suspend fun loadRecipientDetails(team: SolvedTeam, position: Int): RecipientBondDetails? {
        val state = _uiState.value
        val dataset = state.dataset ?: return null
        val option = state.resultOption ?: state.option
        val quest = state.resultQuest ?: effectiveQuest(state.resolvedQuest, option) ?: return null
        val formation = state.resultFormation ?: state.formation
        return withContext(Dispatchers.Default) {
            try {
                FormationBondSolver(dataset).recipientDetails(quest, formation, option, team, position)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                null
            }
        }
    }

    override suspend fun loadAscensionRequirement(team: SolvedTeam, position: Int): AscensionRequirement? {
        val state = _uiState.value
        val dataset = state.dataset ?: return null
        val option = state.resultOption ?: state.option
        val quest = state.resultQuest ?: effectiveQuest(state.resolvedQuest, option) ?: return null
        val formation = state.resultFormation ?: state.formation
        return withContext(Dispatchers.Default) {
            try {
                FormationBondSolver(dataset).ascensionRequirement(quest, formation, option, team, position)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                null
            }
        }
    }

    // endregion

    // region TopLogin Import

    override fun updateTopLoginOptions(options: TopLoginImportOptions) {
        _uiState.update { it.copy(topLoginOptions = options) }
        val cachedBytes = lastPreviewRawBytes
        if (cachedBytes != null && _uiState.value.dataset != null) {
            previewTopLoginBytes(cachedBytes)
        }
    }

    override fun setApplyMasterCostOnImport(enabled: Boolean) {
        _uiState.update { it.copy(applyMasterCostOnImport = enabled) }
    }

    override fun previewTopLoginBytes(rawBytes: ByteArray) {
        lastPreviewRawBytes = rawBytes
        val state = _uiState.value
        val dataset = state.dataset ?: run {
            _uiState.update {
                it.copy(
                    topLoginPreview = null,
                    topLoginError = "请先同步基础游戏数据后再导入抓包",
                    pendingSwitchConfirmation = null
                )
            }
            return
        }
        val options = state.topLoginOptions
        viewModelScope.launch {
            val result = withContext(Dispatchers.Default) {
                accountRepository.previewTopLogin(rawBytes, dataset, options)
            }
            result.fold(
                onSuccess = { preview ->
                    _uiState.update {
                        it.copy(
                            topLoginPreview = preview,
                            topLoginError = null,
                            pendingSwitchConfirmation = null
                        )
                    }
                },
                onFailure = { error ->
                    _uiState.update {
                        it.copy(
                            topLoginPreview = null,
                            topLoginError = error.message ?: "解析 toplogin 响应失败",
                            pendingSwitchConfirmation = null
                        )
                    }
                }
            )
        }
    }

    override fun previewTopLoginText(text: String) {
        if (text.isBlank()) {
            _uiState.update {
                it.copy(
                    topLoginPreview = null,
                    topLoginError = "请粘贴或选择 toplogin 响应数据",
                    pendingSwitchConfirmation = null
                )
            }
            return
        }
        previewTopLoginBytes(text.toByteArray(Charsets.UTF_8))
    }

    override fun commitTopLoginImport(allowAccountSwitch: Boolean) {
        val state = _uiState.value
        val preview = state.topLoginPreview ?: return
        val dataset = state.dataset ?: run {
            _uiState.update { it.copy(topLoginError = "基础游戏数据尚未就绪") }
            return
        }
        val applyMasterCost = state.applyMasterCostOnImport

        viewModelScope.launch {
            val commitResult = accountRepository.commitImport(
                preview = preview,
                dataset = dataset,
                allowAccountSwitch = allowAccountSwitch,
                applyMasterCost = applyMasterCost
            )
            when (commitResult) {
                is AccountCommitResult.Committed -> {
                    lastPreviewRawBytes = null
                    val hadSearch = _uiState.value.isSolving || _uiState.value.solverResult != null
                    cancelSearchInternal()

                    _uiState.update { cur ->
                        val nextOption = if (commitResult.appliedMasterCost != null) {
                            cur.option.copy(maxCost = commitResult.appliedMasterCost)
                        } else {
                            cur.option
                        }
                        val nextManualSummary = computeManualSummary(
                            dataset = cur.dataset,
                            quest = cur.resolvedQuest,
                            formation = cur.formation,
                            option = nextOption
                        )
                        val nextEventPanel = computeEventPanel(
                            dataset = cur.dataset,
                            quest = cur.resolvedQuest,
                            option = nextOption
                        )
                        val toast = when {
                            hadSearch -> MSG_INPUT_CHANGED_CLEARED
                            commitResult.appliedMasterCost != null ->
                                "账号导入成功，已同步最大 COST ${commitResult.appliedMasterCost}"
                            else -> "账号导入成功"
                        }
                        cur.copy(
                            route = AppRoute.MAIN,
                            account = commitResult.profile,
                            option = nextOption,
                            manualSummary = nextManualSummary,
                            eventPanel = nextEventPanel,
                            runState = SolverRunUiState.IDLE,
                            solverPhase = null,
                            solverResult = null,
                            resultQuest = null,
                            resultOption = null,
                            resultFormation = null,
                            validationError = null,
                            solverError = null,
                            topLoginPreview = null,
                            topLoginError = null,
                            pendingSwitchConfirmation = null,
                            toastMessage = toast
                        )
                    }
                    schedulePersist()
                }
                is AccountCommitResult.RequiresSwitchConfirmation -> {
                    _uiState.update {
                        it.copy(
                            pendingSwitchConfirmation = commitResult,
                            topLoginError = null
                        )
                    }
                }
                is AccountCommitResult.Rejected -> {
                    _uiState.update {
                        it.copy(
                            pendingSwitchConfirmation = null,
                            topLoginError = commitResult.reason
                        )
                    }
                }
            }
        }
    }

    override fun dismissSwitchConfirmation() {
        _uiState.update { it.copy(pendingSwitchConfirmation = null) }
    }

    override fun clearTopLoginPreview() {
        lastPreviewRawBytes = null
        _uiState.update {
            it.copy(
                topLoginPreview = null,
                topLoginError = null,
                pendingSwitchConfirmation = null
            )
        }
    }

    // endregion

    // region Data Sync & HostConfig

    override fun updateHostConfig(hosts: HostConfig) {
        val cleaned = HostConfig(
            dataPrimary = hosts.dataPrimary.trim(),
            dataFallback = hosts.dataFallback.trim(),
            atlasApiPrimary = hosts.atlasApiPrimary.trim(),
            atlasApiFallback = hosts.atlasApiFallback.trim(),
            atlasAssetPrimary = hosts.atlasAssetPrimary.trim(),
            atlasAssetFallback = hosts.atlasAssetFallback.trim()
        )
        _uiState.update { it.copy(hostConfig = cleaned) }
        schedulePersist()
    }

    override fun resetHostConfig() {
        _uiState.update {
            it.copy(
                hostConfig = HostConfig(),
                toastMessage = "已恢复默认国内镜像源配置"
            )
        }
        schedulePersist()
    }

    override fun startSync(forceFull: Boolean) {
        if (_uiState.value.isSyncing) return
        val hosts = _uiState.value.hostConfig
        _uiState.update {
            it.copy(
                isSyncing = true,
                syncProgress = DatasetSyncProgress.CheckingVersion,
                clearCacheMessage = null
            )
        }
        syncJob = viewModelScope.launch {
            try {
                datasetRepository.syncFromRemote(hosts = hosts, forceFull = forceFull).collect { progress ->
                    when (progress) {
                        DatasetSyncProgress.AlreadyRunning -> {
                            _uiState.update { it.copy(syncProgress = progress) }
                        }
                        DatasetSyncProgress.CheckingVersion,
                        is DatasetSyncProgress.Downloading,
                        DatasetSyncProgress.Compiling -> {
                            _uiState.update { it.copy(isSyncing = true, syncProgress = progress) }
                        }
                        is DatasetSyncProgress.Completed -> {
                            handleSyncCompleted(progress)
                        }
                        is DatasetSyncProgress.Error -> {
                            _uiState.update { it.copy(isSyncing = false, syncProgress = progress) }
                        }
                    }
                }
                _uiState.update { if (it.isSyncing) it.copy(isSyncing = false) else it }
            } catch (e: CancellationException) {
                _uiState.update { it.copy(isSyncing = false, syncProgress = null) }
                throw e
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(
                        isSyncing = false,
                        syncProgress = DatasetSyncProgress.Error(e.message ?: "数据同步失败")
                    )
                }
            } finally {
                syncJob = null
            }
        }
    }

    override fun cancelSync() {
        syncJob?.cancel()
        syncJob = null
        _uiState.update {
            it.copy(
                isSyncing = false,
                syncProgress = null,
                toastMessage = "已取消数据同步"
            )
        }
    }

    override fun clearRawCache() {
        viewModelScope.launch {
            val message = try {
                when (datasetRepository.clearRawCache()) {
                    ClearCacheResult.CLEARED -> "原始分片缓存已清理"
                    ClearCacheResult.BUSY -> "数据同步进行中，暂无法清理缓存"
                }
            } catch (e: Exception) {
                "清理缓存失败：${e.message ?: "未知错误"}"
            }
            _uiState.update { it.copy(clearCacheMessage = message) }
        }
    }

    // endregion

    override fun onCleared() {
        super.onCleared()
        searchRevision.incrementAndGet()
        searchJob?.cancel()
        questResolveRevision.incrementAndGet()
        questResolveJob?.cancel()
        syncJob?.cancel()
        persistChannel.close()
    }

    // region Internal Helpers

    private fun handleSyncCompleted(progress: DatasetSyncProgress.Completed) {
        val prevState = _uiState.value
        val hadDataset = prevState.dataset != null
        val hadSearch = prevState.isSolving || prevState.solverResult != null

        if (progress.changed) {
            cancelSearchInternal()
            _uiState.update { cur ->
                val newDataset = progress.dataset
                val nextEventPanel = computeEventPanel(newDataset, cur.resolvedQuest, cur.option)
                val nextManualSummary = computeManualSummary(newDataset, cur.resolvedQuest, cur.formation, cur.option)
                cur.copy(
                    isSyncing = false,
                    syncProgress = progress,
                    dataset = newDataset,
                    eventPanel = nextEventPanel,
                    manualSummary = nextManualSummary,
                    runState = SolverRunUiState.IDLE,
                    solverPhase = null,
                    solverResult = null,
                    resultQuest = null,
                    resultOption = null,
                    resultFormation = null,
                    validationError = null,
                    solverError = null,
                    toastMessage = if (hadSearch) MSG_INPUT_CHANGED_CLEARED else "基础游戏数据已更新"
                )
            }
            resolveQuestForCurrentOption()
        } else {
            _uiState.update { cur ->
                val newDataset = progress.dataset
                val nextEventPanel = computeEventPanel(newDataset, cur.resolvedQuest, cur.option)
                val nextManualSummary = computeManualSummary(newDataset, cur.resolvedQuest, cur.formation, cur.option)
                cur.copy(
                    isSyncing = false,
                    syncProgress = progress,
                    dataset = newDataset,
                    eventPanel = nextEventPanel,
                    manualSummary = nextManualSummary,
                    toastMessage = "本地数据已是最新版本"
                )
            }
            if (!hadDataset || _uiState.value.resolvedQuest == null) {
                resolveQuestForCurrentOption()
            }
        }
    }

    private fun resolveQuestForCurrentOption() {
        val revision = questResolveRevision.incrementAndGet()
        questResolveJob?.cancel()
        questResolveJob = null

        val questInput = _uiState.value.option.quest
        if (questInput == null) {
            _uiState.update { cur ->
                cur.copy(
                    resolvedQuest = null,
                    questSummaryOnly = null,
                    questLookupLoading = false,
                    questLookupError = null,
                    eventPanel = computeEventPanel(cur.dataset, null, cur.option),
                    manualSummary = computeManualSummary(cur.dataset, null, cur.formation, cur.option)
                )
            }
            return
        }

        if (questInput is QuestInput.CustomBond) {
            val safeInput = questInput.copy(baseBond = questInput.baseBond.coerceAtLeast(0))
            val materialized = datasetRepository.materializeCustomQuest(safeInput)
            _uiState.update { cur ->
                val baseOption = if (cur.option.releaseReference == ReleaseReference.QUEST_CLOSED_AT) {
                    cur.option.copy(releaseReference = ReleaseReference.JP)
                } else {
                    cur.option
                }
                val syncedOption = cur.dataset?.let {
                    BondEventInspector.syncOptionForQuest(it, materialized, baseOption)
                } ?: baseOption.copy(campaigns = emptyMap())
                cur.copy(
                    option = syncedOption,
                    resolvedQuest = materialized,
                    questSummaryOnly = null,
                    questLookupLoading = false,
                    questLookupError = null,
                    eventPanel = computeEventPanel(cur.dataset, materialized, syncedOption),
                    manualSummary = computeManualSummary(cur.dataset, materialized, cur.formation, syncedOption)
                )
            }
            schedulePersist()
            return
        }

        val resolvedInput = when (questInput) {
            is QuestInput.ResolvedQuest -> questInput
            is QuestInput.CustomBond -> return
        }
        _uiState.update {
            it.copy(
                questLookupLoading = true,
                questLookupError = null
            )
        }

        questResolveJob = viewModelScope.launch {
            val hosts = _uiState.value.hostConfig
            val lookupResult = try {
                datasetRepository.resolveQuestPhase(resolvedInput.questId, resolvedInput.phase, hosts)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                QuestPhaseLookupResult.NetworkError(e.message ?: "关卡阶段获取失败")
            }

            if (revision != questResolveRevision.get()) return@launch

            when (lookupResult) {
                is QuestPhaseLookupResult.Full -> {
                    val quest = lookupResult.questPhase
                    _uiState.update { cur ->
                        val refAdjusted = if (!BondReleaseRules.hasClosingDate(quest) &&
                            cur.option.releaseReference == ReleaseReference.QUEST_CLOSED_AT
                        ) {
                            cur.option.copy(releaseReference = ReleaseReference.JP)
                        } else {
                            cur.option
                        }
                        val syncedOption = cur.dataset?.let {
                            BondEventInspector.syncOptionForQuest(it, quest, refAdjusted)
                        } ?: refAdjusted
                        cur.copy(
                            option = syncedOption,
                            resolvedQuest = quest,
                            questSummaryOnly = null,
                            questLookupLoading = false,
                            questLookupError = null,
                            eventPanel = computeEventPanel(cur.dataset, quest, syncedOption),
                            manualSummary = computeManualSummary(cur.dataset, quest, cur.formation, syncedOption)
                        )
                    }
                    schedulePersist()
                }
                is QuestPhaseLookupResult.SummaryOnly -> {
                    // Keep option.quest for retry and preview base bond via questSummaryOnly;
                    // resolvedQuest remains null so solver cannot start on incomplete phase data.
                    val errorMsg = lookupResult.networkError?.takeIf { it.isNotBlank() }
                        ?: "仅获取到本地基础羁绊摘要，完整关卡阶段数据未就绪，请联网重试"
                    _uiState.update { cur ->
                        cur.copy(
                            resolvedQuest = null,
                            questSummaryOnly = lookupResult.summary,
                            questLookupLoading = false,
                            questLookupError = errorMsg,
                            eventPanel = computeEventPanel(cur.dataset, null, cur.option),
                            manualSummary = computeManualSummary(cur.dataset, null, cur.formation, cur.option)
                        )
                    }
                }
                QuestPhaseLookupResult.NotFound -> {
                    _uiState.update { cur ->
                        cur.copy(
                            resolvedQuest = null,
                            questSummaryOnly = null,
                            questLookupLoading = false,
                            questLookupError = "未找到关卡 ${resolvedInput.questId}（阶段 ${resolvedInput.phase}）",
                            eventPanel = computeEventPanel(cur.dataset, null, cur.option),
                            manualSummary = computeManualSummary(cur.dataset, null, cur.formation, cur.option)
                        )
                    }
                }
                is QuestPhaseLookupResult.NetworkError -> {
                    _uiState.update { cur ->
                        cur.copy(
                            resolvedQuest = null,
                            questSummaryOnly = null,
                            questLookupLoading = false,
                            questLookupError = lookupResult.message.ifBlank { "网络错误，无法获取关卡阶段数据" },
                            eventPanel = computeEventPanel(cur.dataset, null, cur.option),
                            manualSummary = computeManualSummary(cur.dataset, null, cur.formation, cur.option)
                        )
                    }
                }
            }
        }
    }

    private fun updateSharedInput(transform: (MainUiState) -> MainUiState) {
        val prev = _uiState.value
        val hadSearch = prev.isSolving || prev.solverResult != null
        cancelSearchInternal()

        _uiState.update { cur ->
            val updated = transform(cur)
            val nextEventPanel = computeEventPanel(updated.dataset, updated.resolvedQuest, updated.option)
            val nextManualSummary = computeManualSummary(
                dataset = updated.dataset,
                quest = updated.resolvedQuest,
                formation = updated.formation,
                option = updated.option
            )
            updated.copy(
                eventPanel = nextEventPanel,
                manualSummary = nextManualSummary,
                runState = SolverRunUiState.IDLE,
                solverPhase = null,
                solverResult = null,
                resultQuest = null,
                resultOption = null,
                resultFormation = null,
                validationError = null,
                solverError = null,
                toastMessage = if (hadSearch) MSG_INPUT_CHANGED_CLEARED else updated.toastMessage
            )
        }
        schedulePersist()
    }

    private fun cancelSearchInternal() {
        searchRevision.incrementAndGet()
        searchJob?.cancel()
        searchJob = null
    }

    private fun schedulePersist() {
        val state = _uiState.value
        if (!state.initialized) return
        persistChannel.trySend(
            PersistedFormationState(
                formation = state.formation,
                option = state.option,
                hosts = state.hostConfig,
                initializedSupportOnce = true
            )
        )
    }

    private fun computeEventPanel(
        dataset: CompactBondDataset?,
        quest: QuestPhaseData?,
        option: BondSolverOption
    ): EventPanelState = if (dataset != null) {
        BondEventInspector.inspectEventPanel(dataset, quest, option)
    } else {
        EMPTY_EVENT_PANEL
    }

    private fun effectiveQuest(quest: QuestPhaseData?, option: BondSolverOption): QuestPhaseData? =
        if (quest != null && option.forceGrandBoard && !quest.isUseGrandBoard) {
            quest.copy(isUseGrandBoard = true)
        } else {
            quest
        }

    private fun computeManualSummary(
        dataset: CompactBondDataset?,
        quest: QuestPhaseData?,
        formation: FormationSetup,
        option: BondSolverOption
    ): ManualFormationSummary = if (dataset != null) {
        ManualBondCalculator.calculate(dataset, effectiveQuest(quest, option), formation, option)
    } else {
        EMPTY_MANUAL_SUMMARY
    }

    private fun normalizeFormation(formation: FormationSetup): FormationSetup =
        FormationSetup(List(6) { index -> formation.slots.getOrNull(index) ?: FormationSlotInput() })

    private fun normalizeOption(option: BondSolverOption): BondSolverOption = option.copy(
        svtBonus = List(6) { index -> option.svtBonus.getOrNull(index) ?: SlotCustomBonus() },
        teapotTimes = option.teapotTimes.coerceIn(1, 3),
        maxServants = option.maxServants.coerceIn(1, 6),
        maxBond = option.maxBond.coerceIn(0, 15),
        maxCandidateTeams = option.maxCandidateTeams.coerceIn(1, 200),
        maxGrandServants = option.maxGrandServants?.coerceIn(0, 6)
    )

    companion object {
        private const val DEFAULT_QUEST_ID = 94137202
        private const val DEFAULT_QUEST_PHASE = 1
        private const val MSG_INPUT_CHANGED_CLEARED = "输入已变更，先前求解结果已清空"
        private val EMPTY_EVENT_PANEL = EventPanelState(0, null, emptyList(), emptyList())
        private val EMPTY_MANUAL_SUMMARY = ManualFormationSummary(emptyList(), 0, 0)
    }
}
