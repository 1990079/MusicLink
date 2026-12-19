package dev.musiclink.cover;

import dev.musiclink.media.MediaSession;
import dev.musiclink.util.Log;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Resolves the album art of the current track.
 *
 * <p>Two sources, in this order:
 * <ol>
 *   <li>the Windows media session thumbnail, which the PowerShell bridge drops next to
 *       {@code state.json} as {@code cover.img} + {@code cover.key};</li>
 *   <li>an online lookup (QQ Music, then NetEase) for players that expose no artwork.</li>
 * </ol>
 * The result is kept in memory and cached on disk, so a track only hits the network once.
 */
public final class CoverService {

    public enum Status {
        DISABLED, IDLE, LOADING, READY, NOT_FOUND, ERROR
    }

    private static final CoverService INSTANCE = new CoverService();

    private final ExecutorService worker = Executors.newSingleThreadExecutor(task -> {
        Thread thread = new Thread(task, "musiclink-cover");
        thread.setDaemon(true);
        return thread;
    });
    private final Map<String, byte[]> memory = new LinkedHashMap<>(8, 0.75f, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<String, byte[]> eldest) {
            return size() > 6;
        }
    };
    private final Set<String> misses = ConcurrentHashMap.newKeySet();

    private volatile boolean enabled = true;
    private volatile boolean online = true;
    private volatile int timeoutMs = 4_000;
    private volatile String provider = "auto";
    private Path cacheDir;
    private Path bridgeDir;

    private String currentKey = "";
    private volatile Status status = Status.IDLE;
    private volatile String detail = "";
    private volatile byte[] image;
    private volatile long version;

    private CoverService() {
    }

    public static CoverService get() {
        return INSTANCE;
    }

    public void init(Path cacheDir, Path bridgeDir, boolean enabled, boolean online,
                     String provider, int timeoutMs) {
        this.cacheDir = cacheDir;
        this.bridgeDir = bridgeDir;
        this.enabled = enabled;
        this.online = online;
        this.provider = provider == null ? "auto" : provider.toLowerCase(Locale.ROOT);
        this.timeoutMs = Math.max(1_000, Math.min(15_000, timeoutMs));
        if (cacheDir != null) {
            try {
                Files.createDirectories(cacheDir);
            } catch (IOException e) {
                Log.warn("无法创建封面缓存目录 {}: {}", cacheDir, e.toString());
            }
        }
    }

    public boolean enabled() {
        return this.enabled;
    }

    public void setEnabled(boolean enabled) {
        this.enabled = enabled;
        this.currentKey = "";
        this.image = null;
        this.status = enabled ? Status.IDLE : Status.DISABLED;
        this.version++;
    }

    public byte[] image() {
        return this.image;
    }

    public long version() {
        return this.version;
    }

    public Status status() {
        return this.status;
    }

    public String detail() {
        return this.detail;
    }

    public String key() {
        return this.currentKey;
    }

    public void update(MediaSession session) {
        if (!this.enabled) {
            if (this.status != Status.DISABLED) {
                this.status = Status.DISABLED;
                this.image = null;
                this.currentKey = "";
                this.version++;
            }
            return;
        }
        if (session == null) {
            if (!this.currentKey.isEmpty()) {
                this.currentKey = "";
                this.image = null;
                this.status = Status.IDLE;
                this.detail = "";
                this.version++;
            }
            return;
        }

        String key = keyOf(session);
        if (key.equals(this.currentKey)) {
            return;
        }
        this.currentKey = key;
        this.image = null;
        this.detail = "";
        this.version++;

        byte[] cached;
        synchronized (this.memory) {
            cached = this.memory.get(key);
        }
        if (cached != null) {
            apply(cached, "cache");
            return;
        }
        if (this.misses.contains(key)) {
            this.status = Status.NOT_FOUND;
            return;
        }

        byte[] fromDisk = readCache(key);
        if (fromDisk != null) {
            synchronized (this.memory) {
                this.memory.put(key, fromDisk);
            }
            apply(fromDisk, "cache");
            return;
        }

        this.status = Status.LOADING;
        String title = session.displayTitle();
        String artist = session.displayArtist();
        double duration = session.duration();
        this.worker.execute(() -> load(key, title, artist, duration));
    }

    /** Track identity, shared with the bridge's {@code cover.key} file. */
    public static String keyOf(MediaSession session) {
        return String.join("|", session.app(), session.title(), session.artist(), session.album());
    }

    private void load(String key, String title, String artist, double duration) {
        try {
            byte[] bytes = readBridgeCover(key);
            String source = "smtc";
            if (bytes == null && this.online) {
                bytes = CoverArt.fetch(title, artist, duration, this.timeoutMs, this.provider);
                source = "online";
            }
            if (!key.equals(this.currentKey)) {
                return;
            }
            if (bytes == null || bytes.length < 512) {
                this.status = Status.NOT_FOUND;
                this.misses.add(key);
                return;
            }
            synchronized (this.memory) {
                this.memory.put(key, bytes);
            }
            writeCache(key, bytes);
            apply(bytes, source);
        } catch (Exception e) {
            if (key.equals(this.currentKey)) {
                this.status = Status.ERROR;
                this.detail = e.getMessage() == null ? e.toString() : e.getMessage();
                Log.warn("封面获取失败: {}", e.toString());
            }
        }
    }

    /** Waits briefly for the bridge to publish art for this exact track identity. */
    private byte[] readBridgeCover(String key) {
        if (this.bridgeDir == null) {
            return null;
        }
        Path keyFile = this.bridgeDir.resolve("cover.key");
        Path imageFile = this.bridgeDir.resolve("cover.img");
        long deadline = System.currentTimeMillis() + 2_500;
        do {
            try {
                if (Files.exists(keyFile) && Files.exists(imageFile)) {
                    String identity = Files.readString(keyFile).trim();
                    if (identity.equals(key)) {
                        byte[] bytes = Files.readAllBytes(imageFile);
                        if (bytes.length > 512) {
                            return bytes;
                        }
                    }
                }
            } catch (IOException e) {
                Log.warn("无法读取封面桥文件: {}", e.toString());
                return null;
            }
            try {
                Thread.sleep(250);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return null;
            }
        } while (System.currentTimeMillis() < deadline && key.equals(this.currentKey));
        return null;
    }

    private void apply(byte[] bytes, String source) {
        this.image = bytes;
        this.status = Status.READY;
        this.detail = source;
        this.version++;
    }

    private byte[] readCache(String key) {
        Path file = cacheFile(key);
        if (file == null || !Files.exists(file)) {
            return null;
        }
        try {
            byte[] bytes = Files.readAllBytes(file);
            return bytes.length > 512 ? bytes : null;
        } catch (IOException e) {
            return null;
        }
    }

    private void writeCache(String key, byte[] bytes) {
        Path file = cacheFile(key);
        if (file == null) {
            return;
        }
        try {
            Path tmp = file.resolveSibling(file.getFileName() + ".tmp");
            Files.write(tmp, bytes);
            Files.move(tmp, file, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException e) {
            Log.warn("无法写入封面缓存: {}", e.toString());
        }
    }

    private Path cacheFile(String key) {
        if (this.cacheDir == null) {
            return null;
        }
        return this.cacheDir.resolve(sha1(key) + ".img");
    }

    private static String sha1(String text) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-1");
            byte[] hash = digest.digest(text.getBytes(java.nio.charset.StandardCharsets.UTF_8));
            StringBuilder builder = new StringBuilder(hash.length * 2);
            for (byte value : hash) {
                builder.append(String.format("%02x", value));
            }
            return builder.toString();
        } catch (Exception e) {
            return Integer.toHexString(text.hashCode());
        }
    }

    public void close() {
        this.worker.shutdownNow();
    }
}
