import java.lang.foreign.Arena;
import java.lang.foreign.FunctionDescriptor;
import java.lang.foreign.Linker;
import java.lang.foreign.SymbolLookup;
import java.lang.foreign.ValueLayout;
import java.lang.invoke.MethodHandle;

/**
 * Sends one Windows virtual-key press with keybd_event through the FFM API (no JNA needed).
 * Usage: java KeyProbe.java 0xB3
 */
public final class KeyProbe {
    public static void main(String[] args) throws Throwable {
        int vk = Integer.decode(args[0]);
        int holdMs = args.length > 1 ? Integer.parseInt(args[1]) : 0;
        Linker linker = Linker.nativeLinker();
        SymbolLookup user32 = SymbolLookup.libraryLookup("user32", Arena.global());
        MethodHandle keybdEvent = linker.downcallHandle(
                user32.find("keybd_event").orElseThrow(),
                FunctionDescriptor.ofVoid(ValueLayout.JAVA_BYTE, ValueLayout.JAVA_BYTE,
                        ValueLayout.JAVA_INT, ValueLayout.JAVA_LONG));
        keybdEvent.invoke((byte) vk, (byte) 0, 0, 0L);
        if (holdMs > 0) {
            Thread.sleep(holdMs);
        }
        keybdEvent.invoke((byte) vk, (byte) 0, 1, 0L); // KEYEVENTF_KEYUP
        System.out.println("sent vk=0x" + Integer.toHexString(vk));
    }
}
