package de.rpicloud.ipv64net.main.views

import android.content.Intent
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Modifier
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import androidx.navigation.NavHostController
import de.rpicloud.ipv64net.BuildConfig
import de.rpicloud.ipv64net.R
import de.rpicloud.ipv64net.helper.CacheRegistry
import de.rpicloud.ipv64net.helper.PreferencesManager
import de.rpicloud.ipv64net.helper.SCREENSHOT_PROTECTION_ENABLED
import de.rpicloud.ipv64net.helper.findActivity
import de.rpicloud.ipv64net.helper.rememberScreenshotProtectionEnabled
import de.rpicloud.ipv64net.main.startup.activity.LoginActivity
import de.rpicloud.ipv64net.main.views.common.HubScreen
import de.rpicloud.ipv64net.main.views.common.HubSection
import de.rpicloud.ipv64net.main.views.common.ListGroup
import de.rpicloud.ipv64net.main.views.common.GroupDivider
import de.rpicloud.ipv64net.main.views.common.ListRow
import de.rpicloud.ipv64net.models.Tab
import de.rpicloud.ipv64net.models.Tabs
import me.zhanghai.compose.preference.ProvidePreferenceLocals
import me.zhanghai.compose.preference.rememberPreferenceState
import androidx.compose.ui.res.stringResource

/**
 * Hub "More": Account (Account, API keys, Account links), Nodes, Notifications (Channels, Notification settings),
 * Security (IP lookup & My IP, Password check, Honeypot), Tools (Logs), App (Lockscreen, About, YouTube, Discord)
 * und Logout als eigene Gruppe. Der Lockscreen-Schalter nutzt weiter die compose-preference-Einstellung
 * "LOCKSCREEN_ENABLED" und spiegelt sie in PreferencesManager.
 */
@Composable
fun SettingsView(navController: NavHostController, mainPadding: PaddingValues) {
    val ctx = LocalContext.current
    val screenshotProtectionEnabled = rememberScreenshotProtectionEnabled()

    ProvidePreferenceLocals {
        val lockScreenEnabled = rememberPreferenceState("LOCKSCREEN_ENABLED", false)

        val sections = listOf(
            HubSection(Tab.account, group = stringResource(R.string.app_settings_group_account)),
            HubSection(Tab.api_keys, group = stringResource(R.string.app_settings_group_account)),
            HubSection(Tab.account_links, group = stringResource(R.string.app_settings_group_account)),
            HubSection(Tab.nodes, subtitle = stringResource(R.string.app_settings_nodes_sub), group = stringResource(R.string.app_settings_group_nodes)),
            HubSection(Tab.channels, subtitle = stringResource(R.string.app_settings_channels_sub), group = stringResource(R.string.app_settings_group_notifications)),
            HubSection(Tab.hc2_settings, subtitle = stringResource(R.string.app_settings_hc2_sub), group = stringResource(R.string.app_settings_group_notifications)),
            HubSection(Tab.threat_lookup, subtitle = stringResource(R.string.app_settings_lookup_sub), group = stringResource(R.string.app_settings_group_security)),
            HubSection(Tab.password_check, subtitle = stringResource(R.string.app_settings_pw_sub), group = stringResource(R.string.app_settings_group_security)),
            HubSection(Tab.honeypot, subtitle = stringResource(R.string.app_settings_honey_sub), group = stringResource(R.string.app_settings_group_security)),
            HubSection(Tab.logs, group = stringResource(R.string.app_settings_group_tools)),
            HubSection(Tab.notification_logs, subtitle = stringResource(R.string.app_settings_notiflogs_sub), group = stringResource(R.string.app_settings_group_tools))
        )

        HubScreen(
            title = Tabs.getLabel(Tab.settings),
            navController = navController,
            mainPadding = mainPadding,
            sections = sections,
            footer = {
                appGroup(
                    lockScreenEnabled = lockScreenEnabled.value,
                    onLockScreenChange = { lockScreenEnabled.value = it },
                    screenshotProtectionEnabled = screenshotProtectionEnabled,
                    onScreenshotProtectionChange = {
                        PreferencesManager.saveBool(ctx, SCREENSHOT_PROTECTION_ENABLED, it)
                    },
                    onWhatsNew = { navController.navigate(Tabs.getRoute(Tab.whats_new)) { launchSingleTop = true } },
                    onAbout = { navController.navigate(Tabs.getRoute(Tab.about)) { launchSingleTop = true } },
                    onOpen = { url -> ctx.startActivity(Intent(Intent.ACTION_VIEW, url.toUri())) }
                )
                logoutGroup {
                    PreferencesManager.saveString(ctx, "APIKEY", "")
                    // Zwischengespeicherte Daten (u. a. Update-Tokens) aus dem Speicher entfernen
                    CacheRegistry.clearAll()
                    lockScreenEnabled.value = false
                    val activity = ctx.findActivity()

                    val intent = Intent(activity, LoginActivity::class.java)
                    intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    activity?.startActivity(intent)
                    activity?.finish()
                }
            }
        )

        LaunchedEffect(lockScreenEnabled.value) {
            PreferencesManager.saveBool(ctx, "LOCKSCREEN_ENABLED", lockScreenEnabled.value)
        }
    }
}

private fun LazyListScope.appGroup(
    lockScreenEnabled: Boolean,
    onLockScreenChange: (Boolean) -> Unit,
    screenshotProtectionEnabled: Boolean,
    onScreenshotProtectionChange: (Boolean) -> Unit,
    onWhatsNew: () -> Unit,
    onAbout: () -> Unit,
    onOpen: (String) -> Unit
) {
    item(key = "group_app") {
        ListGroup(title = stringResource(R.string.app_settings_group_app)) {
            ListRow(
                title = stringResource(R.string.app_settings_lockscreen),
                subtitle = if (lockScreenEnabled) stringResource(R.string.app_settings_enabled) else stringResource(R.string.app_settings_disabled),
                icon = R.drawable.fingerprint_24px,
                centerIcon = true,
                trailing = { Switch(checked = lockScreenEnabled, onCheckedChange = null) },
                modifier = Modifier.toggleable(value = lockScreenEnabled, role = Role.Switch, onValueChange = onLockScreenChange)
            )
            GroupDivider(56.dp)
            ListRow(
                title = stringResource(R.string.app_settings_screenshot),
                subtitle = stringResource(R.string.app_settings_screenshot_sub),
                icon = R.drawable.lock_24px,
                centerIcon = true,
                trailing = { Switch(checked = screenshotProtectionEnabled, onCheckedChange = null) },
                modifier = Modifier.toggleable(
                    value = screenshotProtectionEnabled,
                    role = Role.Switch,
                    onValueChange = onScreenshotProtectionChange
                )
            )
            GroupDivider(56.dp)
            LanguageRow()
            GroupDivider(56.dp)
            ListRow(title = Tabs.getLabel(Tab.whats_new), icon = R.drawable.bolt_24px, centerIcon = true, onClick = onWhatsNew)
            GroupDivider(56.dp)
            ListRow(title = Tabs.getLabel(Tab.about), icon = R.drawable.info_24px, centerIcon = true, onClick = onAbout)
            GroupDivider(56.dp)
            ListRow(title = "YouTube", icon = R.drawable.youtube_activity_24px, centerIcon = true, onClick = { onOpen("https://www.youtube.com/c/RaspberryPiCloud") })
            GroupDivider(56.dp)
            ListRow(title = "Discord", icon = R.drawable.discord_24px, centerIcon = true, onClick = { onOpen("https://discord.gg/rpicloud") })
            GroupDivider()
            ListRow(title = stringResource(R.string.app_settings_app_version), subtitle = stringResource(R.string.app_settings_build, BuildConfig.VERSION_NAME, BuildConfig.VERSION_CODE))
        }
    }
}

private fun LazyListScope.logoutGroup(onLogout: () -> Unit) {
    item(key = "group_logout") {
        // etwas Abstand, damit Logout nicht an der App-Gruppe klebt
        ListGroup(modifier = Modifier.padding(top = 16.dp)) {
            val error = MaterialTheme.colorScheme.error
            ListRow(title = stringResource(R.string.app_logout), icon = R.drawable.logout_24px, titleColor = error, iconTint = error, centerIcon = true, onClick = onLogout, showChevron = false)
        }
    }
}
