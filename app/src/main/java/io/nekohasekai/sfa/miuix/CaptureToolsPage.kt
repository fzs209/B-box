package io.nekohasekai.sfa.miuix

import android.util.Base64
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
import io.nekohasekai.libbox.Libbox
import io.nekohasekai.sfa.bg.BoxService
import io.nekohasekai.sfa.constant.Status
import io.nekohasekai.sfa.flutter.ScriptRunRequest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.Button
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.RadioButton
import top.yukonga.miuix.kmp.basic.TabRow
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.basic.TextField
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.extended.ChevronForward
import top.yukonga.miuix.kmp.preference.SwitchPreference
import top.yukonga.miuix.kmp.window.WindowDialog
import java.io.File
import java.util.UUID

internal val byteFormats = listOf("Text", "Base64", "Hex")

internal fun parseBytes(format: String, text: String): ByteArray = when (format) {
    "Base64" -> Base64.decode(text.trim(), Base64.DEFAULT)
    "Hex" -> {
        val clean = text.replace(Regex("[\\s:]"), "")
        require(clean.length % 2 == 0) { "Hex 内容长度必须是偶数" }
        ByteArray(clean.length / 2) { clean.substring(it * 2, it * 2 + 2).toInt(16).toByte() }
    }
    else -> text.toByteArray(Charsets.UTF_8)
}

internal fun formatBytesText(format: String, bytes: ByteArray): String? = when (format) {
    "Base64" -> Base64.encodeToString(bytes, Base64.NO_WRAP)
    "Hex" -> bytes.joinToString(" ") { "%02x".format(it) }
    else -> runCatching { String(bytes, Charsets.UTF_8) }.getOrNull()?.takeIf {
        it.toByteArray(Charsets.UTF_8).contentEquals(bytes)
    }
}

@Composable
internal fun MonoField(label: String, value: String, onChange: (String) -> Unit, enabled: Boolean = true, minHeight: Int = 120, inset: Boolean = false) {
    Column(
        modifier = if (inset) Modifier.padding(horizontal = 16.dp, vertical = 4.dp) else Modifier,
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
    Text(text = label, fontWeight = FontWeight.Bold)
    Card(modifier = Modifier.fillMaxWidth().heightIn(min = minHeight.dp, max = 320.dp)) {
        BasicTextField(
            value = value,
            onValueChange = onChange,
            enabled = enabled,
            textStyle =
                TextStyle(
                    fontFamily = FontFamily.Monospace,
                    fontSize = 13.sp,
                    color = if (enabled) MiuixTheme.colorScheme.onSurface else MiuixTheme.colorScheme.onSurfaceVariantSummary,
                ),
            cursorBrush = SolidColor(MiuixTheme.colorScheme.primary),
            modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(12.dp),
        )
    }
    }
}

internal val rewriteKinds = listOf(
    "url_rewrite" to "URL Rewrite",
    "header_rewrite" to "Header Rewrite",
    "body_rewrite" to "Body Rewrite",
    "map_local" to "Map Local",
    "map_remote" to "Map Remote",
)

internal val scriptKinds = listOf(
    "http" to "HTTP 脚本",
    "stream" to "流脚本",
    "generic" to "通用脚本",
    "event" to "事件脚本",
    "cron" to "Cron 任务",
)

internal fun ruleSummary(rule: JSONObject): String {
    val parts = mutableListOf<String>()
    if (rule.optBoolean("disabled")) parts += "已禁用"
    rule.optString("pattern").ifEmpty { null }?.let { parts += it }
    rule.optString("replacement").ifEmpty { null }?.let { parts += it }
    rule.optString("cron").ifEmpty { null }?.let { parts += it }
    return parts.joinToString(" · ").ifEmpty { "（无摘要）" }
}

@Composable
internal fun ProcessingPage(backend: MiuixBackend, onOpenRule: (String, String, Int) -> Unit) {
    if (CaptureLocalOnly()) return
    val scope = rememberCoroutineScope()
    var profileId by remember { mutableStateOf(0L) }
    var revision by remember { mutableStateOf<String?>(null) }
    var root by remember { mutableStateOf<JSONObject?>(null) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var message by remember { mutableStateOf<String?>(null) }

    fun load() {
        if (busy) return
        busy = true
        scope.launch {
            try {
                val (id, rev, json) = withContext(Dispatchers.IO) { loadSelectedProfile(backend) }
                profileId = id
                revision = rev
                root = json
                error = null
            } catch (failure: Exception) {
                error = failure.message ?: failure.toString()
            } finally {
                busy = false
            }
        }
    }

    LaunchedEffect(Unit) { load() }

    fun mutate(change: (JSONObject) -> Unit, done: String) {
        val currentRoot = root ?: return
        val currentRevision = revision ?: return
        if (busy) return
        busy = true
        message = null
        scope.launch {
            try {
                change(currentRoot)
                val (nextRevision, saved) = withContext(Dispatchers.IO) {
                    saveProfileJson(backend, profileId, currentRevision, currentRoot)
                }
                revision = nextRevision
                root = saved
                message = done
                error = null
            } catch (failure: Exception) {
                error = failure.message ?: failure.toString()
                load()
            } finally {
                busy = false
            }
        }
    }

    val currentRoot = root
    val experimental = currentRoot?.optJSONObject("experimental")
    val rewrite = experimental?.optJSONObject("http_rewrite")
    val scripts = experimental?.optJSONObject("scripts")

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(text = "规则保存在当前选中的配置中，保存前会校验整份配置。")
                TextButton(text = "重新加载", onClick = { load() }, enabled = !busy, modifier = Modifier.fillMaxWidth())
                }
            }
        }
        if (error != null) item { Card(modifier = Modifier.fillMaxWidth()) { Text(text = error.orEmpty(), modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) } }
        if (message != null) item { Card(modifier = Modifier.fillMaxWidth()) { Text(text = message.orEmpty(), modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) } }
        if (currentRoot == null) {
            item { Card(modifier = Modifier.fillMaxWidth()) { Text(text = "正在加载当前配置…", modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) } }
        } else {
            item {
                Card(modifier = Modifier.fillMaxWidth()) {
                    Text(text = "HTTP 改写", fontWeight = FontWeight.Bold, modifier = Modifier.padding(start = 16.dp, top = 12.dp, end = 16.dp, bottom = 4.dp))
                    SwitchPreference(
                        checked = rewrite?.optBoolean("enabled") == true,
                        onCheckedChange = { value ->
                            mutate({ it.childObject("experimental").childObject("http_rewrite").put("enabled", value) }, "已保存")
                        },
                        title = "启用 HTTP 改写",
                        enabled = !busy,
                    )
                }
            }
            for ((kind, label) in rewriteKinds) {
                val rules = rewrite?.optJSONArray(kind)?.toJsonObjects().orEmpty()
                item {
                    Card(modifier = Modifier.fillMaxWidth()) {
                        Text(text = label, modifier = Modifier.padding(start = 16.dp, top = 12.dp, end = 16.dp, bottom = 4.dp))
                        if (rules.isEmpty()) Text(text = "没有规则。", modifier = Modifier.padding(start = 16.dp, top = 4.dp, end = 16.dp, bottom = 4.dp))
                        rules.forEachIndexed { index, rule ->
                            BasicComponent(
                                title = rule.optString("name").ifEmpty { "$label ${index + 1}" },
                                summary = ruleSummary(rule),
                                endActions = { Icon(imageVector = MiuixIcons.ChevronForward, contentDescription = null) },
                                onClick = { onOpenRule("http_rewrite", kind, index) },
                            )
                        }
                        TextButton(
                            text = "添加$label",
                            onClick = { onOpenRule("http_rewrite", kind, -1) },
                            enabled = !busy,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
            }
            item {
                Card(modifier = Modifier.fillMaxWidth()) {
                    Text(text = "脚本", fontWeight = FontWeight.Bold, modifier = Modifier.padding(start = 16.dp, top = 12.dp, end = 16.dp, bottom = 4.dp))
                    SwitchPreference(
                        checked = scripts?.optBoolean("enabled") == true,
                        onCheckedChange = { value ->
                            mutate({ it.childObject("experimental").childObject("scripts").put("enabled", value) }, "已保存")
                        },
                        title = "启用脚本",
                        enabled = !busy,
                    )
                }
            }
            for ((kind, label) in scriptKinds) {
                val rules = scripts?.optJSONArray(kind)?.toJsonObjects().orEmpty()
                item {
                    Card(modifier = Modifier.fillMaxWidth()) {
                        Text(text = label, modifier = Modifier.padding(start = 16.dp, top = 12.dp, end = 16.dp, bottom = 4.dp))
                        if (rules.isEmpty()) Text(text = "没有脚本。", modifier = Modifier.padding(start = 16.dp, top = 4.dp, end = 16.dp, bottom = 4.dp))
                        rules.forEachIndexed { index, rule ->
                            BasicComponent(
                                title = rule.optString("name").ifEmpty { "$label ${index + 1}" },
                                summary = ruleSummary(rule),
                                endActions = { Icon(imageVector = MiuixIcons.ChevronForward, contentDescription = null) },
                                onClick = { onOpenRule("scripts", kind, index) },
                            )
                        }
                        TextButton(
                            text = "添加$label",
                            onClick = { onOpenRule("scripts", kind, -1) },
                            enabled = !busy,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
            }
        }
    }
}

@Composable
internal fun ProcessingRulePage(
    backend: MiuixBackend,
    running: Boolean,
    section: String,
    kind: String,
    index: Int,
) {
    if (CaptureLocalOnly()) return
    val scope = rememberCoroutineScope()
    val isScript = section == "scripts"
    var profileId by remember { mutableStateOf(0L) }
    var revision by remember { mutableStateOf<String?>(null) }
    var root by remember { mutableStateOf<JSONObject?>(null) }
    var rule by remember { mutableStateOf<JSONObject?>(null) }
    var jsonMode by remember { mutableStateOf(false) }
    var jsonText by remember { mutableStateOf("") }
    var name by remember { mutableStateOf("") }
    var disabled by remember { mutableStateOf(false) }
    var pattern by remember { mutableStateOf("") }
    var phase by remember { mutableStateOf("request") }
    var action by remember { mutableStateOf("header") }
    var operation by remember { mutableStateOf("add") }
    var header by remember { mutableStateOf("") }
    var value by remember { mutableStateOf("") }
    var regex by remember { mutableStateOf("") }
    var replacement by remember { mutableStateOf("") }
    var jq by remember { mutableStateOf("") }
    var status by remember { mutableStateOf("200") }
    var dataType by remember { mutableStateOf("text") }
    var data by remember { mutableStateOf("") }
    var preserveHost by remember { mutableStateOf(false) }
    var source by remember { mutableStateOf("") }
    var scriptPath by remember { mutableStateOf("") }
    var resource by remember { mutableStateOf("") }
    var argument by remember { mutableStateOf("") }
    var timeoutMs by remember { mutableStateOf("") }
    var storageNamespace by remember { mutableStateOf("") }
    var requiresBody by remember { mutableStateOf(false) }
    var binaryBody by remember { mutableStateOf(false) }
    var cron by remember { mutableStateOf("") }
    var event by remember { mutableStateOf("network-changed") }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var message by remember { mutableStateOf<String?>(null) }
    var runOutput by remember { mutableStateOf("") }
    var confirmDelete by remember { mutableStateOf(false) }

    fun applyRule(sourceRule: JSONObject) {
        rule = JSONObject(sourceRule.toString())
        jsonText = sourceRule.toString(2)
        name = sourceRule.optString("name")
        disabled = sourceRule.optBoolean("disabled")
        pattern = sourceRule.optString("pattern")
        phase = sourceRule.optString("phase").ifEmpty { "request" }
        action = sourceRule.optString("action").ifEmpty { "header" }
        operation = sourceRule.optString("operation").ifEmpty { "add" }
        header = sourceRule.optString("header")
        value = sourceRule.optString("value")
        regex = sourceRule.optString("regex")
        replacement = sourceRule.optString("replacement")
        jq = sourceRule.optString("jq")
        status = sourceRule.optInt("status", 200).toString()
        dataType = sourceRule.optString("data_type").ifEmpty { "text" }
        data = sourceRule.optString("data")
        preserveHost = sourceRule.optBoolean("preserve_host")
        source = sourceRule.optString("source")
        scriptPath = sourceRule.optString("script_path")
        resource = sourceRule.optString("resource")
        argument = sourceRule.optString("argument")
        timeoutMs = sourceRule.optInt("timeout_ms", 0).let { if (it > 0) it.toString() else "" }
        storageNamespace = sourceRule.optString("storage_namespace")
        requiresBody = sourceRule.optBoolean("requires_body")
        binaryBody = sourceRule.optBoolean("binary_body")
        cron = sourceRule.optString("cron")
        event = sourceRule.optString("event").ifEmpty { "network-changed" }
    }

    fun defaultRule(): JSONObject = JSONObject().apply {
        when {
            isScript -> {
                put("name", "新脚本")
                if (kind == "http" || kind == "stream") put("pattern", "^https?://example\\.com/")
                if (kind == "http") put("phase", "request")
                if (kind == "cron") put("cron", "0 9 * * *")
                if (kind == "event") put("event", "network-changed")
                put("source", "\$done({});")
            }
            kind == "url_rewrite" -> {
                put("pattern", "^https?://example\\.com/(.*)")
                put("action", "header")
                put("replacement", "https://example.net/\$1")
            }
            kind == "header_rewrite" -> {
                put("pattern", "^https?://example\\.com/")
                put("phase", "request")
                put("operation", "add")
                put("header", "X-B-box")
                put("value", "1")
            }
            kind == "body_rewrite" -> {
                put("pattern", "^https?://example\\.com/")
                put("phase", "response")
                put("regex", "old")
                put("replacement", "new")
            }
            kind == "map_local" -> {
                put("pattern", "^https?://example\\.com/")
                put("status", 200)
                put("data_type", "text")
                put("data", "{}")
            }
            else -> {
                put("pattern", "^https?://example\\.com/(.*)")
                put("replacement", "https://example.net/\$1")
            }
        }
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
                val array = json.optJSONObject("experimental")?.optJSONObject(section)?.optJSONArray(kind)
                val existing = if (index >= 0) array?.optJSONObject(index) else null
                applyRule(existing ?: defaultRule())
                error = null
            } catch (failure: Exception) {
                error = failure.message ?: failure.toString()
            } finally {
                busy = false
            }
        }
    }

    LaunchedEffect(section, kind, index) { load() }

    fun buildRule(): JSONObject {
        if (jsonMode) return JSONObject(jsonText)
        val next = JSONObject((rule ?: JSONObject()).toString())
        fun putText(key: String, text: String) {
            if (text.isEmpty()) next.remove(key) else next.put(key, text)
        }
        putText("name", name.trim())
        next.put("disabled", disabled)
        if (!isScript || kind == "http" || kind == "stream") putText("pattern", pattern.trim())
        if (kind == "http" || kind == "header_rewrite" || kind == "body_rewrite") next.put("phase", phase)
        if (kind == "url_rewrite") next.put("action", action)
        if (kind == "header_rewrite") {
            next.put("operation", operation)
            putText("header", header.trim())
            putText("value", value)
        }
        if (kind == "body_rewrite" || kind == "header_rewrite") putText("regex", regex)
        if (kind in setOf("url_rewrite", "header_rewrite", "body_rewrite", "map_remote")) putText("replacement", replacement)
        if (kind == "body_rewrite") putText("jq", jq.trim())
        if (kind == "map_remote") next.put("preserve_host", preserveHost)
        if (kind == "map_local") {
            next.put("status", status.trim().toIntOrNull() ?: error("状态码必须是数字"))
            next.put("data_type", dataType)
            putText("data", data)
            putText("resource", resource.trim())
        }
        if (isScript) {
            putText("source", source)
            putText("script_path", scriptPath.trim())
            putText("resource", resource.trim())
            putText("argument", argument)
            if (timeoutMs.trim().isEmpty()) next.remove("timeout_ms") else next.put("timeout_ms", timeoutMs.trim().toIntOrNull() ?: error("超时必须是数字"))
            putText("storage_namespace", storageNamespace.trim())
            if (kind == "http") next.put("requires_body", requiresBody)
            if (kind == "http" || kind == "stream") next.put("binary_body", binaryBody)
            if (kind == "cron") putText("cron", cron.trim())
            if (kind == "event") next.put("event", event)
        }
        return next
    }

    fun save(delete: Boolean = false) {
        val currentRoot = root ?: return
        val currentRevision = revision ?: return
        if (busy) return
        busy = true
        message = null
        scope.launch {
            try {
                val array = currentRoot.childObject("experimental").childObject(section).childArray(kind)
                if (delete) {
                    if (index in 0 until array.length()) array.remove(index)
                } else {
                    val next = buildRule()
                    if (index >= 0 && index < array.length()) array.put(index, next) else array.put(next)
                }
                val (nextRevision, saved) = withContext(Dispatchers.IO) {
                    saveProfileJson(backend, profileId, currentRevision, currentRoot)
                }
                revision = nextRevision
                root = saved
                message = if (delete) "已删除" else "已保存"
                error = null
            } catch (failure: Exception) {
                error = failure.message ?: failure.toString()
            } finally {
                busy = false
            }
        }
    }

    fun runScript() {
        val currentRevision = revision ?: return
        if (busy || index < 0) return
        busy = true
        runOutput = ""
        scope.launch {
            try {
                val request = ScriptRunRequest(
                    requestId = "miuix-script-${UUID.randomUUID()}",
                    profileId = profileId,
                    revision = currentRevision,
                    type = kind,
                    index = index,
                )
                val result = backend.scripts.run(request)
                runOutput = buildString {
                    val resultError = result.str("error")
                    if (resultError.isNotEmpty()) appendLine("错误：$resultError")
                    appendLine("结果：${result.str("result")}")
                    result.strings("logs").forEach { appendLine(it) }
                }
                error = null
            } catch (failure: Exception) {
                error = failure.message ?: failure.toString()
            } finally {
                busy = false
            }
        }
    }

    val runnable = isScript && kind in setOf("cron", "event", "generic") && index >= 0

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Card(modifier = Modifier.fillMaxWidth()) {
                Text(text = (if (isScript) "脚本规则" else "改写规则") + "（" + ((rewriteKinds + scriptKinds).firstOrNull { it.first == kind }?.second ?: kind) + "）", fontWeight = FontWeight.Bold, modifier = Modifier.padding(start = 16.dp, top = 12.dp, end = 16.dp, bottom = 4.dp))
                SwitchPreference(
                    checked = jsonMode,
                    onCheckedChange = { next ->
                        if (next) {
                            runCatching { jsonText = buildRule().toString(2) }
                        } else {
                            runCatching { applyRule(JSONObject(jsonText)) }
                                .onFailure { error = it.message ?: it.toString() }
                        }
                        jsonMode = next
                    },
                    title = "编辑 JSON",
                    summary = "JSON 模式保留表单未覆盖的字段",
                    enabled = !busy && rule != null,
                )
                if (jsonMode) {
                    MonoField("规则 JSON", jsonText, { jsonText = it }, enabled = !busy, minHeight = 220, inset = true)
                } else {
                    TextField(value = name, onValueChange = { name = it }, label = "名称", singleLine = true, enabled = !busy, modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp))
                    SwitchPreference(checked = !disabled, onCheckedChange = { disabled = !it }, title = "启用", enabled = !busy)
                    if (!isScript || kind == "http" || kind == "stream") {
                        TextField(value = pattern, onValueChange = { pattern = it }, label = "URL 正则", singleLine = false, maxLines = 3, enabled = !busy, modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp))
                    }
                    if (kind == "http" || kind == "header_rewrite" || kind == "body_rewrite") {
                        Text(text = "阶段", fontWeight = FontWeight.Bold, modifier = Modifier.padding(start = 16.dp, top = 8.dp, end = 16.dp, bottom = 4.dp))
                        TabRow(modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp), tabs = listOf("request", "response"), selectedTabIndex = if (phase == "response") 1 else 0, onTabSelected = { if (!busy) phase = listOf("request", "response")[it] })
                    }
                    if (kind == "url_rewrite") {
                        Text(text = "动作", fontWeight = FontWeight.Bold, modifier = Modifier.padding(start = 16.dp, top = 8.dp, end = 16.dp, bottom = 4.dp))
                        val actions = listOf("header", "302", "307", "reject", "reject-200", "reject-tinygif", "reject-dict")
                        TabRow(modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp), tabs = actions, selectedTabIndex = actions.indexOf(action).coerceAtLeast(0), onTabSelected = { if (!busy) action = actions[it] })
                    }
                    if (kind == "header_rewrite") {
                        Text(text = "操作", fontWeight = FontWeight.Bold, modifier = Modifier.padding(start = 16.dp, top = 8.dp, end = 16.dp, bottom = 4.dp))
                        val operations = listOf("add", "delete", "replace", "replace_regex")
                        TabRow(modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp), tabs = operations, selectedTabIndex = operations.indexOf(operation).coerceAtLeast(0), onTabSelected = { if (!busy) operation = operations[it] })
                        TextField(value = header, onValueChange = { header = it }, label = "请求头名称", singleLine = true, enabled = !busy, modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp))
                        TextField(value = value, onValueChange = { value = it }, label = "值", singleLine = true, enabled = !busy, modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp))
                    }
                    if (kind == "body_rewrite" || kind == "header_rewrite") {
                        TextField(value = regex, onValueChange = { regex = it }, label = "正则表达式", singleLine = false, maxLines = 3, enabled = !busy, modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp))
                    }
                    if (kind in setOf("url_rewrite", "header_rewrite", "body_rewrite", "map_remote")) {
                        TextField(value = replacement, onValueChange = { replacement = it }, label = "替换", singleLine = false, maxLines = 3, enabled = !busy, modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp))
                    }
                    if (kind == "body_rewrite") {
                        TextField(value = jq, onValueChange = { jq = it }, label = "jq 过滤器", singleLine = false, maxLines = 3, enabled = !busy, modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp))
                    }
                    if (kind == "map_remote") {
                        SwitchPreference(checked = preserveHost, onCheckedChange = { preserveHost = it }, title = "保留 Host 头", enabled = !busy)
                    }
                    if (kind == "map_local") {
                        TextField(value = status, onValueChange = { status = it }, label = "状态码", singleLine = true, enabled = !busy, modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp))
                        Text(text = "数据类型", fontWeight = FontWeight.Bold, modifier = Modifier.padding(start = 16.dp, top = 8.dp, end = 16.dp, bottom = 4.dp))
                        val types = listOf("text", "base64", "file")
                        TabRow(modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp), tabs = types, selectedTabIndex = types.indexOf(dataType).coerceAtLeast(0), onTabSelected = { if (!busy) dataType = types[it] })
                        MonoField("体或文件路径", data, { data = it }, enabled = !busy, inset = true)
                        TextField(value = resource, onValueChange = { resource = it }, label = "资源", singleLine = true, enabled = !busy, modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp))
                    }
                    if (isScript) {
                        MonoField("脚本源码", source, { source = it }, enabled = !busy, minHeight = 200, inset = true)
                        TextField(value = scriptPath, onValueChange = { scriptPath = it }, label = "脚本路径或 URL", singleLine = false, maxLines = 3, enabled = !busy, modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp))
                        TextField(value = resource, onValueChange = { resource = it }, label = "资源", singleLine = true, enabled = !busy, modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp))
                        TextField(value = argument, onValueChange = { argument = it }, label = "参数", singleLine = false, maxLines = 3, enabled = !busy, modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp))
                        TextField(value = timeoutMs, onValueChange = { timeoutMs = it }, label = "超时（毫秒）", singleLine = true, enabled = !busy, modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp))
                        TextField(value = storageNamespace, onValueChange = { storageNamespace = it }, label = "存储命名空间", singleLine = true, enabled = !busy, modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp))
                        if (kind == "http") SwitchPreference(checked = requiresBody, onCheckedChange = { requiresBody = it }, title = "读取体", enabled = !busy)
                        if (kind == "http" || kind == "stream") SwitchPreference(checked = binaryBody, onCheckedChange = { binaryBody = it }, title = "二进制体", enabled = !busy)
                        if (kind == "cron") TextField(value = cron, onValueChange = { cron = it }, label = "Cron 表达式", singleLine = true, enabled = !busy, modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp))
                        if (kind == "event") {
                            Text(text = "事件触发", fontWeight = FontWeight.Bold, modifier = Modifier.padding(start = 16.dp, top = 8.dp, end = 16.dp, bottom = 4.dp))
                            val events = listOf("network-changed", "engine-started", "profile-reloaded")
                            TabRow(modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp), tabs = events, selectedTabIndex = events.indexOf(event).coerceAtLeast(0), onTabSelected = { if (!busy) event = events[it] })
                        }
                    }
                }
                Row(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = { save() }, enabled = !busy && root != null, modifier = Modifier.weight(1f)) {
                        Text(text = "保存")
                    }
                    if (index >= 0) {
                        TextButton(text = "删除", onClick = { confirmDelete = true }, enabled = !busy, modifier = Modifier.weight(1f))
                    }
                }
                if (runnable) {
                    Button(onClick = { runScript() }, enabled = !busy && running, modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp)) {
                        Text(text = "运行脚本（调试）")
                    }
                    Text(text = "运行使用当前正在运行的配置；保存后需让服务应用新配置，版本不一致时后端会拒绝。", modifier = Modifier.padding(start = 16.dp, top = 4.dp, end = 16.dp, bottom = 4.dp))
                    if (!running) Text(text = "启动服务后才能运行脚本。", modifier = Modifier.padding(start = 16.dp, top = 4.dp, end = 16.dp, bottom = 4.dp))
                }
                if (runOutput.isNotEmpty()) {
                    SelectionContainer(modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)) {
                        Text(
                            text = runOutput,
                            fontFamily = FontFamily.Monospace,
                            fontSize = 12.sp,
                            modifier = Modifier.heightIn(max = 240.dp).verticalScroll(rememberScrollState()),
                        )
                    }
                }
            }
        }
        if (error != null) item { Card(modifier = Modifier.fillMaxWidth()) { Text(text = error.orEmpty(), modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) } }
        if (message != null) item { Card(modifier = Modifier.fillMaxWidth()) { Text(text = message.orEmpty(), modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) } }
    }

    WindowDialog(
        show = confirmDelete,
        title = "删除规则",
        summary = "删除这条规则？",
        onDismissRequest = { confirmDelete = false },
    ) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            TextButton(text = "取消", onClick = { confirmDelete = false }, modifier = Modifier.weight(1f))
            TextButton(
                text = "删除",
                onClick = {
                    confirmDelete = false
                    save(delete = true)
                },
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@Composable
internal fun ScriptStoragePage(backend: MiuixBackend) {
    if (CaptureLocalOnly()) return
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var data by remember { mutableStateOf<JSONObject?>(null) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var message by remember { mutableStateOf<String?>(null) }
    var pendingClear by remember { mutableStateOf<String?>(null) }

    fun available(): Boolean = BoxService.currentStatus == Status.Stopped

    fun refresh(clear: String? = null) {
        if (busy) return
        busy = true
        scope.launch {
            try {
                val result = withContext(Dispatchers.IO) {
                    require(available()) { "先停止本地服务，再管理脚本存储" }
                    val directory = File(context.noBackupFilesDir, "http-debug/captures").absolutePath
                    if (clear != null) Libbox.clearUIScriptStorage(directory, clear)
                    JSONObject(Libbox.getUIScriptStorage(directory))
                }
                data = result
                message = if (clear == null) null else "已清空"
                error = null
            } catch (failure: Exception) {
                error = failure.message ?: failure.toString()
            } finally {
                busy = false
            }
        }
    }

    LaunchedEffect(Unit) { refresh() }

    val namespaces = data?.optJSONArray("namespaces")?.toJsonObjects().orEmpty()
    val corrupt = data?.optJSONArray("corrupt")?.let { array -> (0 until array.length()).map { array.optString(it) } }.orEmpty()

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(text = if (available()) "脚本存储只读展示，清空后脚本的持久化数据被删除。" else "先停止本地服务，再管理脚本存储。")
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = { refresh() }, enabled = !busy, modifier = Modifier.weight(1f)) { Text(text = "刷新") }
                    TextButton(text = "清空全部", onClick = { pendingClear = "" }, enabled = !busy && available(), modifier = Modifier.weight(1f))
                }
                }
            }
        }
        if (error != null) item { Card(modifier = Modifier.fillMaxWidth()) { Text(text = error.orEmpty(), modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) } }
        if (message != null) item { Card(modifier = Modifier.fillMaxWidth()) { Text(text = message.orEmpty(), modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) } }
        if (data == null) item { Card(modifier = Modifier.fillMaxWidth()) { Text(text = "正在加载脚本存储…", modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) } }
        if (data != null && namespaces.isEmpty()) item { Card(modifier = Modifier.fillMaxWidth()) { Text(text = "没有脚本存储数据。", modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) } }
        items(namespaces, key = { it.optString("name") }) { namespace ->
            Card(modifier = Modifier.fillMaxWidth()) {
                BasicComponent(
                    title = namespace.optString("name"),
                    summary = "${namespace.optLong("bytes")} B",
                    endActions = {
                        TextButton(
                            text = "清空",
                            onClick = { pendingClear = namespace.optString("name") },
                            enabled = !busy && available(),
                        )
                    },
                )
                val values = namespace.optJSONObject("values")
                if (values != null) {
                    SelectionContainer(modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)) {
                        Text(
                            text = values.keys().asSequence().joinToString("\n") { key ->
                                "$key = ${values.opt(key)}"
                            }.ifEmpty { "（空）" },
                            fontFamily = FontFamily.Monospace,
                            fontSize = 12.sp,
                            modifier = Modifier.heightIn(max = 240.dp).verticalScroll(rememberScrollState()),
                        )
                    }
                }
            }
        }
        if (corrupt.isNotEmpty()) {
            item {
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(text = "已隔离的存储文件")
                    SelectionContainer { Text(text = corrupt.joinToString("\n")) }
                    }
                }
            }
        }
    }

    WindowDialog(
        show = pendingClear != null,
        title = "清空脚本存储",
        summary = if (pendingClear.isNullOrEmpty()) "清空全部命名空间？" else "清空命名空间 ${pendingClear.orEmpty()}？",
        onDismissRequest = { pendingClear = null },
    ) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            TextButton(text = "取消", onClick = { pendingClear = null }, modifier = Modifier.weight(1f))
            TextButton(
                text = "清空",
                onClick = {
                    val target = pendingClear
                    pendingClear = null
                    refresh(target)
                },
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@Composable
internal fun BreakpointsPage(backend: MiuixBackend, onOpenPaused: (String) -> Unit) {
    if (CaptureLocalOnly()) return
    val scope = rememberCoroutineScope()
    var snapshot by remember { mutableStateOf<Map<String, Any?>?>(null) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var message by remember { mutableStateOf<String?>(null) }
    var editingIndex by remember { mutableStateOf<Int?>(null) }
    var ruleUrl by remember { mutableStateOf("") }
    var ruleMethod by remember { mutableStateOf("") }
    var ruleStatus by remember { mutableStateOf("") }
    var ruleEnabled by remember { mutableStateOf(true) }
    var ruleRequest by remember { mutableStateOf(true) }
    var ruleResponse by remember { mutableStateOf(false) }
    var ruleRegex by remember { mutableStateOf(false) }

    fun load() {
        scope.launch {
            try {
                snapshot = withContext(Dispatchers.IO) {
                    backend.capture.invoke("capture.breakpoints", emptyMap()).asMap()
                }
                error = null
            } catch (failure: Exception) {
                error = failure.message ?: failure.toString()
            }
        }
    }

    LaunchedEffect(Unit) { load() }

    val config = snapshot.obj("config")
    val rules = config.rows("rules")
    val paused = snapshot.rows("paused")
    val enabled = config.bool("enabled")

    fun apply(nextEnabled: Boolean, nextRules: List<Map<String, Any?>>) {
        if (busy) return
        busy = true
        scope.launch {
            try {
                withContext(Dispatchers.IO) {
                    backend.capture.invoke(
                        "capture.breakpoints.set",
                        mapOf("config" to mapOf("enabled" to nextEnabled, "rules" to nextRules)),
                    )
                }
                load()
                error = null
            } catch (failure: Exception) {
                error = failure.message ?: failure.toString()
            } finally {
                busy = false
            }
        }
    }

    fun startEdit(index: Int?) {
        editingIndex = index ?: -1
        val rule = index?.let { rules.getOrNull(it) }
        ruleUrl = rule.str("url")
        ruleMethod = rule.str("method")
        ruleStatus = rule.str("status")
        ruleEnabled = rule?.get("enabled") != false
        ruleRequest = rule == null || rule.bool("request")
        ruleResponse = rule.bool("response")
        ruleRegex = rule.bool("regex")
    }

    fun saveRule() {
        val index = editingIndex ?: return
        require(ruleRequest || ruleResponse) { "至少暂停请求或响应之一" }
        val rule = mutableMapOf<String, Any?>(
            "enabled" to ruleEnabled,
            "request" to ruleRequest,
            "response" to ruleResponse,
        )
        if (ruleUrl.trim().isNotEmpty()) rule["url"] = ruleUrl.trim()
        if (ruleRegex) rule["regex"] = true
        if (ruleMethod.trim().isNotEmpty()) rule["method"] = ruleMethod.trim().uppercase()
        if (ruleStatus.trim().isNotEmpty()) rule["status"] = ruleStatus.trim()
        val next = rules.toMutableList()
        if (index < 0) next.add(rule) else next[index] = rule
        editingIndex = null
        apply(enabled || (index < 0 && rules.isEmpty()), next)
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Card(modifier = Modifier.fillMaxWidth()) {
                SwitchPreference(
                    checked = enabled,
                    onCheckedChange = { apply(it, rules) },
                    title = "暂停匹配的消息",
                    summary = if (enabled) "匹配的消息在此等待决定" else "消息直接转发，不暂停",
                    enabled = !busy && snapshot != null,
                )
                Text(text = "只有正在记录的 HTTP 消息能暂停，先开始抓包。停止抓包或关闭此开关会把暂停的消息原样转发。规则保存在本机，重启后暂停自动关闭。", modifier = Modifier.padding(start = 16.dp, top = 4.dp, end = 16.dp, bottom = 4.dp))
                Row(
                    modifier = Modifier.fillMaxWidth().padding(start = 16.dp, top = 4.dp, end = 16.dp, bottom = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    TextButton(text = "刷新", onClick = { load() }, enabled = !busy, modifier = Modifier.weight(1f))
                    TextButton(
                        text = "全部放行",
                        onClick = {
                            scope.launch {
                                try {
                                    withContext(Dispatchers.IO) { backend.capture.invoke("capture.breakpoints.release", emptyMap()) }
                                    message = "已放行暂停的消息"
                                    load()
                                } catch (failure: Exception) {
                                    error = failure.message ?: failure.toString()
                                }
                            }
                        },
                        enabled = !busy && paused.isNotEmpty(),
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }
        if (error != null) item { Card(modifier = Modifier.fillMaxWidth()) { Text(text = error.orEmpty(), modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) } }
        if (message != null) item { Card(modifier = Modifier.fillMaxWidth()) { Text(text = message.orEmpty(), modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) } }
        item {
            Card(modifier = Modifier.fillMaxWidth()) {
                Text(text = "暂停的消息", fontWeight = FontWeight.Bold, modifier = Modifier.padding(start = 16.dp, top = 12.dp, end = 16.dp, bottom = 4.dp))
                if (snapshot == null) Text(text = "正在加载…", modifier = Modifier.padding(start = 16.dp, top = 4.dp, end = 16.dp, bottom = 12.dp))
                if (snapshot != null && paused.isEmpty()) Text(text = "没有暂停的消息。", modifier = Modifier.padding(start = 16.dp, top = 4.dp, end = 16.dp, bottom = 12.dp))
                paused.forEach { item ->
                    BasicComponent(
                        title = "${item.str("method")} ${item.str("url")}",
                        summary = if (item.str("phase") == "response") "响应" else "请求",
                        endActions = { Icon(imageVector = MiuixIcons.ChevronForward, contentDescription = null) },
                        onClick = { onOpenPaused(item.str("id")) },
                    )
                }
            }
        }
        item {
            Card(modifier = Modifier.fillMaxWidth()) {
                Text(text = "断点规则", fontWeight = FontWeight.Bold, modifier = Modifier.padding(start = 16.dp, top = 12.dp, end = 16.dp, bottom = 4.dp))
                if (snapshot != null && rules.isEmpty()) Text(text = "没有断点规则。", modifier = Modifier.padding(start = 16.dp, top = 4.dp, end = 16.dp, bottom = 4.dp))
                rules.forEachIndexed { index, rule ->
                    BasicComponent(
                        title = rule.str("url").ifEmpty { "任意 URL" },
                        summary = buildString {
                            if (rule["enabled"] != true) append("已禁用 · ")
                            if (rule.bool("regex")) append("正则 · ")
                            append(rule.str("method").ifEmpty { "任意方法" })
                            if (rule.bool("request")) append(" · 请求")
                            if (rule.bool("response")) append(" · 响应")
                            val status = rule.str("status")
                            if (status.isNotEmpty()) append(" · 状态 $status")
                        },
                        endActions = { Icon(imageVector = MiuixIcons.ChevronForward, contentDescription = null) },
                        onClick = { startEdit(index) },
                    )
                }
                Button(onClick = { startEdit(null) }, enabled = !busy && snapshot != null, modifier = Modifier.fillMaxWidth().padding(start = 16.dp, top = 8.dp, end = 16.dp, bottom = 12.dp)) {
                    Text(text = "添加规则")
                }
            }
        }
        if (editingIndex != null) {
            item {
                Card(modifier = Modifier.fillMaxWidth()) {
                    Text(text = if ((editingIndex ?: -1) < 0) "新规则" else "编辑规则", modifier = Modifier.padding(start = 16.dp, top = 12.dp, end = 16.dp, bottom = 4.dp))
                    TextField(value = ruleUrl, onValueChange = { ruleUrl = it }, label = if (ruleRegex) "URL 正则" else "URL 包含", singleLine = true, modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp))
                    SwitchPreference(checked = ruleRegex, onCheckedChange = { ruleRegex = it }, title = "使用正则表达式", enabled = !busy)
                    TextField(value = ruleMethod, onValueChange = { ruleMethod = it }, label = "方法（空为任意）", singleLine = true, modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp))
                    TextField(value = ruleStatus, onValueChange = { ruleStatus = it }, label = "响应状态（如 404、5xx）", singleLine = true, modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp))
                    SwitchPreference(checked = ruleRequest, onCheckedChange = { ruleRequest = it }, title = "暂停请求", enabled = !busy)
                    SwitchPreference(checked = ruleResponse, onCheckedChange = { ruleResponse = it }, title = "暂停响应", enabled = !busy)
                    SwitchPreference(checked = ruleEnabled, onCheckedChange = { ruleEnabled = it }, title = "启用", enabled = !busy)
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(start = 16.dp, top = 4.dp, end = 16.dp, bottom = 12.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Button(
                            onClick = {
                                runCatching { saveRule() }.onFailure { error = it.message ?: it.toString() }
                            },
                            enabled = !busy,
                            modifier = Modifier.weight(1f),
                        ) { Text(text = "保存规则") }
                        TextButton(text = "取消", onClick = { editingIndex = null }, enabled = !busy, modifier = Modifier.weight(1f))
                        if ((editingIndex ?: -1) >= 0) {
                            TextButton(
                                text = "删除",
                                onClick = {
                                    val index = editingIndex ?: return@TextButton
                                    editingIndex = null
                                    apply(enabled, rules.filterIndexed { i, _ -> i != index })
                                },
                                enabled = !busy,
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun PausedMessagePage(backend: MiuixBackend, id: String, onResolved: () -> Unit) {
    if (CaptureLocalOnly()) return
    val scope = rememberCoroutineScope()
    var messageMap by remember { mutableStateOf<Map<String, Any?>?>(null) }
    var method by remember { mutableStateOf("") }
    var url by remember { mutableStateOf("") }
    var status by remember { mutableStateOf("") }
    var headers by remember { mutableStateOf("") }
    var originalHeaders by remember { mutableStateOf("") }
    var body by remember { mutableStateOf("") }
    var originalBody by remember { mutableStateOf<ByteArray>(ByteArray(0)) }
    var format by remember { mutableStateOf("Text") }
    var respondLocally by remember { mutableStateOf(false) }
    var mockStatus by remember { mutableStateOf("200") }
    var mockHeaders by remember { mutableStateOf("Content-Type: text/plain") }
    var mockBody by remember { mutableStateOf("") }
    var mockFormat by remember { mutableStateOf("Text") }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var confirmAbort by remember { mutableStateOf(false) }

    LaunchedEffect(id) {
        try {
            val loaded = withContext(Dispatchers.IO) {
                backend.capture.invoke("capture.breakpoint.detail", mapOf("id" to id)).asMap()
            }
            messageMap = loaded
            method = loaded.str("method")
            url = loaded.str("url")
            status = loaded.long("status").let { if (it > 0) it.toString() else "" }
            headers = headerLines(loaded.rows("headers"))
            originalHeaders = headers
            if (loaded.bool("bodyEditable")) {
                originalBody = runCatching { Base64.decode(loaded.str("body"), Base64.DEFAULT) }.getOrDefault(ByteArray(0))
                val text = formatBytesText("Text", originalBody)
                format = if (text == null) "Base64" else "Text"
                body = text ?: Base64.encodeToString(originalBody, Base64.NO_WRAP)
            }
        } catch (failure: Exception) {
            error = failure.message ?: failure.toString()
        }
    }

    val current = messageMap
    val isResponse = current.str("phase") == "response"
    val bodyEditable = current.bool("bodyEditable")
    val bodyShown = bodyEditable && originalBody.size <= 256 * 1024

    fun decision(): Map<String, Any?> {
        if (!isResponse && respondLocally) {
            val code = mockStatus.trim().toIntOrNull()?.takeIf { it in 200..599 } ?: error("状态码必须在 200 到 599 之间")
            val result = mutableMapOf<String, Any?>("action" to "respond", "status" to code)
            val parsedHeaders = parseHeaderLines(mockHeaders)
            if (parsedHeaders.isNotEmpty()) result["headers"] = parsedHeaders
            val bytes = parseBytes(mockFormat, mockBody)
            if (bytes.isNotEmpty()) result["body"] = Base64.encodeToString(bytes, Base64.NO_WRAP)
            return result
        }
        val result = mutableMapOf<String, Any?>("action" to "continue")
        if (isResponse) {
            if (status.trim() != current.long("status").toString()) {
                result["status"] = status.trim().toIntOrNull()?.takeIf { it in 200..599 } ?: error("状态码必须在 200 到 599 之间")
            }
        } else {
            if (method.trim() != current.str("method")) result["method"] = method.trim()
            if (url.trim() != current.str("url")) result["url"] = url.trim()
        }
        if (headers != originalHeaders) result["headers"] = parseHeaderLines(headers)
        if (bodyShown) {
            val bytes = parseBytes(format, body)
            if (!bytes.contentEquals(originalBody)) result["body"] = Base64.encodeToString(bytes, Base64.NO_WRAP)
        }
        return result
    }

    fun resolve(abort: Boolean) {
        if (busy || current == null) return
        busy = true
        scope.launch {
            try {
                withContext(Dispatchers.IO) {
                    backend.capture.invoke(
                        "capture.breakpoint.resolve",
                        mapOf("id" to id, "decision" to if (abort) mapOf("action" to "abort") else decision()),
                    )
                }
                onResolved()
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
        if (current == null) {
            item { Card(modifier = Modifier.fillMaxWidth()) { Text(text = "正在加载暂停的消息…", modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) } }
        } else {
            item {
                Card(modifier = Modifier.fillMaxWidth()) {
                    Text(text = "暂停于${if (isResponse) "响应" else "请求"}阶段", modifier = Modifier.padding(start = 16.dp, top = 12.dp, end = 16.dp, bottom = 4.dp))
                    if (!isResponse) {
                        SwitchPreference(
                            checked = respondLocally,
                            onCheckedChange = { respondLocally = it },
                            title = "本地响应",
                            summary = "不联系上游服务器，直接返回模拟响应",
                            enabled = !busy,
                        )
                    }
                    if (!isResponse && respondLocally) {
                        TextField(value = mockStatus, onValueChange = { mockStatus = it }, label = "状态码", singleLine = true, enabled = !busy, modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp))
                        MonoField("响应头", mockHeaders, { mockHeaders = it }, enabled = !busy, inset = true)
                        Text(text = "内容格式", modifier = Modifier.padding(start = 16.dp, top = 4.dp, end = 16.dp, bottom = 4.dp))
                        TabRow(modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp), tabs = byteFormats, selectedTabIndex = byteFormats.indexOf(mockFormat), onTabSelected = { if (!busy) mockFormat = byteFormats[it] })
                        MonoField("响应体", mockBody, { mockBody = it }, enabled = !busy, inset = true)
                        Text(text = "上游服务器不会被联系，此响应会记入抓包列表。", modifier = Modifier.padding(start = 16.dp, top = 4.dp, end = 16.dp, bottom = 4.dp))
                    } else {
                        if (isResponse) {
                            TextField(value = status, onValueChange = { status = it }, label = "状态码", singleLine = true, enabled = !busy, modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp))
                        } else {
                            TextField(value = method, onValueChange = { method = it }, label = "方法", singleLine = true, enabled = !busy, modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp))
                            TextField(value = url, onValueChange = { url = it }, label = "URL", singleLine = true, enabled = !busy, modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp))
                        }
                        MonoField("头", headers, { headers = it }, enabled = !busy, inset = true)
                        if (bodyShown) {
                            Text(text = "内容格式", fontWeight = FontWeight.Bold, modifier = Modifier.padding(start = 16.dp, top = 8.dp, end = 16.dp, bottom = 4.dp))
                            TabRow(modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp), tabs = byteFormats, selectedTabIndex = byteFormats.indexOf(format), onTabSelected = { if (!busy) format = byteFormats[it] })
                            MonoField("体", body, { body = it }, enabled = !busy, inset = true)
                            Text(text = "体以解码形式显示。Content-Length、Transfer-Encoding 与 Content-Encoding 随转发体生成，不能编辑。", modifier = Modifier.padding(start = 16.dp, top = 4.dp, end = 16.dp, bottom = 4.dp))
                        } else {
                            Text(text = if (bodyEditable) "此体过大，不能在此编辑，将原样转发。" else "此体以流形式原样转发，不能编辑。", modifier = Modifier.padding(start = 16.dp, top = 4.dp, end = 16.dp, bottom = 4.dp))
                        }
                    }
                    Row(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = { resolve(false) }, enabled = !busy, modifier = Modifier.weight(1f)) {
                            Text(text = if (!isResponse && respondLocally) "发送响应" else "继续")
                        }
                        TextButton(text = "中止交换", onClick = { confirmAbort = true }, enabled = !busy, modifier = Modifier.weight(1f))
                    }
                }
            }
        }
    }

    WindowDialog(
        show = confirmAbort,
        title = "中止交换",
        summary = "客户端连接将被关闭且没有响应。确定中止？",
        onDismissRequest = { confirmAbort = false },
    ) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            TextButton(text = "取消", onClick = { confirmAbort = false }, modifier = Modifier.weight(1f))
            TextButton(
                text = "中止",
                onClick = {
                    confirmAbort = false
                    resolve(true)
                },
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@Composable
internal fun ComposerPage(backend: MiuixBackend, running: Boolean, templateId: String, onSent: (String) -> Unit) {
    if (CaptureLocalOnly()) return
    val scope = rememberCoroutineScope()
    var method by remember { mutableStateOf("GET") }
    var url by remember { mutableStateOf("") }
    var headers by remember { mutableStateOf("") }
    var body by remember { mutableStateOf("") }
    var bodyFormat by remember { mutableStateOf("None") }
    var name by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var message by remember { mutableStateOf<String?>(null) }
    var requestId by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(templateId) {
        if (templateId.isEmpty()) return@LaunchedEffect
        try {
            val list = withContext(Dispatchers.IO) {
                backend.capture.invoke("capture.collection.list", emptyMap()).asMap()
            }
            val item = list.rows("items").firstOrNull { it.str("id") == templateId } ?: return@LaunchedEffect
            name = item.str("name")
            method = item.str("method").ifEmpty { "GET" }
            url = item.str("url")
            headers = headerLines(item.rows("headers"))
            bodyFormat = item.str("bodyFormat").ifEmpty { "None" }
            body = item.str("body")
        } catch (failure: Exception) {
            error = failure.message ?: failure.toString()
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            requestId?.let { id ->
                scope.launch {
                    runCatching { withContext(Dispatchers.IO) { backend.capture.invoke("capture.compose.cancel", mapOf("requestId" to id)) } }
                }
            }
        }
    }

    fun send() {
        if (busy) return
        busy = true
        error = null
        scope.launch {
            try {
                val cleanMethod = method.trim().uppercase()
                require(cleanMethod.isNotEmpty()) { "请输入 HTTP 方法" }
                val cleanUrl = url.trim()
                require(cleanUrl.startsWith("http://") || cleanUrl.startsWith("https://")) { "请输入 http:// 或 https:// URL" }
                val options = mutableMapOf<String, Any?>("method" to cleanMethod, "url" to cleanUrl)
                val parsedHeaders = if (headers.trim().isEmpty()) emptyList() else parseHeaderLines(headers)
                if (parsedHeaders.isNotEmpty()) options["headers"] = parsedHeaders
                if (bodyFormat != "None") {
                    val bytes = parseBytes(bodyFormat, body)
                    if (bytes.isNotEmpty()) options["body"] = Base64.encodeToString(bytes, Base64.NO_WRAP)
                }
                val id = "miuix-compose-${UUID.randomUUID()}"
                requestId = id
                val result = withContext(Dispatchers.IO) {
                    backend.capture.invoke("capture.compose", mapOf("requestId" to id, "options" to options)).asMap()
                }
                val failure = result.str("error")
                if (failure.isNotEmpty()) error = failure
                result.str("id").ifEmpty { null }?.let(onSent) ?: run { message = "请求已发送" }
            } catch (failure: Exception) {
                error = failure.message ?: failure.toString()
            } finally {
                busy = false
                requestId = null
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
                Text(text = "经正在运行的本地服务发送一个独立请求，结果记入抓包记录。")
                TextField(value = method, onValueChange = { method = it }, label = "方法", singleLine = true, modifier = Modifier.fillMaxWidth())
                TextField(value = url, onValueChange = { url = it }, label = "URL", singleLine = true, modifier = Modifier.fillMaxWidth())
                MonoField("请求头（每行 名称: 值）", headers, { headers = it }, enabled = !busy)
                Text(text = "体格式", fontWeight = FontWeight.Bold)
                val formats = listOf("None", "Text", "Base64", "Hex")
                TabRow(tabs = formats, selectedTabIndex = formats.indexOf(bodyFormat).coerceAtLeast(0), onTabSelected = { bodyFormat = formats[it] })
                if (bodyFormat != "None") MonoField("请求体", body, { body = it }, enabled = !busy)
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = { send() }, enabled = !busy && running, modifier = Modifier.weight(1f)) {
                        Text(text = "发送")
                    }
                    if (busy) {
                        TextButton(
                            text = "取消",
                            onClick = {
                                requestId?.let { id ->
                                    scope.launch {
                                        runCatching { withContext(Dispatchers.IO) { backend.capture.invoke("capture.compose.cancel", mapOf("requestId" to id)) } }
                                    }
                                }
                            },
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
                if (!running) Text(text = "启动服务后才能发送。")
                TextField(value = name, onValueChange = { name = it }, label = "模板名称（保存时）", singleLine = true, modifier = Modifier.fillMaxWidth())
                TextButton(
                    text = "保存为模板",
                    onClick = {
                        scope.launch {
                            try {
                                val item = mutableMapOf<String, Any?>(
                                    "method" to method.trim().uppercase(),
                                    "url" to url.trim(),
                                    "headers" to if (headers.trim().isEmpty()) emptyList() else parseHeaderLines(headers),
                                    "bodyFormat" to bodyFormat,
                                    "body" to if (bodyFormat == "None") "" else body,
                                )
                                if (name.trim().isNotEmpty()) item["name"] = name.trim()
                                if (templateId.isNotEmpty()) item["id"] = templateId
                                withContext(Dispatchers.IO) {
                                    backend.capture.invoke("capture.collection.save", mapOf("item" to item))
                                }
                                message = "已保存为模板"
                                error = null
                            } catch (failure: Exception) {
                                error = failure.message ?: failure.toString()
                            }
                        }
                    },
                    enabled = !busy,
                    modifier = Modifier.fillMaxWidth(),
                )
                }
            }
        }
        if (error != null) item { Card(modifier = Modifier.fillMaxWidth()) { Text(text = error.orEmpty(), modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) } }
        if (message != null) item { Card(modifier = Modifier.fillMaxWidth()) { Text(text = message.orEmpty(), modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) } }
    }
}

@Composable
internal fun ReplayPage(backend: MiuixBackend, running: Boolean, id: String, onSent: (String) -> Unit) {
    if (CaptureLocalOnly()) return
    val scope = rememberCoroutineScope()
    var capturedMethod by remember { mutableStateOf("") }
    var capturedUrl by remember { mutableStateOf("") }
    var capturedHeaders by remember { mutableStateOf("") }
    var method by remember { mutableStateOf("") }
    var url by remember { mutableStateOf("") }
    var headers by remember { mutableStateOf("") }
    var body by remember { mutableStateOf("") }
    var customBody by remember { mutableStateOf(false) }
    var bodyFormat by remember { mutableStateOf("Text") }
    var iterations by remember { mutableStateOf("1") }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var results by remember { mutableStateOf<List<String>>(emptyList()) }
    var requestId by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(id) {
        try {
            val detail = withContext(Dispatchers.IO) {
                backend.capture.invoke("capture.detail", mapOf("id" to id)).asMap()
            }
            val request = detail.obj("request")
            capturedMethod = request.str("method")
            capturedUrl = request.str("url")
            capturedHeaders = headerLines(request.rows("headers"))
            method = capturedMethod
            url = capturedUrl
            headers = capturedHeaders
        } catch (failure: Exception) {
            error = failure.message ?: failure.toString()
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            requestId?.let { current ->
                scope.launch {
                    runCatching { withContext(Dispatchers.IO) { backend.capture.invoke("capture.replay.cancel", mapOf("requestId" to current)) } }
                }
            }
        }
    }

    fun send() {
        if (busy) return
        busy = true
        error = null
        results = emptyList()
        scope.launch {
            try {
                val count = iterations.trim().toIntOrNull()?.takeIf { it in 1..100 } ?: error("次数必须在 1 到 100 之间")
                val options = mutableMapOf<String, Any?>()
                if (method.trim() != capturedMethod) options["method"] = method.trim()
                if (url.trim() != capturedUrl) options["url"] = url.trim()
                if (headers != capturedHeaders) options["headers"] = parseHeaderLines(headers)
                if (customBody) options["body"] = Base64.encodeToString(parseBytes(bodyFormat, body), Base64.NO_WRAP)
                val collected = mutableListOf<String>()
                repeat(count) { index ->
                    val currentId = "miuix-replay-${UUID.randomUUID()}"
                    requestId = currentId
                    val result = withContext(Dispatchers.IO) {
                        backend.capture.invoke(
                            "capture.replay",
                            mapOf("requestId" to currentId, "id" to id, "options" to options),
                        ).asMap()
                    }
                    val failure = result.str("error")
                    collected += if (failure.isEmpty()) "第 ${index + 1} 次：已发送 ${result.str("id")}" else "第 ${index + 1} 次：$failure"
                    results = collected.toList()
                    if (count == 1) result.str("id").ifEmpty { null }?.let(onSent)
                }
            } catch (failure: Exception) {
                error = failure.message ?: failure.toString()
            } finally {
                busy = false
                requestId = null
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
                Text(text = "经正在运行的服务重发此请求；只发送与原记录不同的部分，其余按记录重发。", modifier = Modifier.padding(start = 16.dp, top = 12.dp, end = 16.dp, bottom = 4.dp))
                TextField(value = method, onValueChange = { method = it }, label = "方法", singleLine = true, modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp))
                TextField(value = url, onValueChange = { url = it }, label = "URL", singleLine = true, modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp))
                MonoField("请求头", headers, { headers = it }, enabled = !busy, inset = true)
                SwitchPreference(checked = customBody, onCheckedChange = { customBody = it }, title = "使用自定义体", summary = "关闭时使用抓到的体", enabled = !busy)
                if (customBody) {
                    TabRow(modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp), tabs = byteFormats, selectedTabIndex = byteFormats.indexOf(bodyFormat), onTabSelected = { if (!busy) bodyFormat = byteFormats[it] })
                    MonoField("请求体", body, { body = it }, enabled = !busy, inset = true)
                }
                TextField(value = iterations, onValueChange = { iterations = it }, label = "重复次数（顺序发送）", singleLine = true, modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp))
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Button(onClick = { send() }, enabled = !busy && running, modifier = Modifier.weight(1f)) {
                        Text(text = "重放")
                    }
                    if (busy) {
                        TextButton(
                            text = "取消",
                            onClick = {
                                requestId?.let { current ->
                                    scope.launch {
                                        runCatching { withContext(Dispatchers.IO) { backend.capture.invoke("capture.replay.cancel", mapOf("requestId" to current)) } }
                                    }
                                }
                            },
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
                if (!running) Text(text = "启动服务后才能重放。", modifier = Modifier.padding(start = 16.dp, top = 4.dp, end = 16.dp, bottom = 4.dp))
                results.forEach { Text(text = it, modifier = Modifier.padding(start = 16.dp, top = 4.dp, end = 16.dp, bottom = 4.dp)) }
            }
        }
        if (error != null) item { Card(modifier = Modifier.fillMaxWidth()) { Text(text = error.orEmpty(), modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) } }
    }
}

@Composable
internal fun StreamInjectPage(
    backend: MiuixBackend,
    running: Boolean,
    streamId: String,
    direction: String,
    opcode: Int,
    websocket: Boolean,
    onSent: () -> Unit,
) {
    if (CaptureLocalOnly()) return
    val scope = rememberCoroutineScope()
    var currentDirection by remember { mutableStateOf(direction) }
    var currentOpcode by remember { mutableStateOf(if (opcode == 2) 2 else 1) }
    var format by remember { mutableStateOf("Text") }
    var content by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var requestId by remember { mutableStateOf<String?>(null) }

    DisposableEffect(Unit) {
        onDispose {
            requestId?.let { id ->
                scope.launch {
                    runCatching { withContext(Dispatchers.IO) { backend.capture.invoke("capture.inject.cancel", mapOf("requestId" to id)) } }
                }
            }
        }
    }

    fun send() {
        if (busy) return
        busy = true
        error = null
        scope.launch {
            try {
                val bytes = parseBytes(format, content)
                if (websocket && currentOpcode == 1) {
                    require(formatBytesText("Text", bytes) != null) { "WebSocket 文本消息必须是有效的 UTF-8" }
                }
                val id = "miuix-stream-${UUID.randomUUID()}"
                requestId = id
                withContext(Dispatchers.IO) {
                    backend.capture.invoke(
                        "capture.inject",
                        mapOf(
                            "requestId" to id,
                            "streamId" to streamId,
                            "direction" to currentDirection,
                            "opcode" to if (websocket) currentOpcode else 0,
                            "data" to Base64.encodeToString(bytes, Base64.NO_WRAP),
                        ),
                    )
                }
                onSent()
            } catch (failure: Exception) {
                error = failure.message ?: failure.toString()
            } finally {
                busy = false
                requestId = null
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
                SelectionContainer { Text(text = "流 ID：$streamId") }
                Text(text = "方向", fontWeight = FontWeight.Bold)
                TabRow(
                    tabs = listOf("客户端到服务器", "服务器到客户端"),
                    selectedTabIndex = if (currentDirection == "server") 1 else 0,
                    onTabSelected = { currentDirection = if (it == 1) "server" else "client" },
                )
                Text(text = "客户端到服务器发往上游；服务器到客户端发往被抓的应用。")
                if (websocket) {
                    Text(text = "消息类型", fontWeight = FontWeight.Bold)
                    TabRow(
                        tabs = listOf("文本消息", "二进制消息"),
                        selectedTabIndex = if (currentOpcode == 2) 1 else 0,
                        onTabSelected = { currentOpcode = if (it == 1) 2 else 1 },
                    )
                }
                Text(text = "内容格式", fontWeight = FontWeight.Bold)
                TabRow(tabs = byteFormats, selectedTabIndex = byteFormats.indexOf(format), onTabSelected = { format = byteFormats[it] })
                MonoField("消息内容", content, { content = it }, enabled = !busy)
                if (websocket) Text(text = "取消正在进行的 WebSocket 写入会关闭其流，以保持消息分帧有效。")
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = { send() }, enabled = !busy && running, modifier = Modifier.weight(1f)) {
                        Text(text = "发送")
                    }
                    if (busy) {
                        TextButton(
                            text = "取消",
                            onClick = {
                                requestId?.let { id ->
                                    scope.launch {
                                        runCatching { withContext(Dispatchers.IO) { backend.capture.invoke("capture.inject.cancel", mapOf("requestId" to id)) } }
                                    }
                                }
                            },
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
                if (!running) Text(text = "启动服务后才能注入。")
                }
            }
        }
        if (error != null) item { Card(modifier = Modifier.fillMaxWidth()) { Text(text = error.orEmpty(), modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) } }
    }
}

@Composable
internal fun CollectionPage(backend: MiuixBackend, onOpenComposer: (String) -> Unit) {
    if (CaptureLocalOnly()) return
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var templates by remember { mutableStateOf<List<Map<String, Any?>>>(emptyList()) }
    var loaded by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var message by remember { mutableStateOf<String?>(null) }
    var pendingDelete by remember { mutableStateOf<String?>(null) }

    fun load() {
        if (busy) return
        busy = true
        scope.launch {
            try {
                val result = withContext(Dispatchers.IO) {
                    backend.capture.invoke("capture.collection.list", emptyMap()).asMap()
                }
                templates = result.rows("items")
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
                Text(text = "保存的请求模板保存在本机，清空抓包记录不会删除它们。点按模板在组包页打开。")
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = { load() }, enabled = !busy, modifier = Modifier.weight(1f)) { Text(text = "刷新") }
                    TextButton(
                        text = "导出",
                        onClick = {
                            scope.launch {
                                try {
                                    val json = withContext(Dispatchers.IO) {
                                        backend.capture.invoke("capture.collection.export", emptyMap()) as? String
                                            ?: error("导出失败")
                                    }
                                    val uri = backend.pickCreateDocument("B-box-requests.json") ?: return@launch
                                    withContext(Dispatchers.IO) {
                                        context.contentResolver.openOutputStream(uri, "wt")?.use { it.write(json.toByteArray()) }
                                            ?: error("无法导出")
                                    }
                                    message = "模板已导出"
                                } catch (failure: Exception) {
                                    error = failure.message ?: failure.toString()
                                }
                            }
                        },
                        enabled = !busy && templates.isNotEmpty(),
                        modifier = Modifier.weight(1f),
                    )
                    TextButton(
                        text = "导入",
                        onClick = {
                            scope.launch {
                                try {
                                    val uri = backend.pickOpenDocument() ?: return@launch
                                    val text = withContext(Dispatchers.IO) {
                                        context.contentResolver.openInputStream(uri)?.use { it.readBytes().toString(Charsets.UTF_8) }
                                            ?: error("无法读取文件")
                                    }
                                    val result = withContext(Dispatchers.IO) {
                                        backend.capture.invoke("capture.collection.import", mapOf("content" to text)).asMap()
                                    }
                                    message = "已导入 ${result.long("imported")} 个模板"
                                    load()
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
            }
        }
        if (error != null) item { Card(modifier = Modifier.fillMaxWidth()) { Text(text = error.orEmpty(), modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) } }
        if (message != null) item { Card(modifier = Modifier.fillMaxWidth()) { Text(text = message.orEmpty(), modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) } }
        if (!loaded) item { Card(modifier = Modifier.fillMaxWidth()) { Text(text = "正在加载模板…", modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) } }
        if (loaded && templates.isEmpty()) item { Card(modifier = Modifier.fillMaxWidth()) { Text(text = "没有保存的请求。", modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) } }
        items(templates, key = { it.str("id") }) { item ->
            Card(modifier = Modifier.fillMaxWidth()) {
                BasicComponent(
                    title = item.str("name").ifEmpty { "未命名模板" },
                    summary = "${item.str("method")} ${item.str("url")}",
                    endActions = {
                        TextButton(text = "删除", onClick = { pendingDelete = item.str("id") }, enabled = !busy)
                    },
                    onClick = { onOpenComposer(item.str("id")) },
                )
            }
        }
    }

    WindowDialog(
        show = pendingDelete != null,
        title = "删除模板",
        summary = "删除这个保存的请求？",
        onDismissRequest = { pendingDelete = null },
    ) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            TextButton(text = "取消", onClick = { pendingDelete = null }, modifier = Modifier.weight(1f))
            TextButton(
                text = "删除",
                onClick = {
                    val target = pendingDelete
                    pendingDelete = null
                    if (target != null) {
                        scope.launch {
                            try {
                                withContext(Dispatchers.IO) {
                                    backend.capture.invoke("capture.collection.delete", mapOf("id" to target))
                                }
                                load()
                            } catch (failure: Exception) {
                                error = failure.message ?: failure.toString()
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
internal fun ThrottlePage(backend: MiuixBackend) {
    if (CaptureLocalOnly()) return
    val scope = rememberCoroutineScope()
    var enabled by remember { mutableStateOf(false) }
    var download by remember { mutableStateOf("") }
    var upload by remember { mutableStateOf("") }
    var latency by remember { mutableStateOf("") }
    var hosts by remember { mutableStateOf("") }
    var preset by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var message by remember { mutableStateOf<String?>(null) }

    fun load() {
        if (busy) return
        busy = true
        scope.launch {
            try {
                val config = withContext(Dispatchers.IO) {
                    backend.capture.invoke("capture.throttle", emptyMap()).asMap()
                }
                enabled = config.bool("enabled")
                download = config.long("downloadKBps").let { if (it > 0) it.toString() else "" }
                upload = config.long("uploadKBps").let { if (it > 0) it.toString() else "" }
                latency = config.long("latencyMs").let { if (it > 0) it.toString() else "" }
                hosts = config.strings("hosts").joinToString("\n")
                preset = config.str("preset")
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
        if (busy) return
        busy = true
        message = null
        scope.launch {
            try {
                fun number(text: String, max: Int, label: String): Int {
                    if (text.trim().isEmpty()) return 0
                    return text.trim().toIntOrNull()?.takeIf { it in 0..max } ?: error("$label 超出范围")
                }
                val config = mutableMapOf<String, Any?>(
                    "enabled" to enabled,
                    "downloadKBps" to number(download, 1_000_000, "下载上限"),
                    "uploadKBps" to number(upload, 1_000_000, "上传上限"),
                    "latencyMs" to number(latency, 30_000, "延迟"),
                    "hosts" to hosts.lines().map { it.trim() }.filter { it.isNotEmpty() },
                )
                if (preset.isNotEmpty()) config["preset"] = preset
                withContext(Dispatchers.IO) {
                    backend.capture.invoke("capture.throttle.set", mapOf("config" to config))
                }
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
                Text(text = "弱网模拟作用于整个进程的记录流量；参数保存在本机，重启后自动关闭。", modifier = Modifier.padding(start = 16.dp, top = 12.dp, end = 16.dp, bottom = 4.dp))
                SwitchPreference(checked = enabled, onCheckedChange = { enabled = it }, title = "启用弱网模拟", enabled = !busy)
                Text(text = "预设", modifier = Modifier.padding(start = 16.dp, top = 4.dp, end = 16.dp, bottom = 4.dp))
                val presets = listOf(
                    Triple("slow_3g", "Slow 3G", Triple("50", "25", "400")),
                    Triple("fast_3g", "Fast 3G", Triple("180", "80", "150")),
                    Triple("4g", "4G", Triple("1500", "750", "40")),
                    Triple("high_latency", "高延迟", Triple("", "", "800")),
                )
                presets.forEach { (id, label, values) ->
                    BasicComponent(
                        title = label,
                        summary = "下载 ${values.first.ifEmpty { "不限" }} · 上传 ${values.second.ifEmpty { "不限" }} · 延迟 ${values.third} ms",
                        endActions = {
                            RadioButton(
                                selected = preset == id,
                                onClick = {
                                    preset = id
                                    download = values.first
                                    upload = values.second
                                    latency = values.third
                                },
                                enabled = !busy,
                            )
                        },
                        onClick = {
                            preset = id
                            download = values.first
                            upload = values.second
                            latency = values.third
                        },
                    )
                }
                TextField(value = download, onValueChange = { download = it; preset = "" }, label = "下载上限 KB/s（空为不限）", singleLine = true, modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp))
                TextField(value = upload, onValueChange = { upload = it; preset = "" }, label = "上传上限 KB/s（空为不限）", singleLine = true, modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp))
                TextField(value = latency, onValueChange = { latency = it; preset = "" }, label = "附加延迟 ms（空为 0）", singleLine = true, modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp))
                MonoField("主机（每行一个，空为全部）", hosts, { hosts = it }, enabled = !busy, inset = true)
                Row(
                    modifier = Modifier.fillMaxWidth().padding(start = 16.dp, top = 4.dp, end = 16.dp, bottom = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Button(onClick = { save() }, enabled = !busy, modifier = Modifier.weight(1f)) { Text(text = "保存") }
                    TextButton(text = "重新加载", onClick = { load() }, enabled = !busy, modifier = Modifier.weight(1f))
                }
            }
        }
        if (error != null) item { Card(modifier = Modifier.fillMaxWidth()) { Text(text = error.orEmpty(), modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) } }
        if (message != null) item { Card(modifier = Modifier.fillMaxWidth()) { Text(text = message.orEmpty(), modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) } }
    }
}
