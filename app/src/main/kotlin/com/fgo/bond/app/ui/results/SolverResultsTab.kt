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
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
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
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedCard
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
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.fgo.bond.app.state.MainActions
import com.fgo.bond.app.state.MainTab
import com.fgo.bond.app.state.MainUiState
import com.fgo.bond.app.state.SolverRunUiState
import com.fgo.bond.app.ui.components.CraftEssenceFaceIcon
import com.fgo.bond.app.ui.components.ServantFaceIcon
import com.fgo.bond.core.model.AscensionRequirement
import com.fgo.bond.core.model.BondSolverOption
import com.fgo.bond.core.model.BondSolverResult
import com.fgo.bond.core.model.CandidateCesSummary
import com.fgo.bond.core.model.CompactBondDataset
import com.fgo.bond.core.model.FormationSetup
import com.fgo.bond.core.model.HostConfig
import com.fgo.bond.core.model.QuestPhaseData
import com.fgo.bond.core.model.RecipientBondDetails
import com.fgo.bond.core.model.RecipientCeBonus
import com.fgo.bond.core.model.ServantData
import com.fgo.bond.core.model.SolvedSlot
import com.fgo.bond.core.model.SolvedTeam
import com.fgo.bond.core.model.SolverPhase
import com.fgo.bond.core.model.UserAccountProfile
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import java.util.Locale

private const val BOND_15_BONUS_RATE = 250
private const val RESULTS_HELP_TEXT =
    "默认最多保留 100 支候选队伍。其他可行或同分队伍可能被省略。证明仅覆盖经 <5% 自由礼装过滤与单类 5% 归并后的当前设置最高分，较低分队伍不做全局排名。\n\n" +
        "点击任意非空槽位可查看羁绊加成明细、候选从者与可替换礼装。槽位底部的红色下划线表示该从者在此队伍中存在灵基限制。"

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
    var searchDetailsExpanded by remember { mutableStateOf(false) }

    val orderedTeams = remember(result) {
        val bestTeam = result?.best
        val raw = when {
            result == null || bestTeam == null -> emptyList()
            result.candidates.isEmpty() -> listOf(bestTeam)
            else -> result.candidates
        }
        raw.sortedByDescending { it.totalBond }
            .mapIndexed { idx, team ->
                RankedSolvedTeam(
                    rank = idx + 1,
                    team = team,
                    signature = teamStableKey(team)
                )
            }
    }

    val bestRawBond = result?.best?.totalBond ?: orderedTeams.firstOrNull()?.team?.totalBond
    val scoreGroups = remember(orderedTeams, result, bestRawBond) {
        orderedTeams.groupBy { it.team.totalBond }.map { (rawBond, groupTeams) ->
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

    Column(modifier = modifier.fillMaxSize()) {
        ResultsSummaryCard(
            quest = activeQuest,
            result = result,
            teamCount = orderedTeams.size,
            teapotTimes = displayTeapotTimes,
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
            contentPadding = PaddingValues(bottom = 20.dp)
        ) {
            if (showDiagnostics) {
                item(key = "search_details") {
                    SearchDetailsAccordion(
                        result = result,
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
            dataset = state.dataset,
            hosts = state.hostConfig,
            onDismiss = { candidateCesDialogData = null }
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
            .padding(24.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f),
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
            Button(onClick = onGoToTeam) {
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
    teapotTimes: Int,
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
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp)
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
                        "$teamCount 支队伍 · "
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
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 4.dp),
                        modifier = Modifier.height(34.dp)
                    ) {
                        Text(
                            text = "取消",
                            style = MaterialTheme.typography.labelMedium
                        )
                    }
                }
            }

            // 候选池摘要行（从者数 + 礼装 M+ 可点击标签）
            val svtIds = result?.candidateSvtIds
            val candidateCes = result?.candidateCes
            if (svtIds != null || candidateCes != null) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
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
        horizontalArrangement = Arrangement.spacedBy(4.dp)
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
    expanded: Boolean,
    onToggle: () -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    OutlinedCard(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 4.dp),
        shape = RoundedCornerShape(10.dp),
        colors = CardDefaults.outlinedCardColors(containerColor = colorScheme.surface),
        border = BorderStroke(1.dp, colorScheme.outlineVariant)
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(onClick = onToggle)
                    .padding(horizontal = 14.dp, vertical = 10.dp),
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
                    HorizontalDivider(color = colorScheme.outlineVariant.copy(alpha = 0.6f))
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
            FilledTonalButton(onClick = onGoToTeam) {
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
            .padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 4.dp),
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
                shape = RoundedCornerShape(4.dp),
                color = colorScheme.primaryContainer
            ) {
                Text(
                    text = "最优分段",
                    style = MaterialTheme.typography.labelSmall,
                    color = colorScheme.onPrimaryContainer,
                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp)
                )
            }
        } else if (diffDisplay != 0) {
            Text(
                text = "较最优 ${formatInt(diffDisplay)}",
                style = MaterialTheme.typography.labelSmall,
                color = colorScheme.onSurfaceVariant
            )
        }
        Spacer(modifier = Modifier.weight(1f))
        val countLabel = if (group.isBestScore && group.totalTieCount != null) {
            val plus = if (!group.allTiesCollected) "+" else ""
            if (group.totalTieCount > group.teams.size || !group.allTiesCollected) {
                "展示 ${group.teams.size} 队 / 同分 ${group.totalTieCount}$plus"
            } else {
                "本段 ${group.teams.size} 队（同分 ${group.totalTieCount}）"
            }
        } else {
            "本段 ${group.teams.size} 队"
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
    onSlotClick: (SolvedSlot) -> Unit
) {
    val team = ranked.team
    val displaySlots = remember(team) {
        team.previewSlots.ifEmpty { team.slots }
    }
    val slotByPosition = remember(displaySlots) {
        displaySlots.associateBy { it.position }
    }
    val hasAnyEquip3 = remember(displaySlots) {
        displaySlots.any { it.equip3 != null }
    }

    val displayScore = team.totalBond * teapotTimes
    val ownSlotsCount = (option.maxServants.coerceIn(1, 6) - displaySlots.count { it.isSupport }).coerceAtLeast(0)
    val teamBaseBond = (quest?.bond ?: 0) * ownSlotsCount
    val multiplierText = formatMultiplier(displayScore, teamBaseBond)
    val maxCostText = if (result.maxCost == Int.MAX_VALUE) "∞" else result.maxCost.toString()

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 4.dp),
        shape = RoundedCornerShape(12.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            // 卡片头部：排名 + 总羁绊 + COST + 应用到编队按钮
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 2.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Surface(
                            shape = RoundedCornerShape(4.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant
                        ) {
                            Text(
                                text = "#${ranked.rank}",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp)
                            )
                        }
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = formatInt(displayScore),
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        if (multiplierText != null) {
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = multiplierText,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = "COST ${team.totalCost}/$maxCostText",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                FilledTonalButton(
                    onClick = onApply,
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 0.dp),
                    modifier = Modifier.height(32.dp)
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Check,
                        contentDescription = null,
                        modifier = Modifier.size(15.dp)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = "应用到编队",
                        style = MaterialTheme.typography.labelMedium
                    )
                }
            }

            // 6 槽横向预览 + 底部 2 行数值 + 灵基限制红线
            BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
                val spacing = 3.dp
                val slotWidth = (maxWidth - spacing * 5) / 6f
                val svtSize = (slotWidth - 2.dp).coerceIn(30.dp, 54.dp)
                val ceSize = (svtSize * 0.78f).coerceIn(24.dp, 42.dp)
                val equip3Size = (svtSize * 0.68f).coerceIn(22.dp, 36.dp)
                val baseDisplayBond = (quest?.bond ?: 0) * teapotTimes

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(spacing),
                    verticalAlignment = Alignment.Top
                ) {
                    for (pos in 0 until 6) {
                        val slot = slotByPosition[pos]
                        TeamSlotPreviewColumn(
                            team = team,
                            teamSignature = ranked.signature,
                            slot = slot,
                            formation = formation,
                            dataset = dataset,
                            hosts = hosts,
                            svtSize = svtSize,
                            ceSize = ceSize,
                            equip3Size = equip3Size,
                            hasAnyEquip3 = hasAnyEquip3,
                            baseDisplayBond = baseDisplayBond,
                            teapotTimes = teapotTimes,
                            ascensionCache = ascensionCache,
                            ascensionSemaphore = ascensionSemaphore,
                            actions = actions,
                            onSlotClick = onSlotClick,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun TeamSlotPreviewColumn(
    team: SolvedTeam,
    teamSignature: String,
    slot: SolvedSlot?,
    formation: FormationSetup,
    dataset: CompactBondDataset?,
    hosts: HostConfig,
    svtSize: Dp,
    ceSize: Dp,
    equip3Size: Dp,
    hasAnyEquip3: Boolean,
    baseDisplayBond: Int,
    teapotTimes: Int,
    ascensionCache: SnapshotStateMap<AscensionCacheKey, AscensionRequirement>,
    ascensionSemaphore: Semaphore,
    actions: MainActions,
    onSlotClick: (SolvedSlot) -> Unit,
    modifier: Modifier = Modifier
) {
    val isOwnServant = slot != null && !slot.isSupport && slot.servantId != null
    val isNonEmpty = slot != null && (slot.isSupport || slot.servantId != null || slot.equip1 != null || slot.equip3 != null)

    val cacheKey = if (isOwnServant) {
        AscensionCacheKey(teamSignature, slot.position)
    } else {
        null
    }

    if (cacheKey != null && slot != null) {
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

    val ascensionReq = cacheKey?.let { ascensionCache[it] }
    val restricted = ascensionReq?.restricted == true

    val displayServant = remember(slot, formation, dataset) {
        if (slot == null || slot.isSupport || slot.servantId == null) {
            null
        } else {
            val dispId = if (slot.fixedServant) {
                formation.slots.getOrNull(slot.position)?.dispServantId
            } else {
                null
            }
            dispId?.let { dataset?.servants?.get(it) } ?: dataset?.servants?.get(slot.servantId)
        }
    }

    val equip1Ce = slot?.equip1?.let { dataset?.craftEssences?.get(it.id) }
    val equip3Ce = slot?.equip3?.let { dataset?.craftEssences?.get(it.id) }
    val svtBadge = if (isOwnServant && slot.servantCandidates.size > 1) {
        "+${slot.servantCandidates.size - 1}"
    } else {
        null
    }

    Column(
        modifier = modifier
            .clip(RoundedCornerShape(6.dp))
            .then(
                if (isNonEmpty) {
                    Modifier.clickable { onSlotClick(slot) }
                } else {
                    Modifier
                }
            )
            .padding(vertical = 2.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(3.dp)
    ) {
        // 从者头像（含助战 / 冠位 / +N 同类候选角标）
        ServantFaceIcon(
            servant = displayServant,
            hosts = hosts,
            size = svtSize,
            badgeText = svtBadge,
            isGrand = slot?.enableGrand == true,
            isSupport = slot?.isSupport == true,
            modifier = if (isNonEmpty) Modifier else Modifier.alpha(0.38f)
        )

        // 主礼装 equip1
        CraftEssenceFaceIcon(
            ce = equip1Ce,
            hosts = hosts,
            size = ceSize,
            limitBreak = slot?.equip1?.limitBreak ?: true,
            emptyLabel = if (isNonEmpty) "无" else "—",
            modifier = if (equip1Ce != null || isNonEmpty) Modifier else Modifier.alpha(0.38f)
        )

        // 冠位礼装 equip3（仅当该队存在 equip3 时预留此行）
        if (hasAnyEquip3) {
            val slotEquip3 = slot?.equip3
            if (slotEquip3 != null) {
                CraftEssenceFaceIcon(
                    ce = equip3Ce,
                    hosts = hosts,
                    size = equip3Size,
                    limitBreak = slotEquip3.limitBreak,
                    emptyLabel = "冠"
                )
            } else {
                Spacer(modifier = Modifier.height(equip3Size))
            }
        }

        // 底部 2 行羁绊数值 + 灵基限制红线
        if (!isOwnServant) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(28.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "–",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        } else {
            val totalDisplay = slot.bond * teapotTimes
            val deltaDisplay = if (totalDisplay == 0) 0 else totalDisplay - baseDisplayBond
            val deltaText = if (deltaDisplay >= 0) "+$deltaDisplay" else "$deltaDisplay"
            val totalText = "$totalDisplay"
            val deltaFontSize = if (deltaText.length >= 6) 8.5.sp else 9.5.sp
            val totalFontSize = if (totalText.length >= 6) 9.5.sp else 10.5.sp

            Column(
                modifier = Modifier
                    .fillMaxWidth()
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
                    Spacer(modifier = Modifier.height(4.5.dp))
                }
            }
        }
    }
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
private fun CandidateCesDialog(
    summary: CandidateCesSummary,
    dataset: CompactBondDataset?,
    hosts: HostConfig,
    onDismiss: () -> Unit
) {
    val hasAny = summary.traitRestricted.isNotEmpty() ||
        summary.limited.isNotEmpty() ||
        summary.repeatable.isNotEmpty()

    AlertDialog(
        onDismissRequest = onDismiss,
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
                        text = "自由候选规则：无条件全体 +5% 自由礼装统一归并为一类，自动跳过 <5% 的自由礼装（手动固定礼装不受此限制）。",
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
                            subtitle = "单张唯一或同家族限带 1 张（如午茶、英灵肖像、FSN 礼装）",
                            ceIds = summary.limited,
                            badgeOverlay = null,
                            dataset = dataset,
                            hosts = hosts
                        )
                    }
                    if (summary.repeatable.isNotEmpty()) {
                        CandidateCeGroupSection(
                            title = "可重复自由礼装（${summary.repeatable.size}）",
                            subtitle = "可无限重复（∞）；无条件 +5% 已归并为一类，并跳过 <5%",
                            ceIds = summary.repeatable,
                            badgeOverlay = "∞",
                            dataset = dataset,
                            hosts = hosts
                        )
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
                            Box {
                                CraftEssenceFaceIcon(
                                    ce = ce,
                                    hosts = hosts,
                                    size = 46.dp,
                                    limitBreak = true,
                                    emptyLabel = "#$ceId"
                                )
                                if (!badgeOverlay.isNullOrBlank()) {
                                    Box(
                                        modifier = Modifier
                                            .align(Alignment.TopStart)
                                            .background(
                                                color = Color(0xCC111318),
                                                shape = RoundedCornerShape(bottomEnd = 4.dp)
                                            )
                                            .padding(horizontal = 3.dp, vertical = 0.5.dp)
                                    ) {
                                        Text(
                                            text = badgeOverlay,
                                            color = Color.White,
                                            fontSize = 9.sp,
                                            lineHeight = 10.sp,
                                            fontWeight = FontWeight.Bold
                                        )
                                    }
                                }
                            }
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                text = ce?.let { it.nameCn.ifBlank { it.name } } ?: "#$ceId",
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
    val formSvt = (if (slot.fixedServant) {
        formation.slots.getOrNull(slot.position)?.dispServantId?.let { dataset?.servants?.get(it) }
    } else {
        null
    }) ?: targetSvt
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
        add("位置 #${slot.position + 1}")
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
        title = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                ServantFaceIcon(
                    servant = formSvt,
                    hosts = hosts,
                    size = 40.dp,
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
                            title = "该槽总羁绊",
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
    dataset: CompactBondDataset?,
    hosts: HostConfig,
    teapotTimes: Int
) {
    val colorScheme = MaterialTheme.colorScheme
    val maxCap = dataset?.maxFriendShipUpRatio ?: 5000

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

        // 礼装加成来源
        details.craftEssences.forEach { ceBonus ->
            RecipientCeBonusRow(
                bonus = ceBonus,
                displaySlots = displaySlots,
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
    displaySlots: List<SolvedSlot>,
    dataset: CompactBondDataset?,
    hosts: HostConfig
) {
    val ce = dataset?.craftEssences?.get(bonus.ce.id)
    val wearer = displaySlots.firstOrNull { it.position == bonus.wearerPosition }
    val traitSummary = remember(bonus.targetTraitGroups, dataset) {
        formatTraitGroups(dataset, bonus.targetTraitGroups)
    }
    val ceTitle = buildList {
        add("#${bonus.wearerPosition + 1}")
        if (wearer?.isSupport == true) add("助战")
        add(ce?.let { it.nameCn.ifBlank { it.name } } ?: "礼装 #${bonus.ce.id}")
    }.joinToString(" · ") + if (bonus.ce.limitBreak) "（满破）" else "（普通）"

    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        CraftEssenceFaceIcon(
            ce = ce,
            hosts = hosts,
            size = 36.dp,
            limitBreak = bonus.ce.limitBreak,
            emptyLabel = "#${bonus.ce.id}"
        )
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = ceTitle,
                style = MaterialTheme.typography.bodySmall,
                fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            if (traitSummary.isNotBlank()) {
                Text(
                    text = traitSummary,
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
                                    ServantFaceIcon(
                                        servant = svt,
                                        hosts = hosts,
                                        size = 42.dp,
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

        // 可替换主礼装 (equip1)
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
                    slot.equip1 == null -> "主礼装（当前未装备 · 候选 ${equip1Ids.size} 张）"
                    else -> "可替换主礼装（共 ${equip1Ids.size} 张）"
                },
                currentCeId = slot.equip1?.id,
                currentLimitBreak = slot.equip1?.limitBreak,
                candidateIds = equip1Ids,
                variants = slot.equip1Variants,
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
                        slot.equip3 == null -> "冠位礼装（当前未装备 · 候选 ${equip3Ids.size} 张）"
                        else -> "可替换冠位礼装（共 ${equip3Ids.size} 张）"
                    },
                    currentCeId = slot.equip3?.id,
                    currentLimitBreak = slot.equip3?.limitBreak,
                    candidateIds = equip3Ids,
                    variants = slot.equip3Variants,
                    dataset = dataset,
                    hosts = hosts
                )
            }
        }
    }
}

@Composable
private fun ReplaceableCeGridSection(
    title: String,
    currentCeId: Int?,
    currentLimitBreak: Boolean?,
    candidateIds: List<Int>,
    variants: Map<Int, Boolean>,
    dataset: CompactBondDataset?,
    hosts: HostConfig
) {
    var expandAll by remember(candidateIds, currentCeId) { mutableStateOf(false) }
    val shownIds = if (expandAll || candidateIds.size <= 16) candidateIds else candidateIds.take(16)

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
        val rows = remember(shownIds) { shownIds.chunked(4) }
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            rows.forEach { rowIds ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    rowIds.forEach { ceId ->
                        val ce = dataset?.craftEssences?.get(ceId)
                        val isCurrent = ceId == currentCeId
                        val limitBreak = variants[ceId] ?: if (isCurrent && currentLimitBreak != null) {
                            currentLimitBreak
                        } else {
                            true
                        }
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
                            CraftEssenceFaceIcon(
                                ce = ce,
                                hosts = hosts,
                                size = 40.dp,
                                limitBreak = limitBreak,
                                emptyLabel = "#$ceId"
                            )
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                text = ce?.let { it.nameCn.ifBlank { it.name } } ?: "#$ceId",
                                fontSize = 10.sp,
                                lineHeight = 12.sp,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                textAlign = TextAlign.Center
                            )
                            Text(
                                text = buildString {
                                    append(if (limitBreak) "满破" else "普通")
                                    if (isCurrent) append("·当前")
                                },
                                fontSize = 9.sp,
                                lineHeight = 11.sp,
                                color = if (limitBreak) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                },
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                    repeat(4 - rowIds.size) {
                        Spacer(modifier = Modifier.weight(1f))
                    }
                }
            }
        }
        if (candidateIds.size > 16) {
            TextButton(
                onClick = { expandAll = !expandAll },
                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp)
            ) {
                Text(if (expandAll) "收起礼装列表" else "展开全部 ${candidateIds.size} 张礼装")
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
