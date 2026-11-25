package de.rpicloud.ipv64net.main.views

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.ui.res.stringResource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import de.rpicloud.ipv64net.R
import de.rpicloud.ipv64net.helper.copyText
import de.rpicloud.ipv64net.main.views.common.InfoRow
import de.rpicloud.ipv64net.main.views.common.ScreenshotProtectionHint
import de.rpicloud.ipv64net.main.views.common.screenshotDialogPolicy

/** Aktionen im Überlaufmenü der Domain-Detailansicht. */
enum class DomainAction { SETTINGS, DYNDNS, ROTATE_TOKEN, RESET, DELETE }

/**
 * Überlaufmenü (⋮) der Domain-Detailansicht: Token erneuern, Zurücksetzen und Löschen (Einstellungen und
 * DynDNS-Update sind Buttons im Screen). [enabled] = false solange die Domain noch nicht geladen ist.
 */
@Composable
fun DomainActionsMenu(enabled: Boolean, onAction: (DomainAction) -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    Box {
        IconButton(onClick = { expanded = true }, enabled = enabled) {
            Icon(painter = painterResource(id = R.drawable.more_vert_24px), contentDescription = stringResource(R.string.dom_more_actions))
        }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            fun pick(action: DomainAction) {
                expanded = false
                onAction(action)
            }
            DropdownMenuItem(
                text = { Text(stringResource(R.string.dom_rotate_token)) },
                leadingIcon = { Icon(painterResource(R.drawable.key_24px), null) },
                onClick = { pick(DomainAction.ROTATE_TOKEN) }
            )
            HorizontalDivider()
            DropdownMenuItem(
                text = { Text(stringResource(R.string.dom_reset_domain), color = colorResource(R.color.ipv64_red)) },
                leadingIcon = {
                    Icon(painterResource(R.drawable.restart_alt_24px), null, tint = colorResource(R.color.ipv64_red))
                },
                onClick = { pick(DomainAction.RESET) }
            )
            DropdownMenuItem(
                text = { Text(stringResource(R.string.dom_delete_domain), color = colorResource(R.color.ipv64_red)) },
                leadingIcon = {
                    Icon(painterResource(R.drawable.delete_24px), null, tint = colorResource(R.color.ipv64_red))
                },
                onClick = { pick(DomainAction.DELETE) }
            )
        }
    }
}

/**
 * Zeigt nach dem Erneuern des Update-Tokens die neue Update-URL (verdeckt, mit Anzeigen-Umschalter) und bietet
 * sensibles Kopieren an. Das Dialogfenster ist gegen Bildschirmaufnahmen geschützt. Die URL nie loggen.
 */
@Composable
fun RotatedTokenDialog(updateUrl: String, onDismiss: () -> Unit) {
    val ctx = LocalContext.current
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(painter = painterResource(id = R.drawable.key_24px), contentDescription = null) },
        title = { Text(stringResource(R.string.dom_new_update_url)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    stringResource(R.string.dom_token_rotated_msg),
                    style = MaterialTheme.typography.bodyMedium
                )
                InfoRow(label = stringResource(R.string.dom_update_url), value = updateUrl, sensitive = true, monospace = true)
                OutlinedButton(
                    onClick = { copyText(ctx, "Domain Update URL", updateUrl, sensitive = true) },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(stringResource(R.string.dom_copy_update_url))
                }
                ScreenshotProtectionHint()
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.dom_done)) } },
        properties = DialogProperties(securePolicy = screenshotDialogPolicy())
    )
}
