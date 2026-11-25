package de.rpicloud.ipv64net.main.views.network

import androidx.annotation.StringRes
import androidx.compose.ui.res.stringResource
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import de.rpicloud.ipv64net.main.views.common.GroupText
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import de.rpicloud.ipv64net.R
import de.rpicloud.ipv64net.main.views.common.ActionSheet
import de.rpicloud.ipv64net.helper.formatGermanTime
import de.rpicloud.ipv64net.helper.formatRelative
import de.rpicloud.ipv64net.main.views.FormDropdown
import de.rpicloud.ipv64net.main.views.FormNumberField
import de.rpicloud.ipv64net.main.views.common.EmptyState
import de.rpicloud.ipv64net.main.views.common.ExpandableListGroup
import de.rpicloud.ipv64net.main.views.common.GroupDivider
import de.rpicloud.ipv64net.main.views.common.ListRow
import de.rpicloud.ipv64net.main.views.common.SectionHeader
import de.rpicloud.ipv64net.main.views.common.StatusChip
import de.rpicloud.ipv64net.main.views.common.labelForToken
import de.sr.ipv64.model.Hc2Check
import de.sr.ipv64.model.Hc2Command
import de.sr.ipv64.model.Hc2CommandArgs
import de.sr.ipv64.model.Hc2ConflictKeep
import de.sr.ipv64.model.Hc2NodeCommandName
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

// =============================================================================================
// Befehle: Modell und Texte
// =============================================================================================

// Ein zu sendender Befehl; targetLabel = Name des betroffenen Checks (nur für Texte)
data class NodeCommand(
    val name: Hc2NodeCommandName,
    val args: Hc2CommandArgs? = null,
    val targetLabel: String? = null
)

@StringRes
fun Hc2NodeCommandName.labelRes(): Int = when (this) {
    Hc2NodeCommandName.RUN_CHECK -> R.string.net_cmd_run_check
    Hc2NodeCommandName.REPAIR -> R.string.net_cmd_repair
    Hc2NodeCommandName.PAUSE -> R.string.net_cmd_pause
    Hc2NodeCommandName.RESUME -> R.string.net_cmd_resume
    Hc2NodeCommandName.RESOLVE_CONFLICT -> R.string.net_cmd_resolve
}

@Composable
fun Hc2NodeCommandName.label(): String = stringResource(labelRes())

// Name aus der API (z. B. "run_check") lesbar machen; Unbekanntes bleibt unverändert
@Composable
fun String?.commandLabel(): String =
    Hc2NodeCommandName.entries.firstOrNull { it.value == this }?.label() ?: (this ?: stringResource(R.string.net_cmd_generic))

@Composable
fun NodeCommand.confirmText(nodeName: String): String {
    val target = targetLabel?.let { "\"$it\"" }
    return when (name) {
        Hc2NodeCommandName.RUN_CHECK -> stringResource(R.string.net_cmd_confirm_run, nodeName, target.toString())
        Hc2NodeCommandName.PAUSE -> stringResource(R.string.net_cmd_confirm_pause, nodeName, target.toString())
        Hc2NodeCommandName.RESUME -> stringResource(R.string.net_cmd_confirm_resume, nodeName, target.toString())
        Hc2NodeCommandName.REPAIR -> stringResource(R.string.net_cmd_confirm_repair, nodeName)
        Hc2NodeCommandName.RESOLVE_CONFLICT ->
            stringResource(R.string.net_cmd_confirm_resolve, args?.id.toString(), args?.keep.toString())
    }
}

fun JsonElement?.outputText(): String? {
    if (this == null || this is JsonNull) return null
    val text = if (this is JsonPrimitive) content else toString()
    return text.trim().takeIf { it.isNotEmpty() }?.take(400)
}

@Composable
private fun JsonObject?.argsText(checks: List<Hc2Check>): String? {
    if (this == null) return null
    val parts = mutableListOf<String>()
    (this["token"] as? JsonPrimitive)?.content?.let { parts += checks.labelForToken(it, androidx.compose.ui.platform.LocalContext.current) }
    (this["id"] as? JsonPrimitive)?.content?.let { parts += stringResource(R.string.net_cmd_arg_conflict, it) }
    (this["keep"] as? JsonPrimitive)?.content?.let { parts += stringResource(R.string.net_cmd_arg_keep, it) }
    return parts.joinToString(" · ").takeIf { it.isNotEmpty() }
}

// =============================================================================================
// Befehle pro Check
// =============================================================================================

// Befehl für einen Check der Node; null ohne Token
private fun Hc2Check.command(cmd: Hc2NodeCommandName): NodeCommand? {
    val t = token ?: return null
    return NodeCommand(cmd, Hc2CommandArgs(token = t), name?.takeIf { it.isNotBlank() } ?: "…" + t.takeLast(4))
}

/** ⋮-Menü einer Check-Zeile: Run check und Pause/Resume. Der Aufrufer bestätigt den Befehl ([onPick]) und sendet ihn. */
@Composable
fun CheckCommandMenu(check: Hc2Check, enabled: Boolean, onPick: (NodeCommand) -> Unit) {
    if (check.token == null) return
    var open by remember { mutableStateOf(false) }
    Box {
        IconButton(enabled = enabled, onClick = { open = true }) {
            Icon(
                painter = painterResource(R.drawable.more_vert_24px),
                contentDescription = stringResource(R.string.net_cmd_menu_cd, check.name.orEmpty().ifBlank { stringResource(R.string.net_cmd_check_fallback) })
            )
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            listOf(Hc2NodeCommandName.RUN_CHECK, if (check.paused == true) Hc2NodeCommandName.RESUME else Hc2NodeCommandName.PAUSE)
                .forEach { cmd ->
                    DropdownMenuItem(
                        text = { Text(cmd.label()) },
                        onClick = { open = false; check.command(cmd)?.let(onPick) }
                    )
                }
        }
    }
}


// Konflikt-Nummer und die Seite, die behalten wird
@Composable
fun ResolveConflictDialog(
    onConfirm: (id: Long, keep: Hc2ConflictKeep) -> Unit,
    onDismiss: () -> Unit
) {
    var number by remember { mutableStateOf("") }
    var keep by remember { mutableStateOf(Hc2ConflictKeep.SERVER) }
    val id = number.toLongOrNull()
    val serverLabel = stringResource(R.string.net_cmd_keep_server)
    val localLabel = stringResource(R.string.net_cmd_keep_local)

    ActionSheet(
        title = stringResource(R.string.net_cmd_resolve),
        onDismiss = onDismiss,
        confirmLabel = stringResource(R.string.net_continue),
        confirmEnabled = id != null,
        onConfirm = { id?.let { onConfirm(it, keep) } }
    ) {
        Text(
            stringResource(R.string.net_cmd_resolve_intro),
            style = MaterialTheme.typography.bodyMedium
        )
        FormNumberField(label = stringResource(R.string.net_cmd_conflict_number), value = number, onValue = { number = it })
        FormDropdown(
            label = stringResource(R.string.net_cmd_keep),
            value = keep,
            options = Hc2ConflictKeep.entries,
            labelOf = { if (it == Hc2ConflictKeep.SERVER) serverLabel else localLabel },
            onSelect = { keep = it }
        )
    }
}

// =============================================================================================
// Befehlsverlauf (wird erst beim Aufklappen geladen)
// =============================================================================================

fun LazyListScope.nodeCommandHistory(
    open: Boolean,
    loading: Boolean,
    loaded: Boolean,
    commands: List<Hc2Command>,
    checks: List<Hc2Check>,
    onToggle: () -> Unit,
    onRefresh: () -> Unit
) {
    item(key = "history") {
        ExpandableListGroup(
            title = stringResource(R.string.net_cmd_history),
            expanded = open,
            onToggle = onToggle,
            trailing = {
                if (loading) {
                    CircularProgressIndicator(modifier = Modifier.padding(end = 8.dp).size(24.dp), strokeWidth = 2.dp)
                } else if (open) {
                    IconButton(onClick = onRefresh) {
                        Icon(painter = painterResource(R.drawable.refresh_24px), contentDescription = stringResource(R.string.net_cmd_reload))
                    }
                }
            }
        ) {
            if (loaded && commands.isEmpty()) GroupText(stringResource(R.string.net_cmd_none))
            commands.forEachIndexed { index, command ->
                if (index > 0) GroupDivider()
                NodeCommandRow(command, checks)
            }
        }
    }
}

@Composable
private fun NodeCommandRow(command: Hc2Command, checks: List<Hc2Check>) {
    val times = listOfNotNull(
        command.createdAt?.let { stringResource(R.string.net_cmd_sent, it.formatRelative()) },
        command.doneAt?.let { stringResource(R.string.net_cmd_finished, it.formatGermanTime()) }
    ).joinToString(" · ")
    ListRow(
        title = command.name.commandLabel(),
        subtitle = listOfNotNull(command.args.argsText(checks), times.takeIf { it.isNotEmpty() }).joinToString("\n")
            .takeIf { it.isNotEmpty() },
        trailing = {
            when {
                command.doneAt == null -> StatusChip(stringResource(R.string.net_cmd_pending), colorResource(R.color.ipv64_orange))
                command.ok == true -> StatusChip(stringResource(R.string.net_ok_chip), colorResource(R.color.ipv64_green))
                command.ok == false -> StatusChip(stringResource(R.string.net_cmd_failed), colorResource(R.color.ipv64_red))
                else -> StatusChip(stringResource(R.string.net_cmd_done), colorResource(R.color.ipv64_gray))
            }
        }
    )
    command.output.outputText()?.let {
        Text(
            it,
            style = MaterialTheme.typography.bodySmall,
            fontFamily = FontFamily.Monospace,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 6,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 12.dp)
        )
    }
}
