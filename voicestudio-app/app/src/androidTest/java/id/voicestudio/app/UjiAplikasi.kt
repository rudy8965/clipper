package id.voicestudio.app

import android.app.Application
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.provider.MediaStore
import android.util.Log
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.*
import org.junit.Before
import org.junit.FixMethodOrder
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.MethodSorters
import java.io.File
import java.util.zip.ZipInputStream

/**
 * Uji semua bagian aplikasi di emulator dengan mesin VoiceStudio sungguhan (tanpa internet).
 * Contoh suara tiap narator disimpan ke folder contoh/ supaya bisa didengar dari laporan uji.
 */
@RunWith(AndroidJUnit4::class)
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
class UjiAplikasi {
    @get:Rule val compose = createEmptyComposeRule()

    private val ins = InstrumentationRegistry.getInstrumentation()
    private val ctx: Context get() = ins.targetContext
    private val luar get() = ctx.getExternalFilesDir(null)!!

    private val NASKAH = """
        Narator: Malam itu, rumah Arga sangat sepi.
        Arga: "Bah, game ini buatan Abah waktu umur 12?"
        Abah berbisik, "Itu rahasia, Ga. Jangan bilang Bunda."
        Bunda: Arga! Sudah jam 10.30, tidur!
        Kak Nayla: Nyawamu tinggal 3, lho.
    """.trimIndent()

    private fun lapor(s: String) { Log.i("VOICESTUDIO_UJI", s) }

    @Before
    fun siapkan() {
        File(luar, "layar").mkdirs(); File(luar, "contoh").mkdirs()
    }

    private fun layar(nama: String) {
        Thread.sleep(700)
        val bmp: Bitmap? = ins.uiAutomation.takeScreenshot()
        if (bmp != null) File(luar, "layar/$nama.png").outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private fun tunggu(detik: Int, apa: String, kondisi: () -> Boolean) {
        val batas = System.currentTimeMillis() + detik * 1000L
        while (System.currentTimeMillis() < batas) { if (kondisi()) return; Thread.sleep(250) }
        fail("waktu habis menunggu: $apa")
    }

    /** 1. Mesin dimuat dari APK dan semua 10 narator ada. */
    @Test
    fun a_mesinDanSemuaNarator() {
        val awal = System.currentTimeMillis()
        Mesin.muat(ctx).use { m ->
            val lama = System.currentTimeMillis() - awal
            val daftar = Mesin.daftarNarator(ctx)
            lapor("mesin dimuat ${lama} ms, ${m.sampleRate} Hz, narator: $daftar")
            assertEquals(listOf("F1", "F2", "F3", "F4", "F5", "M1", "M2", "M3", "M4", "M5"), daftar)
            for (k in daftar) assertTrue("keterangan $k", Narator.KETERANGAN.containsKey(k))
        }
    }

    /** 2. Tiap narator membaca kalimat bahasa Indonesia: ada suara, tidak pecah, panjang wajar. */
    @Test
    fun b_semuaNaratorBahasaIndonesia() {
        val kalimat = "Malam itu, Arga menemukan surat di saku seragamnya. Nyawanya tinggal 3."
        Mesin.muat(ctx).use { m ->
            for (k in Mesin.daftarNarator(ctx)) {
                val awal = System.currentTimeMillis()
                val s = Audio.pudar(Audio.rapikan(m.bacakan(Teks.untukMesin(kalimat), m.gaya(k), 1.05f, 8, 7L)), m.sampleRate)
                val lama = (System.currentTimeMillis() - awal) / 1000.0
                val dur = Audio.durasi(s, m.sampleRate)
                val rms = Audio.rms(s)
                lapor("narator $k: ${"%.2f".format(dur)} dtk suara, rms ${"%.3f".format(rms)}, puncak ${"%.2f".format(Audio.puncak(s))}, dibuat ${"%.1f".format(lama)} dtk")
                assertTrue("$k tanpa NaN", s.none { it.isNaN() })
                assertTrue("$k panjang wajar ($dur)", dur in 2.5..12.0)
                assertTrue("$k ada suara (rms $rms)", rms > 0.01)
                assertTrue("$k tidak pecah", Audio.puncak(s) <= 0.9f)
                Audio.tulisWav(File(luar, "contoh/$k.wav"), s, m.sampleRate)
            }
            // kecepatan: 1.3x lebih pendek dari 0.8x
            val g = m.gaya("M2")
            val lambat = m.bacakan(Teks.untukMesin(kalimat), g, 0.8f * 1.05f, 8, 7L).size
            val cepat = m.bacakan(Teks.untukMesin(kalimat), g, 1.3f * 1.05f, 8, 7L).size
            lapor("kecepatan 0.8x ${lambat / m.sampleRate.toDouble()} dtk, 1.3x ${cepat / m.sampleRate.toDouble()} dtk")
            assertTrue("kecepatan berpengaruh", cepat < lambat * 0.8)
            // benih lain = intonasi lain, panjang sama
            val b1 = m.bacakan(Teks.untukMesin(kalimat), g, 1.05f, 5, 1L)
            val b2 = m.bacakan(Teks.untukMesin(kalimat), g, 1.05f, 5, 2L)
            assertEquals(b1.size, b2.size)
            assertFalse("benih lain menghasilkan suara lain", b1.contentEquals(b2))
            // kualitas Cepat/Halus jalan
            val t16 = System.currentTimeMillis(); m.bacakan(Teks.untukMesin("Halo."), g, 1.05f, 16, 3L)
            lapor("kualitas halus 16 langkah: ${(System.currentTimeMillis() - t16) / 1000.0} dtk")
        }
    }

    /** 3. Alur lengkap lewat layar: tempel naskah, pilih suara, buat, putar, ulangi, simpan M4A/WAV/ZIP. */
    @Test
    fun c_alurLengkapLewatLayar() {
        ctx.getSharedPreferences("pengaturan", Context.MODE_PRIVATE).edit().clear().commit()
        val sc = ActivityScenario.launch(MainActivity::class.java)
        lateinit var vm: VsModel
        sc.onActivity { a -> vm = androidx.lifecycle.ViewModelProvider(a)[VsModel::class.java] }
        tunggu(180, "mesin siap") { vm.mesinSiap || vm.galatMesin != null }
        assertNull("mesin tanpa galat", vm.galatMesin)
        layar("1_kosong")

        compose.onNodeWithTag("naskah").performTextInput(NASKAH)
        compose.waitForIdle()
        compose.onNodeWithTag("jumlah").assertTextContains("5 tokoh", substring = true)
        lapor("kalimat: " + vm.kalimat.joinToString(" | ") { "${it.tokoh}: ${it.teks}" })
        assertEquals(listOf("Narator", "Arga", "Abah", "Abah", "Bunda", "Bunda", "Kak Nayla"), vm.kalimat.map { it.tokoh })
        layar("2_naskah")

        compose.onNodeWithTag("lanjut").performScrollTo().performClick()
        compose.waitForIdle()
        layar("3_suara")
        // pilih F3 untuk Bunda lewat daftar semua narator
        compose.onNodeWithTag("daftar_suara").performScrollToNode(hasTestTag("pilih_Bunda"))
        compose.onNodeWithTag("pilih_Bunda").performClick()
        compose.waitForIdle()
        for (k in listOf("M1", "M2", "M3", "M4", "M5", "F1", "F2", "F3", "F4", "F5")) compose.onNodeWithTag("narator_$k").assertExists()
        layar("4_pilih_narator")
        compose.onNodeWithTag("narator_F3").performScrollTo().performClick()
        compose.waitForIdle()
        assertEquals("F3", vm.pilihan["Bunda"])
        // dengar contoh
        compose.onNodeWithTag("daftar_suara").performScrollToNode(hasTestTag("contoh_Narator"))
        compose.onNodeWithTag("contoh_Narator").performClick()
        tunggu(120, "contoh diputar") { vm.diputar?.startsWith("contoh:") == true }
        lapor("contoh diputar: ${vm.diputar}")
        layar("5_contoh")
        ins.runOnMainSync { vm.berhenti() }
        ins.runOnMainSync { vm.aturKecepatan("Kak Nayla", 1.1f); vm.aturLangkah(5) }

        compose.onNodeWithTag("daftar_suara").performScrollToNode(hasTestTag("buat"))
        layar("5b_suara_bawah")
        compose.onNodeWithTag("buat").performClick()
        val awal = System.currentTimeMillis()
        tunggu(20, "mulai") { vm.sedangJalan || vm.gabungan != null }
        layar("6_proses")
        tunggu(900, "semua kalimat jadi") { !vm.sedangJalan && vm.gabungan != null }
        lapor("7 kalimat jadi dalam ${(System.currentTimeMillis() - awal) / 1000.0} dtk; gabungan ${vm.gabunganDurasi} dtk")
        assertTrue(vm.baris.all { it.status == Status.JADI })
        layar("7_hasil")
        val jumlahDur = vm.baris.sumOf { it.durasi } + vm.jeda * (vm.baris.size - 1)
        assertEquals(jumlahDur, vm.gabunganDurasi, 0.05)
        File(ctx.filesDir, "hasil/gabungan.wav").copyTo(File(luar, "contoh/alur_gabungan.wav"), true)
        File(ctx.filesDir, "hasil/subtitle.srt").copyTo(File(luar, "contoh/alur_subtitle.srt"), true)

        // putar satu kalimat
        compose.onNodeWithTag("putar_1").performClick()
        tunggu(10, "putar baris 1") { vm.diputar == "baris:1" }
        ins.runOnMainSync { vm.berhenti() }

        // ulangi kalimat 2 -> berkas berubah, panjang tetap wajar
        val lama2 = vm.baris[1].berkas!!.readBytes()
        compose.onNodeWithTag("ulangi_2").performClick()
        tunggu(10, "ulangi mulai") { vm.sedangJalan }
        tunggu(300, "ulangi selesai") { !vm.sedangJalan }
        assertFalse("kalimat 2 berubah", lama2.contentEquals(vm.baris[1].berkas!!.readBytes()))

        // simpan ketiga jenis
        for (jenis in listOf("m4a", "wav", "zip")) {
            val sebelum = vm.tersimpanDi
            compose.onNodeWithTag("simpan_$jenis").performClick()
            tunggu(120, "simpan $jenis") { vm.tersimpanDi != sebelum && vm.tersimpanDi?.endsWith(".$jenis") == true }
            lapor("tersimpan: ${vm.tersimpanDi}")
        }
        layar("8_tersimpan")

        // periksa berkas di Download/VoiceStudio
        val cr = ctx.contentResolver
        val ada = HashMap<String, android.net.Uri>()
        cr.query(MediaStore.Downloads.EXTERNAL_CONTENT_URI, arrayOf(MediaStore.Downloads._ID, MediaStore.Downloads.DISPLAY_NAME, MediaStore.Downloads.RELATIVE_PATH), null, null, null)!!.use { c ->
            while (c.moveToNext()) if (c.getString(2)?.contains("VoiceStudio") == true)
                ada[c.getString(1)] = android.content.ContentUris.withAppendedId(MediaStore.Downloads.EXTERNAL_CONTENT_URI, c.getLong(0))
        }
        lapor("di Download/VoiceStudio: ${ada.keys}")
        val m4a = ada.entries.first { it.key.endsWith(".m4a") }
        val f = File(luar, "contoh/alur_gabungan.m4a")
        cr.openInputStream(m4a.value)!!.use { i -> f.outputStream().use { i.copyTo(it) } }
        val durM4a = M4a.durasi(f)
        lapor("m4a ${f.length()} byte, ${durM4a} dtk")
        assertEquals(vm.gabunganDurasi, durM4a, 0.3)
        val zip = ada.entries.first { it.key.endsWith(".zip") }
        val isi = ArrayList<String>()
        ZipInputStream(cr.openInputStream(zip.value)!!).use { z -> while (true) { val e = z.nextEntry ?: break; isi += e.name } }
        lapor("isi zip: $isi")
        assertEquals(7 + 4, isi.size)
        assertTrue(isi.containsAll(listOf("gabungan.wav", "subtitle.srt", "waktu.csv", "naskah.txt", "01_Narator.wav", "07_Kak_Nayla.wav")))
        sc.close()
    }

    /** 4. Teks yang dibagikan dari aplikasi lain langsung masuk ke Naskah. */
    @Test
    fun d_terimaTeksDariAplikasiLain() {
        val i = Intent(ctx, MainActivity::class.java).setAction(Intent.ACTION_SEND).setType("text/plain")
            .putExtra(Intent.EXTRA_TEXT, "Arga: Halo!\nAbah: Iya.")
        val sc = ActivityScenario.launch<MainActivity>(i)
        lateinit var vm: VsModel
        sc.onActivity { a -> vm = androidx.lifecycle.ViewModelProvider(a)[VsModel::class.java] }
        compose.waitForIdle()
        assertEquals(listOf("Arga", "Abah"), vm.tokoh)
        compose.onNodeWithTag("jumlah").assertTextContains("2 tokoh", substring = true)
        sc.close()
    }
}
