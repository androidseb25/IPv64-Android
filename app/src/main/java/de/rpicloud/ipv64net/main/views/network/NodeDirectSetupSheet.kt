package de.rpicloud.ipv64net.main.views.network

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import de.rpicloud.ipv64net.R
import de.rpicloud.ipv64net.main.views.common.ActionSheet
import de.rpicloud.ipv64net.main.views.common.GroupDivider
import de.rpicloud.ipv64net.main.views.common.ListGroup
import de.rpicloud.ipv64net.main.views.common.ListRow
import de.rpicloud.ipv64net.models.User
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

private sealed interface SetupScan {
    data object Idle : SetupScan
    data object Scanning : SetupScan
    data class Done(val found: List<FoundNode>) : SetupScan
}

/** Einführung in den direkten Zugang: Vorteile, Suche nach Nodes im WLAN, Verbinden (oder Adresse manuell eingeben). */
@Composable
fun NodeDirectSetupSheet(onDismiss: () -> Unit, onSaved: (String) -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val uriHandler = LocalUriHandler.current
    var scan by remember { mutableStateOf<SetupScan>(SetupScan.Idle) }
    var scanJob by remember { mutableStateOf<Job?>(null) }
    // Zu verbindende Node; "" = manuelle Eingabe
    var target by remember { mutableStateOf<String?>(null) }

    fun startScan() {
        scanJob?.cancel()
        scan = SetupScan.Scanning
        scanJob = scope.launch { scan = SetupScan.Done(NodeScanner.scan(ctx)) }
    }

    ActionSheet(title = stringResource(R.string.net_loc_connect_directly), onDismiss = onDismiss) {
        Text(stringResource(R.string.net_direct_hero), style = MaterialTheme.typography.titleMedium)
        Text(
            stringResource(R.string.net_direct_hero_sub),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        ListGroup {
            ListRow(stringResource(R.string.net_direct_b_live), subtitle = stringResource(R.string.net_direct_b_live_sub), icon = R.drawable.monitor_heart_24px, showChevron = false)
            GroupDivider(56.dp)
            ListRow(stringResource(R.string.net_direct_b_logs), subtitle = stringResource(R.string.net_direct_b_logs_sub), icon = R.drawable.ecg_heart_24px, showChevron = false)
            GroupDivider(56.dp)
            ListRow(stringResource(R.string.net_direct_b_modules), subtitle = stringResource(R.string.net_direct_b_modules_sub), icon = R.drawable.tune_24px, showChevron = false)
            GroupDivider(56.dp)
            ListRow(stringResource(R.string.net_direct_b_proxy), subtitle = stringResource(R.string.net_direct_b_proxy_sub), icon = R.drawable.dns_24px, showChevron = false)
        }
        Text(stringResource(R.string.net_direct_find), style = MaterialTheme.typography.titleMedium)
        when (val s = scan) {
            SetupScan.Idle -> {
                Button(onClick = ::startScan, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.net_direct_search)) }
                Hint(stringResource(R.string.net_direct_search_hint))
            }
            SetupScan.Scanning -> Row(
                Modifier.fillMaxWidth().padding(vertical = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                CircularProgressIndicator(strokeWidth = 2.dp)
                Text(stringResource(R.string.net_direct_searching), color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            is SetupScan.Done -> {
                // Verbundene Nodes fallen aus der Liste; das ist nicht "keine Node gefunden"
                val owner = User.current?.id?.toString().orEmpty()
                val connected = LocalNodeStore.list(ctx, owner).mapNotNull { LocalNodeStore.get(ctx, it)?.first }.toSet()
                val fresh = s.found.filter { it.apiUrl !in connected }
                if (fresh.isEmpty()) {
                    Hint(stringResource(if (s.found.isEmpty()) R.string.net_direct_none else R.string.net_direct_all_connected))
                    OutlinedButton(onClick = ::startScan, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.net_direct_again)) }
                } else {
                    fresh.forEach { FoundNodeCard(it, onOpen = { uriHandler.openUri(it.webUrl) }, onConnect = { target = it.apiUrl }) }
                    Hint(stringResource(R.string.net_direct_steps))
                }
            }
        }
        TextButton(onClick = { target = "" }, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.net_direct_manual)) }
    }

    target?.let { url ->
        NodeLocalSheet(null, initialUrl = url.ifEmpty { null }, onDismiss = { target = null }, onSaved = { target = null; onSaved(it) })
    }
}

@Composable
private fun Hint(text: String) =
    Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)

@Composable
private fun FoundNodeCard(node: FoundNode, onOpen: () -> Unit, onConnect: () -> Unit) {
    ListGroup {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Column {
                Text("Node64", style = MaterialTheme.typography.titleMedium)
                Text(
                    listOfNotNull(node.version?.let { "v$it" }, node.host).joinToString(" · "),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = onOpen) { Text(stringResource(R.string.net_direct_open_web)) }
                Button(onClick = onConnect) { Text(stringResource(R.string.net_loc_connect)) }
            }
        }
    }
}
