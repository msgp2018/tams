package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CallEnd
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Dialpad
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.MicOff
import androidx.compose.material.icons.rounded.VolumeUp
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.presets.IranPhoneHelper
import com.example.ui.ActiveCallUiState
import com.example.ui.CallPhase
import com.example.ui.components.LiveAudioLevelBars
import com.example.ui.theme.AlertCrimson
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.ObsidianBg
import com.example.ui.theme.SignalEmerald
import com.example.ui.theme.StealthAmber

@Composable
fun InCallOverlay(
    callState: ActiveCallUiState,
    audioLevel: Float,
    signalLogs: List<String>,
    onToggleMute: () -> Unit,
    onToggleSpeaker: () -> Unit,
    onSendDtmf: (Char) -> Unit,
    onHangup: () -> Unit
) {
    BackHandler { onHangup() }

    var showDtmf by remember { mutableStateOf(false) }
    var showLogs by remember { mutableStateOf(false) }
    var logCopied by remember { mutableStateOf(false) }
    val clipboard = LocalClipboardManager.current

    LaunchedEffect(callState.phase) {
        if (callState.phase is CallPhase.Ended && callState.phase.isError) {
            showLogs = true
        }
    }

    val pulse = rememberInfiniteTransition(label = "call_pulse")
    val pulseScale by pulse.animateFloat(
        initialValue = 1f,
        targetValue = 1.16f,
        animationSpec = infiniteRepeatable(tween(1100), RepeatMode.Reverse),
        label = "pulse_scale"
    )

    val phaseText: String
    val accentColor: Color
    when (val p = callState.phase) {
        is CallPhase.Dialing -> {
            phaseText = p.statusText
            accentColor = StealthAmber
        }
        is CallPhase.Ringing -> {
            phaseText = p.statusText
            accentColor = StealthAmber
        }
        is CallPhase.Connected -> {
            phaseText = "متصل • ${p.codecLabel}"
            accentColor = SignalEmerald
        }
        is CallPhase.EchoTest -> {
            phaseText = p.statusText
            accentColor = SignalEmerald
        }
        is CallPhase.Ended -> {
            phaseText = p.reason
            accentColor = if (p.isError) AlertCrimson else Color(0xFF94A3B8)
        }
        CallPhase.Idle -> {
            phaseText = ""
            accentColor = SignalEmerald
        }
    }

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    colors = listOf(Color(0xFF0A1412), ObsidianBg, Color(0xFF0D1117))
                )
            )
            .safeDrawingPadding()
    ) {
        val compact = maxHeight < 700.dp
        val emblemSize = if (compact) 68.dp else 90.dp
        val pulseOuterSize = if (compact) 94.dp else 120.dp
        val emblemIconSize = if (compact) 30.dp else 38.dp
        val hangupSize = if (compact) 62.dp else 70.dp
        val vertPad = if (compact) 12.dp else 18.dp
        val needsScroll = compact && (showDtmf || showLogs)

        Column(
            modifier = Modifier
                .fillMaxSize()
                .then(if (needsScroll) Modifier.verticalScroll(rememberScrollState()) else Modifier)
                .padding(horizontal = 24.dp, vertical = vertPad),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // Top Private Shield Badge
            Surface(
                shape = RoundedCornerShape(50),
                color = if (callState.isPrivate) StealthAmber.copy(alpha = 0.16f) else Color.White.copy(alpha = 0.08f)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = if (callState.isEchoTest) Icons.Rounded.GraphicEq else Icons.Rounded.Lock,
                        contentDescription = null,
                        tint = if (callState.isPrivate) StealthAmber else Color(0xFFCBD5E1),
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = if (callState.isEchoTest) {
                            "آزمایش محلی • G.711 Loopback"
                        } else if (callState.isPrivate) {
                            "Private Number • Privacy: id"
                        } else {
                            "شناسه عادی"
                        },
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = if (callState.isPrivate) StealthAmber else Color(0xFFE2E8F0)
                    )
                }
            }

            Spacer(modifier = Modifier.height(if (compact) 14.dp else 28.dp))

            // Pulsing emblem
            Box(contentAlignment = Alignment.Center) {
                if (callState.phase !is CallPhase.Ended) {
                    Box(
                        modifier = Modifier
                            .size(pulseOuterSize)
                            .scale(pulseScale)
                            .clip(CircleShape)
                            .background(accentColor.copy(alpha = 0.12f))
                    )
                }
                Box(
                    modifier = Modifier
                        .size(emblemSize)
                        .clip(CircleShape)
                        .background(accentColor.copy(alpha = 0.22f))
                        .border(1.5.dp, accentColor.copy(alpha = 0.65f), CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = if (callState.isEchoTest) Icons.Rounded.GraphicEq else Icons.Rounded.Lock,
                        contentDescription = null,
                        tint = accentColor,
                        modifier = Modifier.size(emblemIconSize)
                    )
                }
            }

            Spacer(modifier = Modifier.height(if (compact) 12.dp else 20.dp))

            if (callState.contactName.isNotBlank()) {
                Text(
                    text = callState.contactName,
                    style = MaterialTheme.typography.headlineSmall,
                    color = Color(0xFFF8FAFC),
                    textAlign = TextAlign.Center
                )
                Spacer(modifier = Modifier.height(4.dp))
            }

            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                Text(
                    text = callState.number,
                    style = MaterialTheme.typography.displayLarge.copy(
                        fontSize = if (callState.number.length > 14) 22.sp else 28.sp,
                        fontFamily = JetBrainsMonoFontFamily
                    ),
                    color = Color(0xFFF1F5F9),
                    textAlign = TextAlign.Center
                )
            }

            if (callState.carrierLabel.isNotBlank()) {
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = callState.carrierLabel,
                    style = MaterialTheme.typography.bodySmall,
                    color = Color(0xFF94A3B8)
                )
            }

            Spacer(modifier = Modifier.height(14.dp))

            Text(
                text = phaseText,
                style = MaterialTheme.typography.titleMedium,
                color = accentColor,
                textAlign = TextAlign.Center
            )

            Spacer(modifier = Modifier.height(8.dp))

            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                Text(
                    text = IranPhoneHelper.formatDuration(callState.durationSeconds),
                    style = MaterialTheme.typography.titleLarge.copy(
                        fontFamily = JetBrainsMonoFontFamily,
                        fontWeight = FontWeight.Medium
                    ),
                    color = Color(0xFFE2E8F0)
                )
            }

            Spacer(modifier = Modifier.height(if (compact) 10.dp else 18.dp))

            // Real RMS audio waveform visualizer
            LiveAudioLevelBars(
                level = if (callState.isMuted) 0f else audioLevel,
                barCount = 22,
                maxHeight = if (compact) 30.dp else 40.dp,
                activeColor = accentColor
            )

            Spacer(modifier = Modifier.height(if (compact) 10.dp else 14.dp))

            // Collapsible SIP signaling console
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .clickable { showLogs = !showLogs },
                color = Color.White.copy(alpha = 0.06f),
                shape = RoundedCornerShape(16.dp)
            ) {
                Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "گزارش لحظه‌ای سیگنال SIP (${signalLogs.size})",
                            style = MaterialTheme.typography.labelMedium,
                            color = Color(0xFFCBD5E1)
                        )
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            if (signalLogs.isNotEmpty()) {
                                Row(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(Color.White.copy(alpha = 0.08f))
                                        .clickable {
                                            clipboard.setText(AnnotatedString(signalLogs.joinToString("\n")))
                                            logCopied = true
                                        }
                                        .padding(horizontal = 8.dp, vertical = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.ContentCopy,
                                        contentDescription = "کپی گزارش SIP",
                                        tint = if (logCopied) SignalEmerald else Color(0xFFCBD5E1),
                                        modifier = Modifier.size(13.dp)
                                    )
                                    Text(
                                        text = if (logCopied) "کپی شد" else "کپی",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = if (logCopied) SignalEmerald else Color(0xFFCBD5E1)
                                    )
                                }
                            }
                            Icon(
                                imageVector = if (showLogs) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                                contentDescription = null,
                                tint = Color(0xFFCBD5E1),
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                    AnimatedVisibility(visible = showLogs) {
                        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                            LazyColumn(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(100.dp)
                                    .padding(top = 8.dp),
                                verticalArrangement = Arrangement.spacedBy(3.dp)
                            ) {
                                items(signalLogs.takeLast(12).reversed()) { line ->
                                    Text(
                                        text = line,
                                        style = MaterialTheme.typography.labelSmall.copy(
                                            fontFamily = JetBrainsMonoFontFamily,
                                            fontSize = 10.sp
                                        ),
                                        color = Color(0xFF94A3B8)
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Optional In-call DTMF Keypad
            AnimatedVisibility(visible = showDtmf) {
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                    Column(
                        modifier = Modifier.padding(top = 14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        listOf(
                            listOf('1', '2', '3'),
                            listOf('4', '5', '6'),
                            listOf('7', '8', '9'),
                            listOf('*', '0', '#')
                        ).forEach { row ->
                            Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                                row.forEach { d ->
                                    Box(
                                        modifier = Modifier
                                            .size(52.dp)
                                            .clip(CircleShape)
                                            .background(Color.White.copy(alpha = 0.1f))
                                            .clickable { onSendDtmf(d) },
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(
                                            text = d.toString(),
                                            style = MaterialTheme.typography.titleMedium.copy(
                                                fontFamily = JetBrainsMonoFontFamily
                                            ),
                                            color = Color.White
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            if (needsScroll) {
                Spacer(modifier = Modifier.height(14.dp))
            } else {
                Spacer(modifier = Modifier.weight(1f))
            }

            // Controls row
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically
            ) {
                InCallControlCircle(
                    icon = if (callState.isMuted) Icons.Rounded.MicOff else Icons.Rounded.Mic,
                    label = "بی‌صدا",
                    active = callState.isMuted,
                    onClick = onToggleMute,
                    tag = "incall_mute_button"
                )
                InCallControlCircle(
                    icon = Icons.Rounded.Dialpad,
                    label = "صفحه‌کلید",
                    active = showDtmf,
                    onClick = { showDtmf = !showDtmf },
                    tag = "incall_dtmf_button"
                )
                InCallControlCircle(
                    icon = Icons.Rounded.VolumeUp,
                    label = "بلندگو",
                    active = callState.isSpeakerOn,
                    onClick = onToggleSpeaker,
                    tag = "incall_speaker_button"
                )
            }

            Spacer(modifier = Modifier.height(if (compact) 14.dp else 22.dp))

            // Hang-up button
            Surface(
                modifier = Modifier
                    .size(hangupSize)
                    .clip(CircleShape)
                    .clickable(onClick = onHangup)
                    .testTag("incall_hangup_button"),
                color = AlertCrimson,
                shadowElevation = 8.dp,
                shape = CircleShape
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Rounded.CallEnd,
                        contentDescription = "قطع تماس",
                        tint = Color.White,
                        modifier = Modifier.size(if (compact) 28.dp else 32.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.height(10.dp))
            Text(
                text = if (callState.phase is CallPhase.Ended) "بستن" else "قطع تماس",
                style = MaterialTheme.typography.labelMedium,
                color = Color(0xFFCBD5E1)
            )
            Spacer(modifier = Modifier.height(8.dp))
        }
    }
}

@Composable
private fun InCallControlCircle(
    icon: ImageVector,
    label: String,
    active: Boolean,
    onClick: () -> Unit,
    tag: String
) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
            modifier = Modifier
                .size(58.dp)
                .clip(CircleShape)
                .background(
                    if (active) SignalEmerald else Color.White.copy(alpha = 0.1f)
                )
                .clickable(onClick = onClick)
                .testTag(tag),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = if (active) ObsidianBg else Color.White,
                modifier = Modifier.size(24.dp)
            )
        }
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = Color(0xFFCBD5E1)
        )
    }
}
