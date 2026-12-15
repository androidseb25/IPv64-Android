package de.rpicloud.ipv64net.main.views.monitoring

import androidx.compose.ui.res.stringResource
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.navigation.NavHostController
import de.rpicloud.ipv64net.R
import de.rpicloud.ipv64net.helper.NavKeys
import de.rpicloud.ipv64net.helper.copyText
import de.rpicloud.ipv64net.helper.loadHc2Checks
import de.rpicloud.ipv64net.helper.openUrl
import de.rpicloud.ipv64net.helper.rememberNavArg
import de.rpicloud.ipv64net.helper.shareText
import de.rpicloud.ipv64net.main.views.common.FormSection
import de.rpicloud.ipv64net.main.views.FormDropdown
import de.rpicloud.ipv64net.main.views.FormSwitchRow
import de.rpicloud.ipv64net.main.views.FormTextField
import de.rpicloud.ipv64net.main.views.common.ConfirmDialog
import de.rpicloud.ipv64net.main.views.common.Hc2CheckPickerDialog
import de.rpicloud.ipv64net.main.views.common.InfoRow
import de.rpicloud.ipv64net.main.views.common.RequestStateHost
import de.rpicloud.ipv64net.main.views.common.ScreenScaffold
import de.rpicloud.ipv64net.main.views.common.SecureWindowEffect
import de.rpicloud.ipv64net.main.views.common.rememberRequestState
import de.rpicloud.ipv64net.main.views.common.unknownCheckLabel
import de.rpicloud.ipv64net.models.Tab
import de.rpicloud.ipv64net.models.Tabs
import de.sr.ipv64.IPv64ApiException
import de.sr.ipv64.IPv64Exception
import de.sr.ipv64.model.CreateStatusPageRequest
import de.sr.ipv64.model.StatusPage
import de.sr.ipv64.model.UpdateStatusPageRequest

private val SLUG_REGEX = Regex("^[A-Za-z0-9]{3,128}$")
private val STATUS_PAGE_FIELDS = setOf("name", "description", "slug", "password", "design", "autorefresh", "healthchecks")

// Passwort ist dreiwertig: unverändert lassen / neu setzen / entfernen (leerer String)
private enum class PasswordMode { KEEP, SET, REMOVE }

// Statusseite anlegen/bearbeiten/löschen (Schlüssel SELECTED_STATUS_PAGE_ID fehlt = neu)
@Composable
fun StatusPageEditView(navController: NavHostController, mainPadding: PaddingValues) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val req = rememberRequestState()

    val id = navController.rememberNavArg<String>(NavKeys.SELECTED_STATUS_PAGE_ID)
    val isEdit = id != null

    var original by remember { mutableStateOf<StatusPage?>(null) }
    // Formularfelder überleben eine Rotation; "initialized" verhindert, dass das erneute Laden Eingaben überschreibt
    var initialized by rememberSaveable { mutableStateOf(!isEdit) }
    var name by rememberSaveable { mutableStateOf("") }
    var description by rememberSaveable { mutableStateOf("") }
    var slug by rememberSaveable { mutableStateOf("") }
    var design by rememberSaveable { mutableIntStateOf(1) }
    var autorefresh by rememberSaveable { mutableStateOf(true) }
    var passwordMode by rememberSaveable { mutableStateOf(PasswordMode.KEEP) }
    // Das Passwort wird nie angezeigt, nie gespeichert (bewusst kein rememberSaveable) und nie geloggt
    var password by remember { mutableStateOf("") }
    var tokens by rememberSaveable { mutableStateOf<List<String>>(ArrayList()) }
    var checkNames by remember { mutableStateOf<Map<String, String>>(emptyMap()) }
    var showPicker by remember { mutableStateOf(false) }
    var showDelete by remember { mutableStateOf(false) }
    val errors = remember { mutableStateMapOf<String, String>() }

    // Namen der Checks (gecachte Liste); Fehler sind nicht kritisch, Tokens bleiben als "Unknown check" sichtbar
    suspend fun refreshNames() {
        try {
            checkNames = loadHc2Checks(ctx).mapNotNull { c -> c.token?.let { it to c.name.orEmpty() } }.toMap()
        } catch (_: IPv64Exception) {
        }
    }

    fun applyFrom(p: StatusPage) {
        original = p
        if (initialized) return
        initialized = true
        name = p.name.orEmpty()
        description = p.description.orEmpty()
        slug = p.slug.orEmpty()
        design = p.design?.coerceIn(1, 4) ?: 1
        autorefresh = p.autorefresh ?: false
        tokens = ArrayList(p.healthchecks)
        passwordMode = PasswordMode.KEEP
        password = ""
    }

    fun load() {
        val pid = id ?: return
        req.launch(scope, retry = { load() }) {
            val p = StatusPageCache.peek(ctx)?.firstOrNull { it.id?.toString() == pid }
                ?: monitoringCall(ctx) { it.statusPages.get(pid) }
            applyFrom(p)
            if (tokens.isNotEmpty()) refreshNames()
        }
    }

    LaunchedEffect(Unit) { load() }

    fun validate(): Boolean {
        errors.clear()
        if (name.isBlank()) errors["name"] = ctx.getString(R.string.mon_se_title_req)
        val s = slug.trim()
        if (s.isNotEmpty() && !SLUG_REGEX.matches(s)) errors["slug"] = ctx.getString(R.string.mon_se_slug)
        if (passwordMode == PasswordMode.SET && password.isBlank()) errors["password"] = ctx.getString(R.string.mon_se_pwd_req)
        return errors.isEmpty()
    }

    fun handleError(e: IPv64Exception): Boolean {
        if (e is IPv64ApiException) {
            val field = e.field
            val info = "${e.code.orEmpty()} ${e.detail.orEmpty()}".lowercase()
            // Konflikt nur dem Adressfeld zuordnen, wenn Feld/Code darauf hinweisen; sonst Servertext im Dialog
            if (e.isConflict && (field == "slug" || (field == null && (info.contains("slug") || info.contains("address"))))) {
                errors["slug"] = e.detail?.takeIf { it.isNotBlank() } ?: ctx.getString(R.string.mon_se_taken)
                return true
            }
            if ((e.isValidationError || e.isConflict) && field != null && field in STATUS_PAGE_FIELDS) {
                errors[field] = e.detail ?: ctx.getString(R.string.mon_me_invalid)
                return true
            }
        }
        return false
    }

    fun save() {
        if (isEdit && original == null) return  // Seite noch nicht geladen
        if (!validate()) return
        val orig = original
        val pwd = when (passwordMode) {
            PasswordMode.KEEP -> null
            PasswordMode.SET -> password
            PasswordMode.REMOVE -> ""
        }
        req.launch(scope, spinner = ctx.getString(R.string.mon_save_progress), onError = ::handleError) {
            if (orig == null) {
                monitoringCall(ctx) {
                    it.statusPages.create(
                        CreateStatusPageRequest(
                            name = name.trim(),
                            description = description.trim().ifBlank { null },
                            slug = slug.trim().ifBlank { null },
                            password = pwd?.ifBlank { null },
                            design = design,
                            autorefresh = autorefresh,
                            healthchecks = tokens
                        )
                    )
                }
            } else {
                // Nur geänderte Felder senden (null = unverändert); leere Beschreibung "" löscht sie
                val update = UpdateStatusPageRequest(
                    name = name.trim().takeIf { it != orig.name },
                    description = description.trim().takeIf { it != orig.description.orEmpty() },
                    slug = slug.trim().takeIf { it.isNotEmpty() && it != orig.slug },
                    password = pwd,
                    design = design.takeIf { it != orig.design },
                    autorefresh = autorefresh.takeIf { it != (orig.autorefresh ?: false) },
                    healthchecks = tokens.takeIf { it != orig.healthchecks }
                )
                val oid = id
                if (oid != null && update != UpdateStatusPageRequest()) {
                    monitoringCall(ctx) { it.statusPages.update(oid, update) }
                }
            }
            password = ""
            StatusPageCache.invalidate()
            navController.popBackStack()
        }
    }

    fun delete() {
        val pid = id ?: return
        req.launch(scope, spinner = ctx.getString(R.string.mon_deleting)) {
            monitoringCall(ctx) { it.statusPages.delete(pid) }
            StatusPageCache.invalidate()
            navController.popBackStack()
        }
    }

    fun moveToken(index: Int, delta: Int) {
        val target = index + delta
        if (target !in tokens.indices) return
        tokens = ArrayList(tokens).also {
            val t = it.removeAt(index)
            it.add(target, t)
        }
    }

    val designLabels = (1..4).associateWith { stringResource(R.string.mon_se_design_n, it) }
    if (passwordMode == PasswordMode.SET) SecureWindowEffect()

    ScreenScaffold(Tabs.getLabel(Tab.status_page_edit), navController, mainPadding) {
        if (!initialized) return@ScreenScaffold
        val protectedNow = original?.passwordProtected == true
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .imePadding()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            val url = original?.url?.takeIf { it.isNotBlank() }
            if (url != null) {
                FormSection(stringResource(R.string.mon_se_url)) {
                    InfoRow(stringResource(R.string.mon_se_url), url, copyable = true)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = { openUrl(ctx, url) }) { Text(stringResource(R.string.mon_se_open)) }
                        OutlinedButton(onClick = { copyText(ctx, ctx.getString(R.string.mon_se_clip), url) }) { Text(stringResource(R.string.mon_se_copy)) }
                        OutlinedButton(onClick = { shareText(ctx, url, name.ifBlank { null }) }) { Text(stringResource(R.string.mon_se_share)) }
                    }
                }
            }

            FormSection(stringResource(R.string.mon_se_general)) {
                FormTextField(stringResource(R.string.mon_se_t), name, { name = it; errors.remove("name") }, supporting = errors["name"])
                FormTextField(
                    stringResource(R.string.mon_se_desc), description, { description = it; errors.remove("description") },
                    singleLine = false, minLines = 2, supporting = errors["description"] ?: stringResource(R.string.mon_me_optional)
                )
                FormTextField(
                    stringResource(R.string.mon_se_addr), slug, { slug = it.filter { c -> c.isLetterOrDigit() }; errors.remove("slug") },
                    supporting = errors["slug"] ?: stringResource(if (isEdit) R.string.mon_se_addr_edit else R.string.mon_se_addr_new)
                )
                FormDropdown(
                    label = stringResource(R.string.mon_se_design), value = design, options = listOf(1, 2, 3, 4),
                    labelOf = { designLabels[it].orEmpty() }, onSelect = { design = it }
                )
                FormSwitchRow(
                    stringResource(R.string.mon_se_refresh), autorefresh, { autorefresh = it },
                    supporting = stringResource(R.string.mon_se_refresh_d)
                )
            }

            FormSection(stringResource(R.string.mon_se_access)) {
                Text(
                    stringResource(if (protectedNow) R.string.mon_se_protected else R.string.mon_se_is_public),
                    style = MaterialTheme.typography.bodyMedium
                )
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = passwordMode == PasswordMode.KEEP,
                        onClick = { passwordMode = PasswordMode.KEEP; password = ""; errors.remove("password") },
                        label = { Text(stringResource(if (protectedNow) R.string.mon_se_keep else R.string.mon_sp_public)) }
                    )
                    FilterChip(
                        selected = passwordMode == PasswordMode.SET,
                        onClick = { passwordMode = PasswordMode.SET },
                        label = { Text(stringResource(if (protectedNow) R.string.mon_se_change else R.string.mon_se_set)) }
                    )
                    if (protectedNow) {
                        FilterChip(
                            selected = passwordMode == PasswordMode.REMOVE,
                            onClick = { passwordMode = PasswordMode.REMOVE; password = ""; errors.remove("password") },
                            label = { Text(stringResource(R.string.mon_se_remove)) }
                        )
                    }
                }
                if (passwordMode == PasswordMode.SET) {
                    FormTextField(
                        stringResource(R.string.mon_se_new_pwd), password, { password = it; errors.remove("password") },
                        secret = true, visualTransformation = PasswordVisualTransformation(),
                        supporting = errors["password"]
                    )
                }
            }

            FormSection(stringResource(R.string.mon_se_hcs)) {
                if (tokens.isEmpty()) {
                    Text(stringResource(R.string.mon_se_none), style = MaterialTheme.typography.bodyMedium)
                } else {
                    tokens.forEachIndexed { index, token ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                checkNames[token]?.takeIf { it.isNotBlank() } ?: unknownCheckLabel(ctx, token),
                                style = MaterialTheme.typography.bodyMedium,
                                modifier = Modifier.weight(1f)
                            )
                            IconButton(onClick = { moveToken(index, -1) }, enabled = index > 0) {
                                Icon(painterResource(R.drawable.arrow_upward_24px), contentDescription = stringResource(R.string.mon_se_up))
                            }
                            IconButton(onClick = { moveToken(index, 1) }, enabled = index < tokens.lastIndex) {
                                Icon(painterResource(R.drawable.arrow_downward_24px), contentDescription = stringResource(R.string.mon_se_down))
                            }
                            IconButton(onClick = { tokens = ArrayList(tokens.filterIndexed { i, _ -> i != index }) }) {
                                Icon(painterResource(R.drawable.close_24px), contentDescription = stringResource(R.string.mon_remove))
                            }
                        }
                    }
                }
                errors["healthchecks"]?.let {
                    Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                }
                OutlinedButton(onClick = { showPicker = true }, modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(if (tokens.isEmpty()) R.string.mon_se_add else R.string.mon_se_add_rm))
                }
            }

            Button(onClick = { save() }, enabled = !req.isBusy, modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(if (isEdit) R.string.mon_save else R.string.mon_se_create))
            }
            if (isEdit) {
                OutlinedButton(
                    onClick = { showDelete = true },
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
                    modifier = Modifier.fillMaxWidth()
                ) { Text(stringResource(R.string.mon_delete)) }
            }
        }
    }

    if (showPicker) {
        Hc2CheckPickerDialog(
            initial = tokens,
            multi = true,
            allowManualToken = true,
            onConfirm = {
                // Unbekannte Tokens bleiben erhalten; Reihenfolge: bisherige zuerst, neue danach
                tokens = ArrayList(it.distinct())
                showPicker = false
                req.launch(scope, spinner = null) { refreshNames() }
            },
            onDismiss = { showPicker = false }
        )
    }
    if (showDelete) {
        ConfirmDialog(
            title = stringResource(R.string.mon_se_del_title),
            text = stringResource(R.string.mon_se_del_text, name.ifBlank { stringResource(R.string.mon_se_this_page) }),
            confirmLabel = stringResource(R.string.mon_delete),
            destructive = true,
            onConfirm = { showDelete = false; delete() },
            onDismiss = { showDelete = false }
        )
    }
    RequestStateHost(req)
}
