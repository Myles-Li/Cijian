package com.myles.cijian;

import android.content.Context;
import android.os.Handler;
import android.provider.Settings;
import android.speech.tts.TextToSpeech;
import android.speech.tts.UtteranceProgressListener;
import java.util.*;

/** Chinese is optional. Reuse the Japanese connection when possible. Never start a
 * second playback queue. Only the owner of the current segment can resume playback. */
final class ChineseVoice {
    private final Context context;
    private final Handler main;
    private final UtteranceProgressListener listener;
    private final Runnable changed;
    private final ArrayDeque<Speech.Engine> remaining=new ArrayDeque<>();
    private TextToSpeech connection,shared;
    private String label="",preferred="AUTO";
    private boolean probing,checked;
    private int generation;
    private Runnable continuation;
    ChineseVoice(Context context,Handler main,UtteranceProgressListener listener,Runnable changed){
        this.context=context;
        this.main=main;
        this.listener=listener;
        this.changed=changed;
    }
    void reset(List<Speech.Engine> installed,String selection){
        close();
        preferred=selection;
        if("AUTO".equals(preferred)){
            String system=Settings.Secure.getString(context.getContentResolver(),Settings.Secure.TTS_DEFAULT_SYNTH);
            for(Speech.Engine e:installed)if(e.id.equals(system))remaining.add(e);
            for(Speech.Engine e:installed)if(!e.id.equals(system))remaining.add(e);
        }else{
            for(Speech.Engine e:installed)if(e.id.equals(preferred))remaining.add(e);
        }
    }
    private boolean supportsChinese(TextToSpeech engine){
        if(engine==null)return false;
        try{
            // Some engines advertise languages for which data is still missing.
            return engine.isLanguageAvailable(Locale.SIMPLIFIED_CHINESE)>=TextToSpeech.LANG_AVAILABLE
                &&engine.setLanguage(Locale.SIMPLIFIED_CHINESE)>=TextToSpeech.LANG_AVAILABLE;
        }
        catch(RuntimeException ignored){return false;}
    }
    /** Only probe on a user's Chinese test or when a plan contains Chinese. */
    boolean ensure(TextToSpeech japanese,String id,String name,Runnable resume){
        if(checked)return true;
        continuation=resume;
        if(probing)return false;
        if(japanese!=null&&("AUTO".equals(preferred)||id.equals(preferred))){
            remaining.removeIf(e->id.equals(e.id));
            if(supportsChinese(japanese)){
                shared=japanese;
                label=name;
                checked=true;
                continuation=null;
                changed.run();
                return true;
            }
        }
        probing=true;
        next();
        return false;
    }
    private void next(){
        drop();
        int request=++generation;
        if(remaining.isEmpty()){main.post(()->{if(request==generation)resolved();});return;}
        Speech.Engine e=remaining.removeFirst();
        try{
            connection=new TextToSpeech(context,status->main.post(()->{
                if(!probing||request!=generation)return;
                if(status!=TextToSpeech.SUCCESS||!supportsChinese(connection)){next();return;}
                try{
                    connection.setAudioAttributes(AudioGuard.attributes());
                    connection.setOnUtteranceProgressListener(listener);
                }catch(RuntimeException unavailable){next();return;}
                label=e.label;
                resolved();
            }),e.id);
            main.postDelayed(()->{if(probing&&request==generation)next();},4000);
        }catch(RuntimeException failure){main.post(()->{if(request==generation)next();});}
    }
    private void resolved(){
        probing=false;
        checked=true;
        Runnable ready=continuation;
        continuation=null;
        changed.run();
        if(ready!=null)ready.run();
    }
    boolean checked(){return checked;}
    String label(){return label;}
    TextToSpeech engine(){return checked?(shared!=null?shared:connection):null;}
    void stop(){
        continuation=null;
        if(checked&&connection!=null)try{connection.stop();}catch(RuntimeException ignored){}
    }
    private void drop(){
        if(connection!=null)try{connection.shutdown();}catch(RuntimeException ignored){}
        connection=null;
    }
    void close(){
        ++generation;
        stop();
        drop();
        remaining.clear();
        checked=false;
        probing=false;
        label="";
        shared=null;
    }
}
