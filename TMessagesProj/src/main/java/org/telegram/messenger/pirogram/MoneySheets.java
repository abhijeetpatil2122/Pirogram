/*
 * Pirogram — bottom sheets for converted prices and cashtags.
 * Design credit: haoadmakfbjkvba's iOS Currency Converter (tap a price to
 * see it in your currency, hold the message to see every price converted)
 * and the cashtag market card in IlyaGrshin's FeedPrototype (GPL-2.0).
 * No Buy button: Pirogram shows market data only and never routes trades.
 */

package org.telegram.messenger.pirogram;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Typeface;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.ui.ActionBar.BottomSheet;
import org.telegram.ui.ActionBar.Theme;

import java.util.List;
import java.util.Locale;

public class MoneySheets {

    private static final int COLOR_UP = 0xFF2EAB66;
    private static final int COLOR_DOWN = 0xFFE53935;

    private static LinearLayout container(Context context) {
        LinearLayout layout = new LinearLayout(context);
        layout.setOrientation(LinearLayout.VERTICAL);
        layout.setPadding(AndroidUtilities.dp(20), AndroidUtilities.dp(8),
                AndroidUtilities.dp(20), AndroidUtilities.dp(24));
        return layout;
    }

    private static TextView text(Context context, String value, float sizeSp, int colorKey, boolean bold) {
        TextView view = new TextView(context);
        view.setText(value);
        view.setTextSize(sizeSp);
        view.setTextColor(Theme.getColor(colorKey));
        if (bold) {
            view.setTypeface(Typeface.DEFAULT_BOLD);
        }
        return view;
    }

    private static void add(LinearLayout parent, View child, int topMarginDp) {
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        params.topMargin = AndroidUtilities.dp(topMarginDp);
        parent.addView(child, params);
    }

    private static String footnote() {
        return CurrencyRates.isApproximate()
                ? "Offline rates — approximate. Live rates load when you're online."
                : "Reference rates from frankfurter.app, not bank/card rates.";
    }

    /** Tap on a highlighted price: converted amount over the original. */
    public static void showPrice(Context context, MoneySpans.Price price) {
        if (context == null || price == null) {
            return;
        }
        LinearLayout layout = container(context);
        TextView converted = text(context, "", 28, Theme.key_dialogTextBlack, true);
        TextView original = text(context, price.original, 15, Theme.key_dialogTextGray, false);
        TextView note = text(context, "", 13, Theme.key_dialogTextGray, false);
        add(layout, converted, 4);
        add(layout, original, 2);
        add(layout, note, 12);

        Runnable render = () -> {
            String value = CurrencyRates.formatConverted(price);
            converted.setText(value != null ? value : "No rate for " + price.code);
            note.setText(footnote());
        };
        render.run();
        CurrencyRates.refreshIfStale(render);

        layout.setOnClickListener(v -> {
            String value = CurrencyRates.formatConverted(price);
            if (value != null) {
                AndroidUtilities.addToClipboard(value.replace("≈ ", ""));
            }
        });
        new BottomSheet.Builder(context).setCustomView(layout).show();
    }

    /** Long-press "Convert prices": every price in the message, tap a row to copy. */
    public static void showAllPrices(Context context, CharSequence messageText) {
        if (context == null) {
            return;
        }
        List<MoneySpans.Price> prices = MoneySpans.findPrices(messageText);
        if (prices.isEmpty()) {
            return;
        }
        LinearLayout layout = container(context);
        add(layout, text(context, "Convert prices", 18, Theme.key_dialogTextBlack, true), 4);
        LinearLayout rows = new LinearLayout(context);
        rows.setOrientation(LinearLayout.VERTICAL);
        add(layout, rows, 8);
        TextView note = text(context, "", 13, Theme.key_dialogTextGray, false);
        add(layout, note, 12);

        Runnable render = () -> {
            rows.removeAllViews();
            for (MoneySpans.Price price : prices) {
                LinearLayout row = new LinearLayout(context);
                row.setOrientation(LinearLayout.HORIZONTAL);
                row.setGravity(Gravity.CENTER_VERTICAL);
                row.setPadding(0, AndroidUtilities.dp(10), 0, AndroidUtilities.dp(10));
                TextView left = text(context, price.original, 16, Theme.key_dialogTextBlack, false);
                String value = CurrencyRates.formatConverted(price);
                TextView right = text(context, value != null ? value : "—", 16,
                        Theme.key_dialogTextBlack, true);
                right.setGravity(Gravity.END);
                row.addView(left, new LinearLayout.LayoutParams(0,
                        LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
                row.addView(right, new LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.WRAP_CONTENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT));
                row.setOnClickListener(v -> {
                    String copy = CurrencyRates.formatConverted(price);
                    if (copy != null) {
                        AndroidUtilities.addToClipboard(copy.replace("≈ ", ""));
                    }
                });
                rows.addView(row, new LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT));
            }
            note.setText(footnote() + " Tap a row to copy.");
        };
        render.run();
        CurrencyRates.refreshIfStale(render);
        new BottomSheet.Builder(context).setCustomView(layout).show();
    }

    /** Tap on a $TICKER cashtag: live price, 24h change and sparkline. */
    public static void showCashtag(Context context, String ticker) {
        if (context == null || ticker == null) {
            return;
        }
        LinearLayout layout = container(context);
        add(layout, text(context, "$" + ticker, 20, Theme.key_dialogTextBlack, true), 4);
        TextView priceView = text(context, "Loading…", 28, Theme.key_dialogTextBlack, true);
        TextView changeView = text(context, "", 15, Theme.key_dialogTextGray, false);
        SparklineView sparkline = new SparklineView(context);
        TextView note = text(context, "Market data: Binance public API. Not financial advice.",
                13, Theme.key_dialogTextGray, false);
        add(layout, priceView, 8);
        add(layout, changeView, 2);
        LinearLayout.LayoutParams sparkParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, AndroidUtilities.dp(72));
        sparkParams.topMargin = AndroidUtilities.dp(14);
        layout.addView(sparkline, sparkParams);
        add(layout, note, 12);

        CurrencyRates.refreshIfStale(null);
        CashtagMarket.fetch(ticker, quote -> {
            if (quote == null) {
                priceView.setText("No data");
                changeView.setText("No market data for $" + ticker + " right now.");
                sparkline.setVisibility(View.GONE);
                return;
            }
            priceView.setText(formatUsd(quote.priceUsd));
            double inr = CurrencyRates.toTarget(quote.priceUsd, "USD");
            String change = String.format(Locale.US, "%s%.2f%% in 24h",
                    quote.changePercent24h >= 0 ? "▲ " : "▼ ", Math.abs(quote.changePercent24h));
            if (!Double.isNaN(inr)) {
                change += "  ·  ≈ " + CurrencyRates.formatTarget(inr);
            }
            changeView.setText(change);
            changeView.setTextColor(quote.changePercent24h >= 0 ? COLOR_UP : COLOR_DOWN);
            sparkline.setData(quote.sparkline,
                    quote.changePercent24h >= 0 ? COLOR_UP : COLOR_DOWN);
        });
        new BottomSheet.Builder(context).setCustomView(layout).show();
    }

    private static String formatUsd(double price) {
        if (price >= 1000) {
            return String.format(Locale.US, "$%,.0f", price);
        }
        if (price >= 1) {
            return String.format(Locale.US, "$%,.2f", price);
        }
        return String.format(Locale.US, "$%.4f", price);
    }

    private static class SparklineView extends View {
        private final Paint linePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint fillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private double[] data = new double[0];

        SparklineView(Context context) {
            super(context);
            linePaint.setStyle(Paint.Style.STROKE);
            linePaint.setStrokeWidth(AndroidUtilities.dp(2));
            linePaint.setStrokeJoin(Paint.Join.ROUND);
            linePaint.setStrokeCap(Paint.Cap.ROUND);
            fillPaint.setStyle(Paint.Style.FILL);
        }

        void setData(double[] values, int color) {
            data = values != null ? values : new double[0];
            linePaint.setColor(color);
            fillPaint.setColor((color & 0x00FFFFFF) | 0x24000000);
            setVisibility(data.length >= 2 ? View.VISIBLE : View.GONE);
            invalidate();
        }

        @Override
        protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            if (data.length < 2 || getWidth() == 0 || getHeight() == 0) {
                return;
            }
            double min = data[0], max = data[0];
            for (double value : data) {
                min = Math.min(min, value);
                max = Math.max(max, value);
            }
            if (max == min) {
                max = min + 1;
            }
            float pad = AndroidUtilities.dp(4);
            float width = getWidth() - pad * 2;
            float height = getHeight() - pad * 2;
            Path line = new Path();
            for (int i = 0; i < data.length; i++) {
                float x = pad + width * i / (data.length - 1);
                float y = pad + height * (1f - (float) ((data[i] - min) / (max - min)));
                if (i == 0) {
                    line.moveTo(x, y);
                } else {
                    line.lineTo(x, y);
                }
            }
            Path fill = new Path(line);
            fill.lineTo(pad + width, getHeight());
            fill.lineTo(pad, getHeight());
            fill.close();
            canvas.drawPath(fill, fillPaint);
            canvas.drawPath(line, linePaint);
        }
    }
}
