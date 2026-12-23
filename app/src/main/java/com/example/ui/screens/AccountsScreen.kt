package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.NetworkCheck
import androidx.compose.material.icons.rounded.PowerSettingsNew
import androidx.compose.material.icons.rounded.Router
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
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
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.local.PrivacyMode
import com.example.data.local.SipAccountEntity
import com.example.data.local.SipTransport
import com.example.data.presets.SipPresets
import com.example.data.presets.SipProviderPreset
import com.example.telecom.PingResult
import com.example.telecom.SipRegistrationState
import com.example.ui.components.LiveAudioLevelBars
import com.example.ui.theme.JetBrainsMonoFontFamily

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AccountsScreen(
    accounts: List<SipAccountEntity>,
    activeAccount: SipAccountEntity?,
    regState: SipRegistrationState,
    pingResult: PingResult?,
    isPinging: Boolean,
    isMicTesting: Boolean,
    audioLevel: Float,
    signalLogs: List<String>,
    pendingPreset: SipProviderPreset?,
    onConsumePreset: () -> Unit,
    onSaveAccount: (SipAccountEntity, String) -> Unit,
    onDecryptPassword: (SipAccountEntity) -> String,
    onActivateAccount: (SipAccountEntity) -> Unit,
    onDeleteAccount: (SipAccountEntity) -> Unit,
    onConnect: () -> Unit,
    onDisconnect: () -> Unit,
    onPingServer: (SipAccountEntity?) -> Unit,
    onToggleMicTest: () -> Unit,
    modifier: Modifier = Modifier
) {
    var editingAccount by remember { mutableStateOf<SipAccountEntity?>(null) }
    var selectedPresetForSheet by remember { mutableStateOf<SipProviderPreset?>(null) }
    var showSheet by remember { mutableStateOf(false) }

    LaunchedEffect(pendingPreset) {
        if (pendingPreset != null) {
            editingAccount = null
            selectedPresetForSheet = pendingPreset
            showSheet = true
            onConsumePreset()
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
        contentAlignment = Alignment.TopCenter
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 640.dp)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text(
                        text = "حساب‌های SIP و شبکه",
                        style = MaterialTheme.typography.headlineSmall,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                    Text(
                        text = "رمز عبور با Android Keystore رمزنگاری می‌شود",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Button(
                    onClick = {
                        editingAccount = null
                        selectedPresetForSheet = null
                        showSheet = true
                    },
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.testTag("add_sip_account_button")
                ) {
                    Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("جدید")
                }
            }

            // One-tap provider presets carousel
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "تنظیم سریع سرویس‌های معروف",
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    contentPadding = PaddingValues(end = 8.dp)
                ) {
                    items(SipPresets.providers, key = { it.key }) { preset ->
                        Surface(
                            modifier = Modifier
                                .width(172.dp)
                                .clip(RoundedCornerShape(18.dp))
                                .clickable {
                                    editingAccount = null
                                    selectedPresetForSheet = preset
                                    showSheet = true
                                }
                                .testTag("preset_${preset.key}"),
                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                            shape = RoundedCornerShape(18.dp),
                            tonalElevation = 1.dp
                        ) {
                            Column(modifier = Modifier.padding(14.dp)) {
                                Surface(
                                    color = if (preset.isFreeVoipOnly) {
                                        MaterialTheme.colorScheme.primaryContainer
                                    } else {
                                        MaterialTheme.colorScheme.secondaryContainer
                                    },
                                    shape = RoundedCornerShape(8.dp)
                                ) {
                                    Text(
                                        text = preset.badge,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = if (preset.isFreeVoipOnly) {
                                            MaterialTheme.colorScheme.onPrimaryContainer
                                        } else {
                                            MaterialTheme.colorScheme.onSecondaryContainer
                                        },
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                                        maxLines = 1
                                    )
                                }
                                Spacer(modifier = Modifier.height(10.dp))
                                Text(
                                    text = preset.name,
                                    style = MaterialTheme.typography.titleMedium,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1
                                )
                                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                                    Text(
                                        text = if (preset.serverHost.isNotBlank()) {
                                            "${preset.serverHost}:${preset.port}"
                                        } else {
                                            "Custom Host / Port"
                                        },
                                        style = MaterialTheme.typography.labelSmall.copy(
                                            fontFamily = JetBrainsMonoFontFamily,
                                            fontSize = 10.sp
                                        ),
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Saved SIP accounts list
            if (accounts.isEmpty()) {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(20.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Router,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(38.dp)
                        )
                        Spacer(modifier = Modifier.height(10.dp))
                        Text(
                            text = "هنوز حساب SIP اضافه نکرده‌اید",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = "یکی از الگوهای آماده بالا (مثل Linphone رایگان یا Zadarma) را بزنید تا آدرس سرور و پورت خودکار پر شود.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    accounts.forEach { acc ->
                        val isRegConnected = acc.isActive && regState is SipRegistrationState.Registered
                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(20.dp))
                                .border(
                                    width = if (acc.isActive) 1.5.dp else 1.dp,
                                    color = if (acc.isActive) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
                                    shape = RoundedCornerShape(20.dp)
                                )
                                .clickable { onActivateAccount(acc) },
                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                            shape = RoundedCornerShape(20.dp)
                        ) {
                            Column(modifier = Modifier.padding(14.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(40.dp)
                                            .clip(CircleShape)
                                            .background(
                                                if (acc.isActive) MaterialTheme.colorScheme.primaryContainer
                                                else MaterialTheme.colorScheme.surfaceContainerHigh
                                            ),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            imageVector = if (isRegConnected) Icons.Rounded.CheckCircle else Icons.Rounded.Security,
                                            contentDescription = null,
                                            tint = if (acc.isActive) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    Spacer(modifier = Modifier.width(12.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = acc.displayName,
                                            style = MaterialTheme.typography.titleMedium,
                                            color = MaterialTheme.colorScheme.onSurface
                                        )
                                        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                                            Text(
                                                text = "${acc.username}@${acc.serverHost}:${acc.port} (${acc.transport})",
                                                style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFontFamily),
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                    }
                                    IconButton(onClick = {
                                        editingAccount = acc
                                        selectedPresetForSheet = null
                                        showSheet = true
                                    }) {
                                        Icon(Icons.Rounded.Edit, contentDescription = "ویرایش")
                                    }
                                    IconButton(onClick = { onDeleteAccount(acc) }) {
                                        Icon(
                                            Icons.Rounded.DeleteOutline,
                                            contentDescription = "حذف",
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }

                                if (acc.isActive) {
                                    Spacer(modifier = Modifier.height(10.dp))
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Button(
                                            onClick = {
                                                if (regState is SipRegistrationState.Registered) onDisconnect() else onConnect()
                                            },
                                            modifier = Modifier
                                                .weight(1f)
                                                .testTag("sip_register_button"),
                                            colors = if (regState is SipRegistrationState.Registered) {
                                                ButtonDefaults.buttonColors(
                                                    containerColor = MaterialTheme.colorScheme.errorContainer,
                                                    contentColor = MaterialTheme.colorScheme.onErrorContainer
                                                )
                                            } else {
                                                ButtonDefaults.buttonColors()
                                            },
                                            shape = RoundedCornerShape(12.dp)
                                        ) {
                                            Icon(
                                                imageVector = Icons.Rounded.PowerSettingsNew,
                                                contentDescription = null,
                                                modifier = Modifier.size(18.dp)
                                            )
                                            Spacer(modifier = Modifier.width(6.dp))
                                            Text(
                                                if (regState is SipRegistrationState.Registered) "قطع اتصال" else "ثبت و اتصال",
                                                style = MaterialTheme.typography.labelMedium
                                            )
                                        }

                                        OutlinedButton(
                                            onClick = { onPingServer(acc) },
                                            enabled = !isPinging,
                                            modifier = Modifier
                                                .weight(1f)
                                                .testTag("sip_ping_button"),
                                            shape = RoundedCornerShape(12.dp)
                                        ) {
                                            if (isPinging) {
                                                CircularProgressIndicator(
                                                    modifier = Modifier.size(16.dp),
                                                    strokeWidth = 2.dp
                                                )
                                            } else {
                                                Icon(
                                                    imageVector = Icons.Rounded.Speed,
                                                    contentDescription = null,
                                                    modifier = Modifier.size(18.dp)
                                                )
                                            }
                                            Spacer(modifier = Modifier.width(6.dp))
                                            Text("تست پینگ", style = MaterialTheme.typography.labelMedium)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Diagnostics Panel
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(22.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                tonalElevation = 1.dp
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.NetworkCheck,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.tertiary
                        )
                        Text(
                            text = "تشخیص اتصال سرور و میکروفون",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }

                    if (pingResult != null) {
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(12.dp),
                            color = if (pingResult.success) MaterialTheme.colorScheme.primaryContainer
                            else MaterialTheme.colorScheme.errorContainer
                        ) {
                            Column(modifier = Modifier.padding(12.dp)) {
                                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                                    Text(
                                        text = "${pingResult.server} (${pingResult.transport}) • ${pingResult.latencyMs}ms",
                                        style = MaterialTheme.typography.labelMedium.copy(
                                            fontFamily = JetBrainsMonoFontFamily,
                                            fontWeight = FontWeight.SemiBold
                                        ),
                                        color = if (pingResult.success) MaterialTheme.colorScheme.onPrimaryContainer
                                        else MaterialTheme.colorScheme.onErrorContainer
                                    )
                                }
                                Text(
                                    text = pingResult.statusLine,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = if (pingResult.success) MaterialTheme.colorScheme.onPrimaryContainer
                                    else MaterialTheme.colorScheme.onErrorContainer
                                )
                            }
                        }
                    }

                    // Mic RMS Meter
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "سطح واقعی صدای میکروفون (8kHz PCM)",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            OutlinedButton(
                                onClick = onToggleMicTest,
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier.testTag("mic_diag_toggle_button")
                            ) {
                                Icon(
                                    imageVector = if (isMicTesting) Icons.Rounded.Stop else Icons.Rounded.Mic,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(if (isMicTesting) "توقف" else "تست میکروفون")
                            }
                        }
                        LiveAudioLevelBars(
                            level = if (isMicTesting) audioLevel else 0f,
                            barCount = 24,
                            maxHeight = 32.dp
                        )
                    }

                    if (signalLogs.isNotEmpty()) {
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            color = MaterialTheme.colorScheme.surfaceContainerLowest,
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                                Column(
                                    modifier = Modifier.padding(10.dp),
                                    verticalArrangement = Arrangement.spacedBy(2.dp)
                                ) {
                                    signalLogs.takeLast(6).forEach { line ->
                                        Text(
                                            text = line,
                                            style = MaterialTheme.typography.labelSmall.copy(
                                                fontFamily = JetBrainsMonoFontFamily,
                                                fontSize = 10.sp
                                            ),
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(16.dp))
        }
    }

    if (showSheet) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { showSheet = false },
            sheetState = sheetState,
            contentWindowInsets = {
                WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal)
            }
        ) {
            SipAccountFormSheet(
                existing = editingAccount,
                preset = selectedPresetForSheet,
                initialPassword = editingAccount?.let { onDecryptPassword(it) } ?: "",
                onDismiss = { showSheet = false },
                onSave = { entity, pwd ->
                    onSaveAccount(entity, pwd)
                    showSheet = false
                }
            )
        }
    }
}

@Composable
private fun SipAccountFormSheet(
    existing: SipAccountEntity?,
    preset: SipProviderPreset?,
    initialPassword: String,
    onDismiss: () -> Unit,
    onSave: (SipAccountEntity, String) -> Unit
) {
    var displayName by remember {
        mutableStateOf(existing?.displayName ?: preset?.name ?: "")
    }
    var serverHost by remember {
        mutableStateOf(existing?.serverHost ?: preset?.serverHost ?: "")
    }
    var portText by remember {
        mutableStateOf((existing?.port ?: preset?.port ?: 5061).toString())
    }
    var transport by remember {
        mutableStateOf(existing?.transportEnum() ?: preset?.transport ?: SipTransport.TLS)
    }
    var domain by remember {
        mutableStateOf(existing?.domain ?: preset?.domain ?: "")
    }
    var username by remember {
        mutableStateOf(existing?.username ?: "")
    }
    var password by remember { mutableStateOf(initialPassword) }
    var passwordVisible by remember { mutableStateOf(false) }
    var privacyMode by remember {
        mutableStateOf(existing?.privacyModeEnum() ?: preset?.privacyMode ?: PrivacyMode.ANONYMOUS_PRIVACY_ID)
    }

    val isValid = displayName.isNotBlank() && serverHost.isNotBlank() && username.isNotBlank()

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .imePadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp)
            .padding(bottom = 20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(
            text = if (existing == null) "افزودن حساب SIP" else "ویرایش حساب SIP",
            style = MaterialTheme.typography.headlineSmall
        )

        if (preset != null && preset.descriptionFa.isNotBlank()) {
            Surface(
                color = MaterialTheme.colorScheme.tertiaryContainer,
                shape = RoundedCornerShape(12.dp)
            ) {
                Text(
                    text = preset.descriptionFa,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onTertiaryContainer,
                    modifier = Modifier.padding(12.dp)
                )
            }
        }

        OutlinedTextField(
            value = displayName,
            onValueChange = { displayName = it },
            label = { Text("نام دلخواه حساب (مثلاً Linphone من)") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth().testTag("sip_form_name")
        )

        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = serverHost,
                    onValueChange = { serverHost = it },
                    label = { Text("Server Host") },
                    placeholder = { Text("sip.linphone.org") },
                    singleLine = true,
                    modifier = Modifier.weight(1f).testTag("sip_form_host")
                )
                OutlinedTextField(
                    value = portText,
                    onValueChange = { portText = it.filter(Char::isDigit).take(5) },
                    label = { Text("Port") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.width(96.dp)
                )
            }

            OutlinedTextField(
                value = domain,
                onValueChange = { domain = it },
                label = { Text("Domain / Realm (اختیاری)") },
                placeholder = { Text(serverHost.ifBlank { "sip.example.com" }) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )

            OutlinedTextField(
                value = username,
                onValueChange = { username = it },
                label = { Text("Username / SIP Extension") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth().testTag("sip_form_username")
            )

            OutlinedTextField(
                value = password,
                onValueChange = { password = it },
                label = { Text("Password / Auth Secret") },
                singleLine = true,
                visualTransformation = if (passwordVisible) VisualTransformation.None else PasswordVisualTransformation(),
                trailingIcon = {
                    IconButton(onClick = { passwordVisible = !passwordVisible }) {
                        Icon(
                            imageVector = if (passwordVisible) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                            contentDescription = "نمایش یا مخفی کردن رمز"
                        )
                    }
                },
                modifier = Modifier.fillMaxWidth().testTag("sip_form_password")
            )
        }

        Text("پروتکل انتقال (در ایران TLS معمولاً پایدارتر است):", style = MaterialTheme.typography.labelMedium)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            SipTransport.entries.forEach { t ->
                FilterChip(
                    selected = transport == t,
                    onClick = {
                        transport = t
                        portText = t.defaultPort.toString()
                    },
                    label = { Text(t.label) }
                )
            }
        }

        Text("حالت مخفی‌سازی شماره (CLIR / Private Number):", style = MaterialTheme.typography.labelMedium)
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            PrivacyMode.entries.forEach { mode ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .clickable { privacyMode = mode }
                        .padding(vertical = 4.dp, horizontal = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    RadioButton(selected = privacyMode == mode, onClick = { privacyMode = mode })
                    Spacer(modifier = Modifier.width(6.dp))
                    Column {
                        Text(mode.titleFa, style = MaterialTheme.typography.bodyMedium)
                        Text(
                            mode.headerSummary,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            OutlinedButton(
                onClick = onDismiss,
                modifier = Modifier.weight(1f),
                shape = RoundedCornerShape(14.dp)
            ) {
                Text("انصراف")
            }
            Button(
                onClick = {
                    val entity = SipAccountEntity(
                        id = existing?.id ?: 0L,
                        displayName = displayName.trim(),
                        providerKey = existing?.providerKey ?: preset?.key ?: "custom",
                        serverHost = serverHost.trim(),
                        port = portText.toIntOrNull() ?: transport.defaultPort,
                        transport = transport.name,
                        domain = domain.ifBlank { serverHost }.trim(),
                        username = username.trim(),
                        encryptedPassword = existing?.encryptedPassword ?: "",
                        privacyMode = privacyMode.name,
                        isActive = true
                    )
                    onSave(entity, password)
                },
                enabled = isValid,
                modifier = Modifier.weight(1f).testTag("sip_form_save_button"),
                shape = RoundedCornerShape(14.dp)
            ) {
                Text("ذخیره و فعال‌سازی")
            }
        }
    }
}
