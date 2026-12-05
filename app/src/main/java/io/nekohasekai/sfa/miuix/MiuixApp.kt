package io.nekohasekai.sfa.miuix

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.nekohasekai.sfa.backend.connections.ConnectionsViewModel
import io.nekohasekai.sfa.backend.dashboard.DashboardViewModel
import io.nekohasekai.sfa.backend.dashboard.groups.GroupsViewModel
import io.nekohasekai.sfa.backend.log.LogViewModel
import io.nekohasekai.sfa.constant.Status
import io.nekohasekai.sfa.flutter.BoxNodeSubscriptions
import io.nekohasekai.sfa.flutter.BoxProfiles
import io.nekohasekai.sfa.flutter.BoxQrScanner
import io.nekohasekai.sfa.flutter.BoxWarp
import io.nekohasekai.sfa.utils.CommandTarget
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.Button
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.NavigationBar
import top.yukonga.miuix.kmp.basic.NavigationBarItem
import top.yukonga.miuix.kmp.basic.Scaffold
import top.yukonga.miuix.kmp.basic.SmallTopAppBar
import top.yukonga.miuix.kmp.basic.TabRow
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.extended.Back
import top.yukonga.miuix.kmp.icon.extended.ChevronForward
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

private enum class DashboardSubPage(val title: String) {
    None("仪表盘"),
    Groups("分组与节点"),
    Connections("连接"),
    Logs("日志"),
}

private sealed interface ProfileSubPage {
    val title: String

    data object None : ProfileSubPage {
        override val title = "配置"
    }

    data class Detail(val profileId: Long) : ProfileSubPage {
        override val title = "配置详情"
    }

    data class Editor(val profileId: Long) : ProfileSubPage {
        override val title = "编辑配置"
    }

    data class Subscriptions(val profileId: Long) : ProfileSubPage {
        override val title = "节点订阅"
    }

    data object Warp : ProfileSubPage {
        override val title = "WARP 注册"
    }

    data object Qr : ProfileSubPage {
        override val title = "扫码导入"
    }
}

@Composable
internal fun MiuixApp(
    dashboardViewModel: DashboardViewModel,
    groupsViewModel: GroupsViewModel,
    connectionsViewModel: ConnectionsViewModel,
    logViewModel: LogViewModel,
    profiles: BoxProfiles,
    subscriptions: BoxNodeSubscriptions,
    warp: BoxWarp,
    qrScanner: BoxQrScanner,
    startError: StateFlow<String?>,
    onStart: () -> Unit,
    onStop: () -> Unit,
) {
    val controller = remember { ThemeController(ColorSchemeMode.System) }
    MiuixTheme(controller = controller) {
        var selectedTab by remember { mutableIntStateOf(0) }
        var subPage by remember { mutableStateOf(DashboardSubPage.None) }
        var profileSubPage by remember { mutableStateOf<ProfileSubPage>(ProfileSubPage.None) }
        val inSubPage = selectedTab == 0 && subPage != DashboardSubPage.None
        val inProfileSubPage = selectedTab == 1 && profileSubPage != ProfileSubPage.None
        fun profileBack() {
            profileSubPage =
                when (val current = profileSubPage) {
                    is ProfileSubPage.Editor -> ProfileSubPage.Detail(current.profileId)
                    is ProfileSubPage.Subscriptions -> ProfileSubPage.Detail(current.profileId)
                    else -> ProfileSubPage.None
                }
        }
        BackHandler(enabled = inSubPage) { subPage = DashboardSubPage.None }
        BackHandler(enabled = inProfileSubPage) { profileBack() }
        Scaffold(
            topBar = {
                SmallTopAppBar(
                    title =
                        when {
                            inSubPage -> subPage.title
                            inProfileSubPage -> profileSubPage.title
                            else -> miuixTabs[selectedTab].title
                        },
                    navigationIcon = {
                        if (inSubPage) {
                            IconButton(onClick = { subPage = DashboardSubPage.None }) {
                                Icon(imageVector = MiuixIcons.Back, contentDescription = "返回")
                            }
                        } else if (inProfileSubPage) {
                            IconButton(onClick = { profileBack() }) {
                                Icon(imageVector = MiuixIcons.Back, contentDescription = "返回")
                            }
                        }
                    },
                )
            },
            bottomBar = {
                NavigationBar {
                    miuixTabs.forEachIndexed { index, tab ->
                        NavigationBarItem(
                            selected = selectedTab == index,
                            onClick = {
                                selectedTab = index
                                if (index != 0) subPage = DashboardSubPage.None
                                if (index != 1) profileSubPage = ProfileSubPage.None
                            },
                            icon = tab.icon,
                            label = tab.title,
                        )
                    }
                }
            },
        ) { padding ->
            Box(
                modifier =
                    Modifier
                        .fillMaxSize()
                        .padding(padding),
            ) {
                when (selectedTab) {
                    0 ->
                        when (subPage) {
                            DashboardSubPage.None ->
                                DashboardPage(
                                    dashboardViewModel = dashboardViewModel,
                                    startError = startError,
                                    onStart = onStart,
                                    onStop = onStop,
                                    onOpenGroups = { subPage = DashboardSubPage.Groups },
                                    onOpenConnections = { subPage = DashboardSubPage.Connections },
                                    onOpenLogs = { subPage = DashboardSubPage.Logs },
                                )
                            DashboardSubPage.Groups -> GroupsPage(groupsViewModel)
                            DashboardSubPage.Connections -> ConnectionsPage(connectionsViewModel)
                            DashboardSubPage.Logs -> LogsPage(logViewModel)
                        }
                    1 ->
                        when (val current = profileSubPage) {
                            ProfileSubPage.None ->
                                ProfilesPage(
                                    profiles = profiles,
                                    subscriptions = subscriptions,
                                    dashboardViewModel = dashboardViewModel,
                                    onOpenDetail = { profileSubPage = ProfileSubPage.Detail(it) },
                                    onOpenQr = { profileSubPage = ProfileSubPage.Qr },
                                )
                            is ProfileSubPage.Detail ->
                                ProfileDetailPage(
                                    profiles = profiles,
                                    profileId = current.profileId,
                                    onOpenEditor = { profileSubPage = ProfileSubPage.Editor(current.profileId) },
                                    onOpenSubscriptions = {
                                        profileSubPage = ProfileSubPage.Subscriptions(current.profileId)
                                    },
                                    onOpenWarp = { profileSubPage = ProfileSubPage.Warp },
                                )
                            is ProfileSubPage.Editor -> ProfileEditorPage(profiles, current.profileId)
                            is ProfileSubPage.Subscriptions ->
                                SubscriptionsPage(profiles, subscriptions, current.profileId)
                            ProfileSubPage.Warp -> WarpPage(profiles, warp)
                            ProfileSubPage.Qr ->
                                QrImportPage(
                                    profiles = profiles,
                                    subscriptions = subscriptions,
                                    qrScanner = qrScanner,
                                    onImported = { profileSubPage = ProfileSubPage.None },
                                )
                        }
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
    onOpenGroups: () -> Unit,
    onOpenConnections: () -> Unit,
    onOpenLogs: () -> Unit,
) {
    val state by dashboardViewModel.uiState.collectAsStateWithLifecycle()
    val error by startError.collectAsStateWithLifecycle()
    var modeError by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding =
            androidx.compose.foundation.layout.PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Card(modifier = Modifier.fillMaxWidth()) {
                Text(text = "服务状态：${statusLabel(state.serviceStatus)}")
                Text(text = "上行总量：${state.uplinkTotal}")
                Text(text = "下行总量：${state.downlinkTotal}")
                Text(text = "连接数：${state.connectionsCount}")
                if (state.memory.isNotEmpty()) {
                    Text(text = "内存：${state.memory}")
                }
                if (state.goroutines.isNotEmpty()) {
                    Text(text = "协程：${state.goroutines}")
                }
            }
        }
        if (state.clashModeVisible && state.clashModes.size > 1) {
            item {
                Card(modifier = Modifier.fillMaxWidth()) {
                    Text(text = "路由模式")
                    TabRow(
                        tabs = state.clashModes,
                        selectedTabIndex = state.clashModes.indexOf(state.selectedClashMode).coerceAtLeast(0),
                        onTabSelected = { index ->
                            val mode = state.clashModes[index]
                            if (mode != state.selectedClashMode) {
                                scope.launch {
                                    modeError =
                                        try {
                                            withContext(Dispatchers.IO) {
                                                CommandTarget.standaloneClient().setClashMode(mode)
                                            }
                                            null
                                        } catch (failure: Exception) {
                                            failure.message ?: failure.toString()
                                        }
                                }
                            }
                        },
                    )
                }
            }
        }
        item {
            Card(modifier = Modifier.fillMaxWidth()) {
                BasicComponent(
                    title = "分组与节点",
                    summary = "选择出站节点并测速",
                    endActions = {
                        Icon(imageVector = MiuixIcons.ChevronForward, contentDescription = null)
                    },
                    onClick = onOpenGroups,
                )
                BasicComponent(
                    title = "连接",
                    summary = "${state.connectionsCount} 个活动连接",
                    endActions = {
                        Icon(imageVector = MiuixIcons.ChevronForward, contentDescription = null)
                    },
                    onClick = onOpenConnections,
                )
                BasicComponent(
                    title = "日志",
                    summary = "查看运行日志",
                    endActions = {
                        Icon(imageVector = MiuixIcons.ChevronForward, contentDescription = null)
                    },
                    onClick = onOpenLogs,
                )
            }
        }
        val shownError = modeError ?: error
        if (shownError != null) {
            item {
                Card(modifier = Modifier.fillMaxWidth()) {
                    Text(text = shownError)
                }
            }
        }
        item {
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
    }
}

@Composable
private fun PlaceholderPage(title: String) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding =
            androidx.compose.foundation.layout.PaddingValues(16.dp),
    ) {
        item {
            Card(modifier = Modifier.fillMaxWidth()) {
                Text(text = "$title 待迁移")
                Text(text = "本阶段仅占位，该页功能仍在原界面中使用。")
            }
        }
    }
}

private fun statusLabel(status: Status): String =
    when (status) {
        Status.Stopped -> "未运行"
        Status.Starting -> "启动中"
        Status.Started -> "运行中"
        Status.Stopping -> "停止中"
    }
