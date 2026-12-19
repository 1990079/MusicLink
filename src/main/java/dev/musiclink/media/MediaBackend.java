package dev.musiclink.media;

/**
 * Something that can report and control the media sessions of the operating system.
 */
public interface MediaBackend extends AutoCloseable {

    /** Starts any background machinery. Must return quickly. */
    void start();

    /** Stops background machinery and releases OS resources. */
    @Override
    void close();

    /** Latest state; never {@code null}, may be {@link MediaSnapshot#EMPTY}. */
    MediaSnapshot snapshot();

    BackendStatus status();

    /** Queues a transport command. */
    void send(MediaAction action);

    /**
     * Changes the master volume by {@code deltaPercent}, where 1 means one percent.
     *
     * <p>Volume belongs to the audio endpoint, not to a media session, so backends that can
     * reach it should handle the request themselves instead of relying on media keys.</p>
     *
     * @return {@code true} when this backend took care of the request
     */
    default boolean changeVolume(int deltaPercent) {
        return false;
    }

    /** Seeks the current session; returns {@code false} when the backend cannot seek. */
    boolean seek(double seconds);

    /** Pins the backend to one application (empty string = follow whatever is playing). */
    void setTargetApp(String app);

    String targetApp();
}
