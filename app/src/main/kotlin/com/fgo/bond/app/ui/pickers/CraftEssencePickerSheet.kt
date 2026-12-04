package com.fgo.bond.app.ui.pickers

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.fgo.bond.app.ui.components.CraftEssenceFaceIcon
import com.fgo.bond.core.model.BondEffectScope
import com.fgo.bond.core.model.CompactBondDataset
import com.fgo.bond.core.model.CraftEssenceData
import com.fgo.bond.core.model.HostConfig
import com.fgo.bond.core.model.OwnedCeState
import com.fgo.bond.core.model.UserAccountProfile
import com.fgo.bond.core.rules.BondReleaseRules
import kotlin.math.abs

internal fun isBondCraftEssence(ce: CraftEssenceData): Boolean =
    ce.normalBondEffects.isNotEmpty() || ce.mlbBondEffects.isNotEmpty() || ce.hasTraitBondEffect

internal fun findOwnedCe(account: UserAccountProfile?, ce: CraftEssenceData): OwnedCeState? {
    if (account == null) return null
    val remappedCollectionNo = BondReleaseRules.collectionNo(ce.id, ce.collectionNo, account.region)
    return account.ownedCes[remappedCollectionNo]
        ?: account.ownedCes[ce.collectionNo]
        ?: account.ownedCes[ce.id]
}

private fun formatRatePerMille(rate: Int): String =
    if (rate % 10 == 0) "${rate / 10}%" else "${rate / 10}.${abs(rate % 10)}%"

internal fun formatCeBondBrief(ce: CraftEssenceData, limitBreak: Boolean = true): String {
    val effects = if (limitBreak) {
        ce.mlbBondEffects.ifEmpty { ce.normalBondEffects }
    } else {
        ce.normalBondEffects.ifEmpty { ce.mlbBondEffects }
    }
    if (effects.isEmpty()) {
        return "★${ce.rarity} C${ce.cost}"
    }
    val parts = effects.mapNotNull { eff ->
        val scopeLabel = when {
            ce.hasTraitBondEffect || eff.targetOrAll.isNotEmpty() || eff.targetPartial.isNotEmpty() -> "特性"
            eff.scope == BondEffectScope.TEAM -> "全体"
            else -> "自身"
        }
        val mainBonus = buildString {
            if (eff.rate > 0) append("+${formatRatePerMille(eff.rate)}")
            if (eff.value > 0) {
                if (isNotEmpty()) append("/")
                append("+${eff.value}")
            }
        }
        val supportBonus = eff.support?.let { sup ->
            val supStr = buildString {
                if (sup.rate > 0) append("+${formatRatePerMille(sup.rate)}")
                if (sup.value > 0) {
                    if (isNotEmpty()) append("/")
                    append("+${sup.value}")
                }
            }
            if (supStr.isNotEmpty()) "(助$supStr)" else ""
        }.orEmpty()

        val combined = "$mainBonus$supportBonus"
        if (combined.isEmpty()) null else "$scopeLabel$combined"
    }.distinct()

    return if (parts.isEmpty()) "★${ce.rarity} C${ce.cost}" else parts.joinToString(" ")
}

private fun ceBondSortScore(ce: CraftEssenceData): Int {
    val effects = ce.mlbBondEffects.ifEmpty { ce.normalBondEffects }
    if (effects.isEmpty()) return 0
    return effects.maxOf { eff ->
        val baseRate = eff.rate.coerceAtLeast(eff.support?.rate ?: 0)
        val baseVal = eff.value.coerceAtLeast(eff.support?.value ?: 0)
        baseRate * 10 + baseVal
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CraftEssencePickerSheet(
    dataset: CompactBondDataset?,
    account: UserAccountProfile?,
    hostConfig: HostConfig,
    title: String,
    multiSelect: Boolean,
    initialSelectedIds: Set<Int>,
    defaultBondFilterOnly: Boolean = true,
    onSingleSelect: (Int) -> Unit = {},
    onMultiConfirm: (Set<Int>) -> Unit = {},
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var searchQuery by remember { mutableStateOf("") }
    var bondFilterOnly by remember(defaultBondFilterOnly) { mutableStateOf(defaultBondFilterOnly) }
    var ownedOnly by remember { mutableStateOf(false) }
    var selectedRarities by remember { mutableStateOf<Set<Int>>(emptySet()) }
    var selectedIds by remember(initialSelectedIds) { mutableStateOf(initialSelectedIds) }

    val filteredCes = remember(dataset, account, searchQuery, bondFilterOnly, ownedOnly, selectedRarities) {
        val ces = dataset?.craftEssences?.values ?: return@remember emptyList()
        val query = searchQuery.trim()
        ces.asSequence()
            .filter { ce ->
                !bondFilterOnly || isBondCraftEssence(ce)
            }
            .filter { ce ->
                if (ownedOnly && account != null) {
                    findOwnedCe(account, ce)?.owned == true
                } else {
                    true
                }
            }
            .filter { ce ->
                selectedRarities.isEmpty() || ce.rarity in selectedRarities
            }
            .filter { ce ->
                if (query.isEmpty()) {
                    true
                } else {
                    ce.nameCn.contains(query, ignoreCase = true) ||
                        ce.name.contains(query, ignoreCase = true) ||
                        ce.id.toString().contains(query) ||
                        ce.collectionNo.toString().contains(query)
                }
            }
            .sortedWith(
                if (bondFilterOnly) {
                    compareByDescending<CraftEssenceData> { ceBondSortScore(it) }
                        .thenByDescending { it.collectionNo }
                        .thenBy { it.id }
                } else {
                    compareByDescending<CraftEssenceData> { it.collectionNo > 0 }
                        .thenByDescending { it.collectionNo }
                        .thenBy { it.id }
                }
            )
            .toList()
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        dragHandle = null
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .fillMaxHeight(0.9f)
                .navigationBarsPadding()
        ) {
            // Top bar
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onDismiss) {
                    Icon(Icons.Default.Close, contentDescription = "关闭")
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = if (multiSelect) {
                            "共 ${filteredCes.size} 张 · 已选 ${selectedIds.size}"
                        } else {
                            "共 ${filteredCes.size} 张"
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                if (multiSelect) {
                    if (selectedIds.isNotEmpty()) {
                        TextButton(onClick = { selectedIds = emptySet() }) {
                            Text("清空")
                        }
                    }
                    Button(
                        onClick = {
                            onMultiConfirm(selectedIds)
                            onDismiss()
                        }
                    ) {
                        Text("确定(${selectedIds.size})")
                    }
                }
            }

            HorizontalDivider()

            // Search box
            OutlinedTextField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                singleLine = true,
                leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                placeholder = { Text("搜索礼装中文名 / ID / 编号") },
                trailingIcon = {
                    if (searchQuery.isNotEmpty()) {
                        IconButton(onClick = { searchQuery = "" }) {
                            Icon(Icons.Default.Clear, contentDescription = "清除")
                        }
                    }
                }
            )

            // Filter chips row
            LazyRow(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 6.dp),
                contentPadding = PaddingValues(horizontal = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                item(key = "bond_only") {
                    FilterChip(
                        selected = bondFilterOnly,
                        onClick = { bondFilterOnly = !bondFilterOnly },
                        label = { Text("仅羁绊加成礼装") }
                    )
                }
                item(key = "owned_only") {
                    FilterChip(
                        selected = ownedOnly && account != null,
                        enabled = account != null,
                        onClick = { ownedOnly = !ownedOnly },
                        label = { Text(if (account != null) "仅持有" else "仅持有(未导入)") }
                    )
                }
                items(listOf(5, 4, 3, 2, 1), key = { "ce_rarity_$it" }) { rarity ->
                    val selected = rarity in selectedRarities
                    FilterChip(
                        selected = selected,
                        onClick = {
                            selectedRarities = if (selected) {
                                selectedRarities - rarity
                            } else {
                                selectedRarities + rarity
                            }
                        },
                        label = { Text("★$rarity") }
                    )
                }
            }

            HorizontalDivider()

            // Grid content
            when {
                dataset == null -> {
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .padding(24.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "尚未同步基础游戏数据，请先在右上角进入「数据更新」同步",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center
                        )
                    }
                }
                filteredCes.isEmpty() -> {
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .padding(24.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = "未找到符合条件的礼装",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            TextButton(
                                onClick = {
                                    searchQuery = ""
                                    bondFilterOnly = false
                                    ownedOnly = false
                                    selectedRarities = emptySet()
                                }
                            ) {
                                Text("显示全部礼装")
                            }
                        }
                    }
                }
                else -> {
                    LazyVerticalGrid(
                        columns = GridCells.Adaptive(minSize = 88.dp),
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth(),
                        contentPadding = PaddingValues(12.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        items(filteredCes, key = { it.id }) { ce ->
                            val ownedState = findOwnedCe(account, ce)?.takeIf { it.owned }
                            val isSelected = ce.id in selectedIds
                            CraftEssenceGridTile(
                                ce = ce,
                                ownedState = ownedState,
                                hostConfig = hostConfig,
                                isSelected = isSelected,
                                onClick = {
                                    if (multiSelect) {
                                        selectedIds = if (isSelected) {
                                            selectedIds - ce.id
                                        } else {
                                            selectedIds + ce.id
                                        }
                                    } else {
                                        onSingleSelect(ce.id)
                                        onDismiss()
                                    }
                                }
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CraftEssenceGridTile(
    ce: CraftEssenceData,
    ownedState: OwnedCeState?,
    hostConfig: HostConfig,
    isSelected: Boolean,
    onClick: () -> Unit
) {
    val displayMlb = ownedState == null || ownedState.limitCount >= 4
    val brief = remember(ce.id, displayMlb) { formatCeBondBrief(ce, limitBreak = displayMlb) }

    Surface(
        shape = RoundedCornerShape(10.dp),
        color = if (isSelected) {
            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
        } else {
            MaterialTheme.colorScheme.surface
        },
        border = if (isSelected) {
            BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary)
        } else {
            BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant)
        },
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 4.dp, vertical = 6.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Box(contentAlignment = Alignment.Center) {
                CraftEssenceFaceIcon(
                    ce = ce,
                    hosts = hostConfig,
                    size = 54.dp,
                    limitBreak = displayMlb
                )
                if (isSelected) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.TopStart)
                            .padding(2.dp)
                            .size(18.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.primary),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.Check,
                            contentDescription = "已选",
                            tint = MaterialTheme.colorScheme.onPrimary,
                            modifier = Modifier.size(12.dp)
                        )
                    }
                }
                if (ownedState != null) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .background(
                                color = MaterialTheme.colorScheme.secondary.copy(alpha = 0.9f),
                                shape = RoundedCornerShape(bottomStart = 4.dp)
                            )
                            .padding(horizontal = 3.dp, vertical = 0.5.dp)
                    ) {
                        Text(
                            text = "持有",
                            color = MaterialTheme.colorScheme.onSecondary,
                            fontSize = 8.sp,
                            lineHeight = 9.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }

            Text(
                text = ce.nameCn.ifBlank { ce.name },
                fontSize = 11.sp,
                lineHeight = 13.sp,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center,
                color = MaterialTheme.colorScheme.onSurface
            )

            Text(
                text = brief,
                fontSize = 9.sp,
                lineHeight = 11.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center,
                color = if (isBondCraftEssence(ce)) {
                    MaterialTheme.colorScheme.primary
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
                fontWeight = FontWeight.Medium
            )

            Text(
                text = buildString {
                    append("C${ce.cost}")
                    if (ce.collectionNo > 0) {
                        append(" #${ce.collectionNo}")
                    }
                },
                fontSize = 9.sp,
                lineHeight = 10.sp,
                maxLines = 1,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}
