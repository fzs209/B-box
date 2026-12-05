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
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.nekohasekai.libbox.Libbox
import io.nekohasekai.sfa.backend.connections.ConnectionsViewModel
import io.nekohasekai.sfa.backend.model.Connection
import io.nekohasekai.sfa.constant.Status
import io.nekohasekai.sfa.utils.CommandTarget
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.extended.Close
import androidx.compose.ui.Alignment
import top.yukonga.miuix.kmp.theme.MiuixTheme

@Composable
internal fun ConnectionsPage(connectionsViewModel: ConnectionsViewModel) {
    val state by connectionsViewModel.uiState.collectAsStateWithLifecycle()
    val serviceStatus by connectionsViewModel.serviceStatus.collectAsStateWithLifecycle()
    var error by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()

    DisposableEffect(Unit) {
        connectionsViewModel.setVisible(true)
        onDispose { connectionsViewModel.setVisible(false) }
    }

    fun close(id: String?) {
        scope.launch {
            try {
                withContext(Dispatchers.IO) {
                    val client = CommandTarget.standaloneClient()
                    if (id == null) client.closeConnections() else client.closeConnection(id)
                }
                error = null
            } catch (failure: Exception) {
                error = failure.message ?: failure.toString()
            }
        }
    }

    val connections =
        state.allConnections.values.sortedWith(
            compareBy<Connection>({ it.closedAt != null }, { -it.createdAt }),
        )
    val activeCount = connections.count { it.closedAt == null }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (error != null) {
            item {
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(text = error.orEmpty())
                    }
                }
            }
        }
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(text = "活动连接：$activeCount")
                TextButton(text = "全部关闭", onClick = { close(null) }, enabled = activeCount > 0)
            }
        }
        if (connections.isEmpty()) {
            item {
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(text = if (serviceStatus == Status.Started) "暂无连接" else "服务未运行")
                    Text(text = "服务运行期间的新连接会显示在这里。", color = MiuixTheme.colorScheme.onSurfaceVariantSummary)
                    }
                }
            }
        }
        items(connections, key = { it.id }) { connection ->
            Card(modifier = Modifier.fillMaxWidth()) {
                BasicComponent(
                    title = connection.displayDestination.ifBlank { connection.domain.ifBlank { connection.destination } },
                    summary = connectionSummary(connection),
                    endActions = {
                        Column {
                            Text(text = "↑ ${Libbox.formatBytes(connection.uploadTotal)}")
                            Text(text = "↓ ${Libbox.formatBytes(connection.downloadTotal)}")
                        }
                        if (connection.closedAt == null) {
                            IconButton(onClick = { close(connection.id) }) {
                                Icon(imageVector = MiuixIcons.Close, contentDescription = "关闭连接")
                            }
                        }
                    },
                )
            }
        }
    }
}

private fun connectionSummary(connection: Connection): String {
    val parts = mutableListOf<String>()
    if (connection.network.isNotEmpty()) parts.add(connection.network)
    if (connection.protocolName.isNotEmpty()) parts.add(connection.protocolName)
    if (connection.chain.isNotEmpty()) {
        parts.add(connection.chain.joinToString(" → "))
    } else if (connection.outbound.isNotEmpty()) {
        parts.add(connection.outbound)
    }
    if (connection.rule.isNotEmpty()) parts.add(connection.rule)
    if (connection.closedAt != null) parts.add("已关闭")
    return parts.joinToString(" · ")
}
