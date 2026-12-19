package dev.musiclink.client;

import dev.musiclink.config.MusicLinkConfig;
import dev.musiclink.lyrics.LyricsService;

/**
 * Shared toggles for the HUD settings so the panel, the keybinds and {@code /musiclink} all behave the
 * same way and write the config back once.
 */
public final class HudOptions {

    private HudOptions() {
    }

    public static boolean lyricsEnabled() {
        return MusicLinkConfig.get().lyrics.enabled;
    }

    public static boolean setLyrics(boolean enabled) {
        MusicLinkConfig config = MusicLinkConfig.get();
        config.lyrics.enabled = enabled;
        MusicLinkConfig.save();
        LyricsService.get().setEnabled(enabled);
        return enabled;
    }

    public static boolean toggleLyrics() {
        return setLyrics(!lyricsEnabled());
    }

    public static boolean toggleHud() {
        MusicLinkConfig config = MusicLinkConfig.get();
        config.hud.enabled = !config.hud.enabled;
        MusicLinkConfig.save();
        return config.hud.enabled;
    }

    public static String cycleCorner() {
        return MusicLinkConfig.get().cycleCorner();
    }
}
