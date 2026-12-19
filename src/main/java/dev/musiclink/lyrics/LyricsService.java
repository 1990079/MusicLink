package dev.musiclink.lyrics;

import dev.musiclink.media.MediaSession;
import dev.musiclink.util.Log;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Looks up lyrics for the track that is currently playing, caches them in memory and on disk, and
 * exposes them to the HUD.
 *
 * <p>Work happens on one background thread; the render thread only reads the volatile fields.</p>
 */
public final class LyricsService {

    public enum Status {
        DISABLED, IDLE, LOADING, READY, NOT_FOUND, ERROR
    }

    private static final LyricsService INSTANCE = new LyricsService();

    public static LyricsService get() {
        return INSTANCE;
    }

    private final ExecutorService worker = Executors.newSingleThreadExecutor(runnable -> {
        Thread thread = new Thread(runnable, "musiclink-lyrics");
        thread.setDaemon(true);
        return thread;
    });

    private final Map<String, Lyrics> memory = new ConcurrentHashMap<>();
    private final Set<String> misses = ConcurrentHashMap.newKeySet();

    private volatile Lyrics lyrics = Lyrics.EMPTY;
    private volatile Status status = Status.IDLE;
    private volatile String detail = "";
    private volatile String currentKey = "";

    private volatile boolean enabled = true;
    private volatile String provider = "auto";
    private volatile int timeoutMs = 4_000;
    private volatile int offsetMs = 0;
    private volatile Path cacheDir;

    private LyricsService() {
    }

    public void init(Path cacheDir, boolean enabled, String provider, int timeoutMs, int offsetMs) {
        this.cacheDir = cacheDir;
        this.enabled = enabled;
        this.provider = provider == null ? "auto" : provider.toLowerCase(Locale.ROOT);
        this.timeoutMs = Math.max(1_000, Math.min(15_000, timeoutMs));
        this.offsetMs = offsetMs;
        if (cacheDir != null) {
            try {
                Files.createDirectories(cacheDir);
            } catch (IOException e) {
                Log.warn("无法创建歌词缓存目录 {}: {}", cacheDir, e.toString());
            }
        }
    }

    /** Turns the lyric lookup on/off at runtime; re-enabling re-resolves the current track. */
    public void setEnabled(boolean enabled) {
        this.enabled = enabled;
        this.currentKey = "";
        this.lyrics = Lyrics.EMPTY;
        this.detail = "";
        this.status = enabled ? Status.IDLE : Status.DISABLED;
    }

    public boolean enabled() {
        return this.enabled;
    }

    public void update(MediaSession session) {
        if (!this.enabled) {
            if (this.status != Status.DISABLED) {
                this.status = Status.DISABLED;
                this.lyrics = Lyrics.EMPTY;
                this.currentKey = "";
            }
            return;
        }
        if (session == null) {
            if (!this.currentKey.isEmpty()) {
                this.currentKey = "";
                this.lyrics = Lyrics.EMPTY;
                this.status = Status.IDLE;
                this.detail = "";
            }
            return;
        }

        String key = keyOf(session);
        if (key.equals(this.currentKey)) {
            return;
        }
        this.currentKey = key;
        this.lyrics = Lyrics.EMPTY;
        this.detail = "";

        Lyrics cached = this.memory.get(key);
        if (cached != null) {
            apply(cached, "cache");
            return;
        }
        if (this.misses.contains(key)) {
            this.status = Status.NOT_FOUND;
            return;
        }

        Lyrics fromDisk = readCache(key);
        if (fromDisk != null) {
            this.memory.put(key, fromDisk);
            apply(fromDisk, "cache");
            return;
        }

        this.status = Status.LOADING;
        String title = session.displayTitle();
        String artist = session.displayArtist();
        double duration = session.duration();
        this.worker.execute(() -> load(key, title, artist, duration));
    }

    private void load(String key, String title, String artist, double duration) {
        try {
            Lyrics result = null;
            String usedProvider = "";
            for (LyricsProvider candidate : providers()) {
                try {
                    Lyrics found = candidate.fetch(title, artist, duration);
                    if (found != null && (!found.isEmpty() || found.instrumental())) {
                        result = found;
                        usedProvider = candidate.id();
                        break;
                    }
                } catch (Exception e) {
                    Log.warn("歌词源 {} 查询失败: {}", candidate.id(), e.toString());
                }
            }

            if (!key.equals(this.currentKey)) {
                return; // the player moved on while we were fetching
            }
            if (result == null || result.isEmpty() && !result.instrumental()) {
                this.status = Status.NOT_FOUND;
                this.misses.add(key);
                return;
            }

            this.memory.put(key, result);
            writeCache(key, result);
            apply(result, usedProvider);
        } catch (Exception e) {
            if (key.equals(this.currentKey)) {
                this.status = Status.ERROR;
                this.detail = e.getMessage() == null ? e.toString() : e.getMessage();
                Log.warn("歌词获取失败: {}", e.toString());
            }
        }
    }

    private void apply(Lyrics value, String source) {
        if (value == null) {
            return;
        }
        if (value.isEmpty() && !value.instrumental()) {
            this.status = Status.NOT_FOUND;
            return;
        }
        this.lyrics = value;
        this.status = Status.READY;
        this.detail = value.source().isEmpty() ? source : value.source();
    }

    private List<LyricsProvider> providers() {
        List<LyricsProvider> list = new ArrayList<>(2);
        switch (this.provider) {
            case "qq" -> list.add(new QqMusicProvider(this.timeoutMs));
            case "netease", "163" -> list.add(new NeteaseProvider(this.timeoutMs));
            case "off", "none", "disabled" -> {
                // nothing
            }
            default -> {
                list.add(new QqMusicProvider(this.timeoutMs));
                list.add(new NeteaseProvider(this.timeoutMs));
            }
        }
        return list;
    }

    public Lyrics lyrics() {
        return this.lyrics;
    }

    public Status status() {
        return this.status;
    }

    public String detail() {
        return this.detail;
    }

    /** Playback position used for lyric timing, including the user configured offset. */
    public long positionMs(double seconds) {
        return Math.round(seconds * 1000) + this.offsetMs;
    }

    public void close() {
        this.worker.shutdownNow();
    }

    private static String keyOf(MediaSession session) {
        return TrackMatch.normalize(session.displayTitle()) + "|"
                + TrackMatch.normalize(session.displayArtist()) + "|"
                + Math.round(session.duration());
    }

    private Lyrics readCache(String key) {
        Path dir = this.cacheDir;
        if (dir == null) {
            return null;
        }
        Path file = dir.resolve(hash(key) + ".lrc");
        if (!Files.isRegularFile(file)) {
            return null;
        }
        try {
            Lyrics parsed = LrcParser.parse(Files.readString(file, StandardCharsets.UTF_8), "cache");
            return parsed.isEmpty() && !parsed.instrumental() ? null : parsed;
        } catch (IOException e) {
            return null;
        }
    }

    private void writeCache(String key, Lyrics value) {
        Path dir = this.cacheDir;
        if (dir == null || value.isEmpty()) {
            return;
        }
        try {
            StringBuilder builder = new StringBuilder(value.lines().size() * 32);
            for (LyricLine line : value.lines()) {
                long millis = line.timeMs();
                builder.append(String.format(Locale.ROOT, "[%02d:%02d.%03d]%s%n",
                        millis / 60_000, (millis % 60_000) / 1_000, millis % 1_000, line.text()));
            }
            Files.writeString(dir.resolve(hash(key) + ".lrc"), builder.toString(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            Log.warn("无法缓存歌词: {}", e.toString());
        }
    }

    private static String hash(String key) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-1");
            return HexFormat.of().formatHex(digest.digest(key.getBytes(StandardCharsets.UTF_8)));
        } catch (Exception e) {
            return Integer.toHexString(key.hashCode());
        }
    }
}
