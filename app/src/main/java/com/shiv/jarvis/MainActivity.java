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
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.io.PrintWriter;
import java.io.StringWriter;

public class MainActivity extends Activity {
    static final int CY = Color.parseColor("#19E3FF");
    static final int GOLD = Color.parseColor("#FFB300");
    static final int BG = Color.parseColor("#02070B");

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
            diagView.setText(c + d);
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
        g.setColor(filled ? CY : Color.parseColor("#06222F"));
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

        TextView sub = text("JUST A RATHER VERY INTELLIGENT SYSTEM", 9, Color.parseColor("#5FA8B8"), false);
        sub.setLetterSpacing(0.12f);
        root.addView(sub);

        reactor = new ReactorView(this);
        root.addView(reactor, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(300)));

        stateView = text("STANDBY", 13, GOLD, true);
        stateView.setLetterSpacing(0.12f);
        root.addView(stateView);

        status = text("Tap START, then say:  Jarvis, open YouTube", 12, Color.parseColor("#9FD8E6"), false);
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

        TextView logLabel = text("// SYSTEM LOG", 10, GOLD, true);
        logLabel.setGravity(Gravity.START);
        logLabel.setPadding(0, dp(18), 0, dp(4));
        root.addView(logLabel, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));

        diagView = text("", 11, Color.parseColor("#7FD6E8"), false);
        diagView.setGravity(Gravity.START);
        diagView.setPadding(dp(10), dp(10), dp(10), dp(10));
        GradientDrawable box = new GradientDrawable();
        box.setColor(Color.parseColor("#04141C"));
        box.setStroke(dp(1), Color.parseColor("#0A7FA0"));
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
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF r = new RectF();
    private boolean on = false;
    private boolean talk = false;
    private long pulseAt = 0;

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

    private void arc(Canvas c, float cx, float cy, float rad, float start, float sweep, float width, int color) {
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(width);
        p.setColor(color);
        p.setShadowLayer(10, 0, 0, color);
        r.set(cx - rad, cy - rad, cx + rad, cy + rad);
        c.drawArc(r, start, sweep, false, p);
        p.clearShadowLayer();
    }

    @Override
    protected void onDraw(Canvas c) {
        super.onDraw(c);
        float w = getWidth();
        float h = getHeight();
        float cx = w / 2f;
        float cy = h / 2f;
        float R = Math.min(w, h) / 2f - 10f;
        long now = System.currentTimeMillis();
        float t = now / 1000f;
        float speed = on ? 1f : 0.25f;
        float beat = 0.5f + 0.5f * (float) Math.sin(t * (talk ? 9f : on ? 3f : 1.2f));
        float flash = Math.max(0f, 1f - (now - pulseAt) / 700f);
        int main = on ? MainActivity.CY : Color.parseColor("#2A7F90");
        int bright = on ? Color.parseColor("#BFF8FF") : Color.parseColor("#5FA8B8");

        // soft glow
        int ga = (int) Math.min(255, (on ? 70 : 30) + 70 * beat + 90 * flash);
        p.setStyle(Paint.Style.FILL);
        p.setShader(new RadialGradient(cx, cy, R, new int[]{Color.argb(ga, 25, 227, 255),
                Color.TRANSPARENT}, null, Shader.TileMode.CLAMP));
        c.drawCircle(cx, cy, R, p);
        p.setShader(null);

        // outer thin ring
        arc(c, cx, cy, R * 0.98f, 0, 360, 1.5f, Color.argb(120, 25, 227, 255));

        // gold brackets
        float rot1 = t * 12f * speed;
        for (int i = 0; i < 4; i++) {
            arc(c, cx, cy, R * 0.9f, rot1 + i * 90f - 12f, 24f, 5f, MainActivity.GOLD);
        }

        // tick ring
        c.save();
        c.rotate(-t * 8f * speed, cx, cy);
        p.setStyle(Paint.Style.STROKE);
        p.setColor(Color.argb(200, 25, 227, 255));
        for (int i = 0; i < 72; i++) {
            float len = (i % 6 == 0) ? R * 0.07f : R * 0.035f;
            p.setStrokeWidth((i % 6 == 0) ? 2.5f : 1.2f);
            c.drawLine(cx, cy - R * 0.82f, cx, cy - R * 0.82f + len, p);
            c.rotate(5f, cx, cy);
        }
        c.restore();

        // segmented ring
        float rot2 = t * 30f * speed;
        for (int i = 0; i < 6; i++) {
            arc(c, cx, cy, R * 0.68f, rot2 + i * 60f, 40f, 10f, main);
        }

        // dashed ring
        c.save();
        c.rotate(-t * 20f * speed, cx, cy);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(2f);
        p.setColor(Color.argb(170, 25, 227, 255));
        p.setPathEffect(new DashPathEffect(new float[]{6f, 10f}, 0f));
        c.drawCircle(cx, cy, R * 0.55f, p);
        p.setPathEffect(null);
        c.restore();

        // inner triple arcs
        float rot3 = -t * 45f * speed;
        for (int i = 0; i < 3; i++) {
            arc(c, cx, cy, R * 0.42f, rot3 + i * 120f, 80f, 14f, bright);
        }

        // core
        float cr = R * 0.3f * (1f + 0.06f * beat + 0.12f * flash);
        p.setStyle(Paint.Style.FILL);
        p.setShader(new RadialGradient(cx, cy, cr, new int[]{Color.WHITE, main, Color.TRANSPARENT},
                new float[]{0f, 0.45f, 1f}, Shader.TileMode.CLAMP));
        c.drawCircle(cx, cy, cr, p);
        p.setShader(null);

        postInvalidateOnAnimation();
    }
}
