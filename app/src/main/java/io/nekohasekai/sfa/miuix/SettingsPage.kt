package io.nekohasekai.sfa.miuix

import android.content.Intent
import android.net.Uri
import android.os.PowerManager
import android.provider.Settings as AndroidSettings
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import io.nekohasekai.libbox.Libbox
import io.nekohasekai.sfa.constant.Status
import io.nekohasekai.sfa.database.Settings
import io.nekohasekai.sfa.flutter.AppListCache
import io.nekohasekai.sfa.vendor.PackageQueryManager
import io.nekohasekai.sfa.vendor.PerAppProxyScanner
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.Button
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.Checkbox
import top.yukonga.miuix.kmp.basic.CircularProgressIndicator
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.RadioButton
import top.yukonga.miuix.kmp.basic.TabRow
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.basic.TextField
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.extended.ChevronForward
import top.yukonga.miuix.kmp.preference.SwitchPreference
import top.yukonga.miuix.kmp.window.WindowDialog
import androidx.compose.ui.state.ToggleableState

internal sealed interface SettingsDestination {
    val title: String

    data object Home : SettingsDestination {
        override val title = "设置"
    }

    data object Appearance : SettingsDestination {
        override val title = "外观"
    }

    data object Service : SettingsDestination {
        override val title = "服务"
    }

    data object Core : SettingsDestination {
        override val title = "核心"
    }

    data object Access : SettingsDestination {
        override val title = "访问控制"
    }

    data object Backup : SettingsDestination {
        override val title = "备份与恢复"
    }
}

@Composable
internal fun SettingsHomePage(onOpen: (SettingsDestination) -> Unit) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Card(modifier = Modifier.fillMaxWidth()) {
                SettingsRow("外观", "主题深浅色") { onOpen(SettingsDestination.Appearance) }
                SettingsRow("服务", "VPN 与通知设置") { onOpen(SettingsDestination.Service) }
                SettingsRow("核心", "核心版本与内存设置") { onOpen(SettingsDestination.Core) }
                SettingsRow("访问控制", "分应用代理") { onOpen(SettingsDestination.Access) }
                SettingsRow("备份与恢复", "本地与 WebDAV 备份") { onOpen(SettingsDestination.Backup) }
            }
        }
    }
}

@Composable
private fun SettingsRow(title: String, summary: String, showArrow: Boolean = true, onClick: () -> Unit) {
    BasicComponent(
        title = title,
        summary = summary,
        endActions = {
            if (showArrow) {
                Icon(imageVector = MiuixIcons.ChevronForward, contentDescription = null)
            }
        },
        onClick = onClick,
    )
}

@Composable
internal fun AppearancePage(themeName: String, onThemeChange: (String) -> Unit) {
    val options = listOf("system" to "跟随系统", "light" to "浅色", "dark" to "深色")
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Card(modifier = Modifier.fillMaxWidth()) {
                Text(text = "主题", modifier = Modifier.padding(start = 16.dp, top = 12.dp, end = 16.dp, bottom = 4.dp))
                options.forEach { (value, label) ->
                    BasicComponent(
                        title = label,
                        endActions = {
                            RadioButton(selected = themeName == value, onClick = { onThemeChange(value) })
                        },
                        onClick = { onThemeChange(value) },
                    )
                }
                Text(text = "主题选择与原界面共用同一偏好存储。强调色等其他外观选项尚未迁移。", modifier = Modifier.padding(start = 16.dp, top = 4.dp, end = 16.dp, bottom = 12.dp))
            }
        }
    }
}

@Composable
internal fun ServiceSettingsPage(backend: MiuixBackend, serviceStatus: Status) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var snapshot by remember { mutableStateOf<Map<String, Any?>>(emptyMap()) }
    var clipboardImport by remember { mutableStateOf(true) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val transitioning = serviceStatus == Status.Starting || serviceStatus == Status.Stopping

    fun load() {
        snapshot = backend.settingsSnapshot()
        clipboardImport = readUiPreferences(context)["clipboardImport"] != false
    }

    LaunchedEffect(Unit) {
        withContext(Dispatchers.IO) { Settings.dataStore.initialize() }
        load()
    }

    fun setAutoRestart(key: String, value: Boolean) {
        if (busy || transitioning) return
        busy = true
        error = null
        scope.launch {
            try {
                backend.setServiceSetting(key, value, true)
            } catch (failure: Exception) {
                error = failure.message ?: failure.toString()
            } finally {
                busy = false
                load()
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
                SwitchPreference(
                    checked = snapshot["allowBypass"] == true,
                    onCheckedChange = { setAutoRestart("allowBypass", it) },
                    title = "允许 VPN 绕过",
                    enabled = !busy && !transitioning,
                )
                SwitchPreference(
                    checked = snapshot["autoRedirect"] == true,
                    onCheckedChange = { setAutoRestart("autoRedirect", it) },
                    title = "自动重定向",
                    enabled = !busy && !transitioning,
                )
                SwitchPreference(
                    checked = snapshot["dynamicNotification"] == true,
                    onCheckedChange = { setAutoRestart("dynamicNotification", it) },
                    title = "动态通知",
                    enabled = !busy && !transitioning,
                )
                SwitchPreference(
                    checked = clipboardImport,
                    onCheckedChange = { value ->
                        scope.launch {
                            try {
                                saveUiPreferences(context, mapOf("clipboardImport" to value))
                                clipboardImport = value
                                error = null
                            } catch (failure: Exception) {
                                error = failure.message ?: failure.toString()
                            }
                        }
                    },
                    title = "剪贴板节点导入提示",
                )
                val batteryExempt = snapshot["batteryExempt"] == true
                BasicComponent(
                    title = "电池优化",
                    summary = if (batteryExempt) "已授权" else "未授权",
                    endActions = {
                        if (!batteryExempt) TextButton(
                            text = "点按授权",
                            onClick = {
                                runCatching {
                                    context.startActivity(
                                        Intent(
                                            AndroidSettings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
                                            Uri.parse("package:${context.packageName}"),
                                        ),
                                    )
                                }.onFailure { error = it.message ?: it.toString() }
                            },
                        )
                    },
                )
            }
        }
    }
}

@Composable
internal fun CoreSettingsPage(backend: MiuixBackend, serviceStatus: Status) {
    val scope = rememberCoroutineScope()
    var snapshot by remember { mutableStateOf<Map<String, Any?>>(emptyMap()) }
    var memoryLimit by remember { mutableStateOf("50") }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var message by remember { mutableStateOf<String?>(null) }

    fun load() {
        snapshot = backend.settingsSnapshot()
        memoryLimit = ((snapshot["oomMemoryLimitMB"] as? Number)?.toInt() ?: 50).toString()
    }

    LaunchedEffect(Unit) {
        withContext(Dispatchers.IO) { Settings.dataStore.initialize() }
        load()
    }

    fun patch(values: Map<String, Any?>) {
        if (busy) return
        busy = true
        error = null
        scope.launch {
            try {
                backend.patchSettings(values)
                message = if (serviceStatus == Status.Started) "重启服务后生效" else null
            } catch (failure: Exception) {
                error = failure.message ?: failure.toString()
            } finally {
                busy = false
                load()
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
        if (message != null) {
            item {
                Card(modifier = Modifier.fillMaxWidth()) { Text(text = message.orEmpty(), modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) }
            }
        }
        item {
            Card(modifier = Modifier.fillMaxWidth()) {
                BasicComponent(title = "核心版本", summary = Libbox.version())
                SwitchPreference(
                    checked = snapshot["disableDeprecatedWarnings"] == true,
                    onCheckedChange = { patch(mapOf("disableDeprecatedWarnings" to it)) },
                    title = "禁用弃用警告",
                    enabled = !busy,
                )
                SwitchPreference(
                    checked = snapshot["oomKillerEnabled"] == true,
                    onCheckedChange = { patch(mapOf("oomKillerEnabled" to it)) },
                    title = "启用内存保护",
                    enabled = !busy,
                )
                SwitchPreference(
                    checked = snapshot["oomKillerDisabled"] == true,
                    onCheckedChange = { patch(mapOf("oomKillerDisabled" to it)) },
                    title = "禁用核心内存回收",
                    enabled = !busy,
                )
                SwitchPreference(
                    checked = snapshot["powerReportEnabled"] == true,
                    onCheckedChange = { patch(mapOf("powerReportEnabled" to it)) },
                    title = "功耗报告",
                    enabled = !busy,
                )
                TextField(
                    value = memoryLimit,
                    onValueChange = { memoryLimit = it.filter(Char::isDigit) },
                    label = "内存上限（MiB，10–4096）",
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
                )
                TextButton(
                    text = "保存内存上限",
                    onClick = {
                        val value = memoryLimit.toIntOrNull()
                        if (value == null || value !in 10..4096) {
                            error = "内存上限须在 10 到 4096 MiB 之间"
                        } else {
                            patch(mapOf("oomMemoryLimitMB" to value))
                        }
                    },
                    enabled = !busy,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }
}

private data class AccessApp(val packageName: String, val name: String, val system: Boolean, val internet: Boolean)

@Composable
internal fun AccessPage(backend: MiuixBackend) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val cache =
        remember {
            AppListCache {
                val packageManager = context.packageManager
                PackageQueryManager.getInstalledPackages(android.content.pm.PackageManager.GET_PERMISSIONS)
                    .mapNotNull { info ->
                        if (info.packageName == context.packageName) return@mapNotNull null
                        val application = info.applicationInfo ?: return@mapNotNull null
                        AppListCache.Entry(
                            packageName = info.packageName,
                            system = application.flags and android.content.pm.ApplicationInfo.FLAG_SYSTEM != 0,
                            internet = info.requestedPermissions?.contains(android.Manifest.permission.INTERNET) == true,
                            updatedAt = info.lastUpdateTime,
                            loadLabel = { application.loadLabel(packageManager).toString() },
                        )
                    }
            }
        }
    var apps by remember { mutableStateOf<List<AccessApp>?>(null) }
    var enabled by remember { mutableStateOf(false) }
    var managed by remember { mutableStateOf(false) }
    var mode by remember { mutableStateOf(1) }
    var selected by remember { mutableStateOf<Set<String>>(emptySet()) }
    var savedEnabled by remember { mutableStateOf(false) }
    var savedManaged by remember { mutableStateOf(false) }
    var savedMode by remember { mutableStateOf(1) }
    var savedSelected by remember { mutableStateOf<Set<String>>(emptySet()) }
    var query by remember { mutableStateOf("") }
    var showSystem by remember { mutableStateOf(false) }
    var showOffline by remember { mutableStateOf(false) }
    var selectedOnly by remember { mutableStateOf(false) }
    var queryMode by remember { mutableStateOf(Settings.PACKAGE_QUERY_MODE_SHIZUKU) }
    var busy by remember { mutableStateOf(false) }
    var scanning by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var message by remember { mutableStateOf<String?>(null) }

    val dirty = enabled != savedEnabled || managed != savedManaged || mode != savedMode || selected != savedSelected
    val effectiveSelected = if (managed) Settings.perAppProxyManagedList else selected

    fun loadDraft() {
        val snapshot = backend.settingsSnapshot()
        enabled = snapshot["perAppEnabled"] == true
        managed = snapshot["perAppManaged"] == true
        mode = if ((snapshot["perAppMode"] as? Number)?.toInt() == 2) 2 else 1
        selected = ((snapshot["perAppList"] as? List<*>)?.mapNotNull { it as? String } ?: emptyList()).toSet()
        savedEnabled = enabled
        savedManaged = managed
        savedMode = mode
        savedSelected = selected
        queryMode = snapshot["queryMode"] as? String ?: Settings.PACKAGE_QUERY_MODE_SHIZUKU
    }

    fun loadApps(refresh: Boolean) {
        scope.launch {
            try {
                val rows =
                    cache.list(
                        key = "${PackageQueryManager.strategy}:${context.resources.configuration.locales.toLanguageTags()}",
                        refresh = refresh,
                        showSystem = true,
                        showOffline = true,
                    )
                apps =
                    rows.map { row ->
                        AccessApp(
                            packageName = row["package"]?.toString().orEmpty(),
                            name = row["name"]?.toString().orEmpty(),
                            system = row["system"] == true,
                            internet = row["internet"] == true,
                        )
                    }.sortedBy { it.name.lowercase() }
                error = null
            } catch (failure: Exception) {
                error = failure.message ?: failure.toString()
                apps = emptyList()
            }
        }
    }

    LaunchedEffect(Unit) {
        withContext(Dispatchers.IO) { Settings.dataStore.initialize() }
        loadDraft()
        loadApps(refresh = true)
    }

    fun save() {
        if (busy) return
        busy = true
        error = null
        scope.launch {
            try {
                backend.patchSettings(
                    mapOf(
                        "perAppEnabled" to enabled,
                        "perAppManaged" to managed,
                        "perAppMode" to mode,
                        "perAppList" to selected.sorted(),
                    ),
                )
                savedEnabled = enabled
                savedManaged = managed
                savedMode = mode
                savedSelected = selected
                message = "已保存，重启服务后生效"
            } catch (failure: Exception) {
                error = failure.message ?: failure.toString()
            } finally {
                busy = false
            }
        }
    }

    val visibleApps =
        (apps ?: emptyList()).filter { app ->
            (showSystem || !app.system) &&
                (showOffline || app.internet) &&
                (!selectedOnly || app.packageName in effectiveSelected) &&
                (query.isBlank() || "${app.name} ${app.packageName}".contains(query.trim(), ignoreCase = true))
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
        item {
            Card(modifier = Modifier.fillMaxWidth()) {
                SwitchPreference(
                    checked = enabled,
                    onCheckedChange = { if (!busy) enabled = it },
                    title = "访问控制",
                    summary =
                        when {
                            !enabled -> "访问控制已禁用"
                            managed -> "托管应用列表，停用后可编辑选择"
                            mode == 2 -> "仅所选应用使用 VPN"
                            else -> "所选应用绕过 VPN"
                        },
                    enabled = !busy,
                )
                SwitchPreference(
                    checked = managed,
                    onCheckedChange = { if (!busy) managed = it },
                    title = "托管应用列表",
                    enabled = !busy,
                )
                Text(text = "模式", fontWeight = FontWeight.Bold, modifier = Modifier.padding(start = 16.dp, top = 4.dp, end = 16.dp, bottom = 4.dp))
                TabRow(
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp).then(if (busy || managed) Modifier.alpha(0.5f) else Modifier),
                    tabs = listOf("绕过所选应用", "代理所选应用"),
                    selectedTabIndex = if (mode == 2) 1 else 0,
                    onTabSelected = { if (!busy && !managed) mode = if (it == 1) 2 else 1 },
                )
                Text(text = "已选 ${effectiveSelected.size} 个应用", modifier = Modifier.padding(start = 16.dp, top = 4.dp, end = 16.dp, bottom = 4.dp))
                if (dirty) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        TextButton(text = "放弃修改", onClick = { loadDraft() }, enabled = !busy, modifier = Modifier.weight(1f))
                        Button(onClick = { save() }, enabled = !busy, modifier = Modifier.weight(1f)) {
                            Text(text = "保存")
                        }
                    }
                }
                if (managed && !dirty) {
                    TextButton(
                        text = "重新扫描托管应用",
                        onClick = {
                            if (scanning || busy) return@TextButton
                            scanning = true
                            scope.launch {
                                try {
                                    Settings.saveManagedApps(PerAppProxyScanner.scanAllChinaApps())
                                    loadDraft()
                                    error = null
                                } catch (failure: Exception) {
                                    error = failure.message ?: failure.toString()
                                } finally {
                                    scanning = false
                                }
                            }
                        },
                        enabled = !scanning && !busy,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        }
        item {
            Card(modifier = Modifier.fillMaxWidth()) {
                TextField(
                    value = query,
                    onValueChange = { query = it },
                    label = "搜索应用",
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
                )
                SwitchPreference(
                    checked = showSystem,
                    onCheckedChange = { showSystem = it },
                    title = "显示系统应用",
                )
                SwitchPreference(
                    checked = showOffline,
                    onCheckedChange = { showOffline = it },
                    title = "显示无网络权限的应用",
                )
                SwitchPreference(
                    checked = selectedOnly,
                    onCheckedChange = { selectedOnly = it },
                    title = "仅显示已选",
                )
                Text(text = "应用查询方式", modifier = Modifier.padding(start = 16.dp, top = 4.dp, end = 16.dp, bottom = 4.dp))
                TabRow(
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                    tabs = listOf("Shizuku", "Root"),
                    selectedTabIndex = if (queryMode == Settings.PACKAGE_QUERY_MODE_ROOT) 1 else 0,
                    onTabSelected = { index ->
                        val next = if (index == 1) Settings.PACKAGE_QUERY_MODE_ROOT else Settings.PACKAGE_QUERY_MODE_SHIZUKU
                        if (next == queryMode) return@TabRow
                        scope.launch {
                            try {
                                backend.patchSettings(mapOf("queryMode" to next))
                                queryMode = next
                                loadApps(refresh = true)
                            } catch (failure: Exception) {
                                error = failure.message ?: failure.toString()
                            }
                        }
                    },
                )
                TextButton(
                    text = "授予 Shizuku 权限",
                    onClick = {
                        scope.launch {
                            runCatching { PackageQueryManager.requestShizukuPermission() }
                                .onFailure { error = it.message ?: it.toString() }
                            loadApps(refresh = true)
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                )
                TextButton(text = "刷新应用列表", onClick = { loadApps(refresh = true) }, modifier = Modifier.fillMaxWidth())
            }
        }
        val loaded = apps
        if (loaded == null) {
            item {
                Card(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                    CircularProgressIndicator()
                    Text(text = "正在加载应用…")
                    }
                }
            }
        } else if (visibleApps.isEmpty()) {
            item {
                Card(modifier = Modifier.fillMaxWidth()) { Text(text = "没有结果", modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) }
            }
        } else {
            item {
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column {
                    visibleApps.forEach { app ->
                    val checked = app.packageName in effectiveSelected
                    BasicComponent(
                        title = app.name,
                        summary = app.packageName,
                        endActions = {
                            Checkbox(
                                state = if (checked) ToggleableState.On else ToggleableState.Off,
                                onClick = {
                                    if (enabled && !managed && !busy) {
                                        selected = if (checked) selected - app.packageName else selected + app.packageName
                                    }
                                },
                                enabled = enabled && !managed && !busy,
                            )
                        },
                        onClick = {
                            if (enabled && !managed && !busy) {
                                selected = if (checked) selected - app.packageName else selected + app.packageName
                            }
                        },
                        enabled = enabled && !managed && !busy,
                    )
                    }
                    }
                }
            }
        }
    }
}

@Composable
internal fun BackupPage(backend: MiuixBackend, onPreferencesRestored: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var account by remember { mutableStateOf<Map<String, Any?>?>(null) }
    var accountLoaded by remember { mutableStateOf(false) }
    var checking by remember { mutableStateOf(false) }
    var connected by remember { mutableStateOf<Boolean?>(null) }
    var connectionError by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var message by remember { mutableStateOf<String?>(null) }
    var strategy by remember { mutableStateOf("Compatible") }
    var showAccountForm by remember { mutableStateOf(false) }
    var pendingRestore by remember { mutableStateOf<PendingRestore?>(null) }
    var scopeForRemote by remember { mutableStateOf<Boolean?>(null) }

    fun checkConnection() {
        if (account == null) {
            connected = null
            return
        }
        checking = true
        connected = null
        connectionError = null
        scope.launch {
            try {
                connected = backend.webdav.check()
            } catch (failure: Exception) {
                connected = false
                connectionError = failure.message ?: failure.toString()
            } finally {
                checking = false
            }
        }
    }

    fun loadAccount() {
        account = backend.webdav.snapshot()
        accountLoaded = true
        checkConnection()
    }

    LaunchedEffect(Unit) {
        strategy = readUiPreferences(context)["restoreStrategy"] as? String ?: "Compatible"
        loadAccount()
    }

    fun backupLocal() {
        if (busy) return
        busy = true
        error = null
        scope.launch {
            try {
                val bytes = backend.backups.encode(backend.backups.create())
                val uri = backend.pickCreateDocument("B-box-backup.json")
                if (uri != null) {
                    withContext(Dispatchers.IO) {
                        context.contentResolver.openOutputStream(uri, "wt")?.use { it.write(bytes) }
                            ?: error("无法保存备份")
                    }
                    message = "备份完成"
                }
            } catch (failure: Exception) {
                error = failure.message ?: failure.toString()
            } finally {
                busy = false
            }
        }
    }

    fun backupRemote() {
        if (busy) return
        busy = true
        error = null
        scope.launch {
            try {
                val bytes = backend.backups.encode(backend.backups.create())
                backend.webdav.upload(bytes)
                message = "备份完成"
            } catch (failure: Exception) {
                error = failure.message ?: failure.toString()
            } finally {
                busy = false
            }
        }
    }

    fun readRestore(remote: Boolean, restoreScope: String) {
        if (busy) return
        busy = true
        error = null
        scope.launch {
            try {
                val bytes =
                    if (remote) {
                        backend.webdav.download()
                    } else {
                        val uri = backend.pickOpenDocument() ?: return@launch
                        withContext(Dispatchers.IO) {
                            context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                                ?: error("无法读取备份")
                        }
                    }
                val backup = backend.backups.read(bytes, restoreScope)
                val count = (backup["profiles"] as? List<*>)?.size ?: 0
                pendingRestore = PendingRestore(backup, restoreScope, count)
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
        if (message != null) {
            item {
                Card(modifier = Modifier.fillMaxWidth()) { Text(text = message.orEmpty(), modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) }
            }
        }
        item {
            Card(modifier = Modifier.fillMaxWidth()) {
                Text(text = "远程", modifier = Modifier.padding(start = 16.dp, top = 12.dp, end = 16.dp, bottom = 4.dp))
                val current = account
                if (!accountLoaded) {
                    Text(text = "正在加载账户…", modifier = Modifier.padding(start = 16.dp, top = 4.dp, end = 16.dp, bottom = 12.dp))
                } else if (current == null) {
                    BasicComponent(
                        title = "没有账户",
                        summary = "绑定 WebDAV 账户",
                        endActions = {
                            TextButton(text = "绑定", onClick = { showAccountForm = true }, enabled = !busy)
                        },
                    )
                } else {
                    val user = current["user"] as? String ?: ""
                    BasicComponent(
                        title = user.ifEmpty { current["uri"] as? String ?: "" },
                        summary =
                            when {
                                checking -> "正在检查连接"
                                connected == true -> "已连接"
                                connected == false -> "连接失败"
                                else -> "连接状态未知"
                            },
                        endActions = {
                            TextButton(text = "编辑", onClick = { showAccountForm = true }, enabled = !busy)
                        },
                    )
                    if (connected == false && !connectionError.isNullOrEmpty()) {
                        SelectionContainer {
                            Text(
                                text = connectionError.orEmpty(),
                                modifier = Modifier.padding(start = 16.dp, top = 4.dp, end = 16.dp, bottom = 4.dp),
                            )
                        }
                    }
                    var fileName by remember(current) { mutableStateOf(current["fileName"] as? String ?: "B-box-backup.json") }
                    TextField(
                        value = fileName,
                        onValueChange = { fileName = it },
                        label = "备份文件名",
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
                    )
                    TextButton(
                        text = "保存文件名",
                        onClick = {
                            scope.launch {
                                try {
                                    backend.webdav.save(current + ("fileName" to fileName))
                                    loadAccount()
                                    error = null
                                } catch (failure: Exception) {
                                    error = failure.message ?: failure.toString()
                                }
                            }
                        },
                        enabled = !busy,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    SettingsRow("备份到 WebDAV", "上传当前备份", showArrow = false) { backupRemote() }
                    SettingsRow("从 WebDAV 恢复", "下载并恢复备份", showArrow = false) { scopeForRemote = true }
                }
            }
        }
        item {
            Card(modifier = Modifier.fillMaxWidth()) {
                Text(text = "本地", fontWeight = FontWeight.Bold, modifier = Modifier.padding(start = 16.dp, top = 12.dp, end = 16.dp, bottom = 4.dp))
                SettingsRow("备份到文件", "导出 B-box-backup.json", showArrow = false) { backupLocal() }
                SettingsRow("从文件恢复", "选择备份文件恢复", showArrow = false) { scopeForRemote = false }
            }
        }
        item {
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                Text(text = "恢复策略", fontWeight = FontWeight.Bold)
                TabRow(
                    tabs = listOf("兼容", "覆盖"),
                    selectedTabIndex = if (strategy == "Override") 1 else 0,
                    onTabSelected = { index ->
                        val next = if (index == 1) "Override" else "Compatible"
                        strategy = next
                        scope.launch {
                            runCatching { saveUiPreferences(context, mapOf("restoreStrategy" to next)) }
                                .onFailure { error = it.message ?: it.toString() }
                        }
                    },
                )
                }
            }
        }
    }

    if (showAccountForm) {
        WebDavFormDialog(
            initial = account,
            onDismiss = { showAccountForm = false },
            onSave = { value ->
                showAccountForm = false
                scope.launch {
                    try {
                        backend.webdav.save(value)
                        loadAccount()
                        error = null
                    } catch (failure: Exception) {
                        error = failure.message ?: failure.toString()
                    }
                }
            },
        )
    }

    WindowDialog(
        show = scopeForRemote != null,
        title = "恢复",
        summary = "选择恢复范围",
        onDismissRequest = { scopeForRemote = null },
    ) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            TextButton(
                text = "仅恢复配置",
                onClick = {
                    val remote = scopeForRemote ?: false
                    scopeForRemote = null
                    readRestore(remote, "profiles")
                },
                modifier = Modifier.weight(1f),
            )
            TextButton(
                text = "恢复全部数据",
                onClick = {
                    val remote = scopeForRemote ?: false
                    scopeForRemote = null
                    readRestore(remote, "all")
                },
                modifier = Modifier.weight(1f),
            )
        }
    }

    val restore = pendingRestore
    WindowDialog(
        show = restore != null,
        title = "恢复备份",
        summary =
            restore?.let {
                buildString {
                    append("恢复 ${it.count} 个配置？")
                    append(
                        if (strategy == "Override") {
                            "备份中没有的配置将被删除。"
                        } else {
                            "匹配的配置将被替换，其他配置保留。"
                        },
                    )
                    if (it.scope == "all") append("应用设置与远程服务器也会恢复。")
                }
            },
        onDismissRequest = { pendingRestore = null },
    ) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            TextButton(text = "取消", onClick = { pendingRestore = null }, modifier = Modifier.weight(1f))
            TextButton(
                text = "恢复",
                onClick = {
                    val target = pendingRestore
                    pendingRestore = null
                    if (target != null) {
                        busy = true
                        scope.launch {
                            try {
                                backend.backups.restore(target.backup, target.scope, strategy)
                                if (target.scope == "all") {
                                    loadAccount()
                                    onPreferencesRestored()
                                }
                                message = "恢复完成"
                                error = null
                            } catch (failure: Exception) {
                                error = failure.message ?: failure.toString()
                            } finally {
                                busy = false
                            }
                        }
                    }
                },
                modifier = Modifier.weight(1f),
            )
        }
    }
}

private data class PendingRestore(val backup: Map<String, Any?>, val scope: String, val count: Int)

@Composable
private fun WebDavFormDialog(
    initial: Map<String, Any?>?,
    onDismiss: () -> Unit,
    onSave: (Map<String, Any?>?) -> Unit,
) {
    var uri by remember { mutableStateOf(initial?.get("uri") as? String ?: "") }
    var user by remember { mutableStateOf(initial?.get("user") as? String ?: "") }
    var password by remember { mutableStateOf(initial?.get("password") as? String ?: "") }
    var confirmDelete by remember { mutableStateOf(false) }

    WindowDialog(
        show = true,
        title = "WebDAV 配置",
        summary = "输入 WebDAV 目录地址，备份存放在其 B-box 文件夹中。",
        onDismissRequest = onDismiss,
    ) {
        Column(
            modifier = Modifier.verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
        TextField(
            value = uri,
            onValueChange = { uri = it },
            label = "地址",
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
            modifier = Modifier.fillMaxWidth(),
        )
        TextField(
            value = user,
            onValueChange = { user = it },
            label = "账户（可空）",
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
        TextField(
            value = password,
            onValueChange = { password = it },
            label = "密码（可空）",
            singleLine = true,
            visualTransformation = PasswordVisualTransformation(),
            modifier = Modifier.fillMaxWidth(),
        )
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            TextButton(text = "取消", onClick = onDismiss, modifier = Modifier.weight(1f))
            Button(
                onClick = {
                    onSave(
                        mapOf(
                            "uri" to uri.trim(),
                            "user" to user,
                            "password" to password,
                            "fileName" to (initial?.get("fileName") as? String ?: "B-box-backup.json"),
                        ),
                    )
                },
                modifier = Modifier.weight(1f),
            ) {
                Text(text = "保存")
            }
        }
        if (initial != null) {
            TextButton(text = "删除账户", onClick = { confirmDelete = true }, modifier = Modifier.fillMaxWidth())
        }
        }
    }

    WindowDialog(
        show = confirmDelete,
        title = "删除 WebDAV 账户",
        summary = "确定删除此账户？",
        onDismissRequest = { confirmDelete = false },
    ) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            TextButton(text = "取消", onClick = { confirmDelete = false }, modifier = Modifier.weight(1f))
            TextButton(
                text = "删除",
                onClick = {
                    confirmDelete = false
                    onSave(null)
                },
                modifier = Modifier.weight(1f),
            )
        }
    }
}
