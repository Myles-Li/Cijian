package com.myles.cijian;

import android.content.Context;
import android.graphics.*;
import android.graphics.drawable.*;
import android.text.*;
import android.text.style.ImageSpan;
import android.view.*;
import android.widget.*;

/** Shared controls for the four main destinations. */
final class Journal {
    private Journal(){}
    static int gutter(Context c){
        int w=c.getResources().getConfiguration().screenWidthDp;
        return Ui.dp(c,Math.max(w<380?16:20,(w-640)/2));
    }
    // On Android 8 and 9 keep TextView’s native high-quality line breaking.
    static void balance(TextView label){
        if(android.os.Build.VERSION.SDK_INT>=29){
            label.setBreakStrategy(android.graphics.text.LineBreaker.BREAK_STRATEGY_BALANCED);
        }
    }
    static boolean narrow(Context c){
        return c.getResources().getConfiguration().screenWidthDp / Math.max(1f,c.getResources().getConfiguration().fontScale)<333;
    }
    /** Only shorten a label if the longest word would otherwise be broken mid-word. */
    static void fitWords(TextView t,int width){
        if(width<=0)return;
        float longest=0;
        for(String part:t.getText().toString().split(" +")){
            longest=Math.max(longest,t.getPaint().measureText(part));
        }
        if(longest>width)t.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX,
                Math.max(Ui.dp(t.getContext(),11),t.getTextSize()*(width-1)/longest));
    }

    static void rule(LinearLayout parent,int vertical,int start){
        Context c=parent.getContext();
        View line=new View(c);line.setBackgroundColor(Ui.LINE);
        LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(-1,Math.max(1,Ui.dp(c,.6f)));
        p.setMargins(Ui.dp(c,start),Ui.dp(c,vertical),0,Ui.dp(c,vertical));
        parent.addView(line,p);
    }
    static void brand(LinearLayout row){
        Context c=row.getContext();
        ImageView logo=new ImageView(c);logo.setImageResource(Ui.brandIcon());
        logo.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        row.addView(logo,new LinearLayout.LayoutParams(Ui.dp(c,34),Ui.dp(c,34)));
        TextView title=Ui.heading(c,L.t("词间"),21,Ui.INK);
        title.setLetterSpacing(.035f);
        LinearLayout stack=Ui.column(c);stack.setPadding(Ui.dp(c,10),0,0,0);
        stack.addView(title);
        stack.addView(Ui.text(c,L.t("今天，学一点日语。"),11,Ui.MUTED));
        Ui.weighted(row,stack);
    }
    static View iconButton(Context c,String name,String label,View.OnClickListener click){
        ImageView image=Glyph.view(c,name,21,Ui.INK);
        int size=Ui.dp(c,44);
        image.setLayoutParams(new LinearLayout.LayoutParams(size,size));
        image.setScaleType(ImageView.ScaleType.CENTER);
        image.setContentDescription(label);image.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_YES);
        image.setTooltipText(label);image.setOnClickListener(click);Ui.feedback(image,22);
        return image;
    }

    static TextView destination(Context c,String name,String label,boolean selected,View.OnClickListener click){
        int color=selected?Ui.ACCENT:Ui.MUTED;
        boolean shortScreen=c.getResources().getConfiguration().screenHeightDp<470;
        TextView tab=Ui.bold(c,label,12,color);tab.setGravity(Gravity.CENTER);
        tab.setMinHeight(Ui.dp(c,shortScreen?44:52));tab.setSelected(selected);
        if(!shortScreen){
            Drawable icon=Glyph.of(c,name,22,color);
            tab.setCompoundDrawables(null,icon,null,null);tab.setCompoundDrawablePadding(Ui.dp(c,4));
        }
        if(selected){
            tab.setTypeface(Typeface.DEFAULT_BOLD);
            tab.setBackground(Ui.shape(Accent.mix(Ui.SURFACE,Ui.ACCENT,Ui.DARK?.13:.10),17,c));
        }
        int slot=(Ui.dp(c,c.getResources().getConfiguration().screenWidthDp)-2*gutter(c))/4;
        fitWords(tab,slot-Ui.dp(c,10));
        tab.setOnClickListener(click);Ui.feedback(tab,17);
        return tab;
    }
    static LinearLayout switcher(Context c){
        LinearLayout row=Ui.row(c);row.setBackground(Ui.shape(Ui.PALE,17,c));
        Ui.pad(row,4);row.setBaselineAligned(false);
        return row;
    }
    static void segment(LinearLayout row,String text,boolean active,View.OnClickListener click){
        Context c=row.getContext();
        TextView item=Ui.bold(c,text,14,active?Ui.ACCENT:Ui.MUTED);
        if(active){
            item.setTypeface(Typeface.DEFAULT_BOLD);item.setBackground(Ui.shape(Ui.SURFACE,13,c));
            item.setElevation(Ui.dp(c,1));
        }
        item.setPadding(Ui.dp(c,3),Ui.dp(c,7),Ui.dp(c,3),Ui.dp(c,7));
        item.setGravity(Gravity.CENTER);item.setMinHeight(Ui.dp(c,42));item.setSelected(active);
        balance(item);
        item.setOnClickListener(click);Ui.feedback(item,13);
        row.addView(item,new LinearLayout.LayoutParams(0,-1,1));
    }

    static void numberField(EditText input){
        Context c=input.getContext();
        input.setBackground(Ui.panel(c,14));input.setTextColor(Ui.INK);input.setHintTextColor(Ui.MUTED);
        input.setPadding(Ui.dp(c,14),Ui.dp(c,9),Ui.dp(c,14),Ui.dp(c,9));
        input.setGravity(Gravity.CENTER_VERTICAL|Gravity.START);
    }
    static void field(EditText input){
        Context c=input.getContext();
        input.setBackground(Ui.panel(c,16));
        input.setSingleLine(true);input.setTextSize(14);
        input.setPadding(Ui.dp(c,14),Ui.dp(c,10),Ui.dp(c,12),Ui.dp(c,10));
        input.setMinHeight(Ui.dp(c,50));input.setGravity(Gravity.CENTER_VERTICAL);
        Glyph.left(input,"search",19,Ui.MUTED,10);
        input.setImeOptions(android.view.inputmethod.EditorInfo.IME_ACTION_SEARCH);
    }
    static void headline(LinearLayout parent,String title,View trailing){
        Context c=parent.getContext();
        LinearLayout row=Ui.row(c);
        TextView name=Ui.heading(c,title,26,Ui.INK);
        if(android.os.Build.VERSION.SDK_INT>=28)name.setAccessibilityHeading(true);
        Ui.weighted(row,name);
        row.setMinimumHeight(Ui.dp(c,46));parent.addView(row);
        if(trailing!=null){
            if(narrow(c)&&trailing instanceof TextView)parent.addView(trailing,new LinearLayout.LayoutParams(-2,-2));
            else row.addView(trailing);
        }
        Ui.gap(parent,14);
    }
    static void tag(TextView t,int ink,int bg){
        Context c=t.getContext();
        t.setPadding(Ui.dp(c,9),Ui.dp(c,4),Ui.dp(c,9),Ui.dp(c,4));
        t.setGravity(Gravity.CENTER);t.setTextColor(ink);t.setBackground(Ui.shape(bg,9,c));
    }
    static TextView badge(Context c,Word word){
        int level=word.level.length()==2?word.level.charAt(1)-'1':-1;
        int tone=tone(level>=0&&level<5?level:0);
        TextView badge=Ui.bold(c,Ui.badge(word)+(word.favorite?" ★":""),11,tone);
        tag(badge,tone,Accent.mix(Ui.SURFACE,tone,Ui.DARK?.12:.085));return badge;
    }
    static int tone(int i){
        if(Ui.MONO)return Ui.INK;
        final int[] colors=Ui.DARK?new int[]{0xffe4b9fe,0xffffb4a2,0xffa8c5ff,0xfff5cf88,0xff91d7bf}:
                new int[]{0xff784796,0xffab483b,0xff395f9b,0xff8d5918,0xff146e58};
        return colors[i%colors.length];
    }
    // Keep the original labels available to Switch Access and to the translation catalog.
    static void endArrow(TextView row,String value,boolean open){
        int pos=value.length()-1;
        SpannableString clean=new SpannableString(value);
        if(pos>=0&&"›⌄".indexOf(value.charAt(pos))>=0){
            clean.setSpan(new ImageSpan(Glyph.of(row.getContext(),"dot",1,Color.TRANSPARENT)),pos,pos+1,Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        }
        row.setText(clean);
        row.setCompoundDrawablesRelative(row.getCompoundDrawablesRelative()[0],null,
                Glyph.of(row.getContext(),open?"down":"chevron",17,Ui.MUTED),null);
    }
    static void action(TextView t,String name,boolean primary){
        Context c=t.getContext();
        t.setMinHeight(Ui.dp(c,54));t.setTextSize(16);t.setTypeface(Typeface.DEFAULT_BOLD);
        t.setBackground(Ui.shape(primary?Ui.GREEN:Ui.PALE,18,c));
        t.setPadding(Ui.dp(c,16),Ui.dp(c,11),Ui.dp(c,16),Ui.dp(c,11));
        t.setGravity(Gravity.CENTER_VERTICAL|Gravity.START);
        Glyph.left(t,name,21,t.getCurrentTextColor(),12);
        if(!primary||!t.getText().toString().endsWith("↗")){
            t.setCompoundDrawablesRelative(t.getCompoundDrawablesRelative()[0],null,
                    Glyph.of(c,"arrow",18,t.getCurrentTextColor()),null);
        }else{
            // The transfer icon already conveys the direction. Keep the localized label as one text node.
            SpannableString s=new SpannableString(t.getText());
            s.setSpan(new ImageSpan(Glyph.of(c,"dot",1,Color.TRANSPARENT)),s.length()-1,s.length(),Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            t.setText(s);
            t.setCompoundDrawablesRelative(t.getCompoundDrawablesRelative()[0],null,Glyph.of(c,"arrow",18,t.getCurrentTextColor()),null);
        }
        Ui.feedback(t,18);
    }
    static void stat(LinearLayout row,TextView value,String label,String icon,int ink){
        Context c=row.getContext();
        LinearLayout item=Ui.column(c);item.setGravity(Gravity.CENTER);
        value.setGravity(Gravity.CENTER);value.setTypeface(Typeface.DEFAULT_BOLD);
        if(!narrow(c))Glyph.left(value,icon,16,ink,5);
        value.setFontFeatureSettings("tnum");
        item.addView(value,new LinearLayout.LayoutParams(-2,-2));
        TextView name=Ui.text(c,label,11,Ui.MUTED);name.setGravity(Gravity.CENTER);
        balance(name);
        fitWords(name,(Ui.dp(c,c.getResources().getConfiguration().screenWidthDp)-2*gutter(c))/3-Ui.dp(c,4));
        Ui.gap(item,4);item.addView(name);
        if(row.getChildCount()>0){
            View bar=new View(c);bar.setBackgroundColor(Ui.LINE);
            row.addView(bar,new LinearLayout.LayoutParams(Math.max(1,Ui.dp(c,.65f)),Ui.dp(c,25)));
        }
        Ui.weighted(row,item);
    }
}
