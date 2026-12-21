package id.racik.editor.data

import android.content.ContentUris
import android.content.Context
import android.content.Intent
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.provider.MediaStore
import id.racik.editor.model.Klip
import id.racik.editor.model.Proyek
import org.json.JSONObject
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Penyimpanan proyek sebagai berkas JSON di memori aplikasi. */
object Gudang {
    private fun folder(ctx: Context) = File(ctx.filesDir, "proyek").apply { mkdirs() }

    fun semua(ctx: Context): List<Proyek> =
        folder(ctx).listFiles { f -> f.name.endsWith(".json") }.orEmpty()
            .mapNotNull { f -> runCatching { Proyek.dariJson(JSONObject(f.readText())) }.getOrNull() }
            .sortedByDescending { it.diubah }

    fun baca(ctx: Context, id: String): Proyek? =
        File(folder(ctx), "$id.json").takeIf { it.exists() }
            ?.let { runCatching { Proyek.dariJson(JSONObject(it.readText())) }.getOrNull() }

    @Synchronized
    fun simpan(ctx: Context, p: Proyek) {
        val tujuan = File(folder(ctx), "${p.id}.json")
        val sementara = File(folder(ctx), "${p.id}.tmp")
        sementara.writeText(p.keJson().toString())
        sementara.renameTo(tujuan)
    }

    fun hapus(ctx: Context, id: String) {
        File(folder(ctx), "$id.json").delete()
    }

    private fun folderResep(ctx: Context) = File(ctx.filesDir, "resep").apply { mkdirs() }

    fun semuaResep(ctx: Context): List<id.racik.editor.model.Resep> =
        folderResep(ctx).listFiles { f -> f.name.endsWith(".json") }.orEmpty()
            .sortedByDescending { it.lastModified() }
            .mapNotNull { f -> runCatching { id.racik.editor.model.Resep.dariJson(JSONObject(f.readText())) }.getOrNull() }

    fun bacaResep(ctx: Context, id: String): id.racik.editor.model.Resep? =
        File(folderResep(ctx), "$id.json").takeIf { it.exists() }
            ?.let { runCatching { id.racik.editor.model.Resep.dariJson(JSONObject(it.readText())) }.getOrNull() }

    fun simpanResep(ctx: Context, r: id.racik.editor.model.Resep) {
        File(folderResep(ctx), "${r.id}.json").writeText(r.keJson().toString())
    }

    fun hapusResep(ctx: Context, id: String) {
        File(folderResep(ctx), "$id.json").delete()
    }

    fun namaBaru(): String =
        "Proyek " + SimpleDateFormat("d MMM HH.mm", Locale("id", "ID")).format(Date())
}

/** Satu berkas di galeri HP. */
data class Media(
    val uri: Uri,
    val foto: Boolean,
    val mime: String,
    val durasiMs: Long,
    val album: String,
    val tanggal: Long,
)

object Galeri {
    fun muat(ctx: Context): List<Media> {
        val hasil = ArrayList<Media>()
        val cr = ctx.contentResolver
        val kolomVideo = arrayOf(
            MediaStore.Video.Media._ID, MediaStore.Video.Media.DURATION, MediaStore.Video.Media.MIME_TYPE,
            MediaStore.Video.Media.BUCKET_DISPLAY_NAME, MediaStore.Video.Media.DATE_ADDED,
        )
        runCatching {
            cr.query(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, kolomVideo, null, null,
                MediaStore.Video.Media.DATE_ADDED + " DESC")?.use { c ->
                while (c.moveToNext()) {
                    val id = c.getLong(0)
                    hasil += Media(
                        uri = ContentUris.withAppendedId(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, id),
                        foto = false,
                        mime = c.getString(2) ?: "video/mp4",
                        durasiMs = c.getLong(1),
                        album = c.getString(3) ?: "Lainnya",
                        tanggal = c.getLong(4),
                    )
                }
            }
        }
        val kolomFoto = arrayOf(
            MediaStore.Images.Media._ID, MediaStore.Images.Media.MIME_TYPE,
            MediaStore.Images.Media.BUCKET_DISPLAY_NAME, MediaStore.Images.Media.DATE_ADDED,
        )
        runCatching {
            cr.query(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, kolomFoto, null, null,
                MediaStore.Images.Media.DATE_ADDED + " DESC")?.use { c ->
                while (c.moveToNext()) {
                    val id = c.getLong(0)
                    hasil += Media(
                        uri = ContentUris.withAppendedId(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, id),
                        foto = true,
                        mime = c.getString(1) ?: "image/jpeg",
                        durasiMs = 0,
                        album = c.getString(2) ?: "Lainnya",
                        tanggal = c.getLong(3),
                    )
                }
            }
        }
        return hasil.sortedByDescending { it.tanggal }
    }

    fun namaBerkas(ctx: Context, uri: Uri): String = runCatching {
        ctx.contentResolver.query(uri, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) c.getString(0) else null
        }
    }.getOrNull()?.substringBeforeLast('.') ?: "video"

    /** Baca ukuran, rotasi dan durasi berkas, lalu jadikan klip. Dipanggil di thread latar. */
    fun keKlip(ctx: Context, uri: Uri): Klip? {
        val mime = ctx.contentResolver.getType(uri) ?: return null
        runCatching {
            ctx.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        return if (mime.startsWith("image/")) {
            val opsi = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }
            runCatching {
                ctx.contentResolver.openInputStream(uri)?.use { android.graphics.BitmapFactory.decodeStream(it, null, opsi) }
            }
            var w = opsi.outWidth
            var h = opsi.outHeight
            val putar = runCatching {
                ctx.contentResolver.openInputStream(uri)?.use {
                    androidx.exifinterface.media.ExifInterface(it).rotationDegrees
                } ?: 0
            }.getOrDefault(0)
            if (putar % 180 != 0) { val t = w; w = h; h = t }
            Klip(uri = uri.toString(), foto = true, mime = mime, durasiAsliMs = Klip.FOTO_BAWAAN_MS,
                mulaiMs = 0, akhirMs = Klip.FOTO_BAWAAN_MS, lebar = w, tinggi = h, nama = namaBerkas(ctx, uri))
        } else if (mime.startsWith("video/")) {
            val r = MediaMetadataRetriever()
            try {
                r.setDataSource(ctx, uri)
                val dur = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
                var w = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)?.toIntOrNull() ?: 0
                var h = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)?.toIntOrNull() ?: 0
                val rot = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION)?.toIntOrNull() ?: 0
                if (rot % 180 != 0) { val t = w; w = h; h = t }
                if (dur <= 0) return null
                Klip(uri = uri.toString(), foto = false, mime = mime, durasiAsliMs = dur,
                    mulaiMs = 0, akhirMs = dur, lebar = w, tinggi = h, nama = namaBerkas(ctx, uri))
            } catch (e: Exception) {
                null
            } finally {
                runCatching { r.release() }
            }
        } else null
    }
}
