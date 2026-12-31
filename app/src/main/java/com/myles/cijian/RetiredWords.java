package com.myles.cijian;

import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteStatement;
import java.util.HashSet;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/** Removed words stay readable by original ID, never in the active study pool. */
final class RetiredWords {
    private RetiredWords() {}
    static final String COLUMNS="id,word,reading,meaning,traditional,example,example_meaning,note,pitch,pos,level,rank,category";
    private static final String[] KEYS=COLUMNS.split(",");
    private static final int MAX_ROWS=50000;

    static void ensure(SQLiteDatabase db) {
        db.execSQL("CREATE TABLE IF NOT EXISTS retired_words ("+
                "id TEXT PRIMARY KEY,word TEXT NOT NULL,reading TEXT NOT NULL,meaning TEXT NOT NULL,"+
                "traditional TEXT,example TEXT,example_meaning TEXT,note TEXT,pitch TEXT,pos TEXT,"+
                "level TEXT NOT NULL,rank REAL,category TEXT)");
    }

    // Called in the same transaction that replaces the active words.
    static void merge(SQLiteDatabase db,boolean hasBundledHistory) {
        ensure(db);
        if(hasBundledHistory)db.execSQL("INSERT OR IGNORE INTO retired_words("+COLUMNS+") SELECT "+
                COLUMNS+" FROM incoming.retired_words");
        // Prefer the last copy this user learned, even over a bundled historical snapshot.
        db.execSQL("INSERT OR REPLACE INTO retired_words("+COLUMNS+") SELECT "+COLUMNS+
                " FROM main.words AS old WHERE NOT EXISTS(SELECT 1 FROM incoming.words AS inc WHERE inc.id=old.id)");
        db.execSQL("DELETE FROM retired_words WHERE id IN (SELECT id FROM incoming.words)");
    }

    static JSONArray export(SQLiteDatabase db)throws JSONException {
        JSONArray rows=new JSONArray();
        try(Cursor c=db.rawQuery("SELECT "+COLUMNS+" FROM retired_words ORDER BY id",null)){
            while(c.moveToNext()){
                JSONObject item=new JSONObject();
                for(int i=0;i<KEYS.length;i++){
                    if(i==11)item.put(KEYS[i],c.isNull(i)?999999:c.getDouble(i));
                    else item.put(KEYS[i],c.isNull(i)?"":c.getString(i));
                }
                rows.put(item);
            }
        }
        return rows;
    }

    static void validate(JSONObject backup)throws JSONException {
        if(!backup.has("retired_words"))return;
        JSONArray rows=backup.getJSONArray("retired_words");
        if(rows.length()>MAX_ROWS)throw new IllegalArgumentException("备份文件过大");
        HashSet<String> ids=new HashSet<>();
        for(int i=0;i<rows.length();i++){
            JSONObject item=rows.getJSONObject(i);
            int size=0;
            for(String key:KEYS){
                Object value=item.get(key);
                if(key.equals("rank")){
                    if(!(value instanceof Number)||!Double.isFinite(((Number)value).doubleValue()))
                        throw new JSONException("旧版词条顺序无效");
                }else{
                    if(!(value instanceof String)||((String)value).indexOf('\0')>=0)
                        throw new JSONException("旧版词条格式无效");
                    size+=((String)value).length();
                }
            }
            String id=item.getString("id");
            if(!id.matches("[a-fA-F0-9]{8}(?:-[a-fA-F0-9]{4}){3}-[a-fA-F0-9]{12}")||!ids.add(id)
                    ||size>16384||!item.getString("level").matches("N[1-5]")
                    ||item.getString("word").trim().isEmpty()||item.getString("meaning").trim().isEmpty())
                throw new JSONException("旧版词条无效");
        }
    }

    // Validation is done before preview/restore. Never let a backup change an active definition.
    static void restore(SQLiteDatabase db,JSONObject backup)throws JSONException {
        JSONArray rows=backup.optJSONArray("retired_words");
        if(rows==null||rows.length()==0)return;
        try(SQLiteStatement insert=db.compileStatement("INSERT OR IGNORE INTO retired_words("+COLUMNS+
                ") SELECT ?,?,?,?,?,?,?,?,?,?,?,?,? WHERE NOT EXISTS(SELECT 1 FROM words WHERE id=?)")){
            for(int i=0;i<rows.length();i++){
                JSONObject item=rows.getJSONObject(i);
                for(int k=0;k<KEYS.length;k++){
                    if(k==11)insert.bindDouble(k+1,item.getDouble(KEYS[k]));
                    else insert.bindString(k+1,item.getString(KEYS[k]));
                }
                insert.bindString(14,item.getString("id"));
                insert.executeInsert();
            }
        }
        try(Cursor count=db.rawQuery("SELECT COUNT(*) FROM retired_words",null)){
            if(!count.moveToFirst()||count.getInt(0)>MAX_ROWS)throw new JSONException("备份文件过大");
        }
    }
}
