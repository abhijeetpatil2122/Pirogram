/*
 * Pirogram — prices and cashtags in messages.
 *
 * Feature idea and behaviour adapted (reimplemented in Java for Android) from
 * the iOS "Currency Converter" design by haoadmakfbjkvba
 * (https://github.com/haoadmakfbjkvba/telegram-currency-converter, published
 * openly for use under the terms of Telegram-iOS) and the cashtag sheet in
 * IlyaGrshin's FeedPrototype (https://github.com/IlyaGrshin/FeedPrototype,
 * GPL-2.0). Credit to both designers.
 *
 * This file only detects prices / $TICKER cashtags in message text and marks
 * them with tappable spans. Conversion lives in CurrencyRates, market data in
 * CashtagMarket, presentation in MoneySheets.
 */

package org.telegram.messenger.pirogram;

import android.text.Spannable;
import android.text.Spanned;
import android.text.TextPaint;
import android.text.style.ClickableSpan;
import android.view.View;

import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.TextStyleSpan;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public class MoneySpans {

    /** A detected price: amount in {@link #code}, as written in the message. */
    public static class Price {
        public final double amount;
        public final String code;
        public final String original;
        public final int start;
        public final int end;

        Price(double amount, String code, String original, int start, int end) {
            this.amount = amount;
            this.code = code;
            this.original = original;
            this.start = start;
            this.end = end;
        }
    }

    public static class PriceSpan extends ClickableSpan {
        public final Price price;

        PriceSpan(Price price) {
            this.price = price;
        }

        @Override
        public void onClick(View widget) {
            MoneySheets.showPrice(widget.getContext(), price);
        }

        @Override
        public void updateDrawState(TextPaint ds) {
            style(ds);
        }
    }

    public static class CashtagSpan extends ClickableSpan {
        public final String ticker;

        CashtagSpan(String ticker) {
            this.ticker = ticker;
        }

        @Override
        public void onClick(View widget) {
            MoneySheets.showCashtag(widget.getContext(), ticker);
        }

        @Override
        public void updateDrawState(TextPaint ds) {
            style(ds);
        }
    }

    private static void style(TextPaint ds) {
        int color = ds.linkColor != 0 ? ds.linkColor : Theme.getColor(Theme.key_chat_messageLinkIn);
        ds.setColor(color);
        ds.setUnderlineText(false);
        // Soft chip behind the price, like the iOS design.
        ds.bgColor = (color & 0x00FFFFFF) | 0x1F000000;
    }

    // Number: 100, 1,000, 1,00,000 (Indian grouping), 99.50, 1 000, with an
    // optional k/M/B multiplier. A trailing letter other than the multiplier
    // disqualifies it ("AMD 7800X3D" is not a price).
    private static final String NUM = "(\\d(?:[\\d,]*\\d)?(?:[ \\u00A0]\\d{3})*)(?:\\.(\\d{1,2}))?([kKmMbB])?(?![\\p{L}\\d])";
    private static final String CODES = "USD|EUR|GBP|INR|JPY|CNY|AED|AUD|CAD|CHF|HKD|SGD|NZD|KRW|THB|MYR|IDR|PHP|BRL|MXN|ZAR|TRY|PLN|SEK|NOK|DKK|CZK|HUF|ILS";
    private static final String NAMES = "dollars?|euros?|rupees?|yen|yuan|dirhams?|francs?";

    private static final Pattern SYMBOL_FIRST = Pattern.compile("([$€£₹¥])\\s?" + NUM);
    private static final Pattern CODE_FIRST = Pattern.compile("\\b(" + CODES + ")\\s?" + NUM);
    private static final Pattern CODE_LAST = Pattern.compile(NUM + "\\s?(" + CODES + "|usd|eur|inr|aed)\\b");
    private static final Pattern NAME_LAST = Pattern.compile(NUM + "\\s(" + NAMES + ")\\b", Pattern.CASE_INSENSITIVE);
    private static final Pattern CASHTAG = Pattern.compile("\\$([A-Z]{2,10})\\b(?![\\d])");

    private static String codeForSymbol(char s) {
        switch (s) {
            case '$': return "USD";
            case '€': return "EUR";
            case '£': return "GBP";
            case '₹': return "INR";
            case '¥': return "JPY";
            default: return null;
        }
    }

    private static String codeForName(String name) {
        String n = name.toLowerCase();
        if (n.startsWith("dollar")) return "USD";
        if (n.startsWith("euro")) return "EUR";
        if (n.startsWith("rupee")) return "INR";
        if (n.equals("yen")) return "JPY";
        if (n.equals("yuan")) return "CNY";
        if (n.startsWith("dirham")) return "AED";
        if (n.startsWith("franc")) return "CHF";
        return null;
    }

    private static double parseAmount(String intPart, String fracPart, String multiplier) {
        try {
            // "€1,50" is a decimal comma, not thousands grouping.
            if (fracPart == null && intPart.matches("\\d+,\\d{2}")) {
                intPart = intPart.replace(",", ".");
                double decimal = Double.parseDouble(intPart);
                return applyMultiplier(decimal, multiplier);
            }
            String s = intPart.replace(",", "").replace(" ", "").replace("\u00A0", "");
            double value = Double.parseDouble(s);
            if (fracPart != null) {
                value += Double.parseDouble("0." + fracPart);
            }
            return applyMultiplier(value, multiplier);
        } catch (Exception e) {
            return -1;
        }
    }

    private static double applyMultiplier(double value, String multiplier) {
        if (multiplier != null) {
            char m = Character.toLowerCase(multiplier.charAt(0));
            if (m == 'k') value *= 1_000d;
            else if (m == 'm') value *= 1_000_000d;
            else if (m == 'b') value *= 1_000_000_000d;
        }
        return value;
    }

    private static boolean isFiatCode(String ticker) {
        return (" " + CODES.replace('|', ' ') + " ").contains(" " + ticker + " ");
    }

    private static class Hit {
        final int start, end;
        final Price price;      // null for cashtags
        final String ticker;    // null for prices

        Hit(Price price) {
            this.price = price;
            this.ticker = null;
            this.start = price.start;
            this.end = price.end;
        }

        Hit(String ticker, int start, int end) {
            this.price = null;
            this.ticker = ticker;
            this.start = start;
            this.end = end;
        }
    }

    private static List<Hit> findHits(CharSequence text) {
        List<Hit> hits = new ArrayList<>();
        if (text == null || text.length() == 0) {
            return hits;
        }
        String s = text.toString();
        boolean hasDigit = false;
        for (int i = 0; i < s.length(); i++) {
            if (Character.isDigit(s.charAt(i))) {
                hasDigit = true;
                break;
            }
        }
        if (hasDigit) {
            Matcher m = SYMBOL_FIRST.matcher(s);
            while (m.find()) {
                double amount = parseAmount(m.group(2), m.group(3), m.group(4));
                if (amount > 0) {
                    hits.add(new Hit(new Price(amount, codeForSymbol(m.group(1).charAt(0)),
                            s.substring(m.start(), m.end()), m.start(), m.end())));
                }
            }
            m = CODE_FIRST.matcher(s);
            while (m.find()) {
                double amount = parseAmount(m.group(2), m.group(3), m.group(4));
                if (amount > 0) {
                    hits.add(new Hit(new Price(amount, m.group(1),
                            s.substring(m.start(), m.end()), m.start(), m.end())));
                }
            }
            m = CODE_LAST.matcher(s);
            while (m.find()) {
                double amount = parseAmount(m.group(1), m.group(2), m.group(3));
                if (amount > 0) {
                    hits.add(new Hit(new Price(amount, m.group(4).toUpperCase(),
                            s.substring(m.start(), m.end()), m.start(), m.end())));
                }
            }
            m = NAME_LAST.matcher(s);
            while (m.find()) {
                String code = codeForName(m.group(4));
                double amount = parseAmount(m.group(1), m.group(2), m.group(3));
                if (code != null && amount > 0) {
                    hits.add(new Hit(new Price(amount, code,
                            s.substring(m.start(), m.end()), m.start(), m.end())));
                }
            }
        }
        if (s.indexOf('$') >= 0) {
            Matcher m = CASHTAG.matcher(s);
            while (m.find()) {
                String ticker = m.group(1);
                if (!isFiatCode(ticker)) {
                    hits.add(new Hit(ticker, m.start(), m.end()));
                }
            }
        }
        Collections.sort(hits, (a, b) -> a.start != b.start ? a.start - b.start : b.end - a.end);
        // Drop overlaps, keeping the earliest (and longest at the same start).
        List<Hit> result = new ArrayList<>();
        int coveredUntil = -1;
        for (Hit hit : hits) {
            if (hit.start >= coveredUntil) {
                result.add(hit);
                coveredUntil = hit.end;
            }
        }
        return result;
    }

    /** Ranges already claimed by links/mentions/hidden spoilers keep their own behaviour. */
    private static boolean isBlocked(Spannable text, int start, int end) {
        ClickableSpan[] links = text.getSpans(start, end, ClickableSpan.class);
        for (ClickableSpan link : links) {
            if (!(link instanceof PriceSpan) && !(link instanceof CashtagSpan)
                    && text.getSpanStart(link) < end && text.getSpanEnd(link) > start) {
                return true;
            }
        }
        TextStyleSpan[] styles = text.getSpans(start, end, TextStyleSpan.class);
        for (TextStyleSpan styleSpan : styles) {
            if (styleSpan.isSpoiler() && !styleSpan.isSpoilerRevealed()
                    && text.getSpanStart(styleSpan) < end && text.getSpanEnd(styleSpan) > start) {
                return true;
            }
        }
        return false;
    }

    /** Marks prices and cashtags in message text as tappable. Safe to call repeatedly. */
    public static void apply(CharSequence text) {
        if (!(text instanceof Spannable)) {
            return;
        }
        Spannable spannable = (Spannable) text;
        try {
            for (PriceSpan old : spannable.getSpans(0, spannable.length(), PriceSpan.class)) {
                spannable.removeSpan(old);
            }
            for (CashtagSpan old : spannable.getSpans(0, spannable.length(), CashtagSpan.class)) {
                spannable.removeSpan(old);
            }
            for (Hit hit : findHits(spannable)) {
                if (isBlocked(spannable, hit.start, hit.end)) {
                    continue;
                }
                Object span = hit.price != null ? new PriceSpan(hit.price) : new CashtagSpan(hit.ticker);
                spannable.setSpan(span, hit.start, hit.end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            }
        } catch (Exception ignored) {
            // Highlighting must never break message rendering.
        }
    }

    /** All convertible prices in the text (for the long-press "Convert prices" menu). */
    public static List<Price> findPrices(CharSequence text) {
        List<Price> prices = new ArrayList<>();
        try {
            for (Hit hit : findHits(text)) {
                if (hit.price == null) {
                    continue;
                }
                if (text instanceof Spannable && isBlocked((Spannable) text, hit.start, hit.end)) {
                    continue;
                }
                prices.add(hit.price);
            }
        } catch (Exception ignored) {
        }
        return prices;
    }

    public static boolean hasPrices(CharSequence text) {
        return !findPrices(text).isEmpty();
    }
}
