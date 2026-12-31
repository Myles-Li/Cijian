package com.myles.cijian;

import android.app.Activity;
import android.app.Instrumentation;
import android.content.Context;
import android.content.ContextWrapper;
import android.content.SharedPreferences;
import android.database.sqlite.SQLiteDatabase;
import android.os.Build;
import android.os.Bundle;
import android.os.SystemClock;
import android.widget.LinearLayout;
import java.io.File;
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.TimeUnit;
import org.json.JSONObject;

/** Disposable emulator only. All database, preferences and journal writes are isolated. */
public final class Feature200Data extends Instrumentation {
    private boolean allowed;
    private int checks;
    private ReviewFlow flow;
    private void check(boolean value, String why) {
        if (!value) throw new AssertionError(why);
        checks++;
    }
    @Override public void onCreate(Bundle args) {
        super.onCreate(args);
        allowed=args!=null&&"yes".equals(args.getString("disposable"));
        start();
    }
    @Override public void onStart() {
        Bundle result=new Bundle();
        int code=Activity.RESULT_CANCELED;
        try {
            check(allowed&&("ranchu".equals(Build.HARDWARE)||"goldfish".equals(Build.HARDWARE)),
                    "Disposable emulator only. Supply -e disposable yes");
            exercise(getTargetContext());
            result.putString("stream","PASS: "+checks+" data and recovery checks\n");
            code=Activity.RESULT_OK;
        } catch(Throwable e) {
            result.putString("stream","FAIL: "+android.util.Log.getStackTraceString(e));
        }
        finish(code,result);
    }
    private void exercise(Context target) throws Exception {
        File dir=Files.createTempDirectory(target.getCacheDir().toPath(),"cijian-data-test-").toFile();
        File file=new File(dir,"isolated.db");
        String name=dir.getName();
        Context c=new ContextWrapper(target) {
            @Override public File getDatabasePath(String n) {return file;}
            @Override public File getFilesDir() {return dir;}
            @Override public SharedPreferences getSharedPreferences(String n,int mode) {
                return target.getSharedPreferences(name,mode);
            }
        };
        Constructor<WordStore> ctor=WordStore.class.getDeclaredConstructor(Context.class);
        ctor.setAccessible(true);
        WordStore store=ctor.newInstance(c);
        Field dbField=WordStore.class.getDeclaredField("db");
        dbField.setAccessible(true);
        SQLiteDatabase db=(SQLiteDatabase)dbField.get(store);
        Prefs p=new Prefs(c);
        try {
            grouped(store,p);
            review(c,store,p);
            recovery(c,store,p,db);
        } finally {
            db.close();
            SQLiteDatabase.deleteDatabase(file);
            target.deleteSharedPreferences(name);
            File[] rest=dir.listFiles();
            if(rest!=null)for(File part:rest)Files.deleteIfExists(part.toPath());
            Files.deleteIfExists(dir.toPath());
        }
    }
    private void grouped(WordStore store,Prefs p) {
        p.data.edit().putString("level","N4").putString("groupMode","SIZE")
            .putInt("groupSize",7).putBoolean("shuffle",true).putInt("groupRevision",8).apply();
        ScopeMemory.migrate(p);
        StudySession.Selection old=new StudySession.Selection(p);
        p.data.edit().putString("level","N5").putInt("groupSize",13)
            .putBoolean("shuffle",false).putInt("groupRevision",9).apply();
        String selected=StudySession.baseScope(p);
        StudySession stale=StudySession.load(store,p,old);
        check(!selected.equals(stale.base)&&stale.words.size()==7&&stale.shuffle&&stale.groupRevision==8,
                "Delayed load owns one scope, size, shuffle and revision");
        check(stale.words.stream().allMatch(w->w.level.equals("N4"))&&
                ScopeMemory.group(p,selected).isEmpty(),"Old results cannot initialize another partition");
        StudySession actual=StudySession.load(store,p);
        check(actual.base.equals(selected)&&actual.words.size()==13&&!actual.shuffle&&actual.groupRevision==9,
                "New scope loads independent settings");
        check(actual.group.plan.size()==store.scalar("SELECT count(*) FROM words WHERE level='N5'"),
                "No stale ids in the new partition");
        StudySession.next(store,p);
        check(StudySession.load(store,p).group.page==1,"Next group advances current scope only");
        p.data.edit().clear().commit();
    }
    private void review(Context c,WordStore store,Prefs p)throws Exception{
        List<Word> words=store.words("N5","","all",false,false,3);
        Word a=words.get(0),b=words.get(1),d=words.get(2);
        for(Word w:words)store.favorite(w,true);
        p.data.edit().putString("studyMode","favorites").putBoolean("reviewAutoSpeak",false).apply();
        String scope=new StudySession.Selection(p).reviewScope();
        ReviewDraft saved=new ReviewDraft(scope,"TASK",false,Arrays.asList(a.id,b.id,d.id));
        saved.revealed=true;
        store.startDraft(saved);
        // Bind the normal UI to our isolated store only for this disposable test.
        Field singleton=WordStore.class.getDeclaredField("instance");
        singleton.setAccessible(true);
        Object previous=singleton.get(null);
        try {
            singleton.set(null,store);
            ui(()->{
                Ui.applyTheme(c);
                flow=new ReviewFlow(c,new LinearLayout(c),"TASK",new ReviewFlow.Host(){
                    public void exit(){}
                    public void transfer(){}
                    public boolean prepareAudio(){return false;}
                    public boolean visible(){return true;}
                    public boolean overlay(){return true;}
                },true);
            });
            ReviewDraft initial=awaitDraft(a.id,3);
            check(initial.revealed,"Initial answer is visible");
            store.favorite(a,false);
            ui(()->{flow.recheckEligibility();flow.recheckEligibility();});
            ReviewDraft trimmed=awaitDraft(b.id,2);
            check(saved.token.equals(trimmed.token)&&!trimmed.revealed,
                    "Removing current favorite hides answer and preserves batch");
            p.put("focusNewTarget",1);
            ui(flow::recheckEligibility);
            ReviewDraft shorter=awaitDraft(b.id,1);
            check(trimmed.token.equals(shorter.token),"Quota change trims only pending new words");
            check(store.scalar("SELECT COUNT(*) FROM reviews")==0,"No automatic grade on refresh");
            check(p.data.getString("currentId","").isEmpty(),"Review does not write browse cursor");
        } finally {
            ui(()->{if(flow!=null)flow.close();});
            Async.IO.submit(()->{}).get(10,TimeUnit.SECONDS);
            singleton.set(null,previous);
        }
    }
    private void ui(Runnable work) {
        Throwable[] error={null};
        runOnMainSync(()->{try{work.run();}catch(Throwable e){error[0]=e;}});
        if(error[0]!=null)throw new AssertionError(error[0]);
    }
    private ReviewDraft awaitDraft(String expected,int count)throws Exception{
        long until=SystemClock.elapsedRealtime()+15000;
        String[] state={null};
        Field busy=ReviewFlow.class.getDeclaredField("busy");busy.setAccessible(true);
        while(SystemClock.elapsedRealtime()<until){
            ui(()->{try{state[0]=busy.getBoolean(flow)?null:flow.snapshot();}
                catch(Exception e){throw new AssertionError(e);}});
            if(state[0]!=null&&!state[0].equals("{}")){
                ReviewDraft d=ReviewDraft.parse(state[0]);
                if(expected.equals(d.session.current())&&d.session.queue.size()==count)return d;
            }
            SystemClock.sleep(30);
        }
        throw new AssertionError("Review refresh timed out, state "+state[0]);
    }
    private void recovery(Context c,WordStore store,Prefs p,SQLiteDatabase db)throws Exception{
        File pending=new File(c.getFilesDir(),"restore-"+Integer.toHexString(
                c.getDatabasePath("cijian.db").getAbsolutePath().hashCode())+"-pending.json");
        p.put("wordSize",29);
        JSONObject incoming=new JSONObject(store.backup());
        incoming.getJSONObject("preferences").put("wordSize",21);
        RestoreSafety.apply(c,store,incoming.toString(),true,true);
        check(p.wordSize()==21&&RestoreSafety.available(c)&&!RestoreSafety.needsRecovery(c),
                "Successful restore publishes only a committed snapshot");
        JSONObject broken=new JSONObject(incoming.toString());
        broken.getJSONArray("progress").put(new JSONObject().put("id","rejected-row")
                .put("favorite",0).put("familiar",0).put("seen",0).put("last_seen",0));
        db.execSQL("CREATE TEMP TRIGGER reject_row BEFORE INSERT ON progress WHEN NEW.id='rejected-row' "+
                "BEGIN SELECT RAISE(ABORT,'isolated restore failure'); END");
        boolean failed=false;
        try{RestoreSafety.apply(c,store,broken.toString(),true,true);}
        catch(android.database.sqlite.SQLiteException expected){failed=true;}
        check(failed&&p.wordSize()==21&&!RestoreSafety.needsRecovery(c),
                "Database failure rolls back the new attempt");
        RestoreSafety.undo(c,store);
        check(p.wordSize()==29&&!RestoreSafety.available(c)&&store.draft("TASK")!=null,
                "Failed second import leaves the first undo point intact");
        String before=store.localSnapshot();
        Files.write(pending.toPath(),before.getBytes(StandardCharsets.UTF_8));
        p.put("wordSize",20);
        RestoreSafety.recover(c,store);
        check(p.wordSize()==29&&!pending.exists(),"Pending pre-image recovers after interruption");
        RestoreSafety.apply(c,store,incoming.toString(),true,true);
        Files.write(pending.toPath(),"{}".getBytes(StandardCharsets.UTF_8));
        RestoreSafety.recover(c,store);
        check(p.wordSize()==29&&!pending.exists(),"Old journal format still recovers");
        Files.write(pending.toPath(),"{".getBytes(StandardCharsets.UTF_8));
        boolean blocked=false;
        try{RestoreSafety.recover(c,store);}catch(IllegalStateException expected){blocked=true;}
        check(blocked&&store.recoveryRequired&&pending.exists(),"Unreadable rollback blocks new work");
        Word w=store.words("N5","","all",false,false,1).get(0);
        boolean refused=false;
        try{store.favorite(w,!w.favorite);}catch(IllegalStateException expected){refused=true;}
        check(refused,"Marks cannot be overwritten silently by deferred recovery");
        Files.write(pending.toPath(),before.getBytes(StandardCharsets.UTF_8));
        RestoreSafety.recover(c,store);
        store.favorite(w,!w.favorite);
        check(!store.recoveryRequired&&!pending.exists()&&store.byId(w.id).favorite==w.favorite,
                "Successful retry restores write access in this process");
    }
}
