package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Radar
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.local.CleanIpEntity
import com.example.data.prefs.EngineSettings
import com.example.network.ProbeResult
import com.example.ui.components.CleanIpResultCard
import com.example.ui.components.RadarHeroBanner
import com.example.ui.components.TelemetryStatCard
import com.example.ui.theme.AmberLatency
import com.example.ui.theme.CoralBlocked
import com.example.ui.theme.CyanElectric
import com.example.ui.theme.CyanMuted
import com.example.ui.theme.EmeraldSignal
import com.example.ui.theme.ObsidianSurfaceVariant
import com.example.ui.theme.SlateBorder
import com.example.ui.theme.str
import com.example.ui.viewmodel.ScanMode
import com.example.ui.viewmodel.ScannerUiState

@Composable
fun ScannerScreen(
    scannerState: ScannerUiState,
    settings: EngineSettings,
    savedIps: List<CleanIpEntity>,
    onSetScanMode: (ScanMode) -> Unit,
    onToggleScan: () -> Unit,
    onUpdateSni: (String) -> Unit,
    onUpdatePort: (Int) -> Unit,
    onUpdateThreads: (Int) -> Unit,
    onUpdateTargetCount: (Int) -> Unit,
    onUpdateMaxPing: (Int) -> Unit,
    onUpdateVerifyTrace: (Boolean) -> Unit,
    onStarProbe: (ProbeResult) -> Unit,
    onInjectProbe: (ProbeResult) -> Unit,
    onInspectProbe: (ProbeResult) -> Unit,
    onShowCopied: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val clipboard = LocalClipboardManager.current
    var showTuning by remember { mutableStateOf(false) }
    val starredIpsSet = remember(savedIps) {
        savedIps.filter { it.isStarred }.map { it.ip }.toSet()
    }

    val statusText = when {
        scannerState.isScanning -> str(R.string.scanner_status_scanning)
        scannerState.scanCompleted -> str(R.string.scanner_status_done)
        else -> str(R.string.scanner_status_idle)
    }

    val passRateText = if (scannerState.probedCount > 0) {
        val pct = (scannerState.cleanFoundCount * 100) / scannerState.probedCount
        "$pct%"
    } else "0%"

    val noCidrMsg = str(R.string.scanner_no_cidr_warning)
    val copiedMsg = str(R.string.action_copied)

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            RadarHeroBanner(
                isScanning = scannerState.isScanning,
                statusText = statusText,
                currentProbeIp = scannerState.currentProbeIp,
                activeThreads = scannerState.activeThreads,
                recentLatencies = scannerState.recentLatencies
            )
        }

        // Scan Mode Chips (Smart Adaptive / CDN Sweep / Multi-Port Relay)
        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                ModeFilterChip(
                    selected = scannerState.scanMode == ScanMode.ADAPTIVE_SMART,
                    label = str(R.string.scanner_mode_adaptive),
                    onClick = { onSetScanMode(ScanMode.ADAPTIVE_SMART) },
                    testTag = "mode_adaptive_chip"
                )
                ModeFilterChip(
                    selected = scannerState.scanMode == ScanMode.CDN_SWEEP,
                    label = str(R.string.scanner_mode_cdn),
                    onClick = { onSetScanMode(ScanMode.CDN_SWEEP) },
                    testTag = "mode_cdn_chip"
                )
                ModeFilterChip(
                    selected = scannerState.scanMode == ScanMode.MULTI_PORT_RELAY,
                    label = str(R.string.scanner_mode_relay),
                    onClick = { onSetScanMode(ScanMode.MULTI_PORT_RELAY) },
                    testTag = "mode_relay_chip"
                )
            }
        }

        // Start / Stop + Tuning Toggle Row
        item {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Button(
                    onClick = onToggleScan,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (scannerState.isScanning) CoralBlocked else CyanElectric,
                        contentColor = MaterialTheme.colorScheme.onPrimary
                    ),
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier
                        .weight(1f)
                        .height(52.dp)
                        .testTag("scan_toggle_button")
                ) {
                    Icon(
                        imageVector = if (scannerState.isScanning) Icons.Filled.Stop else Icons.Filled.PlayArrow,
                        contentDescription = null,
                        modifier = Modifier.size(22.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = str(
                            if (scannerState.isScanning) R.string.scanner_stop else R.string.scanner_start
                        ),
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold
                    )
                }

                Surface(
                    onClick = { showTuning = !showTuning },
                    shape = RoundedCornerShape(16.dp),
                    color = if (showTuning) CyanMuted else ObsidianSurfaceVariant,
                    modifier = Modifier
                        .height(52.dp)
                        .testTag("tuning_toggle_button")
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .border(1.dp, SlateBorder, RoundedCornerShape(16.dp))
                            .padding(horizontal = 14.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Tune,
                            contentDescription = "Parameters",
                            tint = if (showTuning) CyanElectric else MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Icon(
                            imageVector = if (showTuning) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }
        }

        // Expandable Inline Parameter Tuning Panel
        item {
            AnimatedVisibility(visible = showTuning) {
                ScannerTuningCard(
                    settings = settings,
                    onUpdateSni = onUpdateSni,
                    onUpdatePort = onUpdatePort,
                    onUpdateThreads = onUpdateThreads,
                    onUpdateTargetCount = onUpdateTargetCount,
                    onUpdateMaxPing = onUpdateMaxPing,
                    onUpdateVerifyTrace = onUpdateVerifyTrace
                )
            }
        }

        // 4-Metric Live Telemetry Strip
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                TelemetryStatCard(
                    label = str(R.string.scanner_metric_scanned),
                    value = scannerState.probedCount.toString(),
                    accentColor = CyanElectric,
                    modifier = Modifier.weight(1f)
                )
                TelemetryStatCard(
                    label = str(R.string.scanner_metric_clean),
                    value = scannerState.cleanFoundCount.toString(),
                    accentColor = EmeraldSignal,
                    modifier = Modifier.weight(1f)
                )
                TelemetryStatCard(
                    label = str(R.string.scanner_metric_best),
                    value = scannerState.bestLatencyMs?.let { "${it}ms" } ?: "--",
                    accentColor = AmberLatency,
                    modifier = Modifier.weight(1f)
                )
                TelemetryStatCard(
                    label = str(R.string.scanner_metric_rate),
                    value = passRateText,
                    accentColor = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f)
                )
            }
        }

        item {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 4.dp)
            ) {
                Text(
                    text = str(R.string.scanner_results_title),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onBackground
                )
                Text(
                    text = "${settings.sniHost}:${settings.port}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        if (scannerState.liveResults.isEmpty()) {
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
                            .padding(28.dp)
                    ) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .size(56.dp)
                                .background(CyanMuted, RoundedCornerShape(16.dp))
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Radar,
                                contentDescription = null,
                                tint = CyanElectric,
                                modifier = Modifier.size(30.dp)
                            )
                        }
                        Spacer(modifier = Modifier.height(14.dp))
                        Text(
                            text = str(R.string.scanner_empty_title),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            textAlign = TextAlign.Center
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = str(R.string.scanner_empty_subtitle),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center
                        )
                    }
                }
            }
        } else {
            items(scannerState.liveResults, key = { "${it.ip}:${it.port}" }) { probe ->
                CleanIpResultCard(
                    probe = probe,
                    isStarred = probe.ip in starredIpsSet,
                    onCopy = {
                        clipboard.setText(AnnotatedString(probe.ip))
                        onShowCopied("$copiedMsg: ${probe.ip}")
                    },
                    onStar = { onStarProbe(probe) },
                    onInjectHapp = { onInjectProbe(probe) },
                    onInspect = { onInspectProbe(probe) }
                )
            }
        }
    }
}

@Composable
private fun ModeFilterChip(
    selected: Boolean,
    label: String,
    onClick: () -> Unit,
    testTag: String
) {
    FilterChip(
        selected = selected,
        onClick = onClick,
        label = {
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
            )
        },
        colors = FilterChipDefaults.filterChipColors(
            selectedContainerColor = CyanMuted,
            selectedLabelColor = CyanElectric
        ),
        modifier = Modifier.testTag(testTag)
    )
}

@Composable
private fun ScannerTuningCard(
    settings: EngineSettings,
    onUpdateSni: (String) -> Unit,
    onUpdatePort: (Int) -> Unit,
    onUpdateThreads: (Int) -> Unit,
    onUpdateTargetCount: (Int) -> Unit,
    onUpdateMaxPing: (Int) -> Unit,
    onUpdateVerifyTrace: (Boolean) -> Unit
) {
    var sniText by remember(settings.sniHost) { mutableStateOf(settings.sniHost) }
    var portText by remember(settings.port) { mutableStateOf(settings.port.toString()) }
    var threadsText by remember(settings.threads) { mutableStateOf(settings.threads.toString()) }
    var targetText by remember(settings.targetCleanCount) { mutableStateOf(settings.targetCleanCount.toString()) }
    var maxPingText by remember(settings.maxLatencyMs) { mutableStateOf(settings.maxLatencyMs.toString()) }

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
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = sniText,
                    onValueChange = {
                        sniText = it
                        onUpdateSni(it)
                    },
                    label = { Text(str(R.string.scanner_sni_label)) },
                    singleLine = true,
                    modifier = Modifier
                        .weight(1.7f)
                        .testTag("sni_input")
                )
                OutlinedTextField(
                    value = portText,
                    onValueChange = { raw ->
                        val digits = raw.filter { it.isDigit() }
                        portText = digits
                        digits.toIntOrNull()?.let { onUpdatePort(it) }
                    },
                    label = { Text(str(R.string.scanner_port_label)) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("port_input")
                )
            }

            // Quick port presets (all 13 CDN TLS + HTTP ports)
            Row(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.horizontalScroll(rememberScrollState())
            ) {
                com.example.network.NetworkProbeEngine.ALL_CDN_PORTS.forEach { p ->
                    FilterChip(
                        selected = settings.port == p,
                        onClick = {
                            portText = p.toString()
                            onUpdatePort(p)
                        },
                        label = { Text(p.toString(), style = MaterialTheme.typography.labelSmall) }
                    )
                }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = threadsText,
                    onValueChange = { raw ->
                        val digits = raw.filter { it.isDigit() }
                        threadsText = digits
                        digits.toIntOrNull()?.let { onUpdateThreads(it) }
                    },
                    label = { Text(str(R.string.scanner_threads_label)) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.weight(1f)
                )
                OutlinedTextField(
                    value = targetText,
                    onValueChange = { raw ->
                        val digits = raw.filter { it.isDigit() }
                        targetText = digits
                        digits.toIntOrNull()?.let { onUpdateTargetCount(it) }
                    },
                    label = { Text(str(R.string.scanner_target_label)) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.weight(1f)
                )
                OutlinedTextField(
                    value = maxPingText,
                    onValueChange = { raw ->
                        val digits = raw.filter { it.isDigit() }
                        maxPingText = digits
                        digits.toIntOrNull()?.let { onUpdateMaxPing(it) }
                    },
                    label = { Text(str(R.string.scanner_max_ping_label)) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.weight(1f)
                )
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = str(R.string.scanner_speed_test_toggle),
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.weight(1f)
                )
                Switch(
                    checked = settings.verifyHttpTrace,
                    onCheckedChange = onUpdateVerifyTrace,
                    modifier = Modifier.testTag("verify_trace_switch")
                )
            }
        }
    }
}
