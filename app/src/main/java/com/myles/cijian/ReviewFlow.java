package com.myles.cijian;

import android.content.*;
import android.os.*;
import android.widget.*;
import java.util.*;

/** 同一持久化回忆流程供两个界面使用。 / Both surfaces share one durable recall workflow. */
final class ReviewFlow {
    interface Host {void exit();void transfer();boolean prepareAudio();boolean visible();boolean overlay();}
    private final Context context;private final Prefs prefs;private final LinearLayout root;private final Host host;private final String mode;
    private final Speech speech;private WordStore store;private ReviewDraft draft;private Word current;private boolean alive=true,busy,visible=true;
    private long rememberedDelay;
    private boolean eligibilityPending;
    private String shown="",spoken="",rendered="";private TextView voice;
    private Runnable redraw;
    private ScrollView page;

    /** Theme changes may arrive while a suspended draft is revealed. Redraw the same step once,
     *  without scheduling a task, advancing, counting a view or playing speech again. */
    void refreshAppearance(){
        if(!alive||busy||redraw==null)return;
        int y=page==null?0:page.getScrollY();
        redraw.run();
        ScrollView currentPage=page;
        if(currentPage!=null&&y>0)currentPage.post(()->{
            if(alive&&page==currentPage)currentPage.scrollTo(0,y);
        });
    }
    ReviewFlow(Context context,LinearLayout root,String mode,Host host,boolean resume){
        this.context=context;this.root=root;this.mode=Arrays.asList("TASK","DUE","LIGHT","WEAK","PRACTICE").contains(mode)?mode:"TASK";this.host=host;prefs=new Prefs(context);
        speech=new Speech(context);speech.setOnUnavailable(()->toast(L.t("没有可用日语声音，请到设置 → 发音检测；仍可完成回忆。")));
        speech.setOnChanged(()->{if(alive&&voice!=null)voice.setText(speech.summary());});
        speech.setOnInterrupted(reason->toast(reason));
        loading(L.t("正在准备复习…"));busy=true;
        Async.IO.execute(()->{try{store=WordStore.get(context);ReviewDraft saved=store.resumeDraft(this.mode,scope(),prefs);Async.MAIN.post(()->{
            if(!alive)return;busy=false;
            if(saved!=null&&saved.compatible(scope(),this.mode,prefs.reverseRecall())&&saved.session.current()!=null){
                if(resume){draft=saved;card();}else offer(saved);
            }else load();
        });}catch(Exception e){Async.MAIN.post(()->error(L.t("复习加载失败，请返回重试。")));}});
    }
    void refreshVoice(){if(alive)speech.refresh();}
    void editFonts(android.app.Activity activity){if(!canLeave())return;speech.stop();FontPicker.showApp(activity,prefs,()->{if(alive&&draft!=null&&!busy)card();});}
    private float size(float value,int role){return host.overlay()?value:prefs.appSize(value,role);}
    private String scope(){return new StudySession.Selection(prefs).reviewScope();}
    private int dp(float n){return Ui.dp(context,n);}
    private void toast(String message){if(alive)Toast.makeText(context,message,Toast.LENGTH_LONG).show();}
    boolean canLeave(){if(busy){toast(L.t("正在保存这一步，请稍候。"));return false;}return true;}
    void setVisible(boolean value){visible=value;if(!value){ReviewGuide.close(context);speech.stop();spoken="";}else if(current!=null&&!current.id.equals(shown)&&host.visible()){shown=current.id;Word displayed=current;Async.IO.execute(()->store.seen(displayed));}}
    void checkSettings(){if(alive&&!busy&&draft!=null&&!draft.compatible(scope(),mode,prefs.reverseRecall())){speech.stop();toast(L.t("学习范围或回忆方向已变化，重新安排这一轮。"));load();}}
    // Marks may change under a floating review without changing its named range.
    // Serialize refreshes with in-flight reveals/ratings, pruning only unfinished cards.
    void recheckEligibility(){
        if(!alive)return;
        if(busy){eligibilityPending=true;return;}
        if(draft==null||draft.session.current()==null)return;
        eligibilityPending=false;
        if(!draft.compatible(scope(),mode,prefs.reverseRecall())){
            checkSettings();return;
        }
        busy=true;
        ReviewDraft before=draft;
        Async.IO.execute(()->{try{
            ReviewDraft saved=store.resumeDraft(mode,before.scope,prefs);
            Async.MAIN.post(()->{
                if(!alive)return;
                busy=false;
                if(saved==null){load();return;}
                draft=saved;
                if(rendered.equals(saved.token+":"+saved.revision)&&current!=null){
                    stale();
                    return;
                }
                card();
            });
        }catch(Exception e){Async.MAIN.post(()->error(L.t("复习加载失败，请返回重试。")));}});
    }
    private boolean stale(){
        if(!draft.compatible(scope(),mode,prefs.reverseRecall())){checkSettings();return true;}
        if(eligibilityPending&&draft.session.current()!=null){recheckEligibility();return true;}
        return false;
    }
    String snapshot(){return draft==null?"{}":draft.json();}
    void close(){alive=false;redraw=null;page=null;voice=null;ReviewGuide.close(context);speech.close();}
    private boolean audible(){return alive&&visible&&host.visible()&&!ReviewGuide.showing(context);}
    private void frame(String title){
        voice=null;page=null;redraw=null;root.removeAllViews();
        boolean compact=host.overlay();
        int side=compact?dp(6):StudyLayout.inset(context);
        LinearLayout top=Ui.row(context);
        top.setPadding(side,0,side,dp(compact?2:8));
        TextView heading=Ui.bold(context,title,compact?12:14,Ui.INK);
        heading.setMinHeight(dp(44));heading.setGravity(android.view.Gravity.CENTER_VERTICAL);
        Glyph.left(heading,"info",compact?14:16,Ui.ACCENT,6);
        heading.setContentDescription(L.t("查看复习规则与评分说明"));
        heading.setOnClickListener(v->{if(!alive||!visible||!host.visible())return;speech.stop();ReviewGuide.show(context);});
        Ui.weighted(top,heading);
        TextView transfer=StudyLayout.quiet(context,compact?L.t("App 内"):L.t("悬浮窗"),v->{
            if(canLeave()){speech.stop();host.transfer();}
        });
        transfer.setTextSize(compact?12:13);transfer.setTextColor(Ui.ACCENT);
        if(!compact)Glyph.left(transfer,"float",17,Ui.ACCENT,5);
        top.addView(transfer);root.addView(top);
    }
    private LinearLayout content(){
        boolean compact=host.overlay();
        int side=compact?dp(3):StudyLayout.inset(context);
        ScrollView scroll=new ScrollView(context);page=scroll;
        scroll.setPadding(side,0,side,dp(compact?4:14));
        LinearLayout body=Ui.column(context);
        if(compact){Ui.pad(body,10);body.setBackground(Ui.shape(Ui.BG,12,context));}
        else {Ui.pad(body,18);body.setBackground(Ui.panel(context,22));}
        scroll.addView(body);
        root.addView(scroll,new LinearLayout.LayoutParams(-1,0,1));
        return body;
    }
    private void loading(String message){frame(L.t("认真记忆"));content().addView(Ui.prose(context,message,15,Ui.MUTED));}
    private void offer(ReviewDraft saved){
        frame(L.t("复习"));redraw=()->offer(saved);LinearLayout body=content();body.addView(Ui.heading(context,L.t("有未完成的一轮"),23,Ui.INK));Ui.gap(body,14);
        body.addView(Ui.prose(context,L.t("第 ")+(saved.session.position+1)+" / "+saved.session.queue.size()+L.t(" 词 · 已评分内容已保存。"),14,Ui.MUTED));Ui.gap(body,20);
        body.addView(Ui.button(context,L.t("继续上次复习"),true,v->{if(!busy){draft=saved;card();}}));Ui.gap(body,10);body.addView(Ui.button(context,L.t("放弃本轮，重新安排"),false,v->load()));
    }
    private void load(){
        if(!alive)return;busy=true;eligibilityPending=false;current=null;rendered="";loading(L.t("按当前学习范围安排，到期词优先…"));
        Async.IO.execute(()->{try{
            StudySession.Selection selected=new StudySession.Selection(prefs);
            List<Word> range=StudySession.range(store,selected);StudyTasks tasks=store.tasks(range,System.currentTimeMillis());
            List<String> ids=mode.equals("WEAK")?store.weak(range,5):mode.equals("PRACTICE")?store.practice(range,prefs.reviewBatch()):tasks.plan(prefs.focusNewTarget(),mode.equals("LIGHT")?10:prefs.reviewBatch(),mode.equals("DUE")||mode.equals("LIGHT"));
            ReviewDraft next=new ReviewDraft(selected.reviewScope(),mode,selected.reverse,ids);
            if(next.compatible(scope(),mode,prefs.reverseRecall()))store.startDraft(next);
            else{Async.MAIN.post(this::load);return;}
            Async.MAIN.post(()->{if(alive){draft=next;busy=false;card();}});
        }catch(Exception e){Async.MAIN.post(()->error(L.t("任务安排失败，请返回重试。")));}});
    }
    private void change(ReviewDraft next,Word word,int rating){
        if(!alive||busy)return;if(!java.time.LocalDate.now().toString().equals(draft.day)){load();return;}if(!draft.compatible(scope(),mode,prefs.reverseRecall())){checkSettings();return;}busy=true;speech.stop();ReviewDraft before=draft;
        Async.IO.execute(()->{try{ReviewDraft saved=store.saveDraft(before,next,word,rating);Async.MAIN.post(()->{
            if(!alive)return;busy=false;if(saved==null||!saved.token.equals(before.token)){error(L.t("复习批次已变化，请返回后重新进入。"));return;}draft=saved;if(!draft.compatible(scope(),mode,prefs.reverseRecall()))load();else card();
        });}catch(Exception e){Async.MAIN.post(()->error(L.t("保存失败，请返回重试；已保存评分保留。")));}});
    }
    private void card(){
        if(!alive||stale())return;speech.stop();String id=draft.session.current();if(id==null){current=null;complete();return;}
        busy=true;Async.IO.execute(()->{try{Word word=store.byId(id);long delay=store.rememberedDelay(id,System.currentTimeMillis());Async.MAIN.post(()->{
            if(!alive)return;busy=false;if(stale())return;if(word==null){ReviewDraft next=draft.copy();next.session.position++;change(next,null,-1);return;}
            current=word;rememberedDelay=delay;show(true);if(!id.equals(shown)&&host.visible()){shown=id;Async.IO.execute(()->store.seen(word));}
        });}catch(Exception e){Async.MAIN.post(()->error(L.t("词条读取失败，请返回重试。")));}});
    }
    private void show(boolean announce){
        rendered=draft.token+":"+draft.revision;
        Word w=current;boolean revealed=draft.revealed;String title=mode.equals("WEAK")?L.t("易忘词练习"):mode.equals("PRACTICE")?L.t("自由练习"):mode.equals("LIGHT")?L.t("先复习一小批"):mode.equals("DUE")?L.t("只复习到期词"):L.t("每日记忆任务");
        boolean compact=host.overlay(),reverse=prefs.reverseRecall();
        boolean cueOnly=reverse&&!revealed;
        frame(title);redraw=()->show(false);
        LinearLayout body=content();
        String position=L.t("本轮 ")+(draft.session.position+1)+" / "+draft.session.queue.size()+" · "+(reverse?L.t("看义想词"):L.t("看词想义"));
        body.addView(compact?Ui.text(context,position,11,Ui.MUTED):StudyLayout.caption(context,position,"review"));
        if(!compact)StudyLayout.position(body,draft.session.position+1,draft.session.queue.size());
        Ui.gap(body,compact?10:24);
        body.addView(StudyLayout.head(context,cueOnly?Ui.meaning(w,prefs):w.word,size(compact?24:32,cueOnly?2:0),!cueOnly));
        if(!cueOnly){
            Ui.gap(body,compact?6:10);
            body.addView(Ui.prose(context,Ui.reading(w)+"  "+w.pitch+" · "+L.grammar(Grammar.describe(w.pos)),size(14,1),Ui.ACCENT));
        }
        StudyLayout.rule(body,compact?10:20,compact?10:16);
        if(revealed){
            body.addView(Ui.prose(context,Ui.meaning(w,prefs),size(compact?17:20,2),Ui.INK));
            if(!w.example.isEmpty()){
                Ui.gap(body,compact?10:16);
                body.addView(StudyLayout.example(context,w,size(16,2),size(14,1),compact));
            }
            if(!mode.equals("WEAK")&&!mode.equals("PRACTICE")){
                String hint=rememberedDelay==0?L.t("新学"):draft.session.attempts.containsKey(w.id)?L.t("本轮再练"):L.t("到期复习");
                String when=rememberedDelay==600000L?L.t("约 10 分钟后"):rememberedDelay<=ReviewPlan.DAY?L.t("约 1 天后复习"):context.getResources().getQuantityString(R.plurals.recall_days,(int)(rememberedDelay/ReviewPlan.DAY),rememberedDelay/ReviewPlan.DAY);
                String preview=hint+" · "+L.t("答对后")+when;
                Ui.gap(body,compact?8:16);
                body.addView(compact?Ui.prose(context,preview,11,Ui.MUTED):StudyLayout.caption(context,preview,"calendar"));
            }
        }else{
            TextView prompt=Ui.prose(context,reverse?L.t("先想出日语单词和读音，再揭晓答案。"):L.t("先回忆中文含义，再揭晓并评价这次回忆。"),compact?13:15,Ui.MUTED);
            if(!compact){prompt.setBackground(Ui.shape(Ui.SOFT,14,context));Ui.pad(prompt,14);Glyph.left(prompt,"bulb",20,Ui.ACCENT,10);}
            body.addView(prompt);
        }
        Ui.gap(body,compact?10:18);
        LinearLayout actions=Ui.actionRow(context);
        if(!cueOnly)Ui.weighted(actions,StudyLayout.iconButton(context,L.t("朗读"),compact?null:"voice",false,v->read(true)));
        TextView skip=StudyLayout.quiet(context,L.t("暂时跳过"),v->{
            if(busy)return;ReviewDraft next=draft.copy();next.session.position++;next.revealed=false;change(next,null,-1);
        });
        skip.setTextSize(13);
        Ui.weighted(actions,skip);
        body.addView(actions);
        Ui.gap(body,compact?8:14);
        voice=Ui.prose(context,speech.summary(),11,Ui.MUTED);body.addView(voice);
        Ui.gap(body,6);
        body.addView(Ui.prose(context,mode.equals("WEAK")||mode.equals("PRACTICE")?L.t("练习不改变正式复习时间。"):L.t("自评会调整正式复习时间；收球或退出不会替你评分。"),11,Ui.MUTED));

        LinearLayout bottom=Ui.column(context);
        int side=compact?dp(4):StudyLayout.inset(context);
        bottom.setPadding(side,dp(compact?4:10),side,dp(compact?4:10));bottom.setBackgroundColor(Ui.SURFACE);
        if(!revealed){
            TextView reveal=Ui.button(context,L.t("揭晓答案"),true,v->{
                if(busy)return;ReviewDraft next=draft.copy();next.revealed=true;change(next,null,-1);
            });
            bottom.addView(reveal);
        }else{
            LinearLayout ratings=Ui.actionRow(context);
            String[] labels={L.t("没想起"),L.t("模糊"),L.t("记得")};
            for(int i=0;i<3;i++){
                final int rating=i;
                TextView b=Ui.button(context,labels[i],i==2,v->answer(rating));
                b.setTextSize(compact?12:14);
                b.setPadding(dp(3),dp(compact?5:10),dp(3),dp(compact?5:10));
                if(i==0){b.setBackground(Ui.panel(context,14));b.setTextColor(Ui.INK);}
                Ui.weighted(ratings,b);
            }
            bottom.addView(ratings);
        }
        root.addView(bottom);Ui.tint(root);
        String key=draft.token+":"+draft.session.position+":"+revealed;
        if(announce&&prefs.reviewAutoSpeak()&&(!prefs.reverseRecall()||revealed)&&!key.equals(spoken)&&audible()){spoken=key;read(false);}
    }
    private void read(boolean explicit){if(!audible()||current==null||!host.prepareAudio())return;if(draft.revealed)speech.speakWord(current,true);else speech.speak(current.spokenForm(),true);}
    private void answer(int rating){
        if(!alive||busy||!draft.revealed)return;ReviewDraft next=draft.copy();if(rating==2)next.remembered++;else next.missed++;
        next.session.answer(rating,!mode.equals("LIGHT")&&!mode.equals("WEAK"));next.revealed=false;change(next,current,rating);
    }
    private void complete(){
        busy=false;frame(L.t("本轮结束"));redraw=this::complete;LinearLayout body=content();if(!host.overlay()){body.addView(Glyph.view(context,draft.session.queue.isEmpty()?"calendar":"checkCircle",34,Ui.ACCENT));Ui.gap(body,14);}body.addView(Ui.heading(context,draft.session.queue.isEmpty()?L.t("当前暂无可安排的词"):L.t("这一轮完成了"),24,Ui.INK));Ui.gap(body,16);
        body.addView(Ui.prose(context,L.t("记得 ")+draft.remembered+L.t(" 次 · 需要再看 ")+draft.missed+L.t(" 次\n跳过 ")+Math.max(0,draft.session.position-draft.remembered-draft.missed)+L.t(" 次\n\n")+L.t(mode.equals("PRACTICE")?"本轮练习已保存；正式复习时间未改变。":mode.equals("WEAK")?"易忘词表现已保存；正式复习时间未改变。":"已提交的评分已保存；剩余任务保留，跳过不算完成。"),15,Ui.MUTED));Ui.gap(body,18);
        TextView summary=Ui.prose(context,"",13,Ui.GREEN);body.addView(summary);Ui.gap(body,12);Async.IO.execute(()->{try{StudyTasks tasks=store.tasks(StudySession.range(store,prefs),System.currentTimeMillis());Async.MAIN.post(()->{if(alive)summary.setText(context.getString(R.string.task_summary,tasks.due,tasks.todayNew,prefs.focusNewTarget(),tasks.learningSoon));});}catch(Exception ignored){}});
        body.addView(Ui.button(context,mode.equals("LIGHT")?L.t("再复习一批（最多 10 个）"):L.t("继续下一轮"),true,v->load()));Ui.gap(body,10);body.addView(Ui.button(context,L.t("返回复习页"),false,v->host.exit()));
    }
    private void error(String message){if(!alive)return;busy=false;frame(L.t("复习"));redraw=()->error(message);content().addView(Ui.prose(context,message,15,Ui.INK));}
}
