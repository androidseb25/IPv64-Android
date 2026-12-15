package de.rpicloud.ipv64net.main.views.monitoring

import androidx.compose.ui.res.stringResource
import de.rpicloud.ipv64net.main.views.common.GroupGap
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Card
import androidx.compose.material3.FloatingActionButton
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import androidx.navigation.NavHostController
import de.rpicloud.ipv64net.R
import de.rpicloud.ipv64net.helper.FeatureAvailability
import de.rpicloud.ipv64net.helper.NavKeys
import de.rpicloud.ipv64net.helper.PlanFeature
import de.rpicloud.ipv64net.helper.availability
import de.rpicloud.ipv64net.helper.canCreate
import de.rpicloud.ipv64net.helper.loadMe
import de.rpicloud.ipv64net.helper.navigateWithArgs
import de.rpicloud.ipv64net.main.views.common.NotAvailableView
import de.rpicloud.ipv64net.main.views.common.RefreshableList
import de.rpicloud.ipv64net.main.views.common.RequestStateHost
import de.rpicloud.ipv64net.main.views.common.ScreenScaffold
import de.rpicloud.ipv64net.main.views.common.rememberRequestState
import de.rpicloud.ipv64net.main.views.common.groupedItemsOrEmpty
import de.rpicloud.ipv64net.models.Tab
import de.rpicloud.ipv64net.models.Tabs
import de.sr.ipv64.IPv64Exception

/**
 * DNS-Failover-Liste. Anfragen: loadMe (60 s Cache, nur für das Plan-Gate) und die Policy-Liste (30 s Cache).
 * Beim Zurückkehren aus Details/Bearbeiten wird der Cache wiederverwendet bzw. nach Änderungen neu geladen.
 */
@Composable
fun FailoverView(navController: NavHostController, mainPadding: PaddingValues) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val req = rememberRequestState()

    var policies by remember { mutableStateOf(FailoverCache.peek(ctx)) }
    var availability by remember { mutableStateOf<FeatureAvailability>(FeatureAvailability.Unknown) }
    var refreshing by remember { mutableStateOf(false) }

    fun load(force: Boolean = false, pull: Boolean = false) {
        if (pull) refreshing = true
        req.notAvailable = null
        req.launch(
            scope,
            spinner = if (pull || policies != null) null else ctx.getString(R.string.mon_loading),
            retry = { load(true) },
            planGate = true,
            onFinally = { refreshing = false }
        ) {
            // Plan-Prüfung ist nicht kritisch: bei Fehlern entscheidet der Server beim Laden der Liste
            try {
                availability = loadMe(ctx, force).availability(PlanFeature.FAILOVER)
            } catch (e: IPv64Exception) {
                availability = FeatureAvailability.Unknown
            }
            if (availability is FeatureAvailability.NotInPlan) {
                req.notAvailable = ctx.getString(R.string.mon_fo_plan_missing)
                return@launch
            }
            policies = FailoverCache.get(ctx, force) { it.failover.list() }
        }
    }

    LaunchedEffect(Unit) { load() }

    val canCreate = availability.canCreate
    val emptyText = stringResource(R.string.mon_fo_empty)
    ScreenScaffold(
        title = Tabs.getLabel(Tab.failover),
        navController = navController,
        mainPadding = mainPadding,
        actions = {
            IconButton(onClick = { navController.navigate(Tabs.getRoute(Tab.offline_pages)) }) {
                Icon(painter = painterResource(R.drawable.web_asset_off_24px), contentDescription = stringResource(R.string.mon_fo_offline_pages))
            }
        },
        fab = {
            if (req.notAvailable == null) {
                FloatingActionButton(
                    onClick = {
                        if (canCreate) {
                            navController.navigateWithArgs(Tab.failover_edit, NavKeys.EDIT_FAILOVER_ID to null)
                        }
                    },
                    containerColor = if (canCreate) MaterialTheme.colorScheme.primaryContainer
                    else MaterialTheme.colorScheme.surfaceVariant,
                    contentColor = if (canCreate) MaterialTheme.colorScheme.onPrimaryContainer
                    else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f)
                ) {
                    Icon(painter = painterResource(R.drawable.add_24px), contentDescription = stringResource(R.string.mon_fo_new_policy))
                }
            }
        }
    ) {
        val unavailable = req.notAvailable
        if (unavailable != null) {
            NotAvailableView(PlanFeature.FAILOVER.label, unavailable)
        } else {
            RefreshableList(refreshing = refreshing, onRefresh = { load(true, true) }, verticalArrangement = Arrangement.spacedBy(0.dp)) {
                val limit = availability as? FeatureAvailability.LimitReached
                if (limit != null) {
                    item(key = "limit") {
                        Card(modifier = Modifier.fillMaxWidth().padding(bottom = GroupGap)) {
                            Column(modifier = Modifier.padding(16.dp)) {
                                Text(
                                    stringResource(R.string.mon_fo_limit, limit.used, limit.limit),
                                    style = MaterialTheme.typography.titleSmall
                                )
                                Text(
                                    stringResource(R.string.mon_fo_limit_hint),
                                    style = MaterialTheme.typography.bodySmall
                                )
                            }
                        }
                    }
                }
                groupedItemsOrEmpty(
                    items = policies.orEmpty(),
                    loaded = policies != null,
                    emptyText = emptyText,
                    key = "policies"
                ) { policy ->
                    FailoverItemView(policy) {
                        navController.navigateWithArgs(Tab.failover_details, NavKeys.SELECTED_FAILOVER_ID to it.id)
                    }
                }
            }
        }
    }
    RequestStateHost(req)
}
