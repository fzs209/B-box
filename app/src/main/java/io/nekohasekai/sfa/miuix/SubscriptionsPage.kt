package io.nekohasekai.sfa.miuix

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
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
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.nekohasekai.libbox.Libbox
import io.nekohasekai.sfa.database.ProfileManager
import io.nekohasekai.sfa.database.ProfileNodeSubscription
import io.nekohasekai.sfa.database.Settings
import io.nekohasekai.sfa.flutter.BoxNodeSubscriptions
import io.nekohasekai.sfa.flutter.BoxProfiles
import io.nekohasekai.sfa.utils.RemoteControlManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.Button
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.basic.TextField
import top.yukonga.miuix.kmp.preference.SwitchPreference
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.extended.Delete
import top.yukonga.miuix.kmp.window.WindowDialog
import java.net.URI
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
internal fun SubscriptionsPage(
    profiles: BoxProfiles,
    subscriptions: BoxNodeSubscriptions,
    profileId: Long,
) {
    val scope = rememberCoroutineScope()
    var sources by remember { mutableStateOf<List<ProfileNodeSubscription>>(emptyList()) }
    var loaded by remember { mutableStateOf(false) }
    var selected by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var message by remember { mutableStateOf<String?>(null) }
    var editing by remember { mutableStateOf<ProfileNodeSubscription?>(null) }
    var adding by remember { mutableStateOf(false) }
    var pendingDelete by remember { mutableStateOf<ProfileNodeSubscription?>(null) }
    val remoteServer by RemoteControlManager.remoteServer.collectAsStateWithLifecycle()
    val remote = remoteServer != null

    fun load() {
        scope.launch {
            try {
                val loaded =
                    withContext(Dispatchers.IO) {
                        Settings.dataStore.initialize()
                        val profile = ProfileManager.get(profileId) ?: error("配置不存在")
                        profile.typed.subscriptions to (Settings.selectedProfile == profileId)
                    }
                sources = loaded.first
                selected = loaded.second
            } catch (failure: Exception) {
                error = failure.message ?: failure.toString()
            } finally {
                loaded = true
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

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (remote) {
            item {
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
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
        if (loaded && !selected) {
            item {
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(text = "添加订阅需要先将此配置设为当前配置；已有订阅可在此更新、编辑或删除。")
                    }
                }
            }
        }
        item {
            Button(
                onClick = { adding = true },
                enabled = !busy && !remote && selected,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(text = "添加节点订阅")
            }
        }
        if (!loaded) {
            item {
                Card(modifier = Modifier.fillMaxWidth()) { Text(text = "正在加载订阅…", modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) }
            }
        } else if (sources.isEmpty()) {
            item {
                Card(modifier = Modifier.fillMaxWidth()) { Text(text = "暂无节点订阅", modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) }
            }
        }
        items(sources, key = { it.id }) { source ->
            Card(modifier = Modifier.fillMaxWidth()) {
                BasicComponent(
                    title = source.name,
                    summary = subscriptionSummary(source),
                    endActions = {
                        IconButton(onClick = { pendingDelete = source }, enabled = !busy && !remote) {
                            Icon(imageVector = MiuixIcons.Delete, contentDescription = "删除")
                        }
                    },
                )
                Row(
                    modifier = Modifier.fillMaxWidth().padding(start = 16.dp, top = 4.dp, end = 16.dp, bottom = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    TextButton(
                        text = "更新",
                        onClick = {
                            runOperation {
                                val result = subscriptions.update(profileId, source.id)
                                subscriptionResultMessage(result)
                            }
                        },
                        enabled = !busy && !remote,
                        modifier = Modifier.weight(1f),
                    )
                    TextButton(
                        text = "编辑",
                        onClick = { editing = source },
                        enabled = !busy && !remote,
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }
    }

    if (adding) {
        SubscriptionFormDialog(
            title = "添加节点订阅",
            initial = null,
            busy = busy,
            onDismiss = { adding = false },
            onConfirm = { name, url, autoUpdate, interval ->
                adding = false
                runOperation {
                    val revision = profiles.config(profileId)["revision"] as? String
                        ?: error("配置版本不可用，请重新加载")
                    val result =
                        subscriptions.importSubscription(
                            mapOf<String, Any?>(
                                "profileId" to profileId,
                                "profileRevision" to revision,
                                "name" to name,
                                "url" to url,
                                "autoUpdate" to autoUpdate,
                                "interval" to interval,
                                "nodesOnly" to true,
                            ),
                        )
                    subscriptionResultMessage(result)
                }
            },
        )
    }

    val editingSource = editing
    if (editingSource != null) {
        SubscriptionFormDialog(
            title = "编辑订阅",
            initial = editingSource,
            busy = busy,
            onDismiss = { editing = null },
            onConfirm = { name, url, autoUpdate, interval ->
                editing = null
                runOperation {
                    subscriptions.save(
                        mapOf<String, Any?>(
                            "profileId" to profileId,
                            "id" to editingSource.id,
                            "name" to name,
                            "url" to url,
                            "autoUpdate" to autoUpdate,
                            "interval" to interval,
                        ),
                    )
                    "已保存订阅"
                }
            },
        )
    }

    val deleting = pendingDelete
    WindowDialog(
        show = deleting != null,
        title = "删除订阅",
        summary = deleting?.let { "确定删除「${it.name}」？其节点会保留为本地配置内容。" },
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
                        runOperation { subscriptions.delete(profileId, target.id); "已删除订阅" }
                    }
                },
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@Composable
private fun SubscriptionFormDialog(
    title: String,
    initial: ProfileNodeSubscription?,
    busy: Boolean,
    onDismiss: () -> Unit,
    onConfirm: (String, String, Boolean, Int) -> Unit,
) {
    var name by remember { mutableStateOf(initial?.name.orEmpty()) }
    var url by remember { mutableStateOf(initial?.url.orEmpty()) }
    var autoUpdate by remember { mutableStateOf(initial?.autoUpdate ?: true) }
    var interval by remember { mutableStateOf((initial?.interval ?: 60).toString()) }
    val parsedInterval = interval.toIntOrNull() ?: 0
    WindowDialog(
        show = true,
        title = title,
        summary = "只导入代理节点，保留配置自身的 DNS、路由和分组设置。",
        onDismissRequest = onDismiss,
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            TextField(
                value = name,
                onValueChange = { name = it },
                label = "名称",
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            TextField(
                value = url,
                onValueChange = { url = it },
                label = "订阅 URL",
                singleLine = false,
                maxLines = 3,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                modifier = Modifier.fillMaxWidth(),
            )
            SwitchPreference(
                checked = autoUpdate,
                onCheckedChange = { autoUpdate = it },
                title = "自动更新",
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                TextField(
                    value = interval,
                    onValueChange = { interval = it.filter(Char::isDigit) },
                    label = "间隔（分钟）",
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.weight(1f),
                )
            }
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                TextButton(text = "取消", onClick = onDismiss, modifier = Modifier.weight(1f))
                TextButton(
                    text = "保存",
                    onClick = { onConfirm(name.trim(), url.trim(), autoUpdate, parsedInterval) },
                    enabled = !busy && name.isNotBlank() && url.isNotBlank() && parsedInterval >= 15,
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

private fun subscriptionSummary(source: ProfileNodeSubscription): String {
    val updated =
        if (source.updatedAt > 0) {
            SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault()).format(Date(source.updatedAt))
        } else {
            "未知"
        }
    val host = runCatching { java.net.URI(source.url).host }.getOrNull().orEmpty()
    val parts =
        mutableListOf(
            "${source.tags.size} 个节点",
            "更新于 $updated",
            if (source.autoUpdate) "自动更新 ${source.interval} 分钟" else "手动更新",
        )
    if (host.isNotEmpty()) parts.add(host)
    if (source.skipped > 0) parts.add("跳过 ${source.skipped} 个")
    return parts.joinToString(" · ")
}

internal fun subscriptionResultMessage(result: Map<String, Any>): String {
    if (result["kind"] == "profile") {
        val name = result["name"] as? String
        return if (name.isNullOrBlank()) "已导入为新的远程配置" else "已导入为新的远程配置：$name"
    }
    val added = (result["added"] as? Number)?.toInt() ?: 0
    val skipped = (result["skipped"] as? Number)?.toInt() ?: 0
    val warnings =
        (result["warnings"] as? List<*>)?.mapNotNull { item ->
            val entry = item as? Map<*, *> ?: return@mapNotNull null
            val reason = entry["reason"] as? String ?: return@mapNotNull null
            val count = (entry["count"] as? Number)?.toInt() ?: return@mapNotNull null
            "$reason：$count"
        }.orEmpty()
    return (listOf("已导入节点 $added 个，跳过 $skipped 个") + warnings).joinToString("\n")
}

/**
 * URL import shared by the profiles page and QR import: a complete sing-box
 * configuration becomes a new remote profile, anything else contributes its
 * proxy nodes to the selected profile as a node subscription.
 */
internal suspend fun importSubscriptionUrl(
    profiles: BoxProfiles,
    subscriptions: BoxNodeSubscriptions,
    name: String,
    input: String,
): String {
    var resolvedName = name
    var resolvedUrl = input
    if (input.startsWith("sing-box://")) {
        val info = Libbox.parseRemoteProfileImportLink(input)
        resolvedUrl = info.url
        if (resolvedName.isBlank()) resolvedName = info.name
    }
    BoxProfiles.validateUrl(resolvedUrl)
    if (resolvedName.isBlank()) {
        resolvedName = URI(resolvedUrl).host ?: "订阅"
    }
    val args = mutableMapOf<String, Any?>(
        "name" to resolvedName,
        "url" to resolvedUrl,
        "autoUpdate" to true,
        "interval" to 60,
        "nodesOnly" to false,
    )
    val selectedId = Settings.selectedProfile
    if (selectedId != -1L) {
        args["profileId"] = selectedId
        args["profileRevision"] =
            profiles.config(selectedId)["revision"] as? String
                ?: error("配置版本不可用，请重新加载")
    }
    val result = subscriptions.importSubscription(args)
    return subscriptionResultMessage(result)
}
