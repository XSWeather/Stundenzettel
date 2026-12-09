package dev.yooproject.security;

public final class PasswordPolicy {

    public static final int MIN_LENGTH = 10;
    /** Upper bound so a huge input cannot keep PBKDF2 busy. */
    public static final int MAX_LENGTH = 256;

    private PasswordPolicy() {
    }

    public static String violation(char[] password) {
        if (password.length < MIN_LENGTH) {
            return "error.password.length";
        }
        if (password.length > MAX_LENGTH) {
            return "error.password.tooLong";
        }
        if (isTrivial(password)) {
            return "error.password.trivial";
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

    /** Rejects passwords made of one repeated character or a plain keyboard/number run such as "Abcdefgh12". */
    static boolean isTrivial(char[] password) {
        int distinct = (int) new String(password).toLowerCase(java.util.Locale.ROOT).chars().distinct().count();
        if (distinct <= 3) {
            return true;
        }
        var lower = new String(password).toLowerCase(java.util.Locale.ROOT);
        for (var run : RUNS) {
            if (lower.contains(run)) {
                return true;
            }
        }
        return false;
    }

    private static final String[] RUNS = {"passwort", "password", "qwertz", "qwerty", "123456", "abcdef", "asdfgh",
            "letmein", "welcome", "willkommen", "stundenzettel", "1q2w3e", "111111", "000000", "йцукен", "пароль"};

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
