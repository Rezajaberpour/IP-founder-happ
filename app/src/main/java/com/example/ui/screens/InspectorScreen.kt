package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.FileOpen
import androidx.compose.material.icons.filled.NetworkCheck
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.local.CidrPresetEntity
import com.example.ui.components.LatencyBadge
import com.example.ui.components.TagBadge
import com.example.ui.components.TelemetryStatCard
import com.example.ui.theme.AmberLatency
import com.example.ui.theme.CoralBlocked
import com.example.ui.theme.CyanElectric
import com.example.ui.theme.CyanMuted
import com.example.ui.theme.EmeraldSignal
import com.example.ui.theme.MonoLabelStyle
import com.example.ui.theme.MonoSmallStyle
import com.example.ui.theme.ObsidianSurfaceVariant
import com.example.ui.theme.SlateBorder
import com.example.ui.theme.str
import com.example.ui.viewmodel.InspectorUiState

@Composable
fun InspectorScreen(
    inspectorState: InspectorUiState,
    cidrs: List<CidrPresetEntity>,
    onUpdateHost: (String) -> Unit,
    onUpdatePort: (String) -> Unit,
    onUpdateSni: (String) -> Unit,
    onRunDeepProbe: () -> Unit,
    onToggleCidr: (String, Boolean) -> Unit,
    onAddCidr: (String, String) -> Boolean,
    onImportCidrsText: (String) -> Unit,
    onDeleteCidr: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    var showAddCidrDialog by remember { mutableStateOf(false) }

    if (showAddCidrDialog) {
        BackHandler { showAddCidrDialog = false }
    }

    val openCidrFileLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            try {
                val text = context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }.orEmpty()
                if (text.isNotBlank()) {
                    onImportCidrsText(text)
                }
            } catch (_: Exception) {
            }
        }
    }

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .testTag("inspector_list"),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Live 5x Endpoint Diagnostic Card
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
                        text = str(R.string.inspector_probe_title),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = inspectorState.targetHost,
                            onValueChange = onUpdateHost,
                            label = { Text(str(R.string.inspector_ip_label)) },
                            placeholder = { Text(str(R.string.inspector_ip_hint)) },
                            singleLine = true,
                            modifier = Modifier
                                .weight(1.8f)
                                .testTag("inspector_host_input")
                        )
                        OutlinedTextField(
                            value = inspectorState.targetPort,
                            onValueChange = onUpdatePort,
                            label = { Text(str(R.string.scanner_port_label)) },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("inspector_port_input")
                        )
                    }

                    OutlinedTextField(
                        value = inspectorState.targetSni,
                        onValueChange = onUpdateSni,
                        label = { Text(str(R.string.scanner_sni_label)) },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("inspector_sni_input")
                    )

                    Button(
                        onClick = onRunDeepProbe,
                        enabled = !inspectorState.isProbing && inspectorState.targetHost.isNotBlank(),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = CyanElectric,
                            contentColor = MaterialTheme.colorScheme.onPrimary
                        ),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("deep_probe_button")
                    ) {
                        if (inspectorState.isProbing) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(18.dp),
                                strokeWidth = 2.dp,
                                color = MaterialTheme.colorScheme.onPrimary
                            )
                        } else {
                            Icon(Icons.Filled.NetworkCheck, contentDescription = null, modifier = Modifier.size(18.dp))
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(str(R.string.inspector_run_probe), fontWeight = FontWeight.Bold)
                    }

                    inspectorState.result?.let { res ->
                        Spacer(modifier = Modifier.height(4.dp))
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = "${res.resolvedIp}:${res.port}",
                                style = MonoLabelStyle,
                                color = CyanElectric,
                                fontWeight = FontWeight.Bold
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                if (res.colo != "-") TagBadge(text = res.colo)
                                if (res.tlsProtocol != "-") {
                                    TagBadge(
                                        text = res.tlsProtocol,
                                        containerColor = ObsidianSurfaceVariant,
                                        contentColor = MaterialTheme.colorScheme.onSurface
                                    )
                                }
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            TelemetryStatCard(
                                label = str(R.string.inspector_tcp_avg),
                                value = if (res.avgMs > 0) "${res.avgMs}ms" else "FAIL",
                                accentColor = if (res.avgMs in 1..250) EmeraldSignal else CoralBlocked,
                                modifier = Modifier.weight(1f)
                            )
                            TelemetryStatCard(
                                label = str(R.string.inspector_tls_ms),
                                value = if (res.tlsPingMs > 0) "${res.tlsPingMs}ms" else "FAIL",
                                accentColor = if (res.tlsPingMs in 1..300) CyanElectric else CoralBlocked,
                                modifier = Modifier.weight(1f)
                            )
                            TelemetryStatCard(
                                label = str(R.string.inspector_jitter),
                                value = "${res.jitterMs}ms",
                                accentColor = AmberLatency,
                                modifier = Modifier.weight(1f)
                            )
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            TelemetryStatCard(
                                label = str(R.string.inspector_loss),
                                value = "${res.lossPercent}%",
                                accentColor = if (res.lossPercent == 0) EmeraldSignal else CoralBlocked,
                                modifier = Modifier.weight(1f)
                            )
                            TelemetryStatCard(
                                label = str(R.string.inspector_colo),
                                value = "${res.colo} / ${res.location}",
                                accentColor = CyanElectric,
                                modifier = Modifier.weight(1f)
                            )
                            TelemetryStatCard(
                                label = str(R.string.inspector_speed),
                                value = if (res.downloadKbps > 0) "${res.downloadKbps} KB/s" else "--",
                                accentColor = EmeraldSignal,
                                modifier = Modifier.weight(1f)
                            )
                        }

                        if (res.tcpSamplesMs.isNotEmpty()) {
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                res.tcpSamplesMs.forEach { sample ->
                                    LatencyBadge(ms = sample)
                                }
                            }
                        }

                        if (res.tlsCipher != "-") {
                            Text(
                                text = "Cipher: ${res.tlsCipher} • HTTP ${res.httpStatusCode} • WARP ${res.warpStatus}",
                                style = MonoSmallStyle,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        if (!res.errorSummary.isNullOrBlank()) {
                            Text(
                                text = res.errorSummary,
                                style = MaterialTheme.typography.bodySmall,
                                color = CoralBlocked
                            )
                        }
                    }
                }
            }
        }

        // CIDR Range Pool Header
        item {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 4.dp)
            ) {
                Text(
                    text = str(R.string.inspector_cidr_title),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        onClick = { openCidrFileLauncher.launch(arrayOf("text/plain", "*/*")) },
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .height(42.dp)
                            .testTag("import_cidr_button")
                    ) {
                        Icon(Icons.Filled.FileOpen, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(str(R.string.inspector_import_cidr), style = MaterialTheme.typography.labelMedium)
                    }
                    Button(
                        onClick = { showAddCidrDialog = true },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = CyanMuted,
                            contentColor = CyanElectric
                        ),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .height(42.dp)
                            .testTag("add_cidr_button")
                    ) {
                        Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(str(R.string.inspector_add_cidr), style = MaterialTheme.typography.labelMedium)
                    }
                }
            }
        }

        items(cidrs, key = { it.cidr }) { preset ->
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.surface,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier
                        .border(1.dp, SlateBorder.copy(alpha = 0.7f), RoundedCornerShape(14.dp))
                        .padding(horizontal = 14.dp, vertical = 10.dp)
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = preset.cidr,
                                style = MonoLabelStyle,
                                fontWeight = FontWeight.Bold,
                                color = if (preset.enabled) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            if (preset.isCustom) {
                                Spacer(modifier = Modifier.width(8.dp))
                                TagBadge(text = "CUSTOM")
                            }
                        }
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = preset.provider,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (preset.isCustom) {
                            IconButton(
                                onClick = { onDeleteCidr(preset.cidr) },
                                modifier = Modifier.minimumInteractiveComponentSize()
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Delete,
                                    contentDescription = str(R.string.action_delete),
                                    tint = MaterialTheme.colorScheme.error,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                        Switch(
                            checked = preset.enabled,
                            onCheckedChange = { onToggleCidr(preset.cidr, it) }
                        )
                    }
                }
            }
        }
    }

    if (showAddCidrDialog) {
        var cidrInput by remember { mutableStateOf("") }
        var providerInput by remember { mutableStateOf("Custom") }
        AlertDialog(
            onDismissRequest = { showAddCidrDialog = false },
            title = { Text(str(R.string.inspector_add_cidr)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = cidrInput,
                        onValueChange = { cidrInput = it },
                        label = { Text(str(R.string.inspector_cidr_hint)) },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("dialog_cidr_input")
                    )
                    OutlinedTextField(
                        value = providerInput,
                        onValueChange = { providerInput = it },
                        label = { Text(str(R.string.inspector_provider_hint)) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        if (onAddCidr(cidrInput, providerInput)) {
                            showAddCidrDialog = false
                        }
                    },
                    modifier = Modifier.testTag("dialog_cidr_confirm")
                ) {
                    Text(str(R.string.action_add))
                }
            },
            dismissButton = {
                TextButton(onClick = { showAddCidrDialog = false }) {
                    Text(str(R.string.action_cancel))
                }
            }
        )
    }
}
