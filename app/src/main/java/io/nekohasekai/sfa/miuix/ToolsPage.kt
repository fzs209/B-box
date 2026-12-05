package io.nekohasekai.sfa.miuix

import android.content.Context
import android.content.Intent
import android.hardware.usb.UsbManager
import android.net.Uri
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.nekohasekai.libbox.Libbox
import io.nekohasekai.sfa.backend.tools.MaxRuntimeOption
import io.nekohasekai.sfa.backend.tools.OpenConnectEndpointData
import io.nekohasekai.sfa.backend.tools.OpenVPNEndpointData
import io.nekohasekai.sfa.backend.tools.TaildropFiles
import io.nekohasekai.sfa.backend.tools.TaildropSendManager
import io.nekohasekai.sfa.backend.tools.TailscaleEndpointData
import io.nekohasekai.sfa.backend.tools.TailscalePeerData
import io.nekohasekai.sfa.constant.Status
import io.nekohasekai.sfa.database.Settings
import io.nekohasekai.sfa.flutter.BoxProfiles
import io.nekohasekai.sfa.flutter.RuleSetUpdateRequest
import io.nekohasekai.sfa.usbip.USBIPManager
import io.nekohasekai.sfa.utils.CommandTarget
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.Button
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.LinearProgressIndicator
import top.yukonga.miuix.kmp.basic.RadioButton
import top.yukonga.miuix.kmp.basic.TabRow
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.basic.TextField
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.extended.ChevronForward
import top.yukonga.miuix.kmp.preference.SwitchPreference
import top.yukonga.miuix.kmp.window.WindowDialog
import top.yukonga.miuix.kmp.theme.MiuixTheme

internal sealed interface ToolsDestination {
    val title: String

    data object Home : ToolsDestination {
        override val title = "工具"
    }

    data object Quality : ToolsDestination {
        override val title = "网络质量"
    }

    data object Stun : ToolsDestination {
        override val title = "STUN 测试"
    }

    data object Dns : ToolsDestination {
        override val title = "DNS 查询"
    }

    data object Probe : ToolsDestination {
        override val title = "端点与 TLS 探测"
    }

    data object RouteMatch : ToolsDestination {
        override val title = "路由匹配测试"
    }

    data object Tailscale : ToolsDestination {
        override val title = "Tailscale"
    }

    data class Peer(val endpoint: String, val peerId: String) : ToolsDestination {
        override val title = "Tailscale 节点"
    }

    data class Inbox(val endpoint: String) : ToolsDestination {
        override val title = "已接收文件"
    }

    data object Transfers : ToolsDestination {
        override val title = "传输"
    }

    data object OpenVpn : ToolsDestination {
        override val title = "OpenVPN"
    }

    data object OpenConnect : ToolsDestination {
        override val title = "OpenConnect"
    }

    data object Usbip : ToolsDestination {
        override val title = "USB/IP"
    }

    data object RuleSets : ToolsDestination {
        override val title = "规则集"
    }

    data class Reports(val kind: String) : ToolsDestination {
        override val title = reportTitle(kind)
    }

    data class ReportDetail(val kind: String, val id: String) : ToolsDestination {
        override val title = reportTitle(kind)
    }

    data class ReportText(val kind: String, val id: String, val name: String, val label: String) : ToolsDestination {
        override val title = label
    }

    data object Capture : ToolsDestination {
        override val title = "抓包与脚本"
    }

    data class CaptureRequests(val query: String = "") : ToolsDestination {
        override val title = "请求记录"
    }

    data class CaptureDetail(val id: String) : ToolsDestination {
        override val title = "请求详情"
    }

    data object CaptureDomains : ToolsDestination {
        override val title = "抓包域名"
    }

    data object CaptureCertificate : ToolsDestination {
        override val title = "MITM 证书"
    }

    data object CaptureOptions : ToolsDestination {
        override val title = "抓包设置"
    }

    data object MitmConfig : ToolsDestination {
        override val title = "MITM 解密"
    }

    data object Processing : ToolsDestination {
        override val title = "处理规则"
    }

    data class ProcessingRule(val section: String, val kind: String, val index: Int) : ToolsDestination {
        override val title = "编辑规则"
    }

    data object ScriptStorage : ToolsDestination {
        override val title = "脚本存储"
    }

    data object Breakpoints : ToolsDestination {
        override val title = "断点"
    }

    data class PausedMessage(val id: String) : ToolsDestination {
        override val title = "暂停的消息"
    }

    data class Composer(val templateId: String = "") : ToolsDestination {
        override val title = "组包发送"
    }

    data class Replay(val id: String) : ToolsDestination {
        override val title = "重放请求"
    }

    data class StreamInject(val streamId: String, val direction: String, val opcode: Int, val websocket: Boolean) : ToolsDestination {
        override val title = "流注入"
    }

    data object Collection : ToolsDestination {
        override val title = "保存的请求"
    }

    data object Throttle : ToolsDestination {
        override val title = "弱网模拟"
    }
}

internal fun reportTitle(kind: String): String =
    when (kind) {
        "crash" -> "崩溃报告"
        "oom" -> "内存报告"
        "power" -> "功耗报告"
        else -> "报告"
    }

internal fun formatBytes(value: Long): String =
    when {
        value < 1024 -> "$value B"
        value < 1024 * 1024 -> String.format("%.1f KiB", value / 1024.0)
        value < 1024L * 1024 * 1024 -> String.format("%.2f MiB", value / (1024.0 * 1024))
        else -> String.format("%.2f GiB", value / (1024.0 * 1024 * 1024))
    }

@Composable
internal fun ToolsHomePage(
    backend: MiuixBackend,
    serviceStatus: Status,
    onOpen: (ToolsDestination) -> Unit,
) {
    val running = serviceStatus == Status.Started
    val tailscaleState by backend.tailscale.uiState.collectAsStateWithLifecycle()
    val openVpnState by backend.openVpn.uiState.collectAsStateWithLifecycle()
    val openConnectState by backend.openConnect.uiState.collectAsStateWithLifecycle()
    val usbipState by backend.usbip.uiState.collectAsStateWithLifecycle()

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Card(modifier = Modifier.fillMaxWidth()) {
                Text(text = "网络诊断", color = MiuixTheme.colorScheme.onSurfaceVariantSummary, modifier = Modifier.padding(start = 16.dp, top = 12.dp, end = 16.dp, bottom = 4.dp))
                ToolRow("网络质量", "延迟、下载与上传容量") { onOpen(ToolsDestination.Quality) }
                ToolRow("STUN 测试", "外部地址与 NAT 类型") { onOpen(ToolsDestination.Stun) }
                ToolRow("路由匹配测试", "目标命中的路由规则") { onOpen(ToolsDestination.RouteMatch) }
                ToolRow("DNS 查询", "经当前配置的 DNS 服务器查询") { onOpen(ToolsDestination.Dns) }
                ToolRow("端点与 TLS 探测", "连接、TLS 与证书信息") { onOpen(ToolsDestination.Probe) }
            }
        }
        item {
            Card(modifier = Modifier.fillMaxWidth()) {
                Text(text = "端点", color = MiuixTheme.colorScheme.onSurfaceVariantSummary, modifier = Modifier.padding(start = 16.dp, top = 12.dp, end = 16.dp, bottom = 4.dp))
                if (!running) {
                    Text(text = "服务未运行，启动后显示端点状态。", color = MiuixTheme.colorScheme.onSurfaceVariantSummary, modifier = Modifier.padding(start = 16.dp, top = 4.dp, end = 16.dp, bottom = 12.dp))
                }
                if (tailscaleState.endpoints.isNotEmpty()) {
                    ToolRow("Tailscale", tailscaleState.endpoints.joinToString { it.endpointTag }) {
                        onOpen(ToolsDestination.Tailscale)
                    }
                }
                if (openVpnState.endpoints.isNotEmpty()) {
                    ToolRow("OpenVPN", openVpnState.endpoints.joinToString { it.endpointTag }) {
                        onOpen(ToolsDestination.OpenVpn)
                    }
                }
                if (openConnectState.endpoints.isNotEmpty()) {
                    ToolRow("OpenConnect", openConnectState.endpoints.joinToString { it.endpointTag }) {
                        onOpen(ToolsDestination.OpenConnect)
                    }
                }
                if (usbipState.servers.isNotEmpty()) {
                    ToolRow("USB/IP", usbipState.servers.joinToString { it.serverTag }) {
                        onOpen(ToolsDestination.Usbip)
                    }
                }
                if (running && tailscaleState.endpoints.isEmpty() && openVpnState.endpoints.isEmpty() &&
                    openConnectState.endpoints.isEmpty() && usbipState.servers.isEmpty()
                ) {
                    Text(text = "当前配置没有端点。", modifier = Modifier.padding(start = 16.dp, top = 4.dp, end = 16.dp, bottom = 12.dp))
                }
            }
        }
        item {
            Card(modifier = Modifier.fillMaxWidth()) {
                Text(text = "抓包与脚本", color = MiuixTheme.colorScheme.onSurfaceVariantSummary, modifier = Modifier.padding(start = 16.dp, top = 12.dp, end = 16.dp, bottom = 4.dp))
                ToolRow("抓包与脚本", "请求记录、MITM、处理规则、断点与重放") { onOpen(ToolsDestination.Capture) }
            }
        }
        item {
            Card(modifier = Modifier.fillMaxWidth()) {
                Text(text = "其他", color = MiuixTheme.colorScheme.onSurfaceVariantSummary, modifier = Modifier.padding(start = 16.dp, top = 12.dp, end = 16.dp, bottom = 4.dp))
                ToolRow("规则集", "更新当前配置的远程规则集") { onOpen(ToolsDestination.RuleSets) }
                ToolRow("崩溃报告", "查看与导出") { onOpen(ToolsDestination.Reports("crash")) }
                ToolRow("内存报告", "查看与导出") { onOpen(ToolsDestination.Reports("oom")) }
                ToolRow("功耗报告", "查看与导出") { onOpen(ToolsDestination.Reports("power")) }
            }
        }
    }
}

@Composable
private fun ToolRow(title: String, summary: String, onClick: () -> Unit) {
    BasicComponent(
        title = title,
        summary = summary,
        endActions = {
            Icon(imageVector = MiuixIcons.ChevronForward, contentDescription = null)
        },
        onClick = onClick,
    )
}

@Composable
internal fun NetworkQualityPage(backend: MiuixBackend, running: Boolean, outboundTags: List<String>) {
    val state by backend.networkQuality.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    var url by remember { mutableStateOf(state.configURL) }
    var outbound by remember { mutableStateOf(state.selectedOutbound) }
    var serial by remember { mutableStateOf(state.serial) }
    var http3 by remember { mutableStateOf(state.http3) }
    var secondsIndex by remember { mutableStateOf(if (state.maxRuntime == MaxRuntimeOption.SIXTY) 1 else 0) }
    var error by remember { mutableStateOf<String?>(null) }

    DisposableEffect(Unit) {
        onDispose { backend.networkQuality.cancelTest() }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Card(modifier = Modifier.fillMaxWidth()) {
                TextField(
                    value = url,
                    onValueChange = { url = it },
                    label = "配置 URL",
                    singleLine = true,
                    readOnly = state.isRunning,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                    modifier = Modifier.fillMaxWidth().padding(start = 16.dp, top = 12.dp, end = 16.dp, bottom = 4.dp),
                )
                if (running) {
                    OutboundSelector(outboundTags, outbound, enabled = !state.isRunning) { outbound = it }
                }
                SwitchPreference(
                    checked = serial,
                    onCheckedChange = { serial = it },
                    title = "串行测试",
                    enabled = !state.isRunning,
                )
                SwitchPreference(
                    checked = http3,
                    onCheckedChange = { http3 = it },
                    title = "HTTP/3",
                    enabled = !state.isRunning,
                )
                Text(text = "时长", color = MiuixTheme.colorScheme.onSurfaceVariantSummary, modifier = Modifier.padding(start = 16.dp, top = 4.dp, end = 16.dp, bottom = 4.dp))
                TabRow(
                    modifier = Modifier.padding(start = 16.dp, top = 4.dp, end = 16.dp, bottom = 12.dp),
                    tabs = listOf("30 s", "60 s"),
                    selectedTabIndex = secondsIndex,
                    onTabSelected = { if (!state.isRunning) secondsIndex = it },
                )
            }
        }
        if (error != null) {
            item {
                Card(modifier = Modifier.fillMaxWidth()) { Text(text = error.orEmpty(), modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) }
            }
        }
        item {
            Button(
                onClick = {
                    if (state.isRunning) {
                        backend.networkQuality.cancelTest()
                    } else {
                        error = null
                        backend.networkQuality.updateConfigURL(url.trim())
                        backend.networkQuality.selectOutbound(outbound)
                        backend.networkQuality.setSerial(serial)
                        backend.networkQuality.setHttp3(http3)
                        backend.networkQuality.setMaxRuntime(
                            if (secondsIndex == 1) MaxRuntimeOption.SIXTY else MaxRuntimeOption.THIRTY,
                        )
                        backend.networkQuality.requestStartTest(context, running)
                    }
                },
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(text = if (state.isRunning) "停止" else "开始")
            }
        }
        if (state.isRunning) {
            item { LinearProgressIndicator(modifier = Modifier.fillMaxWidth()) }
        }
        if (state.phase >= 0) {
            item {
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(text = "延迟：${state.idleLatencyMs} ms")
                    Text(text = "下载：${String.format("%.2f", state.downloadCapacity / 1_000_000.0)} Mbps")
                    Text(text = "上传：${String.format("%.2f", state.uploadCapacity / 1_000_000.0)} Mbps")
                    Text(text = "下载 RPM：${state.downloadRPM}")
                    Text(text = "上传 RPM：${state.uploadRPM}")
                    }
                }
            }
        }
    }

    WindowDialog(
        show = state.showMeteredWarning,
        title = "网络质量",
        summary = "此测试会在计费网络上传输数据。继续吗？",
        onDismissRequest = { backend.networkQuality.dismissMeteredWarning() },
    ) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            TextButton(
                text = "取消",
                onClick = { backend.networkQuality.dismissMeteredWarning() },
                modifier = Modifier.weight(1f),
            )
            TextButton(
                text = "开始",
                onClick = { backend.networkQuality.confirmMeteredStart(running) },
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@Composable
internal fun StunPage(backend: MiuixBackend, running: Boolean, outboundTags: List<String>) {
    val state by backend.stun.uiState.collectAsStateWithLifecycle()
    var server by remember { mutableStateOf(state.server) }
    var outbound by remember { mutableStateOf(state.selectedOutbound) }

    DisposableEffect(Unit) {
        onDispose { backend.stun.cancelTest() }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Card(modifier = Modifier.fillMaxWidth()) {
                TextField(
                    value = server,
                    onValueChange = { server = it },
                    label = "STUN 服务器",
                    singleLine = true,
                    readOnly = state.isRunning,
                    modifier = Modifier.fillMaxWidth().padding(start = 16.dp, top = 12.dp, end = 16.dp, bottom = 4.dp),
                )
                if (running) {
                    OutboundSelector(outboundTags, outbound, enabled = !state.isRunning) { outbound = it }
                }
            }
        }
        item {
            Button(
                onClick = {
                    if (state.isRunning) {
                        backend.stun.cancelTest()
                    } else {
                        backend.stun.updateServer(server.trim())
                        backend.stun.selectOutbound(outbound)
                        backend.stun.startTest(running)
                    }
                },
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(text = if (state.isRunning) "停止" else "开始")
            }
        }
        if (state.isRunning) {
            item { LinearProgressIndicator(modifier = Modifier.fillMaxWidth()) }
        }
        if (state.phase >= 0) {
            item {
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(text = "外部地址：${state.externalAddr}")
                    Text(text = "延迟：${state.latencyMs} ms")
                    if (state.natTypeSupported) {
                        Text(text = "NAT 映射：${Libbox.formatNATMapping(state.natMapping)}")
                        Text(text = "NAT 过滤：${Libbox.formatNATFiltering(state.natFiltering)}")
                    }
                    }
                }
            }
        }
    }
}

@Composable
private fun OutboundSelector(tags: List<String>, selected: String, enabled: Boolean, onSelect: (String) -> Unit) {
    Text(text = "出站", color = MiuixTheme.colorScheme.onSurfaceVariantSummary, modifier = Modifier.padding(start = 16.dp, top = 8.dp, end = 16.dp, bottom = 4.dp))
    val options = listOf("") + tags.filter { it.isNotEmpty() }
    options.forEach { tag ->
        BasicComponent(
            title = if (tag.isEmpty()) "默认" else tag,
            endActions = {
                RadioButton(selected = selected == tag, onClick = { if (enabled) onSelect(tag) }, enabled = enabled)
            },
            onClick = { if (enabled) onSelect(tag) },
        )
    }
}

@Composable
internal fun TailscalePage(
    backend: MiuixBackend,
    onOpenPeer: (String, String) -> Unit,
    onOpenInbox: (String) -> Unit,
    onOpenTransfers: () -> Unit,
) {
    val state by backend.tailscale.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var error by remember { mutableStateOf<String?>(null) }
    var pendingLogout by remember { mutableStateOf<String?>(null) }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (error != null) {
            item {
                Card(modifier = Modifier.fillMaxWidth()) { Text(text = error.orEmpty(), modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) }
            }
        }
        if (state.endpoints.isEmpty()) {
            item {
                Card(modifier = Modifier.fillMaxWidth()) { Text(text = "没有 Tailscale 端点", modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) }
            }
        }
        items(state.endpoints, key = { it.endpointTag }) { endpoint ->
            TailscaleEndpointCard(
                endpoint = endpoint,
                onOpenUrl = { url ->
                    runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }
                        .onFailure { error = it.message ?: it.toString() }
                },
                onSetExitNode = { stableId ->
                    scope.launch {
                        error =
                            try {
                                withContext(Dispatchers.IO) {
                                    CommandTarget.standaloneClient().setTailscaleExitNode(endpoint.endpointTag, stableId)
                                }
                                null
                            } catch (failure: Exception) {
                                failure.message ?: failure.toString()
                            }
                    }
                },
                onLogout = { pendingLogout = endpoint.endpointTag },
                onOpenPeer = { peerId -> onOpenPeer(endpoint.endpointTag, peerId) },
                onOpenInbox = { onOpenInbox(endpoint.endpointTag) },
                onOpenTransfers = onOpenTransfers,
            )
        }
    }

    WindowDialog(
        show = pendingLogout != null,
        title = "退出登录",
        summary = pendingLogout?.let { "确定退出 $it？" },
        onDismissRequest = { pendingLogout = null },
    ) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            TextButton(text = "取消", onClick = { pendingLogout = null }, modifier = Modifier.weight(1f))
            TextButton(
                text = "退出登录",
                onClick = {
                    val tag = pendingLogout
                    pendingLogout = null
                    if (tag != null) {
                        scope.launch {
                            error =
                                try {
                                    withContext(Dispatchers.IO) {
                                        CommandTarget.standaloneClient().tailscaleLogout(tag)
                                    }
                                    null
                                } catch (failure: Exception) {
                                    failure.message ?: failure.toString()
                                }
                        }
                    }
                },
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@Composable
private fun TailscaleEndpointCard(
    endpoint: TailscaleEndpointData,
    onOpenUrl: (String) -> Unit,
    onSetExitNode: (String) -> Unit,
    onLogout: () -> Unit,
    onOpenPeer: (String) -> Unit,
    onOpenInbox: () -> Unit,
    onOpenTransfers: () -> Unit,
) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Text(text = endpoint.endpointTag, modifier = Modifier.padding(start = 16.dp, top = 12.dp, end = 16.dp, bottom = 4.dp))
        Text(text = "状态：${endpoint.stateText}", color = MiuixTheme.colorScheme.onSurfaceVariantSummary, modifier = Modifier.padding(start = 16.dp, top = 4.dp, end = 16.dp, bottom = 4.dp))
        if (endpoint.networkName.isNotEmpty()) {
            Text(text = "网络：${endpoint.networkName}", color = MiuixTheme.colorScheme.onSurfaceVariantSummary, modifier = Modifier.padding(start = 16.dp, top = 4.dp, end = 16.dp, bottom = 4.dp))
        }
        endpoint.selfPeer?.tailscaleIPs?.takeIf { it.isNotEmpty() }?.let { ips ->
            Text(text = "地址：${ips.joinToString("、")}", color = MiuixTheme.colorScheme.onSurfaceVariantSummary, modifier = Modifier.padding(start = 16.dp, top = 4.dp, end = 16.dp, bottom = 4.dp))
        }
        if (endpoint.authURL.isNotEmpty()) {
            TextButton(text = "登录", onClick = { onOpenUrl(endpoint.authURL) }, modifier = Modifier.fillMaxWidth())
        }
        if (endpoint.canShareFiles) {
            Text(text = "Taildrop", color = MiuixTheme.colorScheme.onSurfaceVariantSummary, modifier = Modifier.padding(start = 16.dp, top = 4.dp, end = 16.dp, bottom = 4.dp))
            ToolRow("已接收文件", "${endpoint.waitingFileCount} 个等待") { onOpenInbox() }
            ToolRow("传输", "发送进度") { onOpenTransfers() }
        }
        Text(text = "出口节点", color = MiuixTheme.colorScheme.onSurfaceVariantSummary, modifier = Modifier.padding(start = 16.dp, top = 4.dp, end = 16.dp, bottom = 4.dp))
        val exitOptions = endpoint.userGroups.flatMap { it.peers }.filter { it.exitNodeOption }
        BasicComponent(
            title = "无",
            endActions = {
                RadioButton(selected = endpoint.exitNode == null, onClick = { onSetExitNode("") })
            },
            onClick = { onSetExitNode("") },
        )
        exitOptions.forEach { peer ->
            BasicComponent(
                title = peer.displayName,
                summary = peer.tailscaleIPs.joinToString(" · "),
                endActions = {
                    RadioButton(
                        selected = endpoint.exitNode?.stableID == peer.stableID,
                        onClick = { onSetExitNode(peer.stableID) },
                    )
                },
                onClick = { onSetExitNode(peer.stableID) },
            )
        }
        endpoint.userGroups.forEach { group ->
            Text(text = group.displayName.ifEmpty { group.loginName }, color = MiuixTheme.colorScheme.onSurfaceVariantSummary, modifier = Modifier.padding(start = 16.dp, top = 8.dp, end = 16.dp, bottom = 4.dp))
            group.peers.forEach { peer ->
                ToolRow(peer.displayName, peer.tailscaleIPs.joinToString(" · ")) { onOpenPeer(peer.id) }
            }
        }
        TextButton(text = "退出登录", onClick = onLogout, modifier = Modifier.fillMaxWidth())
    }
}

@Composable
internal fun TailscalePeerPage(
    backend: MiuixBackend,
    endpointTag: String,
    peerId: String,
    onOpenTransfers: () -> Unit,
) {
    val tailscaleState by backend.tailscale.uiState.collectAsStateWithLifecycle()
    val pingState by backend.ping.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var error by remember { mutableStateOf<String?>(null) }
    var sending by remember { mutableStateOf(false) }
    val peer: TailscalePeerData? =
        tailscaleState.endpoints.firstOrNull { it.endpointTag == endpointTag }
            ?.userGroups?.flatMap { it.peers }?.firstOrNull { it.id == peerId }

    DisposableEffect(Unit) {
        onDispose { backend.ping.stopPing() }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (error != null) {
            item {
                Card(modifier = Modifier.fillMaxWidth()) { Text(text = error.orEmpty(), modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) }
            }
        }
        if (peer == null) {
            item {
                Card(modifier = Modifier.fillMaxWidth()) { Text(text = "节点已断开", modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) }
            }
        } else {
            item {
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(text = peer.displayName)
                    Text(text = "地址：${peer.tailscaleIPs.joinToString("、")}", color = MiuixTheme.colorScheme.onSurfaceVariantSummary)
                    if (peer.os.isNotEmpty()) {
                        Text(text = "系统：${peer.os}", color = MiuixTheme.colorScheme.onSurfaceVariantSummary)
                    }
                    Text(text = "状态：${if (peer.online) "在线" else "离线"}", color = MiuixTheme.colorScheme.onSurfaceVariantSummary)
                    Text(text = "下载：${formatBytes(peer.rxBytes)}", color = MiuixTheme.colorScheme.onSurfaceVariantSummary)
                    Text(text = "上传：${formatBytes(peer.txBytes)}", color = MiuixTheme.colorScheme.onSurfaceVariantSummary)
                    }
                }
            }
            item {
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = {
                            if (pingState.isRunning) {
                                backend.ping.stopPing()
                            } else {
                                val ip = peer.tailscaleIPs.firstOrNull()
                                if (ip == null) {
                                    error = "节点没有地址"
                                } else {
                                    error = null
                                    backend.ping.stopPing()
                                    backend.ping.startPing(endpointTag, ip)
                                }
                            }
                        },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(text = if (pingState.isRunning) "停止 Ping" else "Ping")
                    }
                    if (pingState.isRunning) {
                        LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                    }
                    if (pingState.hasResult) {
                        Text(text = "延迟：${String.format("%.1f", pingState.latencyMs)} ms")
                        Text(
                            text = "路径：${
                                if (pingState.isDirect) {
                                    "直连"
                                } else {
                                    pingState.derpRegionCode.ifEmpty { "中继" }
                                }
                            }",
                        )
                    }
                    if (pingState.error.isNotEmpty()) {
                        Text(text = "错误：${pingState.error}")
                    }
                    }
                }
            }
            if (peer.canReceiveFiles) {
                item {
                    Button(
                        onClick = {
                            if (sending) return@Button
                            sending = true
                            error = null
                            scope.launch {
                                try {
                                    val uri = backend.pickOpenDocument()
                                    if (uri != null) {
                                        val files =
                                            withContext(Dispatchers.IO) {
                                                TaildropSendManager.openURIs(listOf(uri))
                                            }
                                        val id = TaildropSendManager.send(endpointTag, peer.stableID, peer.displayName, files)
                                        if (id >= 0) {
                                            onOpenTransfers()
                                        } else {
                                            files.forEach { it.close() }
                                            error = "发送失败"
                                        }
                                    }
                                } catch (failure: Exception) {
                                    error = failure.message ?: failure.toString()
                                } finally {
                                    sending = false
                                }
                            }
                        },
                        enabled = !sending,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(text = "发送文件")
                    }
                }
            }
            if (peer.sshHostKeys.isNotEmpty()) {
                item {
                    Card(modifier = Modifier.fillMaxWidth()) {
                        Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(text = "SSH 终端在后续阶段迁移。")
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun TaildropInboxPage(backend: MiuixBackend, endpointTag: String) {
    val state by backend.taildrop.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var error by remember { mutableStateOf<String?>(null) }
    var pendingDelete by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(endpointTag) {
        backend.taildrop.subscribe(endpointTag)
        backend.taildrop.markInboxRead(endpointTag)
    }
    DisposableEffect(Unit) {
        onDispose { backend.taildrop.cancel() }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (error != null) {
            item {
                Card(modifier = Modifier.fillMaxWidth()) { Text(text = error.orEmpty(), modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) }
            }
        }
        if (state.files.isEmpty() && state.receiving.isEmpty()) {
            item {
                Card(modifier = Modifier.fillMaxWidth()) { Text(text = "没有已接收文件", modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) }
            }
        }
        items(state.receiving, key = { "r-${it.senderID}-${it.name}" }) { file ->
            Card(modifier = Modifier.fillMaxWidth()) {
                BasicComponent(
                    title = file.name,
                    summary = "${formatBytes(file.receivedBytes)} / ${formatBytes(file.size)}",
                    endActions = {
                        TextButton(
                            text = "取消",
                            onClick = { backend.taildrop.cancelReceiving(endpointTag, file.senderID, file.name) },
                        )
                    },
                )
            }
        }
        items(state.files, key = { "f-${it.name}" }) { file ->
            Card(modifier = Modifier.fillMaxWidth()) {
                BasicComponent(
                    title = file.name,
                    summary = "${formatBytes(file.size)} · ${file.senderName}",
                    endActions = {
                        TextButton(text = "删除", onClick = { pendingDelete = file.name })
                    },
                    onClick = {
                        scope.launch {
                            error =
                                try {
                                    val uri = backend.pickCreateDocument(file.name)
                                    if (uri != null) {
                                        val materialized = TaildropFiles.materialize(endpointTag, file.name)
                                        withContext(Dispatchers.IO) {
                                            context.contentResolver.openOutputStream(uri, "wt")?.use { output ->
                                                materialized.inputStream().use { it.copyTo(output) }
                                            } ?: error("无法保存接收文件")
                                        }
                                    }
                                    null
                                } catch (failure: Exception) {
                                    failure.message ?: failure.toString()
                                }
                        }
                    },
                )
            }
        }
    }

    WindowDialog(
        show = pendingDelete != null,
        title = "删除",
        summary = pendingDelete,
        onDismissRequest = { pendingDelete = null },
    ) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            TextButton(text = "取消", onClick = { pendingDelete = null }, modifier = Modifier.weight(1f))
            TextButton(
                text = "删除",
                onClick = {
                    val name = pendingDelete
                    pendingDelete = null
                    if (name != null) backend.taildrop.delete(endpointTag, name)
                },
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@Composable
internal fun TransfersPage() {
    val sessions by TaildropSendManager.sessions.collectAsStateWithLifecycle()
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (sessions.isEmpty()) {
            item {
                Card(modifier = Modifier.fillMaxWidth()) { Text(text = "没有传输", modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) }
            }
        }
        items(sessions, key = { it.id }) { session ->
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(text = session.peerName)
                session.files.forEach { file ->
                    Text(text = file.name)
                    Text(text = "${formatBytes(file.sentBytes)} / ${formatBytes(file.size)}")
                    LinearProgressIndicator(
                        progress =
                            if (file.completed) {
                                1f
                            } else if (file.size > 0) {
                                (file.sentBytes.toFloat() / file.size).coerceIn(0f, 1f)
                            } else {
                                0f
                            },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                session.errorMessage?.let { message ->
                    SelectionContainer { Text(text = message) }
                }
                TextButton(
                    text = if (session.finished) "完成" else "取消",
                    onClick = {
                        if (session.finished) {
                            TaildropSendManager.dismiss(session.id)
                        } else {
                            TaildropSendManager.cancel(session.id)
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                )
                }
            }
        }
    }
}

@Composable
internal fun OpenVpnPage(backend: MiuixBackend) {
    val state by backend.openVpn.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var error by remember { mutableStateOf<String?>(null) }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (error != null) {
            item {
                Card(modifier = Modifier.fillMaxWidth()) { Text(text = error.orEmpty(), modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) }
            }
        }
        if (state.endpoints.isEmpty()) {
            item {
                Card(modifier = Modifier.fillMaxWidth()) { Text(text = "没有 OpenVPN 端点", modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) }
            }
        }
        items(state.endpoints, key = { it.endpointTag }) { endpoint ->
            OpenVpnEndpointCard(
                endpoint = endpoint,
                onOpenUrl = { url ->
                    runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }
                        .onFailure { error = it.message ?: it.toString() }
                },
                onSubmit = { username, password, secret ->
                    scope.launch {
                        val challenge = endpoint.challenge ?: return@launch
                        error = backend.openVpn.submitChallengeResponse(
                            endpoint.endpointTag,
                            challenge.id,
                            username,
                            password,
                            secret,
                        )
                    }
                },
                onCancel = {
                    val challenge = endpoint.challenge ?: return@OpenVpnEndpointCard
                    scope.launch {
                        error =
                            try {
                                withContext(Dispatchers.IO) {
                                    CommandTarget.standaloneClient().cancelOpenVPNChallenge(endpoint.endpointTag, challenge.id)
                                }
                                null
                            } catch (failure: Exception) {
                                failure.message ?: failure.toString()
                            }
                    }
                },
            )
        }
    }
}

@Composable
private fun OpenVpnEndpointCard(
    endpoint: OpenVPNEndpointData,
    onOpenUrl: (String) -> Unit,
    onSubmit: (String, String, String) -> Unit,
    onCancel: () -> Unit,
) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(text = endpoint.endpointTag)
        Text(text = "状态：${endpoint.stateText}")
        if (endpoint.error.isNotEmpty()) {
            Text(text = "错误：${endpoint.error}")
        }
        endpoint.tunnelInfo?.let { info ->
            if (info.server.isNotEmpty()) Text(text = "服务器：${info.server}", color = MiuixTheme.colorScheme.onSurfaceVariantSummary)
            if (info.ipv4.isNotEmpty()) Text(text = "IPv4：${info.ipv4.joinToString("、")}", color = MiuixTheme.colorScheme.onSurfaceVariantSummary)
            if (info.ipv6.isNotEmpty()) Text(text = "IPv6：${info.ipv6.joinToString("、")}", color = MiuixTheme.colorScheme.onSurfaceVariantSummary)
            if (info.cipher.isNotEmpty()) Text(text = "加密：${info.cipher}", color = MiuixTheme.colorScheme.onSurfaceVariantSummary)
        }
        val challenge = endpoint.challenge
        if (challenge != null) {
            Text(text = "认证", color = MiuixTheme.colorScheme.onSurfaceVariantSummary)
            if (challenge.message.isNotEmpty()) Text(text = challenge.message, color = MiuixTheme.colorScheme.onSurfaceVariantSummary)
            if (challenge.previousError.isNotEmpty()) Text(text = challenge.previousError)
            if (challenge.kind == "open-url") {
                TextButton(text = "打开登录页", onClick = { onOpenUrl(challenge.url) }, modifier = Modifier.fillMaxWidth())
            } else {
                var username by remember(challenge.id) { mutableStateOf(challenge.username) }
                var password by remember(challenge.id) { mutableStateOf("") }
                var secret by remember(challenge.id) { mutableStateOf("") }
                if (challenge.kind == "credentials") {
                    TextField(
                        value = username,
                        onValueChange = { username = it },
                        label = "用户名",
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    TextField(
                        value = password,
                        onValueChange = { password = it },
                        label = "密码",
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                if (challenge.kind == "secret" || challenge.secretMessage.isNotEmpty()) {
                    TextField(
                        value = secret,
                        onValueChange = { secret = it },
                        label = challenge.secretMessage.ifEmpty { "验证码" },
                        singleLine = true,
                        visualTransformation =
                            if (challenge.echo) VisualTransformation.None else PasswordVisualTransformation(),
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    TextButton(text = "取消", onClick = onCancel, modifier = Modifier.weight(1f))
                    Button(
                        onClick = { onSubmit(username, password, secret) },
                        modifier = Modifier.weight(1f),
                    ) {
                        Text(text = "提交")
                    }
                }
            }
        }
        }
    }
}

@Composable
internal fun OpenConnectPage(backend: MiuixBackend) {
    val state by backend.openConnect.uiState.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    var error by remember { mutableStateOf<String?>(null) }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (error != null) {
            item {
                Card(modifier = Modifier.fillMaxWidth()) { Text(text = error.orEmpty(), modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) }
            }
        }
        if (state.endpoints.isEmpty()) {
            item {
                Card(modifier = Modifier.fillMaxWidth()) { Text(text = "没有 OpenConnect 端点", modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) }
            }
        }
        items(state.endpoints, key = { it.endpointTag }) { endpoint ->
            OpenConnectEndpointCard(
                endpoint = endpoint,
                onSubmit = { values ->
                    scope.launch {
                        val challenge = endpoint.authChallenge ?: return@launch
                        error = backend.openConnect.submitAuthFormResponse(endpoint.endpointTag, challenge.id, values)
                    }
                },
                onCancel = {
                    val challenge = endpoint.authChallenge ?: return@OpenConnectEndpointCard
                    backend.openConnect.cancelAuthChallenge(endpoint.endpointTag, challenge.id)
                },
            )
        }
    }
}

@Composable
private fun OpenConnectEndpointCard(
    endpoint: OpenConnectEndpointData,
    onSubmit: (Map<String, String>) -> Unit,
    onCancel: () -> Unit,
) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Text(text = endpoint.endpointTag, modifier = Modifier.padding(start = 16.dp, top = 12.dp, end = 16.dp, bottom = 4.dp))
        Text(text = "状态：${endpoint.stateText}", color = MiuixTheme.colorScheme.onSurfaceVariantSummary, modifier = Modifier.padding(start = 16.dp, top = 4.dp, end = 16.dp, bottom = 4.dp))
        if (endpoint.error.isNotEmpty()) {
            Text(text = "错误：${endpoint.error}", color = MiuixTheme.colorScheme.onSurfaceVariantSummary, modifier = Modifier.padding(start = 16.dp, top = 4.dp, end = 16.dp, bottom = 4.dp))
        }
        endpoint.tunnelInfo?.let { info ->
            if (info.server.isNotEmpty()) Text(text = "服务器：${info.server}", color = MiuixTheme.colorScheme.onSurfaceVariantSummary, modifier = Modifier.padding(start = 16.dp, top = 4.dp, end = 16.dp, bottom = 4.dp))
            if (info.ipv4.isNotEmpty()) Text(text = "IPv4：${info.ipv4.joinToString("、")}", color = MiuixTheme.colorScheme.onSurfaceVariantSummary, modifier = Modifier.padding(start = 16.dp, top = 4.dp, end = 16.dp, bottom = 4.dp))
            if (info.ipv6.isNotEmpty()) Text(text = "IPv6：${info.ipv6.joinToString("、")}", color = MiuixTheme.colorScheme.onSurfaceVariantSummary, modifier = Modifier.padding(start = 16.dp, top = 4.dp, end = 16.dp, bottom = 4.dp))
            if (info.transport.isNotEmpty()) Text(text = "传输：${info.transport}", color = MiuixTheme.colorScheme.onSurfaceVariantSummary, modifier = Modifier.padding(start = 16.dp, top = 4.dp, end = 16.dp, bottom = 4.dp))
        }
        val challenge = endpoint.authChallenge
        if (challenge != null) {
            Text(text = "认证", modifier = Modifier.padding(start = 16.dp, top = 4.dp, end = 16.dp, bottom = 12.dp))
            if (challenge.banner.isNotEmpty()) Text(text = challenge.banner, color = MiuixTheme.colorScheme.onSurfaceVariantSummary, modifier = Modifier.padding(start = 16.dp, top = 4.dp, end = 16.dp, bottom = 4.dp))
            if (challenge.message.isNotEmpty()) Text(text = challenge.message, color = MiuixTheme.colorScheme.onSurfaceVariantSummary, modifier = Modifier.padding(start = 16.dp, top = 4.dp, end = 16.dp, bottom = 4.dp))
            if (challenge.error.isNotEmpty()) Text(text = challenge.error, modifier = Modifier.padding(start = 16.dp, top = 4.dp, end = 16.dp, bottom = 4.dp))
            if (challenge.browser != null) {
                Text(text = "此登录需要在浏览器中完成，Miuix 界面尚未接入浏览器登录，请在原界面完成。", modifier = Modifier.padding(start = 16.dp, top = 4.dp, end = 16.dp, bottom = 4.dp))
                TextButton(text = "取消认证", onClick = onCancel, modifier = Modifier.fillMaxWidth())
            }
            val form = challenge.form
            if (form != null) {
                var values by remember(challenge.id) {
                    mutableStateOf(form.fields.associate { it.submissionKey to it.value })
                }
                form.fields.forEach { field ->
                    if (field.kind == "select") {
                        Text(text = field.label.ifEmpty { field.name }, color = MiuixTheme.colorScheme.onSurfaceVariantSummary, modifier = Modifier.padding(start = 16.dp, top = 8.dp, end = 16.dp, bottom = 4.dp))
                        field.options.forEach { option ->
                            BasicComponent(
                                title = option.label,
                                endActions = {
                                    RadioButton(
                                        selected = values[field.submissionKey] == option.value,
                                        onClick = { values = values + (field.submissionKey to option.value) },
                                    )
                                },
                                onClick = { values = values + (field.submissionKey to option.value) },
                            )
                        }
                    } else {
                        TextField(
                            value = values[field.submissionKey].orEmpty(),
                            onValueChange = { values = values + (field.submissionKey to it) },
                            label = field.label.ifEmpty { field.name },
                            singleLine = true,
                            visualTransformation =
                                if (field.kind == "password") {
                                    PasswordVisualTransformation()
                                } else {
                                    VisualTransformation.None
                                },
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
                        )
                    }
                }
                Row(modifier = Modifier.fillMaxWidth().padding(start = 16.dp, top = 12.dp, end = 16.dp, bottom = 12.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    TextButton(text = "取消", onClick = onCancel, modifier = Modifier.weight(1f))
                    Button(onClick = { onSubmit(values) }, modifier = Modifier.weight(1f)) {
                        Text(text = "提交")
                    }
                }
            }
        }
    }
}

@Composable
internal fun UsbipPage(backend: MiuixBackend, running: Boolean) {
    val state by backend.usbip.uiState.collectAsStateWithLifecycle()
    val providerState by USBIPManager.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    var error by remember { mutableStateOf<String?>(null) }
    var message by remember { mutableStateOf<String?>(null) }
    var devices by remember { mutableStateOf<List<Pair<String, String>>>(emptyList()) }

    fun refreshDevices() {
        val manager = context.getSystemService(Context.USB_SERVICE) as UsbManager
        devices = manager.deviceList.values.map { it.deviceName to (it.productName ?: it.deviceName) }
    }

    LaunchedEffect(Unit) { refreshDevices() }
    LaunchedEffect(running) {
        if (running) backend.usbip.subscribe() else backend.usbip.cancel()
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (error != null) {
            item {
                Card(modifier = Modifier.fillMaxWidth()) { Text(text = error.orEmpty(), modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) }
            }
        }
        if (message != null) {
            item {
                Card(modifier = Modifier.fillMaxWidth()) { Text(text = message.orEmpty(), modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) }
            }
        }
        if (state.servers.isEmpty()) {
            item {
                Card(modifier = Modifier.fillMaxWidth()) { Text(text = "没有 USB/IP 服务器", modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) }
            }
        }
        items(state.servers, key = { it.serverTag }) { server ->
            Card(modifier = Modifier.fillMaxWidth()) {
                Text(text = server.serverTag, modifier = Modifier.padding(start = 16.dp, top = 12.dp, end = 16.dp, bottom = 4.dp))
                if (server.devices.isEmpty()) {
                    Text(text = "没有共享设备", color = MiuixTheme.colorScheme.onSurfaceVariantSummary, modifier = Modifier.padding(start = 16.dp, top = 4.dp, end = 16.dp, bottom = 4.dp))
                }
                server.devices.forEach { device ->
                    Text(text = "${device.product.ifEmpty { device.busId }} · ${device.state}", modifier = Modifier.padding(start = 16.dp, top = 4.dp, end = 16.dp, bottom = 4.dp))
                    Text(text = "总线：${device.busId} · ${device.vendorId}:${device.productId}", color = MiuixTheme.colorScheme.onSurfaceVariantSummary, modifier = Modifier.padding(start = 16.dp, top = 4.dp, end = 16.dp, bottom = 4.dp))
                }
                Text(text = "附加 USB 设备", color = MiuixTheme.colorScheme.onSurfaceVariantSummary, modifier = Modifier.padding(start = 16.dp, top = 4.dp, end = 16.dp, bottom = 4.dp))
                if (devices.isEmpty()) {
                    Text(text = "没有 USB 设备", color = MiuixTheme.colorScheme.onSurfaceVariantSummary, modifier = Modifier.padding(start = 16.dp, top = 4.dp, end = 16.dp, bottom = 4.dp))
                }
                devices.forEach { (deviceName, label) ->
                    BasicComponent(
                        title = label,
                        summary = deviceName,
                        onClick = {
                            error = null
                            message = null
                            val manager = context.getSystemService(Context.USB_SERVICE) as UsbManager
                            val device = manager.deviceList[deviceName]
                            if (device == null) {
                                error = "USB 设备已断开"
                            } else if (!manager.hasPermission(device)) {
                                val intent = android.app.PendingIntent.getBroadcast(
                                    context,
                                    0,
                                    Intent("io.nekohasekai.sfa.USB_PERMISSION"),
                                    android.app.PendingIntent.FLAG_IMMUTABLE,
                                )
                                manager.requestPermission(device, intent)
                                message = "已请求 USB 权限，授权后再次点按附加。"
                            } else {
                                USBIPManager.attach(context, server.serverTag, device)
                                message = "正在附加 $label"
                            }
                        },
                    )
                }
                TextButton(text = "刷新设备", onClick = { refreshDevices() }, modifier = Modifier.fillMaxWidth())
            }
        }
        val provided = providerState.devices
        if (provided.isNotEmpty()) {
            item {
                Card(modifier = Modifier.fillMaxWidth()) {
                    Text(text = "本机提供的设备", color = MiuixTheme.colorScheme.onSurfaceVariantSummary, modifier = Modifier.padding(start = 16.dp, top = 12.dp, end = 16.dp, bottom = 4.dp))
                    provided.forEach { device ->
                        BasicComponent(
                            title = device.label,
                            summary = "${device.state.name}${device.error?.let { " · $it" } ?: ""}",
                            endActions = {
                                TextButton(text = "分离", onClick = { USBIPManager.detach(device.deviceId) })
                            },
                        )
                    }
                }
            }
        }
    }
}

@Composable
internal fun RuleSetsPage(backend: MiuixBackend, profiles: BoxProfiles, running: Boolean) {
    val scope = rememberCoroutineScope()
    var tags by remember { mutableStateOf<List<String>>(emptyList()) }
    var revision by remember { mutableStateOf("") }
    var profileId by remember { mutableStateOf(-1L) }
    var updating by remember { mutableStateOf<Set<String>>(emptySet()) }
    var error by remember { mutableStateOf<String?>(null) }
    var message by remember { mutableStateOf<String?>(null) }

    fun load() {
        scope.launch {
            try {
                val loaded =
                    withContext(Dispatchers.IO) {
                        Settings.dataStore.initialize()
                        val id = Settings.selectedProfile
                        if (id == -1L) {
                            Triple(id, "", emptyList<String>())
                        } else {
                            val config = profiles.config(id)
                            val content = config["formatted"] as? String ?: config["content"] as? String ?: ""
                            val rev = config["revision"] as? String ?: ""
                            Triple(id, rev, remoteRuleSetTags(content))
                        }
                    }
                profileId = loaded.first
                revision = loaded.second
                tags = loaded.third
                error = null
            } catch (failure: Exception) {
                error = failure.message ?: failure.toString()
            }
        }
    }

    LaunchedEffect(Unit) { load() }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (error != null) {
            item {
                Card(modifier = Modifier.fillMaxWidth()) { Text(text = error.orEmpty(), modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) }
            }
        }
        if (message != null) {
            item {
                Card(modifier = Modifier.fillMaxWidth()) { Text(text = message.orEmpty(), modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) }
            }
        }
        item {
            Card(modifier = Modifier.fillMaxWidth()) {
                if (profileId == -1L) {
                    Text(text = "尚未选择配置", color = MiuixTheme.colorScheme.onSurfaceVariantSummary, modifier = Modifier.padding(start = 16.dp, top = 12.dp, end = 16.dp, bottom = 4.dp))
                } else if (tags.isEmpty()) {
                    Text(text = "当前配置没有远程规则集", color = MiuixTheme.colorScheme.onSurfaceVariantSummary, modifier = Modifier.padding(start = 16.dp, top = 12.dp, end = 16.dp, bottom = 4.dp))
                } else {
                    Text(text = "远程规则集", color = MiuixTheme.colorScheme.onSurfaceVariantSummary, modifier = Modifier.padding(start = 16.dp, top = 12.dp, end = 16.dp, bottom = 4.dp))
                    if (!running) {
                        Text(text = "启动本地服务后才能更新规则集。", color = MiuixTheme.colorScheme.onSurfaceVariantSummary, modifier = Modifier.padding(start = 16.dp, top = 4.dp, end = 16.dp, bottom = 4.dp))
                    }
                    tags.forEach { tag ->
                        BasicComponent(
                            title = tag,
                            summary = if (tag in updating) "正在更新…" else null,
                            endActions = {
                                TextButton(
                                    text = "更新",
                                    onClick = {
                                        if (tag in updating) return@TextButton
                                        updating = updating + tag
                                        error = null
                                        message = null
                                        scope.launch {
                                            try {
                                                backend.ruleSets.update(
                                                    RuleSetUpdateRequest(profileId, revision, tag),
                                                )
                                                message = "已更新 $tag"
                                            } catch (failure: Exception) {
                                                error = failure.message ?: failure.toString()
                                            } finally {
                                                updating = updating - tag
                                                load()
                                            }
                                        }
                                    },
                                    enabled = running && tag !in updating,
                                )
                            },
                        )
                    }
                }
                TextButton(text = "刷新", onClick = { load() }, modifier = Modifier.fillMaxWidth())
            }
        }
    }
}

private fun remoteRuleSetTags(content: String): List<String> {
    val body =
        content.replaceFirst(Regex("^\\s*// b-box-local-nodes: \\[[^\\r\\n]*\\]\\r?\\n"), "")
    val root = runCatching { JSONObject(body) }.getOrNull() ?: return emptyList()
    val ruleSets = root.optJSONObject("route")?.optJSONArray("rule_set") ?: return emptyList()
    val tags = mutableListOf<String>()
    for (index in 0 until ruleSets.length()) {
        val entry = ruleSets.optJSONObject(index) ?: continue
        if (entry.optString("type") != "remote") continue
        val tag = entry.opt("tag")
        when (tag) {
            is String -> if (tag.isNotEmpty()) tags.add(tag)
            is org.json.JSONArray -> {
                for (tagIndex in 0 until tag.length()) {
                    val value = tag.optString(tagIndex)
                    if (value.isNotEmpty()) tags.add(value)
                }
            }
        }
    }
    return tags.distinct()
}
