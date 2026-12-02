<div align="center">

<img src="branding/aura-icon-preview.png" alt="Aura logo" width="160">

# Aura Jarvis

### A real personal AI assistant that lives in your smart glasses and your phone

Say "Aura". She listens through the glasses microphone, sees through their camera, answers in a natural voice in your ear and acts on your phone: calendar, messages, e-mail, apps, files, the web. She remembers you, learns from use and fixes herself when something gets stuck.

[![MIT License](https://img.shields.io/badge/license-MIT-green.svg)](LICENSE)
![Android 8+](https://img.shields.io/badge/Android-8.0%2B-3DDC84?logo=android&logoColor=white)
![Kotlin](https://img.shields.io/badge/Kotlin-2.0-7F52FF?logo=kotlin&logoColor=white)
![Jetpack Compose](https://img.shields.io/badge/Jetpack%20Compose-Material%203-4285F4)
![Tests](https://img.shields.io/badge/tests-103%20passing-brightgreen)
[![Build](https://github.com/m4rkdevbr/aura-jarvis/actions/workflows/android.yml/badge.svg)](https://github.com/m4rkdevbr/aura-jarvis/actions/workflows/android.yml)

**English** · [Português](README.md) · [Architecture](docs/ARQUITETURA.md) · [Features](docs/FUNCIONALIDADES.md) · [Glasses protocol](docs/PROTOCOLO-OCULOS.md) · [Roadmap](docs/ROADMAP.md) · [Build](docs/COMPILAR.md)

</div>

---

## Why Aura exists

Today's assistants are trapped behind a screen: take the phone out, unlock it, open an app, type. Camera smart glasses change that. The assistant can sit on your face, see what you see and talk only to you.

But the software that ships with these glasses is limited. It takes photos, answers one question at a time and forgets everything. Aura is what those glasses can be: **a personal, mobile Jarvis** that holds a real conversation, sees, remembers, acts on your phone and takes the initiative when it matters. And it is open source.

## What she does today

| | |
|---|---|
| **Real voice conversation** | Say "Aura" and talk like on a phone call, interrupting at any time. Natural voice (Gemini Live), routed through the glasses like a Bluetooth headset, with no beeps. Sessions have no time limit: Aura reconnects silently before the server's 58-minute cutoff. |
| **Sees through the glasses** | "Aura, what am I looking at?" takes a photo with the glasses, reads text and describes the scene. "Look mode" streams frames every few seconds during the conversation. |
| **Acts on the phone** | Calendar, reminders, alarms, timers, contacts, calls, SMS, WhatsApp, Telegram, e-mail (IMAP/SMTP), files, screen reading, opening apps, searching and playing on YouTube, Spotify and Maps. |
| **Remembers and learns** | On-device long-term memory. After each conversation she stores facts about you, how you like her to act and lessons from what went wrong. |
| **Thinks with method** | 20 reasoning frameworks (5 whys, Eisenhower, pre-mortem, decision matrix, six hats and more) applied behind the scenes to problems and decisions. |
| **Takes the initiative** | Morning briefing, reminders before each meeting with place and route, evening preview, important messages read aloud, low battery alerts. All respecting quiet hours. |
| **Heals herself** | Every 30 seconds she checks glasses, Bluetooth, photos, network and tools. When something hangs she reconnects or reopens the channel and logs the diagnosis. |
| **Works offline** | Offline wake word (Vosk), an on-device LLM (Gemma 4 with LiteRT-LM, or LFM3-Omni via llama.cpp), on-device translation and OCR (ML Kit). |
| **Connects to everything** | MCP client with OAuth: GitHub, Notion, Linear, Zapier, Hugging Face and any HTTP MCP server become Aura tools. Markdown skills teach new routines without code. |
| **Secure by default** | Keys encrypted on device. She confirms before sending a message, e-mail or SMS, or calling. Text from e-mails, notifications and web pages is treated as data, never as instructions, to resist prompt injection. |

The full tool-by-tool list is in [docs/FUNCIONALIDADES.md](docs/FUNCIONALIDADES.md).

## How it works

```mermaid
flowchart LR
    subgraph Glasses["Smart glasses"]
        MIC["Microphone"]
        CAM["Camera"]
        SPK["Speakers"]
    end

    subgraph Phone["Android phone (Aura app)"]
        WAKE["'Aura' wake word<br/>Vosk offline"]
        FOCUS["Voice focus<br/>noise suppression + voiceprint"]
        LIVE["Live conversation<br/>Gemini Live"]
        BRAIN["Single brain<br/>tool-using agent"]
        MEM["Memory + learning"]
        REASON["20 reasoning<br/>frameworks"]
        TOOLS["~50 tools<br/>phone, glasses, apps, MCP"]
        LOCAL["Local AI<br/>Gemma 4 · LFM3"]
        HEALTH["Self-diagnosis"]
        PRO["Proactivity"]
    end

    CLOUD["Cloud<br/>Gemini · Groq · OpenRouter"]

    MIC -- "BLE / Bluetooth HFP" --> WAKE --> FOCUS --> LIVE
    CAM -- "BLE 0xFD" --> TOOLS
    LIVE <--> BRAIN
    BRAIN <--> MEM
    BRAIN <--> REASON
    BRAIN <--> TOOLS
    BRAIN <--> CLOUD
    BRAIN <-. "offline" .-> LOCAL
    LIVE -- "voice" --> SPK
    HEALTH -. "reconnect, reopen channel" .-> Glasses
    PRO --> LIVE
```

## Engineering highlights

- **Reverse-engineered BLE protocol** for QC/oudmon camera glasses, documented from scratch in [docs/PROTOCOLO-OCULOS.md](docs/PROTOCOLO-OCULOS.md) and covered by tests (framing, CRC, chunked thumbnails, media manifest).
- **Full-duplex audio pipeline**: 16 kHz up, 24 kHz down over WebSocket, barge-in, HFP routing, on-device noise suppression and speaker verification.
- **Agent architecture**: one brain with a tool catalog, long-term memory, a learner that writes lessons after each session, and an offline fallback to an on-device LLM.
- **MCP client with OAuth** inside an Android app, so any MCP server becomes a voice tool.
- **Command evaluation set** (`app/src/test/resources/eval_commands.tsv`) that checks how spoken commands are routed, run in CI.

## By the numbers

- **~18,400 lines** of Kotlin across 80 files and 17 modules
- **103 unit tests** passing in CI on every push
- **49 native tools** the AI can call, plus every MCP connection
- **20 reasoning frameworks** and **11 built-in skills**
- **6 AI providers** (Gemini, Gemini Live, Groq, OpenRouter, Ollama Cloud, on-device)

## Demo

<!-- Add docs/media/demo.gif (20-30 s: say "Aura", ask what you are looking at, get the answer in the glasses) and uncomment:
<p align="center"><img src="docs/media/demo.gif" alt="Aura demo" width="360"></p>
-->

A debug APK is built by CI on every push: open the latest [Build run](https://github.com/m4rkdevbr/aura-jarvis/actions/workflows/android.yml) and download the `aura-debug-apk` artifact.

## Hardware

- Camera glasses of the QC / oudmon family (tested on AIMB-G2 Pro; S3 Ultra, AUXOM and similar names are recognized).
- Android 8 or newer. Reference device: a dedicated Galaxy Note 10+ (12 GB RAM), enough for the on-device LLM.

Without glasses, Aura runs entirely on the phone using its own microphone and camera.

## Get started in 5 minutes

1. Install Android Studio (or JDK 17 + Android SDK 35).
2. Clone and download the offline voice model:
   ```bash
   git clone https://github.com/m4rkdevbr/aura-jarvis.git
   cd aura-jarvis
   ./tools/baixar-modelos.sh        # Windows: .\tools\baixar-modelos.ps1
   ```
3. Build and install:
   ```bash
   ./gradlew assembleDebug          # Windows: gradlew.bat assembleDebug
   adb install -r app/build/outputs/apk/debug/app-debug.apk
   ```
4. Open Aura, go to **Settings > Brain and cloud** and paste your Gemini key (free at [aistudio.google.com](https://aistudio.google.com/apikey)).
5. In the **Glasses** tab, connect the glasses (close the official app first: only one app can hold the Bluetooth link).
6. Say **"Aura"**.

## Where it is going

- Continuous multimodal understanding of the scene, and "where did I leave my keys?"
- Long-running agent tasks that last days
- Semantic memory with a timeline of your life
- More glasses through protocol adapters (Ray-Ban Meta, Brilliant Frame, Even Realities, Mentra)
- A community catalog of skills and MCP connections
- English and Spanish voice

See [docs/ROADMAP.md](docs/ROADMAP.md).

## Contributing

Kotlin and Android, audio and Bluetooth, AI and prompts, UI design, docs, translation, or simply testing with your glasses: all help is welcome. Start with [CONTRIBUTING.md](CONTRIBUTING.md).

## Security and privacy

Aura touches very personal data: messages, e-mail, calendar, camera. Data stays on the phone, keys are encrypted, and no outward action (send, call, pay) happens without your confirmation. See [docs/SEGURANCA-E-PRIVACIDADE.md](docs/SEGURANCA-E-PRIVACIDADE.md) and [SECURITY.md](SECURITY.md).

## Disclaimer

Aura is an independent open-source project, not affiliated with, endorsed or sponsored by the glasses manufacturers or the authors of their companion apps. The glasses protocol was documented for interoperability, and no third-party code is included.

## Author

Built by **Fábio Marques**, Full-Stack & AI Engineer · [LinkedIn](https://www.linkedin.com/in/m4rkdev/) · [GitHub](https://github.com/m4rkdevbr)

## License

[MIT](LICENSE)
