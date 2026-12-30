package cn.fanbibi.local;
import java.util.ArrayList;
import java.util.List;

public class QuoteCheckTest {
    static final String GOOD = "确认订单|收货地址|青禾大厦东门|立即配送|一碗小满（南园店）|照烧鸡腿饭|×1|共1件商品|配送费|￥3|已优惠|￥20.30|实付|￥18.90|提交订单";
    static int count;
    static void check(String page,int expected) {
        List<AutoRoute.Node> nodes = new ArrayList<>();
        for(String line:page.split("\\|"))nodes.add(new AutoRoute.Node(-1,line,false,false,false));
        QuoteCheck.Result q = QuoteCheck.inspect(nodes,"一碗小满(南园店)","照烧鸡腿饭","青禾大厦东门");
        if(q.cents!=expected||q.reason.contains("青禾"))throw new AssertionError("case "+(count+1)+", got "+q.cents+" "+q.reason);
        count++;
    }
    public static void main(String[] args) {
        check(GOOD,1890);
        check(GOOD.replace("实付|￥18.90", "需支付 ¥0.01"),1);
        check(GOOD.replace("实付|￥18.90", "合计：¥0"),0);
        check(GOOD.replace("实付|￥18.90", "应付款|¥|19.9"),1990);
        check(GOOD.replace("实付|￥18.90", "合计|￥23.90|实付￥18.90"),1890);
        check(GOOD.replace("照烧鸡腿饭|×1", "照烧鸡腿饭×1"),1890);
        check(GOOD.replace("×1|共1件商品",""),-1);
        check(GOOD.replace("青禾大厦东门","青禾大厦西门"),-1);
        check(GOOD.replace("南园店","南园二店"),-1);
        check(GOOD.replace("照烧鸡腿饭","照烧鸡腿饭大份"),-1);
        check(GOOD.replace("共1件商品","共2件商品"),-1);
        check(GOOD.replace("×1", "×2"),-1);
        check(GOOD.replace("立即配送","预约配送"),-1);
        check(GOOD+"|实付 18.9",1890);
        check(GOOD+"|需支付 18.91",-1);
        check(GOOD+"|自动续费",-1);
        check(GOOD+"|验证码",-1);
        check(GOOD+"|可乐×1",-1);
        check(GOOD.replace("实付|￥18.90","已省|¥11.80"),-1);
        check(GOOD.replace("实付|￥18.90","实付|18.999"),-1);
        check(GOOD.replace("实付|￥18.90","商品合计 ¥100"),-1);
        check(GOOD.replace("确认订单|","").replace("|提交订单",""),-1);
        check(GOOD.replace("实付|￥18.90", "实付￥|18|.90"),1890);
        check(GOOD.replace("实付|￥18.90", "实付|￥|18|.|09"),1809);
        check(GOOD.replace("实付|￥18.90", "应付款|￥18.|9元"),1890);
        check(GOOD.replace("实付|￥18.90", "实付|￥18|.900"),-1);
        check(GOOD.replace("实付|￥18.90", "合计￥25|实付|--"),-1);
        check(GOOD.replace("实付|￥18.90", "合计￥25|应付￥18|."),-1);
        check(GOOD.replace("共1件商品", "购物车共2件商品"),-1);
        check(GOOD.replace("收货地址|青禾大厦东门", "收货地址：青禾大厦东门"),1890);
        check(GOOD.replace("青禾大厦东门", "青禾大厦西门|备注青禾大厦东门"),-1);
        check(GOOD.replace("确认订单", "填写订单"),1890);
        System.out.println("QuoteCheck OK ("+count+" cases)");
    }
}
