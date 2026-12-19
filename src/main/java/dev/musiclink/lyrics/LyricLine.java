package dev.musiclink.lyrics;

/**
 * One timed lyric line.
 *
 * @param timeMs start of the line, in milliseconds from the beginning of the track
 * @param text   lyric text; empty when the LRC file only marks an instrumental gap
 */
public record LyricLine(long timeMs, String text) {

    public LyricLine {
        text = text == null ? "" : text.trim();
        if (timeMs < 0) {
            timeMs = 0;
        }
    }
}
