package dev.musiclink.client.ui;

import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;

import java.util.Locale;

/**
 * Drawing helpers. The mod ships no textures, so every icon is built from {@code fill} calls.
 */
public final class Ui {

    public static final int ACCENT = 0xFF9B7BFF;
    public static final int ACCENT_DIM = 0xFF6553A8;
    public static final int TEXT = 0xFFF2F2F7;
    public static final int TEXT_DIM = 0xFFA7ADC2;
    public static final int TEXT_FAINT = 0xFF6F7488;
    public static final int PANEL = 0xF0181A22;
    public static final int PANEL_LIGHT = 0x28FFFFFF;

    private Ui() {
    }

    /**
     * Draws the current album cover into a square, or returns {@code false} when no cover is loaded
     * (callers then fall back to the drawn vinyl placeholder).
     */
    public static boolean cover(GuiGraphicsExtractor graphics, int x, int y, int size) {
        if (!dev.musiclink.cover.CoverTexture.sync()) {
            return false;
        }
        graphics.blit(dev.musiclink.cover.CoverTexture.id(), x, y, x + size, y + size, 0.0F, 1.0F, 0.0F, 1.0F);
        return true;
    }

    /** Filled circle (used for the vinyl placeholder). */
    public static void disc(GuiGraphicsExtractor graphics, int centerX, int centerY, int radius, int color) {
        for (int dy = -radius; dy <= radius; dy++) {
            int half = (int) Math.sqrt((double) radius * radius - (double) dy * dy);
            if (half <= 0) {
                continue;
            }
            graphics.fill(centerX - half, centerY + dy, centerX + half, centerY + dy + 1, color);
        }
    }

    /** A tiny eighth note, drawn from rectangles and a disc. */
    public static void note(GuiGraphicsExtractor graphics, int x, int y, int size, int color) {
        int headRadius = Math.max(2, size / 4);
        int stemHeight = size;
        int headY = y + stemHeight - headRadius;
        disc(graphics, x + headRadius, headY, headRadius, color);
        graphics.fill(x + headRadius * 2, y, x + headRadius * 2 + 1, headY, color);
        graphics.fill(x + headRadius * 2 + 1, y, x + headRadius * 2 + headRadius + 2, y + 2, color);
    }

    /** Scrolling text clipped to {@code maxWidth}; falls back to a plain draw when it fits. */
    public static void marquee(GuiGraphicsExtractor graphics, Font font, Component text, int x, int y,
                               int maxWidth, int color) {
        int textWidth = font.width(text);
        if (textWidth <= maxWidth) {
            graphics.text(font, text, x, y, color);
            return;
        }
        int gap = 28;
        int cycle = textWidth + gap;
        long holdMillis = 1_400L;
        long scrollMillis = cycle * 32L;
        long elapsed = System.currentTimeMillis() % (holdMillis + scrollMillis);
        int offset = elapsed <= holdMillis ? 0 : (int) ((elapsed - holdMillis) / 32L);
        graphics.enableScissor(x, y - 1, x + maxWidth, y + font.lineHeight + 1);
        try {
            graphics.text(font, text, x - offset, y, color);
            graphics.text(font, text, x - offset + cycle, y, color);
        } finally {
            graphics.disableScissor();
        }
    }

    /** Draws a component centred on {@code centerX}. */
    public static void centered(GuiGraphicsExtractor graphics, Font font, Component text, int centerX,
                                int y, int color) {
        graphics.text(font, text, centerX - font.width(text) / 2, y, color);
    }

    /** Centred text with the vanilla drop shadow, for use on top of the world (transparent HUD). */
    public static void centeredShadow(GuiGraphicsExtractor graphics, Font font, Component text,
                                      int centerX, int y, int color) {
        graphics.text(font, text, centerX - font.width(text) / 2, y, color, true);
    }

    /** Truncates with {@code ...} when the text does not fit, never wider than {@code maxWidth}. */
    public static String fit(Font font, String text, int maxWidth) {
        if (text == null) {
            return "";
        }
        if (font.width(text) <= maxWidth) {
            return text;
        }
        int ellipsisWidth = font.width("...");
        return font.plainSubstrByWidth(text, Math.max(4, maxWidth - ellipsisWidth - 2)).trim() + "...";
    }

    /**
     * Greedy word wrap used for the lyric rows. Falls back to clipping the last line when the text
     * does not fit into {@code maxLines}.
     */
    public static java.util.List<String> wrap(Font font, String text, int maxWidth, int maxLines) {
        java.util.List<String> lines = new java.util.ArrayList<>(maxLines);
        String remaining = text == null ? "" : text.trim();
        while (!remaining.isEmpty() && lines.size() < maxLines) {
            if (font.width(remaining) <= maxWidth) {
                lines.add(remaining);
                remaining = "";
                break;
            }
            int cut = remaining.length();
            while (cut > 1 && font.width(remaining.substring(0, cut)) > maxWidth) {
                cut--;
            }
            int space = remaining.lastIndexOf(' ', cut);
            if (space > cut / 2) {
                cut = space;
            }
            lines.add(remaining.substring(0, cut).trim());
            remaining = remaining.substring(cut).trim();
        }
        if (!remaining.isEmpty() && !lines.isEmpty()) {
            int last = lines.size() - 1;
            lines.set(last, fit(font, lines.get(last) + " " + remaining, maxWidth));
        }
        return lines;
    }

    /**
     * Karaoke lines: the part that has already been sung is drawn in {@code playedColor}, the rest in
     * {@code unplayedColor}. {@code progress} is 0..1 across all lines together.
     */
    public static void karaokeLines(GuiGraphicsExtractor graphics, Font font, java.util.List<String> lines,
                                    int centerX, int y, int lineHeight, int maxWidth, double progress,
                                    int playedColor, int unplayedColor) {
        karaokeLines(graphics, font, lines, centerX, y, lineHeight, maxWidth, progress,
                playedColor, unplayedColor, false);
    }

    /**
     * Same as above, optionally with a drop shadow - needed when the HUD has no background and the
     * text floats directly over the world.
     */
    public static void karaokeLines(GuiGraphicsExtractor graphics, Font font, java.util.List<String> lines,
                                    int centerX, int y, int lineHeight, int maxWidth, double progress,
                                    int playedColor, int unplayedColor, boolean shadow) {
        if (lines == null || lines.isEmpty()) {
            return;
        }
        int total = 0;
        int[] widths = new int[lines.size()];
        for (int i = 0; i < lines.size(); i++) {
            widths[i] = font.width(lines.get(i));
            total += widths[i];
        }
        int playedPixels = (int) Math.round(total * Math.max(0, Math.min(1, progress)));

        int clipLeft = centerX - maxWidth / 2;
        graphics.enableScissor(clipLeft, y - 1, clipLeft + maxWidth, y + lines.size() * lineHeight + 1);
        try {
            int remaining = playedPixels;
            for (int i = 0; i < lines.size(); i++) {
                String line = lines.get(i);
                int playedWidth = Math.max(0, Math.min(widths[i], remaining));
                remaining -= widths[i];
                drawKaraokeLine(graphics, font, line, centerX - widths[i] / 2, y + i * lineHeight,
                        playedWidth, playedColor, unplayedColor, shadow);
            }
        } finally {
            graphics.disableScissor();
        }
    }

    private static void drawKaraokeLine(GuiGraphicsExtractor graphics, Font font, String line, int left, int y,
                                        int playedWidth, int playedColor, int unplayedColor, boolean shadow) {
        int split = 0;
        int consumed = 0;
        while (split < line.length()) {
            int codePoint = line.codePointAt(split);
            int charCount = Character.charCount(codePoint);
            int glyphWidth = font.width(line.substring(split, split + charCount));
            if (consumed + glyphWidth > playedWidth) {
                break;
            }
            consumed += glyphWidth;
            split += charCount;
        }
        if (shadow) {
            graphics.text(font, Component.literal(line), left + 1, y + 1, 0xB0000000);
        }
        if (split > 0) {
            graphics.text(font, Component.literal(line.substring(0, split)), left, y, playedColor);
        }
        if (split < line.length()) {
            graphics.text(font, Component.literal(line.substring(split)), left + consumed, y, unplayedColor);
        }
    }

    /** {@code 01:23} / {@code 1:02:03}. */
    public static String time(double seconds) {
        if (seconds < 0 || Double.isNaN(seconds) || Double.isInfinite(seconds)) {
            seconds = 0;
        }
        int total = (int) Math.floor(seconds);
        int hours = total / 3600;
        int minutes = (total % 3600) / 60;
        int secs = total % 60;
        if (hours > 0) {
            return String.format(Locale.ROOT, "%d:%02d:%02d", hours, minutes, secs);
        }
        return String.format(Locale.ROOT, "%d:%02d", minutes, secs);
    }

    /** {@code QQMusic.exe} -> {@code QQMusic}; long names are shortened for tiny buttons. */
    public static String shortApp(String app, int maxChars) {
        String name = app == null ? "" : app;
        int slash = Math.max(name.lastIndexOf('\\'), name.lastIndexOf('/'));
        if (slash >= 0) {
            name = name.substring(slash + 1);
        }
        if (name.toLowerCase(Locale.ROOT).endsWith(".exe")) {
            name = name.substring(0, name.length() - 4);
        }
        if (name.isEmpty()) {
            return "Media";
        }
        if (maxChars > 0 && name.length() > maxChars) {
            name = name.substring(0, Math.max(1, maxChars - 1)) + "…";
        }
        return name;
    }

    /** Colour used for the little backend status dot. */
    public static int statusColor(dev.musiclink.media.BackendStatus.State state) {
        return switch (state) {
            case ONLINE -> 0xFF63D68B;
            case KEYS_ONLY -> 0xFFFFC15E;
            case STARTING -> 0xFF6CB6FF;
            case UNSUPPORTED, ERROR -> 0xFFFF6B6B;
        };
    }

    /** Translation key for a backend status. */
    public static String statusKey(dev.musiclink.media.BackendStatus.State state) {
        return switch (state) {
            case ONLINE -> "musiclink.status.online";
            case KEYS_ONLY -> "musiclink.status.keys";
            case STARTING -> "musiclink.status.starting";
            case UNSUPPORTED -> "musiclink.status.unsupported";
            case ERROR -> "musiclink.status.error";
        };
    }
}
