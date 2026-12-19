package dev.musiclink.client.hud;

import dev.musiclink.client.ui.Ui;
import dev.musiclink.config.MusicLinkConfig;
import dev.musiclink.lyrics.LyricLine;
import dev.musiclink.lyrics.Lyrics;
import dev.musiclink.lyrics.LyricsService;
import dev.musiclink.media.MediaController;
import dev.musiclink.media.MediaSession;
import dev.musiclink.media.MediaSnapshot;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElement;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.List;

/**
 * Now-playing card: title, artist and the current lyric line, where the part that has already been
 * sung is bright and the rest is dimmed.
 *
 * <p>Two behaviours keep it usable on any setup:</p>
 * <ul>
 *   <li><b>Anti-occlusion</b> - the card is registered after every vanilla HUD element (so it is
 *       drawn last), and it moves out of the hotbar / effect icons / chat when
 *       {@code hud.avoidOverlap} is on. With {@code hud.corner = "AUTO"} it always picks a free
 *       corner.</li>
 *   <li><b>Window aware</b> - width and height are derived from the current GUI size every frame,
 *       the lyric wraps, and the card is clamped inside the screen. A tiny GUI drops the lyric row
 *       instead of overflowing.</li>
 * </ul>
 */
public final class NowPlayingHud implements HudElement {

    private static final int MAX_WIDTH = 300;
    private static final int MIN_WIDTH = 150;
    private static final int PADDING = 9;
    private static final int HEIGHT_PLAIN = 32;
    private static final int HEIGHT_ONE_LINE = 46;
    private static final int HEIGHT_TWO_LINES = 56;
    private static final int LINE_HEIGHT = 10;
    private static final int PLAYED = 0xFFFFFFFF;
    private static final int UNPLAYED = 0xFF7C8298;
    private static final int STRIP_PLAYED = 0xFFFFFFFF;
    private static final int STRIP_UNPLAYED = 0xFFC2C8D8;

    /** Everything needed to draw one frame; computed once per frame (or twice with the preview). */
    private record Card(int width, int height, List<String> lines, double progress, Component status) {
    }


    @Override
    public void extractRenderState(GuiGraphicsExtractor graphics, DeltaTracker deltaTracker) {
        MusicLinkConfig config = MusicLinkConfig.get();
        if (!config.hud.enabled) {
            return;
        }
        Minecraft client = Minecraft.getInstance();
        if (client == null || client.gui.screen() != null) {
            return;
        }
        if (client.gui.hud.getDebugOverlay().showDebugScreen() || client.gui.hud.isHidden()) {
            return; // F3 / F1 already fill the screen
        }
        MediaSnapshot snapshot = MediaController.get().snapshot();
        MediaSession session = snapshot.current();
        if (session == null) {
            return;
        }
        draw(graphics, client.font, snapshot, session, config);
    }

    /** Draws the card exactly like in game; used by the {@code -Dmusiclink.hudPreview} hook. */
    public static void renderPreview(GuiGraphicsExtractor graphics, Font font) {
        MediaSnapshot snapshot = MediaController.get().snapshot();
        MediaSession session = snapshot.current();
        if (session == null) {
            return;
        }
        draw(graphics, font, snapshot, session, MusicLinkConfig.get());
    }

    private static void draw(GuiGraphicsExtractor graphics, Font font, MediaSnapshot snapshot,
                             MediaSession session, MusicLinkConfig config) {
        if (HudPlacement.isAboveHotbar(config.hud.corner)) {
            drawStrip(graphics, font, snapshot, session, config);
            return;
        }
        Card card = build(graphics, font, snapshot, session, config);
        int[] position = place(graphics, config, card.width(), card.height());
        position = HudPlacement.clampInside(new int[]{position[0], position[1] + config.hud.offsetY},
                card.width(), card.height(), graphics.guiWidth(), graphics.guiHeight(),
                Math.max(0, Math.min(16, config.hud.margin)));
        render(graphics, font, session, position[0], position[1], card);
    }

    /**
     * Fully transparent style: just the track (and optionally the karaoke line) floating right above
     * the hotbar, with a drop shadow instead of a background.
     */
    private static void drawStrip(GuiGraphicsExtractor graphics, Font font, MediaSnapshot snapshot,
                                  MediaSession session, MusicLinkConfig config) {
        int guiWidth = graphics.guiWidth();
        int guiHeight = graphics.guiHeight();
        int maxWidth = Math.max(80, guiWidth - 24);

        String artist = session.displayArtist();
        String line = Ui.fit(font, artist.isEmpty()
                ? session.displayTitle()
                : session.displayTitle() + "  ·  " + artist, maxWidth);
        int textWidth = font.width(line);

        List<String> lyricLines = List.of();
        double progress = 0;
        if (config.lyrics.enabled) {
            LyricsService service = LyricsService.get();
            Lyrics lyrics = service.lyrics();
            if (!lyrics.isEmpty()) {
                long position = service.positionMs(snapshot.estimatedPosition());
                int index = lyrics.displayIndexAt(position);
                if (index >= 0 && !lyrics.lines().get(index).text().isEmpty()) {
                    LyricLine lyric = lyrics.lines().get(index);
                    long start = lyric.timeMs();
                    long end = lyrics.endOf(index, 6_000);
                    progress = end > start ? (position - start) / (double) (end - start) : 1.0;
                    lyricLines = Ui.wrap(font, lyric.text(), Math.min(maxWidth, 280), 1);
                }
            }
        }

        int lyricHeight = lyricLines.isEmpty() ? 0 : LINE_HEIGHT + 2;
        int height = lyricHeight + font.lineHeight;
        int y = HudPlacement.aboveHotbar(textWidth, height, guiWidth, guiHeight)[1] + config.hud.offsetY;
        y = Math.max(2, Math.min(guiHeight - height - 2, y));
        int centerX = guiWidth / 2;

        if (!lyricLines.isEmpty()) {
            Ui.karaokeLines(graphics, font, lyricLines, centerX, y, LINE_HEIGHT,
                    Math.min(maxWidth, 280), progress, STRIP_PLAYED, STRIP_UNPLAYED, true);
        }
        Ui.centeredShadow(graphics, font, Component.literal(line), centerX, y + lyricHeight, STRIP_PLAYED);
    }

    // ------------------------------------------------------------------ layout

    private static Card build(GuiGraphicsExtractor graphics, Font font, MediaSnapshot snapshot,
                              MediaSession session, MusicLinkConfig config) {
        int guiWidth = graphics.guiWidth();
        int guiHeight = graphics.guiHeight();
        int margin = Math.max(0, Math.min(16, config.hud.margin));

        int available = Math.max(MIN_WIDTH, guiWidth - 2 * margin);
        int maxWidth = Math.min(MAX_WIDTH, available);
        int desired = Math.max(font.width(session.displayTitle()), font.width(session.displayArtist()))
                + 2 * PADDING;
        int width = Math.max(Math.min(MIN_WIDTH, maxWidth), Math.min(desired, maxWidth));

        // very short windows lose the lyric row instead of pushing the card off screen
        boolean withLyrics = config.lyrics.enabled && guiHeight >= 190;
        if (!withLyrics) {
            return new Card(width, HEIGHT_PLAIN, List.of(), 0, null);
        }

        LyricsService service = LyricsService.get();
        Lyrics lyrics = service.lyrics();
        if (lyrics.instrumental()) {
            return new Card(width, HEIGHT_ONE_LINE, List.of(), 0,
                    Component.translatable("musiclink.hud.instrumental"));
        }
        if (lyrics.isEmpty()) {
            Component status = switch (service.status()) {
                case LOADING -> Component.translatable("musiclink.hud.loading");
                case ERROR -> Component.translatable("musiclink.hud.error");
                case DISABLED -> Component.translatable("musiclink.hud.disabled");
                default -> Component.translatable("musiclink.hud.no_lyrics");
            };
            return new Card(width, HEIGHT_ONE_LINE, List.of(), 0, status);
        }

        long position = service.positionMs(snapshot.estimatedPosition());
        int index = lyrics.displayIndexAt(position);
        if (index < 0) {
            return new Card(width, HEIGHT_ONE_LINE, List.of(), 0,
                    Component.translatable("musiclink.hud.no_lyrics"));
        }
        LyricLine line = lyrics.lines().get(index);
        if (line.text().isEmpty()) {
            return new Card(width, HEIGHT_ONE_LINE, List.of(), 0,
                    Component.translatable("musiclink.hud.no_lyrics"));
        }

        long start = line.timeMs();
        long end = lyrics.endOf(index, 6_000);
        double progress = end > start ? (position - start) / (double) (end - start) : 1.0;
        List<String> wrapped = Ui.wrap(font, line.text(), width - 2 * PADDING, 2);
        int height = wrapped.size() > 1 ? HEIGHT_TWO_LINES : HEIGHT_ONE_LINE;
        return new Card(width, height, wrapped, progress, null);
    }

    /** Chooses a corner that is not occupied, then clamps it inside the window. */
    private static int[] place(GuiGraphicsExtractor graphics, MusicLinkConfig config, int width, int height) {
        return HudPlacement.compute(
                config.hud.corner,
                config.hud.avoidOverlap,
                width,
                height,
                graphics.guiWidth(),
                graphics.guiHeight(),
                Math.max(0, Math.min(16, config.hud.margin)),
                occupied(graphics));
    }

    /** Regions taken by vanilla HUD elements that we can query. */
    private static List<HudPlacement.Rect> occupied(GuiGraphicsExtractor graphics) {
        int guiWidth = graphics.guiWidth();
        int guiHeight = graphics.guiHeight();
        List<HudPlacement.Rect> rects = new ArrayList<>(3);

        rects.add(HudPlacement.hotbar(guiWidth, guiHeight));
        rects.add(HudPlacement.statusBar(guiWidth, guiHeight));

        // chat occupies the bottom-left corner; the newest line would be hidden behind the card
        rects.add(new HudPlacement.Rect(0, guiHeight - 96, Math.max(120, guiWidth / 2), 96));

        Minecraft client = Minecraft.getInstance();
        LocalPlayer player = client == null ? null : client.player;
        if (player != null && !player.getActiveEffects().isEmpty()) {
            // status effect icons sit in the top-right corner
            rects.add(new HudPlacement.Rect(Math.max(0, guiWidth - 132), 6, 126, 112));
        }
        return rects;
    }

    // ----------------------------------------------------------------- drawing

    private static void render(GuiGraphicsExtractor graphics, Font font, MediaSession session,
                               int x, int y, Card card) {
        int width = card.width();
        int height = card.height();
        int alpha = (int) Math.round(MusicLinkConfig.get().hud.opacity * 255);

        graphics.fill(x, y, x + width, y + height, (alpha << 24) | 0x14161C);
        graphics.fill(x, y, x + 2, y + height, Ui.ACCENT);

        // the panel scrolls long titles; the corner card stays still and simply truncates
        graphics.text(font, Component.literal(Ui.fit(font, session.displayTitle(), width - 2 * PADDING)),
                x + PADDING, y + 5, Ui.TEXT);
        graphics.text(font, Component.literal(Ui.fit(font, session.displayArtist(), width - 2 * PADDING)),
                x + PADDING, y + 17, Ui.TEXT_DIM);

        if (card.status() != null) {
            Ui.centered(graphics, font, card.status(), x + width / 2, y + 30, Ui.TEXT_FAINT);
        } else if (!card.lines().isEmpty()) {
            Ui.karaokeLines(graphics, font, card.lines(), x + width / 2, y + 30, LINE_HEIGHT,
                    width - 2 * PADDING, card.progress(), PLAYED, UNPLAYED);
        }
    }
}
