package com.myles.cijian;

import android.app.Activity;
import android.app.Instrumentation;
import android.content.Context;
import android.content.ContextWrapper;
import android.content.SharedPreferences;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.os.Build;
import android.os.Bundle;
import java.io.File;
import java.io.IOException;
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.util.*;
import org.json.JSONArray;
import org.json.JSONObject;

/** Offline upgrade/restore regression. Only run on a disposable AVD with -e disposable yes. */
public final class RetiredWordTests extends Instrumentation {
    // The previous deck had two different entries written ミス. Only the "Miss" sense was removed.
    private static final String MISS="0ca2b630-2ed7-11ef-a183-99ad05e145f0";
    private static final String MISTAKE="0b96f7ba-2ed7-11ef-a183-99ad05e145f0";
    private static final String ONE="0cf8b148-2ed7-11ef-a183-99ad05e145f0";
    private static final String GROUP=MISS+"\n"+MISTAKE+"\n"+ONE;
    private static final String[] HISTORY={"progress","encounters","exposures","reviews",
            "review_started","review_days","weak_words","mark_changes"};
    private final StringBuilder report=new StringBuilder();
    private boolean disposable;

    @Override public void onCreate(Bundle args){
        super.onCreate(args);
        disposable=args!=null&&"yes".equals(args.getString("disposable"));
        start();
    }
    private static void require(boolean ok,String label){if(!ok)throw new AssertionError(label);}

    // Never use WordStore.get(), the app's preferences, or the real deck-update / recovery paths.
    private static final class Fixture extends ContextWrapper implements AutoCloseable {
        final String name="retired-test-"+UUID.randomUUID();
        final File dir;
        WordStore store;
        SQLiteDatabase db;
        Fixture(Context app)throws IOException{
            super(app);
            dir=new File(app.getCacheDir(),name);
            if(!dir.mkdir())throw new IOException("Cannot create isolated test directory");
        }
        @Override public Context getApplicationContext(){return this;}
        @Override public File getDatabasePath(String ignored){return new File(dir,"fixture.db");}
        @Override public File getCacheDir(){return dir;}
        @Override public File getFilesDir(){return dir;}
        @Override public SharedPreferences getSharedPreferences(String ignored,int mode){
            return getBaseContext().getSharedPreferences(name,Context.MODE_PRIVATE);
        }
        void open()throws Exception{
            if(db!=null)db.close();
            Constructor<WordStore> ctor=WordStore.class.getDeclaredConstructor(Context.class);
            ctor.setAccessible(true);
            store=ctor.newInstance(this);
            Field field=WordStore.class.getDeclaredField("db");
            field.setAccessible(true);
            db=(SQLiteDatabase)field.get(store);
        }
        @Override public void close(){
            if(db!=null&&db.isOpen())db.close();
            getBaseContext().deleteSharedPreferences(name);
            SQLiteDatabase.deleteDatabase(getDatabasePath("fixture.db"));
            File[] leftovers=dir.listFiles();
            if(leftovers!=null)for(File file:leftovers)if(file.isFile())file.delete();
            dir.delete();
        }
    }

    // Read committed data independently of JSON serialization, including all 64-bit timestamps.
    private static Map<String,List<List<String>>> history(SQLiteDatabase db){
        Map<String,List<List<String>>> snapshot=new LinkedHashMap<>();
        for(String table:HISTORY){
            List<List<String>> rows=new ArrayList<>();
            try(Cursor c=db.rawQuery("SELECT * FROM "+table+" ORDER BY 1,2",null)){
                while(c.moveToNext()){
                    List<String> row=new ArrayList<>();
                    for(int i=0;i<c.getColumnCount();i++)row.add(c.getString(i));
                    rows.add(row);
                }
            }
            require(!rows.isEmpty(),"Missing fixture history in "+table);
            snapshot.put(table,rows);
        }
        return snapshot;
    }
    private static Set<String> ids(List<Word> words){
        Set<String> ids=new HashSet<>();
        for(Word word:words)require(ids.add(word.id),"Duplicate ID "+word.id);
        return ids;
    }
    private static String legacyBackup(Fixture f)throws Exception{
        SQLiteDatabase db=f.db;
        WordStore store=f.store;
        // Model the old schema with the actual retired rows. The unchanged part uses the new asset.
        db.execSQL("INSERT INTO words SELECT * FROM retired_words");
        db.execSQL("DELETE FROM retired_words");
        JSONObject old=new JSONObject(store.provenance());
        old.remove("release");
        old.put("commit","bfcaf2f3829b6aef38bf4eff967f974bf32b2dc2")
                .put("source_sha256","17c32c97428cdae022174928c7440a41b22cbb9e28c2ffbe53b7c61783132435")
                .put("format_revision",2).put("total",store.scalar("SELECT count(*) FROM words"));
        db.execSQL("UPDATE meta SET value=? WHERE key='provenance'",new Object[]{old.toString()});
        Word miss=store.byId(MISS),one=store.byId(ONE);
        require(miss!=null&&one!=null&&miss.meaning.contains("小姐"),"Old Miss fixture");
        long now=System.currentTimeMillis();
        store.seen(miss);store.seen(miss);store.favorite(miss,true);store.familiar(miss,true);
        store.rate(miss,0,now-2*86400000L);store.rate(miss,0,now);
        store.seen(one);store.rate(one,2,now);
        require(store.weak(Collections.singletonList(miss),0).contains(MISS),"Two forgotten dates");
        require(new Prefs(f).data.edit().putString("groupMode","CUSTOM").putString("customWords",GROUP)
                .putBoolean("hideFamiliar",false).commit(),"Persist custom group");
        JSONObject legacy=new JSONObject(store.backup());
        legacy.remove("retired_words");
        db.execSQL("DROP TABLE retired_words");
        String json=legacy.toString();
        BackupPreview.inspect(json);
        return json;
    }

    private void verify(Fixture f,String phase,Set<String> archive,Map<String,List<List<String>>> expected)throws Exception{
        WordStore s=f.store;
        require("26.12.22_5".equals(DeckNetwork.PIN)&&DeckNetwork.PIN.equals(new JSONObject(s.provenance()).getString("release")),
                phase+" did not install the pinned release");
        require(s.scalar("SELECT count(*) FROM words")==11055&&s.byId(MISS)==null,phase+" active deck");
        require(s.scalar("SELECT count(*) FROM retired_words JOIN words USING(id)")==0,phase+" overlapping IDs");
        require(ids(s.archiveWords("ALL","ALL","","all",0)).equals(archive),phase+" changed archive membership");
        Map<String,List<List<String>>> actual=history(f.db);
        for(String table:HISTORY)require(expected.get(table).equals(actual.get(table)),phase+" changed "+table);
        Word current=s.byId(MISTAKE);
        require(current!=null&&"ミス".equals(current.word)&&!current.favorite&&!current.familiar
                &&s.scalar("SELECT count(*) FROM progress WHERE id=?",MISTAKE)==0,phase+" merged homographs");
        for(String mode:new String[]{"favorites","familiar"}){
            List<Word> found=s.archiveWords("N2","HIGH","ミス",mode,10);
            require(found.size()==1&&MISS.equals(found.get(0).id)&&found.get(0).meaning.contains("小姐")
                    &&found.get(0).favorite&&found.get(0).familiar,phase+" missing archived "+mode);
            require(s.words("ALL","",mode,false,false,1).isEmpty(),phase+" leaked "+mode+" into current deck");
        }
        Prefs prefs=new Prefs(f);
        List<Word> range=StudySession.range(s,prefs);
        require(GROUP.equals(prefs.data.getString("customWords",""))&&ids(range).equals(new HashSet<>(Arrays.asList(ONE,MISTAKE))),
                phase+" custom selection or active range changed");
        require(s.firstPass(range,20).encountered==1&&s.tasks(range,System.currentTimeMillis()).introduced==1
                &&s.weak(range,0).isEmpty(),phase+" archived history leaked into active study");
        report.append("PASS: ").append(phase).append(" (221 archived IDs, 8 history tables, marks and active range)\n");
    }

    private void runChecks()throws Exception{
        String legacy,modern;
        Set<String> archive;
        Map<String,List<List<String>>> expected;
        try(Fixture upgrade=new Fixture(getTargetContext())){
            upgrade.open();
            archive=ids(upgrade.store.archiveWords("ALL","ALL","","all",0));
            require(archive.size()==221&&archive.contains(MISS)&&!archive.contains(MISTAKE),"Bundled archive");
            legacy=legacyBackup(upgrade);
            expected=history(upgrade.db);
            upgrade.open(); // Real WordStore constructor -> DeckUpdater.install, no direct updater calls.
            verify(upgrade,"Old database without archive table",archive,expected);
            upgrade.open();
            verify(upgrade,"Second open",archive,expected);
            modern=upgrade.store.portableBackup();
            require(new JSONObject(modern).getJSONArray("retired_words").length()==221,"Export all archived entries");
        }
        try(Fixture clean=new Fixture(getTargetContext())){
            clean.open();
            require(clean.store.scalar("SELECT count(*) FROM progress")==0,"Fresh install");
            for(int n=1;n<=2;n++){
                clean.store.restore(legacy);
                verify(clean,"Legacy JSON restore "+n,archive,expected);
            }
        }
        try(Fixture other=new Fixture(getTargetContext())){
            other.open();
            // Emulate a device missing one newer archived entry, with a local edit on another.
            String otherId=Collections.min(archive);
            if(otherId.equals(MISS))otherId=Collections.max(archive);
            other.db.execSQL("DELETE FROM retired_words WHERE id=?",new Object[]{MISS});
            other.db.execSQL("UPDATE retired_words SET meaning=? WHERE id=?",new Object[]{"本机释义",otherId});
            for(int n=1;n<=2;n++){
                other.store.restore(modern);
                verify(other,"Archive JSON restore "+n,archive,expected);
                require(other.store.scalar("SELECT count(*) FROM retired_words WHERE id=? AND meaning=?",otherId,"本机释义")==1,
                        "Backup overwrote local archive");
            }
            Word miss=other.store.archiveWords("ALL","ALL","","favorites",1).get(0);
            other.store.favorite(miss,false);
            other.store.restore(legacy);
            other.store.restore(modern);
            require(other.store.archiveWords("ALL","ALL","","favorites",1).isEmpty()
                    &&other.store.scalar("SELECT count(*) FROM progress WHERE id=? AND favorite=0 AND familiar=1",MISS)==1,
                    "Old backups resurrected an explicitly removed favorite");
            report.append("PASS: Local definitions and newer mark timestamps win\n");
            // A later deck may retire IDs that have never been part of this installation.
            JSONObject incoming=new JSONObject(modern);
            JSONArray rows=incoming.getJSONArray("retired_words");
            String futureId=UUID.randomUUID().toString();
            JSONObject future=new JSONObject(rows.getJSONObject(0).toString())
                    .put("id",futureId).put("meaning","新版归档测试词");
            String beforeImport=other.store.localSnapshot();
            rows.put(future);
            other.store.restore(incoming.toString());
            other.store.restore(incoming.toString());
            require(other.store.byId(futureId)==null&&other.store.scalar("SELECT count(*) FROM retired_words")==222
                    &&other.store.scalar("SELECT count(*) FROM retired_words WHERE id=? AND meaning=?",futureId,"新版归档测试词")==1,
                    "New archive record duplicated, lost or promoted to active study");
            JSONArray exported=new JSONObject(other.store.portableBackup()).getJSONArray("retired_words");
            int matches=0;
            for(int i=0;i<exported.length();i++){
                JSONObject row=exported.getJSONObject(i);
                if(!futureId.equals(row.getString("id")))continue;
                matches++;
                for(Iterator<String> keys=future.keys();keys.hasNext();){
                    String key=keys.next();
                    require(future.get(key).equals(row.get(key)),"Archive field changed on re-export: "+key);
                }
            }
            require(matches==1,"Expected exactly one new entry after re-export");
            report.append("PASS: An unfamiliar archived UUID survives two imports and re-export\n");
            other.store.exactRestore(beforeImport);
            require(other.store.scalar("SELECT count(*) FROM retired_words WHERE id=?",futureId)==0,"Same-release undo kept imported-only words");
            other.store.restore(incoming.toString());
            JSONObject upgraded=new JSONObject(other.store.provenance()).put("release","29.01.01");
            other.db.execSQL("UPDATE meta SET value=? WHERE key='provenance'",new Object[]{upgraded.toString()});
            other.store.exactRestore(beforeImport);
            require(other.store.scalar("SELECT count(*) FROM retired_words WHERE id=?",futureId)==1,
                    "Undo after an update must not erase later archive entries");
            report.append("PASS: Undo distinguishes same-deck imports from later archive entries\n");
        }
    }

    @Override public void onStart(){
        Bundle out=new Bundle();
        try{
            require(disposable&&("ranchu".equals(Build.HARDWARE)||"goldfish".equals(Build.HARDWARE)),
                    "Requires a disposable AVD and -e disposable yes");
            runChecks();
            out.putString("stream",report.toString());finish(Activity.RESULT_OK,out);
        }catch(Throwable error){
            out.putString("stream",report+"FAIL: "+android.util.Log.getStackTraceString(error));
            finish(Activity.RESULT_CANCELED,out);
        }
    }
}
