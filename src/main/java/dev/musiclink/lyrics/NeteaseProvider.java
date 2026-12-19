package dev.musiclink.lyrics;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;

/**
 * Lyrics from NetEase Cloud Music's public web endpoints. Used as the fallback when QQ Music has no
 * match (foreign tracks, for example).
 */
public final class NeteaseProvider implements LyricsProvider {

    private static final String REFERER = "https://music.163.com/";
    private static final int MIN_SCORE = 55;

    private final int timeoutMs;

    public NeteaseProvider(int timeoutMs) {
        this.timeoutMs = timeoutMs;
    }

    @Override
    public String id() {
        return "netease";
    }

    @Override
    public Lyrics fetch(String title, String artist, double durationSeconds) throws Exception {
        String query = URLEncoder.encode((title + " " + artist).trim(), StandardCharsets.UTF_8);
        String searchUrl = "https://music.163.com/api/search/get/web?csrf_token=&s=" + query
                + "&type=1&offset=0&total=true&limit=8";
        JsonObject search = JsonParser.parseString(Http.get(searchUrl, REFERER, this.timeoutMs)).getAsJsonObject();
        if (!search.has("result") || search.get("result").isJsonNull()) {
            return null;
        }
        JsonArray songs = search.getAsJsonObject("result").getAsJsonArray("songs");
        if (songs == null) {
            return null;
        }

        long bestId = -1;
        int bestScore = MIN_SCORE;
        for (JsonElement element : songs) {
            if (!element.isJsonObject()) {
                continue;
            }
            JsonObject song = element.getAsJsonObject();
            String name = string(song, "name");
            String singers = artists(song);
            double duration = song.has("duration") ? song.get("duration").getAsDouble() / 1000.0 : 0;
            long id = song.has("id") ? song.get("id").getAsLong() : -1;
            if (id < 0) {
                continue;
            }
            int score = TrackMatch.score(title, artist, durationSeconds, name, singers, duration);
            if (score > bestScore) {
                bestScore = score;
                bestId = id;
            }
        }
        if (bestId < 0) {
            return null;
        }

        String lyricUrl = "https://music.163.com/api/song/lyric?id=" + bestId + "&lv=-1&kv=-1&tv=-1";
        JsonObject lyricResponse = JsonParser.parseString(Http.get(lyricUrl, REFERER, this.timeoutMs)).getAsJsonObject();
        if (lyricResponse.has("nolyric") && lyricResponse.get("nolyric").getAsBoolean()) {
            return new Lyrics(java.util.List.of(), id(), true);
        }
        if (!lyricResponse.has("lrc") || lyricResponse.get("lrc").isJsonNull()) {
            return null;
        }
        String lrc = string(lyricResponse.getAsJsonObject("lrc"), "lyric");
        if (lrc.isEmpty()) {
            return null;
        }
        Lyrics lyrics = LrcParser.parse(lrc, id());
        return lyrics.isEmpty() ? null : lyrics;
    }

    private static String artists(JsonObject song) {
        if (!song.has("artists") || !song.get("artists").isJsonArray()) {
            return "";
        }
        StringBuilder builder = new StringBuilder();
        for (JsonElement artist : song.getAsJsonArray("artists")) {
            if (!artist.isJsonObject()) {
                continue;
            }
            String name = string(artist.getAsJsonObject(), "name");
            if (!name.isEmpty()) {
                if (builder.length() > 0) {
                    builder.append('/');
                }
                builder.append(name);
            }
        }
        return builder.toString();
    }

    private static String string(JsonObject object, String key) {
        JsonElement element = object.get(key);
        return element == null || element.isJsonNull() ? "" : element.getAsString();
    }
}
