package id.racik.editor.media

import android.content.Context
import android.graphics.Color
import android.opengl.EGL14
import android.opengl.EGLContext
import android.opengl.GLES20
import androidx.media3.common.VideoFrameProcessingException
import androidx.media3.common.util.GlProgram
import androidx.media3.common.util.GlUtil
import androidx.media3.common.util.Size
import androidx.media3.common.util.UnstableApi
import androidx.media3.effect.BaseGlShaderProgram
import androidx.media3.effect.GlEffect
import androidx.media3.effect.GlShaderProgram
import id.racik.editor.model.Klip
import id.racik.editor.model.Transisi
import id.racik.editor.model.ZoomKlip

/**
 * Bingkai terakhir klip sebelumnya, disalin ke tekstur bersama supaya klip berikutnya bisa membuat transisi
 * (pudar, geser, zoom, putar) tanpa klip harus tumpang tindih. Semua klip satu urutan memakai konteks GL yang sama.
 */
internal object BingkaiTerakhir {
    var tex = 0
    var konteks: EGLContext? = null
    var w = 0
    var h = 0
    var sesi: Any? = null
    var indeks = -1

    fun simpan(sesiBaru: Any, idx: Int, lebar: Int, tinggi: Int) {
        val k = EGL14.eglGetCurrentContext()
        if (tex == 0 || k != konteks || lebar != w || tinggi != h) {
            if (tex != 0 && k == konteks) GLES20.glDeleteTextures(1, intArrayOf(tex), 0)
            val ids = IntArray(1)
            GLES20.glGenTextures(1, ids, 0)
            tex = ids[0]
            GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, tex)
            GLES20.glTexImage2D(GLES20.GL_TEXTURE_2D, 0, GLES20.GL_RGBA, lebar, tinggi, 0, GLES20.GL_RGBA, GLES20.GL_UNSIGNED_BYTE, null)
            GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR)
            GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR)
            GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_CLAMP_TO_EDGE)
            GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE)
            konteks = k; w = lebar; h = tinggi
        }
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, tex)
        GLES20.glCopyTexSubImage2D(GLES20.GL_TEXTURE_2D, 0, 0, 0, 0, 0, lebar, tinggi)
        sesi = sesiBaru
        indeks = idx
    }

    fun ada(sesiIni: Any, idxSebelum: Int, lebar: Int, tinggi: Int) =
        tex != 0 && sesi === sesiIni && indeks == idxSebelum && konteks == EGL14.eglGetCurrentContext() && w == lebar && h == tinggi
}

/** Nilai warna akhir satu klip: filter (dikali kekuatan) ditambah penyesuaian manual. */
data class NilaiWarna(
    val terang: Float, val kontras: Float, val saturasi: Float, val suhu: Float,
    val rona: FloatArray, val kuatRona: Float, val vignet: Float, val bayangan: Float, val tajam: Float,
) {
    val netral get() = terang == 0f && kontras == 0f && saturasi == 0f && suhu == 0f && kuatRona == 0f && vignet == 0f && bayangan == 0f && tajam == 0f

    companion object {
        fun dari(k: Klip): NilaiWarna {
            val f = k.filter
            val q = k.kuatFilter.coerceIn(0f, 1f)
            val a = k.atur
            val r = if (f.rona == 0) floatArrayOf(1f, 1f, 1f) else floatArrayOf(Color.red(f.rona) / 255f, Color.green(f.rona) / 255f, Color.blue(f.rona) / 255f)
            return NilaiWarna(
                terang = f.terang * q + a.kecerahan * 0.25f,
                kontras = f.kontras * q + a.kontras * 0.5f,
                saturasi = (f.saturasi * q + a.saturasi).coerceAtLeast(-1f),
                suhu = f.suhu * q + a.suhu,
                rona = r,
                kuatRona = f.kuatRona * q,
                vignet = f.vignet * q,
                bayangan = a.bayangan,
                tajam = a.ketajaman.coerceIn(0f, 1f),
            )
        }
    }
}

/**
 * Semua efek gambar satu klip dalam satu lintasan shader: filter dan warna, zoom halus (Ken Burns), cermin,
 * dan transisi masuk dari bingkai terakhir klip sebelumnya. Dipasang sesudah Presentation (ukuran hasil).
 *
 * offsetMs/totalMs: posisi klip dalam grupnya (potongan kurva kecepatan) supaya zoom berjalan mulus sepanjang grup.
 */
@UnstableApi
class EfekKlip(
    private val warna: NilaiWarna,
    private val zoom: ZoomKlip,
    private val cermin: Boolean,
    private val transisi: Transisi,
    private val transisiMs: Long,
    private val offsetMs: Long,
    private val totalMs: Long,
    private val sesi: Any,
    private val indeks: Int,
    private val simpanAkhir: Boolean,
) : GlEffect {

    override fun toGlShaderProgram(context: Context, useHdr: Boolean): GlShaderProgram = Program(this, useHdr)

    private class Program(private val e: EfekKlip, useHdr: Boolean) : BaseGlShaderProgram(useHdr, 1) {
        private val gl: GlProgram
        private var t0 = Long.MIN_VALUE
        private var w = 0
        private var h = 0
        private var pakaiTransisi: Boolean? = null

        init {
            try {
                gl = GlProgram(VERTEX, FRAGMENT)
            } catch (ex: GlUtil.GlException) {
                throw VideoFrameProcessingException(ex)
            }
            gl.setBufferAttribute("aFramePosition", GlUtil.getNormalizedCoordinateBounds(), GlUtil.HOMOGENEOUS_COORDINATE_VECTOR_SIZE)
        }

        override fun configure(inputWidth: Int, inputHeight: Int): Size {
            w = inputWidth; h = inputHeight
            return Size(inputWidth, inputHeight)
        }

        override fun drawFrame(inputTexId: Int, presentationTimeUs: Long) {
            try {
                if (t0 == Long.MIN_VALUE) t0 = presentationTimeUs
                val lokal = (presentationTimeUs - t0) / 1000f
                if (pakaiTransisi == null) {
                    pakaiTransisi = e.transisi != Transisi.TANPA && BingkaiTerakhir.ada(e.sesi, e.indeks - 1, w, h)
                }
                val trans = pakaiTransisi == true && lokal < e.transisiMs
                val p = if (trans) (lokal / e.transisiMs.coerceAtLeast(1)).coerceIn(0f, 1f) else 1f

                // zoom halus sepanjang grup
                val q = if (e.totalMs > 0) ((lokal + e.offsetMs) / e.totalMs).coerceIn(0f, 1f) else 0f
                val m = q * q * (3 - 2 * q)
                var skala = 1f
                var gx = 0f
                when (e.zoom) {
                    ZoomKlip.MASUK -> skala = 1f + 0.16f * m
                    ZoomKlip.KELUAR -> skala = 1.16f - 0.16f * m
                    ZoomKlip.KIRI -> { skala = 1.14f; gx = 0.05f - 0.1f * m }
                    ZoomKlip.KANAN -> { skala = 1.14f; gx = -0.05f + 0.1f * m }
                    ZoomKlip.TANPA -> {}
                }

                gl.use()
                gl.setSamplerTexIdUniform("uTex", inputTexId, 0)
                if (trans) gl.setSamplerTexIdUniform("uPrev", BingkaiTerakhir.tex, 1)
                else gl.setSamplerTexIdUniform("uPrev", inputTexId, 1)
                val c = e.warna
                gl.setFloatsUniform("uTexel", floatArrayOf(1f / w.coerceAtLeast(1), 1f / h.coerceAtLeast(1)))
                gl.setFloatsUniform("uWarnaA", floatArrayOf(c.terang, c.kontras, c.saturasi, c.suhu))
                gl.setFloatsUniform("uRona", floatArrayOf(c.rona[0], c.rona[1], c.rona[2], c.kuatRona))
                gl.setFloatsUniform("uWarnaB", floatArrayOf(c.vignet, c.bayangan, c.tajam, if (c.netral) 0f else 1f))
                gl.setFloatsUniform("uZoom", floatArrayOf(skala, gx, if (e.cermin) 1f else 0f, w.toFloat() / h.coerceAtLeast(1)))
                gl.setFloatsUniform("uTrans", floatArrayOf(if (trans) (e.transisi.ordinal).toFloat() else 0f, p, 0f, 0f))
                gl.bindAttributesAndUniforms()
                GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4)
                GlUtil.checkGlError()
                if (e.simpanAkhir) BingkaiTerakhir.simpan(e.sesi, e.indeks, w, h)
            } catch (ex: GlUtil.GlException) {
                throw VideoFrameProcessingException(ex, presentationTimeUs)
            }
        }

        override fun release() {
            super.release()
            try {
                gl.delete()
            } catch (ex: GlUtil.GlException) {
                throw VideoFrameProcessingException(ex)
            }
        }
    }

    private companion object {
        const val VERTEX = """
attribute vec4 aFramePosition;
varying vec2 vUv;
void main() {
  gl_Position = aFramePosition;
  vUv = vec2(aFramePosition.x * 0.5 + 0.5, aFramePosition.y * 0.5 + 0.5);
}
"""
        // uTrans.x: jenis transisi (urutan enum Transisi), uTrans.y: kemajuan 0..1
        const val FRAGMENT = """
#ifdef GL_FRAGMENT_PRECISION_HIGH
precision highp float;
#else
precision mediump float;
#endif
uniform sampler2D uTex;
uniform sampler2D uPrev;
uniform vec2 uTexel;
uniform vec4 uWarnaA;
uniform vec4 uRona;
uniform vec4 uWarnaB;
uniform vec4 uZoom;
uniform vec4 uTrans;
varying vec2 vUv;

vec2 petaKlip(vec2 v) {
  vec2 uv = (v - 0.5) / uZoom.x + 0.5;
  uv.x += uZoom.y;
  if (uZoom.z > 0.5) uv.x = 1.0 - uv.x;
  return uv;
}

vec3 warnai(vec2 uv, vec2 layar) {
  vec3 c = texture2D(uTex, uv).rgb;
  if (uWarnaB.w < 0.5) return c;
  if (uWarnaB.z > 0.001) {
    vec2 d = uTexel * 1.5;
    vec3 n = texture2D(uTex, uv + vec2(d.x, 0.0)).rgb + texture2D(uTex, uv - vec2(d.x, 0.0)).rgb
           + texture2D(uTex, uv + vec2(0.0, d.y)).rgb + texture2D(uTex, uv - vec2(0.0, d.y)).rgb;
    c = c + uWarnaB.z * 0.9 * (c * 4.0 - n);
  }
  float l = dot(c, vec3(0.299, 0.587, 0.114));
  c += uWarnaB.y * 0.35 * (1.0 - l) * (1.0 - l);
  c += uWarnaA.x;
  c = (c - 0.5) * (1.0 + uWarnaA.y) + 0.5;
  l = dot(c, vec3(0.299, 0.587, 0.114));
  c = mix(vec3(l), c, 1.0 + uWarnaA.z);
  c.r += uWarnaA.w * 0.08;
  c.b -= uWarnaA.w * 0.08;
  c = mix(c, c * uRona.rgb * 1.6, uRona.a);
  float r = length((layar - 0.5) * vec2(1.0, 1.25));
  c *= 1.0 - uWarnaB.x * smoothstep(0.32, 0.9, r);
  return clamp(c, 0.0, 1.0);
}

vec3 klip(vec2 v) { return warnai(petaKlip(v), v); }

vec2 putar(vec2 v, float a) {
  vec2 d = (v - 0.5) * vec2(uZoom.w, 1.0);
  float s = sin(a); float co = cos(a);
  d = vec2(d.x * co - d.y * s, d.x * s + d.y * co);
  return d / vec2(uZoom.w, 1.0) + 0.5;
}

void main() {
  vec2 v = vUv;
  float jenis = uTrans.x;
  float p = uTrans.y;
  if (jenis < 0.5) { gl_FragColor = vec4(klip(v), 1.0); return; }
  float e = p * p * (3.0 - 2.0 * p);
  vec3 hasil;
  if (jenis < 1.5) {            // PUDAR
    hasil = mix(texture2D(uPrev, v).rgb, klip(v), e);
  } else if (jenis < 2.5) {     // HITAM
    hasil = p < 0.5 ? mix(texture2D(uPrev, v).rgb, vec3(0.0), p * 2.0) : mix(vec3(0.0), klip(v), p * 2.0 - 1.0);
  } else if (jenis < 3.5) {     // KEDIP
    hasil = p < 0.5 ? mix(texture2D(uPrev, v).rgb, vec3(1.0), p * 2.0) : mix(vec3(1.0), klip(v), p * 2.0 - 1.0);
  } else if (jenis < 4.5) {     // GESER_KIRI: klip baru masuk dari kanan
    float b = 1.0 - e;
    hasil = v.x >= b ? klip(vec2(v.x - b, v.y)) : texture2D(uPrev, vec2(v.x + e, v.y)).rgb;
  } else if (jenis < 5.5) {     // GESER_ATAS: klip baru naik dari bawah
    hasil = v.y < e ? klip(vec2(v.x, v.y + 1.0 - e)) : texture2D(uPrev, vec2(v.x, v.y - e)).rgb;
  } else if (jenis < 6.5) {     // ZOOM
    vec2 a = (v - 0.5) / (1.0 + e * 0.9) + 0.5;
    vec2 b = (v - 0.5) / (1.9 - e * 0.9) + 0.5;
    hasil = mix(texture2D(uPrev, a).rgb, klip(b), e);
  } else {                      // PUTAR
    float z = 1.0 + 0.5 * sin(p * 3.14159);
    vec2 a = (putar(v, e * 1.5708) - 0.5) / z + 0.5;
    vec2 b = (putar(v, (e - 1.0) * 1.5708) - 0.5) / z + 0.5;
    hasil = mix(texture2D(uPrev, a).rgb, klip(b), e);
  }
  gl_FragColor = vec4(hasil, 1.0);
}
"""
    }
}
