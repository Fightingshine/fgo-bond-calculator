package com.fgo.bond.app.ui.pickers

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.FormatListBulleted
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FilterAlt
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.Replay
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.outlined.DoNotDisturbOn
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.fgo.bond.app.ui.components.ClassDiamondIcon
import com.fgo.bond.app.ui.components.CraftEssenceBorderedCard
import com.fgo.bond.app.ui.components.ServantBorderedCard
import com.fgo.bond.app.ui.components.classShortName
import com.fgo.bond.app.ui.theme.ChaldeaDivider
import com.fgo.bond.app.ui.theme.ChaldeaTealContainer
import com.fgo.bond.app.ui.theme.ChaldeaTealPrimary
import com.fgo.bond.core.model.CompactBondDataset
import com.fgo.bond.core.model.CraftEssenceData
import com.fgo.bond.core.model.HostConfig
import com.fgo.bond.core.model.OwnedServantState
import com.fgo.bond.core.model.ReleaseReference
import com.fgo.bond.core.model.ServantData
import com.fgo.bond.core.model.UserAccountProfile
import com.fgo.bond.core.rules.BondEffectExtractor
import com.fgo.bond.core.rules.BondReleaseRules
import kotlinx.coroutines.launch

private val ChaldeaSegmentBorder = Color(0xFFC8D0CD)

private val TOP_CLASS_BAR_IDS: List<Int> = listOf(
    0, 1, 2, 3, 4, 5, 6, 7, 9, 11, 23, 8, 10, 25, 28, 33
)

private val FILTER_CLASS_ROW_1: List<Int> = listOf(0, 1, 2, 3, 4, 5, 6, 7, 9)
private val FILTER_CLASS_ROW_2: List<Int> = listOf(11, 23, 8, 10, 25, 28, 33)

private val BOND_THRESHOLDS: List<Int> = listOf(5, 6, 9, 10, 15)
private val BEAST_CLASS_IDS: Set<Int> = setOf(29, 33, 34)

private enum class OwnedFilterMode {
    ALL, OWNED, UNOWNED;

    fun next(): OwnedFilterMode = when (this) {
        ALL -> OWNED
        OWNED -> UNOWNED
        UNOWNED -> ALL
    }
}

private enum class ServantSortKey(val label: String) {
    COLLECTION_NO("序号"),
    RARITY("星级"),
    BOND("羁绊")
}

private enum class BondComparator(val symbol: String) {
    LT("<"),
    GT(">"),
    EQ("=")
}

private fun normalizedClassFilterKey(classId: Int): Int = when (classId) {
    in BEAST_CLASS_IDS -> 33
    else -> classId
}

private fun servantMatchesTraitCe(
    dataset: CompactBondDataset,
    servant: ServantData,
    ce: CraftEssenceData
): Boolean {
    val allEffects = ce.mlbBondEffects.ifEmpty { ce.normalBondEffects }
    if (allEffects.isEmpty()) return false
    val traitEffects = allEffects
        .filter { it.targetOrAll.isNotEmpty() || it.targetPartial.isNotEmpty() }
        .ifEmpty { allEffects }
    val limits = BondReleaseRules.ascensionLimits(servant, releasedCostumes = null)
    if (limits.isEmpty()) {
        return traitEffects.any { eff -> BondEffectExtractor.targetMatches(eff, servant.baseTraits) }
    }
    return limits.any { limit ->
        val traits = BondReleaseRules.traits(
            dataset = dataset,
            svt = servant,
            limit = limit,
            eventId = 0,
            reference = ReleaseReference.JP
        )
        traitEffects.any { eff -> BondEffectExtractor.targetMatches(eff, traits) }
    }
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
    var useGrid by remember { mutableStateOf(true) }
    var ownedMode by remember { mutableStateOf(OwnedFilterMode.ALL) }
    var sortKey by remember { mutableStateOf(ServantSortKey.COLLECTION_NO) }
    var sortDescending by remember { mutableStateOf(true) }
    var selectedClasses by remember { mutableStateOf<Set<Int>>(emptySet()) }
    var selectedRarities by remember { mutableStateOf<Set<Int>>(emptySet()) }
    var bondComparator by remember { mutableStateOf(BondComparator.LT) }
    var selectedBondThreshold by remember { mutableStateOf<Int?>(null) }
    var bondNotFullOnly by remember { mutableStateOf(false) }
    var grandOnly by remember { mutableStateOf(false) }
    var selectedTraitCeIds by remember { mutableStateOf<Set<Int>>(emptySet()) }
    var traitCeMatchAll by remember { mutableStateOf(false) }

    var showSearchBar by remember { mutableStateOf(false) }
    var searchQuery by remember { mutableStateOf("") }
    var showFilterSheet by remember { mutableStateOf(false) }
    var selectedIds by remember(initialSelectedIds) { mutableStateOf(initialSelectedIds) }

    val allUserServants = remember(dataset) {
        dataset?.servants?.values?.filter { it.isUserSvt }.orEmpty()
    }
    val totalUserServants = allUserServants.size

    val grandCount = remember(account) {
        account?.ownedServants?.values?.count { it.owned && it.grandSvt } ?: 0
    }
    val reachBondLimitCount = remember(account, dataset) {
        account?.ownedServants?.values?.count {
            it.owned && it.isReachBondLimit && (dataset == null || dataset.servants[it.svtId]?.isUserSvt == true)
        } ?: 0
    }

    val traitBondCes = remember(dataset) {
        dataset?.craftEssences?.values
            ?.filter { it.hasTraitBondEffect && it.collectionNo > 0 }
            ?.sortedByDescending { it.collectionNo }
            .orEmpty()
    }

    val hasActiveFilter = ownedMode != OwnedFilterMode.ALL ||
        selectedClasses.isNotEmpty() ||
        selectedRarities.isNotEmpty() ||
        selectedBondThreshold != null ||
        bondNotFullOnly ||
        grandOnly ||
        selectedTraitCeIds.isNotEmpty() ||
        sortKey != ServantSortKey.COLLECTION_NO ||
        !sortDescending

    val resetAllFilters: () -> Unit = {
        ownedMode = OwnedFilterMode.ALL
        sortKey = ServantSortKey.COLLECTION_NO
        sortDescending = true
        selectedClasses = emptySet()
        selectedRarities = emptySet()
        bondComparator = BondComparator.LT
        selectedBondThreshold = null
        bondNotFullOnly = false
        grandOnly = false
        selectedTraitCeIds = emptySet()
        traitCeMatchAll = false
    }

    val filteredServants = remember(
        dataset,
        allUserServants,
        account,
        ownedMode,
        sortKey,
        sortDescending,
        selectedClasses,
        selectedRarities,
        bondComparator,
        selectedBondThreshold,
        bondNotFullOnly,
        grandOnly,
        selectedTraitCeIds,
        traitCeMatchAll,
        searchQuery
    ) {
        if (dataset == null) return@remember emptyList()
        val query = searchQuery.trim()
        val activeTraitCes = if (selectedTraitCeIds.isEmpty()) {
            emptyList()
        } else {
            selectedTraitCeIds.mapNotNull { dataset.craftEssences[it] }
        }

        val comparator: Comparator<ServantData> = when (sortKey) {
            ServantSortKey.COLLECTION_NO -> {
                if (sortDescending) {
                    compareByDescending<ServantData> { it.collectionNo > 0 }
                        .thenByDescending { it.collectionNo }
                        .thenBy { it.id }
                } else {
                    compareByDescending<ServantData> { it.collectionNo > 0 }
                        .thenBy { it.collectionNo }
                        .thenBy { it.id }
                }
            }
            ServantSortKey.RARITY -> {
                if (sortDescending) {
                    compareByDescending<ServantData> { it.rarity }
                        .thenByDescending { it.collectionNo }
                        .thenBy { it.id }
                } else {
                    compareBy<ServantData> { it.rarity }
                        .thenByDescending { it.collectionNo }
                        .thenBy { it.id }
                }
            }
            ServantSortKey.BOND -> {
                if (sortDescending) {
                    compareByDescending<ServantData> {
                        account?.ownedServants?.get(it.id)?.takeIf { o -> o.owned }?.friendshipRank ?: -1
                    }
                        .thenByDescending { it.collectionNo }
                        .thenBy { it.id }
                } else {
                    compareBy<ServantData> {
                        account?.ownedServants?.get(it.id)?.takeIf { o -> o.owned }?.friendshipRank ?: Int.MAX_VALUE
                    }
                        .thenByDescending { it.collectionNo }
                        .thenBy { it.id }
                }
            }
        }

        allUserServants.asSequence()
            .filter { svt ->
                val isOwned = account?.ownedServants?.get(svt.id)?.owned == true
                when (ownedMode) {
                    OwnedFilterMode.ALL -> true
                    OwnedFilterMode.OWNED -> isOwned
                    OwnedFilterMode.UNOWNED -> !isOwned
                }
            }
            .filter { svt ->
                if (!grandOnly) true
                else account?.ownedServants?.get(svt.id)?.let { it.owned && it.grandSvt } == true
            }
            .filter { svt ->
                selectedClasses.isEmpty() || normalizedClassFilterKey(svt.classId) in selectedClasses
            }
            .filter { svt ->
                selectedRarities.isEmpty() || svt.rarity in selectedRarities
            }
            .filter { svt ->
                val threshold = selectedBondThreshold ?: return@filter true
                val rank = account?.ownedServants?.get(svt.id)?.takeIf { it.owned }?.friendshipRank
                    ?: return@filter false
                when (bondComparator) {
                    BondComparator.LT -> rank < threshold
                    BondComparator.GT -> rank > threshold
                    BondComparator.EQ -> rank == threshold
                }
            }
            .filter { svt ->
                if (!bondNotFullOnly) true
                else account?.ownedServants?.get(svt.id)?.takeIf { it.owned }?.isReachBondLimit != true
            }
            .filter { svt ->
                if (activeTraitCes.isEmpty()) {
                    true
                } else if (traitCeMatchAll) {
                    activeTraitCes.all { ce -> servantMatchesTraitCe(dataset, svt, ce) }
                } else {
                    activeTraitCes.any { ce -> servantMatchesTraitCe(dataset, svt, ce) }
                }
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
            .sortedWith(comparator)
            .toList()
    }

    val classBarState = rememberLazyListState()
    val coroutineScope = rememberCoroutineScope()

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier.fillMaxSize(),
            color = MaterialTheme.colorScheme.background
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .imePadding()
            ) {
                // Chaldea compact Top App Bar
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(52.dp)
                        .padding(horizontal = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(onClick = onDismiss) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "返回",
                            tint = MaterialTheme.colorScheme.onSurface
                        )
                    }

                    Text(
                        text = title.ifBlank { "从者" },
                        fontSize = 20.sp,
                        fontWeight = FontWeight.Normal,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier
                            .weight(1f)
                            .padding(start = 4.dp, end = 4.dp)
                    )

                    // 3-state Owned cycle icon (⊖ / ♥ / ♡)
                    IconButton(
                        onClick = { ownedMode = ownedMode.next() },
                        modifier = Modifier.size(40.dp)
                    ) {
                        val (ownedIcon, ownedDesc) = when (ownedMode) {
                            OwnedFilterMode.ALL -> Icons.Outlined.DoNotDisturbOn to "所有从者"
                            OwnedFilterMode.OWNED -> Icons.Filled.Favorite to "仅持有从者"
                            OwnedFilterMode.UNOWNED -> Icons.Outlined.FavoriteBorder to "仅未持有从者"
                        }
                        Icon(
                            imageVector = ownedIcon,
                            contentDescription = ownedDesc,
                            tint = if (ownedMode == OwnedFilterMode.ALL) {
                                MaterialTheme.colorScheme.onSurface
                            } else {
                                ChaldeaTealPrimary
                            },
                            modifier = Modifier.size(23.dp)
                        )
                    }

                    // Filter funnel button -> opens Chaldea 筛选 sheet
                    IconButton(
                        onClick = { showFilterSheet = true },
                        modifier = Modifier.size(40.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Filled.FilterAlt,
                                contentDescription = "筛选",
                                tint = if (hasActiveFilter) {
                                    ChaldeaTealPrimary
                                } else {
                                    MaterialTheme.colorScheme.onSurface
                                },
                                modifier = Modifier.size(23.dp)
                            )
                            if (hasActiveFilter) {
                                Box(
                                    modifier = Modifier
                                        .align(Alignment.TopEnd)
                                        .size(7.dp)
                                        .clip(CircleShape)
                                        .background(ChaldeaTealPrimary)
                                )
                            }
                        }
                    }

                    // Search toggle icon
                    IconButton(
                        onClick = {
                            if (showSearchBar) {
                                searchQuery = ""
                                showSearchBar = false
                            } else {
                                showSearchBar = true
                            }
                        },
                        modifier = Modifier.size(40.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Search,
                            contentDescription = "搜索",
                            tint = if (showSearchBar || searchQuery.isNotBlank()) {
                                ChaldeaTealPrimary
                            } else {
                                MaterialTheme.colorScheme.onSurface
                            },
                            modifier = Modifier.size(23.dp)
                        )
                    }

                    // Multi-select confirm pill
                    if (multiSelect) {
                        Spacer(Modifier.width(2.dp))
                        Surface(
                            onClick = {
                                onMultiConfirm(selectedIds)
                                onDismiss()
                            },
                            shape = RoundedCornerShape(6.dp),
                            color = ChaldeaTealPrimary,
                            contentColor = Color.White,
                            modifier = Modifier.padding(end = 6.dp)
                        ) {
                            Text(
                                text = "确定(${selectedIds.size})",
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Medium,
                                maxLines = 1,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                            )
                        }
                    }
                }

                // Collapsible inline search bar
                AnimatedVisibility(visible = showSearchBar) {
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerLowest,
                        border = BorderStroke(1.dp, ChaldeaSegmentBorder),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 10.dp, vertical = 4.dp)
                            .height(40.dp)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(horizontal = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Search,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(Modifier.width(8.dp))
                            Box(
                                modifier = Modifier.weight(1f),
                                contentAlignment = Alignment.CenterStart
                            ) {
                                if (searchQuery.isEmpty()) {
                                    Text(
                                        text = "搜索中文名 / 日文名 / ID / 图鉴号",
                                        fontSize = 13.sp,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                BasicTextField(
                                    value = searchQuery,
                                    onValueChange = { searchQuery = it },
                                    singleLine = true,
                                    textStyle = TextStyle(
                                        fontSize = 14.sp,
                                        color = MaterialTheme.colorScheme.onSurface
                                    ),
                                    cursorBrush = SolidColor(ChaldeaTealPrimary),
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }
                            if (searchQuery.isNotEmpty()) {
                                IconButton(
                                    onClick = { searchQuery = "" },
                                    modifier = Modifier.size(28.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.Clear,
                                        contentDescription = "清除",
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                            }
                        }
                    }
                }

                // Horizontal official FGO diamond class icons strip
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 6.dp, end = 2.dp, top = 2.dp, bottom = 2.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    LazyRow(
                        state = classBarState,
                        modifier = Modifier.weight(1f),
                        horizontalArrangement = Arrangement.spacedBy(3.dp),
                        contentPadding = PaddingValues(horizontal = 2.dp)
                    ) {
                        items(TOP_CLASS_BAR_IDS, key = { "bar_cls_$it" }) { clsId ->
                            val isSelected = if (clsId == 0) {
                                selectedClasses.isEmpty()
                            } else {
                                clsId in selectedClasses
                            }
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(6.dp))
                                    .clickable {
                                        selectedClasses = when {
                                            clsId == 0 -> emptySet()
                                            clsId in selectedClasses -> selectedClasses - clsId
                                            else -> selectedClasses + clsId
                                        }
                                    }
                                    .padding(2.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                ClassDiamondIcon(
                                    classId = clsId,
                                    hosts = hostConfig,
                                    selected = isSelected,
                                    size = 33.dp
                                )
                            }
                        }
                    }

                    IconButton(
                        onClick = {
                            coroutineScope.launch {
                                val nextIndex = (classBarState.firstVisibleItemIndex + 5)
                                    .coerceAtMost(TOP_CLASS_BAR_IDS.lastIndex)
                                classBarState.animateScrollToItem(nextIndex)
                            }
                        },
                        modifier = Modifier.size(28.dp)
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                            contentDescription = "向右滚动职阶",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }

                // Centered count + subtle 1-tap Grand filter pill
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 8.dp, vertical = 3.dp),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "显示${filteredServants.size}/总计${totalUserServants}",
                        fontSize = 13.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    if (grandCount > 0) {
                        Spacer(Modifier.width(8.dp))
                        Surface(
                            onClick = { grandOnly = !grandOnly },
                            shape = RoundedCornerShape(12.dp),
                            color = if (grandOnly) ChaldeaTealPrimary else MaterialTheme.colorScheme.surfaceContainerLowest,
                            contentColor = if (grandOnly) Color.White else ChaldeaTealPrimary,
                            border = BorderStroke(
                                width = 1.dp,
                                color = if (grandOnly) ChaldeaTealPrimary else ChaldeaSegmentBorder
                            )
                        ) {
                            Text(
                                text = "仅冠位($grandCount)",
                                fontSize = 11.sp,
                                lineHeight = 13.sp,
                                fontWeight = if (grandOnly) FontWeight.SemiBold else FontWeight.Medium,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                            )
                        }
                    }
                    if (reachBondLimitCount > 0) {
                        Spacer(Modifier.width(6.dp))
                        Surface(
                            onClick = { bondNotFullOnly = !bondNotFullOnly },
                            shape = RoundedCornerShape(12.dp),
                            color = if (bondNotFullOnly) ChaldeaTealPrimary else MaterialTheme.colorScheme.surfaceContainerLowest,
                            contentColor = if (bondNotFullOnly) Color.White else ChaldeaTealPrimary,
                            border = BorderStroke(
                                width = 1.dp,
                                color = if (bondNotFullOnly) ChaldeaTealPrimary else ChaldeaSegmentBorder
                            )
                        ) {
                            Text(
                                text = "排除满绊($reachBondLimitCount)",
                                fontSize = 11.sp,
                                lineHeight = 13.sp,
                                fontWeight = if (bondNotFullOnly) FontWeight.SemiBold else FontWeight.Medium,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                            )
                        }
                    }
                    if (multiSelect && selectedIds.isNotEmpty()) {
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = "清空已选",
                            fontSize = 12.sp,
                            color = ChaldeaTealPrimary,
                            fontWeight = FontWeight.Medium,
                            modifier = Modifier
                                .clip(RoundedCornerShape(4.dp))
                                .clickable { selectedIds = emptySet() }
                                .padding(horizontal = 4.dp, vertical = 2.dp)
                        )
                    }
                }

                // Main content: 5-column edge-to-edge card grid or compact list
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
                                        resetAllFilters()
                                    }
                                ) {
                                    Text("重置筛选", color = ChaldeaTealPrimary)
                                }
                            }
                        }
                    }
                    useGrid -> {
                        LazyVerticalGrid(
                            columns = GridCells.Fixed(5),
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxWidth(),
                            contentPadding = PaddingValues(horizontal = 6.dp, vertical = 4.dp),
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            items(filteredServants, key = { it.id }) { svt ->
                                val owned = account?.ownedServants?.get(svt.id)
                                val isOwned = owned?.owned == true
                                val isGrand = isOwned && owned?.grandSvt == true
                                val isSelected = svt.id in selectedIds
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(4.dp))
                                        .then(
                                            if (isSelected) {
                                                Modifier.border(
                                                    width = 2.dp,
                                                    color = ChaldeaTealPrimary,
                                                    shape = RoundedCornerShape(4.dp)
                                                )
                                            } else {
                                                Modifier
                                            }
                                        )
                                        .clickable {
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
                                ) {
                                    ServantBorderedCard(
                                        servant = svt,
                                        hosts = hostConfig,
                                        modifier = Modifier.fillMaxWidth(),
                                        isGrand = isGrand,
                                        badgeText = if (multiSelect && isSelected) "✓" else null,
                                        overlayText = if (owned != null && owned.owned) {
                                            if (owned.isReachBondLimit) "绊${owned.friendshipRank}满" else "绊${owned.friendshipRank}"
                                        } else {
                                            null
                                        }
                                    )
                                }
                            }
                        }
                    }
                    else -> {
                        LazyColumn(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxWidth()
                                .background(MaterialTheme.colorScheme.surfaceContainerLowest),
                            contentPadding = PaddingValues(vertical = 2.dp)
                        ) {
                            items(filteredServants, key = { it.id }) { svt ->
                                val owned = account?.ownedServants?.get(svt.id)?.takeIf { it.owned }
                                val isGrand = owned?.grandSvt == true
                                val isSelected = svt.id in selectedIds
                                ServantListTile(
                                    servant = svt,
                                    ownedState = owned,
                                    hostConfig = hostConfig,
                                    isGrand = isGrand,
                                    multiSelect = multiSelect,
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
                                HorizontalDivider(
                                    color = ChaldeaDivider,
                                    thickness = 0.5.dp,
                                    modifier = Modifier.padding(start = 66.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    if (showFilterSheet) {
        ServantFilterBottomSheet(
            hostConfig = hostConfig,
            accountAvailable = account != null,
            grandCount = grandCount,
            reachBondLimitCount = reachBondLimitCount,
            useGrid = useGrid,
            ownedMode = ownedMode,
            sortKey = sortKey,
            sortDescending = sortDescending,
            selectedClasses = selectedClasses,
            selectedRarities = selectedRarities,
            bondComparator = bondComparator,
            selectedBondThreshold = selectedBondThreshold,
            bondNotFullOnly = bondNotFullOnly,
            grandOnly = grandOnly,
            traitBondCes = traitBondCes,
            selectedTraitCeIds = selectedTraitCeIds,
            traitCeMatchAll = traitCeMatchAll,
            onUseGridChange = { useGrid = it },
            onOwnedModeChange = { ownedMode = it },
            onSortClick = { clickedKey ->
                if (sortKey == clickedKey) {
                    sortDescending = !sortDescending
                } else {
                    sortKey = clickedKey
                    sortDescending = true
                }
            },
            onToggleClass = { clsId ->
                selectedClasses = when {
                    clsId == 0 -> emptySet()
                    clsId in selectedClasses -> selectedClasses - clsId
                    else -> selectedClasses + clsId
                }
            },
            onToggleRarity = { rarity ->
                selectedRarities = if (rarity in selectedRarities) {
                    selectedRarities - rarity
                } else {
                    selectedRarities + rarity
                }
            },
            onBondComparatorChange = { bondComparator = it },
            onToggleBondThreshold = { threshold ->
                selectedBondThreshold = if (selectedBondThreshold == threshold) null else threshold
            },
            onToggleBondNotFullOnly = { bondNotFullOnly = !bondNotFullOnly },
            onToggleGrandOnly = { grandOnly = !grandOnly },
            onToggleTraitCe = { ceId ->
                selectedTraitCeIds = if (ceId in selectedTraitCeIds) {
                    selectedTraitCeIds - ceId
                } else {
                    selectedTraitCeIds + ceId
                }
            },
            onTraitCeMatchAllChange = { traitCeMatchAll = it },
            onReset = resetAllFilters,
            onDismiss = { showFilterSheet = false }
        )
    }
}

@Composable
private fun ServantListTile(
    servant: ServantData,
    ownedState: OwnedServantState?,
    hostConfig: HostConfig,
    isGrand: Boolean,
    multiSelect: Boolean,
    isSelected: Boolean,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(
                if (isSelected) ChaldeaTealContainer.copy(alpha = 0.45f)
                else Color.Transparent
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        ServantBorderedCard(
            servant = servant,
            hosts = hostConfig,
            modifier = Modifier.width(44.dp),
            isGrand = isGrand
        )
        Spacer(Modifier.width(10.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = servant.nameCn.ifBlank { servant.name },
                fontSize = 15.sp,
                fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = buildString {
                    if (servant.collectionNo > 0) {
                        append("#")
                        append(servant.collectionNo)
                        append(" · ")
                    }
                    append(classShortName(servant.classId))
                    append(" · ★")
                    append(servant.rarity)
                    append(" · C")
                    append(servant.cost)
                },
                fontSize = 12.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        Spacer(Modifier.width(8.dp))
        if (ownedState != null) {
            Column(horizontalAlignment = Alignment.End) {
                Text(
                    text = if (ownedState.isReachBondLimit) {
                        "绊${ownedState.friendshipRank}/${ownedState.maxFriendshipRank} 满"
                    } else {
                        "绊${ownedState.friendshipRank}/${ownedState.maxFriendshipRank}"
                    },
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = if (ownedState.isReachBondLimit) MaterialTheme.colorScheme.error else ChaldeaTealPrimary
                )
            }
        }
        if (multiSelect) {
            Spacer(Modifier.width(4.dp))
            Checkbox(
                checked = isSelected,
                onCheckedChange = null,
                colors = CheckboxDefaults.colors(checkedColor = ChaldeaTealPrimary)
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ServantFilterBottomSheet(
    hostConfig: HostConfig,
    accountAvailable: Boolean,
    grandCount: Int,
    reachBondLimitCount: Int,
    useGrid: Boolean,
    ownedMode: OwnedFilterMode,
    sortKey: ServantSortKey,
    sortDescending: Boolean,
    selectedClasses: Set<Int>,
    selectedRarities: Set<Int>,
    bondComparator: BondComparator,
    selectedBondThreshold: Int?,
    bondNotFullOnly: Boolean,
    grandOnly: Boolean,
    traitBondCes: List<CraftEssenceData>,
    selectedTraitCeIds: Set<Int>,
    traitCeMatchAll: Boolean,
    onUseGridChange: (Boolean) -> Unit,
    onOwnedModeChange: (OwnedFilterMode) -> Unit,
    onSortClick: (ServantSortKey) -> Unit,
    onToggleClass: (Int) -> Unit,
    onToggleRarity: (Int) -> Unit,
    onBondComparatorChange: (BondComparator) -> Unit,
    onToggleBondThreshold: (Int) -> Unit,
    onToggleBondNotFullOnly: () -> Unit,
    onToggleGrandOnly: () -> Unit,
    onToggleTraitCe: (Int) -> Unit,
    onTraitCeMatchAllChange: (Boolean) -> Unit,
    onReset: () -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        dragHandle = null,
        containerColor = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(topStart = 12.dp, topEnd = 12.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
        ) {
            // Sheet header: ← | 筛选 | ↺
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(50.dp)
                    .padding(horizontal = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onDismiss) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = "返回",
                        tint = MaterialTheme.colorScheme.onSurface
                    )
                }
                Text(
                    text = "筛选",
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Medium,
                    color = MaterialTheme.colorScheme.onSurface,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.weight(1f)
                )
                IconButton(onClick = onReset) {
                    Icon(
                        imageVector = Icons.Filled.Replay,
                        contentDescription = "重置筛选",
                        tint = MaterialTheme.colorScheme.onSurface
                    )
                }
            }

            HorizontalDivider(color = ChaldeaDivider, thickness = 0.8.dp)

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                // 1. 显示 (List/Grid toggle + 所有|持有|其他 3-way segmented bar)
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    FilterSectionLabel("显示")
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        // Left 2-way list/grid toggle
                        ChaldeaSegmentedContainer(modifier = Modifier.width(102.dp)) {
                            ChaldeaSegmentedIconCell(
                                icon = Icons.AutoMirrored.Filled.FormatListBulleted,
                                contentDescription = "列表模式",
                                selected = !useGrid,
                                onClick = { onUseGridChange(false) },
                                modifier = Modifier.weight(1f)
                            )
                            ChaldeaSegmentVerticalDivider()
                            ChaldeaSegmentedIconCell(
                                icon = Icons.Filled.GridView,
                                contentDescription = "网格模式",
                                selected = useGrid,
                                onClick = { onUseGridChange(true) },
                                modifier = Modifier.weight(1f)
                            )
                        }

                        // Right 3-way owned segmented bar
                        ChaldeaSegmentedContainer(modifier = Modifier.weight(1f)) {
                            ChaldeaSegmentedIconTextCell(
                                icon = Icons.Outlined.DoNotDisturbOn,
                                label = "所有",
                                selected = ownedMode == OwnedFilterMode.ALL,
                                onClick = { onOwnedModeChange(OwnedFilterMode.ALL) },
                                modifier = Modifier.weight(1f)
                            )
                            ChaldeaSegmentVerticalDivider()
                            ChaldeaSegmentedIconTextCell(
                                icon = Icons.Filled.Favorite,
                                label = "持有",
                                selected = ownedMode == OwnedFilterMode.OWNED,
                                onClick = { onOwnedModeChange(OwnedFilterMode.OWNED) },
                                modifier = Modifier.weight(1f)
                            )
                            ChaldeaSegmentVerticalDivider()
                            ChaldeaSegmentedIconTextCell(
                                icon = Icons.Outlined.FavoriteBorder,
                                label = "其他",
                                selected = ownedMode == OwnedFilterMode.UNOWNED,
                                onClick = { onOwnedModeChange(OwnedFilterMode.UNOWNED) },
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }

                // 2. 排序 (序号 ↓/↑ | 星级 ↓/↑ | 羁绊 ↓/↑)
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    FilterSectionLabel("排序")
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        ServantSortKey.entries.forEach { key ->
                            val isActive = sortKey == key
                            Column(
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(4.dp))
                                    .clickable { onSortClick(key) }
                                    .padding(top = 4.dp)
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 2.dp, vertical = 4.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = key.label,
                                        fontSize = 15.sp,
                                        fontWeight = if (isActive) FontWeight.Medium else FontWeight.Normal,
                                        color = if (isActive) {
                                            ChaldeaTealPrimary
                                        } else {
                                            MaterialTheme.colorScheme.onSurface
                                        }
                                    )
                                    Icon(
                                        imageVector = if (isActive && !sortDescending) {
                                            Icons.Filled.ArrowUpward
                                        } else {
                                            Icons.Filled.ArrowDownward
                                        },
                                        contentDescription = if (isActive && !sortDescending) "升序" else "降序",
                                        tint = if (isActive) {
                                            ChaldeaTealPrimary
                                        } else {
                                            MaterialTheme.colorScheme.onSurfaceVariant
                                        },
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                                HorizontalDivider(
                                    thickness = if (isActive) 1.6.dp else 0.8.dp,
                                    color = if (isActive) ChaldeaTealPrimary else ChaldeaDivider
                                )
                            }
                        }
                    }
                }

                // 3. 职阶 (2 crisp rows of official diamond icons)
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    FilterSectionLabel("职阶")
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        FILTER_CLASS_ROW_1.forEach { clsId ->
                            val isSelected = if (clsId == 0) {
                                selectedClasses.isEmpty()
                            } else {
                                clsId in selectedClasses
                            }
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(6.dp))
                                    .clickable { onToggleClass(clsId) }
                                    .padding(vertical = 2.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                ClassDiamondIcon(
                                    classId = clsId,
                                    hosts = hostConfig,
                                    selected = isSelected,
                                    size = 34.dp
                                )
                            }
                        }
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        FILTER_CLASS_ROW_2.forEach { clsId ->
                            val isSelected = clsId in selectedClasses
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(6.dp))
                                    .clickable { onToggleClass(clsId) }
                                    .padding(vertical = 2.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                ClassDiamondIcon(
                                    classId = clsId,
                                    hosts = hostConfig,
                                    selected = isSelected,
                                    size = 34.dp
                                )
                            }
                        }
                        repeat(FILTER_CLASS_ROW_1.size - FILTER_CLASS_ROW_2.size) {
                            Spacer(modifier = Modifier.weight(1f))
                        }
                    }
                }

                // 4. 星级 (0☆ .. 5☆ rectangular outlined buttons)
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    FilterSectionLabel("星级")
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        (0..5).forEach { rarity ->
                            val isSelected = rarity in selectedRarities
                            ChaldeaOutlineToggleButton(
                                text = "${rarity}☆",
                                selected = isSelected,
                                onClick = { onToggleRarity(rarity) },
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }

                // 5. 羁绊 (< | > | = segmented comparator + 5 | 6 | 9 | 10 | 15)
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        FilterSectionLabel("羁绊")
                        if (!accountAvailable) {
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = "(未导入账号)",
                                fontSize = 11.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Spacer(Modifier.weight(1f))
                        if (selectedBondThreshold != null) {
                            Text(
                                text = "${bondComparator.symbol} $selectedBondThreshold",
                                fontSize = 12.sp,
                                color = ChaldeaTealPrimary,
                                fontWeight = FontWeight.Medium
                            )
                        }
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        ChaldeaSegmentedContainer(modifier = Modifier.weight(3f)) {
                            BondComparator.entries.forEachIndexed { idx, comp ->
                                if (idx > 0) ChaldeaSegmentVerticalDivider()
                                ChaldeaSegmentedTextCell(
                                    label = comp.symbol,
                                    selected = bondComparator == comp,
                                    onClick = { onBondComparatorChange(comp) },
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }

                        ChaldeaSegmentedContainer(modifier = Modifier.weight(5f)) {
                            BOND_THRESHOLDS.forEachIndexed { idx, threshold ->
                                if (idx > 0) ChaldeaSegmentVerticalDivider()
                                ChaldeaSegmentedTextCell(
                                    label = threshold.toString(),
                                    selected = selectedBondThreshold == threshold,
                                    onClick = { onToggleBondThreshold(threshold) },
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }
                    }
                    ChaldeaOutlineToggleButton(
                        text = if (accountAvailable) "排除已满羁绊 ($reachBondLimitCount)" else "排除已满羁绊",
                        selected = bondNotFullOnly,
                        onClick = onToggleBondNotFullOnly,
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                // 6. 冠位 (仅冠位 toggle button)
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    FilterSectionLabel("冠位")
                    Row(modifier = Modifier.fillMaxWidth()) {
                        ChaldeaOutlineToggleButton(
                            text = "仅冠位 ($grandCount)",
                            selected = grandOnly,
                            onClick = onToggleGrandOnly,
                            modifier = Modifier.width(136.dp)
                        )
                    }
                }

                // 7. 羁绊加成 (Trait bond CE _bordered.png icons + 全 checkbox)
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        FilterSectionLabel("羁绊加成")
                        if (selectedTraitCeIds.isNotEmpty()) {
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = "已选${selectedTraitCeIds.size}",
                                fontSize = 12.sp,
                                color = ChaldeaTealPrimary,
                                fontWeight = FontWeight.Medium
                            )
                        }
                        Spacer(Modifier.weight(1f))
                        Row(
                            modifier = Modifier
                                .clip(RoundedCornerShape(4.dp))
                                .clickable { onTraitCeMatchAllChange(!traitCeMatchAll) }
                                .padding(horizontal = 4.dp, vertical = 2.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(18.dp)
                                    .clip(RoundedCornerShape(3.dp))
                                    .background(
                                        if (traitCeMatchAll) ChaldeaTealPrimary
                                        else Color.Transparent
                                    )
                                    .border(
                                        width = 1.5.dp,
                                        color = if (traitCeMatchAll) {
                                            ChaldeaTealPrimary
                                        } else {
                                            MaterialTheme.colorScheme.outline
                                        },
                                        shape = RoundedCornerShape(3.dp)
                                    ),
                                contentAlignment = Alignment.Center
                            ) {
                                if (traitCeMatchAll) {
                                    Icon(
                                        imageVector = Icons.Filled.Check,
                                        contentDescription = "全部满足",
                                        tint = Color.White,
                                        modifier = Modifier.size(13.dp)
                                    )
                                }
                            }
                            Text(
                                text = "全",
                                fontSize = 14.sp,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }

                    if (traitBondCes.isEmpty()) {
                        Text(
                            text = "暂无特性羁绊加成礼装数据",
                            fontSize = 12.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    } else {
                        LazyRow(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            contentPadding = PaddingValues(vertical = 2.dp)
                        ) {
                            items(traitBondCes, key = { "trait_ce_${it.id}" }) { ce ->
                                val isSelected = ce.id in selectedTraitCeIds
                                Box(
                                    modifier = Modifier
                                        .width(50.dp)
                                        .clip(RoundedCornerShape(4.dp))
                                        .border(
                                            width = if (isSelected) 2.dp else 0.8.dp,
                                            color = if (isSelected) ChaldeaTealPrimary else ChaldeaSegmentBorder,
                                            shape = RoundedCornerShape(4.dp)
                                        )
                                        .clickable { onToggleTraitCe(ce.id) }
                                ) {
                                    CraftEssenceBorderedCard(
                                        ce = ce,
                                        hosts = hostConfig,
                                        modifier = Modifier.fillMaxWidth(),
                                        limitBreak = true,
                                        badgeText = if (isSelected) "✓" else null
                                    )
                                }
                            }
                        }
                        if (selectedTraitCeIds.isNotEmpty()) {
                            val selectedNames = traitBondCes
                                .filter { it.id in selectedTraitCeIds }
                                .joinToString("、") { it.nameCn.ifBlank { it.name } }
                            if (selectedNames.isNotEmpty()) {
                                Text(
                                    text = selectedNames,
                                    fontSize = 11.sp,
                                    lineHeight = 14.sp,
                                    color = ChaldeaTealPrimary,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }

                Spacer(Modifier.height(6.dp))
            }
        }
    }
}

@Composable
private fun FilterSectionLabel(text: String) {
    Text(
        text = text,
        fontSize = 14.sp,
        fontWeight = FontWeight.Normal,
        color = MaterialTheme.colorScheme.onSurface
    )
}

@Composable
private fun ChaldeaSegmentedContainer(
    modifier: Modifier = Modifier,
    content: @Composable RowScope.() -> Unit
) {
    val shape = RoundedCornerShape(4.dp)
    Row(
        modifier = modifier
            .height(38.dp)
            .clip(shape)
            .background(MaterialTheme.colorScheme.surfaceContainerLowest)
            .border(1.dp, ChaldeaSegmentBorder, shape),
        verticalAlignment = Alignment.CenterVertically,
        content = content
    )
}

@Composable
private fun ChaldeaSegmentVerticalDivider() {
    Box(
        modifier = Modifier
            .fillMaxHeight()
            .width(1.dp)
            .background(ChaldeaSegmentBorder)
    )
}

@Composable
private fun ChaldeaSegmentedIconCell(
    icon: ImageVector,
    contentDescription: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .fillMaxHeight()
            .background(if (selected) ChaldeaTealPrimary else Color.Transparent)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = if (selected) Color.White else MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.size(20.dp)
        )
    }
}

@Composable
private fun ChaldeaSegmentedIconTextCell(
    icon: ImageVector,
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .fillMaxHeight()
            .background(if (selected) ChaldeaTealPrimary else Color.Transparent)
            .clickable(onClick = onClick)
            .padding(horizontal = 4.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = if (selected) Color.White else MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.size(16.dp)
        )
        Spacer(Modifier.width(3.dp))
        Text(
            text = label,
            fontSize = 13.sp,
            fontWeight = if (selected) FontWeight.Medium else FontWeight.Normal,
            color = if (selected) Color.White else MaterialTheme.colorScheme.onSurface,
            maxLines = 1
        )
    }
}

@Composable
private fun ChaldeaSegmentedTextCell(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .fillMaxHeight()
            .background(if (selected) ChaldeaTealPrimary else Color.Transparent)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            fontSize = 14.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            color = if (selected) Color.White else MaterialTheme.colorScheme.onSurface,
            maxLines = 1
        )
    }
}

@Composable
private fun ChaldeaOutlineToggleButton(
    text: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val shape = RoundedCornerShape(4.dp)
    Box(
        modifier = modifier
            .height(38.dp)
            .clip(shape)
            .background(
                if (selected) ChaldeaTealPrimary
                else MaterialTheme.colorScheme.surfaceContainerLowest
            )
            .border(
                width = 1.dp,
                color = if (selected) ChaldeaTealPrimary else ChaldeaSegmentBorder,
                shape = shape
            )
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = text,
            fontSize = 14.sp,
            fontWeight = if (selected) FontWeight.Medium else FontWeight.Normal,
            color = if (selected) Color.White else MaterialTheme.colorScheme.onSurface,
            maxLines = 1
        )
    }
}
