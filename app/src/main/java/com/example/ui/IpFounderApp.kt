package com.example.ui

import android.content.res.Configuration
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bookmarks
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.Hub
import androidx.compose.material.icons.filled.NetworkCheck
import androidx.compose.material.icons.filled.Radar
import androidx.compose.material.icons.filled.Translate
import androidx.compose.material.icons.outlined.Bookmarks
import androidx.compose.material.icons.outlined.Build
import androidx.compose.material.icons.outlined.Hub
import androidx.compose.material.icons.outlined.NetworkCheck
import androidx.compose.material.icons.outlined.Radar
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavDestination.Companion.hierarchy
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.example.R
import com.example.ui.screens.ActivationScreen
import com.example.ui.screens.GeneratorScreen
import com.example.ui.screens.InspectorScreen
import com.example.ui.screens.PanelScreen
import com.example.ui.screens.QuotaStatusBanner
import com.example.ui.screens.ScannerScreen
import com.example.ui.screens.VaultScreen
import com.example.ui.theme.CyanElectric
import com.example.ui.theme.CyanMuted
import com.example.ui.theme.IpFounderTheme
import com.example.ui.theme.LocalAppResources
import com.example.ui.theme.ObsidianSurface
import com.example.ui.theme.str
import com.example.ui.viewmodel.IpFounderViewModel
import com.example.ui.viewmodel.UiEvent
import kotlinx.coroutines.launch
import java.util.Locale

const val ROUTE_SCANNER = "scanner"
const val ROUTE_PANEL = "panel"
const val ROUTE_GENERATOR = "generator"
const val ROUTE_INSPECTOR = "inspector"
const val ROUTE_VAULT = "vault"

private data class NavTab(
    val route: String,
    val labelRes: Int,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
    val testTag: String
)

private val NAV_TABS = listOf(
    NavTab(ROUTE_SCANNER, R.string.nav_scanner, Icons.Filled.Radar, Icons.Outlined.Radar, "nav_scanner"),
    NavTab(ROUTE_PANEL, R.string.nav_panel, Icons.Filled.Hub, Icons.Outlined.Hub, "nav_panel"),
    NavTab(ROUTE_GENERATOR, R.string.nav_generator, Icons.Filled.Build, Icons.Outlined.Build, "nav_generator"),
    NavTab(ROUTE_INSPECTOR, R.string.nav_inspector, Icons.Filled.NetworkCheck, Icons.Outlined.NetworkCheck, "nav_inspector"),
    NavTab(ROUTE_VAULT, R.string.nav_vault, Icons.Filled.Bookmarks, Icons.Outlined.Bookmarks, "nav_vault")
)

@Composable
fun IpFounderApp(viewModel: IpFounderViewModel = viewModel()) {
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val accessQuota by viewModel.accessQuota.collectAsStateWithLifecycle()
    val scannerState by viewModel.scannerState.collectAsStateWithLifecycle()
    val panelState by viewModel.panelState.collectAsStateWithLifecycle()
    val inspectorState by viewModel.inspectorState.collectAsStateWithLifecycle()
    val cleanIps by viewModel.cleanIps.collectAsStateWithLifecycle()
    val cidrs by viewModel.cidrs.collectAsStateWithLifecycle()
    val sessions by viewModel.sessions.collectAsStateWithLifecycle()
    val proxyNodes by viewModel.proxyNodes.collectAsStateWithLifecycle()
    val isReverifying by viewModel.isReverifyingVault.collectAsStateWithLifecycle()

    // Keep LocalContext as real Activity so ActivityResultRegistry, NavHost, and Intents never crash.
    // Provide localized Resources separately via LocalAppResources.
    val activityContext = LocalContext.current
    val baseConfig = LocalConfiguration.current
    val localizedResources = remember(activityContext, baseConfig, settings.languageCode) {
        val targetLocale = Locale(settings.languageCode)
        val config = Configuration(baseConfig).apply { setLocale(targetLocale) }
        activityContext.createConfigurationContext(config).resources
    }
    val layoutDirection = if (settings.languageCode == "fa") LayoutDirection.Rtl else LayoutDirection.Ltr

    CompositionLocalProvider(
        LocalAppResources provides localizedResources,
        LocalLayoutDirection provides layoutDirection
    ) {
        IpFounderTheme(darkTheme = true) {
            val navController = rememberNavController()
            val navBackStackEntry by navController.currentBackStackEntryAsState()
            val currentDestination = navBackStackEntry?.destination
            val snackbarHostState = remember { SnackbarHostState() }
            val scope = rememberCoroutineScope()

            LaunchedEffect(localizedResources) {
                viewModel.events.collect { event ->
                    when (event) {
                        is UiEvent.ShowMessage -> snackbarHostState.showSnackbar(event.message)
                        is UiEvent.ShowMessageRes -> {
                            snackbarHostState.showSnackbar(localizedResources.getString(event.resId))
                        }
                    }
                }
            }

            val noCidrMsg = str(R.string.scanner_no_cidr_warning)
            val savedToast = str(R.string.scanner_saved_toast)
            val injectedToast = str(R.string.scanner_injected_toast)
            val noCleanIpMsg = str(R.string.panel_no_clean_ip)
            val invalidCidrMsg = str(R.string.inspector_invalid_cidr)
            val manualSavedMsg = str(R.string.happ_manual_saved)
            val invalidCodeMsg = str(R.string.access_error_invalid_format)
            val alreadyUsedCodeMsg = str(R.string.access_error_already_used)
            val wrongAdminPinMsg = str(R.string.access_admin_pin_error)
            val pinUpdatedMsg = str(R.string.access_pin_updated)

            if (!accessQuota.isActivated) {
                Scaffold(
                    contentWindowInsets = WindowInsets.safeDrawing,
                    snackbarHost = { SnackbarHost(snackbarHostState) }
                ) { lockPadding ->
                    ActivationScreen(
                        accessQuota = accessQuota,
                        onRedeemCode = { code ->
                            viewModel.redeemOneTimeCode(
                                rawCode = code,
                                invalidMsg = invalidCodeMsg,
                                alreadyUsedMsg = alreadyUsedCodeMsg,
                                activatedMsg = { quota ->
                                    localizedResources.getString(R.string.access_activated_toast, quota)
                                }
                            )
                        },
                        onIssueAdminCode = { pin, quotaMb, autoActivate, onGenerated ->
                            viewModel.issueOneTimeCodeAsAdmin(
                                adminPin = pin,
                                quotaMb = quotaMb,
                                autoActivate = autoActivate,
                                wrongPinMsg = wrongAdminPinMsg,
                                activatedMsg = { quota ->
                                    localizedResources.getString(R.string.access_activated_toast, quota)
                                },
                                onGenerated = onGenerated
                            )
                        },
                        onToggleLanguage = { viewModel.toggleLanguage() },
                        onShowMessage = { msg -> scope.launch { snackbarHostState.showSnackbar(msg) } },
                        modifier = Modifier.padding(lockPadding)
                    )
                }
                return@IpFounderTheme
            }

            val navigateToTab: (String) -> Unit = { route ->
                navController.navigate(route) {
                    popUpTo(navController.graph.findStartDestination().id) {
                        saveState = true
                    }
                    launchSingleTop = true
                    restoreState = true
                }
            }

            BoxWithConstraints(
                modifier = Modifier
                    .fillMaxSize()
                    .background(MaterialTheme.colorScheme.background)
            ) {
                val useNavRail = maxWidth >= 600.dp

                Scaffold(
                    contentWindowInsets = WindowInsets.safeDrawing,
                    snackbarHost = { SnackbarHost(snackbarHostState) },
                    topBar = {
                        Column {
                            IpFounderTopBar(
                                onToggleLanguage = { viewModel.toggleLanguage() }
                            )
                            QuotaStatusBanner(
                                accessQuota = accessQuota,
                                onLockApp = { viewModel.lockAppManually() }
                            )
                        }
                    },
                    bottomBar = {
                        if (!useNavRail) {
                            NavigationBar(
                                containerColor = ObsidianSurface,
                                windowInsets = WindowInsets.navigationBars
                            ) {
                                NAV_TABS.forEach { tab ->
                                    val selected = currentDestination?.hierarchy?.any { it.route == tab.route } == true
                                    NavigationBarItem(
                                        selected = selected,
                                        onClick = { navigateToTab(tab.route) },
                                        icon = {
                                            Icon(
                                                imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                                                contentDescription = str(tab.labelRes)
                                            )
                                        },
                                        label = {
                                            Text(
                                                text = str(tab.labelRes),
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        },
                                        colors = NavigationBarItemDefaults.colors(
                                            selectedIconColor = CyanElectric,
                                            selectedTextColor = CyanElectric,
                                            indicatorColor = CyanMuted
                                        ),
                                        modifier = Modifier.testTag(tab.testTag)
                                    )
                                }
                            }
                        }
                    }
                ) { innerPadding ->
                    Row(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(innerPadding)
                    ) {
                        if (useNavRail) {
                            NavigationRail(
                                containerColor = ObsidianSurface,
                                modifier = Modifier.fillMaxHeight()
                            ) {
                                NAV_TABS.forEach { tab ->
                                    val selected = currentDestination?.hierarchy?.any { it.route == tab.route } == true
                                    NavigationRailItem(
                                        selected = selected,
                                        onClick = { navigateToTab(tab.route) },
                                        icon = {
                                            Icon(
                                                imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                                                contentDescription = str(tab.labelRes)
                                            )
                                        },
                                        label = { Text(str(tab.labelRes)) },
                                        colors = NavigationRailItemDefaults.colors(
                                            selectedIconColor = CyanElectric,
                                            selectedTextColor = CyanElectric,
                                            indicatorColor = CyanMuted
                                        ),
                                        modifier = Modifier.testTag(tab.testTag)
                                    )
                                }
                            }
                        }

                        Box(
                            contentAlignment = Alignment.TopCenter,
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight()
                        ) {
                            NavHost(
                                navController = navController,
                                startDestination = ROUTE_SCANNER,
                                modifier = Modifier
                                    .widthIn(max = 840.dp)
                                    .fillMaxSize()
                            ) {
                                composable(ROUTE_SCANNER) {
                                    ScannerScreen(
                                        scannerState = scannerState,
                                        settings = settings,
                                        savedIps = cleanIps,
                                        onSetScanMode = viewModel::setScanMode,
                                        onToggleScan = { viewModel.startOrStopScan(noCidrMsg) },
                                        onUpdateSni = viewModel::updateSniHost,
                                        onUpdatePort = viewModel::updatePort,
                                        onUpdateThreads = viewModel::updateThreads,
                                        onUpdateTargetCount = viewModel::updateTargetCount,
                                        onUpdateMaxPing = viewModel::updateMaxLatency,
                                        onUpdateVerifyTrace = viewModel::updateVerifyHttpTrace,
                                        onStarProbe = { probe -> viewModel.starCleanProbe(probe, savedToast) },
                                        onInjectProbe = { probe ->
                                            viewModel.injectCleanProbeIntoPanel(probe, injectedToast)
                                            navigateToTab(ROUTE_PANEL)
                                        },
                                        onInspectProbe = { probe ->
                                            viewModel.inspectIpDirectly(probe.ip, probe.port, probe.sni)
                                            navigateToTab(ROUTE_INSPECTOR)
                                        },
                                        onShowCopied = { msg -> scope.launch { snackbarHostState.showSnackbar(msg) } }
                                    )
                                }

                                composable(ROUTE_PANEL) {
                                    PanelScreen(
                                        panelState = panelState,
                                        nodes = proxyNodes,
                                        cleanIps = cleanIps,
                                        onUpdateSubUrl = viewModel::updateSubscriptionUrlInput,
                                        onUpdateRawInput = viewModel::updateRawConfigInput,
                                        onFetchSub = {
                                            viewModel.fetchSubscription(
                                                errorPrefix = { err -> localizedResources.getString(R.string.panel_fetch_error, err) },
                                                successMsg = { count -> localizedResources.getString(R.string.panel_parsed_count, count) },
                                                ipAppliedMsg = { ip -> localizedResources.getString(R.string.panel_ip_applied_from_url, ip) },
                                                invalidInputMsg = localizedResources.getString(R.string.panel_invalid_sub_input)
                                            )
                                        },
                                        onParseRaw = {
                                            viewModel.parseRawConfigs(
                                                successMsg = { count -> localizedResources.getString(R.string.panel_parsed_count, count) },
                                                errorMsg = localizedResources.getString(
                                                    R.string.panel_fetch_error,
                                                    localizedResources.getString(R.string.panel_invalid_sub_input)
                                                )
                                            )
                                        },
                                        onSetProtocolFilter = viewModel::setProtocolFilter,
                                        onToggleOnlyPatched = viewModel::toggleOnlyPatched,
                                        onToggleHappFragment = viewModel::toggleHappFragment,
                                        onSelectCleanIp = viewModel::selectCleanIpForPanel,
                                        onInjectBestIp = { viewModel.injectSelectedCleanIpIntoAll(noCleanIpMsg, injectedToast) },
                                        onCloneAcrossTopIps = { viewModel.cloneAcrossTopCleanIps(noCleanIpMsg, injectedToast) },
                                        onPingAllNodes = viewModel::pingAllNodes,
                                        onDeleteNode = viewModel::deleteProxyNode,
                                        onClearNodes = viewModel::clearProxyNodes,
                                        onSaveManualConfig = { cfg ->
                                            viewModel.saveManualHappConfig(cfg, manualSavedMsg)
                                        },
                                        onShowMessage = { msg -> scope.launch { snackbarHostState.showSnackbar(msg) } }
                                    )
                                }

                                composable(ROUTE_GENERATOR) {
                                    GeneratorScreen(
                                        cleanIps = cleanIps,
                                        proxyNodes = proxyNodes,
                                        selectedCleanIp = panelState.selectedCleanIp,
                                        onSaveToPanel = { cfg ->
                                            viewModel.saveManualHappConfig(cfg, manualSavedMsg)
                                        },
                                        onShowMessage = { msg -> scope.launch { snackbarHostState.showSnackbar(msg) } }
                                    )
                                }

                                composable(ROUTE_INSPECTOR) {
                                    InspectorScreen(
                                        inspectorState = inspectorState,
                                        cidrs = cidrs,
                                        onUpdateHost = viewModel::updateInspectorHost,
                                        onUpdatePort = viewModel::updateInspectorPort,
                                        onUpdateSni = viewModel::updateInspectorSni,
                                        onRunDeepProbe = viewModel::runDeepProbe,
                                        onToggleCidr = viewModel::toggleCidr,
                                        onAddCidr = { cidr, provider ->
                                            viewModel.addCustomCidr(cidr, provider, invalidCidrMsg)
                                        },
                                        onImportCidrsText = { content ->
                                            viewModel.importCidrsFromText(content) { count -> "+$count CIDR" }
                                        },
                                        onDeleteCidr = viewModel::deleteCidr
                                    )
                                }

                                composable(ROUTE_VAULT) {
                                    VaultScreen(
                                        savedIps = cleanIps,
                                        sessions = sessions,
                                        settings = settings,
                                        accessQuota = accessQuota,
                                        isReverifying = isReverifying,
                                        onReverifyAll = viewModel::reverifyAllSavedIps,
                                        onToggleStar = viewModel::toggleStarIp,
                                        onDeleteIp = viewModel::deleteSavedIp,
                                        onSelectIpForPanel = { ip ->
                                            viewModel.selectCleanIpForPanel(ip)
                                            navigateToTab(ROUTE_PANEL)
                                        },
                                        onUpdateTimeout = viewModel::updateSocketTimeout,
                                        onUpdateTracePath = viewModel::updateTracePath,
                                        onSetLanguage = viewModel::setLanguage,
                                        onRestoreCidrs = viewModel::restoreDefaultCidrs,
                                        onClearHistory = viewModel::clearScanSessions,
                                        onIssueAdminCode = { pin, quotaMb, autoActivate, onGenerated ->
                                            viewModel.issueOneTimeCodeAsAdmin(
                                                adminPin = pin,
                                                quotaMb = quotaMb,
                                                autoActivate = autoActivate,
                                                wrongPinMsg = wrongAdminPinMsg,
                                                activatedMsg = { quota ->
                                                    localizedResources.getString(R.string.access_activated_toast, quota)
                                                },
                                                onGenerated = onGenerated
                                            )
                                        },
                                        onAdjustQuotaMb = { pin, newQuotaMb ->
                                            viewModel.adjustQuotaMbAsAdmin(
                                                adminPin = pin,
                                                newQuotaMb = newQuotaMb,
                                                wrongPinMsg = wrongAdminPinMsg,
                                                updatedMsg = localizedResources.getString(
                                                    R.string.access_activated_toast,
                                                    "$newQuotaMb MB"
                                                )
                                            )
                                        },
                                        onUpdateAdminPin = { currentPin, newPin ->
                                            viewModel.updateAdminPin(
                                                currentPin = currentPin,
                                                newPin = newPin,
                                                wrongPinMsg = wrongAdminPinMsg,
                                                updatedMsg = pinUpdatedMsg
                                            )
                                        },
                                        onLockApp = { viewModel.lockAppManually() },
                                        onShowMessage = { msg -> scope.launch { snackbarHostState.showSnackbar(msg) } }
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun IpFounderTopBar(
    onToggleLanguage: () -> Unit
) {
    Surface(
        color = ObsidianSurface,
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(horizontal = 16.dp, vertical = 12.dp)
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = str(R.string.app_name),
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = str(R.string.tagline_subtitle),
                    style = MaterialTheme.typography.bodySmall,
                    color = CyanElectric,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Surface(
                onClick = onToggleLanguage,
                shape = RoundedCornerShape(10.dp),
                color = CyanMuted,
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .testTag("language_toggle_button")
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                ) {
                    Icon(
                        imageVector = Icons.Filled.Translate,
                        contentDescription = str(R.string.lang_switch),
                        tint = CyanElectric,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = str(R.string.lang_switch),
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = CyanElectric
                    )
                }
            }
        }
    }
}
