package io.nekohasekai.sfa.miuix

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.google.android.gms.tasks.Tasks
import com.google.mlkit.vision.barcode.BarcodeScannerOptions
import com.google.mlkit.vision.barcode.BarcodeScanning
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.mlkit.vision.common.InputImage
import io.nekohasekai.sfa.flutter.BoxNodeSubscriptions
import io.nekohasekai.sfa.flutter.BoxProfiles
import io.nekohasekai.sfa.flutter.BoxQrScanner
import io.nekohasekai.sfa.utils.RemoteControlManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import top.yukonga.miuix.kmp.basic.Button
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextField
import java.io.IOException
import java.util.UUID

@Composable
internal fun QrImportPage(
    profiles: BoxProfiles,
    subscriptions: BoxNodeSubscriptions,
    qrScanner: BoxQrScanner,
    onImported: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val session = remember { UUID.randomUUID().toString() }
    var busy by remember { mutableStateOf(false) }
    var decoded by remember { mutableIntStateOf(0) }
    var total by remember { mutableIntStateOf(0) }
    var pasted by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    var message by remember { mutableStateOf<String?>(null) }
    val remoteServer by RemoteControlManager.remoteServer.collectAsStateWithLifecycle()
    val remote = remoteServer != null

    DisposableEffect(session) {
        onDispose { qrScanner.close(session) }
    }

    suspend fun importScanned(text: String): Boolean {
        val result = withContext(Dispatchers.Default) { qrScanner.scan(session, text) }
        val profile = result["profile"] as? Map<*, *>
        if (profile != null) {
            @Suppress("UNCHECKED_CAST")
            val decodedProfile = profile as Map<String, Any?>
            withContext(Dispatchers.IO) { saveDecodedProfile(profiles, decodedProfile, "导入的配置") }
            message = "已导入配置"
            return true
        }
        val scannedText = result["text"] as? String
        if (scannedText != null) {
            message =
                withContext(Dispatchers.IO) {
                    when {
                        scannedText.startsWith("http://") || scannedText.startsWith("https://") ||
                            scannedText.startsWith("sing-box://") ->
                            importSubscriptionUrl(profiles, subscriptions, "", scannedText)
                        else -> {
                            BoxProfiles.validate(scannedText)
                            saveDecodedProfile(
                                profiles,
                                mapOf("name" to "导入的配置", "content" to scannedText),
                                "导入的配置",
                            )
                            "已导入配置"
                        }
                    }
                }
            return true
        }
        decoded = (result["decoded"] as? Number)?.toInt() ?: 0
        total = (result["total"] as? Number)?.toInt() ?: 0
        return false
    }

    fun runScan(texts: List<String>) {
        if (busy || remote) return
        busy = true
        error = null
        scope.launch {
            try {
                var imported = false
                for (text in texts) {
                    if (importScanned(text)) {
                        imported = true
                        break
                    }
                }
                if (imported) {
                    onImported()
                } else if (total > 0) {
                    message = "已扫描 $decoded/$total，请继续扫描其余二维码"
                }
            } catch (failure: Exception) {
                error = failure.message ?: failure.toString()
            } finally {
                busy = false
            }
        }
    }

    val imageLauncher =
        rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            if (uri != null) {
                if (busy || remote) return@rememberLauncherForActivityResult
                busy = true
                error = null
                scope.launch {
                    try {
                        val texts =
                            withContext(Dispatchers.IO) {
                                val image =
                                    try {
                                        InputImage.fromFilePath(context, uri)
                                    } catch (failure: IOException) {
                                        throw IOException("无法读取所选图片", failure)
                                    }
                                val options =
                                    BarcodeScannerOptions.Builder()
                                        .setBarcodeFormats(Barcode.FORMAT_QR_CODE)
                                        .build()
                                BarcodeScanning.getClient(options).use { scanner ->
                                    Tasks.await(scanner.process(image)).mapNotNull { barcode ->
                                        barcode.rawValue?.takeIf { it.isNotBlank() }
                                    }
                                }
                            }
                        if (texts.isEmpty()) {
                            error = "图片中未找到二维码"
                            busy = false
                        } else {
                            busy = false
                            runScan(texts)
                        }
                    } catch (failure: Exception) {
                        error = failure.message ?: failure.toString()
                        busy = false
                    }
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
                    Text(text = "远程会话中，断开后才能导入本地配置。")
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
        item {
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(text = "从图片识别二维码导入配置或订阅。多张二维码组成的配置可逐张添加图片继续扫描。")
                if (total > 0) {
                    Text(text = "进度：$decoded/$total")
                }
                }
            }
        }
        if (busy) {
            item {
                Card(modifier = Modifier.fillMaxWidth()) { Text(text = "正在处理…", modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) }
            }
        }
        item {
            Button(
                onClick = { imageLauncher.launch(arrayOf("image/*")) },
                enabled = !busy && !remote,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(text = "选择图片扫码")
            }
        }
        item {
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                TextField(
                    value = pasted,
                    onValueChange = { pasted = it },
                    label = "粘贴二维码文本或链接",
                    singleLine = false,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 120.dp, max = 240.dp),
                )
                Button(
                    onClick = { runScan(listOf(pasted.trim())) },
                    enabled = !busy && !remote && pasted.isNotBlank(),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(text = "导入粘贴内容")
                }
                }
            }
        }
    }
}
