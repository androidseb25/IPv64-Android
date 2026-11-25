package de.rpicloud.ipv64net.main.views

import androidx.compose.foundation.layout.Arrangement
import android.content.Context
import androidx.compose.ui.res.stringResource
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.navigation.NavHostController
import de.rpicloud.ipv64net.R
import de.rpicloud.ipv64net.helper.NavKeys
import de.rpicloud.ipv64net.helper.rememberNavArg
import de.rpicloud.ipv64net.main.views.common.ConfirmDialog
import de.rpicloud.ipv64net.main.views.common.RequestStateHost
import de.rpicloud.ipv64net.main.views.common.ScreenScaffold
import de.rpicloud.ipv64net.main.views.common.rememberRequestState
import de.rpicloud.ipv64net.main.views.network.LocalNodeStore
import de.rpicloud.ipv64net.main.views.network.localNodeClient
import de.rpicloud.ipv64net.main.views.network.localNodeError
import de.rpicloud.ipv64net.models.Tab
import de.rpicloud.ipv64net.models.repeatMinutesLabel
import de.rpicloud.ipv64net.models.Tabs
import de.sr.ipv64.IPv64Exception
import de.sr.ipv64.node64.model.Check
import de.sr.ipv64.node64.model.CheckIpMode
import de.sr.ipv64.node64.model.CheckRequest
import de.sr.ipv64.node64.model.CheckType
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonPrimitive

/**
 * Check einer direkt verbundenen Node anlegen (kein Token) oder bearbeiten. Kanäle, Ausführung, Policy, Parent u. Ä.
 * werden beim Speichern unverändert aus dem geladenen Check übernommen; params werden um die Eingaben ergänzt.
 */

// Lesbarer Typname wie im Account-Formular (Hc2CheckType.label)
private fun CheckType.label(ctx: Context) = when (this) {
    CheckType.HTTP -> "HTTP(S)"
    CheckType.KEYWORD -> "Keyword"
    CheckType.JSON -> "JSON"
    CheckType.DNS -> "DNS"
    CheckType.ICMP -> "Ping (ICMP)"
    CheckType.TCP -> "TCP"
    CheckType.PORT -> "Port"
    CheckType.CERT -> ctx.getString(R.string.dom_nc_type_cert)
    CheckType.WHOIS -> "WHOIS"
    CheckType.PUSH -> "Push"
}

private val DNS_RECORDS = listOf("A", "AAAA", "CNAME", "MX", "TXT", "NS", "SRV", "CAA", "PTR", "SOA")
private val REPEAT_OPTIONS: List<Int?> = listOf(null, 0, 5, 10, 15, 30, 60, 120, 360, 720, 1440)

@Composable
fun NodeCheckEditView(navController: NavHostController, mainPadding: PaddingValues) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val req = rememberRequestState()
    val nodeId = navController.rememberNavArg<String>(NavKeys.SELECTED_NODE_ID)
    val token = navController.rememberNavArg<String>(NavKeys.NODE_CHECK_TOKEN)
    val client = remember(nodeId) { nodeId?.let { id -> LocalNodeStore.get(ctx, id)?.let { (u, k) -> localNodeClient(u, k) } } }

    var loaded by remember { mutableStateOf<Check?>(null) }
    var name by remember { mutableStateOf("") }
    var type by remember { mutableStateOf<CheckType?>(null) }
    var target by remember { mutableStateOf("") }
    var interval by remember { mutableStateOf("") }
    var retries by remember { mutableStateOf("") }
    var retryInterval by remember { mutableStateOf("") }
    var timeout by remember { mutableStateOf("") }
    var connectTimeout by remember { mutableStateOf("") }
    var stabilize by remember { mutableStateOf("") }
    var invert by remember { mutableStateOf(false) }
    var ipMode by remember { mutableStateOf<CheckIpMode?>(null) }
    var notifyDown by remember { mutableStateOf(true) }
    var notifyUp by remember { mutableStateOf(true) }
    var notifyDegraded by remember { mutableStateOf(false) }
    var critical by remember { mutableStateOf(false) }
    var repeatMinutes by remember { mutableStateOf<Int?>(null) }
    var tags by remember { mutableStateOf("") }
    var group by remember { mutableStateOf("") }
    // Typparameter (nur die hier bekannten Schlüssel; Rest bleibt im geladenen params)
    var keyword by remember { mutableStateOf("") }
    var port by remember { mutableStateOf("") }
    var recordType by remember { mutableStateOf("A") }
    var advOpen by remember { mutableStateOf(false) }
    var notifOpen by remember { mutableStateOf(false) }
    var description by remember { mutableStateOf("") }
    var paused by remember { mutableStateOf(false) }
    var formError by remember { mutableStateOf<String?>(null) }
    var confirmDelete by remember { mutableStateOf(false) }

    fun fill(c: Check) {
        loaded = c
        name = c.name.orEmpty(); type = c.type; target = c.target.orEmpty()
        interval = c.intervalSeconds?.toString().orEmpty(); retries = c.retries?.toString().orEmpty()
        description = c.description.orEmpty(); paused = c.paused == true
        retryInterval = c.retryIntervalSeconds?.toString().orEmpty(); timeout = c.timeoutSeconds?.toString().orEmpty()
        connectTimeout = c.connectTimeoutSeconds?.toString().orEmpty(); stabilize = c.stabilize?.toString().orEmpty()
        invert = c.invert == true; ipMode = c.ipMode
        notifyDown = c.notifyDown ?: true; notifyUp = c.notifyUp ?: true; notifyDegraded = c.notifyDegraded == true
        critical = c.critical == true; repeatMinutes = c.repeatMinutes
        tags = c.tags.joinToString(", "); group = c.group.orEmpty()
        val p = c.params
        keyword = p?.get("keyword")?.jsonPrimitive?.contentOrNull.orEmpty()
        port = p?.get("port")?.jsonPrimitive?.intOrNull?.toString().orEmpty()
        recordType = p?.get("record_type")?.jsonPrimitive?.contentOrNull ?: "A"
    }

    // Fehler der Node als Dialog; bei Ladefehlern danach zurück
    fun fail(e: IPv64Exception, close: Boolean = false): Boolean {
        val (title, text) = localNodeError(e)
        req.message(title, text, R.drawable.warning_24px, onClose = if (close) ({ navController.popBackStack() }) else null)
        return true
    }

    LaunchedEffect(client, token) {
        if (client == null) return@LaunchedEffect
        if (token != null) req.launch(scope, onError = { fail(it, close = true) }) { fill(client.checks.get(token)) }
    }

    fun save() {
        val t = type
        fun num(v: String, label: String): Double? = v.trim().takeIf { it.isNotEmpty() }?.let { it.toDoubleOrNull() ?: return null.also { formError = ctx.getString(R.string.dom_nc_num_err, label) } }
        formError = null
        val i = num(interval, ctx.getString(R.string.dom_hc_f_interval)); val r = num(retries, ctx.getString(R.string.dom_hc_f_retries)); val ri = num(retryInterval, ctx.getString(R.string.dom_hc_f_retry_interval))
        val to = num(timeout, ctx.getString(R.string.dom_hc_f_timeout)); val cto = num(connectTimeout, ctx.getString(R.string.dom_hc_f_connect_timeout)); val st = num(stabilize, ctx.getString(R.string.dom_hc_f_stabilize))
        val pt = num(port, ctx.getString(R.string.dom_hc_pf_port))
        formError?.let { req.message(ctx.getString(R.string.dom_nc_check_input), it, R.drawable.warning_24px); return }
        formError = when {
            name.isBlank() -> ctx.getString(R.string.dom_nc_enter_name)
            t == null -> ctx.getString(R.string.dom_nc_choose_type)
            t != CheckType.PUSH && target.isBlank() -> ctx.getString(R.string.dom_nc_enter_target)
            t == CheckType.KEYWORD && keyword.isBlank() -> ctx.getString(R.string.dom_nc_enter_keyword)
            else -> null
        }
        formError?.let { req.message(ctx.getString(R.string.dom_nc_check_input), it, R.drawable.warning_24px); return }
        if (t == null || client == null) return
        val base = loaded
        // Bearbeiten erst nach erfolgreichem Laden (sonst gingen die übernommenen Felder verloren)
        if (token != null && base == null) return
        val desc = description.trim()
        // Eingaben in die vorhandenen params mischen (leer = Schlüssel entfernen), Rest bleibt unverändert
        val merged = buildMap<String, kotlinx.serialization.json.JsonElement> {
            base?.params?.let { putAll(it) }
            fun set(k: String, v: kotlinx.serialization.json.JsonElement?) { if (v == null) remove(k) else put(k, v) }
            if (t == CheckType.KEYWORD) set("keyword", keyword.trim().takeIf { it.isNotEmpty() }?.let(::JsonPrimitive))
            if (t in listOf(CheckType.TCP, CheckType.PORT, CheckType.CERT)) set("port", pt?.toInt()?.let(::JsonPrimitive))
            if (t == CheckType.DNS) set("record_type", JsonPrimitive(recordType))
        }.takeIf { it.isNotEmpty() }?.let { JsonObject(it) }
        val tagList = tags.split(',').map { it.trim() }.filter { it.isNotEmpty() }
        // Beim Anlegen nur senden, was vom Standard abweicht; beim Bearbeiten immer (leere Zahlenfelder behalten den alten Wert)
        fun flag(v: Boolean, def: Boolean) = if (base != null || v != def) v else null
        val request = CheckRequest(
            name = name.trim(), type = t, target = target.trim().ifEmpty { null }, params = merged,
            intervalSeconds = i?.toInt() ?: base?.intervalSeconds, retryIntervalSeconds = ri?.toInt() ?: base?.retryIntervalSeconds,
            retries = r?.toInt() ?: base?.retries, connectTimeoutSeconds = cto ?: base?.connectTimeoutSeconds,
            timeoutSeconds = to ?: base?.timeoutSeconds, invert = flag(invert, false), stabilize = st?.toInt() ?: base?.stabilize,
            ipMode = ipMode ?: base?.ipMode, tags = tagList.takeIf { base != null || it.isNotEmpty() },
            description = desc, paused = if (base == null) paused else null, parent = base?.parent,
            critical = flag(critical, false), execution = base?.execution, policy = base?.policy,
            locations = base?.locations?.takeIf { it.isNotEmpty() }, notifyDegraded = flag(notifyDegraded, false),
            notifyDown = flag(notifyDown, true), notifyUp = flag(notifyUp, true), channels = base?.channels?.takeIf { it.isNotEmpty() },
            repeatMinutes = repeatMinutes ?: base?.repeatMinutes, group = group.trim().takeIf { base != null || it.isNotEmpty() },
            nodes = base?.nodes?.takeIf { it.isNotEmpty() }
        )
        req.launch(scope, spinner = ctx.getString(R.string.dom_saving), onError = { fail(it) }) {
            if (token == null) client.checks.create(request) else client.checks.update(token, request)
            navController.popBackStack()
        }
    }

    ScreenScaffold(
        title = if (token == null) ctx.getString(R.string.dom_nc_new_title) else Tabs.getLabel(Tab.node_check_edit),
        navController = navController,
        mainPadding = mainPadding,
        actions = {
            if (loaded?.token != null) IconButton(enabled = !req.isBusy, onClick = { confirmDelete = true }) {
                Icon(painterResource(R.drawable.delete_24px), contentDescription = stringResource(R.string.dom_delete))
            }
            IconButton(enabled = !req.isBusy, onClick = { save() }) {
                Icon(painterResource(R.drawable.save_24px), contentDescription = stringResource(R.string.dom_save))
            }
        }
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            if (client == null) {
                Text(stringResource(R.string.dom_nc_not_connected), color = MaterialTheme.colorScheme.error)
                return@Column
            }
            val busy = req.isBusy
            FormTextField(label = stringResource(R.string.dom_name), value = name, onValue = { name = it }, enabled = !busy)
            FormDropdown(
                label = stringResource(R.string.dom_type), value = type, options = CheckType.entries.toList(),
                labelOf = { it?.label(ctx) ?: ctx.getString(R.string.dom_nc_choose) }, onSelect = { type = it },
                enabled = !busy && loaded == null
            )
            FormTextField(
                label = stringResource(R.string.dom_hc_f_target), value = target, onValue = { target = it }, enabled = !busy,
                supporting = if (type == CheckType.PUSH) stringResource(R.string.dom_nc_target_push) else stringResource(R.string.dom_nc_target_hint),
                keyboardType = KeyboardType.Uri
            )
            if (type == CheckType.KEYWORD) FormTextField(label = stringResource(R.string.dom_hc_pf_keyword), value = keyword, onValue = { keyword = it }, enabled = !busy)
            if (type == CheckType.TCP || type == CheckType.PORT || type == CheckType.CERT) {
                FormNumberField(label = stringResource(R.string.dom_hc_pf_port), value = port, onValue = { port = it }, enabled = !busy)
            }
            if (type == CheckType.DNS) FormDropdown(
                label = stringResource(R.string.dom_hc_pf_record_type), value = recordType, options = DNS_RECORDS, labelOf = { it }, onSelect = { recordType = it }, enabled = !busy
            )
            FormAccordion(stringResource(R.string.dom_hc_advanced), advOpen, { advOpen = !advOpen }) {
                FormNumberField(stringResource(R.string.dom_nc_interval_s), interval, { interval = it }, enabled = !busy)
                FormNumberField(stringResource(R.string.dom_nc_retry_interval_s), retryInterval, { retryInterval = it }, enabled = !busy)
                FormNumberField(stringResource(R.string.dom_hc_retries_range), retries, { retries = it }, enabled = !busy)
                FormNumberField(stringResource(R.string.dom_hc_timeout_s), timeout, { timeout = it }, decimal = true, enabled = !busy)
                FormNumberField(stringResource(R.string.dom_hc_connect_timeout_s), connectTimeout, { connectTimeout = it }, decimal = true, enabled = !busy)
                FormNumberField(stringResource(R.string.dom_hc_stabilize_range), stabilize, { stabilize = it }, supporting = stringResource(R.string.dom_hc_stabilize_hint), enabled = !busy)
                FormSwitchRow(stringResource(R.string.dom_hc_f_invert), invert, { invert = it }, enabled = !busy)
                FormDropdown(
                    label = stringResource(R.string.dom_hc_f_ip_mode), value = ipMode, options = (if (loaded?.ipMode != null) emptyList() else listOf(null)) + CheckIpMode.entries,
                    labelOf = { it?.value ?: ctx.getString(R.string.dom_default) }, onSelect = { ipMode = it }, enabled = !busy
                )
            }
            FormAccordion(stringResource(R.string.dom_hc_notif_org), notifOpen, { notifOpen = !notifOpen }) {
                FormSwitchRow(stringResource(R.string.dom_hc_notify_down), notifyDown, { notifyDown = it }, enabled = !busy)
                FormSwitchRow(stringResource(R.string.dom_hc_notify_up), notifyUp, { notifyUp = it }, enabled = !busy)
                FormSwitchRow(stringResource(R.string.dom_hc_notify_degraded), notifyDegraded, { notifyDegraded = it }, supporting = stringResource(R.string.dom_hc_notify_partial), enabled = !busy)
                FormSwitchRow(stringResource(R.string.dom_hc_f_critical), critical, { critical = it }, supporting = stringResource(R.string.dom_hc_ignores_quiet), enabled = !busy)
                FormDropdown(
                    label = stringResource(R.string.dom_hc_repeat_reminder), value = repeatMinutes,
                    options = (REPEAT_OPTIONS + repeatMinutes).distinct().filter { !(loaded?.repeatMinutes != null && it == null) },
                    labelOf = { if (it == null) ctx.getString(R.string.dom_default) else repeatMinutesLabel(it) }, onSelect = { repeatMinutes = it }, enabled = !busy
                )
                FormTextField(stringResource(R.string.dom_hc_f_tags), tags, { tags = it }, supporting = stringResource(R.string.dom_hc_comma_separated), enabled = !busy)
                FormTextField(stringResource(R.string.dom_hc_f_group), group, { group = it }, enabled = !busy)
                FormTextField(stringResource(R.string.dom_hc_f_description), description, { description = it }, singleLine = false, minLines = 2, enabled = !busy)
                if (loaded == null) FormSwitchRow(stringResource(R.string.dom_nc_start_paused), paused, { paused = it }, enabled = !busy)
            }
            formError?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error) }
        }
    }

    if (confirmDelete) {
        ConfirmDialog(
            title = stringResource(R.string.dom_nc_delete_q), text = stringResource(R.string.dom_nc_delete_text, name),
            confirmLabel = stringResource(R.string.dom_delete), destructive = true,
            onDismiss = { confirmDelete = false },
            onConfirm = {
                confirmDelete = false
                val tk = loaded?.token ?: return@ConfirmDialog
                req.launch(scope, spinner = ctx.getString(R.string.dom_deleting), onError = { fail(it) }) {
                    client?.checks?.delete(tk)
                    // Detailansicht des gelöschten Checks überspringen: zurück zur Liste
                    navController.popBackStack(Tabs.getRoute(Tab.healthcheck), false)
                }
            }
        )
    }

    RequestStateHost(req)
}
