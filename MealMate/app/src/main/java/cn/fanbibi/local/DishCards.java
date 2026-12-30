package cn.fanbibi.local;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

/** Read only titles in structured takeout results. Search-card prices are never quotes. */
final class DishCards {
    private DishCards() {}

    static final class Item {
        final String shop, dish;

        Item(String shop, String dish) {
            this.shop = shop;
            this.dish = dish;
        }

        String key() {
            // Never drop a branch suffix, a portion size, or punctuation in an item name.
            return norm(shop) + "\u001f" + norm(dish);
        }
    }

    private static final Pattern SPACE = Pattern.compile("[\\s\\p{Z}]+");
    private static final Pattern CONTROL = Pattern.compile("[\\p{Cc}\\p{Cf}\\p{Zl}\\p{Zp}]");
    private static final Pattern NAME = Pattern.compile("[\\p{L}\\p{M}\\p{N}·•.、&+%/×'’()【】\\[\\]\\-]+");
    private static final String LOCATION = "(?:路|街|巷|镇|村|园区|校区|大学城|广场|大厦|中心|地铁站|车站|机场|商场|东门|西门|南门|北门)";
    private static final Pattern OTHER_SHOP = Pattern.compile(".{3,}店[)】\\]]?");
    private static final Pattern BRANCH = Pattern.compile(
            ".+(?:\\([^()]{0,18}(?:店|" + LOCATION + ")\\)|\\([^()]{1,18}\\)店"
            + "|【[^【】]{1,18}店】|\\[[^\\[\\]]{1,18}店\\]|[·•-].{1,18}店|"
            + LOCATION + "店|分店|总店)$");
    private static final Pattern PRIVATE = Pattern.compile(
            "[0-9]{6}|[0-9]{2,}(?:楼|室|单元|栋)|\\*{2}|先生|女士|送至|送到|收餐|收件|配送至|取餐码|验证码|@");
    private static final Pattern SKIP_CARD = Pattern.compile(
            "广告|推广|推荐|猜你喜欢|人气榜|搜索历史|历史搜索|搜索建议|热搜|最近购买|买过的店|"
            + "选规格|选口味|选做法|选套餐|多规格|选择规格|必选|起购|起售|售罄|售完|已下架|已抢光|"
            + "休息中|打烊|暂不营业|超出配送|预售|支付|付款|下单|提交订单|购买会员|去结算|登录|验证");
    private static final Pattern RECOMMENDATIONS = Pattern.compile(
            "猜你喜欢|相关推荐|为你推荐|为您推荐|你可能还喜欢|相似推荐|更多推荐|推荐商家");
    private static final Pattern NOT_TITLE = Pattern.compile(
            "搜索|筛选|综合排序|月售|已售|销量|好评|评分|优惠|实付|应付|打包费|配送费|起送|满减|满[0-9]|"
            + "领券|买券|券后|红包|原价|折后|特价|单价|折扣|低至|限时|已选|购物车|餐袋|加购|加入购物车|"
            + "付款|提交|下单|购买|抢购|立即买|确认订单|开通|授权|清空|删除|拼单|买单|充值|退款|绑定|"
            + "[0-9]+(?:元|块|折|分钟|件起|份起)|[0-9]+[.][0-9]+$|[×xX][0-9]+$|^[0-9.]+$");

    private static String norm(String text) {
        return SPACE.matcher(Normalizer.normalize(text, Normalizer.Form.NFKC)).replaceAll("");
    }

    private static boolean title(String raw, String value, int min, int max) {
        return raw.trim().length() <= max && value.length() >= min && value.length() <= max
                && !CONTROL.matcher(raw).find() && NAME.matcher(value).matches()
                && !NOT_TITLE.matcher(value).find() && !AutoRoute.isSearchLabel(value);
    }

    /** The caller has already verified the active app, search intent and results page. */
    static List<Item> read(List<AutoRoute.Node> nodes, String query) {
        if (nodes == null || nodes.isEmpty() || nodes.size() > 650 || query == null || query.length() > 50
                || CONTROL.matcher(query).find()) return Collections.emptyList();
        String keyword = norm(query).toLowerCase(Locale.ROOT);
        if (keyword.isEmpty()) return Collections.emptyList();

        // Use actual common containers; never pair neighbouring labels by distance or
        // infer that a dish at the top of a scrolled list belongs to the next store.
        int size = nodes.size();
        int[] depth = new int[size], card = new int[size], branches = new int[size];
        Map<Integer, List<Integer>> groups = new LinkedHashMap<>();
        for (int i = 0; i < size; i++) {
            AutoRoute.Node n = nodes.get(i);
            if (n == null || n.text.length() > 2000 || (i == 0 ? n.parent != -1 : n.parent < 0 || n.parent >= i))
                return Collections.emptyList();
            if (i == 0) continue;
            depth[i] = depth[n.parent] + 1;
            if (depth[i] > 42) return Collections.emptyList();
        }
        AutoRoute.Screen screen = new AutoRoute.Screen(nodes);
        if (!screen.valid || screen.finalPage()) return Collections.emptyList();
        // Split at store lists, but not at a horizontal carousel of dishes within a store.
        for (int i = size - 1; i > 0; i--) {
            if (BRANCH.matcher(screen.text[i]).matches()) branches[i]++;
            branches[nodes.get(i).parent] += branches[i];
        }
        for (int i = 1; i < size; i++) {
            int parent = nodes.get(i).parent;
            boolean boundary = parent == 0 || branches[parent] > 1
                    || (nodes.get(parent).scrollable && branches[parent] > 0);
            card[i] = boundary ? i : card[parent];
            List<Integer> group = groups.get(card[i]);
            if (group == null) {
                group = new ArrayList<>();
                groups.put(card[i], group);
            }
            group.add(i);
        }
        Map<String, Item> found = new LinkedHashMap<>();
        for (List<Integer> group : groups.values()) {
            int root = group.get(0);
            if (RECOMMENDATIONS.matcher(screen.text[root]).matches()) break;
            if (group.size() < 2 || group.size() > 96 || nodes.get(root).scrollable) continue;
            int shop = -1;
            boolean reject = false;
            for (int i : group) {
                AutoRoute.Node n = nodes.get(i);
                String value = screen.text[i];
                if (n.editable || SKIP_CARD.matcher(value).find()
                        || PRIVATE.matcher(value).find() || AutoRoute.isSensitiveField(value)) {
                    reject = true;
                    break;
                }
                if (BRANCH.matcher(value).matches()) {
                    if (shop >= 0 || !title(n.text, value, 3, 40)) { reject = true; break; }
                    shop = i;
                } else if (OTHER_SHOP.matcher(value).matches() && !value.equals("进入门店")) {
                    reject = true;
                    break;
                }
            }
            if (reject || shop < 0 || screen.uniqueText(screen.text[shop]) != shop) continue;
            int target = screen.target(shop);
            if (target < 0 || !screen.inside(target, root)) continue;
            for (int i : group) {
                AutoRoute.Node n = nodes.get(i);
                String value = screen.text[i];
                if (i <= shop || n.scrollable || value.endsWith("店") || !value.toLowerCase(Locale.ROOT).contains(keyword)
                        || !title(n.text, value, 2, 50)) continue;
                Item item = new Item(nodes.get(shop).text.trim(), n.text.trim());
                found.put(item.key(), item);
                if (found.size() == 24) return new ArrayList<>(found.values());
            }
        }
        return new ArrayList<>(found.values());
    }

    /** Preserve first-platform display order, without ranking by menu or promotional prices. */
    static List<Item> common(List<Item> first, List<Item> second) {
        List<Item> out = new ArrayList<>();
        if (first == null || second == null) return out;
        Set<String> keys = new HashSet<>();
        for (Item item : second) keys.add(item.key());
        for (Item item : first) {
            if (keys.remove(item.key())) out.add(item);
            if (out.size() == 8) break;
        }
        return out;
    }
}
