"""Chatterbox yang dilatih khusus bahasa Indonesia (grandhigh/Chatterbox-TTS-Indonesian, Apache 2.0)."""
import os, sys, time
import torch, torchaudio
from huggingface_hub import hf_hub_download
from safetensors.torch import load_file
from chatterbox.tts import ChatterboxTTS
from umum import KAL, OUT, gabung
torch.set_num_threads(os.cpu_count() or 4)
t0 = time.time()
model = ChatterboxTTS.from_pretrained(device="cpu")
ckpt = hf_hub_download(repo_id="grandhigh/Chatterbox-TTS-Indonesian", filename="t3_cfg.safetensors")
model.t3.load_state_dict(load_file(ckpt, device="cpu"))
muat = round(time.time() - t0, 1)
for ekspresi in (0.5, 0.8):
    wavs, lap = [], {"mesin": "chatterbox-indonesia", "ekspresi": ekspresi, "detik_muat_model": muat, "kalimat": []}
    for i, k in enumerate(KAL):
        torch.manual_seed(7 + i)
        t1 = time.time()
        wav = model.generate(k, exaggeration=ekspresi, cfg_weight=0.5)
        f = os.path.join(OUT, f"cb{int(ekspresi*10)}_{i}.wav")
        torchaudio.save(f, wav, model.sr)
        lap["kalimat"].append({"teks": k, "detik_buat": round(time.time() - t1, 1), "detik_suara": round(wav.shape[-1] / model.sr, 1)})
        print(lap["kalimat"][-1], flush=True)
    gabung(f"chatterbox_ekspresi{int(ekspresi*10)}", [os.path.join(OUT, f"cb{int(ekspresi*10)}_{i}.wav") for i in range(len(KAL))], lap)
