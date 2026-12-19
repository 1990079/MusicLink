package dev.musiclink.client;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.DoubleArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import dev.musiclink.client.ui.Ui;
import dev.musiclink.config.MusicLinkConfig;
import dev.musiclink.lyrics.LyricsService;
import dev.musiclink.media.BackendStatus;
import dev.musiclink.media.MediaAction;
import dev.musiclink.media.MediaApps;
import dev.musiclink.media.MediaController;
import dev.musiclink.media.MediaSession;
import dev.musiclink.media.MediaSnapshot;
import net.fabricmc.fabric.api.client.command.v2.ClientCommands;
import net.fabricmc.fabric.api.client.command.v2.FabricClientCommandSource;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.List;

/**
 * Client side {@code /musiclink} command: transport, seeking, volume, source selection and the HUD.
 */
public final class MusicLinkCommand {

    private MusicLinkCommand() {
    }

    public static void register(CommandDispatcher<FabricClientCommandSource> dispatcher) {
        dispatcher.register(ClientCommands.literal("musiclink")
                .executes(context -> status(context.getSource()))
                .then(ClientCommands.literal("status")
                        .executes(context -> status(context.getSource())))
                .then(ClientCommands.literal("panel")
                        .executes(context -> panel(context.getSource())))
                .then(ClientCommands.literal("play")
                        .executes(context -> send(context.getSource(), MediaAction.PLAY)))
                .then(ClientCommands.literal("pause")
                        .executes(context -> send(context.getSource(), MediaAction.PAUSE)))
                .then(ClientCommands.literal("toggle")
                        .executes(context -> send(context.getSource(), MediaAction.TOGGLE)))
                .then(ClientCommands.literal("next")
                        .executes(context -> send(context.getSource(), MediaAction.NEXT)))
                .then(ClientCommands.literal("prev")
                        .executes(context -> send(context.getSource(), MediaAction.PREVIOUS)))
                .then(ClientCommands.literal("seek")
                        .then(ClientCommands.argument("seconds", DoubleArgumentType.doubleArg(0))
                                .executes(context -> seek(context.getSource(),
                                        DoubleArgumentType.getDouble(context, "seconds")))))
                .then(ClientCommands.literal("vol")
                        .executes(context -> send(context.getSource(), MediaAction.VOLUME_UP))
                        .then(ClientCommands.literal("up")
                                .executes(context -> send(context.getSource(), MediaAction.VOLUME_UP)))
                        .then(ClientCommands.literal("down")
                                .executes(context -> send(context.getSource(), MediaAction.VOLUME_DOWN)))
                        .then(ClientCommands.literal("mute")
                                .executes(context -> send(context.getSource(), MediaAction.MUTE))))
                .then(ClientCommands.literal("source")
                        .executes(context -> source(context.getSource(), ""))
                        .then(ClientCommands.argument("app", StringArgumentType.greedyString())
                                .executes(context -> source(context.getSource(),
                                        StringArgumentType.getString(context, "app")))))
                .then(ClientCommands.literal("hud")
                        .executes(context -> hud(context.getSource(), null))
                        .then(ClientCommands.literal("on")
                                .executes(context -> hud(context.getSource(), true)))
                        .then(ClientCommands.literal("off")
                                .executes(context -> hud(context.getSource(), false)))
                        .then(ClientCommands.literal("corner")
                                .executes(context -> hudCorner(context.getSource()))))
                .then(ClientCommands.literal("lyrics")
                        .executes(context -> lyrics(context.getSource(), null))
                        .then(ClientCommands.literal("on")
                                .executes(context -> lyrics(context.getSource(), true)))
                        .then(ClientCommands.literal("off")
                                .executes(context -> lyrics(context.getSource(), false)))));
    }

    private static int status(FabricClientCommandSource source) {
        MediaSnapshot snapshot = MediaController.get().snapshot();
        MediaSession session = snapshot.current();
        BackendStatus status = MediaController.get().status();

        if (session == null) {
            source.sendFeedback(Component.translatable("musiclink.command.no_session"));
        } else {
            source.sendFeedback(Component.translatable("musiclink.command.now_playing",
                    session.displayTitle(), session.displayArtist()));
            source.sendFeedback(Component.translatable("musiclink.command.progress",
                    Ui.time(snapshot.estimatedPosition()), Ui.time(session.duration()), session.displayApp()));
        }
        source.sendFeedback(Component.translatable("musiclink.command.backend",
                Component.translatable(Ui.statusKey(status.state()))));
        LyricsService lyricsService = LyricsService.get();
        switch (lyricsService.status()) {
            case READY -> source.sendFeedback(lyricsService.lyrics().instrumental()
                    ? Component.translatable("musiclink.command.lyrics_instrumental")
                    : Component.translatable("musiclink.command.lyrics_ready",
                    lyricsService.lyrics().lines().size(), lyricsService.detail()));
            case LOADING -> source.sendFeedback(Component.translatable("musiclink.command.lyrics_loading"));
            case ERROR -> source.sendFeedback(Component.translatable("musiclink.command.lyrics_error",
                    lyricsService.detail()));
            case DISABLED -> source.sendFeedback(Component.translatable("musiclink.command.lyrics_disabled"));
            default -> source.sendFeedback(Component.translatable("musiclink.command.lyrics_none"));
        }
        if (!snapshot.sessions().isEmpty()) {
            List<String> apps = new ArrayList<>();
            for (MediaSession entry : snapshot.sessions()) {
                String name = entry.displayApp();
                if (!apps.contains(name)) {
                    apps.add(name);
                }
            }
            source.sendFeedback(Component.translatable("musiclink.command.sources",
                    String.join(", ", apps)));
        }
        return 1;
    }

    private static int panel(FabricClientCommandSource source) {
        Minecraft client = source.getClient();
        client.setScreenAndShow(new MusicPanelScreen(client.gui.screen()));
        return 1;
    }

    private static int send(FabricClientCommandSource source, MediaAction action) {
        MediaController.get().perform(action);
        source.sendFeedback(Component.translatable("musiclink.command.sent",
                Component.translatable(actionKey(action))));
        return 1;
    }

    private static int seek(FabricClientCommandSource source, double seconds) {
        MediaController.get().seek(seconds);
        source.sendFeedback(Component.translatable("musiclink.command.seeked", Ui.time(seconds)));
        return 1;
    }

    private static int source(FabricClientCommandSource source, String app) {
        MediaSnapshot snapshot = MediaController.get().snapshot();
        if (app == null || app.isBlank() || app.equalsIgnoreCase("auto")) {
            MediaController.get().selectApp("");
            MusicLinkConfig.get().media.targetApp = "";
            MusicLinkConfig.save();
            source.sendFeedback(Component.translatable("musiclink.command.source_now",
                    Component.translatable("musiclink.panel.auto")));
            return 1;
        }
        String wanted = app.trim();
        // exact matches first (raw id or friendly name), then a partial-match pass, so typing
        // "QQ" or "网易云" picks the right session even though the real ids are long paths/package ids.
        MediaSession match = null;
        for (MediaSession session : snapshot.sessions()) {
            if (session.app().equalsIgnoreCase(wanted) || session.displayApp().equalsIgnoreCase(wanted)) {
                match = session;
                break;
            }
        }
        if (match == null) {
            for (MediaSession session : snapshot.sessions()) {
                if (MediaApps.matches(session.app(), wanted)) {
                    match = session;
                    break;
                }
            }
        }
        if (match != null) {
            MediaController.get().selectApp(match.app());
            MusicLinkConfig.get().media.targetApp = match.app();
            MusicLinkConfig.save();
            source.sendFeedback(Component.translatable("musiclink.command.source_now",
                    match.displayApp()));
            return 1;
        }
        source.sendError(Component.translatable("musiclink.command.source_missing", wanted));
        return 0;
    }

    private static int hud(FabricClientCommandSource source, Boolean enabled) {
        MusicLinkConfig config = MusicLinkConfig.get();
        if (enabled != null) {
            config.hud.enabled = enabled;
        } else {
            config.hud.enabled = !config.hud.enabled;
        }
        MusicLinkConfig.save();
        source.sendFeedback(Component.translatable("musiclink.command.hud_now",
                Component.translatable(config.hud.enabled
                        ? "musiclink.command.on" : "musiclink.command.off"),
                config.hud.corner));
        return 1;
    }

    private static int hudCorner(FabricClientCommandSource source) {
        String corner = MusicLinkConfig.get().cycleCorner();
        source.sendFeedback(Component.translatable("musiclink.command.hud_corner", corner));
        return 1;
    }

    private static int lyrics(FabricClientCommandSource source, Boolean enabled) {
        boolean value = enabled != null ? HudOptions.setLyrics(enabled) : HudOptions.toggleLyrics();
        source.sendFeedback(Component.translatable("musiclink.command.lyrics_now",
                Component.translatable(value ? "musiclink.command.on" : "musiclink.command.off")));
        return 1;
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
