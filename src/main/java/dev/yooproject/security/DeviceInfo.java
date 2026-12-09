package dev.yooproject.security;

import java.net.Inet4Address;
import java.net.Inet6Address;
import java.net.InetAddress;
import java.net.NetworkInterface;
import java.net.SocketException;
import java.net.URI;
import java.net.UnknownHostException;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.logging.Logger;
import java.util.regex.Pattern;

/**
 * Where a sign-in happens: computer name, operating system and IP addresses.
 *
 * <p>Local addresses are read from the network interfaces and need no network access. The public address
 * is optional: one HTTPS request to Cloudflare's {@code /cdn-cgi/trace}, which answers with the caller's IP.</p>
 */
public record DeviceInfo(String host, String os, List<String> localIps, String publicIp) {

    private static final Logger LOG = Logger.getLogger(DeviceInfo.class.getName());
    private static final URI TRACE = URI.create("https://www.cloudflare.com/cdn-cgi/trace");
    private static final Pattern IP = Pattern.compile("[0-9A-Fa-f:.]{2,45}");
    private static final int MAX_ADDRESSES = 8;

    public DeviceInfo {
        host = host == null ? "" : host;
        os = os == null ? "" : os;
        localIps = localIps == null ? List.of() : List.copyOf(localIps);
        publicIp = publicIp == null ? "" : publicIp;
    }

    public static DeviceInfo detect(boolean lookupPublic) {
        return new DeviceInfo(hostName(), osName(), localAddresses(), lookupPublic ? publicAddress() : "");
    }

    public String localIpText() {
        return String.join(", ", localIps);
    }

    /** All addresses for display, public first. */
    public String describeIps() {
        var all = new ArrayList<String>();
        if (!publicIp.isEmpty()) {
            all.add(publicIp);
        }
        all.addAll(localIps);
        return String.join(", ", all);
    }

    /**
     * True when this device is on a network the stored sign-in was used from: any local address in common,
     * or the same public address when both sides know it.
     */
    public boolean sameNetwork(String storedLocalIps, String storedPublicIp) {
        if (!publicIp.isEmpty() && publicIp.equals(storedPublicIp)) {
            return true;
        }
        var stored = split(storedLocalIps);
        for (var ip : localIps) {
            if (stored.contains(ip)) {
                return true;
            }
        }
        return stored.isEmpty() && localIps.isEmpty() && (storedPublicIp == null || storedPublicIp.isEmpty());
    }

    /** Merges the addresses of this device into the stored list, newest first, so roaming within one network keeps working. */
    public String mergedLocalIps(String stored) {
        var merged = new LinkedHashSet<>(localIps);
        merged.addAll(split(stored));
        return String.join(", ", merged.stream().limit(MAX_ADDRESSES).toList());
    }

    public static Set<String> split(String text) {
        var result = new LinkedHashSet<String>();
        if (text != null) {
            for (var part : text.split("[,;\\s]+")) {
                if (!part.isBlank()) {
                    result.add(part.strip());
                }
            }
        }
        return result;
    }

    private static String hostName() {
        var env = System.getenv("COMPUTERNAME");
        if (env == null || env.isBlank()) {
            env = System.getenv("HOSTNAME");
        }
        if (env != null && !env.isBlank()) {
            return env.strip();
        }
        try {
            return InetAddress.getLocalHost().getHostName();
        } catch (UnknownHostException | SecurityException e) {
            return "";
        }
    }

    private static String osName() {
        return (System.getProperty("os.name", "") + " " + System.getProperty("os.version", "")).strip();
    }

    static List<String> localAddresses() {
        var found = new ArrayList<InetAddress>();
        try {
            var interfaces = NetworkInterface.networkInterfaces().toList();
            for (var nic : interfaces) {
                try {
                    if (!nic.isUp() || nic.isLoopback() || nic.isVirtual() || nic.isPointToPoint()) {
                        continue;
                    }
                } catch (SocketException e) {
                    continue;
                }
                nic.inetAddresses()
                        .filter(a -> !a.isLoopbackAddress() && !a.isLinkLocalAddress() && !a.isMulticastAddress()
                                && !a.isAnyLocalAddress())
                        .forEach(found::add);
            }
        } catch (SocketException | RuntimeException e) {
            LOG.fine(() -> "Network interfaces unreadable: " + e.getMessage());
        }
        return found.stream()
                .sorted(Comparator.comparingInt((InetAddress a) -> a instanceof Inet4Address ? 0 : 1))
                .map(DeviceInfo::text)
                .distinct()
                .limit(MAX_ADDRESSES)
                .toList();
    }

    private static String text(InetAddress address) {
        var value = address.getHostAddress();
        int scope = value.indexOf('%');
        if (address instanceof Inet6Address && scope > 0) {
            value = value.substring(0, scope);
        }
        return value.toLowerCase(Locale.ROOT);
    }

    static String publicAddress() {
        try {
            var client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(3))
                    .followRedirects(HttpClient.Redirect.NEVER).build();
            var request = HttpRequest.newBuilder(TRACE).timeout(Duration.ofSeconds(4))
                    .header("User-Agent", "Stundenzettel").GET().build();
            var response = client.send(request, HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() != 200) {
                return "";
            }
            return parseTrace(response.body());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return "";
        } catch (Exception e) {
            LOG.fine(() -> "Public IP lookup failed: " + e.getMessage());
            return "";
        }
    }

    static String parseTrace(String body) {
        if (body == null || body.length() > 8192) {
            return "";
        }
        for (var line : body.split("\n")) {
            if (line.startsWith("ip=")) {
                var value = line.substring(3).strip();
                return IP.matcher(value).matches() ? value.toLowerCase(Locale.ROOT) : "";
            }
        }
        return "";
    }

    /** For tests. */
    public static String parseTraceForTest(String body) {
        return parseTrace(body);
    }

    public static boolean anyOverlap(Collection<String> a, Collection<String> b) {
        for (var x : a) {
            if (b.contains(x)) {
                return true;
            }
        }
        return false;
    }
}
