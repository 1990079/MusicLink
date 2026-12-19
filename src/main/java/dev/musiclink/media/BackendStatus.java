package dev.musiclink.media;

/**
 * Health of the media backend.
 *
 * @param state  coarse state used by the UI
 * @param detail technical detail for tooltips / logs
 */
public record BackendStatus(State state, String detail) {

    public enum State {
        /** The SMTC bridge is starting up. */
        STARTING,
        /** SMTC metadata + control are available. */
        ONLINE,
        /** SMTC is unavailable and only media keys can be sent. */
        KEYS_ONLY,
        /** Not running on Windows. */
        UNSUPPORTED,
        /** Something went wrong; see {@link #detail()}. */
        ERROR
    }

    public BackendStatus {
        detail = detail == null ? "" : detail;
    }

    public boolean usesSmtc() {
        return state == State.ONLINE;
    }

    public static BackendStatus starting() {
        return new BackendStatus(State.STARTING, "正在连接 Windows 媒体会话…");
    }
}
