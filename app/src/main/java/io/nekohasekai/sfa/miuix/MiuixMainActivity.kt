package io.nekohasekai.sfa.miuix

import android.Manifest
import android.content.Intent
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
import io.nekohasekai.sfa.backend.tools.NetworkQualityViewModel
import io.nekohasekai.sfa.backend.tools.OpenConnectStatusViewModel
import io.nekohasekai.sfa.backend.tools.OpenVPNStatusViewModel
import io.nekohasekai.sfa.backend.tools.STUNTestViewModel
import io.nekohasekai.sfa.backend.tools.TaildropViewModel
import io.nekohasekai.sfa.backend.tools.TailscalePingViewModel
import io.nekohasekai.sfa.backend.tools.TailscaleStatusViewModel
import io.nekohasekai.sfa.backend.usbip.USBIPStatusViewModel
import io.nekohasekai.sfa.bg.BoxService
import io.nekohasekai.sfa.bg.ServiceConnection
import io.nekohasekai.sfa.bg.ServiceNotification
import io.nekohasekai.sfa.constant.Action
import io.nekohasekai.sfa.constant.Alert
import io.nekohasekai.sfa.constant.ServiceMode
import io.nekohasekai.sfa.constant.Status
import io.nekohasekai.sfa.database.ProfileContent
import io.nekohasekai.sfa.database.Settings
import io.nekohasekai.sfa.flutter.BoxNodeSubscriptions
import io.nekohasekai.sfa.flutter.BoxProfiles
import io.nekohasekai.sfa.flutter.BoxQrScanner
import io.nekohasekai.sfa.flutter.BoxWarp
import io.nekohasekai.sfa.flutter.BoxBackups
import io.nekohasekai.sfa.flutter.BoxCapture
import io.nekohasekai.sfa.flutter.BoxScripts
import io.nekohasekai.sfa.flutter.ScriptDebugProfile
import io.nekohasekai.sfa.flutter.prepareProfileScript
import io.nekohasekai.sfa.flutter.validateProfileScript
import io.nekohasekai.sfa.flutter.BoxReports
import io.nekohasekai.sfa.flutter.BoxRuleSets
import io.nekohasekai.sfa.flutter.BoxSettings
import io.nekohasekai.sfa.flutter.BoxWarpProfiles
import io.nekohasekai.sfa.flutter.BoxWebDAV
import io.nekohasekai.sfa.flutter.RuleSetUpdateProfile
import io.nekohasekai.sfa.flutter.ServiceSettingsChange
import io.nekohasekai.sfa.flutter.prepareProfileRuleSetUpdate
import io.nekohasekai.sfa.flutter.validateProfileRuleSetUpdate
import io.nekohasekai.sfa.utils.CommandTarget
import io.nekohasekai.sfa.utils.RemoteControlManager
import io.nekohasekai.sfa.vendor.PackageQueryManager
import io.nekohasekai.sfa.vendor.PerAppProxyScanner
import android.net.Uri
import android.provider.OpenableColumns
import android.os.PowerManager
import io.nekohasekai.sfa.Application
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout

/**
 * Miuix UI entry and the only launcher activity. Runs in the default process
 * and handles profile deep links, file opens and the QS tile preferences entry.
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
    private val importMessage = MutableStateFlow<String?>(null)
    private val requestedTab = MutableStateFlow(-1)

    // Backend helpers are created in onCreate: several of them call Context
    // methods while constructing, and the Activity base context does not
    // exist yet during field initialization.
    private lateinit var profiles: BoxProfiles

    private lateinit var subscriptions: BoxNodeSubscriptions

    private lateinit var warpProfiles: BoxWarpProfiles

    private lateinit var warp: BoxWarp

    private lateinit var qrScanner: BoxQrScanner

    private val networkQualityViewModel: NetworkQualityViewModel by viewModels()
    private val stunViewModel: STUNTestViewModel by viewModels()
    private val tailscaleViewModel: TailscaleStatusViewModel by viewModels()
    private val tailscalePingViewModel: TailscalePingViewModel by viewModels()
    private val taildropViewModel: TaildropViewModel by viewModels()
    private val openVpnViewModel: OpenVPNStatusViewModel by viewModels()
    private val openConnectViewModel: OpenConnectStatusViewModel by viewModels()
    private val usbipViewModel: USBIPStatusViewModel by viewModels()

    private lateinit var webdav: BoxWebDAV
    private lateinit var backups: BoxBackups
    private lateinit var reports: BoxReports
    private lateinit var ruleSets: BoxRuleSets<RuleSetUpdateProfile>
    private lateinit var capture: BoxCapture
    private lateinit var scripts: BoxScripts<ScriptDebugProfile>
    private lateinit var backend: MiuixBackend

    private fun createBackendHelpers() {
        profiles =
            BoxProfiles(beforeApply = { ProfileContent.requireStableService(dashboardViewModel.serviceStatus.value) }) { recover ->
                withContext(Dispatchers.Main) { applyProfile(recover = recover) }
            }
        subscriptions =
            BoxNodeSubscriptions(beforeApply = { ProfileContent.requireStableService(dashboardViewModel.serviceStatus.value) }) { recover ->
                withContext(Dispatchers.Main) { applyProfile(recover = recover) }
            }
        warpProfiles =
            BoxWarpProfiles(beforeApply = { ProfileContent.requireStableService(dashboardViewModel.serviceStatus.value) }) { recover ->
                withContext(Dispatchers.Main) { applyProfile(recover = recover) }
            }
        warp =
            BoxWarp(
                prepare = { id, revision, session -> warpProfiles.prepare(id, revision, session) },
                commit = { target, node -> warpProfiles.commit(target, node) },
            )
        qrScanner = BoxQrScanner(profiles::decode)
        webdav = BoxWebDAV(this)
        backups =
            BoxBackups(
                this,
                dashboardViewModel.serviceStatus,
                ::settingsSnapshot,
                ::patchSettings,
                { restart, recover -> withContext(Dispatchers.Main) { applyProfile(restart = restart, recover = recover) } },
                publish = {},
                emit = { _, _ -> },
                webdav = webdav,
            )
        reports = BoxReports(this) { name -> pickCreateDocument(name) }
        ruleSets =
            BoxRuleSets<RuleSetUpdateProfile>(
                prepare = { request, created ->
                    val session = CommandTarget.localSession()
                    prepareProfileRuleSetUpdate(request, session, created)
                },
                validate = { target -> validateProfileRuleSetUpdate(target) },
            )
        capture =
            BoxCapture(
                context = this,
                serviceStatus = dashboardViewModel.serviceStatus,
                pickDocument = { name, _ -> if (name != null) pickCreateDocument(name) else pickOpenDocument() },
                openActivity = { intent -> startActivity(intent) },
            )
        scripts =
            BoxScripts<ScriptDebugProfile>(
                prepare = { request, created -> prepareProfileScript(request, CommandTarget.localSession(), created) },
                validate = { target -> validateProfileScript(target) },
            )
        backend =
            MiuixBackend(
                networkQuality = networkQualityViewModel,
                stun = stunViewModel,
                tailscale = tailscaleViewModel,
                ping = tailscalePingViewModel,
                taildrop = taildropViewModel,
                openVpn = openVpnViewModel,
                openConnect = openConnectViewModel,
                usbip = usbipViewModel,
                backups = backups,
                webdav = webdav,
                reports = reports,
                ruleSets = ruleSets,
                capture = capture,
                scripts = scripts,
                profiles = profiles,
                pickCreateDocument = ::pickCreateDocument,
                pickOpenDocument = ::pickOpenDocument,
                patchSettings = ::patchSettings,
                setServiceSetting = ::setServiceSetting,
                settingsSnapshot = ::settingsSnapshot,
            )
    }

    private var pendingCreate: CompletableDeferred<Uri?>? = null
    private var pendingOpen: CompletableDeferred<Uri?>? = null

    private val createDocumentLauncher =
        registerForActivityResult(ActivityResultContracts.CreateDocument("*/*")) { uri ->
            pendingCreate?.complete(uri)
            pendingCreate = null
        }

    private val openDocumentLauncher =
        registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            pendingOpen?.complete(uri)
            pendingOpen = null
        }

    private suspend fun pickCreateDocument(name: String): Uri? {
        check(pendingCreate == null) { "A document picker is already open" }
        val deferred = CompletableDeferred<Uri?>()
        pendingCreate = deferred
        createDocumentLauncher.launch(name)
        return deferred.await()
    }

    private suspend fun pickOpenDocument(): Uri? {
        check(pendingOpen == null) { "A document picker is already open" }
        val deferred = CompletableDeferred<Uri?>()
        pendingOpen = deferred
        openDocumentLauncher.launch(arrayOf("*/*"))
        return deferred.await()
    }

    private fun settingsSnapshot(): Map<String, Any?> = mapOf(
        "perAppEnabled" to Settings.perAppProxyEnabled,
        "perAppMode" to Settings.perAppProxyMode,
        "perAppList" to Settings.perAppProxyList.toList(),
        "perAppManaged" to Settings.perAppProxyManagedMode,
        "perAppManagedList" to Settings.perAppProxyManagedList.toList(),
        "allowBypass" to Settings.allowBypass,
        "autoRedirect" to Settings.autoRedirect,
        "dynamicNotification" to Settings.dynamicNotification,
        "disableDeprecatedWarnings" to Settings.disableDeprecatedWarnings,
        "oomKillerEnabled" to Settings.oomKillerEnabled,
        "oomKillerDisabled" to Settings.oomKillerDisabled,
        "oomMemoryLimitMB" to Settings.oomMemoryLimitMB,
        "powerReportEnabled" to Settings.powerReportEnabled,
        "queryMode" to Settings.perAppProxyPackageQueryMode,
        "batteryExempt" to (getSystemService(PowerManager::class.java)?.isIgnoringBatteryOptimizations(packageName) == true),
    )

    private suspend fun patchSettings(values: Map<String, Any?>) {
        BoxSettings.validate(values)
        val managed = values["perAppManaged"] as? Boolean ?: Settings.perAppProxyManagedMode
        val enabled = values["perAppEnabled"] as? Boolean ?: Settings.perAppProxyEnabled
        val queryMode = values["queryMode"] as? String ?: Settings.perAppProxyPackageQueryMode
        val managedApps =
            if (managed && enabled && values.keys.any { it in setOf("perAppManaged", "perAppEnabled", "queryMode") }) {
                PerAppProxyScanner.scanAllChinaApps(queryMode)
            } else {
                null
            }
        Settings.dataStore.putBatchConfirmed(BoxSettings.entities(values, managedApps))
        PackageQueryManager.refreshQueryMode()
        withContext(Dispatchers.IO) {
            Application.application.reloadSetupOptions()
        }
    }

    /** Mirrors BoxBridge.saveSettings: auto-restart keys restart a running local service. */
    private suspend fun setServiceSetting(key: String, value: Any?, autoRestart: Boolean) {
        val values = mapOf(key to value)
        if (!autoRestart) {
            patchSettings(values)
            return
        }
        require(key in setOf("allowBypass", "autoRedirect", "dynamicNotification")) {
            "Invalid automatic service restart setting"
        }
        require(dashboardViewModel.serviceStatus.value in setOf(Status.Started, Status.Stopped)) {
            "Wait for the service to finish starting or stopping"
        }
        val previous = mapOf(key to settingsSnapshot()[key])
        if (previous == values) return
        if (dashboardViewModel.serviceStatus.value != Status.Started) {
            patchSettings(values)
            return
        }
        ServiceSettingsChange.apply(previous, values, ::patchSettings) { recover ->
            applyProfile(restart = true, recover = recover)
        }
    }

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
        createBackendHelpers()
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
                backend = backend,
                startError = startError,
                importMessage = importMessage,
                requestedTab = requestedTab,
                onDismissImportMessage = { importMessage.value = null },
                onTabRequestConsumed = { requestedTab.value = -1 },
                onStart = ::requestStart,
                onStop = { BoxService.stop() },
            )
        }
        if (savedInstanceState == null) handleIntent(intent)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIntent(intent)
    }

    private fun handleIntent(intent: Intent?) {
        if (intent == null) return
        when (intent.action) {
            "android.service.quicksettings.action.QS_TILE_PREFERENCES" -> requestedTab.value = 3
            Action.OPEN_URL -> {
                val uri = intent.data ?: return
                runCatching { startActivity(Intent(Intent.ACTION_VIEW, uri)) }
                    .onFailure { importMessage.value = it.message ?: "无法打开链接" }
            }
            Intent.ACTION_VIEW -> {
                val uri = intent.data ?: return
                importFromUri(uri)
            }
        }
    }

    private fun importFromUri(uri: Uri) {
        if (RemoteControlManager.remoteServer.value != null) {
            importMessage.value = "远程会话中，无法导入本地配置"
            return
        }
        lifecycleScope.launch {
            try {
                val message =
                    withContext(Dispatchers.IO) {
                        Settings.dataStore.initialize()
                        if (uri.scheme == "sing-box") {
                            importSubscriptionUrl(profiles, subscriptions, "", uri.toString())
                        } else {
                            val bytes =
                                contentResolver.openInputStream(uri)?.use { it.readBytes() }
                                    ?: error("无法读取所选文件")
                            val name = documentName(uri)
                            saveDecodedProfile(profiles, profiles.decode(bytes, name), name)
                            "已导入配置"
                        }
                    }
                importMessage.value = message
                requestedTab.value = 1
            } catch (failure: Exception) {
                importMessage.value = failure.message ?: failure.toString()
            }
        }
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

    override fun onStart() {
        super.onStart()
        connection.connect()
    }

    override fun onStop() {
        connection.disconnect()
        super.onStop()
    }

    override fun onDestroy() {
        if (::warp.isInitialized) warp.close()
        if (::qrScanner.isInitialized) qrScanner.close()
        if (::ruleSets.isInitialized) ruleSets.close()
        if (::scripts.isInitialized) scripts.close()
        if (::capture.isInitialized) capture.close()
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
