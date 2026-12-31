package com.myles.cijian;

import android.app.*;
import android.content.*;
import android.database.sqlite.*;
import android.os.*;
import java.io.*;
import java.nio.file.Files;
import java.util.*;
import java.util.concurrent.*;
import org.json.*;

/** Dedicated emulator only. Pass the pinned deck as a private cache fixture. */
public final class DeckNetworkTests extends Instrumentation {
    private final StringBuilder result=new StringBuilder();
    private boolean live;
    @Override public void onCreate(Bundle args){super.onCreate(args);live=args!=null&&"yes".equals(args.getString("live"));start();}
    private void check(boolean ok,String label){if(!ok)throw new AssertionError(label);result.append("PASS: ").append(label).append('\n');}
    private String request(Context c,WordStore store,boolean scheduled,String tag)throws Exception{
        CountDownLatch done=new CountDownLatch(1);String[] value={""};
        DeckNetwork.request(c,store,scheduled,tag,(status,v)->{value[0]=status;done.countDown();});
        if(!done.await(120,TimeUnit.SECONDS))throw new AssertionError("callback timeout");
        return value[0];
    }
    @Override public void onStart(){
        Bundle output=new Bundle();
        try{
            if(!Build.HARDWARE.equals("ranchu")&&!Build.HARDWARE.equals("goldfish"))throw new AssertionError("Emulator required");
            Context app=getTargetContext();
            File tmp=new File(app.getCacheDir(),"deck-test.db");
            File copy=new File(app.getCacheDir(),"isolated-network.db");
            Context isolated=new ContextWrapper(app){
                @Override public File getDatabasePath(String n){return copy;}
                @Override public SharedPreferences getSharedPreferences(String n,int mode){return app.getSharedPreferences("network-tests",mode);}
            };
            SQLiteDatabase.deleteDatabase(copy);SQLiteDatabase.deleteDatabase(tmp);
            Prefs prefs=new Prefs(isolated);prefs.data.edit().clear().commit();
            java.lang.reflect.Constructor<WordStore> ctor=WordStore.class.getDeclaredConstructor(Context.class);ctor.setAccessible(true);
            WordStore store=ctor.newInstance(isolated);
            java.lang.reflect.Field field=WordStore.class.getDeclaredField("db");field.setAccessible(true);
            SQLiteDatabase db=(SQLiteDatabase)field.get(store);
            try{
                JSONObject original=new JSONObject(store.provenance());
                byte[] bytes=Files.readAllBytes(new File(app.getExternalFilesDir(null),"egg-notes.tsv").toPath());
                check(DeckNetwork.digest(bytes,false).equals(original.getString("source_sha256")),"Pinned TSV digest");
                check(DeckNetwork.validTag("26.11.20")&&!DeckNetwork.validTag("26.02.29")&&!DeckNetwork.validTag("latest"),"Reject unsupported tags");
                check(!DeckNetwork.busy(),"Idle before default-policy check");
                DeckNetwork.request(app,store,true,null,(code,tag)->{throw new AssertionError("Unexpected request");});
                check(!DeckNetwork.busy(),"Default launch stays offline");
                String tag="29.01.01_9";
                String meta=DeckNetwork.convert(bytes,tag,original.getString("commit"),tmp);
                db.execSQL("ATTACH DATABASE ? AS comparison",new Object[]{tmp.getAbsolutePath()});
                check(store.scalar("SELECT COUNT(*) FROM (SELECT * FROM words EXCEPT SELECT * FROM comparison.words)")==0,"Every Android-converted row matches the shipped Python conversion");
                db.execSQL("DETACH DATABASE comparison");
                Word w=store.words("N5","","all",false,false,1).get(0);
                store.seen(w);store.favorite(w,true);store.rate(w,2,System.currentTimeMillis());
                if(live){
                    String actual=request(app,store,false,null);
                    check(actual.equals("current"),"Live upstream metadata matches bundled version ("+actual+")");
                    db.execSQL("UPDATE meta SET value=? WHERE key='provenance'",new Object[]{original.put("release","26.09.06").toString()});
                    check(request(app,store,false,null).equals("available"),"An older fixture prompts rather than updating automatically");
                    check(request(app,store,false,DeckNetwork.PIN).equals("updated"),"Manual download installed after blob, license and ID checks");
                    if(DeckNetwork.unmetered(app)){
                        db.execSQL("UPDATE meta SET value=? WHERE key='provenance'",new Object[]{original.toString()});
                        SharedPreferences local=new Prefs(app).data;
                        try{
                            local.edit().putString("deck.policy","auto").remove("deck.last").commit();
                            check(request(app,store,true,null).equals("updated"),"Opt-in unmetered automatic download");
                        }finally{local.edit().remove("deck.policy").remove("deck.last").remove("deck.available").commit();}
                    }
                }
                store.installOnline(tmp,meta);
                DeckUpdater.install(isolated,db);
                check(DeckNetwork.installed(store).equals(tag),"Reopening cannot downgrade a newer downloaded deck");
                check(store.byId(w.id).favorite&&store.scalar("SELECT count(*) FROM reviews")==1&&store.scalar("SELECT count(*) FROM encounters")==1,"Records survive online update");
                try{store.installOnline(tmp,meta);throw new AssertionError("Duplicate release accepted");}catch(IllegalArgumentException expected){}
                SQLiteDatabase foreign=SQLiteDatabase.openDatabase(tmp.getPath(),null,SQLiteDatabase.OPEN_READWRITE);
                String next=new JSONObject(meta).put("release","29.01.01_10").toString();
                foreign.execSQL("DELETE FROM words WHERE id=?",new Object[]{w.id});foreign.execSQL("UPDATE meta SET value=?",new Object[]{next});foreign.close();
                try{store.installOnline(tmp,next);throw new AssertionError("Missing ID accepted");}catch(IOException expected){}
                check(store.byId(w.id).favorite&&DeckNetwork.installed(store).equals(tag),"A truncated download cannot silently remove a word");
                JSONObject smaller=new JSONObject(next);
                smaller.put("total",smaller.getInt("total")-1);
                JSONObject counts=smaller.getJSONObject("counts");counts.put("N5",counts.getInt("N5")-1);
                try(SQLiteDatabase edited=SQLiteDatabase.openDatabase(tmp.getPath(),null,SQLiteDatabase.OPEN_READWRITE)){
                    edited.execSQL("UPDATE meta SET value=? WHERE key='provenance'",new Object[]{smaller.toString()});
                }
                store.installOnline(tmp,smaller.toString());
                check(store.byId(w.id)==null&&store.archiveWords("ALL","ALL","","favorites",3).get(0).id.equals(w.id),"Validated removal moves the favorite to the archive");
                check(store.scalar("SELECT count(*) FROM reviews")==1&&store.scalar("SELECT count(*) FROM encounters")==1,"Removal preserves schedule and history");
                SQLiteDatabase.deleteDatabase(tmp);
                tag="29.01.01_11";
                String returned=DeckNetwork.convert(bytes,tag,original.getString("commit"),tmp);
                store.installOnline(tmp,returned);
                check(store.byId(w.id).favorite&&store.scalar("SELECT COUNT(*) FROM retired_words WHERE id=?",w.id)==0,"A returning ID regains its favorite without a duplicate");
                check(store.scalar("SELECT count(*) FROM reviews")==1&&store.scalar("SELECT count(*) FROM encounters")==1,"Reactivation preserves the original reviews and history");
                SQLiteDatabase.deleteDatabase(tmp);
                try{DeckNetwork.convert(new byte[]{65,66},tag,"broken",tmp);throw new AssertionError("Malformed file accepted");}catch(IllegalArgumentException expected){}
                check(DeckNetwork.installed(store).equals(tag),"Malformed download leaves original database unchanged");
            }finally{db.close();SQLiteDatabase.deleteDatabase(tmp);SQLiteDatabase.deleteDatabase(copy);}
            output.putString("stream",result.toString());finish(Activity.RESULT_OK,output);
        }catch(Throwable failure){
            output.putString("stream",result+"FAIL: "+android.util.Log.getStackTraceString(failure));finish(Activity.RESULT_CANCELED,output);
        }
    }
}
