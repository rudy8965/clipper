package id.studiovo.app

import android.app.Application
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.graphics.Bitmap
import android.provider.MediaStore
import android.util.Log
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import okio.Buffer
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.util.Collections
import java.util.concurrent.TimeUnit

/**
 * Uji alur lengkap di emulator dengan server ElevenLabs tiruan:
 * tempel narasi -> kenali dialog -> suara per tokoh -> gabung -> simpan ke Download/VO.
 */
@RunWith(AndroidJUnit4::class)
class UjiAplikasi {
    @get:Rule val compose = createEmptyComposeRule()

    private val ins = InstrumentationRegistry.getInstrumentation()
    private val ctx: Context get() = ins.targetContext
    private lateinit var server: MockWebServer
    private val permintaan = Collections.synchronizedList(ArrayList<Pair<String, String>>())
    private lateinit var mp3: ByteArray

    private val NASKAH = """
        Pagi itu, Arga menemukan remot TV di dalam kulkas.
        Arga: "Bundaaa! Kenapa remotnya dingin?"
        Bunda tertawa. "Tanya Abah saja, Nak."
        Abah berbisik, "Jangan bilang siapa-siapa, ya."
    """.trimIndent()

    private fun lapor(s: String) { Log.i("STUDIOVO_UJI", s) }

    @Before
    fun siapkan() {
        mp3 = ctx.assets.open("diam_mono.mp3").readBytes()
        ctx.getSharedPreferences("pengaturan", Context.MODE_PRIVATE).edit().clear().commit()
        File(ctx.filesDir, "vo").deleteRecursively()
        server = MockWebServer()
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val jalur = request.path ?: ""
                val badan = request.body.readUtf8()
                permintaan += jalur to badan
                if (request.getHeader("xi-api-key") != "kunci-uji") return MockResponse().setResponseCode(401).setBody("{\"detail\":{\"status\":\"invalid_api_key\",\"message\":\"Invalid API key\"}}")
                return when {
                    jalur.startsWith("/v1/voices") -> MockResponse().setBody(
                        """{"voices":[
                          {"voice_id":"v_indah","name":"Indah","labels":{"gender":"female","age":"young"}},
                          {"voice_id":"v_ardi","name":"Ardi","labels":{"gender":"male","age":"young"}},
                          {"voice_id":"v_rani","name":"Rani","labels":{"gender":"female","age":"middle_aged"}},
                          {"voice_id":"v_angkasa","name":"Angkasa","labels":{"gender":"male","age":"middle_aged"}}
                        ]}""")
                    jalur.startsWith("/v1/user/subscription") -> MockResponse().setBody("""{"character_count":2760,"character_limit":10000}""")
                    jalur.startsWith("/v1/text-to-speech/") -> MockResponse().setHeader("Content-Type", "audio/mpeg")
                        .setBody(Buffer().write(mp3)).setBodyDelay(400, TimeUnit.MILLISECONDS)
                    else -> MockResponse().setResponseCode(404)
                }
            }
        }
        server.start()
        ElevenLabs.dasar = server.url("/").toString().trimEnd('/')
        File(ctx.getExternalFilesDir(null), "layar").mkdirs()
    }

    @After
    fun selesai() { server.shutdown() }

    private fun layar(nama: String) {
        Thread.sleep(600)
        val bmp: Bitmap? = ins.uiAutomation.takeScreenshot()
        if (bmp != null) File(ctx.getExternalFilesDir(null), "layar/$nama.png").outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private fun tunggu(detik: Int, kondisi: () -> Boolean) {
        val batas = System.currentTimeMillis() + detik * 1000L
        while (System.currentTimeMillis() < batas) { if (kondisi()) return; Thread.sleep(200) }
        fail("waktu habis menunggu")
    }

    private fun suaraUntuk(teksBagian: String): String? = synchronized(permintaan) {
        permintaan.firstOrNull { it.first.startsWith("/v1/text-to-speech/") && it.second.contains(teksBagian) }
            ?.first?.removePrefix("/v1/text-to-speech/")?.substringBefore("?")
    }

    private fun teksUntuk(teksBagian: String): String? = synchronized(permintaan) {
        permintaan.firstOrNull { it.first.startsWith("/v1/text-to-speech/") && it.second.contains(teksBagian) }
            ?.second?.let { JSONObject(it).getString("text") }
    }

    /** Alur inti tanpa layar: hasil, suara tiap tokoh, ekspresi, berkas MP3, simpan ke Download/VO. */
    @Test
    fun alurLengkap() {
        lateinit var vm: VoModel
        ins.runOnMainSync {
            vm = VoModel(ctx.applicationContext as Application)
            vm.simpanKunci("kunci-uji")
        }
        tunggu(15) { vm.suara.size == 4 }
        lapor("suara dimuat: ${vm.suara.map { it.nama }}; kuota ${vm.kuota}")
        ins.runOnMainSync { vm.jadikanVo(NASKAH) }
        tunggu(5) { vm.sedangJalan }
        tunggu(90) { !vm.sedangJalan }

        val baris = vm.kalimat.toList()
        lapor("kalimat: " + baris.joinToString(" | ") { "${it.tokoh}: ${it.teks} [${it.status}]" })
        assertEquals(listOf("Narator", "Arga", "Arga", "Narator", "Bunda", "Abah"), baris.map { it.tokoh })
        assertTrue(baris.all { it.status == Status.JADI })

        assertEquals("v_indah", vm.tokohSuara["Narator"])
        assertEquals("v_ardi", vm.tokohSuara["Arga"])
        assertEquals("v_rani", vm.tokohSuara["Bunda"])
        assertEquals("v_angkasa", vm.tokohSuara["Abah"])
        assertEquals("v_indah", suaraUntuk("remot TV di dalam kulkas"))
        assertEquals("v_ardi", suaraUntuk("Kenapa remotnya dingin"))
        assertEquals("v_rani", suaraUntuk("Tanya Abah saja"))
        assertEquals("v_angkasa", suaraUntuk("Jangan bilang"))
        assertEquals("[laughs] Tanya Abah saja, Nak.", teksUntuk("Tanya Abah saja"))
        assertEquals("[whispers] Jangan bilang siapa-siapa, ya.", teksUntuk("Jangan bilang"))
        val perKalimat = synchronized(permintaan) { permintaan.first { it.first.startsWith("/v1/text-to-speech/") } }
        assertTrue("format mp3", perKalimat.first.contains("output_format=mp3_44100_128"))
        assertEquals("eleven_v3", JSONObject(perKalimat.second).getString("model_id"))

        val hasil = vm.hasil
        assertNotNull("berkas hasil", hasil)
        val satu = Mp3.durasiDetik(File(baris[0].berkas!!))
        val jeda = Math.round(0.4 * 44100 / 1152) * 1152 / 44100.0
        assertEquals(6 * satu + 5 * jeda, vm.hasilDurasi, 0.01)
        assertNotNull("tersimpan di Download/VO", vm.tersimpanDi)
        assertTrue(vm.tersimpanDi!!.startsWith("Download/VO/"))
        lapor("hasil ${vm.hasilDurasi} detik, tersimpan di ${vm.tersimpanDi}")

        // berkas benar-benar ada di MediaStore
        val nama = vm.tersimpanDi!!.substringAfterLast('/')
        ctx.contentResolver.query(MediaStore.Downloads.EXTERNAL_CONTENT_URI, arrayOf(MediaStore.Downloads._ID),
            "${MediaStore.Downloads.DISPLAY_NAME} = ?", arrayOf(nama), "${MediaStore.Downloads._ID} DESC").use { c ->
            assertNotNull(c); assertTrue("ada di Download/VO", c!!.moveToFirst())
            val uri = android.content.ContentUris.withAppendedId(MediaStore.Downloads.EXTERNAL_CONTENT_URI, c.getLong(0))
            val ukuran = ctx.contentResolver.openInputStream(uri)!!.use { it.readBytes().size }
            assertEquals("ukuran berkas sama dengan hasil", hasil!!.length().toInt(), ukuran)
        }

        // buat ulang satu kalimat memakai suara lagi (versi baru), kalimat lain tidak dibuat ulang
        val sebelum = synchronized(permintaan) { permintaan.count { it.first.startsWith("/v1/text-to-speech/") } }
        ins.runOnMainSync { vm.buatUlang(1) }
        tunggu(5) { vm.sedangJalan }; tunggu(30) { !vm.sedangJalan }
        val sesudah = synchronized(permintaan) { permintaan.count { it.first.startsWith("/v1/text-to-speech/") } }
        assertEquals(sebelum + 1, sesudah)

        // ganti suara satu tokoh: hanya kalimat tokoh itu yang perlu dibuat lagi
        ins.runOnMainSync { vm.gantiSuaraTokoh("Abah", "v_ardi") }
        assertEquals(1, vm.kalimat.count { it.status != Status.JADI })
        lapor("LULUS alurLengkap")
    }

    @Test
    fun kunciSalahDitolak() {
        lateinit var vm: VoModel
        ins.runOnMainSync {
            vm = VoModel(ctx.applicationContext as Application)
            vm.simpanKunci("kunci-salah")
        }
        tunggu(15) { vm.pesan != null }
        assertTrue(vm.pesan!!.contains("ditolak"))
        lapor("LULUS kunciSalahDitolak: ${vm.pesan}")
    }

    /** Lewat layar seperti di HP: salin narasi, ketuk Tempel & jadikan VO, lalu buka semua layar. */
    @Test
    fun layarLengkap() {
        ctx.getSharedPreferences("pengaturan", Context.MODE_PRIVATE).edit().putString("kunci", "kunci-uji").commit()
        val sc = ActivityScenario.launch(MainActivity::class.java)
        compose.waitUntil(15_000) { compose.onAllNodesWithText("Tempel & jadikan VO").fetchSemanticsNodes().isNotEmpty() }
        compose.waitUntil(15_000) { compose.onAllNodesWithText("Kuota ElevenLabs bulan ini").fetchSemanticsNodes().isNotEmpty() }
        layar("1-tempel")
        ins.runOnMainSync {
            (ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager).setPrimaryClip(ClipData.newPlainText("naskah", NASKAH))
        }
        sc.onActivity { }
        compose.onNodeWithText("Tempel & jadikan VO").performClick()
        compose.waitUntil(10_000) { compose.onAllNodesWithText("Membuat VO…").fetchSemanticsNodes().isNotEmpty() }
        Thread.sleep(1200)
        layar("2-proses")
        compose.waitUntil(90_000) { compose.onAllNodesWithText("Naskah").fetchSemanticsNodes().size >= 2 }
        compose.waitUntil(30_000) { compose.onAllNodesWithText("6 kalimat", substring = true).fetchSemanticsNodes().isNotEmpty() }
        compose.waitUntil(30_000) { compose.onAllNodesWithText("Jadi 0:01").fetchSemanticsNodes().size >= 2 }
        layar("3-naskah")
        compose.onNodeWithText("Tokoh").performClick()
        compose.waitUntil(10_000) { compose.onAllNodesWithText("Tokoh & Suara").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithText("Indah  ›").assertExists()
        compose.onNodeWithText("Rani  ›").assertExists()
        layar("4-tokoh")
        compose.onNodeWithText("Hasil").performClick()
        compose.waitUntil(10_000) { compose.onAllNodesWithText("Sudah tersimpan").fetchSemanticsNodes().isNotEmpty() }
        layar("5-hasil")
        compose.onNodeWithContentDescription("Putar").performClick()
        Thread.sleep(800)
        layar("6-hasil-diputar")
        compose.onNodeWithText("Atur").performClick()
        compose.waitUntil(10_000) { compose.onAllNodesWithText("Kunci API ElevenLabs").fetchSemanticsNodes().isNotEmpty() }
        layar("7-atur")
        sc.close()
        lapor("LULUS layarLengkap")
    }
}
