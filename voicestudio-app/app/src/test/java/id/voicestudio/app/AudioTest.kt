package id.voicestudio.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.zip.ZipInputStream
import kotlin.math.PI
import kotlin.math.sin

class AudioTest {
    private fun nada(detik: Double, sr: Int = 44100, keras: Float = 0.5f) =
        FloatArray((detik * sr).toInt()) { (keras * sin(2 * PI * 220 * it / sr)).toFloat() }

    @Test
    fun wavBolakBalik() {
        val s = nada(0.5)
        val f = File.createTempFile("uji", ".wav")
        Audio.tulisWav(f, s, 44100)
        assertEquals(44 + s.size * 2L, f.length())
        val w = Audio.bacaWav(f)
        assertEquals(44100, w.sampleRate)
        assertEquals(s.size, w.sampel.size)
        for (i in s.indices step 97) assertEquals(s[i], w.sampel[i], 1e-4f)
    }

    @Test
    fun gabungDenganJedaDanWaktuMulai() {
        val g = Audio.gabung(listOf(nada(1.0), nada(0.5), nada(2.0)), 44100, 0.4)
        assertEquals(1.0 + 0.4 + 0.5 + 0.4 + 2.0, Audio.durasi(g.sampel, 44100), 1e-3)
        assertEquals(listOf(0.0, 1.4, 2.3), g.mulai.map { Math.round(it * 1000) / 1000.0 })
        // jeda benar-benar diam
        assertEquals(0f, g.sampel[(1.2 * 44100).toInt()], 0f)
    }

    @Test
    fun rapikanMenurunkanYangPecah() {
        val s = nada(0.2, keras = 1.4f)
        val r = Audio.rapikan(s)
        assertTrue(Audio.puncak(r) <= 0.8901f)
        val aman = nada(0.2, keras = 0.5f)
        assertTrue(Audio.rapikan(aman) === aman)
        val p = Audio.pudar(aman, 44100)
        assertEquals(0f, p[0], 0f)
    }

    @Test
    fun subtitleSrt() {
        val srt = Audio.srt(listOf("[laughs] Halo.", "Iya."), listOf(0.0, 61.25), listOf(1.5, 0.75))
        assertEquals("1\n00:00:00,000 --> 00:00:01,500\nHalo.\n\n2\n00:01:01,250 --> 00:01:02,000\nIya.\n\n", srt)
    }

    @Test
    fun zipBerisiSemua() {
        val f = File.createTempFile("uji", ".wav"); Audio.tulisWav(f, nada(0.1), 44100)
        val o = ByteArrayOutputStream()
        Audio.zip(o, listOf("01_Arga.wav" to f), mapOf("subtitle.srt" to "x"))
        val nama = ArrayList<String>()
        ZipInputStream(o.toByteArray().inputStream()).use { z -> while (true) { val e = z.nextEntry ?: break; nama += e.name } }
        assertEquals(listOf("01_Arga.wav", "subtitle.srt"), nama)
        assertEquals("Kak_Nayla", Audio.namaAman("Kak Nayla"))
    }

    @Test
    fun naratorBawaan() {
        val semua = listOf("F1", "F2", "F3", "F4", "F5", "M1", "M2", "M3", "M4", "M5")
        val b = Narator.bawaan(listOf("Narator", "Arga", "Bunda", "Abah", "Kak Nayla"), semua)
        assertEquals("M2", b["Narator"])
        assertTrue(b["Arga"]!!.startsWith("M"))
        assertTrue(b["Bunda"]!!.startsWith("F"))
        assertTrue(b["Abah"]!!.startsWith("M"))
        assertTrue(b["Kak Nayla"]!!.startsWith("F"))
        assertTrue(b["Arga"] != b["Abah"])
        assertEquals(10, Narator.KETERANGAN.size)
        assertEquals("M2 · berat", Narator.pendek("M2"))
    }
}
