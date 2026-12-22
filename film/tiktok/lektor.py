"""Lektor z ElevenLabs dopasowany do filmu (tylko biblioteka standardowa + ffmpeg).

  export ELEVENLABS_API_KEY=...            (klucz: elevenlabs.io → Profile → API Keys)
  python lektor.py glosy                   lista głosów na koncie
  python lektor.py nagraj <voice_id> <kat> kwestie 01.mp3…10.mp3 + lektor.wav (ścieżka 29 s)
  python lektor.py zloz <kat>              tylko składa lektor.wav z gotowych 01.mp3…10.mp3 (np. pobranych ze strony ElevenLabs)
  python lektor.py napisy <plik.srt>       napisy do wgrania na TikToka

Kwestia, która nie mieści się w swoim oknie, jest nagrywana ponownie szybciej (parametr speed), a na końcu
najwyżej lekko przyspieszana (atempo), więc głos zawsze trafia w obraz."""
import json, os, subprocess, sys, urllib.error, urllib.request
from pathlib import Path
CFG = json.loads((Path(__file__).resolve().parent / "lektor.json").read_text(encoding="utf-8")); API = "https://api.elevenlabs.io"; MAX = 1.2

def call(path, body=None):
    key = os.environ.get("ELEVENLABS_API_KEY") or sys.exit("Ustaw zmienną ELEVENLABS_API_KEY.")
    r = urllib.request.Request(API + path, json.dumps(body).encode() if body else None, {"xi-api-key": key, "Content-Type": "application/json"})
    try: return urllib.request.urlopen(r, timeout=90).read()
    except urllib.error.HTTPError as e: sys.exit(f"ElevenLabs {e.code}: {e.read().decode(errors='replace')[:400]}")

TRIM = "silenceremove=start_periods=1:start_threshold=-45dB,areverse,silenceremove=start_periods=1:start_threshold=-45dB,areverse"
def dlugosc(f):   # długość samej mowy, bez ciszy na początku i końcu
    raw = subprocess.run(["ffmpeg", "-v", "error", "-i", str(f), "-af", TRIM, "-ac", "1", "-ar", "16000", "-f", "s16le", "-"], capture_output=True, check=True).stdout
    return len(raw) / 32000

def nagraj(voice, d):
    d = Path(d); d.mkdir(parents=True, exist_ok=True); L = CFG["kwestie"]
    for i, k in enumerate(L):
        okno, us, f = k["koniec"] - k["start"], dict(CFG["ustawienia_glosu"]), d / f"{k['id']}.mp3"
        for _ in range(3):
            body = {"text": k["tekst"], "model_id": CFG["model"], "voice_settings": us}
            if "v2" in CFG["model"]:   # kontekst sąsiednich kwestii = naturalna intonacja (modele v2)
                if i: body["previous_text"] = L[i - 1]["tekst"]
                if i + 1 < len(L): body["next_text"] = L[i + 1]["tekst"]
            f.write_bytes(call(f"/v1/text-to-speech/{voice}?output_format=mp3_44100_128", body)); x = dlugosc(f)
            if x <= okno or us["speed"] >= MAX: break
            us["speed"] = round(min(MAX, us["speed"] * x / okno + .02), 2)
        print(k["id"], f"{x:.2f} s / okno {okno:.2f} s, speed {us['speed']}")
    zloz(d)

def zloz(d):
    d = Path(d); ins, g, n = [], [], len(CFG["kwestie"])
    for i, k in enumerate(CFG["kwestie"]):
        f = d / f"{k['id']}.mp3"; f.exists() or sys.exit(f"Brak pliku {f}"); okno, x = k["koniec"] - k["start"], dlugosc(f); tempo = max(1, x / okno)
        if tempo > 1.15: print(f"UWAGA {k['id']}: mowa {x:.2f} s w oknie {okno:.2f} s – skróć tekst w lektor.json")
        ins += ["-i", str(f)]; ms = int(k["start"] * 1000)
        g.append(f"[{i}:a]{TRIM},atempo={tempo:.4f},aresample=48000,aformat=channel_layouts=mono,adelay={ms}[a{i}]")
    g = ";".join(g) + ";" + "".join(f"[a{i}]" for i in range(n)) + f"amix=inputs={n}:normalize=0,highpass=f=80,loudnorm=I=-16:TP=-2:LRA=7,aresample=48000,apad,atrim=0:29[o]"
    subprocess.run(["ffmpeg", "-v", "error", "-y", *ins, "-filter_complex", g, "-map", "[o]", str(d / "lektor.wav")], check=True); print("gotowe:", d / "lektor.wav")

def napisy(out):
    t = lambda s: f"00:00:{int(s):02d},{int(round(s % 1 * 1000)):03d}"
    Path(out).write_text("\n".join(f"{i}\n{t(k['start'])} --> {t(k['koniec'])}\n{k['napis']}\n" for i, k in enumerate(CFG["kwestie"], 1)), encoding="utf-8")

if __name__ == "__main__":
    a = sys.argv[1:] or sys.exit(__doc__)
    if a[0] == "glosy":
        for v in json.loads(call("/v1/voices"))["voices"]: print(v["voice_id"], v["name"], v.get("labels", {}))
    else: {"nagraj": nagraj, "zloz": zloz, "napisy": napisy}[a[0]](*a[1:])
