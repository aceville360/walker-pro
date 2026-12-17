# Walker pro

A step-counting, social, and rewards app for East Africa: walk, earn points, compete with friends and groups, chat, and redeem points for airtime, data, and local rewards.

Built as a cross-platform project:

| Folder | What |
|---|---|
| `app/` | Android app — Kotlin + Jetpack Compose, Health Connect, WorkManager, Glance widget, Play Billing |
| `server/` | Backend — Node.js + SQLite (no npm dependencies), ledger + anti-cheat + groups + chat + rewards |
| `ios/` | iOS app — SwiftUI + HealthKit (Xcode project via XcodeGen `project.yml`) |
| `docs/` | Build instructions (`BUILD.md`) and production setup (`PROD_SETUP.md`: HTTPS, Play Integrity, Play upload) |
| `shots/` | Screenshots from emulator runs |

## Features

- **Steps** — reads from Health Connect (Android) / HealthKit (iOS); Today, Yesterday, Week, Month views with goal ring and distance.
- **Points** — 1 Walker point per 1,000 verified steps, daily cap scaled by streak (10 → 20); append-only server ledger.
- **Anti-cheat** — per-record plausibility checks (pace limit 250 steps/min, 72 h window, record size), duplicate/replay suppression, delta-only crediting, data-origin weighting, Play Integrity verification (shadow/enforce).
- **Social** — groups with leaderboards and invite codes, friends with 1:1 comparison, group + direct messaging (replies, reactions, GIFs, DM requests).
- **Rewards** — catalogue priced for the East African market (airtime, data, maize flour, boda voucher, shoes); idempotent redemption with instant voucher codes.
- **Stats & notifications** — charts, achievements, recaps, server notifications, local alerts, Glance home-screen widget.
- **Settings** — goal, units, calories, streak rest days, notification channels, dark theme, profile, subscription (Play Billing), sign-out.
- **Navigation** — 5-tab bottom navigation (Home, Stats, Chats, Alerts, Settings) with animated transitions and back handling; Groups/Wallet/Friends as sub-screens.

## Branding

Ugandan flag palette: black `#0B0B0B`, yellow `#FCDC04`, red `#D90000`.

## Quick start

### Backend
```bash
cd server
npm start                 # http://localhost:8787 (set TLS_KEY/TLS_CERT for HTTPS)
```
Node 22.5+ (uses built-in `node:sqlite`). Database: `server/walker.db`.

### Android
Requires JDK 17+ (21 recommended), Android SDK 36. See [docs/BUILD.md](docs/BUILD.md).
```bash
cd app          # project root is repo root
../Tools/gradle-8.14.3/bin/gradle assembleDebug   # or open the repo root in Android Studio
```

### iOS
Requires Xcode with iOS Simulator runtime. See [docs/BUILD.md](docs/BUILD.md).
```bash
cd ios
xcodegen generate
xcodebuild -project WalkerPro.xcodeproj -scheme WalkerPro -sdk iphonesimulator build
```

## Production notes

Secrets (`walker-upload.jks`, Play Integrity service account, keystore password) are **not** in this repo. See [docs/PROD_SETUP.md](docs/PROD_SETUP.md) for HTTPS, Play Integrity credentials, signing and Play Store upload steps.

## Provenance

The feature set and data model were informed by reverse-engineering public artifacts of a third-party step-tracking app for reference. All code, UI, branding, and backend in this repository are original work; no third-party source code or assets are included.
