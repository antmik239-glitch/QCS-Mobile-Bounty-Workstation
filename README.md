# QCS Mobile Bounty Workstation

Native Android app for the QCS bug-bounty workstation. A full-screen WebView
loads the approved landing interface from the app's assets — no server, no
network scanning, nothing is submitted anywhere. Notes, targets, findings and
report drafts save on the phone (localStorage).

- Package: `com.qcs.bountyworkstation`
- Version: 1.1.0 (versionCode 2)
- minSdk 24 (Android 7.0+), targetSdk / compileSdk 34 (Android 14)

## The landing design (approved)

- **Whole page white, clean, no designs at all** except one tiny Android
  robot running along the bottom edge, small and slow. All text is black.
  The page feels almost 3D from a barely-noticeable frame shadow.
- **Notes for the current bounty, centered on screen**, in plain black text
  (Inter / Samsung-type sans). Current target: **Hyatt** on HackerOne —
  scope is **NOT verified**, check the HackerOne policy first.
- **Nothing else** except the QCL logo as plain black text (`QCL.`) in
  the top corner — no black backdrop behind it — and the bottom bar.
- **No header at the top. No boxes, no cards, no panels.** All wording
  floats on the page.
- **A barely-noticeable frame shadow** around all four sides of the
  screen, and the **oval category bar at the bottom** floats with a soft
  3D shadow. The bar is draggable — move it anywhere and it stays where
  you put it. Recon, Targets, Findings, Reports, Tools, Settings.

Other tabs keep the same plain floating-text style: Recon (9-step workflow,
`./recon.sh discover` / `scan`, `approved_hosts.txt` warning), Targets
(Hyatt, scope NOT verified), Findings (5 qualification checks, severity
separate from bounty), Reports (draft + copy, never auto-submits), Tools
(subfinder / httpx / nuclei with the Termux paths), Settings (strict
verified-scope-only).

## Termux — run recon inside the app (APK only)

The APK connects to Termux on the phone and runs the recon tools from
inside QCS. The website cannot do this — a browser page cannot run
Termux commands, so on the website the Run buttons say so and point
at the APK.

- Recon tab: Run discover / Run scan in Termux, or Open live in Termux.
  Tools tab: subfinder / httpx / nuclei checks. Output comes back into
  the Recon run log, and can be saved as evidence on a finding.
- Safety: nothing runs until scope is marked verified in Targets, the
  exact hostname is on the Approved hosts list, and you confirm the
  exact command shown. Only five fixed commands exist; no auto-exploit,
  no auto-submit. Hyatt scope is NOT verified by default.
- One-time setup on the phone: in Termux run
  `echo 'allow-external-apps=true' >> ~/.termux/termux.properties`
  then `termux-reload-settings`; grant QCS the permission in
  Settings > Apps > QCS > Permissions > Additional permissions.
  Termux 0.109+ is needed to get results back. Termux:API is not needed.

## Install the APK

Get the APK from the **v1.0.0 release** (or build it below).

1. Download the APK to the phone.
2. Open it in Downloads and tap **Install**.
3. If Android blocks it, allow **"Install unknown apps"** for the browser
   or file manager when prompted, then tap Install again.
4. Open **QCS Mobile Bounty Workstation**.

> If you already have an older QCS install and Android says "package
> conflicts with an existing package", **uninstall the old app first**,
> then install this one. That was caused by an early build signing each
> APK with a fresh key; the signing key is now persistent
> (`android/qcs-release.keystore`, never committed to this repo), so future
> updates install over the app without uninstalling. Uninstalling deletes
> the notes saved in the old app.

## Rebuild the APK

The Android project source is in `android/`.

```sh
cd android
./build-manual.sh
# -> ../app-debug.apk
```

The script builds without Gradle: `aapt2 compile` → `aapt2 link` →
`javac` → `jar` → `d8` → add `classes.dex` → `zipalign` →
`apksigner sign` with the persistent keystore at
`android/qcs-release.keystore` (generated once if missing, never deleted
by the script). Gradle 8.2 is present in the project for reference, but
its launcher↔daemon socket handshake fails in the sandbox it was built in
("Could not receive a message from the daemon"), so the manual script is
the working build path. Needs JDK 17 and Android SDK 34 (build-tools
34.0.0) — see [BUILD_NOTES.md](BUILD_NOTES.md) for the exact toolchain.

**Never commit a keystore.** `*.keystore` and `*.jks` are gitignored. If
you lose `qcs-release.keystore`, the next APK gets a new signature and
phones with the old install will have to uninstall first.

## Layout

```text
interface/
  index.html            # the approved landing interface (single file)
  background.png        # Ant's screenshot art (floating elements only)
  screenshots/          # 01-home … 07-settings, phone-sized previews
android/
  build-manual.sh       # working APK build (no Gradle daemon needed)
  build.gradle.kts / settings.gradle / gradle.properties
  app/src/main/
    AndroidManifest.xml
    java/com/qcs/bountyworkstation/MainActivity.java
    assets/index.html + background.png   # copied from interface/ at build time
    res/                # launcher icons, strings, styles
BUILD_NOTES.md          # toolchain, verification, install steps
```

Note: `interface/background.png`, the screenshots, and the launcher icon
PNGs are binary assets. If any are missing from a checkout, add them via
the GitHub web upload — the app still runs without `background.png`, just
without the floating art.
