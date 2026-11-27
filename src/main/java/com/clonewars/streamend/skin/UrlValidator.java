package com.clonewars.streamend.skin;

import java.io.IOException;
import java.net.InetAddress;
import java.net.URI;
import java.net.URISyntaxException;
import java.net.UnknownHostException;
import java.util.List;
import java.util.Locale;

/**
 * Guards every outgoing skin request against SSRF: HTTPS only, public hosts only, no credentials,
 * no unusual ports, and the host must not resolve to a loopback/private/link-local address.
 * DNS resolution blocks, so call this off the server thread. (A host could in theory change its DNS
 * answer between this check and the request; redirects are re-validated on every hop.)
 */
public final class UrlValidator {
    private UrlValidator() {}

    /** Returns the validated URI, upgraded from http to https. */
    public static URI validate(String raw) throws IOException {
        if (raw == null || raw.isBlank() || raw.length() > SkinResult.MAX_URL_LENGTH) {
            throw new IOException("invalid URL");
        }
        URI uri;
        try {
            uri = new URI(raw.trim());
        } catch (URISyntaxException e) {
            throw new IOException("malformed URL");
        }
        String scheme = uri.getScheme();
        boolean http = "http".equalsIgnoreCase(scheme);
        if (!http && !"https".equalsIgnoreCase(scheme)) {
            throw new IOException("only http(s) URLs are allowed");
        }
        if (uri.getUserInfo() != null) {
            throw new IOException("credentials in URL are not allowed");
        }
        String host = uri.getHost();
        if (host == null) {
            throw new IOException("URL has no host");
        }
        int port = uri.getPort();
        if (port != -1 && port != (http ? 80 : 443)) {
            throw new IOException("non-standard ports are not allowed");
        }
        host = host.toLowerCase(Locale.ROOT);
        checkHostName(host);

        String path = uri.getRawPath() == null ? "" : uri.getRawPath();
        String query = uri.getRawQuery() == null ? "" : "?" + uri.getRawQuery();
        URI https;
        try {
            https = new URI("https://" + host + path + query);
        } catch (URISyntaxException e) {
            throw new IOException("malformed URL");
        }
        checkResolvedAddresses(host);
        return https;
    }

    public static boolean hostAllowed(URI uri, List<String> allowlist) {
        String host = uri.getHost();
        if (host == null) {
            return false;
        }
        host = host.toLowerCase(Locale.ROOT);
        for (String entry : allowlist) {
            String e = entry.trim().toLowerCase(Locale.ROOT);
            if (!e.isEmpty() && (host.equals(e) || host.endsWith("." + e))) {
                return true;
            }
        }
        return false;
    }

    private static void checkHostName(String host) throws IOException {
        if (host.equals("localhost") || host.endsWith(".localhost") || host.endsWith(".local")
                || host.endsWith(".internal") || host.endsWith(".lan") || host.endsWith(".home.arpa")) {
            throw new IOException("local host names are not allowed");
        }
        if (host.indexOf(':') >= 0 || host.startsWith("[")) {
            throw new IOException("IP literals are not allowed");
        }
        if (host.matches("[0-9.]+") || host.matches("0[xX][0-9a-fA-FxX.]*")) {
            throw new IOException("IP literals are not allowed");
        }
        if (!host.contains(".")) {
            throw new IOException("single-label host names are not allowed");
        }
    }

    private static void checkResolvedAddresses(String host) throws IOException {
        InetAddress[] addresses;
        try {
            addresses = InetAddress.getAllByName(host);
        } catch (UnknownHostException e) {
            throw new IOException("unknown host");
        }
        for (InetAddress a : addresses) {
            if (isRestricted(a)) {
                throw new IOException("host resolves to a restricted address");
            }
        }
    }

    static boolean isRestricted(InetAddress a) {
        if (a.isAnyLocalAddress() || a.isLoopbackAddress() || a.isLinkLocalAddress()
                || a.isSiteLocalAddress() || a.isMulticastAddress()) {
            return true;
        }
        byte[] b = a.getAddress();
        if (b.length == 4) {
            int b0 = b[0] & 0xFF;
            int b1 = b[1] & 0xFF;
            return b0 == 0                                  // 0.0.0.0/8
                    || (b0 == 100 && (b1 & 0xC0) == 64)     // 100.64.0.0/10 carrier-grade NAT
                    || (b0 == 198 && (b1 & 0xFE) == 18)     // 198.18.0.0/15 benchmarking
                    || b0 >= 240;                           // reserved / broadcast
        }
        return b.length == 16 && (b[0] & 0xFE) == 0xFC;     // fc00::/7 unique-local
    }
}
