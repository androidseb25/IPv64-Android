package de.rpicloud.ipv64net.main.views

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import de.rpicloud.ipv64net.R
import de.rpicloud.ipv64net.main.views.common.ActionSheet
import de.rpicloud.ipv64net.helper.Hc2ChannelCache
import de.rpicloud.ipv64net.helper.IPv64Client
import de.rpicloud.ipv64net.helper.IPv64Context
import de.rpicloud.ipv64net.helper.displayName
import de.rpicloud.ipv64net.helper.ipv64Request
import de.rpicloud.ipv64net.helper.toError
import de.sr.ipv64.IPv64ApiException
import de.sr.ipv64.IPv64Exception
import de.sr.ipv64.model.Hc2Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import androidx.compose.ui.res.stringResource
import de.rpicloud.ipv64net.helper.AppStrings

private const val VERIFICATION_CODE_LENGTH = 6
private const val RESEND_COOLDOWN_SECONDS = 60

/**
 * Bestätigt einen Mail-/SMS-Kanal per Code: 1) Code senden, 2) 6-stelligen Code eingeben (erneut senden nach 60 s).
 * Fehler werden im Dialog angezeigt. Nach Erfolg wird der Kanal-Cache invalidiert und [onVerified] aufgerufen.
 */
@Composable
fun ChannelVerificationDialog(channel: Hc2Channel, onVerified: () -> Unit, onDismiss: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val channelId = channel.id

    var codeSent by rememberSaveable(channelId) { mutableStateOf(false) }
    var code by rememberSaveable(channelId) { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var errorText by remember { mutableStateOf<String?>(null) }
    var infoText by remember { mutableStateOf<String?>(null) }
    // Wird bei jedem Senden erhöht und startet den Countdown neu
    var sendCount by remember { mutableIntStateOf(0) }
    var resendSeconds by remember { mutableIntStateOf(0) }

    LaunchedEffect(sendCount) {
        if (sendCount == 0) return@LaunchedEffect
        resendSeconds = RESEND_COOLDOWN_SECONDS
        while (resendSeconds > 0) {
            delay(1000)
            resendSeconds--
        }
    }

    fun sendCode() {
        val id = channelId ?: return
        if (busy) return
        busy = true
        errorText = null
        infoText = null
        scope.launch {
            try {
                // Kein automatischer Retry: 429 bedeutet hier "zu viele Codes angefordert"
                ipv64Request { IPv64Client.get(ctx).hc2.channels.sendVerificationCode(id) }
                if (codeSent) infoText = AppStrings.get(R.string.app_ver_new_code)
                codeSent = true
                sendCount++
            } catch (e: IPv64ApiException) {
                errorText = if (e.isRateLimited) AppStrings.get(R.string.app_ver_too_many_codes)
                else e.toError(IPv64Context.Other).inlineText()
            } catch (e: IPv64Exception) {
                errorText = e.toError(IPv64Context.Other).inlineText()
            } finally {
                busy = false
            }
        }
    }

    fun verify() {
        val id = channelId ?: return
        if (busy || code.length != VERIFICATION_CODE_LENGTH) return
        busy = true
        errorText = null
        infoText = null
        scope.launch {
            try {
                ipv64Request { IPv64Client.get(ctx).hc2.channels.verify(id, code) }
                Hc2ChannelCache.invalidate()
                onVerified()
            } catch (e: IPv64ApiException) {
                errorText = when {
                    e.isRateLimited -> AppStrings.get(R.string.app_ver_too_many_attempts)
                    e.isValidationError || e.code.equals("invalid_code", ignoreCase = true) -> AppStrings.get(R.string.app_ver_invalid)
                    else -> e.toError(IPv64Context.Other).inlineText()
                }
            } catch (e: IPv64Exception) {
                errorText = e.toError(IPv64Context.Other).inlineText()
            } finally {
                busy = false
            }
        }
    }

    ActionSheet(
        title = stringResource(R.string.app_ver_title),
        onDismiss = onDismiss,
        // wie zuvor: nur über die Buttons schließen ("Later"), sonst ginge ein gesendeter Code verloren
        dismissible = false,
        confirmLabel = when {
            channelId == null -> stringResource(R.string.app_close)
            !codeSent -> stringResource(R.string.app_ver_send)
            else -> stringResource(R.string.app_ver_verify)
        },
        confirmEnabled = channelId == null || (!busy && (!codeSent || code.length == VERIFICATION_CODE_LENGTH)),
        onConfirm = when {
            channelId == null -> onDismiss
            !codeSent -> ({ sendCode() })
            else -> ({ verify() })
        }
    ) {
        if (channelId == null) {
            Text(stringResource(R.string.app_ver_not_in_app))
        } else if (!codeSent) {
            Text(stringResource(R.string.app_ver_will_send, channel.displayName))
            Text(
                stringResource(R.string.app_ver_limits),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        } else {
            Text(stringResource(R.string.app_ver_enter, channel.displayName))
            OutlinedTextField(
                value = code,
                onValueChange = { input ->
                    code = input.filter { it.isDigit() }.take(VERIFICATION_CODE_LENGTH)
                    errorText = null
                },
                label = { Text(stringResource(R.string.app_ver_code)) },
                singleLine = true,
                enabled = !busy,
                isError = errorText != null,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                modifier = Modifier.fillMaxWidth()
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                TextButton(onClick = { sendCode() }, enabled = !busy && resendSeconds == 0) {
                    Text(if (resendSeconds > 0) stringResource(R.string.app_ver_resend_wait, resendSeconds) else stringResource(R.string.app_ver_resend))
                }
            }
            Text(
                stringResource(R.string.app_ver_limits_short),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        infoText?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
        errorText?.let {
            Text(it, style = MaterialTheme.typography.bodySmall, color = colorResource(R.color.ipv64_red))
        }
        if (busy) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp, color = MaterialTheme.colorScheme.primary)
            }
        }
        if (channelId != null) TextButton(onClick = onDismiss, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.app_later)) }
    }
}
