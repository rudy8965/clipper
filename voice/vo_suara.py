"""Membuat suara untuk sebagian kalimat narasi.
Tiap kalimat dibuat sampai 3 kali; Whisper mendengar hasilnya dan
yang ucapannya paling cocok dengan teks yang dipakai."""
import difflib, json, os, re, sys, time
import soundfile as sf
import torch
from faster_whisper import WhisperModel
from omnivoice import OmniVoice, VoiceClonePrompt
from vo_teks import AKAR, baca

JUDUL, BAGIAN, DARI = sys.argv[1], int(sys.argv[2]), int(sys.argv[3])
PERCOBAAN = int(os.environ.get("PERCOBAAN", "3"))
LANGKAH = int(os.environ.get("LANGKAH", "64"))
CUKUP = float(os.environ.get("CUKUP", "0.98"))
torch.set_num_threads(os.cpu_count() or 4)

suara, kal = baca(os.path.join(AKAR, "narasi", JUDUL + ".txt"))
OUT = os.path.join(AKAR, "vo_kerja", JUDUL)
os.makedirs(OUT, exist_ok=True)

def rapi(s):
    s = re.sub(r"\[[a-z-]+\]", " ", s.lower())  # tag suara ([sigh] dll.) tidak diucapkan sebagai kata
    return " ".join(re.sub(r"[^0-9a-zà-ÿ]+", " ", s.lower()).split())

def skor(a, b):
    # dibandingkan per huruf: kata yang hilang turun banyak, ejaan beda tipis (gol/goal) turun sedikit
    return difflib.SequenceMatcher(None, rapi(a), rapi(b)).ratio()

prompt = {}
model = OmniVoice.from_pretrained("k2-fsa/OmniVoice", device_map="cpu", dtype=torch.float32)
asr = WhisperModel("medium", device="cpu", compute_type="int8")

for i, k in enumerate(kal):
    if i % DARI != BAGIAN:
        continue
    if k["suara"] not in prompt:
        prompt[k["suara"]] = VoiceClonePrompt.load(os.path.join(AKAR, "hasil2", f"{k['suara']}_suara.pt"))
    terbaik = None
    coba = []
    for c in range(PERCOBAAN):
        torch.manual_seed(1000 * i + c)
        t0 = time.time()
        ekstra = {"speed": k["kecepatan"]} if k.get("kecepatan") else {}
        audio = model.generate(text=k["teks"], language="id", voice_clone_prompt=prompt[k["suara"]],
                               num_step=LANGKAH, guidance_scale=2.0, **ekstra)
        wav = os.path.join(OUT, f"{i:03d}_coba{c}.wav")
        sf.write(wav, audio[0], 24000)
        segs, _ = asr.transcribe(wav, language="id", beam_size=5)
        dengar = " ".join(s.text.strip() for s in segs)
        s = round(skor(k["teks"], dengar), 3)
        coba.append({"coba": c, "skor": s, "terdengar": dengar, "detik_buat": round(time.time() - t0, 1)})
        print(f"[{i}] coba {c}: skor {s} | {dengar}", flush=True)
        if terbaik is None or s > terbaik[0]:
            terbaik = (s, wav)
        if s >= CUKUP:
            break
    os.replace(terbaik[1], os.path.join(OUT, f"{i:03d}.wav"))
    for f in os.listdir(OUT):
        if f.startswith(f"{i:03d}_coba"):
            os.remove(os.path.join(OUT, f))
    json.dump({"indeks": i, "suara": k["suara"], "kecepatan": k.get("kecepatan"), "jeda_sebelum": k.get("jeda_sebelum"), "teks": k["teks"], "skor_terpilih": terbaik[0], "percobaan": coba},
              open(os.path.join(OUT, f"{i:03d}.json"), "w", encoding="utf-8"), ensure_ascii=False, indent=2)
