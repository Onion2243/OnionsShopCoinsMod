package com.onion.onionshopcoins;

import java.util.Locale;

public final class CoinText {
    private CoinText() {}

    public static String grouped(long amount) {
        if (amount > -1000 && amount < 1000) {
            return Long.toString(amount);
        }
        return String.format(Locale.US, "%,d", amount);
    }

    public static Object[] groupedArguments(Object... args) {
        Object[] formatted = args.clone();
        for (int i = 0; i < formatted.length; i++) {
            if (formatted[i] instanceof Integer amount) {
                formatted[i] = grouped(amount);
            } else if (formatted[i] instanceof Long amount) {
                formatted[i] = grouped(amount);
            }
        }
        return formatted;
    }
}
