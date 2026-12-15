package de.rpicloud.ipv64net.main.views.monitoring

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.navigation.NavHostController
import de.rpicloud.ipv64net.R
import de.rpicloud.ipv64net.helper.Hc2NavKeys
import de.rpicloud.ipv64net.helper.loadHc2Checks
import de.rpicloud.ipv64net.helper.navigateWithArgs
import de.rpicloud.ipv64net.main.views.HealthcheckEventItemView
import de.rpicloud.ipv64net.helper.AppStrings
import de.rpicloud.ipv64net.main.views.common.EmptyState
import de.rpicloud.ipv64net.main.views.common.ExpandableListGroup
import de.rpicloud.ipv64net.main.views.common.RefreshableList
import de.rpicloud.ipv64net.main.views.common.RequestStateHost
import de.rpicloud.ipv64net.main.views.common.ScreenScaffold
import de.rpicloud.ipv64net.main.views.common.rememberRequestState
import de.rpicloud.ipv64net.main.views.common.unknownCheckLabel
import de.rpicloud.ipv64net.models.Tab
import de.rpicloud.ipv64net.models.Tabs
import de.sr.ipv64.model.Hc2Event
import kotlinx.coroutines.Job
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

private const val EVENT_PAGE = 100

// Alarmverlauf: Events aller Checks ohne "silent" (silent = es wurde kein Alarm gesendet)
@Composable
fun AlarmHistoryView(navController: NavHostController, mainPadding: PaddingValues) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val req = rememberRequestState()
    var job by remember { mutableStateOf<Job?>(null) }
    var names by remember { mutableStateOf<Map<String, String>>(emptyMap()) }
    var events by remember { mutableStateOf<List<Hc2Event>>(emptyList()) }
    var loaded by remember { mutableStateOf(false) }
    var nextBefore by remember { mutableStateOf<Long?>(null) }
    var refreshing by remember { mutableStateOf(false) }

    fun load(more: Boolean = false, pull: Boolean = false) {
        if (more && job?.isActive == true) return
        if (!more) job?.cancel()
        if (pull) refreshing = true
        val before = if (more) nextBefore else null
        job = req.launch(
            scope,
            spinner = if (pull) null else ctx.getString(R.string.mon_loading),
            retry = { load(more) },
            onFinally = { refreshing = false }
        ) {
            if (names.isEmpty() || pull) {
                names = loadHc2Checks(ctx, pull).mapNotNull { c -> c.token?.let { it to c.name.orEmpty() } }.toMap()
            }
            val page = monitoringCall(ctx) { it.hc2.events(limit = EVENT_PAGE, before = before) }
            val alarms = page.data.filter { it.silent != true }
            events = if (more) (events + alarms).distinctBy { it.id ?: it.hashCode().toLong() } else alarms
            nextBefore = if (page.meta?.hasMore == true) page.meta?.nextBefore else null
            loaded = true
        }
    }

    LaunchedEffect(Unit) { load() }

    fun nameOf(token: String?): String =
        token?.let { names[it]?.takeIf { n -> n.isNotBlank() } }
            ?: token?.let { unknownCheckLabel(ctx, it) } ?: ctx.getString(R.string.mon_ha_unknown)

    fun openCheck(token: String?) {
        if (token == null || (names.isNotEmpty() && token !in names)) return
        navController.navigateWithArgs(Tab.healthcheck_details, Hc2NavKeys.SELECTED_HC2_TOKEN to token)
    }

    // Nach lokalem Kalendertag gruppiert (Reihenfolge der API bleibt); Events ohne Zeit landen im ältesten Tag-Schlüssel 0
    val days = events.groupBy { it.time?.let { t -> Instant.ofEpochMilli(t.toEpochMilliseconds()).atZone(ZoneId.systemDefault()).toLocalDate().toEpochDay() } ?: 0L }
        .toList().sortedByDescending { it.first }
    var collapsed by rememberSaveable { mutableStateOf(emptySet<Long>()) }
    var opened by rememberSaveable { mutableStateOf(emptySet<Long>()) }
    val dateFormat = DateTimeFormatter.ofLocalizedDate(FormatStyle.FULL).withLocale(AppStrings.locale())
    ScreenScaffold(Tabs.getLabel(Tab.alarm_history), navController, mainPadding) {
        RefreshableList(refreshing, { load(pull = true) }, verticalArrangement = Arrangement.spacedBy(0.dp)) {
            // Leere Seite heißt nur "keine Alarme", wenn keine ältere Seite mehr folgt (silent wird lokal gefiltert)
            if (loaded && events.isEmpty() && nextBefore == null) {
                item(key = "empty_state") { EmptyState(stringResource(R.string.app_alarm_history_empty)) }
            } else if (events.isNotEmpty()) {
                days.forEachIndexed { i, (day, list) ->
                    item(key = "day_$day") {
                        // Nur der neueste Tag startet offen; Zustand pro Tag bleibt über Konfigurationsänderungen erhalten
                        val expanded = if (i == 0) day !in collapsed else day in opened
                        ExpandableListGroup(
                            title = if (day == 0L) stringResource(R.string.mon_ha_unknown) else java.time.LocalDate.ofEpochDay(day).format(dateFormat),
                            expanded = expanded,
                            onToggle = {
                                if (i == 0) collapsed = if (expanded) collapsed + day else collapsed - day
                                else opened = if (expanded) opened - day else opened + day
                            },
                            modifier = Modifier.padding(bottom = 8.dp)
                        ) {
                            list.forEach { ev ->
                                HealthcheckEventItemView(
                                    ev, checkName = nameOf(ev.token),
                                    onClick = if (ev.token != null) ({ openCheck(ev.token) }) else null
                                )
                            }
                        }
                    }
                }
            }
            if (nextBefore != null) {
                item(key = "more") {
                    TextButton(onClick = { load(more = true) }, modifier = Modifier.fillMaxWidth()) {
                        Text(stringResource(R.string.mon_ha_more))
                    }
                }
            }
            if (loaded) {
                item(key = "footer") {
                    Text(
                        stringResource(R.string.app_alarm_history_footer),
                        style = androidx.compose.material3.MaterialTheme.typography.bodySmall,
                        modifier = Modifier.fillMaxWidth().padding(16.dp)
                    )
                }
            }
        }
    }
    RequestStateHost(req)
}
