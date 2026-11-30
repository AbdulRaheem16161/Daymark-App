# Daymark

Daymark is a visual daily time journal with day and week charts, a timeline, book progress, themes, GitHub journal sync, and Android daily reminders.

## Public app and journal

- App: https://abdulraheem16161.github.io/Daymark-App/
- Shared journal: `sync/journal.json`
- The Android app downloads the shared journal from this public repository. It is read-only in the app; journal changes are committed here.
- The repository and journal are public, so anyone can read the journal entries.

The Android app loads the interface from GitHub Pages and checks for web-interface revisions when opened and periodically while running. Ordinary interface changes do not need a new APK.

## Daily reminders

The interface lives in `index.html`. Native Android sources are under `native/android/app/src/main/`. Reminders are stored on the phone, scheduled as exact daily alarms, and restored after reboot or time changes. When a reminder fires, a foreground media service repeats the selected phone alarm tone until you tap **Stop** in its notification. The foreground service runs only while the alarm is sounding.

Allow notifications and grant **Alarms & reminders** in Android settings. Swiping Daymark away is fine; Android force-stop, disabled notifications, revoked alarm access, or powering off the phone can prevent a reminder from sounding. Phone alarm volume and Do Not Disturb settings also apply. Changes to native Android code or permissions require a new APK.
