package id.clipper.app;

import android.Manifest;
import android.app.Activity;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.graphics.Typeface;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public class MainActivity extends Activity implements ClipperService.Pendengar {

    private static final int PILIH_VIDEO = 1;
    private static final String HASHTAG = "#yourdudh #yourdudhreaction #reaction #videolucungakak #fyp2026";
    private static final Pattern LINK = Pattern.compile("https?://\\S+");

    private EditText link, jumlah;
    private Button proses, pilih, bagikan;
    private ProgressBar bar;
    private TextView status, log;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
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
            String t = i.getStringExtra(Intent.EXTRA_TEXT);
            String u = cariLink(t);
            if (u != null) link.setText(u);
        }
    }

    private static String cariLink(String t) {
        if (t == null) return null;
        Matcher m = LINK.matcher(t);
        return m.find() ? m.group() : null;
    }

    private int dp(int v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }

    private void bangunTampilan() {
        LinearLayout akar = new LinearLayout(this);
        akar.setOrientation(LinearLayout.VERTICAL);
        akar.setPadding(dp(20), dp(28), dp(20), dp(20));
        akar.setBackgroundColor(Color.parseColor("#101114"));

        TextView judul = teks("Clipper", 28, true);
        akar.addView(judul);
        TextView sub = teks("Video YouTube jadi klip TikTok: kamera reaksi di atas, meme di bawah, ditutup close-up wajah.", 14, false);
        sub.setTextColor(Color.parseColor("#A0A4AE"));
        akar.addView(sub);

        link = new EditText(this);
        link.setHint("Tempel link YouTube di sini");
        link.setSingleLine(true);
        link.setInputType(InputType.TYPE_TEXT_VARIATION_URI);
        gayakanIsian(link);
        akar.addView(link, isi(dp(16)));

        Button tempel = tombol("Tempel dari clipboard", false);
        tempel.setOnClickListener(v -> {
            ClipboardManager cm = getSystemService(ClipboardManager.class);
            ClipData cd = cm.getPrimaryClip();
            String u = cd != null && cd.getItemCount() > 0 ? cariLink(String.valueOf(cd.getItemAt(0).coerceToText(this))) : null;
            if (u != null) link.setText(u);
            else Toast.makeText(this, "Tidak ada link di clipboard.", Toast.LENGTH_SHORT).show();
        });
        akar.addView(tempel, isi(dp(8)));

        TextView labelJumlah = teks("Jumlah klip (0 = semua meme)", 14, false);
        labelJumlah.setTextColor(Color.parseColor("#A0A4AE"));
        akar.addView(labelJumlah, isi(dp(16)));
        jumlah = new EditText(this);
        jumlah.setText("0");
        jumlah.setInputType(InputType.TYPE_CLASS_NUMBER);
        gayakanIsian(jumlah);
        akar.addView(jumlah, isi(dp(4)));

        proses = tombol("Proses dari link", true);
        proses.setOnClickListener(v -> mulaiDariLink());
        akar.addView(proses, isi(dp(16)));

        pilih = tombol("Pilih video dari HP", false);
        pilih.setOnClickListener(v -> {
            Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
            i.addCategory(Intent.CATEGORY_OPENABLE);
            i.setType("video/*");
            startActivityForResult(i, PILIH_VIDEO);
        });
        akar.addView(pilih, isi(dp(8)));

        bar = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        bar.setMax(100);
        akar.addView(bar, isi(dp(20)));

        status = teks("", 16, true);
        akar.addView(status, isi(dp(8)));

        bagikan = tombol("Bagikan klip ke TikTok", true);
        bagikan.setOnClickListener(v -> bagikanKlip());
        akar.addView(bagikan, isi(dp(12)));

        Button salinTag = tombol("Salin hashtag", false);
        salinTag.setOnClickListener(v -> {
            getSystemService(ClipboardManager.class).setPrimaryClip(ClipData.newPlainText("hashtag", HASHTAG));
            Toast.makeText(this, "Hashtag disalin.", Toast.LENGTH_SHORT).show();
        });
        akar.addView(salinTag, isi(dp(8)));

        log = teks("", 12, false);
        log.setTypeface(Typeface.MONOSPACE);
        log.setTextColor(Color.parseColor("#7C808A"));
        log.setTextIsSelectable(true);
        akar.addView(log, isi(dp(16)));

        ScrollView sv = new ScrollView(this);
        sv.setFillViewport(true);
        sv.setBackgroundColor(Color.parseColor("#101114"));
        sv.addView(akar);
        setContentView(sv);
    }

    private TextView teks(String s, int sp, boolean tebal) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(sp);
        t.setTextColor(Color.WHITE);
        if (tebal) t.setTypeface(Typeface.DEFAULT_BOLD);
        return t;
    }

    private Button tombol(String s, boolean utama) {
        Button b = new Button(this);
        b.setText(s);
        b.setAllCaps(false);
        b.setTextColor(utama ? Color.BLACK : Color.WHITE);
        b.setBackgroundColor(Color.parseColor(utama ? "#FFE14D" : "#2A2D35"));
        b.setGravity(Gravity.CENTER);
        return b;
    }

    private void gayakanIsian(EditText e) {
        e.setTextColor(Color.WHITE);
        e.setHintTextColor(Color.parseColor("#6B6F79"));
        e.setBackgroundColor(Color.parseColor("#1C1E24"));
        e.setPadding(dp(12), dp(12), dp(12), dp(12));
    }

    private LinearLayout.LayoutParams isi(int atas) {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        p.topMargin = atas;
        return p;
    }

    private int jumlahKlip() {
        try {
            return Math.max(0, Integer.parseInt(jumlah.getText().toString().trim()));
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    private void mulaiDariLink() {
        String u = cariLink(link.getText().toString());
        if (u == null) {
            Toast.makeText(this, "Tempel link YouTube dulu.", Toast.LENGTH_SHORT).show();
            return;
        }
        Intent i = new Intent(this, ClipperService.class)
                .putExtra(ClipperService.EKSTRA_LINK, u)
                .putExtra(ClipperService.EKSTRA_JUMLAH, jumlahKlip());
        mulai(i);
    }

    @Override
    protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (req == PILIH_VIDEO && res == RESULT_OK && data != null && data.getData() != null) {
            Intent i = new Intent(this, ClipperService.class)
                    .setData(data.getData())
                    .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    .putExtra(ClipperService.EKSTRA_JUMLAH, jumlahKlip());
            mulai(i);
        }
    }

    private void mulai(Intent i) {
        if (ClipperService.jalan) {
            Toast.makeText(this, "Masih memproses video sebelumnya.", Toast.LENGTH_SHORT).show();
            return;
        }
        startForegroundService(i);
        ClipperService.status = "Memulai…";
        berubah();
    }

    private void bagikanKlip() {
        List<android.net.Uri> k = ClipperService.klip;
        if (k == null || k.isEmpty()) return;
        Intent i = new Intent(k.size() == 1 ? Intent.ACTION_SEND : Intent.ACTION_SEND_MULTIPLE);
        i.setType("video/mp4");
        if (k.size() == 1) i.putExtra(Intent.EXTRA_STREAM, k.get(0));
        else i.putParcelableArrayListExtra(Intent.EXTRA_STREAM, new ArrayList<Uri>(k));
        i.putExtra(Intent.EXTRA_TEXT, HASHTAG);
        i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        startActivity(Intent.createChooser(i, "Bagikan klip"));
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

    @Override
    public void berubah() {
        boolean j = ClipperService.jalan;
        status.setText(ClipperService.status);
        log.setText(ClipperService.log());
        int p = ClipperService.persen;
        bar.setVisibility(j ? View.VISIBLE : View.INVISIBLE);
        bar.setIndeterminate(p < 0);
        if (p >= 0) bar.setProgress(p);
        proses.setEnabled(!j);
        pilih.setEnabled(!j);
        proses.setAlpha(j ? 0.5f : 1f);
        pilih.setAlpha(j ? 0.5f : 1f);
        List<Uri> k = ClipperService.klip;
        bagikan.setVisibility(!j && k != null && !k.isEmpty() && "content".equals(k.get(0).getScheme())
                ? View.VISIBLE : View.GONE);
    }
}
