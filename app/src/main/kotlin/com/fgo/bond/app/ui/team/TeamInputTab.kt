@file:OptIn(ExperimentalMaterial3Api::class)

package com.fgo.bond.app.ui.team

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.AddCircleOutline
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.fgo.bond.app.state.AppRoute
import com.fgo.bond.app.state.MainActions
import com.fgo.bond.app.state.MainUiState
import com.fgo.bond.app.ui.components.CraftEssenceBorderedCard
import com.fgo.bond.app.ui.components.CraftEssenceStripIcon
import com.fgo.bond.app.ui.components.ServantBorderedCard
import com.fgo.bond.app.ui.components.TeapotItemIcon
import com.fgo.bond.app.ui.pickers.CraftEssencePickerSheet
import com.fgo.bond.app.ui.pickers.QuestPickerDialog
import com.fgo.bond.app.ui.pickers.ServantPickerSheet
import com.fgo.bond.app.ui.pickers.SlotEditorSheet
import com.fgo.bond.app.ui.pickers.collapseCeIdsForDisplay
import com.fgo.bond.app.ui.pickers.countDistinctSelectedEntries
import com.fgo.bond.app.ui.pickers.mergedCeSeriesFor
import com.fgo.bond.core.model.*
import com.fgo.bond.core.rules.BondGrandRules
import com.fgo.bond.core.rules.BondReleaseRules
import java.time.Instant
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

private const val kSlotCount = 6
private val jpDateFormatter: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd")
private val jpDateTimeFormatter: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm")

private sealed interface NumberDialogState {
    data class SlotAddValue(val position: Int, val current: Int) : NumberDialogState
    data class SlotAddRate(val position: Int, val currentPermille: Int) : NumberDialogState
    data object MaxCost : NumberDialogState
    data object MaxBond : NumberDialogState
}

@Composable
fun TeamInputTab(
    state: MainUiState,
    actions: MainActions,
    modifier: Modifier = Modifier
) {
    var showQuestPicker by remember { mutableStateOf(false) }
    var editingSlotPosition by remember { mutableStateOf<Int?>(null) }
    var paramsDialogInitialSlot by remember { mutableStateOf<Int?>(null) }
    var pendingMaxServantsReduction by remember { mutableStateOf<Int?>(null) }
    var showExcludeSvtPicker by remember { mutableStateOf(false) }
    var showExcludeCePicker by remember { mutableStateOf(false) }
    var showSupportAllowedCePicker by remember { mutableStateOf(false) }
    var showMaxBondListDialog by remember { mutableStateOf(false) }
    var numberDialog by remember { mutableStateOf<NumberDialogState?>(null) }

    val defaultMaxCost = remember(state.dataset) { state.dataset?.userLevel?.values?.maxOrNull() ?: 0 }
    val maxMasterLevel = remember(state.dataset) { state.dataset?.userLevel?.keys?.maxOrNull() ?: 0 }
    val accountMasterCost = remember(state.dataset, state.account) {
        state.account?.masterLevel?.takeIf { it > 0 }?.let { state.dataset?.userLevel?.get(it) }
    }
    val effectiveMaxCost = state.option.maxCost ?: defaultMaxCost
    val supportAllowedCount = remember(state.option.supportAllowedCes) {
        countDistinctSelectedEntries(state.option.supportAllowedCes)
    }
    val maxBondServants = remember(state.account, state.dataset) {
        state.account?.ownedServants?.values
            ?.filter { it.owned && it.isReachBondLimit && (state.dataset == null || state.dataset.servants[it.svtId]?.isUserSvt == true) }
            ?.sortedWith(
                compareByDescending<OwnedServantState> { it.friendshipRank }
                    .thenBy { state.dataset?.servants?.get(it.svtId)?.collectionNo ?: Int.MAX_VALUE }
                    .thenBy { it.svtId }
            )
            .orEmpty()
    }
    val reachBondLimitCount = maxBondServants.size
    val bond15Count = remember(maxBondServants) { maxBondServants.count { it.friendshipRank >= 15 } }

    Column(modifier = modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        LazyColumn(
            modifier = Modifier.weight(1f).fillMaxWidth(),
            contentPadding = PaddingValues(top = 4.dp, bottom = 14.dp)
        ) {
            if (state.dataset == null) {
                item(key = "missing_data_banner") {
                    MissingDatasetBanner(state.isSyncing) { actions.openRoute(AppRoute.DATA_SYNC) }
                }
            }
            item(key = "quest_and_release_section") {
                QuestAndReleaseSection(
                    state = state,
                    onOpenQuestPicker = { showQuestPicker = true },
                    onRetryQuest = actions::retryCurrentQuest,
                    onSelectReleaseReference = actions::updateReleaseReference,
                    onSetForceGrandBoard = actions::setForceGrandBoard
                )
            }
            item(key = "formation_section") {
                FormationSection(
                    state = state,
                    reachBondLimitCount = reachBondLimitCount,
                    supportAllowedCount = supportAllowedCount,
                    onOpenSupportAllowedCes = { showSupportAllowedCePicker = true },
                    onToggleBondNotFullOnly = { actions.setBondNotFullOnly(!state.option.bondNotFullOnly) },
                    onSlotClick = { editingSlotPosition = it },
                    onRestoreSupportSlot = { targetPos ->
                        val cur = state.formation.slots.getOrElse(targetPos) { FormationSlotInput() }
                        actions.updateSlot(
                            targetPos,
                            cur.copy(servantId = null, dispServantId = null, isSupport = true)
                        )
                    },
                    onClearServants = {
                        for (pos in 0 until kSlotCount) {
                            val slot = state.formation.slots.getOrElse(pos) { FormationSlotInput() }
                            if (!slot.isSupport) {
                                actions.updateSlot(pos, slot.copy(servantId = null, dispServantId = null, limitCount = 4, grandSvt = false))
                                actions.updateSlotBonus(pos, SlotCustomBonus())
                            }
                        }
                    },
                    onClearCes = {
                        for (pos in 0 until kSlotCount) {
                            val slot = state.formation.slots.getOrElse(pos) { FormationSlotInput() }
                            if (slot.equip1 != null || slot.equip2 != null || slot.equip3 != null) {
                                actions.updateSlot(pos, slot.copy(equip1 = null, equip2 = null, equip3 = null))
                            }
                        }
                    }
                )
            }
            item(key = "custom_bonus_preview_section") {
                CustomBonusAndPreviewSection(
                    state = state,
                    effectiveMaxCost = effectiveMaxCost,
                    onEditAddValue = { pos, cur -> numberDialog = NumberDialogState.SlotAddValue(pos, cur) },
                    onEditAddRate = { pos, cur -> numberDialog = NumberDialogState.SlotAddRate(pos, cur) },
                    onUpdateSlotBonus = actions::updateSlotBonus,
                    onOpenParams = { paramsDialogInitialSlot = it }
                )
            }
            item(key = "bond_bonus_settings_section") {
                BondBonusSettingsSection(
                    state = state,
                    onSetEnableEvent = actions::setEnableEvent,
                    onSetCampaignEnabled = actions::setCampaignEnabled,
                    onSetTeapotTimes = actions::setTeapotTimes,
                    onSetFrontlineBonus = actions::setFrontlineBonus
                )
            }
            item(key = "solver_limits_banner") { SolverLimitsBanner() }
            item(key = "general_limits_section") {
                GeneralLimitsSection(
                    state = state,
                    effectiveMaxCost = effectiveMaxCost,
                    defaultMaxCost = defaultMaxCost,
                    maxMasterLevel = maxMasterLevel,
                    onEditMaxCost = { numberDialog = NumberDialogState.MaxCost },
                    onRequestMaxServantsChange = { newCount ->
                        val cur = state.option.maxServants.coerceIn(1, kSlotCount)
                        if (newCount < cur && hasTrailingOccupiedSlots(state.formation, state.option, newCount)) {
                            pendingMaxServantsReduction = newCount
                        } else actions.setMaxServants(newCount)
                    },
                    onSetMaxGrandServants = actions::setMaxGrandServants
                )
            }
            item(key = "account_filters_section") {
                AccountFiltersSection(
                    state = state,
                    reachBondLimitCount = reachBondLimitCount,
                    bond15Count = bond15Count,
                    actions = actions,
                    onEditMaxBond = { numberDialog = NumberDialogState.MaxBond }
                )
            }
            item(key = "support_allowed_ces_card") {
                Spacer(Modifier.height(10.dp))
                val collapsedSupportAllowedCeIds = remember(state.option.supportAllowedCes, state.dataset, state.account) {
                    collapseCeIdsForDisplay(state.option.supportAllowedCes, state.dataset, state.account)
                }
                ExcludedGridCard(
                    title = "助战 - 礼装候选",
                    ids = collapsedSupportAllowedCeIds,
                    onAddClick = { showSupportAllowedCePicker = true },
                    headerAction = {
                        if (supportAllowedCount > 0) {
                            Text(
                                text = "清空($supportAllowedCount)",
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.Medium,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(6.dp))
                                    .clickable { actions.setSupportAllowedCes(emptySet()) }
                                    .padding(horizontal = 8.dp, vertical = 4.dp)
                            )
                        } else {
                            Text(
                                text = "不限",
                                fontSize = 13.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(horizontal = 6.dp)
                            )
                        }
                    },
                    subHeader = {
                        val isLimited = supportAllowedCount > 0
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(start = 12.dp, end = 12.dp, bottom = 10.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .background(
                                    if (isLimited) MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.65f)
                                    else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)
                                )
                                .clickable { showSupportAllowedCePicker = true }
                                .padding(horizontal = 10.dp, vertical = 7.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = if (isLimited) {
                                    "助战自由位仅从以下 $supportAllowedCount 项礼装中选择（点击卡片移除）"
                                } else {
                                    "当前不限助战礼装；点击 + 可限定助战只能选指定礼装"
                                },
                                fontSize = 12.sp,
                                lineHeight = 16.sp,
                                color = if (isLimited) {
                                    MaterialTheme.colorScheme.onSecondaryContainer
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                },
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                ) { id, mod ->
                    val ce = state.dataset?.craftEssences?.get(id)
                    val series = mergedCeSeriesFor(id)
                    val removeIds = series?.memberIds ?: setOf(id)
                    CraftEssenceBorderedCard(
                        ce = ce,
                        hosts = state.hostConfig,
                        limitBreak = true,
                        badgeText = series?.shortBadge ?: if (ce == null) "#$id" else null,
                        modifier = mod.clickable { actions.setSupportAllowedCes(state.option.supportAllowedCes - removeIds) }
                    )
                }
            }
            item(key = "excluded_servants_card") {
                Spacer(Modifier.height(10.dp))
                ExcludedGridCard(
                    title = "排除 - 从者",
                    ids = state.option.excludedSvts,
                    onAddClick = { showExcludeSvtPicker = true },
                    headerAction = {
                        BondNotFullTogglePill(
                            enabled = state.option.bondNotFullOnly,
                            hasAccount = state.account != null,
                            reachBondLimitCount = reachBondLimitCount,
                            onToggle = { actions.setBondNotFullOnly(!state.option.bondNotFullOnly) }
                        )
                    },
                    subHeader = if (state.option.bondNotFullOnly) {
                        {
                            MaxBondExcludedBanner(
                                hasAccount = state.account != null,
                                reachBondLimitCount = reachBondLimitCount,
                                bond15Count = bond15Count,
                                onInspect = { showMaxBondListDialog = true },
                                onOpenImport = { actions.openRoute(AppRoute.IMPORT_TOPLOGIN) }
                            )
                        }
                    } else null
                ) { id, mod ->
                    val svt = state.dataset?.servants?.get(id)
                    ServantBorderedCard(
                        servant = svt,
                        hosts = state.hostConfig,
                        badgeText = if (svt == null) "#$id" else null,
                        modifier = mod.clickable { actions.setExcludedSvts(state.option.excludedSvts - id) }
                    )
                }
            }
            item(key = "excluded_ces_card") {
                Spacer(Modifier.height(10.dp))
                val collapsedExcludedCeIds = remember(state.option.excludedCes, state.dataset, state.account) {
                    collapseCeIdsForDisplay(state.option.excludedCes, state.dataset, state.account)
                }
                ExcludedGridCard("排除 - 概念礼装", collapsedExcludedCeIds, { showExcludeCePicker = true }) { id, mod ->
                    val ce = state.dataset?.craftEssences?.get(id)
                    val series = mergedCeSeriesFor(id)
                    val removeIds = series?.memberIds ?: setOf(id)
                    CraftEssenceBorderedCard(
                        ce = ce,
                        hosts = state.hostConfig,
                        limitBreak = true,
                        badgeText = series?.shortBadge ?: if (ce == null) "#$id" else null,
                        modifier = mod.clickable { actions.setExcludedCes(state.option.excludedCes - removeIds) }
                    )
                }
            }
        }
        BottomSolveBar(state, actions::startSolve, actions::cancelSolve)
    }

    if (showQuestPicker) {
        QuestPickerDialog(
            dataset = state.dataset,
            currentQuestInput = state.option.quest,
            currentResolved = state.resolvedQuest,
            lookupMetadata = { actions.lookupQuestMetadata(it) },
            onSelectQuestPhase = { q, p -> showQuestPicker = false; actions.selectResolvedQuest(q, p) },
            onSelectCustomBond = { b, g -> showQuestPicker = false; actions.selectCustomBond(b, g) },
            onDismiss = { showQuestPicker = false }
        )
    }
    editingSlotPosition?.let { pos ->
        val currentSlot = state.formation.slots.getOrElse(pos) { FormationSlotInput() }
        val activeSlotLimit = state.option.maxServants.coerceIn(1, kSlotCount)
        val hasOtherSupport = (0 until activeSlotLimit).any { i ->
            i != pos && state.formation.slots.getOrNull(i)?.isSupport == true
        }
        SlotEditorSheet(
            position = pos,
            slot = currentSlot,
            dataset = state.dataset,
            account = state.account,
            hostConfig = state.hostConfig,
            questIsUseGrandBoard = state.effectiveQuestIsUseGrandBoard,
            activeEventId = state.resolvedQuest?.logicEventId ?: 0,
            hasOtherSupport = hasOtherSupport,
            onEnableGrandBoard = { actions.setForceGrandBoard(true) },
            onSave = { editingSlotPosition = null; actions.updateSlot(pos, it) },
            onClear = {
                editingSlotPosition = null
                // 助战位清空仅清空从者/礼装/冠位，保留助战标记，避免误把助战槽变成第 6 名自有从者
                actions.updateSlot(pos, FormationSlotInput(isSupport = currentSlot.isSupport))
            },
            onDismiss = { editingSlotPosition = null }
        )
    }
    TeamNumberDialogs(
        dialog = numberDialog,
        state = state,
        defaultMaxCost = defaultMaxCost,
        maxMasterLevel = maxMasterLevel,
        accountMasterCost = accountMasterCost,
        actions = actions,
        onDismiss = { numberDialog = null }
    )
    pendingMaxServantsReduction?.let { targetCount ->
        AlertDialog(
            onDismissRequest = { pendingMaxServantsReduction = null },
            title = { Text("清空 ${targetCount + 1}–6 号槽位") },
            text = { Text("第 ${targetCount + 1}–6 号槽位当前包含已配置的从者、助战、礼装或自定义羁绊加成。将最多从者数调整为 $targetCount 后，超出槽位将被禁用并在求解时清空，是否继续？") },
            confirmButton = {
                TextButton(onClick = { pendingMaxServantsReduction = null; actions.setMaxServants(targetCount) }) { Text("确认调整") }
            },
            dismissButton = { TextButton(onClick = { pendingMaxServantsReduction = null }) { Text("取消") } }
        )
    }
    paramsDialogInitialSlot?.let { ManualParamsDialog(state, it) { paramsDialogInitialSlot = null } }
    if (showExcludeSvtPicker) {
        ServantPickerSheet(
            dataset = state.dataset,
            account = state.account,
            hostConfig = state.hostConfig,
            title = "排除 - 从者",
            multiSelect = true,
            initialSelectedIds = state.option.excludedSvts,
            onMultiConfirm = { showExcludeSvtPicker = false; actions.setExcludedSvts(it) },
            onDismiss = { showExcludeSvtPicker = false }
        )
    }
    if (showExcludeCePicker) {
        CraftEssencePickerSheet(
            dataset = state.dataset,
            account = state.account,
            hostConfig = state.hostConfig,
            title = "排除 - 概念礼装",
            multiSelect = true,
            initialSelectedIds = state.option.excludedCes,
            defaultBondFilterOnly = true,
            activeEventId = state.resolvedQuest?.logicEventId ?: 0,
            onMultiConfirm = { showExcludeCePicker = false; actions.setExcludedCes(it) },
            onDismiss = { showExcludeCePicker = false }
        )
    }
    if (showSupportAllowedCePicker) {
        CraftEssencePickerSheet(
            dataset = state.dataset,
            account = state.account,
            hostConfig = state.hostConfig,
            title = "助战 - 礼装候选",
            multiSelect = true,
            initialSelectedIds = state.option.supportAllowedCes,
            defaultBondFilterOnly = true,
            activeEventId = state.resolvedQuest?.logicEventId ?: 0,
            onMultiConfirm = { showSupportAllowedCePicker = false; actions.setSupportAllowedCes(it) },
            onDismiss = { showSupportAllowedCePicker = false }
        )
    }
    if (showMaxBondListDialog) {
        MaxBondServantsDialog(
            maxBondServants = maxBondServants,
            bond15Count = bond15Count,
            dataset = state.dataset,
            hosts = state.hostConfig,
            onDisable = {
                showMaxBondListDialog = false
                actions.setBondNotFullOnly(false)
            },
            onDismiss = { showMaxBondListDialog = false }
        )
    }
    state.validationError?.let { ValidationErrorDialog(it, state, actions::dismissValidationError) }
}

@Composable
private fun TeamNumberDialogs(
    dialog: NumberDialogState?,
    state: MainUiState,
    defaultMaxCost: Int,
    maxMasterLevel: Int,
    accountMasterCost: Int?,
    actions: MainActions,
    onDismiss: () -> Unit
) {
    when (dialog) {
        is NumberDialogState.SlotAddValue -> ChaldeaNumberInputDialog(
            title = "自定义 +数值（槽位 #${dialog.position + 1}）",
            label = "固定羁绊值（例如 50）",
            initialText = if (dialog.current > 0) dialog.current.toString() else "",
            allowDecimal = false,
            onDismiss = onDismiss,
            onConfirm = { raw ->
                val prev = state.option.svtBonus.getOrElse(dialog.position) { SlotCustomBonus() }
                actions.updateSlotBonus(dialog.position, prev.copy(addValue = raw.toIntOrNull()?.coerceAtLeast(0) ?: 0))
                onDismiss()
            }
        )
        is NumberDialogState.SlotAddRate -> ChaldeaNumberInputDialog(
            title = "自定义 +%（槽位 #${dialog.position + 1}）",
            label = "加成百分比（输入 20 表示 +20%）",
            initialText = formatPermilleForInput(dialog.currentPermille),
            allowDecimal = true,
            suffix = "%",
            onDismiss = onDismiss,
            onConfirm = { raw ->
                val prev = state.option.svtBonus.getOrElse(dialog.position) { SlotCustomBonus() }
                actions.updateSlotBonus(dialog.position, prev.copy(addRate = parsePercentInputToPermille(raw)))
                onDismiss()
            }
        )
        NumberDialogState.MaxCost -> ChaldeaMaxCostDialog(
            currentMaxCost = state.option.maxCost,
            defaultMaxCost = defaultMaxCost,
            maxMasterLevel = maxMasterLevel,
            accountMasterLevel = state.account?.masterLevel ?: 0,
            accountMasterCost = accountMasterCost,
            onDismiss = onDismiss,
            onConfirm = { actions.setMaxCost(it); onDismiss() }
        )
        NumberDialogState.MaxBond -> ChaldeaNumberInputDialog(
            title = "羁绊上限筛选",
            label = "最大羁绊等级（0 = 不限，1–15）",
            initialText = state.option.maxBond.toString(),
            allowDecimal = false,
            helperText = "设为 0 表示不限制；设置 N（1–15）时仅纳入当前羁绊 < N 的自由从者（例如设为 15 即排除 15 绊）。",
            onDismiss = onDismiss,
            onConfirm = { raw -> actions.setMaxBond((raw.toIntOrNull() ?: 0).coerceIn(0, 15)); onDismiss() }
        )
        null -> Unit
    }
}

@Composable
private fun MissingDatasetBanner(isSyncing: Boolean, onOpenSync: () -> Unit) {
    Surface(
        onClick = onOpenSync,
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.secondaryContainer,
        tonalElevation = 0.dp,
        shadowElevation = 0.dp,
        modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 6.dp)
    ) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Filled.CloudDownload, null, tint = MaterialTheme.colorScheme.onSecondaryContainer, modifier = Modifier.size(26.dp))
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(if (isSyncing) "正在同步基础游戏数据…" else "尚未同步基础游戏数据", fontSize = 14.5.sp, fontWeight = FontWeight.Medium, color = MaterialTheme.colorScheme.onSecondaryContainer)
                Text("点击前往「数据更新」，从镜像拉取从者、礼装与关卡数据。", fontSize = 12.5.sp, color = MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.85f))
            }
            Spacer(Modifier.width(8.dp))
            FilledTonalButton(onClick = onOpenSync, contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)) {
                Text(if (isSyncing) "查看" else "去更新", maxLines = 1)
            }
        }
    }
}

// ============================================================================
// Card 1: 关卡 / 羁绊
// ============================================================================

@Composable
private fun QuestAndReleaseSection(
    state: MainUiState,
    onOpenQuestPicker: () -> Unit,
    onRetryQuest: () -> Unit,
    onSelectReleaseReference: (ReleaseReference) -> Unit,
    onSetForceGrandBoard: (Boolean) -> Unit
) {
    val resolved = state.resolvedQuest
    val summaryOnly = state.questSummaryOnly
    val questInput = state.option.quest
    val closingDateText = remember(resolved) {
        if (BondReleaseRules.hasClosingDate(resolved) && resolved != null) formatJpDate(resolved.closedAt) else null
    }

    ChaldeaSectionHeader("关卡 / 羁绊")
    ChaldeaTileGroup {
        Row(
            modifier = Modifier.fillMaxWidth().clickable(onClick = onOpenQuestPicker).padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(Modifier.weight(1f)) {
                val isCustom = (resolved != null && resolved.isCustom) || questInput is QuestInput.CustomBond
                Text(if (isCustom) "自定义羁绊" else "关卡 ID", fontSize = 15.sp, color = MaterialTheme.colorScheme.onSurface)

                val subtitle1 = when {
                    resolved != null && isCustom -> if (resolved.isUseGrandBoard) "已启用冠位盘" else null
                    resolved != null -> buildQuestDisplayName(resolved.chapterNameCn, resolved.nameCn, resolved.id)
                    summaryOnly != null -> state.dataset?.questMetadata?.get(summaryOnly.questId).let {
                        buildQuestDisplayName(it?.chapterNameCn.orEmpty(), it?.nameCn.orEmpty(), summaryOnly.questId)
                    }
                    questInput is QuestInput.ResolvedQuest -> state.dataset?.questMetadata?.get(questInput.questId).let {
                        buildQuestDisplayName(it?.chapterNameCn.orEmpty(), it?.nameCn.orEmpty(), questInput.questId)
                    }
                    questInput is QuestInput.CustomBond -> if (questInput.isUseGrandBoard) "已启用冠位盘" else null
                    else -> "点击选择关卡或自定义基础羁绊"
                }
                if (!subtitle1.isNullOrBlank()) {
                    Spacer(Modifier.height(2.dp))
                    Text(subtitle1, fontSize = 13.sp, lineHeight = 18.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
                }

                val subtitle2 = when {
                    resolved != null -> "基础羁绊: ${resolved.bond}"
                    summaryOnly != null -> "基础羁绊: ${summaryOnly.bond} (仅摘要)"
                    questInput is QuestInput.ResolvedQuest -> if (state.questLookupLoading) "正在拉取关卡阶段…" else "尚未加载完整阶段"
                    questInput is QuestInput.CustomBond -> "基础羁绊: ${questInput.baseBond}"
                    else -> null
                }
                if (!subtitle2.isNullOrBlank()) {
                    Spacer(Modifier.height(1.dp))
                    Text(subtitle2, fontSize = 13.sp, lineHeight = 18.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            Spacer(Modifier.width(10.dp))
            if (state.questLookupLoading) {
                CircularProgressIndicator(Modifier.padding(end = 8.dp).size(16.dp), strokeWidth = 2.dp)
            }
            val trailingId = when {
                resolved != null && resolved.isCustom -> "自定义"
                resolved != null && resolved.phases.size > 1 -> "${resolved.id}/${resolved.phase}"
                resolved != null -> "${resolved.id}"
                summaryOnly != null -> "${summaryOnly.questId}/${summaryOnly.phase}"
                questInput is QuestInput.ResolvedQuest -> "${questInput.questId}"
                questInput is QuestInput.CustomBond -> "自定义"
                else -> "选择"
            }
            Text(trailingId, fontSize = 16.sp, fontWeight = FontWeight.Medium, color = MaterialTheme.colorScheme.primary)
        }

        if (resolved == null && summaryOnly != null) {
            val suffix = if (!state.questLookupError.isNullOrBlank()) "\n原因：${state.questLookupError}" else ""
            QuestWarningStrip("仅加载到摘要基础羁绊，完整阶段未拉取，暂不可求解。$suffix", !state.questLookupLoading, onRetryQuest)
        } else if (!state.questLookupError.isNullOrBlank()) {
            QuestWarningStrip("关卡拉取失败：${state.questLookupError}", !state.questLookupLoading, onRetryQuest)
        }

        if (resolved?.isUseGrandBoard != true) {
            ChaldeaSwitchRow("启用冠位盘", state.option.forceGrandBoard, onSetForceGrandBoard, subtitle = "开启后冠位从者可佩戴第 2 张羁绊礼装")
        }

        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("时间(从者/礼装/灵衣)", fontSize = 15.sp, color = MaterialTheme.colorScheme.onSurface)
                if (state.option.releaseReference == ReleaseReference.QUEST_CLOSED_AT && closingDateText == null) {
                    Text("当前关卡无关闭日期，将自动回退 JP", fontSize = 12.sp, color = MaterialTheme.colorScheme.error)
                }
            }
            Spacer(Modifier.width(8.dp))
            val releaseOptions = remember(closingDateText) {
                listOf(
                    ReleaseReference.CN to "CN",
                    ReleaseReference.JP to "JP",
                    ReleaseReference.NA to "NA",
                    ReleaseReference.TW to "TW",
                    ReleaseReference.QUEST_CLOSED_AT to (closingDateText ?: "日期")
                )
            }
            val currentLabel = releaseOptions.firstOrNull { it.first == state.option.releaseReference }?.second ?: "CN"
            ChaldeaInlineDropdown(currentLabel, releaseOptions, onSelectReleaseReference)
        }
    }
}

@Composable
private fun QuestWarningStrip(message: String, enabled: Boolean, onRetry: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp).padding(bottom = 8.dp)
            .clip(RoundedCornerShape(8.dp)).background(MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.75f))
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(Icons.Filled.Warning, null, tint = MaterialTheme.colorScheme.onErrorContainer, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(8.dp))
        Text(message, fontSize = 12.sp, lineHeight = 16.sp, color = MaterialTheme.colorScheme.onErrorContainer, modifier = Modifier.weight(1f))
        TextButton(onClick = onRetry, enabled = enabled, contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)) {
            Icon(Icons.Filled.Refresh, null, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(2.dp))
            Text("重试", maxLines = 1)
        }
    }
}

// ============================================================================
// Card 2: 队伍
// ============================================================================

@Composable
private fun FormationSection(
    state: MainUiState,
    reachBondLimitCount: Int,
    supportAllowedCount: Int,
    onOpenSupportAllowedCes: () -> Unit,
    onToggleBondNotFullOnly: () -> Unit,
    onSlotClick: (Int) -> Unit,
    onRestoreSupportSlot: (Int) -> Unit,
    onClearServants: () -> Unit,
    onClearCes: () -> Unit
) {
    val maxServants = state.option.maxServants.coerceIn(1, kSlotCount)
    val questHasGrandBoard = state.effectiveQuestIsUseGrandBoard

    ChaldeaSectionHeader(
        title = "队伍",
        trailing = {
            Row(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                SupportAllowedCePill(
                    selectedCount = supportAllowedCount,
                    onClick = onOpenSupportAllowedCes
                )
                BondNotFullTogglePill(
                    enabled = state.option.bondNotFullOnly,
                    hasAccount = state.account != null,
                    reachBondLimitCount = reachBondLimitCount,
                    onToggle = onToggleBondNotFullOnly
                )
            }
        }
    )
    ChaldeaTileGroup {
        Column(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 10.dp)) {
            Row(Modifier.fillMaxWidth().padding(bottom = 5.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("前排", fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center, modifier = Modifier.weight(1f))
                Text("后排", fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center, modifier = Modifier.weight(1f))
            }

            SixSlotRow(verticalAlignment = Alignment.Top) { position ->
                val slot = state.formation.slots.getOrElse(position) { FormationSlotInput() }
                val enabled = position < maxServants
                val svt = (slot.dispServantId ?: slot.servantId)?.let { state.dataset?.servants?.get(it) }
                    ?: slot.servantId?.let { state.dataset?.servants?.get(it) }
                val ce1 = slot.equip1?.id?.let { state.dataset?.craftEssences?.get(it) }
                val ce2 = slot.equip2?.id?.let { state.dataset?.craftEssences?.get(it) }
                val ce3 = slot.equip3?.id?.let { state.dataset?.craftEssences?.get(it) }
                val showEquip3 = slot.grandSvt && (questHasGrandBoard || slot.equip3 != null)

                Column(
                    modifier = Modifier.weight(1f).alpha(if (enabled) 1f else 0.35f)
                        .clip(RoundedCornerShape(4.dp)).clickable(enabled = enabled) { onSlotClick(position) },
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    ServantBorderedCard(
                        servant = svt,
                        hosts = state.hostConfig,
                        modifier = Modifier.fillMaxWidth(),
                        badgeText = if (!slot.isSupport && svt != null && slot.limitCount >= 10) "衣" else null,
                        isGrand = slot.grandSvt,
                        isSupport = slot.isSupport
                    )
                    Spacer(Modifier.height(3.dp))
                    Text(
                        text = when {
                            !enabled -> "禁用"
                            svt != null -> shortServantName(svt.nameCn.ifBlank { svt.name })
                            slot.isSupport -> "助战"
                            else -> "从者"
                        },
                        fontSize = 12.sp,
                        lineHeight = 15.sp,
                        fontWeight = if (slot.isSupport && enabled) FontWeight.SemiBold else FontWeight.Normal,
                        color = when {
                            slot.isSupport && enabled -> MaterialTheme.colorScheme.primary
                            svt == null && enabled -> MaterialTheme.colorScheme.onSurfaceVariant
                            else -> MaterialTheme.colorScheme.onSurface
                        },
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(Modifier.height(5.dp))
                    CraftEssenceStripIcon(ce1, state.hostConfig, Modifier.fillMaxWidth(), slot.equip1?.limitBreak == true)
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = formatCeStripLabel(ce1, slot.equip1?.limitBreak == true, slot.isSupport, state.account),
                        fontSize = 11.sp,
                        lineHeight = 14.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth()
                    )
                    if (showEquip3) {
                        if (ce2 != null) {
                            Spacer(Modifier.height(2.dp))
                            CraftEssenceStripIcon(ce2, state.hostConfig, Modifier.fillMaxWidth(), slot.equip2?.limitBreak == true)
                        }
                        Spacer(Modifier.height(2.dp))
                        CraftEssenceStripIcon(ce3, state.hostConfig, Modifier.fillMaxWidth(), slot.equip3?.limitBreak == true)
                    }
                }
            }

            val hasSupportSlot = (0 until maxServants).any { pos ->
                state.formation.slots.getOrNull(pos)?.isSupport == true
            }
            if (!hasSupportSlot) {
                val suggestedSupportPos = listOf(2, 5, 4, 3, 1, 0)
                    .filter { it < maxServants }
                    .firstOrNull { pos -> state.formation.slots.getOrNull(pos)?.servantId == null }
                    ?: (2.coerceAtMost(maxServants - 1))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 8.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.72f))
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        Icons.Filled.Warning,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onErrorContainer,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = "未设助战位：求解会按 $maxServants 名自有从者填充",
                        fontSize = 11.5.sp,
                        lineHeight = 15.sp,
                        color = MaterialTheme.colorScheme.onErrorContainer,
                        modifier = Modifier.weight(1f)
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = "设 #${suggestedSupportPos + 1} 为助战",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .clickable { onRestoreSupportSlot(suggestedSupportPos) }
                            .padding(horizontal = 6.dp, vertical = 3.dp)
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("清空", fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.width(6.dp))
                TextButton(onClick = onClearServants, contentPadding = PaddingValues(horizontal = 10.dp, vertical = 2.dp), modifier = Modifier.height(30.dp)) {
                    Text("从者", fontSize = 13.sp, fontWeight = FontWeight.Medium)
                }
                TextButton(onClick = onClearCes, contentPadding = PaddingValues(horizontal = 10.dp, vertical = 2.dp), modifier = Modifier.height(30.dp)) {
                    Text("礼装", fontSize = 13.sp, fontWeight = FontWeight.Medium)
                }
            }
        }
    }
}

// ============================================================================
// Card 3: 自定义 / 羁绊 15 / 羁绊上限
// ============================================================================

@Composable
private fun CustomBonusAndPreviewSection(
    state: MainUiState,
    effectiveMaxCost: Int,
    onEditAddValue: (position: Int, currentValue: Int) -> Unit,
    onEditAddRate: (position: Int, currentPermille: Int) -> Unit,
    onUpdateSlotBonus: (Int, SlotCustomBonus) -> Unit,
    onOpenParams: (Int) -> Unit
) {
    val maxServants = state.option.maxServants.coerceIn(1, kSlotCount)
    val summary = state.manualSummary
    val overCost = effectiveMaxCost > 0 && summary.totalCost > effectiveMaxCost
    val hasAnyOwned = (0 until maxServants).any { pos ->
        val s = state.formation.slots.getOrElse(pos) { FormationSlotInput() }
        !s.isSupport && s.servantId != null
    }

    ChaldeaSectionHeader("自定义 / 羁绊 15 / 羁绊上限")
    ChaldeaTileGroup {
        Column(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            if (hasAnyOwned) {
                OwnedSlotRow(state, maxServants) { pos, bonus ->
                    Box(
                        Modifier.weight(1f).clip(RoundedCornerShape(6.dp))
                            .clickable { onEditAddValue(pos, bonus.addValue) }.padding(vertical = 4.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text("+${bonus.addValue}", fontSize = 14.sp, fontWeight = FontWeight.Medium, color = MaterialTheme.colorScheme.primary, maxLines = 1)
                    }
                }
                OwnedSlotRow(state, maxServants) { pos, bonus ->
                    Box(
                        Modifier.weight(1f).clip(RoundedCornerShape(6.dp))
                            .clickable { onEditAddRate(pos, bonus.addRate) }.padding(vertical = 4.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text("+${formatRatePercent(bonus.addRate)}", fontSize = 14.sp, fontWeight = FontWeight.Medium, color = MaterialTheme.colorScheme.primary, maxLines = 1)
                    }
                }
                OwnedSlotRow(state, maxServants) { pos, bonus ->
                    Box(Modifier.weight(1f).height(38.dp), contentAlignment = Alignment.Center) {
                        Checkbox(bonus.isBond15, { onUpdateSlotBonus(pos, bonus.copy(isBond15 = it)) })
                    }
                }
                OwnedSlotRow(state, maxServants) { pos, bonus ->
                    Box(Modifier.weight(1f).height(38.dp), contentAlignment = Alignment.Center) {
                        Checkbox(bonus.isBondReachLimit, { onUpdateSlotBonus(pos, bonus.copy(isBondReachLimit = it)) })
                    }
                }
            }

            SixSlotRow(modifier = Modifier.padding(top = if (hasAnyOwned) 4.dp else 0.dp)) { pos ->
                val slot = state.formation.slots.getOrElse(pos) { FormationSlotInput() }
                val bonus = state.option.svtBonus.getOrElse(pos) { SlotCustomBonus() }
                val res = summary.slots.getOrNull(pos)
                when {
                    pos >= maxServants -> Spacer(Modifier.weight(1f))
                    slot.isSupport -> Box(Modifier.weight(1f).padding(vertical = 4.dp), contentAlignment = Alignment.Center) {
                        Text("-", fontSize = 13.5.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    slot.servantId == null -> Spacer(Modifier.weight(1f))
                    else -> {
                        val atLimit = res?.isBondReachLimit == true || bonus.isBondReachLimit
                        Column(
                            Modifier.weight(1f).clip(RoundedCornerShape(6.dp)).clickable { onOpenParams(pos) }.padding(vertical = 3.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            when {
                                atLimit -> Text("Lv.MAX", fontSize = 11.5.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                                res != null -> {
                                    val delta = res.totalBond - res.baseBond
                                    Text(if (delta >= 0) "+$delta" else "$delta", fontSize = 11.5.sp, lineHeight = 14.sp, color = MaterialTheme.colorScheme.onSurface, maxLines = 1)
                                    Text(res.totalBond.toString(), fontSize = 13.5.sp, lineHeight = 16.sp, fontWeight = FontWeight.Medium, color = MaterialTheme.colorScheme.onSurface, maxLines = 1)
                                }
                                else -> Text("-", fontSize = 13.5.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                }
            }

            val firstActive = (0 until maxServants).firstOrNull { pos ->
                val s = state.formation.slots.getOrElse(pos) { FormationSlotInput() }
                !s.isSupport && s.servantId != null
            } ?: 0
            Row(
                modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(6.dp))
                    .clickable { onOpenParams(firstActive) }.padding(top = 6.dp, bottom = 2.dp),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("总计 ", fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(summary.totalBond.toString(), fontSize = 14.sp, fontWeight = FontWeight.Medium, color = MaterialTheme.colorScheme.primary)
                Spacer(Modifier.width(14.dp))
                Text("COST ", fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(summary.totalCost.toString(), fontSize = 14.sp, fontWeight = FontWeight.Medium, color = if (overCost) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary)
            }
        }
    }
}

@Composable
private fun OwnedSlotRow(
    state: MainUiState,
    maxServants: Int,
    cell: @Composable RowScope.(Int, SlotCustomBonus) -> Unit
) {
    SixSlotRow { pos ->
        val slot = state.formation.slots.getOrElse(pos) { FormationSlotInput() }
        if (pos < maxServants && !slot.isSupport && slot.servantId != null) {
            cell(pos, state.option.svtBonus.getOrElse(pos) { SlotCustomBonus() })
        } else {
            Spacer(Modifier.weight(1f))
        }
    }
}

// ============================================================================
// Card 4: 羁绊加成 设置
// ============================================================================

@Composable
private fun BondBonusSettingsSection(
    state: MainUiState,
    onSetEnableEvent: (Boolean) -> Unit,
    onSetCampaignEnabled: (eventId: Int, campaignIdx: Int, enabled: Boolean) -> Unit,
    onSetTeapotTimes: (Int) -> Unit,
    onSetFrontlineBonus: (Boolean) -> Unit
) {
    var expanded by rememberSaveable { mutableStateOf(false) }
    val eventPanel = state.eventPanel
    val isCustom = state.resolvedQuest?.isCustom == true
    val enabledCount = (if (state.option.enableEvent) 1 else 0) + eventPanel.campaigns.count { it.enabled }
    val totalCount = 1 + eventPanel.campaigns.size

    ChaldeaSectionHeader("羁绊加成 设置")
    ChaldeaTileGroup {
        Row(
            modifier = Modifier.fillMaxWidth().clickable { expanded = !expanded }.padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(Modifier.weight(1f)) {
                Text("活动", fontSize = 15.sp, color = MaterialTheme.colorScheme.onSurface)
                Spacer(Modifier.height(2.dp))
                Text(if (isCustom) "自定义羁绊模式不启用" else "$enabledCount/$totalCount enabled", fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Icon(if (expanded) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore, if (expanded) "收起" else "展开", tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }

        AnimatedVisibility(visible = expanded) {
            Column(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f)).padding(horizontal = 16.dp, vertical = 6.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth().clickable { onSetEnableEvent(!state.option.enableEvent) }.padding(vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(Modifier.weight(1f)) {
                        Text("活动技能", fontSize = 14.5.sp, color = MaterialTheme.colorScheme.onSurface)
                        val skillSub = if (eventPanel.eventSkillIds.isNotEmpty()) {
                            "${eventPanel.logicEventNameCn?.ifBlank { null } ?: "活动 #${eventPanel.logicEventId}"} · ${eventPanel.eventSkillIds.size} 个活动羁绊被动"
                        } else "控制从者活动被动羁绊加成"
                        Text(skillSub, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Spacer(Modifier.width(8.dp))
                    Switch(state.option.enableEvent, onSetEnableEvent)
                }
                eventPanel.campaigns.forEach { campaign ->
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                    CampaignToggleRow(campaign) { onSetCampaignEnabled(campaign.eventId, campaign.campaignIdx, it) }
                }
            }
        }

        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            TeapotItemIcon(hosts = state.hostConfig, size = 28.dp)
            Spacer(Modifier.width(14.dp))
            Text("占星茶壶", fontSize = 15.sp, color = MaterialTheme.colorScheme.onSurface, modifier = Modifier.weight(1f))
            val teapotOptions = remember { listOf(1 to "--", 2 to "×2", 3 to "×3") }
            val teapotLabel = when (state.option.teapotTimes.coerceIn(1, 3)) {
                2 -> "×2"
                3 -> "×3"
                else -> "--"
            }
            ChaldeaInlineDropdown(teapotLabel, teapotOptions, onSetTeapotTimes)
        }

        ChaldeaSwitchRow("羁绊加成: 前排", state.option.frontlineBonus, onSetFrontlineBonus, subtitle = "自身+20%; [助战] 己方全体(包括替补) +4%")
    }
}

@Composable
private fun CampaignToggleRow(item: EventCampaignToggleItem, onCheckedChange: (Boolean) -> Unit) {
    val bonusLabel = when (item.calcType) {
        CampaignCalcType.ADDITION -> "羁绊 +${formatRatePercent(item.value)}"
        CampaignCalcType.MULTIPLICATION -> "羁绊 ×${formatRatePercent(item.value)} (+${formatRatePercent((item.value.toLong() - 1000L).coerceAtLeast(0L).toInt())})"
        CampaignCalcType.FIXED_VALUE -> "羁绊 +${item.value}"
        CampaignCalcType.NONE -> "无加成"
    }
    Row(Modifier.fillMaxWidth().clickable { onCheckedChange(!item.enabled) }.padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(item.eventNameCn.ifBlank { "活动 #${item.eventId}" }, fontSize = 14.sp, color = MaterialTheme.colorScheme.onSurface, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(bonusLabel, fontSize = 12.sp, color = MaterialTheme.colorScheme.primary)
            if (item.startedAt > 0L && item.endedAt > 0L) {
                Text("${formatJpDateTime(item.startedAt)} ~ ${formatJpDateTime(item.endedAt)}", fontSize = 11.5.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        Spacer(Modifier.width(8.dp))
        Switch(item.enabled, onCheckedChange)
    }
}

// ============================================================================
// Mint-Teal Banner + Card 5 (通用) + Card 6 (筛选) + Card 7 & 8 (排除)
// ============================================================================

@Composable
private fun SolverLimitsBanner() {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.secondaryContainer,
        tonalElevation = 0.dp,
        shadowElevation = 0.dp,
        modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp).padding(top = 12.dp, bottom = 2.dp)
    ) {
        Row(Modifier.fillMaxWidth().padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Filled.AutoAwesome, null, tint = MaterialTheme.colorScheme.onSecondaryContainer, modifier = Modifier.size(22.dp))
            Spacer(Modifier.width(14.dp))
            Column {
                Text("求解", fontSize = 15.sp, fontWeight = FontWeight.Medium, color = MaterialTheme.colorScheme.onSecondaryContainer)
                Spacer(Modifier.height(1.dp))
                Text("Limits and filters", fontSize = 13.sp, color = MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.85f))
            }
        }
    }
}

@Composable
private fun GeneralLimitsSection(
    state: MainUiState,
    effectiveMaxCost: Int,
    defaultMaxCost: Int,
    maxMasterLevel: Int,
    onEditMaxCost: () -> Unit,
    onRequestMaxServantsChange: (Int) -> Unit,
    onSetMaxGrandServants: (Int?) -> Unit
) {
    val grandRules = remember(state.resolvedQuest) { BondGrandRules.forQuest(state.resolvedQuest) }

    ChaldeaSectionHeader("通用")
    ChaldeaTileGroup {
        Row(Modifier.fillMaxWidth().clickable(onClick = onEditMaxCost).padding(horizontal = 16.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("COST", fontSize = 15.sp, color = MaterialTheme.colorScheme.onSurface)
                Spacer(Modifier.height(2.dp))
                val costSubtitle = when {
                    defaultMaxCost > 0 && maxMasterLevel > 0 -> "日服 COST $defaultMaxCost (Lv.$maxMasterLevel)"
                    defaultMaxCost > 0 -> "日服 COST $defaultMaxCost"
                    else -> "点击设置最大 COST"
                }
                Text(costSubtitle, fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Spacer(Modifier.width(10.dp))
            Text(if (defaultMaxCost > 0) "$effectiveMaxCost / $defaultMaxCost" else "$effectiveMaxCost", fontSize = 16.sp, fontWeight = FontWeight.Medium, color = MaterialTheme.colorScheme.primary)
        }

        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("最多从者数", fontSize = 15.sp, color = MaterialTheme.colorScheme.onSurface, modifier = Modifier.weight(1f))
            val countOptions = remember { (1..kSlotCount).map { it to it.toString() } }
            ChaldeaInlineDropdown(state.option.maxServants.coerceIn(1, kSlotCount).toString(), countOptions, onRequestMaxServantsChange)
        }

        if (grandRules != null) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("最多冠位从者数", fontSize = 15.sp, color = MaterialTheme.colorScheme.onSurface, modifier = Modifier.weight(1f))
                val grandOptions = remember(grandRules.maxOwned) {
                    listOf<Pair<Int?, String>>(null to "不限") + (0..grandRules.maxOwned).map { it to it.toString() }
                }
                ChaldeaInlineDropdown(state.option.maxGrandServants?.toString() ?: "不限", grandOptions, onSetMaxGrandServants)
            }
        }
    }
}

@Composable
private fun AccountFiltersSection(
    state: MainUiState,
    reachBondLimitCount: Int,
    bond15Count: Int,
    actions: MainActions,
    onEditMaxBond: () -> Unit
) {
    val headerTitle = state.account?.let { acc ->
        "筛选 - 从者 (当前账号: [${formatShortRegionName(acc.region)}] ${acc.friendCode.ifBlank { "已导入" }})"
    } ?: "筛选 - 从者 (未导入账号)"

    ChaldeaSectionHeader(
        title = headerTitle,
        trailing = if (state.account == null) {
            {
                Text(
                    "去导入",
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.clip(RoundedCornerShape(6.dp)).clickable { actions.openRoute(AppRoute.IMPORT_TOPLOGIN) }.padding(horizontal = 6.dp, vertical = 2.dp)
                )
            }
        } else null
    )

    ChaldeaTileGroup {
        ChaldeaSwitchRow("搜索固定从者灵基", state.option.searchFixedAscensions, actions::setSearchFixedAscensions)
        ChaldeaSwitchRow(
            title = "关注",
            checked = state.option.favoriteSvtOnly,
            onCheckedChange = actions::setFavoriteSvtOnly,
            subtitle = if (state.account == null && state.option.favoriteSvtOnly) "从者 · 需先导入账号" else "从者",
            subtitleIsWarning = state.account == null && state.option.favoriteSvtOnly
        )
        Row(Modifier.fillMaxWidth().clickable(onClick = onEditMaxBond).padding(horizontal = 16.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("羁绊", fontSize = 15.sp, color = MaterialTheme.colorScheme.onSurface, modifier = Modifier.weight(1f))
            Text(if (state.option.maxBond <= 0) "不限" else "<${state.option.maxBond}", fontSize = 16.sp, fontWeight = FontWeight.Medium, color = MaterialTheme.colorScheme.primary)
        }
        val bondNotFullSubtitle = when {
            state.account == null -> "排除已达当前羁绊上限的从者（需先导入抓包账号）"
            reachBondLimitCount > 0 -> "排除已达当前羁绊上限的从者（含未喂梦火 10–14 绊及 15 绊；当前账号 $reachBondLimitCount 骑满绊，其中 15 绊 $bond15Count 骑）"
            else -> "排除已达当前羁绊上限的从者（当前账号暂无满绊从者）"
        }
        ChaldeaSwitchRow(
            title = "排除已满羁绊从者",
            checked = state.option.bondNotFullOnly,
            onCheckedChange = actions::setBondNotFullOnly,
            subtitle = bondNotFullSubtitle,
            subtitleIsWarning = state.account == null && state.option.bondNotFullOnly
        )
        HorizontalDivider(Modifier.padding(horizontal = 16.dp), color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.65f))
        ChaldeaSwitchRow(
            title = "关注",
            checked = state.option.favoriteSvtEquipOnly,
            onCheckedChange = actions::setFavoriteSvtEquipOnly,
            subtitle = if (state.account == null && state.option.favoriteSvtEquipOnly) "概念礼装 (已持有) · 需先导入账号" else "概念礼装 (已持有)",
            subtitleIsWarning = state.account == null && state.option.favoriteSvtEquipOnly
        )
    }
}

@Composable
private fun SupportAllowedCePill(
    selectedCount: Int,
    onClick: () -> Unit
) {
    val active = selectedCount > 0
    val label = if (active) "助战限($selectedCount)" else "助战礼装"
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(999.dp),
        color = if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surface,
        contentColor = if (active) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.primary,
        border = if (active) null else BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        tonalElevation = 0.dp,
        shadowElevation = 0.dp
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            if (active) {
                Icon(Icons.Filled.Check, contentDescription = null, modifier = Modifier.size(13.dp))
            }
            Text(
                text = label,
                fontSize = 12.sp,
                lineHeight = 14.sp,
                fontWeight = if (active) FontWeight.SemiBold else FontWeight.Medium,
                maxLines = 1
            )
        }
    }
}

@Composable
private fun BondNotFullTogglePill(
    enabled: Boolean,
    hasAccount: Boolean,
    reachBondLimitCount: Int,
    onToggle: () -> Unit
) {
    val label = buildString {
        append(if (enabled) "已排满绊" else "排除满绊")
        if (hasAccount) append("($reachBondLimitCount)")
    }
    Surface(
        onClick = onToggle,
        shape = RoundedCornerShape(999.dp),
        color = if (enabled) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surface,
        contentColor = if (enabled) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.primary,
        border = if (enabled) null else BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        tonalElevation = 0.dp,
        shadowElevation = 0.dp
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            if (enabled) {
                Icon(Icons.Filled.Check, contentDescription = null, modifier = Modifier.size(13.dp))
            }
            Text(
                text = label,
                fontSize = 12.sp,
                lineHeight = 14.sp,
                fontWeight = if (enabled) FontWeight.SemiBold else FontWeight.Medium,
                maxLines = 1
            )
        }
    }
}

@Composable
private fun MaxBondExcludedBanner(
    hasAccount: Boolean,
    reachBondLimitCount: Int,
    bond15Count: Int,
    onInspect: () -> Unit,
    onOpenImport: () -> Unit
) {
    val containerColor = if (!hasAccount) {
        MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.65f)
    } else {
        MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.65f)
    }
    val textColor = if (!hasAccount) {
        MaterialTheme.colorScheme.onErrorContainer
    } else {
        MaterialTheme.colorScheme.onSecondaryContainer
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 12.dp, end = 12.dp, bottom = 10.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(containerColor)
            .clickable(enabled = !hasAccount || reachBondLimitCount > 0) {
                if (!hasAccount) onOpenImport() else onInspect()
            }
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = when {
                !hasAccount -> "已开启排除满绊，请先导入账号以识别满绊从者"
                reachBondLimitCount > 0 -> "已自动排除 $reachBondLimitCount 骑满绊从者（含 15 绊 $bond15Count 骑，自由位不选入）"
                else -> "已开启排除满绊（当前账号暂无满绊从者）"
            },
            fontSize = 12.sp,
            lineHeight = 16.sp,
            color = textColor,
            modifier = Modifier.weight(1f)
        )
        if (!hasAccount) {
            Spacer(Modifier.width(8.dp))
            Text("去导入", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.error)
        } else if (reachBondLimitCount > 0) {
            Spacer(Modifier.width(8.dp))
            Text("查看", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.primary)
        }
    }
}

@Composable
private fun MaxBondServantsDialog(
    maxBondServants: List<OwnedServantState>,
    bond15Count: Int,
    dataset: CompactBondDataset?,
    hosts: HostConfig,
    onDisable: () -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text("已自动排除的满绊从者 (${maxBondServants.size})", fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
                Text(
                    "含 15 绊 $bond15Count 骑，其余为达到当前梦火上限（如 10/10–14/14）",
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 380.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                maxBondServants.forEach { owned ->
                    val svt = dataset?.servants?.get(owned.svtId)
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        ServantBorderedCard(
                            servant = svt,
                            hosts = hosts,
                            isGrand = owned.grandSvt,
                            modifier = Modifier.width(34.dp)
                        )
                        Spacer(Modifier.width(10.dp))
                        Column(Modifier.weight(1f)) {
                            Text(
                                text = svt?.let { it.nameCn.ifBlank { it.name } } ?: "从者 #${owned.svtId}",
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Medium,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            if (svt != null) {
                                Text(
                                    text = "#${svt.collectionNo} · ★${svt.rarity} · C${svt.cost}",
                                    fontSize = 11.5.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1
                                )
                            }
                        }
                        Spacer(Modifier.width(8.dp))
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.7f)
                        ) {
                            Text(
                                text = "绊${owned.friendshipRank}/${owned.maxFriendshipRank} 满",
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onErrorContainer,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                            )
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("确定") } },
        dismissButton = { TextButton(onClick = onDisable) { Text("关闭排除满绊") } }
    )
}

@Composable
private fun ExcludedGridCard(
    title: String,
    ids: Set<Int>,
    onAddClick: () -> Unit,
    headerAction: (@Composable () -> Unit)? = null,
    subHeader: (@Composable () -> Unit)? = null,
    itemContent: @Composable (id: Int, modifier: Modifier) -> Unit
) {
    val sortedIds = remember(ids) { ids.sorted() }
    ChaldeaTileGroup {
        Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp, top = 6.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(title, fontSize = 15.sp, color = MaterialTheme.colorScheme.onSurface, modifier = Modifier.weight(1f))
            if (headerAction != null) {
                headerAction()
                Spacer(Modifier.width(4.dp))
            }
            IconButton(onClick = onAddClick) {
                Icon(Icons.Outlined.AddCircleOutline, "添加$title", tint = MaterialTheme.colorScheme.onSurface, modifier = Modifier.size(26.dp))
            }
        }
        subHeader?.invoke()
        if (sortedIds.isNotEmpty()) {
            Column(Modifier.fillMaxWidth().padding(start = 12.dp, end = 12.dp, bottom = 12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                sortedIds.chunked(kSlotCount).forEach { rowIds ->
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        rowIds.forEach { id -> itemContent(id, Modifier.weight(1f)) }
                        repeat(kSlotCount - rowIds.size) { Spacer(Modifier.weight(1f)) }
                    }
                }
            }
        }
    }
}

// ============================================================================
// Bottom Sticky Bar
// ============================================================================

@Composable
private fun BottomSolveBar(state: MainUiState, onStartSolve: () -> Unit, onCancelSolve: () -> Unit) {
    val canSolve = state.dataset != null && state.resolvedQuest != null
    Box(
        modifier = Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.background)
            .navigationBarsPadding().padding(horizontal = 14.dp, vertical = 10.dp)
    ) {
        if (state.isSolving) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = MaterialTheme.colorScheme.primary,
                    tonalElevation = 0.dp,
                    shadowElevation = 0.dp,
                    modifier = Modifier.weight(1f).height(48.dp)
                ) {
                    Row(Modifier.fillMaxSize().padding(horizontal = 16.dp), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
                        CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp, color = MaterialTheme.colorScheme.onPrimary)
                        Spacer(Modifier.width(10.dp))
                        Text("正在求解… ${formatSolverPhase(state.solverPhase)}", fontSize = 14.5.sp, fontWeight = FontWeight.Medium, color = MaterialTheme.colorScheme.onPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
                Button(
                    onClick = onCancelSolve,
                    shape = RoundedCornerShape(999.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error, contentColor = MaterialTheme.colorScheme.onError),
                    modifier = Modifier.height(48.dp)
                ) { Text("取消", fontSize = 14.5.sp, fontWeight = FontWeight.Medium) }
            }
        } else {
            Button(
                onClick = onStartSolve,
                enabled = canSolve,
                shape = RoundedCornerShape(999.dp),
                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary, contentColor = MaterialTheme.colorScheme.onPrimary),
                modifier = Modifier.fillMaxWidth().height(48.dp)
            ) {
                Icon(Icons.Filled.AutoAwesome, null, modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(8.dp))
                Text("求解最大羁绊", fontSize = 15.5.sp, fontWeight = FontWeight.Medium)
            }
        }
    }
}

// ============================================================================
// Chaldea TileGroup Primitives & Dialogs
// ============================================================================

@Composable
private fun ChaldeaSectionHeader(title: String, trailing: (@Composable () -> Unit)? = null) {
    Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(title, fontSize = 13.5.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
        if (trailing != null) { Spacer(Modifier.width(8.dp)); trailing() }
    }
}

@Composable
private fun ChaldeaTileGroup(content: @Composable ColumnScope.() -> Unit) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 0.dp,
        shadowElevation = 0.dp,
        modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp)
    ) { Column(Modifier.fillMaxWidth(), content = content) }
}

@Composable
private fun SixSlotRow(
    modifier: Modifier = Modifier,
    verticalAlignment: Alignment.Vertical = Alignment.CenterVertically,
    cell: @Composable RowScope.(Int) -> Unit
) {
    Row(modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(3.dp), verticalAlignment = verticalAlignment) {
        for (pos in 0 until kSlotCount) cell(pos)
    }
}

@Composable
private fun ChaldeaSwitchRow(
    title: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    subtitle: String? = null,
    subtitleIsWarning: Boolean = false
) {
    Row(Modifier.fillMaxWidth().clickable { onCheckedChange(!checked) }.padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, fontSize = 15.sp, color = MaterialTheme.colorScheme.onSurface)
            if (!subtitle.isNullOrBlank()) {
                Spacer(Modifier.height(2.dp))
                Text(subtitle, fontSize = 13.sp, lineHeight = 18.sp, color = if (subtitleIsWarning) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        Spacer(Modifier.width(12.dp))
        Switch(checked, onCheckedChange)
    }
}

@Composable
private fun <T> ChaldeaInlineDropdown(selectedLabel: String, options: List<Pair<T, String>>, onSelect: (T) -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    Box {
        Column(
            modifier = Modifier.width(IntrinsicSize.Min).clip(RoundedCornerShape(6.dp)).clickable { expanded = true }.padding(horizontal = 4.dp, vertical = 4.dp),
            horizontalAlignment = Alignment.End
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(selectedLabel, fontSize = 16.sp, color = MaterialTheme.colorScheme.onSurface, maxLines = 1)
                Spacer(Modifier.width(4.dp))
                Icon(Icons.Filled.ArrowDropDown, null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(20.dp))
            }
            HorizontalDivider(thickness = 0.8.dp, color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.8f))
        }
        DropdownMenu(expanded, { expanded = false }) {
            options.forEach { (value, label) ->
                DropdownMenuItem(text = { Text(label) }, onClick = { expanded = false; onSelect(value) })
            }
        }
    }
}

@Composable
private fun ChaldeaNumberInputDialog(
    title: String,
    label: String,
    initialText: String,
    allowDecimal: Boolean,
    suffix: String? = null,
    helperText: String? = null,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit
) {
    var text by remember(initialText) { mutableStateOf(initialText) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title, fontSize = 17.sp, fontWeight = FontWeight.SemiBold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = text,
                    onValueChange = { raw -> text = if (allowDecimal) sanitizePercentInput(raw) else raw.filter { it.isDigit() }.take(6) },
                    label = { Text(label) },
                    suffix = suffix?.let { s -> { Text(s) } },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = if (allowDecimal) KeyboardType.Decimal else KeyboardType.Number),
                    modifier = Modifier.fillMaxWidth()
                )
                if (!helperText.isNullOrBlank()) Text(helperText, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        },
        confirmButton = { TextButton(onClick = { onConfirm(text) }) { Text("确定") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("取消") } }
    )
}

@Composable
private fun ChaldeaMaxCostDialog(
    currentMaxCost: Int?,
    defaultMaxCost: Int,
    maxMasterLevel: Int,
    accountMasterLevel: Int,
    accountMasterCost: Int?,
    onDismiss: () -> Unit,
    onConfirm: (Int?) -> Unit
) {
    var text by remember(currentMaxCost) { mutableStateOf(currentMaxCost?.toString().orEmpty()) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("最大 COST", fontSize = 17.sp, fontWeight = FontWeight.SemiBold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = text,
                    onValueChange = { raw -> text = raw.filter { it.isDigit() }.take(3) },
                    label = { Text(if (defaultMaxCost > 0) "留空默认 $defaultMaxCost (Lv.$maxMasterLevel)" else "最大 COST") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.fillMaxWidth()
                )
                if (accountMasterCost != null && accountMasterLevel > 0) {
                    FilledTonalButton(onClick = { onConfirm(accountMasterCost) }, modifier = Modifier.fillMaxWidth()) {
                        Text("填入账号御主 COST $accountMasterCost (Lv.$accountMasterLevel)")
                    }
                }
                if (currentMaxCost != null) {
                    TextButton(onClick = { onConfirm(null) }, modifier = Modifier.align(Alignment.End)) { Text("恢复默认") }
                }
            }
        },
        confirmButton = { TextButton(onClick = { onConfirm(text.toIntOrNull()?.takeIf { it > 0 }) }) { Text("确定") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("取消") } }
    )
}

@Composable
private fun ManualParamsDialog(state: MainUiState, initialSlot: Int, onDismiss: () -> Unit) {
    var selectedSlot by remember(initialSlot) { mutableIntStateOf(initialSlot.coerceIn(0, kSlotCount - 1)) }
    val slotInput = state.formation.slots.getOrElse(selectedSlot) { FormationSlotInput() }
    val svt = slotInput.servantId?.let { state.dataset?.servants?.get(it) }
    val slotResult = state.manualSummary.slots.getOrNull(selectedSlot)
    val maxRatio = state.dataset?.maxFriendShipUpRatio ?: 5000

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Params · 手动计算明细") },
        text = {
            Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    for (pos in 0 until kSlotCount) {
                        val active = pos == selectedSlot
                        Surface(
                            onClick = { selectedSlot = pos },
                            shape = RoundedCornerShape(6.dp),
                            color = if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant,
                            modifier = Modifier.weight(1f)
                        ) {
                            Text(
                                "#${pos + 1}",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                textAlign = TextAlign.Center,
                                color = if (active) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(vertical = 6.dp)
                            )
                        }
                    }
                }
                val slotDesc = when {
                    selectedSlot >= state.option.maxServants.coerceIn(1, kSlotCount) -> "#${selectedSlot + 1}（超出最多从者数）"
                    slotInput.isSupport -> "#${selectedSlot + 1} · 助战位（不计入羁绊获取）"
                    svt == null -> "#${selectedSlot + 1} · 空槽位"
                    slotResult?.isBondReachLimit == true -> "#${selectedSlot + 1} · ${svt.nameCn.ifBlank { svt.name }}（已达羁绊上限）"
                    else -> "#${selectedSlot + 1} · ${svt.nameCn.ifBlank { svt.name }}"
                }
                Text(slotDesc, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                if (slotResult == null) {
                    Text("暂无计算结果（请先同步基础数据并选择关卡）。", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                } else {
                    ParamRow("基础羁绊 (baseBond)", formatNumber(slotResult.baseBond))
                    ParamRow("礼装加成倍率 (equipAddRate)", formatPermille(slotResult.equipAddRate, true))
                    ParamRow("礼装固定值 (equipAddValue)", "+${slotResult.equipAddValue}")
                    ParamRow("活动加成倍率 (eventAddRate)", formatPermille(slotResult.eventAddRate, true))
                    ParamRow("活动固定值 (eventAddValue)", "+${slotResult.eventAddValue}")
                    ParamRow("自定义/梦火倍率 (customAddRate)", formatPermille(slotResult.customAddRate, true))
                    ParamRow("自定义固定值 (customAddValue)", "+${slotResult.customAddValue}")
                    ParamRow("前排加成倍率 (frontlineAddRate)", formatPermille(slotResult.frontlineAddRate, true))
                    HorizontalDivider(Modifier.padding(vertical = 2.dp))
                    val uncapped = slotResult.equipAddRate + slotResult.eventAddRate + slotResult.customAddRate
                    val totalRateText = if (uncapped > maxRatio) {
                        "${formatPermille(slotResult.totalAddRate, true)} (封顶自 ${formatPermille(uncapped, true)})"
                    } else formatPermille(slotResult.totalAddRate, true)
                    ParamRow("总加成倍率 (totalAddRate)", totalRateText)
                    ParamRow("总固定值 (totalAddValue)", "+${slotResult.totalAddValue}")
                    ParamRow("茶壶倍数 (teapotTimes)", "×${slotResult.teapotTimes}")
                    ParamRow(
                        label = "实得羁绊 (totalBond)",
                        value = when {
                            slotResult.isSupport -> "- (助战)"
                            slotResult.isBondReachLimit -> "- (上限)"
                            else -> formatNumber(slotResult.totalBond)
                        },
                        highlight = true
                    )
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("确定") } }
    )
}

@Composable
private fun ParamRow(label: String, value: String, highlight: Boolean = false) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
        Text(label, style = MaterialTheme.typography.bodySmall, color = if (highlight) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant, fontWeight = if (highlight) FontWeight.SemiBold else FontWeight.Normal, modifier = Modifier.weight(1f))
        Spacer(Modifier.width(8.dp))
        Text(value, style = if (highlight) MaterialTheme.typography.titleSmall else MaterialTheme.typography.bodySmall, fontWeight = if (highlight) FontWeight.Bold else FontWeight.Medium, color = if (highlight) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface)
    }
}

@Composable
private fun ValidationErrorDialog(error: ValidationError, state: MainUiState, onDismiss: () -> Unit) {
    val dataset = state.dataset
    val title = when (error) {
        is ValidationError.CeIdentityConflict -> "编队校验失败 · 礼装身份冲突"
        is ValidationError.GrandLimitExceeded -> "编队校验失败 · 冠位数量超限"
        is ValidationError.StoryCostumeNotAllowed -> "编队校验失败 · 灵衣/灵基不可用"
        is ValidationError.ServantRestrictionViolation -> "编队校验失败 · 违反关卡出战限制"
        is ValidationError.ReleaseTableUnavailable -> "编队校验失败 · 实装表不可用"
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(Icons.Filled.ErrorOutline, null, tint = MaterialTheme.colorScheme.error) },
        title = { Text(title) },
        text = {
            Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                when (error) {
                    is ValidationError.CeIdentityConflict -> {
                        Text("同一唯一礼装或同家族受限礼装在同一礼装池中重复佩戴（共 ${error.conflicts.size} 处冲突），请调整固定礼装后重试：", style = MaterialTheme.typography.bodyMedium)
                        error.conflicts.forEach { slot ->
                            val ce = dataset?.craftEssences?.get(slot.ceId)
                            val ceName = ce?.nameCn?.ifBlank { ce.name } ?: "礼装 #${slot.ceId}"
                            val equipName = when (slot.equipSlot) { 1 -> "常规礼装 (equip1)"; 2 -> "羁绊礼装 (equip2)"; 3 -> "冠位礼装 (equip3)"; else -> "equip${slot.equipSlot}" }
                            Text("• #${slot.position + 1} 号位 / $equipName：$ceName (ID: ${slot.ceId})", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                    is ValidationError.GrandLimitExceeded -> {
                        Text("当前固定编队中手动指定的自有冠位从者数（${error.fixedOwnedGrands}）已超过最多冠位从者数（${error.limit}）。", style = MaterialTheme.typography.bodyMedium)
                        Text("请取消部分槽位的冠位标记，或提高「最多冠位从者数」设置后再开始求解。", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    is ValidationError.StoryCostumeNotAllowed -> {
                        val svt = dataset?.servants?.get(error.servantId)
                        val svtName = svt?.nameCn?.ifBlank { svt.name } ?: "从者 #${error.servantId}"
                        val limitLabel = if (error.limitCount in 0..4) "灵基阶段 ${error.limitCount}" else {
                            svt?.costumes?.values?.firstOrNull { it.id == error.limitCount || it.battleCharaId == error.limitCount }?.nameCn?.ifBlank { null } ?: "形态 #${error.limitCount}"
                        }
                        Text("#${error.position + 1} 号位：$svtName · $limitLabel", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                        Text("该形态属于不可使用的剧情限定灵衣或非法灵基。请点击该槽位更换为其他可用灵基或灵衣后再求解。", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    is ValidationError.ServantRestrictionViolation -> {
                        val svt = dataset?.servants?.get(error.servantId)
                        val svtName = svt?.nameCn?.ifBlank { svt.name } ?: "从者 #${error.servantId}"
                        val questLabel = state.resolvedQuest?.let { q -> if (q.chapterNameCn.isNotBlank()) "${q.chapterNameCn} · ${q.nameCn}" else q.nameCn }.orEmpty()
                        Text("#${error.position + 1} 号位的 $svtName 不满足当前关卡的出战限制：", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                        if (questLabel.isNotBlank()) Text("关卡：$questLabel", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        error.restrictions.ifEmpty { state.resolvedQuest?.restrictions?.filter { it.type == "individuality" }.orEmpty() }.forEach {
                            Text("• ${formatRestriction(it, dataset)}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                    is ValidationError.ReleaseTableUnavailable -> {
                        Text("当前基础数据缺少「${formatRegionLabel(error.region)}」实装表（entityRelease），无法按该区服过滤自由候选从者或礼装。", style = MaterialTheme.typography.bodyMedium)
                        Text("请前往「数据更新」同步最新完整基础数据，或将「时间」临时切换为「JP」。", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("确定") } }
    )
}

// ============================================================================
// Formatting & Domain Helpers
// ============================================================================

private fun buildQuestDisplayName(chapterNameCn: String, nameCn: String, questId: Int): String = when {
    chapterNameCn.isNotBlank() && nameCn.isNotBlank() && chapterNameCn != nameCn && !nameCn.contains(chapterNameCn) -> "$chapterNameCn · $nameCn"
    nameCn.isNotBlank() -> nameCn
    chapterNameCn.isNotBlank() -> chapterNameCn
    else -> "关卡 #$questId"
}

private fun shortServantName(name: String): String = name.indexOf('〔').let { if (it >= 2) name.substring(0, it) else name }

private fun formatCeStripLabel(ce: CraftEssenceData?, limitBreak: Boolean, isSupport: Boolean, account: UserAccountProfile?): String {
    if (ce == null) return "Lv.-"
    val owned: OwnedCeState? = if (!isSupport && account != null) {
        val remapped = BondReleaseRules.collectionNo(ce.id, ce.collectionNo, account.region)
        account.ownedCes[remapped] ?: account.ownedCes[ce.collectionNo] ?: account.ownedCes[ce.id]
    } else null
    return when {
        owned != null && owned.lv > 0 -> "Lv.${owned.lv}" + if (limitBreak) " ★" else ""
        limitBreak -> "满破 ★"
        else -> "Lv.1"
    }
}

private fun hasTrailingOccupiedSlots(formation: FormationSetup, option: BondSolverOption, newLimit: Int): Boolean {
    for (pos in newLimit.coerceIn(1, kSlotCount) until kSlotCount) {
        val s = formation.slots.getOrNull(pos)
        if (s != null && (s.servantId != null || s.dispServantId != null || s.isSupport || s.grandSvt || s.equip1 != null || s.equip2 != null || s.equip3 != null)) return true
        val b = option.svtBonus.getOrNull(pos)
        if (b != null && (b.addValue != 0 || b.addRate != 0 || b.isBond15 || b.isBondReachLimit)) return true
    }
    return false
}

private fun formatNumber(value: Int): String = String.format(Locale.US, "%,d", value)
private fun formatRatePercent(permille: Int): String = formatPermille(permille, showPlus = false)

private fun formatPermille(permille: Int, showPlus: Boolean = false): String {
    val sign = when { permille < 0 -> "-"; showPlus && permille > 0 -> "+"; else -> "" }
    val absVal = abs(permille)
    return if (absVal % 10 == 0) "$sign${absVal / 10}%" else "$sign${absVal / 10}.${absVal % 10}%"
}

private fun formatPermilleForInput(permille: Int): String = when {
    permille <= 0 -> ""
    permille % 10 == 0 -> (permille / 10).toString()
    else -> "${permille / 10}.${permille % 10}"
}

private fun sanitizePercentInput(raw: String): String {
    val sb = StringBuilder()
    var hasDot = false
    var fracDigits = 0
    for (ch in raw) {
        when {
            ch.isDigit() -> if (hasDot) { if (fracDigits < 1) { sb.append(ch); fracDigits++ } } else if (sb.length < 4) sb.append(ch)
            ch == '.' && !hasDot -> { if (sb.isEmpty()) sb.append('0'); sb.append('.'); hasDot = true }
        }
    }
    return sb.toString()
}

private fun parsePercentInputToPermille(text: String): Int =
    if (text.isBlank()) 0 else ((text.toDoubleOrNull() ?: 0.0) * 10.0).roundToInt().coerceAtLeast(0)

private fun formatJpDate(epochSeconds: Long): String =
    Instant.ofEpochSecond(epochSeconds).atOffset(ZoneOffset.ofHours(9)).format(jpDateFormatter)

private fun formatJpDateTime(epochSeconds: Long): String =
    Instant.ofEpochSecond(epochSeconds).atOffset(ZoneOffset.ofHours(9)).format(jpDateTimeFormatter)

private fun formatSolverPhase(phase: SolverPhase?): String = when (phase) {
    SolverPhase.PREPARING -> "准备候选中"
    SolverPhase.SEARCHING -> "搜索最优编队"
    SolverPhase.PROVEN_COLLECTING_CANDIDATES -> "收集同分候选"
    SolverPhase.COMPLETED -> "已完成"
    SolverPhase.BUDGET_EXHAUSTED -> "达到搜索预算"
    SolverPhase.FAILED -> "求解失败"
    null -> "启动中"
}

private fun formatShortRegionName(region: Region): String = when (region) {
    Region.CN -> "国服"; Region.JP -> "日服"; Region.TW -> "繁中"; Region.NA -> "美服"; Region.KR -> "韩服"
}

private fun formatRegionLabel(region: Region): String = when (region) {
    Region.CN -> "国服 (CN)"; Region.JP -> "日服 (JP)"; Region.TW -> "繁中服 (TW)"; Region.NA -> "美服 (NA)"; Region.KR -> "韩服 (KR)"
}

private fun formatRestriction(restriction: QuestRestrictionData, dataset: CompactBondDataset?): String {
    val typeLabel = when (restriction.type) {
        "individuality" -> "特性限制"; "class" -> "职阶限制"; "rarity" -> "稀有度限制"; "cost" -> "COST 限制"; "activeGrandBoard" -> "冠位盘限制"
        else -> restriction.type.ifBlank { "关卡限制" }
    }
    val rangeLabel = when (restriction.rangeType) {
        RestrictionRangeType.EQUAL -> "须包含"; RestrictionRangeType.NOT_EQUAL -> "禁止包含"; RestrictionRangeType.ABOVE -> "不低于"; RestrictionRangeType.BELOW -> "不高于"; RestrictionRangeType.OTHER -> ""
    }
    val values = when {
        restriction.targetVals.isEmpty() -> "无"
        restriction.type == "individuality" -> restriction.targetVals.joinToString("、") { id ->
            dataset?.traitNames?.get(id)?.ifBlank { null } ?: dataset?.eventTraitNames?.get(id)?.ifBlank { null } ?: "#$id"
        }
        else -> restriction.targetVals.joinToString("、")
    }
    return if (rangeLabel.isNotEmpty()) "$typeLabel（$rangeLabel）：$values" else "$typeLabel：$values"
}
