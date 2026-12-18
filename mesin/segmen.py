"""Analisis video kompilasi reaksi (gaya Yourdudh) dan render klip seperti di TikTok @yourdudhy.

Video sumber Yourdudh punya dua jenis bagian:
  - "meme": kamera reaksi kecil (pojok) + video meme di tengah, latar buram
  - "penuh": kamera Yourdudh layar penuh (dia bicara / tertawa)
Klip TikTok: bagian meme ditata kamera di atas (sekitar 26%) + meme di bawah,
lalu ditutup beberapa detik close-up wajah dari bagian "penuh" berikutnya.
"""
from __future__ import annotations

import os
import subprocess
from pathlib import Path

import numpy as np

LEBAR, TINGGI = 1080, 1920
FFMPEG = os.environ.get("CLIPPER_FFMPEG", "ffmpeg")


def _bingkai(video: Path, t: float):
    """Bingkai analisis (selebar clipper.LEBAR_ANALISIS) pada detik t."""
    from clipper import bingkai
    return bingkai(video, t)


def _faktor(video: Path) -> float:
    """Pengali dari koordinat bingkai analisis ke koordinat video sumber."""
    from clipper import ukuran, LEBAR_ANALISIS
    return ukuran(video)[0] / LEBAR_ANALISIS


def _tepi(f) -> np.ndarray:
    import cv2
    g = cv2.cvtColor(f, cv2.COLOR_BGR2GRAY)
    return np.abs(cv2.Laplacian(g, cv2.CV_64F))


AMBANG_PENUH = 2.2


def nilai_penuh(f, sudah_dipotong: bool = False) -> float:
    """Kepadatan tepi di kiri atas: latar buram (meme) rendah, kamera penuh tinggi."""
    import cv2
    H, W = f.shape[:2]
    if not sudah_dipotong:
        f = f[: int(.45 * H), : int(.35 * W)]
    g = cv2.cvtColor(np.ascontiguousarray(f), cv2.COLOR_BGR2GRAY)
    return float(np.abs(cv2.Laplacian(g, cv2.CV_64F)).mean())


def jenis_bingkai(f, ambang: float = AMBANG_PENUH) -> str:
    """Latar sumber saat bagian meme itu buram (tepi sedikit) di kiri atas; saat kamera penuh, detail."""
    return "penuh" if nilai_penuh(f) > ambang else "meme"


def pecah_segmen(video: Path, durasi_total: float, ambang_cut: float = 0.2) -> list[dict]:
    """Pisah video jadi bagian "meme" dan "penuh" dengan satu kali baca video (lihat analisis.py)."""
    from analisis import baca_sekali
    from clipper import ukuran, LEBAR_ANALISIS
    potong, waktu, nilai = baca_sekali(video, durasi_total, ukuran(video),
                                       lambda f: nilai_penuh(f, True), ambang_cut,
                                       lebar=LEBAR_ANALISIS)
    cut = [0.0] + [c for c in potong if c > 0.3] + [durasi_total]
    seg = []
    for a, b in zip(cut[:-1], cut[1:]):
        if b - a < 0.6:
            continue
        pilih = nilai[(waktu >= a + 0.2) & (waktu <= b - 0.2)] if len(waktu) else nilai
        if len(pilih) == 0 and len(waktu):
            pilih = nilai[[int(np.argmin(np.abs(waktu - (a + b) / 2)))]]
        jenis = ["penuh" if v > AMBANG_PENUH else "meme" for v in pilih]
        j = max(set(jenis), key=jenis.count) if jenis else "meme"
        if seg and seg[-1]["jenis"] == j:
            seg[-1]["b"] = b
        else:
            seg.append({"a": a, "b": b, "jenis": j})
    return seg


def _rentang_terlebar(aktif: np.ndarray, celah: int) -> tuple[int, int] | None:
    idx = np.flatnonzero(aktif)
    if not len(idx):
        return None
    terbaik, awal, prev = None, idx[0], idx[0]
    for i in list(idx[1:]) + [None]:
        if i is None or i - prev > celah:
            if terbaik is None or prev - awal > terbaik[1] - terbaik[0]:
                terbaik = (awal, prev)
            if i is None:
                break
            awal = i
        prev = i
    return int(terbaik[0]), int(terbaik[1]) + 1


def kotak_meme(video: Path, a: float, b: float, kamera: tuple) -> tuple[int, int, int, int]:
    """Cari kotak video meme (piksel) dari kepadatan tepi; latar buram punya tepi sedikit."""
    fr = [f for t in np.linspace(a + 0.3, b - 0.3, 5) if (f := _bingkai(video, float(t))) is not None]
    e = np.mean([_tepi(f) for f in fr], axis=0)
    H, W = e.shape
    ky = int(kamera[1] * H)
    k = np.ones(9) / 9
    kol = np.convolve(e[: max(ky, H // 2)].mean(axis=0), k, "same")
    x0, x1 = _rentang_terlebar(kol > 4, celah=W // 20) or (int(.4 * W), int(.9 * W))
    bar = np.convolve(e[:, x0:x1].mean(axis=1), k, "same")
    y0, y1 = _rentang_terlebar(bar > 3, celah=H // 12) or (0, H)
    f = _faktor(video)
    return int(x0 * f), int(y0 * f), int((x1 - x0) * f), int((y1 - y0) * f)


def wajah_di(video: Path, a: float, b: float, kotak: tuple[int, int, int, int],
             bingkai: list | None = None) -> tuple[float, float, float] | None:
    """Pusat dan lebar wajah (piksel) di dalam kotak (x, y, w, h)."""
    import cv2
    from clipper import detektor_wajah
    det = detektor_wajah()
    f0 = _faktor(video)
    x, y, w, h = (int(v / f0) for v in kotak)  # ke koordinat bingkai analisis
    hasil = []
    for f in (bingkai if bingkai is not None else [_bingkai(video, float(t)) for t in np.linspace(a + 0.2, b - 0.2, 8)]):
        if f is None:
            continue
        g = cv2.cvtColor(f[y:y + h, x:x + w], cv2.COLOR_BGR2GRAY)
        g = cv2.resize(g, None, fx=2, fy=2)
        for (fx, fy, fw, fh) in det.detectMultiScale(g, 1.1, 5, minSize=(40, 40)):
            hasil.append((x + (fx + fw / 2) / 2, y + (fy + fh / 2) / 2, fw / 2))
    if not hasil:
        return None
    return tuple(float(v) * f0 for v in np.median(np.array(hasil), axis=0))


def _potong_rasio(cx, cy, w, h, rasio, batas):
    """Kotak rasio w/h tertentu, sebesar mungkin di dalam batas (bx,by,bw,bh), berpusat dekat (cx,cy)."""
    bx, by, bw, bh = batas
    if bw / bh > rasio:
        h2, w2 = bh, bh * rasio
    else:
        w2, h2 = bw, bw / rasio
    if w and w < w2:  # batasi lebar maksimum (zoom)
        w2, h2 = w, w / rasio
    x = min(max(cx - w2 / 2, bx), bx + bw - w2)
    y = min(max(cy - h2 / 2, by), by + bh - h2)
    return int(x) // 2 * 2, int(y) // 2 * 2, int(w2) // 2 * 2, int(h2) // 2 * 2


def bingkai_bagian(video: Path, a: float, b: float, n: int = 8) -> list:
    return [f for t in np.linspace(a + 0.3, b - 0.3, n) if (f := _bingkai(video, float(t))) is not None]


KAMERA_BAWAAN = [0.0, 0.537, 0.403, 0.463]


def cari_kamera(video: Path, seg: list[dict], templat: list | None = None) -> tuple[int, int, int, int] | None:
    """Jendela kamera reaksi (x, y, w, h piksel sumber) dari bingkai semua bagian meme, atau None."""
    import tata
    meme = [s for s in seg if s["jenis"] == "meme" and s["b"] - s["a"] > 1.0]
    if not meme:
        return None
    per = max(2, min(6, 30 // len(meme)))
    if len(meme) > 12:  # video panjang: cukup 12 bagian yang tersebar
        meme = [meme[int(i)] for i in np.linspace(0, len(meme) - 1, 12)]
    fr = [f for s in meme for f in bingkai_bagian(video, s["a"], s["b"], per)]
    wj = tata.wajah_tetap(fr)
    if not wj:
        return None
    k = tata.jendela_kamera(fr, wj)
    # bandingkan dengan templat tata letak Yourdudh yang ditempel ke garis tepi video ini
    H, W = fr[0].shape[:2]
    t = templat or KAMERA_BAWAAN
    tk = tata.rapikan_templat(fr, (int(t[0] * W), int(t[1] * H), int((t[0] + t[2]) * W), int((t[1] + t[3]) * H)))
    fx, fy, fw = wj
    if tk[0] <= fx <= tk[2] and tk[1] <= fy <= tk[3] and tata.sisi_kuat(fr, tk):
        k = tata.pilih_kamera(k, tk)
    if not k:
        return None
    x0, y0, x1, y1 = tata.ciut(k, 2)
    f = _faktor(video)
    return int(x0 * f), int(y0 * f), int((x1 - x0) * f), int((y1 - y0) * f)


def cari_meme(video: Path, fr: list, kamera: tuple | None) -> tuple[int, int, int, int] | None:
    """Kotak meme (x, y, w, h piksel sumber) satu bagian, atau None."""
    import tata
    f = _faktor(video)
    kam = None
    if kamera:
        x, y, w, h = (v / f for v in kamera)
        kam = (int(x), int(y), int(x + w), int(y + h))
    m = tata.kotak_meme(fr, kam)
    if not m:
        return None
    x0, y0, x1, y1 = tata.ciut(tata.buang_bingkai(fr, tata.ciut(m, 1)), 1)
    return int(x0 * f), int(y0 * f), int((x1 - x0) * f), int((y1 - y0) * f)


def kamera_templat(video: Path, fr: list, kam: list, W: int, H: int) -> tuple[int, int, int, int]:
    """Jendela kamera dari templat gaya, sisinya ditempel ke garis tepi diam di video ini."""
    import tata
    kb = (int(kam[0] * W), int(kam[1] * H), int(kam[2] * W), int(kam[3] * H))
    if len(fr) < 3:
        return kb
    f = _faktor(video)
    x, y, w, h = (v / f for v in kb)
    x0, y0, x1, y1 = tata.rapikan_templat(fr, (int(x), int(y), int(x + w), int(y + h)))
    x0, y0, x1, y1 = tata.ciut((x0, y0, x1, y1), 2)
    return int(x0 * f), int(y0 * f), int((x1 - x0) * f), int((y1 - y0) * f)


def rencana_klip(video: Path, seg_meme: dict, seg_lanjut: dict | None, gaya: dict, W: int, H: int,
                 maks: float, tutup: float, tutup_maks: float = 0, kamera: tuple | None = None) -> dict:
    g = gaya["tata_reaksi"]
    kam = g.get("kamera_sumber", KAMERA_BAWAAN)
    a, b = seg_meme["a"], min(seg_meme["b"], seg_meme["a"] + maks)
    if seg_lanjut is None or seg_lanjut["jenis"] != "penuh":
        b -= 0.05  # berhenti tepat sebelum pergantian
    atas = int(TINGGI * g["tinggi_kamera"]) // 2 * 2
    bawah = TINGGI - atas
    fr = bingkai_bagian(video, a, b)
    kb = kamera or kamera_templat(video, fr, kam, W, H)
    wj = wajah_di(video, a, b, kb, fr)
    cx, cy = (wj[0], wj[1] + wj[2] * 0.4) if wj else (kb[0] + kb[2] / 2, kb[1] + kb[3] / 2)
    kam_crop = _potong_rasio(cx, cy, 0, 0, LEBAR / atas, kb)
    if wj:
        # seperti editan Xb: kepala utuh, ada ruang sedikit di atas rambut
        kh = kam_crop[3]
        puncak = wj[1] - g.get("tinggi_rambut", 0.85) * wj[2]  # perkiraan puncak rambut
        cy = puncak - g.get("ruang_kepala", 0.2) * kh + kh / 2
        kam_crop = _potong_rasio(wj[0], cy, 0, 0, LEBAR / atas, kb)
    # meme selalu dicari di luar jendela kamera (yang ketemu, atau templat yang sudah dirapikan)
    mb = cari_meme(video, fr, kb) or kotak_meme(video, a, b, kam)
    isi_crop = _potong_rasio(mb[0] + mb[2] / 2, mb[1] + mb[3] / 2, 0, 0, LEBAR / bawah, mb)
    # meme yang bentuknya jauh dari panel tidak dipotong (isi dan teksnya bisa hilang, gambar
    # jadi terlalu besar dan buram): tampil utuh dengan latar buram dari meme itu sendiri
    rasio, panel = mb[2] / mb[3], LEBAR / bawah
    batas = g.get("batas_potong_meme", 1.12)
    # seperti editan Xb: meme selalu tampil utuh (tanpa dipotong), kecuali gaya meminta lain
    utuh = g.get("meme_utuh", True) or rasio > panel * batas or rasio < panel / g.get("batas_potong_meme_tegak", 1.25)
    r = {"a": a, "b": b, "atas": atas, "bawah": bawah, "kamera": kam_crop, "isi": isi_crop, "kotak_meme": mb,
         "isi_utuh": utuh}
    if seg_lanjut and seg_lanjut["jenis"] == "penuh" and tutup > 0:
        # reaksi ikut sampai tepat sebelum video berikutnya mulai (pergantian), dikurangi satu bingkai
        ta = seg_lanjut["a"]
        tb = seg_lanjut["b"] - 0.05
        if tutup_maks and tb - ta > tutup_maks:
            tb = ta + tutup_maks
        wj2 = wajah_di(video, ta, tb, (0, 0, W, H), bingkai_bagian(video, ta, tb, 6))
        if wj2:
            r["tutup"] = (ta, tb, _potong_rasio(wj2[0], wj2[1] + wj2[2] * 0.6, wj2[2] * 3.2, 0, LEBAR / TINGGI, (0, 0, W, H)))
        else:
            r["tutup"] = (ta, tb, _potong_rasio(W / 2, H / 2, 0, 0, LEBAR / TINGGI, (0, 0, W, H)))
    return r


def render_klip(video: Path, r: dict, keluar: Path):
    kx, ky, kw, kh = r["kamera"]
    ix, iy, iw, ih = r["isi"]
    atas, bawah = r["atas"], r["bawah"]
    skala = "scale={w}:{h}:flags=lanczos,unsharp=5:5:0.6"
    if r.get("isi_utuh"):
        # meme utuh, sebesar mungkin di panel tanpa terpotong (setinggi atau selebar panel),
        # sisanya diisi latar buram dari meme itu sendiri
        mx, my, mw, mh = (v // 2 * 2 for v in r["kotak_meme"])
        if mw / mh > LEBAR / bawah:
            lw, lh = LEBAR, int(LEBAR * mh / mw) // 2 * 2
        else:
            lw, lh = int(bawah * mw / mh) // 2 * 2, bawah
        isi = (f"[i]crop={mw}:{mh}:{mx}:{my},split=2[ib][if];"
               f"[ib]scale={LEBAR}:{bawah}:force_original_aspect_ratio=increase,crop={LEBAR}:{bawah},"
               f"gblur=sigma=30,eq=brightness=-0.15[ib2];"
               f"[if]{skala.format(w=lw, h=lh)}[if2];"
               f"[ib2][if2]overlay=(W-w)/2:(H-h)/2[i2];")
    else:
        isi = f"[i]crop={iw}:{ih}:{ix}:{iy},{skala.format(w=LEBAR, h=bawah)}[i2];"
    vf = (f"[0:v]split=2[k][i];"
          f"[k]crop={kw}:{kh}:{kx}:{ky},{skala.format(w=LEBAR, h=atas)}[k2];"
          + isi +
          f"[k2][i2]vstack=inputs=2,fps=30,setsar=1[v0];[0:a]aresample=48000[a0]")
    masuk = ["-ss", f"{r['a']:.3f}", "-t", f"{r['b'] - r['a']:.3f}", "-i", str(video)]
    peta = "[v0][a0]"
    n = 1
    if "tutup" in r:
        ta, tb, (fx, fy, fw, fh) = r["tutup"]
        masuk += ["-ss", f"{ta:.3f}", "-t", f"{tb - ta:.3f}", "-i", str(video)]
        vf += (f";[1:v]crop={fw}:{fh}:{fx}:{fy},{skala.format(w=LEBAR, h=TINGGI)},fps=30,setsar=1[v1];"
               f"[1:a]aresample=48000[a1]")
        peta += "[v1][a1]"
        n = 2
    vf += f";{peta}concat=n={n}:v=1:a=1[v][ac];[ac]loudnorm=I=-14:TP=-1.5:LRA=11[a]"
    subprocess.run([FFMPEG, "-y", "-v", "error", *masuk, "-filter_complex", vf, "-map", "[v]", "-map", "[a]",
                    "-c:v", "libx264", "-preset", os.environ.get("CLIPPER_PRESET", "medium"), "-crf", "18", "-pix_fmt", "yuv420p",
                    "-c:a", "aac", "-b:a", "160k",
                    "-movflags", "+faststart", str(keluar)], check=True)
