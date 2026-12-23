import json, os, subprocess, time
AKAR = os.path.dirname(os.path.abspath(__file__))
KAL = [l.strip() for l in open(os.path.join(AKAR, "kalimat.txt"), encoding="utf-8") if l.strip()]
OUT = os.path.join(AKAR, "keluar")
os.makedirs(OUT, exist_ok=True)

def ff(*a):
    subprocess.run(["ffmpeg", "-y", "-loglevel", "error", *a], check=True)

def gabung(nama, wavs, laporan):
    daftar = os.path.join(OUT, nama + "_daftar.txt")
    diam = os.path.join(OUT, "diam.wav")
    ff("-f", "lavfi", "-i", "anullsrc=r=24000:cl=mono", "-t", "0.45", diam)
    with open(daftar, "w") as f:
        for w in wavs:
            seragam = w + ".24k.wav"
            ff("-i", w, "-ac", "1", "-ar", "24000", seragam)
            f.write(f"file '{seragam}'\nfile '{diam}'\n")
    ff("-f", "concat", "-safe", "0", "-i", daftar, "-af", "loudnorm=I=-16:TP=-1.5:LRA=11",
       "-c:a", "libmp3lame", "-b:a", "192k", os.path.join(OUT, nama + ".mp3"))
    json.dump(laporan, open(os.path.join(OUT, nama + ".json"), "w", encoding="utf-8"), ensure_ascii=False, indent=2)
