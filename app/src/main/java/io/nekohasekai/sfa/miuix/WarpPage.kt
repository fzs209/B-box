package io.nekohasekai.sfa.miuix

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.nekohasekai.sfa.database.Settings
import io.nekohasekai.sfa.flutter.BoxProfiles
import io.nekohasekai.sfa.flutter.BoxWarp
import io.nekohasekai.sfa.flutter.BoxWarpException
import io.nekohasekai.sfa.utils.RemoteControlManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.Button
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.TabRow
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.basic.TextField
import java.util.UUID

@Composable
internal fun WarpPage(profiles: BoxProfiles, warp: BoxWarp) {
    val scope = rememberCoroutineScope()
    var profileId by remember { mutableStateOf(-1L) }
    var loaded by remember { mutableStateOf(false) }
    var name by remember { mutableStateOf("WARP") }
    var protocolIndex by remember { mutableStateOf(0) }
    var transportIndex by remember { mutableStateOf(1) }
    var busy by remember { mutableStateOf(false) }
    var requestId by remember { mutableStateOf<String?>(null) }
    var pendingId by remember { mutableStateOf<String?>(null) }
    var pendingLabel by remember { mutableStateOf<String?>(null) }
    var registeringElsewhere by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var message by remember { mutableStateOf<String?>(null) }
    val remoteServer by RemoteControlManager.remoteServer.collectAsStateWithLifecycle()
    val remote = remoteServer != null

    fun refreshSnapshot() {
        val snapshot = warp.snapshot()
        registeringElsewhere = snapshot["registering"] == true && requestId == null
        val pending = snapshot["pending"] as? Map<*, *>
        pendingId = pending?.get("pendingId") as? String
        pendingLabel =
            pending?.let {
                val pendingName = it["name"] as? String ?: "WARP"
                val transport = it["transport"] as? String ?: ""
                "$pendingName（${transportLabel(transport)}）"
            }
    }

    LaunchedEffect(Unit) {
        withContext(Dispatchers.IO) { Settings.dataStore.initialize() }
        profileId = Settings.selectedProfile
        refreshSnapshot()
        loaded = true
    }

    suspend fun revision(): String {
        return profiles.config(profileId)["revision"] as? String
            ?: error("配置版本不可用，请重新加载")
    }

    fun registerOrRetry() {
        if (busy || remote || profileId == -1L) return
        busy = true
        error = null
        message = null
        val pending = pendingId
        val id = UUID.randomUUID().toString()
        if (pending == null) requestId = id
        scope.launch {
            try {
                val result =
                    withContext(Dispatchers.IO) {
                        if (pending != null) {
                            warp.retry(pending, profileId, revision())
                        } else {
                            val transport =
                                if (protocolIndex == 1) {
                                    "wireguard"
                                } else if (transportIndex == 0) {
                                    "http2"
                                } else {
                                    "http3"
                                }
                            warp.register(id, profileId, revision(), name.trim(), transport)
                        }
                    }
                val tag = result["tag"] as? String
                message = if (tag.isNullOrBlank()) "WARP 节点已写入当前配置" else "WARP 节点已写入当前配置：$tag"
            } catch (failure: BoxWarpException) {
                error = failure.message ?: failure.code
            } catch (failure: Exception) {
                error = failure.message ?: failure.toString()
            } finally {
                busy = false
                requestId = null
                refreshSnapshot()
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
                    Text(text = "远程会话中，断开后才能注册 WARP。")
                    }
                }
            }
        }
        if (!loaded) {
            item {
                Card(modifier = Modifier.fillMaxWidth()) { Text(text = "正在加载…", modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) }
            }
        }
        if (loaded && profileId == -1L) {
            item {
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(text = "先选择一个配置，再注册 WARP。")
                    }
                }
            }
        }
        if (registeringElsewhere) {
            item {
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(text = "WARP 注册正在进行中。")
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
        if (pendingId != null) {
            item {
                Card(modifier = Modifier.fillMaxWidth()) {
                    BasicComponent(
                        title = "已注册待保存",
                        summary = pendingLabel ?: "WARP",
                    )
                    Text(text = "重试会把已注册节点保存到原配置；放弃会丢弃该节点。", modifier = Modifier.padding(start = 16.dp, top = 4.dp, end = 16.dp, bottom = 12.dp))
                }
            }
        } else {
            item {
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextField(
                        value = name,
                        onValueChange = { name = it },
                        label = "节点名称",
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Text(text = "协议", fontWeight = FontWeight.Bold)
                    TabRow(
                        modifier = if (busy) Modifier.alpha(0.5f) else Modifier,
                        tabs = listOf("MASQUE", "WireGuard"),
                        selectedTabIndex = protocolIndex,
                        onTabSelected = { if (!busy) protocolIndex = it },
                    )
                    if (protocolIndex == 0) {
                        Text(text = "MASQUE 传输", fontWeight = FontWeight.Bold)
                        TabRow(
                            modifier = if (busy) Modifier.alpha(0.5f) else Modifier,
                            tabs = listOf("HTTP/2", "HTTP/3"),
                            selectedTabIndex = transportIndex,
                            onTabSelected = { if (!busy) transportIndex = it },
                        )
                    }
                    }
                }
            }
        }
        item {
            Button(
                onClick = { registerOrRetry() },
                enabled = !busy && !remote && profileId != -1L && !registeringElsewhere &&
                    (pendingId != null || name.isNotBlank()),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(text = if (pendingId != null) "重试保存" else "注册并写入当前配置")
            }
        }
        if (busy && requestId != null) {
            item {
                TextButton(
                    text = "取消注册",
                    onClick = { requestId?.let { warp.cancel(it) } },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
        if (pendingId != null && !busy) {
            item {
                TextButton(
                    text = "放弃已注册节点",
                    onClick = {
                        val pending = pendingId
                        if (pending != null) {
                            try {
                                warp.discard(pending)
                                message = "已放弃"
                            } catch (failure: Exception) {
                                error = failure.message ?: failure.toString()
                            }
                            refreshSnapshot()
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }
}

private fun transportLabel(transport: String): String =
    when (transport) {
        "wireguard" -> "WireGuard"
        "http2" -> "MASQUE HTTP/2"
        "http3" -> "MASQUE HTTP/3"
        else -> transport
    }
