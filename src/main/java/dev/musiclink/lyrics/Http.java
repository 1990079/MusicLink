package dev.musiclink.lyrics;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Minimal HTTP helper shared by the lyric and cover providers.
 */
public final class Http {

    private static final String USER_AGENT =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) MusicLink/1.0 (+Minecraft mod)";
    private static final Pattern CHARSET = Pattern.compile("charset=([\\\\w-]+)", Pattern.CASE_INSENSITIVE);

    private static final HttpClient CLIENT = HttpClient.newBuilder()
            .connectTimeout(Duration.ofMillis(3_000))
            .followRedirects(HttpClient.Redirect.NORMAL)
            .build();

    private Http() {
    }

    public static String get(String url, String referer, int timeoutMs) throws IOException, InterruptedException {
        HttpResponse<byte[]> response = send(url, referer, timeoutMs, "application/json, text/plain, */*");
        return new String(response.body(), charsetOf(response));
    }

    /** Downloads raw bytes, used for album art. */
    public static byte[] getBytes(String url, String referer, int timeoutMs) throws IOException, InterruptedException {
        // Ask for JPEG/PNG only: some hosts answer with WebP, which the game cannot decode.
        HttpResponse<byte[]> response = send(url, referer, timeoutMs, "image/jpeg,image/png");
        return response.body();
    }

    private static HttpResponse<byte[]> send(String url, String referer, int timeoutMs, String accept)
            throws IOException, InterruptedException {
        HttpRequest.Builder builder = HttpRequest.newBuilder(URI.create(url))
                .timeout(Duration.ofMillis(Math.max(1_000, timeoutMs)))
                .header("User-Agent", USER_AGENT)
                .header("Accept", accept)
                .GET();
        if (referer != null && !referer.isEmpty()) {
            builder.header("Referer", referer);
        }
        HttpResponse<byte[]> response = CLIENT.send(builder.build(), HttpResponse.BodyHandlers.ofByteArray());
        if (response.statusCode() / 100 != 2) {
            throw new IOException("HTTP " + response.statusCode());
        }
        return response;
    }

    private static Charset charsetOf(HttpResponse<?> response) {
        String contentType = response.headers().firstValue("content-type").orElse("");
        Matcher matcher = CHARSET.matcher(contentType);
        if (matcher.find()) {
            try {
                return Charset.forName(matcher.group(1).toUpperCase(Locale.ROOT));
            } catch (RuntimeException ignored) {
                // fall through to UTF-8
            }
        }
        return StandardCharsets.UTF_8;
    }
}
