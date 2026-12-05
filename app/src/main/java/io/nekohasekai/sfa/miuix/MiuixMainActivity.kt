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
import io.nekohasekai.sfa.R
import io.nekohasekai.sfa.backend.dashboard.DashboardViewModel
import io.nekohasekai.sfa.bg.BoxService
import io.nekohasekai.sfa.bg.ServiceConnection
import io.nekohasekai.sfa.bg.ServiceNotification
import io.nekohasekai.sfa.constant.Alert
import io.nekohasekai.sfa.constant.ServiceMode
import io.nekohasekai.sfa.constant.Status
import io.nekohasekai.sfa.database.Settings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Miuix UI entry, stage 0 of the UI migration. Runs in the default process
 * and talks to the same backend as the Flutter UI, which stays untouched.
 */
class MiuixMainActivity :
    ComponentActivity(),
    ServiceConnection.Callback {
    private val dashboardViewModel: DashboardViewModel by viewModels()
    private val connection = ServiceConnection(this, this)
    private val startError = MutableStateFlow<String?>(null)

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

    override fun onServiceStatusChanged(status: Status) {
        dashboardViewModel.updateServiceStatus(status)
    }

    override fun onServiceAlert(type: Alert, message: String?) {
        startError.value = message ?: type.name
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
