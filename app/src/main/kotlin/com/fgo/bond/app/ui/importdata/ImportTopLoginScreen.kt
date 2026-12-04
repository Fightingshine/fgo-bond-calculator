package com.fgo.bond.app.ui.importdata

import android.content.ContentResolver
import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.fgo.bond.app.state.AppRoute
import com.fgo.bond.app.state.MainActions
import com.fgo.bond.app.state.MainUiState
import com.fgo.bond.app.ui.theme.ChaldeaGold
import com.fgo.bond.app.ui.theme.ChaldeaTeal
import com.fgo.bond.core.model.CompactBondDataset
import com.fgo.bond.core.model.Region
import com.fgo.bond.core.model.TopLoginImportOptions
import com.fgo.bond.core.model.TopLoginPreview
import com.fgo.bond.core.model.UserAccountProfile
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.IOException

private const val MAX_TOPLOGIN_FILE_BYTES = 64 * 1024 * 1024
private const val MAX_TEXTFIELD_PREVIEW_CHARS = 20_000

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ImportTopLoginScreen(
    state: MainUiState,
    actions: MainActions,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val clipboardManager = LocalClipboardManager.current
    val scope = rememberCoroutineScope()

    var pasteText by remember { mutableStateOf("") }
    var clipboardNotice by rememberSaveable { mutableStateOf<String?>(null) }
    var localError by remember { mutableStateOf<String?>(null) }
    var isReadingFile by remember { mutableStateOf(false) }

    val hasDataset = state.dataset != null

    val openDocumentLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        localError = null
        clipboardNotice = null
        isReadingFile = true
        scope.launch {
            val readResult = withContext(Dispatchers.IO) {
                readUriBytesCapped(context.contentResolver, uri, MAX_TOPLOGIN_FILE_BYTES)
            }
            isReadingFile = false
            readResult.onSuccess { bytes ->
                actions.previewTopLoginBytes(bytes)
            }.onFailure { err ->
                localError = err.message ?: "读取抓包文件失败"
            }
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("导入个人抓包 (toplogin)") },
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
            if (!hasDataset) {
                MissingDatasetWarningCard(
                    onGoToSync = { actions.openRoute(AppRoute.DATA_SYNC) }
                )
            }

            CurrentAccountSummaryCard(
                account = state.account,
                dataset = state.dataset
            )

            ImportGuideCard()

            ImportSourceCard(
                enabled = hasDataset && !isReadingFile,
                isReadingFile = isReadingFile,
                pasteText = pasteText,
                clipboardNotice = clipboardNotice,
                onPasteTextChange = {
                    pasteText = it
                    clipboardNotice = null
                    localError = null
                },
                onPickFile = {
                    openDocumentLauncher.launch(arrayOf("*/*"))
                },
                onPasteFromClipboard = {
                    val clip = clipboardManager.getText()?.text
                    if (clip.isNullOrBlank()) {
                        localError = "剪贴板为空，请先复制 toplogin 响应体文本"
                    } else {
                        localError = null
                        if (clip.length <= MAX_TEXTFIELD_PREVIEW_CHARS) {
                            pasteText = clip
                            clipboardNotice = null
                        } else {
                            clipboardNotice = "已直接解析剪贴板文本（共 ${clip.length} 字符，内容较大未回填到输入框）"
                        }
                        actions.previewTopLoginText(clip)
                    }
                },
                onParseText = {
                    if (pasteText.isBlank()) {
                        localError = "请先粘贴 toplogin 响应体文本后再解析"
                    } else {
                        localError = null
                        actions.previewTopLoginText(pasteText)
                    }
                },
                onClearText = {
                    pasteText = ""
                    clipboardNotice = null
                    localError = null
                }
            )

            ImportOptionsCard(
                options = state.topLoginOptions,
                applyMasterCost = state.applyMasterCostOnImport,
                previewMasterLevel = state.topLoginPreview?.profile?.masterLevel
                    ?: state.account?.masterLevel,
                dataset = state.dataset,
                onOptionsChange = actions::updateTopLoginOptions,
                onApplyMasterCostChange = actions::setApplyMasterCostOnImport
            )

            val combinedError = localError ?: state.topLoginError
            if (!combinedError.isNullOrBlank()) {
                ImportErrorCard(message = combinedError)
            }

            state.topLoginPreview?.let { preview ->
                TopLoginPreviewCard(
                    preview = preview,
                    dataset = state.dataset,
                    canSaveWithDataset = hasDataset,
                    onCommit = { actions.commitTopLoginImport(allowAccountSwitch = false) },
                    onClear = {
                        localError = null
                        actions.clearTopLoginPreview()
                    }
                )
            }

            Spacer(modifier = Modifier.height(16.dp))
        }
    }

    state.pendingSwitchConfirmation?.let { confirmation ->
        AlertDialog(
            onDismissRequest = { actions.dismissSwitchConfirmation() },
            icon = {
                Icon(
                    imageVector = Icons.Filled.Warning,
                    contentDescription = null,
                    tint = ChaldeaGold
                )
            },
            title = { Text("确认切换账号") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("检测到待导入抓包的好友码与当前本地保存账号不一致：")
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceVariant,
                        shape = RoundedCornerShape(8.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text(
                                text = "当前账号：${formatFriendCode(confirmation.existingFriendCode)}",
                                style = MaterialTheme.typography.bodyMedium
                            )
                            Text(
                                text = "新导入账号：${formatFriendCode(confirmation.incomingFriendCode)}",
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                    Text(
                        text = "继续保存将覆盖本地已保存的个人从者与礼装数据，确认切换吗？",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            },
            confirmButton = {
                Button(onClick = { actions.commitTopLoginImport(allowAccountSwitch = true) }) {
                    Text("确认切换并保存")
                }
            },
            dismissButton = {
                TextButton(onClick = { actions.dismissSwitchConfirmation() }) {
                    Text("取消")
                }
            }
        )
    }
}

@Composable
private fun MissingDatasetWarningCard(onGoToSync: () -> Unit) {
    Card(
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.errorContainer
        ),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Filled.Warning,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onErrorContainer
                )
                Text(
                    text = "请先在数据更新页下载国服基础数据后再导入抓包",
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onErrorContainer
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End
            ) {
                FilledTonalButton(onClick = onGoToSync) {
                    Text("前往数据更新")
                }
            }
        }
    }
}

@Composable
private fun CurrentAccountSummaryCard(
    account: UserAccountProfile?,
    dataset: CompactBondDataset?
) {
    OutlinedCard(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Filled.Person,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary
                )
                Text(
                    text = "当前已保存账号",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold
                )
            }
            if (account == null) {
                Text(
                    text = "尚未导入个人账号数据，当前将使用全图鉴范围进行自由筛选。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else {
                val ownedServantCount = account.ownedServants.values.count { it.owned }
                val grandCount = account.ownedServants.values.count { it.grandSvt }
                val ownedCeCount = account.ownedCes.values.count { it.owned }
                val masterCost = dataset?.userLevel?.get(account.masterLevel)
                MetricGrid(
                    items = listOf(
                        "好友码" to formatFriendCode(account.friendCode),
                        "区服" to regionLabel(account.region),
                        "御主等级" to buildString {
                            append("Lv.${account.masterLevel}")
                            if (masterCost != null) append(" (COST $masterCost)")
                        },
                        "持有从者" to "$ownedServantCount 骑（冠位 $grandCount）",
                        "持有礼装" to "$ownedCeCount 张"
                    )
                )
            }
        }
    }
}

@Composable
private fun ImportGuideCard() {
    Card(
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f)
        ),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.padding(14.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.Top
        ) {
            Icon(
                imageVector = Icons.Filled.Info,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.padding(top = 2.dp)
            )
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = "抓包导入说明",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    text = "支持 Reqable / HttpCanary / Charles 等抓包工具导出的 toplogin 响应体文件（自动识别 gzip / zlib / deflate / Base64 / JSON，单文件上限 64 MB），也支持直接粘贴响应体文本解析。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    text = "请确保导出的是已解密 HTTPS 响应正文；解析完成后可先核对下方预览摘要再确认保存。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun ImportSourceCard(
    enabled: Boolean,
    isReadingFile: Boolean,
    pasteText: String,
    clipboardNotice: String?,
    onPasteTextChange: (String) -> Unit,
    onPickFile: () -> Unit,
    onPasteFromClipboard: () -> Unit,
    onParseText: () -> Unit,
    onClearText: () -> Unit
) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                text = "选择数据来源",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Button(
                    onClick = onPickFile,
                    enabled = enabled,
                    modifier = Modifier.weight(1f),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp)
                ) {
                    if (isReadingFile) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            strokeWidth = 2.dp,
                            color = MaterialTheme.colorScheme.onPrimary
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Filled.FolderOpen,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(if (isReadingFile) "读取中..." else "选择抓包文件")
                }

                FilledTonalButton(
                    onClick = onPasteFromClipboard,
                    enabled = enabled,
                    modifier = Modifier.weight(1f),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp)
                ) {
                    Icon(
                        imageVector = Icons.Filled.ContentPaste,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("从剪贴板粘贴")
                }
            }

            if (!clipboardNotice.isNullOrBlank()) {
                Text(
                    text = clipboardNotice,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.primary
                )
            }

            OutlinedTextField(
                value = pasteText,
                onValueChange = onPasteTextChange,
                enabled = enabled,
                modifier = Modifier.fillMaxWidth(),
                label = { Text("或直接粘贴 toplogin 响应体文本") },
                placeholder = { Text("支持 JSON 或 Base64 (ey...) 响应正文") },
                minLines = 3,
                maxLines = 6
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (pasteText.isNotEmpty() || clipboardNotice != null) {
                    TextButton(
                        onClick = onClearText,
                        enabled = !isReadingFile
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Clear,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("清空输入")
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                }
                Button(
                    onClick = onParseText,
                    enabled = enabled && pasteText.isNotBlank()
                ) {
                    Text("解析预览")
                }
            }
        }
    }
}

@Composable
private fun ImportOptionsCard(
    options: TopLoginImportOptions,
    applyMasterCost: Boolean,
    previewMasterLevel: Int?,
    dataset: CompactBondDataset?,
    onOptionsChange: (TopLoginImportOptions) -> Unit,
    onApplyMasterCostChange: (Boolean) -> Unit
) {
    val resolvedCost = previewMasterLevel?.let { dataset?.userLevel?.get(it) }

    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Text(
                text = "导入选项",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.padding(bottom = 4.dp)
            )

            OptionSwitchRow(
                title = "包含从者栏 (userSvt)",
                subtitle = "读取灵基一览中的从者实例",
                checked = options.includeSvt,
                onCheckedChange = { onOptionsChange(options.copy(includeSvt = it)) }
            )
            OptionSwitchRow(
                title = "包含保管室 (userSvtStorage)",
                subtitle = "读取灵基保管室中的从者实例",
                checked = options.includeSvtStorage,
                onCheckedChange = { onOptionsChange(options.copy(includeSvtStorage = it)) }
            )
            OptionSwitchRow(
                title = "仅导入已锁定从者 (onlyLocked)",
                subtitle = "跳过未上锁的狗粮或临时从者",
                checked = options.onlyLocked,
                onCheckedChange = { onOptionsChange(options.copy(onlyLocked = it)) }
            )
            OptionSwitchRow(
                title = "允许重复多号机 (allowDuplicated)",
                subtitle = "关闭时仅校验练度最高的主卡，不自动提升 2 号机",
                checked = options.allowDuplicated,
                onCheckedChange = { onOptionsChange(options.copy(allowDuplicated = it)) }
            )
            OptionSwitchRow(
                title = "包含礼装 (includeCraft)",
                subtitle = "导入图鉴与仓库中的礼装持有记录",
                checked = options.includeCraft,
                onCheckedChange = { onOptionsChange(options.copy(includeCraft = it)) }
            )

            HorizontalDivider(modifier = Modifier.padding(vertical = 6.dp))

            OptionSwitchRow(
                title = "同步将最大 COST 设为当前账号御主等级上限",
                subtitle = if (previewMasterLevel != null && previewMasterLevel > 0 && resolvedCost != null) {
                    "保存时自动设置最大 COST = $resolvedCost（对应御主 Lv.$previewMasterLevel）"
                } else {
                    "保存导入后自动按账号御主等级更新编队 COST 上限"
                },
                checked = applyMasterCost,
                onCheckedChange = onApplyMasterCostChange
            )
        }
    }
}

@Composable
private fun OptionSwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(
            modifier = Modifier
                .weight(1f)
                .padding(end = 12.dp)
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyMedium
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange
        )
    }
}

@Composable
private fun ImportErrorCard(message: String) {
    Card(
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.errorContainer
        ),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.padding(14.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.Top
        ) {
            Icon(
                imageVector = Icons.Filled.ErrorOutline,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onErrorContainer
            )
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = "解析或导入失败",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onErrorContainer
                )
                Text(
                    text = message,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onErrorContainer
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TopLoginPreviewCard(
    preview: TopLoginPreview,
    dataset: CompactBondDataset?,
    canSaveWithDataset: Boolean,
    onCommit: () -> Unit,
    onClear: () -> Unit
) {
    val profile = preview.profile
    val masterCost = dataset?.userLevel?.get(profile.masterLevel)
    val ownedServantCount = profile.ownedServants.values.count { it.owned }
    val grandCount = profile.ownedServants.values.count { it.grandSvt }
    val unlockedCostumeCount = profile.ownedServants.values.sumOf { it.unlockedCostumes.size }
    val ownedCeCount = profile.ownedCes.values.count { it.owned }

    val blockingReasons = buildList {
        if (!preview.hasUserGame) {
            add("缺少 userGame 账号资料，无法保存导入")
        }
        if (!(preview.hasUserSvt || preview.hasUserSvtStorage || preview.hasUserSvtCollection)) {
            add("userSvt、userSvtStorage 与 userSvtCollection 全表缺失，无法保存导入")
        }
        if (preview.hasUserGame && preview.friendCode.isBlank()) {
            add("userGame 中缺少好友码 (friendCode)，无法保存导入")
        }
    }
    val commitAllowed = preview.canCommit && preview.friendCode.isNotBlank() && canSaveWithDataset

    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(
            width = 1.dp,
            color = if (commitAllowed) MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)
            else MaterialTheme.colorScheme.error.copy(alpha = 0.6f)
        ),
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
                    imageVector = if (commitAllowed) Icons.Filled.CheckCircle else Icons.Filled.ErrorOutline,
                    contentDescription = null,
                    tint = if (commitAllowed) ChaldeaTeal else MaterialTheme.colorScheme.error
                )
                Text(
                    text = "抓包解析预览",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold
                )
            }

            MetricGrid(
                items = listOf(
                    "好友码" to if (preview.friendCode.isBlank()) "缺失" else formatFriendCode(preview.friendCode),
                    "推断区服" to regionLabel(profile.region),
                    "御主等级" to "Lv.${profile.masterLevel}",
                    "对应 COST" to (masterCost?.toString() ?: "未知"),
                    "持有从者数" to "$ownedServantCount",
                    "冠位数" to "$grandCount",
                    "已解锁灵衣数" to "$unlockedCostumeCount",
                    "持有礼装数" to "$ownedCeCount"
                )
            )

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                TableStatusChip("userGame", preview.hasUserGame)
                TableStatusChip("userSvt", preview.hasUserSvt)
                TableStatusChip("userSvtStorage", preview.hasUserSvtStorage)
                TableStatusChip("userSvtCollection", preview.hasUserSvtCollection)
            }

            if (blockingReasons.isNotEmpty()) {
                Surface(
                    color = MaterialTheme.colorScheme.errorContainer,
                    shape = RoundedCornerShape(8.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            text = "无法保存导入",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.error
                        )
                        blockingReasons.forEach { reason ->
                            Text(
                                text = "• $reason",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.error
                            )
                        }
                    }
                }
            }

            if (preview.missingCollectionSvtIds.isNotEmpty()) {
                val sortedIds = remember(preview.missingCollectionSvtIds) {
                    preview.missingCollectionSvtIds.sorted()
                }
                val idDescriptions = remember(sortedIds, dataset) {
                    sortedIds.joinToString("、") { svtId ->
                        val name = dataset?.servants?.get(svtId)?.let { it.nameCn.ifBlank { it.name } }
                        if (name.isNullOrBlank()) "$svtId" else "$svtId ($name)"
                    }
                }
                Surface(
                    color = ChaldeaGold.copy(alpha = 0.16f),
                    border = BorderStroke(1.dp, ChaldeaGold.copy(alpha = 0.65f)),
                    shape = RoundedCornerShape(8.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Warning,
                                contentDescription = null,
                                tint = ChaldeaGold,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = "已跳过 ${sortedIds.size} 骑缺少图鉴记录 (userSvtCollection) 的从者",
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                        Text(
                            text = "缺图鉴从者 ID：$idDescriptions",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedButton(
                    onClick = onClear,
                    modifier = Modifier.weight(1f)
                ) {
                    Text("清除预览")
                }
                Button(
                    onClick = onCommit,
                    enabled = commitAllowed,
                    modifier = Modifier.weight(1.4f)
                ) {
                    Icon(
                        imageVector = Icons.Filled.Save,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("确认保存导入")
                }
            }
        }
    }
}

@Composable
private fun TableStatusChip(name: String, present: Boolean) {
    val accent = if (present) ChaldeaTeal else MaterialTheme.colorScheme.outline
    Surface(
        color = if (present) ChaldeaTeal.copy(alpha = 0.12f) else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
        border = BorderStroke(1.dp, accent.copy(alpha = 0.45f)),
        shape = RoundedCornerShape(6.dp)
    ) {
        Text(
            text = if (present) "$name ✓" else "$name 缺失",
            style = MaterialTheme.typography.labelSmall,
            color = if (present) ChaldeaTeal else MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
        )
    }
}

@Composable
private fun MetricGrid(items: List<Pair<String, String>>) {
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

private fun regionLabel(region: Region): String = when (region) {
    Region.CN -> "国服 (CN)"
    Region.JP -> "日服 (JP)"
    Region.TW -> "台服 (TW)"
    Region.NA -> "美服 (NA)"
    Region.KR -> "韩服 (KR)"
}

private fun formatFriendCode(code: String): String {
    val trimmed = code.trim()
    if (trimmed.isEmpty()) return "未知"
    return if (trimmed.all { it.isDigit() } && (trimmed.length == 9 || trimmed.length == 12)) {
        trimmed.chunked(3).joinToString(",")
    } else {
        trimmed
    }
}

private suspend fun readUriBytesCapped(
    contentResolver: ContentResolver,
    uri: Uri,
    maxBytes: Int
): Result<ByteArray> = try {
    currentCoroutineContext().ensureActive()
    contentResolver.query(uri, arrayOf(OpenableColumns.SIZE), null, null, null)?.use { cursor ->
        val sizeIndex = cursor.getColumnIndex(OpenableColumns.SIZE)
        if (sizeIndex >= 0 && cursor.moveToFirst() && !cursor.isNull(sizeIndex)) {
            val reportedSize = cursor.getLong(sizeIndex)
            if (reportedSize > maxBytes.toLong()) {
                throw IllegalArgumentException("所选文件体积超过 64 MB 安全上限，请导出正确的 toplogin 响应文件")
            }
        }
    }

    val inputStream = contentResolver.openInputStream(uri)
        ?: throw IOException("无法打开所选文件，请检查读取权限或重新选择")

    val bytes = inputStream.use { stream ->
        val output = ByteArrayOutputStream()
        val buffer = ByteArray(64 * 1024)
        var totalRead = 0
        while (true) {
            currentCoroutineContext().ensureActive()
            val read = stream.read(buffer)
            if (read < 0) break
            totalRead += read
            if (totalRead > maxBytes) {
                throw IllegalArgumentException("所选文件体积超过 64 MB 安全上限，已中止读取")
            }
            output.write(buffer, 0, read)
        }
        val result = output.toByteArray()
        if (result.isEmpty()) {
            throw IllegalArgumentException("所选文件内容为空")
        }
        result
    }
    Result.success(bytes)
} catch (ce: CancellationException) {
    throw ce
} catch (e: Exception) {
    Result.failure(e)
}
