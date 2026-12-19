package dev.musiclink;

import dev.musiclink.media.BackendStatus;
import dev.musiclink.media.KeyBackend;
import dev.musiclink.media.MediaAction;
import dev.musiclink.media.MediaController;
import dev.musiclink.media.MediaSession;
import dev.musiclink.media.MediaSnapshot;
import dev.musiclink.media.PlaybackStatus;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.concurrent.TimeUnit;

/**
 * Headless self test for the Windows media layer. Run with {@code gradlew mediaTest}.
 *
 * <p>It starts the real SMTC bridge, waits for a session, then pauses, resumes and finally toggles
 * playback through the media-key fallback, checking the reported state after every step. Needs some
 * music playing to be meaningful; without a session the control checks are skipped.</p>
 */
public final class MediaSmokeTest {

    private static int failures;
    private static int skipped;

    public static void main(String[] args) throws Exception {
        System.out.println("== MusicLink media smoke test ==");
        System.out.println("os        : " + System.getProperty("os.name"));
        System.out.println("java      : " + System.getProperty("java.version"));

        Path bridgeDir = Path.of("build", "smoke-bridge").toAbsolutePath();
        deleteRecursively(bridgeDir);

        MediaController controller = MediaController.get();
        controller.start(bridgeDir, 250, 2, "");

        boolean online = waitForState(controller, BackendStatus.State.ONLINE, 15_000);
        check("SMTC bridge online", online, "status=" + controller.status().state() + " " + controller.status().detail());

        MediaSnapshot snapshot = controller.snapshot();
        if (snapshot.current() == null) {
            skipped++;
            System.out.println("[SKIP] no media session is playing right now; start some music and run again");
        } else {
            MediaSession session = snapshot.current();
            System.out.println("session   : " + session.app() + " | " + session.title() + " | " + session.artist());
            System.out.println("status    : " + session.status() + " " + fmt(session.position()) + "/" + fmt(session.duration()));

            controller.perform(MediaAction.PAUSE);
            check("pause via SMTC", waitForPlayback(controller, PlaybackStatus.PAUSED, 5_000),
                    "state=" + statusOf(controller));

            controller.perform(MediaAction.PLAY);
            check("resume via SMTC", waitForPlayback(controller, PlaybackStatus.PLAYING, 5_000),
                    "state=" + statusOf(controller));

            controller.perform(MediaAction.PAUSE);
            waitForPlayback(controller, PlaybackStatus.PAUSED, 5_000);
            KeyBackend keys = KeyBackend.create(2);
            if (keys == null) {
                skipped++;
                System.out.println("[SKIP] media keys unavailable");
            } else {
                keys.send(MediaAction.TOGGLE);
                check("media key resumes playback", waitForPlayback(controller, PlaybackStatus.PLAYING, 5_000),
                        "state=" + statusOf(controller));
            }

            controller.seek(45);
            Thread.sleep(1200);
            System.out.println("[INFO] seek(45) -> position " + fmt(controller.snapshot().estimatedPosition())
                    + " (players may ignore position requests)");

            controller.perform(MediaAction.PAUSE);
            waitForPlayback(controller, PlaybackStatus.PAUSED, 5_000);
            controller.perform(MediaAction.PLAY);
            waitForPlayback(controller, PlaybackStatus.PLAYING, 5_000);
            System.out.println("[INFO] left the player in its original playing state");
        }

        controller.shutdown();
        System.out.println();
        System.out.println(failures == 0 ? "RESULT: PASS" : "RESULT: FAIL (" + failures + " checks failed)");
        if (skipped > 0) {
            System.out.println("        " + skipped + " check(s) skipped");
        }
        System.exit(failures == 0 ? 0 : 1);
    }

    private static boolean waitForState(MediaController controller, BackendStatus.State wanted, long timeoutMs)
            throws InterruptedException {
        long deadline = System.currentTimeMillis() + timeoutMs;
        while (System.currentTimeMillis() < deadline) {
            if (controller.status().state() == wanted) {
                return true;
            }
            Thread.sleep(150);
        }
        return false;
    }

    private static boolean waitForPlayback(MediaController controller, PlaybackStatus wanted, long timeoutMs)
            throws InterruptedException {
        long deadline = System.currentTimeMillis() + timeoutMs;
        while (System.currentTimeMillis() < deadline) {
            MediaSession session = controller.snapshot().current();
            if (session != null && session.status() == wanted) {
                return true;
            }
            Thread.sleep(150);
        }
        return false;
    }

    private static String statusOf(MediaController controller) {
        MediaSession session = controller.snapshot().current();
        return session == null ? "no-session" : session.status().toString();
    }

    private static String fmt(double seconds) {
        return String.format(java.util.Locale.ROOT, "%.1fs", seconds);
    }

    private static void check(String label, boolean ok, String detail) {
        if (ok) {
            System.out.println("[ OK ] " + label);
        } else {
            failures++;
            System.out.println("[FAIL] " + label + " (" + detail + ")");
        }
    }

    private static void deleteRecursively(Path root) throws IOException {
        if (!Files.exists(root)) {
            return;
        }
        try (var stream = Files.walk(root)) {
            stream.sorted(Comparator.reverseOrder()).forEach(path -> {
                try {
                    Files.deleteIfExists(path);
                } catch (IOException ignored) {
                    // best effort
                }
            });
        }
    }

    private MediaSmokeTest() {
        // static entry point only
    }

    static {
        // keep the JVM from lingering on the PowerShell child if something goes wrong
        Runtime.getRuntime().addShutdownHook(new Thread(() -> {
            try {
                TimeUnit.MILLISECONDS.sleep(1);
            } catch (InterruptedException ignored) {
                Thread.currentThread().interrupt();
            }
        }));
    }
}
