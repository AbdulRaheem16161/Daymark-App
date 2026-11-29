# Daymark

Daymark is a visual daily time journal with day and week views, activity charts, a timeline, book progress, and themes.

## Public app and journal

This public repository hosts both the Daymark web app and its shared journal:

- App interface: `index.html`, `manifest.webmanifest`, and `sw.js`
- Shared journal: `sync/journal.json`
- Hosted app: https://abdulraheem16161.github.io/Daymark-App/

The GitHub Pages site is published from the root of the `main` branch. Because the repository and site are public, anyone can read the app source and all journal entries.

The Android app loads the hosted interface and checks the repository for a new interface revision when opened, when it returns to the foreground, and periodically while open. For normal web-interface changes, update the web files and bump the `daymark-revision` value in `index.html`. GitHub Pages may take a short time to publish a commit. Android-specific changes can still require a new APK.

The Android app automatically reads `sync/journal.json` from this repository. The connected journal is read-only in the app; journal edits are committed to this file by Codex or a repository editor.
