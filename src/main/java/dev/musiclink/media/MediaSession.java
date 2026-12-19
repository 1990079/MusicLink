package dev.musiclink.media;

/**
 * One media session: a music app, a browser tab, anything Windows lists in its media controls.
 *
 * @param app      owning application, e.g. {@code Spotify.exe} or {@code QQMusic.exe}
 * @param title    track title
 * @param artist   artist / channel
 * @param album    album name, may be empty
 * @param status   playback state
 * @param position last known playback position, in seconds
 * @param duration track length in seconds, {@code 0} when unknown
 */
public record MediaSession(String app, String title, String artist, String album,
                           PlaybackStatus status, double position, double duration) {

    public MediaSession {
        app = app == null ? "" : app.trim();
        title = title == null ? "" : title.trim();
        artist = artist == null ? "" : artist.trim();
        album = album == null ? "" : album.trim();
        status = status == null ? PlaybackStatus.UNKNOWN : status;
        if (position < 0) {
            position = 0;
        }
        if (duration < 0) {
            duration = 0;
        }
    }

    /** Title, falling back to a readable placeholder when the app exposes nothing. */
    public String displayTitle() {
        return title.isEmpty() ? "未知曲目" : title;
    }

    public String displayArtist() {
        return artist.isEmpty() ? "未知艺术家" : artist;
    }

    /** Short application name: {@code QQMusic.exe} becomes {@code QQMusic}. */
    public String appName() {
        String name = app;
        int slash = Math.max(name.lastIndexOf('\\'), name.lastIndexOf('/'));
        if (slash >= 0) {
            name = name.substring(slash + 1);
        }
        if (name.toLowerCase(java.util.Locale.ROOT).endsWith(".exe")) {
            name = name.substring(0, name.length() - 4);
        }
        return name.isEmpty() ? "媒体" : name;
    }

    /** Friendly player name for display: {@code QQMusic.exe} becomes {@code QQ音乐}. */
    public String displayApp() {
        String name = MediaApps.displayName(app);
        return name.isEmpty() ? appName() : name;
    }

    public double progress() {
        if (duration <= 0 || position <= 0) {
            return 0;
        }
        return Math.max(0, Math.min(1, position / duration));
    }

    @Override
    public String toString() {
        return appName() + " - " + displayArtist() + " - " + displayTitle() + " [" + status + "]";
    }
}
