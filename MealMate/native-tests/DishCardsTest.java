package cn.fanbibi.local;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import cn.fanbibi.local.AutoRoute.Node;
import cn.fanbibi.local.DishCards.Item;

/** Synthetic search results: titles only. No app access or real user data. */
public final class DishCardsTest {
    private static final String SHOP = "春草小馆（江南店）", FOOD = "番茄牛肉面";
    private static int checks;
    private static Node label(int parent, String s) { return new Node(parent,s,false,false,false); }
    private static Node click(int parent, String s) { return new Node(parent,s,true,false,false); }
    private static Node list(int parent) { return new Node(parent,"",false,false,true); }
    private static Node edit(int parent, String s) { return new Node(parent,s,false,true,false); }
    private static List<Node> results() {
        return new ArrayList<>(Arrays.asList(label(-1,""),edit(0,"面"),label(0,"综合排序"),list(0)));
    }
    private static void add(List<Node> nodes, String shop, String... dishes) {
        int parent = nodes.size();
        nodes.add(label(3,""));
        nodes.add(click(parent,shop));
        for (String dish : dishes) nodes.add(label(parent,dish));
    }
    private static List<Node> card(String shop, String... dishes) {
        List<Node> nodes = results(); add(nodes,shop,dishes); return nodes;
    }
    private static void check(boolean success) {
        if (!success) throw new AssertionError("DishCards check " + (checks + 1));
        checks++;
    }
    private static void none(List<Node> nodes) { check(DishCards.read(nodes,"面").isEmpty()); }
    public static void main(String[] args) {
        List<Node> a = card(SHOP,FOOD,"￥19.8","月售105","番茄牛肉面（小份）","辣子鸡饭","面食月售90");
        add(a,"朝露小馆·南门店","清汤面","¥ 0.01","清汤面");
        List<Item> first = DishCards.read(a,"面");
        check(first.size()==3 && first.get(0).shop.equals(SHOP) && first.get(0).dish.equals(FOOD));
        check(first.get(1).dish.equals("番茄牛肉面（小份）") && first.get(2).shop.equals("朝露小馆·南门店"));
        check(DishCards.read(a,"番茄 牛肉").size()==2);
        check(DishCards.read(a,"面\n").isEmpty());
        check(DishCards.read(a," ").isEmpty());
        check(DishCards.read(a,"盖浇饭").isEmpty());
        List<Node> b = card("朝露小馆·南门店","清汤面","¥12");
        add(b,"春草小馆 (江南店)","番茄 牛肉面","番茄牛肉面(大份)");
        List<Item> common = DishCards.common(first,DishCards.read(b,"面"));
        check(common.size()==2 && common.get(0)==first.get(0) && common.get(1)==first.get(2));
        check(DishCards.common(first,DishCards.read(card("春草小馆（江北店）",FOOD),"面")).isEmpty());
        check(DishCards.common(first,DishCards.read(card(SHOP,FOOD+"（大份）"),"面")).isEmpty());
        check(DishCards.common(first,Collections.emptyList()).isEmpty());
        check(!new Item("云餐厅(北门店)","冻茶 500ml").key().equals(new Item("云餐厅(北门店)","冻茶 350ml").key()));
        List<Item> many = new ArrayList<>();
        for (int i=0; i<15; i++) {
            Item it = new Item(SHOP,FOOD+i);
            many.add(it); many.add(it);
        }
        List<Item> cap = DishCards.common(many,many);
        check(cap.size()==8 && cap.get(7).dish.equals(FOOD+7));

        for (String shop : new String[]{SHOP, "春草小馆(南园店)", "春草小馆·东区店", "春草小馆-南园店",
                "春草小馆天河路店", "春草小馆【南园店】", "春草小馆(南园)店", "春草小馆(北门)"})
            check(DishCards.read(card(shop,FOOD),"面").size()==1);
        List<Node> nested = results();
        nested.addAll(Arrays.asList(label(3,""),click(4,""),label(5,SHOP),list(4),label(7,""),
                label(8,FOOD),label(8,"￥18.80"),click(8,"+")));
        check(DishCards.read(nested,"牛肉").size()==1);
        List<Node> flat = Arrays.asList(label(-1,""),click(0,""),label(1,SHOP),label(1,FOOD));
        check(DishCards.read(flat,"面").size()==1);
        none(Arrays.asList(label(-1,""),click(0,SHOP),label(0,FOOD)));
        none(Arrays.asList(label(-1,""),list(0),click(1,SHOP),label(1,FOOD)));
        none(Arrays.asList(label(-1,""),label(0,""),label(1,SHOP),label(1,FOOD)));
        none(Arrays.asList(label(-1,""),label(0,""),click(1,SHOP),edit(1,FOOD)));
        none(Arrays.asList(label(-1,""),click(0,""),label(1,SHOP),click(1,"+"),label(1,FOOD)));
        none(Arrays.asList(label(-1,""),label(0,""),click(1,SHOP),label(0,""),label(3,FOOD)));
        none(Arrays.asList(label(-1,""),label(0,""),click(1,SHOP),click(1,"春草小馆（北区店）"),label(1,FOOD)));
        none(Arrays.asList(label(-1,""),label(0,""),click(1,SHOP),click(1,"天河小吃店"),label(1,FOOD)));
        none(Arrays.asList(label(-1,""),label(0,""),click(1,SHOP),label(1,FOOD),label(0,"提交订单")));
        none(Arrays.asList(label(-1,""),label(9,""),click(1,SHOP),label(1,FOOD)));
        none(Arrays.asList(label(-1,""),null));
        List<Node> duplicate = card(SHOP,FOOD);
        add(duplicate,"春草小馆(江南店)","干拌面");
        none(duplicate);
        for (String shop : new String[]{"春草小馆","电话(南园店)","推荐春草小馆(南园店)","春草小馆\n(南园店)"})
            none(card(shop,FOOD));
        for (String extra : new String[]{"请选择规格","售罄","猜你喜欢","广告","立即支付","去结算","收货地址",
                "含验证码","登录后可见","联系电话","13800000000","收件人","张女士","选口味","已下架"})
            none(card(SHOP,FOOD,extra));
        for (String bad : new String[]{"面食¥19","牛肉面19.9","牛肉面19元","面食优惠","搜索面条","牛肉面\n￥18",
                "牛肉面×2","牛肉面@地址","牛肉面<script>","牛肉面\u200B大份","点击购买面条"})
            none(card(SHOP,bad));
        List<Node> separated = card(SHOP,"咖喱饭");
        separated.add(label(3,FOOD));
        separated.add(label(3,"猜你喜欢"));
        add(separated,"朝露小馆·南门店",FOOD);
        none(separated);
        List<Node> mixed = card(SHOP,"广告",FOOD);
        add(mixed,"朝露小馆·南门店","清汤面");
        check(DishCards.read(mixed,"面").size()==1);
        System.out.println("DishCards OK (" + checks + " synthetic checks)");
    }
}
