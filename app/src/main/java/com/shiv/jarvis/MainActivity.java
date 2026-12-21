package com.shiv.jarvis;

import android.Manifest;
import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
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
import java.util.ArrayList;
import java.util.Random;

public class MainActivity extends Activity {
    static final int BLUE = Color.parseColor("#22C3FF");
    static final int DEEP = Color.parseColor("#0A84FF");
    static final int GOLD = Color.parseColor("#E3A23A");
    static final int BG = Color.parseColor("#020A16");
    static final int PANEL = Color.parseColor("#06203A");
    static final int TEXT = Color.parseColor("#D8F3FF");
    static final int DIM = Color.parseColor("#6FA8C8");
    static final int LINE = Color.parseColor("#1B6FA8");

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
                stateView.setTextColor(Color.WHITE);
            } else if (JarvisService.ON) {
                stateView.setText("LISTENING  //  SAY \"JARVIS\"");
                stateView.setTextColor(BLUE);
            } else {
                stateView.setText("STANDBY");
                stateView.setTextColor(GOLD);
            }
            String c = lastCrash.isEmpty() ? "" : "LAST CRASH:\n"
                    + lastCrash.substring(0, Math.min(900, lastCrash.length())) + "\n\n";
            boolean aiOn = !getSharedPreferences("j", MODE_PRIVATE).getString("groq", "").trim().isEmpty();
            if (JarvisService.ON && !JarvisService.live.isEmpty()) {
                status.setText("HEARING: " + JarvisService.live);
            }
            diagView.setText("AI BRAIN: " + (aiOn ? "ON" : "OFF (add Groq key below)") + "\n\n" + c + d);
            uiH.postDelayed(this, 400);
        }
    };

    private int dp(float v) {
        return (int) (v * getResources().getDisplayMetrics().density + 0.5f);
    }

    private TextView text(String s, float size, int color, boolean bold, int gravity) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(size);
        t.setTextColor(color);
        t.setTypeface(Typeface.MONOSPACE, bold ? Typeface.BOLD : Typeface.NORMAL);
        t.setGravity(gravity);
        return t;
    }

    private View bar(int heightDp, int color, int topMarginDp) {
        View v = new View(this);
        v.setBackgroundColor(color);
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(heightDp));
        p.topMargin = dp(topMarginDp);
        v.setLayoutParams(p);
        return v;
    }

    private Button hudButton(String label, boolean filled, float size, View.OnClickListener l) {
        Button b = new Button(this);
        b.setText(label);
        b.setAllCaps(true);
        b.setTypeface(Typeface.MONOSPACE, Typeface.BOLD);
        b.setTextSize(size);
        b.setLetterSpacing(0.08f);
        b.setTextColor(filled ? Color.WHITE : BLUE);
        GradientDrawable g = new GradientDrawable();
        g.setCornerRadius(dp(4));
        g.setColor(filled ? DEEP : PANEL);
        g.setStroke(dp(1), filled ? BLUE : LINE);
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
        JarvisService.FRIDAY = sp.getBoolean("friday", true);
        JarvisService.RANGE = sp.getInt("range2", 0);
        JarvisService.LISTEN_EN = sp.getBoolean("listenEn", false);
        final Thread.UncaughtExceptionHandler prev = Thread.getDefaultUncaughtExceptionHandler();
        Thread.setDefaultUncaughtExceptionHandler((th, ex) -> {
            StringWriter sw = new StringWriter();
            ex.printStackTrace(new PrintWriter(sw));
            sp.edit().putString("crash", sw.toString()).commit();
            if (prev != null) prev.uncaughtException(th, ex);
        });

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(16), dp(30), dp(16), dp(24));
        root.setBackgroundColor(BG);

        root.addView(bar(2, GOLD, 0));
        root.addView(bar(1, LINE, 3));

        TextView title = text("J.A.R.V.I.S  AI", 28, Color.WHITE, true, Gravity.START);
        title.setLetterSpacing(0.1f);
        title.setPadding(dp(2), dp(16), 0, 0);
        root.addView(title);

        TextView sub = text("PERSONAL  A.I.  S.T.A.T.I.O.N.", 10, TEXT, false, Gravity.START);
        sub.setLetterSpacing(0.3f);
        sub.setPadding(dp(3), dp(4), 0, dp(6));
        root.addView(sub);

        View under = bar(1, GOLD, 0);
        under.setLayoutParams(new LinearLayout.LayoutParams(dp(230), dp(1)));
        root.addView(under);

        reactor = new ReactorView(this);
        root.addView(reactor, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(340)));

        root.addView(bar(1, LINE, 0));
        root.addView(bar(2, GOLD, 3));

        stateView = text("STANDBY", 13, GOLD, true, Gravity.CENTER);
        stateView.setLetterSpacing(0.12f);
        stateView.setPadding(0, dp(14), 0, 0);
        root.addView(stateView);

        status = text("START dabao, phir bolo:  Jarvis, YouTube kholo", 12, DIM, false, Gravity.CENTER);
        status.setPadding(0, dp(8), 0, dp(14));
        root.addView(status);

        LinearLayout row1 = row();
        row1.addView(hudButton("START", true, 14, v -> startJarvis()), weight());
        row1.addView(hudButton("STOP", false, 14, v -> {
            stopService(new Intent(this, JarvisService.class));
            status.setText("JARVIS band hai.");
        }), weight());
        root.addView(row1);

        LinearLayout row2 = row();
        final Button voiceBtn = hudButton(JarvisService.FRIDAY ? "VOICE: FRIDAY" : "VOICE: JARVIS", false, 11, null);
        voiceBtn.setOnClickListener(v -> {
            JarvisService.FRIDAY = !JarvisService.FRIDAY;
            sp.edit().putBoolean("friday", JarvisService.FRIDAY).commit();
            voiceBtn.setText(JarvisService.FRIDAY ? "VOICE: FRIDAY" : "VOICE: JARVIS");
        });
        row2.addView(voiceBtn, weight());
        final String[] rangeNames = {"MIC: ANY", "MIC: NORMAL", "MIC: NEAR ONLY"};
        final Button rangeBtn = hudButton(rangeNames[JarvisService.RANGE], false, 11, null);
        rangeBtn.setOnClickListener(v -> {
            JarvisService.RANGE = (JarvisService.RANGE + 1) % 3;
            sp.edit().putInt("range2", JarvisService.RANGE).commit();
            rangeBtn.setText(rangeNames[JarvisService.RANGE]);
        });
        row2.addView(rangeBtn, weight());
        root.addView(row2);

        LinearLayout row3 = row();
        row3.addView(hudButton("ALLOW BACKGROUND", false, 11, v ->
                startActivity(new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                        Uri.parse("package:" + getPackageName())))), weight());
        row3.addView(hudButton("NO BATTERY LIMIT", false, 11, v ->
                startActivity(new Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))), weight());
        root.addView(row3);

        LinearLayout row4 = row();
        row4.addView(hudButton("APP PERMISSIONS", false, 11, v ->
                startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                        Uri.parse("package:" + getPackageName())))), weight());
        final Button earBtn = hudButton(JarvisService.LISTEN_EN ? "EARS: ENGLISH" : "EARS: HINDI+ENG", false, 11, null);
        earBtn.setOnClickListener(v -> {
            JarvisService.LISTEN_EN = !JarvisService.LISTEN_EN;
            sp.edit().putBoolean("listenEn", JarvisService.LISTEN_EN).commit();
            earBtn.setText(JarvisService.LISTEN_EN ? "EARS: ENGLISH" : "EARS: HINDI+ENG");
        });
        row4.addView(earBtn, weight());
        root.addView(row4);

        final EditText keyBox = new EditText(this);
        keyBox.setHint("Groq API key  (gsk_...)");
        keyBox.setHintTextColor(Color.parseColor("#3F6F90"));
        keyBox.setTextColor(TEXT);
        keyBox.setTextSize(12);
        keyBox.setSingleLine(true);
        keyBox.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        keyBox.setTypeface(Typeface.MONOSPACE);
        keyBox.setPadding(dp(10), dp(10), dp(10), dp(10));
        GradientDrawable kb = new GradientDrawable();
        kb.setColor(PANEL);
        kb.setStroke(dp(1), LINE);
        kb.setCornerRadius(dp(4));
        keyBox.setBackground(kb);
        LinearLayout.LayoutParams kp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        kp.topMargin = dp(14);
        root.addView(keyBox, kp);

        LinearLayout row5 = row();
        row5.addView(hudButton("SAVE AI KEY", true, 11, v -> {
            String k = keyBox.getText().toString().trim();
            sp.edit().putString("groq", k).commit();
            keyBox.setText("");
            status.setText(k.isEmpty() ? "AI brain OFF (key nahi hai)." : "AI key save ho gayi. AI brain ON.");
        }), weight());
        row5.addView(hudButton("GET FREE KEY", false, 11, v ->
                startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse("https://console.groq.com/keys")))), weight());
        root.addView(row5);

        TextView logLabel = text("// SYSTEM LOG", 10, GOLD, true, Gravity.START);
        logLabel.setPadding(0, dp(18), 0, dp(4));
        root.addView(logLabel, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));

        diagView = text("", 11, Color.parseColor("#8FD3F5"), false, Gravity.START);
        diagView.setPadding(dp(10), dp(10), dp(10), dp(10));
        GradientDrawable box = new GradientDrawable();
        box.setColor(Color.parseColor("#031428"));
        box.setStroke(dp(1), LINE);
        box.setCornerRadius(dp(4));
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
        status.setText("JARVIS start ho raha hai...");
        try {
            startForegroundService(new Intent(this, JarvisService.class));
            status.setText("ONLINE. Bolo:  Jarvis, YouTube kholo\nAb tum app band bhi kar sakte ho.");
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
            status.setText("Mic ki permission chahiye. Allow karke dobara START dabao.");
        }
    }
}

class ReactorView extends View {
    private static final int N = 110;
    private final float[] bx = new float[N];
    private final float[] by = new float[N];
    private final float[] bz = new float[N];
    private final float[] sx = new float[N];
    private final float[] sy = new float[N];
    private final float[] sd = new float[N];
    private final int[] ea;
    private final int[] eb;
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path[] lp = {new Path(), new Path(), new Path()};
    private boolean on = false;
    private boolean talk = false;
    private long pulseAt = 0;
    private long last = 0;
    private float spin = 0f;

    ReactorView(Context c) {
        super(c);
        Random rnd = new Random(11);
        for (int i = 0; i < N; i++) {
            double u = rnd.nextDouble() * 2 - 1;
            double th = rnd.nextDouble() * 2 * Math.PI;
            double rad = Math.sqrt(1 - u * u);
            double r = 0.7 + 0.3 * rnd.nextDouble();
            bx[i] = (float) (r * rad * Math.cos(th));
            by[i] = (float) (r * u);
            bz[i] = (float) (r * rad * Math.sin(th));
        }
        ArrayList<int[]> es = new ArrayList<>();
        float thr = 0.38f * 0.38f;
        for (int i = 0; i < N; i++) {
            for (int j = i + 1; j < N; j++) {
                float dx = bx[i] - bx[j];
                float dy = by[i] - by[j];
                float dz = bz[i] - bz[j];
                if (dx * dx + dy * dy + dz * dz < thr) es.add(new int[]{i, j});
            }
        }
        ea = new int[es.size()];
        eb = new int[es.size()];
        for (int k = 0; k < es.size(); k++) {
            ea[k] = es.get(k)[0];
            eb[k] = es.get(k)[1];
        }
    }

    void setState(boolean on, boolean talk) {
        this.on = on;
        this.talk = talk;
    }

    void pulse() {
        pulseAt = System.currentTimeMillis();
    }

    @Override
    protected void onDraw(Canvas c) {
        super.onDraw(c);
        float w = getWidth();
        float h = getHeight();
        float cx = w / 2f;
        float cy = h / 2f;
        float Rs = Math.min(w, h) * 0.46f;
        long now = System.currentTimeMillis();
        if (last == 0) last = now;
        float dt = Math.min(0.05f, (now - last) / 1000f);
        last = now;
        float speed = talk ? 2.4f : on ? 1f : 0.35f;
        spin += dt * speed;
        float t = spin;
        float beat = 0.5f + 0.5f * (float) Math.sin(now / 1000f * (talk ? 10f : on ? 3f : 1.2f));
        float flash = Math.max(0f, 1f - (now - pulseAt) / 700f);
        float inten = (on ? 1f : 0.55f) * (1f + 0.5f * flash);
        float expand = 1f + (talk ? 0.06f * beat : 0.02f * beat) + 0.08f * flash;

        // soft blue glow
        int ga = (int) Math.min(255, (on ? 80 : 40) + 50 * beat + 90 * flash);
        p.setStyle(Paint.Style.FILL);
        p.setShader(new RadialGradient(cx, cy, Rs * 1.25f, new int[]{Color.argb(ga, 10, 132, 255),
                Color.TRANSPARENT}, null, Shader.TileMode.CLAMP));
        c.drawCircle(cx, cy, Rs * 1.25f, p);
        p.setShader(null);

        float a = t * 0.35f;
        float ca = (float) Math.cos(a);
        float sa = (float) Math.sin(a);
        float b = 0.55f + 0.15f * (float) Math.sin(t * 0.3f);
        float cb = (float) Math.cos(b);
        float sb = (float) Math.sin(b);
        for (int i = 0; i < N; i++) {
            float jx = 1f + 0.04f * (float) Math.sin(t * 1.3f + i) * (talk ? 2.5f : 1f);
            float x = bx[i] * expand * jx;
            float y = by[i] * expand * jx;
            float z = bz[i] * expand * jx;
            float x1 = x * ca + z * sa;
            float z1 = -x * sa + z * ca;
            float y1 = y * cb - z1 * sb;
            float z2 = y * sb + z1 * cb;
            float f = 1f / (1f - z2 * 0.2f);
            sx[i] = cx + x1 * Rs * f;
            sy[i] = cy + y1 * Rs * f;
            sd[i] = Math.max(0f, Math.min(1f, (z2 + 1f) * 0.5f));
        }

        for (Path q : lp) q.reset();
        for (int e = 0; e < ea.length; e++) {
            int i = ea[e];
            int j = eb[e];
            float d = (sd[i] + sd[j]) * 0.5f;
            int bk = d < 0.38f ? 0 : d < 0.68f ? 1 : 2;
            lp[bk].moveTo(sx[i], sy[i]);
            lp[bk].lineTo(sx[j], sy[j]);
        }
        p.setStyle(Paint.Style.STROKE);
        int[] ta = {40, 95, 175};
        for (int bk = 0; bk < 3; bk++) {
            p.setStrokeWidth(3.6f);
            p.setColor(Color.argb((int) Math.min(255, ta[bk] * 0.22f * inten), 34, 195, 255));
            c.drawPath(lp[bk], p);
            p.setStrokeWidth(1f);
            p.setColor(Color.argb((int) Math.min(255, ta[bk] * inten), 34, 195, 255));
            c.drawPath(lp[bk], p);
        }

        p.setStyle(Paint.Style.FILL);
        for (int i = 0; i < N; i++) {
            float d = sd[i];
            float r = 1.1f + 2.6f * d;
            int al = (int) Math.min(255, (90 + 160 * d) * inten);
            if (i % 4 == 0) {
                p.setColor(Color.argb(al / 4, 120, 220, 255));
                c.drawCircle(sx[i], sy[i], r * 3.2f, p);
            }
            p.setColor(Color.argb(al, 200, 240, 255));
            c.drawCircle(sx[i], sy[i], r, p);
        }

        float cr = Rs * 0.2f * (1f + 0.12f * beat + 0.35f * flash);
        p.setShader(new RadialGradient(cx, cy, cr * 2.2f, new int[]{Color.WHITE,
                Color.argb(220, 34, 195, 255), Color.TRANSPARENT},
                new float[]{0f, 0.35f, 1f}, Shader.TileMode.CLAMP));
        c.drawCircle(cx, cy, cr * 2.2f, p);
        p.setShader(null);

        postInvalidateOnAnimation();
    }
}
