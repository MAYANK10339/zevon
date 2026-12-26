# ZEVON — Dual-Phone AI Orchestrator
**Owner & Creator:** Mayank Mandrai  
**Target Devices:** Realme C55 (Realme UI 6.0 / Android 15) & Poco X6 (HyperOS)

## Download APK (Direct Install)
- **Latest APK (`v1.2.0`, Hotspot/WA Fix + Contacts + Connectors + Green Status):** [Download ZEVON-v1.2-MayankMandrai.apk](https://github.com/MAYANK10339/zevon/raw/main/releases/ZEVON-v1.2-MayankMandrai.apk)
- **Releases Page:** https://github.com/MAYANK10339/zevon/releases/tag/v1.2.0

## Features
- **Hinglish / Hindi / English Voice Engine** (Android `SpeechRecognizer` + `TextToSpeech`)
- **Offline Command Router** (works instantly even without an API key)
- **Optional Gemini AI Brain** (`gemini-2.5-flash` or any Gemini model) with live sanitized UI tree context
- **WhatsApp & Instagram & YouTube Macros** via Accessibility Service:
  - WhatsApp: send message, voice/video call, delete/unsend menu
  - Instagram: open DM, voice/video call, unsend menu, next/prev Reel scroll, Like, Follow, Comment
  - YouTube: search, Shorts scroll, Like, Subscribe, Comment
  - Strict security blocklist preventing access to banking/UPI/password apps
- **Phone Controls**: direct calls/dial, contacts lookup, alarms/timers, Google Search, app launcher, torch, volume, battery, time/date, screenshot, lock screen, wake screen
- **Notification Reader & Quick-Reply** (WhatsApp / Instagram / Telegram / SMS)
- **Dual-Phone LAN Sync (Realme C55 ↔ Poco X6)** via PIN-protected embedded HTTP server (`port 8765`):
  - Check peer battery/status
  - Ring peer phone (Find My Phone)
  - Send clipboard
  - Relay commands remotely
- **Floating Draggable Orb** to invoke ZEVON over any app

## Security & Android Limitations
- Android does not allow any third-party app to bypass a secure PIN/Pattern/Fingerprint lock screen. ZEVON provides `wake screen`, `lock screen`, and a shortcut to Android's official **Extend Unlock / Smart Lock** settings.
- Banking/UPI/password manager packages are explicitly blocked inside `ZevonAccessibilityService`.
- Meta/WhatsApp/Instagram do not offer personal-account automation APIs, so UI actions work via Accessibility tapping and should only be used as single user-triggered commands (not spam bots).

## Realme UI 6.0 (Android 15) & Poco X6 (HyperOS) Setup
1. Install `ZEVON-v1.0-debug.apk` on both phones.
2. Open **ZEVON → ⚙ Settings**:
   - **Step 1 (Important on Realme UI 6.0):** Tap *Open App Info* → top-right **⋮** → **Allow restricted settings**.
   - **Step 2:** Enable **ZEVON UI Control** in Accessibility settings.
   - **Step 3:** Enable **ZEVON Notification Reader** in Notification Access.
   - **Step 4:** Allow **Display over other apps** (for Floating Orb).
   - **Step 5:** Set Battery to **Unrestricted** & lock ZEVON in Recents (and enable Autostart on HyperOS/Realme UI).
3. **Sync Realme C55 ↔ Poco X6:** Connect both phones to the same Wi-Fi (or one phone's hotspot), set the same 4-digit **Sync PIN**, and enter each phone's IP (shown at the top of the app) into the other phone's Settings → **Peer IP**.
4. **Optional Gemini AI:** Paste a free Gemini API key from Google AI Studio in Settings for full natural conversation & smart unknown-screen actions.
