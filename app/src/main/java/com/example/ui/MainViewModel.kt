package com.example.ui

import android.app.Application
import android.media.AudioManager
import android.media.ToneGenerator
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.local.CallLogEntity
import com.example.data.local.CallOutcome
import com.example.data.local.PrivacyMode
import com.example.data.local.QuickContactEntity
import com.example.data.local.SipAccountEntity
import com.example.data.presets.CountryCode
import com.example.data.presets.IranPhoneHelper
import com.example.data.presets.SipPresets
import com.example.data.presets.SipProviderPreset
import com.example.data.repository.VoipRepository
import com.example.telecom.PingResult
import com.example.telecom.RtpAudioEngine
import com.example.telecom.SipEngine
import com.example.telecom.SipRegistrationState
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

enum class AppTab(val labelFa: String) {
    DIALER("شماره‌گیر"),
    HISTORY("تاریخچه"),
    ACCOUNTS("حساب SIP"),
    GUIDE("راهنما")
}

sealed class CallPhase {
    data object Idle : CallPhase()
    data class Dialing(val statusText: String) : CallPhase()
    data class Ringing(val statusText: String) : CallPhase()
    data class Connected(val codecLabel: String, val remoteRtp: String) : CallPhase()
    data class EchoTest(val statusText: String) : CallPhase()
    data class Ended(val reason: String, val isError: Boolean = false) : CallPhase()
}

data class ActiveCallUiState(
    val number: String = "",
    val contactName: String = "",
    val carrierLabel: String = "",
    val isPrivate: Boolean = true,
    val privacyMode: PrivacyMode = PrivacyMode.ANONYMOUS_PRIVACY_ID,
    val phase: CallPhase = CallPhase.Idle,
    val durationSeconds: Int = 0,
    val isMuted: Boolean = false,
    val isSpeakerOn: Boolean = false,
    val isEchoTest: Boolean = false
)

class MainViewModel(application: Application) : AndroidViewModel(application) {
    private val repository = VoipRepository(application)
    private val sipEngine = SipEngine()
    private val rtpEngine = RtpAudioEngine(application)
    private val toneGenerator: ToneGenerator? = runCatching {
        ToneGenerator(AudioManager.STREAM_DTMF, 65)
    }.getOrNull()

    val accounts: StateFlow<List<SipAccountEntity>> = repository.accounts
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val activeAccount: StateFlow<SipAccountEntity?> = repository.activeAccount
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    val callLogs: StateFlow<List<CallLogEntity>> = repository.callLogs
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val quickContacts: StateFlow<List<QuickContactEntity>> = repository.quickContacts
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val regState: StateFlow<SipRegistrationState> = sipEngine.regState
    val signalLogs: StateFlow<List<String>> = sipEngine.signalLogs
    val audioLevel: StateFlow<Float> = rtpEngine.audioLevel

    private val _currentTab = MutableStateFlow(AppTab.DIALER)
    val currentTab: StateFlow<AppTab> = _currentTab.asStateFlow()

    private val _darkTheme = MutableStateFlow(repository.isDarkTheme())
    val darkTheme: StateFlow<Boolean> = _darkTheme.asStateFlow()

    private val _dialedNumber = MutableStateFlow("")
    val dialedNumber: StateFlow<String> = _dialedNumber.asStateFlow()

    private val _selectedCountry = MutableStateFlow(SipPresets.countryCodes.first())
    val selectedCountry: StateFlow<CountryCode> = _selectedCountry.asStateFlow()

    private val _privateModeEnabled = MutableStateFlow(repository.isPrivateDefault())
    val privateModeEnabled: StateFlow<Boolean> = _privateModeEnabled.asStateFlow()

    private val _activeCall = MutableStateFlow<ActiveCallUiState?>(null)
    val activeCall: StateFlow<ActiveCallUiState?> = _activeCall.asStateFlow()

    private val _pingResult = MutableStateFlow<PingResult?>(null)
    val pingResult: StateFlow<PingResult?> = _pingResult.asStateFlow()

    private val _isPinging = MutableStateFlow(false)
    val isPinging: StateFlow<Boolean> = _isPinging.asStateFlow()

    private val _isMicTesting = MutableStateFlow(false)
    val isMicTesting: StateFlow<Boolean> = _isMicTesting.asStateFlow()

    private val _pendingPreset = MutableStateFlow<SipProviderPreset?>(null)
    val pendingPreset: StateFlow<SipProviderPreset?> = _pendingPreset.asStateFlow()

    private val _snackbarMessage = MutableStateFlow<String?>(null)
    val snackbarMessage: StateFlow<String?> = _snackbarMessage.asStateFlow()

    private var timerJob: Job? = null
    private var callJob: Job? = null

    fun selectTab(tab: AppTab) {
        _currentTab.value = tab
    }

    fun toggleTheme() {
        val next = !_darkTheme.value
        _darkTheme.value = next
        repository.setDarkTheme(next)
    }

    fun togglePrivateMode() {
        val next = !_privateModeEnabled.value
        _privateModeEnabled.value = next
        repository.setPrivateDefault(next)
    }

    fun selectCountry(country: CountryCode) {
        _selectedCountry.value = country
    }

    fun appendDigit(digit: String) {
        if (_dialedNumber.value.length < 24) {
            _dialedNumber.value += digit
        }
        playDtmfTone(digit.firstOrNull())
    }

    fun setDialedNumber(raw: String) {
        _dialedNumber.value = IranPhoneHelper.cleanDigits(raw).take(24)
    }

    fun backspace() {
        if (_dialedNumber.value.isNotEmpty()) {
            _dialedNumber.value = _dialedNumber.value.dropLast(1)
        }
    }

    fun clearDialedNumber() {
        _dialedNumber.value = ""
    }

    fun playDtmfTone(ch: Char?) {
        if (ch == null) return
        val tone = when (ch) {
            '0' -> ToneGenerator.TONE_DTMF_0
            '1' -> ToneGenerator.TONE_DTMF_1
            '2' -> ToneGenerator.TONE_DTMF_2
            '3' -> ToneGenerator.TONE_DTMF_3
            '4' -> ToneGenerator.TONE_DTMF_4
            '5' -> ToneGenerator.TONE_DTMF_5
            '6' -> ToneGenerator.TONE_DTMF_6
            '7' -> ToneGenerator.TONE_DTMF_7
            '8' -> ToneGenerator.TONE_DTMF_8
            '9' -> ToneGenerator.TONE_DTMF_9
            '*' -> ToneGenerator.TONE_DTMF_S
            '#' -> ToneGenerator.TONE_DTMF_P
            else -> return
        }
        runCatching { toneGenerator?.startTone(tone, 95) }
    }

    fun sendInCallDtmf(digit: Char) {
        playDtmfTone(digit)
        viewModelScope.launch {
            sipEngine.sendDtmfInfo(digit)
        }
    }

    fun showMessage(msg: String) {
        _snackbarMessage.value = msg
    }

    fun consumeMessage() {
        _snackbarMessage.value = null
    }

    fun requestPresetSetup(preset: SipProviderPreset) {
        _pendingPreset.value = preset
        _currentTab.value = AppTab.ACCOUNTS
    }

    fun consumePendingPreset() {
        _pendingPreset.value = null
    }

    fun saveAccount(account: SipAccountEntity, plainPassword: String, autoActivate: Boolean = true) {
        viewModelScope.launch {
            val savedId = repository.saveAccount(
                account.copy(isActive = autoActivate || account.isActive),
                plainPassword
            )
            if (autoActivate) {
                repository.activateAccount(savedId)
            }
            showMessage("حساب «${account.displayName}» با رمزنگاری محلی ذخیره شد.")
        }
    }

    fun decryptPassword(account: SipAccountEntity): String = repository.decryptPassword(account)

    fun activateAccount(account: SipAccountEntity) {
        viewModelScope.launch {
            sipEngine.disconnect()
            repository.activateAccount(account.id)
            showMessage("حساب فعال تغییر کرد: ${account.displayName}")
        }
    }

    fun deleteAccount(account: SipAccountEntity) {
        viewModelScope.launch {
            if (account.isActive) sipEngine.disconnect()
            repository.deleteAccount(account)
            showMessage("حساب حذف شد.")
        }
    }

    fun testActiveServerPing(targetAccount: SipAccountEntity? = activeAccount.value) {
        val acc = targetAccount ?: run {
            showMessage("ابتدا یک حساب SIP اضافه و فعال کنید.")
            return
        }
        if (_isPinging.value) return
        viewModelScope.launch {
            _isPinging.value = true
            _pingResult.value = sipEngine.pingServer(acc)
            _isPinging.value = false
        }
    }

    private var keepAliveJob: Job? = null

    fun connectActiveAccount() {
        val acc = activeAccount.value ?: run {
            showMessage("ابتدا یک حساب SIP اضافه کنید.")
            return
        }
        keepAliveJob?.cancel()
        viewModelScope.launch {
            val pwd = repository.decryptPassword(acc)
            val result = sipEngine.register(acc, pwd)
            if (result is SipRegistrationState.Registered) {
                showMessage("ثبت موفق در ${result.server} (${result.latencyMs}ms)")
                startKeepAliveLoop(acc, pwd)
            } else if (result is SipRegistrationState.Error) {
                showMessage(result.message)
            }
        }
    }

    private fun startKeepAliveLoop(acc: SipAccountEntity, pwd: String) {
        keepAliveJob?.cancel()
        keepAliveJob = viewModelScope.launch {
            var tick = 0
            while (isActive) {
                delay(25_000L)
                tick += 1
                if (tick % 4 == 0) {
                    if (_activeCall.value == null) {
                        sipEngine.register(acc, pwd, isRefresh = true)
                    }
                } else {
                    if (_activeCall.value == null) {
                        sipEngine.sendKeepAlive()
                    }
                }
            }
        }
    }

    fun disconnectAccount() {
        keepAliveJob?.cancel()
        keepAliveJob = null
        sipEngine.disconnect()
    }

    fun toggleMicDiagTest() {
        if (_isMicTesting.value) {
            rtpEngine.stopAll()
            _isMicTesting.value = false
        } else {
            _isMicTesting.value = true
            rtpEngine.startEchoLoopbackTest(viewModelScope, playBackToSpeaker = false)
        }
    }

    fun stopMicDiagTest() {
        if (_isMicTesting.value) {
            rtpEngine.stopAll()
            _isMicTesting.value = false
        }
    }

    fun startLocalEchoCall() {
        stopMicDiagTest()
        val callState = ActiveCallUiState(
            number = "Echo Test • G.711",
            contactName = "تست میکروفون و کُدک محلی",
            carrierLabel = "PCMU 8kHz Loopback",
            isPrivate = _privateModeEnabled.value,
            privacyMode = activeAccount.value?.privacyModeEnum() ?: PrivacyMode.ANONYMOUS_PRIVACY_ID,
            phase = CallPhase.EchoTest("صدای خود را از طریق کُدک واقعی G.711 می‌شنوید"),
            isEchoTest = true,
            isSpeakerOn = true
        )
        _activeCall.value = callState
        rtpEngine.isMuted = false
        rtpEngine.startEchoLoopbackTest(viewModelScope, playBackToSpeaker = true)
        startDurationTimer()
    }

    fun placeSipCall(numberOverride: String? = null, contactName: String = "", forcePrivate: Boolean? = null) {
        stopMicDiagTest()
        val acc = activeAccount.value ?: run {
            showMessage("حساب SIP فعالی وجود ندارد.")
            return
        }
        val raw = numberOverride ?: _dialedNumber.value
        val normalized = IranPhoneHelper.normalizeForSip(raw, _selectedCountry.value.code)
        if (normalized.isBlank()) {
            showMessage("لطفاً شماره مقصد یا آدرس SIP را وارد کنید.")
            return
        }

        val usePrivate = forcePrivate ?: _privateModeEnabled.value
        val privacyMode = if (usePrivate) acc.privacyModeEnum() else PrivacyMode.NORMAL
        val carrier = IranPhoneHelper.detectCarrierOrCity(normalized) ?: "مقصد بین‌المللی / SIP"
        val displayFormatted = IranPhoneHelper.formatForDisplay(normalized)

        val localRtpPort = runCatching { rtpEngine.prepareLocalPort() }.getOrDefault(0)
        rtpEngine.isMuted = false
        rtpEngine.setSpeakerphone(false)

        _activeCall.value = ActiveCallUiState(
            number = displayFormatted,
            contactName = contactName,
            carrierLabel = carrier,
            isPrivate = usePrivate,
            privacyMode = privacyMode,
            phase = CallPhase.Dialing("در حال آماده‌سازی INVITE...")
        )

        var activeRtpEndpoint: Pair<String, Int>? = null
        val password = repository.decryptPassword(acc)
        callJob?.cancel()
        callJob = viewModelScope.launch {
            sipEngine.placeCall(
                account = acc,
                password = password,
                targetNumber = normalized,
                privacyEnabled = usePrivate,
                privacyMode = privacyMode,
                localRtpPort = localRtpPort,
                onProgress = { text ->
                    _activeCall.value = _activeCall.value?.copy(phase = CallPhase.Dialing(text))
                },
                onRinging = {
                    _activeCall.value = _activeCall.value?.copy(
                        phase = CallPhase.Ringing("در حال زنگ خوردن...")
                    )
                },
                onEarlyMedia = { rtpHost, rtpPort, pt ->
                    val endpoint = rtpHost to rtpPort
                    if (rtpPort > 0 && activeRtpEndpoint != endpoint) {
                        activeRtpEndpoint = endpoint
                        rtpEngine.startRtpStream(
                            scope = viewModelScope,
                            remoteHost = rtpHost,
                            remotePort = rtpPort,
                            payloadType = pt
                        )
                    }
                },
                onAnswered = { session ->
                    val codec = if (session.negotiatedPayloadType == 8) "PCMA 8kHz" else "PCMU 8kHz"
                    _activeCall.value = _activeCall.value?.copy(
                        phase = CallPhase.Connected(
                            codecLabel = codec,
                            remoteRtp = "${session.remoteRtpHost}:${session.remoteRtpPort}"
                        )
                    )
                    startDurationTimer()
                    val endpoint = session.remoteRtpHost to session.remoteRtpPort
                    if (session.remoteRtpPort > 0 && activeRtpEndpoint != endpoint) {
                        activeRtpEndpoint = endpoint
                        rtpEngine.startRtpStream(
                            scope = viewModelScope,
                            remoteHost = session.remoteRtpHost,
                            remotePort = session.remoteRtpPort,
                            payloadType = session.negotiatedPayloadType
                        )
                    }
                },
                onFailed = { reason, code ->
                    stopDurationTimer()
                    rtpEngine.stopAll()
                    rtpEngine.closeSocket()
                    val outcome = if (code == 486) CallOutcome.BUSY else CallOutcome.FAILED
                    viewModelScope.launch {
                        logCallRecord(normalized, contactName, carrier, acc, usePrivate, privacyMode, outcome, reason, 0)
                    }
                    _activeCall.value = _activeCall.value?.copy(
                        phase = CallPhase.Ended(reason, isError = true)
                    )
                }
            )
        }
    }

    fun endActiveCall() {
        val current = _activeCall.value ?: return
        val elapsed = current.durationSeconds
        stopDurationTimer()
        callJob?.cancel()
        rtpEngine.stopAll()
        rtpEngine.closeSocket()

        if (current.isEchoTest) {
            viewModelScope.launch {
                repository.logCall(
                    CallLogEntity(
                        dialedNumber = "Echo Test",
                        contactName = "تست میکروفون و صدا",
                        carrierLabel = "G.711 PCMU",
                        accountName = "آزمایش محلی",
                        serverHost = "localhost",
                        wasPrivate = current.isPrivate,
                        privacyModeLabel = "آفلاین",
                        outcome = CallOutcome.ECHO_TEST.name,
                        statusDetail = "تست محلی انجام شد",
                        durationSeconds = elapsed
                    )
                )
            }
            _activeCall.value = null
            return
        }

        if (current.phase is CallPhase.Ended) {
            _activeCall.value = null
            return
        }

        viewModelScope.launch {
            sipEngine.hangup()
            val acc = activeAccount.value
            val outcome = if (current.phase is CallPhase.Connected) CallOutcome.CONNECTED else CallOutcome.NO_ANSWER
            if (acc != null) {
                logCallRecord(
                    number = current.number,
                    contactName = current.contactName,
                    carrier = current.carrierLabel,
                    account = acc,
                    wasPrivate = current.isPrivate,
                    privacyMode = current.privacyMode,
                    outcome = outcome,
                    detail = outcome.titleFa,
                    duration = elapsed
                )
            }
            _activeCall.value = null
        }
    }

    fun toggleMute() {
        val current = _activeCall.value ?: return
        val next = !current.isMuted
        rtpEngine.isMuted = next
        _activeCall.value = current.copy(isMuted = next)
    }

    fun toggleSpeaker() {
        val current = _activeCall.value ?: return
        val next = !current.isSpeakerOn
        rtpEngine.setSpeakerphone(next)
        _activeCall.value = current.copy(isSpeakerOn = next)
    }

    fun clearSignalLogs() {
        sipEngine.clearLogs()
    }

    fun deleteCallLog(id: Long) {
        viewModelScope.launch { repository.deleteCallLog(id) }
    }

    fun clearAllLogs() {
        viewModelScope.launch {
            repository.clearAllLogs()
            showMessage("تاریخچه تماس‌های برنامه پاک شد.")
        }
    }

    fun saveQuickContact(name: String, phone: String, note: String, preferPrivate: Boolean) {
        viewModelScope.launch {
            repository.saveContact(
                QuickContactEntity(
                    name = name.trim(),
                    phoneNumber = IranPhoneHelper.normalizeForSip(phone, _selectedCountry.value.code),
                    note = note.trim(),
                    preferPrivate = preferPrivate
                )
            )
            showMessage("مخاطب «${name.trim()}» اضافه شد.")
        }
    }

    fun deleteQuickContact(contact: QuickContactEntity) {
        viewModelScope.launch { repository.deleteContact(contact) }
    }

    fun dialFromHistory(number: String) {
        _dialedNumber.value = number
        _currentTab.value = AppTab.DIALER
    }

    private fun startDurationTimer() {
        timerJob?.cancel()
        timerJob = viewModelScope.launch {
            while (isActive) {
                delay(1000)
                val cur = _activeCall.value ?: break
                _activeCall.value = cur.copy(durationSeconds = cur.durationSeconds + 1)
            }
        }
    }

    private fun stopDurationTimer() {
        timerJob?.cancel()
        timerJob = null
    }

    private suspend fun logCallRecord(
        number: String,
        contactName: String,
        carrier: String,
        account: SipAccountEntity,
        wasPrivate: Boolean,
        privacyMode: PrivacyMode,
        outcome: CallOutcome,
        detail: String,
        duration: Int
    ) {
        repository.logCall(
            CallLogEntity(
                dialedNumber = number,
                contactName = contactName,
                carrierLabel = carrier,
                accountName = account.displayName,
                serverHost = account.serverHost,
                wasPrivate = wasPrivate,
                privacyModeLabel = if (wasPrivate) privacyMode.headerSummary else "عادی",
                outcome = outcome.name,
                statusDetail = detail,
                durationSeconds = duration
            )
        )
    }

    override fun onCleared() {
        super.onCleared()
        keepAliveJob?.cancel()
        stopDurationTimer()
        rtpEngine.stopAll()
        rtpEngine.closeSocket()
        sipEngine.disconnect()
        toneGenerator?.release()
    }
}
