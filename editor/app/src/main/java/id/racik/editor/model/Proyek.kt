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
) {
    val panjangMs: Long get() = akhirMs - mulaiMs

    /** Lama klip di timeline setelah kecepatan. */
    val tampilMs: Long get() = if (foto) panjangMs else (panjangMs / kecepatan).toLong().coerceAtLeast(1)

    /** Rasio lebar/tinggi setelah diputar. */
    val rasio: Float
        get() {
            if (lebar <= 0 || tinggi <= 0) return 9f / 16f
            return if (rotasi % 180 == 0) lebar.toFloat() / tinggi else tinggi.toFloat() / lebar
        }

    fun keJson(): JSONObject = JSONObject()
        .put("id", id).put("uri", uri).put("foto", foto).put("mime", mime)
        .put("durasiAsliMs", durasiAsliMs).put("mulaiMs", mulaiMs).put("akhirMs", akhirMs)
        .put("lebar", lebar).put("tinggi", tinggi)
        .put("kecepatan", kecepatan.toDouble()).put("jagaNada", jagaNada)
        .put("volume", volume.toDouble()).put("rotasi", rotasi).put("nama", nama)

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
    val gayaSub: GayaSub = GayaSub.KATA_MENYALA,
    val subY: Float = 0.74f,
    val musik: MusikProyek? = null,
) {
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
        .put("gayaSub", gayaSub.name).put("subY", subY.toDouble())
        .put("musik", musik?.keJson() ?: JSONObject.NULL)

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
                gayaSub = runCatching { GayaSub.valueOf(o.optString("gayaSub")) }.getOrDefault(GayaSub.KATA_MENYALA),
                subY = o.optDouble("subY", 0.74).toFloat(),
                musik = MusikProyek.dariJson(o.optJSONObject("musik")),
            )
        }
    }
}
