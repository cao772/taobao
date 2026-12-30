package cn.fanbibi.local;

import java.util.List;

/** One platform, one fresh preview. Keep neither window contents nor earlier quotes. */
final class PriceSession {
    enum Window { READ, WAIT, LEAVE, UNREADABLE }
    private static final int STARTUP_MS = 7_000;
    private static final int MAX_PREVIEW_FRAMES = 7;
    private final AutoRoute route;
    private final String shop, dish, area;
    private int previousCents = -1, frames, missing;
    private boolean seen;
    int confirmedCents = -1;

    PriceSession(int platform, String query) {
        this.shop = this.dish = this.area = "";
        this.route = new AutoRoute(platform, query);
    }

    PriceSession(int platform, String shop, String dish, String area, boolean allowAdd) {
        this.shop = shop;
        this.dish = dish;
        this.area = area;
        this.route = new AutoRoute(platform, shop, dish, allowAdd);
    }

    // A cold launch may still show our previous window or no root at all.
    // Never traverse an unknown app, even during the launch grace period.
    Window window(String owner, String expected, String previous, long elapsedMs) {
        if (owner != null && owner.equals(expected)) {
            seen = true;
            missing = 0;
            return Window.READ;
        }
        previousCents = -1;
        if (owner == null || owner.isEmpty()) {
            if (!seen) return elapsedMs < STARTUP_MS ? Window.WAIT : Window.UNREADABLE;
            route.step(null); // break consecutive empty-cart confirmations
            return ++missing < 4 ? Window.WAIT : Window.UNREADABLE;
        }
        if (!seen && owner.equals(previous) && elapsedMs < STARTUP_MS) return Window.WAIT;
        return Window.LEAVE;
    }

    AutoRoute.Action step(List<AutoRoute.Node> nodes) {
        AutoRoute.Action a = route.step(nodes);
        if (!"quote".equals(a.type)) {
            previousCents = -1;
            return a;
        }
        QuoteCheck.Result q = QuoteCheck.inspect(nodes, shop, dish, area);
        if (q.cents >= 0 && previousCents == q.cents) {
            confirmedCents = q.cents;
            return a;
        }
        previousCents = q.cents;
        if (++frames >= MAX_PREVIEW_FRAMES) {
            return new AutoRoute.Action("stop", -1, q.cents >= 0 ? "金额仍在变化，暂不计入" : q.reason);
        }
        return new AutoRoute.Action("wait", -1, "核对结算金额");
    }
}
