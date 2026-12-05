package io.nekohasekai.sfa.miuix

import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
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
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.nekohasekai.sfa.backend.dashboard.DashboardViewModel
import io.nekohasekai.sfa.database.Profile
import io.nekohasekai.sfa.database.ProfileManager
import io.nekohasekai.sfa.database.Settings
import io.nekohasekai.sfa.database.TypedProfile
import io.nekohasekai.sfa.flutter.BoxNodeSubscriptions
import io.nekohasekai.sfa.flutter.BoxProfiles
import io.nekohasekai.sfa.utils.RemoteControlManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.Button
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.CircularProgressIndicator
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.RadioButton
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.basic.TextField
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.extended.ChevronForward
import top.yukonga.miuix.kmp.icon.extended.Delete
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.window.WindowDialog
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
internal fun ProfilesPage(
    profiles: BoxProfiles,
    subscriptions: BoxNodeSubscriptions,
    dashboardViewModel: DashboardViewModel,
    onOpenDetail: (Long) -> Unit,
    onOpenQr: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var profileList by remember { mutableStateOf<List<Profile>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var selectedId by remember { mutableStateOf(-1L) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var message by remember { mutableStateOf<String?>(null) }
    var pendingDelete by remember { mutableStateOf<Profile?>(null) }
    var showUrlImport by remember { mutableStateOf(false) }
    val remoteServer by RemoteControlManager.remoteServer.collectAsStateWithLifecycle()
    val remote = remoteServer != null

    fun reload() {
        scope.launch {
            try {
                val loaded =
                    withContext(Dispatchers.IO) {
                        Settings.dataStore.initialize()
                        profiles.ensureDefault()
                        ProfileManager.list() to Settings.selectedProfile
                    }
                profileList = loaded.first
                selectedId = loaded.second
            } catch (failure: Exception) {
                error = failure.message ?: failure.toString()
            } finally {
                loading = false
            }
        }
    }

    LaunchedEffect(Unit) { reload() }
    DisposableEffect(Unit) {
        val callback: () -> Unit = { reload() }
        ProfileManager.registerCallback(callback)
        onDispose { ProfileManager.unregisterCallback(callback) }
    }

    fun runOperation(action: suspend () -> String?) {
        if (busy) return
        busy = true
        error = null
        scope.launch {
            try {
                message = withContext(Dispatchers.IO) { action() }
            } catch (failure: Exception) {
                error = failure.message ?: failure.toString()
            } finally {
                busy = false
                reload()
            }
        }
    }

    val fileLauncher =
        rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            if (uri != null) {
                runOperation {
                    val bytes =
                        context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                            ?: error("无法读取所选文件")
                    val name =
                        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
                            if (cursor.moveToFirst()) cursor.getString(0) else null
                        } ?: uri.lastPathSegment ?: "Imported profile"
                    val decoded = profiles.decode(bytes, name)
                    saveDecodedProfile(profiles, decoded, name)
                    "已导入配置"
                }
            }
        }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (remote) {
            item {
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
                    Text(text = "远程会话中")
                    Text(text = "断开远程会话后才能编辑本地配置。")
                    }
                }
            }
        }
        if (error != null) {
            item {
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
                    Text(text = error.orEmpty())
                    }
                }
            }
        }
        if (message != null) {
            item {
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
                    Text(text = message.orEmpty())
                    }
                }
            }
        }
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Button(
                    onClick = { fileLauncher.launch(arrayOf("*/*")) },
                    enabled = !busy && !remote,
                    modifier = Modifier.weight(1f),
                ) {
                    Text(text = "从文件导入")
                }
                Button(
                    onClick = { showUrlImport = true },
                    enabled = !busy && !remote,
                    modifier = Modifier.weight(1f),
                ) {
                    Text(text = "从 URL 导入")
                }
                Button(
                    onClick = onOpenQr,
                    enabled = !busy && !remote,
                    modifier = Modifier.weight(1f),
                ) {
                    Text(text = "扫码导入")
                }
            }
        }
        if (loading || busy) {
            item {
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                    CircularProgressIndicator()
                    Text(text = if (loading) "正在加载配置…" else "处理中…")
                    }
                }
            }
        }
        items(profileList, key = { it.id }) { profile ->
            val selected = profile.id == selectedId
            val deletable = !remote && !selected && !profile.typed.isDefault
            Card(modifier = Modifier.fillMaxWidth()) {
                BasicComponent(
                    title = profile.name,
                    summary = profileSummary(profile, selected),
                    startAction = {
                        RadioButton(
                            selected = selected,
                            onClick =
                                if (!remote && !selected) {
                                    { runOperation { profiles.select(profile.id) { dashboardViewModel.serviceStatus.value }; null } }
                                } else {
                                    null
                                },
                        )
                    },
                    endActions = {
                        IconButton(onClick = { onOpenDetail(profile.id) }, enabled = !busy) {
                            Icon(imageVector = MiuixIcons.ChevronForward, contentDescription = "详情")
                        }
                        if (deletable) {
                            IconButton(onClick = { pendingDelete = profile }, enabled = !busy) {
                                Icon(imageVector = MiuixIcons.Delete, contentDescription = "删除")
                            }
                        } else {
                            Spacer(modifier = Modifier.width(48.dp))
                        }
                    },
                    onClick =
                        if (!remote && !selected) {
                            { runOperation { profiles.select(profile.id) { dashboardViewModel.serviceStatus.value }; null } }
                        } else {
                            null
                        },
                    enabled = !busy,
                )
            }
        }
    }

    val deleting = pendingDelete
    WindowDialog(
        show = deleting != null,
        title = "删除配置",
        summary = deleting?.let { "确定删除「${it.name}」？此操作不可撤销。" },
        onDismissRequest = { pendingDelete = null },
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            TextButton(text = "取消", onClick = { pendingDelete = null }, modifier = Modifier.weight(1f))
            TextButton(
                text = "删除",
                onClick = {
                    val target = pendingDelete
                    pendingDelete = null
                    if (target != null) {
                        runOperation { profiles.delete(target.id); "已删除配置" }
                    }
                },
                modifier = Modifier.weight(1f),
            )
        }
    }

    if (showUrlImport) {
        UrlImportDialog(
            busy = busy,
            onDismiss = { showUrlImport = false },
            onConfirm = { name, url ->
                showUrlImport = false
                runOperation { importSubscriptionUrl(profiles, subscriptions, name, url) }
            },
        )
    }
}

@Composable
private fun UrlImportDialog(busy: Boolean, onDismiss: () -> Unit, onConfirm: (String, String) -> Unit) {
    var name by remember { mutableStateOf("") }
    var url by remember { mutableStateOf("") }
    WindowDialog(
        show = true,
        title = "从 URL 导入",
        summary = "完整 sing-box 配置保存为远程配置；节点订阅导入当前配置。",
        onDismissRequest = onDismiss,
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            TextField(
                value = name,
                onValueChange = { name = it },
                label = "名称（可空）",
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            TextField(
                value = url,
                onValueChange = { url = it },
                label = "配置 URL",
                singleLine = false,
                maxLines = 3,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                modifier = Modifier.fillMaxWidth(),
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                TextButton(text = "取消", onClick = onDismiss, modifier = Modifier.weight(1f))
                TextButton(
                    text = "导入",
                    onClick = { onConfirm(name.trim(), url.trim()) },
                    enabled = !busy && url.isNotBlank(),
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

internal suspend fun saveDecodedProfile(profiles: BoxProfiles, decoded: Map<String, Any?>, fallbackName: String) {
    val args =
        mapOf<String, Any?>(
            "name" to ((decoded["name"] as? String)?.ifBlank { fallbackName } ?: fallbackName),
            "content" to (decoded["content"] as? String ?: error("文件不包含配置内容")),
            "url" to ((decoded["url"] as? String).orEmpty()),
            "autoUpdate" to (decoded["autoUpdate"] == true),
            "interval" to ((decoded["interval"] as? Number)?.toInt() ?: 60),
            "updatedAt" to ((decoded["updatedAt"] as? Number)?.toLong() ?: 0L),
        )
    profiles.savePrepared(profiles.prepareSave(args))
}

private fun profileSummary(profile: Profile, selected: Boolean): String {
    val type = if (profile.typed.type == TypedProfile.Type.Remote) "远程" else "本地"
    val updated =
        if (profile.typed.lastUpdated.time > 0) {
            SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault()).format(Date(profile.typed.lastUpdated.time))
        } else {
            "未知"
        }
    val parts = mutableListOf(type, "更新于 $updated")
    if (profile.typed.isDefault) parts.add("默认")
    if (selected) parts.add("当前")
    return parts.joinToString(" · ")
}
