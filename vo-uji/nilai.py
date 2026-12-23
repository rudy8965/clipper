"""Ukur tiap contoh: UTMOS (perkiraan skor natural 1-5, dilatih dari penilaian manusia)
dan ketepatan ucapan (Whisper mendengar, dibandingkan dengan naskah)."""
import difflib, glob, json, os, re, subprocess
import torch, librosa
from faster_whisper import WhisperModel
AKAR = os.path.dirname(os.path.abspath(__file__))
NASKAH = " ".join(l.strip() for l in open(os.path.join(AKAR, "kalimat.txt"), encoding="utf-8") if l.strip())
utmos = torch.hub.load("tarepan/SpeechMOS:v1.2.0", "utmos22_strong", trust_repo=True)
asr = WhisperModel("medium", device="cpu", compute_type="int8")
def rapi(s): return " ".join(re.sub(r"[^0-9a-z]+", " ", s.lower()).split())
hasil = {}
for f in sorted(glob.glob(os.path.join(AKAR, "hasil", "*.mp3")) + glob.glob(os.path.join(AKAR, "rujukan", "*.mp3"))):
    nama = os.path.basename(f)
    if re.match(r"(edge|tmp)_\d", nama): continue
    wav, sr = librosa.load(f, sr=16000, mono=True)
    # UTMOS per potongan 10 detik, dirata-rata
    potong = [wav[i:i + 160000] for i in range(0, len(wav), 160000) if len(wav[i:i + 160000]) > 32000]
    skor = [float(utmos(torch.from_numpy(p).unsqueeze(0), 16000)) for p in potong]
    segs, _ = asr.transcribe(f, language="id", beam_size=5)
    dengar = " ".join(s.text.strip() for s in segs)
    tepat = None if "rujukan" in f else round(difflib.SequenceMatcher(None, rapi(NASKAH), rapi(dengar)).ratio(), 3)
    hasil[nama] = {"utmos": round(sum(skor) / len(skor), 2), "ketepatan_ucapan": tepat, "terdengar": dengar}
    print(nama, hasil[nama], flush=True)
json.dump(hasil, open(os.path.join(AKAR, "hasil", "nilai.json"), "w", encoding="utf-8"), ensure_ascii=False, indent=2)
