package org.telegram.messenger;

import android.content.Context;
import android.content.SharedPreferences;

/**
 * Pirogram-only preferences and small helpers.
 *
 * Kept in its own file (own SharedPreferences file) so Pirogram features do
 * not collide with upstream SharedConfig load/save ordering.
 */
public final class PirogramPrefs {

    private static final String PREFS = "pirogram";
    private static final String KEY_COMPACT_NAV = "compact_nav";

    private PirogramPrefs() {
    }

    private static SharedPreferences prefs() {
        return ApplicationLoader.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    /**
     * Compact floating nav: tab labels hidden, larger icons/avatar.
     * Concept credited to VaxobjanovDev/telegram-account-change (ISC),
     * a React/TypeScript web showcase of a liquid-glass nav bar; this is an
     * independent Java reimplementation, no code copied.
     * Default OFF: label-less tabs change tab measuring, so it is opt-in
     * from Settings until verified on device.
     */
    public static boolean isCompactNav() {
        return prefs().getBoolean(KEY_COMPACT_NAV, false);
    }

    public static void setCompactNav(boolean enabled) {
        prefs().edit().putBoolean(KEY_COMPACT_NAV, enabled).apply();
    }

    /**
     * Spoiler-mask a formatted phone number for display: every digit becomes
     * a bullet, separators (spaces, +, parentheses) are kept so the row keeps
     * its shape. Display only — callers keep using the real number for
     * copy/call/edit flows.
     */
    public static String maskPhone(String formatted) {
        if (formatted == null) {
            return null;
        }
        final StringBuilder sb = new StringBuilder(formatted.length());
        for (int i = 0; i < formatted.length(); i++) {
            final char c = formatted.charAt(i);
            sb.append(Character.isDigit(c) ? '•' : c);
        }
        return sb.toString();
    }
}
