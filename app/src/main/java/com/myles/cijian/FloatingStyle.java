package com.myles.cijian;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.LayerDrawable;
import android.graphics.drawable.RippleDrawable;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.TextUtils;
import android.text.style.ImageSpan;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

/** Shared floating card geometry and controls. The settings preview never owns a study session. */
final class FloatingStyle {
    private FloatingStyle() {}

    static GradientDrawable ball(Context c) {
        GradientDrawable surface = Ui.shape(Ui.GREEN, 28, c);
        surface.setStroke(Math.max(1, Ui.dp(c, 1)), Accent.mix(Ui.GREEN, Ui.ON_GREEN, .22));
        return surface;
    }

    static void frame(LinearLayout root) {
        Context c = root.getContext();
        root.setPadding(Ui.dp(c, 12), Ui.dp(c, 2), Ui.dp(c, 12), Ui.dp(c, 4));
        View grip = new View(c);
        grip.setBackground(Ui.shape(Accent.mix(Ui.SURFACE, Ui.MUTED, .43), 2, c));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(Ui.dp(c, 28), Ui.dp(c, 3));
        lp.gravity = Gravity.CENTER_HORIZONTAL;
        lp.setMargins(0, Ui.dp(c, 2), 0, Ui.dp(c, 2));
        root.addView(grip, lp);
    }

    static String readingLine(Word w) {
        return Ui.reading(w) + "  " + w.pitch + "   ·   " + Ui.grammar(w)
                + ("NONE".equals(w.frequency) ? "" : " · " + L.t(Frequency.label(w.frequency)));
    }

    static String status(Prefs p, String label) {
        return p.groupMode().equals("SIZE") ? L.t("换组 ›\n") + label : label;
    }

    static TextView clock(Context c, String label, boolean undo, boolean grouped) {
        boolean active = undo || grouped;
        TextView t = Ui.bold(c, label, undo ? 11 : 10, active ? Ui.GREEN : Ui.MUTED);
        t.setMinHeight(Ui.dp(c, 32));
        t.setGravity(active ? Gravity.CENTER : Gravity.CENTER_VERTICAL);
        t.setFontFeatureSettings("tnum");
        if (active) t.setBackground(Ui.shape(Ui.PALE, 9, c));
        return t;
    }

    static TextView headerText(Context c, String label, int width) {
        TextView v = Ui.bold(c, label, 12, Ui.GREEN);
        v.setGravity(Gravity.CENTER);
        v.setMinHeight(Ui.dp(c, 36));
        v.setLayoutParams(new LinearLayout.LayoutParams(Ui.dp(c, width), -2));
        return v;
    }

    static TextView headword(Context c, Prefs p, String word) {
        TextView t = Ui.text(c, word, p.wordSize(), Ui.INK);
        t.setTypeface(Typeface.DEFAULT_BOLD);
        return t;
    }

    static TextView reading(Context c, Prefs p, String text) {
        TextView v = Ui.text(c, text, p.readingSize(), Ui.ACCENT);
        v.setPadding(0, Ui.dp(c, 2), 0, Ui.dp(c, 2));
        return v;
    }

    static TextView meaning(Context c, Prefs p, String text, boolean expanded, boolean revealed) {
        TextView v = Ui.text(c, text, p.meaningSize(), revealed ? Ui.INK : Ui.MUTED);
        if (!expanded) {
            v.setMaxLines(p.meaningLines());
            v.setEllipsize(TextUtils.TruncateAt.END);
        }
        v.setMinHeight(Ui.dp(c, 26));
        v.setGravity(Gravity.CENTER_VERTICAL);
        return v;
    }

    static LinearLayout toolbar(Context c) {
        LinearLayout row = Ui.row(c);
        row.setBaselineAligned(false);
        LayerDrawable rule = new LayerDrawable(new Drawable[]{Ui.shape(Ui.LINE, 0, c)});
        rule.setLayerHeight(0, Math.max(1, Ui.dp(c, .6f)));
        rule.setLayerGravity(0, Gravity.TOP | Gravity.FILL_HORIZONTAL);
        row.setBackground(rule);
        return row;
    }

    // Replace the symbol visually while retaining its label and original control description.
    // The glyph has a fixed dp size even when the user increases the study typography.
    static TextView icon(Context c, String label, String glyph, int width, int height, boolean active) {
        boolean transport = glyph.equals("pause") || glyph.equals("play");
        boolean close = glyph.equals("close");
        boolean filled = transport || active;
        int size = transport ? 16 : close ? 17 : 20;
        int ink = transport ? Ui.ON_GREEN : active ? Ui.ACCENT : close ? Ui.MUTED : Ui.INK;
        Drawable symbol = Glyph.of(c, glyph, size, ink);
        if (filled || close) {
            int diameter = Ui.dp(c, filled ? 28 : 26);
            GradientDrawable disk = Ui.shape(transport ? Ui.GREEN : close ? Ui.SOFT : Ui.PALE, 15, c);
            LayerDrawable layered = new LayerDrawable(new Drawable[]{disk, symbol});
            layered.setLayerSize(1, symbol.getIntrinsicWidth(), symbol.getIntrinsicHeight());
            layered.setLayerGravity(1, Gravity.CENTER);
            layered.setBounds(0, 0, diameter, diameter);
            symbol = layered;
        }
        SpannableString text = new SpannableString(label);
        text.setSpan(new ImageSpan(symbol), 0, text.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        TextView v = headerText(c, "", width);
        v.setMinHeight(Ui.dp(c, height));
        v.setText(text);
        v.setBackground(new RippleDrawable(ColorStateList.valueOf((Ui.GREEN & 0xffffff) | 0x20000000),
                null, Ui.shape(0xffffffff, 14, c)));
        return v;
    }

    static final class Preview {
        final TextView word, badge, reading, meaning;
        Preview(TextView word, TextView badge, TextView reading, TextView meaning) {
            this.word = word;
            this.badge = badge;
            this.reading = reading;
            this.meaning = meaning;
        }
    }

    static Preview preview(LinearLayout root, Prefs p) {
        Context c = root.getContext();
        root.setBackground(Ui.panel(c, 18));
        root.setAlpha(p.alpha() / 100f);
        frame(root);
        LinearLayout top = Ui.row(c);
        TextView badge = clock(c, status(p,p.intervalLabel() + "s"), false, p.groupMode().equals("SIZE"));
        Ui.weighted(top, badge);
        PositionLock lock = new PositionLock(c, p.positionLocked(), null);
        lock.setClickable(false);
        lock.setFocusable(false);
        top.addView(lock);
        top.addView(headerText(c, L.t("详情"), 36));
        top.addView(icon(c, "●", "dot", 36, 36, false));
        top.addView(icon(c, "×", "close", 40, 44, false));
        root.addView(top);
        TextView word = headword(c, p, "…");
        TextView reading = reading(c, p, "");
        TextView meaning = meaning(c, p, "", false, !p.conceal());
        root.addView(word);
        root.addView(reading);
        root.addView(meaning);
        LinearLayout actions = toolbar(c);
        for (String glyph : new String[]{"prev", "pause", "voice", "star", "checkCircle", "next"}) {
            Ui.weighted(actions, icon(c, "•", glyph, 40, 36, false));
        }
        root.addView(actions);
        top.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
        actions.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
        return new Preview(word, badge, reading, meaning);
    }
}
