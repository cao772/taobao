package cn.fanbibi.local;

import java.util.ArrayList;
import java.util.List;

import cn.fanbibi.local.AutoRoute.Node;
import cn.fanbibi.local.AutoRoute.Action;

/** Synthetic foreground transitions. No platform clients, accounts or network. */
public final class DiscoveryTest {
    private static final String SHOP = "春草小馆（江南店）", ITEM = "鲜虾饭";
    private static int count;

    private static List<Node> page(String... labels) {
        List<Node> nodes = new ArrayList<>();
        nodes.add(new Node(-1, "", false, false, false));
        for (String label : labels) {
            boolean edit = label.startsWith("_"), click = label.startsWith("!");
            nodes.add(new Node(0, (edit || click) ? label.substring(1) : label, click, edit, false));
        }
        return nodes;
    }

    private static void check(boolean ok) {
        if (!ok) throw new AssertionError("Discovery check " + (count+1));
        count++;
    }

    private static void expect(AutoRoute route, List<Node> page, String type, int index) {
        Action a = route.step(page);
        if (!type.equals(a.type) || a.index != index)
            throw new AssertionError("Check "+(count+1)+": expected "+type+"/"+index+", got "+a.type+"/"+a.index+" ("+a.value+")");
        check(index < 0 || ("input".equals(type) ? page.get(index).editable : page.get(index).clickable));
    }
    private static void expect(AutoRoute route, List<Node> page, String type) {
        expect(route,page,type,-1);
    }

    private static void inactive(AutoRoute route, List<Node> frame) {
        for (int i=0;i<24;i++) {
            Action a = route.step(frame);
            if ("stop".equals(a.type)) { count++; return; }
            if (!"wait".equals(a.type)) throw new AssertionError("Unexpected "+a.type+" at "+(count+1));
        }
        throw new AssertionError("Unbounded wait");
    }

    private static AutoRoute submit(int platform, String keyword) {
        AutoRoute r = new AutoRoute(platform, keyword);
        expect(r, page(platform == 0 ? "!淘宝闪购" : "!美团外卖", "!搜索"), "click", 1);
        expect(r, page("正在加载"), "wait");
        expect(r, page("!搜索商家或商品"), "click", 1);
        Action input = r.step(page("_", "!搜索", "搜索历史"));
        check(input.type.equals("input") && input.index == 1 && input.value.equals(keyword));
        expect(r, page("_"+keyword, "!搜索", "搜索历史"), "click", 2);
        expect(r, page("_"+keyword, "!搜索", "搜索历史"), "wait");
        return r;
    }
    private static List<Node> results(String term, String dish) {
        List<Node> p = page("_"+term, "!搜索", "综合排序", "起送¥10", "配送费¥2");
        p.add(new Node(0,"",false,false,true));
        p.add(new Node(6,"",false,false,false));
        p.add(new Node(7,SHOP,true,false,false));
        p.add(new Node(7,dish,false,false,false));
        p.add(new Node(7,"+",true,false,false));
        return p;
    }

    private static void lookup(int platform) {
        AutoRoute search = submit(platform, "饭");
        expect(search, results("面","牛肉面"), "wait");
        expect(search, page("_饭", "综合排序"), "wait");
        expect(search, page("_饭", "综合排序"), "wait");
        List<Node> list = results("饭",ITEM);
        expect(search,list,"wait");
        expect(search,null,"wait");
        expect(search,list,"wait");
        expect(search,list,"results");
        // Discovery itself never presses the shop card or a plus button.
        expect(search,list,"results");
        // A distinct exact-match pricing route opens only the shop title.
        AutoRoute pricing = new AutoRoute(platform,SHOP,ITEM,true);
        expect(pricing,list,"click",8);
        expect(pricing,page(SHOP,"点餐",ITEM+"×1","已选1件","!去结算"),"click",5);
        expect(pricing,page("确认订单","收货地址","!提交订单"),"quote");
        // A combined card that also owns the add control is unsafe.
        list.set(7,new Node(6,"",true,false,false));
        list.set(8,new Node(7,SHOP,false,false,false));
        inactive(new AutoRoute(platform,SHOP,ITEM,true),list);
    }

    private static void reentry() {
        List<Node> old = page("填写订单","立即配送",SHOP,ITEM,"应付¥10","!提交订单");
        List<Node> menu = page(SHOP,"点菜","!+","购物车共1件","!去结算");
        AutoRoute r = new AutoRoute(0, "面");
        check(!AutoRoute.mayLeaveMenu(old));
        check(AutoRoute.mayLeaveMenu(menu));
        check(AutoRoute.mayLeaveMenu(page("春草小馆【江南店】","点菜","购物车为空")));
        check(AutoRoute.mayLeaveMenu(page("春草小馆（北门）","菜单","购物车为空")));
        expect(r,old,"back");
        expect(r,old,"wait");
        expect(r,menu,"backMenu");
        expect(r,menu,"wait");
        expect(r,page(SHOP,"点菜","商品","!+","购物车共1件","!去结算"),"wait");
        expect(r,results("饭",ITEM),"input",1);
        expect(r,results("面",ITEM),"click",2);
        expect(r,results("面",ITEM),"wait");
        expect(r,results("面","牛肉面"),"wait");
        expect(r,results("面","牛肉面"),"results");
        // A changed ETA alone cannot turn a restored list into new results.
        List<Node> list = results("饭",ITEM);
        r = new AutoRoute(1,"饭");
        expect(r,list,"click",2);
        list.add(new Node(0,"28分钟",false,false,false));
        expect(r,list,"wait");expect(r,list,"wait");
        expect(r,page("正在搜索"),"wait");
        expect(r,list,"wait");expect(r,list,"results");
        r = new AutoRoute(0,"饭");
        expect(r,menu,"backMenu");
        inactive(r,menu);
        r = new AutoRoute(0,"饭");
        expect(r,old,"back");
        inactive(r,old);
    }

    private static void mixedResults() {
        for (String tab : new String[]{"筛选", "综合", "商家", "店铺"}) {
            for (String query : new String[]{"饭", "_饭"}) {
                List<Node> cards = page(query, "!搜索", tab, "起送¥10", "点餐", "购物车为空");
                cards.add(new Node(0,"",false,false,true));
                cards.add(new Node(7,"",false,false,false));
                cards.add(new Node(8,SHOP,true,false,false));
                cards.add(new Node(8,"",false,false,false));
                cards.add(new Node(10,ITEM,false,false,false));
                cards.add(new Node(10,"+",true,false,false));
                AutoRoute discovery = submit(0, "饭");
                expect(discovery,cards,"wait");
                expect(discovery,cards,"results");
                check(DishCards.read(cards, "饭").size() == 1);
                check(!AutoRoute.mayLeaveMenu(cards));
                AutoRoute quote = new AutoRoute(0, SHOP, ITEM, true);
                expect(quote,cards,"click",9);
                cards.add(new Node(0,"28分钟",false,false,false));
                expect(quote,cards,"wait");
                expect(quote,cards,"wait");
                // A new search must never back out of a results list as though it were a menu.
                expect(new AutoRoute(0,"面"),cards,query.startsWith("_") ? "input" : "click",
                        query.startsWith("_") ? 1 : 2);
            }
        }
    }

    private static void withoutDeliveryLabels() {
        List<Node> cards = results("饭",ITEM);
        cards.set(4,new Node(0,"",false,false,false));
        cards.set(5,new Node(0,"",false,false,false));
        AutoRoute previous = submit(0,"饭");
        expect(previous,cards,"wait");
        expect(previous,cards,"results");
        inactive(new AutoRoute(0,"面"),cards); // no trusted route from this cold start
        List<Node> menu = page(SHOP,"点餐","购物车共1件","!去结算");
        AutoRoute r = new AutoRoute(0,"面");
        expect(r,page("填写订单","!提交订单"),"back");
        expect(r,menu,"backMenu");
        expect(r,cards,"input",1);
        cards.set(1,new Node(0,"面",false,true,false));
        expect(r,cards,"click",2);
        cards.set(9,new Node(7,"牛肉面",false,false,false));
        expect(r,cards,"wait");
        expect(r,cards,"results");
        for (String title : new String[]{"美团外卖", "淘宝闪购", "外卖搜索", "商家自送"}) {
            cards.set(4,new Node(0,title,false,false,false));
            expect(new AutoRoute(1,"饭"),cards,"input",1);
        }
        for (String bad : new String[]{"搜索淘宝", "淘宝热搜", "请输入收货地址"}) {
            cards.set(4,new Node(0,bad,false,false,false));
            r = new AutoRoute(0,"饭");
            expect(r,menu,"backMenu");
            inactive(r,cards);
        }
        cards.set(4,new Node(0,"",false,false,false));
        cards.set(1,new Node(0,"起送",false,true,false));
        inactive(new AutoRoute(1,"饭"),cards); // editor cannot prove a delivery context
        r = new AutoRoute(0,"饭");
        expect(r,menu,"backMenu");
        inactive(r,cards); // prior query does not match a card
    }

    private static void guards() {
        for (String keyword : new String[]{"", "支付", "123", "手机号", "面\n条", "abc1234567", "面/面", "饭".repeat(29)}) {
            inactive(new AutoRoute(0,keyword),page("_搜索外卖商家或商品","!搜索"));
        }
        for (List<Node> bad : List.of(page("!搜索","_"),page("!搜索","_搜索商品或店铺"),
                page("_前一单","!搜索","综合排序"),page("_搜索商家或商品","!搜索","请输入收货地址"),
                page("_搜索商家或商品","!搜索","账号异常"),page("_备注","!搜索","综合排序","配送费"),
                page("!搜索","_外卖","_","起送¥10","综合排序"),page("!搜索","_搜索商家或商品","淘宝热搜"),
                page(SHOP,"点菜","购物车为空","!+","综合排序"), page("菜单","!去结算"),
                page(SHOP,"点菜","购物车为空","!+","登录"),page(SHOP,"点菜","购物车为空","!+","另一家店"))) {
            check(!AutoRoute.mayLeaveMenu(bad));
            inactive(new AutoRoute(0,"饭"),bad);
        }
        for (List<Node> invalid : List.of(page("_面","!搜索","综合排序",SHOP,"饭"),
                page("综合排序",SHOP,"饭"), page("_饭","!搜索","搜索历史","综合排序",SHOP,ITEM),
                page("_饭","!搜索","筛选",SHOP,ITEM), page("_饭","!搜索","综合排序","淘宝热搜",SHOP,ITEM),
                page("_饭","!搜索","综合排序","验证码"),page("_饭","暂无搜索结果")))
            inactive(submit(0,"饭"),invalid);
        AutoRoute r = submit(1,"面");
        List<Node> header = page("面","综合排序","牛肉面",SHOP);
        expect(r,header,"wait");
        expect(r,header,"results");
    }
    public static void main(String[] args) {
        lookup(0); lookup(1); reentry(); mixedResults(); withoutDeliveryLabels(); guards();
        System.out.println("Discovery OK ("+count+" synthetic checks)");
    }
}
