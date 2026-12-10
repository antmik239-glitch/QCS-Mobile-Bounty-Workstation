# QCS Mobile Bounty Workstation

Native Android app for the QCS bug-bounty workstation. A full-screen WebView
loads the approved landing interface from the app's assets — no server, no
network scanning, nothing is submitted anywhere. Notes, targets, findings and
report drafts save on the phone (localStorage).

- Package: `com.qcs.bountyworkstation`
- Version: 2.8.0 (versionCode 22)
- minSdk 24 (Android 7.0+), targetSdk / compileSdk 34 (Android 14)

## The landing design (approved)

- **Whole page white.** The hyper-realistic art (hooded code figure + red
  circuit lines, from Ant's screenshot) is only two subtle floating elements
  around the centered notes, at 15–20% opacity, slowly drifting. Live
  background animation is subtle only.
- **Notes for the current bounty, centered on screen**, in plain black text
  (Inter / Samsung-type sans). Current target: **Hyatt** on HackerOne —
  scope is **NOT verified**, check the HackerOne policy first.
- **Nothing else** except the QCL logo as plain black text (`QCL.` with a
  red period) — no black backdrop behind it — and the bottom bar.
- **No header at the top. No boxes, no cards, no panels.** All wording
  floats on the page.
- **Black shadowing on the left and right sides** of the screen, and around
  the **floating category bar at the bottom**, so the page feels 3D. The bar
  is one floating pill: Recon, Targets, Findings, Reports, Tools, Settings.

Other tabs keep the same plain floating-text style: Recon (9-step workflow,
`./recon.sh discover` / `scan` (discover now uses subfinder `-all` + amass v5 +
wordlist brute-force, then dnsx for live hosts only + anew to remove
duplicates; Results view at the top lists live subdomains, JavaScript
files, API routes, JS endpoints found by jsluice, flagged secrets, source
maps, hidden pages and hidden parameters in plain English, plus the detected
tech stack — "Runs on WordPress / React / …" — and a 403/401 is shown as a
live app behind auth, not a dead end), one-tap "Crawl
site" (katana + gau, this host only, depth 3, rate-limited), one-tap
"Check JavaScript for secrets" (jsluice reads the real JavaScript syntax
tree to find dynamically-built endpoints plus secrets with context, a
source-map check that only asks whether a .js.map exists and how big it
is, and the built-in pattern check as fallback — previews masked, leads
only; any secret can be checked with TruffleHog's --only-verified only
when Ant taps "Check if this key is live" on that one secret and
confirms), one-tap "Find hidden pages" (ffuf, common page/file names, rate-limited, this host only), one-tap "Find hidden parameters" (ParamSpider mines web archives first — no traffic to the site — then Arjun brute-forces hidden GET/POST/JSON parameters, rate-limited, this host only), one-tap "Check for XSS" (dalfox v2 pipe — tests the parameter URLs from the crawl and ParamSpider for reflected + DOM XSS, rate-limited, this host only, with a test link (PoC) per hit; every hit is a lead only until Ant opens the test link himself and sees the test code run; stored XSS is not in the quick check and is called out as a by-hand check — dalfox sends payloads, so only where the program allows that kind of testing), `approved_hosts.txt` warning), Targets
(Hyatt, scope NOT verified), Findings (tap any finding for a plain-English explainer — what it means, real or false positive, what to check next, plus the 5 qualification checks; "Use in report" fills the report draft; "Test for IDOR" is a manual walkthrough for checking whether one account can see another's data — two test accounts, a per-target checklist, dead-end guidance, and "Save as finding" with the exact steps and both IDs), Reports (draft + copy, never auto-submits), Tools
(subfinder / httpx / nuclei / dnsx / anew / katana / gau / amass / ffuf / paramspider / arjun / dalfox / jsluice / trufflehog / gitleaks with the Termux paths; amass install block is now v5; dalfox install block is `go install github.com/hahwul/dalfox/v2@latest`; a free-API-keys section explains the one-time `~/.config/subfinder/provider-config.yaml` setup — Chaos, Censys, GitHub, SecurityTrails, VirusTotal — with no key ever stored in the app), Settings (strict
verified-scope-only).

## Install the APK

Get the APK from the latest download link sent with the release
(currently `QCS-Workstation-v2.6.0.apk`) — there is no GitHub Releases
page for this repo, so the APK is shared as a download link, not a
release — or build it below.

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
