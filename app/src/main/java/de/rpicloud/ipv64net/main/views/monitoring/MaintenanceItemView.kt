package de.rpicloud.ipv64net.main.views.monitoring

import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.pluralStringResource
import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.colorResource
import de.rpicloud.ipv64net.R
import de.rpicloud.ipv64net.main.views.common.ListRow
import de.rpicloud.ipv64net.main.views.common.StatusChip
import de.sr.ipv64.model.Hc2Maintenance
import de.sr.ipv64.model.Hc2MaintenanceRepeat
import java.time.Instant
import java.time.ZoneId
import java.time.temporal.ChronoUnit

/** Lesbarer Name des Wiederholungsmodus. */
@Composable
fun Hc2MaintenanceRepeat?.label(): String = stringResource(
    when (this) {
        Hc2MaintenanceRepeat.DAILY -> R.string.mon_mt_daily
        Hc2MaintenanceRepeat.WEEKLY -> R.string.mon_mt_weekly
        Hc2MaintenanceRepeat.MONTHLY -> R.string.mon_mt_monthly
        else -> R.string.mon_mt_norepeat
    }
)

/** Zustand eines Wartungsfensters relativ zur aktuellen Zeit. */
enum class MaintenancePhase(@StringRes val label: Int, val color: Int) {
    RUNNING(R.string.mon_mt_running, R.color.ipv64_orange),
    SCHEDULED(R.string.mon_mt_scheduled, R.color.ipv64_teal),
    ENDED(R.string.mon_mt_ended, R.color.ipv64_gray),
    INACTIVE(R.string.mon_mt_inactive, R.color.ipv64_gray)
}

fun Hc2Maintenance.phase(nowMs: Long = System.currentTimeMillis()): MaintenancePhase {
    if (active == false) return MaintenancePhase.INACTIVE
    val start = startAt?.toEpochMilliseconds() ?: return MaintenancePhase.ENDED
    val end = endAt?.toEpochMilliseconds() ?: return MaintenancePhase.ENDED
    val until = repeatUntil?.toEpochMilliseconds()
    val unit = when (repeat) {
        Hc2MaintenanceRepeat.DAILY -> ChronoUnit.DAYS
        Hc2MaintenanceRepeat.WEEKLY -> ChronoUnit.WEEKS
        Hc2MaintenanceRepeat.MONTHLY -> ChronoUnit.MONTHS
        else -> null
    }
    if (unit == null) {
        return when {
            nowMs in start..end -> MaintenancePhase.RUNNING
            nowMs < start -> MaintenancePhase.SCHEDULED
            else -> MaintenancePhase.ENDED
        }
    }
    // Wiederholung: Vorkommen k = Start/Ende um k Einheiten verschoben (Zeitzone des Geräts, Annäherung bei Zeitumstellung)
    val zone = ZoneId.systemDefault()
    val startZ = Instant.ofEpochMilli(start).atZone(zone)
    val endZ = Instant.ofEpochMilli(end).atZone(zone)
    val nowZ = Instant.ofEpochMilli(nowMs).atZone(zone)
    if (nowMs < start) return MaintenancePhase.SCHEDULED
    val k0 = unit.between(startZ, nowZ).coerceAtLeast(0)
    fun occStart(k: Long) = startZ.plus(k, unit).toInstant().toEpochMilli()
    fun occEnd(k: Long) = endZ.plus(k, unit).toInstant().toEpochMilli()
    for (k in longArrayOf(k0, k0 - 1)) {
        if (k < 0) continue
        if (nowMs in occStart(k)..occEnd(k) && (until == null || occStart(k) <= until)) return MaintenancePhase.RUNNING
    }
    val next = occStart(k0 + 1)
    return if (until == null || next <= until) MaintenancePhase.SCHEDULED else MaintenancePhase.ENDED
}

// Zeile der Wartungsliste: nur Daten aus der Liste, keine Einzelabfragen
@Composable
fun MaintenanceItemView(item: Hc2Maintenance, onClick: () -> Unit) {
    val phase = item.phase()
    val start = item.startAt?.formatMinute() ?: "–"
    val end = item.endAt?.formatMinute() ?: "–"
    val details = buildList {
        if (item.repeat != null && item.repeat != Hc2MaintenanceRepeat.NONE) {
            add(item.repeatUntil?.let { stringResource(R.string.mon_mt_until, item.repeat.label(), it.formatMinute()) } ?: item.repeat.label())
        }
        add(if (item.tokens.isEmpty()) stringResource(R.string.mon_mt_all_checks) else pluralStringResource(R.plurals.mon_mt_selected, item.tokens.size, item.tokens.size))
        if (!item.nodeId.isNullOrBlank()) add(stringResource(R.string.mon_mt_managed))
    }
    ListRow(
        title = item.name.orEmpty().ifBlank { stringResource(R.string.mon_unnamed) },
        subtitle = stringResource(R.string.mon_mt_range, start, end) + "\n" + details.joinToString(" · "),
        trailing = { StatusChip(stringResource(phase.label), colorResource(phase.color)) },
        onClick = onClick
    )
}
