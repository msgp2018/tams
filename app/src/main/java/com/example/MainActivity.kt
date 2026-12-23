package com.example

import android.Manifest
import android.content.pm.PackageManager
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.union
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Dialpad
import androidx.compose.material.icons.outlined.HelpOutline
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.rounded.Dialpad
import androidx.compose.material.icons.rounded.Help
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.ui.AppTab
import com.example.ui.MainViewModel
import com.example.ui.screens.AccountsScreen
import com.example.ui.screens.DialerScreen
import com.example.ui.screens.GuideScreen
import com.example.ui.screens.HistoryScreen
import com.example.ui.screens.InCallOverlay
import com.example.ui.theme.NedaPrivateTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val viewModel: MainViewModel = viewModel()
            val darkTheme by viewModel.darkTheme.collectAsStateWithLifecycle()

            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                NedaPrivateTheme(darkTheme = darkTheme) {
                    NedaPrivateApp(viewModel = viewModel)
                }
            }
        }
    }
}

private data class NavDestination(
    val tab: AppTab,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
    val testTag: String
)

@Composable
fun NedaPrivateApp(viewModel: MainViewModel) {
    val context = LocalContext.current
    val snackbarHostState = remember { SnackbarHostState() }

    val currentTab by viewModel.currentTab.collectAsStateWithLifecycle()
    val darkTheme by viewModel.darkTheme.collectAsStateWithLifecycle()
    val accounts by viewModel.accounts.collectAsStateWithLifecycle()
    val activeAccount by viewModel.activeAccount.collectAsStateWithLifecycle()
    val callLogs by viewModel.callLogs.collectAsStateWithLifecycle()
    val quickContacts by viewModel.quickContacts.collectAsStateWithLifecycle()
    val dialedNumber by viewModel.dialedNumber.collectAsStateWithLifecycle()
    val selectedCountry by viewModel.selectedCountry.collectAsStateWithLifecycle()
    val privateEnabled by viewModel.privateModeEnabled.collectAsStateWithLifecycle()
    val regState by viewModel.regState.collectAsStateWithLifecycle()
    val signalLogs by viewModel.signalLogs.collectAsStateWithLifecycle()
    val audioLevel by viewModel.audioLevel.collectAsStateWithLifecycle()
    val activeCall by viewModel.activeCall.collectAsStateWithLifecycle()
    val pingResult by viewModel.pingResult.collectAsStateWithLifecycle()
    val isPinging by viewModel.isPinging.collectAsStateWithLifecycle()
    val isMicTesting by viewModel.isMicTesting.collectAsStateWithLifecycle()
    val pendingPreset by viewModel.pendingPreset.collectAsStateWithLifecycle()
    val snackbarMessage by viewModel.snackbarMessage.collectAsStateWithLifecycle()

    var pendingMicAction by remember { mutableStateOf<(() -> Unit)?>(null) }

    val micPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            pendingMicAction?.invoke()
        } else {
            viewModel.showMessage("برای تماس صوتی و تست صدا، دسترسی به میکروفون لازم است.")
        }
        pendingMicAction = null
    }

    fun runWithMicPermission(action: () -> Unit) {
        val granted = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED
        if (granted) {
            action()
        } else {
            pendingMicAction = action
            micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
        }
    }

    LaunchedEffect(snackbarMessage) {
        val msg = snackbarMessage ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(msg)
        viewModel.consumeMessage()
    }

    // Back from secondary tabs returns to Dialer home
    if (currentTab != AppTab.DIALER && activeCall == null) {
        BackHandler {
            viewModel.stopMicDiagTest()
            viewModel.selectTab(AppTab.DIALER)
        }
    }

    val destinations = remember {
        listOf(
            NavDestination(AppTab.DIALER, Icons.Rounded.Dialpad, Icons.Outlined.Dialpad, "nav_dialer"),
            NavDestination(AppTab.HISTORY, Icons.Rounded.History, Icons.Outlined.History, "nav_history"),
            NavDestination(AppTab.ACCOUNTS, Icons.Rounded.Settings, Icons.Outlined.Settings, "nav_accounts"),
            NavDestination(AppTab.GUIDE, Icons.Rounded.Help, Icons.Outlined.HelpOutline, "nav_guide")
        )
    }

    Box(modifier = Modifier.fillMaxSize()) {
        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
            val useRail = maxWidth >= 700.dp

            Scaffold(
                modifier = Modifier.fillMaxSize(),
                contentWindowInsets = WindowInsets.safeDrawing.only(
                    WindowInsetsSides.Top + WindowInsetsSides.Horizontal
                ),
                snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
                bottomBar = {
                    if (!useRail) {
                        NavigationBar(
                            containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                            windowInsets = WindowInsets.navigationBars.union(
                                WindowInsets.displayCutout.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom)
                            )
                        ) {
                            destinations.forEach { dest ->
                                val selected = currentTab == dest.tab
                                NavigationBarItem(
                                    selected = selected,
                                    onClick = {
                                        if (dest.tab != AppTab.ACCOUNTS) viewModel.stopMicDiagTest()
                                        viewModel.selectTab(dest.tab)
                                    },
                                    icon = {
                                        Icon(
                                            imageVector = if (selected) dest.selectedIcon else dest.unselectedIcon,
                                            contentDescription = dest.tab.labelFa
                                        )
                                    },
                                    label = {
                                        Text(dest.tab.labelFa, style = MaterialTheme.typography.labelSmall)
                                    },
                                    modifier = Modifier.testTag(dest.testTag)
                                )
                            }
                        }
                    }
                }
            ) { innerPadding ->
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding)
                ) {
                    if (useRail) {
                        NavigationRail(
                            containerColor = MaterialTheme.colorScheme.surfaceContainerLow
                        ) {
                            destinations.forEach { dest ->
                                val selected = currentTab == dest.tab
                                NavigationRailItem(
                                    selected = selected,
                                    onClick = {
                                        if (dest.tab != AppTab.ACCOUNTS) viewModel.stopMicDiagTest()
                                        viewModel.selectTab(dest.tab)
                                    },
                                    icon = {
                                        Icon(
                                            imageVector = if (selected) dest.selectedIcon else dest.unselectedIcon,
                                            contentDescription = dest.tab.labelFa
                                        )
                                    },
                                    label = {
                                        Text(dest.tab.labelFa, style = MaterialTheme.typography.labelSmall)
                                    },
                                    modifier = Modifier.testTag(dest.testTag)
                                )
                            }
                        }
                    }

                    Crossfade(
                        targetState = currentTab,
                        modifier = Modifier.weight(1f),
                        label = "tab_crossfade"
                    ) { tab ->
                        when (tab) {
                            AppTab.DIALER -> DialerScreen(
                                dialedNumber = dialedNumber,
                                selectedCountry = selectedCountry,
                                privateEnabled = privateEnabled,
                                activeAccount = activeAccount,
                                regState = regState,
                                darkTheme = darkTheme,
                                onToggleTheme = viewModel::toggleTheme,
                                onStatusClick = { viewModel.selectTab(AppTab.ACCOUNTS) },
                                onTogglePrivate = viewModel::togglePrivateMode,
                                onCountrySelect = viewModel::selectCountry,
                                onDigitPress = viewModel::appendDigit,
                                onBackspace = viewModel::backspace,
                                onClear = viewModel::clearDialedNumber,
                                onSetNumber = viewModel::setDialedNumber,
                                onCallClick = { runWithMicPermission { viewModel.placeSipCall() } },
                                onEchoTestClick = { runWithMicPermission { viewModel.startLocalEchoCall() } },
                                onOpenAccounts = { viewModel.selectTab(AppTab.ACCOUNTS) },
                                onOpenGuide = { viewModel.selectTab(AppTab.GUIDE) }
                            )

                            AppTab.HISTORY -> HistoryScreen(
                                callLogs = callLogs,
                                quickContacts = quickContacts,
                                onRedial = viewModel::dialFromHistory,
                                onDeleteLog = viewModel::deleteCallLog,
                                onClearLogs = viewModel::clearAllLogs,
                                onAddContact = viewModel::saveQuickContact,
                                onDeleteContact = viewModel::deleteQuickContact,
                                onCallContact = { contact ->
                                    if (activeAccount == null) {
                                        viewModel.dialFromHistory(contact.phoneNumber)
                                        viewModel.showMessage("برای برقراری تماس، ابتدا یک حساب SIP اضافه کنید.")
                                    } else {
                                        runWithMicPermission {
                                            viewModel.placeSipCall(
                                                numberOverride = contact.phoneNumber,
                                                contactName = contact.name,
                                                forcePrivate = contact.preferPrivate
                                            )
                                        }
                                    }
                                }
                            )

                            AppTab.ACCOUNTS -> AccountsScreen(
                                accounts = accounts,
                                activeAccount = activeAccount,
                                regState = regState,
                                pingResult = pingResult,
                                isPinging = isPinging,
                                isMicTesting = isMicTesting,
                                audioLevel = audioLevel,
                                signalLogs = signalLogs,
                                pendingPreset = pendingPreset,
                                onConsumePreset = viewModel::consumePendingPreset,
                                onSaveAccount = viewModel::saveAccount,
                                onDecryptPassword = viewModel::decryptPassword,
                                onActivateAccount = viewModel::activateAccount,
                                onDeleteAccount = viewModel::deleteAccount,
                                onConnect = viewModel::connectActiveAccount,
                                onDisconnect = viewModel::disconnectAccount,
                                onPingServer = viewModel::testActiveServerPing,
                                onToggleMicTest = {
                                    if (isMicTesting) {
                                        viewModel.stopMicDiagTest()
                                    } else {
                                        runWithMicPermission { viewModel.toggleMicDiagTest() }
                                    }
                                }
                            )

                            AppTab.GUIDE -> GuideScreen(
                                onUsePreset = viewModel::requestPresetSetup
                            )
                        }
                    }
                }
            }
        }

        // Fullscreen Active Call Overlay
        AnimatedVisibility(
            visible = activeCall != null,
            enter = slideInVertically { it / 2 } + fadeIn(),
            exit = slideOutVertically { it / 2 } + fadeOut()
        ) {
            activeCall?.let { state ->
                InCallOverlay(
                    callState = state,
                    audioLevel = audioLevel,
                    signalLogs = signalLogs,
                    onToggleMute = viewModel::toggleMute,
                    onToggleSpeaker = viewModel::toggleSpeaker,
                    onSendDtmf = viewModel::sendInCallDtmf,
                    onHangup = viewModel::endActiveCall
                )
            }
        }
    }
}
