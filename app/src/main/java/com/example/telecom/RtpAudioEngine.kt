package com.example.telecom

import android.annotation.SuppressLint
import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioRecord
import android.media.AudioTrack
import android.media.MediaRecorder
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import kotlin.math.sqrt
import kotlin.random.Random

/**
 * Handles real 8 kHz G.711 RTP voice streaming (RFC 3550) and local microphone echo/RMS testing.
 */
class RtpAudioEngine(private val context: Context) {
    private val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    private var rtpSocket: DatagramSocket? = null
    private var audioRecord: AudioRecord? = null
    private var audioTrack: AudioTrack? = null
    private var sendJob: Job? = null
    private var recvJob: Job? = null
    private var loopbackJob: Job? = null

    private var prevAudioMode: Int = AudioManager.MODE_NORMAL
    private var prevSpeakerOn: Boolean = false

    private val _audioLevel = MutableStateFlow(0f)
    val audioLevel: StateFlow<Float> = _audioLevel.asStateFlow()

    @Volatile
    var isMuted: Boolean = false

    var localRtpPort: Int = 0
        private set

    fun prepareLocalPort(): Int {
        closeSocket()
        val socket = runCatching { DatagramSocket(0) }.getOrElse { DatagramSocket() }
        socket.soTimeout = 1000
        rtpSocket = socket
        localRtpPort = socket.localPort
        return localRtpPort
    }

    @SuppressLint("MissingPermission")
    fun startRtpStream(
        scope: CoroutineScope,
        remoteHost: String,
        remotePort: Int,
        payloadType: Int = 0 // 0 = PCMU, 8 = PCMA
    ) {
        stopAll()
        val socket = rtpSocket ?: DatagramSocket(0).also { rtpSocket = it; localRtpPort = it.localPort }
        saveAndSetCallAudioMode()

        val minRecBuf = AudioRecord.getMinBufferSize(
            SAMPLE_RATE,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT
        ).coerceAtLeast(FRAME_SAMPLES * 4)

        val minPlayBuf = AudioTrack.getMinBufferSize(
            SAMPLE_RATE,
            AudioFormat.CHANNEL_OUT_MONO,
            AudioFormat.ENCODING_PCM_16BIT
        ).coerceAtLeast(FRAME_SAMPLES * 4)

        val record = runCatching {
            AudioRecord(
                MediaRecorder.AudioSource.VOICE_COMMUNICATION,
                SAMPLE_RATE,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT,
                minRecBuf
            )
        }.getOrNull()

        val track = runCatching {
            AudioTrack.Builder()
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_VOICE_COMMUNICATION)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                        .build()
                )
                .setAudioFormat(
                    AudioFormat.Builder()
                        .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                        .setSampleRate(SAMPLE_RATE)
                        .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                        .build()
                )
                .setBufferSizeInBytes(minPlayBuf)
                .setTransferMode(AudioTrack.MODE_STREAM)
                .build()
        }.getOrNull()

        audioRecord = record
        audioTrack = track
        record?.startRecording()
        track?.play()

        val ssrc = Random.nextInt()

        sendJob = scope.launch(Dispatchers.IO) {
            val remoteAddr = runCatching { InetAddress.getByName(remoteHost) }.getOrNull() ?: return@launch
            val pcmBuf = ShortArray(FRAME_SAMPLES)
            var seq = Random.nextInt(0, 65535)
            var timestamp = Random.nextInt(0, Int.MAX_VALUE / 2)

            while (isActive && record != null) {
                val read = record.read(pcmBuf, 0, FRAME_SAMPLES)
                if (read > 0) {
                    val rms = if (isMuted) 0f else computeRms(pcmBuf, read)
                    _audioLevel.value = rms
                    if (isMuted) {
                        for (i in 0 until read) pcmBuf[i] = 0
                    }
                    val encoded = if (payloadType == 8) {
                        G711Codec.encodeALaw(pcmBuf, read)
                    } else {
                        G711Codec.encodeMuLaw(pcmBuf, read)
                    }
                    val packetBytes = ByteArray(12 + encoded.size)
                    packetBytes[0] = 0x80.toByte() // V=2
                    packetBytes[1] = (payloadType and 0x7F).toByte()
                    packetBytes[2] = ((seq shr 8) and 0xFF).toByte()
                    packetBytes[3] = (seq and 0xFF).toByte()
                    packetBytes[4] = ((timestamp shr 24) and 0xFF).toByte()
                    packetBytes[5] = ((timestamp shr 16) and 0xFF).toByte()
                    packetBytes[6] = ((timestamp shr 8) and 0xFF).toByte()
                    packetBytes[7] = (timestamp and 0xFF).toByte()
                    packetBytes[8] = ((ssrc shr 24) and 0xFF).toByte()
                    packetBytes[9] = ((ssrc shr 16) and 0xFF).toByte()
                    packetBytes[10] = ((ssrc shr 8) and 0xFF).toByte()
                    packetBytes[11] = (ssrc and 0xFF).toByte()
                    System.arraycopy(encoded, 0, packetBytes, 12, encoded.size)
                    runCatching {
                        socket.send(DatagramPacket(packetBytes, packetBytes.size, remoteAddr, remotePort))
                    }
                    seq = (seq + 1) and 0xFFFF
                    timestamp += read
                }
            }
        }

        recvJob = scope.launch(Dispatchers.IO) {
            val recvBuf = ByteArray(2048)
            while (isActive && track != null) {
                val packet = DatagramPacket(recvBuf, recvBuf.size)
                val ok = runCatching { socket.receive(packet); true }.getOrDefault(false)
                if (ok && packet.length > 12) {
                    val pt = packet.data[1].toInt() and 0x7F
                    val csrcCount = packet.data[0].toInt() and 0x0F
                    val headerLen = 12 + csrcCount * 4
                    if (packet.length > headerLen && (pt == 0 || pt == 8)) {
                        val pcm = if (pt == 8) {
                            G711Codec.decodeALaw(packet.data, headerLen, packet.length - headerLen)
                        } else {
                            G711Codec.decodeMuLaw(packet.data, headerLen, packet.length - headerLen)
                        }
                        runCatching { track.write(pcm, 0, pcm.size) }
                    }
                }
            }
        }
    }

    /**
     * Real local microphone-to-speaker loopback (with G.711 round-trip encoding) so the user
     * can test mic quality, speaker routing, and codec clarity before paying for any SIP route.
     */
    @SuppressLint("MissingPermission")
    fun startEchoLoopbackTest(scope: CoroutineScope, playBackToSpeaker: Boolean = true) {
        stopAll()
        val minRecBuf = AudioRecord.getMinBufferSize(
            SAMPLE_RATE,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT
        ).coerceAtLeast(FRAME_SAMPLES * 4)

        val minPlayBuf = AudioTrack.getMinBufferSize(
            SAMPLE_RATE,
            AudioFormat.CHANNEL_OUT_MONO,
            AudioFormat.ENCODING_PCM_16BIT
        ).coerceAtLeast(FRAME_SAMPLES * 4)

        val record = runCatching {
            AudioRecord(
                MediaRecorder.AudioSource.VOICE_COMMUNICATION,
                SAMPLE_RATE,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT,
                minRecBuf
            )
        }.getOrNull() ?: return

        val track = if (playBackToSpeaker) {
            runCatching {
                AudioTrack.Builder()
                    .setAudioAttributes(
                        AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_MEDIA)
                            .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                            .build()
                    )
                    .setAudioFormat(
                        AudioFormat.Builder()
                            .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                            .setSampleRate(SAMPLE_RATE)
                            .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                            .build()
                    )
                    .setBufferSizeInBytes(minPlayBuf)
                    .setTransferMode(AudioTrack.MODE_STREAM)
                    .build()
            }.getOrNull()
        } else null

        audioRecord = record
        audioTrack = track
        record.startRecording()
        track?.play()

        loopbackJob = scope.launch(Dispatchers.IO) {
            val pcmBuf = ShortArray(FRAME_SAMPLES)
            while (isActive) {
                val read = record.read(pcmBuf, 0, FRAME_SAMPLES)
                if (read > 0) {
                    val rms = if (isMuted) 0f else computeRms(pcmBuf, read)
                    _audioLevel.value = rms
                    if (!isMuted && track != null) {
                        // Round-trip through real G.711 PCMU codec
                        val encoded = G711Codec.encodeMuLaw(pcmBuf, read)
                        val decoded = G711Codec.decodeMuLaw(encoded)
                        runCatching { track.write(decoded, 0, decoded.size) }
                    }
                }
            }
        }
    }

    @Suppress("DEPRECATION")
    fun setSpeakerphone(enabled: Boolean) {
        runCatching {
            audioManager.isSpeakerphoneOn = enabled
        }
    }

    private fun saveAndSetCallAudioMode() {
        runCatching {
            prevAudioMode = audioManager.mode
            @Suppress("DEPRECATION")
            prevSpeakerOn = audioManager.isSpeakerphoneOn
            audioManager.mode = AudioManager.MODE_IN_COMMUNICATION
        }
    }

    private fun restoreAudioMode() {
        runCatching {
            audioManager.mode = prevAudioMode
            @Suppress("DEPRECATION")
            audioManager.isSpeakerphoneOn = prevSpeakerOn
        }
    }

    private fun computeRms(buffer: ShortArray, length: Int): Float {
        var sum = 0.0
        for (i in 0 until length) {
            val v = buffer[i] / 32768.0
            sum += v * v
        }
        val rms = sqrt(sum / length)
        return (rms * 4.5).toFloat().coerceIn(0f, 1f)
    }

    fun stopAll() {
        sendJob?.cancel()
        recvJob?.cancel()
        loopbackJob?.cancel()
        sendJob = null
        recvJob = null
        loopbackJob = null
        _audioLevel.value = 0f

        runCatching { audioRecord?.stop() }
        runCatching { audioRecord?.release() }
        audioRecord = null

        runCatching { audioTrack?.stop() }
        runCatching { audioTrack?.release() }
        audioTrack = null

        restoreAudioMode()
    }

    fun closeSocket() {
        runCatching { rtpSocket?.close() }
        rtpSocket = null
        localRtpPort = 0
    }

    companion object {
        private const val SAMPLE_RATE = 8000
        private const val FRAME_SAMPLES = 160 // 20 ms at 8 kHz
    }
}
