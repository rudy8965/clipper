package id.clipper.app;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.ContentResolver;
import android.content.ContentValues;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.ServiceInfo;
import android.media.MediaScannerConnection;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.PowerManager;
import android.provider.MediaStore;

import com.chaquo.python.PyObject;
import com.chaquo.python.Python;
import com.chaquo.python.android.AndroidPlatform;
import com.yausername.ffmpeg.FFmpeg;
import com.yausername.youtubedl_android.YoutubeDL;
import com.yausername.youtubedl_android.YoutubeDLRequest;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Date;
import java.util.List;
import java.util.Locale;

import kotlin.Unit;

/** Mengerjakan semuanya di latar depan (dengan notifikasi), supaya tidak dimatikan saat HP dipakai aplikasi lain. */
public class ClipperService extends Service {

    public interface Pendengar {
        void berubah();
    }

    static final String EKSTRA_LINK = "link";
    static final String EKSTRA_JUMLAH = "jumlah";
    private static final String KANAL = "clipper";
    private static final int NOTIF_KERJA = 1;
    private static final int NOTIF_SELESAI = 2;

    static volatile Pendengar pendengar;
    static volatile boolean jalan = false;
    static volatile String status = "Tempel link YouTube, lalu tekan Proses.";
    static volatile int persen = -1;
    static volatile List<Uri> klip = new ArrayList<>();
    private static final StringBuilder LOG = new StringBuilder();
    private static final Handler UTAMA = new Handler(Looper.getMainLooper());

    private PowerManager.WakeLock kunci;
    private String cap = "";
    private final java.util.Set<String> sudahDisimpan = new java.util.HashSet<>();
    static volatile ClipperService aktif;

    static synchronized String log() {
        return LOG.toString();
    }

    static synchronized void tulis(String s) {
        LOG.append(s).append('\n');
        if (LOG.length() > 20000) LOG.delete(0, LOG.length() - 15000);
        kabari();
    }

    private static void kabari() {
        UTAMA.post(() -> {
            Pendengar p = pendengar;
            if (p != null) p.berubah();
        });
    }

    private void setStatus(String s, int pr) {
        status = s;
        persen = pr;
        NotificationManager nm = getSystemService(NotificationManager.class);
        nm.notify(NOTIF_KERJA, notif(s, pr, true));
        kabari();
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        if (intent == null || jalan) return START_NOT_STICKY;
        jalan = true;
        aktif = this;
        klip = new ArrayList<>();
        synchronized (ClipperService.class) {
            LOG.setLength(0);
        }
        buatKanal();
        Notification n = notif("Menyiapkan…", -1, true);
        if (Build.VERSION.SDK_INT >= 29) {
            startForeground(NOTIF_KERJA, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC);
        } else {
            startForeground(NOTIF_KERJA, n);
        }
        PowerManager pm = getSystemService(PowerManager.class);
        kunci = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "clipper:kerja");
        kunci.acquire(3 * 60 * 60 * 1000L);
        final String link = intent.getStringExtra(EKSTRA_LINK);
        final Uri berkas = intent.getData();
        final int jumlah = intent.getIntExtra(EKSTRA_JUMLAH, 0);
        new Thread(() -> kerja(link, berkas, jumlah), "clipper").start();
        return START_NOT_STICKY;
    }

    private void kerja(String link, Uri berkas, int jumlah) {
        String akhir;
        try {
            akhir = proses(link, berkas, jumlah);
        } catch (Throwable e) {
            tulis(android.util.Log.getStackTraceString(e));
            String pesan = e.getMessage() == null ? e.toString() : e.getMessage();
            if (pesan.length() > 600) pesan = pesan.substring(pesan.length() - 600);
            akhir = "Gagal: " + pesan.trim();
        }
        aktif = null;
        status = akhir;
        persen = -1;
        jalan = false;
        if (kunci != null && kunci.isHeld()) kunci.release();
        stopForeground(STOP_FOREGROUND_REMOVE);
        getSystemService(NotificationManager.class).notify(NOTIF_SELESAI, notif(akhir, -1, false));
        kabari();
        stopSelf();
    }

    private String proses(String link, Uri berkas, int jumlah) throws Exception {
        Context ctx = getApplicationContext();
        File unduhan = bersihkan(new File(getCacheDir(), "unduhan"));
        File kerja = bersihkan(new File(getCacheDir(), "kerja"));
        File hasil = bersihkan(new File(getCacheDir(), "hasil"));
        cap = new SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(new Date());
        synchronized (this) {
            sudahDisimpan.clear();
        }

        setStatus("Menyiapkan mesin (pertama kali agak lama)…", -1);
        YoutubeDL.getInstance().init(ctx);
        FFmpeg.getInstance().init(ctx);

        File video;
        if (link != null) {
            perbaruiYtDlp(ctx);
            setStatus("Mengunduh video…", 0);
            YoutubeDLRequest r = new YoutubeDLRequest(link);
            // 1080p, utamakan H.264 (avc1) yang ringan diurai HP, lalu VP9, baru format lain
            r.addOption("-f", "bv*[height<=1080][vcodec^=avc1]+ba[ext=m4a]/bv*[height<=1080][vcodec^=vp9]+ba"
                    + "/bv*[height<=1080]+ba/b[height<=1080]/b");
            r.addOption("--merge-output-format", "mp4");
            r.addOption("--no-playlist");
            r.addOption("-o", unduhan.getAbsolutePath() + "/sumber.%(ext)s");
            tulis("Mengunduh " + link);
            YoutubeDL.getInstance().execute(r, "unduh", (p, eta, baris) -> {
                int pr = Math.max(0, Math.min(100, Math.round(p)));
                setStatus("Mengunduh video… " + pr + "%", pr);
                return Unit.INSTANCE;
            });
            video = terbesar(unduhan);
            if (video == null) throw new Exception("Video tidak ditemukan sesudah diunduh.");
        } else {
            setStatus("Menyalin video dari HP…", -1);
            video = new File(unduhan, "sumber.mp4");
            try (InputStream in = getContentResolver().openInputStream(berkas);
                 OutputStream out = new FileOutputStream(video)) {
                salin(in, out);
            }
        }
        tulis("Video: " + video.getName() + " (" + (video.length() / (1024 * 1024)) + " MB)");

        setStatus("Mencari meme dan reaksi…", -1);
        if (!Python.isStarted()) Python.start(new AndroidPlatform(ctx));
        String ffmpeg = new File(getApplicationInfo().nativeLibraryDir, "libffmpeg.so").getAbsolutePath();
        File paket = new File(getNoBackupFilesDir(), "youtubedl-android/packages");
        String ld = new File(paket, "python/usr/lib").getAbsolutePath() + ":" + new File(paket, "ffmpeg/usr/lib").getAbsolutePath();
        PyObject modul = Python.getInstance().getModule("android_clipper");
        String galat = modul.callAttr("jalankan", video.getAbsolutePath(), hasil.getAbsolutePath(),
                kerja.getAbsolutePath(), jumlah, ffmpeg, ld, new Penulis()).toString();
        if (!galat.isEmpty()) throw new Exception(galat);

        // klip biasanya sudah masuk galeri satu per satu saat jadi; simpan yang tersisa
        File[] mp4 = hasil.listFiles((d, n) -> n.endsWith(".mp4"));
        if (mp4 != null && mp4.length > 0) {
            Arrays.sort(mp4);
            setStatus("Menyimpan ke galeri…", -1);
            for (File f : mp4) simpanSatu(f);
        }
        bersihkan(unduhan);
        bersihkan(kerja);
        bersihkan(hasil);
        int n = klip.size();
        if (n == 0) return "Selesai, tapi tidak ada meme yang ditemukan di video ini.";
        return "Selesai: " + n + " klip tersimpan di galeri (folder Movies/Clipper).";
    }

    /** Simpan satu klip ke galeri begitu jadi, supaya bisa dilihat sebelum semua selesai. */
    synchronized void simpanSatu(File f) throws Exception {
        if (!f.exists() || sudahDisimpan.contains(f.getName())) return;
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("(\\d+)\\.mp4$").matcher(f.getName());
        String no = m.find() ? String.valueOf(Integer.parseInt(m.group(1))) : String.valueOf(klip.size() + 1);
        Uri u = simpanKeGaleri(f, "clipper_" + cap + "_" + no + ".mp4");
        sudahDisimpan.add(f.getName());
        List<Uri> baru = new ArrayList<>(klip);
        baru.add(u);
        klip = baru;
        //noinspection ResultOfMethodCallIgnored
        f.delete();
        kabari();
    }

    /** Dipanggil dari Python untuk setiap baris tulisan mesin. */
    public static class Penulis {
        public void baris(String s) {
            if (s.startsWith("KLIP_JADI ")) {  // satu klip selesai dirender: langsung ke galeri
                ClipperService sv = aktif;
                if (sv != null) {
                    try {
                        sv.simpanSatu(new File(s.substring(10).trim()));
                    } catch (Exception e) {
                        tulis("Gagal menyimpan klip: " + e.getMessage());
                    }
                }
                return;
            }
            if (s.startsWith("PROGRES ")) {  // "PROGRES <persen> <teks>" dari mesin
                String[] b = s.split(" ", 3);
                try {
                    int pr = Math.max(0, Math.min(100, Integer.parseInt(b[1].trim())));
                    String teks = b.length > 2 ? b[2] : "Memproses";
                    ClipperService sv = aktif;
                    if (sv != null) sv.setStatus(teks + "… " + pr + "%", pr);
                    else { status = teks + "… " + pr + "%"; persen = pr; kabari(); }
                } catch (NumberFormatException ignored) {
                }
                return;
            }
            tulis(s);
        }
    }

    private void perbaruiYtDlp(Context ctx) {
        SharedPreferences sp = getSharedPreferences("clipper", MODE_PRIVATE);
        long kemarin = System.currentTimeMillis() - 12L * 60 * 60 * 1000;
        if (sp.getLong("cek_ytdlp", 0) > kemarin) return;
        setStatus("Memeriksa pembaruan pengunduh YouTube…", -1);
        try {
            YoutubeDL.UpdateStatus st = YoutubeDL.getInstance().updateYoutubeDL(ctx, YoutubeDL.UpdateChannel._STABLE);
            tulis("Pengunduh: " + st + " (" + YoutubeDL.getInstance().versionName(ctx) + ")");
            sp.edit().putLong("cek_ytdlp", System.currentTimeMillis()).apply();
        } catch (Exception e) {
            tulis("Pembaruan pengunduh dilewati: " + e.getMessage());
        }
    }

    private Uri simpanKeGaleri(File f, String nama) throws Exception {
        if (Build.VERSION.SDK_INT >= 29) {
            ContentResolver cr = getContentResolver();
            ContentValues v = new ContentValues();
            v.put(MediaStore.Video.Media.DISPLAY_NAME, nama);
            v.put(MediaStore.Video.Media.MIME_TYPE, "video/mp4");
            v.put(MediaStore.Video.Media.RELATIVE_PATH, Environment.DIRECTORY_MOVIES + "/Clipper");
            v.put(MediaStore.Video.Media.IS_PENDING, 1);
            Uri uri = cr.insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, v);
            if (uri == null) throw new Exception("Galeri menolak menyimpan " + nama);
            try (InputStream in = new FileInputStream(f); OutputStream out = cr.openOutputStream(uri)) {
                salin(in, out);
            }
            v.clear();
            v.put(MediaStore.Video.Media.IS_PENDING, 0);
            cr.update(uri, v, null, null);
            return uri;
        }
        File dir = new File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MOVIES), "Clipper");
        if (!dir.exists() && !dir.mkdirs()) throw new Exception("Folder galeri tidak bisa dibuat.");
        File tujuan = new File(dir, nama);
        try (InputStream in = new FileInputStream(f); OutputStream out = new FileOutputStream(tujuan)) {
            salin(in, out);
        }
        MediaScannerConnection.scanFile(this, new String[]{tujuan.getAbsolutePath()}, new String[]{"video/mp4"}, null);
        return Uri.fromFile(tujuan);
    }

    private static void salin(InputStream in, OutputStream out) throws Exception {
        if (in == null || out == null) throw new Exception("Berkas tidak bisa dibuka.");
        byte[] b = new byte[1 << 16];
        int n;
        while ((n = in.read(b)) > 0) out.write(b, 0, n);
    }

    private static File terbesar(File dir) {
        File[] f = dir.listFiles((d, n) -> !n.endsWith(".part") && !n.endsWith(".ytdl"));
        File best = null;
        if (f != null) for (File x : f) if (best == null || x.length() > best.length()) best = x;
        return best;
    }

    private static File bersihkan(File dir) {
        File[] f = dir.listFiles();
        if (f != null) for (File x : f) hapus(x);
        dir.mkdirs();
        return dir;
    }

    private static void hapus(File f) {
        File[] isi = f.listFiles();
        if (isi != null) for (File x : isi) hapus(x);
        //noinspection ResultOfMethodCallIgnored
        f.delete();
    }

    private void buatKanal() {
        NotificationChannel k = new NotificationChannel(KANAL, "Proses clipper", NotificationManager.IMPORTANCE_LOW);
        getSystemService(NotificationManager.class).createNotificationChannel(k);
    }

    private Notification notif(String teks, int pr, boolean berjalan) {
        Intent buka = new Intent(this, MainActivity.class).setFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP);
        PendingIntent pi = PendingIntent.getActivity(this, 0, buka, PendingIntent.FLAG_IMMUTABLE);
        Notification.Builder b = new Notification.Builder(this, KANAL)
                .setSmallIcon(R.drawable.ic_notif)
                .setContentTitle("Clipper")
                .setContentText(teks)
                .setContentIntent(pi)
                .setOnlyAlertOnce(true)
                .setOngoing(berjalan)
                .setAutoCancel(!berjalan);
        if (berjalan) b.setProgress(100, Math.max(pr, 0), pr < 0);
        return b.build();
    }
}
