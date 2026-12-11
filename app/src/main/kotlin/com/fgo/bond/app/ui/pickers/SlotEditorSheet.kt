package com.fgo.bond.app.ui.pickers

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.fgo.bond.app.ui.components.CraftEssenceFaceIcon
import com.fgo.bond.app.ui.components.ServantFaceIcon
import com.fgo.bond.app.ui.components.classShortName
import com.fgo.bond.core.model.CompactBondDataset
import com.fgo.bond.core.model.CraftEssenceData
import com.fgo.bond.core.model.FormationSlotInput
import com.fgo.bond.core.model.HostConfig
import com.fgo.bond.core.model.ServantData
import com.fgo.bond.core.model.SolvedCe
import com.fgo.bond.core.model.UserAccountProfile
import com.fgo.bond.core.rules.BondReleaseRules

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun SlotEditorSheet(
    position: Int,
    slot: FormationSlotInput,
    dataset: CompactBondDataset?,
    account: UserAccountProfile?,
    hostConfig: HostConfig,
    questIsUseGrandBoard: Boolean,
    activeEventId: Int = 0,
    hasOtherSupport: Boolean = false,
    onEnableGrandBoard: () -> Unit = {},
    onSave: (FormationSlotInput) -> Unit,
    onClear: () -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    var isSupport by remember(position, slot) { mutableStateOf(slot.isSupport) }
    var servantId by remember(position, slot) { mutableStateOf(slot.servantId) }
    var dispServantId by remember(position, slot) { mutableStateOf(slot.dispServantId) }
    var limitCount by remember(position, slot) { mutableIntStateOf(slot.limitCount) }
    var equip1 by remember(position, slot) { mutableStateOf(slot.equip1) }
    var equip3 by remember(position, slot) { mutableStateOf(slot.equip3) }
    var grandSvt by remember(position, slot) { mutableStateOf(slot.grandSvt) }

    var showServantPicker by remember { mutableStateOf(false) }
    var showEquip1Picker by remember { mutableStateOf(false) }
    var showEquip3Picker by remember { mutableStateOf(false) }

    val servant = servantId?.let { dataset?.servants?.get(it) }
    val ownedServant = servantId?.let { account?.ownedServants?.get(it)?.takeIf { o -> o.owned } }
    val ce1 = equip1?.id?.let { dataset?.craftEssences?.get(it) }
    val ce3 = equip3?.id?.let { dataset?.craftEssences?.get(it) }

    val ascensionLimits = remember(servant) {
        if (servant == null) {
            emptyList()
        } else {
            BondReleaseRules.ascensionLimits(servant, releasedCostumes = null)
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        dragHandle = null
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .fillMaxHeight(0.92f)
                .navigationBarsPadding()
        ) {
            // Header
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 16.dp, end = 8.dp, top = 12.dp, bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    val rowTag = if (position in 0..2) "前排" else "后排"
                    Text(
                        text = "编辑槽位 #${position + 1}（$rowTag）",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = if (isSupport) "助战位 · 不计 COST / 不产羁绊" else "自有从者位",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                IconButton(onClick = onDismiss) {
                    Icon(Icons.Default.Close, contentDescription = "关闭")
                }
            }

            HorizontalDivider()

            Column(
                modifier = Modifier
                    .weight(1f, fill = false)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                // 1. Owned / Support switch
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = "槽位类型",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.primary
                    )
                    SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                        SegmentedButton(
                            selected = !isSupport,
                            onClick = { isSupport = false },
                            shape = SegmentedButtonDefaults.itemShape(index = 0, count = 2)
                        ) {
                            Text("自有")
                        }
                        SegmentedButton(
                            selected = isSupport,
                            onClick = { isSupport = true },
                            shape = SegmentedButtonDefaults.itemShape(index = 1, count = 2)
                        ) {
                            Text("助战")
                        }
                    }
                    if (isSupport) {
                        Text(
                            text = "助战位在求解时作为虚拟助战处理，可仅配置礼装或留空交由求解器自动选择助战礼装。",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    } else if (!hasOtherSupport) {
                        Text(
                            text = "注意：当前编队没有助战位，若保持「自有」则求解器会将全部空位按自有从者填充。",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.error
                        )
                    }
                }

                // 2. Servant picker section
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f),
                    border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            ServantFaceIcon(
                                servant = servant,
                                hosts = hostConfig,
                                size = 56.dp,
                                badgeText = if (!isSupport && ownedServant != null) {
                                    "绊${ownedServant.friendshipRank}"
                                } else {
                                    null
                                },
                                isGrand = grandSvt,
                                isSupport = isSupport
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = servant?.let { it.nameCn.ifBlank { it.name } }
                                        ?: if (isSupport) "任意助战（空助战位）" else "未固定从者（求解自由位）",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Medium,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                                if (servant != null) {
                                    val effectiveCost = BondReleaseRules.getAscendedOverwriteCost(servant, limitCount)
                                    Text(
                                        text = "${classShortName(servant.classId)} ★${servant.rarity} · COST $effectiveCost · ID ${servant.id}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                } else {
                                    Text(
                                        text = if (isSupport) "可选填显示从者，或保持为空" else "留空将由求解器自动填充最优从者",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            FilledTonalButton(
                                onClick = { showServantPicker = true },
                                modifier = Modifier.weight(1f)
                            ) {
                                Text(if (servantId == null) "选择从者" else "更换从者")
                            }
                            if (servantId != null) {
                                OutlinedButton(
                                    onClick = {
                                        servantId = null
                                        dispServantId = null
                                        limitCount = 4
                                        if (!isSupport) {
                                            grandSvt = false
                                            equip3 = null
                                        }
                                    }
                                ) {
                                    Text("清除从者")
                                }
                            }
                        }

                        // 3. Ascension / Costume limit selector
                        if (servant != null && ascensionLimits.isNotEmpty()) {
                            HorizontalDivider()
                            Text(
                                text = "灵基 / 灵衣阶段",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Medium
                            )
                            val displayLimits = remember(ascensionLimits, limitCount) {
                                if (limitCount in ascensionLimits) ascensionLimits
                                else (ascensionLimits + limitCount).distinct().sorted()
                            }
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                displayLimits.forEach { limit ->
                                    val label = formatAscensionLabel(
                                        servant = servant,
                                        limit = limit,
                                        unlockedCostumes = if (!isSupport) ownedServant?.unlockedCostumes else null
                                    )
                                    FilterChip(
                                        selected = limitCount == limit,
                                        onClick = { limitCount = limit },
                                        label = {
                                            Text(
                                                text = label,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                    )
                                }
                            }
                        }
                    }
                }

                // 4. Equip 1 section
                EquipEditorCard(
                    title = "概念礼装（equip1${if (isSupport) " · 助战不计 COST" else ""}）",
                    ce = ce1,
                    solvedCe = equip1,
                    hostConfig = hostConfig,
                    emptyHint = "留空交由求解器自动分配自由礼装",
                    onPick = { showEquip1Picker = true },
                    onClear = { equip1 = null },
                    onToggleLimitBreak = { mlb ->
                        equip1 = equip1?.copy(limitBreak = mlb)
                    }
                )

                // 5. Grand Servant & 2nd Bond CE (equip3) section — always visible like Chaldea
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.25f),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.tertiary.copy(alpha = 0.45f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Text(
                                        text = "冠位从者（可带第 2 张加成礼装）",
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                }
                                Text(
                                    text = when {
                                        isSupport -> "开启后可为助战冠位配置第 2 张加成礼装（equip3，不计 COST）"
                                        ownedServant?.grandSvt == true -> "抓包数据已识别该从者为冠位从者，开启后可再带 1 张加成礼装（equip3，0 COST）"
                                        servantId == null -> "开启后可在冠位盘中为该槽启用第 2 张加成礼装（equip3，0 COST）"
                                        else -> "开启后启用冠位羁绊礼装位（equip3，第 2 张加成礼装，不计 COST）"
                                    },
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Spacer(Modifier.width(8.dp))
                            Switch(
                                checked = grandSvt,
                                onCheckedChange = { enabled ->
                                    grandSvt = enabled
                                    if (!enabled) {
                                        equip3 = null
                                    }
                                }
                            )
                        }

                        if (grandSvt && !questIsUseGrandBoard) {
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.65f),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Text(
                                        text = "当前关卡未默认开启冠位盘，开启后第 2 张加成礼装才会生效",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                                        modifier = Modifier.weight(1f)
                                    )
                                    FilledTonalButton(
                                        onClick = onEnableGrandBoard,
                                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                                    ) {
                                        Text("立即开启", style = MaterialTheme.typography.labelSmall)
                                    }
                                }
                            }
                        }

                        if (grandSvt) {
                            EquipEditorCard(
                                title = "冠位羁绊礼装（equip3 · 第 2 张加成 · 0 COST）",
                                ce = ce3,
                                solvedCe = equip3,
                                hostConfig = hostConfig,
                                emptyHint = "留空交由求解器自动分配第 2 张羁绊礼装",
                                onPick = { showEquip3Picker = true },
                                onClear = { equip3 = null },
                                onToggleLimitBreak = { mlb ->
                                    equip3 = equip3?.copy(limitBreak = mlb)
                                }
                            )
                        }
                    }
                }
                Spacer(Modifier.height(12.dp))
            }

            HorizontalDivider()

            // Bottom action bar
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedButton(
                    onClick = {
                        onClear()
                        onDismiss()
                    },
                    colors = ButtonDefaults.outlinedButtonColors(
                        contentColor = MaterialTheme.colorScheme.error
                    )
                ) {
                    Icon(
                        imageVector = Icons.Default.Delete,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(Modifier.width(4.dp))
                    Text(if (slot.isSupport) "清空内容" else "清空槽位")
                }

                Spacer(Modifier.weight(1f))

                TextButton(onClick = onDismiss) {
                    Text("取消")
                }

                Button(
                    onClick = {
                        val effectiveGrand = grandSvt
                        val effectiveEquip3 = if (effectiveGrand) equip3 else null
                        onSave(
                            FormationSlotInput(
                                servantId = servantId,
                                dispServantId = dispServantId,
                                limitCount = if (servantId != null) limitCount else 4,
                                equip1 = equip1,
                                equip2 = slot.equip2,
                                equip3 = effectiveEquip3,
                                isSupport = isSupport,
                                grandSvt = effectiveGrand
                            )
                        )
                        onDismiss()
                    }
                ) {
                    Text("保存")
                }
            }
        }
    }

    if (showServantPicker) {
        ServantPickerSheet(
            dataset = dataset,
            account = account,
            hostConfig = hostConfig,
            title = if (isSupport) "选择助战从者" else "选择槽位 #${position + 1} 从者",
            multiSelect = false,
            initialSelectedIds = setOfNotNull(servantId),
            onSingleSelect = { pickedId ->
                servantId = pickedId
                dispServantId = null
                limitCount = 4
                if (!isSupport) {
                    val pickedOwned = account?.ownedServants?.get(pickedId)?.takeIf { it.owned }
                    grandSvt = pickedOwned?.grandSvt == true
                    if (!grandSvt) equip3 = null
                }
                showServantPicker = false
            },
            onDismiss = { showServantPicker = false }
        )
    }

    if (showEquip1Picker) {
        CraftEssencePickerSheet(
            dataset = dataset,
            account = account,
            hostConfig = hostConfig,
            title = "选择概念礼装（equip1）",
            multiSelect = false,
            initialSelectedIds = setOfNotNull(equip1?.id),
            defaultBondFilterOnly = true,
            activeEventId = activeEventId,
            onSingleSelect = { ceId ->
                val ceData = dataset?.craftEssences?.get(ceId)
                val ownedCe = if (!isSupport && ceData != null) findOwnedCe(account, ceData) else null
                val defaultMlb = if (ownedCe != null && ownedCe.owned) ownedCe.limitCount >= 4 else true
                equip1 = SolvedCe(id = ceId, limitBreak = defaultMlb)
                showEquip1Picker = false
            },
            onDismiss = { showEquip1Picker = false }
        )
    }

    if (showEquip3Picker) {
        CraftEssencePickerSheet(
            dataset = dataset,
            account = account,
            hostConfig = hostConfig,
            title = "选择冠位羁绊礼装（equip3）",
            multiSelect = false,
            initialSelectedIds = setOfNotNull(equip3?.id),
            defaultBondFilterOnly = true,
            activeEventId = activeEventId,
            onSingleSelect = { ceId ->
                val ceData = dataset?.craftEssences?.get(ceId)
                val ownedCe = if (!isSupport && ceData != null) findOwnedCe(account, ceData) else null
                val defaultMlb = if (ownedCe != null && ownedCe.owned) ownedCe.limitCount >= 4 else true
                equip3 = SolvedCe(id = ceId, limitBreak = defaultMlb)
                showEquip3Picker = false
            },
            onDismiss = { showEquip3Picker = false }
        )
    }
}

@Composable
private fun EquipEditorCard(
    title: String,
    ce: CraftEssenceData?,
    solvedCe: SolvedCe?,
    hostConfig: HostConfig,
    emptyHint: String,
    onPick: () -> Unit,
    onClear: () -> Unit,
    onToggleLimitBreak: (Boolean) -> Unit
) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f),
        border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.primary
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                CraftEssenceFaceIcon(
                    ce = ce,
                    hosts = hostConfig,
                    size = 48.dp,
                    limitBreak = solvedCe?.limitBreak ?: true
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = ce?.let { it.nameCn.ifBlank { it.name } }
                            ?: solvedCe?.let { "礼装 ID ${it.id}" }
                            ?: "未选择礼装",
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Medium,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = if (ce != null && solvedCe != null) {
                            "${formatCeBondBrief(ce, limitBreak = solvedCe.limitBreak)} · COST ${ce.cost}"
                        } else {
                            emptyHint
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                FilledTonalButton(
                    onClick = onPick,
                    modifier = Modifier.weight(1f)
                ) {
                    Text(if (solvedCe == null) "选择礼装" else "更换礼装")
                }
                if (solvedCe != null) {
                    FilterChip(
                        selected = !solvedCe.limitBreak,
                        onClick = { onToggleLimitBreak(false) },
                        label = { Text("普通") }
                    )
                    FilterChip(
                        selected = solvedCe.limitBreak,
                        onClick = { onToggleLimitBreak(true) },
                        label = { Text("满破") }
                    )
                    TextButton(onClick = onClear) {
                        Text("清除")
                    }
                }
            }
        }
    }
}

private fun formatAscensionLabel(
    servant: ServantData,
    limit: Int,
    unlockedCostumes: Set<Int>?
): String {
    val base = when (limit) {
        0 -> "初始(0)"
        1 -> "一破(1)"
        2 -> "二破(2)"
        3 -> "三破(3)"
        4 -> "满破(4)"
        else -> {
            val costume = servant.costumes[limit]
                ?: servant.costumes.values.firstOrNull { it.battleCharaId == limit || it.id == limit }
            val name = costume?.nameCn?.takeIf { it.isNotBlank() } ?: "灵衣 $limit"
            val isUnlocked = unlockedCostumes != null && (
                limit in unlockedCostumes ||
                    (costume != null && costume.battleCharaId in unlockedCostumes)
                )
            if (isUnlocked) {
                "$name · 已解锁"
            } else {
                name
            }
        }
    }
    val overrideCost = BondReleaseRules.getAscendedOverwriteCost(servant, limit)
    return if (overrideCost != servant.cost) "$base (C$overrideCost)" else base
}
