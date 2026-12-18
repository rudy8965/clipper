"""Cari sendiri letak jendela kamera dan kotak meme di video sumber.

Tiap video Yourdudh bisa punya tata letak berbeda (jendela kamera lebih sempit, meme di
tempat lain). Tata letak tetap dari satu video contoh membuat klip berisi pita hitam atau
potongan latar. Di sini letaknya dicari dari gambar:

- Jendela kamera: wajah yang muncul di tempat yang sama di hampir semua bingkai bagian
  meme, lalu dicari persegi terbesar di sekitar wajah yang keempat sisinya berupa garis
  tepi diam (tepi yang sama di semua bingkai).
- Kotak meme (per bagian meme): daerah tajam (latar buram punya tepi sedikit) di luar
  jendela kamera, lalu tiap sisinya ditempelkan ke garis tepi diam terdekat bagian itu.

Semua koordinat di sini dalam bingkai analisis (lebar LEBAR_ANALISIS), kecuali disebut lain.
"""
from __future__ import annotations

from pathlib import Path

import numpy as np

AMBANG_GARIS = 28.0     # kekuatan tepi (Sobel) minimal untuk dianggap garis
ISI_GARIS = 0.6         # bagian sisi yang harus bergaris supaya dianggap tepi jendela


def _abu(f):
    import cv2
    return cv2.cvtColor(f, cv2.COLOR_BGR2GRAY).astype(np.float32)


def gradien_diam(bingkai: list) -> tuple[np.ndarray, np.ndarray]:
    """Median |dI/dx| dan |dI/dy| dari banyak bingkai: hanya tepi yang tidak bergerak yang tersisa."""
    import cv2
    g = [_abu(f) for f in bingkai]
    gx = np.median([np.abs(cv2.Sobel(x, cv2.CV_32F, 1, 0, ksize=3)) for x in g], axis=0)
    gy = np.median([np.abs(cv2.Sobel(x, cv2.CV_32F, 0, 1, ksize=3)) for x in g], axis=0)
    return gx, gy


def _isi_tegak(gx, x, y0, y1):
    """Bagian baris y0..y1 yang bergaris di kolom x (boleh meleset 1 piksel)."""
    W = gx.shape[1]
    if x <= 0 or x >= W - 1:
        return 1.0  # tepi bingkai selalu dianggap batas
    y0, y1 = max(0, int(y0)), min(gx.shape[0], int(y1))
    if y1 - y0 < 4:
        return 0.0
    k = gx[y0:y1, max(0, x - 1):x + 2].max(axis=1)
    return float((k > AMBANG_GARIS).mean())


def _isi_datar(gy, y, x0, x1):
    H = gy.shape[0]
    if y <= 0 or y >= H - 1:
        return 1.0
    x0, x1 = max(0, int(x0)), min(gy.shape[1], int(x1))
    if x1 - x0 < 4:
        return 0.0
    k = gy[max(0, y - 1):y + 2, x0:x1].max(axis=0)
    return float((k > AMBANG_GARIS).mean())


def _calon(skor: np.ndarray, ambang: float) -> list[int]:
    """Posisi puncak skor garis (satu per kelompok berdekatan)."""
    idx = np.flatnonzero(skor >= ambang)
    hasil, kelompok = [], []
    for i in idx:
        if kelompok and i - kelompok[-1] > 2:
            hasil.append(max(kelompok, key=lambda j: skor[j]))
            kelompok = []
        kelompok.append(i)
    if kelompok:
        hasil.append(max(kelompok, key=lambda j: skor[j]))
    return [int(i) for i in hasil]


def wajah_tetap(bingkai: list) -> tuple[float, float, float] | None:
    """Wajah yang muncul di tempat yang sama di banyak bingkai: (cx, cy, ukuran)."""
    import cv2
    from clipper import detektor_wajah
    det = detektor_wajah()
    semua = []
    for i, f in enumerate(bingkai):
        g = cv2.cvtColor(f, cv2.COLOR_BGR2GRAY)
        for (x, y, w, h) in det.detectMultiScale(g, 1.1, 5, minSize=(24, 24)):
            semua.append((i, x + w / 2, y + h / 2, float(w)))
    if not semua:
        return None
    a = np.array(semua)
    terbaik, skor_terbaik = None, 0
    for _, cx, cy, s in semua:
        dekat = (np.hypot(a[:, 1] - cx, a[:, 2] - cy) < 0.6 * s) & (a[:, 3] > 0.6 * s) & (a[:, 3] < 1.6 * s)
        n = len(set(a[dekat, 0].astype(int)))  # banyak bingkai berbeda, bukan banyak deteksi
        if n > skor_terbaik:
            skor_terbaik, terbaik = n, dekat
    if skor_terbaik < max(3, 0.35 * len(bingkai)):
        return None
    m = np.median(a[terbaik], axis=0)
    return float(m[1]), float(m[2]), float(m[3])


def peta_tajam(bingkai: list) -> np.ndarray:
    """Rata-rata kepadatan tepi (Laplacian), dihaluskan: latar buram rendah, isi kamera/meme tinggi."""
    import cv2
    lap = np.mean([np.abs(cv2.Laplacian(_abu(f), cv2.CV_32F)) for f in bingkai], axis=0)
    return cv2.blur(lap, (15, 15))


def jendela_kamera(bingkai: list, wajah: tuple[float, float, float]) -> tuple[int, int, int, int] | None:
    """Persegi terbesar di sekitar wajah yang keempat sisinya garis tepi diam dan isinya tidak buram:
    (x0, y0, x1, y1)."""
    gx, gy = gradien_diam(bingkai)
    tajam = peta_tajam(bingkai)
    # isi jendela kamera hampir diam antar bagian meme (studio yang sama), isi meme selalu berganti
    import cv2
    gerak = np.array([cv2.blur(_abu(f), (5, 5)) for f in bingkai]).std(axis=0) > 25
    H, W = gx.shape
    cx, cy, s = wajah
    # calon garis tegak dari pita setinggi wajah, calon garis datar dari pita selebar wajah
    pita_y = slice(int(max(0, cy - s)), int(min(H, cy + s)))
    pita_x = slice(int(max(0, cx - s)), int(min(W, cx + s)))
    sk_x = (np.maximum.reduce([np.roll(gx[pita_y], d, axis=1) for d in (-1, 0, 1)]) > AMBANG_GARIS).mean(axis=0)
    sk_y = (np.maximum.reduce([np.roll(gy[:, pita_x], d, axis=0) for d in (-1, 0, 1)]) > AMBANG_GARIS).mean(axis=1)
    kiri = [0] + [x for x in _calon(sk_x, 0.5) if 2 < x < cx - 0.7 * s]
    kanan = [x for x in _calon(sk_x, 0.5) if cx + 0.7 * s < x < W - 3] + [W]
    atas = [0] + [y for y in _calon(sk_y, 0.5) if 2 < y < cy - 0.8 * s]
    bawah = [y for y in _calon(sk_y, 0.5) if cy + 0.8 * s < y < H - 3] + [H]
    terbaik, luas_terbaik = None, 0
    for x0 in kiri:
        for x1 in kanan:
            for y0 in atas:
                for y1 in bawah:
                    if (x0, x1, y0, y1) == (0, W, 0, H):
                        continue  # seluruh layar bukan jendela kamera
                    if min(_isi_tegak(gx, x0, y0, y1), _isi_tegak(gx, x1, y0, y1),
                           _isi_datar(gy, y0, x0, x1), _isi_datar(gy, y1, x0, x1)) < ISI_GARIS:
                        continue
                    luas = (x1 - x0) * (y1 - y0)
                    if luas <= luas_terbaik:
                        continue
                    # jendela kamera tidak berisi latar buram: hampir semua isinya tajam
                    isi = tajam[y0:y1, x0:x1]
                    batas = max(2.0, 0.25 * float(np.median(tajam[int(cy - s / 2):int(cy + s / 2),
                                                                   int(cx - s / 2):int(cx + s / 2)])))
                    if (isi < batas).mean() > 0.12:
                        continue
                    if gerak[y0:y1, x0:x1].mean() > 0.45:
                        continue
                    if True:
                        terbaik, luas_terbaik = (x0, y0, x1, y1), luas
    return terbaik


def kotak_meme(bingkai: list, kamera: tuple[int, int, int, int] | None) -> tuple[int, int, int, int] | None:
    """Kotak meme (x0, y0, x1, y1) di bingkai satu bagian meme, di luar jendela kamera."""
    import cv2
    lap = np.mean([np.abs(cv2.Laplacian(_abu(f), cv2.CV_32F)) for f in bingkai], axis=0)
    H, W = lap.shape
    tajam = cv2.blur(lap, (7, 7))
    if kamera:
        x0, y0, x1, y1 = kamera
        tajam[max(0, y0 - 3):y1 + 3, max(0, x0 - 3):x1 + 3] = 0
    # ambang di antara latar buram dan isi tajam
    nilai = tajam[tajam > 0]
    if not len(nilai):
        return None
    ambang = max(3.0, 0.35 * float(np.percentile(nilai, 95)))
    topeng = (tajam > ambang).astype(np.uint8)
    topeng = cv2.morphologyEx(topeng, cv2.MORPH_CLOSE, np.ones((15, 15), np.uint8))
    n, lab, stat, _ = cv2.connectedComponentsWithStats(topeng)
    if n < 2:
        return None
    i = 1 + int(np.argmax(stat[1:, cv2.CC_STAT_AREA]))
    x, y, w, h = stat[i, :4]
    if w < 0.12 * W or h < 0.25 * H:
        return None
    x0, y0, x1, y1 = int(x), int(y), int(x + w), int(y + h)
    # tempelkan tiap sisi ke garis tepi diam terdekat (tepi meme, bingkai warna, pita hitam)
    gx, gy = gradien_diam(bingkai)
    rentang = 10

    def tempel_x(x, a, b):
        terbaik, sk = x, 0.0
        for c in range(max(0, x - rentang), min(W, x + rentang + 1)):
            v = _isi_tegak(gx, c, a, b) if 0 < c < W - 1 else 0.0
            if v > sk:
                terbaik, sk = c, v
        return terbaik if sk >= 0.5 else x

    def tempel_y(y, a, b):
        terbaik, sk = y, 0.0
        for c in range(max(0, y - rentang), min(H, y + rentang + 1)):
            v = _isi_datar(gy, c, a, b) if 0 < c < H - 1 else 0.0
            if v > sk:
                terbaik, sk = c, v
        return terbaik if sk >= 0.5 else y

    x0 = tempel_x(x0, y0, y1)
    x1 = tempel_x(x1, y0, y1)
    y0 = tempel_y(y0, x0, x1)
    y1 = tempel_y(y1, x0, x1)
    if kamera:  # jangan masuk ke jendela kamera
        kx0, ky0, kx1, ky1 = kamera
        if ky0 < y1 and ky1 > y0:
            if kx1 <= (x0 + x1) / 2 and x0 < kx1:
                x0 = kx1
            elif kx0 >= (x0 + x1) / 2 and x1 > kx0:
                x1 = kx0
    return x0, y0, x1, y1


def ciut(kotak, piksel: int):
    """Kecilkan kotak beberapa piksel ke dalam supaya garis tepi dan latar tidak ikut terpotong."""
    x0, y0, x1, y1 = kotak
    return x0 + piksel, y0 + piksel, x1 - piksel, y1 - piksel


def buang_bingkai(bingkai: list, kotak: tuple[int, int, int, int]) -> tuple[int, int, int, int]:
    """Buang bingkai warna polos (mis. pinggiran ungu) di tepi kotak meme, termasuk bagian bawah/atas
    berwarna sama yang berisi tulisan kecil (nama akun). Pita hitam polos ikut terbuang."""
    x0, y0, x1, y1 = kotak
    st = np.array([f[y0:y1, x0:x1].astype(np.float32) for f in bingkai])
    med = np.median(st, axis=0)            # bingkai diam -> tetap terlihat di median
    diam = st.std(axis=0).mean(axis=2) < 10
    h, w = med.shape[:2]
    if h < 20 or w < 20:
        return kotak

    def polos(garis, d, isi=0.93):  # satu warna (boleh sedikit tulisan) dan tidak bergerak
        c = np.median(garis, axis=0)
        return d.mean() > 0.85 and (np.abs(garis - c).sum(axis=1) < 45).mean() > isi

    def polos_kolom(c):  # halus dari atas ke bawah (boleh bergradasi gelap), tidak bergerak
        kol = med[:, c]
        halus = (np.abs(np.diff(kol, axis=0)).sum(axis=1) < 14).mean()
        return diam[:, c].mean() > 0.85 and halus > 0.93

    def mulai(langkah, awal):  # garis paling tepi bisa campuran warna, lewati sampai 2 piksel
        for i in range(3):
            if polos_kolom(awal + langkah * i):
                return awal + langkah * i
        return None

    kiri, k = 0, mulai(1, 0)
    if k is not None:
        kiri = k
        while kiri < w * 0.25 and polos_kolom(kiri):
            kiri += 1
    kanan, k = w, mulai(-1, w - 1)
    if k is not None:
        kanan = k + 1
        while kanan > w * 0.75 and polos_kolom(kanan - 1):
            kanan -= 1
        kanan = kanan if kanan < w - 2 else w
    # bingkai sungguhan berakhir di garis tepi diam yang lurus dari atas ke bawah
    import cv2
    gxk = np.median([np.abs(cv2.Sobel(_abu(f[y0:y1, x0:x1]), cv2.CV_32F, 1, 0, ksize=3)) for f in bingkai], axis=0)
    if kiri and _isi_tegak(gxk, kiri, 0, h) < 0.6:
        kiri = 0
    if kanan < w and _isi_tegak(gxk, kanan, 0, h) < 0.6:
        kanan = w
    warna = []
    if kiri >= 4:
        warna.append(np.median(med[:, :kiri].reshape(-1, 3), axis=0))
    if w - kanan >= 4:
        warna.append(np.median(med[:, kanan:].reshape(-1, 3), axis=0))

    def buang(r):
        bar = med[r, kiri:kanan]
        if warna:  # baris berwarna bingkai di baris itu juga (boleh ada nama akun / tulisan kecil)
            lokal = [np.median(med[r, :kiri], axis=0)] if kiri >= 4 else []
            lokal += [np.median(med[r, kanan:], axis=0)] if w - kanan >= 4 else []
            jarak = np.min([np.abs(bar - c).sum(axis=1) for c in lokal], axis=0)
            if diam[r, kiri:kanan].mean() > 0.8 and (jarak < 60).mean() > 0.6:
                return True
        # pita hitam polos tanpa tulisan
        return float(np.median(bar)) < 35 and polos(bar, diam[r, kiri:kanan], 0.985)

    atas = 0
    while atas < h * 0.3 and buang(atas):
        atas += 1
    bawah = h
    while bawah > h * 0.7 and buang(bawah - 1):
        bawah -= 1
    return x0 + kiri, y0 + atas, x0 + kanan, y0 + bawah


def rapikan_templat(bingkai: list, kotak: tuple[int, int, int, int]) -> tuple[int, int, int, int]:
    """Kalau jendela kamera tidak ketemu: tempelkan tiap sisi kotak templat ke garis tepi diam
    terdekat (tepi jendela kamera yang sebenarnya), supaya potongan kamera dan meme tidak meleset."""
    gx, gy = gradien_diam(bingkai)
    H, W = gx.shape
    x0, y0, x1, y1 = kotak
    rx, ry = max(8, int(0.15 * (x1 - x0))), max(8, int(0.15 * (y1 - y0)))

    def tegak(x):
        terbaik, sk = x, 0.0
        for c in range(max(1, x - rx), min(W - 1, x + rx + 1)):
            v = _isi_tegak(gx, c, y0, y1)
            if v > sk + 1e-6 or (abs(v - sk) < 1e-6 and abs(c - x) < abs(terbaik - x)):
                terbaik, sk = c, v
        return terbaik if sk >= ISI_GARIS else x

    def datar(y, a, b):
        terbaik, sk = y, 0.0
        for c in range(max(1, y - ry), min(H - 1, y + ry + 1)):
            v = _isi_datar(gy, c, a, b)
            if v > sk + 1e-6 or (abs(v - sk) < 1e-6 and abs(c - y) < abs(terbaik - y)):
                terbaik, sk = c, v
        # tepi atas/bawah jendela kamera sering kurang kontras (latar gelap di atas kamera gelap)
        return terbaik if sk >= 0.35 else y

    nx0 = x0 if x0 <= 2 else tegak(x0)
    nx1 = x1 if x1 >= W - 2 else tegak(x1)
    ny0 = y0 if y0 <= 2 else datar(y0, nx0, nx1)
    ny1 = y1 if y1 >= H - 2 else datar(y1, nx0, nx1)
    if nx1 - nx0 < 0.5 * (x1 - x0) or ny1 - ny0 < 0.5 * (y1 - y0):
        return kotak
    return nx0, ny0, nx1, ny1


def pilih_kamera(ketemu, templat):
    """Jendela kamera yang ketemu bisa terlalu sempit kalau di dalamnya ada garis tegak diam
    (panel dinding bergaris, tepi monitor). Kalau jendela itu ada di dalam templat yang sudah
    dirapikan dan jauh lebih kecil, pakai templat itu."""
    if not ketemu:
        return templat
    kx0, ky0, kx1, ky1 = ketemu
    tx0, ty0, tx1, ty1 = templat
    tol_x, tol_y = 0.06 * (tx1 - tx0), 0.06 * (ty1 - ty0)
    di_dalam = kx0 >= tx0 - tol_x and kx1 <= tx1 + tol_x and ky0 >= ty0 - tol_y and ky1 <= ty1 + tol_y
    luas_k = (kx1 - kx0) * (ky1 - ky0)
    luas_t = (tx1 - tx0) * (ty1 - ty0)
    if di_dalam and luas_k < 0.93 * luas_t:
        return templat
    return ketemu


def sisi_kuat(bingkai: list, kotak) -> bool:
    """Semua sisi kotak yang tidak di tepi bingkai berupa garis diam yang jelas."""
    gx, gy = gradien_diam(bingkai)
    H, W = gx.shape
    x0, y0, x1, y1 = kotak
    if x0 > 2 and _isi_tegak(gx, x0, y0, y1) < 0.9:
        return False
    if x1 < W - 2 and _isi_tegak(gx, x1, y0, y1) < 0.9:
        return False
    if y0 > 2 and _isi_datar(gy, y0, x0, x1) < 0.35:
        return False
    if y1 < H - 2 and _isi_datar(gy, y1, x0, x1) < 0.35:
        return False
    return True
