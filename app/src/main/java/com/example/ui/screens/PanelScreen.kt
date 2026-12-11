package com.example.ui.screens

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.AutoFixHigh
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Hub
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.Route
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.local.CleanIpEntity
import com.example.data.local.ProxyNodeEntity
import com.example.network.HappIntegrationHelper
import com.example.network.HappManualConfig
import com.example.network.ProxyConfigParser
import com.example.network.SubscriptionMetadata
import com.example.ui.components.HappManualConfigDialog
import com.example.ui.components.LatencyBadge
import com.example.ui.components.ProtocolBadge
import com.example.ui.components.TagBadge
import com.example.ui.theme.AmberLatency
import com.example.ui.theme.AmberMuted
import com.example.ui.theme.CyanElectric
import com.example.ui.theme.CyanMuted
import com.example.ui.theme.EmeraldMuted
import com.example.ui.theme.EmeraldSignal
import com.example.ui.theme.MonoSmallStyle
import com.example.ui.theme.ObsidianSurfaceVariant
import com.example.ui.theme.SlateBorder
import com.example.ui.theme.str
import com.example.ui.viewmodel.PanelUiState
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun PanelScreen(
    panelState: PanelUiState,
    nodes: List<ProxyNodeEntity>,
    cleanIps: List<CleanIpEntity>,
    onUpdateSubUrl: (String) -> Unit,
    onUpdateRawInput: (String) -> Unit,
    onFetchSub: () -> Unit,
    onParseRaw: () -> Unit,
    onSetProtocolFilter: (String) -> Unit,
    onToggleOnlyPatched: () -> Unit,
    onToggleHappFragment: (Boolean) -> Unit,
    onSelectCleanIp: (String) -> Unit,
    onInjectBestIp: () -> Unit,
    onCloneAcrossTopIps: () -> Unit,
    onPingAllNodes: () -> Unit,
    onDeleteNode: (Long) -> Unit,
    onClearNodes: () -> Unit,
    onSaveManualConfig: (HappManualConfig) -> Unit,
    onShowMessage: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val happInfo = remember(context) { HappIntegrationHelper.findInstalledHappApp(context) }

    var showRawPaste by remember { mutableStateOf(false) }
    var showIpPickerDialog by remember { mutableStateOf(false) }
    var showRoutingCard by remember { mutableStateOf(false) }
    var inspectedNodeForJson by remember { mutableStateOf<ProxyNodeEntity?>(null) }
    var manualEditConfig by remember { mutableStateOf<HappManualConfig?>(null) }

    var bypassIran by remember { mutableStateOf(true) }
    var blockAds by remember { mutableStateOf(true) }
    var fakeDns by remember { mutableStateOf(false) }

    if (showIpPickerDialog) {
        BackHandler { showIpPickerDialog = false }
    }
    if (inspectedNodeForJson != null) {
        BackHandler { inspectedNodeForJson = null }
    }

    val filteredNodes = remember(nodes, panelState.protocolFilter, panelState.onlyPatched) {
        nodes.filter { node ->
            val protoMatch = panelState.protocolFilter == "ALL" ||
                node.protocol.equals(panelState.protocolFilter, ignoreCase = true)
            val patchedMatch = !panelState.onlyPatched || node.injectedIp != null
            protoMatch && patchedMatch
        }
    }

    val exportText = remember(filteredNodes, panelState.subscriptionMetadata) {
        val title = panelState.subscriptionMetadata?.profileTitle?.ifBlank { null } ?: "IP Founder Clean"
        ProxyConfigParser.buildHappExportDocument(filteredNodes.map { it.patchedUri }, title)
    }

    val createTxtLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("text/plain")
    ) { uri ->
        if (uri != null) {
            try {
                context.contentResolver.openOutputStream(uri)?.use { out ->
                    out.write(exportText.toByteArray(Charsets.UTF_8))
                }
                onShowMessage("Exported ${filteredNodes.size} configs")
            } catch (e: Exception) {
                onShowMessage("Export failed: ${e.message}")
            }
        }
    }

    val copiedMsg = str(R.string.action_copied)
    val happNotInstalledMsg = str(R.string.panel_happ_not_installed)
    val happLaunchedMsg = str(R.string.happ_copied_launched)

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Installed Happ App Detector & Direct Clipboard Bridge Card
        item {
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = MaterialTheme.colorScheme.surface,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier
                        .border(
                            1.dp,
                            if (happInfo != null) EmeraldSignal.copy(alpha = 0.55f) else AmberLatency.copy(alpha = 0.45f),
                            RoundedCornerShape(18.dp)
                        )
                        .padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                            Box(
                                modifier = Modifier
                                    .size(10.dp)
                                    .clip(CircleShape)
                                    .background(if (happInfo != null) EmeraldSignal else AmberLatency)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = if (happInfo != null) {
                                    str(R.string.happ_app_detected, happInfo.packageName)
                                } else {
                                    str(R.string.happ_app_missing)
                                },
                                style = MaterialTheme.typography.titleSmall,
                                color = if (happInfo != null) EmeraldSignal else AmberLatency,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }

                        if (happInfo == null) {
                            TextButton(
                                onClick = {
                                    try {
                                        val releaseIntent = Intent(
                                            Intent.ACTION_VIEW,
                                            Uri.parse("https://github.com/Happ-proxy/happ-android/releases")
                                        )
                                        context.startActivity(releaseIntent)
                                    } catch (_: Exception) {
                                    }
                                },
                                modifier = Modifier.testTag("official_happ_github_button")
                            ) {
                                Text(str(R.string.happ_get_official), style = MaterialTheme.typography.labelSmall)
                            }
                        }
                    }

                    Button(
                        onClick = {
                            val urisText = filteredNodes.joinToString("\n") { it.patchedUri }
                            val payloadToCopy = urisText.ifBlank { panelState.subscriptionUrl.trim() }
                            if (payloadToCopy.isNotBlank()) {
                                val deepLinkTarget = filteredNodes.firstOrNull()?.patchedUri
                                    ?: panelState.subscriptionUrl.trim()
                                val deepLink = ProxyConfigParser.buildHappAddDeepLink(deepLinkTarget)
                                val opened = HappIntegrationHelper.copyAndOpenHapp(
                                    context = context,
                                    clipboardText = payloadToCopy,
                                    deepLinkUri = deepLink
                                )
                                onShowMessage(if (opened) happLaunchedMsg else happNotInstalledMsg)
                            }
                        },
                        enabled = filteredNodes.isNotEmpty() || panelState.subscriptionUrl.isNotBlank(),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (happInfo != null) EmeraldMuted else CyanMuted,
                            contentColor = if (happInfo != null) EmeraldSignal else CyanElectric
                        ),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("copy_and_open_happ_button")
                    ) {
                        Icon(Icons.AutoMirrored.Filled.OpenInNew, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = str(R.string.happ_copy_and_open),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        OutlinedButton(
                            onClick = {
                                val bestIp = cleanIps.find { it.ip == panelState.selectedCleanIp }?.ip
                                    ?: cleanIps.firstOrNull()?.ip
                                    ?: "104.16.132.229"
                                manualEditConfig = HappManualConfig(
                                    serverAddress = bestIp,
                                    fragmentSpec = if (panelState.enableHappFragment) panelState.fragmentSpec else ""
                                )
                            },
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 0.dp),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .weight(1f)
                                .height(46.dp)
                                .testTag("open_manual_happ_button")
                        ) {
                            Icon(Icons.Filled.Tune, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = str(R.string.happ_manual_btn),
                                style = MaterialTheme.typography.labelMedium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }

                        OutlinedButton(
                            onClick = { showRoutingCard = !showRoutingCard },
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 0.dp),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .weight(1f)
                                .height(46.dp)
                                .testTag("toggle_happ_routing_button")
                        ) {
                            Icon(Icons.Filled.Route, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = str(R.string.happ_routing_btn),
                                style = MaterialTheme.typography.labelMedium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    AnimatedVisibility(visible = showRoutingCard) {
                        HappRoutingJsonPanel(
                            bypassIran = bypassIran,
                            blockAds = blockAds,
                            fakeDns = fakeDns,
                            onToggleBypassIran = { bypassIran = it },
                            onToggleBlockAds = { blockAds = it },
                            onToggleFakeDns = { fakeDns = it },
                            onCopyJson = { json ->
                                HappIntegrationHelper.saveToClipboard(context, "Happ Routing JSON", json)
                                onShowMessage(copiedMsg)
                            },
                            onApplyRoutingInHapp = { json ->
                                val link = HappIntegrationHelper.buildHappRoutingOnAddLink(json)
                                val opened = HappIntegrationHelper.copyAndOpenHapp(
                                    context = context,
                                    clipboardText = link,
                                    deepLinkUri = link
                                )
                                onShowMessage(if (opened) happLaunchedMsg else happNotInstalledMsg)
                            }
                        )
                    }
                }
            }
        }

        // Subscription Fetch & Raw Paste Card
        item {
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = MaterialTheme.colorScheme.surface,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier
                        .border(1.dp, SlateBorder, RoundedCornerShape(20.dp))
                        .padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = str(R.string.panel_title),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )

                    OutlinedTextField(
                        value = panelState.subscriptionUrl,
                        onValueChange = onUpdateSubUrl,
                        label = { Text(str(R.string.panel_sub_url_label)) },
                        placeholder = { Text(str(R.string.panel_sub_url_hint)) },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("panel_sub_url_input")
                    )

                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Button(
                            onClick = onFetchSub,
                            enabled = !panelState.isFetching && panelState.subscriptionUrl.isNotBlank(),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = CyanElectric,
                                contentColor = MaterialTheme.colorScheme.onPrimary
                            ),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("fetch_sub_button")
                        ) {
                            if (panelState.isFetching) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(18.dp),
                                    strokeWidth = 2.dp,
                                    color = MaterialTheme.colorScheme.onPrimary
                                )
                            } else {
                                Icon(Icons.Filled.CloudDownload, contentDescription = null, modifier = Modifier.size(18.dp))
                            }
                            Spacer(modifier = Modifier.width(5.dp))
                            Text(
                                text = str(R.string.panel_fetch_btn),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }

                        OutlinedButton(
                            onClick = { showRawPaste = !showRawPaste },
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .height(48.dp)
                                .testTag("toggle_raw_paste_button")
                        ) {
                            Icon(
                                imageVector = if (showRawPaste) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = str(R.string.panel_parse_btn),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    AnimatedVisibility(visible = showRawPaste) {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedTextField(
                                value = panelState.rawInput,
                                onValueChange = onUpdateRawInput,
                                label = { Text(str(R.string.panel_raw_label)) },
                                minLines = 3,
                                maxLines = 6,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("raw_config_input")
                            )
                            Button(
                                onClick = onParseRaw,
                                enabled = panelState.rawInput.isNotBlank(),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(48.dp)
                                    .testTag("parse_raw_button")
                            ) {
                                Text(str(R.string.panel_parse_btn))
                            }
                        }
                    }
                }
            }
        }

        // Official Happ Subscription Metadata Card (Profile-Title, Subscription-Userinfo, Announce)
        panelState.subscriptionMetadata?.let { meta ->
            item {
                HappSubscriptionMetaCard(meta = meta)
            }
        }

        // Clean IP Injection, Happ Fragmentation & Export Controls
        item {
            val activeClean = cleanIps.find { it.ip == panelState.selectedCleanIp } ?: cleanIps.firstOrNull()
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = MaterialTheme.colorScheme.surface,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier
                        .border(1.dp, SlateBorder, RoundedCornerShape(18.dp))
                        .padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { if (cleanIps.isNotEmpty()) showIpPickerDialog = true }
                            .minimumInteractiveComponentSize()
                            .testTag("select_clean_ip_row")
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = if (activeClean != null) {
                                    str(R.string.panel_active_clean_ip, "${activeClean.ip} (${activeClean.colo})")
                                } else {
                                    str(R.string.panel_no_clean_ip)
                                },
                                style = MaterialTheme.typography.titleSmall,
                                color = if (activeClean != null) EmeraldSignal else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        if (cleanIps.isNotEmpty()) {
                            LatencyBadge(ms = activeClean?.tlsPingMs)
                        }
                    }

                    // Official Happ TLS Fragmentation toggle (fragment=10-50,10-30,tlshello)
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = str(R.string.panel_happ_fragment_toggle),
                                style = MaterialTheme.typography.bodyMedium
                            )
                            Text(
                                text = "fragment=${panelState.fragmentSpec}",
                                style = MonoSmallStyle,
                                color = CyanElectric
                            )
                        }
                        Switch(
                            checked = panelState.enableHappFragment,
                            onCheckedChange = onToggleHappFragment,
                            modifier = Modifier.testTag("happ_fragment_switch")
                        )
                    }

                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Button(
                            onClick = onInjectBestIp,
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 0.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = EmeraldMuted,
                                contentColor = EmeraldSignal
                            ),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("inject_best_ip_button")
                        ) {
                            Icon(Icons.Filled.AutoFixHigh, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = str(R.string.panel_inject_selected_ip),
                                style = MaterialTheme.typography.labelMedium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        OutlinedButton(
                            onClick = onCloneAcrossTopIps,
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 0.dp),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("clone_top_ips_button")
                        ) {
                            Icon(Icons.Filled.Layers, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = str(R.string.panel_inject_top_all),
                                style = MaterialTheme.typography.labelMedium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState())
                    ) {
                        OutlinedButton(
                            onClick = onPingAllNodes,
                            enabled = !panelState.isTestingNodes && nodes.isNotEmpty(),
                            modifier = Modifier
                                .height(44.dp)
                                .testTag("ping_nodes_button")
                        ) {
                            Icon(Icons.Filled.Speed, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(str(R.string.panel_test_nodes))
                        }
                        OutlinedButton(
                            onClick = {
                                if (filteredNodes.isNotEmpty()) {
                                    val b64 = ProxyConfigParser.encodeAsBase64Subscription(filteredNodes.map { it.patchedUri })
                                    HappIntegrationHelper.saveToClipboard(context, "Happ Base64 Sub", b64)
                                    onShowMessage(copiedMsg)
                                }
                            },
                            enabled = filteredNodes.isNotEmpty(),
                            modifier = Modifier
                                .height(44.dp)
                                .testTag("copy_b64_sub_button")
                        ) {
                            Icon(Icons.Filled.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(str(R.string.panel_copy_b64))
                        }
                        OutlinedButton(
                            onClick = {
                                if (filteredNodes.isNotEmpty()) {
                                    try {
                                        createTxtLauncher.launch("ipfounder_happ_sub.txt")
                                    } catch (e: Exception) {
                                        onShowMessage(e.message ?: "Export unavailable")
                                    }
                                }
                            },
                            enabled = filteredNodes.isNotEmpty(),
                            modifier = Modifier
                                .height(44.dp)
                                .testTag("export_sub_txt_button")
                        ) {
                            Icon(Icons.Filled.Download, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(str(R.string.panel_export_happ))
                        }
                        if (nodes.isNotEmpty()) {
                            TextButton(
                                onClick = onClearNodes,
                                modifier = Modifier.height(44.dp)
                            ) {
                                Text(str(R.string.action_clear), color = MaterialTheme.colorScheme.error)
                            }
                        }
                    }
                }
            }
        }

        // Protocol Filter Bar (All, VLESS, VMESS, TROJAN, HY2, TUIC, SS, Patched)
        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                listOf("ALL", "VLESS", "VMESS", "TROJAN", "HY2", "TUIC", "SS").forEach { proto ->
                    val label = if (proto == "ALL") str(R.string.panel_filter_all) else proto
                    FilterChip(
                        selected = panelState.protocolFilter == proto,
                        onClick = { onSetProtocolFilter(proto) },
                        label = { Text(label, style = MaterialTheme.typography.labelSmall) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = CyanMuted,
                            selectedLabelColor = CyanElectric
                        )
                    )
                }
                FilterChip(
                    selected = panelState.onlyPatched,
                    onClick = onToggleOnlyPatched,
                    label = {
                        Text(
                            str(R.string.panel_filter_clean_only),
                            style = MaterialTheme.typography.labelSmall
                        )
                    },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = EmeraldMuted,
                        selectedLabelColor = EmeraldSignal
                    )
                )
            }
        }

        if (filteredNodes.isEmpty()) {
            item {
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = MaterialTheme.colorScheme.surface,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier
                            .border(1.dp, SlateBorder.copy(alpha = 0.6f), RoundedCornerShape(20.dp))
                            .padding(26.dp)
                    ) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .size(52.dp)
                                .background(ObsidianSurfaceVariant, RoundedCornerShape(14.dp))
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Hub,
                                contentDescription = null,
                                tint = CyanElectric,
                                modifier = Modifier.size(28.dp)
                            )
                        }
                        Spacer(modifier = Modifier.height(12.dp))
                        Text(
                            text = str(R.string.panel_nodes_empty),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center
                        )
                    }
                }
            }
        } else {
            items(filteredNodes, key = { it.id }) { node ->
                ProxyNodeCard(
                    node = node,
                    onOpenManual = {
                        manualEditConfig = HappIntegrationHelper.parseToManualConfig(node.patchedUri)
                    },
                    onShowJson = { inspectedNodeForJson = node },
                    onCopy = {
                        HappIntegrationHelper.saveToClipboard(context, node.remark, node.patchedUri)
                        onShowMessage(copiedMsg)
                    },
                    onShare = {
                        try {
                            val sendIntent = Intent(Intent.ACTION_SEND).apply {
                                type = "text/plain"
                                putExtra(Intent.EXTRA_TEXT, node.patchedUri)
                            }
                            context.startActivity(Intent.createChooser(sendIntent, node.remark))
                        } catch (e: Exception) {
                            onShowMessage(e.message ?: "Share unavailable")
                        }
                    },
                    onDelete = { onDeleteNode(node.id) }
                )
            }
        }
    }

    if (showIpPickerDialog) {
        AlertDialog(
            onDismissRequest = { showIpPickerDialog = false },
            title = { Text(str(R.string.panel_choose_ip)) },
            text = {
                LazyColumn(
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    items(cleanIps.take(25), key = { it.ip }) { clean ->
                        Surface(
                            onClick = {
                                onSelectCleanIp(clean.ip)
                                showIpPickerDialog = false
                            },
                            shape = RoundedCornerShape(12.dp),
                            color = ObsidianSurfaceVariant,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)
                            ) {
                                Column {
                                    Text(clean.ip, style = MonoSmallStyle, fontWeight = FontWeight.Bold)
                                    Text("${clean.colo} • ${clean.provider}", style = MaterialTheme.typography.bodySmall)
                                }
                                LatencyBadge(ms = clean.tlsPingMs)
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showIpPickerDialog = false }) {
                    Text(str(R.string.action_cancel))
                }
            }
        )
    }

    inspectedNodeForJson?.let { node ->
        val manualFromNode = remember(node.patchedUri, panelState.enableHappFragment, panelState.fragmentSpec) {
            val base = HappIntegrationHelper.parseToManualConfig(node.patchedUri)
            if (panelState.enableHappFragment && base.fragmentSpec.isBlank()) {
                base.copy(fragmentSpec = panelState.fragmentSpec)
            } else {
                base
            }
        }
        val xrayJson = remember(manualFromNode) {
            HappIntegrationHelper.buildXrayJsonFromManualConfig(manualFromNode)
        }
        val v2rayLaunchedMsg = str(R.string.v2ray_copied_launched)
        val v2rayNotInstalledMsg = str(R.string.v2ray_not_installed)
        AlertDialog(
            onDismissRequest = { inspectedNodeForJson = null },
            title = { Text(str(R.string.happ_node_json_title)) },
            text = {
                Column(
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 380.dp)
                        .verticalScroll(rememberScrollState())
                ) {
                    Text(
                        text = node.patchedUri,
                        style = MonoSmallStyle,
                        color = EmeraldSignal
                    )
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = ObsidianSurfaceVariant,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = xrayJson,
                            style = MonoSmallStyle,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.padding(10.dp)
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        OutlinedButton(
                            onClick = {
                                val opened = HappIntegrationHelper.copyAndOpenV2ray(
                                    context = context,
                                    clipboardText = xrayJson
                                )
                                inspectedNodeForJson = null
                                onShowMessage(if (opened) v2rayLaunchedMsg else v2rayNotInstalledMsg)
                            },
                            modifier = Modifier.weight(1f)
                        ) {
                            Text(
                                text = str(R.string.gen_copy_open_v2ray),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                style = MaterialTheme.typography.labelSmall
                            )
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val opened = HappIntegrationHelper.copyAndOpenHapp(
                            context = context,
                            clipboardText = node.patchedUri,
                            deepLinkUri = ProxyConfigParser.buildHappAddDeepLink(node.patchedUri)
                        )
                        inspectedNodeForJson = null
                        onShowMessage(if (opened) happLaunchedMsg else happNotInstalledMsg)
                    }
                ) {
                    Text(str(R.string.happ_copy_and_open))
                }
            },
            dismissButton = {
                TextButton(
                    onClick = {
                        HappIntegrationHelper.saveToClipboard(context, "V2Ray / Happ Xray JSON", xrayJson)
                        inspectedNodeForJson = null
                        onShowMessage(copiedMsg)
                    }
                ) {
                    Text(str(R.string.happ_routing_copy_json))
                }
            }
        )
    }

    manualEditConfig?.let { initial ->
        HappManualConfigDialog(
            initialConfig = initial,
            cleanIps = cleanIps,
            selectedCleanIp = panelState.selectedCleanIp,
            onDismiss = { manualEditConfig = null },
            onSaveToPanel = { cfg ->
                onSaveManualConfig(cfg)
                manualEditConfig = null
            },
            onShowMessage = onShowMessage
        )
    }
}

@Composable
private fun HappRoutingJsonPanel(
    bypassIran: Boolean,
    blockAds: Boolean,
    fakeDns: Boolean,
    onToggleBypassIran: (Boolean) -> Unit,
    onToggleBlockAds: (Boolean) -> Unit,
    onToggleFakeDns: (Boolean) -> Unit,
    onCopyJson: (String) -> Unit,
    onApplyRoutingInHapp: (String) -> Unit
) {
    var useExternalIranGeo by remember { mutableStateOf(false) }
    val routingJson = remember(bypassIran, blockAds, fakeDns, useExternalIranGeo) {
        HappIntegrationHelper.buildHappRoutingJson(
            bypassIran = bypassIran,
            blockAds = blockAds,
            fakeDns = fakeDns,
            useExternalIranGeo = useExternalIranGeo
        )
    }

    Column(
        verticalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 4.dp)
    ) {
        Text(
            text = str(R.string.happ_routing_title),
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.Bold,
            color = CyanElectric
        )
        Text(
            text = str(R.string.happ_routing_safe_note),
            style = MaterialTheme.typography.bodySmall,
            color = EmeraldSignal
        )
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(str(R.string.happ_routing_bypass_ir), style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
            Switch(checked = bypassIran, onCheckedChange = onToggleBypassIran)
        }
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(str(R.string.happ_routing_external_geo), style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
            Switch(checked = useExternalIranGeo, onCheckedChange = { useExternalIranGeo = it })
        }
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(str(R.string.happ_routing_adblock), style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
            Switch(checked = blockAds, onCheckedChange = onToggleBlockAds)
        }
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(str(R.string.happ_routing_fakedns), style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
            Switch(checked = fakeDns, onCheckedChange = onToggleFakeDns)
        }

        Surface(
            shape = RoundedCornerShape(10.dp),
            color = ObsidianSurfaceVariant,
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 140.dp)
        ) {
            Text(
                text = routingJson,
                style = MonoSmallStyle,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier
                    .verticalScroll(rememberScrollState())
                    .padding(10.dp)
            )
        }

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            OutlinedButton(
                onClick = { onCopyJson(routingJson) },
                modifier = Modifier.weight(1f)
            ) {
                Text(str(R.string.happ_routing_copy_json), maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Button(
                onClick = { onApplyRoutingInHapp(routingJson) },
                colors = ButtonDefaults.buttonColors(
                    containerColor = CyanMuted,
                    contentColor = CyanElectric
                ),
                modifier = Modifier
                    .weight(1.3f)
                    .testTag("apply_happ_routing_button")
            ) {
                Text(str(R.string.happ_routing_apply), maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

@Composable
private fun HappSubscriptionMetaCard(meta: SubscriptionMetadata) {
    val dateFmt = remember { SimpleDateFormat("yyyy-MM-dd", Locale.getDefault()) }
    val usedFormatted = formatBytes(meta.usedBytes)
    val totalFormatted = if (meta.totalBytes > 0) formatBytes(meta.totalBytes) else str(R.string.panel_sub_unlimited)
    val progress = if (meta.totalBytes > 0) {
        (meta.usedBytes.toFloat() / meta.totalBytes.toFloat()).coerceIn(0f, 1f)
    } else 0f

    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .border(1.dp, CyanElectric.copy(alpha = 0.4f), RoundedCornerShape(16.dp))
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = meta.profileTitle.ifBlank { "Happ Profile" },
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = CyanElectric
                )
                if (meta.expireEpochSec > 0L) {
                    TagBadge(
                        text = str(R.string.panel_sub_expire, dateFmt.format(Date(meta.expireEpochSec * 1000L))),
                        containerColor = ObsidianSurfaceVariant,
                        contentColor = AmberLatency
                    )
                }
            }

            if (meta.usedBytes > 0L || meta.totalBytes > 0L) {
                Text(
                    text = str(R.string.panel_sub_traffic, usedFormatted, totalFormatted),
                    style = MonoSmallStyle,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (meta.totalBytes > 0L) {
                    LinearProgressIndicator(
                        progress = { progress },
                        color = CyanElectric,
                        trackColor = ObsidianSurfaceVariant,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(6.dp)
                            .clip(RoundedCornerShape(4.dp))
                    )
                }
            }

            if (meta.announce.isNotBlank()) {
                Text(
                    text = meta.announce,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

private fun formatBytes(bytes: Long): String {
    if (bytes <= 0L) return "0 MB"
    val gb = bytes / (1024.0 * 1024.0 * 1024.0)
    return if (gb >= 1.0) {
        String.format(Locale.US, "%.2f GB", gb)
    } else {
        val mb = bytes / (1024.0 * 1024.0)
        String.format(Locale.US, "%.1f MB", mb)
    }
}

@Composable
private fun ProxyNodeCard(
    node: ProxyNodeEntity,
    onOpenManual: () -> Unit,
    onShowJson: () -> Unit,
    onCopy: () -> Unit,
    onShare: () -> Unit,
    onDelete: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .border(1.dp, SlateBorder.copy(alpha = 0.8f), RoundedCornerShape(16.dp))
                .padding(14.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f)
                ) {
                    ProtocolBadge(protocol = node.protocol)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = node.remark,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Spacer(modifier = Modifier.width(8.dp))
                if (node.latencyMs != null) {
                    LatencyBadge(ms = node.latencyMs)
                }
            }

            Spacer(modifier = Modifier.height(6.dp))

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                TagBadge(
                    text = node.transport,
                    containerColor = ObsidianSurfaceVariant,
                    contentColor = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    text = if (node.injectedIp != null) {
                        "${node.originalHost} → ${node.injectedIp}:${node.port}"
                    } else {
                        "${node.originalHost}:${node.port}"
                    },
                    style = MonoSmallStyle,
                    color = if (node.injectedIp != null) EmeraldSignal else MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Spacer(modifier = Modifier.height(6.dp))

            Row(
                horizontalArrangement = Arrangement.End,
                modifier = Modifier.fillMaxWidth()
            ) {
                IconButton(onClick = onOpenManual, modifier = Modifier.minimumInteractiveComponentSize()) {
                    Icon(
                        imageVector = Icons.Filled.Tune,
                        contentDescription = str(R.string.happ_manual_btn),
                        tint = CyanElectric,
                        modifier = Modifier.size(20.dp)
                    )
                }
                IconButton(onClick = onShowJson, modifier = Modifier.minimumInteractiveComponentSize()) {
                    Icon(
                        imageVector = Icons.Filled.Code,
                        contentDescription = str(R.string.happ_node_json_title),
                        tint = EmeraldSignal,
                        modifier = Modifier.size(20.dp)
                    )
                }
                IconButton(onClick = onCopy, modifier = Modifier.minimumInteractiveComponentSize()) {
                    Icon(
                        imageVector = Icons.Filled.ContentCopy,
                        contentDescription = str(R.string.action_copy),
                        tint = CyanElectric,
                        modifier = Modifier.size(20.dp)
                    )
                }
                IconButton(onClick = onShare, modifier = Modifier.minimumInteractiveComponentSize()) {
                    Icon(
                        imageVector = Icons.Filled.Share,
                        contentDescription = str(R.string.action_share),
                        tint = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.size(20.dp)
                    )
                }
                IconButton(onClick = onDelete, modifier = Modifier.minimumInteractiveComponentSize()) {
                    Icon(
                        imageVector = Icons.Filled.Delete,
                        contentDescription = str(R.string.action_delete),
                        tint = MaterialTheme.colorScheme.error,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
        }
    }
}
