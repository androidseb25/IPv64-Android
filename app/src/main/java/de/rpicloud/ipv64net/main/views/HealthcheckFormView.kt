package de.rpicloud.ipv64net.main.views

import android.text.TextUtils
import androidx.compose.ui.res.stringResource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.TopAppBar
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
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.navigation.NavHostController
import de.rpicloud.ipv64net.R
import de.rpicloud.ipv64net.main.views.common.ActionSheet
import de.rpicloud.ipv64net.helper.Hc2ChannelCache
import de.rpicloud.ipv64net.helper.Hc2ChannelTypeCache
import de.rpicloud.ipv64net.helper.Hc2CheckListCache
import de.rpicloud.ipv64net.helper.Hc2MoveOutcome
import de.rpicloud.ipv64net.helper.Hc2MoveRunner
import de.rpicloud.ipv64net.helper.IPv64Client
import de.rpicloud.ipv64net.helper.IPv64Context
import de.rpicloud.ipv64net.helper.ipv64Retrying
import de.rpicloud.ipv64net.helper.toError
import de.rpicloud.ipv64net.helper.views.ErrorDialog
import de.rpicloud.ipv64net.helper.views.RequestDialogs
import de.rpicloud.ipv64net.helper.views.SpinnerDialog
import de.rpicloud.ipv64net.main.views.network.NodeListCache
import de.rpicloud.ipv64net.models.RequestTyp
import de.rpicloud.ipv64net.models.label
import de.rpicloud.ipv64net.models.repeatMinutesLabel
import de.rpicloud.ipv64net.models.targetHint
import de.sr.ipv64.IPv64Exception
import de.sr.ipv64.model.Hc2Account
import de.sr.ipv64.model.Hc2Channel
import de.sr.ipv64.model.Hc2CheckDetail
import de.sr.ipv64.model.Hc2CheckInput
import de.sr.ipv64.model.Hc2CheckType
import de.sr.ipv64.model.Hc2CheckUpdate
import de.sr.ipv64.model.Hc2Execution
import de.sr.ipv64.model.Hc2IpMode
import de.sr.ipv64.model.Hc2Node
import de.sr.ipv64.model.Hc2Policy
import kotlinx.coroutines.launch

private val REPEAT_OPTIONS: List<Int?> = listOf(null, 0, 5, 10, 15, 30, 60, 120, 360, 720, 1440)

private val CREATE_TYPE_ORDER = listOf(
    Hc2CheckType.HTTP, Hc2CheckType.KEYWORD, Hc2CheckType.JSON, Hc2CheckType.DNS, Hc2CheckType.ICMP,
    Hc2CheckType.TCP, Hc2CheckType.PORT, Hc2CheckType.CERT, Hc2CheckType.PUSH, Hc2CheckType.WHOIS,
)

// Ausführungsfelder je Modus: Online → nur Standorte, Node → nur Node, Both → beides
internal data class ExecutionFields(val execution: Hc2Execution, val nodeId: String?, val locations: List<String>?)

internal fun executionFields(execution: Hc2Execution, nodeId: String?, locations: List<String>) = ExecutionFields(
    execution,
    nodeId.takeIf { execution != Hc2Execution.ONLINE },
    locations.takeIf { execution != Hc2Execution.LOCAL },
)

// Braucht die Änderung checks.move()? (fehlendes altes execution gilt als Online)
internal fun executionMoveNeeded(
    oldExec: Hc2Execution?, oldNodeId: String?, oldLocations: List<String>,
    exec: Hc2Execution, nodeId: String?, locations: List<String>,
): Boolean =
    (oldExec ?: Hc2Execution.ONLINE) != exec ||
        (exec != Hc2Execution.ONLINE && nodeId != oldNodeId) ||
        (exec != Hc2Execution.LOCAL && locations.toSet() != oldLocations.toSet())

private fun formatDouble(d: Double?): String =
    if (d == null) "" else if (d % 1.0 == 0.0) d.toLong().toString() else d.toString()

// Meldungstext für ErrorDialog (HTML): Sonderzeichen maskieren, Zeilenumbrüche erhalten
// Push-URL als sensibel markiert in die Zwischenablage (Android 13+ blendet die Vorschau aus)
private fun copySensitive(ctx: android.content.Context, text: String) {
    val cm = ctx.getSystemService(android.content.Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
    val clip = android.content.ClipData.newPlainText(ctx.getString(R.string.dom_hc_push_url), text)
    if (android.os.Build.VERSION.SDK_INT >= 33) {
        clip.description.extras = android.os.PersistableBundle().apply {
            putBoolean(android.content.ClipDescription.EXTRA_IS_SENSITIVE, true)
        }
    }
    cm.setPrimaryClip(clip)
}

private fun htmlText(s: String): String = TextUtils.htmlEncode(s).replace("\n", "<br>")

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun HealthcheckForm(navController: NavHostController, mainPadding: PaddingValues, editToken: String?) {
    val ctx = LocalContext.current
    val keyboard = LocalSoftwareKeyboardController.current
    val scope = rememberCoroutineScope()
    val isEdit = editToken != null

    // Lade-/Speicherzustand
    var loading by remember { mutableStateOf(true) }
    var saving by remember { mutableStateOf(false) }
    var spinnerText by remember { mutableStateOf(ctx.getString(R.string.dom_hc_saving)) }
    var account by remember { mutableStateOf<Hc2Account?>(null) }
    var channels by remember { mutableStateOf<List<Hc2Channel>>(emptyList()) }
    var detail by remember { mutableStateOf<Hc2CheckDetail?>(null) }
    val channelTypes = remember(loading) { Hc2ChannelTypeCache.peek() }

    // Dialoge
    var errorTitle by remember { mutableStateOf("") }
    var errorText by remember { mutableStateOf("") }
    var showError by remember { mutableStateOf(false) }
    var popAfterError by remember { mutableStateOf(false) }
    var requestType by remember { mutableStateOf(RequestTyp.UnAuthorized) }
    var showRequest by remember { mutableStateOf(false) }
    var popAfterRequest by remember { mutableStateOf(false) }
    var pushUrl by remember { mutableStateOf<String?>(null) }
    // Nur ein Pop-Pfad für Ladefehler (sonst würde auch der Detail-Screen entfernt)
    var popped by remember { mutableStateOf(false) }
    fun safePop() {
        if (popped) return
        popped = true
        navController.popBackStack()
    }

    // Formularfelder
    var type by remember { mutableStateOf(Hc2CheckType.HTTP) }
    var name by remember { mutableStateOf("") }
    var target by remember { mutableStateOf("") }
    var ps by remember { mutableStateOf(ParamsState.initial(Hc2CheckType.HTTP)) }
    var iniPs by remember { mutableStateOf(ParamsState.initial(Hc2CheckType.HTTP)) }

    var intervalValue by remember { mutableStateOf("") }
    var intervalUnit by remember { mutableStateOf(1) }
    var retryValue by remember { mutableStateOf("") }
    var retryUnit by remember { mutableStateOf(0) }
    var retries by remember { mutableStateOf("") }
    var timeout by remember { mutableStateOf("") }
    var connectTimeout by remember { mutableStateOf("") }
    var stabilize by remember { mutableStateOf("") }
    var invert by remember { mutableStateOf(false) }
    var ipMode by remember { mutableStateOf<Hc2IpMode?>(null) }

    var locations by remember { mutableStateOf<List<String>>(emptyList()) }
    var policy by remember { mutableStateOf<Hc2Policy?>(null) }
    var execSel by remember { mutableStateOf(Hc2Execution.ONLINE) }
    var nodeId by remember { mutableStateOf<String?>(null) }
    var nodes by remember { mutableStateOf<List<Hc2Node>>(emptyList()) }

    var notifyDown by remember { mutableStateOf(true) }
    var notifyUp by remember { mutableStateOf(true) }
    var notifyDegraded by remember { mutableStateOf(false) }
    var critical by remember { mutableStateOf(false) }
    var repeatMinutes by remember { mutableStateOf<Int?>(null) }
    var useDefaultChannels by remember { mutableStateOf(true) }
    var selectedChannels by remember { mutableStateOf<Set<Long>>(emptySet()) }

    var tags by remember { mutableStateOf("") }
    var group by remember { mutableStateOf("") }
    var description by remember { mutableStateOf("") }
    var createPaused by remember { mutableStateOf(false) }

    // Einklappbare Bereiche, standardmäßig zu; bei Validierungsfehlern darin automatisch geöffnet
    var advOpen by rememberSaveable { mutableStateOf(false) }
    var notifOpen by rememberSaveable { mutableStateOf(false) }

    // Push-Checks laufen nie auf Standorten/Nodes
    val execution = if (type == Hc2CheckType.PUSH) Hc2Execution.ONLINE else execSel
    val online = execution == Hc2Execution.ONLINE
    val nodeOnly = execution == Hc2Execution.LOCAL
    val usesLocations = execution != Hc2Execution.LOCAL && type != Hc2CheckType.PUSH
    // Gesamtregel: mehrere Standorte oder Standorte + Node
    val policyApplies = (usesLocations && locations.size > 1) || execution == Hc2Execution.BOTH
    val maxLocations = account?.locationsPerCheck?.takeIf { it > 0 } ?: Int.MAX_VALUE

    fun showApiError(e: IPv64Exception, popAfter: Boolean = false) {
        val err = e.toError(IPv64Context.Other)
        if (err.requestType != null) {
            requestType = err.requestType
            popAfterRequest = popAfter
            showRequest = true
        } else {
            errorTitle = err.title
            errorText = htmlText(err.text)
            popAfterError = popAfter
            showError = true
        }
    }

    fun showMessage(title: String, text: String, popAfter: Boolean = false) {
        errorTitle = title
        errorText = htmlText(text)
        popAfterError = popAfter
        showError = true
    }

    fun applyDetail(d: Hc2CheckDetail) {
        val t = d.type ?: Hc2CheckType.HTTP
        type = t
        name = d.name.orEmpty()
        target = d.target.orEmpty()
        ps = ParamsState.from(t, d.params)
        iniPs = ps
        secondsToDuration(d.intervalSeconds).let { intervalValue = it.first; intervalUnit = it.second }
        secondsToDuration(d.retryIntervalSeconds).let { retryValue = it.first; retryUnit = it.second }
        retries = d.retries?.toString().orEmpty()
        timeout = formatDouble(d.timeoutSeconds)
        connectTimeout = formatDouble(d.connectTimeoutSeconds)
        stabilize = d.stabilize?.toString().orEmpty()
        invert = d.invert ?: false
        ipMode = d.ipMode
        locations = d.locations
        policy = d.policy
        execSel = d.execution ?: Hc2Execution.ONLINE
        nodeId = d.nodeId
        notifyDown = d.notifyDown ?: true
        notifyUp = d.notifyUp ?: true
        notifyDegraded = d.notifyDegraded ?: false
        critical = d.critical ?: false
        repeatMinutes = d.repeatMinutes
        useDefaultChannels = d.channels.isEmpty()
        // IDs gelöschter Kanäle verwerfen (sonst 422 beim Speichern)
        val known = channels.mapNotNull { it.id }.toSet()
        val validIds = d.channels.filter { it in known }
        selectedChannels = validIds.toSet()
        if (validIds.isEmpty()) useDefaultChannels = true
        tags = d.tags.joinToString(", ")
        group = d.group.orEmpty()
        description = d.description.orEmpty()
    }

    // Sequenziell laden (Rate-Limit): Account, Kanäle, bei Bearbeitung der Check
    LaunchedEffect(Unit) {
        loading = true
        try {
            val client = IPv64Client.get(ctx)
            val acc = ipv64Retrying { client.hc2.account() }
            account = acc
            channels = Hc2ChannelCache.get(ctx)
            if (editToken != null) {
                val d = ipv64Retrying { client.hc2.checks.get(editToken) }
                detail = d
                applyDetail(d)
            } else {
                locations = acc.locations.mapNotNull { it.code }.take(1)
            }
            // Nodes nur laden, wenn es welche gibt oder der Check auf einem läuft; ein Fehler blockiert das Formular nicht
            if ((acc.nodes?.total ?: 1) > 0 || execSel != Hc2Execution.ONLINE) {
                try {
                    nodes = NodeListCache.get(ctx) { it.nodes.list() }
                } catch (_: IPv64Exception) {
                }
            }
        } catch (e: IPv64Exception) {
            showApiError(e, popAfter = true)
        } finally {
            loading = false
        }
    }

    if (isEdit && !loading && detail == null && !showError && !showRequest) {
        // Kein Token übergeben oder Laden fehlgeschlagen: Formular nicht anzeigen
        LaunchedEffect(Unit) { safePop() }
    }

    fun parseTags(): List<String> = tags.split(",").map { it.trim() }.filter { it.isNotEmpty() }.distinct()

    // Gemeinsame Prüfung der Eingaben, Fehlertext oder null
    fun validate(): String? {
        fun fail(msg: String, section: Int = 0): String {
            if (section == 1) advOpen = true
            if (section == 2) notifOpen = true
            return msg
        }
        if (name.isBlank()) return ctx.getString(R.string.dom_hc_v_name)
        if (type != Hc2CheckType.PUSH && type in CREATE_TYPE_ORDER && target.isBlank()) return ctx.getString(R.string.dom_hc_v_target)
        ps.validateIssue(type, target)?.let { (msg, adv) -> return fail(ctx.getString(msg), if (adv) 1 else 0) }
        durationToSeconds(intervalValue, intervalUnit).let {
            if (it == -1 || (it != null && it < 20)) return fail(ctx.getString(R.string.dom_hc_v_interval), 1)
        }
        durationToSeconds(retryValue, retryUnit).let {
            if (it == -1 || (it != null && it < 5)) return fail(ctx.getString(R.string.dom_hc_v_retry_interval), 1)
        }
        if (retries.isNotBlank() && retries.toIntOrNull()?.let { it in 0..10 } != true)
            return fail(ctx.getString(R.string.dom_hc_v_retries), 1)
        if (stabilize.isNotBlank() && stabilize.toIntOrNull()?.let { it in 1..20 } != true)
            return fail(ctx.getString(R.string.dom_hc_v_stabilize), 1)
        for ((label, v) in listOf(ctx.getString(R.string.dom_hc_f_timeout) to timeout, ctx.getString(R.string.dom_hc_f_connect_timeout) to connectTimeout)) {
            if (v.isNotBlank() && (v.toDoubleOrNull()?.let { it > 0 } != true)) return fail(ctx.getString(R.string.dom_hc_v_gt_zero, label), 1)
        }
        if (usesLocations && type != Hc2CheckType.PUSH) {
            if (locations.isEmpty()) return ctx.getString(R.string.dom_hc_v_location)
            if (locations.size > maxLocations) return ctx.getString(R.string.dom_hc_v_max_locations, maxLocations)
        }
        if (!online && nodeId == null) return ctx.getString(R.string.dom_hc_v_node)
        if (!useDefaultChannels && selectedChannels.isEmpty())
            return fail(ctx.getString(R.string.dom_hc_v_channel), 2)
        return null
    }

    fun finish() {
        Hc2CheckListCache.invalidate()
        navController.popBackStack()
    }

    fun saveCreate() {
        val ex = executionFields(execution, nodeId, locations)
        val input = Hc2CheckInput(
            name = name.trim(),
            type = type,
            target = if (type == Hc2CheckType.PUSH) null else target.trim(),
            params = ps.toParams(type, iniPs),
            intervalSeconds = durationToSeconds(intervalValue, intervalUnit),
            retryIntervalSeconds = durationToSeconds(retryValue, retryUnit),
            retries = retries.toIntOrNull(),
            connectTimeoutSeconds = connectTimeout.toDoubleOrNull(),
            timeoutSeconds = timeout.toDoubleOrNull(),
            invert = invert,
            stabilize = stabilize.toIntOrNull(),
            ipMode = ipMode,
            tags = parseTags(),
            group = group.trim().ifBlank { null },
            description = description.trim().ifBlank { null },
            paused = createPaused,
            critical = critical,
            execution = ex.execution,
            nodeId = ex.nodeId,
            locations = if (type == Hc2CheckType.PUSH) null else ex.locations,
            policy = if (policyApplies) policy else null,
            notifyDegraded = notifyDegraded,
            notifyDown = notifyDown,
            notifyUp = notifyUp,
            channels = if (useDefaultChannels) emptyList() else selectedChannels.sorted(),
            repeatMinutes = repeatMinutes,
        )
        saving = true
        spinnerText = ctx.getString(R.string.dom_hc_saving)
        scope.launch {
            try {
                val client = IPv64Client.get(ctx)
                val created = ipv64Retrying { client.hc2.checks.create(input) }
                Hc2CheckListCache.invalidate()
                val url = created.push?.url ?: created.push?.hubUrl
                if (type == Hc2CheckType.PUSH && !url.isNullOrBlank()) {
                    pushUrl = url
                } else {
                    navController.popBackStack()
                }
            } catch (e: IPv64Exception) {
                showApiError(e)
            } finally {
                saving = false
            }
        }
    }

    // Minimaler Diff gegen den geladenen Check
    fun buildUpdate(d: Hc2CheckDetail): Hc2CheckUpdate {
        fun <T> diff(new: T?, old: T?): T? = if (new != null && new != old) new else null
        fun text(new: String, old: String?): String? {
            val n = new.trim()
            return if (n == old.orEmpty()) null else n
        }

        val newTags = parseTags()
        val newChannels = if (useDefaultChannels) emptyList() else selectedChannels.sorted()
        val moveNeeded = type != Hc2CheckType.PUSH &&
            executionMoveNeeded(d.execution, d.nodeId, d.locations, execution, nodeId, locations)
        val paramsDirty = ps != iniPs
        return Hc2CheckUpdate(
            name = text(name, d.name),
            target = if (type == Hc2CheckType.PUSH) null else text(target, d.target),
            params = if (paramsDirty) ps.toParams(type, iniPs) else null,
            intervalSeconds = diff(durationToSeconds(intervalValue, intervalUnit), d.intervalSeconds),
            retryIntervalSeconds = diff(durationToSeconds(retryValue, retryUnit), d.retryIntervalSeconds),
            retries = diff(retries.toIntOrNull(), d.retries),
            connectTimeoutSeconds = diff(connectTimeout.toDoubleOrNull(), d.connectTimeoutSeconds),
            timeoutSeconds = diff(timeout.toDoubleOrNull(), d.timeoutSeconds),
            invert = diff(invert, d.invert ?: false),
            stabilize = diff(stabilize.toIntOrNull(), d.stabilize),
            ipMode = diff(ipMode, d.ipMode),
            tags = if (newTags.toSet() != d.tags.toSet() || newTags.size != d.tags.size) newTags else null,
            group = text(group, d.group),
            description = text(description, d.description),
            critical = diff(critical, d.critical ?: false),
            // Standort/Execution nie im PATCH, das übernimmt checks.move()
            policy = if (policyApplies && !moveNeeded) diff(policy, d.policy) else null,
            notifyDegraded = diff(notifyDegraded, d.notifyDegraded ?: false),
            notifyDown = diff(notifyDown, d.notifyDown ?: true),
            notifyUp = diff(notifyUp, d.notifyUp ?: true),
            channels = if (newChannels.toSet() != d.channels.toSet()) newChannels else null,
            repeatMinutes = diff(repeatMinutes, d.repeatMinutes),
        )
    }

    fun saveEdit(d: Hc2CheckDetail, token: String) {
        val update = buildUpdate(d)
        val moveNeeded = type != Hc2CheckType.PUSH &&
            executionMoveNeeded(d.execution, d.nodeId, d.locations, execution, nodeId, locations)
        // Die Policy gehört zum neuen Standortsatz und wird nach dem Wechsel gesetzt
        val policyAfterMove = if (moveNeeded && policyApplies && policy != d.policy) policy else null
        val ex = executionFields(execution, nodeId, locations)
        saving = true
        spinnerText = ctx.getString(R.string.dom_hc_saving)
        scope.launch {
            try {
                val client = IPv64Client.get(ctx)
                if (update != Hc2CheckUpdate()) {
                    val updated = ipv64Retrying { client.hc2.checks.update(token, update) }
                    detail = updated
                    iniPs = ps.copy(basicPassword = "")
                    ps = iniPs
                    Hc2CheckListCache.invalidate()
                }
                if (moveNeeded) {
                    spinnerText = ctx.getString(R.string.dom_hc_testing_setup)
                    when (val outcome = Hc2MoveRunner.move(ctx, token, ex.execution, ex.nodeId, ex.locations)) {
                        is Hc2MoveOutcome.Applied -> {
                            Hc2CheckListCache.invalidate()
                            if (policyAfterMove != null) {
                                spinnerText = ctx.getString(R.string.dom_hc_saving)
                                ipv64Retrying { client.hc2.checks.update(token, Hc2CheckUpdate(policy = policyAfterMove)) }
                            }
                            finish()
                            return@launch
                        }

                        is Hc2MoveOutcome.Failed -> {
                            showMessage(
                                ctx.getString(R.string.dom_hc_exec_not_changed),
                                ctx.getString(R.string.dom_hc_test_failed, outcome.message)
                            )
                            return@launch
                        }

                        is Hc2MoveOutcome.TimedOut -> {
                            showMessage(
                                ctx.getString(R.string.dom_hc_change_pending),
                                ctx.getString(R.string.dom_hc_test_timeout),
                                popAfter = true
                            )
                            return@launch
                        }
                    }
                }
                finish()
            } catch (e: IPv64Exception) {
                showApiError(e)
            } finally {
                saving = false
            }
        }
    }

    fun onSave() {
        keyboard?.hide()
        validate()?.let {
            showMessage(ctx.getString(R.string.dom_invalid_input), it)
            return
        }
        val d = detail
        if (editToken != null && d != null) saveEdit(d, editToken) else if (editToken == null) saveCreate()
    }

    Scaffold(
        topBar = {
            TopAppBar(
                navigationIcon = {
                    IconButton(onClick = { navController.popBackStack() }) {
                        Icon(painterResource(R.drawable.arrow_back_24px), contentDescription = stringResource(R.string.dom_close))
                    }
                },
                title = { Text(if (isEdit) stringResource(R.string.dom_hc_edit_title) else stringResource(R.string.dom_hc_new_title)) },
                modifier = Modifier.statusBarsPadding(),
                actions = {
                    IconButton(onClick = { onSave() }, enabled = !loading && !saving) {
                        Icon(painterResource(R.drawable.save_24px), contentDescription = stringResource(R.string.dom_save))
                    }
                }
            )
        },
        modifier = Modifier
            .fillMaxSize()
            .padding(mainPadding)
            .consumeWindowInsets(mainPadding)
    ) { inner ->
        if (!loading && (!isEdit || detail != null)) {
            Column(
                modifier = Modifier
                    .padding(inner)
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .imePadding()
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                // --- Grunddaten ---
                FormSectionTitle(stringResource(R.string.dom_hc_section_check))
                if (isEdit) {
                    FormTextField(stringResource(R.string.dom_type), type.label, {}, enabled = false)
                } else {
                    FormDropdown(
                        label = stringResource(R.string.dom_type), value = type, options = CREATE_TYPE_ORDER,
                        labelOf = { it.label },
                        onSelect = {
                            if (it != type) {
                                type = it
                                ps = ParamsState.initial(it)
                                iniPs = ps
                            }
                        }
                    )
                }
                FormTextField(stringResource(R.string.dom_name), name, { name = it })
                if (type != Hc2CheckType.PUSH) {
                    FormTextField(
                        stringResource(R.string.dom_hc_f_target), target, { target = it },
                        placeholder = type.targetHint, keyboardType = KeyboardType.Uri
                    )
                } else if (!isEdit) {
                    FormHint(stringResource(R.string.dom_hc_push_hint))
                }

                // --- Typabhängige Kernparameter ---
                if (type.hasEssentialParams()) {
                    HealthcheckParamsEditor(type, ps, { ps = it }, online = online, isEdit = isEdit, initial = iniPs)
                }

                // --- Ausführung ---
                if (type != Hc2CheckType.PUSH) {
                    FormSectionTitle(stringResource(R.string.dom_hc_section_execution))
                    if (nodes.isNotEmpty() || !online) {
                        FormDropdown(
                            label = stringResource(R.string.dom_hc_where_runs), value = execution, options = Hc2Execution.entries,
                            labelOf = {
                                when (it) {
                                    Hc2Execution.ONLINE -> ctx.getString(R.string.dom_hc_exec_online)
                                    Hc2Execution.LOCAL -> ctx.getString(R.string.dom_hc_node)
                                    Hc2Execution.BOTH -> ctx.getString(R.string.dom_hc_exec_both_short)
                                }
                            },
                            onSelect = {
                                execSel = it
                                if (it != Hc2Execution.ONLINE && nodeId == null) nodeId = nodes.singleOrNull()?.nodeId
                            }
                        )
                    }
                    if (!online) {
                        val nodeIds = nodes.mapNotNull { it.nodeId }.let { ids -> nodeId?.let { (ids + it).distinct() } ?: ids }
                        FormDropdown(
                            label = stringResource(R.string.dom_hc_node), value = nodeId, options = nodeIds,
                            labelOf = { id ->
                                if (id == null) ctx.getString(R.string.dom_hc_select_node) else {
                                    val n = nodes.firstOrNull { it.nodeId == id }
                                    val name = n?.name?.takeIf { it.isNotBlank() }
                                        ?: detail?.nodeName?.takeIf { id == detail?.nodeId } ?: id
                                    when (n?.online) {
                                        true -> ctx.getString(R.string.dom_hc_node_online, name)
                                        false -> ctx.getString(R.string.dom_hc_node_offline, name)
                                        null -> name
                                    }
                                }
                            },
                            onSelect = { nodeId = it }
                        )
                    }
                    if (usesLocations) {
                        Text(
                            if (maxLocations == Int.MAX_VALUE) stringResource(R.string.dom_hc_locations)
                            else stringResource(R.string.dom_hc_locations_max, maxLocations), style = MaterialTheme.typography.bodyMedium)
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            account?.locations.orEmpty().forEach { loc ->
                                val code = loc.code ?: return@forEach
                                val selected = code in locations
                                FilterChip(
                                    selected = selected,
                                    onClick = {
                                        locations = when {
                                            selected -> locations - code
                                            locations.size < maxLocations -> locations + code
                                            else -> locations
                                        }
                                    },
                                    label = { Text(loc.name?.takeIf { it.isNotBlank() } ?: code) }
                                )
                            }
                        }
                    }
                    if (isEdit) FormHint(stringResource(R.string.dom_hc_move_hint))
                }

                // --- Feinoptionen (eingeklappt) ---
                FormAccordion(stringResource(R.string.dom_hc_advanced), advOpen, { advOpen = !advOpen }) {
                    if (type.hasAdvancedParams()) {
                        FormSectionTitle(stringResource(R.string.dom_hc_type_options, type.label))
                        HealthcheckParamsEditor(
                            type, ps, { ps = it }, online = online, isEdit = isEdit, initial = iniPs, advanced = true
                        )
                    }
                    // --- Zeitplan ---
                    FormSectionTitle(stringResource(R.string.dom_hc_schedule))
                    FormHint(
                        if (isEdit) stringResource(R.string.dom_hc_clear_keeps)
                        else stringResource(R.string.dom_hc_empty_default)
                    )
                    DurationField(
                        stringResource(R.string.dom_hc_f_interval), intervalValue, intervalUnit,
                        { intervalValue = it }, { intervalUnit = it }, supporting = stringResource(R.string.dom_hc_min_20s)
                    )
                    DurationField(
                        stringResource(R.string.dom_hc_f_retry_interval), retryValue, retryUnit,
                        { retryValue = it }, { retryUnit = it }, supporting = stringResource(R.string.dom_hc_min_5s)
                    )
                    FormNumberField(stringResource(R.string.dom_hc_retries_range), retries, { retries = it })
                    FormNumberField(stringResource(R.string.dom_hc_timeout_s), timeout, { timeout = it }, decimal = true)
                    FormNumberField(stringResource(R.string.dom_hc_connect_timeout_s), connectTimeout, { connectTimeout = it }, decimal = true)
                    FormNumberField(
                        stringResource(R.string.dom_hc_stabilize_range), stabilize, { stabilize = it },
                        supporting = stringResource(R.string.dom_hc_stabilize_hint)
                    )
                    FormSwitchRow(stringResource(R.string.dom_hc_f_invert), invert, { invert = it })
                    FormDropdown(
                        label = stringResource(R.string.dom_hc_f_ip_mode), value = ipMode, options = (if (isEdit && detail?.ipMode != null) emptyList() else listOf(null)) + Hc2IpMode.entries,
                        labelOf = { it?.value ?: ctx.getString(R.string.dom_default) }, onSelect = { ipMode = it }
                    )
                    if (type != Hc2CheckType.PUSH) {
                        if (policyApplies) {
                            val bySources = execution == Hc2Execution.BOTH
                            FormDropdown(
                                label = stringResource(R.string.dom_hc_overall_rule), value = policy,
                                options = (if (isEdit && detail?.policy != null) emptyList() else listOf(null)) + Hc2Policy.entries,
                                labelOf = { p ->
                                    when (p) {
                                        null -> ctx.getString(R.string.dom_default)
                                        Hc2Policy.ALL -> ctx.getString(if (bySources) R.string.dom_hc_rule_all_sources else R.string.dom_hc_rule_all_locations)
                                        Hc2Policy.ANY -> ctx.getString(if (bySources) R.string.dom_hc_rule_any_sources else R.string.dom_hc_rule_any_locations)
                                        Hc2Policy.MAJORITY -> ctx.getString(if (bySources) R.string.dom_hc_rule_most_sources else R.string.dom_hc_rule_most_locations)
                                    }
                                },
                                onSelect = { policy = it }
                            )
                        }
                    }
                }
                FormAccordion(stringResource(R.string.dom_hc_notif_org), notifOpen, { notifOpen = !notifOpen }) {
                    // --- Benachrichtigungen ---
                    FormSectionTitle(stringResource(R.string.dom_hc_notifications))
                    FormSwitchRow(stringResource(R.string.dom_hc_notify_down), notifyDown, { notifyDown = it })
                    FormSwitchRow(stringResource(R.string.dom_hc_notify_up), notifyUp, { notifyUp = it })
                    FormSwitchRow(
                        stringResource(R.string.dom_hc_notify_degraded), notifyDegraded, { notifyDegraded = it },
                        supporting = stringResource(R.string.dom_hc_notify_partial)
                    )
                    FormSwitchRow(
                        stringResource(R.string.dom_hc_f_critical), critical, { critical = it },
                        supporting = stringResource(R.string.dom_hc_ignores_quiet)
                    )
                    FormDropdown(
                        label = stringResource(R.string.dom_hc_repeat_reminder),
                        value = repeatMinutes,
                        options = (REPEAT_OPTIONS + repeatMinutes).distinct().filter { !(isEdit && detail?.repeatMinutes != null && it == null) },
                        labelOf = { if (it == null) ctx.getString(R.string.dom_default) else repeatMinutesLabel(it) },
                        onSelect = { repeatMinutes = it }
                    )
                    FormSectionTitle(stringResource(R.string.dom_hc_channels))
                    HealthcheckChannelPicker(
                        useDefault = useDefaultChannels,
                        onUseDefaultChange = { useDefaultChannels = it },
                        channels = channels,
                        types = channelTypes,
                        selected = selectedChannels,
                        onToggle = { id ->
                            selectedChannels = if (id in selectedChannels) selectedChannels - id else selectedChannels + id
                        }
                    )

                    // --- Organisation ---
                    FormSectionTitle(stringResource(R.string.dom_hc_organisation))
                    FormTextField(stringResource(R.string.dom_hc_f_tags), tags, { tags = it }, supporting = stringResource(R.string.dom_hc_comma_separated))
                    FormTextField(stringResource(R.string.dom_hc_f_group), group, { group = it })
                    FormTextField(
                        stringResource(R.string.dom_hc_f_description), description, { description = it },
                        singleLine = false, minLines = 2
                    )
                    if (!isEdit) FormSwitchRow(
                        stringResource(R.string.dom_hc_create_paused), createPaused, { createPaused = it },
                        supporting = stringResource(R.string.dom_hc_create_paused_hint)
                    )
                }
            }
        }
    }

    if (loading || saving) {
        SpinnerDialog(spinnerText = if (loading) stringResource(R.string.dom_loading) else spinnerText)
    }

    if (showError) {
        ErrorDialog(
            onDismissRequest = { showError = false },
            onConfirmation = {
                showError = false
                if (popAfterError) safePop()
            },
            dialogTitle = errorTitle,
            dialogText = errorText
        )
    }

    if (showRequest) {
        RequestDialogs(
            onDismissRequest = { showRequest = false },
            onConfirmation = {
                showRequest = false
                if (popAfterRequest) safePop()
            },
            request = requestType
        )
    }

    pushUrl?.let { url ->
        val done = {
            pushUrl = null
            safePop()
        }
        // nicht wegwischbar, damit die URL nicht versehentlich verloren geht
        ActionSheet(title = stringResource(R.string.dom_hc_push_url), onDismiss = done, confirmLabel = stringResource(R.string.dom_done), onConfirm = done, dismissible = false) {
            Text(stringResource(R.string.dom_hc_push_call_hint))
            Text(url, style = MaterialTheme.typography.bodySmall)
            OutlinedButton(onClick = { copySensitive(ctx, url) }, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.dom_copy)) }
        }
    }
}

@Composable
private fun FormHint(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant
    )
}
