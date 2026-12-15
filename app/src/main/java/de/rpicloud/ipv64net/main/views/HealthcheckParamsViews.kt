package de.rpicloud.ipv64net.main.views

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.ui.platform.LocalContext
import androidx.annotation.StringRes
import androidx.compose.ui.res.stringResource
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuAnchorType
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import de.rpicloud.ipv64net.R
import de.rpicloud.ipv64net.main.views.common.SectionHeader
import de.sr.ipv64.model.Hc2CheckParams
import de.sr.ipv64.model.Hc2CheckType
import de.sr.ipv64.model.Hc2DnsRecordType
import de.sr.ipv64.model.Hc2DnsResolver
import de.sr.ipv64.model.Hc2JsonOp
import de.sr.ipv64.model.Hc2JsonRule

// ---------------------------------------------------------------------------------------------
// Zustand der typabhängigen Parameter (alles als Text, damit Eingaben unverändert bleiben)
// ---------------------------------------------------------------------------------------------

data class HeaderRow(val key: String = "", val value: String = "")

data class JsonRuleRow(val path: String = "", val op: Hc2JsonOp = Hc2JsonOp.EQ, val value: String = "")

// Einheiten für Zeitdauer-Felder
val DURATION_UNITS: List<Pair<Int, Int>> = listOf(
    R.string.dom_unit_seconds to 1,
    R.string.dom_unit_minutes to 60,
    R.string.dom_unit_hours to 3600,
    R.string.dom_unit_days to 86400,
)

// Sekunden → (Wert, Einheiten-Index) mit der größten Einheit, die ohne Rest teilt
fun secondsToDuration(seconds: Int?): Pair<String, Int> {
    if (seconds == null || seconds <= 0) return "" to 1
    for (idx in DURATION_UNITS.indices.reversed()) {
        val size = DURATION_UNITS[idx].second
        if (seconds % size == 0) return (seconds / size).toString() to idx
    }
    return seconds.toString() to 0
}

// Leer → null (Serverstandard), ungültig → -1
fun durationToSeconds(value: String, unitIdx: Int): Int? {
    if (value.isBlank()) return null
    val n = value.trim().toLongOrNull() ?: return -1
    val unit = DURATION_UNITS[unitIdx.coerceIn(DURATION_UNITS.indices)].second
    // Überlauf bei riesigen Eingaben darf die Bereichsprüfung nicht umgehen
    val total = try { Math.multiplyExact(n, unit.toLong()) } catch (_: ArithmeticException) { return -1 }
    return if (total in 0..Int.MAX_VALUE) total.toInt() else -1
}

data class ParamsState(
    // http / keyword
    val method: String = "GET",
    val acceptStatus: String = "",
    val followRedirects: Boolean = true,
    val maxRedirects: String = "",
    val keyword: String = "",
    val keywordAbsent: Boolean = false,
    val basicUser: String = "",
    val basicPassword: String = "",
    val headers: List<HeaderRow> = emptyList(),
    val body: String = "",
    val insecureTls: Boolean = false,
    val certMinDays: String = "",
    // json
    val jsonRules: List<JsonRuleRow> = emptyList(),
    val jsonAny: Boolean = false,
    // dns
    val recordType: Hc2DnsRecordType = Hc2DnsRecordType.A,
    val resolver: Hc2DnsResolver = Hc2DnsResolver.SYSTEM,
    val server: String = "",
    val values: String = "",
    val dnssec: Boolean = false,
    val minTtl: String = "",
    // dns / tcp / port
    val expect: String = "",
    // icmp
    val count: String = "",
    val maxLossPercent: String = "",
    val maxLatencyMs: String = "",
    // tcp / port / cert
    val port: String = "",
    val send: String = "",
    val tls: Boolean = false,
    // cert
    val minDays: String = "",
    val serverName: String = "",
    val skipChain: Boolean = false,
    val skipHostname: Boolean = false,
    // push
    val periodValue: String = "",
    val periodUnit: Int = 1,
    val graceValue: String = "",
    val graceUnit: Int = 1,
) {
    companion object {
        fun initial(type: Hc2CheckType): ParamsState = when (type) {
            Hc2CheckType.DNS -> ParamsState(expect = "any")
            Hc2CheckType.PORT -> ParamsState(expect = "open")
            else -> ParamsState()
        }

        // Geladene Parameter in den Formularzustand übernehmen; Passwörter kommen nie zurück ins Formular
        fun from(type: Hc2CheckType, p: Hc2CheckParams?): ParamsState {
            val base = initial(type)
            if (p == null) return base
            val (pv, pu) = secondsToDuration(p.periodSeconds)
            val (gv, gu) = secondsToDuration(p.graceSeconds)
            return base.copy(
                method = p.method?.takeIf { it.isNotBlank() } ?: base.method,
                acceptStatus = p.acceptStatus.orEmpty(),
                followRedirects = p.followRedirects ?: base.followRedirects,
                maxRedirects = p.maxRedirects?.toString().orEmpty(),
                keyword = p.keyword.orEmpty(),
                keywordAbsent = p.keywordAbsent ?: false,
                basicUser = p.basicUser.orEmpty(),
                basicPassword = "",
                headers = p.headers?.map { HeaderRow(it.key, it.value) }.orEmpty(),
                body = p.body.orEmpty(),
                insecureTls = p.insecureTls ?: false,
                certMinDays = p.certMinDays?.toString().orEmpty(),
                jsonRules = p.jsonRules?.map { JsonRuleRow(it.path, it.op, it.value.orEmpty()) }.orEmpty(),
                jsonAny = p.jsonAny ?: false,
                recordType = p.recordType ?: base.recordType,
                resolver = p.resolver ?: base.resolver,
                server = p.server.orEmpty(),
                values = p.values?.joinToString("\n").orEmpty(),
                dnssec = p.dnssec ?: false,
                minTtl = p.minTtl?.toString().orEmpty(),
                expect = p.expect?.takeIf { it.isNotBlank() } ?: base.expect,
                count = p.count?.toString().orEmpty(),
                maxLossPercent = p.maxLossPercent?.toString().orEmpty(),
                maxLatencyMs = p.maxLatencyMs?.toString().orEmpty(),
                port = p.port?.toString().orEmpty(),
                send = p.send.orEmpty(),
                tls = p.tls ?: false,
                minDays = p.minDays?.toString().orEmpty(),
                serverName = p.serverName.orEmpty(),
                skipChain = p.skipChain ?: false,
                skipHostname = p.skipHostname ?: false,
                periodValue = pv,
                periodUnit = pu,
                graceValue = gv,
                graceUnit = gu,
            )
        }
    }
}

// Text: nicht leer → Wert; sonst "" wenn vorher etwas drin stand (Löschen), sonst nicht senden
private fun txt(cur: String, ini: String): String? =
    if (cur.isNotBlank()) cur.trim() else if (ini.isNotBlank()) "" else null

private fun int(s: String): Int? = s.trim().toIntOrNull()

// Parameter für die Anfrage. Passwort und Header werden nur gesendet, wenn sie geändert wurden.
fun ParamsState.toParams(type: Hc2CheckType, ini: ParamsState): Hc2CheckParams? {
    return when (type) {
        Hc2CheckType.HTTP, Hc2CheckType.KEYWORD, Hc2CheckType.JSON -> Hc2CheckParams(
            method = method.trim().ifBlank { null },
            acceptStatus = txt(acceptStatus, ini.acceptStatus),
            followRedirects = followRedirects,
            maxRedirects = int(maxRedirects),
            keyword = if (type == Hc2CheckType.KEYWORD) keyword.trim() else null,
            keywordAbsent = if (type == Hc2CheckType.KEYWORD) keywordAbsent else null,
            basicUser = txt(basicUser, ini.basicUser),
            basicPassword = basicPassword.ifEmpty { null },
            headers = headersForRequest(ini),
            body = txt(body, ini.body),
            insecureTls = insecureTls,
            certMinDays = int(certMinDays),
            jsonRules = if (type == Hc2CheckType.JSON) jsonRules.map {
                Hc2JsonRule(
                    it.path.trim(), it.op,
                    if (it.op.needsValue()) it.value else null
                )
            } else null,
            jsonAny = if (type == Hc2CheckType.JSON) jsonAny else null,
        )

        Hc2CheckType.DNS -> Hc2CheckParams(
            recordType = recordType,
            resolver = resolver,
            server = if (resolver == Hc2DnsResolver.SERVER) server.trim() else null,
            expect = expect.ifBlank { null },
            values = if (expect == "contains" || expect == "equals" || expect == "regex")
                values.lines().map { it.trim() }.filter { it.isNotEmpty() } else null,
            dnssec = dnssec,
            minTtl = int(minTtl),
        )

        Hc2CheckType.ICMP -> Hc2CheckParams(
            count = int(count),
            maxLossPercent = int(maxLossPercent),
            maxLatencyMs = int(maxLatencyMs),
        )

        Hc2CheckType.TCP -> Hc2CheckParams(
            port = int(port),
            send = txt(send, ini.send),
            expect = txt(expect, ini.expect),
            tls = tls,
        )

        Hc2CheckType.PORT -> Hc2CheckParams(
            port = int(port),
            expect = expect.ifBlank { null },
        )

        Hc2CheckType.CERT -> Hc2CheckParams(
            port = int(port),
            minDays = int(minDays),
            serverName = txt(serverName, ini.serverName),
            skipChain = skipChain,
            skipHostname = skipHostname,
        )

        Hc2CheckType.PUSH -> Hc2CheckParams(
            periodSeconds = durationToSeconds(periodValue, periodUnit)?.takeIf { it >= 0 },
            graceSeconds = durationToSeconds(graceValue, graceUnit)?.takeIf { it >= 0 },
        )

        Hc2CheckType.WHOIS, Hc2CheckType.DOCKER, Hc2CheckType.PROXMOX -> null
    }
}

// Header nur senden, wenn der Nutzer sie geändert hat (null = Server behält die gespeicherten).
// Geänderte Header werden als komplette Map gesendet, unveränderte maskierte Platzhalter ("…", "****")
// fehlen darin aber, damit nie ein Platzhalter als echter Wert gespeichert wird. Ersetzt der Server die Map,
// gehen diese Header verloren; die UI weist deshalb darauf hin (headersNeedReentry).
private fun ParamsState.headersForRequest(ini: ParamsState): Map<String, String>? {
    val old = ini.headers.toHeaderMap()
    val now = headers.toHeaderMap()
    if (now == old) return null
    return now.filter { (k, v) -> !(old[k] == v && v.looksMasked()) }
}

// Header wurden geändert, obwohl noch unveränderte maskierte Werte enthalten sind
internal fun ParamsState.headersNeedReentry(ini: ParamsState): Boolean {
    val old = ini.headers.toHeaderMap()
    val now = headers.toHeaderMap()
    return now != old && now.any { (k, v) -> old[k] == v && v.looksMasked() }
}

private fun String.looksMasked(): Boolean =
    startsWith("…") || length >= 3 && (all { it == '*' || it == '•' || it == '●' } || equals("<redacted>", true) || equals("[redacted]", true))

private fun List<HeaderRow>.toHeaderMap(): Map<String, String> =
    filter { it.key.isNotBlank() }.associate { it.key.trim() to it.value }

fun Hc2JsonOp.needsValue(): Boolean = this != Hc2JsonOp.EXISTS && this != Hc2JsonOp.NOT_EXISTS

private fun inRange(s: String, range: IntRange): Boolean = s.isBlank() || (int(s)?.let { it in range } ?: false)

// Fehlertext oder null
@StringRes
fun ParamsState.validate(type: Hc2CheckType, target: String): Int? = validateIssue(type, target)?.first

// Fehlertext + ob das Feld im eingeklappten "Advanced"-Bereich liegt
fun ParamsState.validateIssue(type: Hc2CheckType, target: String): Pair<Int, Boolean>? {
    when (type) {
        Hc2CheckType.HTTP, Hc2CheckType.KEYWORD, Hc2CheckType.JSON -> {
            if (followRedirects && !inRange(maxRedirects, 0..50)) return R.string.dom_hc_pv_max_redirects to true
            if (!inRange(certMinDays, 0..3650)) return R.string.dom_hc_pv_cert_days to true
            if (headers.any { it.key.isBlank() && it.value.isNotBlank() }) return R.string.dom_hc_pv_header_name to true
            if (type == Hc2CheckType.KEYWORD && keyword.isBlank()) return R.string.dom_hc_pv_keyword to false
            if (type == Hc2CheckType.JSON) {
                if (jsonRules.isEmpty()) return R.string.dom_hc_pv_json_none to false
                if (jsonRules.size > 10) return R.string.dom_hc_pv_json_max to false
                if (jsonRules.any { it.path.isBlank() }) return R.string.dom_hc_pv_json_path to false
                if (jsonRules.any { it.op.needsValue() && it.value.isBlank() }) return R.string.dom_hc_pv_json_value to false
            }
        }

        Hc2CheckType.DNS -> {
            if (resolver == Hc2DnsResolver.SERVER && server.isBlank()) return R.string.dom_hc_pv_dns_server to true
            if (!inRange(minTtl, 0..Int.MAX_VALUE)) return R.string.dom_hc_pv_min_ttl to true
            if ((expect == "contains" || expect == "equals" || expect == "regex") && values.isBlank())
                return R.string.dom_hc_pv_expected_values to true
        }

        Hc2CheckType.ICMP -> {
            if (!inRange(count, 1..20)) return R.string.dom_hc_pv_packets to true
            if (!inRange(maxLossPercent, 0..100)) return R.string.dom_hc_pv_loss to true
            if (!inRange(maxLatencyMs, 0..Int.MAX_VALUE)) return R.string.dom_hc_pv_latency to true
        }

        Hc2CheckType.TCP, Hc2CheckType.PORT -> {
            if (!inRange(port, 1..65535)) return R.string.dom_hc_pv_port to false
            if (port.isBlank() && !target.contains(":")) return R.string.dom_hc_pv_port_or_target to false
        }

        Hc2CheckType.CERT -> {
            if (!inRange(port, 1..65535)) return R.string.dom_hc_pv_port to true
            if (!inRange(minDays, 0..3650)) return R.string.dom_hc_pv_min_days to true
        }

        Hc2CheckType.PUSH -> {
            if (durationToSeconds(periodValue, periodUnit) == -1) return R.string.dom_hc_pv_period to false
            if (durationToSeconds(graceValue, graceUnit) == -1) return R.string.dom_hc_pv_grace to false
        }

        Hc2CheckType.WHOIS, Hc2CheckType.DOCKER, Hc2CheckType.PROXMOX -> Unit
    }
    return null
}

// Typen mit Pflicht-/Kernparametern bzw. mit Feinoptionen (Rest des Formulars: Advanced)
fun Hc2CheckType.hasEssentialParams() = this in listOf(
    Hc2CheckType.KEYWORD, Hc2CheckType.JSON, Hc2CheckType.DNS, Hc2CheckType.TCP, Hc2CheckType.PORT, Hc2CheckType.PUSH,
)

fun Hc2CheckType.hasAdvancedParams() = when (this) {
    Hc2CheckType.WHOIS, Hc2CheckType.PUSH, Hc2CheckType.DOCKER, Hc2CheckType.PROXMOX -> false
    else -> true
}

// Einklappbarer Bereich (standardmäßig zu); Zustand liegt beim Aufrufer
@Composable
internal fun FormAccordion(title: String, expanded: Boolean, onToggle: () -> Unit, content: @Composable () -> Unit) {
    val expandedText = stringResource(R.string.dom_expanded)
    val collapsedText = stringResource(R.string.dom_collapsed)
    Column {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(role = Role.Button, onClick = onToggle)
                .semantics { stateDescription = if (expanded) expandedText else collapsedText }
                .padding(vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(title, style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
            Icon(
                painterResource(if (expanded) R.drawable.expand_less_24px else R.drawable.expand_more_24px),
                contentDescription = null
            )
        }
        AnimatedVisibility(expanded) {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) { content() }
        }
    }
}

// ---------------------------------------------------------------------------------------------
// Gemeinsame Formular-Bausteine
// ---------------------------------------------------------------------------------------------

@Composable
internal fun FormSectionTitle(text: String) {
    SectionHeader(text, Modifier.padding(top = 8.dp))
}

@Composable
internal fun FormSwitchRow(
    label: String,
    checked: Boolean,
    onChange: (Boolean) -> Unit,
    supporting: String? = null,
    enabled: Boolean = true,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(enabled = enabled) { onChange(!checked) },
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(label, style = MaterialTheme.typography.bodyLarge)
            if (supporting != null) Text(
                supporting,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Switch(checked = checked, onCheckedChange = onChange, enabled = enabled)
    }
}

@Composable
internal fun FormTextField(
    label: String,
    value: String,
    onValue: (String) -> Unit,
    modifier: Modifier = Modifier,
    placeholder: String? = null,
    supporting: String? = null,
    singleLine: Boolean = true,
    minLines: Int = 1,
    keyboardType: KeyboardType = KeyboardType.Text,
    visualTransformation: VisualTransformation = VisualTransformation.None,
    enabled: Boolean = true,
    secret: Boolean = false,
) {
    OutlinedTextField(
        value = value,
        onValueChange = onValue,
        label = { Text(label) },
        placeholder = placeholder?.let { { Text(it) } },
        supportingText = supporting?.let { { Text(it) } },
        singleLine = singleLine,
        minLines = minLines,
        enabled = enabled,
        textStyle = MaterialTheme.typography.bodyMedium,
        keyboardOptions = if (secret) KeyboardOptions(keyboardType = KeyboardType.Password, autoCorrectEnabled = false)
        else KeyboardOptions(keyboardType = keyboardType),
        visualTransformation = visualTransformation,
        modifier = modifier.fillMaxWidth()
    )
}

// Zahlenfeld; leer = Serverstandard
@Composable
internal fun FormNumberField(
    label: String,
    value: String,
    onValue: (String) -> Unit,
    modifier: Modifier = Modifier,
    decimal: Boolean = false,
    supporting: String? = null,
    enabled: Boolean = true,
) {
    FormTextField(
        label = label,
        value = value,
        onValue = { s ->
            var dot = false
            // Dezimalkomma wie Punkt behandeln, höchstens ein Trennzeichen
            onValue((if (decimal) s.replace(',', '.') else s).filter {
                it.isDigit() || (decimal && it == '.' && !dot).also { ok -> if (ok) dot = true }
            })
        },
        modifier = modifier,
        supporting = supporting,
        keyboardType = if (decimal) KeyboardType.Decimal else KeyboardType.Number,
        enabled = enabled
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun <T> FormDropdown(
    label: String,
    value: T,
    options: List<T>,
    labelOf: (T) -> String,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    optionEnabled: (T) -> Boolean = { true },
) {
    var expanded by remember { mutableStateOf(false) }
    ExposedDropdownMenuBox(
        expanded = expanded,
        onExpandedChange = { if (enabled) expanded = !expanded },
        modifier = modifier
    ) {
        OutlinedTextField(
            value = labelOf(value),
            onValueChange = {},
            readOnly = true,
            enabled = enabled,
            label = { Text(label) },
            textStyle = MaterialTheme.typography.bodyMedium,
            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded) },
            modifier = Modifier
                .menuAnchor(type = MenuAnchorType.PrimaryNotEditable, enabled = enabled)
                .fillMaxWidth()
        )
        ExposedDropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            options.forEach { option ->
                DropdownMenuItem(
                    text = { Text(labelOf(option)) },
                    enabled = optionEnabled(option),
                    onClick = {
                        expanded = false
                        onSelect(option)
                    }
                )
            }
        }
    }
}

// Zeitdauer mit Einheit; leer = Serverstandard
@Composable
internal fun DurationField(
    label: String,
    value: String,
    unitIdx: Int,
    onValue: (String) -> Unit,
    onUnit: (Int) -> Unit,
    supporting: String? = null,
) {
    val ctx = LocalContext.current
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.Top) {
        FormNumberField(
            label = label, value = value, onValue = onValue,
            modifier = Modifier.weight(1f), supporting = supporting
        )
        FormDropdown(
            label = stringResource(R.string.dom_hc_unit),
            value = unitIdx,
            options = DURATION_UNITS.indices.toList(),
            labelOf = { ctx.getString(DURATION_UNITS[it].first) },
            onSelect = onUnit,
            modifier = Modifier.width(140.dp)
        )
    }
}

// ---------------------------------------------------------------------------------------------
// Editoren pro Check-Typ
// ---------------------------------------------------------------------------------------------

private val HTTP_METHODS = listOf("GET", "HEAD", "POST", "PUT", "PATCH", "DELETE", "OPTIONS")

@Composable
fun HealthcheckParamsEditor(
    type: Hc2CheckType,
    state: ParamsState,
    onChange: (ParamsState) -> Unit,
    online: Boolean,
    isEdit: Boolean = false,
    initial: ParamsState? = null,
    advanced: Boolean = false,
) {
    val ctx = LocalContext.current
    // advanced=false: nur die Kernfelder des Typs, true: die übrigen Feinoptionen
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        when (type) {
            Hc2CheckType.HTTP, Hc2CheckType.KEYWORD, Hc2CheckType.JSON -> HttpParams(type, state, onChange, isEdit, initial, advanced)
            Hc2CheckType.DNS -> DnsParams(state, onChange, online, advanced)
            Hc2CheckType.ICMP -> if (advanced) {
                FormNumberField(stringResource(R.string.dom_hc_pf_packets), state.count, { onChange(state.copy(count = it)) })
                FormNumberField(
                    stringResource(R.string.dom_hc_pf_max_loss), state.maxLossPercent,
                    { onChange(state.copy(maxLossPercent = it)) })
                FormNumberField(
                    stringResource(R.string.dom_hc_pf_max_latency), state.maxLatencyMs, { onChange(state.copy(maxLatencyMs = it)) },
                    supporting = stringResource(R.string.dom_hc_pf_zero_off)
                )
            }

            Hc2CheckType.TCP -> {
                if (!advanced) FormNumberField(
                    stringResource(R.string.dom_hc_pf_port), state.port, { onChange(state.copy(port = it)) },
                    supporting = stringResource(R.string.dom_hc_pf_or_host_port)
                ) else {
                FormTextField(stringResource(R.string.dom_hc_pf_send), state.send, { onChange(state.copy(send = it)) })
                FormTextField(
                    stringResource(R.string.dom_hc_pf_expect_start), state.expect, { onChange(state.copy(expect = it)) }
                )
                FormSwitchRow(stringResource(R.string.dom_hc_pf_use_tls), state.tls, { onChange(state.copy(tls = it)) })
                }
            }

            Hc2CheckType.PORT -> if (!advanced) {
                FormNumberField(
                    stringResource(R.string.dom_hc_pf_port), state.port, { onChange(state.copy(port = it)) },
                    supporting = stringResource(R.string.dom_hc_pf_or_host_port)
                )
                FormDropdown(
                    label = stringResource(R.string.dom_hc_pf_expected_state),
                    value = state.expect.ifBlank { "open" },
                    options = listOf("open", "closed"),
                    labelOf = { ctx.getString(if (it == "closed") R.string.dom_hc_pf_closed else R.string.dom_hc_pf_open) },
                    onSelect = { onChange(state.copy(expect = it)) }
                )
            }

            Hc2CheckType.CERT -> if (advanced) {
                FormNumberField(stringResource(R.string.dom_hc_pf_port), state.port, { onChange(state.copy(port = it)) }, supporting = stringResource(R.string.dom_hc_pf_default_443))
                FormNumberField(
                    stringResource(R.string.dom_hc_pf_min_days), state.minDays, { onChange(state.copy(minDays = it)) }
                )
                FormTextField(stringResource(R.string.dom_hc_pf_sni), state.serverName, { onChange(state.copy(serverName = it)) })
                FormSwitchRow(stringResource(R.string.dom_hc_pf_skip_chain), state.skipChain, { onChange(state.copy(skipChain = it)) })
                FormSwitchRow(
                    stringResource(R.string.dom_hc_pf_skip_host), state.skipHostname, { onChange(state.copy(skipHostname = it)) })
            }

            Hc2CheckType.PUSH -> if (!advanced) {
                DurationField(
                    stringResource(R.string.dom_hc_pf_expected_interval), state.periodValue, state.periodUnit,
                    { onChange(state.copy(periodValue = it)) }, { onChange(state.copy(periodUnit = it)) },
                    supporting = stringResource(R.string.dom_hc_pf_between_pushes)
                )
                DurationField(
                    stringResource(R.string.dom_hc_pf_grace), state.graceValue, state.graceUnit,
                    { onChange(state.copy(graceValue = it)) }, { onChange(state.copy(graceUnit = it)) },
                    supporting = stringResource(R.string.dom_hc_pf_grace_hint)
                )
            }

            Hc2CheckType.WHOIS, Hc2CheckType.DOCKER, Hc2CheckType.PROXMOX -> Unit
        }
    }
}

@Composable
private fun HttpParams(
    type: Hc2CheckType, s: ParamsState, onChange: (ParamsState) -> Unit, isEdit: Boolean, initial: ParamsState?,
    advanced: Boolean,
) {
    if (!advanced) {
        if (type == Hc2CheckType.KEYWORD) FormTextField(stringResource(R.string.dom_hc_pf_keyword), s.keyword, { onChange(s.copy(keyword = it)) })
        if (type == Hc2CheckType.JSON) JsonRulesEditor(s, onChange)
        return
    }
    var showSecrets by remember { mutableStateOf(false) }
    FormDropdown(
        label = stringResource(R.string.dom_hc_pf_method),
        value = s.method.uppercase().ifBlank { "GET" },
        options = (HTTP_METHODS + s.method.uppercase()).distinct().filter { it.isNotBlank() },
        labelOf = { it },
        onSelect = { onChange(s.copy(method = it)) }
    )
    FormTextField(
        stringResource(R.string.dom_hc_pf_status_codes), s.acceptStatus, { onChange(s.copy(acceptStatus = it)) },
        placeholder = "200-299,301"
    )
    if (type == Hc2CheckType.KEYWORD) {
        FormSwitchRow(
            stringResource(R.string.dom_hc_pf_keyword_absent), s.keywordAbsent, { onChange(s.copy(keywordAbsent = it)) },
            supporting = stringResource(R.string.dom_hc_pf_keyword_absent_hint)
        )
    }
    FormSwitchRow(stringResource(R.string.dom_hc_pf_follow_redirects), s.followRedirects, { onChange(s.copy(followRedirects = it)) })
    if (s.followRedirects) FormNumberField(
        stringResource(R.string.dom_hc_pf_max_redirects), s.maxRedirects, { onChange(s.copy(maxRedirects = it)) }
    )
    FormTextField(stringResource(R.string.dom_hc_pf_basic_user), s.basicUser, { onChange(s.copy(basicUser = it)) })
    FormTextField(
        stringResource(R.string.dom_hc_pf_basic_password), s.basicPassword, { onChange(s.copy(basicPassword = it)) },
        // Hinweise zum gespeicherten Passwort gibt es nur beim Bearbeiten
        supporting = if (!isEdit) null
        else if (s.basicUser.isNotBlank() && s.basicPassword.isEmpty())
            stringResource(R.string.dom_hc_pf_reenter_password)
        else stringResource(R.string.dom_hc_pf_keep_password),
        secret = true,
        visualTransformation = PasswordVisualTransformation()
    )

    // Header: Werte maskiert, ein Umschalter für alle
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(stringResource(R.string.dom_hc_pf_headers), style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
        IconButton(onClick = { showSecrets = !showSecrets }) {
            Icon(
                painter = painterResource(if (showSecrets) R.drawable.visibility_off_24px else R.drawable.visibility_24px),
                contentDescription = if (showSecrets) stringResource(R.string.dom_hc_pf_hide_values) else stringResource(R.string.dom_hc_pf_show_values)
            )
        }
    }
    if (isEdit && initial != null && s.headersNeedReentry(initial)) Text(
        stringResource(R.string.dom_hc_pf_masked_headers),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant
    )
    s.headers.forEachIndexed { idx, row ->
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.Top) {
            FormTextField(
                stringResource(R.string.dom_name), row.key,
                { v -> onChange(s.copy(headers = s.headers.replaceAt(idx, row.copy(key = v)))) },
                modifier = Modifier.weight(1f)
            )
            FormTextField(
                stringResource(R.string.dom_value), row.value,
                { v -> onChange(s.copy(headers = s.headers.replaceAt(idx, row.copy(value = v)))) },
                modifier = Modifier.weight(1f),
                secret = true,
                visualTransformation = if (showSecrets) VisualTransformation.None else PasswordVisualTransformation()
            )
            IconButton(onClick = { onChange(s.copy(headers = s.headers.filterIndexed { i, _ -> i != idx })) }) {
                Icon(painterResource(R.drawable.delete_24px), contentDescription = stringResource(R.string.dom_hc_pf_remove_header))
            }
        }
    }
    TextButton(onClick = { onChange(s.copy(headers = s.headers + HeaderRow())) }) {
        Icon(painterResource(R.drawable.add_24px), contentDescription = null)
        Text(stringResource(R.string.dom_hc_pf_add_header), modifier = Modifier.padding(start = 8.dp))
    }

    FormTextField(
        stringResource(R.string.dom_hc_pf_body), s.body, { onChange(s.copy(body = it)) },
        singleLine = false, minLines = 3
    )
    FormSwitchRow(
        stringResource(R.string.dom_hc_pf_ignore_cert), s.insecureTls, { onChange(s.copy(insecureTls = it)) }
    )
    FormNumberField(
        stringResource(R.string.dom_hc_pf_cert_expires), s.certMinDays, { onChange(s.copy(certMinDays = it)) },
        supporting = stringResource(R.string.dom_hc_pf_https_only)
    )
}

private fun <T> List<T>.replaceAt(idx: Int, item: T): List<T> =
    mapIndexed { i, old -> if (i == idx) item else old }

@Composable
private fun JsonRulesEditor(s: ParamsState, onChange: (ParamsState) -> Unit) {
    Text(stringResource(R.string.dom_hc_pf_json_rules), style = MaterialTheme.typography.titleSmall)
    s.jsonRules.forEachIndexed { idx, rule ->
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.Top) {
                FormTextField(
                    stringResource(R.string.dom_hc_pf_path), rule.path,
                    { v -> onChange(s.copy(jsonRules = s.jsonRules.replaceAt(idx, rule.copy(path = v)))) },
                    modifier = Modifier.weight(1f), placeholder = "data.items[0].status"
                )
                IconButton(onClick = { onChange(s.copy(jsonRules = s.jsonRules.filterIndexed { i, _ -> i != idx })) }) {
                    Icon(painterResource(R.drawable.delete_24px), contentDescription = stringResource(R.string.dom_hc_pf_remove_rule))
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.Top) {
                FormDropdown(
                    label = stringResource(R.string.dom_hc_pf_operator), value = rule.op, options = Hc2JsonOp.entries,
                    labelOf = { it.value },
                    onSelect = { v -> onChange(s.copy(jsonRules = s.jsonRules.replaceAt(idx, rule.copy(op = v)))) },
                    modifier = Modifier.weight(1f)
                )
                if (rule.op.needsValue()) FormTextField(
                    stringResource(R.string.dom_value), rule.value,
                    { v -> onChange(s.copy(jsonRules = s.jsonRules.replaceAt(idx, rule.copy(value = v)))) },
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }
    if (s.jsonRules.size < 10) TextButton(onClick = { onChange(s.copy(jsonRules = s.jsonRules + JsonRuleRow())) }) {
        Icon(painterResource(R.drawable.add_24px), contentDescription = null)
        Text(stringResource(R.string.dom_hc_pf_add_rule), modifier = Modifier.padding(start = 8.dp))
    }
    if (s.jsonRules.size > 1) FormSwitchRow(
        stringResource(R.string.dom_hc_pf_any_rule), s.jsonAny, { onChange(s.copy(jsonAny = it)) },
        supporting = stringResource(R.string.dom_hc_pf_all_rules)
    )
}

@Composable
private fun DnsParams(s: ParamsState, onChange: (ParamsState) -> Unit, online: Boolean, advanced: Boolean) {
    if (!advanced) {
        FormDropdown(
            label = stringResource(R.string.dom_hc_pf_record_type), value = s.recordType, options = Hc2DnsRecordType.entries,
            labelOf = { it.value }, onSelect = { onChange(s.copy(recordType = it)) }
        )
        return
    }
    FormDropdown(
        label = stringResource(R.string.dom_hc_pf_resolver), value = s.resolver, options = Hc2DnsResolver.entries,
        labelOf = { it.value.replaceFirstChar { c -> c.uppercase() } },
        onSelect = { onChange(s.copy(resolver = it)) }
    )
    if (s.resolver == Hc2DnsResolver.SERVER) FormTextField(
        stringResource(R.string.dom_hc_pf_dns_server), s.server, { onChange(s.copy(server = it)) },
        placeholder = "1.1.1.1", supporting = stringResource(R.string.dom_hc_pf_ip_optional_port)
    )
    // public_ip gibt es nur lokal; ein vorhandener Wert bleibt auswählbar
    val expectOptions = buildList {
        addAll(listOf("any", "contains", "equals", "regex", "nxdomain"))
        if (!online || s.expect == "public_ip") add("public_ip")
    }
    FormDropdown(
        label = stringResource(R.string.dom_hc_pf_expected_answer), value = s.expect.ifBlank { "any" }, options = expectOptions,
        labelOf = { it }, onSelect = { onChange(s.copy(expect = it)) }
    )
    if (s.expect == "contains" || s.expect == "equals" || s.expect == "regex") FormTextField(
        if (s.expect == "regex") stringResource(R.string.dom_hc_pf_pattern) else stringResource(R.string.dom_hc_pf_expected_values), s.values, { onChange(s.copy(values = it)) },
        singleLine = false, minLines = 2, supporting = if (s.expect == "regex") null else stringResource(R.string.dom_hc_pf_one_per_line)
    )
    FormSwitchRow(stringResource(R.string.dom_hc_pf_dnssec), s.dnssec, { onChange(s.copy(dnssec = it)) })
    FormNumberField(
        stringResource(R.string.dom_hc_pf_min_ttl), s.minTtl, { onChange(s.copy(minTtl = it)) }, supporting = stringResource(R.string.dom_hc_pf_zero_any)
    )
}
