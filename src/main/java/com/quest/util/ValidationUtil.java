package com.quest.util;

import java.util.Locale;
import java.util.regex.Pattern;

/** Small fail-fast helpers used by YAML loaders and the database layer. */
public final class ValidationUtil {

    private static final Pattern ID_PATTERN = Pattern.compile("[a-z0-9][a-z0-9_-]{0,63}");

    private ValidationUtil() {
    }

    public static <T> T notNull(T value, String name) {
        if (value == null) {
            throw new IllegalArgumentException(name + " must not be null");
        }
        return value;
    }

    public static String text(String value, String name) {
        notNull(value, name);
        String trimmed = value.trim();
        if (trimmed.isEmpty()) {
            throw new IllegalArgumentException(name + " must not be empty");
        }
        return trimmed;
    }

    public static String id(String value, String name) {
        String text = text(value, name).toLowerCase(Locale.ROOT);
        if (!ID_PATTERN.matcher(text).matches()) {
            throw new IllegalArgumentException(name + " '" + value + "' must match " + ID_PATTERN.pattern());
        }
        return text;
    }

    public static int positive(int value, String name) {
        if (value < 1) {
            throw new IllegalArgumentException(name + " must be >= 1 (got " + value + ")");
        }
        return value;
    }

    public static int nonNegative(int value, String name) {
        if (value < 0) {
            throw new IllegalArgumentException(name + " must be >= 0 (got " + value + ")");
        }
        return value;
    }

    public static double nonNegative(double value, String name) {
        if (Double.isNaN(value) || Double.isInfinite(value) || value < 0) {
            throw new IllegalArgumentException(name + " must be a finite number >= 0 (got " + value + ")");
        }
        return value;
    }

    public static int range(int min, int max, String name) {
        positive(min, name + ".min");
        if (max < min) {
            throw new IllegalArgumentException(name + ".max (" + max + ") must be >= min (" + min + ")");
        }
        return max;
    }

    public static double range(double min, double max, String name) {
        nonNegative(min, name + ".min");
        nonNegative(max, name + ".max");
        if (max < min) {
            throw new IllegalArgumentException(name + ".max (" + max + ") must be >= min (" + min + ")");
        }
        return max;
    }
}
