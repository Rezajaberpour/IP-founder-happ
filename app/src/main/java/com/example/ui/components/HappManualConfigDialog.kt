package com.example.ui.components

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.AutoFixHigh
import androidx.compose.material.icons.filled.Casino
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Save
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.R
import com.example.data.local.CleanIpEntity
import com.example.network.HappIntegrationHelper
import com.example.network.HappManualConfig
import com.example.network.HappProtocol
import com.example.network.ProxyConfigParser
import com.example.ui.theme.AbyssBackground
import com.example.ui.theme.CoralBlocked
import com.example.ui.theme.CyanElectric
import com.example.ui.theme.CyanMuted
import com.example.ui.theme.EmeraldMuted
import com.example.ui.theme.EmeraldSignal
import com.example.ui.theme.MonoSmallStyle
import com.example.ui.theme.ObsidianSurface
import com.example.ui.theme.ObsidianSurfaceVariant
import com.example.ui.theme.SlateBorder
import com.example.ui.theme.str
import java.util.UUID

@Composable
fun HappManualConfigDialog(
    initialConfig: HappManualConfig,
    cleanIps: List<CleanIpEntity>,
    selectedCleanIp: String?,
    onDismiss: () -> Unit,
    onSaveToPanel: (HappManualConfig) -> Unit,
    onShowMessage: (String) -> Unit
) {
    val context = LocalContext.current
    val isPersian = LocalLayoutDirection.current == LayoutDirection.Rtl

    var cfg by remember(initialConfig) { mutableStateOf(initialConfig) }
    var previewTab by remember { mutableIntStateOf(0) } // 0 = URI, 1 = Happ Xray JSON

    BackHandler { onDismiss() }

    val activeCleanIp = remember(cleanIps, selectedCleanIp) {
        cleanIps.find { it.ip == selectedCleanIp }?.ip ?: cleanIps.firstOrNull()?.ip
    }

    val isFinalMaskValid = remember(cfg.finalMaskJson) {
        HappIntegrationHelper.isValidFinalMaskJson(cfg.finalMaskJson)
    }
    val isWsHeadersValid = remember(cfg.wsHeadersJson) {
        HappIntegrationHelper.isValidFinalMaskJson(cfg.wsHeadersJson)
    }

    val generatedUri = remember(cfg) { HappIntegrationHelper.buildUriFromManualConfig(cfg) }
    val generatedJson = remember(cfg) { HappIntegrationHelper.buildXrayJsonFromManualConfig(cfg) }

    val copiedMsg = str(R.string.action_copied)
    val happLaunchedMsg = str(R.string.happ_copied_launched)
    val happNotInstalledMsg = str(R.string.panel_happ_not_installed)
    val noneLabel = str(R.string.happ_manual_none)

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            color = AbyssBackground,
            shape = RoundedCornerShape(22.dp),
            modifier = Modifier
                .fillMaxWidth(0.95f)
                .fillMaxHeight(0.92f)
                .widthIn(max = 760.dp)
                .border(1.dp, SlateBorder, RoundedCornerShape(22.dp))
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                // Header matching Happ's "فایل پیکربندی" top bar
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(ObsidianSurface)
                        .padding(horizontal = 12.dp, vertical = 10.dp)
                ) {
                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("manual_happ_close")
                    ) {
                        Icon(Icons.Filled.Close, contentDescription = str(R.string.action_cancel))
                    }
                    Text(
                        text = str(R.string.happ_manual_title),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f).padding(horizontal = 8.dp)
                    )
                    IconButton(
                        onClick = { onSaveToPanel(cfg) },
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("manual_happ_save_top")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Save,
                            contentDescription = str(R.string.happ_manual_save_panel),
                            tint = EmeraldSignal
                        )
                    }
                }

                HorizontalDivider(color = SlateBorder)

                Column(
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier
                        .weight(1f)
                        .verticalScroll(rememberScrollState())
                        .padding(16.dp)
                ) {
                    // Protocol Dropdown / Chips matching Happ Screenshot 1
                    Text(
                        text = str(R.string.happ_manual_protocol),
                        style = MaterialTheme.typography.labelLarge,
                        color = CyanElectric,
                        fontWeight = FontWeight.Bold
                    )
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState())
                    ) {
                        HappProtocol.entries.forEach { proto ->
                            FilterChip(
                                selected = cfg.protocol == proto,
                                onClick = {
                                    val defaultPort = when (proto) {
                                        HappProtocol.SOCKS -> "1080"
                                        HappProtocol.WIREGUARD -> "51820"
                                        else -> "443"
                                    }
                                    val defaultEnc = when (proto) {
                                        HappProtocol.VLESS -> "none"
                                        HappProtocol.VMESS -> "auto"
                                        HappProtocol.SHADOWSOCKS -> "aes-256-gcm"
                                        else -> cfg.encryption
                                    }
                                    cfg = cfg.copy(
                                        protocol = proto,
                                        port = if (cfg.port.isBlank()) defaultPort else cfg.port,
                                        encryption = defaultEnc
                                    )
                                },
                                label = { Text(proto.label, style = MaterialTheme.typography.labelSmall) },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = CyanMuted,
                                    selectedLabelColor = CyanElectric
                                ),
                                modifier = Modifier.testTag("manual_proto_${proto.name.lowercase()}")
                            )
                        }
                    }

                    Row(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState())
                    ) {
                        FilterChip(
                            selected = cfg.protocol == HappProtocol.VLESS &&
                                cfg.network == "ws" &&
                                cfg.tlsMode == "tls" &&
                                cfg.fingerprint == "firefox" &&
                                cfg.path.contains("ed=2560") &&
                                cfg.fragmentSpec.isBlank(),
                            onClick = {
                                cfg = cfg.copy(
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
                            modifier = Modifier.testTag("manual_preset_happ_ws_firefox")
                        )
                        FilterChip(
                            selected = cfg.protocol == HappProtocol.VLESS &&
                                cfg.network == "ws" &&
                                cfg.tlsMode == "tls" &&
                                cfg.fragmentSpec.isNotBlank(),
                            onClick = {
                                cfg = cfg.copy(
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
                            label = { Text(str(R.string.gen_preset_predator_dpi), style = MaterialTheme.typography.labelSmall) }
                        )
                        FilterChip(
                            selected = cfg.protocol == HappProtocol.VLESS && cfg.network == "xhttp",
                            onClick = {
                                cfg = cfg.copy(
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
                            label = { Text(str(R.string.gen_preset_xhttp), style = MaterialTheme.typography.labelSmall) }
                        )
                    }

                    // Section 1: تنظیمات پروتکل (Protocol Settings)
                    SectionHeader(str(R.string.happ_manual_section_proto))

                    OutlinedTextField(
                        value = cfg.name,
                        onValueChange = { cfg = cfg.copy(name = it) },
                        label = { Text(str(R.string.happ_manual_name)) },
                        singleLine = true,
                        trailingIcon = {
                            CopyFieldIcon {
                                HappIntegrationHelper.saveToClipboard(context, "Name", cfg.name)
                                onShowMessage(copiedMsg)
                            }
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("manual_name_input")
                    )

                    OutlinedTextField(
                        value = cfg.serverAddress,
                        onValueChange = { cfg = cfg.copy(serverAddress = it) },
                        label = { Text(str(R.string.happ_manual_server)) },
                        singleLine = true,
                        trailingIcon = {
                            CopyFieldIcon {
                                HappIntegrationHelper.saveToClipboard(context, "Server", cfg.serverAddress)
                                onShowMessage(copiedMsg)
                            }
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("manual_server_input")
                    )

                    if (!activeCleanIp.isNullOrBlank()) {
                        OutlinedButton(
                            onClick = { cfg = cfg.copy(serverAddress = activeCleanIp) },
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("manual_inject_clean_ip_button")
                        ) {
                            Icon(Icons.Filled.AutoFixHigh, contentDescription = null, modifier = Modifier.size(16.dp), tint = EmeraldSignal)
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("${str(R.string.happ_manual_use_clean_ip)}: $activeCleanIp", color = EmeraldSignal)
                        }
                    }

                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        OutlinedTextField(
                            value = cfg.port,
                            onValueChange = { cfg = cfg.copy(port = it.filter(Char::isDigit)) },
                            label = { Text(str(R.string.happ_manual_port)) },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            singleLine = true,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("manual_port_input")
                        )
                        if (cfg.protocol == HappProtocol.VLESS || cfg.protocol == HappProtocol.VMESS || cfg.protocol == HappProtocol.SHADOWSOCKS) {
                            OutlinedTextField(
                                value = cfg.encryption,
                                onValueChange = { cfg = cfg.copy(encryption = it) },
                                label = { Text(str(R.string.happ_manual_encryption)) },
                                singleLine = true,
                                modifier = Modifier.weight(1.4f)
                            )
                        }
                    }

                    OutlinedTextField(
                        value = cfg.uuidOrPassword,
                        onValueChange = { cfg = cfg.copy(uuidOrPassword = it) },
                        label = { Text(str(R.string.happ_manual_uuid)) },
                        singleLine = true,
                        trailingIcon = {
                            Row {
                                IconButton(onClick = {
                                    cfg = cfg.copy(uuidOrPassword = UUID.randomUUID().toString())
                                }) {
                                    Icon(Icons.Filled.Casino, contentDescription = str(R.string.happ_manual_gen_uuid), tint = CyanElectric)
                                }
                                CopyFieldIcon {
                                    HappIntegrationHelper.saveToClipboard(context, "UUID", cfg.uuidOrPassword)
                                    onShowMessage(copiedMsg)
                                }
                            }
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("manual_uuid_input")
                    )

                    if (cfg.protocol == HappProtocol.VLESS) {
                        Text(str(R.string.happ_manual_flow), style = MaterialTheme.typography.labelMedium)
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier.horizontalScroll(rememberScrollState())
                        ) {
                            listOf("" to noneLabel, "xtls-rprx-vision" to "xtls-rprx-vision", "xtls-rprx-vision-udp443" to "vision-udp443").forEach { (value, label) ->
                                FilterChip(
                                    selected = cfg.flow == value,
                                    onClick = { cfg = cfg.copy(flow = value) },
                                    label = { Text(label, style = MaterialTheme.typography.labelSmall) }
                                )
                            }
                        }
                    }

                    // Section 2: انتقال (Transport) + FinalMask raw JSON matching Screenshot 2
                    if (cfg.protocol in listOf(HappProtocol.VLESS, HappProtocol.VMESS, HappProtocol.TROJAN, HappProtocol.CUSTOM)) {
                        SectionHeader(str(R.string.happ_manual_section_transport))

                        Text(str(R.string.happ_manual_network), style = MaterialTheme.typography.labelMedium)
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier.horizontalScroll(rememberScrollState())
                        ) {
                            listOf("tcp", "ws", "grpc", "xhttp", "httpupgrade").forEach { net ->
                                FilterChip(
                                    selected = cfg.network == net,
                                    onClick = { cfg = cfg.copy(network = net) },
                                    label = { Text(net, style = MaterialTheme.typography.labelSmall) }
                                )
                            }
                        }

                        Text(str(R.string.happ_manual_header_type), style = MaterialTheme.typography.labelMedium)
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier.horizontalScroll(rememberScrollState())
                        ) {
                            listOf("none" to noneLabel, "http" to "http", "srtp" to "srtp", "utp" to "utp", "dtls" to "dtls").forEach { (typeVal, label) ->
                                FilterChip(
                                    selected = cfg.headerType == typeVal,
                                    onClick = { cfg = cfg.copy(headerType = typeVal) },
                                    label = { Text(label, style = MaterialTheme.typography.labelSmall) }
                                )
                            }
                        }

                        if (cfg.network != "tcp" || cfg.headerType == "http") {
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                OutlinedTextField(
                                    value = cfg.host,
                                    onValueChange = { cfg = cfg.copy(host = it) },
                                    label = { Text(str(R.string.happ_manual_host)) },
                                    singleLine = true,
                                    modifier = Modifier.weight(1f)
                                )
                                OutlinedTextField(
                                    value = cfg.path,
                                    onValueChange = { cfg = cfg.copy(path = it) },
                                    label = { Text(str(R.string.happ_manual_path)) },
                                    singleLine = true,
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }

                        if (cfg.network == "ws") {
                            OutlinedTextField(
                                value = cfg.wsHeadersJson,
                                onValueChange = { cfg = cfg.copy(wsHeadersJson = it) },
                                label = { Text(str(R.string.happ_manual_ws_headers)) },
                                placeholder = { Text("""{"Host":""}""", style = MonoSmallStyle) },
                                isError = !isWsHeadersValid,
                                supportingText = if (!isWsHeadersValid) {
                                    { Text(str(R.string.happ_manual_finalmask_invalid), color = CoralBlocked) }
                                } else null,
                                textStyle = MonoSmallStyle,
                                minLines = 2,
                                maxLines = 3,
                                trailingIcon = {
                                    if (cfg.wsHeadersJson.isNotBlank()) {
                                        CopyFieldIcon {
                                            HappIntegrationHelper.saveToClipboard(context, "WS Headers", cfg.wsHeadersJson)
                                            onShowMessage(copiedMsg)
                                        }
                                    }
                                },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("manual_ws_headers_input")
                            )
                        }

                        // FinalMask raw JSON, format: { FinalMaskObject }
                        Text(
                            text = "${str(R.string.happ_manual_finalmask)} ({ FinalMaskObject })",
                            style = MaterialTheme.typography.labelMedium
                        )
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier.horizontalScroll(rememberScrollState())
                        ) {
                            val fragmentMask = """{"tcp":[{"type":"fragment","settings":{"packets":"tlshello","length":"10-50","interval":"10-30"}}]}"""
                            val dnsMask = """{"udp":[{"type":"header-dns","settings":{"domain":"dns.cloudflare.com"}}]}"""
                            FilterChip(
                                selected = cfg.finalMaskJson.isBlank(),
                                onClick = { cfg = cfg.copy(finalMaskJson = "") },
                                label = { Text(noneLabel, style = MaterialTheme.typography.labelSmall) }
                            )
                            FilterChip(
                                selected = cfg.finalMaskJson == fragmentMask,
                                onClick = { cfg = cfg.copy(finalMaskJson = fragmentMask) },
                                label = { Text("Fragment Mask", style = MaterialTheme.typography.labelSmall) }
                            )
                            FilterChip(
                                selected = cfg.finalMaskJson == dnsMask,
                                onClick = { cfg = cfg.copy(finalMaskJson = dnsMask) },
                                label = { Text("DNS Header Mask", style = MaterialTheme.typography.labelSmall) }
                            )
                        }

                        OutlinedTextField(
                            value = cfg.finalMaskJson,
                            onValueChange = { cfg = cfg.copy(finalMaskJson = it) },
                            placeholder = { Text("{ FinalMaskObject }", style = MonoSmallStyle) },
                            isError = !isFinalMaskValid,
                            supportingText = if (!isFinalMaskValid) {
                                { Text(str(R.string.happ_manual_finalmask_invalid), color = CoralBlocked) }
                            } else null,
                            textStyle = MonoSmallStyle,
                            minLines = 2,
                            maxLines = 4,
                            trailingIcon = {
                                if (cfg.finalMaskJson.isNotBlank()) {
                                    CopyFieldIcon {
                                        HappIntegrationHelper.saveToClipboard(context, "FinalMask JSON", cfg.finalMaskJson)
                                        onShowMessage(copiedMsg)
                                    }
                                }
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("manual_finalmask_input")
                        )
                    }

                    // Section 3: تنظیمات TLS (TLS Settings) matching Screenshot 2
                    SectionHeader(str(R.string.happ_manual_section_tls))

                    Row(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.horizontalScroll(rememberScrollState())
                    ) {
                        listOf("none" to noneLabel, "tls" to "TLS", "reality" to "Reality").forEach { (mode, label) ->
                            FilterChip(
                                selected = cfg.tlsMode == mode,
                                onClick = { cfg = cfg.copy(tlsMode = mode) },
                                label = { Text(label, style = MaterialTheme.typography.labelSmall) },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = EmeraldMuted,
                                    selectedLabelColor = EmeraldSignal
                                )
                            )
                        }
                    }

                    if (cfg.tlsMode == "tls" || cfg.tlsMode == "reality") {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            OutlinedTextField(
                                value = cfg.sni,
                                onValueChange = { cfg = cfg.copy(sni = it) },
                                label = { Text(str(R.string.happ_manual_sni)) },
                                singleLine = true,
                                trailingIcon = {
                                    if (cfg.sni.isNotBlank()) {
                                        CopyFieldIcon {
                                            HappIntegrationHelper.saveToClipboard(context, "SNI", cfg.sni)
                                            onShowMessage(copiedMsg)
                                        }
                                    }
                                },
                                modifier = Modifier.weight(1.3f)
                            )
                            OutlinedTextField(
                                value = cfg.fingerprint,
                                onValueChange = { cfg = cfg.copy(fingerprint = it) },
                                label = { Text(str(R.string.happ_manual_fp)) },
                                singleLine = true,
                                modifier = Modifier.weight(1f)
                            )
                        }
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier.horizontalScroll(rememberScrollState())
                        ) {
                            listOf("firefox", "chrome", "safari", "ios", "random").forEach { fp ->
                                FilterChip(
                                    selected = cfg.fingerprint == fp,
                                    onClick = { cfg = cfg.copy(fingerprint = fp) },
                                    label = { Text(fp, style = MaterialTheme.typography.labelSmall) }
                                )
                            }
                        }
                    }

                    if (cfg.tlsMode == "tls") {
                        OutlinedTextField(
                            value = cfg.alpn,
                            onValueChange = { cfg = cfg.copy(alpn = it) },
                            label = { Text(str(R.string.happ_manual_alpn)) },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(str(R.string.happ_manual_allow_insecure), style = MaterialTheme.typography.bodyMedium)
                            Switch(
                                checked = cfg.allowInsecure,
                                onCheckedChange = { cfg = cfg.copy(allowInsecure = it) }
                            )
                        }
                    } else if (cfg.tlsMode == "reality") {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            OutlinedTextField(
                                value = cfg.publicKey,
                                onValueChange = { cfg = cfg.copy(publicKey = it) },
                                label = { Text(str(R.string.happ_manual_pbk)) },
                                singleLine = true,
                                modifier = Modifier.weight(1.5f)
                            )
                            OutlinedTextField(
                                value = cfg.shortId,
                                onValueChange = { cfg = cfg.copy(shortId = it) },
                                label = { Text(str(R.string.happ_manual_sid)) },
                                singleLine = true,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }

                    // Live Generated Output (URI vs Happ Xray JSON)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(
                            selected = previewTab == 0,
                            onClick = { previewTab = 0 },
                            label = { Text(str(R.string.happ_manual_preview_uri), style = MaterialTheme.typography.labelSmall) }
                        )
                        FilterChip(
                            selected = previewTab == 1,
                            onClick = { previewTab = 1 },
                            label = { Text(str(R.string.happ_manual_preview_json), style = MaterialTheme.typography.labelSmall) }
                        )
                    }

                    val outputPreview = if (previewTab == 0) generatedUri else generatedJson
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = ObsidianSurfaceVariant,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 150.dp)
                            .border(1.dp, SlateBorder, RoundedCornerShape(12.dp))
                    ) {
                        Text(
                            text = outputPreview,
                            style = MonoSmallStyle,
                            color = EmeraldSignal,
                            modifier = Modifier
                                .verticalScroll(rememberScrollState())
                                .padding(10.dp)
                        )
                    }
                }

                HorizontalDivider(color = SlateBorder)

                // Footer Actions: Copy Fields Checklist, Save to Panel, Copy & Open Happ
                Column(
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(ObsidianSurface)
                        .padding(12.dp)
                ) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        OutlinedButton(
                            onClick = {
                                val guide = HappIntegrationHelper.buildManualGuideText(cfg, isPersian)
                                HappIntegrationHelper.saveToClipboard(context, "Happ Manual Fields", guide)
                                onShowMessage(copiedMsg)
                            },
                            modifier = Modifier
                                .weight(1f)
                                .height(44.dp)
                                .testTag("manual_copy_all_fields_button")
                        ) {
                            Text(
                                text = str(R.string.happ_manual_copy_fields),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                style = MaterialTheme.typography.labelMedium
                            )
                        }
                        OutlinedButton(
                            onClick = { onSaveToPanel(cfg) },
                            modifier = Modifier
                                .weight(1f)
                                .height(44.dp)
                                .testTag("manual_save_panel_button")
                        ) {
                            Icon(Icons.Filled.Save, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = str(R.string.happ_manual_save_panel),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                style = MaterialTheme.typography.labelMedium
                            )
                        }
                    }

                    Button(
                        onClick = {
                            val payloadToCopy = if (previewTab == 1 || cfg.protocol == HappProtocol.CUSTOM) {
                                generatedJson
                            } else {
                                generatedUri
                            }
                            val deepLink = if (cfg.protocol == HappProtocol.CUSTOM || previewTab == 1) {
                                null
                            } else {
                                ProxyConfigParser.buildHappAddDeepLink(generatedUri)
                            }
                            val opened = HappIntegrationHelper.copyAndOpenHapp(
                                context = context,
                                clipboardText = payloadToCopy,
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
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("manual_copy_and_open_happ_button")
                    ) {
                        Icon(Icons.AutoMirrored.Filled.OpenInNew, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(str(R.string.happ_copy_and_open), fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }
    }
}

@Composable
private fun SectionHeader(title: String) {
    Text(
        text = title,
        style = MaterialTheme.typography.titleSmall,
        color = CyanElectric,
        fontWeight = FontWeight.Bold,
        modifier = Modifier.padding(top = 4.dp)
    )
}

@Composable
private fun CopyFieldIcon(onClick: () -> Unit) {
    IconButton(onClick = onClick) {
        Icon(
            imageVector = Icons.Filled.ContentCopy,
            contentDescription = str(R.string.action_copy),
            tint = CyanElectric,
            modifier = Modifier.size(18.dp)
        )
    }
}
