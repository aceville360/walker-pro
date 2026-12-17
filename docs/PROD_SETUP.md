# Production setup — HTTPS + Play Integrity + Play upload

## 1. HTTPS

The server enables TLS automatically when `TLS_KEY` and `TLS_CERT` are set:

```bash
TLS_KEY=/etc/ssl/walker/key.pem \
TLS_CERT=/etc/ssl/walker/fullchain.pem \
WALKER_DB=/var/lib/walker/walker.db \
node index.js          # → https://:8787
```

Without those variables it falls back to plain HTTP (dev only).

### Production certificate
Use a real certificate for the public hostname (Let's Encrypt, or your cloud
load balancer). Terminating TLS at a proxy is also fine — the app only requires
HTTPS on the public URL.

### Android trust policy
`app/src/main/res/xml/network_security_config.xml` currently pins the emulator's
self-signed CA (`@raw/walker_ca`) for `10.0.2.2` because the dev backend has no
public certificate.

**Before release:**
1. Delete the `<domain-config>` block for `10.0.2.2` and the `@raw/walker_ca`
   entries.
2. Delete `app/src/main/res/raw/walker_ca.pem`.
3. Set `BuildConfig.API_BASE_URL` to your real HTTPS host.
4. Optionally add certificate pinning (`<pin-set>`) for the production host.

## 2. Play Integrity — obtaining real credentials

Play Integrity cannot be enabled from code; it needs a Google Cloud project
linked to the Play Console listing. Steps:

### 2.1 Google Cloud
1. Create/select a project: <https://console.cloud.google.com>.
2. Enable **Play Integrity API**.
3. Create a **service account** (IAM → Service Accounts → Create).
4. Grant it `roles/playintegrity.verifier` (or the Play Integrity API role).
5. Create a **JSON key** and download it.

### 2.2 Play Console
1. Link the Cloud project: Play Console → your app → **Setup → App integrity →
   Play Integrity API → Link Cloud project**.
2. Upload a build signed with the production key at least once (the API checks
   the signing certificate).
3. Copy the **Cloud project number** (not the ID) from the project dashboard.

### 2.3 Backend
```bash
export GOOGLE_SA_JSON=/etc/walker/play-integrity-sa.json
export ANDROID_PACKAGE=com.walkerpro.app
export PLAY_INTEGRITY_MODE=enforce     # shadow (default) | enforce
```

* `shadow` — verifies when possible, records `integrity_unverified`, never blocks.
* `enforce` — rejects `/v1/steps` with **403** when the token is missing/invalid.

### 2.4 App
```kotlin
// app/build.gradle.kts
buildConfigField("String", "PLAY_INTEGRITY_CLOUD_PROJECT", "\"123456789012\"")
```
`Integrity.token()` then returns a standard integrity token, sent as
`X-Integrity-Token`; the server verifies `MEETS_DEVICE_INTEGRITY` and
`PLAY_RECOGNIZED`.

### 2.5 Constraints to expect
- Only builds installed **from Play** (internal track is fine) can obtain tokens.
- Debug/sideloaded builds return no token → keep `shadow` mode for dev.
- Tokens are single-use and short-lived; request one per sync.
- Emulators generally fail `MEETS_DEVICE_INTEGRITY`.

## 3. Environment reference

| Variable | Purpose |
|---|---|
| `TLS_KEY` / `TLS_CERT` | enable HTTPS |
| `WALKER_DB` | SQLite path (default `./walker.db`) |
| `GOOGLE_SA_JSON` | service-account key for Play Integrity |
| `ANDROID_PACKAGE` | package name verified by the API |
| `PLAY_INTEGRITY_MODE` | `shadow` or `enforce` |
| `WALKER_DEBUG` | `1` enables `POST /v1/_grant` (never in production) |

## 4. Pre-launch checklist

- [ ] Real HTTPS host + certificate, `API_BASE_URL` updated
- [ ] Dev CA pin and `walker_ca.pem` removed
- [ ] `WALKER_DEBUG` unset (grant endpoint disabled)
- [ ] `PLAY_INTEGRITY_MODE=enforce` with valid service account
- [ ] Package renamed from `com.example.stepclone` to `com.walkerpro.app`
- [ ] Database backed up / migrated (WAL files included)
- [ ] Rate limiting + request logging at the proxy


---

## 5. Play upload bundle (prepared)

| Item | Value |
|---|---|
| Package | `com.walkerpro.app` |
| Version | 1.0.0 (versionCode 3) |
| Bundle | `dist/walkerpro-1.0.0.aab` (8.8 MB, signed) |
| Universal APK | `dist/walkerpro-1.0.0.apk` (for sideload QA) |
| Upload keystore | `~/Tools/walker-secrets/walker-upload.jks` (alias `walker`) |
| Keystore SHA-256 | `75:09:BC:69:03:FE:CC:D6:90:38:E3:B9:FD:D6:C4:0D:2D:D8:D8:C5:A6:F4:F1:FE:2F:14:C7:6E:8C:1B:50:38` |
| Password file | `~/Tools/walker-secrets/keystore.pass` (chmod 600) |

**Back up the keystore and password now.** Losing them means you cannot ship
updates under the same app identity unless Play App Signing is enabled and you
use the upload-key reset flow.

### Rebuild
```bash
PASS=$(cat ~/Tools/walker-secrets/keystore.pass)
WALKER_KEYSTORE=$HOME/Tools/walker-secrets/walker-upload.jks \
WALKER_STORE_PASS="$PASS" WALKER_KEY_ALIAS=walker WALKER_KEY_PASS="$PASS" \
  ~/Tools/gradle-8.14.3/bin/gradle bundleRelease
```

### Upload
1. Play Console → **Create app** → name `Walker pro`, package `com.walkerpro.app`.
2. **Internal testing → Create new release → Upload** `walkerpro-1.0.0.aab`.
3. Complete Data safety + Health Connect declaration (steps, health data).
4. Add testers, install from the Play link (required for Play Integrity tokens).
5. Then set `ANDROID_PACKAGE=com.walkerpro.app` and `PLAY_INTEGRITY_MODE=enforce`.
