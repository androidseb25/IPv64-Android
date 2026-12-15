package de.rpicloud.ipv64net.main.views.account

import androidx.compose.ui.res.stringResource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import androidx.navigation.NavHostController
import de.rpicloud.ipv64net.R
import de.rpicloud.ipv64net.helper.IPv64Client
import de.rpicloud.ipv64net.helper.PreferencesManager
import de.rpicloud.ipv64net.helper.copyText
import de.rpicloud.ipv64net.helper.ipv64Request
import de.rpicloud.ipv64net.helper.loadMe
import de.rpicloud.ipv64net.main.views.FormDropdown
import de.rpicloud.ipv64net.main.views.FormTextField
import de.rpicloud.ipv64net.main.views.common.ActionSheet
import de.rpicloud.ipv64net.main.views.common.ConfirmDialog
import de.rpicloud.ipv64net.main.views.common.EmptyState
import de.rpicloud.ipv64net.main.views.common.GroupDivider
import de.rpicloud.ipv64net.main.views.common.ListGroup
import de.rpicloud.ipv64net.main.views.common.ListRow
import de.rpicloud.ipv64net.main.views.common.RefreshableList
import de.rpicloud.ipv64net.main.views.common.RequestStateHost
import de.rpicloud.ipv64net.main.views.common.ScreenScaffold
import de.rpicloud.ipv64net.main.views.common.SecretOnceDialog
import de.rpicloud.ipv64net.main.views.common.rememberRequestState
import de.rpicloud.ipv64net.models.Tab
import de.rpicloud.ipv64net.models.Tabs
import de.sr.ipv64.IPv64ApiException
import de.sr.ipv64.model.ApiKey
import de.sr.ipv64.model.AuthType
import de.sr.ipv64.model.Me

private const val MAX_KEY_NAME = 64

/**
 * API-Keys des Accounts: Liste (Name, Token-Hinweis, Erstellt, Ablauf, Aufrufe), Anlegen mit Gültigkeit und
 * einmaliger Anzeige des neuen Keys (SecretOnceDialog), Löschen mit Bestätigung. Den Key, mit dem diese App
 * angemeldet ist (me.auth.keyId), kann man nicht löschen.
 * Anfragen: sequentiell loadMe (AccountCache) + apiKeys.list (ApiKeyListCache), beide gecacht.
 */
@Composable
fun ApiKeysView(navController: NavHostController, mainPadding: PaddingValues) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val req = rememberRequestState()

    var me by remember { mutableStateOf<Me?>(null) }
    var keys by remember { mutableStateOf<List<ApiKey>>(emptyList()) }
    var loaded by remember { mutableStateOf(false) }
    var refreshing by remember { mutableStateOf(false) }

    var showCreate by remember { mutableStateOf(false) }
    var keyToDelete by remember { mutableStateOf<ApiKey?>(null) }
    // Neuer Key: nur im Speicher (nicht rememberSaveable), nach "Done" sofort entfernt
    var newSecret by remember { mutableStateOf<String?>(null) }

    val currentKeyId = me?.auth?.takeIf { it.type == AuthType.API_KEY }?.keyId

    fun load(force: Boolean = false, pull: Boolean = false) {
        if (pull) refreshing = true
        req.launch(
            scope,
            spinner = if (pull) null else ctx.getString(R.string.mon_loading),
            retry = { load(true) },
            onFinally = { refreshing = false }
        ) {
            me = loadMe(ctx, force)
            keys = ApiKeyListCache.get(ctx, force) { it.apiKeys.list() }
            loaded = true
        }
    }

    fun create(name: String, expiresIn: Int) {
        req.launch(scope, spinner = ctx.getString(R.string.mon_ak_creating)) {
            val created = ipv64Request { IPv64Client.get(ctx).apiKeys.create(name = name, expiresIn = expiresIn) }
            val updated = keys + created.withoutSecret()
            keys = updated
            ApiKeyListCache.put(updated)
            showCreate = false
            val token = created.token
            if (token.isNullOrEmpty()) {
                req.message(ctx.getString(R.string.mon_ak_created_title), ctx.getString(R.string.mon_ak_no_key))
            } else {
                newSecret = token
            }
        }
    }

    fun delete(key: ApiKey) {
        val id = key.id ?: return
        if (id == currentKeyId) return
        req.launch(
            scope,
            spinner = ctx.getString(R.string.mon_deleting),
            onError = { e ->
                if (e is IPv64ApiException && e.isConflict) {
                    req.message(
                        ctx.getString(R.string.mon_ak_conflict_title),
                        e.detail ?: ctx.getString(R.string.mon_ak_conflict),
                        R.drawable.warning_24px
                    )
                    true
                } else false
            }
        ) {
            ipv64Request { IPv64Client.get(ctx).apiKeys.delete(id.toString()) }
            val updated = keys.filter { it.id != id }
            keys = updated
            ApiKeyListCache.put(updated)
        }
    }

    LaunchedEffect(Unit) { load() }

    ScreenScaffold(
        title = Tabs.getLabel(Tab.api_keys),
        navController = navController,
        mainPadding = mainPadding,
        fab = {
            if (loaded) {
                FloatingActionButton(onClick = { showCreate = true }) {
                    Icon(painter = painterResource(id = R.drawable.add_24px), contentDescription = stringResource(R.string.mon_ak_new_cd))
                }
            }
        }
    ) {
        RefreshableList(
            refreshing = refreshing,
            onRefresh = { load(force = true, pull = true) },
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (loaded) {
                item(key = "info") {
                    val auth = me?.auth
                    ListGroup {
                        ListRow(
                            title = when {
                                auth?.type == AuthType.API_KEY ->
                                    stringResource(R.string.mon_ak_uses_key, auth.keyName ?: "#${auth.keyId ?: "?"}")

                                auth?.type == AuthType.ACCOUNT_KEY -> stringResource(R.string.mon_ak_uses_account)
                                else -> stringResource(R.string.mon_ak_unknown_type)
                            },
                            subtitle = stringResource(R.string.mon_ak_info),
                            subtitleMaxLines = 4,
                            icon = R.drawable.key_24px
                        )
                    }
                }
                val ownKey = PreferencesManager.loadString(ctx, "APIKEY")
                if (ownKey.isNotEmpty()) {
                    item(key = "copy_own") {
                        ListGroup {
                            ListRow(
                                title = stringResource(R.string.mon_ak_copy_own),
                                subtitle = stringResource(R.string.mon_ak_copy_own_d),
                                icon = R.drawable.content_copy_24px,
                                onClick = { copyText(ctx, ctx.getString(R.string.mon_ak_clip), ownKey, sensitive = true) }
                            )
                        }
                    }
                }
            }
            if (loaded && keys.isEmpty()) {
                item(key = "empty_state") { EmptyState(stringResource(R.string.mon_ak_empty)) }
            } else if (keys.isNotEmpty()) {
                item(key = "keys") {
                    ListGroup(title = stringResource(R.string.mon_ak_list_title, keys.size)) {
                        keys.forEachIndexed { i, k ->
                            if (i > 0) GroupDivider(56.dp)
                            ApiKeyItemView(
                                key = k,
                                isCurrent = k.id != null && k.id == currentKeyId,
                                onDelete = { keyToDelete = k }
                            )
                        }
                    }
                }
            }
        }
    }

    if (showCreate) {
        CreateApiKeyDialog(
            busy = req.isBusy,
            onCreate = { name, validity -> create(name, validity) },
            onDismiss = { showCreate = false }
        )
    }

    keyToDelete?.let { k ->
        ConfirmDialog(
            title = stringResource(R.string.mon_ak_del_title),
            text = stringResource(R.string.mon_ak_del_text, k.name ?: stringResource(R.string.mon_ak_unnamed)),
            confirmLabel = stringResource(R.string.mon_delete),
            destructive = true,
            onConfirm = { keyToDelete = null; delete(k) },
            onDismiss = { keyToDelete = null }
        )
    }

    newSecret?.let { secret ->
        SecretOnceDialog(
            title = stringResource(R.string.mon_ak_new_title),
            secret = secret,
            warning = stringResource(R.string.mon_ak_warn),
            onDone = { newSecret = null }
        )
    }

    RequestStateHost(req)
}

// Dialog zum Anlegen eines API-Keys: Name und Gültigkeit
@Composable
private fun CreateApiKeyDialog(busy: Boolean, onCreate: (String, Int) -> Unit, onDismiss: () -> Unit) {
    var name by remember { mutableStateOf("") }
    var validityIdx by remember { mutableIntStateOf(API_KEY_VALIDITIES.indexOfFirst { it.first == R.string.mon_ak_30d }.coerceAtLeast(0)) }
    val nameOk = name.isNotBlank() && name.length <= MAX_KEY_NAME
    val validityLabels = API_KEY_VALIDITIES.mapIndexed { i, v -> i to stringResource(v.first) }.toMap()
    ActionSheet(
        title = stringResource(R.string.mon_ak_new_title),
        onDismiss = { if (!busy) onDismiss() },
        confirmLabel = stringResource(R.string.mon_ak_create),
        confirmEnabled = nameOk && !busy,
        onConfirm = { onCreate(name.trim(), API_KEY_VALIDITIES[validityIdx].second) }
    ) {
        FormTextField(
            label = stringResource(R.string.mon_name),
            value = name,
            onValue = { name = it.take(MAX_KEY_NAME) },
            placeholder = stringResource(R.string.mon_ak_placeholder),
            supporting = "${name.length} / $MAX_KEY_NAME"
        )
        FormDropdown(
            label = stringResource(R.string.mon_ak_valid),
            value = validityIdx,
            options = API_KEY_VALIDITIES.indices.toList(),
            labelOf = { validityLabels[it].orEmpty() },
            onSelect = { validityIdx = it }
        )
    }
}
