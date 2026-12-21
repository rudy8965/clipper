# Racik: editor video Android

Aplikasi edit video bergaya editor modern, terpisah dari aplikasi Clipper. Video dan foto diambil dari galeri HP.

## Tahap 1 (sekarang)

- Ambil video dan foto dari galeri (banyak sekaligus), atau lewat pemilih bawaan HP.
- Timeline dengan gambar per klip, garis putar di tengah, cubit dua jari untuk memperbesar.
- Pangkas dengan menggeser tepi klip, Pisah di garis putar, Duplikat, Hapus, Urutan.
- Kecepatan 0.1x sampai 10x (jaga nada suara bisa dimatikan), Volume 0 sampai 200%, Putar 90°.
- Rasio 9:16, 1:1, 4:5, 3:4, 16:9 atau Asli; penuhi layar atau muat dengan latar hitam.
- Urung dan ulang, proyek tersimpan otomatis.
- Ekspor 480p sampai 4K, 24 sampai 60 fps, H.264 + AAC, tanpa tanda air, ke galeri (Movies/Racik).

Mesinnya Media3 (ExoPlayer untuk pratinjau, Transformer untuk ekspor), tampilannya Jetpack Compose.

## Edit massal

- Pilih banyak video sekaligus (ada Pilih semua), lalu atur satu resep: rasio dan isi layar (penuhi, muat, latar buram), potong awal/akhir dan durasi maksimal (ambil awal atau bagi jadi beberapa), kecepatan, suara asli dan musik latar, teks judul (teks sendiri atau nama berkas), logo, resolusi dan fps.
- Diproses di HP satu per satu oleh layanan latar (tetap jalan saat aplikasi ditinggal), dengan Jeda dan Batalkan. Hasil masuk galeri di Movies/Racik/Massal_<tanggal>.
- Resep tersimpan dan bisa dipakai lagi dari tab Massal.

## Tahap berikutnya

2. Teks, subtitle otomatis, musik.
3. Filter, transisi, stiker, overlay, latar buram.

## Merakit

APK dirakit oleh `.github/workflows/editor-apk.yml` setiap ada perubahan di `editor/`, lalu diterbitkan sebagai rilis uji `racik-uji`.
