"""Jembatan dari aplikasi Android (Java) ke mesin clipper (mesin/clipper.py).

Java memanggil `jalankan(...)` setelah video ada di HP. Semua tulisan mesin (print)
diteruskan baris demi baris ke `penulis.baris(teks)` supaya tampil di layar aplikasi.
"""
import io
import os
import sys
import traceback


class _Tulis(io.TextIOBase):
    def __init__(self, penulis):
        self.penulis = penulis
        self.sisa = ""

    def write(self, s):
        self.sisa += s
        while "\n" in self.sisa:
            baris, self.sisa = self.sisa.split("\n", 1)
            if baris.strip():
                self.penulis.baris(baris)
        return len(s)

    def flush(self):
        pass


def jalankan(video, hasil, kerja, jumlah, ffmpeg, ld_path, penulis):
    """Kembalikan "" kalau berhasil, atau pesan galat."""
    os.environ["CLIPPER_FFMPEG"] = ffmpeg
    os.environ["CLIPPER_FFPROBE"] = "/tidak/ada/ffprobe"
    os.environ["CLIPPER_PRESET"] = "veryfast"
    os.environ["LD_LIBRARY_PATH"] = ld_path
    os.environ.setdefault("TMPDIR", kerja)

    lama_out, lama_err = sys.stdout, sys.stderr
    sys.stdout = sys.stderr = _Tulis(penulis)
    try:
        import clipper
        argv = ["clipper.py", video, "--hasil", hasil, "--kerja", kerja, "--nama", "clipper"]
        if int(jumlah) > 0:
            argv += ["--otomatis", str(int(jumlah))]
        sys.argv = argv
        clipper.main()
        return ""
    except SystemExit as e:
        if e.code in (None, 0):
            return ""
        return str(e.code)
    except Exception as e:  # noqa: BLE001
        traceback.print_exc()
        return "%s: %s" % (type(e).__name__, e)
    finally:
        sys.stdout.flush()
        sys.stdout, sys.stderr = lama_out, lama_err
