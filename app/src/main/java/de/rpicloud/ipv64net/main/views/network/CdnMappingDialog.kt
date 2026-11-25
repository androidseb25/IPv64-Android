package de.rpicloud.ipv64net.main.views.network

import de.rpicloud.ipv64net.R
import androidx.compose.ui.res.stringResource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import de.rpicloud.ipv64net.main.views.common.ActionSheet
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import de.rpicloud.ipv64net.main.views.FormDropdown
import de.rpicloud.ipv64net.main.views.FormNumberField
import de.rpicloud.ipv64net.main.views.FormTextField
import de.rpicloud.ipv64net.main.views.common.SectionHeader
import de.sr.ipv64.model.CreateCdnMappingRequest
import de.sr.ipv64.model.CdnTransport
import de.sr.ipv64.model.Record

private val LISTEN_PORTS = 50000..62000

/**
 * Dialog zum Anlegen eines Port-Mappings. [records] sind nur Records, die über das CDN laufen.
 * Ohne öffentlichen Port vergibt der Server einen freien zwischen 50000 und 62000.
 */
@Composable
fun CdnMappingDialog(
    records: List<Record>,
    onConfirm: (CreateCdnMappingRequest) -> Unit,
    onDismiss: () -> Unit
) {
    if (records.isEmpty()) {
        AlertDialog(
            onDismissRequest = onDismiss,
            title = { Text(stringResource(R.string.net_map_add_title)) },
            text = { Text(stringResource(R.string.net_map_no_record)) },
            confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.net_ok)) } }
        )
        return
    }

    var record by remember { mutableStateOf(records.first()) }
    var name by remember { mutableStateOf("") }
    var targetPort by remember { mutableStateOf("") }
    var listenPort by remember { mutableStateOf("") }
    var transport by remember { mutableStateOf(CdnTransport.TCP) }
    var targetError by remember { mutableStateOf<String?>(null) }
    var listenError by remember { mutableStateOf<String?>(null) }

    val portErr = stringResource(R.string.net_map_port_err)
    val listenErrText = stringResource(R.string.net_map_listen_err, LISTEN_PORTS.first, LISTEN_PORTS.last)
    fun submit() {
        val target = parsePort(targetPort)
        if (target == null) {
            targetError = portErr
            return
        }
        var listen: Int? = null
        if (listenPort.isNotBlank()) {
            listen = parsePort(listenPort, LISTEN_PORTS)
            if (listen == null) {
                listenError = listenErrText
                return
            }
        }
        val ref = record.cdnRef() ?: return
        onConfirm(
            CreateCdnMappingRequest(
                record = ref,
                targetPort = target,
                transport = transport,
                name = name.trim().takeIf { it.isNotEmpty() },
                listenPort = listen
            )
        )
    }

    ActionSheet(title = stringResource(R.string.net_map_add_title), onDismiss = onDismiss, confirmLabel = stringResource(R.string.net_add), onConfirm = { submit() }) {
        Text(
            stringResource(R.string.net_map_intro),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        SectionHeader(stringResource(R.string.net_map_target))
        FormDropdown(
            label = stringResource(R.string.net_map_target_record),
            value = record,
            options = records,
            labelOf = { it.cdnTitle() },
            onSelect = { record = it }
        )
        FormNumberField(
            label = stringResource(R.string.net_map_target_port),
            value = targetPort,
            onValue = { targetPort = it; targetError = null },
            supporting = targetError
        )
        FormDropdown(
            label = stringResource(R.string.net_map_protocol),
            value = transport,
            options = CdnTransport.entries.toList(),
            labelOf = { it.transportLabel() },
            onSelect = { transport = it }
        )
        SectionHeader(stringResource(R.string.net_optional))
        FormNumberField(
            label = stringResource(R.string.net_map_public_port),
            value = listenPort,
            onValue = { listenPort = it; listenError = null },
            supporting = listenError
                ?: stringResource(R.string.net_map_public_hint, LISTEN_PORTS.first, LISTEN_PORTS.last)
        )
        FormTextField(
            label = stringResource(R.string.net_name_optional),
            value = name,
            onValue = { name = it }
        )
    }
}
