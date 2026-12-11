package com.example.ui.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.outlined.StarOutline
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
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
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.local.CleanIpEntity
import com.example.data.local.ScanSessionEntity
import com.example.data.prefs.AccessQuotaState
import com.example.data.prefs.EngineSettings
import com.example.ui.components.LatencyBadge
import com.example.ui.components.TagBadge
import com.example.ui.theme.AmberLatency
import com.example.ui.theme.CyanElectric
import com.example.ui.theme.CyanMuted
import com.example.ui.theme.EmeraldSignal
import com.example.ui.theme.MonoLabelStyle
import com.example.ui.theme.SlateBorder
import com.example.ui.theme.str
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun VaultScreen(
    savedIps: List<CleanIpEntity>,
    sessions: List<ScanSessionEntity>,
    settings: EngineSettings,
    accessQuota: AccessQuotaState,
    isReverifying: Boolean,
    onReverifyAll: () -> Unit,
    onToggleStar: (String, Boolean) -> Unit,
    onDeleteIp: (String) -> Unit,
    onSelectIpForPanel: (String) -> Unit,
    onUpdateTimeout: (Int) -> Unit,
    onUpdateTracePath: (String) -> Unit,
    onSetLanguage: (String) -> Unit,
    onRestoreCidrs: () -> Unit,
    onClearHistory: () -> Unit,
    onIssueAdminCode: (pin: String, quotaMb: Int, autoActivate: Boolean, onGenerated: (String) -> Unit) -> Unit,
    onAdjustQuotaMb: (pin: String, newQuotaMb: Int) -> Boolean,
    onUpdateAdminPin: (currentPin: String, newPin: String) -> Boolean,
    onLockApp: () -> Unit,
    onShowMessage: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    var selectedSubTab by remember { mutableIntStateOf(0) }
    val dateFormatter = remember { SimpleDateFormat("MMM dd, HH:mm", Locale.getDefault()) }

    val exportIpsLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("text/plain")
    ) { uri ->
        if (uri != null) {
            try {
                val content = savedIps.joinToString("\n") { "${it.ip}:${it.port} # ${it.colo} ${it.tlsPingMs}ms" }
                context.contentResolver.openOutputStream(uri)?.use { out ->
                    out.write(content.toByteArray(Charsets.UTF_8))
                }
                onShowMessage("Exported ${savedIps.size} IPs")
            } catch (e: Exception) {
                onShowMessage("Export failed: ${e.message}")
            }
        }
    }

    val copiedMsg = str(R.string.action_copied)

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .testTag("vault_list"),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                val tabs = listOf(
                    str(R.string.vault_saved_ips_tab),
                    str(R.string.vault_history_tab),
                    str(R.string.vault_settings_tab)
                )
                tabs.forEachIndexed { index, title ->
                    SegmentedButton(
                        selected = selectedSubTab == index,
                        onClick = { selectedSubTab = index },
                        shape = SegmentedButtonDefaults.itemShape(index = index, count = tabs.size),
                        modifier = Modifier.testTag("vault_tab_$index")
                    ) {
                        Text(title, maxLines = 1, style = MaterialTheme.typography.labelMedium)
                    }
                }
            }
        }

        when (selectedSubTab) {
            0 -> {
                item {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Button(
                            onClick = onReverifyAll,
                            enabled = !isReverifying && savedIps.isNotEmpty(),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = CyanElectric,
                                contentColor = MaterialTheme.colorScheme.onPrimary
                            ),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("reverify_all_button")
                        ) {
                            if (isReverifying) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(18.dp),
                                    strokeWidth = 2.dp,
                                    color = MaterialTheme.colorScheme.onPrimary
                                )
                            } else {
                                Icon(Icons.Filled.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                            }
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(str(R.string.vault_reverify_all))
                        }
                        OutlinedButton(
                            onClick = { exportIpsLauncher.launch("ipfounder_clean_ips.txt") },
                            enabled = savedIps.isNotEmpty(),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .height(48.dp)
                                .testTag("export_ips_button")
                        ) {
                            Icon(Icons.Filled.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(str(R.string.vault_export_ips))
                        }
                    }
                }

                if (savedIps.isEmpty()) {
                    item {
                        EmptyVaultCard(message = str(R.string.vault_empty_ips))
                    }
                } else {
                    items(savedIps, key = { it.ip }) { entity ->
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = MaterialTheme.colorScheme.surface,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                                modifier = Modifier
                                    .border(1.dp, SlateBorder.copy(alpha = 0.7f), RoundedCornerShape(16.dp))
                                    .padding(horizontal = 14.dp, vertical = 10.dp)
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Text(
                                            text = "${entity.ip}:${entity.port}",
                                            style = MonoLabelStyle,
                                            fontWeight = FontWeight.Bold
                                        )
                                        Spacer(modifier = Modifier.width(8.dp))
                                        if (entity.colo.isNotBlank() && entity.colo != "-") {
                                            TagBadge(text = entity.colo)
                                        }
                                    }
                                    Spacer(modifier = Modifier.height(4.dp))
                                    Text(
                                        text = "${entity.provider} • ${dateFormatter.format(Date(entity.lastCheckedAt))}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    LatencyBadge(ms = entity.tlsPingMs)
                                    IconButton(
                                        onClick = { onToggleStar(entity.ip, entity.isStarred) },
                                        modifier = Modifier.minimumInteractiveComponentSize()
                                    ) {
                                        Icon(
                                            imageVector = if (entity.isStarred) Icons.Filled.Star else Icons.Outlined.StarOutline,
                                            contentDescription = str(R.string.action_save),
                                            tint = if (entity.isStarred) AmberLatency else MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.size(20.dp)
                                        )
                                    }
                                    IconButton(
                                        onClick = {
                                            clipboard.setText(AnnotatedString(entity.ip))
                                            onShowMessage("$copiedMsg: ${entity.ip}")
                                        },
                                        modifier = Modifier.minimumInteractiveComponentSize()
                                    ) {
                                        Icon(
                                            imageVector = Icons.Filled.ContentCopy,
                                            contentDescription = str(R.string.action_copy),
                                            tint = CyanElectric,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                    IconButton(
                                        onClick = { onSelectIpForPanel(entity.ip) },
                                        modifier = Modifier.minimumInteractiveComponentSize()
                                    ) {
                                        Icon(
                                            imageVector = Icons.Filled.Bolt,
                                            contentDescription = str(R.string.scanner_inject_happ),
                                            tint = EmeraldSignal,
                                            modifier = Modifier.size(20.dp)
                                        )
                                    }
                                    IconButton(
                                        onClick = { onDeleteIp(entity.ip) },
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
                            }
                        }
                    }
                }
            }

            1 -> {
                if (sessions.isEmpty()) {
                    item {
                        EmptyVaultCard(message = str(R.string.vault_empty_sessions))
                    }
                } else {
                    items(sessions, key = { it.id }) { session ->
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = MaterialTheme.colorScheme.surface,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier
                                    .border(1.dp, SlateBorder.copy(alpha = 0.7f), RoundedCornerShape(16.dp))
                                    .padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Row(
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text(
                                        text = dateFormatter.format(Date(session.startedAt)),
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                    if (session.bestLatencyMs > 0) {
                                        LatencyBadge(ms = session.bestLatencyMs)
                                    }
                                }
                                Text(
                                    text = "${session.mode} • ${session.cleanFoundCount}/${session.probedCount} clean • ${session.sni}:${session.port}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                if (session.bestIp != "-") {
                                    Text(
                                        text = "Best: ${session.bestIp} (${session.bestColo})",
                                        style = MonoLabelStyle,
                                        color = EmeraldSignal
                                    )
                                }
                            }
                        }
                    }
                }
            }

            else -> {
                item {
                    AccessQuotaSettingsCard(
                        accessQuota = accessQuota,
                        onIssueAdminCode = onIssueAdminCode,
                        onAdjustQuotaMb = onAdjustQuotaMb,
                        onUpdateAdminPin = onUpdateAdminPin,
                        onLockApp = onLockApp,
                        onShowMessage = onShowMessage
                    )
                }
                item {
                    EngineSettingsCard(
                        settings = settings,
                        onUpdateTimeout = onUpdateTimeout,
                        onUpdateTracePath = onUpdateTracePath,
                        onSetLanguage = onSetLanguage,
                        onRestoreCidrs = onRestoreCidrs,
                        onClearHistory = onClearHistory
                    )
                }
            }
        }
    }
}

@Composable
private fun EmptyVaultCard(message: String) {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surface,
        modifier = Modifier.fillMaxWidth()
    ) {
        Text(
            text = message,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            modifier = Modifier
                .border(1.dp, SlateBorder.copy(alpha = 0.6f), RoundedCornerShape(18.dp))
                .padding(28.dp)
        )
    }
}

@Composable
private fun EngineSettingsCard(
    settings: EngineSettings,
    onUpdateTimeout: (Int) -> Unit,
    onUpdateTracePath: (String) -> Unit,
    onSetLanguage: (String) -> Unit,
    onRestoreCidrs: () -> Unit,
    onClearHistory: () -> Unit
) {
    var timeoutText by remember(settings.socketTimeoutMs) { mutableStateOf(settings.socketTimeoutMs.toString()) }
    var pathText by remember(settings.tracePath) { mutableStateOf(settings.tracePath) }

    Surface(
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surface,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .border(1.dp, SlateBorder, RoundedCornerShape(20.dp))
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = str(R.string.settings_language_label),
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(
                    selected = settings.languageCode == "en",
                    onClick = { onSetLanguage("en") },
                    label = { Text(str(R.string.settings_lang_en)) },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = CyanMuted,
                        selectedLabelColor = CyanElectric
                    ),
                    modifier = Modifier.testTag("lang_en_chip")
                )
                FilterChip(
                    selected = settings.languageCode == "fa",
                    onClick = { onSetLanguage("fa") },
                    label = { Text(str(R.string.settings_lang_fa)) },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = CyanMuted,
                        selectedLabelColor = CyanElectric
                    ),
                    modifier = Modifier.testTag("lang_fa_chip")
                )
            }

            OutlinedTextField(
                value = timeoutText,
                onValueChange = { raw ->
                    val digits = raw.filter { it.isDigit() }
                    timeoutText = digits
                    digits.toIntOrNull()?.let { onUpdateTimeout(it) }
                },
                label = { Text(str(R.string.settings_timeout_label)) },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                modifier = Modifier.fillMaxWidth()
            )

            OutlinedTextField(
                value = pathText,
                onValueChange = {
                    pathText = it
                    onUpdateTracePath(it)
                },
                label = { Text(str(R.string.settings_trace_path_label)) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )

            OutlinedButton(
                onClick = onRestoreCidrs,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
            ) {
                Text(str(R.string.settings_reset_cidrs))
            }

            OutlinedButton(
                onClick = onClearHistory,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
            ) {
                Text(str(R.string.settings_clear_history), color = MaterialTheme.colorScheme.error)
            }
        }
    }
}
