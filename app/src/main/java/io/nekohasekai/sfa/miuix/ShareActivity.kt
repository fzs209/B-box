package io.nekohasekai.sfa.miuix

import android.content.Intent
import android.net.Uri
import android.net.VpnService
import android.os.Bundle
import android.provider.OpenableColumns
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.IntentCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import io.nekohasekai.libbox.Libbox
import io.nekohasekai.sfa.backend.dashboard.DashboardViewModel
import io.nekohasekai.sfa.bg.BoxService
import io.nekohasekai.sfa.bg.ServiceConnection
import io.nekohasekai.sfa.constant.Alert
import io.nekohasekai.sfa.constant.ServiceMode
import io.nekohasekai.sfa.constant.Status
import io.nekohasekai.sfa.database.ProfileContent
import io.nekohasekai.sfa.database.Settings
import io.nekohasekai.sfa.flutter.BoxNodeSubscriptions
import io.nekohasekai.sfa.flutter.BoxProfiles
import io.nekohasekai.sfa.utils.RemoteControlManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import top.yukonga.miuix.kmp.basic.Button
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.theme.ColorSchemeMode
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.theme.ThemeController

/** Compose share target: imports shared text and files as profiles. */
class ShareActivity :
    ComponentActivity(),
    ServiceConnection.Callback {
    private val dashboardViewModel: DashboardViewModel by viewModels()
    private val connection = ServiceConnection(this, this)

    private val profiles =
        BoxProfiles(beforeApply = { ProfileContent.requireStableService(dashboardViewModel.serviceStatus.value) }) { recover ->
            withContext(Dispatchers.Main) { applyProfile(recover = recover) }
        }

    private val subscriptions =
        BoxNodeSubscriptions(beforeApply = { ProfileContent.requireStableService(dashboardViewModel.serviceStatus.value) }) { recover ->
            withContext(Dispatchers.Main) { applyProfile(recover = recover) }
        }

    private val prepareLauncher =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
            if (result.resultCode == RESULT_OK) BoxService.start()
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val shared = SharedInput.from(intent)
        val themeName = readUiPreferences(this)["theme"] as? String ?: "system"
        val controller =
            ThemeController(
                when (themeName) {
                    "light" -> ColorSchemeMode.Light
                    "dark" -> ColorSchemeMode.Dark
                    else -> ColorSchemeMode.System
                },
            )
        setContent {
            MiuixTheme(controller = controller) {
                ShareImportScreen(
                    shared = shared,
                    onImport = { importShared(shared) },
                    onOpenApp = {
                        startActivity(Intent(this, MiuixMainActivity::class.java))
                        finish()
                    },
                    onClose = { finish() },
                )
            }
        }
    }

    override fun onStart() {
        super.onStart()
        connection.connect()
    }

    override fun onStop() {
        connection.disconnect()
        super.onStop()
    }

    override fun onServiceStatusChanged(status: Status) {
        dashboardViewModel.updateServiceStatus(status)
    }

    override fun onServiceAlert(type: Alert, message: String?) = Unit

    private suspend fun importShared(shared: SharedInput): String = withContext(Dispatchers.IO) {
        check(RemoteControlManager.remoteServer.value == null) { "远程会话中，无法导入本地配置" }
        Settings.dataStore.initialize()
        val results = mutableListOf<String>()
        for (uri in shared.uris) {
            val bytes =
                contentResolver.openInputStream(uri)?.use { it.readBytes() }
                    ?: error("无法读取分享的文件")
            val name = documentName(uri)
            saveDecodedProfile(profiles, profiles.decode(bytes, name), name)
            results.add("已导入配置：$name")
        }
        val text = shared.text?.trim().orEmpty()
        if (text.isNotEmpty()) {
            results.add(
                if (text.startsWith("http://") || text.startsWith("https://") || text.startsWith("sing-box://")) {
                    importSubscriptionUrl(profiles, subscriptions, "", text)
                } else {
                    saveDecodedProfile(profiles, profiles.decode(text.toByteArray(Charsets.UTF_8), "shared.txt"), "导入的配置")
                    "已导入配置"
                },
            )
        }
        check(results.isNotEmpty()) { "没有可导入的分享内容" }
        results.joinToString("\n")
    }

    private fun documentName(uri: Uri): String {
        val name =
            if (uri.scheme == "content") {
                contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use {
                    if (it.moveToFirst()) it.getString(0) else null
                }
            } else {
                uri.lastPathSegment
            }
        return name ?: "Imported profile"
    }

    /** Mirrors MiuixMainActivity.applyProfile for imports that select the new profile. */
    private suspend fun applyProfile(restart: Boolean = false, recover: Boolean = false) {
        if (!recover && dashboardViewModel.serviceStatus.value in setOf(Status.Starting, Status.Stopping)) {
            withTimeout(15_000) { dashboardViewModel.serviceStatus.first { it == Status.Started || it == Status.Stopped } }
        }
        if (dashboardViewModel.serviceStatus.value != Status.Started && !recover) return
        if (Settings.selectedProfile == -1L) {
            BoxService.stop()
            withTimeout(15_000) { dashboardViewModel.serviceStatus.first { it == Status.Stopped } }
            return
        }
        if (!restart && !recover && dashboardViewModel.serviceStatus.value == Status.Started &&
            Settings.detectServiceMode() == Settings.serviceMode
        ) {
            withContext(Dispatchers.IO) { Libbox.newStandaloneCommandClient().serviceReload() }
            check(BoxService.currentStatus == Status.Started) { "服务在应用配置时停止" }
        } else {
            BoxService.stop()
            withTimeout(15_000) { dashboardViewModel.serviceStatus.first { it == Status.Stopped } }
            requestStart()
            withTimeout(30_000) { dashboardViewModel.serviceStatus.first { it == Status.Started } }
        }
    }

    private fun requestStart() {
        if (dashboardViewModel.serviceStatus.value != Status.Stopped) return
        lifecycleScope.launch {
            Settings.dataStore.initialize()
            if (Settings.selectedProfile == -1L) return@launch
            withContext(Dispatchers.IO) { Settings.rebuildServiceMode() }
            if (Settings.serviceMode == ServiceMode.VPN) {
                val permission = runCatching { VpnService.prepare(this@ShareActivity) }.getOrNull()
                if (permission != null) {
                    prepareLauncher.launch(permission)
                    return@launch
                }
            }
            BoxService.start()
            Settings.startedByUser = true
        }
    }

    private data class SharedInput(val text: String?, val uris: List<Uri>) {
        val summary: String
            get() =
                when {
                    uris.isNotEmpty() -> "分享了 ${uris.size} 个文件"
                    !text.isNullOrBlank() -> text.trim().take(200)
                    else -> "没有可导入的分享内容"
                }

        companion object {
            fun from(intent: Intent?): SharedInput {
                if (intent == null) return SharedInput(null, emptyList())
                val uris =
                    if (intent.action == Intent.ACTION_SEND_MULTIPLE) {
                        IntentCompat.getParcelableArrayListExtra(intent, Intent.EXTRA_STREAM, Uri::class.java).orEmpty()
                    } else {
                        listOfNotNull(IntentCompat.getParcelableExtra(intent, Intent.EXTRA_STREAM, Uri::class.java))
                    }
                return SharedInput(intent.getCharSequenceExtra(Intent.EXTRA_TEXT)?.toString(), uris)
            }
        }
    }

    @Composable
    private fun ShareImportScreen(
        shared: SharedInput,
        onImport: suspend () -> String,
        onOpenApp: () -> Unit,
        onClose: () -> Unit,
    ) {
        val remoteServer by RemoteControlManager.remoteServer.collectAsStateWithLifecycle()
        var busy by remember { mutableStateOf(false) }
        var message by remember { mutableStateOf<String?>(null) }
        var imported by remember { mutableStateOf(false) }
        Column(
            modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(text = "分享导入", fontSize = 20.sp, fontWeight = FontWeight.Bold)
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
                Text(text = shared.summary)
                }
            }
            if (remoteServer != null) {
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
                    Text(text = "远程会话中，断开后才能导入本地配置。")
                    }
                }
            }
            if (message != null) {
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
                    Text(text = message.orEmpty())
                    }
                }
            }
            if (!imported) {
                Button(
                    onClick = {
                        busy = true
                        lifecycleScope.launch {
                            try {
                                message = onImport()
                                imported = true
                            } catch (failure: Exception) {
                                message = failure.message ?: failure.toString()
                            } finally {
                                busy = false
                            }
                        }
                    },
                    enabled = !busy && remoteServer == null,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(text = if (busy) "导入中…" else "导入为配置")
                }
            } else {
                Button(onClick = onOpenApp, modifier = Modifier.fillMaxWidth()) {
                    Text(text = "打开 B-box")
                }
            }
            TextButton(text = "关闭", onClick = onClose, modifier = Modifier.fillMaxWidth())
        }
    }
}
