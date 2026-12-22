package id.racik.editor.media

import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.ChannelMixingAudioProcessor
import androidx.media3.common.audio.ChannelMixingMatrix
import androidx.media3.common.audio.SonicAudioProcessor

/** Laju sampel suara hasil. Semua encoder AAC di HP mendukung 44,1 kHz. */
const val HZ_HASIL = 44_100

/**
 * Seragamkan suara setiap bahan menjadi stereo 44,1 kHz sebelum digabung dan dikodekan.
 * Tanpa ini, suara 96 kHz (misalnya hasil aplikasi clipper) dikodekan dengan laju yang salah:
 * trek suara jadi lebih panjang dari videonya dan ekspor macet di tengah.
 */
fun suaraSeragam(): List<AudioProcessor> = listOf(
    ChannelMixingAudioProcessor().apply {
        putChannelMixingMatrix(ChannelMixingMatrix.create(1, 2))
        putChannelMixingMatrix(ChannelMixingMatrix.create(2, 2))
        // 5.1 ke stereo: kiri = L + 0,7 C + 0,7 Ls; kanan = R + 0,7 C + 0,7 Rs (urutan L R C LFE Ls Rs)
        putChannelMixingMatrix(
            ChannelMixingMatrix(
                6, 2,
                floatArrayOf(
                    0.5f, 0f,
                    0f, 0.5f,
                    0.35f, 0.35f,
                    0f, 0f,
                    0.35f, 0f,
                    0f, 0.35f,
                ),
            )
        )
    },
    SonicAudioProcessor().apply { setOutputSampleRateHz(HZ_HASIL) },
)
