package id.racik.editor.media

import android.content.Context
import android.util.Base64
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

/** Kunci API dan nama model, disimpan hanya di HP ini. */
object Pengaturan {
    private fun sp(ctx: Context) = ctx.getSharedPreferences("pengaturan", Context.MODE_PRIVATE)
    fun kunciEleven(ctx: Context) = sp(ctx).getString("kunci_eleven", "").orEmpty().trim()
    fun kunciGemini(ctx: Context) = sp(ctx).getString("kunci_gemini", "").orEmpty().trim()
    fun modelGambar(ctx: Context) = sp(ctx).getString("model_gambar", "").orEmpty().ifBlank { "gemini-3.1-flash-image" }
    fun modelVideo(ctx: Context) = sp(ctx).getString("model_video", "").orEmpty().ifBlank { "gemini-omni-1.1-flash" }
    fun simpan(ctx: Context, eleven: String, gemini: String, gambar: String, video: String) {
        sp(ctx).edit().putString("kunci_eleven", eleven.trim()).putString("kunci_gemini", gemini.trim())
            .putString("model_gambar", gambar.trim()).putString("model_video", video.trim()).apply()
    }
}

class GagalAi(pesan: String) : Exception(pesan)

private fun bacaGalat(c: HttpURLConnection): String {
    val teks = runCatching { (c.errorStream ?: c.inputStream).bufferedReader().readText() }.getOrDefault("")
    val pesan = runCatching {
        val o = JSONObject(teks)
        o.optJSONObject("error")?.optString("message")?.takeIf { it.isNotBlank() }
            ?: o.optJSONObject("detail")?.optString("message")?.takeIf { it.isNotBlank() }
            ?: o.optString("detail").takeIf { it.isNotBlank() }
    }.getOrNull()
    return "(${c.responseCode}) " + (pesan ?: teks.take(200))
}

private fun buka(url: String, metode: String, kepala: Map<String, String>, waktuMs: Int = 120_000): HttpURLConnection {
    val c = URL(url).openConnection() as HttpURLConnection
    c.requestMethod = metode
    c.connectTimeout = 20_000
    c.readTimeout = waktuMs
    kepala.forEach { (k, v) -> c.setRequestProperty(k, v) }
    return c
}

/** ElevenLabs: suara dari teks, tiru suara, terjemah suara. */
object ElevenLabs {
    private const val DASAR = "https://api.elevenlabs.io"

    private fun kunci(ctx: Context): String = Pengaturan.kunciEleven(ctx).ifBlank {
        throw GagalAi("Kunci API ElevenLabs belum diisi. Isi di menu Saya > Pengaturan AI.")
    }

    data class Suara(val id: String, val nama: String)

    fun daftarSuara(ctx: Context): List<Suara> {
        val c = buka("$DASAR/v1/voices", "GET", mapOf("xi-api-key" to kunci(ctx)))
        if (c.responseCode !in 200..299) throw GagalAi("ElevenLabs menolak: ${bacaGalat(c)}")
        val o = JSONObject(c.inputStream.bufferedReader().readText())
        val a = o.optJSONArray("voices") ?: JSONArray()
        return (0 until a.length()).map { a.getJSONObject(it) }.map { Suara(it.optString("voice_id"), it.optString("name")) }
    }

    fun bicara(ctx: Context, teks: String, suaraId: String): File {
        val c = buka("$DASAR/v1/text-to-speech/$suaraId?output_format=mp3_44100_128", "POST",
            mapOf("xi-api-key" to kunci(ctx), "Content-Type" to "application/json", "Accept" to "audio/mpeg"))
        c.doOutput = true
        c.outputStream.use { it.write(JSONObject().put("text", teks).put("model_id", "eleven_multilingual_v2").toString().toByteArray()) }
        if (c.responseCode !in 200..299) throw GagalAi("ElevenLabs menolak: ${bacaGalat(c)}")
        val f = File(File(ctx.filesDir, "suarateks").apply { mkdirs() }, "eleven_${System.currentTimeMillis()}.mp3")
        c.inputStream.use { inp -> f.outputStream().use { inp.copyTo(it) } }
        return f
    }

    private fun multipart(c: HttpURLConnection, bidang: Map<String, String>, berkas: List<Pair<String, File>>) {
        val batas = "----bringas${System.nanoTime()}"
        c.doOutput = true
        c.setRequestProperty("Content-Type", "multipart/form-data; boundary=$batas")
        c.outputStream.use { o ->
            fun tulis(s: String) = o.write(s.toByteArray())
            bidang.forEach { (k, v) -> tulis("--$batas\r\nContent-Disposition: form-data; name=\"$k\"\r\n\r\n$v\r\n") }
            berkas.forEach { (k, f) ->
                val mime = if (f.name.endsWith(".wav")) "audio/wav" else if (f.name.endsWith(".mp3")) "audio/mpeg" else "audio/mp4"
                tulis("--$batas\r\nContent-Disposition: form-data; name=\"$k\"; filename=\"${f.name}\"\r\nContent-Type: $mime\r\n\r\n")
                f.inputStream().use { it.copyTo(o) }
                tulis("\r\n")
            }
            tulis("--$batas--\r\n")
        }
    }

    /** Tiru suara dari rekaman (minimal sekitar 30 detik suara jelas). Kembalikan id suara baru. */
    fun tiru(ctx: Context, nama: String, contoh: File): String {
        val c = buka("$DASAR/v1/voices/add", "POST", mapOf("xi-api-key" to kunci(ctx)))
        multipart(c, mapOf("name" to nama), listOf("files" to contoh))
        if (c.responseCode !in 200..299) throw GagalAi("ElevenLabs menolak meniru suara: ${bacaGalat(c)}")
        return JSONObject(c.inputStream.bufferedReader().readText()).optString("voice_id").ifBlank { throw GagalAi("Tidak ada id suara dari ElevenLabs.") }
    }

    /** Terjemah suara (dubbing). Kembalikan berkas suara hasil terjemahan. */
    fun terjemah(ctx: Context, sumber: File, bahasa: String, onTahap: (String) -> Unit): File {
        val k = kunci(ctx)
        val c = buka("$DASAR/v1/dubbing", "POST", mapOf("xi-api-key" to k))
        multipart(c, mapOf("target_lang" to bahasa, "num_speakers" to "0", "watermark" to "true"), listOf("file" to sumber))
        if (c.responseCode !in 200..299) throw GagalAi("ElevenLabs menolak terjemah: ${bacaGalat(c)}")
        val id = JSONObject(c.inputStream.bufferedReader().readText()).optString("dubbing_id")
        if (id.isBlank()) throw GagalAi("Tidak ada id terjemahan dari ElevenLabs.")
        val mulai = System.currentTimeMillis()
        while (true) {
            Thread.sleep(5000)
            val s = buka("$DASAR/v1/dubbing/$id", "GET", mapOf("xi-api-key" to k))
            if (s.responseCode !in 200..299) throw GagalAi("ElevenLabs: ${bacaGalat(s)}")
            val o = JSONObject(s.inputStream.bufferedReader().readText())
            val st = o.optString("status")
            onTahap("Menerjemahkan ($st)")
            if (st == "dubbed") break
            if (st == "failed") throw GagalAi("Terjemahan gagal: ${o.optString("error")}")
            if (System.currentTimeMillis() - mulai > 15 * 60_000) throw GagalAi("Terjemahan terlalu lama.")
        }
        val a = buka("$DASAR/v1/dubbing/$id/audio/$bahasa", "GET", mapOf("xi-api-key" to k), 300_000)
        if (a.responseCode !in 200..299) throw GagalAi("ElevenLabs: ${bacaGalat(a)}")
        val jenis = a.contentType.orEmpty()
        val f = File(File(ctx.filesDir, "terjemah").apply { mkdirs() }, "terjemah_$id" + if (jenis.contains("mp4")) ".mp4" else ".mp3")
        a.inputStream.use { inp -> f.outputStream().use { inp.copyTo(it) } }
        return f
    }
}

/** Google Gemini: buat gambar dan video dari tulisan (Interactions API). */
object Gemini {
    private const val DASAR = "https://generativelanguage.googleapis.com/v1beta"

    private fun kunci(ctx: Context): String = Pengaturan.kunciGemini(ctx).ifBlank {
        throw GagalAi("Kunci API Gemini belum diisi. Isi di menu Saya > Pengaturan AI.")
    }

    private fun minta(ctx: Context, body: JSONObject, waktuMs: Int): JSONObject {
        val c = buka("$DASAR/interactions", "POST", mapOf(
            "x-goog-api-key" to kunci(ctx), "Content-Type" to "application/json", "Api-Revision" to "2026-05-20",
        ), waktuMs)
        c.doOutput = true
        c.outputStream.use { it.write(body.toString().toByteArray()) }
        if (c.responseCode !in 200..299) throw GagalAi("Gemini menolak: ${bacaGalat(c)}")
        return JSONObject(c.inputStream.bufferedReader().readText())
    }

    /** Cari blok keluaran jenis tertentu (image/video) di mana pun dalam jawaban. */
    private fun cariBlok(x: Any?, jenis: String): JSONObject? {
        when (x) {
            is JSONObject -> {
                if (x.optString("type") == jenis && (x.has("data") || x.has("uri"))) return x
                for (k in x.keys()) cariBlok(x.opt(k), jenis)?.let { return it }
            }
            is JSONArray -> for (i in 0 until x.length()) cariBlok(x.opt(i), jenis)?.let { return it }
        }
        return null
    }

    fun gambar(ctx: Context, perintah: String, rasio: String): File {
        val body = JSONObject()
            .put("model", Pengaturan.modelGambar(ctx))
            .put("input", JSONArray().put(JSONObject().put("type", "text").put("text", perintah)))
            .put("response_format", JSONObject().put("type", "image").put("mime_type", "image/png").put("aspect_ratio", rasio))
        val o = minta(ctx, body, 180_000)
        val b = cariBlok(o, "image") ?: throw GagalAi("Gemini tidak mengirim gambar. Coba ubah kalimat perintahnya.")
        val f = File(File(ctx.filesDir, "ai").apply { mkdirs() }, "gambar_${System.currentTimeMillis()}.png")
        f.writeBytes(Base64.decode(b.optString("data"), Base64.DEFAULT))
        return f
    }

    fun video(ctx: Context, perintah: String, rasio: String, onTahap: (String) -> Unit): File {
        onTahap("Membuat video (bisa beberapa menit)")
        val body = JSONObject()
            .put("model", Pengaturan.modelVideo(ctx))
            .put("input", perintah)
            .put("response_format", JSONObject().put("type", "video").put("aspect_ratio", rasio).put("delivery", "uri"))
        val o = minta(ctx, body, 600_000)
        val b = cariBlok(o, "video") ?: throw GagalAi("Gemini tidak mengirim video. Coba ubah kalimat perintahnya.")
        val f = File(File(ctx.filesDir, "ai").apply { mkdirs() }, "video_${System.currentTimeMillis()}.mp4")
        val data = b.optString("data")
        if (data.isNotBlank()) {
            f.writeBytes(Base64.decode(data, Base64.DEFAULT)); return f
        }
        val uri = b.optString("uri")
        val idBerkas = Regex("files/([^:/?]+)").find(uri)?.groupValues?.get(1) ?: throw GagalAi("Alamat video dari Gemini tidak dikenal.")
        val k = kunci(ctx)
        val mulai = System.currentTimeMillis()
        while (true) {
            val s = buka("$DASAR/files/$idBerkas", "GET", mapOf("x-goog-api-key" to k))
            if (s.responseCode !in 200..299) throw GagalAi("Gemini: ${bacaGalat(s)}")
            val st = JSONObject(s.inputStream.bufferedReader().readText()).optString("state")
            if (st == "ACTIVE") break
            if (st == "FAILED") throw GagalAi("Video gagal dibuat oleh Gemini.")
            if (System.currentTimeMillis() - mulai > 10 * 60_000) throw GagalAi("Video terlalu lama.")
            onTahap("Menunggu video siap")
            Thread.sleep(5000)
        }
        val d = buka("$DASAR/files/$idBerkas:download?alt=media", "GET", mapOf("x-goog-api-key" to k), 300_000)
        d.instanceFollowRedirects = true
        if (d.responseCode !in 200..299) throw GagalAi("Gemini: ${bacaGalat(d)}")
        d.inputStream.use { inp -> f.outputStream().use { inp.copyTo(it) } }
        return f
    }
}
