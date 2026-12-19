package dev.musiclink.config;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import dev.musiclink.util.Log;
import net.fabricmc.loader.api.FabricLoader;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * {@code config/musiclink.json}. Missing or broken files fall back to the defaults below.
 */
public final class MusicLinkConfig {

    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();

    public Hud hud = new Hud();
    public Panel panel = new Panel();
    public Media media = new Media();
    public Lyrics lyrics = new Lyrics();
    public Cover cover = new Cover();

    public static final class Hud {
        /** Draw the now-playing widget. */
        public boolean enabled = true;
        /** AUTO, TOP_LEFT, TOP_RIGHT, BOTTOM_LEFT, BOTTOM_RIGHT or ABOVE_HOTBAR. */
        public String corner = "AUTO";
        /** Move the card out of the way of the hotbar / effect icons / chat. */
        public boolean avoidOverlap = true;
        /** Extra vertical nudge in GUI pixels: negative moves up, positive moves down. */
        public int offsetY = 0;
        /** Background opacity, 0.25 - 1.0. */
        public double opacity = 0.72;
        public int margin = 6;
    }

    public static final class Media {
        /** Pinned application, empty = follow whatever is playing. */
        public String targetApp = "";
        /** How often the PowerShell bridge refreshes its snapshot. */
        public int pollIntervalMs = 300;
        /** Percent the volume changes per "volume up/down" click (1 = one percent). */
        public int volumeStep = 1;
    }

    public static final class Panel {
        /** Background opacity of the music panel, 0.15 - 1.0. */
        public double opacity = 0.55;
    }

    public static final class Lyrics {
        /** Look lyrics up online and show the karaoke line in the HUD. */
        public boolean enabled = true;
        /** auto (QQ Music, then NetEase), qq, netease, or off. */
        public String provider = "auto";
        /** Positive values make lyrics appear later, negative earlier. */
        public int offsetMs = 0;
        /** Per-request timeout for the lyric lookup. */
        public int timeoutMs = 4000;
    }

    public static final class Cover {
        /** Show the album cover in the music panel. */
        public boolean enabled = true;
        /** Fall back to an online search when the player does not publish artwork. */
        public boolean online = true;
        /** auto (QQ Music, then NetEase), qq, netease, or off. */
        public String provider = "auto";
        /** Per-request timeout for the cover lookup. */
        public int timeoutMs = 4000;
    }

    private static MusicLinkConfig instance;
    private static Path configPath;

    public static synchronized MusicLinkConfig get() {
        if (instance == null) {
            load();
        }
        return instance;
    }

    private static void load() {
        configPath = FabricLoader.getInstance().getConfigDir().resolve("musiclink.json");
        MusicLinkConfig loaded = null;
        // Settings written by the pre-rename build still live in melodylink.json; pick them up once
        // and save them under the new name below.
        Path legacy = configPath.resolveSibling("melodylink.json");
        Path source = Files.exists(configPath) ? configPath : (Files.exists(legacy) ? legacy : null);
        if (source != null) {
            try {
                loaded = GSON.fromJson(Files.readString(source, StandardCharsets.UTF_8), MusicLinkConfig.class);
            } catch (Exception e) {
                Log.warn("无法读取 config/musiclink.json，使用默认配置: {}", e.toString());
            }
        }
        if (loaded == null) {
            loaded = new MusicLinkConfig();
        }
        if (loaded.hud == null) {
            loaded.hud = new Hud();
        }
        if (loaded.panel == null) {
            loaded.panel = new Panel();
        }
        if (loaded.media == null) {
            loaded.media = new Media();
        }
        if (loaded.lyrics == null) {
            loaded.lyrics = new Lyrics();
        }
        if (loaded.cover == null) {
            loaded.cover = new Cover();
        }
        loaded.hud.corner = normalizeCorner(loaded.hud.corner);
        loaded.hud.opacity = Math.max(0.25, Math.min(1.0, loaded.hud.opacity));
        loaded.hud.margin = Math.max(0, Math.min(40, loaded.hud.margin));
        loaded.hud.offsetY = Math.max(-100, Math.min(100, loaded.hud.offsetY));
        loaded.panel.opacity = Math.max(0.15, Math.min(1.0, loaded.panel.opacity));
        loaded.media.pollIntervalMs = Math.max(120, Math.min(2000, loaded.media.pollIntervalMs));
        loaded.media.volumeStep = Math.max(1, Math.min(20, loaded.media.volumeStep));
        loaded.lyrics.provider = normalizeProvider(loaded.lyrics.provider);
        loaded.lyrics.offsetMs = Math.max(-10_000, Math.min(10_000, loaded.lyrics.offsetMs));
        loaded.lyrics.timeoutMs = Math.max(1_000, Math.min(15_000, loaded.lyrics.timeoutMs));
        loaded.cover.provider = normalizeProvider(loaded.cover.provider);
        loaded.cover.timeoutMs = Math.max(1_000, Math.min(15_000, loaded.cover.timeoutMs));
        instance = loaded;
        save();
    }

    private static String normalizeProvider(String provider) {
        String value = provider == null ? "" : provider.trim().toLowerCase(java.util.Locale.ROOT);
        return switch (value) {
            case "qq", "netease", "163", "off", "none", "auto" -> value;
            default -> "auto";
        };
    }

    private static String normalizeCorner(String corner) {
        String value = corner == null ? "" : corner.trim().toUpperCase(java.util.Locale.ROOT);
        return switch (value) {
            case "TOP_RIGHT", "BOTTOM_LEFT", "BOTTOM_RIGHT", "TOP_LEFT", "AUTO", "ABOVE_HOTBAR" -> value;
            default -> "AUTO";
        };
    }

    public static synchronized void save() {
        if (instance == null || configPath == null) {
            return;
        }
        try {
            Files.createDirectories(configPath.getParent());
            Files.writeString(configPath, GSON.toJson(instance), StandardCharsets.UTF_8);
        } catch (IOException e) {
            Log.warn("无法保存 config/musiclink.json: {}", e.toString());
        }
    }

    /** Cycles the HUD corner (AUTO -> TOP_LEFT -> TOP_RIGHT -> BOTTOM_RIGHT -> BOTTOM_LEFT -> ABOVE_HOTBAR -> AUTO). */
    public String cycleCorner() {
        hud.corner = switch (hud.corner) {
            case "AUTO" -> "TOP_LEFT";
            case "TOP_LEFT" -> "TOP_RIGHT";
            case "TOP_RIGHT" -> "BOTTOM_RIGHT";
            case "BOTTOM_RIGHT" -> "BOTTOM_LEFT";
            case "BOTTOM_LEFT" -> "ABOVE_HOTBAR";
            default -> "AUTO";
        };
        save();
        return hud.corner;
    }
}
