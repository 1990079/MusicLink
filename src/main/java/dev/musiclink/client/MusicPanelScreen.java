package dev.musiclink.client;

import dev.musiclink.client.ui.Ui;
import dev.musiclink.client.widget.GlassButton;
import dev.musiclink.client.widget.SeekBar;
import dev.musiclink.client.widget.TransportButton;
import dev.musiclink.config.MusicLinkConfig;
import dev.musiclink.media.BackendStatus;
import dev.musiclink.media.MediaAction;
import dev.musiclink.media.MediaApps;
import dev.musiclink.media.MediaController;
import dev.musiclink.media.MediaSession;
import dev.musiclink.media.MediaSnapshot;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.List;

/**
 * The in-game music panel: now playing info, a seek bar, transport buttons and volume keys.
 *
 * <p>Rendering happens in two phases in 26.3: {@link #extractBackground} paints the card (before the
 * widgets), {@link #extractRenderState} paints the text on top of them.</p>
 */
public final class MusicPanelScreen extends Screen {

    private static final int PANEL_WIDTH = 380;
    private static final int PANEL_HEIGHT = 232;
    private static final int PADDING = 14;
    private static final int TEXT_LEFT = 88;

    private final Screen parent;
    private int left;
    private int top;

    private SeekBar seekBar;
    private TransportButton playPauseButton;
    private GlassButton sourceButton;
    private GlassButton hudButton;
    private GlassButton lyricsButton;

    public MusicPanelScreen(Screen parent) {
        super(Component.translatable("musiclink.panel.title"));
        this.parent = parent;
    }

    @Override
    protected void init() {
        MediaController controller = MediaController.get();
        this.left = (this.width - PANEL_WIDTH) / 2;
        this.top = (this.height - PANEL_HEIGHT) / 2;

        this.seekBar = addRenderableWidget(new SeekBar(
                left + PADDING, top + 102, PANEL_WIDTH - PADDING * 2, 12,
                () -> {
                    MediaSession session = controller.snapshot().current();
                    return session == null ? 0 : session.duration();
                },
                () -> controller.snapshot().estimatedPosition(),
                controller::seek));

        int transportY = top + 134;
        int centerX = left + PANEL_WIDTH / 2;
        addRenderableWidget(new TransportButton(centerX - 78, transportY, 30, 24,
                () -> TransportButton.Icon.PREVIOUS, () -> controller.perform(MediaAction.PREVIOUS)));
        this.playPauseButton = addRenderableWidget(new TransportButton(centerX - 22, transportY - 1, 44, 26,
                () -> controller.snapshot().isPlaying() ? TransportButton.Icon.PAUSE : TransportButton.Icon.PLAY,
                () -> controller.perform(MediaAction.TOGGLE)));
        addRenderableWidget(new TransportButton(centerX + 48, transportY, 30, 24,
                () -> TransportButton.Icon.NEXT, () -> controller.perform(MediaAction.NEXT)));

        int rowY = top + 170;
        int buttonWidth = 66;
        int gap = 4;
        int rowLeft = left + (PANEL_WIDTH - (buttonWidth * 5 + gap * 4)) / 2;

        addRenderableWidget(new GlassButton(rowLeft, rowY, buttonWidth, 20,
                Component.translatable("musiclink.panel.vol_down"),
                () -> controller.perform(MediaAction.VOLUME_DOWN)));
        addRenderableWidget(new GlassButton(rowLeft + buttonWidth + gap, rowY, buttonWidth, 20,
                Component.translatable("musiclink.panel.mute"),
                () -> controller.perform(MediaAction.MUTE)));
        addRenderableWidget(new GlassButton(rowLeft + (buttonWidth + gap) * 2, rowY, buttonWidth, 20,
                Component.translatable("musiclink.panel.vol_up"),
                () -> controller.perform(MediaAction.VOLUME_UP)));
        this.sourceButton = addRenderableWidget(new GlassButton(
                rowLeft + (buttonWidth + gap) * 3, rowY, buttonWidth, 20, sourceLabel(), this::cycleSource));
        this.sourceButton.setTooltip(Tooltip.create(Component.translatable("musiclink.panel.source_tip")));
        this.hudButton = addRenderableWidget(new GlassButton(
                rowLeft + (buttonWidth + gap) * 4, rowY, buttonWidth, 20, hudLabel(), this::toggleHud));
        this.lyricsButton = addRenderableWidget(new GlassButton(
                left + PANEL_WIDTH - PADDING - 58, top + 5, 58, 16, lyricsLabel(), this::toggleLyrics));

        addRenderableWidget(new GlassButton(left + PANEL_WIDTH - PADDING - 48, top + PANEL_HEIGHT - 26, 48, 18,
                Component.translatable("musiclink.panel.close"), this::onClose));

        updateWidgetStates();
    }

    @Override
    public void tick() {
        super.tick();
        updateWidgetStates();
    }

    private void updateWidgetStates() {
        MediaSnapshot snapshot = MediaController.get().snapshot();
        boolean hasSession = snapshot.current() != null;
        if (this.seekBar != null) {
            this.seekBar.active = hasSession;
        }
        if (this.playPauseButton != null) {
            this.playPauseButton.active = hasSession;
        }
        if (this.sourceButton != null) {
            // Even with a single session the button stays usable when a player is pinned: clicking
            // it goes back to "automatic", which is the only way out if that player was closed.
            this.sourceButton.active = snapshot.sessions().size() > 1
                    || !MediaController.get().targetApp().isEmpty();
            this.sourceButton.setMessage(sourceLabel());
        }
        if (this.hudButton != null) {
            this.hudButton.setMessage(hudLabel());
        }
        if (this.lyricsButton != null) {
            this.lyricsButton.setMessage(lyricsLabel());
        }
    }

    private Component lyricsLabel() {
        return Component.translatable(HudOptions.lyricsEnabled()
                ? "musiclink.panel.lyrics_on" : "musiclink.panel.lyrics_off");
    }

    private void toggleLyrics() {
        HudOptions.toggleLyrics();
        if (this.lyricsButton != null) {
            this.lyricsButton.setMessage(lyricsLabel());
        }
    }

    /**
     * The source button shows only the player name (fitted to the button width) so long ids such
     * as {@code SpotifyAB.SpotifyMusic_zpdnekdrzrea0!Spotify} never reach the UI; the full meaning
     * is in the tooltip.
     */
    private Component sourceLabel() {
        String target = MediaController.get().targetApp();
        String label = target.isEmpty()
                ? Component.translatable("musiclink.panel.auto").getString()
                : MediaApps.displayName(target);
        return Component.literal(this.font == null ? label : Ui.fit(this.font, label, 58));
    }

    private Component hudLabel() {
        return Component.translatable(MusicLinkConfig.get().hud.enabled
                ? "musiclink.panel.hud_on" : "musiclink.panel.hud_off");
    }

    private void toggleHud() {
        HudOptions.toggleHud();
        if (this.hudButton != null) {
            this.hudButton.setMessage(hudLabel());
        }
    }

    private void cycleSource() {
        MediaSnapshot snapshot = MediaController.get().snapshot();
        if (snapshot.sessions().isEmpty()) {
            return;
        }
        List<String> apps = new ArrayList<>();
        for (MediaSession session : snapshot.sessions()) {
            if (!apps.contains(session.app())) {
                apps.add(session.app());
            }
        }
        String current = MediaController.get().targetApp();
        int index = apps.indexOf(current);
        String next;
        if (index < 0) {
            next = apps.get(0);
        } else if (index + 1 >= apps.size()) {
            next = "";
        } else {
            next = apps.get(index + 1);
        }
        MediaController.get().selectApp(next);
        MusicLinkConfig.get().media.targetApp = next;
        MusicLinkConfig.save();
        if (this.sourceButton != null) {
            this.sourceButton.setMessage(sourceLabel());
        }
    }

    @Override
    public void extractBackground(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
        super.extractBackground(graphics, mouseX, mouseY, partialTick);

        int x1 = this.left;
        int y1 = this.top;
        int x2 = this.left + PANEL_WIDTH;
        int y2 = this.top + PANEL_HEIGHT;

        graphics.fill(x1 + 3, y1 + 4, x2 + 3, y2 + 4, 0x50000000);
        double opacity = Math.max(0.15, Math.min(1.0, MusicLinkConfig.get().panel.opacity));
        int panelColor = ((int) Math.round(opacity * 255) << 24) | (Ui.PANEL & 0x00FFFFFF);
        graphics.fill(x1, y1, x2, y2, panelColor);
        graphics.fill(x1, y1, x2, y1 + 1, 0x35FFFFFF);
        graphics.fill(x1, y2 - 1, x2, y2, 0x35FFFFFF);
        graphics.fill(x1, y1, x1 + 1, y2, 0x35FFFFFF);
        graphics.fill(x2 - 1, y1, x2, y2, 0x35FFFFFF);
        graphics.fill(x1, y1, x2, y1 + 2, Ui.ACCENT);

        int discX = x1 + 46;
        int discY = y1 + 66;
        Ui.disc(graphics, discX, discY, 30, 0xFF111219);
        if (!Ui.cover(graphics, discX - 27, discY - 27, 54)) {
            Ui.disc(graphics, discX, discY, 27, 0xFF23252F);
            Ui.disc(graphics, discX, discY, 22, 0xFF15161C);
            Ui.disc(graphics, discX, discY, 13, 0xFF2E2A44);
            Ui.disc(graphics, discX, discY, 5, Ui.ACCENT);
        }

        Ui.note(graphics, x2 - 30 - 58 - 8, y1 + 7, 12, Ui.ACCENT);
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
        super.extractRenderState(graphics, mouseX, mouseY, partialTick);

        MediaController controller = MediaController.get();
        MediaSnapshot snapshot = controller.snapshot();
        MediaSession session = snapshot.current();
        BackendStatus status = controller.status();

        graphics.text(this.font, Component.translatable("musiclink.panel.title"),
                left + PADDING, top + 8, Ui.TEXT);

        int textX = left + TEXT_LEFT;
        int textWidth = PANEL_WIDTH - TEXT_LEFT - PADDING;
        if (session == null) {
            graphics.text(this.font, Component.translatable("musiclink.panel.no_session"),
                    textX, top + 38, Ui.TEXT);
            graphics.text(this.font, Component.translatable("musiclink.panel.no_session_hint"),
                    textX, top + 54, Ui.TEXT_DIM);
        } else {
            Ui.marquee(graphics, this.font, Component.literal(session.displayTitle()),
                    textX, top + 34, textWidth, Ui.TEXT);
            Ui.marquee(graphics, this.font, Component.literal(session.displayArtist()),
                    textX, top + 50, textWidth, Ui.TEXT_DIM);
            if (!session.album().isEmpty()) {
                Ui.marquee(graphics, this.font, Component.literal(session.album()),
                        textX, top + 62, textWidth, Ui.TEXT_FAINT);
            }
            String source = session.displayApp();
            if (snapshot.sessions().size() > 1) {
                source = source + " · " + snapshot.sessions().size();
            }
            graphics.text(this.font, Component.literal(source), textX, top + 78, Ui.ACCENT_DIM);
        }

        String position = Ui.time(snapshot.estimatedPosition());
        String duration = Ui.time(session == null ? 0 : session.duration());
        graphics.text(this.font, position, left + PADDING, top + 118, Ui.TEXT_DIM);
        graphics.text(this.font, duration, left + PANEL_WIDTH - PADDING - this.font.width(duration),
                top + 118, Ui.TEXT_DIM);

        graphics.fill(left + PADDING, top + 208, left + PADDING + 4, top + 212,
                Ui.statusColor(status.state()));
        graphics.text(this.font, Component.translatable(Ui.statusKey(status.state())),
                left + PADDING + 8, top + 206, Ui.TEXT_FAINT);
        // keep the hint clear of the Done button in the bottom-right corner
        int hintLeft = left + PADDING + 8;
        int hintRight = left + PANEL_WIDTH - PADDING - 48 - 6;
        String hint = Component.translatable("musiclink.panel.hint").getString();
        graphics.text(this.font, Ui.fit(this.font, hint, hintRight - hintLeft),
                hintLeft, top + 217, 0xFF4A4E60);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    public void onClose() {
        if (this.minecraft != null) {
            this.minecraft.gui.setScreen(this.parent);
        }
    }
}
