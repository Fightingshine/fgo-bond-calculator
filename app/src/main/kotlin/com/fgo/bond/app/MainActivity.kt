package com.fgo.bond.app

import android.content.Context
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.CloudSync
import androidx.compose.material.icons.filled.UploadFile
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Badge
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.PlainTooltip
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TooltipBox
import androidx.compose.material3.TooltipDefaults
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberTooltipState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.TabRowDefaults
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.fgo.bond.app.di.AppContainer
import com.fgo.bond.app.state.AppRoute
import com.fgo.bond.app.state.MainActions
import com.fgo.bond.app.state.MainTab
import com.fgo.bond.app.state.MainUiState
import com.fgo.bond.app.state.MainViewModel
import com.fgo.bond.app.ui.importdata.ImportTopLoginScreen
import com.fgo.bond.app.ui.results.SolverResultsTab
import com.fgo.bond.app.ui.sync.DataSyncScreen
import com.fgo.bond.app.ui.team.TeamInputTab
import com.fgo.bond.app.ui.theme.FgoBondTheme

private object AppContainerHolder {
    @Volatile
    private var instance: AppContainer? = null

    fun get(context: Context): AppContainer =
        instance ?: synchronized(this) {
            instance ?: AppContainer(context.applicationContext).also { instance = it }
        }
}

class MainActivity : ComponentActivity() {
    private val viewModel: MainViewModel by viewModels {
        AppContainerHolder.get(applicationContext).mainViewModelFactory()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            val state by viewModel.uiState.collectAsStateWithLifecycle()
            FgoBondTheme {
                FgoBondAppRoot(
                    state = state,
                    actions = viewModel
                )
            }
        }
    }
}

@Composable
private fun FgoBondAppRoot(
    state: MainUiState,
    actions: MainActions
) {
    val snackbarHostState = remember { SnackbarHostState() }
    var initialGuideDismissed by rememberSaveable { mutableStateOf(false) }

    LaunchedEffect(state.toastMessage) {
        val message = state.toastMessage ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(
            message = message,
            duration = SnackbarDuration.Short
        )
        actions.consumeToast()
    }

    Surface(
        modifier = Modifier.fillMaxSize(),
        color = MaterialTheme.colorScheme.background
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            when (state.route) {
                AppRoute.MAIN -> {
                    MainHomeScreen(
                        state = state,
                        actions = actions
                    )
                }

                AppRoute.IMPORT_TOPLOGIN -> {
                    BackHandler { actions.openRoute(AppRoute.MAIN) }
                    ImportTopLoginScreen(
                        state = state,
                        actions = actions,
                        onBack = { actions.openRoute(AppRoute.MAIN) }
                    )
                }

                AppRoute.DATA_SYNC -> {
                    BackHandler { actions.openRoute(AppRoute.MAIN) }
                    DataSyncScreen(
                        state = state,
                        actions = actions,
                        onBack = { actions.openRoute(AppRoute.MAIN) }
                    )
                }
            }

            SnackbarHost(
                hostState = snackbarHostState,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding()
                    .imePadding()
                    .padding(horizontal = 12.dp, vertical = 8.dp)
            )
        }
    }

    if (state.needsInitialDataGuide && !initialGuideDismissed && state.route == AppRoute.MAIN) {
        AlertDialog(
            onDismissRequest = { initialGuideDismissed = true },
            icon = {
                Icon(
                    imageVector = Icons.Filled.CloudDownload,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary
                )
            },
            title = { Text("首次使用引导") },
            text = {
                Text("尚未下载国服基础数据，是否立即从国内源同步？")
            },
            confirmButton = {
                Button(
                    onClick = {
                        initialGuideDismissed = true
                        actions.openRoute(AppRoute.DATA_SYNC)
                    }
                ) {
                    Text("前往更新")
                }
            },
            dismissButton = {
                TextButton(onClick = { initialGuideDismissed = true }) {
                    Text("稍后")
                }
            }
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun MainHomeScreen(
    state: MainUiState,
    actions: MainActions
) {
    val selectedTabIndex = when (state.activeTab) {
        MainTab.TEAM -> 0
        MainTab.RESULTS -> 1
    }
    val bestBond = state.solverResult?.best?.totalBond

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = "队伍羁绊",
                        fontSize = 20.sp,
                        fontWeight = FontWeight.Medium
                    )
                },
                actions = {
                    TooltipBox(
                        positionProvider = TooltipDefaults.rememberPlainTooltipPositionProvider(),
                        tooltip = { PlainTooltip { Text("抓包导入") } },
                        state = rememberTooltipState()
                    ) {
                        IconButton(onClick = { actions.openRoute(AppRoute.IMPORT_TOPLOGIN) }) {
                            Icon(
                                imageVector = Icons.Filled.UploadFile,
                                contentDescription = "抓包导入"
                            )
                        }
                    }

                    TooltipBox(
                        positionProvider = TooltipDefaults.rememberPlainTooltipPositionProvider(),
                        tooltip = { PlainTooltip { Text("数据更新") } },
                        state = rememberTooltipState()
                    ) {
                        IconButton(onClick = { actions.openRoute(AppRoute.DATA_SYNC) }) {
                            if (state.isSyncing) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(20.dp),
                                    strokeWidth = 2.dp
                                )
                            } else {
                                Icon(
                                    imageVector = Icons.Filled.CloudSync,
                                    contentDescription = "数据更新"
                                )
                            }
                        }
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background,
                    titleContentColor = MaterialTheme.colorScheme.onBackground,
                    actionIconContentColor = MaterialTheme.colorScheme.onBackground
                )
            )
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            PrimaryTabRow(
                selectedTabIndex = selectedTabIndex,
                containerColor = MaterialTheme.colorScheme.background,
                contentColor = MaterialTheme.colorScheme.primary,
                divider = { HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant) },
                indicator = {
                    TabRowDefaults.PrimaryIndicator(
                        modifier = Modifier.tabIndicatorOffset(selectedTabIndex, matchContentSize = true),
                        width = 36.dp,
                        height = 3.dp,
                        color = MaterialTheme.colorScheme.primary,
                        shape = RoundedCornerShape(topStart = 3.dp, topEnd = 3.dp)
                    )
                }
            ) {
                Tab(
                    selected = state.activeTab == MainTab.TEAM,
                    onClick = { actions.selectTab(MainTab.TEAM) },
                    selectedContentColor = MaterialTheme.colorScheme.primary,
                    unselectedContentColor = MaterialTheme.colorScheme.onSurface,
                    text = {
                        Text(
                            text = "队伍",
                            fontSize = 14.sp,
                            fontWeight = if (state.activeTab == MainTab.TEAM) FontWeight.SemiBold else FontWeight.Normal
                        )
                    }
                )
                Tab(
                    selected = state.activeTab == MainTab.RESULTS,
                    onClick = { actions.selectTab(MainTab.RESULTS) },
                    selectedContentColor = MaterialTheme.colorScheme.primary,
                    unselectedContentColor = MaterialTheme.colorScheme.onSurface,
                    text = {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = "结果",
                                fontSize = 14.sp,
                                fontWeight = if (state.activeTab == MainTab.RESULTS) FontWeight.SemiBold else FontWeight.Normal
                            )
                            if (state.isSolving) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(12.dp),
                                    strokeWidth = 1.8.dp,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                            if (bestBond != null) {
                                Badge(
                                    containerColor = MaterialTheme.colorScheme.primaryContainer,
                                    contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                                ) {
                                    Text(text = bestBond.toString())
                                }
                            } else if (state.isSolving) {
                                Badge(
                                    containerColor = MaterialTheme.colorScheme.secondaryContainer,
                                    contentColor = MaterialTheme.colorScheme.onSecondaryContainer
                                ) {
                                    Text(text = "求解中")
                                }
                            }
                        }
                    }
                )
            }

            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
            ) {
                when (state.activeTab) {
                    MainTab.TEAM -> TeamInputTab(
                        state = state,
                        actions = actions,
                        modifier = Modifier.fillMaxSize()
                    )

                    MainTab.RESULTS -> SolverResultsTab(
                        state = state,
                        actions = actions,
                        modifier = Modifier.fillMaxSize()
                    )
                }
            }
        }
    }
}
