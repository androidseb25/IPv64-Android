package de.rpicloud.ipv64net.main.views.network

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.navigation.NavHostController
import de.rpicloud.ipv64net.R
import de.rpicloud.ipv64net.helper.NavKeys
import de.rpicloud.ipv64net.helper.formatRelative
import de.rpicloud.ipv64net.helper.realOrNull
import de.rpicloud.ipv64net.helper.rememberNavArg
import de.rpicloud.ipv64net.main.views.common.EmptyState
import kotlinx.coroutines.Job
import de.rpicloud.ipv64net.main.views.common.FormSection
import de.rpicloud.ipv64net.main.views.common.GroupText
import de.rpicloud.ipv64net.main.views.common.RefreshableList
import de.rpicloud.ipv64net.main.views.common.RequestStateHost
import de.rpicloud.ipv64net.main.views.common.ScreenScaffold
import de.rpicloud.ipv64net.main.views.common.rememberRequestState
import de.rpicloud.ipv64net.main.views.security.StatTiles
import de.rpicloud.ipv64net.main.views.security.formatCount
import de.rpicloud.ipv64net.models.Tab
import de.rpicloud.ipv64net.models.Tabs
import de.sr.ipv64.node64.model.DNS64LogRow
import de.sr.ipv64.node64.model.DNS64LogStatus
import de.sr.ipv64.node64.model.DNS64UpstreamStats
import java.util.Locale

private const val ERROR_LOG_LIMIT = 500

// Log-Zeilen tragen den Upstream als Name, URL oder IP (ggf. mit Port, je nach Node-Version): alles vergleichen
internal fun DNS64LogRow.isFrom(sv: DNS64UpstreamStats): Boolean {
    val u = upstream?.takeIf { it.isNotBlank() } ?: return false
    val host = u.substringBeforeLast(':').removePrefix("[").removeSuffix("]")
    val ips = sv.ips.orEmpty()
    // Host der URL exakt vergleichen, kein Teilstring: "1.1.1.1" darf nicht "1.1.1.10" treffen
    val urlHost = sv.url?.substringAfter("://")?.substringBefore('/')?.let { h ->
        if (h.startsWith("[")) h.substringAfter('[').substringBefore(']') else h.substringBefore(':')
    }
    return u.equals(sv.name, true) || u.equals(sv.url, true) || u.equals(urlHost, true) || host.equals(urlHost, true) ||
        u in ips || host in ips
}

/** Detail eines DNS64-Upstream-Servers: Kennzahlen und letzte Fehler aus dem Abfrageprotokoll (Node-ID + Upstream per Nav-Argument). */
@Composable
fun NodeDnsUpstreamView(navController: NavHostController, mainPadding: PaddingValues) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val req = rememberRequestState()
    val id = navController.rememberNavArg<String>(NavKeys.SELECTED_NODE_ID)
    val key = navController.rememberNavArg<String>(NavKeys.SELECTED_UPSTREAM)
    var config by remember { mutableStateOf<Pair<String, String>?>(null) }
    var server by remember { mutableStateOf<DNS64UpstreamStats?>(null) }
    var errors by remember { mutableStateOf<List<DNS64LogRow>>(emptyList()) }
    var refreshing by remember { mutableStateOf(false) }
    var loaded by remember { mutableStateOf(false) }
    var job by remember { mutableStateOf<Job?>(null) }
    val time = remember { localeFormat("jmmss") }

    fun load(pull: Boolean = false) {
        val (url, k) = config ?: return
        if (key == null) { loaded = true; return }
        // Ein neueres Laden ersetzt ein laufendes, damit keine ältere Antwort gewinnt
        job?.cancel()
        refreshing = pull
        job = req.launch(scope, spinner = if (pull || server != null) null else ctx.getString(R.string.net_loading), onFinally = { refreshing = false; loaded = true }, onError = { e -> localNodeError(e).let { req.message(it.first, it.second) }; true }) {
            val c = localNodeClient(url, k).dns64
            val sv = c.upstreams().servers.firstOrNull { (it.url ?: it.name) == key }
            server = sv
            errors = if (sv == null) emptyList() else c.log(status = DNS64LogStatus.ERROR, limit = ERROR_LOG_LIMIT).rows.filter { it.isFrom(sv) }
        }
    }

    LaunchedEffect(id) {
        config = id?.let { LocalNodeStore.get(ctx, it) }
        load()
    }

    ScreenScaffold(title = server?.let { it.name ?: it.url } ?: Tabs.getLabel(Tab.node_dns_upstream), navController = navController, mainPadding = mainPadding) {
        val sv = server
        when {
            config == null -> EmptyState(stringResource(R.string.net_no_direct))
            else -> RefreshableList(refreshing = refreshing, onRefresh = { load(pull = true) }, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                // Server umbenannt/entfernt oder erstes Laden fehlgeschlagen: Hinweis statt leerer Seite, Ziehen lädt neu
                if (sv == null) {
                    if (loaded) item(key = "gone") { EmptyState(stringResource(R.string.net_no_data)) }
                    return@RefreshableList
                }
                item(key = "kpi") {
                    StatTiles(
                        listOf(
                            stringResource(R.string.net_dns_requests) to (sv.requests ?: 0L).formatCount(),
                            stringResource(R.string.net_dns_errors) to (sv.errors ?: 0L).formatCount(),
                            stringResource(R.string.net_dns_avg_ms) to (sv.avgMs?.let { "%.0f ms".format(Locale.US, it) } ?: "–"),
                            stringResource(R.string.net_dns_wins) to (sv.wins ?: 0L).formatCount()
                        )
                    )
                }
                item(key = "notes") {
                    FormSection(title = null) {
                        sv.url?.let { GroupText(it) }
                        UpstreamNotes(sv)
                    }
                }
                item(key = "errors-title") { FormSection(title = stringResource(R.string.net_dns_recent_errors)) {} }
                if (errors.isEmpty()) item(key = "none") { GroupText(stringResource(R.string.net_dns_no_errors), Modifier.padding(horizontal = 16.dp)) }
                // Chronologie des Protokolls (neueste zuerst) bleibt erhalten
                items(errors.size) { DnsLogRow(errors[it], time) }
                item(key = "footer") { GroupText(stringResource(R.string.net_dns_errors_footer, ERROR_LOG_LIMIT), Modifier.padding(horizontal = 16.dp)) }
            }
        }
    }
    RequestStateHost(req)
}
