package id.racik.editor.media

import android.content.ContentValues
import android.content.Context
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import java.io.File

/** Salin berkas MP4 ke galeri di Movies/<folder>. */
fun simpanVideoKeGaleri(ctx: Context, berkas: File, nama: String, folder: String): Uri {
    val bersih = nama.replace(Regex("[^A-Za-z0-9 ._-]"), "").trim().replace(' ', '_').take(60).ifBlank { "video" }
    val namaBerkas = "BRINGAS_${bersih}_${System.currentTimeMillis() % 100_000_000}.mp4"
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
        val cv = ContentValues().apply {
            put(MediaStore.Video.Media.DISPLAY_NAME, namaBerkas)
            put(MediaStore.Video.Media.MIME_TYPE, "video/mp4")
            put(MediaStore.Video.Media.RELATIVE_PATH, Environment.DIRECTORY_MOVIES + "/" + folder)
            put(MediaStore.Video.Media.IS_PENDING, 1)
        }
        val cr = ctx.contentResolver
        val uri = cr.insert(MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY), cv)
            ?: error("MediaStore menolak berkas baru")
        cr.openOutputStream(uri)?.use { out -> berkas.inputStream().use { it.copyTo(out) } }
        cv.clear()
        cv.put(MediaStore.Video.Media.IS_PENDING, 0)
        cr.update(uri, cv, null, null)
        return uri
    } else {
        @Suppress("DEPRECATION")
        val dir = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MOVIES), folder).apply { mkdirs() }
        val tujuan = File(dir, namaBerkas)
        berkas.copyTo(tujuan, overwrite = true)
        MediaScannerConnection.scanFile(ctx, arrayOf(tujuan.absolutePath), arrayOf("video/mp4"), null)
        return Uri.fromFile(tujuan)
    }
}
