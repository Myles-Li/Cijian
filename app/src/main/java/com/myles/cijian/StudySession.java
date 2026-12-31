package com.myles.cijian;

import java.util.*;

final class StudySession {
    final List<Word> words;
    final String base,scope,label;
    final int groupRevision;
    final boolean shuffle;
    final StudyGroup group;
    private StudySession(Selection selected,List<Word> words,String scope,String label,StudyGroup group){
        this.words=words;this.scope=scope;this.label=label;this.group=group;
        base=selected.base();groupRevision=selected.groupRevision;shuffle=selected.shuffle;
    }
    // One preference snapshot owns both the query and its saved cursor, even during rapid filter changes.
    static final class Selection {
        final String level,frequency,mode,groupMode;
        final boolean hide,shuffle,reverse;
        final int size,groupRevision;
        final List<String> ids;
        Selection(Prefs prefs){
            Map<String,?> data=prefs.data.getAll();
            groupMode=string(data,"groupMode","OFF");
            boolean custom=groupMode.equals("CUSTOM");
            level=custom?"ALL":string(data,"level","N5");
            frequency=custom?"ALL":Frequency.effective(level,string(data,"frequency","ALL"));
            mode=string(data,"studyMode",Boolean.TRUE.equals(data.get("favoritesOnly"))?"favorites":"all");
            hide=!mode.equals("familiar")&&!Boolean.FALSE.equals(data.get("hideFamiliar"));
            shuffle=Boolean.TRUE.equals(data.get("shuffle"));
            reverse=Boolean.TRUE.equals(data.get("reverseRecall"));
            size=Math.max(1,Math.min(50000,integer(data,"groupSize",20)));
            groupRevision=integer(data,"groupRevision",0);
            ids=custom?Prefs.parseCustomWords(string(data,"customWords","")):Collections.emptyList();
        }
        private static String string(Map<String,?> data,String key,String fallback){
            Object value=data.get(key);return value instanceof String?(String)value:fallback;
        }
        private static int integer(Map<String,?> data,String key,int fallback){
            Object value=data.get(key);return value instanceof Integer?(Integer)value:fallback;
        }
        String base(){
            return level+"|"+frequency+"|"+mode+"|"+hide+"|"+groupMode+"|"+size+
                    (groupMode.equals("CUSTOM")?"|"+fingerprint(ids):"");
        }
        String reviewScope(){
            return (groupMode.equals("CUSTOM")?"CUSTOM|"+String.join("|",ids):level+"|"+frequency)+"|"+mode;
        }
    }
    static String baseScope(Prefs prefs){return new Selection(prefs).base();}
    static StudySession load(WordStore store,Prefs prefs) {
        ScopeMemory.migrate(prefs);
        return load(store,prefs,new Selection(prefs));
    }
    static StudySession load(WordStore store,Prefs prefs,Selection selected) {
        return load(store,prefs,selected,false);
    }
    private static StudySession load(WordStore store,Prefs prefs,Selection selected,boolean advance) {
        List<Word> pool=store.words(selected.level,selected.frequency,"",selected.mode,selected.hide,false,0);
        String scope=selected.base();
        String label="全部范围";StudyGroup group=null;
        if(selected.groupMode.equals("CUSTOM")){
            Map<String,Word> indexed=new HashMap<>();for(Word w:pool)indexed.put(w.id,w);
            pool=new ArrayList<>();for(String id:selected.ids)if(indexed.containsKey(id))pool.add(indexed.get(id));
            label="自选组 · "+pool.size()+" 词";
        }else if(selected.groupMode.equals("SIZE")){
            Map<String,Word> indexed=new LinkedHashMap<>();for(Word w:pool)indexed.put(w.id,w);
            group=new StudyGroup(indexed.keySet(),ScopeMemory.group(prefs,scope),scope,selected.size);
            group.selectPage(advance,indexed.keySet(),()->{
                if(!selected.hide&&selected.mode.equals("all"))return indexed.keySet();
                // Only an empty page needs the level/frequency check without personal filters.
                Set<String> ids=new HashSet<>();
                for(Word w:store.words(selected.level,selected.frequency,"","all",false,false,0))ids.add(w.id);
                return ids;
            });
            ScopeMemory.group(prefs,scope,group.save());pool=new ArrayList<>();
            for(String id:group.members(indexed.keySet()))pool.add(indexed.get(id));
            label="第 "+(group.page+1)+" / "+group.count()+" 组 · "+pool.size()+" 词";
            scope+="|page="+group.page;
        }
        return new StudySession(selected,pool,scope,label,group);
    }
    private static String fingerprint(List<String> ids){
        try{return java.util.Base64.getEncoder().encodeToString(java.security.MessageDigest.getInstance("SHA-256").digest(String.join("\n",ids).getBytes(java.nio.charset.StandardCharsets.UTF_8)));}
        catch(java.security.NoSuchAlgorithmException impossible){throw new IllegalStateException(impossible);}
    }
    static List<Word> range(WordStore store,Prefs prefs){
        return range(store,new Selection(prefs));
    }
    static List<Word> range(WordStore store,Selection selected){
        List<Word> pool=store.words(selected.level,selected.frequency,"",selected.mode,false,false,0);
        if(!selected.groupMode.equals("CUSTOM"))return pool;
        Set<String> ids=new HashSet<>(selected.ids);pool.removeIf(w->!ids.contains(w.id));return pool;
    }
    static void next(WordStore store,Prefs prefs){
        ScopeMemory.migrate(prefs);
        StudySession current=load(store,prefs,new Selection(prefs),true);
        if(current.group!=null)prefs.put("groupRevision",prefs.data.getInt("groupRevision",0)+1);
    }
}
