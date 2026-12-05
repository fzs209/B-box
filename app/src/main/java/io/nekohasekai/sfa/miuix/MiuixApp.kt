package io.nekohasekai.sfa.miuix

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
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
    backend: MiuixBackend,
    startError: StateFlow<String?>,
    importMessage: StateFlow<String?>,
    requestedTab: StateFlow<Int>,
    onDismissImportMessage: () -> Unit,
    onTabRequestConsumed: () -> Unit,
    onStart: () -> Unit,
    onStop: () -> Unit,
) {
    val context = LocalContext.current
    val themeScope = rememberCoroutineScope()
    var themeName by remember { mutableStateOf(readUiPreferences(context)["theme"] as? String ?: "system") }
    val controller =
        remember(themeName) {
            ThemeController(
                when (themeName) {
                    "light" -> ColorSchemeMode.Light
                    "dark" -> ColorSchemeMode.Dark
                    else -> ColorSchemeMode.System
                },
            )
        }
    MiuixTheme(controller = controller) {
        var selectedTab by remember { mutableIntStateOf(0) }
        var subPage by remember { mutableStateOf(DashboardSubPage.None) }
        var profileSubPage by remember { mutableStateOf<ProfileSubPage>(ProfileSubPage.None) }
        var toolsDestination by remember { mutableStateOf<ToolsDestination>(ToolsDestination.Home) }
        var settingsDestination by remember { mutableStateOf<SettingsDestination>(SettingsDestination.Home) }
        val tabRequest by requestedTab.collectAsStateWithLifecycle()
        LaunchedEffect(tabRequest) {
            if (tabRequest in miuixTabs.indices) {
                selectedTab = tabRequest
                if (tabRequest != 0) subPage = DashboardSubPage.None
                if (tabRequest != 1) profileSubPage = ProfileSubPage.None
                if (tabRequest != 2) toolsDestination = ToolsDestination.Home
                if (tabRequest != 3) settingsDestination = SettingsDestination.Home
                onTabRequestConsumed()
            }
        }
        val importNotice by importMessage.collectAsStateWithLifecycle()
        val dashboardState by dashboardViewModel.uiState.collectAsStateWithLifecycle()
        val groupsState by groupsViewModel.uiState.collectAsStateWithLifecycle()
        val outboundTags =
            remember(groupsState.groups) {
                groupsState.groups.flatMap { group -> listOf(group.tag) + group.items.map { it.tag } }.distinct()
            }
        val inSubPage = selectedTab == 0 && subPage != DashboardSubPage.None
        val inProfileSubPage = selectedTab == 1 && profileSubPage != ProfileSubPage.None
        val inToolsSubPage = selectedTab == 2 && toolsDestination != ToolsDestination.Home
        val inSettingsSubPage = selectedTab == 3 && settingsDestination != SettingsDestination.Home
        fun toolsBack() {
            toolsDestination =
                when (val current = toolsDestination) {
                    is ToolsDestination.Peer -> ToolsDestination.Tailscale
                    is ToolsDestination.Inbox -> ToolsDestination.Tailscale
                    ToolsDestination.Transfers -> ToolsDestination.Tailscale
                    is ToolsDestination.ReportDetail -> ToolsDestination.Reports(current.kind)
                    is ToolsDestination.ReportText -> ToolsDestination.ReportDetail(current.kind, current.id)
                    is ToolsDestination.CaptureDetail -> ToolsDestination.CaptureRequests()
                    is ToolsDestination.PausedMessage -> ToolsDestination.Breakpoints
                    is ToolsDestination.ProcessingRule -> ToolsDestination.Processing
                    is ToolsDestination.Replay -> ToolsDestination.CaptureDetail(current.id)
                    is ToolsDestination.StreamInject -> ToolsDestination.CaptureRequests()
                    ToolsDestination.Capture -> ToolsDestination.Home
                    is ToolsDestination.CaptureRequests -> ToolsDestination.Capture
                    ToolsDestination.CaptureDomains -> ToolsDestination.Capture
                    ToolsDestination.CaptureCertificate -> ToolsDestination.Capture
                    ToolsDestination.CaptureOptions -> ToolsDestination.Capture
                    ToolsDestination.MitmConfig -> ToolsDestination.Capture
                    ToolsDestination.Processing -> ToolsDestination.Capture
                    ToolsDestination.ScriptStorage -> ToolsDestination.Capture
                    ToolsDestination.Breakpoints -> ToolsDestination.Capture
                    is ToolsDestination.Composer -> ToolsDestination.Capture
                    ToolsDestination.Collection -> ToolsDestination.Capture
                    ToolsDestination.Throttle -> ToolsDestination.Capture
                    else -> ToolsDestination.Home
                }
        }
        fun profileBack() {
            profileSubPage =
                when (val current = profileSubPage) {
                    is ProfileSubPage.Editor -> ProfileSubPage.Detail(current.profileId)
                    is ProfileSubPage.Subscriptions -> ProfileSubPage.Detail(current.profileId)
                    else -> ProfileSubPage.None
                }
        }
        LaunchedEffect(dashboardState.serviceStatus) {
            if (dashboardState.serviceStatus == Status.Started) {
                backend.tailscale.subscribe()
                backend.openVpn.subscribe()
                backend.openConnect.subscribe()
                backend.usbip.subscribe()
            } else {
                backend.tailscale.cancel()
                backend.openVpn.cancel()
                backend.openConnect.cancel()
                backend.usbip.cancel()
                backend.networkQuality.onVpnDisconnected()
                backend.stun.onVpnDisconnected()
                backend.ping.stopPing()
            }
        }
        DisposableEffect(Unit) {
            onDispose {
                backend.tailscale.cancel()
                backend.openVpn.cancel()
                backend.openConnect.cancel()
                backend.usbip.cancel()
            }
        }
        BackHandler(enabled = inSubPage) { subPage = DashboardSubPage.None }
        BackHandler(enabled = inProfileSubPage) { profileBack() }
        BackHandler(enabled = inToolsSubPage) { toolsBack() }
        BackHandler(enabled = inSettingsSubPage) { settingsDestination = SettingsDestination.Home }
        Scaffold(
            topBar = {
                SmallTopAppBar(
                    title =
                        when {
                            inSubPage -> subPage.title
                            inProfileSubPage -> profileSubPage.title
                            inToolsSubPage -> toolsDestination.title
                            inSettingsSubPage -> settingsDestination.title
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
                        } else if (inToolsSubPage) {
                            IconButton(onClick = { toolsBack() }) {
                                Icon(imageVector = MiuixIcons.Back, contentDescription = "返回")
                            }
                        } else if (inSettingsSubPage) {
                            IconButton(onClick = { settingsDestination = SettingsDestination.Home }) {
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
                                if (index != 2) toolsDestination = ToolsDestination.Home
                                if (index != 3) settingsDestination = SettingsDestination.Home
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
                    2 ->
                        when (val current = toolsDestination) {
                            ToolsDestination.Home ->
                                ToolsHomePage(
                                    backend = backend,
                                    serviceStatus = dashboardState.serviceStatus,
                                    onOpen = { toolsDestination = it },
                                )
                            ToolsDestination.Quality ->
                                NetworkQualityPage(
                                    backend = backend,
                                    running = dashboardState.serviceStatus == Status.Started,
                                    outboundTags = outboundTags,
                                )
                            ToolsDestination.Stun ->
                                StunPage(
                                    backend = backend,
                                    running = dashboardState.serviceStatus == Status.Started,
                                    outboundTags = outboundTags,
                                )
                            ToolsDestination.Dns -> DnsLookupPage(dashboardState.serviceStatus)
                            ToolsDestination.Probe ->
                                EndpointProbePage(dashboardState.serviceStatus, outboundTags)
                            ToolsDestination.RouteMatch -> RouteMatchPage(dashboardState.serviceStatus)
                            ToolsDestination.Tailscale ->
                                TailscalePage(
                                    backend = backend,
                                    onOpenPeer = { endpoint, peerId ->
                                        toolsDestination = ToolsDestination.Peer(endpoint, peerId)
                                    },
                                    onOpenInbox = { toolsDestination = ToolsDestination.Inbox(it) },
                                    onOpenTransfers = { toolsDestination = ToolsDestination.Transfers },
                                )
                            is ToolsDestination.Peer ->
                                TailscalePeerPage(
                                    backend = backend,
                                    endpointTag = current.endpoint,
                                    peerId = current.peerId,
                                    onOpenTransfers = { toolsDestination = ToolsDestination.Transfers },
                                )
                            is ToolsDestination.Inbox -> TaildropInboxPage(backend, current.endpoint)
                            ToolsDestination.Transfers -> TransfersPage()
                            ToolsDestination.OpenVpn -> OpenVpnPage(backend)
                            ToolsDestination.OpenConnect -> OpenConnectPage(backend)
                            ToolsDestination.Usbip ->
                                UsbipPage(
                                    backend = backend,
                                    running = dashboardState.serviceStatus == Status.Started,
                                )
                            ToolsDestination.RuleSets ->
                                RuleSetsPage(
                                    backend = backend,
                                    profiles = profiles,
                                    running = dashboardState.serviceStatus == Status.Started,
                                )
                            is ToolsDestination.Reports ->
                                ReportsListPage(
                                    backend = backend,
                                    kind = current.kind,
                                    onOpenReport = { toolsDestination = ToolsDestination.ReportDetail(current.kind, it) },
                                )
                            is ToolsDestination.ReportDetail ->
                                ReportDetailPage(
                                    backend = backend,
                                    kind = current.kind,
                                    id = current.id,
                                    onOpenText = { name, label ->
                                        toolsDestination =
                                            ToolsDestination.ReportText(current.kind, current.id, name, label)
                                    },
                                    onDeleted = { toolsDestination = ToolsDestination.Reports(current.kind) },
                                )
                            is ToolsDestination.ReportText ->
                                ReportTextPage(backend, current.kind, current.id, current.name)
                            ToolsDestination.Capture ->
                                CaptureHomePage(
                                    backend = backend,
                                    running = dashboardState.serviceStatus == Status.Started,
                                    onOpen = { toolsDestination = it },
                                )
                            is ToolsDestination.CaptureRequests ->
                                CaptureRequestsPage(
                                    backend = backend,
                                    running = dashboardState.serviceStatus == Status.Started,
                                    initialQuery = current.query,
                                    onOpenDetail = { toolsDestination = ToolsDestination.CaptureDetail(it) },
                                    onOpenComposer = { toolsDestination = ToolsDestination.Composer() },
                                )
                            is ToolsDestination.CaptureDetail ->
                                CaptureDetailPage(
                                    backend = backend,
                                    running = dashboardState.serviceStatus == Status.Started,
                                    id = current.id,
                                    onOpenDetail = { toolsDestination = ToolsDestination.CaptureDetail(it) },
                                    onOpenReplay = { toolsDestination = ToolsDestination.Replay(it) },
                                    onOpenInject = { streamId, direction, opcode, websocket ->
                                        toolsDestination =
                                            ToolsDestination.StreamInject(streamId, direction, opcode, websocket)
                                    },
                                )
                            ToolsDestination.CaptureDomains ->
                                CaptureDomainsPage(backend = backend) { host ->
                                    toolsDestination = ToolsDestination.CaptureRequests(host)
                                }
                            ToolsDestination.CaptureCertificate -> CaptureCertificatePage(backend)
                            ToolsDestination.CaptureOptions -> CaptureOptionsPage(backend)
                            ToolsDestination.MitmConfig -> MitmConfigPage(backend)
                            ToolsDestination.Processing ->
                                ProcessingPage(backend = backend) { section, kind, index ->
                                    toolsDestination = ToolsDestination.ProcessingRule(section, kind, index)
                                }
                            is ToolsDestination.ProcessingRule ->
                                ProcessingRulePage(
                                    backend = backend,
                                    running = dashboardState.serviceStatus == Status.Started,
                                    section = current.section,
                                    kind = current.kind,
                                    index = current.index,
                                )
                            ToolsDestination.ScriptStorage -> ScriptStoragePage(backend)
                            ToolsDestination.Breakpoints ->
                                BreakpointsPage(backend = backend) { toolsDestination = ToolsDestination.PausedMessage(it) }
                            is ToolsDestination.PausedMessage ->
                                PausedMessagePage(
                                    backend = backend,
                                    id = current.id,
                                    onResolved = { toolsDestination = ToolsDestination.Breakpoints },
                                )
                            is ToolsDestination.Composer ->
                                ComposerPage(
                                    backend = backend,
                                    running = dashboardState.serviceStatus == Status.Started,
                                    templateId = current.templateId,
                                    onSent = { toolsDestination = ToolsDestination.CaptureDetail(it) },
                                )
                            is ToolsDestination.Replay ->
                                ReplayPage(
                                    backend = backend,
                                    running = dashboardState.serviceStatus == Status.Started,
                                    id = current.id,
                                    onSent = { toolsDestination = ToolsDestination.CaptureDetail(it) },
                                )
                            is ToolsDestination.StreamInject ->
                                StreamInjectPage(
                                    backend = backend,
                                    running = dashboardState.serviceStatus == Status.Started,
                                    streamId = current.streamId,
                                    direction = current.direction,
                                    opcode = current.opcode,
                                    websocket = current.websocket,
                                    onSent = { toolsDestination = ToolsDestination.CaptureRequests() },
                                )
                            ToolsDestination.Collection ->
                                CollectionPage(backend = backend) { toolsDestination = ToolsDestination.Composer(it) }
                            ToolsDestination.Throttle -> ThrottlePage(backend)
                        }
                    else ->
                        when (settingsDestination) {
                            SettingsDestination.Home ->
                                SettingsHomePage(onOpen = { settingsDestination = it })
                            SettingsDestination.Appearance ->
                                AppearancePage(
                                    themeName = themeName,
                                    onThemeChange = { next ->
                                        themeName = next
                                        themeScope.launch {
                                            runCatching { saveUiPreferences(context, mapOf("theme" to next)) }
                                        }
                                    },
                                )
                            SettingsDestination.Service ->
                                ServiceSettingsPage(backend, dashboardState.serviceStatus)
                            SettingsDestination.Core ->
                                CoreSettingsPage(backend, dashboardState.serviceStatus)
                            SettingsDestination.Access -> AccessPage(backend)
                            SettingsDestination.Backup ->
                                BackupPage(
                                    backend = backend,
                                    onPreferencesRestored = {
                                        themeName = readUiPreferences(context)["theme"] as? String ?: "system"
                                    },
                                )
                        }
                }
                if (importNotice != null) {
                    Card(
                        modifier =
                            Modifier
                                .align(Alignment.TopCenter)
                                .fillMaxWidth()
                                .padding(16.dp),
                    ) {
                        Column(
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                        Text(
                            text = importNotice.orEmpty(),
                            modifier = Modifier.heightIn(max = 160.dp).verticalScroll(rememberScrollState()),
                        )
                        Button(onClick = onDismissImportMessage) { Text(text = "知道了") }
                        }
                    }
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
                Column(
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                Text(text = "服务状态：${statusLabel(state.serviceStatus)}", fontWeight = FontWeight.Bold)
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
        }
        if (state.clashModeVisible && state.clashModes.size > 1) {
            item {
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                    Text(text = "路由模式", fontWeight = FontWeight.Bold)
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
                    Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
                    Text(text = shownError)
                    }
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
                Text(text = when (state.serviceStatus) { Status.Starting -> "启动中"; Status.Stopping -> "停止中"; Status.Started -> "停止"; Status.Stopped -> "启动" })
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
