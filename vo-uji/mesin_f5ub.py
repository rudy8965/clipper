"""F5-TTS bahasa Indonesia dari program AITF Komdigi x UB (aitf-ub-b2-2026/ub-sr-01-tts), empat suara bawaan."""
import glob, os, time, traceback
import soundfile as sf
import torch
from huggingface_hub import snapshot_download, list_repo_files
from umum import KAL, OUT, gabung
torch.set_num_threads(os.cpu_count() or 4)
REPO = "aitf-ub-b2-2026/ub-sr-01-tts"
print("\n".join(list_repo_files(REPO)), flush=True)
d = snapshot_download(REPO, allow_patterns=["f5_tts/*", "f5_tts/**", "vocos_24khz/*", "vocos_24khz/**", "*.json", "*.md"])
for f in sorted(glob.glob(d + "/**", recursive=True)):
    if os.path.isfile(f): print(os.path.relpath(f, d), os.path.getsize(f), flush=True)
ckpt = (glob.glob(d + "/f5_tts/*.safetensors") + glob.glob(d + "/f5_tts/**/*.safetensors", recursive=True))[0]
vocab = (glob.glob(d + "/f5_tts/**/vocab*.txt", recursive=True) + glob.glob(d + "/**/vocab*.txt", recursive=True) + [""])[0]
vocos_dir = os.path.join(d, "vocos_24khz")
print("ckpt", ckpt, "vocab", vocab, flush=True)
from f5_tts.api import F5TTS
tts = None
for model in ("F5TTS_Base", "F5TTS_v1_Base"):
    for voc in ([vocab, ""] if vocab else [""]):
        for local in ((True, False) if os.path.isdir(vocos_dir) else (False,)):
            try:
                kw = dict(model=model, ckpt_file=ckpt, vocab_file=voc, device="cpu")
                if local: kw.update(vocoder_local_path=vocos_dir)
                t0 = time.time()
                tts = F5TTS(**kw)
                print("BERHASIL memuat:", model, voc, local, flush=True)
                muat = round(time.time() - t0, 1)
                break
            except Exception as e:
                print("gagal:", model, voc, local, repr(e)[:300], flush=True)
        if tts: break
    if tts: break
assert tts, "model tidak bisa dimuat"
refs = sorted(glob.glob(d + "/f5_tts/**/*.wav", recursive=True))
PILIH = os.environ.get("SUARA", "")
if PILIH: refs = [r for r in refs if os.path.basename(r).startswith(PILIH)]
NFE = int(os.environ.get("NFE", "16"))
print("referensi:", refs, flush=True)
for ref in refs:
    nama = os.path.splitext(os.path.basename(ref))[0]
    txt = os.path.splitext(ref)[0] + ".txt"
    ref_teks = open(txt, encoding="utf-8").read().strip() if os.path.exists(txt) else ""
    wavs, lap = [], {"mesin": "f5-tts ub-sr-01", "suara": nama, "detik_muat_model": muat, "kalimat": []}
    for i, k in enumerate(KAL):
        t1 = time.time()
        print("mulai", nama, i, flush=True)
        f = os.path.join(OUT, f"f5_{nama}_{i}.wav")
        try:
            tts.infer(ref_file=ref, ref_text=ref_teks, gen_text=k.replace("...", ","), file_wave=f, nfe_step=NFE, seed=7 + i)
        except Exception:
            traceback.print_exc(); continue
        wavs.append(f)
        lap["kalimat"].append({"teks": k, "detik_buat": round(time.time() - t1, 1)})
        print(nama, lap["kalimat"][-1], flush=True)
    if wavs: gabung("f5ub_" + nama, wavs, lap)
assert glob.glob(OUT + "/f5ub_*.mp3"), "tidak ada suara yang jadi"
