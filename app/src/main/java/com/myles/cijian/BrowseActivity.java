package com.myles.cijian;

import android.app.Activity;
import android.content.*;
import android.os.*;
import android.provider.Settings;
import android.view.*;
import android.widget.*;
import java.util.*;

/** 连续浏览共享范围和队列，标记时保留已绘制内容。 / Browsing shares scope and queue; marking retains the rendered content. */
public final class BrowseActivity extends Activity {
    private Prefs prefs;private WordStore store;private Speech speech;private LinearLayout root;private TextView status,timer,exampleAction,audioSettings;private ProgressBar progress;
    private List<Word> words=new ArrayList<>();private final Map<String,Integer> positions=new HashMap<>();private ShuffleDeck deck;private StudySession session;
    private String base="",pending="";private int index;private volatile int request;private boolean alive=true,foreground,touchingSurface,paused=true,revealed,busy,pendingOverlay,loadPending,returningFromAudioSettings;private long due;
    private final Handler handler=new Handler(Looper.getMainLooper());private final MarkHistory<Mark> history=new MarkHistory<>();
    private static final class Mark {Word word;boolean familiar,old;String base,scope,queue;boolean shuffled;}
    private final Runnable relinquish=()->{paused=true;if(speech!=null)speech.stop();finish();};
    private final Runnable tick=new Runnable(){public void run(){if(!alive)return;updateClock();if(canCycle()&&SystemClock.elapsedRealtime()>=due)flip(1,false);handler.postDelayed(this,canCycle()?Math.max(16L,Math.min(200L,due-SystemClock.elapsedRealtime())):200L);}};
    @Override protected void attachBaseContext(android.content.Context base){super.attachBaseContext(L.context(base));}
    @Override public void onCreate(Bundle state){
        setTheme(Ui.themeResource(this));Ui.applyTheme(this);super.onCreate(state);FloatService.stopForRestore();StudySurface.claim(relinquish);prefs=new Prefs(this);speech=new Speech(this);
        speech.setOnUnavailable(()->toast(L.t("没有可用日语声音，请到设置 → 发音检测。")));
        // Audio focus is released between words. Unplugging during that gap must still pause playback.
        speech.setPlaybackExpected(()->alive&&foreground&&!paused&&prefs.autoSpeak());
        speech.setOnInterrupted(reason->{paused=true;pending="";toast(reason);show();});
        speech.setOnChanged(()->{updateAudioStatus();Ui.exampleActionState(exampleAction,speech.isSpeakingExample());if(foreground&&!paused&&!pending.isEmpty()&&speech.isReady()&&current()!=null&&pending.equals(current().id)){pending="";speech.speakWord(current(),true);}updateClock();});
        root=new SwipeCardLayout(this,new SwipeCardLayout.Listener(){public void touching(boolean value){touchingSurface=value;}public void flip(int direction){if(alive&&foreground&&!busy)BrowseActivity.this.flip(direction,true);}});root.setBackgroundColor(Ui.BG);root.setOnApplyWindowInsetsListener((v,i)->{v.setPadding(i.getSystemWindowInsetLeft(),i.getSystemWindowInsetTop(),i.getSystemWindowInsetRight(),i.getSystemWindowInsetBottom());return i;});setContentView(root);root.requestApplyInsets();setVolumeControlStream(android.media.AudioManager.STREAM_MUSIC);
        load(null,false);handler.post(tick);
    }
    private void toast(String text){if(alive)Toast.makeText(this,text,Toast.LENGTH_LONG).show();}
    private Word current(){return words.isEmpty()?null:words.get(Math.min(index,words.size()-1));}
    private boolean canCycle(){return foreground&&!paused&&!touchingSurface&&!busy&&!words.isEmpty()&&!speech.isSpeakingSequence()&&!(prefs.autoSpeak()&&speech.isInitializing());}
    private void updateClock(){if(timer==null)return;String label=busy?L.t("正在保存…"):speech.isSpeakingSequence()?L.t("朗读中"):paused?L.t("已暂停"):L.t("下个词 · ")+Interval.format(Math.max(0,due-SystemClock.elapsedRealtime()))+L.t(" 秒");timer.setText(label);if(progress!=null)progress.setProgress(paused||busy||speech.isSpeakingSequence()?0:(int)Math.max(0,Math.min(1000,1000*(prefs.intervalMillis()-Math.max(0,due-SystemClock.elapsedRealtime()))/prefs.intervalMillis())));}
    private void load(String preferred,boolean changedByMark){
        int mine=++request;busy=true;loadPending=true;speech.stop();pending="";String old=current()==null?"":current().id;
        if(session==null){root.removeAllViews();root.addView(Ui.prose(this,L.t("正在准备连续浏览…"),16,Ui.GREEN));}
        handler.postDelayed(()->{if(alive&&loadPending&&mine==request){request++;busy=false;loadPending=false;paused=true;showError(L.t("加载时间较长，请重试；学习记录保留。"));}},12000);
        Async.IO.execute(()->{try{if(!alive||mine!=request)return;store=WordStore.get(this);StudySession loaded=StudySession.load(store,prefs);String b=loaded.base;Map<String,String> candidates=new LinkedHashMap<>();for(Word w:loaded.words)candidates.put(w.id,w.word+"\u001f"+w.reading);
            ShuffleDeck saved=loaded.shuffle?new ShuffleDeck(candidates,ScopeMemory.position(prefs,b,loaded.scope,true,"queue"),loaded.scope):null;
            String selected=preferred!=null&&candidates.containsKey(preferred)?preferred:saved==null?ScopeMemory.position(prefs,b,loaded.scope,false,"id"):saved.current();
            handler.post(()->{if(!alive||mine!=request)return;loadPending=false;session=loaded;base=b;words=loaded.words;deck=saved;positions.clear();index=0;for(int i=0;i<words.size();i++)positions.put(words.get(i).id,i);if(positions.containsKey(selected))index=positions.get(selected);busy=false;revealed=!prefs.conceal();reset();show();encounter(false);if(changedByMark&&foreground&&current()!=null&&!current().id.equals(old)&&prefs.speakOnFlip())speech.speakWord(current(),true);});
        }catch(Exception e){handler.post(()->{if(alive&&mine==request){busy=false;loadPending=false;paused=true;showError(L.t("加载失败，请重试；现有记录保留。"));}});}});
    }
    private void showError(String message){root.removeAllViews();Ui.pad(root,20);root.addView(Ui.prose(this,message,16,Ui.INK));root.addView(Ui.button(this,L.t("重试加载"),true,v->load(null,false)));root.addView(Ui.button(this,L.t("‹ 返回"),false,v->finish()));}
    private void reset(){due=SystemClock.elapsedRealtime()+prefs.intervalMillis();}
    private void encounter(boolean automatic){Word w=current();if(w==null)return;ScopeMemory.record(prefs,base,session.scope,w.id,deck);if(foreground)Async.IO.execute(()->store.seen(w));if(automatic&&prefs.autoSpeak()&&!paused){if(speech.isReady())speech.speakWord(w,true);else if(speech.isInitializing())pending=w.id;}}
    private void flip(int amount,boolean manual){
        if(busy||words.isEmpty())return;speech.stop();pending="";if(deck!=null){String next=amount<0?deck.previous():deck.next();if(positions.containsKey(next))index=positions.get(next);}else index=(index+amount+words.size())%words.size();revealed=!prefs.conceal();reset();show();encounter(!manual);if(manual&&foreground&&prefs.speakOnFlip())speech.speakWord(current(),true);
    }
    private void mark(boolean familiar){
        if(busy||current()==null)return;Word w=current();boolean old=familiar?w.familiar:w.favorite;Mark item=new Mark();item.word=w;item.familiar=familiar;item.old=old;item.base=base;item.scope=session.scope;item.shuffled=deck!=null;item.queue=deck==null?"":deck.save();busy=true;
        Async.IO.execute(()->{try{if(familiar)store.familiar(w,!old);else store.favorite(w,!old);handler.post(()->{if(!alive)return;busy=false;history.push(item,SystemClock.elapsedRealtime());scheduleHistory();
            // 不改变当前词的收藏／熟悉操作不打断语音和倒计时。 / Marks that retain the current word never restart audio or the timer.
            boolean removes=familiar?(!old&&prefs.effectiveHideFamiliar()||old&&prefs.studyMode().equals("familiar")):old&&prefs.studyMode().equals("favorites");
            if(removes){String next=words.size()>1?(deck==null?words.get((index+1)%words.size()).id:deck.next()):null;if(deck!=null&&next!=null)ScopeMemory.record(prefs,base,session.scope,next,deck);load(next,true);}else if(familiar&&!old)flip(1,true);else show();
        });}catch(Exception e){handler.post(()->{busy=false;toast(L.t("标记保存失败，请重试；原记录保留。"));});}});
    }
    private void scheduleHistory(){handler.postDelayed(()->{if(alive&&!busy){if(history.peek(SystemClock.elapsedRealtime())==null)show();}},8100);}
    private void undo(){if(busy)return;Mark item=history.pop(SystemClock.elapsedRealtime());if(item==null){show();return;}busy=true;speech.stop();pending="";
        Async.IO.execute(()->{try{if(item.familiar)store.familiar(item.word,item.old);else store.favorite(item.word,item.old);handler.post(()->{if(!alive)return;busy=false;boolean same=base.equals(item.base)&&session.scope.equals(item.scope)&&item.shuffled==(deck!=null);if(same)ScopeMemory.save(prefs,base,session.scope,item.shuffled,item.word.id,item.queue);scheduleHistory();load(same?item.word.id:null,false);});}catch(Exception e){handler.post(()->{busy=false;history.push(item,SystemClock.elapsedRealtime());toast(L.t("撤销失败，请重试。"));show();});}});
    }
    private void show(){
        if(!alive||session==null)return;
        root.removeAllViews();
        int side=StudyLayout.inset(this);
        LinearLayout top=StudyLayout.bar(this,false);
        TextView back=StudyLayout.quiet(this,L.t("‹ 返回"),v->finish());
        back.setGravity(Gravity.START|Gravity.CENTER_VERTICAL);
        Ui.weighted(top,back);
        TextView transfer=StudyLayout.quiet(this,L.t("转到悬浮窗"),v->toOverlay());
        transfer.setTextSize(13);transfer.setTextColor(Ui.ACCENT);
        transfer.setGravity(Gravity.START|Gravity.CENTER_VERTICAL);
        Glyph.left(transfer,"float",17,Ui.ACCENT,6);
        top.addView(transfer,new LinearLayout.LayoutParams(0,-2,1.9f));
        top.addView(StudyLayout.typeControl(this,v->{
            paused=true;pending="";speech.stop();reset();show();FontPicker.showApp(this,prefs,this::show);
        }));
        root.addView(top);
        LinearLayout clock=Ui.row(this);
        clock.setPadding(side,0,side,Ui.dp(this,7));
        timer=StudyLayout.caption(this,"","clock");
        Ui.weighted(clock,timer);
        if(history.peek(SystemClock.elapsedRealtime())!=null){
            TextView undo=StudyLayout.quiet(this,L.t("撤销上次标记"),v->undo());
            undo.setTextColor(Ui.ACCENT);undo.setTextSize(12);
            undo.setMaxWidth(Ui.dp(this,160));
            clock.addView(undo);
        }
        root.addView(clock);
        progress=new ProgressBar(this,null,android.R.attr.progressBarStyleHorizontal);
        progress.setMax(1000);
        progress.setProgressBackgroundTintList(android.content.res.ColorStateList.valueOf(Ui.LINE));
        LinearLayout.LayoutParams track=new LinearLayout.LayoutParams(-1,Ui.dp(this,3));
        track.setMargins(side,0,side,0);root.addView(progress,track);
        ScrollView scroll=new ScrollView(this);
        LinearLayout body=Ui.column(this);
        body.setPadding(side,Ui.dp(this,16),side,Ui.dp(this,16));
        scroll.addView(body);root.addView(scroll,new LinearLayout.LayoutParams(-1,0,1));
        if(current()==null){
            addNextGroup(body);Ui.gap(body,14);
            body.addView(Ui.heading(this,L.t("当前范围没有可浏览的词"),23,Ui.INK));Ui.gap(body,8);
            body.addView(Ui.prose(this,L.t("可返回调整收藏、熟悉、等级或分组筛选。"),15,Ui.MUTED));
            updateClock();return;
        }

        Word w=current();
        LinearLayout card=StudyLayout.sheet(this);
        body.addView(card);
        LinearLayout caption=Ui.row(this);
        Ui.weighted(caption,StudyLayout.caption(this,L.t("连续浏览 · ")+L.group(session.label)+" · "+(index+1)+" / "+words.size(),"cards"));
        TextView level=Ui.bold(this,w.level,12,Ui.ACCENT);
        level.setBackground(Ui.shape(Ui.SOFT,7,this));
        level.setPadding(Ui.dp(this,9),Ui.dp(this,4),Ui.dp(this,9),Ui.dp(this,4));
        caption.addView(level);
        card.addView(caption);Ui.gap(card,22);
        card.addView(StudyLayout.head(this,w.word,prefs.appSize(34,0),true));
        Ui.gap(card,4);
        TextView reading=Ui.prose(this,Ui.reading(w)+" "+w.pitch+" · "+L.grammar(Grammar.describe(w.pos)),prefs.appSize(15,1),Ui.ACCENT);
        reading.setGravity(Gravity.CENTER_VERTICAL);
        reading.setContentDescription(reading.getText()+" · "+L.t("查看这个词的音调说明"));
        reading.setMinHeight(Ui.dp(this,44));
        reading.setOnClickListener(v->PitchGuide.show(this,w));
        card.addView(reading);
        StudyLayout.rule(card,8,10);
        TextView meaning=Ui.prose(this,revealed?Ui.meaning(w,prefs):L.t("点击揭晓释义"),prefs.appSize(21,2),Ui.INK);
        meaning.setMinHeight(Ui.dp(this,48));
        meaning.setGravity(Gravity.CENTER_VERTICAL);
        if(!revealed){
            meaning.setBackground(Ui.shape(Ui.SOFT,12,this));Ui.pad(meaning,12);
            Glyph.left(meaning,"eye",20,Ui.ACCENT,9);
        }
        meaning.setOnClickListener(v->{revealed=!revealed;show();});
        card.addView(meaning);
        if(revealed&&!w.example.isEmpty()){
            Ui.gap(card,14);
            LinearLayout example=StudyLayout.example(this,w,prefs.appSize(18,2),prefs.appSize(15,1),false);
            Ui.gap(example,9);
            exampleAction=Ui.exampleAction(this,speech::isSpeakingExample,v->{
                if(!foreground)return;pending="";
                if(speech.isSpeakingExample())speech.stop();else speech.speakExample(w,true);
            });
            Ui.exampleActionState(exampleAction,speech.isSpeakingExample());
            example.addView(exampleAction);
            card.addView(example);
        }
        Ui.gap(body,12);
        LinearLayout marks=Ui.actionRow(this);
        Ui.weighted(marks,StudyLayout.iconButton(this,w.favorite?L.t("已收藏"):L.t("收藏"),w.favorite?"starFill":"star",w.favorite,v->mark(false)));
        Ui.weighted(marks,StudyLayout.iconButton(this,w.familiar?L.t("移回学习"):L.t("标为熟悉"),w.familiar?"repeat":"checkCircle",w.familiar,v->mark(true)));
        body.addView(marks);
        addNextGroup(body);
        Ui.gap(body,16);
        LinearLayout audioRow=Ui.row(this);
        status=StudyLayout.caption(this,speech.summary(),"headphones");
        Ui.weighted(audioRow,status);
        audioSettings=StudyLayout.quiet(this,L.t("发音设置 ›"),v->{
            paused=true;pending="";speech.stop();returningFromAudioSettings=true;
            startActivity(new Intent(this,MainActivity.class).putExtra("openVoiceSettings",true));
        });
        audioSettings.setTextSize(12);audioSettings.setTextColor(Ui.ACCENT);
        audioRow.addView(audioSettings);body.addView(audioRow);updateAudioStatus();
        Ui.gap(body,10);
        body.addView(Ui.prose(this,L.t("左右滑动翻词 · 上下滑动查看内容"),11,Ui.MUTED));

        LinearLayout controls=StudyLayout.bar(this,true);
        Ui.weighted(controls,playback(L.t("‹ 上一个"),null,false,v->flip(-1,true)));
        Ui.weighted(controls,playback(paused?L.t("播放"):L.t("暂停"),paused?"play":"pause",true,v->{
            if(busy)return;paused=!paused;pending="";speech.stop();reset();show();if(!paused)encounter(true);
        }));
        Ui.weighted(controls,playback(L.t("朗读"),"voice",false,v->speech.speakWord(current(),true)));
        Ui.weighted(controls,playback(L.t("下一个 ›"),null,false,v->flip(1,true)));
        root.addView(controls);Ui.tint(root);updateClock();
    }
    private TextView playback(String label,String icon,boolean primary,View.OnClickListener click){
        TextView button=Ui.button(this,label,primary,click);
        button.setPadding(Ui.dp(this,3),Ui.dp(this,6),Ui.dp(this,3),Ui.dp(this,6));
        button.setTextSize(13);
        button.setMinHeight(Ui.dp(this,50));
        if(!primary)button.setBackground(Ui.shape(icon==null?Ui.SURFACE:Ui.SOFT,14,this));
        if(icon!=null){
            int width=Math.min(Ui.dp(this,620),getResources().getDisplayMetrics().widthPixels-2*StudyLayout.inset(this));
            if(button.getPaint().measureText(label)+Ui.dp(this,39)<=width/4f)
                Glyph.left(button,icon,17,button.getCurrentTextColor(),4);
        }
        return button;
    }
    private void addNextGroup(LinearLayout body){
        if(prefs.groupMode().equals("SIZE")){Ui.gap(body,12);body.addView(Ui.button(this,L.t("换下一组"),false,v->{if(busy)return;busy=true;speech.stop();Async.IO.execute(()->{try{StudySession.next(store,prefs);handler.post(()->{busy=false;load(null,false);});}catch(Exception e){handler.post(()->{busy=false;toast(L.t("换组失败，请重试。"));});}});}));}
    }
    private void updateAudioStatus(){if(status!=null)status.setText(speech.summary());if(audioSettings!=null)audioSettings.setVisibility(!speech.isReady()&&!speech.isInitializing()?View.VISIBLE:View.GONE);}
    private void toOverlay(){if(busy)return;if(!Settings.canDrawOverlays(this)){pendingOverlay=true;try{startActivity(new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION,android.net.Uri.parse("package:"+getPackageName())));}catch(ActivityNotFoundException e){pendingOverlay=false;toast(L.t("请在系统设置中允许悬浮显示。"));}return;}speech.stop();pending="";paused=true;prefs.put("session.focused",false);prefs.put("session.paused",true);prefs.put("session.collapsed",false);try{startForegroundService(new Intent(this,FloatService.class));finish();}catch(RuntimeException e){toast(L.t("未能开启悬浮窗，浏览位置已保存。"));}}
    @Override protected void onResume(){
        super.onResume();foreground=true;
        if(returningFromAudioSettings){returningFromAudioSettings=false;speech.refresh();}
        if(session!=null&&(!base.equals(StudySession.baseScope(prefs))||session.shuffle!=prefs.shuffle()
                ||session.groupRevision!=prefs.data.getInt("groupRevision",0)))load(null,false);
        else if(current()!=null&&!busy){show();encounter(false);}
        if(pendingOverlay){pendingOverlay=false;if(Settings.canDrawOverlays(this))toOverlay();}
    }
    @Override protected void onPause(){foreground=false;paused=true;pending="";speech.stop();reset();super.onPause();}
    @Override protected void onDestroy(){alive=false;request++;handler.removeCallbacksAndMessages(null);speech.close();StudySurface.leave(relinquish);super.onDestroy();}
}
