package id.voicestudio.app

import java.text.Normalizer

/**
 * Menyiapkan teks bahasa Indonesia sebelum dibaca mesin VoiceStudio (Supertonic 3).
 * Angka diubah jadi kata supaya terbaca benar ("3.000" -> "tiga ribu").
 */
object Teks {
    private val SATUAN = arrayOf("", "satu", "dua", "tiga", "empat", "lima", "enam", "tujuh", "delapan", "sembilan", "sepuluh", "sebelas")

    fun terbilang(n: Long): String {
        if (n < 0) return "minus " + terbilang(-n)
        return when {
            n == 0L -> "nol"
            n < 12 -> SATUAN[n.toInt()]
            n < 20 -> terbilang(n - 10) + " belas"
            n < 100 -> terbilang(n / 10) + " puluh" + sisa(n % 10)
            n < 200 -> "seratus" + sisa(n - 100)
            n < 1000 -> terbilang(n / 100) + " ratus" + sisa(n % 100)
            n < 2000 -> "seribu" + sisa(n - 1000)
            n < 1_000_000 -> terbilang(n / 1000) + " ribu" + sisa(n % 1000)
            n < 1_000_000_000 -> terbilang(n / 1_000_000) + " juta" + sisa(n % 1_000_000)
            n < 1_000_000_000_000 -> terbilang(n / 1_000_000_000) + " miliar" + sisa(n % 1_000_000_000)
            else -> terbilang(n / 1_000_000_000_000) + " triliun" + sisa(n % 1_000_000_000_000)
        }
    }

    private fun sisa(n: Long) = if (n == 0L) "" else " " + terbilang(n)

    /** Angka satu per satu, untuk nomor telepon atau angka yang terlalu panjang. */
    private fun ejaDigit(s: String) = s.map { if (it == '0') "nol" else SATUAN[it - '0'] }.joinToString(" ")

    private val SINGKATAN = linkedMapOf(
        "yg" to "yang", "dgn" to "dengan", "tdk" to "tidak", "sdh" to "sudah", "blm" to "belum",
        "krn" to "karena", "utk" to "untuk", "jg" to "juga", "dll" to "dan lain-lain", "dsb" to "dan sebagainya",
        "tsb" to "tersebut", "kpd" to "kepada", "spt" to "seperti", "bgt" to "banget",
    )

    private val GELAR = linkedMapOf(
        "RT" to "erte", "RW" to "erwe", "TV" to "tivi", "HP" to "hape",
        "WA" to "we a", "ML" to "em el", "SMA" to "es em a", "SMP" to "es em pe", "SD" to "es de", "OK" to "oke",
    )

    /** Ubah angka, persen, jam dan singkatan jadi kata yang bisa dibaca. */
    fun normalkan(masuk: String): String {
        var t = masuk
        // jam 07.30 / 7:30
        t = Regex("\\b(\\d{1,2})[.:](\\d{2})\\b").replace(t) { m ->
            val jam = m.groupValues[1].toLong(); val menit = m.groupValues[2].toLong()
            if (jam <= 24 && menit < 60) terbilang(jam) + (if (menit == 0L) "" else " lewat " + terbilang(menit)) else m.value
        }
        t = Regex("\\bRp\\.?\\s?(\\d{1,3}(?:\\.\\d{3})+|\\d+)").replace(t) { terbilang(it.groupValues[1].replace(".", "").toLong()) + " rupiah" }
        // ribuan bertitik: 3.000 / 1.250.000
        t = Regex("\\b\\d{1,3}(?:\\.\\d{3})+\\b").replace(t) { terbilang(it.value.replace(".", "").toLong()) }
        // desimal berkoma: 2,5
        t = Regex("\\b(\\d+),(\\d+)\\b").replace(t) { m ->
            terbilang(m.groupValues[1].toLong()) + " koma " + ejaDigit(m.groupValues[2])
        }
        t = Regex("(\\d+)\\s?%").replace(t) { terbilang(it.groupValues[1].toLong()) + " persen" }
        // ke-3
        t = Regex("\\bke-(\\d+)").replace(t) { "ke" + terbilang(it.groupValues[1].toLong()) }
        // angka biasa
        t = Regex("\\d+").replace(t) { m -> if (m.value.length > 12) ejaDigit(m.value) else terbilang(m.value.toLong()) }
        for ((k, v) in GELAR) t = Regex("\\b${Regex.escape(k)}\\b").replace(t, v)
        for ((k, v) in SINGKATAN) t = Regex("\\b${Regex.escape(k)}\\b", RegexOption.IGNORE_CASE).replace(t, v)
        // "ke satu" jadi "kesatu"
        t = t.replace(Regex("\\bkesatu\\b"), "pertama")
        return t
    }

    private fun bukanEmoji(cp: Int) = !((cp in 0x1F600..0x1F64F) || (cp in 0x1F300..0x1F5FF) || (cp in 0x1F680..0x1F6FF) ||
        (cp in 0x1F700..0x1F77F) || (cp in 0x1F780..0x1F7FF) || (cp in 0x1F800..0x1F8FF) || (cp in 0x1F900..0x1F9FF) ||
        (cp in 0x1FA00..0x1FA6F) || (cp in 0x1FA70..0x1FAFF) || (cp in 0x2600..0x26FF) || (cp in 0x2700..0x27BF) ||
        (cp in 0x1F1E6..0x1F1FF))

    private val GANTI = linkedMapOf(
        "–" to "-", "‑" to "-", "—" to "-", "_" to " ", "\u201C" to "\"", "\u201D" to "\"", "\u2018" to "'", "\u2019" to "'",
        "´" to "'", "`" to "'", "[" to " ", "]" to " ", "|" to " ", "/" to " ", "#" to " ", "→" to " ", "←" to " ",
    )

    /** Sama dengan preprocessText contoh resmi Supertonic (Helper.java), untuk satu bahasa. */
    fun siapkanUntukMesin(masuk: String, bahasa: String = "id"): String {
        var t = Normalizer.normalize(masuk, Normalizer.Form.NFKD)
        val sb = StringBuilder()
        t.codePoints().forEach { cp -> if (bukanEmoji(cp)) sb.appendCodePoint(cp) }
        t = sb.toString()
        for ((k, v) in GANTI) t = t.replace(k, v)
        t = t.replace(Regex("[♥☆♡©\\\\]"), "")
        t = t.replace("@", " at ")
        t = t.replace(" ,", ",").replace(" .", ".").replace(" !", "!").replace(" ?", "?").replace(" ;", ";").replace(" :", ":").replace(" '", "'")
        while (t.contains("\"\"")) t = t.replace("\"\"", "\"")
        while (t.contains("''")) t = t.replace("''", "'")
        t = t.replace(Regex("\\s+"), " ").trim()
        if (!Regex(".*[.!?;:,'\"\\u201C\\u201D\\u2018\\u2019)\\]}…。」』】〉》›»]$").matches(t)) t += "."
        return "<$bahasa>$t</$bahasa>"
    }

    /** Teks siap baca: buang tag ekspresi ElevenLabs, ubah angka, lalu format mesin. */
    fun untukMesin(kalimat: String): String = siapkanUntukMesin(normalkan(PemecahNaskah.buangTag(kalimat)))
}
