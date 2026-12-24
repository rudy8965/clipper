package id.studiovo.app

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

/** Klien API ElevenLabs. Kunci API hanya dikirim ke api.elevenlabs.io. */
class ElevenLabs(private val kunci: String) {
    data class Suara(val id: String, val nama: String, val jenis: String?, val keterangan: String, val contoh: String?)
    data class Kuota(val terpakai: Int, val batas: Int)
    class Galat(val kode: Int, pesan: String) : Exception(pesan)

    companion object {
        const val MODEL_V3 = "eleven_v3"
        const val MODEL_V2 = "eleven_multilingual_v2"
        /** Alamat API; hanya diganti oleh uji otomatis (server tiruan). */
        @Volatile var dasar = "https://api.elevenlabs.io"
    }

    private fun sambung(jalur: String, metode: String): HttpURLConnection {
        val c = URL(dasar + jalur).openConnection() as HttpURLConnection
        c.requestMethod = metode
        c.connectTimeout = 20_000
        c.readTimeout = 120_000
        c.setRequestProperty("xi-api-key", kunci)
        c.setRequestProperty("Accept", if (jalur.startsWith("/v1/text-to-speech")) "audio/mpeg" else "application/json")
        return c
    }

    private fun bacaGalat(c: HttpURLConnection): Galat {
        val kode = c.responseCode
        val isi = try { c.errorStream?.bufferedReader()?.readText() ?: "" } catch (e: Exception) { "" }
        val pesan = try {
            val j = JSONObject(isi)
            val d = j.opt("detail")
            when (d) {
                is JSONObject -> d.optString("message", d.optString("status", isi))
                is String -> d
                else -> isi
            }
        } catch (e: Exception) { isi }
        return Galat(kode, pesan.ifBlank { "Galat $kode dari ElevenLabs" })
    }

    suspend fun daftarSuara(): List<Suara> = withContext(Dispatchers.IO) {
        val c = sambung("/v1/voices", "GET")
        try {
            if (c.responseCode != 200) throw bacaGalat(c)
            val j = JSONObject(c.inputStream.bufferedReader().readText())
            val arr = j.getJSONArray("voices")
            (0 until arr.length()).map { i ->
                val v = arr.getJSONObject(i)
                val label = v.optJSONObject("labels")
                val ket = listOfNotNull(
                    label?.optString("gender")?.takeIf { it.isNotBlank() }?.let { if (it == "female") "Perempuan" else if (it == "male") "Laki-laki" else it },
                    label?.optString("age")?.takeIf { it.isNotBlank() },
                    label?.optString("descriptive")?.takeIf { it.isNotBlank() } ?: label?.optString("description")?.takeIf { it.isNotBlank() },
                ).joinToString(" · ")
                Suara(
                    id = v.getString("voice_id"),
                    nama = v.optString("name"),
                    jenis = label?.optString("gender")?.takeIf { it.isNotBlank() },
                    keterangan = ket,
                    contoh = v.optString("preview_url").takeIf { it.startsWith("https://") },
                )
            }
        } finally { c.disconnect() }
    }

    suspend fun kuota(): Kuota = withContext(Dispatchers.IO) {
        val c = sambung("/v1/user/subscription", "GET")
        try {
            if (c.responseCode != 200) throw bacaGalat(c)
            val j = JSONObject(c.inputStream.bufferedReader().readText())
            Kuota(j.optInt("character_count"), j.optInt("character_limit"))
        } finally { c.disconnect() }
    }

    /** Membuat suara satu kalimat dan menyimpannya sebagai MP3. */
    suspend fun bicara(
        suaraId: String,
        teks: String,
        model: String,
        stabilitas: Float,
        kemiripan: Float,
        kecepatan: Float,
        teksSebelum: String?,
        teksSesudah: String?,
        keluar: File,
        pakaiKecepatan: Boolean = true,
    ) = withContext(Dispatchers.IO) {
        val badan = JSONObject()
        badan.put("text", teks)
        badan.put("model_id", model)
        val atur = JSONObject()
        // Eleven v3 hanya menerima kestabilan 0, 0,5 atau 1
        val st = if (model == MODEL_V3) (Math.round(stabilitas * 2f) / 2f) else stabilitas
        atur.put("stability", st.toDouble())
        atur.put("similarity_boost", kemiripan.toDouble())
        if (pakaiKecepatan) atur.put("speed", kecepatan.toDouble())
        badan.put("voice_settings", atur)
        if (model != MODEL_V3) {
            teksSebelum?.let { badan.put("previous_text", it) }
            teksSesudah?.let { badan.put("next_text", it) }
        }
        val c = sambung("/v1/text-to-speech/$suaraId?output_format=mp3_44100_128", "POST")
        try {
            c.doOutput = true
            c.setRequestProperty("Content-Type", "application/json")
            c.outputStream.use { it.write(badan.toString().toByteArray()) }
            if (c.responseCode != 200) throw bacaGalat(c)
            val sementara = File(keluar.parentFile, keluar.name + ".tmp")
            c.inputStream.use { inp -> sementara.outputStream().use { inp.copyTo(it) } }
            if (sementara.length() < 200) { sementara.delete(); throw Galat(0, "Suara yang diterima kosong") }
            sementara.renameTo(keluar)
        } finally { c.disconnect() }
    }

    /** Mengunduh contoh suara bawaan ElevenLabs (tidak memakai kuota). */
    suspend fun unduh(url: String, keluar: File) = withContext(Dispatchers.IO) {
        val c = URL(url).openConnection() as HttpURLConnection
        try {
            c.connectTimeout = 20_000; c.readTimeout = 60_000
            if (c.responseCode != 200) throw Galat(c.responseCode, "Contoh suara tidak bisa diunduh")
            c.inputStream.use { inp -> keluar.outputStream().use { inp.copyTo(it) } }
        } finally { c.disconnect() }
    }
}
