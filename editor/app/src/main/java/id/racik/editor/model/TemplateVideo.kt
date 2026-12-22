package id.racik.editor.model

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.UUID

/** Satu teks di template: waktu relatif (0..1 dari panjang video) atau detik dari awal. */
data class TeksTemplate(val teks: String, val dariMs: Long, val lamaMs: Long, val tpl: Int, val x: Float, val y: Float) {
    fun keJson(): JSONObject = JSONObject().put("teks", teks).put("dariMs", dariMs).put("lamaMs", lamaMs).put("tpl", tpl).put("x", x.toDouble()).put("y", y.toDouble())
    companion object {
        fun dariJson(o: JSONObject) = TeksTemplate(o.optString("teks"), o.optLong("dariMs"), o.optLong("lamaMs", 3000), o.optInt("tpl"), o.optDouble("x", 0.5).toFloat(), o.optDouble("y", 0.18).toFloat())
    }
}

/** Template video lengkap: gaya yang dipasang sekaligus ke proyek (rasio, filter, transisi, teks, subtitle, stiker, musik, sampul). */
data class TemplateVideo(
    val id: String = UUID.randomUUID().toString(),
    val nama: String,
    val keterangan: String = "",
    val rasio: Rasio = Rasio.R9_16,
    val filter: Filter = Filter.ASLI,
    val transisi: Transisi = Transisi.TANPA,
    val transisiMs: Long = 500,
    val zoom: List<ZoomKlip> = emptyList(),
    val teks: List<TeksTemplate> = emptyList(),
    val templateSub: Int = 0,
    val stiker: List<JenisStiker> = emptyList(),
    val musikUri: String? = null,
    val musikNama: String? = null,
    val musikDurasiMs: Long = 0,
    val judulSampul: Boolean = true,
    val gayaSampul: Int = 1,
    val bawaan: Boolean = false,
) {
    fun keJson(): JSONObject = JSONObject().put("id", id).put("nama", nama).put("keterangan", keterangan)
        .put("rasio", rasio.name).put("filter", filter.name).put("transisi", transisi.name).put("transisiMs", transisiMs)
        .put("zoom", JSONArray().apply { zoom.forEach { put(it.name) } })
        .put("teks", JSONArray().apply { teks.forEach { put(it.keJson()) } })
        .put("templateSub", templateSub)
        .put("stiker", JSONArray().apply { stiker.forEach { put(it.name) } })
        .put("musikUri", musikUri ?: JSONObject.NULL).put("musikNama", musikNama ?: JSONObject.NULL).put("musikDurasiMs", musikDurasiMs)
        .put("judulSampul", judulSampul).put("gayaSampul", gayaSampul)

    /** Pasang template ke proyek. Klip dan subtitle tetap, gaya diganti. */
    fun pasang(p: Proyek): Proyek {
        val dur = p.durasiMs.coerceAtLeast(1000)
        var grupLalu: String? = null
        val klip = p.klip.mapIndexed { i, k ->
            val lanjutan = k.grupKurva != null && k.grupKurva == grupLalu
            grupLalu = k.grupKurva
            k.copy(
                filter = filter, kuatFilter = 1f,
                transisi = if (i == 0 || lanjutan) Transisi.TANPA else transisi, transisiMs = transisiMs,
                zoom = if (zoom.isEmpty()) k.zoom else zoom[i % zoom.size],
            )
        }
        val lt = teks.map { t ->
            val gaya = TEMPLATE_TEKS[t.tpl.coerceIn(0, TEMPLATE_TEKS.lastIndex)]
            val mulai = t.dariMs.coerceIn(0, (dur - 300).coerceAtLeast(0))
            LapisTeks(teks = t.teks, mulaiMs = mulai, akhirMs = (mulai + t.lamaMs).coerceAtMost(dur), gaya = gaya.gaya, font = gaya.font,
                warna = gaya.warna, animasi = gaya.animasi, ukuran = gaya.ukuran, x = t.x, y = t.y)
        }
        val st = stiker.mapIndexed { i, j ->
            val mulai = (dur * (i + 1) / (stiker.size + 1)).coerceAtMost(dur - 300)
            LapisStiker(jenis = j, mulaiMs = mulai, akhirMs = (mulai + 2000).coerceAtMost(dur), x = if (i % 2 == 0) 0.75f else 0.25f, y = 0.32f, ukuran = 0.26f)
        }
        val musik = if (musikUri != null) MusikProyek(musikUri, musikNama ?: "Musik", musikDurasiMs) else p.musik
        return p.copy(
            rasio = rasio, klip = klip, teks = lt, templateSub = templateSub, stiker = st, musik = musik,
            sampul = if (judulSampul) Sampul(waktuMs = minOf(1000L, dur / 2), judul = lt.firstOrNull()?.teks ?: p.nama, gaya = gayaSampul) else p.sampul,
        )
    }

    companion object {
        fun dariJson(o: JSONObject) = TemplateVideo(
            id = o.optString("id", UUID.randomUUID().toString()), nama = o.optString("nama", "Template"), keterangan = o.optString("keterangan"),
            rasio = runCatching { Rasio.valueOf(o.optString("rasio")) }.getOrDefault(Rasio.R9_16),
            filter = runCatching { Filter.valueOf(o.optString("filter")) }.getOrDefault(Filter.ASLI),
            transisi = runCatching { Transisi.valueOf(o.optString("transisi")) }.getOrDefault(Transisi.TANPA),
            transisiMs = o.optLong("transisiMs", 500),
            zoom = o.optJSONArray("zoom")?.let { a -> (0 until a.length()).mapNotNull { runCatching { ZoomKlip.valueOf(a.getString(it)) }.getOrNull() } } ?: emptyList(),
            teks = o.optJSONArray("teks").daftar(TeksTemplate::dariJson),
            templateSub = o.optInt("templateSub"),
            stiker = o.optJSONArray("stiker")?.let { a -> (0 until a.length()).mapNotNull { runCatching { JenisStiker.valueOf(a.getString(it)) }.getOrNull() } } ?: emptyList(),
            musikUri = o.optString("musikUri").takeIf { it.isNotBlank() && it != "null" },
            musikNama = o.optString("musikNama").takeIf { it.isNotBlank() && it != "null" },
            musikDurasiMs = o.optLong("musikDurasiMs"),
            judulSampul = o.optBoolean("judulSampul", true), gayaSampul = o.optInt("gayaSampul", 1),
        )

        /** Ambil gaya proyek sekarang jadi template baru. */
        fun dariProyek(nama: String, p: Proyek): TemplateVideo {
            val k0 = p.klip.firstOrNull()
            val tr = p.klip.drop(1).firstOrNull { it.transisi != Transisi.TANPA }
            return TemplateVideo(
                nama = nama, keterangan = "Template buatanmu", rasio = p.rasio, filter = k0?.filter ?: Filter.ASLI,
                transisi = tr?.transisi ?: Transisi.TANPA, transisiMs = tr?.transisiMs ?: 500,
                zoom = p.klip.map { it.zoom }.take(4).takeIf { z -> z.any { it != ZoomKlip.TANPA } } ?: emptyList(),
                teks = p.teks.map { lt ->
                    val idx = TEMPLATE_TEKS.indexOfFirst { it.gaya == lt.gaya && it.font == lt.font && it.warna == lt.warna }.coerceAtLeast(0)
                    TeksTemplate(lt.teks, lt.mulaiMs, lt.akhirMs - lt.mulaiMs, idx, lt.x, lt.y)
                },
                templateSub = p.templateSub, stiker = p.stiker.filter { it.jenis != JenisStiker.GAMBAR }.map { it.jenis },
                musikUri = p.musik?.uri, musikNama = p.musik?.nama, musikDurasiMs = p.musik?.durasiMs ?: 0,
                judulSampul = p.sampul != null, gayaSampul = p.sampul?.gaya ?: 1,
            )
        }

        val BAWAAN = listOf(
            TemplateVideo(nama = "Vlog santai", keterangan = "Hangat, pudar lembut, judul santai", filter = Filter.HANGAT, transisi = Transisi.PUDAR, transisiMs = 600,
                zoom = listOf(ZoomKlip.MASUK, ZoomKlip.KELUAR), teks = listOf(TeksTemplate("Hari yang seru", 300, 2800, 8, 0.5f, 0.16f)), templateSub = 3, stiker = listOf(JenisStiker.KILAU), bawaan = true),
            TemplateVideo(nama = "Berita cepat", keterangan = "Kotak berita, geser kiri", filter = Filter.CERAH, transisi = Transisi.GESER_KIRI, transisiMs = 400,
                teks = listOf(TeksTemplate("BERITA HARI INI", 0, 3500, 5, 0.5f, 0.12f)), templateSub = 1, bawaan = true),
            TemplateVideo(nama = "Sinematik", keterangan = "Warna film, gelap ke terang", rasio = Rasio.R9_16, filter = Filter.SINEMA, transisi = Transisi.HITAM, transisiMs = 900,
                zoom = listOf(ZoomKlip.MASUK), teks = listOf(TeksTemplate("Sebuah cerita", 500, 3000, 7, 0.5f, 0.5f)), templateSub = 12, bawaan = true),
            TemplateVideo(nama = "Meme lucu", keterangan = "Kuning tebal, stiker tawa", filter = Filter.ASLI, transisi = Transisi.ZOOM, transisiMs = 350,
                teks = listOf(TeksTemplate("PAS LAGI SERIUS...", 0, 2500, 1, 0.5f, 0.14f)), templateSub = 5, stiker = listOf(JenisStiker.TERTAWA, JenisStiker.LOL), bawaan = true),
            TemplateVideo(nama = "Promo produk", keterangan = "Cerah, kedip, panah", filter = Filter.CERAH, transisi = Transisi.KEDIP, transisiMs = 300,
                zoom = listOf(ZoomKlip.MASUK, ZoomKlip.KIRI), teks = listOf(TeksTemplate("PROMO SPESIAL", 0, 3000, 9, 0.5f, 0.15f)), templateSub = 7, stiker = listOf(JenisStiker.PANAH_BAWAH, JenisStiker.BINTANG), bawaan = true),
            TemplateVideo(nama = "Momen manis", keterangan = "Senja, putar lembut, hati", filter = Filter.SENJA, transisi = Transisi.PUDAR, transisiMs = 800,
                zoom = listOf(ZoomKlip.KELUAR), teks = listOf(TeksTemplate("Untukmu", 400, 3000, 3, 0.5f, 0.2f)), templateSub = 8, stiker = listOf(JenisStiker.HATI, JenisStiker.DUA_HATI), bawaan = true),
        )
    }
}

/** Template buatan sendiri, disimpan di HP. */
object GudangTemplate {
    private fun folder(ctx: Context) = File(ctx.filesDir, "template").apply { mkdirs() }
    fun semua(ctx: Context): List<TemplateVideo> = folder(ctx).listFiles { f -> f.name.endsWith(".json") }.orEmpty()
        .sortedByDescending { it.lastModified() }
        .mapNotNull { runCatching { TemplateVideo.dariJson(JSONObject(it.readText())) }.getOrNull() }
    fun simpan(ctx: Context, t: TemplateVideo) { File(folder(ctx), "${t.id}.json").writeText(t.keJson().toString()) }
    fun hapus(ctx: Context, id: String) { File(folder(ctx), "$id.json").delete() }
}
