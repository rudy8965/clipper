package id.racik.editor

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import id.racik.editor.media.KeadaanMassal
import id.racik.editor.media.PemrosesMassal

/** Layanan latar supaya edit massal tetap jalan saat aplikasi ditinggal atau layar mati. */
class LayananMassal : Service() {
    private var kunci: PowerManager.WakeLock? = null
    private var jalan = false
    private var terakhir = 0L

    override fun onBind(intent: android.content.Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        buatSaluran()
        ServiceCompat.startForeground(
            this, ID, notifikasi("Menyiapkan edit massal", null, 0, 0),
            if (Build.VERSION.SDK_INT >= 29) ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC else 0,
        )
        if (!jalan) {
            jalan = true
            kunci = (getSystemService(POWER_SERVICE) as PowerManager)
                .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "racik:massal").apply { acquire(6 * 60 * 60 * 1000L) }
            PemrosesMassal.jalankan(applicationContext, onProgres = { perbarui(it) }, onBerhenti = { berhenti() })
        }
        return START_NOT_STICKY
    }

    private fun perbarui(k: KeadaanMassal) {
        val sekarang = System.currentTimeMillis()
        if (sekarang - terakhir < 1000) return
        terakhir = sekarang
        val total = k.tugas.size
        val n = k.selesai + k.gagal
        val sisaMenit = if (k.rataMs > 0) (k.rataMs * k.sisa / 60000).toInt() + 1 else null
        val teks = if (sisaMenit != null) "Sisa kira-kira $sisaMenit menit" else "Sedang memproses"
        getSystemService(NotificationManager::class.java)
            .notify(ID, notifikasi("Edit massal $n dari $total", teks, n, total))
    }

    private fun berhenti() {
        if (!jalan) return
        jalan = false
        runCatching { kunci?.release() }
        kunci = null
        val k = PemrosesMassal.keadaan.value
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        if (k != null && !k.dijeda) {
            val judul = if (k.dibatalkan) "Edit massal dibatalkan" else "Edit massal selesai"
            val isi = "${k.selesai} video tersimpan di Movies/${k.folder}" + if (k.gagal > 0) ", ${k.gagal} gagal" else ""
            getSystemService(NotificationManager::class.java)
                .notify(ID + 1, notifikasi(judul, isi, 0, 0, selesai = true))
        }
        stopSelf()
    }

    override fun onDestroy() {
        runCatching { kunci?.release() }
        super.onDestroy()
    }

    private fun buatSaluran() {
        if (Build.VERSION.SDK_INT >= 26) {
            val nm = getSystemService(NotificationManager::class.java)
            nm.createNotificationChannel(
                NotificationChannel(SALURAN, "Edit massal", NotificationManager.IMPORTANCE_LOW)
            )
        }
    }

    private fun notifikasi(judul: String, isi: String?, n: Int, total: Int, selesai: Boolean = false): Notification {
        val buka = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        return NotificationCompat.Builder(this, SALURAN)
            .setSmallIcon(R.drawable.ic_notif)
            .setContentTitle(judul)
            .setContentText(isi)
            .setContentIntent(buka)
            .setOnlyAlertOnce(true)
            .setOngoing(!selesai)
            .setAutoCancel(selesai)
            .apply { if (total > 0) setProgress(total, n, false) }
            .build()
    }

    companion object {
        private const val ID = 7301
        private const val SALURAN = "massal"
    }
}
