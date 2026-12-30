# LanPad

**Turn your Android handheld or phone (+ any Bluetooth/USB controller) into a smart, zero-config wireless PC gamepad over LAN.**

> Built on top of [Razin-developer/openpad](https://github.com/Razin-developer/openpad) (MIT License).

---

## Why LanPad?

- **Zero PC-side per-game config**: All your **Turbo (rapid-fire)**, **Macros**, **On-Screen Macro Buttons**, and **Gyro Aim** settings live on your Android device — take your setup to any Windows PC with a single portable `LanPad.exe`.
- **Upgrade ordinary Android controllers**: Even an inexpensive Bluetooth or telescopic phone controller without built-in turbo, macros, gyro, or rumble gains **Turbo + Macros + Gyro-to-Right-Stick Aiming + Phone Haptic Rumble** when bridged through LanPad.
- **Built for Android Handhelds & Phones**:
  - **Physical Gamepad Passthrough** (AYN Odin, Retroid, Bluetooth/USB controllers) with **real-time visual sync** on the pad canvas.
  - **Full Touchscreen Layouts** (Xbox, PS5, Symmetric) with custom drag/resize layout editor.
  - **1-Tap OLED Black Mode** (`☀` / `🌙` button) to turn off the screen without disconnecting or sleeping.
  - **Two-Step Macro Recorder & Overlapping Playback**: Record trigger combos (e.g., `BACK + A`), record actions, edit/re-record saved macros, and trigger them via combos or native on-screen buttons while keeping all other buttons live.
  - **Button-Triggered Gyro-to-Right-Stick Aiming**: Angular-velocity (`TYPE_GYROSCOPE`) + Player-Space World Yaw ($\vec{\omega} \cdot \hat{g}$) with stationary drift calibration and radial anti-deadzone compensation.
  - **LAN Auto-Discovery (LocalSend-style)**: No QR code or camera required — tap your PC from the auto-discovered list.
  - **PC Connection & Rumble Test Panel**: Live button/axis telemetry and PC-to-device rumble testing, plus **Rumble Boost** on Android.
  - **Bilingual UI**: Instant **繁體中文 / English** toggle on both PC and Android.

---

## Quick Start

1. **Windows PC**:
   - Install [ViGEmBus](https://github.com/nefarius/ViGEmBus/releases) once (already installed if you use Sunshine / DS4Windows).
   - Run portable `LanPad.exe` (no installation required). Click **Allow UDP Firewall** if your PC doesn't appear on LAN.
2. **Android Handheld / Phone**:
   - Install `LanPad.apk`.
   - Connect to the same Wi-Fi (5 GHz recommended) and tap your PC in **ON THIS NETWORK**.

---

## Build from Source

- **Windows Portable `.exe`** (requires Rust):
  ```powershell
  cargo build --release --bin LanPad
  ```
- **Android `.apk`** (requires JDK 17/21 + Android SDK):
  ```powershell
  cd android
  .\gradlew.bat assembleDebug
  ```

---

## License

MIT — see [LICENSE](LICENSE).
