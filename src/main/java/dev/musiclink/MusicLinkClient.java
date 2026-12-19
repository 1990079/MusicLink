package dev.musiclink;

import com.mojang.blaze3d.platform.InputConstants;
import dev.musiclink.client.MusicLinkCommand;
import dev.musiclink.client.MusicPanelScreen;
import dev.musiclink.client.hud.NowPlayingHud;
import dev.musiclink.config.MusicLinkConfig;
import dev.musiclink.lyrics.LyricsService;
import dev.musiclink.media.MediaAction;
import dev.musiclink.media.MediaController;
import dev.musiclink.util.Log;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;

import java.nio.file.Path;

/**
 * Client entrypoint: starts the media backend, registers the keys, the HUD element and
 * {@code /musiclink}.
 */
public final class MusicLinkClient implements ClientModInitializer {

    private static final String AUTO_OPEN_PROPERTY = "musiclink.openPanel";
    private static final String HUD_PREVIEW_PROPERTY = "musiclink.hudPreview";

    private static KeyMapping.Category keyCategory;
    private static KeyMapping panelKey;
    private static KeyMapping hudKey;
    private static KeyMapping lyricsKey;
    private static KeyMapping transportKey;
    private static KeyMapping previousKey;
    private static KeyMapping nextKey;
    private static boolean autoOpenDone;
    private static int autoOpenTicks;

    @Override
    public void onInitializeClient() {
        MusicLinkConfig config = MusicLinkConfig.get();
        Path configDir = FabricLoader.getInstance().getConfigDir();
        MediaController.get().start(
                configDir.resolve("musiclink").resolve("bridge"),
                config.media.pollIntervalMs,
                config.media.volumeStep,
                config.media.targetApp);

        boolean lyricsEnabled = config.lyrics.enabled
                && !"off".equals(config.lyrics.provider)
                && !"none".equals(config.lyrics.provider);
        LyricsService.get().init(
                configDir.resolve("musiclink").resolve("lyrics"),
                lyricsEnabled,
                config.lyrics.provider,
                config.lyrics.timeoutMs,
                config.lyrics.offsetMs);

        boolean coverEnabled = config.cover.enabled
                && !"off".equals(config.cover.provider)
                && !"none".equals(config.cover.provider);
        dev.musiclink.cover.CoverService.get().init(
                configDir.resolve("musiclink").resolve("covers"),
                configDir.resolve("musiclink").resolve("bridge"),
                coverEnabled,
                config.cover.online,
                config.cover.provider,
                config.cover.timeoutMs);

        // Own category so the binds sit together in Options -> Controls -> Key Binds and every
        // action can be rebound (or cleared) exactly like a vanilla key.
        keyCategory = KeyMapping.Category.register(
                Identifier.fromNamespaceAndPath("musiclink", "main"));
        panelKey = registerKey("key.musiclink.panel", InputConstants.KEY_M);
        hudKey = registerKey("key.musiclink.hud", InputConstants.KEY_H);
        lyricsKey = registerKey("key.musiclink.lyrics", InputConstants.UNKNOWN.getValue());
        transportKey = registerKey("key.musiclink.play_pause", InputConstants.UNKNOWN.getValue());
        previousKey = registerKey("key.musiclink.previous", InputConstants.UNKNOWN.getValue());
        nextKey = registerKey("key.musiclink.next", InputConstants.UNKNOWN.getValue());

        ClientTickEvents.END_CLIENT_TICK.register(MusicLinkClient::onEndTick);
        ClientCommandRegistrationCallback.EVENT.register((dispatcher, context) -> MusicLinkCommand.register(dispatcher));
        // attach after the last vanilla HUD element so the card is drawn on top of the hotbar/chat
        HudElementRegistry.attachElementAfter(VanillaHudElements.SUBTITLES,
                Identifier.fromNamespaceAndPath("musiclink", "now_playing"), new NowPlayingHud());
        ClientLifecycleEvents.CLIENT_STOPPING.register(client -> {
            MediaController.get().shutdown();
            LyricsService.get().close();
        });

        // -Dmusiclink.hudPreview=true draws the card on top of any screen (title screen included),
        // which is how the README screenshots were taken without entering a world.
        if (System.getProperty(HUD_PREVIEW_PROPERTY) != null) {
            ScreenEvents.AFTER_INIT.register((client, screen, scaledWidth, scaledHeight) ->
                    ScreenEvents.afterExtract(screen).register((ignored, graphics, mouseX, mouseY, tickDelta) ->
                            NowPlayingHud.renderPreview(graphics, client.font)));
            Log.info("HUD preview enabled by -D{}", HUD_PREVIEW_PROPERTY);
        }

        Log.info("MusicLink ready: M opens the panel, H toggles the HUD; every action can be rebound "
                + "in Options -> Controls -> Key Binds (category MusicLink)");
    }

    /** Registers one rebindable action; {@code defaultKey} -1 leaves it unbound by default. */
    private static KeyMapping registerKey(String name, int defaultKey) {
        return KeyMappingHelper.registerKeyMapping(new KeyMapping(
                name, InputConstants.Type.KEYBOARD, defaultKey, keyCategory));
    }

    private static void onEndTick(Minecraft client) {
        while (panelKey != null && panelKey.consumeClick()) {
            openPanel(client);
        }
        while (hudKey != null && hudKey.consumeClick()) {
            toggleHud(client);
        }
        while (lyricsKey != null && lyricsKey.consumeClick()) {
            boolean enabled = dev.musiclink.client.HudOptions.toggleLyrics();
            notify(client, Component.translatable("musiclink.command.lyrics_now",
                    Component.translatable(enabled
                            ? "musiclink.command.on" : "musiclink.command.off")));
        }
        while (transportKey != null && transportKey.consumeClick()) {
            send(client, MediaAction.TOGGLE);
        }
        while (previousKey != null && previousKey.consumeClick()) {
            send(client, MediaAction.PREVIOUS);
        }
        while (nextKey != null && nextKey.consumeClick()) {
            send(client, MediaAction.NEXT);
        }
        LyricsService.get().update(MediaController.get().snapshot().current());
        dev.musiclink.cover.CoverService.get().update(MediaController.get().snapshot().current());
        if (!autoOpenDone && System.getProperty(AUTO_OPEN_PROPERTY) != null) {
            autoOpenTicks++;
            // wait for a world when one is being loaded, otherwise fall back to the title screen
            if (autoOpenTicks > 40 && (client.level != null || autoOpenTicks > 400)) {
                autoOpenDone = true;
                Log.info("Opening the music panel because -D{} is set", AUTO_OPEN_PROPERTY);
                openPanel(client);
            }
        }
    }

    private static void openPanel(Minecraft client) {
        if (client == null || client.gui.screen() instanceof MusicPanelScreen) {
            return;
        }
        client.setScreenAndShow(new MusicPanelScreen(client.gui.screen()));
    }

    private static void toggleHud(Minecraft client) {
        boolean enabled = dev.musiclink.client.HudOptions.toggleHud();
        notify(client, Component.translatable("musiclink.command.hud_now",
                Component.translatable(enabled
                        ? "musiclink.command.on" : "musiclink.command.off"),
                MusicLinkConfig.get().hud.corner));
    }

    private static void send(Minecraft client, MediaAction action) {
        MediaController.get().perform(action);
        notify(client, Component.translatable("musiclink.command.sent",
                Component.translatable(actionKey(action))));
    }

    /** Overlay feedback; silently skipped on the title screen where there is no player. */
    private static void notify(Minecraft client, Component message) {
        if (client != null && client.player != null) {
            client.player.sendOverlayMessage(message);
        }
    }

    private static String actionKey(MediaAction action) {
        return switch (action) {
            case TOGGLE -> "musiclink.action.toggle";
            case PLAY -> "musiclink.action.play";
            case PAUSE -> "musiclink.action.pause";
            case NEXT -> "musiclink.action.next";
            case PREVIOUS -> "musiclink.action.previous";
            case VOLUME_UP -> "musiclink.action.volume_up";
            case VOLUME_DOWN -> "musiclink.action.volume_down";
            case MUTE -> "musiclink.action.mute";
        };
    }
}
