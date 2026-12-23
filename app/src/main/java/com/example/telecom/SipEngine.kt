package com.example.telecom

import com.example.data.local.PrivacyMode
import com.example.data.local.SipAccountEntity
import com.example.data.local.SipTransport
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import java.io.InputStream
import java.io.OutputStream
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.Inet4Address
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.NetworkInterface
import java.net.Socket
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
    val fromTag: String,
    val toTag: String = "",
    val cseq: Int = 1,
    val remoteRtpHost: String = "",
    val remoteRtpPort: Int = 0,
    val negotiatedPayloadType: Int = 0,
    val contactUri: String = ""
)

data class SipResponse(
    val statusCode: Int,
    val statusLine: String,
    val headers: Map<String, String>,
    val body: String,
    val raw: String
)

/**
 * Pure-Kotlin RFC 3261 SIP signaling engine supporting UDP, TCP, and TLS,
 * Digest MD5 authentication (RFC 2617), OPTIONS reachability ping,
 * REGISTER, and INVITE with CLIR Private Number headers (RFC 3323 Privacy: id).
 */
class SipEngine {
    private val _regState = MutableStateFlow<SipRegistrationState>(SipRegistrationState.Offline)
    val regState: StateFlow<SipRegistrationState> = _regState.asStateFlow()

    private val _signalLogs = MutableStateFlow<List<String>>(emptyList())
    val signalLogs: StateFlow<List<String>> = _signalLogs.asStateFlow()

    private var activeUdpSocket: DatagramSocket? = null
    private var activeTcpSocket: Socket? = null
    private var activeSession: SipCallSession? = null
    private var activeAccount: SipAccountEntity? = null
    private var activePassword: String = ""

    private fun log(msg: String) {
        val updated = (_signalLogs.value + msg).takeLast(40)
        _signalLogs.value = updated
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

    suspend fun pingServer(account: SipAccountEntity): PingResult = withContext(Dispatchers.IO) {
        val transport = account.transportEnum()
        val host = account.serverHost.trim()
        val domain = account.domain.ifBlank { host }.trim()
        val localIp = getLocalIpAddress()
        val callId = "ping-${UUID.randomUUID()}@$localIp"
        val branch = "z9hG4bK${Random.nextInt(100000, 999999)}"
        val tag = Random.nextInt(10000, 99999).toString()

        val message = buildString {
            append("OPTIONS sip:$domain SIP/2.0\r\n")
            append("Via: SIP/2.0/${transportName(transport)} $localIp:${if (transport == SipTransport.UDP) 5060 else account.port};branch=$branch;rport\r\n")
            append("Max-Forwards: 70\r\n")
            append("From: <sip:${account.username.ifBlank { "probe" }}@$domain>;tag=$tag\r\n")
            append("To: <sip:$domain>\r\n")
            append("Call-ID: $callId\r\n")
            append("CSeq: 1 OPTIONS\r\n")
            append("User-Agent: NedaPrivate/1.0\r\n")
            append("Accept: application/sdp\r\n")
            append("Content-Length: 0\r\n\r\n")
        }

        val start = System.currentTimeMillis()
        log("→ OPTIONS $host:${account.port} (${transport.name})")
        val response = sendSingleRequest(host, account.port, transport, message, timeoutMs = 6000)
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

    suspend fun register(account: SipAccountEntity, password: String): SipRegistrationState =
        withContext(Dispatchers.IO) {
            val host = account.serverHost.trim()
            val domain = account.domain.ifBlank { host }.trim()
            val transport = account.transportEnum()
            _regState.value = SipRegistrationState.Connecting("$host:${account.port}")
            log("→ شروع REGISTER به $host:${account.port} (${transport.name})")

            val localIp = getLocalIpAddress()
            val callId = "reg-${UUID.randomUUID()}@$localIp"
            val fromTag = Random.nextInt(100000, 999999).toString()

            val start = System.currentTimeMillis()
            val initialMsg = buildRegisterMessage(
                account = account,
                domain = domain,
                transport = transport,
                localIp = localIp,
                callId = callId,
                fromTag = fromTag,
                cseq = 1,
                authHeader = null
            )

            val firstResp = sendPersistentRequest(host, account.port, transport, initialMsg, 7000)
            if (firstResp == null) {
                val err = SipRegistrationState.Error(
                    "عدم پاسخ از سرور $host:${account.port}. پورت TLS 5061 یا اتصال اینترنت را بررسی کنید."
                )
                _regState.value = err
                log("✕ خطای شبکه: پاسخی دریافت نشد")
                return@withContext err
            }

            log("← ${firstResp.statusLine}")

            val finalResp = if (firstResp.statusCode == 401 || firstResp.statusCode == 407) {
                val challengeHeader = firstResp.headers["www-authenticate"]
                    ?: firstResp.headers["proxy-authenticate"]
                val headerName = if (firstResp.statusCode == 401) "Authorization" else "Proxy-Authorization"
                val auth = if (challengeHeader != null) {
                    buildDigestAuthHeader(
                        headerName = headerName,
                        challenge = challengeHeader,
                        method = "REGISTER",
                        uri = "sip:$domain",
                        username = account.username.trim(),
                        password = password
                    )
                } else null

                if (auth == null) {
                    val err = SipRegistrationState.Error("سرور چالش احراز هویت نامعتبر ارسال کرد.", firstResp.statusCode)
                    _regState.value = err
                    return@withContext err
                }

                log("→ ارسال REGISTER با احراز هویت Digest MD5")
                val authMsg = buildRegisterMessage(
                    account = account,
                    domain = domain,
                    transport = transport,
                    localIp = localIp,
                    callId = callId,
                    fromTag = fromTag,
                    cseq = 2,
                    authHeader = auth
                )
                val secondResp = sendPersistentRequest(host, account.port, transport, authMsg, 7000)
                if (secondResp != null) log("← ${secondResp.statusLine}")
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
                    log("✓ ثبت موفقیت‌آمیز در سرور (${elapsed}ms)")
                    ok
                }
                finalResp.statusCode == 403 -> {
                    val err = SipRegistrationState.Error("نام کاربری یا رمز عبور اشتباه است (403 Forbidden).", 403)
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

    fun disconnect() {
        runCatching { activeUdpSocket?.close() }
        runCatching { activeTcpSocket?.close() }
        activeUdpSocket = null
        activeTcpSocket = null
        activeSession = null
        _regState.value = SipRegistrationState.Offline
        log("• اتصال SIP قطع شد")
    }

    /**
     * Sends a real SIP INVITE with SDP offer (PCMU/PCMA) and requested CLIR privacy headers.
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
        onAnswered: (SipCallSession) -> Unit,
        onFailed: (String, Int?) -> Unit
    ) = withContext(Dispatchers.IO) {
        val host = account.serverHost.trim()
        val domain = account.domain.ifBlank { host }.trim()
        val transport = account.transportEnum()
        val localIp = getLocalIpAddress()

        val effectiveMode = if (privacyEnabled) privacyMode else PrivacyMode.NORMAL
        val dialTarget = if (effectiveMode == PrivacyMode.CLIR_PREFIX_STAR31 && !targetNumber.startsWith("*31#")) {
            "*31#$targetNumber"
        } else {
            targetNumber
        }
        val targetUri = if (dialTarget.contains("@")) {
            if (dialTarget.startsWith("sip:")) dialTarget else "sip:$dialTarget"
        } else {
            "sip:$dialTarget@$domain"
        }

        val callId = "call-${UUID.randomUUID()}@$localIp"
        val fromTag = Random.nextInt(100000, 999999).toString()
        val sdp = buildSdpOffer(localIp, localRtpPort)

        onProgress("در حال ارسال INVITE (${if (privacyEnabled) "Private/CLIR" else "عادی"})...")
        log("→ INVITE $targetUri | Privacy=${effectiveMode.name}")

        val firstInvite = buildInviteMessage(
            account = account,
            domain = domain,
            targetUri = targetUri,
            transport = transport,
            localIp = localIp,
            callId = callId,
            fromTag = fromTag,
            cseq = 1,
            sdp = sdp,
            privacyMode = effectiveMode,
            authHeader = null
        )

        var session = SipCallSession(callId = callId, targetUri = targetUri, fromTag = fromTag, cseq = 1)
        activeSession = session
        activeAccount = account
        activePassword = password

        val initial = sendPersistentRequest(host, account.port, transport, firstInvite, 12000)
        if (initial == null) {
            onFailed("سرور SIP به درخواست تماس پاسخ نداد.", null)
            log("✕ خطا: INVITE بدون پاسخ ماند")
            return@withContext
        }

        var response: SipResponse = initial
        log("← ${response.statusLine}")

        // Handle 401/407 Digest challenge
        if (response.statusCode == 401 || response.statusCode == 407) {
            onProgress("در حال احراز هویت تماس...")
            val challenge = response.headers["www-authenticate"] ?: response.headers["proxy-authenticate"]
            val headerName = if (response.statusCode == 401) "Authorization" else "Proxy-Authorization"
            val auth = challenge?.let {
                buildDigestAuthHeader(headerName, it, "INVITE", targetUri, account.username.trim(), password)
            }
            if (auth == null) {
                onFailed("خطا در احراز هویت SIP (${response.statusCode})", response.statusCode)
                return@withContext
            }

            // ACK the 401/407
            sendAck(account, domain, targetUri, transport, localIp, callId, fromTag, extractTag(response.headers["to"]), 1)

            session = session.copy(cseq = 2)
            activeSession = session
            val authInvite = buildInviteMessage(
                account = account,
                domain = domain,
                targetUri = targetUri,
                transport = transport,
                localIp = localIp,
                callId = callId,
                fromTag = fromTag,
                cseq = 2,
                sdp = sdp,
                privacyMode = effectiveMode,
                authHeader = auth
            )
            log("→ ارسال مجدد INVITE با احراز هویت Digest")
            val authResp = sendPersistentRequest(host, account.port, transport, authInvite, 25000)
            if (authResp == null) {
                onFailed("پاسخی پس از احراز هویت دریافت نشد.", null)
                return@withContext
            }
            response = authResp
            log("← ${response.statusLine}")
        }

        // Wait through 100/180/183 provisional responses if reading on persistent socket
        var attempts = 0
        while (response.statusCode in 100..199 && attempts < 10) {
            if (response.statusCode == 180 || response.statusCode == 183) {
                onRinging()
                onProgress("در حال زنگ خوردن (${response.statusCode})...")
            } else {
                onProgress("در حال مسیریابی تماس (${response.statusCode})...")
            }
            val next = readNextResponse(transport, 15000) ?: break
            response = next
            log("← ${response.statusLine}")
            attempts++
        }

        if (response.statusCode in 200..299) {
            val toTag = extractTag(response.headers["to"])
            val (rtpHost, rtpPort, pt) = parseSdpRemote(response.body, host)
            val confirmed = session.copy(
                toTag = toTag,
                remoteRtpHost = rtpHost,
                remoteRtpPort = rtpPort,
                negotiatedPayloadType = pt,
                contactUri = response.headers["contact"] ?: targetUri
            )
            activeSession = confirmed
            sendAck(account, domain, targetUri, transport, localIp, callId, fromTag, toTag, session.cseq)
            log("✓ تماس برقرار شد | RTP $rtpHost:$rtpPort (PT=$pt)")
            onAnswered(confirmed)
        } else {
            val msg = when (response.statusCode) {
                486 -> "طرف مقابل اشغال است (486 Busy Here)"
                480 -> "در دسترس نیست (480 Temporarily Unavailable)"
                487 -> "تماس لغو شد (487 Request Terminated)"
                404 -> "شماره یافت نشد یا فرمت اشتباه است (404 Not Found)"
                403 -> "دسترسی تماس خروجی مسدود است (403 Forbidden — ممکن است اعتبار یا مجوز CLIR لازم باشد)"
                402 -> "اعتبار حساب کافی نیست (402 Payment Required)"
                else -> "سرور تماس را رد کرد: ${response.statusLine}"
            }
            log("✕ $msg")
            onFailed(msg, response.statusCode)
        }
    }

    suspend fun hangup() = withContext(Dispatchers.IO) {
        val session = activeSession ?: return@withContext
        val account = activeAccount ?: return@withContext
        val domain = account.domain.ifBlank { account.serverHost }.trim()
        val transport = account.transportEnum()
        val localIp = getLocalIpAddress()
        val branch = "z9hG4bK${Random.nextInt(100000, 999999)}"
        val method = if (session.toTag.isNotEmpty()) "BYE" else "CANCEL"
        val nextCseq = if (method == "BYE") session.cseq + 1 else session.cseq

        val msg = buildString {
            append("$method ${session.targetUri} SIP/2.0\r\n")
            append("Via: SIP/2.0/${transportName(transport)} $localIp:${account.port};branch=$branch;rport\r\n")
            append("Max-Forwards: 70\r\n")
            append("From: <sip:${account.username}@$domain>;tag=${session.fromTag}\r\n")
            val toTagPart = if (session.toTag.isNotEmpty()) ";tag=${session.toTag}" else ""
            append("To: <${session.targetUri}>$toTagPart\r\n")
            append("Call-ID: ${session.callId}\r\n")
            append("CSeq: $nextCseq $method\r\n")
            append("Content-Length: 0\r\n\r\n")
        }
        log("→ $method ${session.targetUri}")
        runCatching { writeToActiveSocket(transport, account.serverHost, account.port, msg) }
        activeSession = null
    }

    suspend fun sendDtmfInfo(digit: Char) = withContext(Dispatchers.IO) {
        val session = activeSession ?: return@withContext
        val account = activeAccount ?: return@withContext
        val domain = account.domain.ifBlank { account.serverHost }.trim()
        val transport = account.transportEnum()
        val localIp = getLocalIpAddress()
        val branch = "z9hG4bK${Random.nextInt(100000, 999999)}"
        val body = "Signal=$digit\r\nDuration=160\r\n"
        val nextCseq = session.cseq + 1
        activeSession = session.copy(cseq = nextCseq)

        val msg = buildString {
            append("INFO ${session.targetUri} SIP/2.0\r\n")
            append("Via: SIP/2.0/${transportName(transport)} $localIp:${account.port};branch=$branch;rport\r\n")
            append("Max-Forwards: 70\r\n")
            append("From: <sip:${account.username}@$domain>;tag=${session.fromTag}\r\n")
            val toTagPart = if (session.toTag.isNotEmpty()) ";tag=${session.toTag}" else ""
            append("To: <${session.targetUri}>$toTagPart\r\n")
            append("Call-ID: ${session.callId}\r\n")
            append("CSeq: $nextCseq INFO\r\n")
            append("Content-Type: application/dtmf-relay\r\n")
            append("Content-Length: ${body.toByteArray().size}\r\n\r\n")
            append(body)
        }
        log("→ DTMF INFO '$digit'")
        runCatching { writeToActiveSocket(transport, account.serverHost, account.port, msg) }
    }

    private fun buildRegisterMessage(
        account: SipAccountEntity,
        domain: String,
        transport: SipTransport,
        localIp: String,
        callId: String,
        fromTag: String,
        cseq: Int,
        authHeader: String?
    ): String {
        val branch = "z9hG4bK${Random.nextInt(100000, 999999)}"
        val user = account.username.trim().ifBlank { "user" }
        return buildString {
            append("REGISTER sip:$domain SIP/2.0\r\n")
            append("Via: SIP/2.0/${transportName(transport)} $localIp:${account.port};branch=$branch;rport\r\n")
            append("Max-Forwards: 70\r\n")
            append("From: <sip:$user@$domain>;tag=$fromTag\r\n")
            append("To: <sip:$user@$domain>\r\n")
            append("Call-ID: $callId\r\n")
            append("CSeq: $cseq REGISTER\r\n")
            append("Contact: <sip:$user@$localIp:${account.port};transport=${transport.name.lowercase()}>\r\n")
            append("Expires: 3600\r\n")
            if (authHeader != null) append("$authHeader\r\n")
            append("User-Agent: NedaPrivate/1.0\r\n")
            append("Content-Length: 0\r\n\r\n")
        }
    }

    private fun buildInviteMessage(
        account: SipAccountEntity,
        domain: String,
        targetUri: String,
        transport: SipTransport,
        localIp: String,
        callId: String,
        fromTag: String,
        cseq: Int,
        sdp: String,
        privacyMode: PrivacyMode,
        authHeader: String?
    ): String {
        val branch = "z9hG4bK${Random.nextInt(100000, 999999)}"
        val user = account.username.trim().ifBlank { "user" }
        val fromHeader = when (privacyMode) {
            PrivacyMode.ANONYMOUS_PRIVACY_ID ->
                "From: \"Anonymous\" <sip:anonymous@anonymous.invalid>;tag=$fromTag\r\n"
            PrivacyMode.PRIVACY_HEADER_ONLY, PrivacyMode.CLIR_PREFIX_STAR31 ->
                "From: <sip:$user@$domain>;tag=$fromTag\r\n"
            PrivacyMode.NORMAL -> {
                val display = account.callerIdDisplay.ifBlank { user }
                "From: \"$display\" <sip:$user@$domain>;tag=$fromTag\r\n"
            }
        }
        val sdpBytes = sdp.toByteArray(Charsets.UTF_8)
        return buildString {
            append("INVITE $targetUri SIP/2.0\r\n")
            append("Via: SIP/2.0/${transportName(transport)} $localIp:${account.port};branch=$branch;rport\r\n")
            append("Max-Forwards: 70\r\n")
            append(fromHeader)
            append("To: <$targetUri>\r\n")
            append("Call-ID: $callId\r\n")
            append("CSeq: $cseq INVITE\r\n")
            append("Contact: <sip:$user@$localIp:${account.port};transport=${transport.name.lowercase()}>\r\n")
            if (privacyMode != PrivacyMode.NORMAL) {
                append("Privacy: id\r\n")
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
        domain: String,
        targetUri: String,
        transport: SipTransport,
        localIp: String,
        callId: String,
        fromTag: String,
        toTag: String,
        cseq: Int
    ) {
        val branch = "z9hG4bK${Random.nextInt(100000, 999999)}"
        val toTagPart = if (toTag.isNotEmpty()) ";tag=$toTag" else ""
        val ack = buildString {
            append("ACK $targetUri SIP/2.0\r\n")
            append("Via: SIP/2.0/${transportName(transport)} $localIp:${account.port};branch=$branch;rport\r\n")
            append("Max-Forwards: 70\r\n")
            append("From: <sip:${account.username}@$domain>;tag=$fromTag\r\n")
            append("To: <$targetUri>$toTagPart\r\n")
            append("Call-ID: $callId\r\n")
            append("CSeq: $cseq ACK\r\n")
            append("Content-Length: 0\r\n\r\n")
        }
        runCatching { writeToActiveSocket(transport, account.serverHost, account.port, ack) }
    }

    private fun sendSingleRequest(
        host: String,
        port: Int,
        transport: SipTransport,
        message: String,
        timeoutMs: Int
    ): SipResponse? {
        return runCatching {
            val bytes = message.toByteArray(Charsets.UTF_8)
            when (transport) {
                SipTransport.UDP -> {
                    DatagramSocket().use { socket ->
                        socket.soTimeout = timeoutMs
                        val addr = InetAddress.getByName(host)
                        socket.send(DatagramPacket(bytes, bytes.size, addr, port))
                        val buf = ByteArray(8192)
                        val resp = DatagramPacket(buf, buf.size)
                        socket.receive(resp)
                        parseSipResponse(String(resp.data, 0, resp.length, Charsets.UTF_8))
                    }
                }
                SipTransport.TCP -> {
                    Socket().use { socket ->
                        socket.soTimeout = timeoutMs
                        socket.connect(InetSocketAddress(host, port), timeoutMs)
                        val out: OutputStream = socket.getOutputStream()
                        out.write(bytes)
                        out.flush()
                        readSipFromStream(socket.getInputStream())
                    }
                }
                SipTransport.TLS -> {
                    val factory = SSLSocketFactory.getDefault() as SSLSocketFactory
                    (factory.createSocket() as SSLSocket).use { socket ->
                        socket.soTimeout = timeoutMs
                        socket.connect(InetSocketAddress(host, port), timeoutMs)
                        socket.startHandshake()
                        val out: OutputStream = socket.getOutputStream()
                        out.write(bytes)
                        out.flush()
                        readSipFromStream(socket.getInputStream())
                    }
                }
            }
        }.getOrNull()
    }

    private fun sendPersistentRequest(
        host: String,
        port: Int,
        transport: SipTransport,
        message: String,
        timeoutMs: Int
    ): SipResponse? {
        return runCatching {
            val bytes = message.toByteArray(Charsets.UTF_8)
            when (transport) {
                SipTransport.UDP -> {
                    val socket = activeUdpSocket?.takeIf { !it.isClosed }
                        ?: DatagramSocket().also { activeUdpSocket = it }
                    socket.soTimeout = timeoutMs
                    val addr = InetAddress.getByName(host)
                    socket.send(DatagramPacket(bytes, bytes.size, addr, port))
                    readNextResponse(transport, timeoutMs)
                }
                SipTransport.TCP, SipTransport.TLS -> {
                    val socket = activeTcpSocket?.takeIf { !it.isClosed && it.isConnected }
                        ?: run {
                            val newSock = if (transport == SipTransport.TLS) {
                                (SSLSocketFactory.getDefault().createSocket() as SSLSocket).also {
                                    it.connect(InetSocketAddress(host, port), timeoutMs)
                                    it.startHandshake()
                                }
                            } else {
                                Socket().also {
                                    it.connect(InetSocketAddress(host, port), timeoutMs)
                                }
                            }
                            activeTcpSocket = newSock
                            newSock
                        }
                    socket.soTimeout = timeoutMs
                    val out = socket.getOutputStream()
                    out.write(bytes)
                    out.flush()
                    readSipFromStream(socket.getInputStream())
                }
            }
        }.getOrNull()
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

    private fun readNextResponse(transport: SipTransport, timeoutMs: Int): SipResponse? {
        return runCatching {
            if (transport == SipTransport.UDP) {
                val sock = activeUdpSocket ?: return null
                sock.soTimeout = timeoutMs
                val buf = ByteArray(8192)
                val packet = DatagramPacket(buf, buf.size)
                sock.receive(packet)
                parseSipResponse(String(packet.data, 0, packet.length, Charsets.UTF_8))
            } else {
                val sock = activeTcpSocket ?: return null
                sock.soTimeout = timeoutMs
                readSipFromStream(sock.getInputStream())
            }
        }.getOrNull()
    }

    private fun readSipFromStream(input: InputStream): SipResponse? {
        val buf = ByteArray(8192)
        val sb = StringBuilder()
        val read = input.read(buf)
        if (read <= 0) return null
        sb.append(String(buf, 0, read, Charsets.UTF_8))
        return parseSipResponse(sb.toString())
    }

    private fun parseSipResponse(raw: String): SipResponse? {
        val parts = raw.split("\r\n\r\n", limit = 2)
        val headLines = parts[0].split("\r\n")
        if (headLines.isEmpty()) return null
        val statusLine = headLines[0]
        val tokens = statusLine.split(" ")
        val code = tokens.getOrNull(1)?.toIntOrNull() ?: return null
        val headers = mutableMapOf<String, String>()
        for (i in 1 until headLines.size) {
            val idx = headLines[i].indexOf(':')
            if (idx > 0) {
                headers[headLines[i].substring(0, idx).trim().lowercase()] =
                    headLines[i].substring(idx + 1).trim()
            }
        }
        return SipResponse(code, statusLine, headers, parts.getOrElse(1) { "" }, raw)
    }

    private fun parseSdpRemote(sdp: String, fallbackHost: String): Triple<String, Int, Int> {
        var host = fallbackHost
        var port = 0
        var pt = 0
        sdp.lines().forEach { line ->
            val trimmed = line.trim()
            if (trimmed.startsWith("c=IN IP4 ")) {
                host = trimmed.removePrefix("c=IN IP4 ").trim()
            } else if (trimmed.startsWith("m=audio ")) {
                val parts = trimmed.split(" ")
                port = parts.getOrNull(1)?.toIntOrNull() ?: 0
                pt = parts.getOrNull(3)?.toIntOrNull() ?: 0
            }
        }
        return Triple(host, port, pt)
    }

    private fun extractTag(headerValue: String?): String {
        if (headerValue.isNullOrBlank()) return ""
        val match = Regex("tag=([^;>\\s]+)").find(headerValue)
        return match?.groupValues?.getOrNull(1) ?: ""
    }

    private fun buildDigestAuthHeader(
        headerName: String,
        challenge: String,
        method: String,
        uri: String,
        username: String,
        password: String
    ): String {
        val realm = Regex("realm=\"([^\"]+)\"").find(challenge)?.groupValues?.getOrNull(1) ?: ""
        val nonce = Regex("nonce=\"([^\"]+)\"").find(challenge)?.groupValues?.getOrNull(1) ?: ""
        val qop = Regex("qop=\"?([^\",\\s]+)\"?").find(challenge)?.groupValues?.getOrNull(1)
        val opaque = Regex("opaque=\"([^\"]+)\"").find(challenge)?.groupValues?.getOrNull(1)

        val ha1 = md5("$username:$realm:$password")
        val ha2 = md5("$method:$uri")

        return if (qop != null && qop.contains("auth")) {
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

    private fun transportName(transport: SipTransport): String = when (transport) {
        SipTransport.UDP -> "UDP"
        SipTransport.TCP -> "TCP"
        SipTransport.TLS -> "TLS"
    }
}
