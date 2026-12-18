# Voice over dari narasi

1. Buat file `voice/narasi/<judul>.txt`.
2. Baris pertama: `suara: bunda` (pilihan: abah, arga, bunda, jaka, rina, rindi).
3. Baris berikutnya: teks narasi. Baris kosong = jeda paragraf yang lebih panjang.
   Baris yang diawali `[abah]` (atau nama lain) dibacakan suara itu, untuk dialog.
4. Push ke cabang `claude/voice-kloning`. GitHub Actions membuat tiap kalimat sampai 3 kali,
   Whisper memilih yang ucapannya paling cocok, lalu semuanya digabung.
5. Hasil: `voice/voiceover/<judul>.mp3` dan laporan `voice/voiceover/<judul>.json`.
