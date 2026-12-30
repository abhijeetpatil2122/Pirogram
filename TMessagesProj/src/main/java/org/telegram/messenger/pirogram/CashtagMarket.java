/*
 * Pirogram — cashtag market data.
 * Design credit: the $GRAM market card in IlyaGrshin's FeedPrototype
 * (https://github.com/IlyaGrshin/FeedPrototype, GPL-2.0), which loads live
 * prices from a public exchange API with no keys. This is a Java
 * reimplementation for Android using Binance's public market-data mirror
 * (data-api.binance.vision — api.binance.com itself is geo-restricted in
 * some countries, the data mirror is not). No API key, no account, and the
 * only thing sent is the ticker symbol the user tapped.
 */

package org.telegram.messenger.pirogram;

import android.os.Handler;
import android.os.Looper;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.Executors;

public class CashtagMarket {

    public static class Quote {
        public final String ticker;
        public final double priceUsd;
        public final double changePercent24h;
        /** Hourly closes for the last 24h, oldest first; may be empty. */
        public final double[] sparkline;

        Quote(String ticker, double priceUsd, double changePercent24h, double[] sparkline) {
            this.ticker = ticker;
            this.priceUsd = priceUsd;
            this.changePercent24h = changePercent24h;
            this.sparkline = sparkline;
        }
    }

    public interface Callback {
        /** Called on the main thread; {@code quote} is null when there is no data. */
        void onResult(Quote quote);
    }

    private static final String BASE = "https://data-api.binance.vision/api/v3/";

    private static String symbolFor(String ticker) {
        String t = ticker.toUpperCase();
        // TON trades as GRAM on Binance now; both cashtags show the same market.
        if (t.equals("TON")) {
            t = "GRAM";
        }
        if (t.endsWith("USDT") && t.length() > 4) {
            return t;
        }
        return t + "USDT";
    }

    public static void fetch(String ticker, Callback callback) {
        Executors.newSingleThreadExecutor().execute(() -> {
            Quote quote = null;
            try {
                if (ticker.equalsIgnoreCase("USDT") || ticker.equalsIgnoreCase("USD")) {
                    quote = new Quote(ticker.toUpperCase(), 1.0, 0.0, new double[0]);
                } else {
                    String symbol = symbolFor(ticker);
                    JSONObject tickerJson = new JSONObject(get(BASE + "ticker/24hr?symbol=" + symbol));
                    double price = tickerJson.getDouble("lastPrice");
                    double change = tickerJson.optDouble("priceChangePercent", 0);
                    double[] sparkline = new double[0];
                    try {
                        JSONArray klines = new JSONArray(
                                get(BASE + "klines?symbol=" + symbol + "&interval=1h&limit=24"));
                        sparkline = new double[klines.length()];
                        for (int i = 0; i < klines.length(); i++) {
                            sparkline[i] = klines.getJSONArray(i).getDouble(4); // close
                        }
                    } catch (Exception ignored) {
                        // Price without a chart is still useful.
                    }
                    quote = new Quote(ticker.toUpperCase(), price, change, sparkline);
                }
            } catch (Exception ignored) {
                // Unknown ticker (HTTP 400), offline, or API down: "no data".
                quote = null;
            }
            final Quote result = quote;
            new Handler(Looper.getMainLooper()).post(() -> callback.onResult(result));
        });
    }

    private static String get(String url) throws Exception {
        HttpURLConnection connection = (HttpURLConnection) new URL(url).openConnection();
        connection.setConnectTimeout(8000);
        connection.setReadTimeout(8000);
        connection.setRequestProperty("Accept", "application/json");
        if (connection.getResponseCode() != 200) {
            throw new IllegalStateException("HTTP " + connection.getResponseCode());
        }
        StringBuilder body = new StringBuilder();
        try (BufferedReader reader = new BufferedReader(
                new InputStreamReader(connection.getInputStream(), StandardCharsets.UTF_8))) {
            String line;
            while ((line = reader.readLine()) != null) {
                body.append(line);
            }
        }
        return body.toString();
    }
}
