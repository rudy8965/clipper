"""Membagi kalimat narasi yang belum jadi ke beberapa job paralel (maks 20)."""
import json, os
from vo_teks import baca, judul, menunggu

MAKS = 20
isi = []
for f in menunggu():
    suara, kal = baca(f)
    n = min(len(kal), MAKS)
    print(judul(f), suara, len(kal), "kalimat,", n, "job")
    for b in range(n):
        isi.append({"judul": judul(f), "bagian": b, "dari": n})
with open(os.environ["GITHUB_OUTPUT"], "a") as o:
    o.write("matrix=" + json.dumps({"include": isi}) + "\n")
    o.write("ada=" + ("true" if isi else "false") + "\n")
