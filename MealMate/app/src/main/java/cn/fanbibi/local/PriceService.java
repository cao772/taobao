package cn.fanbibi.local;

import android.accessibilityservice.AccessibilityService;
import android.accessibilityservice.AccessibilityServiceInfo;
import android.app.KeyguardManager;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.PixelFormat;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.PowerManager;
import android.os.SystemClock;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.WindowManager;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.TextView;

import org.json.JSONArray;
import org.json.JSONObject;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.regex.Pattern;

/**
 * One deterministic foreground comparison. State and node references are never stored on disk.
 * The service accepts no commands via Intents. Only MainActivity can begin an in-process run.
 */
public final class PriceService extends AccessibilityService {
    private static final String TAOBAO = "com.taobao.taobao";
    private static final String TAKEOUT = "com.sankuai.meituan.takeoutnew";
    private static final String MEITUAN = "com.sankuai.meituan";
    private static final String[] TARGETS = {TAOBAO, TAKEOUT, MEITUAN};
    private static final int FRAME = 700, PER_APP = 28_000, TOTAL = 56_000;
    private static final Pattern BLOCK = Pattern.compile(
            "登录|登陆|验证码|安全验证|滑块|验证身份|身份验证|人机验证|实人认证|操作.{0,3}频繁|访问.{0,3}频繁"
            + "|限流|风险提示|账号异常|账户异常|系统繁忙|交易异常|支付异常|付款成功|支付成功|收银台|支付密码"
            + "|确认付款|确认支付|指纹支付|刷脸支付|支付验证|订单已提交|订单已生成|下单成功|风控|短信校验|安全校验|请完成验证");
    private static final Pattern FORBIDDEN_TARGET = Pattern.compile(
            "支付|付款|提交|下单|购买|买单|立即买|抢购|确认订单|结算并|开通|授权|绑定|删除|清空|充值|退款|领券|修改地址");
    private static final Pattern NAV = Pattern.compile("淘宝闪购|外卖|美团外卖|去结算|结算");
    private static final Pattern ADD = Pattern.compile("[+]|加购|加入购物车|加入餐袋|添加到购物车");
    private static volatile PriceService connected;
    private static String pending;
    private static long lastStart;

    private final Handler main = new Handler(Looper.getMainLooper());
    private final Runnable nextFrame = this::tick;
    private Job job;
    private TextView stopBar;

    static boolean isReady() { return connected != null; }
    static boolean running() { return connected != null && connected.job != null; }
    static boolean hasResult() { return pending != null; }
    static String peekResult() { return pending; }
    static void ackResult(String delivered) {
        // Reference identity also protects a subsequent run with identical content.
        if (delivered == pending) pending = null;
    }

    private static final class State {
        int slot;
        long requestAt;
        boolean search;
        final JSONArray matches = new JSONArray();
        final long[] prices = {-1, -1}, at = {0, 0};
        final String[] status = {"待查询", "待查询"};

        void emit(boolean running) {
            JSONArray p = new JSONArray(), times = new JSONArray(), notes = new JSONArray();
            for (int i = 0; i < 2; i++) {
                if (prices[i] >= 0) p.put(prices[i]); else p.put(JSONObject.NULL);
                times.put(at[i]);
                notes.put(status[i]);
            }
            String json = "{\"requestAt\":" + requestAt + ",\"running\":" + running
                    + ",\"slot\":" + slot + ",\"p\":" + p
                    + ",\"at\":" + times + ",\"status\":" + notes
                    + (search ? ",\"kind\":\"search\",\"matches\":" + matches : "") + "}";
            if (!running) pending = json;
            MainActivity.priceState(json, !running);
        }
    }

    private static final class Job {
        final State state = new State();
        final String shop, dish, area, query;
        List<DishCards.Item> first = Collections.emptyList();
        final boolean allowAdd;
        final long started = SystemClock.elapsedRealtime();
        long launched;
        String expected = "", previous = "";
        PriceSession session;
        boolean wentBack, leftMenu, added;
        int actions;

        Job(String json) throws Exception {
            if (json == null || json.length() > 850) throw new IllegalArgumentException();
            JSONObject obj = new JSONObject(json);
            state.requestAt = obj.getLong("requestAt");
            if (state.requestAt <= 0) throw new IllegalArgumentException();
            state.search = "search".equals(obj.optString("kind"));
            if (state.search) {
                query = field(obj, "query", 1, 28);
                String term = compact(query);
                if (FORBIDDEN_TARGET.matcher(term).find() || AutoRoute.isSensitiveField(term)
                        || BLOCK.matcher(term).find() || !term.matches("[\\p{L}\\p{N}()·+&-]+")
                        || !term.matches(".*\\p{L}.*") || term.matches(".*[0-9]{7}.*"))
                    throw new IllegalArgumentException();
                shop = dish = area = "";
                allowAdd = false; // discovery is read-only, even if a caller sets allowAdd
                return;
            }
            query = "";
            shop = field(obj, "shop", 3, 40);
            dish = field(obj, "dish", 2, 50);
            area = field(obj, "area", 3, 20);
            if (area.matches(".*[0-9０-９]{7,}.*") || FORBIDDEN_TARGET.matcher(compact(shop)).find())
                throw new IllegalArgumentException();
            allowAdd = Boolean.TRUE.equals(obj.opt("allowAdd"));
        }
        private static String field(JSONObject obj, String name, int min, int max) {
            Object value = obj.opt(name);
            if (!(value instanceof String)) throw new IllegalArgumentException();
            String raw = (String)value, text = raw.trim();
            if (text.length() < min || text.length() > max || compact(text).isEmpty()
                    || Pattern.compile("[\\p{Cc}\\p{Cf}\\p{Zl}\\p{Zp}]").matcher(raw).find())
                throw new IllegalArgumentException();
            return text;
        }
    }

    static void begin(MainActivity from, String json) {
        if (running() || hasResult() || !from.hasWindowFocus()) return;
        long now = SystemClock.elapsedRealtime();
        if (lastStart != 0 && now - lastStart < 950) {
            error("请稍后再查");
            return;
        }
        lastStart = now;
        PriceService s = connected;
        if (s == null) { error("请先开启饭比比无障碍服务"); return; }
        if (!s.unlocked()) { error("请解锁手机后再查"); return; }
        try {
            s.job = new Job(json);
        } catch (Exception invalid) {
            error("请检查菜名、分店或收货点，请勿输入个人信息");
            return;
        }
        try {
            s.listen(true);
            s.showStopBar();
            s.launchNext();
        } catch (RuntimeException unavailable) {
            s.finish("系统未允许显示停止条或查价", false);
        }
    }

    static void error(String message) {
        State failure = new State();
        failure.status[0] = message;
        failure.status[1] = "未查询";
        failure.emit(false);
    }

    static void cancel(boolean returnToApp) {
        PriceService s = connected;
        if (s != null) s.finish("已停止查价", returnToApp);
    }

    @Override protected void onServiceConnected() {
        super.onServiceConnected();
        connected = this;
        listen(false);
        MainActivity.serviceReady();
    }

    private void listen(boolean enabled) {
        AccessibilityServiceInfo info = getServiceInfo();
        if (info == null) return;
        info.packageNames = TARGETS.clone();
        info.eventTypes = enabled ? AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED
                | AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED : 0;
        setServiceInfo(info);
    }

    @Override public void onAccessibilityEvent(AccessibilityEvent e) {
        // Do not read event text, source, notification contents or any non-target window.
        if (job == null || e == null || !job.expected.contentEquals(safe(e.getPackageName()))) return;
        if (e.getEventType() == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED
                && Pattern.compile("login|captcha|cashier|paypassword|verifyidentity", Pattern.CASE_INSENSITIVE)
                    .matcher(safe(e.getClassName())).find()) {
            finish("遇到登录、验证或收银页面，已停止", true);
        }
    }

    @Override public void onInterrupt() { finish("系统中断了查价", false); }

    private void disconnect() {
        finish("无障碍服务已关闭", false);
        if (connected == this) connected = null;
        MainActivity.serviceReady();
    }

    @Override public boolean onUnbind(Intent intent) {
        disconnect();
        return super.onUnbind(intent);
    }

    @Override public void onDestroy() {
        disconnect();
        super.onDestroy();
    }

    private boolean unlocked() {
        PowerManager power = (PowerManager)getSystemService(POWER_SERVICE);
        KeyguardManager guard = (KeyguardManager)getSystemService(KEYGUARD_SERVICE);
        return power != null && guard != null && power.isInteractive() && !guard.isKeyguardLocked();
    }

    private int dp(int px) {
        return Math.round(px * getResources().getDisplayMetrics().density);
    }

    private void showStopBar() {
        TextView bar = new TextView(this);
        bar.setTextColor(Color.WHITE);
        bar.setTextSize(13);
        bar.setMaxLines(2);
        bar.setMaxWidth(dp(286));
        bar.setMinHeight(dp(48));
        bar.setGravity(Gravity.CENTER);
        bar.setPadding(dp(15), dp(6), dp(15), dp(6));
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(Color.rgb(25, 78, 60));
        bg.setCornerRadius(dp(20));
        bar.setBackground(bg);
        bar.setElevation(dp(4));
        bar.setOnClickListener(v -> finish("已手动停止", true));
        bar.setOnTouchListener((v, e) -> {
            if (e.getActionMasked() == MotionEvent.ACTION_OUTSIDE) {
                // Cancel on an outside touch. Do not inspect touch position or emulate a gesture.
                finish("检测到手动操作，已停止", false);
                return true;
            }
            return false;
        });
        WindowManager.LayoutParams lp = new WindowManager.LayoutParams(
                WindowManager.LayoutParams.WRAP_CONTENT, WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL
                        | WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH, PixelFormat.TRANSLUCENT);
        lp.gravity = Gravity.TOP | Gravity.CENTER_HORIZONTAL;
        lp.y = dp(8);
        ((WindowManager)getSystemService(WINDOW_SERVICE)).addView(bar, lp);
        stopBar = bar;
    }

    private void progress(String message) {
        if (job == null) return;
        int slot = job.state.slot;
        job.state.status[slot] = message;
        stopBar.setText((slot == 0 ? "淘宝" : "美团") + " · " + message + "    × 停止");
        job.state.emit(true);
    }

    private void finish(String reason, boolean returnToApp) {
        if (job == null) return;
        Job done = job;
        job = null;
        main.removeCallbacks(nextFrame);
        try { listen(false); } catch (RuntimeException ignored) { /* Service may be unbinding. */ }
        if (stopBar != null) {
            try {
                ((WindowManager)getSystemService(WINDOW_SERVICE)).removeViewImmediate(stopBar);
            } catch (RuntimeException ignored) { /* Already detached. */ }
            stopBar = null;
        }
        if (reason != null) {
            done.state.status[done.state.slot] = reason;
            if (done.state.slot == 0) done.state.status[1] = "未查询";
        }
        done.state.emit(false);
        if (!returnToApp || !unlocked()) return;
        try {
            Intent home = new Intent(this, MainActivity.class)
                    .setAction("cn.fanbibi.local.PRICE_RETURN")
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP
                            | Intent.FLAG_ACTIVITY_SINGLE_TOP);
            startActivity(home);
        } catch (RuntimeException blocked) { /* The next foreground resume drains pending. */ }
    }

    private void launchNext() {
        Job j = job;
        int slot = j.state.slot;
        j.previous = j.expected.isEmpty() ? getPackageName() : j.expected;
        j.wentBack = j.leftMenu = j.added = false;
        j.actions = 0;
        j.session = j.state.search ? new PriceSession(slot, j.query)
                : new PriceSession(slot, j.shop, j.dish, j.area, j.allowAdd);
        j.launched = SystemClock.elapsedRealtime();
        progress(j.state.search ? "正在打开外卖搜索" : "正在打开");
        String[] packages = slot == 0 ? new String[]{TAOBAO} : new String[]{TAKEOUT, MEITUAN};
        for (String pkg : packages) {
            try {
                Intent app = getPackageManager().getLaunchIntentForPackage(pkg);
                if (app == null || app.getComponent() == null
                        || !pkg.equals(app.getComponent().getPackageName())) continue;
                j.expected = pkg;
                startActivity(app.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
                main.postDelayed(nextFrame, FRAME);
                return;
            } catch (RuntimeException ignored) { /* A package may be disabled. */ }
        }
        // The previous package is still the foreground owner if a launch was unavailable.
        j.expected = j.previous;
        sideDone("应用未安装或无法打开");
    }

    private void sideDone(String reason) {
        job.state.status[job.state.slot] = reason;
        if (job.state.slot == 1) {
            finish(null, true);
            return;
        }
        job.state.slot = 1;
        launchNext();
    }

    private void tick() {
        Job j = job;
        if (j == null) return;
        try {
            if (!unlocked()) { finish("屏幕已关闭或锁定", false); return; }
            long now = SystemClock.elapsedRealtime();
            if (now - j.started >= TOTAL) { finish("查询已超时", true); return; }
            AccessibilityNodeInfo root = getRootInActiveWindow();
            PriceSession.Window window = j.session.window(root == null ? null : safe(root.getPackageName()),
                    j.expected, j.previous, now - j.launched);
            if (window != PriceSession.Window.READ || root == null) {
                if (root != null) root.recycle();
                if (window == PriceSession.Window.WAIT) schedule();
                else if (window == PriceSession.Window.LEAVE) finish("已离开目标应用，查价停止", false);
                else finish("当前窗口不可读取，已停止", false);
                return;
            }
            try (Snapshot page = new Snapshot(j.expected)) {
                if (now - j.launched >= PER_APP) {
                    root.recycle();
                    sideDone("查询超时");
                    return;
                }
                page.visit(root, -1, 0);
                if (page.sensitive) { finish("遇到登录、验证或支付，已停止", true); return; }
                if (page.incomplete) { sideDone("无法安全读取完整页面"); return; }
                AutoRoute.Action a = j.session.step(page.nodes);
                switch (a.type) {
                    case "stop":
                        if (BLOCK.matcher(a.value).find() || a.value.contains("验证") || a.value.contains("交易状态")) {
                            finish("遇到登录、验证或交易状态，已停止", true);
                        } else sideDone(a.value);
                        return;
                    case "results": {
                        if (!j.state.search || page.checkout) {
                            finish("未能确认外卖搜索页", true);
                            return;
                        }
                        List<DishCards.Item> items = DishCards.read(page.nodes, j.query);
                        if (j.state.slot == 0) j.first = items;
                        else {
                            // No page text, individual search histories or list prices cross the bridge.
                            for (DishCards.Item item : DishCards.common(j.first, items))
                                j.state.matches.put(new JSONArray().put(item.shop).put(item.dish));
                        }
                        sideDone(items.isEmpty() ? "未识别到明确的分店和餐品" : "找到 " + items.size() + " 份可核对的餐品");
                        return;
                    }
                    case "quote":
                        if (j.state.search) { finish("搜餐时已停止进入结算", true); return; }
                        int slot = j.state.slot;
                        j.state.prices[slot] = j.session.confirmedCents;
                        j.state.at[slot] = System.currentTimeMillis();
                        sideDone("已核对结算价");
                        return;
                    case "wait":
                        if (!a.value.equals(j.state.status[j.state.slot])) progress(a.value);
                        break;
                    case "click":
                    case "back":
                    case "backMenu":
                    case "input":
                    case "scroll":
                        if (++j.actions > 21 || !act(j, page, a)) {
                            finish("页面或操作目标已变，查价停止", true);
                            return;
                        }
                        progress("input".equals(a.type) ? (j.state.search ? "填写菜名" : "填写门店名称") : a.value);
                        break;
                    default:
                        finish("操作不在允许范围内", true);
                        return;
                }
            }
            schedule();
        } catch (RuntimeException unexpected) {
            finish("系统暂时无法读取页面，查价停止", false);
        }
    }

    private void schedule() {
        if (job != null) main.postDelayed(nextFrame, FRAME);
    }

    private boolean act(Job j, Snapshot page, AutoRoute.Action a) {
        if (j != job || !unlocked()) return false;
        AccessibilityNodeInfo fresh = getRootInActiveWindow();
        if (fresh == null) return false;
        if (!j.expected.equals(safe(fresh.getPackageName()))) {
            fresh.recycle();
            finish("已离开目标应用，查价停止", false);
            return false;
        }
        // Re-read the active tree, including every label in the target's subtree. A
        // changed, incomplete or mixed-package tree invalidates this planned action.
        try (Snapshot check = new Snapshot(j.expected)) {
            check.visit(fresh, -1, 0);
            if (check.incomplete || check.sensitive || !check.sameAs(page) || !unlocked()) return false;
            long now = SystemClock.elapsedRealtime();
            if (now - j.launched >= PER_APP || now - j.started >= TOTAL) return false;
            if ("back".equals(a.type)) {
                if (j.wentBack || j.actions != 1 || !check.checkout) return false;
                j.wentBack = true;
                return performGlobalAction(GLOBAL_ACTION_BACK);
            }
            if ("backMenu".equals(a.type)) {
                if (!j.state.search || j.leftMenu || check.checkout
                        || j.actions != (j.wentBack ? 2 : 1) || !AutoRoute.mayLeaveMenu(check.nodes)) return false;
                j.leftMenu = true;
                return performGlobalAction(GLOBAL_ACTION_BACK);
            }
            if (a.index < 0 || a.index >= check.live.size()) return false;
            AccessibilityNodeInfo target = check.live.get(a.index);
            if (!target.refresh() || !target.isVisibleToUser() || !target.isEnabled() || target.isPassword()
                    || !j.expected.equals(safe(target.getPackageName()))
                    || !label(target).equals(check.nodes.get(a.index).text)) return false;
            if ("scroll".equals(a.type)) {
                return target.isScrollable() && !target.isEditable() && !check.checkout
                        && target.performAction(AccessibilityNodeInfo.ACTION_SCROLL_FORWARD);
            }
            if ("input".equals(a.type)) {
                String term = j.state.search ? j.query : j.shop;
                if (!target.isEditable() || check.checkout || !term.equals(a.value)
                        || FORBIDDEN_TARGET.matcher(compact(label(target))).find()
                        || AutoRoute.isSensitiveField(label(target))
                        || AutoRoute.isSensitiveField(safe(target.getContentDescription()))
                        || (Build.VERSION.SDK_INT >= 26
                            && AutoRoute.isSensitiveField(safe(target.getHintText())))) return false;
                Bundle arg = new Bundle();
                arg.putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, term);
                return target.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, arg);
            }
            if (!"click".equals(a.type) || !target.isClickable() || target.isEditable()
                    || target.isScrollable() || check.checkout) return false;
            String action = check.allowedClick(a.index, compact(j.shop));
            if (action.isEmpty()) return false;
            if (j.state.search && !AutoRoute.isSearchLabel(action)
                    && !(j.state.slot == 0 ? action.equals("淘宝闪购")
                    : action.equals("美团外卖") || action.equals("外卖"))) return false;
            if (ADD.matcher(action).matches()) {
                if (!j.allowAdd || j.added) return false;
                j.added = true;
            }
            return target.performAction(AccessibilityNodeInfo.ACTION_CLICK);
        }
    }

    private static String safe(CharSequence value) { return value == null ? "" : value.toString(); }
    private static String label(AccessibilityNodeInfo n) {
        String text = safe(n.getText()).trim();
        if (!text.isEmpty()) return text;
        String description = safe(n.getContentDescription()).trim();
        if (n.isEditable() && Build.VERSION.SDK_INT >= 26 && description.isEmpty())
            return safe(n.getHintText()).trim();
        return description;
    }
    private static final Pattern SPACE = Pattern.compile("[\\s\\p{Z}\\u200B-\\u200F\\uFEFF]+");
    private static String compact(String s) {
        return SPACE.matcher(Normalizer.normalize(s, Normalizer.Form.NFKC)).replaceAll("");
    }

    /** A single frame, never retained by the run or sent to the embedded HTML. */
    private static final class Snapshot implements AutoCloseable {
        final ArrayList<AutoRoute.Node> nodes = new ArrayList<>();
        final ArrayList<AccessibilityNodeInfo> live = new ArrayList<>();
        final String pkg;
        boolean incomplete, sensitive, checkout;
        int visited;

        Snapshot(String pkg) { this.pkg = pkg; }

        void visit(AccessibilityNodeInfo n, int parent, int depth) {
            if (n == null) { incomplete = true; return; }
            if (++visited > 650 || depth > 42 || !pkg.equals(safe(n.getPackageName()))) {
                incomplete = true;
                n.recycle();
                return;
            }
            if (!n.isVisibleToUser()) { n.recycle(); return; }
            if (n.isPassword()) { sensitive = true; n.recycle(); return; }
            int id = nodes.size();
            live.add(n);
            String raw = label(n);
            if (raw.length() > 2_000) { incomplete = true; return; }
            String text = compact(raw);
            if (BLOCK.matcher(text).find() || BLOCK.matcher(compact(safe(n.getContentDescription()))).find()) {
                sensitive = true;
                return;
            }
            // Use the same read-only markers as the route and amount verifier.
            // Unknown submit-label variants must still block all clicks.
            if (AutoRoute.hasCheckoutMarker(raw) || AutoRoute.hasCheckoutMarker(safe(n.getContentDescription()))
                    || text.equals("立即支付") || text.equals("去支付")
                    || text.equals("立即下单") || text.equals("确认并支付")) checkout = true;
            boolean enabled = n.isEnabled();
            nodes.add(new AutoRoute.Node(parent, raw, enabled && n.isClickable(),
                    n.isEditable(), enabled && n.isScrollable()));
            int count = n.getChildCount();
            if (count < 0 || count > 650) { incomplete = true; return; }
            for (int i = 0; i < count && !sensitive && !incomplete; i++) {
                visit(n.getChild(i), id, depth + 1);
            }
        }

        boolean sameAs(Snapshot prior) {
            if (nodes.isEmpty() || nodes.size() != prior.nodes.size()) return false;
            for (int i = 0; i < nodes.size(); i++) {
                AutoRoute.Node x = nodes.get(i), y = prior.nodes.get(i);
                if (x.parent != y.parent || !x.text.equals(y.text) || x.clickable != y.clickable
                        || x.editable != y.editable || x.scrollable != y.scrollable
                        || !live.get(i).equals(prior.live.get(i))) return false;
            }
            return true;
        }

        String allowedClick(int index, String shop) {
            String approved = "";
            for (int i = index; i < nodes.size(); i++) {
                int ancestor = i;
                while (ancestor > index) ancestor = nodes.get(ancestor).parent;
                if (ancestor != index) break;
                String value = compact(nodes.get(i).text);
                if (FORBIDDEN_TARGET.matcher(value).find()
                        || FORBIDDEN_TARGET.matcher(compact(safe(live.get(i).getContentDescription()))).find())
                    return "";
                if (NAV.matcher(value).matches() || AutoRoute.isSearchLabel(value)
                        || ADD.matcher(value).matches() || (!shop.isEmpty() && value.equals(shop))) {
                    if (!approved.isEmpty() && !value.equals(approved)) return "";
                    approved = value;
                }
            }
            return approved;
        }

        @Override public void close() {
            for (AccessibilityNodeInfo n : live) n.recycle();
            live.clear();
            nodes.clear();
        }
    }
}
