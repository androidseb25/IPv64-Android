package de.rpicloud.ipv64net.main.views

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.appcompat.app.AppCompatDelegate
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.os.LocaleListCompat
import androidx.navigation.NavHostController
import de.rpicloud.ipv64net.BuildConfig
import de.rpicloud.ipv64net.R
import de.rpicloud.ipv64net.main.views.common.ActionSheet
import de.rpicloud.ipv64net.main.views.common.GroupDivider
import de.rpicloud.ipv64net.main.views.common.ListGroup
import de.rpicloud.ipv64net.main.views.common.ListRow
import de.rpicloud.ipv64net.main.views.common.ScreenScaffold
import de.rpicloud.ipv64net.models.Tab
import de.rpicloud.ipv64net.models.Tabs

private class WhatsNewEntry(@DrawableRes val icon: Int, @StringRes val title: Int, @StringRes val text: Int)

// Einträge der aktuellen Version (2.3.0)
private val whatsNewEntries = listOf(
    WhatsNewEntry(R.drawable.history_24px, R.string.whatsnew_alarms_title, R.string.whatsnew_alarms_text),
    WhatsNewEntry(R.drawable.dns_24px, R.string.whatsnew_dns_title, R.string.whatsnew_dns_text),
    WhatsNewEntry(R.drawable.lan_24px, R.string.whatsnew_nodes_title, R.string.whatsnew_nodes_text),
    WhatsNewEntry(R.drawable.public_24px, R.string.whatsnew_german_title, R.string.whatsnew_german_text),
    WhatsNewEntry(R.drawable.bar_chart_24px, R.string.whatsnew_proxy_title, R.string.whatsnew_proxy_text),
    WhatsNewEntry(R.drawable.cloud_24px, R.string.whatsnew_cdn_title, R.string.whatsnew_cdn_text),
    WhatsNewEntry(R.drawable.edit_24px, R.string.whatsnew_channels_title, R.string.whatsnew_channels_text),
    WhatsNewEntry(R.drawable.key_24px, R.string.whatsnew_apikey_title, R.string.whatsnew_apikey_text),
    WhatsNewEntry(R.drawable.bolt_24px, R.string.whatsnew_news_title, R.string.whatsnew_news_text),
    WhatsNewEntry(R.drawable.pest_control_24px, R.string.whatsnew_fixes_title, R.string.whatsnew_fixes_text)
)

@Composable
fun WhatsNewView(navController: NavHostController, mainPadding: PaddingValues) {
    ScreenScaffold(title = Tabs.getLabel(Tab.whats_new), navController = navController, mainPadding = mainPadding) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            item {
                ListGroup(stringResource(R.string.app_settings_build, BuildConfig.VERSION_NAME, BuildConfig.VERSION_CODE)) {
                    whatsNewEntries.forEachIndexed { i, e ->
                        if (i > 0) GroupDivider(56.dp)
                        ListRow(
                            title = stringResource(e.title),
                            subtitle = stringResource(e.text),
                            subtitleMaxLines = 6,
                            icon = e.icon
                        )
                    }
                }
            }
        }
    }
}

// Sprachauswahl (System/English/Deutsch) über AppCompatDelegate; Android startet die Activities neu
@Composable
fun LanguageRow() {
    var show by remember { mutableStateOf(false) }
    val current = AppCompatDelegate.getApplicationLocales().toLanguageTags().substringBefore(',').substringBefore('-')
    val options = listOf("" to R.string.language_system, "en" to R.string.language_english, "de" to R.string.language_german)
    ListRow(
        title = stringResource(R.string.language_title),
        subtitle = stringResource(options.firstOrNull { it.first == current }?.second ?: R.string.language_system),
        icon = R.drawable.public_24px,
        centerIcon = true,
        onClick = { show = true }
    )
    if (show) {
        ActionSheet(title = stringResource(R.string.language_title), onDismiss = { show = false }) {
            ListGroup {
                options.forEachIndexed { i, (tag, label) ->
                    if (i > 0) GroupDivider()
                    ListRow(
                        title = stringResource(label),
                        trailing = if (tag == current) {
                            { Icon(painterResource(R.drawable.check_24px), contentDescription = null) }
                        } else null,
                        onClick = {
                            show = false
                            AppCompatDelegate.setApplicationLocales(LocaleListCompat.forLanguageTags(tag))
                        }
                    )
                }
            }
        }
    }
}
