package de.rpicloud.ipv64net.main.views.account

import androidx.compose.ui.res.stringResource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.unit.dp
import androidx.navigation.NavHostController
import de.rpicloud.ipv64net.R
import de.rpicloud.ipv64net.helper.IPv64Client
import de.rpicloud.ipv64net.helper.formatGermanTime
import de.rpicloud.ipv64net.helper.ipv64Retrying
import de.rpicloud.ipv64net.helper.openUrl
import de.rpicloud.ipv64net.main.views.common.GroupDivider
import de.rpicloud.ipv64net.main.views.common.ListGroup
import de.rpicloud.ipv64net.main.views.common.ListRow
import de.rpicloud.ipv64net.main.views.common.RefreshableList
import de.rpicloud.ipv64net.main.views.common.RequestStateHost
import de.rpicloud.ipv64net.main.views.common.ScreenScaffold
import de.rpicloud.ipv64net.main.views.common.StatusChip
import de.rpicloud.ipv64net.main.views.common.rememberRequestState
import de.rpicloud.ipv64net.models.Tab
import de.rpicloud.ipv64net.models.Tabs
import de.sr.ipv64.model.AccountLink
import de.sr.ipv64.model.AccountLinkStatus
import de.sr.ipv64.model.AccountLinks

private const val IPV64_ACCOUNT_URL = "https://ipv64.net/account"

/**
 * Account-Freigaben (nur lesen): wer den eigenen Account verwalten darf und welche Accounts man selbst verwaltet.
 * 1 Anfrage (accountLinks), Pull-to-Refresh lädt neu. Verwaltung nur auf ipv64.net.
 */
@Composable
fun AccountLinksView(navController: NavHostController, mainPadding: PaddingValues) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val req = rememberRequestState()
    var links by remember { mutableStateOf(AccountLinks()) }
    var loaded by remember { mutableStateOf(false) }
    var refreshing by remember { mutableStateOf(false) }

    fun load(pull: Boolean = false) {
        if (pull) refreshing = true
        req.launch(
            scope,
            spinner = if (pull) null else ctx.getString(R.string.mon_loading),
            retry = { load() },
            onFinally = { refreshing = false }
        ) {
            links = ipv64Retrying { IPv64Client.get(ctx).account.accountLinks() }
            loaded = true
        }
    }

    LaunchedEffect(Unit) { load() }

    ScreenScaffold(
        title = Tabs.getLabel(Tab.account_links),
        navController = navController,
        mainPadding = mainPadding
    ) {
        RefreshableList(
            refreshing = refreshing,
            onRefresh = { load(pull = true) },
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            item(key = "hint") {
                ListGroup {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            stringResource(R.string.mon_al_hint),
                            style = MaterialTheme.typography.bodyMedium
                        )
                        OutlinedButton(onClick = { openUrl(ctx, IPV64_ACCOUNT_URL) }) { Text(stringResource(R.string.mon_al_manage)) }
                    }
                }
            }
            item(key = "shared") {
                LinkGroup(stringResource(R.string.mon_al_shared), links.sharedWith, loaded, stringResource(R.string.mon_al_shared_e))
            }
            item(key = "managed") {
                LinkGroup(stringResource(R.string.mon_al_managed), links.managed, loaded, stringResource(R.string.mon_al_managed_e))
            }
        }
    }

    RequestStateHost(req)
}

@Composable
private fun LinkGroup(title: String, links: List<AccountLink>, loaded: Boolean, emptyText: String) {
    // Vor dem ersten Laden keine leere Fläche zeigen
    if (!loaded && links.isEmpty()) return
    ListGroup(title = title) {
        if (links.isEmpty()) {
            Text(
                emptyText,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(16.dp)
            )
        }
        links.forEachIndexed { i, link ->
            if (i > 0) GroupDivider()
            AccountLinkItem(link)
        }
    }
}

@Composable
private fun AccountLinkItem(link: AccountLink) {
    ListRow(
        title = link.email ?: stringResource(R.string.mon_al_unknown),
        subtitle = listOfNotNull(
            link.createdAt?.let { stringResource(R.string.mon_al_created, it.formatGermanTime()) },
            stringResource(R.string.mon_al_last_used, link.lastUsedAt.relativeOrDash())
        ).joinToString("\n"),
        trailing = when (link.status) {
            AccountLinkStatus.ACTIVE -> ({ StatusChip(stringResource(R.string.mon_al_active), colorResource(R.color.ipv64_green)) })
            AccountLinkStatus.PENDING -> ({ StatusChip(stringResource(R.string.mon_al_pending), colorResource(R.color.ipv64_orange)) })
            null -> null
        }
    )
}
