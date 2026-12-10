## v2.8.0 — Final batch: one-button "Find vulnerabilities" (2026-12-10)

- **One big button, the main path:** Home now opens with a big **Find vulnerabilities** button above the individual Run check button. One tap, one confirm, then the whole pipeline runs in order with no further taps: discover → crawl → hidden pages → hidden parameters → JavaScript secrets → scan (httpx + nuclei) → XSS (dalfox, only if parameterised URLs exist). The IDOR helper stays manual and is NOT in the pipeline. No new tabs, no new decisions — the crawl follows the headless toggle Ant already set (normal crawl by default, headless only if he ticked it on).
- **One confirm, in plain English:** it lists all seven steps with their usual times (about 17 minutes in total with a normal crawl) and the approved-host / rate-limited / non-destructive rules, then the pipeline sends each step without another confirm. Each step reuses its own existing one-tap kind and Termux template, so the fail-closed gate (scope verified AND approved host, re-checked in Java per step), the exact-host pinning and the rate limits are unchanged.
- **Never stalls on one step:** if a step's tool is missing, the result says so plainly, the step is noted, and the next step runs. If a step finds nothing, that is noted too and the pipeline moves on. If XSS has no parameterised URLs to test, it is skipped with a plain note and nothing is sent. Individual buttons are blocked while the pipeline runs (they would overwrite the run it is waiting for) and work again as soon as it finishes; a second tap on Find vulnerabilities while it runs is refused with an alert.
- **Results — one plain-English summary at the top:** "Found X live subdomains, Y hidden pages, Z possible secrets, N things flagged — tap one below to see it." "Things flagged" is scan hits + possible XSS. A second line says how many look most likely real (verified XSS + HIGH secrets) and to start there, or that nothing is proven yet — every item is a lead until checked by hand. Details and raw output stay underneath in the existing Results view, on tap, with the existing "Likely real / Check this" lines per finding. The summary is saved on the phone (one new key, `qcs:lastPipeline`) and shown again on load when there are results to back it up.
- **Timer/bar — one overall progress view:** the overall timer names the current step in plain English ("Finding vulnerabilities — step 4 of 7: Looking for hidden parameters · 4:32 elapsed · usually about 17 minutes in total") with an overall bar, and the existing per-step timer underneath names its step too. If the pipeline goes past the usual total time the bar stays full, the timer keeps ticking, and the note says "Taking longer than usual — still running" — it never hangs silently. Each step is still recorded in run history on its own, with duration and counts.
- **Refactor, no behaviour change for single runs:** `runInTermux` now confirms first and then calls a shared `sendRunToTermux` (no confirm, no alert) that the pipeline uses; single-run confirm/alert/gate behaviour is identical. MainActivity.java unchanged — no new Termux template was needed. All other localStorage keys unchanged.
- Verified in headless Chromium with a stubbed Termux bridge (harness: /tmp/qcs-v28-verify/build-test.js): 50/50 checks pass — JS clean, gate blocks with nothing sent, Fix-gate then Find vulnerabilities shows exactly one confirm listing all 7 steps, steps run in order discover → crawl → ffuf → params → jsfind → scan → xss, summary renders with counts + likely-real line, Results lists fill (sibling subdomain dropped), run history records 7 steps, individual Run check / Crawl site still work with their own confirms, double-tap refused, missing ffuf skipped with a plain note and the pipeline continues, XSS skipped with a note when no parameterised URLs exist, headless pref sends crawl-headless, over-time note shows and the pipeline still finishes, discover/ffuf/params unregressed. Screenshots: interface/screenshots-v28-verify/ (shot-home, shot-gate, shot-pipeline, shot-summary, shot-results). APK v2.8.0 (versionCode 22), apksigner verify passes (v2 + v3). Phone-side use NOT verified — Ant must install the APK and tap Find vulnerabilities on his phone; the full pipeline takes about 17 minutes on a real run.

## v2.7.0 — Batch 6 katana headless, cheap wins first (2026-12-10)

- **Cheap wins, unconditional (katana flags verified against the official README / v1.9.0 release notes):** the normal crawl template now runs `katana -fs fqdn -d 3 -jc -jsl -kf all -rl 5 -ct 4m -silent`. `-kf all` crawls robots.txt + sitemap.xml (needs depth ≥ 3 — we use -d 3); `-jsl` runs katana's built-in jsluice parsing for deep JS endpoint parsing (memory intensive, no extra install); `-ct 4m` plus a `timeout 300` shell wrapper bound the whole crawl so a crawl stuck on a 403/WAF site ends in ~5 minutes instead of hanging for 10 (Ant's Hyatt stuck crawl). All flags coexist with the existing -fs fqdn / -d 3 / -jc / -rl 5.
- **Headless crawl, opt-in only, off by default:** a checkbox under Crawl site in Recon ("Headless crawl — use a real browser") with the plain-English warning shown while it is on: "Headless needs Chrome and may be too heavy / may not work on your phone — try it, and if it fails, turn it off and use the normal crawl." Saved on the phone in one new localStorage key (`qcs:crawlHeadless`); the Home Crawl button follows the same choice. New `crawl-headless` template in MainActivity.java: `katana -hl -sc -nos -max-scroll-steps 5 -kf all -jsl -fs fqdn -d 3 -jc -rl 5 -ct 4m -silent` (headless hybrid, system Chrome, no-sandbox for Android, 5 scroll steps for lazy-loaded content), same fail-closed gate (scope verified AND approved host) and same exact-host pinning as the normal crawl. Timer expects ~3–5 minutes for headless.
- **Fallback, never a silent hang:** if Chrome is missing, katana is missing, or the headless run comes back empty, the template runs the normal crawl instead and emits a `QCS_NOTE` line; the app reads it and says which mode found the results in plain English — "Found with the headless crawl (a real browser) — these pages only show up after JavaScript runs." or "Headless didn't work on this phone, so it fell back to the normal crawl — these results are from the normal crawl." Headless and normal results both land in the existing JS files / API routes lists. If both katana and gau are missing it still fails clearly with the install message (exit 2).
- **dnsx wildcard filtering:** the final dnsx step in Run check now gets `-wd <domain>` (verified: dnsx `-wd` / `-auto-wildcard`, v1.3.x) — keeps real hosts, drops fake wildcard ones. Stated honestly in Tools: Ant's empty discovered file on Dec 9 was more likely Termux DNS failing than a wildcard, so this is not a fix for that, it just keeps the list clean.
- **GraphQL note, Tools only:** graphw00f (finds out if a site runs GraphQL and how it is set up) and clairvoyance (reads a GraphQL schema) are noted as a later item in Tools — guidance only, no new button.
- **Tools:** crawl paragraph now explains -kf all / -jsl (built into katana, nothing extra to install) and the 5-minute bound; headless paragraph with the `pkg install chromium` install line; chromium added to the confirmed-tools list (`/data/data/com.termux/files/usr/bin/chromium`); GraphQL and dnsx-wildcard notes as above.
- All other localStorage keys unchanged. No auto-exploit, no auto-submit. Gate, one-tap flow, timer/bar and Results view untouched otherwise.
- Verified in headless Chromium with a stubbed Termux bridge (harness: /tmp/qcs-v27-verify/build-test.py): 21/21 checks pass — JS clean, toggle off by default with warning, toggle persists, gate blocks crawl-headless when scope unverified or host unapproved (nothing sent), toggle on sends kind=crawl-headless with ~3–5 min timer, toggle off sends kind=crawl, headless success parses to JS/API lists with sibling dropped and the headless mode note, fallback parses with the fell-back note, empty fallback says Nothing found yet + fell-back note, normal crawl unregressed, Tools text present, only new key qcs:crawlHeadless, discover/ffuf unregressed. Shell templates also run-tested with stub katana/gau/chromium (6 scenarios: normal crawl flags, headless OK, no-Chrome fallback, empty-headless fallback, katana-missing gau-only, both-missing error exit 2). Screenshots: interface/screenshots-v27-verify/ (shot-headless, shot-headless-result). APK v2.7.0 (versionCode 21), apksigner verify passes (v2 + v3). Phone-side use NOT verified — Ant must install chromium (`pkg install chromium`) and try the headless toggle on his phone; headless on a phone is unproven and may be too heavy.


- **One-tap "Check for XSS" (dalfox v2):** a new button in Recon (always there, like Crawl site) and on Home once parameters are found (new `qcs:paramsDone` flag — set when a params run or a crawl finds parameterised URLs). Same one-tap shape as every other run: fail-closed gate (scope verified AND approved host), confirm dialog showing the exact command, then the fixed `xss` template in MainActivity.java.
- **How the template works:** it builds the input list file-first from the saved crawl and ParamSpider files (`crawl_<domain>/katana.txt` + `gau.txt` + `params_<domain>/paramspider.txt`) — only URLs on the exact approved host that actually have a query string, deduped, capped at 50 so the run stays ~2–3 minutes. If there are none, it stops with a clear message and sends nothing. Then `cat urls.txt | dalfox pipe --format json -o xss_<domain>/dalfox.json --worker 5 --delay 200 --skip-bav --timeout 15` — reflected + DOM mining (on by default), XSS-only (BAV skipped), slow and polite, no `--waf-evasion`, no proxy, no blind-XSS callback. Dalfox's own stdout is discarded so a long report cannot push the machine-readable lines past Termux's 100KB result limit; the JSON report is the source of truth, saved under `xss_<domain>/`. A small Python step reads `dalfox.json` (v2 flat array, or a v3-style `{findings:[...]}` envelope) and emits one `QCS_XSS|kind|verified|param|endpoint|poc|severity|evidence` line per finding, deduped per (endpoint, parameter, kind), keeping the strongest result (verified V beats reflected R beats grep G). If dalfox is missing, the run fails clearly with the install block; if python3 is missing, a QCS_NOTE says so and the app points at the saved JSON.
- **Results — new "Possible XSS" group:** each item in plain English with the parameter, the URL, the type (reflected / stored / DOM) and a clear line — "Dalfox proved this one — its test code actually ran in the page. Likely real" for verified hits, "The test text came back in the page, but Dalfox did not prove it runs. Check this" for reflected-only, plus the DOM wording. The PoC (test link) shows only on tap — the app never loads it — with "open this link in a browser yourself" guidance. Every item is a lead only; "Save as finding" is wired in (title, asset, and the PoC + dalfox's note saved as evidence, same pattern as the IDOR save).
- **Stored XSS, stated honestly:** dalfox's pipe mode cannot prove stored XSS — it needs the payload to show up on a different page later (dalfox's sxss mode, two URLs) — so the app says so plainly in the button caution, the result text, and Tools, instead of pretending it was covered. If a stored-type hit ever comes back (sxss inject type), it renders as Stored XSS.
- **Caution, not buried:** the button area in Recon, the confirm dialog, the result text, and Tools all say it in plain English — dalfox sends test code to the site, so only on an approved host and only where the program allows that kind of testing; check the Hyatt/Unity program rules first.
- **Tools:** dalfox row (~/go/bin/dalfox) plus install block with Copy button: `go install github.com/hahwul/dalfox/v2@latest` (verified against the official dalfox README — pkg.go.dev/github.com/hahwul/dalfox/v2 — and the v2 JSON layout: `type` V/R/G, `param`, `inject_type`, `data` = PoC URL, `severity`, `message_str`).
- **Timer/bar:** XSS expected ~2–3 minutes (150s); run history entry with duration and "possible XSS" count.
- All localStorage keys unchanged except the two new ones (`qcs:paramsDone`, `qcs:results.xss` field — older saved results gain the empty `xss` list on load). No auto-exploit, no auto-submit. Gate, one-tap flow, timer/bar and Results view untouched otherwise.
- Verified in headless Chromium with a stubbed Termux bridge (harness: /tmp/qcs-v26-verify/build-test.py): 23/23 checks pass — JS clean, gate blocks with nothing sent, Fix-gate then Check for XSS sends kind=xss, stubbed dalfox result parses to the Possible XSS list (verified reflected + reflected-only + DOM, exact-host filtered, sibling dropped), PoC shows on tap, Save as finding lands in Findings with title/asset/evidence (PoC), missing-dalfox result shows the plain-English install message, no-parameter-URLs result shows its own message, timer/bar and run history (duration + count) work, discover/ffuf/params unregressed. Screenshots: interface/screenshots-v26-verify/ (shot-xss, shot-xss-saved). APK v2.6.0 (versionCode 20), apksigner verify passes (v2 + v3). Phone-side use NOT verified — Ant must install dalfox and tap Check for XSS on his phone.

## v2.5.0 — Batch 4 IDOR/BOLA testing helper (2026-12-10)

- **Manual IDOR/BOLA walkthrough, no new tab:** a new "Test for IDOR"
  view, reached from Findings and from the Results view in Recon (plus a
  "Test for IDOR" link inside the explainer of any IDOR finding). Plain
  English, no jargon: what IDOR is, five steps (make two test accounts —
  for Unity self-register with a @bugcrowdninja.com email, for Hyatt /
  Confluence two test accounts on the target's own test setup, never
  another real user's account; log in as A and note the ID; log in as B
  and swap in A's ID; check whether B can read, change or delete A's
  data — changing/deleting is the higher-value case; if yes, save it as
  a finding with the exact steps, the two IDs and screenshots).
- **Dead-end guidance, stated plainly:** if B gets "not allowed", a 403,
  or only sees B's own data, that is NOT a bug — the site checked, and
  the check works — with what to try next (different object type,
  different endpoint, API instead of the web page, check the API route
  list from the crawl). If the ID is a random long token (UUID) that
  cannot be guessed, that is usually safe — move on.
- **Scope notes per target:** Unity's 9 exact hosts only (id, api,
  cloud, store, pay, player-login, services.unity.com + Unity Editor
  LTS archive + Unity Hub download), no wildcard, subdomain takeovers
  and automated-tool reports excluded — manual checking is the whole
  game. Hyatt: only www.hyatt.com approved, en/blogo/homepage2 are
  leads only. Confluence: needs Ant's own test instance, manual macro
  testing.
- **Per-target checklist, saved on the phone:** six object types
  (Profile, Order or booking, File or download, API object from the
  crawl, Message or comment, Other object), one tap cycles not tried →
  tried, blocked (not a bug) → found it, B saw A's data. State is kept
  per target (Unity / Hyatt / Confluence) in one new localStorage key
  (qcs:idorChecks) — all existing keys unchanged.
- **Save as finding, wired into the flow:** when any object is ticked
  "found it", a form appears with the object prefilled, fields for
  Account A's ID and Account B's ID (both required — a finding without
  them is not provable), what B could do (read / change / delete,
  single choice), and a steps + evidence box prefilled with the
  walkthrough steps. Saving adds the finding (title e.g. "IDOR — B
  could read A's profile (Unity)", asset services.unity.com) and stores
  the full steps + both IDs as evidence (qcs:evidence, same pattern as
  "Save last output as evidence"). The saved finding opens the existing
  IDOR explainer, which now shows a "Test for IDOR" link; non-IDOR
  findings hide it.
- Manual only, by design: the helper sends nothing to Termux, runs no
  command, and needs no scope gate — it is a walkthrough Ant does by
  hand in his browser. No auto-exploit, no auto-submit. Gate, one-tap
  flow, timer/bar and Results view untouched.
- Verified in headless Chromium with a stubbed Termux bridge (harness:
  /tmp/qcs-v25-verify/build-test.py): 24/24 checks pass — JS clean,
  helper opens with 5 steps + dead-end guidance, scope notes per
  target, checklist cycles and persists per target, save blocked
  without both IDs, save lands in Findings with title/asset/evidence
  (both IDs, steps), explainer link shows only for IDOR findings, zero
  Termux calls through the whole flow, gate/discover/ffuf unregressed.
  Screenshots: interface/screenshots-v25-verify/ (shot-idor,
  shot-idor-saved). APK v2.5.0 (versionCode 19), apksigner verify
  passes (v2 + v3). Phone-side use NOT verified — Ant must try the
  walkthrough on his phone.

## v2.4.0 — Batch 3 real JS analysis: jsluice, source maps, trufflehog/gitleaks (2026-12-10)

- **Real JavaScript analysis (jsluice):** "Check JavaScript for secrets"
  now runs jsluice (BishopFox, Go) over the downloaded JS files, on top of
  the existing regex finder. jsluice parses the real JavaScript syntax
  tree, so it finds endpoints built while the app runs — string
  concatenation, fetch() calls, query and body parameters (the EXPR
  placeholder marks the parts it cannot know) — plus secrets with the
  code around them as context. Results land in the Results view as a new
  "JS endpoints" list (dynamic endpoint, file:line, plain-English note:
  how the app calls it, whether part of the address is built at run
  time, what it sends) and the existing "Flagged secrets" list now marks
  jsluice finds with "(jsluice)" and shows the context keys
  ("Found in code that also mentions: apiKey, apiURL"). If jsluice is
  not installed, the run falls back to the built-in pattern check and
  says so plainly — the check never fails just because jsluice is not
  there. If python3 is missing, jsluice's raw output cannot be read
  safely, so it is skipped the same way (note, then regex fallback).
  Install block verified against jsluice's own README:
  `go install github.com/BishopFox/jsluice/cmd/jsluice@latest`
  (`urls -S` and `secrets` flags/output fields verified against the
  upstream docs).
- **Source-map check:** for each JS file the run asks for `<file>.js.map`
  with a HEAD request (and a 1-byte range GET if the server will not
  answer HEAD) — existence + size only, the map itself is NEVER
  downloaded, so a huge map costs nothing. A map that answers is flagged
  in Results in plain English ("This site ships its original source code
  in a map file — it can expose full original source") with its size
  (KB/MB from the server's own headers).
- **Is a found key actually live? (trufflehog/gitleaks):** Tools has
  plain-English guidance — TruffleHog with --only-verified asks the real
  service whether a key still works; Gitleaks only finds keys and cannot
  tell you if one is live — with install blocks for both, verified
  against the projects' own docs (`go install
  github.com/trufflesecurity/trufflehog/v3@latest` and `go install
  github.com/gitleaks/gitleaks/v8@latest`). Every secret in Results now
  has a "Check if this key is live" action: it runs ONLY when Ant taps
  it on one specific secret and confirms the exact command
  (`trufflehog filesystem --only-verified` on the one saved JS file the
  secret came from), behind the same fail-closed gate (scope verified
  AND approved host). Nothing is verified on its own or in bulk, and the
  full secret value never reaches the app: trufflehog's raw output
  (which carries the value) is filtered in Termux and only
  QCS_VERIFY|YES / QCS_VERIFY|NO comes back. The secret value is also
  never sent to the app by jsluice: a small python3 step in Termux reads
  jsluice's JSONL, works out each hit's line number, masks every value
  to its first 8 characters, and only those masked lines reach the app.
- Gate unchanged and fail-closed: scope verified AND domain on Approved
  hosts, same confirm dialog. No auto-exploit, no auto-submit, no WAF
  bypass/proxy/TLS-spoofing. All localStorage keys unchanged (older
  saved results gain the new `jsEndpoints` + `sourcemaps` fields on
  load). Timer/bar cover jsfind (~1–3 min) and verify-secret (~1 min);
  run history records jsfind counts (endpoints, secrets, source maps).
- Verified in headless Chromium (CDP driver, harness:
  /tmp/qcs-v24-verify/build-test.py): 36/36 checks pass — JS clean,
  jsfind buttons hidden until a crawl, gate blocks jsfind (scope
  unverified / host not approved) with nothing sent, full jsfind result
  lists 2 dynamic endpoints + 2 secrets (one jsluice, with context) +
  1 source map (120.6 KB) in Results with plain-English notes, jsluice-
  missing and python3-missing fallbacks both say so plainly and still
  show the regex results, verify-secret gate blocks with an alert and
  no send, YES → "This key looks live.", NO → "Couldn't confirm…",
  missing trufflehog → plain install message, history records jsfind
  counts with durations, old saved results gain the new fields, ffuf
  and httpx tech parsing still work, nav still switches, version footer
  is v2.4.0. Two tiny readability fixes found by the harness and
  applied: parameter/context lists now show "id, format" instead of
  "id,format". Screenshots: interface/screenshots-v24-verify/
  (shot-jsfind, shot-tools24, shot-verify). APK v2.4.0 (versionCode 18),
  apksigner verify passes (v2 + v3). Phone-side Termux runs NOT yet
  tested — Ant must install jsluice (and trufflehog for live checks)
  and tap Check JavaScript for secrets on his phone.

## v2.3.0 — Batch 2 content + parameter discovery: ffuf, ParamSpider, Arjun (2026-12-10)

- **Find hidden pages (ffuf):** new one-tap button in Recon (always there,
  like Crawl site) and on Home after a Run check (like Check for
  vulnerabilities). Fixed template in MainActivity.java: ffuf against the
  exact approved host only (`https://<domain>/FUZZ`), rate-limited
  (`-rate 10`, 10 threads), matching the statuses that mean "something is
  there" (200, 204, 301, 302, 307, 308, 401, 403 — a 403 counts, the page
  exists but wants a login first). The wordlist is built by the app itself:
  ~100 common page/file names (admin, api/v2, backup, .env, login,
  dashboard…) written to `~/QCS-Bounty/wordlists/common-paths.txt` in
  Termux, no download needed, reused on later runs. Results are file-first
  (`ffuf_<domain>/ffuf.json` + `ffuf_<domain>/ffuf.txt`) and read back into
  the Results view as a new "Hidden pages" list with the status per page,
  plain-English summary ("Found 3 hidden pages — pages that are not linked
  anywhere but still answer."). If ffuf is missing, Termux reports
  `QCS_ERROR: Missing tool: ffuf…` and the app says "Couldn't look for
  hidden pages — ffuf isn't installed yet." with the Tools install block.
  Install block verified against ffuf's own README:
  `go install github.com/ffuf/ffuf/v2@latest`.
- **Find hidden parameters (ParamSpider + Arjun):** new one-tap button,
  same placement as ffuf. ParamSpider runs FIRST (default): it mines web
  archives (Wayback Machine) for old URLs with parameters — no traffic to
  the target at all — filtered to the exact host and to URLs that actually
  have a query string, saved to `params_<domain>/paramspider.txt`. Then
  Arjun (active, rate-limited `--ratelimit 5`, 10s timeout) brute-forces
  hidden GET/POST/JSON parameter names on the main page (all three
  methods) plus up to 3 pages from the saved crawl (GET only, exact host,
  static files skipped), each run saved to
  `params_<domain>/arjun_<n>_<METHOD>.json`; a small Python step reads
  those JSON files back (`{"url": {"method": …, "params": […]}}`,
  confirmed against Arjun's own exporter source) and emits one
  `QCS_PARAM|endpoint|METHOD|name` line per hit, saved to
  `params_<domain>/arjun.txt`. Results read back into the Results view as
  a new "Hidden parameters" list, grouped per endpoint with the method
  shown ("seen in web archives: q, lang" / "GET: admin, debug" /
  "JSON: token"), plain-English summary ("Found 7 hidden parameters on 3
  endpoints — ParamSpider found 4 from web archives; Arjun found 3 by
  testing the site."). If ParamSpider is missing the run stops with a
  clear install message; if Arjun is missing, ParamSpider's results still
  stand and the app says so plainly with the install command. Install
  blocks verified against the projects' own docs: ParamSpider
  (`git clone https://github.com/devanshbatham/ParamSpider && cd
  ParamSpider && pip install .`) and Arjun (`pip install arjun` — NOT x8,
  which needs Rust/cargo and is heavier on a phone). Tools lists ffuf,
  paramspider and arjun with their Termux paths.
- Both wired into the Results view (summary line, Home latest-results
  line, new `hidden` + `params` fields inside the existing `qcs:results`
  key — older saved results gain the fields on load), run history
  (counts + durations) and the timer/bar (ffuf ~1–2 min, params ~3–5 min:
  ParamSpider ~1–2 min, Arjun ~2–3 min). Gate unchanged and fail-closed:
  scope verified AND domain on Approved hosts, same confirm dialog showing
  the exact command. No auto-exploit, no auto-submit, no WAF
  bypass/proxy/TLS-spoofing. All other localStorage keys unchanged.
- Verified in headless Chromium (CDP driver — plain `--dump-dom` prints
  nothing in this sandbox, so the harness drives Chrome over CDP with
  Node's built-in WebSocket; harness: /tmp/qcs-v23-verify/build-test.py,
  driver: /tmp/qcs-v23-verify/cdp.js): 31/31 checks pass — JS clean (0
  page errors), both buttons on Home + Recon with the Home ones hidden
  until discover, gate blocks ffuf (scope unverified) and params (host
  not approved) with nothing sent, ffuf result lists 3 hidden pages in
  Results (403 counts) and dedupes repeats, missing-tool results give the
  plain install messages, params result groups ParamSpider URLs + Arjun
  params per endpoint (7 params, 3 endpoints), sibling-subdomain URLs
  are dropped, Arjun-missing still shows ParamSpider results + the note,
  history records both kinds with durations and counts, old saved results
  gain the new fields, discover shows the Home buttons, httpx tech
  parsing and nav still work, version footer is v2.3.0. One real bug
  found by the harness and fixed: the Hidden parameters header showed the
  endpoint count (3) instead of the parameter count (7). Screenshots:
  interface/screenshots-v23-verify/ (shot-ffuf, shot-params, shot-tools23).
  APK v2.3.0 (versionCode 17), apksigner verify passes (v2 + v3).
  Phone-side Termux runs NOT yet tested — Ant must install ffuf,
  ParamSpider and Arjun and tap the new buttons on his phone.

## v2.2.0 — Batch 1 quick wins: amass v5, subfinder -all + free API keys, httpx tech-detect (2026-12-10)

- **Amass v4 → v5:** the Tools install block now installs v5
  (`go install github.com/owasp-amass/amass/v5/cmd/amass@latest`,
  verified against the official OWASP docs — v5.1.3 is current, Oct 25
  2026). v5 changed how results come out, and the discover template
  in MainActivity.java changed with it: `amass enum` now stores what it
  finds in its own asset database on the phone and prints nothing
  itself (passive is the default now; `-passive` still works), and
  `enum` has no `-o` flag — the names come back out with
  `amass subs -names -d <domain> -o recon_<domain>/amass.txt`. The
  180s bound and the skip-with-a-note behaviour if amass is missing
  are unchanged. The Tools text now says this in plain English.
- **Subfinder `-all` + free API keys:** the subfinder template now
  runs `subfinder -all -d <domain> -silent` (every source, slower but
  fuller; rate limits and the approved-host gate unchanged). Tools has
  a new section explaining, in plain English, that without keys
  subfinder checks about 60% of its sources and with free keys about
  85–90%, with a one-time, no-cost setup block for
  `~/.config/subfinder/provider-config.yaml` — Chaos (free for bounty
  hunters), Censys (250/mo free), GitHub personal token (free),
  SecurityTrails (50/mo free), VirusTotal (free tier) — plus a Copy
  button. No API key is ever stored in the app; Ant enters keys in
  Termux himself. The file format was verified against subfinder's own
  docs (plain `- KEY` lists; Censys is `ID:SECRET`).
- **httpx `-tech-detect`:** the httpx template now runs
  `httpx -u https://<domain> -silent -status-code -title -tech-detect
  -server -content-length -ip -cname` (approved host only, same as
  before). The result is parsed in the page (`parseHttpxLine`) and
  shown in plain English — "Site is live (200). Runs on WordPress,
  jQuery." — with title, server, IP and CNAME as plain details, and
  the tech stack saved in Results (`qcs:results`, new `tech` field
  inside the existing key; older saved results gain the field on load)
  under a "Runs on: …" line. A 403 or 401 is shown as "live app behind
  auth, not a dead end". Scan results also pick up any httpx probe
  lines in the output and append the same tech sentence. Note:
  `recon.sh scan` itself lives in Termux, not in this repo, so its
  own httpx call is unchanged — the scan branch parses whatever
  httpx-style lines it returns.
- Gate, timer/bar, nav, one-tap flow, all other templates and all
  other localStorage keys untouched. No auto-exploit, no auto-submit,
  no WAF bypass/proxy/TLS-spoofing. Results stay in the Results view.
- Verified in headless Chromium with a stubbed Termux bridge: 20/20
  checks pass — JS clean (only sandbox Google Fonts / favicon noise),
  amass block is v5 with no v4 left, API-keys section present with all
  five providers and the verified provider-config.yaml format,
  subfinder template has `-all`, httpx template has `-tech-detect`
  + `-server` + `-content-length` + `-ip` + `-cname`, gate blocks
  when scope is not verified and sends discover when verified +
  approved, timer/bar show during a run and stop after the result,
  discover lists live subdomains in Results, httpx 200 renders
  "Runs on WordPress, jQuery" and saves tech to Results + localStorage,
  httpx 403 and 401 both render "live app behind auth, not a dead end",
  scan results append the tech sentence from httpx lines, old saved
  results gain the `tech` field, nav tabs still switch, version footer
  is v2.2.0. Screenshots: interface/screenshots-v22-verify/
  (tools, httpx, httpx403, home-tech). APK v2.2.0 (versionCode 16),
  apksigner verify passes (v2 + v3). Phone-side Termux runs NOT yet
  tested — needs Ant on the phone.

## v2.1.2 — collapsible translucent nav bar (2026-12-10)

- The oval category bar is now a collapsible menu. One tap on the
  handle (chevron at the left of the bar) collapses it to a compact
  pill showing just the handle + the current tab name (e.g. "Home",
  "Recon"); one tap expands it back to the full six-tab bar. The
  collapsed/expanded state persists in a new localStorage key
  (`qcs:navCollapsed`); all existing keys are unchanged.
- More immersively authentic: frosted-glass look — background
  rgba(255,255,255,.72) with backdrop blur 26px + saturate, deeper
  soft shadow, subtle top highlight. No new colors, no new art, all
  text stays black.
- Still movable: the existing drag-to-move behaviour (touch/mouse)
  works in both collapsed and expanded states, and the position still
  persists in `qcs:navPos`.
- A little transparent on purpose: at .72 white + blur, content
  underneath shows faintly through the bar, so you can tell it is
  overlapping text. When collapsed it takes up minimal space; content
  bottom padding still clears the expanded bar.
- Verified in headless Chromium with a stubbed Termux bridge: 23/23
  checks pass — JS clean (only sandbox Google Fonts/ favicon noise),
  collapse/expand works, state persists after reload, drag still
  moves the bar and persists its position, tabs still switch and the
  current-tab label updates, translucency confirmed by computed style
  (rgba .72 + blur 26px). APK v2.1.2 (versionCode 15), apksigner
  verify passes (v2 + v3). Phone-side nav NOT verified — Ant must
  try it on his phone.

# QCS Mobile Bounty Workstation — APK Build Notes

## v2.1.1 — four headless-verification bug fixes (2026-12-10)

- **Bug 3 (MEDIUM-LOW) — report draft never saved:** `reportDraft` was
  only ever assigned via `.value`, so a reload lost the draft. Fixed:
  the draft saves to localStorage (`qcs:reportDraft`) on every change —
  typed (input listener) and filled from a finding (`useFindingInReport`
  / `fillReport` both save) — and is restored on load. Nothing is
  submitted; the draft only lives on the phone.
- **Bug 1 (LOW) — crawl Results admitted sibling/lookalike URLs:** the
  crawl branch in `interpretResult()` filtered only by `^https?://`.
  Fixed: crawl URLs are filtered to the exact run domain at the page
  layer too (`isExactHostUrl`, same exact-host rule as the shell
  templates; run domain from `pendingRun.domain || domainFromLabel ||
  currentDomain()`), and run-history crawl counts use the same rule, so
  history never counts other hosts. A mixed crawl (3 exact-host + 3
  sibling/lookalike URLs) now reports "Crawled 3 pages" and lists only
  the exact-host JS/API, with a plain note that the other addresses
  were left out.
- **Bug 2 (LOW) — jsfind `QCS_API` lines not host-filtered:** a
  third-party URL mentioned inside the target's JS landed in the
  target's API-routes list as if it were the target's own. Fixed by
  labelling, not deleting: absolute URLs on another host stay in the
  list with "— called by the site, but hosted elsewhere (third-party)";
  plain paths (`/api/…`) and exact-host URLs are unchanged.
- **Bug 4 (LOW) — mouse clicks on nav-bar buttons didn't switch tabs:**
  the draggable nav called `setPointerCapture` on pointerdown, which
  retargeted the following click to `<nav>` (touch taps still worked).
  Fixed: the pointer is captured only on pointermove past the 6px drag
  threshold, so a plain mouse click reaches the button while dragging
  still moves the bar (position still saves and persists).
- Gate, timer/bar, Termux bridge, shell templates and all other
  localStorage keys untouched. `build.gradle.kts` untouched — unused by
  the manual build path (Gradle daemon handshake fails in this
  sandbox); the working build is `android/build-manual.sh`.
- Verified in headless Chromium with a stubbed Termux bridge:
  part 1 36/36, part 2 53/53 (89/89 total, 0 page errors; the only
  console noise is the sandbox proxy blocking the Google Fonts fetch
  and a favicon 404, both unrelated to app JS). All four repros pass:
  crawl keeps only exact-host URLs, third-party API lines are
  labelled, "Use in report" + typed drafts survive reload, mouse
  click / touch tap / locator click all switch tabs, and a mouse drag
  still moves the nav without switching tabs. No regressions in
  discover/scan/crawl/jsfind/gate/history/timer/Results/recovery.
  Screenshots: interface/screenshots-v211-verify/ (01-home,
  02-timer-running, 03-recon-after-discover, 04-scan-result,
  05-crawl-results, 06-jsfind-results, 07-recovered-results).
  Harnesses: /tmp/qcs-v211-verify/test-part1.js, test-part2.js,
  probe-nav.js, probe-drag.js.
- All three index.html copies byte-identical (md5
  6ec81643ed29477ab3cbe8c2def336ef): interface/, android assets, repo root.
  APK v2.1.1 (versionCode 14), apksigner verify passes (v2 + v3), assets
  index.html inside the APK byte-identical to interface/. Keystore
  untouched (md5 5838dea893db967543abd5420e421af2). GitHub main head
  ba229bc6f327951ec1b38ca4e35f24af18afca8b, remote blob SHAs match local.
  Phone-side Termux runs NOT yet tested — needs Ant on the phone.

## v2.1.0 — crawl scope fix + result recovery + discover domain fix (2026-12-09)

- **Batch 1 — crawl stays on the exact host:** katana template now has
  `-fs fqdn` (pins it to the exact FQDN, no sibling subdomains), and the
  gau and jsfind templates filter URLs with an exact-host regex
  (`://<domain>([/?#:]|$)`). Verified in MainActivity.java.
- **Batch 2 — results survive an app kill:** `recoverLastResult()` in
  index.html calls `QCS.getLastResult()` on load, `visibilitychange` and
  `pageshow`, replays the saved result through `__qcsTermuxResult`,
  deduped by fingerprint so it is never shown twice, skipped while a run
  is in flight. Headless test with stubbed bridge: saved discover result
  recovered, 3 live subdomains shown, history recorded exactly once.
- **Batch 3 — discover uses the run's domain:** `interpretResult()`
  discover branch now filters against `pendingRun.domain ||
  domainFromLabel(res) || currentDomain()`, so changing the domain box
  mid-run no longer drops or mis-files results. Headless test: box
  changed to other.com mid-run, all 3 www.hyatt.com hosts still counted.
- Headless Chromium/jsdom checks (stubbed Termux bridge): 19/19 code
  checks pass — JS clean (0 page errors; the only console noise was the
  Google Fonts stylesheet blocked by the sandbox proxy and a favicon
  404, both unrelated to app JS), timer + progress bar run and stop,
  Results view counts correct, crawl branch still finds JS/API.
  Screenshots: interface/screenshots-v21/ (01-home, 02-recovered-results,
  03-results-view).
- All three index.html copies byte-identical (md5
  c3e2cf4a30625443dc9ac0c751d364e0): interface/, android assets, repo root.
  APK v2.1.0 (versionCode 13), apksigner verify passes (v2 + v3), assets
  index.html inside the APK byte-identical to interface/. Keystore
  untouched (md5 5838dea893db967543abd5420e421af2). GitHub main head
  0b26b6961ec4cb2e3cfc35fcba951cafb3f0738a, remote blob SHAs match local.
  Phone-side crawl/scope/recovery NOT yet tested — needs Ant on the phone.

## v2.0.0 — full recon upgrade (2026-12-09)

- **More subdomains in Run check:** three sources, merged on disk —
  subfinder (via recon.sh), amass enum -passive (multi-source, bounded
  to 180s, skipped with a plain note if not installed), and a wordlist
  brute-force (the app writes its own list of 114 common names —
  api, admin, dev, staging… — to
  ~/QCS-Bounty/wordlists/subdomains-top100.txt, no download needed,
  tried with dnsx). All three files merge to
  recon_<domain>/all-subdomains.txt, then dnsx keeps only live hosts
  and anew removes duplicates, saved to discovered_<domain>.txt.
  Run check now usually takes about 2–4 minutes; the timer/estimate
  bar was updated to match.
- **Deep JavaScript check (new button: “Check JavaScript for
  secrets”):** after a crawl, downloads up to 20 JavaScript files
  the crawl found into crawl_<domain>/js/ and searches inside them
  for API endpoints and secrets — AWS keys, Bearer tokens, API keys
  (HIGH), passwords / secrets / tokens in code (MEDIUM). Full secret
  values NEVER reach the app: Termux masks previews to the first few
  characters, and the app shows only the kind, file and line, and a
  plain-English explanation. Everything is a lead only — a secret in
  code may be a test key, a placeholder, or a real key; never use a
  real secret to log in, report it instead. If no crawl has run yet,
  it says so plainly (“Run Crawl site first”).
- **Better Termux communication (file-first):** every run saves
  everything to files in Termux (subdomains, amass, brute-force,
  all-subdomains, discovered, katana/gau lists, js-urls, js-files,
  js-scan) and the app reads those files back step by step — never
  from a pipe — so the v1.9.1 empty-result bug cannot recur. Each
  run ends by listing the files it saved (QCS_FILES).
- **Results view (easy to see, as Ant asked):** a new section at the
  top of Recon with a plain-English summary (“Found 3 live
  subdomains, 2 JavaScript files, 5 API routes, 3 possible
  secrets.”) and four tap-to-open lists — Live subdomains,
  JavaScript files, API routes, Flagged secrets — each item showing
  its detail; secrets show severity, kind, file:line, masked preview
  and what it means, plus “Save as finding”. The same summary shows
  on Home. Results build up across runs (own key `qcs:results`) and
  clear when the target changes, so you never see another host's
  results. The raw run log stays underneath for reference only.
- **Tools:** amass install block added (Tools, with Copy button);
  amass listed in the Tools list. Wordlist needs no install — the
  app builds it in Termux.
- Verified: shell simulation of the exact templates extracted from
  MainActivity.java with stub tools — discover merged 117 live hosts
  (3 subfinder + 2 amass + 114 wordlist, deduped), discover without
  amass still works with a note, discover without dnsx/anew fails
  clearly (QCS_ERROR, exit 2), jsfind found all four secret types +
  API routes + JS files with previews masked and zero full secret
  values in the output, jsfind with no crawl says “Run Crawl site
  first”. Headless Chromium with a stubbed Termux bridge: 35/35
  checks — gate blocks, timer/bar, discover/crawl/jsfind render the
  clear lists, secrets group auto-opens, Save as finding works,
  results persist after reload, no JS errors. APK v2.0.0
  (versionCode 12), apksigner verify passes (v2 + v3). Phone-side
  recon NOT verified — Ant must run it on his phone (and install
  amass first for the amass step).

## v1.9.1 — discover bug fix + logo overlap fix (2026-12-09)

- BUG FIX — Run check returned empty: the discover template piped
  `recon.sh discover` stdout straight into dnsx, but recon.sh writes
  subdomains to `recon_<domain>/subdomains.txt` and prints (almost)
  nothing to stdout, so dnsx got empty input and the app showed
  nothing even though the 3 subdomains were in the file. Fixed: run
  recon.sh first, then `cat recon_<domain>/subdomains.txt | dnsx
  -silent | anew | tee discovered_<domain>.txt`. Verified by
  simulation (old template: 0 lines; new template: all 3 hosts) and
  in headless Chromium with a stubbed Termux bridge ("Found 3 live
  subdomains."). If the file is missing, the run reports it clearly
  instead of showing nothing. Scan and crawl checked — they print to
  stdout themselves, so they had no such bug.
- UI FIX — the "QCL." logo overlapped page text when a page was
  scrolled (domain text slid up under the logo). Fixed with a solid
  white top strip behind the logo that content scrolls under and
  fades out below, plus more top padding on every view. Verified in
  screenshots: Recon scrolled, Home, Tools all show QCL. clear.
- No new features. Gate, timer/bar, Termux bridge and all
  localStorage keys untouched. APK v1.9.1 (versionCode 11), same
  signing key, installs over v1.9.0.

## v1.9.0 — run timer + estimate bar (2026-12-09)

- Every run now shows a live elapsed timer ticking every second, e.g.
  "Running… 0:42 · usually takes about 30–60 seconds." — on Home,
  Recon and Tools, all three at once. Expected times: Run check
  30–60s, Check for vulnerabilities 1–2 min, Crawl site 1–3 min,
  Update scanner checks 30s–2 min.
- Under the timer, a black-on-white bar fills toward the usual time
  for that run type. It is an ESTIMATE only — Termux never reports
  real progress, so no percent number is ever shown; the note under
  the bar says "Just started.", "About halfway through the usual
  time.", "Almost through the usual time." in plain English. If a run
  passes its usual time the bar stays full, the timer keeps ticking,
  and the note says "Taking longer than usual — still running. This
  can happen on slow sites; give it a bit more time."
- When a run finishes, the result line says how long it took, e.g.
  "Finished in 47 seconds." The duration is saved with the run in
  Run history (list + detail view) and as a "Last run took …" line in
  Recon, which survives a reload (own key `qcs:lastRunDuration`).
- The timer stops on every finish/error path (in `__qcsTermuxResult`,
  before the result is interpreted); a gate-blocked run or a blocked
  send never starts it. Gate, one-tap flow, Termux bridge, Java and
  all existing localStorage keys are untouched.
- Verified in headless Chromium with a stubbed Termux bridge (19/19
  checks): timer ticks and mirrors Home/Recon, bar fills with no fake
  % number, result shows "Finished in …", history entry + detail show
  the duration, last-run line persists after reload, overrun case
  (faked 3:20 elapsed) shows full bar + "Taking longer than usual"
  and the timer stops cleanly on finish, update-templates times too,
  blocked run starts no timer. JS clean (only error is the sandbox
  proxy blocking the Google Fonts fetch — not app code). APK v1.9.0
  (versionCode 10 — note: v1.8.0 was already versionCode 9, so v1.9.0
  is 10, not 9 as the original brief said), apksigner verify passes.
  Phone-side timing NOT verified — Ant must run something on his phone.

## v1.8.0 — visual depth upgrade (2026-12-09)

- Visual only, no functionality changed: one-tap Run check, Check for
  vulnerabilities, Crawl site, dnsx/anew, nuclei update, finding
  explainer, run history, Termux bridge, fail-closed gate and all
  localStorage keys are exactly as in v1.7.0.
- Frame shadow deepened: layered Apple-style vignette (edge gradients
  0.16 + radial falloff + four inset rings) plus a top highlight /
  bottom shade overlay, so the white page reads as a floating card.
  Body background deepened slightly at the edges (#f4f4f5 / #ececed).
- Big buttons: layered shadows (contact + lift + long ambient falloff,
  top highlight, bottom shade), slight lift on hover, sink on press.
- Oval nav bar: frosted glass deepened — blur 22px + saturate 1.5,
  background 0.78 opacity, layered lift/ambient shadows, stronger
  shadow while dragging.
- Still all black text on white/near-white, no new colors, art,
  sections, text or layout moves. Content still scrolls clear of the
  nav bar, QCL. not clipped, tiny Android not over text.
- Verified in headless Chromium (screenshots-v18): home + recon render
  the depth visibly but subtly, JS clean (only error is the sandbox
  proxy blocking the Google Fonts fetch — not app code). APK v1.8.0
  (versionCode 9), apksigner verify passes. Phone-side appearance NOT
  verified — Ant must see it on his phone.

## v1.7.0 — run history (Batch 4 of 4, 2026-12-09)

- New "Run history" section in Recon, under the run log: every run that
  Termux sends a result back for is saved — type, domain, time,
  plain-English summary, and key counts — newest first, last 20 kept.
  Tap a run to see its summary, counts and time; "Clear history" wipes
  only the history (notes, targets and findings stay).
- Counts are per run type: Run check shows live subdomains (deduped,
  same count the result line shows), Check for vulnerabilities shows
  possible issues, Crawl site shows pages crawled / JavaScript files /
  API routes, Update scanner checks has no counts. The summary is the
  same plain-English result line the run itself showed.
- History lives under its own new localStorage key, `qcs:runHistory` —
  no existing key was changed, so saved notes, targets, findings and
  checks survive the update. A blocked send or a website-only attempt
  never ran, so it is never recorded. Gate, one-tap flow, Termux bridge
  and Java are untouched — no new Termux kind.
- Verified in headless Chromium with a stubbed Termux bridge (36
  checks): JS clean, a discover run is recorded with type/domain/time/
  summary/deduped count, tap shows the detail (title, time, summary,
  counts), scan/crawl/update results record their own counts and list
  newest first, 25 runs cap the list at 20, Clear history removes only
  the history key, a gate-blocked run sends nothing and records nothing,
  history survives a reload. APK v1.7.0 (versionCode 8), apksigner
  verify passes (v2 + v3). Phone-side history NOT verified — Ant must
  run something on his phone and check Recon.

## Deliverable

- [app-debug.apk](sandbox://workspace/qcs-bounty-app/app-debug.apk) — 650 KB, debug-signed
- Package: `com.qcs.bountyworkstation`
- App name: QCS Mobile Bounty Workstation
- Version: 1.0.0 (versionCode 1)
- minSdk 24 (Android 7.0+), targetSdk / compileSdk 34 (Android 14)
- Verified: `file` reports "Android package (APK), with AndroidManifest.xml,
  with APK Signing Block"; `apksigner verify` passes (v2 + v3 schemes);
  `aapt2 dump badging` confirms package, version, SDK levels and label.
- Contents verified: `assets/index.html` is byte-identical to the approved
  interface at `~/workspace/qcs-bounty-app/interface/index.html`, and
  `assets/background.png` matches the approved background art. No redesign.

## What the app is

A native Android app shell (Java `MainActivity`, no AppCompat) with a
full-screen WebView that loads the exact approved interface from assets.
JavaScript and localStorage are enabled, so notes / targets / findings
persist on the phone. No network scanning, nothing is submitted anywhere.
App icon is the plain black "QCL." text mark with a red period on white —
no black backdrop.

## How it was built

Toolchain installed in this VM (Dec 8, 2026):

- JDK: Temurin OpenJDK 17.0.21.1 — `/opt/jdk-17.0.21.1+2`
  (downloaded from Adoptium; `apt-get update` stalled on a slow repo)
- Android SDK: `/home/hatch/Android/Sdk`
  - cmdline-tools (latest), platform-tools r37.0.4,
    platforms;android-34 (platform-34-ext7_r02), build-tools 34.0.0
  - Packages were downloaded directly with curl and laid into the SDK tree
    by hand, because `sdkmanager`'s downloader cannot tunnel through this
    VM's egress proxy (Java HttpURLConnection `doTunneling` failure).
  - Licences accepted via `licenses/android-sdk-license` hash file.
- Gradle 8.2 was downloaded but **not used**: Gradle's launcher↔daemon
  socket handshake fails in this sandbox ("Could not receive a message
  from the daemon", daemon stays alive and listening but the client never
  connects — even with `--no-daemon`). Loopback TCP itself works fine.
- Build instead (reproducible script: `android/build-manual.sh`):
  `aapt2 compile` → `aapt2 link` → `javac` → `jar` → `d8`
  → add `classes.dex` → `zipalign` → `apksigner sign` (debug keystore,
  `androiddebugkey` / password `android`, generated fresh for this build).
  Full Android project source is in `android/` (manifest, Java activity,
  resources, icons, Gradle files kept for reference).

## How to install on Ant's phone (moto g play 2026)

1. Download [app-debug.apk](sandbox://workspace/qcs-bounty-app/app-debug.apk)
   to the phone.
2. Open it in the file manager / Downloads and tap Install.
3. If Android blocks it, allow "Install unknown apps" for the browser or
   file manager when prompted, then tap Install again.
4. Open "QCS Mobile Bounty Workstation" — the approved landing screen
   appears (notes centered, bottom category bar). Notes save on the phone.

## Not verified

- Phone-side install / launch was **not** verified — there is no emulator
  or connected phone in this VM. The APK is structurally valid and
  signature-verified, but Ant should confirm it opens on his phone.
- The debug keystore in `android/build-manual/debug.keystore` is for
  testing only; a release build would need a real release key.

## Signing key — fixed 2026-12-08
The old build deleted `build-manual/debug.keystore` on every rebuild, so each APK had a new signature and Android refused to install it over the previous version ("package conflicts with an existing package"). Fixed: the keystore is now persistent at `android/qcs-release.keystore` (alias `qcs`, generated once, never deleted by the script). All future rebuilds use the SAME key, so updates install over the app.
Note: the key from the first installed version is lost, so the first install of this fixed APK requires uninstalling the old app first (data/notes in it will be lost). After that, updates work normally.

## v1.1.0 — Termux bridge (2026-12-08)

- The APK now runs recon IN the app, through Termux. The website cannot do
  this — a browser page cannot run Termux commands, so on the website the
  Run buttons explain that and point at the APK.
- How it works (verified against Termux's official RUN_COMMAND wiki):
  QCS sends an intent to Termux's RunCommandService
  (action `com.termux.RUN_COMMAND`, component
  `com.termux/com.termux.app.RunCommandService`) with extras
  `com.termux.RUN_COMMAND_PATH` = Termux bash,
  `com.termux.RUN_COMMAND_ARGUMENTS` = `["-c", "<fixed script>"]`,
  `com.termux.RUN_COMMAND_WORKDIR` = Termux home,
  `com.termux.RUN_COMMAND_BACKGROUND` = true, plus a PendingIntent.
  Termux (>= 0.109) sends the result back through that PendingIntent;
  QCS shows stdout/stderr/exit code in the Recon run log. Output is
  truncated by Termux at 100KB combined; full results stay in Termux
  under `recon_<domain>/`.
- Manifest declares `com.termux.permission.RUN_COMMAND` and a
  `<queries>` entry for `com.termux` (needed at targetSdk 34).
  MainActivity is `singleTop` so the result intent reaches it.
- Safety, enforced in Java as well as in the UI: only five fixed command
  templates exist (discover / scan / subfinder / httpx / nuclei); the
  domain must match `^[A-Za-z0-9.-]+$`, be on the Approved hosts list,
  and scope must be marked verified — otherwise the run is refused.
  Hyatt scope is NOT verified by default. Every run shows the exact
  command and asks for confirmation first. No auto-exploit, no
  auto-submit. Nuclei is rate-limited (-rate-limit 5) with a limited
  template set (cve, exposure, misconfig).
- One-time setup on the phone (in Termux):
  `echo 'allow-external-apps=true' >> ~/.termux/termux.properties`
  then `termux-reload-settings`, and grant QCS the permission in
  Settings > Apps > QCS > Permissions > Additional permissions.
  Termux:API is NOT needed — RUN_COMMAND lives in Termux itself.
- Not verified without Ant's phone: the intent/result round-trip has
  NOT been tested on a real device. Known unknowns: the exact result
  bundle key (QCS tries the documented keys and scans for any Bundle
  extra, logging all keys to logcat), background-service start on
  Android 12+, and whether recon.sh exists at ./recon.sh or
  ~/QCS-Bounty/modules/recon.sh (the app reports a clear error if not).

## v1.2.0 — One-tap flow (2026-12-09)

- Home and Recon now have ONE big button: "Run check" for the current target
  (default www.hyatt.com). One tap checks the scope gate, then runs discover
  in Termux. After discover results, ONE big button appears: "Check for
  vulnerabilities" (httpx + nuclei, rate-limited, approved hosts only).
- Results are in plain English, e.g. "Found 3 subdomains.", "Site is live but
  blocked us (403) — not a vulnerability.", "Nothing flagged by the quick
  check." The full Termux run log is still shown underneath.
- Gate stays fail-closed: no run unless scope is verified AND the domain is
  on Approved hosts. If blocked, the app says so in plain English and shows
  ONE "Fix this" tap (you confirm you checked the policy; it marks scope
  verified and adds the exact host to Approved hosts).
- Removed: separate Run discover / Run scan / Open live links and the three
  separate Tools run buttons. Targets, Findings, Reports, Tools, Settings
  tabs still work; the main path no longer needs them.
- UI bugs fixed: (a) content now scrolls clear of the oval nav bar (190px +
  safe-area bottom padding); (b) QCL. logo uses safe-area-inset-top, and
  all views now start below it; (c) tiny Android stays at the very bottom
  edge behind content (z-index 0), never over text.
- All localStorage keys unchanged (qcs:notes, qcs:approvedHosts,
  qcs:scopeVerified, etc.), so saved data survives the update.
- Termux bridge unchanged: same QCS.termuxRun, same gateOk, same confirm
  dialog showing the exact command. No auto-exploit, no auto-submit.
- Verified in headless Chromium: JS clean, big buttons render and are
  tappable, discover → "Found 3 subdomains." + scan button appears,
  scan 403 → plain-English 403 message, gate blocked → plain-English
  block + Fix link. Phone-side run NOT verified — Ant must test it.

## v1.3.0 — Crawl / JS / API module (2026-12-09)

- New one-tap action: "Crawl site" — a big button in Recon (always there)
  and on Home (appears after a discover run, next to "Check for
  vulnerabilities"). One tap checks the same fail-closed gate as Run check
  (scope verified AND domain on Approved hosts, same confirm dialog showing
  the exact command), then crawls in Termux.
- Under the hood (MainActivity.java, new fixed "crawl" template — the sixth):
  katana crawls the exact approved hostname only (depth 3, JS crawling on,
  rate-limited 5/s), gau adds known URLs for the same host. Output is
  capped at 200 lines each; full lists stay in Termux under
  crawl_<domain>/ (katana.txt, gau.txt). No spidering to other domains,
  non-destructive, no auto-submit, no auto-exploit.
- Results in plain English, e.g. "Crawled 8 pages — found 2 JavaScript
  files and 3 API routes." plus a list of the API routes / JS files found
  and a note when URLs carry parameters (?…). Leads only, never confirmed
  findings. If katana/gau are missing, Termux reports "Missing tool" and
  the app says the run didn't finish.
- Termux install block (also in the app under Tools, with a Copy button):
  pkg install -y golang git; mkdir -p ~/go/bin; export PATH; go install
  github.com/projectdiscovery/katana/cmd/katana@latest and
  github.com/lc/gau/v2/cmd/gau@latest; command -v katana gau to check.
  Nothing installs on its own — Ant pastes the block into Termux himself.
- All localStorage keys unchanged, so saved data survives the update.
- Verified in headless Chromium with a stubbed Termux bridge: JS clean,
  gate blocks with nothing sent, Fix-gate then Crawl sends kind=crawl,
  crawl result parses to counts + lists, missing-tool result shows
  "Run didn't finish.", discover reveals the Home Crawl button.
  Phone-side crawl NOT verified — Ant must install katana/gau and tap
  Crawl site on his phone.

## v1.6.0 — finding explainer + report helper (Batch 3 of 4, 2026-12-09)

- Tap any finding in the Findings tab and a plain-English explainer opens
  below the list: what it means, whether it is likely real or a false
  positive, and what to check next — including the five qualification
  checks (tappable there too, same stored state as the main list).
  Nothing in it claims a scanner hit is confirmed: every lead is unproven
  until Ant repeats it by hand in a normal browser.
- The explainer matches the finding title against a small keyword map
  (XSS, SQL injection, CSRF, SSRF, IDOR / broken access, open redirect,
  subdomain takeover, exposed / misconfig, auth / session, CORS); anything
  else gets an honest generic explainer ("a lead, not a confirmed issue
  yet — repeat it by hand or it is probably a false positive").
- "Use in report" fills the Reports draft from that finding (title, asset,
  summary and impact from the explanation; steps and evidence left as
  [placeholders]) and switches to the Reports tab. "Use first finding"
  in Reports now uses the same draft builder, so both paths fill the same
  way. Nothing is submitted — the draft is only filled, Ant decides
  whether and when to submit it.
- Finding rows are tappable; the × delete still works (its tap does not
  open the explainer). One fix found in testing: the explainer title
  overlapped the fixed QCL. logo after scrollIntoView — the view now
  scrolls back 70px so the title sits clear of the logo.
- All localStorage keys unchanged, so saved data survives the update.
  No new Termux kind, no Java change — the Termux bridge, fail-closed
  gate, and one-tap flow are untouched.
- Verified in headless Chromium with a stubbed Termux bridge (31 checks):
  JS clean (only failure was the sandbox proxy blocking the Google Fonts
  fetch — not app code), tap finding shows the explainer with all four
  sections and 5 checks, check toggles sync between explainer and main
  list, Use in report fills the draft (title, asset, Summary, Steps,
  Impact, Evidence placeholders) and switches to Reports, generic
  finding shows the fallback, Close hides the explainer, delete still
  works without opening it, no new localStorage keys. APK v1.6.0
  (versionCode 7), apksigner verify passes (v2 + v3). Phone-side use NOT
  verified — Ant must tap a finding on his phone.

## v1.5.0 — nuclei templates update (Batch 2 of 4, 2026-12-09)

- New one-tap action: "Update scanner checks" — a big button in Tools
  and an "Update scanner checks" link in Recon. One tap runs
  `nuclei -update-templates` in Termux: it refreshes nuclei's own
  template library so later scans use the newest checks.
- No target host is involved, so this action needs no scope gate and no
  approved host — verified in the browser test that it still sends with
  scope unverified and no approved hosts. It still runs only in Termux
  via the QCS bridge, only on Ant's tap, and only after he confirms the
  exact command (`nuclei -update-templates`) in the dialog. No
  auto-exploit, no auto-submit, nothing touches any website.
- Under the hood (MainActivity.java, new fixed "update-templates"
  template — the seventh): nuclei is resolved from PATH or
  ~/go/bin/nuclei; if it is missing, Termux reports "QCS_ERROR: Missing
  tool: nuclei…" and exits 2, and the app says "Couldn't update —
  nuclei isn't installed yet." in plain English. Java's termuxRun skips
  the scope/approved-host checks for this kind only; every other kind
  is still gated exactly as before.
- Results in plain English, e.g. "Scanner checks updated. Nuclei
  downloaded the latest checks. Your next scan uses the new ones." A
  failed update says "Update didn't finish." plus Termux's last line.
  The result shows in Tools (new toolsResult lines) and in Recon/Home
  as before. All localStorage keys unchanged, so saved data survives
  the update.
- Verified in headless Chromium with a stubbed Termux bridge: JS clean,
  Tools button + Recon link both send kind=update-templates with no
  host, confirm dialog shows the exact command, success parses to
  "Scanner checks updated.", missing-nuclei result shows the
  plain-English install message, generic failure shows "Update didn't
  finish.", and the no-gate case sends with scope unverified. APK
  v1.5.0 (versionCode 6), apksigner verify passes (v2 + v3).
  Phone-side update NOT verified — Ant must tap Update scanner checks
  on his phone.

## v1.4.0 — dnsx + anew in discover (Batch 1 of 4, 2026-12-09)

- Discover ("Run check") now returns only live, deduped hosts. Under the
  hood (MainActivity.java, discover template): recon.sh finds candidate
  subdomains, dnsx (`-silent`) keeps only hosts that actually resolve,
  anew removes duplicates, and the live list is saved to
  discovered_<domain>.txt (rewritten every run, so a repeat run never
  shows stale hosts). The confirm dialog shows the real pipeline:
  `./recon.sh discover <domain> | dnsx -silent | anew`.
- If dnsx or anew is missing, Termux reports "QCS_ERROR: Missing tool:
  dnsx and/or anew…" and exits 2, and the app says "Run didn't finish."
  in plain English — the existing discover flow is not broken, nothing
  else runs. The app's result parser now counts the live host lines
  itself (deduped), and only falls back to a "Found N subdomains"
  summary line if no host lines came back — so a stale summary can
  never inflate the count. Results read e.g. "Found 2 live subdomains.
  Checked with dnsx — only hosts that actually resolve, duplicates
  removed with anew."
- Termux install block (also in the app under Tools, with a Copy button):
  pkg install -y golang git; mkdir -p ~/go/bin; export PATH;
  go install github.com/projectdiscovery/dnsx/cmd/dnsx@latest and
  github.com/tomnomnom/anew@latest; command -v dnsx anew to check.
  Nothing installs on its own — Ant pastes the block into Termux himself.
  Tools tab also lists dnsx and anew with their ~/go/bin paths, and
  dnsx/anew are out of the "check first" list (jq · gf ·
  interactsh-client remain there).
- Gate unchanged and fail-closed: scope verified AND domain on Approved
  hosts, same confirm dialog. All localStorage keys unchanged, so saved
  data survives the update. No auto-exploit, no auto-submit.
- Verified in headless Chromium with a stubbed Termux bridge: JS clean
  (only failure was the sandbox proxy blocking the Google Fonts fetch —
  not app code), gate blocks with nothing sent, Fix-gate then Run check
  sends kind=discover, stubbed discover with a stale "Found 5" summary
  plus a duplicated host parses to "Found 2 live subdomains.", missing-
  tool result shows "Run didn't finish.", Tools shows dnsx/anew rows and
  the install block, Copy confirms. APK v1.4.0 (versionCode 5),
  apksigner verify passes (v2 + v3). Phone-side discover NOT verified —
  Ant must install dnsx/anew and tap Run check on his phone.
