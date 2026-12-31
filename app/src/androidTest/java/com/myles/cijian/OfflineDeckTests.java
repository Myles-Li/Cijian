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
import java.io.*;
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.util.*;
import java.util.zip.*;
import org.json.JSONObject;

/** Requires -e disposable yes and an unmodified offline-deck.zip in the target app's external files. */
public final class OfflineDeckTests extends Instrumentation {
    private static final String[] FILES={"release.txt","release.sig","LICENSE","notes.csv"};
    private final StringBuilder report=new StringBuilder();
    private boolean disposable;

    @Override public void onCreate(Bundle args){
        super.onCreate(args);
        disposable=args!=null&&"yes".equals(args.getString("disposable"));
        start();
    }
    private static void require(boolean ok,String why){if(!ok)throw new AssertionError(why);}
    private void pass(String what){report.append("PASS: ").append(what).append('\n');}

    // Only the external fixture is shared, read-only. The store, journal and update files are private.
    private static final class Sandbox extends ContextWrapper implements AutoCloseable {
        final String name="offline-test-"+UUID.randomUUID();
        final File dir;
        SQLiteDatabase db;
        Sandbox(Context app)throws IOException{
            super(app);
            dir=new File(app.getCacheDir(),name);
            if(!dir.mkdir())throw new IOException("Cannot create isolated test directory");
        }
        @Override public Context getApplicationContext(){return this;}
        @Override public File getCacheDir(){return dir;}
        @Override public File getFilesDir(){return dir;}
        @Override public File getDatabasePath(String ignored){return new File(dir,"store.db");}
        @Override public SharedPreferences getSharedPreferences(String ignored,int mode){
            return getBaseContext().getSharedPreferences(name,Context.MODE_PRIVATE);
        }
        WordStore open()throws Exception{
            if(db!=null)db.close();
            Constructor<WordStore> ctor=WordStore.class.getDeclaredConstructor(Context.class);
            ctor.setAccessible(true);
            WordStore store=ctor.newInstance(this);
            Field field=WordStore.class.getDeclaredField("db");
            field.setAccessible(true);
            db=(SQLiteDatabase)field.get(store);
            return store;
        }
        @Override public void close(){
            if(db!=null&&db.isOpen())db.close();
            getBaseContext().deleteSharedPreferences(name);
            File[] files=dir.listFiles();
            if(files!=null)for(File file:files)if(file.isFile())file.delete();
            dir.delete();
        }
    }

    private static OfflineDeck read(Context context,File file)throws Exception{
        try(InputStream in=new BufferedInputStream(new FileInputStream(file))){
            return OfflineDeck.read(context,in);
        }
    }
    private void reject(Context context,File file,String scenario)throws Exception{
        try(InputStream in=new BufferedInputStream(new FileInputStream(file))){
            try{OfflineDeck.read(context,in);}
            catch(Exception expected){
                // Accidental runtime crashes are not validation.
                if(expected instanceof RuntimeException&&!(expected instanceof IllegalArgumentException)
                        &&!(expected instanceof SecurityException))throw expected;
                pass("Rejected "+scenario);
                return;
            }
        }
        throw new AssertionError("Accepted "+scenario);
    }

    // Repackage each negative case with fresh ZIP checksums to exercise the content checks.
    private static void pack(File out,Map<String,byte[]> entries,String... order)throws IOException{
        try(ZipOutputStream zip=new ZipOutputStream(new BufferedOutputStream(new FileOutputStream(out)))){
            zip.setLevel(Deflater.BEST_SPEED);
            for(String name:order){
                zip.putNextEntry(new ZipEntry(name));
                zip.write(entries.get(name));
                zip.closeEntry();
            }
        }
    }
    private void checkPackage(Sandbox box,File sample,OfflineDeck data)throws Exception{
        Map<String,byte[]> entries=new LinkedHashMap<>();
        try(ZipInputStream input=new ZipInputStream(new BufferedInputStream(new FileInputStream(sample)))){
            byte[] buffer=new byte[8192];
            for(int i=0;i<3;i++){
                ZipEntry entry=input.getNextEntry();
                require(entry!=null&&FILES[i].equals(entry.getName()),"Unexpected fixture entry");
                ByteArrayOutputStream body=new ByteArrayOutputStream();
                int n;
                while((n=input.read(buffer))!=-1){
                    require(body.size()+n<=256*1024,"Oversized fixture header");
                    body.write(buffer,0,n);
                }
                entries.put(FILES[i],body.toByteArray());
            }
        }
        entries.put("notes.csv",data.notes);
        File test=new File(box.dir,"case.zip");
        pack(test,entries,FILES);
        OfflineDeck control=read(box,test);
        require(data.tag.equals(control.tag)&&data.commit.equals(control.commit)&&Arrays.equals(data.notes,control.notes),
                "Repackaging the same signed files changed the result");
        pass("Original and recompressed packages agree");
        try(RandomAccessFile broken=new RandomAccessFile(test,"rw")){broken.setLength(broken.length()/2);}
        reject(box,test,"truncated ZIP");
        pack(test,entries,"release.txt","release.sig","LICENSE");
        reject(box,test,"missing notes");
        pack(test,entries,"release.sig","release.txt","LICENSE","notes.csv");
        reject(box,test,"wrong entry order");
        entries.put("extra.txt",new byte[]{1});
        pack(test,entries,"release.txt","release.sig","LICENSE","notes.csv","extra.txt");
        reject(box,test,"unexpected fifth entry");
        for(String key:FILES){
            byte[] bytes=entries.get(key);
            require(bytes.length>0,"Empty fixture entry "+key);
            int index=bytes.length/2;
            byte saved=bytes[index];
            try{
                bytes[index]=(byte)(saved=='0'?'1':'0');
                pack(test,entries,FILES);
            }finally{bytes[index]=saved;}
            reject(box,test,"modified "+key);
        }
    }

    private static List<List<String>> history(SQLiteDatabase db){
        List<List<String>> result=new ArrayList<>();
        for(String table:new String[]{"progress","encounters","exposures","reviews","review_started",
                "review_days","weak_words","mark_changes"}){
            try(Cursor c=db.rawQuery("SELECT * FROM "+table+" ORDER BY 1,2",null)){
                require(c.getCount()>0,"No fixture data for "+table);
                while(c.moveToNext()){
                    List<String> row=new ArrayList<>();
                    row.add(table);
                    for(int i=0;i<c.getColumnCount();i++)row.add(c.getString(i));
                    result.add(row);
                }
            }
        }
        return result;
    }
    private void rejectVersion(Sandbox box,WordStore store,File tmp,String meta,String reason)throws Exception{
        String before=store.provenance();
        List<List<String>> records=history(box.db);
        try{
            store.installOnline(tmp,meta);
            throw new AssertionError("Accepted "+reason);
        }catch(IllegalArgumentException expected){
            require(before.equals(store.provenance())&&records.equals(history(box.db)),reason+" changed local data");
            pass("Rejected "+reason+" without changing version or records");
        }
    }
    private void install(Sandbox box,WordStore store,OfflineDeck data)throws Exception{
        SQLiteDatabase db=box.db;
        JSONObject bundled=new JSONObject(store.provenance());
        File tmp=new File(box.dir,"converted.db");
        String meta=DeckNetwork.convert(data.notes,data.tag,data.commit,tmp);
        JSONObject converted=new JSONObject(meta);
        require(bundled.getInt("total")==converted.getInt("total")
                &&bundled.getString("source_sha256").equals(converted.getString("source_sha256")),
                "Offline conversion disagrees with shipped source");
        Word kept=store.words("N5","","all",false,false,1).get(0);
        long now=System.currentTimeMillis();
        store.seen(kept);store.favorite(kept,true);store.familiar(kept,true);store.rate(kept,2,now);
        rejectVersion(box,store,tmp,meta,"same release as bundled deck");

        // Simulate an old installation with a changed definition and a previously active retired ID.
        Word old=store.archiveWords("ALL","ALL","","all",1).get(0);
        db.execSQL("INSERT INTO words SELECT * FROM retired_words WHERE id=?",new Object[]{old.id});
        db.execSQL("DELETE FROM retired_words WHERE id=?",new Object[]{old.id});
        db.execSQL("UPDATE words SET meaning=? WHERE id=?",new Object[]{"旧词库测试释义",kept.id});
        db.execSQL("UPDATE meta SET value=? WHERE key='provenance'",
                new Object[]{new JSONObject(store.provenance()).put("release","26.11.20").toString()});
        store.seen(old);store.favorite(old,true);store.rate(old,0,now-172800000L);store.rate(old,0,now);
        List<List<String>> records=history(db);
        require("26.11.20".equals(DeckNetwork.installed(store))&&store.byId(old.id)!=null
                &&!kept.meaning.equals(store.byId(kept.id).meaning),"Old deck setup");
        store.installOnline(tmp,meta);
        require(data.tag.equals(DeckNetwork.installed(store))&&records.equals(history(db)),
                "Upgrade changed records or failed to update release");
        Word refreshed=store.byId(kept.id);
        require(refreshed.favorite&&refreshed.familiar&&kept.meaning.equals(refreshed.meaning),
                "Definition not refreshed or marks lost");
        require(store.byId(old.id)==null&&store.scalar("SELECT count(*) FROM words")==bundled.getInt("total")
                &&store.scalar("SELECT count(*) FROM retired_words")==bundled.getInt("retired_total")
                &&old.id.equals(store.archiveWords("ALL","ALL","","favorites",1).get(0).id),
                "Retired word not archived with its favorite");
        pass("Offline upgrade refreshed definitions and kept archive plus eight learning tables");
        rejectVersion(box,store,tmp,meta,"repeat installation");
        store=box.open();
        require(data.tag.equals(DeckNetwork.installed(store))&&records.equals(history(box.db))
                &&store.byId(kept.id).favorite&&store.byId(old.id)==null,"Reopen lost records");
        pass("Reopen preserved the installed release and learning records");
    }
    private void runChecks()throws Exception{
        Context app=getTargetContext();
        File external=app.getExternalFilesDir(null);
        require(external!=null,"External fixture directory unavailable");
        File sample=new File(external,"offline-deck.zip");
        require(sample.isFile()&&sample.length()>0,"Supply offline-deck.zip in target external files");
        try(Sandbox box=new Sandbox(app)){
            WordStore store=box.open();
            OfflineDeck data=read(box,sample);
            JSONObject shipped=new JSONObject(store.provenance());
            require(DeckNetwork.PIN.equals(data.tag)&&shipped.getString("commit").equals(data.commit)
                    &&shipped.getString("source_sha256").equals(DeckNetwork.digest(data.notes,false)),
                    "Fixture does not match the pinned release");
            pass("Signed fixture matches bundled release, commit and notes");
            checkPackage(box,sample,data);
            install(box,store,data);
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
