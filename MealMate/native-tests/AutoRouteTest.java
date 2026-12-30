package cn.fanbibi.local;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import cn.fanbibi.local.AutoRoute.Action;
import cn.fanbibi.local.AutoRoute.Node;

/** Synthetic accessibility frames. Never connects to an app or sends a click. */
public final class AutoRouteTest {
    private static final String SHOP = "春草小馆（江南店）", DISH = "鲜虾饭";
    private static int checks;

    private static Node n(int p, String t) { return new Node(p,t,false,false,false); }
    private static Node c(int p, String t) { return new Node(p,t,true,false,false); }
    private static Node e(String t) { return new Node(0,t,false,true,false); }
    private static Node list() { return new Node(0,"",false,false,true); }
    private static List<Node> page(Node... nodes) {
        List<Node> all = new ArrayList<>();
        all.add(n(-1,""));
        all.addAll(Arrays.asList(nodes));
        return all;
    }
    private static List<Node> menu(boolean empty) {
        List<Node> all = page(n(0,SHOP),n(0,"点餐"),list(),n(3,""),n(4,DISH),c(4,"+"));
        if (empty) all.add(n(0,"购物车为空"));
        else all.addAll(Arrays.asList(c(4,"-"), n(4,"1"), n(0,"已选1件"), c(0,"去结算")));
        return all;
    }
    private static List<Node> quote() {
        return page(n(0,"确认订单"),n(0,SHOP),n(0,DISH),n(0,"×1"),n(0,"实付¥16.50"),c(0,"提交订单"));
    }
    private static AutoRoute route(boolean add) { return new AutoRoute(0,SHOP,DISH,add); }
    private static Action expect(AutoRoute r, List<Node> frame, String type, int index) {
        Action a = r.step(frame);
        if (!a.type.equals(type) || a.index != index) {
            throw new AssertionError("Check " + (checks + 1) + " expected " + type + "/" + index
                    + ", got " + a.type + "/" + a.index + " (" + a.value + ")");
        }
        if (index >= 0) {
            Node target = frame.get(index);
            if ((type.equals("click") && !target.clickable)
                    || (type.equals("input") && (!target.editable || !SHOP.equals(a.value)))
                    || (type.equals("scroll") && !target.scrollable)) throw new AssertionError("Bad action target");
        }
        if (!type.equals("input") && (a.value.contains(SHOP) || a.value.contains(DISH))) {
            throw new AssertionError("Returned private text");
        }
        checks++;
        return a;
    }
    private static void expect(AutoRoute r, List<Node> frame, String type) { expect(r, frame, type, -1); }
    private static void noOperation(AutoRoute r, List<Node> frame) {
        for (int i = 0; i < 24; i++) {
            Action a = r.step(frame);
            if (a.type.equals("stop")) { checks++; return; }
            if (!a.type.equals("wait")) throw new AssertionError("Unexpected action " + a.type + " at check " + (checks+1));
        }
        throw new AssertionError("Route did not stop");
    }

    private static void endToEnd(int platform) {
        AutoRoute r = new AutoRoute(platform,SHOP,DISH,true);
        List<Node> home = page(c(0,platform == 0 ? "淘宝闪购" : "外卖"),c(0,"搜索"),n(0,"购物车"));
        expect(r,home,"click",1);
        for (int i = 0; i < 5; i++) expect(r,home,"wait");
        expect(r,page(n(0,"正在加载")),"wait");
        List<Node> category = page(c(0,""),n(1,"搜索商家或商品"));
        expect(r,category,"click",1);
        expect(r,category,"wait");
        List<Node> search = page(e(""),c(0,"搜索"),n(0,"搜索历史"),c(0,SHOP));
        expect(r,search,"input",1);
        expect(r,search,"wait");
        search.set(1,e(SHOP));
        expect(r,search,"click",2);
        expect(r,search,"wait");
        List<Node> results = page(e(SHOP), n(0,"综合排序"),list(),c(3,"春草小馆（江北店）"),
                c(3,""),n(5,"春草小馆 (江南店)"));
        expect(r,results,"click",5);
        expect(r,results,"wait");
        List<Node> empty = menu(true);
        expect(r,empty,"wait");
        expect(r,empty,"click",6);
        for (int i=0; i<4; i++) expect(r,empty,"wait");
        expect(r,menu(false),"click",10);
        expect(r,menu(false),"wait");
        expect(r,quote(),"quote");
        expect(r,quote(),"quote");
        expect(r,menu(false),"wait");
    }

    private static void reentry() {
        AutoRoute r = route(false);
        expect(r,quote(),"back");
        expect(r,quote(),"wait");
        expect(r,menu(false),"click",10);
        expect(r,quote(),"quote");
        expect(route(false),menu(false),"click",10);
        expect(route(false),page(c(0,SHOP),n(0,"综合排序")),"click",1);
        List<Node> cart = page(n(0,SHOP), n(0,"已选商品"), n(0,""),n(3,DISH),n(3,"×1"),
                n(0,"购物车共1件商品"),c(0,""),n(7,"去结算"));
        expect(route(false),cart,"click",7);
        expect(route(false),page(n(0,SHOP),n(0,DISH+" ×1"),n(0,"已选1件"),c(0,"去结算")),"click",4);
        expect(route(false),page(n(0,"确认订单"),n(0,"收货地址")),"back");
        noOperation(route(false),page(n(0,SHOP),n(0,DISH+" ×2"),n(0,"已选1件"),c(0,"去结算")));
        noOperation(route(true),page(n(0,"确认订单"),c(0,"立即购买")));
        r = route(false);
        expect(r,quote(),"back");
        noOperation(r,quote());
    }

    private static void safety() {
        for (String t : new String[]{"请先登录","安全验证","请输入验证码","拖动滑块","请求频繁","账号异常",
                "系统繁忙","已限流","支付成功","订单已提交","待付款"}) {
            List<Node> blocked = menu(false);
            blocked.add(n(0,t));
            AutoRoute r = route(true);
            expect(r,blocked,"stop");
            expect(r,menu(false),"stop");
        }
        for (String t : new String[]{"付款","立即支付","确认并支付","提交并付款","购买会员","清空购物车","立即下单","去结算并支付"}) {
            List<Node> danger = menu(true);
            danger.set(6,c(4,t));
            danger.add(n(6,"+"));
            noOperation(route(true),danger);
        }
        noOperation(route(true),page(c(0,"提交订单并付款"),n(1,"淘宝闪购")));
        noOperation(route(true),page(c(0,""),n(1,"淘宝闪购"),n(1,"立即支付")));
        noOperation(route(true),page(c(0,""),n(1,"搜索"),c(1,"去支付")));
        noOperation(route(true),page(e(""),e(""),c(0,"搜索")));
        noOperation(route(true),page(c(0,"搜索"),e("请填写联系方式")));
        noOperation(route(true),page(c(0,"搜索"),e("请填写手机号"),n(0,"搜索历史")));
        noOperation(route(true),page(n(0,SHOP),n(0,"购物车为空"),list(),n(3,""),n(4,""),n(5,DISH),
                n(4,""),n(7,"清汤面"),c(7,"+")));
        noOperation(route(true),page(n(0,SHOP),n(0,"购物车为空"),list(),n(3,""),n(4,""),n(5,DISH),
                n(4,""),n(7,"清汤面"),n(7,""),c(9,"+")));
        noOperation(route(true),page(n(0,"综合排序"),c(0,SHOP),c(0,SHOP)));
        noOperation(route(true),page(n(0,"综合排序"),c(0,"春草小馆（江北店）")));
        noOperation(route(true),page(n(0,"综合排序"),c(0,SHOP+"新店开业")));
        noOperation(route(true),page(n(0,SHOP),n(0,DISH),c(0,"+"),n(0,"购物车为空")));
        noOperation(route(true),page(n(0,SHOP),n(0,"购物车为空"),n(0,""),n(3,DISH),n(0,""),c(5,"+")));
        noOperation(route(true),page(n(0,SHOP),n(0,"购物车为空"),list(),n(3,""),n(4,DISH),c(3,"+")));
        noOperation(route(true),page(n(2,SHOP),n(1,"购物车为空")));
        noOperation(route(true),page(n(90,"淘宝闪购")));
        noOperation(route(true),page());
        noOperation(new AutoRoute(2, SHOP, DISH, true),menu(false));
        noOperation(new AutoRoute(0, "", DISH, true),menu(false));
        noOperation(new AutoRoute(0, SHOP, "", true),menu(false));
        noOperation(route(false),menu(true));
        for (Node extra : new Node[]{n(4,"选规格"),n(4,"已售罄"),n(4,"2份起购"),c(4,"+"),
                n(3,DISH),n(0,"已选2件"),n(4,"×1"),c(0,"去结算")}) {
            List<Node> frame = menu(true);
            frame.add(extra);
            noOperation(route(true),frame);
        }
        for (int index : new int[]{1,7,8,9,10}) {
            List<Node> frame = menu(false);
            frame.set(index,n(0,""));
            noOperation(route(true),frame);
        }
        List<Node> frame = menu(false);
        frame.add(n(0,"共2件"));
        noOperation(route(true),frame);
        frame = menu(true);
        frame.set(7,n(0,"¥0.00"));
        noOperation(route(true),frame);
        AutoRoute r = route(true);
        expect(r,menu(true),"wait");
        expect(r,menu(true),"click",6);
        noOperation(r,menu(true));
        r = route(true);
        expect(r,menu(false),"click",10);
        noOperation(r,menu(false));
    }

    private static void lists() {
        AutoRoute r = route(true);
        List<Node> first = menu(true);
        first.set(5,n(4,"虾仁炒饭"));
        expect(r,first,"wait");
        expect(r,first,"wait");
        expect(r,first,"wait");
        expect(r,first,"scroll",3);
        expect(r,first,"wait");
        expect(r,menu(true),"wait");
        expect(r,menu(true),"click",6);
        first.add(list());
        noOperation(route(true),first);
    }
    private static void navigationGuards() {
        noOperation(route(true),page(c(0,"搜索")));
        noOperation(route(true),page(e(""),c(0,"搜索")));
        noOperation(route(true),page(e("搜索"),c(0,"搜索"),n(0,"搜索历史")));
        noOperation(route(true),page(e(""),c(0,"搜索"),n(0,"输入收货地址")));
        expect(route(true),page(e("搜索商家、商品"),c(0,"搜索")),"input",1);
        AutoRoute r = route(true);
        expect(r,page(c(0,"淘宝闪购")),"click",1);
        expect(r,page(c(0,"搜索")),"click",1);
        noOperation(r,page(e(""),c(0,"搜索"),n(0,"选择配送地址")));
        if (!AutoRoute.isSensitiveField("请填写备 注") || AutoRoute.isSensitiveField("搜索商家")
                || !AutoRoute.isSearchLabel("搜索外卖商家或商品") || AutoRoute.isSearchLabel("搜索地址"))
            throw new AssertionError("unexpected field classification");
        checks++;
        for (String order : new String[]{"填写订单","确认外卖订单"})
            expect(route(false),page(n(0,order),n(0,"收货地址")),"back");

        List<Node> mixed = menu(true);
        mixed.add(6,n(4,"宫保鸡丁"));
        noOperation(route(true),mixed);
        r = route(true);
        expect(r,menu(true),"wait");
        expect(r,page(n(0,"核对订单")),"wait");
        expect(r,menu(true),"wait");
        expect(r,menu(true),"click",6);
        List<Node> unknownCount = menu(false);
        unknownCount.set(9,n(0,""));
        expect(r,unknownCount,"wait");
        expect(r,menu(false),"click",10);
    }
    private static void rowOwnership() {
        List<Node> valid = menu(true);
        valid.add(n(4,"月售100+份"));
        valid.add(n(4,"好评率98%"));
        valid.add(n(4,"原价￥26.00"));
        valid.add(n(4,"券后价 ¥19.9"));
        AutoRoute r = route(true);
        expect(r,valid,"wait");
        expect(r,valid,"click",6);
        for (String other : new String[]{"清汤面","宫保鸡丁×1","双人套餐","选规格"}) {
            List<Node> mixed = menu(false);
            mixed.add(n(4,other));
            noOperation(route(true),mixed);
        }
        for (String other : new String[]{"综合排序","搜索历史","选择收货地址"}) {
            List<Node> results = menu(true);
            results.add(n(0,other));
            noOperation(route(true),results);
        }
        List<Node> incomplete = menu(true);
        incomplete.set(2,n(0,""));
        noOperation(route(true),incomplete);
        incomplete = menu(true);
        incomplete.set(7,n(0,"共0件"));
        noOperation(route(true),incomplete);
        List<Node> mixed = menu(false);
        mixed.add(n(4,"2"));
        noOperation(route(true),mixed);
        mixed = menu(false);
        mixed.set(8,n(4,""));
        mixed.add(n(8,"1"));
        noOperation(route(true),mixed);
        mixed = menu(false);
        mixed.set(7,n(4,""));
        mixed.set(8,n(4,""));
        mixed.set(9,n(4,"已选1件"));
        noOperation(route(true),mixed);
        mixed = menu(false);
        mixed.add(n(0,"×1"));
        noOperation(route(true),mixed);
        mixed = menu(true);
        mixed.add(n(0,"×1"));
        noOperation(route(true),mixed);
    }

    private static void readOnlyCheckout() {
        List<Node> grouped = page(n(0,"填写订单\n收货地址\n立即配送\n实付 ¥18.90\n提交订单 ¥18.90"));
        if (!AutoRoute.hasCheckoutMarker(grouped.get(1).text)) throw new AssertionError("Ignored order");
        AutoRoute restored = route(true);
        expect(restored,grouped,"back");
        expect(restored,menu(false),"click",10);
        expect(restored,grouped,"quote");
        AutoRoute search = route(true);
        List<Node> results = menu(true);
        results.set(1,c(0,SHOP));
        results.add(n(0,"综合排序"));
        expect(search,results,"click",1);
        expect(search,results,"wait");
        List<Node> inside = menu(true);
        inside.add(e("搜索店内菜品"));
        expect(search,inside,"wait");
        expect(search,inside,"click",6);
        for (String marker : new String[]{"提交订单¥18.9","提交订单 ￥18.90","提交并支付：¥0.01","确认下单19元"}) {
            AutoRoute r = route(false);
            expect(r,menu(false),"click",10);
            List<Node> next = page(n(0,"填写订单"),c(0,marker));
            expect(r,next,"quote");
            expect(r,next,"quote");
        }
        for (String t : new String[]{"提交订单￥18.999","待提交订单","提交订单并购买会员","立即下单","支付"})
            if (AutoRoute.checkoutSubmit(t)) throw new AssertionError("Invalid submit marker");
        checks++;
        if (!AutoRoute.checkoutTitle("确认外卖订单") || !AutoRoute.checkoutTitle("填写订单")
                || AutoRoute.checkoutTitle("填写订单备注")) throw new AssertionError("Invalid checkout title");
        checks++;
    }
    public static void main(String[] args) {
        endToEnd(0);
        endToEnd(1);
        reentry();
        safety();
        lists();
        navigationGuards();
        rowOwnership();
        readOnlyCheckout();
        System.out.println("AutoRoute OK (" + checks + " synthetic checks)");
    }
}
