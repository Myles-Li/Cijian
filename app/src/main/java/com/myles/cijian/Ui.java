package com.myles.cijian;

import android.content.Context;
import android.content.res.Configuration;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

final class Ui {
    static int BG,INK,MUTED,GREEN,PALE,SURFACE,ON_GREEN,LINE,SOFT,ACCENT;
    static boolean DARK, MONO;
    static { palette(false); }
    static boolean night(Context c){
        String selected=new Prefs(c).theme();
        return selected.equals("DARK")||selected.equals("AUTO")&&(c.getResources().getConfiguration().uiMode&Configuration.UI_MODE_NIGHT_MASK)==Configuration.UI_MODE_NIGHT_YES;
    }
    static int themeResource(Context c){
        Prefs p=new Prefs(c);int index=Accent.nearest(p.accent(),p.customColor());
        int[] light={R.style.AppThemeGreenLight,R.style.AppThemeBlueLight,R.style.AppThemeTealLight,R.style.AppThemePurpleLight,R.style.AppThemeOrangeLight,R.style.AppThemeRoseLight,R.style.AppThemeBlackLight,R.style.AppThemeGrayLight,R.style.AppThemeIndigoLight,R.style.AppThemeAmberLight,R.style.AppThemeRedLight,R.style.AppThemeYellowLight};
        int[] dark={R.style.AppThemeGreenDark,R.style.AppThemeBlueDark,R.style.AppThemeTealDark,R.style.AppThemePurpleDark,R.style.AppThemeOrangeDark,R.style.AppThemeRoseDark,R.style.AppThemeBlackDark,R.style.AppThemeGrayDark,R.style.AppThemeIndigoDark,R.style.AppThemeAmberDark,R.style.AppThemeRedDark,R.style.AppThemeYellowDark};
        return night(c)?dark[index]:light[index];
    }
    static void applyTheme(Context c){L.init(c);Prefs p=new Prefs(c);palette(night(c),p.accent(),p.customColor());}
    private static void palette(boolean dark){palette(dark,"BLACK","#32715F");}
    private static void palette(boolean dark,String accent,String custom){
        int[] p=Accent.palette(accent,custom,dark);GREEN=p[0];BG=p[1];SURFACE=p[2];PALE=p[3];
        DARK=dark;
        MONO=Accent.monochrome(accent,custom);
        INK=MONO?(dark?0xfff4f4f4:0xff181818):Accent.mix(dark?0xfff4f6f8:0xff151c23,GREEN,.12);
        ON_GREEN=dark?(MONO?0xff151515:0xff15202b):0xffffffff;
        MUTED=legible(Accent.mix(INK,SURFACE,dark?.34:.36));
        LINE=Accent.mix(SURFACE,INK,dark?.14:.10);
        SOFT=Accent.mix(SURFACE,PALE,.51);
        ACCENT=legible(GREEN);
    }
    static int brandIcon(){return MONO?R.drawable.ic_word_neutral:R.drawable.ic_launcher;}
    static int sky(){
        return MONO?(DARK?0xff282828:0xffeeeeee):Accent.mix(SURFACE,PALE,DARK?.42:.68);
    }

    // Text drawn on tinted cards must remain readable, even for a user-supplied accent.
    private static int legible(int color){
        for(int i=0;i<16;i++){
            int candidate=Accent.mix(color,INK,i/16d);
            if(Accent.contrast(candidate,BG)>=4.5&&Accent.contrast(candidate,SURFACE)>=4.5&&
                    Accent.contrast(candidate,PALE)>=4.5&&
                    Accent.contrast(candidate,sky())>=4.5)return candidate;
        }
        return INK;
    }
    static GradientDrawable panel(Context c,int radiusDp){
        GradientDrawable surface=shape(SURFACE,radiusDp,c);
        surface.setStroke(Math.max(dp(c,.6f),1),LINE);
        return surface;
    }
    static void feedback(View v,int radius){
        Context c=v.getContext();
        v.setForeground(new android.graphics.drawable.RippleDrawable(
                android.content.res.ColorStateList.valueOf((INK&0xffffff)|0x23000000),
                null,shape(Color.WHITE,radius,c)));
        v.setFocusable(true);
    }

    static void tint(View v){
        android.content.res.ColorStateList color=android.content.res.ColorStateList.valueOf(GREEN);
        if(v instanceof android.widget.CompoundButton)((android.widget.CompoundButton)v).setButtonTintList(color);
        if(v instanceof android.widget.Switch){
            android.widget.Switch sw=(android.widget.Switch)v;
            int[][] states={{android.R.attr.state_checked},{}};
            sw.setThumbTintList(new android.content.res.ColorStateList(states,new int[]{ACCENT,MUTED}));
            sw.setTrackTintList(new android.content.res.ColorStateList(states,new int[]{Accent.mix(ACCENT,SURFACE,.64),LINE}));
        }
        if(v instanceof android.widget.ProgressBar){
            ((android.widget.ProgressBar)v).setProgressTintList(android.content.res.ColorStateList.valueOf(ACCENT));
            if(v instanceof android.widget.SeekBar)((android.widget.SeekBar)v).setThumbTintList(android.content.res.ColorStateList.valueOf(ACCENT));
        }
        if(v instanceof android.widget.EditText){
            android.widget.EditText input=(android.widget.EditText)v;input.setTextColor(INK);input.setHintTextColor(MUTED);input.setHighlightColor(PALE);
            if(input.getBackground() instanceof GradientDrawable)input.setBackgroundTintList(null);else input.setBackgroundTintList(color);
        }
        if(v instanceof android.view.ViewGroup){android.view.ViewGroup g=(android.view.ViewGroup)v;for(int i=0;i<g.getChildCount();i++)tint(g.getChildAt(i));}
    }
    static void dialogWindow(android.app.AlertDialog dialog,Context c){
        android.view.Window window=dialog.getWindow();if(window==null)return;
        window.setBackgroundDrawable(shape(SURFACE,24,c));
        window.setLayout(Math.min(dp(c,480),c.getResources().getDisplayMetrics().widthPixels-dp(c,32)),android.view.ViewGroup.LayoutParams.WRAP_CONTENT);
    }
    static String version(Context c){try{return c.getPackageManager().getPackageInfo(c.getPackageName(),0).versionName;}catch(android.content.pm.PackageManager.NameNotFoundException ignored){return L.t("未知版本");}}
    static int dp(Context c,float n){return Math.round(c.getResources().getDisplayMetrics().density*n);}
    static GradientDrawable shape(int color,float radius,Context c){GradientDrawable d=new GradientDrawable();d.setColor(color);d.setCornerRadius(dp(c,radius));return d;}
    static TextView text(Context c,String value,float size,int color){TextView t=new TextView(c);t.setText(value);t.setTextSize(size);t.setTextColor(color);t.setIncludeFontPadding(false);return t;}
    static TextView prose(Context c,String value,float size,int color){TextView t=text(c,value,size,color);t.setLineSpacing(dp(c,4),1.05f);return t;}
    static TextView heading(Context c,String value,float size,int color){TextView t=text(c,value,size,color);t.setTypeface(Typeface.create("sans-serif",Typeface.BOLD));t.setLineSpacing(dp(c,2),1);return t;}
    static TextView bold(Context c,String value,float size,int color){TextView t=text(c,value,size,color);t.setTypeface(Typeface.create("sans-serif-medium",Typeface.NORMAL));return t;}
    static TextView button(Context c,String value,boolean primary,View.OnClickListener click){
        TextView t=bold(c,value,14,primary?ON_GREEN:GREEN);t.setGravity(Gravity.CENTER);t.setPadding(dp(c,12),dp(c,10),dp(c,12),dp(c,10));
        t.setBackground(shape(primary?GREEN:PALE,15,c));
        t.setMinHeight(dp(c,48));t.setOnClickListener(click);feedback(t,15);return t;
    }
    // 例句操作使用内容宽度，保持44dp触控高度。 / Content-width example action retains a 44dp touch target.
    static TextView exampleAction(Context c,java.util.function.BooleanSupplier speaking,View.OnClickListener click){
        TextView t=button(c,"",false,click);t.setTextSize(12);t.setMinHeight(dp(c,44));t.setPadding(dp(c,12),dp(c,6),dp(c,12),dp(c,6));t.setBackground(shape(PALE,10,c));t.setLayoutParams(new LinearLayout.LayoutParams(-2,-2));exampleActionState(t,speaking.getAsBoolean());
        // 仅已挂载按钮轮询状态；不触发语音回调或重建卡片。 / Poll only attached actions, without speech callbacks or card rebuilds.
        Runnable[] pulse={null};pulse[0]=()->{if(t.isAttachedToWindow()){exampleActionState(t,speaking.getAsBoolean());t.postDelayed(pulse[0],250);}};
        t.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener(){public void onViewAttachedToWindow(View v){t.post(pulse[0]);}public void onViewDetachedFromWindow(View v){t.removeCallbacks(pulse[0]);}});return t;
    }
    static void exampleActionState(TextView view,boolean speaking){if(view==null)return;String label=L.t(speaking?"停止朗读":"朗读例句");String text=(speaking?"■  ":"▷  ")+label;if(!text.contentEquals(view.getText()))view.setText(text);view.setContentDescription(label);}
    static LinearLayout column(Context c){LinearLayout l=new LinearLayout(c);l.setOrientation(LinearLayout.VERTICAL);return l;}
    static LinearLayout row(Context c){LinearLayout l=new LinearLayout(c);l.setOrientation(LinearLayout.HORIZONTAL);l.setGravity(Gravity.CENTER_VERTICAL);return l;}
    // 并排操作保留4dp空隙，原有权重平分剩余宽度。 / Keep a 4dp gap between actions and share the remaining width.
    static LinearLayout actionRow(Context c){LinearLayout row=row(c);GradientDrawable divider=new GradientDrawable();divider.setColor(Color.TRANSPARENT);divider.setSize(dp(c,4),1);row.setDividerDrawable(divider);row.setShowDividers(LinearLayout.SHOW_DIVIDER_MIDDLE);return row;}
    static void gap(LinearLayout l,int dp){View v=new View(l.getContext());l.addView(v,new LinearLayout.LayoutParams(1,Ui.dp(l.getContext(),dp)));}
    static void weighted(LinearLayout l,View v){l.addView(v,new LinearLayout.LayoutParams(0,LinearLayout.LayoutParams.WRAP_CONTENT,1));}
    // 输入框随文字增高，最小高度保留触摸区域。 / Grow inputs with their text while retaining a minimum touch area.
    static android.widget.LinearLayout.LayoutParams inputSize(android.widget.EditText input,int minimumDp){input.setMinHeight(dp(input.getContext(),minimumDp));return new android.widget.LinearLayout.LayoutParams(-1,-2);}
    static void pad(View v,int n){int d=dp(v.getContext(),n);v.setPadding(d,d,d,d);}
    // Keep short forms near the word. Long usage notes follow the example.
    static void wordNote(LinearLayout parent,Word w,boolean revealed,float size,boolean afterExample) {
        if(w.note==null || (w.note.length()>16)!=afterExample)return;
        String label;
        switch(WordNote.classify(w.word,w.reading,w.note,revealed)) {
            case KANJI: label=L.t("汉字写法 · ");break;
            case SPELLING: label=L.t("其他写法 · ");break;
            case READING: label=L.t("其他读音 · ");break;
            case SHORT_FORM: label=L.t("简称 · ");break;
            case NOTE: label=L.t("词库备注 · ");break;
            default:return;
        }
        gap(parent,8);
        TextView line=prose(parent.getContext(),"",size,MUTED);
        android.text.SpannableString localized=new android.text.SpannableString(label+w.note.trim());
        localized.setSpan(new android.text.style.LocaleSpan(java.util.Locale.JAPAN),label.length(),localized.length(),android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        line.setText(localized);
        parent.addView(line);
    }
    static String badge(Word w){return w.level+("NONE".equals(w.frequency)?"":" · "+L.t(Frequency.label(w.frequency)));}
    static String reading(Word w){return Pronunciation.origin(w.reading)?L.t("词源：")+w.reading:w.reading;}
    static String meaning(Word w,Prefs p){return p.traditional()&&!w.traditional.isEmpty()?w.traditional:w.meaning;}
    static String grammar(Word w){return w.pos.isEmpty()?L.t("词性未标注"):w.pos;}
}
