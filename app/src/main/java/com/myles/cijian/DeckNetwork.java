package com.myles.cijian;

import android.content.Context;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteStatement;
import android.net.ConnectivityManager;
import org.json.*;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.regex.*;
import javax.net.ssl.HttpsURLConnection;

/** Only fetch release metadata and text from the fixed upstream. Never load remote SQL or executable content. */
final class DeckNetwork {
    static final String PIN="26.12.22_5";
    private static final String LEGACY_COMMIT="bfcaf2f3829b6aef38bf4eff967f974bf32b2dc2";
    static final String MANUAL="manual", ASK="ask", AUTO="auto";
    private static final String REPO="5mdld/anki-jlpt-decks";
    private static final String API="https://api.github.com/repos/"+REPO;
    private static final String RAW="https://raw.githubusercontent.com/"+REPO+"/";
    static final int MAX=24*1024*1024;
    private static final ExecutorService WORK=Executors.newSingleThreadExecutor();
    private static final AtomicBoolean BUSY=new AtomicBoolean();
    private static final Pattern DECK=Pattern.compile("eggrolls-JLPT10k-v[0-9]+(?:\\.[0-9]+){0,2}");
    private static final Pattern SECTION=Pattern.compile("([1-5])-(N[1-5])(?:::(1-高频|2-中频|3-低频))?");
    private static final Pattern RANK=Pattern.compile("[0-9]+(?:\\.[0-9]+)?");
    private static final Pattern GUID=Pattern.compile("[0-9a-fA-F]{8}(?:-[0-9a-fA-F]{4}){3}-[0-9a-fA-F]{12}");
    private static final Pattern RUBY=Pattern.compile(" *([一-龯々﨑]+)\\[[ぁ-んー]+\\]");
    private static final Pattern SOUND=Pattern.compile("\\[sound:[^\\]]+\\]");
    private static final Pattern HTML=Pattern.compile("<[^>]+>");
    private static final Pattern BREAK=Pattern.compile("<br\\s*/?>|</div>|</p>",Pattern.CASE_INSENSITIVE);

    interface Listener { void result(String status,String version); }
    static String installed(WordStore store){
        try{return versionOf(store.provenance());}
        catch(android.database.sqlite.SQLiteException unavailable){return "";}
    }
    static String versionOf(String provenance){
        if(provenance==null)return "";
        try{
            JSONObject meta=new JSONObject(provenance);
            if(!meta.has("release"))
                return LEGACY_COMMIT.equals(meta.optString("commit",""))?"26.11.20":"";
            String release=meta.optString("release","");
            return validTag(release)?release:"";
        }catch(JSONException malformed){return "";}
    }
    static boolean validTag(String tag){return DeckVersion.valid(tag);}
    static boolean unmetered(Context c){
        ConnectivityManager cm=c.getSystemService(ConnectivityManager.class);
        return cm!=null&&cm.getActiveNetwork()!=null&&!cm.isActiveNetworkMetered();
    }
    private static final class RateLimited extends IOException { }
    static boolean busy(){return BUSY.get();}
    static void request(Context context,WordStore store,boolean scheduled,String selected,Listener listener){
        Context app=context.getApplicationContext();
        Prefs p=new Prefs(app);
        String policy=p.data.getString("deck.policy",MANUAL);
        long now=System.currentTimeMillis(),last=p.data.getLong("deck.last",0);
        if(scheduled&&(!(ASK.equals(policy)||AUTO.equals(policy))||now>=last&&now-last<86400000L))return;
        if(!BUSY.compareAndSet(false,true)){
            // A second manual request must not release the active request's lock.
            if(!scheduled)Async.MAIN.post(()->listener.result("cancel",""));
            return;
        }
        if(scheduled)p.data.edit().putLong("deck.last",now).apply();
        WORK.execute(()->{
            File tmp=null;
            try{
                if(scheduled&&!policy.equals(p.data.getString("deck.policy",MANUAL))){finish(listener,"cancel","");return;}
                String tag=latest();
                if(scheduled&&!policy.equals(p.data.getString("deck.policy",MANUAL))){finish(listener,"cancel","");return;}
                String local=installed(store);
                if(local.isEmpty()&&new JSONObject(store.provenance()).has("release")){
                    finish(listener,"invalid","");return;
                }
                boolean newer=DeckVersion.compare(tag,local)>0;
                p.data.edit().putLong("deck.last",now).putString("deck.available",newer?tag:"").apply();
                if(!newer){finish(listener,"current",local);return;}
                // Unknown provenance requires an explicit choice, never a silent replacement.
                boolean automatic=scheduled&&AUTO.equals(policy)&&validTag(local)&&unmetered(app);
                boolean approved=!scheduled&&tag.equals(selected);
                if(!approved&&!automatic){
                    finish(listener,"available",tag);return;
                }
                if(scheduled&&!policy.equals(p.data.getString("deck.policy",MANUAL))){finish(listener,"cancel","");return;}
                if(StudySurface.active()||FloatService.running){finish(listener,"active",tag);return;}
                tmp=File.createTempFile("deck-import-",".db",app.getCacheDir());
                String provenance=download(app,tag,tmp,scheduled);
                if(provenance==null){
                    finish(listener,AUTO.equals(p.data.getString("deck.policy",MANUAL))?"available":"cancel",tag);
                    return;
                }
                File incoming=tmp;
                Async.IO.execute(()->{
                    try{
                        if(scheduled&&!AUTO.equals(p.data.getString("deck.policy",MANUAL))){finish(listener,"cancel","");return;}
                        if(StudySurface.active()||FloatService.running){finish(listener,"active",tag);return;}
                        if(!local.equals(installed(store))){finish(listener,"cancel","");return;}
                        store.installOnline(incoming,provenance);
                        p.data.edit().putString("deck.available","").remove("deck.status").apply();
                        finish(listener,"updated",tag);
                    }catch(Exception invalid){finish(listener,"invalid",tag);}
                    finally{incoming.delete();}
                });
                tmp=null;
            }catch(RateLimited limit){finish(listener,"limit","");}
            catch(IOException unavailable){finish(listener,"network","");}
            catch(Exception invalid){finish(listener,"invalid","");}
            finally{if(tmp!=null)tmp.delete();}
        });
    }
    // Preview and install share the network updater's lock and the single database writer.
    // Re-read from the provider on confirmation, requiring the exact approved payload.
    static void fromFile(Context context,WordStore store,android.net.Uri uri,String approval,Listener listener){
        if(!BUSY.compareAndSet(false,true)){Async.MAIN.post(()->listener.result("cancel",""));return;}
        Context app=context.getApplicationContext();
        WORK.execute(()->{
            File tmp=null;
            try{
                if(!"content".equals(uri.getScheme()))throw new IOException();
                OfflineDeck data;
                try(InputStream in=app.getContentResolver().openInputStream(uri)){
                    data=OfflineDeck.read(app,in);
                }
                String local=installed(store);
                if(local.isEmpty()&&new JSONObject(store.provenance()).has("release"))
                    throw new IllegalArgumentException();
                if(DeckVersion.compare(data.tag,local)<=0){finish(listener,"not_newer",local);return;}
                String fingerprint=data.tag+"|"+data.commit+"|"+digest(data.notes,false);
                if(approval==null){finish(listener,"preview",fingerprint);return;}
                if(!fingerprint.equals(approval))throw new IllegalArgumentException();
                if(StudySurface.active()||FloatService.running){finish(listener,"active",data.tag);return;}
                tmp=File.createTempFile("deck-import-",".db",app.getCacheDir());
                String provenance=convert(data.notes,data.tag,data.commit,tmp);
                File incoming=tmp;
                Async.IO.execute(()->{
                    try{
                        if(StudySurface.active()||FloatService.running){finish(listener,"active",data.tag);return;}
                        if(!local.equals(installed(store))){finish(listener,"cancel","");return;}
                        store.installOnline(incoming,provenance);
                        android.content.SharedPreferences prefs=new Prefs(app).data;
                        if(DeckVersion.compare(prefs.getString("deck.available",""),data.tag)<=0)
                            prefs.edit().remove("deck.available").apply();
                        prefs.edit().remove("deck.status").apply();
                        finish(listener,"updated",data.tag);
                    }catch(Exception error){finish(listener,"invalid","");}
                    finally{incoming.delete();}
                });
                tmp=null;
            }catch(Exception error){finish(listener,"invalid","");}
            finally{if(tmp!=null)tmp.delete();}
        });
    }
    private static void finish(Listener listener,String status,String version){
        Async.MAIN.post(()->{BUSY.set(false);listener.result(status,version);});
    }
    static String latest()throws Exception{
        JSONObject release=object("/releases/latest");
        String tag=release.getString("tag_name");
        if(!validTag(tag)||release.getBoolean("draft")||release.getBoolean("prerelease"))throw new IllegalArgumentException();
        return tag;
    }
    private static JSONObject object(String path)throws Exception{
        return new JSONObject(new String(get(API+path,1024*1024),StandardCharsets.UTF_8));
    }
    private static byte[] get(String endpoint,int limit)throws IOException{
        return get(endpoint,limit,null);
    }
    private static byte[] get(String endpoint,int limit,android.net.Network network)throws IOException{
        URL url=new URL(endpoint);
        HttpsURLConnection conn=(HttpsURLConnection)(network==null?url.openConnection():network.openConnection(url));
        conn.setConnectTimeout(10000);conn.setReadTimeout(18000);conn.setUseCaches(false);
        conn.setInstanceFollowRedirects(false);conn.setRequestProperty("User-Agent","Cijian-Android");
        try{
            int code=conn.getResponseCode();
            if(code==429||(code==403&&"0".equals(conn.getHeaderField("X-RateLimit-Remaining"))))throw new RateLimited();
            if(code!=200||conn.getContentLengthLong()>limit)throw new IOException();
            try(InputStream in=conn.getInputStream()){return read(in,limit);}
        }finally{conn.disconnect();}
    }
    static byte[] read(InputStream in,int limit)throws IOException{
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
        return download(app,tag,tmp,false);
    }
    private static String download(Context app,String tag,File tmp,boolean scheduled)throws Exception{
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
        long size=descriptor.getLong("size");
        if(size<=0||size>MAX||!"file".equals(descriptor.getString("type"))||
                !"deck-source/notes.csv".equals(descriptor.getString("path")))throw new IllegalArgumentException();
        // Metadata requests may have completed on a different network. Bind only
        // the automatic bulk transfer to the unmetered network we just verified.
        android.net.Network route=null;
        if(scheduled){
            if(!AUTO.equals(new Prefs(app).data.getString("deck.policy",MANUAL)))return null;
            ConnectivityManager cm=app.getSystemService(ConnectivityManager.class);
            if(cm==null||(route=cm.getActiveNetwork())==null)return null;
            android.net.NetworkCapabilities caps=cm.getNetworkCapabilities(route);
            if(caps==null||!caps.hasCapability(android.net.NetworkCapabilities.NET_CAPABILITY_NOT_METERED))return null;
        }
        byte[] data=get(RAW+commit+"/deck-source/notes.csv",MAX,route);
        if(size!=data.length||!digest(data,true).equals(descriptor.getString("sha")))throw new IllegalArgumentException();
        return convert(data,tag,commit,tmp);
    }
    private static String clean(String field){
        if(field.contains("[sound:"))field=SOUND.matcher(field).replaceAll("");
        if(field.contains("<"))field=HTML.matcher(BREAK.matcher(field).replaceAll("\n")).replaceAll("");
        return field.replace("&nbsp;"," ").replace('\u00a0',' ').replace("&lt;","<").replace("&gt;",">")
            .replace("&quot;","\"").replace("&#39;","'").replace("&amp;","&").trim();
    }
    // Both v3.5 and v4 use a deck path plus a separate Anki tag list. Match the
    // one JLPT tag exactly; keep independent tags (敬語, 慣用句, etc.) in category.
    private static final class Layout {
        private final Set<String> sections=new HashSet<>();
        private String prefix,edition;

        String level(String noteType,String path,String tags){
            if(prefix==null){
                if(!DECK.matcher(noteType).matches())throw new IllegalArgumentException();
                prefix=noteType+"::";
            }
            if(!prefix.equals(noteType+"::")||!path.startsWith(prefix))throw new IllegalArgumentException();
            String section=path.substring(prefix.length());
            Matcher match=SECTION.matcher(section);
            if(!match.matches())throw new IllegalArgumentException();
            String level=match.group(2),band=match.group(3);
            int n=level.charAt(1)-'0';
            if(match.group(1).charAt(0)-'0'!=6-n||(n<=3)!=(band!=null))throw new IllegalArgumentException();
            String expected=band==null?section:section.substring(0,4)+"::"+level+band.substring(2);
            boolean classified=false,dated=false;
            for(String token:tags.split("\\s+")){
                if(!token.startsWith(prefix))throw new IllegalArgumentException();
                String suffix=token.substring(prefix.length());
                if(expected.equals(suffix)){
                    if(classified)throw new IllegalArgumentException();
                    classified=true;
                }else if(suffix.startsWith("v")){
                    String date=suffix.substring(1);
                    if(dated||!validTag(date)||edition!=null&&!edition.equals(date))throw new IllegalArgumentException();
                    dated=true;
                    edition=date;
                }else if(suffix.isEmpty()||suffix.contains("::")||Character.isDigit(suffix.charAt(0))||
                        suffix.startsWith("N")||suffix.contains("高频")||suffix.contains("中频")||suffix.contains("低频")){
                    throw new IllegalArgumentException();
                }
            }
            if(!classified||!dated)throw new IllegalArgumentException();
            sections.add(section);
            return level;
        }
        void verify(){
            // N4 and N5 have one section each. N1–N3 each require all three frequency bands.
            if(sections.size()!=11)throw new IllegalArgumentException();
        }
    }
    static String convert(byte[] bytes,String tag,String commit,File tmp)throws Exception{
        if(bytes==null||bytes.length==0||bytes.length>MAX||!validTag(tag)||commit==null||
                !commit.matches("[0-9a-f]{40}"))throw new IllegalArgumentException();
        String sha=digest(bytes,false);
        try(BufferedReader in=new BufferedReader(new InputStreamReader(new ByteArrayInputStream(bytes),StandardCharsets.UTF_8.newDecoder()));
            SQLiteDatabase db=SQLiteDatabase.openOrCreateDatabase(tmp,null)){
            db.execSQL("CREATE TABLE words(id TEXT PRIMARY KEY,word TEXT,reading TEXT,meaning TEXT,traditional TEXT,example TEXT,example_meaning TEXT,note TEXT,pitch TEXT,pos TEXT,level TEXT,rank REAL,category TEXT)");
            db.execSQL("CREATE TABLE meta(key TEXT PRIMARY KEY,value TEXT)");
            db.beginTransaction();
            try(SQLiteStatement insert=db.compileStatement("INSERT INTO words VALUES(?,?,?,?,?,?,?,?,?,?,?,?,?)")){
                int count=0;String line;JSONObject counts=new JSONObject();
                Layout layout=new Layout();
                Set<String> ids=new HashSet<>();
                String[] headers={"#separator:Tab","#html:true","#notetype column:1","#deck column:2","#tags column:39"};
                for(String header:headers)if(!header.equals(in.readLine()))throw new IllegalArgumentException();
                while((line=in.readLine())!=null){
                    if(line.length()>16384||line.indexOf('\0')>=0||line.contains("\t\"")||++count>50000)throw new IllegalArgumentException();
                    String[] f=line.split("\t",-1);
                    if(f.length!=39||!GUID.matcher(f[2]).matches()||!ids.add(f[2].toLowerCase(Locale.ROOT)))throw new IllegalArgumentException();
                    String category=clean(f[38]),level=layout.level(f[0],f[1],category);
                    String word=RUBY.matcher(clean(f[3])).replaceAll("$1");
                    String[] values={f[2],word,clean(f[6]),clean(f[7]),clean(f[8]),clean(f[12]),clean(f[14]),clean(f[9]),clean(f[4]),clean(f[5]),level};
                    if(word.contains("[")||word.contains("]"))throw new IllegalArgumentException();
                    for(int i=0;i<values.length;i++){
                        if(values[i].isEmpty()&&i!=4&&i!=7&&i!=8)throw new IllegalArgumentException();
                        insert.bindString(i+1,values[i]);
                    }
                    if(!RANK.matcher(f[35]).matches())throw new IllegalArgumentException();
                    double rank=Double.parseDouble(f[35]);
                    if(!Double.isFinite(rank)||rank<=0)throw new IllegalArgumentException();
                    insert.bindDouble(12,rank);insert.bindString(13,category);insert.executeInsert();
                    counts.put(level,counts.optInt(level,0)+1);
                }
                layout.verify();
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
