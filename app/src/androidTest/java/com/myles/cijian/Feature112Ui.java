package com.myles.cijian;

import android.app.Activity;
import android.app.Instrumentation;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.res.Configuration;
import android.graphics.Rect;
import android.os.Build;
import android.os.Bundle;
import android.os.SystemClock;
import android.text.Layout;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.ScrollView;
import android.widget.TextView;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.Map;
import java.util.function.BooleanSupplier;

/** Exclusive disposable emulator. No SQL fixture, record mutation or overlay permission required. */
public final class Feature112Ui extends Instrumentation {
    private static final String[] KEYS = {"uiLanguage", "languagePromptSeen", "languagePromptPending",
        "learningStyle", "showFirstPass", "studyMode", "groupMode", "level", "frequency",
        "appWordSize", "deck.policy", "theme", "accent"};
    private MainActivity host;
    private boolean allowed;
    private int checks;
    private double minimum = Double.MAX_VALUE;

    @Override public void onCreate(Bundle args) {
        super.onCreate(args);
        allowed = args != null && "yes".equals(args.getString("disposable"));
        start();
    }

    private void check(boolean ok, String why) {
        if (!ok) throw new AssertionError(why);
        checks++;
    }

    private void ui(Runnable work) {
        Throwable[] error = {null};
        runOnMainSync(() -> { try { work.run(); } catch (Throwable e) { error[0] = e; } });
        if (error[0] != null) throw new AssertionError("UI assertion", error[0]);
    }

    private Object field(String name) {
        try {
            Field f = MainActivity.class.getDeclaredField(name);
            f.setAccessible(true);
            return f.get(host);
        } catch (ReflectiveOperationException e) { throw new AssertionError(e); }
    }

    private <T extends View> T find(View root, Class<T> type, String text) {
        if (root.getVisibility() != View.VISIBLE) return null;
        // The editable query is not a result. It already contains the word before the 220 ms search starts.
        if (type.isInstance(root) && (text == null || !(root instanceof EditText) && root instanceof TextView &&
                text.contentEquals(((TextView)root).getText()))) return type.cast(root);
        if (root instanceof ViewGroup) {
            ViewGroup group = (ViewGroup)root;
            for (int i = 0; i < group.getChildCount(); i++) {
                T answer = find(group.getChildAt(i), type, text);
                if (answer != null) return answer;
            }
        }
        return null;
    }

    private View body() { return (View)field("body"); }
    private TextView label(String text) { return find(body(), TextView.class, text); }
    private void await(String why, BooleanSupplier ready) {
        long deadline = SystemClock.uptimeMillis() + 30000;
        boolean[] done = {false};
        while (SystemClock.uptimeMillis() < deadline) {
            ui(() -> done[0] = ready.getAsBoolean());
            if (done[0]) { waitForIdleSync(); return; }
            SystemClock.sleep(60);
        }
        throw new AssertionError("Timed out waiting for " + why);
    }

    private void contrast(int text, int paper, String theme) {
        double ratio = Accent.contrast(text, paper);
        check(ratio >= 4.5, theme + " contrast " + ratio + " " + Accent.hex(text) + "/" + Accent.hex(paper));
        minimum = Math.min(minimum, ratio);
    }

    private static boolean gray(int color) {
        int rgb = color & 0xffffff;
        return rgb == (rgb & 255) * 0x010101;
    }

    private void monochrome() {
        for (int color : new int[]{Ui.BG, Ui.INK, Ui.MUTED, Ui.GREEN, Ui.PALE, Ui.SURFACE,
                Ui.ON_GREEN, Ui.LINE, Ui.SOFT, Ui.ACCENT, Ui.sky()})
            check(gray(color), "Non-neutral black and white theme color");
        for (int i = 0; i < 5; i++) check(gray(Journal.tone(i)), "Colored level or status icon");
        check(Ui.brandIcon() == R.drawable.ic_word_neutral, "In-app mark must follow black and white");
        for (boolean review : new boolean[]{false, true}) {
            Folio scene = new Folio(host, review);
            scene.layout(0, 0, 440, 164);
            android.graphics.Bitmap image = android.graphics.Bitmap.createBitmap(440, 164,
                    android.graphics.Bitmap.Config.ARGB_8888);
            scene.draw(new android.graphics.Canvas(image));
            int[] pixels = new int[440 * 164];
            image.getPixels(pixels, 0, 440, 0, 0, 440, 164);
            int off = 0, drawn = 0;
            for (int pixel : pixels) {
                if (!gray(pixel)) off++;
                if (pixel != scene.sky) drawn++;
            }
            image.recycle();
            check(off == 0 && drawn > 500, "Check landscape grayscale and visible drawing: " + off);
        }
    }

    private void palette() {
        try {
            Method palette = Ui.class.getDeclaredMethod("palette", boolean.class, String.class, String.class);
            palette.setAccessible(true);
            for (boolean dark : new boolean[]{false, true}) {
                for (String id : Accent.IDS) {
                    String[] samples = id.equals("CUSTOM")
                            ? new String[]{"#000000","#FFFFFF","#888888","#00FF00","#0000FF","#FF0088"}
                            : new String[]{"#32715F"};
                    for (String color : samples) {
                        palette.invoke(null, dark, id, color);
                        String name = id + " " + color + (dark ? " night" : " day");
                        check(Ui.DARK == dark, "Wrong mode " + name);
                        if (id.equals("BLACK") || (id.equals("CUSTOM") && (color.equals("#000000")
                                || color.equals("#FFFFFF") || color.equals("#888888")))) {
                            check(Accent.nearest(id,color) == Accent.index("BLACK"), "Unexpected system control tint");
                            monochrome();
                        }
                        else check(!Ui.MONO && Ui.brandIcon() == R.drawable.ic_launcher, "Stale neutral theme");
                        contrast(Ui.ON_GREEN, Ui.GREEN, name);
                        for (int paper : new int[]{Ui.BG, Ui.SURFACE, Ui.PALE, Ui.SOFT, Ui.sky()})
                            for (int text : new int[]{Ui.INK, Ui.ACCENT, Ui.MUTED}) contrast(text, paper, name);
                    }
                }
            }
        } catch (ReflectiveOperationException e) { throw new AssertionError(e); }
        finally { Ui.applyTheme(host); }
    }

    private void fullText(TextView text) {
        Layout layout = text.getLayout();
        check(layout != null && layout.getLineCount() > 0, "Missing text layout");
        check(layout.getLineEnd(layout.getLineCount()-1) == text.length(), "Incomplete text " + text.getText());
        for (int i = 0; i < layout.getLineCount(); i++)
            check(layout.getEllipsisCount(i) == 0 && layout.getLineWidth(i) <= layout.getWidth()+1,
                    "Clipped line " + i + " in " + text.getText());
        check(layout.getHeight() <= text.getHeight()-text.getCompoundPaddingTop()-text.getCompoundPaddingBottom()+1,
                "Clipped height " + text.getText());
    }

    private void home(String appLabel) {
        await(appLabel, () -> label(appLabel) != null && label(appLabel).getHeight() > 0);
        ui(() -> {
            ScrollView scroll = (ScrollView)field("scroll");
            Folio art = find(body(), Folio.class, null);
            TextView floating = label("开启悬浮学习  ↗"), app = label(appLabel);
            check(art != null && art.getHeight() > 0 && art.getWidth() > 0, "Missing illustrated header");
            check(floating != null && floating.isClickable() && app.isClickable(), "Learning actions missing");
            fullText(floating);
            fullText(app);
            check(floating.getBottom() <= app.getTop(), "Overlapping actions");
            Configuration cfg = host.getResources().getConfiguration();
            if (cfg.orientation == Configuration.ORIENTATION_PORTRAIT && cfg.fontScale <= 1.05f &&
                    cfg.screenHeightDp >= 800 && !Journal.narrow(host)) {
                check(art.getHeight() < scroll.getHeight() / 3, "Art consumes too much of portrait viewport");
                check(scroll.getScrollY() == 0, "Home unexpectedly scrolled");
            } else {
                // A large-font or landscape viewport may need scrolling.
                scroll.scrollTo(0, Math.max(0, body().getTop() + app.getBottom() - scroll.getHeight()));
            }
            Rect box = new Rect();
            check(app.getGlobalVisibleRect(box) && box.height() >= app.getHeight()-1,
                    "App action obscured at height " + cfg.screenHeightDp + " font " + cfg.fontScale);
            check(floating.getGlobalVisibleRect(box) && box.height() >= floating.getHeight()-1,
                    "Floating action obscured");
        });
    }

    private void library() {
        ui(() -> ((ViewGroup)field("nav")).getChildAt(1).performClick());
        await("first library page", () -> label("下一页") != null && label("下一页").isLaidOut());
        ui(() -> label("下一页").performClick());
        await("second library page", () -> label("上一页") != null && label("上一页").isLaidOut());
        // The previous fixture moved into the archive in egg rolls v4.
        String word = WordStore.get(getTargetContext()).words("ALL", "", "all", false, false, 0)
                .stream().map(w -> w.word).max(java.util.Comparator.comparingInt(String::length))
                .orElseThrow(AssertionError::new);
        ui(() -> {
            TextView next = label("下一页"), previous = label("上一页");
            EditText input = find(body(), EditText.class, null);
            check(input != null && next != null && previous != null, "Expected two paging actions");
            Object old = field("searchGeneration");
            input.setText("スーパー");
            input.setText(word);
            Object edited = field("searchGeneration");
            check(!old.equals(edited), "Typing must immediately invalidate the old page");
            // Same main-loop turn, strictly before the deferred query can run.
            next.performClick();
            previous.performClick();
            check(edited.equals(field("searchGeneration")), "Stale pagination started a second request");
        });
        await("full longest headword", () -> label(word) != null && label(word).getWidth() > 0);
        ui(() -> {
            check(label("上一页") == null && label("下一页") == null, "Stale pager after narrowing search");
            fullText(label(word));
            find(body(), EditText.class, null).setText("");
        });
        await("first page after clearing query", () -> label("下一页") != null);
        ui(() -> check(label("上一页") == null, "Cleared search reused old offset"));
    }

    private void exercise(SharedPreferences p) {
        check(p.edit().putString("uiLanguage","ZH").putBoolean("languagePromptSeen",true)
                .putBoolean("languagePromptPending",false).putString("learningStyle","ROAM")
                .putBoolean("showFirstPass",false).putString("studyMode","all").putString("groupMode","OFF")
                .putString("level","N5").putString("frequency","ALL").putInt("appWordSize",48)
                .putString("deck.policy","manual").putString("theme","LIGHT").putString("accent","BLACK")
                .commit(), "Preferences unavailable");
        host = (MainActivity)startActivitySync(new Intent(getTargetContext(), MainActivity.class)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK));
        await("hidden progress", () -> field("cachedHome") != null && field("cachedTasks") != null);
        ui(() -> {
            check(label("显示学习进度") != null && find(body(), Folio.class, null) == null,
                    "Hidden progress must have a way back");
            label("显示学习进度").performClick();
            check(p.getBoolean("showFirstPass",false), "Restored progress did not persist");
        });
        home("App 内连续浏览");
        ui(() -> label("认真记忆").performClick());
        home("App 内认真记忆");
        library();
        ui(this::palette);
    }

    @Override public void onStart() {
        Bundle result = new Bundle();
        int code = Activity.RESULT_CANCELED;
        try {
            check(allowed && ("ranchu".equals(Build.HARDWARE) || "goldfish".equals(Build.HARDWARE)),
                    "Disposable emulator only. Supply -e disposable yes");
            SharedPreferences p = new Prefs(getTargetContext()).data;
            Map<String,?> saved = p.getAll();
            try { exercise(p); }
            finally {
                if (host != null) { ui(() -> host.finish()); waitForIdleSync(); }
                SharedPreferences.Editor edit = p.edit();
                for (String key : KEYS) {
                    Object value = saved.get(key);
                    if (value == null) edit.remove(key);
                    else if (value instanceof Boolean) edit.putBoolean(key,(Boolean)value);
                    else if (value instanceof Integer) edit.putInt(key,(Integer)value);
                    else if (value instanceof String) edit.putString(key,(String)value);
                }
                check(edit.commit(), "Could not restore preferences");
            }
            result.putString("stream","PASS: " + checks + " visual and interaction checks, lowest contrast " + minimum + "\n");
            code = Activity.RESULT_OK;
        } catch (Throwable e) { result.putString("stream", "FAIL: " + android.util.Log.getStackTraceString(e)); }
        finish(code, result);
    }
}
