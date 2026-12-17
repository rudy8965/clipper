# Clipper

Aplikasi Android yang mengubah video kompilasi YouTube (gaya Yourdudh) jadi klip TikTok vertikal 1080x1920:
kamera reaksi di atas (26%), meme di bawah, tanpa teks, ditutup close-up wajah sampai tepat sebelum video berikutnya mulai.

## Cara pakai di HP

1. Pasang APK (izinkan "instal dari sumber tidak dikenal").
2. Di aplikasi YouTube tekan **Bagikan → Clipper**, atau salin link lalu tekan **Tempel dari clipboard**.
3. Isi jumlah klip (0 = semua meme), tekan **Proses dari link**.
4. Klip tersimpan di galeri, folder `Movies/Clipper`. Tombol **Bagikan klip ke TikTok** dan **Salin hashtag** ada di bawah.

Kalau YouTube menolak unduhan, video yang sudah ada di HP bisa diproses lewat **Pilih video dari HP**.

## Isi repo

- `mesin/`: mesin clipper (Python). Sama untuk komputer dan HP: `python mesin/clipper.py VIDEO_ATAU_LINK`.
- `android/`: aplikasi Android (Java). Unduh pakai youtubedl-android (yt-dlp + ffmpeg), analisis dan potong pakai mesin di atas lewat Chaquopy (Python 3.8, numpy, OpenCV).
- `.github/workflows/apk.yml`: merakit APK otomatis setiap ada perubahan; hasilnya ada di tab Actions sebagai `clipper-apk`.
