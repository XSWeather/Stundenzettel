package dev.yooproject.security;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import dev.yooproject.service.Json;

import java.io.IOException;
import java.io.InputStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.URLDecoder;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.logging.Logger;
import java.util.regex.Pattern;

/**
 * Cloudflare Turnstile ("I am not a robot") for a desktop application.
 *
 * <p>A desktop window cannot host the widget, so a small web server is started on {@code 127.0.0.1} on a
 * random port. The page it serves is opened in the default browser, shows the widget and posts the token
 * back to that server. The token is then checked server-side at Cloudflare's {@code siteverify} endpoint
 * with the secret key, exactly as a website would do it.</p>
 *
 * <p>Hardening: the page lives under a random 128-bit path, the server only answers requests whose
 * {@code Host} header is its own loopback address (no DNS rebinding), accepts exactly one token, checks
 * {@code action} and {@code hostname} of the answer, sends a strict Content-Security-Policy and stops
 * after ten minutes.</p>
 *
 * <p>In the Cloudflare dashboard, {@code 127.0.0.1} must be among the widget's hostnames.</p>
 */
public final class Turnstile {

    private static final Logger LOG = Logger.getLogger(Turnstile.class.getName());
    private static final URI SITEVERIFY = URI.create("https://challenges.cloudflare.com/turnstile/v0/siteverify");
    private static final String SCRIPT = "https://challenges.cloudflare.com/turnstile/v0/api.js";
    private static final Pattern TOKEN = Pattern.compile("[A-Za-z0-9._\\-:]{10,2048}");
    private static final Set<String> HOSTNAMES = Set.of("127.0.0.1", "localhost");
    private static final Duration LIFETIME = Duration.ofMinutes(10);
    private static final Duration PASS_VALIDITY = Duration.ofMinutes(5);

    private Turnstile() {
    }

    /** Proof that a person solved the challenge. Valid for five minutes and for one registration only. */
    public static final class Pass {
        private final Instant verifiedAt;
        private final AtomicBoolean used = new AtomicBoolean();

        Pass(Instant verifiedAt) {
            this.verifiedAt = verifiedAt;
        }

        public Instant verifiedAt() {
            return verifiedAt;
        }

        public boolean isFresh(Instant now) {
            return !used.get() && now.isBefore(verifiedAt.plus(PASS_VALIDITY));
        }

        /** Marks the pass as spent; returns false if it was already spent or too old. */
        public boolean consume(Instant now) {
            return now.isBefore(verifiedAt.plus(PASS_VALIDITY)) && used.compareAndSet(false, true);
        }
    }

    /** Texts shown on the browser page, already translated. */
    public record Texts(String language, String title, String lead, String success, String failure, String expired) {
    }

    public static final class VerificationException extends Exception {
        private final List<String> codes;

        VerificationException(String message, List<String> codes) {
            super(message);
            this.codes = List.copyOf(codes);
        }

        public List<String> codes() {
            return codes;
        }
    }

    /** A running challenge: one local page, one expected answer. */
    public static final class Challenge implements AutoCloseable {
        private final HttpServer server;
        private final ScheduledExecutorService timer;
        private final CompletableFuture<Pass> result = new CompletableFuture<>();
        private final AtomicBoolean answered = new AtomicBoolean();
        private final URI page;
        private final String hostHeader;
        private final String path;

        private Challenge(HttpServer server, ScheduledExecutorService timer, String path) {
            this.server = server;
            this.timer = timer;
            this.path = path;
            int port = server.getAddress().getPort();
            this.hostHeader = "127.0.0.1:" + port;
            this.page = URI.create("http://" + hostHeader + path);
        }

        public URI page() {
            return page;
        }

        public CompletableFuture<Pass> result() {
            return result;
        }

        @Override
        public void close() {
            result.cancel(false);
            server.stop(0);
            timer.shutdownNow();
        }
    }

    public static Challenge start(String siteKey, String secret, String action, Texts texts, Clock clock)
            throws IOException {
        if (siteKey == null || siteKey.isBlank() || secret == null || secret.isBlank()) {
            throw new IllegalArgumentException("error.security.captchaMissing");
        }
        var random = new SecureRandom();
        var nonceBytes = new byte[16];
        random.nextBytes(nonceBytes);
        var nonce = Base64.getUrlEncoder().withoutPadding().encodeToString(nonceBytes);
        var path = "/challenge/" + nonce;
        var server = HttpServer.create(new InetSocketAddress(InetAddress.getByName("127.0.0.1"), 0), 8);
        var timer = Executors.newSingleThreadScheduledExecutor(r -> {
            var thread = new Thread(r, "turnstile-timeout");
            thread.setDaemon(true);
            return thread;
        });
        server.setExecutor(Executors.newFixedThreadPool(2, r -> {
            var thread = new Thread(r, "turnstile-http");
            thread.setDaemon(true);
            return thread;
        }));
        var challenge = new Challenge(server, timer, path);
        server.createContext("/", exchange -> handle(exchange, challenge, siteKey, secret, action, texts, clock));
        server.start();
        timer.schedule(() -> {
            challenge.result.completeExceptionally(new VerificationException("error.captcha.timeout", List.of()));
            server.stop(0);
        }, LIFETIME.toSeconds(), TimeUnit.SECONDS);
        challenge.result.whenComplete((pass, error) -> timer.schedule(() -> server.stop(0), 2, TimeUnit.SECONDS));
        return challenge;
    }

    private static void handle(HttpExchange exchange, Challenge challenge, String siteKey, String secret, String action,
                               Texts texts, Clock clock) throws IOException {
        try (exchange) {
            var host = exchange.getRequestHeaders().getFirst("Host");
            if (!challenge.hostHeader.equalsIgnoreCase(host)) {
                send(exchange, 421, "text/plain", "Misdirected request");
                return;
            }
            var uri = exchange.getRequestURI().getRawPath();
            var method = exchange.getRequestMethod();
            if (uri.equals(challenge.path) && method.equals("GET")) {
                var scriptNonce = UUID.randomUUID().toString().replace("-", "");
                exchange.getResponseHeaders().set("Content-Security-Policy", "default-src 'none'; "
                        + "script-src 'nonce-" + scriptNonce + "' https://challenges.cloudflare.com; "
                        + "frame-src https://challenges.cloudflare.com; connect-src 'self'; "
                        + "style-src 'unsafe-inline'; img-src data:; base-uri 'none'; form-action 'none'; "
                        + "frame-ancestors 'none'");
                send(exchange, 200, "text/html; charset=utf-8", page(siteKey, action, texts, scriptNonce, challenge.path));
                return;
            }
            if (uri.equals(challenge.path + "/verify") && method.equals("POST")) {
                verifyRequest(exchange, challenge, secret, action, clock);
                return;
            }
            send(exchange, 404, "text/plain", "Not found");
        } catch (RuntimeException e) {
            LOG.warning(() -> "Turnstile request failed: " + e);
        }
    }

    private static void verifyRequest(HttpExchange exchange, Challenge challenge, String secret, String action,
                                      Clock clock) throws IOException {
        var origin = exchange.getRequestHeaders().getFirst("Origin");
        if (origin != null && !origin.equalsIgnoreCase("http://" + challenge.hostHeader)) {
            send(exchange, 403, "application/json", "{\"ok\":false,\"error\":\"origin\"}");
            return;
        }
        var body = readLimited(exchange.getRequestBody(), 4096);
        String token = null;
        for (var pair : body.split("&")) {
            int eq = pair.indexOf('=');
            if (eq > 0 && pair.substring(0, eq).equals("token")) {
                token = URLDecoder.decode(pair.substring(eq + 1), StandardCharsets.UTF_8);
            }
        }
        if (token == null || !TOKEN.matcher(token).matches()) {
            send(exchange, 400, "application/json", "{\"ok\":false,\"error\":\"token\"}");
            return;
        }
        if (!challenge.answered.compareAndSet(false, true)) {
            send(exchange, 409, "application/json", "{\"ok\":false,\"error\":\"used\"}");
            return;
        }
        try {
            verify(secret, token, action);
            var pass = new Pass(Instant.now(clock));
            challenge.result.complete(pass);
            send(exchange, 200, "application/json", "{\"ok\":true}");
        } catch (VerificationException e) {
            challenge.result.completeExceptionally(e);
            send(exchange, 200, "application/json", "{\"ok\":false,\"error\":" + Json.write(String.join(",", e.codes()), false) + "}");
        }
    }

    /** Server-side token check at Cloudflare. */
    static void verify(String secret, String token, String action) throws VerificationException {
        var form = "secret=" + enc(secret) + "&response=" + enc(token) + "&idempotency_key=" + enc(UUID.randomUUID().toString());
        HttpResponse<String> response;
        try {
            var client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(8))
                    .followRedirects(HttpClient.Redirect.NEVER).build();
            var request = HttpRequest.newBuilder(siteverify()).timeout(Duration.ofSeconds(12))
                    .header("Content-Type", "application/x-www-form-urlencoded")
                    .POST(HttpRequest.BodyPublishers.ofString(form)).build();
            response = client.send(request, HttpResponse.BodyHandlers.ofString());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new VerificationException("error.captcha.network", List.of("interrupted"));
        } catch (IOException e) {
            throw new VerificationException("error.captcha.network", List.of(String.valueOf(e.getMessage())));
        }
        if (response.statusCode() != 200 || response.body().length() > 65536) {
            throw new VerificationException("error.captcha.network", List.of("http-" + response.statusCode()));
        }
        Map<?, ?> json;
        try {
            json = Json.parse(response.body()) instanceof Map<?, ?> map ? map : Map.of();
        } catch (IllegalArgumentException e) {
            throw new VerificationException("error.captcha.network", List.of("bad-json"));
        }
        var codes = json.get("error-codes") instanceof List<?> list ? list.stream().map(String::valueOf).toList() : List.<String>of();
        if (!Boolean.TRUE.equals(json.get("success"))) {
            throw new VerificationException("error.captcha.failed", codes);
        }
        boolean testKey = isTestSecret(secret);
        var answeredAction = json.get("action") instanceof String a ? a : "";
        if (!testKey && !answeredAction.isEmpty() && !answeredAction.equals(action)) {
            throw new VerificationException("error.captcha.failed", List.of("action-mismatch"));
        }
        var hostname = json.get("hostname") instanceof String h ? h.toLowerCase(Locale.ROOT) : "";
        if (!testKey && !HOSTNAMES.contains(hostname)) {
            throw new VerificationException("error.captcha.failed", List.of("hostname-mismatch:" + hostname));
        }
    }

    /** Cloudflare's documented dummy secrets ("1x000…AA" etc.) for testing. */
    public static boolean isTestSecret(String secret) {
        return secret != null && secret.matches("[123]x0{30,}A[AB]");
    }

    private static URI siteverify() {
        // A replacement endpoint is accepted for automated tests, but only on this machine.
        var override = System.getProperty("stundenzettel.turnstile.verify");
        if (override != null && !override.isBlank()) {
            var uri = URI.create(override);
            if ("http".equals(uri.getScheme()) && "127.0.0.1".equals(uri.getHost())) {
                return uri;
            }
        }
        return SITEVERIFY;
    }

    private static String page(String siteKey, String action, Texts t, String scriptNonce, String path) {
        return """
                <!DOCTYPE html>
                <html lang="%1$s"><head><meta charset="utf-8">
                <meta name="viewport" content="width=device-width, initial-scale=1">
                <meta name="referrer" content="no-referrer">
                <title>%2$s</title>
                <style>
                  :root { color-scheme: light dark; }
                  body { margin:0; min-height:100vh; display:grid; place-items:center; background:#F4F2EC;
                         font: 15px/1.5 -apple-system, "Segoe UI", Inter, Roboto, sans-serif; color:#1F1E1C; }
                  .card { background:#fff; border:1px solid #E5E1D7; border-radius:16px; padding:32px 36px;
                          width:min(420px, 90vw); box-shadow:0 10px 30px rgba(0,0,0,.06); text-align:center; }
                  h1 { font-size:20px; margin:0 0 6px; }
                  p { color:#6B6862; margin:0 0 22px; }
                  .state { margin-top:18px; min-height:24px; font-weight:600; }
                  .ok { color:#2E7D4F; } .bad { color:#B3402F; }
                  .brand { margin-top:22px; font-size:12px; color:#A9A59B; }
                  @media (prefers-color-scheme: dark) {
                    body { background:#1c1b19; color:#eee; } .card { background:#26241f; border-color:#3a372f; }
                    p { color:#b8b3a7; }
                  }
                </style>
                <script nonce="%3$s" src="%4$s" async defer></script>
                </head><body>
                <main class="card">
                  <h1>%2$s</h1>
                  <p>%5$s</p>
                  <div class="cf-turnstile" data-sitekey="%6$s" data-action="%7$s" data-language="%1$s"
                       data-callback="szDone" data-error-callback="szError" data-expired-callback="szExpired"
                       data-refresh-expired="manual"></div>
                  <div id="state" class="state" role="status" aria-live="polite"></div>
                  <div class="brand">Stundenzettel · Cloudflare Turnstile</div>
                </main>
                <script nonce="%3$s">
                  var szSent = false;
                  function szShow(text, cls) { var s = document.getElementById('state'); s.textContent = text; s.className = 'state ' + cls; }
                  function szDone(token) {
                    if (szSent) return; szSent = true;
                    fetch('%8$s/verify', { method: 'POST', headers: { 'Content-Type': 'application/x-www-form-urlencoded' },
                      body: 'token=' + encodeURIComponent(token), credentials: 'omit', cache: 'no-store' })
                      .then(function (r) { return r.json(); })
                      .then(function (j) { if (j.ok) { szShow(%9$s, 'ok'); setTimeout(function () { window.close(); }, 1500); }
                                           else { szShow(%10$s + (j.error ? ' (' + j.error + ')' : ''), 'bad'); } })
                      .catch(function () { szShow(%10$s, 'bad'); });
                  }
                  function szError() { szShow(%10$s, 'bad'); }
                  function szExpired() { if (!szSent) szShow(%11$s, 'bad'); }
                </script>
                </body></html>
                """.formatted(attr(t.language()), html(t.title()), scriptNonce, SCRIPT, html(t.lead()), attr(siteKey),
                attr(action), path, js(t.success()), js(t.failure()), js(t.expired()));
    }

    private static String readLimited(InputStream in, int limit) throws IOException {
        var data = in.readNBytes(limit + 1);
        if (data.length > limit) {
            throw new IOException("request too large");
        }
        return new String(data, StandardCharsets.UTF_8);
    }

    private static void send(HttpExchange exchange, int status, String type, String body) throws IOException {
        var bytes = body.getBytes(StandardCharsets.UTF_8);
        var headers = exchange.getResponseHeaders();
        headers.set("Content-Type", type);
        headers.set("Cache-Control", "no-store");
        headers.set("X-Content-Type-Options", "nosniff");
        headers.set("X-Frame-Options", "DENY");
        headers.set("Referrer-Policy", "no-referrer");
        exchange.sendResponseHeaders(status, bytes.length);
        exchange.getResponseBody().write(bytes);
    }

    private static String enc(String value) {
        return URLEncoder.encode(value, StandardCharsets.UTF_8);
    }

    private static String html(String value) {
        return value == null ? "" : value.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
                .replace("\"", "&quot;").replace("'", "&#39;");
    }

    /** A JavaScript string literal that cannot close the surrounding script element. */
    private static String js(String value) {
        return Json.write(value == null ? "" : value, false).replace("<", "\\u003c").replace(">", "\\u003e");
    }

    private static String attr(String value) {
        return html(value);
    }
}
