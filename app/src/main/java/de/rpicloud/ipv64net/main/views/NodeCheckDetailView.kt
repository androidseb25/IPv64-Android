package de.rpicloud.ipv64net.main.views

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.ui.res.stringResource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import de.rpicloud.ipv64net.main.views.common.ActionTile
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableIntStateOf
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
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.navigation.NavHostController
import de.rpicloud.ipv64net.R
import de.rpicloud.ipv64net.helper.NavKeys
import de.rpicloud.ipv64net.helper.formatDuration
import de.rpicloud.ipv64net.helper.formatGermanTime
import de.rpicloud.ipv64net.helper.realOrNull
import de.rpicloud.ipv64net.helper.formatLatency
import de.rpicloud.ipv64net.helper.formatPercent
import de.rpicloud.ipv64net.helper.formatRelative
import de.rpicloud.ipv64net.helper.navigateWithArgs
import de.rpicloud.ipv64net.helper.rememberNavArg
import de.rpicloud.ipv64net.main.views.common.ConfirmDialog
import de.rpicloud.ipv64net.main.views.common.ExpandableListGroup
import de.rpicloud.ipv64net.main.views.common.FilterChipRow
import de.rpicloud.ipv64net.main.views.common.GroupDivider
import de.rpicloud.ipv64net.main.views.common.GroupText
import de.rpicloud.ipv64net.main.views.common.InfoItem
import de.rpicloud.ipv64net.main.views.common.InfoRow
import de.rpicloud.ipv64net.main.views.common.InfoRows
import de.rpicloud.ipv64net.main.views.common.ListGroup
import de.rpicloud.ipv64net.main.views.common.ListRow
import de.rpicloud.ipv64net.main.views.common.RequestStateHost
import de.rpicloud.ipv64net.main.views.common.ScreenScaffold
import de.rpicloud.ipv64net.main.views.common.StatusChip
import de.rpicloud.ipv64net.main.views.common.rememberRequestState
import de.rpicloud.ipv64net.main.views.common.spacedItem
import de.rpicloud.ipv64net.main.views.network.LocalNodeStore
import de.rpicloud.ipv64net.main.views.network.localNodeClient
import de.rpicloud.ipv64net.main.views.network.localNodeError
import de.rpicloud.ipv64net.models.Hc2StateUi
import de.rpicloud.ipv64net.models.Tab
import de.sr.ipv64.IPv64Exception
import de.sr.ipv64.node64.model.Check
import de.sr.ipv64.node64.model.Event
import de.sr.ipv64.node64.model.Incident
import de.sr.ipv64.node64.model.Measurement
import de.sr.ipv64.node64.model.MeasurementStatus
import de.sr.ipv64.node64.model.Stats
import de.sr.ipv64.node64.model.StatsRange

// Detailansicht eines Checks, der auf einer direkt verbundenen Node läuft (lokale Node-API)
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun NodeCheckDetailView(navController: NavHostController, mainPadding: PaddingValues) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val req = rememberRequestState()
    val nodeId = navController.rememberNavArg<String>(NavKeys.SELECTED_NODE_ID)
    val token = navController.rememberNavArg<String>(NavKeys.NODE_CHECK_TOKEN)
    val client = remember(nodeId) { nodeId?.let { id -> LocalNodeStore.get(ctx, id)?.let { (u, k) -> localNodeClient(u, k) } } }

    var chk by remember { mutableStateOf<Check?>(null) }
    var nodeError by remember { mutableStateOf<String?>(null) }
    var events by remember { mutableStateOf<List<Event>>(emptyList()) }
    var eventsError by remember { mutableStateOf<String?>(null) }
    var measurements by remember { mutableStateOf<List<Measurement>>(emptyList()) }
    var incidents by remember { mutableStateOf<List<Incident>>(emptyList()) }
    var incidentsError by remember { mutableStateOf<String?>(null) }
    var range by rememberSaveable { mutableStateOf(StatsRange.HOURS_24) }
    var statusExpanded by rememberSaveable { mutableStateOf(true) }
    var statsExpanded by rememberSaveable { mutableStateOf(false) }
    var incidentsExpanded by rememberSaveable { mutableStateOf(false) }
    var eventsExpanded by rememberSaveable { mutableStateOf(false) }
    val statsCache = remember { mutableStateMapOf<StatsRange, Stats>() }
    // Zählt jedes Neuladen hoch, damit die geleerte Statistik erneut geholt wird
    var statsGen by remember { mutableIntStateOf(0) }
    var statsError by remember { mutableStateOf<String?>(null) }
    var statsLoading by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }

    // Ein fehlschlagender Abschnitt zeigt seinen Fehler inline und bricht die anderen nicht ab
    suspend fun <T> section(onError: (String?) -> Unit, block: suspend () -> T): T? = try {
        block().also { onError(null) }
    } catch (e: IPv64Exception) {
        onError(localNodeError(e).second); null
    }

    fun load() {
        val tk = token
        if (client == null || tk == null) {
            nodeError = ctx.getString(R.string.dom_nc_no_local_access)
            return
        }
        statsCache.clear()
        statsGen++
        req.launch(scope, onError = { e -> chk = null; nodeError = localNodeError(e).second; true }) {
            chk = client.checks.get(tk)
            nodeError = null
            events = section({ eventsError = it }) { client.checks.events(tk, limit = 50) } ?: events
            incidents = section({ incidentsError = it }) { client.checks.incidents(tk, limit = 20) } ?: incidents
            measurements = runCatching { client.checks.measurements(tk, limit = 100) }.getOrDefault(emptyList())
        }
    }

    // Aktion mit Fehlerdialog (lokale Fehlertexte) und anschließendem Neuladen
    fun act(spinner: String, block: suspend () -> Unit) {
        req.launch(scope, spinner = spinner, onError = { e ->
            localNodeError(e).let { req.message(it.first, it.second, R.drawable.warning_24px) }; true
        }) {
            block()
            load()
        }
    }

    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { load() }

    // Statistik je Zeitraum nur einmal laden
    LaunchedEffect(statsExpanded, range, chk?.token, statsGen) {
        if (!statsExpanded) return@LaunchedEffect
        val tk = chk?.token ?: return@LaunchedEffect
        if (client == null || statsCache.containsKey(range)) { statsError = null; return@LaunchedEffect }
        statsLoading = true
        try {
            val requestedRange = range
            section({ statsError = it }) { client.checks.stats(tk, requestedRange) }?.let {
                statsCache[requestedRange] = it
            }
        } finally {
            statsLoading = false
        }
    }

    ScreenScaffold(
        title = chk?.name ?: stringResource(R.string.dom_hc_title), navController = navController, mainPadding = mainPadding,
        actions = {
            IconButton(onClick = { load() }) {
                Icon(painterResource(R.drawable.refresh_24px), contentDescription = stringResource(R.string.dom_refresh))
            }
            // Typen, die das Package nicht kennt (type == null), ließen sich nicht speichern
            IconButton(enabled = chk?.type != null, onClick = {
                navController.navigateWithArgs(Tab.node_check_edit, NavKeys.SELECTED_NODE_ID to nodeId, NavKeys.NODE_CHECK_TOKEN to token)
            }) { Icon(painterResource(R.drawable.edit_24px), contentDescription = stringResource(R.string.dom_edit)) }
            IconButton(enabled = chk != null, onClick = { confirmDelete = true }) {
                Icon(painterResource(R.drawable.delete_24px), contentDescription = stringResource(R.string.dom_delete))
            }
        }
    ) {
        val d = chk
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(0.dp)) {
            if (nodeError != null) {
                spacedItem {
                    ListGroup {
                        GroupText(nodeError.orEmpty(), error = true)
                        GroupText(stringResource(R.string.dom_hc_check_connection))
                    }
                }
            }
            if (d != null) {
                val tk = d.token.orEmpty()
                val st = d.state
                val ui = Hc2StateUi.from(st?.state?.value, d.paused)
                spacedItem {
                    ListGroup {
                        ListRow(
                            title = listOfNotNull(d.type?.value?.uppercase(), d.target?.takeIf { it.isNotBlank() }).joinToString(" · ").ifEmpty { "–" },
                            trailing = { StatusChip(ui.label, colorResource(ui.color)) }
                        )
                    }
                }
                spacedItem {
                    ExpandableListGroup(stringResource(R.string.dom_hc_status), statusExpanded, { statusExpanded = !statusExpanded }) {
                        val rows = listOf(
                            InfoItem(stringResource(R.string.dom_hc_since), st?.since?.realOrNull()?.formatGermanTime()),
                            InfoItem(stringResource(R.string.dom_hc_last_check), st?.lastCheckAt?.let { "${it.formatGermanTime()} (${it.formatRelative()})" }),
                            InfoItem(stringResource(R.string.dom_hc_last_status), st?.lastStatus),
                            InfoItem(stringResource(R.string.dom_hc_latency), st?.lastLatencyMs?.formatLatency()),
                            InfoItem(stringResource(R.string.dom_hc_reason), st?.lastReason),
                            InfoItem(stringResource(R.string.dom_hc_message), st?.lastMessage),
                            InfoItem(stringResource(R.string.dom_hc_down_since), st?.downSince?.realOrNull()?.formatGermanTime(), valueColor = MaterialTheme.colorScheme.error),
                            InfoItem(stringResource(R.string.dom_hc_f_interval), d.intervalSeconds?.let { "$it s" }),
                            InfoItem(stringResource(R.string.dom_hc_f_description), d.description)
                        ).filter { !it.value.isNullOrBlank() }
                        if (rows.isEmpty()) GroupText(stringResource(R.string.dom_hc_no_status)) else InfoRows(rows)
                    }
                }
                spacedItem {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        ActionTile(
                            if (d.paused == true) R.drawable.play_arrow_24px else R.drawable.pause_24px,
                            if (d.paused == true) stringResource(R.string.dom_hc_resume) else stringResource(R.string.dom_hc_pause),
                            {
                                act(ctx.getString(if (d.paused == true) R.string.dom_nc_resuming else R.string.dom_nc_pausing)) {
                                    if (d.paused == true) client?.checks?.resume(tk) else client?.checks?.pause(tk)
                                }
                            }, Modifier.weight(1f)
                        )
                        ActionTile(R.drawable.refresh_24px, stringResource(R.string.dom_hc_run_now), { act(ctx.getString(R.string.dom_nc_running)) { client?.checks?.run(tk) } }, Modifier.weight(1f))
                    }
                }
                if (measurements.isNotEmpty()) {
                    spacedItem {
                        ListGroup(stringResource(R.string.dom_hc_recent_checks)) {
                            Box(Modifier.padding(16.dp)) {
                                StatusPillsBar(measurements.map { it.stateUi() }, stringResource(R.string.dom_hc_checks_noun))
                            }
                        }
                    }
                }
                spacedItem {
                    ExpandableListGroup(stringResource(R.string.dom_hc_statistics), statsExpanded, { statsExpanded = !statsExpanded }) {
                        Column(Modifier.padding(16.dp).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            FilterChipRow(options = StatsRange.entries, selected = range, label = { it.chipLabel() }, onSelect = { range = it })
                            val s = statsCache[range]
                            when {
                                statsError != null -> Text(statsError.orEmpty(), color = MaterialTheme.colorScheme.error)
                                statsLoading && s == null -> Text(stringResource(R.string.dom_loading), color = MaterialTheme.colorScheme.onSurfaceVariant)
                                s == null -> Text(stringResource(R.string.dom_hc_no_data), color = MaterialTheme.colorScheme.onSurfaceVariant)
                                else -> {
                                    InfoRow(stringResource(R.string.dom_nc_uptime), s.upPercent.formatPercent())
                                    InfoRow(stringResource(R.string.dom_hc_measurements), s.count?.toString() ?: "–")
                                    InfoRow(stringResource(R.string.dom_nc_response_time), stringResource(R.string.dom_nc_response_value, s.minMs.formatLatency(), s.avgMs.formatLatency(), s.maxMs.formatLatency()))
                                }
                            }
                        }
                    }
                }
                spacedItem {
                    ExpandableListGroup(stringResource(R.string.dom_hc_incidents), incidentsExpanded, { incidentsExpanded = !incidentsExpanded }) {
                        when {
                            incidentsError != null -> GroupText(incidentsError.orEmpty(), error = true)
                            incidents.isEmpty() -> ListRow(stringResource(R.string.dom_hc_no_incidents))
                            else -> incidents.forEachIndexed { i, inc ->
                                if (i > 0) GroupDivider()
                                NodeIncidentRow(inc)
                            }
                        }
                    }
                }
                spacedItem {
                    ExpandableListGroup(stringResource(R.string.dom_hc_events), eventsExpanded, { eventsExpanded = !eventsExpanded }) {
                        when {
                            eventsError != null -> GroupText(eventsError.orEmpty(), error = true)
                            events.isEmpty() -> ListRow(stringResource(R.string.dom_hc_no_events))
                            else -> events.forEachIndexed { i, event ->
                                if (i > 0) GroupDivider()
                                NodeEventRow(event)
                            }
                        }
                    }
                }
            }
        }
    }

    if (confirmDelete) {
        ConfirmDialog(
            title = stringResource(R.string.dom_nc_delete_q), text = stringResource(R.string.dom_nc_delete_text, chk?.name.orEmpty()),
            confirmLabel = stringResource(R.string.dom_delete), destructive = true,
            onDismiss = { confirmDelete = false },
            onConfirm = {
                confirmDelete = false
                val tk = token ?: return@ConfirmDialog
                req.launch(scope, spinner = ctx.getString(R.string.dom_deleting), onError = { e ->
                    localNodeError(e).let { req.message(it.first, it.second, R.drawable.warning_24px) }; true
                }) {
                    client?.checks?.delete(tk)
                    navController.popBackStack()
                }
            }
        )
    }

    RequestStateHost(req)
}

private fun StatsRange.chipLabel() = when (this) {
    StatsRange.HOUR_1 -> "1 h"
    StatsRange.HOURS_24 -> "24 h"
    StatsRange.DAYS_7 -> "7 d"
    StatsRange.DAYS_30 -> "30 d"
    StatsRange.YEAR_1 -> "1 y"
}

private fun Measurement.stateUi() = when (status) {
    MeasurementStatus.UP -> Hc2StateUi.UP
    MeasurementStatus.DOWN -> Hc2StateUi.DOWN
    else -> Hc2StateUi.UNKNOWN
}

// Zustand eines Events: Art zuerst, sonst to-Zustand (wie bei den Account-Checks)
private fun Event.stateUi() = when (kind?.lowercase()) {
    "down", "reminder" -> Hc2StateUi.DOWN
    "up", "degraded_end", "flapping_end" -> Hc2StateUi.UP
    "degraded" -> Hc2StateUi.DEGRADED
    "flapping_start" -> Hc2StateUi.FLAPPING
    else -> Hc2StateUi.from(to)
}

@Composable
private fun NodeEventRow(ev: Event) {
    val state = ev.stateUi()
    val kind = ev.kind.orEmpty().replace('_', ' ').replaceFirstChar { it.uppercase() }.ifBlank { state.label }
    val lines = listOfNotNull(
        if (!ev.from.isNullOrBlank() || !ev.to.isNullOrBlank()) "${ev.from.orEmpty().ifBlank { "–" }} → ${ev.to.orEmpty().ifBlank { "–" }}" else null,
        listOfNotNull(
            ev.durationSeconds?.let { stringResource(R.string.dom_hc_after, it.formatDuration()) },
            ev.flaps?.takeIf { it > 0 }?.let { stringResource(R.string.dom_hc_flaps, it) },
            stringResource(R.string.dom_hc_silent).takeIf { ev.silent == true }
        ).takeIf { it.isNotEmpty() }?.joinToString(" · "),
        ev.message?.takeIf { it.isNotBlank() } ?: ev.reason?.takeIf { it.isNotBlank() },
        ev.time?.formatGermanTime()
    )
    ListRow(
        title = kind, subtitle = lines.joinToString("\n").ifEmpty { null }, subtitleMaxLines = 6,
        trailing = { StatusChip(state.label, colorResource(state.color)) }, showChevron = false
    )
}

@Composable
private fun NodeIncidentRow(inc: Incident) {
    val open = inc.open == true
    val color = if (open) Hc2StateUi.DOWN.color else Hc2StateUi.UP.color
    val lines = listOfNotNull(
        inc.startedAt?.let { stringResource(R.string.dom_hc_started, it.formatGermanTime()) },
        inc.endedAt?.let { stringResource(R.string.dom_hc_ended, it.formatGermanTime()) },
        inc.message?.takeIf { it.isNotBlank() } ?: inc.reason?.takeIf { it.isNotBlank() }
    )
    ListRow(
        title = if (open) stringResource(R.string.dom_hc_open_incident) else stringResource(R.string.dom_hc_resolved_incident),
        subtitle = lines.joinToString("\n").ifEmpty { null }, subtitleMaxLines = 6,
        trailing = { StatusChip(if (open) stringResource(R.string.dom_hc_open) else stringResource(R.string.dom_hc_resolved), colorResource(color)) }, showChevron = false
    )
}
