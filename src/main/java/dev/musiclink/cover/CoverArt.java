package dev.musiclink.cover;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.musiclink.lyrics.Http;
import dev.musiclink.lyrics.TrackMatch;
import dev.musiclink.util.Log;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;

/**
 * Album art fallback for players that expose no thumbnail through Windows media controls
 * (browsers, foobar2000, ...). Reuses the same public search endpoints as the lyric providers.
 */
public final class CoverArt {

    private static final String QQ_REFERER = "https://y.qq.com/";
    private static final String NETEASE_REFERER = "https://music.163.com/";
    private static final int MIN_SCORE = 55;

    private CoverArt() {
    }

    /** Returns JPEG/PNG bytes, or {@code null} when nothing matched. */
    public static byte[] fetch(String title, String artist, double durationSeconds, int timeoutMs, String provider) {
        boolean qq = !"netease".equals(provider) && !"163".equals(provider);
        boolean netease = !"qq".equals(provider);
        if (qq) {
            try {
                byte[] bytes = fromQq(title, artist, durationSeconds, timeoutMs);
                if (bytes != null) {
                    return bytes;
                }
            } catch (Exception e) {
                Log.warn("QQ 封面查询失败: {}", e.toString());
            }
        }
        if (netease) {
            try {
                return fromNetease(title, artist, durationSeconds, timeoutMs);
            } catch (Exception e) {
                Log.warn("网易云封面查询失败: {}", e.toString());
            }
        }
        return null;
    }

    private static byte[] fromQq(String title, String artist, double durationSeconds, int timeoutMs) throws Exception {
        String query = URLEncoder.encode((title + " " + artist).trim(), StandardCharsets.UTF_8);
        String url = "https://c.y.qq.com/soso/fcgi-bin/client_search_cp?p=1&n=8&w=" + query + "&format=json";
        JsonObject root = JsonParser.parseString(Http.get(url, QQ_REFERER, timeoutMs)).getAsJsonObject();
        JsonObject data = root.getAsJsonObject("data");
        if (data == null || !data.has("song")) {
            return null;
        }
        JsonArray songs = data.getAsJsonObject("song").getAsJsonArray("list");
        if (songs == null) {
            return null;
        }

        String bestAlbum = null;
        int bestScore = MIN_SCORE;
        for (JsonElement element : songs) {
            if (!element.isJsonObject()) {
                continue;
            }
            JsonObject song = element.getAsJsonObject();
            String albumMid = string(song, "albummid");
            if (albumMid.isEmpty()) {
                continue;
            }
            double duration = song.has("interval") ? song.get("interval").getAsDouble() : 0;
            int score = TrackMatch.score(title, artist, durationSeconds,
                    string(song, "songname"), singers(song), duration);
            if (score > bestScore) {
                bestScore = score;
                bestAlbum = albumMid;
            }
        }
        if (bestAlbum == null) {
            return null;
        }
        String artUrl = "https://y.gtimg.cn/music/photo_new/T002R300x300M000" + bestAlbum + ".jpg";
        return download(artUrl, QQ_REFERER, timeoutMs);
    }

    private static byte[] fromNetease(String title, String artist, double durationSeconds, int timeoutMs)
            throws Exception {
        String query = URLEncoder.encode((title + " " + artist).trim(), StandardCharsets.UTF_8);
        String url = "https://music.163.com/api/search/get/web?s=" + query + "&type=1&offset=0&total=true&limit=8";
        JsonObject root = JsonParser.parseString(Http.get(url, NETEASE_REFERER, timeoutMs)).getAsJsonObject();
        JsonObject result = root.getAsJsonObject("result");
        if (result == null || !result.has("songs")) {
            return null;
        }
        JsonArray songs = result.getAsJsonArray("songs");
        if (songs == null) {
            return null;
        }

        String bestUrl = null;
        int bestScore = MIN_SCORE;
        for (JsonElement element : songs) {
            if (!element.isJsonObject()) {
                continue;
            }
            JsonObject song = element.getAsJsonObject();
            String artUrl = "";
            if (song.has("al") && song.get("al").isJsonObject()) {
                artUrl = string(song.getAsJsonObject("al"), "picUrl");
            } else if (song.has("album") && song.get("album").isJsonObject()) {
                artUrl = string(song.getAsJsonObject("album"), "picUrl");
            }
            if (artUrl.isEmpty()) {
                continue;
            }
            double duration = song.has("duration") ? song.get("duration").getAsDouble() / 1000.0 : 0;
            int score = TrackMatch.score(title, artist, durationSeconds,
                    string(song, "name"), neteaseArtists(song), duration);
            if (score > bestScore) {
                bestScore = score;
                bestUrl = artUrl;
            }
        }
        if (bestUrl == null) {
            return null;
        }
        String withSize = bestUrl.contains("?") ? bestUrl + "&param=300y300" : bestUrl + "?param=300y300";
        return download(withSize, NETEASE_REFERER, timeoutMs);
    }

    private static byte[] download(String url, String referer, int timeoutMs) throws Exception {
        byte[] bytes = Http.getBytes(url, referer, timeoutMs);
        return looksLikeImage(bytes) ? bytes : null;
    }

    private static boolean looksLikeImage(byte[] bytes) {
        if (bytes == null || bytes.length < 512) {
            return false;
        }
        boolean jpeg = (bytes[0] & 0xFF) == 0xFF && (bytes[1] & 0xFF) == 0xD8;
        boolean png = (bytes[0] & 0xFF) == 0x89 && bytes[1] == 'P' && bytes[2] == 'N' && bytes[3] == 'G';
        return jpeg || png;
    }

    private static String singers(JsonObject song) {
        if (!song.has("singer") || !song.get("singer").isJsonArray()) {
            return "";
        }
        StringBuilder builder = new StringBuilder();
        for (JsonElement element : song.getAsJsonArray("singer")) {
            if (!element.isJsonObject()) {
                continue;
            }
            if (builder.length() > 0) {
                builder.append('/');
            }
            builder.append(string(element.getAsJsonObject(), "name"));
        }
        return builder.toString();
    }

    private static String neteaseArtists(JsonObject song) {
        if (!song.has("artists") || !song.get("artists").isJsonArray()) {
            return "";
        }
        StringBuilder builder = new StringBuilder();
        for (JsonElement element : song.getAsJsonArray("artists")) {
            if (!element.isJsonObject()) {
                continue;
            }
            if (builder.length() > 0) {
                builder.append('/');
            }
            builder.append(string(element.getAsJsonObject(), "name"));
        }
        return builder.toString();
    }

    private static String string(JsonObject object, String key) {
        if (object == null || !object.has(key) || object.get(key).isJsonNull()) {
            return "";
        }
        try {
            return object.get(key).getAsString().trim();
        } catch (RuntimeException e) {
            return "";
        }
    }
}
