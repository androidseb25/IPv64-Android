package de.rpicloud.ipv64net.main.views.network

import androidx.compose.ui.res.stringResource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import androidx.navigation.NavHostController
import de.rpicloud.ipv64net.R
import de.rpicloud.ipv64net.helper.NavKeys
import de.rpicloud.ipv64net.helper.rememberNavArg
import de.rpicloud.ipv64net.main.views.common.EmptyState
import de.rpicloud.ipv64net.main.views.common.FilterChipRow
import de.rpicloud.ipv64net.main.views.common.GroupText
import de.rpicloud.ipv64net.main.views.common.ListRow
import de.rpicloud.ipv64net.main.views.common.RequestStateHost
import de.rpicloud.ipv64net.main.views.common.ScreenScaffold
import de.rpicloud.ipv64net.main.views.common.SearchField
import de.rpicloud.ipv64net.main.views.common.StatusChip
import de.rpicloud.ipv64net.main.views.common.rememberRequestState
import de.rpicloud.ipv64net.models.Tab
import de.rpicloud.ipv64net.models.Tabs
import de.sr.ipv64.IPv64Exception
import de.sr.ipv64.node64.model.DNS64LogRow
import de.sr.ipv64.node64.model.DNS64LogStatus
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private const val LOG_REFRESH_MS = 3_000L
private const val LOG_LIMIT = 100
private val LOG_FILTERS = listOf(R.string.net_log_all to null, R.string.net_log_blocked to DNS64LogStatus.BLOCKED, R.string.net_log_allowed to DNS64LogStatus.ALLOWED)

/** Live-Abfrageprotokoll einer direkt verbundenen Node (Node-ID per Nav-Argument). */
@Composable
fun NodeDnsLogView(navController: NavHostController, mainPadding: PaddingValues) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val req = rememberRequestState()
    val id = navController.rememberNavArg<String>(NavKeys.SELECTED_NODE_ID)
    var config by remember { mutableStateOf<Pair<String, String>?>(null) }
    var rows by remember { mutableStateOf<List<DNS64LogRow>>(emptyList()) }
    var error by remember { mutableStateOf<String?>(null) }
    var live by rememberSaveable { mutableStateOf(true) }
    var filter by rememberSaveable { mutableStateOf(0) }
    var query by rememberSaveable { mutableStateOf("") }
    var ruleRow by remember { mutableStateOf<DNS64LogRow?>(null) }
    val time = remember { localeFormat("jmmss") }

    LaunchedEffect(id) { config = id?.let { LocalNodeStore.get(ctx, it) } }

    // Abfrage nur solange RESUMED; Filter-/Suchänderung startet die Schleife neu (Suche mit kurzer Verzögerung)
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(lifecycle, config, live, filter, query) {
        val (url, key) = config ?: return@LaunchedEffect
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            if (query.isNotEmpty()) delay(300)
            do {
                try {
                    rows = localNodeClient(url, key).dns64.log(status = LOG_FILTERS[filter].second, q = query.trim().ifEmpty { null }, limit = LOG_LIMIT).rows
                    error = null
                } catch (e: IPv64Exception) {
                    error = localNodeError(e).let { "${it.first}: ${it.second}" }
                }
                if (live) delay(LOG_REFRESH_MS)
            } while (live)
        }
    }

    ScreenScaffold(
        title = Tabs.getLabel(Tab.node_dns_log),
        navController = navController,
        mainPadding = mainPadding,
        actions = {
            IconButton(onClick = { live = !live }) {
                Icon(painterResource(if (live) R.drawable.pause_24px else R.drawable.play_arrow_24px), contentDescription = if (live) stringResource(R.string.net_log_pause_live) else stringResource(R.string.net_log_resume_live))
            }
        }
    ) {
        if (config == null) return@ScreenScaffold EmptyState(stringResource(R.string.net_no_direct))
        Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Column(Modifier.padding(start = 16.dp, end = 16.dp, top = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                SearchField(query, { query = it }, stringResource(R.string.net_log_search))
                FilterChipRow(LOG_FILTERS.indices.toList(), filter, { ctx.getString(LOG_FILTERS[it].first) }, { filter = it })
            }
            error?.let { GroupText(it, Modifier.padding(horizontal = 16.dp), error = true) }
            if (rows.isEmpty() && error == null) GroupText(stringResource(R.string.net_log_none), Modifier.padding(horizontal = 16.dp))
            LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                // Ohne Key: identische Anfragen in derselben Millisekunde ergäben doppelte Keys (Absturz)
                items(rows) { r ->
                    val (color, label) = when (r.status) {
                        "blocked" -> R.color.ipv64_red to stringResource(R.string.net_log_blocked)
                        "error" -> R.color.ipv64_orange to stringResource(R.string.net_log_error)
                        "allowed" -> R.color.ipv64_green to stringResource(R.string.net_log_allowed)
                        "cached" -> R.color.ipv64_green to stringResource(R.string.net_log_cached)
                        else -> R.color.ipv64_gray to (r.status ?: "–").replaceFirstChar { it.uppercase() }
                    }
                    val canSetRule = !r.domain.isNullOrBlank() && r.status in setOf("blocked", "allowed", "cached")
                    Surface(shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surfaceContainer) {
                        ListRow(
                            title = r.domain ?: "–",
                            subtitle = buildString {
                                append(r.t?.let { time.format(Date(it)) } ?: "–")
                                append(" · ").append(r.clientName?.takeIf { it.isNotBlank() } ?: r.client ?: "–")
                                r.qtype?.let { append(" · ").append(it) }
                                if (r.upstream != null || r.ms != null) append("\n").append(r.upstream ?: "").append(r.ms?.let { " ${"%.0f".format(Locale.US, it)} ms" } ?: "")
                                r.reason?.takeIf { it.isNotBlank() && r.status == "blocked" }?.let { append("\n").append(it) }
                            },
                            subtitleMaxLines = 4,
                            showChevron = false,
                            trailing = { StatusChip(label, colorResource(color)) },
                            onClick = if (canSetRule && !req.isBusy) ({ ruleRow = r }) else null
                        )
                    }
                }
            }
        }
    }

    ruleRow?.let { r ->
        val allow = r.status == "blocked"
        val reason = r.reason?.takeIf { it.isNotBlank() }?.let { stringResource(R.string.net_log_blocked_by, it) }.orEmpty()
        AlertDialog(
            onDismissRequest = { ruleRow = null },
            title = { Text(r.domain ?: "") },
            text = { Text((if (allow) stringResource(R.string.net_log_blocked_prefix, reason) else "") + (if (allow) stringResource(R.string.net_log_allow_q) else stringResource(R.string.net_log_block_q))) },
            confirmButton = {
                TextButton(onClick = {
                    val (url, key) = config ?: return@TextButton
                    val d = r.domain ?: return@TextButton
                    ruleRow = null
                    req.launch(
                        scope,
                        spinner = ctx.getString(R.string.net_dns_updating),
                        onError = { e -> localNodeError(e).let { req.message(it.first, it.second) }; true }
                    ) {
                        val dns = localNodeClient(url, key).dns64
                        if (allow) dns.allow(d) else dns.deny(d)
                    }
                }) { Text(if (allow) stringResource(R.string.net_log_allow_domain) else stringResource(R.string.net_log_block_domain)) }
            },
            dismissButton = { TextButton(onClick = { ruleRow = null }) { Text(stringResource(R.string.net_cancel)) } }
        )
    }
    RequestStateHost(req)
}
