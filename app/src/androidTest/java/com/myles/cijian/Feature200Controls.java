package com.myles.cijian;

import android.app.Activity;
import android.app.Instrumentation;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Build;
import android.os.Bundle;
import android.os.SystemClock;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.inspector.WindowInspector;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.SeekBar;
import android.widget.TextView;
import java.util.List;
import java.util.Map;
import java.util.function.BooleanSupplier;

/** Run only on a dedicated API 29+ emulator with -e disposable yes. Never save the test group. */
public final class Feature200Controls extends Instrumentation {
    private static final String[] KEYS={"uiLanguage","languagePromptSeen","languagePromptPending",
            "groupMode","deck.policy","width"};
    private MainActivity host;
    private boolean allowed;
    private int checks;

    @Override public void onCreate(Bundle args){
        super.onCreate(args);
        allowed=args!=null&&"yes".equals(args.getString("disposable"));
        start();
    }
    private void check(boolean ok,String message){
        if(!ok)throw new AssertionError(message);
        checks++;
    }
    private void ui(Runnable action){
        Throwable[] failure={null};
        runOnMainSync(()->{try{action.run();}catch(Throwable e){failure[0]=e;}});
        if(failure[0]!=null)throw new AssertionError("Main thread check",failure[0]);
    }
    private void await(String name,BooleanSupplier ready){
        boolean[] done={false};
        long deadline=SystemClock.uptimeMillis()+25000;
        while(SystemClock.uptimeMillis()<deadline){
            ui(()->done[0]=ready.getAsBoolean());
            if(done[0])return;
            SystemClock.sleep(50);
        }
        throw new AssertionError("Timed out waiting for "+name);
    }
    private static <T extends View> T find(View v,Class<T> type,String label){
        if(v.getVisibility()!=View.VISIBLE)return null;
        if(type.isInstance(v)&&(label==null||label.equals(v.getContentDescription())
                ||v instanceof TextView&&label.contentEquals(((TextView)v).getText())))return type.cast(v);
        if(v instanceof ViewGroup){
            ViewGroup group=(ViewGroup)v;
            for(int i=0;i<group.getChildCount();i++){
                T child=find(group.getChildAt(i),type,label);
                if(child!=null)return child;
            }
        }
        return null;
    }
    private View activity(){return host.getWindow().getDecorView();}
    @android.annotation.TargetApi(29)
    private View picker(){
        for(View v:WindowInspector.getGlobalWindowViews())
            if(find(v,EditText.class,"自选组搜索")!=null)return v;
        return null;
    }
    private void slider(SharedPreferences p){
        ui(()->host.goToSettings(2));
        waitForIdleSync();
        ui(()->{
            SeekBar width=find(activity(),SeekBar.class,"窗口宽度");
            check(width!=null,"Missing width control");
            int old=width.getProgress();
            int key=KeyEvent.KEYCODE_DPAD_RIGHT;
            width.dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_DOWN,key));
            width.dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_UP,key));
            check(width.getProgress()>old,"D-pad did not advance slider");
            int expected=220+width.getProgress()*10;
            check(p.getInt("width",-1)==expected,"D-pad changed only the label");
            host.goToSettings(1);
            host.goToSettings(2);
            check(find(activity(),SeekBar.class,"窗口宽度").getProgress()==width.getProgress(),
                    "Width reverted on returning to settings");
        });
    }
    @android.annotation.TargetApi(29)
    private void group(){
        ui(()->host.goToSettings(1));
        waitForIdleSync();
        ui(()->find(activity(),TextView.class,"编辑自选组").performClick());
        await("group results",()->picker()!=null&&find(picker(),CheckBox.class,null)!=null
                &&find(picker(),TextView.class,"下一页")!=null);
        View[] old={null};
        ui(()->{
            View dialog=picker();
            TextView next=find(dialog,TextView.class,"下一页");
            CheckBox stale=find(dialog,CheckBox.class,null);
            boolean original=stale.isChecked();
            old[0]=stale;
            EditText search=find(dialog,EditText.class,"自选组搜索");
            // Both actions finish before the debounce timer gets a chance to run.
            search.setText("あ");
            stale.performClick();
            next.performClick();
            check(stale.isChecked()==original,"Old checkbox did not revert");
            check(find(dialog,TextView.class,"已选 "+new Prefs(host).customWords().size()+" 词")!=null,
                    "Old checkbox changed the selection while searching");
        });
        await("new results",()->picker()!=null&&!old[0].isAttachedToWindow()
                &&find(picker(),CheckBox.class,null)!=null);
        ui(()->{
            View dialog=picker();
            check(page(dialog,1),"Old pager skipped the first 50 search matches");
            find(dialog,TextView.class,"下一页").performClick();
        });
        await("fresh pager",()->picker()!=null&&page(picker(),2));
        ui(()->find(picker(),TextView.class,"取消").performClick());
        await("dismiss",()->picker()==null);
    }
    private static boolean page(View v,int number){
        if(v instanceof TextView&&((TextView)v).getText().toString().contains("词 · 第 "+number+" / "))return true;
        if(v instanceof ViewGroup){
            ViewGroup g=(ViewGroup)v;
            for(int i=0;i<g.getChildCount();i++)if(page(g.getChildAt(i),number))return true;
        }
        return false;
    }
    private void localized(SharedPreferences p){
        List<Word> sample=WordStore.get(host).words("N3","HIGH","","all",false,false,1);
        check(!sample.isEmpty(),"N3 sample missing");
        for(String language:new String[]{"EN","JA","ZH"}){
            ui(()->{
                p.edit().putString("uiLanguage",language).apply();L.init(host);
                // Use fixed records so these checks do not depend on future deck revisions.
                try(android.database.MatrixCursor data=new android.database.MatrixCursor(new String[]{"id","word","reading","meaning","traditional","example","translation","note","pitch","pos","level","favorite","familiar","category","rank"})){
                    data.addRow(new Object[]{"test","はず","はず","应该","","","","筈","⓪","名","N3",0,0,"",1});
                    check(data.moveToFirst(),"Note fixture");
                    Word hazu=new Word(data);
                    android.widget.LinearLayout panel=Ui.column(host);
                    Ui.wordNote(panel,hazu,false,12,false);
                    Ui.wordNote(panel,hazu,false,12,true);
                    check(panel.getChildCount()==0,"A hidden note left text or space in the panel");
                    Ui.wordNote(panel,hazu,true,12,false);
                    Ui.wordNote(panel,hazu,true,12,true);
                    String prefix=language.equals("EN")?"Kanji":language.equals("JA")?"漢字表記":"汉字写法";
                    check(panel.getChildCount()==2&&find(panel,TextView.class,prefix+" · 筈")!=null,
                            "Kanji note missing, duplicated or untranslated in "+language);
                }
                String tier=language.equals("EN")?"High":language.equals("JA")?"高頻度":"高频";
                check(Journal.badge(host,sample.get(0)).getText().toString().startsWith("N3 · "+tier),
                        "Mixed-language frequency badge: "+language);
                for(String[] pair:new String[][]{{"lock screen","锁屏后继续听"},{"backup","备份学习记录"},
                        {"dark mode","外观模式"},{"review","复习时自动朗读"}}){
                    boolean found=false;
                    for(String[] item:SettingIndex.ITEMS)
                        if(item[1].equals(pair[1])&&SettingIndex.matches(item,pair[0]))found=true;
                    check(found,"Missing search alias "+pair[0]);
                }
                host.goToSettings(1);
                check(containsLabel(activity(),SettingIndex.control("每天新接触目标")),"Missing goal anchor "+language);
                host.goToSettings(2);
                check(containsLabel(activity(),SettingIndex.control("贴边")),"Missing edge anchor "+language);
            });
        }
    }
    private static boolean containsLabel(View v,String prefix){
        if(v instanceof TextView&&((TextView)v).getText().toString().startsWith(prefix))return true;
        if(v instanceof ViewGroup){
            ViewGroup g=(ViewGroup)v;
            for(int i=0;i<g.getChildCount();i++)if(containsLabel(g.getChildAt(i),prefix))return true;
        }
        return false;
    }
    private void archivedLibrary(){
        ui(()->find(activity(),TextView.class,"词库").performClick());
        await("library",()->find(activity(),TextView.class,"旧版词条")!=null);
        ui(()->{
            find(activity(),EditText.class,null).setText("はず");
            find(activity(),TextView.class,"旧版词条").performClick();
        });
        await("archive",()->find(activity(),TextView.class,"返回当前词库")!=null);
        ui(()->find(activity(),EditText.class,null).setText("ミス"));
        await("archived meaning",()->containsLabel(activity(),"小姐；选美"));
        ui(()->{
            check(find(activity(),TextView.class,"ミス")!=null,"Missing archived homonym");
            host.onBackPressed();
            check("はず".contentEquals(find(activity(),EditText.class,null).getText()),"Archive overwrote active search");
            find(activity(),TextView.class,"旧版词条").performClick();
            check("ミス".contentEquals(find(activity(),EditText.class,null).getText()),"Lost archived search");
            find(activity(),TextView.class,"返回当前词库").performClick();
            find(activity(),TextView.class,"学习").performClick();
        });
    }
    private void exercise(SharedPreferences p){
        check(p.edit().putString("uiLanguage","ZH").putBoolean("languagePromptSeen",true)
                .putBoolean("languagePromptPending",false).putString("deck.policy","manual")
                .putString("groupMode","CUSTOM").putInt("width",260).commit(),"Failed to prepare preferences");
        host=(MainActivity)startActivitySync(new Intent(getTargetContext(),MainActivity.class)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK|Intent.FLAG_ACTIVITY_CLEAR_TASK));
        await("navigation",()->find(activity(),TextView.class,"词库")!=null);
        archivedLibrary();
        slider(p);
        group();
        localized(p);
    }
    @Override public void onStart(){
        Bundle result=new Bundle();
        int code=Activity.RESULT_CANCELED;
        try{
            check(allowed&&Build.VERSION.SDK_INT>=29&&("ranchu".equals(Build.HARDWARE)||"goldfish".equals(Build.HARDWARE)),
                    "Dedicated API 29+ emulator only. Supply -e disposable yes");
            SharedPreferences p=new Prefs(getTargetContext()).data;
            Map<String,?> saved=p.getAll();
            try{exercise(p);}
            finally{
                if(host!=null){ui(host::finish);waitForIdleSync();}
                SharedPreferences.Editor edit=p.edit();
                for(String key:KEYS){
                    Object value=saved.get(key);
                    if(value instanceof Boolean)edit.putBoolean(key,(Boolean)value);
                    else if(value instanceof Integer)edit.putInt(key,(Integer)value);
                    else if(value instanceof String)edit.putString(key,(String)value);
                    else edit.remove(key);
                }
                check(edit.commit(),"Failed to restore preferences");
                L.init(getTargetContext());
            }
            result.putString("stream","PASS: "+checks+" controls and language checks\n");
            code=Activity.RESULT_OK;
        }catch(Throwable e){result.putString("stream","FAIL: "+android.util.Log.getStackTraceString(e));}
        finish(code,result);
    }
}
