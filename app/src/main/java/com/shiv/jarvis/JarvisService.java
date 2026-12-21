package com.shiv.jarvis;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.Service;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.content.pm.ServiceInfo;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.provider.AlarmClock;
import android.speech.RecognitionListener;
import android.speech.RecognizerIntent;
import android.speech.SpeechRecognizer;
import android.speech.tts.TextToSpeech;
import android.speech.tts.UtteranceProgressListener;
import android.speech.tts.Voice;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Calendar;
import java.util.Date;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public class JarvisService extends Service {
    static volatile String diag = "v9 ready\n";
    static volatile boolean ON = false;
    static volatile boolean TALK = false;
    static volatile boolean HINDI = true;
    static volatile boolean FRIDAY = true;
    static volatile int RANGE = 0;
    static volatile boolean LISTEN_EN = false;
    static volatile String live = "";

    static void log(String m) {
        String t = new SimpleDateFormat("HH:mm:ss", Locale.ENGLISH).format(new Date()) + " " + m;
        String[] a = (t + "\n" + diag).split("\n");
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < Math.min(a.length, 10); i++) b.append(a[i]).append("\n");
        diag = b.toString();
    }

    private static final Pattern WAKE = Pattern.compile(
            "(j[aeo]+r+[vw]+[a-z]{0,2}s?|jarvis|harvis|garvis|travis|harvey|ज़?ा?र्?व[िी]?[सशज]़?|जार्विस|जारविस)");

    private static final String[][] KNOWN = {
            {"whatsapp|what's app|whats app|व्हाट्सएप|व्हाट्सऐप|वाट्सएप|वॉट्सऐप|वॉट्सएप", "com.whatsapp", "WhatsApp"},
            {"youtube|you tube|यूट्यूब|यू ट्यूब", "com.google.android.youtube", "YouTube"},
            {"instagram|इंस्टाग्राम", "com.instagram.android", "Instagram"},
            {"facebook|फेसबुक", "com.facebook.katana", "Facebook"},
            {"gmail|जीमेल", "com.google.android.gm", "Gmail"},
            {"chrome|क्रोम", "com.android.chrome", "Chrome"},
            {"maps|मैप", "com.google.android.apps.maps", "Maps"},
            {"telegram|टेलीग्राम", "org.telegram.messenger", "Telegram"},
            {"spotify|स्पॉटिफाई", "com.spotify.music", "Spotify"},
            {"amazon|अमेज़न|अमेजन", "in.amazon.mShop.android.shopping", "Amazon"},
            {"flipkart|फ्लिपकार्ट", "com.flipkart.android", "Flipkart"},
            {"claude|क्लाउड", "com.anthropic.claude", "Claude"},
            {"chatgpt|चैटजीपीटी", "com.openai.chatgpt", "ChatGPT"},
    };

    private static final Set<String> OPEN_WORDS = new HashSet<>(Arrays.asList(
            "open", "launch", "start", "kholo", "khol", "khole", "chalu", "chalao",
            "ओपन", "खोलो", "खोल", "चालू", "शुरू", "खोलिए", "खोलना"));
    private static final Set<String> STOP_WORDS = new HashSet<>(Arrays.asList(
            "karo", "kar", "do", "de", "the", "app", "please", "my", "phone", "in", "on",
            "करो", "दो", "दीजिए", "ऐप", "एप", "को", "का", "की", "के", "जी"));

    private final Handler h = new Handler(Looper.getMainLooper());
    private final Runnable listenTask = this::listen;
    private SpeechRecognizer sr;
    private TextToSpeech tts;
    private boolean triedDefaultEngine = false;
    private boolean ttsReady = false;
    private boolean voiceHi = false;
    private boolean voiceSet = false;
    private boolean speaking = false;
    private boolean listening = false;
    private boolean running = false;
    private long armedAt = 0;
    private float peak = -100f;
    private String voiceKey = "";
    private final ArrayList<String[]> hist = new ArrayList<>();

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    @Override
    public void onCreate() {
        super.onCreate();
        log("service created");
        try {
            init();
        } catch (Throwable t) {
            log("CRASH: " + t);
        }
    }

    private void init() {
        HINDI = getSharedPreferences("j", MODE_PRIVATE).getBoolean("hindi", true);
        FRIDAY = getSharedPreferences("j", MODE_PRIVATE).getBoolean("friday", true);
        RANGE = getSharedPreferences("j", MODE_PRIVATE).getInt("range2", 0);
        LISTEN_EN = getSharedPreferences("j", MODE_PRIVATE).getBoolean("listenEn", false);
        NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
        nm.createNotificationChannel(new NotificationChannel("jarvis", "JARVIS",
                NotificationManager.IMPORTANCE_LOW));
        Notification n = new Notification.Builder(this, "jarvis")
                .setContentTitle("JARVIS is listening")
                .setContentText("Say \"Jarvis\" and then your command")
                .setSmallIcon(android.R.drawable.ic_btn_speak_now)
                .setOngoing(true)
                .build();
        if (Build.VERSION.SDK_INT >= 29) {
            startForeground(1, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE);
        } else {
            startForeground(1, n);
        }

        tts = new TextToSpeech(this, this::onTtsInit, "com.google.android.tts");

        boolean avail = SpeechRecognizer.isRecognitionAvailable(this);
        log("speech service available: " + avail);
        if (avail) {
            sr = SpeechRecognizer.createSpeechRecognizer(this);
            sr.setRecognitionListener(new RecognitionListener() {
                @Override public void onReadyForSpeech(Bundle p) { live = ""; }
                @Override public void onBeginningOfSpeech() { }
                @Override public void onRmsChanged(float v) { if (v > peak) peak = v; }
                @Override public void onBufferReceived(byte[] b) { }
                @Override public void onEndOfSpeech() { }
                @Override
                public void onPartialResults(Bundle b) {
                    ArrayList<String> pr = b.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION);
                    if (pr != null && !pr.isEmpty()) live = pr.get(0);
                }
                @Override public void onEvent(int t, Bundle b) { }

                @Override
                public void onError(int e) {
                    listening = false;
                    if (e != SpeechRecognizer.ERROR_NO_MATCH && e != SpeechRecognizer.ERROR_SPEECH_TIMEOUT) {
                        log("mic error " + e);
                    }
                    long delay = (e == SpeechRecognizer.ERROR_RECOGNIZER_BUSY
                            || e == SpeechRecognizer.ERROR_TOO_MANY_REQUESTS) ? 2000 : 150;
                    if (e == SpeechRecognizer.ERROR_CLIENT) { sr.cancel(); }
                    if (running && !speaking) h.postDelayed(listenTask, delay);
                }

                @Override
                public void onResults(Bundle b) {
                    listening = false;
                    ArrayList<String> r = b.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION);
                    if (r != null && !r.isEmpty()) {
                        String pick = r.get(0);
                        boolean wakeSeen = false;
                        for (String x : r) {
                            if (WAKE.matcher(x.toLowerCase(Locale.ROOT)).find()) { pick = x; wakeSeen = true; break; }
                        }
                        boolean armed = System.currentTimeMillis() - armedAt < 6000;
                        if (wakeSeen || armed) {
                            float need = RANGE == 0 ? -100f : RANGE == 1 ? 3.5f : 6.0f;
                            String lv = String.format(Locale.ENGLISH, "%.1f", peak);
                            if (peak >= need) {
                                log("heard: " + pick + " [" + lv + "]");
                                handle(pick);
                            } else {
                                log("ignored, too far or quiet [" + lv + "]");
                            }
                        }
                    }
                    if (running && !speaking) h.postDelayed(listenTask, 150);
                }
            });
        }
    }

    private void onTtsInit(int st) {
        if (st == TextToSpeech.SUCCESS) {
            tts.setOnUtteranceProgressListener(new UtteranceProgressListener() {
                @Override public void onStart(String id) { }
                @Override public void onDone(String id) { speaking = false; TALK = false; h.post(listenTask); }
                @Override public void onError(String id) { speaking = false; TALK = false; h.post(listenTask); }
            });
            ttsReady = true;
            log("voice ready");
            say("JARVIS online. Say Jarvis, then your command.", "Jarvis online hu. Pehle Jarvis bolo, phir apna kaam batao.");
        } else if (!triedDefaultEngine) {
            triedDefaultEngine = true;
            log("using default voice engine");
            tts = new TextToSpeech(this, this::onTtsInit);
        } else {
            log("voice FAILED " + st);
        }
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        running = true;
        ON = true;
        log("started");
        h.postDelayed(listenTask, 2500);
        return START_STICKY;
    }

    @Override
    public void onDestroy() {
        running = false;
        ON = false;
        h.removeCallbacksAndMessages(null);
        if (sr != null) { sr.destroy(); }
        if (tts != null) { tts.stop(); tts.shutdown(); }
        super.onDestroy();
    }

    private void listen() {
        if (!running || speaking || listening || sr == null) return;
        Intent i = new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH);
        i.putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM);
        i.putExtra(RecognizerIntent.EXTRA_LANGUAGE, LISTEN_EN ? "en-IN" : "hi-IN");
        i.putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true);
        i.putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 5);
        i.putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 1500L);
        i.putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS, 1200L);
        i.putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, getPackageName());
        listening = true;
        peak = -100f;
        try {
            sr.startListening(i);
        } catch (Exception e) {
            listening = false;
            h.postDelayed(listenTask, 1500);
        }
    }

    private void applyVoice() {
        String key = "en" + FRIDAY;
        if (key.equals(voiceKey)) return;
        voiceKey = key;
        try {
            int rc = tts.setLanguage(new Locale("en", "IN"));
            log("voice lang en-IN code " + rc);
            pickVoice();
            tts.setPitch(FRIDAY ? 1.08f : 0.8f);
            tts.setSpeechRate(FRIDAY ? 1.05f : 0.95f);
        } catch (Throwable t) {
            log("voice setup failed");
        }
    }

    private void pickVoice() {
        try {
            String[] pref = FRIDAY ? new String[]{"en-in-x-ena", "en-in-x-ene"}
                    : new String[]{"en-in-x-end"};
            Set<Voice> vs = tts.getVoices();
            if (vs == null) return;
            for (String k : pref) {
                for (Voice v : vs) {
                    if (v.getName().toLowerCase(Locale.ROOT).contains(k)) {
                        tts.setVoice(v);
                        log("voice: " + v.getName());
                        return;
                    }
                }
            }
            for (Voice v : vs) {
                Locale l = v.getLocale();
                if (l != null && l.getLanguage().equals("en") && "IN".equals(l.getCountry())) {
                    tts.setVoice(v);
                    log("voice: " + v.getName());
                    return;
                }
            }
        } catch (Throwable t) {
            log("voice pick failed");
        }
    }

    private void say(String en, String hi) {
        if (!ttsReady) return;
        applyVoice();
        speaking = true;
        TALK = true;
        tts.speak(hi, TextToSpeech.QUEUE_FLUSH, null, "u" + System.nanoTime());
    }

    private void handle(String raw) {
        String q = raw.toLowerCase(Locale.ROOT).trim();
        Matcher m = WAKE.matcher(q);
        if (m.find()) {
            String cmd = q.substring(m.end()).replaceFirst("^[ ,.]+", "").trim();
            if (cmd.isEmpty()) {
                armedAt = System.currentTimeMillis();
                say("Yes?", "Haan bolo.");
                return;
            }
            run(cmd);
        } else if (System.currentTimeMillis() - armedAt < 6000) {
            armedAt = 0;
            run(q);
        }
    }

    private void launch(Intent i) {
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        try {
            startActivity(i);
        } catch (Exception e) {
            say("Sorry, I could not do that.", "Sorry yaar, ye mujhse nahi hua.");
        }
    }

    private void web(String url) {
        launch(new Intent(Intent.ACTION_VIEW, Uri.parse(url)));
    }

    private String enc(String s) {
        try { return URLEncoder.encode(s, "UTF-8"); } catch (Exception e) { return s; }
    }

    private String[] known(String q) {
        for (String[] k : KNOWN) {
            for (String key : k[0].split("\\|")) {
                if (q.contains(key)) return k;
            }
        }
        return null;
    }

    private void playYoutube(String query) {
        Intent i = new Intent(Intent.ACTION_SEARCH).setPackage("com.google.android.youtube")
                .putExtra("query", query).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        try {
            startActivity(i);
        } catch (Exception e) {
            web("https://www.youtube.com/results?search_query=" + enc(query));
        }
    }

    private void playOrOpen(String target) {
        target = target.trim();
        if (known(target) != null) {
            openApp(target, false);
            return;
        }
        say("Playing " + target + " on YouTube.", "YouTube par " + target + " laga raha hu.");
        playYoutube(target);
    }

    private void run(String q) {
        run(q, true);
    }

    private void run(String q, boolean allowAi) {
        Matcher m;
        if (q.matches("(hello|hi|hey|namaste|नमस्ते|हैलो|हेलो|नमस्कार)( there| जी)?")) {
            say("Hello Shiv. All systems online.", "Namaste Shiv. Sab systems chalu hain.");
            return;
        }
        if (q.contains("stop listening") || q.contains("go to sleep") || q.contains("सो जाओ")
                || q.contains("बंद हो जाओ")) {
            say("Going to sleep. Goodbye.", "Theek hai, main so raha hu. Bye.");
            h.postDelayed(this::stopSelf, 3000);
            return;
        }
        m = Pattern.compile("(\\d+)\\s*(hour|hr|घंटे|घंटा|minute|min|मिनट|second|sec|सेकंड|सेकेंड)").matcher(q);
        if ((q.contains("timer") || q.contains("टाइमर")) && m.find()) {
            int n = Integer.parseInt(m.group(1));
            String u = m.group(2);
            int secs = (u.startsWith("h") || u.startsWith("घ")) ? n * 3600
                    : (u.startsWith("m") || u.startsWith("म")) ? n * 60 : n;
            Intent t = new Intent(AlarmClock.ACTION_SET_TIMER)
                    .putExtra(AlarmClock.EXTRA_LENGTH, secs)
                    .putExtra(AlarmClock.EXTRA_SKIP_UI, true);
            say("Timer set for " + n + " " + u + ".", "Timer " + n + " " + ((u.startsWith("h") || u.startsWith("घ")) ? "ghante" : (u.startsWith("m") || u.startsWith("म")) ? "minute" : "second") + " ka laga diya.");
            launch(t);
            return;
        }
        if (q.contains("alarm") || q.contains("अलार्म")) {
            m = Pattern.compile("(\\d{1,2})(?:[: ](\\d{2}))?").matcher(q);
            if (m.find()) {
                int hr = Integer.parseInt(m.group(1));
                int mn = m.group(2) == null ? 0 : Integer.parseInt(m.group(2));
                boolean pm = Pattern.compile("\\b(pm|p\\.m\\.)(?!\\w)").matcher(q).find()
                        || q.contains("शाम") || q.contains("रात") || q.contains("दोपहर");
                boolean am = Pattern.compile("\\b(am|a\\.m\\.)(?!\\w)").matcher(q).find()
                        || q.contains("सुबह");
                if (pm && hr < 12) hr += 12;
                if (am && hr == 12) hr = 0;
                if (hr <= 23 && mn <= 59) {
                    Intent a = new Intent(AlarmClock.ACTION_SET_ALARM)
                            .putExtra(AlarmClock.EXTRA_HOUR, hr)
                            .putExtra(AlarmClock.EXTRA_MINUTES, mn)
                            .putExtra(AlarmClock.EXTRA_SKIP_UI, true);
                    String tm = String.format(Locale.ENGLISH, "%d:%02d", hr, mn);
                    say("Alarm set for " + tm + ".", "Alarm " + tm + " ka laga diya.");
                    launch(a);
                    return;
                }
            }
            say("Please tell me the alarm time, like alarm 7 30 AM.", "Alarm ka time batao, jaise subah 7 baje.");
            return;
        }
        m = Pattern.compile("(\\+?\\d[\\d ]{5,}\\d)").matcher(q);
        if ((q.contains("call") || q.contains("कॉल") || q.contains("फोन") || q.contains("फ़ोन")
                || q.contains("dial")) && m.find()) {
            String num = m.group(1).replace(" ", "");
            say("Calling " + num + ".", "Call laga raha hu.");
            launch(new Intent(Intent.ACTION_DIAL, Uri.parse("tel:" + num)));
            return;
        }
        m = Pattern.compile("^(?:play|चलाओ|बजाओ)\\s+(.+?)(?:\\s+on youtube|\\s+यूट्यूब पर)?$").matcher(q);
        if (m.find()) {
            playOrOpen(m.group(1));
            return;
        }
        m = Pattern.compile("^(.+?)\\s+(?:चलाओ|बजाओ|चला दो|बजा दो|सुनाओ|चलाइए)$").matcher(q);
        if (m.find()) {
            playOrOpen(m.group(1));
            return;
        }
        m = Pattern.compile("(weather|मौसम)(.*)").matcher(q);
        if (m.find()) {
            say("Checking the weather.", "Mausam dekh raha hu.");
            web("https://www.google.com/search?q=" + enc("weather " + m.group(2)));
            return;
        }
        m = Pattern.compile("^(?:search|google|सर्च|खोजो|ढूंढो|गूगल)(?: for)?\\s+(.+)").matcher(q);
        if (m.find()) {
            say("Searching for " + m.group(1) + ".", "Google par search kar raha hu.");
            web("https://www.google.com/search?q=" + enc(m.group(1)));
            return;
        }

        String[] toks = q.replaceAll("[,.!?।]", " ").trim().split("\\s+");
        boolean hasOpen = false;
        StringBuilder sb = new StringBuilder();
        for (String w : toks) {
            if (OPEN_WORDS.contains(w)) { hasOpen = true; continue; }
            if (STOP_WORDS.contains(w)) continue;
            sb.append(w).append(' ');
        }
        String nm = sb.toString().trim();
        if (hasOpen && !nm.isEmpty()) {
            openApp(nm, false);
            return;
        }
        if (hasOpen && nm.isEmpty()) {
            armedAt = System.currentTimeMillis();
            say("Which app should I open?", "Kaun sa app kholu?");
            return;
        }
        if (known(q) != null && toks.length <= 3) {
            openApp(q, false);
            return;
        }

        if (q.contains("time") || q.contains("समय") || q.contains("टाइम") || q.contains("कितने बजे")
                || q.contains("बजा है")) {
            Calendar cal = Calendar.getInstance();
            int hh = cal.get(Calendar.HOUR);
            if (hh == 0) hh = 12;
            int mm = cal.get(Calendar.MINUTE);
            say("It is " + new SimpleDateFormat("h:mm a", Locale.ENGLISH).format(new Date()) + ".",
                    "Abhi " + hh + " bajkar " + mm + " minute hue hain.");
            return;
        }
        if (q.contains("date") || q.contains("today") || q.contains("तारीख") || q.contains("आज")) {
            say("Today is " + new SimpleDateFormat("EEEE, d MMMM yyyy", Locale.ENGLISH).format(new Date()) + ".",
                    "Aaj " + new SimpleDateFormat("EEEE, d MMMM yyyy", Locale.ENGLISH).format(new Date()) + " hai.");
            return;
        }
        if (allowAi && hasKey()) {
            askAi(q);
            return;
        }
        if (openApp(q, true)) return;
        say("Searching for " + q + ".", "Google par search kar raha hu.");
        web("https://www.google.com/search?q=" + enc(q));
    }

    private boolean hasKey() {
        return !getSharedPreferences("j", MODE_PRIVATE).getString("groq", "").trim().isEmpty();
    }

    private String systemPrompt() {
        String today = new SimpleDateFormat("EEEE, d MMMM yyyy", Locale.ENGLISH).format(new Date());
        return "You are JARVIS, a smart and warm AI assistant living on the phone of your user Shiv. "
                + "Talk to Shiv exactly like a close Indian friend: casual Hinglish, meaning Hindi written in English (Roman) letters mixed with English words, "
                + "for example 'Haan bhai, ye aise hota hai'. NEVER use Devanagari script. "
                + "Your reply is spoken aloud, so keep it short (one to three sentences), natural, with no markdown, no lists and no emojis. "
                + "If you do not know something current, say so honestly in a few words. "
                + "If Shiv asks you to do something on the phone, answer with exactly one line and nothing else, using one of these formats: "
                + "ACTION:OPEN|app name, ACTION:PLAY|song or video to play on YouTube, ACTION:SEARCH|web search query, "
                + "ACTION:CALL|phone number digits, ACTION:ALARM|HH:MM in 24 hour time, ACTION:TIMER|seconds. "
                + "Otherwise just answer the question. Today is " + today + ".";
    }

    private void askAi(final String q) {
        final String key = getSharedPreferences("j", MODE_PRIVATE).getString("groq", "").trim();
        log("thinking...");
        new Thread(() -> {
            String reply = null;
            try {
                reply = callGroq(key, q);
            } catch (Throwable t) {
                log("AI error: " + t.getMessage());
            }
            final String out = reply;
            h.post(() -> onAiReply(q, out));
        }).start();
    }

    private String readAll(InputStream is) throws Exception {
        if (is == null) return "";
        StringBuilder sb = new StringBuilder();
        try (BufferedReader br = new BufferedReader(new InputStreamReader(is, "UTF-8"))) {
            String line;
            while ((line = br.readLine()) != null) sb.append(line);
        }
        return sb.toString();
    }

    private static final String[] MODELS = {"openai/gpt-oss-120b", "openai/gpt-oss-20b"};
    private int modelIdx = 0;

    private String callGroq(String key, String q) throws Exception {
        Exception last = null;
        for (int mi = modelIdx; mi < MODELS.length; mi++) {
            try {
                String r = callGroqModel(key, q, MODELS[mi]);
                modelIdx = mi;
                return r;
            } catch (Exception e) {
                last = e;
                String m = String.valueOf(e.getMessage());
                if (!(m.startsWith("HTTP 404") || m.startsWith("HTTP 400"))) throw e;
                log("model " + MODELS[mi] + " failed, trying next");
            }
        }
        throw last;
    }

    private String callGroqModel(String key, String q, String model) throws Exception {
        JSONArray msgs = new JSONArray();
        msgs.put(new JSONObject().put("role", "system").put("content", systemPrompt()));
        for (String[] hm : hist) {
            msgs.put(new JSONObject().put("role", hm[0]).put("content", hm[1]));
        }
        msgs.put(new JSONObject().put("role", "user").put("content", q));
        JSONObject body = new JSONObject()
                .put("model", model)
                .put("messages", msgs)
                .put("max_completion_tokens", 700)
                .put("reasoning_effort", "low")
                .put("temperature", 0.6);
        HttpURLConnection c = (HttpURLConnection) new URL("https://api.groq.com/openai/v1/chat/completions").openConnection();
        c.setRequestMethod("POST");
        c.setConnectTimeout(8000);
        c.setReadTimeout(15000);
        c.setDoOutput(true);
        c.setRequestProperty("Content-Type", "application/json");
        c.setRequestProperty("Authorization", "Bearer " + key);
        c.setRequestProperty("User-Agent", "JARVIS-Android/1.0");
        try (OutputStream os = c.getOutputStream()) {
            os.write(body.toString().getBytes("UTF-8"));
        }
        int code = c.getResponseCode();
        String resp = readAll(code >= 200 && code < 300 ? c.getInputStream() : c.getErrorStream());
        if (code < 200 || code >= 300) {
            String em = "";
            try {
                em = new JSONObject(resp).getJSONObject("error").optString("message", "");
            } catch (Throwable ignore) {
            }
            if (em.length() > 70) em = em.substring(0, 70);
            throw new Exception("HTTP " + code + " " + em);
        }
        JSONObject j = new JSONObject(resp);
        JSONObject msg = j.getJSONArray("choices").getJSONObject(0).getJSONObject("message");
        String out = msg.optString("content", "").trim();
        if (out.isEmpty() || out.equals("null")) throw new Exception("empty reply");
        return out;
    }

    private void onAiReply(String q, String reply) {
        if (reply == null || reply.isEmpty()) {
            say("I could not reach my AI brain. Searching the web instead.",
                    "AI dimaag tak pahunch nahi paya, isliye Google par search kar raha hu.");
            web("https://www.google.com/search?q=" + enc(q));
            return;
        }
        int ai = reply.indexOf("ACTION:");
        if (ai >= 0) {
            String line = reply.substring(ai + 7).split("\n")[0].trim();
            String[] pa = line.split("\\|", 2);
            String type = pa[0].trim().toUpperCase(Locale.ROOT);
            String arg = pa.length > 1 ? pa[1].trim() : "";
            log("AI action: " + type + " " + arg);
            if (type.equals("OPEN")) run("open " + arg.toLowerCase(Locale.ROOT), false);
            else if (type.equals("PLAY")) run("play " + arg.toLowerCase(Locale.ROOT), false);
            else if (type.equals("SEARCH")) run("search " + arg.toLowerCase(Locale.ROOT), false);
            else if (type.equals("CALL")) run("call " + arg, false);
            else if (type.equals("ALARM")) run("alarm " + arg, false);
            else if (type.equals("TIMER")) run("timer " + arg + " seconds", false);
            else say("Sorry, I did not understand that.", "Sorry, samajh nahi aaya.");
            return;
        }
        String clean = reply.replaceAll("[*#_`]", "").trim();
        hist.add(new String[]{"user", q});
        hist.add(new String[]{"assistant", clean});
        while (hist.size() > 8) hist.remove(0);
        say(clean, clean);
    }

    private boolean launchPkg(String pkg, String label) {
        Intent li = getPackageManager().getLaunchIntentForPackage(pkg);
        if (li == null) return false;
        say("Opening " + label + ".", label + " khol raha hu.");
        launch(li);
        return true;
    }

    private boolean openApp(String name, boolean quiet) {
        String[] k = known(name);
        if (k != null && launchPkg(k[1], k[2])) return true;
        PackageManager pm = getPackageManager();
        Intent main = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER);
        List<ResolveInfo> apps = pm.queryIntentActivities(main, 0);
        String best = null;
        for (ResolveInfo ri : apps) {
            String label = ri.loadLabel(pm).toString().toLowerCase(Locale.ROOT);
            if (label.equals(name)) { best = ri.activityInfo.packageName; break; }
            if (best == null && label.length() > 2 && (label.contains(name) || name.contains(label))) {
                best = ri.activityInfo.packageName;
            }
        }
        if (best != null) {
            Intent li = pm.getLaunchIntentForPackage(best);
            if (li != null) {
                say("Opening " + name + ".", "App khol raha hu.");
                launch(li);
                return true;
            }
        }
        if (!quiet) {
            say("I could not find an app called " + name + ".", "Mujhe is naam ka app nahi mila.");
        }
        return false;
    }
}
