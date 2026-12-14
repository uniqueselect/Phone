# Phone

[![GitHub Release](https://img.shields.io/github/v/release/uniqueselect/Phone?color=3B82F6&style=flat-square)](https://github.com/uniqueselect/Phone/releases)
[![Android](https://img.shields.io/badge/Android-4.4%E2%80%9317%2B%20(API%2019%E2%80%9337)-3B82F6?style=flat-square)](https://developer.android.com)
[![Offline](https://img.shields.io/badge/Network-100%25%20Offline-1f2937?style=flat-square)](https://github.com/uniqueselect/Phone)
[![Developer](https://img.shields.io/badge/By-Unique%20Select-111827?style=flat-square)](https://github.com/uniqueselect)

Offline-first Android Phone & Dialer built by **Unique Select** — zero-scroll one-glance layout, bottom-anchored thumb controls, no internet permission, no ads, and no cloud sync.

---

> [!TIP]
> **Branch & Release Layout**
> * **`main`**: Documentation hub (`README.md` only).
> * **`1.0`**: Complete source code, build script, and offline release assets under `releases/v1.0/` (future versions use dedicated `<version>` branches).
> * **Latest Release**: [Phone v1.0 APK](https://github.com/uniqueselect/Phone/releases/download/v1.0/Unique-Select-Phone-v1.0.apk) · [Source ZIP](https://github.com/uniqueselect/Phone/releases/download/v1.0/Unique-Select-Phone-v1.0-source.zip)

---

## Highlights

- **One-Glance Zero-Scroll UI**: Dark slate layout where keypad, filters, search, tabs, and quick options stay in bottom thumb reach without horizontal or page scrolling.
- **Smart T9 Dialpad**: Instant contact & number matching as you dial, hold `0` for `+`, `1` for voicemail, and `2`–`9` for Speed Dial.
- **Recents & Call Management**: Filter by `All`, `Missed`, `In`, or `Out`, search call history, inspect details, save unknown callers, or clear entries.
- **Contacts & Speed Dial**: Browse contacts, filter `★ Favorites` or `Speed Dial`, assign keys `2`–`9`, and call or SMS in one tap.
- **Dual-SIM & Default Dialer Ready**: Active SIM cycling (`API 22+`) and built-in `InCallService` UI (`API 23+`) with Answer, Decline, Mute, Speaker, Hold, and DTMF keypad when set as default Phone app.
- **Custom HEX Theme**: Default Azure Blue (`#3B82F6`) with custom 6-digit `#RRGGBB` accent color support.

## Compatibility & Build

| Layer | Details |
| :--- | :--- |
| **Android Support** | `minSdkVersion 19` (Android 4.4) → `targetSdkVersion 37` (Android 17+) |
| **Permissions** | Local telephony, call log, contacts & audio only — **zero `INTERNET` permission** |
| **Build (`1.0` branch)** | `bash tools/build-apk.sh` (uses `aapt2`, `d8`, `zipalign`, `apksigner`, SDK 37) |
