"""Składa klatki (uśrednia podklatki = rozmycie ruchu) i dźwięk w gotowy film.
python montaz.py obraz <klatki> <obraz.mp4>
python montaz.py dzwiek <obraz.mp4> <kat. z muzyka.wav i efekty.wav> <film.mp4> [lektor.wav]"""
import subprocess, sys
from concurrent.futures import ThreadPoolExecutor
from pathlib import Path
FPS, DUR = 60, 29

def obraz(src, out):
    import numpy as np
    from PIL import Image
    groups = {}
    for f in sorted(Path(src).glob("*_*.jpg")): groups.setdefault(f.name[:5], []).append(f)
    assert len(groups) == FPS * DUR, f"klatek: {len(groups)}, powinno być {FPS * DUR}"
    def one(k):
        ims = [np.asarray(Image.open(f), np.float32) for f in groups[k]]
        if len(ims) == 1: return ims[0].astype(np.uint8).tobytes()
        s = sum((i / 255) ** 2.2 for i in ims) / len(ims)                 # uśrednianie w świetle liniowym
        return (s ** (1 / 2.2) * 255 + .5).astype(np.uint8).tobytes()
    ff = subprocess.Popen(["ffmpeg", "-v", "error", "-y", "-f", "rawvideo", "-pix_fmt", "rgb24", "-s", "1080x1920", "-r", str(FPS), "-i", "-",
        "-vf", "noise=alls=3:allf=t,scale=out_color_matrix=bt709:out_range=tv,format=yuv420p", "-c:v", "libx264", "-preset", "medium", "-crf", "15", "-maxrate", "24M", "-bufsize", "48M",
        "-colorspace", "bt709", "-color_primaries", "bt709", "-color_trc", "bt709", "-movflags", "+faststart", out], stdin=subprocess.PIPE)
    ks = sorted(groups)
    with ThreadPoolExecutor(4) as ex:
        for a in range(0, len(ks), 16):
            for b in ex.map(one, ks[a:a + 16]): ff.stdin.write(b)
    ff.stdin.close(); assert ff.wait() == 0

def dzwiek(film, d, out, vo=None):
    ins = ["-i", film, "-i", f"{d}/muzyka.wav", "-i", f"{d}/efekty.wav"]
    if vo:   # muzyka i efekty same ustępują głosowi
        ins += ["-i", vo]
        g = ("[3:a]aformat=channel_layouts=stereo,apad,atrim=0:29,asplit=3[v][k1][k2];[1:a]volume=0.75[m0];[2:a]volume=0.7[f0];"
             "[m0][k1]sidechaincompress=threshold=0.02:ratio=7:attack=15:release=280[m];[f0][k2]sidechaincompress=threshold=0.03:ratio=3:attack=10:release=180[f];"
             "[m][f][v]amix=inputs=3:normalize=0")
    else: g = "[1:a][2:a]amix=inputs=2:normalize=0"
    g += ",loudnorm=I=-14:TP=-1.2:LRA=9,aresample=48000,atrim=0:29[a]"
    subprocess.run(["ffmpeg", "-v", "error", "-y", *ins, "-filter_complex", g, "-map", "0:v", "-map", "[a]", "-c:v", "copy", "-c:a", "aac", "-b:a", "256k", "-movflags", "+faststart", out], check=True)

if __name__ == "__main__": {"obraz": obraz, "dzwiek": dzwiek}[sys.argv[1]](*sys.argv[2:])
