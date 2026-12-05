package io.nekohasekai.sfa.miuix

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.nekohasekai.libbox.Libbox
import io.nekohasekai.sfa.constant.Status
import io.nekohasekai.sfa.database.Settings
import io.nekohasekai.sfa.utils.RemoteControlManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.Button
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.TabRow
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.basic.TextField
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.extended.ChevronForward
import top.yukonga.miuix.kmp.preference.SwitchPreference
import top.yukonga.miuix.kmp.window.WindowDialog

// Shared readers for the Map values returned by BoxCapture.invoke.
internal fun Map<String, Any?>?.str(key: String): String = this?.get(key)?.toString().orEmpty()

internal fun Map<String, Any?>?.bool(key: String): Boolean = this?.get(key) == true

internal fun Map<String, Any?>?.long(key: String): Long = (this?.get(key) as? Number)?.toLong() ?: 0L

@Suppress("UNCHECKED_CAST")
internal fun Map<String, Any?>?.obj(key: String): Map<String, Any?> =
    (this?.get(key) as? Map<String, Any?>).orEmpty()

@Suppress("UNCHECKED_CAST")
internal fun Map<String, Any?>?.rows(key: String): List<Map<String, Any?>> =
    (this?.get(key) as? List<*>)?.mapNotNull { it as? Map<String, Any?> }.orEmpty()

internal fun Map<String, Any?>?.strings(key: String): List<String> =
    (this?.get(key) as? List<*>)?.map { it.toString() }.orEmpty()

@Suppress("UNCHECKED_CAST")
internal fun Any?.asMap(): Map<String, Any?> = (this as? Map<String, Any?>).orEmpty()

internal fun headerLines(headers: List<Map<String, Any?>>): String =
    headers.joinToString("\n") { "${it.str("name")}: ${it.str("value")}" }

internal fun parseHeaderLines(text: String): List<Map<String, Any?>> =
    text.lines().mapNotNull { line ->
        val trimmed = line.trim()
        if (trimmed.isEmpty()) return@mapNotNull null
        val split = trimmed.indexOf(':')
        require(split > 0) { "请求头格式应为 名称: 值" }
        mapOf("name" to trimmed.substring(0, split).trim(), "value" to trimmed.substring(split + 1).trim())
    }

internal fun copyText(context: Context, text: String) {
    val clipboard = context.getSystemService(ClipboardManager::class.java)
    clipboard?.setPrimaryClip(ClipData.newPlainText("B-box", text))
}

@Composable
internal fun CaptureLocalOnly(): Boolean {
    val remoteServer by RemoteControlManager.remoteServer.collectAsStateWithLifecycle()
    if (remoteServer != null) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(text = "抓包仅适用于本地服务，远程会话中不可用。")
                    }
                }
            }
        }
        return true
    }
    return false
}

@Composable
internal fun CaptureHomePage(backend: MiuixBackend, running: Boolean, onOpen: (ToolsDestination) -> Unit) {
    if (CaptureLocalOnly()) return
    val scope = rememberCoroutineScope()
    var active by remember { mutableStateOf(false) }
    var mitmActive by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var message by remember { mutableStateOf<String?>(null) }
    var confirmClear by remember { mutableStateOf(false) }

    fun refresh() {
        scope.launch {
            try {
                val snapshot = withContext(Dispatchers.IO) {
                    backend.capture.invoke("capture.snapshot", mapOf("limit" to 1, "query" to "")).asMap()
                }
                val state = snapshot.obj("state")
                active = state.bool("active")
                mitmActive = state.bool("mitmActive")
                error = state.str("error").ifEmpty { null }
            } catch (failure: Exception) {
                error = failure.message ?: failure.toString()
            }
        }
    }

    LaunchedEffect(running) { refresh() }

    fun act(method: String, done: String) {
        if (busy) return
        busy = true
        message = null
        scope.launch {
            try {
                withContext(Dispatchers.IO) { backend.capture.invoke(method, emptyMap()) }
                message = done
                refresh()
            } catch (failure: Exception) {
                error = failure.message ?: failure.toString()
            } finally {
                busy = false
            }
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(text = "记录状态：${if (active) "记录中" else "未记录"}")
                Text(text = "服务状态：${if (running) "运行中" else "未运行"}")
                if (mitmActive) Text(text = "MITM 解密正在当前连接中使用。")
                Text(text = "记录从新的请求或流开始；停止记录后已有连接继续运行，记录保留到手动清空。")
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = { act(if (active) "capture.stop" else "capture.start", if (active) "已停止记录" else "已开始记录") },
                        enabled = !busy && (active || running),
                        modifier = Modifier.weight(1f),
                    ) { Text(text = if (active) "停止记录" else "开始记录") }
                    TextButton(text = "刷新", onClick = { refresh() }, enabled = !busy, modifier = Modifier.weight(1f))
                }
                TextButton(text = "清空记录", onClick = { confirmClear = true }, enabled = !busy, modifier = Modifier.fillMaxWidth())
                if (!running) Text(text = "先启动本地服务，才能开始记录。")
                }
            }
        }
        if (error != null) item { Card(modifier = Modifier.fillMaxWidth()) { Text(text = error.orEmpty(), modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) } }
        if (message != null) item { Card(modifier = Modifier.fillMaxWidth()) { Text(text = message.orEmpty(), modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) } }
        item {
            Card(modifier = Modifier.fillMaxWidth()) {
                Text(text = "记录", fontWeight = FontWeight.Bold, modifier = Modifier.padding(start = 16.dp, top = 12.dp, end = 16.dp, bottom = 4.dp))
                CaptureRow("请求记录", "查看、搜索与导出已记录的请求") { onOpen(ToolsDestination.CaptureRequests()) }
                CaptureRow("抓包域名", "从记录与可见的 TLS/QUIC 名称提取域名") { onOpen(ToolsDestination.CaptureDomains) }
                CaptureRow("组包发送", "组装并发送一个请求") { onOpen(ToolsDestination.Composer()) }
                CaptureRow("保存的请求", "可复用的请求模板") { onOpen(ToolsDestination.Collection) }
            }
        }
        item {
            Card(modifier = Modifier.fillMaxWidth()) {
                Text(text = "解密与设置", fontWeight = FontWeight.Bold, modifier = Modifier.padding(start = 16.dp, top = 12.dp, end = 16.dp, bottom = 4.dp))
                CaptureRow("MITM 证书", "生成、安装与导出抓包 CA") { onOpen(ToolsDestination.CaptureCertificate) }
                CaptureRow("MITM 解密", "当前配置的解密域名与开关") { onOpen(ToolsDestination.MitmConfig) }
                CaptureRow("抓包设置", "端口、应用、体大小与原始 TCP") { onOpen(ToolsDestination.CaptureOptions) }
            }
        }
        item {
            Card(modifier = Modifier.fillMaxWidth()) {
                Text(text = "处理", fontWeight = FontWeight.Bold, modifier = Modifier.padding(start = 16.dp, top = 12.dp, end = 16.dp, bottom = 4.dp))
                CaptureRow("处理规则", "改写、Map 与脚本规则（当前配置）") { onOpen(ToolsDestination.Processing) }
                CaptureRow("脚本存储", "脚本的持久化存储命名空间") { onOpen(ToolsDestination.ScriptStorage) }
                CaptureRow("断点", "暂停匹配的请求或响应") { onOpen(ToolsDestination.Breakpoints) }
                CaptureRow("弱网模拟", "带宽上限与附加延迟") { onOpen(ToolsDestination.Throttle) }
            }
        }
    }

    WindowDialog(
        show = confirmClear,
        title = "清空记录",
        summary = "清空全部抓包记录？保存的请求模板不受影响。",
        onDismissRequest = { confirmClear = false },
    ) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            TextButton(text = "取消", onClick = { confirmClear = false }, modifier = Modifier.weight(1f))
            TextButton(
                text = "清空",
                onClick = {
                    confirmClear = false
                    act("capture.clear", "记录已清空")
                },
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@Composable
internal fun CaptureRow(title: String, summary: String, onClick: () -> Unit) {
    BasicComponent(
        title = title,
        summary = summary,
        endActions = { Icon(imageVector = MiuixIcons.ChevronForward, contentDescription = null) },
        onClick = onClick,
    )
}

@Composable
internal fun CaptureRequestsPage(
    backend: MiuixBackend,
    running: Boolean,
    initialQuery: String,
    onOpenDetail: (String) -> Unit,
    onOpenComposer: () -> Unit,
) {
    if (CaptureLocalOnly()) return
    val scope = rememberCoroutineScope()
    var query by remember { mutableStateOf(initialQuery) }
    var appliedQuery by remember { mutableStateOf(initialQuery) }
    var records by remember { mutableStateOf<List<Map<String, Any?>>>(emptyList()) }
    var loaded by remember { mutableStateOf(false) }
    var versions by remember { mutableStateOf<Map<String, Any?>>(emptyMap()) }
    var active by remember { mutableStateOf(false) }
    var hasMore by remember { mutableStateOf(false) }
    var limit by remember { mutableStateOf(50) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var message by remember { mutableStateOf<String?>(null) }
    var confirmClear by remember { mutableStateOf(false) }

    fun load() {
        if (busy) return
        busy = true
        scope.launch {
            try {
                val result = withContext(Dispatchers.IO) {
                    backend.capture.invoke(
                        "capture.query",
                        mapOf(
                            "query" to appliedQuery,
                            "filter" to "All",
                            "sort" to "Created",
                            "limit" to limit,
                            "parents" to emptyMap<String, String>(),
                            "known" to versions,
                        ),
                    ).asMap()
                }
                val page = result.obj("page")
                val byId = records.associateBy { it.str("id") }.toMutableMap()
                page.rows("items").forEach { byId[it.str("id")] = it }
                val ids = page.strings("ids")
                records = if (ids.isEmpty()) page.rows("items") else ids.mapNotNull { byId[it] }
                versions = page.obj("versions")
                hasMore = page.bool("hasMore")
                active = result.obj("state").bool("active")
                error = null
            } catch (failure: Exception) {
                error = failure.message ?: failure.toString()
            } finally {
                busy = false
                loaded = true
            }
        }
    }

    LaunchedEffect(appliedQuery, limit) { load() }
    LaunchedEffect(active) {
        while (active) {
            delay(2000)
            load()
        }
    }

    fun act(method: String, args: Map<String, Any?>, done: String) {
        if (busy) return
        busy = true
        message = null
        scope.launch {
            try {
                val result = withContext(Dispatchers.IO) { backend.capture.invoke(method, args) }
                message = if (method == "capture.import.har" && result != null) {
                    val map = result.asMap()
                    "已导入 ${map.long("imported")} 条请求" +
                        if (map.long("skipped") > 0) "（跳过 ${map.long("skipped")} 条）" else ""
                } else {
                    done
                }
                versions = emptyMap()
                load()
            } catch (failure: Exception) {
                error = failure.message ?: failure.toString()
            } finally {
                busy = false
            }
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(text = if (active) "记录中" else "未记录")
                TextField(
                    value = query,
                    onValueChange = { query = it },
                    label = "搜索（域名、URL、方法等）",
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = {
                            appliedQuery = query
                            limit = 50
                            versions = emptyMap()
                        },
                        enabled = !busy,
                        modifier = Modifier.weight(1f),
                    ) { Text(text = "搜索") }
                    TextButton(text = "刷新", onClick = { load() }, enabled = !busy, modifier = Modifier.weight(1f))
                    TextButton(text = "组包", onClick = onOpenComposer, enabled = !busy, modifier = Modifier.weight(1f))
                }
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextButton(
                        text = if (active) "停止记录" else "开始记录",
                        onClick = { act(if (active) "capture.stop" else "capture.start", emptyMap(), if (active) "已停止记录" else "已开始记录") },
                        enabled = !busy && (active || running),
                        modifier = Modifier.weight(1f),
                    )
                    TextButton(text = "清空", onClick = { confirmClear = true }, enabled = !busy, modifier = Modifier.weight(1f))
                }
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextButton(
                        text = "导出 HAR",
                        onClick = { act("capture.export", mapOf("format" to "har", "query" to appliedQuery), "HAR 已导出") },
                        enabled = !busy && records.isNotEmpty(),
                        modifier = Modifier.weight(1f),
                    )
                    TextButton(
                        text = "导入 HAR",
                        onClick = { act("capture.import.har", emptyMap(), "导入完成") },
                        enabled = !busy,
                        modifier = Modifier.weight(1f),
                    )
                }
                }
            }
        }
        if (error != null) item { Card(modifier = Modifier.fillMaxWidth()) { Text(text = error.orEmpty(), modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) } }
        if (message != null) item { Card(modifier = Modifier.fillMaxWidth()) { Text(text = message.orEmpty(), modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) } }
        if (!loaded) {
            item { Card(modifier = Modifier.fillMaxWidth()) { Text(text = "正在加载记录…", modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) } }
        } else if (records.isEmpty()) {
            item { Card(modifier = Modifier.fillMaxWidth()) { Text(text = "没有符合条件的记录。", modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) } }
        }
        items(records, key = { it.str("id") }) { item ->
            Card(modifier = Modifier.fillMaxWidth()) {
                BasicComponent(
                    title = item.str("url").ifEmpty { "（无 URL）" },
                    summary = buildString {
                        append(item.str("method"))
                        val status = item.long("status")
                        if (status > 0) append(" · $status")
                        if (item.bool("domainOnly")) append(" · 仅域名")
                        if (!item.bool("complete")) append(" · 进行中")
                        append(" · ${item.long("durationMs")} ms")
                        append(" · ${formatBytes(item.long("bytes"))}")
                        val protocol = item.str("protocol")
                        if (protocol.isNotEmpty()) append(" · $protocol")
                        val itemError = item.str("error")
                        if (itemError.isNotEmpty()) append("\n$itemError")
                    },
                    endActions = { Icon(imageVector = MiuixIcons.ChevronForward, contentDescription = null) },
                    onClick = { onOpenDetail(item.str("id")) },
                )
            }
        }
        if (hasMore) {
            item {
                Button(onClick = { limit += 50 }, enabled = !busy, modifier = Modifier.fillMaxWidth()) {
                    Text(text = "加载更多")
                }
            }
        }
    }

    WindowDialog(
        show = confirmClear,
        title = "清空记录",
        summary = "清空全部抓包记录？",
        onDismissRequest = { confirmClear = false },
    ) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            TextButton(text = "取消", onClick = { confirmClear = false }, modifier = Modifier.weight(1f))
            TextButton(
                text = "清空",
                onClick = {
                    confirmClear = false
                    act("capture.clear", emptyMap(), "记录已清空")
                },
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@Composable
internal fun CaptureDetailPage(
    backend: MiuixBackend,
    running: Boolean,
    id: String,
    onOpenDetail: (String) -> Unit,
    onOpenReplay: (String) -> Unit,
    onOpenInject: (String, String, Int, Boolean) -> Unit,
) {
    if (CaptureLocalOnly()) return
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var detail by remember { mutableStateOf<Map<String, Any?>?>(null) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var message by remember { mutableStateOf<String?>(null) }
    var partIndex by remember { mutableStateOf(1) }
    var bodyText by remember { mutableStateOf("") }
    var bodyOffset by remember { mutableStateOf(0L) }
    var bodyHasMore by remember { mutableStateOf(false) }
    var bodyRaw by remember { mutableStateOf(false) }
    val readerId = remember(id) { "miuix-body-$id" }

    fun load() {
        scope.launch {
            try {
                detail = withContext(Dispatchers.IO) {
                    backend.capture.invoke("capture.detail", mapOf("id" to id)).asMap()
                }
                error = null
            } catch (failure: Exception) {
                error = failure.message ?: failure.toString()
            }
        }
    }

    LaunchedEffect(id) { load() }
    DisposableEffect(readerId) {
        onDispose {
            scope.launch {
                runCatching { withContext(Dispatchers.IO) { backend.capture.invoke("capture.body.close", mapOf("readerId" to readerId)) } }
            }
        }
    }

    val current = detail
    val request = current.obj("request")
    val response = current.obj("response")
    val metadata = current.obj("metadata")
    val domainOnly = current.bool("domainOnly") || request.str("method") == "TLS"
    val streamId = metadata.str("streamId")
    val streamActive = current.bool("streamActive")
    val protocol = request.str("protocol")
    val websocket = protocol == "WebSocket" ||
        (response.long("status") == 101L && response.rows("headers").any {
            it.str("name").equals("upgrade", true) && it.str("value").equals("websocket", true)
        })
    val replayable = current != null && !domainOnly && protocol.startsWith("HTTP/")

    fun loadBody(responseSide: Boolean, offset: Long, append: Boolean) {
        if (busy) return
        busy = true
        scope.launch {
            try {
                val page = withContext(Dispatchers.IO) {
                    backend.capture.invoke(
                        "capture.body",
                        mapOf(
                            "readerId" to readerId,
                            "id" to id,
                            "direction" to if (responseSide) "response" else "request",
                            "offset" to offset,
                            "source" to if (bodyRaw) "raw" else "decoded",
                        ),
                    ).asMap()
                }
                val pageError = page.str("error")
                if (pageError.isNotEmpty()) {
                    error = pageError
                } else {
                    val text = page.str("text")
                    bodyText = if (append) bodyText + text else text
                    bodyOffset = page.long("nextOffset")
                    bodyHasMore = page.bool("hasMore")
                    error = null
                }
            } catch (failure: Exception) {
                error = failure.message ?: failure.toString()
            } finally {
                busy = false
            }
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (error != null) item { Card(modifier = Modifier.fillMaxWidth()) { Text(text = error.orEmpty(), modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) } }
        if (message != null) item { Card(modifier = Modifier.fillMaxWidth()) { Text(text = message.orEmpty(), modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) } }
        if (current == null) {
            item { Card(modifier = Modifier.fillMaxWidth()) { Text(text = "正在加载…", modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) } }
        } else {
            item {
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    SelectionContainer {
                        Text(
                            text = buildString {
                                appendLine("URL：${request.str("url")}")
                                appendLine("方法：${request.str("method")}")
                                appendLine("协议：$protocol")
                                appendLine("耗时：${current.long("durationMs")} ms")
                                if (!domainOnly) appendLine("状态：${response.long("status")}")
                                val outbound = metadata.str("outbound")
                                if (outbound.isNotEmpty()) appendLine("出站：$outbound")
                                val rule = metadata.str("rule")
                                if (rule.isNotEmpty()) appendLine("规则：$rule")
                                val packages = metadata.strings("packages")
                                if (packages.isNotEmpty()) appendLine("应用：${packages.joinToString()}")
                                val itemError = current.str("error")
                                if (itemError.isNotEmpty()) appendLine("错误：$itemError")
                                if (streamId.isNotEmpty()) appendLine("流 ID：$streamId")
                                val parentId = metadata.str("parentId")
                                if (parentId.isNotEmpty()) appendLine("父记录：$parentId")
                            },
                        )
                    }
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        TextButton(text = "刷新", onClick = { load() }, enabled = !busy, modifier = Modifier.weight(1f))
                        TextButton(
                            text = "复制 URL",
                            onClick = {
                                copyText(context, request.str("url"))
                                message = "已复制"
                            },
                            modifier = Modifier.weight(1f),
                        )
                    }
                    if (!domainOnly) {
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            TextButton(
                                text = "导出 cURL",
                                onClick = {
                                    scope.launch {
                                        try {
                                            withContext(Dispatchers.IO) {
                                                backend.capture.invoke("capture.export", mapOf("format" to "curl", "id" to id))
                                            }
                                            message = "cURL 已导出"
                                        } catch (failure: Exception) {
                                            error = failure.message ?: failure.toString()
                                        }
                                    }
                                },
                                enabled = !busy,
                                modifier = Modifier.weight(1f),
                            )
                            TextButton(
                                text = "保存到模板",
                                onClick = {
                                    scope.launch {
                                        try {
                                            val preview = current.obj("requestPreview")
                                            val item = mapOf(
                                                "method" to request.str("method"),
                                                "url" to request.str("url"),
                                                "headers" to request.rows("headers").map {
                                                    mapOf("name" to it.str("name"), "value" to it.str("value"))
                                                },
                                                "bodyFormat" to if (preview.str("encoding") == "base64") "Base64" else "Text",
                                                "body" to preview.str("text"),
                                            )
                                            withContext(Dispatchers.IO) {
                                                backend.capture.invoke("capture.collection.save", mapOf("item" to item))
                                            }
                                            message = "已保存到请求模板"
                                        } catch (failure: Exception) {
                                            error = failure.message ?: failure.toString()
                                        }
                                    }
                                },
                                enabled = !busy,
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }
                    if (replayable) {
                        Button(onClick = { onOpenReplay(id) }, enabled = running, modifier = Modifier.fillMaxWidth()) {
                            Text(text = "重放请求")
                        }
                        if (!running) Text(text = "启动服务后才能重放。")
                    }
                    if (streamId.isNotEmpty() && streamActive) {
                        Button(
                            onClick = {
                                onOpenInject(
                                    streamId,
                                    if (metadata.str("direction") == "server") "server" else "client",
                                    metadata.long("opcode").toInt().let { if (it == 2) 2 else 1 },
                                    websocket,
                                )
                            },
                            enabled = running,
                            modifier = Modifier.fillMaxWidth(),
                        ) { Text(text = "注入消息") }
                    }
                    val parentId = metadata.str("parentId")
                    if (parentId.isNotEmpty()) {
                        TextButton(text = "打开父记录", onClick = { onOpenDetail(parentId) }, modifier = Modifier.fillMaxWidth())
                    }
                    }
                }
            }
            if (!domainOnly) {
                item {
                    Card(modifier = Modifier.fillMaxWidth()) {
                        TabRow(
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                            tabs = listOf("请求", "响应"),
                            selectedTabIndex = partIndex,
                            onTabSelected = {
                                partIndex = it
                                bodyText = ""
                                bodyOffset = 0
                                bodyHasMore = false
                            },
                        )
                        val messageMap = if (partIndex == 1) response else request
                        val preview = if (partIndex == 1) current.obj("responsePreview") else current.obj("requestPreview")
                        Text(text = "头", fontWeight = FontWeight.Bold, modifier = Modifier.padding(start = 16.dp, top = 4.dp, end = 16.dp, bottom = 4.dp))
                        SelectionContainer(modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)) {
                            Text(text = headerLines(messageMap.rows("headers")).ifEmpty { "（无）" })
                        }
                        val trailers = messageMap.rows("trailers")
                        if (trailers.isNotEmpty()) {
                            Text(text = "尾部头", fontWeight = FontWeight.Bold, modifier = Modifier.padding(start = 16.dp, top = 4.dp, end = 16.dp, bottom = 4.dp))
                            SelectionContainer(modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)) { Text(text = headerLines(trailers)) }
                        }
                        Text(text = "体预览", fontWeight = FontWeight.Bold, modifier = Modifier.padding(start = 16.dp, top = 4.dp, end = 16.dp, bottom = 4.dp))
                        SelectionContainer(modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)) {
                            Text(
                                text = preview.str("text").take(8000).ifEmpty { "（无预览）" },
                                fontFamily = FontFamily.Monospace,
                                fontSize = 12.sp,
                                modifier = Modifier.heightIn(max = 360.dp).verticalScroll(rememberScrollState()),
                            )
                        }
                        if (preview.bool("hasMore")) Text(text = "预览不完整，可分页读取完整体。", modifier = Modifier.padding(start = 16.dp, top = 4.dp, end = 16.dp, bottom = 4.dp))
                        SwitchPreference(
                            checked = bodyRaw,
                            onCheckedChange = {
                                bodyRaw = it
                                bodyText = ""
                                bodyOffset = 0
                                bodyHasMore = false
                            },
                            title = "读取原始体（不解码）",
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Button(
                                onClick = { loadBody(partIndex == 1, 0, false) },
                                enabled = !busy,
                                modifier = Modifier.weight(1f),
                            ) { Text(text = "读取体") }
                            if (bodyHasMore) {
                                TextButton(
                                    text = "下一页",
                                    onClick = { loadBody(partIndex == 1, bodyOffset, true) },
                                    enabled = !busy,
                                    modifier = Modifier.weight(1f),
                                )
                            }
                        }
                        if (bodyText.isNotEmpty()) {
                            SelectionContainer(modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)) {
                                Text(
                                    text = bodyText.take(30000),
                                    fontFamily = FontFamily.Monospace,
                                    fontSize = 12.sp,
                                    modifier = Modifier.heightIn(max = 360.dp).verticalScroll(rememberScrollState()),
                                )
                            }
                            TextButton(
                                text = "复制已读体",
                                onClick = {
                                    copyText(context, bodyText)
                                    message = "已复制"
                                },
                                modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun CaptureDomainsPage(backend: MiuixBackend, onOpenHost: (String) -> Unit) {
    if (CaptureLocalOnly()) return
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var domains by remember { mutableStateOf<List<String>>(emptyList()) }
    var loaded by remember { mutableStateOf(false) }
    var query by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var message by remember { mutableStateOf<String?>(null) }

    fun load() {
        if (busy) return
        busy = true
        scope.launch {
            try {
                val result = withContext(Dispatchers.IO) {
                    backend.capture.invoke("capture.domains", mapOf("query" to query))
                }
                domains = (result as? List<*>)?.map { it.toString() }.orEmpty()
                error = null
            } catch (failure: Exception) {
                error = failure.message ?: failure.toString()
            } finally {
                busy = false
                loaded = true
            }
        }
    }

    LaunchedEffect(Unit) { load() }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(text = "域名来自保留的请求与可见的 TLS/QUIC 名称；加密的主机名无法恢复。点按域名按它筛选请求。")
                TextField(
                    value = query,
                    onValueChange = { query = it },
                    label = "筛选",
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = { load() }, enabled = !busy, modifier = Modifier.weight(1f)) { Text(text = "刷新") }
                    TextButton(
                        text = "复制全部",
                        onClick = {
                            copyText(context, domains.joinToString("\n"))
                            message = "已复制"
                        },
                        enabled = domains.isNotEmpty(),
                        modifier = Modifier.weight(1f),
                    )
                    TextButton(
                        text = "导出",
                        onClick = {
                            scope.launch {
                                try {
                                    withContext(Dispatchers.IO) {
                                        backend.capture.invoke("capture.export", mapOf("format" to "domains", "query" to query))
                                    }
                                    message = "域名已导出"
                                } catch (failure: Exception) {
                                    error = failure.message ?: failure.toString()
                                }
                            }
                        },
                        enabled = !busy && domains.isNotEmpty(),
                        modifier = Modifier.weight(1f),
                    )
                }
                }
            }
        }
        if (error != null) item { Card(modifier = Modifier.fillMaxWidth()) { Text(text = error.orEmpty(), modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) } }
        if (message != null) item { Card(modifier = Modifier.fillMaxWidth()) { Text(text = message.orEmpty(), modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) } }
        if (!loaded) item { Card(modifier = Modifier.fillMaxWidth()) { Text(text = "正在加载域名…", modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) } }
        if (loaded && domains.isEmpty()) item { Card(modifier = Modifier.fillMaxWidth()) { Text(text = "没有抓到的域名。", modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) } }
        items(domains, key = { it }) { host ->
            Card(modifier = Modifier.fillMaxWidth()) {
                BasicComponent(
                    title = host,
                    summary = "按此域名查看请求",
                    endActions = { Icon(imageVector = MiuixIcons.ChevronForward, contentDescription = null) },
                    onClick = { onOpenHost(host) },
                )
            }
        }
    }
}

@Composable
internal fun CaptureCertificatePage(backend: MiuixBackend) {
    if (CaptureLocalOnly()) return
    val scope = rememberCoroutineScope()
    var state by remember { mutableStateOf<Map<String, Any?>?>(null) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var message by remember { mutableStateOf<String?>(null) }
    var confirmRegenerate by remember { mutableStateOf(false) }

    fun refresh() {
        if (busy) return
        busy = true
        scope.launch {
            try {
                state = withContext(Dispatchers.IO) {
                    backend.capture.invoke("capture.ca.snapshot", emptyMap()).asMap()
                }
                error = null
            } catch (failure: Exception) {
                error = failure.message ?: failure.toString()
            } finally {
                busy = false
            }
        }
    }

    LaunchedEffect(Unit) { refresh() }

    fun run(method: String, done: String) {
        val revision = state.str("revision")
        if (busy || state == null) return
        busy = true
        message = null
        scope.launch {
            try {
                val result = withContext(Dispatchers.IO) {
                    backend.capture.invoke(method, mapOf("revision" to revision))
                }
                if (method == "capture.ca.generate") {
                    state = result.asMap()
                    message = "CA 已生成"
                } else if (result == true) {
                    message = done
                }
                error = null
            } catch (failure: Exception) {
                error = failure.message ?: failure.toString()
            } finally {
                busy = false
            }
        }
    }

    val current = state
    val exists = current.bool("exists")
    val usable = exists && current.bool("valid") && current.bool("keyAvailable")
    val blocked = current.bool("captureActive") || current.bool("mitmActive")
    val trust = when {
        current.bool("systemTrusted") -> "已在系统 CA 存储中"
        current.bool("userTrusted") -> "已在用户 CA 存储中"
        else -> "CA 未安装"
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(text = "HTTPS 解密要求目标应用信任此 CA。带证书固定或自有信任存储的应用可能拒绝它；把这类域名移出 MITM 解密列表。")
                Text(text = if (exists) trust else "没有 MITM 证书")
                Text(text = "信任状态只描述本应用进程，不证明每个目标应用都信任此 CA。")
                if (exists) {
                    SelectionContainer {
                        Text(
                            text = buildString {
                                appendLine("主题：${current.str("subject")}")
                                appendLine("SHA-256：${current.str("fingerprint")}")
                                append("到期：${current.long("expiresAt")}")
                            },
                        )
                    }
                    if (!usable) Text(text = "证书已过期或签名密钥不可用，请重新生成 CA。")
                }
                if (blocked) Text(text = "先停止抓包与本地服务，再更换 MITM 证书。")
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = { if (exists) confirmRegenerate = true else run("capture.ca.generate", "") },
                        enabled = !busy && current != null && !blocked,
                        modifier = Modifier.weight(1f),
                    ) { Text(text = if (exists) "重新生成 CA" else "生成 CA") }
                    TextButton(text = "刷新信任", onClick = { refresh() }, enabled = !busy, modifier = Modifier.weight(1f))
                }
                }
            }
        }
        if (error != null) item { Card(modifier = Modifier.fillMaxWidth()) { Text(text = error.orEmpty(), modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) } }
        if (message != null) item { Card(modifier = Modifier.fillMaxWidth()) { Text(text = message.orEmpty(), modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) } }
        if (exists) {
            item {
                Card(modifier = Modifier.fillMaxWidth()) {
                    Text(text = "安装与导出", fontWeight = FontWeight.Bold, modifier = Modifier.padding(start = 16.dp, top = 12.dp, end = 16.dp, bottom = 4.dp))
                    CaptureRow("导出公开 CA 证书", "只包含公开证书") { run("capture.ca.export", "公开 CA 证书已导出") }
                    CaptureRow("打开证书设置", "在系统设置中安装 CA") { run("capture.ca.install", "已打开证书设置，安装后刷新信任") }
                    CaptureRow("导出系统 CA 模块", "用 Root 管理器安装后重启") { run("capture.ca.module", "CA 模块已导出") }
                    Text(text = "Android 11 及以后先导出证书，再在系统安全设置中选择 CA 证书。系统信任需用 Magisk、KernelSU 或 APatch 安装模块并重启。", modifier = Modifier.padding(start = 16.dp, top = 4.dp, end = 16.dp, bottom = 4.dp))
                    Text(text = "私钥保留在本机，导出只含公开 CA。重新生成后需替换已安装的证书。", modifier = Modifier.padding(start = 16.dp, top = 4.dp, end = 16.dp, bottom = 12.dp))
                }
            }
        }
    }

    WindowDialog(
        show = confirmRegenerate,
        title = "重新生成 CA",
        summary = "重新生成 MITM CA？之后需在 Android 与目标应用中替换旧证书。",
        onDismissRequest = { confirmRegenerate = false },
    ) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            TextButton(text = "取消", onClick = { confirmRegenerate = false }, modifier = Modifier.weight(1f))
            TextButton(
                text = "重新生成",
                onClick = {
                    confirmRegenerate = false
                    run("capture.ca.generate", "")
                },
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@Composable
internal fun CaptureOptionsPage(backend: MiuixBackend) {
    if (CaptureLocalOnly()) return
    val scope = rememberCoroutineScope()
    var revision by remember { mutableStateOf<String?>(null) }
    var ports by remember { mutableStateOf("80, 443, 8080, 8443") }
    var bodyLimit by remember { mutableStateOf("65536") }
    var completeBodies by remember { mutableStateOf(false) }
    var packages by remember { mutableStateOf("") }
    var extractHosts by remember { mutableStateOf(false) }
    var rawTcp by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var message by remember { mutableStateOf<String?>(null) }

    fun load() {
        if (busy) return
        busy = true
        scope.launch {
            try {
                val snapshot = withContext(Dispatchers.IO) {
                    backend.capture.invoke("capture.settings", emptyMap()).asMap()
                }
                val config = snapshot.obj("config")
                revision = snapshot.str("revision")
                ports = (config["ports"] as? List<*>)?.joinToString(", ") ?: "80, 443, 8080, 8443"
                val limit = config.long("bodyLimit")
                completeBodies = limit == -1L
                bodyLimit = if (limit > 0) limit.toString() else "65536"
                packages = config.strings("packages").joinToString(", ")
                extractHosts = config.bool("extractHosts")
                rawTcp = config.bool("rawTCP")
                error = null
            } catch (failure: Exception) {
                error = failure.message ?: failure.toString()
            } finally {
                busy = false
            }
        }
    }

    LaunchedEffect(Unit) { load() }

    fun save() {
        val currentRevision = revision ?: return
        if (busy) return
        busy = true
        message = null
        scope.launch {
            try {
                val portList = ports.split(Regex("[\\s,;]+")).filter { it.isNotEmpty() }.map {
                    it.toIntOrNull()?.takeIf { port -> port in 1..65535 } ?: error("端口必须在 1 到 65535 之间")
                }
                require(portList.isNotEmpty()) { "端口必须在 1 到 65535 之间" }
                val limit = if (completeBodies) -1 else bodyLimit.trim().toIntOrNull()?.takeIf { it >= 1 }
                    ?: error("体上限必须是正整数")
                val packageList = packages.split(Regex("[\\s,;]+")).filter { it.isNotEmpty() }.distinct()
                val saved = withContext(Dispatchers.IO) {
                    backend.capture.invoke(
                        "capture.configure",
                        mapOf(
                            "revision" to currentRevision,
                            "config" to mapOf(
                                "version" to 3,
                                "packages" to packageList,
                                "ports" to portList,
                                "bodyLimit" to limit,
                                "extractHosts" to extractHosts,
                                "rawTCP" to rawTcp,
                            ),
                        ),
                    ).asMap()
                }
                revision = saved.str("revision").ifEmpty { revision }
                message = "已保存"
                error = null
            } catch (failure: Exception) {
                error = failure.message ?: failure.toString()
            } finally {
                busy = false
            }
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Card(modifier = Modifier.fillMaxWidth()) {
                Text(text = "保存在本机。抓包进行中不能修改设置，先停止记录。HTTPS 与 TLS/TCP 解密使用当前配置的 MITM 设置。", modifier = Modifier.padding(start = 16.dp, top = 12.dp, end = 16.dp, bottom = 4.dp))
                SwitchPreference(
                    checked = extractHosts,
                    onCheckedChange = { extractHosts = it },
                    title = "提取 TLS/QUIC 域名",
                    summary = "经本地服务收集可见的 TLS/QUIC 主机名，只保存名称",
                    enabled = !busy,
                )
                SwitchPreference(
                    checked = rawTcp,
                    onCheckedChange = { rawTcp = it },
                    title = "记录原始 TCP",
                    summary = "保存双向非 HTTP TCP 字节",
                    enabled = !busy,
                )
                SwitchPreference(
                    checked = completeBodies,
                    onCheckedChange = { completeBodies = it },
                    title = "保存完整体",
                    enabled = !busy,
                )
                if (!completeBodies) {
                    TextField(
                        value = bodyLimit,
                        onValueChange = { bodyLimit = it },
                        label = "每条消息体上限（字节）",
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
                    )
                }
                TextField(
                    value = ports,
                    onValueChange = { ports = it },
                    label = "抓包端口",
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
                )
                TextField(
                    value = packages,
                    onValueChange = { packages = it },
                    label = "抓包应用包名（逗号分隔，空为全部）",
                    singleLine = false,
                    maxLines = 3,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
                )
                Text(text = "空选择记录经本地服务的全部应用。未知归属不匹配已选应用；共享 UID 的应用共享同一筛选。记录保留到手动清空，体上限只影响保存内容。", modifier = Modifier.padding(start = 16.dp, top = 4.dp, end = 16.dp, bottom = 4.dp))
                Row(
                    modifier = Modifier.fillMaxWidth().padding(start = 16.dp, top = 4.dp, end = 16.dp, bottom = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Button(onClick = { save() }, enabled = !busy && revision != null, modifier = Modifier.weight(1f)) {
                        Text(text = "保存")
                    }
                    TextButton(text = "重新加载", onClick = { load() }, enabled = !busy, modifier = Modifier.weight(1f))
                }
            }
        }
        if (error != null) item { Card(modifier = Modifier.fillMaxWidth()) { Text(text = error.orEmpty(), modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) } }
        if (message != null) item { Card(modifier = Modifier.fillMaxWidth()) { Text(text = message.orEmpty(), modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) } }
    }
}

// Profile-backed MITM and processing editors share these helpers.
internal suspend fun loadSelectedProfile(backend: MiuixBackend): Triple<Long, String, JSONObject> {
    val profileId = Settings.selectedProfile
    require(profileId > 0) { "没有选中的配置" }
    val config = backend.profiles.config(profileId)
    val content = config["content"] as? String ?: error("配置内容为空")
    val revision = config["revision"] as? String ?: error("配置版本为空")
    return Triple(profileId, revision, JSONObject(content))
}

internal suspend fun saveProfileJson(
    backend: MiuixBackend,
    profileId: Long,
    revision: String,
    root: JSONObject,
): Pair<String, JSONObject> {
    val text = root.toString(2)
    Libbox.checkConfig(text)
    val saved = backend.profiles.writeContent(profileId, text, revision)
    val content = saved["content"] as? String ?: text
    return (saved["revision"] as? String ?: revision) to JSONObject(content)
}

internal fun JSONObject.childObject(key: String): JSONObject =
    optJSONObject(key) ?: JSONObject().also { put(key, it) }

internal fun JSONObject.childArray(key: String): JSONArray =
    optJSONArray(key) ?: JSONArray().also { put(key, it) }

internal fun JSONArray.toJsonObjects(): List<JSONObject> =
    (0 until length()).mapNotNull { optJSONObject(it) }

@Composable
internal fun MitmConfigPage(backend: MiuixBackend) {
    if (CaptureLocalOnly()) return
    val scope = rememberCoroutineScope()
    var profileId by remember { mutableStateOf(0L) }
    var revision by remember { mutableStateOf<String?>(null) }
    var root by remember { mutableStateOf<JSONObject?>(null) }
    var enabled by remember { mutableStateOf(false) }
    var hosts by remember { mutableStateOf("") }
    var h2 by remember { mutableStateOf(true) }
    var h3 by remember { mutableStateOf(false) }
    var tcp by remember { mutableStateOf(false) }
    var skipVerify by remember { mutableStateOf(false) }
    var blockQuic by remember { mutableStateOf(true) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var message by remember { mutableStateOf<String?>(null) }

    fun apply(mitm: JSONObject) {
        enabled = mitm.optBoolean("enabled")
        val array = mitm.optJSONArray("hosts")
        hosts = if (array == null) "" else (0 until array.length()).joinToString("\n") { array.optString(it) }
        h2 = mitm.optBoolean("h2", true)
        h3 = mitm.optBoolean("h3")
        tcp = mitm.optBoolean("tcp")
        skipVerify = mitm.optBoolean("skip_server_cert_verify")
        blockQuic = mitm.optBoolean("block_quic", true)
    }

    fun load() {
        if (busy) return
        busy = true
        scope.launch {
            try {
                val (id, rev, json) = withContext(Dispatchers.IO) { loadSelectedProfile(backend) }
                profileId = id
                revision = rev
                root = json
                apply(json.optJSONObject("experimental")?.optJSONObject("mitm") ?: JSONObject())
                error = null
            } catch (failure: Exception) {
                error = failure.message ?: failure.toString()
            } finally {
                busy = false
            }
        }
    }

    LaunchedEffect(Unit) { load() }

    fun save() {
        val currentRoot = root ?: return
        val currentRevision = revision ?: return
        if (busy) return
        busy = true
        message = null
        scope.launch {
            try {
                val mitm = currentRoot.childObject("experimental").childObject("mitm")
                mitm.put("enabled", enabled)
                mitm.put("hosts", JSONArray(hosts.lines().map { it.trim() }.filter { it.isNotEmpty() }))
                mitm.put("h2", h2)
                mitm.put("h3", h3)
                mitm.put("tcp", tcp)
                mitm.put("skip_server_cert_verify", skipVerify)
                mitm.put("block_quic", blockQuic)
                val (nextRevision, saved) = withContext(Dispatchers.IO) {
                    saveProfileJson(backend, profileId, currentRevision, currentRoot)
                }
                revision = nextRevision
                root = saved
                message = "已保存到当前配置"
                error = null
            } catch (failure: Exception) {
                error = failure.message ?: failure.toString()
            } finally {
                busy = false
            }
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Card(modifier = Modifier.fillMaxWidth()) {
                Text(text = "解密设置保存在当前选中的配置中，保存后按配置应用流程生效。", modifier = Modifier.padding(start = 16.dp, top = 12.dp, end = 16.dp, bottom = 4.dp))
                SwitchPreference(checked = enabled, onCheckedChange = { enabled = it }, title = "解密 HTTPS", enabled = !busy)
                SwitchPreference(checked = h2, onCheckedChange = { h2 = it }, title = "MITM over HTTP/2", enabled = !busy)
                SwitchPreference(checked = h3, onCheckedChange = { h3 = it }, title = "MITM over HTTP/3", enabled = !busy)
                SwitchPreference(checked = tcp, onCheckedChange = { tcp = it }, title = "解密 TCP", enabled = !busy)
                SwitchPreference(
                    checked = skipVerify,
                    onCheckedChange = { skipVerify = it },
                    title = "跳过服务器证书验证",
                    enabled = !busy,
                )
                SwitchPreference(
                    checked = blockQuic,
                    onCheckedChange = { blockQuic = it },
                    title = "请求 QUIC 回退到 TCP",
                    enabled = !busy,
                )
                Text(text = "解密域名（每行一个，支持通配与端口；以 - 开头表示排除）", fontWeight = FontWeight.Bold, modifier = Modifier.padding(start = 16.dp, top = 8.dp, end = 16.dp, bottom = 4.dp))
                Card(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp).heightIn(min = 120.dp, max = 240.dp)) {
                    BasicTextField(
                        value = hosts,
                        onValueChange = { hosts = it },
                        enabled = !busy && root != null,
                        textStyle =
                            TextStyle(
                                fontFamily = FontFamily.Monospace,
                                fontSize = 13.sp,
                                color = MiuixTheme.colorScheme.onSurface,
                            ),
                        cursorBrush = SolidColor(MiuixTheme.colorScheme.primary),
                        modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(12.dp),
                    )
                }
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = { save() }, enabled = !busy && root != null, modifier = Modifier.weight(1f)) {
                        Text(text = "保存")
                    }
                    TextButton(text = "重新加载", onClick = { load() }, enabled = !busy, modifier = Modifier.weight(1f))
                }
            }
        }
        if (error != null) item { Card(modifier = Modifier.fillMaxWidth()) { Text(text = error.orEmpty(), modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) } }
        if (message != null) item { Card(modifier = Modifier.fillMaxWidth()) { Text(text = message.orEmpty(), modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) } }
    }
}
