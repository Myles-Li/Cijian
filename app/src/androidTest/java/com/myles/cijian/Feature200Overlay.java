package com.myles.cijian;

import android.app.*;
import android.content.*;
import android.media.AudioManager;
import android.os.*;
import android.view.*;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.*;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;

/** Disposable emulator only. Uses the test APK's silent engine and temporary study records. */
public final class Feature200Overlay extends Instrumentation {
    private Context context;
    private Prefs prefs;
    private WordStore store;
    private NotificationManager notices;
    private final StringBuilder log=new StringBuilder();
    private int checks;

    @Override public void onCreate(Bundle args){super.onCreate(args);start();}
    private void check(boolean value,String detail){
        if(!value)throw new AssertionError(detail);
        checks++;log.append("PASS: ").append(detail).append('\n');
    }
    private static Object field(Object target,String name){
        try{
            Field f=(target==null?FloatService.class:target.getClass()).getDeclaredField(name);
            f.setAccessible(true);return f.get(target);
        }catch(Exception e){throw new AssertionError(e);}
    }
    private static void set(Object target,String name,Object value){
        try{Field f=target.getClass().getDeclaredField(name);f.setAccessible(true);f.set(target,value);}
        catch(Exception e){throw new AssertionError(e);}
    }
    private static void call(Object target,String name){
        try{Method m=target.getClass().getDeclaredMethod(name);m.setAccessible(true);m.invoke(target);}
        catch(Exception e){throw new AssertionError(e);}
    }
    private static FloatService service(){
        return (FloatService)((java.lang.ref.WeakReference<?>)field(null,"active")).get();
    }
    private static boolean flag(Object o,String key){return (Boolean)field(o,key);}
    private static Speech speech(Object o){return (Speech)field(o,"speech");}
    private boolean notification(int id){
        return Arrays.stream(notices.getActiveNotifications()).anyMatch(n->n.getId()==id);
    }
    private void ui(Runnable work){
        Throwable[] problem={null};
        runOnMainSync(()->{try{work.run();}catch(Throwable t){problem[0]=t;}});
        if(problem[0]!=null)throw new AssertionError(problem[0]);
    }
    private void await(String message,BooleanSupplier ready){
        long limit=SystemClock.elapsedRealtime()+12000;
        boolean[] result={false};
        do{
            ui(()->result[0]=ready.getAsBoolean());
            if(result[0])break;
            SystemClock.sleep(40);
        }while(SystemClock.elapsedRealtime()<limit);
        check(result[0],message);
    }
    private void drain()throws Exception{
        for(int i=0;i<3;i++){Async.IO.submit(()->{}).get(12,TimeUnit.SECONDS);waitForIdleSync();}
    }
    private void closeOverlay(){
        ui(FloatService::stopForRestore);
        await("Closed overlay clears notification and service",()->!FloatService.running&&service()==null&&!notification(7));
    }
    private static View find(View view,String description){
        if(description.equals(view.getContentDescription()))return view;
        if(view instanceof ViewGroup){
            ViewGroup group=(ViewGroup)view;
            for(int i=0;i<group.getChildCount();i++){
                View match=find(group.getChildAt(i),description);
                if(match!=null)return match;
            }
        }
        return null;
    }
    private void verifyHost(FloatService s,View host,IBinder token){
        View card=(View)field(s,"overlay");
        check(card.isAttachedToWindow()&&card.getRootView()==host&&card.getWindowToken()==token
                &&((ViewGroup)host).getChildCount()==1,"Only one card, on the original window token");
    }
    private void browse()throws Exception{
        notices.createNotificationChannel(new NotificationChannel("startup","Reminder",NotificationManager.IMPORTANCE_LOW));
        notices.notify(8,new Notification.Builder(context,"startup").setSmallIcon(R.drawable.ic_notification)
                .setContentTitle("Test startup reminder").build());
        await("Startup failure reminder present",()->notification(8));
        context.startForegroundService(new Intent(context,FloatService.class).putExtra("fromAutoStart",true));
        await("Boot restores a paused overlay and clears the reminder",()->{
            FloatService s=service();
            return s!=null&&FloatService.running&&!flag(s,"loading")&&flag(s,"paused")&&
                speech(s).isReady()&&!speech(s).isSpeakingSequence()&&!notification(8);
        });
        FloatService s=service();
        ui(()->{
            check(speech(s).activeEngine().equals(context.getPackageName()+".test"),"Use the silent fixture");
            View root=(View)field(s,"overlay");
            check(root!=null&&root.isAttachedToWindow(),"Floating window attached");
            View host=root.getRootView();
            IBinder token=root.getWindowToken();
            check(token!=null&&host!=root,"Card has a stable host window");
            set(s,"dragging",true);
            call(s,"rebuild");
            check(!flag(s,"dragging"),"Window replacement ends a stale drag");
            check(!root.isAttachedToWindow()&&root.getParent()==null,"Old card detached without removing the host");
            for(String description:new String[]{"下一个单词","上一个单词","打开词性说明和例句","收起详情","收起为悬浮球"}){
                View control=find((View)field(s,"overlay"),description);
                check(control!=null&&control.performClick(),"Control active: "+description);
                verifyHost(s,host,token);
            }
            check(flag(s,"collapsed")&&((View)field(s,"overlay")).performClick()&&!flag(s,"collapsed"),"Tap the ball to reopen");
            verifyHost(s,host,token);
            call(s,"togglePause");
            verifyHost(s,host,token);
        });
        await("Playback started",()->speech(s).isSpeakingSequence());
        await("First utterance finished",()->!speech(s).isSpeakingSequence()&&!flag(s,"paused"));
        long[] sequence={0};
        ui(()->{
            sequence[0]=(Long)field(speech(s),"serial");
            View favorite=find((View)field(s,"overlay"),"取消收藏");
            check(favorite!=null&&favorite.performClick(),"Remove the current shuffled favourite");
        });
        drain();
        await("Filtered list advances without a second auto-read",()->!flag(s,"marking")&&!flag(s,"loading")&&
                ((List<?>)field(s,"words")).size()==3&&!speech(s).isSpeakingSequence()&&"".equals(field(s,"pendingAutoId")));
        ui(()->check((Long)field(speech(s),"serial")==sequence[0]+1,
                "Reload only stopped the previous sequence, without starting another"));
        collapsedVoice(s);
        shuffledMark(s);
        closeOverlay();
        for(String action:new String[]{"REFRESH",FloatService.TOGGLE}){
            context.startService(new Intent(context,FloatService.class).setAction(action));
            SystemClock.sleep(350);waitForIdleSync();
            check(!FloatService.running&&!prefs.data.getBoolean("session.enabled",false)&&!notification(7),
                    "Late "+action+" does not resurrect a closed session");
        }
    }
    private void collapsedVoice(FloatService s)throws Exception{
        ui(()->{
            prefs.put("ballAudio",true);
            call(s,"collapse");
            check(flag(s,"collapsed")&&speech(s).isSpeakingSequence(),"Collapse starts listening");
        });
        await("Collapsed speech finishes",()->!speech(s).isSpeakingSequence()&&!flag(s,"paused"));
        ui(()->{
            Speech voice=speech(s);
            // Reproduce the Chinese watchdog's stop followed by its status notification.
            voice.stop();
            long stopped=(Long)field(voice,"serial");
            call(voice,"skipChinese");
            check(voice.isReady()&&!voice.isSpeakingSequence()&&(Long)field(voice,"serial")==stopped,
                    "A Chinese timeout never replays a collapsed word");
            voice.refresh();
        });
        await("A fresh Japanese connection still starts collapsed listening",
                ()->speech(s).isReady()&&speech(s).isSpeakingSequence());
        ui(()->{call(s,"togglePause");call(s,"collapse");prefs.put("ballAudio",false);});
        drain();
    }
    private void shuffledMark(FloatService s)throws Exception{
        android.database.sqlite.SQLiteDatabase db=(android.database.sqlite.SQLiteDatabase)field(store,"db");
        String[] original=new String[2];
        String memory=prefs.data.getString("scopeMemory","");
        db.execSQL("CREATE TEMP TRIGGER reject_familiar BEFORE UPDATE OF familiar ON progress "+
                "BEGIN SELECT RAISE(ABORT,'simulated mark failure'); END");
        try{
            ui(()->{
                ShuffleDeck deck=(ShuffleDeck)field(s,"shuffleDeck");
                original[0]=deck.current();original[1]=deck.save();
                call(s,"markFamiliar");
                check(flag(s,"marking")&&original[1].equals(deck.save()),
                        "Pending familiar mark does not advance the shuffle cursor");
            });
            drain();
            ui(()->check(!flag(s,"marking")&&original[1].equals(((ShuffleDeck)field(s,"shuffleDeck")).save()),
                    "A failed mark keeps the visible queue unchanged"));
            check(!store.byId(original[0]).familiar&&memory.equals(prefs.data.getString("scopeMemory","")),
                    "A failed mark preserves the database and saved shuffle cursor");
        }finally{db.execSQL("DROP TRIGGER IF EXISTS temp.reject_familiar");}
        ui(()->call(s,"markFamiliar"));
        drain();
        await("Retry removes only the marked card",()->!flag(s,"marking")&&!flag(s,"loading")
                &&((List<?>)field(s,"words")).size()==2
                &&!original[0].equals(((ShuffleDeck)field(s,"shuffleDeck")).current()));
        check(store.byId(original[0]).familiar,"Successful retry persists the mark");
        int[] generation={0};
        ui(()->{
            call(s,"markFamiliar");
            // Change scope before the main-thread success callback can run.
            prefs.put("hideFamiliar",false);
            generation[0]=(Integer)field(s,"generation");
        });
        drain();
        await("An old mark callback cannot reload or advance the new range",
                ()->!flag(s,"marking")&&!flag(s,"loading")&&((List<?>)field(s,"words")).size()==3
                    &&(Integer)field(s,"generation")==generation[0]);
    }
    private void review()throws Exception{
        prefs.put("studyMode","all");
        context.startForegroundService(new Intent(context,FloatService.class).setAction("FOCUS").putExtra("mode","PRACTICE"));
        await("Review loads",()->{
            FloatService s=service();if(s==null)return false;
            Object flow=field(s,"reviewFlow");
            return flow!=null&&!flag(flow,"busy")&&field(flow,"current")!=null;
        });
        drain();
        FloatService s=service();
        String positions=prefs.data.getString("scopeMemory","");
        String sql="SELECT COALESCE(SUM(seen),0) FROM progress";
        int before=store.scalar(sql);
        ui(()->s.onStartCommand(new Intent(context,FloatService.class).setAction("REFRESH"),0,1));
        drain();
        check(positions.equals(prefs.data.getString("scopeMemory",""))&&before==store.scalar(sql),
                "Refreshing a review never records an unseen browsing card");
        ui(()->{
            check(((List<?>)field(s,"words")).isEmpty(),"Review keeps the browse queue empty");
            // Model a card that finished loading while the screen was off.
            ReviewFlow flow=(ReviewFlow)field(s,"reviewFlow");
            set(s,"activeScreen",false);flow.setVisible(false);set(flow,"shown","");
            call(s,"syncScreen");call(s,"syncScreen");
            check(flag(s,"activeScreen"),"Test display unlocked");
        });
        drain();
        check(store.scalar(sql)==before+1,"Unlock records the newly visible review card exactly once");
        closeOverlay();
    }
    private void interruption(){
        BrowseActivity activity=(BrowseActivity)startActivitySync(new Intent(context,BrowseActivity.class)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        await("In-app browse loaded",()->!flag(activity,"busy")&&flag(activity,"foreground")&&speech(activity).isReady());
        ui(()->{
            set(activity,"paused",false);
            AudioGuard guard=(AudioGuard)field(speech(activity),"audio");
            check(!flag(guard,"held"),"Between words no audio focus is held");
            ((BroadcastReceiver)field(guard,"noisy")).onReceive(context,new Intent(AudioManager.ACTION_AUDIO_BECOMING_NOISY));
            check(flag(activity,"paused")&&"".equals(field(activity,"pending")),"Headphones unplugged between words pauses the next word");
            activity.finish();
        });
    }
    @Override public void onStart(){
        Bundle out=new Bundle();Activity home=null;int result=Activity.RESULT_CANCELED;
        try{
            if(!Build.HARDWARE.equals("ranchu")&&!Build.HARDWARE.equals("goldfish"))throw new AssertionError("Disposable emulator only");
            context=getTargetContext();prefs=new Prefs(context);store=WordStore.get(context);
            notices=context.getSystemService(NotificationManager.class);
            List<String> ids=new ArrayList<>();
            for(Word w:store.words("N5","ALL","","all",false,false,4)){store.favorite(w,true);store.familiar(w,false);ids.add(w.id);}
            prefs.data.edit().putString("voiceEngine",context.getPackageName()+".test")
                .putString("uiLanguage","ZH").putBoolean("languagePromptSeen",true).putBoolean("languagePromptPending",false)
                .putString("intervalSeconds","3600").putBoolean("autoSpeak",true).putBoolean("speakOnFlip",false)
                .putBoolean("ballAudio",false)
                .putBoolean("reviewAutoSpeak",false).putBoolean("readExample",false).putBoolean("readChinese",false)
                .putInt("wordRepeats",1).putString("groupMode","CUSTOM").putString("customWords",String.join("\n",ids))
                .putBoolean("session.focused",false).putBoolean("session.collapsed",false).putBoolean("session.paused",false)
                .putString("studyMode","favorites").putBoolean("hideFamiliar",true).putBoolean("shuffle",true).commit();
            home=startActivitySync(new Intent(context,MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK|Intent.FLAG_ACTIVITY_CLEAR_TASK));
            drain();browse();review();interruption();
            out.putString("stream",log+"PASS: "+checks+" overlay and audio checks\n");
            result=Activity.RESULT_OK;
        }catch(Throwable failure){
            out.putString("stream",log+"FAIL: "+android.util.Log.getStackTraceString(failure));
        }finally{
            if(context!=null)ui(FloatService::stopForRestore);
            if(home!=null)ui(home::finish);
        }
        finish(result,out);
    }
}
