package io.nekohasekai.sfa.miuix

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import io.nekohasekai.sfa.bg.BoxService
import io.nekohasekai.sfa.constant.Status
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.Button
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.LinearProgressIndicator
import top.yukonga.miuix.kmp.basic.RadioButton
import top.yukonga.miuix.kmp.basic.TabRow
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.basic.TextField
import top.yukonga.miuix.kmp.preference.SwitchPreference

/** Mirrors the diagnostics calls in BoxTools.invoke, which need the local running service. */
private fun dashboardServer(serviceStatus: Status): io.nekohasekai.libbox.CommandServer {
    require(serviceStatus == Status.Started) { "Start the local service before running diagnostics" }
    return BoxService.dashboardServer ?: error("Local service is not running")
}

@Composable
private fun LocalServiceNotice(serviceStatus: Status) {
    if (serviceStatus != Status.Started) {
        Card(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
            Text(text = "启动本地服务后才能运行此诊断。")
            }
        }
    }
}

@Composable
internal fun DnsLookupPage(serviceStatus: Status) {
    val scope = rememberCoroutineScope()
    val recordTypes = listOf("A", "AAAA", "CNAME", "TXT", "MX", "NS", "HTTPS", "SRV", "PTR")
    var domain by remember { mutableStateOf("") }
    var recordTypeIndex by remember { mutableStateOf(0) }
    var server by remember { mutableStateOf("") }
    var transports by remember { mutableStateOf<List<Pair<String, String>>>(emptyList()) }
    var disableCache by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var clearing by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var result by remember { mutableStateOf<JSONObject?>(null) }
    var message by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(serviceStatus) {
        if (serviceStatus != Status.Started) {
            transports = emptyList()
            server = ""
            return@LaunchedEffect
        }
        runCatching {
            val raw =
                withContext(Dispatchers.IO) {
                    dashboardServer(serviceStatus).listUIDNSTransports()
                }
            val list = JSONObject(raw).optJSONArray("transports") ?: JSONArray()
            val loaded = mutableListOf<Pair<String, String>>()
            for (index in 0 until list.length()) {
                val item = list.optJSONObject(index) ?: continue
                val tag = item.optString("tag")
                if (tag.isNotEmpty()) loaded.add(tag to item.optString("type"))
            }
            transports = loaded
            if (server.isNotEmpty() && loaded.none { it.first == server }) server = ""
        }
    }

    fun query() {
        val target = domain.trim()
        if (target.isEmpty()) {
            error = "请输入域名"
            result = null
            return
        }
        busy = true
        error = null
        message = null
        scope.launch {
            try {
                val payload =
                    JSONObject().apply {
                        put("domain", target)
                        put("recordType", recordTypes[recordTypeIndex])
                        if (server.isNotEmpty()) put("server", server)
                        put("disableCache", disableCache)
                    }
                val raw =
                    withContext(Dispatchers.IO) {
                        dashboardServer(serviceStatus).queryUIDNS(payload.toString())
                    }
                result = JSONObject(raw)
            } catch (failure: Exception) {
                error = failure.message ?: failure.toString()
                result = null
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
        if (serviceStatus != Status.Started) {
            item { LocalServiceNotice(serviceStatus) }
        }
        item {
            Card(modifier = Modifier.fillMaxWidth()) {
                TextField(
                    value = domain,
                    onValueChange = { domain = it },
                    label = "域名或 IP（PTR）",
                    singleLine = true,
                    enabled = !busy,
                    modifier = Modifier.fillMaxWidth().padding(start = 16.dp, top = 12.dp, end = 16.dp, bottom = 4.dp),
                )
                Text(text = "记录类型", fontWeight = FontWeight.Bold, modifier = Modifier.padding(start = 16.dp, top = 4.dp, end = 16.dp, bottom = 4.dp))
                Box(modifier = Modifier.horizontalScroll(rememberScrollState())) {
                    TabRow(
                        modifier = Modifier.width(680.dp).padding(horizontal = 16.dp, vertical = 8.dp).then(if (busy) Modifier.alpha(0.5f) else Modifier),
                        tabs = recordTypes,
                        selectedTabIndex = recordTypeIndex,
                        onTabSelected = { if (!busy) recordTypeIndex = it },
                    )
                }
                if (serviceStatus == Status.Started) {
                    Text(text = "DNS 服务器", fontWeight = FontWeight.Bold, modifier = Modifier.padding(start = 16.dp, top = 4.dp, end = 16.dp, bottom = 4.dp))
                    BasicComponent(
                        title = "自动（DNS 路由）",
                        endActions = {
                            RadioButton(selected = server.isEmpty(), onClick = { if (!busy) server = "" }, enabled = !busy)
                        },
                        onClick = { if (!busy) server = "" },
                    )
                    transports.forEach { (tag, type) ->
                        BasicComponent(
                            title = if (type.isEmpty()) tag else "$tag ($type)",
                            endActions = {
                                RadioButton(selected = server == tag, onClick = { if (!busy) server = tag }, enabled = !busy)
                            },
                            onClick = { if (!busy) server = tag },
                        )
                    }
                }
                SwitchPreference(
                    checked = disableCache,
                    onCheckedChange = { disableCache = it },
                    title = "禁用缓存",
                    summary = "本次查询绕过 DNS 缓存",
                    enabled = !busy,
                )
                TextButton(
                    text = "清除 DNS 缓存",
                    onClick = {
                        if (clearing) return@TextButton
                        clearing = true
                        scope.launch {
                            try {
                                withContext(Dispatchers.IO) {
                                    dashboardServer(serviceStatus).clearUIDNSCache()
                                }
                                message = "DNS 缓存已清除"
                                error = null
                            } catch (failure: Exception) {
                                error = failure.message ?: failure.toString()
                            } finally {
                                clearing = false
                            }
                        }
                    },
                    enabled = serviceStatus == Status.Started && !clearing,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
        item {
            Button(
                onClick = { query() },
                enabled = !busy && serviceStatus == Status.Started,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(text = if (busy) "查询中" else "查询")
            }
        }
        if (busy) {
            item { LinearProgressIndicator(modifier = Modifier.fillMaxWidth()) }
        }
        if (message != null) {
            item {
                Card(modifier = Modifier.fillMaxWidth()) { Text(text = message.orEmpty(), modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) }
            }
        }
        if (error != null) {
            item {
                Card(modifier = Modifier.fillMaxWidth()) { Text(text = error.orEmpty(), modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) }
            }
        }
        result?.let { json ->
            item {
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
                    val flags =
                        buildList {
                            if (json.optBoolean("authoritative")) add("AA")
                            if (json.optBoolean("recursionAvailable")) add("RA")
                            if (json.optBoolean("truncated")) add("TC")
                        }
                    val serverTag = json.optString("server")
                    val serverType = json.optString("serverType")
                    Text(
                        text =
                            "服务器：$serverTag${if (serverType.isEmpty()) "" else " ($serverType)"} · " +
                                "${json.optInt("durationMs")} ms${if (flags.isEmpty()) "" else " · ${flags.joinToString(" ")}"}",
                    )
                    DnsRecords(json.optJSONArray("answers"), "应答")
                    DnsRecords(json.optJSONArray("authority"), "权威")
                    DnsRecords(json.optJSONArray("additional"), "附加")
                    }
                }
            }
        }
    }
}

@Composable
private fun DnsRecords(records: JSONArray?, title: String) {
    if (records == null || records.length() == 0) return
    Text(text = title, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 8.dp, bottom = 4.dp))
    for (index in 0 until records.length()) {
        val record = records.optJSONObject(index) ?: continue
        SelectionContainer {
            Text(text = record.optString("value").ifEmpty { "—" }, modifier = Modifier.padding(top = 4.dp))
        }
        Text(
            text = "${record.optString("type")} · TTL ${record.optInt("ttl")}s · ${record.optString("name")}",
            modifier = Modifier.padding(bottom = 4.dp),
        )
    }
}

@Composable
internal fun EndpointProbePage(serviceStatus: Status, outboundTags: List<String>) {
    val scope = rememberCoroutineScope()
    val modes = listOf("auto", "tcp", "tls", "http", "https")
    var target by remember { mutableStateOf("") }
    var port by remember { mutableStateOf("") }
    var sni by remember { mutableStateOf("") }
    var modeIndex by remember { mutableStateOf(0) }
    var outbound by remember { mutableStateOf("") }
    var insecure by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var report by remember { mutableStateOf<String?>(null) }

    fun probe() {
        val host = target.trim()
        if (host.isEmpty()) {
            error = "请输入主机、主机:端口或 URL"
            report = null
            return
        }
        val rawPort = port.trim()
        val parsedPort = if (rawPort.isEmpty()) null else rawPort.toIntOrNull()
        if (rawPort.isNotEmpty() && (parsedPort == null || parsedPort !in 1..65535)) {
            error = "端口须在 1 到 65535 之间"
            report = null
            return
        }
        busy = true
        error = null
        scope.launch {
            try {
                val payload =
                    JSONObject().apply {
                        put("target", host)
                        put("mode", modes[modeIndex])
                        if (parsedPort != null) put("port", parsedPort)
                        if (sni.trim().isNotEmpty()) put("sni", sni.trim())
                        if (outbound.isNotEmpty()) put("outbound", outbound)
                        put("insecure", insecure)
                    }
                val raw =
                    withContext(Dispatchers.IO) {
                        dashboardServer(serviceStatus).probeUIEndpoint(payload.toString())
                    }
                report = formatProbeReport(JSONObject(raw))
            } catch (failure: Exception) {
                error = failure.message ?: failure.toString()
                report = null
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
        if (serviceStatus != Status.Started) {
            item { LocalServiceNotice(serviceStatus) }
        }
        item {
            Card(modifier = Modifier.fillMaxWidth()) {
                TextField(
                    value = target,
                    onValueChange = { target = it },
                    label = "目标主机或 URL",
                    singleLine = false,
                    maxLines = 3,
                    readOnly = busy,
                    modifier = Modifier.fillMaxWidth().padding(start = 16.dp, top = 12.dp, end = 16.dp, bottom = 4.dp),
                )
                TextField(
                    value = port,
                    onValueChange = { port = it.filter(Char::isDigit) },
                    label = "端口（可空）",
                    singleLine = true,
                    readOnly = busy,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
                )
                TextField(
                    value = sni,
                    onValueChange = { sni = it },
                    label = "SNI（可空）",
                    singleLine = true,
                    readOnly = busy,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
                )
                Text(text = "模式", fontWeight = FontWeight.Bold, modifier = Modifier.padding(start = 16.dp, top = 4.dp, end = 16.dp, bottom = 4.dp))
                TabRow(
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp).then(if (busy) Modifier.alpha(0.5f) else Modifier),
                    tabs = modes.map { if (it == "auto") "自动" else it.uppercase() },
                    selectedTabIndex = modeIndex,
                    onTabSelected = { if (!busy) modeIndex = it },
                )
                Text(text = "出站", fontWeight = FontWeight.Bold, modifier = Modifier.padding(start = 16.dp, top = 4.dp, end = 16.dp, bottom = 4.dp))
                val options = listOf("") + outboundTags.filter { it.isNotEmpty() }
                options.forEach { tag ->
                    BasicComponent(
                        title = if (tag.isEmpty()) "默认" else tag,
                        endActions = {
                            RadioButton(selected = outbound == tag, onClick = { if (!busy) outbound = tag }, enabled = !busy)
                        },
                        onClick = { if (!busy) outbound = tag },
                    )
                }
                SwitchPreference(
                    checked = insecure,
                    onCheckedChange = { insecure = it },
                    title = "跳过证书验证",
                    enabled = !busy,
                )
            }
        }
        item {
            Button(
                onClick = { probe() },
                enabled = !busy && serviceStatus == Status.Started,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(text = if (busy) "探测中" else "探测")
            }
        }
        if (busy) {
            item { LinearProgressIndicator(modifier = Modifier.fillMaxWidth()) }
        }
        if (error != null) {
            item {
                Card(modifier = Modifier.fillMaxWidth()) { Text(text = error.orEmpty(), modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) }
            }
        }
        report?.let { text ->
            item {
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
                    SelectionContainer { Text(text = text) }
                    }
                }
            }
        }
    }
}

private fun formatProbeReport(result: JSONObject): String {
    val lines = mutableListOf<String>()
    lines.add("端点：${result.optString("host")}:${result.optInt("port")} (${result.optString("mode").uppercase()})")
    lines.add(
        "状态：${if (result.optBoolean("success")) "正常" else "失败（${result.optString("stage").ifEmpty { "probe" }}）"}",
    )
    result.optString("error").takeIf { it.isNotEmpty() }?.let { lines.add("错误：$it") }
    result.optString("outbound").takeIf { it.isNotEmpty() }?.let { outbound ->
        val type = result.optString("outboundType")
        lines.add("出站：$outbound${if (type.isEmpty()) "" else " ($type)"}")
    }
    result.optString("matchedRule").takeIf { it.isNotEmpty() }?.let { lines.add("命中规则：$it") }
    result.optString("remoteAddr").takeIf { it.isNotEmpty() }?.let { lines.add("远程地址：$it") }
    lines.add("总计：${result.optInt("totalMs")} ms")
    if (result.has("dnsMs") && !result.isNull("dnsMs")) lines.add("DNS：${result.optInt("dnsMs")} ms")
    if (result.has("tcpMs") && !result.isNull("tcpMs")) lines.add("TCP：${result.optInt("tcpMs")} ms")
    if (result.has("tlsMs") && !result.isNull("tlsMs")) lines.add("TLS：${result.optInt("tlsMs")} ms")
    if (result.has("httpMs") && !result.isNull("httpMs")) lines.add("HTTP：${result.optInt("httpMs")} ms")
    result.optString("tlsVersion").takeIf { it.isNotEmpty() }?.let { lines.add("TLS 版本：$it") }
    result.optString("cipherSuite").takeIf { it.isNotEmpty() }?.let { lines.add("密码套件：$it") }
    result.optString("alpn").takeIf { it.isNotEmpty() }?.let { lines.add("ALPN：$it") }
    result.optString("sni").takeIf { it.isNotEmpty() }?.let { lines.add("SNI：$it") }
    result.optString("httpStatusText").takeIf { it.isNotEmpty() }?.let {
        lines.add("HTTP：${result.optString("httpProtocol").ifEmpty { "HTTP" }} $it")
    }
    result.optJSONObject("certificate")?.let { cert ->
        cert.optString("subject").takeIf { it.isNotEmpty() }?.let { lines.add("证书主题：$it") }
        cert.optString("issuer").takeIf { it.isNotEmpty() }?.let { lines.add("证书颁发者：$it") }
        cert.optString("notBefore").takeIf { it.isNotEmpty() }?.let { lines.add("生效：$it") }
        cert.optString("notAfter").takeIf { it.isNotEmpty() }?.let { lines.add("到期：$it") }
        val sans = cert.optJSONArray("sans")
        if (sans != null && sans.length() > 0) {
            val values = (0 until sans.length()).map { sans.optString(it) }
            lines.add("SAN：${values.joinToString(", ")}")
        }
        cert.optString("sha256").takeIf { it.isNotEmpty() }?.let { lines.add("SHA-256：$it") }
    }
    return lines.joinToString("\n")
}

@Composable
internal fun RouteMatchPage(serviceStatus: Status) {
    val scope = rememberCoroutineScope()
    val networks = listOf("tcp", "udp")
    var target by remember { mutableStateOf("") }
    var port by remember { mutableStateOf("") }
    var packageName by remember { mutableStateOf("") }
    var networkIndex by remember { mutableStateOf(0) }
    var protocol by remember { mutableStateOf("") }
    var resolveDns by remember { mutableStateOf(true) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var summary by remember { mutableStateOf<String?>(null) }

    fun run() {
        val host = target.trim()
        if (host.isEmpty()) {
            error = "请输入域名、IP 地址或 URL"
            summary = null
            return
        }
        val rawPort = port.trim()
        val parsedPort = if (rawPort.isEmpty()) null else rawPort.toIntOrNull()
        if (rawPort.isNotEmpty() && (parsedPort == null || parsedPort !in 1..65535)) {
            error = "端口须在 1 到 65535 之间"
            summary = null
            return
        }
        busy = true
        error = null
        scope.launch {
            try {
                val payload =
                    JSONObject().apply {
                        put("target", host)
                        put("network", networks[networkIndex])
                        if (parsedPort != null) put("port", parsedPort)
                        if (protocol.trim().isNotEmpty()) put("protocol", protocol.trim())
                        if (packageName.trim().isNotEmpty()) put("package", packageName.trim())
                        put("resolveDns", resolveDns)
                    }
                val raw =
                    withContext(Dispatchers.IO) {
                        dashboardServer(serviceStatus).testUIRouteMatch(payload.toString())
                    }
                summary = formatRouteSummary(JSONObject(raw))
            } catch (failure: Exception) {
                error = failure.message ?: failure.toString()
                summary = null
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
        if (serviceStatus != Status.Started) {
            item { LocalServiceNotice(serviceStatus) }
        }
        item {
            Card(modifier = Modifier.fillMaxWidth()) {
                TextField(
                    value = target,
                    onValueChange = { target = it },
                    label = "目标域名、IP 或 URL",
                    singleLine = false,
                    maxLines = 3,
                    readOnly = busy,
                    modifier = Modifier.fillMaxWidth().padding(start = 16.dp, top = 12.dp, end = 16.dp, bottom = 4.dp),
                )
                Text(text = "网络", fontWeight = FontWeight.Bold, modifier = Modifier.padding(start = 16.dp, top = 4.dp, end = 16.dp, bottom = 4.dp))
                TabRow(
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp).then(if (busy) Modifier.alpha(0.5f) else Modifier),
                    tabs = networks.map { it.uppercase() },
                    selectedTabIndex = networkIndex,
                    onTabSelected = { if (!busy) networkIndex = it },
                )
                TextField(
                    value = port,
                    onValueChange = { port = it.filter(Char::isDigit) },
                    label = "端口（可空）",
                    singleLine = true,
                    readOnly = busy,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
                )
                TextField(
                    value = protocol,
                    onValueChange = { protocol = it },
                    label = "协议（可空）",
                    singleLine = true,
                    readOnly = busy,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
                )
                TextField(
                    value = packageName,
                    onValueChange = { packageName = it },
                    label = "包名（可空）",
                    singleLine = true,
                    readOnly = busy,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
                )
                SwitchPreference(
                    checked = resolveDns,
                    onCheckedChange = { resolveDns = it },
                    title = "解析 DNS",
                    enabled = !busy,
                )
            }
        }
        item {
            Button(
                onClick = { run() },
                enabled = !busy && serviceStatus == Status.Started,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(text = if (busy) "测试中" else "测试")
            }
        }
        if (busy) {
            item { LinearProgressIndicator(modifier = Modifier.fillMaxWidth()) }
        }
        if (error != null) {
            item {
                Card(modifier = Modifier.fillMaxWidth()) { Text(text = error.orEmpty(), modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) }
            }
        }
        summary?.let { text ->
            item {
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
                    SelectionContainer { Text(text = text) }
                    }
                }
            }
        }
    }
}

private fun formatRouteSummary(result: JSONObject): String {
    val lines = mutableListOf<String>()
    lines.add("目标：${result.optString("destination").ifEmpty { "—" }}")
    lines.add("网络：${result.optString("network").uppercase()}")
    result.optString("protocol").takeIf { it.isNotEmpty() }?.let { lines.add("协议：$it") }
    result.optString("package").takeIf { it.isNotEmpty() }?.let { lines.add("包名：$it") }
    lines.add("动作：${result.optString("action").ifEmpty { result.optString("actionType").ifEmpty { "—" } }}")
    result.optString("outbound").takeIf { it.isNotEmpty() }?.let { lines.add("出站：$it") }
    val chain = result.optJSONArray("outboundChain")
    if (chain != null && chain.length() > 0) {
        val nodes =
            (0 until chain.length()).mapNotNull { index ->
                chain.optJSONObject(index)?.let { "${it.optString("tag")} (${it.optString("type")})" }
            }
        if (nodes.isNotEmpty()) lines.add("链：${nodes.joinToString(" -> ")}")
    }
    val matchedIndex = result.optInt("matchedIndex", -1)
    if (matchedIndex >= 0) {
        val ruleText = result.optString("matchedRule")
        lines.add("命中规则：#$matchedIndex${if (ruleText.isEmpty()) "" else " $ruleText"}")
    } else {
        lines.add("命中规则：默认")
    }
    val ips = result.optJSONArray("resolvedIps")
    if (ips != null && ips.length() > 0) {
        lines.add("解析 IP：${(0 until ips.length()).joinToString(", ") { ips.optString(it) }}")
    }
    result.optString("dnsError").takeIf { it.isNotEmpty() }?.let { lines.add("DNS 警告：$it") }
    return lines.joinToString("\n")
}
