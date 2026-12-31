package com.myles.cijian;

import android.content.Context;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.util.Locale;

/** Shared page rhythm and type hierarchy for reading, recall and recognition practice. */
final class StudyLayout {
    private StudyLayout() {}

    static int inset(Context c) {
        int width=c.getResources().getConfiguration().screenWidthDp;
        return Ui.dp(c,Math.max(width<370?14:20,(width-620)/2));
    }

    static LinearLayout bar(Context c, boolean footer) {
        int side=inset(c);
        int vertical=Ui.dp(c,c.getResources().getConfiguration().screenHeightDp<460?4:10);
        LinearLayout row=Ui.actionRow(c);
        row.setPadding(side,vertical,side,vertical);
        if(footer) row.setBackgroundColor(Ui.SURFACE);
        row.setBaselineAligned(false);
        return row;
    }

    static TextView quiet(Context c,String label,View.OnClickListener click) {
        TextView t=Ui.button(c,label,false,click);
        t.setTextSize(14);
        t.setMinHeight(Ui.dp(c,44));
        t.setMinWidth(Ui.dp(c,44));
        t.setPadding(Ui.dp(c,5),Ui.dp(c,6),Ui.dp(c,5),Ui.dp(c,6));
        t.setBackground(Ui.shape(0,12,c));
        t.setTextColor(Ui.INK);
        return t;
    }

    static TextView typeControl(Context c,View.OnClickListener click) {
        TextView font=quiet(c,"Aa",click);
        font.setTextSize(16);
        font.setBackground(Ui.panel(c,14));
        font.setContentDescription(L.t("App 内学习字号"));
        return font;
    }

    static TextView iconButton(Context c,String label,String icon,boolean active,View.OnClickListener click) {
        TextView button=Ui.button(c,label,false,click);
        button.setBackground(active?Ui.shape(Ui.PALE,14,c):Ui.panel(c,14));
        button.setTextColor(active?Ui.ACCENT:Ui.INK);
        button.setTextSize(13);
        button.setPadding(Ui.dp(c,12),Ui.dp(c,8),Ui.dp(c,12),Ui.dp(c,8));
        button.setMinHeight(Ui.dp(c,46));
        if(icon!=null)Glyph.left(button,icon,18,Ui.ACCENT,6);
        return button;
    }

    static LinearLayout sheet(Context c) {
        LinearLayout card=Ui.column(c);
        card.setBackground(Ui.panel(c,22));
        Ui.pad(card,c.getResources().getConfiguration().screenWidthDp<370?16:20);
        return card;
    }

    static TextView caption(Context c,String value,String icon) {
        TextView tag=Ui.bold(c,value,12,Ui.MUTED);
        tag.setGravity(Gravity.CENTER_VERTICAL);
        tag.setLineSpacing(Ui.dp(c,3),1f);
        Glyph.left(tag,icon,16,Ui.ACCENT,7);
        return tag;
    }

    static void rule(LinearLayout parent,int before,int after) {
        Context c=parent.getContext();
        Ui.gap(parent,before);
        View rule=new View(c);
        rule.setBackgroundColor(Ui.LINE);
        parent.addView(rule,new LinearLayout.LayoutParams(-1,Math.max(1,Ui.dp(c,.65f))));
        Ui.gap(parent,after);
    }

    static TextView head(Context c,String word,float size,boolean japanese) {
        TextView title=Ui.heading(c,word,size,Ui.INK);
        if(japanese) title.setTextLocale(Locale.JAPANESE);
        title.setLineSpacing(Ui.dp(c,4),1.03f);
        return title;
    }

    static LinearLayout example(Context c,Word w,float size,float translation,boolean compact) {
        LinearLayout block=Ui.column(c);
        block.setBackground(Ui.shape(Ui.SOFT,compact?10:14,c));
        Ui.pad(block,compact?10:14);
        TextView original=Ui.prose(c,w.example,size,Ui.INK);
        original.setTextLocale(Locale.JAPANESE);
        block.addView(original);
        if(!w.exampleMeaning.isEmpty()){
            Ui.gap(block,compact?4:7);
            block.addView(Ui.prose(c,w.exampleMeaning,translation,Ui.MUTED));
        }
        return block;
    }

    /** The marker is decorative. The textual position always stays visible above it. */
    static void position(LinearLayout parent,int current,int count) {
        if(count<1)return;
        Context c=parent.getContext();
        int height=Ui.dp(c,3);
        LinearLayout track=Ui.row(c);
        track.setBackground(Ui.shape(Ui.LINE,2,c));
        View fill=new View(c);
        fill.setBackground(Ui.shape(Ui.ACCENT,2,c));
        track.setWeightSum(count);
        track.addView(fill,new LinearLayout.LayoutParams(0,-1,Math.min(current,count)));
        Ui.gap(parent,12);
        parent.addView(track,new LinearLayout.LayoutParams(-1,height));
    }
}
