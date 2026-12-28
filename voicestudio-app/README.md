# VoiceStudio Arga

Aplikasi Android untuk membuat voice over dari naskah, sepenuhnya di HP tanpa internet, memakai mesin
VoiceStudio (Supertonic 3) dengan 10 narator bawaan (M1-M5, F1-F5).

- Naskah: tempel teks `Nama: kalimat` (dialog bertanda kutip juga dikenali). Angka dibaca jadi kata.
- Suara: tiap tokoh bebas memakai salah satu dari 10 narator, kecepatan 0,8x-1,3x, tombol dengar contoh.
- Hasil: putar per kalimat, buat ulang satu kalimat (intonasi lain), simpan M4A/WAV gabungan atau ZIP
  per kalimat (berisi juga `subtitle.srt`, `waktu.csv`, `naskah.txt`) ke `Download/VoiceStudio`.

Model diunduh saat rakit di GitHub Actions (`supertone-oss-archive/supertonic-3`, revisi terkunci) dan
dimasukkan ke APK. Lisensi kode contoh Supertonic: MIT. Lisensi model: OpenRAIL-M (berkas LICENSE ikut di APK).

Workflow `.github/workflows/voicestudio.yml`: unduh model -> uji unit + uji emulator (laporan, tangkapan
layar dan contoh suara ke cabang `claude/aplikasi-voicestudio-hasil-uji`) -> rakit APK -> rilis `voicestudio-uji`.
