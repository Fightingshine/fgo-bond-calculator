package com.fgo.bond.app.ui.pickers

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.fgo.bond.core.model.CompactBondDataset
import com.fgo.bond.core.model.QuestInput
import com.fgo.bond.core.model.QuestMetadata
import com.fgo.bond.core.model.QuestMetadataLookupResult
import com.fgo.bond.core.model.QuestPhaseData
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun QuestPickerDialog(
    dataset: CompactBondDataset?,
    currentQuestInput: QuestInput?,
    currentResolved: QuestPhaseData?,
    lookupMetadata: suspend (Int) -> QuestMetadataLookupResult,
    onSelectQuestPhase: (questId: Int, phase: Int) -> Unit,
    onSelectCustomBond: (baseBond: Int, isUseGrandBoard: Boolean) -> Unit,
    onDismiss: () -> Unit
) {
    val coroutineScope = rememberCoroutineScope()

    var selectedTab by remember(currentQuestInput) {
        mutableIntStateOf(if (currentQuestInput is QuestInput.CustomBond) 1 else 0)
    }

    val initialQuestId = (currentQuestInput as? QuestInput.ResolvedQuest)?.questId
        ?: currentResolved?.id?.takeIf { it > 0 }

    var questIdInput by remember(initialQuestId) {
        mutableStateOf(initialQuestId?.toString() ?: "")
    }
    var searchKeyword by remember { mutableStateOf("") }

    var selectedMetadata by remember(initialQuestId, dataset, currentResolved) {
        mutableStateOf(
            when {
                initialQuestId != null && dataset?.questMetadata?.containsKey(initialQuestId) == true ->
                    dataset.questMetadata[initialQuestId]
                currentResolved != null && !currentResolved.isCustom && currentResolved.id > 0 ->
                    QuestMetadata(
                        id = currentResolved.id,
                        nameCn = currentResolved.nameCn,
                        warId = currentResolved.warId,
                        chapterNameCn = currentResolved.chapterNameCn,
                        type = currentResolved.type,
                        afterClear = currentResolved.afterClear,
                        phases = currentResolved.phases,
                        phasesNoBattle = currentResolved.phasesNoBattle,
                        openedAt = currentResolved.openedAt,
                        closedAt = currentResolved.closedAt,
                        logicEventId = currentResolved.logicEventId
                    )
                else -> null
            }
        )
    }
    var metadataFromRemote by remember { mutableStateOf(false) }
    var lookupLoading by remember { mutableStateOf(false) }
    var lookupError by remember { mutableStateOf<String?>(null) }
    var lookupSeq by remember { mutableIntStateOf(0) }

    var customBondInput by remember(currentQuestInput, currentResolved) {
        mutableStateOf(
            when (currentQuestInput) {
                is QuestInput.CustomBond -> currentQuestInput.baseBond.toString()
                else -> currentResolved?.bond?.toString() ?: "1000"
            }
        )
    }
    var customGrandBoard by remember(currentQuestInput, currentResolved) {
        mutableStateOf(
            when (currentQuestInput) {
                is QuestInput.CustomBond -> currentQuestInput.isUseGrandBoard
                else -> currentResolved?.isUseGrandBoard == true
            }
        )
    }

    fun triggerIdLookup(rawText: String = questIdInput) {
        val parsed = rawText.trim().toIntOrNull()
        if (parsed == null || parsed <= 0) {
            lookupError = "请输入有效的正整数关卡 ID（如 94137202）"
            return
        }
        val seq = ++lookupSeq
        lookupLoading = true
        lookupError = null
        coroutineScope.launch {
            val result = lookupMetadata(parsed)
            if (seq != lookupSeq) return@launch
            lookupLoading = false
            when (result) {
                is QuestMetadataLookupResult.Found -> {
                    selectedMetadata = result.metadata
                    metadataFromRemote = result.fromRemote
                    lookupError = null
                }
                QuestMetadataLookupResult.NotFound -> {
                    selectedMetadata = null
                    lookupError = "未找到关卡 ID：$parsed"
                }
                is QuestMetadataLookupResult.NetworkError -> {
                    lookupError = "查询失败：${result.message}"
                }
            }
        }
    }

    val localMatches = remember(dataset, searchKeyword) {
        val all = dataset?.questMetadata?.values ?: return@remember emptyList()
        val trimmed = searchKeyword.trim()
        if (trimmed.isEmpty()) {
            val featured = dataset.questMetadata[94137202]
            val rest = all.asSequence()
                .filter { it.id != 94137202 && it.phases.any { p -> p !in it.phasesNoBattle } }
                .sortedByDescending { it.id }
                .take(40)
                .toList()
            if (featured != null) listOf(featured) + rest else rest
        } else {
            val tokens = trimmed.split(Regex("\\s+")).filter { it.isNotBlank() }
            all.asSequence()
                .filter { meta ->
                    tokens.all { token ->
                        meta.id.toString().contains(token, ignoreCase = true) ||
                            meta.nameCn.contains(token, ignoreCase = true) ||
                            meta.chapterNameCn.contains(token, ignoreCase = true)
                    }
                }
                .sortedWith(
                    compareByDescending<QuestMetadata> { it.id.toString() == trimmed }
                        .thenByDescending { it.id }
                )
                .take(80)
                .toList()
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth(0.94f)
                .heightIn(min = 380.dp, max = 660.dp),
            shape = RoundedCornerShape(20.dp),
            tonalElevation = 6.dp
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                // Header
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 20.dp, end = 8.dp, top = 12.dp, bottom = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "选择关卡 / 羁绊",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.weight(1f)
                    )
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Default.Close, contentDescription = "关闭")
                    }
                }

                TabRow(selectedTabIndex = selectedTab) {
                    Tab(
                        selected = selectedTab == 0,
                        onClick = { selectedTab = 0 },
                        text = { Text("关卡 ID / 搜索") }
                    )
                    Tab(
                        selected = selectedTab == 1,
                        onClick = { selectedTab = 1 },
                        text = { Text("自定义基础羁绊") }
                    )
                }

                if (selectedTab == 0) {
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        // Direct Quest ID lookup row
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            OutlinedTextField(
                                value = questIdInput,
                                onValueChange = { input ->
                                    questIdInput = input.filter { it.isDigit() }
                                    lookupError = null
                                },
                                modifier = Modifier.weight(1f),
                                singleLine = true,
                                label = { Text("关卡 ID") },
                                placeholder = { Text("例如 94137202") },
                                trailingIcon = {
                                    if (questIdInput.isNotEmpty()) {
                                        IconButton(onClick = {
                                            questIdInput = ""
                                            lookupError = null
                                        }) {
                                            Icon(Icons.Default.Clear, contentDescription = "清除")
                                        }
                                    }
                                },
                                keyboardOptions = KeyboardOptions(
                                    keyboardType = KeyboardType.Number,
                                    imeAction = ImeAction.Search
                                ),
                                keyboardActions = KeyboardActions(onSearch = { triggerIdLookup() })
                            )
                            Button(
                                onClick = { triggerIdLookup() },
                                enabled = !lookupLoading && questIdInput.isNotBlank()
                            ) {
                                if (lookupLoading) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(16.dp),
                                        strokeWidth = 2.dp
                                    )
                                } else {
                                    Text("查询")
                                }
                            }
                        }

                        // Example ID quick helper
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text(
                                text = "常用：",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.align(Alignment.CenterVertically)
                            )
                            AssistChip(
                                onClick = {
                                    questIdInput = "94151247"
                                    triggerIdLookup("94151247")
                                },
                                label = { Text("94151247 冠位术") }
                            )
                            AssistChip(
                                onClick = {
                                    questIdInput = "94137202"
                                    triggerIdLookup("94137202")
                                },
                                label = { Text("94137202 月光") }
                            )
                            AssistChip(
                                onClick = {
                                    questIdInput = "4000801"
                                    triggerIdLookup("4000801")
                                },
                                label = { Text("4000801 冠位") }
                            )
                        }

                        if (!lookupError.isNullOrBlank()) {
                            Text(
                                text = lookupError.orEmpty(),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.error
                            )
                        }

                        // Selected quest metadata & phase selector card
                        val meta = selectedMetadata
                        if (meta != null) {
                            SelectedQuestPhaseCard(
                                metadata = meta,
                                fromRemote = metadataFromRemote,
                                currentQuestInput = currentQuestInput,
                                onPickPhase = { phase ->
                                    onSelectQuestPhase(meta.id, phase)
                                    onDismiss()
                                }
                            )
                        }

                        HorizontalDivider()

                        // Local keyword search
                        if (dataset != null && dataset.questMetadata.isNotEmpty()) {
                            OutlinedTextField(
                                value = searchKeyword,
                                onValueChange = { searchKeyword = it },
                                modifier = Modifier.fillMaxWidth(),
                                singleLine = true,
                                leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                                placeholder = { Text("按关卡名 / 章节名 / ID 搜索本地关卡") },
                                trailingIcon = {
                                    if (searchKeyword.isNotEmpty()) {
                                        IconButton(onClick = { searchKeyword = "" }) {
                                            Icon(Icons.Default.Clear, contentDescription = "清除搜索")
                                        }
                                    }
                                }
                            )

                            if (localMatches.isEmpty()) {
                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .fillMaxWidth(),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = "未找到匹配的本地关卡，可尝试上方直接输入关卡 ID 查询",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            } else {
                                LazyColumn(
                                    modifier = Modifier
                                        .weight(1f)
                                        .fillMaxWidth(),
                                    verticalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    items(localMatches, key = { it.id }) { item ->
                                        val isPicked = selectedMetadata?.id == item.id
                                        val battlePhaseCount = item.phases
                                            .ifEmpty { listOf(1) }
                                            .count { it !in item.phasesNoBattle }
                                        Surface(
                                            shape = RoundedCornerShape(10.dp),
                                            color = if (isPicked) {
                                                MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f)
                                            } else {
                                                MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f)
                                            },
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .clickable {
                                                    selectedMetadata = item
                                                    metadataFromRemote = false
                                                    questIdInput = item.id.toString()
                                                    lookupError = null
                                                }
                                        ) {
                                            Row(
                                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Column(modifier = Modifier.weight(1f)) {
                                                    Text(
                                                        text = item.nameCn.ifBlank { "关卡 ${item.id}" },
                                                        style = MaterialTheme.typography.bodyMedium,
                                                        fontWeight = FontWeight.Medium,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis
                                                    )
                                                    Text(
                                                        text = buildString {
                                                            if (item.chapterNameCn.isNotBlank()) {
                                                                append(item.chapterNameCn)
                                                                append(" · ")
                                                            }
                                                            append("ID ${item.id}")
                                                        },
                                                        style = MaterialTheme.typography.labelSmall,
                                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis
                                                    )
                                                }
                                                Text(
                                                    text = "${battlePhaseCount} 阶段",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = MaterialTheme.colorScheme.primary
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        } else {
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxWidth(),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = "本地关卡索引尚未加载，请先同步数据或直接输入关卡 ID 在线查询",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                } else {
                    // Tab 1: Custom Base Bond
                    val parsedCustomBond = customBondInput.trim().toIntOrNull()
                    val isCustomValid = parsedCustomBond != null && parsedCustomBond >= 0

                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxWidth()
                                .verticalScroll(rememberScrollState())
                                .padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(14.dp)
                        ) {
                            Text(
                                text = "自定义基础羁绊模式无需联网解析关卡阶段；将跳过活动被动、Campaign 与自动冠位布局。",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )

                            OutlinedTextField(
                                value = customBondInput,
                                onValueChange = { text ->
                                    customBondInput = text.filter { it.isDigit() }
                                },
                                modifier = Modifier.fillMaxWidth(),
                                singleLine = true,
                                label = { Text("基础羁绊值（非负整数）") },
                                placeholder = { Text("例如 1000 或 3164") },
                                isError = customBondInput.isNotEmpty() && !isCustomValid,
                                supportingText = {
                                    if (customBondInput.isNotEmpty() && !isCustomValid) {
                                        Text("请输入大于或等于 0 的有效整数")
                                    }
                                },
                                keyboardOptions = KeyboardOptions(
                                    keyboardType = KeyboardType.Number,
                                    imeAction = ImeAction.Done
                                )
                            )

                            // Preset base bond chips
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                listOf(815, 915, 1318, 1830, 3164).forEach { preset ->
                                    AssistChip(
                                        onClick = { customBondInput = preset.toString() },
                                        label = { Text(preset.toString()) }
                                    )
                                }
                            }

                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 14.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = "启用冠位盘（isUseGrandBoard）",
                                            style = MaterialTheme.typography.bodyMedium,
                                            fontWeight = FontWeight.Medium
                                        )
                                        Text(
                                            text = "开启后可在固定自有/助战槽手动勾选冠位并启用第 3 礼装位（equip3）",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    Spacer(Modifier.width(8.dp))
                                    Switch(
                                        checked = customGrandBoard,
                                        onCheckedChange = { customGrandBoard = it }
                                    )
                                }
                            }
                        }

                        HorizontalDivider()

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 12.dp),
                            horizontalArrangement = Arrangement.End
                        ) {
                            TextButton(onClick = onDismiss) {
                                Text("取消")
                            }
                            Spacer(Modifier.width(8.dp))
                            Button(
                                enabled = isCustomValid,
                                onClick = {
                                    val bond = parsedCustomBond ?: return@Button
                                    onSelectCustomBond(bond, customGrandBoard)
                                    onDismiss()
                                }
                            ) {
                                Text("应用自定义羁绊")
                            }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SelectedQuestPhaseCard(
    metadata: QuestMetadata,
    fromRemote: Boolean,
    currentQuestInput: QuestInput?,
    onPickPhase: (Int) -> Unit
) {
    val phases = metadata.phases.ifEmpty { listOf(1) }
    val noBattleSet = metadata.phasesNoBattle.toSet()

    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.25f),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = metadata.nameCn.ifBlank { "关卡 ${metadata.id}" },
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = buildString {
                            if (metadata.chapterNameCn.isNotBlank()) {
                                append(metadata.chapterNameCn)
                                append(" · ")
                            }
                            append("ID ${metadata.id}")
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Surface(
                    shape = RoundedCornerShape(6.dp),
                    color = MaterialTheme.colorScheme.secondaryContainer
                ) {
                    Text(
                        text = if (fromRemote) "在线查询" else "本地索引",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                    )
                }
            }

            Text(
                text = "点击选择关卡阶段：",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                phases.forEach { phase ->
                    val isNoBattle = phase in noBattleSet
                    val isSelected = (currentQuestInput as? QuestInput.ResolvedQuest)?.let {
                        it.questId == metadata.id && it.phase == phase
                    } == true
                    FilterChip(
                        selected = isSelected,
                        enabled = !isNoBattle,
                        onClick = { onPickPhase(phase) },
                        label = {
                            Text(if (isNoBattle) "阶段 $phase（无战斗）" else "阶段 $phase")
                        }
                    )
                }
            }

            if (phases.all { it in noBattleSet }) {
                Text(
                    text = "该关卡全部阶段均无战斗，无法用于羁绊求解",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.error
                )
            }
        }
    }
}
