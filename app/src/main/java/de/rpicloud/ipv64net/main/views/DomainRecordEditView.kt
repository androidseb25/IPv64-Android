package de.rpicloud.ipv64net.main.views

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.ui.res.stringResource
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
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
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import androidx.navigation.NavHostController
import de.rpicloud.ipv64net.R
import de.rpicloud.ipv64net.helper.DomainCache
import de.rpicloud.ipv64net.helper.IPv64Client
import de.rpicloud.ipv64net.helper.NavKeys
import de.rpicloud.ipv64net.helper.formatGermanTime
import de.rpicloud.ipv64net.helper.ipv64Retrying
import de.rpicloud.ipv64net.helper.rememberNavArg
import de.rpicloud.ipv64net.main.views.common.EmptyState
import de.rpicloud.ipv64net.main.views.common.GroupDivider
import de.rpicloud.ipv64net.main.views.common.InfoRow
import de.rpicloud.ipv64net.main.views.common.ListGroup
import de.rpicloud.ipv64net.main.views.common.RequestStateHost
import de.rpicloud.ipv64net.main.views.common.ScreenScaffold
import de.rpicloud.ipv64net.main.views.common.rememberRequestState
import de.rpicloud.ipv64net.main.views.common.FormSection
import de.rpicloud.ipv64net.main.views.common.GroupRowPadding
import de.rpicloud.ipv64net.models.Tab
import de.rpicloud.ipv64net.models.Tabs
import de.rpicloud.ipv64net.models.isLocked
import de.rpicloud.ipv64net.models.label
import de.rpicloud.ipv64net.models.lockReason
import de.sr.ipv64.model.Record
import de.sr.ipv64.model.RecordType

/**
 * Bearbeiten eines DNS-Records (Typ, Präfix, Inhalt). Der Record kommt aus dem DomainCache, sonst per
 * records.get (1 Anfrage). Gespeichert werden nur geänderte Felder; danach wird der DomainCache der Domain
 * verworfen, damit die Detailansicht den (ggf. neu angelegten) Record lädt.
 */
@Composable
fun DomainRecordEditView(navController: NavHostController, mainPadding: PaddingValues) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val req = rememberRequestState()
    val keyboard = LocalSoftwareKeyboardController.current
    val recordId = navController.rememberNavArg<String>(NavKeys.EDIT_RECORD_ID).orEmpty()
    val domain = navController.rememberNavArg<String>(NavKeys.EDIT_RECORD_DOMAIN).orEmpty()

    var original by remember { mutableStateOf<Record?>(null) }
    var type by rememberSaveable { mutableStateOf(RecordType.A) }
    var prefix by rememberSaveable { mutableStateOf("") }
    var content by rememberSaveable { mutableStateOf("") }
    var initialized by rememberSaveable { mutableStateOf(false) }

    fun apply(record: Record) {
        original = record
        if (!initialized) {
            type = record.type ?: RecordType.A
            prefix = record.prefix?.takeIf { it != "@" }.orEmpty()
            content = record.content.orEmpty()
            initialized = true
        }
    }

    fun load() {
        if (recordId.isEmpty()) return
        val cached = if (domain.isNotEmpty()) {
            DomainCache.get(domain)?.records?.firstOrNull { it.id?.toString() == recordId }
        } else null
        if (cached != null) {
            apply(cached)
            return
        }
        req.launch(scope, retry = { load() }) {
            apply(ipv64Retrying { IPv64Client.get(ctx).records.get(recordId) })
        }
    }

    val orig = original
    val locked = orig?.isLocked == true
    val origPrefix = orig?.prefix?.takeIf { it != "@" }.orEmpty()
    val typeChanged = orig != null && type != orig.type
    val prefixChanged = orig != null && prefix.trim() != origPrefix
    val contentChanged = orig != null && content.trim() != orig.content.orEmpty()
    val isIpType = orig?.type == RecordType.A || orig?.type == RecordType.AAAA
    // Nur der Inhalt eines A/AAAA-Records ändert sich → ID und Token bleiben; sonst wird der Record ersetzt
    val replaces = typeChanged || prefixChanged || (contentChanged && !isIpType)
    val canSave = orig != null && !locked && content.isNotBlank() && !req.isBusy

    fun save() {
        keyboard?.hide()
        val o = original ?: return
        if (!canSave) return
        if (!typeChanged && !prefixChanged && !contentChanged) {
            navController.popBackStack()
            return
        }
        req.launch(scope, spinner = ctx.getString(R.string.dom_saving)) {
            ipv64Retrying {
                IPv64Client.get(ctx).records.update(
                    recordId,
                    type = if (typeChanged) type else null,
                    prefix = if (prefixChanged) prefix.trim() else null,
                    content = if (contentChanged) content.trim() else null
                )
            }
            // Der Record kann eine neue ID bekommen haben: Domain beim nächsten Öffnen neu laden
            setOfNotNull(o.domain, domain).filter { it.isNotEmpty() }.forEach { DomainCache.invalidate(it) }
            navController.popBackStack()
        }
    }

    LaunchedEffect(Unit) { load() }

    ScreenScaffold(
        title = Tabs.getLabel(Tab.domain_record_edit),
        navController = navController,
        mainPadding = mainPadding,
        actions = {
            IconButton(onClick = { save() }, enabled = canSave) {
                Icon(painter = painterResource(id = R.drawable.save_24px), contentDescription = stringResource(R.string.dom_save))
            }
        }
    ) {
        if (recordId.isEmpty()) {
            EmptyState(stringResource(R.string.dom_no_record_selected))
        } else LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            if (orig != null) {
                item {
                    ListGroup {
                        InfoRow(stringResource(R.string.dom_name), orig.fqdn ?: listOfNotNull(origPrefix.ifEmpty { null }, domain.ifEmpty { null }).joinToString("."), GroupRowPadding)
                        GroupDivider()
                        InfoRow("TTL", orig.ttl?.let { "$it s" }, GroupRowPadding)
                        orig.state?.let { GroupDivider(); InfoRow(stringResource(R.string.dom_state), it.label, GroupRowPadding) }
                        if (orig.pendingDns == true) { GroupDivider(); InfoRow(stringResource(R.string.dom_dns), stringResource(R.string.dom_change_propagating), GroupRowPadding) }
                        orig.updatedAt?.let { GroupDivider(); InfoRow(stringResource(R.string.dom_last_update), it.formatGermanTime(), GroupRowPadding) }
                    }
                }
                if (locked) {
                    item {
                        FormSection(stringResource(R.string.dom_locked)) {
                            Text(orig.lockReason ?: stringResource(R.string.dom_record_cannot_edit), style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                }
                item {
                    FormSection(stringResource(R.string.dom_record)) {
                        FormDropdown(
                            label = stringResource(R.string.dom_type),
                            value = type,
                            options = RecordType.entries.toList(),
                            labelOf = { it.value },
                            onSelect = { type = it },
                            enabled = !locked
                        )
                        FormTextField(
                            label = stringResource(R.string.dom_prefix),
                            value = prefix,
                            onValue = { prefix = it.trim() },
                            placeholder = stringResource(R.string.dom_ph_prefix_www),
                            supporting = stringResource(R.string.dom_empty_is_domain),
                            enabled = !locked
                        )
                        FormTextField(
                            label = stringResource(R.string.dom_value),
                            value = content,
                            onValue = { content = it },
                            placeholder = stringResource(R.string.dom_ph_record_value),
                            supporting = if (content.isBlank()) stringResource(R.string.dom_required) else null,
                            singleLine = type != RecordType.TXT,
                            enabled = !locked
                        )
                    }
                }
                if (!locked) {
                    item {
                        Text(
                            if (replaces) stringResource(R.string.dom_replaces_hint)
                            else stringResource(R.string.dom_keeps_hint),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
    }

    RequestStateHost(req)
}
