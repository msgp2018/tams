package com.example.telecom

import com.example.data.local.PrivacyMode
import com.example.data.local.SipAccountEntity
import com.example.data.local.SipTransport
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.Inet4Address
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.NetworkInterface
import java.net.Socket
import java.net.SocketTimeoutException
import java.security.MessageDigest
import java.util.UUID
import javax.net.ssl.SSLSocket
import javax.net.ssl.SSLSocketFactory
import kotlin.random.Random

sealed class SipRegistrationState {
    data object Offline : SipRegistrationState()
    data class Connecting(val server: String) : SipRegistrationState()
    data class Registered(val server: String, val latencyMs: Long) : SipRegistrationState()
    data class Error(val message: String, val code: Int? = null) : SipRegistrationState()
}

data class PingResult(
    val success: Boolean,
    val statusLine: String,
    val latencyMs: Long,
    val transport: String,
    val server: String
)

data class SipCallSession(
    val callId: String,
    val targetUri: String,
    val requestUriForInDialog: String,
    val fromHeaderValue: String,
    val fromTag: String,
    val toTag: String = "",
    val cseq: Int = 1,
    val inviteBranch: String = "",
    val remoteRtpHost: String = "",
    val remoteRtpPort: Int = 0,
    val negotiatedPayloadType: Int = 0,
    val contactUri: String = "",
    val routeSet: List<String> = emptyList()
)

data class SipResponse(
    val statusCode: Int,
    val statusLine: String,
    val headers: Map<String, String>,
    val headerList: List<Pair<String, String>>,
    val body: String,
    val raw: String
)

private sealed class ParsedSipMessage {
    data class Response(val value: SipResponse) : ParsedSipMessage()
    data class Request(val method: String, val requestUri: String, val headers: Map<String, String>) : ParsedSipMessage()
}

/**
 * Pure-Kotlin RFC 3261 SIP signaling engine supporting UDP, TCP, and TLS,
 * Digest MD5 authentication (RFC 2617), OPTIONS reachability ping,
 * persistent REGISTER with NAT keep-alive, and INVITE with CLIR Private Number headers.
 */
class SipEngine {
    private val _regState = MutableStateFlow<SipRegistrationState>(SipRegistrationState.Offline)
    val regState: StateFlow<SipRegistrationState> = _regState.asStateFlow()

    private val _signalLogs = MutableStateFlow<List<String>>(emptyList())
    val signalLogs: StateFlow<List<String>> = _signalLogs.asStateFlow()

    private val socketMutex = Mutex()
    private var activeUdpSocket: DatagramSocket? = null
    private var activeTcpSocket: Socket? = null
    private var activeSession: SipCallSession? = null
    private var activeAccount: SipAccountEntity? = null
    private var activePassword: String = ""
    private var regCallId: String = ""
    private var regFromTag: String = ""
    private var regCseq: Int = 0
    private var publicIp: String? = null
    private var publicPort: Int? = null
    private var lastNetworkError: String? = null

    private fun log(msg: String) {
        _signalLogs.value = (_signalLogs.value + msg).takeLast(60)
    }

    fun clearLogs() {
        _signalLogs.value = emptyList()
    }

    fun getLocalIpAddress(): String {
        return runCatching {
            NetworkInterface.getNetworkInterfaces()?.toList()
                ?.filter { it.isUp && !it.isLoopback }
                ?.flatMap { it.inetAddresses.toList() }
                ?.firstOrNull { it is Inet4Address && !it.isLoopbackAddress }
                ?.hostAddress
                ?: "0.0.0.0"
        }.getOrDefault("0.0.0.0")
    }

    private fun getEffectiveLocalPort(transport: SipTransport, fallback: Int): Int {
        return when (transport) {
            SipTransport.UDP -> activeUdpSocket?.localPort?.takeIf { it > 0 } ?: fallback
            SipTransport.TCP, SipTransport.TLS -> activeTcpSocket?.localPort?.takeIf { it > 0 } ?: fallback
        }
    }

    private fun captureNatFromVia(viaHeader: String?) {
        if (viaHeader.isNullOrBlank()) return
        Regex("received=([0-9.]+)").find(viaHeader)?.groupValues?.getOrNull(1)?.let {
            if (it.isNotBlank() && it != "0.0.0.0") publicIp = it
        }
        Regex("rport=([0-9]+)").find(viaHeader)?.groupValues?.getOrNull(1)?.toIntOrNull()?.let {
            if (it > 0) publicPort = it
        }
    }

    private fun resolveContactEndpoint(transport: SipTransport, localIp: String, fallbackPort: Int): Pair<String, Int> {
        val ip = publicIp ?: localIp
        val localPort = getEffectiveLocalPort(transport, fallbackPort)
        // Use NAT-discovered rport when available, otherwise actual bound socket port
        val port = publicPort?.takeIf { it > 0 } ?: localPort
        return ip to port
    }

    private fun resolveViaEndpoint(transport: SipTransport, localIp: String, fallbackPort: Int): Pair<String, Int> {
        val ip = publicIp ?: localIp
        val port = getEffectiveLocalPort(transport, fallbackPort)
        return ip to port
    }

    suspend fun sendKeepAlive(): Boolean = withContext(Dispatchers.IO) {
        if (!socketMutex.tryLock()) return@withContext false
        try {
            val acc = activeAccount ?: return@withContext false
            val transport = acc.transportEnum()
            val crlf = "\r\n\r\n".toByteArray(Charsets.UTF_8)
            runCatching {
                if (transport == SipTransport.UDP) {
                    val sock = activeUdpSocket?.takeIf { !it.isClosed } ?: return@withContext false
                    sock.send(DatagramPacket(crlf, crlf.size, InetAddress.getByName(acc.serverHost.trim()), acc.port))
                } else {
                    val sock = activeTcpSocket?.takeIf { !it.isClosed && it.isConnected } ?: return@withContext false
                    sock.getOutputStream().write(crlf)
                    sock.getOutputStream().flush()
                }
                true
            }.getOrDefault(false)
        } finally {
            socketMutex.unlock()
        }
    }

    suspend fun pingServer(account: SipAccountEntity): PingResult = withContext(Dispatchers.IO) {
        val transport = account.transportEnum()
        val host = account.serverHost.trim()
        val domain = account.domain.ifBlank { host }.trim()
        val localIp = getLocalIpAddress()
        val callId = "ping-${UUID.randomUUID()}@$localIp"
        val branch = newBranch()
        val tag = Random.nextInt(10000, 99999).toString()

        val start = System.currentTimeMillis()
        log("→ OPTIONS $host:${account.port} (${transport.name})")
        val response = sendSingleRequest(host, account.port, transport, timeoutMs = 6000) { localPort ->
            buildString {
                append("OPTIONS sip:$domain SIP/2.0\r\n")
                append("Via: SIP/2.0/${transportName(transport)} $localIp:$localPort;branch=$branch;rport\r\n")
                append("Max-Forwards: 70\r\n")
                append("From: <sip:${account.username.ifBlank { "probe" }}@$domain>;tag=$tag\r\n")
                append("To: <sip:$domain>\r\n")
                append("Call-ID: $callId\r\n")
                append("CSeq: 1 OPTIONS\r\n")
                append("User-Agent: NedaPrivate/1.0\r\n")
                append("Accept: application/sdp\r\n")
                append("Content-Length: 0\r\n\r\n")
            }
        }
        val elapsed = System.currentTimeMillis() - start

        if (response != null) {
            log("← ${response.statusLine} (${elapsed}ms)")
            PingResult(
                success = true,
                statusLine = response.statusLine,
                latencyMs = elapsed,
                transport = transport.label,
                server = "$host:${account.port}"
            )
        } else {
            val errText = "پاسخی از سرور دریافت نشد (احتمال فیلتر پورت یا قطع اینترنت)"
            log("✕ $errText (${elapsed}ms)")
            PingResult(
                success = false,
                statusLine = errText,
                latencyMs = elapsed,
                transport = transport.label,
                server = "$host:${account.port}"
            )
        }
    }

    suspend fun register(
        account: SipAccountEntity,
        password: String,
        isRefresh: Boolean = false
    ): SipRegistrationState = withContext(Dispatchers.IO) {
        socketMutex.withLock {
            val host = account.serverHost.trim()
            val domain = account.domain.ifBlank { host }.trim()
            val transport = account.transportEnum()
            if (!isRefresh) {
                _regState.value = SipRegistrationState.Connecting("$host:${account.port}")
                log("→ شروع REGISTER به $host:${account.port} (${transport.name})")
                regCallId = ""
                regFromTag = ""
                regCseq = 0
                publicIp = null
                publicPort = null
            }

            val localIp = getLocalIpAddress()
            if (regCallId.isEmpty()) regCallId = "reg-${UUID.randomUUID()}@$localIp"
            if (regFromTag.isEmpty()) regFromTag = Random.nextInt(100000, 999999).toString()

            val callId = regCallId
            val fromTag = regFromTag
            regCseq += 1
            val firstCseq = regCseq

            val start = System.currentTimeMillis()
            val firstResp = sendAndAwaitMatching(
                host = host,
                port = account.port,
                transport = transport,
                expectedCallId = callId,
                expectedCseq = firstCseq,
                timeoutMs = 7000,
                allowSocketRebuild = true
            ) {
                val (cIp, cPort) = resolveContactEndpoint(transport, localIp, account.port)
                buildRegisterMessage(
                    account = account,
                    domain = domain,
                    transport = transport,
                    contactIp = cIp,
                    contactPort = cPort,
                    callId = callId,
                    fromTag = fromTag,
                    cseq = firstCseq,
                    authHeader = null
                )
            }

            if (firstResp == null) {
                val detail = lastNetworkError?.let { " ($it)" } ?: ""
                val err = SipRegistrationState.Error(
                    "عدم پاسخ از سرور $host:${account.port}$detail. پورت TCP/UDP 5060 یا اتصال اینترنت را بررسی کنید."
                )
                _regState.value = err
                log("✕ خطای شبکه: پاسخی دریافت نشد$detail")
                return@withContext err
            }

            captureNatFromVia(firstResp.headers["via"])
            if (!isRefresh) log("← ${firstResp.statusLine}")

            val finalResp = if (firstResp.statusCode == 401 || firstResp.statusCode == 407) {
                val challengeHeader = firstResp.headers["www-authenticate"]
                    ?: firstResp.headers["proxy-authenticate"]
                val headerName = if (firstResp.statusCode == 401) "Authorization" else "Proxy-Authorization"
                val auth = challengeHeader?.let {
                    buildDigestAuthHeader(
                        headerName = headerName,
                        challenge = it,
                        method = "REGISTER",
                        uri = "sip:$domain",
                        username = account.username.trim(),
                        password = password
                    )
                }

                if (auth == null) {
                    val err = SipRegistrationState.Error("سرور چالش احراز هویت نامعتبر ارسال کرد.", firstResp.statusCode)
                    _regState.value = err
                    return@withContext err
                }

                regCseq += 1
                val secondCseq = regCseq
                val (uIp, uPort) = resolveContactEndpoint(transport, localIp, account.port)
                if (!isRefresh) log("→ ارسال REGISTER با Digest MD5 (NAT $uIp:$uPort)")
                val secondResp = sendAndAwaitMatching(
                    host = host,
                    port = account.port,
                    transport = transport,
                    expectedCallId = callId,
                    expectedCseq = secondCseq,
                    timeoutMs = 7000,
                    allowSocketRebuild = true
                ) {
                    val (cIp, cPort) = resolveContactEndpoint(transport, localIp, account.port)
                    buildRegisterMessage(
                        account = account,
                        domain = domain,
                        transport = transport,
                        contactIp = cIp,
                        contactPort = cPort,
                        callId = callId,
                        fromTag = fromTag,
                        cseq = secondCseq,
                        authHeader = auth
                    )
                }
                if (secondResp != null) {
                    captureNatFromVia(secondResp.headers["via"])
                    if (!isRefresh) log("← ${secondResp.statusLine}")
                }
                secondResp
            } else {
                firstResp
            }

            val elapsed = System.currentTimeMillis() - start
            when {
                finalResp == null -> {
                    val err = SipRegistrationState.Error("قطع ارتباط حین احراز هویت با سرور")
                    _regState.value = err
                    err
                }
                finalResp.statusCode in 200..299 -> {
                    activeAccount = account
                    activePassword = password
                    val ok = SipRegistrationState.Registered("$host:${account.port}", elapsed)
                    _regState.value = ok
                    if (!isRefresh) log("✓ ثبت موفقیت‌آمیز (آنلاین) • ${elapsed}ms")
                    ok
                }
                finalResp.statusCode == 403 -> {
                    val err = SipRegistrationState.Error("نام کاربری یا رمز عبور SIP اشتباه است (403 Forbidden).", 403)
                    _regState.value = err
                    err
                }
                else -> {
                    val err = SipRegistrationState.Error("پاسخ سرور: ${finalResp.statusLine}", finalResp.statusCode)
                    _regState.value = err
                    err
                }
            }
        }
    }

    fun disconnect() {
        runCatching { activeUdpSocket?.close() }
        runCatching { activeTcpSocket?.close() }
        activeUdpSocket = null
        activeTcpSocket = null
        activeSession = null
        regCallId = ""
        regFromTag = ""
        regCseq = 0
        publicIp = null
        publicPort = null
        _regState.value = SipRegistrationState.Offline
        log("• اتصال SIP قطع شد")
    }

    /**
     * Sends a real RFC 3261 SIP INVITE with full provisional (100/180/183) + Digest auth (401/407)
     * state machine, automatic international prefix retry (E.164 +98 -> 0098 -> 98), and early media SDP hook.
     */
    suspend fun placeCall(
        account: SipAccountEntity,
        password: String,
        targetNumber: String,
        privacyEnabled: Boolean,
        privacyMode: PrivacyMode,
        localRtpPort: Int,
        onProgress: (String) -> Unit,
        onRinging: () -> Unit,
        onEarlyMedia: (host: String, port: Int, payloadType: Int) -> Unit = { _, _, _ -> },
        onAnswered: (SipCallSession) -> Unit,
        onFailed: (String, Int?) -> Unit
    ) = withContext(Dispatchers.IO) {
        socketMutex.withLock {
            val host = account.serverHost.trim()
            val domain = account.domain.ifBlank { host }.trim()
            val transport = account.transportEnum()
            val localIp = getLocalIpAddress()

            activeAccount = account
            activePassword = password

            val isServiceShortCode = targetNumber.all(Char::isDigit) && targetNumber.length <= 5
            val isZadarma = account.providerKey.equals("zadarma", ignoreCase = true) ||
                host.contains("zadarma", ignoreCase = true)

            // For provider echo/service short codes (e.g. Zadarma 4444), use normal account identity
            val effectiveMode = when {
                isServiceShortCode -> PrivacyMode.NORMAL
                privacyEnabled -> privacyMode
                else -> PrivacyMode.NORMAL
            }

            // Build ordered destination candidates for international numbers (e.g. +98... -> 0098... -> 98...)
            val candidates = buildDialCandidates(targetNumber, effectiveMode, isServiceShortCode, isZadarma)
            if (candidates.isEmpty()) {
                onFailed("شماره مقصد معتبر نیست.", null)
                return@withContext
            }

            var finalResult: InviteAttemptResult? = null
            for ((index, dialTarget) in candidates.withIndex()) {
                val targetUri = if (dialTarget.contains("@")) {
                    if (dialTarget.startsWith("sip:")) dialTarget else "sip:$dialTarget"
                } else {
                    "sip:$dialTarget@$domain"
                }

                if (index == 0) {
                    onProgress("در حال ارسال INVITE (${if (effectiveMode != PrivacyMode.NORMAL) "Private/CLIR" else "عادی"})...")
                } else {
                    log("↻ تلاش مجدد با فرمت جایگزین: $targetUri")
                    onProgress("تلاش مجدد با فرمت $dialTarget...")
                }

                val attempt = executeInviteTransaction(
                    account = account,
                    password = password,
                    host = host,
                    domain = domain,
                    transport = transport,
                    localIp = localIp,
                    targetUri = targetUri,
                    effectiveMode = effectiveMode,
                    forceAccountFromUser = isZadarma || index > 0,
                    localRtpPort = localRtpPort,
                    onProgress = onProgress,
                    onRinging = onRinging,
                    onEarlyMedia = onEarlyMedia
                )
                finalResult = attempt

                val code = attempt.response?.statusCode
                if (code == null || code in 200..299) break
                // Retry next dialing format only on number-format rejections
                val isFormatRejection = code == 400 || code == 404 || code == 484
                if (!isFormatRejection || index == candidates.lastIndex) break
            }

            val result = finalResult ?: run {
                onFailed("خطای داخلی در ارسال درخواست تماس.", null)
                return@withContext
            }
            val response = result.response
            if (response == null) {
                val detail = lastNetworkError?.let { " ($it)" } ?: ""
                val msg = "سرور SIP به درخواست تماس پاسخ نداد$detail."
                log("✕ $msg")
                onFailed(msg, null)
                return@withContext
            }

            val session = result.session
            if (response.statusCode in 200..299) {
                val toTag = extractTag(response.headers["to"])
                val remoteContactUri = extractSipUri(response.headers["contact"]) ?: session.targetUri
                val routeSet = response.headerList
                    .filter { it.first == "record-route" }
                    .map { it.second }
                    .reversed()
                val (rtpHost, rtpPort, pt) = parseSdpRemote(response.body, host)
                val confirmed = session.copy(
                    toTag = toTag,
                    requestUriForInDialog = remoteContactUri,
                    remoteRtpHost = rtpHost,
                    remoteRtpPort = rtpPort,
                    negotiatedPayloadType = pt,
                    contactUri = remoteContactUri,
                    routeSet = routeSet
                )
                activeSession = confirmed
                // RFC 3261 §13.2.2.4: ACK for 2xx uses a new branch and remote Contact URI
                sendAck(
                    account = account,
                    requestUri = remoteContactUri,
                    fromHeaderValue = confirmed.fromHeaderValue,
                    transport = transport,
                    localIp = localIp,
                    callId = confirmed.callId,
                    toUri = confirmed.targetUri,
                    toTag = toTag,
                    cseq = confirmed.cseq,
                    branch = newBranch(),
                    routeSet = routeSet
                )
                log("✓ تماس برقرار شد | RTP $rtpHost:$rtpPort (PT=$pt)")
                onAnswered(confirmed)
            } else {
                val msg = mapFailureMessage(
                    code = response.statusCode,
                    statusLine = response.statusLine,
                    transport = transport,
                    privacyActive = effectiveMode != PrivacyMode.NORMAL,
                    isZadarma = isZadarma
                )
                log("✕ $msg")
                activeSession = null
                onFailed(msg, response.statusCode)
            }
        }
    }

    private data class InviteAttemptResult(
        val session: SipCallSession,
        val response: SipResponse?
    )

    private fun executeInviteTransaction(
        account: SipAccountEntity,
        password: String,
        host: String,
        domain: String,
        transport: SipTransport,
        localIp: String,
        targetUri: String,
        effectiveMode: PrivacyMode,
        forceAccountFromUser: Boolean,
        localRtpPort: Int,
        onProgress: (String) -> Unit,
        onRinging: () -> Unit,
        onEarlyMedia: (host: String, port: Int, payloadType: Int) -> Unit
    ): InviteAttemptResult {
        val callId = "call-${UUID.randomUUID()}@$localIp"
        val fromTag = Random.nextInt(100000, 999999).toString()
        val fromHeaderValue = buildFromHeaderValue(account, domain, fromTag, effectiveMode, forceAccountFromUser)
        val firstBranch = newBranch()
        var session = SipCallSession(
            callId = callId,
            targetUri = targetUri,
            requestUriForInDialog = targetUri,
            fromHeaderValue = fromHeaderValue,
            fromTag = fromTag,
            cseq = 1,
            inviteBranch = firstBranch
        )
        activeSession = session

        log("→ INVITE $targetUri | ${transport.name} | Privacy=${effectiveMode.name}")

        // Step 1: Send initial INVITE (cseq 1)
        val firstSent = sendAndAwaitMatching(
            host = host,
            port = account.port,
            transport = transport,
            expectedCallId = callId,
            expectedCseq = 1,
            timeoutMs = 12000,
            allowSocketRebuild = true
        ) {
            val (cIp, cPort) = resolveContactEndpoint(transport, localIp, account.port)
            val (vIp, vPort) = resolveViaEndpoint(transport, localIp, account.port)
            val sdp = buildSdpOffer(cIp, localRtpPort)
            buildInviteMessage(
                account = account,
                domain = domain,
                targetUri = targetUri,
                fromHeaderValue = fromHeaderValue,
                transport = transport,
                viaIp = vIp,
                viaPort = vPort,
                contactIp = cIp,
                contactPort = cPort,
                branch = firstBranch,
                callId = callId,
                cseq = 1,
                sdp = sdp,
                privacyMode = effectiveMode,
                authHeader = null
            )
        } ?: return InviteAttemptResult(session, null)

        captureNatFromVia(firstSent.headers["via"])
        // Step 2: Advance through ALL 1xx provisional responses (e.g. 100 Trying) BEFORE checking 401/407!
        var response = consumeProvisionals(
            initial = firstSent,
            host = host,
            transport = transport,
            expectedCallId = callId,
            expectedCseq = 1,
            onProgress = onProgress,
            onRinging = onRinging,
            onEarlyMedia = onEarlyMedia
        )

        // Step 3: Handle 401 Unauthorized / 407 Proxy Authentication Required
        if (response.statusCode == 401 || response.statusCode == 407) {
            // RFC 3261 §17.1.1.3: ACK non-2xx with the same branch as the INVITE
            sendAck(
                account = account,
                requestUri = targetUri,
                fromHeaderValue = fromHeaderValue,
                transport = transport,
                localIp = localIp,
                callId = callId,
                toUri = targetUri,
                toTag = extractTag(response.headers["to"]),
                cseq = 1,
                branch = firstBranch,
                routeSet = emptyList()
            )

            val challenge = response.headers["www-authenticate"] ?: response.headers["proxy-authenticate"]
            val headerName = if (response.statusCode == 401) "Authorization" else "Proxy-Authorization"
            val auth = challenge?.let {
                buildDigestAuthHeader(headerName, it, "INVITE", targetUri, account.username.trim(), password)
            } ?: return InviteAttemptResult(session, response)

            onProgress("در حال احراز هویت تماس...")
            val authBranch = newBranch()
            session = session.copy(cseq = 2, inviteBranch = authBranch)
            activeSession = session

            log("→ ارسال مجدد INVITE با احراز هویت Digest (CSeq 2)")
            val authResp = sendAndAwaitMatching(
                host = host,
                port = account.port,
                transport = transport,
                expectedCallId = callId,
                expectedCseq = 2,
                timeoutMs = 15000,
                allowSocketRebuild = false
            ) {
                val (cIp, cPort) = resolveContactEndpoint(transport, localIp, account.port)
                val (vIp, vPort) = resolveViaEndpoint(transport, localIp, account.port)
                val sdp = buildSdpOffer(cIp, localRtpPort)
                buildInviteMessage(
                    account = account,
                    domain = domain,
                    targetUri = targetUri,
                    fromHeaderValue = fromHeaderValue,
                    transport = transport,
                    viaIp = vIp,
                    viaPort = vPort,
                    contactIp = cIp,
                    contactPort = cPort,
                    branch = authBranch,
                    callId = callId,
                    cseq = 2,
                    sdp = sdp,
                    privacyMode = effectiveMode,
                    authHeader = auth
                )
            } ?: return InviteAttemptResult(session, null)

            captureNatFromVia(authResp.headers["via"])
            response = consumeProvisionals(
                initial = authResp,
                host = host,
                transport = transport,
                expectedCallId = callId,
                expectedCseq = 2,
                onProgress = onProgress,
                onRinging = onRinging,
                onEarlyMedia = onEarlyMedia
            )
        }

        // ACK final non-2xx responses with the INVITE's own branch
        if (response.statusCode !in 200..299) {
            sendAck(
                account = account,
                requestUri = targetUri,
                fromHeaderValue = fromHeaderValue,
                transport = transport,
                localIp = localIp,
                callId = callId,
                toUri = targetUri,
                toTag = extractTag(response.headers["to"]),
                cseq = session.cseq,
                branch = session.inviteBranch,
                routeSet = emptyList()
            )
        }

        return InviteAttemptResult(session, response)
    }

    private fun consumeProvisionals(
        initial: SipResponse,
        host: String,
        transport: SipTransport,
        expectedCallId: String,
        expectedCseq: Int,
        onProgress: (String) -> Unit,
        onRinging: () -> Unit,
        onEarlyMedia: (host: String, port: Int, payloadType: Int) -> Unit
    ): SipResponse {
        var current = initial
        var earlyMediaStarted = false
        log("← ${current.statusLine}")

        var attempts = 0
        while (current.statusCode in 100..199 && attempts < 20) {
            when (current.statusCode) {
                180 -> {
                    onRinging()
                    onProgress("در حال زنگ خوردن (180 Ringing)...")
                }
                183 -> {
                    onRinging()
                    onProgress("در حال برقراری و دریافت بوق آزاد (183)...")
                    if (!earlyMediaStarted && current.body.contains("m=audio")) {
                        val (rtpHost, rtpPort, pt) = parseSdpRemote(current.body, host)
                        if (rtpPort > 0) {
                            earlyMediaStarted = true
                            log("♪ Early Media RTP $rtpHost:$rtpPort (PT=$pt)")
                            onEarlyMedia(rtpHost, rtpPort, pt)
                        }
                    }
                }
                else -> onProgress("در حال مسیریابی تماس (${current.statusCode})...")
            }
            val next = readNextMatchingResponse(
                transport = transport,
                expectedCallId = expectedCallId,
                expectedCseq = expectedCseq,
                timeoutMs = if (current.statusCode >= 180) 30_000 else 15_000
            ) ?: break
            current = next
            log("← ${current.statusLine}")
            attempts++
        }
        return current
    }

    private fun buildDialCandidates(
        targetNumber: String,
        effectiveMode: PrivacyMode,
        isServiceShortCode: Boolean,
        isZadarma: Boolean
    ): List<String> {
        val base = if (
            effectiveMode == PrivacyMode.CLIR_PREFIX_STAR31 &&
            !isServiceShortCode &&
            !isZadarma &&
            !targetNumber.startsWith("*31#")
        ) {
            "*31#$targetNumber"
        } else {
            targetNumber
        }

        if (base.contains("@") || isServiceShortCode) return listOf(base)

        val candidates = mutableListOf<String>()
        if (isZadarma && base.startsWith("+")) {
            // Zadarma prefers digits-only E.164 (98912...) or 00 prefix (0098912...) before +98
            candidates.add(base.drop(1))
            candidates.add("00" + base.drop(1))
            candidates.add(base)
        } else if (base.startsWith("+")) {
            candidates.add(base)
            candidates.add("00" + base.drop(1))
            candidates.add(base.drop(1))
        } else {
            candidates.add(base)
        }
        return candidates.distinct()
    }

    private fun mapFailureMessage(
        code: Int,
        statusLine: String,
        transport: SipTransport,
        privacyActive: Boolean,
        isZadarma: Boolean
    ): String {
        return when (code) {
            401, 407 -> "احراز هویت تماس رد شد ($code). رمز SIP (متفاوت از رمز ورود سایت) را بررسی کنید."
            402 -> "اعتبار حساب کافی نیست (402 Payment Required)."
            403 -> if (privacyActive) {
                "دسترسی تماس رد شد (403 Forbidden). احتمالاً سرور یا اپراتور اجازه حالت شماره مخفی (Privacy: id) نمی‌دهد؛ یک‌بار با حالت عادی تست کنید."
            } else {
                "دسترسی تماس خروجی مسدود است (403 Forbidden — اعتبار یا مجوز کشور مقصد را در پنل بررسی کنید)."
            }
            404 -> if (privacyActive) {
                "شماره یا هدر شماره مخفی پذیرفته نشد (404 Not Found). اگر 4444 جواب می‌دهد ولی این شماره نه، حالت عادی را تست کنید."
            } else {
                "مقصد یافت نشد (404 Not Found). فرمت شماره (مثلاً 98912... یا 0098912...) را بررسی کنید."
            }
            480 -> "مخاطب در دسترس نیست یا مسیر مسدود است (480 Temporarily Unavailable)."
            484 -> "شماره مقصد ناقص است (484 Address Incomplete)."
            486 -> "طرف مقابل اشغال است (486 Busy Here)."
            487 -> "تماس لغو شد (487 Request Terminated)."
            488 -> if (transport == SipTransport.TLS) {
                "عدم تطابق رمزگذاری صدا (488 Not Acceptable Here). پروتکل را از TLS به TCP یا UDP پورت 5060 تغییر دهید."
            } else {
                "عدم تطابق کُدک صدا (488 Not Acceptable Here)."
            }
            503 -> if (isZadarma) {
                "مسیر مخابراتی Zadarma به این مقصد فعلاً در دسترس نیست (503 Service Unavailable)."
            } else {
                "سرویس موقتاً در دسترس نیست (503 Service Unavailable)."
            }
            603 -> "تماس توسط سرور یا اپراتور مقصد رد شد (603 Decline)."
            else -> "سرور تماس را رد کرد: $statusLine"
        }
    }

    suspend fun hangup() = withContext(Dispatchers.IO) {
        val session = activeSession ?: return@withContext
        val account = activeAccount ?: return@withContext
        val transport = account.transportEnum()
        val localIp = getLocalIpAddress()
        val (vIp, vPort) = resolveViaEndpoint(transport, localIp, account.port)
        val isEstablished = session.toTag.isNotEmpty()
        val method = if (isEstablished) "BYE" else "CANCEL"
        val nextCseq = if (method == "BYE") session.cseq + 1 else session.cseq
        val branch = if (method == "BYE") newBranch() else session.inviteBranch.ifBlank { newBranch() }
        val reqUri = if (method == "BYE") session.requestUriForInDialog else session.targetUri

        val msg = buildString {
            append("$method $reqUri SIP/2.0\r\n")
            append("Via: SIP/2.0/${transportName(transport)} $vIp:$vPort;branch=$branch;rport\r\n")
            append("Max-Forwards: 70\r\n")
            if (method == "BYE") {
                session.routeSet.forEach { append("Route: $it\r\n") }
            }
            append("From: ${session.fromHeaderValue}\r\n")
            val toTagPart = if (session.toTag.isNotEmpty()) ";tag=${session.toTag}" else ""
            append("To: <${session.targetUri}>$toTagPart\r\n")
            append("Call-ID: ${session.callId}\r\n")
            append("CSeq: $nextCseq $method\r\n")
            append("Content-Length: 0\r\n\r\n")
        }
        log("→ $method $reqUri")
        runCatching { writeToActiveSocket(transport, account.serverHost.trim(), account.port, msg) }
        activeSession = null
    }

    suspend fun sendDtmfInfo(digit: Char) = withContext(Dispatchers.IO) {
        val session = activeSession ?: return@withContext
        val account = activeAccount ?: return@withContext
        val transport = account.transportEnum()
        val localIp = getLocalIpAddress()
        val (vIp, vPort) = resolveViaEndpoint(transport, localIp, account.port)
        val branch = newBranch()
        val body = "Signal=$digit\r\nDuration=160\r\n"
        val nextCseq = session.cseq + 1
        activeSession = session.copy(cseq = nextCseq)

        val msg = buildString {
            append("INFO ${session.requestUriForInDialog} SIP/2.0\r\n")
            append("Via: SIP/2.0/${transportName(transport)} $vIp:$vPort;branch=$branch;rport\r\n")
            append("Max-Forwards: 70\r\n")
            session.routeSet.forEach { append("Route: $it\r\n") }
            append("From: ${session.fromHeaderValue}\r\n")
            val toTagPart = if (session.toTag.isNotEmpty()) ";tag=${session.toTag}" else ""
            append("To: <${session.targetUri}>$toTagPart\r\n")
            append("Call-ID: ${session.callId}\r\n")
            append("CSeq: $nextCseq INFO\r\n")
            append("Content-Type: application/dtmf-relay\r\n")
            append("Content-Length: ${body.toByteArray().size}\r\n\r\n")
            append(body)
        }
        log("→ DTMF INFO '$digit'")
        runCatching { writeToActiveSocket(transport, account.serverHost.trim(), account.port, msg) }
    }

    private fun buildFromHeaderValue(
        account: SipAccountEntity,
        domain: String,
        fromTag: String,
        privacyMode: PrivacyMode,
        forceAccountFromUser: Boolean
    ): String {
        val user = account.username.trim().ifBlank { "user" }
        return when {
            privacyMode == PrivacyMode.ANONYMOUS_PRIVACY_ID && forceAccountFromUser ->
                "\"Anonymous\" <sip:$user@$domain>;tag=$fromTag"
            privacyMode == PrivacyMode.ANONYMOUS_PRIVACY_ID ->
                "\"Anonymous\" <sip:anonymous@anonymous.invalid>;tag=$fromTag"
            privacyMode == PrivacyMode.PRIVACY_HEADER_ONLY || privacyMode == PrivacyMode.CLIR_PREFIX_STAR31 ->
                "<sip:$user@$domain>;tag=$fromTag"
            else -> {
                val display = account.callerIdDisplay.ifBlank { user }
                "\"$display\" <sip:$user@$domain>;tag=$fromTag"
            }
        }
    }

    private fun buildRegisterMessage(
        account: SipAccountEntity,
        domain: String,
        transport: SipTransport,
        contactIp: String,
        contactPort: Int,
        callId: String,
        fromTag: String,
        cseq: Int,
        authHeader: String?
    ): String {
        val branch = newBranch()
        val user = account.username.trim().ifBlank { "user" }
        return buildString {
            append("REGISTER sip:$domain SIP/2.0\r\n")
            append("Via: SIP/2.0/${transportName(transport)} $contactIp:$contactPort;branch=$branch;rport\r\n")
            append("Max-Forwards: 70\r\n")
            append("From: <sip:$user@$domain>;tag=$fromTag\r\n")
            append("To: <sip:$user@$domain>\r\n")
            append("Call-ID: $callId\r\n")
            append("CSeq: $cseq REGISTER\r\n")
            append("Contact: <sip:$user@$contactIp:$contactPort;transport=${transport.name.lowercase()}>;expires=300\r\n")
            append("Expires: 300\r\n")
            if (authHeader != null) append("$authHeader\r\n")
            append("User-Agent: NedaPrivate/1.0\r\n")
            append("Content-Length: 0\r\n\r\n")
        }
    }

    private fun buildInviteMessage(
        account: SipAccountEntity,
        domain: String,
        targetUri: String,
        fromHeaderValue: String,
        transport: SipTransport,
        viaIp: String,
        viaPort: Int,
        contactIp: String,
        contactPort: Int,
        branch: String,
        callId: String,
        cseq: Int,
        sdp: String,
        privacyMode: PrivacyMode,
        authHeader: String?
    ): String {
        val user = account.username.trim().ifBlank { "user" }
        val sdpBytes = sdp.toByteArray(Charsets.UTF_8)
        return buildString {
            append("INVITE $targetUri SIP/2.0\r\n")
            append("Via: SIP/2.0/${transportName(transport)} $viaIp:$viaPort;branch=$branch;rport\r\n")
            append("Max-Forwards: 70\r\n")
            append("From: $fromHeaderValue\r\n")
            append("To: <$targetUri>\r\n")
            append("Call-ID: $callId\r\n")
            append("CSeq: $cseq INVITE\r\n")
            append("Contact: <sip:$user@$contactIp:$contactPort;transport=${transport.name.lowercase()}>\r\n")
            if (privacyMode != PrivacyMode.NORMAL) {
                append("Privacy: id\r\n")
                append("P-Asserted-Identity: <sip:$user@$domain>\r\n")
                append("P-Preferred-Identity: <sip:$user@$domain>\r\n")
            }
            if (authHeader != null) append("$authHeader\r\n")
            append("User-Agent: NedaPrivate/1.0\r\n")
            append("Allow: INVITE, ACK, CANCEL, BYE, OPTIONS, INFO\r\n")
            append("Content-Type: application/sdp\r\n")
            append("Content-Length: ${sdpBytes.size}\r\n\r\n")
            append(sdp)
        }
    }

    private fun buildSdpOffer(localIp: String, localRtpPort: Int): String {
        val sessionId = System.currentTimeMillis() / 1000
        return buildString {
            append("v=0\r\n")
            append("o=- $sessionId $sessionId IN IP4 $localIp\r\n")
            append("s=NedaPrivate\r\n")
            append("c=IN IP4 $localIp\r\n")
            append("t=0 0\r\n")
            append("m=audio $localRtpPort RTP/AVP 0 8 101\r\n")
            append("a=rtpmap:0 PCMU/8000\r\n")
            append("a=rtpmap:8 PCMA/8000\r\n")
            append("a=rtpmap:101 telephone-event/8000\r\n")
            append("a=fmtp:101 0-16\r\n")
            append("a=sendrecv\r\n")
        }
    }

    private fun sendAck(
        account: SipAccountEntity,
        requestUri: String,
        fromHeaderValue: String,
        transport: SipTransport,
        localIp: String,
        callId: String,
        toUri: String,
        toTag: String,
        cseq: Int,
        branch: String,
        routeSet: List<String>
    ) {
        val (vIp, vPort) = resolveViaEndpoint(transport, localIp, account.port)
        val toTagPart = if (toTag.isNotEmpty()) ";tag=$toTag" else ""
        val ack = buildString {
            append("ACK $requestUri SIP/2.0\r\n")
            append("Via: SIP/2.0/${transportName(transport)} $vIp:$vPort;branch=$branch;rport\r\n")
            append("Max-Forwards: 70\r\n")
            routeSet.forEach { append("Route: $it\r\n") }
            append("From: $fromHeaderValue\r\n")
            append("To: <$toUri>$toTagPart\r\n")
            append("Call-ID: $callId\r\n")
            append("CSeq: $cseq ACK\r\n")
            append("Content-Length: 0\r\n\r\n")
        }
        runCatching { writeToActiveSocket(transport, account.serverHost.trim(), account.port, ack) }
    }

    private fun sendSingleRequest(
        host: String,
        port: Int,
        transport: SipTransport,
        timeoutMs: Int,
        buildMessage: (localPort: Int) -> String
    ): SipResponse? {
        return runCatching {
            when (transport) {
                SipTransport.UDP -> {
                    DatagramSocket().use { socket ->
                        socket.soTimeout = timeoutMs
                        val bytes = buildMessage(socket.localPort).toByteArray(Charsets.UTF_8)
                        val addr = InetAddress.getByName(host)
                        socket.send(DatagramPacket(bytes, bytes.size, addr, port))
                        val buf = ByteArray(8192)
                        val resp = DatagramPacket(buf, buf.size)
                        socket.receive(resp)
                        (parseSipMessage(String(resp.data, 0, resp.length, Charsets.UTF_8)) as? ParsedSipMessage.Response)?.value
                    }
                }
                SipTransport.TCP -> {
                    Socket().use { socket ->
                        socket.soTimeout = timeoutMs
                        socket.connect(InetSocketAddress(host, port), timeoutMs)
                        val bytes = buildMessage(socket.localPort).toByteArray(Charsets.UTF_8)
                        val out = socket.getOutputStream()
                        out.write(bytes)
                        out.flush()
                        (readSipFromStream(socket.getInputStream()) as? ParsedSipMessage.Response)?.value
                    }
                }
                SipTransport.TLS -> {
                    val factory = SSLSocketFactory.getDefault() as SSLSocketFactory
                    (factory.createSocket() as SSLSocket).use { socket ->
                        socket.soTimeout = timeoutMs
                        socket.connect(InetSocketAddress(host, port), timeoutMs)
                        socket.startHandshake()
                        val bytes = buildMessage(socket.localPort).toByteArray(Charsets.UTF_8)
                        val out = socket.getOutputStream()
                        out.write(bytes)
                        out.flush()
                        (readSipFromStream(socket.getInputStream()) as? ParsedSipMessage.Response)?.value
                    }
                }
            }
        }.getOrNull()
    }

    private fun sendAndAwaitMatching(
        host: String,
        port: Int,
        transport: SipTransport,
        expectedCallId: String,
        expectedCseq: Int,
        timeoutMs: Int,
        allowSocketRebuild: Boolean,
        buildMessage: () -> String
    ): SipResponse? {
        lastNetworkError = null
        val maxAttempts = if (allowSocketRebuild) 2 else 1
        for (attempt in 0 until maxAttempts) {
            val result = try {
                when (transport) {
                    SipTransport.UDP -> {
                        val socket = activeUdpSocket?.takeIf { !it.isClosed }
                            ?: DatagramSocket().also { activeUdpSocket = it }
                        socket.soTimeout = timeoutMs
                        val bytes = buildMessage().toByteArray(Charsets.UTF_8)
                        socket.send(DatagramPacket(bytes, bytes.size, InetAddress.getByName(host), port))
                        readNextMatchingResponse(transport, expectedCallId, expectedCseq, timeoutMs)
                    }
                    SipTransport.TCP, SipTransport.TLS -> {
                        val socket = activeTcpSocket?.takeIf { !it.isClosed && it.isConnected }
                            ?: openNewTcpSocket(host, port, transport, timeoutMs).also {
                                activeTcpSocket = it
                            }
                        socket.soTimeout = timeoutMs
                        val bytes = buildMessage().toByteArray(Charsets.UTF_8)
                        val out = socket.getOutputStream()
                        out.write(bytes)
                        out.flush()
                        readNextMatchingResponse(transport, expectedCallId, expectedCseq, timeoutMs)
                    }
                }
            } catch (e: Exception) {
                lastNetworkError = "${e.javaClass.simpleName}: ${e.message ?: "no detail"}"
                log("⚠ تلاش ${attempt + 1} ناموفق: $lastNetworkError")
                null
            }

            if (result != null) return result

            if (attempt + 1 < maxAttempts) {
                if (transport == SipTransport.UDP) {
                    runCatching { activeUdpSocket?.close() }
                    activeUdpSocket = null
                } else {
                    runCatching { activeTcpSocket?.close() }
                    activeTcpSocket = null
                }
                if (lastNetworkError == null) {
                    lastNetworkError = "EOF / پاسخ خالی از سرور"
                }
                log("↻ بازسازی اتصال ${transport.name} و تلاش مجدد...")
            }
        }
        return null
    }

    private fun readNextMatchingResponse(
        transport: SipTransport,
        expectedCallId: String,
        expectedCseq: Int,
        timeoutMs: Int
    ): SipResponse? {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (true) {
            val remaining = (deadline - System.currentTimeMillis()).toInt()
            if (remaining <= 0) {
                lastNetworkError = "زمان پاسخ به پایان رسید (Timeout)"
                return null
            }

            val sliceTimeout = minOf(remaining, 1500)
            val parsed = try {
                if (transport == SipTransport.UDP) {
                    val sock = activeUdpSocket?.takeIf { !it.isClosed } ?: return null
                    sock.soTimeout = sliceTimeout
                    val buf = ByteArray(8192)
                    val packet = DatagramPacket(buf, buf.size)
                    sock.receive(packet)
                    val raw = String(packet.data, 0, packet.length, Charsets.UTF_8)
                    if (raw.isBlank()) continue
                    parseSipMessage(raw)
                } else {
                    val sock = activeTcpSocket?.takeIf { !it.isClosed && it.isConnected } ?: return null
                    sock.soTimeout = sliceTimeout
                    readSipFromStream(sock.getInputStream()) ?: return null
                }
            } catch (_: SocketTimeoutException) {
                // Stop waiting promptly if user hung up this INVITE while ringing
                if (activeSession?.callId != expectedCallId && regCallId != expectedCallId) {
                    return null
                }
                continue
            } catch (e: Exception) {
                lastNetworkError = "${e.javaClass.simpleName}: ${e.message ?: "read error"}"
                return null
            } ?: continue

            when (parsed) {
                is ParsedSipMessage.Request -> {
                    // Reply 200 OK to server keep-alive OPTIONS so the server keeps the NAT/session alive
                    if (parsed.method.equals("OPTIONS", ignoreCase = true)) {
                        replyOkToOptions(transport, parsed.headers)
                    }
                }
                is ParsedSipMessage.Response -> {
                    val resp = parsed.value
                    val callIdMatch = resp.headers["call-id"] == null || resp.headers["call-id"] == expectedCallId
                    val cseqNum = resp.headers["cseq"]?.trim()?.split(Regex("\\s+"))?.firstOrNull()?.toIntOrNull()
                    val cseqMatch = cseqNum == null || cseqNum == expectedCseq
                    if (callIdMatch && cseqMatch) return resp
                    // Otherwise ignore stale/unrelated packet (e.g., late retransmission) and keep reading
                }
            }
        }
    }

    private fun replyOkToOptions(transport: SipTransport, reqHeaders: Map<String, String>) {
        val acc = activeAccount ?: return
        val reply = buildString {
            append("SIP/2.0 200 OK\r\n")
            reqHeaders["via"]?.let { append("Via: $it\r\n") }
            reqHeaders["from"]?.let { append("From: $it\r\n") }
            reqHeaders["to"]?.let { append("To: $it\r\n") }
            reqHeaders["call-id"]?.let { append("Call-ID: $it\r\n") }
            reqHeaders["cseq"]?.let { append("CSeq: $it\r\n") }
            append("User-Agent: NedaPrivate/1.0\r\n")
            append("Content-Length: 0\r\n\r\n")
        }
        runCatching { writeToActiveSocket(transport, acc.serverHost.trim(), acc.port, reply) }
    }

    private fun openNewTcpSocket(host: String, port: Int, transport: SipTransport, timeoutMs: Int): Socket {
        return if (transport == SipTransport.TLS) {
            (SSLSocketFactory.getDefault().createSocket() as SSLSocket).also {
                it.connect(InetSocketAddress(host, port), timeoutMs)
                it.startHandshake()
            }
        } else {
            Socket().also {
                it.tcpNoDelay = true
                it.keepAlive = true
                it.connect(InetSocketAddress(host, port), timeoutMs)
            }
        }
    }

    private fun writeToActiveSocket(transport: SipTransport, host: String, port: Int, message: String) {
        val bytes = message.toByteArray(Charsets.UTF_8)
        if (transport == SipTransport.UDP) {
            val sock = activeUdpSocket?.takeIf { !it.isClosed } ?: return
            sock.send(DatagramPacket(bytes, bytes.size, InetAddress.getByName(host), port))
        } else {
            val sock = activeTcpSocket?.takeIf { !it.isClosed && it.isConnected } ?: return
            sock.getOutputStream().write(bytes)
            sock.getOutputStream().flush()
        }
    }

    private fun readSipFromStream(input: InputStream): ParsedSipMessage? {
        val headerBytes = ByteArrayOutputStream()
        var crlfState = 0
        var started = false

        while (true) {
            val b = input.read()
            if (b == -1) return null
            if (!started && (b == '\r'.code || b == '\n'.code || b == ' '.code)) {
                continue
            }
            started = true
            headerBytes.write(b)
            when {
                b == '\r'.code && (crlfState == 0 || crlfState == 2) -> crlfState++
                b == '\n'.code && (crlfState == 1 || crlfState == 3) -> crlfState++
                else -> crlfState = 0
            }
            if (crlfState == 4) break
            if (headerBytes.size() > 16384) return null
        }

        val headerText = headerBytes.toString(Charsets.UTF_8.name())
        val contentLength = Regex("(?im)^(?:content-length|l)\\s*:\\s*(\\d+)\\s*$")
            .find(headerText)?.groupValues?.getOrNull(1)?.toIntOrNull() ?: 0

        val bodyBuf = ByteArray(contentLength)
        var offset = 0
        while (offset < contentLength) {
            val r = input.read(bodyBuf, offset, contentLength - offset)
            if (r == -1) break
            offset += r
        }

        val fullRaw = headerText + String(bodyBuf, 0, offset, Charsets.UTF_8)
        return parseSipMessage(fullRaw)
    }

    private fun parseSipMessage(raw: String): ParsedSipMessage? {
        val parts = raw.split("\r\n\r\n", limit = 2)
        val headLines = parts[0].split("\r\n")
        if (headLines.isEmpty()) return null
        val startLine = headLines[0].trim()
        if (startLine.isEmpty()) return null

        val headerList = mutableListOf<Pair<String, String>>()
        val headers = mutableMapOf<String, String>()
        for (i in 1 until headLines.size) {
            val idx = headLines[i].indexOf(':')
            if (idx > 0) {
                val key = headLines[i].substring(0, idx).trim().lowercase()
                val value = headLines[i].substring(idx + 1).trim()
                headerList.add(key to value)
                headers.putIfAbsent(key, value)
            }
        }

        return if (startLine.startsWith("SIP/2.0", ignoreCase = true)) {
            val code = startLine.split(Regex("\\s+")).getOrNull(1)?.toIntOrNull() ?: return null
            ParsedSipMessage.Response(
                SipResponse(
                    statusCode = code,
                    statusLine = startLine,
                    headers = headers,
                    headerList = headerList,
                    body = parts.getOrElse(1) { "" },
                    raw = raw
                )
            )
        } else {
            val tokens = startLine.split(Regex("\\s+"))
            val method = tokens.getOrNull(0) ?: return null
            val uri = tokens.getOrNull(1) ?: ""
            ParsedSipMessage.Request(method, uri, headers)
        }
    }

    private fun parseSdpRemote(sdp: String, fallbackHost: String): Triple<String, Int, Int> {
        var host = fallbackHost
        var port = 0
        var pt = 0
        sdp.lines().forEach { line ->
            val trimmed = line.trim()
            if (trimmed.startsWith("c=IN IP4 ")) {
                val candidate = trimmed.removePrefix("c=IN IP4 ").trim().substringBefore('/')
                if (candidate.isNotBlank() && candidate != "0.0.0.0") host = candidate
            } else if (trimmed.startsWith("m=audio ")) {
                val parts = trimmed.split(Regex("\\s+"))
                port = parts.getOrNull(1)?.toIntOrNull() ?: 0
                val offered = parts.drop(3).mapNotNull { it.toIntOrNull() }
                pt = offered.firstOrNull { it == 0 || it == 8 } ?: offered.firstOrNull() ?: 0
            }
        }
        return Triple(host, port, pt)
    }

    private fun extractTag(headerValue: String?): String {
        if (headerValue.isNullOrBlank()) return ""
        return Regex("tag=([^;>\\s]+)").find(headerValue)?.groupValues?.getOrNull(1) ?: ""
    }

    private fun extractSipUri(headerValue: String?): String? {
        if (headerValue.isNullOrBlank()) return null
        return Regex("<(sips?:[^>]+)>").find(headerValue)?.groupValues?.getOrNull(1)
            ?: Regex("(sips?:[^;\\s>]+)").find(headerValue)?.groupValues?.getOrNull(1)
    }

    private fun buildDigestAuthHeader(
        headerName: String,
        challenge: String,
        method: String,
        uri: String,
        username: String,
        password: String
    ): String {
        val realm = Regex("realm=\"([^\"]+)\"", RegexOption.IGNORE_CASE).find(challenge)?.groupValues?.getOrNull(1) ?: ""
        val nonce = Regex("nonce=\"([^\"]+)\"", RegexOption.IGNORE_CASE).find(challenge)?.groupValues?.getOrNull(1) ?: ""
        val qop = Regex("qop=\"?([^\",\\s]+)\"?", RegexOption.IGNORE_CASE).find(challenge)?.groupValues?.getOrNull(1)
        val opaque = Regex("opaque=\"([^\"]+)\"", RegexOption.IGNORE_CASE).find(challenge)?.groupValues?.getOrNull(1)

        val ha1 = md5("$username:$realm:$password")
        val ha2 = md5("$method:$uri")

        return if (qop != null && qop.contains("auth", ignoreCase = true)) {
            val nc = "00000001"
            val cnonce = Random.nextBytes(8).joinToString("") { "%02x".format(it) }
            val response = md5("$ha1:$nonce:$nc:$cnonce:auth:$ha2")
            buildString {
                append("$headerName: Digest username=\"$username\", realm=\"$realm\", nonce=\"$nonce\", ")
                append("uri=\"$uri\", response=\"$response\", algorithm=MD5, qop=auth, nc=$nc, cnonce=\"$cnonce\"")
                if (!opaque.isNullOrEmpty()) append(", opaque=\"$opaque\"")
            }
        } else {
            val response = md5("$ha1:$nonce:$ha2")
            buildString {
                append("$headerName: Digest username=\"$username\", realm=\"$realm\", nonce=\"$nonce\", ")
                append("uri=\"$uri\", response=\"$response\", algorithm=MD5")
                if (!opaque.isNullOrEmpty()) append(", opaque=\"$opaque\"")
            }
        }
    }

    private fun md5(input: String): String {
        val digest = MessageDigest.getInstance("MD5").digest(input.toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it) }
    }

    private fun newBranch(): String = "z9hG4bK${UUID.randomUUID().toString().replace("-", "").take(12)}"

    private fun transportName(transport: SipTransport): String = when (transport) {
        SipTransport.UDP -> "UDP"
        SipTransport.TCP -> "TCP"
        SipTransport.TLS -> "TLS"
    }
}
