"""Menggabungkan potongan kalimat jadi satu voice over mp3 + laporan."""
import glob, json, os, re, subprocess
import numpy as np
import soundfile as sf
from vo_teks import AKAR, baca, judul, menunggu

# Pengaturan "rapat" (dipilih Xb 2026-12-20): tempo diratakan, jeda pendek
JEDA_KALIMAT = float(os.environ.get("JEDA_KALIMAT", "0.3"))
JEDA_PARAGRAF = float(os.environ.get("JEDA_PARAGRAF", "0.6"))
TEMPO_DASAR = float(os.environ.get("TEMPO_DASAR", "2.75"))   # kata per detik untuk kecepatan 1.0
JEDA_DALAM_MAKS = 0.45   # jeda di dalam satu bagian yang lebih panjang dari ini dipangkas ke 0.35
HASIL = os.path.join(AKAR, "voiceover")
os.makedirs(HASIL, exist_ok=True)

def ff(*a):
    subprocess.run(["ffmpeg", "-y", "-loglevel", "error", *a], check=True)

def jeda_arahan(j):
    return 0.15 + 0.4 * j

def rapikan(src, dst, k):
    """Pangkas jeda janggal di tengah bagian, lalu ratakan kecepatan bicara."""
    a, sr = sf.read(src)
    o = subprocess.run(["ffmpeg", "-i", src, "-af", f"silencedetect=noise=-40dB:d={JEDA_DALAM_MAKS}", "-f", "null", "-"],
                       capture_output=True, text=True).stderr
    st = [float(x) for x in re.findall(r"silence_start: ([\d.]+)", o)]
    en = [float(x) for x in re.findall(r"silence_end: ([\d.]+)", o)]
    potong, pos = [], 0
    for s0, e0 in zip(st, en):
        if s0 < 0.05 or e0 > len(a) / sr - 0.05:
            continue
        potong.append(a[pos:int((s0 + 0.175) * sr)])
        pos = int((e0 - 0.175) * sr)
    potong.append(a[pos:])
    a = np.concatenate(potong)
    tmp = dst + ".tmp.wav"
    sf.write(tmp, a, sr)
    kata = len(re.findall(r"\w+", re.sub(r"\[[a-z-]+\]", "", k["teks"])))
    bicara = max(0.5, len(a) / sr - 0.2)
    kec = k.get("kecepatan") or 1.0
    target = TEMPO_DASAR * (1 + (kec - 1) * 0.5)
    f = 1.0 if "[" in k["teks"] else max(0.87, min(1.15, target / (kata / bicara)))
    ff("-i", tmp, "-af", f"atempo={f:.3f}", dst)
    os.remove(tmp)

for f in menunggu():
    j = judul(f)
    suara, kal = baca(f)
    kerja = os.path.join(AKAR, "vo_kerja", j)
    if not all(os.path.exists(os.path.join(kerja, f"{i:03d}.wav")) for i in range(len(kal))):
        print(j, ": ada kalimat yang belum jadi, dilewati")
        continue
    daftar = os.path.join(kerja, "daftar.txt")
    with open(daftar, "w") as d:
        for i, k in enumerate(kal):
            if i:
                jeda = jeda_arahan(k["jeda_sebelum"]) if k.get("jeda_sebelum") else (JEDA_PARAGRAF if k["awal_paragraf"] else JEDA_KALIMAT)
                sunyi = os.path.join(kerja, f"sunyi_{i:03d}.wav")
                ff("-f", "lavfi", "-i", "anullsrc=r=24000:cl=mono", "-t", str(jeda), sunyi)
                d.write(f"file '{sunyi}'\n")
            rapi = os.path.join(kerja, f"rapi_{i:03d}.wav")
            rapikan(os.path.join(kerja, f"{i:03d}.wav"), rapi, k)
            d.write(f"file '{rapi}'\n")
    gabung = os.path.join(kerja, "gabung.wav")
    ff("-f", "concat", "-safe", "0", "-i", daftar, "-c", "copy", gabung)
    ff("-i", gabung, "-af", "loudnorm=I=-16:TP=-1.5:LRA=11", "-ar", "44100", "-b:a", "192k",
       os.path.join(HASIL, j + ".mp3"))
    # simpan juga tiap kalimat sendiri-sendiri, supaya satu kalimat bisa diganti tanpa membuat ulang semuanya
    potongan = os.path.join(HASIL, j)
    os.makedirs(potongan, exist_ok=True)
    for i in range(len(kal)):
        ff("-i", os.path.join(kerja, f"{i:03d}.wav"), "-b:a", "192k", os.path.join(potongan, f"{i:03d}.mp3"))
    lap = [json.load(open(p, encoding="utf-8")) for p in sorted(glob.glob(os.path.join(kerja, "[0-9][0-9][0-9].json")))]
    json.dump({"suara": suara, "kalimat": lap}, open(os.path.join(HASIL, j + ".json"), "w", encoding="utf-8"),
              ensure_ascii=False, indent=2)
    print(j, "selesai")
