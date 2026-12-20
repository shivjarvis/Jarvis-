package com.shiv.jarvis;

import android.Manifest;
import android.app.Activity;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.Service;
import android.content.Intent;
import android.content.SharedPreferences;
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
import android.widget.ScrollView;
import android.widget.TextView;

import java.io.PrintWriter;
import java.io.StringWriter;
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
    private String lastCrash = "";
    private final Handler uiH = new Handler(Looper.getMainLooper());
    private final Runnable tick = new Runnable() {
        @Override public void run() {
            String c = lastCrash.isEmpty() ? "" : "LAST CRASH:\n"
                    + lastCrash.substring(0, Math.min(900, lastCrash.length())) + "\n\n";
            diagView.setText(c + JarvisService.diag);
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
        final SharedPreferences sp = getSharedPreferences("j", MODE_PRIVATE);
        lastCrash = sp.getString("crash", "");
        final Thread.UncaughtExceptionHandler prev = Thread.getDefaultUncaughtExceptionHandler();
        Thread.setDefaultUncaughtExceptionHandler((th, ex) -> {
            StringWriter sw = new StringWriter();
            ex.printStackTrace(new PrintWriter(sw));
            sp.edit().putString("crash", sw.toString()).commit();
            if (prev != null) prev.uncaughtException(th, ex);
        });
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

        ScrollView sv = new ScrollView(this);
        sv.setBackgroundColor(Color.parseColor("#04121C"));
        sv.addView(root);
        setContentView(sv);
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
        lastCrash = "";
        getSharedPreferences("j", MODE_PRIVATE).edit().remove("crash").commit();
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
