"""Menggabungkan potongan kalimat jadi satu voice over mp3 + laporan."""
import glob, json, os, subprocess
from vo_teks import AKAR, baca, judul, menunggu

JEDA_KALIMAT = float(os.environ.get("JEDA_KALIMAT", "0.35"))
JEDA_PARAGRAF = float(os.environ.get("JEDA_PARAGRAF", "0.9"))
HASIL = os.path.join(AKAR, "voiceover")
os.makedirs(HASIL, exist_ok=True)

def ff(*a):
    subprocess.run(["ffmpeg", "-y", "-loglevel", "error", *a], check=True)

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
                jeda = k.get("jeda_sebelum") or (JEDA_PARAGRAF if k["awal_paragraf"] else JEDA_KALIMAT)
                sunyi = os.path.join(kerja, f"sunyi_{i:03d}.wav")
                ff("-f", "lavfi", "-i", "anullsrc=r=24000:cl=mono", "-t", str(jeda), sunyi)
                d.write(f"file '{sunyi}'\n")
            d.write(f"file '{os.path.join(kerja, f'{i:03d}.wav')}'\n")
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
