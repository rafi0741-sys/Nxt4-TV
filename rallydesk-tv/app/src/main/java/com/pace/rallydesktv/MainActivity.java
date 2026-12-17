package com.pace.rallydesktv;

import android.annotation.SuppressLint;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.text.InputType;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.webkit.RenderProcessGoneDetail;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceError;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.TextView;
import android.widget.Toast;

/**
 * RallyDesk TV — shows the RallyDesk TV board full screen on an Android TV stick.
 *
 *  - Always full screen, screen never sleeps.
 *  - If the board can't be reached it retries every 10 seconds by itself.
 *  - BACK (or MENU) opens the menu: Reload / Local server / Online / Other address /
 *    Start with TV on-off / Exit.
 *  - Plain http is allowed, so the local server (http://192.168.68.50/) works.
 */
public class MainActivity extends Activity {

    static final String APP_VERSION = "v1.0";
    static final String PREFS = "rallydesk_tv";
    static final String KEY_URL = "url";
    static final String KEY_BOOT = "start_with_tv";
    static final String KEY_ASKED_OVERLAY = "asked_overlay";

    static final String LOCAL_URL = "http://192.168.68.50/?tv=1&event=live";
    static final String ONLINE_URL = "https://rdc-pickleball.rafi0741.workers.dev/?tv=1&event=live";
    static final long RETRY_MS = 10_000;

    // The web board shows "Tap anywhere for full screen" in browsers; the app is already full screen.
    static final String HIDE_FS_HINT_JS =
            "(function(){try{if(document.getElementById('rdTvAppCss'))return;"
                    + "var s=document.createElement('style');s.id='rdTvAppCss';"
                    + "s.textContent='#tvFsHint{display:none!important}';"
                    + "(document.head||document.documentElement).appendChild(s);}catch(e){}})();";

    private final Handler handler = new Handler(Looper.getMainLooper());
    private SharedPreferences prefs;
    private FrameLayout root;
    private WebView web;
    private TextView status;
    private boolean failed = false;
    private AlertDialog menu;

    private final Runnable retry = new Runnable() {
        @Override public void run() {
            if (failed && !isFinishing()) loadBoard();
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        prefs = getSharedPreferences(PREFS, MODE_PRIVATE);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON
                | WindowManager.LayoutParams.FLAG_FULLSCREEN);

        root = new FrameLayout(this);
        root.setBackgroundColor(Color.rgb(20, 36, 58));
        setContentView(root);

        status = new TextView(this);
        status.setTextColor(Color.rgb(205, 242, 60));
        status.setBackgroundColor(Color.rgb(20, 36, 58));
        status.setGravity(Gravity.CENTER);
        status.setTextSize(TypedValue.COMPLEX_UNIT_SP, 26);
        status.setPadding(48, 48, 48, 48);

        createWebView();
        root.addView(status, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        showStatus("RallyDesk TV " + APP_VERSION + "\n\nConnecting to\n" + currentUrl());

        goFullScreen();
        loadBoard();
        maybeAskOverlayPermission();
    }

    @SuppressLint("SetJavaScriptEnabled")
    private void createWebView() {
        web = new WebView(this);
        web.setBackgroundColor(Color.rgb(20, 36, 58));
        WebSettings s = web.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setDatabaseEnabled(true);
        s.setMediaPlaybackRequiresUserGesture(false);
        s.setLoadWithOverviewMode(true);
        s.setUseWideViewPort(true);
        s.setTextZoom(100);
        s.setMixedContentMode(WebSettings.MIXED_CONTENT_ALWAYS_ALLOW);
        s.setUserAgentString(s.getUserAgentString() + " RallyDeskTV/" + APP_VERSION);

        web.setWebChromeClient(new WebChromeClient());
        web.setWebViewClient(new WebViewClient() {
            @Override
            public void onPageFinished(WebView view, String url) {
                if (!failed && url != null && !url.startsWith("about:")) {
                    view.evaluateJavascript(HIDE_FS_HINT_JS, null);
                    hideStatus();
                }
            }

            @Override
            public void onReceivedError(WebView view, WebResourceRequest req, WebResourceError err) {
                if (req.isForMainFrame()) {
                    onLoadFailed(String.valueOf(err.getDescription()));
                }
            }

            @SuppressWarnings("deprecation")
            @Override
            public void onReceivedError(WebView view, int code, String desc, String failingUrl) {
                // Only called on Android 5.x; newer versions use the method above.
                onLoadFailed(desc);
            }

            @Override
            public void onReceivedHttpError(WebView view, WebResourceRequest req, WebResourceResponse res) {
                if (req.isForMainFrame() && res.getStatusCode() >= 500) {
                    onLoadFailed("Server error " + res.getStatusCode());
                }
            }

            @Override
            public boolean onRenderProcessGone(WebView view, RenderProcessGoneDetail detail) {
                // The page crashed: throw this WebView away and start a fresh one.
                root.removeView(web);
                web.destroy();
                createWebView();
                status.bringToFront();
                onLoadFailed("Board restarted");
                return true;
            }
        });
        root.addView(web, 0, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
    }

    String currentUrl() {
        return prefs.getString(KEY_URL, LOCAL_URL);
    }

    private void loadBoard() {
        handler.removeCallbacks(retry);
        failed = false;
        web.loadUrl(currentUrl());
    }

    private void onLoadFailed(String why) {
        failed = true;
        web.stopLoading();
        showStatus("RallyDesk TV " + APP_VERSION + "\n\nCan't reach the board\n" + currentUrl()
                + "\n(" + why + ")\n\nTrying again every 10 seconds…\nBACK = menu");
        handler.removeCallbacks(retry);
        handler.postDelayed(retry, RETRY_MS);
    }

    private void showStatus(String text) {
        status.setText(text);
        status.setVisibility(View.VISIBLE);
        status.bringToFront();
    }

    private void hideStatus() {
        status.setVisibility(View.GONE);
    }

    // ---------- full screen ----------

    @SuppressWarnings("deprecation")
    private void goFullScreen() {
        getWindow().getDecorView().setSystemUiVisibility(
                View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
                        | View.SYSTEM_UI_FLAG_FULLSCREEN
                        | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                        | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                        | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
                        | View.SYSTEM_UI_FLAG_LAYOUT_STABLE);
    }

    @Override
    public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        if (hasFocus) goFullScreen();
    }

    @Override
    protected void onResume() {
        super.onResume();
        goFullScreen();
        web.onResume();
    }

    @Override
    protected void onPause() {
        web.onPause();
        super.onPause();
    }

    @Override
    protected void onDestroy() {
        handler.removeCallbacksAndMessages(null);
        if (web != null) web.destroy();
        super.onDestroy();
    }

    // ---------- menu (BACK / MENU) ----------

    @SuppressWarnings("deprecation")
    @Override
    public void onBackPressed() {
        showMenu();
    }

    @Override
    public boolean onKeyDown(int keyCode, KeyEvent event) {
        if (keyCode == KeyEvent.KEYCODE_MENU) {
            showMenu();
            return true;
        }
        return super.onKeyDown(keyCode, event);
    }

    @SuppressWarnings("deprecation")
    private AlertDialog.Builder dialog() {
        return new AlertDialog.Builder(this, AlertDialog.THEME_DEVICE_DEFAULT_DARK);
    }

    private void showMenu() {
        if (menu != null && menu.isShowing()) return;
        final String url = currentUrl();
        final boolean boot = prefs.getBoolean(KEY_BOOT, true);
        String[] items = {
                "↻  Reload",
                (url.equals(LOCAL_URL) ? "✓  " : "     ") + "Local server (192.168.68.50)",
                (url.equals(ONLINE_URL) ? "✓  " : "     ") + "Online (Cloudflare)",
                ((!url.equals(LOCAL_URL) && !url.equals(ONLINE_URL)) ? "✓  " : "     ") + "Other address…",
                "Start with TV: " + (boot ? "ON" : "OFF"),
                "Exit"
        };
        menu = dialog()
                .setTitle("RallyDesk TV " + APP_VERSION)
                .setItems(items, (d, which) -> {
                    switch (which) {
                        case 0: loadBoard(); break;
                        case 1: setUrl(LOCAL_URL); break;
                        case 2: setUrl(ONLINE_URL); break;
                        case 3: askAddress(); break;
                        case 4: toggleBoot(); break;
                        case 5: exitApp(); break;
                    }
                })
                .setNegativeButton("Close", null)
                .create();
        menu.show();
    }

    private void setUrl(String url) {
        prefs.edit().putString(KEY_URL, url).apply();
        showStatus("RallyDesk TV " + APP_VERSION + "\n\nConnecting to\n" + url);
        loadBoard();
    }

    private void askAddress() {
        final EditText input = new EditText(this);
        input.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
        input.setSingleLine(true);
        input.setText(currentUrl());
        input.setSelectAllOnFocus(true);
        dialog()
                .setTitle("Board address")
                .setMessage("Example: http://192.168.68.50/?tv=1&event=live")
                .setView(input)
                .setPositiveButton("Open", (d, w) -> {
                    String u = input.getText().toString().trim();
                    if (u.isEmpty()) return;
                    if (!u.matches("(?i)^https?://.*")) u = "http://" + u;
                    setUrl(u);
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void toggleBoot() {
        boolean on = !prefs.getBoolean(KEY_BOOT, true);
        prefs.edit().putBoolean(KEY_BOOT, on).apply();
        Toast.makeText(this, "Start with TV: " + (on ? "ON" : "OFF"), Toast.LENGTH_SHORT).show();
        if (on) askOverlayPermission(true);
    }

    private void exitApp() {
        if (Build.VERSION.SDK_INT >= 21) finishAndRemoveTask(); else finish();
    }

    // ---------- start with TV (Android 10+ needs "Display over other apps") ----------

    private boolean needsOverlayPermission() {
        return Build.VERSION.SDK_INT >= 29 && !Settings.canDrawOverlays(this);
    }

    private void maybeAskOverlayPermission() {
        if (!prefs.getBoolean(KEY_BOOT, true)) return;
        if (prefs.getBoolean(KEY_ASKED_OVERLAY, false)) return;
        prefs.edit().putBoolean(KEY_ASKED_OVERLAY, true).apply();
        askOverlayPermission(false);
    }

    private void askOverlayPermission(boolean fromMenu) {
        if (!needsOverlayPermission()) return;
        dialog()
                .setTitle("Start with TV")
                .setMessage("To open RallyDesk TV by itself when the TV turns on, allow "
                        + "\"Display over other apps\" for RallyDesk TV on the next screen.")
                .setPositiveButton("Open settings", (d, w) -> openOverlaySettings())
                .setNegativeButton(fromMenu ? "Later" : "Skip", null)
                .show();
    }

    private void openOverlaySettings() {
        try {
            startActivity(new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                    Uri.parse("package:" + getPackageName())));
        } catch (ActivityNotFoundException e) {
            try {
                startActivity(new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION));
            } catch (ActivityNotFoundException e2) {
                Toast.makeText(this, "This TV has no such setting screen. "
                        + "Start with TV may need it turned on from a computer (adb).", Toast.LENGTH_LONG).show();
            }
        }
    }
}
