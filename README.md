# Device Tester

A lightweight, privacy-friendly **local** phone diagnostic & hardware test app for Android. No ads, no accounts, no network needed, no data leaves your device.

> **Made with AI, on a local server.**

---

## What it does

Pick a test from the icon grid and run it on-device:

| Test | What it checks |
|------|----------------|
| 🔊 **Speaker** | Continuous sine tone + a 1 kHz sweep to verify audio output |
| 🎙️ **Microphone** | Real-time input level meter (live waveform) |
| ✍️ **Drawing** | Multi-touch / pointer test pad — see every finger as a point + trail |
| 🔢 **Numbers** | On-screen keypad that echoes what you type |
| 📶 **Cellular** | SIM state, signal strength bars, operator, network type |
| 📡 **GPS** | Live location + accuracy, refresh button |
| 📷 **Camera** | See & shoot from any lens — see Camera section below |
| 🎤 **Audio/Speaker** | See Speaker |
| ☀️ **Brightness** | Slider that actually drives screen brightness |
| ℹ️ **Device Info** | Full hardware + software dump (see below) |
| 🔫 **Vibration** | One-tap test to confirm the motor works |
| 🔦 **Flashlight** | One-tap torch test using the camera LED |
| 🔌 **Charger** | Live charge status, voltage (mV), current (mA), power (W), source & battery state |

### Camera (v3.0)
- **Bounded preview** — not stretched across the whole screen
- **Front / Back** switch
- **Lens switch** (cycles rear cameras: wide → ultra-wide → telephoto, etc.)
- **Zoom** locked to the currently open camera (no auto-switching)
- **Tap preview to focus**
- **Focus mode** — Continuous / Auto / Manual
- **Flash** — Off / On / Torch
- **Resolution (MP)** — cycle through the sensor's supported still sizes (e.g. 12 MP ↔ 50 MP)
- **Shutter** — capture a photo that is **automatically deleted when you leave the camera** (only a small thumbnail is kept while you're on the screen)

### Device Info
Model (e.g. *S22 Ultra*), Android version + API level, CPU, RAM, storage, **display resolution**, SIM/operator, phone permission, IMEI (with a decorative barcode) and more.

---

## Install
1. Download the APK from the **Releases** page (or the latest GitHub Actions build artifact).
2. On your phone, allow **"Install unknown apps"** for your file manager/browser.
3. Open the APK to install.

## Permissions
- **Camera** — camera tests, flashlight, capture
- **Microphone** — mic level test
- **Location (approx.)** — GPS test
- **Read phone state** — IMEI / SIM / cellular (optional; the app still works without it)
- **Vibration** — vibration test
- **Write/Read external storage** — temporary capture (auto-deleted)
- **System alert / overlay & brightness** — brightness test

## Privacy
Everything runs **locally on the device**. There is no analytics, no ad SDK, no telemetry, and no uploads. The camera capture is deleted when you exit the camera screen.

## Building
Built with Android Gradle Plugin + Kotlin. CI (`.github/workflows/build.yml`) compiles the APK on every push to `main`.

---
*Local-only diagnostics. Made with AI on a local server.*
