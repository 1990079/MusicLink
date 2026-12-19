package dev.musiclink.util;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Tiny logging facade so the media layer can be exercised outside the game as well.
 */
public final class Log {
    private static final Logger LOGGER = LoggerFactory.getLogger("MusicLink");

    private Log() {
    }

    public static void info(String format, Object... args) {
        LOGGER.info(format, args);
    }

    public static void warn(String format, Object... args) {
        LOGGER.warn(format, args);
    }

    public static void error(String format, Object... args) {
        LOGGER.error(format, args);
    }
}
