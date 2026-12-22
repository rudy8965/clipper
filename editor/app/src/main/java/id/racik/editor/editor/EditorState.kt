package id.racik.editor.editor

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import id.racik.editor.model.BarisSub
import id.racik.editor.model.GayaSub
import id.racik.editor.model.Klip
import id.racik.editor.model.LapisTeks
import id.racik.editor.model.MusikProyek
import id.racik.editor.model.Proyek
import id.racik.editor.model.TemplateTeks

enum class Panel { KECEPATAN, VOLUME, RASIO, URUTAN, TEKS, SUBTITLE, MUSIK }

/** Keadaan editor: proyek, pilihan klip, posisi putar dan riwayat urung/ulang. */
class EditorState(awal: Proyek, private val simpan: (Proyek) -> Unit) {
    var proyek by mutableStateOf(awal)
        private set
    var dipilih by mutableStateOf<String?>(null)
    var waktuMs by mutableLongStateOf(0L)

    /** Lebar timeline per detik (dp). */
    var dpPerDetik by mutableFloatStateOf(56f)
    var panel by mutableStateOf<Panel?>(null)
    var bisaUndo by mutableStateOf(false)
        private set
    var bisaRedo by mutableStateOf(false)
        private set

    private val riwayat = ArrayDeque<Proyek>()
    private val maju = ArrayDeque<Proyek>()
    private var sesi: Proyek? = null

    private fun perbaruiTanda() {
        bisaUndo = riwayat.isNotEmpty()
        bisaRedo = maju.isNotEmpty()
    }

    private fun pasang(baru: Proyek) {
        proyek = baru.copy(diubah = System.currentTimeMillis())
        waktuMs = waktuMs.coerceIn(0, proyek.durasiMs)
        if (dipilih != null && proyek.klip.none { it.id == dipilih }) dipilih = null
        simpan(proyek)
    }

    fun ubah(baru: Proyek) {
        if (baru == proyek) return
        val sebelum = sesi ?: proyek
        if (sesi == null) {
            riwayat.addLast(sebelum)
            if (riwayat.size > 80) riwayat.removeFirst()
            maju.clear()
        }
        pasang(baru)
        perbaruiTanda()
    }

    /** Mulai perubahan beruntun (geser tepi, penggeser) yang dihitung satu langkah urung. */
    fun mulaiSesi() {
        if (sesi == null) sesi = proyek
    }

    fun akhiriSesi() {
        val s = sesi ?: return
        sesi = null
        if (s != proyek) {
            riwayat.addLast(s)
            if (riwayat.size > 80) riwayat.removeFirst()
            maju.clear()
            perbaruiTanda()
        }
    }

    fun undo() {
        akhiriSesi()
        val p = riwayat.removeLastOrNull() ?: return
        maju.addLast(proyek)
        pasang(p)
        perbaruiTanda()
    }

    fun redo() {
        val p = maju.removeLastOrNull() ?: return
        riwayat.addLast(proyek)
        pasang(p)
        perbaruiTanda()
    }

    fun ubahKlip(id: String, f: (Klip) -> Klip) {
        ubah(proyek.copy(klip = proyek.klip.map { if (it.id == id) f(it) else it }))
    }

    val klipDipilih: Klip? get() = proyek.klip.firstOrNull { it.id == dipilih }

    fun awalKlip(index: Int): Long = proyek.klip.take(index).sumOf { it.tampilMs }

    /** Klip yang ada di posisi waktu t, beserta jarak dari awal klip (ms tampil). */
    fun klipDi(t: Long): Pair<Int, Long>? {
        var mulai = 0L
        proyek.klip.forEachIndexed { i, k ->
            val akhir = mulai + k.tampilMs
            if (t < akhir || i == proyek.klip.lastIndex) return i to (t - mulai).coerceIn(0, k.tampilMs)
            mulai = akhir
        }
        return null
    }

    /** Pilih klip di bawah garis putar kalau belum ada yang dipilih. */
    fun pastikanPilihan(): Klip? {
        if (klipDipilih == null) {
            val (i, _) = klipDi(waktuMs) ?: return null
            dipilih = proyek.klip[i].id
        }
        return klipDipilih
    }

    fun tambahKlip(baru: List<Klip>) {
        if (baru.isEmpty()) return
        val kosong = proyek.klip.isEmpty()
        val idx = proyek.klip.indexOfFirst { it.id == dipilih }
        val daftar = proyek.klip.toMutableList()
        if (idx >= 0) daftar.addAll(idx + 1, baru) else daftar.addAll(baru)
        ubah(proyek.copy(klip = daftar))
        if (kosong) waktuMs = 0
        dipilih = baru.first().id
    }

    fun pisah(): Boolean {
        val (i, lokal) = klipDi(waktuMs) ?: return false
        val k = proyek.klip[i]
        val potongMedia = if (k.foto) lokal else (lokal * k.kecepatan).toLong()
        val titik = k.mulaiMs + potongMedia
        if (titik - k.mulaiMs < Klip.MIN_MS || k.akhirMs - titik < Klip.MIN_MS) return false
        val a = k.copy(akhirMs = titik)
        val b = if (k.foto) k.copy(id = java.util.UUID.randomUUID().toString(), mulaiMs = 0, akhirMs = k.akhirMs - titik)
        else k.copy(id = java.util.UUID.randomUUID().toString(), mulaiMs = titik)
        val daftar = proyek.klip.toMutableList()
        daftar[i] = a
        daftar.add(i + 1, b)
        ubah(proyek.copy(klip = daftar))
        dipilih = b.id
        return true
    }

    fun hapus() {
        val k = pastikanPilihan() ?: return
        ubah(proyek.copy(klip = proyek.klip.filterNot { it.id == k.id }))
        dipilih = null
    }

    fun duplikat() {
        val k = pastikanPilihan() ?: return
        val i = proyek.klip.indexOfFirst { it.id == k.id }
        val salin = k.copy(id = java.util.UUID.randomUUID().toString())
        val daftar = proyek.klip.toMutableList().apply { add(i + 1, salin) }
        ubah(proyek.copy(klip = daftar))
        dipilih = salin.id
    }

    fun putar() {
        val k = pastikanPilihan() ?: return
        ubahKlip(k.id) { it.copy(rotasi = (it.rotasi + 90) % 360) }
    }

    fun geser(arah: Int) {
        val k = pastikanPilihan() ?: return
        val i = proyek.klip.indexOfFirst { it.id == k.id }
        val j = i + arah
        if (j !in proyek.klip.indices) return
        val daftar = proyek.klip.toMutableList()
        daftar[i] = daftar[j].also { daftar[j] = daftar[i] }
        ubah(proyek.copy(klip = daftar))
        waktuMs = awalKlip(j)
    }

    /** Geser tepi kiri/kanan klip. dMs = perubahan dalam ms tampil (positif ke kanan). */
    fun pangkas(id: String, kiri: Boolean, dMs: Float) {
        ubahKlip(id) { k ->
            if (k.foto) {
                val baru = (k.panjangMs + if (kiri) -dMs else dMs).toLong().coerceIn(500, 120_000)
                k.copy(mulaiMs = 0, akhirMs = baru)
            } else {
                val dMedia = (dMs * k.kecepatan).toLong()
                if (kiri) k.copy(mulaiMs = (k.mulaiMs + dMedia).coerceIn(0, k.akhirMs - Klip.MIN_MS))
                else k.copy(akhirMs = (k.akhirMs + dMedia).coerceIn(k.mulaiMs + Klip.MIN_MS, k.durasiAsliMs))
            }
        }
    }

    /** Atur resolusi/fps ekspor (tanpa riwayat urung). */
    fun aturEkspor(resolusi: Int, fps: Int) {
        pasang(proyek.copy(resolusi = resolusi, fps = fps))
    }

    fun semuaBisu(): Boolean = proyek.klip.isNotEmpty() && proyek.klip.all { it.volume <= 0.001f || it.foto }

    fun aturBisuSemua() {
        val bisu = !semuaBisu()
        ubah(proyek.copy(klip = proyek.klip.map { it.copy(volume = if (bisu) 0f else 1f) }))
    }

    // ---------- tahap 2: teks, subtitle, musik ----------

    var teksDipilih by mutableStateOf<String?>(null)

    val lapisDipilih: LapisTeks? get() = proyek.teks.firstOrNull { it.id == teksDipilih }

    fun tambahTeks(tpl: TemplateTeks? = null): LapisTeks {
        val dur = proyek.durasiMs.coerceAtLeast(1000)
        val mulai = waktuMs.coerceIn(0, (dur - 500).coerceAtLeast(0))
        var lt = LapisTeks(teks = "Ketik teks di sini", mulaiMs = mulai, akhirMs = (mulai + 3000).coerceAtMost(dur))
        if (tpl != null) lt = pakaiTemplate(lt, tpl)
        ubah(proyek.copy(teks = proyek.teks + lt))
        teksDipilih = lt.id
        dipilih = null
        return lt
    }

    fun pakaiTemplate(lt: LapisTeks, tpl: TemplateTeks) =
        lt.copy(gaya = tpl.gaya, font = tpl.font, warna = tpl.warna, animasi = tpl.animasi, ukuran = tpl.ukuran)

    fun ubahTeks(id: String, f: (LapisTeks) -> LapisTeks) {
        ubah(proyek.copy(teks = proyek.teks.map { if (it.id == id) f(it) else it }))
    }

    fun hapusTeks(id: String) {
        ubah(proyek.copy(teks = proyek.teks.filterNot { it.id == id }))
        if (teksDipilih == id) teksDipilih = null
    }

    fun aturSubtitle(daftar: List<BarisSub>) = ubah(proyek.copy(subtitle = daftar.sortedBy { it.mulaiMs }))

    fun ubahBaris(id: String, teks: String) {
        ubah(proyek.copy(subtitle = proyek.subtitle.map { if (it.id == id) it.copy(teks = teks) else it }))
    }

    fun hapusBaris(id: String) = ubah(proyek.copy(subtitle = proyek.subtitle.filterNot { it.id == id }))

    fun aturGayaSub(g: GayaSub) = ubah(proyek.copy(gayaSub = g))

    fun aturPosisiSub(y: Float) = ubah(proyek.copy(subY = y.coerceIn(0.1f, 0.92f)))

    fun aturMusik(m: MusikProyek?) = ubah(proyek.copy(musik = m))
}
