#!/usr/bin/env python3
"""Clipper: ubah video YouTube (atau file video) jadi klip vertikal 9:16 bersubtitle.

Contoh:
  python clipper.py "https://youtu.be/XXXX" --otomatis 3
  python clipper.py "https://youtu.be/XXXX" --potong 1:20-1:55 --potong 5:02-5:40
  python clipper.py video.mp4 --otomatis 2 --tata blur --judul "BAPAKNYA LANGSUNG KAGET"

Langkah:
  1. unduh video (yt-dlp) atau pakai file lokal
  2. transkrip kata per kata (faster-whisper), disimpan supaya tidak diulang
  3. pilih momen: manual (--potong) dan/atau otomatis (--otomatis N)
  4. potong, ubah ke 1080x1920, bakar subtitle bergaya, tulis judul di atas (opsional)
  5. simpan di folder hasil/
"""
from __future__ import annotations

import argparse
import json
import os
import re
import shutil
import subprocess
import sys
from pathlib import Path

import numpy as np

AKAR = Path(__file__).resolve().parent
# Di Android, aplikasi memberi lokasi ffmpeg lewat variabel lingkungan.
FFMPEG = os.environ.get("CLIPPER_FFMPEG", "ffmpeg")
FFPROBE = os.environ.get("CLIPPER_FFPROBE", "ffprobe")
GAYA_BAWAAN = AKAR / "gaya.json"
# preset x264: di HP pakai yang lebih cepat (mis. veryfast)
PRESET = os.environ.get("CLIPPER_PRESET", "medium")
LEBAR, TINGGI = 1080, 1920

# ---------------------------------------------------------------- utilitas

def jalankan(cmd: list[str], **kw) -> subprocess.CompletedProcess:
    print("  $", " ".join(str(c) for c in cmd[:6]), "..." if len(cmd) > 6 else "")
    return subprocess.run(cmd, check=True, **kw)


def ke_detik(t: str) -> float:
    bagian = [float(x) for x in t.strip().split(":")]
    d = 0.0
    for b in bagian:
        d = d * 60 + b
    return d


def ke_jam(d: float) -> str:
    m, s = divmod(max(d, 0), 60)
    h, m = divmod(int(m), 60)
    return f"{h}:{m:02d}:{s:05.2f}"


_INFO: dict = {}


def _info(berkas: Path) -> tuple:
    """Durasi dan ukuran video. Pakai ffprobe kalau ada; kalau tidak (Android), baca keluaran `ffmpeg -i`."""
    kunci = str(berkas)
    if kunci in _INFO:
        return _INFO[kunci]
    if shutil.which(FFPROBE):
        d = float(subprocess.run(
            [FFPROBE, "-v", "error", "-show_entries", "format=duration", "-of", "csv=p=0", str(berkas)],
            capture_output=True, text=True, check=True).stdout.strip())
        out = subprocess.run(
            [FFPROBE, "-v", "error", "-select_streams", "v:0", "-show_entries", "stream=width,height",
             "-of", "csv=p=0", str(berkas)], capture_output=True, text=True, check=True).stdout
        w, h = (int(v) for v in out.strip().split(",")[:2])
    else:
        err = subprocess.run([FFMPEG, "-hide_banner", "-i", str(berkas)], capture_output=True, text=True).stderr
        m = re.search(r"Duration:\s*(\d+):(\d+):([\d.]+)", err)
        v = re.search(r"Stream #[^\n]*Video:[^\n]*?\b(\d{2,5})x(\d{2,5})\b", err)
        if not m or not v:
            sys.exit("Video tidak bisa dibaca:\n" + err[-1500:])
        d = int(m.group(1)) * 3600 + int(m.group(2)) * 60 + float(m.group(3))
        w, h = int(v.group(1)), int(v.group(2))
    _INFO[kunci] = (d, w, h)
    return _INFO[kunci]


def durasi(berkas: Path) -> float:
    return _info(berkas)[0]


def ukuran(berkas: Path) -> tuple:
    return _info(berkas)[1:]


LEBAR_ANALISIS = 852  # bingkai analisis selalu selebar ini, supaya ambang tidak bergantung resolusi sumber


def bingkai(berkas: Path, t: float, lebar: int = LEBAR_ANALISIS):
    """Satu bingkai (BGR, numpy) pada detik t, diubah ke lebar tertentu.
    Lewat ffmpeg, bukan cv2.VideoCapture, supaya juga jalan di Android."""
    W, H = ukuran(berkas)
    tinggi = max(2, int(round(H * lebar / W / 2)) * 2)
    raw = subprocess.run([FFMPEG, "-v", "error", "-ss", f"{max(t, 0):.3f}", "-i", str(berkas), "-frames:v", "1",
                          "-vf", f"scale={lebar}:{tinggi}", "-f", "rawvideo", "-pix_fmt", "bgr24", "-"],
                         capture_output=True).stdout
    n = lebar * tinggi * 3
    if len(raw) < n:
        return None
    return np.frombuffer(raw[:n], dtype=np.uint8).reshape(tinggi, lebar, 3).copy()


def detektor_wajah():
    import cv2
    data = getattr(cv2, "data", None)
    jalur = os.path.join(data.haarcascades, "haarcascade_frontalface_default.xml") if data else ""
    if not jalur or not os.path.exists(jalur):
        jalur = os.environ.get("CLIPPER_HAAR") or str(AKAR / "haarcascade_frontalface_default.xml")
    det = cv2.CascadeClassifier(jalur)
    if det.empty():
        sys.exit("Detektor wajah tidak bisa dimuat: " + jalur)
    return det

# ---------------------------------------------------------------- 1. sumber

def ambil_sumber(sumber: str, kerja: Path, cookies: str | None) -> Path:
    if Path(sumber).exists():
        return Path(sumber).resolve()
    if not re.match(r"https?://", sumber):
        sys.exit(f"Sumber tidak ditemukan: {sumber}")
    kerja.mkdir(parents=True, exist_ok=True)
    pola = str(kerja / "%(id)s.%(ext)s")
    tinggi = int(os.environ.get("CLIPPER_TINGGI_MAKS", "1080"))
    fmt = f"bv*[height<={tinggi}][ext=mp4]+ba[ext=m4a]/bv*[height<={tinggi}]+ba/b"
    if shutil.which("yt-dlp") is None:
        return _unduh_modul(sumber, pola, fmt, cookies)
    cmd = ["yt-dlp", "-f", fmt,
           "--merge-output-format", "mp4", "-o", pola, "--print", "after_move:filepath", "--no-playlist"]
    if cookies:
        cmd += ["--cookies", cookies]
    out = subprocess.run(cmd + [sumber], capture_output=True, text=True)
    if out.returncode != 0:
        sys.exit("Gagal mengunduh video:\n" + out.stderr[-2000:])
    return Path(out.stdout.strip().splitlines()[-1])


def _unduh_modul(sumber: str, pola: str, fmt: str, cookies: str | None) -> Path:
    """Unduh lewat modul yt_dlp (dipakai di Android, tanpa perintah yt-dlp)."""
    import yt_dlp
    hasil: list[str] = []

    def kemajuan(d):
        if d.get("status") == "downloading":
            total = d.get("total_bytes") or d.get("total_bytes_estimate") or 0
            if total:
                print(f"UNDUH {100 * d.get('downloaded_bytes', 0) / total:.0f}%", flush=True)

    def pindah(d):
        if d.get("status") == "finished":
            hasil.append(d["info_dict"].get("filepath") or d["info_dict"].get("_filename"))

    opsi = {"format": fmt, "merge_output_format": "mp4", "outtmpl": pola, "noplaylist": True,
            "quiet": True, "no_warnings": True, "progress_hooks": [kemajuan],
            "postprocessor_hooks": [pindah]}
    lokasi = os.environ.get("CLIPPER_FFMPEG")
    if lokasi and os.path.isabs(lokasi):
        opsi["ffmpeg_location"] = lokasi
    if cookies:
        opsi["cookiefile"] = cookies
    try:
        with yt_dlp.YoutubeDL(opsi) as ydl:
            info = ydl.extract_info(sumber, download=True)
            berkas = hasil[-1] if hasil else ydl.prepare_filename(info)
    except Exception as e:  # noqa: BLE001
        sys.exit(f"Gagal mengunduh video: {e}")
    p = Path(berkas)
    if not p.exists():
        p = p.with_suffix(".mp4")
    return p

# ---------------------------------------------------------------- 2. transkrip

def transkrip(video: Path, model: str, bahasa: str | None) -> list[dict]:
    simpan = video.with_suffix(".kata.json")
    if simpan.exists():
        return json.loads(simpan.read_text())
    from faster_whisper import WhisperModel  # dipasang lewat requirements.txt
    print(f"Transkrip dengan model {model} ... (bisa beberapa menit)")
    wm = WhisperModel(model, device="auto", compute_type="int8")
    segmen, info = wm.transcribe(str(video), language=bahasa, word_timestamps=True, vad_filter=True)
    kata = []
    for s in segmen:
        for w in s.words or []:
            teks = w.word.strip()
            if teks:
                kata.append({"w": teks, "s": round(w.start, 3), "e": round(w.end, 3)})
    simpan.write_text(json.dumps(kata, ensure_ascii=False))
    return kata

# ---------------------------------------------------------------- 3. pilih momen

KATA_SERU = re.compile(r"(wk+|ha(ha)+|hah|anji?r|astag|buset|gila|anjay|wkwk|loh|lho|hah\?|aduh|waduh|cok|bang|woi|eh)", re.I)


def energi_audio(video: Path, langkah: float = 0.5) -> np.ndarray:
    raw = subprocess.run([FFMPEG, "-v", "error", "-i", str(video), "-ac", "1", "-ar", "8000",
                          "-f", "s16le", "-"], capture_output=True, check=True).stdout
    a = np.frombuffer(raw, dtype=np.int16).astype(np.float32) / 32768.0
    n = int(8000 * langkah)
    k = len(a) // n
    if k == 0:
        return np.zeros(1)
    rms = np.sqrt((a[: k * n].reshape(k, n) ** 2).mean(axis=1) + 1e-9)
    return 20 * np.log10(rms + 1e-6)


def batas_kalimat(kata: list[dict], jeda: float = 0.6) -> list[float]:
    """Waktu awal kalimat/frasa: kata pertama, atau kata setelah jeda panjang / tanda baca."""
    awal = []
    for i, w in enumerate(kata):
        if i == 0 or w["s"] - kata[i - 1]["e"] >= jeda or kata[i - 1]["w"][-1:] in ".?!":
            awal.append(w["s"])
    return awal



def potongan_adegan(video: Path, ambang: float = 0.18) -> list[float]:
    """Waktu pergantian adegan (cut) di video, dipakai untuk memisah tiap meme di video kompilasi."""
    out = subprocess.run([FFMPEG, "-v", "info", "-i", str(video), "-vf",
                          f"scale=320:-2,select='gt(scene,{ambang})',showinfo", "-an", "-f", "null", "-"],
                         capture_output=True, text=True).stderr
    return [float(m) for m in re.findall(r"pts_time:([0-9.]+)", out)]

def pilih_otomatis(video: Path, kata: list[dict], jumlah: int, panjang: float,
                   minimal: float, maksimal: float, hindari: list[tuple[float, float]]) -> list[tuple[float, float]]:
    total = durasi(video)
    langkah = 0.5
    db = energi_audio(video, langkah)
    z = (db - np.median(db)) / (db.std() + 1e-6)
    puncak = np.clip(z - 1.0, 0, None)  # bagian yang jauh lebih keras dari biasa (tawa, teriak, kaget)

    padat = np.zeros_like(db)
    seru = np.zeros_like(db)
    for w in kata:
        i = int(w["s"] / langkah)
        if 0 <= i < len(padat):
            padat[i] += 1
            if KATA_SERU.search(w["w"]):
                seru[i] += 1

    if kata:
        awal_kalimat = batas_kalimat(kata)
    else:
        # tanpa transkrip: mulai klip di pergantian adegan (awal tiap meme)
        awal_kalimat = [0.0] + potongan_adegan(video)
        if len(awal_kalimat) < jumlah * 2:  # cut terlalu sedikit: tambah titik mulai tiap 5 detik
            awal_kalimat = sorted(set(awal_kalimat) | set(np.arange(0, total, 5.0).tolist()))
    calon = []
    for a in awal_kalimat:
        b = min(a + panjang, total)
        # akhiri di ujung kalimat terdekat
        akhir_kata = [w["e"] for w in kata if a + minimal <= w["e"] <= min(a + maksimal, total)
                      and (w["w"][-1:] in ".?!")]
        if akhir_kata:
            b = min(akhir_kata, key=lambda e: abs(e - (a + panjang)))
        elif not kata:
            cut = [c for c in awal_kalimat if a + minimal <= c <= a + maksimal]
            if cut:
                b = min(cut, key=lambda c: abs(c - (a + panjang))) - 0.05
        if b - a < minimal:
            continue
        i0, i1 = int(a / langkah), int(b / langkah)
        n = max(i1 - i0, 1)
        nilai = (puncak[i0:i1].sum() * 1.0 + seru[i0:i1].sum() * 3.0 + padat[i0:i1].sum() / n * 2.0)
        # pembuka 3 detik pertama harus langsung ramai (hook)
        nilai += puncak[i0:i0 + 6].sum() * 1.5 + padat[i0:i0 + 6].sum() * 0.5
        calon.append((nilai, max(a - 0.15, 0) if kata else a, b + 0.25 if kata else b))

    calon.sort(reverse=True)
    dipilih: list[tuple[float, float]] = []
    for _, a, b in calon:
        if any(not (b <= x or a >= y) for x, y in dipilih + hindari):
            continue
        dipilih.append((a, b))
        if len(dipilih) >= jumlah:
            break
    return sorted(dipilih)

# ---------------------------------------------------------------- 4. subtitle

def warna_ass(hexrgb: str, alpha: int = 0) -> str:
    h = hexrgb.lstrip("#")
    r, g, b = h[0:2], h[2:4], h[4:6]
    return f"&H{alpha:02X}{b}{g}{r}".upper()


def potong_teks(t: str) -> str:
    return t.replace("{", "(").replace("}", ")").replace("\\", "/")


def buat_ass(kata: list[dict], a: float, b: float, gaya: dict, judul: str | None) -> str:
    sub = gaya["subtitle"]
    jud = gaya["judul"]
    kepala = f"""[Script Info]
ScriptType: v4.00+
PlayResX: {LEBAR}
PlayResY: {TINGGI}
WrapStyle: 2
ScaledBorderAndShadow: yes

[V4+ Styles]
Format: Name, Fontname, Fontsize, PrimaryColour, SecondaryColour, OutlineColour, BackColour, Bold, Italic, Underline, StrikeOut, ScaleX, ScaleY, Spacing, Angle, BorderStyle, Outline, Shadow, Alignment, MarginL, MarginR, MarginV, Encoding
Style: Sub,{sub['font']},{sub['ukuran']},{warna_ass(sub['warna'])},{warna_ass(sub['warna_sorot'])},{warna_ass(sub['warna_garis'])},{warna_ass('#000000', 128)},-1,0,0,0,100,100,0,0,1,{sub['tebal_garis']},{sub['bayangan']},5,60,60,0,1
Style: Judul,{jud['font']},{jud['ukuran']},{warna_ass(jud['warna'])},{warna_ass(jud['warna'])},{warna_ass(jud['warna_kotak'])},{warna_ass(jud['warna_kotak'])},-1,0,0,0,100,100,0,0,{3 if jud['kotak'] else 1},{jud['tebal_garis']},0,8,70,70,{jud['jarak_atas']},1

[Events]
Format: Layer, Start, End, Style, Name, MarginL, MarginR, MarginV, Effect, Text
"""
    baris = []
    x, y = LEBAR // 2, int(TINGGI * sub["posisi_y"])
    dalam = [w for w in kata if w["s"] >= a - 0.05 and w["e"] <= b + 0.05]
    # kelompokkan per beberapa kata
    kelompok, kini = [], []
    for w in dalam:
        teks_kini = " ".join(k["w"] for k in kini + [w])
        putus = kini and (len(kini) >= sub["maks_kata"] or len(teks_kini) > sub["maks_huruf"]
                          or w["s"] - kini[-1]["e"] > 0.5 or kini[-1]["w"][-1:] in ".?!,")
        if putus:
            kelompok.append(kini)
            kini = []
        kini.append(w)
    if kini:
        kelompok.append(kini)

    for gi, g in enumerate(kelompok):
        akhir_grup = kelompok[gi + 1][0]["s"] if gi + 1 < len(kelompok) else g[-1]["e"] + 0.4
        akhir_grup = min(akhir_grup, g[-1]["e"] + 0.6)
        for wi, w in enumerate(g):
            t0 = w["s"]
            t1 = g[wi + 1]["s"] if wi + 1 < len(g) else akhir_grup
            bagian = []
            for k, ww in enumerate(g):
                teks = potong_teks(ww["w"].upper() if sub["kapital"] else ww["w"])
                if k == wi and sub["sorot_per_kata"]:
                    bagian.append("{\\c" + warna_ass(sub["warna_sorot"]) + "}" + teks + "{\\c" + warna_ass(sub["warna"]) + "}")
                else:
                    bagian.append(teks)
            efek = f"{{\\pos({x},{y})"
            if wi == 0 and sub["pop"]:
                efek += "\\fscx80\\fscy80\\t(0,90,\\fscx105\\fscy105)\\t(90,160,\\fscx100\\fscy100)"
            efek += "}"
            baris.append(f"Dialogue: 0,{ke_jam(t0 - a)},{ke_jam(t1 - a)},Sub,,0,0,0,,{efek}{' '.join(bagian)}")
    if judul:
        teks = potong_teks(judul.upper() if jud["kapital"] else judul).replace("|", "\\N")
        baris.append(f"Dialogue: 1,{ke_jam(0)},{ke_jam(b - a if jud['sepanjang_klip'] else jud['lama'])},Judul,,0,0,0,,{teks}")
    return kepala + "\n".join(baris) + "\n"

# ---------------------------------------------------------------- 5. render

def cari_wajah(video: Path, a: float, b: float, sampel: int = 24) -> tuple[float, float, float, float] | None:
    """Cari kotak wajah yang paling sering muncul di tempat yang sama (biasanya kamera reaksi).
    Hasil dalam pecahan ukuran video: (x, y, w, h)."""
    import cv2
    det = detektor_wajah()
    kotak = []
    W0, _ = ukuran(video)
    for i in range(sampel):
        t = a + (b - a) * (i + 0.5) / sampel
        fr = bingkai(video, t, lebar=min(W0, 1280))
        if fr is None:
            continue
        H, W = fr.shape[:2]
        abu = cv2.cvtColor(fr, cv2.COLOR_BGR2GRAY)
        muka = det.detectMultiScale(abu, 1.1, 6, minSize=(max(24, W // 40), max(24, W // 40)))
        for (x, y, w, h) in muka:
            kotak.append((x / W, y / H, w / W, h / H))
    if not kotak:
        return None
    k = np.array(kotak)
    # kelompokkan berdasar posisi pusat; ambil kelompok terbanyak (wajah yang menetap)
    pusat = k[:, :2] + k[:, 2:] / 2
    terbaik, jumlah = None, -1
    for c in pusat:
        dekat = np.linalg.norm(pusat - c, axis=1) < 0.06
        if dekat.sum() > jumlah:
            jumlah, terbaik = dekat.sum(), dekat
    return tuple(np.median(k[terbaik], axis=0))


def kotak_panel(pusat_x: float, pusat_y: float, lebar_src: float, W: int, H: int, rasio: float) -> tuple[int, int, int, int]:
    """Kotak potong (piksel) berukuran rasio lebar/tinggi, berpusat di (pusat_x, pusat_y), tetap di dalam frame."""
    w = min(lebar_src, W)
    h = w / rasio
    if h > H:
        h = H
        w = h * rasio
    x = min(max(pusat_x - w / 2, 0), W - w)
    y = min(max(pusat_y - h / 2, 0), H - h)
    return int(x) // 2 * 2, int(y) // 2 * 2, int(w) // 2 * 2, int(h) // 2 * 2


def pecahan(teks: str | None) -> tuple[float, ...] | None:
    return tuple(float(v) for v in teks.split(",")) if teks else None


def render(video: Path, a: float, b: float, ass: Path | None, keluar: Path, tata: str, geser: float, gaya: dict,
           kamera: tuple | None = None, konten: tuple | None = None):
    W, H = ukuran(video)
    fd = AKAR / "font"
    sub = f",ass={ass}:fontsdir={fd}" if ass else ""
    if tata == "reaksi":
        g = gaya["tata_reaksi"]
        atas = int(TINGGI * g["tinggi_kamera"]) // 2 * 2
        bawah = TINGGI - atas
        if kamera is None:
            wajah = cari_wajah(video, a, b)
            if wajah is None:
                print("  ! wajah kamera tidak ketemu, pakai pojok kanan atas")
                wajah = (0.78, 0.05, 0.08, 0.14)
            fx, fy, fw, fh = wajah
            cx, cy = (fx + fw / 2) * W, (fy + fh / 2 + fh * g["geser_wajah_y"]) * H
            kx, ky, kw, kh = kotak_panel(cx, cy, fw * W * g["lebar_kamera_x_wajah"], W, H, LEBAR / atas)
        else:
            x, y, w, h = kamera
            kx, ky, kw, kh = kotak_panel((x + w / 2) * W, (y + h / 2) * H, w * W, W, H, LEBAR / atas)
        if konten is None:
            konten = (0, 0, 1, 1)
        x, y, w, h = konten
        lebar_isi = min(w * W, h * H * LEBAR / bawah)
        cx = (x + w / 2) * W + geser * (w * W - lebar_isi) / 2
        ix, iy, iw, ih = kotak_panel(cx, (y + h / 2) * H, lebar_isi, W, H, LEBAR / bawah)
        print(f"  kamera {kx},{ky} {kw}x{kh} | isi {ix},{iy} {iw}x{ih}")
        garis = g.get("garis", 0)
        # penutup: beberapa detik terakhir jadi close-up wajah layar penuh (seperti klip Yourdudh)
        akhir = float(g.get("akhir_wajah", 0) or 0)
        if akhir and (b - a) > akhir + 3:
            mulai_tutup = (b - a) - akhir
            # kotak 9:16 di sekitar kamera, setinggi kotak kamera (zoom ke wajah)
            fh_ = kh
            fw_ = fh_ * LEBAR / TINGGI
            fx_, fy_, fw2, fh2 = kotak_panel(kx + kw / 2, ky + kh / 2, fw_, W, H, LEBAR / TINGGI)
            vf = (f"[0:v]split=3[k][i][f];"
                  f"[k]crop={kw}:{kh}:{kx}:{ky},scale={LEBAR}:{atas}[k2];"
                  f"[i]crop={iw}:{ih}:{ix}:{iy},scale={LEBAR}:{bawah}[i2];"
                  f"[f]crop={fw2}:{fh2}:{fx_}:{fy_},scale={LEBAR}:{TINGGI}[f2];"
                  f"[k2][i2]vstack=inputs=2"
                  + (f",drawbox=x=0:y={atas - garis // 2}:w={LEBAR}:h={garis}:color={g['warna_garis']}:t=fill" if garis else "")
                  + f"[s];[s][f2]overlay=0:0:enable='gte(t,{mulai_tutup:.2f})'{sub}[v]")
            print(f"  penutup close-up wajah {akhir:.1f} dtk terakhir")
        else:
            vf = (f"[0:v]split=2[k][i];"
                  f"[k]crop={kw}:{kh}:{kx}:{ky},scale={LEBAR}:{atas}[k2];"
                  f"[i]crop={iw}:{ih}:{ix}:{iy},scale={LEBAR}:{bawah}[i2];"
                  f"[k2][i2]vstack=inputs=2"
                  + (f",drawbox=x=0:y={atas - garis // 2}:w={LEBAR}:h={garis}:color={g['warna_garis']}:t=fill" if garis else "")
                  + f"{sub}[v]")
    elif tata == "blur":
        skala = gaya["tata_blur"]["lebar_tengah"]
        fg_w = int(LEBAR * skala) // 2 * 2
        vf = (f"[0:v]split=2[bg][fg];"
              f"[bg]scale={LEBAR}:{TINGGI}:force_original_aspect_ratio=increase,crop={LEBAR}:{TINGGI},"
              f"gblur=sigma=40,eq=brightness=-0.12[bg2];"
              f"[fg]scale={fg_w}:-2[fg2];"
              f"[bg2][fg2]overlay=(W-w)/2:(H-h)/2{sub}[v]")
    else:
        vf = (f"[0:v]scale=-2:{TINGGI},crop={LEBAR}:{TINGGI}:(iw-{LEBAR})/2*(1+{geser}):0{sub}[v]")
    jalankan([FFMPEG, "-y", "-v", "error", "-ss", f"{a:.3f}", "-t", f"{b - a:.3f}", "-i", str(video),
              "-filter_complex", vf, "-map", "[v]", "-map", "0:a?", "-r", "30",
              "-c:v", "libx264", "-preset", PRESET, "-crf", "19", "-pix_fmt", "yuv420p",
              "-c:a", "aac", "-b:a", "160k", "-af", "loudnorm=I=-14:TP=-1.5:LRA=11",
              "-movflags", "+faststart", str(keluar)])

# ---------------------------------------------------------------- utama

def main():
    p = argparse.ArgumentParser(description="Clipper YouTube ke klip vertikal")
    p.add_argument("sumber", help="link YouTube atau file video")
    p.add_argument("--potong", action="append", default=[], help="waktu manual, mis. 1:20-1:55 (boleh diulang)")
    p.add_argument("--otomatis", type=int, default=0, help="jumlah klip yang dipilih otomatis")
    p.add_argument("--panjang", type=float, default=35, help="panjang klip otomatis yang diincar (detik)")
    p.add_argument("--minimal", type=float, default=15)
    p.add_argument("--maksimal", type=float, default=60)
    p.add_argument("--tata", choices=["yourdudh", "reaksi", "crop", "blur"], default=None,
                   help="yourdudh = baca video kompilasi Yourdudh per meme (kamera atas, meme bawah, tutup close-up wajah); reaksi = kamera reaksi di atas + isi di bawah, crop = penuh 9:16, blur = video utuh + latar buram")
    p.add_argument("--kamera", help="kotak kamera reaksi x,y,w,h (pecahan 0-1); kosong = cari wajah otomatis")
    p.add_argument("--konten", help="kotak video isi x,y,w,h (pecahan 0-1); kosong = seluruh layar")
    p.add_argument("--subtitle", choices=["ya", "tidak"], default=None, help="bakar subtitle otomatis atau tidak")
    p.add_argument("--geser", type=float, default=0.0, help="geser potongan crop: -1 kiri, 0 tengah, 1 kanan")
    p.add_argument("--judul", action="append", default=[], help="teks judul di atas (urut sesuai klip); | = baris baru")
    p.add_argument("--gaya", default=str(GAYA_BAWAAN))
    p.add_argument("--model", default="small", help="model whisper: tiny, base, small, medium, large-v3")
    p.add_argument("--bahasa", default="id")
    p.add_argument("--kata", help="file JSON kata [{w,s,e}] (lewati transkrip)")
    p.add_argument("--cookies", help="file cookies YouTube kalau diminta login")
    p.add_argument("--hasil", default=str(AKAR / "hasil"))
    p.add_argument("--kerja", default=str(AKAR / "kerja"))
    p.add_argument("--nama", default=None)
    arg = p.parse_args()

    gaya = json.loads(Path(arg.gaya).read_text())
    tata = arg.tata or gaya.get("tata", "crop")
    video = ambil_sumber(arg.sumber, Path(arg.kerja), arg.cookies)
    print("Video:", video)
    if tata == "yourdudh":
        return main_yourdudh(arg, gaya, video)
    pakai_sub = (arg.subtitle or ("ya" if gaya["subtitle"].get("aktif", True) else "tidak")) == "ya"
    if arg.kata:
        kata = json.loads(Path(arg.kata).read_text())
    elif pakai_sub or arg.otomatis:
        try:
            kata = transkrip(video, arg.model, arg.bahasa)
        except Exception as e:  # model belum ada / tidak bisa diunduh
            if pakai_sub:
                raise
            print("  ! transkrip dilewati:", e)
            kata = []
    else:
        kata = []
    print(f"{len(kata)} kata ditranskrip")

    manual = []
    for t in arg.potong:
        a, b = t.split("-")
        manual.append((ke_detik(a), ke_detik(b)))
    oto = pilih_otomatis(video, kata, arg.otomatis, arg.panjang, arg.minimal, arg.maksimal, manual) if arg.otomatis else []
    semua = manual + oto
    if not semua:
        sys.exit("Belum ada momen. Pakai --potong 1:20-1:55 dan/atau --otomatis 3")

    hasil = Path(arg.hasil)
    hasil.mkdir(parents=True, exist_ok=True)
    nama = arg.nama or video.stem
    daftar = []
    for i, (a, b) in enumerate(semua, 1):
        judul = arg.judul[i - 1] if i - 1 < len(arg.judul) else None
        ass = None
        if (pakai_sub and kata) or judul:
            ass = Path(arg.kerja) / f"{nama}_{i:02d}.ass"
            ass.parent.mkdir(parents=True, exist_ok=True)
            ass.write_text(buat_ass(kata if pakai_sub else [], a, b, gaya, judul), encoding="utf-8")
        keluar = hasil / f"{nama}_klip{i:02d}.mp4"
        asal = "manual" if (a, b) in manual else "otomatis"
        print(f"Klip {i}: {ke_jam(a)} - {ke_jam(b)} ({b - a:.1f} dtk, {asal})")
        render(video, a, b, ass, keluar, tata, arg.geser, gaya, pecahan(arg.kamera), pecahan(arg.konten))
        teks = " ".join(w["w"] for w in kata if a <= w["s"] <= b)
        daftar.append({"klip": keluar.name, "mulai": round(a, 2), "selesai": round(b, 2), "asal": asal, "teks": teks, "keterangan": gaya.get("keterangan", "")})
    (hasil / f"{nama}_daftar.json").write_text(json.dumps(daftar, ensure_ascii=False, indent=2))
    print("Selesai:", hasil)


def main_yourdudh(arg, gaya: dict, video: Path):
    """Satu klip per meme: bagian meme + close-up wajah dari reaksi sesudahnya."""
    import segmen
    W, H = ukuran(video)
    seg = segmen.pecah_segmen(video, durasi(video))
    for s in seg:
        print(f"  {ke_jam(s['a'])} - {ke_jam(s['b'])}  {s['jenis']}")
    g = gaya["tata_reaksi"]
    calon = []
    for i, s in enumerate(seg):
        if s["jenis"] != "meme":
            continue
        if arg.potong and not any(ke_detik(t.split("-")[0]) < s["b"] and ke_detik(t.split("-")[1]) > s["a"]
                                  for t in arg.potong):
            continue
        if s["b"] - s["a"] < g.get("meme_minimal", 5):
            continue
        if i + 1 >= len(seg):  # meme terakhir terpotong akhir video, tanpa reaksi sesudahnya
            continue
        calon.append((i, s))
    if arg.otomatis:  # pilih meme dengan reaksi paling keras (tawa) di dalam dan sesudahnya
        db = energi_audio(video)
        def nilai(i, s):
            b = seg[i + 1]["b"] if i + 1 < len(seg) else s["b"]
            z = db[int(s["a"] / 0.5):int(min(b, s["b"] + 4) / 0.5)]
            return float(np.percentile(z, 90)) if len(z) else 0.0
        calon = sorted(sorted(calon, key=lambda c: -nilai(*c))[:arg.otomatis], key=lambda c: c[1]["a"])
    hasil = Path(arg.hasil)
    hasil.mkdir(parents=True, exist_ok=True)
    nama = arg.nama or video.stem
    daftar = []
    print("PROGRES 0 Mencari letak kamera reaksi", flush=True)
    kamera = segmen.cari_kamera(video, seg, gaya["tata_reaksi"].get("kamera_sumber"))
    if kamera:
        print(f"Jendela kamera reaksi: x {kamera[0]} y {kamera[1]} ukuran {kamera[2]}x{kamera[3]}")
    else:
        print("Jendela kamera tidak ketemu, pakai tata letak bawaan")
    print(f"{len(calon)} meme siap dijadikan klip")
    for n, (i, s) in enumerate(calon, 1):
        print(f"PROGRES {int(100 * (n - 1) / max(len(calon), 1))} Membuat klip {n} dari {len(calon)}", flush=True)
        lanjut = seg[i + 1] if i + 1 < len(seg) else None
        r = segmen.rencana_klip(video, s, lanjut, gaya, W, H, arg.maksimal, float(g.get("akhir_wajah", 1.8)),
                                float(g.get("reaksi_maks", 0)), kamera)
        keluar = hasil / f"{nama}_klip{n:02d}.mp4"
        print(f"Klip {n} dari {len(calon)}: meme {ke_jam(r['a'])} - {ke_jam(r['b'])}" + (" + close-up wajah" if "tutup" in r else ""))
        segmen.render_klip(video, r, keluar)
        print(f"KLIP_JADI {keluar}", flush=True)  # aplikasi Android langsung menyimpannya ke galeri
        daftar.append({"klip": keluar.name, "mulai": round(r["a"], 2), "selesai": round(r["b"], 2),
                       "tutup_wajah": [round(x, 2) for x in r["tutup"][:2]] if "tutup" in r else None,
                       "keterangan": gaya.get("keterangan", "")})
    (hasil / f"{nama}_daftar.json").write_text(json.dumps(daftar, ensure_ascii=False, indent=2))
    print("Selesai:", hasil)


if __name__ == "__main__":
    main()
