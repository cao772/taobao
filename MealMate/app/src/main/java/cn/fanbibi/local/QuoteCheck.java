package cn.fanbibi.local;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Read-only gate for one standard dish on an order preview. Never exports page contents. */
final class QuoteCheck {
    private QuoteCheck() {}
    static final class Result {
        final int cents;
        final String reason;
        Result(int cents, String reason) { this.cents = cents; this.reason = reason; }
    }
    private static Result reject(String reason) { return new Result(-1, reason); }

    private static final Pattern MONEY = Pattern.compile(
            "^(?:¥|RMB)?(0|[1-9][0-9]{0,3})(?:[.]([0-9]{1,2}))?元?$");
    private static final Pattern LABEL = Pattern.compile(
            "^(实际支付|实付款|实付|应付款|应付|需支付|还需支付|待支付|支付金额|合计|总计)(?:金额|总额)?[:]?(.*)$");
    private static final Pattern QUANTITY = Pattern.compile(
            "^(?:[xX×*]|数量:?)([0-9]{1,3})(?:件|份|个)?$");
    private static final Pattern COUNT = Pattern.compile(
            "^(?:购物车|餐袋)?(?:共|合计|商品共|共计|共选|已选商品|已选)[:]?([0-9]{1,3})(?:件|份|个|款)(?:餐品|商品|菜品)?$");
    private static final Pattern ADDRESS = Pattern.compile(
            "^(?:送至|配送地址|收货地址|收餐地址|收货信息|配送至|送到|送达地址)[:]?(.*)$");
    private static final Pattern ADDRESS_END = Pattern.compile(
            "备注|留言|收货人|收餐人|联系人|电话|手机|配送时间|送达时间|立即配送|尽快送达");
    private static final Pattern BLOCK = Pattern.compile(
            "已提交订单|订单已提交|订单已支付|付款成功|支付成功|待付款倒计时|剩余支付时间|"
            + "安全验证|滑块验证|验证码|请先登录|重新登录|到店自取中|当前为自取|已选自取|"
            + "售罄|已下架|商品失效|库存不足|配送范围外|超出配送|地址不可用|无法配送|暂不配送|"
            + "未达起送|未满足起送|还差.{0,10}起送|暂不营业|已打烊|当前休息|"
            + "已勾选.{0,6}(?:会员|券包)|已选购.{0,6}(?:会员|券包)|自动续费|另付.{0,10}购券");
    private static String norm(String s) {
        return Normalizer.normalize(s == null ? "" : s, Normalizer.Form.NFKC)
                .replaceAll("[\\s\\p{Z}\\u200B-\\u200F\\uFEFF]", "").trim();
    }
    private static int parse(String s) {
        Matcher m = MONEY.matcher(s);
        if (!m.matches()) return -1;
        String fraction = m.group(2);
        return Integer.parseInt(m.group(1)) * 100 + (fraction == null ? 0 :
                Integer.parseInt((fraction + "00").substring(0, 2)));
    }

    // A currency sign and a smaller fractional span are often separate nodes.
    // Never accept just the integer if the next node starts a fraction.
    private static int readPrice(List<String> rows, int index, String value) {
        if (value.isEmpty() && index + 1 < rows.size()) value = rows.get(++index);
        if (("¥".equals(value) || "RMB".equals(value)) && index + 1 < rows.size())
            value += rows.get(++index);
        if (index + 1 < rows.size() && rows.get(index + 1).startsWith("."))
            value += rows.get(++index);
        if (value.endsWith(".") && index + 1 < rows.size()) value += rows.get(++index);
        // Another bare amount or digit after the fraction is not safe to truncate.
        if (index + 1 < rows.size() && rows.get(index + 1).matches("[.].*|(?:¥|RMB)?[0-9.]+元?"))
            return -1;
        return parse(value);
    }
    static Result inspect(List<AutoRoute.Node> nodes, String shop, String dish, String area) {
        String branch = norm(shop), food = norm(dish), destination = norm(area);
        if (branch.length() < 3 || food.length() < 2 || destination.length() < 3
                || ADDRESS.matcher(destination).matches())
            return reject("请补充完整分店、餐品和收货点");
        List<String> rows = new ArrayList<>();
        for (AutoRoute.Node node : nodes) {
            if (node.text == null || node.editable) continue;
            for (String line : node.text.split("[\\r\\n]+")) {
                String value = norm(line);
                if (value.isEmpty()) continue;
                if (value.length() > 250) return reject("结算页内容无法分辨");
                if (BLOCK.matcher(value).find()) return reject("结算条件有变，停止比价");
                rows.add(value);
            }
        }
        boolean checkout = false, hasShop = false, hasArea = false, delivery = false, instant = false;
        boolean item = false, units = false, exactCount = false;
        int itemRow = -99, qtyRows = 0, shopRow = -1, submitCents = -1;
        Set<Integer> direct = new HashSet<>(), totals = new HashSet<>();
        for (int i = 0; i < rows.size(); i++) {
            String s = rows.get(i);
            if (AutoRoute.checkoutTitle(s)) checkout = true;
            if (AutoRoute.checkoutSubmit(s)) {
                checkout = true;
                // A submit label can disprove an amount, never supply a missing one.
                String amount = s.replaceFirst("^[^0-9¥]+", "");
                if (!amount.isEmpty()) {
                    int cents = readPrice(rows, i, amount);
                    if (cents < 0 || (submitCents >= 0 && submitCents != cents))
                        return reject("结算按钮金额不明确");
                    submitCents = cents;
                }
            }
            if (s.matches(".*(?:配送费|外卖配送|配送时间|预计送达|送达时间|送达服务|送至|立即送出|尽快送达|立即配送|尽快配送).*")) delivery = true;
            if (s.matches(".*(?:尽快送达|立即送出|立即配送|尽快配送|立即送达|现在送出|尽快送出).*")) instant = true;
            if (s.matches(".*(?:预约送达|预约时间|预约配送|预约单|明日送达|到店自取已选|已选择自取).*"))
                return reject("配送时段或方式无法比对");
            if (s.equals(branch) || s.equals("商家:"+branch) || s.equals("店铺:"+branch) || s.equals("门店:"+branch)) {
                hasShop = true; shopRow = i;
            }
            Matcher address = ADDRESS.matcher(s);
            if (address.matches()) {
                String value = address.group(1);
                if (value.isEmpty() && i + 1 < rows.size()) value = rows.get(i + 1);
                if (ADDRESS.matcher(value).matches()) continue;
                value = ADDRESS_END.split(value, 2)[0];
                if (!value.contains(destination) || value.contains(branch) || value.contains(food))
                    return reject("未核对到指定收货点");
                hasArea = true;
            }
            boolean title = s.equals(food);
            if (s.startsWith(food)) {
                String suffix = s.substring(food.length());
                if (QUANTITY.matcher(suffix).matches()) { title = true; s = suffix; }
            }
            if (title) {
                if (item) return reject("餐品出现多次，无法核对数量");
                item = true; itemRow = i;
            }
            Matcher count = COUNT.matcher(s);
            if (count.matches()) {
                if (!count.group(1).equals("1")) return reject("购物车并非单份");
                exactCount = true;
            }
            if (s.matches("[xX×*]|数量:?") && i + 1 < rows.size()) s += rows.get(i + 1);
            Matcher q = QUANTITY.matcher(s);
            if (q.matches()) {
                if (!q.group(1).equals("1") || ++qtyRows > 1) return reject("发现多份或其他商品");
                if (i < itemRow || i - itemRow > 3) return reject("数量未能对应到指定餐品");
                for (int k = itemRow + 1; k < i; k++) {
                    String between = rows.get(k);
                    if (!MONEY.matcher(between).matches() && !"¥".equals(between)
                            && !COUNT.matcher(between).matches()) return reject("数量未能对应到指定餐品");
                }
                units = true;
            }
            if (!q.matches() && s.matches(".*(?:[xX×*]|数量:?)[0-9]{1,3}(?:件|份|个)?(?:¥.*)?$"))
                return reject("还有其他商品或规格未能核实");
            Matcher price = LABEL.matcher(s);
            if (!price.matches()) continue;
            int cents = readPrice(rows, i, price.group(2));
            if (price.group(1).matches("合计|总计")) {
                if (cents >= 0) totals.add(cents);
            } else {
                if (cents < 0) return reject("应付金额不完整，无法核对");
                direct.add(cents);
            }
        }
        if (!checkout) return reject("未读到确认订单页");
        if (!hasShop) return reject("未确认是指定分店");
        if (!hasArea) return reject("未核对到指定收货点");
        if (!delivery || !instant) return reject("未确认是即时配送");
        if (!item || itemRow < shopRow) return reject("未核对到指定餐品");
        if (!units && !exactCount) return reject("未读到单份数量");
        if (direct.size() > 1 || (direct.isEmpty() && totals.size() > 1))
            return reject("出现多个不同金额");
        Set<Integer> chosen = direct.isEmpty() ? totals : direct;
        if (chosen.size() != 1) return reject("未读到明确应付金额");
        int cents = chosen.iterator().next();
        if (submitCents >= 0 && submitCents != cents) return reject("应付金额与结算按钮不一致");
        return new Result(cents, "已核对结算页");
    }
}
