package id.racik.editor.media

import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.common.util.UnstableApi
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * Pengatur keras suara untuk musik latar: volume tetap, masuk pelan di awal dan keluar pelan di akhir.
 * offsetMs = posisi potongan ini di dalam musik hasil, totalMs = panjang musik hasil.
 * Hanya PCM 16 bit (dipasang setelah suaraSeragam).
 */
@UnstableApi
class Pudar(
    private val volume: Float,
    private val offsetMs: Long,
    private val totalMs: Long,
    private val masukMs: Long,
    private val keluarMs: Long,
) : BaseAudioProcessor() {
    private var hz = 44_100
    private var kanal = 2
    private var bingkai = 0L

    override fun onConfigure(f: AudioProcessor.AudioFormat): AudioProcessor.AudioFormat {
        if (f.encoding != C.ENCODING_PCM_16BIT) throw AudioProcessor.UnhandledAudioFormatException(f)
        hz = f.sampleRate
        kanal = f.channelCount
        return f
    }

    override fun onFlush() {
        bingkai = 0
    }

    override fun queueInput(masuk: ByteBuffer) {
        val n = masuk.remaining()
        if (n == 0) return
        val keluar = replaceOutputBuffer(n)
        val sb = masuk.order(ByteOrder.nativeOrder())
        while (sb.remaining() >= 2 * kanal) {
            val tMs = offsetMs + bingkai * 1000 / hz
            var g = volume
            if (masukMs > 0 && tMs < masukMs) g *= tMs.toFloat() / masukMs
            val sisa = totalMs - tMs
            if (keluarMs > 0 && sisa < keluarMs) g *= (sisa.coerceAtLeast(0)).toFloat() / keluarMs
            for (c in 0 until kanal) {
                val v = (sb.short * g).toInt().coerceIn(-32768, 32767)
                keluar.putShort(v.toShort())
            }
            bingkai++
        }
        keluar.flip()
    }
}
