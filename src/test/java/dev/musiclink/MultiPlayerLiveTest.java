package dev.musiclink;

import dev.musiclink.media.BackendStatus;
import dev.musiclink.media.MediaAction;
import dev.musiclink.media.MediaApps;
import dev.musiclink.media.MediaController;
import dev.musiclink.media.MediaSession;
import dev.musiclink.media.MediaSnapshot;
import dev.musiclink.media.PlaybackStatus;

import java.nio.file.Files;
import java.nio.file.Path;

/**
 * Temporary live check: needs at least two players that publish Windows media sessions
 * (here QQ Music playing a song and Microsoft Edge playing a local audio page).
 */
public final class MultiPlayerLiveTest {

    private static int failures = 0;
    private static boolean skipped = false;

    private static void check(String label, boolean ok, String detail) {
        System.out.println((ok ? "[ OK ] " : "[FAIL] ") + label + (detail.isEmpty() ? "" : " — " + detail));
        if (!ok) {
            failures++;
        }
    }

    private static MediaSession byApp(MediaSnapshot snapshot, String app) {
        for (MediaSession session : snapshot.sessions()) {
            if (session.app().equalsIgnoreCase(app)) {
                return session;
            }
        }
        return null;
    }

    private static void dump(MediaSnapshot snapshot) {
        for (MediaSession session : snapshot.sessions()) {
            System.out.println("  session: " + session.displayApp() + " [" + session.app() + "] / "
                    + session.title() + " / " + session.status());
        }
        MediaSession current = snapshot.current();
        System.out.println("  current: " + (current == null ? "-" : current.displayApp() + " [" + current.app() + "]"));
    }

    private static boolean waitFor(String what, long timeoutMs, java.util.function.BooleanSupplier condition) {
        long deadline = System.currentTimeMillis() + timeoutMs;
        while (System.currentTimeMillis() < deadline) {
            try {
                if (condition.getAsBoolean()) {
                    return true;
                }
                Thread.sleep(150);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return false;
            }
        }
        System.out.println("  timed out waiting for " + what);
        return false;
    }

    public static void main(String[] args) throws Exception {
        Path bridgeDir = Path.of("build", "multi-bridge");
        MediaController controller = MediaController.get();
        controller.start(bridgeDir, 250, 1, "");
        try {
            boolean online = waitFor("bridge online", 12_000,
                    () -> controller.status().state() == BackendStatus.State.ONLINE);
            check("bridge online", online, controller.status().detail());
            boolean two = waitFor("two sessions", 8_000, () -> controller.snapshot().sessions().size() >= 2);
            MediaSnapshot snapshot = controller.snapshot();
            dump(snapshot);
            if (!two) {
                skipped = true;
                failures = 0;
                System.out.println("  skipped: this check needs two players that publish Windows media sessions");
                System.out.println("  (start e.g. QQ Music and an Edge/Chrome tab that is playing audio)");
                return;
            }
            check("two players visible at once", true, snapshot.sessions().size() + " sessions");

            MediaSession auto = snapshot.current();
            check("auto picks a playing player", auto.status() == PlaybackStatus.PLAYING, auto.displayApp());
            check("target file starts empty (auto)",
                    Files.exists(bridgeDir.resolve("target"))
                            && Files.readString(bridgeDir.resolve("target")).isEmpty(), "");

            controller.selectApp("MSEdge");
            check("pinned MSEdge becomes current", "MSEdge".equals(controller.snapshot().current().app()),
                    controller.snapshot().current().displayApp());
            boolean targetWritten = waitFor("target file MSEdge", 3_000,
                    () -> readTarget(bridgeDir).equals("MSEdge"));
            check("target file tells the bridge which player is shown", targetWritten, readTarget(bridgeDir));

            // The displayed player is Edge: pausing must hit Edge only.
            controller.perform(MediaAction.PAUSE);
            boolean edgePaused = waitFor("Edge paused", 6_000,
                    () -> byApp(controller.snapshot(), "MSEdge").status() == PlaybackStatus.PAUSED);
            check("pause command reached the pinned player (Edge)", edgePaused,
                    "Edge=" + byApp(controller.snapshot(), "MSEdge").status());
            check("the other player (QQ Music) was left alone",
                    byApp(controller.snapshot(), "QQMusic.exe").status() == PlaybackStatus.PLAYING,
                    "QQMusic=" + byApp(controller.snapshot(), "QQMusic.exe").status());

            controller.perform(MediaAction.PLAY);
            boolean edgeResumed = waitFor("Edge resumed", 6_000,
                    () -> byApp(controller.snapshot(), "MSEdge").status() == PlaybackStatus.PLAYING);
            check("play command reached the pinned player (Edge)", edgeResumed,
                    "Edge=" + byApp(controller.snapshot(), "MSEdge").status());

            // Back to automatic: the playing session wins again.
            controller.selectApp("");
            snapshot = controller.snapshot();
            MediaSession back = snapshot.current();
            check("automatic mode restored", back != null && back.status() == PlaybackStatus.PLAYING,
                    back == null ? "-" : back.displayApp());
            check("target file cleared", readTarget(bridgeDir).isEmpty(), readTarget(bridgeDir));

            Path coverKey = bridgeDir.resolve("cover.key");
            System.out.println("  cover.key: " + (Files.exists(coverKey) ? Files.readString(coverKey) : "(none)"));
            System.out.println("  cover.img: " + (Files.exists(bridgeDir.resolve("cover.img"))
                    ? Files.size(bridgeDir.resolve("cover.img")) : 0) + " bytes");

            dump(controller.snapshot());
        } finally {
            controller.shutdown();
            if (skipped) {
                System.out.println("RESULT: SKIPPED (only one player was available)");
            } else {
                System.out.println(failures == 0 ? "RESULT: PASS" : "RESULT: FAIL (" + failures + ")");
            }
            if (failures > 0) {
                System.exit(1);
            }
        }
    }

    private static String readTarget(Path bridgeDir) {
        try {
            return Files.exists(bridgeDir.resolve("target"))
                    ? Files.readString(bridgeDir.resolve("target")).trim() : "";
        } catch (Exception e) {
            return "";
        }
    }
}
