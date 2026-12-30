/*
 * Pirogram — cache cleanup mini-game.
 *
 * Concept credit: "Cache Cleanup Mini-Game" by Stanislav Rybalko
 * (https://github.com/rybalko61/telegram-cache-sweep), an iOS Swift
 * patch under GPL-2.0-or-later. This is an original Android Canvas
 * reimplementation of the concept (drag the duck to sweep paper scraps
 * and clips while the cache clears); no iOS code or artwork was copied.
 * The duck is drawn with simple canvas shapes.
 *
 * This view is only a presentation layer: CacheControlActivity still
 * runs its real cleanupFolders() work and feeds real progress in via
 * setProgress(). The Skip button dismisses the sheet early; clearing
 * continues in the background exactly as before.
 *
 * Licensed under GNU GPL v. 2 or later, like the rest of this client.
 */

package org.telegram.ui.Components;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.drawable.GradientDrawable;
import android.os.SystemClock;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.TextView;

import androidx.core.math.MathUtils;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.R;
import org.telegram.ui.ActionBar.Theme;

public class PirogramCacheSweepView extends FrameLayout {

    private static final int SCRAP_COUNT = 18;

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF rect = new RectF();
    private final Path path = new Path();

    // Scrap layout is fractional so it survives any sheet width.
    private final float[] scrapX = new float[SCRAP_COUNT];
    private final float[] scrapY = new float[SCRAP_COUNT];
    private final float[] scrapRot = new float[SCRAP_COUNT];
    private final int[] scrapKind = new int[SCRAP_COUNT]; // 0 paper, 1 clip, 2 wrapper
    private final long[] scrapSweptAt = new long[SCRAP_COUNT];
    private int sweptCount;

    private final TextView percentView;
    private final TextView titleView;
    private final TextView subtitleView;
    private final TextView skipView;

    private float progress;
    private boolean cleared;
    private Runnable onSkip;

    private float duckX = -1f;
    private float duckY = -1f;
    private float duckTilt;
    private float lastTouchX;
    private float lastTouchY;
    private boolean dragging;
    private long lastFrameMs;

    public PirogramCacheSweepView(Context context) {
        super(context);
        setWillNotDraw(false);

        long seed = 0x2545F4914F6CDD1DL;
        for (int i = 0; i < SCRAP_COUNT; i++) {
            seed = seed * 6364136223846793005L + 1442695040888963407L;
            scrapX[i] = 0.07f + (((seed >>> 33) & 0xFFFF) / 65535f) * 0.86f;
            seed = seed * 6364136223846793005L + 1442695040888963407L;
            scrapY[i] = 0.06f + (((seed >>> 33) & 0xFFFF) / 65535f) * 0.82f;
            seed = seed * 6364136223846793005L + 1442695040888963407L;
            scrapRot[i] = (((seed >>> 33) & 0xFFFF) / 65535f) * 70f - 35f;
            scrapKind[i] = i % 3;
            scrapSweptAt[i] = -1L;
        }

        percentView = new TextView(context);
        percentView.setGravity(Gravity.CENTER_HORIZONTAL);
        percentView.setTextColor(Theme.getColor(Theme.key_dialogTextBlack));
        percentView.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 24);
        percentView.setTypeface(AndroidUtilities.bold());
        addView(percentView, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, 32,
                Gravity.CENTER_HORIZONTAL | Gravity.TOP, 0, 252, 0, 0));

        titleView = new TextView(context);
        titleView.setGravity(Gravity.CENTER_HORIZONTAL);
        titleView.setTextColor(Theme.getColor(Theme.key_dialogTextBlack));
        titleView.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 16);
        titleView.setTypeface(AndroidUtilities.bold());
        titleView.setText(LocaleController.getString(R.string.ClearingCache));
        addView(titleView, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT,
                Gravity.CENTER_HORIZONTAL | Gravity.TOP, 0, 300, 0, 0));

        subtitleView = new TextView(context);
        subtitleView.setGravity(Gravity.CENTER_HORIZONTAL);
        subtitleView.setTextColor(Theme.getColor(Theme.key_dialogTextGray3));
        subtitleView.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 14);
        subtitleView.setText("Drag the duck to sweep up the scraps");
        addView(subtitleView, LayoutHelper.createFrame(260, LayoutHelper.WRAP_CONTENT,
                Gravity.CENTER_HORIZONTAL | Gravity.TOP, 0, 326, 0, 0));

        skipView = new TextView(context);
        skipView.setGravity(Gravity.CENTER);
        skipView.setTextColor(Theme.getColor(Theme.key_featuredStickers_addButton));
        skipView.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 14);
        skipView.setTypeface(AndroidUtilities.bold());
        skipView.setText("Skip");
        GradientDrawable skipBg = new GradientDrawable();
        skipBg.setCornerRadius(AndroidUtilities.dp(16));
        skipBg.setColor(Theme.multAlpha(Theme.getColor(Theme.key_featuredStickers_addButton), 0.12f));
        skipView.setBackground(skipBg);
        skipView.setOnClickListener(v -> {
            if (onSkip != null) {
                onSkip.run();
            }
        });
        addView(skipView, LayoutHelper.createFrame(76, 34,
                Gravity.RIGHT | Gravity.TOP, 0, 12, 16, 0));

        setProgress(0f);
    }

    public void setOnSkipListener(Runnable onSkip) {
        this.onSkip = onSkip;
    }

    /** Real cleanup progress from CacheControlActivity, 0..1. */
    public void setProgress(float t) {
        progress = MathUtils.clamp(t, 0f, 1f);
        percentView.setText(String.format("%d%%", (int) Math.ceil(progress * 100)));
        if (progress >= 1f && !cleared) {
            cleared = true;
            titleView.setText(LocaleController.getString(R.string.StorageCleared));
            subtitleView.setText(sweptCount >= SCRAP_COUNT
                    ? "Every scrap swept. Nice work."
                    : "Cache cleared. The duck did its best.");
            skipView.setText("Done");
            // Sweep whatever is left so the end state looks finished.
            long now = SystemClock.uptimeMillis();
            for (int i = 0; i < SCRAP_COUNT; i++) {
                if (scrapSweptAt[i] < 0) {
                    scrapSweptAt[i] = now + i * 24L;
                }
            }
            sweptCount = SCRAP_COUNT;
        }
        invalidate();
    }

    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        super.onMeasure(
                MeasureSpec.makeMeasureSpec(MeasureSpec.getSize(widthMeasureSpec), MeasureSpec.EXACTLY),
                MeasureSpec.makeMeasureSpec(AndroidUtilities.dp(380), MeasureSpec.EXACTLY));
    }

    private float playTop() {
        return AndroidUtilities.dp(14);
    }

    private float playBottom() {
        return AndroidUtilities.dp(238);
    }

    private void ensureDuckPosition() {
        if (duckX < 0) {
            duckX = getWidth() / 2f;
            duckY = (playTop() + playBottom()) / 2f;
        }
    }

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        ensureDuckPosition();
        float x = event.getX();
        float y = event.getY();
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                if (y > playBottom() + AndroidUtilities.dp(8)) {
                    return false;
                }
                dragging = true;
                lastTouchX = x;
                lastTouchY = y;
                moveDuckTo(x, y);
                if (getParent() != null) {
                    getParent().requestDisallowInterceptTouchEvent(true);
                }
                return true;
            case MotionEvent.ACTION_MOVE:
                if (!dragging) {
                    return false;
                }
                duckTilt = MathUtils.clamp((x - lastTouchX) * 0.35f, -16f, 16f);
                lastTouchX = x;
                lastTouchY = y;
                moveDuckTo(x, y);
                return true;
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                dragging = false;
                duckTilt = 0f;
                invalidate();
                return true;
            default:
                return super.onTouchEvent(event);
        }
    }

    private void moveDuckTo(float x, float y) {
        float margin = AndroidUtilities.dp(34);
        duckX = MathUtils.clamp(x, margin, Math.max(margin, getWidth() - margin));
        duckY = MathUtils.clamp(y, playTop() + margin * 0.6f, playBottom() - margin * 0.4f);
        long now = SystemClock.uptimeMillis();
        float sweepRadius = AndroidUtilities.dp(46);
        for (int i = 0; i < SCRAP_COUNT; i++) {
            if (scrapSweptAt[i] >= 0) {
                continue;
            }
            float sx = scrapX[i] * getWidth();
            float sy = playTop() + scrapY[i] * (playBottom() - playTop());
            float dx = sx - duckX;
            float dy = sy - duckY;
            if (dx * dx + dy * dy <= sweepRadius * sweepRadius) {
                scrapSweptAt[i] = now;
                sweptCount++;
            }
        }
        invalidate();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        ensureDuckPosition();
        long now = SystemClock.uptimeMillis();
        int w = getWidth();
        float top = playTop();
        float bottom = playBottom();

        // Play-field floor.
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(Theme.multAlpha(Theme.getColor(Theme.key_switchTrackChecked), 0.07f));
        rect.set(AndroidUtilities.dp(16), top, w - AndroidUtilities.dp(16), bottom);
        canvas.drawRoundRect(rect, AndroidUtilities.dp(18), AndroidUtilities.dp(18), paint);

        // Scraps.
        boolean animating = false;
        for (int i = 0; i < SCRAP_COUNT; i++) {
            float sx = scrapX[i] * w;
            float sy = top + scrapY[i] * (bottom - top);
            float scale = 1f;
            float alpha = 1f;
            if (scrapSweptAt[i] >= 0) {
                float k = (now - scrapSweptAt[i]) / 260f;
                if (k >= 1f) {
                    continue;
                }
                if (k < 0f) {
                    k = 0f;
                    animating = true;
                } else {
                    animating = true;
                }
                float eased = k * k;
                sx += (duckX - sx) * eased;
                sy += (duckY + AndroidUtilities.dp(10) - sy) * eased;
                scale = 1f - eased * 0.85f;
                alpha = 1f - eased;
            }
            drawScrap(canvas, sx, sy, scrapKind[i], scrapRot[i], scale, alpha);
        }

        drawDuck(canvas, now);

        // Progress bar (real progress) + swept counter dots.
        float barLeft = AndroidUtilities.dp(42);
        float barRight = w - AndroidUtilities.dp(42);
        float barY = AndroidUtilities.dp(292);
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(Theme.multAlpha(Theme.getColor(Theme.key_switchTrackChecked), 0.2f));
        rect.set(barLeft, barY, barRight, barY + AndroidUtilities.dp(5));
        canvas.drawRoundRect(rect, AndroidUtilities.dp(3), AndroidUtilities.dp(3), paint);
        paint.setColor(Theme.getColor(Theme.key_switchTrackChecked));
        rect.set(barLeft, barY, barLeft + (barRight - barLeft) * progress, barY + AndroidUtilities.dp(5));
        canvas.drawRoundRect(rect, AndroidUtilities.dp(3), AndroidUtilities.dp(3), paint);

        // Keep frames coming only while something is actually moving,
        // capped to roughly 30 fps for low-end devices.
        if ((animating || dragging) && now - lastFrameMs >= 33) {
            lastFrameMs = now;
            postInvalidateOnAnimation();
        } else if (animating || dragging) {
            postInvalidateDelayed(33 - (now - lastFrameMs));
        }
    }

    private void drawScrap(Canvas canvas, float x, float y, int kind, float rot, float scale, float alpha) {
        canvas.save();
        canvas.translate(x, y);
        canvas.rotate(rot);
        canvas.scale(scale, scale);
        int a = (int) (255 * alpha);
        if (kind == 0) {
            // Paper scrap.
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(Color.argb(a, 245, 246, 248));
            float pw = AndroidUtilities.dp(17);
            float ph = AndroidUtilities.dp(22);
            rect.set(-pw / 2, -ph / 2, pw / 2, ph / 2);
            canvas.drawRoundRect(rect, AndroidUtilities.dp(2), AndroidUtilities.dp(2), paint);
            paint.setColor(Color.argb(a, 170, 180, 195));
            paint.setStrokeWidth(AndroidUtilities.dp(1.4f));
            paint.setStyle(Paint.Style.STROKE);
            for (int i = -1; i <= 1; i++) {
                float ly = i * AndroidUtilities.dp(5);
                canvas.drawLine(-pw / 2 + AndroidUtilities.dp(3), ly, pw / 2 - AndroidUtilities.dp(3), ly, paint);
            }
        } else if (kind == 1) {
            // Paper clip.
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(AndroidUtilities.dp(2f));
            paint.setColor(Color.argb(a, 130, 140, 155));
            float cw = AndroidUtilities.dp(8);
            float ch = AndroidUtilities.dp(18);
            rect.set(-cw / 2, -ch / 2, cw / 2, ch / 2);
            canvas.drawRoundRect(rect, cw / 2, cw / 2, paint);
            rect.set(-cw / 4, -ch / 4, cw / 4, ch / 2 - AndroidUtilities.dp(2));
            canvas.drawRoundRect(rect, cw / 4, cw / 4, paint);
        } else {
            // Crumpled wrapper.
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(Color.argb(a, 255, 183, 197));
            float r = AndroidUtilities.dp(10);
            path.reset();
            path.moveTo(-r, 0);
            path.lineTo(-r * 0.35f, -r * 0.8f);
            path.lineTo(r * 0.45f, -r * 0.55f);
            path.lineTo(r, r * 0.25f);
            path.lineTo(r * 0.3f, r * 0.85f);
            path.lineTo(-r * 0.55f, r * 0.6f);
            path.close();
            canvas.drawPath(path, paint);
            paint.setColor(Color.argb(a, 232, 130, 155));
            canvas.drawCircle(0, 0, r * 0.32f, paint);
        }
        canvas.restore();
    }

    private void drawDuck(Canvas canvas, long now) {
        float bob = dragging ? (float) Math.sin(now / 90.0) * AndroidUtilities.dp(1.6f) : 0f;
        canvas.save();
        canvas.translate(duckX, duckY + bob);
        canvas.rotate(duckTilt);

        float bodyW = AndroidUtilities.dp(58);
        float bodyH = AndroidUtilities.dp(42);

        // Broom, angled down-forward.
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(AndroidUtilities.dp(3.4f));
        paint.setStrokeCap(Paint.Cap.ROUND);
        paint.setColor(0xFF9A6B3F);
        canvas.drawLine(bodyW * 0.18f, bodyH * 0.05f, bodyW * 0.62f, bodyH * 0.78f, paint);
        paint.setStrokeWidth(AndroidUtilities.dp(2.2f));
        paint.setColor(0xFFE3B34E);
        for (int i = -2; i <= 2; i++) {
            canvas.drawLine(bodyW * 0.62f, bodyH * 0.78f,
                    bodyW * 0.62f + i * AndroidUtilities.dp(4.5f), bodyH * 1.12f, paint);
        }

        // Tail.
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(0xFFF6C93C);
        path.reset();
        path.moveTo(-bodyW * 0.42f, -bodyH * 0.12f);
        path.lineTo(-bodyW * 0.66f, -bodyH * 0.42f);
        path.lineTo(-bodyW * 0.55f, bodyH * 0.08f);
        path.close();
        canvas.drawPath(path, paint);

        // Body.
        rect.set(-bodyW / 2, -bodyH / 2, bodyW / 2, bodyH / 2);
        canvas.drawOval(rect, paint);

        // Wing.
        paint.setColor(0xFFE8B32E);
        rect.set(-bodyW * 0.34f, -bodyH * 0.22f, bodyW * 0.16f, bodyH * 0.3f);
        canvas.drawOval(rect, paint);

        // Head.
        float headR = AndroidUtilities.dp(17);
        float headX = bodyW * 0.3f;
        float headY = -bodyH * 0.52f;
        paint.setColor(0xFFF9D64A);
        canvas.drawCircle(headX, headY, headR, paint);
        // Head tuft.
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(AndroidUtilities.dp(2.6f));
        paint.setColor(0xFFE8B32E);
        canvas.drawLine(headX - headR * 0.2f, headY - headR * 0.9f, headX - headR * 0.45f, headY - headR * 1.25f, paint);
        canvas.drawLine(headX + headR * 0.15f, headY - headR * 0.95f, headX + headR * 0.05f, headY - headR * 1.3f, paint);

        // Beak.
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(0xFFF08A1D);
        rect.set(headX + headR * 0.45f, headY - headR * 0.12f, headX + headR * 1.45f, headY + headR * 0.42f);
        canvas.drawOval(rect, paint);

        // Eye (happy arc once cleared, dot otherwise).
        paint.setColor(0xFF2B2B2B);
        if (cleared) {
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(AndroidUtilities.dp(2.2f));
            rect.set(headX + headR * 0.05f, headY - headR * 0.42f, headX + headR * 0.55f, headY + headR * 0.08f);
            canvas.drawArc(rect, 200f, 140f, false, paint);
        } else {
            canvas.drawCircle(headX + headR * 0.32f, headY - headR * 0.22f, AndroidUtilities.dp(2.6f), paint);
            paint.setColor(Color.WHITE);
            canvas.drawCircle(headX + headR * 0.4f, headY - headR * 0.3f, AndroidUtilities.dp(0.9f), paint);
        }

        // Cheek.
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(0x55F08A1D);
        canvas.drawCircle(headX - headR * 0.28f, headY + headR * 0.28f, headR * 0.3f, paint);

        canvas.restore();
    }
}
