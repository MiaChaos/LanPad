# LanPad

**將你的 Android 遊戲掌機／手機（＋任意藍牙／USB 手把）變成免 PC 設定的無線電腦手柄。**  
**Turn your Android handheld or phone (+ any Bluetooth/USB controller) into a smart, zero-config wireless PC gamepad over LAN.**

<p align="center">
  <img src="docs/screenshots/lanpad-demo.jpg" width="760" alt="LanPad running on Phone + Telescopic Controller (P2) and AYN Odin 3 Portal (P1)">
</p>

> 基於 [Razin-developer/openpad](https://github.com/Razin-developer/openpad)（MIT License）進行二次開發。  
> Built on top of [Razin-developer/openpad](https://github.com/Razin-developer/openpad) (MIT License).

---

## 為什麼選擇 LanPad？ / Why LanPad?

- **電腦端完全零配置 / Zero PC-side per-game config**：所有**連發（Turbo）、宏錄製、螢幕宏按鈕、體感瞄準參數**全部儲存在手機／掌機端。換任何一台 Windows 電腦只要打開免安裝的單一 `LanPad.exe` 就能直接帶走整套設定。
- **讓普通手把升級為精英手把 / Upgrade ordinary controllers**：就算是一般沒有連發、沒有宏、沒有陀螺儀、甚至**沒有震動馬達**的便宜手機藍牙／拉伸手把，透過手機中轉都能直接獲得**連發 + 宏 + 體感瞄準 + 手機震動回饋**。
- **專為掌機與手機設計的細節 / Built for Handhelds & Phones**：
  - **實體手把透傳與即時畫面同步**：完整讀取 Odin / Retroid / 外接藍牙與 USB 手把的搖桿、類比扳機與按鍵，並同步顯示在畫面上。
  - **多組設定檔快速切換（Profiles）**：支援建立多組遊戲設定檔（記憶各自的手把模式、佈局、Switch 鍵位對調、OLED、體感瞄準與連發參數），遊玩中點擊頂部選單即可一鍵無縫切換。
  - **保留完整手機觸控佈局 ＋ PS5 雙觸控板 ＋ Switch 佈局**：內建 `Xbox`、`PS5`、`PS5-實體手柄`、`Switch` 四套佈局，並支援 **Switch 實體鍵位對調（A↔B, X↔Y）**。其中 PS5 模式透過 `DS4ReportEx` 完整支援 **Steam Input 左右分割觸控板與左右按壓（Click）**，並在切換佈局／手把類型時**自動熱切換同步**。`PS5-實體手柄` 更將左右觸控板貼齊螢幕最左下／右下角，方便握持掌機時拇指直接觸控。
  - **一鍵 OLED 純黑省電模式**：點擊頂部 `☀` / `🌙` 按鈕即可關閉畫面顯示、不斷線持續運作。
  - **兩步驟宏錄製與重疊操作**：先錄製觸發組合鍵（如 `BACK + A`），再錄製動作序列；播放宏時**不鎖死其他按鍵**，可同時走位與轉視角；支援在佈局編輯器內調整螢幕宏按鈕位置與大小。
  - **按鍵觸發體感轉右搖桿（Gyro Aim）**：採用角速度（`TYPE_GYROSCOPE`）與重力水平偏航（$\vec{\omega} \cdot \hat{g}$），含靜止防飄移校準與徑向反死區補償（Anti-Deadzone），停手即穩；內建即時測試雷達圖。
  - **區網自動發現（免掃碼）**：同 Wi-Fi 下打開直接點擊電腦卡片連線。
  - **PC 端連線與震動測試面板**：可即時檢視手把數值並測試弱震／強震／自訂震動，Android 端支援**震動增強倍率**。
  - **繁體中文／English 即時切換**：PC 端與 Android 端皆可一鍵切換語言。

---

## 快速開始 / Quick Start

1. **Windows 電腦端 / Windows PC**：
   - 首次使用若電腦未曾安裝過 Sunshine / DS4Windows，請先安裝一次 [ViGEmBus 驅動](https://github.com/nefarius/ViGEmBus/releases)（已裝過則免裝）。
   - 前往 [Releases](https://github.com/MiaChaos/LanPad/releases) 下載單一免安裝的 **`LanPad.exe`** 雙擊執行；若區網找不到電腦，點擊視窗內的 **「放行 UDP 防火牆 / Allow UDP Firewall」**。
2. **Android 掌機／手機端 / Android Handheld / Phone**：
   - 前往 [Releases](https://github.com/MiaChaos/LanPad/releases) 下載安裝 **`LanPad.apk`**。
   - 連上同一個 Wi-Fi（建議 5GHz），打開 App 點選「**區網自動發現**」中的電腦即可開玩。

---

## 從原始碼編譯 / Build from Source

- **Windows 免安裝 `.exe`（需 Rust）**：
  ```powershell
  cargo build --release --bin LanPad
  ```
- **Android `.apk`（需 JDK 17/21 + Android SDK）**：
  ```powershell
  cd android
  .\gradlew.bat assembleDebug
  ```

---

## 貢獻者 / Contributors

- **[@MiaChaos](https://github.com/MiaChaos)** — Project Owner, Product Design & Hardware Testing (Odin 3 Portal / Android Controllers)
- **Antigravity (Google DeepMind)** — Co-Developer, Feature Implementation & Architecture
- **Upstream**: Based on [Razin-developer/openpad](https://github.com/Razin-developer/openpad)

---

## 授權 / License

MIT — 詳見 [LICENSE](LICENSE)。
