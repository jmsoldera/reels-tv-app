package com.reelstv.app;

import android.app.Activity;
import android.graphics.Color;
import android.net.Uri;
import android.os.Bundle;
import android.os.SystemClock;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.webkit.CookieManager;
import android.webkit.JavascriptInterface;
import android.webkit.PermissionRequest;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.FrameLayout;
import android.widget.Toast;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public class MainActivity extends Activity {

    private static final String APP_URL = "https://jmsoldera.github.io/reels-tv-site/";

    private static final String[] AD_HOST_KEYWORDS = {
            "popads", "popcash", "propellerads", "adsterra", "exoclick",
            "onclickperformance", "hilltopads", "juicyads", "trafficjunky",
            "doubleclick", "googlesyndication", "adservice", "taboola",
            "outbrain", "revcontent", "mgid", "histats", "amung",
            "waust.at", "dtscout", "dtscdn", "mrktmtrcs", "crwdcntrl", "vipcanais"
    };

    private static final String VIP_BLOCK_STYLE =
            "<style id=\"reels-vip-blocker\">" +
            "#vipModal,.vip-modal-overlay,.vip-modal-content,#vipRecoveryHud,#embedBtn,#embedModal{" +
            "display:none!important;visibility:hidden!important;opacity:0!important;" +
            "pointer-events:none!important;width:0!important;height:0!important;z-index:-9999!important;" +
            "}" +
            "</style>";

    private static final String VIP_BLOCK_SCRIPT =
            "<script>" +
            "(function(){" +
            "  function killVip(){" +
            "    var m=document.getElementById('vipModal')||document.querySelector('.vip-modal-overlay');" +
            "    if(m){" +
            "      var c=m.querySelector('.vip-modal-close');" +
            "      if(c && (m.classList.contains('is-visible') || m.getAttribute('aria-hidden')==='false')){" +
            "        try{c.click();}catch(e){}" +
            "      }" +
            "      m.classList.remove('is-visible');" +
            "      m.setAttribute('aria-hidden','true');" +
            "      m.style.setProperty('display','none','important');" +
            "    }" +
            "  }" +
            "  killVip();" +
            "  if(window.MutationObserver && document.documentElement){" +
            "    try{" +
            "      new MutationObserver(killVip).observe(document.documentElement,{attributes:true,childList:true,subtree:true});" +
            "    }catch(e){}" +
            "  }" +
            "  setInterval(killVip,500);" +
            "})();" +
            "</script>";

    private FrameLayout rootLayout;
    private WebView webView;
    private View customView;
    private WebChromeClient.CustomViewCallback customViewCallback;
    private String allowedHost;
    private long lastBackPress = 0;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        enableImmersiveMode();

        Uri baseUri = Uri.parse(APP_URL);
        allowedHost = baseUri.getHost();

        rootLayout = new FrameLayout(this);
        rootLayout.setBackgroundColor(Color.parseColor("#090611"));

        webView = new WebView(this);
        webView.setBackgroundColor(Color.parseColor("#090611"));
        webView.setFocusable(true);
        webView.setFocusableInTouchMode(true);

        rootLayout.addView(webView, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
        ));
        setContentView(rootLayout);

        configureWebView();
        webView.loadUrl(APP_URL);
        webView.requestFocus();
    }

    private void configureWebView() {
        WebSettings settings = webView.getSettings();
        settings.setJavaScriptEnabled(true);
        settings.setDomStorageEnabled(true);
        settings.setDatabaseEnabled(true);
        settings.setMediaPlaybackRequiresUserGesture(false);
        settings.setJavaScriptCanOpenWindowsAutomatically(false);
        settings.setSupportMultipleWindows(false);
        settings.setUseWideViewPort(true);
        settings.setLoadWithOverviewMode(true);
        settings.setCacheMode(WebSettings.LOAD_NO_CACHE);
        settings.setMixedContentMode(WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE);
        settings.setUserAgentString(
                "Mozilla/5.0 (Linux; Android 12; SmartTV) AppleWebKit/537.36 " +
                "(KHTML, like Gecko) Chrome/124.0.0.0 Safari/537.36"
        );

        CookieManager.getInstance().setAcceptCookie(true);
        CookieManager.getInstance().setAcceptThirdPartyCookies(webView, true);
        webView.addJavascriptInterface(new TvBridge(), "AndroidTV");

        webView.setWebViewClient(new WebViewClient() {
            @Override
            public WebResourceResponse shouldInterceptRequest(WebView view, WebResourceRequest request) {
                Uri uri = request != null ? request.getUrl() : null;
                if (isBlockedAdUri(uri)) {
                    return new WebResourceResponse(
                            "text/plain",
                            "UTF-8",
                            new ByteArrayInputStream(new byte[0])
                    );
                }

                WebResourceResponse cleanPlayerHtml = interceptPlayerHtml(request);
                if (cleanPlayerHtml != null) {
                    return cleanPlayerHtml;
                }

                return super.shouldInterceptRequest(view, request);
            }

            @SuppressWarnings("deprecation")
            @Override
            public WebResourceResponse shouldInterceptRequest(WebView view, String url) {
                if (isBlockedAdUri(url != null ? Uri.parse(url) : null)) {
                    return new WebResourceResponse(
                            "text/plain",
                            "UTF-8",
                            new ByteArrayInputStream(new byte[0])
                    );
                }
                return super.shouldInterceptRequest(view, url);
            }

            @Override
            public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
                if (request != null && request.isForMainFrame()) {
                    return shouldBlockMainNavigation(request.getUrl());
                }
                return false;
            }

            @SuppressWarnings("deprecation")
            @Override
            public boolean shouldOverrideUrlLoading(WebView view, String url) {
                return shouldBlockMainNavigation(url != null ? Uri.parse(url) : null);
            }
        });

        webView.setWebChromeClient(new WebChromeClient() {
            @Override
            public void onShowCustomView(View view, CustomViewCallback callback) {
                if (customView != null) {
                    callback.onCustomViewHidden();
                    return;
                }
                customView = view;
                customViewCallback = callback;
                webView.setVisibility(View.GONE);
                rootLayout.addView(customView, new FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.MATCH_PARENT
                ));
                enableImmersiveMode();
            }

            @Override
            public void onHideCustomView() {
                exitCustomFullscreen();
            }

            @Override
            public void onPermissionRequest(final PermissionRequest request) {
                runOnUiThread(() -> {
                    String[] resources = request.getResources();
                    for (String res : resources) {
                        if (PermissionRequest.RESOURCE_PROTECTED_MEDIA_ID.equals(res)) {
                            request.grant(new String[]{PermissionRequest.RESOURCE_PROTECTED_MEDIA_ID});
                            return;
                        }
                    }
                    request.deny();
                });
            }
        });
    }

    private WebResourceResponse interceptPlayerHtml(WebResourceRequest request) {
        if (request == null || request.getUrl() == null) return null;
        Uri uri = request.getUrl();
        String host = uri.getHost();
        if (host == null) return null;

        String lowerHost = host.toLowerCase();
        boolean isTargetPlayer = lowerHost.contains("playerembcanais.com")
                || lowerHost.contains("embedcanaisdetv.xyz")
                || lowerHost.contains("embcanais");
        if (!isTargetPlayer) return null;

        String path = uri.getPath();
        if (path != null) {
            String lowerPath = path.toLowerCase();
            if (lowerPath.endsWith(".m3u8") || lowerPath.endsWith(".ts")
                    || lowerPath.endsWith(".m4s") || lowerPath.endsWith(".mp4")
                    || lowerPath.endsWith(".js") || lowerPath.endsWith(".css")
                    || lowerPath.endsWith(".png") || lowerPath.endsWith(".jpg")
                    || lowerPath.endsWith(".jpeg") || lowerPath.endsWith(".gif")
                    || lowerPath.endsWith(".webp") || lowerPath.endsWith(".svg")
                    || lowerPath.endsWith(".ico") || lowerPath.endsWith(".woff")
                    || lowerPath.endsWith(".woff2") || lowerPath.endsWith(".ttf")
                    || lowerPath.endsWith(".json") || lowerPath.endsWith(".map")) {
                return null;
            }
        }

        HttpURLConnection conn = null;
        try {
            URL url = new URL(uri.toString());
            conn = (HttpURLConnection) url.openConnection();
            conn.setInstanceFollowRedirects(true);
            conn.setConnectTimeout(8000);
            conn.setReadTimeout(8000);

            boolean hasUserAgent = false;
            boolean hasReferer = false;
            Map<String, String> reqHeaders = request.getRequestHeaders();
            if (reqHeaders != null) {
                for (Map.Entry<String, String> entry : reqHeaders.entrySet()) {
                    String k = entry.getKey();
                    if (k == null) continue;
                    String lower = k.toLowerCase();
                    if ("accept-encoding".equals(lower) || "host".equals(lower)) continue;
                    if ("user-agent".equals(lower)) hasUserAgent = true;
                    if ("referer".equals(lower)) hasReferer = true;
                    conn.setRequestProperty(k, entry.getValue());
                }
            }

            if (!hasUserAgent) {
                conn.setRequestProperty("User-Agent",
                        "Mozilla/5.0 (Linux; Android 12; SmartTV) AppleWebKit/537.36 " +
                        "(KHTML, like Gecko) Chrome/124.0.0.0 Safari/537.36");
            }
            if (!hasReferer) {
                conn.setRequestProperty("Referer", "https://embedcanaisdetv.xyz/");
            }

            String cookie = CookieManager.getInstance().getCookie(uri.toString());
            if (cookie != null && !cookie.isEmpty()) {
                conn.setRequestProperty("Cookie", cookie);
            }

            int code = conn.getResponseCode();
            String contentType = conn.getContentType();
            if (code != 200 || contentType == null || !contentType.toLowerCase().contains("text/html")) {
                return null;
            }

            InputStream in = conn.getInputStream();
            ByteArrayOutputStream baos = new ByteArrayOutputStream();
            byte[] buf = new byte[4096];
            int len;
            while ((len = in.read(buf)) != -1) {
                baos.write(buf, 0, len);
            }
            in.close();

            String html = new String(baos.toByteArray(), StandardCharsets.UTF_8);

            String lowerHtml = html.toLowerCase();
            int headIdx = lowerHtml.indexOf("<head");
            if (headIdx != -1) {
                int headClose = lowerHtml.indexOf(">", headIdx);
                if (headClose != -1) {
                    html = html.substring(0, headClose + 1) + VIP_BLOCK_STYLE + html.substring(headClose + 1);
                } else {
                    html = VIP_BLOCK_STYLE + html;
                }
            } else {
                html = VIP_BLOCK_STYLE + html;
            }

            lowerHtml = html.toLowerCase();
            int bodyEnd = lowerHtml.lastIndexOf("</body>");
            if (bodyEnd != -1) {
                html = html.substring(0, bodyEnd) + VIP_BLOCK_SCRIPT + html.substring(bodyEnd);
            } else {
                html = html + VIP_BLOCK_SCRIPT;
            }

            Map<String, String> respHeaders = new HashMap<>();
            Map<String, List<String>> rawHeaders = conn.getHeaderFields();
            if (rawHeaders != null) {
                for (Map.Entry<String, List<String>> h : rawHeaders.entrySet()) {
                    String hk = h.getKey();
                    if (hk == null || h.getValue() == null || h.getValue().isEmpty()) continue;
                    String lowerHk = hk.toLowerCase();
                    if ("content-encoding".equals(lowerHk)
                            || "content-length".equals(lowerHk)
                            || "transfer-encoding".equals(lowerHk)
                            || "content-security-policy".equals(lowerHk)
                            || "content-security-policy-report-only".equals(lowerHk)
                            || "x-frame-options".equals(lowerHk)) {
                        continue;
                    }
                    respHeaders.put(hk, h.getValue().get(0));
                }
            }

            return new WebResourceResponse(
                    "text/html",
                    "UTF-8",
                    200,
                    "OK",
                    respHeaders,
                    new ByteArrayInputStream(html.getBytes(StandardCharsets.UTF_8))
            );
        } catch (Exception ignored) {
            return null;
        } finally {
            if (conn != null) conn.disconnect();
        }
    }

    private boolean isBlockedAdUri(Uri uri) {
        if (uri == null) return false;
        String host = uri.getHost();
        if (host == null || host.isEmpty()) return false;
        String lowerHost = host.toLowerCase();

        if (lowerHost.equals(allowedHost)
                || lowerHost.endsWith("embedcanaisdetv.xyz")
                || lowerHost.endsWith("playerembcanais.com")) {
            return false;
        }

        for (String keyword : AD_HOST_KEYWORDS) {
            if (lowerHost.contains(keyword)) {
                return true;
            }
        }
        return false;
    }

    private boolean shouldBlockMainNavigation(Uri uri) {
        String host = uri != null ? uri.getHost() : null;
        if (host == null) return true;
        String lower = host.toLowerCase();
        boolean isAppHost = allowedHost != null && lower.equalsIgnoreCase(allowedHost);
        boolean isEmbedHost = lower.endsWith("embedcanaisdetv.xyz") || lower.endsWith("playerembcanais.com");
        return !(isAppHost || isEmbedHost);
    }

    private class TvBridge {
        @JavascriptInterface
        public void tap(final float xRatio, final float yRatio) {
            runOnUiThread(() -> {
                View target = (customView != null) ? customView : webView;
                if (target == null || target.getWidth() <= 0 || target.getHeight() <= 0) return;

                float cx = Math.max(0f, Math.min(1f, xRatio));
                float cy = Math.max(0f, Math.min(1f, yRatio));
                float x = target.getWidth() * cx;
                float y = target.getHeight() * cy;

                long now = SystemClock.uptimeMillis();
                MotionEvent down = MotionEvent.obtain(now, now, MotionEvent.ACTION_DOWN, x, y, 0);
                MotionEvent up = MotionEvent.obtain(now, now + 80, MotionEvent.ACTION_UP, x, y, 0);
                target.dispatchTouchEvent(down);
                target.dispatchTouchEvent(up);
                down.recycle();
                up.recycle();
            });
        }
    }

    private void exitCustomFullscreen() {
        if (customView == null) return;
        rootLayout.removeView(customView);
        customView = null;
        if (customViewCallback != null) {
            customViewCallback.onCustomViewHidden();
            customViewCallback = null;
        }
        webView.setVisibility(View.VISIBLE);
        webView.requestFocus();
        enableImmersiveMode();
    }

    @Override
    public boolean dispatchKeyEvent(KeyEvent event) {
        int code = event.getKeyCode();
        int action = event.getAction();

        if (code == KeyEvent.KEYCODE_BACK) {
            if (action == KeyEvent.ACTION_DOWN) handleBackPress();
            return true;
        }

        if (customView != null) {
            return super.dispatchKeyEvent(event);
        }

        int jsArrow = 0;
        if (code == KeyEvent.KEYCODE_DPAD_LEFT) jsArrow = 37;
        else if (code == KeyEvent.KEYCODE_DPAD_UP) jsArrow = 38;
        else if (code == KeyEvent.KEYCODE_DPAD_RIGHT) jsArrow = 39;
        else if (code == KeyEvent.KEYCODE_DPAD_DOWN) jsArrow = 40;

        if (jsArrow != 0) {
            if (action == KeyEvent.ACTION_DOWN) {
                final int dir = jsArrow;
                webView.evaluateJavascript("if(window.tvArrow){window.tvArrow(" + dir + ");}", null);
            }
            return true;
        }

        if (code == KeyEvent.KEYCODE_DPAD_CENTER || code == KeyEvent.KEYCODE_ENTER) {
            if (action == KeyEvent.ACTION_DOWN) {
                webView.evaluateJavascript("if(window.tvEnter){window.tvEnter();}", null);
            }
            return true;
        }

        if (code == KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE || code == KeyEvent.KEYCODE_MEDIA_PLAY) {
            if (action == KeyEvent.ACTION_DOWN) {
                webView.evaluateJavascript("if(window.triggerPlayerTap){window.triggerPlayerTap();}", null);
            }
            return true;
        }

        if (code == KeyEvent.KEYCODE_CHANNEL_UP || code == KeyEvent.KEYCODE_PAGE_UP) {
            if (action == KeyEvent.ACTION_DOWN) {
                webView.evaluateJavascript("if(window.tvZap){window.tvZap(1);}", null);
            }
            return true;
        }

        if (code == KeyEvent.KEYCODE_CHANNEL_DOWN || code == KeyEvent.KEYCODE_PAGE_DOWN) {
            if (action == KeyEvent.ACTION_DOWN) {
                webView.evaluateJavascript("if(window.tvZap){window.tvZap(-1);}", null);
            }
            return true;
        }

        return super.dispatchKeyEvent(event);
    }

    private void handleBackPress() {
        if (customView != null) {
            exitCustomFullscreen();
            return;
        }

        webView.evaluateJavascript(
                "(function(){" +
                "var p=document.getElementById('player-overlay');" +
                "if(p && p.className.indexOf('hud-hidden')!==-1){" +
                "  document.getElementById('btn-show-hud').click();" +
                "  return 'handled';" +
                "}" +
                "return 'exit';" +
                "})();",
                value -> {
                    if ("\"handled\"".equals(value)) return;
                    long now = System.currentTimeMillis();
                    if (now - lastBackPress < 2000) {
                        finish();
                    } else {
                        lastBackPress = now;
                        Toast.makeText(
                                MainActivity.this,
                                "Pressione Voltar novamente para sair",
                                Toast.LENGTH_SHORT
                        ).show();
                    }
                }
        );
    }

    private void enableImmersiveMode() {
        getWindow().getDecorView().setSystemUiVisibility(
                View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                        | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
                        | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                        | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                        | View.SYSTEM_UI_FLAG_FULLSCREEN
                        | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
        );
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (webView != null) webView.onResume();
        enableImmersiveMode();
    }

    @Override
    protected void onPause() {
        if (webView != null) webView.onPause();
        super.onPause();
    }

    @Override
    protected void onDestroy() {
        if (webView != null) {
            webView.loadUrl("about:blank");
            webView.destroy();
        }
        super.onDestroy();
    }
}
