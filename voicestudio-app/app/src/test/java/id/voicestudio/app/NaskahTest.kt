package id.voicestudio.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class NaskahTest {
    private val N = PemecahNaskah.NARATOR

    private fun pecah(s: String) = PemecahNaskah.pecah(s).kalimat

    @Test
    fun narasiBiasaDipecahPerKalimat() {
        val k = pecah("Pagi itu, Arga menemukan remot TV... di dalam kulkas. Bunda cuma tersenyum. Siapa yang menaruhnya?")
        assertEquals(3, k.size)
        assertTrue(k.all { it.tokoh == N })
        assertEquals("Pagi itu, Arga menemukan remot TV... di dalam kulkas.", k[0].teks)
    }

    @Test
    fun barisBernama() {
        val k = pecah("Arga: \"Bundaaa! Kenapa remotnya dingin?\"\nKak Nayla: Aku tidak tahu.")
        assertEquals(listOf("Arga", "Arga", "Kak Nayla"), k.map { it.tokoh })
        assertEquals("Bundaaa!", k[0].teks)
    }

    @Test
    fun keteranganSesudahDialogDilewati() {
        val k = pecah("\"Tanya Abah saja, Nak,\" kata Bunda.")
        assertEquals(1, k.size)
        assertEquals("Bunda", k[0].tokoh)
        assertEquals("Tanya Abah saja, Nak,", k[0].teks)
    }

    @Test
    fun ekspresiDariKeterangan() {
        val k = pecah("Abah berbisik, \"Jangan bilang siapa-siapa, ya.\"")
        assertEquals(1, k.size)
        assertEquals("Abah", k[0].tokoh)
        assertEquals("[whispers] Jangan bilang siapa-siapa, ya.", k[0].teks)
    }

    @Test
    fun narasiSebelumDialogTetapDibaca() {
        val k = pecah("Bunda tertawa. \"Tanya Abah saja, Nak.\"")
        assertEquals(listOf(N, "Bunda"), k.map { it.tokoh })
        assertEquals("[laughs] Tanya Abah saja, Nak.", k[1].teks)
    }

    @Test
    fun dialogBergantianTanpaNama() {
        val k = pecah("\"Kamu yang taruh?\" tanya Arga.\n\"Bukan,\" jawab Abah.\n\"Terus siapa?\"\n\"Mana Abah tahu.\"")
        assertEquals(listOf("Arga", "Abah", "Arga", "Abah"), k.map { it.tokoh })
    }

    @Test
    fun kutipMelengkung() {
        val k = pecah("“Aku pulang!” seru Arga.")
        assertEquals("Arga", k[0].tokoh)
        assertEquals("[excited] Aku pulang!", k[0].teks)
    }

    @Test
    fun daftarTokoh() {
        val h = PemecahNaskah.pecah("Arga: Halo.\n\"Hai,\" kata Bunda.\nRumah sepi.")
        assertEquals(listOf(N, "Arga", "Bunda"), h.tokoh)
    }

    @Test
    fun tebakJenis() {
        assertEquals("female", PemecahNaskah.tebakJenis("Kak Nayla"))
        assertEquals("male", PemecahNaskah.tebakJenis("Abah"))
    }

    @Test
    fun ceritaOrangPertama() {
        val s = "Aku langsung lari ke ruang tamu. \"Abah! Ini siapa yang bikin?\"\n" +
            "Abah pura-pura membaca koran. \"Bikin apa?\" tanyanya santai.\n" +
            "Kak Nayla terkekeh dari dapur, \"Lucu, kok.\"\n" +
            "\"Kak Nayla!\" teriakku."
        val k = pecah(s)
        assertEquals(
            listOf(N, "Aku", "Aku", N, "Abah", "Kak Nayla", "Aku"),
            k.map { it.tokoh },
        )
        assertEquals("[laughs] Lucu, kok.", k[5].teks)
        assertEquals("[shouts] Kak Nayla!", k[6].teks)
    }
}
