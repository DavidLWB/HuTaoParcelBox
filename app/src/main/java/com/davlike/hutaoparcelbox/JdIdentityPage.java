package com.davlike.hutaoparcelbox;

import android.content.Context;
import android.graphics.Color;
import android.net.http.SslError;
import android.view.View;
import android.webkit.CookieManager;
import android.webkit.SslErrorHandler;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceError;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.zip.GZIPInputStream;

/** Official JD identity-code H5 page, sharing the app's WebView cookie jar. */
final class JdIdentityPage extends LinearLayout {
    static final String ENTRY = "https://convenient-h5.jd.com/identityCode";

    private static final String WATCH_SCRIPT =
        "(function(){if(window.__handyJdIdentityWatch)return;window.__handyJdIdentityWatch=true;"
            + "var done=false;setInterval(function(){try{"
            + "var t=document.body?document.body.innerText:'';"
            + "if(!done&&(t.indexOf('分钟自动更新')>=0||t.indexOf('仅用于取件身份证明')>=0"
            + "||t.indexOf('用于取件证明')>=0)){done=true;"
            + "console.info('__HANDYCODE_JD_IDENTITY__:ready');}}catch(e){}},800);})();";

    private final Palette palette;
    private final TextView status;
    private final LinearLayout actions;
    private final FrameLayout content;
    private WebView web;
    private boolean destroyed;

    JdIdentityPage(Context context) {
        super(context);
        palette = Palette.of(context);
        setOrientation(VERTICAL);
        setBackgroundColor(palette.bg);

        actions = new LinearLayout(context);
        actions.setPadding(dp(12), dp(6), dp(12), dp(6));
        actions.setGravity(android.view.Gravity.CENTER_VERTICAL);
        status = new TextView(context);
        status.setTextSize(12);
        status.setTextColor(palette.muted);
        status.setText("正在打开京东身份码…");
        actions.addView(status, new LinearLayout.LayoutParams(0, -2, 1f));
        Button retry = new Button(context);
        retry.setText("重试");
        retry.setTextSize(12);
        retry.setTextColor(palette.accent);
        retry.setBackgroundColor(Color.TRANSPARENT);
        retry.setAllCaps(false);
        retry.setMinWidth(0);
        retry.setMinimumWidth(0);
        retry.setOnClickListener(v -> reload());
        actions.addView(retry);
        actions.setVisibility(View.GONE);
        addView(actions);

        content = new FrameLayout(context);
        addView(content, new LinearLayout.LayoutParams(-1, 0, 1f));
    }

    private int dp(int value) {
        return (int) (value * getResources().getDisplayMetrics().density + 0.5f);
    }

    void showPage() {
        if (destroyed) return;
        if (web != null) {
            web.onResume();
            return;
        }
        web = new WebView(getContext());
        web.setBackgroundColor(palette.surface);
        WebSettings settings = web.getSettings();
        settings.setJavaScriptEnabled(true);
        settings.setDomStorageEnabled(true);
        settings.setAllowFileAccess(false);
        settings.setAllowContentAccess(false);
        settings.setMixedContentMode(WebSettings.MIXED_CONTENT_NEVER_ALLOW);
        settings.setSafeBrowsingEnabled(true);
        settings.setUseWideViewPort(true);
        settings.setLoadWithOverviewMode(true);
        settings.setBuiltInZoomControls(true);
        settings.setDisplayZoomControls(false);
        // The official page draws a light CODE128 barcode. Keep its original
        // colours so automatic darkening cannot invert the bars.
        if (android.os.Build.VERSION.SDK_INT >= 33) {
            settings.setAlgorithmicDarkeningAllowed(false);
        } else if (android.os.Build.VERSION.SDK_INT >= 29) {
            //noinspection deprecation
            settings.setForceDark(WebSettings.FORCE_DARK_OFF);
        }
        CookieManager.getInstance().setAcceptCookie(true);
        CookieManager.getInstance().setAcceptThirdPartyCookies(web, true);

        web.setWebViewClient(new WebViewClient() {
            @Override public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
                if (UrlPolicy.isJdAllowed(request.getUrl().toString())) return false;
                if (request.isForMainFrame()) blocked();
                return true;
            }
            @Override public boolean shouldOverrideUrlLoading(WebView view, String url) {
                if (UrlPolicy.isJdAllowed(url)) return false;
                blocked();
                return true;
            }
            @Override public WebResourceResponse shouldInterceptRequest(WebView view,
                                                                       WebResourceRequest request) {
                if (!request.isForMainFrame()) return null;
                String url = request.getUrl().toString();
                if (!isIdentityDocument(url)) return null;
                return interceptIdentityDocument(view, url);
            }
            @Override public void onPageStarted(WebView view, String url, android.graphics.Bitmap icon) {
                if (!UrlPolicy.isJdAllowed(url)) {
                    view.stopLoading();
                    blocked();
                    return;
                }
                actions.setVisibility(View.GONE);
                status.setText(UrlPolicy.isJdLoginPage(url)
                    ? "请在京东官方网页完成登录" : "正在打开京东身份码…");
            }
            @Override public void onPageCommitVisible(WebView view, String url) {
                if (UrlPolicy.isJdAllowed(url) && !UrlPolicy.isJdLoginPage(url)) {
                    applyTheme(view);
                    view.evaluateJavascript(WATCH_SCRIPT, null);
                }
            }
            @Override public void onPageFinished(WebView view, String url) {
                CookieManager.getInstance().flush();
                if (!UrlPolicy.isJdAllowed(url)) return;
                if (UrlPolicy.isJdLoginPage(url)) {
                    status.setText("请在京东官方网页完成登录");
                    actions.setVisibility(View.GONE);
                    return;
                }
                applyTheme(view);
                view.evaluateJavascript(WATCH_SCRIPT, null);
            }
            @Override public void onReceivedError(WebView view, WebResourceRequest request, WebResourceError error) {
                if (request.isForMainFrame()) fail("京东身份码网页未打开，请检查网络后重试");
            }
            @Override public void onReceivedHttpError(WebView view, WebResourceRequest request, WebResourceResponse response) {
                if (request.isForMainFrame()) fail("京东身份码网页暂时不可用，请稍后重试");
            }
            @Override public void onReceivedSslError(WebView view, SslErrorHandler handler, SslError error) {
                handler.cancel();
                fail("安全连接验证失败，请检查网络或手机日期");
            }
            @Override public boolean onRenderProcessGone(WebView view, android.webkit.RenderProcessGoneDetail detail) {
                if (web == view) {
                    content.removeView(view);
                    view.destroy();
                    web = null;
                    fail("网页组件已停止，请点重试");
                }
                return true;
            }
        });
        web.setWebChromeClient(new WebChromeClient() {
            @Override public boolean onConsoleMessage(android.webkit.ConsoleMessage message) {
                String value = message.message();
                if (!"__HANDYCODE_JD_IDENTITY__:ready".equals(value)) return false;
                status.setText("京东身份码");
                actions.setVisibility(View.GONE);
                return true;
            }
            @Override public void onPermissionRequest(android.webkit.PermissionRequest request) {
                request.deny();
            }
        });
        content.addView(web, 0, new FrameLayout.LayoutParams(-1, -1));
        web.loadUrl(ENTRY);
    }

    private void applyTheme(WebView view) {
        String script = "(function(){var id='hc-jd-identity-theme',s=document.getElementById(id);"
            + "if(!s){s=document.createElement('style');s.id=id;"
            + "(document.head||document.documentElement).appendChild(s);}"
            + "s.textContent=" + org.json.JSONObject.quote(themeCss()) + ";})()";
        view.evaluateJavascript(script, null);
    }

    private String themeCss() {
        String surface = hex(palette.surface);
        String ink = hex(palette.ink);
        String muted = hex(palette.muted);
        return "html,body{background:" + surface + "!important}"
            + ".wrapper{background:" + surface + "!important;padding:10px 12px 12px!important;"
            + "min-height:0!important}"
            + ".qr-box{background:transparent!important;border:0!important;border-radius:0!important;"
            + "box-shadow:none!important;color:" + muted + "!important;height:auto!important;"
            + "padding:0!important}"
            + ".qr-box.plus{transform:none!important;-webkit-transform:none!important;"
            + "width:100%!important;position:static!important;right:auto!important;"
            + "transform-origin:initial!important}"
            + ".qr-box .content-right{padding:0 0 8px!important}"
            + ".qr-box .content-center{display:none!important}"
            + ".qr-box .refresh{display:none!important}"
            + ".qr-box .font-18{color:" + ink + "!important}"
            + ".qr-box .font-12{color:" + muted + "!important}"
            + ".qr-box .qr{background:#ffffff!important;border-radius:10px!important;"
            + "display:flex!important;align-items:center!important;justify-content:center!important}"
            + ".qr-box .qr svg{max-width:100%!important;max-height:100%!important;"
            + "height:auto!important;display:block!important}";
    }

    private boolean isIdentityDocument(String url) {
        android.net.Uri uri = android.net.Uri.parse(url);
        return "https".equalsIgnoreCase(uri.getScheme())
            && "convenient-h5.jd.com".equalsIgnoreCase(uri.getHost())
            && uri.getPath() != null && uri.getPath().startsWith("/identityCode");
    }

    /**
     * Re-serves the official page shell with the portrait stylesheet already in
     * <head>. This prevents the first paint from rendering the rotated layout.
     */
    private WebResourceResponse interceptIdentityDocument(WebView view, String url) {
        HttpURLConnection connection = null;
        try {
            connection = (HttpURLConnection) new URL(url).openConnection();
            connection.setConnectTimeout(8000);
            connection.setReadTimeout(12000);
            connection.setInstanceFollowRedirects(false);
            connection.setRequestProperty("Accept", "text/html,application/xhtml+xml");
            connection.setRequestProperty("Accept-Encoding", "identity");
            String userAgent = view.getSettings().getUserAgentString();
            if (userAgent != null) connection.setRequestProperty("User-Agent", userAgent);
            String cookie = CookieManager.getInstance().getCookie(url);
            if (cookie != null && !cookie.isEmpty()) {
                connection.setRequestProperty("Cookie", cookie);
            }
            if (connection.getResponseCode() != 200) return null;
            String type = connection.getContentType();
            if (type != null && !type.toLowerCase(Locale.ROOT).contains("text/html")) return null;

            for (Map.Entry<String, List<String>> header : connection.getHeaderFields().entrySet()) {
                if (header.getKey() == null || !"set-cookie".equalsIgnoreCase(header.getKey())) continue;
                for (String value : header.getValue()) {
                    CookieManager.getInstance().setCookie(url, value);
                }
            }

            InputStream input = connection.getInputStream();
            String contentEncoding = connection.getContentEncoding();
            if (contentEncoding != null
                    && contentEncoding.toLowerCase(Locale.ROOT).contains("gzip")) {
                input = new GZIPInputStream(input);
            }
            ByteArrayOutputStream output = new ByteArrayOutputStream();
            byte[] buffer = new byte[8192];
            int count;
            while ((count = input.read(buffer)) != -1) {
                if (output.size() + count > 2 * 1024 * 1024) return null;
                output.write(buffer, 0, count);
            }
            input.close();

            String html = new String(output.toByteArray(), StandardCharsets.UTF_8);
            int head = html.indexOf("<head");
            if (head < 0) return null;
            int insert = html.indexOf('>', head);
            if (insert < 0) return null;
            String style = "<style id=\"hc-jd-identity-early\">" + themeCss() + "</style>";
            html = html.substring(0, insert + 1) + style + html.substring(insert + 1);
            return new WebResourceResponse("text/html", "utf-8",
                new ByteArrayInputStream(html.getBytes(StandardCharsets.UTF_8)));
        } catch (Exception unavailable) {
            return null;
        } finally {
            if (connection != null) connection.disconnect();
        }
    }

    private String hex(int color) {
        return String.format(java.util.Locale.ROOT, "#%06X", color & 0xFFFFFF);
    }

    private void fail(String message) {
        actions.setVisibility(View.VISIBLE);
        status.setText(message);
    }

    private void blocked() {
        fail("京东网页请求打开其他地址，请使用官方登录页");
    }

    private void reload() {
        actions.setVisibility(View.GONE);
        status.setText("正在打开京东身份码…");
        if (web == null) showPage();
        else web.reload();
    }

    void refresh() {
        reload();
    }

    boolean goBack() {
        if (web == null || !web.canGoBack()) return false;
        web.goBack();
        return true;
    }

    void scrollFocusedInput() {
        if (web != null) {
            web.evaluateJavascript("(function(){var e=document.activeElement;"
                + "if(e&&e.matches('input,textarea'))e.scrollIntoView({block:'center'});})()", null);
        }
    }

    void idlePage() { }

    void pausePage() {
        if (web != null) web.onPause();
    }

    void resumePage(boolean active) {
        if (web != null) web.onResume();
    }

    void resetSessionView() {
        if (web != null) {
            web.stopLoading();
            web.setWebChromeClient(null);
            web.setWebViewClient(new WebViewClient());
            content.removeView(web);
            web.destroy();
            web = null;
        }
        actions.setVisibility(View.GONE);
        status.setText("正在打开京东身份码…");
    }

    void destroyPage() {
        destroyed = true;
        if (web != null) {
            content.removeView(web);
            web.destroy();
            web = null;
        }
    }
}