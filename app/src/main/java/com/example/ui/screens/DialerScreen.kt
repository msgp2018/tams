package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Backspace
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.HelpOutline
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.LightMode
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.local.SipAccountEntity
import com.example.data.presets.CountryCode
import com.example.data.presets.IranPhoneHelper
import com.example.data.presets.SipPresets
import com.example.telecom.SipRegistrationState
import com.example.ui.components.PrivateCallerIdChip
import com.example.ui.components.SipStatusPill
import com.example.ui.theme.JetBrainsMonoFontFamily

@OptIn(ExperimentalFoundationApi::class, ExperimentalMaterial3Api::class)
@Composable
fun DialerScreen(
    dialedNumber: String,
    selectedCountry: CountryCode,
    privateEnabled: Boolean,
    activeAccount: SipAccountEntity?,
    regState: SipRegistrationState,
    darkTheme: Boolean,
    onToggleTheme: () -> Unit,
    onStatusClick: () -> Unit,
    onTogglePrivate: () -> Unit,
    onCountrySelect: (CountryCode) -> Unit,
    onDigitPress: (String) -> Unit,
    onBackspace: () -> Unit,
    onClear: () -> Unit,
    onSetNumber: (String) -> Unit,
    onCallClick: () -> Unit,
    onEchoTestClick: () -> Unit,
    onOpenAccounts: () -> Unit,
    onOpenGuide: () -> Unit,
    modifier: Modifier = Modifier
) {
    val haptic = LocalHapticFeedback.current
    val clipboard = LocalClipboardManager.current
    var showCountryMenu by remember { mutableStateOf(false) }
    var showNoAccountDialog by remember { mutableStateOf(false) }

    val formattedDisplay = remember(dialedNumber) {
        if (dialedNumber.isEmpty()) "" else IranPhoneHelper.formatForDisplay(dialedNumber)
    }
    val carrierLabel = remember(dialedNumber) {
        if (dialedNumber.length >= 3) IranPhoneHelper.detectCarrierOrCity(dialedNumber) else null
    }

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    colors = listOf(
                        MaterialTheme.colorScheme.background,
                        MaterialTheme.colorScheme.surfaceContainerLowest
                    )
                )
            ),
        contentAlignment = Alignment.Center
    ) {
        // Dynamically compute sizes so the entire dialer fits cleanly on ONE screen with zero scrolling
        val compactHeight = maxHeight < 680.dp
        val outerVertPad = if (compactHeight) 6.dp else 10.dp
        val sectionGap = if (compactHeight) 6.dp else 8.dp
        val keypadGap = if (compactHeight) 7.dp else 10.dp
        val reservedChrome = if (compactHeight) 356.dp else 396.dp
        val maxKeyFromHeight = (maxHeight - reservedChrome) / 4f
        val maxKeyFromWidth = (maxWidth - 88.dp) / 3f
        val keySize = minOf(maxKeyFromHeight, maxKeyFromWidth, 74.dp).coerceAtLeast(48.dp)
        val callBtnSize = (keySize * 0.94f).coerceIn(54.dp, 70.dp)
        val sideBtnSize = (keySize * 0.72f).coerceIn(48.dp, 54.dp)
        val displayCardVertPad = if (compactHeight) 8.dp else 12.dp
        val displayFontSp = if (compactHeight) 24.sp else 28.sp
        val keyFontSp = if (keySize < 60.dp) 21.sp else 25.sp

        Column(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 500.dp)
                .padding(horizontal = 16.dp, vertical = outerVertPad),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            // Top Section: Status Pill + Theme + Private Badge
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    SipStatusPill(
                        regState = regState,
                        activeServerLabel = activeAccount?.serverHost,
                        onClick = onStatusClick,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    IconButton(
                        onClick = onToggleTheme,
                        modifier = Modifier.testTag("theme_toggle_button")
                    ) {
                        Icon(
                            imageVector = if (darkTheme) Icons.Rounded.LightMode else Icons.Rounded.DarkMode,
                            contentDescription = "تغییر پوسته روشن یا تیره",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                Spacer(modifier = Modifier.height(sectionGap))

                PrivateCallerIdChip(
                    enabled = privateEnabled,
                    headerSummary = activeAccount?.privacyModeEnum()?.headerSummary ?: "Privacy: id",
                    onToggle = {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onTogglePrivate()
                    }
                )
            }

            // Middle Section: Number Display Card
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(22.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                tonalElevation = 1.dp
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = displayCardVertPad),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box {
                            Row(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(MaterialTheme.colorScheme.surfaceContainer)
                                    .clickable { showCountryMenu = true }
                                    .padding(horizontal = 10.dp, vertical = 5.dp)
                                    .testTag("country_code_picker"),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Public,
                                    contentDescription = null,
                                    modifier = Modifier.size(14.dp),
                                    tint = MaterialTheme.colorScheme.primary
                                )
                                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                                    Text(
                                        text = "${selectedCountry.iso} ${selectedCountry.code}",
                                        style = MaterialTheme.typography.labelMedium.copy(
                                            fontFamily = JetBrainsMonoFontFamily,
                                            fontWeight = FontWeight.SemiBold
                                        ),
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                }
                                Icon(
                                    imageVector = Icons.Rounded.KeyboardArrowDown,
                                    contentDescription = null,
                                    modifier = Modifier.size(15.dp),
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }

                            DropdownMenu(
                                expanded = showCountryMenu,
                                onDismissRequest = { showCountryMenu = false }
                            ) {
                                SipPresets.countryCodes.forEach { country ->
                                    DropdownMenuItem(
                                        text = { Text("${country.nameFa} (${country.code})") },
                                        onClick = {
                                            onCountrySelect(country)
                                            showCountryMenu = false
                                        }
                                    )
                                }
                            }
                        }

                        AnimatedVisibility(visible = carrierLabel != null, enter = fadeIn(), exit = fadeOut()) {
                            Surface(
                                color = MaterialTheme.colorScheme.primaryContainer,
                                shape = RoundedCornerShape(10.dp)
                            ) {
                                Text(
                                    text = carrierLabel.orEmpty(),
                                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 3.dp)
                                )
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(if (compactHeight) 6.dp else 10.dp))

                    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(if (compactHeight) 38.dp else 46.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            if (formattedDisplay.isEmpty()) {
                                Text(
                                    text = "0912 345 6789",
                                    style = MaterialTheme.typography.displayLarge.copy(fontSize = displayFontSp),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.35f),
                                    textAlign = TextAlign.Center
                                )
                            } else {
                                Text(
                                    text = formattedDisplay,
                                    style = MaterialTheme.typography.displayLarge.copy(
                                        fontSize = if (formattedDisplay.length > 14) 21.sp else displayFontSp,
                                        fontWeight = FontWeight.SemiBold
                                    ),
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    textAlign = TextAlign.Center,
                                    modifier = Modifier.testTag("dialed_number_display")
                                )
                            }
                        }
                    }

                    if (!compactHeight) {
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = if (privateEnabled) {
                                "ارسال با هدر Privacy: id (بسته به اپراتور مقصد)"
                            } else {
                                "تماس با شناسه عادی حساب SIP فعال"
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            // Keypad Section (forced LTR so digits stay 1-2-3)
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                val rows = listOf(
                    listOf("1" to "SIP", "2" to "ABC", "3" to "DEF"),
                    listOf("4" to "GHI", "5" to "JKL", "6" to "MNO"),
                    listOf("7" to "PQRS", "8" to "TUV", "9" to "WXYZ"),
                    listOf("*" to "", "0" to "+", "#" to "")
                )

                Column(
                    verticalArrangement = Arrangement.spacedBy(keypadGap),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    rows.forEach { row ->
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(
                                if (keySize < 62.dp) 14.dp else 18.dp,
                                Alignment.CenterHorizontally
                            ),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            row.forEach { (digit, letters) ->
                                DialKeyButton(
                                    digit = digit,
                                    letters = letters,
                                    size = keySize,
                                    fontSizeSp = keyFontSp,
                                    onClick = {
                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        onDigitPress(digit)
                                    },
                                    onLongClick = if (digit == "0") {
                                        {
                                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                            onDigitPress("+")
                                        }
                                    } else null
                                )
                            }
                        }
                    }
                }
            }

            // Bottom Action Row + Quick Utility Buttons
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(if (compactHeight) 6.dp else 10.dp)
            ) {
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceEvenly,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        IconButton(
                            onClick = {
                                val pasted = clipboard.getText()?.text
                                if (!pasted.isNullOrBlank()) {
                                    onSetNumber(pasted)
                                }
                            },
                            modifier = Modifier
                                .size(sideBtnSize)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.surfaceContainer)
                                .testTag("paste_button")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.ContentPaste,
                                contentDescription = "چسباندن شماره",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(21.dp)
                            )
                        }

                        Surface(
                            modifier = Modifier
                                .size(callBtnSize)
                                .clip(CircleShape)
                                .clickable {
                                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                    if (activeAccount == null) {
                                        showNoAccountDialog = true
                                    } else {
                                        onCallClick()
                                    }
                                }
                                .testTag("dialer_call_button"),
                            color = MaterialTheme.colorScheme.primary,
                            shadowElevation = 6.dp,
                            shape = CircleShape
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = Icons.Rounded.Call,
                                    contentDescription = "برقراری تماس اینترنتی",
                                    tint = MaterialTheme.colorScheme.onPrimary,
                                    modifier = Modifier.size(callBtnSize * 0.44f)
                                )
                            }
                        }

                        Box(
                            modifier = Modifier
                                .size(sideBtnSize)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.surfaceContainer)
                                .combinedClickable(
                                    onClick = {
                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        onBackspace()
                                    },
                                    onLongClick = {
                                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                        onClear()
                                    }
                                )
                                .testTag("backspace_button"),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.Backspace,
                                contentDescription = "حذف آخرین رقم",
                                tint = if (dialedNumber.isNotEmpty()) {
                                    MaterialTheme.colorScheme.onSurface
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f)
                                },
                                modifier = Modifier.size(21.dp)
                            )
                        }
                    }
                }

                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedButton(
                        onClick = onEchoTestClick,
                        shape = RoundedCornerShape(12.dp),
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                        modifier = Modifier.testTag("echo_test_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.GraphicEq,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("تست صدا (Loopback)", style = MaterialTheme.typography.labelSmall)
                    }

                    if (activeAccount == null) {
                        Button(
                            onClick = onOpenAccounts,
                            shape = RoundedCornerShape(12.dp),
                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                                contentColor = MaterialTheme.colorScheme.primary
                            ),
                            modifier = Modifier.testTag("quick_setup_sip_button")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Settings,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(5.dp))
                            Text("تنظیم SIP", style = MaterialTheme.typography.labelSmall)
                        }
                    }
                }
            }
        }
    }

    if (showNoAccountDialog) {
        AlertDialog(
            onDismissRequest = { showNoAccountDialog = false },
            icon = {
                Icon(
                    imageVector = Icons.Rounded.Shield,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.secondary,
                    modifier = Modifier.size(32.dp)
                )
            },
            title = {
                Text(
                    "حساب SIP تنظیم نشده است",
                    style = MaterialTheme.typography.titleLarge,
                    textAlign = TextAlign.Center
                )
            },
            text = {
                Text(
                    "برای برقراری تماس واقعی بدون سیم‌کارت از طریق اینترنت، ابتدا باید یک حساب SIP (مثل Linphone رایگان برای تماس اینترنتی یا Zadarma/VoIP.ms برای موبایل و ثابت ایران) را وارد کنید.\n\nهمین الان می‌توانید با «تست محلی میکروفون» صدای خود را از طریق کُدک G.711 آزمایش کنید.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        showNoAccountDialog = false
                        onOpenAccounts()
                    },
                    modifier = Modifier.testTag("dialog_setup_sip_button")
                ) {
                    Text("افزودن حساب SIP")
                }
            },
            dismissButton = {
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    TextButton(
                        onClick = {
                            showNoAccountDialog = false
                            onEchoTestClick()
                        }
                    ) {
                        Text("تست صدا")
                    }
                    TextButton(
                        onClick = {
                            showNoAccountDialog = false
                            onOpenGuide()
                        }
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.HelpOutline,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("راهنما")
                    }
                }
            }
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun DialKeyButton(
    digit: String,
    letters: String,
    size: Dp,
    fontSizeSp: androidx.compose.ui.unit.TextUnit,
    onClick: () -> Unit,
    onLongClick: (() -> Unit)? = null
) {
    val bgColor = MaterialTheme.colorScheme.surfaceContainerHigh
    val borderColor = MaterialTheme.colorScheme.outlineVariant
    Box(
        modifier = Modifier
            .size(size)
            .clip(CircleShape)
            .background(bgColor)
            .border(1.dp, borderColor, CircleShape)
            .combinedClickable(
                onClick = onClick,
                onLongClick = onLongClick
            )
            .testTag("dial_key_$digit"),
        contentAlignment = Alignment.Center
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                text = digit,
                style = MaterialTheme.typography.displayLarge.copy(
                    fontSize = fontSizeSp,
                    fontWeight = FontWeight.Medium,
                    lineHeight = fontSizeSp
                ),
                color = MaterialTheme.colorScheme.onSurface
            )
            if (letters.isNotEmpty() && size >= 54.dp) {
                Text(
                    text = letters,
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontSize = if (size < 62.dp) 8.sp else 9.sp,
                        letterSpacing = 1.sp,
                        lineHeight = 10.sp
                    ),
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}
