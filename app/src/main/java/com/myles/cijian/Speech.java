package com.myles.cijian;

import android.content.Context;
import android.content.Intent;
import android.content.pm.ResolveInfo;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.speech.tts.TextToSpeech;
import android.speech.tts.UtteranceProgressListener;
import java.util.*;

/** 仅在本应用尝试已安装引擎，不改变手机全局默认。 / Tries installed engines within this app; never changes the phone's global default. */
final class Speech {
    static final String GOOGLE="com.google.android.tts";
    static final class Engine {
        final String id,label;
        Engine(String id,String label){this.id=id;this.label=label;}
    }
    private final Context context;
    private final AudioGuard audio;
    private java.util.function.Consumer<String> interrupted;
    private final Handler handler=new Handler(Looper.getMainLooper());
    private final ArrayList<Engine> candidates=new ArrayList<>();
    private TextToSpeech tts;
    private final ChineseVoice chinese;
    private java.util.function.BooleanSupplier expected=()->false;
    private boolean missingData;
    private final UtteranceProgressListener listener=new UtteranceProgressListener(){
            public void onStart(String id){}
            public void onDone(String id){handler.post(()->utteranceFinished(id,false));}
            public void onError(String id){handler.post(()->utteranceFinished(id,true));}
            @Override public void onStop(String id,boolean interrupted){handler.post(()->{if(id!=null&&id.equals(activeUtterance))stop();});}
    };

    private boolean ready,checking,closed,pendingExplicit,speaking,sequenceExplicit,exampleSequence;
    private long serial;
    private String activeUtterance="";
    private List<SpeechPlan.Segment> activePlan=Collections.emptyList();
    private int segment;
    private boolean chineseUnavailable,warnedChinese;
    private int generation,candidate;
    private String engineLabel="",engineId="",lastFailure="";
    String activeEngine(){return engineId;}
    private List<SpeechPlan.Segment> pending;
    private Runnable unavailable,changed;
    Speech(Context context){this.context=context.getApplicationContext();audio=new AudioGuard(this.context,reason->{stop();if(interrupted!=null)interrupted.accept(reason);else android.widget.Toast.makeText(this.context,reason,android.widget.Toast.LENGTH_SHORT).show();});
        audio.setExpected(()->pending!=null||speaking||expected.getAsBoolean());
        chinese=new ChineseVoice(this.context,handler,listener,this::notifyChanged);
        refresh();
    }
    void setPlaybackExpected(java.util.function.BooleanSupplier expected){this.expected=expected;}
    void setOnInterrupted(java.util.function.Consumer<String> listener){interrupted=listener;}
    static List<Engine> engines(Context context) {
        ArrayList<Engine> engines=new ArrayList<>();
        for(ResolveInfo info:context.getPackageManager().queryIntentServices(new Intent(TextToSpeech.Engine.INTENT_ACTION_TTS_SERVICE),0)){
            if(info.serviceInfo==null)continue;
            String id=info.serviceInfo.packageName;
            if(engines.stream().noneMatch(e->e.id.equals(id)))engines.add(new Engine(id,info.loadLabel(context.getPackageManager()).toString()));
        }
        return engines;
    }
    void setOnUnavailable(Runnable callback){unavailable=callback;}
    void setOnChanged(Runnable callback){changed=callback;}
    String status(){
        String local=checking?L.t("正在检测日语语音…"):
            ready?L.t("已连接日语引擎 · ")+engineLabel+"\n"+voiceAvailability("ja"):
            candidates.isEmpty()?L.t("未找到系统语音引擎"):missingData?L.t("引擎缺少日语数据，请安装后重新检测"):L.t("缺少可用的日语语音；点击「获取日语语音」");
        if(chineseUnavailable||chinese.checked()&&chinese.engine()==null)local+="\n"+L.t("中文声音不可用，可单独选择中文引擎");
        else if(chinese.checked())local+="\n"+L.t("中文")+" · "+chinese.label()+"\n"+voiceAvailability("zh");
        return lastFailure.isEmpty()?local:local+"\n"+lastFailure;
    }
    // 学习页只展示简短状态，完整引擎信息留在发音设置。 / Keep study status brief; engine details stay in voice settings.
    String summary(){return checking?L.t("正在检测日语语音…"):ready?L.t("已连接日语引擎"):L.t("日语语音未就绪");}
    String voiceAvailability(String language){
        TextToSpeech source=language.equals("zh")?chinese.engine():ready?tts:null;
        if(source==null)return L.t("语音尚未就绪");
        try{
            boolean local=false,network=false;Set<android.speech.tts.Voice> voices=source.getVoices();if(voices==null||voices.isEmpty())return L.t("引擎未报告离线能力，请断网试读确认");
            for(android.speech.tts.Voice voice:voices)if(voice.getLocale().getLanguage().equals(language)&&!voice.getFeatures().contains(TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED)){if(voice.isNetworkConnectionRequired())network=true;else local=true;}
            String label=language.equals("ja")?L.t("日语"):L.t("中文");
            return label+"："+(local?L.t("引擎报告有本地声音；请断网试读确认"):network?L.t("引擎报告声音需要网络"):L.t("未检测到已安装的声音，请先试读"));
        }catch(RuntimeException e){return L.t("引擎未能报告离线能力，请断网试读确认");}
    }
    void testChinese(){sequence(Collections.singletonList(new SpeechPlan.Segment("你好，这是词间的中文试读。","zh")),true);}
    private void playbackFailed(boolean explicit,String reason){stop();ready=false;checking=false;lastFailure=reason;notifyChanged();if(interrupted!=null)interrupted.accept(reason+L.t("；请重新检测语音后手动继续"));if(explicit)help();}
    boolean isReady(){return ready;}
    boolean isInitializing(){return checking;}
    void refresh() {
        if(closed)return;
        stop();lastFailure="";chineseUnavailable=false;warnedChinese=false;generation++;handler.removeCallbacksAndMessages(null);ready=false;checking=true;candidate=0;candidates.clear();
        disposeEngine();missingData=false;engineLabel="";engineId="";
        List<Engine> installed=engines(context);
        Prefs prefsZh=new Prefs(context);
        String zh=prefsZh.data.getString("voiceEngineZh","AUTO");
        boolean present=false;
        for(Engine e:installed)if(e.id.equals(zh))present=true;
        if(!present&&!"AUTO".equals(zh)){zh="AUTO";prefsZh.put("voiceEngineZh","AUTO");}
        chinese.reset(installed,zh);
        String preferred=new Prefs(context).data.getString("voiceEngine","AUTO");
        if(!"AUTO".equals(preferred)) {
            for(Engine e:installed)if(e.id.equals(preferred))candidates.add(e);
        }
        if(candidates.isEmpty()){
            if(!"AUTO".equals(preferred))handler.post(()->{
                Prefs prefs=new Prefs(context);
                if(!closed&&preferred.equals(prefs.data.getString("voiceEngine","AUTO")))prefs.put("voiceEngine","AUTO");
            });
            String system=Settings.Secure.getString(context.getContentResolver(),Settings.Secure.TTS_DEFAULT_SYNTH);
            for(String id:new String[]{GOOGLE,system})if(id!=null)for(Engine e:installed)if(e.id.equals(id)&&candidates.stream().noneMatch(x->x.id.equals(e.id)))candidates.add(e);
            for(Engine e:installed)if(candidates.stream().noneMatch(x->x.id.equals(e.id)))candidates.add(e);
        }
        notifyChanged();tryNext();
    }
    private void tryNext() {
        if(closed)return;
        disposeEngine();
        if(candidate>=candidates.size()){
            checking=false;ready=false;notifyChanged();
            if(pending!=null)resumePending();
            return;
        }
        Engine engine=candidates.get(candidate++);engineLabel=engine.label;engineId=engine.id;
        final int request=++generation;
        try{tts=new TextToSpeech(context,status->handler.post(()->initialized(request,status)),engine.id);}
        catch(RuntimeException failure){handler.post(()->{if(request==generation)tryNext();});return;}
        handler.postDelayed(()->{if(!closed&&request==generation&&checking){generation++;tryNext();}},8000);
    }
    private void initialized(int request,int status) {
        if(closed||request!=generation)return;
        boolean supported=false;
        if(status==TextToSpeech.SUCCESS&&tts!=null){
            try{
            int result=tts.setLanguage(Locale.JAPAN);
            if(result==TextToSpeech.LANG_MISSING_DATA)missingData=true;
            supported=result>=TextToSpeech.LANG_AVAILABLE;
            if(supported){tts.setSpeechRate(new Prefs(context).speechRate());tts.setAudioAttributes(AudioGuard.attributes());}
            }catch(RuntimeException failure){supported=false;}
        }
        if(!supported){tryNext();return;}
        try{tts.setOnUtteranceProgressListener(listener);}
        catch(RuntimeException broken){tryNext();return;}
        ready=true;checking=false;notifyChanged();
        resumePending();
    }
    private void resumePending(){
        if(pending!=null){List<SpeechPlan.Segment> texts=pending;boolean explicit=pendingExplicit,example=exampleSequence;pending=null;pendingExplicit=false;sequence(texts,explicit,example);}
    }
    boolean isSpeakingSequence(){return speaking||pending!=null;}
    boolean isSpeakingExample(){return exampleSequence&&isSpeakingSequence();}
    void speak(String text,boolean explicit){sequence(Collections.singletonList(new SpeechPlan.Segment(text,"ja")),explicit);}
    void speakWord(Word word,boolean explicit){
        Prefs prefs=new Prefs(context);
        String spoken=word.spokenForm();if(spoken.trim().isEmpty()){if(explicit)android.widget.Toast.makeText(context,L.t("原库缺少可靠日语读音，暂不猜测朗读。"),android.widget.Toast.LENGTH_LONG).show();return;}
        sequence(SpeechPlan.bilingual(spoken,Ui.meaning(word,prefs),word.example,word.exampleMeaning,prefs.wordRepeats(),prefs.exampleRepeats(),prefs.readExample(),prefs.readChinese()),explicit);
    }
    void speakExample(Word word,boolean explicit){
        Prefs prefs=new Prefs(context);
        sequence(SpeechPlan.bilingual(word.example,word.exampleMeaning,"","",prefs.exampleRepeats(),1,false,prefs.readChinese()),explicit,true);
    }
    private void sequence(List<SpeechPlan.Segment> texts,boolean explicit){sequence(texts,explicit,false);}
    private void sequence(List<SpeechPlan.Segment> texts,boolean explicit,boolean example){
        if(closed||texts.isEmpty())return;
        stop();exampleSequence=example;
        boolean onlyChinese=texts.size()==1&&texts.get(0).language.equals("zh");
        if(ready&&tts!=null||onlyChinese&&!checking){
            if(!audio.acquire())return;
            speaking=true;sequenceExplicit=explicit;activePlan=new ArrayList<>(texts);segment=0;
            final long request=++serial;
            int characters=0;for(SpeechPlan.Segment part:texts)characters+=part.text.length();
            long watchdog=Math.min(600000L,15000L+characters*600L+texts.size()*new Prefs(context).speechGap());
            handler.postDelayed(()->{
                if(closed||request!=serial||!speaking)return;
                if(segment<activePlan.size()&&"zh".equals(activePlan.get(segment).language)){
                    // Cancel this sequence only. A stalled Chinese voice says nothing
                    // about Japanese readiness, and a late callback must not resume it.
                    stop();skipChinese();
                }else playbackFailed(explicit,L.t("朗读超时，已停止本次播放"));
            },watchdog);
            playNext();
        }else if(checking&&explicit){pending=new ArrayList<>(texts);pendingExplicit=true;}
        else if(explicit)help();
    }
    private void playNext(){
        while(!closed&&speaking&&segment<activePlan.size()){
            SpeechPlan.Segment part=activePlan.get(segment);
            java.util.Locale language=part.language.equals("zh")?Locale.SIMPLIFIED_CHINESE:Locale.JAPAN;
            boolean zh=part.language.equals("zh");
            long own=serial;
            if(zh&&!chinese.ensure(ready?tts:null,engineId,engineLabel,()->{
                if(!closed&&speaking&&serial==own)playNext();
            }))return;
            if(closed||!speaking||serial!=own)return;
            TextToSpeech source=zh?chinese.engine():tts;
            int available;
            try{available=source==null?TextToSpeech.LANG_NOT_SUPPORTED:source.setLanguage(language);}
            catch(RuntimeException failure){available=TextToSpeech.LANG_NOT_SUPPORTED;}
            if(available<TextToSpeech.LANG_AVAILABLE){
                if(part.language.equals("zh")){skipChinese();segment++;continue;}
                boolean explicit=sequenceExplicit;playbackFailed(explicit,L.t("日语朗读失败，已停止本次播放"));return;
            }
            try{
                source.setSpeechRate(new Prefs(context).speechRate());
                activeUtterance="cj-"+serial+"-"+segment;
                if(source.speak(part.text,TextToSpeech.QUEUE_FLUSH,null,activeUtterance)!=TextToSpeech.ERROR)return;
            }catch(RuntimeException failed){/* Follow the same path as ERROR. */}
            activeUtterance="";
            if(part.language.equals("zh")){skipChinese();segment++;continue;}
            boolean explicit=sequenceExplicit;playbackFailed(explicit,L.t("日语朗读失败，已停止本次播放"));return;
        }
        speaking=false;activeUtterance="";activePlan=Collections.emptyList();audio.release();
        if(tts!=null&&ready&&chinese.engine()==tts)try{tts.setLanguage(Locale.JAPAN);}catch(RuntimeException ignored){}
    }
    private void skipChinese(){
        chineseUnavailable=true;notifyChanged();
        if(sequenceExplicit&&!warnedChinese){
            warnedChinese=true;android.widget.Toast.makeText(context,L.t("中文声音不可用，可单独选择中文引擎"),android.widget.Toast.LENGTH_LONG).show();
        }
    }
    private void utteranceFinished(String id,boolean error){
        if(closed||id==null||!id.equals(activeUtterance))return;
        if(error&&segment<activePlan.size()&&!activePlan.get(segment).language.equals("zh")){
            boolean explicit=sequenceExplicit;playbackFailed(explicit,L.t("日语朗读失败，已停止本次播放"));return;
        }
        if(error)skipChinese();
        else if(segment<activePlan.size()&&activePlan.get(segment).language.equals("zh")&&chineseUnavailable){chineseUnavailable=false;notifyChanged();}
        activeUtterance="";segment++;
        if(segment>=activePlan.size()){playNext();return;}
        long request=serial;handler.postDelayed(()->{if(!closed&&speaking&&request==serial)playNext();},new Prefs(context).speechGap());
    }
    private void help(){if(unavailable!=null)unavailable.run();}
    private void notifyChanged(){if(changed!=null)changed.run();}
    void stop(){
        audio.release();serial++;speaking=false;exampleSequence=false;activeUtterance="";
        activePlan=Collections.emptyList();segment=0;pending=null;pendingExplicit=false;
        chinese.stop();
        if(tts!=null)try{tts.stop();}catch(RuntimeException ignored){}
    }
    private void disposeEngine(){
        if(tts!=null)try{tts.shutdown();}catch(RuntimeException ignored){}
        tts=null;
    }
    void close(){closed=true;generation++;handler.removeCallbacksAndMessages(null);stop();chinese.close();disposeEngine();audio.close();}
}
