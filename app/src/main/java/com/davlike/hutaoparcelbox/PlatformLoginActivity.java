package com.davlike.hutaoparcelbox;

import android.app.Activity;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.webkit.CookieManager;
import android.webkit.WebChromeClient;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

/** Official platform login page, sharing the app's WebView cookie jar with the cards. */
public final class PlatformLoginActivity extends Activity {
    static final String EXTRA_PLATFORM = "platform";

    private static final String TAOBAO_LOGIN = "https://login.m.taobao.com/login.htm";
    // Must match the first-party proxy host used by PddPage. Logging in on
    // mobile.yangkeduo.com would set cookies the in-app identity page cannot use.
    private static final String PDD_LOGIN =
        "https://m.pinduoduo.net/login.html?from=https%3A%2F%2Fm.pinduoduo.net%2Fmdkd%2Fpackage%3Ftab%3DID_CODE";
    private static final String JD_LOGIN =
        "https://plogin.m.jd.com/login/login?appid=300&returnurl=https%3A%2F%2Fhome.m.jd.com%2FmyJd%2Fhome.action";

    private Palette palette;
    private int platform;
    private WebView web;

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        palette = Palette.of(this);
        platform = getIntent().getIntExtra(EXTRA_PLATFORM, 0);
        buildUi();
        applySystemBars();
    }

    private void buildUi() {
        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(palette.bg);
        root.setOnApplyWindowInsetsListener((view, insets) -> {
            if (Build.VERSION.SDK_INT >= 30) {
                android.graphics.Insets bars = insets.getInsets(
                    android.view.WindowInsets.Type.systemBars()
                        | android.view.WindowInsets.Type.displayCutout());
                view.setPadding(bars.left, bars.top, bars.right, bars.bottom);
            } else {
                view.setPadding(insets.getStableInsetLeft(), insets.getStableInsetTop(),
                    insets.getStableInsetRight(), insets.getStableInsetBottom());
            }
            return insets;
        });
        setContentView(root);

        LinearLayout column = new LinearLayout(this);
        column.setOrientation(LinearLayout.VERTICAL);
        column.setBackgroundColor(palette.bg);

        LinearLayout bar = new LinearLayout(this);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setPadding(dp(8), dp(4), dp(12), dp(4));
        TextView back = label("‹ 返回", 14, palette.accent, true);
        back.setPadding(dp(10), dp(10), dp(10), dp(10));
        back.setClickable(true);
        back.setFocusable(true);
        back.setOnClickListener(v -> finish());
        bar.addView(back);

        TextView title = label(platformName() + "登录", 16, palette.ink, true);
        LinearLayout.LayoutParams titleLayout = new LinearLayout.LayoutParams(0, -2, 1f);
        titleLayout.setMarginStart(dp(8));
        bar.addView(title, titleLayout);

        TextView done = label("完成登录", 13, onAccent(), true);
        done.setGravity(Gravity.CENTER);
        done.setPadding(dp(18), dp(9), dp(18), dp(9));
        done.setBackground(background(palette.accent, 18));
        done.setClickable(true);
        done.setFocusable(true);
        done.setContentDescription("完成登录并返回");
        done.setOnClickListener(v -> finishIfLoggedIn());
        LinearLayout.LayoutParams doneLayout = new LinearLayout.LayoutParams(-2, -2);
        doneLayout.setMarginStart(dp(8));
        bar.addView(done, doneLayout);
        column.addView(bar);

        View divider = new View(this);
        divider.setBackgroundColor(palette.border);
        column.addView(divider, new LinearLayout.LayoutParams(-1, Math.max(1, dp(1))));

        web = new WebView(this);
        web.setBackgroundColor(palette.bg);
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
        CookieManager.getInstance().setAcceptCookie(true);
        CookieManager.getInstance().setAcceptThirdPartyCookies(web, true);

        web.setWebViewClient(new WebViewClient() {
            @Override public boolean shouldOverrideUrlLoading(WebView view, String url) {
                return !isHttpUrl(url);
            }
            @Override public boolean shouldOverrideUrlLoading(WebView view,
                    android.webkit.WebResourceRequest request) {
                return !isHttpUrl(request.getUrl().toString());
            }
        });
        web.setWebChromeClient(new WebChromeClient());
        column.addView(web, new LinearLayout.LayoutParams(-1, 0, 1f));
        root.addView(column, new FrameLayout.LayoutParams(-1, -1));
        root.post(root::requestApplyInsets);
        web.loadUrl(loginUrl());
    }

    private boolean isHttpUrl(String url) {
        return url != null && (url.startsWith("https://") || url.startsWith("http://"));
    }

    private String loginUrl() {
        if (platform == 1) return PDD_LOGIN;
        if (platform == 3) return JD_LOGIN;
        return TAOBAO_LOGIN;
    }

    private String platformName() {
        if (platform == 1) return "拼多多";
        if (platform == 3) return "京东";
        return "淘宝";
    }

    private void finishIfLoggedIn() {
        if (!loggedIn()) {
            android.widget.Toast.makeText(this, "尚未检测到登录，请先完成官方登录",
                android.widget.Toast.LENGTH_LONG).show();
            return;
        }
        CookieManager.getInstance().flush();
        setResult(RESULT_OK, new android.content.Intent().putExtra(EXTRA_PLATFORM, platform));
        finish();
    }

    private boolean loggedIn() {
        if (platform == 1) {
            Map<String, String> map = cookies("https://m.pinduoduo.net");
            return nonEmpty(map.get("PDDAccessToken"))
                && (nonEmpty(map.get("pdd_user_id")) || nonEmpty(map.get("pdd_user_uin"))
                    || nonEmpty(map.get("pdduid")));
        }
        if (platform == 3) {
            Map<String, String> map = cookies("https://www.jd.com");
            return nonEmpty(map.get("pt_key")) && nonEmpty(map.get("pt_pin"));
        }
        Map<String, String> map = cookies("https://h5.m.taobao.com");
        return nonEmpty(map.get("cookie2"))
            && (nonEmpty(map.get("unb")) || nonEmpty(map.get("cookie1")));
    }

    private Map<String, String> cookies(String url) {
        Map<String, String> result = new HashMap<>();
        String header = CookieManager.getInstance().getCookie(url);
        if (header == null) return result;
        for (String part : header.split(";")) {
            int split = part.indexOf('=');
            if (split > 0) {
                result.put(part.substring(0, split).trim(), part.substring(split + 1).trim());
            }
        }
        return result;
    }

    private boolean nonEmpty(String value) {
        return value != null && !value.trim().isEmpty();
    }

    private int dp(int value) {
        return (int) (value * getResources().getDisplayMetrics().density + 0.5f);
    }

    private int onAccent() {
        return palette.dark ? palette.bg : Color.WHITE;
    }

    private GradientDrawable background(int fill, int radius) {
        GradientDrawable shape = new GradientDrawable();
        shape.setColor(fill);
        shape.setCornerRadius(dp(radius));
        return shape;
    }

    private TextView label(String text, float size, int color, boolean bold) {
        TextView view = new TextView(this);
        view.setText(text);
        view.setTextSize(size);
        view.setTextColor(color);
        view.setIncludeFontPadding(false);
        if (bold) view.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        return view;
    }

    private void applySystemBars() {
        getWindow().setStatusBarColor(palette.bg);
        getWindow().setNavigationBarColor(palette.bg);
        if (Build.VERSION.SDK_INT >= 30) {
            getWindow().setDecorFitsSystemWindows(false);
            android.view.WindowInsetsController controller = getWindow().getInsetsController();
            if (controller != null) {
                int mask = android.view.WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS
                    | android.view.WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS;
                controller.setSystemBarsAppearance(palette.dark ? 0 : mask, mask);
            }
        } else {
            int flags = palette.dark ? 0
                : View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR | View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR;
            flags |= View.SYSTEM_UI_FLAG_LAYOUT_STABLE | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION;
            getWindow().getDecorView().setSystemUiVisibility(flags);
        }
    }

    @Override public void onBackPressed() {
        finish();
    }

    @Override protected void onDestroy() {
        if (web != null) {
            web.stopLoading();
            web.destroy();
            web = null;
        }
        super.onDestroy();
    }
}
