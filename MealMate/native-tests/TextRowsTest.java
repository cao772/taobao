package cn.fanbibi.local;

import java.util.Arrays;

public final class TextRowsTest {
    private static TextRows.Part cell(int x, int y, int h, String text) {
        return new TextRows.Part(x, y, y+h, text);
    }
    private static void check(String expected, TextRows.Part... parts) {
        String actual = TextRows.combine(Arrays.asList(parts));
        if (!expected.equals(actual)) throw new AssertionError("Unexpected row ordering: " + actual);
    }
    public static void main(String[] args) {
        check("");
        check("", cell(0,2,20,"   "));
        check("合计 ¥19.90", cell(720, 50, 53, "¥19.90"), cell(40, 64, 23, "合计 "));
        check("配送费 ¥2\n已优惠 ¥9\n实付 ¥15.80",
                cell(720,15,28,"¥2"), cell(30,18,26,"配送费"), cell(30,67,30,"已优惠"),
                cell(720,67,30,"¥9"), cell(720,112,44,"¥15.80"), cell(32,121,32,"实付"));
        check("¥9.99\n优惠券 -¥2", cell(530,60,30,"-¥2"), cell(13,61,28,"优惠券"), cell(672,28,32,"¥9.99"));
        check("实付 ¥ 18 .80", cell(600,60,40,"18"),cell(550,70,30,"¥"),
                cell(665,68,30,".80"),cell(410,74,22,"实付"));
        System.out.println("TextRows OK (6 cases)");
    }
}
