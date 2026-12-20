# Voice over dari narasi

1. Buat file `voice/narasi/<judul>.txt`.
2. Baris pertama: `suara: bunda` (pilihan: abah, arga, bunda, jaka, rina, rindi).
3. Baris berikutnya: teks narasi. Baris kosong = jeda paragraf yang lebih panjang.
   Baris yang diawali `[abah]` (atau nama lain) dibacakan suara itu, untuk dialog.
4. Push ke cabang `claude/voice-kloning`. GitHub Actions membuat tiap kalimat sampai 3 kali,
   Whisper memilih yang ucapannya paling cocok, lalu semuanya digabung.
5. Hasil: `voice/voiceover/<judul>.mp3` dan laporan `voice/voiceover/<judul>.json`.

## Mode arahan (tempo dan jeda diatur sendiri)

Baris kedua `mode: arahan`. Tiap baris = satu bagian yang dibaca sekaligus.

- `[arga 0.9] teks` = suara Arga, sedikit lebih pelan (1.0 normal, 1.1 lebih cepat).
- `(jeda 0.8)` di baris sendiri = jeda lebih panjang sebelum bagian berikutnya.
- Tag suara model boleh dipakai: `[sigh]`, `[laughter]`, `[dissatisfaction-hnn]`, `[surprise-ah]`.

Saat digabung, tempo diratakan dan jeda janggal di tengah bagian dipangkas (pengaturan "rapat").
