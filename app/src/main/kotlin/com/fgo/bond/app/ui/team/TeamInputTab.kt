@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)

package com.fgo.bond.app.ui.team

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.fgo.bond.app.state.AppRoute
import com.fgo.bond.app.state.MainActions
import com.fgo.bond.app.state.MainUiState
import com.fgo.bond.app.ui.components.CraftEssenceFaceIcon
import com.fgo.bond.app.ui.components.ServantFaceIcon
import com.fgo.bond.app.ui.pickers.CraftEssencePickerSheet
import com.fgo.bond.app.ui.pickers.QuestPickerDialog
import com.fgo.bond.app.ui.pickers.ServantPickerSheet
import com.fgo.bond.app.ui.pickers.SlotEditorSheet
import com.fgo.bond.core.model.BondSolverOption
import com.fgo.bond.core.model.CampaignCalcType
import com.fgo.bond.core.model.CompactBondDataset
import com.fgo.bond.core.model.EventCampaignToggleItem
import com.fgo.bond.core.model.FormationSetup
import com.fgo.bond.core.model.FormationSlotInput
import com.fgo.bond.core.model.QuestInput
import com.fgo.bond.core.model.QuestRestrictionData
import com.fgo.bond.core.model.Region
import com.fgo.bond.core.model.ReleaseReference
import com.fgo.bond.core.model.RestrictionRangeType
import com.fgo.bond.core.model.SlotBondResult
import com.fgo.bond.core.model.SlotCustomBonus
import com.fgo.bond.core.model.SolverPhase
import com.fgo.bond.core.model.ValidationError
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

@Composable
fun TeamInputTab(
    state: MainUiState,
    actions: MainActions,
    modifier: Modifier = Modifier
) {
    var showQuestPicker by remember { mutableStateOf(false) }
    var editingSlotPosition by remember { mutableStateOf<Int?>(null) }
    var showClearConfirm by remember { mutableStateOf(false) }
    var paramsDialogInitialSlot by remember { mutableStateOf<Int?>(null) }
    var pendingMaxServantsReduction by remember { mutableStateOf<Int?>(null) }
    var showExcludeSvtPicker by remember { mutableStateOf(false) }
    var showExcludeCePicker by remember { mutableStateOf(false) }

    val defaultMaxCost = remember(state.dataset) {
        state.dataset?.userLevel?.values?.maxOrNull() ?: 0
    }
    val maxMasterLevel = remember(state.dataset) {
        state.dataset?.userLevel?.keys?.maxOrNull() ?: 0
    }
    val effectiveMaxCost = state.option.maxCost ?: defaultMaxCost

    Column(modifier = modifier.fillMaxSize()) {
        LazyColumn(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            if (state.dataset == null) {
                item(key = "missing_data_banner") {
                    MissingDatasetBanner(
                        isSyncing = state.isSyncing,
                        onOpenSync = { actions.openRoute(AppRoute.DATA_SYNC) }
                    )
                }
            }

            item(key = "quest_and_release_card") {
                QuestAndReleaseCard(
                    state = state,
                    onOpenQuestPicker = { showQuestPicker = true },
                    onRetryQuest = actions::retryCurrentQuest,
                    onSelectReleaseReference = actions::updateReleaseReference,
                    onSetForceGrandBoard = actions::setForceGrandBoard
                )
            }

            item(key = "formation_card") {
                FormationCardSection(
                    state = state,
                    effectiveMaxCost = effectiveMaxCost,
                    onSlotClick = { pos -> editingSlotPosition = pos },
                    onClearClick = { showClearConfirm = true }
                )
            }

            item(key = "custom_bonus_preview_card") {
                CustomBonusAndPreviewCard(
                    state = state,
                    onUpdateSlotBonus = actions::updateSlotBonus,
                    onOpenParams = { initialSlot -> paramsDialogInitialSlot = initialSlot }
                )
            }

            item(key = "bond_bonus_settings_card") {
                BondBonusSettingsCard(
                    state = state,
                    onSetEnableEvent = actions::setEnableEvent,
                    onSetCampaignEnabled = actions::setCampaignEnabled,
                    onSetTeapotTimes = actions::setTeapotTimes,
                    onSetFrontlineBonus = actions::setFrontlineBonus
                )
            }

            item(key = "solver_limits_filters_section") {
                SolverLimitsAndFiltersSection(
                    state = state,
                    defaultMaxCost = defaultMaxCost,
                    maxMasterLevel = maxMasterLevel,
                    actions = actions,
                    onRequestMaxServantsChange = { newCount ->
                        val currentMax = state.option.maxServants.coerceIn(1, kSlotCount)
                        if (newCount < currentMax && hasTrailingOccupiedSlots(state.formation, state.option, newCount)) {
                            pendingMaxServantsReduction = newCount
                        } else {
                            actions.setMaxServants(newCount)
                        }
                    },
                    onOpenExcludeSvts = { showExcludeSvtPicker = true },
                    onOpenExcludeCes = { showExcludeCePicker = true }
                )
            }

            item(key = "bottom_padding") {
                Spacer(modifier = Modifier.height(6.dp))
            }
        }

        BottomSolveBar(
            state = state,
            effectiveMaxCost = effectiveMaxCost,
            onStartSolve = actions::startSolve,
            onCancelSolve = actions::cancelSolve
        )
    }

    // Quest Picker Dialog
    if (showQuestPicker) {
        QuestPickerDialog(
            dataset = state.dataset,
            currentQuestInput = state.option.quest,
            currentResolved = state.resolvedQuest,
            lookupMetadata = { questId -> actions.lookupQuestMetadata(questId) },
            onSelectQuestPhase = { questId, phase ->
                showQuestPicker = false
                actions.selectResolvedQuest(questId, phase)
            },
            onSelectCustomBond = { baseBond, isUseGrandBoard ->
                showQuestPicker = false
                actions.selectCustomBond(baseBond, isUseGrandBoard)
            },
            onDismiss = { showQuestPicker = false }
        )
    }

    // Slot Editor Sheet
    editingSlotPosition?.let { pos ->
        val currentSlot = state.formation.slots.getOrElse(pos) { FormationSlotInput() }
        SlotEditorSheet(
            position = pos,
            slot = currentSlot,
            dataset = state.dataset,
            account = state.account,
            hostConfig = state.hostConfig,
            questIsUseGrandBoard = state.effectiveQuestIsUseGrandBoard,
            onEnableGrandBoard = { actions.setForceGrandBoard(true) },
            onSave = { updated ->
                editingSlotPosition = null
                actions.updateSlot(pos, updated)
            },
            onClear = {
                editingSlotPosition = null
                actions.updateSlot(pos, FormationSlotInput())
            },
            onDismiss = { editingSlotPosition = null }
        )
    }

    // Clear Formation Confirmation Dialog
    if (showClearConfirm) {
        AlertDialog(
            onDismissRequest = { showClearConfirm = false },
            title = { Text("清空编队") },
            text = { Text("确定要清空全部 6 个槽位的从者、礼装与自定义加成吗？（不会重置筛选与求解限制）") },
            confirmButton = {
                TextButton(
                    onClick = {
                        showClearConfirm = false
                        actions.clearFormation()
                    }
                ) {
                    Text("确定清空", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { showClearConfirm = false }) {
                    Text("取消")
                }
            }
        )
    }

    // Trailing Slots Confirmation Dialog for reducing maxServants
    pendingMaxServantsReduction?.let { targetCount ->
        AlertDialog(
            onDismissRequest = { pendingMaxServantsReduction = null },
            title = { Text("清空 ${targetCount + 1}–6 号槽位") },
            text = {
                Text(
                    "第 ${targetCount + 1}–6 号槽位当前包含已配置的从者、助战、礼装或自定义羁绊加成。" +
                        "将最大从者数调整为 $targetCount 后，超出槽位将被禁用并在求解时清空，是否继续？"
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        pendingMaxServantsReduction = null
                        actions.setMaxServants(targetCount)
                    }
                ) {
                    Text("确认调整")
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingMaxServantsReduction = null }) {
                    Text("取消")
                }
            }
        )
    }

    // Manual Calculation Params Breakdown Dialog
    paramsDialogInitialSlot?.let { initialSlot ->
        ManualParamsDialog(
            state = state,
            initialSlot = initialSlot,
            onDismiss = { paramsDialogInitialSlot = null }
        )
    }

    // Excluded Servants Multi-select Picker
    if (showExcludeSvtPicker) {
        ServantPickerSheet(
            dataset = state.dataset,
            account = state.account,
            hostConfig = state.hostConfig,
            title = "排除从者",
            multiSelect = true,
            initialSelectedIds = state.option.excludedSvts,
            onMultiConfirm = { selected ->
                showExcludeSvtPicker = false
                actions.setExcludedSvts(selected)
            },
            onDismiss = { showExcludeSvtPicker = false }
        )
    }

    // Excluded Craft Essences Multi-select Picker
    if (showExcludeCePicker) {
        CraftEssencePickerSheet(
            dataset = state.dataset,
            account = state.account,
            hostConfig = state.hostConfig,
            title = "排除礼装",
            multiSelect = true,
            initialSelectedIds = state.option.excludedCes,
            defaultBondFilterOnly = true,
            onMultiConfirm = { selected ->
                showExcludeCePicker = false
                actions.setExcludedCes(selected)
            },
            onDismiss = { showExcludeCePicker = false }
        )
    }

    // Validation Error Detail Dialog
    state.validationError?.let { error ->
        ValidationErrorDialog(
            error = error,
            state = state,
            onDismiss = actions::dismissValidationError
        )
    }
}

// ============================================================================
// 1. Missing Dataset Banner
// ============================================================================

@Composable
private fun MissingDatasetBanner(
    isSyncing: Boolean,
    onOpenSync: () -> Unit
) {
    Card(
        onClick = onOpenSync,
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.primaryContainer
        ),
        shape = RoundedCornerShape(12.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = Icons.Filled.CloudDownload,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onPrimaryContainer,
                modifier = Modifier.size(28.dp)
            )
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = if (isSyncing) "正在同步基础游戏数据…" else "尚未同步基础游戏数据",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onPrimaryContainer
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = "点击前往「数据更新」，从国内镜像拉取从者、礼装与关卡数据后即可编队与求解。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.85f)
                )
            }
            Spacer(modifier = Modifier.width(8.dp))
            FilledTonalButton(
                onClick = onOpenSync,
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
            ) {
                Text(if (isSyncing) "查看进度" else "去更新", maxLines = 1)
            }
        }
    }
}

// ============================================================================
// 2. Card 1: Quest & Release Reference
// ============================================================================

@Composable
private fun QuestAndReleaseCard(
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
        if (BondReleaseRules.hasClosingDate(resolved) && resolved != null) {
            formatJpDate(resolved.closedAt)
        } else {
            null
        }
    }
    var releaseDropdownExpanded by remember { mutableStateOf(false) }

    SectionCard(title = "关卡 / 羁绊") {
        // Quest Row
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(onClick = onOpenQuestPicker)
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                when {
                    resolved != null && (resolved.isCustom || questInput is QuestInput.CustomBond) -> {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = "自定义羁绊",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            SmallBadge(
                                text = if (resolved.isUseGrandBoard) "冠位盘：开" else "冠位盘：关",
                                containerColor = if (resolved.isUseGrandBoard) {
                                    MaterialTheme.colorScheme.tertiary.copy(alpha = 0.2f)
                                } else {
                                    MaterialTheme.colorScheme.surfaceVariant
                                },
                                contentColor = if (resolved.isUseGrandBoard) {
                                    MaterialTheme.colorScheme.onSurface
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                }
                            )
                        }
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = "基础羁绊：${formatNumber(resolved.bond)}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.primary,
                            fontWeight = FontWeight.Medium
                        )
                    }

                    resolved != null -> {
                        if (resolved.chapterNameCn.isNotBlank()) {
                            Text(
                                text = resolved.chapterNameCn,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = resolved.nameCn.ifBlank { "关卡 #${resolved.id}" },
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f, fill = false)
                            )
                            if (resolved.isUseGrandBoard) {
                                Spacer(modifier = Modifier.width(6.dp))
                                SmallBadge(
                                    text = "冠位盘",
                                    containerColor = MaterialTheme.colorScheme.tertiary.copy(alpha = 0.22f),
                                    contentColor = MaterialTheme.colorScheme.onSurface
                                )
                            }
                        }
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = "ID ${resolved.id} / 阶段 ${resolved.phase}  ·  基础羁绊：${formatNumber(resolved.bond)}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }

                    summaryOnly != null -> {
                        val meta = state.dataset?.questMetadata?.get(summaryOnly.questId)
                        meta?.chapterNameCn?.takeIf { it.isNotBlank() }?.let { chapter ->
                            Text(
                                text = chapter,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Text(
                            text = meta?.nameCn?.ifBlank { null } ?: "关卡 #${summaryOnly.questId}",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = "ID ${summaryOnly.questId} / 阶段 ${summaryOnly.phase}  ·  摘要基础羁绊：${formatNumber(summaryOnly.bond)}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    questInput is QuestInput.ResolvedQuest -> {
                        val meta = state.dataset?.questMetadata?.get(questInput.questId)
                        meta?.chapterNameCn?.takeIf { it.isNotBlank() }?.let { chapter ->
                            Text(
                                text = chapter,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Text(
                            text = meta?.nameCn?.ifBlank { null } ?: "关卡 #${questInput.questId}",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold
                        )
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = "ID ${questInput.questId} / 阶段 ${questInput.phase}" +
                                if (state.questLookupLoading) "  ·  正在拉取…" else "  ·  尚未加载完整阶段",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    questInput is QuestInput.CustomBond -> {
                        Text(
                            text = "自定义羁绊",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = "基础羁绊：${formatNumber(questInput.baseBond)}  ·  冠位盘：${if (questInput.isUseGrandBoard) "已启用" else "未启用"}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }

                    else -> {
                        Text(
                            text = "未选择关卡",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = "点击输入关卡 ID、选择阶段或切换自定义基础羁绊",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.width(8.dp))

            if (state.questLookupLoading) {
                CircularProgressIndicator(
                    modifier = Modifier
                        .padding(end = 6.dp)
                        .size(16.dp),
                    strokeWidth = 2.dp
                )
            }

            val pickerButtonText = when {
                resolved != null && resolved.isCustom -> "自定义"
                resolved != null && resolved.phases.size > 1 -> "${resolved.id}/${resolved.phase}"
                resolved != null -> "${resolved.id}"
                summaryOnly != null -> "${summaryOnly.questId}/${summaryOnly.phase}"
                questInput is QuestInput.ResolvedQuest -> "${questInput.questId}/${questInput.phase}"
                questInput is QuestInput.CustomBond -> "自定义"
                else -> "选择关卡"
            }

            TextButton(
                onClick = onOpenQuestPicker,
                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp)
            ) {
                Text(pickerButtonText, fontWeight = FontWeight.SemiBold)
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                    contentDescription = "选择关卡",
                    modifier = Modifier.size(18.dp)
                )
            }
        }

        // Summary-only / Lookup error banners with retry
        if (resolved == null && summaryOnly != null) {
            QuestWarningStrip(
                message = "仅加载到摘要基础羁绊，完整阶段未拉取，暂不可求解。" +
                    if (!state.questLookupError.isNullOrBlank()) "\n原因：${state.questLookupError}" else "",
                retryLabel = "重试拉取",
                enabled = !state.questLookupLoading,
                onRetry = onRetryQuest
            )
        } else if (!state.questLookupError.isNullOrBlank()) {
            QuestWarningStrip(
                message = "关卡拉取失败：${state.questLookupError}",
                retryLabel = "重试",
                enabled = !state.questLookupLoading,
                onRetry = onRetryQuest
            )
        }

        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))

        // Grand Board switch row (enables 2nd bond CE equip3 on Grand Servants)
        val nativeGrandBoard = resolved?.isUseGrandBoard == true
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "启用冠位盘（冠位从者可带 2 张加成礼装）",
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium
                )
                Text(
                    text = if (nativeGrandBoard) {
                        "当前关卡默认开启冠位盘，已启用第 2 张加成礼装（equip3 · 0 COST）"
                    } else if (state.option.forceGrandBoard) {
                        "已手动开启冠位盘，冠位从者的第 2 张加成礼装（equip3）将计入收益与求解"
                    } else {
                        "开启后可为冠位从者佩戴第 2 张羁绊礼装（equip3 · 不计 COST）"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Spacer(modifier = Modifier.width(8.dp))
            Switch(
                checked = nativeGrandBoard || state.option.forceGrandBoard,
                enabled = !nativeGrandBoard,
                onCheckedChange = onSetForceGrandBoard
            )
        }

        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))

        // Release Reference selector row
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "实装参考（从者 / 礼装 / 灵衣）",
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium
                )
                val hintText = when (state.option.releaseReference) {
                    ReleaseReference.CN -> "按国服（CN）已实装表筛选自由候选与灵衣"
                    ReleaseReference.JP -> "按日服（JP）全量数据筛选自由候选与灵衣"
                    ReleaseReference.QUEST_CLOSED_AT -> if (closingDateText != null) {
                        "按关卡关闭日期（$closingDateText）筛选自由从者；礼装与灵衣按日服解析"
                    } else {
                        "当前关卡无有效关闭时间，求解时将自动回退至日服 (JP)"
                    }
                    else -> "按 ${state.option.releaseReference.name} 实装表筛选自由候选与灵衣"
                }
                Text(
                    text = hintText,
                    style = MaterialTheme.typography.bodySmall,
                    color = if (state.option.releaseReference == ReleaseReference.QUEST_CLOSED_AT && closingDateText == null) {
                        MaterialTheme.colorScheme.error
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    }
                )
            }

            Spacer(modifier = Modifier.width(8.dp))

            Box {
                val currentLabel = when (state.option.releaseReference) {
                    ReleaseReference.CN -> "国服 (CN)"
                    ReleaseReference.JP -> "日服 (JP)"
                    ReleaseReference.QUEST_CLOSED_AT -> closingDateText ?: "关卡关闭日(→JP)"
                    else -> state.option.releaseReference.name
                }
                OutlinedButton(
                    onClick = { releaseDropdownExpanded = true },
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                ) {
                    Text(currentLabel, style = MaterialTheme.typography.labelLarge, maxLines = 1)
                    Icon(
                        imageVector = Icons.Filled.ArrowDropDown,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                }

                DropdownMenu(
                    expanded = releaseDropdownExpanded,
                    onDismissRequest = { releaseDropdownExpanded = false }
                ) {
                    DropdownMenuItem(
                        text = { Text("国服 (CN)") },
                        onClick = {
                            releaseDropdownExpanded = false
                            onSelectReleaseReference(ReleaseReference.CN)
                        }
                    )
                    DropdownMenuItem(
                        text = { Text("日服 (JP)") },
                        onClick = {
                            releaseDropdownExpanded = false
                            onSelectReleaseReference(ReleaseReference.JP)
                        }
                    )
                    DropdownMenuItem(
                        text = {
                            Column {
                                Text(
                                    text = if (closingDateText != null) {
                                        "关卡关闭日期 ($closingDateText)"
                                    } else {
                                        "关卡关闭日期 (QUEST_CLOSED_AT)"
                                    }
                                )
                                if (closingDateText == null) {
                                    Text(
                                        text = "当前关卡无有效关闭时间，将回退 JP",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        },
                        onClick = {
                            releaseDropdownExpanded = false
                            onSelectReleaseReference(ReleaseReference.QUEST_CLOSED_AT)
                        }
                    )
                }
            }
        }
    }
}

@Composable
private fun QuestWarningStrip(
    message: String,
    retryLabel: String,
    enabled: Boolean,
    onRetry: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp)
            .padding(bottom = 8.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.7f))
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = Icons.Filled.Warning,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onErrorContainer,
            modifier = Modifier.size(18.dp)
        )
        Spacer(modifier = Modifier.width(8.dp))
        Text(
            text = message,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onErrorContainer,
            modifier = Modifier.weight(1f)
        )
        Spacer(modifier = Modifier.width(6.dp))
        TextButton(
            onClick = onRetry,
            enabled = enabled,
            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)
        ) {
            Icon(
                imageVector = Icons.Filled.Refresh,
                contentDescription = null,
                modifier = Modifier.size(16.dp)
            )
            Spacer(modifier = Modifier.width(2.dp))
            Text(retryLabel, maxLines = 1)
        }
    }
}

// ============================================================================
// 3. Card 2: Formation (6-slot strip + Clear + COST badge)
// ============================================================================

@Composable
private fun FormationCardSection(
    state: MainUiState,
    effectiveMaxCost: Int,
    onSlotClick: (Int) -> Unit,
    onClearClick: () -> Unit
) {
    val maxServants = state.option.maxServants.coerceIn(1, kSlotCount)
    val currentCost = state.manualSummary.totalCost
    val overCost = effectiveMaxCost > 0 && currentCost > effectiveMaxCost
    val questHasGrandBoard = state.effectiveQuestIsUseGrandBoard

    SectionCard(
        title = "编队",
        headerTrailing = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                SmallBadge(
                    text = if (effectiveMaxCost > 0) "COST $currentCost / $effectiveMaxCost" else "COST $currentCost",
                    containerColor = if (overCost) {
                        MaterialTheme.colorScheme.errorContainer
                    } else {
                        MaterialTheme.colorScheme.secondaryContainer
                    },
                    contentColor = if (overCost) {
                        MaterialTheme.colorScheme.onErrorContainer
                    } else {
                        MaterialTheme.colorScheme.onSecondaryContainer
                    }
                )
                Spacer(modifier = Modifier.width(4.dp))
                TextButton(
                    onClick = onClearClick,
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)
                ) {
                    Icon(
                        imageVector = Icons.Filled.DeleteOutline,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(2.dp))
                    Text("清空", style = MaterialTheme.typography.labelLarge)
                }
            }
        }
    ) {
        Column(modifier = Modifier.padding(horizontal = 8.dp, vertical = 8.dp)) {
            // Frontline / Backline subtle labels
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "前排 (1–3)",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.weight(1f)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = "后排 (4–6)",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.weight(1f)
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalAlignment = Alignment.Top
            ) {
                for (position in 0 until kSlotCount) {
                    val slot = state.formation.slots.getOrElse(position) { FormationSlotInput() }
                    val enabled = position < maxServants
                    val svt = (slot.dispServantId ?: slot.servantId)
                        ?.let { state.dataset?.servants?.get(it) }
                        ?: slot.servantId?.let { state.dataset?.servants?.get(it) }
                    val ce1 = slot.equip1?.id?.let { state.dataset?.craftEssences?.get(it) }
                    val ce3 = slot.equip3?.id?.let { state.dataset?.craftEssences?.get(it) }
                    val showEquip3 = slot.grandSvt && (questHasGrandBoard || slot.equip3 != null)

                    FormationSlotColumn(
                        position = position,
                        slot = slot,
                        servantName = svt?.nameCn?.ifBlank { svt.name },
                        enabled = enabled,
                        showEquip3 = showEquip3,
                        servantIcon = {
                            val badge = when {
                                slot.isSupport && svt != null -> "助"
                                !slot.isSupport && svt != null && slot.limitCount >= 10 -> "衣"
                                else -> null
                            }
                            ServantFaceIcon(
                                servant = svt,
                                hosts = state.hostConfig,
                                size = 44.dp,
                                badgeText = badge,
                                isGrand = slot.grandSvt,
                                isSupport = slot.isSupport
                            )
                        },
                        equip1Icon = {
                            CraftEssenceFaceIcon(
                                ce = ce1,
                                hosts = state.hostConfig,
                                size = 34.dp,
                                limitBreak = slot.equip1?.limitBreak ?: true,
                                emptyLabel = "礼装"
                            )
                        },
                        equip3Icon = {
                            CraftEssenceFaceIcon(
                                ce = ce3,
                                hosts = state.hostConfig,
                                size = 34.dp,
                                limitBreak = slot.equip3?.limitBreak ?: true,
                                emptyLabel = "冠礼"
                            )
                        },
                        onClick = { onSlotClick(position) },
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }
    }
}

@Composable
private fun FormationSlotColumn(
    position: Int,
    slot: FormationSlotInput,
    servantName: String?,
    enabled: Boolean,
    showEquip3: Boolean,
    servantIcon: @Composable () -> Unit,
    equip1Icon: @Composable () -> Unit,
    equip3Icon: @Composable () -> Unit,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val bgColor = if (enabled) {
        MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)
    } else {
        MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.25f)
    }
    Column(
        modifier = modifier
            .alpha(if (enabled) 1f else 0.38f)
            .clip(RoundedCornerShape(8.dp))
            .background(bgColor)
            .border(
                width = 1.dp,
                color = if (slot.isSupport && enabled) {
                    Color(0xFF26A69A).copy(alpha = 0.55f)
                } else {
                    MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)
                },
                shape = RoundedCornerShape(8.dp)
            )
            .clickable(enabled = enabled, onClick = onClick)
            .padding(vertical = 5.dp, horizontal = 2.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                text = "${position + 1}",
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                color = if (position < 3) {
                    MaterialTheme.colorScheme.primary
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                }
            )
            if (slot.isSupport) {
                Text(
                    text = "助",
                    fontSize = 9.sp,
                    fontWeight = FontWeight.Bold,
                    color = Color(0xFF00897B)
                )
            }
            if (slot.grandSvt) {
                Text(
                    text = "冠",
                    fontSize = 9.sp,
                    fontWeight = FontWeight.Bold,
                    color = Color(0xFFD99B26)
                )
            }
        }

        servantIcon()

        Text(
            text = when {
                !enabled -> "禁用"
                servantName != null -> servantName
                slot.isSupport -> "自由助战"
                else -> "自由空位"
            },
            fontSize = 9.sp,
            lineHeight = 11.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth()
        )

        equip1Icon()

        if (showEquip3) {
            equip3Icon()
        }
    }
}

// ============================================================================
// 4. Card 3: Custom Bonus / Bond 15 / Bond Limit & Manual Calculation Preview
// ============================================================================

@Composable
private fun CustomBonusAndPreviewCard(
    state: MainUiState,
    onUpdateSlotBonus: (Int, SlotCustomBonus) -> Unit,
    onOpenParams: (Int) -> Unit
) {
    val maxServants = state.option.maxServants.coerceIn(1, kSlotCount)
    val summary = state.manualSummary

    SectionCard(title = "自定义 / 羁绊 15 / 羁绊上限") {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            // Column header (#1 .. #6)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                for (position in 0 until kSlotCount) {
                    val slot = state.formation.slots.getOrElse(position) { FormationSlotInput() }
                    val disabled = position >= maxServants
                    Text(
                        text = "#${position + 1}" + if (slot.isSupport) "助" else "",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = if (disabled) {
                            MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f)
                        } else if (slot.isSupport) {
                            Color(0xFF00897B)
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        textAlign = TextAlign.Center,
                        modifier = Modifier.weight(1f)
                    )
                }
            }

            // Row 1: Custom +Value
            CompactTableRowLabel("自定义 +数值（固定羁绊值）")
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                for (position in 0 until kSlotCount) {
                    val slot = state.formation.slots.getOrElse(position) { FormationSlotInput() }
                    val bonus = state.option.svtBonus.getOrElse(position) { SlotCustomBonus() }
                    val editable = position < maxServants && !slot.isSupport
                    CustomAddValueCell(
                        position = position,
                        value = bonus.addValue,
                        enabled = editable,
                        onValueCommit = { newVal ->
                            onUpdateSlotBonus(position, bonus.copy(addValue = newVal))
                        },
                        modifier = Modifier.weight(1f)
                    )
                }
            }

            // Row 2: Custom +% (10 -> 10% -> addRate = 100)
            CompactTableRowLabel("自定义 +%（输入 10 表示 +10%）")
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                for (position in 0 until kSlotCount) {
                    val slot = state.formation.slots.getOrElse(position) { FormationSlotInput() }
                    val bonus = state.option.svtBonus.getOrElse(position) { SlotCustomBonus() }
                    val editable = position < maxServants && !slot.isSupport
                    CustomAddPercentCell(
                        position = position,
                        permilleRate = bonus.addRate,
                        enabled = editable,
                        onRateCommit = { newPermille ->
                            onUpdateSlotBonus(position, bonus.copy(addRate = newPermille))
                        },
                        modifier = Modifier.weight(1f)
                    )
                }
            }

            // Row 3: Bond 15 (Dreamfire +25% teamwide)
            CompactTableRowLabel("羁绊 15（梦火 15 绊提供全队 +25%）")
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                for (position in 0 until kSlotCount) {
                    val slot = state.formation.slots.getOrElse(position) { FormationSlotInput() }
                    val bonus = state.option.svtBonus.getOrElse(position) { SlotCustomBonus() }
                    val editable = position < maxServants && !slot.isSupport
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(34.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        if (editable) {
                            Checkbox(
                                checked = bonus.isBond15,
                                onCheckedChange = { checked ->
                                    onUpdateSlotBonus(position, bonus.copy(isBond15 = checked))
                                },
                                modifier = Modifier.size(34.dp)
                            )
                        } else {
                            Text(
                                text = "-",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f)
                            )
                        }
                    }
                }
            }

            // Row 4: Bond Reach Limit (Lv.MAX, excluded from bond gain)
            CompactTableRowLabel("羁绊上限（已达上限，不计入羁绊获取）")
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                for (position in 0 until kSlotCount) {
                    val slot = state.formation.slots.getOrElse(position) { FormationSlotInput() }
                    val bonus = state.option.svtBonus.getOrElse(position) { SlotCustomBonus() }
                    val editable = position < maxServants && !slot.isSupport
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(34.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        if (editable) {
                            Checkbox(
                                checked = bonus.isBondReachLimit,
                                onCheckedChange = { checked ->
                                    onUpdateSlotBonus(position, bonus.copy(isBondReachLimit = checked))
                                },
                                modifier = Modifier.size(34.dp)
                            )
                        } else {
                            Text(
                                text = "-",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f)
                            )
                        }
                    }
                }
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))

            // Manual Calculation Preview Row
            CompactTableRowLabel("手动计算预览（点击单槽或右侧 Params 查看参数明细）")
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                for (position in 0 until kSlotCount) {
                    val slot = state.formation.slots.getOrElse(position) { FormationSlotInput() }
                    val bonus = state.option.svtBonus.getOrElse(position) { SlotCustomBonus() }
                    val slotResult = summary.slots.getOrNull(position)
                    val isInactive = position >= maxServants || slot.isSupport || slot.servantId == null
                    val isAtLimit = slotResult?.isBondReachLimit == true || bonus.isBondReachLimit

                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(6.dp))
                            .clickable(enabled = slotResult != null) { onOpenParams(position) }
                            .padding(vertical = 4.dp, horizontal = 2.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        if (isInactive || slotResult == null || isAtLimit) {
                            Text(
                                text = "-",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                fontWeight = FontWeight.Medium
                            )
                            if (!isInactive && isAtLimit) {
                                Text(
                                    text = "上限",
                                    fontSize = 9.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        } else {
                            val delta = slotResult.totalBond - slotResult.baseBond
                            Text(
                                text = if (delta >= 0) "+$delta" else "$delta",
                                fontSize = 10.sp,
                                lineHeight = 12.sp,
                                color = MaterialTheme.colorScheme.secondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = slotResult.totalBond.toString(),
                                fontSize = 12.sp,
                                lineHeight = 15.sp,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }

            // Total summary footer + Params button
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(8.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f))
                    .padding(horizontal = 10.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = "总羁绊：",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            text = formatNumber(summary.totalBond),
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Text(
                            text = "  |  总 COST：",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            text = summary.totalCost.toString(),
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.secondary
                        )
                    }
                }
                OutlinedButton(
                    onClick = {
                        val firstActive = (0 until maxServants).firstOrNull { pos ->
                            val s = state.formation.slots.getOrElse(pos) { FormationSlotInput() }
                            !s.isSupport && s.servantId != null
                        } ?: 0
                        onOpenParams(firstActive)
                    },
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 2.dp),
                    modifier = Modifier.height(32.dp)
                ) {
                    Icon(
                        imageVector = Icons.Filled.Info,
                        contentDescription = null,
                        modifier = Modifier.size(14.dp)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Params", style = MaterialTheme.typography.labelMedium)
                }
            }
        }
    }
}

@Composable
private fun CompactTableRowLabel(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(horizontal = 2.dp)
    )
}

@Composable
private fun CustomAddValueCell(
    position: Int,
    value: Int,
    enabled: Boolean,
    onValueCommit: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    var text by remember(position) {
        mutableStateOf(if (value <= 0) "" else value.toString())
    }
    LaunchedEffect(value) {
        val currentParsed = text.toIntOrNull() ?: 0
        if (currentParsed != value) {
            text = if (value <= 0) "" else value.toString()
        }
    }

    CompactInputBox(
        value = text,
        placeholder = "0",
        suffix = null,
        enabled = enabled,
        keyboardType = KeyboardType.Number,
        onValueChange = { raw ->
            val digits = raw.filter { it.isDigit() }.take(6)
            text = digits
            val parsed = digits.toIntOrNull() ?: 0
            if (parsed != value) {
                onValueCommit(parsed)
            }
        },
        modifier = modifier
    )
}

@Composable
private fun CustomAddPercentCell(
    position: Int,
    permilleRate: Int,
    enabled: Boolean,
    onRateCommit: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    var text by remember(position) {
        mutableStateOf(formatPermilleForInput(permilleRate))
    }
    LaunchedEffect(permilleRate) {
        if (parsePercentInputToPermille(text) != permilleRate) {
            text = formatPermilleForInput(permilleRate)
        }
    }

    CompactInputBox(
        value = text,
        placeholder = "0",
        suffix = "%",
        enabled = enabled,
        keyboardType = KeyboardType.Decimal,
        onValueChange = { raw ->
            val cleaned = sanitizePercentInput(raw)
            text = cleaned
            val parsed = parsePercentInputToPermille(cleaned)
            if (parsed != permilleRate) {
                onRateCommit(parsed)
            }
        },
        modifier = modifier
    )
}

@Composable
private fun CompactInputBox(
    value: String,
    placeholder: String,
    suffix: String?,
    enabled: Boolean,
    keyboardType: KeyboardType,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val borderColor = if (enabled) {
        MaterialTheme.colorScheme.outline.copy(alpha = 0.65f)
    } else {
        MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f)
    }
    val bgColor = if (enabled) {
        MaterialTheme.colorScheme.surface
    } else {
        MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f)
    }

    Box(
        modifier = modifier
            .height(34.dp)
            .clip(RoundedCornerShape(6.dp))
            .background(bgColor)
            .border(1.dp, borderColor, RoundedCornerShape(6.dp))
            .padding(horizontal = 4.dp),
        contentAlignment = Alignment.Center
    ) {
        if (!enabled) {
            Text(
                text = "-",
                fontSize = 12.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f)
            )
        } else {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center,
                modifier = Modifier.fillMaxWidth()
            ) {
                Box(
                    modifier = Modifier.weight(1f),
                    contentAlignment = Alignment.Center
                ) {
                    if (value.isEmpty()) {
                        Text(
                            text = placeholder,
                            fontSize = 12.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.45f),
                            textAlign = TextAlign.Center,
                            maxLines = 1
                        )
                    }
                    BasicTextField(
                        value = value,
                        onValueChange = onValueChange,
                        singleLine = true,
                        enabled = enabled,
                        keyboardOptions = KeyboardOptions(keyboardType = keyboardType),
                        textStyle = TextStyle(
                            color = MaterialTheme.colorScheme.onSurface,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium,
                            textAlign = TextAlign.Center
                        ),
                        cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                if (suffix != null) {
                    Text(
                        text = suffix,
                        fontSize = 10.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontWeight = FontWeight.Medium
                    )
                }
            }
        }
    }
}

@Composable
private fun ManualParamsDialog(
    state: MainUiState,
    initialSlot: Int,
    onDismiss: () -> Unit
) {
    var selectedSlot by remember(initialSlot) {
        mutableIntStateOf(initialSlot.coerceIn(0, kSlotCount - 1))
    }
    val slotInput = state.formation.slots.getOrElse(selectedSlot) { FormationSlotInput() }
    val svt = slotInput.servantId?.let { state.dataset?.servants?.get(it) }
    val slotResult: SlotBondResult? = state.manualSummary.slots.getOrNull(selectedSlot)
    val maxRatio = state.dataset?.maxFriendShipUpRatio ?: 5000

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Params · 手动计算明细") },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                // Slot selector strip
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    for (pos in 0 until kSlotCount) {
                        val active = pos == selectedSlot
                        Surface(
                            onClick = { selectedSlot = pos },
                            shape = RoundedCornerShape(6.dp),
                            color = if (active) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.surfaceVariant
                            },
                            modifier = Modifier.weight(1f)
                        ) {
                            Text(
                                text = "#${pos + 1}",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                textAlign = TextAlign.Center,
                                color = if (active) {
                                    MaterialTheme.colorScheme.onPrimary
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                },
                                modifier = Modifier.padding(vertical = 6.dp)
                            )
                        }
                    }
                }

                // Current slot identity header
                val slotDesc = when {
                    selectedSlot >= state.option.maxServants.coerceIn(1, kSlotCount) -> "#${selectedSlot + 1}（超出最大从者数）"
                    slotInput.isSupport -> "#${selectedSlot + 1} · 助战位（不计入羁绊获取）"
                    svt == null -> "#${selectedSlot + 1} · 空槽位"
                    slotResult?.isBondReachLimit == true -> "#${selectedSlot + 1} · ${svt.nameCn.ifBlank { svt.name }}（已达羁绊上限）"
                    else -> "#${selectedSlot + 1} · ${svt.nameCn.ifBlank { svt.name }}"
                }
                Text(
                    text = slotDesc,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold
                )

                if (slotResult == null) {
                    Text(
                        text = "暂无计算结果（请先同步基础数据并选择关卡）。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else {
                    ParamRow("基础羁绊 (baseBond)", formatNumber(slotResult.baseBond))
                    ParamRow("礼装加成倍率 (equipAddRate)", formatPermille(slotResult.equipAddRate, showPlus = true))
                    ParamRow("礼装固定值 (equipAddValue)", "+${slotResult.equipAddValue}")
                    ParamRow("活动加成倍率 (eventAddRate)", formatPermille(slotResult.eventAddRate, showPlus = true))
                    ParamRow("活动固定值 (eventAddValue)", "+${slotResult.eventAddValue}")
                    ParamRow("自定义/梦火倍率 (customAddRate)", formatPermille(slotResult.customAddRate, showPlus = true))
                    ParamRow("自定义固定值 (customAddValue)", "+${slotResult.customAddValue}")
                    ParamRow("前排加成倍率 (frontlineAddRate)", formatPermille(slotResult.frontlineAddRate, showPlus = true))

                    HorizontalDivider(modifier = Modifier.padding(vertical = 2.dp))

                    val uncapped = slotResult.equipAddRate + slotResult.eventAddRate + slotResult.customAddRate
                    val totalRateText = if (uncapped > maxRatio) {
                        "${formatPermille(slotResult.totalAddRate, showPlus = true)} (封顶自 ${formatPermille(uncapped, showPlus = true)})"
                    } else {
                        formatPermille(slotResult.totalAddRate, showPlus = true)
                    }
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
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text("确定")
            }
        }
    )
}

@Composable
private fun ParamRow(
    label: String,
    value: String,
    highlight: Boolean = false
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = if (highlight) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
            fontWeight = if (highlight) FontWeight.SemiBold else FontWeight.Normal,
            modifier = Modifier.weight(1f)
        )
        Spacer(modifier = Modifier.width(8.dp))
        Text(
            text = value,
            style = if (highlight) MaterialTheme.typography.titleSmall else MaterialTheme.typography.bodySmall,
            fontWeight = if (highlight) FontWeight.Bold else FontWeight.Medium,
            color = if (highlight) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
        )
    }
}

// ============================================================================
// 5. Card 4: Bond Bonus Settings
// ============================================================================

@Composable
private fun BondBonusSettingsCard(
    state: MainUiState,
    onSetEnableEvent: (Boolean) -> Unit,
    onSetCampaignEnabled: (eventId: Int, campaignIdx: Int, enabled: Boolean) -> Unit,
    onSetTeapotTimes: (Int) -> Unit,
    onSetFrontlineBonus: (Boolean) -> Unit
) {
    var eventAccordionExpanded by rememberSaveable { mutableStateOf(false) }
    val eventPanel = state.eventPanel
    val isCustomQuest = state.resolvedQuest?.isCustom == true
    val enabledCount = (if (state.option.enableEvent) 1 else 0) + eventPanel.campaigns.count { it.enabled }
    val totalCount = 1 + eventPanel.campaigns.size

    SectionCard(title = "羁绊加成设置") {
        // 5.1 Event & Campaign Accordion
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable { eventAccordionExpanded = !eventAccordionExpanded }
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "活动与 Campaign",
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium
                )
                Text(
                    text = if (isCustomQuest) {
                        "自定义羁绊模式不应用活动被动与 Campaign"
                    } else {
                        "已开启 $enabledCount / $totalCount" +
                            if (!eventPanel.logicEventNameCn.isNullOrBlank()) "  ·  ${eventPanel.logicEventNameCn}" else ""
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Icon(
                imageVector = if (eventAccordionExpanded) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
                contentDescription = if (eventAccordionExpanded) "收起" else "展开",
                tint = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        AnimatedVisibility(visible = eventAccordionExpanded) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f))
                    .padding(horizontal = 12.dp, vertical = 6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                // Event passive switch (only controls servant extraPassive, not Campaigns)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "从者活动被动（活动技能）",
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Medium
                        )
                        Text(
                            text = "仅控制从者活动被动加成，不影响下方 Campaign 独立开关",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        if (eventPanel.eventSkillIds.isNotEmpty()) {
                            val eventLabel = eventPanel.logicEventNameCn?.ifBlank { null }
                                ?: "活动 #${eventPanel.logicEventId}"
                            Text(
                                text = "$eventLabel · 匹配到 ${eventPanel.eventSkillIds.size} 个活动羁绊被动",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    Switch(
                        checked = state.option.enableEvent,
                        onCheckedChange = onSetEnableEvent
                    )
                }

                if (eventPanel.campaigns.isEmpty()) {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                    Text(
                        text = if (isCustomQuest) {
                            "自定义基础羁绊模式跳过全部 Campaign 发现与计分。"
                        } else {
                            "当前关卡暂无发现适用的羁绊 Campaign。"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(vertical = 4.dp)
                    )
                } else {
                    eventPanel.campaigns.forEach { campaign ->
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                        CampaignToggleRow(
                            item = campaign,
                            onCheckedChange = { enabled ->
                                onSetCampaignEnabled(campaign.eventId, campaign.campaignIdx, enabled)
                            }
                        )
                    }
                }
            }
        }

        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))

        // 5.2 Teapot Multiplier
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Column {
                Text(
                    text = "星见之茶壶",
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium
                )
                Text(
                    text = "切换茶壶仅作用于显示倍率，不会清空已有求解结果",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            val teapotOptions = listOf(1 to "-- (×1)", 2 to "×2", 3 to "×3")
            val currentTeapot = state.option.teapotTimes.coerceIn(1, 3)
            SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                teapotOptions.forEachIndexed { index, (times, label) ->
                    SegmentedButton(
                        selected = currentTeapot == times,
                        onClick = { onSetTeapotTimes(times) },
                        shape = SegmentedButtonDefaults.itemShape(index = index, count = teapotOptions.size)
                    ) {
                        Text(label, maxLines = 1)
                    }
                }
            }
        }

        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))

        // 5.3 Frontline Bonus
        SwitchSettingRow(
            title = "前排羁绊加成",
            subtitle = "前排自有从者 +20%；前排助战为全队 +4%",
            checked = state.option.frontlineBonus,
            onCheckedChange = onSetFrontlineBonus
        )
    }
}

@Composable
private fun CampaignToggleRow(
    item: EventCampaignToggleItem,
    onCheckedChange: (Boolean) -> Unit
) {
    val bonusLabel = when (item.calcType) {
        CampaignCalcType.ADDITION -> "羁绊 +${formatPermille(item.value)}"
        CampaignCalcType.MULTIPLICATION -> {
            val delta = (item.value.toLong() - 1000L).coerceAtLeast(0L).toInt()
            "羁绊 ×${formatPermille(item.value)}（+${formatPermille(delta)}）"
        }
        CampaignCalcType.FIXED_VALUE -> "羁绊 固定 +${item.value}"
        CampaignCalcType.NONE -> "羁绊 无加成"
    }
    val timeRange = if (item.startedAt > 0L && item.endedAt > 0L) {
        "${formatJpDateTime(item.startedAt)} ~ ${formatJpDateTime(item.endedAt)}"
    } else {
        null
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = item.eventNameCn.ifBlank { "活动 #${item.eventId}" },
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = bonusLabel,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.primary
            )
            if (timeRange != null) {
                Text(
                    text = timeRange,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        Spacer(modifier = Modifier.width(8.dp))
        Switch(
            checked = item.enabled,
            onCheckedChange = onCheckedChange
        )
    }
}

// ============================================================================
// 6. Card 5: Solver Limits & Filters
// ============================================================================

@Composable
private fun SolverLimitsAndFiltersSection(
    state: MainUiState,
    defaultMaxCost: Int,
    maxMasterLevel: Int,
    actions: MainActions,
    onRequestMaxServantsChange: (Int) -> Unit,
    onOpenExcludeSvts: () -> Unit,
    onOpenExcludeCes: () -> Unit
) {
    val grandRules = remember(state.resolvedQuest) { BondGrandRules.forQuest(state.resolvedQuest) }
    val accountMasterCost = remember(state.dataset, state.account) {
        val lv = state.account?.masterLevel ?: 0
        if (lv > 0) state.dataset?.userLevel?.get(lv) else null
    }

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        // Section Banner matching Chaldea's secondaryContainer card
        Card(
            colors = CardDefaults.cardColors(
                containerColor = MaterialTheme.colorScheme.secondaryContainer
            ),
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.Filled.Tune,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSecondaryContainer,
                    modifier = Modifier.size(22.dp)
                )
                Spacer(modifier = Modifier.width(10.dp))
                Column {
                    Text(
                        text = "求解限制与筛选",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSecondaryContainer
                    )
                    Text(
                        text = "配置 COST、槽位数、冠位上限、持有筛选与排除名单",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.85f)
                    )
                }
            }
        }

        // Sub-card A: General Limits
        SectionCard(title = "常规限制") {
            // Max COST
            MaxCostRow(
                maxCost = state.option.maxCost,
                defaultMaxCost = defaultMaxCost,
                maxMasterLevel = maxMasterLevel,
                accountMasterLevel = state.account?.masterLevel ?: 0,
                accountMasterCost = accountMasterCost,
                onSetMaxCost = actions::setMaxCost
            )

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))

            // Max Servants (1..6)
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "最大从者数（1–6）",
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Medium
                    )
                    Text(
                        text = "${state.option.maxServants.coerceIn(1, kSlotCount)} 骑",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.SemiBold
                    )
                }
                val currentMaxServants = state.option.maxServants.coerceIn(1, kSlotCount)
                SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                    for (count in 1..kSlotCount) {
                        SegmentedButton(
                            selected = currentMaxServants == count,
                            onClick = { onRequestMaxServantsChange(count) },
                            shape = SegmentedButtonDefaults.itemShape(index = count - 1, count = kSlotCount),
                            icon = {}
                        ) {
                            Text("$count", maxLines = 1)
                        }
                    }
                }
            }

            // Auto Grand Limit (only when BondGrandRules.forQuest(resolvedQuest) != null)
            if (grandRules != null) {
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))
                AutoGrandLimitRow(
                    maxOwned = grandRules.maxOwned,
                    currentLimit = state.option.maxGrandServants,
                    onSetLimit = actions::setMaxGrandServants
                )
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))

            // Max Candidate Teams
            MaxCandidateTeamsRow(
                value = state.option.maxCandidateTeams,
                onValueChange = actions::setMaxCandidateTeams
            )
        }

        // Sub-card B: Servant & Craft Essence Filters
        val accountTitleSuffix = state.account?.let { acc ->
            "（${acc.region.name} · ${acc.friendCode}）"
        } ?: "（未导入账号）"

        SectionCard(
            title = "从者与礼装筛选$accountTitleSuffix",
            headerTrailing = if (state.account == null) {
                {
                    TextButton(
                        onClick = { actions.openRoute(AppRoute.IMPORT_TOPLOGIN) },
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)
                    ) {
                        Text("去抓包导入", style = MaterialTheme.typography.labelMedium)
                    }
                }
            } else null
        ) {
            SwitchSettingRow(
                title = "固定灵基搜索",
                subtitle = "允许求解器为固定从者尝试不同灵基与已实装灵衣，以匹配更多特性礼装",
                checked = state.option.searchFixedAscensions,
                onCheckedChange = actions::setSearchFixedAscensions
            )

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))

            SwitchSettingRow(
                title = "仅持有从者",
                subtitle = if (state.account == null) {
                    "尚未导入账号数据，需先前往「抓包导入」导入 toplogin 后生效"
                } else {
                    "仅使用当前账号已持有的从者参与自由槽搜索（共 ${state.account.ownedServants.size} 骑）"
                },
                subtitleIsWarning = state.account == null && state.option.favoriteSvtOnly,
                checked = state.option.favoriteSvtOnly,
                onCheckedChange = actions::setFavoriteSvtOnly
            )

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))

            // Max Bond Filter
            MaxBondFilterRow(
                maxBond = state.option.maxBond,
                onSetMaxBond = actions::setMaxBond
            )

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))

            SwitchSettingRow(
                title = "仅未满绊从者",
                subtitle = if (state.account == null) {
                    "需要导入账号数据以判定各从者当前梦火羁绊上限"
                } else {
                    "排除已达到梦火上限（羁绊 ≥ 上限）的自由从者"
                },
                subtitleIsWarning = state.account == null && state.option.bondNotFullOnly,
                checked = state.option.bondNotFullOnly,
                onCheckedChange = actions::setBondNotFullOnly
            )

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))

            SwitchSettingRow(
                title = "仅持有礼装",
                subtitle = if (state.account == null) {
                    "尚未导入账号数据，需先前往「抓包导入」导入 toplogin 后生效"
                } else {
                    val ownedCeCount = state.account.ownedCes.values.count { it.owned }
                    "仅使用当前账号图鉴已持有的礼装作为自有自由候选（共 $ownedCeCount 张）"
                },
                subtitleIsWarning = state.account == null && state.option.favoriteSvtEquipOnly,
                checked = state.option.favoriteSvtEquipOnly,
                onCheckedChange = actions::setFavoriteSvtEquipOnly
            )
        }

        // Sub-card C: Excluded Servants Grid
        ExcludedCardsSection(
            title = "排除从者（${state.option.excludedSvts.size}）",
            ids = state.option.excludedSvts,
            emptyHint = "未排除任何从者，点击「编辑」可多选排除。",
            onEdit = onOpenExcludeSvts,
            onClearAll = { actions.setExcludedSvts(emptySet()) },
            itemContent = { id ->
                val svt = state.dataset?.servants?.get(id)
                RemovableCardTile(
                    onRemove = { actions.setExcludedSvts(state.option.excludedSvts - id) }
                ) {
                    ServantFaceIcon(
                        servant = svt,
                        hosts = state.hostConfig,
                        size = 46.dp,
                        badgeText = if (svt == null) "#$id" else null
                    )
                }
            }
        )

        // Sub-card D: Excluded Craft Essences Grid
        ExcludedCardsSection(
            title = "排除礼装（${state.option.excludedCes.size}）",
            ids = state.option.excludedCes,
            emptyHint = "未排除任何礼装，点击「编辑」可多选排除（默认筛选羁绊礼装）。",
            onEdit = onOpenExcludeCes,
            onClearAll = { actions.setExcludedCes(emptySet()) },
            itemContent = { id ->
                val ce = state.dataset?.craftEssences?.get(id)
                RemovableCardTile(
                    onRemove = { actions.setExcludedCes(state.option.excludedCes - id) }
                ) {
                    CraftEssenceFaceIcon(
                        ce = ce,
                        hosts = state.hostConfig,
                        size = 46.dp,
                        limitBreak = true,
                        emptyLabel = "#$id"
                    )
                }
            }
        )
    }
}

@Composable
private fun MaxCostRow(
    maxCost: Int?,
    defaultMaxCost: Int,
    maxMasterLevel: Int,
    accountMasterLevel: Int,
    accountMasterCost: Int?,
    onSetMaxCost: (Int?) -> Unit
) {
    var text by remember { mutableStateOf(maxCost?.toString().orEmpty()) }
    LaunchedEffect(maxCost) {
        val currentParsed = text.toIntOrNull()?.takeIf { it > 0 }
        if (currentParsed != maxCost) {
            text = maxCost?.toString().orEmpty()
        }
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "最大 COST",
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium
                )
                val refLabel = if (defaultMaxCost > 0) {
                    "留空默认满级御主 COST $defaultMaxCost" + if (maxMasterLevel > 0) " (Lv.$maxMasterLevel)" else ""
                } else {
                    "留空默认满级御主 COST"
                }
                Text(
                    text = refLabel,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Spacer(modifier = Modifier.width(8.dp))
            OutlinedTextField(
                value = text,
                onValueChange = { raw ->
                    val digits = raw.filter { it.isDigit() }.take(3)
                    text = digits
                    val parsed = digits.toIntOrNull()?.takeIf { it > 0 }
                    if (parsed != maxCost) {
                        onSetMaxCost(parsed)
                    }
                },
                singleLine = true,
                placeholder = {
                    Text(
                        text = if (defaultMaxCost > 0) "$defaultMaxCost" else "默认",
                        style = MaterialTheme.typography.bodySmall
                    )
                },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                textStyle = MaterialTheme.typography.bodyMedium.copy(textAlign = TextAlign.Center),
                modifier = Modifier.width(92.dp)
            )
        }

        if (accountMasterCost != null || maxCost != null) {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                if (accountMasterCost != null) {
                    FilledTonalButton(
                        onClick = { onSetMaxCost(accountMasterCost) },
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 2.dp),
                        modifier = Modifier.height(32.dp)
                    ) {
                        Text(
                            text = "填入账号御主 COST：$accountMasterCost (Lv.$accountMasterLevel)",
                            style = MaterialTheme.typography.labelMedium
                        )
                    }
                }
                if (maxCost != null) {
                    OutlinedButton(
                        onClick = { onSetMaxCost(null) },
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 2.dp),
                        modifier = Modifier.height(32.dp)
                    ) {
                        Text("恢复默认", style = MaterialTheme.typography.labelMedium)
                    }
                }
            }
        }
    }
}

@Composable
private fun AutoGrandLimitRow(
    maxOwned: Int,
    currentLimit: Int?,
    onSetLimit: (Int?) -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "自动冠位上限（0–$maxOwned / 不限）",
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium
            )
            Text(
                text = currentLimit?.toString() ?: "不限 ($maxOwned)",
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary,
                fontWeight = FontWeight.SemiBold
            )
        }
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            FilterChip(
                selected = currentLimit == null,
                onClick = { onSetLimit(null) },
                label = { Text("不限") }
            )
            for (count in 0..maxOwned) {
                FilterChip(
                    selected = currentLimit == count,
                    onClick = { onSetLimit(count) },
                    label = { Text("$count") }
                )
            }
        }
    }
}

@Composable
private fun MaxCandidateTeamsRow(
    value: Int,
    onValueChange: (Int) -> Unit
) {
    var text by remember { mutableStateOf(value.toString()) }
    LaunchedEffect(value) {
        if (text.toIntOrNull() != value) {
            text = value.toString()
        }
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = "最大候选队伍数",
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium
            )
            Text(
                text = "结果页最多保留的候选编队数量（推荐 1–200）",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Spacer(modifier = Modifier.width(8.dp))
        OutlinedTextField(
            value = text,
            onValueChange = { raw ->
                val digits = raw.filter { it.isDigit() }.take(3)
                text = digits
                val parsed = digits.toIntOrNull()
                if (parsed != null && parsed >= 1) {
                    val clamped = parsed.coerceIn(1, 200)
                    if (clamped != value) onValueChange(clamped)
                }
            },
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            textStyle = MaterialTheme.typography.bodyMedium.copy(textAlign = TextAlign.Center),
            modifier = Modifier
                .width(92.dp)
                .onFocusChanged { focusState ->
                    if (!focusState.isFocused) {
                        val parsed = text.toIntOrNull()?.coerceIn(1, 200)
                        if (parsed == null) {
                            text = value.toString()
                        } else {
                            if (parsed != value) onValueChange(parsed)
                            text = parsed.toString()
                        }
                    }
                }
        )
    }
}

@Composable
private fun MaxBondFilterRow(
    maxBond: Int,
    onSetMaxBond: (Int) -> Unit
) {
    var text by remember { mutableStateOf(maxBond.toString()) }
    LaunchedEffect(maxBond) {
        if (text.toIntOrNull() != maxBond) {
            text = maxBond.toString()
        }
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = "羁绊上限筛选",
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium
                )
                Spacer(modifier = Modifier.width(6.dp))
                SmallBadge(
                    text = if (maxBond <= 0) "不限" else "羁绊 < $maxBond",
                    containerColor = MaterialTheme.colorScheme.primaryContainer,
                    contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                )
            }
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = "羁绊 < N（0 = 不限；排除 ≥ N 绊自由从者）",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        Spacer(modifier = Modifier.width(6.dp))

        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(
                onClick = { onSetMaxBond((maxBond - 1).coerceAtLeast(0)) },
                enabled = maxBond > 0,
                modifier = Modifier.size(34.dp)
            ) {
                Icon(
                    imageVector = Icons.Filled.Remove,
                    contentDescription = "减少羁绊上限",
                    modifier = Modifier.size(18.dp)
                )
            }
            CompactInputBox(
                value = text,
                placeholder = "0",
                suffix = null,
                enabled = true,
                keyboardType = KeyboardType.Number,
                onValueChange = { raw ->
                    val digits = raw.filter { it.isDigit() }.take(2)
                    text = digits
                    val parsed = digits.toIntOrNull()
                    if (parsed != null) {
                        val clamped = parsed.coerceIn(0, 15)
                        if (clamped != maxBond) onSetMaxBond(clamped)
                    } else if (digits.isEmpty() && maxBond != 0) {
                        onSetMaxBond(0)
                    }
                },
                modifier = Modifier
                    .width(46.dp)
                    .onFocusChanged { focusState ->
                        if (!focusState.isFocused) {
                            text = maxBond.toString()
                        }
                    }
            )
            IconButton(
                onClick = { onSetMaxBond((maxBond + 1).coerceAtMost(15)) },
                enabled = maxBond < 15,
                modifier = Modifier.size(34.dp)
            ) {
                Icon(
                    imageVector = Icons.Filled.Add,
                    contentDescription = "增加羁绊上限",
                    modifier = Modifier.size(18.dp)
                )
            }
        }
    }
}

@Composable
private fun ExcludedCardsSection(
    title: String,
    ids: Set<Int>,
    emptyHint: String,
    onEdit: () -> Unit,
    onClearAll: () -> Unit,
    itemContent: @Composable (Int) -> Unit
) {
    val sortedIds = remember(ids) { ids.sorted() }

    SectionCard(
        title = title,
        headerTrailing = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (sortedIds.isNotEmpty()) {
                    TextButton(
                        onClick = onClearAll,
                        contentPadding = PaddingValues(horizontal = 6.dp, vertical = 2.dp)
                    ) {
                        Text("清空", style = MaterialTheme.typography.labelMedium)
                    }
                }
                TextButton(
                    onClick = onEdit,
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)
                ) {
                    Icon(
                        imageVector = Icons.Filled.Edit,
                        contentDescription = null,
                        modifier = Modifier.size(15.dp)
                    )
                    Spacer(modifier = Modifier.width(3.dp))
                    Text("编辑", style = MaterialTheme.typography.labelLarge)
                }
            }
        }
    ) {
        if (sortedIds.isEmpty()) {
            Text(
                text = emptyHint,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)
            )
        } else {
            FlowRow(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                sortedIds.forEach { id ->
                    itemContent(id)
                }
            }
        }
    }
}

@Composable
private fun RemovableCardTile(
    onRemove: () -> Unit,
    content: @Composable () -> Unit
) {
    Box(
        modifier = Modifier
            .clickable(onClick = onRemove)
            .padding(top = 2.dp, end = 2.dp)
    ) {
        content()
        Box(
            modifier = Modifier
                .align(Alignment.TopEnd)
                .size(16.dp)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.error),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Filled.Close,
                contentDescription = "移除",
                tint = MaterialTheme.colorScheme.onError,
                modifier = Modifier.size(11.dp)
            )
        }
    }
}

// ============================================================================
// 7. Bottom Fixed Solve Action Bar
// ============================================================================

@Composable
private fun BottomSolveBar(
    state: MainUiState,
    effectiveMaxCost: Int,
    onStartSolve: () -> Unit,
    onCancelSolve: () -> Unit
) {
    val canSolve = state.dataset != null && state.resolvedQuest != null
    val currentCost = state.manualSummary.totalCost
    val overCost = effectiveMaxCost > 0 && currentCost > effectiveMaxCost

    Surface(
        tonalElevation = 3.dp,
        shadowElevation = 6.dp,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.navigationBarsPadding()) {
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = if (effectiveMaxCost > 0) {
                            "COST $currentCost / $effectiveMaxCost"
                        } else {
                            "COST $currentCost"
                        },
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = if (overCost) {
                            MaterialTheme.colorScheme.error
                        } else {
                            MaterialTheme.colorScheme.onSurface
                        },
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    val statusLine = when {
                        state.isSolving -> "求解中：${formatSolverPhase(state.solverPhase)}"
                        state.dataset == null -> "需先同步基础数据"
                        state.resolvedQuest == null && state.questSummaryOnly != null -> "仅摘要羁绊，暂不可求解"
                        state.resolvedQuest == null -> "请先选择有效关卡"
                        else -> "${shortReleaseLabel(state.option.releaseReference)} · ${state.option.maxServants.coerceIn(1, kSlotCount)}骑 · 茶壶×${state.option.teapotTimes.coerceIn(1, 3)}"
                    }
                    Text(
                        text = statusLine,
                        style = MaterialTheme.typography.bodySmall,
                        color = if (state.isSolving) {
                            MaterialTheme.colorScheme.primary
                        } else if (!canSolve) {
                            MaterialTheme.colorScheme.error
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                Spacer(modifier = Modifier.width(12.dp))

                if (state.isSolving) {
                    Button(
                        onClick = onCancelSolve,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.error,
                            contentColor = MaterialTheme.colorScheme.onError
                        ),
                        modifier = Modifier.widthIn(min = 132.dp)
                    ) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            strokeWidth = 2.dp,
                            color = MaterialTheme.colorScheme.onError
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("取消求解", fontWeight = FontWeight.SemiBold)
                    }
                } else {
                    Button(
                        onClick = onStartSolve,
                        enabled = canSolve,
                        modifier = Modifier.widthIn(min = 148.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.AutoAwesome,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("求解最大羁绊", fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }
    }
}

// ============================================================================
// 8. Validation Error Detail Dialog
// ============================================================================

@Composable
private fun ValidationErrorDialog(
    error: ValidationError,
    state: MainUiState,
    onDismiss: () -> Unit
) {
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
        icon = {
            Icon(
                imageVector = Icons.Filled.ErrorOutline,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.error
            )
        },
        title = { Text(title) },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                when (error) {
                    is ValidationError.CeIdentityConflict -> {
                        Text(
                            text = "同一唯一礼装或同家族受限礼装在同一礼装池中重复佩戴（共 ${error.conflicts.size} 处冲突），请调整固定礼装后重试：",
                            style = MaterialTheme.typography.bodyMedium
                        )
                        error.conflicts.forEach { slot ->
                            val ce = dataset?.craftEssences?.get(slot.ceId)
                            val ceName = ce?.nameCn?.ifBlank { ce.name } ?: "礼装 #${slot.ceId}"
                            val equipName = when (slot.equipSlot) {
                                1 -> "常规礼装 (equip1)"
                                2 -> "羁绊礼装 (equip2)"
                                3 -> "冠位礼装 (equip3)"
                                else -> "equip${slot.equipSlot}"
                            }
                            Text(
                                text = "• #${slot.position + 1} 号位 / $equipName：$ceName (ID: ${slot.ceId})",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    is ValidationError.GrandLimitExceeded -> {
                        Text(
                            text = "当前固定编队中手动指定的自有冠位从者数（${error.fixedOwnedGrands}）已超过自动冠位上限（${error.limit}）。",
                            style = MaterialTheme.typography.bodyMedium
                        )
                        Text(
                            text = "请取消部分槽位的冠位标记，或提高「自动冠位上限」设置后再开始求解。",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    is ValidationError.StoryCostumeNotAllowed -> {
                        val svt = dataset?.servants?.get(error.servantId)
                        val svtName = svt?.nameCn?.ifBlank { svt.name } ?: "从者 #${error.servantId}"
                        val limitLabel = if (error.limitCount in 0..4) {
                            "灵基阶段 ${error.limitCount}"
                        } else {
                            svt?.costumes?.values?.firstOrNull {
                                it.id == error.limitCount || it.battleCharaId == error.limitCount
                            }?.nameCn?.ifBlank { null } ?: "形态 #${error.limitCount}"
                        }
                        Text(
                            text = "#${error.position + 1} 号位：$svtName · $limitLabel",
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = "该形态属于不可使用的剧情限定灵衣或非法灵基。请点击该槽位更换为其他可用灵基或灵衣后再求解。",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    is ValidationError.ServantRestrictionViolation -> {
                        val svt = dataset?.servants?.get(error.servantId)
                        val svtName = svt?.nameCn?.ifBlank { svt.name } ?: "从者 #${error.servantId}"
                        val questLabel = state.resolvedQuest?.let { q ->
                            if (q.chapterNameCn.isNotBlank()) "${q.chapterNameCn} · ${q.nameCn}" else q.nameCn
                        }.orEmpty()
                        Text(
                            text = "#${error.position + 1} 号位的 $svtName 不满足当前关卡的出战限制：",
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.SemiBold
                        )
                        if (questLabel.isNotBlank()) {
                            Text(
                                text = "关卡：$questLabel",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        val displayRestrictions = error.restrictions.ifEmpty {
                            state.resolvedQuest?.restrictions?.filter { it.type == "individuality" }.orEmpty()
                        }
                        displayRestrictions.forEach { restriction ->
                            Text(
                                text = "• ${formatRestriction(restriction, dataset)}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    is ValidationError.ReleaseTableUnavailable -> {
                        val regionName = formatRegionLabel(error.region)
                        Text(
                            text = "当前基础数据缺少「$regionName」实装表（entityRelease），无法按该区服过滤自由候选从者或礼装。",
                            style = MaterialTheme.typography.bodyMedium
                        )
                        Text(
                            text = "请前往「数据更新」同步最新完整基础数据，或将「实装参考」临时切换为「日服 (JP)」。",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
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

// ============================================================================
// Shared UI Primitives & Formatting Helpers
// ============================================================================

@Composable
private fun SectionCard(
    title: String,
    headerTrailing: (@Composable () -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    OutlinedCard(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        colors = CardDefaults.outlinedCardColors(
            containerColor = MaterialTheme.colorScheme.surface
        ),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f))
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f))
                    .padding(horizontal = 12.dp, vertical = 7.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                if (headerTrailing != null) {
                    Spacer(modifier = Modifier.width(6.dp))
                    headerTrailing()
                }
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
            content()
        }
    }
}

@Composable
private fun SwitchSettingRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    subtitleIsWarning: Boolean = false
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onCheckedChange(!checked) }
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = if (subtitleIsWarning) {
                    MaterialTheme.colorScheme.error
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                }
            )
        }
        Spacer(modifier = Modifier.width(10.dp))
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange
        )
    }
}

@Composable
private fun SmallBadge(
    text: String,
    containerColor: Color,
    contentColor: Color
) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(6.dp))
            .background(containerColor)
            .padding(horizontal = 6.dp, vertical = 2.dp)
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.SemiBold,
            color = contentColor,
            maxLines = 1
        )
    }
}

private fun hasTrailingOccupiedSlots(
    formation: FormationSetup,
    option: BondSolverOption,
    newLimit: Int
): Boolean {
    val limit = newLimit.coerceIn(1, kSlotCount)
    for (pos in limit until kSlotCount) {
        val slot = formation.slots.getOrNull(pos)
        if (slot != null && (
                slot.servantId != null ||
                slot.dispServantId != null ||
                slot.isSupport ||
                slot.grandSvt ||
                slot.equip1 != null ||
                slot.equip2 != null ||
                slot.equip3 != null
            )
        ) {
            return true
        }
        val bonus = option.svtBonus.getOrNull(pos)
        if (bonus != null && (
                bonus.addValue != 0 ||
                bonus.addRate != 0 ||
                bonus.isBond15 ||
                bonus.isBondReachLimit
            )
        ) {
            return true
        }
    }
    return false
}

private fun formatNumber(value: Int): String = String.format(Locale.US, "%,d", value)

private fun formatPermille(permille: Int, showPlus: Boolean = false): String {
    val sign = when {
        permille < 0 -> "-"
        showPlus && permille > 0 -> "+"
        else -> ""
    }
    val absVal = abs(permille)
    val whole = absVal / 10
    val frac = absVal % 10
    return if (frac == 0) "$sign$whole%" else "$sign$whole.$frac%"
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
            ch.isDigit() -> {
                if (hasDot) {
                    if (fracDigits < 1) {
                        sb.append(ch)
                        fracDigits++
                    }
                } else if (sb.length < 4) {
                    sb.append(ch)
                }
            }
            ch == '.' && !hasDot -> {
                if (sb.isEmpty()) sb.append('0')
                sb.append('.')
                hasDot = true
            }
        }
    }
    return sb.toString()
}

private fun parsePercentInputToPermille(text: String): Int {
    if (text.isBlank()) return 0
    val parsed = text.toDoubleOrNull() ?: return 0
    return (parsed * 10.0).roundToInt().coerceAtLeast(0)
}

private fun formatJpDate(epochSeconds: Long): String =
    Instant.ofEpochSecond(epochSeconds).atOffset(ZoneOffset.ofHours(9)).format(jpDateFormatter)

private fun formatJpDateTime(epochSeconds: Long): String =
    Instant.ofEpochSecond(epochSeconds).atOffset(ZoneOffset.ofHours(9)).format(jpDateTimeFormatter)

private fun shortReleaseLabel(reference: ReleaseReference): String = when (reference) {
    ReleaseReference.CN -> "国服 CN"
    ReleaseReference.JP -> "日服 JP"
    ReleaseReference.QUEST_CLOSED_AT -> "关闭日期"
    else -> reference.name
}

private fun formatSolverPhase(phase: SolverPhase?): String = when (phase) {
    SolverPhase.PREPARING -> "准备候选中…"
    SolverPhase.SEARCHING -> "搜索最优编队…"
    SolverPhase.PROVEN_COLLECTING_CANDIDATES -> "已证最优，收集同分候选…"
    SolverPhase.COMPLETED -> "已完成"
    SolverPhase.BUDGET_EXHAUSTED -> "达到搜索预算"
    SolverPhase.FAILED -> "求解失败"
    null -> "启动中…"
}

private fun formatRegionLabel(region: Region): String = when (region) {
    Region.CN -> "国服 (CN)"
    Region.JP -> "日服 (JP)"
    Region.TW -> "繁中服 (TW)"
    Region.NA -> "美服 (NA)"
    Region.KR -> "韩服 (KR)"
}

private fun formatRestriction(
    restriction: QuestRestrictionData,
    dataset: CompactBondDataset?
): String {
    val typeLabel = when (restriction.type) {
        "individuality" -> "特性限制"
        "class" -> "职阶限制"
        "rarity" -> "稀有度限制"
        "cost" -> "COST 限制"
        "activeGrandBoard" -> "冠位盘限制"
        else -> restriction.type.ifBlank { "关卡限制" }
    }
    val rangeLabel = when (restriction.rangeType) {
        RestrictionRangeType.EQUAL -> "须包含"
        RestrictionRangeType.NOT_EQUAL -> "禁止包含"
        RestrictionRangeType.ABOVE -> "不低于"
        RestrictionRangeType.BELOW -> "不高于"
        RestrictionRangeType.OTHER -> ""
    }
    val values = if (restriction.targetVals.isEmpty()) {
        "无"
    } else if (restriction.type == "individuality") {
        restriction.targetVals.joinToString("、") { traitId ->
            dataset?.traitNames?.get(traitId)?.ifBlank { null }
                ?: dataset?.eventTraitNames?.get(traitId)?.ifBlank { null }
                ?: "#$traitId"
        }
    } else {
        restriction.targetVals.joinToString("、")
    }
    return if (rangeLabel.isNotEmpty()) {
        "$typeLabel（$rangeLabel）：$values"
    } else {
        "$typeLabel：$values"
    }
}
