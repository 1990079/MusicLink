package dev.musiclink.media;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.util.ArrayList;
import java.util.List;

/**
 * Immutable snapshot of everything the media bridge reported, plus the moment it arrived.
 * UI code only ever reads one of these, so there is no locking in the render path.
 */
public record MediaSnapshot(List<MediaSession> sessions, String targetApp, long receivedAtMillis,
                            boolean bridgeOnline, String error) {

    public static final MediaSnapshot EMPTY = new MediaSnapshot(List.of(), "", 0L, false, "");

    public MediaSnapshot {
        sessions = sessions == null ? List.of() : List.copyOf(sessions);
        targetApp = targetApp == null ? "" : targetApp;
        error = error == null ? "" : error;
    }

    public boolean hasSession() {
        return !sessions.isEmpty();
    }

    /**
     * The session the UI is about: the explicitly selected app when it is still around, otherwise
     * something that is playing, otherwise anything paused, otherwise the first session.
     */
    public MediaSession current() {
        if (sessions.isEmpty()) {
            return null;
        }
        if (!targetApp.isEmpty()) {
            // A player can publish more than one session (a browser with several windows, for
            // example): prefer the one that is actually playing, otherwise the first match.
            MediaSession quiet = null;
            for (MediaSession session : sessions) {
                if (session.app().equalsIgnoreCase(targetApp)) {
                    if (session.status() == PlaybackStatus.PLAYING) {
                        return session;
                    }
                    if (quiet == null) {
                        quiet = session;
                    }
                }
            }
            if (quiet != null) {
                return quiet;
            }
        }
        for (MediaSession session : sessions) {
            if (session.status() == PlaybackStatus.PLAYING) {
                return session;
            }
        }
        for (MediaSession session : sessions) {
            if (session.status() == PlaybackStatus.PAUSED) {
                return session;
            }
        }
        return sessions.get(0);
    }

    public boolean isPlaying() {
        MediaSession session = current();
        return session != null && session.status().isPlaying();
    }

    /** Playback position extrapolated from the last poll, so the progress bar moves smoothly. */
    public double estimatedPosition() {
        MediaSession session = current();
        if (session == null) {
            return 0;
        }
        double position = session.position();
        if (session.status().isPlaying() && receivedAtMillis > 0) {
            position += (System.currentTimeMillis() - receivedAtMillis) / 1000.0;
        }
        if (session.duration() > 0) {
            position = Math.min(position, session.duration());
        }
        return Math.max(0, position);
    }

    public double progress() {
        MediaSession session = current();
        if (session == null || session.duration() <= 0) {
            return 0;
        }
        return Math.max(0, Math.min(1, estimatedPosition() / session.duration()));
    }

    public MediaSnapshot withTarget(String app) {
        return new MediaSnapshot(sessions, app, receivedAtMillis, bridgeOnline, error);
    }

    /** Parses the JSON document written by {@code smtc-bridge.ps1}. */
    public static MediaSnapshot fromBridgeJson(String json, long receivedAtMillis, String targetApp) {
        JsonObject root = JsonParser.parseString(json).getAsJsonObject();
        boolean ok = !root.has("ok") || root.get("ok").getAsBoolean();
        String error = root.has("error") && !root.get("error").isJsonNull()
                ? root.get("error").getAsString() : "";

        List<MediaSession> sessions = new ArrayList<>();
        JsonElement element = root.get("sessions");
        if (element != null && element.isJsonArray()) {
            JsonArray array = element.getAsJsonArray();
            for (JsonElement entry : array) {
                if (!entry.isJsonObject()) {
                    continue;
                }
                JsonObject object = entry.getAsJsonObject();
                sessions.add(new MediaSession(
                        string(object, "app"),
                        string(object, "title"),
                        string(object, "artist"),
                        string(object, "album"),
                        PlaybackStatus.parse(string(object, "status")),
                        number(object, "pos"),
                        number(object, "dur")));
            }
        }
        return new MediaSnapshot(sessions, targetApp, receivedAtMillis, ok, error);
    }

    private static String string(JsonObject object, String key) {
        JsonElement element = object.get(key);
        return element == null || element.isJsonNull() ? "" : element.getAsString();
    }

    private static double number(JsonObject object, String key) {
        JsonElement element = object.get(key);
        if (element == null || element.isJsonNull()) {
            return 0;
        }
        try {
            return element.getAsDouble();
        } catch (RuntimeException e) {
            return 0;
        }
    }
}
