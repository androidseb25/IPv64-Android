package de.rpicloud.ipv64net.main.views.monitoring

import de.rpicloud.ipv64net.R
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.navigation.NavHostController
import de.rpicloud.ipv64net.helper.AccountCache
import de.rpicloud.ipv64net.helper.IPv64Client
import de.rpicloud.ipv64net.helper.NavKeys
import de.rpicloud.ipv64net.helper.ipv64Retrying
import de.rpicloud.ipv64net.helper.rememberNavArg
import de.rpicloud.ipv64net.main.views.common.FormSection
import de.rpicloud.ipv64net.main.views.ChannelSwitchRow
import de.rpicloud.ipv64net.main.views.FormDropdown
import de.rpicloud.ipv64net.main.views.FormTextField
import de.rpicloud.ipv64net.main.views.common.RequestStateHost
import de.rpicloud.ipv64net.main.views.common.ScreenScaffold
import de.rpicloud.ipv64net.main.views.common.rememberRequestState
import de.rpicloud.ipv64net.models.Tab
import de.rpicloud.ipv64net.models.Tabs
import de.sr.ipv64.model.CreateFailoverPolicyRequest
import de.sr.ipv64.model.FailoverLinking
import de.sr.ipv64.model.FailoverMode
import de.sr.ipv64.model.FailoverPolicy
import de.sr.ipv64.model.FailoverStatus
import de.sr.ipv64.model.UpdateFailoverPolicyRequest

/**
 * Failover-Policy anlegen oder bearbeiten. Bearbeiten: Id aus NavKeys.EDIT_FAILOVER_ID (fehlt = anlegen).
 * Anfragen: beim Bearbeiten nur dann ein GET, wenn die Policy nicht im Cache liegt; beim Speichern genau eine
 * (POST bzw. PATCH nur mit geänderten Feldern). Nicht verwaltete Integrationen bleiben unverändert erhalten.
 */
@Composable
fun FailoverEditView(navController: NavHostController, mainPadding: PaddingValues) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val req = rememberRequestState()
    val id = navController.rememberNavArg<String>(NavKeys.EDIT_FAILOVER_ID)
    val isEdit = id != null

    var original by remember { mutableStateOf(id?.let { i -> FailoverCache.peek(ctx)?.firstOrNull { it.id == i } }) }
    var name by remember { mutableStateOf(original?.name.orEmpty()) }
    var mode by remember { mutableStateOf(original?.mode ?: FailoverMode.AUTO_FAILOVER) }
    var linking by remember { mutableStateOf(original?.linking ?: FailoverLinking.OR) }
    var fallbackAll by remember { mutableStateOf(original?.fallbackRequiresAll ?: false) }
    var notifications by remember { mutableStateOf(original?.notificationsEnabled ?: true) }
    var accountEmail by remember { mutableStateOf(original?.hasAccountEmail() ?: true) }
    var nameError by remember { mutableStateOf<String?>(null) }

    // Formular mit der Policy füllen
    fun fill(p: FailoverPolicy) {
        original = p
        name = p.name.orEmpty()
        mode = p.mode ?: FailoverMode.AUTO_FAILOVER
        linking = p.linking ?: FailoverLinking.OR
        fallbackAll = p.fallbackRequiresAll ?: false
        notifications = p.notificationsEnabled ?: true
        accountEmail = p.hasAccountEmail()
    }

    fun loadExisting() {
        val pid = id ?: return
        req.launch(scope, retry = { loadExisting() }) {
            val p = ipv64Retrying { IPv64Client.get(ctx).failover.get(pid) }
            FailoverCache.upsert(p) { it.id == p.id }
            fill(p)
        }
    }

    LaunchedEffect(Unit) {
        if (id != null && original == null) loadExisting()
    }

    val loaded = !isEdit || original != null
    // Verknüpfung lässt sich während eines aktiven Failovers nicht ändern
    val linkingLocked = original?.let { it.status == FailoverStatus.FAILED_OVER || it.isTransitioning() } == true

    // Integrationsliste: Account-E-Mail (0) nach Schalter, alle übrigen IDs unverändert
    fun integrationList(): List<Long> {
        val others = original?.otherIntegrations().orEmpty()
        return if (accountEmail) listOf(ACCOUNT_EMAIL_INTEGRATION) + others else others
    }

    fun save() {
        val trimmed = name.trim()
        if (trimmed.isEmpty()) {
            nameError = ctx.getString(R.string.mon_fe_name_req)
            return
        }
        nameError = null
        val orig = original
        if (orig == null) {
            req.launch(scope, spinner = ctx.getString(R.string.mon_fe_creating)) {
                val created = ipv64Retrying {
                    IPv64Client.get(ctx).failover.create(
                        CreateFailoverPolicyRequest(
                            name = trimmed,
                            mode = mode,
                            fallbackRequiresAll = fallbackAll,
                            linking = linking,
                            notificationsEnabled = notifications,
                            integrations = integrationList()
                        )
                    )
                }
                FailoverCache.upsert(created) { it.id == created.id }
                // Plan-Zähler (failoverPolicies) hat sich geändert
                AccountCache.invalidate()
                // Die Details lesen die ID vom Eintrag unter diesem Screen (Liste)
                navController.previousBackStackEntry?.savedStateHandle?.set(NavKeys.SELECTED_FAILOVER_ID, created.id)
                navController.navigate(Tabs.getRoute(Tab.failover_details)) {
                    popUpTo(Tabs.getRoute(Tab.failover_edit)) { inclusive = true }
                }
            }
            return
        }

        val newIntegrations = integrationList()
        val request = UpdateFailoverPolicyRequest(
            name = trimmed.takeIf { it != orig.name },
            mode = mode.takeIf { it != orig.mode },
            fallbackRequiresAll = fallbackAll.takeIf { it != (orig.fallbackRequiresAll ?: false) },
            linking = linking.takeIf { !linkingLocked && it != orig.linking },
            notificationsEnabled = notifications.takeIf { it != orig.notificationsEnabled },
            integrations = newIntegrations.takeIf { it.toSet() != orig.integrations.toSet() }
        )
        if (request == UpdateFailoverPolicyRequest()) {
            navController.popBackStack()
            return
        }
        val pid = orig.id ?: return
        req.launch(scope, spinner = ctx.getString(R.string.mon_fe_saving)) {
            val updated = ipv64Retrying { IPv64Client.get(ctx).failover.update(pid, request) }
            FailoverCache.upsert(updated) { it.id == updated.id }
            navController.popBackStack()
        }
    }

    val modeTitles = FailoverMode.entries.associateWith { it.failoverTitle() }
    val linkingTitles = FailoverLinking.entries.associateWith { it.failoverTitle() }
    ScreenScaffold(
        title = if (isEdit) Tabs.getLabel(Tab.failover_edit) else stringResource(R.string.mon_fo_new_policy),
        navController = navController,
        mainPadding = mainPadding
    ) {
        if (!loaded) {
            Box(modifier = Modifier)
        } else {
            Column(
                modifier = Modifier
                    .verticalScroll(rememberScrollState())
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                FormSection(stringResource(R.string.mon_fe_general)) {
                    FormTextField(
                        label = stringResource(R.string.mon_name),
                        value = name,
                        onValue = { name = it; nameError = null },
                        supporting = nameError,
                    )
                }

                FormSection(stringResource(R.string.mon_fe_switching)) {
                    FormDropdown(
                        label = stringResource(R.string.mon_fe_mode),
                        value = mode,
                        options = FailoverMode.entries.toList(),
                        labelOf = { modeTitles[it].orEmpty() },
                        onSelect = { mode = it }
                    )
                    Text(
                        mode.failoverDescription(),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    ChannelSwitchRow(
                        title = stringResource(R.string.mon_fd_fb_all),
                        subtitle = stringResource(R.string.mon_fe_fb_sub),
                        checked = fallbackAll,
                        onCheckedChange = { fallbackAll = it },
                        enabled = mode == FailoverMode.AUTO_FAILOVER_AND_FALLBACK
                    )
                }

                FormSection(stringResource(R.string.mon_fe_monitors)) {
                    FormDropdown(
                        label = stringResource(R.string.mon_fe_logic),
                        value = linking,
                        options = FailoverLinking.entries.toList(),
                        labelOf = { linkingTitles[it].orEmpty() },
                        onSelect = { linking = it },
                        enabled = !linkingLocked
                    )
                    Text(
                        stringResource(if (linkingLocked) R.string.mon_fe_locked else R.string.mon_fe_hint),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                FormSection(stringResource(R.string.mon_fe_notifs)) {
                    ChannelSwitchRow(
                        title = stringResource(R.string.mon_fe_send),
                        checked = notifications,
                        onCheckedChange = { notifications = it }
                    )
                    ChannelSwitchRow(
                        title = stringResource(R.string.mon_fe_email),
                        subtitle = stringResource(R.string.mon_fe_email_d),
                        checked = accountEmail,
                        onCheckedChange = { accountEmail = it },
                        enabled = notifications
                    )
                    val others = original?.otherIntegrations()?.size ?: 0
                    if (others > 0) {
                        Text(
                            pluralStringResource(R.plurals.mon_fe_classic, others, others),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                Button(
                    onClick = { save() },
                    enabled = !req.isBusy,
                    modifier = Modifier.fillMaxWidth()
                ) { Text(stringResource(if (isEdit) R.string.mon_save else R.string.mon_fe_create)) }
            }
        }
    }
    RequestStateHost(req)
}
