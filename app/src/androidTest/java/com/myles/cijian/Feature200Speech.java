package com.myles.cijian;

import android.app.Activity;
import android.app.Instrumentation;
import android.content.*;
import android.database.MatrixCursor;
import android.os.*;
import android.speech.tts.TextToSpeech;
import org.json.JSONObject;
import java.util.*;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;

/** Real framework synthesis callbacks, silent test APK, no changes to system TTS defaults. */
public final class Feature200Speech extends Instrumentation {
    private static final String[] KEYS = {"voiceEngine", "voiceEngineZh", "languagePromptSeen",
            "languagePromptPending", "deck.policy", "readChinese", "readExample", "wordRepeats",
            "exampleRepeats", "speechGap", "traditional", "autoSpeak"};
    private static final String TEST_ZH = "你好，这是词间的中文试读。";
    private boolean allowed;
    private Activity foreground;
    private String engine;
    private Speech speech;
    private int checks;
    private final CountDownLatch bound = new CountDownLatch(1);
    private volatile IBinder control;
    private final ServiceConnection channel = new ServiceConnection() {
        @Override public void onServiceConnected(ComponentName name, IBinder service) {
            control = service;
            bound.countDown();
        }
        @Override public void onServiceDisconnected(ComponentName name) { control = null; }
    };

    @Override public void onCreate(Bundle args) {
        super.onCreate(args);
        allowed = args != null && "yes".equals(args.getString("disposable"));
        start();
    }

    private void check(boolean ok, String message) {
        if (!ok) throw new AssertionError(message);
        checks++;
    }

    private void ui(Runnable work) {
        Throwable[] thrown = {null};
        runOnMainSync(() -> { try { work.run(); } catch (Throwable t) { thrown[0] = t; } });
        if (thrown[0] != null) throw new AssertionError("Speech operation failed", thrown[0]);
    }

    private void await(String step, BooleanSupplier condition) {
        long until = SystemClock.uptimeMillis() + 25000;
        boolean[] done = {false};
        do {
            ui(() -> done[0] = condition.getAsBoolean());
            if (done[0]) return;
            SystemClock.sleep(50);
        } while (SystemClock.uptimeMillis() < until);
        throw new AssertionError("Timeout waiting for " + step);
    }

    private List<String> exchange(int action, String mode) throws RemoteException {
        IBinder binder = control;
        if (binder == null) throw new AssertionError("Test TTS control channel disconnected");
        Parcel request = Parcel.obtain(), result = Parcel.obtain();
        try {
            request.writeInterfaceToken(TestTtsEngine.CONTROL);
            if (action == TestTtsEngine.SET_MODE) request.writeString(mode);
            if (!binder.transact(action,request,result,0)) throw new AssertionError("Test control unavailable");
            result.readException();
            return action == TestTtsEngine.TRACE ? result.createStringArrayList() : Collections.emptyList();
        } finally {
            result.recycle();
            request.recycle();
        }
    }

    private void mode(String value) throws RemoteException { exchange(TestTtsEngine.SET_MODE,value); }

    private void expect(String... wanted) throws Exception {
        List<String> events = exchange(TestTtsEngine.TRACE,null);
        check(events.size() == wanted.length,"Expected " + Arrays.toString(wanted) + " but got " + events);
        for (int i=0; i<wanted.length; i++) {
            JSONObject event = new JSONObject(events.get(i));
            String language = event.getString("language");
            if ("jpn".equals(language)) language = "ja";
            if ("zho".equals(language) || "chi".equals(language)) language = "zh";
            String actual = language + ":" + event.getString("text");
            check(wanted[i].equals(actual),"Segment " + i + " expected " + wanted[i] + " got " + actual);
        }
    }

    private void complete() {
        await("end of speech", () -> !speech.isInitializing() && !speech.isSpeakingSequence());
        waitForIdleSync();
    }

    private void japaneseReady() {
        await("Japanese engine probe", () -> !speech.isInitializing());
        ui(() -> check(speech.isReady() && engine.equals(speech.activeEngine()),"Expected test Japanese engine"));
    }

    private Word example() {
        try (MatrixCursor rows = new MatrixCursor(new String[15])) {
            rows.addRow(new Object[]{"sample","猫","ねこ","猫","貓","猫がいる。","有一只猫。","","①","名","N5",0,0,"",1});
            rows.moveToFirst();
            return new Word(rows);
        }
    }

    private void exercise(SharedPreferences prefs) throws Exception {
        mode("normal");
        check(prefs.edit().putString("voiceEngine",engine).putString("voiceEngineZh",engine)
                .putString("deck.policy","manual").putBoolean("languagePromptSeen",true)
                .putBoolean("languagePromptPending",false).putBoolean("autoSpeak",false)
                .putBoolean("traditional",false).putBoolean("readChinese",true).putBoolean("readExample",true)
                .putInt("wordRepeats",1).putInt("exampleRepeats",1).putInt("speechGap",0).commit(),
                "Could not configure speech fixture");
        JSONObject settings = BackupSettings.export(prefs);
        check(!settings.has("voiceEngine") && !settings.has("voiceEngineZh"),"Engine IDs must stay device-local");
        BackupSettings.restore(prefs, new JSONObject().put("voiceEngine","other").put("voiceEngineZh","other"));
        check(engine.equals(prefs.getString("voiceEngine","")) && engine.equals(prefs.getString("voiceEngineZh","")),
                "Restoring a backup must not replace device-local engines");

        // Android 15 requires a foreground app to acquire playback focus.
        foreground = startActivitySync(new Intent(getTargetContext(),MainActivity.class)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK));
        await("foreground audio focus eligibility", foreground::hasWindowFocus);
        ui(() -> {
            speech = new Speech(getTargetContext());
            check(speech.isInitializing(),"Expected an asynchronous engine probe");
            speech.testChinese();
            check(speech.isSpeakingSequence(),"Chinese preview must queue while initializing");
            speech.stop();
            check(!speech.isSpeakingSequence(),"Stop must cancel the pending preview");
        });
        japaneseReady();
        Word word = example();
        ui(() -> speech.speakWord(word,true));
        complete();
        expect("ja:ねこ","zh:猫","ja:猫がいる。","zh:有一只猫。");

        mode("noChinese");
        ui(speech::refresh);
        japaneseReady();
        ui(() -> speech.speakWord(word,true));
        complete();
        expect("ja:ねこ","ja:猫がいる。");
        japaneseReady();

        mode("errorChinese");
        ui(speech::refresh);
        japaneseReady();
        ui(() -> speech.speakWord(word,true));
        complete();
        expect("ja:ねこ","zh:猫","ja:猫がいる。","zh:有一只猫。");
        japaneseReady();

        mode("hang");
        ui(speech::refresh);
        japaneseReady();
        ui(speech::testChinese);
        long limit=SystemClock.uptimeMillis()+35000;
        boolean[] playing={true};
        do{
            SystemClock.sleep(125);
            ui(()->playing[0]=speech.isSpeakingSequence());
        }while(playing[0]&&SystemClock.uptimeMillis()<limit);
        check(!playing[0],"Chinese timeout did not release the playback queue");
        expect("zh:" + TEST_ZH);
        japaneseReady();
        mode("normal");
        ui(()->speech.speak("ねこ",true));
        complete();
        expect("ja:ねこ");

        // No shared Japanese connection here. Chinese must obtain its own connection.
        mode("noJapanese");
        ui(() -> {
            speech.refresh();
            speech.testChinese();
            check(speech.isSpeakingSequence(),"Chinese-only preview was lost during refresh");
        });
        complete();
        expect("zh:" + TEST_ZH);
        ui(() -> {
            check(!speech.isReady(),"Chinese preview must not mark Japanese ready");
            speech.testChinese();
        });
        complete();
        expect("zh:" + TEST_ZH,"zh:" + TEST_ZH);

        mode("normal");
        check(prefs.edit().putString("voiceEngineZh","missing.cijian.invalid").commit(),"Invalid fixture");
        ui(speech::refresh);
        japaneseReady();
        check("AUTO".equals(prefs.getString("voiceEngineZh","")),"Missing Chinese package was not reset");
        check(engine.equals(prefs.getString("voiceEngine","")),"Chinese recovery changed the Japanese preference");
        ui(speech::testChinese);
        complete();
        expect("zh:" + TEST_ZH);
    }

    private void runFixture() throws Exception {
        Context target = getTargetContext();
        engine = getContext().getPackageName();
        check(engine.equals(target.getPackageName()+".test"),"Unexpected instrumentation package");
        SharedPreferences prefs = new Prefs(target).data;
        Map<String,?> original = prefs.getAll();
        Intent intent = new Intent(TextToSpeech.Engine.INTENT_ACTION_TTS_SERVICE)
                .setComponent(new ComponentName(engine,TestTtsEngine.class.getName()));
        // Separate the fixture binding from normal Android TTS bindings to the same service.
        if (Build.VERSION.SDK_INT >= 29) intent.setIdentifier(TestTtsEngine.CONTROL);
        else intent.setAction(TestTtsEngine.CONTROL);
        check(target.bindService(intent,channel,Context.BIND_AUTO_CREATE),"Could not bind test control");
        try {
            check(bound.await(15,TimeUnit.SECONDS),"Test TTS control timed out");
            exercise(prefs);
        } finally {
            try {
                ui(() -> {
                    if (speech != null) speech.close();
                    if (foreground != null) foreground.finish();
                });
                waitForIdleSync();
                if (control != null) mode(null);
            } finally {
                target.unbindService(channel);
                SharedPreferences.Editor restore = prefs.edit();
                for (String key : KEYS) {
                    Object value = original.get(key);
                    if (value == null) restore.remove(key);
                    else if (value instanceof Boolean) restore.putBoolean(key,(Boolean)value);
                    else if (value instanceof Integer) restore.putInt(key,(Integer)value);
                    else if (value instanceof String) restore.putString(key,(String)value);
                }
                check(restore.commit(),"Could not restore original preferences");
            }
        }
    }

    @Override public void onStart() {
        Bundle result = new Bundle();
        int code = Activity.RESULT_CANCELED;
        try {
            check(allowed && ("ranchu".equals(Build.HARDWARE) || "goldfish".equals(Build.HARDWARE)),
                    "Disposable emulator only. Supply -e disposable yes");
            runFixture();
            result.putString("stream","PASS: " + checks + " bilingual TTS routing and cancellation checks\n");
            code = Activity.RESULT_OK;
        } catch (Throwable error) {
            result.putString("stream","FAIL: " + android.util.Log.getStackTraceString(error));
        }
        finish(code,result);
    }
}
