package de.rpicloud.ipv64net.main.views.network

import androidx.compose.ui.res.stringResource
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.unit.dp
import de.rpicloud.ipv64net.R
import de.rpicloud.ipv64net.helper.formatBytes
import de.rpicloud.ipv64net.helper.openUrl
import de.rpicloud.ipv64net.main.views.common.GroupDivider
import de.rpicloud.ipv64net.main.views.common.ListGroup
import de.rpicloud.ipv64net.main.views.common.ListRow
import de.rpicloud.ipv64net.main.views.common.StatusChip

/** Mode-3-Domains (im Web ohne Node64 eingerichtet): Ziel, Monatsverkehr, Edge-Server und Problemtext. */
@Composable
internal fun CdnMode3Group(hosts: List<CloudCdnHost>, exclude: Set<String> = emptySet()) {
    val ctx = LocalContext.current
    val list = hosts.filter { (it.mode == null || it.mode == 3) && it.fqdn.lowercase() !in exclude }.sortedBy { it.fqdn.lowercase() }
    ListGroup(stringResource(R.string.net_cdn_mode3_title)) {
        if (list.isEmpty()) ListRow(title = stringResource(R.string.net_cdn_mode3_empty), subtitleMaxLines = 3)
        list.forEachIndexed { i, h ->
            if (i > 0) GroupDivider()
            val edges = h.edges.joinToString(", ")
            val line = listOfNotNull(
                h.target?.let { "→ $it" + (h.port?.let { p -> ":$p" } ?: "") },
                if (h.bytesIn != null || h.bytesOut != null) "↓ ${(h.bytesOut ?: 0).formatBytes()} ↑ ${(h.bytesIn ?: 0).formatBytes()}" else null,
                edges.takeIf { it.isNotEmpty() && it.length <= 20 }
            ).joinToString(" · ")
            val (label, color) = when {
                h.paused -> R.string.net_status_paused to R.color.ipv64_gray
                h.status == "active" -> R.string.net_status_active to R.color.ipv64_green
                h.status == "blocked" -> R.string.net_status_blocked to R.color.ipv64_red
                else -> R.string.net_status_pending to R.color.ipv64_orange
            }
            ListRow(
                title = (if (h.wildcard) "*." else "") + h.fqdn,
                subtitle = line.ifEmpty { null },
                subtitleMaxLines = 3,
                trailing = { StatusChip(stringResource(label), colorResource(color)) },
                onClick = { openUrl(ctx, "https://ipv64.net/cdn64") }
            )
            h.problem?.let {
                Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 8.dp))
            }
        }
    }
}
