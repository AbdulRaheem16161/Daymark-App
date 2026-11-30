# Daymark

Daymark is a visual daily time journal with day and week views, activity charts, a timeline, book progress, themes, and Android daily reminders.

## Public app and journal

This public repository hosts the Daymark web app and its shared journal:

- App interface: `index.html`, `manifest.webmanifest`, and `sw.js`
- Shared journal: `sync/journal.json`
- Hosted app: https://abdulraheem16161.github.io/Daymark-App/

The GitHub Pages site is published from the root of the `main` branch. The repository and site are public, so anyone can read the app source and journal entries.

The Android app loads the hosted interface and checks for a new interface revision when opened, when it returns to the foreground, and periodically while open. For ordinary web-interface changes, update the web files and bump the `daymark-revision` value in `index.html`. GitHub Pages may take a short time to publish a commit.

## Daily reminders

Android reminder UI and settings live in `index.html`. The native Android alarm bridge and receiver are kept under `native/android/app/src/main/` as source references. A reminder is saved on the device, scheduled with Android exact alarms, repeats daily, and is restored after reboot or app replacement. It uses Android notifications with one of the phone's alarm tones; Daymark does not need to keep a background service running.

The user must allow notifications and grant the Android **Alarms & reminders** special access. If either is disabled, the app shows which step is needed and exact delivery cannot be guaranteed. Android or phone-manufacturer settings can still restrict alerts; do not use Force stop if expecting alarms, because Android pauses alarms for force-stopped apps until the app is opened again. Ordinary web-interface changes need no APK; any change to the native alarm bridge or Android permissions requires a new APK.

## Shared journal

The Android app reads `sync/journal.json` from this repository. The connected journal is read-only in Daymark; Codex or a repository editor commits journal changes. A public repository makes every entry in this file readable by anyone.
