package id.racik.editor.model

import org.json.JSONObject
import java.util.UUID

/** Filter warna siap pakai. Nilai: terang, kontras, saturasi, suhu, warna rona (RGB), kekuatan rona, sudut gelap. */
enum class Filter(
    val label: String,
    val terang: Float = 0f,
    val kontras: Float = 0f,
    val saturasi: Float = 0f,
    val suhu: Float = 0f,
    val rona: Int = 0,
    val kuatRona: Float = 0f,
    val vignet: Float = 0f,
    val hitamPutih: Boolean = false,
) {
    ASLI("Asli"),
    HANGAT("Hangat", 0.03f, 0.05f, 0.08f, 0.45f, 0xFFFF8A3D.toInt(), 0.08f),
    DINGIN("Dingin", 0.0f, 0.06f, -0.05f, -0.45f, 0xFF3DA5FF.toInt(), 0.08f),
    SINEMA("Sinema", -0.04f, 0.22f, -0.15f, -0.1f, 0xFF0B5B5B.toInt(), 0.14f, 0.35f),
    VINTAGE("Vintage", 0.04f, -0.12f, -0.35f, 0.3f, 0xFFC9A46B.toInt(), 0.2f, 0.3f),
    HP("H/P", 0.0f, 0.18f, -1f, 0f, 0, 0f, 0.2f, true),
    CERAH("Cerah", 0.1f, 0.08f, 0.25f, 0.05f),
    SENJA("Senja", 0.0f, 0.12f, 0.15f, 0.35f, 0xFFFF3D7F.toInt(), 0.12f, 0.15f),
}

/** Penyesuaian warna manual, tiap nilai -1..1 (ketajaman 0..1). */
data class Sesuaian(
    val kecerahan: Float = 0f,
    val kontras: Float = 0f,
    val saturasi: Float = 0f,
    val suhu: Float = 0f,
    val bayangan: Float = 0f,
    val ketajaman: Float = 0f,
) {
    val kosong get() = this == Sesuaian()

    fun keJson(): JSONObject = JSONObject().put("kc", kecerahan.toDouble()).put("ko", kontras.toDouble())
        .put("sa", saturasi.toDouble()).put("su", suhu.toDouble()).put("ba", bayangan.toDouble()).put("ke", ketajaman.toDouble())

    companion object {
        fun dariJson(o: JSONObject?) = if (o == null) Sesuaian() else Sesuaian(
            o.optDouble("kc", 0.0).toFloat(), o.optDouble("ko", 0.0).toFloat(), o.optDouble("sa", 0.0).toFloat(),
            o.optDouble("su", 0.0).toFloat(), o.optDouble("ba", 0.0).toFloat(), o.optDouble("ke", 0.0).toFloat(),
        )
    }
}

enum class ZoomKlip(val label: String) { TANPA("Tanpa"), MASUK("Masuk pelan"), KELUAR("Keluar pelan"), KIRI("Geser kiri"), KANAN("Geser kanan") }

/** Transisi dari klip sebelumnya ke klip ini. */
enum class Transisi(val label: String) {
    TANPA("Tanpa"), PUDAR("Pudar"), HITAM("Hitam"), KEDIP("Kedip"), GESER_KIRI("Geser kiri"),
    GESER_ATAS("Geser atas"), ZOOM("Zoom"), PUTAR("Putar"),
}

/** Potongan bingkai (crop), pecahan 0..1 dari tiap tepi. */
data class Potong(val kiri: Float = 0f, val atas: Float = 0f, val kanan: Float = 0f, val bawah: Float = 0f) {
    val kosong get() = kiri <= 0.001f && atas <= 0.001f && kanan <= 0.001f && bawah <= 0.001f
    fun keJson(): JSONObject = JSONObject().put("l", kiri.toDouble()).put("t", atas.toDouble()).put("r", kanan.toDouble()).put("b", bawah.toDouble())

    companion object {
        fun dariJson(o: JSONObject?) = if (o == null) Potong() else Potong(
            o.optDouble("l", 0.0).toFloat(), o.optDouble("t", 0.0).toFloat(), o.optDouble("r", 0.0).toFloat(), o.optDouble("b", 0.0).toFloat(),
        )
    }
}

/** Kurva kecepatan siap pakai: 6 titik 0..1, kecepatan = 0,3 x 10^nilai (0,3x sampai 3x). */
val KURVA = linkedMapOf(
    "Montage" to listOf(0.6f, 0.6f, 0.2f, 0.2f, 0.6f, 0.6f),
    "Hero" to listOf(0.3f, 0.3f, 0.85f, 0.85f, 0.3f, 0.3f),
    "Bullet" to listOf(0.2f, 0.2f, 0.9f, 0.2f, 0.2f, 0.2f),
    "Lompat" to listOf(0.8f, 0.2f, 0.8f, 0.2f, 0.8f, 0.2f),
)

fun kecepatanKurva(nilai: Float) = (0.3 * Math.pow(10.0, nilai.toDouble())).toFloat()

/** Nilai kurva di posisi f (0..1), 6 titik disambung lurus. */
fun nilaiKurva(titik: List<Float>, f: Float): Float {
    if (titik.isEmpty()) return 0.5f
    val x = f.coerceIn(0f, 1f) * (titik.size - 1)
    val i = x.toInt().coerceAtMost(titik.size - 2).coerceAtLeast(0)
    if (titik.size == 1) return titik[0]
    val u = x - i
    return titik[i] * (1 - u) + titik[i + 1] * u
}

/** Stiker bawaan (digambar aplikasi sendiri) atau gambar PNG dari galeri. */
enum class JenisStiker(val label: String, val grup: String) {
    HATI("Hati", "Hati"), HATI_PECAH("Hati retak", "Hati"), DUA_HATI("Dua hati", "Hati"),
    PANAH_KANAN("Panah kanan", "Panah"), PANAH_BAWAH("Panah bawah", "Panah"), PANAH_LENGKUNG("Panah lengkung", "Panah"),
    BINTANG("Bintang", "Bintang"), KILAU("Kilau", "Bintang"), PETIR("Petir", "Bintang"),
    WOW("WOW", "Gelembung kata"), LOL("LOL", "Gelembung kata"), SERU("SERU!", "Gelembung kata"), OMG("OMG", "Gelembung kata"),
    SENYUM("Senyum", "Wajah"), TERTAWA("Tertawa", "Wajah"), KAGET("Kaget", "Wajah"),
    GAMBAR("Gambar", "Foto"),
}

data class LapisStiker(
    val id: String = UUID.randomUUID().toString(),
    val jenis: JenisStiker,
    val uri: String = "",
    val mulaiMs: Long,
    val akhirMs: Long,
    val x: Float = 0.5f,
    val y: Float = 0.4f,
    val ukuran: Float = 0.3f,
    val putar: Float = 0f,
    val goyang: Boolean = true,
) {
    fun keJson(): JSONObject = JSONObject().put("id", id).put("jenis", jenis.name).put("uri", uri)
        .put("mulaiMs", mulaiMs).put("akhirMs", akhirMs).put("x", x.toDouble()).put("y", y.toDouble())
        .put("ukuran", ukuran.toDouble()).put("putar", putar.toDouble()).put("goyang", goyang)

    companion object {
        fun dariJson(o: JSONObject) = LapisStiker(
            o.optString("id", UUID.randomUUID().toString()),
            runCatching { JenisStiker.valueOf(o.optString("jenis")) }.getOrDefault(JenisStiker.BINTANG),
            o.optString("uri"), o.optLong("mulaiMs"), o.optLong("akhirMs", 3000),
            o.optDouble("x", 0.5).toFloat(), o.optDouble("y", 0.4).toFloat(),
            o.optDouble("ukuran", 0.3).toFloat(), o.optDouble("putar", 0.0).toFloat(), o.optBoolean("goyang", true),
        )
    }
}

enum class BentukOverlay(val label: String) { KOTAK("Kotak"), BULAT("Bulat"), LINGKARAN("Lingkaran"), PENUH("Penuh") }

/** Video atau foto di atas video utama. x, y = titik tengah, lebar = pecahan lebar layar. */
data class LapisOverlay(
    val id: String = UUID.randomUUID().toString(),
    val uri: String,
    val foto: Boolean,
    val nama: String = "",
    val lebarAsli: Int,
    val tinggiAsli: Int,
    val rotasi: Int = 0,
    val mulaiMs: Long,
    val akhirMs: Long,
    val sumberMulaiMs: Long = 0,
    val durasiAsliMs: Long = 0,
    val x: Float = 0.5f,
    val y: Float = 0.32f,
    val lebar: Float = 0.5f,
    val bentuk: BentukOverlay = BentukOverlay.BULAT,
    val tembus: Float = 1f,
    val bingkai: Boolean = true,
    val volume: Float = 1f,
    /** Green screen: warna yang dibuat tembus (0 = mati). */
    val kunciWarna: Int = 0,
    val kunciKuat: Float = 0.4f,
) {
    val rasio: Float
        get() {
            // lebarAsli/tinggiAsli sudah sesuai tampilan (rotasi metadata sudah dihitung)
            if (lebarAsli <= 0 || tinggiAsli <= 0) return 1f
            return lebarAsli.toFloat() / tinggiAsli
        }

    fun keJson(): JSONObject = JSONObject().put("id", id).put("uri", uri).put("foto", foto).put("nama", nama)
        .put("lebarAsli", lebarAsli).put("tinggiAsli", tinggiAsli).put("rotasi", rotasi)
        .put("mulaiMs", mulaiMs).put("akhirMs", akhirMs).put("sumberMulaiMs", sumberMulaiMs).put("durasiAsliMs", durasiAsliMs)
        .put("x", x.toDouble()).put("y", y.toDouble()).put("lebar", lebar.toDouble()).put("bentuk", bentuk.name)
        .put("tembus", tembus.toDouble()).put("bingkai", bingkai).put("volume", volume.toDouble())
        .put("kunciWarna", kunciWarna).put("kunciKuat", kunciKuat.toDouble())

    companion object {
        fun dariJson(o: JSONObject) = LapisOverlay(
            o.optString("id", UUID.randomUUID().toString()), o.optString("uri"), o.optBoolean("foto"), o.optString("nama"),
            o.optInt("lebarAsli"), o.optInt("tinggiAsli"), o.optInt("rotasi"),
            o.optLong("mulaiMs"), o.optLong("akhirMs", 3000), o.optLong("sumberMulaiMs"), o.optLong("durasiAsliMs"),
            o.optDouble("x", 0.5).toFloat(), o.optDouble("y", 0.32).toFloat(), o.optDouble("lebar", 0.5).toFloat(),
            runCatching { BentukOverlay.valueOf(o.optString("bentuk")) }.getOrDefault(BentukOverlay.BULAT),
            o.optDouble("tembus", 1.0).toFloat(), o.optBoolean("bingkai", true), o.optDouble("volume", 1.0).toFloat(),
            o.optInt("kunciWarna"), o.optDouble("kunciKuat", 0.4).toFloat(),
        )
    }
}

enum class JenisSuara { REKAMAN, EFEK, SUARA_TEKS, TERJEMAH }

/** Suara tambahan di timeline: rekaman suara atau efek suara. */
data class LapisSuara(
    val id: String = UUID.randomUUID().toString(),
    val uri: String,
    val nama: String,
    val jenis: JenisSuara,
    val mulaiMs: Long,
    val panjangMs: Long,
    val volume: Float = 1f,
) {
    val akhirMs get() = mulaiMs + panjangMs

    fun keJson(): JSONObject = JSONObject().put("id", id).put("uri", uri).put("nama", nama).put("jenis", jenis.name)
        .put("mulaiMs", mulaiMs).put("panjangMs", panjangMs).put("volume", volume.toDouble())

    companion object {
        fun dariJson(o: JSONObject) = LapisSuara(
            o.optString("id", UUID.randomUUID().toString()), o.optString("uri"), o.optString("nama"),
            runCatching { JenisSuara.valueOf(o.optString("jenis")) }.getOrDefault(JenisSuara.EFEK),
            o.optLong("mulaiMs"), o.optLong("panjangMs", 1000), o.optDouble("volume", 1.0).toFloat(),
        )
    }
}

/** Sampul video: gambar dari bingkai video (waktuMs) atau dari galeri (uri), ditambah judul. */
data class Sampul(
    val waktuMs: Long = 0,
    val uri: String = "",
    val judul: String = "",
    val gaya: Int = 1,
    val tempelDiAwal: Boolean = true,
) {
    fun keJson(): JSONObject = JSONObject().put("waktuMs", waktuMs).put("uri", uri).put("judul", judul)
        .put("gaya", gaya).put("tempel", tempelDiAwal)

    companion object {
        fun dariJson(o: JSONObject?): Sampul? = if (o == null) null else Sampul(
            o.optLong("waktuMs"), o.optString("uri"), o.optString("judul"), o.optInt("gaya", 1), o.optBoolean("tempel", true),
        )
    }
}

/** Cara kata disorot dalam template subtitle. */
enum class Sorot { TANPA, AKTIF, KOTAK, BESAR, AKHIR, AKHIR_KOTAK }

/** Template subtitle siap pakai (gaya buatan sendiri, mirip ragam template subtitle CapCut). */
data class TemplateSub(
    val nama: String,
    val font: Int,
    val miring: Boolean,
    val besar: Boolean,
    val warna: Int,
    val sorot: Sorot,
    val warnaSorot: Int,
    val garis: Boolean = true,
    val kotakBaris: Boolean = false,
    val cahaya: Int = 0,
    val bayangan: Boolean = false,
    val skala: Float = 1f,
    val teksKotak: Int = 0xFFFFFFFF.toInt(),
)

private const val PUTIH = 0xFFFFFFFF.toInt()
private const val KUNING_T = 0xFFFACC15.toInt()

/** Font: 0 tebal, 4 sempit (lihat GambarLapis). Tiga pertama = gaya lama (Kata menyala, Kotak hitam, Garis tebal). */
val TEMPLATE_SUB = listOf(
    TemplateSub("Kata menyala", 0, false, false, PUTIH, Sorot.AKTIF, KUNING_T),
    TemplateSub("Kotak hitam", 0, false, false, PUTIH, Sorot.TANPA, 0, garis = false, kotakBaris = true),
    TemplateSub("Garis tebal", 0, false, false, PUTIH, Sorot.TANPA, 0),
    TemplateSub("Kotak ungu", 0, false, true, PUTIH, Sorot.KOTAK, 0xFF7C3AED.toInt()),
    TemplateSub("Merah tegas", 4, false, true, PUTIH, Sorot.AKTIF, 0xFFFF3B30.toInt(), skala = 1.08f),
    TemplateSub("Kuning besar", 0, false, false, 0xFFFDE047.toInt(), Sorot.BESAR, 0xFFFDE047.toInt(), skala = 1.2f),
    TemplateSub("Miring kuning", 0, true, true, PUTIH, Sorot.AKTIF, KUNING_T),
    TemplateSub("Kotak biru", 0, false, true, PUTIH, Sorot.KOTAK, 0xFF2563EB.toInt()),
    TemplateSub("Ungu redup", 0, false, true, 0xFFC4B5FD.toInt(), Sorot.AKTIF, PUTIH, garis = false, cahaya = 0xFF7C3AED.toInt()),
    TemplateSub("Kuning bercahaya", 0, false, true, KUNING_T, Sorot.AKTIF, PUTIH, cahaya = KUNING_T),
    TemplateSub("Miring hijau", 0, true, true, PUTIH, Sorot.AKTIF, 0xFF4ADE80.toInt(), skala = 1.05f),
    TemplateSub("Ungu di akhir", 4, false, true, PUTIH, Sorot.AKHIR_KOTAK, 0xFF7C3AED.toInt()),
    TemplateSub("Bayangan besar", 4, false, true, PUTIH, Sorot.TANPA, 0, garis = false, bayangan = true, skala = 1.25f),
    TemplateSub("Kuning di akhir", 0, false, true, PUTIH, Sorot.AKHIR, KUNING_T),
    TemplateSub("Biru neon", 0, false, true, 0xFFBFDBFE.toInt(), Sorot.AKTIF, PUTIH, garis = false, cahaya = 0xFF3B82F6.toInt()),
    TemplateSub("Kotak kuning", 0, false, true, PUTIH, Sorot.KOTAK, KUNING_T, skala = 0.9f, teksKotak = 0xFF111111.toInt()),
)
