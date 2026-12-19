package dev.musiclink.media;

import dev.musiclink.util.Log;

import java.nio.file.Path;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Entry point of the media layer.
 *
 * <p>Prefers the SMTC bridge (real metadata, per-app control, seeking) and degrades to plain media
 * keys when Windows refuses to cooperate. All OS calls happen on a single background thread so the
 * render thread never blocks on a PowerShell process or a native call.</p>
 */
public final class MediaController {

    private static final MediaController INSTANCE = new MediaController();

    public static MediaController get() {
        return INSTANCE;
    }

    private final ExecutorService worker = Executors.newSingleThreadExecutor(runnable -> {
        Thread thread = new Thread(runnable, "musiclink-media");
        thread.setDaemon(true);
        return thread;
    });

    private volatile MediaBackend backend;
    private volatile KeyBackend keys;
    private volatile boolean started;
    /** Percent per volume click; the media keys only come in 2% steps. */
    private volatile int volumeStep = 1;

    private MediaController() {
    }

    public synchronized void start(Path bridgeDir, int pollIntervalMs, int volumeStep, String targetApp) {
        if (started) {
            return;
        }
        started = true;
        this.volumeStep = Math.max(1, Math.min(20, volumeStep));
        this.keys = KeyBackend.create(this.volumeStep);

        if (!KeyBackend.isWindows()) {
            backend = new UnsupportedBackend();
            Log.info("MusicLink: no Windows media interface on {}", System.getProperty("os.name"));
            return;
        }

        SmtcBackend smtc = new SmtcBackend(bridgeDir, pollIntervalMs);
        smtc.setTargetApp(targetApp == null ? "" : targetApp);
        smtc.start();
        backend = smtc;
        Log.info("MusicLink: SMTC bridge starting in {}", bridgeDir);
    }

    public boolean isStarted() {
        return started;
    }

    public MediaSnapshot snapshot() {
        MediaBackend current = backend;
        return current == null ? MediaSnapshot.EMPTY : current.snapshot();
    }

    public BackendStatus status() {
        MediaBackend current = backend;
        if (current == null) {
            return new BackendStatus(BackendStatus.State.STARTING, "正在初始化媒体控制…");
        }
        BackendStatus raw = current.status();
        if (raw.state() == BackendStatus.State.ERROR && keys != null) {
            return new BackendStatus(BackendStatus.State.KEYS_ONLY, raw.detail());
        }
        return raw;
    }

    /** Only the SMTC bridge can move the playback position. */
    public boolean canSeek() {
        MediaBackend current = backend;
        return current != null && current.status().usesSmtc();
    }

    public void perform(MediaAction action) {
        if (action == null) {
            return;
        }
        worker.execute(() -> {
            KeyBackend keyBackend = keys;
            MediaBackend current = backend;

            if (action.isVolume()) {
                int step = volumeStep;
                if (action == MediaAction.VOLUME_DOWN) {
                    step = -step;
                }
                if (current != null && current.changeVolume(step)) {
                    return;
                }
                if (keyBackend != null) {
                    keyBackend.send(action);
                }
                return;
            }
            if (current != null && current.status().usesSmtc()) {
                current.send(action);
                return;
            }
            if (keyBackend != null && keyBackend.send(action)) {
                return;
            }
            if (current != null) {
                current.send(action);
            }
        });
    }

    public void seek(double seconds) {
        worker.execute(() -> {
            MediaBackend current = backend;
            if (current != null && current.status().usesSmtc()) {
                current.seek(seconds);
            }
        });
    }

    public void selectApp(String app) {
        String value = app == null ? "" : app;
        MediaBackend current = backend;
        if (current != null) {
            current.setTargetApp(value);
        }
        Log.info("MusicLink: media target = '{}'", value);
    }

    public String targetApp() {
        MediaBackend current = backend;
        return current == null ? "" : current.targetApp();
    }

    public synchronized void shutdown() {
        MediaBackend current = backend;
        if (current != null) {
            current.close();
        }
        backend = null;
        worker.shutdownNow();
        started = false;
    }
}
