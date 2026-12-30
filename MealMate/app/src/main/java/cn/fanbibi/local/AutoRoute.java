package cn.fanbibi.local;

import java.text.Normalizer;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * One run on one platform. The caller supplies only the active app's visible
 * accessibility nodes and performs at most one returned action per frame.
 * No coordinates, payment controls, time-based retries or saved screen text.
 */
final class AutoRoute {
    static final class Node {
        final int parent;
        final String text;
        final boolean clickable, editable, scrollable;

        Node(int parent, String text, boolean clickable, boolean editable, boolean scrollable) {
            this.parent = parent;
            this.text = text == null ? "" : text;
            this.clickable = clickable;
            this.editable = editable;
            this.scrollable = scrollable;
        }
    }

    static final class Action {
        final String type;
        final int index;
        final String value;

        Action(String type, int index, String value) {
            this.type = type;
            this.index = index;
            this.value = value;
        }
    }

    private enum Phase {
        START, BACK, LEFT_MENU, CATEGORY, SEARCH, FILLED, RESULTS, OPENING, MENU, ADDED, CHECKOUT, QUOTE, STOP
    }

    private static final String[] SEARCH = {"搜索", "搜一搜", "搜索一下"};
    private static final String[] FIELD = {"搜索商家或商品", "搜索商品或店铺", "搜索店铺", "搜索商家",
            "搜索店铺或商品", "搜索商家、商品", "搜索商家/商品", "搜索外卖商家或商品"};
    private static final String[] FOOD_FIELDS = {"搜索商家或商品", "搜索商家、商品", "搜索商家/商品", "搜索外卖商家或商品"};
    private static final String[] MENU_TABS = {"点餐", "点菜", "点单", "菜单", "全部菜品"};
    private static final String[] HINTS = {"历史搜索", "搜索历史", "搜索发现", "热门搜索", "猜你想搜", "搜索建议"};
    private static final String[] FILTERS = {"综合排序", "距离优先", "距离最近", "全部商家"};
    private static final String[] LIST_TABS = {"综合", "筛选", "商家", "店铺"};
    private static final Pattern TAKEOUT = Pattern.compile("配送费|起送|外卖配送|蜂鸟专送|美团专送|预计送达|商家自送|蜂鸟众包|美团快送");
    private static final Pattern BRANCH = Pattern.compile(
            ".{2,39}店[)】\\]]?|.+\\([^()]{0,18}(?:路|街|巷|镇|村|园区|校区|大学城|广场|大厦|中心|地铁站|车站|机场|商场|东门|西门|南门|北门)\\)");
    private static final Pattern GLOBAL_SEARCH = Pattern.compile("搜索宝贝|搜索淘宝|搜索天猫|搜索商品或品牌|淘宝热搜|全网搜索");
    private static final String[] ADD = {"+", "加购", "加入购物车", "加入餐袋", "添加到购物车"};
    private static final String[] CHECKOUT = {"去结算", "结算"};
    // Markers only. Never include a submit control in the action allowlist.
    private static final String AMOUNT = "(?:0|[1-9][0-9]{0,3})(?:[.][0-9]{1,2})?";
    private static final Pattern LINES = Pattern.compile("[\\r\\n]+");
    private static final Pattern SUBMIT = Pattern.compile(
            "(?:提交订单|提交并支付|确认下单)(?::?(?:¥" + AMOUNT + "元?|" + AMOUNT + "元))?");
    private static final Pattern RISK = Pattern.compile(
            "验证码|登录|登陆|安全验证|验证身份|身份验证|人机验证|滑块|滑动验证|请完成验证|拖动拼图|"
            + "访问.{0,3}频繁|操作.{0,3}频繁|请求.{0,3}频繁|过于频繁|稍后重试|稍后再试|限流|风险提示|存在风险|账号异常|账户异常|"
            + "系统繁忙|网络异常|交易异常|访问受限|异常访问|付款成功|支付成功|订单已提交|下单成功|支付密码|收银台|安全校验|短信校验|等待支付|待付款");
    private static final Pattern UNSAFE = Pattern.compile(
            "支付|付款|提交|下单|购买|抢购|立即买|确认订单|开通|领券|续费|授权|清空|删除|加入会员|拼单|买单|充值|退款|绑定|修改地址");
    private static final Pattern PRIVATE_FIELD = Pattern.compile(
            "电话|手机|短信|身份证|联系|姓名|住址|收货|地址|地点|位置|小区|门牌|楼层|城市|定位|备注|密码|邮箱|验证码|留言|发票|收餐人");
    private static final Pattern OTHER_SEARCH = Pattern.compile(
            "(?:搜索|输入|选择|新增|修改|切换|添加|编辑)(?:您的|你的|当前)?(?:收货|送餐|配送|所在)?(?:地址|位置|地点|小区|城市|附近地点|联系人)|地址搜索|定位到当前位置");
    private static final Pattern OPTION = Pattern.compile(
            "选规格|选口味|选做法|多规格|选套餐|选择规格|必选|起购|起售|至少购买|售罄|售完|已抢光|"
            + "已下架|暂不可售|暂不售卖|暂不供应|预售|加价换购");
    private static final Pattern EMPTY = Pattern.compile(
            "(?:您[的]?)?(?:购物车|餐袋)(?:为空|是空的|空空如也|空空的|暂无商品|还没有商品)"
            + "|(?:还|尚)?(?:未|没有|没)(?:选购|选择|添加)(?:任何)?商品");
    private static final Pattern COUNT = Pattern.compile(
            "(?:购物车|餐袋|已选商品|已选购|已选|共)(?:内|中|里)?(?:已选)?(?:共)?[:，,]?(\\d+)(?:件|份|个)(?:商品|餐品)?");
    private static final Pattern QUANTITY = Pattern.compile("(?:[xX×]|数量:?|已选)(\\d+)(?:份|件)?");
    private static final Pattern ROW_DETAIL = Pattern.compile(
            "(?:原价|券后价?|折后价?|特价|现价)?:?¥?[0-9]+(?:[.][0-9]{1,2})?元?"
            + "|(?:月售|已售|好评率|评分|销量):?[0-9]+(?:[.][0-9]+)?万?\\+?(?:%|份|件)?");
    private static final Pattern LOADING = Pattern.compile("加载中|正在加载|请稍候|正在搜索|正在刷新");
    private static final Pattern SPACE = Pattern.compile("[\\s\\p{Z}\\u200B-\\u200F\\uFEFF]+");

    private final int platform;
    private final String input, shop, dish;
    private final boolean allowAdd, discovery;
    private final String keyword;
    private int beforeSubmit, candidateFrame, candidateTick = -1;
    private boolean refreshRequired;
    private Phase phase = Phase.START;
    private String failure;
    private int ticks, idle, scrolls;
    private boolean scrolled;
    private int oldFrame, pendingAdd = -1, addFrame, addTick;
    private boolean navigated;
    private int previousFrame;

    AutoRoute(int platform, String shop, String dish, boolean allowAdd) {
        this.platform = platform;
        this.input = shop == null ? "" : shop;
        this.shop = norm(input);
        this.dish = norm(dish);
        this.allowAdd = allowAdd;
        this.keyword = "";
        this.discovery = false;
    }

    // Search is intentionally a separate mode: no store, product, basket or
    // checkout action is reachable until the caller starts a pricing route.
    AutoRoute(int platform, String keyword) {
        this.platform = platform;
        this.input = keyword == null ? "" : keyword;
        this.keyword = norm(input);
        this.shop = this.dish = "";
        this.allowAdd = false;
        this.discovery = true;
    }

    private static String norm(String s) {
        if (s == null) return "";
        return SPACE.matcher(Normalizer.normalize(s, Normalizer.Form.NFKC)).replaceAll("");
    }

    private static boolean oneOf(String value, String... labels) {
        for (String label : labels) if (label.equals(value)) return true;
        return false;
    }

    static boolean isSearchLabel(String compactText) {
        return oneOf(compactText, FIELD) || oneOf(compactText, SEARCH);
    }

    static boolean checkoutTitle(String normalized) {
        return oneOf(normalized, "确认订单", "订单确认", "核对订单", "填写订单", "确认外卖订单");
    }

    static boolean checkoutSubmit(String normalized) {
        return SUBMIT.matcher(normalized).matches();
    }

    // Read-only checkout markers may be grouped in a multiline description.
    // Do not split navigation targets: actions still need a single exact label.
    static boolean hasCheckoutMarker(String raw) {
        if (raw.isEmpty()) return false;
        for (String line : LINES.split(raw)) {
            String t = norm(line);
            if (checkoutTitle(t) || t.startsWith("提交订单") || t.startsWith("提交并支付")
                    || t.startsWith("确认下单")) return true;
        }
        return false;
    }

    static boolean isSensitiveField(String text) {
        return PRIVATE_FIELD.matcher(norm(text)).find();
    }

    private Action stop(String reason) {
        phase = Phase.STOP;
        failure = reason;
        return new Action("stop", -1, reason);
    }

    private Action waitFor(String reason) {
        return new Action("wait", -1, reason);
    }

    private Action move(Phase next, String type, int index, String reason) {
        navigated = true;
        phase = next;
        idle = 0;
        pendingAdd = -1;
        scrolled = false;
        if (next != Phase.RESULTS && next != Phase.MENU) scrolls = 0;
        return new Action(type, index, reason);
    }

    private Action click(Phase next, int index, String reason) {
        if (index < 0) return stop("按钮不唯一或不可操作");
        return move(next, "click", index, reason);
    }

    /** -1 is absent. -2 is ambiguous or unsafe. Never run a negative index. */
    static final class Screen {
        final List<Node> nodes;
        final String[] text;
        int signature;
        boolean valid = true;

        Screen(List<Node> nodes) {
            this.nodes = nodes;
            text = new String[nodes.size()];
            for (int i = 0; i < text.length; i++) {
                Node node = nodes.get(i);
                if (node == null || node.parent < -1 || node.parent >= text.length || node.parent == i) {
                    valid = false;
                    return;
                }
                text[i] = norm(node.text);
                signature = signature * 31 + text[i].hashCode() + node.parent;
                signature = signature * 31 + (node.clickable ? 1 : 0)
                        + (node.editable ? 2 : 0) + (node.scrollable ? 4 : 0);
            }
            for (int i = 0; i < text.length; i++) {
                int p = i;
                for (int depth = 0; p >= 0; depth++) {
                    if (depth > 80) { valid = false; return; }
                    p = nodes.get(p).parent;
                }
            }
        }

        boolean contains(Pattern pattern) {
            for (String s : text) if (pattern.matcher(s).find()) return true;
            return false;
        }

        boolean has(String... labels) {
            for (int i = 0; i < text.length; i++) {
                if (!nodes.get(i).editable && oneOf(text[i], labels)) return true;
            }
            return false;
        }

        boolean inside(int i, int ancestor) {
            for (; i >= 0; i = nodes.get(i).parent) if (i == ancestor) return true;
            return false;
        }

        int uniqueText(String value) {
            int index = -1;
            for (int i = 0; i < text.length; i++) {
                if (!nodes.get(i).editable && text[i].equals(value)) {
                    if (index >= 0) return -2;
                    index = i;
                }
            }
            return index;
        }

        // Only a tightly bound, unambiguous semantic target is actionable.
        int target(int label) {
            String wanted = text[label];
            int i = label;
            for (int depth = 0; i >= 0 && depth <= 3; depth++, i = nodes.get(i).parent) {
                Node n = nodes.get(i);
                if (n.scrollable || n.editable || (!text[i].isEmpty() && !text[i].equals(wanted))) return -2;
                if (!n.clickable) continue;
                for (int j = 0; j < text.length; j++) {
                    if (!inside(j, i)) continue;
                    Node child = nodes.get(j);
                    if (UNSAFE.matcher(text[j]).find() || child.scrollable || child.editable
                            || (j != i && child.clickable && !text[j].equals(wanted))) return -2;
                    if (!text[j].equals(wanted) && (oneOf(text[j], ADD) || oneOf(text[j], CHECKOUT)
                            || oneOf(text[j], SEARCH) || oneOf(text[j], FIELD))) return -2;
                }
                return i;
            }
            return -1;
        }

        int button(String... labels) {
            int result = -1;
            for (int i = 0; i < text.length; i++) {
                if (nodes.get(i).editable || !oneOf(text[i], labels)) continue;
                int target = target(i);
                if (target == -2 || (target >= 0 && result >= 0 && result != target)) return -2;
                if (target >= 0) result = target;
            }
            return result;
        }

        int editor() {
            int result = -1;
            for (int i = 0; i < text.length; i++) {
                if (!nodes.get(i).editable) continue;
                if (result >= 0) return -2;
                result = i;
            }
            return result;
        }

        boolean takeout() {
            // The previous search query itself cannot establish the surrounding channel.
            for (int i = 0; i < text.length; i++) {
                if (nodes.get(i).editable) continue;
                if (TAKEOUT.matcher(text[i]).find()
                        || oneOf(text[i], "外卖商家", "外卖搜索", "外卖美食", "搜索外卖商家或商品", "美食外卖")
                        || (!nodes.get(i).clickable && oneOf(text[i], "淘宝闪购", "美团外卖", "外卖"))) return true;
            }
            return false;
        }

        // All stages must agree on a results page, even when store cards have
        // their own cart, ordering tabs and independently clickable add buttons.
        boolean resultPage() {
            return has(FILTERS) || (has(LIST_TABS) && takeout());
        }

        boolean menuPage() {
            if (!has(MENU_TABS) || resultPage() || has(HINTS) || contains(OTHER_SEARCH) || contains(GLOBAL_SEARCH)
                    || has("立即支付", "去支付", "去付款", "立即下单", "确认支付", "确认付款", "支付订单")
                    || !(contains(EMPTY) || contains(COUNT) || has(CHECKOUT))) return false;
            int field = editor();
            if (field != -1 && (field < 0 || !oneOf(text[field], "搜索店内商品", "搜索店内菜品", "店内搜索")))
                return false;
            int branches = 0;
            for (int i = 0; i < nodes.size(); i++) {
                if (hasCheckoutMarker(nodes.get(i).text)) return false;
                if (BRANCH.matcher(text[i]).matches() && !nodes.get(i).editable) branches++;
            }
            return branches == 1;
        }

        boolean finalPage() {
            boolean title = false, details = false;
            for (int i = 0; i < nodes.size(); i++) {
                Node n = nodes.get(i);
                if (n.editable || text[i].isEmpty()) continue;
                boolean grouped = n.text.indexOf('\n') >= 0 || n.text.indexOf('\r') >= 0;
                String[] lines = grouped ? LINES.split(n.text) : null;
                for (int j = 0; j < (grouped ? lines.length : 1); j++) {
                    String value = grouped ? norm(lines[j]) : text[i];
                    if (checkoutSubmit(value)) return true;
                    if (checkoutTitle(value)) title = true;
                    if (oneOf(value, "立即支付", "去支付", "确认支付", "确认并支付", "立即下单",
                            "配送地址", "收货地址", "配送时间", "尽快送达", "立即送出", "立即配送",
                            "立即送达", "尽快配送", "预计送达")) details = true;
                }
            }
            return title && details;
        }
    }

    static boolean mayLeaveMenu(List<Node> nodes) {
        if (nodes == null || nodes.isEmpty()) return false;
        Screen s = new Screen(nodes);
        return s.valid && !s.contains(RISK) && !s.contains(LOADING) && s.menuPage();
    }

    Action step(List<Node> nodes) {
        if (phase == Phase.STOP) return stop(failure);
        if (platform < 0 || platform > 1) return stop("未知平台");
        if (discovery) {
            if (input.length() > 28 || !keyword.matches("[\\p{L}\\p{N}()·+&-]+")
                    || !keyword.matches(".*\\p{L}.*") || keyword.matches(".*[0-9]{7,}.*")
                    || RISK.matcher(keyword).find()
                    || UNSAFE.matcher(keyword).find() || isSensitiveField(keyword)
                    || input.matches("(?s).*[\\p{Cc}\\p{Cf}\\p{Zl}\\p{Zp}].*")
                    || isSearchLabel(keyword) || oneOf(keyword, ADD) || oneOf(keyword, CHECKOUT))
                return stop("请只填写想吃的餐品名");
        } else if (shop.isEmpty() || dish.isEmpty()
                || shop.equals(dish) || input.length() > 100 || dish.length() > 100
                || input.indexOf('\n') >= 0 || input.indexOf('\r') >= 0
                || UNSAFE.matcher(shop).find() || oneOf(shop, ADD) || oneOf(shop, CHECKOUT)
                || oneOf(shop, SEARCH) || oneOf(shop, FIELD)) return stop("请核对门店全称和单品名称");
        if (++ticks > 110 || ++idle > 18) {
            if (!discovery) return stop("等待页面超时，请手动核对");
            if (phase == Phase.RESULTS) return stop("未能确认本轮搜索结果，请换个关键词重试");
            if (phase == Phase.BACK || phase == Phase.LEFT_MENU) return stop("未能从上次点餐页返回外卖搜索");
            return stop("未能确认外卖搜索入口");
        }
        if (nodes == null || nodes.isEmpty()) {
            pendingAdd = -1;
            return waitFor("等待页面显示");
        }
        Screen s = new Screen(nodes);
        if (!s.valid) return stop("页面结构不完整");
        if (s.contains(RISK)) return stop("遇到验证、登录或交易状态，已停止");
        if (s.contains(LOADING)) {
            // A repeated keyword can yield an identical page after a loading screen.
            if (discovery && phase == Phase.RESULTS) {
                navigated = false;
                refreshRequired = false;
            }
            pendingAdd = -1;
            return waitFor("等待页面加载");
        }
        if (navigated && previousFrame == s.signature) return waitFor("等待页面切换");
        navigated = false;
        previousFrame = s.signature;
        if (s.finalPage()) {
            if (phase == Phase.CHECKOUT || phase == Phase.QUOTE) {
                phase = Phase.QUOTE;
                return new Action("quote", -1, "核对新结算页");
            }
            // A checkout restored from a previous run is never a fresh quote.
            if (phase == Phase.START) return move(Phase.BACK, "back", -1,
                    discovery ? "从上次订单预览返回" : "返回菜单刷新上次结算");
            if (phase == Phase.BACK) return waitFor("等待返回菜单");
            return stop("意外进入结算页，请手动核对");
        }
        if (phase == Phase.CHECKOUT || phase == Phase.QUOTE) return waitFor("等待新结算页");
        if (s.has("立即支付", "确认支付", "去支付", "立即下单", "确认并支付", "收银台",
                "确认订单", "核对订单", "订单确认", "填写订单", "确认外卖订单",
                "确认付款", "支付订单")) return waitFor("等待页面状态明确");
        if (scrolled && s.signature == oldFrame) return waitFor("等待列表更新");
        scrolled = false;

        if (s.contains(OTHER_SEARCH)) return stop("当前为地址或个人信息页面");
        boolean hints = s.has(HINTS);
        if (discovery) return discover(s, hints);
        int title = s.uniqueText(shop);
        boolean results = s.resultPage();
        boolean inMenu = s.has(CHECKOUT) || s.has("清空购物车", "点菜", "点餐", "已选商品")
                || s.contains(EMPTY) || s.contains(COUNT);
        if (phase == Phase.MENU || phase == Phase.ADDED || (title >= 0 && inMenu && !results)) {
            if (title == -2) return stop("门店名称重复");
            if (title < 0 || !inMenu) {
                pendingAdd = -1;
                return waitFor("等待门店与购物车信息");
            }
            // Search results can expose a store card with dishes and cart controls.
            int field = s.editor();
            boolean shopSearch = field >= 0 && oneOf(s.text[field], "搜索店内商品", "搜索店内菜品", "店内搜索");
            if (hints || results || (field != -1 && !shopSearch))
                return waitFor("等待进入独立门店页面");
            if (phase != Phase.ADDED && phase != Phase.MENU) {
                phase = Phase.MENU;
                idle = scrolls = 0;
            }
            return menu(s, title);
        }
        if (phase == Phase.OPENING || phase == Phase.BACK) return waitFor("等待目标菜单");
        if (inMenu && title < 0 && (s.has(CHECKOUT) || s.contains(EMPTY))) return waitFor("未找到指定分店");

        boolean list = results || s.has(LIST_TABS);
        int editor = s.editor();
        boolean searched = phase == Phase.RESULTS || (list && !hints);
        if (searched && !hints && title == -2) return stop("结果中有多家同名分店");
        if (searched && !hints && title >= 0) {
            int target = s.target(title);
            if (target == -1) return waitFor("等待门店按钮");
            return click(Phase.OPENING, target, "进入指定分店");
        }
        if (phase == Phase.RESULTS) {
            if (s.has("未找到相关商家", "没有搜索结果", "暂无搜索结果")) return stop("未找到该分店");
            return list && !hints ? scroll(s, "查找指定分店") : waitFor("等待搜索结果");
        }
        return search(s, hints, list, editor, false);
    }

    private Action discover(Screen s, boolean hints) {
        int editor = s.editor();
        if (editor == -2) return stop("搜索框不唯一");
        boolean list = s.has(FILTERS) || s.has(LIST_TABS);
        if (s.contains(GLOBAL_SEARCH)) {
            // A cold marketplace home may still have a dedicated takeout tab.
            if (phase == Phase.START && !list && !hints) {
                int tab = platform == 0 ? s.button("淘宝闪购") : s.button("外卖", "美团外卖");
                if (tab >= 0) return click(Phase.CATEGORY, tab, "进入外卖频道");
            }
            return stop("无法确认外卖搜索入口");
        }
        if (phase == Phase.START || phase == Phase.BACK || phase == Phase.LEFT_MENU) {
            if (s.menuPage()) {
                if (phase == Phase.LEFT_MENU) return waitFor("等待离开上次的门店");
                return move(Phase.LEFT_MENU, "backMenu", -1, "返回外卖搜索页");
            }
            if (!list && (s.has(MENU_TABS) || s.has(CHECKOUT) || s.contains(EMPTY)))
                return waitFor("等待确认门店页面");
        }
        if (phase == Phase.RESULTS) {
            if (hints) return waitFor("等待搜索结果");
            if (s.has("未找到相关商家", "没有搜索结果", "暂无搜索结果", "未找到相关商品"))
                return stop("未搜到相关餐品");
            // A dish name in a result card cannot prove the search query.
            boolean echo = editor >= 0 && keyword.equals(s.text[editor]);
            if (editor == -1) {
                for (String label : s.text) {
                    if (oneOf(label, FILTERS) || oneOf(label, LIST_TABS)) break;
                    if (keyword.equals(label)) { echo = true; break; }
                }
            }
            if (!echo || !s.resultPage())
                return waitFor("核对本次搜索词和结果列表");
            // A list header can render several frames before the first card.
            if (idle < 7 && !s.contains(BRANCH)) return waitFor("等待分店和餐品加载");
            int digest = resultDigest(s);
            if (refreshRequired && digest == beforeSubmit) return waitFor("等待旧结果刷新");
            if (candidateFrame != digest || candidateTick + 1 != ticks) {
                candidateFrame = digest;
                candidateTick = ticks;
                return waitFor("核对商家和餐品");
            }
            candidateTick = ticks;
            return new Action("results", -1, "已读取本轮搜索结果");
        }
        // After leaving a verified ordering menu, the platform may omit delivery
        // labels. The old query must still match a dish in a distinct branch card.
        // A cold start cannot rely on that previous navigation or generic filters.
        boolean restored = list && !hints && s.has(SEARCH) && (s.takeout()
                || (phase == Phase.LEFT_MENU && s.has(FILTERS) && editor >= 0
                && !DishCards.read(s.nodes, s.text[editor]).isEmpty()));
        return search(s, hints, list, editor, restored);
    }

    // Ignore a changing ETA, banner or promotion when deciding whether results
    // actually changed. Keep only a digest of store names and the queried dishes.
    private int resultDigest(Screen s) {
        int value = 1;
        for (int i = 0; i < s.text.length; i++) {
            String text = s.text[i];
            if (!s.nodes.get(i).editable && (BRANCH.matcher(text).matches() || text.contains(keyword)))
                value = 31 * value + text.hashCode();
        }
        return value;
    }

    private Action submit(Screen s, boolean list, boolean hints) {
        int button = s.button(SEARCH);
        if (button == -1) return waitFor("等待搜索按钮");
        if (discovery && list && !hints) {
            beforeSubmit = resultDigest(s);
            refreshRequired = true;
        }
        return click(Phase.RESULTS, button, discovery ? "搜索餐品" : "搜索指定分店");
    }

    private Action search(Screen s, boolean hints, boolean list, int editor, boolean restored) {
        String term = discovery ? keyword : shop;
        if (phase == Phase.FILLED) {
            if (editor == -2) return stop("搜索框不唯一");
            if (editor < 0 || !s.text[editor].equals(term)) return waitFor("核对搜索内容");
            return submit(s, list, hints);
        }
        boolean opening = phase == Phase.START || phase == Phase.LEFT_MENU || phase == Phase.BACK;
        if (opening && !list && !hints && !s.has(FIELD)) {
            int entry = platform == 0 ? s.button("淘宝闪购") : s.button("外卖", "美团外卖");
            if (entry != -1) return click(Phase.CATEGORY, entry, "进入外卖频道");
        }
        if (editor == -2) return stop("搜索框不唯一");
        boolean enteredSearch = phase == Phase.SEARCH || phase == Phase.CATEGORY;
        String[] fields = discovery && !enteredSearch ? FOOD_FIELDS : FIELD;
        if (editor >= 0) {
            String field = s.text[editor];
            boolean known = restored || oneOf(field, fields) || (s.has(fields) && field.isEmpty())
                    || (enteredSearch && (oneOf(field, SEARCH) || field.equals(term)
                    || (s.has(SEARCH) && (field.isEmpty() || list || hints || phase == Phase.SEARCH))));
            if (!known || UNSAFE.matcher(field).find() || isSensitiveField(field))
                return stop("无法确认这是外卖搜索框");
            if (field.equals(term)) return submit(s, list, hints);
            return move(Phase.FILLED, "input", editor, input);
        }
        if (phase == Phase.SEARCH) return waitFor("等待搜索框");
        int search = s.button(fields);
        if (search == -1 && phase == Phase.CATEGORY
                && (platform == 0 ? s.has("淘宝闪购") : s.has("外卖", "美团外卖"))
                && idle < 4) return waitFor("等待外卖频道");
        if (search == -1 && (phase == Phase.CATEGORY || restored)) search = s.button(SEARCH);
        if (search != -1) return click(Phase.SEARCH, search, discovery ? "打开餐品搜索" : "打开门店搜索");
        return waitFor("等待外卖搜索入口");
    }

    private Action scroll(Screen s, String reason) {
        if (scrolls >= 5) return stop("可见范围内未找到唯一目标");
        if (idle < 3) return waitFor("等待列表稳定");
        int target = -1;
        for (int i = 0; i < s.text.length; i++) {
            if (!s.nodes.get(i).scrollable) continue;
            if (target >= 0) return stop("有多个可滚动列表");
            target = i;
        }
        if (target < 0) return waitFor("等待列表内容");
        scrolled = true;
        oldFrame = s.signature;
        scrolls++;
        idle = 0;
        return new Action("scroll", target, reason);
    }

    // Find controls in the dish's own compact row, never in an adjacent row
    // or the enclosing scroll container. A flat tree cannot prove ownership.
    private static final class Row {
        int add = -1, container = -1;
        boolean one, conflict, option;
    }

    private Row row(Screen s, int item, int title) {
        int parent = item;
        for (int depth = 0; depth <= 4 && parent >= 0; depth++, parent = s.nodes.get(parent).parent) {
            Node root = s.nodes.get(parent);
            if (root.parent < 0 || root.scrollable || s.inside(title, parent)) break;
            Row row = new Row();
            row.container = parent;
            int count = 0, plus = 0, minus = -1, numeral = -1, bareNumbers = 0;
            boolean extraLabel = false;
            for (int j = 0; j < s.text.length; j++) {
                if (!s.inside(j, parent)) continue;
                String t = s.text[j];
                if (oneOf(t, CHECKOUT) || s.nodes.get(j).scrollable || ++count > 36) return new Row();
                if (OPTION.matcher(t).find()) row.option = true;
                if (oneOf(t, ADD)) {
                    int button = s.target(j);
                    if (button >= 0 && s.inside(button, parent)) {
                        if (row.add != button) plus++;
                        row.add = button;
                    } else row.conflict = true;
                }
                boolean subtract = oneOf(t, "-", "−", "减", "减少", "减一份");
                if (subtract) {
                    if (minus >= 0) row.conflict = true;
                    minus = j;
                }
                if (t.matches("[0-9]+")) {
                    bareNumbers++;
                    if (t.equals("1")) numeral = j;
                }
                Matcher quantity = QUANTITY.matcher(t);
                if (quantity.matches()) {
                    if ("1".equals(quantity.group(1)) && !row.one) row.one = true;
                    else row.conflict = true;
                } else if (j != item && !t.isEmpty() && !subtract && !oneOf(t, ADD)
                        && !ROW_DETAIL.matcher(t).matches()) extraLabel = true;
            }
            if (plus > 1) row.conflict = true;
            if (minus >= 0 && !row.one) {
                // A bare "1" could be part of a price. Only trust the complete stepper.
                int group = s.nodes.get(minus).parent;
                if (bareNumbers == 1 && numeral >= 0 && row.add >= 0
                        && s.nodes.get(numeral).parent == group && s.nodes.get(row.add).parent == group)
                    row.one = true;
                else row.conflict = true;
            }
            // Inspect the whole candidate row, including flat and nested siblings.
            if (extraLabel && (row.add >= 0 || row.one)) row.conflict = true;
            if (row.one || row.add >= 0 || row.option || row.conflict) return row;
        }
        return new Row();
    }

    private Action menu(Screen s, int title) {
        boolean empty = false, one = false;
        for (String t : s.text) {
            if (EMPTY.matcher(t).matches()) empty = true;
            Matcher count = COUNT.matcher(t);
            if (!count.matches()) continue;
            if ("0".equals(count.group(1))) {
                if (!t.startsWith("共")) empty = true;
            }
            else if ("1".equals(count.group(1))) one = true;
            else return stop("购物车含多件商品，未做更改");
        }
        int checkout = s.button(CHECKOUT);
        if (checkout == -2) return stop("无法唯一确定去结算按钮");
        if (empty && (one || checkout >= 0)) return stop("购物车状态不一致");
        int item = s.uniqueText(dish);
        boolean singleLine = false;
        for (int j = 0; j < s.text.length; j++) {
            if (!s.text[j].startsWith(dish) || s.nodes.get(j).editable) continue;
            Matcher q = QUANTITY.matcher(s.text[j].substring(dish.length()));
            if (!q.matches()) continue;
            if (!q.group(1).equals("1") || item != -1) return stop("同名单品或数量存在歧义");
            item = j;
            singleLine = true;
        }
        if (item == -2) return stop("菜单里有多个同名单品");
        if (item < 0) {
            pendingAdd = -1;
            return phase == Phase.ADDED ? waitFor("核对加购结果") : scroll(s, "查找指定单品");
        }
        Row row = row(s, item, title);
        if (singleLine && row.one) return stop("单品数量重复，无法核对");
        if (singleLine) row.one = true;
        if (row.option || row.conflict) return stop("商品规格、数量或加购按钮不明确");
        // A single "已选1件" inside the dish row is not independent cart evidence.
        // A separate quantity outside that row could belong to another selected item.
        for (int j = 0; j < s.text.length; j++) {
            if (j == item) continue;
            String text = s.text[j];
            boolean inRow = row.container >= 0 && s.inside(j, row.container);
            if (COUNT.matcher(text).matches()) {
                if (inRow) return stop("缺少独立的购物车数量");
            } else if (!inRow && QUANTITY.matcher(text).matches()) {
                return stop("发现其他商品数量，未做更改");
            }
        }
        if (row.one && empty) return stop("商品与购物车状态不一致");
        if (checkout >= 0 && row.one && one) {
            return click(Phase.CHECKOUT, checkout, "查看待付金额");
        }
        if (phase == Phase.ADDED) return waitFor("等待单份商品和结算入口");
        if (!empty) {
            pendingAdd = -1;
            return waitFor("等待核对购物车中的单品和数量");
        }
        if (!allowAdd) return stop("空购物车，未开启允许加购");
        if (!s.has(MENU_TABS)) return waitFor("等待确认门店点餐页");
        if (row.add < 0) return waitFor("等待单品的独立加购按钮");
        if (pendingAdd != row.add || addFrame != s.signature || addTick + 1 != ticks) {
            pendingAdd = row.add;
            addFrame = s.signature;
            addTick = ticks;
            return waitFor("再次核对空车与目标单品");
        }
        return click(Phase.ADDED, row.add, "仅加购一份指定单品");
    }
}
