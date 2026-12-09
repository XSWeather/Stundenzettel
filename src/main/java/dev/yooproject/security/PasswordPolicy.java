package dev.yooproject.security;

public final class PasswordPolicy {

    public static final int MIN_LENGTH = 10;

    private PasswordPolicy() {
    }

    public static String violation(char[] password) {
        if (password.length < MIN_LENGTH) {
            return "error.password.length";
        }
        boolean lower = false;
        boolean upper = false;
        boolean digit = false;
        for (char c : password) {
            lower |= Character.isLowerCase(c);
            upper |= Character.isUpperCase(c);
            digit |= Character.isDigit(c);
        }
        return lower && upper && digit ? null : "error.password.mix";
    }

    public static int strength(char[] password) {
        if (password.length == 0) {
            return 0;
        }
        int classes = 0;
        boolean lower = false;
        boolean upper = false;
        boolean digit = false;
        boolean symbol = false;
        for (char c : password) {
            if (Character.isLowerCase(c)) {
                lower = true;
            } else if (Character.isUpperCase(c)) {
                upper = true;
            } else if (Character.isDigit(c)) {
                digit = true;
            } else {
                symbol = true;
            }
        }
        for (boolean present : new boolean[]{lower, upper, digit, symbol}) {
            if (present) {
                classes++;
            }
        }
        int score = password.length >= 16 ? 2 : password.length >= MIN_LENGTH ? 1 : 0;
        score += classes >= 4 ? 2 : classes >= 3 ? 1 : 0;
        return Math.max(1, Math.min(4, score));
    }
}
