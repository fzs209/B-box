package io.nekohasekai.sfa.miuix

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.nekohasekai.sfa.backend.dashboard.DashboardViewModel
import io.nekohasekai.sfa.constant.Status
import kotlinx.coroutines.flow.StateFlow
import top.yukonga.miuix.kmp.basic.Button
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.NavigationBar
import top.yukonga.miuix.kmp.basic.NavigationBarItem
import top.yukonga.miuix.kmp.basic.Scaffold
import top.yukonga.miuix.kmp.basic.SmallTopAppBar
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.extended.Folder
import top.yukonga.miuix.kmp.icon.extended.GridView
import top.yukonga.miuix.kmp.icon.extended.Home
import top.yukonga.miuix.kmp.icon.extended.Settings
import top.yukonga.miuix.kmp.theme.ColorSchemeMode
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.theme.ThemeController

private data class MiuixTab(val title: String, val icon: ImageVector)

private val miuixTabs =
    listOf(
        MiuixTab("仪表盘", MiuixIcons.Home),
        MiuixTab("配置", MiuixIcons.Folder),
        MiuixTab("工具", MiuixIcons.GridView),
        MiuixTab("设置", MiuixIcons.Settings),
    )

@Composable
fun MiuixApp(
    dashboardViewModel: DashboardViewModel,
    startError: StateFlow<String?>,
    onStart: () -> Unit,
    onStop: () -> Unit,
) {
    val controller = remember { ThemeController(ColorSchemeMode.System) }
    MiuixTheme(controller = controller) {
        var selectedTab by remember { mutableIntStateOf(0) }
        Scaffold(
            topBar = { SmallTopAppBar(title = miuixTabs[selectedTab].title) },
            bottomBar = {
                NavigationBar {
                    miuixTabs.forEachIndexed { index, tab ->
                        NavigationBarItem(
                            selected = selectedTab == index,
                            onClick = { selectedTab = index },
                            icon = tab.icon,
                            label = tab.title,
                        )
                    }
                }
            },
        ) { padding ->
            Column(
                modifier =
                    Modifier
                        .fillMaxSize()
                        .padding(padding)
                        .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                when (selectedTab) {
                    0 -> DashboardPage(dashboardViewModel, startError, onStart, onStop)
                    else -> PlaceholderPage(miuixTabs[selectedTab].title)
                }
            }
        }
    }
}

@Composable
private fun DashboardPage(
    dashboardViewModel: DashboardViewModel,
    startError: StateFlow<String?>,
    onStart: () -> Unit,
    onStop: () -> Unit,
) {
    val state by dashboardViewModel.uiState.collectAsStateWithLifecycle()
    val error by startError.collectAsStateWithLifecycle()
    Card(modifier = Modifier.fillMaxWidth()) {
        Text(text = "服务状态：${statusLabel(state.serviceStatus)}")
        Text(text = "上行总量：${state.uplinkTotal}")
        Text(text = "下行总量：${state.downlinkTotal}")
        Text(text = "连接数：${state.connectionsCount}")
    }
    if (error != null) {
        Card(modifier = Modifier.fillMaxWidth()) {
            Text(text = error.orEmpty())
        }
    }
    val running = state.serviceStatus == Status.Started
    val changing = state.serviceStatus == Status.Starting || state.serviceStatus == Status.Stopping
    Button(
        onClick = { if (running) onStop() else onStart() },
        enabled = !changing,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Text(text = if (running) "停止" else "启动")
    }
}

@Composable
private fun PlaceholderPage(title: String) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Text(text = "$title 待迁移")
        Text(text = "本阶段仅占位，该页功能仍在原界面中使用。")
    }
}

private fun statusLabel(status: Status): String =
    when (status) {
        Status.Stopped -> "未运行"
        Status.Starting -> "启动中"
        Status.Started -> "运行中"
        Status.Stopping -> "停止中"
    }
