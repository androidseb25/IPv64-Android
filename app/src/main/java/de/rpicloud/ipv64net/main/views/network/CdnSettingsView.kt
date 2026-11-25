package de.rpicloud.ipv64net.main.views.network

import androidx.compose.ui.res.stringResource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import androidx.navigation.NavHostController
import de.rpicloud.ipv64net.R
import de.rpicloud.ipv64net.helper.IPv64Client
import de.rpicloud.ipv64net.helper.NavKeys
import de.rpicloud.ipv64net.helper.PlanFeature
import de.rpicloud.ipv64net.helper.ipv64Retrying
import de.rpicloud.ipv64net.helper.rememberNavArg
import de.rpicloud.ipv64net.main.views.FormDropdown
import de.rpicloud.ipv64net.main.views.FormNumberField
import de.rpicloud.ipv64net.main.views.FormSwitchRow
import de.rpicloud.ipv64net.main.views.common.EmptyState
import de.rpicloud.ipv64net.main.views.common.NotAvailableView
import de.rpicloud.ipv64net.main.views.common.RequestStateHost
import de.rpicloud.ipv64net.main.views.common.ScreenScaffold
import de.rpicloud.ipv64net.main.views.common.rememberRequestState
import de.rpicloud.ipv64net.main.views.common.FormSection
import de.rpicloud.ipv64net.models.Tab
import de.rpicloud.ipv64net.models.Tabs
import de.sr.ipv64.model.CdnAccessListMode
import de.sr.ipv64.model.CdnBackendScheme
import de.sr.ipv64.model.CdnDomainDetail
import de.sr.ipv64.model.CdnFrontend
import de.sr.ipv64.model.CdnProxyState
import de.sr.ipv64.model.UpdateCdnAccessList
import de.sr.ipv64.model.UpdateCdnCaching
import de.sr.ipv64.model.UpdateCdnDomainRequest

// Formularstand der Proxy-Einstellungen; Zahlenfelder als Text, damit leere Eingaben möglich sind
private data class CdnForm(
    val frontend: CdnFrontend,
    val scheme: CdnBackendScheme,
    val port: String,
    val websocket: Boolean,
    val cacheEnabled: Boolean,
    val cacheMinutes: String,
    val cacheSizeMb: String,
    val aclEnabled: Boolean,
    val aclMode: CdnAccessListMode,
)

private fun CdnDomainDetail.toForm(): CdnForm = CdnForm(
    frontend = proxy?.frontend ?: CdnFrontend.HTTP,
    scheme = proxy?.backend?.scheme ?: CdnBackendScheme.HTTP,
    port = proxy?.backend?.port?.toString().orEmpty(),
    websocket = proxy?.websocket ?: false,
    cacheEnabled = proxy?.caching?.enabled ?: false,
    cacheMinutes = proxy?.caching?.timeMinutes?.toString().orEmpty(),
    cacheSizeMb = proxy?.caching?.sizeMb?.toString().orEmpty(),
    aclEnabled = proxy?.accessList?.enabled ?: false,
    aclMode = proxy?.accessList?.mode ?: CdnAccessListMode.ALLOWLIST,
)

@Composable
private fun CdnFrontend.hint(): String = stringResource(when (this) {
    CdnFrontend.HTTP -> R.string.net_cdn_hint_http
    CdnFrontend.HTTPS_REDIRECT -> R.string.net_cdn_hint_redirect
    CdnFrontend.HTTP_AND_HTTPS -> R.string.net_cdn_hint_both
})

/**
 * Proxy-Einstellungen einer CDN-Domain. Anfragen: keine, wenn die Details vom Detail-Screen im [CdnDetailStore]
 * liegen (sonst ein `cdn.get`); Speichern sendet ein PATCH, das nur geänderte Felder enthält.
 */
@Composable
fun CdnSettingsView(navController: NavHostController, mainPadding: PaddingValues) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val req = rememberRequestState()
    val token = navController.rememberNavArg<String>(NavKeys.SELECTED_CDN_TOKEN)

    var original by remember { mutableStateOf(token?.let { CdnDetailStore.get(it) }) }
    var initial by remember { mutableStateOf(original?.toForm()) }
    var form by remember { mutableStateOf(original?.toForm()) }
    var portError by remember { mutableStateOf<Int?>(null) }
    var timeError by remember { mutableStateOf<Int?>(null) }
    var sizeError by remember { mutableStateOf<Int?>(null) }

    fun loadInitial() {
        val t = token ?: return
        req.notAvailable = null
        req.launch(scope, retry = { loadInitial() }, planGate = true) {
            val d = ipv64Retrying { IPv64Client.get(ctx).cdn.get(t) }
            CdnDetailStore.put(d)
            CdnCache.upsertCdn(d.toCdnDomain())
            original = d
            initial = d.toForm()
            form = d.toForm()
        }
    }

    LaunchedEffect(Unit) {
        if (original == null) loadInitial()
    }

    fun save() {
        val t = token ?: return
        val start = initial ?: return
        val f = form ?: return

        portError = null
        timeError = null
        sizeError = null
        // Unbekannter Port (leer) bleibt unverändert, solange nichts eingetragen wird
        val port = parsePort(f.port)
        if (port == null && (f.port.isNotBlank() || start.port.isNotBlank())) {
            portError = R.string.net_map_port_err
            return
        }
        var minutes: Int? = null
        var size: Int? = null
        if (f.cacheEnabled) {
            minutes = parsePort(f.cacheMinutes, 1..600)
            if (minutes == null) {
                timeError = R.string.net_cdn_minutes_err
                return
            }
            size = f.cacheSizeMb.trim().toIntOrNull()?.takeIf { it >= 1 }
            if (size == null) {
                sizeError = R.string.net_cdn_size_err
                return
            }
        }

        // Nur geänderte Felder senden
        val caching = if (f.cacheEnabled) UpdateCdnCaching(
            enabled = true.takeIf { !start.cacheEnabled },
            timeMinutes = minutes.takeIf { it != start.cacheMinutes.toIntOrNull() || !start.cacheEnabled },
            sizeMb = size.takeIf { it != start.cacheSizeMb.toIntOrNull() || !start.cacheEnabled }
        ) else UpdateCdnCaching(enabled = false.takeIf { start.cacheEnabled })
        val cachingChanged = caching != UpdateCdnCaching()

        val acl = UpdateCdnAccessList(
            enabled = f.aclEnabled.takeIf { it != start.aclEnabled },
            mode = f.aclMode.takeIf { it != start.aclMode }
        )
        val aclChanged = acl != UpdateCdnAccessList()

        val request = UpdateCdnDomainRequest(
            frontend = f.frontend.takeIf { it != start.frontend },
            backendScheme = f.scheme.takeIf { it != start.scheme },
            backendPort = port.takeIf { it != null && it != start.port.toIntOrNull() },
            websocket = f.websocket.takeIf { it != start.websocket },
            caching = caching.takeIf { cachingChanged },
            accessList = acl.takeIf { aclChanged }
        )
        if (request == UpdateCdnDomainRequest()) {
            navController.popBackStack()
            return
        }
        req.launch(scope, spinner = ctx.getString(R.string.net_saving)) {
            val updated = ipv64Retrying { IPv64Client.get(ctx).cdn.update(t, request) }
            if (updated.id != null) {
                // Die PATCH-Antwort kann ohne Mappings kommen: bekannte Mappings behalten
                val known = CdnDetailStore.get(t)?.mappings.orEmpty()
                CdnDetailStore.put(updated.copy(mappings = updated.mappings.ifEmpty { known }))
                CdnCache.upsertCdn(updated.toCdnDomain())
            } else {
                // Antwort ohne ID: Zwischenspeicher verwerfen, damit der Detail-Screen neu lädt
                CdnDetailStore.remove(t)
                CdnCache.invalidate()
            }
            navController.popBackStack()
        }
    }

    ScreenScaffold(
        title = Tabs.getLabel(Tab.cdn_settings),
        navController = navController,
        mainPadding = mainPadding,
        actions = {
            IconButton(onClick = { save() }, enabled = !req.isBusy && req.notAvailable == null && form != null) {
                Icon(painterResource(R.drawable.save_24px), contentDescription = stringResource(R.string.net_save))
            }
        }
    ) {
        val unavailable = req.notAvailable
        val f = form
        when {
            token == null -> EmptyState(stringResource(R.string.net_cdn_not_found))
            unavailable != null -> NotAvailableView(PlanFeature.CDN.label, unavailable)
            f == null -> Box(modifier = Modifier)
            else -> Column(
                modifier = Modifier
                    .verticalScroll(rememberScrollState())
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                val proxyOn = original?.proxy?.state == CdnProxyState.ON
                Text(
                    original?.displayDomain().orEmpty(),
                    style = MaterialTheme.typography.titleMedium
                )

                FormSection(stringResource(R.string.net_cdn_sec_visitors)) {
                    FormDropdown(
                        label = stringResource(R.string.net_cdn_frontend),
                        value = f.frontend,
                        options = CdnFrontend.entries.toList(),
                        labelOf = { ctx.getString(it.frontendRes()) },
                        onSelect = { form = f.copy(frontend = it) }
                    )
                    Text(
                        f.frontend.hint(),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                FormSection(stringResource(R.string.net_cdn_sec_server)) {
                    FormDropdown(
                        label = stringResource(R.string.net_map_protocol),
                        value = f.scheme,
                        options = CdnBackendScheme.entries.toList(),
                        labelOf = { it.schemeLabel() },
                        onSelect = { form = f.copy(scheme = it) }
                    )
                    FormNumberField(
                        label = stringResource(R.string.net_port),
                        value = f.port,
                        onValue = { form = f.copy(port = it); portError = null },
                        supporting = portError?.let { stringResource(it) }
                    )
                    FormSwitchRow(
                        label = stringResource(R.string.net_websocket),
                        checked = f.websocket,
                        onChange = { form = f.copy(websocket = it) },
                        supporting = if (proxyOn) stringResource(R.string.net_cdn_ws_on)
                        else stringResource(R.string.net_cdn_ws_off),
                        enabled = proxyOn || f.websocket
                    )
                }

                FormSection(stringResource(R.string.net_cache)) {
                    FormSwitchRow(
                        label = stringResource(R.string.net_cdn_cache_responses),
                        checked = f.cacheEnabled,
                        onChange = { form = f.copy(cacheEnabled = it) }
                    )
                    if (f.cacheEnabled) {
                        FormNumberField(
                            label = stringResource(R.string.net_cdn_cache_minutes),
                            value = f.cacheMinutes,
                            onValue = { form = f.copy(cacheMinutes = it); timeError = null },
                            supporting = timeError?.let { stringResource(it) } ?: stringResource(R.string.net_cdn_cache_minutes_hint)
                        )
                        FormNumberField(
                            label = stringResource(R.string.net_cdn_cache_size),
                            value = f.cacheSizeMb,
                            onValue = { form = f.copy(cacheSizeMb = it); sizeError = null },
                            supporting = sizeError?.let { stringResource(it) } ?: stringResource(R.string.net_cdn_cache_size_hint)
                        )
                    }
                }

                FormSection(stringResource(R.string.net_access_list)) {
                    FormSwitchRow(
                        label = stringResource(R.string.net_cdn_use_acl),
                        checked = f.aclEnabled,
                        onChange = { form = f.copy(aclEnabled = it) },
                        supporting = if (f.aclEnabled && f.aclMode == CdnAccessListMode.ALLOWLIST)
                            stringResource(R.string.net_cdn_acl_hint_allow)
                        else stringResource(R.string.net_cdn_acl_hint)
                    )
                    if (f.aclEnabled) {
                        FormDropdown(
                            label = stringResource(R.string.net_mode),
                            value = f.aclMode,
                            options = CdnAccessListMode.entries.toList(),
                            labelOf = { ctx.getString(it.accessModeRes()) },
                            onSelect = { form = f.copy(aclMode = it) }
                        )
                    }
                }
            }
        }
    }
    RequestStateHost(req)
}

@Composable
private fun CdnDomainDetail.displayDomain(): String = toCdnDomain().displayName()
