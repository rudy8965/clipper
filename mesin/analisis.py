"""Analisis video kompilasi dalam SATU kali baca (cepat, cocok untuk HP).

Versi lama memanggil ffmpeg berkali-kali (tiga bingkai untuk tiap potongan adegan),
padahal video kompilasi punya ratusan potongan. Di sini ffmpeg membaca video sekali:
  - cabang 1: deteksi pergantian adegan (scene) di setiap bingkai, untuk waktu potong yang tepat
  - cabang 2: bingkai kecil beberapa kali per detik, untuk menilai "meme" atau "penuh"
Kemajuan dicetak sebagai baris "PROGRES <persen> <teks>" supaya aplikasi bisa menampilkan persen.
"""
from __future__ import annotations

import os
import re
import subprocess
import threading
from pathlib import Path

import numpy as np

FFMPEG = os.environ.get("CLIPPER_FFMPEG", "ffmpeg")


def kabar(persen: int, teks: str):
    print(f"PROGRES {int(persen)} {teks}", flush=True)


def baca_sekali(video: Path, durasi_total: float, ukuran_sumber: tuple, nilai_bingkai,
                ambang_cut: float = 0.2, fps: float = 4.0, lebar: int = 852, teks: str = "Mencari meme dan reaksi",
                potong: tuple = (0.35, 0.45)):
    """Kembalikan (waktu_cut, waktu_sampel, nilai_sampel).

    nilai_bingkai(f) dipanggil untuk tiap bingkai sampel: bagian kiri atas (pecahan `potong` lebar x tinggi)
    dari bingkai yang diskalakan selebar `lebar`. Hanya bagian itu yang dikirim, supaya ringan."""
    W, H = ukuran_sumber
    tinggi_penuh = max(2, int(round(H * lebar / W / 2)) * 2)
    pl, pt = int(potong[0] * lebar), int(potong[1] * tinggi_penuh)
    graf = (f"[0:v]split=2[s][f];"
            f"[s]scale=320:-2,select='gt(scene,{ambang_cut})',showinfo[o1];"
            f"[f]fps={fps},scale={lebar}:{tinggi_penuh},crop={pl}:{pt}:0:0,format=bgr24[o2]")
    cmd = [FFMPEG, "-hide_banner", "-v", "info", "-nostdin", "-i", str(video), "-an", "-sn",
           "-filter_complex", graf,
           "-map", "[o1]", "-f", "null", "-",
           "-map", "[o2]", "-f", "rawvideo", "-pix_fmt", "bgr24", "pipe:1"]
    p = subprocess.Popen(cmd, stdout=subprocess.PIPE, stderr=subprocess.PIPE, bufsize=0)
    cut: list[float] = []
    ekor: list[str] = []

    def baca_err():
        for b in iter(p.stderr.readline, b""):
            s = b.decode("utf-8", "replace")
            m = re.search(r"pts_time:([0-9.]+)", s)
            if m and "Parsed_showinfo" in s:
                cut.append(float(m.group(1)))
            else:
                ekor.append(s)
                del ekor[:-20]

    th = threading.Thread(target=baca_err, daemon=True)
    th.start()
    n = pl * pt * 3
    waktu, nilai = [], []
    k, terakhir = 0, -1
    kabar(0, teks)
    while True:
        buf = bytearray()
        while len(buf) < n:
            c = p.stdout.read(n - len(buf))
            if not c:
                break
            buf += c
        if len(buf) < n:
            break
        f = np.frombuffer(bytes(buf), dtype=np.uint8).reshape(pt, pl, 3)
        t = k / fps
        waktu.append(t)
        nilai.append(nilai_bingkai(f))
        k += 1
        pr = min(99, int(100 * t / max(durasi_total, 0.1)))
        if pr >= terakhir + 2:
            terakhir = pr
            kabar(pr, teks)
    p.wait()
    th.join(timeout=5)
    if p.returncode != 0 and not waktu:
        raise RuntimeError("ffmpeg gagal membaca video: " + "".join(ekor[-5:]).strip())
    kabar(100, teks)
    return sorted(cut), np.array(waktu), np.array(nilai)
