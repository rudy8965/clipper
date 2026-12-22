package id.racik.editor.media

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.BlurMaskFilter
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import android.media.MediaMetadataRetriever
import android.net.Uri
import androidx.exifinterface.media.ExifInterface
import id.racik.editor.model.BentukOverlay
import id.racik.editor.model.JenisStiker
import id.racik.editor.model.LapisOverlay
import id.racik.editor.model.LapisStiker
import id.racik.editor.model.LapisTeks
import id.racik.editor.model.Proyek
import id.racik.editor.model.TEMPLATE_TEKS
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/** Gambar dari galeri, diperkecil dan diputar sesuai EXIF. Disimpan di cache kecil. */
object CacheGambar {
    private val cache = object : LinkedHashMap<String, Bitmap>(8, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Bitmap>?) = size > 8
    }

    @Synchronized
    fun ambil(ctx: Context, uri: String, maks: Int): Bitmap? {
        val kunci = "$uri@$maks"
        cache[kunci]?.let { return it }
        val b = baca(ctx, Uri.parse(uri), maks) ?: return null
        cache[kunci] = b
        return b
    }

    fun baca(ctx: Context, uri: Uri, maks: Int): Bitmap? = runCatching {
        val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        ctx.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, o) }
        var s = 1
        while (max(o.outWidth, o.outHeight) / (s * 2) >= maks) s *= 2
        val b = ctx.contentResolver.openInputStream(uri)?.use {
            BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = s })
        } ?: return null
        val putar = runCatching {
            ctx.contentResolver.openInputStream(uri)?.use { ExifInterface(it).rotationDegrees } ?: 0
        }.getOrDefault(0)
        if (putar == 0) b else Bitmap.createBitmap(b, 0, 0, b.width, b.height, Matrix().apply { postRotate(putar.toFloat()) }, true)
    }.getOrNull()
}

/** Stiker bawaan digambar dengan garis dan bentuk sendiri (bukan gambar dari aplikasi lain). */
object GambarStiker {
    const val MASUK_MS = 300L

    fun kotak(ctx: Context, w: Int, h: Int, s: LapisStiker): RectF {
        val sw = s.ukuran * w
        var sh = sw
        if (s.jenis == JenisStiker.GAMBAR) {
            CacheGambar.ambil(ctx, s.uri, 720)?.let { sh = sw * it.height / it.width.coerceAtLeast(1) }
        }
        val cx = s.x * w; val cy = s.y * h
        return RectF(cx - sw / 2, cy - sh / 2, cx + sw / 2, cy + sh / 2)
    }

    /** Kunci gambar ulang: berubah selama stiker bergerak. */
    fun kunci(s: LapisStiker, t: Long): String {
        val e = t - s.mulaiMs
        return when {
            e < MASUK_MS -> "${s.id}@${e / 33}"
            s.goyang -> "${s.id}~${e / 40}"
            else -> s.id
        }
    }

    fun gambar(ctx: Context, c: Canvas, w: Int, h: Int, s: LapisStiker, t: Long) {
        val e = (t - s.mulaiMs).coerceAtLeast(0)
        val p = (e.toFloat() / MASUK_MS).coerceIn(0f, 1f)
        val q = p - 1f
        val k = 1.70158f
        val pop = 0.4f + 0.6f * (1f + (k + 1f) * q * q * q + k * q * q)
        val sudut = s.putar + if (s.goyang) 5f * sin(2 * PI * e / 1400.0).toFloat() else 0f
        val r = kotak(ctx, w, h, s)
        c.save()
        c.translate(r.centerX(), r.centerY())
        c.rotate(sudut)
        c.scale(pop, pop)
        if (s.jenis == JenisStiker.GAMBAR) {
            val b = CacheGambar.ambil(ctx, s.uri, 720)
            if (b != null) c.drawBitmap(b, null, RectF(-r.width() / 2, -r.height() / 2, r.width() / 2, r.height() / 2), Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG))
        } else {
            val sk = r.width() / 100f
            c.scale(sk, sk)
            c.translate(-50f, -50f)
            vektor(c, s.jenis)
        }
        c.restore()
    }

    /** Contoh kecil untuk daftar pilihan. */
    fun contoh(c: Canvas, ukuran: Float, j: JenisStiker) {
        c.save()
        c.scale(ukuran / 100f, ukuran / 100f)
        vektor(c, j)
        c.restore()
    }

    private fun isi(warna: Int) = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = warna; style = Paint.Style.FILL }
    private fun garis(warna: Int, lebar: Float) = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = warna; style = Paint.Style.STROKE; strokeWidth = lebar; strokeJoin = Paint.Join.ROUND; strokeCap = Paint.Cap.ROUND
    }

    private fun hati(): Path = Path().apply {
        moveTo(50f, 88f)
        cubicTo(20f, 68f, 2f, 48f, 8f, 28f)
        cubicTo(14f, 8f, 40f, 6f, 50f, 24f)
        cubicTo(60f, 6f, 86f, 8f, 92f, 28f)
        cubicTo(98f, 48f, 80f, 68f, 50f, 88f)
        close()
    }

    private fun bintang(cx: Float, cy: Float, ro: Float, ri: Float, n: Int = 5): Path = Path().apply {
        for (i in 0 until n * 2) {
            val r = if (i % 2 == 0) ro else ri
            val a = -PI / 2 + i * PI / n
            val x = cx + r * cos(a).toFloat(); val y = cy + r * sin(a).toFloat()
            if (i == 0) moveTo(x, y) else lineTo(x, y)
        }
        close()
    }

    private fun poligon(vararg xy: Float) = Path().apply {
        moveTo(xy[0], xy[1])
        var i = 2
        while (i < xy.size) { lineTo(xy[i], xy[i + 1]); i += 2 }
        close()
    }

    private val MERAH = 0xFFFF3B5C.toInt()
    private val KUNING = 0xFFFACC15.toInt()
    private val HITAM = 0xFF111111.toInt()

    private fun vektor(c: Canvas, j: JenisStiker) {
        when (j) {
            JenisStiker.HATI -> {
                val p = hati()
                c.drawPath(p, garis(Color.WHITE, 7f)); c.drawPath(p, isi(MERAH))
                c.drawOval(RectF(20f, 22f, 34f, 34f), isi(0x88FFFFFF.toInt()))
            }
            JenisStiker.HATI_PECAH -> {
                val p = hati()
                c.drawPath(p, garis(Color.WHITE, 7f)); c.drawPath(p, isi(0xFFE11D48.toInt()))
                val retak = Path().apply { moveTo(50f, 24f); lineTo(43f, 40f); lineTo(57f, 52f); lineTo(45f, 66f); lineTo(50f, 86f) }
                c.drawPath(retak, garis(0xFF4C0519.toInt(), 5f))
            }
            JenisStiker.DUA_HATI -> {
                val hatiKecil = listOf(Triple(-14f, 6f, 0.62f), Triple(18f, -10f, 0.7f))
                val warnaHati = listOf(0xFFFF6B8B.toInt(), MERAH)
                hatiKecil.forEachIndexed { i, (dx, dy, s) ->
                    c.save(); c.translate(50f + dx, 50f + dy); c.scale(s, s); c.translate(-50f, -50f)
                    val p = hati(); c.drawPath(p, garis(Color.WHITE, 8f)); c.drawPath(p, isi(warnaHati[i])); c.restore()
                }
            }
            JenisStiker.PANAH_KANAN, JenisStiker.PANAH_BAWAH -> {
                c.save()
                if (j == JenisStiker.PANAH_BAWAH) c.rotate(90f, 50f, 50f)
                val p = poligon(8f, 38f, 56f, 38f, 56f, 16f, 94f, 50f, 56f, 84f, 56f, 62f, 8f, 62f)
                c.drawPath(p, garis(HITAM, 8f)); c.drawPath(p, isi(KUNING))
                c.restore()
            }
            JenisStiker.PANAH_LENGKUNG -> {
                val busur = Path().apply { moveTo(14f, 80f); quadTo(20f, 22f, 70f, 26f) }
                c.drawPath(busur, garis(HITAM, 22f)); c.drawPath(busur, garis(KUNING, 13f))
                val ujung = poligon(62f, 8f, 94f, 28f, 64f, 46f)
                c.drawPath(ujung, garis(HITAM, 7f)); c.drawPath(ujung, isi(KUNING))
            }
            JenisStiker.BINTANG -> {
                val p = bintang(50f, 53f, 46f, 20f)
                c.drawPath(p, garis(0xFFB45309.toInt(), 6f)); c.drawPath(p, isi(KUNING))
                c.drawPath(bintang(50f, 53f, 26f, 11f), isi(0xFFFDE68A.toInt()))
            }
            JenisStiker.KILAU -> {
                val cahaya = isi(KUNING).apply { maskFilter = BlurMaskFilter(6f, BlurMaskFilter.Blur.NORMAL) }
                for ((x, y, r) in listOf(Triple(40f, 46f, 34f), Triple(76f, 22f, 16f), Triple(74f, 76f, 12f))) {
                    val p = bintang(x, y, r, r * 0.22f, 4)
                    c.drawPath(p, cahaya); c.drawPath(p, isi(Color.WHITE))
                }
            }
            JenisStiker.PETIR -> {
                val p = poligon(60f, 4f, 22f, 54f, 46f, 54f, 36f, 96f, 80f, 40f, 55f, 40f, 68f, 4f)
                c.drawPath(p, garis(HITAM, 7f)); c.drawPath(p, isi(KUNING))
            }
            JenisStiker.WOW, JenisStiker.LOL, JenisStiker.SERU, JenisStiker.OMG -> {
                val gel = Path().apply {
                    addRoundRect(RectF(5f, 12f, 95f, 72f), 22f, 22f, Path.Direction.CW)
                    moveTo(28f, 66f); lineTo(18f, 92f); lineTo(46f, 70f); close()
                }
                c.drawPath(gel, garis(HITAM, 7f)); c.drawPath(gel, isi(Color.WHITE))
                val (teks, warna) = when (j) {
                    JenisStiker.WOW -> "WOW" to MERAH
                    JenisStiker.LOL -> "LOL" to 0xFF2563EB.toInt()
                    JenisStiker.SERU -> "SERU!" to 0xFFF97316.toInt()
                    else -> "OMG" to 0xFF7C3AED.toInt()
                }
                val cat = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD); textAlign = Paint.Align.CENTER
                    textSize = 34f; color = warna
                }
                val lebar = cat.measureText(teks)
                if (lebar > 76f) cat.textSize *= 76f / lebar
                c.drawText(teks, 50f, 42f + cat.textSize * 0.36f, cat)
            }
            JenisStiker.SENYUM, JenisStiker.TERTAWA, JenisStiker.KAGET -> {
                c.drawCircle(50f, 50f, 44f, garis(0xFFB45309.toInt(), 5f)); c.drawCircle(50f, 50f, 44f, isi(KUNING))
                val gelap = isi(0xFF3F2A0B.toInt())
                when (j) {
                    JenisStiker.SENYUM -> {
                        c.drawOval(RectF(32f, 30f, 40f, 44f), gelap); c.drawOval(RectF(60f, 30f, 68f, 44f), gelap)
                        c.drawArc(RectF(28f, 38f, 72f, 74f), 20f, 140f, false, garis(0xFF3F2A0B.toInt(), 6f))
                    }
                    JenisStiker.TERTAWA -> {
                        c.drawArc(RectF(28f, 32f, 44f, 46f), 200f, 140f, false, garis(0xFF3F2A0B.toInt(), 5f))
                        c.drawArc(RectF(56f, 32f, 72f, 46f), 200f, 140f, false, garis(0xFF3F2A0B.toInt(), 5f))
                        val mulut = Path().apply { moveTo(26f, 54f); lineTo(74f, 54f); quadTo(72f, 84f, 50f, 84f); quadTo(28f, 84f, 26f, 54f); close() }
                        c.drawPath(mulut, gelap)
                        c.drawOval(RectF(38f, 70f, 62f, 82f), isi(0xFFFF6B8B.toInt()))
                    }
                    else -> {
                        c.drawCircle(36f, 38f, 8f, isi(Color.WHITE)); c.drawCircle(64f, 38f, 8f, isi(Color.WHITE))
                        c.drawCircle(36f, 38f, 4f, gelap); c.drawCircle(64f, 38f, 4f, gelap)
                        c.drawOval(RectF(41f, 56f, 59f, 80f), gelap)
                    }
                }
            }
            JenisStiker.GAMBAR -> {}
        }
    }
}

/** Overlay video/foto: bentuk, tembus pandang dan bingkai putih. */
object GambarOverlay {
    fun kotak(w: Int, h: Int, o: LapisOverlay): RectF {
        if (o.bentuk == BentukOverlay.PENUH) return RectF(0f, 0f, w.toFloat(), h.toFloat())
        val ow = o.lebar * w
        val oh = if (o.bentuk == BentukOverlay.LINGKARAN) ow else ow / o.rasio.coerceAtLeast(0.05f)
        val cx = o.x * w; val cy = o.y * h
        return RectF(cx - ow / 2, cy - oh / 2, cx + ow / 2, cy + oh / 2)
    }

    fun gambar(c: Canvas, w: Int, h: Int, o: LapisOverlay, b: Bitmap?, putarBitmap: Int) {
        val r = kotak(w, h, o)
        val jalur = Path().apply {
            when (o.bentuk) {
                BentukOverlay.KOTAK, BentukOverlay.PENUH -> addRect(r, Path.Direction.CW)
                BentukOverlay.BULAT -> addRoundRect(r, r.width() * 0.12f, r.width() * 0.12f, Path.Direction.CW)
                BentukOverlay.LINGKARAN -> addOval(r, Path.Direction.CW)
            }
        }
        val a = (o.tembus.coerceIn(0f, 1f) * 255).toInt()
        c.save()
        c.clipPath(jalur)
        val bk = if (b != null && o.kunciWarna != 0) KunciWarna.terapkan(b, o.kunciWarna, o.kunciKuat) else b
        if (bk != null) {
            val b = bk
            val rot = ((putarBitmap % 360) + 360) % 360
            val bw = if (rot % 180 == 0) b.width else b.height
            val bh = if (rot % 180 == 0) b.height else b.width
            val s = max(r.width() / bw, r.height() / bh)
            val m = Matrix()
            m.postTranslate(-b.width / 2f, -b.height / 2f)
            m.postRotate(rot.toFloat())
            m.postScale(s, s)
            m.postTranslate(r.centerX(), r.centerY())
            c.drawBitmap(b, m, Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG).apply { alpha = a })
        } else {
            c.drawRect(r, Paint().apply { color = Color.argb(a / 2, 40, 40, 48) })
        }
        c.restore()
        if (o.bingkai && o.bentuk != BentukOverlay.PENUH) {
            c.drawPath(jalur, Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE; strokeWidth = max(3f, w * 0.008f); color = Color.WHITE; alpha = a
            })
        }
    }
}

/** Sampul: bingkai video atau gambar galeri, ditambah judul dengan gaya template teks. */
object GambarSampul {
    fun buat(ctx: Context, p: Proyek, w: Int, h: Int): Bitmap? {
        val sp = p.sampul ?: return null
        val dasar: Bitmap? = if (sp.uri.isNotBlank()) CacheGambar.baca(ctx, Uri.parse(sp.uri), max(w, h))
        else bingkaiProyek(ctx, p, sp.waktuMs, max(w, h))
        val hasil = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val c = Canvas(hasil)
        c.drawColor(Color.BLACK)
        if (dasar != null) {
            val s = max(w.toFloat() / dasar.width, h.toFloat() / dasar.height)
            val dw = dasar.width * s; val dh = dasar.height * s
            c.drawBitmap(dasar, null, RectF((w - dw) / 2, (h - dh) / 2, (w + dw) / 2, (h + dh) / 2), Paint(Paint.FILTER_BITMAP_FLAG))
        }
        if (sp.judul.isNotBlank()) {
            // gelap lembut di bawah judul supaya terbaca
            val tpl = TEMPLATE_TEKS[sp.gaya.coerceIn(0, TEMPLATE_TEKS.lastIndex)]
            val lt = LapisTeks(
                teks = sp.judul, mulaiMs = 0, akhirMs = 1000, gaya = tpl.gaya, font = tpl.font, warna = tpl.warna,
                ukuran = tpl.ukuran * 1.35f, x = 0.5f, y = 0.5f,
            )
            GambarLapis.gambarSatu(ctx, c, w, h, lt)
        }
        return hasil
    }

    /** Bingkai video proyek di waktu timeline t (tanpa efek warna). */
    fun bingkaiProyek(ctx: Context, p: Proyek, t: Long, maks: Int): Bitmap? {
        var awal = 0L
        for (k in p.klip) {
            if (t < awal + k.tampilMs || k == p.klip.last()) {
                val lokal = (t - awal).coerceIn(0, k.tampilMs)
                if (k.foto) return CacheGambar.baca(ctx, Uri.parse(k.uri), maks)
                val sumberUs = (k.mulaiMs + (lokal * k.kecepatan).toLong()) * 1000
                return bingkaiVideo(ctx, k.uri, sumberUs, maks)?.let { b ->
                    if (k.rotasi % 360 == 0 && !k.cermin) b
                    else Bitmap.createBitmap(b, 0, 0, b.width, b.height, Matrix().apply {
                        postRotate(k.rotasi.toFloat()); if (k.cermin) postScale(-1f, 1f)
                    }, true)
                }
            }
            awal += k.tampilMs
        }
        return null
    }

    fun bingkaiVideo(ctx: Context, uri: String, us: Long, maks: Int): Bitmap? = runCatching {
        val r = MediaMetadataRetriever()
        try {
            r.setDataSource(ctx, Uri.parse(uri))
            val vw = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)?.toIntOrNull() ?: 0
            val vh = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)?.toIntOrNull() ?: 0
            val besar = max(vw, vh)
            if (besar > maks && android.os.Build.VERSION.SDK_INT >= 27) {
                val s = maks.toFloat() / besar
                r.getScaledFrameAtTime(us, MediaMetadataRetriever.OPTION_CLOSEST, (vw * s).toInt().coerceAtLeast(2), (vh * s).toInt().coerceAtLeast(2))
            } else r.getFrameAtTime(us, MediaMetadataRetriever.OPTION_CLOSEST)
        } finally {
            r.release()
        }
    }.getOrNull()
}

/** Bingkai overlay video untuk pratinjau: diambil di latar belakang, dibulatkan per 200 ms. */
class PratinjauOverlay(private val ctx: Context, private val onBaru: () -> Unit) {
    private val cache = HashMap<String, Pair<Long, Bitmap>>()
    private val minta = HashMap<String, Long>()
    private val kunci = Any()
    @Volatile private var jalan = true
    private val pekerja = Thread {
        val retriever = HashMap<String, MediaMetadataRetriever>()
        while (jalan) {
            val tugas = synchronized(kunci) {
                val e = minta.entries.firstOrNull()
                if (e != null) minta.remove(e.key)
                e?.toPair()
            }
            if (tugas == null) { Thread.sleep(30); continue }
            val (uri, ms) = tugas
            val b = runCatching {
                val r = retriever.getOrPut(uri) { MediaMetadataRetriever().apply { setDataSource(ctx, Uri.parse(uri)) } }
                val vw = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)?.toIntOrNull() ?: 0
                val vh = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)?.toIntOrNull() ?: 0
                val besar = max(vw, vh)
                if (besar > 540 && android.os.Build.VERSION.SDK_INT >= 27) {
                    val s = 540f / besar
                    r.getScaledFrameAtTime(ms * 1000, MediaMetadataRetriever.OPTION_CLOSEST_SYNC, (vw * s).toInt().coerceAtLeast(2), (vh * s).toInt().coerceAtLeast(2))
                } else r.getFrameAtTime(ms * 1000, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
            }.getOrNull()
            if (b != null) {
                synchronized(kunci) { cache[uri] = ms to b }
                onBaru()
            }
        }
        retriever.values.forEach { runCatching { it.release() } }
    }.apply { isDaemon = true; start() }

    fun bingkai(o: LapisOverlay, t: Long): Bitmap? {
        if (o.foto) return CacheGambar.ambil(ctx, o.uri, 900)
        val ms = (o.sumberMulaiMs + (t - o.mulaiMs).coerceAtLeast(0)) / 200 * 200
        synchronized(kunci) {
            val ada = cache[o.uri]
            if (ada?.first != ms) minta[o.uri] = ms
            return ada?.second
        }
    }

    fun lepas() {
        jalan = false
    }
}

internal fun minF(a: Float, b: Float) = min(a, b)
