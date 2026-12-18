"""Kloning suara dari rekaman di voice/rekaman memakai OmniVoice (k2-fsa).
Hasil: voice/hasil/{nama}_{kalimat}.mp3, referensi bersih, transkrip, prompt suara (.pt)."""
import glob, json, os, subprocess, sys, time
import soundfile as sf
import torch
from faster_whisper import WhisperModel
from omnivoice import OmniVoice

AKAR = os.path.dirname(os.path.abspath(__file__))
REK = os.path.join(AKAR, "rekaman")
OUT = os.path.join(AKAR, os.environ.get("HASIL", "hasil"))
REF_MIN = float(os.environ.get("REF_MIN", "6"))
REF_MAX = float(os.environ.get("REF_MAX", "12"))
LANGKAH = int(os.environ.get("LANGKAH", "32"))
os.makedirs(OUT, exist_ok=True)
torch.set_num_threads(os.cpu_count() or 4)

def ff(*a):
    subprocess.run(["ffmpeg", "-y", "-loglevel", "error", *a], check=True)

kalimat = [l.strip().split("|", 1) for l in open(os.path.join(AKAR, "kalimat.txt"), encoding="utf-8") if l.strip()]
asr = WhisperModel("medium", device="cpu", compute_type="int8")
ringkas = {}
refs = {}
PILIH = sys.argv[1] if len(sys.argv) > 1 else "*"
for f in sorted(glob.glob(os.path.join(REK, PILIH + ".mp3"))):
    nama = os.path.basename(f)[:-4]
    bersih = os.path.join(OUT, f"{nama}_bersih.wav")
    # bersihkan: buang dengung rendah, kurangi desis ringan, samakan volume
    ff("-i", f, "-af", "highpass=f=70,afftdn=nf=-30,loudnorm=I=-18:TP=-1.5:LRA=11", "-ac", "1", "-ar", "24000", bersih)
    segs, _ = asr.transcribe(bersih, language="id", beam_size=5, vad_filter=True)
    segs = list(segs)
    full = " ".join(s.text.strip() for s in segs)
    # referensi: potongan kalimat berurutan, REF_MIN sampai REF_MAX detik
    pilih = []
    for s in segs:
        if pilih and s.end - pilih[0].start > REF_MAX: break
        pilih.append(s)
        if s.end - pilih[0].start >= REF_MIN and s.text.strip()[-1:] in ".?!": break
    a, b = max(0, pilih[0].start - 0.1), pilih[-1].end + 0.15
    ref = os.path.join(OUT, f"{nama}_referensi.wav")
    ff("-i", bersih, "-ss", f"{a:.2f}", "-to", f"{b:.2f}", ref)
    rt = " ".join(s.text.strip() for s in pilih)
    refs[nama] = (ref, rt)
    ringkas[nama] = {"transkrip_penuh": full, "referensi_detik": round(b - a, 2), "teks_referensi": rt}
    print(nama, ringkas[nama], flush=True)
del asr

model = OmniVoice.from_pretrained("k2-fsa/OmniVoice", device_map="cpu", dtype=torch.float32)
for nama, (ref, rt) in refs.items():
    p = model.create_voice_clone_prompt(ref_audio=ref, ref_text=rt)
    p.save(os.path.join(OUT, f"{nama}_suara.pt"))
    for kunci, teks in kalimat:
        t0 = time.time()
        audio = model.generate(text=teks, language="id", voice_clone_prompt=p, num_step=LANGKAH, guidance_scale=2.0)
        wav = os.path.join(OUT, f"{nama}_{kunci}.wav")
        sf.write(wav, audio[0], 24000)
        ff("-i", wav, "-b:a", "192k", wav[:-4] + ".mp3")
        os.remove(wav)
        ringkas[nama][f"waktu_{kunci}_detik"] = round(time.time() - t0, 1)
        print(nama, kunci, "selesai", ringkas[nama][f"waktu_{kunci}_detik"], "s", flush=True)
for w in glob.glob(os.path.join(OUT, "*_bersih.wav")) + glob.glob(os.path.join(OUT, "*_referensi.wav")):
    ff("-i", w, "-b:a", "192k", w[:-4] + ".mp3"); os.remove(w)
json.dump(ringkas, open(os.path.join(OUT, f"ringkasan_{PILIH.replace('*', 'semua')}.json"), "w", encoding="utf-8"), ensure_ascii=False, indent=2)
