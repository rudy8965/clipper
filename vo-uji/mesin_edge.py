"""Suara Microsoft (Edge) bahasa Indonesia, gratis tanpa kunci."""
import subprocess, sys, time, os
from umum import KAL, OUT, gabung
suara = sys.argv[1]  # contoh: id-ID-GadisNeural
wavs, lap = [], {"mesin": "edge-tts", "suara": suara, "kalimat": []}
for i, k in enumerate(KAL):
    t0 = time.time()
    mp3 = os.path.join(OUT, f"tmp_{suara}_{i}.mp3")
    for coba in range(4):
        if subprocess.run(["edge-tts", "--voice", suara, "--text", k.replace("...", ","), "--write-media", mp3]).returncode == 0:
            break
        time.sleep(5)
    else:
        sys.exit(f"gagal: {suara} kalimat {i}")
    wavs.append(mp3)
    lap["kalimat"].append({"teks": k, "detik_buat": round(time.time() - t0, 1)})
gabung("edge_" + suara.split("-")[2].replace("Neural", "").lower(), wavs, lap)

