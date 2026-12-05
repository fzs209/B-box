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
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.nekohasekai.sfa.backend.log.LogLevel
import io.nekohasekai.sfa.backend.log.LogViewModel
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.TabRow
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.theme.MiuixTheme
import androidx.compose.ui.Alignment

private val logFilterLabels = listOf("全部", "错误", "警告", "信息", "调试", "跟踪")
private val logFilterLevels =
    listOf<LogLevel?>(null, LogLevel.ERROR, LogLevel.WARNING, LogLevel.INFO, LogLevel.DEBUG, LogLevel.TRACE)

@Composable
internal fun LogsPage(logViewModel: LogViewModel) {
    val state by logViewModel.uiState.collectAsStateWithLifecycle()
    var filterIndex by remember { mutableIntStateOf(0) }
    val filter = logFilterLevels[filterIndex]
    val filtered =
        state.logs.filter { entry ->
            filter == null || entry.entry.level == LogLevel.Default || entry.entry.level.priority <= filter.priority
        }
    val listState = rememberLazyListState()

    LaunchedEffect(filtered.lastOrNull()?.id) {
        if (filtered.isNotEmpty()) {
            val lastVisible = listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: -1
            if (lastVisible >= filtered.size - 3) {
                listState.scrollToItem(filtered.lastIndex)
            }
        }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(text = state.defaultLogLevel?.let { "默认等级：${it.label}" } ?: "日志")
            TextButton(text = "清空", onClick = { logViewModel.requestClearLogs() })
        }
        TabRow(
            modifier = Modifier.padding(horizontal = 16.dp),
            tabs = logFilterLabels,
            selectedTabIndex = filterIndex,
            onTabSelected = { filterIndex = it },
        )
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            if (filtered.isEmpty()) {
                item {
                    Card(modifier = Modifier.fillMaxWidth()) {
                        Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(text = "暂无日志")
                        Text(text = "服务运行期间的日志会显示在这里。", color = MiuixTheme.colorScheme.onSurfaceVariantSummary)
                        }
                    }
                }
            }
            items(filtered, key = { it.id }) { entry ->
                Text(
                    text = "[${entry.entry.level.label}] ${entry.entry.message}",
                    color =
                        when (entry.entry.level) {
                            LogLevel.PANIC, LogLevel.FATAL, LogLevel.ERROR -> MiuixTheme.colorScheme.error
                            LogLevel.DEBUG, LogLevel.TRACE -> MiuixTheme.colorScheme.onSurfaceVariantSummary
                            else -> MiuixTheme.colorScheme.onSurface
                        },
                    fontFamily = FontFamily.Monospace,
                    fontSize = 12.sp,
                )
            }
        }
    }
}
