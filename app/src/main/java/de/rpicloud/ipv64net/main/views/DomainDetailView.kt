package de.rpicloud.ipv64net.main.views

import android.annotation.SuppressLint
import androidx.compose.ui.res.stringResource
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.key
import androidx.compose.ui.res.colorResource
import de.rpicloud.ipv64net.main.views.common.ActionTile
import de.rpicloud.ipv64net.main.views.common.GroupDivider
import de.rpicloud.ipv64net.main.views.common.ListGroup
import de.rpicloud.ipv64net.main.views.common.ListRow
import de.rpicloud.ipv64net.main.views.common.StatusChip
import androidx.compose.material3.Card
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavHostController
import de.rpicloud.ipv64net.R
import de.rpicloud.ipv64net.helper.AccountCache
import de.rpicloud.ipv64net.helper.DomainCache
import de.rpicloud.ipv64net.helper.DomainListCache
import de.rpicloud.ipv64net.helper.IPv64Client
import de.rpicloud.ipv64net.helper.IPv64Context
import de.rpicloud.ipv64net.helper.NavKeys
import de.rpicloud.ipv64net.helper.copyText
import de.rpicloud.ipv64net.helper.formatGermanTime
import de.rpicloud.ipv64net.helper.ipv64Request
import de.rpicloud.ipv64net.helper.ipv64Retrying
import de.rpicloud.ipv64net.helper.myIp
import de.rpicloud.ipv64net.helper.navigateWithArgs
import de.rpicloud.ipv64net.main.views.common.ConfirmDialog
import de.rpicloud.ipv64net.main.views.common.EmptyState
import de.rpicloud.ipv64net.main.views.common.InfoRow
import de.rpicloud.ipv64net.main.views.common.RefreshableList
import de.rpicloud.ipv64net.main.views.common.RequestStateHost
import de.rpicloud.ipv64net.main.views.common.ScreenScaffold
import de.rpicloud.ipv64net.main.views.common.rememberRequestState
import de.rpicloud.ipv64net.main.views.common.GroupRowPadding
import de.rpicloud.ipv64net.models.IsWildcard
import de.rpicloud.ipv64net.models.NO_IPV4
import de.rpicloud.ipv64net.models.NO_IPV6
import de.rpicloud.ipv64net.models.Tab
import de.rpicloud.ipv64net.models.Tabs
import de.rpicloud.ipv64net.models.domainUpdateUrl
import de.rpicloud.ipv64net.models.isFailure
import de.rpicloud.ipv64net.models.isLocked
import de.rpicloud.ipv64net.models.knownIp
import de.rpicloud.ipv64net.models.label
import de.rpicloud.ipv64net.models.mismatchV4
import de.rpicloud.ipv64net.models.mismatchV6
import de.rpicloud.ipv64net.models.prefixLabel
import de.sr.ipv64.IPv64ApiException
import de.sr.ipv64.IPv64Exception
import de.sr.ipv64.model.DomainDetail
import de.sr.ipv64.model.IpFamily
import de.sr.ipv64.model.Record
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

@OptIn(ExperimentalLayoutApi::class)
@SuppressLint("UnrememberedGetBackStackEntry")
@Composable
fun DomainDetailView(navController: NavHostController, mainPadding: PaddingValues) {

    val ctx = LocalContext.current
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()
    val req = rememberRequestState()
    val haptics = LocalHapticFeedback.current

    var fabVisible by remember { mutableStateOf(true) }
    var refreshing by remember { mutableStateOf(false) }
    var selectedDomain by remember { mutableStateOf(DomainDetail()) }

    // Offene Dialoge
    var confirmAction by remember { mutableStateOf<DomainAction?>(null) }
    var recordToDelete by remember { mutableStateOf<Record?>(null) }
    var showDynDns by remember { mutableStateOf(false) }
    // Neue Update-URL nach dem Token-Wechsel (nur im Speicher, nicht im savedState)
    var rotatedUrl by remember { mutableStateOf<String?>(null) }

    var myV4 by remember { mutableStateOf(NO_IPV4) }
    var myV6 by remember { mutableStateOf(NO_IPV6) }
    val domainRoute = Tabs.getRoute(Tab.domains)
    val domainBackStackEntry = remember(domainRoute) {
        navController.getBackStackEntry(domainRoute)
    }
    // collectAsStateWithLifecycle pausiert das Sammeln, solange die UI gestoppt ist
    val domain by domainBackStackEntry.savedStateHandle.getStateFlow("SELECTED_DOMAIN", "").collectAsStateWithLifecycle()

    var domainJob by remember { mutableStateOf<Job?>(null) }

    var showNewRecord by remember { mutableStateOf(false) }

    fun getDomain(pull: Boolean = false) {
        if (domain.isEmpty()) return
        // Eine neue Anfrage ersetzt eine noch laufende
        domainJob?.cancel()
        if (pull) refreshing = true
        // Mit Cache-Treffer wird ohne Spinner im Hintergrund aktualisiert
        val silent = pull || DomainCache.get(domain) != null
        domainJob = req.launch(
            scope,
            spinner = if (silent) null else ctx.getString(R.string.dom_loading),
            retry = { getDomain() },
            onFinally = { refreshing = false }
        ) {
            try {
                val ipv64 = IPv64Client.get(ctx)
                val result = try {
                    ipv64Request { ipv64.domains.get(domain) }
                } catch (e: IPv64ApiException) {
                    // Rate-Limit: einmal nach der Wartezeit erneut versuchen
                    if (!e.isRateLimited) throw e
                    delay((e.retryAfterSeconds ?: 5) * 1000L)
                    ipv64Request { ipv64.domains.get(domain) }
                }
                DomainCache.put(domain, result)
                selectedDomain = result
            } catch (e: IPv64Exception) {
                // Abgelöste Anfrage: keinen Fehler anzeigen
                if (!isActive) return@launch
                throw e
            }
        }
    }

    fun getMyIPs() {
        // Die aktuellen IPs werden nur für den Vergleich mit den Records benötigt, Fehler sind daher unkritisch
        scope.launch { myV4 = myIp(IpFamily.IPV4) ?: NO_IPV4 }
        scope.launch { myV6 = myIp(IpFamily.IPV6) ?: NO_IPV6 }
    }

    fun deleteDomain() {
        if (domain.isEmpty()) return
        req.launch(
            scope,
            spinner = ctx.getString(R.string.dom_deleting),
            onError = { e ->
                // 409: Domain wird von einer aktiven DNS-Failover-Policy verwendet
                if (e is IPv64ApiException && e.isConflict) {
                    req.message(
                        ctx.getString(R.string.dom_cannot_delete_title),
                        e.detail ?: ctx.getString(R.string.dom_cannot_delete_failover),
                        R.drawable.warning_24px
                    )
                    true
                } else false
            }
        ) {
            ipv64Request { IPv64Client.get(ctx).domains.delete(domain) }
            DomainCache.invalidate(domain)
            DomainListCache.invalidate()
            // Domainzähler in Me.usage haben sich geändert
            AccountCache.invalidate()
            navController.popBackStack()
        }
    }

    fun deleteRecord(record: Record) {
        val id = record.id ?: return
        req.launch(scope, spinner = ctx.getString(R.string.dom_deleting)) {
            ipv64Request { IPv64Client.get(ctx).records.delete(id.toString()) }
            // Record lokal entfernen statt neu zu laden
            val updated = selectedDomain.copy(records = selectedDomain.records.filter { it.id != id })
            selectedDomain = updated
            DomainCache.put(domain, updated)
        }
    }

    fun rotateToken() {
        req.launch(scope, spinner = ctx.getString(R.string.dom_rotating)) {
            val result = ipv64Retrying { IPv64Client.get(ctx).domains.rotateToken(domain) }
            DomainListCache.invalidate()
            val token = result.updateToken
            if (token.isNullOrEmpty()) {
                // Antwort ohne Token: Domain neu laden, die URL steht dann im Abschnitt "General"
                DomainCache.invalidate(domain)
                getDomain()
                req.message(ctx.getString(R.string.dom_token_rotated), ctx.getString(R.string.dom_token_rotated_copy))
            } else {
                val updated = selectedDomain.copy(updateToken = token)
                selectedDomain = updated
                DomainCache.put(domain, updated)
                rotatedUrl = domainUpdateUrl(token)
            }
        }
    }

    fun resetDomain() {
        req.launch(scope, spinner = ctx.getString(R.string.dom_resetting)) {
            val result = ipv64Retrying { IPv64Client.get(ctx).domains.reset(domain) }
            DomainCache.put(domain, result)
            DomainListCache.invalidate()
            selectedDomain = result
        }
    }

    fun updateDNSRecord() {
        // Nur die abweichende(n) Familie(n) senden
        val sendV4 = selectedDomain.mismatchV4(myV4)
        val sendV6 = selectedDomain.mismatchV6(myV6)
        req.launch(scope, spinner = ctx.getString(R.string.dom_loading), context = IPv64Context.Update) {
            val result = ipv64Request {
                IPv64Client.get(ctx).dynDns.update(
                    domain,
                    ipv4 = if (sendV4) knownIp(myV4) else null,
                    ipv6 = if (sendV6) knownIp(myV6) else null
                )
            }
            DomainCache.invalidate(domain)
            val failed = result.results.filter { it.result.isFailure }
            if (failed.isEmpty()) {
                navController.popBackStack()
            } else {
                req.message(
                    ctx.getString(R.string.dom_update_error),
                    failed.joinToString("\n") { "${it.type ?: ""} ${it.ip ?: ""}: ${it.result.label}" },
                    R.drawable.error_24px
                )
            }
        }
    }

    fun onAction(action: DomainAction) {
        when (action) {
            DomainAction.SETTINGS ->
                navController.navigateWithArgs(Tab.domain_settings, NavKeys.EDIT_DOMAIN_NAME to domain)

            DomainAction.DYNDNS -> showDynDns = true
            else -> confirmAction = action
        }
    }

    ScreenScaffold(
        title = domain,
        navController = navController,
        mainPadding = mainPadding,
        actions = {
            DomainActionsMenu(enabled = domain.isNotEmpty() && selectedDomain.name != null) { onAction(it) }
        },
        fab = {
            AnimatedVisibility(
                visible = fabVisible,
                enter = fadeIn() + scaleIn(),
                exit = fadeOut() + scaleOut()
            ) {
                FloatingActionButton(onClick = { showNewRecord = true }) {
                    Icon(
                        painter = painterResource(id = R.drawable.add_24px),
                        contentDescription = stringResource(R.string.dom_new_dns_record)
                    )
                }
            }
        }
    ) {
        RefreshableList(
            refreshing = refreshing,
            onRefresh = { getMyIPs(); getDomain(pull = true) },
            state = listState,
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            val loadedDomain = selectedDomain.name != null
            val mismatchV4 = selectedDomain.mismatchV4(myV4)
            val mismatchV6 = selectedDomain.mismatchV6(myV6)
            if (loadedDomain && (mismatchV4 || mismatchV6)) {
                item(key = "notice") {
                    Card(
                        colors = CardDefaults.cardColors(
                            containerColor = colorResource(R.color.ipv64_orange_trans20),
                            contentColor = MaterialTheme.colorScheme.onSurface
                        ),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            Text(
                                stringResource(R.string.dom_ip_mismatch_notice),
                                style = MaterialTheme.typography.bodyMedium
                            )
                            FilledTonalButton(
                                onClick = { updateDNSRecord() },
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(
                                    when {
                                        mismatchV4 && mismatchV6 -> stringResource(R.string.dom_set_a_aaaa)
                                        mismatchV4 -> stringResource(R.string.dom_set_a)
                                        else -> stringResource(R.string.dom_set_aaaa)
                                    }
                                )
                            }
                        }
                    }
                }
            }
            item(key = "general") {
                val (statusText, statusColor) = domainIpStatus(selectedDomain.takeIf { loadedDomain }, myV4, myV6)
                ListGroup {
                    ListRow(
                        title = domain,
                        subtitle = selectedDomain.kind.label,
                        trailing = { StatusChip(if (selectedDomain.active == false) stringResource(R.string.dom_inactive) else statusText, if (selectedDomain.active == false) colorResource(R.color.ipv64_gray) else statusColor) }
                    )
                    GroupDivider()
                    InfoRow(stringResource(R.string.dom_wildcard), selectedDomain.IsWildcard, GroupRowPadding)
                    GroupDivider()
                    InfoRow(stringResource(R.string.dom_updates), "${selectedDomain.updateCount ?: 0}", GroupRowPadding)
                    GroupDivider()
                    InfoRow(stringResource(R.string.dom_ignored_on_updates), selectedDomain.ignore.label, GroupRowPadding)
                    GroupDivider()
                    InfoRow(stringResource(R.string.dom_fixed_ipv6_prefix), selectedDomain.ipv6Prefix?.takeIf { it.isNotBlank() } ?: stringResource(R.string.dom_off), GroupRowPadding, monospace = true)
                    selectedDomain.createdAt?.let {
                        GroupDivider()
                        InfoRow(stringResource(R.string.dom_created), it.formatGermanTime(), GroupRowPadding)
                    }
                }
            }
            item(key = "actions") {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ActionTile(
                        icon = R.drawable.content_copy_24px,
                        label = stringResource(R.string.dom_copy_update_url),
                        enabled = !selectedDomain.updateToken.isNullOrEmpty(),
                        modifier = Modifier.weight(1f),
                        onClick = {
                            val token = selectedDomain.updateToken ?: return@ActionTile
                            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                            copyText(ctx, "Domain Update URL", domainUpdateUrl(token), sensitive = true)
                        }
                    )
                    ActionTile(R.drawable.autorenew_24px, stringResource(R.string.dom_dyndns_update), { onAction(DomainAction.DYNDNS) }, Modifier.weight(1f), enabled = loadedDomain)
                    ActionTile(R.drawable.tune_24px, stringResource(R.string.dom_settings), { onAction(DomainAction.SETTINGS) }, Modifier.weight(1f), enabled = loadedDomain)
                }
            }
            if (loadedDomain) {
                if (selectedDomain.records.isEmpty()) {
                    item(key = "records_empty") { EmptyState(stringResource(R.string.dom_no_dns_records)) }
                }
                val sorted = selectedDomain.records.sortedWith(
                    compareBy<Record> { it.type?.ordinal ?: Int.MAX_VALUE }.thenBy { it.prefixLabel }
                )
                sorted.groupBy { it.type?.value ?: "?" }.forEach { (type, records) ->
                    item(key = "records_$type") {
                        ListGroup(stringResource(R.string.dom_records_group, type, records.size)) {
                            records.forEachIndexed { i, record ->
                                if (i > 0) GroupDivider()
                                key(record.id ?: record.token ?: record.hashCode()) {
                                    DomainRecordRow(
                                        record = record,
                                        onEdit = {
                                            val id = record.id
                                            if (!record.isLocked && id != null) {
                                                navController.navigateWithArgs(
                                                    Tab.domain_record_edit,
                                                    NavKeys.EDIT_RECORD_ID to id.toString(),
                                                    NavKeys.EDIT_RECORD_DOMAIN to domain
                                                )
                                            }
                                        },
                                        onDelete = { recordToDelete = record }
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    LaunchedEffect(Unit) {
        DomainCache.get(domain)?.let { selectedDomain = it }
        getDomain()
        getMyIPs()
    }

    // Sichtbarkeit abhängig von Scrollrichtung steuern
    LaunchedEffect(listState) {
        var lastPos = 0
        var lastOff = 0
        snapshotFlow { listState.firstVisibleItemIndex to listState.firstVisibleItemScrollOffset }
            .map { (idx, off) ->
                val scrollingDown = idx > lastPos || (idx == lastPos && off > lastOff)
                lastPos = idx; lastOff = off
                scrollingDown
            }
            .distinctUntilChanged()
            .collectLatest { scrollingDown ->
                fabVisible = !scrollingDown || !listState.isScrollInProgress
            }
    }

    // Wenn kein Scrollen mehr stattfindet, wieder einblenden
    LaunchedEffect(listState.isScrollInProgress) {
        if (!listState.isScrollInProgress) fabVisible = true
    }

    when (confirmAction) {
        DomainAction.ROTATE_TOKEN -> ConfirmDialog(
            title = stringResource(R.string.dom_rotate_q),
            text = stringResource(R.string.dom_rotate_confirm_text),
            confirmLabel = stringResource(R.string.dom_rotate),
            destructive = true,
            onConfirm = { confirmAction = null; rotateToken() },
            onDismiss = { confirmAction = null }
        )

        DomainAction.RESET -> ConfirmDialog(
            title = stringResource(R.string.dom_reset_q),
            text = stringResource(R.string.dom_reset_confirm_text, domain),
            confirmLabel = stringResource(R.string.dom_reset),
            destructive = true,
            requireTyping = domain,
            onConfirm = { confirmAction = null; resetDomain() },
            onDismiss = { confirmAction = null }
        )

        DomainAction.DELETE -> ConfirmDialog(
            title = stringResource(R.string.dom_delete_q),
            text = stringResource(R.string.dom_delete_confirm_text, domain),
            confirmLabel = stringResource(R.string.dom_delete),
            destructive = true,
            requireTyping = domain,
            onConfirm = { confirmAction = null; deleteDomain() },
            onDismiss = { confirmAction = null }
        )

        else -> Unit
    }

    recordToDelete?.let { record ->
        ConfirmDialog(
            title = stringResource(R.string.dom_delete_record_q),
            text = stringResource(R.string.dom_delete_record_text, record.type?.value ?: "", record.prefixLabel, record.content ?: "–"),
            confirmLabel = stringResource(R.string.dom_delete),
            destructive = true,
            onConfirm = { recordToDelete = null; deleteRecord(record) },
            onDismiss = { recordToDelete = null }
        )
    }

    if (showDynDns && domain.isNotEmpty()) {
        DomainDynDnsDialog(domain = domain, req = req) { updated ->
            showDynDns = false
            if (updated) getDomain()
        }
    }

    rotatedUrl?.let { url ->
        RotatedTokenDialog(updateUrl = url) { rotatedUrl = null }
    }

    if (showNewRecord) DomainDnsNewSheet(domain, onDismiss = { showNewRecord = false }, onCreated = { showNewRecord = false; getDomain(pull = true) })
    RequestStateHost(req)
}
