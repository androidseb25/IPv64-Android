package de.rpicloud.ipv64net.models

import androidx.compose.foundation.layout.RowScope
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.navigation.NavController
import androidx.compose.runtime.collectAsState
import androidx.navigation.NavGraph
import de.rpicloud.ipv64net.R
import de.rpicloud.ipv64net.main.views.network.ConnectedNodes
import androidx.annotation.StringRes
import de.rpicloud.ipv64net.helper.AppStrings

/**
 * Alle Navigationsziele. Die Route ist immer der Enum-Name (Tabs.getRoute(tab) == tab.name).
 * Neue Einträge müssen in getLabel und parentTab ergänzt werden (exhaustive when).
 */
enum class Tab {
    welcome,
    login,

    // Domains
    domains,
    domain_details,
    domain_settings,
    domain_record_edit,

    // Monitoring
    monitoring,
    healthcheck,
    healthcheck_new,
    healthcheck_edit,
    healthcheck_details,
    node_check_edit,
    node_check_details,
    monitor64_host_edit,
    monitor64_host_details,
    channels,
    channel_new,
    channel_edit,
    push_setup,
    hc2_activity,
    maintenance,
    maintenance_edit,
    hc2_settings,
    status_pages,
    status_page_edit,
    failover,
    failover_details,
    failover_edit,
    offline_pages,
    offline_page_edit,

    // Network
    network,
    cdn,
    cdn_details,
    cdn_settings,
    proxy64,
    proxy_host_edit,
    dns64,
    dns64_details,
    nodes,
    node_details,
    node_dns,
    node_dns_log,
    node_dns_upstream,
    node_dns_records,
    node_module,

    // Security (Unterseiten des Infrastructure-Tabs)
    threat_lookup,
    threat_stats,
    threat_watch,
    password_check,
    honeypot,

    // More (Route "settings")
    settings,
    account,
    account_details,
    account_edit,
    api_keys,
    account_links,
    logs,
    notification_logs,
    alarm_history,
    my_ip,
    about,
    whats_new
}

sealed class Tabs {
    companion object {
        /**
         * Tabs der unteren Leiste (Tab-Wurzeln), abhängig von direkt verbundenen Nodes (Compose-State, daher
         * recomponiert die Leiste beim Verbinden/Entfernen): CDN64 wird zu Proxy64, wenn eine Node Proxy64 aktiv
         * hat; DNS64 nur, wenn auf einer verbundenen Node das DNS64-Modul eingeschaltet ist. Monitoring- und Infrastructure-Hub sind vorerst nicht erreichbar.
         */
        val tabList: List<Tab>
            get() = listOfNotNull(
                Tab.domains,
                Tab.healthcheck,
                if (ConnectedNodes.proxyActive) Tab.proxy64 else Tab.cdn,
                Tab.dns64.takeIf { ConnectedNodes.dnsIds.isNotEmpty() },
                Tab.settings
            )

        /** Alle Ziele, die je Tab-Wurzel sein können (unabhängig vom aktuellen Node-Zustand). */
        val rootTabs: Set<Tab> = setOf(Tab.domains, Tab.healthcheck, Tab.cdn, Tab.proxy64, Tab.dns64, Tab.settings)

        @Composable
        fun RowScope.AddItem(
            tabBarItem: Tab,
            navController: NavController
        ) {
            val backStack by navController.currentBackStack.collectAsState()
            // Tab-Wurzel des Stacks (ein Tab-Tipp leert den Stack): so bleibt z. B. DNS64 → Local DNS markiert, auch
            // wenn der Unter-Screen sonst zu More gehört; Proxy64 teilt sich den Platz mit CDN64
            val rootRoute = backStack.firstOrNull { it.destination !is NavGraph }?.destination?.route
            val selected = parentTab(rootRoute) == parentTab(getRoute(tabBarItem))
            NavigationBarItem(
                selected = selected,
                onClick = {
                    navController.navigate(getRoute(tabBarItem)) {
                        popUpTo(navController.graph.id) {
                            saveState = true
                            inclusive = true
                        }
                        launchSingleTop = true
                        restoreState = true
                    }
                },
                icon = {
                    TabBarIconView(
                        isSelected = selected,
                        selectedIcon = getSelectedIcon(tabBarItem),
                        unselectedIcon = getUnSelectedIcon(tabBarItem),
                        title = getLabel(tabBarItem)
                    )
                },
                label = {
                    Text(
                        getLabel(tabBarItem),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        fontWeight = if (selected) FontWeight.Bold else null
                    )
                })
        }

        /** Route eines Ziels; immer der Enum-Name. */
        fun getRoute(tab: Tab): String = tab.name

        /** Ziel zu einer Route (null bei unbekannter Route). */
        fun fromRoute(route: String?): Tab? = route?.let { r -> Tab.entries.firstOrNull { it.name == r } }

        /**
         * Tab der unteren Leiste, zu dem eine Route gehört (für die Hervorhebung auf Unter-Screens).
         * null für welcome/login und unbekannte Routen.
         */
        fun parentTab(route: String?): Tab? = when (fromRoute(route) ?: return null) {
            Tab.welcome, Tab.login -> null

            Tab.domains, Tab.domain_details, Tab.domain_settings,
            Tab.domain_record_edit -> Tab.domains

            Tab.healthcheck, Tab.healthcheck_new, Tab.healthcheck_edit, Tab.healthcheck_details, Tab.node_check_edit, Tab.node_check_details,
            Tab.monitor64_host_edit, Tab.monitor64_host_details, Tab.alarm_history,
            // Vorerst nicht über die Oberfläche erreichbar (Monitoring-Hub und seine Bereiche)
            Tab.monitoring, Tab.hc2_activity, Tab.maintenance, Tab.maintenance_edit, Tab.status_pages,
            Tab.status_page_edit, Tab.failover, Tab.failover_details, Tab.failover_edit, Tab.offline_pages,
            Tab.offline_page_edit -> Tab.healthcheck

            // Proxy64 ersetzt CDN64 in der Leiste: gleicher Platz
            Tab.cdn, Tab.cdn_details, Tab.cdn_settings, Tab.proxy64, Tab.proxy_host_edit -> Tab.cdn

            Tab.dns64, Tab.dns64_details, Tab.node_dns, Tab.node_dns_log, Tab.node_dns_upstream, Tab.node_dns_records -> Tab.dns64

            // More: Account, Tools, Benachrichtigungen, Security und Nodes; network (Infrastructure-Hub) vorerst
            // nicht erreichbar
            Tab.settings, Tab.account, Tab.account_details, Tab.account_edit, Tab.api_keys, Tab.account_links,
            Tab.logs, Tab.notification_logs, Tab.my_ip, Tab.about, Tab.whats_new, Tab.channels, Tab.channel_new, Tab.channel_edit, Tab.push_setup,
            Tab.hc2_settings, Tab.network, Tab.nodes, Tab.node_details, Tab.node_module,
            Tab.threat_lookup, Tab.threat_stats, Tab.threat_watch, Tab.password_check, Tab.honeypot -> Tab.settings
        }

        /** Beschriftung eines Ziels als String-Ressource. */
        @StringRes
        fun labelRes(tab: Tab): Int = when (tab) {
            Tab.welcome -> R.string.app_tab_welcome
            Tab.login -> R.string.app_tab_login
            Tab.domains -> R.string.app_tab_domains
            Tab.domain_details -> R.string.app_tab_domain_details
            Tab.domain_settings -> R.string.app_tab_domain_settings
            Tab.domain_record_edit -> R.string.app_tab_domain_record_edit
            Tab.monitoring -> R.string.app_tab_monitoring
            Tab.healthcheck -> R.string.app_tab_healthcheck
            Tab.healthcheck_new -> R.string.app_tab_healthcheck_new
            Tab.healthcheck_edit -> R.string.app_tab_healthcheck_edit
            Tab.healthcheck_details -> R.string.app_tab_healthcheck_details
            Tab.node_check_edit -> R.string.app_tab_node_check_edit
            Tab.node_check_details -> R.string.app_tab_node_check_details
            Tab.monitor64_host_edit -> R.string.app_tab_monitor64_host_edit
            Tab.monitor64_host_details -> R.string.app_tab_monitor64_host_details
            Tab.node_dns_log -> R.string.app_tab_node_dns_log
            Tab.node_dns_upstream -> R.string.net_dns_upstream_title
            Tab.node_dns_records -> R.string.app_tab_node_dns_records
            Tab.channels -> R.string.app_tab_channels
            Tab.channel_new -> R.string.app_tab_channel_new
            Tab.channel_edit -> R.string.app_tab_channel_edit
            Tab.push_setup -> R.string.app_tab_push_setup
            Tab.hc2_activity -> R.string.app_tab_hc2_activity
            Tab.maintenance -> R.string.app_tab_maintenance
            Tab.maintenance_edit -> R.string.app_tab_maintenance_edit
            Tab.hc2_settings -> R.string.app_tab_hc2_settings
            Tab.status_pages -> R.string.app_tab_status_pages
            Tab.status_page_edit -> R.string.app_tab_status_page_edit
            Tab.failover -> R.string.app_tab_failover
            Tab.failover_details -> R.string.app_tab_failover_details
            Tab.failover_edit -> R.string.app_tab_failover_edit
            Tab.offline_pages -> R.string.app_tab_offline_pages
            Tab.offline_page_edit -> R.string.app_tab_offline_page_edit
            Tab.network -> R.string.app_tab_network
            Tab.cdn -> R.string.app_tab_cdn
            Tab.cdn_details -> R.string.app_tab_cdn_details
            Tab.cdn_settings -> R.string.app_tab_cdn_settings
            Tab.proxy64 -> R.string.app_tab_proxy64
            Tab.proxy_host_edit -> R.string.app_tab_proxy_host_edit
            Tab.dns64 -> R.string.app_tab_dns64
            Tab.dns64_details -> R.string.app_tab_dns64_details
            Tab.nodes -> R.string.app_tab_nodes
            Tab.node_details -> R.string.app_tab_node_details
            Tab.node_dns -> R.string.app_tab_node_dns
            Tab.node_module -> R.string.app_tab_node_module
            Tab.threat_lookup -> R.string.app_tab_threat_lookup
            Tab.threat_stats -> R.string.app_tab_threat_stats
            Tab.threat_watch -> R.string.app_tab_threat_watch
            Tab.password_check -> R.string.app_tab_password_check
            Tab.honeypot -> R.string.app_tab_honeypot
            Tab.settings -> R.string.app_tab_settings
            Tab.account -> R.string.app_tab_account
            Tab.account_details -> R.string.app_tab_account_details
            Tab.account_edit -> R.string.app_tab_account_edit
            Tab.api_keys -> R.string.app_tab_api_keys
            Tab.account_links -> R.string.app_tab_account_links
            Tab.logs -> R.string.app_tab_logs
            Tab.notification_logs -> R.string.app_tab_notification_logs
            Tab.alarm_history -> R.string.app_tab_alarm_history
            Tab.my_ip -> R.string.app_tab_my_ip
            Tab.about -> R.string.app_tab_about
            Tab.whats_new -> R.string.app_tab_whats_new
        }

        /** Titel bzw. Beschriftung eines Ziels (Tab-Leiste, TopAppBar, Hub-Einträge); folgt der App-Sprache. */
        fun getLabel(tab: Tab): String = AppStrings.get(labelRes(tab))

        /** Icon im ausgewählten Zustand (Tab-Leiste). */
        fun getSelectedIcon(tab: Tab): Int = when (tab) {
            Tab.domains -> R.drawable.domain_24px_fill
            Tab.monitoring -> R.drawable.monitor_heart_24px_fill
            Tab.network -> R.drawable.lan_24px_fill
            Tab.settings -> R.drawable.more_horiz_24px
            Tab.healthcheck -> R.drawable.ecg_heart_24px_fill
            Tab.channels -> R.drawable.notifications_unread_24px_fill
            else -> getUnSelectedIcon(tab)
        }

        /** Icon im nicht ausgewählten Zustand; auch Standard-Icon für Hub-Einträge (HubSection). */
        fun getUnSelectedIcon(tab: Tab): Int = when (tab) {
            Tab.domains -> R.drawable.domain_24px
            Tab.monitoring -> R.drawable.monitor_heart_24px
            Tab.network -> R.drawable.lan_24px
            Tab.settings -> R.drawable.more_horiz_24px
            Tab.healthcheck, Tab.node_check_edit, Tab.node_check_details -> R.drawable.ecg_heart_24px
            Tab.monitor64_host_edit, Tab.monitor64_host_details -> R.drawable.monitor_heart_24px
            Tab.channels, Tab.push_setup -> R.drawable.notifications_unread_24px
            Tab.hc2_activity -> R.drawable.history_24px
            Tab.maintenance, Tab.maintenance_edit -> R.drawable.construction_24px
            Tab.hc2_settings -> R.drawable.tune_24px
            Tab.status_pages, Tab.status_page_edit -> R.drawable.public_24px
            Tab.failover, Tab.failover_details, Tab.failover_edit -> R.drawable.alt_route_24px
            Tab.offline_pages, Tab.offline_page_edit -> R.drawable.web_asset_off_24px
            Tab.cdn, Tab.cdn_details, Tab.cdn_settings -> R.drawable.cloud_24px
            Tab.proxy64, Tab.proxy_host_edit -> R.drawable.swap_horiz_24px
            Tab.dns64, Tab.dns64_details, Tab.node_dns -> R.drawable.dns_24px
            Tab.nodes, Tab.node_details -> R.drawable.hub_24px
            Tab.node_module -> R.drawable.hub_24px
            Tab.threat_lookup -> R.drawable.search_24px
            Tab.threat_watch -> R.drawable.radar_24px
            Tab.threat_stats -> R.drawable.bar_chart_24px
            Tab.password_check -> R.drawable.password_24px
            Tab.honeypot -> R.drawable.pest_control_24px
            Tab.account, Tab.account_details, Tab.account_edit -> R.drawable.account_circle_24px
            Tab.api_keys -> R.drawable.key_24px
            Tab.account_links -> R.drawable.link_24px
            Tab.logs, Tab.notification_logs -> R.drawable.data_info_alert_24px
            Tab.alarm_history -> R.drawable.history_24px
            Tab.my_ip -> R.drawable.bring_your_own_ip_24px
            Tab.about -> R.drawable.info_24px
            Tab.whats_new -> R.drawable.bolt_24px
            Tab.domain_settings -> R.drawable.tune_24px
            Tab.domain_record_edit -> R.drawable.edit_24px
            else -> R.drawable.settings_24px
        }
    }
}

@Composable
fun TabBarIconView(
    isSelected: Boolean,
    selectedIcon: Int,
    unselectedIcon: Int,
    title: String,
    badgeNotify: Boolean = false,
    badgeAmount: Int? = null
) {
    BadgedBox(badge = { TabBarBadgeView(badgeNotify, badgeAmount) }) {
        Icon(
            painterResource(
                id = if (isSelected) {
                    selectedIcon
                } else {
                    unselectedIcon
                }
            ),
            contentDescription = title
        )
    }
}

@Composable
fun TabBarBadgeView(notification: Boolean = false, count: Int? = null) {
    if (count != null) {
        Badge {
            Text(count.toString())
        }
    } else if (notification) {
        Badge()
    }
}
