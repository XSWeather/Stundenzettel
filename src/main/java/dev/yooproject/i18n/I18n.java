package dev.yooproject.i18n;

import java.text.MessageFormat;
import java.time.DayOfWeek;
import java.time.format.DateTimeFormatter;
import java.time.format.FormatStyle;
import java.time.format.TextStyle;
import java.time.temporal.TemporalAccessor;
import java.util.Locale;
import java.util.MissingResourceException;
import java.util.ResourceBundle;
import java.util.concurrent.ConcurrentHashMap;
import java.util.logging.Logger;

public final class I18n {

    private static final Logger LOG = Logger.getLogger(I18n.class.getName());
    private static final String BUNDLE = "i18n.messages";
    private static final ResourceBundle.Control NO_FALLBACK =
            ResourceBundle.Control.getNoFallbackControl(ResourceBundle.Control.FORMAT_PROPERTIES);

    private static final ConcurrentHashMap<String, MessageFormat> FORMATS = new ConcurrentHashMap<>();
    private static volatile Language language = Language.DE;
    private static volatile ResourceBundle bundle = load(Language.DE);
    private static volatile DateTimeFormatter longDate;
    private static volatile DateTimeFormatter shortDate;
    private static volatile DateTimeFormatter monthYear;
    private static volatile DateTimeFormatter dayMonth;

    static {
        use(Language.DE);
    }

    private I18n() {
    }

    public static synchronized void use(Language next) {
        language = next;
        bundle = load(next);
        FORMATS.clear();
        var locale = next.locale();
        Locale.setDefault(Locale.Category.FORMAT, locale);
        longDate = DateTimeFormatter.ofLocalizedDate(FormatStyle.FULL).withLocale(locale);
        shortDate = DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withLocale(locale);
        monthYear = DateTimeFormatter.ofPattern("LLLL yyyy", locale);
        dayMonth = DateTimeFormatter.ofPattern(t("format.dayMonth"), locale);
    }

    public static Language language() {
        return language;
    }

    public static Locale locale() {
        return language.locale();
    }

    public static String t(String key) {
        try {
            return bundle.getString(key);
        } catch (MissingResourceException e) {
            LOG.warning(() -> "Missing translation: " + key + " [" + language + "]");
            return key;
        }
    }

    public static String t(String key, Object... args) {
        var pattern = t(key);
        if (args.length == 0) {
            return pattern;
        }
        return FORMATS.computeIfAbsent(key, k -> new MessageFormat(pattern.replace("'", "''"), locale())).format(args);
    }

    public static String label(Enum<?> value) {
        return t(value.getDeclaringClass().getSimpleName().toLowerCase(Locale.ROOT) + "." + value.name());
    }

    public static String longDate(TemporalAccessor date) {
        return capitalize(longDate.format(date));
    }

    public static String shortDate(TemporalAccessor date) {
        return shortDate.format(date);
    }

    public static String dayMonth(TemporalAccessor date) {
        return capitalize(dayMonth.format(date));
    }

    public static String monthYear(TemporalAccessor month) {
        return capitalize(monthYear.format(month));
    }

    public static String weekdayShort(DayOfWeek day) {
        var name = day.getDisplayName(TextStyle.SHORT_STANDALONE, locale());
        if (name.endsWith(".")) {
            name = name.substring(0, name.length() - 1);
        }
        if (name.length() > 2 && language != Language.EN) {
            name = name.substring(0, 2);
        }
        return capitalize(name);
    }

    public static String weekdayLong(DayOfWeek day) {
        return capitalize(day.getDisplayName(TextStyle.FULL_STANDALONE, locale()));
    }

    private static String capitalize(String text) {
        return text.isEmpty() ? text : text.substring(0, 1).toUpperCase(locale()) + text.substring(1);
    }

    private static ResourceBundle load(Language language) {
        return ResourceBundle.getBundle(BUNDLE, language.locale(), NO_FALLBACK);
    }
}
