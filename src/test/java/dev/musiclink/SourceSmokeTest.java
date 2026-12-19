package dev.musiclink;

import dev.musiclink.media.MediaApps;
import dev.musiclink.media.MediaSession;
import dev.musiclink.media.MediaSnapshot;
import dev.musiclink.media.PlaybackStatus;

import java.util.List;

/**
 * Headless check of the multi-player layer: friendly player names, source matching and how the
 * current session is picked when several players are open.
 */
public final class SourceSmokeTest {

    private static int failures = 0;

    private static void check(String label, Object actual, Object expected) {
        boolean ok = expected == null ? actual == null : expected.equals(actual);
        System.out.println((ok ? "[ OK ] " : "[FAIL] ") + label + " (got " + actual + ")");
        if (!ok) {
            failures++;
        }
    }

    private static MediaSession session(String app, String title, PlaybackStatus status) {
        return new MediaSession(app, title, "artist", "album", status, 10.0, 200.0);
    }

    public static void main(String[] args) {
        // Friendly names for the ids Windows reports.
        check("QQMusic.exe", MediaApps.displayName("QQMusic.exe"), "QQ音乐");
        check("Spotify packaged id",
                MediaApps.displayName("SpotifyAB.SpotifyMusic_zpdnekdrzrea0!Spotify"), "Spotify");
        check("NetEase Cloud Music", MediaApps.displayName("cloudmusic.exe"), "网易云音乐");
        check("Windows Media Player packaged id",
                MediaApps.displayName("Microsoft.ZuneMusic_8wekyb3d8bbwe!Microsoft.ZuneMusic"), "Media Player");
        check("Edge", MediaApps.displayName("MSEdge"), "Microsoft Edge");
        check("Chrome", MediaApps.displayName("Chrome"), "Google Chrome");
        check("unknown player with a path",
                MediaApps.displayName("C:\\Program Files\\SomePlayer\\SomePlayer.exe"), "SomePlayer");
        check("unknown packaged app",
                MediaApps.displayName("com.example.Foo_abc123!Foo"), "Foo");

        // Source matching used by /musiclink source <name>.
        check("matches qq", MediaApps.matches("QQMusic.exe", "qq"), true);
        check("matches xiami-like partial", MediaApps.matches("cloudmusic.exe", "网易云"), true);
        check("does not match unrelated player", MediaApps.matches("QQMusic.exe", "spotify"), false);
        check("exact display name", MediaApps.exactMatch("QQMusic.exe", "QQ音乐"), true);

        MediaSession qqPaused = session("QQMusic.exe", "QQ pause", PlaybackStatus.PAUSED);
        MediaSession edgePlaying = session("MSEdge", "Edge video", PlaybackStatus.PLAYING);
        MediaSession neteasePaused = session("cloudmusic.exe", "Netease pause", PlaybackStatus.PAUSED);
        MediaSession qqPlaying = session("QQMusic.exe", "QQ play", PlaybackStatus.PLAYING);
        MediaSession edgePaused = session("MSEdge", "Edge pause", PlaybackStatus.PAUSED);

        MediaSnapshot two = new MediaSnapshot(List.of(qqPaused, edgePlaying), "", 1L, true, "");
        check("auto prefers the playing player", two.current().title(), "Edge video");

        MediaSnapshot pinned = two.withTarget("QQMusic.exe");
        check("pinned player is shown even while another plays", pinned.current().title(), "QQ pause");

        MediaSnapshot bothPaused = new MediaSnapshot(List.of(qqPaused, edgePaused), "", 1L, true, "");
        check("auto falls back to a paused player", bothPaused.current().app(), "QQMusic.exe");

        MediaSnapshot autoPicksPlayingPaused = new MediaSnapshot(List.of(edgePaused, neteasePaused), "", 1L, true, "");
        check("auto order is stable", autoPicksPlayingPaused.current().title(), "Edge pause");

        MediaSnapshot multiWindow = new MediaSnapshot(
                List.of(session("MSEdge", "tab one", PlaybackStatus.PAUSED),
                        session("MSEdge", "tab two", PlaybackStatus.PLAYING)), "MSEdge", 1L, true, "");
        check("pinned player with several sessions picks the playing one",
                multiWindow.current().title(), "tab two");

        MediaSnapshot pinnedButGone = two.withTarget("spotify.exe");
        check("pinned player that vanished falls back automatically",
                pinnedButGone.current().title(), "Edge video");

        MediaSnapshot one = new MediaSnapshot(List.of(qqPaused), "spotify.exe", 1L, true, "");
        check("pinned player missing with no other session still shows a session",
                one.current().title(), "QQ pause");

        MediaSnapshot empty = MediaSnapshot.EMPTY;
        check("empty snapshot has no session", empty.current(), null);

        System.out.println(failures == 0 ? "RESULT: PASS" : "RESULT: FAIL (" + failures + ")");
        if (failures > 0) {
            System.exit(1);
        }
    }
}
