package id.racik.editor.media

import android.content.Context
import android.os.Bundle
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import java.io.File
import java.util.Locale
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/** Suara dari teks memakai mesin suara bawaan HP (gratis, tanpa internet bila suara bahasanya sudah terpasang). */
object SuaraTeks {
    class Gagal(pesan: String) : Exception(pesan)

    /** Buat berkas WAV. Dipanggil di thread latar. nada & laju 0,5..2. */
    fun buat(ctx: Context, teks: String, bahasa: Locale, nada: Float, laju: Float): File {
        val siap = CountDownLatch(1)
        var status = TextToSpeech.ERROR
        val tts = TextToSpeech(ctx.applicationContext) { s -> status = s; siap.countDown() }
        try {
            if (!siap.await(15, TimeUnit.SECONDS) || status != TextToSpeech.SUCCESS) throw Gagal("Mesin suara HP tidak tersedia.")
            val t = tts
            val ada = t.isLanguageAvailable(bahasa)
            if (ada < TextToSpeech.LANG_AVAILABLE) throw Gagal("Suara bahasa ${bahasa.displayLanguage} belum terpasang di HP. Pasang lewat Setelan > Teks ke ucapan.")
            t.language = bahasa
            t.setPitch(nada)
            t.setSpeechRate(laju)
            val f = File(File(ctx.filesDir, "suarateks").apply { mkdirs() }, "teks_${System.currentTimeMillis()}.wav")
            val selesai = CountDownLatch(1)
            var galat: String? = null
            t.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                override fun onStart(id: String?) {}
                override fun onDone(id: String?) { selesai.countDown() }
                @Deprecated("lama") override fun onError(id: String?) { galat = "Gagal membuat suara."; selesai.countDown() }
                override fun onError(id: String?, kode: Int) { galat = "Gagal membuat suara (kode $kode)."; selesai.countDown() }
            })
            val r = t.synthesizeToFile(teks, Bundle(), f, "bringas")
            if (r != TextToSpeech.SUCCESS) throw Gagal("Gagal membuat suara.")
            if (!selesai.await(120, TimeUnit.SECONDS)) throw Gagal("Pembuatan suara terlalu lama.")
            galat?.let { throw Gagal(it) }
            if (!f.exists() || f.length() < 1000) throw Gagal("Suara kosong.")
            return f
        } finally {
            tts.shutdown()
        }
    }
}
