package dev.musiclink.media;

/**
 * Placeholder backend for platforms where SMTC and the Windows media keys do not exist.
 */
public final class UnsupportedBackend implements MediaBackend {

    private final BackendStatus status = new BackendStatus(BackendStatus.State.UNSUPPORTED,
            "当前系统没有可用的媒体控制接口（仅支持 Windows 10/11）");
    private volatile String targetApp = "";

    @Override
    public void start() {
    }

    @Override
    public void close() {
    }

    @Override
    public MediaSnapshot snapshot() {
        return MediaSnapshot.EMPTY;
    }

    @Override
    public BackendStatus status() {
        return status;
    }

    @Override
    public void send(MediaAction action) {
    }

    @Override
    public boolean seek(double seconds) {
        return false;
    }

    @Override
    public void setTargetApp(String app) {
        this.targetApp = app == null ? "" : app;
    }

    @Override
    public String targetApp() {
        return targetApp;
    }
}
