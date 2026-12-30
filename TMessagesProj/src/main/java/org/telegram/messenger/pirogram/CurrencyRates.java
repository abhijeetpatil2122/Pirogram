/*
 * Pirogram — currency rates for the in-message price converter.
 * Design credit: haoadmakfbjkvba's iOS Currency Converter
 * (https://github.com/haoadmakfbjkvba/telegram-currency-converter).
 *
 * Rates come from frankfurter.app (free, no API key, ECB reference rates).
 * The only request is "latest rates from USD" — nothing about the user or
 * the messages. Cached in SharedPreferences for 12 hours; a hardcoded
 * snapshot (29 Dec 2026) is the offline fallback and is labelled approximate
 * in the UI whenever it is what the user is seeing.
 */

package org.telegram.messenger.pirogram;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Handler;
import android.os.Looper;

import org.json.JSONObject;
import org.telegram.messenger.ApplicationLoader;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.text.NumberFormat;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.Executors;

public class CurrencyRates {

    public static final String TARGET_CODE = "INR";
    public static final String TARGET_SYMBOL = "₹";

    private static final String PREFS = "pirogram_currency";
    private static final String KEY_RATES = "rates_json";
    private static final String KEY_FETCHED_AT = "fetched_at";
    private static final long CACHE_TTL_MS = 12L * 60 * 60 * 1000;
    private static final String RATES_URL = "https://api.frankfurter.app/latest?from=USD";

    // Units per 1 USD. Snapshot of frankfurter.app, 29 Dec 2026, plus the
    // USD-pegged AED (3.6725 since 1997), which frankfurter does not carry.
    private static final Map<String, Double> FALLBACK = new HashMap<>();
    static {
        FALLBACK.put("USD", 1.0);
        FALLBACK.put("INR", 93.58);
        FALLBACK.put("EUR", 0.93791);
        FALLBACK.put("GBP", 0.78236);
        FALLBACK.put("JPY", 162.79);
        FALLBACK.put("CNY", 6.6726);
        FALLBACK.put("AED", 3.6725);
        FALLBACK.put("AUD", 1.5368);
        FALLBACK.put("CAD", 1.4384);
        FALLBACK.put("CHF", 0.86682);
        FALLBACK.put("HKD", 7.8377);
        FALLBACK.put("SGD", 1.3003);
        FALLBACK.put("NZD", 1.8634);
        FALLBACK.put("KRW", 1331.27);
        FALLBACK.put("THB", 33.975);
        FALLBACK.put("MYR", 4.1595);
        FALLBACK.put("IDR", 18471.0);
        FALLBACK.put("PHP", 64.259);
        FALLBACK.put("BRL", 5.6804);
        FALLBACK.put("MXN", 19.8968);
        FALLBACK.put("ZAR", 17.8846);
        FALLBACK.put("TRY", 51.677);
        FALLBACK.put("PLN", 4.1596);
        FALLBACK.put("SEK", 10.5402);
        FALLBACK.put("NOK", 9.9826);
        FALLBACK.put("DKK", 7.0116);
        FALLBACK.put("CZK", 23.02);
        FALLBACK.put("HUF", 342.67);
        FALLBACK.put("ILS", 3.3195);
    }

    private static Map<String, Double> rates;
    private static boolean usingFallback = true;
    private static boolean fetchInFlight = false;

    private static synchronized Map<String, Double> currentRates() {
        if (rates == null) {
            rates = new HashMap<>(FALLBACK);
            try {
                Context context = ApplicationLoader.applicationContext;
                SharedPreferences prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
                String json = prefs.getString(KEY_RATES, null);
                long fetchedAt = prefs.getLong(KEY_FETCHED_AT, 0);
                if (json != null && fetchedAt > 0) {
                    JSONObject parsed = new JSONObject(json);
                    Iterator<String> keys = parsed.keys();
                    while (keys.hasNext()) {
                        String code = keys.next();
                        rates.put(code, parsed.getDouble(code));
                    }
                    rates.put("USD", 1.0);
                    usingFallback = false;
                }
            } catch (Exception ignored) {
                // Corrupt cache: stay on the fallback snapshot.
            }
        }
        return rates;
    }

    /** True when conversions are based on the hardcoded snapshot, not fetched rates. */
    public static boolean isApproximate() {
        currentRates();
        return usingFallback;
    }

    /** Converts an amount into INR. Returns NaN for an unknown currency. */
    public static double toTarget(double amount, String code) {
        if (code == null) {
            return Double.NaN;
        }
        Map<String, Double> table = currentRates();
        Double from = table.get(code);
        Double to = table.get(TARGET_CODE);
        if (from == null || to == null || from == 0) {
            return Double.NaN;
        }
        return amount / from * to;
    }

    public static String formatTarget(double amountInTarget) {
        NumberFormat format = NumberFormat.getCurrencyInstance(new Locale("en", "IN"));
        int digits = Math.abs(amountInTarget) >= 1000 ? 0 : 2;
        format.setMinimumFractionDigits(digits);
        format.setMaximumFractionDigits(digits);
        return format.format(amountInTarget);
    }

    /** "≈ ₹8,358" for a price, or null if its currency is unknown. */
    public static String formatConverted(MoneySpans.Price price) {
        double converted = toTarget(price.amount, price.code);
        if (Double.isNaN(converted)) {
            return null;
        }
        return "≈ " + formatTarget(converted);
    }

    /**
     * Refreshes rates in the background when the cache is older than 12 hours
     * (or missing). Calls {@code onUpdated} on the main thread only if fresh
     * rates actually arrived; failures are silent and keep the old rates.
     */
    public static void refreshIfStale(Runnable onUpdated) {
        currentRates();
        synchronized (CurrencyRates.class) {
            if (fetchInFlight) {
                return;
            }
            try {
                SharedPreferences prefs = ApplicationLoader.applicationContext
                        .getSharedPreferences(PREFS, Context.MODE_PRIVATE);
                long fetchedAt = prefs.getLong(KEY_FETCHED_AT, 0);
                if (System.currentTimeMillis() - fetchedAt < CACHE_TTL_MS) {
                    return;
                }
            } catch (Exception ignored) {
            }
            fetchInFlight = true;
        }
        Executors.newSingleThreadExecutor().execute(() -> {
            boolean updated = false;
            try {
                HttpURLConnection connection = (HttpURLConnection) new URL(RATES_URL).openConnection();
                connection.setConnectTimeout(8000);
                connection.setReadTimeout(8000);
                connection.setRequestProperty("Accept", "application/json");
                StringBuilder body = new StringBuilder();
                try (BufferedReader reader = new BufferedReader(
                        new InputStreamReader(connection.getInputStream(), StandardCharsets.UTF_8))) {
                    String line;
                    while ((line = reader.readLine()) != null) {
                        body.append(line);
                    }
                }
                JSONObject fetched = new JSONObject(body.toString()).getJSONObject("rates");
                Map<String, Double> merged = new HashMap<>(FALLBACK);
                Iterator<String> keys = fetched.keys();
                while (keys.hasNext()) {
                    String code = keys.next();
                    merged.put(code, fetched.getDouble(code));
                }
                merged.put("USD", 1.0);
                JSONObject toSave = new JSONObject();
                for (Map.Entry<String, Double> entry : merged.entrySet()) {
                    toSave.put(entry.getKey(), entry.getValue());
                }
                ApplicationLoader.applicationContext
                        .getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                        .edit()
                        .putString(KEY_RATES, toSave.toString())
                        .putLong(KEY_FETCHED_AT, System.currentTimeMillis())
                        .apply();
                synchronized (CurrencyRates.class) {
                    rates = merged;
                    usingFallback = false;
                }
                updated = true;
            } catch (Exception ignored) {
                // Offline or API down: keep cached/fallback rates, say nothing.
            } finally {
                synchronized (CurrencyRates.class) {
                    fetchInFlight = false;
                }
            }
            if (updated && onUpdated != null) {
                new Handler(Looper.getMainLooper()).post(onUpdated);
            }
        });
    }
}
