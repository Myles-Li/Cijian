package com.myles.cijian;

import android.media.AudioFormat;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.*;
import android.speech.tts.*;
import org.json.JSONObject;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;

/** 仅测试包使用，输出定时静音并记录语言和文字以核对播放编排。 / Test APK only: emits timed silence and records language/text to verify orchestration. */
public final class TestTtsEngine extends TextToSpeechService {
    private volatile boolean stopped;
    private volatile String sessionMode;
    private final java.util.ArrayList<String> trace=new java.util.ArrayList<>();
    static final String CONTROL="com.myles.cijian.test.SpeechControl";
    static final int SET_MODE=IBinder.FIRST_CALL_TRANSACTION, TRACE=SET_MODE+1;

    // The instrumentation runs under the app UID and this engine runs under the test APK UID.
    // A separate binding shares only this session's trace. Existing filesystem fixtures survive.
    @Override public IBinder onBind(Intent intent){
        boolean fixture=Build.VERSION.SDK_INT>=29?CONTROL.equals(intent.getIdentifier()):CONTROL.equals(intent.getAction());
        if(!fixture)return super.onBind(intent);
        if(!"ranchu".equals(Build.HARDWARE)&&!"goldfish".equals(Build.HARDWARE))return null;
        return new Binder(){
            @Override protected boolean onTransact(int code,Parcel in,Parcel out,int flags)throws RemoteException{
                if(code!=SET_MODE&&code!=TRACE)return super.onTransact(code,in,out,flags);
                in.enforceInterface(CONTROL);
                if(getPackageManager().checkSignatures(Binder.getCallingUid(),android.os.Process.myUid())
                        !=PackageManager.SIGNATURE_MATCH)throw new SecurityException("Different test signer");
                synchronized(trace){
                    if(code==SET_MODE){
                        String mode=in.readString();
                        if(mode!=null&&!java.util.Arrays.asList("normal","noJapanese","noChinese","errorChinese","hang").contains(mode))
                            throw new IllegalArgumentException("Unknown speech test mode");
                        sessionMode=mode;
                        trace.clear();
                    }
                    out.writeNoException();
                    if(code==TRACE)out.writeStringList(trace);
                }
                return true;
            }
        };
    }
    private String testMode(){
        String mode=sessionMode;
        if(mode!=null)return mode;
        try{java.io.File f=new java.io.File(getFilesDir(),"tts-mode.txt");return f.exists()?new String(java.nio.file.Files.readAllBytes(f.toPath()),StandardCharsets.UTF_8).trim():"normal";}catch(Exception ignored){return "normal";}
    }
    private static boolean chinese(String language){return "zho".equals(language)||"chi".equals(language)||"zh".equals(language);}

    @Override protected String[] onGetLanguage(){return "noJapanese".equals(testMode())?new String[]{"zho","CHN",""}:new String[]{"jpn","JPN",""};}
    @Override protected int onIsLanguageAvailable(String language,String country,String variant){
        boolean ja="jpn".equals(language)||"ja".equals(language),zh=chinese(language);
        String mode=testMode();
        return (ja&&!"noJapanese".equals(mode))||(zh&&!"noChinese".equals(mode))
                ?TextToSpeech.LANG_COUNTRY_AVAILABLE:TextToSpeech.LANG_NOT_SUPPORTED;
    }
    @Override protected int onLoadLanguage(String language,String country,String variant){return onIsLanguageAvailable(language,country,variant);}
    @Override protected void onStop(){stopped=true;}
    @Override protected void onSynthesizeText(SynthesisRequest request,SynthesisCallback callback){
        stopped=false;
        try{
            JSONObject entry=new JSONObject().put("text",request.getCharSequenceText().toString()).put("language",request.getLanguage()).put("time",System.currentTimeMillis()).put("rate",request.getSpeechRate());
            synchronized(trace){
                if(sessionMode!=null)trace.add(entry.toString());
                else try(FileOutputStream output=openFileOutput("utterances.jsonl",MODE_APPEND)){output.write((entry.toString()+"\n").getBytes(StandardCharsets.UTF_8));}
            }
        }catch(Exception ignored){}
        String mode=testMode();if(mode.equals("error")||(mode.equals("errorChinese")&&chinese(request.getLanguage()))){callback.start(16000,AudioFormat.ENCODING_PCM_16BIT,1);callback.error(TextToSpeech.ERROR_SYNTHESIS);callback.done();return;}
        callback.start(16000,AudioFormat.ENCODING_PCM_16BIT,1);
        if(mode.equals("hang")){long until=System.currentTimeMillis()+60000;while(!stopped&&System.currentTimeMillis()<until){try{Thread.sleep(100);}catch(InterruptedException e){Thread.currentThread().interrupt();break;}}return;}
        byte[] silence=new byte[3200];
        for(int i=0;i<8&&!stopped;i++){
            try{Thread.sleep(100);}catch(InterruptedException e){Thread.currentThread().interrupt();break;}
            callback.audioAvailable(silence,0,silence.length);
        }
        if(!stopped)callback.done();
    }
}
