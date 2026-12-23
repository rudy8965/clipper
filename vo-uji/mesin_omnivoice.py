"""OmniVoice (k2-fsa) tanpa kloning: suara dirancang dari deskripsi, bukan dari rekaman orang."""
import inspect, os, time
import soundfile as sf
import torch
from omnivoice import OmniVoice
from umum import KAL, OUT, gabung
torch.set_num_threads(os.cpu_count() or 4)
t0 = time.time()
model = OmniVoice.from_pretrained("k2-fsa/OmniVoice", device_map="cpu", dtype=torch.float32)
muat = round(time.time() - t0, 1)
param = inspect.signature(model.generate).parameters
print("parameter generate:", list(param), flush=True)
ekstra = {}
if "instruct" in param:
    ekstra["instruct"] = "female, young adult, warm storytelling narrator"
wavs, lap = [], {"mesin": "omnivoice", "ekstra": ekstra, "detik_muat_model": muat, "kalimat": []}
for i, k in enumerate(KAL):
    torch.manual_seed(11 + i)
    t1 = time.time()
    audio = model.generate(text=k, language="id", num_step=32, guidance_scale=2.0, **ekstra)
    f = os.path.join(OUT, f"omni_{i}.wav")
    sf.write(f, audio[0], 24000)
    wavs.append(f)
    lap["kalimat"].append({"teks": k, "detik_buat": round(time.time() - t1, 1)})
    print(lap["kalimat"][-1], flush=True)
gabung("omnivoice", wavs, lap)
