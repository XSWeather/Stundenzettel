package dev.yooproject.security;

import dev.yooproject.model.Text;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PasswordAndTextTest {

    @ParameterizedTest(name = "{0} → {1}")
    @CsvSource({
            "kurz1A, error.password.length",
            "nur-kleinbuchstaben1, error.password.mix",
            "Password1234, error.password.trivial",
            "Qwertz-Garten7, error.password.trivial",
            "Aaaaaaaaaa1a, error.password.trivial",
            "Sicher#2026x, OK",
            "Mein-Neues#Pw7, OK"
    })
    @DisplayName("Passwortregeln")
    void passwordPolicy(String password, String expected) {
        var violation = PasswordPolicy.violation(password.toCharArray());
        assertEquals(expected, violation == null ? "OK" : violation);
    }

    @Test
    void passwordLongerThan256IsRejected() {
        var tooLong = ("Ab1" + "x".repeat(260)).toCharArray();
        assertEquals("error.password.tooLong", PasswordPolicy.violation(tooLong));
    }

    @Test
    void hashingAndVerification() {
        var hasher = new PasswordHasher(new java.security.SecureRandom());
        var hash = hasher.hash("Sicher#2026x".toCharArray());
        assertTrue(hasher.verify("Sicher#2026x".toCharArray(), hash));
        assertEquals(false, hasher.verify("Sicher#2026y".toCharArray(), hash));
        assertEquals(false, hash.contains("Sicher"), "the password never appears in the hash");
    }

    @Test
    @DisplayName("HTML am Anfang wird entschärft, Steuer- und Bidi-Zeichen entfernt")
    void textSanitizer() {
        assertTrue(Text.plain("<html><img src=http://x>", 80).startsWith("​"));
        assertEquals("abc", Text.plain("a‮b\u0000c\n", 80));
        assertEquals("a b", Text.plain("a\tb", 80));
        assertEquals("Zeile 1\nZeile 2", Text.multiline("Zeile 1\nZeile 2\u0007", 80));
        assertEquals(10, Text.plain("x".repeat(50), 10).length());
        assertEquals("&lt;b&gt;&amp;&#39;&quot;", Text.html("<b>&'\""));
    }
}
