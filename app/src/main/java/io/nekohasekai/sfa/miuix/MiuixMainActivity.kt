package io.nekohasekai.sfa.miuix

import android.Manifest
import android.net.VpnService
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.lifecycle.lifecycleScope
import io.nekohasekai.libbox.Libbox
import io.nekohasekai.sfa.R
import io.nekohasekai.sfa.backend.connections.ConnectionsViewModel
import io.nekohasekai.sfa.backend.dashboard.DashboardViewModel
import io.nekohasekai.sfa.backend.dashboard.groups.GroupsViewModel
import io.nekohasekai.sfa.backend.log.LogViewModel
import io.nekohasekai.sfa.bg.BoxService
import io.nekohasekai.sfa.bg.ServiceConnection
import io.nekohasekai.sfa.bg.ServiceNotification
import io.nekohasekai.sfa.constant.Alert
import io.nekohasekai.sfa.constant.ServiceMode
import io.nekohasekai.sfa.constant.Status
import io.nekohasekai.sfa.database.ProfileContent
import io.nekohasekai.sfa.database.Settings
import io.nekohasekai.sfa.flutter.BoxNodeSubscriptions
import io.nekohasekai.sfa.flutter.BoxProfiles
import io.nekohasekai.sfa.flutter.BoxQrScanner
import io.nekohasekai.sfa.flutter.BoxWarp
import io.nekohasekai.sfa.flutter.BoxWarpProfiles
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout

/**
 * Miuix UI entry. Runs in the default process and talks to the same backend
 * as the Flutter UI, which stays untouched.
 */
class MiuixMainActivity :
    ComponentActivity(),
    ServiceConnection.Callback {
    private val dashboardViewModel: DashboardViewModel by viewModels()
    private val groupsViewModel: GroupsViewModel by viewModels()
    private val connectionsViewModel: ConnectionsViewModel by viewModels()
    private val logViewModel: LogViewModel by viewModels()
    private val connection = ServiceConnection(this, this)
    private val startError = MutableStateFlow<String?>(null)

    private val profiles =
        BoxProfiles(beforeApply = { ProfileContent.requireStableService(dashboardViewModel.serviceStatus.value) }) { recover ->
            withContext(Dispatchers.Main) { applyProfile(recover) }
        }

    private val subscriptions =
        BoxNodeSubscriptions(beforeApply = { ProfileContent.requireStableService(dashboardViewModel.serviceStatus.value) }) { recover ->
            withContext(Dispatchers.Main) { applyProfile(recover) }
        }

    private val warpProfiles =
        BoxWarpProfiles(beforeApply = { ProfileContent.requireStableService(dashboardViewModel.serviceStatus.value) }) { recover ->
            withContext(Dispatchers.Main) { applyProfile(recover) }
        }

    private val warp =
        BoxWarp(
            prepare = { id, revision, session -> warpProfiles.prepare(id, revision, session) },
            commit = { target, node -> warpProfiles.commit(target, node) },
        )

    private val qrScanner = BoxQrScanner(profiles::decode)

    private var notificationPermissionRequested = false
    private var startAfterNotificationPermission = false

    private val prepareLauncher =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
            if (result.resultCode == RESULT_OK) {
                startServiceNow()
            } else {
                startError.value = getString(R.string.error_missing_vpn_permission)
            }
        }

    private val notificationLauncher =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            if (!granted && Settings.dynamicNotification) {
                startError.value = getString(R.string.notification_permission_required_description)
            } else if (startAfterNotificationPermission) {
                startAfterNotificationPermission = false
                continueStart()
            }
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MiuixApp(
                dashboardViewModel = dashboardViewModel,
                groupsViewModel = groupsViewModel,
                connectionsViewModel = connectionsViewModel,
                logViewModel = logViewModel,
                profiles = profiles,
                subscriptions = subscriptions,
                warp = warp,
                qrScanner = qrScanner,
                startError = startError,
                onStart = ::requestStart,
                onStop = { BoxService.stop() },
            )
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

    override fun onDestroy() {
        warp.close()
        qrScanner.close()
        super.onDestroy()
    }

    override fun onServiceStatusChanged(status: Status) {
        dashboardViewModel.updateServiceStatus(status)
        groupsViewModel.updateServiceStatus(status)
        connectionsViewModel.updateServiceStatus(status)
        logViewModel.updateServiceStatus(status)
    }

    override fun onServiceAlert(type: Alert, message: String?) {
        startError.value = message ?: type.name
    }

    /** Mirrors BoxHost.applyProfile: reload in place, or restart when the service mode changed. */
    private suspend fun applyProfile(recover: Boolean) {
        if (!recover && dashboardViewModel.serviceStatus.value in setOf(Status.Starting, Status.Stopping)) {
            withTimeout(15_000) { dashboardViewModel.serviceStatus.first { it == Status.Started || it == Status.Stopped } }
        }
        if (dashboardViewModel.serviceStatus.value != Status.Started && !recover) return
        if (Settings.selectedProfile == -1L) {
            BoxService.stop()
            withTimeout(15_000) { dashboardViewModel.serviceStatus.first { it == Status.Stopped } }
            return
        }
        if (!recover && dashboardViewModel.serviceStatus.value == Status.Started &&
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
        startError.value = null
        lifecycleScope.launch {
            Settings.dataStore.initialize()
            if (Settings.selectedProfile == -1L) {
                startError.value = getString(R.string.error_empty_configuration)
                return@launch
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !ServiceNotification.checkPermission()) {
                if (!notificationPermissionRequested) {
                    notificationPermissionRequested = true
                    startAfterNotificationPermission = true
                    notificationLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                    return@launch
                }
                if (Settings.dynamicNotification) {
                    startError.value = getString(R.string.notification_permission_required_description)
                    return@launch
                }
            }
            continueStart()
        }
    }

    private fun continueStart() {
        lifecycleScope.launch {
            withContext(Dispatchers.IO) { Settings.rebuildServiceMode() }
            if (Settings.serviceMode == ServiceMode.VPN) {
                val permission =
                    try {
                        VpnService.prepare(this@MiuixMainActivity)
                    } catch (error: Exception) {
                        startError.value = error.message ?: getString(R.string.error_missing_vpn_permission)
                        return@launch
                    }
                if (permission != null) {
                    prepareLauncher.launch(permission)
                    return@launch
                }
            }
            startServiceNow()
        }
    }

    private fun startServiceNow() {
        BoxService.start()
        Settings.startedByUser = true
    }
}
