package com.myles.cijian;

import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import java.io.*;
import java.nio.charset.StandardCharsets;
import org.json.JSONObject;

final class DeckUpdater {
    static String stamp(String json)throws Exception{JSONObject o=new JSONObject(json);return o.getString("commit")+"|"+o.getString("source_sha256")+"|"+o.optInt("format_revision",0)+"|"+o.optString("release","")+"|"+o.optString("retired_sha256","");}
    static void install(Context context,SQLiteDatabase db){
        File temporary=new File(context.getCacheDir(),"deck-update.db");
        try{
            String incoming;try(InputStream in=context.getAssets().open("deck-provenance.json")){ByteArrayOutputStream bytes=new ByteArrayOutputStream();byte[] b=new byte[4096];int n;while((n=in.read(b))!=-1)bytes.write(b,0,n);incoming=bytes.toString(StandardCharsets.UTF_8.name());}
            String installed="";try(Cursor c=db.rawQuery("SELECT value FROM meta WHERE key='provenance'",null)){if(c.moveToFirst())installed=c.getString(0);}
            if(!installed.isEmpty()){
                if(stamp(incoming).equals(stamp(installed)))return;
                String current=DeckNetwork.versionOf(installed);
                if(current.isEmpty()&&new JSONObject(installed).has("release"))
                    throw new IOException("当前词库版本无法比较");
                if(DeckVersion.compare(current,DeckNetwork.versionOf(incoming))>0)return;
            }
            try(InputStream in=context.getAssets().open("vocabulary.db");FileOutputStream out=new FileOutputStream(temporary)){byte[] b=new byte[32768];int n;while((n=in.read(b))!=-1)out.write(b,0,n);out.getFD().sync();}
            apply(db,temporary,incoming);
            Prefs prefs=new Prefs(context);
            if(DeckVersion.compare(prefs.data.getString("deck.available",""),DeckNetwork.versionOf(incoming))<=0)
                prefs.data.edit().remove("deck.available").apply();
            prefs.put("deck.status","词库内容已更新，学习记录保留。");
        }catch(Exception error){new Prefs(context).put("deck.status","新词库未能安全更新，继续使用原词库。请保留记录并联系维护者。");}
        finally{if(temporary.exists())temporary.delete();}
    }
    private static int count(SQLiteDatabase db,String sql)throws IOException{
        try(Cursor c=db.rawQuery(sql,null)){
            if(!c.moveToFirst())throw new IOException("无法核对词库");
            return c.getInt(0);
        }
    }
    static void apply(SQLiteDatabase db,File incoming,String expected)throws Exception{
        db.execSQL("ATTACH DATABASE ? AS incoming",new Object[]{incoming.getAbsolutePath()});
        try{
            try(Cursor c=db.rawQuery("PRAGMA incoming.integrity_check",null)){if(!c.moveToFirst()||!"ok".equals(c.getString(0)))throw new IOException("词库完整性错误");}
            String provenance;try(Cursor c=db.rawQuery("SELECT value FROM incoming.meta WHERE key='provenance'",null)){if(!c.moveToFirst())throw new IOException("缺少来源");provenance=c.getString(0);}
            if(!stamp(provenance).equals(stamp(expected)))throw new IOException("来源版本不匹配");
            JSONObject meta=new JSONObject(provenance);
            int current=count(db,"SELECT COUNT(*) FROM main.words");
            int future=count(db,"SELECT COUNT(*) FROM incoming.words");
            if(future<=0||future>50000||future!=meta.getInt("total")
                    ||count(db,"SELECT COUNT(*) FROM incoming.words WHERE id IS NULL OR id='' OR word IS NULL OR word='' OR meaning IS NULL OR meaning='' OR level IS NULL OR level NOT IN ('N1','N2','N3','N4','N5')")!=0)
                throw new IOException("无效词条");
            JSONObject counts=meta.getJSONObject("counts");
            for(int i=1;i<=5;i++){
                String level="N"+i;
                if(counts.getInt(level)<=0||count(db,"SELECT COUNT(*) FROM incoming.words WHERE level='"+level+"'")!=counts.getInt(level))
                    throw new IOException("词库分级不完整");
            }
            int shared=count(db,"SELECT COUNT(*) FROM main.words w JOIN incoming.words n ON w.id=n.id");
            // Refuse wholesale ID replacement or a truncated release. Small removals are reversible.
            if(shared==0||shared*10L<current*9L||shared*2L<future)
                throw new IOException("大量词条标识变化，需要人工迁移");
            boolean hasHistory=meta.has("retired_total");
            if(hasHistory&&(count(db,"SELECT COUNT(*) FROM incoming.retired_words")!=meta.getInt("retired_total")
                    ||count(db,"SELECT COUNT(*) FROM incoming.retired_words h JOIN incoming.words n ON h.id=n.id")!=0))
                throw new IOException("旧版词条校验失败");
            db.beginTransaction();try{
                RetiredWords.merge(db,hasHistory);
                if(count(db,"SELECT COUNT(*) FROM retired_words")>50000)throw new IOException("旧版词条过多");
                db.execSQL("INSERT OR REPLACE INTO words(id,word,reading,meaning,traditional,example,example_meaning,note,pitch,pos,level,rank,category) SELECT id,word,reading,meaning,traditional,example,example_meaning,note,pitch,pos,level,rank,category FROM incoming.words");
                db.execSQL("DELETE FROM words WHERE id NOT IN (SELECT id FROM incoming.words)");
                db.execSQL("INSERT OR REPLACE INTO meta(key,value) VALUES ('provenance',?)",new Object[]{provenance});
                db.setTransactionSuccessful();
            }finally{db.endTransaction();}
        }finally{db.execSQL("DETACH DATABASE incoming");}
    }
}
