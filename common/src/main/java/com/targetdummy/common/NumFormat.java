package com.targetdummy.common;

import java.util.Locale;

/** Shared number formatting so every version renders identical damage/heal/DPS text. */
public final class NumFormat {
    private NumFormat() {
    }

    /** Whole numbers print without decimals; otherwise one decimal place. */
    public static String trim(float amount) {
        if (amount == Math.floor(amount)) {
            return String.valueOf((int) amount);
        }
        return String.format(Locale.ROOT, "%.1f", amount);
    }
}