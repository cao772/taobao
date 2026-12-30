package cn.fanbibi.local;

import java.util.ArrayList;
import java.util.List;

import cn.fanbibi.local.AutoRoute.Node;
import cn.fanbibi.local.DishCards.Item;

/** Synthetic app frames through production search, matching, menu and order gates. */
public final class SearchToQuoteTest {
    private static final String QUERY = "牛肉面", FOOD = "番茄牛肉面", AREA = "青禾大厦东门";
    private static final String[] SHOP = {"春草小馆（江南店）", "春草小馆 (江南店)"};
    private static int checks;

    private static void check(boolean ok) {
        if (!ok) throw new AssertionError("SearchToQuote check " + (checks + 1));
        checks++;
    }

    private static Node node(int parent, String label) {
        boolean edit = label.startsWith("_"), click = label.startsWith("!");
        return new Node(parent, edit || click ? label.substring(1) : label, click, edit, false);
    }

    private static List<Node> page(String... labels) {
        List<Node> nodes = new ArrayList<>();
        nodes.add(node(-1,""));
        for (String label : labels) nodes.add(node(0,label));
        return nodes;
    }

    private static void expect(PriceSession session, List<Node> frame, String type, int index) {
        AutoRoute.Action a = session.step(frame);
        check(type.equals(a.type) && index == a.index);
        if ("input".equals(type)) check(frame.get(index).editable && QUERY.equals(a.value));
        if ("click".equals(type)) check(frame.get(index).clickable);
        if (!"quote".equals(type)) check(session.confirmedCents == -1);
    }

    private static List<Node> results(int platform) {
        List<Node> list = page("_" + QUERY,"!搜索","综合排序","起送¥10","配送费¥2");
        list.add(new Node(0,"",false,false,true)); // 6
        // Different first branches and different portion sizes must not cross-match.
        list.add(node(6,""));
        list.add(node(7,platform == 0 ? "!春草小馆（江北店）" : "!春草小馆（西园店）"));
        list.add(node(7,FOOD));
        list.add(node(6,""));
        list.add(node(10,"!" + SHOP[platform]));
        list.add(node(10,platform == 0 ? FOOD + "（大份）" : FOOD + "（小份）"));
        list.add(node(10,FOOD));
        // The list would favour platform 0. Neither amount is an order quote.
        list.add(node(10,platform == 0 ? "券后¥0.01" : "实付¥1.99"));
        list.add(node(10,"!+"));
        return list;
    }

    private static List<Item> search(int platform, List<Node> list) {
        PriceSession s = new PriceSession(platform,QUERY);
        expect(s,page(platform == 0 ? "!淘宝闪购" : "!美团外卖","!搜索"),"click",1);
        expect(s,page("!搜索商家或商品"),"click",1);
        expect(s,page("_","!搜索","搜索历史"),"input",1);
        expect(s,page("_" + QUERY,"!搜索","搜索历史"),"click",2);
        expect(s,list,"wait",-1);
        expect(s,list,"results",-1);
        List<Item> items = DishCards.read(list,QUERY);
        check(items.size() == 3);
        return items;
    }

    private static PriceSession checkout(int platform, Item match, List<Node> list) {
        PriceSession s = new PriceSession(platform,match.shop,match.dish,AREA,true);
        expect(s,list,"click",11); // exact branch, never the list's plus
        List<Node> empty = page(SHOP[platform],"点菜","购物车为空");
        empty.add(node(0,""));
        empty.add(node(4,FOOD));
        empty.add(node(4,"!+"));
        expect(s,empty,"wait",-1);
        expect(s,empty,"click",6);
        expect(s,empty,"wait",-1); // no duplicate add on a delayed redraw
        expect(s,page(SHOP[platform],"点菜",FOOD+"×1","已选1件","!去结算"),"click",5);
        return s;
    }

    public static void main(String[] args) {
        List<Node> taobao = results(0), meituan = results(1);
        List<Item> pairs = DishCards.common(search(0,taobao),search(1,meituan));
        check(pairs.size() == 1);
        Item meal = pairs.get(0);
        check(meal.shop.equals(SHOP[0]) && meal.dish.equals(FOOD));

        PriceSession a = checkout(0,meal,taobao);
        List<Node> orderA = page("填写订单","配送地址",AREA,"立即配送",SHOP[0],FOOD,"×1",
                "配送费","¥2","实付","¥","18",".90","!提交订单¥18.90");
        expect(a,orderA,"wait",-1);
        expect(a,orderA,"quote",-1);
        check(a.confirmedCents == 1890);
        PriceSession b = checkout(1,meal,meituan);
        List<Node> orderB = page("确认外卖订单","送至：" + AREA,"尽快送达",SHOP[1],FOOD+"×1",
                "应付¥16.75","!提交订单¥16.75");
        expect(b,orderB,"wait",-1);
        expect(b,orderB,"quote",-1);
        check(b.confirmedCents == 1675 && a.confirmedCents - b.confirmedCents == 215);

        // Even repeated stable numbers cannot rescue a wrong address or serving.
        for (String mismatch : new String[]{"address","size","amount"}) {
            PriceSession bad = checkout(1,meal,meituan);
            List<Node> changed = new ArrayList<>(orderB);
            if (mismatch.equals("address")) {
                changed.set(2,node(0,"送至：青禾大厦西门"));
                changed.add(node(0,"备注：" + AREA));
            } else if (mismatch.equals("size")) changed.set(5,node(0,FOOD+"（大份）×1"));
            else changed.set(7,node(0,"!提交订单¥22"));
            for (int i=0; i<6; i++) expect(bad,changed,"wait",-1);
            expect(bad,changed,"stop",-1);
        }
        System.out.println("SearchToQuote OK (" + checks + " synthetic checks)");
    }
}
