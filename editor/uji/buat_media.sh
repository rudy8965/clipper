#!/usr/bin/env bash
# Membuat media uji untuk UjiFitur. Video sumber dibuat dengan perintah ffmpeg yang sama
# dengan aplikasi clipper (x264 crf 19, 30 fps, AAC 160k + loudnorm -> suara 96 kHz).
set -euo pipefail
T="${1:?folder tujuan}"
mkdir -p "$T"
cd "$T"
F="ffmpeg -v error -y"

# bahan mentah: gambar bergerak + suara
$F -f lavfi -i "testsrc2=s=1920x1080:r=30" -f lavfi -i "sine=f=330:r=44100,aformat=channel_layouts=stereo" \
   -t 12 -c:v libx264 -preset veryfast -crf 23 -c:a aac -b:a 128k mentah.mp4

# 1. hasil clipper: 1080x1920, persis argumen clipper.py
$F -ss 1.000 -t 9.000 -i mentah.mp4 \
   -filter_complex "[0:v]split=2[bg][fg];[bg]scale=1080:1920:force_original_aspect_ratio=increase,crop=1080:1920,gblur=sigma=40[bg2];[fg]scale=1080:-2[fg2];[bg2][fg2]overlay=(W-w)/2:(H-h)/2[v]" \
   -map "[v]" -map "0:a?" -r 30 -c:v libx264 -preset veryfast -crf 19 -pix_fmt yuv420p \
   -c:a aac -b:a 160k -af loudnorm=I=-14:TP=-1.5:LRA=11 -movflags +faststart sumber_clipper.mp4

# 2. video lanskap biasa 44,1 kHz
$F -i mentah.mp4 -t 8 -vf scale=1280:720 -r 30 -c:v libx264 -preset veryfast -crf 21 -pix_fmt yuv420p -c:a aac -b:a 128k sumber_lanskap.mp4

# 3. rekaman HP: 1920x1080 dengan rotasi 90, 48 kHz
$F -i mentah.mp4 -t 8 -r 30 -c:v libx264 -preset veryfast -crf 21 -pix_fmt yuv420p -c:a aac -ar 48000 -b:a 128k \
   -metadata:s:v:0 rotate=90 sumber_hp.mp4

# 4. tanpa suara
$F -i mentah.mp4 -t 8 -an -vf scale=1080:1920 -r 30 -c:v libx264 -preset veryfast -crf 21 -pix_fmt yuv420p sumber_bisu.mp4

# musik latar 44,1 kHz stereo (lebih pendek dari video supaya harus diulang)
$F -f lavfi -i "sine=f=523:r=44100,aformat=channel_layouts=stereo" -t 5 -c:a libmp3lame -b:a 192k musik.mp3
$F -f lavfi -i "sine=f=660:r=48000,aformat=channel_layouts=stereo" -t 20 -c:a aac -b:a 160k musik.m4a

# logo gambar transparan dan logo video
$F -f lavfi -i "color=c=red@0.0:s=400x200,format=rgba,drawbox=x=20:y=20:w=360:h=160:color=yellow@0.9:t=fill" -frames:v 1 logo.png
$F -f lavfi -i "testsrc=s=540x540:r=30" -t 3 -c:v libx264 -preset veryfast -pix_fmt yuv420p logo_video.mp4

# video akhiran: hasil clipper juga (96 kHz) dan versi tanpa suara
$F -f lavfi -i "smptebars=s=1080x1920:r=30" -f lavfi -i "sine=f=880:r=44100,aformat=channel_layouts=stereo" -t 4 \
   -c:v libx264 -preset veryfast -crf 19 -pix_fmt yuv420p -c:a aac -b:a 160k -af loudnorm=I=-14:TP=-1.5:LRA=11 akhiran.mp4
$F -f lavfi -i "smptebars=s=1280x720:r=25" -t 3 -an -c:v libx264 -preset veryfast -pix_fmt yuv420p akhiran_bisu.mp4

# foto untuk editor
$F -f lavfi -i "testsrc2=s=1200x1600" -frames:v 1 foto.jpg

# video polos abu-abu: untuk memeriksa teks dan subtitle terlihat di tempat dan waktu yang benar
$F -f lavfi -i "color=c=0x808080:s=1080x1920:r=30" -f lavfi -i "sine=f=300:r=44100,aformat=channel_layouts=stereo" -t 5 \
   -c:v libx264 -preset veryfast -crf 20 -pix_fmt yuv420p -c:a aac -b:a 128k sumber_polos.mp4

# suara orang berbicara bahasa Indonesia (espeak-ng) untuk subtitle otomatis
if command -v espeak-ng >/dev/null; then
  espeak-ng -v id -s 135 -w bicara.wav "Selamat pagi semua. Hari ini kita pergi ke pantai bersama keluarga. Airnya jernih sekali dan ombaknya tenang. Sampai jumpa besok."
  $F -f lavfi -i "color=c=0x406080:s=1080x1920:r=30" -i bicara.wav -shortest \
     -c:v libx264 -preset veryfast -crf 22 -pix_fmt yuv420p -c:a aac -b:a 128k -ar 44100 sumber_bicara.mp4
  rm -f bicara.wav
fi

# tahap 3: warna polos, belah dua, bingkai putih, gradasi waktu
S3="-c:v libx264 -preset veryfast -crf 18 -pix_fmt yuv420p -c:a aac -b:a 128k"
$F -f lavfi -i "color=c=0xE02020:s=720x1280:r=30" -f lavfi -i "sine=f=400:r=44100,aformat=channel_layouts=stereo" -t 2 $S3 sumber_merah.mp4
$F -f lavfi -i "color=c=0x2040E0:s=720x1280:r=30" -f lavfi -i "sine=f=500:r=44100,aformat=channel_layouts=stereo" -t 2 $S3 sumber_biru.mp4
$F -f lavfi -i "color=c=0xE02020:s=360x1280:r=30" -f lavfi -i "color=c=0x2040E0:s=360x1280:r=30" -f lavfi -i "sine=f=450:r=44100,aformat=channel_layouts=stereo" \
   -filter_complex "[0:v][1:v]hstack[v]" -map "[v]" -map 2:a -t 4 $S3 sumber_belah.mp4
$F -f lavfi -i "color=c=0x808080:s=720x1280:r=30" -f lavfi -i "sine=f=350:r=44100,aformat=channel_layouts=stereo" \
   -vf "drawbox=x=0:y=0:w=720:h=1280:color=white:t=60" -t 4 $S3 sumber_bingkai.mp4
$F -f lavfi -i "color=c=white:s=720x1280:r=30" -f lavfi -i "sine=f=600:r=44100,aformat=channel_layouts=stereo" \
   -vf "fade=in:0:120" -t 4 $S3 sumber_gradasi.mp4
$F -display_rotation:v:0 90 -i sumber_gradasi.mp4 -c copy sumber_gradasi_hp.mp4 2>/dev/null || $F -i sumber_gradasi.mp4 -c copy -metadata:s:v:0 rotate=90 sumber_gradasi_hp.mp4

# tahap 4: suara berbising, musik ketukan 120 BPM, latar hijau
$F -f lavfi -i "color=c=0x808080:s=720x1280:r=30" \
   -f lavfi -i "aevalsrc=0.5*sin(2*PI*440*t)*lt(mod(t\,2)\,1)|0.5*sin(2*PI*440*t)*lt(mod(t\,2)\,1):s=44100" \
   -f lavfi -i "anoisesrc=c=white:a=0.06:r=44100" \
   -filter_complex "[1:a][2:a]amix=inputs=2:normalize=0[a]" -map 0:v -map "[a]" -t 8 $S3 sumber_bising.mp4
$F -f lavfi -i "aevalsrc=0.9*sin(2*PI*900*t)*exp(-40*mod(t\,0.5))+0.5*sin(2*PI*80*t)*exp(-25*mod(t\,0.5)):s=44100:c=stereo" -t 12 -c:a libmp3lame -b:a 192k musik_ketukan.mp3
$F -f lavfi -i "color=c=0x00FF00:s=720x1280:r=30" -f lavfi -i "sine=f=520:r=44100,aformat=channel_layouts=stereo" \
   -vf "drawbox=x=260:y=540:w=200:h=200:color=0xE02020:t=fill" -t 4 $S3 sumber_hijau.mp4

rm -f mentah.mp4
for f in *; do echo "== $f"; ffprobe -v error -show_entries stream=codec_name,width,height,sample_rate,channels,duration -of compact "$f" || true; done
