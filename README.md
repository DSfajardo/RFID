# RFID Attendance — Android NFC Reader

A small Android app that reads a tag's UID on NFC tap and POSTs it to a
configurable server URL, so it can act as a phone-based alternative to your
RC522-connected PC reader.

## What it does

1. On tap, reads the tag's UID (works with 13.56MHz cards — MIFARE
   Classic/Ultralight, NTAG21x, etc. — NOT 125kHz prox cards).
2. Sends this JSON via HTTP POST to whatever URL you set in the app:

```json
{
  "uid": "04A1B2C3",
  "uid_formatted": "04:A1:B2:C3",
  "timestamp": "2026-08-04T10:15:00+08:00",
  "source": "android_nfc"
}
```

3. The server URL is editable directly in the app (saved locally), so you
   can point it at your existing attendance backend — it doesn't have to be
   the stub included here.

## Building it

You'll need Android Studio (Hedgehog or newer) since this project wasn't
built inside this chat's sandbox — there's no Android SDK here.

1. Open the `RFIDAttendance/` folder in Android Studio as an existing
   project (it'll pick up `settings.gradle` automatically).
2. Let Gradle sync — it'll pull the AndroidX, Material, and OkHttp
   dependencies listed in `app/build.gradle`.
3. Connect a physical Android phone with NFC (the emulator doesn't support
   NFC) and hit Run. USB debugging must be enabled on the phone.
4. On first launch, set the Server URL field to your backend's endpoint and
   tap Save.

## Wiring it to your existing browser attendance page

Your current flow is: RC522 → Python bridge → browser page. The included
`server_stub/attendance_receiver.py` shows one way to bridge phone taps into
that same pattern:

- The app POSTs to `/attendance/scan`
- The stub server re-broadcasts each tap over Server-Sent Events at
  `/events`
- Your browser page can subscribe to `/events` with a plain `EventSource`
  connection, the same way it might already be listening to your RC522
  bridge over WebSocket

If your existing backend already has an endpoint that accepts a UID, skip
the stub entirely — just point the app's Server URL field at that endpoint
and adjust the field names in `MainActivity.kt`'s `sendToServer()` if it
expects different JSON keys.

## Building via GitHub Actions (no local Android Studio needed)

A workflow is already included at `.github/workflows/build.yml` — it builds
a debug APK automatically and makes it downloadable.

1. Create a new repository on GitHub (public or private, doesn't matter).
2. Push this whole `RFIDAttendance/` folder to it:
   ```
   cd RFIDAttendance
   git init
   git add .
   git commit -m "Initial commit"
   git branch -M main
   git remote add origin https://github.com/YOUR_USERNAME/YOUR_REPO.git
   git push -u origin main
   ```
3. On GitHub, go to your repo's **Actions** tab. You should see a "Build
   APK" workflow run start automatically (triggered by the push). It takes
   a few minutes.
4. Once it finishes with a green checkmark, click into that run, scroll to
   **Artifacts** at the bottom, and download `RFIDAttendance-debug-apk`.
   It downloads as a `.zip` — unzip it to get `app-debug.apk`.
5. Transfer `app-debug.apk` to your phone (Google Drive, email, USB, etc.)
   and tap it to install. You'll need to allow "install from unknown
   sources" the first time.

If you ever want to trigger a rebuild without pushing new code, go to
**Actions → Build APK → Run workflow** (enabled via the `workflow_dispatch`
trigger in the workflow file).

## Known limitations

- **Android only.** iPhone Safari doesn't expose NFC tag reading to
  third-party apps at all, so this specific approach won't extend to iOS
  devices as a backup station.
- **125kHz cards won't work.** If any of your existing cards are prox-style
  (EM4100/T5577/HID Prox), phone NFC can't read them regardless of app —
  that's a hardware frequency limitation, not a software one. Worth
  double-checking your card stock before rolling this out.
- **Screen must be on and app in foreground** for reliable reads (uses
  Android's foreground dispatch). Background/screen-off tag reads are
  possible via `TECH_DISCOVERED` intent filters but are less reliable across
  device manufacturers — foreground mode is more predictable for a kiosk
  use case.
- Cleartext HTTP is allowed in the manifest for LAN testing
  (`usesCleartextTraffic="true"`). If you deploy this beyond your local
  network, use HTTPS and remove that flag.
