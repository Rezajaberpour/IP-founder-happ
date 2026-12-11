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
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AdminPanelSettings
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.DataUsage
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.Translate
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.access.AccessCodeCodec
import com.example.data.prefs.AccessQuotaState
import com.example.ui.theme.AbyssBackground
import com.example.ui.theme.AmberLatency
import com.example.ui.theme.CoralBlocked
import com.example.ui.theme.CoralMuted
import com.example.ui.theme.CyanElectric
import com.example.ui.theme.CyanMuted
import com.example.ui.theme.EmeraldMuted
import com.example.ui.theme.EmeraldSignal
import com.example.ui.theme.MonoLabelStyle
import com.example.ui.theme.MonoSmallStyle
import com.example.ui.theme.ObsidianSurface
import com.example.ui.theme.ObsidianSurfaceVariant
import com.example.ui.theme.SlateBorder
import com.example.ui.theme.str
import kotlinx.coroutines.launch

@Composable
fun ActivationScreen(
    accessQuota: AccessQuotaState,
    onRedeemCode: suspend (String) -> String?,
    onIssueAdminCode: (pin: String, quotaMb: Int, autoActivate: Boolean, onGenerated: (String) -> Unit) -> Unit,
    onToggleLanguage: () -> Unit,
    onShowMessage: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val clipboard = LocalClipboardManager.current
    val scope = rememberCoroutineScope()
    var codeInput by remember { mutableStateOf("") }
    var errorText by remember { mutableStateOf<String?>(null) }
    var showAdminDialog by remember { mutableStateOf(false) }

    val isExhausted = accessQuota.deactivationReason == AccessQuotaState.REASON_QUOTA_EXHAUSTED
    val accentColor = if (isExhausted) CoralBlocked else CyanElectric

    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .fillMaxSize()
            .background(AbyssBackground)
            .drawBehind {
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(accentColor.copy(alpha = 0.14f), AbyssBackground.copy(alpha = 0f)),
                        center = Offset(size.width * 0.5f, size.height * 0.2f),
                        radius = size.maxDimension * 0.65f
                    )
                )
            }
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .padding(horizontal = 20.dp, vertical = 16.dp)
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(16.dp),
            modifier = Modifier
                .widthIn(max = 520.dp)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
        ) {
            Row(
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = str(R.string.app_name),
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onBackground
                )

                Surface(
                    onClick = onToggleLanguage,
                    shape = RoundedCornerShape(10.dp),
                    color = CyanMuted,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("lock_language_toggle_button")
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

            Surface(
                shape = RoundedCornerShape(22.dp),
                color = ObsidianSurface,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier
                        .border(1.dp, accentColor.copy(alpha = 0.5f), RoundedCornerShape(22.dp))
                        .padding(20.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .size(48.dp)
                                .background(
                                    if (isExhausted) CoralMuted else CyanMuted,
                                    RoundedCornerShape(14.dp)
                                )
                        ) {
                            Icon(
                                imageVector = if (isExhausted) Icons.Filled.WarningAmber else Icons.Filled.Lock,
                                contentDescription = null,
                                tint = accentColor,
                                modifier = Modifier.size(26.dp)
                            )
                        }
                        Spacer(modifier = Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = if (isExhausted) {
                                    str(R.string.access_title_exhausted)
                                } else {
                                    str(R.string.access_title_locked)
                                },
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = accentColor
                            )
                            if (accessQuota.activeCodeMask.isNotBlank()) {
                                Text(
                                    text = str(R.string.access_active_code_label, accessQuota.activeCodeMask),
                                    style = MonoSmallStyle,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }

                    Text(
                        text = if (isExhausted) {
                            str(
                                R.string.access_subtitle_exhausted,
                                AccessCodeCodec.formatBytes(accessQuota.quotaLimitBytes)
                            )
                        } else {
                            str(R.string.access_subtitle_locked)
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    if (accessQuota.quotaLimitBytes > 0L) {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = ObsidianSurfaceVariant,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                                modifier = Modifier.padding(12.dp)
                            ) {
                                Row(
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text(
                                        text = str(
                                            R.string.quota_banner_label,
                                            AccessCodeCodec.formatBytes(accessQuota.effectiveUsedBytes),
                                            AccessCodeCodec.formatBytes(accessQuota.quotaLimitBytes)
                                        ),
                                        style = MonoSmallStyle,
                                        color = accentColor
                                    )
                                    Text(
                                        text = str(
                                            R.string.quota_remaining_label,
                                            AccessCodeCodec.formatBytes(accessQuota.remainingBytes)
                                        ),
                                        style = MonoSmallStyle,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                LinearProgressIndicator(
                                    progress = { accessQuota.progressFraction },
                                    color = accentColor,
                                    trackColor = SlateBorder,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(6.dp)
                                )
                            }
                        }
                    }

                    OutlinedTextField(
                        value = codeInput,
                        onValueChange = {
                            codeInput = it.uppercase()
                            errorText = null
                        },
                        label = { Text(str(R.string.access_code_label)) },
                        placeholder = { Text(str(R.string.access_code_hint), style = MonoSmallStyle) },
                        singleLine = true,
                        textStyle = MonoLabelStyle,
                        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Characters),
                        trailingIcon = {
                            IconButton(
                                onClick = {
                                    val clip = clipboard.getText()?.text?.trim().orEmpty()
                                    if (clip.isNotBlank()) {
                                        codeInput = clip.uppercase()
                                        errorText = null
                                    }
                                },
                                modifier = Modifier.minimumInteractiveComponentSize()
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.ContentPaste,
                                    contentDescription = str(R.string.access_paste_btn),
                                    tint = CyanElectric
                                )
                            }
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("otp_code_input")
                    )

                    AnimatedVisibility(visible = errorText != null) {
                        Text(
                            text = errorText.orEmpty(),
                            style = MaterialTheme.typography.bodySmall,
                            color = CoralBlocked,
                            fontWeight = FontWeight.Medium
                        )
                    }

                    Button(
                        onClick = {
                            scope.launch {
                                val err = onRedeemCode(codeInput)
                                if (err != null) {
                                    errorText = err
                                } else {
                                    codeInput = ""
                                    errorText = null
                                }
                            }
                        },
                        enabled = codeInput.isNotBlank(),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = CyanElectric,
                            contentColor = MaterialTheme.colorScheme.onPrimary
                        ),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(50.dp)
                            .testTag("activate_code_button")
                    ) {
                        Icon(Icons.Filled.LockOpen, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(str(R.string.access_activate_btn), fontWeight = FontWeight.Bold)
                    }

                    OutlinedButton(
                        onClick = { showAdminDialog = true },
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("open_admin_issuer_button")
                    ) {
                        Icon(Icons.Filled.AdminPanelSettings, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(str(R.string.access_admin_issuer_btn))
                    }
                }
            }
        }
    }

    if (showAdminDialog) {
        AdminCodeIssuerDialog(
            onDismiss = { showAdminDialog = false },
            onIssueCode = { pin, quotaMb, autoActivate, onGenerated ->
                onIssueAdminCode(pin, quotaMb, autoActivate) { code ->
                    onGenerated(code)
                    if (autoActivate) {
                        showAdminDialog = false
                    }
                }
            },
            onCopyCode = { code ->
                clipboard.setText(AnnotatedString(code))
                codeInput = code
                onShowMessage(code)
            }
        )
    }
}

@Composable
fun QuotaStatusBanner(
    accessQuota: AccessQuotaState,
    onLockApp: () -> Unit,
    modifier: Modifier = Modifier
) {
    val barColor = when {
        accessQuota.progressFraction >= 0.9f -> CoralBlocked
        accessQuota.progressFraction >= 0.7f -> AmberLatency
        else -> CyanElectric
    }

    Surface(
        color = ObsidianSurfaceVariant,
        modifier = modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 6.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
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
                    Icon(
                        imageVector = Icons.Filled.DataUsage,
                        contentDescription = null,
                        tint = barColor,
                        modifier = Modifier.size(15.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = str(
                            R.string.quota_banner_label,
                            AccessCodeCodec.formatBytes(accessQuota.effectiveUsedBytes),
                            AccessCodeCodec.formatBytes(accessQuota.quotaLimitBytes)
                        ),
                        style = MonoSmallStyle,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                Text(
                    text = str(
                        R.string.quota_remaining_label,
                        AccessCodeCodec.formatBytes(accessQuota.remainingBytes)
                    ),
                    style = MonoSmallStyle,
                    color = barColor,
                    maxLines = 1
                )

                IconButton(
                    onClick = onLockApp,
                    modifier = Modifier
                        .size(32.dp)
                        .testTag("lock_app_button")
                ) {
                    Icon(
                        imageVector = Icons.Filled.Lock,
                        contentDescription = str(R.string.quota_lock_btn),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(15.dp)
                    )
                }
            }

            LinearProgressIndicator(
                progress = { accessQuota.progressFraction },
                color = barColor,
                trackColor = SlateBorder,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(4.dp)
            )
        }
    }
}

@Composable
fun AccessQuotaSettingsCard(
    accessQuota: AccessQuotaState,
    onIssueAdminCode: (pin: String, quotaMb: Int, autoActivate: Boolean, onGenerated: (String) -> Unit) -> Unit,
    onAdjustQuotaMb: (pin: String, newQuotaMb: Int) -> Boolean,
    onUpdateAdminPin: (currentPin: String, newPin: String) -> Boolean,
    onLockApp: () -> Unit,
    onShowMessage: (String) -> Unit
) {
    val clipboard = LocalClipboardManager.current
    var showIssuerDialog by remember { mutableStateOf(false) }
    var pinForQuota by remember { mutableStateOf("") }
    var customQuotaMbText by remember(accessQuota.quotaLimitBytes) {
        mutableStateOf(((accessQuota.quotaLimitBytes / (1024L * 1024L)).coerceAtLeast(1L)).toString())
    }
    var newPinText by remember { mutableStateOf("") }

    val barColor = when {
        accessQuota.progressFraction >= 0.9f -> CoralBlocked
        accessQuota.progressFraction >= 0.7f -> AmberLatency
        else -> EmeraldSignal
    }
    val copiedMsg = str(R.string.action_copied)

    Surface(
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surface,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .border(1.dp, SlateBorder, RoundedCornerShape(20.dp))
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                text = str(R.string.access_settings_card_title),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = CyanElectric
            )

            Text(
                text = str(R.string.access_active_code_label, accessQuota.activeCodeMask.ifBlank { "-" }),
                style = MonoSmallStyle,
                color = EmeraldSignal
            )

            Text(
                text = str(
                    R.string.quota_banner_label,
                    AccessCodeCodec.formatBytes(accessQuota.effectiveUsedBytes),
                    AccessCodeCodec.formatBytes(accessQuota.quotaLimitBytes)
                ) + " • " + str(R.string.access_used_codes_count, accessQuota.usedCodeCount),
                style = MonoSmallStyle,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            LinearProgressIndicator(
                progress = { accessQuota.progressFraction },
                color = barColor,
                trackColor = SlateBorder,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(6.dp)
            )

            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Button(
                    onClick = { showIssuerDialog = true },
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 0.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = EmeraldMuted,
                        contentColor = EmeraldSignal
                    ),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .weight(1f)
                        .height(46.dp)
                        .testTag("settings_issue_code_button")
                ) {
                    Icon(Icons.Filled.AdminPanelSettings, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = str(R.string.access_admin_issuer_btn),
                        style = MaterialTheme.typography.labelMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                OutlinedButton(
                    onClick = onLockApp,
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 0.dp),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .height(46.dp)
                        .testTag("settings_lock_app_button")
                ) {
                    Icon(Icons.Filled.Lock, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = str(R.string.quota_lock_btn),
                        style = MaterialTheme.typography.labelMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            OutlinedTextField(
                value = pinForQuota,
                onValueChange = { pinForQuota = it.filter { ch -> ch.isDigit() } },
                label = { Text(str(R.string.access_admin_pin_label)) },
                singleLine = true,
                visualTransformation = PasswordVisualTransformation(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                modifier = Modifier.fillMaxWidth()
            )

            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
            ) {
                OutlinedTextField(
                    value = customQuotaMbText,
                    onValueChange = { customQuotaMbText = it.filter { ch -> ch.isDigit() } },
                    label = { Text(str(R.string.access_admin_quota_mb_label)) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.weight(1f)
                )
                OutlinedButton(
                    onClick = {
                        val mb = customQuotaMbText.toIntOrNull()?.coerceAtLeast(1) ?: 10
                        onAdjustQuotaMb(pinForQuota, mb)
                    },
                    enabled = pinForQuota.isNotBlank() && customQuotaMbText.isNotBlank(),
                    modifier = Modifier.height(52.dp)
                ) {
                    Text(str(R.string.action_apply))
                }
            }

            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
            ) {
                OutlinedTextField(
                    value = newPinText,
                    onValueChange = { newPinText = it.filter { ch -> ch.isDigit() } },
                    label = { Text(str(R.string.access_new_pin_label)) },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                    modifier = Modifier.weight(1f)
                )
                OutlinedButton(
                    onClick = {
                        if (onUpdateAdminPin(pinForQuota, newPinText)) {
                            pinForQuota = newPinText
                            newPinText = ""
                        }
                    },
                    enabled = pinForQuota.isNotBlank() && newPinText.length >= 4,
                    modifier = Modifier.height(52.dp)
                ) {
                    Text(str(R.string.access_save_pin_btn))
                }
            }
        }
    }

    if (showIssuerDialog) {
        AdminCodeIssuerDialog(
            onDismiss = { showIssuerDialog = false },
            onIssueCode = { pin, quotaMb, autoActivate, onGenerated ->
                onIssueAdminCode(pin, quotaMb, autoActivate) { code ->
                    onGenerated(code)
                    if (autoActivate) {
                        showIssuerDialog = false
                    }
                }
            },
            onCopyCode = { code ->
                clipboard.setText(AnnotatedString(code))
                onShowMessage("$copiedMsg: $code")
            }
        )
    }
}

@Composable
private fun AdminCodeIssuerDialog(
    onDismiss: () -> Unit,
    onIssueCode: (pin: String, quotaMb: Int, autoActivate: Boolean, onGenerated: (String) -> Unit) -> Unit,
    onCopyCode: (String) -> Unit
) {
    var pinInput by remember { mutableStateOf("") }
    var quotaMbInput by remember { mutableStateOf("50") }
    var generatedCode by remember { mutableStateOf<String?>(null) }

    val presetMbs = listOf(1, 5, 10, 50, 100, 500, 1024)

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(str(R.string.access_admin_issuer_btn)) },
        text = {
            Column(
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                OutlinedTextField(
                    value = pinInput,
                    onValueChange = { pinInput = it.filter { ch -> ch.isDigit() } },
                    label = { Text(str(R.string.access_admin_pin_label)) },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("admin_pin_input")
                )

                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                ) {
                    presetMbs.forEach { mb ->
                        val label = if (mb >= 1024) "${mb / 1024} GB" else "$mb MB"
                        FilterChip(
                            selected = quotaMbInput == mb.toString(),
                            onClick = { quotaMbInput = mb.toString() },
                            label = { Text(label, style = MaterialTheme.typography.labelSmall) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = CyanMuted,
                                selectedLabelColor = CyanElectric
                            )
                        )
                    }
                }

                OutlinedTextField(
                    value = quotaMbInput,
                    onValueChange = { quotaMbInput = it.filter { ch -> ch.isDigit() } },
                    label = { Text(str(R.string.access_admin_quota_mb_label)) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("admin_quota_mb_input")
                )

                generatedCode?.let { code ->
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = ObsidianSurfaceVariant,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = str(R.string.access_admin_generated_code),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Text(
                                    text = code,
                                    style = MonoLabelStyle,
                                    color = EmeraldSignal,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                            IconButton(onClick = { onCopyCode(code) }) {
                                Icon(
                                    imageVector = Icons.Filled.ContentCopy,
                                    contentDescription = str(R.string.action_copy),
                                    tint = CyanElectric
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val mb = quotaMbInput.toIntOrNull()?.coerceIn(1, 999_000) ?: 50
                    onIssueCode(pinInput, mb, true) { code ->
                        generatedCode = code
                    }
                },
                enabled = pinInput.isNotBlank(),
                modifier = Modifier.testTag("admin_generate_activate_button")
            ) {
                Text(str(R.string.access_admin_generate_apply))
            }
        },
        dismissButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                TextButton(
                    onClick = {
                        val mb = quotaMbInput.toIntOrNull()?.coerceIn(1, 999_000) ?: 50
                        onIssueCode(pinInput, mb, false) { code ->
                            generatedCode = code
                            onCopyCode(code)
                        }
                    },
                    enabled = pinInput.isNotBlank()
                ) {
                    Text(str(R.string.access_admin_generate_copy))
                }
                TextButton(onClick = onDismiss) {
                    Text(str(R.string.action_cancel))
                }
            }
        }
    )
}
