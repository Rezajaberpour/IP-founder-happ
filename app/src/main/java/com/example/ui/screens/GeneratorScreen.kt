package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.AutoFixHigh
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Hub
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.local.CleanIpEntity
import com.example.data.local.ProxyNodeEntity
import com.example.network.HappIntegrationHelper
import com.example.network.HappManualConfig
import com.example.network.HappProtocol
import com.example.network.ProxyConfigParser
import com.example.ui.components.ProtocolBadge
import com.example.ui.theme.AmberLatency
import com.example.ui.theme.AmberMuted
import com.example.ui.theme.CoralBlocked
import com.example.ui.theme.CyanElectric
import com.example.ui.theme.CyanMuted
import com.example.ui.theme.EmeraldMuted
import com.example.ui.theme.EmeraldSignal
import com.example.ui.theme.MonoSmallStyle
import com.example.ui.theme.ObsidianSurfaceVariant
import com.example.ui.theme.SlateBorder
import com.example.ui.theme.str
import java.util.UUID

enum class GeneratorFormat {
    F0RC3RUN_JSON,
    HAPP_XRAY_JSON,
    HAPP_ROUTING_JSON,
    URI_LINK
}

@Composable
fun GeneratorScreen(
    cleanIps: List<CleanIpEntity>,
    proxyNodes: List<ProxyNodeEntity>,
    selectedCleanIp: String?,
    onSaveToPanel: (HappManualConfig) -> Unit,
    onShowMessage: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val bestCleanIp = remember(cleanIps, selectedCleanIp) {
        cleanIps.find { it.ip == selectedCleanIp }?.ip
            ?: cleanIps.firstOrNull()?.ip
            ?: "104.16.132.229"
    }

    var format by rememberSaveable { mutableStateOf(GeneratorFormat.HAPP_XRAY_JSON) }
    var config by remember {
        mutableStateOf(
            HappManualConfig(
                protocol = HappProtocol.VLESS,
                name = "IPFounder-Happ-WS",
                serverAddress = bestCleanIp,
                port = "443",
                uuidOrPassword = "",
                encryption = "none",
                network = "ws",
                host = "",
                path = "/vr1024?ed=2560",
                wsHeadersJson = """{"Host":""}""",
                tlsMode = "tls",
                sni = "",
                fingerprint = "firefox",
                alpn = "",
                fragmentSpec = ""
            )
        )
    }
    var isPlaceholderUuid by remember { mutableStateOf(true) }
    var enableMux by rememberSaveable { mutableStateOf(false) }
    var muxConcurrency by rememberSaveable { mutableIntStateOf(8) }
    var bypassIran by rememberSaveable { mutableStateOf(true) }
    var useExternalIranGeo by rememberSaveable { mutableStateOf(false) }
    var blockAds by rememberSaveable { mutableStateOf(true) }
    var fakeDns by rememberSaveable { mutableStateOf(false) }
    var showNodePicker by remember { mutableStateOf(false) }

    if (showNodePicker) {
        BackHandler { showNodePicker = false }
    }

    val isFinalMaskValid = remember(config.finalMaskJson) {
        HappIntegrationHelper.isValidFinalMaskJson(config.finalMaskJson)
    }

    val isWsHeadersValid = remember(config.wsHeadersJson) {
        HappIntegrationHelper.isValidFinalMaskJson(config.wsHeadersJson)
    }

    val validation = remember(config, isPlaceholderUuid) {
        HappIntegrationHelper.validateTunnelReadiness(config, isPlaceholderUuid)
    }

    val generatedOutput = remember(
        format,
        config,
        enableMux,
        muxConcurrency,
        bypassIran,
        useExternalIranGeo,
        blockAds,
        fakeDns
    ) {
        when (format) {
            GeneratorFormat.F0RC3RUN_JSON -> HappIntegrationHelper.buildF0rc3RunJson(
                config = config,
                enableMux = enableMux,
                muxConcurrency = muxConcurrency,
                bypassIran = bypassIran,
                useExternalIranGeo = useExternalIranGeo
            )
            GeneratorFormat.HAPP_XRAY_JSON -> HappIntegrationHelper.buildXrayJsonFromManualConfig(
                config = config,
                enableMux = enableMux,
                muxConcurrency = muxConcurrency,
                bypassIran = bypassIran,
                useExternalIranGeo = useExternalIranGeo
            )
            GeneratorFormat.HAPP_ROUTING_JSON -> HappIntegrationHelper.buildHappRoutingJson(
                profileName = config.name.ifBlank { "IPFounder Clean Route" },
                bypassIran = bypassIran,
                blockAds = blockAds,
                fakeDns = fakeDns,
                useExternalIranGeo = useExternalIranGeo
            )
            GeneratorFormat.URI_LINK -> HappIntegrationHelper.buildUriFromManualConfig(config)
        }
    }

    val copiedMsg = str(R.string.action_copied)
    val happLaunchedMsg = str(R.string.happ_copied_launched)
    val happNotInstalledMsg = str(R.string.panel_happ_not_installed)
    val v2rayLaunchedMsg = str(R.string.v2ray_copied_launched)
    val v2rayNotInstalledMsg = str(R.string.v2ray_not_installed)
    val exportedTemplate = str(R.string.gen_exported_toast)

    val exportJsonLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        if (uri != null) {
            try {
                context.contentResolver.openOutputStream(uri)?.use { out ->
                    out.write(generatedOutput.toByteArray(Charsets.UTF_8))
                }
                val fileLabel = when (format) {
                    GeneratorFormat.HAPP_ROUTING_JSON -> "happ_routing.json"
                    GeneratorFormat.F0RC3RUN_JSON -> "f0rc3run_config.json"
                    else -> "happ_xray_config.json"
                }
                onShowMessage(String.format(exportedTemplate, fileLabel))
            } catch (e: Exception) {
                onShowMessage(e.message ?: "Export failed")
            }
        }
    }

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .testTag("generator_list"),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Header & Format Selector Card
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
                        text = str(R.string.gen_title),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = str(R.string.gen_subtitle),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    Text(
                        text = str(R.string.gen_format_label),
                        style = MaterialTheme.typography.labelMedium,
                        color = CyanElectric
                    )
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.horizontalScroll(rememberScrollState())
                    ) {
                        listOf(
                            GeneratorFormat.F0RC3RUN_JSON to str(R.string.gen_format_f0rc3run),
                            GeneratorFormat.HAPP_XRAY_JSON to str(R.string.gen_format_happ_xray),
                            GeneratorFormat.HAPP_ROUTING_JSON to str(R.string.gen_format_happ_routing),
                            GeneratorFormat.URI_LINK to str(R.string.gen_format_uri)
                        ).forEach { (fmt, label) ->
                            FilterChip(
                                selected = format == fmt,
                                onClick = { format = fmt },
                                label = { Text(label, style = MaterialTheme.typography.labelSmall) },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = CyanMuted,
                                    selectedLabelColor = CyanElectric
                                ),
                                modifier = Modifier.testTag("gen_format_${fmt.name.lowercase()}")
                            )
                        }
                    }

                    // Quick Templates & Load from Panel
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.horizontalScroll(rememberScrollState())
                    ) {
                        if (proxyNodes.isNotEmpty()) {
                            OutlinedButton(
                                onClick = { showNodePicker = true },
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier.testTag("gen_load_panel_button")
                            ) {
                                Icon(Icons.Filled.Hub, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(str(R.string.gen_load_from_panel), style = MaterialTheme.typography.labelSmall)
                            }
                        }
                        FilterChip(
                            selected = config.protocol == HappProtocol.VLESS &&
                                config.network == "ws" &&
                                config.tlsMode == "tls" &&
                                config.fingerprint == "firefox" &&
                                config.path.contains("ed=2560"),
                            onClick = {
                                config = config.copy(
                                    protocol = HappProtocol.VLESS,
                                    port = "443",
                                    encryption = "none",
                                    network = "ws",
                                    headerType = "none",
                                    host = "",
                                    path = "/vr1024?ed=2560",
                                    wsHeadersJson = """{"Host":""}""",
                                    tlsMode = "tls",
                                    fingerprint = "firefox",
                                    alpn = "",
                                    flow = "",
                                    fragmentSpec = ""
                                )
                            },
                            label = { Text(str(R.string.gen_preset_happ_ws_firefox), style = MaterialTheme.typography.labelSmall) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = EmeraldMuted,
                                selectedLabelColor = EmeraldSignal
                            ),
                            modifier = Modifier.testTag("gen_preset_happ_ws_firefox")
                        )
                        FilterChip(
                            selected = config.protocol == HappProtocol.VLESS &&
                                config.network == "ws" &&
                                config.tlsMode == "tls" &&
                                config.fragmentSpec.isNotBlank(),
                            onClick = {
                                config = config.copy(
                                    protocol = HappProtocol.VLESS,
                                    port = "443",
                                    encryption = "none",
                                    network = "ws",
                                    headerType = "none",
                                    path = "/vr1024?ed=2560",
                                    wsHeadersJson = """{"Host":""}""",
                                    tlsMode = "tls",
                                    fingerprint = "firefox",
                                    alpn = "",
                                    flow = "",
                                    fragmentSpec = "10-20,10-20,tlshello"
                                )
                            },
                            label = { Text(str(R.string.gen_preset_predator_dpi), style = MaterialTheme.typography.labelSmall) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = CyanMuted,
                                selectedLabelColor = CyanElectric
                            ),
                            modifier = Modifier.testTag("gen_preset_predator_dpi")
                        )
                        FilterChip(
                            selected = config.protocol == HappProtocol.VLESS &&
                                config.network == "xhttp",
                            onClick = {
                                config = config.copy(
                                    protocol = HappProtocol.VLESS,
                                    port = "443",
                                    encryption = "none",
                                    network = "xhttp",
                                    path = "/",
                                    tlsMode = "tls",
                                    fingerprint = "chrome",
                                    alpn = "h2,http/1.1",
                                    flow = "",
                                    fragmentSpec = ""
                                )
                            },
                            label = { Text(str(R.string.gen_preset_xhttp), style = MaterialTheme.typography.labelSmall) },
                            modifier = Modifier.testTag("gen_preset_xhttp")
                        )
                        FilterChip(
                            selected = config.protocol == HappProtocol.VLESS &&
                                config.network == "ws" &&
                                config.tlsMode == "none",
                            onClick = {
                                config = config.copy(
                                    protocol = HappProtocol.VLESS,
                                    port = "8080",
                                    encryption = "none",
                                    network = "ws",
                                    path = "/vr1024?ed=2560",
                                    wsHeadersJson = """{"Host":""}""",
                                    tlsMode = "none",
                                    alpn = "",
                                    flow = "",
                                    fragmentSpec = ""
                                )
                            },
                            label = { Text(str(R.string.gen_preset_ws_nontls), style = MaterialTheme.typography.labelSmall) },
                            modifier = Modifier.testTag("gen_preset_ws_nontls")
                        )
                        FilterChip(
                            selected = false,
                            onClick = {
                                config = config.copy(
                                    protocol = HappProtocol.VLESS,
                                    port = "443",
                                    network = "tcp",
                                    tlsMode = "reality",
                                    flow = "xtls-rprx-vision",
                                    fingerprint = "chrome",
                                    fragmentSpec = ""
                                )
                            },
                            label = { Text(str(R.string.gen_preset_reality), style = MaterialTheme.typography.labelSmall) }
                        )
                        FilterChip(
                            selected = false,
                            onClick = {
                                config = config.copy(
                                    protocol = HappProtocol.VLESS,
                                    port = "443",
                                    network = "grpc",
                                    tlsMode = "tls",
                                    flow = ""
                                )
                            },
                            label = { Text(str(R.string.gen_preset_grpc), style = MaterialTheme.typography.labelSmall) }
                        )
                    }
                }
            }
        }

        // Tunnel Readiness Diagnostics Banner (explains why a tunnel may fail to open)
        if (format != GeneratorFormat.HAPP_ROUTING_JSON) {
            item {
                val ready = validation.isReady
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = if (ready) EmeraldMuted.copy(alpha = 0.5f) else AmberMuted.copy(alpha = 0.6f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        verticalAlignment = Alignment.Top,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier
                            .border(
                                1.dp,
                                if (ready) EmeraldSignal.copy(alpha = 0.5f) else AmberLatency.copy(alpha = 0.6f),
                                RoundedCornerShape(16.dp)
                            )
                            .padding(12.dp)
                    ) {
                        Icon(
                            imageVector = if (ready) Icons.Filled.CheckCircle else Icons.Filled.Warning,
                            contentDescription = null,
                            tint = if (ready) EmeraldSignal else AmberLatency,
                            modifier = Modifier.size(20.dp)
                        )
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            if (ready) {
                                Text(
                                    text = str(R.string.gen_tunnel_ready),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = EmeraldSignal,
                                    fontWeight = FontWeight.SemiBold
                                )
                            } else {
                                validation.warningKeys.forEach { key ->
                                    val msg = when (key) {
                                        "UUID" -> str(R.string.gen_tunnel_warn_random_uuid)
                                        "SNI" -> str(R.string.gen_tunnel_warn_sni)
                                        "PBK" -> str(R.string.gen_tunnel_warn_pbk)
                                        "PORT_NEEDS_NONTLS" -> str(R.string.gen_tunnel_warn_port_tls, config.port)
                                        "PORT_NEEDS_TLS" -> str(R.string.gen_tunnel_warn_port_nontls, config.port)
                                        else -> str(R.string.happ_manual_finalmask_invalid)
                                    }
                                    Text(
                                        text = "• $msg",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = AmberLatency
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        // Parameter Inputs Card
        item {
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
                    OutlinedTextField(
                        value = config.name,
                        onValueChange = { config = config.copy(name = it) },
                        label = { Text(str(R.string.happ_manual_name)) },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("gen_name_input")
                    )

                    if (format != GeneratorFormat.HAPP_ROUTING_JSON) {
                        Text(
                            text = str(R.string.happ_manual_protocol),
                            style = MaterialTheme.typography.labelMedium,
                            color = CyanElectric
                        )
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier.horizontalScroll(rememberScrollState())
                        ) {
                            listOf(
                                HappProtocol.VLESS,
                                HappProtocol.TROJAN,
                                HappProtocol.VMESS,
                                HappProtocol.SHADOWSOCKS,
                                HappProtocol.HYSTERIA
                            ).forEach { proto ->
                                FilterChip(
                                    selected = config.protocol == proto,
                                    onClick = { config = config.copy(protocol = proto) },
                                    label = { Text(proto.label, style = MaterialTheme.typography.labelSmall) }
                                )
                            }
                        }

                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedTextField(
                                value = config.serverAddress,
                                onValueChange = { config = config.copy(serverAddress = it) },
                                label = { Text(str(R.string.happ_manual_server)) },
                                singleLine = true,
                                modifier = Modifier
                                    .weight(1.6f)
                                    .testTag("gen_server_input")
                            )
                            OutlinedTextField(
                                value = config.port,
                                onValueChange = { config = config.copy(port = it.filter(Char::isDigit)) },
                                label = { Text(str(R.string.happ_manual_port)) },
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                singleLine = true,
                                modifier = Modifier
                                    .weight(0.9f)
                                    .testTag("gen_port_input")
                            )
                        }

                        Row(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier.horizontalScroll(rememberScrollState())
                        ) {
                            com.example.network.NetworkProbeEngine.ALL_CDN_PORTS.forEach { p ->
                                val isTlsPort = p in com.example.network.NetworkProbeEngine.CDN_TLS_PORTS
                                FilterChip(
                                    selected = config.port == p.toString(),
                                    onClick = {
                                        val autoTls = if (isTlsPort) {
                                            if (config.tlsMode == "none") "tls" else config.tlsMode
                                        } else {
                                            "none"
                                        }
                                        config = config.copy(port = p.toString(), tlsMode = autoTls)
                                    },
                                    label = {
                                        Text(
                                            text = if (isTlsPort) "$p TLS" else "$p",
                                            style = MaterialTheme.typography.labelSmall
                                        )
                                    }
                                )
                            }
                        }

                        OutlinedButton(
                            onClick = { config = config.copy(serverAddress = bestCleanIp) },
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("gen_inject_clean_ip_button")
                        ) {
                            Icon(Icons.Filled.AutoFixHigh, contentDescription = null, modifier = Modifier.size(16.dp), tint = EmeraldSignal)
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("${str(R.string.happ_manual_use_clean_ip)}: $bestCleanIp", color = EmeraldSignal)
                        }

                        OutlinedTextField(
                            value = config.uuidOrPassword,
                            onValueChange = {
                                isPlaceholderUuid = false
                                config = config.copy(uuidOrPassword = it)
                            },
                            label = { Text(str(R.string.happ_manual_uuid)) },
                            placeholder = { Text("xxxxxxxx-xxxx-xxxx-xxxx-xxxxxxxxxxxx") },
                            singleLine = true,
                            trailingIcon = {
                                TextButton(onClick = {
                                    isPlaceholderUuid = true
                                    config = config.copy(uuidOrPassword = UUID.randomUUID().toString())
                                }) {
                                    Text("UUID", style = MaterialTheme.typography.labelSmall)
                                }
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("gen_uuid_input")
                        )

                        // Network & TLS Mode Chips
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier.horizontalScroll(rememberScrollState())
                        ) {
                            listOf("tcp", "ws", "grpc", "xhttp", "httpupgrade").forEach { net ->
                                FilterChip(
                                    selected = config.network == net,
                                    onClick = { config = config.copy(network = net) },
                                    label = { Text(net.uppercase(), style = MaterialTheme.typography.labelSmall) }
                                )
                            }
                        }

                        Row(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier.horizontalScroll(rememberScrollState())
                        ) {
                            listOf("none", "tls", "reality").forEach { sec ->
                                FilterChip(
                                    selected = config.tlsMode == sec,
                                    onClick = { config = config.copy(tlsMode = sec) },
                                    label = { Text("TLS: ${sec.uppercase()}", style = MaterialTheme.typography.labelSmall) },
                                    colors = FilterChipDefaults.filterChipColors(
                                        selectedContainerColor = EmeraldMuted,
                                        selectedLabelColor = EmeraldSignal
                                    )
                                )
                            }
                        }

                        if (config.tlsMode == "tls" || config.tlsMode == "reality") {
                            Text(
                                text = str(R.string.happ_manual_fp),
                                style = MaterialTheme.typography.labelMedium,
                                color = CyanElectric
                            )
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                modifier = Modifier.horizontalScroll(rememberScrollState())
                            ) {
                                listOf("firefox", "chrome", "safari", "ios", "random").forEach { fp ->
                                    FilterChip(
                                        selected = config.fingerprint == fp,
                                        onClick = { config = config.copy(fingerprint = fp) },
                                        label = { Text(fp, style = MaterialTheme.typography.labelSmall) },
                                        modifier = Modifier.testTag("gen_fp_$fp")
                                    )
                                }
                            }
                        }

                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedTextField(
                                value = config.sni,
                                onValueChange = { config = config.copy(sni = it) },
                                label = { Text(str(R.string.happ_manual_sni)) },
                                singleLine = true,
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("gen_sni_input")
                            )
                            OutlinedTextField(
                                value = config.host,
                                onValueChange = { config = config.copy(host = it) },
                                label = { Text(str(R.string.happ_manual_host)) },
                                singleLine = true,
                                modifier = Modifier.weight(1f)
                            )
                        }

                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedTextField(
                                value = config.path,
                                onValueChange = { config = config.copy(path = it) },
                                label = { Text(str(R.string.happ_manual_path)) },
                                singleLine = true,
                                modifier = Modifier.weight(1f)
                            )
                            OutlinedTextField(
                                value = config.fragmentSpec,
                                onValueChange = { config = config.copy(fragmentSpec = it) },
                                label = { Text(str(R.string.gen_fragment_label)) },
                                singleLine = true,
                                modifier = Modifier.weight(1.2f)
                            )
                        }

                        if (config.network == "ws") {
                            OutlinedTextField(
                                value = config.wsHeadersJson,
                                onValueChange = { config = config.copy(wsHeadersJson = it) },
                                label = { Text(str(R.string.happ_manual_ws_headers)) },
                                placeholder = { Text("""{"Host":""}""", style = MonoSmallStyle) },
                                isError = !isWsHeadersValid,
                                supportingText = if (!isWsHeadersValid) {
                                    { Text(str(R.string.happ_manual_finalmask_invalid), color = CoralBlocked) }
                                } else null,
                                textStyle = MonoSmallStyle,
                                minLines = 2,
                                maxLines = 3,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("gen_ws_headers_input")
                            )
                        }

                        if (config.tlsMode == "reality") {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedTextField(
                                    value = config.publicKey,
                                    onValueChange = { config = config.copy(publicKey = it) },
                                    label = { Text(str(R.string.happ_manual_pbk)) },
                                    singleLine = true,
                                    modifier = Modifier.weight(1.4f)
                                )
                                OutlinedTextField(
                                    value = config.shortId,
                                    onValueChange = { config = config.copy(shortId = it) },
                                    label = { Text(str(R.string.happ_manual_sid)) },
                                    singleLine = true,
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }

                        OutlinedTextField(
                            value = config.finalMaskJson,
                            onValueChange = { config = config.copy(finalMaskJson = it) },
                            label = { Text("${str(R.string.happ_manual_finalmask)} ({ FinalMaskObject })") },
                            isError = !isFinalMaskValid,
                            supportingText = if (!isFinalMaskValid) {
                                { Text(str(R.string.happ_manual_finalmask_invalid), color = CoralBlocked) }
                            } else null,
                            textStyle = MonoSmallStyle,
                            minLines = 2,
                            maxLines = 3,
                            modifier = Modifier.fillMaxWidth()
                        )

                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(str(R.string.gen_mux_toggle), style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
                            Switch(checked = enableMux, onCheckedChange = { enableMux = it })
                        }
                    }

                    // Safe Routing Settings (shared with Happ Xray JSON, F0rc3Run JSON, & Happ Routing JSON)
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
                        Switch(checked = bypassIran, onCheckedChange = { bypassIran = it })
                    }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(str(R.string.happ_routing_external_geo), style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
                        Switch(checked = useExternalIranGeo, onCheckedChange = { useExternalIranGeo = it })
                    }
                    if (format == GeneratorFormat.HAPP_ROUTING_JSON) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(str(R.string.happ_routing_adblock), style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
                            Switch(checked = blockAds, onCheckedChange = { blockAds = it })
                        }
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(str(R.string.happ_routing_fakedns), style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
                            Switch(checked = fakeDns, onCheckedChange = { fakeDns = it })
                        }
                    }
                }
            }
        }

        // Live Generated JSON Output & Action Card
        item {
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = MaterialTheme.colorScheme.surface,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier
                        .border(1.dp, CyanElectric.copy(alpha = 0.45f), RoundedCornerShape(18.dp))
                        .padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = ObsidianSurfaceVariant,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 140.dp, max = 280.dp)
                    ) {
                        Text(
                            text = generatedOutput,
                            style = MonoSmallStyle,
                            color = EmeraldSignal,
                            modifier = Modifier
                                .verticalScroll(rememberScrollState())
                                .padding(12.dp)
                                .testTag("gen_output_preview")
                        )
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        OutlinedButton(
                            onClick = {
                                HappIntegrationHelper.saveToClipboard(context, "IPFounder Config", generatedOutput)
                                onShowMessage(copiedMsg)
                            },
                            modifier = Modifier
                                .weight(1f)
                                .height(46.dp)
                                .testTag("gen_copy_output_button")
                        ) {
                            Icon(Icons.Filled.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(str(R.string.gen_copy_json), maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        OutlinedButton(
                            onClick = {
                                val fileName = when (format) {
                                    GeneratorFormat.HAPP_ROUTING_JSON -> "happ_routing.json"
                                    GeneratorFormat.F0RC3RUN_JSON -> "f0rc3run_config.json"
                                    GeneratorFormat.HAPP_XRAY_JSON -> "happ_xray_config.json"
                                    GeneratorFormat.URI_LINK -> "happ_vless.txt"
                                }
                                try {
                                    exportJsonLauncher.launch(fileName)
                                } catch (e: Exception) {
                                    onShowMessage(e.message ?: "Export unavailable")
                                }
                            },
                            modifier = Modifier
                                .weight(1f)
                                .height(46.dp)
                                .testTag("gen_export_file_button")
                        ) {
                            Icon(Icons.Filled.Download, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(str(R.string.gen_export_json), maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        if (format != GeneratorFormat.HAPP_ROUTING_JSON) {
                            OutlinedButton(
                                onClick = { onSaveToPanel(config) },
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .testTag("gen_save_panel_button")
                            ) {
                                Icon(Icons.Filled.Save, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(str(R.string.happ_manual_save_panel), maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }

                        Button(
                            onClick = {
                                val (clipPayload, deepLink) = when (format) {
                                    GeneratorFormat.HAPP_ROUTING_JSON -> {
                                        val link = HappIntegrationHelper.buildHappRoutingOnAddLink(generatedOutput)
                                        link to link
                                    }
                                    GeneratorFormat.URI_LINK -> {
                                        generatedOutput to ProxyConfigParser.buildHappAddDeepLink(generatedOutput)
                                    }
                                    GeneratorFormat.F0RC3RUN_JSON, GeneratorFormat.HAPP_XRAY_JSON -> {
                                        generatedOutput to null
                                    }
                                }
                                val opened = HappIntegrationHelper.copyAndOpenHapp(
                                    context = context,
                                    clipboardText = clipPayload,
                                    deepLinkUri = deepLink
                                )
                                onShowMessage(if (opened) happLaunchedMsg else happNotInstalledMsg)
                            },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = EmeraldMuted,
                                contentColor = EmeraldSignal
                            ),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .weight(1.2f)
                                .height(48.dp)
                                .testTag("gen_apply_happ_button")
                        ) {
                            Icon(Icons.AutoMirrored.Filled.OpenInNew, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(str(R.string.happ_copy_and_open), maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }

                    Button(
                        onClick = {
                            val v2rayPayload = if (format == GeneratorFormat.HAPP_ROUTING_JSON) {
                                HappIntegrationHelper.buildUriFromManualConfig(config)
                            } else {
                                generatedOutput
                            }
                            val opened = HappIntegrationHelper.copyAndOpenV2ray(
                                context = context,
                                clipboardText = v2rayPayload,
                                deepLinkUri = null
                            )
                            onShowMessage(if (opened) v2rayLaunchedMsg else v2rayNotInstalledMsg)
                        },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = CyanMuted,
                            contentColor = CyanElectric
                        ),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("gen_apply_v2ray_button")
                    ) {
                        Icon(Icons.AutoMirrored.Filled.OpenInNew, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(str(R.string.gen_copy_open_v2ray), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
    }

    if (showNodePicker) {
        AlertDialog(
            onDismissRequest = { showNodePicker = false },
            title = { Text(str(R.string.gen_load_from_panel)) },
            text = {
                LazyColumn(
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    items(proxyNodes, key = { it.id }) { node ->
                        Surface(
                            onClick = {
                                config = HappIntegrationHelper.parseToManualConfig(node.patchedUri)
                                isPlaceholderUuid = false
                                showNodePicker = false
                            },
                            shape = RoundedCornerShape(12.dp),
                            color = ObsidianSurfaceVariant,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.padding(12.dp)
                            ) {
                                ProtocolBadge(protocol = node.protocol)
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(node.remark, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text("${node.injectedIp ?: node.originalHost}:${node.port}", style = MonoSmallStyle)
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showNodePicker = false }) {
                    Text(str(R.string.action_cancel))
                }
            }
        )
    }
}
