package dev.musiclink.media;

/**
 * Playback state reported by a media session.
 */
public enum PlaybackStatus {
    PLAYING,
    PAUSED,
    STOPPED,
    CLOSED,
    UNKNOWN;

    /** Parses the string Windows reports through {@code GlobalSystemMediaTransportControlsSessionPlaybackStatus}. */
    public static PlaybackStatus parse(String raw) {
        if (raw == null) {
            return UNKNOWN;
        }
        return switch (raw.trim().toLowerCase(java.util.Locale.ROOT)) {
            case "playing" -> PLAYING;
            case "paused" -> PAUSED;
            case "stopped" -> STOPPED;
            case "closed" -> CLOSED;
            default -> UNKNOWN;
        };
    }

    public boolean isPlaying() {
        return this == PLAYING;
    }

    public boolean isActive() {
        return this == PLAYING || this == PAUSED;
    }
}
