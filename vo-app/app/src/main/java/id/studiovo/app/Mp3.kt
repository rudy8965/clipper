package id.studiovo.app

import java.io.File
import java.io.OutputStream

/**
 * Menggabung potongan MP3 per frame (tanpa encoder), dengan jeda diam di antaranya.
 * Semua potongan dari ElevenLabs memakai format yang sama (mp3 44,1 kHz), jadi frame bisa disambung langsung.
 */
object Mp3 {
    data class Frame(val awal: Int, val panjang: Int)
    data class Info(val sampleRate: Int, val mono: Boolean, val sampelPerFrame: Int)

    private val BITRATE_V1 = intArrayOf(0, 32, 40, 48, 56, 64, 80, 96, 112, 128, 160, 192, 224, 256, 320, 0)
    private val BITRATE_V2 = intArrayOf(0, 8, 16, 24, 32, 40, 48, 56, 64, 80, 96, 112, 128, 144, 160, 0)
    private val SR_V1 = intArrayOf(44100, 48000, 32000, 0)
    private val SR_V2 = intArrayOf(22050, 24000, 16000, 0)
    private val SR_V25 = intArrayOf(11025, 12000, 8000, 0)

    private class Kepala(val panjang: Int, val info: Info)

    private fun bacaKepala(b: ByteArray, i: Int): Kepala? {
        if (i + 4 > b.size) return null
        val b0 = b[i].toInt() and 0xFF
        val b1 = b[i + 1].toInt() and 0xFF
        val b2 = b[i + 2].toInt() and 0xFF
        val b3 = b[i + 3].toInt() and 0xFF
        if (b0 != 0xFF || (b1 and 0xE0) != 0xE0) return null
        val versi = (b1 shr 3) and 3 // 0=2.5, 2=2, 3=1
        val lapisan = (b1 shr 1) and 3 // 1 = layer III
        if (versi == 1 || lapisan != 1) return null
        val idxBitrate = (b2 shr 4) and 0xF
        val idxSr = (b2 shr 2) and 3
        val padding = (b2 shr 1) and 1
        val mono = ((b3 shr 6) and 3) == 3
        val bitrate = (if (versi == 3) BITRATE_V1 else BITRATE_V2)[idxBitrate] * 1000
        val sr = when (versi) { 3 -> SR_V1; 2 -> SR_V2; else -> SR_V25 }[idxSr]
        if (bitrate == 0 || sr == 0) return null
        val panjang = (if (versi == 3) 144 else 72) * bitrate / sr + padding
        if (panjang < 24) return null
        return Kepala(panjang, Info(sr, mono, if (versi == 3) 1152 else 576))
    }

    /** Daftar frame audio (tanpa tag ID3 dan tanpa frame keterangan Xing/Info). */
    fun frame(b: ByteArray): Pair<List<Frame>, Info?> {
        var i = 0
        if (b.size > 10 && b[0] == 'I'.code.toByte() && b[1] == 'D'.code.toByte() && b[2] == '3'.code.toByte()) {
            val ukuran = ((b[6].toInt() and 0x7F) shl 21) or ((b[7].toInt() and 0x7F) shl 14) or
                ((b[8].toInt() and 0x7F) shl 7) or (b[9].toInt() and 0x7F)
            i = 10 + ukuran + (if ((b[5].toInt() and 0x10) != 0) 10 else 0)
        }
        val hasil = ArrayList<Frame>()
        var info: Info? = null
        while (i + 4 <= b.size) {
            if (b[i] == 'T'.code.toByte() && i + 3 <= b.size && b[i + 1] == 'A'.code.toByte() && b[i + 2] == 'G'.code.toByte()) break
            val k = bacaKepala(b, i)
            if (k == null) { i++; continue }
            if (i + k.panjang > b.size) break
            if (hasil.isEmpty() && info == null && adaPenanda(b, i, k.panjang)) {
                info = k.info
                i += k.panjang
                continue
            }
            if (info == null) info = k.info
            hasil += Frame(i, k.panjang)
            i += k.panjang
        }
        return hasil to info
    }

    private fun adaPenanda(b: ByteArray, awal: Int, panjang: Int): Boolean {
        val akhir = minOf(awal + 48, awal + panjang - 4)
        for (j in awal + 4 until akhir) {
            val s = String(b, j, 4, Charsets.ISO_8859_1)
            if (s == "Xing" || s == "Info" || s == "VBRI") return true
        }
        return false
    }

    fun durasiDetik(f: File): Double {
        val (fr, info) = frame(f.readBytes())
        if (info == null) return 0.0
        return fr.size.toDouble() * info.sampelPerFrame / info.sampleRate
    }

    /**
     * @param diamMono, diamStereo isi berkas MP3 diam 44,1 kHz (dari assets)
     */
    fun gabung(potongan: List<File>, jedaDetik: Double, diamMono: ByteArray, diamStereo: ByteArray, keluar: OutputStream) {
        val frameDiamMono = frame(diamMono).first
        val frameDiamStereo = frame(diamStereo).first
        potongan.forEachIndexed { n, f ->
            val b = f.readBytes()
            val (fr, info) = frame(b)
            if (n > 0 && info != null && info.sampleRate == 44100 && jedaDetik > 0) {
                val sumber = if (info.mono) diamMono else diamStereo
                val daftar = if (info.mono) frameDiamMono else frameDiamStereo
                if (daftar.isNotEmpty()) {
                    val jumlah = Math.round(jedaDetik * info.sampleRate / info.sampelPerFrame).toInt()
                    for (j in 0 until jumlah) {
                        val d = daftar[j % daftar.size]
                        keluar.write(sumber, d.awal, d.panjang)
                    }
                }
            }
            for (x in fr) keluar.write(b, x.awal, x.panjang)
        }
        keluar.flush()
    }
}
