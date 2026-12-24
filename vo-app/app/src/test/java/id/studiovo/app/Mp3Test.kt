package id.studiovo.app

import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.io.File

class Mp3Test {
    private val diam = File("src/main/assets/diam_mono.mp3")

    @Test
    fun durasiDiam() {
        assertEquals(1.045, Mp3.durasiDetik(diam), 0.01)
    }

    @Test
    fun gabungDenganJeda() {
        val b = diam.readBytes()
        val out = ByteArrayOutputStream()
        Mp3.gabung(listOf(diam, diam, diam), 0.5, b, File("src/main/assets/diam_stereo.mp3").readBytes(), out)
        val tmp = File.createTempFile("gabung", ".mp3"); tmp.writeBytes(out.toByteArray())
        // 3 potongan + 2 jeda 0,5 detik (dibulatkan ke frame 1152 sampel)
        val satu = Mp3.durasiDetik(diam)
        val jeda = Math.round(0.5 * 44100 / 1152) * 1152 / 44100.0
        assertEquals(3 * satu + 2 * jeda, Mp3.durasiDetik(tmp), 0.001)
    }
}
