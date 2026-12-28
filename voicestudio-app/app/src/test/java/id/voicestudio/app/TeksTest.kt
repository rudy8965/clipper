package id.voicestudio.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TeksTest {
    @Test
    fun terbilangDasar() {
        assertEquals("nol", Teks.terbilang(0))
        assertEquals("sebelas", Teks.terbilang(11))
        assertEquals("dua belas", Teks.terbilang(12))
        assertEquals("dua puluh satu", Teks.terbilang(21))
        assertEquals("seratus lima", Teks.terbilang(105))
        assertEquals("seribu sembilan ratus sembilan puluh sembilan", Teks.terbilang(1999))
        assertEquals("tiga ribu", Teks.terbilang(3000))
        assertEquals("dua juta lima ratus ribu", Teks.terbilang(2_500_000))
    }

    @Test
    fun angkaDiNaskah() {
        assertEquals("Mukaku dipakai tiga ribu kali.", Teks.normalkan("Mukaku dipakai 3.000 kali."))
        assertEquals("Nyawaku tinggal tiga.", Teks.normalkan("Nyawaku tinggal 3."))
        assertEquals("waktu umur dua belas", Teks.normalkan("waktu umur 12"))
        assertEquals("jam tujuh lewat tiga puluh pagi", Teks.normalkan("jam 07.30 pagi"))
        assertEquals("harganya lima puluh ribu rupiah", Teks.normalkan("harganya Rp 50.000"))
        assertEquals("diskon dua puluh persen", Teks.normalkan("diskon 20%"))
        assertEquals("juara ketiga", Teks.normalkan("juara ke-3"))
        assertEquals("juara pertama", Teks.normalkan("juara ke-1"))
        assertEquals("dua koma lima kilo", Teks.normalkan("2,5 kilo"))
        assertEquals("nonton tivi", Teks.normalkan("nonton TV"))
        assertEquals("Pak erte", Teks.normalkan("Pak RT"))
        assertEquals("yang ini", Teks.normalkan("yg ini"))
    }

    @Test
    fun formatMesin() {
        assertEquals("<id>Halo, Arga.</id>", Teks.siapkanUntukMesin("Halo , Arga"))
        assertEquals("<id>\"Siapa itu?\"</id>", Teks.siapkanUntukMesin("“Siapa itu?”"))
        assertEquals("<id>Malam - sepi.</id>", Teks.siapkanUntukMesin("Malam — sepi."))
        val t = Teks.untukMesin("[whispers] Jangan bilang 2 orang, ya.")
        assertEquals("<id>Jangan bilang dua orang, ya.</id>", t)
        assertFalse(t.contains("["))
        assertTrue(Teks.untukMesin("Wah 😀 seru").startsWith("<id>Wah"))
    }
}
