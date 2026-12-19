package dev.musiclink.lyrics;

/**
 * A source of time-synced lyrics for a track.
 */
public interface LyricsProvider {

    /** Short identifier used in logs and in {@code /musiclink}. */
    String id();

    /**
     * Looks the track up and returns parsed lyrics, or {@code null} when nothing usable was found.
     */
    Lyrics fetch(String title, String artist, double durationSeconds) throws Exception;
}
