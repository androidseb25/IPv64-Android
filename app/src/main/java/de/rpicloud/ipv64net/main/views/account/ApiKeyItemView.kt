package de.rpicloud.ipv64net.main.views.account

import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import de.rpicloud.ipv64net.R
import de.rpicloud.ipv64net.helper.TimedCache
import de.rpicloud.ipv64net.helper.formatGermanTime
import de.rpicloud.ipv64net.helper.formatRelative
import de.rpicloud.ipv64net.main.views.common.ListGroup
import de.rpicloud.ipv64net.main.views.common.ListRow
import de.rpicloud.ipv64net.main.views.common.StatusChip
import de.sr.ipv64.model.ApiKey
import de.sr.ipv64.model.ApiKeyCreated

/** API-Key-Liste (`apiKeys.list()`), 60 s; nach Anlegen/Löschen mit put() aktualisieren. Enthält keine Geheimnisse. */
val ApiKeyListCache: TimedCache<List<ApiKey>> = TimedCache(60_000L)

/** Gültigkeitsdauern beim Anlegen (Text-Ressource, Sekunden; 0 = unbegrenzt). */
val API_KEY_VALIDITIES: List<Pair<Int, Int>> = listOf(
    R.string.mon_ak_unlimited to 0,
    R.string.mon_ak_1d to 86_400,
    R.string.mon_ak_7d to 7 * 86_400,
    R.string.mon_ak_30d to 30 * 86_400,
    R.string.mon_ak_90d to 90 * 86_400,
    R.string.mon_ak_1y to 365 * 86_400,
)

/** Listeneintrag ohne Geheimnis (der volle Key wird nur einmal im SecretOnceDialog angezeigt). */
fun ApiKeyCreated.withoutSecret(): ApiKey = ApiKey(
    id = id, name = name, tokenHint = tokenHint, createdAt = createdAt,
    expiresAt = expiresAt, expired = expired, uses = uses
)

/**
 * Zeile eines API-Keys (in einer [ListGroup]): Name, Token-Hinweis (Anfang/Ende), Erstellt, Ablauf, Aufrufe.
 * [isCurrent]: der Key, mit dem diese App angemeldet ist → Chip "This app", Löschen nicht möglich.
 */
@Composable
fun ApiKeyItemView(key: ApiKey, isCurrent: Boolean, onDelete: () -> Unit) {
    val details = listOfNotNull(
        key.tokenHint?.takeIf { it.isNotBlank() },
        key.createdAt?.let { stringResource(R.string.mon_ak_created, it.formatGermanTime()) },
        if (key.expiresAt == null) stringResource(R.string.mon_ak_never) else stringResource(R.string.mon_ak_expires, key.expiresAt!!.formatGermanTime()),
        pluralStringResource(R.plurals.mon_ak_calls, (key.uses ?: 0).toInt(), key.uses ?: 0),
        if (isCurrent) stringResource(R.string.mon_ak_current_note) else null
    )
    ListRow(
        title = key.name?.takeIf { it.isNotBlank() } ?: stringResource(R.string.mon_ak_unnamed),
        subtitle = details.joinToString("\n"),
        subtitleMaxLines = 6,
        monospaceSubtitle = true,
        icon = R.drawable.key_24px,
        trailing = {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (isCurrent) StatusChip(stringResource(R.string.mon_ak_this_app), colorResource(R.color.ipv64_blue))
                if (key.expired == true) StatusChip(stringResource(R.string.mon_ak_expired), colorResource(R.color.ipv64_red))
                IconButton(onClick = onDelete, enabled = !isCurrent) {
                    Icon(
                        painter = painterResource(id = R.drawable.delete_24px),
                        contentDescription = stringResource(if (isCurrent) R.string.mon_ak_in_use else R.string.mon_ak_delete_cd),
                        tint = if (isCurrent) MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f)
                        else MaterialTheme.colorScheme.error
                    )
                }
            }
        }
    )
}

// Für "zuletzt verwendet"-Anzeigen in Account-Screens
internal fun kotlin.time.Instant?.relativeOrDash(): String = this?.formatRelative() ?: "–"
