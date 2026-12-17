package id.clipper.app;

import android.Manifest;
import android.app.Activity;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Layar utama Clipper. Tampilan dibangun lewat kode (tanpa XML) dengan kartu bersudut bulat. */
public class MainActivity extends Activity implements ClipperService.Pendengar {

    private static final int PILIH_VIDEO = 1;
    private static final String HASHTAG = "#yourdudh #yourdudhreaction #reaction #videolucungakak #fyp2026";
    private static final Pattern LINK = Pattern.compile("https?://\\S+");
    private static final Pattern PERSEN_AKHIR = Pattern.compile("\\s*\\d+%\\s*$");

    // warna
    private static final int LATAR = Color.parseColor("#0E0F13");
    private static final int KARTU = Color.parseColor("#181A20");
    private static final int ISIAN = Color.parseColor("#23262E");
    private static final int GARIS = Color.parseColor("#2E323C");
    private static final int AKSEN = Color.parseColor("#FFE14D");
    private static final int REDUP = Color.parseColor("#9AA0AB");
    private static final int SAMAR = Color.parseColor("#5E636E");
    private static final int MERAH = Color.parseColor("#FF6B6B");
    private static final int HIJAU = Color.parseColor("#5BD69A");

    private static final String[] LANGKAH = {"Unduh", "Cari meme", "Buat klip", "Simpan"};
    private static final int[] PILIHAN_JUMLAH = {0, 3, 5, 10};

    private EditText link;
    private TextView proses, pilih;
    private final List<TextView> chipJumlah = new ArrayList<>();
    private int jumlahDipilih = 0;

    private LinearLayout kartuKemajuan, kartuHasil;
    private final List<TextView> pilLangkah = new ArrayList<>();
    private TextView persen, status, judulHasil, isiHasil, tombolLog, log, sudahMasuk;
    private ProgressBar bar;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        getWindow().setStatusBarColor(LATAR);
        getWindow().setNavigationBarColor(LATAR);
        bangunTampilan();
        mintaIzin();
        ambilDariBagikan(getIntent());
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        ambilDariBagikan(intent);
    }

    private void ambilDariBagikan(Intent i) {
        if (i != null && Intent.ACTION_SEND.equals(i.getAction())) {
            String u = cariLink(i.getStringExtra(Intent.EXTRA_TEXT));
            if (u != null) link.setText(u);
        }
    }

    private static String cariLink(String t) {
        if (t == null) return null;
        Matcher m = LINK.matcher(t);
        return m.find() ? m.group() : null;
    }

    // ---------- tampilan ----------

    private void bangunTampilan() {
        LinearLayout akar = new LinearLayout(this);
        akar.setOrientation(LinearLayout.VERTICAL);
        akar.setPadding(dp(18), dp(22), dp(18), dp(28));

        // kepala: ikon + nama
        LinearLayout kepala = baris();
        kepala.setGravity(Gravity.CENTER_VERTICAL);
        ImageView ikon = new ImageView(this);
        ikon.setImageResource(R.drawable.ic_clipper);
        ikon.setBackground(bulat(Color.parseColor("#101114"), 14, GARIS));
        ikon.setClipToOutline(true);
        kepala.addView(ikon, new LinearLayout.LayoutParams(dp(48), dp(48)));
        LinearLayout nama = kolom();
        nama.setPadding(dp(14), 0, 0, 0);
        nama.addView(teks("Clipper", 26, true, Color.WHITE));
        nama.addView(teks("Klip reaksi otomatis dari YouTube", 13, false, REDUP));
        kepala.addView(nama);
        akar.addView(kepala);

        // kartu sumber
        LinearLayout sumber = kartu();
        sumber.addView(label("LINK YOUTUBE"));
        LinearLayout barisLink = baris();
        barisLink.setGravity(Gravity.CENTER_VERTICAL);
        link = new EditText(this);
        link.setHint("youtu.be/…");
        link.setSingleLine(true);
        link.setInputType(InputType.TYPE_TEXT_VARIATION_URI);
        link.setTextColor(Color.WHITE);
        link.setHintTextColor(SAMAR);
        link.setTextSize(15);
        link.setBackground(bulat(ISIAN, 14, 0));
        link.setPadding(dp(14), dp(14), dp(14), dp(14));
        barisLink.addView(link, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        TextView tempel = chip("Tempel", false);
        tempel.setPadding(dp(16), dp(14), dp(16), dp(14));
        tempel.setOnClickListener(v -> tempelLink());
        LinearLayout.LayoutParams lt = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        lt.leftMargin = dp(8);
        barisLink.addView(tempel, lt);
        sumber.addView(barisLink, jarak(dp(8)));

        sumber.addView(label("JUMLAH KLIP"), jarak(dp(18)));
        LinearLayout barisJumlah = baris();
        for (int n : PILIHAN_JUMLAH) {
            TextView c = chip(n == 0 ? "Semua" : String.valueOf(n), false);
            c.setOnClickListener(v -> pilihJumlah(n));
            LinearLayout.LayoutParams lc = new LinearLayout.LayoutParams(0, dp(44), 1f);
            if (!chipJumlah.isEmpty()) lc.leftMargin = dp(8);
            barisJumlah.addView(c, lc);
            chipJumlah.add(c);
        }
        sumber.addView(barisJumlah, jarak(dp(8)));
        TextView ketJumlah = teks("Semua = setiap meme di video dijadikan klip.", 12, false, SAMAR);
        sumber.addView(ketJumlah, jarak(dp(6)));

        proses = tombolUtama("Buat klip");
        proses.setOnClickListener(v -> mulaiDariLink());
        sumber.addView(proses, jarakTinggi(dp(20), dp(56)));

        pilih = tombolGaris("Pilih video dari galeri");
        pilih.setOnClickListener(v -> {
            Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
            i.addCategory(Intent.CATEGORY_OPENABLE);
            i.setType("video/*");
            startActivityForResult(i, PILIH_VIDEO);
        });
        sumber.addView(pilih, jarakTinggi(dp(10), dp(50)));
        akar.addView(sumber, jarak(dp(22)));

        // kartu kemajuan
        kartuKemajuan = kartu();
        LinearLayout barisLangkah = baris();
        for (int i = 0; i < LANGKAH.length; i++) {
            TextView p = chip(LANGKAH[i], false);
            p.setTextSize(12);
            p.setPadding(dp(4), dp(8), dp(4), dp(8));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            if (i > 0) lp.leftMargin = dp(6);
            barisLangkah.addView(p, lp);
            pilLangkah.add(p);
        }
        kartuKemajuan.addView(barisLangkah);
        persen = teks("", 40, true, Color.WHITE);
        kartuKemajuan.addView(persen, jarak(dp(16)));
        status = teks("", 15, false, REDUP);
        kartuKemajuan.addView(status, jarak(dp(2)));
        bar = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        bar.setMax(100);
        bar.setProgressTintList(ColorStateList.valueOf(AKSEN));
        bar.setIndeterminateTintList(ColorStateList.valueOf(AKSEN));
        bar.setProgressBackgroundTintList(ColorStateList.valueOf(GARIS));
        kartuKemajuan.addView(bar, jarakTinggi(dp(14), dp(10)));
        sudahMasuk = teks("", 14, true, HIJAU);
        sudahMasuk.setBackground(bulat(Color.parseColor("#1F2A24"), 14, 0));
        sudahMasuk.setPadding(dp(14), dp(12), dp(14), dp(12));
        sudahMasuk.setOnClickListener(v -> bukaKlip(true));
        sudahMasuk.setVisibility(View.GONE);
        kartuKemajuan.addView(sudahMasuk, jarak(dp(14)));
        TextView ket = teks("Boleh pindah ke aplikasi lain, prosesnya tetap jalan di notifikasi.", 12, false, SAMAR);
        kartuKemajuan.addView(ket, jarak(dp(10)));
        akar.addView(kartuKemajuan, jarak(dp(14)));

        // kartu hasil
        kartuHasil = kartu();
        judulHasil = teks("", 20, true, Color.WHITE);
        kartuHasil.addView(judulHasil);
        isiHasil = teks("", 14, false, REDUP);
        kartuHasil.addView(isiHasil, jarak(dp(4)));
        TextView bagikan = tombolUtama("Bagikan ke TikTok");
        bagikan.setOnClickListener(v -> bagikanKlip());
        kartuHasil.addView(bagikan, jarakTinggi(dp(16), dp(54)));
        LinearLayout barisHasil = baris();
        TextView buka = tombolGaris("Buka klip");
        buka.setOnClickListener(v -> bukaKlip(false));
        barisHasil.addView(buka, new LinearLayout.LayoutParams(0, dp(48), 1f));
        TextView salin = tombolGaris("Salin hashtag");
        salin.setOnClickListener(v -> {
            getSystemService(ClipboardManager.class).setPrimaryClip(ClipData.newPlainText("hashtag", HASHTAG));
            Toast.makeText(this, "Hashtag disalin.", Toast.LENGTH_SHORT).show();
        });
        LinearLayout.LayoutParams ls = new LinearLayout.LayoutParams(0, dp(48), 1f);
        ls.leftMargin = dp(8);
        barisHasil.addView(salin, ls);
        kartuHasil.addView(barisHasil, jarak(dp(8)));
        akar.addView(kartuHasil, jarak(dp(14)));

        // log (tersembunyi)
        tombolLog = teks("Lihat log  ▾", 13, false, SAMAR);
        tombolLog.setPadding(dp(4), dp(10), dp(4), dp(10));
        tombolLog.setOnClickListener(v -> {
            boolean tampil = log.getVisibility() != View.VISIBLE;
            log.setVisibility(tampil ? View.VISIBLE : View.GONE);
            tombolLog.setText(tampil ? "Sembunyikan log  ▴" : "Lihat log  ▾");
        });
        akar.addView(tombolLog, jarak(dp(14)));
        log = teks("", 11, false, Color.parseColor("#7C808A"));
        log.setTypeface(Typeface.MONOSPACE);
        log.setTextIsSelectable(true);
        log.setBackground(bulat(Color.parseColor("#14161B"), 14, 0));
        log.setPadding(dp(12), dp(12), dp(12), dp(12));
        log.setVisibility(View.GONE);
        akar.addView(log, jarak(dp(4)));

        ScrollView sv = new ScrollView(this);
        sv.setFillViewport(true);
        sv.setBackgroundColor(LATAR);
        sv.addView(akar);
        setContentView(sv);
        pilihJumlah(0);
    }

    private int dp(int v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }

    private GradientDrawable bulat(int warna, int sudut, int garis) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(warna);
        g.setCornerRadius(dp(sudut));
        if (garis != 0) g.setStroke(dp(1), garis);
        return g;
    }

    private LinearLayout baris() {
        LinearLayout l = new LinearLayout(this);
        l.setOrientation(LinearLayout.HORIZONTAL);
        return l;
    }

    private LinearLayout kolom() {
        LinearLayout l = new LinearLayout(this);
        l.setOrientation(LinearLayout.VERTICAL);
        return l;
    }

    private LinearLayout kartu() {
        LinearLayout k = kolom();
        k.setBackground(bulat(KARTU, 22, 0));
        k.setPadding(dp(16), dp(18), dp(16), dp(18));
        return k;
    }

    private TextView teks(String s, int sp, boolean tebal, int warna) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(sp);
        t.setTextColor(warna);
        if (tebal) t.setTypeface(Typeface.create("sans-serif", Typeface.BOLD));
        return t;
    }

    private TextView label(String s) {
        TextView t = teks(s, 11, true, SAMAR);
        t.setLetterSpacing(0.12f);
        return t;
    }

    private TextView chip(String s, boolean aktif) {
        TextView c = teks(s, 14, true, aktif ? Color.BLACK : Color.WHITE);
        c.setGravity(Gravity.CENTER);
        c.setBackground(bulat(aktif ? AKSEN : ISIAN, 14, 0));
        return c;
    }

    private TextView tombolUtama(String s) {
        TextView b = teks(s, 17, true, Color.BLACK);
        b.setGravity(Gravity.CENTER);
        b.setBackground(bulat(AKSEN, 18, 0));
        return b;
    }

    private TextView tombolGaris(String s) {
        TextView b = teks(s, 15, true, Color.WHITE);
        b.setGravity(Gravity.CENTER);
        b.setBackground(bulat(Color.TRANSPARENT, 16, GARIS));
        return b;
    }

    private LinearLayout.LayoutParams jarak(int atas) {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        p.topMargin = atas;
        return p;
    }

    private LinearLayout.LayoutParams jarakTinggi(int atas, int tinggi) {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, tinggi);
        p.topMargin = atas;
        return p;
    }

    // ---------- aksi ----------

    private void tempelLink() {
        ClipboardManager cm = getSystemService(ClipboardManager.class);
        ClipData cd = cm.getPrimaryClip();
        String u = cd != null && cd.getItemCount() > 0
                ? cariLink(String.valueOf(cd.getItemAt(0).coerceToText(this))) : null;
        if (u != null) link.setText(u);
        else Toast.makeText(this, "Tidak ada link di clipboard.", Toast.LENGTH_SHORT).show();
    }

    private void pilihJumlah(int n) {
        jumlahDipilih = n;
        for (int i = 0; i < chipJumlah.size(); i++) {
            boolean a = PILIHAN_JUMLAH[i] == n;
            TextView c = chipJumlah.get(i);
            c.setTextColor(a ? Color.BLACK : Color.WHITE);
            c.setBackground(bulat(a ? AKSEN : ISIAN, 14, 0));
        }
    }

    private void mulaiDariLink() {
        String u = cariLink(link.getText().toString());
        if (u == null) {
            Toast.makeText(this, "Tempel link YouTube dulu.", Toast.LENGTH_SHORT).show();
            return;
        }
        mulai(new Intent(this, ClipperService.class)
                .putExtra(ClipperService.EKSTRA_LINK, u)
                .putExtra(ClipperService.EKSTRA_JUMLAH, jumlahDipilih));
    }

    @Override
    protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (req == PILIH_VIDEO && res == RESULT_OK && data != null && data.getData() != null) {
            mulai(new Intent(this, ClipperService.class)
                    .setData(data.getData())
                    .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    .putExtra(ClipperService.EKSTRA_JUMLAH, jumlahDipilih));
        }
    }

    private void mulai(Intent i) {
        if (ClipperService.jalan) {
            Toast.makeText(this, "Masih memproses video sebelumnya.", Toast.LENGTH_SHORT).show();
            return;
        }
        startForegroundService(i);
        ClipperService.status = "Memulai…";
        ClipperService.persen = -1;
        ClipperService.klip = new ArrayList<>();
        berubah();
        kartuKemajuan.setVisibility(View.VISIBLE);
    }

    private List<Uri> klipTersimpan() {
        List<Uri> k = ClipperService.klip;
        if (k == null || k.isEmpty() || !"content".equals(k.get(0).getScheme())) return null;
        return k;
    }

    private void bagikanKlip() {
        List<Uri> k = klipTersimpan();
        if (k == null) return;
        Intent i = new Intent(k.size() == 1 ? Intent.ACTION_SEND : Intent.ACTION_SEND_MULTIPLE);
        i.setType("video/mp4");
        if (k.size() == 1) i.putExtra(Intent.EXTRA_STREAM, k.get(0));
        else i.putParcelableArrayListExtra(Intent.EXTRA_STREAM, new ArrayList<Uri>(k));
        i.putExtra(Intent.EXTRA_TEXT, HASHTAG);
        i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        startActivity(Intent.createChooser(i, "Bagikan klip"));
    }

    private void bukaKlip(boolean terbaru) {
        List<Uri> k = klipTersimpan();
        if (k == null) return;
        Intent i = new Intent(Intent.ACTION_VIEW).setDataAndType(k.get(terbaru ? k.size() - 1 : 0), "video/mp4")
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        try {
            startActivity(i);
        } catch (Exception e) {
            Toast.makeText(this, "Buka galeri, folder Movies/Clipper.", Toast.LENGTH_LONG).show();
        }
    }

    private void mintaIzin() {
        List<String> perlu = new ArrayList<>();
        if (Build.VERSION.SDK_INT >= 33
                && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            perlu.add(Manifest.permission.POST_NOTIFICATIONS);
        }
        if (Build.VERSION.SDK_INT <= 28
                && checkSelfPermission(Manifest.permission.WRITE_EXTERNAL_STORAGE) != PackageManager.PERMISSION_GRANTED) {
            perlu.add(Manifest.permission.WRITE_EXTERNAL_STORAGE);
        }
        if (!perlu.isEmpty()) requestPermissions(perlu.toArray(new String[0]), 2);
    }

    @Override
    protected void onResume() {
        super.onResume();
        ClipperService.pendengar = this;
        berubah();
    }

    @Override
    protected void onPause() {
        ClipperService.pendengar = null;
        super.onPause();
    }

    /** Langkah yang sedang berjalan (0..3) dibaca dari teks status layanan. */
    private static int langkahDari(String s) {
        if (s.startsWith("Menyimpan")) return 3;
        if (s.startsWith("Membuat klip")) return 2;
        if (s.startsWith("Mencari") || s.startsWith("Menyiapkan mesin")) return 1;
        return 0;
    }

    @Override
    public void berubah() {
        boolean j = ClipperService.jalan;
        String s = ClipperService.status == null ? "" : ClipperService.status;
        int p = ClipperService.persen;
        boolean gagal = s.startsWith("Gagal");
        boolean selesai = s.startsWith("Selesai");

        proses.setEnabled(!j);
        pilih.setEnabled(!j);
        proses.setAlpha(j ? 0.4f : 1f);
        pilih.setAlpha(j ? 0.4f : 1f);
        proses.setText(j ? "Sedang memproses…" : "Buat klip");

        boolean tampilKemajuan = j || gagal || s.equals("Memulai…");
        kartuKemajuan.setVisibility(tampilKemajuan ? View.VISIBLE : View.GONE);
        if (tampilKemajuan) {
            int l = gagal ? -1 : langkahDari(s);
            for (int i = 0; i < pilLangkah.size(); i++) {
                TextView t = pilLangkah.get(i);
                boolean aktif = i == l, lewat = l > i;
                t.setText(lewat ? "✓ " + LANGKAH[i] : LANGKAH[i]);
                t.setTextColor(aktif ? Color.BLACK : lewat ? AKSEN : SAMAR);
                t.setBackground(bulat(aktif ? AKSEN : ISIAN, 12, 0));
            }
            String bersih = PERSEN_AKHIR.matcher(s).replaceAll("").replace("…", "").trim();
            persen.setVisibility(gagal ? View.GONE : View.VISIBLE);
            persen.setText(p >= 0 ? p + "%" : "…");
            status.setText(gagal ? s : bersih);
            status.setTextColor(gagal ? MERAH : REDUP);
            bar.setVisibility(gagal ? View.GONE : View.VISIBLE);
            List<Uri> sudah = klipTersimpan();
            sudahMasuk.setVisibility(sudah != null ? View.VISIBLE : View.GONE);
            if (sudah != null) {
                sudahMasuk.setText("✓ " + sudah.size() + " klip sudah masuk galeri  ·  Lihat yang terbaru");
            }
            bar.setIndeterminate(p < 0);
            if (p >= 0) bar.setProgress(p);
        }

        List<Uri> k = klipTersimpan();
        boolean adaHasil = !j && selesai;
        kartuHasil.setVisibility(adaHasil ? View.VISIBLE : View.GONE);
        if (adaHasil) {
            if (k != null) {
                judulHasil.setText(k.size() + " klip siap");
                judulHasil.setTextColor(HIJAU);
                isiHasil.setText("Tersimpan di galeri, folder Movies/Clipper.");
            } else {
                judulHasil.setText("Tidak ada klip");
                judulHasil.setTextColor(Color.WHITE);
                isiHasil.setText(s);
            }
            for (int i = 2; i < kartuHasil.getChildCount(); i++) {
                kartuHasil.getChildAt(i).setVisibility(k != null ? View.VISIBLE : View.GONE);
            }
        }
        log.setText(ClipperService.log());
    }
}
