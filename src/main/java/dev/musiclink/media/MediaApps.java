package dev.musiclink.media;

import java.util.Locale;

/**
 * Friendly names and matching for the app ids Windows reports for media sessions.
 *
 * <p>{@code SourceAppUserModelId} is far from uniform: QQ Music reports {@code QQMusic.exe}, a
 * packaged Spotify reports {@code SpotifyAB.SpotifyMusic_zpdnekdrzrea0!Spotify}, browsers report
 * {@code msedge.exe} / {@code chrome.exe}, and some players send a full path. Showing that raw id
 * in the panel or requiring the user to type it in {@code /musiclink source} is not friendly, so
 * everything the mod displays or matches goes through this class.</p>
 */
public final class MediaApps {

    /**
     * Ordered (id fragment, display name) pairs. The lookup is a substring match on the lower-cased
     * id, so it also catches packaged ids and full paths.
     */
    private static final String[][] KNOWN = {
            {"qqmusic", "QQ音乐"},
            {"cloudmusic", "网易云音乐"},
            {"neteasemusic", "网易云音乐"},
            {"netease", "网易云音乐"},
            {"spotify", "Spotify"},
            {"kugou", "酷狗音乐"},
            {"kwmusic", "酷我音乐"},
            {"kuwo", "酷我音乐"},
            {"sodamusic", "汽水音乐"},
            {"soda.music", "汽水音乐"},
            {"lxmusic", "LX Music"},
            {"applemusic", "Apple Music"},
            {"itunes", "iTunes"},
            {"zunemusic", "Media Player"},
            {"musicbee", "MusicBee"},
            {"foobar", "foobar2000"},
            {"aimp", "AIMP"},
            {"potplayer", "PotPlayer"},
            {"winamp", "Winamp"},
            {"wmplayer", "Windows Media Player"},
            {"vlc", "VLC"},
            {"msedge", "Microsoft Edge"},
            {"microsoftedge", "Microsoft Edge"},
            {"chrome", "Google Chrome"},
            {"firefox", "Firefox"},
            {"opera", "Opera"},
            {"brave", "Brave"},
    };

    private MediaApps() {
    }

    /** Human readable player name for a raw session app id. Never returns null. */
    public static String displayName(String appId) {
        if (appId == null) {
            return "";
        }
        String raw = appId.trim();
        if (raw.isEmpty()) {
            return "";
        }
        String lower = raw.toLowerCase(Locale.ROOT);
        for (String[] entry : KNOWN) {
            if (lower.contains(entry[0])) {
                return entry[1];
            }
        }
        return genericName(raw);
    }

    /** Strips paths, ".exe", package hashes and publisher prefixes from an unknown app id. */
    private static String genericName(String raw) {
        boolean packaged = raw.indexOf('!') >= 0;
        String name;
        if (packaged) {
            String[] parts = raw.split("!", 2);
            String packageName = parts[0];
            String tail = parts.length > 1 ? parts[1] : "";
            name = tail.isEmpty() || tail.equalsIgnoreCase("App") ? packageName : tail;
            int underscore = name.indexOf('_');
            if (underscore > 0) {
                name = name.substring(0, underscore);
            }
            if (name.equals(packageName)) {
                int dot = name.lastIndexOf('.');
                if (dot >= 0 && dot + 1 < name.length()) {
                    name = name.substring(dot + 1);
                }
            }
        } else {
            name = raw;
            int slash = Math.max(name.lastIndexOf('\\'), name.lastIndexOf('/'));
            if (slash >= 0) {
                name = name.substring(slash + 1);
            }
        }
        if (name.toLowerCase(Locale.ROOT).endsWith(".exe")) {
            name = name.substring(0, name.length() - 4);
        }
        return name.isEmpty() ? raw : name;
    }

    /**
     * True when {@code query} names the player {@code appId}: exact raw id / executable / display
     * name first, then a case-insensitive substring of the id or the display name, so
     * {@code qq}, {@code QQMusic}, {@code 网易云} or {@code edge} all work in {@code /musiclink source}.
     */
    public static boolean matches(String appId, String query) {
        if (appId == null || query == null) {
            return false;
        }
        String q = query.trim().toLowerCase(Locale.ROOT);
        if (q.isEmpty()) {
            return false;
        }
        String id = appId.toLowerCase(Locale.ROOT);
        String display = displayName(appId).toLowerCase(Locale.ROOT);
        return id.equals(q) || display.equals(q) || id.contains(q) || display.contains(q);
    }

    /** True when the query is an exact match for the id or the friendly name (used first). */
    public static boolean exactMatch(String appId, String query) {
        if (appId == null || query == null) {
            return false;
        }
        String q = query.trim().toLowerCase(Locale.ROOT);
        return !q.isEmpty()
                && (appId.trim().toLowerCase(Locale.ROOT).equals(q)
                || displayName(appId).toLowerCase(Locale.ROOT).equals(q));
    }
}
