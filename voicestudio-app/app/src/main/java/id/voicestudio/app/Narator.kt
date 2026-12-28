package id.voicestudio.app

/** Keterangan 10 narator bawaan VoiceStudio (dari dokumen resmi Supertonic, diterjemahkan). */
object Narator {
    val KETERANGAN = linkedMapOf(
        "M1" to "Laki-laki, ceria dan percaya diri",
        "M2" to "Laki-laki, berat, tenang, serius",
        "M3" to "Laki-laki, tegas, berwibawa",
        "M4" to "Laki-laki, lembut, muda, ramah",
        "M5" to "Laki-laki, hangat, pendongeng",
        "F1" to "Perempuan, tenang, agak rendah",
        "F2" to "Perempuan, ceria, muda",
        "F3" to "Perempuan, gaya penyiar",
        "F4" to "Perempuan, tegas, ekspresif",
        "F5" to "Perempuan, lembut, menenangkan",
    )

    fun keterangan(kode: String) = KETERANGAN[kode] ?: (if (kode.startsWith("F")) "Perempuan" else if (kode.startsWith("M")) "Laki-laki" else "Suara")

    fun pendek(kode: String) = "$kode · " + keterangan(kode).substringAfter(", ").substringBefore(",")

    /** Pilihan awal per tokoh: narator berat, tokoh laki-laki/perempuan bergiliran. */
    fun bawaan(tokoh: List<String>, tersedia: List<String>): Map<String, String> {
        val laki = listOf("M1", "M4", "M5", "M3").filter { it in tersedia }.ifEmpty { tersedia }
        val perempuan = listOf("F2", "F5", "F1", "F3", "F4").filter { it in tersedia }.ifEmpty { tersedia }
        var l = 0; var p = 0
        val hasil = LinkedHashMap<String, String>()
        for (t in tokoh) {
            hasil[t] = when {
                t == PemecahNaskah.NARATOR -> if ("M2" in tersedia) "M2" else tersedia.firstOrNull() ?: "M2"
                PemecahNaskah.tebakJenis(t) == "female" -> perempuan[p++ % perempuan.size]
                else -> laki[l++ % laki.size]
            }
        }
        return hasil
    }
}
