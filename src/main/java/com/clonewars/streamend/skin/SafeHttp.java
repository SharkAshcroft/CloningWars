package com.clonewars.streamend.skin;

import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.net.http.HttpTimeoutException;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.Set;

/** Small blocking HTTP GET with a size cap, validated redirects and URL checks. Never call on the server thread. */
public final class SafeHttp {
    private static final int MAX_REDIRECTS = 3;
    /** Hosts whose HTTPS support is not guaranteed: if HTTPS fails to connect, one plain-HTTP retry is allowed (public, non-secret images and JSON only). */
    private static final Set<String> PLAIN_HTTP_FALLBACK_HOSTS = Set.of("skinsystem.ely.by", "ely.by");
    private static final HttpClient CLIENT = HttpClient.newBuilder()
            .followRedirects(HttpClient.Redirect.NEVER)
            .connectTimeout(Duration.ofSeconds(8))
            .build();

    public record Response(int status, byte[] body) {}

    private SafeHttp() {}

    public static Response get(String url, long maxBytes, Duration timeout, String accept) throws IOException {
        URI uri = UrlValidator.validate(url);
        for (int hop = 0; hop <= MAX_REDIRECTS; hop++) {
            HttpResponse<InputStream> response;
            try {
                response = send(uri, timeout, accept);
            } catch (IOException e) {
                if (e instanceof HttpTimeoutException || !PLAIN_HTTP_FALLBACK_HOSTS.contains(uri.getHost())) {
                    throw e;
                }
                String query = uri.getRawQuery() == null ? "" : "?" + uri.getRawQuery();
                uri = URI.create("http://" + uri.getHost() + uri.getRawPath() + query);   // host was already address-checked
                response = send(uri, timeout, accept);
            }
            int status = response.statusCode();
            if (status == 301 || status == 302 || status == 303 || status == 307 || status == 308) {
                String location = response.headers().firstValue("Location").orElse(null);
                response.body().close();
                if (location == null) {
                    throw new IOException("redirect without Location");
                }
                uri = UrlValidator.validate(uri.resolve(location).toString());
                continue;
            }
            try (InputStream in = response.body()) {
                byte[] body = in.readNBytes((int) maxBytes + 1);
                if (body.length > maxBytes) {
                    throw new IOException("response too large");
                }
                return new Response(status, body);
            }
        }
        throw new IOException("too many redirects");
    }

    private static HttpResponse<InputStream> send(URI uri, Duration timeout, String accept) throws IOException {
        HttpRequest request = HttpRequest.newBuilder(uri)
                .timeout(timeout)
                .header("User-Agent", "CloneWars/1.0 (Minecraft mod)")
                .header("Accept", accept)
                .GET()
                .build();
        try {
            return CLIENT.send(request, HttpResponse.BodyHandlers.ofInputStream());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IOException("interrupted");
        }
    }
}
