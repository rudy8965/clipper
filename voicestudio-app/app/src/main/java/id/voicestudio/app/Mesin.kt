package id.voicestudio.app

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.Closeable
import java.io.File
import java.io.FileInputStream
import java.nio.ByteBuffer
import java.nio.FloatBuffer
import java.nio.LongBuffer
import java.nio.channels.FileChannel
import kotlin.math.PI
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/** Gaya suara VoiceStudio (satu narator). */
class Gaya(val ttl: FloatArray, val ttlBentuk: LongArray, val dp: FloatArray, val dpBentuk: LongArray)

/**
 * Mesin VoiceStudio (Supertonic 3) yang jalan di HP lewat ONNX Runtime, tanpa internet.
 * Isi model ada di assets/supertonic: folder onnx (berkas model, tts.json, unicode_indexer.json) dan folder voice_styles (satu json per narator).
 * Alur sama dengan contoh resmi Helper.java: durasi -> penyandi teks -> penghalus derau (beberapa langkah) -> vocoder.
 */
class Mesin private constructor(
    private val env: OrtEnvironment,
    private val dp: OrtSession,
    private val enc: OrtSession,
    private val est: OrtSession,
    private val voc: OrtSession,
    private val indeks: LongArray,
    val sampleRate: Int,
    private val baseChunk: Int,
    private val chunkCompress: Int,
    private val latentDim: Int,
    private val bacaAset: (String) -> String,
) : Closeable {

    private val gayaSimpan = HashMap<String, Gaya>()

    fun gaya(kode: String): Gaya = synchronized(gayaSimpan) {
        gayaSimpan.getOrPut(kode) { bacaGaya(JSONObject(bacaAset("$AKAR/voice_styles/$kode.json"))) }
    }

    /**
     * Membuat suara satu kalimat (teks sudah lewat [Teks.untukMesin]).
     * @return sampel float mono, [sampleRate] Hz
     */
    @Synchronized
    fun bacakan(teksMesin: String, gaya: Gaya, kecepatan: Float = 1.05f, langkah: Int = 8, benih: Long = 1L): FloatArray {
        val ids = teksMesin.codePoints().toArray().filter { it < indeks.size }.map { indeks[it] }.toLongArray()
        require(ids.isNotEmpty()) { "teks kosong" }
        val n = ids.size.toLong()
        val tutup = ArrayList<AutoCloseable>()
        try {
            val tIds = OnnxTensor.createTensor(env, LongBuffer.wrap(ids), longArrayOf(1, n)).also { tutup += it }
            val tMask = OnnxTensor.createTensor(env, FloatBuffer.wrap(FloatArray(ids.size) { 1f }), longArrayOf(1, 1, n)).also { tutup += it }
            val tDp = OnnxTensor.createTensor(env, FloatBuffer.wrap(gaya.dp), gaya.dpBentuk).also { tutup += it }
            val tTtl = OnnxTensor.createTensor(env, FloatBuffer.wrap(gaya.ttl), gaya.ttlBentuk).also { tutup += it }

            val hDp = dp.run(mapOf("text_ids" to tIds, "style_dp" to tDp, "text_mask" to tMask)).also { tutup += it }
            val durasi = (hDp.get(0) as OnnxTensor).floatBuffer.get(0) / kecepatan
            require(durasi.isFinite() && durasi > 0f) { "durasi tidak wajar: $durasi" }

            val hEnc = enc.run(mapOf("text_ids" to tIds, "style_ttl" to tTtl, "text_mask" to tMask)).also { tutup += it }
            val emb = hEnc.get(0) as OnnxTensor

            val panjangWav = (durasi * sampleRate).toLong()
            val potong = baseChunk * chunkCompress
            val panjangLaten = ceil(panjangWav.toDouble() / potong).toInt().coerceAtLeast(1)
            val dim = latentDim * chunkCompress
            val acak = java.util.Random(benih)
            var xt = FloatArray(dim * panjangLaten) {
                val u1 = max(1e-10, acak.nextDouble()); val u2 = acak.nextDouble()
                (sqrt(-2.0 * ln(u1)) * cos(2.0 * PI * u2)).toFloat()
            }
            val bentukLaten = longArrayOf(1, dim.toLong(), panjangLaten.toLong())
            val tLatMask = OnnxTensor.createTensor(env, FloatBuffer.wrap(FloatArray(panjangLaten) { 1f }), longArrayOf(1, 1, panjangLaten.toLong())).also { tutup += it }
            val tTotal = OnnxTensor.createTensor(env, FloatBuffer.wrap(floatArrayOf(langkah.toFloat())), longArrayOf(1)).also { tutup += it }

            for (s in 0 until langkah) {
                OnnxTensor.createTensor(env, FloatBuffer.wrap(xt), bentukLaten).use { tX ->
                    OnnxTensor.createTensor(env, FloatBuffer.wrap(floatArrayOf(s.toFloat())), longArrayOf(1)).use { tStep ->
                        est.run(mapOf(
                            "noisy_latent" to tX, "text_emb" to emb, "style_ttl" to tTtl, "latent_mask" to tLatMask,
                            "text_mask" to tMask, "current_step" to tStep, "total_step" to tTotal,
                        )).use { h ->
                            val fb = (h.get(0) as OnnxTensor).floatBuffer
                            xt = FloatArray(fb.remaining()).also { fb.get(it) }
                        }
                    }
                }
            }
            val wav = OnnxTensor.createTensor(env, FloatBuffer.wrap(xt), bentukLaten).use { tX ->
                voc.run(mapOf("latent" to tX)).use { h ->
                    val fb = (h.get(0) as OnnxTensor).floatBuffer
                    FloatArray(fb.remaining()).also { fb.get(it) }
                }
            }
            val ambil = min(panjangWav.toInt(), wav.size)
            return wav.copyOf(ambil)
        } finally {
            tutup.asReversed().forEach { runCatching { it.close() } }
        }
    }

    override fun close() {
        listOf(dp, enc, est, voc).forEach { runCatching { it.close() } }
    }

    companion object {
        const val AKAR = "supertonic"

        /** Kode semua narator yang ada di model (urut nama). */
        fun daftarNarator(ctx: Context): List<String> =
            (ctx.assets.list("$AKAR/voice_styles") ?: emptyArray()).filter { it.endsWith(".json") }.map { it.removeSuffix(".json") }.sorted()

        fun bacaGaya(o: JSONObject): Gaya {
            fun ambil(kunci: String): Pair<FloatArray, LongArray> {
                val g = o.getJSONObject(kunci)
                val dims = g.getJSONArray("dims").let { a -> LongArray(a.length()) { a.getLong(it) } }
                val total = dims.fold(1L) { a, b -> a * b }.toInt()
                val isi = FloatArray(total)
                var i = 0
                fun ratakan(x: Any) {
                    if (x is JSONArray) for (j in 0 until x.length()) ratakan(x.get(j)) else isi[i++] = (x as Number).toFloat()
                }
                ratakan(g.getJSONArray("data"))
                require(i == total) { "gaya $kunci: isi $i, harusnya $total" }
                return isi to dims
            }
            val (ttl, ttlB) = ambil("style_ttl")
            val (dpI, dpB) = ambil("style_dp")
            return Gaya(ttl, ttlB, dpI, dpB)
        }

        /** Peta berkas model di APK ke memori tanpa menyalin (berkas onnx tidak dikompres). */
        private fun sesi(ctx: Context, env: OrtEnvironment, nama: String, opsi: OrtSession.SessionOptions): OrtSession {
            val jalur = "$AKAR/onnx/$nama"
            return try {
                ctx.assets.openFd(jalur).use { fd ->
                    FileInputStream(fd.fileDescriptor).channel.use { ch ->
                        val peta: ByteBuffer = ch.map(FileChannel.MapMode.READ_ONLY, fd.startOffset, fd.length)
                        env.createSession(peta, opsi)
                    }
                }
            } catch (e: Exception) {
                // cadangan: salin sekali ke penyimpanan aplikasi
                val f = File(ctx.filesDir, "model/$nama")
                if (!f.exists()) {
                    f.parentFile?.mkdirs()
                    val sementara = File(f.path + ".tmp")
                    ctx.assets.open(jalur).use { i -> sementara.outputStream().use { o -> i.copyTo(o, 1 shl 20) } }
                    sementara.renameTo(f)
                }
                env.createSession(f.path, opsi)
            }
        }

        fun muat(ctx: Context): Mesin {
            val env = OrtEnvironment.getEnvironment()
            val opsi = OrtSession.SessionOptions().apply {
                setOptimizationLevel(OrtSession.SessionOptions.OptLevel.ALL_OPT)
                setIntraOpNumThreads(Runtime.getRuntime().availableProcessors().coerceIn(1, 4))
            }
            val baca: (String) -> String = { p -> ctx.assets.open(p).bufferedReader().use { it.readText() } }
            val cfg = JSONObject(baca("$AKAR/onnx/tts.json"))
            val ae = cfg.getJSONObject("ae"); val ttl = cfg.getJSONObject("ttl")
            val idx = JSONArray(baca("$AKAR/onnx/unicode_indexer.json")).let { a -> LongArray(a.length()) { a.getLong(it) } }
            return Mesin(
                env,
                sesi(ctx, env, "duration_predictor.onnx", opsi),
                sesi(ctx, env, "text_encoder.onnx", opsi),
                sesi(ctx, env, "vector_estimator.onnx", opsi),
                sesi(ctx, env, "vocoder.onnx", opsi),
                idx,
                ae.getInt("sample_rate"), ae.getInt("base_chunk_size"),
                ttl.getInt("chunk_compress_factor"), ttl.getInt("latent_dim"),
                baca,
            )
        }
    }
}
