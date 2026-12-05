package io.nekohasekai.sfa.miuix

import android.content.Context
import android.net.Uri
import io.nekohasekai.sfa.backend.tools.NetworkQualityViewModel
import io.nekohasekai.sfa.backend.tools.OpenConnectStatusViewModel
import io.nekohasekai.sfa.backend.tools.OpenVPNStatusViewModel
import io.nekohasekai.sfa.backend.tools.STUNTestViewModel
import io.nekohasekai.sfa.backend.tools.TaildropViewModel
import io.nekohasekai.sfa.backend.tools.TailscalePingViewModel
import io.nekohasekai.sfa.backend.tools.TailscaleStatusViewModel
import io.nekohasekai.sfa.backend.usbip.USBIPStatusViewModel
import io.nekohasekai.sfa.flutter.BoxBackups
import io.nekohasekai.sfa.flutter.BoxPreferences
import io.nekohasekai.sfa.flutter.BoxReports
import io.nekohasekai.sfa.flutter.BoxRuleSets
import io.nekohasekai.sfa.flutter.BoxWebDAV
import io.nekohasekai.sfa.flutter.RuleSetUpdateProfile
import io.nekohasekai.sfa.flutter.jsonObject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject

/** Stage 3 backend handles shared by the tools and settings pages. */
internal class MiuixBackend(
    val networkQuality: NetworkQualityViewModel,
    val stun: STUNTestViewModel,
    val tailscale: TailscaleStatusViewModel,
    val ping: TailscalePingViewModel,
    val taildrop: TaildropViewModel,
    val openVpn: OpenVPNStatusViewModel,
    val openConnect: OpenConnectStatusViewModel,
    val usbip: USBIPStatusViewModel,
    val backups: BoxBackups,
    val webdav: BoxWebDAV,
    val reports: BoxReports,
    val ruleSets: BoxRuleSets<RuleSetUpdateProfile>,
    val pickCreateDocument: suspend (String) -> Uri?,
    val pickOpenDocument: suspend () -> Uri?,
    val patchSettings: suspend (Map<String, Any?>) -> Unit,
    val setServiceSetting: suspend (String, Any?, Boolean) -> Unit,
    val settingsSnapshot: () -> Map<String, Any?>,
)

/** Reads the shared interface preferences ("flclash_ui"), the same store the Flutter UI uses. */
internal fun readUiPreferences(context: Context): Map<String, Any?> {
    val preferences = context.getSharedPreferences("flclash_ui", 0)
    return runCatching {
        BoxPreferences.validate(jsonObject(JSONObject(preferences.getString("value", "{}")!!)))
    }.getOrDefault(emptyMap())
}

internal suspend fun saveUiPreferences(context: Context, changes: Map<String, Any?>): Map<String, Any?> {
    val preferences = context.getSharedPreferences("flclash_ui", 0)
    val validated = BoxPreferences.validate(changes)
    val current =
        runCatching {
            BoxPreferences.validate(jsonObject(JSONObject(preferences.getString("value", "{}")!!)))
        }.getOrDefault(emptyMap())
    val updated = BoxPreferences.validate(current + validated)
    withContext(Dispatchers.IO) {
        check(preferences.edit().putString("value", JSONObject(updated).toString()).commit()) {
            "Unable to save preferences"
        }
    }
    return updated
}
