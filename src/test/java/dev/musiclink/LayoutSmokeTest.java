package dev.musiclink;

import dev.musiclink.client.hud.HudPlacement;
import dev.musiclink.client.hud.HudPlacement.Rect;

import java.util.ArrayList;
import java.util.List;

/**
 * Headless checks for the HUD placement geometry: anti-occlusion corner selection and window
 * clamping. Run with {@code gradlew layoutTest}.
 */
public final class LayoutSmokeTest {

    private static int failures;

    public static void main(String[] args) {
        int guiWidth = 427;
        int guiHeight = 240;
        int margin = 6;
        int width = 200;
        int height = 46;

        List<Rect> occupied = new ArrayList<>();
        occupied.add(HudPlacement.hotbar(guiWidth, guiHeight));
        occupied.add(new Rect(0, guiHeight - 96, guiWidth / 2, 96)); // chat
        occupied.add(new Rect(guiWidth - 132, 6, 126, 112));         // effect icons

        // 1) AUTO with every vanilla corner conflict: still has to land somewhere sane
        expect("AUTO picks top-left", HudPlacement.compute("AUTO", true, width, height, guiWidth, guiHeight, margin, occupied), 6, 6);

        // 2) explicit top-right, effects active -> relocates to top-left
        expect("TOP_RIGHT avoids effect icons", HudPlacement.compute("TOP_RIGHT", true, width, height, guiWidth, guiHeight, margin, occupied), 6, 6);

        // 3) bottom-right sits above the hotbar
        List<Rect> justHotbarAndChat = List.of(
                HudPlacement.hotbar(guiWidth, guiHeight),
                new Rect(0, guiHeight - 96, guiWidth / 2, 96));
        expect("BOTTOM_RIGHT above status bars", HudPlacement.compute("BOTTOM_RIGHT", true, width, height, guiWidth, guiHeight, margin, justHotbarAndChat),
                guiWidth - width - margin, guiHeight - height - margin - HudPlacement.statusHeight());

        // 4) bottom-left is where chat lives -> relocate
        expect("BOTTOM_LEFT avoids chat", HudPlacement.compute("BOTTOM_LEFT", true, width, height, guiWidth, guiHeight, margin, justHotbarAndChat), 6, 6);

        // 5) avoidance disabled keeps the configured corner
        expect("avoidOverlap=false keeps corner", HudPlacement.compute("BOTTOM_LEFT", false, width, height, guiWidth, guiHeight, margin, justHotbarAndChat),
                margin, guiHeight - height - margin - HudPlacement.statusHeight());

        // 6) tiny window: the card must stay inside
        int smallWidth = 300;
        int smallHeight = 180;
        int[] tiny = HudPlacement.compute("BOTTOM_RIGHT", true, 260, 46, smallWidth, smallHeight, margin, List.of());
        check("tiny window clamped", inside(tiny, 260, 46, smallWidth, smallHeight, margin), tiny);

        // 7) card wider than the window is clamped to the origin
        int[] cramped = HudPlacement.compute("AUTO", true, 280, 46, 250, 200, 4, List.of());
        check("cramped window clamped", cramped[0] >= 4 && cramped[1] >= 4, cramped);

        // 8) every corner blocked: fall back to the preferred corner, still clamped
        List<Rect> everything = List.of(new Rect(0, 0, guiWidth, guiHeight));
        int[] fallback = HudPlacement.compute("AUTO", true, width, height, guiWidth, guiHeight, margin, everything);
        expect("fully blocked falls back", fallback, 6, 6);

        // 9) transparent strip must clear the status bars, the held-item name and the action bar
        int stripHeight = 21;
        int[] strip = HudPlacement.aboveHotbar(300, stripHeight, guiWidth, guiHeight);
        check("strip above status bars", strip[1] + stripHeight <= guiHeight - HudPlacement.statusHeight(), strip);
        check("strip above item name/action bar", strip[1] + stripHeight <= guiHeight - HudPlacement.stripBottom(), strip);
        expect("strip centred above hotbar", strip, (guiWidth - 300) / 2, guiHeight - HudPlacement.stripBottom() - stripHeight);

        System.out.println(failures == 0 ? "RESULT: PASS" : "RESULT: FAIL (" + failures + ")");
        System.exit(failures == 0 ? 0 : 1);
    }

    private static void expect(String label, int[] actual, int expectedX, int expectedY) {
        check(label, actual[0] == expectedX && actual[1] == expectedY,
                actual, "expected " + expectedX + "," + expectedY);
    }

    private static void check(String label, boolean ok, int[] actual) {
        check(label, ok, actual, "");
    }

    private static void check(String label, boolean ok, int[] actual, String detail) {
        String position = "(" + actual[0] + ", " + actual[1] + ")";
        if (ok) {
            System.out.println("[ OK ] " + label + " " + position);
        } else {
            failures++;
            System.out.println("[FAIL] " + label + " " + position + " " + detail);
        }
    }

    private static boolean inside(int[] position, int width, int height, int guiWidth, int guiHeight, int margin) {
        return position[0] >= margin
                && position[1] >= margin
                && position[0] + width <= guiWidth - margin
                && position[1] + height <= guiHeight - margin;
    }

    private LayoutSmokeTest() {
    }
}
