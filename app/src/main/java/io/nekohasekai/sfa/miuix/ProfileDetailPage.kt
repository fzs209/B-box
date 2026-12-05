package io.nekohasekai.sfa.miuix

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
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
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.nekohasekai.sfa.database.Profile
import io.nekohasekai.sfa.database.ProfileManager
import io.nekohasekai.sfa.database.Settings
import io.nekohasekai.sfa.database.TypedProfile
import io.nekohasekai.sfa.flutter.BoxProfiles
import io.nekohasekai.sfa.utils.RemoteControlManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.Button
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.basic.TextField
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.extended.ChevronForward
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
internal fun ProfileDetailPage(
    profiles: BoxProfiles,
    profileId: Long,
    onOpenEditor: () -> Unit,
    onOpenSubscriptions: () -> Unit,
    onOpenWarp: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    var profile by remember { mutableStateOf<Profile?>(null) }
    var selected by remember { mutableStateOf(false) }
    var name by remember { mutableStateOf("") }
    var url by remember { mutableStateOf("") }
    var autoUpdate by remember { mutableStateOf(false) }
    var interval by remember { mutableStateOf("60") }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var message by remember { mutableStateOf<String?>(null) }
    val remoteServer by RemoteControlManager.remoteServer.collectAsStateWithLifecycle()
    val remote = remoteServer != null

    fun load() {
        scope.launch {
            try {
                val loaded =
                    withContext(Dispatchers.IO) {
                        Settings.dataStore.initialize()
                        ProfileManager.get(profileId) to Settings.selectedProfile
                    }
                val found = loaded.first
                profile = found
                selected = loaded.second == profileId
                if (found != null) {
                    name = found.name
                    url = found.typed.remoteURL
                    autoUpdate = found.typed.autoUpdate
                    interval = found.typed.autoUpdateInterval.toString()
                }
            } catch (failure: Exception) {
                error = failure.message ?: failure.toString()
            }
        }
    }

    LaunchedEffect(profileId) { load() }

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
                load()
            }
        }
    }

    val current = profile
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (remote) {
            item {
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
                    Text(text = "远程会话中，断开后才能编辑本地配置。")
                    }
                }
            }
        }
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
        if (current == null) {
            item {
                Card(modifier = Modifier.fillMaxWidth()) { Text(text = "配置不存在或正在加载", modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) }
            }
        } else {
            item {
                Card(modifier = Modifier.fillMaxWidth()) {
                    BasicComponent(title = "名称", summary = current.name)
                    BasicComponent(
                        title = "类型",
                        summary = if (current.typed.type == TypedProfile.Type.Remote) "远程" else "本地",
                    )
                    BasicComponent(
                        title = "最后更新",
                        summary =
                            if (current.typed.lastUpdated.time > 0) {
                                SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault())
                                    .format(Date(current.typed.lastUpdated.time))
                            } else {
                                "未知"
                            },
                    )
                    if (current.typed.isDefault) {
                        BasicComponent(title = "默认配置", summary = "默认配置保持本地类型")
                    }
                    if (selected) {
                        BasicComponent(title = "当前配置", summary = "正在使用此配置")
                    }
                }
            }
            item {
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                    TextField(
                        value = name,
                        onValueChange = { name = it },
                        label = "名称",
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    if (!current.typed.isDefault) {
                        TextField(
                            value = url,
                            onValueChange = { url = it },
                            label = "远程 URL（留空为本地配置）",
                            singleLine = false,
                            maxLines = 3,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                            modifier = Modifier.fillMaxWidth(),
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            TextButton(
                                text = if (autoUpdate) "自动更新：开" else "自动更新：关",
                                onClick = { autoUpdate = !autoUpdate },
                                enabled = !busy && !remote,
                                modifier = Modifier.weight(1f),
                            )
                            TextField(
                                value = interval,
                                onValueChange = { interval = it.filter(Char::isDigit) },
                                label = "更新间隔（分钟）",
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }
                    Button(
                        onClick = {
                            runOperation {
                                val parsedInterval = interval.toIntOrNull() ?: 60
                                profiles.savePrepared(
                                    profiles.prepareSave(
                                        mapOf<String, Any?>(
                                            "id" to profileId,
                                            "name" to name.trim(),
                                            "url" to url.trim(),
                                            "autoUpdate" to (url.isNotBlank() && autoUpdate),
                                            "interval" to parsedInterval,
                                        ),
                                    ),
                                )
                                "已保存"
                            }
                        },
                        enabled = !busy && !remote && name.isNotBlank(),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(text = "保存详情")
                    }
                    }
                }
            }
            if (current.typed.type == TypedProfile.Type.Remote) {
                item {
                    Button(
                        onClick = { runOperation { profiles.update(profileId); "已更新" } },
                        enabled = !busy && !remote,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(text = "立即更新远程配置")
                    }
                }
            }
            item {
                Card(modifier = Modifier.fillMaxWidth()) {
                    BasicComponent(
                        title = "编辑配置",
                        summary = "查看和修改 sing-box JSON",
                        endActions = {
                            Icon(imageVector = MiuixIcons.ChevronForward, contentDescription = null)
                        },
                        onClick = onOpenEditor,
                    )
                    BasicComponent(
                        title = "节点订阅",
                        summary = "${current.typed.subscriptions.size} 个订阅源",
                        endActions = {
                            Icon(imageVector = MiuixIcons.ChevronForward, contentDescription = null)
                        },
                        onClick = onOpenSubscriptions,
                    )
                    BasicComponent(
                        title = "WARP 注册",
                        summary = if (selected) "注册 MASQUE 或 WireGuard 节点到此配置" else "先将此配置设为当前配置",
                        endActions = {
                            Icon(imageVector = MiuixIcons.ChevronForward, contentDescription = null)
                        },
                        onClick = if (selected && !remote) onOpenWarp else null,
                        enabled = selected && !remote,
                    )
                }
            }
        }
    }
}
