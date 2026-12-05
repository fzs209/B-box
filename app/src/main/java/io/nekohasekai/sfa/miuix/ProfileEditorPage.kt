package io.nekohasekai.sfa.miuix

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.nekohasekai.libbox.Libbox
import io.nekohasekai.sfa.flutter.BoxProfiles
import io.nekohasekai.sfa.utils.RemoteControlManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import top.yukonga.miuix.kmp.basic.Button
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton

@Composable
internal fun ProfileEditorPage(profiles: BoxProfiles, profileId: Long) {
    val scope = rememberCoroutineScope()
    var text by remember { mutableStateOf("") }
    var original by remember { mutableStateOf<String?>(null) }
    var revision by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var message by remember { mutableStateOf<String?>(null) }
    val remoteServer by RemoteControlManager.remoteServer.collectAsStateWithLifecycle()
    val remote = remoteServer != null
    val dirty = original != null && text != original

    fun load() {
        if (busy) return
        busy = true
        error = null
        scope.launch {
            try {
                val config = withContext(Dispatchers.IO) { profiles.config(profileId) }
                val content = config["content"] as? String ?: error("配置内容为空")
                text = content
                original = content
                revision = config["revision"] as? String
            } catch (failure: Exception) {
                error = failure.message ?: failure.toString()
            } finally {
                busy = false
            }
        }
    }

    LaunchedEffect(profileId) { load() }

    fun check() {
        if (busy) return
        busy = true
        error = null
        message = null
        scope.launch {
            try {
                withContext(Dispatchers.IO) { Libbox.checkConfig(text) }
                message = "配置有效"
            } catch (failure: Exception) {
                error = failure.message ?: failure.toString()
            } finally {
                busy = false
            }
        }
    }

    fun format() {
        if (busy) return
        busy = true
        error = null
        scope.launch {
            try {
                text = withContext(Dispatchers.IO) { Libbox.formatConfig(text).value }
            } catch (failure: Exception) {
                error = failure.message ?: failure.toString()
            } finally {
                busy = false
            }
        }
    }

    fun save() {
        val currentRevision = revision ?: return
        if (busy || remote) return
        busy = true
        error = null
        message = null
        scope.launch {
            try {
                val saved =
                    withContext(Dispatchers.IO) {
                        // Validate first; only a valid configuration is written and applied.
                        Libbox.checkConfig(text)
                        profiles.writeContent(profileId, text, currentRevision)
                    }
                val content = saved["content"] as? String ?: text
                text = content
                original = content
                revision = saved["revision"] as? String
                message = "已保存"
            } catch (failure: Exception) {
                error = failure.message ?: failure.toString()
            } finally {
                busy = false
            }
        }
    }

    Column(
        modifier = Modifier.fillMaxSize().padding(PaddingValues(16.dp)),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (remote) {
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(text = "远程会话中，断开后才能编辑本地配置。")
                }
            }
        }
        if (error != null) {
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(text = error.orEmpty())
                }
            }
        }
        if (message != null) {
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(text = message.orEmpty())
                }
            }
        }
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            TextButton(text = "重新加载", onClick = { load() }, enabled = !busy, modifier = Modifier.weight(1f))
            TextButton(text = "校验", onClick = { check() }, enabled = !busy && original != null, modifier = Modifier.weight(1f))
            TextButton(text = "格式化", onClick = { format() }, enabled = !busy && original != null, modifier = Modifier.weight(1f))
        }
        Card(modifier = Modifier.fillMaxWidth().weight(1f)) {
            BasicTextField(
                value = text,
                onValueChange = { text = it },
                enabled = !busy && !remote && original != null,
                textStyle = TextStyle(fontFamily = FontFamily.Monospace, fontSize = 12.sp),
                modifier =
                    Modifier
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState())
                        .padding(12.dp),
            )
        }
        Button(
            onClick = { save() },
            enabled = !busy && !remote && original != null && revision != null,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text(text = if (dirty) "保存（有未保存修改）" else "保存")
        }
    }
}
