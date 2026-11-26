package com.amit.lgremote;

import android.animation.ValueAnimator;
import android.app.Activity;
import android.content.Intent;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.os.Bundle;
import android.view.MotionEvent;
import android.view.View;
import android.view.animation.LinearInterpolator;

/**
 * Animated, code-only splash screen (no XML layouts or drawables needed).
 * Fades in, draws a rotating LG-red ring and pulse, then hands off to MainActivity.
 * Tap anywhere to skip.
 */
public class SplashActivity extends Activity {

    private static final int RED = Color.parseColor("#F0352E");
    private static final int DARK = Color.parseColor("#0B0F17");
    private static final int DARK2 = Color.parseColor("#151B28");
    private static final int MUTED = Color.parseColor("#9AA7BD");

    private final RectF arcRect = new RectF();
    private boolean finished = false;
    private float t = 0f; // 0..1 animation progress

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(new SplashView(this));
    }

    private void finishSplash() {
        if (finished) return;
        finished = true;
        Intent i = new Intent(this, MainActivity.class);
        startActivity(i);
        overridePendingTransition(android.R.anim.fade_in, android.R.anim.fade_out);
        finish();
    }

    private class SplashView extends View {
        private final Paint bg = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint ring = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint pulse = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint disc = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint logo = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint title = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint sub = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint barBg = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint bar = new Paint(Paint.ANTI_ALIAS_FLAG);

        SplashView(Activity a) {
            super(a);
            ring.setStyle(Paint.Style.STROKE);
            pulse.setStyle(Paint.Style.STROKE);
            disc.setStyle(Paint.Style.FILL);
            logo.setColor(Color.WHITE);
            logo.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD));
            logo.setTextAlign(Paint.Align.CENTER);
            title.setColor(Color.WHITE);
            title.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD));
            title.setTextAlign(Paint.Align.CENTER);
            sub.setColor(MUTED);
            sub.setTextAlign(Paint.Align.CENTER);
            barBg.setColor(Color.parseColor("#2A3446"));

            ValueAnimator anim = ValueAnimator.ofFloat(0f, 1f);
            anim.setDuration(2400);
            anim.setInterpolator(new LinearInterpolator());
            anim.addUpdateListener(animation -> {
                t = (Float) animation.getAnimatedValue();
                invalidate();
            });
            anim.addListener(new android.animation.AnimatorListenerAdapter() {
                @Override
                public void onAnimationEnd(android.animation.Animator a) {
                    finishSplash();
                }
            });
            anim.start();
        }

        private float dp(float v) {
            return v * getResources().getDisplayMetrics().density;
        }

        @Override
        protected void onDraw(Canvas c) {
            super.onDraw(c);
            int w = getWidth(), h = getHeight();
            if (w == 0 || h == 0) return;

            // background: deep navy vertical gradient
            bg.setShader(new LinearGradient(0, 0, 0, h, DARK, DARK2, Shader.TileMode.CLAMP));
            c.drawRect(0, 0, w, h, bg);

            float cx = w / 2f;
            float cy = h * 0.40f;
            float radius = dp(62);

            // three expanding pulse rings
            for (int i = 0; i < 3; i++) {
                float p = (t * 2.4f + i / 3f) % 1f;
                pulse.setColor(Color.argb((int) (110 * (1f - p)), 240, 53, 46));
                pulse.setStrokeWidth(dp(2));
                c.drawCircle(cx, cy, radius + dp(16) + p * dp(120), pulse);
            }

            // rotating arc around the logo
            float spin = t * 900f;
            float outer = radius + dp(30);
            arcRect.set(cx - outer, cy - outer, cx + outer, cy + outer);
            ring.setStrokeWidth(dp(3));
            ring.setStrokeCap(Paint.Cap.ROUND);
            ring.setColor(RED);
            c.drawArc(arcRect, spin, 110, false, ring);
            ring.setColor(Color.argb(90, 240, 53, 46));
            c.drawArc(arcRect, spin + 180, 70, false, ring);

            // centre disc
            disc.setColor(RED);
            c.drawCircle(cx, cy, radius, disc);

            // LG wordmark, eased in and scaled slightly
            float appear = clamp((t - 0.05f) / 0.35f);
            logo.setAlpha((int) (255 * appear));
            logo.setTextSize(dp(44));
            Paint.FontMetrics fm = logo.getFontMetrics();
            float logoY = cy - (fm.ascent + fm.descent) / 2f;
            c.save();
            c.translate(cx, cy);
            float scale = 0.86f + 0.14f * appear;
            c.scale(scale, scale);
            c.translate(-cx, -cy);
            c.drawText("LG", cx, logoY, logo);
            c.restore();

            // title + tagline
            float ta = clamp((t - 0.34f) / 0.3f);
            title.setAlpha((int) (255 * ta));
            title.setTextSize(dp(26));
            c.drawText("MyLG Remote", cx, h * 0.60f, title);

            float sa = clamp((t - 0.48f) / 0.3f);
            sub.setAlpha((int) (255 * sa));
            sub.setTextSize(dp(13));
            c.drawText("Control your LG webOS TV", cx, h * 0.655f, sub);

            // progress bar
            float bw = Math.min(dp(220), w * 0.6f);
            float left = cx - bw / 2f, top = h * 0.80f;
            barBg.setStrokeWidth(dp(4));
            barBg.setStrokeCap(Paint.Cap.ROUND);
            c.drawLine(left, top, left + bw, top, barBg);
            bar.setStrokeWidth(dp(4));
            bar.setStrokeCap(Paint.Cap.ROUND);
            bar.setColor(RED);
            c.drawLine(left, top, left + bw * clamp(t / 0.95f), top, bar);

            sub.setAlpha((int) (150 * sa));
            sub.setTextSize(dp(11));
            c.drawText("tap to skip", cx, h * 0.86f, sub);
        }

        private float clamp(float v) {
            return v < 0 ? 0 : (v > 1 ? 1 : v);
        }

        @Override
        public boolean onTouchEvent(MotionEvent e) {
            if (e.getAction() == MotionEvent.ACTION_UP) finishSplash();
            return true;
        }
    }
}
