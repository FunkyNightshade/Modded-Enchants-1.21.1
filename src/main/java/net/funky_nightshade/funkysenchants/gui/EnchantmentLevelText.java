package net.funky_nightshade.funkysenchants.gui;

public final class EnchantmentLevelText {
    private static final int[] VALUES = {1000, 900, 500, 400, 100, 90, 50, 40, 10, 9, 5, 4, 1};
    private static final String[] NUMERALS = {"M", "CM", "D", "CD", "C", "XC", "L", "XL", "X", "IX", "V", "IV", "I"};

    private EnchantmentLevelText() {
    }

    public static String suffix(int level) {
        if (level <= 1) return "";
        int remaining = level;
        StringBuilder result = new StringBuilder();
        for (int i = 0; i < VALUES.length; i++) {
            while (remaining >= VALUES[i]) {
                result.append(NUMERALS[i]);
                remaining -= VALUES[i];
            }
        }
        return " " + result;
    }
}
