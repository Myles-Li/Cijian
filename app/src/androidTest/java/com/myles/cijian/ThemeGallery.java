package com.myles.cijian;

import android.app.Activity;
import android.app.Instrumentation;
import android.content.Context;
import android.content.res.Configuration;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Path;
import android.os.Build;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.lang.reflect.Method;

/** Paired light/dark previews using the app's drawing code, without changing device preferences. */
public final class ThemeGallery extends Instrumentation {
    private static final String CUSTOM = "#FF0088";
    private static final int WIDTH = 360, HEIGHT = 490, GUTTER = 12, COLUMNS = 4;
    private boolean allowed;

    @Override public void onCreate(Bundle args) {
        super.onCreate(args);
        allowed = args != null && "yes".equals(args.getString("disposable"));
        start();
    }

    private static void draw(Canvas canvas, View view, int x, int y, int w, int h, int radius) {
        Context c = view.getContext();
        int width = Ui.dp(c,w), height = Ui.dp(c,h);
        view.measure(View.MeasureSpec.makeMeasureSpec(width,View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(height,View.MeasureSpec.EXACTLY));
        view.layout(0,0,width,height);
        int save = canvas.save();
        canvas.translate(Ui.dp(c,x),Ui.dp(c,y));
        // A bitmap Canvas does not use the parent card's hardware outline clipping.
        Path bounds = new Path();
        bounds.addRoundRect(0,0,width,height,Ui.dp(c,radius),Ui.dp(c,radius),Path.Direction.CW);
        canvas.clipPath(bounds);
        view.draw(canvas);
        canvas.restoreToCount(save);
    }

    private static Folio banner(Context c, boolean review) {
        Folio art = new Folio(c,review);
        LinearLayout left = Ui.column(c);
        left.setGravity(Gravity.CENTER_VERTICAL);
        left.setPadding(Ui.dp(c,18),Ui.dp(c,14),0,Ui.dp(c,14));
        left.addView(Ui.bold(c,review ? "每日记忆任务" : "浏览进度",14,Ui.ACCENT));
        Ui.gap(left,5);
        left.addView(Ui.heading(c,review ? "12" : "684",32,Ui.INK));
        left.addView(Ui.text(c,review ? "个词待复习" : "共 1,085 词",12,Ui.INK));
        if (!review) {
            Ui.gap(left,8);
            LinearLayout row = Ui.row(c);
            LinearLayout bar = Ui.row(c);
            bar.setBackground(Ui.shape(Accent.mix(Ui.SURFACE,Ui.ACCENT,.23),4,c));
            View fill = new View(c);
            fill.setBackground(Ui.shape(Ui.ACCENT,4,c));
            bar.setWeightSum(100);
            bar.addView(fill,new LinearLayout.LayoutParams(0,-1,63));
            row.addView(bar,new LinearLayout.LayoutParams(0,Ui.dp(c,6),1));
            TextView number = Ui.bold(c,"63%",12,Ui.ACCENT);
            number.setPadding(Ui.dp(c,8),0,0,0);
            row.addView(number);
            left.addView(row);
        }
        art.addView(left,new FrameLayout.LayoutParams(Ui.dp(c,161),-1));
        return art;
    }

    private static void cell(Context c, Canvas canvas, String id, boolean dark) {
        View background = new View(c);
        background.setBackground(Ui.shape(Ui.BG,20,c));
        draw(canvas,background,0,0,WIDTH,HEIGHT,20);
        String label = id + (dark ? " / DARK" : " / LIGHT");
        if ("CUSTOM".equals(id)) label += "   " + CUSTOM;
        TextView title = Ui.heading(c,label,16,Ui.INK);
        title.setGravity(Gravity.CENTER_VERTICAL);
        draw(canvas,title,16,10,328,28,0);
        draw(canvas,banner(c,false),16,46,328,137,21);
        draw(canvas,banner(c,true),16,193,328,137,21);
        LinearLayout tabs = Journal.switcher(c);
        Journal.segment(tabs,"浏览一遍",true,v -> {});
        Journal.segment(tabs,"认真记忆",false,v -> {});
        draw(canvas,tabs,16,342,328,50,17);
        LinearLayout actions = Ui.row(c);
        actions.setBackground(Ui.panel(c,20));
        Ui.pad(actions,10);
        Ui.weighted(actions,Ui.button(c,"悬浮学习",false,v -> {}));
        actions.addView(new android.widget.Space(c),new LinearLayout.LayoutParams(Ui.dp(c,8),1));
        Ui.weighted(actions,Ui.button(c,"开始学习",true,v -> {}));
        draw(canvas,actions,16,404,328,70,20);
    }

    private void paintSheet(Context c, Bitmap sheet, int first, int end) {
        Throwable[] error = {null};
        runOnMainSync(() -> {
            try {
                Method palette = Ui.class.getDeclaredMethod("palette",boolean.class,String.class,String.class);
                palette.setAccessible(true);
                Canvas canvas = new Canvas(sheet);
                canvas.drawColor(0xff858b92);
                for (int i=first; i<end; i++) {
                    int pair = i-first;
                    int col = (pair%2)*2;
                    if (i==end-1 && col==0) col=1;
                    for (int k=0; k<2; k++) {
                        boolean dark = k==1;
                        String id = Accent.IDS[i];
                        palette.invoke(null,dark,id,CUSTOM);
                        int save = canvas.save();
                        canvas.translate(Ui.dp(c,GUTTER+(col+k)*(WIDTH+GUTTER)),
                                Ui.dp(c,GUTTER+(pair/2)*(HEIGHT+GUTTER)));
                        cell(c,canvas,id,dark);
                        canvas.restoreToCount(save);
                    }
                }
            } catch (Throwable t) { error[0]=t; }
        });
        if (error[0]!=null) throw new AssertionError("Cannot render theme gallery",error[0]);
    }

    @Override public void onStart() {
        Bundle result = new Bundle();
        int code = Activity.RESULT_CANCELED;
        try {
            if (!allowed || !("ranchu".equals(Build.HARDWARE) || "goldfish".equals(Build.HARDWARE)))
                throw new AssertionError("Dedicated emulator only. Supply -e disposable yes");
            Context target = getTargetContext();
            Configuration config = new Configuration(target.getResources().getConfiguration());
            config.densityDpi = 200;
            config.fontScale = 1f;
            config.screenWidthDp = WIDTH;
            Context c = target.createConfigurationContext(config);
            StringBuilder files = new StringBuilder();
            int[] breaks = {0,4,8,Accent.IDS.length};
            try {
                for (int page=1; page<breaks.length; page++) {
                    int first = breaks[page-1], end = breaks[page];
                    int rows = (end-first+1)/2;
                    Bitmap sheet = Bitmap.createBitmap(c.getResources().getDisplayMetrics(),
                            Ui.dp(c,COLUMNS*(WIDTH+GUTTER)+GUTTER),Ui.dp(c,rows*(HEIGHT+GUTTER)+GUTTER),
                            Bitmap.Config.ARGB_8888);
                    try {
                        paintSheet(c,sheet,first,end);
                        File file = new File(target.getFilesDir(),"theme-gallery-"+page+".png");
                        try (FileOutputStream out = new FileOutputStream(file)) {
                            if (!sheet.compress(Bitmap.CompressFormat.PNG,100,out))
                                throw new IOException("Could not encode " + file);
                        }
                        files.append(file).append('\n');
                    } finally { sheet.recycle(); }
                }
            } finally { runOnMainSync(() -> Ui.applyTheme(target)); }
            result.putString("stream",files+"PASS: "+(2*Accent.IDS.length)+" theme pairs of browse and review banners\n");
            code = Activity.RESULT_OK;
        } catch (Throwable e) {
            result.putString("stream","FAIL: "+android.util.Log.getStackTraceString(e));
        }
        finish(code,result);
    }
}
