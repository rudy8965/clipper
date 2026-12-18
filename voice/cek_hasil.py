"""Salin ulang contoh suara dengan Whisper untuk cek kata yang diucapkan."""
import glob, json, os
from faster_whisper import WhisperModel
m = WhisperModel("medium", device="cpu", compute_type="int8")
out = {}
for f in sorted(glob.glob("voice/hasil2/*_horor.mp3") + glob.glob("voice/hasil2/*_keluarga.mp3")):
    segs, _ = m.transcribe(f, language="id", beam_size=5)
    out[os.path.basename(f)] = " ".join(s.text.strip() for s in segs)
    print(os.path.basename(f), "|", out[os.path.basename(f)], flush=True)
json.dump(out, open("voice/hasil2/cek_whisper.json", "w", encoding="utf-8"), ensure_ascii=False, indent=2)
