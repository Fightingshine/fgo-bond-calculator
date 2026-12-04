package com.fgo.bond.app.ui.sync

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.fgo.bond.app.state.MainActions
import com.fgo.bond.app.state.MainUiState
import com.fgo.bond.app.ui.theme.ChaldeaGold
import com.fgo.bond.app.ui.theme.ChaldeaTeal
import com.fgo.bond.core.model.CompactBondDataset
import com.fgo.bond.core.model.DatasetSyncProgress
import com.fgo.bond.core.model.HostConfig
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DataSyncScreen(
    state: MainUiState,
    actions: MainActions,
    onBack: () -> Unit
) {
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("游戏数据更新") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "返回"
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface
                )
            )
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            LocalDatasetStatusCard(dataset = state.dataset)

            SyncControlAndProgressCard(
                isSyncing = state.isSyncing,
                progress = state.syncProgress,
                clearCacheMessage = state.clearCacheMessage,
                onIncrementalSync = { actions.startSync(forceFull = false) },
                onForceFullSync = { actions.startSync(forceFull = true) },
                onCancelSync = actions::cancelSync,
                onClearRawCache = actions::clearRawCache
            )

            HostConfigCard(
                hostConfig = state.hostConfig,
                enabled = !state.isSyncing,
                onSave = actions::updateHostConfig,
                onReset = actions::resetHostConfig
            )

            Spacer(modifier = Modifier.height(16.dp))
        }
    }
}

@Composable
private fun LocalDatasetStatusCard(dataset: CompactBondDataset?) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = if (dataset != null) Icons.Filled.CheckCircle else Icons.Filled.Info,
                    contentDescription = null,
                    tint = if (dataset != null) ChaldeaTeal else MaterialTheme.colorScheme.primary
                )
                Text(
                    text = "本地数据状态",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold
                )
            }

            if (dataset == null) {
                Surface(
                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f),
                    shape = RoundedCornerShape(8.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            text = "尚未下载本地基础数据",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = "首次使用请点击下方「增量检查更新」，应用将默认从 Chaldea 国内镜像源直连下载并流式编译国服基础数据。",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            } else {
                Surface(
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                    shape = RoundedCornerShape(8.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(10.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            text = "当前版本 UTC：${dataset.version.utc.ifBlank { "未知" }}",
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = "时间戳：${formatTimestamp(dataset.version.timestamp)}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                DatasetStatGrid(
                    items = listOf(
                        "从者数" to "${dataset.servants.size}",
                        "礼装数" to "${dataset.craftEssences.size}",
                        "关卡元数据数" to "${dataset.questMetadata.size}",
                        "内置完整关卡阶段数" to "${dataset.questPhases.size}",
                        "活动数" to "${dataset.events.size}"
                    )
                )
            }
        }
    }
}

@Composable
private fun SyncControlAndProgressCard(
    isSyncing: Boolean,
    progress: DatasetSyncProgress?,
    clearCacheMessage: String?,
    onIncrementalSync: () -> Unit,
    onForceFullSync: () -> Unit,
    onCancelSync: () -> Unit,
    onClearRawCache: () -> Unit
) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Filled.CloudDownload,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary
                )
                Text(
                    text = "同步操作与进度",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold
                )
            }

            if (isSyncing) {
                Button(
                    onClick = onCancelSync,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError
                    ),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(
                        imageVector = Icons.Filled.Stop,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("取消同步")
                }
            } else {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Button(
                        onClick = onIncrementalSync,
                        modifier = Modifier.weight(1f),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 10.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Sync,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("增量检查更新")
                    }
                    OutlinedButton(
                        onClick = onForceFullSync,
                        modifier = Modifier.weight(1f),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 10.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Refresh,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("强制全量重编译")
                    }
                }
            }

            SyncProgressBanner(isSyncing = isSyncing, progress = progress)

            HorizontalDivider(modifier = Modifier.padding(vertical = 2.dp))

            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = "原始分片缓存",
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium
                )
                Text(
                    text = "清理已下载的原始 JSON 分片缓存以释放空间（不影响当前已编译快照）",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                OutlinedButton(
                    onClick = onClearRawCache,
                    modifier = Modifier.fillMaxWidth(),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp)
                ) {
                    Icon(
                        imageVector = Icons.Filled.DeleteSweep,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("清理原始分片缓存")
                }
            }

            if (!clearCacheMessage.isNullOrBlank()) {
                val isBusy = clearCacheMessage.contains("BUSY", ignoreCase = true) ||
                    clearCacheMessage.contains("同步中") ||
                    clearCacheMessage.contains("占用")
                Surface(
                    color = if (isBusy) ChaldeaGold.copy(alpha = 0.16f)
                    else MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.5f),
                    border = if (isBusy) BorderStroke(1.dp, ChaldeaGold.copy(alpha = 0.6f)) else null,
                    shape = RoundedCornerShape(8.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = clearCacheMessage,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun SyncProgressBanner(
    isSyncing: Boolean,
    progress: DatasetSyncProgress?
) {
    if (progress == null && !isSyncing) return

    when (progress) {
        null -> {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = "正在准备数据同步任务...",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.primary
                )
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
            }
        }

        DatasetSyncProgress.CheckingVersion -> {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = "正在检查远端数据版本清单 (version.json)...",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.primary
                )
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
            }
        }

        is DatasetSyncProgress.Downloading -> {
            val total = progress.total
            val done = progress.completed
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "正在下载游戏数据分片...",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Text(
                        text = if (total > 0) "$done / $total" else "$done",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
                if (total > 0) {
                    val fraction = (done.toFloat() / total.toFloat()).coerceIn(0f, 1f)
                    LinearProgressIndicator(
                        progress = { fraction },
                        modifier = Modifier.fillMaxWidth()
                    )
                } else {
                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                }
            }
        }

        DatasetSyncProgress.Compiling -> {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = "正在流式编译紧凑数据集并校验快照...",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.primary
                )
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
            }
        }

        is DatasetSyncProgress.Completed -> {
            Surface(
                color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.55f),
                shape = RoundedCornerShape(8.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(10.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Filled.CheckCircle,
                        contentDescription = null,
                        tint = ChaldeaTeal,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = if (progress.changed) {
                            val versionText = progress.dataset.version.utc.ifBlank {
                                progress.dataset.version.timestamp.toString()
                            }
                            "同步完成，已更新至最新版本（$versionText）"
                        } else {
                            "检查完成，当前本地数据已是最新版本"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
            }
        }

        DatasetSyncProgress.AlreadyRunning -> {
            Surface(
                color = ChaldeaGold.copy(alpha = 0.16f),
                shape = RoundedCornerShape(8.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(10.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Filled.Info,
                        contentDescription = null,
                        tint = ChaldeaGold,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = "已有同步任务正在运行中，请等待当前同步完成或先取消",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
            }
        }

        is DatasetSyncProgress.Error -> {
            Surface(
                color = MaterialTheme.colorScheme.errorContainer,
                shape = RoundedCornerShape(8.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(10.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.Top
                ) {
                    Icon(
                        imageVector = Icons.Filled.ErrorOutline,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onErrorContainer,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = "同步失败：${progress.message}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onErrorContainer
                    )
                }
            }
        }
    }
}

@Composable
private fun HostConfigCard(
    hostConfig: HostConfig,
    enabled: Boolean,
    onSave: (HostConfig) -> Unit,
    onReset: () -> Unit
) {
    var expanded by rememberSaveable { mutableStateOf(false) }

    var dataPrimary by remember(hostConfig) { mutableStateOf(hostConfig.dataPrimary) }
    var dataFallback by remember(hostConfig) { mutableStateOf(hostConfig.dataFallback) }
    var atlasApiPrimary by remember(hostConfig) { mutableStateOf(hostConfig.atlasApiPrimary) }
    var atlasApiFallback by remember(hostConfig) { mutableStateOf(hostConfig.atlasApiFallback) }
    var atlasAssetPrimary by remember(hostConfig) { mutableStateOf(hostConfig.atlasAssetPrimary) }
    var atlasAssetFallback by remember(hostConfig) { mutableStateOf(hostConfig.atlasAssetFallback) }
    var validationError by remember(hostConfig) { mutableStateOf<String?>(null) }

    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { expanded = !expanded }
                    .padding(14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .padding(end = 8.dp)
                ) {
                    Text(
                        text = "国内源与镜像 Host 配置",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = "主数据源：${hostConfig.dataPrimary}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Icon(
                    imageVector = if (expanded) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
                    contentDescription = if (expanded) "折叠配置" else "展开配置"
                )
            }

            AnimatedVisibility(visible = expanded) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 14.dp, end = 14.dp, bottom = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    HorizontalDivider()

                    Text(
                        text = "默认配置国内镜像直连并自动回退国际源；如需自建反代，请填写完整 http:// 或 https:// 地址。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    HostUrlField(
                        label = "主静态数据源 (dataPrimary)",
                        value = dataPrimary,
                        enabled = enabled,
                        onValueChange = {
                            dataPrimary = it
                            validationError = null
                        }
                    )
                    HostUrlField(
                        label = "备用静态数据源 (dataFallback)",
                        value = dataFallback,
                        enabled = enabled,
                        onValueChange = {
                            dataFallback = it
                            validationError = null
                        }
                    )
                    HostUrlField(
                        label = "主关卡 API 源 (atlasApiPrimary)",
                        value = atlasApiPrimary,
                        enabled = enabled,
                        onValueChange = {
                            atlasApiPrimary = it
                            validationError = null
                        }
                    )
                    HostUrlField(
                        label = "备用关卡 API 源 (atlasApiFallback)",
                        value = atlasApiFallback,
                        enabled = enabled,
                        onValueChange = {
                            atlasApiFallback = it
                            validationError = null
                        }
                    )
                    HostUrlField(
                        label = "主头像资源源 (atlasAssetPrimary)",
                        value = atlasAssetPrimary,
                        enabled = enabled,
                        onValueChange = {
                            atlasAssetPrimary = it
                            validationError = null
                        }
                    )
                    HostUrlField(
                        label = "备用头像资源源 (atlasAssetFallback)",
                        value = atlasAssetFallback,
                        enabled = enabled,
                        onValueChange = {
                            atlasAssetFallback = it
                            validationError = null
                        }
                    )

                    if (!validationError.isNullOrBlank()) {
                        Text(
                            text = validationError!!,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        OutlinedButton(
                            onClick = {
                                val defaults = HostConfig()
                                dataPrimary = defaults.dataPrimary
                                dataFallback = defaults.dataFallback
                                atlasApiPrimary = defaults.atlasApiPrimary
                                atlasApiFallback = defaults.atlasApiFallback
                                atlasAssetPrimary = defaults.atlasAssetPrimary
                                atlasAssetFallback = defaults.atlasAssetFallback
                                validationError = null
                                onReset()
                            },
                            enabled = enabled,
                            modifier = Modifier.weight(1f),
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 10.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Restore,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(text = "恢复默认国内源", maxLines = 1)
                        }

                        Button(
                            onClick = {
                                val candidate = HostConfig(
                                    dataPrimary = normalizeHostUrl(dataPrimary),
                                    dataFallback = normalizeHostUrl(dataFallback),
                                    atlasApiPrimary = normalizeHostUrl(atlasApiPrimary),
                                    atlasApiFallback = normalizeHostUrl(atlasApiFallback),
                                    atlasAssetPrimary = normalizeHostUrl(atlasAssetPrimary),
                                    atlasAssetFallback = normalizeHostUrl(atlasAssetFallback)
                                )
                                val invalidField = validateHostConfig(candidate)
                                if (invalidField != null) {
                                    validationError = "「$invalidField」格式无效，必须以 http:// 或 https:// 开头"
                                } else {
                                    validationError = null
                                    onSave(candidate)
                                }
                            },
                            enabled = enabled,
                            modifier = Modifier.weight(1f),
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 10.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Save,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(text = "保存配置", maxLines = 1)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun HostUrlField(
    label: String,
    value: String,
    enabled: Boolean,
    onValueChange: (String) -> Unit
) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        label = { Text(label) },
        enabled = enabled,
        singleLine = true,
        modifier = Modifier.fillMaxWidth()
    )
}

@Composable
private fun DatasetStatGrid(items: List<Pair<String, String>>) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        items.chunked(2).forEach { pair ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                pair.forEach { (label, value) ->
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                        shape = RoundedCornerShape(8.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Column(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            Text(
                                text = label,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Text(
                                text = value,
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                }
                if (pair.size == 1) {
                    Spacer(modifier = Modifier.weight(1f))
                }
            }
        }
    }
}

private fun normalizeHostUrl(raw: String): String = raw.trim().trimEnd('/')

private fun validateHostConfig(config: HostConfig): String? {
    val checks = listOf(
        "主静态数据源" to config.dataPrimary,
        "备用静态数据源" to config.dataFallback,
        "主关卡 API 源" to config.atlasApiPrimary,
        "备用关卡 API 源" to config.atlasApiFallback,
        "主头像资源源" to config.atlasAssetPrimary,
        "备用头像资源源" to config.atlasAssetFallback
    )
    for ((label, url) in checks) {
        val validPrefix = url.startsWith("https://") || url.startsWith("http://")
        val hasHost = url.substringAfter("://", "").isNotBlank()
        if (!validPrefix || !hasHost) return label
    }
    return null
}

private fun formatTimestamp(timestamp: Long): String {
    if (timestamp <= 0L) return "未知"
    return runCatching {
        val instant = if (timestamp > 10_000_000_000L) {
            Instant.ofEpochMilli(timestamp)
        } else {
            Instant.ofEpochSecond(timestamp)
        }
        val formatted = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss")
            .withZone(ZoneId.systemDefault())
            .format(instant)
        "$timestamp ($formatted)"
    }.getOrDefault(timestamp.toString())
}
