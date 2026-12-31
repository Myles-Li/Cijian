package com.myles.cijian;

import android.content.*;
import android.util.AtomicFile;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import org.json.*;

/** 导入前保存私有快照，以恢复日志协调数据库与设置提交。 / A private pre-import snapshot and recovery journal across database/preferences commits. */
final class RestoreSafety {
    private static File file(Context c,String part){return new File(c.getFilesDir(),"restore-"+Integer.toHexString(c.getDatabasePath("cijian.db").getAbsolutePath().hashCode())+"-"+part+".json");}
    private static void replace(File source,File destination)throws IOException{
        java.nio.file.Files.move(source.toPath(),destination.toPath(),
                java.nio.file.StandardCopyOption.ATOMIC_MOVE,java.nio.file.StandardCopyOption.REPLACE_EXISTING);
    }
    private static void prepare(Context c,String snapshot)throws IOException{
        // A failed first write must never look like a pending rollback on next startup.
        File staging=file(c,"staging");
        try{
            try(FileOutputStream out=new FileOutputStream(staging)){
                out.write(snapshot.getBytes(StandardCharsets.UTF_8));
                out.getFD().sync();
            }
            if(!read(staging).equals(snapshot))throw new IOException("恢复快照未能完整保存");
            replace(staging,file(c,"pending"));
        }finally{if(staging.exists())new AtomicFile(staging).delete();}
    }
    private static String read(File f)throws IOException{if(f.length()>64L*1024*1024)throw new IOException("快照过大");return new String(new AtomicFile(f).readFully(),StandardCharsets.UTF_8);}
    private static void clearPending(Context c)throws IOException{File f=file(c,"pending");new AtomicFile(f).delete();if(f.exists())throw new IOException("恢复日志未能安全清除");}
    static boolean available(Context c){return file(c,"snapshot").exists();}
    static boolean needsRecovery(Context c){return file(c,"pending").exists();}
    // A pending import carries its own pre-image. The previous successful undo point stays
    // untouched until the final same-directory atomic rename. Older journals used "{}".
    static synchronized void recover(Context c,WordStore store){
        synchronized(store){
            File journal=file(c,"pending");
            if(!journal.exists()){
                if(store.recoveryRequired)throw new IllegalStateException("恢复日志不可用");
                return;
            }
            try{
                String data=read(journal);
                String snapshot="{}".equals(data.trim())?read(file(c,"snapshot")):data;
                store.exactRestore(snapshot);
                clearPending(c);
                store.recoveryRequired=false;
            }catch(Exception e){
                store.recoveryRequired=true;
                throw new IllegalStateException("上次恢复尚未安全完成；已保留本机恢复快照，请保留应用数据后重试",e);
            }
        }
    }
    static synchronized void apply(Context c,WordStore store,String json,boolean settings,boolean keepLocal)throws Exception{
        BackupPreview.inspect(json);
        synchronized(store){
            recover(c,store);
            String snapshot=store.localSnapshot();
            if(snapshot.getBytes(StandardCharsets.UTF_8).length>64L*1024*1024)throw new IOException("快照过大");
            WordStore.validateSnapshot(snapshot);
            File journal=file(c,"pending");
            prepare(c,snapshot);
            try{
                store.restore(json,settings,keepLocal);
                store.discardDrafts();
                replace(journal,file(c,"snapshot"));
            }catch(Exception failure){
                try{recover(c,store);}catch(Exception rollback){failure.addSuppressed(rollback);}
                throw failure;
            }
        }
    }
    static synchronized void undo(Context c,WordStore store)throws Exception{
        synchronized(store){
            recover(c,store);
            File snapshot=file(c,"snapshot");
            WordStore.validateSnapshot(read(snapshot));
            replace(snapshot,file(c,"pending"));
            recover(c,store);
        }
    }
    static JSONObject encodePreferences(SharedPreferences prefs)throws JSONException{
        JSONObject all=new JSONObject();for(Map.Entry<String,?> e:prefs.getAll().entrySet()){Object value=e.getValue();String kind=value instanceof Boolean?"b":value instanceof Integer?"i":value instanceof Long?"l":value instanceof Float?"f":value instanceof Set?"set":"s";all.put(e.getKey(),new JSONObject().put("type",kind).put("value",value instanceof Set?new JSONArray((Set<?>)value):value));}return all;
    }
    static void validatePreferences(JSONObject all)throws JSONException{if(all.toString().length()>5000000)throw new JSONException("本机设置快照过大");for(Iterator<String> it=all.keys();it.hasNext();){JSONObject e=all.getJSONObject(it.next());String t=e.getString("type");switch(t){case "b":if(!(e.get("value") instanceof Boolean))throw new JSONException("boolean");break;case "i":e.getInt("value");break;case "l":e.getLong("value");break;case "f":e.getDouble("value");break;case "s":e.getString("value");break;case "set":JSONArray a=e.getJSONArray("value");for(int i=0;i<a.length();i++)a.getString(i);break;default:throw new JSONException("设置快照类型无效");}}}
    static void restorePreferences(SharedPreferences prefs,JSONObject all)throws JSONException{
        validatePreferences(all);SharedPreferences.Editor edit=prefs.edit().clear();for(Iterator<String> it=all.keys();it.hasNext();){String key=it.next();JSONObject e=all.getJSONObject(key);switch(e.getString("type")){case "b":edit.putBoolean(key,e.getBoolean("value"));break;case "i":edit.putInt(key,e.getInt("value"));break;case "l":edit.putLong(key,e.getLong("value"));break;case "f":edit.putFloat(key,(float)e.getDouble("value"));break;case "s":edit.putString(key,e.getString("value"));break;case "set":Set<String> set=new HashSet<>();JSONArray a=e.getJSONArray("value");for(int i=0;i<a.length();i++)set.add(a.getString(i));edit.putStringSet(key,set);break;}}
        edit.putBoolean("session.enabled",false);if(!edit.commit())throw new IllegalStateException("本机设置未能保存");
    }
}
