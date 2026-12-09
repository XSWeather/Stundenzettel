package dev.yooproject.model;

/**
 * Sign-in and registration rules for the whole organisation.
 *
 * @param selfRegistration   whether people may create their own account on the sign-in screen
 * @param rememberDays       how long "stay signed in" lasts; 0 turns the feature off
 * @param bindToIp           a remembered sign-in only works again from an IP address it was used from
 * @param publicIpLookup     also look up the public IP address (one request to Cloudflare) for history and binding
 * @param captchaEnabled     ask for a Cloudflare Turnstile check before a new account is created
 * @param captchaSiteKey     Turnstile site key (public)
 * @param captchaSecret      Turnstile secret key (kept in the encrypted organisation file)
 * @param historyDays        how long the session history is kept
 * @param autoLockMinutes    lock the window after this many minutes without keyboard or mouse; 0 = never
 */
public record SecuritySettings(boolean selfRegistration, int rememberDays, boolean bindToIp, boolean publicIpLookup,
                               boolean captchaEnabled, String captchaSiteKey, String captchaSecret, int historyDays,
                               int autoLockMinutes) {

    public static final int DEFAULT_AUTO_LOCK = 15;

    public static final int MAX_REMEMBER_DAYS = 365;

    public SecuritySettings {
        captchaSiteKey = captchaSiteKey == null ? "" : captchaSiteKey.strip();
        captchaSecret = captchaSecret == null ? "" : captchaSecret.strip();
        if (rememberDays < 0 || rememberDays > MAX_REMEMBER_DAYS) {
            throw new IllegalArgumentException("error.security.remember");
        }
        if (historyDays < 7 || historyDays > 3650) {
            throw new IllegalArgumentException("error.security.history");
        }
        if (!captchaSiteKey.matches("[A-Za-z0-9_-]{0,100}") || !captchaSecret.matches("[A-Za-z0-9_.-]{0,200}")) {
            throw new IllegalArgumentException("error.security.captchaKey");
        }
        if (captchaEnabled && (captchaSiteKey.isEmpty() || captchaSecret.isEmpty())) {
            throw new IllegalArgumentException("error.security.captchaMissing");
        }
        if (autoLockMinutes < 0 || autoLockMinutes > 240) {
            throw new IllegalArgumentException("error.security.autoLock");
        }
    }

    public SecuritySettings(boolean selfRegistration, int rememberDays, boolean bindToIp, boolean publicIpLookup,
                            boolean captchaEnabled, String captchaSiteKey, String captchaSecret, int historyDays) {
        this(selfRegistration, rememberDays, bindToIp, publicIpLookup, captchaEnabled, captchaSiteKey, captchaSecret,
                historyDays, DEFAULT_AUTO_LOCK);
    }

    public static SecuritySettings defaults() {
        return new SecuritySettings(true, 30, true, false, false, "", "", 180, DEFAULT_AUTO_LOCK);
    }

    public boolean rememberEnabled() {
        return rememberDays > 0;
    }

    public boolean captchaActive() {
        return captchaEnabled && !captchaSiteKey.isEmpty() && !captchaSecret.isEmpty();
    }
}
