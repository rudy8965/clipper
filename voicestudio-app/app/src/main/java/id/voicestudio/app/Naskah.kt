package id.voicestudio.app

/** Satu potongan VO: satu kalimat yang dibacakan satu tokoh. */
data class Kalimat(
    val tokoh: String,
    val teks: String,
)

/**
 * Memecah narasi bahasa Indonesia jadi kalimat per tokoh, tanpa internet.
 *
 * - `Arga: "Halo"` atau `Arga: Halo`  -> dibaca Arga
 * - `"Halo," kata Bunda.`             -> "Halo" dibaca Bunda, keterangan "kata Bunda" dilewati
 * - `Bunda tertawa. "Tanya Abah."`    -> "Bunda tertawa." dibaca narator, dialognya dibaca Bunda + [laughs]
 * - teks lain                          -> narator
 */
object PemecahNaskah {
    const val NARATOR = "Narator"
    const val TAK_DIKENAL = "Tokoh?"
    /** Pencerita orang pertama ("teriakku", "Aku berkata"). Bawaannya memakai suara narator. */
    const val AKU = "Aku"

    private val KELUARGA = setOf(
        "Abah", "Ayah", "Bapak", "Papa", "Bunda", "Ibu", "Mama", "Mamah", "Umi", "Abi", "Nenek", "Kakek", "Mbah",
        "Om", "Tante", "Paman", "Bibi",
    )

    private val KUTIP = setOf('"', '“', '”', '„', '«', '»')

    private val VERBA = setOf(
        "kata", "ujar", "ucap", "tanya", "jawab", "seru", "sahut", "bisik", "teriak", "balas", "sambung", "lanjut",
        "keluh", "gumam", "bentak", "panggil", "pekik", "berkata", "bertanya", "menjawab", "berseru", "menyahut",
        "berbisik", "berteriak", "tertawa", "terkekeh", "terbahak", "tergelak", "mendesah", "bergumam", "menghela",
        "membentak", "memanggil", "menangis", "terisak", "mengeluh", "membalas", "memekik", "tersenyum", "terkejut",
        "kaget", "menyela", "mengomel", "merengek", "menggerutu", "bilang", "berucap", "mengulang", "menambahkan",
    )

    /** Kata di keterangan dialog -> tag ekspresi Eleven v3. */
    private val EKSPRESI = linkedMapOf(
        "berbisik" to "[whispers]", "bisik" to "[whispers]",
        "tertawa" to "[laughs]", "terkekeh" to "[laughs]", "terbahak" to "[laughs]", "tergelak" to "[laughs]",
        "berteriak" to "[shouts]", "teriak" to "[shouts]", "membentak" to "[shouts]", "bentak" to "[shouts]",
        "memekik" to "[shouts]", "pekik" to "[shouts]",
        "mendesah" to "[sighs]", "menghela" to "[sighs]", "desah" to "[sighs]",
        "menangis" to "[crying]", "terisak" to "[crying]", "merengek" to "[crying]",
        "terkejut" to "[surprised]", "kaget" to "[surprised]",
        "berseru" to "[excited]", "seru" to "[excited]",
        "menggerutu" to "[annoyed]", "mengomel" to "[annoyed]", "mengeluh" to "[sighs]",
        "bergumam" to "[mumbles]", "gumam" to "[mumbles]",
    )

    private val SAPAAN = setOf(
        "Kak", "Pak", "Bu", "Mbak", "Mas", "Om", "Tante", "Bang", "Dik", "Adik", "Mbah", "Nenek", "Kakek", "Paman",
        "Bibi", "Bapak", "Ibu", "Uncle", "Aunty", "Nek", "Kek", "Teh", "Aa", "Uni", "Uda", "Cik", "Koh", "Ci",
    )

    private val BUKAN_NAMA = setOf(
        "Aku", "Saya", "Kamu", "Dia", "Ia", "Mereka", "Kami", "Kita", "Lalu", "Tapi", "Tetapi", "Dan", "Itu", "Ini",
        "Pagi", "Malam", "Siang", "Sore", "Saat", "Ketika", "Setelah", "Sebelum", "Kemudian", "Akhirnya", "Ya", "Tidak",
        "Oh", "Hah", "Eh", "Wah", "Kenapa", "Mengapa", "Apa", "Siapa", "Di", "Ke", "Dari", "Sambil", "Sementara",
        "Namun", "Sejak", "Hari", "Besok", "Kemarin", "Tiba", "Semua", "Suara", "Lho", "Loh", "Nah", "Hmm", "Sudah",
        "Belum", "Jangan", "Ayo", "Mungkin", "Pokoknya", "Padahal", "Karena", "Jadi", "Kalau", "Jika", "Bagaimana",
    )

    data class Hasil(val kalimat: List<Kalimat>, val tokoh: List<String>)

    fun pecah(naskah: String, tokohDikenal: Collection<String> = emptyList(), lewatiKeterangan: Boolean = true): Hasil {
        val dikenal = LinkedHashSet<String>(tokohDikenal.filter { it != NARATOR })
        val keluar = ArrayList<Kalimat>()
        var terakhir: String? = null
        var sebelumTerakhir: String? = null
        var disebutTerakhir: String? = null

        fun catatPembicara(t: String) {
            if (t != terakhir) { sebelumTerakhir = terakhir; terakhir = t }
        }

        // nama dari baris "Nama:" didaftarkan dulu supaya bisa dikenali di baris lain
        for (baris in naskah.lines()) barisNama(baris)?.let { dikenal += it.first }

        for (barisMentah in naskah.lines()) {
            val baris = barisMentah.trim()
            if (baris.isEmpty()) continue

            val bernama = barisNama(baris)
            if (bernama != null) {
                val (nama, isi) = bernama
                var teks = buangKutip(isi)
                // (berbisik) di awal -> tag
                val kurung = Regex("^\\(([^)]{1,30})\\)\\s*").find(teks)
                var tag: String? = null
                if (kurung != null) {
                    tag = cariEkspresi(kurung.groupValues[1])
                    teks = teks.substring(kurung.range.last + 1)
                }
                pecahKalimat(teks).forEachIndexed { i, k ->
                    keluar += Kalimat(nama, if (i == 0 && tag != null) "$tag $k" else k)
                }
                catatPembicara(nama)
                continue
            }

            val bagian = bagiKutip(baris)
            for ((i, b) in bagian.withIndex()) {
                if (b.dialog) {
                    val sebelum = bagian.getOrNull(i - 1)?.takeIf { !it.dialog }?.teks ?: ""
                    val sesudah = bagian.getOrNull(i + 1)?.takeIf { !it.dialog }?.teks ?: ""
                    val disebut = namaDisebut(sebelum, dikenal) ?: disebutTerakhir
                    var pembicara = namaDiKeterangan(sesudah, dikenal, awal = true, disebut = disebut)
                        ?: namaDiKeterangan(sebelum, dikenal, awal = false, disebut = disebut)
                    if (pembicara == null) {
                        val luarKutip = bagian.filter { !it.dialog }.joinToString(" ") { it.teks }
                    val diBaris = dikenal.filter { Regex("\\b${Regex.escape(it)}\\b").containsMatchIn(luarKutip) }
                        pembicara = when {
                            diBaris.size == 1 -> diBaris[0]
                            sebelumTerakhir != null && terakhir != null -> sebelumTerakhir
                            terakhir != null -> terakhir
                            else -> TAK_DIKENAL
                        }
                    }
                    val nama = pembicara!!
                    if (nama != TAK_DIKENAL) dikenal += nama
                    val tag = cariEkspresi(awalKata(sesudah, 5)) ?: cariEkspresi(akhirKata(sebelum, 6))
                    pecahKalimat(b.teks).forEachIndexed { j, k ->
                        keluar += Kalimat(nama, if (j == 0 && tag != null && !k.startsWith("[")) "$tag $k" else k)
                    }
                    catatPembicara(nama)
                } else {
                    val teks = b.teks.trim().trim(',', ';', '-', '—').trim()
                    if (teks.isEmpty()) continue
                    namaDisebut(teks, dikenal)?.let { disebutTerakhir = it }
                    if (lewatiKeterangan && apakahKeterangan(b.teks.trim(), i, bagian)) continue
                    pecahKalimat(teks).forEach { keluar += Kalimat(NARATOR, it) }
                }
            }
        }
        val tokoh = listOf(NARATOR) + keluar.map { it.tokoh }.filter { it != NARATOR }.distinct()
        return Hasil(keluar, tokoh)
    }

    private data class Bagian(val teks: String, val dialog: Boolean)

    private fun bagiKutip(baris: String): List<Bagian> {
        val hasil = ArrayList<Bagian>()
        val sb = StringBuilder()
        var dalam = false
        for (c in baris) {
            if (c in KUTIP) {
                if (sb.isNotBlank()) hasil += Bagian(sb.toString(), dalam)
                sb.clear()
                dalam = !dalam
            } else sb.append(c)
        }
        if (sb.isNotBlank()) hasil += Bagian(sb.toString(), dalam)
        return hasil
    }

    private fun barisNama(baris: String): Pair<String, String>? {
        val m = Regex("^\\s*\\[?([A-Z][\\p{L}'.]*(?: [A-Z][\\p{L}'.]*)?)\\]?\\s*:\\s*(.+)$").find(baris) ?: return null
        val nama = m.groupValues[1].trimEnd('.')
        if (nama.length > 24 || nama in BUKAN_NAMA) return null
        return nama to m.groupValues[2].trim()
    }

    private fun buangKutip(s: String): String = s.filter { it !in KUTIP }.trim()

    private fun kataKata(s: String): List<String> = s.split(Regex("\\s+")).map { it.trim(',', '.', '!', '?', ';', ':', '—', '-') }.filter { it.isNotEmpty() }

    private fun awalKata(s: String, n: Int) = kataKata(s).take(n).joinToString(" ")
    private fun akhirKata(s: String, n: Int) = kataKata(s).takeLast(n).joinToString(" ")

    fun cariEkspresi(s: String): String? {
        val kata = kataKata(s.lowercase())
        for ((k, tag) in EKSPRESI) if (kata.any { it == k || (it.startsWith(k) && it.length <= k.length + 3) }) return tag
        return null
    }

    /** Kata seperti "tanyanya" atau "teriakku" dikembalikan ke kata dasarnya. */
    private fun dasar(w: String): Pair<String, String> {
        val l = w.lowercase()
        for (akhiran in listOf("nya", "ku", "mu")) {
            if (l.endsWith(akhiran) && l.removeSuffix(akhiran) in VERBA) return l.removeSuffix(akhiran) to akhiran
        }
        return l to ""
    }

    private fun adaVerba(kata: List<String>) = kata.any { dasar(it).first in VERBA }

    /** Nama yang disebut dalam teks narasi (yang terakhir). */
    private fun namaDisebut(teks: String, dikenal: Set<String>): String? {
        val kata = kataKata(teks)
        var hasil: String? = null
        var i = 0
        while (i < kata.size) {
            val w = kata[i]
            if (w in SAPAAN && i + 1 < kata.size && kata[i + 1].first().isUpperCase()) { hasil = "$w ${kata[i + 1]}"; i += 2; continue }
            if (w in dikenal || w in KELUARGA) hasil = w
            i++
        }
        return hasil
    }

    /**
     * Nama pembicara dalam keterangan seperti "kata Bunda", "Abah berbisik", "teriakku" (= Aku)
     * atau "tanyanya" (= orang yang terakhir disebut).
     */
    private fun namaDiKeterangan(teks: String, dikenal: Set<String>, awal: Boolean, disebut: String?): String? {
        if (teks.isBlank()) return null
        // keterangan sesudah dialog: kalimat pertamanya saja; sebelum dialog: kalimat terakhirnya saja
        val kalimatnya = teks.trim().split(Regex("(?<=[.!?])\\s+")).filter { it.isNotBlank() }
        if (kalimatnya.isEmpty()) return null
        val potong = if (awal) kalimatnya.first() else kalimatnya.last()
        val kata = kataKata(potong)
        if (kata.isEmpty()) return null
        for (w in kata) {
            val (d, akhiran) = dasar(w)
            if (d in VERBA && akhiran == "ku") return AKU
            if (d in VERBA && akhiran == "nya") return disebut
        }
        if (kata[0].equals("Aku", ignoreCase = true) || kata[0].equals("Saya", ignoreCase = true)) return AKU
        val calon = ArrayList<Pair<Int, String>>()
        var i = 0
        while (i < kata.size) {
            val w = kata[i]
            if (w.first().isUpperCase() && w !in BUKAN_NAMA) {
                val nama = if (w in SAPAAN && i + 1 < kata.size && kata[i + 1].first().isUpperCase()) {
                    i++; "$w ${kata[i]}"
                } else w
                calon += i to nama
            }
            i++
        }
        if (calon.isEmpty()) return null
        // nama yang sudah dikenal diutamakan
        calon.firstOrNull { it.second in dikenal || it.second in KELUARGA }?.let { return it.second }
        if (!adaVerba(kata)) return null
        // nama baru harus dekat kata bicara
        val idxVerba = kata.indexOfFirst { dasar(it).first in VERBA }
        return calon.minByOrNull { kotlin.math.abs(it.first - idxVerba) }?.takeIf { kotlin.math.abs(it.first - idxVerba) <= 3 }?.second
    }

    /** Potongan narasi pendek di sekitar dialog yang hanya menyebut siapa yang bicara. */
    private fun apakahKeterangan(teks: String, i: Int, bagian: List<Bagian>): Boolean {
        val kata = kataKata(teks)
        if (kata.isEmpty() || kata.size > 6) return false
        if (!adaVerba(kata)) return false
        val sesudahDialog = bagian.getOrNull(i - 1)?.dialog == true
        val sebelumDialog = bagian.getOrNull(i + 1)?.dialog == true
        val t = teks.trim()
        // ", kata Bunda." sesudah dialog (huruf kecil di depan)
        if (sesudahDialog && t.first().isLowerCase()) return true
        // "Abah berbisik," atau "Kata Bunda:" sebelum dialog
        if (sebelumDialog && (t.endsWith(",") || t.endsWith(":"))) return true
        // di antara dua dialog: "kata Arga."
        if (sesudahDialog && sebelumDialog && kata.size <= 3) return true
        return false
    }

    /** Memecah teks jadi kalimat di . ! ? (titik-titik di tengah kalimat tidak memecah). */
    fun pecahKalimat(teks: String): List<String> {
        val t = teks.trim().replace(Regex("\\s+"), " ")
        if (t.isEmpty()) return emptyList()
        val hasil = ArrayList<String>()
        val sb = StringBuilder()
        var i = 0
        while (i < t.length) {
            val c = t[i]
            sb.append(c)
            if (c == '.' || c == '!' || c == '?' || c == '…') {
                // ambil tanda baca beruntun
                while (i + 1 < t.length && t[i + 1] in ".!?…") { i++; sb.append(t[i]) }
                val sisa = t.substring(i + 1)
                val berikut = sisa.trimStart()
                if (sisa.startsWith(" ") && berikut.isNotEmpty() && (berikut[0].isUpperCase() || berikut[0] == '[' || berikut[0].isDigit())) {
                    hasil += sb.toString().trim(); sb.clear()
                }
            }
            i++
        }
        if (sb.isNotBlank()) hasil += sb.toString().trim()
        // kalimat terlalu panjang dipecah di koma supaya tidak lebih dari ~300 huruf
        return hasil.flatMap { k -> if (k.length <= 300) listOf(k) else pecahPanjang(k) }
    }

    private fun pecahPanjang(k: String): List<String> {
        val out = ArrayList<String>()
        var sisa = k
        while (sisa.length > 300) {
            val potong = sisa.lastIndexOf(", ", 280).takeIf { it > 80 } ?: sisa.lastIndexOf(' ', 280).takeIf { it > 0 } ?: 280
            out += sisa.substring(0, potong + 1).trim()
            sisa = sisa.substring(potong + 1).trim()
        }
        if (sisa.isNotBlank()) out += sisa
        return out
    }

    /** Buang tag [..] untuk model yang tidak mengenal tag ekspresi. */
    fun buangTag(teks: String) = teks.replace(Regex("\\[[^\\]]{1,30}\\]\\s*"), "").trim()

    private val PEREMPUAN = setOf(
        "Bunda", "Ibu", "Mama", "Mamah", "Umi", "Nenek", "Bu", "Mbak", "Tante", "Bibi", "Nek", "Teh", "Uni", "Ci",
        "Nayla", "Rina", "Ratih", "Sari", "Putri", "Ayu", "Dewi", "Siti", "Rindi", "Indah", "Rani", "Lala", "Nisa", "Dina",
    )
    private val LAKI = setOf(
        "Abah", "Ayah", "Papa", "Bapak", "Pak", "Kakek", "Om", "Mas", "Bang", "Abi", "Paman", "Kek", "Koh", "Aa", "Uda",
        "Arga", "Darto", "Budi", "Joko", "Agus", "Jaka", "Bayu", "Dimas", "Rudi", "Andi",
    )

    /** "female", "male" atau null. */
    fun tebakJenis(nama: String): String? {
        val kata = nama.split(" ")
        if (kata.any { it in PEREMPUAN }) return "female"
        if (kata.any { it in LAKI }) return "male"
        return null
    }
}
