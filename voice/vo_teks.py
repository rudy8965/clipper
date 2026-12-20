"""Membaca file narasi di voice/narasi/<judul>.txt.
Baris pertama: "suara: <nama>" (abah, arga, bunda, jaka, rina, rindi).
Sisanya: teks narasi. Baris kosong = jeda paragraf (lebih panjang).
Baris yang diawali [nama] dibacakan suara itu, misalnya: [abah] "Oke. Semua cari."""
import glob, os, re

AKAR = os.path.dirname(os.path.abspath(__file__))
SUARA = ["abah", "arga", "bunda", "jaka", "rina", "rindi"]

def baca(path):
    baris = open(path, encoding="utf-8").read().replace("\r", "").split("\n")
    m = re.match(r"\s*suara\s*:\s*(\w+)", baris[0], re.I)
    if not m or m.group(1).lower() not in SUARA:
        raise SystemExit(f"{path}: baris pertama harus 'suara: <{'/'.join(SUARA)}>'")
    suara = m.group(1).lower()
    if len(baris) > 1 and re.match(r"\s*mode\s*:\s*arahan", baris[1], re.I):
        return suara, baca_arahan(path, suara, baris[2:])
    teks = "\n".join(baris[1:]).strip()
    kalimat = []
    for par in re.split(r"\n\s*\n", teks):
        awal = bool(kalimat)
        for baris in par.split("\n"):
            baris = " ".join(baris.split())
            if not baris:
                continue
            # [nama] di awal baris = baris ini dibacakan suara lain (dialog), dibaca utuh
            t = re.match(r"\[(\w+)\]\s*(.*)", baris)
            if t:
                nama = t.group(1).lower()
                if nama not in SUARA:
                    raise SystemExit(f"{path}: suara [{nama}] tidak dikenal")
                potong, s_baris = [t.group(2)], nama
            else:
                # pisah setelah . ! ? … bila kalimat berikutnya mulai dengan huruf besar/angka
                potong = re.sub(r'([.!?…]+["”’)]*)\s+(?=["“‘(]?[A-Z0-9])', "\\1\n", baris).split("\n")
                s_baris = suara
            for k in potong:
                if k.strip():
                    kalimat.append({"teks": k.strip(), "suara": s_baris, "awal_paragraf": awal})
                    awal = False
    return suara, gabung_pendek(kalimat)

def jumlah_kata(t):
    return len(re.findall(r"\w+", t))

def gabung_pendek(kal, MIN=4, MAKS=int(os.environ.get("GABUNG_KATA", "28"))):
    """Kalimat sangat pendek (misal "Kosong.") sering salah diucapkan model,
    jadi digabung dengan kalimat di sebelahnya yang suaranya sama, dalam paragraf yang sama."""
    out = []
    for k in kal:
        k = dict(k)
        p = out[-1] if out else None
        bisa_ke_sebelum = (p and p["suara"] == k["suara"] and not k["awal_paragraf"]
                           and jumlah_kata(p["teks"]) + jumlah_kata(k["teks"]) <= MAKS)
        # kalimat bersuara sama dibacakan bersambung (sampai MAKS kata) supaya nadanya mengalir,
        # tidak terpotong-potong per kalimat
        if p and bisa_ke_sebelum:
            p["teks"] += " " + k["teks"]
            p.pop("_tunggu", None)
            continue
        if jumlah_kata(k["teks"]) < MIN:
            k["_tunggu"] = True  # coba gabung dengan kalimat berikutnya
        out.append(k)
    for k in out:
        k.pop("_tunggu", None)
    return out

def judul(path):
    return os.path.splitext(os.path.basename(path))[0]

def menunggu():
    """Narasi yang belum punya hasil di voice/voiceover."""
    out = []
    for f in sorted(glob.glob(os.path.join(AKAR, "narasi", "*.txt"))):
        if not os.path.exists(os.path.join(AKAR, "voiceover", judul(f) + ".mp3")):
            out.append(f)
    return out


def baca_arahan(path, suara, baris):
    """Mode arahan: tiap baris = satu bagian yang dibaca sekaligus.
    [nama] atau [nama 0.9] atau [0.9] di awal baris = suara dan kecepatan bicara (1.0 = normal).
    (jeda 0.8) di baris sendiri = panjang jeda (detik) sebelum bagian berikutnya.
    Tag suara model boleh dipakai di teks, misalnya [sigh], [laughter], [dissatisfaction-hnn]."""
    out, jeda = [], None
    for b in baris:
        b = " ".join(b.split())
        if not b:
            continue
        j = re.fullmatch(r"\(jeda\s+([0-9.]+)\)", b)
        if j:
            jeda = float(j.group(1))
            continue
        nama, cepat = suara, None
        t = re.match(r"\[([a-z]+)?\s*([0-9.]+)?\]\s*(.*)", b)
        if t and (t.group(1) in SUARA or (t.group(1) is None and t.group(2))):
            nama = t.group(1) or suara
            cepat = float(t.group(2)) if t.group(2) else None
            b = t.group(3)
        out.append({"teks": b, "suara": nama, "kecepatan": cepat, "jeda_sebelum": jeda, "awal_paragraf": False})
        jeda = None
    return out
