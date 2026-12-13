import base64
import math
import os
import struct
import subprocess
import time
import wave
import requests

API_KEY = os.environ.get("SARVAM_API_KEY", "").strip()
if not API_KEY:
    raise RuntimeError("SARVAM_API_KEY secret missing hai!")

API_URL = "https://api.sarvam.ai/text-to-speech"
OUT_ROOT = "app/src/main/assets/voices"

VOICES = {
    "female": "priya",
    "male": "shubh",
}

HINDI_NUMS = {
    1: "एक", 2: "दो", 3: "तीन", 4: "चार", 5: "पाँच",
    6: "छह", 7: "सात", 8: "आठ", 9: "नौ", 10: "दस",
    11: "ग्यारह", 12: "बारह", 13: "तेरह", 14: "चौदह", 15: "पंद्रह",
    16: "सोलह", 17: "सत्रह", 18: "अठारह", 19: "उन्नीस", 20: "बीस",
    21: "इक्कीस", 22: "बाईस", 23: "तेईस", 24: "चौबीस", 25: "पच्चीस",
    26: "छब्बीस", 27: "सत्ताईस", 28: "अट्ठाईस", 29: "उनतीस", 30: "तीस",
    31: "इकतीस", 32: "बत्तीस", 33: "तैंतीस", 34: "चौंतीस", 35: "पैंतीस",
    36: "छत्तीस", 37: "सैंतीस", 38: "अड़तीस", 39: "उनतालीस", 40: "चालीस",
    41: "इकतालीस", 42: "बयालीस", 43: "तैंतीस", 44: "चौवालीस", 45: "पैंतालीस",
    46: "छियालीस", 47: "सैंतालीस", 48: "अड़तीस", 49: "उनचास", 50: "पचास",
    51: "इक्यावन", 52: "बावन", 53: "तिरपन", 54: "चौवन", 55: "पचपन",
    56: "छप्पन", 57: "सत्तावन", 58: "अट्ठावन", 59: "उनसठ", 60: "साठ",
    61: "इकसठ", 62: "बासठ", 63: "तिरसठ", 64: "चौंसठ", 65: "पैंसठ",
    66: "छियासठ", 67: "सड़सठ", 68: "अड़सठ", 69: "उनहत्तर", 70: "सत्तर",
    71: "इकहत्तर", 72: "बहत्तर", 73: "तिहत्तर", 74: "चौहत्तर", 75: "पचहत्तर",
    76: "छिहत्तर", 77: "सतहत्तर", 78: "अठहत्तर", 79: "उनासी", 80: "अस्सी",
    81: "इक्यासी", 82: "बयासी", 83: "तिरासी", 84: "चौरासी", 85: "पचासी",
    86: "छियासी", 87: "सत्तासी", 88: "अट्ठासी", 89: "नवासी", 90: "नब्बे",
    91: "इक्यानवे", 92: "बानवे", 93: "तिरानवे", 94: "चौरानवे", 95: "पचानवे",
    96: "छियानवे", 97: "सत्तानवे", 98: "अट्ठानवे", 99: "निन्यानवे",
}

CLIPS = {f"n_{k}": v for k, v in HINDI_NUMS.items()}
CLIPS.update({
    "sau": "सौ",
    "hazaar": "हज़ार",
    "lakh": "लाख",
    "received": "रुपये प्राप्त हुए",
    "name_kalpesh": "कल्पेश पर",
    "name_rohit": "रोहित पर",
    "name_nobal_tools": "नोबल टूल्स पर",
    "name_mahesh": "महेश पर",
})


def generate_chime(mp3_path: str):
    if os.path.exists(mp3_path):
        return
    wav_path = mp3_path.replace(".mp3", ".wav")
    sr = 22050
    samples = []

    def add_tone(freq, duration_sec, decay=7.0):
        n = int(sr * duration_sec)
        for i in range(n):
            t = i / sr
            env = math.exp(-decay * t)
            val = (
                0.65 * math.sin(2 * math.pi * freq * t)
                + 0.25 * math.sin(2 * math.pi * (freq * 2) * t)
                + 0.10 * math.sin(2 * math.pi * (freq * 3) * t)
            ) * env
            samples.append(max(-1.0, min(1.0, val)))

    # Ting (E5) -> Tong (C5)
    add_tone(1318.5, 0.22, decay=8.5)
    add_tone(1046.5, 0.40, decay=5.5)

    with wave.open(wav_path, "w") as wf:
        wf.setnchannels(1)
        wf.setsampwidth(2)
        wf.setframerate(sr)
        for s in samples:
            wf.writeframes(struct.pack("<h", int(s * 30000)))

    subprocess.run(
        ["ffmpeg", "-y", "-i", wav_path, "-b:a", "64k", mp3_path],
        check=True,
        stdout=subprocess.DEVNULL,
        stderr=subprocess.DEVNULL,
    )
    os.remove(wav_path)


def fetch_clip(text: str, speaker: str, out_mp3: str):
    if os.path.exists(out_mp3):
        return
    payload = {
        "text": text,
        "target_language_code": "hi-IN",
        "speaker": speaker,
        "model": "bulbul:v3",
        "pace": 1.05,
    }
    headers = {
        "api-subscription-key": API_KEY,
        "Content-Type": "application/json",
    }

    for attempt in range(3):
        resp = requests.post(API_URL, json=payload, headers=headers, timeout=30)
        if resp.status_code in (400, 422) and "inputs" in resp.text.lower() and "text" in payload:
            payload.pop("text")
            payload["inputs"] = [text]
            resp = requests.post(API_URL, json=payload, headers=headers, timeout=30)

        if resp.status_code == 200:
            data = resp.json()
            audio_b64 = data["audios"][0]
            wav_path = out_mp3.replace(".mp3", ".wav")
            with open(wav_path, "wb") as f:
                f.write(base64.b64decode(audio_b64))

            # Trim silence + convert to compact MP3
            subprocess.run(
                [
                    "ffmpeg", "-y", "-i", wav_path,
                    "-af", "silenceremove=start_periods=1:start_threshold=-40dB:stop_periods=-1:stop_duration=0.05:stop_threshold=-40dB",
                    "-b:a", "48k", out_mp3,
                ],
                check=True,
                stdout=subprocess.DEVNULL,
                stderr=subprocess.DEVNULL,
            )
            os.remove(wav_path)
            return
        elif resp.status_code == 429:
            time.sleep(2.0 * (attempt + 1))
        else:
            raise RuntimeError(f"Sarvam API error {resp.status_code}: {resp.text}")

    raise RuntimeError(f"Failed after retries for {text}")


def main():
    os.makedirs(OUT_ROOT, exist_ok=True)
    generate_chime(os.path.join(OUT_ROOT, "chime.mp3"))

    for folder, speaker in VOICES.items():
        v_dir = os.path.join(OUT_ROOT, folder)
        os.makedirs(v_dir, exist_ok=True)
        print(f"Generating {folder} ({speaker})...")
        for key, hindi_text in CLIPS.items():
            out_mp3 = os.path.join(v_dir, f"{key}.mp3")
            fetch_clip(hindi_text, speaker, out_mp3)
            time.sleep(0.25)

    print("All voice clips generated successfully!")


if __name__ == "__main__":
    main()
