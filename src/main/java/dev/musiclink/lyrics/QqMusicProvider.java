package dev.musiclink.lyrics;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.Base64;

/**
 * Lyrics from QQ Music's public web endpoints: search by "title artist", then download the LRC.
 */
public final class QqMusicProvider implements LyricsProvider {

    private static final String REFERER = "https://y.qq.com/";
    private static final int MIN_SCORE = 55;

    private final int timeoutMs;

    public QqMusicProvider(int timeoutMs) {
        this.timeoutMs = timeoutMs;
    }

    @Override
    public String id() {
        return "qq";
    }

    @Override
    public Lyrics fetch(String title, String artist, double durationSeconds) throws Exception {
        String query = URLEncoder.encode((title + " " + artist).trim(), StandardCharsets.UTF_8);
        String searchUrl = "https://c.y.qq.com/soso/fcgi-bin/client_search_cp?p=1&n=8&w=" + query + "&format=json";
        JsonObject search = JsonParser.parseString(Http.get(searchUrl, REFERER, this.timeoutMs)).getAsJsonObject();

        JsonObject songList = search.getAsJsonObject("data");
        if (songList == null || !songList.has("song")) {
            return null;
        }
        JsonArray songs = songList.getAsJsonObject("song").getAsJsonArray("list");
        if (songs == null) {
            return null;
        }

        String bestMid = null;
        int bestScore = MIN_SCORE;
        for (JsonElement element : songs) {
            if (!element.isJsonObject()) {
                continue;
            }
            JsonObject song = element.getAsJsonObject();
            String name = string(song, "songname");
            String singers = singers(song);
            double duration = song.has("interval") ? song.get("interval").getAsDouble() : 0;
            String mid = string(song, "songmid");
            if (mid.isEmpty()) {
                continue;
            }
            int score = TrackMatch.score(title, artist, durationSeconds, name, singers, duration);
            if (score > bestScore) {
                bestScore = score;
                bestMid = mid;
            }
        }
        if (bestMid == null) {
            return null;
        }

        String lyricUrl = "https://c.y.qq.com/lyric/fcgi-bin/fcg_query_lyric_new.fcg?songmid=" + bestMid
                + "&format=json&nobase64=0&g_tk=5381";
        JsonObject lyricResponse = JsonParser.parseString(Http.get(lyricUrl, REFERER, this.timeoutMs)).getAsJsonObject();
        if (lyricResponse.has("code") && lyricResponse.get("code").getAsInt() != 0) {
            return null;
        }
        String encoded = string(lyricResponse, "lyric");
        if (encoded.isEmpty()) {
            return null;
        }
        String lrc = new String(Base64.getDecoder().decode(encoded), StandardCharsets.UTF_8);
        Lyrics lyrics = LrcParser.parse(lrc, id());
        return lyrics.isEmpty() ? null : lyrics;
    }

    private static String singers(JsonObject song) {
        if (!song.has("singer") || !song.get("singer").isJsonArray()) {
            return "";
        }
        StringBuilder builder = new StringBuilder();
        for (JsonElement singer : song.getAsJsonArray("singer")) {
            if (!singer.isJsonObject()) {
                continue;
            }
            String name = string(singer.getAsJsonObject(), "name");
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
