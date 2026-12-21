package com.shiv.jarvis;

import android.Manifest;
import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.DashPathEffect;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.io.PrintWriter;
import java.io.StringWriter;

public class MainActivity extends Activity {
    static final int CY = Color.parseColor("#FF8A1A");
    static final int GOLD = Color.parseColor("#FFC24D");
    static final int BG = Color.parseColor("#070302");

    private TextView status;
    private TextView diagView;
    private TextView stateView;
    private ReactorView reactor;
    private String lastCrash = "";
    private String lastDiag = "";
    private final Handler uiH = new Handler(Looper.getMainLooper());
    private final Runnable tick = new Runnable() {
        @Override
        public void run() {
            String d = JarvisService.diag;
            if (!d.equals(lastDiag)) {
                lastDiag = d;
                reactor.pulse();
            }
            reactor.setState(JarvisService.ON, JarvisService.TALK);
            if (JarvisService.TALK) {
                stateView.setText("SPEAKING");
            } else if (JarvisService.ON) {
                stateView.setText("LISTENING  //  SAY \"JARVIS\"");
            } else {
                stateView.setText("STANDBY");
            }
            stateView.setTextColor(JarvisService.ON ? CY : GOLD);
            String c = lastCrash.isEmpty() ? "" : "LAST CRASH:\n"
                    + lastCrash.substring(0, Math.min(900, lastCrash.length())) + "\n\n";
            boolean aiOn = !getSharedPreferences("j", MODE_PRIVATE).getString("groq", "").trim().isEmpty();
            diagView.setText("AI BRAIN: " + (aiOn ? "ON" : "OFF (add Groq key above)") + "\n\n" + c + d);
            uiH.postDelayed(this, 400);
        }
    };

    private int dp(float v) {
        return (int) (v * getResources().getDisplayMetrics().density + 0.5f);
    }

    private TextView text(String s, float size, int color, boolean bold) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(size);
        t.setTextColor(color);
        t.setTypeface(Typeface.MONOSPACE, bold ? Typeface.BOLD : Typeface.NORMAL);
        t.setGravity(Gravity.CENTER);
        return t;
    }

    private Button hudButton(String label, boolean filled, float size, View.OnClickListener l) {
        Button b = new Button(this);
        b.setText(label);
        b.setAllCaps(true);
        b.setTypeface(Typeface.MONOSPACE, Typeface.BOLD);
        b.setTextSize(size);
        b.setLetterSpacing(0.08f);
        b.setTextColor(filled ? BG : CY);
        GradientDrawable g = new GradientDrawable();
        g.setCornerRadius(dp(6));
        g.setColor(filled ? CY : Color.parseColor("#1E0E04"));
        g.setStroke(dp(1), CY);
        b.setBackground(g);
        b.setStateListAnimator(null);
        b.setMinimumHeight(dp(48));
        b.setOnClickListener(l);
        return b;
    }

    private LinearLayout row() {
        LinearLayout r = new LinearLayout(this);
        r.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        p.topMargin = dp(8);
        r.setLayoutParams(p);
        return r;
    }

    private LinearLayout.LayoutParams weight() {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        p.leftMargin = dp(4);
        p.rightMargin = dp(4);
        return p;
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        final SharedPreferences sp = getSharedPreferences("j", MODE_PRIVATE);
        lastCrash = sp.getString("crash", "");
        JarvisService.HINDI = sp.getBoolean("hindi", true);
        JarvisService.FRIDAY = sp.getBoolean("friday", true);
        JarvisService.RANGE = sp.getInt("range", 1);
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
        root.setPadding(dp(18), dp(36), dp(18), dp(24));
        root.setBackgroundColor(BG);

        TextView title = text("J.A.R.V.I.S", 28, CY, true);
        title.setLetterSpacing(0.3f);
        title.setShadowLayer(16, 0, 0, CY);
        root.addView(title);

        TextView sub = text("JUST A RATHER VERY INTELLIGENT SYSTEM", 9, Color.parseColor("#B88A5F"), false);
        sub.setLetterSpacing(0.12f);
        root.addView(sub);

        reactor = new ReactorView(this);
        root.addView(reactor, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(300)));

        stateView = text("STANDBY", 13, GOLD, true);
        stateView.setLetterSpacing(0.12f);
        root.addView(stateView);

        status = text("Tap START, then say:  Jarvis, open YouTube", 12, Color.parseColor("#FFD9B0"), false);
        status.setPadding(0, dp(8), 0, dp(14));
        root.addView(status);

        LinearLayout row1 = row();
        row1.addView(hudButton("START", true, 14, v -> startJarvis()), weight());
        row1.addView(hudButton("STOP", false, 14, v -> {
            stopService(new Intent(this, JarvisService.class));
            status.setText("JARVIS is OFF.");
        }), weight());
        root.addView(row1);

        LinearLayout row2 = row();
        row2.addView(hudButton("ALLOW BACKGROUND", false, 11, v ->
                startActivity(new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                        Uri.parse("package:" + getPackageName())))), weight());
        row2.addView(hudButton("NO BATTERY LIMIT", false, 11, v ->
                startActivity(new Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))), weight());
        root.addView(row2);

        LinearLayout row3 = row();
        final Button langBtn = hudButton(JarvisService.HINDI ? "भाषा: हिंदी" : "LANG: ENGLISH", false, 11, null);
        langBtn.setOnClickListener(v -> {
            JarvisService.HINDI = !JarvisService.HINDI;
            sp.edit().putBoolean("hindi", JarvisService.HINDI).commit();
            langBtn.setText(JarvisService.HINDI ? "भाषा: हिंदी" : "LANG: ENGLISH");
        });
        row3.addView(langBtn, weight());
        row3.addView(hudButton("APP PERMISSIONS", false, 11, v ->
                startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                        Uri.parse("package:" + getPackageName())))), weight());
        root.addView(row3);

        LinearLayout row5 = row();
        final Button voiceBtn = hudButton(JarvisService.FRIDAY ? "VOICE: FRIDAY" : "VOICE: JARVIS", false, 11, null);
        voiceBtn.setOnClickListener(v -> {
            JarvisService.FRIDAY = !JarvisService.FRIDAY;
            sp.edit().putBoolean("friday", JarvisService.FRIDAY).commit();
            voiceBtn.setText(JarvisService.FRIDAY ? "VOICE: FRIDAY" : "VOICE: JARVIS");
        });
        row5.addView(voiceBtn, weight());
        final String[] rangeNames = {"MIC: ANY", "MIC: NORMAL", "MIC: NEAR ONLY"};
        final Button rangeBtn = hudButton(rangeNames[JarvisService.RANGE], false, 11, null);
        rangeBtn.setOnClickListener(v -> {
            JarvisService.RANGE = (JarvisService.RANGE + 1) % 3;
            sp.edit().putInt("range", JarvisService.RANGE).commit();
            rangeBtn.setText(rangeNames[JarvisService.RANGE]);
        });
        row5.addView(rangeBtn, weight());
        root.addView(row5);

        final EditText keyBox = new EditText(this);
        keyBox.setHint("Groq API key  (gsk_...)");
        keyBox.setHintTextColor(Color.parseColor("#8A5A30"));
        keyBox.setTextColor(Color.parseColor("#FFD9B0"));
        keyBox.setTextSize(12);
        keyBox.setSingleLine(true);
        keyBox.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        keyBox.setTypeface(Typeface.MONOSPACE);
        keyBox.setPadding(dp(10), dp(10), dp(10), dp(10));
        GradientDrawable kb = new GradientDrawable();
        kb.setColor(Color.parseColor("#120804"));
        kb.setStroke(dp(1), Color.parseColor("#8A3A00"));
        kb.setCornerRadius(dp(6));
        keyBox.setBackground(kb);
        LinearLayout.LayoutParams kp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        kp.topMargin = dp(14);
        root.addView(keyBox, kp);

        LinearLayout row4 = row();
        row4.addView(hudButton("SAVE AI KEY", true, 11, v -> {
            String k = keyBox.getText().toString().trim();
            sp.edit().putString("groq", k).commit();
            keyBox.setText("");
            status.setText(k.isEmpty() ? "AI brain OFF (no key)." : "AI key saved. AI brain ON.");
        }), weight());
        row4.addView(hudButton("GET FREE KEY", false, 11, v ->
                startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse("https://console.groq.com/keys")))), weight());
        root.addView(row4);

        TextView logLabel = text("// SYSTEM LOG", 10, GOLD, true);
        logLabel.setGravity(Gravity.START);
        logLabel.setPadding(0, dp(18), 0, dp(4));
        root.addView(logLabel, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));

        diagView = text("", 11, Color.parseColor("#FFC98A"), false);
        diagView.setGravity(Gravity.START);
        diagView.setPadding(dp(10), dp(10), dp(10), dp(10));
        GradientDrawable box = new GradientDrawable();
        box.setColor(Color.parseColor("#120804"));
        box.setStroke(dp(1), Color.parseColor("#8A3A00"));
        box.setCornerRadius(dp(6));
        diagView.setBackground(box);
        root.addView(diagView, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));

        ScrollView sv = new ScrollView(this);
        sv.setBackgroundColor(BG);
        sv.setFillViewport(true);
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
            status.setText("ONLINE. Say:  Jarvis, open YouTube\nYou can leave this app now.");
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

class ReactorView extends View {
    private static final int ORG = Color.parseColor("#FF7A00");
    private static final int AMB = Color.parseColor("#FFC24D");
    private static final int RED = Color.parseColor("#FF3A00");
    private static final int HOT = Color.parseColor("#FFF1C0");

    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path = new Path();
    private final RectF r = new RectF();
    private boolean on = false;
    private boolean talk = false;
    private long pulseAt = 0;
    private float spin = 0f;
    private long last = 0;

    ReactorView(Context c) {
        super(c);
        setLayerType(LAYER_TYPE_SOFTWARE, null);
    }

    void setState(boolean on, boolean talk) {
        this.on = on;
        this.talk = talk;
    }

    void pulse() {
        pulseAt = System.currentTimeMillis();
    }

    private static float fr(float x) {
        return x - (float) Math.floor(x);
    }

    @Override
    protected void onDraw(Canvas c) {
        super.onDraw(c);
        float w = getWidth();
        float h = getHeight();
        float cx = w / 2f;
        float cy = h / 2f;
        float R = Math.min(w, h) / 2f - 6f;
        long now = System.currentTimeMillis();
        if (last == 0) last = now;
        float dt = Math.min(0.05f, (now - last) / 1000f);
        last = now;
        float speed = talk ? 2.2f : on ? 1f : 0.3f;
        spin += dt * speed;
        float t = spin;
        float beat = 0.5f + 0.5f * (float) Math.sin(now / 1000f * (talk ? 10f : on ? 3f : 1.2f));
        float flash = Math.max(0f, 1f - (now - pulseAt) / 700f);
        float inten = on ? 1f : 0.45f;

        // fiery glow
        int ga = (int) Math.min(255, (on ? 90 : 40) + 60 * beat + 90 * flash);
        p.setStyle(Paint.Style.FILL);
        p.setShader(new RadialGradient(cx, cy, R, new int[]{Color.argb(ga, 255, 90, 0),
                Color.TRANSPARENT}, null, Shader.TileMode.CLAMP));
        c.drawCircle(cx, cy, R, p);
        p.setShader(null);

        // rotating wireframe sphere
        float Rs = R * 0.5f;
        float a = t * 0.6f;
        float ca = (float) Math.cos(a);
        float sa = (float) Math.sin(a);
        float cb = (float) Math.cos(0.45f);
        float sb = (float) Math.sin(0.45f);
        path.reset();
        int M = 8;
        int N = 28;
        for (int i = 0; i < M; i++) {
            float th = (float) (i * Math.PI / M);
            for (int k = 0; k <= N; k++) {
                float ph = (float) (k * 2 * Math.PI / N);
                float x0 = (float) (Math.cos(ph) * Math.cos(th));
                float z0 = (float) (Math.cos(ph) * Math.sin(th));
                float y0 = (float) Math.sin(ph);
                float x1 = x0 * ca + z0 * sa;
                float z1 = -x0 * sa + z0 * ca;
                float y1 = y0 * cb - z1 * sb;
                if (k == 0) path.moveTo(cx + x1 * Rs, cy + y1 * Rs);
                else path.lineTo(cx + x1 * Rs, cy + y1 * Rs);
            }
        }
        for (int j = 0; j < 5; j++) {
            float lat = (j - 2) * 0.5f;
            for (int k = 0; k <= N; k++) {
                float ph = (float) (k * 2 * Math.PI / N);
                float x0 = (float) (Math.cos(lat) * Math.cos(ph));
                float z0 = (float) (Math.cos(lat) * Math.sin(ph));
                float y0 = (float) Math.sin(lat);
                float x1 = x0 * ca + z0 * sa;
                float z1 = -x0 * sa + z0 * ca;
                float y1 = y0 * cb - z1 * sb;
                if (k == 0) path.moveTo(cx + x1 * Rs, cy + y1 * Rs);
                else path.lineTo(cx + x1 * Rs, cy + y1 * Rs);
            }
        }
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(1.2f);
        p.setColor(Color.argb((int) (130 * inten), 255, 70, 0));
        c.drawPath(path, p);

        // radial rays
        path.reset();
        int NR = 30;
        for (int i = 0; i < NR; i++) {
            float ang = (float) (i * 2 * Math.PI / NR + Math.sin(i * 12.9898) * 0.15);
            float len = R * (0.3f + 0.5f * (float) Math.abs(Math.sin(i * 1.7f + t * 2f))) * (0.8f + 0.4f * beat);
            float cs = (float) Math.cos(ang);
            float sn = (float) Math.sin(ang);
            path.moveTo(cx + cs * R * 0.05f, cy + sn * R * 0.05f);
            path.lineTo(cx + cs * len, cy + sn * len);
        }
        p.setStrokeWidth(1.4f);
        p.setColor(Color.argb((int) (170 * inten), 255, 190, 70));
        p.setShadowLayer(8, 0, 0, ORG);
        c.drawPath(path, p);
        p.clearShadowLayer();

        // glowing orbit swooshes
        for (int i = 0; i < 3; i++) {
            c.save();
            c.rotate(t * (18f + 12f * i) * (i % 2 == 0 ? 1f : -1f) + i * 60f, cx, cy);
            c.scale(1f, 0.38f + 0.1f * i, cx, cy);
            r.set(cx - R * 0.9f, cy - R * 0.9f, cx + R * 0.9f, cy + R * 0.9f);
            int col = i == 0 ? ORG : i == 1 ? AMB : RED;
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeCap(Paint.Cap.ROUND);
            p.setStrokeWidth(12f - 3f * i);
            p.setColor(Color.argb((int) (230 * inten), Color.red(col), Color.green(col), Color.blue(col)));
            p.setShadowLayer(14, 0, 0, col);
            c.drawArc(r, t * 50f * (i + 1), 210f, false, p);
            p.clearShadowLayer();
            p.setStrokeCap(Paint.Cap.BUTT);
            c.restore();
        }

        // sparks
        p.setStyle(Paint.Style.FILL);
        for (int i = 0; i < 70; i++) {
            float u = fr(i * 0.618034f + t * 0.07f * (0.6f + fr(i * 0.37f)));
            float ang = (float) (i * 2.39996 + t * 0.4f * (i % 2 == 0 ? 1f : -1f));
            float rad = R * (0.25f + 0.7f * u);
            float x = cx + (float) Math.cos(ang) * rad;
            float y = cy + (float) Math.sin(ang) * rad * 0.9f;
            int al = (int) (220 * (1f - u) * inten);
            p.setColor(Color.argb(al, 255, (int) (150 + 80 * fr(i * 0.13f)), 40));
            c.drawCircle(x, y, 1f + 2.2f * (1f - u) * fr(i * 0.71f + 0.3f), p);
        }

        // hot core + flare
        float cr = R * 0.16f * (1f + 0.1f * beat + 0.25f * flash);
        p.setShader(new RadialGradient(cx, cy, cr * 2f, new int[]{HOT, AMB, Color.TRANSPARENT},
                new float[]{0f, 0.4f, 1f}, Shader.TileMode.CLAMP));
        c.drawCircle(cx, cy, cr * 2f, p);
        p.setShader(null);
        float fl = R * 0.3f * (0.8f + 0.4f * beat + 0.5f * flash);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(2f);
        p.setColor(Color.argb(230, 255, 240, 200));
        p.setShadowLayer(10, 0, 0, AMB);
        c.drawLine(cx - fl, cy, cx + fl, cy, p);
        c.drawLine(cx, cy - fl, cx, cy + fl, p);
        c.drawLine(cx - fl * 0.6f, cy - fl * 0.6f, cx + fl * 0.6f, cy + fl * 0.6f, p);
        c.drawLine(cx - fl * 0.6f, cy + fl * 0.6f, cx + fl * 0.6f, cy - fl * 0.6f, p);
        p.clearShadowLayer();

        postInvalidateOnAnimation();
    }
}
