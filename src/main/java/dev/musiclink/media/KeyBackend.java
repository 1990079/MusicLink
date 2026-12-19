package dev.musiclink.media;

import dev.musiclink.util.Log;

import java.lang.foreign.Arena;
import java.lang.foreign.FunctionDescriptor;
import java.lang.foreign.Linker;
import java.lang.foreign.SymbolLookup;
import java.lang.foreign.ValueLayout;
import java.lang.invoke.MethodHandle;
import java.util.Locale;

/**
 * Sends Windows media / volume virtual keys with {@code user32!keybd_event}.
 *
 * <p>This is the fallback path: it works with every player that reacts to the keyboard media keys
 * (including apps that never show up in the Windows media controls), but it cannot report what is
 * playing. The call is made through the Java FFM API so the mod has no native dependency at all.</p>
 */
public final class KeyBackend {

    private static final int VK_MEDIA_NEXT_TRACK = 0xB0;
    private static final int VK_MEDIA_PREV_TRACK = 0xB1;
    private static final int VK_MEDIA_PLAY_PAUSE = 0xB3;
    private static final int VK_VOLUME_MUTE = 0xAD;
    private static final int VK_VOLUME_DOWN = 0xAE;
    private static final int VK_VOLUME_UP = 0xAF;

    private static final int KEYEVENTF_EXTENDEDKEY = 0x0001;
    private static final int KEYEVENTF_KEYUP = 0x0002;

    private final MethodHandle keybdEvent;
    private final Object lock = new Object();
    private final int volumeStep;

    private KeyBackend(MethodHandle keybdEvent, int volumeStep) {
        this.keybdEvent = keybdEvent;
        this.volumeStep = Math.max(1, Math.min(20, volumeStep));
    }

    public static boolean isWindows() {
        return System.getProperty("os.name", "").toLowerCase(Locale.ROOT).contains("win");
    }

    /** Returns {@code null} when the platform or the native call is unavailable. */
    public static KeyBackend create(int volumeStep) {
        if (!isWindows()) {
            return null;
        }
        try {
            Linker linker = Linker.nativeLinker();
            SymbolLookup user32 = SymbolLookup.libraryLookup("user32", Arena.global());
            MethodHandle handle = linker.downcallHandle(
                    user32.find("keybd_event").orElseThrow(),
                    FunctionDescriptor.ofVoid(ValueLayout.JAVA_BYTE, ValueLayout.JAVA_BYTE,
                            ValueLayout.JAVA_INT, ValueLayout.JAVA_LONG));
            return new KeyBackend(handle, volumeStep);
        } catch (Throwable t) {
            Log.warn("Media keys are unavailable: {}", t.toString());
            return null;
        }
    }

    /** Sends one transport/volume action. Returns {@code false} when nothing could be sent. */
    public boolean send(MediaAction action) {
        synchronized (lock) {
            return switch (action) {
                case TOGGLE, PLAY, PAUSE -> tap(VK_MEDIA_PLAY_PAUSE, 1);
                case NEXT -> tap(VK_MEDIA_NEXT_TRACK, 1);
                case PREVIOUS -> tap(VK_MEDIA_PREV_TRACK, 1);
                // One media key press is 2%, so round the requested percent up to taps.
                case VOLUME_UP -> tap(VK_VOLUME_UP, Math.max(1, (volumeStep + 1) / 2));
                case VOLUME_DOWN -> tap(VK_VOLUME_DOWN, Math.max(1, (volumeStep + 1) / 2));
                case MUTE -> tap(VK_VOLUME_MUTE, 1);
            };
        }
    }

    private boolean tap(int virtualKey, int times) {
        try {
            for (int i = 0; i < Math.max(1, times); i++) {
                keybdEvent.invoke((byte) virtualKey, (byte) 0, KEYEVENTF_EXTENDEDKEY, 0L);
                keybdEvent.invoke((byte) virtualKey, (byte) 0, KEYEVENTF_EXTENDEDKEY | KEYEVENTF_KEYUP, 0L);
            }
            return true;
        } catch (Throwable t) {
            Log.warn("Could not send virtual key 0x{}: {}", Integer.toHexString(virtualKey), t.toString());
            return false;
        }
    }
}
