package dev.musiclink.client.hud;

import java.util.ArrayList;
import java.util.List;

/**
 * Pure geometry for the now-playing card: picks a corner that does not collide with the vanilla
 * HUD and keeps the card inside the current GUI. No Minecraft types, so it is unit-testable.
 */
public final class HudPlacement {

    public record Rect(int x, int y, int width, int height) {
        public boolean intersects(Rect other) {
            return this.x < other.x + other.width && other.x < this.x + this.width
                    && this.y < other.y + other.height && other.y < this.y + this.height;
        }
    }

    /** Column-major order used by {@code AUTO}: top-left first, bottom-left last. */
    public static final List<String> CORNERS =
            List.of("TOP_LEFT", "TOP_RIGHT", "BOTTOM_RIGHT", "BOTTOM_LEFT");

    private HudPlacement() {
    }

    /**
     * @param corner       AUTO, {@code ABOVE_HOTBAR} or one of {@link #CORNERS}
     * @param avoidOverlap move to another corner when the preferred one is occupied
     * @param occupied     rectangles taken by vanilla HUD elements
     * @return {@code {x, y}} clamped inside the GUI
     */
    public static int[] compute(String corner, boolean avoidOverlap, int width, int height,
                                int guiWidth, int guiHeight, int margin, List<Rect> occupied) {
        int safeMargin = Math.max(0, margin);
        if (isAboveHotbar(corner)) {
            return clampInside(aboveHotbar(width, height, guiWidth, guiHeight),
                    width, height, guiWidth, guiHeight, safeMargin);
        }
        List<Rect> blocked = avoidOverlap && occupied != null ? occupied : List.of();
        List<String> order = order(corner);

        int[] fallback = null;
        for (String candidate : order) {
            int[] position = anchor(candidate, width, height, guiWidth, guiHeight, safeMargin);
            if (fallback == null) {
                fallback = position;
            }
            if (!clashes(position, width, height, blocked)) {
                return clampInside(position, width, height, guiWidth, guiHeight, safeMargin);
            }
        }
        return clampInside(fallback, width, height, guiWidth, guiHeight, safeMargin);
    }

    private static List<String> order(String corner) {        List<String> order = new ArrayList<>(4);
        if (corner == null || corner.isBlank() || "AUTO".equalsIgnoreCase(corner)) {
            order.addAll(CORNERS);
            return order;
        }
        order.add(corner);
        for (String candidate : CORNERS) {
            if (!candidate.equalsIgnoreCase(corner)) {
                order.add(candidate);
            }
        }
        return order;
    }

    private static boolean clashes(int[] position, int width, int height, List<Rect> blocked) {
        Rect rect = new Rect(position[0], position[1], width, height);
        for (Rect other : blocked) {
            if (rect.intersects(other)) {
                return true;
            }
        }
        return false;
    }

    public static boolean isAboveHotbar(String corner) {
        return "ABOVE_HOTBAR".equalsIgnoreCase(corner);
    }

    /**
     * Centred strip that sits above the hotbar, the status bars, the held-item name and the action
     * bar (transparent HUD style).
     */
    public static int[] aboveHotbar(int width, int height, int guiWidth, int guiHeight) {
        int x = (guiWidth - width) / 2;
        int y = guiHeight - stripBottom() - height;
        return new int[]{x, y};
    }

    public static int[] anchor(String corner, int width, int height, int guiWidth, int guiHeight, int margin) {
        int x = margin;
        int y = margin;
        if (corner.endsWith("RIGHT")) {
            x = guiWidth - width - margin;
        }
        if (corner.startsWith("BOTTOM")) {
            // sit above the hotbar *and* the health/hunger/armour rows drawn over it
            y = guiHeight - height - margin - statusHeight();
        }
        return new int[]{x, y};
    }

    public static int[] clampInside(int[] position, int width, int height,
                                    int guiWidth, int guiHeight, int margin) {
        int maxX = Math.max(margin, guiWidth - width - margin);
        int maxY = Math.max(margin, guiHeight - height - margin);
        return new int[]{
                Math.max(margin, Math.min(maxX, position[0])),
                Math.max(margin, Math.min(maxY, position[1]))
        };
    }

    public static int hotbarHeight() {
        return 24;
    }

    /**
     * Distance from the bottom of the screen to the top of the player status area (hearts, hunger,
     * armour, air), i.e. how high a bottom-anchored element has to sit to stay clear of it.
     */
    public static int statusHeight() {
        return 50;
    }

    /**
     * Distance from the bottom of the screen to the bottom edge of the transparent strip: above the
     * hotbar (22), hearts/hunger (~39), armour (~49), the held-item name (~59) and the action bar
     * (~68), so the strip never sits on top of them.
     */
    public static int stripBottom() {
        return 72;
    }

    /** The vanilla hotbar strip, used as an obstacle by the caller. */
    public static Rect hotbar(int guiWidth, int guiHeight) {
        int width = Math.min(182, Math.max(80, guiWidth - 8));
        return new Rect((guiWidth - width) / 2, guiHeight - hotbarHeight(), width, hotbarHeight());
    }

    /** The status bars right above the hotbar (hearts/hunger/armour), also treated as an obstacle. */
    public static Rect statusBar(int guiWidth, int guiHeight) {
        return new Rect(0, guiHeight - statusHeight(), guiWidth, statusHeight() - hotbarHeight());
    }
}
