package id.racik.editor.media

import android.content.Context
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.media.MediaMuxer
import android.net.Uri
import java.io.File
import java.nio.ByteBuffer

/** Salin trek suara potongan video ke berkas .m4a (tanpa kodekan ulang), untuk dikirim ke ElevenLabs. */
object AmbilSuara {
    fun potong(ctx: Context, uri: String, mulaiMs: Long, akhirMs: Long): File {
        val ex = MediaExtractor().apply { setDataSource(ctx, Uri.parse(uri), null) }
        try {
            val t = (0 until ex.trackCount).firstOrNull { ex.getTrackFormat(it).getString(MediaFormat.KEY_MIME) == MediaFormat.MIMETYPE_AUDIO_AAC }
                ?: throw GagalAi("Video ini tidak punya suara AAC yang bisa dikirim.")
            ex.selectTrack(t)
            val f = File(File(ctx.cacheDir, "kirim").apply { mkdirs() }, "suara_${System.currentTimeMillis()}.m4a")
            val m = MediaMuxer(f.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
            val tr = m.addTrack(ex.getTrackFormat(t))
            m.start()
            ex.seekTo(mulaiMs * 1000, MediaExtractor.SEEK_TO_CLOSEST_SYNC)
            val buf = ByteBuffer.allocate(1 shl 20)
            val info = MediaCodec.BufferInfo()
            while (true) {
                val st = ex.sampleTime
                if (st < 0 || st >= akhirMs * 1000) break
                val n = ex.readSampleData(buf, 0)
                if (n < 0) break
                if (st >= mulaiMs * 1000) {
                    info.set(0, n, st - mulaiMs * 1000, MediaCodec.BUFFER_FLAG_KEY_FRAME)
                    m.writeSampleData(tr, buf, info)
                }
                ex.advance()
            }
            m.stop(); m.release()
            return f
        } finally {
            ex.release()
        }
    }

    fun durasiMs(ctx: Context, uri: Uri): Long = runCatching {
        val r = MediaMetadataRetriever()
        try { r.setDataSource(ctx, uri); r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L } finally { r.release() }
    }.getOrDefault(0L)
}
