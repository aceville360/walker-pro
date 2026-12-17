# Walker pro — build instructions

## Repos
- Android app: `app/` (Kotlin + Compose)
- iOS app: `ios/` (SwiftUI + Xcode project)
- Server: `server/` (Node.js + SQLite)

## Build Android (requires JDK 17)

REQUIRED: install **Temurin JDK 17** (not 25 — AGP 8.x is incompatible with JDK 25):

```bash
# macOS, via Adoptium download:
curl -L -o temurin-17.tar.gz "https://github.com/adoptium/temurin17-binaries/releases/download/jdk-17.0.13%2B11/OpenJDK17U-jdk_aarch64_mac_hotspot_17.0.13_11.tar.gz"
tar -xzf temurin-17.tar.gz -C ~/Tools
export JAVA_HOME=$HOME/Tools/jdk-17/jdk-17.0.13+11
export ANDROID_HOME=$HOME/Tools/android-sdk
~/Tools/gradle-8.14.3/bin/gradle assembleRelease
```

Output: `app/build/outputs/apk/release/app-release.apk`
Signing: `WALKER_KEYSTORE=.../walker-upload.jks WALKER_STORE_PASS=... WALKER_KEY_ALIAS=walker WALKER_KEY_PASS=...`

### Signing keystore
Create once:
```bash
keytool -genkeypair -v -keystore ~/Tools/walker-secrets/walker-upload.jks \
  -alias walker -keyalg RSA -keysize 2048 -validity 10000 \
  -storepass "$PASS" -keypass "$PASS" \
  -dname "CN=Walker Pro, OU=Mobile, O=Walker Pro, L=Kampala, C=UG"
```
Store password in `~/Tools/walker-secrets/keystore.pass` (chmod 600).

## Build iOS (requires Xcode license)

```bash
cd ios
sudo xcodebuild -license accept        # one-time
xcodebuild -project WalkerPro.xcodeproj -scheme WalkerPro \
  -sdk iphonesimulator -destination 'platform=iOS Simulator,name=iPhone 17' build
```
Needs Xcode with iOS Simulator runtime installed (Xcode → Settings → Components → iOS 17 Simulator).

## Server

```bash
cd server
WALKER_DEBUG=1 node index.js        # http://localhost:8787
# For production:
TLS_KEY=... TLS_CERT=... GOOGLE_SA_JSON=.../play-integrity-sa.json \
  ANDROID_PACKAGE=com.walkerpro.app PLAY_INTEGRITY_MODE=enforce node index.js   # HTTPS + :8787
```

## APK/App locations (signed, ready to sideload)
- `app/dist/walkerpro-1.2.1.apk` (Android, signed, release)
- `server/walker.db` (dev SQLite; reset for production)

## Play Store upload
Use `app/dist/walkerpro-1.2.1.aab` (signed upload bundle). Package: `com.walkerpro.app`, version 1.2.1.

## Troubleshooting
- JAVA_HOME must be JDK 17 for `./gradlew` (JDK 25 rejected by AGP 8.x).
- iOS builds require accepting Xcode license once: `sudo xcodebuild -license accept`.
- iOS simulator runtime: Xcode → Settings → Components → iOS 17 Simulator.
