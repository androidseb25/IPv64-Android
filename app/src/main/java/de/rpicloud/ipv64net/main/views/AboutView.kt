package de.rpicloud.ipv64net.main.views

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import androidx.navigation.NavHostController
import de.rpicloud.ipv64net.R
import de.rpicloud.ipv64net.helper.openUrl
import de.rpicloud.ipv64net.main.views.common.GroupDivider
import de.rpicloud.ipv64net.main.views.common.ListGroup
import de.rpicloud.ipv64net.main.views.common.ListRow
import de.rpicloud.ipv64net.main.views.common.ScreenScaffold
import de.rpicloud.ipv64net.models.Tab
import de.rpicloud.ipv64net.models.Tabs
import androidx.compose.ui.res.stringResource

@Composable
fun AboutView(navController: NavHostController, mainPadding: PaddingValues) {
    val context = LocalContext.current
    ScreenScaffold(title = Tabs.getLabel(Tab.about), navController = navController, mainPadding = mainPadding) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            item {
                ListGroup(title = stringResource(R.string.app_about_help)) {
                    ListRow(
                        title = stringResource(R.string.app_about_ip_differs),
                        subtitle = stringResource(R.string.app_about_ip_differs_hint),
                        leading = { StatusDot(R.color.ipv64_red) }
                    )
                    GroupDivider()
                    ListRow(
                        title = stringResource(R.string.app_about_ip_matches),
                        subtitle = stringResource(R.string.app_about_ip_matches_hint),
                        leading = { StatusDot(R.color.ipv64_green) }
                    )
                    GroupDivider()
                    ListRow(
                        title = stringResource(R.string.app_about_ip_unknown),
                        subtitle = stringResource(R.string.app_about_ip_unknown_hint),
                        leading = { StatusDot(R.color.ipv64_gray) }
                    )
                    GroupDivider()
                    ListRow(
                        title = stringResource(R.string.app_about_no_ip),
                        subtitle = stringResource(R.string.app_about_no_ip_hint),
                        leading = { StatusDot(R.color.ipv64_gray) }
                    )
                }
            }
            item {
                ListGroup(title = stringResource(R.string.app_about_what_title)) {
                    TextBlock(stringResource(R.string.app_about_what_text))
                }
            }
            item {
                ListGroup(title = stringResource(R.string.app_about_contact)) {
                    TextBlock(stringResource(R.string.app_about_contact_text))
                    GroupDivider()
                    ListRow(stringResource(R.string.app_about_email), subtitle = "info@ipv64.net", onClick = { openUrl(context, "mailto:info@ipv64.net") })
                    GroupDivider()
                    ListRow(stringResource(R.string.app_about_support), subtitle = "v64.tech", onClick = { openUrl(context, "https://v64.tech") })
                    GroupDivider()
                    ListRow(stringResource(R.string.app_about_legal), onClick = { openUrl(context, "https://node64.de/imprint/") })
                }
            }
            item {
                ListGroup(title = stringResource(R.string.app_about_app_title)) {
                    TextBlock(stringResource(R.string.app_about_app_text))
                    GroupDivider()
                    ListRow(stringResource(R.string.app_about_github_project), onClick = { openUrl(context, "https://github.com/androidseb25/IPv64-Android") })
                    GroupDivider()
                    ListRow(stringResource(R.string.app_about_github_author), onClick = { openUrl(context, "https://github.com/androidseb25") })
                }
            }
        }
    }
}

// Status wird zusätzlich im Text der Zeile genannt (Farbe allein trägt keine Bedeutung)
@Composable
private fun StatusDot(colorRes: Int) {
    Icon(
        painter = painterResource(id = R.drawable.circle_24px),
        contentDescription = null,
        tint = colorResource(colorRes),
        modifier = Modifier.size(16.dp)
    )
}

@Composable
private fun TextBlock(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurface,
        modifier = Modifier.fillMaxWidth().padding(16.dp)
    )
}
