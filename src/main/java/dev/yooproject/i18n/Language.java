package dev.yooproject.i18n;

import java.util.Locale;

public enum Language {
    DE("Deutsch", Locale.GERMANY),
    EN("English", Locale.UK),
    RU("Русский", Locale.of("ru", "RU")),
    UK("Українська", Locale.of("uk", "UA"));

    private final String nativeName;
    private final Locale locale;

    Language(String nativeName, Locale locale) {
        this.nativeName = nativeName;
        this.locale = locale;
    }

    public Locale locale() {
        return locale;
    }

    public static Language parse(String code) {
        if (code != null) {
            for (var language : values()) {
                if (language.name().equalsIgnoreCase(code)) {
                    return language;
                }
            }
        }
        return DE;
    }

    public static Language system() {
        var system = Locale.getDefault().getLanguage();
        for (var language : values()) {
            if (language.locale.getLanguage().equals(system)) {
                return language;
            }
        }
        return DE;
    }

    @Override
    public String toString() {
        return nativeName;
    }
}
