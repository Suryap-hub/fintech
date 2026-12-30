package com.project.fintech.notification;

import com.project.fintech.entity.CurrencyCode;

import java.math.BigDecimal;
import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;
import java.util.Locale;

/** Formats amounts for messages, e.g. "₹5,000.00". */
public final class MoneyFormatter {

    private MoneyFormatter() {
    }

    public static String format(BigDecimal amount, CurrencyCode currency) {
        DecimalFormat format = new DecimalFormat("#,##0.00", DecimalFormatSymbols.getInstance(Locale.ROOT));
        return symbol(currency) + format.format(amount);
    }

    private static String symbol(CurrencyCode currency) {
        return switch (currency) {
            case INR -> "₹";
            case USD -> "$";
            case EUR -> "€";
        };
    }
}
