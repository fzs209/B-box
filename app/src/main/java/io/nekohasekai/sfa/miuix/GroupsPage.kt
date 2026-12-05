package io.nekohasekai.sfa.miuix

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.nekohasekai.sfa.backend.dashboard.groups.GroupsViewModel
import io.nekohasekai.sfa.backend.model.Group
import io.nekohasekai.sfa.backend.model.GroupItem
import io.nekohasekai.sfa.constant.Status
import io.nekohasekai.sfa.utils.CommandTarget
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.CircularProgressIndicator
import top.yukonga.miuix.kmp.basic.RadioButton
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton

@Composable
internal fun GroupsPage(groupsViewModel: GroupsViewModel) {
    val state by groupsViewModel.uiState.collectAsStateWithLifecycle()
    val serviceStatus by groupsViewModel.serviceStatus.collectAsStateWithLifecycle()
    var error by remember { mutableStateOf<String?>(null) }
    var testing by remember { mutableStateOf<Set<String>>(emptySet()) }
    var selecting by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()

    fun test(tag: String) {
        if (tag in testing) return
        testing = testing + tag
        scope.launch {
            try {
                withContext(Dispatchers.IO) { CommandTarget.standaloneClient().urlTest(tag) }
                error = null
            } catch (failure: Exception) {
                error = failure.message ?: failure.toString()
            } finally {
                testing = testing - tag
            }
        }
    }

    fun select(group: Group, item: GroupItem) {
        if (!group.selectable || item.tag == group.selected || selecting != null) return
        selecting = group.tag
        scope.launch {
            try {
                withContext(Dispatchers.IO) {
                    CommandTarget.standaloneClient().selectOutbound(group.tag, item.tag)
                }
                error = null
            } catch (failure: Exception) {
                error = failure.message ?: failure.toString()
            } finally {
                selecting = null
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
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
                    Text(text = error.orEmpty())
                    }
                }
            }
        }
        if (serviceStatus != Status.Started && state.groups.isEmpty()) {
            item {
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
                    Text(text = "服务未运行")
                    Text(text = "启动服务后显示分组与节点。")
                    }
                }
            }
        } else if (state.isLoading && state.groups.isEmpty()) {
            item {
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                    CircularProgressIndicator()
                    Text(text = "正在加载分组…")
                    }
                }
            }
        }
        if (serviceStatus == Status.Started && !state.isLoading && state.groups.isEmpty()) {
            item {
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
                    Text(text = "暂无分组")
                    Text(text = "当前配置没有可显示的分组与节点。")
                    }
                }
            }
        }
        items(state.groups, key = { it.tag }) { group ->
            Card(modifier = Modifier.fillMaxWidth()) {
                BasicComponent(
                    title = group.tag,
                    summary =
                        if (group.selectable) {
                            "${group.displayType} · 当前：${group.selected}"
                        } else {
                            "${group.displayType} · 自动选择：${group.selected}"
                        },
                    endActions = {
                        Box(modifier = Modifier.width(56.dp), contentAlignment = Alignment.Center) {
                            if (group.tag in testing) {
                                CircularProgressIndicator(modifier = Modifier.size(20.dp), size = 20.dp)
                            } else {
                                TextButton(text = "测速", onClick = { test(group.tag) })
                            }
                        }
                    },
                )
                group.items.forEach { item ->
                    BasicComponent(
                        title = item.tag,
                        summary = item.displayType,
                        startAction = {
                            RadioButton(
                                selected = item.tag == group.selected,
                                onClick = if (group.selectable) ({ select(group, item) }) else null,
                            )
                        },
                        endActions = {
                            Text(text = if (item.urlTestDelay > 0) "${item.urlTestDelay} ms" else "—")
                            Box(modifier = Modifier.width(56.dp), contentAlignment = Alignment.Center) {
                                if (item.tag in testing || group.tag in testing) {
                                    CircularProgressIndicator(modifier = Modifier.size(20.dp), size = 20.dp)
                                } else {
                                    TextButton(text = "测速", onClick = { test(item.tag) })
                                }
                            }
                        },
                        onClick = if (group.selectable) ({ select(group, item) }) else null,
                        enabled = selecting == null && group.selectable,
                    )
                }
            }
        }
    }
}
