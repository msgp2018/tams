package com.example.telecom

/**
 * Pure-Kotlin ITU-T G.711 mu-law (PCMU, payload type 0) and A-law (PCMA, payload type 8) codec.
 * Operates on 16-bit signed linear PCM samples at 8000 Hz mono.
 */
object G711Codec {
    private const val BIAS = 0x84
    private const val CLIP = 32635

    private val muLawDecodeTable = ShortArray(256) { index ->
        decodeMuLawSample(index.toByte())
    }

    private val aLawDecodeTable = ShortArray(256) { index ->
        decodeALawSample(index.toByte())
    }

    fun encodeMuLaw(pcm: ShortArray, length: Int = pcm.size): ByteArray {
        val out = ByteArray(length)
        for (i in 0 until length) {
            out[i] = encodeMuLawSample(pcm[i])
        }
        return out
    }

    fun decodeMuLaw(encoded: ByteArray, offset: Int = 0, length: Int = encoded.size - offset): ShortArray {
        val out = ShortArray(length)
        for (i in 0 until length) {
            out[i] = muLawDecodeTable[encoded[offset + i].toInt() and 0xFF]
        }
        return out
    }

    fun encodeALaw(pcm: ShortArray, length: Int = pcm.size): ByteArray {
        val out = ByteArray(length)
        for (i in 0 until length) {
            out[i] = encodeALawSample(pcm[i])
        }
        return out
    }

    fun decodeALaw(encoded: ByteArray, offset: Int = 0, length: Int = encoded.size - offset): ShortArray {
        val out = ShortArray(length)
        for (i in 0 until length) {
            out[i] = aLawDecodeTable[encoded[offset + i].toInt() and 0xFF]
        }
        return out
    }

    private fun encodeMuLawSample(sample: Short): Byte {
        var pcmVal = sample.toInt()
        val sign = if (pcmVal < 0) {
            pcmVal = -pcmVal
            0x80
        } else {
            0x00
        }
        if (pcmVal > CLIP) pcmVal = CLIP
        pcmVal += BIAS

        var exponent = 7
        var mask = 0x4000
        while (exponent > 0 && (pcmVal and mask) == 0) {
            exponent--
            mask = mask shr 1
        }
        val mantissa = (pcmVal shr (exponent + 3)) and 0x0F
        return (sign or (exponent shl 4) or mantissa).inv().toByte()
    }

    private fun decodeMuLawSample(muLawByte: Byte): Short {
        val u = muLawByte.toInt().inv() and 0xFF
        val sign = u and 0x80
        val exponent = (u shr 4) and 0x07
        val mantissa = u and 0x0F
        var sample = ((mantissa shl 3) + BIAS) shl exponent
        sample -= BIAS
        return (if (sign != 0) -sample else sample).toShort()
    }

    private fun encodeALawSample(sample: Short): Byte {
        var pcmVal = sample.toInt()
        val mask: Int
        if (pcmVal >= 0) {
            mask = 0xD5
        } else {
            mask = 0x55
            pcmVal = -pcmVal - 1
        }
        if (pcmVal > 32767) pcmVal = 32767

        var seg = 7
        var cmp = 0x4000
        while (seg > 0 && (pcmVal and cmp) == 0) {
            seg--
            cmp = cmp shr 1
        }
        val aval = if (seg >= 8) {
            0x7F
        } else {
            val shifted = if (seg < 2) (pcmVal shr 4) and 0x0F else (pcmVal shr (seg + 3)) and 0x0F
            (seg shl 4) or shifted
        }
        return (aval xor mask).toByte()
    }

    private fun decodeALawSample(aLawByte: Byte): Short {
        var a = (aLawByte.toInt() and 0xFF) xor 0x55
        var t = (a and 0x0F) shl 4
        val seg = (a and 0x70) shr 4
        t = when (seg) {
            0 -> t + 8
            1 -> t + 0x108
            else -> (t + 0x108) shl (seg - 1)
        }
        return (if ((a and 0x80) != 0) t else -t).toShort()
    }
}
