<div align="center">

<img src="docs/assets/banner.svg" alt="RetainX Banner" width="100%" />

<br />

<p>
  <a href="https://github.com/vaidippatel64-rgb/RetainX/releases/latest">
    <img src="https://img.shields.io/badge/Release-v1.2.0-D4AF37?style=for-the-badge&logo=android&logoColor=white&labelColor=161513" alt="Release v1.2.0" />
  </a>
  <a href="https://github.com/vaidippatel64-rgb/RetainX/actions/workflows/android-ci.yml">
    <img src="https://github.com/vaidippatel64-rgb/RetainX/actions/workflows/android-ci.yml/badge.svg" alt="Android CI" />
  </a>
  <img src="https://img.shields.io/badge/Platform-Android%20%2B%20Web-161513?style=for-the-badge&logo=googlechrome&logoColor=F0CF72" alt="Platform" />
  <img src="https://img.shields.io/badge/Kotlin-Jetpack%20Compose-7F52FF?style=for-the-badge&logo=kotlin&logoColor=white" alt="Kotlin" />
  <img src="https://img.shields.io/badge/AI-Gemini%204%20%2B%203.8%20Flash-4285F4?style=for-the-badge&logo=googlegemini&logoColor=white" alt="Gemini AI" />
  <a href="LICENSE">
    <img src="https://img.shields.io/badge/License-MIT-2A2418?style=for-the-badge&labelColor=161513" alt="MIT License" />
  </a>
</p>

<p>
  <strong>A strong, exam-focused Ebbinghaus forgetting-curve study planner, completed-chapter countdown Vault, and live laptop web companion — powered by Gemini AI with full offline fallback.</strong>
</p>

<p>
  <a href="https://vaidippatel64-rgb.github.io/RetainX/"><strong>🌐 Live Download Page</strong></a> •
  <a href="#download--install">Download APK</a> •
  <a href="#screenshots">Screenshots</a> •
  <a href="#features">Features</a> •
  <a href="#architecture">Architecture</a> •
  <a href="#build-from-source">Build from Source</a> •
  <a href="CHANGELOG.md">Changelog</a>
</p>

</div>

---

## Download & Install

Grab the latest signed APK from [**GitHub Releases (v1.2.0)**](https://github.com/vaidippatel64-rgb/RetainX/releases/latest) or share the [**RetainX Landing Page**](https://vaidippatel64-rgb.github.io/RetainX/) with friends.

> **Note about Android download warnings:** Chrome and Android show *"File might be harmful"* for **every** `.apk` downloaded outside the Google Play Store. RetainX is open source and requests alarm/overlay/usage-stats permissions only for its reminder alarms, floating AI orb, and distraction shield. Tap **Download anyway**, then **More details → Install anyway** if Play Protect asks.

Each student gets a **fresh, private local database** — insert your own exam dates, syllabus PDFs, PYQ PDFs, and (optionally) your own free Google AI Studio API key in **Settings**.

---

## Screenshots

### Laptop Web Companion (Creamy-White Luxury, Black & Gold)

<table>
  <tr>
    <td width="50%" align="center">
      <img src="docs/screenshots/web-vault.png" alt="RetainX Vault Web View" />
      <br /><sub><b>Vault App</b> — Per-chapter forgetting-curve countdowns, average retention &amp; revision timetable</sub>
    </td>
    <td width="50%" align="center">
      <img src="docs/screenshots/web-pdf-desk.png" alt="RetainX Private PDF Study Desk" />
      <br /><sub><b>PDF Study Desk</b> — Private local PDF reader, live study timer &amp; synced formula sheet</sub>
    </td>
  </tr>
</table>

### Android App

<table>
  <tr>
    <td width="50%" align="center">
      <img src="docs/screenshots/android-planner.png" alt="RetainX Android Planner App" width="290" />
      <br /><sub><b>Planner App</b> — Hourly quiet hours, RetainX AI Monitor, low-energy mode &amp; due revisions</sub>
    </td>
    <td width="50%" align="center">
      <img src="docs/screenshots/android-vault.png" alt="RetainX Android Vault App" width="290" />
      <br /><sub><b>Vault App</b> — Live forgetting-curve countdowns, average memory &amp; revision timetable</sub>
    </td>
  </tr>
</table>

---

## Features

| Area | What RetainX Does |
| :--- | :--- |
| **Dual-App Workspace** | Switch cleanly between **Planner App** (*what to study today → exam day*) and **Vault App** (*completed chapters with independent Ebbinghaus countdowns & revision timetable*). |
| **Exam-Compressed Forgetting Curve** | Set a fixed exam date per subject and RetainX compresses revision intervals while protecting your final buffer days. |
| **0 → 100 Multi-Subject Roadmap** | Upload syllabus & PYQ PDFs to generate a balanced daily roadmap across all subjects, prioritized by **80/20 IMP weightage**. |
| **Level 3 Strong Reminders** | Full-screen ringing alarms, boot recovery, customizable revision timer (default 10 min, adjustable), and distraction shield with **WhatsApp emergency allowlist**. |
| **Hourly Quiet / Class Hours** | Edit your daily/hourly class and sleep schedule on the fly so alarms never disturb lectures. |
| **RetainX AI Coach** | Supports **Gemini 4 Hydrogen** (default), **Gemini 4 Neon**, **Gemini 3.8 Flash**, and fast fallback to **Gemini 3.5 Flash-Lite** + offline fuzzy matcher. Say things like *"physics ch 1 done"*, *"replace bme ch 1"*, or *"pause PPS for 3–4 days"* to mutate your schedule directly. |
| **Exam Readiness Score (`0–100%`)** | Weighted readiness ring combining syllabus coverage (45%) and live forgetting-curve memory (55%) with higher weight on 80/20 IMP chapters — highlighting which subject needs focus first. |
| **2-Min Active Recall Flashcards** | Auto-builds flip cards from PYQ IMP questions and quick formula notes right inside the Revision Timer, with a one-tap **⚡ 2m Flashcards** mode and recall score summary. |
| **In-App Update Checker** | Checks GitHub Releases automatically on launch and in **Settings → App Version & Updates**, showing an *Update Available* download banner whenever a new APK ships. |
| **`RX` Gold & Obsidian App Icons** | Custom adaptive launcher icons for both **RetainX** and **RetainX Vault**. |
| **Full Edit, Undo & Redo** | Undo accidental ticks, swap today's chapter with another and auto-rearrange the schedule, and edit/delete subjects or chapters anytime. |
| **Phone ↔ Laptop Live Sync** | Built-in local HTTP server (`port 8787`) over USB (`adb forward`) or Wi-Fi so changes on your phone and laptop update live, plus optional Firebase cloud sync. |
| **Private PDF Study Desk** | Open engineering textbooks/notes locally in the browser with zero uploads, side-by-side timers, notes, and recall rating (`Forgot / Hard / Good / Easy`). |

---

## Architecture

```mermaid
flowchart LR
    subgraph Android["Android App (Kotlin + Jetpack Compose)"]
        UI["Planner & Vault UI"]
        DB["Room Database\n(Local + Undo/Redo)"]
        ENG["Forgetting Curve &\nRoadmap Planner"]
        ALM["Level 3 Alarms,\nOverlay Orb & Shield"]
        AI["StudyCoachAgent\n& GeminiApiClient"]
        SRV["LocalWebSyncServer\n(:8787)"]
    end

    WEB["Laptop Web Companion\n(Luxury Cream & Gold UI)"]
    GEM["Google AI Studio\n(Gemini 4 / 3.8 / 3.5)"]

    UI --> DB
    ENG --> DB
    ALM --> DB
    AI --> DB
    AI <-->|"x-goog-api-key\n(thinkingLevel: low/medium)"| GEM
    SRV <-->|"USB / Wi-Fi Live Sync"| WEB
    SRV --> DB
```

---

## Build from Source

### Prerequisites
- **Android Studio** (or JDK 17 + Android SDK Platform 35)
- Gradle wrapper is included (`./gradlew` / `gradlew.bat`)

### Run Tests & Build Debug APK

```bash
git clone https://github.com/vaidippatel64-rgb/RetainX.git
cd RetainX

# Run unit tests
./gradlew testDebugUnitTest

# Build debug APK
./gradlew assembleDebug
```

On Windows PowerShell:

```powershell
.\gradlew.bat testDebugUnitTest assembleDebug --console=plain
```

### Signed Release Build *(optional)*
Release builds look for a local `keystore.properties` file in the project root (ignored by git):

```properties
storeFile=keystore/your-release.jks
storePassword=YOUR_STORE_PASSWORD
keyAlias=YOUR_KEY_ALIAS
keyPassword=YOUR_KEY_PASSWORD
```

Then run:

```bash
./gradlew assembleRelease bundleRelease
```

### Launch the Laptop Web Companion (USB)
With your phone connected via USB and USB debugging enabled:

```powershell
.\open-curveguard-web.ps1
```

Or open `http://<phone-ip>:8787` shown inside RetainX **Settings** on the same Wi-Fi/hotspot.

---

## Gemini AI Model Support

RetainX uses Google AI Studio's `generateContent` REST API with your own encrypted API key:

| Model | Role | Notes |
| :--- | :--- | :--- |
| `gemini-4-hydrogen` | **Default** | Fast, free-tier compatible, `thinkingLevel: low` (chat) / `medium` (PDFs) |
| `gemini-4-neon` | Selectable | Paid Google AI tier; falls back cleanly if unavailable |
| `gemini-3.8-flash` | Selectable | Included in fallback chain |
| `gemini-3.5-flash-lite` | Fast Fallback | `thinkingLevel: minimal` for instant interactive chat replies |

When Google's servers are temporarily busy (`503`), RetainX uses cancellable timeouts and automatically falls back to the next healthy model (or its offline fuzzy intent engine) so chat never hangs on *"Thinking..."*.

---

## Tech Stack

- **Language & UI:** Kotlin, Jetpack Compose, Material 3, Glance App Widget
- **Storage & Security:** Room (SQLite), DataStore Preferences, AndroidKeyStore AES-GCM encryption for API keys
- **Networking & Serialization:** OkHttp (coroutine-cancellable calls), `kotlinx.serialization`
- **Web Companion:** Single-file responsive HTML/CSS/JS served directly from Android assets (`app/src/main/assets/web/index.html`)
- **Testing:** JUnit 4 (`48` unit tests covering forgetting curve math, exam readiness scoring, flashcards, update checker, roadmap planner, quiet hours, distraction shield, fuzzy matching, sync payloads, and Gemini payloads)

---

## Privacy & Security

- Your **Gemini API key** is encrypted at rest using **AndroidKeyStore AES-GCM** and never leaves your device except when calling Google's Gemini API directly.
- No keystores, API keys, or personal study databases are committed to this repository.
- The **PDF Study Desk** reads books/notes directly from your laptop disk with zero cloud upload.

---

## Author

**Vaidip kumar Patel** — First-year Electrical Engineering student at **L.D. College of Engineering (LDCE), Ahmedabad**. Built to solve real exam prep, forgetting-curve revision, and study consistency challenges faced by engineering students.

- GitHub: [@vaidippatel64-rgb](https://github.com/vaidippatel64-rgb)
- Email: [355692067+vaidippatel64-rgb@users.noreply.github.com](mailto:355692067+vaidippatel64-rgb@users.noreply.github.com)
- Feedback & Bugs: [Open an Issue](https://github.com/vaidippatel64-rgb/RetainX/issues)

---

## License

Licensed under the [MIT License](LICENSE).
