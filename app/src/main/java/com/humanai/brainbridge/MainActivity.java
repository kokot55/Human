package com.humanai.brainbridge;

import android.Manifest;
import android.app.Activity;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothManager;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Typeface;
import android.os.Build;
import android.os.Bundle;
import android.speech.RecognitionListener;
import android.speech.RecognizerIntent;
import android.speech.SpeechRecognizer;
import android.speech.tts.TextToSpeech;
import android.speech.tts.Voice;
import android.view.Gravity;
import android.view.MotionEvent;
import android.widget.*;
import org.json.JSONArray;
import org.json.JSONException;
import java.util.*;

public class MainActivity extends Activity {
    private static final int MIC=71, MODEL=72;
    private static final String PREFS="local_private_settings";
    private static final int BG=0xFF101318, PANEL=0xFF1A2029, BLUE=0xFF48B7FF, WHITE=0xFFF4F7FB, MUTED=0xFFABB5C2;
    private LinearLayout root, content, nav;
    private SpeechRecognizer recognizer;
    private TextToSpeech tts;
    private boolean ttsReady=false;
    private String page="Rozhovor", state="Připraveno", transcript="", reply="";
    private final ArrayList<String> history=new ArrayList<>();
    private EditText messageInput;
    private BridgeConnector bridgeConnector;
    private String connectorStatus="Konektor není nastaven.";
    private boolean activityResumed=false;
    private NeuroAudioEngine neuroAudioEngine;
    private String neuroAudioStatus="Připraveno: Alpha 10 Hz, 5 minut.";

    @Override public void onCreate(Bundle b) {
        super.onCreate(b);
        bridgeConnector = new BridgeConnector();
        getWindow().setStatusBarColor(BG); getWindow().setNavigationBarColor(BG);
        loadHistory();
        buildShell(); show(page);
        tts=new TextToSpeech(this, status -> {
            if(status==TextToSpeech.SUCCESS) {
                int r=tts.setLanguage(new Locale("cs","CZ"));
                ttsReady=r!=TextToSpeech.LANG_MISSING_DATA && r!=TextToSpeech.LANG_NOT_SUPPORTED;
            }
        });
    }
    @Override protected void onResume(){ super.onResume(); activityResumed=true; startBridgeConnection(); }
    @Override protected void onPause(){ activityResumed=false; if(neuroAudioEngine!=null)neuroAudioEngine.stop(); if(bridgeConnector!=null)bridgeConnector.stop(); super.onPause(); }
    private void startBridgeConnection(){
        if(!activityResumed||bridgeConnector==null)return;
        String url=getSharedPreferences(PREFS,0).getString("bridge_url","");
        String token=getSharedPreferences(PREFS,0).getString("bridge_token","");
        if(url.isEmpty()||token.isEmpty()){connectorStatus="Konektor není nastaven.";return;}
        bridgeConnector.start(url,token,new BridgeConnector.Listener(){
            public void onStatus(String value){connectorStatus=value;}
            public void onTask(String id,String message){processBridgeTask(id,message);}
        });
    }
    private void processBridgeTask(String id,String message){
        addHistory("ChatGPT → HUMAN: "+message);
        state="Zpracovávám zprávu z MCP konektoru lokálně…";
        String uri=getSharedPreferences(PREFS,0).getString("model_uri",null);
        LlmBridge.generate(this,uri,recentConversationPrompt(message),(result,error)->{
            String answer=error==null&&result!=null?result:"Lokální model: "+(error==null?"bez odpovědi":error);
            addHistory("HUMAN → ChatGPT: "+answer);
            if(bridgeConnector!=null)bridgeConnector.complete(id,message,answer);
            if(ttsReady&&tts!=null)tts.speak(answer,TextToSpeech.QUEUE_FLUSH,null,"human-bridge-answer");
            reply=answer;state="Odpověď odeslána přes MCP konektor.";
            if("Rozhovor".equals(page))show("Rozhovor");
        });
    }
    private void loadHistory(){
        String raw=getSharedPreferences(PREFS,0).getString("history_json","[]");
        try{
            JSONArray a=new JSONArray(raw);
            for(int i=0;i<a.length();i++)history.add(a.optString(i));
        }catch(JSONException ignored){history.clear();}
    }
    private void saveHistory(){
        JSONArray a=new JSONArray();
        for(String item:history)a.put(item);
        getSharedPreferences(PREFS,0).edit().putString("history_json",a.toString()).apply();
    }
    private void addHistory(String item){
        history.add(0,java.text.DateFormat.getDateTimeInstance().format(new Date())+"\n"+item);
        while(history.size()>200)history.remove(history.size()-1);
        saveHistory();
    }
    private int dp(float v){return (int)(v*getResources().getDisplayMetrics().density+.5f);}
    private TextView text(String s,float size,int color,boolean bold){
        TextView t=new TextView(this); t.setText(s); t.setTextSize(size); t.setTextColor(color);
        t.setGravity(Gravity.CENTER_VERTICAL); t.setTypeface(null,bold?Typeface.BOLD:Typeface.NORMAL);
        t.setPadding(dp(2),dp(5),dp(2),dp(5)); return t;
    }
    private Button button(String s){
        Button b=new Button(this); b.setText(s); b.setTextColor(WHITE); b.setAllCaps(false);
        b.setBackgroundTintList(android.content.res.ColorStateList.valueOf(PANEL)); return b;
    }
    private void buildShell(){
        root=new LinearLayout(this); root.setOrientation(1); root.setBackgroundColor(BG); setContentView(root);
        TextView brand=text("HUMAN × AI  /  BRAIN BRIDGE",15,WHITE,true);
        brand.setPadding(dp(20),dp(18),dp(18),dp(8)); root.addView(brand);
        TextView privacy=text("ONLINE CHATGPT • OFFLINE OLLAMA • HLAS",11,BLUE,true);
        privacy.setPadding(dp(20),0,dp(16),dp(12)); root.addView(privacy);
        ScrollView scroll=new ScrollView(this); content=new LinearLayout(this); content.setOrientation(1);
        content.setPadding(dp(18),dp(10),dp(18),dp(20)); scroll.addView(content);
        root.addView(scroll,new LinearLayout.LayoutParams(-1,0,1));
        nav=new LinearLayout(this); nav.setPadding(dp(6),dp(6),dp(6),dp(8)); nav.setBackgroundColor(PANEL); root.addView(nav);
        for(String p:new String[]{"Rozhovor","Zvuk","Historie","Nastavení","Diagnostika"}){
            Button b=button(p); b.setTextSize(10); nav.addView(b,new LinearLayout.LayoutParams(0,-2,1));
            b.setOnClickListener(v->show(p));
        }
    }
    private void heading(String h,String sub){content.addView(text(h,23,WHITE,true));content.addView(text(sub,14,MUTED,false));}
    private void panel(String h,String body){
        LinearLayout box=new LinearLayout(this); box.setOrientation(1); box.setPadding(dp(14),dp(10),dp(14),dp(10)); box.setBackgroundColor(PANEL);
        box.addView(text(h,16,BLUE,true)); TextView d=text(body,14,WHITE,false); d.setGravity(Gravity.TOP); box.addView(d);
        LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,-2);lp.bottomMargin=dp(12);content.addView(box,lp);
    }
    private void action(String label,Runnable run){
        Button b=button(label); LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,-2);lp.bottomMargin=dp(8);
        content.addView(b,lp);b.setOnClickListener(v->run.run());
    }
    private void show(String p){
        page=p;content.removeAllViews();
        switch(p){case "Zvuk":audioPage();break;case "Historie":historyPage();break;case "Nastavení":settingsPage();break;case "Diagnostika":diagnosticsPage();break;default:conversation();}
    }
    private void conversation(){
        heading("Hlasový most","Online ChatGPT nebo offline Ollama • český hlas");
        panel("Stav",state+"\n\nLokální jazykový model není připojen. Aplikace nebude předstírat odpovědi AI.");
        Button talk=button("●  KLEPNI A MLUV");talk.setTextSize(17);talk.setTextColor(BG);
        talk.setBackgroundTintList(android.content.res.ColorStateList.valueOf(BLUE));
        content.addView(talk,new LinearLayout.LayoutParams(-1,dp(72)));talk.setOnTouchListener((v,event)->{
            switch(event.getAction()){
                case MotionEvent.ACTION_DOWN:
                    v.setPressed(true);
                    startListening();
                    return true;
                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL:
                    v.setPressed(false);
                    stopListening();
                    return true;
                default:
                    return true;
            }
        });
        LinearLayout composer=new LinearLayout(this);
        composer.setOrientation(LinearLayout.VERTICAL);
        composer.setPadding(0,dp(12),0,dp(8));
        messageInput=new EditText(this);
        messageInput.setSingleLine(false);
        messageInput.setMinLines(2);
        messageInput.setTextColor(WHITE);
        messageInput.setHintTextColor(MUTED);
        messageInput.setHint("Napiš zprávu pro HUMAN × AI…");
        messageInput.setBackgroundTintList(android.content.res.ColorStateList.valueOf(BLUE));
        composer.addView(messageInput,new LinearLayout.LayoutParams(-1,-2));
        Button send=button("Odeslat AI zprávu");
        composer.addView(send,new LinearLayout.LayoutParams(-1,-2));
        content.addView(composer);
        send.setOnClickListener(v->sendTypedMessage());
        action("Zastavit poslech / řeč",()->stopAudio());
        panel("Přepis",transcript.isEmpty()?"Zatím žádný přepis.":transcript);
        panel("Odpověď",reply.isEmpty()?"Vyber GGUF model v Nastavení a potom použij hlasové tlačítko.":reply);
        panel("Soukromí","Rozpoznávání používá pouze Android on-device službu, pokud je dostupná. Bez ní se aplikace zastaví; žádný online fallback.");
    }
    private void startListening(){
        if(Build.VERSION.SDK_INT<31 || !SpeechRecognizer.isOnDeviceRecognitionAvailable(this)){
            state="On-device rozpoznávání není dostupné.";show("Rozhovor");return;
        }
        if(checkSelfPermission(Manifest.permission.RECORD_AUDIO)!=PackageManager.PERMISSION_GRANTED){
            requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO},MIC);return;
        }
        try{
            if(recognizer!=null)recognizer.destroy();
            recognizer=SpeechRecognizer.createOnDeviceSpeechRecognizer(this);
            recognizer.setRecognitionListener(new RecognitionListener(){
                public void onReadyForSpeech(Bundle b){state="Naslouchám…";}
                public void onBeginningOfSpeech(){}
                public void onRmsChanged(float f){}
                public void onBufferReceived(byte[] b){}
                public void onEndOfSpeech(){state="Zpracovávám místně…";}
                public void onError(int e){state="Rozpoznávání selhalo ("+e+"). Ověřte offline češtinu.";show("Rozhovor");}
                public void onResults(Bundle b){
                    ArrayList<String> r=b.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION);
                    transcript=r==null||r.isEmpty()?"":r.get(0);
                    if(!transcript.isEmpty())addHistory("Já: "+transcript);
                    state="Přepis dokončen; spouštím lokální GGUF model…";show("Rozhovor");
                    runLocalModel(transcript);
                }
                public void onPartialResults(Bundle b){}
                public void onEvent(int e,Bundle b){}
            });
            Intent i=new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH);
            i.putExtra(RecognizerIntent.EXTRA_LANGUAGE,"cs-CZ");
            i.putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE,"cs-CZ");
            i.putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE,true);
            recognizer.startListening(i);
        }catch(Exception e){state="On-device rozpoznávání nelze spustit.";show("Rozhovor");}
    }
    private String recentConversationPrompt(String latest){
        StringBuilder out=new StringBuilder();
        out.append("Dosavadní konverzace:\n");
        int count=Math.min(history.size(),8);
        for(int i=count-1;i>=0;i--){
            String item=history.get(i);
            int split=item.indexOf('\n');
            if(split>=0)item=item.substring(split+1);
            out.append(item).append('\n');
        }
        if(count==0)out.append("Začátek konverzace.\n");
        out.append("Poslední zpráva uživatele: ").append(latest).append("\n");
        out.append("Odpověz na poslední zprávu uživatele.");
        return out.toString();
    }
    private void sendTypedMessage(){
        if(messageInput==null)return;
        String value=messageInput.getText().toString().trim();
        if(value.isEmpty())return;
        transcript=value;
        addHistory("Já: "+value);
        messageInput.setText("");
        state="Zpráva předána lokálnímu modelu…";
        show("Rozhovor");
        runLocalModel(value);
    }
    private void runLocalModel(String prompt){
        String mode=getSharedPreferences(PREFS,0).getString("ai_mode","local");
        state="Offline AI v telefonu zpracovává zprávu…";
        if(mode.equals("online")){
            String relay=getSharedPreferences(PREFS,0).getString("chat_relay_url","https://human-chatgpt-relay.ferigulykas.workers.dev");
            String token=getSharedPreferences(PREFS,0).getString("chat_device_token","");
            if(token.isEmpty()){
                reply="Online relay je nasazený, ale chybí DEVICE_TOKEN. Nastav ho v Cloudflare Worker Secrets a vlož stejnou hodnotu do nastavení aplikace.";
                state="Online ChatGPT čeká na autorizaci zařízení.";
                show("Rozhovor");
                return;
            }
            state="Odesílám zprávu přes zabezpečený Cloudflare relay…";
            reply="Čekám na odpověď online AI…";
            show("Rozhovor");
            OnlineChatClient.sendAsync(relay,token,prompt,(result,error)->{
                if(isFinishing()||isDestroyed())return;
                if(error!=null){reply="Online ChatGPT: "+error;state="Online požadavek se nezdařil.";}
                else{reply=result.getText();state="Odpověď přijata přes OpenAI API.";addHistory("AI / OpenAI API: "+reply);}
                if(ttsReady&&tts!=null&&!reply.isEmpty())tts.speak(reply,TextToSpeech.QUEUE_FLUSH,null,"human-online-answer");
                show("Rozhovor");
            });
            return;
        }
                String uri=getSharedPreferences(PREFS,0).getString("model_uri",null);
        LlmBridge.generate(this,uri,recentConversationPrompt(prompt),(result,error)->{
            if(isFinishing()||isDestroyed())return;
            if(error!=null){reply="Chyba lokálního GGUF modelu: "+error;state="Inference se nezdařila.";}
            else{
                reply=result==null?"Model nevrátil odpověď.":result;
                state="Odpověď vytvořena lokálně přes GGUF.";
                addHistory("AI / GGUF: "+reply);
                if(ttsReady&&tts!=null&&!reply.isEmpty())tts.speak(reply,TextToSpeech.QUEUE_FLUSH,null,"human-answer");
            }
            show("Rozhovor");
        });
    }
    @Override public void onRequestPermissionsResult(int request,String[] p,int[] g){
        super.onRequestPermissionsResult(request,p,g);
        if(request==MIC){if(g.length>0&&g[0]==PackageManager.PERMISSION_GRANTED)startListening();else{state="Mikrofon není povolen.";show("Rozhovor");}}
    }
    private void stopListening(){
        if(recognizer!=null){
            try{recognizer.stopListening();state="Dokončuji přepis…";}
            catch(Exception e){state="Poslech ukončen.";}
        }
    }
    private void stopAudio(){if(recognizer!=null)recognizer.cancel();if(tts!=null)tts.stop();state="Zastaveno";show("Rozhovor");}
    private String bluetoothStatus(){
        if(Build.VERSION.SDK_INT>=31&&checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT)!=PackageManager.PERMISSION_GRANTED)return "Oprávnění Bluetooth nebylo uděleno; ověřte připojení v nastavení Androidu.";
        try{BluetoothManager m=getSystemService(BluetoothManager.class);BluetoothAdapter a=m==null?null:m.getAdapter();return a!=null&&a.isEnabled()?"Bluetooth zapnutý. Konkrétní audio trasu je nutné ověřit na zařízení.":"Bluetooth vypnutý nebo adaptér nedostupný.";}
        catch(Exception e){return "Stav Bluetooth nedostupný.";}
    }
    private void audioPage(){
        heading("HUMAN NeuroAudio 2.0","Zvukové studio • SOLIX Nexus ANC • bez EEG");
        panel("Zvukové studio","Vyber předvolbu nebo nastav oba kanály ručně. Rozdíl tónů je binaurální beat. Nízké rozdíly 1–4 Hz jsou zde dostupné jako poslechové experimenty, nikoli jako ověřená stimulace neuronů.");
        LinearLayout presets=new LinearLayout(this);
        presets.setOrientation(LinearLayout.VERTICAL);
        presets.setPadding(dp(12),dp(10),dp(12),dp(10));
        presets.setBackgroundColor(PANEL);
        presets.addView(text("Předvolby",16,BLUE,true));
        String[][] profiles={{"Delta · 1 Hz","200","201"},{"Delta · 2 Hz","200","202"},{"Delta · 3 Hz","200","203"},{"Delta · 4 Hz","200","204"},{"Theta · 5 Hz","200","205"},{"Theta · 6 Hz","200","206"},{"Theta · 7 Hz","200","207"},{"Theta · 8 Hz","200","208"},{"Alpha · 10 Hz","200","210"},{"Alpha · 12 Hz","200","212"},{"Beta · 14 Hz","200","214"},{"Beta · 16 Hz","200","216"},{"Beta · 20 Hz","200","220"},{"Gamma · 30 Hz","200","230"},{"Gamma · 40 Hz","200","240"}};
        for(String[] profile:profiles){
            Button b=button(profile[0]);
            presets.addView(b,new LinearLayout.LayoutParams(-1,-2));
            b.setOnClickListener(v->{leftFrequency.setText(profile[1]);rightFrequency.setText(profile[2]);updateWaveform();});
        }
        LinearLayout.LayoutParams presetLp=new LinearLayout.LayoutParams(-1,-2);presetLp.bottomMargin=dp(12);content.addView(presets,presetLp);

        content.addView(text("Vlastní nastavení tónů (Hz)",16,BLUE,true));
        LinearLayout channels=new LinearLayout(this);
        channels.setOrientation(LinearLayout.HORIZONTAL);
        leftFrequency=frequencyInput("Levý kanál", "200");
        rightFrequency=frequencyInput("Pravý kanál", "210");
        LinearLayout leftBox=new LinearLayout(this);leftBox.setOrientation(1);leftBox.addView(text("LEVÝ",11,MUTED,true));leftBox.addView(leftFrequency);
        LinearLayout rightBox=new LinearLayout(this);rightBox.setOrientation(1);rightBox.addView(text("PRAVÝ",11,MUTED,true));rightBox.addView(rightFrequency);
        channels.addView(leftBox,new LinearLayout.LayoutParams(0,-2,1));channels.addView(rightBox,new LinearLayout.LayoutParams(0,-2,1));
        content.addView(channels);
        beatValue=text("Rozdíl kanálů: 10 Hz",13,MUTED,false);content.addView(beatValue);
        android.text.TextWatcher frequencyWatcher=new android.text.TextWatcher(){
            public void beforeTextChanged(CharSequence s,int st,int count,int after){}
            public void onTextChanged(CharSequence s,int st,int before,int count){updateWaveform();}
            public void afterTextChanged(android.text.Editable e){}
        };
        leftFrequency.addTextChangedListener(frequencyWatcher);rightFrequency.addTextChangedListener(frequencyWatcher);
        waveformView=new WaveformView();
        LinearLayout.LayoutParams waveLp=new LinearLayout.LayoutParams(-1,dp(120));waveLp.topMargin=dp(10);waveLp.bottomMargin=dp(10);content.addView(waveformView,waveLp);
        content.addView(text("Rozdíl kanálů: 10 Hz (při výchozím nastavení)",13,MUTED,false));

        content.addView(text("Pulzní obálka",16,BLUE,true));
        String[] pulseLabels={"Souvislý zvuk","Jemný pulz 1 Hz","Jemný pulz 2 Hz","Jemný pulz 3 Hz","Jemný pulz 4 Hz"};
        Spinner pulseMode=new Spinner(this);
        ArrayAdapter<String> pulseAdapter=new ArrayAdapter<>(this,android.R.layout.simple_spinner_item,pulseLabels);
        pulseAdapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        pulseMode.setAdapter(pulseAdapter); pulseMode.setSelection(0); content.addView(pulseMode);
        content.addView(text("Pulzní režim plynule mění hlasitost v mírném rozsahu; nejde o klinickou stimulaci.",12,MUTED,false));

        content.addView(text("Délka experimentu",16,BLUE,true));
        SeekBar duration=new SeekBar(this);duration.setMax(29);duration.setProgress(4);content.addView(duration);
        TextView durationValue=text("5 minut",14,WHITE,true);content.addView(durationValue);
        duration.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener(){
            public void onProgressChanged(SeekBar s,int p,boolean user){durationValue.setText((p+1)+" minut");}
            public void onStartTrackingTouch(SeekBar s){}
            public void onStopTrackingTouch(SeekBar s){}
        });
        panel("Stav experimentu",neuroAudioStatus);
        panel("Hlasitost a bezpečnost","Digitální amplituda je omezena na 8 % a zvuk má pozvolný náběh i doběh. To není záruka bezpečné akustické hlasitosti (SPL), protože skutečná hlasitost závisí na sluchátkách a telefonu. Začni s nízkou hlasitostí telefonu. Při nepohodlí, bolesti hlavy, závrati nebo úzkosti experiment zastav.");
        action("Spustit zvukový experiment",()->{
            double left=parseFrequency(leftFrequency,"Levý kanál"), right=parseFrequency(rightFrequency,"Pravý kanál");
            if(Double.isNaN(left)||Double.isNaN(right))return;
            double beat=Math.abs(right-left);
            if(left<80||left>1000||right<80||right>1000||beat<1||beat>40){
                Toast.makeText(this,"Každý tón musí být 80–1000 Hz a rozdíl kanálů 1–40 Hz.",Toast.LENGTH_LONG).show();return;
            }
            if(neuroAudioEngine!=null&&neuroAudioEngine.isRunning()){
                Toast.makeText(this,"Experiment už běží.",Toast.LENGTH_SHORT).show();return;
            }
            if(neuroAudioEngine==null)neuroAudioEngine=new NeuroAudioEngine();
            int minutes=duration.getProgress()+1;
            neuroAudioStatus=String.format(Locale.US,"Přehrávání: %.1f Hz vlevo / %.1f Hz vpravo • rozdíl %.1f Hz • %d min.",left,right,beat,minutes);
            show("Zvuk");
            double pulseHz=pulseMode.getSelectedItemPosition();
            neuroAudioStatus=String.format(Locale.US,"Přehrávání: %.1f / %.1f Hz • rozdíl %.1f Hz • pulz %.0f Hz • %d min.",left,right,beat,pulseHz,minutes);
            boolean ok=neuroAudioEngine.start(left,right,minutes,pulseHz,reason->runOnUiThread(()->{
                neuroAudioStatus=reason;
                if("Zvuk".equals(page))show("Zvuk");
            }));
            if(!ok){neuroAudioStatus="AudioTrack nelze inicializovat. Zkontroluj zvukový výstup.";show("Zvuk");}
        });
        action("Zastavit experiment",()->{
            if(neuroAudioEngine!=null)neuroAudioEngine.stop();
            neuroAudioStatus="Uživatel zastavil experiment.";
            show("Zvuk");
        });
        content.addView(text("Po experimentu – subjektivní hodnocení",16,BLUE,true));
        content.addView(text("Jak se právě cítíš? Hodnocení 1–10 (1 = velmi nepříjemně, 10 = velmi příjemně).",13,MUTED,false));
        SeekBar rating=new SeekBar(this);rating.setMax(9);rating.setProgress(4);content.addView(rating,new LinearLayout.LayoutParams(-1,-2));
        TextView ratingValue=text("Hodnocení: 5 / 10",14,WHITE,true);content.addView(ratingValue);
        rating.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener(){
            public void onProgressChanged(SeekBar s,int progress,boolean user){ratingValue.setText("Hodnocení: "+(progress+1)+" / 10");}
            public void onStartTrackingTouch(SeekBar s){}
            public void onStopTrackingTouch(SeekBar s){}
        });
        EditText notes=new EditText(this);notes.setTextColor(WHITE);notes.setHintTextColor(MUTED);notes.setHint("Poznámka: nálada, pozornost, pohodlí, vlastní asociace…");notes.setMinLines(2);notes.setGravity(Gravity.TOP);content.addView(notes,new LinearLayout.LayoutParams(-1,-2));
        action("Uložit subjektivní hodnocení",()->{
            String note=notes.getText().toString().trim();
            addHistory("HUMAN NeuroAudio / "+leftFrequency.getText()+" Hz vlevo / "+rightFrequency.getText()+" Hz vpravo / subjektivní hodnocení: "+(rating.getProgress()+1)+"/10"+(note.isEmpty()?"":"\nPoznámka: "+note));
            Toast.makeText(this,"Hodnocení uloženo v lokální historii.",Toast.LENGTH_SHORT).show();
        });
        panel("Poznámka k interpretaci","Aplikace negeneruje EEG data a nečte myšlenky ani podvědomí. Záznam zachycuje pouze vlastní subjektivní hodnocení.");
        panel("Bluetooth",bluetoothStatus());
        action("Otevřít nastavení Bluetooth",()->startActivity(new Intent(android.provider.Settings.ACTION_BLUETOOTH_SETTINGS)));
    }
    private EditText leftFrequency, rightFrequency;
    private WaveformView waveformView;
    private TextView beatValue;
    private EditText frequencyInput(String hint,String value){
        EditText e=new EditText(this);e.setSingleLine(true);e.setText(value);e.setTextColor(WHITE);e.setHintTextColor(MUTED);
        e.setHint(hint);e.setInputType(android.text.InputType.TYPE_CLASS_NUMBER|android.text.InputType.TYPE_NUMBER_FLAG_DECIMAL);
        e.setSelectAllOnFocus(true);return e;
    }
    private double parseFrequency(EditText field,String label){
        try{return Double.parseDouble(field.getText().toString().trim());}
        catch(Exception e){Toast.makeText(this,"Zadej platnou frekvenci pro "+label+".",Toast.LENGTH_SHORT).show();return Double.NaN;}
    }
    private void updateWaveform(){
        if(waveformView!=null)waveformView.invalidate();
        if(beatValue!=null&&leftFrequency!=null&&rightFrequency!=null){
            try{double beat=Math.abs(Double.parseDouble(leftFrequency.getText().toString())-Double.parseDouble(rightFrequency.getText().toString()));beatValue.setText(String.format(Locale.US,"Rozdíl kanálů: %.1f Hz",beat));}
            catch(Exception ignored){beatValue.setText("Rozdíl kanálů: —");}
        }
    }
    private final class WaveformView extends android.view.View{
        private final android.graphics.Paint paint=new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
        WaveformView(){super(MainActivity.this);setBackgroundColor(PANEL);}
        @Override protected void onDraw(android.graphics.Canvas c){
            super.onDraw(c);float w=getWidth(),h=getHeight(),mid=h/2f;
            paint.setColor(0xFF34404D);paint.setStrokeWidth(1f);c.drawLine(0,mid,w,mid,paint);
            double a=200,b=210;
            try{a=Double.parseDouble(leftFrequency.getText().toString());b=Double.parseDouble(rightFrequency.getText().toString());}catch(Exception ignored){}
            paint.setStrokeWidth(dp(2));
            for(int channel=0;channel<2;channel++){
                paint.setColor(channel==0?0xFF48B7FF:0xFFFFB45C);
                android.graphics.Path path=new android.graphics.Path();
                double freq=channel==0?a:b;
                for(int x=0;x<(int)w;x++){
                    float y=mid-(float)(Math.sin(x/w*Math.PI*8*freq/200.0)*h*.32);
                    if(x==0)path.moveTo(x,y);else path.lineTo(x,y);
                }
                c.drawPath(path,paint);
            }
        }
    }
    private void historyPage(){
        heading("Historie","Záznamy jsou uloženy pouze v soukromém úložišti aplikace.");
        if(history.isEmpty())panel("Zatím prázdné","Po dokončení přepisu se zde objeví místní záznam.");
        else for(String s:history)panel("Záznam",s);
        action("Smazat historii",()->{history.clear();saveHistory();transcript="";reply="";show("Historie");});
    }
    private void settingsPage(){
        heading("Nastavení","Lokální AI a bezpečné propojení s ChatGPT");
        panel("Jazyk","Čeština (cs-CZ), pokud ji podporuje offline rozpoznávač Androidu.");
        panel("Offline režim","GGUF model běží přímo v aplikaci přes vestavěný llama.cpp runtime. Není potřeba Conduit, Ollama server ani internet.");
        panel("Český hlas","Dostupnost offline TTS závisí na instalovaných hlasových datech. Pohlaví hlasu není zaručeno.");
        panel("Režim AI","ONLINE = ChatGPT přes autorizované online připojení. OFFLINE = lokální GGUF model spuštěný přímo v aplikaci. Změna režimu se použije pro další zprávu.");
        action("Používat OFFLINE AI v telefonu",()->{getSharedPreferences(PREFS,0).edit().putString("ai_mode","local").apply();Toast.makeText(this,"Offline AI vybraná.",Toast.LENGTH_SHORT).show();show("Nastavení");});
        action("Používat ONLINE ChatGPT",()->{getSharedPreferences(PREFS,0).edit().putString("ai_mode","online").apply();Toast.makeText(this,"Online režim vybraný; autorizované připojení ještě není dokončeno.",Toast.LENGTH_LONG).show();show("Nastavení");});
        panel("Aktivní režim",getSharedPreferences(PREFS,0).getString("ai_mode","local").equals("online")?"ONLINE ChatGPT – čeká na autorizaci":"OFFLINE AI – vestavěný llama.cpp");
        action("Vybrat místní model GGUF",()->{
            Intent i=new Intent(Intent.ACTION_OPEN_DOCUMENT);i.setType("*/*");i.addCategory(Intent.CATEGORY_OPENABLE);startActivityForResult(i,MODEL);
        });
        panel("Lokální LLM","Engine llama.cpp běží na CPU ARM64. Doporučený začátek: Qwen2.5-0.5B-Instruct GGUF Q4, kontext 1024, 2 CPU vlákna. Model není součástí APK.");
        action("Stáhnout doporučený offline model (398 MB)",()->{
            state="Stahuji a ověřuji GGUF model…";
            Toast.makeText(this,"Stahování modelu začalo. Nech aplikaci otevřenou a použij Wi-Fi.",Toast.LENGTH_LONG).show();
            ModelDownloader.download(this,new ModelDownloader.Callback(){
                public void onProgress(String status){state=status;}
                public void onComplete(android.net.Uri modelUri,String error){
                    if(isFinishing()||isDestroyed())return;
                    if(error!=null){
                        state="Stažení modelu selhalo: "+error;
                        Toast.makeText(MainActivity.this,state,Toast.LENGTH_LONG).show();
                    }else{
                        getSharedPreferences(PREFS,0).edit().putString("model_uri",modelUri.toString()).putString("ai_mode","local").apply();
                        state="Offline model stažen a ověřen. Je připraven k prvnímu načtení.";
                        Toast.makeText(MainActivity.this,"Model Qwen 0.5B je připraven.",Toast.LENGTH_LONG).show();
                    }
                    show("Nastavení");
                }
            });
        });
        panel("Přímý online chat s OpenAI API","Tento relay je oddělený od MCP konektoru. API klíč zůstává uložený jako Cloudflare Worker Secret; do telefonu patří pouze samostatný DEVICE_TOKEN.");
        EditText chatRelay=new EditText(this);chatRelay.setSingleLine(true);chatRelay.setTextColor(WHITE);chatRelay.setHintTextColor(MUTED);chatRelay.setHint("https://human-chatgpt-relay.ferigulykas.workers.dev");chatRelay.setText(getSharedPreferences(PREFS,0).getString("chat_relay_url","https://human-chatgpt-relay.ferigulykas.workers.dev"));content.addView(chatRelay,new LinearLayout.LayoutParams(-1,-2));
        EditText chatToken=new EditText(this);chatToken.setSingleLine(true);chatToken.setTextColor(WHITE);chatToken.setHintTextColor(MUTED);chatToken.setHint("DEVICE_TOKEN pro online chat");chatToken.setInputType(android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD);chatToken.setText(getSharedPreferences(PREFS,0).getString("chat_device_token",""));content.addView(chatToken,new LinearLayout.LayoutParams(-1,-2));
        action("Uložit online ChatGPT připojení",()->{String u=chatRelay.getText().toString().trim();String t=chatToken.getText().toString().trim();if(!u.startsWith("https://")||t.isEmpty()){Toast.makeText(this,"Zadej HTTPS relay URL a DEVICE_TOKEN.",Toast.LENGTH_LONG).show();return;}getSharedPreferences(PREFS,0).edit().putString("chat_relay_url",u).putString("chat_device_token",t).apply();Toast.makeText(this,"Online relay nastavení uloženo.",Toast.LENGTH_SHORT).show();show("Nastavení");});
        panel("ChatGPT MCP konektor",connectorStatus+"\nTelefon musí být online a HUMAN musí být otevřený, aby přijal zprávy.");
        EditText bridgeUrl=new EditText(this);bridgeUrl.setSingleLine(true);bridgeUrl.setTextColor(WHITE);bridgeUrl.setHintTextColor(MUTED);bridgeUrl.setHint("https://název.workers.dev");bridgeUrl.setText(getSharedPreferences(PREFS,0).getString("bridge_url",""));content.addView(bridgeUrl,new LinearLayout.LayoutParams(-1,-2));
        EditText bridgeToken=new EditText(this);bridgeToken.setSingleLine(true);bridgeToken.setTextColor(WHITE);bridgeToken.setHintTextColor(MUTED);bridgeToken.setHint("Token zařízení (DEVICE_TOKEN)");bridgeToken.setInputType( android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD );bridgeToken.setText(getSharedPreferences(PREFS,0).getString("bridge_token",""));content.addView(bridgeToken,new LinearLayout.LayoutParams(-1,-2));
        action("Uložit a připojit HUMAN konektor",()->{String u=bridgeUrl.getText().toString().trim();String t=bridgeToken.getText().toString().trim();if(!u.startsWith("https://")||t.isEmpty()){Toast.makeText(this,"Zadej HTTPS adresu a token zařízení.",Toast.LENGTH_LONG).show();return;}getSharedPreferences(PREFS,0).edit().putString("bridge_url",u).putString("bridge_token",t).apply();connectorStatus="Konektor ukládám…";startBridgeConnection();show("Nastavení");});
        action("Odpojit konektor",()->{getSharedPreferences(PREFS,0).edit().remove("bridge_url").remove("bridge_token").apply();if(bridgeConnector!=null)bridgeConnector.stop();connectorStatus="Konektor odpojen.";show("Nastavení");});
    }
    @Override protected void onActivityResult(int request,int result,Intent data){
        super.onActivityResult(request,result,data);
        if(request==MODEL&&result==RESULT_OK&&data!=null){
            try { getContentResolver().takePersistableUriPermission(data.getData(), data.getFlags() & (Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_WRITE_URI_PERMISSION)); } catch (SecurityException ignored) {}
            getSharedPreferences(PREFS,0).edit().putString("model_uri",data.getData().toString()).apply();
            Toast.makeText(this,"Model vybrán. Při první otázce se importuje a načte.",Toast.LENGTH_LONG).show();
        }
    }
    private String ttsInfo(){
        if(!ttsReady||tts==null)return "Český TTS hlas není potvrzen. Zkontrolujte offline hlasová data Androidu.";
        try{Set<Voice> vs=tts.getVoices();if(vs!=null)for(Voice v:vs)if(v.getLocale().getLanguage().equals("cs")&&!v.isNetworkConnectionRequired())return "Offline český hlas: "+v.getName()+". Pohlaví není potvrzeno.";}
        catch(Exception ignored){}
        return "Offline český hlas nebyl nalezen.";
    }
    private void diagnosticsPage(){
        heading("Diagnostika","Dostupnost závisí na Android ROM a hlasových balíčcích.");
        panel("On-device ASR",Build.VERSION.SDK_INT>=31&&SpeechRecognizer.isOnDeviceRecognitionAvailable(this)?"Android uvádí on-device rozpoznávač; češtinu je nutné ověřit.":"On-device rozpoznávač API není dostupný.");
        panel("Offline TTS",ttsInfo());
        panel("Lokální LLM","llama.cpp / GGUF • "+LlmBridge.systemInfo());
        panel("SOLIX tlačítko","Nepotvrzeno bez testu na fyzických sluchátkách.");
        panel("EEG / NAOX","Není integrováno; SOLIX Nexus ANC není EEG zařízení.");
        panel("Síť","HTTPS připojení je použito pouze pro ručně nastavený MCP konektor. Bez konfigurace aplikace nic neposílá.");
    }
    @Override protected void onDestroy(){if(neuroAudioEngine!=null)neuroAudioEngine.stop();if(recognizer!=null)recognizer.destroy();if(tts!=null)tts.shutdown();if(bridgeConnector!=null)bridgeConnector.close();LlmBridge.release();super.onDestroy();}
}