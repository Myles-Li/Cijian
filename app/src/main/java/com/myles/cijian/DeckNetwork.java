package com.myles.cijian;

import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteStatement;
import android.net.ConnectivityManager;
import org.json.*;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.LocalDate;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.regex.*;
import javax.net.ssl.HttpsURLConnection;

/** Only fetch release metadata and text from the fixed upstream. Never load remote SQL or executable content. */
final class DeckNetwork {
    static final String PIN="26.11.20";
    static final String MANUAL="manual", ASK="ask", AUTO="auto";
    private static final String REPO="5mdld/anki-jlpt-decks";
    private static final String API="https://api.github.com/repos/"+REPO;
    private static final String RAW="https://raw.githubusercontent.com/"+REPO+"/";
    private static final int MAX=24*1024*1024;
    private static final ExecutorService WORK=Executors.newSingleThreadExecutor();
    private static final AtomicBoolean BUSY=new AtomicBoolean();
    private static final Pattern LEVEL=Pattern.compile("::[1-5]-(N[1-5])(?:$|::)");
    private static final Pattern GUID=Pattern.compile("[0-9a-fA-F]{8}(?:-[0-9a-fA-F]{4}){3}-[0-9a-fA-F]{12}");
    private static final Pattern RUBY=Pattern.compile(" *([一-龯々﨑]+)\\[[ぁ-んー]+\\]");
    private static final Pattern SOUND=Pattern.compile("\\[sound:[^\\]]+\\]");
    private static final Pattern HTML=Pattern.compile("<[^>]+>");
    private static final Pattern BREAK=Pattern.compile("<br\\s*/?>|</div>|</p>",Pattern.CASE_INSENSITIVE);

    interface Listener { void result(String status,String version); }
    static String installed(WordStore store){
        try {return new JSONObject(store.provenance()).optString("release",PIN);}
        catch(Exception e){return "";}
    }
    static boolean validTag(String tag){
        if(!tag.matches("\\d{2}\\.\\d{2}\\.\\d{2}"))return false;
        try{LocalDate.parse("20"+tag.replace('.','-'));return true;}catch(Exception invalid){return false;}
    }
    static boolean unmetered(Context c){
        ConnectivityManager cm=c.getSystemService(ConnectivityManager.class);
        return cm!=null&&cm.getActiveNetwork()!=null&&!cm.isActiveNetworkMetered();
    }
    static boolean busy(){return BUSY.get();}
    static void request(Context context,WordStore store,boolean scheduled,String selected,Listener listener){
        Context app=context.getApplicationContext();
        Prefs p=new Prefs(app);
        String policy=p.data.getString("deck.policy",MANUAL);
        long now=System.currentTimeMillis(),last=p.data.getLong("deck.last",0);
        if(scheduled&&(MANUAL.equals(policy)||now>=last&&now-last<86400000L))return;
        if(!BUSY.compareAndSet(false,true))return;
        if(scheduled)p.data.edit().putLong("deck.last",now).apply();
        WORK.execute(()->{
            File tmp=null;
            try{
                if(scheduled&&!policy.equals(p.data.getString("deck.policy",MANUAL))){finish(listener,"cancel","");return;}
                String tag=latest();
                if(scheduled&&!policy.equals(p.data.getString("deck.policy",MANUAL))){finish(listener,"cancel","");return;}
                boolean newer=tag.compareTo(installed(store))>0;
                p.data.edit().putLong("deck.last",now).putString("deck.available",newer?tag:"").apply();
                if(!newer){finish(listener,"current",tag);return;}
                if(selected==null&&!(scheduled&&AUTO.equals(policy)&&unmetered(app))||
                   selected!=null&&!tag.equals(selected)){
                    finish(listener,"available",tag);return;
                }
                if(scheduled&&!policy.equals(p.data.getString("deck.policy",MANUAL))){finish(listener,"cancel","");return;}
                if(StudySurface.active()||FloatService.running){finish(listener,"active",tag);return;}
                tmp=File.createTempFile("deck-import-",".db",app.getCacheDir());
                String provenance=download(app,tag,tmp);
                File incoming=tmp;
                Async.IO.execute(()->{
                    try{
                        if(scheduled&&!AUTO.equals(p.data.getString("deck.policy",MANUAL))){finish(listener,"cancel","");return;}
                        if(StudySurface.active()||FloatService.running){finish(listener,"active",tag);return;}
                        store.installOnline(incoming,provenance);
                        p.data.edit().putString("deck.available","").remove("deck.status").apply();
                        finish(listener,"updated",tag);
                    }catch(Exception invalid){finish(listener,"invalid",tag);}
                    finally{incoming.delete();}
                });
                tmp=null;
            }catch(IOException unavailable){finish(listener,"network","");}
            catch(Exception invalid){finish(listener,"invalid","");}
            finally{if(tmp!=null)tmp.delete();}
        });
    }
    private static void finish(Listener listener,String status,String version){
        Async.MAIN.post(()->{BUSY.set(false);listener.result(status,version);});
    }
    static String latest()throws Exception{
        String tag=object("/releases/latest").getString("tag_name");
        if(!validTag(tag))throw new IllegalArgumentException();
        return tag;
    }
    private static JSONObject object(String path)throws Exception{
        return new JSONObject(new String(get(API+path,1024*1024),StandardCharsets.UTF_8));
    }
    private static byte[] get(String endpoint,int limit)throws IOException{
        HttpsURLConnection conn=(HttpsURLConnection)new URL(endpoint).openConnection();
        conn.setConnectTimeout(10000);conn.setReadTimeout(18000);conn.setUseCaches(false);
        conn.setInstanceFollowRedirects(false);conn.setRequestProperty("User-Agent","Cijian-Android");
        try{
            if(conn.getResponseCode()!=200||conn.getContentLengthLong()>limit)throw new IOException();
            try(InputStream in=conn.getInputStream()){return read(in,limit);}
        }finally{conn.disconnect();}
    }
    private static byte[] read(InputStream in,int limit)throws IOException{
        ByteArrayOutputStream out=new ByteArrayOutputStream();byte[] buf=new byte[32768];int n;
        while((n=in.read(buf))!=-1){if(n>limit-out.size())throw new IOException();out.write(buf,0,n);}
        return out.toByteArray();
    }
    static String digest(byte[] bytes,boolean git)throws Exception{
        MessageDigest md=MessageDigest.getInstance(git?"SHA-1":"SHA-256");
        if(git)md.update(("blob "+bytes.length+"\0").getBytes(StandardCharsets.US_ASCII));
        StringBuilder hex=new StringBuilder();
        for(byte b:md.digest(bytes))hex.append(Integer.toHexString(256+(b&255)).substring(1));
        return hex.toString();
    }
    static String download(Context app,String tag,File tmp)throws Exception{
        if(!validTag(tag))throw new IllegalArgumentException();
        JSONObject ref=object("/git/ref/tags/"+tag).getJSONObject("object");
        if("tag".equals(ref.getString("type"))&&ref.getString("sha").matches("[0-9a-f]{40}"))
            ref=object("/git/tags/"+ref.getString("sha")).getJSONObject("object");
        String commit=ref.getString("sha");
        if(!"commit".equals(ref.getString("type"))||!commit.matches("[0-9a-f]{40}"))throw new IllegalArgumentException();
        try(InputStream in=app.getAssets().open("eggrolls-LICENSE.txt")){
            if(!Arrays.equals(read(in,128*1024),get(RAW+commit+"/LICENSE",128*1024)))throw new IllegalArgumentException();
        }
        JSONObject descriptor=object("/contents/deck-source/notes.csv?ref="+commit);
        int size=descriptor.getInt("size");
        if(size<=0||size>MAX)throw new IllegalArgumentException();
        byte[] data=get(RAW+commit+"/deck-source/notes.csv",MAX);
        if(size!=data.length||!digest(data,true).equals(descriptor.getString("sha")))throw new IllegalArgumentException();
        return convert(data,tag,commit,tmp);
    }
    private static String clean(String field){
        if(field.contains("[sound:"))field=SOUND.matcher(field).replaceAll("");
        if(field.contains("<"))field=HTML.matcher(BREAK.matcher(field).replaceAll("\n")).replaceAll("");
        return field.replace("&nbsp;"," ").replace('\u00a0',' ').replace("&lt;","<").replace("&gt;",">")
            .replace("&quot;","\"").replace("&#39;","'").replace("&amp;","&").trim();
    }
    static String convert(byte[] bytes,String tag,String commit,File tmp)throws Exception{
        String sha=digest(bytes,false);
        try(BufferedReader in=new BufferedReader(new InputStreamReader(new ByteArrayInputStream(bytes),StandardCharsets.UTF_8.newDecoder()));
            SQLiteDatabase db=SQLiteDatabase.openOrCreateDatabase(tmp,null)){
            db.execSQL("CREATE TABLE words(id TEXT PRIMARY KEY,word TEXT,reading TEXT,meaning TEXT,traditional TEXT,example TEXT,example_meaning TEXT,note TEXT,pitch TEXT,pos TEXT,level TEXT,rank REAL,category TEXT)");
            db.execSQL("CREATE TABLE meta(key TEXT PRIMARY KEY,value TEXT)");
            db.beginTransaction();
            try(SQLiteStatement insert=db.compileStatement("INSERT INTO words VALUES(?,?,?,?,?,?,?,?,?,?,?,?,?)")){
                int count=0;String line;JSONObject counts=new JSONObject();
                String[] headers={"#separator:Tab","#html:true","#notetype column:1","#deck column:2","#tags column:39"};
                for(String header:headers)if(!header.equals(in.readLine()))throw new IllegalArgumentException();
                while((line=in.readLine())!=null){
                    if(line.length()>16384||line.indexOf('\0')>=0||line.contains("\t\"")||++count>50000)throw new IllegalArgumentException();
                    String[] f=line.split("\t",-1);
                    if(f.length!=39||!GUID.matcher(f[2]).matches())throw new IllegalArgumentException();
                    Matcher m=LEVEL.matcher(f[1]);if(!m.find())throw new IllegalArgumentException();
                    String level=m.group(1),category=clean(f[38]);
                    int bands=(category.contains("高频")?1:0)+(category.contains("中频")?1:0)+(category.contains("低频")?1:0);
                    if(bands!=("N4".equals(level)||"N5".equals(level)?0:1))throw new IllegalArgumentException();
                    String word=RUBY.matcher(clean(f[3])).replaceAll("$1");
                    String[] values={f[2],word,clean(f[6]),clean(f[7]),clean(f[8]),clean(f[12]),clean(f[14]),clean(f[9]),clean(f[4]),clean(f[5]),level};
                    if(word.contains("[")||word.contains("]"))throw new IllegalArgumentException();
                    for(int i=0;i<values.length;i++){
                        if(values[i].isEmpty()&&i!=4&&i!=7&&i!=8)throw new IllegalArgumentException();
                        insert.bindString(i+1,values[i]);
                    }
                    double rank;try{rank=Double.parseDouble(f[35]);}catch(NumberFormatException ex){rank=999999;}
                    if(!Double.isFinite(rank))throw new IllegalArgumentException();
                    insert.bindDouble(12,rank);insert.bindString(13,category);insert.executeInsert();
                    counts.put(level,counts.optInt(level,0)+1);
                }
                if(counts.length()!=5)throw new IllegalArgumentException();
                String meta=new JSONObject().put("release",tag).put("commit",commit).put("source_sha256",sha)
                    .put("author","egg rolls").put("repository","https://github.com/"+REPO)
                    .put("license","CC BY-NC 4.0").put("format_revision",2).put("total",count).put("counts",counts).toString();
                db.execSQL("INSERT INTO meta VALUES('provenance',?)",new Object[]{meta});
                db.setTransactionSuccessful();return meta;
            }finally{db.endTransaction();}
        }
    }
    private DeckNetwork(){}
}
