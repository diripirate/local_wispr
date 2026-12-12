package com.diripirate.localwispr.audio

import java.io.File
import java.io.RandomAccessFile
import kotlin.math.sqrt

/**
 * Streaming 16 kHz / 16-bit mono PCM WAV writer, reader, and RMS amplitude helper.
 */
class PcmWavFileRecorder(
    val file: File,
    private val sampleRate: Int = 16000,
) {
    private var raf: RandomAccessFile? = null
    private var dataBytes: Long = 0L

    @Synchronized
    fun start() {
        file.parentFile?.mkdirs()
        raf = RandomAccessFile(file, "rw").apply {
            setLength(0)
            write(WavCodec.buildHeader(0, sampleRate))
        }
        dataBytes = 0L
    }

    @Synchronized
    fun writePcm(pcm: ByteArray, length: Int = pcm.size) {
        if (length <= 0) return
        val handle = raf ?: return
        handle.write(pcm, 0, length)
        dataBytes += length
    }

    @Synchronized
    fun finish(): Long {
        val handle = raf ?: return dataBytes
        try {
            handle.seek(0)
            handle.write(WavCodec.buildHeader(dataBytes.toInt(), sampleRate))
            handle.close()
        } catch (_: Exception) {
            try { handle.close() } catch (_: Exception) {}
        } finally {
            raf = null
        }
        return dataBytes
    }

    @Synchronized
    fun discard() {
        val handle = raf
        raf = null
        try { handle?.close() } catch (_: Exception) {}
        file.delete()
    }
}

object WavCodec {
    const val WAV_HEADER_BYTES = 44

    fun buildHeader(pcmDataSize: Int, sampleRate: Int = 16000, channels: Int = 1, bitsPerSample: Int = 16): ByteArray {
        val byteRate = sampleRate * channels * bitsPerSample / 8
        val blockAlign = channels * bitsPerSample / 8
        val chunkSize = 36 + pcmDataSize
        val header = ByteArray(WAV_HEADER_BYTES)

        // RIFF
        header[0] = 'R'.code.toByte(); header[1] = 'I'.code.toByte()
        header[2] = 'F'.code.toByte(); header[3] = 'F'.code.toByte()
        writeIntLE(header, 4, chunkSize)
        // WAVE
        header[8] = 'W'.code.toByte(); header[9] = 'A'.code.toByte()
        header[10] = 'V'.code.toByte(); header[11] = 'E'.code.toByte()
        // fmt
        header[12] = 'f'.code.toByte(); header[13] = 'm'.code.toByte()
        header[14] = 't'.code.toByte(); header[15] = ' '.code.toByte()
        writeIntLE(header, 16, 16)
        writeShortLE(header, 20, 1) // PCM
        writeShortLE(header, 22, channels)
        writeIntLE(header, 24, sampleRate)
        writeIntLE(header, 28, byteRate)
        writeShortLE(header, 32, blockAlign)
        writeShortLE(header, 34, bitsPerSample)
        // data
        header[36] = 'd'.code.toByte(); header[37] = 'a'.code.toByte()
        header[38] = 't'.code.toByte(); header[39] = 'a'.code.toByte()
        writeIntLE(header, 40, pcmDataSize)

        return header
    }

    fun pcm16ToFloatArray(pcm: ByteArray, offset: Int = 0, length: Int = pcm.size - offset): FloatArray {
        val sampleCount = (length / 2).coerceAtLeast(0)
        val out = FloatArray(sampleCount)
        var idx = offset
        for (i in 0 until sampleCount) {
            val lo = pcm[idx].toInt() and 0xFF
            val hi = pcm[idx + 1].toInt()
            val sample = (hi shl 8) or lo
            out[i] = sample / 32768.0f
            idx += 2
        }
        return out
    }

    fun readWavToFloatArray(file: File): FloatArray {
        val bytes = file.readBytes()
        if (bytes.size <= WAV_HEADER_BYTES) return FloatArray(0)
        return pcm16ToFloatArray(bytes, WAV_HEADER_BYTES, bytes.size - WAV_HEADER_BYTES)
    }

    /** Normalized [0f, 1f] perceptual voice level for the live waveform visualizer. */
    fun computeNormalizedLevel(pcm: ByteArray, length: Int = pcm.size): Float {
        if (length < 2) return 0f
        var sumSq = 0.0
        val count = length / 2
        var i = 0
        while (i + 1 < length) {
            val lo = pcm[i].toInt() and 0xFF
            val hi = pcm[i + 1].toInt()
            val sample = ((hi shl 8) or lo).toDouble() / 32768.0
            sumSq += sample * sample
            i += 2
        }
        val rms = sqrt(sumSq / count.coerceAtLeast(1)).toFloat()
        // Boost typical speech RMS (~0.02 - 0.25) smoothly into [0, 1]
        return ((rms - 0.008f) * 5.2f).coerceIn(0f, 1f)
    }

    private fun writeIntLE(buf: ByteArray, offset: Int, value: Int) {
        buf[offset] = (value and 0xFF).toByte()
        buf[offset + 1] = ((value ushr 8) and 0xFF).toByte()
        buf[offset + 2] = ((value ushr 16) and 0xFF).toByte()
        buf[offset + 3] = ((value ushr 24) and 0xFF).toByte()
    }

    private fun writeShortLE(buf: ByteArray, offset: Int, value: Int) {
        buf[offset] = (value and 0xFF).toByte()
        buf[offset + 1] = ((value ushr 8) and 0xFF).toByte()
    }
}
