package com.shinku.reader.ui.sourcehealth

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.HealthAndSafety
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Tab
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import cafe.adriel.voyager.core.model.rememberScreenModel
import cafe.adriel.voyager.navigator.LocalNavigator
import cafe.adriel.voyager.navigator.currentOrThrow
import com.shinku.reader.BuildConfig
import com.shinku.reader.data.library.RepoHealthScanJob
import com.shinku.reader.i18n.MR
import com.shinku.reader.presentation.components.AppBar
import com.shinku.reader.presentation.components.AppBarActions
import com.shinku.reader.presentation.core.components.material.Scaffold
import com.shinku.reader.presentation.core.components.material.TabText
import com.shinku.reader.presentation.core.i18n.stringResource
import com.shinku.reader.presentation.core.screens.LoadingScreen
import com.shinku.reader.presentation.more.sourcehealth.SourceHealthScreenContent
import com.shinku.reader.presentation.more.sourcehealth.SourceHealthScreenState
import com.shinku.reader.presentation.more.sourcehealth.SourceHealthSort
import com.shinku.reader.presentation.util.Screen
import com.shinku.reader.ui.diagnostics.AppDiagnosticsScreen
import com.shinku.reader.util.system.toast
import kotlinx.collections.immutable.persistentListOf
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class SourceHealthScreen : Screen() {

    @Composable
    override fun Content() {
        val navigator = LocalNavigator.currentOrThrow
        val context = LocalContext.current
        val scope = rememberCoroutineScope()

        val screenModel = rememberScreenModel { SourceHealthScreenModel() }
        val state by screenModel.state.collectAsState()

        val pagerState = rememberPagerState { 2 }
        val exportLauncher = rememberLauncherForActivityResult(
            ActivityResultContracts.CreateDocument("application/json"),
        ) { uri ->
            if (uri == null) return@rememberLauncherForActivityResult
            scope.launch {
                val ok = withContext(Dispatchers.IO) {
                    runCatching {
                        val json = screenModel.buildExportJsonReport(BuildConfig.VERSION_NAME)
                        context.contentResolver.openOutputStream(uri)?.use { out ->
                            out.write(json.toByteArray(Charsets.UTF_8))
                        } ?: error("Unable to open output stream")
                    }.isSuccess
                }
                context.toast(if (ok) "Exported source health JSON report" else "Failed to export report")
            }
        }

        Scaffold(
            topBar = { scrollBehavior ->
                AppBar(
                    title = "Source Health",
                    navigateUp = navigator::pop,
                    scrollBehavior = scrollBehavior,
                    actions = {
                        AppBarActions(
                            persistentListOf(
                                AppBar.Action(
                                    title = stringResource(MR.strings.diagnostics_title),
                                    icon = Icons.Default.HealthAndSafety,
                                    onClick = { navigator.push(AppDiagnosticsScreen()) },
                                ),
                                AppBar.Action(
                                    title = stringResource(MR.strings.action_update_library),
                                    icon = Icons.Outlined.Refresh,
                                    onClick = {
                                        RepoHealthScanJob.startNow(context, onlyInstalled = pagerState.currentPage == 0)
                                    },
                                ),
                                AppBar.OverflowAction(
                                    title = "Sort by Reliability",
                                    onClick = { screenModel.setSortMode(SourceHealthSort.Health) },
                                ),
                                AppBar.OverflowAction(
                                    title = "Sort by Speed",
                                    onClick = { screenModel.setSortMode(SourceHealthSort.Speed) },
                                ),
                                AppBar.OverflowAction(
                                    title = "Sort by Name",
                                    onClick = { screenModel.setSortMode(SourceHealthSort.Name) },
                                ),
                                AppBar.OverflowAction(
                                    title = "Export JSON Report",
                                    onClick = { exportLauncher.launch("shinku-source-health-report.json") },
                                ),
                            ),
                        )
                    },
                )
            },
        ) { paddingValues ->
            if (state is SourceHealthScreenState.Loading) {
                LoadingScreen()
                return@Scaffold
            }

            val successState = state as SourceHealthScreenState.Success

            Column(modifier = Modifier.padding(paddingValues).fillMaxSize()) {
                PrimaryTabRow(selectedTabIndex = pagerState.currentPage) {
                    Tab(
                        selected = pagerState.currentPage == 0,
                        onClick = { scope.launch { pagerState.animateScrollToPage(0) } },
                        text = { TabText(text = "Installed", badgeCount = successState.installedList.size) },
                        unselectedContentColor = MaterialTheme.colorScheme.onSurface,
                    )
                    Tab(
                        selected = pagerState.currentPage == 1,
                        onClick = { scope.launch { pagerState.animateScrollToPage(1) } },
                        text = { TabText(text = "Repository", badgeCount = successState.repoList.size) },
                        unselectedContentColor = MaterialTheme.colorScheme.onSurface,
                    )
                }

                HorizontalPager(
                    state = pagerState,
                    modifier = Modifier.fillMaxSize(),
                ) { page ->
                    val list = if (page == 0) successState.installedList else successState.repoList
                    SourceHealthScreenContent(
                        healthList = list,
                        paddingValues = PaddingValues(),
                        testingSourceIds = successState.testingSourceIds,
                        liveScan = successState.liveScan,
                        repoChecks = successState.repoChecks,
                        onTestSingleSource = screenModel::testSingleSource,
                        onCancelSingleSource = screenModel::cancelSingleSource,
                        onCancelScan = { RepoHealthScanJob.stop(context) },
                        onRetryScan = { RepoHealthScanJob.startNow(context, onlyInstalled = page == 0) },
                    )
                }
            }
        }
    }
}
