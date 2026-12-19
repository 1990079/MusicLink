package dev.musiclink;

import dev.musiclink.lyrics.LyricLine;
import dev.musiclink.lyrics.Lyrics;
import dev.musiclink.lyrics.LyricsService;
import dev.musiclink.media.MediaController;
import dev.musiclink.media.MediaSession;
import dev.musiclink.media.MediaSnapshot;
import dev.musiclink.media.PlaybackStatus;

import java.nio.file.Path;

/**
 * Headless check of the lyric pipeline: looks up the track that is currently playing (or the one
 * given on the command line), prints the first lines and simulates the karaoke timing.
 *
 * <p>Run with {@code gradlew lyricsTest}, or {@code gradlew lyricsTest -Psong="title|artist"}.</p>
 */
public final class LyricsSmokeTest {

    public static void main(String[] args) throws Exception {
        String title = args.length > 0 ? args[0] : null;
        String artist = args.length > 1 ? args[1] : "";
        double duration = 0;

        MediaController controller = MediaController.get();
        controller.start(Path.of("build", "lyrics-bridge"), 250, 2, "");

        long deadline = System.currentTimeMillis() + 10_000;
        while (System.currentTimeMillis() < deadline) {
            MediaSnapshot snapshot = controller.snapshot();
            MediaSession session = snapshot.current();
            if (session != null) {
                if (title == null) {
                    title = session.displayTitle();
                    artist = session.displayArtist();
                    duration = session.duration();
                }
                break;
            }
            Thread.sleep(150);
        }
        if (title == null || title.isBlank()) {
            System.out.println("[SKIP] no media session and no song argument");
            controller.shutdown();
            System.exit(2);
        }
        System.out.println("track : " + title + " / " + artist + " (" + Math.round(duration) + "s)");

        LyricsService service = LyricsService.get();
        service.init(Path.of("build", "lyrics-cache"), true, "auto", 6_000, 0);
        service.update(new MediaSession("smoke.exe", title, artist, "", PlaybackStatus.PLAYING, 0, duration));

        deadline = System.currentTimeMillis() + 20_000;
        while (System.currentTimeMillis() < deadline && service.status() == LyricsService.Status.LOADING) {
            Thread.sleep(100);
        }

        Lyrics lyrics = service.lyrics();
        System.out.println("status: " + service.status() + " (provider=" + service.detail() + ")");
        System.out.println("lines : " + lyrics.lines().size() + " instrumental=" + lyrics.instrumental());
        if (!lyrics.isEmpty()) {
            for (int i = 0; i < Math.min(5, lyrics.lines().size()); i++) {
                LyricLine line = lyrics.lines().get(i);
                System.out.printf("  [%02d:%02d.%03d] %s%n",
                        line.timeMs() / 60_000, (line.timeMs() % 60_000) / 1_000, line.timeMs() % 1_000,
                        line.text());
            }
            long[] probes = {15_000, 45_000, 90_000};
            for (long time : probes) {
                int index = lyrics.displayIndexAt(time);
                if (index < 0) {
                    System.out.printf("t=%6dms -> (no line)%n", time);
                    continue;
                }
                LyricLine line = lyrics.lines().get(index);
                long end = lyrics.endOf(index, 6_000);
                double progress = end > line.timeMs()
                        ? Math.max(0, Math.min(1, (time - line.timeMs()) / (double) (end - line.timeMs())))
                        : 1;
                System.out.printf("t=%6dms line[%d] played=%.0f%%  %s%n",
                        time, index, progress * 100, line.text());
            }
        }

        boolean ok = service.status() == LyricsService.Status.READY && !lyrics.isEmpty();
        System.out.println(ok ? "RESULT: PASS" : "RESULT: FAIL");
        controller.shutdown();
        System.exit(ok ? 0 : 1);
    }

    private LyricsSmokeTest() {
    }
}
