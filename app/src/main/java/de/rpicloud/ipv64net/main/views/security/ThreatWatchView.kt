package de.rpicloud.ipv64net.main.views.security

import androidx.compose.ui.res.stringResource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Tab as M3Tab
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.layout.padding
import androidx.navigation.NavHostController
import de.rpicloud.ipv64net.R
import de.rpicloud.ipv64net.helper.IPv64Client
import de.rpicloud.ipv64net.helper.NavKeys
import de.rpicloud.ipv64net.helper.formatGermanTime
import de.rpicloud.ipv64net.helper.formatRelative
import de.rpicloud.ipv64net.helper.ipv64Retrying
import de.rpicloud.ipv64net.helper.navigateWithArgs
import de.rpicloud.ipv64net.main.views.common.ConfirmDialog
import de.rpicloud.ipv64net.main.views.common.EmptyState
import de.rpicloud.ipv64net.main.views.common.FilterChipRow
import de.rpicloud.ipv64net.main.views.common.GroupDivider
import de.rpicloud.ipv64net.main.views.common.ListGroup
import de.rpicloud.ipv64net.main.views.common.ListRow
import de.rpicloud.ipv64net.main.views.common.NotAvailableView
import de.rpicloud.ipv64net.main.views.common.RefreshableList
import de.rpicloud.ipv64net.main.views.common.RequestStateHost
import de.rpicloud.ipv64net.main.views.common.ScreenScaffold
import de.rpicloud.ipv64net.main.views.common.SectionHeader
import de.rpicloud.ipv64net.main.views.common.StatusChip
import de.rpicloud.ipv64net.main.views.common.rememberRequestState
import de.rpicloud.ipv64net.main.views.common.InfoItem
import de.rpicloud.ipv64net.main.views.common.InfoRows
import de.rpicloud.ipv64net.models.Tab
import de.rpicloud.ipv64net.models.Tabs
import de.sr.ipv64.IPv64ApiException
import de.sr.ipv64.model.ThreatWatch
import de.sr.ipv64.model.ThreatWatchAlert
import de.sr.ipv64.model.ThreatWatchNetwork
import kotlin.time.Instant

private const val MAX_ALERT_PAGES = 3
private const val ALERT_PAGE_SIZE = 100

// Auswahl des Zeitraums für Alarme (Tage). Die API liefert die ältesten zuerst; ein Zeitpunkt als Startwert
// begrenzt die Menge, damit die höchstens 3 Seiten die neuesten Alarme des Zeitraums abdecken
private val ALERT_PERIODS = listOf(1 to R.string.mon_tw_24h, 7 to R.string.mon_tw_7d, 30 to R.string.mon_tw_30d)

/**
 * Frühwarnung. Tab "Networks": eine Anfrage (watch()). Tab "Alerts": lazy beim ersten Öffnen, höchstens
 * 3 sequentielle Seiten, neueste zuerst.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ThreatWatchView(navController: NavHostController, mainPadding: PaddingValues) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val req = rememberRequestState()

    var tab by rememberSaveable { mutableIntStateOf(0) }
    var periodDays by rememberSaveable { mutableIntStateOf(7) }
    var watch by remember { mutableStateOf<ThreatWatch?>(null) }
    var alerts by remember { mutableStateOf<List<ThreatWatchAlert>>(emptyList()) }
    var alertsLoaded by remember { mutableStateOf(false) }
    var alertsNote by remember { mutableStateOf<String?>(null) }
    var refreshing by remember { mutableStateOf(false) }

    var cidr by rememberSaveable { mutableStateOf("") }
    var label by rememberSaveable { mutableStateOf("") }
    var cidrError by remember { mutableStateOf<String?>(null) }
    var deleteTarget by remember { mutableStateOf<ThreatWatchNetwork?>(null) }

    fun loadWatch(pull: Boolean = false) {
        if (pull) refreshing = true
        req.launch(
            scope,
            spinner = if (pull) null else ctx.getString(R.string.mon_loading),
            retry = { loadWatch(true) },
            planGate = true,
            onFinally = { refreshing = false }
        ) {
            val client = IPv64Client.get(ctx)
            watch = ipv64Retrying { client.threat.watch() }
        }
    }

    fun loadAlerts(pull: Boolean = false) {
        if (pull) refreshing = true
        val days = periodDays
        req.launch(
            scope,
            spinner = if (pull) null else ctx.getString(R.string.mon_tw_loading_alerts),
            retry = { loadAlerts(true) },
            onFinally = { refreshing = false }
        ) {
            val client = IPv64Client.get(ctx)
            val nowSec = System.currentTimeMillis() / 1000
            val periodStart = nowSec - days * 86_400L
            var windowStart = periodStart
            var page: List<ThreatWatchAlert> = emptyList()
            var full = false
            // Die API liefert die ältesten zuerst (100 je Abruf). Ist die Seite voll, wird der Startpunkt mit den
            // verbleibenden Anfragen (insgesamt höchstens 3) Richtung jetzt verschoben, damit die neuesten Alarme
            // erscheinen: Das Fenster wird auf die Hälfte der Zeitspanne geschätzt, die die ersten 100 Alarme belegten.
            for (request in 1..MAX_ALERT_PAGES) {
                val result = ipv64Retrying { client.threat.watchAlerts(Instant.fromEpochSeconds(windowStart).toString()) }
                page = result.alerts
                full = page.size >= ALERT_PAGE_SIZE
                if (!full || request == MAX_ALERT_PAGES) break
                val lastSec = page.maxOf { (it.createdAt?.toEpochMilliseconds() ?: 0L) / 1000 }
                val span = if (lastSec > windowStart) lastSec - windowStart else nowSec - windowStart
                val next = nowSec - span / 2
                if (next <= windowStart || next >= nowSec) break
                windowStart = next
            }
            val seen = HashSet<Long>()
            alerts = page.filter { a -> a.id == null || seen.add(a.id!!) }.sortedWith(
                compareByDescending<ThreatWatchAlert> { it.createdAt?.toEpochMilliseconds() ?: 0L }
                    .thenByDescending { it.id ?: 0L }
            )
            val sinceText = Instant.fromEpochSeconds(windowStart).formatGermanTime()
            alertsNote = when {
                full -> ctx.getString(R.string.mon_tw_trunc_full, sinceText)
                windowStart > periodStart -> ctx.getString(R.string.mon_tw_trunc_part, sinceText)
                else -> null
            }
            alertsLoaded = true
        }
    }

    fun addNetwork() {
        if (req.isBusy) return
        val current = watch
        val parsed = parseNetwork(cidr)
        if (parsed == null) {
            cidrError = ctx.getString(R.string.mon_tw_cidr_inv)
            return
        }
        // Zu große Netze lokal ablehnen (der Server prüft zusätzlich)
        val minPrefix = if (parsed.isV6) current?.limits?.minPrefixV6 else current?.limits?.minPrefixV4
        if (minPrefix != null && parsed.prefix != null && parsed.prefix < minPrefix) {
            cidrError = ctx.getString(R.string.mon_tw_too_large, minPrefix)
            return
        }
        cidrError = null
        val newCidr = cidr.trim()
        val newLabel = label.trim().ifEmpty { null }
        req.launch(
            scope,
            spinner = ctx.getString(R.string.mon_tw_adding),
            onError = { e ->
                if (e is IPv64ApiException) {
                    val text = when (e.code) {
                        "invalid_cidr" -> ctx.getString(R.string.mon_tw_e_invalid)
                        "prefix_too_large" -> ctx.getString(R.string.mon_tw_e_large)
                        "not_public" -> ctx.getString(R.string.mon_tw_e_public)
                        "duplicate" -> ctx.getString(R.string.mon_tw_e_dup)
                        else -> if (e.isConflict) ctx.getString(R.string.mon_tw_e_dup) else null
                    }
                    if (text != null) {
                        cidrError = text
                        true
                    } else if (e.code == "limit_reached") {
                        req.message(ctx.getString(R.string.mon_tw_limit), e.detail ?: ctx.getString(R.string.mon_tw_limit_t))
                        true
                    } else false
                } else false
            }
        ) {
            val client = IPv64Client.get(ctx)
            val created = ipv64Retrying { client.threat.addWatch(newCidr, newLabel) }
            // Rückgabe übernehmen statt neu zu laden
            watch = watch?.let { it.copy(networks = it.networks.filterNot { n -> n.id != null && n.id == created.id } + created) }
            cidr = ""
            label = ""
        }
    }

    fun deleteNetwork(n: ThreatWatchNetwork) {
        val id = n.id ?: return
        req.launch(
            scope,
            spinner = ctx.getString(R.string.mon_deleting),
            onError = { e ->
                // Bereits gelöscht: aus der Liste entfernen
                if (e is IPv64ApiException && e.isNotFound) {
                    watch = watch?.let { w -> w.copy(networks = w.networks.filter { it.id != id }) }
                    true
                } else false
            }
        ) {
            val client = IPv64Client.get(ctx)
            ipv64Retrying { client.threat.deleteWatch(id) }
            watch = watch?.let { w -> w.copy(networks = w.networks.filter { it.id != id }) }
        }
    }

    LaunchedEffect(Unit) { loadWatch() }
    // Alarme erst beim ersten Öffnen des Tabs bzw. nach einem Zeitraumwechsel (alertsLoaded = false) laden
    LaunchedEffect(tab, watch != null, periodDays) {
        if (tab == 1 && !alertsLoaded && watch != null && req.notAvailable == null) loadAlerts()
    }

    ScreenScaffold(Tabs.getLabel(Tab.threat_watch), navController, mainPadding) {
        val notAvailable = req.notAvailable
        val limits = watch?.limits
        if (notAvailable != null) {
            NotAvailableView(stringResource(R.string.mon_tw_feature), notAvailable)
        } else if (limits?.max == 0) {
            NotAvailableView(stringResource(R.string.mon_tw_feature), stringResource(R.string.mon_tw_no_plan))
        } else {
            Column(modifier = Modifier.fillMaxSize()) {
                PrimaryTabRow(selectedTabIndex = tab) {
                    M3Tab(selected = tab == 0, onClick = { tab = 0 }, text = { Text(stringResource(R.string.mon_tw_networks)) })
                    M3Tab(selected = tab == 1, onClick = { tab = 1 }, text = { Text(stringResource(R.string.mon_tw_alerts)) })
                }
                if (tab == 0) {
                    RefreshableList(
                        refreshing = refreshing,
                        onRefresh = { loadWatch(true) },
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        val w = watch
                        if (w == null) {
                            item(key = "loading") { EmptyState(stringResource(if (req.isBusy) R.string.mon_loading else R.string.mon_tw_no_data)) }
                        } else {
                            val max = w.limits?.max
                            val full = max != null && w.networks.size >= max
                            item(key = "limits") {
                                ListGroup(stringResource(R.string.mon_tw_feature)) {
                                    InfoRows(
                                        listOfNotNull(
                                            InfoItem(stringResource(R.string.mon_tw_watched), if (max != null) stringResource(R.string.mon_tw_of, w.networks.size, max) else "${w.networks.size}"),
                                            w.limits?.minPrefixV4?.let { InfoItem(stringResource(R.string.mon_tw_p4), "/$it") },
                                            w.limits?.minPrefixV6?.let { InfoItem(stringResource(R.string.mon_tw_p6), "/$it") }
                                        )
                                    )
                                    GroupDivider()
                                    Text(
                                        stringResource(R.string.mon_tw_unverified_t),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.padding(16.dp)
                                    )
                                }
                            }
                            item(key = "add") {
                                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    SectionHeader(stringResource(R.string.mon_tw_add_net), Modifier.padding(start = 4.dp))
                                    OutlinedTextField(
                                        value = cidr,
                                        onValueChange = { cidr = it; cidrError = null },
                                        label = { Text(stringResource(R.string.mon_tw_cidr)) },
                                        singleLine = true,
                                        isError = cidrError != null,
                                        supportingText = cidrError?.let { { Text(it) } },
                                        shape = MaterialTheme.shapes.extraLarge,
                                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Next),
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                    OutlinedTextField(
                                        value = label,
                                        onValueChange = { label = it },
                                        label = { Text(stringResource(R.string.mon_tw_label)) },
                                        singleLine = true,
                                        shape = MaterialTheme.shapes.extraLarge,
                                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                                        keyboardActions = KeyboardActions(onDone = { if (!full && cidr.isNotBlank() && !req.isBusy) addNetwork() }),
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                    Button(onClick = { addNetwork() }, enabled = cidr.isNotBlank() && !full && !req.isBusy) {
                                        Text(stringResource(R.string.mon_add))
                                    }
                                    if (full) {
                                        Text(
                                            stringResource(R.string.mon_tw_full),
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                            }
                            item(key = "networks") {
                                ListGroup(stringResource(R.string.mon_tw_watched)) {
                                    if (w.networks.isEmpty()) {
                                        EmptyState(stringResource(R.string.mon_tw_no_nets))
                                    } else {
                                        w.networks.forEachIndexed { i, n ->
                                            if (i > 0) GroupDivider()
                                            WatchNetworkItem(n, onDelete = { deleteTarget = n })
                                        }
                                    }
                                }
                            }
                            item(key = "dyndns") {
                                ListGroup(stringResource(R.string.mon_tw_dyndns)) {
                                    if (w.dyndns.isEmpty()) {
                                        EmptyState(stringResource(R.string.mon_tw_dyndns_none))
                                    } else {
                                        w.dyndns.forEachIndexed { i, d ->
                                            if (i > 0) GroupDivider()
                                            ListRow(title = d.ip ?: "–", subtitle = d.domain ?: "–")
                                        }
                                    }
                                }
                            }
                        }
                    }
                } else {
                    RefreshableList(
                        refreshing = refreshing,
                        onRefresh = { loadAlerts(true) },
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        item(key = "period") {
                            val periodLabels = ALERT_PERIODS.associate { it.first to stringResource(it.second) }
                            FilterChipRow(
                                options = ALERT_PERIODS,
                                selected = ALERT_PERIODS.first { it.first == periodDays },
                                label = { periodLabels[it.first].orEmpty() },
                                onSelect = { (days, _) ->
                                    if (periodDays != days && !req.isBusy) {
                                        periodDays = days
                                        alertsLoaded = false
                                        alerts = emptyList()
                                    }
                                }
                            )
                        }
                        if (!alertsLoaded) {
                            item(key = "alerts_loading") { EmptyState(stringResource(if (req.isBusy) R.string.mon_loading else R.string.mon_tw_no_data)) }
                        } else if (alerts.isEmpty()) {
                            item(key = "alerts_empty") { EmptyState(stringResource(R.string.mon_tw_no_alerts)) }
                        } else {
                            alertsNote?.let { note ->
                                item(key = "alerts_truncated") {
                                    Text(
                                        note,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                            item(key = "alerts") {
                                ListGroup(stringResource(R.string.mon_tw_alerts)) {
                                    alerts.forEachIndexed { i, a ->
                                        if (i > 0) GroupDivider()
                                        ThreatAlertItemView(a, onClick = {
                                            val ip = a.ip
                                            if (ip != null) navController.navigateWithArgs(Tab.threat_lookup, NavKeys.THREAT_LOOKUP_IP to ip)
                                        })
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    deleteTarget?.let { n ->
        ConfirmDialog(
            title = stringResource(R.string.mon_tw_stop_title),
            text = stringResource(R.string.mon_tw_stop_text, n.cidr ?: stringResource(R.string.mon_tw_this_net)),
            confirmLabel = stringResource(R.string.mon_delete),
            destructive = true,
            onConfirm = { deleteTarget = null; deleteNetwork(n) },
            onDismiss = { deleteTarget = null }
        )
    }
    RequestStateHost(req)
}

@Composable
private fun WatchNetworkItem(n: ThreatWatchNetwork, onDelete: () -> Unit) {
    ListRow(
        title = n.cidr ?: "–",
        monospaceTitle = true,
        subtitle = listOfNotNull(
            n.label?.takeIf { it.isNotBlank() },
            n.createdAt?.let { stringResource(R.string.mon_tw_added, it.formatRelative()) }
        ).joinToString("\n").ifEmpty { null },
        trailing = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (n.verified == true) StatusChip(stringResource(R.string.mon_tw_verified), colorResource(R.color.ipv64_green))
                else StatusChip(stringResource(R.string.mon_tw_unverified), colorResource(R.color.ipv64_gray))
                IconButton(onClick = onDelete) {
                    Icon(painter = painterResource(id = R.drawable.delete_24px), contentDescription = stringResource(R.string.mon_tw_del_cd))
                }
            }
        }
    )
}
