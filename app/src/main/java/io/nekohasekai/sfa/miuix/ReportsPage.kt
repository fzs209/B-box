package io.nekohasekai.sfa.miuix

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.CircularProgressIndicator
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.extended.ChevronForward
import top.yukonga.miuix.kmp.preference.SwitchPreference
import top.yukonga.miuix.kmp.window.WindowDialog
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private data class ReportSummary(val id: String, val date: Long, val read: Boolean)

private data class ReportFile(val name: String, val label: String, val kind: String, val size: Long)

@Suppress("UNCHECKED_CAST")
private fun rowsOf(value: Any?): List<Map<String, Any?>> =
    (value as? List<*>)?.mapNotNull { it as? Map<String, Any?> } ?: emptyList()

@Composable
internal fun ReportsListPage(
    backend: MiuixBackend,
    kind: String,
    onOpenReport: (String) -> Unit,
) {
    val scope = rememberCoroutineScope()
    var reports by remember { mutableStateOf<List<ReportSummary>?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var confirmClear by remember { mutableStateOf(false) }

    fun load() {
        scope.launch {
            try {
                val raw = backend.reports.invoke("reports.list", mapOf("kind" to kind))
                reports =
                    rowsOf(raw).map { row ->
                        ReportSummary(
                            id = row["id"]?.toString().orEmpty(),
                            date = (row["date"] as? Number)?.toLong() ?: 0L,
                            read = row["read"] == true,
                        )
                    }
                error = null
            } catch (failure: Exception) {
                error = failure.message ?: failure.toString()
                reports = emptyList()
            }
        }
    }

    LaunchedEffect(kind) { load() }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                TextButton(text = "刷新", onClick = { load() }, modifier = Modifier.weight(1f))
                TextButton(text = "清空", onClick = { confirmClear = true }, modifier = Modifier.weight(1f))
            }
        }
        if (error != null) {
            item {
                Card(modifier = Modifier.fillMaxWidth()) { Text(text = error.orEmpty(), modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) }
            }
        }
        val loaded = reports
        if (loaded == null) {
            item {
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    CircularProgressIndicator()
                    Text(text = "正在加载报告…")
                    }
                }
            }
        } else if (loaded.isEmpty()) {
            item {
                Card(modifier = Modifier.fillMaxWidth()) { Text(text = "没有报告", modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) }
            }
        } else {
            items(loaded, key = { it.id }) { report ->
                Card(modifier = Modifier.fillMaxWidth()) {
                    BasicComponent(
                        title = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault()).format(Date(report.date)),
                        summary = if (report.read) "已读" else "未读",
                        endActions = {
                            Icon(imageVector = MiuixIcons.ChevronForward, contentDescription = null)
                        },
                        onClick = { onOpenReport(report.id) },
                    )
                }
            }
        }
    }

    WindowDialog(
        show = confirmClear,
        title = "清空报告",
        summary = "删除全部${reportTitle(kind)}？",
        onDismissRequest = { confirmClear = false },
    ) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            TextButton(text = "取消", onClick = { confirmClear = false }, modifier = Modifier.weight(1f))
            TextButton(
                text = "清空",
                onClick = {
                    confirmClear = false
                    scope.launch {
                        try {
                            backend.reports.invoke("reports.clear", mapOf("kind" to kind))
                            load()
                        } catch (failure: Exception) {
                            error = failure.message ?: failure.toString()
                        }
                    }
                },
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@Composable
internal fun ReportDetailPage(
    backend: MiuixBackend,
    kind: String,
    id: String,
    onOpenText: (String, String) -> Unit,
    onDeleted: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    var files by remember { mutableStateOf<List<ReportFile>?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var includeConfig by remember { mutableStateOf(false) }
    var includeLogs by remember { mutableStateOf(true) }
    var encrypt by remember { mutableStateOf(true) }
    var busy by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }

    fun args(): Map<String, Any?> = mapOf("kind" to kind, "id" to id)

    LaunchedEffect(kind, id) {
        try {
            val raw = backend.reports.invoke("reports.files", args())
            files =
                rowsOf(raw).map { row ->
                    ReportFile(
                        name = row["name"]?.toString().orEmpty(),
                        label = row["label"]?.toString().orEmpty(),
                        kind = row["kind"]?.toString().orEmpty(),
                        size = (row["size"] as? Number)?.toLong() ?: 0L,
                    )
                }
        } catch (failure: Exception) {
            error = failure.message ?: failure.toString()
            files = emptyList()
        }
    }

    fun save(name: String) {
        scope.launch {
            busy = true
            try {
                backend.reports.invoke("reports.save", args() + ("name" to name))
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
        if (error != null) {
            item {
                Card(modifier = Modifier.fillMaxWidth()) { Text(text = error.orEmpty(), modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) }
            }
        }
        item {
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(text = "报告 $id")
                }
            }
        }
        val loaded = files
        if (loaded == null) {
            item {
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    CircularProgressIndicator()
                    Text(text = "正在加载报告文件…")
                    }
                }
            }
        } else if (loaded.isEmpty()) {
            item {
                Card(modifier = Modifier.fillMaxWidth()) { Text(text = "没有报告文件", modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) }
            }
        } else {
            items(loaded, key = { it.name }) { file ->
                Card(modifier = Modifier.fillMaxWidth()) {
                    BasicComponent(
                        title = file.label,
                        summary = formatBytes(file.size),
                        endActions = {
                            TextButton(text = "导出", onClick = { save(file.name) }, enabled = !busy)
                            if (file.kind != "PROFILE") {
                                Icon(imageVector = MiuixIcons.ChevronForward, contentDescription = null)
                            }
                        },
                        onClick = {
                            if (file.kind == "PROFILE") {
                                save(file.name)
                            } else {
                                onOpenText(file.name, file.label)
                            }
                        },
                    )
                }
            }
        }
        item {
            Card(modifier = Modifier.fillMaxWidth()) {
                Text(text = "导出", fontWeight = FontWeight.Bold, modifier = Modifier.padding(start = 16.dp, top = 12.dp, end = 16.dp, bottom = 4.dp))
                SwitchPreference(
                    checked = includeConfig,
                    onCheckedChange = { includeConfig = it },
                    title = "包含配置",
                )
                SwitchPreference(
                    checked = includeLogs,
                    onCheckedChange = { includeLogs = it },
                    title = "包含日志",
                )
                SwitchPreference(
                    checked = encrypt,
                    onCheckedChange = { encrypt = it },
                    title = "为 sing-box 维护者加密",
                )
                TextButton(
                    text = "导出归档",
                    onClick = {
                        scope.launch {
                            busy = true
                            try {
                                backend.reports.invoke(
                                    "reports.export",
                                    args() + mapOf(
                                        "config" to includeConfig,
                                        "logs" to includeLogs,
                                        "encrypt" to encrypt,
                                    ),
                                )
                                error = null
                            } catch (failure: Exception) {
                                error = failure.message ?: failure.toString()
                            } finally {
                                busy = false
                            }
                        }
                    },
                    enabled = !busy,
                    modifier = Modifier.fillMaxWidth(),
                )
                TextButton(
                    text = "删除报告",
                    onClick = { confirmDelete = true },
                    enabled = !busy,
                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 8.dp),
                )
            }
        }
    }

    WindowDialog(
        show = confirmDelete,
        title = "删除",
        summary = "删除此报告？",
        onDismissRequest = { confirmDelete = false },
    ) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            TextButton(text = "取消", onClick = { confirmDelete = false }, modifier = Modifier.weight(1f))
            TextButton(
                text = "删除",
                onClick = {
                    confirmDelete = false
                    scope.launch {
                        try {
                            backend.reports.invoke("reports.delete", args())
                            onDeleted()
                        } catch (failure: Exception) {
                            error = failure.message ?: failure.toString()
                        }
                    }
                },
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@Composable
internal fun ReportTextPage(backend: MiuixBackend, kind: String, id: String, name: String) {
    var content by remember { mutableStateOf<String?>(null) }
    var error by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(kind, id, name) {
        try {
            val raw =
                backend.reports.invoke(
                    "reports.read",
                    mapOf("kind" to kind, "id" to id, "name" to name),
                )
            content = raw?.toString().orEmpty()
        } catch (failure: Exception) {
            error = failure.message ?: failure.toString()
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                when {
                    error != null -> Text(text = error.orEmpty())
                    content == null -> {
                        CircularProgressIndicator()
                        Text(text = "正在加载…")
                    }
                    else -> SelectionContainer {
                        Text(
                            text = content.orEmpty(),
                            fontFamily = FontFamily.Monospace,
                            fontSize = 12.sp,
                            modifier = Modifier.horizontalScroll(rememberScrollState()),
                        )
                    }
                }
                }
            }
        }
    }
}
