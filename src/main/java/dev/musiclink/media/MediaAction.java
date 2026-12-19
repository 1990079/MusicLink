package dev.musiclink.media;

/**
 * A transport action the player can trigger from Minecraft.
 */
public enum MediaAction {
    TOGGLE("toggle"),
    PLAY("play"),
    PAUSE("pause"),
    NEXT("next"),
    PREVIOUS("prev"),
    VOLUME_UP("volume-up"),
    VOLUME_DOWN("volume-down"),
    MUTE("mute");

    private final String id;

    MediaAction(String id) {
        this.id = id;
    }

    /** Identifier used in the JSON command files and in {@code /musiclink} feedback. */
    public String id() {
        return id;
    }

    public boolean isVolume() {
        return this == VOLUME_UP || this == VOLUME_DOWN || this == MUTE;
    }
}
