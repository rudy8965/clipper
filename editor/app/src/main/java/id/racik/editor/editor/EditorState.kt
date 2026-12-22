package id.racik.editor.editor

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import id.racik.editor.model.BarisSub
import id.racik.editor.model.Klip
import id.racik.editor.model.LapisTeks
import id.racik.editor.model.MusikProyek
import id.racik.editor.model.Proyek
import id.racik.editor.model.TemplateTeks
import id.racik.editor.model.JenisStiker
import id.racik.editor.model.LapisOverlay
import id.racik.editor.model.LapisStiker
import id.racik.editor.model.LapisSuara
import id.racik.editor.model.Sampul
import id.racik.editor.model.Transisi
import id.racik.editor.model.kecepatanKurva
import id.racik.editor.model.nilaiKurva

enum class Panel { KECEPATAN, VOLUME, RASIO, URUTAN, TEKS, SUBTITLE, MUSIK, FILTER, TRANSISI, STIKER, OVERLAY, ALAT, KURVA, POTONG, REKAM, EFEK_SUARA, SAMPUL, AI, TEMPLATE }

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

    fun aturTemplateSub(i: Int) = ubah(proyek.copy(templateSub = i))

    fun aturPosisiSub(y: Float) = ubah(proyek.copy(subY = y.coerceIn(0.1f, 0.92f)))

    fun aturMusik(m: MusikProyek?) = ubah(proyek.copy(musik = m))

    // ---------- tahap 3 ----------

    var stikerDipilih by mutableStateOf<String?>(null)
    var overlayDipilih by mutableStateOf<String?>(null)
    var suaraDipilih by mutableStateOf<String?>(null)

    /** Hapus semua pilihan lapisan (teks, stiker, overlay, suara). */
    fun lepasPilihanLapis() {
        teksDipilih = null; stikerDipilih = null; overlayDipilih = null; suaraDipilih = null
    }

    /** Klip dalam satu grup kurva kecepatan (atau klip itu sendiri). */
    fun grupDari(id: String): Set<String> {
        val k = proyek.klip.firstOrNull { it.id == id } ?: return emptySet()
        val g = k.grupKurva ?: return setOf(id)
        return proyek.klip.filter { it.grupKurva == g }.map { it.id }.toSet()
    }

    /** Ubah tampilan klip; potongan kurva kecepatan ikut berubah semua. */
    fun ubahTampilan(id: String, f: (Klip) -> Klip) {
        val ids = grupDari(id)
        ubah(proyek.copy(klip = proyek.klip.map { if (it.id in ids) f(it) else it }))
    }

    fun tampilanKeSemua(dari: Klip) {
        ubah(proyek.copy(klip = proyek.klip.map {
            it.copy(filter = dari.filter, kuatFilter = dari.kuatFilter, atur = dari.atur)
        }))
    }

    /** Transisi di sambungan sebelum klip ini (potongan kurva selain yang pertama tidak punya transisi). */
    fun aturTransisi(id: String, t: Transisi, ms: Long) {
        ubahKlip(id) { it.copy(transisi = t, transisiMs = ms) }
    }

    fun transisiKeSemua(t: Transisi, ms: Long) {
        var grupSebelum: String? = null
        ubah(proyek.copy(klip = proyek.klip.mapIndexed { i, k ->
            val lanjutanGrup = k.grupKurva != null && k.grupKurva == grupSebelum
            grupSebelum = k.grupKurva
            if (i == 0 || lanjutanGrup) k.copy(transisi = Transisi.TANPA) else k.copy(transisi = t, transisiMs = ms)
        }))
    }

    /** Pecah klip jadi 8 potongan dengan kecepatan mengikuti kurva. */
    fun pasangKurva(id: String, nama: String, titik: List<Float>) {
        val asli = gabungGrup(proyek.klip, id) ?: return
        val (daftar, k) = asli
        if (k.foto) return
        val i = daftar.indexOfFirst { it.id == k.id }
        val n = 8
        val grup = java.util.UUID.randomUUID().toString()
        val pj = k.panjangMs
        val potongan = (0 until n).map { j ->
            val a = k.mulaiMs + pj * j / n
            val b = if (j == n - 1) k.akhirMs else k.mulaiMs + pj * (j + 1) / n
            k.copy(
                id = if (j == 0) k.id else java.util.UUID.randomUUID().toString(),
                mulaiMs = a, akhirMs = b,
                kecepatan = kecepatanKurva(nilaiKurva(titik, (j + 0.5f) / n)),
                transisi = if (j == 0) k.transisi else Transisi.TANPA,
                grupKurva = grup, kurva = nama, titikKurva = titik,
            )
        }
        val baru = daftar.toMutableList()
        baru.removeAt(i)
        baru.addAll(i, potongan)
        ubah(proyek.copy(klip = baru))
        dipilih = potongan[0].id
    }

    fun hapusKurva(id: String) {
        val (daftar, k) = gabungGrup(proyek.klip, id) ?: return
        ubah(proyek.copy(klip = daftar))
        dipilih = k.id
    }

    /** Gabungkan potongan kurva yang memuat klip id jadi satu klip (kecepatan 1x). */
    private fun gabungGrup(daftar: List<Klip>, id: String): Pair<List<Klip>, Klip>? {
        val k = daftar.firstOrNull { it.id == id } ?: return null
        val g = k.grupKurva ?: return daftar to k
        val anggota = daftar.filter { it.grupKurva == g }
        val satu = anggota.first().copy(
            mulaiMs = anggota.first().mulaiMs, akhirMs = anggota.last().akhirMs,
            kecepatan = 1f, grupKurva = null, kurva = null, titikKurva = emptyList(),
        )
        val i = daftar.indexOfFirst { it.grupKurva == g }
        val hasil = daftar.filterNot { it.grupKurva == g }.toMutableList()
        hasil.add(i, satu)
        return hasil to satu
    }

    /** Ganti satu klip dengan klip lain (misalnya hasil balik video). */
    fun gantiKlip(id: String, baru: Klip) {
        ubah(proyek.copy(klip = proyek.klip.map { if (it.id == id) baru.copy(id = id) else it }))
    }

    /** Sisipkan foto beku (bingkai di garis putar) dan pecah klip di titik itu. */
    fun sisipBeku(foto: Klip) {
        val (i, lokal) = klipDi(waktuMs) ?: return
        val k = proyek.klip[i]
        val daftar = proyek.klip.toMutableList()
        val beku = foto.copy(
            filter = k.filter, kuatFilter = k.kuatFilter, atur = k.atur, cermin = k.cermin, potong = k.potong,
            grupKurva = null, kurva = null, titikKurva = emptyList(), transisi = Transisi.TANPA,
        )
        val titik = if (k.foto) lokal else (lokal * k.kecepatan).toLong()
        val bisaPisah = !k.foto && titik >= Klip.MIN_MS && k.panjangMs - titik >= Klip.MIN_MS
        if (bisaPisah) {
            val a = k.copy(akhirMs = k.mulaiMs + titik)
            val b = k.copy(id = java.util.UUID.randomUUID().toString(), mulaiMs = k.mulaiMs + titik, transisi = Transisi.TANPA)
            daftar[i] = a
            daftar.add(i + 1, beku)
            daftar.add(i + 2, b)
        } else {
            daftar.add(if (lokal < k.tampilMs / 2) i else i + 1, beku)
        }
        ubah(proyek.copy(klip = daftar))
        dipilih = beku.id
    }

    // stiker
    fun tambahStiker(jenis: JenisStiker, uri: String = ""): LapisStiker {
        val dur = proyek.durasiMs.coerceAtLeast(1000)
        val mulai = waktuMs.coerceIn(0, (dur - 500).coerceAtLeast(0))
        val s = LapisStiker(jenis = jenis, uri = uri, mulaiMs = mulai, akhirMs = (mulai + 3000).coerceAtMost(dur))
        ubah(proyek.copy(stiker = proyek.stiker + s))
        lepasPilihanLapis(); stikerDipilih = s.id; dipilih = null
        return s
    }

    fun ubahStiker(id: String, f: (LapisStiker) -> LapisStiker) =
        ubah(proyek.copy(stiker = proyek.stiker.map { if (it.id == id) f(it) else it }))

    fun hapusStiker(id: String) {
        ubah(proyek.copy(stiker = proyek.stiker.filterNot { it.id == id }))
        if (stikerDipilih == id) stikerDipilih = null
    }

    // overlay
    fun tambahOverlay(k: Klip): LapisOverlay {
        val dur = proyek.durasiMs.coerceAtLeast(1000)
        val mulai = waktuMs.coerceIn(0, (dur - 500).coerceAtLeast(0))
        val panjang = if (k.foto) 3000L else k.durasiAsliMs
        val o = LapisOverlay(
            uri = k.uri, foto = k.foto, nama = k.nama, lebarAsli = k.lebar, tinggiAsli = k.tinggi,
            mulaiMs = mulai, akhirMs = (mulai + panjang).coerceAtMost(dur), durasiAsliMs = if (k.foto) 0 else k.durasiAsliMs,
        )
        ubah(proyek.copy(overlay = proyek.overlay + o))
        lepasPilihanLapis(); overlayDipilih = o.id; dipilih = null
        return o
    }

    fun ubahOverlay(id: String, f: (LapisOverlay) -> LapisOverlay) =
        ubah(proyek.copy(overlay = proyek.overlay.map { if (it.id == id) f(it) else it }))

    fun hapusOverlay(id: String) {
        ubah(proyek.copy(overlay = proyek.overlay.filterNot { it.id == id }))
        if (overlayDipilih == id) overlayDipilih = null
    }

    // suara tambahan
    fun tambahSuara(s: LapisSuara) {
        ubah(proyek.copy(suara = proyek.suara + s))
        lepasPilihanLapis(); suaraDipilih = s.id
    }

    fun ubahSuara(id: String, f: (LapisSuara) -> LapisSuara) =
        ubah(proyek.copy(suara = proyek.suara.map { if (it.id == id) f(it) else it }))

    fun hapusSuara(id: String) {
        ubah(proyek.copy(suara = proyek.suara.filterNot { it.id == id }))
        if (suaraDipilih == id) suaraDipilih = null
    }

    fun aturSampul(s: Sampul?) = ubah(proyek.copy(sampul = s))
}
