package de.rpicloud.ipv64net.main.views.monitoring

import de.rpicloud.ipv64net.R
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.runtime.Composable
import de.rpicloud.ipv64net.helper.formatRelative
import de.rpicloud.ipv64net.main.views.common.ListRow
import de.rpicloud.ipv64net.main.views.common.StatusChip
import de.sr.ipv64.model.FailoverPolicy

// Zeile der Failover-Liste: nur Daten aus der Liste, keine Einzelabfragen
@Composable
fun FailoverItemView(policy: FailoverPolicy, onClick: (FailoverPolicy) -> Unit) {
    val down = policy.monitorsDown ?: 0
    val monitorCount = pluralStringResource(R.plurals.mon_fo_monitors, policy.monitors.size, policy.monitors.size)
    val monitors = if (down > 0) stringResource(R.string.mon_fo_monitors_down, monitorCount, down) else monitorCount
    val rules = pluralStringResource(R.plurals.mon_fo_rules, policy.rules.size, policy.rules.size)
    val lastCheck = policy.lastCheckAt?.let { stringResource(R.string.mon_fo_checked, it.formatRelative()) }.orEmpty()
    ListRow(
        title = policy.name?.takeIf { it.isNotBlank() } ?: stringResource(R.string.mon_fo_unnamed),
        subtitle = "${policy.mode.failoverTitle()}\n$monitors · $rules$lastCheck",
        trailing = { StatusChip(policy.status.failoverLabel(), policy.status.failoverColor()) },
        onClick = { onClick(policy) }
    )
}
