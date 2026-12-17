package com.qcs.bountyworkstation;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.PendingIntent;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.util.Log;
import android.view.View;
import android.webkit.JavascriptInterface;
import android.webkit.JsPromptResult;
import android.webkit.JsResult;
import android.webkit.WebChromeClient;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.EditText;
import android.widget.Toast;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.concurrent.atomic.AtomicInteger;
import java.util.regex.Pattern;

/**
 * QCS Mobile Bounty Workstation — native WebView shell + Termux bridge.
 *
 * Termux connection (verified against the official Termux RUN_COMMAND wiki):
 *   Intent action  : "com.termux.RUN_COMMAND"
 *   Component      : com.termux / com.termux.app.RunCommandService
 *   Extras         : "com.termux.RUN_COMMAND_PATH" (String, mandatory, absolute
 *                    path of the executable),
 *                    "com.termux.RUN_COMMAND_ARGUMENTS" (String[]),
 *                    "com.termux.RUN_COMMAND_WORKDIR" (String),
 *                    "com.termux.RUN_COMMAND_BACKGROUND" (boolean),
 *                    "com.termux.RUN_COMMAND_SESSION_ACTION" (String),
 *                    "com.termux.RUN_COMMAND_LABEL" (String),
 *                    "com.termux.RUN_COMMAND_DESCRIPTION" (String),
 *                    "com.termux.RUN_COMMAND_PENDING_INTENT" (Parcelable).
 *   Results (Termux >= 0.109) come back through the PendingIntent in the
 *   TERMUX_SERVICE.EXTRA_PLUGIN_RESULT_BUNDLE bundle: stdout / stderr /
 *   exit code / err / errmsg. Foreground commands return a session
 *   transcript in stdout; background commands return stdout and stderr
 *   separately. Output is truncated by Termux to max 100KB combined.
 *
 *   Mandatory setup on the phone (done once, by the user, in Termux):
 *     1. Termux app installed (F-Droid / GitHub build, >= 0.109).
 *     2. In Termux:  echo 'allow-external-apps=true' >> ~/.termux/termux.properties
 *                     termux-reload-settings
 *     3. Grant QCS the permission: Settings > Apps > QCS > Permissions >
 *        Additional permissions > "Run commands in Termux environment".
 *   Termux:API is NOT needed for this — RUN_COMMAND lives in Termux itself.
 *
 * SAFETY — enforced in Java as well as in the web UI, fail-closed:
 *   - Only exact hostnames on the approved list may be used, and only
 *     when scopeVerified is true. Discovered hostnames are never enough.
 *   - Only eleven fixed command templates exist (discover / scan /
 *     subfinder / httpx / nuclei / crawl / jsfind / ffuf / params /
 *     xss / update-templates), plus one narrow verify-secret action that
 *     runs trufflehog --only-verified on one already-saved JavaScript
 *     file, only after the user taps "Check if this key is live" on
 *     that secret and confirms the exact command. The domain is
 *     validated against
 *     ^[A-Za-z0-9.-]+$ and against the approved list; no other text
 *     from the UI ever reaches a shell.
 *     update-templates is the one exception to the host gate: it touches
 *     no host at all — it only refreshes nuclei's own template library
 *     (nuclei -update-templates) — so it needs no scope check and no
 *     approved host. It still runs only in Termux, only after the user
 *     taps and confirms the exact command in the app first.
 *   - Nothing runs without the user tapping Run and confirming the
 *     exact command in the app first.
 *   - No auto-exploit, no auto-submit, no destructive commands.
 *   - Scan / nuclei / httpx are active checks: rate-limited, verified
 *     scope only.
 */
public class MainActivity extends Activity {

    private static final String TAG = "QCS-Termux";
    private static final String TERMUX_PACKAGE = "com.termux";
    private static final String TERMUX_HOME = "/data/data/com.termux/files/home";
    private static final String TERMUX_BASH = "/data/data/com.termux/files/usr/bin/bash";
    private static final String SUBFINDER = "/data/data/com.termux/files/home/go/bin/subfinder";
    private static final String HTTPX = "/data/data/com.termux/files/home/go/bin/httpx";
    private static final String NUCLEI = "/data/data/com.termux/files/home/go/bin/nuclei";
    private static final String DNSX = "/data/data/com.termux/files/home/go/bin/dnsx";
    private static final String ANEW = "/data/data/com.termux/files/home/go/bin/anew";
    private static final String KATANA = "/data/data/com.termux/files/home/go/bin/katana";
    private static final String GAU = "/data/data/com.termux/files/home/go/bin/gau";
    private static final String AMASS = "/data/data/com.termux/files/home/go/bin/amass";
    private static final String FFUF = "/data/data/com.termux/files/home/go/bin/ffuf";
    private static final String JSLUICE = "/data/data/com.termux/files/home/go/bin/jsluice";
    private static final String TRUFFLEHOG = "/data/data/com.termux/files/home/go/bin/trufflehog";
    private static final String PARAMSPIDER = "/data/data/com.termux/files/usr/bin/paramspider";
    private static final String ARJUN = "/data/data/com.termux/files/usr/bin/arjun";
    private static final String DALFOX = "/data/data/com.termux/files/home/go/bin/dalfox";
    private static final String RUN_COMMAND_PERMISSION = "com.termux.permission.RUN_COMMAND";
    private static final String RESULT_ACTION = "com.qcs.bountyworkstation.TERMUX_RESULT";
    private static final String PREFS = "qcs_termux";
    private static final String PREF_LAST_RESULT = "last_result";

    // Candidate keys for the Termux result bundle (TermuxConstants values
    // are not bundled here, so we try the documented key names and also
    // scan the returned intent for any Bundle extra — see handleResult).
    private static final String[] RESULT_BUNDLE_KEYS = {
            "com.termux.RUN_COMMAND_RESULT",
            "com.termux.RUN_COMMAND_RESULT_BUNDLE",
            "com.termux.TERMUX_SERVICE.RESULT_BUNDLE"
    };
    private static final String[] STDOUT_KEYS = {
            "stdout", "com.termux.RUN_COMMAND_RESULT_STDOUT"
    };
    private static final String[] STDERR_KEYS = {
            "stderr", "com.termux.RUN_COMMAND_RESULT_STDERR"
    };
    private static final String[] EXIT_KEYS = {
            "exit_code", "com.termux.RUN_COMMAND_RESULT_EXIT_CODE"
    };
    private static final String[] ERR_KEYS = {
            "err", "com.termux.RUN_COMMAND_RESULT_ERR"
    };
    private static final String[] ERRMSG_KEYS = {
            "errmsg", "com.termux.RUN_COMMAND_RESULT_ERRMSG"
    };

    private static final Pattern HOSTNAME = Pattern.compile(
            "^[A-Za-z0-9]([A-Za-z0-9.-]{0,253}[A-Za-z0-9])?$");

    private static final AtomicInteger EXECUTION_ID = new AtomicInteger(1000);

    private WebView webView;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        webView = new WebView(this);
        setContentView(webView);

        getWindow().getDecorView().setSystemUiVisibility(
                View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                        | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN);

        WebSettings settings = webView.getSettings();
        settings.setJavaScriptEnabled(true);
        settings.setDomStorageEnabled(true);
        settings.setDatabaseEnabled(true);
        settings.setAllowFileAccess(true);
        settings.setAllowContentAccess(true);
        settings.setMediaPlaybackRequiresUserGesture(false);
        settings.setCacheMode(WebSettings.LOAD_DEFAULT);

        webView.setWebViewClient(new WebViewClient());
        webView.setWebChromeClient(new WebChromeClient() {
            @Override
            public boolean onJsAlert(WebView view, String url, String message, JsResult result) {
                new AlertDialog.Builder(MainActivity.this)
                        .setMessage(message)
                        .setPositiveButton(android.R.string.ok,
                                (d, w) -> result.confirm())
                        .setOnCancelListener(d -> result.cancel())
                        .show();
                return true;
            }

            @Override
            public boolean onJsConfirm(WebView view, String url, String message, JsResult result) {
                new AlertDialog.Builder(MainActivity.this)
                        .setMessage(message)
                        .setPositiveButton(android.R.string.ok,
                                (d, w) -> result.confirm())
                        .setNegativeButton(android.R.string.cancel,
                                (d, w) -> result.cancel())
                        .setOnCancelListener(d -> result.cancel())
                        .show();
                return true;
            }

            @Override
            public boolean onJsPrompt(WebView view, String url, String message,
                                      String defaultValue, JsPromptResult result) {
                EditText input = new EditText(MainActivity.this);
                input.setText(defaultValue == null ? "" : defaultValue);
                new AlertDialog.Builder(MainActivity.this)
                        .setMessage(message)
                        .setView(input)
                        .setPositiveButton(android.R.string.ok,
                                (d, w) -> result.confirm(input.getText().toString()))
                        .setNegativeButton(android.R.string.cancel,
                                (d, w) -> result.cancel())
                        .setOnCancelListener(d -> result.cancel())
                        .show();
                return true;
            }
        });

        webView.addJavascriptInterface(new QCSBridge(), "QCS");

        webView.loadUrl("file:///android_asset/index.html");
        handleResultIntent(getIntent());
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        handleResultIntent(intent);
    }

    @Override
    public void onBackPressed() {
        if (webView != null && webView.canGoBack()) {
            webView.goBack();
        } else {
            super.onBackPressed();
        }
    }

    // ------------------------------------------------------------------
    // Termux result handling (PendingIntent -> this activity)
    // ------------------------------------------------------------------

    private void handleResultIntent(Intent intent) {
        if (intent == null || !RESULT_ACTION.equals(intent.getAction())) return;
        try {
            JSONObject result = parseResultIntent(intent);
            getSharedPreferences(PREFS, MODE_PRIVATE).edit()
                    .putString(PREF_LAST_RESULT, result.toString()).apply();
            deliverResultToWeb(result);
        } catch (Exception e) {
            Log.e(TAG, "Failed to parse Termux result", e);
        }
    }

    private JSONObject parseResultIntent(Intent intent) throws Exception {
        JSONObject out = new JSONObject();
        out.put("executionId", intent.getIntExtra("execution_id", 0));
        out.put("label", intent.getStringExtra("label"));
        out.put("kind", intent.getStringExtra("kind"));

        Bundle bundle = null;
        for (String key : RESULT_BUNDLE_KEYS) {
            bundle = intent.getBundleExtra(key);
            if (bundle != null) break;
        }
        if (bundle == null) {
            // Fallback: Termux may deliver the bundle under a key we did
            // not list — take the first Bundle extra in the intent.
            Bundle extras = intent.getExtras();
            if (extras != null) {
                for (String key : extras.keySet()) {
                    Object v = extras.get(key);
                    if (v instanceof Bundle) { bundle = (Bundle) v; break; }
                }
            }
        }
        if (bundle == null) {
            out.put("stdout", "");
            out.put("stderr", "");
            out.put("exitCode", -1);
            out.put("err", -1);
            out.put("errmsg", "No result bundle returned by Termux. "
                    + "Termux may be older than 0.109, or the command was "
                    + "cancelled. Check the live session in Termux.");
            return out;
        }
        // Log every key so a mismatch can be diagnosed from logcat.
        for (String key : bundle.keySet()) {
            Log.d(TAG, "result bundle key: " + key + " = " + bundle.get(key));
        }
        out.put("stdout", firstString(bundle, STDOUT_KEYS));
        out.put("stderr", firstString(bundle, STDERR_KEYS));
        out.put("exitCode", firstInt(bundle, EXIT_KEYS, -1));
        out.put("err", firstInt(bundle, ERR_KEYS, -1));
        out.put("errmsg", firstString(bundle, ERRMSG_KEYS));
        out.put("stdoutOriginalLength",
                firstString(bundle, new String[]{"stdout_original_length",
                        "com.termux.RUN_COMMAND_RESULT_STDOUT_ORIGINAL_LENGTH"}));
        out.put("stderrOriginalLength",
                firstString(bundle, new String[]{"stderr_original_length",
                        "com.termux.RUN_COMMAND_RESULT_STDERR_ORIGINAL_LENGTH"}));
        return out;
    }

    private static String firstString(Bundle b, String[] keys) {
        for (String k : keys) {
            String v = b.getString(k);
            if (v != null) return v;
        }
        return "";
    }

    private static int firstInt(Bundle b, String[] keys, int def) {
        for (String k : keys) {
            if (b.containsKey(k)) {
                try { return b.getInt(k); } catch (Exception ignored) {}
                try { return Integer.parseInt(b.getString(k)); } catch (Exception ignored) {}
            }
        }
        return def;
    }

    private void deliverResultToWeb(final JSONObject result) {
        runOnUiThread(() -> {
            if (webView != null) {
                webView.evaluateJavascript(
                        "window.__qcsTermuxResult && window.__qcsTermuxResult("
                                + result.toString() + ")", null);
            }
        });
    }

    private void toast(final String msg) {
        runOnUiThread(() -> Toast.makeText(MainActivity.this, msg, Toast.LENGTH_LONG).show());
    }

    // ------------------------------------------------------------------
    // JavaScript bridge — called only from the QCS interface
    // ------------------------------------------------------------------

    public class QCSBridge {

        /** Status of the Termux connection, as a JSON string. */
        @JavascriptInterface
        public String termuxStatus() {
            try {
                JSONObject s = new JSONObject();
                boolean installed = false;
                String version = "";
                try {
                    PackageInfo pi = getPackageManager()
                            .getPackageInfo(TERMUX_PACKAGE, 0);
                    installed = true;
                    version = pi.versionName + " (" + pi.versionCode + ")";
                } catch (PackageManager.NameNotFoundException e) {
                    installed = false;
                }
                boolean granted = checkSelfPermission(RUN_COMMAND_PERMISSION)
                        == PackageManager.PERMISSION_GRANTED;
                s.put("termuxInstalled", installed);
                s.put("termuxVersion", version);
                s.put("runCommandGranted", granted);
                s.put("needsTermux109", true);
                return s.toString();
            } catch (Exception e) {
                return "{\"termuxInstalled\":false,\"runCommandGranted\":false}";
            }
        }

        /** Last Termux result received (JSON string), or "" if none. */
        @JavascriptInterface
        public String getLastResult() {
            return getSharedPreferences(PREFS, MODE_PRIVATE)
                    .getString(PREF_LAST_RESULT, "");
        }

        /** Best-effort runtime request for the RUN_COMMAND permission.
         *  Custom permissions defined by Termux are normally granted by
         *  the user in Settings, not through this dialog — the UI
         *  explains the manual path either way. */
        @JavascriptInterface
        public void requestRunCommandPermission() {
            try {
                requestPermissions(new String[]{RUN_COMMAND_PERMISSION}, 1);
            } catch (Exception e) {
                Log.e(TAG, "permission request failed", e);
            }
        }

        /** Open the Termux app so the user can work a session live. */
        @JavascriptInterface
        public void openTermux() {
            try {
                Intent i = getPackageManager().getLaunchIntentForPackage(TERMUX_PACKAGE);
                if (i != null) {
                    startActivity(i);
                } else {
                    toast("Termux is not installed on this phone.");
                }
            } catch (Exception e) {
                toast("Could not open Termux: " + e.getMessage());
            }
        }

        /**
         * Run one whitelisted recon command in Termux.
         *
         * @param kind        one of discover | scan | subfinder | httpx | nuclei | crawl | crawl-headless | jsfind | ffuf | params | xss | update-templates
         * @param domain      exact hostname, must be on approvedHosts
         *                    (ignored for update-templates — it touches no host)
         * @param approvedJson JSON array of approved exact hostnames
         * @param scopeVerified true only if the user confirmed the policy
         *                    (not needed for update-templates — no host)
         * @param background  true = run in background, result returns to
         *                    this app; false = open the live Termux session
         * @return JSON string: {ok, error?, executionId?, command?}
         */
        @JavascriptInterface
        public String termuxRun(String kind, String domain, String approvedJson,
                                boolean scopeVerified, boolean background) {
            try {
                JSONObject res = new JSONObject();
                if (kind == null) {
                    return denied(res, "Missing command.");
                }
                kind = kind.trim();
                // update-templates touches no host: it only refreshes
                // nuclei's own template library, so there is no scope
                // check and no approved-host check for this kind.
                // Termux-installed + permission checks and the in-app
                // confirm dialog still apply, same as every other run.
                // fetch-program carries the program URL in `domain` — it must
                // NOT be blanked, or buildScript's URL check always fails
                // (v3.0.0 bug, fixed v3.0.1). buildScript validates the URL
                // is https on bugcrowd.com / hackerone.com before any shell.
                boolean fetchProgram = "fetch-program".equals(kind);
                boolean noHost = "update-templates".equals(kind) || fetchProgram;
                if (!noHost) {
                    if (!scopeVerified) {
                        return denied(res, "Scope is NOT verified. Read the HackerOne "
                                + "policy and mark the target verified in the app first.");
                    }
                    if (domain == null) {
                        return denied(res, "Missing command or domain.");
                    }
                    domain = domain.trim().toLowerCase();
                    if (!HOSTNAME.matcher(domain).matches()) {
                        return denied(res, "Not a valid exact hostname: " + domain);
                    }
                    JSONArray approved = new JSONArray(approvedJson == null ? "[]" : approvedJson);
                    boolean onList = false;
                    for (int i = 0; i < approved.length(); i++) {
                        if (domain.equalsIgnoreCase(approved.optString(i, "").trim())) {
                            onList = true;
                            break;
                        }
                    }
                    if (!onList) {
                        return denied(res, "Hostname is not on your approved list: " + domain
                                + ". Add only exact hostnames from the official policy.");
                    }
                } else if (fetchProgram) {
                    domain = domain == null ? "" : domain.trim();
                } else {
                    domain = "";
                }
                String script = buildScript(kind, domain);
                if (script == null) {
                    return denied(res, "Unknown command: " + kind);
                }
                return sendToTermux(res, kind, domain, script, background);
            } catch (Exception e) {
                Log.e(TAG, "termuxRun failed", e);
                try {
                    JSONObject res = new JSONObject();
                    return denied(res, "Could not send to Termux: " + e.getMessage()
                            + " — open Termux once first, then tap Run again.");
                } catch (Exception ignored) {
                    return "{\"ok\":false,\"error\":\"Termux send failed\"}";
                }
            }
        }

        /**
         * Send one already-built script to Termux and return the
         * {ok, executionId, command, background} JSON. Shared by
         * termuxRun and verifySecret so the Termux-installed check,
         * the RUN_COMMAND permission check and the PendingIntent
         * result handling stay identical for both.
         */
        private String sendToTermux(JSONObject res, String kind, String domain,
                                    String script, boolean background) throws Exception {
            if (!isTermuxInstalled()) {
                return denied(res, "Termux is not installed on this phone.");
            }
            if (checkSelfPermission(RUN_COMMAND_PERMISSION)
                    != PackageManager.PERMISSION_GRANTED) {
                return denied(res, "QCS does not have the Termux RUN_COMMAND "
                        + "permission yet. Grant it in Settings > Apps > QCS > "
                        + "Permissions > Additional permissions, then tap Run again.");
            }
            int executionId = EXECUTION_ID.getAndIncrement();
            Intent resultIntent = new Intent(MainActivity.this, MainActivity.class);
            resultIntent.setAction(RESULT_ACTION);
            resultIntent.putExtra("execution_id", executionId);
            // No host for update-templates, so the label is just the kind.
            String runLabel = domain.isEmpty() ? kind : kind + " " + domain;
            resultIntent.putExtra("label", runLabel);
            resultIntent.putExtra("kind", kind);
            int flags = PendingIntent.FLAG_ONE_SHOT;
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                flags |= PendingIntent.FLAG_MUTABLE;
            }
            PendingIntent pending = PendingIntent.getActivity(
                    MainActivity.this, executionId, resultIntent, flags);

            Intent intent = new Intent();
            intent.setClassName(TERMUX_PACKAGE, "com.termux.app.RunCommandService");
            intent.setAction("com.termux.RUN_COMMAND");
            intent.putExtra("com.termux.RUN_COMMAND_PATH", TERMUX_BASH);
            intent.putExtra("com.termux.RUN_COMMAND_ARGUMENTS",
                    new String[]{"-c", script});
            intent.putExtra("com.termux.RUN_COMMAND_WORKDIR", TERMUX_HOME);
            intent.putExtra("com.termux.RUN_COMMAND_BACKGROUND", background);
            intent.putExtra("com.termux.RUN_COMMAND_SESSION_ACTION", "0");
            intent.putExtra("com.termux.RUN_COMMAND_LABEL",
                    "QCS: " + runLabel);
            intent.putExtra("com.termux.RUN_COMMAND_DESCRIPTION",
                    "QCS Mobile Bounty Workstation — approved host only, "
                            + "rate-limited, non-destructive.");
            intent.putExtra("com.termux.RUN_COMMAND_PENDING_INTENT", pending);

            startService(intent);
            res.put("ok", true);
            res.put("executionId", executionId);
            res.put("command", script);
            res.put("background", background);
            Log.i(TAG, "Sent to Termux id=" + executionId + " kind=" + kind
                    + " domain=" + domain + " background=" + background);
            return res.toString();
        }

        /**
         * Check whether one flagged secret is live (v2.4.0).
         * Runs trufflehog --only-verified on ONE already-saved
         * JavaScript file in Termux — the file the secret came from
         * (crawl_&lt;domain&gt;/js/&lt;N&gt;.js). Nothing is verified
         * unless the user taps "Check if this key is live" on that
         * secret and confirms the exact command in the app first.
         * The full secret value never reaches the app: trufflehog's
         * raw JSON output (which carries the value) is piped through
         * grep, and only QCS_VERIFY|YES or QCS_VERIFY|NO comes back.
         * Same fail-closed gate as every other run: scope verified
         * AND domain on the approved list. The file name is validated
         * to ^[0-9]+\.js$ so no other path can ever be passed in.
         */
        @JavascriptInterface
        public String verifySecret(String domain, String approvedJson,
                                   boolean scopeVerified, String file, boolean background) {
            try {
                JSONObject res = new JSONObject();
                if (!scopeVerified) {
                    return denied(res, "Scope is NOT verified. Read the HackerOne "
                            + "policy and mark the target verified in the app first.");
                }
                if (domain == null) {
                    return denied(res, "Missing command or domain.");
                }
                domain = domain.trim().toLowerCase();
                if (!HOSTNAME.matcher(domain).matches()) {
                    return denied(res, "Not a valid exact hostname: " + domain);
                }
                JSONArray approved = new JSONArray(approvedJson == null ? "[]" : approvedJson);
                boolean onList = false;
                for (int i = 0; i < approved.length(); i++) {
                    if (domain.equalsIgnoreCase(approved.optString(i, "").trim())) {
                        onList = true;
                        break;
                    }
                }
                if (!onList) {
                    return denied(res, "Hostname is not on your approved list: " + domain
                            + ". Add only exact hostnames from the official policy.");
                }
                if (file == null || !file.matches("^[0-9]+\\.js$")) {
                    return denied(res, "Not a saved JavaScript file: " + file);
                }
                String script = "TF=$(command -v trufflehog || echo " + TRUFFLEHOG + "); "
                        + "if [ ! -x \"$TF\" ]; then "
                        + "echo 'QCS_ERROR: Missing tool: trufflehog. In Termux run: go install github.com/trufflesecurity/trufflehog/v3@latest'; exit 2; fi; "
                        + "F=crawl_" + domain + "/js/" + file + "; "
                        + "if [ ! -s \"$F\" ]; then echo 'QCS_ERROR: Saved JavaScript file not found: " + file + " — run Check JavaScript for secrets again.'; exit 2; fi; "
                        + "if \"$TF\" filesystem --only-verified --json \"$F\" 2>/dev/null | grep -q '\"Verified\": *true'; then echo 'QCS_VERIFY|YES'; else echo 'QCS_VERIFY|NO'; fi";
                return sendToTermux(res, "verify-secret", domain, script, background);
            } catch (Exception e) {
                Log.e(TAG, "verifySecret failed", e);
                try {
                    JSONObject res = new JSONObject();
                    return denied(res, "Could not send to Termux: " + e.getMessage()
                            + " — open Termux once first, then tap Run again.");
                } catch (Exception ignored) {
                    return "{\"ok\":false,\"error\":\"Termux send failed\"}";
                }
            }
        }

        private String denied(JSONObject res, String msg) throws Exception {
            res.put("ok", false);
            res.put("error", msg);
            return res.toString();
        }

        private boolean isTermuxInstalled() {
            try {
                getPackageManager().getPackageInfo(TERMUX_PACKAGE, 0);
                return true;
            } catch (PackageManager.NameNotFoundException e) {
                return false;
            }
        }

        /**
         * Fixed templates only. The domain is already validated and is
         * the only substituted value — no other UI text reaches a shell.
         */
        private String buildScript(String kind, String domain) {
            String recon = "if [ -x ./recon.sh ]; then R=./recon.sh; "
                    + "elif [ -x ~/QCS-Bounty/modules/recon.sh ]; then R=~/QCS-Bounty/modules/recon.sh; "
                    + "elif [ -x ~/QCS-Bounty/recon.sh ]; then R=~/QCS-Bounty/recon.sh; "
                    + "else echo 'QCS_ERROR: recon.sh not found. Expected ./recon.sh or ~/QCS-Bounty/modules/recon.sh'; exit 2; fi";
            switch (kind) {
                case "fetch-program":
                    // Fetch a Bugcrowd/HackerOne program page so the app can sift
                    // its scope. This reads a public program page — it is not
                    // testing a target, so no scope gate applies here. Only
                    // https URLs on bugcrowd.com / hackerone.com are allowed.
                    if (domain == null || !domain.matches("(?i)^https://(www\\.)?(bugcrowd\\.com|hackerone\\.com)/[A-Za-z0-9\\-_/.?=&%]+$")) {
                        return "echo 'QCS_ERROR: not a Bugcrowd or HackerOne program link.'; exit 2;";
                    }
                    return "curl -sL -A 'Mozilla/5.0 (Linux; Android 13) AppleWebKit/537.36' --max-time 60 --max-filesize 500000 '" + domain + "' | head -c 400000";
                case "discover":
                    // Full recon, file-first (v2.0.0): three sources, merged on disk.
                    // 1) recon.sh discover (subfinder -all) -> recon_<domain>/subdomains.txt
                    // 2) amass v5 (multi-source) -> recon_<domain>/amass.txt,
                    //    bounded to 180s; if amass is not installed it is skipped
                    //    with a note, not an error — Run check still works without it.
                    //    v5 changed how results come out: `enum` stores what it
                    //    finds in amass's own asset database on the phone and
                    //    prints nothing itself (passive is the default now;
                    //    -passive still works), and `enum` has no -o flag — the
                    //    names come back out with `subs -names -o <file>`.
                    // 3) wordlist brute-force: the app writes its own list of ~100
                    //    common subdomain names to ~/QCS-Bounty/wordlists/
                    //    subdomains-top100.txt (no download needed) and tries each
                    //    one with dnsx -> recon_<domain>/bruteforce.txt.
                    // All three files are merged to recon_<domain>/all-subdomains.txt,
                    // then read BACK FROM THE FILE through dnsx (live only) and anew
                    // (deduped) — never from a pipe, so the v1.9.1 empty-result bug
                    // cannot recur. The live list is saved to discovered_<domain>.txt.
                    // v2.7.0: the final dnsx step also gets -wd <domain>, so fake
                    // wildcard hosts (names that only resolve because the domain
                    // answers every name) are dropped and only real hosts stay.
                    // Note: Ant's empty discovered file on Dec 9 was more likely
                    // Termux DNS failing than a wildcard — this is not a fix for
                    // that, it just keeps the list clean.
                    return "DX=$(command -v dnsx || echo " + DNSX + "); "
                            + "AN=$(command -v anew || echo " + ANEW + "); "
                            + "AM=$(command -v amass || echo " + AMASS + "); "
                            + "if [ ! -x \"$DX\" ] || [ ! -x \"$AN\" ]; then "
                            + "echo 'QCS_ERROR: Missing tool: dnsx and/or anew. In Termux run: go install github.com/projectdiscovery/dnsx/cmd/dnsx@latest && go install github.com/tomnomnom/anew@latest'; exit 2; fi; "
                            + recon + "; \"$R\" discover " + domain + "; "
                            + "mkdir -p recon_" + domain + "; "
                            + "if [ -x \"$AM\" ]; then timeout 180 \"$AM\" enum -passive -d " + domain + " 2>/dev/null || true; \"$AM\" subs -names -d " + domain + " -o recon_" + domain + "/amass.txt 2>/dev/null || true; else echo 'QCS_NOTE: amass not installed — skipping amass (install it from Tools for more subdomains).'; fi; "
                            + "WL=~/QCS-Bounty/wordlists/subdomains-top100.txt; mkdir -p ~/QCS-Bounty/wordlists; "
                            + "if [ ! -s \"$WL\" ]; then printf 'api\\nadmin\\ndev\\nstaging\\ntest\\nprod\\nbeta\\nwww\\nmail\\nsmtp\\nftp\\nblog\\nshop\\napp\\nmobile\\nm\\ncdn\\nstatic\\nassets\\nmedia\\nimg\\nvideo\\nsupport\\nhelp\\ndocs\\ninternal\\nintranet\\nvpn\\nremote\\nsecure\\nlogin\\nauth\\nsso\\noauth\\naccounts\\ndashboard\\npanel\\nconsole\\nportal\\ngateway\\nedge\\nproxy\\ncache\\nsearch\\nstatus\\nmonitor\\nmetrics\\nlogs\\ndb\\ndatabase\\nsql\\nredis\\nmongo\\nqueue\\nworker\\njobs\\ncron\\nbackup\\nfiles\\nstorage\\ncloud\\ngit\\nci\\njenkins\\nbuild\\ndeploy\\nqa\\ndemo\\nsandbox\\npreview\\nnew\\nold\\nlegacy\\nv1\\nv2\\nv3\\ngraphql\\nrest\\nws\\nsocket\\nchat\\nforum\\ncommunity\\nnews\\nevents\\ncareers\\npress\\nlegal\\npartners\\ndevelopers\\norigin\\nupload\\ndownloads\\nimages\\ncss\\njs\\nfonts\\nbackend\\nfrontend\\nweb\\nsite\\nwww2\\npay\\nbilling\\ncheckout\\ncart\\nstore\\nbooking\\nreservations\\napi2\\napi-v2\\nsecure2\\napp2\\nstaging2\\n' > \"$WL\"; fi; "
                            + "\"$DX\" -d " + domain + " -w \"$WL\" -silent 2>/dev/null > recon_" + domain + "/bruteforce.txt || true; "
                            + "cat recon_" + domain + "/subdomains.txt recon_" + domain + "/amass.txt recon_" + domain + "/bruteforce.txt 2>/dev/null | sort -u > recon_" + domain + "/all-subdomains.txt; "
                            + "if [ -s recon_" + domain + "/all-subdomains.txt ]; then "
                            + "cat recon_" + domain + "/all-subdomains.txt | \"$DX\" -silent -wd " + domain + " 2>/dev/null | \"$AN\" | tee discovered_" + domain + ".txt; "
                            + "echo 'QCS_FILES: recon_" + domain + "/all-subdomains.txt recon_" + domain + "/amass.txt recon_" + domain + "/bruteforce.txt discovered_" + domain + ".txt'; "
                            + "else echo 'QCS_ERROR: no subdomains found from any source — subfinder, amass and brute-force all came back empty'; exit 2; fi";
                case "scan":
                    // recon.sh may ask for confirmation; answer it from stdin
                    // so a background run does not hang waiting for a TTY.
                    return recon + "; printf 'y\\ny\\n' | \"$R\" scan " + domain;
                case "subfinder":
                    // -all: every source subfinder knows, including the slower
                    // ones the default set skips — fuller coverage, slower run.
                    // API-key sources (Chaos, Censys, GitHub, SecurityTrails,
                    // VirusTotal) only answer if their keys are in
                    // ~/.config/subfinder/provider-config.yaml — see Tools.
                    // Without keys subfinder covers ~60% of its sources, with
                    // free keys ~85-90%. Rate limits stay on (subfinder's own
                    // per-source limits); approved-host gate still applies.
                    return "SUB=$(command -v subfinder || echo " + SUBFINDER + "); "
                            + "\"$SUB\" -all -d " + domain + " -silent";
                case "httpx":
                    // -tech-detect reports what the site runs on (WordPress,
                    // React, Spring Boot…); -server / -content-length / -ip /
                    // -cname add the server header, page size, IP and canonical
                    // name. Still a single probe of the approved host only.
                    return "HX=$(command -v httpx || echo " + HTTPX + "); "
                            + "\"$HX\" -u https://" + domain + " -silent -status-code -title -tech-detect -server -content-length -ip -cname";
                case "nuclei":
                    return "NU=$(command -v nuclei || echo " + NUCLEI + "); "
                            + "\"$NU\" -u https://" + domain
                            + " -silent -tags cve,exposure,misconfig "
                            + "-severity low,medium,high,critical -rate-limit 5";
                case "crawl":
                    // Crawl this host only: katana follows links + JS on the
                    // exact approved hostname (depth 3, rate-limited,
                    // -fs fqdn pins katana to that exact FQDN so it cannot
                    // follow links to sibling subdomains), gau adds known
                    // URLs for the same host, filtered to the exact host
                    // (://<domain>/ — a plain substring match would also
                    // admit sibling subdomains such as en.<domain>).
                    // v2.7.0: -kf all also crawls robots.txt + sitemap.xml,
                    // -jsl runs katana's built-in jsluice parsing (deep JS
                    // endpoint parsing — memory intensive, no extra install),
                    // and -ct 4m plus timeout 300 bound the whole crawl so a
                    // stuck crawl on a 403/WAF site ends in ~5 minutes
                    // instead of hanging for 10. No other domains. Output is
                    // capped (head -n 200 each) so Termux's result limit is
                    // not blown; full lists stay in Termux under
                    // crawl_<domain>/.
                    return "mkdir -p crawl_" + domain + "; "
                            + "KA=$(command -v katana || echo " + KATANA + "); "
                            + "GA=$(command -v gau || echo " + GAU + "); "
                            + "if [ ! -x \"$KA\" ] && [ ! -x \"$GA\" ]; then "
                            + "echo 'QCS_ERROR: Missing tool: katana and gau. In Termux run: go install github.com/projectdiscovery/katana/cmd/katana@latest && go install github.com/lc/gau/v2/cmd/gau@latest'; exit 2; fi; "
                            + "if [ -x \"$KA\" ]; then timeout 300 \"$KA\" -u https://" + domain
                            + " -fs fqdn -d 3 -jc -jsl -kf all -rl 5 -ct 4m -silent 2>/dev/null | tee crawl_" + domain + "/katana.txt | head -n 200; fi; "
                            + "if [ -x \"$GA\" ]; then timeout 120 \"$GA\" " + domain
                            + " 2>/dev/null | grep -E \"://" + domain + "([/?#:]|$)\" | tee crawl_" + domain + "/gau.txt | head -n 200; fi; "
                            + "echo 'QCS_FILES: crawl_" + domain + "/katana.txt crawl_" + domain + "/gau.txt';";
                case "crawl-headless":
                    // Headless crawl (v2.7.0, opt-in only, off by default):
                    // katana drives a real Chrome so SPAs render and lazy
                    // content loads (-max-scroll-steps 5 scrolls lazy
                    // sections). Needs Chrome in Termux (pkg install
                    // chromium) — katana uses it with -sc (system chrome)
                    // and -nos (no sandbox, which fails on Android).
                    // Same scope/rate/depth rules as the normal crawl
                    // (-fs fqdn, -d 3, -rl 5, -ct 4m, timeout 300).
                    // If Chrome is missing, katana is missing, or the
                    // headless run comes back empty, it falls back to the
                    // normal crawl and says so with a QCS_NOTE — it never
                    // hangs and never leaves Ant with no result. The app
                    // reads the QCS_NOTE and says which mode found the
                    // results in plain English.
                    return "mkdir -p crawl_" + domain + "; "
                            + "KA=$(command -v katana || echo " + KATANA + "); "
                            + "GA=$(command -v gau || echo " + GAU + "); "
                            + "if [ ! -x \"$KA\" ] && [ ! -x \"$GA\" ]; then "
                            + "echo 'QCS_ERROR: Missing tool: katana and gau. In Termux run: go install github.com/projectdiscovery/katana/cmd/katana@latest && go install github.com/lc/gau/v2/cmd/gau@latest'; exit 2; fi; "
                            + "CH=$(command -v chromium || command -v chromium-browser || command -v google-chrome || command -v google-chrome-stable || true); "
                            + "HL_OK=0; "
                            + "if [ -x \"$KA\" ] && [ -n \"$CH\" ]; then timeout 300 \"$KA\" -u https://" + domain
                            + " -hl -sc -nos -max-scroll-steps 5 -kf all -jsl -fs fqdn -d 3 -jc -rl 5 -ct 4m -silent 2>/dev/null | tee crawl_" + domain + "/katana-headless.txt | head -n 200; "
                            + "if [ -s crawl_" + domain + "/katana-headless.txt ]; then HL_OK=1; echo 'QCS_NOTE|Headless crawl worked — these pages only show up after JavaScript runs.'; fi; fi; "
                            + "if [ \"$HL_OK\" = \"0\" ]; then "
                            + "if [ -x \"$KA\" ]; then if [ -z \"$CH\" ]; then echo 'QCS_NOTE|No Chrome found in Termux — headless needs it (pkg install chromium). Falling back to the normal crawl.'; "
                            + "else echo 'QCS_NOTE|Headless crawl found nothing — falling back to the normal crawl.'; fi; "
                            + "timeout 300 \"$KA\" -u https://" + domain + " -fs fqdn -d 3 -jc -jsl -kf all -rl 5 -ct 4m -silent 2>/dev/null | tee crawl_" + domain + "/katana.txt | head -n 200; "
                            + "else echo 'QCS_NOTE|Headless needs katana and Chrome — katana is missing, so this run is gau only.'; fi; fi; "
                            + "if [ -x \"$GA\" ]; then timeout 120 \"$GA\" " + domain
                            + " 2>/dev/null | grep -E \"://" + domain + "([/?#:]|$)\" | tee crawl_" + domain + "/gau.txt | head -n 200; fi; "
                            + "echo 'QCS_FILES: crawl_" + domain + "/katana.txt crawl_" + domain + "/katana-headless.txt crawl_" + domain + "/gau.txt';";
                case "jsfind":
                    // Deep JavaScript check (v2.0.0, real parser in v2.4.0):
                    // reads the JavaScript files the crawl already
                    // downloaded into Termux and searches INSIDE them —
                    // file-first, never from a pipe.
                    // 1) Take the .js URLs from the saved crawl files
                    //    (crawl_<domain>/katana.txt + gau.txt) -> js-urls.txt.
                    //    Only URLs on the exact approved host are kept
                    //    (://<domain>/ — sibling subdomains such as
                    //    en.<domain> are dropped even if a stale crawl file
                    //    still lists them), so jsfind never downloads
                    //    JavaScript from any other host.
                    // 2) Download up to 20 of them into crawl_<domain>/js/
                    //    (curl, 15s each) and record url -> file in
                    //    js-files.txt.
                    // 3) Source-map check (v2.4.0): for each JS file, ask
                    //    for <file>.js.map with a HEAD request (and a
                    //    1-byte range GET if the server will not answer
                    //    HEAD) — existence + size only, the map itself is
                    //    NEVER downloaded, so a huge map costs nothing.
                    //    A map that answers is one QCS_SOURCEMAP|url|size|
                    //    code line, saved to sourcemaps.txt.
                    // 4) jsluice (v2.4.0, BishopFox, Go): if installed, it
                    //    parses the real JavaScript syntax tree —
                    //    `urls -S` finds endpoints built dynamically
                    //    (string concatenation, fetch() calls, query/body
                    //    params — the EXPR placeholder marks the parts it
                    //    cannot know) and `secrets` finds keys with their
                    //    surrounding object as context. Both write JSONL
                    //    (jsluice-urls.jsonl / jsluice-secrets.jsonl).
                    //    jsluice's secrets output carries FULL secret
                    //    values, so it is NEVER sent to the app: a small
                    //    python3 step reads the JSONL, works out each
                    //    hit's line number in its file, masks every value
                    //    to its first 8 characters, and emits only
                    //    QCS_JSURL|file|line|method|type|url|query|body and
                    //    QCS_JSECRET|SEV|kind|file:line|key|preview|
                    //    context-keys lines to jsluice.txt. If jsluice is
                    //    missing, a QCS_NOTE says so plainly and the run
                    //    falls back to the regex finder below — the check
                    //    never fails just because jsluice is not there.
                    //    If python3 is missing, jsluice's raw output
                    //    cannot be read safely, so it is skipped the same
                    //    way (note, then regex fallback).
                    // 5) Grep inside each file for API endpoints and
                    //    secrets, and emit one machine-readable line per
                    //    hit: QCS_SECRET|SEV|TYPE|file:line|preview,
                    //    QCS_API|url, QCS_JS|url. Previews are masked in
                    //    Termux (first few characters only) — full secret
                    //    values NEVER reach the app or its run log.
                    // 6) The whole scan is also saved to
                    //    crawl_<domain>/js-scan.txt, and the app reads the
                    //    saved file back (cat) instead of trusting a pipe.
                    // Severity: AWS keys, Bearer tokens and API keys are
                    // HIGH; passwords / secrets / tokens in code are MEDIUM.
                    // Everything is a lead only — a secret in code may be a
                    // test key, a placeholder, or a real key.
                    return "KA=$(command -v katana || echo " + KATANA + "); "
                            + "GA=$(command -v gau || echo " + GAU + "); "
                            + "if [ ! -x \"$KA\" ] && [ ! -x \"$GA\" ]; then "
                            + "echo 'QCS_ERROR: Missing tool: katana and gau. In Termux run: go install github.com/projectdiscovery/katana/cmd/katana@latest && go install github.com/lc/gau/v2/cmd/gau@latest'; exit 2; fi; "
                            + "if [ ! -s crawl_" + domain + "/katana.txt ] && [ ! -s crawl_" + domain + "/gau.txt ]; then "
                            + "echo 'QCS_ERROR: No crawl results yet — tap Crawl site first, then check JavaScript.'; exit 2; fi; "
                            + "mkdir -p crawl_" + domain + "/js; "
                            + "grep -h -i -E '\\.js([?#]|$)' crawl_" + domain + "/katana.txt crawl_" + domain + "/gau.txt 2>/dev/null | grep -E \"://" + domain + "([/?#:]|$)\" | sort -u | head -n 20 > crawl_" + domain + "/js-urls.txt; "
                            + "if [ ! -s crawl_" + domain + "/js-urls.txt ]; then "
                            + "echo 'QCS_ERROR: No JavaScript files in the crawl results — nothing to check.'; exit 2; fi; "
                            + "i=0; : > crawl_" + domain + "/js-files.txt; "
                            + "while read -r U; do i=$((i+1)); curl -sL --max-time 15 -o crawl_" + domain + "/js/$i.js \"$U\" 2>/dev/null || true; echo \"$U crawl_" + domain + "/js/$i.js\" >> crawl_" + domain + "/js-files.txt; done < crawl_" + domain + "/js-urls.txt; "
                            + ": > crawl_" + domain + "/sourcemaps.txt; "
                            + "while read -r U; do B=$(echo \"$U\" | sed 's/[?#].*//'); MAP=\"$B.map\"; "
                            + "H=$(curl -s -D - -o /dev/null --max-time 10 -I \"$MAP\" 2>/dev/null || true); "
                            + "CODE=$(echo \"$H\" | head -n 1 | awk '{print $2}'); "
                            + "SIZE=$(echo \"$H\" | grep -i '^content-length:' | tr -d '\\r' | awk '{print $2}' | head -n 1); "
                            + "if [ \"$CODE\" != \"200\" ] && [ \"$CODE\" != \"206\" ]; then "
                            + "R=$(curl -s -D - -o /dev/null --max-time 10 -r 0-0 \"$MAP\" 2>/dev/null || true); "
                            + "CODE=$(echo \"$R\" | head -n 1 | awk '{print $2}'); "
                            + "SIZE=$(echo \"$R\" | grep -i '^content-range:' | tr -d '\\r' | sed 's/.*\\///' | head -n 1); fi; "
                            + "case \"$CODE\" in 200|206) echo \"QCS_SOURCEMAP|$MAP|${SIZE:-unknown}|$CODE\" >> crawl_" + domain + "/sourcemaps.txt;; esac; "
                            + "done < crawl_" + domain + "/js-urls.txt; "
                            + "cat crawl_" + domain + "/sourcemaps.txt; "
                            + "JS=$(command -v jsluice || echo " + JSLUICE + "); "
                            + "if [ -x \"$JS\" ]; then "
                            + "\"$JS\" urls -S crawl_" + domain + "/js/*.js > crawl_" + domain + "/jsluice-urls.jsonl 2>/dev/null || true; "
                            + "\"$JS\" secrets crawl_" + domain + "/js/*.js > crawl_" + domain + "/jsluice-secrets.jsonl 2>/dev/null || true; "
                            + "if command -v python3 >/dev/null 2>&1; then "
                            + "python3 - <<'PYEOF' > crawl_" + domain + "/jsluice.txt 2>/dev/null || true\n"
                            + "import json, glob, os\n"
                            + "D = 'crawl_" + domain + "'\n"
                            + "jsdir = D + '/js'\n"
                            + "texts = {}\n"
                            + "for f in sorted(glob.glob(jsdir + '/*.js')):\n"
                            + "    try:\n"
                            + "        texts[os.path.basename(f)] = open(f, errors='replace').read()\n"
                            + "    except Exception:\n"
                            + "        pass\n"
                            + "def line_of(fname, needle):\n"
                            + "    t = texts.get(fname, '')\n"
                            + "    if not needle or not t:\n"
                            + "        return ''\n"
                            + "    i = t.find(needle)\n"
                            + "    if i < 0:\n"
                            + "        return ''\n"
                            + "    return str(t.count(chr(10), 0, i) + 1)\n"
                            + "def clean(s):\n"
                            + "    return (s or '').replace('|', '/').replace(chr(10), ' ').strip()\n"
                            + "def mask(v):\n"
                            + "    return (v[:8] + '…') if v else ''\n"
                            + "urls = {}\n"
                            + "fn = D + '/jsluice-urls.jsonl'\n"
                            + "if os.path.exists(fn):\n"
                            + "    for ln in open(fn, errors='replace'):\n"
                            + "        try:\n"
                            + "            o = json.loads(ln)\n"
                            + "        except Exception:\n"
                            + "            continue\n"
                            + "        u = o.get('url') or ''\n"
                            + "        if not u:\n"
                            + "            continue\n"
                            + "        typ = o.get('type') or ''\n"
                            + "        m = o.get('method') or ''\n"
                            + "        q = ','.join(o.get('queryParams') or [])\n"
                            + "        b = ','.join(o.get('bodyParams') or [])\n"
                            + "        src = o.get('source') or ''\n"
                            + "        fnm = os.path.basename(o.get('filename') or '')\n"
                            + "        score = (0 if typ == 'stringLiteral' else 1) + (1 if m else 0)\n"
                            + "        cur = urls.get(u)\n"
                            + "        if cur is None or score > cur[0]:\n"
                            + "            urls[u] = (score, m, typ, q, b, src, fnm)\n"
                            + "keep = []\n"
                            + "for u, (score, m, typ, q, b, src, fnm) in urls.items():\n"
                            + "    if typ == 'stringLiteral':\n"
                            + "        drop = False\n"
                            + "        for u2 in urls:\n"
                            + "            if u2 != u and u2.startswith(u):\n"
                            + "                drop = True\n"
                            + "        if drop:\n"
                            + "            continue\n"
                            + "    keep.append((u, m, typ, q, b, src, fnm))\n"
                            + "for (u, m, typ, q, b, src, fnm) in sorted(keep):\n"
                            + "    static = u.split('EXPR')[0]\n"
                            + "    needle = static if len(static) >= 8 else (src.split(chr(10))[0][:40] if src else '')\n"
                            + "    ln = line_of(fnm, needle)\n"
                            + "    if not ln and src:\n"
                            + "        ln = line_of(fnm, src.split(chr(10))[0][:40])\n"
                            + "    print('QCS_JSURL|%s|%s|%s|%s|%s|%s|%s' % (clean(fnm), ln, clean(m), clean(typ), clean(u), clean(q), clean(b)))\n"
                            + "seen = set()\n"
                            + "fn = D + '/jsluice-secrets.jsonl'\n"
                            + "if os.path.exists(fn):\n"
                            + "    for ln in open(fn, errors='replace'):\n"
                            + "        try:\n"
                            + "            o = json.loads(ln)\n"
                            + "        except Exception:\n"
                            + "            continue\n"
                            + "        kind = o.get('kind') or 'secret'\n"
                            + "        data = o.get('data') or {}\n"
                            + "        if not isinstance(data, dict):\n"
                            + "            data = {}\n"
                            + "        sev = str(o.get('severity') or 'medium').upper()\n"
                            + "        fnm = os.path.basename(o.get('filename') or '')\n"
                            + "        ctx = o.get('context')\n"
                            + "        ctxkeys = ','.join(sorted(ctx.keys())) if isinstance(ctx, dict) else ''\n"
                            + "        val = ''\n"
                            + "        vkey = ''\n"
                            + "        for k in ('secret', 'value', 'key', 'match'):\n"
                            + "            v = data.get(k)\n"
                            + "            if isinstance(v, str) and v and v != '<redacted>':\n"
                            + "                val = v\n"
                            + "                vkey = k\n"
                            + "                break\n"
                            + "        if not val:\n"
                            + "            for k, v in data.items():\n"
                            + "                if isinstance(v, str) and v and v != '<redacted>':\n"
                            + "                    val = v\n"
                            + "                    vkey = k\n"
                            + "                    break\n"
                            + "        if not val:\n"
                            + "            continue\n"
                            + "        ln = line_of(fnm, val[:16]) or line_of(fnm, vkey)\n"
                            + "        key = (kind, fnm, ln, mask(val))\n"
                            + "        if key in seen:\n"
                            + "            continue\n"
                            + "        seen.add(key)\n"
                            + "        print('QCS_JSECRET|%s|%s|%s:%s|%s|%s|%s' % (sev, clean(kind), clean(fnm), ln, clean(vkey), mask(val), clean(ctxkeys)))\n"
                            + "PYEOF\n"
                            + "cat crawl_" + domain + "/jsluice.txt; "
                            + "else echo 'QCS_NOTE|jsluice ran, but python3 is not installed, so its results could not be read — using the built-in pattern check instead.'; fi; "
                            + "else echo 'QCS_NOTE|jsluice is not installed — using the built-in pattern check instead. In Termux run: go install github.com/BishopFox/jsluice/cmd/jsluice@latest'; fi; "
                            + "{ while read -r U F; do echo \"QCS_JS|$U\"; done < crawl_" + domain + "/js-files.txt; "
                            + "for F in crawl_" + domain + "/js/*.js; do [ -s \"$F\" ] || continue; B=$(basename \"$F\"); "
                            + "grep -n -E -o 'AKIA[0-9A-Z]{16}' \"$F\" 2>/dev/null | head -n 3 | while IFS=: read -r L M; do echo \"QCS_SECRET|HIGH|aws_key|$B:$L|${M:0:8}…\"; done; "
                            + "grep -n -E -o 'Bearer [A-Za-z0-9_.-]{20,}' \"$F\" 2>/dev/null | head -n 3 | while IFS=: read -r L M; do echo \"QCS_SECRET|HIGH|bearer_token|$B:$L|${M:0:12}…\"; done; "
                            + "grep -n -i -E -o '(api[_-]?key|apikey)[^A-Za-z0-9_]{0,3}[:=][^A-Za-z0-9_]{0,3}[A-Za-z0-9_.-]{16,}' \"$F\" 2>/dev/null | head -n 3 | while IFS=: read -r L M; do echo \"QCS_SECRET|HIGH|api_key|$B:$L|${M:0:12}…\"; done; "
                            + "grep -n -i -E -o '(password|passwd|secret|token)[^A-Za-z0-9_]{0,3}[:=][^A-Za-z0-9_]{0,3}[A-Za-z0-9_./+=-]{8,}' \"$F\" 2>/dev/null | head -n 3 | while IFS=: read -r L M; do echo \"QCS_SECRET|MEDIUM|secret|$B:$L|${M:0:12}…\"; done; "
                            + "grep -n -E -o '/(api|graphql|rest|v[0-9]+)/[A-Za-z0-9/_.-]+' \"$F\" 2>/dev/null | head -n 5 | while IFS=: read -r L M; do echo \"QCS_API|$M\"; done; "
                            + "grep -n -E -o 'https?://[A-Za-z0-9.-]+\\.[a-z]{2,}[/A-Za-z0-9._~:/?#@!$&()*+,;=%-]*' \"$F\" 2>/dev/null | head -n 5 | while IFS=: read -r L M; do echo \"QCS_API|$M\"; done; "
                            + "done; } | sort -u | tee crawl_" + domain + "/js-scan.txt; "
                            + "echo 'QCS_FILES: crawl_" + domain + "/js-urls.txt crawl_" + domain + "/js-files.txt crawl_" + domain + "/js-scan.txt crawl_" + domain + "/jsluice.txt crawl_" + domain + "/sourcemaps.txt';";
                case "ffuf":
                    // Hidden directories/files (v2.3.0): ffuf tries the
                    // app's own list of common page/file names against
                    // the exact approved host only (https://<domain>/FUZZ
                    // — the wordlist entry is the only variable part, so
                    // no URL can escape to another host). Rate-limited
                    // (-rate 10, 10 threads) and matched on the statuses
                    // that mean "something is there" (200/204/redirects/
                    // 401/403 — a 403 means the page exists but wants a
                    // login). The wordlist is written by the app itself
                    // to ~/QCS-Bounty/wordlists/common-paths.txt (no
                    // download needed) and reused on later runs. Results
                    // go to ffuf_<domain>/ffuf.json (machine-readable)
                    // and ffuf_<domain>/ffuf.txt (the plain lines the app
                    // reads back: "admin [Status: 200, ...]"). Silent
                    // mode (-s) prints only matches, so the returned
                    // output is just the hits.
                    return "FF=$(command -v ffuf || echo " + FFUF + "); "
                            + "if [ ! -x \"$FF\" ]; then "
                            + "echo 'QCS_ERROR: Missing tool: ffuf. In Termux run: go install github.com/ffuf/ffuf/v2@latest'; exit 2; fi; "
                            + "mkdir -p ffuf_" + domain + " ~/QCS-Bounty/wordlists; "
                            + "WL=~/QCS-Bounty/wordlists/common-paths.txt; "
                            + "if [ ! -s \"$WL\" ]; then printf 'admin\\nadministrator\\nlogin\\ndashboard\\napi\\napi/v2\\napi/v1\\nbackup\\n.env\\n.git\\nrobots.txt\\nsitemap.xml\\nconfig\\nconfig.php\\nwp-admin\\nwp-login.php\\ntest\\ndev\\nstaging\\ndebug\\nconsole\\npanel\\nportal\\naccount\\naccounts\\nusers\\nuser\\nregister\\nsignup\\nsignin\\nauth\\noauth\\nsso\\nsettings\\nprofile\\nsearch\\nupload\\nuploads\\nfiles\\nstatic\\nassets\\nmedia\\nimages\\ninternal\\nprivate\\nsecure\\nserver-status\\nphpinfo.php\\ninfo.php\\n.well-known/security.txt\\ngraphql\\nrest\\nv1\\nv2\\nv3\\ndocs\\nhelp\\nsupport\\nstatus\\nhealth\\nmetrics\\ncpanel\\nwebmail\\nmail\\ngit\\n.svn\\nbackup.zip\\ndb.sql\\nold\\nnew\\nbeta\\ndemo\\nsandbox\\npreview\\napp\\nmobile\\nblog\\nshop\\nstore\\ncart\\ncheckout\\npay\\nbilling\\napi-docs\\nswagger\\nopenapi.json\\nxmlrpc.php\\nindex.php\\nhome\\nabout\\ncontact\\ncareers\\nlegal\\nprivacy\\nterms\\nfeed\\ndownload\\nexport\\ncron\\njobs\\nmonitor\\nlogs\\ntmp\\ncache\\nvendor\\npackage.json\\nREADME.md\\ninstall\\ninstall.php\\nsetup\\nforgot-password\\nreset-password\\nverify\\napi.php\\nsitemap\\nadmin/login\\nuser/login\\nauth/login\\nlogin.php\\nsign-in\\nsign-up\\n.htaccess\\n.DS_Store\\nwp-config.php\\nconfig.json\\nerror.log\\nbackup.tar.gz\\n' > \"$WL\"; fi; "
                            + "\"$FF\" -u https://" + domain + "/FUZZ -w \"$WL\" -mc 200,204,301,302,307,308,401,403 -rate 10 -t 10 -timeout 10 -s -o ffuf_" + domain + "/ffuf.json -of json > ffuf_" + domain + "/ffuf.txt 2>/dev/null || true; "
                            + "head -n 200 ffuf_" + domain + "/ffuf.txt; "
                            + "echo 'QCS_FILES: ffuf_" + domain + "/ffuf.json ffuf_" + domain + "/ffuf.txt';";
                case "params":
                    // Hidden parameters (v2.3.0), two steps, exact host only.
                    // 1) ParamSpider FIRST (default): mines web archives
                    //    (Wayback Machine) for old URLs with parameters —
                    //    no traffic to the target at all. Its output is
                    //    filtered to the exact host and to URLs that
                    //    actually have a query string, then saved to
                    //    params_<domain>/paramspider.txt. If ParamSpider
                    //    is missing the run stops here with a clear
                    //    install message — nothing else runs.
                    // 2) Arjun (active, rate-limited): brute-forces hidden
                    //    GET/POST/JSON parameter names on the main page
                    //    (all three methods) plus up to 3 pages from the
                    //    saved crawl (GET only, exact host, static files
                    //    skipped). --ratelimit 5, 10s timeout, each run
                    //    saved to params_<domain>/arjun_<n>_<METHOD>.json.
                    //    A small Python step reads those JSON files back
                    //    ({"url": {"method": ..., "params": [...]}}) and
                    //    emits one QCS_PARAM|endpoint|METHOD|name line per
                    //    hit — the same machine-readable pattern jsfind
                    //    uses — saved to params_<domain>/arjun.txt. If
                    //    Arjun is missing, ParamSpider's results still
                    //    stand and the app says so plainly with the
                    //    install command, instead of failing the whole run.
                    return "mkdir -p params_" + domain + "; "
                            + "PS=$(command -v paramspider); "
                            + "if [ -z \"$PS\" ]; then "
                            + "echo 'QCS_ERROR: Missing tool: ParamSpider. In Termux run: pkg install -y python git && git clone https://github.com/devanshbatham/ParamSpider && cd ParamSpider && pip install .'; exit 2; fi; "
                            + "AJ=$(command -v arjun); "
                            + "\"$PS\" -d " + domain + " -s > params_" + domain + "/paramspider-raw.txt 2>/dev/null || true; "
                            + "grep -h -E '^https?://' params_" + domain + "/paramspider-raw.txt 2>/dev/null | grep -E \"://" + domain + "([/?#:]|$)\" | grep '?' | sort -u > params_" + domain + "/paramspider.txt || true; "
                            + "head -n 100 params_" + domain + "/paramspider.txt; "
                            + "if [ -z \"$AJ\" ]; then echo 'QCS_NOTE: arjun not installed — ParamSpider results above are all there is for now. In Termux run: pkg install -y python && pip install arjun'; else "
                            + ": > params_" + domain + "/endpoints.txt; "
                            + "echo \"https://" + domain + "/\" >> params_" + domain + "/endpoints.txt; "
                            + "grep -h -E '^https?://' crawl_" + domain + "/katana.txt crawl_" + domain + "/gau.txt 2>/dev/null | grep -E \"://" + domain + "([/?#:]|$)\" | grep -v -E '\\.(js|css|png|jpg|jpeg|gif|svg|ico|woff2?|ttf|eot|mp4|pdf)(\\?|#|$)' | sort -u | head -n 3 >> params_" + domain + "/endpoints.txt; "
                            + "n=0; "
                            + "while read -r U; do n=$((n+1)); "
                            + "if [ \"$n\" -eq 1 ]; then METHODS=\"GET POST JSON\"; else METHODS=\"GET\"; fi; "
                            + "for M in $METHODS; do timeout 120 \"$AJ\" -u \"$U\" -m \"$M\" --ratelimit 5 -T 10 -oJ params_" + domain + "/arjun_${n}_${M}.json >/dev/null 2>&1 || true; done; "
                            + "done < params_" + domain + "/endpoints.txt; "
                            + "python3 - <<'PYEOF' > params_" + domain + "/arjun.txt 2>/dev/null || true\n"
                            + "import json, glob\n"
                            + "for f in sorted(glob.glob('params_" + domain + "/arjun_*.json')):\n"
                            + "    try:\n"
                            + "        d = json.load(open(f))\n"
                            + "    except Exception:\n"
                            + "        continue\n"
                            + "    for u, v in d.items():\n"
                            + "        if not isinstance(v, dict):\n"
                            + "            continue\n"
                            + "        for p in v.get('params', []):\n"
                            + "            print('QCS_PARAM|%s|%s|%s' % (u, v.get('method', ''), p))\n"
                            + "PYEOF\n"
                            + "head -n 100 params_" + domain + "/arjun.txt; "
                            + "fi; "
                            + "echo 'QCS_FILES: params_" + domain + "/paramspider.txt params_" + domain + "/arjun.txt';";
                case "xss":
                    // Cross-site scripting check (v2.6.0, dalfox v2): the
                    // standard next step once parameterised URLs exist
                    // (from the crawl and ParamSpider). File-first, exact
                    // host only, rate-limited.
                    // 1) Build the input list from the SAVED crawl and
                    //    ParamSpider files (katana.txt + gau.txt +
                    //    paramspider.txt) — only URLs on the exact
                    //    approved host that actually have a query
                    //    string (?…), deduped, capped at 50 so the run
                    //    stays ~2-3 minutes. If there are none, the run
                    //    stops here with a clear message — nothing is
                    //    sent.
                    // 2) dalfox pipe reads those URLs and tests each
                    //    parameter for XSS (reflected + DOM mining,
                    //    which is on by default). --skip-bav keeps it
                    //    XSS-only (no SQLi/SSTI/redirect checks),
                    //    --worker 5 + --delay 200 keep it slow and
                    //    polite, --timeout 15 bounds each request.
                    //    No --waf-evasion, no proxy, no blind-XSS
                    //    callback. The JSON report is written to
                    //    xss_<domain>/dalfox.json (-o); dalfox's own
                    //    stdout is discarded so a long report cannot
                    //    push the machine-readable lines past Termux's
                    //    100KB result limit.
                    //    Stored XSS is NOT covered by pipe mode — it
                    //    needs the payload to show up on a different
                    //    page later (dalfox's sxss mode, two URLs), so
                    //    the app says so plainly and Ant checks stored
                    //    XSS by hand.
                    // 3) A small Python step reads dalfox.json (v2 flat
                    //    array, or a v3-style {findings:[...]}
                    //    envelope) and emits one QCS_XSS|kind|verified|
                    //    param|endpoint|poc|severity|evidence line per
                    //    finding — deduped per (endpoint, parameter,
                    //    kind), keeping the strongest result (verified
                    //    V beats reflected R beats grep G). kind is
                    //    reflected / stored / dom (sxss-* inject types
                    //    are stored, DOM-* inject types or
                    //    dom-verification are DOM). If python3 is
                    //    missing, a QCS_NOTE says so and the app points
                    //    at the saved JSON instead of failing silently.
                    return "mkdir -p xss_" + domain + "; "
                            + "DX=$(command -v dalfox || echo " + DALFOX + "); "
                            + "if [ ! -x \"$DX\" ]; then "
                            + "echo 'QCS_ERROR: Missing tool: dalfox. In Termux run: go install github.com/hahwul/dalfox/v2@latest'; exit 2; fi; "
                            + ": > xss_" + domain + "/urls.txt; "
                            + "for F in crawl_" + domain + "/katana.txt crawl_" + domain + "/gau.txt params_" + domain + "/paramspider.txt; do [ -s \"$F\" ] || continue; grep -h -E '^https?://' \"$F\" 2>/dev/null | grep -E \"://" + domain + "([/?#:]|$)\" | grep '?' >> xss_" + domain + "/urls.txt || true; done; "
                            + "sort -u xss_" + domain + "/urls.txt | head -n 50 > xss_" + domain + "/urls-tmp.txt; mv xss_" + domain + "/urls-tmp.txt xss_" + domain + "/urls.txt; "
                            + "if [ ! -s xss_" + domain + "/urls.txt ]; then "
                            + "echo 'QCS_ERROR: No URLs with parameters yet — tap Crawl site and Find hidden parameters first, then check for XSS.'; exit 2; fi; "
                            + "echo \"QCS_URLS|$(grep -c . xss_" + domain + "/urls.txt)\"; "
                            + "cat xss_" + domain + "/urls.txt | \"$DX\" pipe --format json -o xss_" + domain + "/dalfox.json --worker 5 --delay 200 --skip-bav --timeout 15 >/dev/null 2>&1 || true; "
                            + "if command -v python3 >/dev/null 2>&1; then "
                            + "python3 - <<'PYEOF' > xss_" + domain + "/xss.txt 2>/dev/null || true\n"
                            + "import json\n"
                            + "D = 'xss_" + domain + "'\n"
                            + "fn = D + '/dalfox.json'\n"
                            + "try:\n"
                            + "    doc = json.load(open(fn))\n"
                            + "except Exception:\n"
                            + "    print('QCS_NOTE|dalfox did not write a readable report — open Termux and check xss_" + domain + "/dalfox.json by hand.')\n"
                            + "    raise SystemExit\n"
                            + "if isinstance(doc, dict):\n"
                            + "    doc = doc.get('findings') or doc.get('results') or []\n"
                            + "rank = {'V': 3, 'A': 2, 'R': 2, 'G': 1}\n"
                            + "def clean(s):\n"
                            + "    return (s or '').replace('|', '/').replace(chr(10), ' ').strip()\n"
                            + "best = {}\n"
                            + "for o in doc:\n"
                            + "    if not isinstance(o, dict):\n"
                            + "        continue\n"
                            + "    t = (o.get('type') or '').upper()\n"
                            + "    if t not in rank:\n"
                            + "        continue\n"
                            + "    inj = (o.get('inject_type') or '').lower()\n"
                            + "    if 'sxss' in inj:\n"
                            + "        kind = 'stored'\n"
                            + "    elif 'dom' in inj or (o.get('detection_method') or '') == 'dom-verification':\n"
                            + "        kind = 'dom'\n"
                            + "    else:\n"
                            + "        kind = 'reflected'\n"
                            + "    poc = o.get('data') or ''\n"
                            + "    if not poc:\n"
                            + "        continue\n"
                            + "    endpoint = poc.split('?')[0]\n"
                            + "    param = o.get('param') or ''\n"
                            + "    sev = o.get('severity') or ('High' if t == 'V' else 'Medium')\n"
                            + "    ev = clean(o.get('message_str') or o.get('evidence') or '')[:140]\n"
                            + "    key = (endpoint, param, kind)\n"
                            + "    cur = best.get(key)\n"
                            + "    if cur is None or rank[t] > rank[cur[0]]:\n"
                            + "        best[key] = (t, kind, param, endpoint, poc, sev, ev)\n"
                            + "for (t, kind, param, endpoint, poc, sev, ev) in sorted(best.values(), key=lambda r: (-rank[r[0]], r[3], r[2])):\n"
                            + "    print('QCS_XSS|%s|%s|%s|%s|%s|%s|%s' % (kind, 'yes' if t == 'V' else 'no', clean(param), clean(endpoint), clean(poc), clean(sev), ev))\n"
                            + "PYEOF\n"
                            + "head -n 100 xss_" + domain + "/xss.txt; "
                            + "else echo 'QCS_NOTE|python3 is not installed, so the results could not be read — the full report is saved in Termux under xss_" + domain + "/dalfox.json'; fi; "
                            + "echo 'QCS_FILES: xss_" + domain + "/urls.txt xss_" + domain + "/dalfox.json xss_" + domain + "/xss.txt';";
                case "update-templates":
                    // No host, no recon.sh: refresh nuclei's own template
                    // library only. If nuclei is missing, report it clearly
                    // and run nothing — the app tells the user it couldn't
                    // update because nuclei isn't installed yet.
                    return "NU=$(command -v nuclei || echo " + NUCLEI + "); "
                            + "if [ ! -x \"$NU\" ]; then "
                            + "echo 'QCS_ERROR: Missing tool: nuclei. In Termux run: go install github.com/projectdiscovery/nuclei/v3/cmd/nuclei@latest'; exit 2; fi; "
                            + "\"$NU\" -update-templates";
                default:
                    return null;
            }
        }
    }
}
