package de.rpicloud.ipv64net.main.views.network

import androidx.compose.ui.res.stringResource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.selection.selectable
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import de.rpicloud.ipv64net.R
import de.rpicloud.ipv64net.main.views.common.ActionSheet
import de.rpicloud.ipv64net.main.views.common.ActionTile
import de.rpicloud.ipv64net.helper.formatGermanTime
import de.rpicloud.ipv64net.main.views.FormTextField
import de.rpicloud.ipv64net.main.views.common.EmptyState
import de.rpicloud.ipv64net.main.views.common.ExpandableGroupRow
import de.rpicloud.ipv64net.main.views.common.GroupDivider
import de.rpicloud.ipv64net.main.views.common.ListGroup
import de.rpicloud.ipv64net.main.views.common.ListRow
import de.rpicloud.ipv64net.main.views.common.StatusChip
import de.rpicloud.ipv64net.main.views.common.InfoGroup
import de.rpicloud.ipv64net.main.views.common.InfoItem
import de.rpicloud.ipv64net.main.views.common.InfoRows
import de.rpicloud.ipv64net.main.views.common.GroupText
import de.sr.ipv64.model.AccessListEntry
import de.sr.ipv64.model.CdnDomain
import de.sr.ipv64.model.CdnDomainDetail
import de.sr.ipv64.model.CdnFrontend
import de.sr.ipv64.model.CdnMapping
import de.sr.ipv64.model.CdnPortmapperState
import de.sr.ipv64.model.CdnProxyState
import de.sr.ipv64.model.CdnRecordMode
import de.sr.ipv64.model.Record

// =============================================================================================
// Kopf: Status, Server, Traffic
// =============================================================================================

@Composable
fun CdnHeaderCard(cdn: CdnDomain) {
    val server = cdn.server
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        ListGroup {
            ListRow(
                title = cdn.displayName(),
                subtitle = server?.let { listOfNotNull(it.name, it.hostname).filter { s -> s.isNotBlank() }.joinToString(" · ") }
                    ?.takeIf { it.isNotEmpty() },
                trailing = {
                    if (cdn.active == true) StatusChip(stringResource(R.string.net_active), colorResource(R.color.ipv64_green))
                    else StatusChip(stringResource(R.string.net_inactive), colorResource(R.color.ipv64_gray))
                }
            )
            if (cdn.isBusy()) {
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp))
                val tasks = cdn.pending.map { it.label() }.distinct()
                GroupText(
                    stringResource(R.string.net_cdn_applying_suffix, if (tasks.isEmpty()) stringResource(R.string.net_cdn_applying) else tasks.joinToString(", "))
                )
            }
        }
        InfoGroup(
            title = stringResource(R.string.net_details),
            rows = listOf(
                InfoItem(stringResource(R.string.net_cdn_server_ipv4), server?.ipv4, copyable = true, monospace = true),
                InfoItem(stringResource(R.string.net_cdn_server_ipv6), server?.ipv6, copyable = true, monospace = true),
                InfoItem(stringResource(R.string.net_cdn_records_via), if (cdn.dnsRecordsEnabled == true) stringResource(R.string.net_yes) else stringResource(R.string.net_no)),
                InfoItem(stringResource(R.string.net_traffic), cdn.trafficMb.trafficText()),
                InfoItem(stringResource(R.string.net_added), cdn.createdAt?.formatGermanTime())
            )
        )
    }
}

// =============================================================================================
// Reverse Proxy
// =============================================================================================

@Composable
fun CdnProxyCard(
    detail: CdnDomainDetail,
    enabled: Boolean,
    lockTasks: Boolean,
    onToggleProxy: () -> Unit,
    onRenewCertificate: () -> Unit,
    onSettings: () -> Unit
) {
    val proxy = detail.proxy
    val state = proxy?.state
    val proxyOn = state == CdnProxyState.ON
    val caching = proxy?.caching
    val acl = proxy?.accessList
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        ListGroup(title = stringResource(R.string.net_cdn_reverse_proxy)) {
            ListRow(title = stringResource(R.string.net_status), trailing = { StatusChip(state.proxyLabel(), state.proxyColor()) })
            GroupDivider()
            InfoRows(
                listOf(
                    InfoItem(stringResource(R.string.net_cdn_frontend), proxy?.frontend.frontendLabel()),
                    InfoItem(stringResource(R.string.net_cdn_origin_server), proxy?.backend?.let { stringResource(R.string.net_cdn_origin_value, it.scheme.schemeLabel(), it.port?.toString() ?: "–") }),
                    InfoItem(stringResource(R.string.net_websocket), if (proxy?.websocket == true) stringResource(R.string.net_on) else stringResource(R.string.net_off)),
                    InfoItem(stringResource(R.string.net_certificate), proxy?.certificate.certificateLabel()),
                    InfoItem(
                        stringResource(R.string.net_cache),
                        if (caching?.enabled == true) stringResource(R.string.net_cdn_cache_on, caching.timeMinutes?.toString() ?: "–", caching.sizeMb?.toString() ?: "–") else stringResource(R.string.net_off)
                    ),
                    InfoItem(stringResource(R.string.net_access_list), if (acl?.enabled == true) stringResource(R.string.net_cdn_acl_on, acl.mode.accessModeLabel()) else stringResource(R.string.net_off))
                )
            )
        }
        val canEnable = detail.dnsRecordsEnabled == true
        if (!proxyOn && state != CdnProxyState.DISABLING && !canEnable) {
            Text(
                stringResource(R.string.net_cdn_enable_first_proxy),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 4.dp)
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            if (proxyOn) {
                ActionTile(R.drawable.cloud_off_24px, stringResource(R.string.net_switch_off), onToggleProxy, Modifier.weight(1f), enabled = enabled && !lockTasks)
            } else {
                ActionTile(
                    R.drawable.cloud_24px, stringResource(R.string.net_switch_on), onToggleProxy, Modifier.weight(1f),
                    enabled = enabled && !lockTasks && canEnable && state != CdnProxyState.DISABLING
                )
            }
            ActionTile(R.drawable.tune_24px, stringResource(R.string.net_settings), onSettings, Modifier.weight(1f), enabled = enabled)
            if (proxyOn && proxy?.frontend != CdnFrontend.HTTP) {
                ActionTile(R.drawable.autorenew_24px, stringResource(R.string.net_cdn_renew_cert), onRenewCertificate, Modifier.weight(1f), enabled = enabled && !lockTasks)
            }
        }
    }
}

// =============================================================================================
// Portmapper und Mappings
// =============================================================================================

@Composable
fun CdnPortmapperCard(
    detail: CdnDomainDetail,
    enabled: Boolean,
    lockTasks: Boolean,
    onTogglePortmapper: () -> Unit,
    onAddMapping: () -> Unit,
    onDeleteMapping: (CdnMapping) -> Unit
) {
    val state = detail.portmapper?.state
    val isOn = state == CdnPortmapperState.ON
    val canEnable = detail.dnsRecordsEnabled == true
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        ListGroup(title = stringResource(R.string.net_cdn_port_mapper)) {
            ListRow(
                title = stringResource(R.string.net_status),
                subtitle = stringResource(R.string.net_cdn_pm_desc),
                subtitleMaxLines = 3,
                trailing = { StatusChip(state.portmapperLabel(), state.portmapperColor()) }
            )
        }
        if (!isOn && !canEnable) {
            Text(
                stringResource(R.string.net_cdn_enable_first_pm),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 4.dp)
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            if (isOn) {
                ActionTile(R.drawable.cloud_off_24px, stringResource(R.string.net_switch_off), onTogglePortmapper, Modifier.weight(1f), enabled = enabled && !lockTasks)
            } else {
                ActionTile(
                    R.drawable.alt_route_24px, stringResource(R.string.net_switch_on), onTogglePortmapper, Modifier.weight(1f),
                    enabled = enabled && !lockTasks && canEnable && state != CdnPortmapperState.DISABLING &&
                            state != CdnPortmapperState.SUSPENDED_TRAFFIC_LIMIT
                )
            }
            ActionTile(R.drawable.add_24px, stringResource(R.string.net_cdn_mapping), onAddMapping, Modifier.weight(1f), enabled = enabled)
        }
    }
}

@Composable
private fun MappingRow(mapping: CdnMapping, enabled: Boolean, onDelete: () -> Unit) {
    ListRow(
        title = mapping.name?.takeIf { it.isNotBlank() } ?: stringResource(R.string.net_cdn_port_mapping),
        subtitle = listOfNotNull(
            stringResource(R.string.net_cdn_map_line, mapping.listenPort?.toString() ?: "–", mapping.targetPort?.toString() ?: "–", mapping.transport.transportLabel()),
            mapping.fqdn?.takeIf { it.isNotBlank() }
        ).joinToString("\n"),
        showChevron = false,
        trailing = {
            IconButton(onClick = onDelete, enabled = enabled) {
                Icon(painter = painterResource(R.drawable.delete_24px), contentDescription = stringResource(R.string.net_cdn_del_mapping_cd))
            }
        }
    )
}

// =============================================================================================
// Aufklappbare Abschnitte (laden erst beim Aufklappen)
// =============================================================================================

@Composable
private fun SectionToggleHeader(
    title: String,
    expanded: Boolean,
    onToggle: () -> Unit,
    enabled: Boolean,
    onRefresh: () -> Unit
) {
    ListGroup {
        ExpandableGroupRow(
            title, expanded, onToggle,
            trailing = {
                if (expanded) {
                    IconButton(onClick = onRefresh, enabled = enabled) {
                        Icon(painter = painterResource(R.drawable.refresh_24px), contentDescription = stringResource(R.string.net_refresh_x, title))
                    }
                }
            }
        )
    }
}

fun LazyListScope.cdnRecordsSection(
    records: List<Record>?,
    expanded: Boolean,
    enabled: Boolean,
    onToggle: () -> Unit,
    onRefresh: () -> Unit,
    onEnable: (Record) -> Unit,
    onDisable: (Record) -> Unit
) {
    item(key = "records_header") {
        SectionToggleHeader(stringResource(R.string.net_cdn_dns_records), expanded, onToggle, enabled, onRefresh)
    }
    if (!expanded) return
    if (records == null) {
        item(key = "records_loading") {
            Text(stringResource(R.string.net_cdn_records_loading), style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(8.dp))
        }
        return
    }
    if (records.isEmpty()) {
        item(key = "records_empty") { EmptyState(stringResource(R.string.net_cdn_no_a_records)) }
        return
    }
    item(key = "records_list") {
        ListGroup {
            records.forEachIndexed { index, record ->
                if (index > 0) GroupDivider()
                CdnRecordRow(record, enabled, onEnable, onDisable)
            }
        }
    }
}

@Composable
private fun CdnRecordRow(record: Record, enabled: Boolean, onEnable: (Record) -> Unit, onDisable: (Record) -> Unit) {
    ListRow(
        title = record.cdnTitle(),
        subtitle = record.content.orEmpty().takeIf { it.isNotEmpty() },
        subtitleMaxLines = 1,
        trailing = { StatusChip(record.cdnStateLabel(), record.cdnStateColor()) }
    )
    val canEnable = record.canEnableCdn()
    val canDisable = !canEnable && record.canDisableCdn()
    if (record.pendingDns == true || canEnable || canDisable) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 16.dp, end = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (record.pendingDns == true) StatusChip(stringResource(R.string.net_cdn_dns_updating), colorResource(R.color.ipv64_orange))
            Spacer(Modifier.weight(1f))
            if (canEnable) TextButton(onClick = { onEnable(record) }, enabled = enabled) { Text(stringResource(R.string.net_enable)) }
            if (canDisable) TextButton(onClick = { onDisable(record) }, enabled = enabled) { Text(stringResource(R.string.net_disable)) }
        }
    }
}

fun LazyListScope.cdnAccessListSection(
    entries: List<AccessListEntry>?,
    settingsText: String,
    expanded: Boolean,
    enabled: Boolean,
    onToggle: () -> Unit,
    onRefresh: () -> Unit,
    onAdd: () -> Unit,
    onRemove: (AccessListEntry) -> Unit
) {
    item(key = "acl_header") {
        SectionToggleHeader(stringResource(R.string.net_access_list), expanded, onToggle, enabled, onRefresh)
    }
    if (!expanded) return
    item(key = "acl_info") {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp)) {
            Text(
                settingsText,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f)
            )
            FilledTonalButton(onClick = onAdd, enabled = enabled && entries != null) {
                Icon(painter = painterResource(R.drawable.add_24px), contentDescription = null)
                Text(stringResource(R.string.net_add), modifier = Modifier.padding(start = 4.dp))
            }
        }
    }
    if (entries == null) {
        item(key = "acl_loading") {
            Text(stringResource(R.string.net_cdn_acl_loading), style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(8.dp))
        }
        return
    }
    if (entries.isEmpty()) {
        item(key = "acl_empty") { EmptyState(stringResource(R.string.net_cdn_acl_empty)) }
        return
    }
    item(key = "acl_list") {
        ListGroup {
            entries.forEachIndexed { index, entry ->
                if (index > 0) GroupDivider()
                ListRow(
                    title = entry.label(),
                    monospaceTitle = true,
                    showChevron = false,
                    trailing = {
                        IconButton(onClick = { onRemove(entry) }, enabled = enabled) {
                            Icon(painter = painterResource(R.drawable.close_24px), contentDescription = stringResource(R.string.net_cdn_remove_entry))
                        }
                    }
                )
            }
        }
    }
}

// =============================================================================================
// Dialoge
// =============================================================================================

// Modus wählen, bevor ein Record über das CDN geleitet wird
@Composable
fun CdnEnableRecordDialog(
    record: Record,
    onConfirm: (CdnRecordMode) -> Unit,
    onDismiss: () -> Unit
) {
    var mode by remember { mutableStateOf(CdnRecordMode.FULL) }
    ActionSheet(
        title = stringResource(R.string.net_cdn_route),
        onDismiss = onDismiss,
        confirmLabel = stringResource(R.string.net_enable),
        onConfirm = { onConfirm(mode) }
    ) {
        Text(record.cdnTitle(), style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
        CdnRecordMode.entries.forEach { option ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .selectable(selected = mode == option, role = Role.RadioButton) { mode = option },
                verticalAlignment = Alignment.Top
            ) {
                RadioButton(selected = mode == option, onClick = null, modifier = Modifier.padding(top = 4.dp, end = 8.dp))
                Column {
                    Text(option.modeTitle(), style = MaterialTheme.typography.bodyLarge)
                    Text(
                        option.modeDescription(),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
        Text(
            stringResource(R.string.net_cdn_route_hint),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

// IP oder Netz (CIDR) für die Zugriffsliste
@Composable
fun CdnAddAddressDialog(onConfirm: (String) -> Unit, onDismiss: () -> Unit) {
    var address by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<Int?>(null) }
    ActionSheet(
        title = stringResource(R.string.net_cdn_add_acl),
        onDismiss = onDismiss,
        confirmLabel = stringResource(R.string.net_add),
        onConfirm = {
            val problem = addressError(address)
            if (problem != null) error = problem else onConfirm(address.trim())
        }
    ) {
        FormTextField(
            label = stringResource(R.string.net_cdn_ip_or_net),
            value = address,
            onValue = { address = it; error = null },
            placeholder = "203.0.113.0/24",
            supporting = error?.let { stringResource(it) } ?: stringResource(R.string.net_cdn_ip_hint)
        )
    }
}
