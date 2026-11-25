package de.rpicloud.ipv64net.main.views.monitoring

import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.foundation.layout.Row
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.painterResource
import de.rpicloud.ipv64net.R
import de.rpicloud.ipv64net.helper.formatRelative
import de.rpicloud.ipv64net.main.views.common.ListRow
import de.rpicloud.ipv64net.main.views.common.StatusChip
import de.sr.ipv64.model.StatusPage

// Zeile der Statusseiten-Liste; onOpen öffnet die öffentliche URL im Browser
@Composable
fun StatusPageItemView(page: StatusPage, onClick: () -> Unit, onOpen: () -> Unit) {
    val meta = listOfNotNull(
        pluralStringResource(R.plurals.mon_sp_checks, page.healthchecks.size, page.healthchecks.size),
        page.design?.let { stringResource(R.string.mon_sp_design, it) },
        page.lastViewedAt?.let { stringResource(R.string.mon_sp_viewed, it.formatRelative()) }
    ).joinToString(" · ")
    ListRow(
        title = page.name.orEmpty().ifBlank { page.slug.orEmpty().ifBlank { stringResource(R.string.mon_unnamed) } },
        subtitle = (page.url?.takeIf { it.isNotBlank() }?.let { "$it\n" }.orEmpty()) + meta,
        trailing = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (page.passwordProtected == true) StatusChip(stringResource(R.string.mon_sp_password), colorResource(R.color.ipv64_orange))
                else StatusChip(stringResource(R.string.mon_sp_public), colorResource(R.color.ipv64_green))
                if (!page.url.isNullOrBlank()) {
                    IconButton(onClick = onOpen) {
                        Icon(painterResource(R.drawable.open_in_new_24px), contentDescription = stringResource(R.string.mon_sp_open))
                    }
                }
            }
        },
        showChevron = false,
        onClick = onClick
    )
}
