package id.voicestudio.app

import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMuxer
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder

/** Ubah suara jadi M4A (AAC) dengan pengubah bawaan Android. Ukurannya kecil dan bisa dibuka CapCut. */
object M4a {
    fun tulis(f: File, sampel: FloatArray, sampleRate: Int, bitrate: Int = 128_000) {
        f.parentFile?.mkdirs()
        val fmt = MediaFormat.createAudioFormat(MediaFormat.MIMETYPE_AUDIO_AAC, sampleRate, 1).apply {
            setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC)
            setInteger(MediaFormat.KEY_BIT_RATE, bitrate)
            setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, 16384)
        }
        val codec = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_AUDIO_AAC)
        codec.configure(fmt, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
        codec.start()
        val muxer = MediaMuxer(f.path, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
        var jalur = -1
        var muxMulai = false
        val pcm = ByteBuffer.allocate(sampel.size * 2).order(ByteOrder.LITTLE_ENDIAN)
        for (s in sampel) pcm.putShort((s.coerceIn(-1f, 1f) * 32767f).toInt().toShort())
        val byte = pcm.array()
        var posisi = 0
        var habisMasuk = false
        val info = MediaCodec.BufferInfo()
        try {
            while (true) {
                if (!habisMasuk) {
                    val idx = codec.dequeueInputBuffer(10_000)
                    if (idx >= 0) {
                        val buf = codec.getInputBuffer(idx)!!
                        buf.clear()
                        val n = minOf(buf.capacity() / 2 * 2, byte.size - posisi, 4096)
                        val waktu = posisi / 2L * 1_000_000L / sampleRate
                        if (n <= 0) {
                            codec.queueInputBuffer(idx, 0, 0, waktu, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                            habisMasuk = true
                        } else {
                            buf.put(byte, posisi, n)
                            codec.queueInputBuffer(idx, 0, n, waktu, 0)
                            posisi += n
                        }
                    }
                }
                val out = codec.dequeueOutputBuffer(info, 10_000)
                when {
                    out == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                        jalur = muxer.addTrack(codec.outputFormat); muxer.start(); muxMulai = true
                    }
                    out >= 0 -> {
                        val ob = codec.getOutputBuffer(out)!!
                        if ((info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) != 0) info.size = 0
                        if (info.size > 0 && muxMulai) {
                            ob.position(info.offset); ob.limit(info.offset + info.size)
                            muxer.writeSampleData(jalur, ob, info)
                        }
                        codec.releaseOutputBuffer(out, false)
                        if ((info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) break
                    }
                }
            }
        } finally {
            runCatching { codec.stop() }; runCatching { codec.release() }
            if (muxMulai) runCatching { muxer.stop() }
            runCatching { muxer.release() }
        }
    }

    /** Panjang berkas audio dalam detik (untuk uji). */
    fun durasi(f: File): Double {
        val ex = MediaExtractor()
        ex.setDataSource(f.path)
        try {
            for (i in 0 until ex.trackCount) {
                val fm = ex.getTrackFormat(i)
                if (fm.getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true && fm.containsKey(MediaFormat.KEY_DURATION))
                    return fm.getLong(MediaFormat.KEY_DURATION) / 1_000_000.0
            }
        } finally { ex.release() }
        return 0.0
    }
}
