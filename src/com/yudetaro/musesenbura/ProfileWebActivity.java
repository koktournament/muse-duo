package com.yudetaro.musesenbura;

import android.app.Activity;
import android.app.DownloadManager;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.SharedPreferences;
import android.content.Intent;
import android.graphics.Color;
import android.net.Uri;
import android.content.pm.PackageManager;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.webkit.CookieManager;
import android.webkit.JavascriptInterface;
import android.webkit.URLUtil;
import android.webkit.ValueCallback;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceRequest;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

public abstract class ProfileWebActivity extends Activity {
    protected abstract String dataDirSuffix();
    protected abstract boolean isHon();
    protected abstract Class<?> otherActivityClass();

    private WebView webView;
    private ProgressBar progressBar;
    private ValueCallback<Uri[]> fileCallback;
    private volatile boolean resumed = false;
    private volatile boolean approvalWaiting = false;
    private static final String APPROVAL_CHANNEL = "duo_approval";

    // Duo v1.4: watch the open conversation for an approval card (an
    // approve/deny button pair). The agent is blocked while a card is up
    // and cannot tell anyone, so the app reports it to native code, which
    // posts a notification when this tab is not the one on screen.
    private static final String APPROVAL_WATCH_JS =
        "(function(){"
        + "if(window.__duoApprovalWatch)return;"
        + "if(!/(^|\\.)muse\\.ai$/.test(location.hostname))return;"
        + "window.__duoApprovalWatch=true;"
        + "var waiting=false;"
        + "var okRe=/^(承認|許可|Approve|Allow)/;"
        + "var noRe=/^(却下|拒否|Deny|Decline|Reject)/;"
        + "function vis(el){return el.getClientRects().length>0;}"
        + "function check(){"
        + "var ok=false,no=false;"
        + "var btns=document.querySelectorAll('button,[role=button]');"
        + "for(var i=0;i<btns.length;i++){var b=btns[i];if(!vis(b))continue;"
        + "var t=(b.innerText||b.textContent||'').trim();"
        + "if(okRe.test(t))ok=true;"
        + "if(noRe.test(t))no=true;"
        + "}"
        + "var now=ok&&no;"
        + "if(now&&!waiting){waiting=true;try{DuoBridge.onApprovalWaiting();}catch(e){}}"
        + "if(!now&&waiting){waiting=false;try{DuoBridge.onApprovalCleared();}catch(e){}}"
        + "}"
        + "new MutationObserver(function(){check();}).observe(document.body,{childList:true,subtree:true});"
        + "setInterval(check,5000);check();"
        + "})();";
    private static final int FILE_CHOOSER_REQ = 1001;
    private static final String HOME_URL = "https://muse.ai/";
    // Chrome mobile UA without the WebView markers ("; wv", "Version/4.0")
    // that trigger Google's disallowed_useragent block.
    private static final String CHROME_UA =
        "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.6478.122 Mobile Safari/537.36";

    // Capture-phase keydown hook: plain Enter in a textarea / rich-text
    // editor becomes a newline before the page's own handler can treat it
    // as "send". Uses the native value setter + input event so React
    // controlled textareas stay in sync.
    private static final String ENTER_NEWLINE_JS =
        "(function(){"
        + "if(window.__duoEnterNewline)return;"
        + "if(!/(^|\\.)muse\\.ai$/.test(location.hostname))return;"
        + "window.__duoEnterNewline=true;"
        + "document.addEventListener('keydown',function(e){"
        + "if(e.key!=='Enter'&&e.keyCode!==13)return;"
        + "if(e.shiftKey||e.ctrlKey||e.metaKey||e.altKey)return;"
        + "if(e.isComposing||e.keyCode===229)return;"
        + "var el=e.target;if(!el)return;"
        + "if(el.tagName==='TEXTAREA'){"
        + "e.preventDefault();e.stopPropagation();e.stopImmediatePropagation();"
        + "var s=el.selectionStart,t=el.selectionEnd,v=el.value;"
        + "var nv=v.substring(0,s)+'\\n'+v.substring(t);"
        + "var d=Object.getOwnPropertyDescriptor(window.HTMLTextAreaElement.prototype,'value');"
        + "if(d&&d.set){d.set.call(el,nv);}else{el.value=nv;}"
        + "el.dispatchEvent(new Event('input',{bubbles:true}));"
        + "try{el.setSelectionRange(s+1,s+1);}catch(err){}"
        + "}else if(el.isContentEditable){"
        + "e.preventDefault();e.stopPropagation();e.stopImmediatePropagation();"
        + "document.execCommand('insertText',false,'\\n');"
        + "}"
        + "},true);"
        + "})();";

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        // Must be called before any WebView is created in this process.
        // Each profile activity runs in its own process (:hon / :sub),
        // so each gets a fully separate cookie / storage directory.
        try { WebView.setDataDirectorySuffix(dataDirSuffix()); } catch (Exception ignored) {}
        super.onCreate(savedInstanceState);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Color.WHITE);

        // --- Tab bar ---
        LinearLayout tabs = new LinearLayout(this);
        tabs.setOrientation(LinearLayout.HORIZONTAL);
        tabs.setBackgroundColor(Color.rgb(31, 31, 46));
        tabs.setLayoutParams(new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, dp(52)));

        tabs.addView(makeTab("Main", isHon(), v -> {
            if (!isHon()) switchProfile();
        }));
        tabs.addView(makeTab("Sub", !isHon(), v -> {
            if (isHon()) switchProfile();
        }));
        root.addView(tabs);

        progressBar = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        progressBar.setMax(100);
        progressBar.setLayoutParams(new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, dp(3)));
        root.addView(progressBar);

        webView = new WebView(this);
        webView.setLayoutParams(new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        root.addView(webView);

        setContentView(root);
        if (Build.VERSION.SDK_INT >= 33
                && checkSelfPermission("android.permission.POST_NOTIFICATIONS") != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{"android.permission.POST_NOTIFICATIONS"}, 1002);
        }
        setupWebView();
        if (savedInstanceState == null) {
            // Duo v1.3: reopen the page this tab was last on, so switching
            // tabs (or restarting the app) returns to the same conversation
            // instead of the home screen.
            String last = getPreferences().getString("last_url", null);
            webView.loadUrl(last != null && last.startsWith("https://muse.ai") ? last : HOME_URL);
        } else {
            webView.restoreState(savedInstanceState);
        }
    }

    private TextView makeTab(String label, boolean active, View.OnClickListener onClick) {
        TextView t = new TextView(this);
        t.setText(label);
        t.setGravity(Gravity.CENTER);
        t.setTextSize(16);
        t.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f));
        if (active) {
            t.setBackgroundColor(Color.rgb(217, 119, 87));
            t.setTextColor(Color.WHITE);
        } else {
            t.setBackgroundColor(Color.rgb(31, 31, 46));
            t.setTextColor(Color.rgb(200, 200, 210));
        }
        t.setOnClickListener(onClick);
        return t;
    }

    private boolean isInternalHost(String host) {
        if (host == null) return false;
        return host.equals("muse.ai") || host.endsWith(".muse.ai")
            || host.equals("accounts.google.com")
            || host.equals("appleid.apple.com")
            || host.equals("facebook.com") || host.endsWith(".facebook.com")
            || host.equals("meta.com") || host.endsWith(".meta.com");
    }

    private SharedPreferences getPreferences() {
        // One prefs file per profile; each activity lives in its own
        // process and only ever touches its own file.
        return getSharedPreferences("duo_" + dataDirSuffix(), Context.MODE_PRIVATE);
    }

    private void saveLastUrl() {
        try {
            String u = webView != null ? webView.getUrl() : null;
            if (u != null) getPreferences().edit().putString("last_url", u).apply();
        } catch (Exception ignored) {}
    }

    private void switchProfile() {
        saveLastUrl();
        Intent i = new Intent(this, otherActivityClass());
        // Duo v1.3: bring the other tab forward without finishing this one,
        // so its WebView (page, scroll, history) stays alive as it was.
        i.addFlags(Intent.FLAG_ACTIVITY_REORDER_TO_FRONT);
        startActivity(i);
        overridePendingTransition(0, 0);
    }

    private int approvalNotificationId() { return isHon() ? 4101 : 4102; }

    private void postApprovalNotification() {
        try {
            NotificationManager nm = (NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE);
            if (Build.VERSION.SDK_INT >= 26) {
                nm.createNotificationChannel(new NotificationChannel(
                    APPROVAL_CHANNEL, "Approval waiting", NotificationManager.IMPORTANCE_HIGH));
            }
            Intent i = new Intent(this, getClass());
            i.addFlags(Intent.FLAG_ACTIVITY_REORDER_TO_FRONT);
            PendingIntent pi = PendingIntent.getActivity(this, approvalNotificationId(), i,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
            String tab = isHon() ? "Main" : "Sub";
            Notification.Builder b = Build.VERSION.SDK_INT >= 26
                ? new Notification.Builder(this, APPROVAL_CHANNEL)
                : new Notification.Builder(this);
            Notification n = b
                .setSmallIcon(android.R.drawable.ic_dialog_alert)
                .setContentTitle("Approval waiting in the " + tab + " tab")
                .setContentText("Muse is waiting for your approval.")
                .setContentIntent(pi)
                .setAutoCancel(true)
                .build();
            nm.notify(approvalNotificationId(), n);
        } catch (Exception ignored) {}
    }

    private void clearApprovalNotification() {
        try {
            NotificationManager nm = (NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE);
            nm.cancel(approvalNotificationId());
        } catch (Exception ignored) {}
    }

    private class DuoBridge {
        @JavascriptInterface
        public void onApprovalWaiting() {
            // Only trust calls from muse.ai pages.
            runOnUiThread(() -> {
                try {
                    String u = webView != null ? webView.getUrl() : null;
                    String host = u != null ? Uri.parse(u).getHost() : null;
                    if (host == null || !(host.equals("muse.ai") || host.endsWith(".muse.ai"))) return;
                } catch (Exception e) { return; }
                approvalWaiting = true;
                if (!resumed) postApprovalNotification();
            });
        }
        @JavascriptInterface
        public void onApprovalCleared() {
            approvalWaiting = false;
            clearApprovalNotification();
        }
    }

    private void setupWebView() {
        WebSettings s = webView.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setDatabaseEnabled(true);
        s.setAllowFileAccess(true);
        s.setAllowContentAccess(true);
        s.setLoadsImagesAutomatically(true);
        s.setMediaPlaybackRequiresUserGesture(false);
        s.setUseWideViewPort(true);
        s.setLoadWithOverviewMode(true);
        s.setSupportZoom(true);
        s.setBuiltInZoomControls(true);
        s.setDisplayZoomControls(false);
        s.setCacheMode(WebSettings.LOAD_DEFAULT);
        s.setUserAgentString(CHROME_UA);
        s.setJavaScriptCanOpenWindowsAutomatically(true);
        s.setSupportMultipleWindows(true);

        webView.addJavascriptInterface(new DuoBridge(), "DuoBridge");
        CookieManager cm = CookieManager.getInstance();
        cm.setAcceptCookie(true);
        cm.setAcceptThirdPartyCookies(webView, true);

        webView.setWebViewClient(new WebViewClient() {
            @Override
            public void onPageFinished(WebView view, String url) {
                saveLastUrl();
                // Duo v1.1: on muse.ai, make Enter insert a newline instead of
                // sending (mobile keyboards have no Shift+Enter). Sending is
                // done with the on-screen send button. IME composition Enter
                // is left untouched.
                try {
                    String host = Uri.parse(url).getHost();
                    if (host != null && (host.equals("muse.ai") || host.endsWith(".muse.ai"))) {
                        view.evaluateJavascript(ENTER_NEWLINE_JS, null);
                        view.evaluateJavascript(APPROVAL_WATCH_JS, null);
                    }
                } catch (Exception ignored) {}
            }
            @Override
            public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest req) {
                Uri uri = req.getUrl();
                String scheme = uri.getScheme();
                if ("https".equals(scheme) || "http".equals(scheme)) {
                    // Duo v1.2: external sites open in the default browser so
                    // Muse stays put in the app. Sign-in related hosts and
                    // subframe loads stay inside the WebView.
                    if (req.isForMainFrame() && !isInternalHost(uri.getHost())) {
                        try {
                            startActivity(new Intent(Intent.ACTION_VIEW, uri));
                        } catch (Exception ignored) {
                            return false;
                        }
                        return true;
                    }
                    return false;
                }
                try {
                    startActivity(new Intent(Intent.ACTION_VIEW, uri));
                } catch (Exception ignored) {}
                return true;
            }
        });
        webView.setWebChromeClient(new WebChromeClient() {
            @Override
            public void onProgressChanged(WebView view, int p) {
                progressBar.setProgress(p);
                progressBar.setVisibility(p >= 100 ? View.GONE : View.VISIBLE);
            }
            @Override
            public boolean onShowFileChooser(WebView view, ValueCallback<Uri[]> callback,
                                             FileChooserParams params) {
                if (fileCallback != null) fileCallback.onReceiveValue(null);
                fileCallback = callback;
                try {
                    Intent i = params.createIntent();
                    startActivityForResult(i, FILE_CHOOSER_REQ);
                } catch (Exception e) {
                    Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
                    i.addCategory(Intent.CATEGORY_OPENABLE);
                    i.setType("*/*");
                    try { startActivityForResult(i, FILE_CHOOSER_REQ); }
                    catch (Exception e2) { fileCallback = null; return false; }
                }
                return true;
            }
            @Override
            public boolean onCreateWindow(WebView view, boolean isDialog, boolean isUserGesture, android.os.Message resultMsg) {
                // OAuth popups etc.: load in the same WebView instead of a new window
                WebView hit = new WebView(view.getContext());
                hit.setWebViewClient(new WebViewClient() {
                    @Override
                    public boolean shouldOverrideUrlLoading(WebView v, WebResourceRequest req) {
                        webView.loadUrl(req.getUrl().toString());
                        return true;
                    }
                });
                WebView.WebViewTransport transport = (WebView.WebViewTransport) resultMsg.obj;
                transport.setWebView(hit);
                resultMsg.sendToTarget();
                return true;
            }
        });
        webView.setDownloadListener((url, ua, cd, mime, len) -> {
            // Duo v1.2: download inside the app via DownloadManager, with the
            // WebView's cookies so signed-in file downloads work.
            try {
                String name = URLUtil.guessFileName(url, cd, mime);
                DownloadManager.Request r = new DownloadManager.Request(Uri.parse(url));
                String cookie = CookieManager.getInstance().getCookie(url);
                if (cookie != null) r.addRequestHeader("Cookie", cookie);
                if (ua != null) r.addRequestHeader("User-Agent", ua);
                r.setMimeType(mime);
                r.setTitle(name);
                r.setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED);
                r.setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, name);
                DownloadManager dm = (DownloadManager) getSystemService(Context.DOWNLOAD_SERVICE);
                dm.enqueue(r);
                Toast.makeText(this, "ダウンロード開始: " + name, Toast.LENGTH_SHORT).show();
            } catch (Exception e) {
                try { startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url))); }
                catch (Exception ignored) {}
            }
        });
    }

    @Override
    protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (req == FILE_CHOOSER_REQ && fileCallback != null) {
            Uri[] result = null;
            if (res == RESULT_OK && data != null) {
                if (data.getClipData() != null) {
                    int n = data.getClipData().getItemCount();
                    result = new Uri[n];
                    for (int i = 0; i < n; i++) result[i] = data.getClipData().getItemAt(i).getUri();
                } else if (data.getData() != null) {
                    result = new Uri[]{ data.getData() };
                }
            }
            fileCallback.onReceiveValue(result);
            fileCallback = null;
        }
    }

    @Override
    public void onBackPressed() {
        if (webView != null && webView.canGoBack()) webView.goBack();
        else super.onBackPressed();
    }

    @Override
    protected void onSaveInstanceState(Bundle out) {
        super.onSaveInstanceState(out);
        if (webView != null) webView.saveState(out);
    }

    @Override
    protected void onPause() {
        resumed = false;
        saveLastUrl();
        super.onPause();
        CookieManager.getInstance().flush();
        // Duo v1.4: deliberately do not pause the WebView. Its JS must stay
        // alive in the background tab so the approval watcher can fire.
    }

    @Override
    protected void onResume() {
        super.onResume();
        resumed = true;
        clearApprovalNotification();
        if (webView != null) webView.onResume();
    }

    @Override
    protected void onDestroy() {
        if (webView != null) { webView.destroy(); webView = null; }
        super.onDestroy();
    }

    private int dp(int v) { return (int) (v * getResources().getDisplayMetrics().density + 0.5f); }
}
