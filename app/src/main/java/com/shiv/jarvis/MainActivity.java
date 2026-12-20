package com.shiv.jarvis;

import android.Manifest;
import android.app.Activity;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.Service;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.content.pm.ServiceInfo;
import android.graphics.Color;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.provider.AlarmClock;
import android.provider.Settings;
import android.speech.RecognitionListener;
import android.speech.RecognizerIntent;
import android.speech.SpeechRecognizer;
import android.speech.tts.TextToSpeech;
import android.speech.tts.UtteranceProgressListener;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.net.URLEncoder;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public class MainActivity extends Activity {
    private TextView status;
    private TextView diagView;
    private final Handler uiH = new Handler(Looper.getMainLooper());
    private final Runnable tick = new Runnable() {
        @Override public void run() {
            diagView.setText(JarvisService.diag);
            uiH.postDelayed(this, 1000);
        }
    };

    private Button makeButton(String text, View.OnClickListener l) {
        Button b = new Button(this);
        b.setText(text);
        b.setOnClickListener(l);
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        p.topMargin = 28;
        b.setLayoutParams(p);
        return b;
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setGravity(Gravity.CENTER_HORIZONTAL);
        root.setPadding(48, 120, 48, 48);
        root.setBackgroundColor(Color.parseColor("#04121C"));

        TextView title = new TextView(this);
        title.setText("JARVIS");
        title.setTextSize(34);
        title.setTextColor(Color.parseColor("#19E3FF"));
        title.setGravity(Gravity.CENTER);
        root.addView(title);

        status = new TextView(this);
        status.setText("Step 1: tap the buttons below one by one.\nStep 2: tap START and say: Jarvis, open YouTube");
        status.setTextSize(15);
        status.setTextColor(Color.parseColor("#D5F6FF"));
        status.setGravity(Gravity.CENTER);
        status.setPadding(0, 32, 0, 24);
        root.addView(status);

        root.addView(makeButton("START JARVIS", v -> startJarvis()));
        root.addView(makeButton("STOP JARVIS", v -> {
            stopService(new Intent(this, JarvisService.class));
            status.setText("JARVIS is OFF.");
        }));
        root.addView(makeButton("ALLOW: open apps from background", v ->
                startActivity(new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                        Uri.parse("package:" + getPackageName())))));
        root.addView(makeButton("ALLOW: no battery limit", v ->
                startActivity(new Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))));

        diagView = new TextView(this);
        diagView.setTextSize(12);
        diagView.setTextColor(Color.parseColor("#7FB8C8"));
        diagView.setPadding(0, 36, 0, 0);
        root.addView(diagView);

        setContentView(root);
    }

    @Override
    protected void onResume() {
        super.onResume();
        uiH.post(tick);
    }

    @Override
    protected void onPause() {
        super.onPause();
        uiH.removeCallbacks(tick);
    }

    private void startJarvis() {
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO,
                    "android.permission.POST_NOTIFICATIONS"}, 1);
            return;
        }
        status.setText("Starting JARVIS...");
        try {
            startForegroundService(new Intent(this, JarvisService.class));
            status.setText("JARVIS is ON.\nSay: Jarvis, open YouTube\nYou can leave this app now.");
        } catch (Throwable t) {
            status.setText("START ERROR: " + t);
        }
    }

    @Override
    public void onRequestPermissionsResult(int code, String[] perms, int[] res) {
        super.onRequestPermissionsResult(code, perms, res);
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
            startJarvis();
        } else {
            status.setText("Microphone permission is needed. Please allow it and tap START again.");
        }
    }
}

class JarvisService extends Service {
    static volatile String diag = "";

    static void log(String m) {
        String t = new SimpleDateFormat("HH:mm:ss", Locale.ENGLISH).format(new Date()) + " " + m;
        String[] a = (t + "\n" + diag).split("\n");
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < Math.min(a.length, 10); i++) b.append(a[i]).append("\n");
        diag = b.toString();
    }

    private static final Pattern WAKE =
            Pattern.compile("(jarvis|jarvish|jarwis|travis|जार्विस|जारविस|जर्विस)");

    private final Handler h = new Handler(Looper.getMainLooper());
    private final Runnable listenTask = this::listen;
    private SpeechRecognizer sr;
    private TextToSpeech tts;
    private boolean ttsReady = false;
    private boolean speaking = false;
    private boolean listening = false;
    private boolean running = false;
    private long armedAt = 0;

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

        tts = new TextToSpeech(this, st -> {
            if (st == TextToSpeech.SUCCESS) {
                tts.setLanguage(new Locale("en", "IN"));
                tts.setOnUtteranceProgressListener(new UtteranceProgressListener() {
                    @Override public void onStart(String id) { }
                    @Override public void onDone(String id) { speaking = false; h.post(listenTask); }
                    @Override public void onError(String id) { speaking = false; h.post(listenTask); }
                });
                ttsReady = true;
                log("voice ready");
                speak("JARVIS online. Say Jarvis, then your command.");
            } else {
                log("voice FAILED " + st);
            }
        });

        boolean avail = SpeechRecognizer.isRecognitionAvailable(this);
        log("speech service available: " + avail);
        if (avail) {
            sr = SpeechRecognizer.createSpeechRecognizer(this);
            sr.setRecognitionListener(new RecognitionListener() {
                @Override public void onReadyForSpeech(Bundle p) { }
                @Override public void onBeginningOfSpeech() { }
                @Override public void onRmsChanged(float v) { }
                @Override public void onBufferReceived(byte[] b) { }
                @Override public void onEndOfSpeech() { }
                @Override public void onPartialResults(Bundle b) { }
                @Override public void onEvent(int t, Bundle b) { }

                @Override
                public void onError(int e) {
                    listening = false;
                    log("mic error " + e);
                    long delay = (e == SpeechRecognizer.ERROR_RECOGNIZER_BUSY
                            || e == SpeechRecognizer.ERROR_TOO_MANY_REQUESTS) ? 2000 : 400;
                    if (e == SpeechRecognizer.ERROR_CLIENT) { sr.cancel(); }
                    if (running && !speaking) h.postDelayed(listenTask, delay);
                }

                @Override
                public void onResults(Bundle b) {
                    listening = false;
                    ArrayList<String> r = b.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION);
                    if (r != null && !r.isEmpty()) { log("heard: " + r.get(0)); handle(r.get(0)); }
                    if (running && !speaking) h.postDelayed(listenTask, 400);
                }
            });
        }
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        running = true;
        log("started");
        h.postDelayed(listenTask, 2500);
        return START_STICKY;
    }

    @Override
    public void onDestroy() {
        running = false;
        h.removeCallbacksAndMessages(null);
        if (sr != null) { sr.destroy(); }
        if (tts != null) { tts.stop(); tts.shutdown(); }
        super.onDestroy();
    }

    private void listen() {
        if (!running || speaking || listening || sr == null) return;
        Intent i = new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH);
        i.putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM);
        i.putExtra(RecognizerIntent.EXTRA_LANGUAGE, "en-IN");
        i.putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, getPackageName());
        listening = true;
        try {
            sr.startListening(i);
        } catch (Exception e) {
            listening = false;
            h.postDelayed(listenTask, 1500);
        }
    }

    private void speak(String s) {
        if (!ttsReady) return;
        speaking = true;
        tts.speak(s, TextToSpeech.QUEUE_FLUSH, null, "u" + System.nanoTime());
    }

    private void handle(String raw) {
        String q = raw.toLowerCase(Locale.ROOT).trim();
        Matcher m = WAKE.matcher(q);
        if (m.find()) {
            String cmd = q.substring(m.end()).replaceFirst("^[ ,.]+", "").trim();
            if (cmd.isEmpty()) {
                armedAt = System.currentTimeMillis();
                speak("Yes?");
                return;
            }
            run(cmd);
        } else if (System.currentTimeMillis() - armedAt < 10000) {
            armedAt = 0;
            run(q);
        }
    }

    private void launch(Intent i) {
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        try {
            startActivity(i);
        } catch (Exception e) {
            speak("Sorry, I could not do that.");
        }
    }

    private void web(String url) {
        launch(new Intent(Intent.ACTION_VIEW, Uri.parse(url)));
    }

    private String enc(String s) {
        try { return URLEncoder.encode(s, "UTF-8"); } catch (Exception e) { return s; }
    }

    private void run(String q) {
        Matcher m;
        if (q.matches("(hello|hi|hey|namaste|नमस्ते)( there)?")) {
            speak("Hello Shiv. All systems online.");
            return;
        }
        if (q.contains("stop listening") || q.contains("go to sleep")) {
            speak("Going to sleep. Goodbye.");
            h.postDelayed(this::stopSelf, 2500);
            return;
        }
        m = Pattern.compile("(\\d+)\\s*(hour|hr|minute|min|second|sec)").matcher(q);
        if (q.contains("timer") && m.find()) {
            int n = Integer.parseInt(m.group(1));
            String u = m.group(2);
            int secs = u.startsWith("h") ? n * 3600 : u.startsWith("m") ? n * 60 : n;
            Intent t = new Intent(AlarmClock.ACTION_SET_TIMER)
                    .putExtra(AlarmClock.EXTRA_LENGTH, secs)
                    .putExtra(AlarmClock.EXTRA_SKIP_UI, true);
            speak("Timer set for " + n + " " + u + ".");
            launch(t);
            return;
        }
        if (q.contains("alarm")) {
            m = Pattern.compile("(\\d{1,2})(?:[: ](\\d{2}))?\\s*(a\\.?m\\.?|p\\.?m\\.?)?")
                    .matcher(q.substring(q.indexOf("alarm")));
            if (m.find()) {
                int hr = Integer.parseInt(m.group(1));
                int mn = m.group(2) == null ? 0 : Integer.parseInt(m.group(2));
                String ap = m.group(3);
                if (ap != null) {
                    if (ap.startsWith("p") && hr < 12) hr += 12;
                    if (ap.startsWith("a") && hr == 12) hr = 0;
                }
                if (hr <= 23 && mn <= 59) {
                    Intent a = new Intent(AlarmClock.ACTION_SET_ALARM)
                            .putExtra(AlarmClock.EXTRA_HOUR, hr)
                            .putExtra(AlarmClock.EXTRA_MINUTES, mn)
                            .putExtra(AlarmClock.EXTRA_SKIP_UI, true);
                    speak(String.format(Locale.ENGLISH, "Alarm set for %d:%02d.", hr, mn));
                    launch(a);
                    return;
                }
            }
            speak("Please tell me the alarm time, like alarm 7 30 AM.");
            return;
        }
        m = Pattern.compile("call\\s+(\\+?[\\d ]{6,})").matcher(q);
        if (m.find()) {
            String num = m.group(1).replace(" ", "");
            speak("Calling " + num + ".");
            launch(new Intent(Intent.ACTION_DIAL, Uri.parse("tel:" + num)));
            return;
        }
        m = Pattern.compile("^(play|चलाओ|बजाओ)\\s+(.+?)(\\s+on youtube)?$").matcher(q);
        if (m.find()) {
            speak("Playing " + m.group(2) + " on YouTube.");
            web("https://www.youtube.com/results?search_query=" + enc(m.group(2)));
            return;
        }
        m = Pattern.compile("(weather|मौसम)(.*)").matcher(q);
        if (m.find()) {
            speak("Checking the weather.");
            web("https://www.google.com/search?q=" + enc("weather " + m.group(2)));
            return;
        }
        m = Pattern.compile("^(search|google|सर्च|खोजो)( for)?\\s+(.+)").matcher(q);
        if (m.find()) {
            speak("Searching for " + m.group(3) + ".");
            web("https://www.google.com/search?q=" + enc(m.group(3)));
            return;
        }
        m = Pattern.compile("^(open|launch|खोलो|खोल|ओपन)\\s+(.+)").matcher(q);
        if (m.find()) {
            openApp(m.group(2).replaceAll("\\b(the|app|please)\\b", "").trim());
            return;
        }
        if (q.contains("time") || q.contains("समय") || q.contains("टाइम") || q.contains("कितने बजे")) {
            speak("It is " + new SimpleDateFormat("h:mm a", Locale.ENGLISH).format(new Date()) + ".");
            return;
        }
        if (q.contains("date") || q.contains("today") || q.contains("तारीख") || q.contains("आज")) {
            speak("Today is " + new SimpleDateFormat("EEEE, d MMMM yyyy", Locale.ENGLISH).format(new Date()) + ".");
            return;
        }
        speak("Searching for " + q + ".");
        web("https://www.google.com/search?q=" + enc(q));
    }

    private String alias(String n) {
        if (n.contains("व्हाट्सएप") || n.contains("वाट्सएप")) return "whatsapp";
        if (n.contains("यूट्यूब")) return "youtube";
        if (n.contains("इंस्टाग्राम")) return "instagram";
        if (n.contains("फेसबुक")) return "facebook";
        if (n.contains("कैमरा")) return "camera";
        return n;
    }

    private void openApp(String name) {
        name = alias(name);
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
                speak("Opening " + name + ".");
                launch(li);
                return;
            }
        }
        speak("I could not find an app called " + name + ".");
    }
}
