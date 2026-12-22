package id.racik.editor.media

import android.content.Context
import android.opengl.GLES20
import androidx.media3.common.VideoFrameProcessingException
import androidx.media3.common.util.GlProgram
import androidx.media3.common.util.GlUtil
import androidx.media3.common.util.Size
import androidx.media3.common.util.UnstableApi
import androidx.media3.effect.BaseGlShaderProgram
import androidx.media3.effect.GlEffect
import androidx.media3.effect.GlShaderProgram

/**
 * Latar buram buatan sendiri, satu lintasan shader. Menggantikan GaussianBlurWithFrameOverlaid
 * yang di uji emulator selalu berhenti di 99% dan tidak pernah selesai.
 *
 * Masukan: bingkai yang sudah diregangkan ke ukuran hasil (Presentation STRETCH).
 * sx, sy: bagian layar yang ditempati video asli (di tengah), 0..1.
 * aspek: lebar/tinggi hasil, supaya jari-jari buram bulat.
 */
@UnstableApi
class LatarBuram(private val sx: Float, private val sy: Float, private val aspek: Float) : GlEffect {
    override fun toGlShaderProgram(context: Context, useHdr: Boolean): GlShaderProgram =
        Program(sx, sy, aspek, useHdr)

    private class Program(sx: Float, sy: Float, aspek: Float, useHdr: Boolean) :
        BaseGlShaderProgram(useHdr, /* texturePoolCapacity= */ 1) {

        private val gl: GlProgram
        private val skala = floatArrayOf(sx, sy)
        private val tutup: FloatArray
        private val jari: FloatArray

        init {
            // "cover": video asli diperbesar sampai menutup seluruh layar, lalu diburamkan
            val f = 1f / minOf(sx, sy).coerceAtLeast(0.01f)
            tutup = floatArrayOf(sx * f, sy * f)
            val r = 0.055f
            jari = floatArrayOf(r / tutup[0], r * aspek / tutup[1])
            try {
                gl = GlProgram(VERTEX, FRAGMENT)
            } catch (e: GlUtil.GlException) {
                throw VideoFrameProcessingException(e)
            }
            gl.setBufferAttribute(
                "aFramePosition",
                GlUtil.getNormalizedCoordinateBounds(),
                GlUtil.HOMOGENEOUS_COORDINATE_VECTOR_SIZE,
            )
        }

        override fun configure(inputWidth: Int, inputHeight: Int): Size = Size(inputWidth, inputHeight)

        override fun drawFrame(inputTexId: Int, presentationTimeUs: Long) {
            try {
                gl.use()
                gl.setSamplerTexIdUniform("uTexSampler", inputTexId, /* texUnitIndex= */ 0)
                gl.setFloatsUniform("uSkala", skala)
                gl.setFloatsUniform("uTutup", tutup)
                gl.setFloatsUniform("uJari", jari)
                gl.bindAttributesAndUniforms()
                GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4)
                GlUtil.checkGlError()
            } catch (e: GlUtil.GlException) {
                throw VideoFrameProcessingException(e, presentationTimeUs)
            }
        }

        override fun release() {
            super.release()
            try {
                gl.delete()
            } catch (e: GlUtil.GlException) {
                throw VideoFrameProcessingException(e)
            }
        }
    }

    private companion object {
        const val VERTEX = """
attribute vec4 aFramePosition;
varying vec2 vTexSamplingCoord;
void main() {
  gl_Position = aFramePosition;
  vTexSamplingCoord = vec2(aFramePosition.x * 0.5 + 0.5, aFramePosition.y * 0.5 + 0.5);
}
"""
        const val FRAGMENT = """
#ifdef GL_FRAGMENT_PRECISION_HIGH
precision highp float;
#else
precision mediump float;
#endif
uniform sampler2D uTexSampler;
uniform vec2 uSkala;
uniform vec2 uTutup;
uniform vec2 uJari;
varying vec2 vTexSamplingCoord;
void main() {
  vec2 uv = vTexSamplingCoord;
  vec2 d = (uv - 0.5) / uSkala;
  if (abs(d.x) <= 0.5 && abs(d.y) <= 0.5) {
    gl_FragColor = texture2D(uTexSampler, d + 0.5);
    return;
  }
  vec2 pusat = (uv - 0.5) / uTutup + 0.5;
  vec4 jumlah = vec4(0.0);
  float bobot = 0.0;
  for (int i = 0; i < 48; i++) {
    float fi = float(i);
    float r = sqrt((fi + 0.5) / 48.0);
    float a = fi * 2.39996323;
    vec2 o = vec2(cos(a), sin(a)) * r;
    float w = exp(-2.5 * r * r);
    jumlah += texture2D(uTexSampler, clamp(pusat + o * uJari, 0.0, 1.0)) * w;
    bobot += w;
  }
  gl_FragColor = vec4((jumlah.rgb / bobot) * 0.8, 1.0);
}
"""
    }
}
