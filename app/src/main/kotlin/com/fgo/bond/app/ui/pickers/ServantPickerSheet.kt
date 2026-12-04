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
import com.fgo.bond.app.ui.components.ServantFaceIcon
import com.fgo.bond.app.ui.components.classShortName
import com.fgo.bond.core.model.CompactBondDataset
import com.fgo.bond.core.model.HostConfig
import com.fgo.bond.core.model.OwnedServantState
import com.fgo.bond.core.model.ServantData
import com.fgo.bond.core.model.UserAccountProfile

private val SERVANT_CLASS_FILTERS: List<Pair<Int, String>> = listOf(
    1 to "剑",
    2 to "弓",
    3 to "枪",
    4 to "骑",
    5 to "术",
    6 to "杀",
    7 to "狂",
    8 to "盾",
    9 to "尺",
    10 to "丑",
    11 to "仇",
    23 to "月",
    25 to "降",
    28 to "伪",
    29 to "兽",
    -1 to "其他"
)

private val STANDARD_CLASS_IDS: Set<Int> = setOf(1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11, 23, 25, 28, 29)
private val BEAST_CLASS_IDS: Set<Int> = setOf(29, 33, 34)

private fun normalizedClassFilterKey(classId: Int): Int = when {
    classId in BEAST_CLASS_IDS -> 29
    classId in STANDARD_CLASS_IDS -> classId
    else -> -1
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ServantPickerSheet(
    dataset: CompactBondDataset?,
    account: UserAccountProfile?,
    hostConfig: HostConfig,
    title: String,
    multiSelect: Boolean,
    initialSelectedIds: Set<Int>,
    onSingleSelect: (Int) -> Unit = {},
    onMultiConfirm: (Set<Int>) -> Unit = {},
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var searchQuery by remember { mutableStateOf("") }
    var ownedOnly by remember { mutableStateOf(false) }
    var grandOnly by remember { mutableStateOf(false) }
    var selectedRarities by remember { mutableStateOf<Set<Int>>(emptySet()) }
    var selectedClasses by remember { mutableStateOf<Set<Int>>(emptySet()) }
    var selectedIds by remember(initialSelectedIds) { mutableStateOf(initialSelectedIds) }

    val grandCount = remember(account) {
        account?.ownedServants?.values?.count { it.owned && it.grandSvt } ?: 0
    }

    val filteredServants = remember(dataset, account, searchQuery, ownedOnly, grandOnly, selectedRarities, selectedClasses) {
        val servants = dataset?.servants?.values ?: return@remember emptyList()
        val query = searchQuery.trim()
        servants.asSequence()
            .filter { it.isUserSvt }
            .filter { svt ->
                if (grandOnly && account != null) {
                    account.ownedServants[svt.id]?.let { it.owned && it.grandSvt } == true
                } else if (ownedOnly && account != null) {
                    account.ownedServants[svt.id]?.owned == true
                } else {
                    true
                }
            }
            .filter { svt ->
                selectedRarities.isEmpty() || svt.rarity in selectedRarities
            }
            .filter { svt ->
                selectedClasses.isEmpty() || normalizedClassFilterKey(svt.classId) in selectedClasses
            }
            .filter { svt ->
                if (query.isEmpty()) {
                    true
                } else {
                    svt.nameCn.contains(query, ignoreCase = true) ||
                        svt.name.contains(query, ignoreCase = true) ||
                        svt.id.toString().contains(query) ||
                        svt.collectionNo.toString().contains(query)
                }
            }
            .sortedWith(
                compareByDescending<ServantData> { it.collectionNo > 0 }
                    .thenByDescending { it.collectionNo }
                    .thenBy { it.id }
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
                            "共 ${filteredServants.size} 骑 · 已选 ${selectedIds.size}"
                        } else {
                            "共 ${filteredServants.size} 骑"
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
                placeholder = { Text("搜索从者中文名 / ID / 图鉴号") },
                trailingIcon = {
                    if (searchQuery.isNotEmpty()) {
                        IconButton(onClick = { searchQuery = "" }) {
                            Icon(Icons.Default.Clear, contentDescription = "清除")
                        }
                    }
                }
            )

            // Rarity + Owned filter row
            LazyRow(
                modifier = Modifier.fillMaxWidth(),
                contentPadding = PaddingValues(horizontal = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                item(key = "owned") {
                    FilterChip(
                        selected = ownedOnly && account != null,
                        enabled = account != null,
                        onClick = { ownedOnly = !ownedOnly },
                        label = { Text(if (account != null) "仅持有" else "仅持有(未导入)") }
                    )
                }
                if (grandCount > 0) {
                    item(key = "grand") {
                        FilterChip(
                            selected = grandOnly,
                            onClick = { grandOnly = !grandOnly },
                            label = { Text("仅冠位($grandCount)") }
                        )
                    }
                }
                items(listOf(5, 4, 3, 2, 1, 0), key = { "rarity_$it" }) { rarity ->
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

            // Class filter row
            LazyRow(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 2.dp, bottom = 6.dp),
                contentPadding = PaddingValues(horizontal = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                items(SERVANT_CLASS_FILTERS, key = { "class_${it.first}" }) { (classKey, label) ->
                    val selected = classKey in selectedClasses
                    FilterChip(
                        selected = selected,
                        onClick = {
                            selectedClasses = if (selected) {
                                selectedClasses - classKey
                            } else {
                                selectedClasses + classKey
                            }
                        },
                        label = { Text(label) }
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
                filteredServants.isEmpty() -> {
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
                                text = "未找到符合筛选条件的从者",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            TextButton(
                                onClick = {
                                    searchQuery = ""
                                    ownedOnly = false
                                    selectedRarities = emptySet()
                                    selectedClasses = emptySet()
                                }
                            ) {
                                Text("重置筛选")
                            }
                        }
                    }
                }
                else -> {
                    LazyVerticalGrid(
                        columns = GridCells.Adaptive(minSize = 80.dp),
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth(),
                        contentPadding = PaddingValues(12.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        items(filteredServants, key = { it.id }) { svt ->
                            val ownedState = account?.ownedServants?.get(svt.id)?.takeIf { it.owned }
                            val isSelected = svt.id in selectedIds
                            ServantGridTile(
                                servant = svt,
                                ownedState = ownedState,
                                hostConfig = hostConfig,
                                isSelected = isSelected,
                                onClick = {
                                    if (multiSelect) {
                                        selectedIds = if (isSelected) {
                                            selectedIds - svt.id
                                        } else {
                                            selectedIds + svt.id
                                        }
                                    } else {
                                        onSingleSelect(svt.id)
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
private fun ServantGridTile(
    servant: ServantData,
    ownedState: OwnedServantState?,
    hostConfig: HostConfig,
    isSelected: Boolean,
    onClick: () -> Unit
) {
    val badgeText = when {
        ownedState == null -> null
        ownedState.isReachBondLimit -> "绊${ownedState.friendshipRank}满"
        else -> "绊${ownedState.friendshipRank}"
    }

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
                ServantFaceIcon(
                    servant = servant,
                    hosts = hostConfig,
                    size = 56.dp,
                    badgeText = badgeText,
                    isGrand = ownedState?.grandSvt == true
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
            }

            Text(
                text = servant.nameCn.ifBlank { servant.name },
                fontSize = 11.sp,
                lineHeight = 13.sp,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center,
                color = MaterialTheme.colorScheme.onSurface
            )

            Text(
                text = buildString {
                    append(classShortName(servant.classId))
                    append(" ★")
                    append(servant.rarity)
                    if (servant.collectionNo > 0) {
                        append(" #")
                        append(servant.collectionNo)
                    }
                },
                fontSize = 9.sp,
                lineHeight = 11.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                color = if (ownedState != null) {
                    MaterialTheme.colorScheme.primary
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                }
            )
        }
    }
}
