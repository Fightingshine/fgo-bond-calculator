@file:OptIn(ExperimentalLayoutApi::class)

package com.fgo.bond.app.ui.results

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.outlined.Cancel
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.Groups
import androidx.compose.material.icons.outlined.HourglassEmpty
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.PersonOutline
import androidx.compose.material.icons.outlined.Place
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.SearchOff
import androidx.compose.material.icons.outlined.Style
import androidx.compose.material.icons.outlined.Verified
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.SnapshotStateMap
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.fgo.bond.app.state.MainActions
import com.fgo.bond.app.state.MainTab
import com.fgo.bond.app.state.MainUiState
import com.fgo.bond.app.state.SolverRunUiState
import com.fgo.bond.app.ui.components.CraftEssenceBorderedCard
import com.fgo.bond.app.ui.components.FivePercentBondCeCard
import com.fgo.bond.app.ui.components.ServantBorderedCard
import com.fgo.bond.app.ui.pickers.collapseCeIdsForDisplay
import com.fgo.bond.app.ui.pickers.countDistinctSelectedEntries
import com.fgo.bond.core.model.AscensionRequirement
import com.fgo.bond.core.model.BondEffectData
import com.fgo.bond.core.model.BondEffectScope
import com.fgo.bond.core.model.BondSolverOption
import com.fgo.bond.core.model.BondSolverResult
import com.fgo.bond.core.model.CandidateCesSummary
import com.fgo.bond.core.model.CompactBondDataset
import com.fgo.bond.core.model.CraftEssenceData
import com.fgo.bond.core.model.FormationSetup
import com.fgo.bond.core.model.HostConfig
import com.fgo.bond.core.model.QuestPhaseData
import com.fgo.bond.core.model.RecipientBondDetails
import com.fgo.bond.core.model.RecipientCeBonus
import com.fgo.bond.core.model.ServantData
import com.fgo.bond.core.model.SolvedCe
import com.fgo.bond.core.model.SolvedSlot
import com.fgo.bond.core.model.SolvedTeam
import com.fgo.bond.core.model.SolverPhase
import com.fgo.bond.core.model.UserAccountProfile
import com.fgo.bond.core.rules.BondCeIdentity
import com.fgo.bond.core.rules.BondEffectExtractor
import com.fgo.bond.core.rules.BondFlatFiveRule
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import java.util.Locale

private const val BOND_15_BONUS_RATE = 250
private const val RESULTS_HELP_TEXT =
    "默认最多保留 100 支候选队伍，按羁绊分段全部展示并自动合并自由位置互换与 5% 礼装等价的重复编队。证明覆盖单类 5% 归并及低 COST 礼装（如 5 COST +50 羁绊的英灵肖像）后的当前设置最高分，较低分分段供多方案对比。\n\n" +
        "除手动固定槽位与助战外，自由从者与自由礼装均不限制具体装备位置（开启前排加成时标「前排」的从者放前排即可）。点击任意从者或礼装可查看加成明细与可替换候选，红线表示存在灵基限制。"

private data class AscensionCacheKey(
    val teamSignature: String,
    val position: Int
)

private data class RankedSolvedTeam(
    val rank: Int,
    val team: SolvedTeam,
    val signature: String
)

private data class ScoreBandGroup(
    val rawTotalBond: Int,
    val teams: List<RankedSolvedTeam>,
    val isBestScore: Boolean,
    val totalTieCount: Int?,
    val allTiesCollected: Boolean
)

private data class SlotDetailRequest(
    val team: SolvedTeam,
    val teamSignature: String,
    val slot: SolvedSlot
)

private sealed interface GroupedFreeCe {
    val count: Int

    data class FlatFive(
        override val count: Int
    ) : GroupedFreeCe

    data class Specific(
        val choice: SolvedCe,
        val ce: CraftEssenceData?,
        override val count: Int,
        val effectLabel: String,
        val candidateIds: List<Int>,
        val variants: Map<Int, Boolean>,
        val sortRate: Int,
        val sortValue: Int
    ) : GroupedFreeCe

    data class EmptySlot(
        override val count: Int
    ) : GroupedFreeCe
}

private data class StatusPresentation(
    val icon: ImageVector,
    val text: String,
    val isError: Boolean = false,
    val isPositive: Boolean = false,
    val isWarning: Boolean = false
)

@Composable
fun SolverResultsTab(
    state: MainUiState,
    actions: MainActions,
    modifier: Modifier = Modifier
) {
    val result = state.solverResult
    val activeQuest = state.resultQuest ?: state.resolvedQuest
    val activeOption = state.resultOption ?: state.option
    val activeFormation = state.resultFormation ?: state.formation
    val displayTeapotTimes = state.option.teapotTimes.coerceIn(1, 3)

    // 引导空状态：尚未开始求解
    if (!state.isSolving && result == null && state.solverError == null && state.runState == SolverRunUiState.IDLE) {
        IdleResultsEmptyState(
            onGoToTeam = { actions.selectTab(MainTab.TEAM) },
            modifier = modifier
        )
        return
    }

    val cacheScopeKey = remember(
        state.dataset?.version?.timestamp,
        activeQuest,
        activeOption.copy(teapotTimes = 1),
        activeFormation
    ) {
        listOf(
            state.dataset?.version?.timestamp,
            activeQuest,
            activeOption.copy(teapotTimes = 1),
            activeFormation
        )
    }
    val ascensionCache = remember(cacheScopeKey) {
        mutableStateMapOf<AscensionCacheKey, AscensionRequirement>()
    }
    val ascensionSemaphore = remember(cacheScopeKey) {
        Semaphore(permits = 3)
    }

    var showStatusDialog by remember { mutableStateOf(false) }
    var candidateCesDialogData by remember { mutableStateOf<CandidateCesSummary?>(null) }
    var selectedSlotRequest by remember { mutableStateOf<SlotDetailRequest?>(null) }
    var selectedFreeCeInfo by remember { mutableStateOf<GroupedFreeCe?>(null) }
    var searchDetailsExpanded by remember { mutableStateOf(false) }

    // 保留全部分段候选并按无固定位置语义去重（含 5% 礼装归并）
    val orderedTeams = remember(result, activeQuest, activeOption, state.dataset) {
        val raw = buildList<SolvedTeam> {
            if (result != null) {
                val best = result.best
                if (result.candidates.isNotEmpty()) {
                    addAll(result.candidates)
                    if (best != null) {
                        val bestKey = teamStableKey(best)
                        if (result.candidates.none { teamStableKey(it) == bestKey }) {
                            add(0, best)
                        }
                    }
                } else if (best != null) {
                    add(best)
                }
            }
        }
        val sorted = raw.sortedByDescending { it.totalBond }
        val seenVisualKeys = HashSet<String>(sorted.size)
        val deduped = ArrayList<SolvedTeam>(sorted.size)
        for (team in sorted) {
            val visualKey = visualUnpinnedKey(
                team = team,
                quest = activeQuest,
                option = activeOption,
                dataset = state.dataset
            )
            if (seenVisualKeys.add(visualKey)) {
                deduped.add(team)
            }
        }
        deduped.mapIndexed { idx, team ->
            RankedSolvedTeam(
                rank = idx + 1,
                team = team,
                signature = teamStableKey(team)
            )
        }
    }

    val bestRawBond = result?.best?.totalBond ?: orderedTeams.firstOrNull()?.team?.totalBond
    val scoreGroups = remember(orderedTeams, result, bestRawBond) {
        orderedTeams
            .groupBy { it.team.totalBond }
            .entries
            .sortedByDescending { it.key }
            .map { (rawBond, groupTeams) ->
                val isBest = bestRawBond != null && rawBond == bestRawBond
                val tieTotal = if (isBest && result != null) {
                    val sumCounts = result.tieGroupCounts.sum()
                    maxOf(sumCounts, result.ties.size, groupTeams.size)
                } else {
                    null
                }
                ScoreBandGroup(
                    rawTotalBond = rawBond,
                    teams = groupTeams,
                    isBestScore = isBest,
                    totalTieCount = tieTotal,
                    allTiesCollected = result?.allTiesCollected == true
                )
            }
    }

    val statusPresentation = remember(state.runState, state.solverPhase, result, state.solverError) {
        buildStatusPresentation(
            runState = state.runState,
            solverPhase = state.solverPhase,
            result = result,
            solverError = state.solverError
        )
    }

    val showDiagnostics = state.isSolving || result != null

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        val supportAllowedCount = remember(activeOption.supportAllowedCes) {
            countDistinctSelectedEntries(activeOption.supportAllowedCes)
        }
        ResultsSummaryCard(
            quest = activeQuest,
            result = result,
            teamCount = orderedTeams.size,
            bandCount = scoreGroups.size,
            teapotTimes = displayTeapotTimes,
            bondNotFullOnly = activeOption.bondNotFullOnly,
            supportAllowedCount = supportAllowedCount,
            isSolving = state.isSolving,
            runState = state.runState,
            status = statusPresentation,
            onStatusClick = { showStatusDialog = true },
            onCancel = { actions.cancelSolve() },
            onShowCandidateCes = { candidateCesDialogData = it }
        )

        LazyColumn(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
            contentPadding = PaddingValues(bottom = 24.dp)
        ) {
            if (showDiagnostics) {
                item(key = "search_details") {
                    SearchDetailsAccordion(
                        result = result,
                        option = activeOption,
                        expanded = searchDetailsExpanded,
                        onToggle = { searchDetailsExpanded = !searchDetailsExpanded }
                    )
                }
            }

            if (orderedTeams.isEmpty() || result == null) {
                item(key = "results_empty_body") {
                    NoTeamsBodyState(
                        isSolving = state.isSolving,
                        runState = state.runState,
                        result = result,
                        solverError = state.solverError,
                        onGoToTeam = { actions.selectTab(MainTab.TEAM) }
                    )
                }
            } else {
                // 展示所有羁绊分段（绝不折叠或仅限最优分段）
                scoreGroups.forEach { group ->
                    item(key = "score_header_${group.rawTotalBond}") {
                        ScoreBandHeader(
                            group = group,
                            bestRawBond = bestRawBond,
                            teapotTimes = displayTeapotTimes
                        )
                    }
                    items(
                        items = group.teams,
                        key = { ranked -> "team_${ranked.rank}_${ranked.signature}" }
                    ) { ranked ->
                        SolvedTeamCard(
                            ranked = ranked,
                            result = result,
                            quest = activeQuest,
                            option = activeOption,
                            formation = activeFormation,
                            dataset = state.dataset,
                            hosts = state.hostConfig,
                            teapotTimes = displayTeapotTimes,
                            ascensionCache = ascensionCache,
                            ascensionSemaphore = ascensionSemaphore,
                            actions = actions,
                            onApply = { actions.applySolvedTeam(ranked.team) },
                            onSlotClick = { slot ->
                                selectedSlotRequest = SlotDetailRequest(
                                    team = ranked.team,
                                    teamSignature = ranked.signature,
                                    slot = slot
                                )
                            },
                            onFreeCeClick = { freeCe ->
                                selectedFreeCeInfo = freeCe
                            }
                        )
                    }
                }
            }
        }
    }

    if (showStatusDialog) {
        StatusDetailsDialog(
            statusText = statusPresentation.text,
            errorText = state.solverError,
            hasResult = result != null,
            onDismiss = { showStatusDialog = false }
        )
    }

    candidateCesDialogData?.let { cesSummary ->
        CandidateCesDialog(
            summary = cesSummary,
            supportAllowedCes = activeOption.supportAllowedCes,
            quest = activeQuest,
            dataset = state.dataset,
            account = state.account,
            hosts = state.hostConfig,
            onDismiss = { candidateCesDialogData = null }
        )
    }

    selectedFreeCeInfo?.let { freeCe ->
        FreeCeInfoDialog(
            freeCe = freeCe,
            quest = activeQuest,
            dataset = state.dataset,
            hosts = state.hostConfig,
            onDismiss = { selectedFreeCeInfo = null }
        )
    }

    selectedSlotRequest?.let { request ->
        SlotDetailDialog(
            request = request,
            quest = activeQuest,
            formation = activeFormation,
            dataset = state.dataset,
            account = state.account,
            hosts = state.hostConfig,
            teapotTimes = displayTeapotTimes,
            ascensionCache = ascensionCache,
            actions = actions,
            onDismiss = { selectedSlotRequest = null }
        )
    }
}

@Composable
private fun IdleResultsEmptyState(
    onGoToTeam: () -> Unit,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .padding(24.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = MaterialTheme.colorScheme.primaryContainer,
                modifier = Modifier.size(64.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Outlined.Search,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(32.dp)
                    )
                }
            }
            Text(
                text = "尚未开始求解",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = "请在编队页点击「求解最大羁绊」开始计算最优编队方案。",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center
            )
            Spacer(modifier = Modifier.height(4.dp))
            Button(
                onClick = onGoToTeam,
                shape = RoundedCornerShape(20.dp)
            ) {
                Icon(
                    imageVector = Icons.Outlined.Edit,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text("返回编队")
            }
        }
    }
}

@Composable
private fun ResultsSummaryCard(
    quest: QuestPhaseData?,
    result: BondSolverResult?,
    teamCount: Int,
    bandCount: Int,
    teapotTimes: Int,
    bondNotFullOnly: Boolean,
    supportAllowedCount: Int,
    isSolving: Boolean,
    runState: SolverRunUiState,
    status: StatusPresentation,
    onStatusClick: () -> Unit,
    onCancel: () -> Unit,
    onShowCandidateCes: (CandidateCesSummary) -> Unit
) {
    val best = result?.best
    val colorScheme = MaterialTheme.colorScheme
    val statusColor = when {
        status.isError -> colorScheme.error
        status.isPositive -> colorScheme.primary
        status.isWarning -> colorScheme.tertiary
        else -> colorScheme.onSurfaceVariant
    }

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 8.dp),
        shape = RoundedCornerShape(12.dp),
        colors = CardDefaults.cardColors(containerColor = colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            // 第一行：关卡与阶段 + 基础羁绊 | 右侧当前最高总羁绊
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.Outlined.Place,
                    contentDescription = null,
                    tint = colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(20.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = formatQuestTitle(quest),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = formatBaseBondLabel(quest?.bond, teapotTimes),
                        style = MaterialTheme.typography.bodySmall,
                        color = colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Spacer(modifier = Modifier.width(12.dp))
                Column(horizontalAlignment = Alignment.End) {
                    Text(
                        text = "最高总羁绊",
                        style = MaterialTheme.typography.labelSmall,
                        color = colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = if (best == null) "—" else formatInt(best.totalBond * teapotTimes),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = colorScheme.primary
                    )
                }
            }

            // 第二行：状态行（点击查看说明）+ 求解中取消按钮
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(6.dp))
                        .clickable(onClick = onStatusClick)
                        .padding(vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = status.icon,
                        contentDescription = null,
                        tint = statusColor,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    val prefix = if (runState != SolverRunUiState.IDLE && (teamCount > 0 || result != null)) {
                        if (bandCount > 1) {
                            "$teamCount 支队伍（$bandCount 个分段）· "
                        } else {
                            "$teamCount 支队伍 · "
                        }
                    } else {
                        ""
                    }
                    Text(
                        text = "$prefix${status.text}",
                        style = MaterialTheme.typography.bodySmall,
                        color = statusColor,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                if (isSolving) {
                    Spacer(modifier = Modifier.width(8.dp))
                    Button(
                        onClick = onCancel,
                        shape = RoundedCornerShape(18.dp),
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
                        modifier = Modifier.height(34.dp)
                    ) {
                        Text(
                            text = "取消",
                            style = MaterialTheme.typography.labelMedium
                        )
                    }
                }
            }

            // 候选池摘要行（从者数 + 礼装 M+ 可点击标签 + 已排满绊 / 助战限定标识）
            val svtIds = result?.candidateSvtIds
            val candidateCes = result?.candidateCes
            if (svtIds != null || candidateCes != null || bondNotFullOnly || supportAllowedCount > 0) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (svtIds != null) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.Outlined.PersonOutline,
                                contentDescription = null,
                                tint = colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = "从者 ${svtIds.size}",
                                style = MaterialTheme.typography.bodySmall,
                                color = colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    if (candidateCes != null) {
                        Row(
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .clickable { onShowCandidateCes(candidateCes) }
                                .padding(horizontal = 4.dp, vertical = 2.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Style,
                                contentDescription = null,
                                tint = colorScheme.primary,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = "礼装 ${candidateCes.traitRestricted.size}+",
                                style = MaterialTheme.typography.bodySmall.copy(
                                    textDecoration = TextDecoration.Underline
                                ),
                                color = colorScheme.primary,
                                fontWeight = FontWeight.Medium
                            )
                        }
                    }
                    if (bondNotFullOnly) {
                        Surface(
                            shape = RoundedCornerShape(999.dp),
                            color = colorScheme.secondaryContainer
                        ) {
                            Text(
                                text = "已排满绊",
                                style = MaterialTheme.typography.labelSmall,
                                color = colorScheme.onSecondaryContainer,
                                fontWeight = FontWeight.Medium,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                            )
                        }
                    }
                    if (supportAllowedCount > 0) {
                        Surface(
                            shape = RoundedCornerShape(999.dp),
                            color = colorScheme.primaryContainer
                        ) {
                            Text(
                                text = "助战限 ${supportAllowedCount} 项",
                                style = MaterialTheme.typography.labelSmall,
                                color = colorScheme.onPrimaryContainer,
                                fontWeight = FontWeight.Medium,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                            )
                        }
                    }
                }
            }

            // 5 格脉冲进度条（求解进行中）
            if (isSolving) {
                DiscreteFiveSegmentPulseBar(modifier = Modifier.fillMaxWidth())
            }
        }
    }
}

@Composable
private fun DiscreteFiveSegmentPulseBar(modifier: Modifier = Modifier) {
    val transition = rememberInfiniteTransition(label = "solverPulseTransition")
    val progress by transition.animateFloat(
        initialValue = 0f,
        targetValue = 5f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1250, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "solverPulseSegment"
    )
    val activeSegment = progress.toInt().coerceIn(0, 4)
    val previousSegment = (activeSegment + 4) % 5
    val primary = MaterialTheme.colorScheme.primary
    val inactive = MaterialTheme.colorScheme.surfaceVariant

    Row(
        modifier = modifier.padding(top = 2.dp),
        horizontalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        for (i in 0 until 5) {
            val segmentColor = when (i) {
                activeSegment -> primary
                previousSegment -> primary.copy(alpha = 0.42f)
                else -> inactive
            }
            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(4.dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(segmentColor)
            )
        }
    }
}

@Composable
private fun SearchDetailsAccordion(
    result: BondSolverResult?,
    option: BondSolverOption,
    expanded: Boolean,
    onToggle: () -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 4.dp),
        shape = RoundedCornerShape(12.dp),
        colors = CardDefaults.cardColors(containerColor = colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp)
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(onClick = onToggle)
                    .padding(horizontal = 14.dp, vertical = 11.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Search details",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Medium,
                    color = colorScheme.onSurface,
                    modifier = Modifier.weight(1f)
                )
                if (result != null && !expanded) {
                    Text(
                        text = "${if (result.isCeFirst) "CE-First" else "General"} · ${formatElapsedMs(result.elapsedMs)}",
                        style = MaterialTheme.typography.labelSmall,
                        color = colorScheme.onSurfaceVariant
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                }
                Icon(
                    imageVector = if (expanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                    contentDescription = if (expanded) "收起搜索详情" else "展开搜索详情",
                    tint = colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(20.dp)
                )
            }

            AnimatedVisibility(visible = expanded) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 14.dp, end = 14.dp, bottom = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    HorizontalDivider(color = colorScheme.outlineVariant.copy(alpha = 0.55f))
                    Spacer(modifier = Modifier.height(2.dp))

                    val methodText = when {
                        result == null -> "—"
                        result.isCeFirst -> "CE-First"
                        else -> "General"
                    }
                    val visitedText = result?.visitedNodes?.let(::formatInt) ?: "—"
                    val combinationsText = result?.possibleCombinations?.let(::formatInt) ?: "—"
                    val elapsedText = result?.elapsedMs?.let(::formatElapsedMs) ?: "—"
                    val costText = if (result == null) {
                        "—"
                    } else {
                        val maxText = if (result.maxCost == Int.MAX_VALUE) "不限" else formatInt(result.maxCost)
                        "${result.fixedCost} / $maxText"
                    }

                    DiagnosticRow("搜索路径", methodText)
                    DiagnosticRow("已访问节点", visitedText)
                    DiagnosticRow("理论组合数", combinationsText)
                    DiagnosticRow("耗时", elapsedText)
                    DiagnosticRow("固定 COST / COST 上限", costText)
                    DiagnosticRow("排除已满羁绊", if (option.bondNotFullOnly) "是" else "否")
                    DiagnosticRow("羁绊上限筛选", if (option.maxBond <= 0) "不限" else "< ${option.maxBond}")
                    DiagnosticRow(
                        "助战礼装候选",
                        if (option.supportAllowedCes.isEmpty()) "不限" else "限定 ${countDistinctSelectedEntries(option.supportAllowedCes)} 项"
                    )
                    DiagnosticRow("从者等价类", result?.servantClassCount?.let(::formatInt) ?: "—")
                    DiagnosticRow("礼装等价类", result?.ownedCeClassCount?.let(::formatInt) ?: "—")
                    DiagnosticRow(
                        "位置无关礼装类",
                        result?.placementInvariantCeClassCount?.let(::formatInt) ?: "—"
                    )
                    DiagnosticRow("接收配置数", result?.receiverProfileCount?.let(::formatInt) ?: "—")
                    DiagnosticRow("条目数", result?.itemCount?.let(::formatInt) ?: "—")
                    DiagnosticRow(
                        "已证明最优",
                        when (result?.provenOptimal) {
                            true -> "是"
                            false -> "否"
                            null -> "—"
                        }
                    )
                    DiagnosticRow(
                        "已收集全同分",
                        when (result?.allTiesCollected) {
                            true -> "是"
                            false -> "否"
                            null -> "—"
                        }
                    )

                    Spacer(modifier = Modifier.height(4.dp))
                    HorizontalDivider(color = colorScheme.outlineVariant.copy(alpha = 0.5f))
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = RESULTS_HELP_TEXT,
                        style = MaterialTheme.typography.bodySmall,
                        color = colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}

@Composable
private fun DiagnosticRow(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(modifier = Modifier.width(12.dp))
        Text(
            text = value,
            style = MaterialTheme.typography.bodySmall,
            fontWeight = FontWeight.Medium,
            color = MaterialTheme.colorScheme.onSurface
        )
    }
}

@Composable
private fun NoTeamsBodyState(
    isSolving: Boolean,
    runState: SolverRunUiState,
    result: BondSolverResult?,
    solverError: String?,
    onGoToTeam: () -> Unit
) {
    if (isSolving) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 36.dp, horizontal = 24.dp),
            contentAlignment = Alignment.Center
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                CircularProgressIndicator(modifier = Modifier.size(28.dp), strokeWidth = 2.5.dp)
                Text(
                    text = "正在探索候选编队，找到可行解后将实时展示…",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center
                )
            }
        }
        return
    }

    val (icon, title, subtitle) = when {
        runState == SolverRunUiState.FAILED || solverError != null -> Triple(
            Icons.Outlined.ErrorOutline,
            "求解未能完成",
            solverError ?: "求解过程中发生错误，请返回编队页检查配置后重试。"
        )
        result?.provenOptimal == true && result.best == null -> Triple(
            Icons.Outlined.Groups,
            "当前条件下无可行编队",
            "已遍历当前限制与筛选下的候选空间，未能组成满足 COST 与关卡限制的队伍。可放宽 COST、羁绊或筛选条件后重试。"
        )
        runState == SolverRunUiState.BUDGET_EXHAUSTED -> Triple(
            Icons.Outlined.Info,
            "搜索预算耗尽，未找到可行编队",
            "未证明全局最优，建议固定部分核心槽位或缩小候选池范围后重新求解。"
        )
        runState == SolverRunUiState.CANCELLED -> Triple(
            Icons.Outlined.Cancel,
            "求解已取消，尚未产生候选队伍",
            "可返回编队页调整配置后重新开始求解。"
        )
        else -> Triple(
            Icons.Outlined.SearchOff,
            "暂无候选队伍",
            "请返回编队页点击「求解最大羁绊」。"
        )
    }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 24.dp, vertical = 32.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (runState == SolverRunUiState.FAILED) {
                    MaterialTheme.colorScheme.error
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
                modifier = Modifier.size(38.dp)
            )
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
                textAlign = TextAlign.Center
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center
            )
            FilledTonalButton(
                onClick = onGoToTeam,
                shape = RoundedCornerShape(18.dp),
                colors = ButtonDefaults.filledTonalButtonColors(
                    containerColor = MaterialTheme.colorScheme.secondaryContainer,
                    contentColor = MaterialTheme.colorScheme.primary
                )
            ) {
                Icon(
                    imageVector = Icons.Outlined.Edit,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text("返回编队调整")
            }
        }
    }
}

@Composable
private fun ScoreBandHeader(
    group: ScoreBandGroup,
    bestRawBond: Int?,
    teapotTimes: Int
) {
    val colorScheme = MaterialTheme.colorScheme
    val displayBond = group.rawTotalBond * teapotTimes
    val diffDisplay = if (bestRawBond != null) (group.rawTotalBond - bestRawBond) * teapotTimes else 0

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 5.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = "${formatInt(displayBond)} 羁绊",
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.Bold,
            color = colorScheme.primary
        )
        Spacer(modifier = Modifier.width(8.dp))
        if (group.isBestScore) {
            Surface(
                shape = RoundedCornerShape(6.dp),
                color = colorScheme.primaryContainer
            ) {
                Text(
                    text = "最优分段",
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Medium,
                    color = colorScheme.onPrimaryContainer,
                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                )
            }
        } else if (diffDisplay != 0) {
            Surface(
                shape = RoundedCornerShape(6.dp),
                color = colorScheme.surfaceVariant
            ) {
                Text(
                    text = "较最高 ${formatInt(diffDisplay)}",
                    style = MaterialTheme.typography.labelSmall,
                    color = colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                )
            }
        }
        Spacer(modifier = Modifier.weight(1f))
        val countLabel = if (group.isBestScore && group.totalTieCount != null &&
            (group.totalTieCount > group.teams.size || !group.allTiesCollected)
        ) {
            val plus = if (!group.allTiesCollected) "+" else ""
            "共 ${group.teams.size} 队 · 同分 ${group.totalTieCount}$plus"
        } else {
            "共 ${group.teams.size} 队"
        }
        Text(
            text = countLabel,
            style = MaterialTheme.typography.labelSmall,
            color = colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun SolvedTeamCard(
    ranked: RankedSolvedTeam,
    result: BondSolverResult,
    quest: QuestPhaseData?,
    option: BondSolverOption,
    formation: FormationSetup,
    dataset: CompactBondDataset?,
    hosts: HostConfig,
    teapotTimes: Int,
    ascensionCache: SnapshotStateMap<AscensionCacheKey, AscensionRequirement>,
    ascensionSemaphore: Semaphore,
    actions: MainActions,
    onApply: () -> Unit,
    onSlotClick: (SolvedSlot) -> Unit,
    onFreeCeClick: (GroupedFreeCe) -> Unit
) {
    val team = ranked.team
    val displaySlots = remember(team) {
        team.previewSlots.ifEmpty { team.slots }.sortedBy { it.position }
    }

    // 固定位：固定从者、助战位、或用户手动固定了礼装的槽位
    val fixedSlots = remember(displaySlots) {
        displaySlots.filter { it.fixedServant || it.isSupport || it.fixedEquip1 || it.fixedEquip3 }
    }

    // 自由从者：所有非助战、非固定从者且已分配从者的槽位
    val freeServantSlots = remember(displaySlots, option.frontlineBonus) {
        val list = displaySlots.filter { !it.isSupport && !it.fixedServant && it.servantId != null }
        if (option.frontlineBonus) {
            list.sortedWith(compareBy<SolvedSlot> { if (it.position < 3) 0 else 1 }.thenBy { it.position })
        } else {
            list
        }
    }

    // 自由礼装：所有自有槽位上由求解器自动分配的 equip1 与（冠位开启时的）equip3，以及为省 COST 主动留空的常规礼装位
    val groupedFreeCes = remember(displaySlots, quest, dataset) {
        groupFreeCraftEssences(
            slots = displaySlots,
            quest = quest,
            dataset = dataset
        )
    }
    val emptyOwnEquip1Count = remember(displaySlots) {
        displaySlots.count { !it.isSupport && it.servantId != null && !it.fixedEquip1 && it.equip1 == null }
    }
    val freeGrandCeCount = remember(displaySlots) {
        displaySlots.count { !it.isSupport && it.enableGrand && !it.fixedEquip3 && it.equip3 != null }
    }

    val displayScore = team.totalBond * teapotTimes
    val ownSlotsCount = (option.maxServants.coerceIn(1, 6) - displaySlots.count { it.isSupport }).coerceAtLeast(0)
    val teamBaseBond = (quest?.bond ?: 0) * ownSlotsCount
    val multiplierText = formatMultiplier(displayScore, teamBaseBond)
    val maxCostText = if (result.maxCost == Int.MAX_VALUE) "∞" else result.maxCost.toString()
    val baseDisplayBond = (quest?.bond ?: 0) * teapotTimes
    val hasFrontlineFree = option.frontlineBonus && freeServantSlots.any { it.position < 3 }

    val colorScheme = MaterialTheme.colorScheme

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 4.dp),
        shape = RoundedCornerShape(12.dp),
        colors = CardDefaults.cardColors(containerColor = colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 11.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // (a) 卡片头部：#排名 + 总羁绊 + 倍率 + COST + Chaldea 色调「应用到编队」胶囊按钮
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Surface(
                            shape = RoundedCornerShape(5.dp),
                            color = colorScheme.surfaceVariant
                        ) {
                            Text(
                                text = "#${ranked.rank}",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.5.dp)
                            )
                        }
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = formatInt(displayScore),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = colorScheme.onSurface
                        )
                        if (multiplierText != null) {
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = multiplierText,
                                style = MaterialTheme.typography.labelSmall,
                                color = colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = "COST ${team.totalCost}/$maxCostText",
                        style = MaterialTheme.typography.labelSmall,
                        color = colorScheme.onSurfaceVariant
                    )
                }

                FilledTonalButton(
                    onClick = onApply,
                    shape = RoundedCornerShape(18.dp),
                    colors = ButtonDefaults.filledTonalButtonColors(
                        containerColor = colorScheme.secondaryContainer,
                        contentColor = colorScheme.primary
                    ),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp),
                    modifier = Modifier.height(34.dp)
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Check,
                        contentDescription = null,
                        modifier = Modifier.size(15.dp)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = "应用到编队",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }

            // (b) 固定位区域（如有固定从者 / 助战 / 固定礼装）
            if (fixedSlots.isNotEmpty()) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    TeamSectionLabel(text = "固定位")
                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        fixedSlots.forEach { slot ->
                            FixedSlotTile(
                                team = team,
                                teamSignature = ranked.signature,
                                slot = slot,
                                quest = quest,
                                formation = formation,
                                dataset = dataset,
                                hosts = hosts,
                                baseDisplayBond = baseDisplayBond,
                                teapotTimes = teapotTimes,
                                ascensionCache = ascensionCache,
                                ascensionSemaphore = ascensionSemaphore,
                                actions = actions,
                                onSlotClick = onSlotClick
                            )
                        }
                    }
                }
            }

            // (c) 自由从者区域（不限位置，前排加成开启时标注前排）
            if (freeServantSlots.isNotEmpty()) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    TeamSectionLabel(
                        text = if (hasFrontlineFree) {
                            "自由从者（标「前排」者放前排吃+20%）"
                        } else {
                            "自由从者（不限位置）"
                        }
                    )
                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        freeServantSlots.forEach { slot ->
                            FreeServantTile(
                                team = team,
                                teamSignature = ranked.signature,
                                slot = slot,
                                showFrontlineBadge = option.frontlineBonus && slot.position < 3,
                                dataset = dataset,
                                hosts = hosts,
                                baseDisplayBond = baseDisplayBond,
                                teapotTimes = teapotTimes,
                                ascensionCache = ascensionCache,
                                ascensionSemaphore = ascensionSemaphore,
                                actions = actions,
                                onSlotClick = onSlotClick
                            )
                        }
                    }
                }
            }

            // (d) 自由礼装区域（任意分配给空礼装槽，显式标注冠位 0 COST 槽与省 COST 空礼装位）
            if (groupedFreeCes.isNotEmpty()) {
                val freeCeTitle = when {
                    freeGrandCeCount > 0 && emptyOwnEquip1Count > 0 ->
                        "自由礼装（含 ${freeGrandCeCount} 张冠位 0 COST 槽，留空 ${emptyOwnEquip1Count} 个常规位省 COST）"
                    freeGrandCeCount > 0 ->
                        "自由礼装（含 ${freeGrandCeCount} 张冠位 0 COST 槽，其余任意分配）"
                    emptyOwnEquip1Count > 0 ->
                        "自由礼装（放弃 ${emptyOwnEquip1Count} 个礼装位留空省 COST）"
                    else ->
                        "自由礼装（任意分配给空礼装槽）"
                }
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    TeamSectionLabel(text = freeCeTitle)
                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        groupedFreeCes.forEach { freeCe ->
                            FreeCeTile(
                                freeCe = freeCe,
                                hosts = hosts,
                                onClick = { onFreeCeClick(freeCe) }
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun TeamSectionLabel(text: String) {
    val colorScheme = MaterialTheme.colorScheme
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        Box(
            modifier = Modifier
                .width(3.dp)
                .height(10.dp)
                .clip(RoundedCornerShape(1.5.dp))
                .background(colorScheme.primary.copy(alpha = 0.7f))
        )
        Text(
            text = text,
            fontSize = 11.sp,
            lineHeight = 14.sp,
            fontWeight = FontWeight.Medium,
            color = colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun FixedSlotTile(
    team: SolvedTeam,
    teamSignature: String,
    slot: SolvedSlot,
    quest: QuestPhaseData?,
    formation: FormationSetup,
    dataset: CompactBondDataset?,
    hosts: HostConfig,
    baseDisplayBond: Int,
    teapotTimes: Int,
    ascensionCache: SnapshotStateMap<AscensionCacheKey, AscensionRequirement>,
    ascensionSemaphore: Semaphore,
    actions: MainActions,
    onSlotClick: (SolvedSlot) -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    val isOwnFixedServant = !slot.isSupport && slot.fixedServant && slot.servantId != null

    val restricted = rememberSlotAscensionRestricted(
        team = team,
        teamSignature = teamSignature,
        slot = slot,
        enabled = isOwnFixedServant,
        ascensionCache = ascensionCache,
        ascensionSemaphore = ascensionSemaphore,
        actions = actions
    )

    val displayServant = remember(slot, formation, dataset) {
        when {
            slot.isSupport -> {
                val formSlot = formation.slots.getOrNull(slot.position)
                val dispId = formSlot?.dispServantId ?: formSlot?.servantId
                dispId?.let { dataset?.servants?.get(it) }
            }
            slot.fixedServant && slot.servantId != null -> {
                val dispId = formation.slots.getOrNull(slot.position)?.dispServantId
                dispId?.let { dataset?.servants?.get(it) } ?: dataset?.servants?.get(slot.servantId)
            }
            else -> null
        }
    }

    // 固定位附带的礼装：
    // - 助战位：展示助战槽位的 equip1 与（冠位时）equip3（助战礼装遵循独立的助战加成规则，如满破午茶 +15%）
    // - 自有固定位：仅展示用户手动固定的礼装（未固定的求解器礼装归入下方「自由礼装」池）
    val attachedCes = remember(slot) {
        buildList {
            if (slot.isSupport) {
                slot.equip1?.let { add(AttachedSlotCe(choice = it, fixed = slot.fixedEquip1, isGrandCe = false)) }
                if (slot.enableGrand) {
                    slot.equip3?.let { add(AttachedSlotCe(choice = it, fixed = slot.fixedEquip3, isGrandCe = true)) }
                }
            } else {
                val eq1 = slot.equip1
                if (slot.fixedEquip1 && eq1 != null) {
                    add(AttachedSlotCe(choice = eq1, fixed = true, isGrandCe = false))
                }
                val eq3 = slot.equip3
                if (slot.fixedEquip3 && slot.enableGrand && eq3 != null) {
                    add(AttachedSlotCe(choice = eq3, fixed = true, isGrandCe = true))
                }
            }
        }
    }

    val headerTag = remember(slot) {
        buildList {
            add("#${slot.position + 1}")
            if (slot.isSupport) add("助战")
            if (slot.enableGrand) add("冠")
            if (!slot.isSupport && !slot.fixedServant) add("固定礼装")
        }.joinToString(" ")
    }

    Surface(
        shape = RoundedCornerShape(8.dp),
        color = colorScheme.surfaceContainer,
        modifier = Modifier
            .clip(RoundedCornerShape(8.dp))
            .clickable { onSlotClick(slot) }
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 7.dp, vertical = 6.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Text(
                text = headerTag,
                fontSize = 10.sp,
                lineHeight = 12.sp,
                fontWeight = FontWeight.SemiBold,
                color = if (slot.isSupport || slot.enableGrand) colorScheme.primary else colorScheme.onSurfaceVariant,
                maxLines = 1
            )

            Row(
                horizontalArrangement = Arrangement.spacedBy(5.dp),
                verticalAlignment = Alignment.Top
            ) {
                if (slot.isSupport || slot.fixedServant) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Box(modifier = Modifier.width(50.dp)) {
                            ServantBorderedCard(
                                servant = displayServant,
                                hosts = hosts,
                                modifier = Modifier.fillMaxWidth(),
                                isGrand = slot.enableGrand,
                                isSupport = slot.isSupport
                            )
                            if (restricted) {
                                formatShortLimitBadge(slot.limitCount)?.let { limitLabel ->
                                    AscensionLimitCornerBadge(
                                        text = limitLabel,
                                        modifier = Modifier.align(Alignment.BottomEnd)
                                    )
                                }
                            }
                        }
                        if (isOwnFixedServant) {
                            SlotBondReadout(
                                slot = slot,
                                baseDisplayBond = baseDisplayBond,
                                teapotTimes = teapotTimes,
                                restricted = restricted,
                                modifier = Modifier.width(52.dp)
                            )
                        }
                    }
                }

                if (attachedCes.isNotEmpty()) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        verticalAlignment = Alignment.Top
                    ) {
                        attachedCes.forEach { attached ->
                            val ce = dataset?.craftEssences?.get(attached.choice.id)
                            val showAsFlatFive = !attached.fixed &&
                                isFlatFiveCe(ce, attached.choice.limitBreak, quest, isSupport = slot.isSupport)
                            val caption = if (showAsFlatFive) {
                                "5%加成"
                            } else {
                                formatCeShortEffect(
                                    ce = ce,
                                    limitBreak = attached.choice.limitBreak,
                                    quest = quest,
                                    isSupport = slot.isSupport
                                ).ifBlank { if (attached.isGrandCe) "冠位礼装" else "礼装" }
                            }
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(2.dp),
                                modifier = Modifier.width(44.dp)
                            ) {
                                if (showAsFlatFive) {
                                    FivePercentBondCeCard(
                                        modifier = Modifier.width(42.dp)
                                    )
                                } else {
                                    CraftEssenceBorderedCard(
                                        ce = ce,
                                        hosts = hosts,
                                        modifier = Modifier.width(42.dp),
                                        limitBreak = attached.choice.limitBreak,
                                        badgeText = if (attached.isGrandCe) "冠" else null
                                    )
                                }
                                Text(
                                    text = caption,
                                    fontSize = 9.sp,
                                    lineHeight = 11.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = colorScheme.primary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    textAlign = TextAlign.Center
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

private data class AttachedSlotCe(
    val choice: SolvedCe,
    val fixed: Boolean,
    val isGrandCe: Boolean
)

@Composable
private fun FreeServantTile(
    team: SolvedTeam,
    teamSignature: String,
    slot: SolvedSlot,
    showFrontlineBadge: Boolean,
    dataset: CompactBondDataset?,
    hosts: HostConfig,
    baseDisplayBond: Int,
    teapotTimes: Int,
    ascensionCache: SnapshotStateMap<AscensionCacheKey, AscensionRequirement>,
    ascensionSemaphore: Semaphore,
    actions: MainActions,
    onSlotClick: (SolvedSlot) -> Unit
) {
    val restricted = rememberSlotAscensionRestricted(
        team = team,
        teamSignature = teamSignature,
        slot = slot,
        enabled = !slot.isSupport && slot.servantId != null,
        ascensionCache = ascensionCache,
        ascensionSemaphore = ascensionSemaphore,
        actions = actions
    )

    val servant = slot.servantId?.let { dataset?.servants?.get(it) }
    val extraCount = (slot.servantCandidates.size - 1).coerceAtLeast(0)
    val badgeText = if (extraCount > 0) "+$extraCount" else null

    Column(
        modifier = Modifier
            .width(54.dp)
            .clip(RoundedCornerShape(6.dp))
            .clickable { onSlotClick(slot) }
            .padding(vertical = 2.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        Box(modifier = Modifier.width(52.dp)) {
            ServantBorderedCard(
                servant = servant,
                hosts = hosts,
                modifier = Modifier.fillMaxWidth(),
                badgeText = badgeText,
                isGrand = slot.enableGrand,
                isSupport = false
            )
            if (showFrontlineBadge) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .background(
                            color = MaterialTheme.colorScheme.primary.copy(alpha = 0.92f),
                            shape = RoundedCornerShape(topStart = 4.dp, bottomEnd = 4.dp)
                        )
                        .padding(horizontal = 3.dp, vertical = 1.dp)
                ) {
                    Text(
                        text = "前排",
                        color = Color.White,
                        fontSize = 8.5.sp,
                        lineHeight = 9.5.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
            if (restricted) {
                formatShortLimitBadge(slot.limitCount)?.let { limitLabel ->
                    AscensionLimitCornerBadge(
                        text = limitLabel,
                        modifier = Modifier.align(Alignment.BottomEnd)
                    )
                }
            }
        }

        SlotBondReadout(
            slot = slot,
            baseDisplayBond = baseDisplayBond,
            teapotTimes = teapotTimes,
            restricted = restricted,
            modifier = Modifier.fillMaxWidth()
        )
    }
}

@Composable
private fun FreeCeTile(
    freeCe: GroupedFreeCe,
    hosts: HostConfig,
    onClick: () -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    Column(
        modifier = Modifier
            .width(52.dp)
            .clip(RoundedCornerShape(6.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 2.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        when (freeCe) {
            is GroupedFreeCe.FlatFive -> {
                FivePercentBondCeCard(
                    modifier = Modifier.width(48.dp),
                    count = freeCe.count
                )
                Text(
                    text = "5%加成",
                    fontSize = 9.5.sp,
                    lineHeight = 11.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = colorScheme.primary,
                    maxLines = 1,
                    overflow = TextOverflow.Clip,
                    textAlign = TextAlign.Center
                )
            }

            is GroupedFreeCe.Specific -> {
                CraftEssenceBorderedCard(
                    ce = freeCe.ce,
                    hosts = hosts,
                    modifier = Modifier.width(48.dp),
                    limitBreak = freeCe.choice.limitBreak,
                    badgeText = if (freeCe.count > 1) "×${freeCe.count}" else null
                )
                if (freeCe.effectLabel.isNotBlank()) {
                    Text(
                        text = freeCe.effectLabel,
                        fontSize = 9.5.sp,
                        lineHeight = 11.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = colorScheme.primary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        textAlign = TextAlign.Center
                    )
                }
                Text(
                    text = displayFreeCeName(freeCe.choice.id, freeCe.ce),
                    fontSize = 8.5.sp,
                    lineHeight = 10.5.sp,
                    color = colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.Center
                )
            }

            is GroupedFreeCe.EmptySlot -> {
                EmptyCeSlotCard(
                    count = freeCe.count,
                    modifier = Modifier.width(48.dp)
                )
                Text(
                    text = "0 COST",
                    fontSize = 9.5.sp,
                    lineHeight = 11.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Clip,
                    textAlign = TextAlign.Center
                )
                Text(
                    text = "不带礼装",
                    fontSize = 8.5.sp,
                    lineHeight = 10.5.sp,
                    color = colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Clip,
                    textAlign = TextAlign.Center
                )
            }
        }
    }
}

@Composable
private fun EmptyCeSlotCard(
    count: Int,
    modifier: Modifier = Modifier
) {
    val colorScheme = MaterialTheme.colorScheme
    Box(
        modifier = modifier
            .height(52.dp)
            .clip(RoundedCornerShape(6.dp))
            .background(colorScheme.surfaceVariant.copy(alpha = 0.65f))
            .border(
                width = 1.dp,
                color = colorScheme.outline.copy(alpha = 0.55f),
                shape = RoundedCornerShape(6.dp)
            )
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 3.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = "空礼装",
                fontSize = 10.5.sp,
                lineHeight = 12.sp,
                fontWeight = FontWeight.Bold,
                color = colorScheme.onSurfaceVariant,
                maxLines = 1
            )
            Text(
                text = "省COST",
                fontSize = 8.sp,
                lineHeight = 10.sp,
                color = colorScheme.onSurfaceVariant.copy(alpha = 0.85f),
                maxLines = 1
            )
        }
        if (count > 1) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .background(
                        color = colorScheme.primary.copy(alpha = 0.9f),
                        shape = RoundedCornerShape(bottomStart = 4.dp)
                    )
                    .padding(horizontal = 3.5.dp, vertical = 1.dp)
            ) {
                Text(
                    text = "×$count",
                    color = Color.White,
                    fontSize = 8.5.sp,
                    lineHeight = 9.5.sp,
                    fontWeight = FontWeight.Bold
                )
            }
        }
    }
}

@Composable
private fun AscensionLimitCornerBadge(
    text: String,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .background(
                color = MaterialTheme.colorScheme.error.copy(alpha = 0.92f),
                shape = RoundedCornerShape(topStart = 4.dp, bottomEnd = 4.dp)
            )
            .padding(horizontal = 3.dp, vertical = 1.dp)
    ) {
        Text(
            text = text,
            color = Color.White,
            fontSize = 8.sp,
            lineHeight = 9.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1
        )
    }
}

private fun formatShortLimitBadge(limitCount: Int?): String? = when (limitCount) {
    null -> null
    0 -> "灵基0"
    1 -> "灵基1"
    2 -> "灵基2"
    3 -> "灵基3"
    4 -> "满破"
    else -> "灵衣"
}

@Composable
private fun SlotBondReadout(
    slot: SolvedSlot,
    baseDisplayBond: Int,
    teapotTimes: Int,
    restricted: Boolean,
    modifier: Modifier = Modifier
) {
    val totalDisplay = slot.bond * teapotTimes
    val deltaDisplay = if (totalDisplay == 0) 0 else totalDisplay - baseDisplayBond
    val deltaText = if (deltaDisplay >= 0) "+$deltaDisplay" else "$deltaDisplay"
    val totalText = "$totalDisplay"
    val deltaFontSize = if (deltaText.length >= 6) 8.5.sp else 9.5.sp
    val totalFontSize = if (totalText.length >= 6) 9.5.sp else 10.5.sp

    Column(
        modifier = modifier
            .clip(RoundedCornerShape(4.dp))
            .background(
                if (restricted) {
                    MaterialTheme.colorScheme.error.copy(alpha = 0.09f)
                } else {
                    Color.Transparent
                }
            )
            .padding(top = 1.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            text = deltaText,
            fontSize = deltaFontSize,
            lineHeight = 12.sp,
            color = if (deltaDisplay > 0) {
                MaterialTheme.colorScheme.primary
            } else {
                MaterialTheme.colorScheme.onSurfaceVariant
            },
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Clip
        )
        Text(
            text = totalText,
            fontSize = totalFontSize,
            lineHeight = 13.sp,
            fontWeight = FontWeight.Medium,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Clip
        )
        if (restricted) {
            Spacer(modifier = Modifier.height(2.dp))
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 2.dp)
                    .height(2.5.dp)
                    .clip(RoundedCornerShape(1.5.dp))
                    .background(MaterialTheme.colorScheme.error)
            )
        } else {
            Spacer(modifier = Modifier.height(3.dp))
        }
    }
}

@Composable
private fun rememberSlotAscensionRestricted(
    team: SolvedTeam,
    teamSignature: String,
    slot: SolvedSlot,
    enabled: Boolean,
    ascensionCache: SnapshotStateMap<AscensionCacheKey, AscensionRequirement>,
    ascensionSemaphore: Semaphore,
    actions: MainActions
): Boolean {
    val cacheKey = if (enabled) AscensionCacheKey(teamSignature, slot.position) else null
    if (cacheKey != null) {
        LaunchedEffect(cacheKey, ascensionCache) {
            if (cacheKey !in ascensionCache) {
                val loaded = try {
                    ascensionSemaphore.withPermit {
                        actions.loadAscensionRequirement(team, slot.position)
                    }
                } catch (ce: CancellationException) {
                    throw ce
                } catch (_: Throwable) {
                    null
                }
                if (loaded != null) {
                    ascensionCache[cacheKey] = loaded
                }
            }
        }
    }
    return cacheKey?.let { ascensionCache[it]?.restricted } == true
}

@Composable
private fun StatusDetailsDialog(
    statusText: String,
    errorText: String?,
    hasResult: Boolean,
    onDismiss: () -> Unit
) {
    val message = buildList {
        add(statusText)
        if (!errorText.isNullOrBlank() && !statusText.contains(errorText)) {
            add(errorText)
        }
        if (hasResult) {
            add(RESULTS_HELP_TEXT)
        }
    }.joinToString("\n\n")

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surface,
        title = { Text("求解状态说明") },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 360.dp)
                    .verticalScroll(rememberScrollState())
            ) {
                Text(
                    text = message,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text("确定")
            }
        }
    )
}

@Composable
private fun FreeCeInfoDialog(
    freeCe: GroupedFreeCe,
    quest: QuestPhaseData?,
    dataset: CompactBondDataset?,
    hosts: HostConfig,
    onDismiss: () -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = colorScheme.surface,
        title = {
            when (freeCe) {
                is GroupedFreeCe.FlatFive -> {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        FivePercentBondCeCard(
                            modifier = Modifier.width(40.dp),
                            count = freeCe.count
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "5%加成",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                text = if (freeCe.count > 1) {
                                    "自由礼装 · 共需 ${freeCe.count} 张"
                                } else {
                                    "自由礼装 · 任意 +5% 礼装"
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }

                is GroupedFreeCe.Specific -> {
                    val ceName = displayFreeCeName(freeCe.choice.id, freeCe.ce)
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        CraftEssenceBorderedCard(
                            ce = freeCe.ce,
                            hosts = hosts,
                            modifier = Modifier.width(40.dp),
                            limitBreak = freeCe.choice.limitBreak,
                            badgeText = if (freeCe.count > 1) "×${freeCe.count}" else null
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = ceName,
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = buildList {
                                    add(if (freeCe.choice.limitBreak) "满破" else "普通")
                                    if (freeCe.count > 1) add("共 ${freeCe.count} 张")
                                    freeCe.ce?.let { add("COST ${it.cost}") }
                                }.joinToString(" · "),
                                style = MaterialTheme.typography.labelSmall,
                                color = colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }

                is GroupedFreeCe.EmptySlot -> {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        EmptyCeSlotCard(
                            count = freeCe.count,
                            modifier = Modifier.width(42.dp)
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "主动留空礼装位",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                text = "共 ${freeCe.count} 个常规礼装位不带礼装 · 0 COST",
                                style = MaterialTheme.typography.labelSmall,
                                color = colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 420.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                when (freeCe) {
                    is GroupedFreeCe.FlatFive -> {
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = colorScheme.surfaceVariant.copy(alpha = 0.65f)
                        ) {
                            Text(
                                text = "任意无条件 +5% 羁绊加成礼装（如满破午茶、满破芙尔摩斯、满破风雅等，已归为一类计算）。\n\n可任意分配给队伍中未固定礼装的空余礼装槽位，不限制具体装备位置。",
                                style = MaterialTheme.typography.bodySmall,
                                color = colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(10.dp)
                            )
                        }
                    }

                    is GroupedFreeCe.Specific -> {
                        val effects = remember(freeCe.ce, freeCe.choice, quest) {
                            extractCeEffects(freeCe.ce, freeCe.choice.limitBreak, quest, isSupport = false)
                        }
                        if (effects.isNotEmpty()) {
                            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text(
                                    text = "羁绊加成效果",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = colorScheme.onSurface
                                )
                                effects.forEach { effect ->
                                    val targetGroups = if (effect.targetOrAll.isNotEmpty()) {
                                        effect.targetOrAll
                                    } else {
                                        listOf(effect.targetPartial)
                                    }
                                    val traitText = formatTraitGroups(dataset, targetGroups)
                                    val scopeText = if (effect.scope == BondEffectScope.SELF) "装备者自身" else "全队"
                                    DetailKeyValueRow(
                                        title = if (traitText.isNotBlank()) "$scopeText · $traitText" else "$scopeText（无特性限制）",
                                        value = formatRateAndValue(effect.rate, effect.value),
                                        highlightValue = true
                                    )
                                }
                            }
                        }

                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = colorScheme.surfaceVariant.copy(alpha = 0.6f)
                        ) {
                            Text(
                                text = "该礼装为自由礼装，可任意分配给队伍中未固定的空礼装槽位。",
                                style = MaterialTheme.typography.bodySmall,
                                color = colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(10.dp)
                            )
                        }

                        val replaceable = freeCe.candidateIds.distinct()
                        if (replaceable.size > 1) {
                            HorizontalDivider(color = colorScheme.outlineVariant.copy(alpha = 0.6f))
                            ReplaceableCeGridSection(
                                title = "可替换等效礼装",
                                currentCeId = freeCe.choice.id,
                                currentLimitBreak = freeCe.choice.limitBreak,
                                candidateIds = replaceable,
                                variants = freeCe.variants,
                                isFixed = false,
                                isSupport = false,
                                quest = quest,
                                dataset = dataset,
                                hosts = hosts
                            )
                        }
                    }

                    is GroupedFreeCe.EmptySlot -> {
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = colorScheme.surfaceVariant.copy(alpha = 0.65f)
                        ) {
                            Text(
                                text = "为腾出 COST 上阵更多或更高羁绊收益的从者，求解器主动放弃了 ${freeCe.count} 个常规礼装位（留空不带礼装，0 COST）。\n\n若队伍中存在冠位从者，请将其中 1 张自由礼装装备在冠位第 2 加成槽（0 COST），其余常规礼装位按实际张数留空；直接点击「应用到编队」可自动按此配置填入。",
                                style = MaterialTheme.typography.bodySmall,
                                color = colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(10.dp)
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text("关闭")
            }
        }
    )
}

@Composable
private fun CandidateCesDialog(
    summary: CandidateCesSummary,
    supportAllowedCes: Set<Int>,
    quest: QuestPhaseData?,
    dataset: CompactBondDataset?,
    account: UserAccountProfile?,
    hosts: HostConfig,
    onDismiss: () -> Unit
) {
    val supportDisplayIds = remember(supportAllowedCes, dataset, account) {
        collapseCeIdsForDisplay(supportAllowedCes, dataset, account).toList()
    }
    val hasAny = summary.traitRestricted.isNotEmpty() ||
        summary.limited.isNotEmpty() ||
        summary.repeatable.isNotEmpty() ||
        supportDisplayIds.isNotEmpty()

    val (flatFiveRepeatable, otherRepeatable) = remember(summary.repeatable, quest, dataset) {
        summary.repeatable.partition { ceId ->
            val ce = dataset?.craftEssences?.get(ceId)
            isFlatFiveCe(ce, limitBreak = true, quest = quest, isSupport = false) ||
                isFlatFiveCe(ce, limitBreak = false, quest = quest, isSupport = false)
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surface,
        title = { Text("候选礼装") },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 460.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f)
                ) {
                    Text(
                        text = "自由候选规则：无条件全体 +5% 自由礼装统一归并为一类（「5%加成」）；低 COST 加成礼装（如 5 COST +50 羁绊的英灵肖像）保留参与省 COST 补位；常规 12 COST 的 <5% 自由礼装自动跳过（手动固定礼装不受此限制）。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(10.dp)
                    )
                }

                if (!hasAny) {
                    Text(
                        text = "当前筛选条件下无可用自由礼装。",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else {
                    if (supportDisplayIds.isNotEmpty()) {
                        CandidateCeGroupSection(
                            title = "助战限定礼装（${supportDisplayIds.size}）",
                            subtitle = "助战自由礼装位仅从以下指定候选中选择",
                            ceIds = supportDisplayIds,
                            badgeOverlay = "助",
                            dataset = dataset,
                            hosts = hosts
                        )
                    }
                    if (summary.traitRestricted.isNotEmpty()) {
                        CandidateCeGroupSection(
                            title = "特性羁绊礼装（${summary.traitRestricted.size}）",
                            subtitle = "按目标特性提供额外羁绊，拥有独立持有身份",
                            ceIds = summary.traitRestricted,
                            badgeOverlay = null,
                            dataset = dataset,
                            hosts = hosts
                        )
                    }
                    if (summary.limited.isNotEmpty()) {
                        CandidateCeGroupSection(
                            title = "受限礼装（${summary.limited.size}）",
                            subtitle = "单张唯一或同家族限带 1 张（如午餐、英灵肖像、FSN 礼装）",
                            ceIds = summary.limited,
                            badgeOverlay = null,
                            dataset = dataset,
                            hosts = hosts
                        )
                    }
                    if (summary.repeatable.isNotEmpty()) {
                        val repeatableDisplayCount = otherRepeatable.size + if (flatFiveRepeatable.isNotEmpty()) 1 else 0
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = "可重复自由礼装（$repeatableDisplayCount）",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = "可无限重复（∞）；无条件 +5% 已归并为一类，并跳过 <5%",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            if (flatFiveRepeatable.isNotEmpty()) {
                                Surface(
                                    shape = RoundedCornerShape(10.dp),
                                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 10.dp, vertical = 8.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                                    ) {
                                        FivePercentBondCeCard(
                                            modifier = Modifier.width(44.dp)
                                        )
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = "5%加成（所有无条件 5% 礼装归为一类）",
                                                style = MaterialTheme.typography.bodySmall,
                                                fontWeight = FontWeight.SemiBold,
                                                color = MaterialTheme.colorScheme.onPrimaryContainer
                                            )
                                            Spacer(modifier = Modifier.height(2.dp))
                                            Text(
                                                text = "包含 ${flatFiveRepeatable.size} 张无条件 +5% 礼装，结果中统一显示为「5%加成」",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                    }
                                }
                            }
                            if (otherRepeatable.isNotEmpty()) {
                                CandidateCeGridRows(
                                    ceIds = otherRepeatable,
                                    badgeOverlay = "∞",
                                    dataset = dataset,
                                    hosts = hosts
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text("确定")
            }
        }
    )
}

@Composable
private fun CandidateCeGroupSection(
    title: String,
    subtitle: String,
    ceIds: List<Int>,
    badgeOverlay: String?,
    dataset: CompactBondDataset?,
    hosts: HostConfig
) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurface
        )
        Text(
            text = subtitle,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        CandidateCeGridRows(
            ceIds = ceIds,
            badgeOverlay = badgeOverlay,
            dataset = dataset,
            hosts = hosts
        )
    }
}

@Composable
private fun CandidateCeGridRows(
    ceIds: List<Int>,
    badgeOverlay: String?,
    dataset: CompactBondDataset?,
    hosts: HostConfig
) {
    val rows = remember(ceIds) { ceIds.chunked(4) }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        rows.forEach { rowIds ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                rowIds.forEach { ceId ->
                    val ce = dataset?.craftEssences?.get(ceId)
                    Column(
                        modifier = Modifier.weight(1f),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        CraftEssenceBorderedCard(
                            ce = ce,
                            hosts = hosts,
                            modifier = Modifier.width(46.dp),
                            limitBreak = true,
                            badgeText = badgeOverlay
                        )
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = displayFreeCeName(ceId, ce),
                            style = MaterialTheme.typography.labelSmall,
                            fontSize = 10.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            textAlign = TextAlign.Center
                        )
                    }
                }
                repeat(4 - rowIds.size) {
                    Spacer(modifier = Modifier.weight(1f))
                }
            }
        }
    }
}

@Composable
private fun SlotDetailDialog(
    request: SlotDetailRequest,
    quest: QuestPhaseData?,
    formation: FormationSetup,
    dataset: CompactBondDataset?,
    account: UserAccountProfile?,
    hosts: HostConfig,
    teapotTimes: Int,
    ascensionCache: SnapshotStateMap<AscensionCacheKey, AscensionRequirement>,
    actions: MainActions,
    onDismiss: () -> Unit
) {
    val team = request.team
    val slot = request.slot
    val isOwnServant = !slot.isSupport && slot.servantId != null

    val targetSvt = slot.servantId?.let { dataset?.servants?.get(it) }
    val formSvt = when {
        slot.isSupport -> {
            val formSlot = formation.slots.getOrNull(slot.position)
            (formSlot?.dispServantId ?: formSlot?.servantId)?.let { dataset?.servants?.get(it) }
        }
        slot.fixedServant -> {
            formation.slots.getOrNull(slot.position)?.dispServantId?.let { dataset?.servants?.get(it) } ?: targetSvt
        }
        else -> targetSvt
    }
    val ownedSvt = if (isOwnServant && slot.servantId != null) {
        account?.ownedServants?.get(slot.servantId)
    } else {
        null
    }

    val cacheKey = AscensionCacheKey(request.teamSignature, slot.position)
    var isLoading by remember(request) { mutableStateOf(true) }
    var details by remember(request) { mutableStateOf<RecipientBondDetails?>(null) }
    var ascensionReq by remember(request) { mutableStateOf(ascensionCache[cacheKey]) }
    var loadError by remember(request) { mutableStateOf<String?>(null) }

    LaunchedEffect(request) {
        isLoading = true
        loadError = null
        try {
            if (isOwnServant) {
                details = actions.loadRecipientDetails(team, slot.position)
                val cached = ascensionCache[cacheKey]
                if (cached != null) {
                    ascensionReq = cached
                } else {
                    val loadedAsc = actions.loadAscensionRequirement(team, slot.position)
                    ascensionReq = loadedAsc
                    if (loadedAsc != null) {
                        ascensionCache[cacheKey] = loadedAsc
                    }
                }
            } else {
                details = null
                ascensionReq = null
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (t: Throwable) {
            loadError = t.message ?: "加载槽位详情失败"
        } finally {
            isLoading = false
        }
    }

    val titleName = when {
        slot.isSupport -> "助战槽位 #${slot.position + 1}"
        targetSvt != null -> targetSvt.nameCn.ifBlank { targetSvt.name }
        slot.servantId != null -> dataset?.entities?.get(slot.servantId)?.name ?: "从者 #${slot.servantId}"
        else -> "槽位 #${slot.position + 1}"
    }
    val subtitleMeta = buildList {
        if (slot.fixedServant || slot.isSupport) {
            add("固定位置 #${slot.position + 1}")
        } else {
            add(if (slot.position < 3) "自由从者 · 前排位" else "自由从者 · 不限位置")
        }
        if (slot.isSupport) add("助战")
        if (slot.enableGrand) add("冠位")
        val slotLimitCount = slot.limitCount
        if (isOwnServant && slotLimitCount != null) {
            add(formatLimitName(formSvt, slotLimitCount))
        }
    }.joinToString(" · ")

    val displaySlots = remember(team) { team.previewSlots.ifEmpty { team.slots } }
    val questBond = quest?.bond ?: 0
    val totalDisplayBond = slot.bond * teapotTimes
    val bondMultiplier = formatMultiplier(totalDisplayBond, questBond)

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surface,
        title = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                ServantBorderedCard(
                    servant = formSvt,
                    hosts = hosts,
                    modifier = Modifier.width(42.dp),
                    isGrand = slot.enableGrand,
                    isSupport = slot.isSupport
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = titleName,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = subtitleMeta,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 480.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                // 一、基础概览
                if (isOwnServant) {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        if (ownedSvt != null) {
                            DetailKeyValueRow(
                                title = "当前羁绊等级",
                                value = "Lv.${ownedSvt.friendshipRank} / ${ownedSvt.maxFriendshipRank}"
                            )
                        }
                        DetailKeyValueRow(
                            title = "基础羁绊",
                            value = formatInt(questBond)
                        )
                        DetailKeyValueRow(
                            title = "该从者总羁绊",
                            value = buildString {
                                append(formatInt(totalDisplayBond))
                                if (bondMultiplier != null) {
                                    append(" ")
                                    append(bondMultiplier)
                                }
                            },
                            highlightValue = true
                        )
                        DetailKeyValueRow(
                            title = "该槽 COST",
                            value = slot.cost.toString()
                        )
                    }
                } else {
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f)
                    ) {
                        Text(
                            text = "助战槽位本身不获得羁绊点数，不计入队伍 COST，仅向全队提供助战礼装与前排助战羁绊加成。",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(10.dp)
                        )
                    }
                }

                if (isLoading) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 12.dp),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "正在加载羁绊明细与灵基检查…",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                loadError?.let { errorText ->
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = MaterialTheme.colorScheme.error.copy(alpha = 0.1f)
                    ) {
                        Text(
                            text = errorText,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error,
                            modifier = Modifier.padding(10.dp)
                        )
                    }
                }

                // 二、灵基要求与未实装灵衣提醒
                val currentAscension = ascensionReq
                if (!isLoading && isOwnServant && currentAscension != null) {
                    AscensionRequirementSection(
                        requirement = currentAscension,
                        servant = formSvt
                    )
                }

                // 三、羁绊加成明细
                val currentDetails = details
                if (!isLoading && isOwnServant && currentDetails != null) {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))
                    BondDetailsBreakdownSection(
                        details = currentDetails,
                        displaySlots = displaySlots,
                        quest = quest,
                        dataset = dataset,
                        hosts = hosts,
                        teapotTimes = teapotTimes
                    )
                }

                // 四、候选从者与可替换礼装列表
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))
                SlotCandidatesSection(
                    slot = slot,
                    quest = quest,
                    dataset = dataset,
                    hosts = hosts
                )
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text("关闭")
            }
        }
    )
}

@Composable
private fun AscensionRequirementSection(
    requirement: AscensionRequirement,
    servant: ServantData?
) {
    val colorScheme = MaterialTheme.colorScheme
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        if (requirement.restricted) {
            Surface(
                shape = RoundedCornerShape(8.dp),
                color = colorScheme.error.copy(alpha = 0.08f),
                border = BorderStroke(1.dp, colorScheme.error.copy(alpha = 0.45f))
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(10.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Outlined.WarningAmber,
                            contentDescription = null,
                            tint = colorScheme.error,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "灵基限制（需使用以下灵基）",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = colorScheme.error
                        )
                    }
                    Text(
                        text = requirement.allowedLimits.joinToString(" / ") { formatLimitName(servant, it) },
                        style = MaterialTheme.typography.bodySmall,
                        color = colorScheme.onSurface
                    )
                }
            }
        } else if (requirement.allPlayableLimits.isNotEmpty()) {
            DetailKeyValueRow(
                title = "灵基要求",
                value = "所有可用灵基均适用"
            )
        }

        if (requirement.unreleasedCostumes.isNotEmpty()) {
            Surface(
                shape = RoundedCornerShape(8.dp),
                color = colorScheme.tertiary.copy(alpha = 0.12f),
                border = BorderStroke(1.dp, colorScheme.tertiary.copy(alpha = 0.45f))
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(10.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Outlined.Info,
                            contentDescription = null,
                            tint = colorScheme.tertiary,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "未计入的未实装灵衣",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = colorScheme.onSurface
                        )
                    }
                    Text(
                        text = requirement.unreleasedCostumes.joinToString(" / ") { formatLimitName(servant, it) },
                        style = MaterialTheme.typography.bodySmall,
                        color = colorScheme.onSurface
                    )
                    Text(
                        text = "上述灵衣在当前实装参考下尚未实装，求解时已自动排除。",
                        style = MaterialTheme.typography.labelSmall,
                        color = colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}

@Composable
private fun BondDetailsBreakdownSection(
    details: RecipientBondDetails,
    displaySlots: List<SolvedSlot>,
    quest: QuestPhaseData?,
    dataset: CompactBondDataset?,
    hosts: HostConfig,
    teapotTimes: Int
) {
    val colorScheme = MaterialTheme.colorScheme
    val maxCap = dataset?.maxFriendShipUpRatio ?: 5000

    // 逐条判定每条礼装加成来源是否来自用户手动固定的礼装（区分同槽主礼装与冠位礼装）
    val bonusFixedFlags = remember(details.craftEssences, displaySlots) {
        val remainingFixed = HashMap<Pair<Int, SolvedCe>, Int>()
        for (slot in displaySlots) {
            val eq1 = slot.equip1
            if (slot.fixedEquip1 && eq1 != null) {
                val key = slot.position to eq1
                remainingFixed[key] = (remainingFixed[key] ?: 0) + 1
            }
            val eq3 = slot.equip3
            if (slot.fixedEquip3 && slot.enableGrand && eq3 != null) {
                val key = slot.position to eq3
                remainingFixed[key] = (remainingFixed[key] ?: 0) + 1
            }
        }
        details.craftEssences.map { ceBonus ->
            val key = ceBonus.wearerPosition to ceBonus.ce
            val left = remainingFixed[key] ?: 0
            if (left > 0) {
                remainingFixed[key] = left - 1
                true
            } else {
                false
            }
        }
    }

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(
            text = "羁绊加成明细",
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold,
            color = colorScheme.onSurface
        )

        if (details.atBondLimit) {
            Surface(
                shape = RoundedCornerShape(8.dp),
                color = colorScheme.error.copy(alpha = 0.08f)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(10.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    DetailKeyValueRow(
                        title = "已达羁绊上限",
                        value = "Lv.MAX（不获得羁绊）",
                        valueColor = colorScheme.error
                    )
                    Text(
                        text = "以下明细为理论生效加成，因该从者已达羁绊上限，实际获得羁绊为 0。",
                        style = MaterialTheme.typography.labelSmall,
                        color = colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        // 前排 / 助战前排
        if (details.frontlineRate != 0) {
            DetailKeyValueRow(
                title = "前排加成",
                value = formatRateAndValue(details.frontlineRate, 0)
            )
        }
        if (details.supportFrontlineRate != 0) {
            DetailKeyValueRow(
                title = "前排 · 助战加成",
                value = formatRateAndValue(details.supportFrontlineRate, 0)
            )
        }

        // 礼装加成来源（非固定无条件 +5% 礼装统一显示「5%加成」）
        details.craftEssences.forEachIndexed { index, ceBonus ->
            RecipientCeBonusRow(
                bonus = ceBonus,
                isFixedCe = bonusFixedFlags.getOrElse(index) { false },
                displaySlots = displaySlots,
                quest = quest,
                dataset = dataset,
                hosts = hosts
            )
        }

        // 活动技能加成
        details.eventSkills.forEach { skillBonus ->
            DetailKeyValueRow(
                title = "活动技能 #${skillBonus.skillId}",
                subtitle = "活动被动技能",
                value = formatRateAndValue(skillBonus.rate, skillBonus.value)
            )
        }

        // Campaign 加成
        details.campaigns.forEach { (eventId, rate) ->
            val event = dataset?.events?.get(eventId)
            val eventName = event?.let {
                it.shortName.ifBlank { it.nameCn.ifBlank { it.name } }
            } ?: "活动 #$eventId"
            DetailKeyValueRow(
                title = eventName,
                subtitle = "活动 Campaign",
                value = formatRateAndValue(rate, 0)
            )
        }

        // 梦火 15 绊来源位
        details.bond15SourcePositions.forEach { sourcePos ->
            val sourceSlot = displaySlots.firstOrNull { it.position == sourcePos }
            val sourceSvt = sourceSlot?.servantId?.let { dataset?.servants?.get(it) }
            val sourceName = sourceSvt?.let { it.nameCn.ifBlank { it.name } }
                ?: sourceSlot?.servantId?.let { "从者 #$it" }
                ?: "槽位 #${sourcePos + 1}"
            DetailKeyValueRow(
                title = "梦火 Lv.15 加成",
                subtitle = "来源 #${sourcePos + 1} · $sourceName",
                value = formatRateAndValue(BOND_15_BONUS_RATE, 0)
            )
        }

        // 自定义加成
        if (details.customRate != 0 || details.customValue != 0) {
            DetailKeyValueRow(
                title = "自定义加成",
                value = formatRateAndValue(details.customRate, details.customValue)
            )
        }

        // 倍率封顶前/后、固定值、茶壶、上限汇总
        Surface(
            shape = RoundedCornerShape(8.dp),
            color = colorScheme.surfaceVariant.copy(alpha = 0.55f)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(10.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                val isCapped = details.uncappedRate > details.cappedRate
                DetailKeyValueRow(
                    title = "倍率合计（封顶前 / 后）",
                    value = if (isCapped) {
                        "${formatPercent(details.uncappedRate, signed = true)} → ${formatPercent(details.cappedRate, signed = true)}"
                    } else {
                        "${formatPercent(details.uncappedRate, signed = true)} / ${formatPercent(details.cappedRate, signed = true)}"
                    },
                    valueColor = if (isCapped) colorScheme.error else colorScheme.onSurface
                )
                if (isCapped) {
                    Text(
                        text = "已触及单从者羁绊倍率上限（${formatPercent(maxCap, signed = false)}）",
                        style = MaterialTheme.typography.labelSmall,
                        color = colorScheme.error
                    )
                }
                DetailKeyValueRow(
                    title = "固定值合计",
                    value = if (details.totalValue >= 0) "+${formatInt(details.totalValue)}" else formatInt(details.totalValue)
                )
                DetailKeyValueRow(
                    title = "是否已达羁绊上限",
                    value = if (details.atBondLimit) "是（Lv.MAX）" else "否",
                    valueColor = if (details.atBondLimit) colorScheme.error else colorScheme.onSurface
                )
                if (teapotTimes > 1) {
                    DetailKeyValueRow(
                        title = "观星茶壶倍数",
                        value = "×$teapotTimes",
                        highlightValue = true
                    )
                }
            }
        }
    }
}

@Composable
private fun RecipientCeBonusRow(
    bonus: RecipientCeBonus,
    isFixedCe: Boolean,
    displaySlots: List<SolvedSlot>,
    quest: QuestPhaseData?,
    dataset: CompactBondDataset?,
    hosts: HostConfig
) {
    val ce = dataset?.craftEssences?.get(bonus.ce.id)
    val wearer = displaySlots.firstOrNull { it.position == bonus.wearerPosition }
    val isSupportWearer = wearer?.isSupport == true
    val showAsFlatFive = !isFixedCe &&
        isFlatFiveCe(ce, bonus.ce.limitBreak, quest, isSupport = isSupportWearer)

    val traitSummary = remember(bonus.targetTraitGroups, dataset) {
        formatTraitGroups(dataset, bonus.targetTraitGroups)
    }

    val ceTitle = if (showAsFlatFive) {
        "5%加成"
    } else {
        val ceName = ce?.let { it.nameCn.ifBlank { it.name } } ?: "礼装 #${bonus.ce.id}"
        val lbSuffix = if (bonus.ce.limitBreak) "（满破）" else "（普通）"
        when {
            isSupportWearer -> "#${bonus.wearerPosition + 1} · 助战 · $ceName$lbSuffix"
            isFixedCe -> "#${bonus.wearerPosition + 1} · $ceName$lbSuffix"
            else -> "自由礼装 · $ceName$lbSuffix"
        }
    }

    val subtitleText = if (showAsFlatFive) {
        if (isSupportWearer) "助战 · 任意 +5% 羁绊加成礼装" else "任意 +5% 羁绊加成礼装"
    } else {
        traitSummary
    }

    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        if (showAsFlatFive) {
            FivePercentBondCeCard(
                modifier = Modifier.width(36.dp)
            )
        } else {
            CraftEssenceBorderedCard(
                ce = ce,
                hosts = hosts,
                modifier = Modifier.width(36.dp),
                limitBreak = bonus.ce.limitBreak
            )
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = ceTitle,
                style = MaterialTheme.typography.bodySmall,
                fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            if (subtitleText.isNotBlank()) {
                Text(
                    text = subtitleText,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        Text(
            text = formatRateAndValue(bonus.rate, bonus.value),
            style = MaterialTheme.typography.bodySmall,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.primary
        )
    }
}

@Composable
private fun SlotCandidatesSection(
    slot: SolvedSlot,
    quest: QuestPhaseData?,
    dataset: CompactBondDataset?,
    hosts: HostConfig
) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        // 候选从者
        if (!slot.isSupport) {
            val svtIds = remember(slot) {
                val base = if (slot.servantCandidates.isNotEmpty()) {
                    slot.servantCandidates
                } else {
                    listOfNotNull(slot.servantId)
                }
                buildList {
                    slot.servantId?.let { add(it) }
                    addAll(base)
                }.distinct()
            }
            if (svtIds.isNotEmpty()) {
                var expandAllSvts by remember(slot) { mutableStateOf(false) }
                val shownIds = if (expandAllSvts || svtIds.size <= 16) svtIds else svtIds.take(16)
                Text(
                    text = if (slot.fixedServant) {
                        "固定从者"
                    } else {
                        "候选从者（共 ${svtIds.size} 位）"
                    },
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                val rows = remember(shownIds) { shownIds.chunked(4) }
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    rows.forEach { rowIds ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            rowIds.forEach { svtId ->
                                val svt = dataset?.servants?.get(svtId)
                                val isCurrent = svtId == slot.servantId
                                val limit = slot.servantVariants[svtId] ?: if (isCurrent) slot.limitCount else null
                                Column(
                                    modifier = Modifier
                                        .weight(1f)
                                        .clip(RoundedCornerShape(6.dp))
                                        .then(
                                            if (isCurrent) {
                                                Modifier
                                                    .background(
                                                        MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
                                                    )
                                                    .border(
                                                        1.dp,
                                                        MaterialTheme.colorScheme.primary.copy(alpha = 0.6f),
                                                        RoundedCornerShape(6.dp)
                                                    )
                                            } else {
                                                Modifier
                                            }
                                        )
                                        .padding(vertical = 4.dp, horizontal = 2.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally
                                ) {
                                    ServantBorderedCard(
                                        servant = svt,
                                        hosts = hosts,
                                        modifier = Modifier.width(42.dp),
                                        badgeText = if (isCurrent) "当前" else null,
                                        isGrand = isCurrent && slot.enableGrand
                                    )
                                    Spacer(modifier = Modifier.height(2.dp))
                                    Text(
                                        text = svt?.let { it.nameCn.ifBlank { it.name } } ?: "#$svtId",
                                        fontSize = 10.sp,
                                        lineHeight = 12.sp,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        textAlign = TextAlign.Center
                                    )
                                    if (limit != null) {
                                        Text(
                                            text = shortLimitLabel(svt, limit),
                                            fontSize = 9.sp,
                                            lineHeight = 11.sp,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            textAlign = TextAlign.Center
                                        )
                                    }
                                }
                            }
                            repeat(4 - rowIds.size) {
                                Spacer(modifier = Modifier.weight(1f))
                            }
                        }
                    }
                }
                if (svtIds.size > 16) {
                    TextButton(
                        onClick = { expandAllSvts = !expandAllSvts },
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp)
                    ) {
                        Text(if (expandAllSvts) "收起候选从者" else "展开全部 ${svtIds.size} 位候选从者")
                    }
                }
            }
        }

        // 可替换主礼装 (equip1) — 仅在助战位或固定礼装位直接展示，或自由槽位展示当前参考分配
        val equip1Ids = remember(slot) {
            val base = if (slot.equip1Candidates.isNotEmpty()) {
                slot.equip1Candidates
            } else {
                listOfNotNull(slot.equip1?.id)
            }
            buildList {
                slot.equip1?.id?.let { add(it) }
                addAll(base)
            }.distinct()
        }
        if (slot.equip1 != null || equip1Ids.isNotEmpty()) {
            ReplaceableCeGridSection(
                title = when {
                    slot.fixedEquip1 -> "固定主礼装"
                    slot.isSupport -> "助战主礼装"
                    slot.equip1 == null -> "主礼装（当前未装备）"
                    else -> "参考主礼装（可自由调换）"
                },
                currentCeId = slot.equip1?.id,
                currentLimitBreak = slot.equip1?.limitBreak,
                candidateIds = equip1Ids,
                variants = slot.equip1Variants,
                isFixed = slot.fixedEquip1,
                isSupport = slot.isSupport,
                quest = quest,
                dataset = dataset,
                hosts = hosts
            )
        }

        // 可替换冠位礼装 (equip3)
        val showEquip3 = slot.equip3 != null ||
            (slot.enableGrand && quest?.isUseGrandBoard == true && slot.equip3Candidates.isNotEmpty())
        if (showEquip3) {
            val equip3Ids = remember(slot) {
                val base = if (slot.equip3Candidates.isNotEmpty()) {
                    slot.equip3Candidates
                } else {
                    listOfNotNull(slot.equip3?.id)
                }
                buildList {
                    slot.equip3?.id?.let { add(it) }
                    addAll(base)
                }.distinct()
            }
            if (equip3Ids.isNotEmpty()) {
                ReplaceableCeGridSection(
                    title = when {
                        slot.fixedEquip3 -> "固定冠位礼装"
                        slot.isSupport -> "助战冠位礼装"
                        slot.equip3 == null -> "冠位礼装（当前未装备）"
                        else -> "参考冠位礼装（可自由调换）"
                    },
                    currentCeId = slot.equip3?.id,
                    currentLimitBreak = slot.equip3?.limitBreak,
                    candidateIds = equip3Ids,
                    variants = slot.equip3Variants,
                    isFixed = slot.fixedEquip3,
                    isSupport = slot.isSupport,
                    quest = quest,
                    dataset = dataset,
                    hosts = hosts
                )
            }
        }
    }
}

private sealed interface ReplaceableCeDisplayItem {
    data class FlatFive(val isCurrent: Boolean) : ReplaceableCeDisplayItem
    data class Specific(
        val ceId: Int,
        val ce: CraftEssenceData?,
        val limitBreak: Boolean,
        val isCurrent: Boolean
    ) : ReplaceableCeDisplayItem
}

@Composable
private fun ReplaceableCeGridSection(
    title: String,
    currentCeId: Int?,
    currentLimitBreak: Boolean?,
    candidateIds: List<Int>,
    variants: Map<Int, Boolean>,
    isFixed: Boolean,
    isSupport: Boolean,
    quest: QuestPhaseData?,
    dataset: CompactBondDataset?,
    hosts: HostConfig
) {
    // 非固定槽位中，将所有无条件 +5% 候选礼装归并为单一的「5%加成」卡片
    val displayItems = remember(candidateIds, currentCeId, currentLimitBreak, variants, isFixed, isSupport, quest, dataset) {
        val list = mutableListOf<ReplaceableCeDisplayItem>()
        var hasFlatFive = false
        var flatFiveIsCurrent = false
        for (ceId in candidateIds) {
            val ce = dataset?.craftEssences?.get(ceId)
            val isCurrent = ceId == currentCeId
            val limitBreak = variants[ceId] ?: if (isCurrent && currentLimitBreak != null) {
                currentLimitBreak
            } else {
                true
            }
            if (!isFixed && isFlatFiveCe(ce, limitBreak, quest, isSupport = isSupport)) {
                hasFlatFive = true
                if (isCurrent) flatFiveIsCurrent = true
            } else {
                list.add(
                    ReplaceableCeDisplayItem.Specific(
                        ceId = ceId,
                        ce = ce,
                        limitBreak = limitBreak,
                        isCurrent = isCurrent
                    )
                )
            }
        }
        if (hasFlatFive) {
            val item = ReplaceableCeDisplayItem.FlatFive(isCurrent = flatFiveIsCurrent)
            if (flatFiveIsCurrent) list.add(0, item) else list.add(item)
        }
        list
    }

    var expandAll by remember(displayItems, currentCeId) { mutableStateOf(false) }
    val shownItems = if (expandAll || displayItems.size <= 16) displayItems else displayItems.take(16)

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurface
        )
        val rows = remember(shownItems) { shownItems.chunked(4) }
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            rows.forEach { rowItems ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    rowItems.forEach { item ->
                        when (item) {
                            is ReplaceableCeDisplayItem.FlatFive -> {
                                Column(
                                    modifier = Modifier
                                        .weight(1f)
                                        .clip(RoundedCornerShape(6.dp))
                                        .then(
                                            if (item.isCurrent) {
                                                Modifier
                                                    .background(
                                                        MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
                                                    )
                                                    .border(
                                                        1.dp,
                                                        MaterialTheme.colorScheme.primary.copy(alpha = 0.6f),
                                                        RoundedCornerShape(6.dp)
                                                    )
                                            } else {
                                                Modifier
                                            }
                                        )
                                        .padding(vertical = 4.dp, horizontal = 2.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally
                                ) {
                                    FivePercentBondCeCard(
                                        modifier = Modifier.width(40.dp)
                                    )
                                    Spacer(modifier = Modifier.height(2.dp))
                                    Text(
                                        text = "5%加成",
                                        fontSize = 10.sp,
                                        lineHeight = 12.sp,
                                        fontWeight = FontWeight.Medium,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        textAlign = TextAlign.Center
                                    )
                                    Text(
                                        text = if (item.isCurrent) "任意·当前" else "任意+5%",
                                        fontSize = 9.sp,
                                        lineHeight = 11.sp,
                                        color = MaterialTheme.colorScheme.primary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }

                            is ReplaceableCeDisplayItem.Specific -> {
                                Column(
                                    modifier = Modifier
                                        .weight(1f)
                                        .clip(RoundedCornerShape(6.dp))
                                        .then(
                                            if (item.isCurrent) {
                                                Modifier
                                                    .background(
                                                        MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
                                                    )
                                                    .border(
                                                        1.dp,
                                                        MaterialTheme.colorScheme.primary.copy(alpha = 0.6f),
                                                        RoundedCornerShape(6.dp)
                                                    )
                                            } else {
                                                Modifier
                                            }
                                        )
                                        .padding(vertical = 4.dp, horizontal = 2.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally
                                ) {
                                    CraftEssenceBorderedCard(
                                        ce = item.ce,
                                        hosts = hosts,
                                        modifier = Modifier.width(40.dp),
                                        limitBreak = item.limitBreak
                                    )
                                    Spacer(modifier = Modifier.height(2.dp))
                                    Text(
                                        text = item.ce?.let { it.nameCn.ifBlank { it.name } } ?: "#${item.ceId}",
                                        fontSize = 10.sp,
                                        lineHeight = 12.sp,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        textAlign = TextAlign.Center
                                    )
                                    Text(
                                        text = buildString {
                                            append(if (item.limitBreak) "满破" else "普通")
                                            if (item.isCurrent) append("·当前")
                                        },
                                        fontSize = 9.sp,
                                        lineHeight = 11.sp,
                                        color = if (item.limitBreak) {
                                            MaterialTheme.colorScheme.primary
                                        } else {
                                            MaterialTheme.colorScheme.onSurfaceVariant
                                        },
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }
                    repeat(4 - rowItems.size) {
                        Spacer(modifier = Modifier.weight(1f))
                    }
                }
            }
        }
        if (displayItems.size > 16) {
            TextButton(
                onClick = { expandAll = !expandAll },
                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp)
            ) {
                Text(if (expandAll) "收起礼装列表" else "展开全部 ${displayItems.size} 项礼装")
            }
        }
    }
}

@Composable
private fun DetailKeyValueRow(
    title: String,
    value: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    highlightValue: Boolean = false,
    valueColor: Color? = null
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurface
            )
            if (!subtitle.isNullOrBlank()) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        Spacer(modifier = Modifier.width(12.dp))
        Text(
            text = value,
            style = MaterialTheme.typography.bodySmall,
            fontWeight = if (highlightValue) FontWeight.Bold else FontWeight.Medium,
            color = valueColor ?: if (highlightValue) {
                MaterialTheme.colorScheme.primary
            } else {
                MaterialTheme.colorScheme.onSurface
            },
            textAlign = TextAlign.End
        )
    }
}

// ===========================
// Free CE Grouping & Helpers
// ===========================

private fun displayFreeCeName(ceId: Int, ce: CraftEssenceData?): String = when (ceId) {
    in BondCeIdentity.portraits -> "英灵肖像"
    in BondCeIdentity.fsn -> "英灵逢魔"
    in BondCeIdentity.culmination -> "英灵极点"
    else -> ce?.let { it.nameCn.ifBlank { it.name } } ?: "#$ceId"
}

private fun isFlatFiveCe(
    ce: CraftEssenceData?,
    limitBreak: Boolean,
    quest: QuestPhaseData?,
    isSupport: Boolean
): Boolean {
    if (ce == null) return false
    return if (quest != null) {
        BondFlatFiveRule.isFlatFiveCe(ce, limitBreak, quest, isSupport)
    } else {
        val effects = if (limitBreak) ce.mlbBondEffects else ce.normalBondEffects
        BondFlatFiveRule.isFlatFiveEffects(effects)
    }
}

private fun extractCeEffects(
    ce: CraftEssenceData?,
    limitBreak: Boolean,
    quest: QuestPhaseData?,
    isSupport: Boolean
): List<BondEffectData> {
    if (ce == null) return emptyList()
    return if (quest != null) {
        BondEffectExtractor.extractAll(ce, limitBreak, quest, isSupport)
    } else {
        if (limitBreak) ce.mlbBondEffects else ce.normalBondEffects
    }
}

private fun formatCeShortEffect(
    ce: CraftEssenceData?,
    limitBreak: Boolean,
    quest: QuestPhaseData?,
    isSupport: Boolean
): String {
    val effects = extractCeEffects(ce, limitBreak, quest, isSupport)
    if (effects.isEmpty()) return ""
    val totalRate = effects.sumOf { it.rate }
    val totalValue = effects.sumOf { it.value }
    return formatRateAndValue(totalRate, totalValue)
}

private fun groupFreeCraftEssences(
    slots: List<SolvedSlot>,
    quest: QuestPhaseData?,
    dataset: CompactBondDataset?
): List<GroupedFreeCe> {
    var flatFiveCount = 0
    var emptyEquip1Count = 0
    val specificCounts = LinkedHashMap<SolvedCe, Int>()
    val specificCandidates = LinkedHashMap<SolvedCe, LinkedHashSet<Int>>()
    val specificVariants = LinkedHashMap<SolvedCe, MutableMap<Int, Boolean>>()

    fun collect(
        choice: SolvedCe,
        candidates: List<Int>,
        variants: Map<Int, Boolean>
    ) {
        val ce = dataset?.craftEssences?.get(choice.id)
        if (isFlatFiveCe(ce, choice.limitBreak, quest, isSupport = false)) {
            flatFiveCount += 1
        } else {
            specificCounts[choice] = (specificCounts[choice] ?: 0) + 1
            val candSet = specificCandidates.getOrPut(choice) { LinkedHashSet() }
            candSet.add(choice.id)
            candSet.addAll(candidates)
            val varMap = specificVariants.getOrPut(choice) { LinkedHashMap() }
            varMap.putAll(variants)
            varMap[choice.id] = choice.limitBreak
        }
    }

    for (slot in slots) {
        if (slot.isSupport) continue
        val eq1 = slot.equip1
        if (!slot.fixedEquip1) {
            if (eq1 != null) {
                collect(eq1, slot.equip1Candidates, slot.equip1Variants)
            } else if (slot.servantId != null) {
                emptyEquip1Count += 1
            }
        }
        val eq3 = slot.equip3
        if (!slot.fixedEquip3 && slot.enableGrand && eq3 != null) {
            collect(eq3, slot.equip3Candidates, slot.equip3Variants)
        }
    }

    val specifics = specificCounts.entries.map { (choice, count) ->
        val ce = dataset?.craftEssences?.get(choice.id)
        val effects = extractCeEffects(ce, choice.limitBreak, quest, isSupport = false)
        val totalRate = effects.sumOf { it.rate }
        val totalValue = effects.sumOf { it.value }
        GroupedFreeCe.Specific(
            choice = choice,
            ce = ce,
            count = count,
            effectLabel = if (effects.isNotEmpty()) formatRateAndValue(totalRate, totalValue) else "",
            candidateIds = specificCandidates[choice]?.toList() ?: listOf(choice.id),
            variants = specificVariants[choice]?.toMap() ?: mapOf(choice.id to choice.limitBreak),
            sortRate = totalRate,
            sortValue = totalValue
        )
    }.sortedWith(
        compareByDescending<GroupedFreeCe.Specific> { it.sortRate }
            .thenByDescending { it.sortValue }
            .thenBy { it.choice.id }
            .thenByDescending { it.choice.limitBreak }
    )

    return buildList {
        addAll(specifics)
        if (flatFiveCount > 0) {
            add(GroupedFreeCe.FlatFive(count = flatFiveCount))
        }
        if (emptyEquip1Count > 0) {
            add(GroupedFreeCe.EmptySlot(count = emptyEquip1Count))
        }
    }
}

private fun ceVisualToken(
    choice: SolvedCe?,
    fixed: Boolean,
    isSupport: Boolean,
    quest: QuestPhaseData?,
    dataset: CompactBondDataset?
): String {
    if (choice == null) return "NONE"
    val ce = dataset?.craftEssences?.get(choice.id)
    if (!fixed && isFlatFiveCe(ce, choice.limitBreak, quest, isSupport = isSupport)) {
        return "FLAT_5"
    }
    return "${choice.id}:${if (choice.limitBreak) 1 else 0}"
}

/**
 * 构建无固定位置语义的视觉去重键：
 * 相同总羁绊、相同 COST、相同固定位、相同自由从者多重集（前排加成开启时区分前/后排）
 * 以及相同自由礼装多重集（全部无条件 +5% 礼装折叠为单一 "FLAT_5" 令牌）的编队视作视觉等价。
 */
private fun visualUnpinnedKey(
    team: SolvedTeam,
    quest: QuestPhaseData?,
    option: BondSolverOption,
    dataset: CompactBondDataset?
): String {
    val displaySlots = team.previewSlots.ifEmpty { team.slots }.sortedBy { it.position }
    val fixedParts = mutableListOf<String>()
    val freeServantTokens = mutableListOf<String>()
    val freeCeTokens = mutableListOf<String>()
    var emptyEquip1Count = 0
    var freeGrandCeCount = 0

    for (slot in displaySlots) {
        val isFixedSection = slot.fixedServant || slot.isSupport || slot.fixedEquip1 || slot.fixedEquip3
        if (isFixedSection) {
            val svtToken = if (slot.fixedServant) "${slot.servantId ?: -1}:${slot.limitCount ?: -1}" else "F"
            val e1Token = when {
                slot.isSupport -> ceVisualToken(slot.equip1, slot.fixedEquip1, isSupport = true, quest, dataset)
                slot.fixedEquip1 -> ceVisualToken(slot.equip1, fixed = true, isSupport = false, quest, dataset)
                else -> "FREE"
            }
            val e3Token = when {
                slot.isSupport && slot.enableGrand -> ceVisualToken(slot.equip3, slot.fixedEquip3, isSupport = true, quest, dataset)
                slot.fixedEquip3 && slot.enableGrand -> ceVisualToken(slot.equip3, fixed = true, isSupport = false, quest, dataset)
                else -> "FREE"
            }
            fixedParts.add(
                "${slot.position}:${if (slot.isSupport) 1 else 0}:${if (slot.enableGrand) 1 else 0}:$svtToken:$e1Token:$e3Token"
            )
        }

        if (!slot.isSupport && !slot.fixedServant && slot.servantId != null) {
            val lineTag = when {
                !option.frontlineBonus -> "A"
                slot.position < 3 -> "F"
                else -> "B"
            }
            freeServantTokens.add(
                "$lineTag:${slot.servantId}:${slot.limitCount ?: -1}:${if (slot.enableGrand) 1 else 0}"
            )
        }

        if (!slot.isSupport) {
            if (!slot.fixedEquip1) {
                if (slot.equip1 != null) {
                    freeCeTokens.add(ceVisualToken(slot.equip1, fixed = false, isSupport = false, quest, dataset))
                } else if (slot.servantId != null) {
                    emptyEquip1Count++
                }
            }
            if (!slot.fixedEquip3 && slot.enableGrand && slot.equip3 != null) {
                freeGrandCeCount++
                freeCeTokens.add(ceVisualToken(slot.equip3, fixed = false, isSupport = false, quest, dataset))
            }
        }
    }

    freeServantTokens.sort()
    freeCeTokens.sort()

    return buildString {
        append(team.totalBond)
        append('|')
        append(team.totalCost)
        append("|FIX:")
        append(fixedParts.joinToString(","))
        append("|SVT:")
        append(freeServantTokens.joinToString(","))
        append("|CE:")
        append(freeCeTokens.joinToString(","))
        append("|EMPTY1:")
        append(emptyEquip1Count)
        append("|G3:")
        append(freeGrandCeCount)
    }
}

private fun buildStatusPresentation(
    runState: SolverRunUiState,
    solverPhase: SolverPhase?,
    result: BondSolverResult?,
    solverError: String?
): StatusPresentation = when {
    runState == SolverRunUiState.RUNNING -> when (solverPhase) {
        SolverPhase.PREPARING -> StatusPresentation(
            icon = Icons.Outlined.HourglassEmpty,
            text = "正在准备候选池与裁剪等价类…"
        )
        SolverPhase.PROVEN_COLLECTING_CANDIDATES -> StatusPresentation(
            icon = Icons.Outlined.Verified,
            text = if (result?.provenOptimal == true) {
                "已证明最优 · 正在收集同分候选…"
            } else {
                "正在收集候选队伍…"
            },
            isPositive = result?.provenOptimal == true
        )
        else -> StatusPresentation(
            icon = Icons.Outlined.Search,
            text = if (result?.provenOptimal == true) {
                "已证明最优 · 正在完善候选队伍…"
            } else {
                "正在搜索最大羁绊编队…"
            },
            isPositive = result?.provenOptimal == true
        )
    }
    runState == SolverRunUiState.FAILED || solverPhase == SolverPhase.FAILED || solverError != null -> {
        val reason = solverError?.takeIf { it.isNotBlank() }
        StatusPresentation(
            icon = Icons.Outlined.ErrorOutline,
            text = if (reason != null) "求解失败 · $reason" else "求解失败",
            isError = true
        )
    }
    runState == SolverRunUiState.BUDGET_EXHAUSTED || solverPhase == SolverPhase.BUDGET_EXHAUSTED -> StatusPresentation(
        icon = Icons.Outlined.Info,
        text = "搜索预算耗尽，未证明全局最优",
        isWarning = true
    )
    runState == SolverRunUiState.CANCELLED -> {
        val proofLabel = when (result?.provenOptimal) {
            true -> "已证明最优"
            false -> "未证明最优"
            null -> "尚未产生候选"
        }
        StatusPresentation(
            icon = Icons.Outlined.Cancel,
            text = "已取消，保留最后进度 · $proofLabel",
            isPositive = result?.provenOptimal == true
        )
    }
    runState == SolverRunUiState.COMPLETED || solverPhase == SolverPhase.COMPLETED -> when {
        result?.provenOptimal == true && result.best == null -> StatusPresentation(
            icon = Icons.Outlined.SearchOff,
            text = "已完成 · 当前条件下无可行编队"
        )
        result?.provenOptimal == true -> StatusPresentation(
            icon = Icons.Outlined.Verified,
            text = "已完成 · 已证明最优",
            isPositive = true
        )
        else -> StatusPresentation(
            icon = Icons.Outlined.Info,
            text = "已完成 · 未证明全局最优"
        )
    }
    else -> StatusPresentation(
        icon = Icons.Outlined.Info,
        text = "未开始"
    )
}

private fun formatQuestTitle(quest: QuestPhaseData?): String {
    if (quest == null) return "未选择关卡"
    if (quest.isCustom) {
        val base = quest.nameCn.ifBlank { "自定义羁绊" }
        return if (quest.isUseGrandBoard) "$base · 冠位盘" else base
    }
    val title = buildList {
        if (quest.chapterNameCn.isNotBlank()) add(quest.chapterNameCn)
        if (quest.nameCn.isNotBlank()) add(quest.nameCn)
    }.joinToString(" · ").ifBlank { "关卡 #${quest.id}" }
    return "$title · 阶段 ${quest.phase}"
}

private fun formatBaseBondLabel(baseBond: Int?, teapotTimes: Int): String {
    if (baseBond == null) return "基础羁绊 —"
    val baseText = formatInt(baseBond)
    if (teapotTimes <= 1) return "基础羁绊 $baseText"
    val adjusted = formatInt(baseBond * teapotTimes)
    return "基础羁绊 $baseText × $teapotTimes = $adjusted"
}

private fun formatInt(value: Int): String = String.format(Locale.US, "%,d", value)

private fun formatMultiplier(totalBond: Int, baseBond: Int): String? {
    if (baseBond <= 0) return null
    val ratio = totalBond.toDouble() / baseBond.toDouble()
    return "(×${String.format(Locale.US, "%.2f", ratio)})"
}

private fun formatElapsedMs(ms: Long): String = when {
    ms < 1000L -> "$ms ms"
    ms < 60_000L -> "${String.format(Locale.US, "%.3f", ms / 1000.0)} s"
    else -> "${ms / 60_000L} m ${(ms / 1000L) % 60L} s"
}

private fun formatPercent(ratePermille: Int, signed: Boolean = true): String {
    val prefix = if (signed && ratePermille > 0) "+" else ""
    return if (ratePermille % 10 == 0) {
        "$prefix${ratePermille / 10}%"
    } else {
        "$prefix${String.format(Locale.US, "%.1f", ratePermille / 10.0)}%"
    }
}

private fun formatRateAndValue(ratePermille: Int, value: Int): String {
    val parts = buildList {
        if (ratePermille != 0) add(formatPercent(ratePermille, signed = true))
        if (value != 0) add("${if (value > 0) "+" else ""}${formatInt(value)}")
    }
    return if (parts.isEmpty()) "0" else parts.joinToString(" · ")
}

private fun formatTraitGroups(
    dataset: CompactBondDataset?,
    groups: List<List<Int>>
): String {
    val nonEmptyGroups = groups.filter { it.isNotEmpty() }
    if (nonEmptyGroups.isEmpty()) return ""
    return nonEmptyGroups.joinToString(" / ") { group ->
        group.joinToString(" & ") { rawTrait ->
            if (rawTrait < 0) {
                val absId = -rawTrait
                "非${resolveTraitName(dataset, absId)}"
            } else {
                resolveTraitName(dataset, rawTrait)
            }
        }
    }
}

private fun resolveTraitName(dataset: CompactBondDataset?, traitId: Int): String =
    dataset?.traitNames?.get(traitId)?.takeIf { it.isNotBlank() }
        ?: dataset?.eventTraitNames?.get(traitId)?.takeIf { it.isNotBlank() }
        ?: "特性#$traitId"

private fun limitCountToDispLimitCount(limitCount: Int): Int = when (limitCount) {
    0 -> 1
    1, 2 -> 2
    3, 4 -> 3
    else -> limitCount
}

private fun formatLimitName(servant: ServantData?, limit: Int): String {
    if (limit in 0..4) {
        val stage = limitCountToDispLimitCount(limit)
        return "再临 $limit（阶段 $stage）"
    }
    if (limit < 10) return "再临 $limit"
    val costume = servant?.costumes?.get(limit)
        ?: servant?.costumes?.values?.firstOrNull { it.id == limit || it.battleCharaId == limit }
    return costume?.nameCn?.takeIf { it.isNotBlank() } ?: "灵衣 #$limit"
}

private fun shortLimitLabel(servant: ServantData?, limit: Int): String {
    if (limit in 0..4) return "再临$limit"
    if (limit < 10) return "再临$limit"
    val costume = servant?.costumes?.get(limit)
        ?: servant?.costumes?.values?.firstOrNull { it.id == limit || it.battleCharaId == limit }
    return costume?.nameCn?.takeIf { it.isNotBlank() } ?: "灵衣"
}

private fun teamStableKey(team: SolvedTeam): String = buildString {
    append(team.totalBond)
    append('|')
    append(team.totalCost)
    fun appendSlots(slots: List<SolvedSlot>) {
        for (slot in slots) {
            append('|')
            append(slot.position)
            append(':')
            append(slot.servantId ?: -1)
            append(':')
            append(slot.limitCount ?: -1)
            append(':')
            append(if (slot.isSupport) 1 else 0)
            append(':')
            append(if (slot.enableGrand) 1 else 0)
            append(':')
            append(slot.equip1?.id ?: -1)
            append(':')
            append(if (slot.equip1?.limitBreak == true) 1 else 0)
            append(':')
            append(slot.equip3?.id ?: -1)
            append(':')
            append(if (slot.equip3?.limitBreak == true) 1 else 0)
        }
    }
    appendSlots(team.slots)
    if (team.previewSlots.isNotEmpty() && team.previewSlots != team.slots) {
        append("#P")
        appendSlots(team.previewSlots)
    }
}
