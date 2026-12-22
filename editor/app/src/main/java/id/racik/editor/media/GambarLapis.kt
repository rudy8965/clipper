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
import androidx.core.content.res.ResourcesCompat
import androidx.media3.common.util.UnstableApi
import androidx.media3.effect.BitmapOverlay
import id.racik.editor.R
import id.racik.editor.model.AnimasiTeks
import id.racik.editor.model.BarisSub
import id.racik.editor.model.GayaSub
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
        for (lt in tekstAktif(p, t)) {
            sb.append(lt.id)
            val e = t - lt.mulaiMs
            if (lt.animasi != AnimasiTeks.TANPA && e < animMs(lt)) sb.append('@').append(e / 33)
            sb.append(';')
        }
        subAktif(p, t)?.let { s ->
            sb.append("s").append(s.id)
            if (p.gayaSub == GayaSub.KATA_MENYALA) sb.append('#').append(kataKe(s, t))
        }
        return sb.toString()
    }

    private fun animMs(lt: LapisTeks) = if (lt.animasi == AnimasiTeks.KETIK) min(2000L, 60L * lt.teks.length + 100) else ANIM_MS

    fun gambar(ctx: Context, c: Canvas, w: Int, h: Int, p: Proyek, t: Long, sembunyikan: String? = null) {
        for (lt in tekstAktif(p, t)) if (lt.id != sembunyikan) gambarTeks(ctx, c, w, h, lt, t - lt.mulaiMs)
        subAktif(p, t)?.let { gambarSub(ctx, c, w, h, p, it, t) }
    }

    /** Gambar satu teks tanpa animasi (untuk contoh template). */
    fun gambarSatu(ctx: Context, c: Canvas, w: Int, h: Int, lt: LapisTeks) =
        gambarTeks(ctx, c, w, h, lt.copy(animasi = AnimasiTeks.TANPA), 10_000)

    /** Gambar satu baris subtitle contoh. */
    fun gambarContohSub(ctx: Context, c: Canvas, w: Int, h: Int, gaya: GayaSub, teks: String) {
        val p = Proyek(nama = "", gayaSub = gaya, subY = 0.5f, subtitle = listOf(BarisSub(mulaiMs = 0, akhirMs = 1000, teks = teks)))
        gambarSub(ctx, c, w, h, p, p.subtitle[0], 700)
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

    private fun gambarSub(ctx: Context, c: Canvas, w: Int, h: Int, p: Proyek, s: BarisSub, t: Long) {
        val teks = s.teks.trim()
        if (teks.isEmpty()) return
        val cat = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = font(ctx, 0)
            textSize = w * 0.056f
            color = Color.WHITE
        }
        val lebar = (w * 0.84f).toInt()
        val isi: CharSequence = if (p.gayaSub == GayaSub.KATA_MENYALA) {
            val sp = SpannableString(teks)
            val ke = kataKe(s, t)
            var i = 0
            var n = 0
            while (i < teks.length) {
                while (i < teks.length && teks[i] == ' ') i++
                val a = i
                while (i < teks.length && teks[i] != ' ') i++
                if (a < i) {
                    if (n == ke) sp.setSpan(ForegroundColorSpan(KUNING), a, i, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                    n++
                }
            }
            sp
        } else teks
        val l = tataLetak(isi, cat, lebar, 2)
        val gayaT = when (p.gayaSub) {
            GayaSub.KOTAK_HITAM -> GayaTeks.KOTAK
            else -> GayaTeks.GARIS
        }
        val garis = if (gayaT == GayaTeks.GARIS) tataLetak(teks, TextPaint(cat), lebar, 2) else null
        if (p.gayaSub == GayaSub.GARIS_TEBAL) garis?.paint?.strokeWidth = cat.textSize * 0.22f
        c.save()
        c.translate((w - l.width) / 2f, p.subY * h - l.height / 2f)
        if (garis != null) {
            garis.paint.apply { style = Paint.Style.STROKE; strokeWidth = cat.textSize * (if (p.gayaSub == GayaSub.GARIS_TEBAL) 0.24f else 0.17f); strokeJoin = Paint.Join.ROUND; color = Color.BLACK }
            garis.draw(c)
            l.paint.style = Paint.Style.FILL
            l.draw(c)
        } else {
            gambarGaya(c, l, cat, GayaTeks.KOTAK, lebarIsi(l), 255, Color.WHITE)
        }
        c.restore()
    }
}

/** Lapisan teks + subtitle untuk ekspor: digambar ulang hanya saat isinya berubah. */
@UnstableApi
class LapisanProyek(private val ctx: Context, private val p: Proyek, private val w: Int, private val h: Int) : BitmapOverlay() {
    private val kanvas = arrayOf(
        Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888),
        Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888),
    )
    private var kunciTerakhir: String? = null
    private var giliran = 0

    override fun getBitmap(presentationTimeUs: Long): Bitmap {
        val t = presentationTimeUs / 1000
        val k = GambarLapis.kunci(p, t)
        if (k != kunciTerakhir) {
            giliran = 1 - giliran
            val b = kanvas[giliran]
            b.eraseColor(Color.TRANSPARENT)
            GambarLapis.gambar(ctx, Canvas(b), w, h, p, t)
            kunciTerakhir = k
        }
        return kanvas[giliran]
    }
}
