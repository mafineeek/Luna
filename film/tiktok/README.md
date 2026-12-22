# Luna – film na TikToka (9:16)

29 s, 1080×1920, 60 kl./s. Jedna ciągła kamera po prawdziwym oknie Luny: wszystkie ujęcia (`kadry/`) to zrzuty z działającej
aplikacji w skali 3×, a ekrany telefonu pochodzą z `mobile/fastlane`. Animowana jest kamera, przejścia między stanami i napisy.

| Plik | Co robi |
|---|---|
| `film.html`, `film.js` | kompozycja; otwarta w przeglądarce odtwarza podgląd. `SHOTS` – kamera, `CAPS` – napisy, `CUR` – kursor |
| `render.mjs` | klatki przez Playwright (z podklatkami do rozmycia ruchu) |
| `dzwiek.py` | muzyka 120 BPM (synteza) i efekty – oryginalne dźwięki interfejsu Luny |
| `montaz.py` | składa obraz i dźwięk (−14 LUFS); z lektorem muzyka sama się przycisza |
| `lektor.json`, `lektor.py` | tekst lektora z oknami czasowymi i nagranie w ElevenLabs |

## Render

```bash
pip install numpy pillow          # oraz ffmpeg, Node z Playwright i czcionka Inter
node render.mjs klatki            # WATKI=8 – więcej procesów
python dzwiek.py dzwiek
python montaz.py obraz klatki obraz.mp4
python montaz.py dzwiek obraz.mp4 dzwiek luna-tiktok.mp4
```

## Wersja z lektorem (ElevenLabs)

```bash
export ELEVENLABS_API_KEY=...
python lektor.py glosy                      # wybierz voice_id
python lektor.py nagraj <voice_id> vo       # 10 kwestii + vo/lektor.wav, dopasowane do obrazu
python montaz.py dzwiek obraz.mp4 dzwiek luna-tiktok-lektor.mp4 vo/lektor.wav
```

Zamiast `obraz.mp4` można podać gotowy `luna-tiktok.mp4` – bierze się z niego tylko obraz. Bez API: nagraj kwestie z `lektor.json`
na stronie ElevenLabs, zapisz jako `vo/01.mp3` … `vo/10.mp3` i uruchom `python lektor.py zloz vo`.
Model zmienisz w polu `model` (np. `eleven_v3`). „Ctrl+K” jest zapisane fonetycznie („Kontrol ka”). Napisy SRT: `python lektor.py napisy napisy.srt`.
