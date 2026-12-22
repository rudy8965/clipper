package id.racik.editor.media

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BlurMaskFilter
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.text.Layout
import android.text.SpannableString
import android.text.Spanned
import android.text.StaticLayout
import android.text.TextPaint
import android.text.TextUtils
import android.text.style.ForegroundColorSpan
import android.text.style.RelativeSizeSpan
import androidx.core.content.res.ResourcesCompat
import androidx.media3.common.util.UnstableApi
import androidx.media3.effect.BitmapOverlay
import id.racik.editor.R
import id.racik.editor.model.AnimasiTeks
import id.racik.editor.model.BarisSub
import id.racik.editor.model.LapisOverlay
import id.racik.editor.model.Sorot
import id.racik.editor.model.GayaTeks
import id.racik.editor.model.LapisTeks
import id.racik.editor.model.Proyek
import kotlin.math.max
import kotlin.math.min

/**
 * Menggambar teks dan subtitle proyek pada waktu tertentu. Dipakai sama persis oleh pratinjau dan ekspor,
 * jadi yang terlihat di editor sama dengan hasil video.
 */
object GambarLapis {
    const val ANIM_MS = 450L
    const val KUNING = 0xFFFACC15.toInt()

    private var fontCache: List<Typeface>? = null

    fun font(ctx: Context, i: Int): Typeface {
        val daftar = fontCache ?: listOf(
            ResourcesCompat.getFont(ctx, R.font.inter_extrabold) ?: Typeface.DEFAULT_BOLD,
            ResourcesCompat.getFont(ctx, R.font.inter_medium) ?: Typeface.DEFAULT,
            Typeface.create(Typeface.SERIF, Typeface.BOLD),
            Typeface.create(Typeface.MONOSPACE, Typeface.BOLD),
            Typeface.create("sans-serif-condensed", Typeface.BOLD),
        ).also { fontCache = it }
        return daftar[i.coerceIn(0, daftar.lastIndex)]
    }

    fun tekstAktif(p: Proyek, t: Long) = p.teks.filter { t >= it.mulaiMs && t < it.akhirMs }
    fun subAktif(p: Proyek, t: Long): BarisSub? = p.subtitle.firstOrNull { t >= it.mulaiMs && t < it.akhirMs }

    /** Kunci gambar: berubah hanya kalau isi gambar berubah, supaya ekspor tidak menggambar ulang tiap bingkai. */
    fun kunci(p: Proyek, t: Long): String {
        val sb = StringBuilder()
        for (o in overlayAktif(p, t)) {
            sb.append('o').append(o.id)
            if (!o.foto) sb.append('@').append(t / 33)
            sb.append(';')
        }
        for (st in stikerAktif(p, t)) sb.append(GambarStiker.kunci(st, t)).append(';')
        if (sampulAktif(p, t)) sb.append("SAMPUL")
        for (lt in tekstAktif(p, t)) {
            sb.append(lt.id)
            val e = t - lt.mulaiMs
            if (lt.animasi != AnimasiTeks.TANPA && e < animMs(lt)) sb.append('@').append(e / 33)
            sb.append(';')
        }
        subAktif(p, t)?.let { s ->
            sb.append("s").append(s.id)
            if (p.gayaSubTpl.sorot in SOROT_BERJALAN) sb.append('#').append(kataKe(s, t))
        }
        return sb.toString()
    }

    private fun animMs(lt: LapisTeks) = if (lt.animasi == AnimasiTeks.KETIK) min(2000L, 60L * lt.teks.length + 100) else ANIM_MS

    private val SOROT_BERJALAN = setOf(Sorot.AKTIF, Sorot.KOTAK, Sorot.BESAR)

    fun overlayAktif(p: Proyek, t: Long) = p.overlay.filter { t >= it.mulaiMs && t < it.akhirMs }
    fun stikerAktif(p: Proyek, t: Long) = p.stiker.filter { t >= it.mulaiMs && t < it.akhirMs }
    fun sampulAktif(p: Proyek, t: Long) = p.sampul?.tempelDiAwal == true && t < 100

    /** Ada lapisan apa pun yang perlu digambar di atas video. */
    fun adaLapisan(p: Proyek) = p.teks.isNotEmpty() || p.subtitle.isNotEmpty() || p.stiker.isNotEmpty() ||
        p.overlay.isNotEmpty() || p.sampul?.tempelDiAwal == true

    /**
     * Gambar semua lapisan pada waktu t: overlay, stiker, teks, subtitle, lalu sampul (100 ms pertama).
     * bingkaiOverlay memberi gambar overlay video/foto pada waktu t; sampul memberi gambar sampul jadi.
     */
    fun gambar(
        ctx: Context, c: Canvas, w: Int, h: Int, p: Proyek, t: Long, sembunyikan: String? = null,
        bingkaiOverlay: ((LapisOverlay) -> Pair<Bitmap?, Int>)? = null,
        sampul: (() -> Bitmap?)? = null,
    ) {
        for (o in overlayAktif(p, t)) {
            val (b, rot) = bingkaiOverlay?.invoke(o) ?: (null to 0)
            GambarOverlay.gambar(c, w, h, o, b, rot)
        }
        for (st in stikerAktif(p, t)) if (st.id != sembunyikan) GambarStiker.gambar(ctx, c, w, h, st, t)
        for (lt in tekstAktif(p, t)) if (lt.id != sembunyikan) gambarTeks(ctx, c, w, h, lt, t - lt.mulaiMs)
        subAktif(p, t)?.let { gambarSub(ctx, c, w, h, p, it, t) }
        if (sampulAktif(p, t)) sampul?.invoke()?.let { c.drawBitmap(it, null, RectF(0f, 0f, w.toFloat(), h.toFloat()), Paint(Paint.FILTER_BITMAP_FLAG)) }
    }

    /** Gambar satu teks tanpa animasi (untuk contoh template). */
    fun gambarSatu(ctx: Context, c: Canvas, w: Int, h: Int, lt: LapisTeks) =
        gambarTeks(ctx, c, w, h, lt.copy(animasi = AnimasiTeks.TANPA), 10_000)

    /** Gambar satu baris subtitle contoh. */
    fun gambarContohSub(ctx: Context, c: Canvas, w: Int, h: Int, indeks: Int, teks: String) {
        val p = Proyek(nama = "", templateSub = indeks, subY = 0.5f, subtitle = listOf(BarisSub(mulaiMs = 0, akhirMs = 1000, teks = teks)))
        gambarSub(ctx, c, w, h, p, p.subtitle[0], 500)
    }

    private fun tataLetak(teks: CharSequence, cat: TextPaint, lebar: Int, maks: Int = 4): StaticLayout =
        StaticLayout.Builder.obtain(teks, 0, teks.length, cat, max(1, lebar))
            .setAlignment(Layout.Alignment.ALIGN_CENTER)
            .setIncludePad(false)
            .setMaxLines(maks)
            .setEllipsize(TextUtils.TruncateAt.END)
            .build()

    private fun lebarIsi(l: StaticLayout): Float {
        var m = 0f
        for (i in 0 until l.lineCount) m = max(m, l.getLineWidth(i))
        return m
    }

    /** Kotak teks di bingkai w x h (untuk diketuk dan digeser di pratinjau). */
    fun kotakTeks(ctx: Context, w: Int, h: Int, lt: LapisTeks): RectF {
        val cat = catTeks(ctx, w, lt)
        val l = tataLetak(lt.teks.ifEmpty { " " }, cat, (w * 0.86f).toInt())
        val lw = lebarIsi(l) + cat.textSize * 0.6f
        val lh = l.height + cat.textSize * 0.4f
        val cx = lt.x * w; val cy = lt.y * h
        return RectF(cx - lw / 2, cy - lh / 2, cx + lw / 2, cy + lh / 2)
    }

    private fun catTeks(ctx: Context, w: Int, lt: LapisTeks) = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = font(ctx, lt.font)
        textSize = (lt.ukuran * w).coerceAtLeast(6f)
        color = if (lt.gaya == GayaTeks.KUNING) KUNING else lt.warna
    }

    private fun gambarTeks(ctx: Context, c: Canvas, w: Int, h: Int, lt: LapisTeks, e: Long) {
        if (lt.teks.isBlank()) return
        val cat = catTeks(ctx, w, lt)
        val dur = animMs(lt)
        val p = if (lt.animasi == AnimasiTeks.TANPA) 1f else (e.toFloat() / dur).coerceIn(0f, 1f)
        var teks = lt.teks
        var alpha = 1f
        var skala = 1f
        var geserY = 0f
        when (lt.animasi) {
            AnimasiTeks.PUDAR -> alpha = p
            AnimasiTeks.MELETUP -> {
                // keluar sedikit lalu kembali (ease out back)
                val s = 1.70158f
                val q = p - 1f
                skala = 0.55f + 0.45f * (1f + (s + 1f) * q * q * q + s * q * q)
                alpha = min(1f, p * 3f)
            }
            AnimasiTeks.NAIK -> {
                val k = 1f - (1f - p) * (1f - p)
                geserY = (1f - k) * h * 0.05f
                alpha = k
            }
            AnimasiTeks.KETIK -> teks = teks.take(max(1, (teks.length * p).toInt()))
            AnimasiTeks.TANPA -> {}
        }
        val l = tataLetak(teks, cat, (w * 0.86f).toInt())
        val lebarPenuh = tataLetak(lt.teks, cat, (w * 0.86f).toInt())
        val cx = lt.x * w
        val cy = lt.y * h + geserY
        c.save()
        c.translate(cx, cy)
        c.scale(skala, skala)
        c.translate(-l.width / 2f, -lebarPenuh.height / 2f)
        gambarGaya(c, l, cat, lt.gaya, lebarIsi(lebarPenuh), (alpha * 255).toInt(), lt.warna)
        c.restore()
    }

    /** Gambar tata letak l dengan gaya tertentu; kanvas sudah digeser ke kiri atas tata letak. */
    private fun gambarGaya(c: Canvas, l: StaticLayout, cat: TextPaint, gaya: GayaTeks, lebarIsi: Float, a: Int, warna: Int, garis: StaticLayout? = null) {
        val ts = cat.textSize
        val warnaIsi = cat.color
        when (gaya) {
            GayaTeks.KOTAK -> {
                val pad = ts * 0.35f
                val kiri = (l.width - lebarIsi) / 2f - pad
                val bg = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.argb((a * 0.72f).toInt(), 0, 0, 0) }
                c.drawRoundRect(RectF(kiri, -pad * 0.6f, kiri + lebarIsi + pad * 2, l.height + pad * 0.6f), ts * 0.3f, ts * 0.3f, bg)
            }
            GayaTeks.GARIS, GayaTeks.KUNING -> {
                val gl = garis ?: l
                gl.paint.apply { style = Paint.Style.STROKE; strokeWidth = ts * 0.16f; strokeJoin = Paint.Join.ROUND; color = Color.argb(a, 0, 0, 0) }
                gl.draw(c)
                gl.paint.style = Paint.Style.FILL
            }
            GayaTeks.BAYANGAN -> {
                val gl = garis ?: l
                gl.paint.apply { color = Color.argb((a * 0.8f).toInt(), 0, 0, 0); maskFilter = BlurMaskFilter(ts * 0.1f, BlurMaskFilter.Blur.NORMAL) }
                c.save(); c.translate(ts * 0.07f, ts * 0.08f); gl.draw(c); c.restore()
                gl.paint.maskFilter = null
            }
            GayaTeks.NEON -> {
                val gl = garis ?: l
                gl.paint.apply { color = warna; alpha = (a * 0.9f).toInt(); maskFilter = BlurMaskFilter(ts * 0.28f, BlurMaskFilter.Blur.NORMAL) }
                gl.draw(c); gl.draw(c)
                gl.paint.maskFilter = null
            }
        }
        l.paint.style = Paint.Style.FILL
        l.paint.color = if (gaya == GayaTeks.NEON) Color.WHITE else warnaIsi
        l.paint.alpha = a
        l.draw(c)
        l.paint.color = warnaIsi
    }

    /** Indeks kata yang sedang diucapkan: kata dibagi rata menurut panjang hurufnya. */
    fun kataKe(s: BarisSub, t: Long): Int {
        val kata = s.teks.split(' ').filter { it.isNotBlank() }
        if (kata.isEmpty()) return 0
        val total = kata.sumOf { it.length + 1 }.toFloat()
        val f = ((t - s.mulaiMs).toFloat() / max(1L, s.akhirMs - s.mulaiMs)).coerceIn(0f, 0.9999f)
        var jalan = 0f
        kata.forEachIndexed { i, k ->
            jalan += (k.length + 1) / total
            if (f < jalan) return i
        }
        return kata.lastIndex
    }

    /** Rentang huruf tiap kata dalam teks. */
    private fun rentangKata(teks: String): List<IntRange> {
        val r = ArrayList<IntRange>()
        var i = 0
        while (i < teks.length) {
            while (i < teks.length && teks[i] == ' ') i++
            val a = i
            while (i < teks.length && teks[i] != ' ') i++
            if (a < i) r += a until i
        }
        return r
    }

    private fun gambarSub(ctx: Context, c: Canvas, w: Int, h: Int, p: Proyek, s: BarisSub, t: Long) {
        val tpl = p.gayaSubTpl
        var teks = s.teks.trim()
        if (teks.isEmpty()) return
        if (tpl.besar) teks = teks.uppercase()
        val ukuran = w * 0.056f * tpl.skala
        val lebar = (w * 0.84f).toInt()
        val kata = rentangKata(teks)
        val ke = when (tpl.sorot) {
            Sorot.AKTIF, Sorot.KOTAK, Sorot.BESAR -> kataKe(s, t)
            Sorot.AKHIR, Sorot.AKHIR_KOTAK -> kata.lastIndex
            Sorot.TANPA -> -1
        }.coerceAtMost(kata.lastIndex)
        val kotakKata = ke >= 0 && (tpl.sorot == Sorot.KOTAK || tpl.sorot == Sorot.AKHIR_KOTAK)

        fun cat() = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = font(ctx, tpl.font)
            textSize = ukuran
            color = tpl.warna
        }
        /** warna = isi; selain itu hanya ukuran (untuk garis, cahaya, bayangan). */
        fun isi(warna: Boolean, sembunyiKotak: Boolean): SpannableString {
            val sp = SpannableString(teks)
            if (ke >= 0) {
                val r = kata[ke]
                if (tpl.sorot == Sorot.BESAR) sp.setSpan(RelativeSizeSpan(1.22f), r.first, r.last + 1, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                if (warna) {
                    val wr = if (kotakKata) tpl.teksKotak else tpl.warnaSorot
                    sp.setSpan(ForegroundColorSpan(wr), r.first, r.last + 1, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                } else if (sembunyiKotak && kotakKata && tpl.teksKotak != 0xFFFFFFFF.toInt()) {
                    sp.setSpan(ForegroundColorSpan(Color.TRANSPARENT), r.first, r.last + 1, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                }
            }
            return sp
        }
        val l = tataLetak(isi(true, false), cat(), lebar, 2)
        c.save()
        c.translate((w - l.width) / 2f, p.subY * h - l.height / 2f)
        if (tpl.miring) {
            c.translate(l.width / 2f, l.height / 2f)
            c.skew(-0.2f, 0f)
            c.translate(-l.width / 2f, -l.height / 2f)
        }
        if (tpl.kotakBaris) {
            gambarGaya(c, l, cat(), GayaTeks.KOTAK, lebarIsi(l), 255, Color.WHITE)
            c.restore()
            return
        }
        if (kotakKata) {
            val r = kata[ke]
            val baris = l.getLineForOffset(r.first)
            val x1 = l.getPrimaryHorizontal(r.first)
            val x2 = x1 + l.paint.measureText(teks, r.first, r.last + 1)
            val pad = ukuran * 0.16f
            val atas = l.getLineTop(baris) + ukuran * 0.04f
            val bawah = l.getLineBottom(baris) - ukuran * 0.02f
            c.drawRoundRect(RectF(x1 - pad, atas, x2 + pad, bawah), ukuran * 0.22f, ukuran * 0.22f,
                Paint(Paint.ANTI_ALIAS_FLAG).apply { color = tpl.warnaSorot })
        }
        if (tpl.cahaya != 0) {
            val g = tataLetak(isi(false, false), cat(), lebar, 2)
            g.paint.apply {
                style = Paint.Style.FILL_AND_STROKE; strokeWidth = ukuran * 0.1f; color = tpl.cahaya
                maskFilter = BlurMaskFilter(ukuran * 0.3f, BlurMaskFilter.Blur.NORMAL)
            }
            g.draw(c); g.draw(c)
        }
        if (tpl.bayangan) {
            val g = tataLetak(isi(false, false), cat(), lebar, 2)
            g.paint.apply { color = Color.argb(220, 0, 0, 0); maskFilter = BlurMaskFilter(ukuran * 0.08f, BlurMaskFilter.Blur.NORMAL) }
            c.save(); c.translate(ukuran * 0.06f, ukuran * 0.08f); g.draw(c); c.restore()
        }
        if (tpl.garis) {
            val g = tataLetak(isi(false, true), cat(), lebar, 2)
            val tebal = if (p.templateSub == 2) 0.24f else 0.17f
            g.paint.apply { style = Paint.Style.STROKE; strokeWidth = ukuran * tebal; strokeJoin = Paint.Join.ROUND; color = Color.BLACK }
            g.draw(c)
        }
        l.draw(c)
        c.restore()
    }
}

/** Lapisan teks, subtitle, stiker, overlay dan sampul untuk ekspor: digambar ulang hanya saat isinya berubah. */
@UnstableApi
class LapisanProyek(private val ctx: Context, private val p: Proyek, private val w: Int, private val h: Int) : BitmapOverlay() {
    private val kanvas = arrayOf(
        Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888),
        Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888),
    )
    private var kunciTerakhir: String? = null
    private var giliran = 0
    private val pembaca = HashMap<String, PembacaBingkai>()
    private var sampulJadi: Bitmap? = null
    private var sampulDicoba = false

    private fun bingkai(o: LapisOverlay, t: Long): Pair<Bitmap?, Int> {
        if (o.foto) return CacheGambar.ambil(ctx, o.uri, 1280) to 0
        val maks = (maxOf(w, h) * if (o.bentuk == id.racik.editor.model.BentukOverlay.PENUH) 1f else o.lebar * 1.4f).toInt().coerceIn(240, 1280)
        val pb = pembaca.getOrPut(o.id) { PembacaBingkai(ctx, o.uri, o.sumberMulaiMs * 1000, maks) }
        val us = (o.sumberMulaiMs + (t - o.mulaiMs).coerceAtLeast(0)) * 1000
        return pb.ambil(us) to pb.putar
    }

    override fun getBitmap(presentationTimeUs: Long): Bitmap {
        val t = presentationTimeUs / 1000
        val k = GambarLapis.kunci(p, t)
        if (k != kunciTerakhir) {
            giliran = 1 - giliran
            val b = kanvas[giliran]
            b.eraseColor(Color.TRANSPARENT)
            GambarLapis.gambar(ctx, Canvas(b), w, h, p, t, null, { bingkai(it, t) }) {
                if (!sampulDicoba) { sampulDicoba = true; sampulJadi = runCatching { GambarSampul.buat(ctx, p, w, h) }.getOrNull() }
                sampulJadi
            }
            kunciTerakhir = k
            // tutup pembaca overlay yang sudah lewat
            val aktif = GambarLapis.overlayAktif(p, t).map { it.id }.toSet()
            pembaca.keys.filter { it !in aktif && p.overlay.firstOrNull { o -> o.id == it }?.let { o -> t >= o.akhirMs } == true }
                .forEach { pembaca.remove(it)?.close() }
        }
        return kanvas[giliran]
    }

    override fun release() {
        super.release()
        pembaca.values.forEach { it.close() }
        pembaca.clear()
    }
}
