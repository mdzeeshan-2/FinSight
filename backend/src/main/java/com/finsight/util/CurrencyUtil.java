package com.finsight.util;

import java.math.BigDecimal;
import java.security.SecureRandom;
import java.text.NumberFormat;
import java.util.Locale;

public final class CurrencyUtil {

    private static final SecureRandom RANDOM = new SecureRandom();

    private CurrencyUtil() {
    }

    public static String formatIndianRupee(BigDecimal amount) {
        if (amount == null) {
            return "₹0.00";
        }
        // NumberFormat is not thread-safe, so it cannot be shared between requests.
        NumberFormat format = NumberFormat.getCurrencyInstance(new Locale("en", "IN"));
        format.setMinimumFractionDigits(2);
        format.setMaximumFractionDigits(2);
        return format.format(amount);
    }

    public static String generateAccountNumber() {
        long randomPart = RANDOM.nextLong(1_000_000_000L, 10_000_000_000L);
        return "FS" + randomPart;
    }
}
