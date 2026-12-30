package cn.fanbibi.local;

import java.util.ArrayList;
import java.util.List;

import static cn.fanbibi.local.PriceSession.Window.*;

/** Synthetic frames exercise the same route + order review gate used by the service. */
public final class PriceSessionTest {
    private static final String SHOP = "青禾小馆（西园店）", DISH = "番茄鸡蛋饭", AREA = "青禾大厦东门";
    private static int checks;

    private static void check(boolean ok) {
        if (!ok) throw new AssertionError("PriceSession check " + (checks+1));
        checks++;
    }

    private static List<AutoRoute.Node> page(String... values) {
        List<AutoRoute.Node> nodes = new ArrayList<>();
        nodes.add(new AutoRoute.Node(-1, "", false, false, false));
        for (String text : values) {
            boolean button = text.equals("去结算") || text.equals("提交订单");
            nodes.add(new AutoRoute.Node(0, text, button, false, false));
        }
        return nodes;
    }

    private static List<AutoRoute.Node> order(String price) {
        return page("确认订单", "收货地址", AREA, "尽快送达", SHOP, DISH, "×1", "共1件",
                "配送费", "¥2", "实付", "¥", price, "提交订单");
    }

    private static PriceSession atPreview(int slot) {
        PriceSession s = new PriceSession(slot, SHOP, DISH, AREA, false);
        check(s.window(null, "target", "prev", 4200) == WAIT);
        check(s.window("prev", "target", "prev", 5600) == WAIT);
        check(s.window("target", "target", "prev", 6300) == READ);
        // Yesterday's preview must not count as today's first reading.
        check("back".equals(s.step(order("1.00")).type));
        AutoRoute.Action next = s.step(page(SHOP, DISH+"×1", "已选1件", "去结算"));
        check("click".equals(next.type) && next.index == 4);
        check(s.confirmedCents < 0);
        return s;
    }

    public static void main(String[] args) {
        PriceSession a = atPreview(0);
        check("wait".equals(a.step(order("1.00")).type));
        check("wait".equals(a.step(order("18.90")).type));
        check(a.window(null, "target", "prev", 8200) == WAIT);
        check(a.window("target", "target", "prev", 8900) == READ);
        check("wait".equals(a.step(order("18.90")).type));
        check("quote".equals(a.step(order("18.90")).type) && a.confirmedCents == 1890);
        PriceSession b = atPreview(1);
        check("wait".equals(b.step(order("18.90")).type));
        check("wait".equals(b.step(page("正在加载")).type));
        check("wait".equals(b.step(order("18.90")).type));
        check("wait".equals(b.step(order("16.75")).type));
        check("quote".equals(b.step(order("16.75")).type) && a.confirmedCents-b.confirmedCents == 215);

        PriceSession grouped = atPreview(1);
        List<AutoRoute.Node> block = page("确认外卖订单\n配送地址\n" + AREA + "\n立即配送\n"
                + SHOP + "\n" + DISH + "\n×1\n实付\n¥\n18\n.90\n提交订单¥18.90");
        check("wait".equals(grouped.step(block).type));
        check("quote".equals(grouped.step(block).type) && grouped.confirmedCents == 1890);
        PriceSession changing = atPreview(0);
        for (int i=0; i<7; i++)
            check((i==6 ? "stop" : "wait").equals(changing.step(order("20.0"+i)).type));
        check(changing.confirmedCents == -1);
        PriceSession off = new PriceSession(0,SHOP,DISH,AREA,true);
        check(off.window("another", "target", "prev", 500) == LEAVE);
        check(off.window(null, "target", "prev", 7000) == UNREADABLE);
        check(off.window("prev", "target", "prev", 7000) == LEAVE);
        check(off.window("target", "target", "prev", 7500) == READ);
        check(off.window("prev", "target", "prev", 7800) == LEAVE);
        for (int i=1; i<=4; i++) check(off.window(null, "target", "prev", 8000+i*700) ==
                (i<4 ? WAIT : UNREADABLE));
        System.out.println("PriceSession OK (" + checks + " synthetic checks)");
    }
}
