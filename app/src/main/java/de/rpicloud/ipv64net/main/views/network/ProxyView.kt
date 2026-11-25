package de.rpicloud.ipv64net.main.views.network

import androidx.compose.ui.res.stringResource
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import de.rpicloud.ipv64net.main.views.common.ActionTile
import androidx.compose.foundation.layout.Row
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.navigation.NavHostController
import de.rpicloud.ipv64net.R
import de.rpicloud.ipv64net.main.views.common.ActionSheet
import de.rpicloud.ipv64net.helper.AccountCache
import de.rpicloud.ipv64net.helper.IPv64Client
import de.rpicloud.ipv64net.helper.NavKeys
import de.rpicloud.ipv64net.helper.ipv64Retrying
import de.rpicloud.ipv64net.helper.loadMe
import de.rpicloud.ipv64net.helper.navigateWithArgs
import de.rpicloud.ipv64net.helper.rememberNavArg
import de.rpicloud.ipv64net.main.views.FormDropdown
import de.rpicloud.ipv64net.main.views.FormSwitchRow
import de.rpicloud.ipv64net.main.views.FormTextField
import de.rpicloud.ipv64net.main.views.common.ConfirmDialog
import de.rpicloud.ipv64net.main.views.FormAccordion
import de.rpicloud.ipv64net.main.views.common.FormSection
import de.rpicloud.ipv64net.main.views.common.GroupDivider
import de.rpicloud.ipv64net.main.views.common.GroupText
import de.rpicloud.ipv64net.main.views.common.ListGroup
import de.rpicloud.ipv64net.main.views.common.ListRow
import de.rpicloud.ipv64net.main.views.common.RefreshableList
import de.rpicloud.ipv64net.main.views.common.RequestState
import de.rpicloud.ipv64net.main.views.common.RequestStateHost
import de.rpicloud.ipv64net.main.views.common.ScreenScaffold
import de.rpicloud.ipv64net.main.views.common.StatusChip
import de.rpicloud.ipv64net.main.views.common.rememberRequestState
import de.rpicloud.ipv64net.models.Tab
import de.rpicloud.ipv64net.models.Tabs
import de.sr.ipv64.IPv64Exception
import de.sr.ipv64.node64.Node64
import de.sr.ipv64.model.MeUsage
import de.sr.ipv64.node64.model.CDNOnlineEdge
import de.sr.ipv64.node64.model.CDNOnlineName
import de.sr.ipv64.node64.model.CDNOnlineStatus
import de.sr.ipv64.node64.model.EnableHostOnlineRequest
import de.sr.ipv64.node64.model.HostCertificateState
import de.sr.ipv64.node64.model.HostReachState
import de.sr.ipv64.node64.model.MinTlsVersion
import de.sr.ipv64.node64.model.OnlineResultState
import de.sr.ipv64.node64.model.ProxyHost
import de.sr.ipv64.node64.model.ProxyHostInput
import de.sr.ipv64.node64.model.ProxyHostKind
import de.sr.ipv64.node64.model.ProxyScheme
import de.sr.ipv64.node64.model.RedirectScheme
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope

// Hosts einer Node oder deren Fehlertext
private class NodeHosts(
    val id: String, val name: String, val hosts: List<ProxyHost>, val error: String?,
    // Hosts, die über das CDN64 laufen (Host-IDs), und dessen Server; null = Status nicht lesbar
    val online: CDNOnlineStatus? = null
) {
    val cdn: Map<Long, CDNOnlineName> = online?.names.orEmpty().mapNotNull { n -> n.hostId?.let { it to n } }.toMap()
    val edges: List<CDNOnlineEdge> get() = online?.edges.orEmpty()
}

internal fun nodeOf(ctx: android.content.Context, id: String?): Node64? =
    id?.let { LocalNodeStore.get(ctx, it) }?.let { (url, key) -> localNodeClient(url, key) }

// Fehler der lokalen Node als Dialog (nicht toError, das kennt nur Cloud-Fehler)
internal fun RequestState.nodeError(e: IPv64Exception): Boolean {
    val (title, text) = localNodeError(e)
    message(title, text, R.drawable.error_24px)
    return true
}

/**
 * Proxy64-Tab (ersetzt CDN64, solange eine verbundene Node Proxy64 aktiv hat): Zugang zum Cloud-CDN64 und die
 * Proxy-Hosts jeder verbundenen Node. Je Node eine Anfrage (parallel), ein Fehler betrifft nur diese Node.
 */
@Composable
fun ProxyView(navController: NavHostController, mainPadding: PaddingValues) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val req = rememberRequestState()

    var groups by remember { mutableStateOf<List<NodeHosts>?>(null) }
    var statsTick by remember { mutableIntStateOf(0) }
    var refreshing by remember { mutableStateOf(false) }
    var showNodePicker by remember { mutableStateOf(false) }
    var showEnableFlow by remember { mutableStateOf(false) }

    fun load(pull: Boolean = false) {
        if (pull) refreshing = true
        req.launch(scope, spinner = if (pull || groups != null) null else ctx.getString(R.string.net_loading), onFinally = { refreshing = false }) {
            statsTick++
            groups = coroutineScope {
                ConnectedNodes.proxyIds.map { id ->
                    async {
                        val name = LocalNodeStore.name(ctx, id) ?: id
                        try {
                            val node = nodeOf(ctx, id) ?: return@async NodeHosts(id, name, emptyList(), ctx.getString(R.string.net_node_no_access))
                            val hosts = node.proxy.hosts.list()
                            // CDN64-Status ist optional (Modul ohne Tunnel/Konto liefert Fehler)
                            val online = try { node.proxy.online() } catch (e: IPv64Exception) { null }
                            NodeHosts(id, name, hosts, null, online)
                        } catch (e: IPv64Exception) {
                            NodeHosts(id, name, emptyList(), localNodeError(e).let { "${it.first}: ${it.second}" })
                        }
                    }
                }.awaitAll()
            }
        }
    }

    // Auch beim Zurückkehren aus dem Bearbeiten-Screen
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { load() }
    // Proxy-Nodes ändern sich nach dem Öffnen (Modulstatus kommt später an): neu laden; Erstladen über ON_RESUME
    LaunchedEffect(ConnectedNodes.proxyIds) { if (groups != null) load() }

    fun newHost(nodeId: String) =
        navController.navigateWithArgs(Tab.proxy_host_edit, NavKeys.SELECTED_NODE_ID to nodeId, NavKeys.PROXY_HOST_ID to null)

    fun startAddCdn() {
        if (req.isBusy) return
        if (groups.orEmpty().any { it.error == null }) { showEnableFlow = true; return }
        req.message(ctx.getString(R.string.net_px_no_node_title), ctx.getString(R.string.net_px_no_node_text), R.drawable.error_24px)
    }

    ScreenScaffold(
        title = Tabs.getLabel(Tab.proxy64),
        navController = navController,
        mainPadding = mainPadding,
        fab = {
            FloatingActionButton(
                onClick = {
                    val ids = ConnectedNodes.proxyIds
                    if (ids.size == 1) newHost(ids[0]) else if (ids.size > 1) showNodePicker = true
                },
                containerColor = MaterialTheme.colorScheme.primaryContainer,
                contentColor = MaterialTheme.colorScheme.onPrimaryContainer
            ) {
                Icon(painter = painterResource(R.drawable.add_24px), contentDescription = stringResource(R.string.net_px_new_host_cd))
            }
        }
    ) {
        RefreshableList(refreshing = refreshing, onRefresh = { load(true) }, verticalArrangement = Arrangement.spacedBy(8.dp)) {
            // Always first (not gated on groups): inserting it above later would keep the list scrolled past it
            if (ConnectedNodes.proxyIds.isNotEmpty()) item(key = "traffic") { ProxyTrafficGroup(ConnectedNodes.proxyIds, statsTick) }
            item(key = "cdn") {
                ListGroup {
                    ListRow(
                        title = "CDN64",
                        subtitle = groups?.let { g -> stringResource(R.string.net_px_cdn_names, g.sumOf { it.online?.names?.size ?: 0 }) },
                        onClick = { navController.navigate(Tabs.getRoute(Tab.cdn)) }
                    )
                    GroupDivider()
                    ListRow(title = stringResource(R.string.net_px_add_domain), onClick = { startAddCdn() })
                }
            }
            groups.orEmpty().forEach { g ->
                item(key = "node_${g.id}") {
                    ListGroup(g.name) {
                        if (g.error != null) {
                            ListRow(title = g.error, subtitleMaxLines = 3)
                            GroupText(stringResource(R.string.net_dns_check_conn))
                        }
                        else if (g.hosts.isEmpty()) ListRow(title = stringResource(R.string.net_px_no_hosts))
                        g.hosts.sortedBy { it.names.minWithOrNull(String.CASE_INSENSITIVE_ORDER).orEmpty().lowercase() }.forEachIndexed { i, h ->
                            if (i > 0) GroupDivider()
                            ProxyHostRow(
                                h, cdn = h.id?.let { g.cdn[it] }, edges = g.edges,
                                // Ohne ID würde der Editor im Anlege-Modus öffnen
                                onClick = h.id?.let { hid ->
                                    {
                                        navController.navigateWithArgs(
                                            Tab.proxy_host_edit, NavKeys.SELECTED_NODE_ID to g.id, NavKeys.PROXY_HOST_ID to hid
                                        )
                                    }
                                }
                            )
                        }
                    }
                }
            }
        }
    }

    if (showEnableFlow) {
        val choices = groups.orEmpty().filter { it.error == null }.flatMap { g ->
            g.hosts.filter { it.id != null && it.id !in g.cdn }
                .map { CdnHostChoice(g.id, g.name, it.id!!, it.sortedNames()) }
        }
        CdnEnableFlow(
            choices,
            onEnable = { c, mode, hc ->
                val node = nodeOf(ctx, c.nodeId)
                if (node != null) req.launch(scope, spinner = ctx.getString(R.string.net_cdn_enabling), onError = { req.nodeError(it) }) {
                    node.enableCdn64(c.hostId, mode, hc)?.let { req.message("CDN64", it, R.drawable.error_24px) }
                    load()
                }
            },
            onDismiss = { showEnableFlow = false }
        )
    }
    if (showNodePicker) {
        ActionSheet(title = stringResource(R.string.net_px_select_node), onDismiss = { showNodePicker = false }) {
            ConnectedNodes.proxyIds.forEach { id ->
                TextButton(onClick = { showNodePicker = false; newHost(id) }, modifier = Modifier.fillMaxWidth()) { Text(LocalNodeStore.name(ctx, id) ?: id) }
            }
        }
    }
    RequestStateHost(req)
}

// Status wie im Node-Modul (NodeModuleView)
private fun ProxyHost.statusChip(): Pair<Int, Int> = when {
    enabled == false -> R.string.net_mod_disabled to R.color.ipv64_gray
    reach?.state == HostReachState.UP -> R.string.net_mod_up to R.color.ipv64_green
    reach?.state == HostReachState.SLOW -> R.string.net_mod_slow to R.color.ipv64_orange
    reach?.state == HostReachState.DOWN -> R.string.net_mod_down to R.color.ipv64_red
    else -> R.string.net_mod_enabled to R.color.ipv64_gray
}

private fun ProxyHost.subtitle(): String {
    val target = targetHost?.let { t -> (scheme?.value?.let { "$it://" }.orEmpty()) + (targetPort?.let { p -> "$t:$p" } ?: t) }
    return listOfNotNull(kind?.value, redirectTarget ?: target).filter { it.isNotBlank() }.joinToString(" → ")
}

internal fun ProxyHost.sortedNames(): String =
    names.sortedWith(String.CASE_INSENSITIVE_ORDER).joinToString().ifBlank { id?.let { "#$it" } ?: "–" }

// SSL-Chip: Text + Farbe (grün, orange < 14 Tage, rot abgelaufen/fehlt)
@Composable
private fun ProxyHost.sslChip(): Pair<String, Int>? {
    val c = certificate ?: return null
    return when (c.state) {
        HostCertificateState.OK, HostCertificateState.SOON ->
            (c.daysLeft?.let { stringResource(R.string.net_px_ssl_days, it) } ?: stringResource(R.string.net_px_ssl_ok)) to
                if (c.state == HostCertificateState.SOON || (c.daysLeft ?: 99) < 14) R.color.ipv64_orange else R.color.ipv64_green
        HostCertificateState.EXPIRED -> stringResource(R.string.net_px_ssl_expired) to R.color.ipv64_red
        HostCertificateState.MISSING -> stringResource(R.string.net_px_ssl_missing) to R.color.ipv64_red
        HostCertificateState.HTTP -> "HTTP" to R.color.ipv64_gray
        null -> null
    }
}

/** Host-Zeile mit Erreichbarkeit, SSL, CDN64 und Zählern. Konfiguration erscheint im Editor. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ProxyHostRow(h: ProxyHost, cdn: CDNOnlineName?, edges: List<CDNOnlineEdge>, onClick: (() -> Unit)?) {
    val gray = colorResource(R.color.ipv64_gray)
    val (txt, col) = h.statusChip()
    val reach = stringResource(txt) + (h.reach?.ms?.let { " · $it ms" } ?: "")
    val up = edges.count { it.connected == true }
    val click = if (onClick == null) Modifier else Modifier.clickable(onClick = onClick)
    Column(
        Modifier.fillMaxWidth().then(click).padding(horizontal = 16.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(h.sortedNames(), style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
            if (onClick != null) {
                Icon(
                    painterResource(R.drawable.chevron_right_24px),
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        h.subtitle().takeIf { it.isNotBlank() }?.let {
            Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            StatusChip(reach, colorResource(col))
            h.sslChip()?.let { (t, c) -> StatusChip(t, colorResource(c)) }
            if (cdn != null) StatusChip(
                "CDN64 · ${cdnModeShort(cdn.mode)}" + if (edges.isNotEmpty()) stringResource(R.string.net_px_servers, up, edges.size) else "",
                colorResource(if (edges.isNotEmpty() && up == 0) R.color.ipv64_red else R.color.ipv64_green)
            )
            if ((h.accessListId ?: 0) > 0) StatusChip(stringResource(R.string.net_px_restricted), gray)
            if (onClick == null) {
                listOfNotNull(
                    "WS".takeIf { h.websockets == true }, "Exploits".takeIf { h.blockExploits == true },
                    "Cache".takeIf { h.cacheAssets == true }, stringResource(R.string.net_px_https_forced).takeIf { h.forceSsl == true },
                    "H2".takeIf { h.http2 == true }, "H3".takeIf { h.http3 == true }, "HSTS".takeIf { h.hsts == true }
                ).forEach { StatusChip(it, gray) }
            }
        }
        h.stats?.takeIf { it.requests != null }?.let {
            Text(
                stringResource(R.string.net_px_requests, it.requests.toString()) + (it.errors?.takeIf { e -> e > 0 }?.let { e -> stringResource(R.string.net_px_errors, e.toInt()) } ?: "") +
                    (it.blocked?.takeIf { b -> b > 0 }?.let { b -> stringResource(R.string.net_px_blocked, b.toInt()) } ?: ""),
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        (h.routeError ?: h.certificateError)?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error) }
    }
}

/**
 * Proxy-Host anlegen oder bearbeiten (Node-ID und Host-ID aus den Nav-Args; ohne Host-ID = neuer Host).
 * Bearbeitet werden Namen, Ziel/Weiterleitung, SSL- und Zugriffsoptionen; alles andere (Locations, Advanced-Header …)
 * bleibt auf der Node unverändert (PUT lässt fehlende Felder stehen).
 */
@Composable
fun ProxyHostEditView(navController: NavHostController, mainPadding: PaddingValues) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val req = rememberRequestState()
    val nodeId = navController.rememberNavArg<String>(NavKeys.SELECTED_NODE_ID)
    val hostId = navController.rememberNavArg<Long>(NavKeys.PROXY_HOST_ID)
    val create = hostId == null

    var loaded by remember { mutableStateOf<ProxyHost?>(null) }
    var kind by remember { mutableStateOf(ProxyHostKind.PROXY) }
    var names by remember { mutableStateOf("") }
    var scheme by remember { mutableStateOf(ProxyScheme.HTTP) }
    var host by remember { mutableStateOf("") }
    var port by remember { mutableStateOf("80") }
    var websockets by remember { mutableStateOf(false) }
    var blockExploits by remember { mutableStateOf(false) }
    var cacheAssets by remember { mutableStateOf(false) }
    var enabled by remember { mutableStateOf(true) }
    var forceSsl by remember { mutableStateOf(false) }
    var http2 by remember { mutableStateOf(false) }
    var http3 by remember { mutableStateOf(false) }
    var hsts by remember { mutableStateOf(false) }
    var hstsSub by remember { mutableStateOf(false) }
    var verifyTarget by remember { mutableStateOf(false) }
    var minTls by remember { mutableStateOf<MinTlsVersion?>(null) }
    var accessListId by remember { mutableStateOf(0L) }
    var certId by remember { mutableStateOf(0L) }
    var redirectTarget by remember { mutableStateOf("") }
    var redirectScheme by remember { mutableStateOf(RedirectScheme.AUTO) }
    var redirectCode by remember { mutableStateOf(301) }
    var preservePath by remember { mutableStateOf(true) }
    var advanced by remember { mutableStateOf(false) }
    var showMode by remember { mutableStateOf(false) }
    // Auswahllisten der Node (leer, wenn nicht lesbar); Anzeigename je ID
    var accessLists by remember { mutableStateOf<Map<Long, String>>(emptyMap()) }
    var certs by remember { mutableStateOf<Map<Long, String>>(emptyMap()) }
    var cdnName by remember { mutableStateOf<CDNOnlineName?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var confirmDelete by remember { mutableStateOf(false) }

    fun fill(h: ProxyHost) {
        loaded = h
        kind = h.kind ?: ProxyHostKind.PROXY
        names = h.names.joinToString("\n")
        scheme = h.scheme ?: ProxyScheme.HTTP
        host = h.targetHost.orEmpty()
        port = h.targetPort?.toString().orEmpty()
        websockets = h.websockets == true
        blockExploits = h.blockExploits == true
        cacheAssets = h.cacheAssets == true
        enabled = h.enabled != false
        forceSsl = h.forceSsl == true
        http2 = h.http2 == true
        http3 = h.http3 == true
        hsts = h.hsts == true
        hstsSub = h.hstsSubdomains == true
        verifyTarget = h.verifyTarget == true
        minTls = h.minTls
        accessListId = h.accessListId ?: 0L
        certId = h.certId ?: 0L
        redirectTarget = h.redirectTarget.orEmpty()
        redirectScheme = h.redirectScheme ?: RedirectScheme.AUTO
        redirectCode = h.redirectCode ?: 301
        preservePath = h.preservePath != false
    }

    fun run(spinner: String, block: suspend (Node64) -> Unit) {
        val node = nodeOf(ctx, nodeId)
        if (node == null) {
            req.message(ctx.getString(R.string.net_px_no_access), ctx.getString(R.string.net_node_no_access), R.drawable.error_24px)
            return
        }
        req.launch(scope, spinner = spinner, onError = { req.nodeError(it) }) { block(node) }
    }

    // Auswahllisten sind optional: ein Fehler (z. B. fehlende Berechtigung) lässt nur die Auswahl weg
    suspend fun loadChoices(node: Node64) {
        try { accessLists = node.proxy.accessLists.list().mapNotNull { u -> u.accessList?.let { a -> a.id?.let { it to (a.name ?: "#$it") } } }.toMap() } catch (e: IPv64Exception) { }
        try { certs = node.certificates.list().mapNotNull { c -> c.id?.let { it to (c.names.joinToString().ifBlank { "#$it" }) } }.toMap() } catch (e: IPv64Exception) { }
        if (hostId != null) try { cdnName = node.proxy.online().names.firstOrNull { it.hostId == hostId } } catch (e: IPv64Exception) { }
    }

    fun load() = run(ctx.getString(R.string.net_loading)) {
        if (!create) fill(it.proxy.hosts.get(hostId!!))
        loadChoices(it)
    }

    LaunchedEffect(Unit) { load() }

    val isProxy = kind == ProxyHostKind.PROXY
    val isRedirect = kind == ProxyHostKind.REDIRECT
    // Weitere Arten (404, Passthrough, Status) bearbeiten hier nur Namen
    val editable = isProxy || isRedirect

    fun save() {
        val nameList = names.split('\n', ',').map { it.trim() }.filter { it.isNotEmpty() }
        val p = port.trim().toIntOrNull()
        error = when {
            nameList.isEmpty() -> ctx.getString(R.string.net_px_err_names)
            isProxy && host.isBlank() -> ctx.getString(R.string.net_px_err_host)
            isProxy && (p == null || p !in 1..65535) -> ctx.getString(R.string.net_px_err_port)
            isRedirect && redirectTarget.isBlank() -> ctx.getString(R.string.net_px_err_redirect)
            else -> null
        }
        // Save sitzt oben, der Fehlertext unten im Formular: zusätzlich als Meldung zeigen
        error?.let { req.message(ctx.getString(R.string.net_px_check_input), it, R.drawable.warning_24px); return }
        val input = if (editable) ProxyHostInput(
            names = nameList,
            enabled = if (create) enabled else null, kind = if (create) kind else null,
            scheme = if (isProxy) scheme else null, targetHost = if (isProxy) host.trim() else null,
            targetPort = if (isProxy) p else null,
            websockets = if (isProxy) websockets else null, blockExploits = if (isProxy) blockExploits else null,
            cacheAssets = if (isProxy) cacheAssets else null, verifyTarget = if (isProxy) verifyTarget else null,
            redirectTarget = if (isRedirect) redirectTarget.trim() else null,
            redirectScheme = if (isRedirect) redirectScheme else null,
            redirectCode = if (isRedirect) redirectCode else null,
            preservePath = if (isRedirect) preservePath else null,
            forceSsl = forceSsl, http2 = http2, http3 = http3, hsts = hsts, hstsSubdomains = hstsSub,
            minTls = minTls, accessListId = accessListId, certId = certId
        ) else ProxyHostInput(names = nameList)
        run(ctx.getString(R.string.net_px_saving)) {
            if (create) it.proxy.hosts.create(input) else it.proxy.hosts.update(hostId!!, input)
            navController.popBackStack()
        }
    }

    // Bearbeiten erst nach erfolgreichem Laden, sonst überschriebe Speichern die Namen des Hosts
    val canSave = !req.isBusy && (create || loaded != null)
    ScreenScaffold(
        title = Tabs.getLabel(Tab.proxy_host_edit), navController = navController, mainPadding = mainPadding,
        actions = {
            if (!create) IconButton(onClick = { confirmDelete = true }, enabled = !req.isBusy && loaded != null) {
                Icon(painterResource(R.drawable.delete_24px), contentDescription = stringResource(R.string.net_delete))
            }
            IconButton(onClick = { save() }, enabled = canSave) {
                Icon(painterResource(R.drawable.save_24px), contentDescription = if (create) stringResource(R.string.net_px_create) else stringResource(R.string.net_save))
            }
        }
    ) {
        Column(
            modifier = Modifier.verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            val l = loaded
            if (!create && l != null) {
                // Kopf wie in der Liste: gespeicherter Stand mit Erreichbarkeit, SSL und CDN64
                ListGroup { ProxyHostRow(l, cdnName, emptyList(), null) }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    val on = l.enabled != false
                    ActionTile(
                        if (on) R.drawable.pause_24px else R.drawable.play_arrow_24px, if (on) stringResource(R.string.net_disable) else stringResource(R.string.net_enable),
                        { run(if (on) ctx.getString(R.string.net_px_disabling) else ctx.getString(R.string.net_px_enabling)) { loaded = if (on) it.proxy.hosts.disable(hostId!!) else it.proxy.hosts.enable(hostId!!) } },
                        Modifier.weight(1f), enabled = !req.isBusy
                    )
                    val inCdn = cdnName != null
                    ActionTile(
                        if (inCdn) R.drawable.cloud_off_24px else R.drawable.cloud_24px, if (inCdn) stringResource(R.string.net_px_disable_cdn) else stringResource(R.string.net_px_enable_cdn),
                        {
                            // Einschalten fragt erst den Modus ab
                            if (!inCdn) showMode = true
                            else run(ctx.getString(R.string.net_px_disabling_cdn)) { node ->
                                node.proxy.hosts.disableOnline(hostId!!)
                                cdnName = node.proxy.online().names.firstOrNull { it.hostId == hostId }
                            }
                        },
                        Modifier.weight(1f), enabled = !req.isBusy
                    )
                }
            }
            FormSection(stringResource(R.string.net_px_sec_host)) {
                if (create) FormDropdown(stringResource(R.string.net_px_type), kind, listOf(ProxyHostKind.PROXY, ProxyHostKind.REDIRECT), { if (it == ProxyHostKind.PROXY) ctx.getString(R.string.net_px_type_proxy) else ctx.getString(R.string.net_px_type_redirect) }, { kind = it })
                FormTextField(stringResource(R.string.net_px_domain_names), names, { names = it; error = null }, singleLine = false, minLines = 2, supporting = stringResource(R.string.net_px_one_per_line))
                if (create) FormSwitchRow(stringResource(R.string.net_px_enabled), enabled, { enabled = it })
            }
            if (isProxy) FormSection(stringResource(R.string.net_map_target)) {
                FormDropdown(stringResource(R.string.net_px_scheme), scheme, ProxyScheme.entries, { it.value }, { scheme = it })
                FormTextField(stringResource(R.string.net_px_target_host), host, { host = it; error = null }, placeholder = "192.168.1.10")
                FormTextField(stringResource(R.string.net_px_target_port), port, { port = it; error = null }, keyboardType = KeyboardType.Number)
            }
            if (isRedirect) FormSection(stringResource(R.string.net_px_sec_redirect)) {
                FormTextField(stringResource(R.string.net_px_redirect_target), redirectTarget, { redirectTarget = it; error = null }, placeholder = "example.com/path", supporting = "domain[:port][/path]")
                FormDropdown(stringResource(R.string.net_px_redirect_scheme), redirectScheme, RedirectScheme.entries, { it.value }, { redirectScheme = it })
                FormDropdown(stringResource(R.string.net_px_redirect_code), redirectCode, listOf(300, 301, 302, 303, 307, 308), { it.toString() }, { redirectCode = it })
                FormSwitchRow(stringResource(R.string.net_px_preserve_path), preservePath, { preservePath = it })
            }
            if (editable) FormSection(stringResource(R.string.net_px_sec_options)) {
                FormSwitchRow(stringResource(R.string.net_px_force_https), forceSsl, { forceSsl = it })
                if (isProxy) {
                    FormSwitchRow(stringResource(R.string.net_px_websockets), websockets, { websockets = it })
                    FormSwitchRow(stringResource(R.string.net_px_block_exploits), blockExploits, { blockExploits = it })
                    FormSwitchRow(stringResource(R.string.net_px_cache_assets), cacheAssets, { cacheAssets = it })
                }
            }
            if (editable) {
                FormAccordion(stringResource(R.string.net_px_advanced), advanced, { advanced = !advanced }) {
                    FormSwitchRow("HTTP/2", http2, { http2 = it })
                    FormSwitchRow("HTTP/3", http3, { http3 = it })
                    FormSwitchRow("HSTS", hsts, { hsts = it })
                    if (hsts) FormSwitchRow(stringResource(R.string.net_px_hsts_sub), hstsSub, { hstsSub = it })
                    FormDropdown(
                        stringResource(R.string.net_px_min_tls), minTls,
                        // null wird beim Speichern weggelassen und ließe einen gesetzten Wert unverändert: dann kein "Default"
                        (if (loaded?.minTls == null) listOf(null) else emptyList()) + MinTlsVersion.entries,
                        { it?.value ?: ctx.getString(R.string.net_px_default) }, { minTls = it }
                    )
                    if (isProxy) FormSwitchRow(stringResource(R.string.net_px_verify), verifyTarget, { verifyTarget = it }, supporting = stringResource(R.string.net_px_https_targets))
                    FormDropdown(
                        stringResource(R.string.net_px_access_list), accessListId, listOf(0L) + accessLists.keys.filter { it != 0L },
                        { accessLists[it] ?: if (it == 0L) ctx.getString(R.string.net_px_none_public) else "#$it" }, { accessListId = it }
                    )
                    FormDropdown(
                        stringResource(R.string.net_px_certificate), certId, listOf(0L, -1L) + certs.keys.filter { it > 0 },
                        { certs[it] ?: when (it) { 0L -> ctx.getString(R.string.net_px_cert_auto); -1L -> ctx.getString(R.string.net_px_cert_none); else -> "#$it" } }, { certId = it }
                    )
                }
            }
            error?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium) }
        }
    }

    if (showMode) {
        CdnModeSheet(
            hostLabel = names.lines().firstOrNull(),
            onConfirm = { mode, hc ->
                showMode = false
                run(ctx.getString(R.string.net_cdn_enabling)) { node ->
                    node.enableCdn64(hostId!!, mode, hc)?.let { req.message("CDN64", it, R.drawable.error_24px) }
                    cdnName = node.proxy.online().names.firstOrNull { it.hostId == hostId }
                }
            },
            onDismiss = { showMode = false }
        )
    }
    if (confirmDelete) {
        ConfirmDialog(
            title = stringResource(R.string.net_px_delete_title),
            text = stringResource(R.string.net_px_delete_text, names.lines().firstOrNull().orEmpty()),
            confirmLabel = stringResource(R.string.net_delete),
            destructive = true,
            onConfirm = {
                confirmDelete = false
                run(ctx.getString(R.string.net_px_deleting)) {
                    it.proxy.hosts.delete(hostId!!)
                    navController.popBackStack()
                }
            },
            onDismiss = { confirmDelete = false }
        )
    }
    RequestStateHost(req)
}
