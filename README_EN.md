[中文](README.md) | **English**

# FlyAdb

FlyAdb is a multi-module Android **ADB / Fastboot** management tool that supports both **Wi-Fi Wireless Debugging** and **USB OTG** direct connections, integrating device connection, app management, dual-pane file transfer, interactive shell, Scrcpy screen mirroring, and Fastboot flashing into a single app.

> [!TIP]
> Prebuilt APKs are available on [Releases](https://github.com/DreamMryang/FlyAdb/releases) — no manual build required.

---

## Features

- **Device Connection & Discovery**
  - Wi-Fi ADB wireless connection and Android 11+ wireless debugging pairing via pairing code.
  - Real-time mDNS discovery, concurrent LAN subnet scanning, and USB OTG direct connection (ADB / Fastboot).
  - Recent devices history for quick reconnection.
- **Device Info & Power Control**
  - View connected device details and reboot into normal, Recovery, or Bootloader / Fastboot mode.
- **App Management & Distribution**
  - **Remote App Manager**: Browse, search, and filter installed apps on the target device; launch, force-stop, freeze/enable, export APKs, or uninstall.
  - **Local App Extraction & Install**: Browse user apps installed on the host device, extract APKs with one tap, and install them to the target device, or pick local APK files directly.
  - **Download & Push**: Download files via HTTP/HTTPS to automatically install APKs or push them to a specified path on the target device.
- **File Manager & Logs**
  - **Dual-Pane File Manager**: Browse local and remote directories side-by-side with multi-select transfer, folder creation, renaming, details, and deletion.
  - **Logs & Diagnostics**: Real-time remote `logcat` viewer (filterable by line count and log level) and in-app diagnostic log viewer/exporter.
- **Interactive Shell, Mirroring & Remote Control**
  - **Dual-Mode Terminal**: Interactive ADB Shell and Fastboot command terminal with command history and quick Fastboot controls.
  - **Scrcpy Screen Mirroring**: Real-time audio/video mirroring with touch coordinate mapping, floating navigation keys, text input, and Smooth/Balanced/HD quality presets.
  - **Remote Control & Screenshot**: D-pad, power, volume, and media key injection panel, plus one-tap remote screenshot preview and saving.
- **Fastboot Flashing Tools**
  - USB OTG Fastboot image flashing, booting, A/B slot switching, and automatic Sparse splitting for oversized images.

---

## Screenshots

| Connection | Wireless Pairing | LAN Discovery | Workbench | Settings |
| :---: | :---: | :---: | :---: | :---: |
| <img src="screenshot/Screenshot_20261130_110233.png" width="180" alt="Connection" /> | <img src="screenshot/Screenshot_20261130_110320.png" width="180" alt="Wireless Pairing" /> | <img src="screenshot/Screenshot_20261130_110328.png" width="180" alt="LAN Discovery" /> | <img src="screenshot/Screenshot_20261130_110347.png" width="180" alt="Workbench" /> | <img src="screenshot/Screenshot_20261130_110355.png" width="180" alt="Settings" /> |

---

## Architecture

FlyAdb uses a Gradle multi-module architecture:

- `:app`: Application entry point, Jetpack Compose (Material 3) UI, and feature ViewModels.
- `:core`: Wi-Fi/USB ADB and USB Fastboot session management, mDNS/LAN scanning, download manager, persistence, and i18n infrastructure.
- `:scrcpy`: Scrcpy server deployment, control protocol serialization, and `MediaCodec` audio/video decoding.
- `:fastboot`: Fastboot wire protocol and `libsparse` sparse image parsing/splitting engine.

---

## Build Instructions

- **Minimum Android Version**: Android 7.0 (API 24)+
- **Build Environment**: JDK 21, Android Gradle Plugin 9.1.1, Android SDK 37
- **Local Build**: Open the project in Android Studio or run in the project root:

```bash
./gradlew assembleDebug
```

---

## Special Thanks

FlyAdb was iterated and built upon the shoulders of the open-source community. Sincere thanks to the authors and contributors of the following open-source projects—your exploration and high-quality implementations provided solid technical references and inspiration for FlyAdb:

- **[termux/termux-app](https://github.com/termux/termux-app)**: For long-term dedication and open-source contributions to Android terminal environments and low-level interactions.
- **[sky22333/skyadb](https://github.com/sky22333/skyadb)**: For valuable reference in mobile ADB tool design and implementation.
- **[DP-Hridayan/aShellYou](https://github.com/DP-Hridayan/aShellYou)**: For inspiring modern Android Material design and ADB/Shell user experience.

---

## License & Third-Party Components

This project is licensed under the **[GNU General Public License v3.0 (GPL-3.0)](LICENSE)**.

Third-party open-source components integrated or derived in this repository (all compatible with GPL-3.0, with their original license notices preserved):

- **`:fastboot` module**: Derived from [fastboot-kt](https://github.com/rhythmcache/fastboot-kt) (Apache-2.0); original license and upstream notice are preserved in `fastboot/LICENSE` and `fastboot/UPSTREAM.txt`.
- **`:scrcpy` embedded server**: Bundles prebuilt `scrcpy-server-v5.0.1` from [Genymobile/scrcpy](https://github.com/Genymobile/scrcpy) (Apache-2.0).
