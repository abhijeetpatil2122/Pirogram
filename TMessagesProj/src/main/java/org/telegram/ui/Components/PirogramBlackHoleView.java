/*
 * Pirogram — black hole clear-history animation.
 *
 * Concept credit: "BlackHoleDelete" by riveauxmia
 * (https://github.com/riveauxmia/telegram-black-hole-delete), an iOS
 * UIKit + Metal prototype with no licence file in the repository.
 * No source code was copied; this is an original, lightweight Android
 * Canvas reimplementation of the concept (messages spiral into a dark
 * vortex with a glowing accretion ring, then vanish) tuned for low-end
 * devices: capped particle counts, no bitmaps, no blur, one View.
 *
 * Licensed under GNU GPL v. 2 or later, like the rest of this client.
 */

package org.telegram.ui.Components;

import android.app.Activity;
import android.content.Context;
import android.content.ContextWrapper;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.os.SystemClock;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.FileLog;

/**
 * Full-screen overlay shown when the user confirms "Clear history".
 * Message-like pills spiral into a black hole at the centre, then the
 * supplied completion runnable (the real clear-history delegate call)
 * runs exactly once. Tapping anywhere skips straight to completion, so
 * the animation can never block or swallow the actual deletion.
 */
public class PirogramBlackHoleView extends View {

    private static final long DURATION_MS = 1500;
    private static final int PILL_COUNT = 26;
    private static final int STAR_COUNT = 40;

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF rect = new RectF();

    // Deterministic pseudo-random pill layout (no allocation per frame).
    private final float[] pillAngle = new float[PILL_COUNT];
    private final float[] pillRadius = new float[PILL_COUNT];
    private final float[] pillWidth = new float[PILL_COUNT];
    private final float[] pillDelay = new float[PILL_COUNT];
    private final int[] pillColor = new int[PILL_COUNT];
    private final float[] starX = new float[STAR_COUNT];
    private final float[] starY = new float[STAR_COUNT];
    private final float[] starR = new float[STAR_COUNT];

    private Runnable onDone;
    private boolean finished;
    private long startTime;

    private PirogramBlackHoleView(Context context) {
        super(context);
        setContentDescription("Clearing chat history");
        int[] colors = {
                0xFFFFFFFF, 0xFFDCE8D5, 0xFFCFE3F7, 0xFFE8E8E8, 0xFFD9F2E4
        };
        long seed = 0x9E3779B97F4A7C15L;
        for (int i = 0; i < PILL_COUNT; i++) {
            seed = seed * 6364136223846793005L + 1442695040888963407L;
            float r1 = ((seed >>> 33) & 0xFFFF) / 65535f;
            seed = seed * 6364136223846793005L + 1442695040888963407L;
            float r2 = ((seed >>> 33) & 0xFFFF) / 65535f;
            seed = seed * 6364136223846793005L + 1442695040888963407L;
            float r3 = ((seed >>> 33) & 0xFFFF) / 65535f;
            pillAngle[i] = r1 * (float) (Math.PI * 2);
            pillRadius[i] = 0.35f + r2 * 0.65f;
            pillWidth[i] = AndroidUtilities.dp(52) + r3 * AndroidUtilities.dp(90);
            pillDelay[i] = r2 * 0.25f;
            pillColor[i] = colors[i % colors.length];
        }
        for (int i = 0; i < STAR_COUNT; i++) {
            seed = seed * 6364136223846793005L + 1442695040888963407L;
            starX[i] = ((seed >>> 33) & 0xFFFF) / 65535f;
            seed = seed * 6364136223846793005L + 1442695040888963407L;
            starY[i] = ((seed >>> 33) & 0xFFFF) / 65535f;
            starR[i] = 0.6f + (((seed >>> 20) & 0xFF) / 255f) * 1.4f;
        }
    }

    /**
     * Shows the overlay on the activity behind {@code context} and runs
     * {@code onDone} exactly once, after the animation or on tap-skip.
     * Returns false (and does not run onDone) if there is no usable
     * activity, so the caller can run its action immediately instead.
     */
    public static boolean show(Context context, Runnable onDone) {
        try {
            Activity activity = unwrapActivity(context);
            if (activity == null || activity.isFinishing() || activity.isDestroyed()) {
                return false;
            }
            ViewGroup decor = (ViewGroup) activity.getWindow().getDecorView();
            PirogramBlackHoleView view = new PirogramBlackHoleView(activity);
            view.onDone = onDone;
            view.setLayoutParams(new ViewGroup.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT));
            decor.addView(view);
            view.startTime = SystemClock.uptimeMillis();
            view.postInvalidateOnAnimation();
            return true;
        } catch (Exception e) {
            FileLog.e(e);
            return false;
        }
    }

    private static Activity unwrapActivity(Context context) {
        Context c = context;
        while (c instanceof ContextWrapper) {
            if (c instanceof Activity) {
                return (Activity) c;
            }
            c = ((ContextWrapper) c).getBaseContext();
        }
        return c instanceof Activity ? (Activity) c : null;
    }

    private void finish() {
        if (finished) {
            return;
        }
        finished = true;
        ViewGroup parent = (ViewGroup) getParent();
        if (parent != null) {
            parent.removeView(this);
        }
        Runnable done = onDone;
        onDone = null;
        if (done != null) {
            done.run();
        }
    }

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        if (event.getAction() == MotionEvent.ACTION_DOWN) {
            finish();
            return true;
        }
        return true;
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        if (finished) {
            return;
        }
        float t = (SystemClock.uptimeMillis() - startTime) / (float) DURATION_MS;
        if (t >= 1f) {
            finish();
            return;
        }
        int w = getWidth();
        int h = getHeight();
        float cx = w / 2f;
        float cy = h * 0.42f;
        float maxRadius = Math.max(w, h) * 0.62f;

        // Dim backdrop, fading in fast and out at the end.
        float dim = Math.min(1f, t / 0.18f) * (t > 0.85f ? (1f - t) / 0.15f : 1f);
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(Color.argb((int) (205 * dim), 4, 6, 14));
        canvas.drawRect(0, 0, w, h, paint);

        // Stars being pulled slightly toward the centre.
        paint.setColor(Color.WHITE);
        for (int i = 0; i < STAR_COUNT; i++) {
            float sx = starX[i] * w;
            float sy = starY[i] * h;
            float pull = t * 0.18f;
            sx += (cx - sx) * pull;
            sy += (cy - sy) * pull;
            paint.setAlpha((int) (140 * dim));
            canvas.drawCircle(sx, sy, starR[i] * AndroidUtilities.dp(1), paint);
        }
        paint.setAlpha(255);

        // Hole grows in, holds, then collapses in the last stretch.
        float grow = Math.min(1f, t / 0.28f);
        grow = 1f - (1f - grow) * (1f - grow);
        float collapse = t > 0.82f ? 1f - (t - 0.82f) / 0.18f : 1f;
        float holeR = AndroidUtilities.dp(54) * grow * Math.max(0f, collapse);

        // Message pills spiralling in (spaghettification: stretch + shrink).
        float pillH = AndroidUtilities.dp(26);
        for (int i = 0; i < PILL_COUNT; i++) {
            float local = (t - pillDelay[i]) / (1f - pillDelay[i]);
            if (local <= 0f || local >= 1f) {
                continue;
            }
            float eased = local * local * (3f - 2f * local);
            float radius = maxRadius * pillRadius[i] * (1f - eased) + holeR * 0.55f * eased;
            float angle = pillAngle[i] + eased * 4.6f;
            float x = cx + (float) Math.cos(angle) * radius;
            float y = cy + (float) Math.sin(angle) * radius * 0.82f;
            float scale = 1f - eased * 0.82f;
            float stretch = 1f + eased * 1.5f;
            float pw = pillWidth[i] * scale * stretch;
            float ph = pillH * scale;
            int alpha = (int) (235 * Math.min(1f, local / 0.08f) * (1f - Math.max(0f, (local - 0.86f) / 0.14f)));
            if (alpha <= 0) {
                continue;
            }
            canvas.save();
            canvas.translate(x, y);
            canvas.rotate((float) Math.toDegrees(angle) + 90f);
            paint.setColor(pillColor[i]);
            paint.setAlpha(alpha);
            rect.set(-pw / 2f, -ph / 2f, pw / 2f, ph / 2f);
            canvas.drawRoundRect(rect, ph / 2f, ph / 2f, paint);
            // Faint text line inside the pill.
            paint.setColor(0xFF8A94A6);
            paint.setAlpha(alpha / 2);
            rect.set(-pw / 2f + ph * 0.45f, -ph * 0.09f, pw / 2f - ph * 0.7f, ph * 0.09f);
            canvas.drawRoundRect(rect, ph * 0.09f, ph * 0.09f, paint);
            canvas.restore();
        }
        paint.setAlpha(255);

        if (holeR > 1f) {
            // Accretion disk: a few rotating elliptical arcs.
            float spin = t * 540f;
            paint.setStyle(Paint.Style.STROKE);
            int[] ringColors = {0xFFFFB347, 0xFFFF7A2F, 0xFFFFE3B3, 0xFF7AB8FF};
            for (int i = 0; i < ringColors.length; i++) {
                float rr = holeR * (1.12f + i * 0.16f);
                paint.setColor(ringColors[i]);
                paint.setAlpha(150 - i * 26);
                paint.setStrokeWidth(AndroidUtilities.dp(3.2f - i * 0.5f));
                rect.set(cx - rr * 1.45f, cy - rr * 0.52f, cx + rr * 1.45f, cy + rr * 0.52f);
                canvas.drawArc(rect, spin * (i % 2 == 0 ? 1 : -1) + i * 70f, 210f, false, paint);
            }
            // Photon ring + event horizon.
            paint.setAlpha(255);
            paint.setColor(0xFFFFF3D6);
            paint.setStrokeWidth(AndroidUtilities.dp(2.4f));
            canvas.drawCircle(cx, cy, holeR * 1.02f, paint);
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(Color.BLACK);
            canvas.drawCircle(cx, cy, holeR, paint);
        }

        postInvalidateOnAnimation();
    }

    @Override
    protected void onDetachedFromWindow() {
        super.onDetachedFromWindow();
        // Safety net: if the window goes away mid-animation the clear
        // action must still run exactly once.
        if (!finished) {
            finished = true;
            Runnable done = onDone;
            onDone = null;
            if (done != null) {
                done.run();
            }
        }
    }
}
