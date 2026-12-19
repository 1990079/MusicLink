package dev.musiclink;

import dev.musiclink.media.BackendStatus;
import dev.musiclink.media.MediaAction;
import dev.musiclink.media.MediaController;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;

/**
 * Headless self test for the volume path. Run with {@code gradlew volumeTest}.
 *
 * <p>Starts the real bridge, asks it to raise and lower the master volume by one percent and checks
 * that the bridge reports the new level. The audio endpoint is really touched (by one percent).</p>
 */
public final class VolumeSmokeTest {

    private static int failures;

    public static void main(String[] args) throws Exception {
        System.out.println("== MusicLink volume smoke test ==");
        String expected = System.getProperty("volumetest.expected", "1");
        int step = Integer.parseInt(expected);

        Path bridgeDir = Path.of("build", "volume-bridge").toAbsolutePath();
        deleteRecursively(bridgeDir);

        MediaController controller = MediaController.get();
        controller.start(bridgeDir, 250, step, "");

        boolean online = waitForOnline(controller, 15_000);
        check("bridge online", online);

        int before = waitForVolume(bridgeDir, 0, 20_000);
        check("bridge reports the master volume", before >= 0);

        controller.perform(MediaAction.VOLUME_UP);
        // The first volume command also compiles the Core Audio interop, so allow a generous window.
        int afterUp = waitForVolume(bridgeDir, before < 0 ? 0 : before + step, 20_000);
        System.out.println("volume    : " + before + "% -> " + afterUp + "% (step " + step + ")");
        check("volume up moved by " + step, afterUp - before == step);

        controller.perform(MediaAction.VOLUME_DOWN);
        int afterDown = waitForVolume(bridgeDir, before, 20_000);
        System.out.println("volume    : " + afterUp + "% -> " + afterDown + "% (step " + step + ")");
        check("volume down moved back", afterDown == before);

        controller.shutdown();
        if (System.getProperty("volumetest.keep") == null) {
            deleteRecursively(bridgeDir);
        } else {
            System.out.println("bridge dir: " + bridgeDir);
        }

        System.out.println(failures == 0 ? "RESULT: PASS" : "RESULT: FAIL (" + failures + ")");
        if (failures != 0) {
            System.exit(1);
        }
    }

    private static void check(String name, boolean ok) {
        System.out.println((ok ? "[ OK ] " : "[FAIL] ") + name);
        if (!ok) {
            failures++;
        }
    }

    private static boolean waitForOnline(MediaController controller, long timeoutMs) throws InterruptedException {
        long deadline = System.currentTimeMillis() + timeoutMs;
        while (System.currentTimeMillis() < deadline) {
            if (controller.status().state() == BackendStatus.State.ONLINE) {
                return true;
            }
            Thread.sleep(200);
        }
        return false;
    }

    /** Waits until the bridge reports {@code expected}, returning the last level seen. */
    private static int waitForVolume(Path bridgeDir, int expected, long timeoutMs) throws InterruptedException {
        long deadline = System.currentTimeMillis() + timeoutMs;
        int seen = lastVolume(bridgeDir);
        while (System.currentTimeMillis() < deadline) {
            seen = lastVolume(bridgeDir);
            if (seen == expected) {
                return seen;
            }
            Thread.sleep(200);
        }
        return seen;
    }

    /** Master volume reported in the bridge snapshot, or -1 when it is not there yet. */
    private static int lastVolume(Path bridgeDir) {
        Path state = bridgeDir.resolve("state.json");
        if (!Files.exists(state)) {
            return -1;
        }
        try {
            String json = Files.readString(state, StandardCharsets.UTF_8);
            int at = json.indexOf("\"volume\":");
            if (at < 0) {
                return -1;
            }
            int start = at + "\"volume\":".length();
            int end = start;
            while (end < json.length() && (Character.isDigit(json.charAt(end)) || json.charAt(end) == '-')) {
                end++;
            }
            return Integer.parseInt(json.substring(start, end).trim());
        } catch (Exception ignored) {
            return -1;
        }
    }

    private static void deleteRecursively(Path path) throws Exception {
        if (!Files.exists(path)) {
            return;
        }
        try (var stream = Files.walk(path)) {
            stream.sorted(Comparator.reverseOrder()).forEach(candidate -> {
                try {
                    Files.deleteIfExists(candidate);
                } catch (Exception ignored) {
                    // best effort
                }
            });
        }
    }

    private VolumeSmokeTest() {
    }
}
