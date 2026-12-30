package cn.fanbibi.local;

import android.annotation.SuppressLint;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.Insets;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.MediaStore;
import android.provider.Settings;
import android.view.View;
import android.view.WindowInsets;
import android.view.WindowInsetsController;
import android.webkit.JavascriptInterface;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.FrameLayout;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.lang.ref.WeakReference;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;

public final class MainActivity extends Activity {
    private static final int PICK = 17;
    private static final int UNKNOWN = 2;
    private static final String ORIGIN = "https://appassets.androidplatform.net/assets/index.html";
    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private WebView web;
    private int pickSlot = -1;
    private boolean busy, ready, resumed;
    private String queuedShots;
    private final AtomicBoolean initialLaunch = new AtomicBoolean();
    private volatile boolean interactive;
    private boolean notifyOpen, notifyReady, skipReturn;
    private String deferredStart, delivering;
    // A restored task after process death is a new launch. A configuration
    // change in the same process must not start a second comparison.
    private static final long PROCESS = android.os.SystemClock.elapsedRealtimeNanos();
    private static WeakReference<MainActivity> current = new WeakReference<>(null);
    // WebView's JS timer can run before onPageFinished or window focus. Either this
    // callback or isLaunch() may claim the first opening, never both.
    private final Runnable firstOpen = () -> {
        if (canInteract() && PriceService.isReady() && initialLaunch.compareAndSet(true, false)) {
            notifyOpen = true;
            flush();
        }
    };

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        current = new WeakReference<>(this);
        if (state != null) {
            pickSlot = state.getInt("pickSlot", -1);
            skipReturn = state.getBoolean("skipReturn");
        }
        boolean fresh = state == null || state.getLong("process") != PROCESS;
        initialLaunch.set(fresh && launcher(getIntent()) && pickSlot == -1 && !skipReturn
                && !PriceService.hasResult() && !PriceService.running());
        if (Build.VERSION.SDK_INT >= 33) setRecentsScreenshotEnabled(false);
        try {
            loadUI();
        } catch (Exception unavailable) {
            TextView error = new TextView(this);
            error.setText("饭比比未能加载。请检查系统 WebView 是否可用，以及安装包是否包含本地页面。");
            error.setPadding(42, 130, 42, 42);
            setContentView(error);
            return;
        }
        if (state == null) receiveShare(getIntent());
    }

    private static boolean launcher(Intent intent) {
        return intent != null && Intent.ACTION_MAIN.equals(intent.getAction())
                && intent.hasCategory(Intent.CATEGORY_LAUNCHER);
    }

    @SuppressLint("SetJavaScriptEnabled")
    private void loadUI() throws Exception {
        StringBuilder html = new StringBuilder();
        try (BufferedReader reader = new BufferedReader(new InputStreamReader(
                getAssets().open("index.html"), StandardCharsets.UTF_8))) {
            String s;
            while ((s = reader.readLine()) != null) html.append(s).append('\n');
        }
        // Only the packaged document is trusted to call the native bridge.
        String policy = "<meta http-equiv=\"Content-Security-Policy\" content=\"default-src 'none'; "
                + "img-src data: blob:; font-src data:; style-src 'unsafe-inline'; "
                + "script-src 'unsafe-inline'; form-action 'none'; base-uri 'none'; frame-src 'none'\">";
        int head = html.indexOf("<head>");
        if (head == -1) throw new IllegalArgumentException("Missing head");
        html.insert(head + 6, policy);
        FrameLayout frame = new FrameLayout(this);
        frame.setBackgroundColor(Color.rgb(246, 248, 243));
        if (Build.VERSION.SDK_INT >= 30) {
            getWindow().setDecorFitsSystemWindows(false);
            frame.setOnApplyWindowInsetsListener((v, insets) -> {
                Insets bands = insets.getInsets(WindowInsets.Type.systemBars()
                        | WindowInsets.Type.displayCutout() | WindowInsets.Type.ime());
                v.setPadding(bands.left, bands.top, bands.right, bands.bottom);
                return WindowInsets.CONSUMED;
            });
        }
        web = new WebView(this);
        web.setBackgroundColor(Color.TRANSPARENT);
        web.setSaveEnabled(false);
        web.setOverScrollMode(View.OVER_SCROLL_NEVER);
        frame.addView(web);
        setContentView(frame);
        if (Build.VERSION.SDK_INT >= 30) {
            WindowInsetsController controller = getWindow().getInsetsController();
            int light = WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS
                    | WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS;
            if (controller != null) controller.setSystemBarsAppearance(light, light);
            getWindow().setNavigationBarColor(Color.TRANSPARENT);
            getWindow().setStatusBarColor(Color.TRANSPARENT);
        }
        WebSettings s = web.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setBlockNetworkLoads(true);
        s.setAllowFileAccess(false);
        s.setAllowContentAccess(false);
        s.setAllowFileAccessFromFileURLs(false);
        s.setAllowUniversalAccessFromFileURLs(false);
        s.setJavaScriptCanOpenWindowsAutomatically(false);
        s.setMixedContentMode(WebSettings.MIXED_CONTENT_NEVER_ALLOW);
        s.setCacheMode(WebSettings.LOAD_NO_CACHE);
        web.setWebChromeClient(new WebChromeClient());
        web.setWebViewClient(new WebViewClient() {
            @Override public boolean shouldOverrideUrlLoading(WebView view, String url) { return true; }
            @Override public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest r) { return true; }
            @Override public WebResourceResponse shouldInterceptRequest(WebView view, WebResourceRequest r) {
                // Some WebView versions also intercept data: URIs used by screenshot thumbnails.
                Uri uri = r.getUrl();
                if ("data".equals(uri.getScheme()) || "blob".equals(uri.getScheme())
                        || (r.isForMainFrame() && ORIGIN.equals(uri.toString()))) return null;
                return new WebResourceResponse("text/plain", "UTF-8", null);
            }
            @Override public void onPageFinished(WebView view, String url) {
                if (view == web && ORIGIN.equals(url)) {
                    ready = true;
                    flush();
                }
            }
        });
        web.addJavascriptInterface(new Bridge(), "FanAndroid");
        // The synthetic HTTPS origin gives localStorage a stable, isolated namespace.
        web.loadDataWithBaseURL(ORIGIN, html.toString(), "text/html", "UTF-8", ORIGIN);
    }

    public final class Bridge {
        @JavascriptInterface public boolean isLaunch() {
            return interactive && PriceService.isReady() && initialLaunch.compareAndSet(true, false);
        }
        @JavascriptInterface public boolean isReady() { return PriceService.isReady(); }
        @JavascriptInterface public void settings() {
            runOnUiThread(() -> {
                if (!canInteract() || PriceService.running()) return;
                initialLaunch.set(false);
                new AlertDialog.Builder(MainActivity.this)
                        .setTitle("使用系统无障碍服务查价")
                        .setMessage(R.string.price_explain)
                        .setNegativeButton("暂不启用", null)
                        .setPositiveButton("前往系统设置", (dialog, which) -> {
                            try {
                                skipReturn = true;
                                startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS));
                            } catch (RuntimeException unavailable) {
                                skipReturn = false;
                                notice("请在系统无障碍设置中找到饭比比。");
                            }
                        }).show();
            });
        }
        @JavascriptInterface public void start(String json) {
            runOnUiThread(() -> {
                if (PriceService.running() || PriceService.hasResult() || deferredStart != null) return;
                initialLaunch.set(false);
                notifyOpen = false;
                if (web == null || !resumed || isFinishing() || skipReturn) {
                    PriceService.error("页面已离开，请重新查询");
                    return;
                }
                if (busy || pickSlot != -1 || queuedShots != null) {
                    PriceService.error("请先完成本次图片导入");
                    return;
                }
                if (!canInteract()) {
                    if (json == null || json.length() > 850) PriceService.error("查价设置不完整");
                    else deferredStart = json;
                    return;
                }
                PriceService.begin(MainActivity.this, json);
            });
        }
        @JavascriptInterface public void cancel() {
            runOnUiThread(() -> {
                initialLaunch.set(false);
                deferredStart = null;
                notifyOpen = false;
                PriceService.cancel(false);
            });
        }
        @JavascriptInterface public void pick(int slot) {
            if (slot >= 0 && slot <= UNKNOWN) runOnUiThread(() -> showPicker(slot));
        }
        @JavascriptInterface public void openApp(int slot) {
            if (slot == 0 || slot == 1) runOnUiThread(() -> launch(slot));
        }
        @JavascriptInterface public void openShop(int slot, String shop) {
            if ((slot != 0 && slot != 1) || shop == null || shop.trim().isEmpty() || shop.length() > 40) return;
            runOnUiThread(() -> {
                if (!canInteract() || PriceService.running()) return;
                try {
                    ClipboardManager cb = (ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
                    cb.setPrimaryClip(ClipData.newPlainText("门店", shop.trim()));
                    if (Build.VERSION.SDK_INT < 33)
                        Toast.makeText(MainActivity.this,"店名已复制，请在平台搜索框粘贴。",Toast.LENGTH_SHORT).show();
                } catch (RuntimeException unavailable) {
                    Toast.makeText(MainActivity.this,"未能复制，请手动搜索店名。",Toast.LENGTH_SHORT).show();
                }
                launch(slot);
            });
        }
    }

    private void launch(int slot) {
        if (!canInteract() || PriceService.running()) return;
        String[] names = slot == 0 ? new String[]{"com.taobao.taobao"}
                : new String[]{"com.sankuai.meituan.takeoutnew", "com.sankuai.meituan"};
        for (String pkg : names) {
            try {
                Intent launch = getPackageManager().getLaunchIntentForPackage(pkg);
                if (launch != null) {
                    skipReturn = true;
                    startActivity(launch);
                    return;
                }
            } catch (RuntimeException ignored) { skipReturn = false; }
        }
        notice(slot == 0 ? "未找到淘宝，请手动打开淘宝闪购。" : "未找到美团外卖或美团，请手动打开。");
    }

    private void showPicker(int slot) {
        if (!canInteract() || PriceService.running() || pickSlot != -1) return;
        if (busy || queuedShots != null) {
            notice("正在识别上一组截图，请稍等。");
            return;
        }
        pickSlot = slot;
        skipReturn = true;
        if (Build.VERSION.SDK_INT >= 33) {
            try {
                Intent intent = new Intent(MediaStore.ACTION_PICK_IMAGES).setType("image/*");
                if (slot == UNKNOWN) intent.putExtra(MediaStore.EXTRA_PICK_IMAGES_MAX, 2);
                startActivityForResult(intent, PICK);
                return;
            } catch (RuntimeException unavailable) { /* Older OEM build. */ }
        }
        try {
            Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT).setType("image/*")
                    .addCategory(Intent.CATEGORY_OPENABLE)
                    .putExtra(Intent.EXTRA_ALLOW_MULTIPLE, slot == UNKNOWN);
            startActivityForResult(intent, PICK);
        } catch (RuntimeException error) {
            pickSlot = -1;
            skipReturn = false;
            notice("无法打开选图器，可从相册分享图片，或手填金额。");
        }
    }

    @Override protected void onActivityResult(int request, int result, Intent data) {
        super.onActivityResult(request, result, data);
        if (request != PICK) return;
        int slot = pickSlot;
        pickSlot = -1;
        if (result == RESULT_OK && data != null && slot >= 0) collect(data, slot, false);
    }

    @Override protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        if (launcher(intent)) setIntent(intent);
        skipReturn = !launcher(intent);
        // A warm launcher intent may arrive before the accessibility service is
        // reconnected. Give it the same one-shot, focus-aware gate as a cold start.
        notifyOpen = false;
        initialLaunch.set(!skipReturn && !busy && pickSlot == -1 && queuedShots == null
                && !PriceService.hasResult() && !PriceService.running());
        if (PriceService.running()) PriceService.cancel(false);
        if (web != null) receiveShare(intent);
    }

    private void receiveShare(Intent intent) {
        if (intent == null) return;
        if (!Intent.ACTION_SEND.equals(intent.getAction())
                && !Intent.ACTION_SEND_MULTIPLE.equals(intent.getAction())) return;
        setIntent(new Intent(Intent.ACTION_MAIN)); // Do not retain a reference to the original streams.
        if (intent.getType() == null || !intent.getType().startsWith("image/")) {
            notice("请选择结算页图片。");
            return;
        }
        collect(intent, UNKNOWN, true);
    }

    private void collect(Intent data, int slot, boolean share) {
        if (busy || queuedShots != null) {
            notice("上一组截图还在识别，请稍后重新分享。");
            return;
        }
        Set<Uri> chosen = new LinkedHashSet<>();
        try {
            if (share) {
                if (Intent.ACTION_SEND_MULTIPLE.equals(data.getAction())) {
                    ArrayList<Uri> items = data.getParcelableArrayListExtra(Intent.EXTRA_STREAM);
                    if (items != null) {
                        if (items.size() > 2) throw new IllegalArgumentException();
                        chosen.addAll(items);
                    }
                } else {
                    Uri one = data.getParcelableExtra(Intent.EXTRA_STREAM);
                    if (one != null) chosen.add(one);
                }
            }
            ClipData clip = data.getClipData();
            if (clip != null) {
                if (clip.getItemCount() > 2) throw new IllegalArgumentException();
                for (int i = 0; i < clip.getItemCount(); i++) {
                    Uri uri = clip.getItemAt(i).getUri();
                    if (uri != null) chosen.add(uri);
                }
            }
            if (!share && data.getData() != null) chosen.add(data.getData());
            if (chosen.isEmpty() || chosen.size() > (slot == UNKNOWN ? 2 : 1))
                throw new IllegalArgumentException();
            for (Uri uri : chosen) {
                if (uri == null || !"content".equals(uri.getScheme()) || uri.getAuthority() == null
                        || uri.getAuthority().contains("@") || uri.getAuthority().startsWith(getPackageName()))
                    throw new IllegalArgumentException();
            }
        } catch (RuntimeException invalid) {
            notice(slot == UNKNOWN ? "请选择一至两张结算页截图。" : "请选择一张结算页截图。");
            return;
        }
        busy = true;
        notice("正在手机上识别结算页…");
        List<Uri> safe = new ArrayList<>(chosen);
        worker.execute(() -> {
            try {
                JSONArray shots = ShotReader.read(getApplicationContext(), safe, slot);
                runOnUiThread(() -> {
                    if (web == null) return;
                    busy = false;
                    queuedShots = shots.toString();
                    flush();
                });
            } catch (Exception | OutOfMemoryError error) {
                runOnUiThread(() -> {
                    busy = false;
                    notice("无法读取截图，请换用普通截图或手填金额。");
                });
            }
        });
    }

    private boolean canInteract() {
        return web != null && ready && resumed && hasWindowFocus() && !isFinishing();
    }

    static void serviceReady() {
        MainActivity a = current.get();
        if (a == null) return;
        a.notifyReady = true;
        a.flush();
    }

    static void priceState(String json, boolean terminal) {
        MainActivity a = current.get();
        if (a == null || a.web == null || !a.ready || !a.resumed) return;
        if (terminal) {
            a.flush();
        } else {
            a.web.evaluateJavascript("window.onPriceState && window.onPriceState(" + json + ")", null);
        }
    }

    private void flush() {
        if (!canInteract()) return;
        interactive = true;
        if (initialLaunch.get() && PriceService.isReady()) {
            web.removeCallbacks(firstOpen);
            web.postDelayed(firstOpen, 450);
        }
        if (notifyReady) {
            notifyReady = false;
            web.evaluateJavascript("window.onFanReady && window.onFanReady()", null);
        }
        if (PriceService.hasResult()) {
            initialLaunch.set(false);
            notifyOpen = false;
            deferredStart = null;
            // Keep the final payload in the service until this particular WebView
            // acknowledges it. Android can destroy the activity while the platform
            // is in front, even between evaluation and its callback.
            String result = PriceService.peekResult();
            if (delivering != result) {
                delivering = result;
                WebView destination = web;
                destination.evaluateJavascript("!!(window.onFanResult && window.onFanResult("
                        + result + "))", ack -> {
                    if (web != destination || delivering != result || current.get() != this) return;
                    delivering = null;
                    if ("true".equals(ack)) {
                        PriceService.ackResult(result);
                        // A unique search result can start a quote only after native state is idle.
                        if (canInteract()) {
                            try {
                                JSONObject delivered = new JSONObject(result);
                                if ("search".equals(delivered.optString("kind"))) {
                                    long id = delivered.getLong("requestAt");
                                    destination.evaluateJavascript("window.onSearchAck && window.onSearchAck("
                                            + id + ")", null);
                                }
                            } catch (org.json.JSONException invalid) {
                                notice("请重新搜餐。");
                            }
                        }
                    } else notice("查价结果未能显示，请重新打开饭比比。");
                });
            }
        }
        if (deferredStart != null && !PriceService.running()) {
            String json = deferredStart;
            deferredStart = null;
            PriceService.begin(this, json);
            return;
        }
        if (queuedShots == null) {
            if (notifyOpen && !busy && pickSlot == -1 && !PriceService.running()) {
                notifyOpen = false;
                web.evaluateJavascript("window.onFanOpen && window.onFanOpen()", null);
            }
            return;
        }
        notifyOpen = false;
        String json = JSONObject.quote(queuedShots);
        queuedShots = null;
        web.evaluateJavascript("window.receiveShots(JSON.parse(" + json + "));", null);
    }

    private void notice(String message) {
        if (web == null) return;
        if (ready && resumed) {
            web.evaluateJavascript("window.nativeNotice && window.nativeNotice("
                    + JSONObject.quote(message) + ");", null);
        } else {
            Toast.makeText(this, message, Toast.LENGTH_SHORT).show();
        }
    }

    @Override protected void onSaveInstanceState(Bundle state) {
        state.putInt("pickSlot", pickSlot);
        state.putBoolean("skipReturn", skipReturn);
        state.putLong("process", PROCESS);
        super.onSaveInstanceState(state);
    }

    // Resuming from the lock screen or a different app is not a launcher intent.
    // Only onCreate/onNewIntent may arm a desktop lookup.
    @Override protected void onResume() {
        super.onResume();
        resumed = true;
        if (PriceService.running()) {
            notifyOpen = false;
            PriceService.cancel(false);
        }
        skipReturn = false;
        notifyReady = true;
        if (web != null) web.onResume();
        flush();
    }

    @Override public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        if (!hasFocus) interactive = false;
        if (hasFocus) flush();
    }

    @Override protected void onPause() {
        resumed = false;
        interactive = false;
        initialLaunch.set(false);
        if (deferredStart != null) {
            deferredStart = null;
            PriceService.error("页面已离开，已停止查价");
        }
        if (web != null) web.onPause();
        super.onPause();
    }

    @Override public void onBackPressed() {
        if (PriceService.running()) {
            PriceService.cancel(false);
            return;
        }
        if (web != null && ready) {
            web.evaluateJavascript("!!(window.handleAndroidBack && window.handleAndroidBack())", result -> {
                if (resumed && !"true".equals(result) && !moveTaskToBack(true)) finish();
            });
        } else super.onBackPressed();
    }

    @Override protected void onDestroy() {
        if (current.get() == this) current.clear();
        worker.shutdownNow();
        queuedShots = null;
        if (web != null) {
            web.removeCallbacks(firstOpen);
            web.removeJavascriptInterface("FanAndroid");
            if (web.getParent() instanceof FrameLayout) ((FrameLayout)web.getParent()).removeView(web);
            web.destroy();
            web = null;
        }
        super.onDestroy();
    }
}
