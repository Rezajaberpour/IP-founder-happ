package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Radar
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.outlined.StarOutline
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.network.ProbeResult
import com.example.ui.theme.AmberLatency
import com.example.ui.theme.AmberMuted
import com.example.ui.theme.CoralBlocked
import com.example.ui.theme.CoralMuted
import com.example.ui.theme.CyanElectric
import com.example.ui.theme.CyanMuted
import com.example.ui.theme.EmeraldMuted
import com.example.ui.theme.EmeraldSignal
import com.example.ui.theme.MonoLabelStyle
import com.example.ui.theme.MonoSmallStyle
import com.example.ui.theme.ObsidianSurfaceVariant
import com.example.ui.theme.SlateBorder
import com.example.ui.theme.VioletProtocol
import com.example.ui.theme.str

@Composable
fun LatencyBadge(ms: Int?, modifier: Modifier = Modifier) {
    val (bg, fg, label) = when {
        ms == null -> Triple(ObsidianSurfaceVariant, MaterialTheme.colorScheme.onSurfaceVariant, "-- ms")
        ms < 0 || ms >= 9000 -> Triple(CoralMuted, CoralBlocked, "FAIL")
        ms <= 190 -> Triple(EmeraldMuted, EmeraldSignal, "${ms}ms")
        ms <= 380 -> Triple(AmberMuted, AmberLatency, "${ms}ms")
        else -> Triple(CoralMuted, CoralBlocked, "${ms}ms")
    }
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(8.dp))
            .background(bg)
            .padding(horizontal = 8.dp, vertical = 4.dp)
    ) {
        Text(
            text = label,
            style = MonoSmallStyle,
            fontWeight = FontWeight.Bold,
            color = fg
        )
    }
}

@Composable
fun TagBadge(
    text: String,
    containerColor: Color = CyanMuted,
    contentColor: Color = CyanElectric,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(8.dp))
            .background(containerColor)
            .padding(horizontal = 8.dp, vertical = 4.dp)
    ) {
        Text(
            text = text,
            style = MonoSmallStyle,
            fontWeight = FontWeight.Bold,
            color = contentColor,
            maxLines = 1
        )
    }
}

@Composable
fun ProtocolBadge(protocol: String, modifier: Modifier = Modifier) {
    val (bg, fg) = when (protocol.uppercase()) {
        "VLESS" -> CyanMuted to CyanElectric
        "VMESS" -> VioletProtocol.copy(alpha = 0.2f) to VioletProtocol
        "TROJAN" -> EmeraldMuted to EmeraldSignal
        "HY2", "HYSTERIA2" -> CoralMuted to CoralBlocked
        "TUIC" -> CyanMuted to EmeraldSignal
        else -> AmberMuted to AmberLatency
    }
    TagBadge(text = protocol.uppercase(), containerColor = bg, contentColor = fg, modifier = modifier)
}

@Composable
fun TelemetryStatCard(
    label: String,
    value: String,
    accentColor: Color = CyanElectric,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 2.dp
    ) {
        Column(
            modifier = Modifier
                .border(1.dp, SlateBorder.copy(alpha = 0.7f), RoundedCornerShape(14.dp))
                .padding(horizontal = 12.dp, vertical = 10.dp)
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = value,
                style = MonoLabelStyle,
                fontWeight = FontWeight.Bold,
                color = accentColor,
                maxLines = 1
            )
        }
    }
}

@Composable
fun CleanIpResultCard(
    probe: ProbeResult,
    isStarred: Boolean,
    onCopy: () -> Unit,
    onStar: () -> Unit,
    onInjectHapp: () -> Unit,
    onInspect: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .testTag("clean_ip_card_${probe.ip}"),
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 2.dp
    ) {
        Column(
            modifier = Modifier
                .border(1.dp, SlateBorder.copy(alpha = 0.8f), RoundedCornerShape(16.dp))
                .padding(horizontal = 14.dp, vertical = 12.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = "${probe.ip}:${probe.port}",
                            style = MonoLabelStyle,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        if (probe.colo.isNotBlank() && probe.colo != "-") {
                            TagBadge(text = probe.colo)
                        }
                    }
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = buildString {
                            append(probe.provider)
                            append(" • TCP ")
                            append(probe.tcpPingMs)
                            append("ms")
                            if (probe.jitterMs > 0) {
                                append(" • ±")
                                append(probe.jitterMs)
                                append("ms")
                            }
                            append(" • Loss ")
                            append(probe.lossPercent)
                            append("%")
                            if (probe.downloadKbps > 0) {
                                append(" • ")
                                append(probe.downloadKbps)
                                append(" KB/s")
                            }
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                Spacer(modifier = Modifier.width(8.dp))
                LatencyBadge(ms = probe.tlsPingMs)
            }

            Spacer(modifier = Modifier.height(8.dp))

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.End,
                modifier = Modifier.fillMaxWidth()
            ) {
                IconButton(
                    onClick = onInspect,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("inspect_ip_${probe.ip}")
                ) {
                    Icon(
                        imageVector = Icons.Filled.Radar,
                        contentDescription = str(R.string.nav_inspector),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(20.dp)
                    )
                }
                IconButton(
                    onClick = onStar,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("star_ip_${probe.ip}")
                ) {
                    Icon(
                        imageVector = if (isStarred) Icons.Filled.Star else Icons.Outlined.StarOutline,
                        contentDescription = str(R.string.action_save),
                        tint = if (isStarred) AmberLatency else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(20.dp)
                    )
                }
                IconButton(
                    onClick = onCopy,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("copy_ip_${probe.ip}")
                ) {
                    Icon(
                        imageVector = Icons.Filled.ContentCopy,
                        contentDescription = str(R.string.action_copy),
                        tint = CyanElectric,
                        modifier = Modifier.size(20.dp)
                    )
                }
                Spacer(modifier = Modifier.width(4.dp))
                Surface(
                    onClick = onInjectHapp,
                    shape = RoundedCornerShape(10.dp),
                    color = EmeraldMuted,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("inject_ip_${probe.ip}")
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Bolt,
                            contentDescription = null,
                            tint = EmeraldSignal,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = str(R.string.scanner_inject_happ),
                            style = MaterialTheme.typography.labelMedium,
                            color = EmeraldSignal,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }
        }
    }
}
