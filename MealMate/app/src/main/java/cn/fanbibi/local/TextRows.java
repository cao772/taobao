package cn.fanbibi.local;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** Align left labels and right totals even if recognition returns two vertical blocks. */
final class TextRows {
    private TextRows() {}

    static final class Part {
        final int x, middle, height;
        final String text;

        Part(int x, int top, int bottom, String text) {
            this.x = x;
            this.middle = (top + bottom) / 2;
            this.height = Math.max(1, bottom - top);
            this.text = text.trim();
        }
    }

    static String combine(List<Part> input) {
        ArrayList<Part> parts = new ArrayList<>(input);
        Collections.sort(parts, (a,b) -> Integer.compare(a.middle, b.middle));
        StringBuilder assembled = new StringBuilder();
        List<Part> row = new ArrayList<>();
        for (Part candidate : parts) {
            if (candidate.text.isEmpty()) continue;
            if (!row.isEmpty()) {
                Part first = row.get(0);
                // Limit vertical drift to avoid attaching an amount to an adjacent discount row.
                int tolerance = Math.max(3, (first.height + candidate.height) / 4);
                if (candidate.middle - first.middle > tolerance) {
                    appendRow(row, assembled);
                    row.clear();
                }
            }
            row.add(candidate);
        }
        if (!row.isEmpty()) appendRow(row, assembled);
        return assembled.toString();
    }

    private static void appendRow(List<Part> row, StringBuilder output) {
        Collections.sort(row, (a,b) -> Integer.compare(a.x,b.x));
        if (output.length() > 0) output.append('\n');
        for (int i = 0; i < row.size(); i++) {
            if (i > 0) output.append(' ');
            output.append(row.get(i).text);
        }
    }
}
