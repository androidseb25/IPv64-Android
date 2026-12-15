package de.rpicloud.ipv64net.main.views.security

import de.rpicloud.ipv64net.R
import androidx.compose.ui.res.stringResource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.padding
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
import androidx.compose.ui.unit.dp
import androidx.navigation.NavHostController
import de.rpicloud.ipv64net.helper.formatRelative
import de.rpicloud.ipv64net.main.views.common.EmptyState
import de.rpicloud.ipv64net.main.views.common.ListGroup
import de.rpicloud.ipv64net.main.views.common.RefreshableList
import de.rpicloud.ipv64net.main.views.common.RequestStateHost
import de.rpicloud.ipv64net.main.views.common.ScreenScaffold
import de.rpicloud.ipv64net.main.views.common.SectionHeader
import de.rpicloud.ipv64net.main.views.common.rememberRequestState
import de.rpicloud.ipv64net.main.views.common.InfoItem
import de.rpicloud.ipv64net.main.views.common.InfoRows
import de.rpicloud.ipv64net.main.views.common.FormSection
import de.rpicloud.ipv64net.models.Tab
import de.rpicloud.ipv64net.models.Tabs
import de.rpicloud.ipv64net.ui.theme.chartPalette
import de.sr.ipv64.model.ThreatStats
import de.sr.ipv64.model.ThreatStatsEntry

/** Öffentliche Honeypot64-Statistik. Eine Anfrage (gecacht, 10 min); Pull-to-Refresh lädt neu. */
@Composable
fun ThreatStatsView(navController: NavHostController, mainPadding: PaddingValues) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val req = rememberRequestState()
    var stats by remember { mutableStateOf<ThreatStats?>(null) }
    var refreshing by remember { mutableStateOf(false) }

    fun load(force: Boolean = false, pull: Boolean = false) {
        if (pull) refreshing = true
        // Ohne Spinner, wenn der Wert schon im Cache liegt
        val quiet = pull || (!force && ThreatStatsCache.peek(ctx) != null)
        req.launch(
            scope,
            spinner = if (quiet) null else ctx.getString(R.string.mon_loading),
            retry = { load(true) },
            onFinally = { refreshing = false }
        ) {
            stats = ThreatStatsCache.get(ctx, force) { it.threat.stats() }
        }
    }

    LaunchedEffect(Unit) { load() }

    ScreenScaffold(Tabs.getLabel(Tab.threat_stats), navController, mainPadding) {
        RefreshableList(
            refreshing = refreshing,
            onRefresh = { load(force = true, pull = true) },
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            val s = stats
            if (s == null) {
                item(key = "empty") { EmptyState(stringResource(if (req.isBusy) R.string.mon_loading else R.string.mon_ts_none)) }
            } else {
                statsContent(s)
            }
        }
    }
    RequestStateHost(req)
}

@Composable
private fun List<ThreatStatsEntry>.toRows(): List<RankRow> = mapNotNull { e ->
    val label = e.value?.takeIf { it.isNotEmpty() } ?: return@mapNotNull null
    val detail = listOfNotNull(
        e.events?.let { stringResource(R.string.mon_ts_attempts, it.formatCount()) },
        e.accounts?.let { stringResource(R.string.mon_ts_acc, it) }
    ).joinToString(" · ")
    RankRow(label, e.events ?: 0L, detail.ifEmpty { null })
}

/** Auch von HoneypotView genutzt; dort zeigt der Live-Block schon die Kennzahlen (withOverview = false). */
internal fun androidx.compose.foundation.lazy.LazyListScope.statsContent(s: ThreatStats, withOverview: Boolean = true) {
    if (withOverview) item(key = "overview") {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            SectionHeader(stringResource(R.string.mon_ts_network), Modifier.padding(start = 4.dp))
            StatTiles(
                listOf(
                    stringResource(R.string.mon_ts_sensors_online) to "${(s.sensors?.online ?: 0L).formatCount()} / ${(s.sensors?.active7d ?: 0L).formatCount()}",
                    stringResource(R.string.mon_ts_attacks24) to (s.attacks24h?.events ?: 0L).formatCount(),
                    stringResource(R.string.mon_ts_ips24) to (s.attacks24h?.sources ?: 0L).formatCount(),
                    stringResource(R.string.mon_ts_active) to (s.threshold?.activeAccounts7d ?: 0L).formatCount()
                )
            )
            s.generatedAt?.let {
                Text(
                    stringResource(R.string.mon_ts_updated, it.formatRelative()),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(start = 4.dp)
                )
            }
        }
    }

    if (s.timeline.isNotEmpty()) {
        item(key = "timeline") {
            FormSection(title = stringResource(R.string.mon_ts_per_day)) {
                SimpleBarChart(
                    values = s.timeline.map { it.events ?: 0L },
                    firstLabel = shortDay(s.timeline.first().day),
                    lastLabel = shortDay(s.timeline.last().day),
                    color = chartPalette().categorical(0),
                    labels = s.timeline.map { shortDay(it.day) }
                )
            }
        }
    }

    item(key = "ports") {
        RankingCard(
            stringResource(R.string.mon_ts_ports),
            s.topPorts.map { RankRow("${it.service ?: "–"} · ${it.port ?: "–"}", it.events ?: 0L) }
        )
    }
    item(key = "kinds") {
        RankingCard(
            stringResource(R.string.mon_ts_kinds),
            s.topKinds.map { RankRow(it.kind ?: "–", it.events ?: 0L) }
        )
    }

    val top = s.top
    if (top != null) {
        item(key = "countries") {
            RankingCard(
                stringResource(R.string.mon_ts_origin),
                top.countries.map {
                    RankRow(it.country?.countryFlag() ?: "–", it.ips ?: 0L, stringResource(R.string.mon_ts_ips, (it.ips ?: 0L).formatCount()))
                }
            )
        }
        item(key = "rank_header") {
            SectionHeader(stringResource(R.string.mon_ts_top10, s.windowDays ?: 30))
        }
        item(key = "usernames") { RankingCard(stringResource(R.string.mon_ts_users), top.usernames.toRows(), monospace = true) }
        item(key = "passwords") { RankingCard(stringResource(R.string.mon_ts_pwds), top.passwords.toRows(), monospace = true) }
        item(key = "paths") { RankingCard(stringResource(R.string.mon_ts_paths), top.paths.toRows(), monospace = true) }
        item(key = "user_agents") { RankingCard(stringResource(R.string.mon_ts_agents), top.userAgents.toRows()) }
        item(key = "fingerprints") { RankingCard(stringResource(R.string.mon_ts_fp), top.fingerprints.toRows(), monospace = true) }
    }

    if (s.lists.isNotEmpty()) {
        item(key = "lists") {
            ListGroup(stringResource(R.string.mon_ts_sizes)) {
                InfoRows(s.lists.entries.sortedBy { it.key }.map { (name, size) -> InfoItem(prettyKey(name), size.formatCount()) })
            }
        }
    }

    val hasNotes = s.threshold?.accounts != null || !s.info.isNullOrBlank() || !s.license.isNullOrBlank()
    if (hasNotes) {
        item(key = "notes") {
            val notes = listOfNotNull(
                s.threshold?.accounts?.let { stringResource(R.string.mon_ts_need, it) },
                s.info?.takeIf { it.isNotBlank() },
                s.license?.takeIf { it.isNotBlank() }?.let { stringResource(R.string.mon_ts_license, it) }
            )
            Column(verticalArrangement = Arrangement.spacedBy(4.dp), modifier = Modifier.padding(horizontal = 4.dp)) {
                notes.forEach {
                    Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}
