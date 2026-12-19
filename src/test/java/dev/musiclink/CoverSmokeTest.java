package dev.musiclink;

import dev.musiclink.cover.CoverArt;
import dev.musiclink.media.MediaController;
import dev.musiclink.media.MediaSession;
import dev.musiclink.media.MediaSnapshot;

import java.nio.file.Path;

/**
 * Headless check of the album-cover fallback: resolves the playing track (or the one given on the
 * command line) through the public search endpoints and reports the returned image.
 *
 * <p>Run with {@code gradlew coverTest}, or {@code gradlew coverTest -Psong="title|artist"}.</p>
 */
public final class CoverSmokeTest {

    public static void main(String[] args) throws Exception {
        String title = args.length > 0 ? args[0] : null;
        String artist = args.length > 1 ? args[1] : "";
        double duration = 0;

        MediaController controller = MediaController.get();
        controller.start(Path.of("build", "cover-bridge"), 250, 2, "");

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
            Thread.sleep(250);
        }
        if (title == null || title.isBlank()) {
            System.out.println("no media session reported a track; pass -Psong=\"title|artist\"");
            System.exit(2);
        }

        System.out.println("track: " + title + " / " + artist + " (" + Math.round(duration) + "s)");
        byte[] bytes = CoverArt.fetch(title, artist, duration, 6000, "auto");
        if (bytes == null) {
            System.out.println("RESULT: no cover returned");
            controller.shutdown();
            System.exit(1);
        }

        boolean jpeg = bytes.length > 3 && (bytes[0] & 0xFF) == 0xFF && (bytes[1] & 0xFF) == 0xD8;
        boolean png = bytes.length > 8 && (bytes[0] & 0xFF) == 0x89 && bytes[1] == 'P';
        StringBuilder head = new StringBuilder();
        for (int i = 0; i < Math.min(4, bytes.length); i++) {
            head.append(String.format("%02X ", bytes[i]));
        }
        System.out.println("bytes: " + bytes.length);
        System.out.println("magic: " + head.toString().trim()
                + (jpeg ? "  (JPEG)" : png ? "  (PNG)" : "  (?!)"));
        System.out.println("RESULT: " + (jpeg || png ? "PASS" : "FAIL (not an image)"));
        controller.shutdown();
        System.exit(jpeg || png ? 0 : 1);
    }
}
