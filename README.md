# GlassDialer

A calm, frosted-glass phone dialer for Android — developed by Henri.

GlassDialer replaces the default phone app with a tidy glass interface:
a 3D background that reacts to how you tilt your phone, round avatars,
and everything directly in its place. No ads, no account, no tracking —
your contacts, call history and settings stay on your device.

Current version: **16.4** · Android 8.0 (API 26) or newer ·
Package: `com.glass.dialer`

## Screenshots

![GlassDialer screenshots](screenshots/glassdialer-screenshots-clean.jpg)

## Features

- **Four tabs** — Favorites, Recents, Contacts, Keypad — plus settings
  behind the ⋮ menu, like you know it from other apps
- **Glass look** with 14 color themes, light/dark/AMOLED/time-of-day
  modes (AMOLED + petals effect are the fresh-install default; your
  saved settings are kept on update), your own photo as background (glass blur + dimming, accent
  color from the photo) and saved "Looks"
- **Background effects** behind the content: snow, rain, stars, fog,
  embers, petals — plus the tilting 3D glass shapes
- **Global search** for contacts, history, unknown numbers, notes,
  settings and actions; contact search with T9 and without umlauts
- **Contact details**, tidied up: one clear date, compact history,
  calm statistics line, full history on tap, best time to call,
  birthday, country (when it isn't your own) and spam risk. Label,
  callback reminder, speed dial, note and sharing actions sit in
  compact rows that only expand when you tap them (16.3), and the
  card opens more smoothly
- **Birthday reminders** (opt-in): the evening before, on the day, or
  both — with Call/Message buttons right in the notification
- **QR codes**: share a contact as a QR code or save it as an image;
  import vCard, MECARD and `tel:` texts from other QR codes
- **Spam protection** with blocklist, suspicious-prefix warnings,
  quiet hours and a family whitelist
- **Statistics**: calls, talk time, top contacts, 7- and 30-day charts
- **Backup** export/import, optionally password-encrypted
  (AES-GCM + PBKDF2)
- **Optional call recording** (16.4, off by default, Settings → Calls):
  recordings stay on your phone and can be played, shared or deleted in
  the app. Honest limit: Android blocks the phone audio track for
  third-party apps (the Samsung dialer is a system app), so on many
  phones only your own voice is captured or the recording stays silent.
  Only record with the other person's consent and check your local laws
- **Home-screen widget** with favorites and dynamic shortcuts
- **6 languages**: English (default on fresh install), Deutsch,
  Español, Français, 日本語, Türkçe — switchable any time in settings

## Build

You need JDK 17 and the Android SDK (platform 34). With Gradle 8.9:

```bash
gradle assembleDebug
```

The debug APK lands in `app/build/outputs/apk/debug/app-debug.apk`.
The included GitHub Actions workflow (`.github/workflows/build.yml`)
builds the same APK on every push and uploads it as an artifact.

The app itself is a small native shell (Java, no external dependencies)
around a single self-contained web UI in
`app/src/main/assets/index.html`.

## Download & install

GlassDialer is not on the Play Store yet. Every push builds a debug APK
with GitHub Actions: open the **Actions** tab of this repository, pick
the latest **Build APK** run and download the **GlassDialer-APK**
artifact. Tagged versions (`v16.4`, …) also get the APK attached to a
GitHub Release.

Install the APK from your Files app (Downloads), allow installs from
that source when Android asks, and choose "Install anyway" past the
not-from-the-Play-Store warning. Then set GlassDialer as your default
phone app — the app walks you through the steps, including Android's
"restricted settings" switch for sideloaded apps (Settings → Apps →
GlassDialer → ⋮ → "Allow restricted settings").

## Permissions

GlassDialer only asks for what a phone app needs: contacts and call
history (to show them), phone (to place and manage calls), call
screening (spam protection), notifications and exact alarms (callback
and birthday reminders), photo access only when you pick a
background photo yourself, and microphone access only if you switch on
the optional call recording yourself (off by default). No internet
permission, no location.

## Privacy

Everything happens locally on your phone. GlassDialer has no server,
no account and no analytics. Settings backups only leave the device
when you export or share them yourself; a password-encrypted backup
stays unreadable without your password.

## License

All rights reserved. The source is published so you can look at it,
build it and install it; please ask Henri before reusing it in your
own projects.

---

*GlassDialer wird von Henri entwickelt. Die App gibt es auf Deutsch,
Englisch, Spanisch, Französisch, Japanisch und Türkisch; bei einer
Neuinstallation startet sie auf Englisch.*
