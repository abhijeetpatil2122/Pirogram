/*
 * Pirogram — Time Capsule (scheduled), feasible version.
 *
 * Concept credit: the Time Capsule design circulated for Telegram
 * clients (source repository supplied for this feature:
 * https://github.com/rouk69/telegram-tt — Telegram Web A, TypeScript /
 * Teact, GPL-3.0; that repository contains no capsule implementation,
 * so nothing was copied from it).
 *
 * Honest scope: this does NOT seal anything for the recipient. The
 * message is sent through Telegram's own scheduled-message mechanism
 * (long-press the send button, pick a time in the existing picker,
 * which Pirogram labels "Time Capsule (scheduled)"). Locally, the
 * sender gets a frosted capsule card with a live countdown and a
 * SharedPreferences record of the capsule. The scheduled message
 * itself also appears in Telegram's normal scheduled-messages view,
 * where it can be edited or deleted like any scheduled message.
 *
 * Licensed under GNU GPL v. 2 or later, like the rest of this client.
 */

package org.telegram.ui.Components;

import android.app.Activity;
import android.content.Context;
import android.content.ContextWrapper;
import android.content.SharedPreferences;
import android.graphics.drawable.GradientDrawable;
import android.os.Handler;
import android.os.Looper;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.FileLog;
import org.telegram.messenger.UserConfig;
import org.telegram.ui.ActionBar.Theme;

import java.lang.ref.WeakReference;
import java.text.DateFormat;
import java.util.Date;
import java.util.HashSet;
import java.util.Set;

public final class PirogramTimeCapsule {

    private static final String PREFS = "pirogram_time_capsules";
    private static final String KEY_ENTRIES = "entries";
    private static final int MAX_ENTRIES = 50;
    // Telegram's "send when online" sentinel — not a real date.
    private static final int SCHEDULE_WHEN_ONLINE = 0x7ffffffe;

    private static WeakReference<View> currentCard;

    private PirogramTimeCapsule() {
    }

    /**
     * Called from the schedule-date picker right before the original
     * delegate sends the scheduled message. Records the capsule locally
     * and shows the countdown card over the current chat. Never throws
     * and never delays or alters the actual scheduled send.
     */
    public static void onScheduled(Context context, long dialogId, int scheduleDateSeconds) {
        try {
            long nowSeconds = System.currentTimeMillis() / 1000L;
            if (scheduleDateSeconds == SCHEDULE_WHEN_ONLINE
                    || scheduleDateSeconds <= nowSeconds) {
                return;
            }
            long selfId = UserConfig.getInstance(UserConfig.selectedAccount).getClientUserId();
            if (dialogId == selfId) {
                // Saved Messages reminders stay plain reminders.
                return;
            }
            saveRecord(context, dialogId, scheduleDateSeconds);
            Activity activity = unwrapActivity(context);
            if (activity != null && !activity.isFinishing() && !activity.isDestroyed()) {
                // Let the picker sheet dismiss first, then reveal the card.
                new Handler(Looper.getMainLooper()).postDelayed(
                        () -> showCard(activity, scheduleDateSeconds), 420);
            }
        } catch (Exception e) {
            FileLog.e(e);
        }
    }

    private static void saveRecord(Context context, long dialogId, int scheduleDateSeconds) {
        SharedPreferences prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        long nowSeconds = System.currentTimeMillis() / 1000L;
        Set<String> entries = new HashSet<>(prefs.getStringSet(KEY_ENTRIES, new HashSet<>()));
        // Prune capsules whose time has passed, and cap the record size.
        java.util.Iterator<String> iterator = entries.iterator();
        while (iterator.hasNext()) {
            String[] parts = iterator.next().split("\\|");
            boolean expired = parts.length != 3;
            if (!expired) {
                try {
                    expired = Long.parseLong(parts[1]) <= nowSeconds;
                } catch (NumberFormatException e) {
                    expired = true;
                }
            }
            if (expired) {
                iterator.remove();
            }
        }
        entries.add(dialogId + "|" + scheduleDateSeconds + "|" + nowSeconds);
        while (entries.size() > MAX_ENTRIES) {
            entries.remove(entries.iterator().next());
        }
        prefs.edit().putStringSet(KEY_ENTRIES, entries).apply();
    }

    private static void showCard(Activity activity, int scheduleDateSeconds) {
        try {
            if (activity.isFinishing() || activity.isDestroyed()) {
                return;
            }
            dismissCurrentCard();
            ViewGroup decor = (ViewGroup) activity.getWindow().getDecorView();

            FrameLayout card = new FrameLayout(activity);
            GradientDrawable bg = new GradientDrawable();
            bg.setCornerRadius(AndroidUtilities.dp(20));
            // Frosted look without real blur (low-end friendly):
            // translucent themed surface + hairline stroke.
            bg.setColor(Theme.multAlpha(Theme.getColor(Theme.key_dialogBackground), 0.92f));
            bg.setStroke(AndroidUtilities.dp(1),
                    Theme.multAlpha(Theme.getColor(Theme.key_dialogTextBlack), 0.14f));
            card.setBackground(bg);
            card.setElevation(AndroidUtilities.dp(6));
            card.setPadding(AndroidUtilities.dp(18), AndroidUtilities.dp(14),
                    AndroidUtilities.dp(14), AndroidUtilities.dp(14));

            LinearLayout texts = new LinearLayout(activity);
            texts.setOrientation(LinearLayout.VERTICAL);

            TextView title = new TextView(activity);
            title.setText("Time Capsule (scheduled)");
            title.setTextColor(Theme.getColor(Theme.key_dialogTextBlack));
            title.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 16);
            title.setTypeface(AndroidUtilities.bold());
            texts.addView(title, LayoutHelper.createLinear(
                    LayoutHelper.WRAP_CONTENT, LayoutHelper.WRAP_CONTENT));

            TextView countdown = new TextView(activity);
            countdown.setTextColor(Theme.getColor(Theme.key_featuredStickers_addButton));
            countdown.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 20);
            countdown.setTypeface(AndroidUtilities.bold());
            texts.addView(countdown, LayoutHelper.createLinear(
                    LayoutHelper.WRAP_CONTENT, LayoutHelper.WRAP_CONTENT, 0, 4, 0, 0));

            TextView subtitle = new TextView(activity);
            String when = DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT)
                    .format(new Date(scheduleDateSeconds * 1000L));
            subtitle.setText("Sends " + when + " as a scheduled message. "
                    + "It is not sealed for the recipient.");
            subtitle.setTextColor(Theme.getColor(Theme.key_dialogTextGray3));
            subtitle.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 13);
            texts.addView(subtitle, LayoutHelper.createLinear(
                    LayoutHelper.WRAP_CONTENT, LayoutHelper.WRAP_CONTENT, 0, 4, 0, 0));

            card.addView(texts, LayoutHelper.createFrame(
                    LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT,
                    Gravity.LEFT | Gravity.TOP, 0, 0, 36, 0));

            TextView close = new TextView(activity);
            close.setText("\u2715");
            close.setGravity(Gravity.CENTER);
            close.setTextColor(Theme.getColor(Theme.key_dialogTextGray3));
            close.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 15);
            close.setContentDescription("Dismiss capsule card");
            card.addView(close, LayoutHelper.createFrame(36, 36, Gravity.RIGHT | Gravity.TOP));

            FrameLayout.LayoutParams params = new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            params.gravity = Gravity.BOTTOM;
            params.leftMargin = AndroidUtilities.dp(14);
            params.rightMargin = AndroidUtilities.dp(14);
            params.bottomMargin = AndroidUtilities.dp(96);
            card.setLayoutParams(params);
            card.setAlpha(0f);
            card.setTranslationY(AndroidUtilities.dp(16));
            decor.addView(card);
            currentCard = new WeakReference<>(card);
            card.animate().alpha(1f).translationY(0f).setDuration(260).start();

            Handler handler = new Handler(Looper.getMainLooper());
            Runnable[] tick = new Runnable[1];
            tick[0] = () -> {
                if (card.getParent() == null) {
                    return;
                }
                long remaining = scheduleDateSeconds - System.currentTimeMillis() / 1000L;
                if (remaining <= 0) {
                    countdown.setText("Capsule sent");
                    subtitle.setText("Your scheduled message has been sent.");
                    handler.postDelayed(() -> removeCard(card), 2200);
                    return;
                }
                countdown.setText("Opens in " + formatRemaining(remaining));
                handler.postDelayed(tick[0], 1000);
            };
            tick[0].run();

            close.setOnClickListener(v -> {
                handler.removeCallbacks(tick[0]);
                removeCard(card);
            });
        } catch (Exception e) {
            FileLog.e(e);
        }
    }

    private static String formatRemaining(long seconds) {
        long days = seconds / 86400;
        long hours = (seconds % 86400) / 3600;
        long minutes = (seconds % 3600) / 60;
        long secs = seconds % 60;
        if (days > 0) {
            return days + "d " + hours + "h " + minutes + "m " + secs + "s";
        }
        if (hours > 0) {
            return hours + "h " + minutes + "m " + secs + "s";
        }
        if (minutes > 0) {
            return minutes + "m " + secs + "s";
        }
        return secs + "s";
    }

    private static void dismissCurrentCard() {
        View card = currentCard != null ? currentCard.get() : null;
        if (card != null) {
            removeCard(card);
        }
        currentCard = null;
    }

    private static void removeCard(View card) {
        try {
            ViewGroup parent = (ViewGroup) card.getParent();
            if (parent != null) {
                parent.removeView(card);
            }
        } catch (Exception e) {
            FileLog.e(e);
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
}
