package dev.musiclink.media;

import com.google.gson.JsonObject;
import dev.musiclink.util.Log;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.nio.file.attribute.FileTime;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Talks to the Windows Global System Media Transport Controls (SMTC) through a small PowerShell
 * helper process.
 *
 * <p>Windows only exposes SMTC to WinRT, which means COM activation, async operations and a lot of
 * interop that would be painful (and fragile) to hand-roll in Java. PowerShell already has a working
 * WinRT projection, so the mod ships a script that polls every session, writes a JSON snapshot and
 * executes command files. Everything is plain files, which keeps the protocol dead simple and
 * immune to console encoding problems with Chinese titles.</p>
 */
public final class SmtcBackend implements MediaBackend {

    private static final String SCRIPT_RESOURCE = "/assets/musiclink/smtc-bridge.ps1";
    private static final long STALE_AFTER_MS = 12_000L;
    private static final int MAX_SPAWNS = 4;

    private final Path bridgeDir;
    private final Path scriptFile;
    private final Path stateFile;
    private final Path cmdDir;
    private final Path stopFile;
    private final Path targetFile;
    private final Path logFile;
    private final int intervalMs;
    private final AtomicLong sequence = new AtomicLong();

    private volatile MediaSnapshot snapshot = MediaSnapshot.EMPTY;
    private volatile BackendStatus status = BackendStatus.starting();
    private volatile String targetApp = "";
    private volatile Process process;
    private volatile Thread worker;
    private volatile boolean running;

    private int spawnCount;
    private long lastStateModified = -1;
    private long lastStateAt;
    private long lastSpawnAt;

    public SmtcBackend(Path bridgeDir, int intervalMs) {
        this.bridgeDir = bridgeDir;
        this.scriptFile = bridgeDir.resolve("smtc-bridge.ps1");
        this.stateFile = bridgeDir.resolve("state.json");
        this.cmdDir = bridgeDir.resolve("cmd");
        this.stopFile = bridgeDir.resolve("stop");
        this.targetFile = bridgeDir.resolve("target");
        this.logFile = bridgeDir.resolve("bridge.log");
        this.intervalMs = Math.max(120, Math.min(2000, intervalMs));
    }

    @Override
    public void start() {
        if (running) {
            return;
        }
        running = true;
        Thread thread = new Thread(this::loop, "musiclink-smtc");
        thread.setDaemon(true);
        worker = thread;
        thread.start();
    }

    private void loop() {
        try {
            prepare();
        } catch (Exception e) {
            fail("无法准备媒体桥：" + e.getMessage());
            return;
        }
        while (running) {
            try {
                ensureProcess();
                if (process != null && process.isAlive()) {
                    readState();
                }
                checkHealth();
            } catch (Throwable t) {
                Log.warn("媒体桥循环异常: {}", t.toString());
            }
            sleep(200);
        }
        cleanup();
    }

    private void prepare() throws IOException {
        Files.createDirectories(bridgeDir);
        Files.createDirectories(cmdDir);
        Files.deleteIfExists(stopFile);
        extractScript();
        clearCommands();
        publishTarget();
        rotateLog();
    }

    /**
     * Tells the bridge which player the user picked ({@code ""} = automatic), so it publishes the
     * cover art of that player instead of whichever session happens to play first.
     */
    private void publishTarget() {
        try {
            Files.createDirectories(bridgeDir);
            Path temporary = bridgeDir.resolve("target.tmp");
            Files.writeString(temporary, targetApp, StandardCharsets.UTF_8);
            Files.move(temporary, targetFile,
                    StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
        } catch (Exception e) {
            Log.warn("写入音源选择失败: {}", e.toString());
        }
    }

    private void extractScript() throws IOException {
        try (InputStream stream = SmtcBackend.class.getResourceAsStream(SCRIPT_RESOURCE)) {
            if (stream == null) {
                throw new IOException("缺少资源 " + SCRIPT_RESOURCE);
            }
            byte[] bundled = stream.readAllBytes();
            if (Files.exists(scriptFile) && Files.size(scriptFile) == bundled.length
                    && java.util.Arrays.equals(Files.readAllBytes(scriptFile), bundled)) {
                return;
            }
            Files.write(scriptFile, bundled);
            Log.info("已释放 SMTC 桥脚本到 {}", scriptFile);
        }
    }

    private void clearCommands() {
        try (var stream = Files.newDirectoryStream(cmdDir, "*.json")) {
            for (Path path : stream) {
                Files.deleteIfExists(path);
            }
        } catch (IOException ignored) {
            // an empty or missing command folder is fine
        }
        try (var stream = Files.newDirectoryStream(cmdDir, "*.tmp")) {
            for (Path path : stream) {
                Files.deleteIfExists(path);
            }
        } catch (IOException ignored) {
            // ditto
        }
    }

    private void rotateLog() {
        try {
            if (Files.exists(logFile) && Files.size(logFile) > 1_000_000L) {
                Files.deleteIfExists(logFile);
            }
        } catch (IOException ignored) {
            // logging is best effort
        }
    }

    private void ensureProcess() {
        if (!running || (process != null && process.isAlive())) {
            return;
        }
        if (spawnCount >= MAX_SPAWNS) {
            status = new BackendStatus(BackendStatus.State.ERROR, "媒体桥无法启动，仅能发送媒体键");
            return;
        }
        long now = System.currentTimeMillis();
        if (spawnCount > 0 && now - lastSpawnAt < 1500) {
            return;
        }
        try {
            List<String> command = List.of(
                    "powershell.exe",
                    "-NoProfile",
                    "-NonInteractive",
                    "-ExecutionPolicy", "Bypass",
                    "-WindowStyle", "Hidden",
                    "-File", scriptFile.toAbsolutePath().toString(),
                    "-StateDir", bridgeDir.toAbsolutePath().toString(),
                    "-Interval", Integer.toString(intervalMs),
                    "-ParentPid", Long.toString(ProcessHandle.current().pid()));
            ProcessBuilder builder = new ProcessBuilder(command);
            builder.redirectErrorStream(true);
            builder.redirectOutput(ProcessBuilder.Redirect.appendTo(logFile.toFile()));
            process = builder.start();
            spawnCount++;
            lastSpawnAt = now;
            status = BackendStatus.starting();
            Log.info("已启动 SMTC 桥（第 {} 次，pid={}）", spawnCount, process.pid());
        } catch (IOException e) {
            status = new BackendStatus(BackendStatus.State.ERROR, "无法启动 powershell.exe：" + e.getMessage());
            Log.warn("启动 SMTC 桥失败: {}", e.toString());
        }
    }

    private void readState() {
        try {
            if (!Files.exists(stateFile)) {
                return;
            }
            FileTime modified = Files.getLastModifiedTime(stateFile);
            if (modified.toMillis() == lastStateModified) {
                return;
            }
            String json = Files.readString(stateFile, StandardCharsets.UTF_8);
            if (json.isBlank()) {
                return;
            }
            MediaSnapshot parsed = MediaSnapshot.fromBridgeJson(json, System.currentTimeMillis(), targetApp);
            snapshot = parsed;
            lastStateModified = modified.toMillis();
            lastStateAt = System.currentTimeMillis();
            status = parsed.bridgeOnline()
                    ? new BackendStatus(BackendStatus.State.ONLINE, parsed.sessions().size() + " 个媒体会话")
                    : new BackendStatus(BackendStatus.State.ERROR, parsed.error().isEmpty() ? "媒体桥报错" : parsed.error());
        } catch (Exception e) {
            // the file is being replaced or is half written: just try again on the next tick
        }
    }

    private void checkHealth() {
        if (!running) {
            return;
        }
        boolean alive = process != null && process.isAlive();
        if (!alive && spawnCount >= MAX_SPAWNS) {
            status = new BackendStatus(BackendStatus.State.ERROR, "媒体桥已退出，仅能发送媒体键");
            return;
        }
        if (alive && lastStateAt > 0 && System.currentTimeMillis() - lastStateAt > STALE_AFTER_MS
                && status.state() == BackendStatus.State.ONLINE) {
            status = new BackendStatus(BackendStatus.State.STARTING, "等待媒体会话数据…");
        }
    }

    @Override
    public void send(MediaAction action) {
        if (action == null || action.isVolume()) {
            return;
        }
        String op = switch (action) {
            case TOGGLE -> "toggle";
            case PLAY -> "play";
            case PAUSE -> "pause";
            case NEXT -> "next";
            case PREVIOUS -> "prev";
            default -> null;
        };
        if (op != null) {
            writeCommand(op, null);
        }
    }

    @Override
    public boolean changeVolume(int deltaPercent) {
        if (deltaPercent == 0) {
            return false;
        }
        // The bridge is occasionally slow right after an audio change (Windows media sessions settle
        // for a moment), so a live process is enough here even when the snapshot is stale.
        if (!status.usesSmtc() && !(process != null && process.isAlive())) {
            return false;
        }
        writeCommand("volume", null, Math.max(-100, Math.min(100, deltaPercent)));
        return true;
    }

    @Override
    public boolean seek(double seconds) {
        if (Double.isNaN(seconds) || Double.isInfinite(seconds) || seconds < 0) {
            return false;
        }
        writeCommand("seek", seconds);
        return true;
    }

    private void writeCommand(String op, Double position) {
        writeCommand(op, position, null);
    }

    private void writeCommand(String op, Double position, Integer delta) {
        try {
            Files.createDirectories(cmdDir);
            JsonObject json = new JsonObject();
            json.addProperty("op", op);
            // Address the session the UI is actually showing (a pinned player, or the one automatic
            // mode picked) rather than only the configured app, so the command never lands on a
            // different player than the one whose title and progress the player sees.
            MediaSession current = snapshot.current();
            String app = current != null ? current.app() : targetApp;
            if (!app.isEmpty()) {
                json.addProperty("app", app);
            }
            if (position != null) {
                json.addProperty("pos", position);
            }
            if (delta != null) {
                json.addProperty("delta", delta);
            }
            String name = String.format(Locale.ROOT, "cmd-%016d-%04d.json",
                    System.currentTimeMillis(), sequence.incrementAndGet() % 10_000);
            Path temporary = cmdDir.resolve(name + ".tmp");
            Files.writeString(temporary, json.toString(), StandardCharsets.UTF_8,
                    StandardOpenOption.CREATE, StandardOpenOption.TRUNCATE_EXISTING);
            Files.move(temporary, cmdDir.resolve(name),
                    StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
        } catch (Exception e) {
            Log.warn("写入媒体命令失败: {}", e.toString());
        }
    }

    @Override
    public MediaSnapshot snapshot() {
        return snapshot;
    }

    @Override
    public BackendStatus status() {
        return status;
    }

    @Override
    public void setTargetApp(String app) {
        this.targetApp = app == null ? "" : app;
        snapshot = snapshot.withTarget(this.targetApp);
        if (running) {
            publishTarget();
        }
    }

    @Override
    public String targetApp() {
        return targetApp;
    }

    @Override
    public void close() {
        running = false;
        try {
            Files.writeString(stopFile, "stop", StandardCharsets.UTF_8);
        } catch (IOException ignored) {
            // the process is killed below anyway
        }
        Process current = process;
        if (current != null) {
            try {
                if (!current.waitFor(1, TimeUnit.SECONDS)) {
                    current.destroy();
                }
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                current.destroy();
            }
        }
        Thread thread = worker;
        if (thread != null) {
            try {
                thread.join(1500);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        }
        process = null;
        worker = null;
        Log.info("SMTC 桥已关闭");
    }

    private void cleanup() {
        try {
            Files.deleteIfExists(stopFile);
        } catch (IOException ignored) {
            // nothing useful to do
        }
        Process current = process;
        if (current != null && current.isAlive()) {
            current.destroy();
        }
        process = null;
    }

    private void fail(String message) {
        running = false;
        status = new BackendStatus(BackendStatus.State.ERROR, message);
        Log.warn(message);
    }

    private static void sleep(long millis) {
        try {
            Thread.sleep(millis);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}
