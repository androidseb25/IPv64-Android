package de.rpicloud.ipv64net.main.views.network

import androidx.compose.ui.res.stringResource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import de.rpicloud.ipv64net.R
import de.rpicloud.ipv64net.helper.formatGermanTime
import de.rpicloud.ipv64net.helper.myIp
import de.rpicloud.ipv64net.main.views.FormTextField
import de.rpicloud.ipv64net.main.views.common.EmptyState
import de.rpicloud.ipv64net.main.views.common.GroupDivider
import de.rpicloud.ipv64net.main.views.common.ListGroup
import de.rpicloud.ipv64net.main.views.common.ListRow
import de.rpicloud.ipv64net.main.views.common.SectionHeader
import de.rpicloud.ipv64net.main.views.common.StatusChip
import de.rpicloud.ipv64net.main.views.common.InfoGroup
import de.rpicloud.ipv64net.main.views.common.InfoItem
import de.rpicloud.ipv64net.main.views.common.GroupText
import de.sr.ipv64.model.Dns64Blocklist
import de.sr.ipv64.model.Dns64Client
import de.sr.ipv64.model.Dns64Rule
import de.sr.ipv64.model.Dns64RuleAction
import de.sr.ipv64.model.Dns64Server
import de.sr.ipv64.model.Dns64Source
import de.sr.ipv64.model.Dns64SourceKind
import de.sr.ipv64.model.IpFamily
import kotlinx.coroutines.launch

// =============================================================================================
// Listenzeile
// =============================================================================================

// Zeile der Client-Liste (für eine ListGroup): nur Daten aus der Liste, keine Einzelabfragen
@Composable
fun Dns64Row(client: Dns64Client, onClick: (Dns64Client) -> Unit) {
    val filter = if (client.blockingEnabled == true) {
        if (client.blocklists.isEmpty()) stringResource(R.string.net_dns64_filtering_on) else stringResource(R.string.net_dns64_filtering_list, client.blocklists.joinToString(", ") { it.value })
    } else stringResource(R.string.net_dns64_filtering_off)
    val total = client.queriesTotal
    ListRow(
        title = client.displayName(),
        subtitle = if (total != null) stringResource(R.string.net_dns64_row_queries, filter, total, client.queriesBlocked ?: 0) else filter,
        trailing = { StatusChip(client.state.dns64Label(), client.state.dns64Color()) },
        onClick = { onClick(client) }
    )
}

// =============================================================================================
// Detail-Abschnitte (LazyListScope-Erweiterungen, Schlüssel sind eindeutig)
// =============================================================================================

// Kopf: Name, Zustand, Fortschritt und Statistik
fun LazyListScope.dns64HeaderItem(client: Dns64Client) {
    item(key = "dns64_header") {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            val total = client.queriesTotal
            val blocked = client.queriesBlocked
            ListGroup {
                ListRow(
                    title = client.displayName(),
                    subtitle = if (client.blockingEnabled == true) stringResource(R.string.net_dns64_filtering_on) else stringResource(R.string.net_dns64_filtering_off),
                    trailing = { StatusChip(client.state.dns64Label(), client.state.dns64Color()) }
                )
                if (client.isApplying()) {
                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp))
                    GroupText(stringResource(R.string.net_dns64_applying_info))
                }
            }
            InfoGroup(
                title = stringResource(R.string.net_details),
                rows = listOfNotNull(
                    InfoItem(stringResource(R.string.net_dns64_client_id), client.clientId, copyable = true, monospace = true),
                    InfoItem(stringResource(R.string.net_dns64_queries), total?.toString()),
                    blocked?.let {
                        val share = if (total != null && total > 0) " (${it * 100 / total} %)" else ""
                        InfoItem(stringResource(R.string.net_dns64_blocked_queries), "$it$share")
                    },
                    InfoItem(stringResource(R.string.net_created), client.createdAt?.formatGermanTime())
                )
            )
        }
    }
}

// Resolver-Endpunkte; [onUsePrivateDns] bekommt den gewählten Server (kopiert DoT-Host und öffnet Einstellungen)
fun LazyListScope.dns64ResolverItems(client: Dns64Client, onUsePrivateDns: (Dns64Server) -> Unit) {
    item(key = "resolver_header") { SectionHeader(stringResource(R.string.net_dns64_resolver_endpoints), Modifier.padding(start = 4.dp)) }
    if (client.servers.isEmpty()) {
        item(key = "resolver_empty") {
            EmptyState(
                if (client.isApplying()) stringResource(R.string.net_dns64_resolver_soon)
                else stringResource(R.string.net_dns64_no_servers)
            )
        }
        return
    }
    if (client.servers.any { !it.dot.isNullOrBlank() }) {
        item(key = "resolver_hint") {
            Column(modifier = Modifier.padding(horizontal = 4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(stringResource(R.string.net_dns64_use_private), style = MaterialTheme.typography.titleSmall)
                Text(
                    stringResource(R.string.net_dns64_private_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
    items(client.servers.size, key = { "server_$it" }) { index ->
        ServerCard(client.servers[index], index, onUsePrivateDns)
    }
}

@Composable
private fun ServerCard(server: Dns64Server, index: Int, onUsePrivateDns: (Dns64Server) -> Unit) {
    var stamps by rememberSaveable(index) { mutableStateOf(false) }
    val s = server.stamps
    val hasStamps = s != null && (!s.doh.isNullOrBlank() || !s.dot.isNullOrBlank() || !s.doq.isNullOrBlank())
    val facts = listOfNotNull(
        server.dot?.takeIf { it.isNotBlank() }?.let { InfoItem(stringResource(R.string.net_dns64_dot_host), it, copyable = true, monospace = true) },
        server.doh?.takeIf { it.isNotBlank() }?.let { InfoItem(stringResource(R.string.net_dns64_doh), it, copyable = true, monospace = true) },
        server.doq?.takeIf { it.isNotBlank() }?.let { InfoItem(stringResource(R.string.net_dns64_doq), it, copyable = true, monospace = true) },
        server.ipv6?.takeIf { it.isNotBlank() }?.let { InfoItem(stringResource(R.string.net_dns64_personal_ipv6), it, copyable = true, monospace = true) },
        server.ipv4Shared?.takeIf { it.isNotBlank() }?.let { InfoItem(stringResource(R.string.net_dns64_shared_ipv4), it, copyable = true, monospace = true) },
        server.ipv6Shared?.takeIf { it.isNotBlank() }?.let { InfoItem(stringResource(R.string.net_dns64_shared_ipv6), it, copyable = true, monospace = true) }
    ) + if (hasStamps && stamps) listOfNotNull(
        s?.doh?.takeIf { it.isNotBlank() }?.let { InfoItem(stringResource(R.string.net_dns64_doh_stamp), it, copyable = true, monospace = true) },
        s?.dot?.takeIf { it.isNotBlank() }?.let { InfoItem(stringResource(R.string.net_dns64_dot_stamp), it, copyable = true, monospace = true) },
        s?.doq?.takeIf { it.isNotBlank() }?.let { InfoItem(stringResource(R.string.net_dns64_doq_stamp), it, copyable = true, monospace = true) }
    ) else emptyList()
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        InfoGroup(title = server.displayName(index), rows = facts)
        if (!server.dot.isNullOrBlank()) {
            FilledTonalButton(onClick = { onUsePrivateDns(server) }, modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.net_dns64_use_private))
            }
        }
        if (hasStamps) {
            TextButton(onClick = { stamps = !stamps }) {
                Icon(
                    painter = painterResource(if (stamps) R.drawable.expand_less_24px else R.drawable.expand_more_24px),
                    contentDescription = null
                )
                Text(if (stamps) stringResource(R.string.net_dns64_hide_stamps) else stringResource(R.string.net_dns64_show_stamps), modifier = Modifier.padding(start = 4.dp))
            }
        }
    }
}

// Filter und Blocklisten
fun LazyListScope.dns64FilteringItems(
    client: Dns64Client,
    unavailable: Set<Dns64Blocklist>,
    enabled: Boolean,
    onBlocking: (Boolean) -> Unit,
    onBlocklist: (Dns64Blocklist, Boolean) -> Unit
) {
    item(key = "filter_card") {
        ListGroup(title = stringResource(R.string.net_dns64_filtering)) {
            SwitchRow(
                label = stringResource(R.string.net_dns64_filtering),
                checked = client.blockingEnabled == true,
                onChange = onBlocking,
                supporting = stringResource(R.string.net_dns64_filtering_desc),
                enabled = enabled
            )
            Dns64Blocklist.entries.forEach { list ->
                GroupDivider()
                val notInPlan = list in unavailable
                SwitchRow(
                    label = list.dns64Title(),
                    checked = list in client.blocklists,
                    onChange = { onBlocklist(list, it) },
                    supporting = list.dns64Description() + when {
                        notInPlan -> stringResource(R.string.net_dns64_bl_not_plan_suffix)
                        list.isPaidOnly() -> stringResource(R.string.net_dns64_bl_paid_suffix)
                        else -> ""
                    },
                    enabled = enabled && !notInPlan
                )
            }
        }
    }
}

// Zeile mit Schalter (für eine ListGroup)
@Composable
private fun SwitchRow(label: String, checked: Boolean, onChange: (Boolean) -> Unit, supporting: String, enabled: Boolean) {
    ListRow(
        title = label,
        subtitle = supporting,
        subtitleMaxLines = 4,
        enabled = enabled,
        showChevron = false,
        trailing = { Switch(checked = checked, onCheckedChange = onChange, enabled = enabled) },
        onClick = { onChange(!checked) }
    )
}

// Eigene Erlauben-/Sperren-Regeln
fun LazyListScope.dns64RuleItems(
    client: Dns64Client,
    enabled: Boolean,
    onAdd: () -> Unit,
    onDelete: (Dns64Rule) -> Unit
) {
    item(key = "rules_header") { Dns64SectionRow(stringResource(R.string.net_dns64_rules), stringResource(R.string.net_dns64_add_rule), enabled, onAdd) }
    if (client.rules.isEmpty()) {
        item(key = "rules_empty") { EmptyState(stringResource(R.string.net_dns64_no_rules)) }
        return
    }
    item(key = "rules_list") {
        ListGroup {
            client.rules.forEachIndexed { index, rule ->
                if (index > 0) GroupDivider()
                ListRow(
                    title = rule.domain.orEmpty().ifBlank { stringResource(R.string.net_dns64_unknown_domain) },
                    showChevron = false,
                    trailing = {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            StatusChip(rule.action.dns64ActionLabel(), rule.action.dns64ActionColor())
                            if (rule.state == de.sr.ipv64.model.Dns64State.APPLYING) {
                                StatusChip(stringResource(R.string.net_dns64_state_applying), rule.state.dns64Color())
                            }
                            IconButton(onClick = { onDelete(rule) }, enabled = enabled && rule.id != null) {
                                Icon(painter = painterResource(R.drawable.delete_24px), contentDescription = stringResource(R.string.net_dns64_del_rule_cd))
                            }
                        }
                    }
                )
            }
        }
    }
}

// Quell-Adressen: feste IPs und DynDNS-Records (je höchstens 5)
fun LazyListScope.dns64SourceItems(
    client: Dns64Client,
    enabled: Boolean,
    onAddIp: () -> Unit,
    onAddRecord: () -> Unit,
    onDelete: (Dns64Source) -> Unit
) {
    val ips = client.sources.ofKind(Dns64SourceKind.IP)
    val records = client.sources.ofKind(Dns64SourceKind.RECORD)

    item(key = "sources_header") { SectionHeader(stringResource(R.string.net_dns64_sources), Modifier.padding(start = 4.dp)) }
    item(key = "sources_hint") {
        Text(
            stringResource(R.string.net_dns64_sources_hint),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 4.dp)
        )
    }

    item(key = "sources_ip_header") {
        Dns64SectionRow(
            stringResource(R.string.net_dns64_fixed_ips, ips.size, DNS64_MAX_SOURCES_PER_KIND), stringResource(R.string.net_dns64_add_ip),
            enabled && ips.size < DNS64_MAX_SOURCES_PER_KIND, onAddIp
        )
    }
    if (ips.isEmpty()) item(key = "sources_ip_empty") { EmptyState(stringResource(R.string.net_dns64_no_ips)) }
    else item(key = "sources_ip_list") { Dns64SourceGroup(ips, enabled, onDelete) }

    item(key = "sources_record_header") {
        Dns64SectionRow(
            stringResource(R.string.net_dns64_dyn_records, records.size, DNS64_MAX_SOURCES_PER_KIND), stringResource(R.string.net_dns64_add_record),
            enabled && records.size < DNS64_MAX_SOURCES_PER_KIND, onAddRecord
        )
    }
    if (records.isEmpty()) item(key = "sources_record_empty") { EmptyState(stringResource(R.string.net_dns64_no_records)) }
    else item(key = "sources_record_list") { Dns64SourceGroup(records, enabled, onDelete) }
}

@Composable
private fun Dns64SourceGroup(sources: List<Dns64Source>, enabled: Boolean, onDelete: (Dns64Source) -> Unit) {
    ListGroup {
        sources.forEachIndexed { index, source ->
            if (index > 0) GroupDivider()
            ListRow(
                title = source.displayText(),
                subtitle = source.address?.takeIf { !source.fqdn.isNullOrBlank() && it.isNotBlank() },
                showChevron = false,
                trailing = {
                    IconButton(onClick = { onDelete(source) }, enabled = enabled && source.id != null) {
                        Icon(painter = painterResource(R.drawable.delete_24px), contentDescription = stringResource(R.string.net_dns64_del_src_cd))
                    }
                }
            )
        }
    }
}

@Composable
private fun Dns64SectionRow(title: String, addLabel: String, addEnabled: Boolean, onAdd: () -> Unit) {
    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        SectionHeader(title, modifier = Modifier.weight(1f).padding(start = 4.dp))
        TextButton(onClick = onAdd, enabled = addEnabled) {
            Icon(painter = painterResource(R.drawable.add_24px), contentDescription = null)
            Text(addLabel, modifier = Modifier.padding(start = 4.dp))
        }
    }
}

// =============================================================================================
// Dialoge
// =============================================================================================

// Name eingeben (Anlegen: optional, Umbenennen: Pflicht)
@Composable
fun Dns64NameDialog(
    title: String,
    initial: String,
    confirmLabel: String,
    required: Boolean,
    onConfirm: (String) -> Unit,
    onDismiss: () -> Unit
) {
    var name by remember { mutableStateOf(initial) }
    val trimmed = name.trim()
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            FormTextField(
                label = if (required) stringResource(R.string.net_name) else stringResource(R.string.net_name_optional),
                value = name,
                onValue = { name = it },
                placeholder = stringResource(R.string.net_dns64_name_example)
            )
        },
        confirmButton = {
            TextButton(onClick = { onConfirm(trimmed) }, enabled = !required || trimmed.isNotEmpty()) { Text(confirmLabel) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.net_cancel)) } }
    )
}

// Regel hinzufügen: Domain und Aktion
@Composable
fun Dns64RuleDialog(
    existingDomains: Set<String>,
    onConfirm: (domain: String, action: Dns64RuleAction) -> Unit,
    onDismiss: () -> Unit
) {
    var domain by remember { mutableStateOf("") }
    var action by remember { mutableStateOf(Dns64RuleAction.BLOCK) }
    val normalized = normalizeDns64Domain(domain)
    val duplicate = normalized != null && normalized in existingDomains
    val error = when {
        domain.isNotBlank() && normalized == null -> stringResource(R.string.net_dns64_domain_err)
        duplicate -> stringResource(R.string.net_dns64_rule_dup)
        else -> null
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.net_dns64_add_rule_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                FormTextField(
                    label = stringResource(R.string.net_domain),
                    value = domain,
                    onValue = { domain = it },
                    placeholder = "example.com",
                    supporting = error
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Dns64RuleAction.entries.forEach { a ->
                        FilterChip(
                            selected = action == a,
                            onClick = { action = a },
                            label = { Text(a.dns64ActionLabel()) }
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = { normalized?.let { onConfirm(it, action) } },
                enabled = normalized != null && !duplicate
            ) { Text(stringResource(R.string.net_add)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.net_cancel)) } }
    )
}

// Feste IP als Quelle hinzufügen, mit "Meine IP"-Schnellauswahl
@Composable
fun Dns64IpDialog(
    existingIps: Set<String>,
    onConfirm: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val scope = rememberCoroutineScope()
    var ip by remember { mutableStateOf("") }
    var loading by remember { mutableStateOf(false) }
    var lookupFailed by remember { mutableStateOf(false) }
    val trimmed = ip.trim()
    val valid = isIpLiteral(trimmed)
    val duplicate = valid && trimmed in existingIps
    val error = when {
        trimmed.isNotEmpty() && !valid -> stringResource(R.string.net_addr_invalid)
        duplicate -> stringResource(R.string.net_dns64_src_dup)
        lookupFailed -> stringResource(R.string.net_dns64_ip_lookup_failed)
        else -> null
    }

    fun fill(family: IpFamily) {
        if (loading) return
        loading = true
        lookupFailed = false
        scope.launch {
            try {
                val found = myIp(family)
                if (found != null) ip = found else lookupFailed = true
            } finally {
                loading = false
            }
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.net_dns64_add_ip_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                FormTextField(
                    label = stringResource(R.string.net_ip_address),
                    value = ip,
                    onValue = { ip = it; lookupFailed = false },
                    placeholder = "203.0.113.10",
                    supporting = error
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = { fill(IpFamily.IPV4) }, enabled = !loading) { Text(stringResource(R.string.net_dns64_my_ipv4)) }
                    OutlinedButton(onClick = { fill(IpFamily.IPV6) }, enabled = !loading) { Text(stringResource(R.string.net_dns64_my_ipv6)) }
                }
                if (loading) LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
            }
        },
        confirmButton = {
            TextButton(onClick = { onConfirm(trimmed) }, enabled = valid && !duplicate && !loading) { Text(stringResource(R.string.net_add)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.net_cancel)) } }
    )
}
