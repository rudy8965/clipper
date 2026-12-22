package id.racik.editor.model

import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

/** Satu potongan di timeline. Waktu mulai/akhir dalam waktu media asli (ms). */
data class Klip(
    val id: String = UUID.randomUUID().toString(),
    val uri: String,
    val foto: Boolean,
    val mime: String,
    val durasiAsliMs: Long,
    val mulaiMs: Long,
    val akhirMs: Long,
    val lebar: Int,
    val tinggi: Int,
    val kecepatan: Float = 1f,
    val jagaNada: Boolean = true,
    val volume: Float = 1f,
    val rotasi: Int = 0,
    val nama: String = "",
    val filter: Filter = Filter.ASLI,
    val kuatFilter: Float = 1f,
    val atur: Sesuaian = Sesuaian(),
    val zoom: ZoomKlip = ZoomKlip.TANPA,
    val transisi: Transisi = Transisi.TANPA,
    val transisiMs: Long = 500,
    val cermin: Boolean = false,
    val potong: Potong = Potong(),
    /** Potongan-potongan satu klip berkurva kecepatan memakai grup yang sama. */
    val grupKurva: String? = null,
    val kurva: String? = null,
    val titikKurva: List<Float> = emptyList(),
    /** Uri video asli sebelum dibalik (untuk batal balik). */
    val balikDari: String? = null,
    /** Kurangi bising suara klip. */
    val kurangiBising: Boolean = false,
    /** Uri video asli sebelum latarnya dihapus. */
    val latarDari: String? = null,
) {
    val panjangMs: Long get() = akhirMs - mulaiMs

    /** Lama klip di timeline setelah kecepatan. */
    val tampilMs: Long get() = if (foto) panjangMs else (panjangMs / kecepatan).toLong().coerceAtLeast(1)

    /** Rasio lebar/tinggi setelah diputar. */
    val rasio: Float
        get() {
            if (lebar <= 0 || tinggi <= 0) return 9f / 16f
            val r = if (rotasi % 180 == 0) lebar.toFloat() / tinggi else tinggi.toFloat() / lebar
            val fw = (1f - potong.kiri - potong.kanan).coerceAtLeast(0.05f)
            val fh = (1f - potong.atas - potong.bawah).coerceAtLeast(0.05f)
            return r * fw / fh
        }

    fun keJson(): JSONObject = JSONObject()
        .put("id", id).put("uri", uri).put("foto", foto).put("mime", mime)
        .put("durasiAsliMs", durasiAsliMs).put("mulaiMs", mulaiMs).put("akhirMs", akhirMs)
        .put("lebar", lebar).put("tinggi", tinggi)
        .put("kecepatan", kecepatan.toDouble()).put("jagaNada", jagaNada)
        .put("volume", volume.toDouble()).put("rotasi", rotasi).put("nama", nama)
        .put("filter", filter.name).put("kuatFilter", kuatFilter.toDouble()).put("atur", atur.keJson())
        .put("zoom", zoom.name).put("transisi", transisi.name).put("transisiMs", transisiMs)
        .put("cermin", cermin).put("potong", potong.keJson())
        .put("grupKurva", grupKurva ?: JSONObject.NULL).put("kurva", kurva ?: JSONObject.NULL)
        .put("titikKurva", JSONArray().apply { titikKurva.forEach { put(it.toDouble()) } })
        .put("balikDari", balikDari ?: JSONObject.NULL)
        .put("kurangiBising", kurangiBising).put("latarDari", latarDari ?: JSONObject.NULL)

    companion object {
        const val FOTO_BAWAAN_MS = 3000L
        const val MIN_MS = 100L

        fun dariJson(o: JSONObject) = Klip(
            id = o.getString("id"),
            uri = o.getString("uri"),
            foto = o.optBoolean("foto"),
            mime = o.optString("mime", "video/mp4"),
            durasiAsliMs = o.getLong("durasiAsliMs"),
            mulaiMs = o.getLong("mulaiMs"),
            akhirMs = o.getLong("akhirMs"),
            lebar = o.optInt("lebar"),
            tinggi = o.optInt("tinggi"),
            kecepatan = o.optDouble("kecepatan", 1.0).toFloat(),
            jagaNada = o.optBoolean("jagaNada", true),
            volume = o.optDouble("volume", 1.0).toFloat(),
            rotasi = o.optInt("rotasi"),
            nama = o.optString("nama"),
            filter = runCatching { Filter.valueOf(o.optString("filter")) }.getOrDefault(Filter.ASLI),
            kuatFilter = o.optDouble("kuatFilter", 1.0).toFloat(),
            atur = Sesuaian.dariJson(o.optJSONObject("atur")),
            zoom = runCatching { ZoomKlip.valueOf(o.optString("zoom")) }.getOrDefault(ZoomKlip.TANPA),
            transisi = runCatching { Transisi.valueOf(o.optString("transisi")) }.getOrDefault(Transisi.TANPA),
            transisiMs = o.optLong("transisiMs", 500),
            cermin = o.optBoolean("cermin"),
            potong = Potong.dariJson(o.optJSONObject("potong")),
            grupKurva = o.optString("grupKurva").takeIf { it.isNotBlank() && it != "null" },
            kurva = o.optString("kurva").takeIf { it.isNotBlank() && it != "null" },
            titikKurva = o.optJSONArray("titikKurva")?.let { a -> (0 until a.length()).map { a.getDouble(it).toFloat() } } ?: emptyList(),
            balikDari = o.optString("balikDari").takeIf { it.isNotBlank() && it != "null" },
            kurangiBising = o.optBoolean("kurangiBising"),
            latarDari = o.optString("latarDari").takeIf { it.isNotBlank() && it != "null" },
        )
    }
}

enum class Rasio(val label: String, val w: Int, val h: Int, val keterangan: String) {
    R9_16("9:16", 9, 16, "TikTok, Reels, Shorts"),
    R1_1("1:1", 1, 1, "Kotak"),
    R4_5("4:5", 4, 5, "Feed Instagram"),
    R3_4("3:4", 3, 4, "Potret"),
    R16_9("16:9", 16, 9, "YouTube"),
    ASLI("Asli", 0, 0, "Ikuti klip pertama"),
}

data class Proyek(
    val id: String = UUID.randomUUID().toString(),
    val nama: String,
    val klip: List<Klip> = emptyList(),
    val rasio: Rasio = Rasio.R9_16,
    val penuhi: Boolean = true,
    val resolusi: Int = 1080,
    val fps: Int = 30,
    val dibuat: Long = System.currentTimeMillis(),
    val diubah: Long = System.currentTimeMillis(),
    val teks: List<LapisTeks> = emptyList(),
    val subtitle: List<BarisSub> = emptyList(),
    /** Indeks ke TEMPLATE_SUB. */
    val templateSub: Int = 0,
    val subY: Float = 0.74f,
    val musik: MusikProyek? = null,
    val stiker: List<LapisStiker> = emptyList(),
    val overlay: List<LapisOverlay> = emptyList(),
    val suara: List<LapisSuara> = emptyList(),
    val sampul: Sampul? = null,
) {
    val gayaSubTpl: TemplateSub get() = TEMPLATE_SUB[templateSub.coerceIn(0, TEMPLATE_SUB.lastIndex)]

    val durasiMs: Long get() = klip.sumOf { it.tampilMs }

    /** Rasio layar hasil (lebar/tinggi). */
    val rasioNyata: Float
        get() = if (rasio == Rasio.ASLI) klip.firstOrNull()?.rasio ?: (9f / 16f) else rasio.w.toFloat() / rasio.h

    /** Ukuran video hasil, sisi pendek = resolusi, kelipatan 2. */
    fun ukuranHasil(res: Int = resolusi): Pair<Int, Int> {
        val r = rasioNyata
        val (w, h) = if (r <= 1f) res.toFloat() to res / r else res * r to res.toFloat()
        fun genap(v: Float) = (Math.round(v / 2f) * 2).coerceAtLeast(2)
        return genap(w) to genap(h)
    }

    fun keJson(): JSONObject = JSONObject()
        .put("versi", 1)
        .put("id", id).put("nama", nama)
        .put("klip", JSONArray().apply { klip.forEach { put(it.keJson()) } })
        .put("rasio", rasio.name).put("penuhi", penuhi)
        .put("resolusi", resolusi).put("fps", fps)
        .put("dibuat", dibuat).put("diubah", diubah)
        .put("teks", JSONArray().apply { teks.forEach { put(it.keJson()) } })
        .put("subtitle", JSONArray().apply { subtitle.forEach { put(it.keJson()) } })
        .put("templateSub", templateSub).put("subY", subY.toDouble())
        .put("musik", musik?.keJson() ?: JSONObject.NULL)
        .put("stiker", JSONArray().apply { stiker.forEach { put(it.keJson()) } })
        .put("overlay", JSONArray().apply { overlay.forEach { put(it.keJson()) } })
        .put("suara", JSONArray().apply { suara.forEach { put(it.keJson()) } })
        .put("sampul", sampul?.keJson() ?: JSONObject.NULL)

    companion object {
        fun dariJson(o: JSONObject): Proyek {
            val arr = o.optJSONArray("klip") ?: JSONArray()
            return Proyek(
                id = o.getString("id"),
                nama = o.optString("nama", "Proyek"),
                klip = (0 until arr.length()).map { Klip.dariJson(arr.getJSONObject(it)) },
                rasio = runCatching { Rasio.valueOf(o.optString("rasio")) }.getOrDefault(Rasio.R9_16),
                penuhi = o.optBoolean("penuhi", true),
                resolusi = o.optInt("resolusi", 1080),
                fps = o.optInt("fps", 30),
                dibuat = o.optLong("dibuat"),
                diubah = o.optLong("diubah"),
                teks = o.optJSONArray("teks").daftar(LapisTeks::dariJson),
                subtitle = o.optJSONArray("subtitle").daftar(BarisSub::dariJson),
                templateSub = if (o.has("templateSub")) o.optInt("templateSub") else when (o.optString("gayaSub")) {
                    "KOTAK_HITAM" -> 1; "GARIS_TEBAL" -> 2; else -> 0
                },
                subY = o.optDouble("subY", 0.74).toFloat(),
                musik = MusikProyek.dariJson(o.optJSONObject("musik")),
                stiker = o.optJSONArray("stiker").daftar(LapisStiker::dariJson),
                overlay = o.optJSONArray("overlay").daftar(LapisOverlay::dariJson),
                suara = o.optJSONArray("suara").daftar(LapisSuara::dariJson),
                sampul = Sampul.dariJson(o.optJSONObject("sampul")),
            )
        }
    }
}
